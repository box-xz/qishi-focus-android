package cn.qishi.focus

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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

    private fun capture(name: String) {
        screen.runOnIdle {
            val view=screen.activity.window.decorView
            val image=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
            view.draw(Canvas(image))
            val dir=File("build/phone-previews").apply { mkdirs() }
            val preview=Bitmap.createScaledBitmap(image,390,844,true)
            File(dir,"$name.png").outputStream().use { preview.compress(Bitmap.CompressFormat.PNG,100,it) }
            preview.recycle()
            image.recycle()
        }
    }

    private fun tap(text: String) {
        screen.waitUntil(10000) { screen.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        screen.onNodeWithText(text).performClick()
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
        tap("番茄钟")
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
