package cn.qishi.focus

import android.Manifest
import android.app.NotificationManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.util.UUID
import kotlin.math.abs

import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

val Ink:Color @Composable get() = MaterialTheme.colorScheme.onSurface
val Accent:Color @Composable get() = MaterialTheme.colorScheme.primary
val Muted:Color @Composable get() = MaterialTheme.colorScheme.outline
val Paper:Color @Composable get() = MaterialTheme.colorScheme.surface
val Peach:Color @Composable get() = MaterialTheme.colorScheme.secondaryContainer
val Soft:Color @Composable get() = MaterialTheme.colorScheme.surfaceVariant
val Round = RoundedCornerShape(23.dp)

class MainActivity : ComponentActivity() {
    private val store by lazy { (application as FocusApp).store }
    private var foreground by mutableStateOf(false)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by store.state.collectAsState()
            val failed by store.failed.collectAsState()
            val device=state?.device ?: Device()
            val scene=device.scene
            val dark=scene.usesLightText(device.theme,isSystemInDarkTheme())
            val colors=if(dark) darkColorScheme(primary=Color(0xFFFFAC80),onPrimary=Color(0xFF38231A),
                surface=Color(0xFF202634),onSurface=Color(0xFFFFF6EC),outline=Color(0xFFC5C6D1),
                secondaryContainer=Color(0xFF51372F),surfaceVariant=Color(0xFF353D50))
            else lightColorScheme(primary=Color(0xFFC44B26),onPrimary=Color.White,
                surface=Color(0xFFFFFCF7),onSurface=Color(0xFF392E35),outline=Color(0xFF796662),
                secondaryContainer=Color(0xFFFFE6D7),surfaceVariant=Color(0xFFF6EAE0))
            var photo by remember { mutableStateOf<Bitmap?>(null) }
            LaunchedEffect(Unit) { photo=withContext(Dispatchers.IO) {
                if(photo().isFile) BitmapFactory.decodeFile(photo().path) else null
            } }
            SideEffect {
                val control=WindowCompat.getInsetsController(window,window.decorView)
                control.isAppearanceLightStatusBars=!dark
                control.isAppearanceLightNavigationBars=!dark
            }
            MaterialTheme(colorScheme=colors) {
                CompositionLocalProvider(LocalContentColor provides Ink) {
                    Box(Modifier.fillMaxSize()) {
                        Backdrop(scene,dark,photo)
                        state?.let { FocusRoot(it,store,foreground,photo){bitmap->photo=bitmap} }
                        if (state == null && !failed) CircularProgressIndicator(Modifier.align(Alignment.Center))
                        if (failed) Button({store.check()},Modifier.align(Alignment.Center)) { Text("本地数据读写失败，点击重试") }
                    }
                }
            }
        }
    }
    override fun onResume() { super.onResume(); foreground = true; store.check() }
    override fun onPause() { foreground = false; super.onPause() }
}

@Composable
fun Glyph(icon: Int, description: String? = null, size: Int = 19) {
    Icon(painterResource(icon), description, Modifier.size(size.dp))
}

@Composable
fun MainButton(title: String, icon: Int, modifier: Modifier = Modifier, action: () -> Unit) {
    Row(modifier.height(54.dp).clip(CircleShape).background(Brush.horizontalGradient(
        listOf(Color(0xFFF68A4E),Color(0xFFE46037)))).clickable(onClick=action).padding(horizontal=14.dp),
        horizontalArrangement=Arrangement.Center, verticalAlignment=Alignment.CenterVertically) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Glyph(icon)
            Spacer(Modifier.width(7.dp))
            Text(title, fontSize=17.sp, fontWeight=FontWeight.Bold)
        }
    }
}

@Composable
fun Segments(labels: List<String>, index: Int, onPick: (Int) -> Unit) {
    Row(Modifier.clip(CircleShape).background(Soft.copy(.95f)).padding(4.dp)) {
        labels.forEachIndexed { i, title ->
            val chosen = i == index
            Box(Modifier.clip(CircleShape).background(if(chosen) Paper else Color.Transparent)
                .clickable { onPick(i) }.padding(horizontal=if(labels.size==2) 18.dp else 11.dp, vertical=9.dp)) {
                Text(title, color=if(chosen) Accent else Muted, fontSize=14.sp, fontWeight=FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun Sheet(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(close, properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Column(Modifier.padding(16.dp).widthIn(max=430.dp).fillMaxWidth().clip(Round).background(Paper)
            .verticalScroll(rememberScrollState()).padding(22.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(title,Modifier.weight(1f),fontWeight=FontWeight.Bold,fontSize=21.sp)
                IconButton(close) { Glyph(R.drawable.ic_x,"关闭") }
            }
            content()
        }
    }
}


@Composable
fun FocusRoot(s:FocusState,store:FocusStore,visible:Boolean,photo:Bitmap?,onPhoto:(Bitmap?)->Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var popup by rememberSaveable { mutableStateOf("") }
    var zen by rememberSaveable { mutableStateOf(false) }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    var historyVisit by rememberSaveable { mutableIntStateOf(0) }
    var historyDay by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var historyTask by rememberSaveable { mutableStateOf<String?>(null) }
    var sound by rememberSaveable { mutableStateOf("关闭") }
    var reviewId by rememberSaveable { mutableStateOf<String?>(null) }
    val close={popup=""}
    val context=LocalContext.current
    val quotes by produceState<QuoteStore?>(null) {
        value=withContext(Dispatchers.IO) { QuoteStore(context.applicationContext,readQuotes(context)) }
    }
    val quoteStart=s.active?.takeUnless { it.cycle?.onBreak==true }?.start
    LaunchedEffect(quoteStart,quotes,quotes?.prefs?.enabled,quotes?.prefs?.current) {
        if(quoteStart!=null) quotes?.select(quoteStart)
    }
    val view=LocalView.current
    val a=s.active
    val activeTask=if(a!=null) a.taskId else chosen
    val d=s.device
    var now by remember {mutableStateOf(moment(store.boot))}
    val zone=java.time.ZoneId.systemDefault()
    val today=java.time.Instant.ofEpochMilli(now.wall).atZone(zone).toLocalDate()
    val task=s.tasks.find { it.id==activeTask && (a!=null || !it.finished(today)) }
    val habits=remember(s.records,today,s.dailyGoal,zone){Habits(s.records,today,s.dailyGoal*60L,zone)}
    val canAnnounce=visible && !zen && popup.isEmpty() && tab==0 && (a==null || a.cycle?.onBreak==true)
    var pendingMedals by rememberAchievementNotice(habits.achievements,canAnnounce,popup=="我的成就")
    val request=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if(!it) store.message("未开启通知，仍可在应用内查看计时")
    }
    fun start(row:Task?,useCategory:Boolean=false) {
        if(a!=null)return
        if((s.down || d.pomodoro) && s.reminder!="silent" && Build.VERSION.SDK_INT>=33 &&
            !context.getSystemService(NotificationManager::class.java).areNotificationsEnabled())
            request.launch(Manifest.permission.POST_NOTIFICATIONS)
        val stamp=moment(store.boot)
        now=stamp
        chosen=row?.id
        tab=0
        store.update { old->
            val base=if(useCategory && row!=null) old.copy(category=row.category.takeIf { it in old.categories } ?: "") else old
            base.start(stamp,row?.id)
        }
    }
    fun pick(t:Task?) {
        chosen=t?.id
        if(t!=null) store.update { old->old.copy(category=t.category.takeIf { it in old.categories } ?: "") }
        close()
    }
    fun navigate(page:Int,day:LocalDate?=null,id:String?=null) {
        if(page==4) historyVisit++
        historyDay=day;historyTask=id;tab=page
    }
    LaunchedEffect(visible,a,s.overtime) {
        while(visible) {
            now=moment(store.boot)
            if(a!=null && a.due(now,s.overtime)>0) store.check()
            delay(if(a?.since!=null)250L else 5000L)
        }
    }
    Ambience(sound,d.volume,visible){ sound="关闭";store.message("环境音播放失败") }
    DisposableEffect(d.awake,visible,a?.since) {
        view.keepScreenOn=d.awake && visible && a?.since!=null
        onDispose { view.keepScreenOn=false }
    }
    DisposableEffect(zen,visible) {
        val controller=WindowCompat.getInsetsController((context as MainActivity).window,view)
        if(zen && visible) {
            controller.systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { if(zen) controller.show(WindowInsetsCompat.Type.systemBars()) }
    }
    BackHandler((tab!=0 || zen) && popup.isEmpty()){zen=false;tab=0}
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal=14.dp),
        horizontalAlignment=Alignment.CenterHorizontally) {
        if(!zen) Row(Modifier.fillMaxWidth().height(54.dp),verticalAlignment=Alignment.CenterVertically) {
            Image(painterResource(R.drawable.sunset),null,Modifier.size(28.dp))
            Text("栖时专注",Modifier.padding(start=6.dp).weight(1f),fontWeight=FontWeight.Bold,fontSize=18.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
            IconButton({popup="我的成就"}){Glyph(R.drawable.ic_medal,"我的成就",22)}
            IconButton({popup="壁纸"}){Glyph(R.drawable.ic_image,"更换壁纸",21)}
            IconButton({popup="声音"}){Glyph(R.drawable.ic_headphones,"环境音",21)}
            IconButton({popup="设置"}){Glyph(R.drawable.ic_settings,"设置",21)}
        }
        Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.TopCenter) {
            when(tab) {
                0-> TimerPage(s,now,habits,task,store,quotes,zen,{zen=!zen},{name->
                    if(name=="复盘")reviewId=a?.cycle?.lastId
                    popup=name
                },{navigate(it)},notice={
                    if(canAnnounce) AchievementNotice(pendingMedals,{pendingMedals=emptyList()}) { popup="我的成就" }
                }){start(task)}
                1-> TasksPage(s,today,now,store,{start(it,true)},{navigate(4,id=it)},{navigate(0)})
                2-> StatsPage(s,today,store)
                3-> CalendarPage(habits,{popup="每日目标"}){navigate(4,day=it)}
                4-> key(historyVisit) { HistoryPage(s,store,today,historyDay,historyTask) }
            }
        }
        if(!zen) Row(Modifier.widthIn(max=560.dp).fillMaxWidth().padding(vertical=6.dp).clip(Round)
            .background(Paper.copy(.96f)).padding(vertical=5.dp)) {
            val pages=listOf("专注" to R.drawable.ic_timer,"任务" to R.drawable.ic_tasks,"统计" to R.drawable.ic_chart_column,
                "日历" to R.drawable.ic_calendar_days,"记录" to R.drawable.ic_history)
            pages.forEachIndexed { i,(label,icon)->
                val color=if(i==tab)Accent else Muted
                Column(Modifier.weight(1f).clip(Round).background(if(tab==i) Peach else Color.Transparent)
                    .clickable {navigate(i)}.padding(vertical=6.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                    CompositionLocalProvider(LocalContentColor provides color) {
                        Box {
                            Glyph(icon)
                            if(i==0 && tab!=0 && a!=null) Box(Modifier.align(Alignment.TopEnd).size(6.dp).background(Accent,CircleShape))
                        }
                        Text(label,fontSize=12.sp,fontWeight=FontWeight.SemiBold)
                    }
                }
            }
        }
    }
    when(popup) {
        "我的成就"->AchievementGallery(habits.achievements,close){navigate(4,day=it)}
        "栖时寄语"->quotes?.let { QuoteSettings(it,quoteStart,close) }
        "设置"->SettingsSheet(s,store,visible,close){popup=it}
        "壁纸"->WallpaperSheet(s,store,photo,onPhoto,close)
        "声音"->SoundSheet(d,store,sound,{sound=it},close)
        "沉浸设置"->DisplaySheet(store,d,close){popup="栖时寄语"}
        "预设"->PresetSheet(s,store,photo!=null,sound,{sound=it},close)
        "每日目标"->GoalSheet(s,store,close)
        "循环钟设置"->PlanSheet(s,store,close)
        "专注分类"->CategorySheet(s,store,close)
        "自定义时长"->MinutesSheet(s,store,close)
        "关联任务"->Sheet("关联任务",close) {
            TextButton({pick(null)}){Text("不关联任务")}
            s.tasks.filterNot {it.finished(today)}.forEach {t->
                Row(Modifier.fillMaxWidth().clickable {pick(t)}.padding(vertical=9.dp)) {
                    Text(t.title,Modifier.weight(1f))
                    if(t.id==chosen) Glyph(R.drawable.ic_check)
                }
            }
            Button({popup="新建任务"},Modifier.fillMaxWidth()){Text("新建任务")}
        }
        "新建任务"->TaskEditor(null,s,store,close,select=true){chosen=it.id}
        "复盘"->Sheet("专注复盘",close) {
            val row=s.records.find { it.id==reviewId }
            if(row==null) Text("这条记录已删除")
            else {
                Text(row.category.categoryLabel()+" · "+duration(row.seconds))
                ReviewInput(s.tasks,row.review,onSave={review->
                    store.update { old->old.copy(records=old.records.map { if(it.id==row.id) it.copy(review=review) else it }) }
                    close()
                })
            }
        }
        "结束专注"->if(a!=null && a.since==null && a.cycle?.onBreak!=true) Sheet(popup,close) {
            val t=a.accrued/1000
            Text(duration(t),Modifier.fillMaxWidth(),fontWeight=FontWeight.Bold,fontSize=26.sp,textAlign=TextAlign.Center)
            Text(a.category.categoryLabel()+" · "+when {
                a.target==0L -> "自由计时"
                t>=a.target -> "已达标"
                else -> "未达标"
            },Modifier.fillMaxWidth(),color=Muted,textAlign=TextAlign.Center)
            ReviewInput(s.tasks,a.taskId?.let {Review(it)}) { review->
                var complete by rememberSaveable(review?.taskId){mutableStateOf(false)}
                if(s.tasks.any {it.id==review?.taskId && !it.finished(today)}) Row(verticalAlignment=Alignment.CenterVertically) {
                    Checkbox(complete,{complete=it});Text("同时完成这项任务")
                }
                fun finish(save:Boolean) {
                    val done=complete
                    store.update { it.finish(UUID.randomUUID().toString(),save,review,done) }
                    if(done && save) chosen=null
                    zen=false
                    close()
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                    TextButton({finish(false)}){Text("放弃记录")}
                    Button({finish(true)},enabled=t>0){Text("保存记录")}
                }
            }
        } else if(a?.cycle?.onBreak==true || a==null) LaunchedEffect(a){close()}
    }
}

@Composable
fun TimerPage(s:FocusState,now:Moment,h:Habits,task:Task?,store:FocusStore,quotes:QuoteStore?,zen:Boolean,toggleZen:()->Unit,
              show:(String)->Unit,navigate:(Int)->Unit,notice:@Composable ()->Unit,start:()->Unit) {
    val a=s.active
    val c=a?.cycle
    val d=s.device
    val seconds=(a?.elapsed(now) ?: 0)/1000
    val goal=a?.target ?: when { d.pomodoro->d.plan.focus*60L;s.down->s.minutes*60L;else->0L }
    val reached=c==null && goal>0 && seconds>=goal
    val paused=a!=null && a.since==null
    val text=(if(reached)"+" else "")+digits(if(c!=null) (goal-seconds).coerceAtLeast(0) else abs(goal-seconds))
    var quiet by remember { mutableStateOf(false) }
    var touch by remember { mutableIntStateOf(0) }
    LaunchedEffect(a,zen,touch) {
        quiet=false
        if(zen && a?.since!=null) {delay(3000);quiet=true}
    }
    val showControls=!zen || !quiet || paused || a==null
    BoxWithConstraints(Modifier.fillMaxSize().clickable(enabled=zen,indication=null,interactionSource=null){quiet=false;touch++}) {
        val height=maxHeight
        val width=maxWidth
        val fit=width.value/(text.length*.61f+.25f)
        val size=if(zen) minOf(fit,fit*.83f*d.clockSize/100) else minOf(fit*.92f,98f,height.value*.165f)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min=height).padding(vertical=8.dp),
            horizontalAlignment=Alignment.CenterHorizontally) {
            if(zen) {
                Row(Modifier.fillMaxWidth().height(48.dp),verticalAlignment=Alignment.CenterVertically) {
                    if(showControls) {
                        TextButton(toggleZen){Text("退出沉浸")}
                        Spacer(Modifier.weight(1f))
                        IconButton({show("壁纸")}){Glyph(R.drawable.ic_image,"更换壁纸")}
                        IconButton({show("声音")}){Glyph(R.drawable.ic_headphones,"环境音")}
                        IconButton({show("沉浸设置")}){Glyph(R.drawable.ic_settings,"沉浸设置")}
                    }
                }
                Spacer(Modifier.weight(1f))
                Text(task?.title ?: (a?.category ?: s.category).categoryLabel(),maxLines=1,overflow=TextOverflow.Ellipsis,
                    fontSize=21.sp,fontWeight=FontWeight.SemiBold)
            } else {
                Spacer(Modifier.weight(.15f))
                if(a==null) Segments(listOf("倒计时","正计时","循环钟"),if(d.pomodoro)2 else if(s.down)0 else 1){i->
                    store.update { it.copy(down=if(i==2)it.down else i==0,device=it.device.copy(pomodoro=i==2)) }
                }
            }
            if(a!=null) {
                val status=when {
                    c?.ready==true -> if(c.last)"本组完成" else "休息结束 · 准备第 ${c.nextRound} 轮"
                    paused -> "已暂停"
                    c?.onBreak==true -> if(c.last)"长休息" else "短休息"
                    reached -> "已达标 · 超时计时中"
                    goal>0 -> "专注中"
                    else -> "自由专注中"
                }
                val prefix=if(c!=null && !c.ready)"第 ${c.round} / ${c.plan.rounds} 轮 · " else ""
                Text(prefix+status,Modifier.padding(vertical=10.dp),color=Accent,fontWeight=FontWeight.Bold)
            }
            Spacer(Modifier.height(12.dp))
            val editable=a==null && (s.down || d.pomodoro)
            val editLabel=if(d.pomodoro)"循环钟设置" else "自定义时长"
            Box(Modifier.fillMaxWidth().clickable(enabled=editable && !zen){show(editLabel)},contentAlignment=Alignment.Center) {
                val color=if(zen && d.color!=0) clockColors[d.color] else Ink
                Text(text,fontSize=with(LocalDensity.current){ size.dp.toSp() },letterSpacing=(-1).sp,
                    color=color.copy(alpha=if(zen)d.opacity/100f else 1f),
                    fontWeight=FontWeight.Medium,maxLines=1,style=androidx.compose.ui.text.TextStyle(fontFeatureSettings="tnum"))
                if(editable && !zen) Box(Modifier.align(Alignment.CenterEnd).padding(top=26.dp)) {Glyph(R.drawable.ic_pencil,editLabel,16)}
            }
            if(a!=null && c?.onBreak!=true && quotes!=null) FocusQuote(quotes,a.start,zen)
            Spacer(Modifier.height(12.dp))
            if(!zen) {
                when {
                    a==null && d.pomodoro -> OutlinedButton({show("循环钟设置")},contentPadding=PaddingValues(horizontal=13.dp)) {
                        Text("${d.plan.rounds} 轮 · 短休 ${d.plan.shortRest} 分钟 · 长休 ${d.plan.longRest} 分钟",fontSize=14.sp)
                    }
                    a==null && s.down -> Row(Modifier.widthIn(max=365.dp).fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        for(n in listOf(15,25,45,60)) {
                            val selected=s.minutes==n
                            Box(Modifier.weight(1f).height(42.dp).clip(CircleShape)
                                .background(if(selected)Peach else Paper.copy(.78f))
                                .border(1.dp,if(selected)Accent else Paper,CircleShape)
                                .clickable {store.update {it.copy(minutes=n)}},contentAlignment=Alignment.Center) {
                                Text("$n 分钟",fontSize=13.sp,color=if(selected) Accent else Muted,fontWeight=FontWeight.SemiBold)
                            }
                        }
                    }
                    else -> Text(when {
                        c?.ready==true -> "准备好再开始"
                        c?.onBreak==true -> if(c.plan.autoNext && !c.last)"短休息后自动开始" else "放松眼睛和肩颈"
                        goal==0L -> "不设目标，自由计时"
                        else -> "目标 ${goal/60} 分钟 · 已专注 ${duration(seconds)}"
                    },Modifier.padding(vertical=10.dp),fontSize=14.sp,color=Muted)
                }
                Row(Modifier.padding(vertical=11.dp),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.widthIn(max=width*.43f).clip(CircleShape).clickable(enabled=a==null){show("专注分类")}
                        .padding(horizontal=8.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically) {
                        Glyph(R.drawable.ic_tag,null,16)
                        Text(" "+(a?.category ?: s.category).categoryLabel(),fontSize=14.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                    }
                    if(a==null || task!=null) Row(Modifier.widthIn(max=width*.5f).clip(CircleShape)
                        .clickable(enabled=a==null){show("关联任务")}.padding(horizontal=8.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically) {
                        Glyph(R.drawable.ic_tasks,null,17)
                        Text(task?.title ?: "关联任务",Modifier.padding(start=4.dp),fontSize=14.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                    }
                }
            } else Spacer(Modifier.height(18.dp))
            Box(Modifier.height(56.dp),contentAlignment=Alignment.Center) {
                if(showControls) {
                    if(a==null) MainButton("开始专注",R.drawable.ic_play,Modifier.width(224.dp),start)
                    else Row(horizontalArrangement=Arrangement.spacedBy(9.dp),verticalAlignment=Alignment.CenterVertically) {
                        val label=if(c?.ready==true) (if(c.last)"开始新一组" else "开始下一轮") else if(paused)"继续" else "暂停"
                        MainButton(label,if(paused)R.drawable.ic_play else R.drawable.ic_pause) {
                            val stamp=moment(store.boot)
                            store.update { old->
                                val current=old.active
                                // 同时到达的普通提醒只更新 notified，不应挡住暂停操作。
                                if(current==null || current.copy(notified=a.notified)!=a) old else old.copy(active=when {
                                    c?.ready==true -> current.nextRound(stamp)
                                    paused -> current.resume(stamp)
                                    else -> current.pause(stamp)
                                })
                            }
                        }
                        Button({
                            val stamp=moment(store.boot)
                            if(c?.onBreak==true) {
                                store.update { if(it.active==a) it.copy(active=null) else it }
                                if(zen) toggleZen()
                            } else {
                                store.update { old->if(old.active?.start==a.start)old.copy(active=old.active.pause(stamp)) else old }
                                show("结束专注")
                            }
                        },Modifier.height(54.dp),contentPadding=PaddingValues(horizontal=15.dp),
                            colors=ButtonDefaults.buttonColors(containerColor=Paper,contentColor=Ink)) {
                            Glyph(R.drawable.ic_square,null,15)
                            Text(if(c?.onBreak==true)"结束循环" else "结束",Modifier.padding(start=6.dp),fontSize=15.sp)
                        }
                    }
                }
            }
            Row(Modifier.height(52.dp),horizontalArrangement=Arrangement.spacedBy(5.dp),verticalAlignment=Alignment.CenterVertically) {
                @Composable fun action(label:String,click:()->Unit) {
                    Text(label,Modifier.clip(CircleShape).background(Paper.copy(.86f)).clickable(onClick=click)
                        .padding(horizontal=10.dp,vertical=10.dp),fontSize=13.sp)
                }
                if(showControls) {
                    if(!zen && a==null) action("专注预设"){show("预设")}
                    if(c?.phase=="rest") action("跳过休息"){
                        store.update { old-> if(old.active==a) old.copy(active=a.nextRound(moment(store.boot))) else old }
                    }
                    if(c?.onBreak==true && s.records.any { it.id==c.lastId }) action("本轮复盘"){show("复盘")}
                    if(!zen) action("沉浸模式",toggleZen)
                }
            }
            Spacer(Modifier.weight(1f))
            if(!zen) notice()
            if(!zen) TodayCard(h,{navigate(2)},{navigate(3)},{show("每日目标")})
            else if(d.showToday) Text("今日已专注 "+duration(h.todayTotal.seconds),Modifier.clip(CircleShape)
                .background(Paper.copy(.88f)).padding(12.dp),fontSize=14.sp)
        }
    }
}
