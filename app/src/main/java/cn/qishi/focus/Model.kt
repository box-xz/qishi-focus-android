package cn.qishi.focus

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

data class Moment(val wall: Long, val uptime: Long, val boot: Int)

data class Session(
    val start: Long,
    val category: String,
    val target: Long,
    val since: Moment?,
    val accrued: Long = 0,
    val notified: Int = 0,
    val taskId: String? = null,
    val cycle: Cycle? = null
) {
    fun elapsed(now: Moment): Long {
        val base = since ?: return accrued
        val delta = if (now.boot == base.boot && now.boot >= 0) now.uptime - base.uptime
                    else now.wall - base.wall
        return accrued + delta.coerceAtLeast(0)
    }

    fun pause(now: Moment) = copy(accrued = elapsed(now), since = null)
    fun resume(now: Moment) = if (since == null) copy(since = now) else this
    fun due(now: Moment, overtime: Int): Int {
        if (since == null || target == 0L) return 0
        val extra = elapsed(now) - target * 1000
        val stage = when {
            extra < 0 -> 0
            overtime > 0 && extra >= overtime * 60000L -> 2
            else -> 1
        }
        return if (stage > notified) stage else 0
    }

    fun remaining(now: Moment, overtime: Int): Long? {
        if (since == null || target == 0L) return null
        val next = when {
            notified == 0 -> target * 1000
            notified == 1 && overtime > 0 -> target * 1000 + overtime * 60000L
            else -> return null
        }
        return (next - elapsed(now)).coerceAtLeast(0)
    }
}

data class Record(val id: String, val start: Long, val seconds: Long, val target: Long, val category: String,
                  val review: Review? = null) {
    val reached get() = target > 0 && seconds >= target
    fun date(zone: ZoneId = ZoneId.systemDefault()) = Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
}

val reminders = mapOf("vibrate" to "振动", "sound" to "提示音", "both" to "振动和提示音", "silent" to "静音")

data class FocusState(
    val categories: List<String> = listOf("学习","工作","阅读","运动"),
    val category: String = "学习",
    val down: Boolean = true,
    val minutes: Int = 25,
    val reminder: String = "vibrate",
    val overtime: Int = 30,
    val active: Session? = null,
    val records: List<Record> = emptyList(),
    val dailyGoal: Int = 120,
    val tasks: List<Task> = emptyList(),
    val device: Device = Device(),
    val goals: List<Goal> = emptyList()
) {
    fun start(now: Moment, taskId: String? = null): FocusState {
        if (active != null || (taskId != null && tasks.none { it.id == taskId && !it.done })) return this
        val cycle = if (device.pomodoro) Cycle(device.plan) else null
        val target = cycle?.plan?.focus ?: if (down) minutes else 0
        return copy(active=Session(now.wall,category,target*60L,now,taskId=taskId,cycle=cycle))
    }

    fun finish(id: String, save: Boolean, review: Review? = active?.taskId?.let { Review(it) },
               complete: Boolean = false): FocusState {
        val s = active ?: return this
        if (s.since != null || (save && s.accrued < 1000)) return this
        if (s.cycle?.onBreak == true) return this
        val row = Record(id, s.start, s.accrued / 1000, s.target, s.category, review)
        return copy(active = null, records = if (save) (records + row).sortedByDescending { it.start } else records,
            tasks=if (save && complete) tasks.map { if (it.id==review?.taskId) it.mark(row.date(),true) else it } else tasks)
    }
}

class Summary(val rows: List<Record>) {
    val seconds = rows.sumOf { it.seconds }
    val goals = rows.count { it.target > 0 }
    val completed = rows.count { it.reached }
    val rate = if (goals == 0) "—" else "${(completed * 100.0 / goals).roundToInt()}%"
    val groups = rows.groupBy { it.category }.mapValues { it.value.sumOf(Record::seconds) }
        .toList().sortedByDescending { it.second }
}

enum class Period(val label: String) {
    DAY("日"), WEEK("周"), MONTH("月"), YEAR("年");
    fun first(d: LocalDate): LocalDate = when (this) {
        DAY -> d
        WEEK -> d.minusDays(d.dayOfWeek.value - 1L)
        MONTH -> d.withDayOfMonth(1)
        YEAR -> d.withDayOfYear(1)
    }
    fun shift(d: LocalDate, amount: Long): LocalDate = when (this) {
        DAY -> d.plusDays(amount)
        WEEK -> d.plusWeeks(amount)
        MONTH -> d.plusMonths(amount)
        YEAR -> d.plusYears(amount)
    }
    fun heading(start: LocalDate) = when (this) {
        DAY -> start.format(dateFormat)
        WEEK -> start.format(shortDate) + " 至 " + start.plusDays(6).format(shortDate)
        MONTH -> "${start.year}年${start.monthValue}月"
        YEAR -> "${start.year}年"
    }
}
val dateFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy年MM月dd日")
val shortDate: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy.MM.dd")
val timeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
fun digits(t: Long) = (if (t >= 3600) "%02d:".format(Locale.ROOT, t / 3600) else "") +
    "%02d:%02d".format(Locale.ROOT, t / 60 % 60, t % 60)
fun duration(t: Long) = buildList {
    if (t >= 3600) add("${t / 3600}小时")
    if (t / 60 % 60 != 0L) add("${t / 60 % 60}分钟")
    if (t % 60 != 0L) add("${t % 60}秒")
}.joinToString("").ifEmpty { "0分钟" }
fun String.categoryLabel() = ifEmpty { "未分类" }
