package cn.qishi.focus

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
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
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalContext
import android.graphics.BitmapShader
import android.graphics.Shader
import android.graphics.Paint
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
        // 1080×2400 等竖图先保留全部像素，再精确缩小，避免按 2 的幂直接损失一半分辨率。
        var sample=1
        val longest=maxOf(options.outHeight,options.outWidth)
        while(longest/sample>4096 || options.outWidth.toLong()*options.outHeight/sample/sample>5_000_000L) sample*=2
        options.inSampleSize=sample
        options.inJustDecodeBounds=false
        val original=requireNotNull(BitmapFactory.decodeFile(file.path,options))
        val orientation=runCatching { ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION,1) }.getOrDefault(1)
        val transform=Matrix()
        val scale=minOf(1f,2048f/maxOf(original.width,original.height))
        when(orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> transform.setScale(-1f,1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> transform.setScale(1f,-1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> transform.setRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_90 -> transform.setRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_270 -> transform.setRotate(-90f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {transform.setRotate(90f);transform.postScale(-1f,1f)}
            ExifInterface.ORIENTATION_TRANSVERSE -> {transform.setRotate(-90f);transform.postScale(-1f,1f)}
        }
        transform.postScale(scale,scale)
        if(transform.isIdentity) return original
        return Bitmap.createBitmap(original,0,0,original.width,original.height,transform,true).also {
            if(it!==original) original.recycle()
        }
    } finally { file.delete() }
}
internal fun writePhoto(context:Context,image:Bitmap) {
    val temp=File.createTempFile("wall",".jpg",context.filesDir)
    try {
        temp.outputStream().use { check(image.compress(Bitmap.CompressFormat.JPEG,92,it)) }
        Files.move(temp.toPath(),context.photo().toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
    } finally {temp.delete()}
}

// 只取等比缩放的两个边界：完整可见，或恰好铺满。两种模式均以屏幕中心对齐。
internal data class WallpaperFrame(val left:Float,val top:Float,val width:Float,val height:Float)

internal fun wallpaperFrame(w:Float,h:Float,iw:Int,ih:Int,fit:Boolean):WallpaperFrame {
    val scale=if(fit) minOf(w/iw,h/ih) else maxOf(w/iw,h/ih)
    val width=iw*scale
    val height=ih*scale
    return WallpaperFrame((w-width)/2,(h-height)/2,width,height)
}

private fun soften(bitmap:Bitmap):Bitmap {
    val ratio=64f/maxOf(bitmap.width,bitmap.height)
    return Bitmap.createScaledBitmap(bitmap,(bitmap.width*ratio).roundToInt().coerceAtLeast(1),
        (bitmap.height*ratio).roundToInt().coerceAtLeast(1),true)
}

@Composable
private fun PhotoLayer(bitmap:Bitmap,scene:Scene,base:Color) {
    val soft=remember(bitmap){soften(bitmap)}
    Box(Modifier.fillMaxSize().drawWithCache {
        val frame=wallpaperFrame(size.width,size.height,bitmap.width,bitmap.height,scene.fit)
        fun paintFor(source:Bitmap,mode:Shader.TileMode)=Paint(Paint.FILTER_BITMAP_FLAG).apply {
            shader=BitmapShader(source,mode,mode).apply {
                setLocalMatrix(Matrix().apply {
                    setScale(frame.width/source.width,frame.height/source.height)
                    postTranslate(frame.left,frame.top)
                })
            }
        }
        val main=paintFor(if(scene.blur)soft else bitmap,Shader.TileMode.MIRROR)
        val edges=paintFor(soft,Shader.TileMode.CLAMP)
        val x=frame.left.coerceAtLeast(0f)
        val y=frame.top.coerceAtLeast(0f)
        // 比例不同时用图像边缘的柔和色彩补齐。主图始终保留原始宽高比。
        val fade=when {
            y>size.height*.04f -> {
                val amount=y/size.height
                Brush.verticalGradient(0f to base.copy(alpha=.8f),amount to Color.Transparent,
                    1-amount to Color.Transparent,1f to base.copy(alpha=.8f))
            }
            x>size.width*.04f -> {
                val amount=x/size.width
                Brush.horizontalGradient(0f to base.copy(alpha=.8f),amount to Color.Transparent,
                    1-amount to Color.Transparent,1f to base.copy(alpha=.8f))
            }
            else -> null
        }
        onDrawBehind {
            drawIntoCanvas { canvas ->
                val w=size.width
                val h=size.height
                if(fade==null) canvas.nativeCanvas.drawRect(0f,0f,w,h,main)
                else {
                    canvas.nativeCanvas.drawRect(0f,0f,w,h,edges)
                    canvas.nativeCanvas.drawRect(x,y,w-x,h-y,main)
                }
            }
            if(fade!=null) drawRect(fade)
        }
    })
}

@Composable
fun Backdrop(scene:Scene,dark:Boolean,photo:Bitmap?,modifier:Modifier=Modifier.fillMaxSize()) {
    val base=if(dark) Color(0xFF101725) else Color(0xFFFFFCF6)
    Box(modifier.background(base)) {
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
            else -> {
                val res=when(scene.id) {
                    "sea" -> R.drawable.sea
                    "mist" -> R.drawable.mist
                    "night" -> R.drawable.night
                    "custom" -> null
                    else -> R.drawable.lake
                }
                val resources=LocalContext.current.resources
                val image=if(res==null) photo else remember(resources,res){BitmapFactory.decodeResource(resources,res)}
                if(image!=null) PhotoLayer(image,scene,base)
            }
        }
        // 透明度只作用于背景，计时器和按钮不参与混合。
        Box(full.background(base.copy(alpha=scene.transparency/100f)))
    }
}

@Composable
private fun WallpaperPreview(scene:Scene,dark:Boolean,image:Bitmap?,modifier:Modifier,large:Boolean=false) {
    Box(modifier) {
        Backdrop(scene,dark,image)
        Text("25:00",Modifier.align(BiasAlignment(0f,-.56f)),fontWeight=FontWeight.Medium,
            fontSize=if(large)86.sp else 28.sp,color=if(dark)Color.White else Color(0xFF392E35))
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
    val window=LocalWindowInfo.current.containerSize
    val ratio=if(window.width>0 && window.height>0)window.width.toFloat()/window.height else 9f/20f
    val night=draft.usesLightText(s.device.theme,isSystemInDarkTheme())
    var enlarged by remember { mutableStateOf(false) }
    Sheet("更换壁纸",{if(!busy)close()}) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(14.dp),
            verticalAlignment=Alignment.CenterVertically) {
            Box(Modifier.weight(1f).height(270.dp),contentAlignment=Alignment.Center) {
                WallpaperPreview(draft,night,image,Modifier.aspectRatio(ratio).clip(RoundedCornerShape(16.dp))
                    .border(1.dp,Muted.copy(alpha=.24f),RoundedCornerShape(16.dp))
                    .clickable {enlarged=true}.semantics {contentDescription="全屏预览壁纸"})
            }
            Column(Modifier.weight(1.1f),verticalArrangement=Arrangement.spacedBy(2.dp)) {
                for((key,label) in scenes) {
                    if(key=="custom" && image==null) continue
                    val selected=key==draft.id
                    Row(Modifier.fillMaxWidth().clip(CircleShape)
                        .background(if(selected) Peach else Color.Transparent)
                        .clickable {draft=draft.copy(id=key)}
                        .padding(horizontal=10.dp).heightIn(min=40.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        Text(label,Modifier.weight(1f),fontSize=14.sp,
                            color=if(selected) Accent else Ink,fontWeight=if(selected)FontWeight.Bold else FontWeight.Normal)
                        if(selected) Glyph(R.drawable.ic_check,"已选",16)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            OutlinedButton({pick.launch(arrayOf("image/jpeg","image/png","image/webp"))},enabled=!busy) {
                Text(if(image==null)"选择图片" else "更换图片")
            }
            if(image!=null) TextButton({
                image=null
                if(draft.id=="custom") draft=draft.copy(id="lake")
            },enabled=!busy){Text("移除")}
            Spacer(Modifier.weight(1f))
            TextButton({enlarged=true}){Text("全屏预览")}
        }
        Column {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("壁纸透明度",Modifier.weight(1f),fontSize=15.sp,fontWeight=FontWeight.SemiBold)
                Text("${draft.transparency}%",color=Accent,fontWeight=FontWeight.Bold)
            }
            Slider(draft.transparency.toFloat(),{draft=draft.copy(transparency=it.roundToInt())},
                Modifier.semantics {contentDescription="壁纸透明度调节"},valueRange=0f..100f)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                Text("原图",color=Muted,fontSize=12.sp)
                Text("纯色背景",color=Muted,fontSize=12.sp)
            }
        }
        if(draft.id!="glow" && draft.id!="paper") {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.SpaceBetween) {
                Segments(listOf("完整显示","铺满屏幕"),if(draft.fit)0 else 1){draft=draft.copy(fit=it==0)}
                Row(Modifier.clip(CircleShape).clickable {draft=draft.copy(blur=!draft.blur)}.padding(end=4.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Checkbox(draft.blur,null,Modifier.padding(5.dp))
                    Text("虚化",fontSize=13.sp)
                }
            }
        }
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.SpaceBetween) {
            Text("文字颜色",fontSize=14.sp)
            val options=listOf(null,false,true)
            Segments(listOf("自动","深色","浅色"),options.indexOf(draft.lightText)){draft=draft.copy(lightText=options[it])}
        }
        Text("JPG、PNG 或 WebP，最大 15 MB。自选图片仅保存在本机，应用后生效。",color=Muted,fontSize=12.sp)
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
    if(enlarged) Dialog({enlarged=false},properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
        Box(Modifier.fillMaxSize().clickable {enlarged=false}) {
            WallpaperPreview(draft,night,image,Modifier.fillMaxSize(),large=true)
            Button({enlarged=false},Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom=28.dp)){
                Text("返回调整")
            }
        }
    }
}
