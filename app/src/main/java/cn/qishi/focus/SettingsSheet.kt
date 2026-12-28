package cn.qishi.focus

import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import java.time.LocalDate

@Composable
fun NumberBox(label: String, value: String, modifier: Modifier = Modifier, onChange: (String)->Unit) {
    OutlinedTextField(value, { if(it.length <= 12 && it.all { c -> c in '0'..'9' }) onChange(it) },
        modifier, label={ Text(label) }, singleLine=true, keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
}

@Composable
fun MinutesSheet(s: FocusState, store: FocusStore, close: ()->Unit) {
    var value by rememberSaveable { mutableStateOf(s.minutes.toString()) }
    Sheet("自定义时长",close) {
        NumberBox("目标时长（分钟）",value,Modifier.fillMaxWidth()) {value=it}
        Text("可设置 1 至 1440 分钟",color=Muted,fontSize=13.sp)
        Button({
            val n = value.toInt()
            store.update { it.copy(minutes=n) }
            close()
        },Modifier.fillMaxWidth(),enabled=value.toIntOrNull() in 1..1440) { Text("确定") }
    }
}

@Composable
fun CategorySheet(s: FocusState, store: FocusStore, close: ()->Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    Sheet("专注分类",close) {
        for (c in listOf("") + s.categories) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Row(Modifier.weight(1f).clickable { store.update { it.copy(category=c) }; close() }.padding(vertical=10.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    Glyph(R.drawable.ic_tag)
                    Text(c.categoryLabel(), Modifier.weight(1f),color=if(c == s.category) Accent else Ink)
                    if (c == s.category) Glyph(R.drawable.ic_check,"已选")
                }
                if(c.isNotEmpty()) IconButton({
                    store.update { it.copy(categories=it.categories - c,category=if(it.category==c) "" else it.category,
                        tasks=it.tasks.map { task-> if(task.category==c) task.copy(category="") else task }) }
                }) { Glyph(R.drawable.ic_x,"移除$c",16) }
            }
        }
        Text("移除分类会保留已有记录。",color=Muted,fontSize=13.sp)
        OutlinedTextField(name,{ if(it.length<=18) name=it },Modifier.fillMaxWidth(),label={Text("新分类名称")},singleLine=true)
        val c = name.trim()
        Button({
            store.update { it.copy(categories=(it.categories+c).distinct(),category=c) }
            close()
        },Modifier.fillMaxWidth(),enabled=c.isNotBlank() && c !in s.categories && c != "未分类") { Text("添加并选用") }
    }
}

@Composable
fun SettingsSheet(s: FocusState, store: FocusStore, visible: Boolean, close: ()->Unit, show:(String)->Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val resolver = context.contentResolver
    var backup by remember { mutableStateOf<FocusState?>(null) }
    var minutes by rememberSaveable { mutableStateOf(s.overtime.toString()) }
    var working by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var recovery by rememberSaveable { mutableStateOf(false) }
    val hasRecovery by produceState(false) { value=withContext(Dispatchers.IO){runCatching { store.hasRecovery() }.getOrDefault(false)} }
    val notifyEnabled = remember(visible) { context.getSystemService(NotificationManager::class.java).areNotificationsEnabled() }
    val exact = remember(visible) { context.exactEnabled() }
    val saveFile = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            working = true
            try {
                withContext(Dispatchers.IO) {
                    val text=if(recovery) requireNotNull(store.recovery()) else Backup.export(s)
                    requireNotNull(resolver.openOutputStream(uri,"wt")).bufferedWriter().use { it.write(text) }
                }
                store.message("备份已导出")
            } catch (_: Exception) { store.message("导出失败，请选择可写位置") }
            finally { working = false }
        }
    }
    val loadFile = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            working = true
            try {
                backup = withContext(Dispatchers.IO) {
                    requireNotNull(resolver.openInputStream(uri)).bufferedReader().use { reader ->
                        val data = StringBuilder()
                        val buf = CharArray(8192)
                        while(true) {
                            val n = reader.read(buf)
                            if(n < 0) break
                            require(data.length + n <= 8 * 1024 * 1024)
                            data.append(buf,0,n)
                        }
                        Backup.parse(data.toString(),s.dailyGoal)
                    }
                }
            } catch (_: Exception) { store.message("请使用有效的栖时 JSON 备份（最多 8 百万字符）") }
            finally { working = false }
        }
    }
    fun open(intent: Intent) {
        try { context.startActivity(intent) } catch (_: Exception) { store.message("请在手机设置中手动开启") }
    }
    Sheet("设置",{ if (!working) close() }) {
        Text("外观",style=MaterialTheme.typography.titleMedium)
        Segments(listOf("浅色","深色","跟随系统"),s.device.theme) { i->store.device { it.copy(theme=i) } }
        if(s.device.scene.lightText!=null)
            Text("当前壁纸指定了文字颜色。将壁纸文字设为「自动」即可跟随外观。",color=Muted,fontSize=13.sp)
        else if(s.device.scene.id=="night")
            Text("雪夜星空默认使用浅色文字。",color=Muted,fontSize=13.sp)
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            TextButton({show("壁纸")},enabled=!working) { Text("更换壁纸") }
            TextButton({show("沉浸设置")},enabled=!working) { Text("沉浸设置") }
        }
        OutlinedButton({show("栖时寄语")},Modifier.fillMaxWidth(),enabled=!working) { Text("栖时寄语") }
        OutlinedButton({show("每日目标")},Modifier.fillMaxWidth(),enabled=!working) {
            Text("每日目标 · "+duration(s.dailyGoal*60L))
        }
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("计时运行时保持屏幕常亮",Modifier.weight(1f),fontSize=14.sp)
            Switch(s.device.awake,{ enabled->store.device { it.copy(awake=enabled) } })
        }
        HorizontalDivider()
        Text("达标提醒",style=MaterialTheme.typography.titleMedium)
        Column {
            reminders.forEach { (key, label) ->
                Row(Modifier.fillMaxWidth().clickable { store.update { it.copy(reminder=key) } },
                    verticalAlignment=Alignment.CenterVertically) {
                    RadioButton(s.reminder == key,null,Modifier.padding(11.dp))
                    Text(label)
                }
            }
        }
        Row(verticalAlignment=Alignment.CenterVertically) {
            NumberBox("超时再提醒（分钟）",minutes,Modifier.weight(1f)) {minutes=it}
            TextButton({
                val n=minutes.toInt()
                store.update { it.copy(overtime=n) }
            },enabled=minutes.toIntOrNull() in 0..1440 && minutes.toIntOrNull()!=s.overtime) { Text("应用") }
        }
        Text("0 关闭，最多 1440 分钟。暂停时间不计入。",fontSize=13.sp,color=Muted)
        if (s.reminder != "silent") {
            if (!notifyEnabled) TextButton({ open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE,context.packageName)) }) { Text("开启系统通知") }
            if (!exact && android.os.Build.VERSION.SDK_INT >= 31) {
                Text("未允许精确闹钟，后台提醒可能延迟。",fontSize=13.sp,color=Muted)
                TextButton({open(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:"+context.packageName)))}) {
                    Text("允许精确提醒")
                }
            }
        }
        HorizontalDivider()
        Text("本机数据",style=MaterialTheme.typography.titleMedium)
        Text("JSON 备份含记录、任务、复盘、分类、每日目标和通用设置。壁纸、预设和运行中的计时仅留在手机。",color=Muted,fontSize=13.sp)
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            OutlinedButton({recovery=false;saveFile.launch("栖时备份-${LocalDate.now()}.json")},Modifier.weight(1f),enabled=!working) { Text("导出备份") }
            OutlinedButton({loadFile.launch(arrayOf("application/json","text/plain","application/octet-stream"))},
                Modifier.weight(1f),enabled=!working && s.active==null) { Text("恢复备份") }
        }
        if (s.active!=null) Text("结束当前专注后可恢复备份。",color=Muted,fontSize=13.sp)
        if (working) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (hasRecovery) TextButton({recovery=true;saveFile.launch("栖时覆盖前备份.json")},enabled=!working) { Text("导出上次覆盖前的备份") }
        Text("栖时专注 · Android "+remember {context.packageManager.getPackageInfo(context.packageName,0).versionName},
            color=Muted,fontSize=12.sp)
    }
    backup?.let { imported ->
        val merge=remember(s,imported){Merge(s,imported)}
        if(!confirm) Sheet("恢复备份",{backup=null}) {
            Text("新增 ${merge.added} 条记录、${merge.taskCount} 项任务、${merge.goalCount} 个长期目标、${merge.categories} 个分类")
            Text("重复 ${merge.duplicates} 项，冲突 ${merge.conflicts} 项。合并保留手机上的冲突版本和设置。",color=Muted)
            Button({store.restore(imported,false);backup=null;close()},Modifier.fillMaxWidth(),enabled=merge.state!=s){ Text("合并导入") }
            TextButton({confirm=true}) { Text("改为覆盖当前数据") }
        } else AlertDialog({confirm=false},title={Text("确认覆盖？")},
            text={Text("手机的 ${s.records.size} 条记录、${s.tasks.size} 项任务、${s.goals.size} 个长期目标、复盘及设置将替换为备份中的 ${imported.records.size} 条记录、${imported.tasks.size} 项任务、${imported.goals.size} 个长期目标、复盘及设置。保留最近一次覆盖前的副本。")},
            confirmButton={TextButton({store.restore(imported,true);backup=null;close()}){Text("确认覆盖")}},
            dismissButton={TextButton({confirm=false}){Text("返回")}})
    }
}
