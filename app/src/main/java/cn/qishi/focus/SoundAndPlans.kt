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
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.*
import kotlin.math.sin
import kotlin.random.Random

// 仅在前台播放。对随机噪声低通滤波，用慢速起伏模拟海浪。
@Composable
fun Ambience(name:String,level:Int,visible:Boolean,failed:()->Unit) {
    val volume=rememberUpdatedState(level)
    LaunchedEffect(name,visible) {
        if(!visible || name=="关闭") return@LaunchedEffect
        try {
            withContext(Dispatchers.Default) {
                val rate=24000
                val track=AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setSampleRate(rate).build())
                    .setBufferSizeInBytes(maxOf(8192,AudioTrack.getMinBufferSize(rate,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT)))
                    .build()
                try {
                    val buffer=ShortArray(960)
                    val sea=name=="海浪"
                    var low=0f
                    var t=0L
                    track.play()
                    while(isActive) {
                        track.setVolume(volume.value/100f)
                        val gain=if(sea) 12300+7500*sin(2*Math.PI*t/(rate*8)) else 7200.0
                        for(i in buffer.indices) {
                            low+=(Random.nextFloat()*2-1-low)*(if(sea) .095f else .55f)
                            buffer[i]=(gain*low).toInt().toShort()
                        }
                        t+=buffer.size
                        check(track.write(buffer,0,buffer.size)>0)
                    }
                } finally { track.release() }
            }
        } catch(e:CancellationException){throw e} catch(_:Exception){failed()}
    }
}

@Composable
fun SoundSheet(device:Device,store:FocusStore,sound:String,set:(String)->Unit,close:()->Unit) {
    var level by remember { mutableFloatStateOf(device.volume.toFloat()) }
    Sheet("环境音",close) {
        val types=listOf("关闭","细雨","海浪")
        Segments(types,types.indexOf(sound)){set(types[it])}
        Text("音量 ${level.toInt()}%")
        Slider(level,{level=it},valueRange=0f..100f,onValueChangeFinished={val n=level.toInt();store.device {it.copy(volume=n)}})
        Text("在应用内播放，切换到后台时暂停。",color=Muted,fontSize=13.sp)
        Button(close,Modifier.fillMaxWidth()){Text("完成")}
    }
}

@Composable
fun PlanSheet(s:FocusState,store:FocusStore,close:()->Unit) {
    val plan=s.device.plan
    var focus by rememberSaveable { mutableStateOf(plan.focus.toString()) }
    var short by rememberSaveable { mutableStateOf(plan.shortRest.toString()) }
    var long by rememberSaveable { mutableStateOf(plan.longRest.toString()) }
    var rounds by rememberSaveable { mutableStateOf(plan.rounds.toString()) }
    var auto by rememberSaveable { mutableStateOf(plan.autoNext) }
    Sheet("循环钟设置",close) {
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            NumberBox("专注（分）",focus,Modifier.weight(1f)){focus=it}
            NumberBox("每组轮数",rounds,Modifier.weight(1f)){rounds=it}
        }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            NumberBox("短休（分）",short,Modifier.weight(1f)){short=it}
            NumberBox("长休（分）",long,Modifier.weight(1f)){long=it}
        }
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("短休息后自动开始",Modifier.weight(1f)); Switch(auto,{auto=it})
        }
        val valid=focus.toIntOrNull() in 1..180 && rounds.toIntOrNull() in 2..12 &&
            short.toIntOrNull() in 1..60 && long.toIntOrNull() in short.toInt()..120
        Text(if(valid)"每轮到点自动保存。每组最后一轮后安排长休息，长休息或长时间休眠后手动继续。"
            else "专注 1–180 分钟，每组 2–12 轮，短休 1–60 分钟，长休不少于短休且最多 120 分钟。",fontSize=13.sp,color=Muted)
        Row {
            TextButton({focus="25";rounds="4";short="5";long="15";auto=false}){Text("恢复默认")}
            Button({
                val value=Plan(focus.toInt(),short.toInt(),long.toInt(),rounds.toInt(),auto)
                store.device {it.copy(plan=value,pomodoro=true)}
                close()
            },Modifier.weight(1f),enabled=valid){Text("保存计划")}
        }
    }
}

@Composable
fun PresetSheet(s:FocusState,store:FocusStore,hasPhoto:Boolean,sound:String,set:(String)->Unit,close:()->Unit) {
    val d=s.device
    var name by rememberSaveable { mutableStateOf("") }
    var confirm by remember {mutableStateOf<Pair<String,String>?>(null)}
    fun snapshot(title:String)=Preset(title,s.category,s.down,s.minutes,d.pomodoro,d.plan,d.scene,sound,d.volume)
    Sheet("专注预设",close) {
        d.presets.forEach { p->
            Row(verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable {
                    if(p.scene.id=="custom" && !hasPhoto) store.message("请先在壁纸设置中选择图片")
                    else {
                        store.update { old->
                            old.copy(category=p.category,categories=if(p.category.isEmpty() || p.category in old.categories)old.categories else old.categories+p.category,
                                down=p.down,minutes=p.minutes,device=old.device.copy(pomodoro=p.pomodoro,plan=p.plan,scene=p.scene,volume=p.volume))
                        }
                        set(p.sound);close()
                    }
                }) {
                    Text(p.name,fontWeight=FontWeight.Bold)
                    val timer=if(p.pomodoro)"循环钟 ${p.plan.focus} × ${p.plan.rounds}" else if(p.down)"${p.minutes}分钟" else "正计时"
                    Text("${p.category.categoryLabel()} · $timer\n${scenes[p.scene.id]} · ${p.sound}",fontSize=12.sp,color=Muted)
                }
                IconButton({confirm="更新" to p.name}){Glyph(R.drawable.ic_pencil,"更新预设",16)}
                IconButton({confirm="删除" to p.name}){Glyph(R.drawable.ic_trash_2,"删除预设",16)}
            }
            HorizontalDivider()
        }
        Text("保存当前配置",fontWeight=FontWeight.Bold)
        Text("保存分类、计时方式、壁纸和环境音。点预设切换后手动开始。自定义图片始终使用最新一张。",color=Muted,fontSize=13.sp)
        OutlinedTextField(name,{if(it.length<=18) name=it},Modifier.fillMaxWidth(),singleLine=true,label={Text("预设名称")})
        Button({val p=snapshot(name.trim());store.device { it.copy(presets=it.presets+p) };name=""},
            Modifier.fillMaxWidth(),enabled=name.isNotBlank() && d.presets.none {it.name==name.trim()}){Text("保存预设")}
    }
    confirm?.let { (action,title)->
        AlertDialog({confirm=null},title={Text("$action「$title」？")},
            text={Text(if(action=="更新")"以当前配置替换这个预设。" else "删除后无法撤销。")},
            confirmButton={TextButton({
                val replacement=snapshot(title)
                store.device { old-> old.copy(presets=old.presets.mapNotNull {
                    if(it.name!=title)it else if(action=="更新")replacement else null
                }) }
                confirm=null
            }){Text("确认$action")}},dismissButton={TextButton({confirm=null}){Text("取消")}})
    }
}

@Composable
fun DisplaySheet(store:FocusStore,device:Device,close:()->Unit,quotes:()->Unit) {
    var size by remember { mutableFloatStateOf(device.clockSize.toFloat()) }
    var alpha by remember { mutableFloatStateOf(device.opacity.toFloat()) }
    var color by remember { mutableIntStateOf(device.color) }
    var show by remember { mutableStateOf(device.showToday) }
    Sheet("沉浸设置",close) {
        Text("25:00",Modifier.align(Alignment.CenterHorizontally).background(Color(0xFF97857C),Round).padding(12.dp),
            fontSize=(size*.36f).sp,color=(if(color==0)Ink else clockColors[color]).copy(alpha/100))
        Text("字号 ${size.toInt()}%")
        Slider(size,{size=it},valueRange=65f..140f)
        Text("不透明度 ${alpha.toInt()}%")
        Slider(alpha,{alpha=it},valueRange=40f..100f)
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceEvenly,modifier=Modifier.fillMaxWidth()) {
            TextButton({color=0}){Text("自动")}
            for(i in 1..clockColors.lastIndex) Box(Modifier.size(30.dp).clip(CircleShape).background(clockColors[i])
                .border(if(color==i)3.dp else 1.dp,if(color==i)Accent else Muted,CircleShape).clickable {color=i})
        }
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("显示今日时长",Modifier.weight(1f));Switch(show,{show=it})
        }
        TextButton(quotes){Text("栖时寄语")}
        Button({val d=device.copy(clockSize=size.toInt(),opacity=alpha.toInt(),color=color,showToday=show)
            store.device { d };close()},Modifier.fillMaxWidth()){Text("应用")}
    }
}
