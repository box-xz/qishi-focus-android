package cn.qishi.focus

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.time.*
import java.util.Locale
import kotlin.math.*

class Weekly(s:FocusState,val first:LocalDate,today:LocalDate,zone:ZoneId=ZoneId.systemDefault()) {
    val last=minOf(today,first.plusDays(6))
    val range="$first 至 $last"
    val days=LongArray(7)
    val total:Long
    val change:String
    val lines:List<Pair<String,String>>
    init {
        val count=last.dayOfWeek.value
        val categories=sortedMapOf<String,Long>()
        val ratings=Array(12) { mutableListOf<Int>() }
        var previous=0L
        for(r in s.records) {
            val d=r.date(zone)
            if(d in first.minusWeeks(1)..last.minusWeeks(1)) previous+=r.seconds
            if(d !in first..last) continue
            days[d.dayOfWeek.value-1]+=r.seconds
            categories[r.category]=(categories[r.category] ?: 0L)+r.seconds
            val rating=r.review?.rating ?: 0
            if(rating>0) ratings[Instant.ofEpochMilli(r.start).atZone(zone).hour/2].add(rating)
        }
        total=days.sum()
        val diff=if(previous>0) (abs(total-previous)*100.0/previous).roundToLong() else 0L
        change=when {
            previous==0L -> "上周同期暂无记录"
            diff==0L -> "较上周同期持平"
            total>previous -> "较上周同期增加 $diff%"
            else -> "较上周同期减少 $diff%"
        }
        val peak=days.indices.maxBy { days[it] }
        val best=ratings.indices.filter { ratings[it].isNotEmpty() }
            .maxWithOrNull(compareBy<Int> { ratings[it].average() }.thenBy { ratings[it].size })
        val slot=if(best==null) "复盘评分后可查看" else
            "%02d:00–%02d:00 · %.1f 分（%d 次）".format(Locale.ROOT,best*2,best*2+2,ratings[best].average(),ratings[best].size)
        val top=categories.maxByOrNull { it.value }
        lines=listOf(
            "日均专注" to duration((total.toDouble()/count).roundToLong()),
            "达标天数" to ("${days.count { it>=s.dailyGoal*60L }} / $count 天"),
            "最投入的一天" to if(total>0) "周"+"一二三四五六日"[peak]+" · "+duration(days[peak]) else "暂无记录",
            "投入最多" to (top?.let { it.key.categoryLabel()+" · "+duration(it.value) } ?: "暂无记录"),
            "评分最高的时段" to slot
        )
    }

    fun export(out:OutputStream) {
        val bitmap=Bitmap.createBitmap(1080,1500,Bitmap.Config.ARGB_8888)
        try {
            val c=Canvas(bitmap)
            val paint=Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader=LinearGradient(0f,0f,0f,1500f,intArrayOf(0xffffdebe.toInt(),0xfffff9f1.toInt(),
                0xfff5ecdf.toInt()),null,Shader.TileMode.CLAMP)
            c.drawPaint(paint)
            paint.shader=null
            val ink=0xff42352d.toInt()
            val accent=0xffb74721.toInt()
            val muted=0xff786051.toInt()
            fun label(str:String,x:Int,y:Int,size:Int,color:Int=ink,width:Int=926,bold:Boolean=false) {
                paint.color=color
                paint.typeface=if(bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                paint.textSize=size.toFloat()
                paint.textScaleX=minOf(1f,width/paint.measureText(str))
                c.drawText(str,x.toFloat(),y.toFloat(),paint)
                paint.textScaleX=1f
            }
            label("栖时专注   /   每周回顾",76,116,40,accent,bold=true)
            label(range,76,187,35,muted)
            label(duration(total),76,344,85,bold=true)
            label(change,76,420,39,accent)
            val max=days.max().coerceAtLeast(1)
            days.forEachIndexed { i,n->
                val x=85+i*134
                val height=maxOf(8f,218f*n/max)
                paint.color=when(n) { max->0xffda673a; 0L->0xffe9ddd1; else->0xffefa47d }.toInt()
                c.drawRoundRect(x.toFloat(),728-height,x+82f,728f,16f,16f,paint)
                label("周"+"一二三四五六日"[i],x+6,793,34,muted)
            }
            paint.color=android.graphics.Color.WHITE
            c.drawRoundRect(54f,860f,1026f,1382f,42f,42f,paint)
            lines.forEachIndexed { i,(name,value)->
                label(name,96,943+i*96,35,muted)
                label(value,393,943+i*96,36,ink,578,true)
            }
            label("按开始时间统计  ·  评分时段按两小时分组",76,1450,28,muted)
            check(bitmap.compress(Bitmap.CompressFormat.PNG,100,out))
        } finally { bitmap.recycle() }
    }
}

@Composable
fun WeeklyPanel(report:Weekly,store:FocusStore) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri->
        if(uri!=null) scope.launch {
            val ok=withContext(Dispatchers.IO) {
                runCatching { requireNotNull(context.contentResolver.openOutputStream(uri)).use(report::export) }.isSuccess
            }
            store.message(if(ok) "周报已保存" else "周报保存失败，请检查存储位置")
        }
    }
    Column(Modifier.fillMaxWidth().background(Soft,RoundedCornerShape(16.dp)).padding(horizontal=15.dp,vertical=10.dp),
        verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text("专注周报",Modifier.weight(1f),fontWeight=FontWeight.Bold)
            TextButton({save.launch("栖时周报-"+report.first+".png")}) { Text("导出长图") }
        }
        Text(report.range,color=Muted,fontSize=13.sp)
        Text(report.change,color=Accent,fontSize=15.sp,fontWeight=FontWeight.SemiBold)
        report.lines.forEach { (name,value)->
            Column {
                Text(name,color=Muted,fontSize=12.sp)
                Text(value,fontSize=15.sp,fontWeight=FontWeight.Medium)
            }
        }
        Text("仅统计已保存的记录，评分按开始时间每两小时分组。",color=Muted,fontSize=12.sp)
    }
}
