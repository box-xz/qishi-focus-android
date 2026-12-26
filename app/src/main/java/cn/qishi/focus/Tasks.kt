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
fun TaskEditor(task:Task?, s:FocusState, store:FocusStore, close:()->Unit, select:Boolean=false, created:(String)->Unit={}) {
    var title by rememberSaveable { mutableStateOf(task?.title ?: "") }
    var category by rememberSaveable { mutableStateOf(task?.category ?: s.category) }
    var estimate by rememberSaveable { mutableStateOf(task?.estimate?.takeIf { it>0 }?.toString() ?: "") }
    var remove by remember { mutableStateOf(false) }
    Sheet(if(task==null)"新建任务" else "编辑任务",close) {
        OutlinedTextField(title,{if(it.length<=100) title=it},Modifier.fillMaxWidth(),singleLine=true,label={Text("任务名称")})
        Categories(category,listOf("")+s.categories+category,Modifier.fillMaxWidth()){category=it}
        NumberBox("预计分钟，可分多次完成",estimate,Modifier.fillMaxWidth()){estimate=it}
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End) {
            if(task!=null) TextButton({remove=true}) {Text("删除任务")}
            Button({
                val row=Task(task?.id ?: UUID.randomUUID().toString(),title.trim(),category,estimate.toIntOrNull() ?: 0,
                    task?.done ?: false,task?.created ?: System.currentTimeMillis())
                store.update { old ->
                    if(task==null) old.copy(tasks=listOf(row)+old.tasks,category=if(select) row.category else old.category)
                    else old.copy(tasks=old.tasks.map { if(it.id==row.id) row else it })
                }
                close()
                if(task==null) created(row.id)
            },enabled=title.isNotBlank() && (estimate.isEmpty() || estimate.toIntOrNull() in 1..60000)) {Text("保存任务")}
        }
    }
    if(remove && task!=null) AlertDialog({remove=false},title={Text("删除任务？")},
        text={Text("关联的记录会保留时长、评分和备注。")},
        confirmButton={TextButton({store.update { it.unlink(task.id) };close()}){Text("确认删除")}},
        dismissButton={TextButton({remove=false}){Text("取消")}})
}

@Composable
fun TasksPage(s:FocusState,store:FocusStore,start:(Task)->Unit,history:(String)->Unit,back:()->Unit) {
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var editor by rememberSaveable { mutableStateOf<String?>(null) }
    val groups=remember(s.records) { s.records.groupBy { it.review?.taskId } }
    val pending=s.tasks.count { !it.done }
    val rows=s.tasks.filter { filter==2 || it.done==(filter==1) }
    Column(Modifier.panel().padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("专注任务",Modifier.weight(1f),fontWeight=FontWeight.Bold,fontSize=21.sp)
            Button({editor=""}) { Text("新建任务") }
        }
        Segments(listOf("待办 $pending","已完成 ${s.tasks.size-pending}","全部"),filter){filter=it}
        if (s.active!=null) TextButton(back){Text("正在计时 · 返回专注")}
        if(rows.isEmpty()) Text(if(filter==1)"暂时没有已完成的任务" else "写下下一件想做的事",Modifier.padding(vertical=28.dp),color=Muted)
        LazyColumn(Modifier.weight(1f,false)) {
            items(rows,key={it.id}) { t ->
                val linked=groups[t.id].orEmpty()
                val total=linked.sumOf { it.seconds }
                val locked=t.id==s.active?.taskId
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Checkbox(t.done,{ done->store.update { old->old.copy(tasks=old.tasks.map { if(it.id==t.id) it.copy(done=done) else it }) } },enabled=!locked)
                    Text(t.title,Modifier.weight(1f),fontWeight=FontWeight.SemiBold)
                    IconButton({editor=t.id},enabled=!locked){Glyph(R.drawable.ic_pencil,"编辑任务",16)}
                }
                Text(t.category.categoryLabel()+" · "+duration(total)+if(t.estimate>0)" / 预计${duration(t.estimate*60L)}" else "",
                    color=Muted,fontSize=13.sp)
                if(t.estimate>0) LinearProgressIndicator(progress={ (total/(t.estimate*60f)).coerceIn(0f,1f) },
                    modifier=Modifier.fillMaxWidth().padding(top=8.dp))
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    TextButton({history(t.id)},enabled=linked.isNotEmpty()){Text("${linked.size} 次专注")}
                    Spacer(Modifier.weight(1f))
                    if(!t.done) TextButton({if(locked) back() else start(t)},enabled=s.active==null || locked) {
                        Text(if(locked)"计时中" else "开始专注")
                    }
                }
                HorizontalDivider(color=Soft)
            }
        }
        if(rows.isNotEmpty()) Text("使用专注页当前的计时模式，勾选即完成任务。",fontSize=12.sp,color=Muted)
    }
    editor?.let { id->TaskEditor(s.tasks.find { it.id==id },s,store,{editor=null}){filter=0} }
}
