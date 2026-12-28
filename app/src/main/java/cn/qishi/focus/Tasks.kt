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
import java.util.UUID
import java.time.LocalDate
import android.app.DatePickerDialog
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*

@Composable
fun TaskPicker(tasks:List<Task>, id:String?, modifier:Modifier=Modifier, empty:String="不关联任务", choose:(String?)->Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton({open=true},Modifier.fillMaxWidth(),contentPadding=PaddingValues(horizontal=10.dp)) {
            Text(tasks.find { it.id==id }?.title ?: empty,Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
            Glyph(R.drawable.ic_chevron_down,null,15)
        }
        DropdownMenu(open,{open=false}) {
            DropdownMenuItem(text={Text(empty)},onClick={open=false; choose(null)})
            tasks.forEach { t->DropdownMenuItem(text={Text(t.title+if(t.done) "（已完成）" else "")},onClick={open=false;choose(t.id)}) }
        }
    }
}

@Composable
fun ReviewInput(tasks:List<Task>, initial:Review?, onSave:((Review?)->Unit)?=null, footer:@Composable ColumnScope.(Review?)->Unit = {}) {
    var task by rememberSaveable { mutableStateOf(initial?.taskId) }
    var note by rememberSaveable { mutableStateOf(initial?.note ?: "") }
    var rating by rememberSaveable { mutableIntStateOf(initial?.rating ?: 0) }
    val draft=Review(task,note,rating).clean()
    Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
        if(tasks.isNotEmpty()) TaskPicker(tasks,task,Modifier.fillMaxWidth()){task=it}
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("专注度",fontSize=14.sp,modifier=Modifier.weight(1f))
            for(n in 1..5) Box(Modifier.size(37.dp,44.dp).clickable {rating=if(rating==n) 0 else n},contentAlignment=Alignment.Center) {
                Text(if(n<=rating) "★" else "☆",fontSize=24.sp,color=if(n<=rating) Accent else Muted,
                    modifier=Modifier.semantics { contentDescription="$n 分" })
            }
        }
        OutlinedTextField(note,{if(it.length<=500)note=it},Modifier.fillMaxWidth(),label={Text("复盘备注 · ${note.length}/500")},
            placeholder={Text("做完了什么？下次从哪里继续？")},minLines=2,maxLines=4)
        footer(draft)
        if(onSave!=null) Button({onSave(draft)},Modifier.fillMaxWidth()){Text("保存复盘")}
    }
}

@Composable
fun DateField(label:String, value:String, change:(String)->Unit) {
    val context=LocalContext.current
    val d=if(value.isEmpty()) LocalDate.now() else LocalDate.parse(value)
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Text(label,Modifier.weight(1f),fontSize=14.sp)
        TextButton({
            DatePickerDialog(context,{ _,y,m,day->change(LocalDate.of(y,m+1,day).toString()) },
                d.year,d.monthValue-1,d.dayOfMonth).show()
        }) { Text(if(value.isEmpty()) "未设置" else d.format(dateFormat)) }
        if(value.isNotEmpty()) IconButton({change("")}) { Glyph(R.drawable.ic_x,"清除"+label,15) }
    }
}

@Composable
fun TaskEditor(task:Task?, s:FocusState, store:FocusStore, close:()->Unit, select:Boolean=false, initialGoal:String?=null, created:(Task)->Unit={}) {
    var title by rememberSaveable { mutableStateOf(task?.title ?: "") }
    var category by rememberSaveable { mutableStateOf(task?.category ?: s.category) }
    var estimate by rememberSaveable { mutableStateOf(task?.estimate?.takeIf { it>0 }?.toString() ?: "") }
    var goalId by rememberSaveable { mutableStateOf(task?.goalId ?: initialGoal) }
    var checklist by rememberSaveable { mutableStateOf(task?.steps.orEmpty().joinToString("\n") { it.title }) }
    val titles=checklist.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val validSteps=titles.size<=30 && titles.all { it.length<=100 }
    val p=task?.schedule
    var day by rememberSaveable { mutableStateOf(p?.day ?: if(task==null) LocalDate.now().toString() else "") }
    var due by rememberSaveable { mutableStateOf(p?.due ?: "") }
    var priority by rememberSaveable { mutableIntStateOf(p?.priority ?: 1) }
    val periods=listOf(0,1,7)
    var interval by rememberSaveable { mutableIntStateOf(p?.interval ?: 0) }
    val start=if(interval>0 && day.isEmpty()) LocalDate.now().toString() else day
    val valid=due.isEmpty() || due>=start
    var remove by remember { mutableStateOf(false) }
    Sheet(if(task==null)"新建任务" else "编辑任务",close) {
        OutlinedTextField(title,{if(it.length<=100) title=it},Modifier.fillMaxWidth(),singleLine=true,label={Text("任务名称")})
        Categories(category,listOf("")+s.categories+category,Modifier.fillMaxWidth()){category=it}
        NumberBox("预计分钟，可分多次完成",estimate,Modifier.fillMaxWidth()){estimate=it}
        if(s.goals.isNotEmpty()) GoalPicker(s.goals,goalId){ goalId=it }
        OutlinedTextField(checklist,{checklist=it},Modifier.fillMaxWidth(),label={Text("子任务 · 每行一项")},maxLines=5,
            isError=!validSteps)
        if(!validSteps) Text("最多 30 项，每项最多 100 字",color=MaterialTheme.colorScheme.error)
        Column {
            DateField("计划日期",day){ day=it }
            DateField("截止日期",due){ due=it }
        }
        if(!valid) Text("截止日期不能早于计划日期",color=MaterialTheme.colorScheme.error)
        Text("重复",fontSize=14.sp)
        Segments(listOf("不重复","每天","每周"),periods.indexOf(interval)){interval=periods[it]}
        if(interval>0) Text("从计划日开始重复，未选日期则从今天开始。每次单独勾选，预计用时按每次计算。",color=Muted,fontSize=12.sp)
        Text("优先级",fontSize=14.sp)
        Segments(listOf("低","普通","高"),priority){priority=it}
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End) {
            if(task!=null) TextButton({remove=true}) {Text("删除任务")}
            Button({
                val row=Task(task?.id ?: UUID.randomUUID().toString(),title.trim(),category,estimate.toIntOrNull() ?: 0,
                    task?.done==true && interval==0,task?.created ?: System.currentTimeMillis(),
                    Schedule(start,due,interval,priority,p?.rank ?: 0,p?.checked ?: "",
                        if(p!=null && start==p.day && interval==p.interval && (due.isEmpty() || due>=p.defer)) p.defer else ""),goalId,task.editSteps(titles))
                store.update { old ->
                    if(task==null) old.copy(tasks=listOf(row)+old.tasks,category=if(select) row.category else old.category)
                    else old.copy(tasks=old.tasks.map { if(it.id==row.id) row else it })
                }
                close()
                if(task==null) created(row)
            },enabled=valid && validSteps && title.isNotBlank() && (estimate.isEmpty() || estimate.toIntOrNull() in 1..60000)) {Text("保存任务")}
        }
    }
    if(remove && task!=null) AlertDialog({remove=false},title={Text("删除任务？")},
        text={Text("关联的记录会保留时长、评分和备注。")},
        confirmButton={TextButton({store.update { it.unlink(task.id) };close()}){Text("确认删除")}},
        dismissButton={TextButton({remove=false}){Text("取消")}})
}

@Composable
fun TasksPage(s:FocusState,today:LocalDate,now:Moment,store:FocusStore,start:(Task)->Unit,history:(String)->Unit,back:()->Unit) {
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var editor by rememberSaveable { mutableStateOf<String?>(null) }
    var panel by rememberSaveable { mutableStateOf("") }
    var newGoal by rememberSaveable { mutableStateOf<String?>(null) }
    val goalNames=remember(s.goals) { s.goals.associate { it.id to it.title } }
    val groups=remember(s.records) { s.records.groupBy { it.review?.taskId } }
    val daily=remember(s.records,today) { s.records.filter { it.date()==today } }
    val planned=s.tasks.filter { it.planned(today) }
    val done=s.tasks.count { it.finished(today) }
    val rows=when(filter) {
        0 -> planned
        1 -> s.tasks.filterNot { it.finished(today) }
        2 -> s.tasks.filter { it.finished(today) }
        else -> s.tasks
    }.sortedWith(taskOrder(today))
    val list=rememberLazyListState()
    var target by remember { mutableIntStateOf(-1) }
    LaunchedEffect(filter) { list.scrollToItem(0) }
    Column(Modifier.panel().padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("今日计划",Modifier.weight(1f),fontWeight=FontWeight.Bold,fontSize=21.sp)
            Button({editor=""}) { Text("新建任务") }
        }
        val seconds=daily.sumOf { it.seconds }
        Column(Modifier.fillMaxWidth().background(Soft,RoundedCornerShape(16.dp)).padding(14.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                Text("已完成 "+planned.count { it.finished(today) }+" / "+planned.size+" 项",fontWeight=FontWeight.SemiBold)
                Text("${today.monthValue} 月 ${today.dayOfMonth} 日",fontSize=14.sp,color=Muted)
            }
            LinearProgressIndicator(progress={ (seconds/(s.dailyGoal*60f)).coerceIn(0f,1f) },modifier=Modifier.fillMaxWidth())
            Text("今日已专注 "+duration(seconds)+" / 目标 "+duration(s.dailyGoal*60L),fontSize=13.sp,color=Muted)
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            OutlinedButton({panel="goals"},Modifier.weight(1f)) { Text("长期目标") }
            OutlinedButton({panel="agenda"},Modifier.weight(1f)) { Text("智能排程") }
        }
        Row(Modifier.fillMaxWidth().clip(CircleShape).background(Soft).padding(4.dp)) {
            listOf("今日","待办","已完成","全部").forEachIndexed { i,label ->
                Box(Modifier.weight(1f).clip(CircleShape).background(if(filter==i) Paper else Color.Transparent)
                    .clickable { filter=i }.padding(vertical=9.dp),contentAlignment=Alignment.Center) {
                    Text(label,color=if(filter==i) Accent else Muted,fontSize=14.sp)
                }
            }
        }
        if(s.active!=null) TextButton(back){Text("正在计时 · 返回专注")}
        if(rows.isEmpty()) Text(when(filter) {
            0->if(s.tasks.size>done) "今天还没有安排，可从待办中加入任务" else "写下今天想做的事"
            2->"暂时没有已完成的任务"
            else->"暂无任务"
        },Modifier.padding(vertical=24.dp),color=Muted)
        LazyColumn(Modifier.weight(1f,false),state=list) {
            itemsIndexed(rows,key={_,t->t.id}) { index,t ->
                val linked=groups[t.id].orEmpty()
                val total=linked.sumOf { if(t.recurring && it.date()!=today) 0L else it.seconds }
                val locked=t.id==s.active?.taskId
                val checked=t.finished(today)
                val p=t.schedule ?: Schedule()
                Row(Modifier.fillMaxWidth().background(if(target==index) Soft else Color.Transparent),
                    verticalAlignment=Alignment.CenterVertically) {
                    if(rows.size>1) Box(Modifier.size(32.dp,46.dp).semantics { contentDescription="拖动排序"+t.title }
                        .pointerInput(rows,filter) {
                            var y=0f
                            detectDragGestures(onDragStart={
                                val item=list.layoutInfo.visibleItemsInfo.firstOrNull { it.index==index }
                                if(item!=null) { y=item.offset+item.size/2f; target=index }
                            },onDragEnd={
                                val to=target
                                target=-1
                                if(to>=0 && to!=index) store.update { it.reorder(rows,index,to) }
                            },onDragCancel={target=-1}) { change,amount->
                                change.consume()
                                y+=amount.y
                                list.layoutInfo.visibleItemsInfo.minByOrNull { kotlin.math.abs(it.offset+it.size/2f-y) }
                                    ?.index?.let { if(rows.getOrNull(it)?.finished(today)==checked) target=it }
                            }
                        },contentAlignment=Alignment.Center) { Text("≡",color=Muted,fontSize=23.sp) }
                    Checkbox(checked,{ value->store.update { old->old.changeTask(t.id) { it.mark(today,value) } } },enabled=!locked)
                    Text(t.title,Modifier.weight(1f),fontWeight=FontWeight.SemiBold,color=if(checked) Muted else Ink)
                    IconButton({editor=t.id},enabled=!locked){Glyph(R.drawable.ic_pencil,"编辑任务",16)}
                }
                goalNames[t.goalId]?.let { Text("目标 · "+it,color=Accent,fontSize=13.sp) }
                t.steps.forEachIndexed { n,step ->
                    val marked=step.done(t,today)
                    Row(Modifier.padding(start=32.dp),verticalAlignment=Alignment.CenterVertically) {
                        Checkbox(marked,{value ->
                            store.update { old -> old.copy(tasks=old.tasks.map { row ->
                                if(row.id!=t.id) row else row.copy(steps=row.steps.mapIndexed { i,item ->
                                    if(i!=n) item else item.copy(checked=if(value) today.toString() else "")
                                })
                            }) }
                        })
                        Text(step.title,color=if(marked) Muted else Ink,fontSize=14.sp)
                    }
                }
                val label=p.label(today,checked)
                if(label.isNotEmpty()) Text(label,color=Accent,fontSize=13.sp)
                Text((if(t.recurring)"今日 · " else "")+t.category.categoryLabel()+" · "+duration(total)+
                    if(t.estimate>0)" / 预计${duration(t.estimate*60L)}" else "",color=Muted,fontSize=13.sp)
                if(t.estimate>0) LinearProgressIndicator(progress={ (total/(t.estimate*60f)).coerceIn(0f,1f) },
                    modifier=Modifier.fillMaxWidth().padding(top=8.dp))
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    if(linked.isNotEmpty()) TextButton({history(t.id)}){Text("${linked.size} 次专注",fontSize=13.sp)}
                    if(!locked && !checked) {
                        if(t.planned(today) && (!t.recurring || p.due.isEmpty() || p.due>today.toString())) {
                            TextButton({store.update { old->old.changeTask(t.id) {
                                it.copy(schedule=p.copy(defer=today.plusDays(1).toString()))
                            } }}) { Text("移至明天",fontSize=13.sp) }
                        } else if(p.defer>today.toString()) {
                            TextButton({store.update { old->old.changeTask(t.id) {
                                it.copy(schedule=p.copy(defer=""))
                            } }}) { Text("撤销顺延",fontSize=13.sp) }
                        } else if(!t.planned(today) && !t.recurring) {
                            TextButton({store.update { old->old.changeTask(t.id) {
                                it.copy(schedule=p.copy(day=today.toString(),defer=""))
                            } }}) { Text("加入今天",fontSize=13.sp) }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    if(!checked) TextButton({if(locked) back() else start(t)},enabled=s.active==null || locked) {
                        Text(if(locked)"计时中" else "开始专注")
                    }
                }
                HorizontalDivider(color=Soft)
            }
        }
        if(rows.isNotEmpty()) Text(if(rows.size>1)"拖动左侧手柄排序，勾选即完成任务。" else "使用专注页当前的计时模式，勾选即完成任务。",fontSize=12.sp,color=Muted)
    }
    if(panel=="goals") GoalsSheet(s,today,store,{panel=""}) { newGoal=it;panel="";editor="" }
    if(panel=="agenda") AgendaSheet(s,today,now,{panel=""},{panel="";start(it)},{panel="";back()})
    editor?.let { id->TaskEditor(s.tasks.find { it.id==id },s,store,{editor=null;newGoal=null},initialGoal=newGoal){created->
        if(filter==2 || !created.planned(today)) filter=1
    } }
}
