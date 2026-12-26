package cn.qishi.focus

import android.app.*
import android.content.*
import android.media.AudioAttributes
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.Executors

class FocusApp : Application() {
    val store by lazy { FocusStore(this) }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        (context.applicationContext as FocusApp).store.check { result.finish() }
    }
}

fun moment(boot: Int) = Moment(System.currentTimeMillis(), SystemClock.elapsedRealtime(), boot)
fun Context.exactEnabled() = Build.VERSION.SDK_INT < 31 ||
    getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

// All writes, including alarm deliveries and foreground checks, run on the same queue.
class FocusStore(private val app: Application) {
    val boot = Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, -1)
    val state = MutableStateFlow<FocusState?>(null)
    val failed = MutableStateFlow(false)
    private val worker = Executors.newSingleThreadExecutor()
    private val db = FocusDatabase(app)
    private val alerts = Alerts(app)
    private val main = Handler(Looper.getMainLooper())

    fun message(text: String) = main.post { Toast.makeText(app, text, Toast.LENGTH_SHORT).show() }
    fun update(change: (FocusState) -> FocusState) = enqueue(change, null)
    fun check(done: (() -> Unit)? = null) = enqueue({ it }, done)
    fun device(change:(Device)->Device) = update { it.copy(device=change(it.device)) }
    fun recovery():String? = db.recovery()
    fun hasRecovery()=db.hasRecovery()
    fun restore(incoming:FocusState, overwrite:Boolean) = enqueue({ current ->
        if(current.active!=null) current
        else if(overwrite) incoming.copy(device=current.device) else Merge(current,incoming).state
    },null,overwrite,true)

    private fun enqueue(change: (FocusState) -> FocusState, done: (() -> Unit)?,
                        overwrite:Boolean=false, restoring:Boolean=false) {
        worker.execute {
            try {
                val old = state.value ?: db.load()
                val now = moment(boot)
                val active = old.active
                val step = old.advance(now)
                val stage = if(active?.cycle!=null) 0 else active?.due(now, old.overtime) ?: 0
                val marked = step?.first ?: if (stage > 0) old.copy(active = active!!.copy(notified = stage)) else old
                val next = change(marked)
                if (next != old) db.save(old, next,overwrite)
                state.value = next
                failed.value = false
                if(restoring) message(if(old.active!=null) "请先结束计时" else if(overwrite) "备份已恢复" else "合并完成")
                try {
                    alerts.schedule(next, moment(boot))
                    if ((step!=null || stage > 0) && next.active != null) {
                        val text = step?.second ?: if (stage == 1) "目标达成，已开始超时计时" else "已超时 ${old.overtime} 分钟，记得休息"
                        message(text)
                        alerts.notify(old.reminder, text)
                    }
                } catch (e: Exception) {
                    message("系统提醒不可用，请检查通知和闹钟权限")
                }
            } catch (e: Exception) {
                failed.value = true
                message("读写失败，未覆盖原数据，请检查存储空间后重试")
            } finally { done?.invoke() }
        }
    }
}

private class Alerts(private val context: Context) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val pending = PendingIntent.getBroadcast(context, 1, Intent(context, ReminderReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun schedule(s: FocusState, now: Moment) {
        val delay = s.active?.remaining(now,s.overtime)
        if (s.active == null) manager.cancel(1)
        if (delay == null || (s.reminder == "silent" && s.active?.cycle==null)) {
            alarms.cancel(pending)
            return
        }
        val trigger = now.uptime + delay
        if (context.exactEnabled()) {
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, trigger, pending)
                return
            } catch (_: SecurityException) { /* Permission changed during scheduling. */ }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, trigger, pending)
    }

    fun notify(mode: String, body: String) {
        if (mode == "silent" || !manager.areNotificationsEnabled()) return
        val id = "focus_$mode"
        val channel = NotificationChannel(id, "专注提醒 · " + reminders[mode], NotificationManager.IMPORTANCE_HIGH)
        channel.enableVibration(mode != "sound")
        if (mode != "sound") channel.vibrationPattern = longArrayOf(0,250)
        val sound = if (mode == "vibrate") null else Settings.System.DEFAULT_NOTIFICATION_URI
        channel.setSound(sound, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build())
        manager.createNotificationChannel(channel)
        val tap = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE)
        val notice = Notification.Builder(context,id).setSmallIcon(R.drawable.ic_timer)
            .setContentTitle("栖时专注").setContentText(body).setCategory(Notification.CATEGORY_REMINDER)
            .setContentIntent(tap).setAutoCancel(true).build()
        manager.notify(1,notice)
    }
}
