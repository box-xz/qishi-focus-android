package cn.qishi.focus

import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.time.*
import java.util.UUID

@Composable
fun GoalPicker(goals:List<Goal>, selected:String?, choose:(String?)->Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({open=true},Modifier.fillMaxWidth()) {
            Text(goals.find { it.id==selected }?.title ?: "不关联长期目标",Modifier.weight(1f))
            Glyph(R.drawable.ic_chevron_down,null,15)
        }
        DropdownMenu(open,{open=false}) {
            DropdownMenuItem(text={Text("不关联长期目标")},onClick={open=false;choose(null)})
            goals.forEach { g ->
                DropdownMenuItem(text={Text(g.title)},onClick={open=false;choose(g.id)})
            }
        }
    }
}

@Composable
fun GoalsSheet(s:FocusState,today:LocalDate,store:FocusStore,close:()->Unit,addTask:(String)->Unit) {
    var edit by rememberSaveable { mutableStateOf<String?>(null) }
    val progress=remember(s.goals,s.tasks,s.records,today) { s.progress(today) }
    val id=edit
    if(id!=null) {
        val goal=s.goals.find { it.id==id }
        var title by rememberSaveable { mutableStateOf(goal?.title.orEmpty()) }
        var hours by rememberSaveable { mutableStateOf(goal?.hours?.toString().orEmpty()) }
        var due by rememberSaveable { mutableStateOf(goal?.due.orEmpty()) }
        var remove by remember { mutableStateOf(false) }
        Sheet(if(goal==null) "新建长期目标" else "编辑长期目标",{edit=null}) {
            OutlinedTextField(title,{if(it.length<=100) title=it},Modifier.fillMaxWidth(),singleLine=true,label={Text("目标名称")})
            NumberBox("目标小时数（1–100000）",hours,Modifier.fillMaxWidth()){hours=it}
            DateField("截止日期",due){ due=it }
            Text("设置截止日期后，按剩余天数计算每日建议用时，含今天和截止日。",color=Muted,fontSize=13.sp)
            Button({
                val row=Goal(goal?.id ?: UUID.randomUUID().toString(),title.trim(),hours.toInt(),due)
                store.update { old -> old.copy(goals=if(goal==null) listOf(row)+old.goals
                    else old.goals.map { if(it.id==row.id) row else it }) }
                edit=null
            },Modifier.fillMaxWidth(),enabled=title.isNotBlank() && hours.toIntOrNull() in 1..100000){Text("保存目标")}
            if(goal!=null) TextButton({remove=true}) { Text("删除目标") }
        }
        if(remove) AlertDialog({remove=false},title={Text("删除长期目标？")},text={Text("关联的任务、子任务和专注记录都会保留。")},
            confirmButton={TextButton({store.update { it.removeGoal(id) };edit=null}){Text("确认删除")}},
            dismissButton={TextButton({remove=false}){Text("取消")}})
        return
    }
    Sheet("长期目标",close) {
        Text("新建任务，或在编辑任务时关联目标。该任务全部已保存的专注时长都会计入。",color=Muted,fontSize=13.sp)
        Button({edit=""},Modifier.fillMaxWidth()){Text("新建长期目标")}
        progress.forEach { p ->
            val g=p.goal
            Column(Modifier.fillMaxWidth().background(Soft,RoundedCornerShape(16.dp)).padding(14.dp),
                verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text(g.title,Modifier.weight(1f),fontWeight=FontWeight.Bold)
                    Text(if(p.percent==0 && p.seconds>0) "<1%" else "${p.percent}%",color=Accent,fontWeight=FontWeight.Bold)
                }
                LinearProgressIndicator(progress={p.percent/100f},modifier=Modifier.fillMaxWidth())
                Text(duration(p.seconds)+" / ${g.hours}小时",fontSize=14.sp)
                if(g.due.isNotEmpty()) Text(g.due+" 截止",fontSize=13.sp,color=Muted)
                Text(when {
                    p.left==0L -> "目标已达成"
                    p.dailyMinutes==null && g.due.isNotEmpty() -> "已过期 · 还差 "+duration(p.left)
                    (p.dailyMinutes ?: 0)>1440 -> "剩余时间不足，建议调整截止日期"
                    else -> "还差 "+duration(p.left)+(p.dailyMinutes?.let { " · 每天约 "+duration(it*60) } ?: "")
                },color=Accent,fontSize=14.sp)
                if(p.projected!=null) Text("按过去 7 天日均，预计 ${p.projected} 完成",color=Muted,fontSize=12.sp)
                p.tasks.forEach { t -> Text((if(t.finished(today)) "✓  " else "○  ")+t.title,color=Muted,fontSize=13.sp) }
                Row {
                    TextButton({edit=g.id}) { Text("编辑目标") }
                    TextButton({addTask(g.id)}) { Text("添加任务") }
                }
            }
        }
    }
}

private fun clockLabel(n:Long)=(when(n/1440) { 0L->""; 1L->"次日 "; else->"+${n/1440}天 " })+
    LocalTime.ofSecondOfDay(n%1440*60).toString()

@Composable
fun AgendaSheet(s:FocusState,today:LocalDate,now:Moment,close:()->Unit,start:(Task)->Unit,back:()->Unit) {
    val context=LocalContext.current
    val prefs=remember { context.getSharedPreferences("agenda",0) }
    val saved=prefs.getString("date","")==today.toString()
    var rest by remember(today) { mutableIntStateOf(if(saved) prefs.getInt("rest",5) else 5) }
    var limit by remember(today) { mutableIntStateOf(if(saved) prefs.getInt("limit",1440) else 1440) }
    LaunchedEffect(today,rest,limit) {
        prefs.edit().putString("date",today.toString()).putInt("rest",rest).putInt("limit",limit).apply()
    }
    val minute=Instant.ofEpochMilli(now.wall).atZone(ZoneId.systemDefault()).toLocalTime().toSecondOfDay()/60
    val live=(s.active?.elapsed(now) ?: 0)/60000
    val slots=remember(s,today,minute,rest,live) { s.agenda(today,minute,rest,live*60) }
    Sheet("智能排程",close) {
        Text("从现在开始，优先安排进行中、已到期和高优先级任务。进度变化时自动重排。",color=Muted,fontSize=13.sp)
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("今天可用到",Modifier.weight(1f))
            TextButton({TimePickerDialog(context,{_,h,m -> limit=h*60+m },
                limit%1440/60,limit%60,true).show()}) {Text(if(limit==1440) "24:00" else clockLabel(limit.toLong()))}
            if(limit!=1440) TextButton({limit=1440}){Text("重置")}
        }
        val breaks=listOf(0,5,10,15)
        Text("任务间休息",fontSize=14.sp)
        Segments(breaks.map { if(it==0) "不休息" else "${it}分" },breaks.indexOf(rest)){rest=breaks[it]}
        if(slots.isEmpty()) Text("今天没有待安排的任务，可先将待办加入今天。",color=Muted)
        else {
            val end=slots.last().end
            Column(Modifier.fillMaxWidth().background(Soft,RoundedCornerShape(14.dp)).padding(14.dp)) {
                Text("预计 "+clockLabel(end)+" 完成",fontWeight=FontWeight.Bold,fontSize=19.sp)
                Text("剩余专注 "+duration(slots.sumOf { it.end-it.start }*60),fontSize=14.sp)
                if(end>limit) Text("超出可用时间 "+duration((end-limit)*60)+"，建议顺延。",color=Accent,fontSize=13.sp)
            }
            slots.forEachIndexed { i,slot ->
                if(i>0 && rest>0) Text("休息 ${rest} 分钟",color=Muted,fontSize=12.sp)
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(clockLabel(slot.start)+" – "+clockLabel(slot.end),color=Accent,fontSize=14.sp)
                        Text(slot.task.title,fontWeight=FontWeight.SemiBold)
                        val flags=listOfNotNull(if(slot.assumed) "预留 25 分钟" else null,
                            if(slot.end>limit) "超出时间" else null,
                            slot.due.takeIf { it.isNotEmpty() }?.plus(" 截止"))
                        if(flags.isNotEmpty()) Text(flags.joinToString(" · "),color=Muted,fontSize=12.sp)
                    }
                    if(s.active?.taskId==slot.task.id) TextButton(back){Text("返回计时")}
                    else TextButton({start(slot.task)},enabled=s.active==null){Text("开始")}
                }
            }
            Text("未估时或已用完预计时间的任务暂留 25 分钟。排程只作建议，开始时沿用当前计时模式。",color=Muted,fontSize=12.sp)
        }
    }
}
