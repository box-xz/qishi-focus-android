package cn.qishi.focus

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import android.graphics.Bitmap
import android.graphics.Canvas
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="zh-rCN-w390dp-h844dp-xxhdpi")
class StorageTest {
    @Test fun browserRoadmapBackup() {
        val json=javaClass.getResourceAsStream("/web-v17.json")!!.bufferedReader().use {it.readText()}
        val s=Backup.parse(json)
        assertEquals(s.goals.single().id,s.tasks.single().goalId)
        assertEquals("2026-12-28",s.tasks.single().steps.first().checked)
        assertEquals(s,Backup.parse(Backup.export(s)))
    }

    @Test fun roadmapBackupMergeAndDatabase() {
        val goal=Goal("g","长期目标",300,"2027-01-31")
        val t=Task("t","复习","学习",60,false,1,Schedule("2026-12-28"),goal.id,listOf(Step("子任务","2026-12-28")))
        val s=FocusState(goals=listOf(goal),tasks=listOf(t))
        val json=Backup.export(s)
        assertEquals(s,Backup.parse(json))
        val bad=org.json.JSONObject(json)
        bad.getJSONArray("tasks").getJSONObject(0).put("goalId","missing")
        assertThrows(Exception::class.java) { Backup.parse(bad.toString()) }
        assertEquals(s,Merge(FocusState(),s).state)
        val other=s.copy(goals=listOf(goal.copy(hours=20)),tasks=listOf(t.copy(steps=emptyList())))
        val merge=Merge(s,other)
        assertEquals(2,merge.conflicts)
        assertEquals(s,merge.state)
        FocusDatabase(RuntimeEnvironment.getApplication(),"roadmap.db").use { db ->
            db.save(FocusState(),s)
            assertEquals(s,db.load())
        }
        val dir=File("build/phone-previews").apply {mkdirs()}
        File(dir,"roadmap.json").writeText(json)
    }

    @Test fun wallpaperMigrationAndPresets() {
        val scene=Scene("custom",false,true,67,false)
        val preset=Preset("晚间","学习",true,30,false,Plan(),scene,"关闭",35)
        val device=Device(scene=scene,presets=listOf(preset),opacity=80)
        val json=LocalCodec.encode(device)
        assertEquals(device,LocalCodec.decode(json))
        json.put("scene",org.json.JSONArray("""["custom",true,true]"""))
        json.getJSONArray("presets").getJSONObject(0).put("scene",org.json.JSONArray("""["lake",true,true]"""))
        val restored=LocalCodec.decode(json)
        assertEquals(Scene("custom",true,true),restored.scene)
        assertEquals(Scene(),restored.presets.single().scene)
        assertEquals(80,restored.opacity)
    }

    @Test fun upgradeFromVersionOnePreservesPausedTimerAndHistory() {
        val context=RuntimeEnvironment.getApplication()
        val name="legacy.db"
        context.openOrCreateDatabase(name,0,null).use { db ->
            db.execSQL("CREATE TABLE profile (id INTEGER PRIMARY KEY, settings TEXT NOT NULL)")
            db.execSQL("""CREATE TABLE timer (id INTEGER PRIMARY KEY, started INTEGER, category TEXT,
                target INTEGER, wall INTEGER, uptime INTEGER, boot INTEGER, accrued INTEGER, notified INTEGER)""")
            db.execSQL("""CREATE TABLE records (id TEXT PRIMARY KEY, started INTEGER NOT NULL,
                duration INTEGER NOT NULL, target INTEGER NOT NULL, category TEXT NOT NULL)""")
            db.execSQL("""INSERT INTO profile VALUES(1,'{"version":1,"categories":["学习"],"category":"学习",
                "mode":"down","minutes":1,"reminder":"sound","overtime":5,"active":null}')""")
            db.execSQL("INSERT INTO timer VALUES(1,1000,'学习',60,NULL,NULL,NULL,5000,0)")
            db.execSQL("INSERT INTO records VALUES('prior',100,30,0,'工作')")
            db.version=1
        }
        FocusDatabase(context,name).use { db ->
            val state=db.load()
            assertEquals(Session(1000,"学习",60,null,5000),state.active)
            assertEquals(Record("prior",100,30,0,"工作"),state.records.single())
            assertEquals("sound",state.reminder)
            assertEquals(120,state.dailyGoal)
            val saved=state.finish("new",true,Review(note="旧版计时",rating=5))
            db.save(state,saved)
            assertEquals(saved,db.load())
        }
    }

    @Test fun portableBackupAndPrivateDeviceState() {
        val sample=javaClass.getResourceAsStream("/web-v14.json")!!.bufferedReader().use {it.readText()}
        val incoming=Backup.parse(sample)
        val scene=Scene("night")
        val plan=Plan(30,4,18,3,true)
        val preset=Preset("复习","学习",true,30,true,plan,scene,"海浪",40)
        val device=Device(theme=1,scene=scene,plan=plan,pomodoro=true,presets=listOf(preset),clockSize=120,awake=true)
        val running=incoming.copy(device=device).start(Moment(1741340000000,20,1),"math")
        FocusDatabase(RuntimeEnvironment.getApplication(),"private.db").use { db ->
            db.save(FocusState(),running)
            assertEquals(running,db.load())
            val portable=Backup.export(db.load())
            assertEquals(incoming,Backup.parse(portable))
            val dir=File("build/phone-previews").apply {mkdirs()}
            File(dir,"roundtrip.json").writeText(portable)
            val done=running.copy(active=null)
            db.save(running,done)
            db.save(done,FocusState(device=device),overwrite=true)
            assertEquals(incoming,Backup.parse(db.recovery()!!))
            assertEquals(FocusState(device=device),db.load())
        }
        assertThrows(Exception::class.java) { Backup.parse(sample.replace("\"taskId\":\"math\"","\"taskId\":\"absent\"")) }
    }

    @Test fun persistSwitchAndRecover() {
        val context=RuntimeEnvironment.getApplication()
        val db=FocusDatabase(context)
        val initial=db.load()
        val now=Moment(100,100,1)
        val running=initial.start(now)
        db.save(initial,running)
        assertEquals(running,db.load())
        val paused=running.copy(active=running.active!!.pause(Moment(15545,15545,1)))
        db.save(running,paused)
        db.close()
        val reopened=FocusDatabase(context)
        assertEquals(paused,reopened.load())
        val saved=paused.finish("a",true)
        reopened.save(paused,saved)
        assertEquals(saved,reopened.load())
        reopened.save(saved,initial)
        assertEquals(initial,reopened.load())
        reopened.close()
    }

    @Test fun websiteBackupRoundTrip() {
        val exported = """{"version":1,"mode":"up","categories":["工作"],"category":"工作","minutes":25,
            "reminder":"vibrate","overtime":30,"active":null,
            "records":[{"id":"a","category":"阅读","start":123,"seconds":90,"target":60}]}"""
        val saved = Backup.parse(exported)
        assertEquals(saved,Backup.parse(Backup.export(saved.start(Moment(100,100,1)))))
        assertEquals("阅读",saved.records.single().category)
        assertThrows(Exception::class.java) { Backup.parse(exported.replace("90","-1")) }
        assertThrows(Exception::class.java) { Backup.parse(exported.replace("null","{}")) }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="zh-rCN-w390dp-h844dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneTest {
    // Android reports a boot count on devices. Supply one so the app uses elapsedRealtime in Robolectric.
    @get:Rule(order=0) val bootCount = object : org.junit.rules.ExternalResource() {
        override fun before() {
            android.provider.Settings.Global.putInt(RuntimeEnvironment.getApplication().contentResolver,
                android.provider.Settings.Global.BOOT_COUNT,1)
        }
    }
    @get:Rule(order=1) val screen = createAndroidComposeRule<MainActivity>()

    private fun capture(name: String,dialog:Boolean=false) {
        screen.runOnIdle {
            val view=if(dialog)org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView
                else screen.activity.window.decorView
            val image=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
            view.draw(Canvas(image))
            val dir=File("build/phone-previews").apply { mkdirs() }
            val preview=Bitmap.createScaledBitmap(image,390,390*image.height/image.width,true)
            File(dir,"$name.png").outputStream().use { preview.compress(Bitmap.CompressFormat.PNG,100,it) }
            preview.recycle()
            image.recycle()
        }
    }

    private fun tap(text: String) {
        screen.waitUntil(10000) { screen.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        screen.onNodeWithText(text).performClick()
    }

    @Test fun quoteSettingsCustomAndCycle() {
        val store=(screen.activity.application as FocusApp).store
        screen.waitUntil(10000) { store.state.value!=null }
        screen.onNodeWithContentDescription("设置").performClick()
        tap("栖时寄语")
        screen.onNodeWithText("自定义 · 0").performScrollTo().performClick()
        screen.onNode(hasSetTextAction()).performTextInput("写给明天的自己")
        tap("添加语录")
        tap("返回寄语设置")
        tap("语录风格")
        tap("自定义")
        screen.onNodeWithContentDescription("关闭").performClick()
        tap("循环钟")
        tap("开始专注")
        val line="「写给明天的自己」"
        screen.waitUntil(10000) { screen.onAllNodesWithText(line).fetchSemanticsNodes().isNotEmpty() }
        store.update { it.copy(active=it.active!!.copy(accrued=1500000L)) }
        store.check()
        screen.waitUntil(10000) { store.state.value!!.active?.cycle?.onBreak==true }
        screen.onNodeWithText(line).assertDoesNotExist()
        tap("跳过休息")
        screen.waitUntil(10000) { screen.onAllNodesWithText(line).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(store.state.value!!.active!!.start,QuoteStore(screen.activity,readQuotes(screen.activity)).prefs.session)
    }

    @Test fun quoteSurvivesPauseAndImmersion() {
        val store=(screen.activity.application as FocusApp).store
        screen.waitUntil(10000) { store.state.value!=null }
        screen.onNodeWithContentDescription("设置").performClick()
        tap("栖时寄语")
        capture("quote-settings",true)
        screen.onNodeWithContentDescription("关闭").performClick()
        tap("开始专注")
        val quote=hasText("「",substring=true)
        screen.waitUntil(10000) { screen.onAllNodes(quote).fetchSemanticsNodes().isNotEmpty() }
        fun text()=screen.onNode(quote).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].first().text
        val first=text()
        screen.onNode(quote).performClick()
        val second=text()
        assertNotEquals(first,second)
        screen.onNode(quote).performTouchInput { longClick() }
        screen.onNodeWithText("♥").assertExists()
        tap("暂停")
        assertTrue(text().startsWith(second))
        tap("继续")
        screen.waitUntil(10000) { store.state.value!!.active?.since!=null }
        screen.waitForIdle()
        capture("quote-focus")
        tap("沉浸模式")
        assertTrue(text().startsWith(second))
        capture("quote-zen")
        assertEquals(1,QuoteStore(screen.activity,readQuotes(screen.activity)).prefs.stars.size)
    }

    @Test fun createGoalWithLinkedChecklist() {
        val store=(screen.activity.application as FocusApp).store
        screen.waitUntil(10000) { store.state.value!=null }
        tap("任务")
        tap("长期目标")
        tap("新建长期目标")
        screen.onAllNodes(hasSetTextAction())[0].performTextInput("学习")
        screen.onAllNodes(hasSetTextAction())[1].performTextInput("100")
        tap("保存目标")
        tap("添加任务")
        screen.onAllNodes(hasSetTextAction())[0].performTextInput("缓存")
        screen.onAllNodes(hasSetTextAction())[2].performTextInput("复习\n练习")
        screen.onNodeWithText("保存任务").performScrollTo().performClick()
        screen.waitUntil(10000) { store.state.value!!.tasks.isNotEmpty() }
        val state=store.state.value!!
        assertEquals(state.goals.single().id,state.tasks.single().goalId)
        assertEquals(2,state.tasks.single().steps.size)
        screen.onAllNodes(isToggleable())[1].performClick()
        screen.waitUntil(10000) { store.state.value!!.tasks.single().steps.first().checked.isNotEmpty() }
    }

    @Test fun roadmapToTimer() {
        val store=(screen.activity.application as FocusApp).store
        screen.waitUntil(10000) { store.state.value!=null }
        val today=java.time.LocalDate.now()
        val g=Goal("g","Java 后端学习",300,today.plusDays(120).toString())
        val t=Task("t","Redis 缓存","学习",45,false,1,Schedule(today.toString()),g.id,listOf(Step("整理笔记")))
        store.update { it.copy(goals=listOf(g),tasks=listOf(t,t.copy(id="a",title="阅读第三章",steps=emptyList())),reminder="silent") }
        screen.waitUntil(10000) { store.state.value!!.tasks.size==2 }
        tap("任务")
        capture("roadmap-board")
        tap("长期目标")
        screen.onNodeWithText(g.title).assertExists()
        capture("roadmap-goals",true)
        screen.onNodeWithContentDescription("关闭").performClick()
        tap("智能排程")
        screen.onNodeWithText("休息 5 分钟").assertExists()
        capture("roadmap-agenda",true)
        screen.onAllNodesWithText("开始")[0].performClick()
        screen.waitUntil(10000) { store.state.value!!.active!=null }
        assertEquals("t",store.state.value!!.active!!.taskId)
    }

    @Test fun allBadgesInDarkThemeAndTimerContinuity() {
        val store=(screen.activity.application as FocusApp).store
        screen.waitUntil(10000) { store.state.value!=null }
        val today=java.time.LocalDate.now()
        val records=(0L..199L).map { n->
            val time=today.minusDays(n).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            Record("day"+n,time,9000L,1500,"学习",Review(note="复盘"))
        }
        store.update { it.copy(device=it.device.copy(theme=1),records=records,reminder="silent") }
        screen.waitUntil(10000) { store.state.value!!.records.size==200 }
        tap("开始专注")
        screen.waitUntil(10000) { store.state.value!!.active!=null }
        val running=store.state.value!!.active
        screen.onNodeWithContentDescription("我的成就").performClick()
        screen.onNodeWithText("全部徽章已点亮").assertExists()
        capture("achievements-dark",true)
        screen.onNode(hasScrollToIndexAction()).performScrollToIndex(6)
        screen.onNodeWithText("百篇心得").assertExists()
        capture("achievements-collection",true)
        tap("百篇心得")
        screen.onNodeWithText("专注复盘 100 次").assertExists()
        screen.onNodeWithContentDescription("关闭").performClick()
        screen.onNodeWithContentDescription("关闭成就").performClick()
        assertEquals(running,store.state.value!!.active)
        screen.onNodeWithText("暂停").assertExists()
    }

    @Test fun openGalleryFilterBadgesAndVisitHistory() {
        val store=(screen.activity.application as FocusApp).store
        screen.waitUntil(10000) { store.state.value!=null }
        screen.onNodeWithContentDescription("我的成就").performClick()
        capture("achievements-empty",true)
        tap("已解锁")
        screen.onNodeWithText("保存第一次专注，点亮「初见」。").assertExists()
        screen.onNodeWithContentDescription("关闭成就").performClick()
        val today=java.time.LocalDate.now()
        val rows=(0L..6L).map { n->
            val time=today.minusDays(n).atTime(0,0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            Record("day"+n,time,7200L,1500,"学习",Review(note="复盘",rating=5))
        }
        store.update { it.copy(records=rows) }
        screen.waitUntil(10000) { store.state.value!!.records.size==7 }
        screen.waitUntil(5000) { screen.onAllNodesWithText("查看我的成就  ›").fetchSemanticsNodes().isNotEmpty() }
        capture("achievement-unlock")
        tap("查看我的成就  ›")
        screen.onNodeWithText("初见").assertExists()
        capture("achievements",true)
        tap("未解锁")
        screen.onNodeWithText("初见").assertDoesNotExist()
        tap("渐入佳境")
        screen.onNodeWithText("还差 3 次").assertExists()
        capture("achievement-locked",true)
        tap("返回成就")
        tap("已解锁")
        tap("初见")
        val day=today.minusDays(6).format(dateFormat)
        screen.onNodeWithText(day+" 解锁").assertExists()
        capture("achievement-detail",true)
        tap("查看解锁当天的记录")
        screen.onNodeWithText("共 1 次 · 2小时").assertExists()
        tap("重置")
        screen.onNodeWithContentDescription("我的成就").performClick()
        tap("初见")
        tap("查看解锁当天的记录")
        screen.onNodeWithText("共 1 次 · 2小时").assertExists()
        tap("专注")
        screen.onNodeWithText("查看我的成就  ›").assertDoesNotExist()
        assertEquals(rows,store.state.value!!.records)
    }

    @Test fun reorderAndRestorePlan() {
        val store=(screen.activity.application as FocusApp).store
        screen.waitUntil(10000) { store.state.value!=null }
        val today=java.time.LocalDate.now()
        val task=Task("a","阅读","学习",30,false,1,Schedule(today.toString(),interval=1,priority=2))
        val other=task.copy(id="b",title="练习",created=0)
        store.update { it.copy(tasks=listOf(task,other)) }
        screen.waitUntil(10000) { store.state.value?.tasks?.size==2 }
        tap("任务")
        screen.waitForIdle()
        screen.onNodeWithContentDescription("拖动排序阅读").performTouchInput {
            swipe(center,center.copy(y=center.y+height*3.2f),durationMillis=500)
        }
        screen.waitUntil(5000) { store.state.value!!.tasks.first().schedule!!.rank==2 }
        capture("plan-order")
        screen.onAllNodesWithText("移至明天")[0].performClick()
        screen.waitUntil(5000) { store.state.value!!.tasks.last().schedule!!.defer.isNotEmpty() }
        tap("待办")
        tap("撤销顺延")
        screen.waitUntil(5000) { store.state.value!!.tasks.last().schedule!!.defer.isEmpty() }
    }

    @Test fun dailyTasksAndWeeklyImage() {
        val store=(screen.activity.application as FocusApp).store
        screen.waitUntil(10000) { store.state.value!=null }
        tap("任务")
        tap("新建任务")
        screen.onAllNodes(hasSetTextAction())[0].performTextInput("读书")
        tap("每天")
        tap("高")
        capture("plan-editor",true)
        tap("保存任务")
        screen.waitUntil(10000) { store.state.value?.tasks?.firstOrNull()?.schedule?.interval==1 }
        val data=store.state.value!!
        assertEquals(2,data.tasks.single().schedule!!.priority)
        assertEquals(data.tasks,Backup.parse(Backup.export(data)).tasks)
        tap("移至明天")
        screen.waitUntil(10000) { store.state.value!!.tasks.single().schedule!!.defer.isNotEmpty() }
        val today=java.time.LocalDate.now()
        val first=Period.WEEK.first(today)
        val start=first.atTime(9,0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val row=Record("r1",start,3600,1500,"阅读",Review(data.tasks.single().id,"",5))
        val previous=row.copy(id="r2",start=start-7*86400000L,seconds=1800)
        val records=listOf(row,previous)
        store.update { it.copy(records=records) }
        screen.waitUntil(10000) { store.state.value!!.records.size==2 }
        tap("统计")
        tap("周")
        screen.onNodeWithText("较上周同期增加 100%").assertExists()
        capture("weekly")
        val report=Weekly(store.state.value!!,first,today)
        val file=File("build/phone-previews/weekly-export.png")
        file.outputStream().use(report::export)
        assertEquals(1080,android.graphics.BitmapFactory.decodeFile(file.path).width)
    }

    @Test fun previewTransparencyAndFitOnlyApplyAfterConfirmation() {
        val store=(screen.activity.application as FocusApp).store
        screen.waitUntil(10000) {store.state.value!=null}
        screen.onNodeWithContentDescription("更换壁纸").performClick()
        tap("水墨青山")
        screen.onNodeWithContentDescription("壁纸透明度调节").performSemanticsAction(
            androidx.compose.ui.semantics.SemanticsActions.SetProgress){it(47f)}
        screen.onNodeWithText("47%").assertExists()
        tap("铺满屏幕")
        tap("深色")
        capture("wallpaper",true)
        tap("全屏预览")
        tap("返回调整")
        assertEquals(Scene(),store.state.value!!.device.scene)
        tap("应用壁纸")
        screen.waitUntil(10000) {store.state.value?.device?.scene?.id=="mist"}
        assertEquals(Scene("mist",false,false,47,false),store.state.value!!.device.scene)
        capture("mist")
        screen.onNodeWithContentDescription("更换壁纸").performClick()
        tap("夏日海岸")
        tap("完整显示")
        screen.onNodeWithContentDescription("壁纸透明度调节").performSemanticsAction(
            androidx.compose.ui.semantics.SemanticsActions.SetProgress){it(0f)}
        tap("应用壁纸")
        screen.waitUntil(10000) {store.state.value?.device?.scene?.id=="sea"}
        assertEquals(Scene("sea",false,false,0,true),store.state.value!!.device.scene)
        capture("sea")
    }

    @Test fun samePhotoUsesSameRenderingFromBothSources() {
        val activity=screen.activity
        val source=File(activity.cacheDir,"lake.webp")
        activity.resources.openRawResource(R.drawable.lake).use { data->
            source.outputStream().use {data.copyTo(it)}
        }
        val photo=readPhoto(activity,android.net.Uri.fromFile(source))
        val selected=mutableStateOf(Scene("lake",false,false,33,true))
        val picture=mutableStateOf(photo)
        screen.runOnUiThread {
            activity.setContent { Backdrop(selected.value,false,picture.value) }
        }
        fun pixels()=screen.runOnIdle {
            val view=activity.window.decorView
            Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888).also {view.draw(Canvas(it))}
        }
        val builtIn=pixels()
        screen.runOnIdle {selected.value=selected.value.copy(id="custom")}
        assertTrue(builtIn.sameAs(pixels()))
        screen.runOnIdle {selected.value=selected.value.copy(transparency=100)}
        val plain=pixels()
        assertFalse(builtIn.sameAs(plain))
        assertEquals(plain.getPixel(120,120),plain.getPixel(120,plain.height-120))
        screen.runOnIdle {
            picture.value=Bitmap.createBitmap(photo,0,0,photo.width,photo.height,
                android.graphics.Matrix().apply {setRotate(90f)},true)
            selected.value=selected.value.copy(transparency=15)
        }
        val full=pixels()
        screen.runOnIdle {selected.value=selected.value.copy(fit=false)}
        assertFalse(full.sameAs(pixels()))
    }

    @Test fun photoSelectionUsesPrivateCopyAndRejectsBadFiles() {
        val app=screen.activity.application
        val source=File(app.cacheDir,"fixture.webp")
        app.resources.openRawResource(R.drawable.mist).use { input ->
            source.outputStream().use { input.copyTo(it) }
        }
        val uri=android.net.Uri.fromFile(source)
        val picked=readPhoto(app,uri)
        assertTrue(maxOf(picked.width,picked.height) in 1..2048)
        writePhoto(app,picked)
        source.writeText("invalid")
        assertThrows(Exception::class.java){readPhoto(app,uri)}
        val saved=android.graphics.BitmapFactory.decodeFile(app.photo().path)
        assertEquals(picked.width,saved.width)
        assertEquals(picked.height,saved.height)
    }

    @Test fun pomodoroPresetAndBreak() {
        val store=(screen.activity.application as FocusApp).store
        screen.waitUntil(10000) { store.state.value != null }
        tap("循环钟")
        screen.waitUntil(10000) { store.state.value?.device?.pomodoro==true }
        tap("专注预设")
        screen.onNode(hasSetTextAction()).performTextInput("上午自习")
        tap("保存预设")
        screen.waitUntil(10000) { store.state.value?.device?.presets?.size==1 }
        screen.onNodeWithContentDescription("关闭").performClick()
        tap("正计时")
        screen.waitUntil(10000) { store.state.value?.device?.pomodoro==false }
        tap("专注预设")
        tap("上午自习")
        screen.waitUntil(10000) { store.state.value?.device?.pomodoro==true }
        tap("开始专注")
        screen.waitUntil(10000) { store.state.value?.active?.cycle!=null }
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMinutes(25))
        store.check()
        screen.waitUntil(10000) { store.state.value?.active?.cycle?.phase=="rest" }
        assertEquals(1500L,store.state.value!!.records.single().seconds)
        capture("rest")
        tap("本轮复盘")
        screen.onNodeWithContentDescription("5 分").performClick()
        tap("保存复盘")
        screen.waitUntil(10000) { store.state.value?.records?.single()?.review?.rating==5 }
        tap("跳过休息")
        screen.waitUntil(10000) { store.state.value?.active?.cycle?.round==2 }
        assertEquals(1,store.state.value!!.records.size)
    }

    @Test fun taskReviewCalendarAndWallpaper() {
        val store=(screen.activity.application as FocusApp).store
        screen.waitUntil(10000) { store.state.value != null }
        tap("任务")
        tap("新建任务")
        screen.onAllNodes(hasSetTextAction())[0].performTextInput("整理错题")
        tap("保存任务")
        screen.waitUntil(10000) { store.state.value?.tasks?.size==1 }
        capture("tasks")
        tap("开始专注")
        screen.waitUntil(10000) { store.state.value?.active?.taskId != null }
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(2500))
        screen.mainClock.advanceTimeBy(2500L)
        tap("结束")
        screen.waitUntil(10000) { screen.onAllNodesWithText("保存记录").fetchSemanticsNodes().isNotEmpty() }
        screen.onNodeWithContentDescription("4 分").performClick()
        screen.onNode(hasSetTextAction()).performTextInput("第二章已完成")
        assertTrue(store.state.value!!.active.toString(),store.state.value!!.active!!.accrued>=1000)
        screen.onNodeWithText("保存记录").assertIsEnabled()
        tap("保存记录")
        screen.waitUntil(10000) { store.state.value?.records?.size==1 }
        val saved=store.state.value!!
        assertEquals(Review(saved.tasks.single().id,"第二章已完成",4),saved.records.single().review)
        tap("日历")
        capture("month")
        tap("年度热力图")
        capture("year")
        screen.onNodeWithContentDescription("更换壁纸").performClick()
        tap("雪夜星空")
        tap("应用壁纸")
        screen.waitUntil(10000) { store.state.value?.device?.scene?.id=="night" }
        tap("专注")
        capture("night")
    }

    @Test fun startPauseResumeAndSave() {
        val store=(screen.activity.application as FocusApp).store
        screen.waitUntil(10000) { store.state.value != null }
        screen.onNodeWithText("25:00").assertExists()
        capture("home")
        tap("正计时")
        screen.waitUntil(10000) { store.state.value?.down==false }
        tap("开始专注")
        screen.waitUntil(10000) { store.state.value?.active != null }
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(2500))
        screen.mainClock.advanceTimeBy(2500L)
        tap("暂停")
        screen.waitUntil(10000) { store.state.value?.active?.since==null }
        tap("继续")
        screen.waitUntil(10000) { store.state.value?.active?.since != null }
        tap("结束")
        screen.waitUntil(10000) { store.state.value?.active?.since==null }
        assertTrue(store.state.value!!.active.toString(),store.state.value!!.active!!.accrued>=1000)
        tap("保存记录")
        screen.waitUntil(10000) { store.state.value?.records?.size==1 }
        tap("记录")
        screen.onNodeWithText("自由计时").assertExists()
        capture("records")
        tap("统计")
        screen.onNodeWithText("分类统计").assertExists()
        capture("stats")
        screen.onNodeWithContentDescription("设置").performClick()
        screen.onNodeWithText("导出备份").assertExists()
    }
}
