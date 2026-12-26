package cn.qishi.focus

import android.app.DatePickerDialog
import android.app.TimePickerDialog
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import java.time.*
import java.util.UUID

private val palette = listOf(Color(0xFFEC784B),Color(0xFF509687),Color(0xFF8A7ABB),
    Color(0xFFE2A33F),Color(0xFF548CB8),Color(0xFFB76583),Color(0xFF85985D))

@Composable
private fun Heading(name: String, add: ()->Unit) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Text(name,Modifier.weight(1f),fontSize=22.sp,fontWeight=FontWeight.Bold)
        Button(add,contentPadding=PaddingValues(horizontal=16.dp)) { Glyph(R.drawable.ic_plus,null,16); Text(" 补录") }
    }
}

@Composable
fun Modifier.panel() = padding(vertical=8.dp).widthIn(max=650.dp).fillMaxWidth()
    .clip(Round).background(Paper.copy(.95f))

@Composable
fun StatsPage(s: FocusState, today: LocalDate, store: FocusStore) {
    var unit by rememberSaveable { mutableStateOf(Period.DAY) }
    var anchor by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val first = unit.first(anchor ?: today)
    val zone = ZoneId.systemDefault()
    val stats = remember(s.records,first,unit,zone) {
        val from = first.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = unit.shift(first,1).atStartOfDay(zone).toInstant().toEpochMilli()
        Summary(s.records.filter { it.start in from until to })
    }
    Column(Modifier.panel().verticalScroll(rememberScrollState()).padding(18.dp),
        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(13.dp)) {
        Heading("专注统计") { adding=true }
        Segments(Period.entries.map { it.label },unit.ordinal) { unit=Period.entries[it]; anchor=null }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,
            verticalAlignment=Alignment.CenterVertically) {
            IconButton({anchor=unit.shift(first,-1)}) { Glyph(R.drawable.ic_chevron_left,"上一期") }
            TextButton({anchor=null},contentPadding=PaddingValues(0.dp)) {
                Text(unit.heading(first),fontSize=if(unit==Period.WEEK) 13.sp else 15.sp,color=Ink)
            }
            IconButton({
                val next = unit.shift(first,1)
                anchor = if (next==unit.first(today)) null else next
            },enabled=first < unit.first(today)) { Glyph(R.drawable.ic_chevron_right,"下一期") }
        }
        Column(Modifier.fillMaxWidth().background(Soft, RoundedCornerShape(16.dp)).padding(15.dp),
            horizontalAlignment=Alignment.CenterHorizontally, verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Text("专注时长",color=Muted,fontSize=13.sp)
            Text(duration(stats.seconds),fontWeight=FontWeight.Bold,fontSize=23.sp)
            Text("共 ${stats.rows.size} 次   ·   目标完成率 ${stats.rate}",fontSize=14.sp)
        }
        if(unit==Period.WEEK) {
            val report=remember(s.records,s.dailyGoal,first,today,zone) { Weekly(s,first,today,zone) }
            WeeklyPanel(report,store)
        }
        if (stats.rows.isEmpty()) {
            Text("本期暂无专注记录",Modifier.padding(vertical=30.dp),color=Muted)
        } else {
            val buckets = remember(stats) {
                val values = LongArray(when(unit) {
                    Period.DAY -> 24
                    Period.WEEK -> 7
                    Period.MONTH -> first.lengthOfMonth()
                    Period.YEAR -> 12
                })
                for (r in stats.rows) {
                    val at = Instant.ofEpochMilli(r.start).atZone(zone)
                    val index = when(unit) {
                        Period.DAY -> at.hour
                        Period.WEEK -> at.dayOfWeek.value-1
                        Period.MONTH -> at.dayOfMonth-1
                        Period.YEAR -> at.monthValue-1
                    }
                    values[index] += r.seconds
                }
                values
            }
            var chosen by remember(buckets) { mutableIntStateOf(buckets.indices.maxBy { buckets[it] }) }
            val label = when(unit) {
                Period.DAY -> "${chosen}时"
                Period.WEEK -> "周"+"一二三四五六日"[chosen]
                Period.MONTH -> "${chosen+1}日"
                Period.YEAR -> "${chosen+1}月"
            }
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Text("时长分布",Modifier.weight(1f),fontWeight=FontWeight.Bold)
                Text("$label · "+duration(buckets[chosen]),color=Muted,fontSize=12.sp)
            }
            Row(Modifier.fillMaxWidth().height(90.dp)) {
                val peak = buckets.max().coerceAtLeast(1L)
                buckets.forEachIndexed { i, n ->
                    Box(Modifier.weight(1f).fillMaxHeight().clickable {chosen=i},contentAlignment=Alignment.BottomCenter) {
                        Box(Modifier.fillMaxWidth(.65f).fillMaxHeight((n.toFloat()/peak).coerceAtLeast(.025f))
                            .background(if(n==0L) Soft else if (i==chosen) Accent else Color(0xFFF4AA7F),CircleShape))
                    }
                }
            }
            Text("分类统计",Modifier.fillMaxWidth(),fontWeight=FontWeight.Bold)
            Canvas(Modifier.size(142.dp)) {
                var start = -90f
                stats.groups.forEachIndexed { i, (_,t) ->
                    val sweep = 360f*t/stats.seconds
                    drawArc(palette[i%palette.size],start,sweep,true)
                    start += sweep
                }
            }
            stats.groups.forEachIndexed { i,(name,seconds) ->
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(palette[i%palette.size],CircleShape))
                    Text(name.categoryLabel(),Modifier.padding(horizontal=7.dp).weight(1f),fontSize=14.sp)
                    Text(duration(seconds)+" · %.1f%%".format(100.0*seconds/stats.seconds),fontSize=13.sp)
                }
            }
            Text("按开始时间归入统计。已达标 ${stats.completed} / ${stats.goals} 次，自由计时不计入完成率。",color=Muted,fontSize=12.sp)
        }
    }
    if (adding) RecordEditor(null,s,store) { adding=false }
}

@Composable
fun Categories(selected: String?, values: List<String>, modifier: Modifier, choose: (String)->Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton({expanded=true},Modifier.fillMaxWidth(),contentPadding=PaddingValues(horizontal=10.dp)) {
            Text(selected?.categoryLabel() ?: "全部分类",Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
            Glyph(R.drawable.ic_chevron_down,null,15)
        }
        DropdownMenu(expanded,{expanded=false}) {
            values.distinct().forEach { c ->
                DropdownMenuItem(text={Text(c.categoryLabel())},onClick={expanded=false;choose(c)})
            }
        }
    }
}

@Composable
private fun DayPicker(date: LocalDate?, modifier: Modifier, choose: (LocalDate)->Unit) {
    val context = LocalContext.current
    OutlinedButton({
        val d = date ?: LocalDate.now()
        DatePickerDialog(context, {_,y,m,day-> choose(LocalDate.of(y,m+1,day))},
            d.year,d.monthValue-1,d.dayOfMonth).apply { datePicker.maxDate=System.currentTimeMillis() }.show()
    },modifier,contentPadding=PaddingValues(horizontal=6.dp)) {
        Text(date?.format(dateFormat) ?: "年/月/日",fontSize=13.sp)
        Spacer(Modifier.width(4.dp))
        Glyph(R.drawable.ic_calendar_days,"选择日期",15)
    }
}

@Composable
fun HistoryPage(s: FocusState, store: FocusStore, today: LocalDate, initialDay:LocalDate?=null,initialTask:String?=null) {
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var date by rememberSaveable { mutableStateOf(initialDay) }
    var task by rememberSaveable { mutableStateOf(initialTask) }
    var query by rememberSaveable { mutableStateOf("") }
    val names=remember(s.tasks){s.tasks.associate { it.id to it.title }}
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val zone = ZoneId.systemDefault()
    val rows = remember(s.records,date,category,zone,task,query,names) { s.records.filter {
        (date==null || it.date(zone)==date) && (category==null || it.category==category) &&
        (task==null || it.review?.taskId==task) && (query.isBlank() ||
            it.review?.note?.contains(query.trim(),true)==true || names[it.review?.taskId]?.contains(query.trim(),true)==true)
    }}
    val scores=remember(rows){rows.mapNotNull { it.review?.rating?.takeIf { score->score>0 } }}
    val listState = rememberLazyListState()
    LaunchedEffect(date, category,task,query) { listState.scrollToItem(0) }
    Column(Modifier.panel().padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Heading("专注记录") { editing="" }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Categories(category, s.records.map { it.category },Modifier.weight(1f)) {category=it}
            DayPicker(date,Modifier.weight(1.35f)) {date=it}
        }
        if(s.tasks.isNotEmpty() || s.records.any { it.review!=null } || query.isNotEmpty()) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                if(s.tasks.isNotEmpty()) TaskPicker(s.tasks,task,Modifier.weight(1f),"全部任务"){task=it}
                OutlinedTextField(query,{query=it},Modifier.weight(1.4f),singleLine=true,label={Text("任务或备注",fontSize=13.sp)})
            }
        }
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text("共 ${rows.size} 次 · ${duration(rows.sumOf { it.seconds })}",Modifier.weight(1f),color=Muted,fontSize=13.sp)
            if (category!=null || date!=null || task!=null || query.isNotEmpty()) TextButton({category=null;date=null;task=null;query=""}) { Text("重置") }
        }
        if(scores.isNotEmpty()) Text("平均专注度 %.1f / 5 · ${scores.size} 次评分".format(scores.average()),fontSize=13.sp,color=Accent)
        if(rows.isEmpty()) {
            Text(if(s.records.isEmpty()) "结束一次专注后，记录会显示在这里" else "没有匹配的记录",
                Modifier.align(Alignment.CenterHorizontally).padding(vertical=35.dp),fontSize=14.sp,color=Muted)
        } else LazyColumn(Modifier.weight(1f,fill=false),state=listState) {
            itemsIndexed(rows,key={_,row->row.id}) { i,r ->
                val d = r.date(zone)
                if(i==0 || rows[i-1].date(zone)!=d) {
                    Text(d.format(dateFormat)+(if(d==today) " · 今天" else ""),Modifier.padding(vertical=10.dp),fontWeight=FontWeight.Bold)
                }
                Row(Modifier.fillMaxWidth().clickable { editing=r.id }.padding(vertical=13.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(r.category.categoryLabel(),fontWeight=FontWeight.Medium,maxLines=1,overflow=TextOverflow.Ellipsis)
                        Text(Instant.ofEpochMilli(r.start).atZone(zone).format(timeFormat),fontSize=12.sp,color=Muted)
                    }
                    Column(horizontalAlignment=Alignment.End) {
                        Text(duration(r.seconds),fontSize=14.sp)
                        Text(when { r.target==0L -> "自由计时"; r.reached -> "已达标"; else -> "未达标" },
                            fontSize=12.sp,color=if(r.reached) Color(0xFF287866) else Muted)
                    }
                    Glyph(R.drawable.ic_pencil,"编辑记录",15)
                }
                r.review?.let { review ->
                    Column(Modifier.fillMaxWidth().clickable { editing=r.id }.padding(bottom=10.dp)) {
                        val info=listOfNotNull(names[review.taskId],if(review.rating>0) "★ ${review.rating} / 5" else null)
                        if(info.isNotEmpty()) Text(info.joinToString(" · "),fontSize=13.sp,color=Accent)
                        if(review.note.isNotEmpty()) Text(review.note,fontSize=14.sp,maxLines=3,overflow=TextOverflow.Ellipsis)
                    }
                }
                HorizontalDivider(color=Soft)
            }
        }
    }
    editing?.let { id -> RecordEditor(s.records.find { it.id==id },s,store,date,task) {editing=null} }
}

@Composable
fun RecordEditor(record: Record?, s: FocusState, store: FocusStore, day:LocalDate?=null,taskId:String?=null, close: ()->Unit) {
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()
    var start by rememberSaveable { mutableStateOf(record?.let { Instant.ofEpochMilli(it.start).atZone(zone).toLocalDateTime() }
        ?: (day ?: LocalDate.now()).atTime(LocalTime.now())) }
    var category by rememberSaveable { mutableStateOf(record?.category ?: s.tasks.find { it.id==taskId }?.category ?: s.category) }
    var minutes by rememberSaveable { mutableStateOf(((record?.seconds ?: 1500)/60).toString()) }
    var seconds by rememberSaveable { mutableStateOf(((record?.seconds ?: 0)%60).toString()) }
    var goal by rememberSaveable { mutableStateOf(record?.target?.takeIf {it>0}?.let {(it/60).toString()} ?: "") }
    var deleting by remember { mutableStateOf(false) }
    Sheet(if(record==null) "补录专注" else "编辑记录",close) {
        Text("开始时间",color=Muted,fontSize=13.sp)
        Row(horizontalArrangement=Arrangement.spacedBy(5.dp)) {
            DayPicker(start.toLocalDate(),Modifier.weight(1.4f)) { start=it.atTime(start.toLocalTime()) }
            OutlinedButton({
                TimePickerDialog(context,{_,h,m->start=start.withHour(h).withMinute(m).withSecond(0).withNano(0)},
                    start.hour,start.minute,true).show()
            },Modifier.weight(1f),contentPadding=PaddingValues(4.dp)) { Text(start.format(timeFormat),fontSize=13.sp) }
        }
        Categories(category,listOf("")+s.categories+category,Modifier.fillMaxWidth()) {category=it}
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            NumberBox("实际时长（分）",minutes,Modifier.weight(1.6f)){minutes=it}
            NumberBox("秒",seconds,Modifier.weight(1f)){seconds=it}
        }
        NumberBox("目标分钟，留空表示无目标",goal,Modifier.fillMaxWidth()){goal=it}
        val millis=start.atZone(zone).toInstant().toEpochMilli()
        val total=(minutes.toLongOrNull() ?: 0)*60+(seconds.toIntOrNull() ?: 0)
        val valid=minutes.isNotEmpty() && seconds.toIntOrNull() in 0..59 && total>0 &&
            (goal.isEmpty() || goal.toIntOrNull() in 1..1440) && millis>=0
        if(!valid) Text("请检查日期和时长，实际时长至少 1 秒，目标为 1 至 1440 分钟。",color=Accent,fontSize=13.sp)
        ReviewInput(s.tasks,if(record!=null) record.review else taskId?.let {Review(it)}) { review->
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End) {
            if(record!=null) TextButton({deleting=true}) { Text("删除") }
            Button({
                if (millis>System.currentTimeMillis()) store.message("开始时间不能晚于现在")
                else {
                    val entry=Record(record?.id ?: UUID.randomUUID().toString(),millis,total,(goal.toLongOrNull() ?: 0)*60,category,review)
                    store.update { state -> state.copy(records=(state.records.filterNot { it.id==entry.id }+entry).sortedByDescending { it.start }) }
                    close()
                }
            },enabled=valid) { Text("保存") }
        }
        }
    }
    if (deleting && record!=null) AlertDialog({deleting=false},title={Text("删除这条记录？")},
        text={Text("删除后无法撤销。")},confirmButton={TextButton({
            store.update { state-> state.copy(records=state.records.filterNot { it.id==record.id }) }
            close()
        }) { Text("确认删除") }},dismissButton={TextButton({deleting=false}) { Text("取消") }})
}
