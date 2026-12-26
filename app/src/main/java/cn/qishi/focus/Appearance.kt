package cn.qishi.focus

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import kotlinx.coroutines.*
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

val scenes=linkedMapOf("lake" to "落日湖畔","mist" to "水墨青山","sea" to "夏日海岸",
    "night" to "雪夜星空","glow" to "柔光渐变","paper" to "极简方格","custom" to "我的图片")
val clockColors=listOf(Color.Unspecified,Color.White,Color(0xFF392E35),Color(0xFFFF995F),Color(0xFF68B7A2),Color(0xFF76ACF0))
fun Context.photo()=File(filesDir,"wallpaper.jpg")
internal fun readPhoto(context:Context,uri:Uri):Bitmap {
    val file=File.createTempFile("pick",".img",context.cacheDir)
    try {
        context.contentResolver.openInputStream(uri)!!.use { input->
            file.outputStream().use { out->
                val buffer=ByteArray(32768)
                var total=0
                while(true) {
                    val n=input.read(buffer)
                    if(n<0) break
                    total+=n
                    require(total<=15*1024*1024)
                    out.write(buffer,0,n)
                }
            }
        }
        val options=BitmapFactory.Options().apply { inJustDecodeBounds=true }
        BitmapFactory.decodeFile(file.path,options)
        require(options.outMimeType in listOf("image/jpeg","image/png","image/webp") && options.outWidth>0 && options.outHeight>0)
        while(maxOf(options.outHeight,options.outWidth)/options.inSampleSize.coerceAtLeast(1)>2048) {
            options.inSampleSize=options.inSampleSize.coerceAtLeast(1)*2
        }
        options.inJustDecodeBounds=false
        val original=requireNotNull(BitmapFactory.decodeFile(file.path,options))
        val orientation=runCatching { ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION,1) }.getOrDefault(1)
        val transform=Matrix()
        when(orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> transform.setScale(-1f,1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> transform.setScale(1f,-1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> transform.setRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_90 -> transform.setRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_270 -> transform.setRotate(-90f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {transform.setRotate(90f);transform.postScale(-1f,1f)}
            ExifInterface.ORIENTATION_TRANSVERSE -> {transform.setRotate(-90f);transform.postScale(-1f,1f)}
            else -> return original
        }
        return Bitmap.createBitmap(original,0,0,original.width,original.height,transform,true)
    } finally { file.delete() }
}
internal fun writePhoto(context:Context,image:Bitmap) {
    val temp=File.createTempFile("wall",".jpg",context.filesDir)
    try {
        temp.outputStream().use { check(image.compress(Bitmap.CompressFormat.JPEG,92,it)) }
        Files.move(temp.toPath(),context.photo().toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
    } finally {temp.delete()}
}

@Composable
fun Backdrop(scene:Scene,dark:Boolean,photo:Bitmap?,modifier:Modifier=Modifier.fillMaxSize()) {
    val lake=scene.id=="lake"
    val cream=Color(0xFFFFEFE1)
    Box(modifier.background(cream)) {
        val full=Modifier.fillMaxSize()
        when(scene.id) {
            "paper" -> Canvas(full.background(Color(0xFFF5F4EE))) {
                val step=22.dp.toPx()
                var pos=0f
                while(pos<maxOf(size.width,size.height)) {
                    drawLine(Color(0x19897870),Offset(pos,0f),Offset(pos,size.height))
                    drawLine(Color(0x19897870),Offset(0f,pos),Offset(size.width,pos));pos+=step
                }
            }
            "glow" -> Box(full.background(Brush.linearGradient(listOf(Color(0xFFA9CEF6),Color(0xFFF4E5FF),Color(0xFFFFD5B1)))))
            "custom" -> if(photo!=null) {
                val image=remember(photo,scene.blur) {
                    if(!scene.blur) photo else Bitmap.createScaledBitmap(photo,42,(42f*photo.height/photo.width).toInt().coerceIn(1,128),true)
                }
                Image(image.asImageBitmap(),null,full,contentScale=ContentScale.Crop)
            }
            else -> {
                val res=when(scene.id){"sea"->R.drawable.sea;"mist"->R.drawable.mist;"night"->R.drawable.night;else->R.drawable.lake}
                Image(painterResource(res),null,if(lake) Modifier.fillMaxWidth().fillMaxHeight(.75f).align(Alignment.BottomCenter) else full,
                    alignment=BiasAlignment(.38f,1f),contentScale=ContentScale.Crop)
            }
        }
        if(lake) Box(full.background(Brush.verticalGradient(0f to cream,.28f to cream,.62f to cream.copy(alpha=0f))))
        if(dark) Box(full.background(Brush.verticalGradient(listOf(Color(0xCF101725),Color(0x8D101725)))))
        else if(scene.id=="custom" || scene.id=="sea") Box(full.background(Brush.verticalGradient(listOf(Color(0xCCFFFCF6),Color(0x88FFFCF6)))))
    }
}

@Composable
fun WallpaperSheet(s:FocusState,store:FocusStore,photo:Bitmap?,onPhoto:(Bitmap?)->Unit,close:()->Unit) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var draft by remember {mutableStateOf(s.device.scene)}
    var image by remember(photo){mutableStateOf(photo)}
    var busy by remember {mutableStateOf(false)}
    val pick=rememberLauncherForActivityResult(OpenDocument()){ uri->
        if(uri!=null) scope.launch {
            busy=true
            try {
                image=withContext(Dispatchers.IO){readPhoto(context,uri)}
                draft=draft.copy(id="custom")
            } catch (_:Exception) {store.message("请选择可读取的 JPG、PNG 或 WebP 图片，最大 15 MB")}
            finally {busy=false}
        }
    }
    Sheet("更换壁纸",{if(!busy)close()}) {
        val night=s.device.theme==1 || (s.device.theme==2 && isSystemInDarkTheme()) || draft.id=="night" || (draft.id=="custom" && draft.lightText)
        Box(Modifier.fillMaxWidth().height(126.dp).clip(Round),contentAlignment=Alignment.Center) {
            Backdrop(draft,night,image)
            Text("25:00",fontSize=42.sp,fontWeight=FontWeight.Medium,color=if(night)Color.White else Color(0xFF392E35))
        }
        for(pair in scenes.keys.take(6).chunked(2)) Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            for(key in pair) FilterChip(draft.id==key,{draft=draft.copy(id=key)},label={Text(scenes.getValue(key))},modifier=Modifier.weight(1f))
        }
        Row(verticalAlignment=Alignment.CenterVertically) {
            TextButton({pick.launch(arrayOf("image/jpeg","image/png","image/webp"))},enabled=!busy){Text(if(image==null)"选择图片" else "更换图片")}
            if(image!=null) {
                TextButton({draft=draft.copy(id="custom")}){Text("我的图片")}
                TextButton({image=null;if(draft.id=="custom")draft=Scene()}){Text("移除")}
            }
        }
        if(draft.id=="custom") Row(verticalAlignment=Alignment.CenterVertically) {
            Checkbox(draft.lightText,{draft=draft.copy(lightText=it)});Text("浅色文字")
            Checkbox(draft.blur,{draft=draft.copy(blur=it)});Text("虚化")
        }
        Text("支持 JPG、PNG、WebP，最大 15 MB。仅在手机保留一张图片，应用后生效。",color=Muted,fontSize=12.sp)
        Button({
            val selected=draft
            val chosen=image
            busy=true
            scope.launch {
                try {
                    if(chosen!==photo) withContext(Dispatchers.IO) {
                        if(chosen==null) Files.deleteIfExists(context.photo().toPath()) else writePhoto(context,chosen)
                    }
                    onPhoto(chosen)
                    store.device {it.copy(scene=selected)}
                    close()
                } catch(_:Exception){store.message("保存壁纸失败，请检查可用空间")}
                finally {busy=false}
            }
        },Modifier.fillMaxWidth(),enabled=!busy && (draft.id!="custom" || image!=null)){Text(if(busy)"处理中…" else "应用壁纸")}
    }
}
