package cn.qishi.focus

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import kotlin.math.cos
import kotlin.math.sin

// All medal artwork uses a 100 x 100 design grid.
private val hues = mapOf(
    Milestone.SESSIONS to (Color(0xFFFFAA4B) to Color(0xFFD34E35)),
    Milestone.HOURS to (Color(0xFF82B6F7) to Color(0xFF39569C)),
    Milestone.CHECK_IN to (Color(0xFF67CCA5) to Color(0xFF147668)),
    Milestone.DAILY_GOAL to (Color(0xFFAD93E8) to Color(0xFF6243A0)),
    Milestone.TARGETS to (Color(0xFFF58E90) to Color(0xFFB33957)),
    Milestone.REVIEWS to (Color(0xFF6FC9D9) to Color(0xFF1F668A))
)
private val ivory=Color(0xFFFFF8DA)

private fun DrawScope.star(x:Float,y:Float,r:Float,color:Color) {
    val path=Path()
    repeat(10) { i->
        val angle=(i-2.5)*Math.PI/5
        val scale=if(i%2==0) r else .49f*r
        val px=x+cos(angle).toFloat()*scale
        val py=y+sin(angle).toFloat()*scale
        if(i==0) path.moveTo(px,py) else path.lineTo(px,py)
    }
    path.close()
    drawPath(path,color)
}

@Composable
fun MedalArt(medal:Medal,modifier:Modifier) {
    val bright=medal.unlocked
    val (top,bottom)=hues.getValue(medal.type)
    val faded=Muted
    val base=Soft
    Canvas(modifier) {
        val factor=size.minDimension/100f
        scale(factor,factor,Offset.Zero) {
            val center=Offset(50f,47f)
            val edge=if(bright) Color(0xFFAA5A24) else faded.copy(.45f)
            val ink=if(bright) ivory else faded.copy(.76f)
            drawCircle(edge,44f,Offset(50f,50f))
            if(bright) {
                drawCircle(Brush.verticalGradient(listOf(ivory,Color(0xFFFFB646),Color(0xFFFFDE89)),4f,90f),44f,center)
                drawCircle(Brush.verticalGradient(listOf(top,bottom),12f,82f),38f,center)
            } else {
                drawCircle(base,44f,center)
                drawCircle(faded.copy(.1f),38f,center)
            }
            drawCircle(ink.copy(alpha=if(bright).58f else .32f),34.5f,center,style=Stroke(1.6f))
            fun line(x:Float,y:Float,u:Float,v:Float,width:Float=4f) =
                drawLine(ink,Offset(x,y),Offset(u,v),width,StrokeCap.Round)
            when(medal.type) {
                Milestone.SESSIONS -> {
                    drawArc(ink,180f,180f,true,Offset(35f,33f),Size(30f,30f))
                    line(28f,51f,72f,51f)
                    line(36f,58f,64f,58f,3f)
                    line(44f,64f,56f,64f,3f)
                    line(50f,22f,50f,27f,3f)
                    line(32f,29f,36f,33f,3f)
                    line(68f,29f,64f,33f,3f)
                }
                Milestone.HOURS -> {
                    drawCircle(ink,19f,Offset(50f,44f),style=Stroke(4f))
                    line(50f,32f,50f,44f)
                    line(50f,44f,60f,49f)
                    drawCircle(ink,3f,Offset(50f,44f))
                }
                Milestone.CHECK_IN -> {
                    drawPath(Path().apply {
                        moveTo(49f,44f); cubicTo(49f,30f,59f,24f,72f,25f)
                        cubicTo(72f,38f,65f,45f,49f,44f)
                        moveTo(49f,54f); cubicTo(48f,38f,37f,33f,26f,34f)
                        cubicTo(26f,48f,35f,54f,49f,54f)
                    },ink)
                    line(50f,43f,50f,63f)
                    line(40f,63f,60f,63f)
                }
                Milestone.DAILY_GOAL -> {
                    drawPath(Path().apply {
                        moveTo(24f,59f); lineTo(39f,37f); lineTo(46f,47f); lineTo(56f,30f)
                        lineTo(76f,59f); close()
                    },ink)
                    drawCircle(ink,5f,Offset(41f,26f))
                    line(37f,65f,63f,65f,2.5f)
                }
                Milestone.TARGETS -> {
                    val point=Offset(48f,46f)
                    for(r in listOf(20f,11f)) drawCircle(ink,r,point,style=Stroke(3.6f))
                    line(48f,46f,71f,23f)
                    line(62f,32f,62f,24f,3f)
                    line(62f,32f,70f,32f,3f)
                    drawCircle(ink,4f,point)
                }
                Milestone.REVIEWS -> {
                    drawPath(Path().apply {
                        moveTo(48f,36f); quadraticTo(39f,29f,29f,31f); lineTo(29f,58f)
                        quadraticTo(39f,56f,48f,63f); close()
                        moveTo(52f,36f); quadraticTo(61f,29f,71f,31f); lineTo(71f,58f)
                        quadraticTo(61f,56f,52f,63f); close()
                    },ink)
                    star(50f,24f,6f,ink)
                }
            }
            val stars=medal.level+1
            repeat(stars) { i->
                val dx=i-(stars-1)/2f
                star(50f+dx*12f,75f-dx*dx*2.6f,5.7f,if(bright) Color(0xFFFFEA9D) else ink)
            }
            if(!bright) {
                drawCircle(faded,14f,Offset(79f,79f))
                drawCircle(base,5f,Offset(79f,76f),style=Stroke(2.5f))
                drawRoundRect(base,Offset(72f,76f),Size(14f,11f),androidx.compose.ui.geometry.CornerRadius(2f))
            }
        }
    }
}

@Composable
fun DuskLandscape(modifier:Modifier) {
    Canvas(modifier) {
        val w=size.width
        val h=size.height
        drawRect(Brush.verticalGradient(listOf(Color(0xFF3D365E),Color(0xFF99586A),Color(0xFFF5A56D))))
        val sun=Offset(.8f*w,.55f*h)
        val r=minOf(.119f*w,.26f*h)
        drawCircle(Color(0xFFFFD296).copy(.12f),r*1.53f,sun)
        drawCircle(Color(0xFFFFDAA0).copy(.20f),r*1.22f,sun)
        drawCircle(Brush.verticalGradient(listOf(ivory,Color(0xFFFFAD5F)),sun.y-r,sun.y+r),r,sun)
        star(.65f*w,.25f*h,3.dp.toPx(),ivory)
        star(.91f*w,.17f*h,2.dp.toPx(),ivory)
        repeat(14) { i->
            drawCircle(ivory.copy(.64f),(.6f+i%3*.18f)*density, Offset((.36f+(i*31%61)/100f)*w,(.08f+(i*17%29)/100f)*h))
        }
        drawPath(Path().apply {
            moveTo(0f,h*.76f)
            cubicTo(w*.28f,h*.88f,w*.55f,h*.37f,w*.74f,h*.66f)
            quadraticTo(.86f*w,.78f*h,w,.40f*h)
            lineTo(w,h); lineTo(0f,h); close()
        },Color(0xFF734662))
        drawPath(Path().apply {
            moveTo(0f,h*.64f); cubicTo(w*.28f,h*.54f,w*.46f,h*.98f,w*.72f,h*.77f)
            quadraticTo(w*.9f,h*.61f,w,.69f*h)
            lineTo(w,h); lineTo(0f,h); close()
        },Color(0xFF402F4D))
        drawRect(Brush.horizontalGradient(listOf(Color(0xFF362640).copy(.62f),Color.Transparent),endX=.76f*w))
    }
}
