package cn.qishi.focus

import java.time.LocalDate
import java.time.temporal.ChronoUnit

private fun validDate(value:String) = value.isEmpty() || (value.length==10 && LocalDate.parse(value).year>=1000)
private fun validTitle(value:String) = value.length in 1..100 && value.trim()==value

data class Goal(val id:String,val title:String,val hours:Int,val due:String) {
    init {
        require(id.matches(Regex("[a-zA-Z0-9_-]{1,128}")) && validTitle(title))
        require(hours in 1..100000 && validDate(due))
    }
}
data class Step(val title:String,val checked:String="") {
    init { require(validTitle(title) && validDate(checked)) }
    fun done(task:Task,today:LocalDate)=checked.isNotEmpty() && (!task.recurring || checked==today.toString())
}

// Match by title and occurrence so reordering a list preserves completed items.
fun Task?.editSteps(titles:List<String>):List<Step> {
    val old=this?.steps.orEmpty().groupBy { it.title }.mapValues { it.value.iterator() }
    return titles.map { title -> old[title]?.takeIf { it.hasNext() }?.next() ?: Step(title) }
}

fun FocusState.removeGoal(id:String)=copy(goals=goals.filterNot { it.id==id },
    tasks=tasks.map { if(it.goalId==id) it.copy(goalId=null) else it })

class GoalProgress(val goal:Goal, val tasks:List<Task>, val seconds:Long, today:LocalDate, recent:Long) {
    val target=goal.hours*3600L
    val left=(target-seconds).coerceAtLeast(0)
    val days=goal.due.takeIf { it.isNotEmpty() }?.let { ChronoUnit.DAYS.between(today,LocalDate.parse(it))+1 }
    val dailyMinutes=if(days!=null && days>0) (left+days*60-1)/(days*60) else null
    // Use seven complete calendar days so an unfinished day doesn't skew the forecast.
    val projected=if(left>0 && recent>0) {
        val daysNeeded=kotlin.math.ceil(left*7.0/recent).toLong().coerceAtLeast(1)
        today.plusDays(daysNeeded-1).takeIf { it.year<=9999 }
    } else null
    val percent=(seconds.coerceAtMost(target)*100/target).toInt()
}

fun FocusState.progress(today:LocalDate):List<GoalProgress> {
    val linked=tasks.groupBy { it.goalId }
    val totals=records.groupingBy { it.review?.taskId }.fold(0L) { n,r -> n+r.seconds }
    val weekStart=today.minusDays(7)
    val recent=records.asSequence().filter { it.date().let { d -> d>=weekStart && d<today } }
        .groupingBy { it.review?.taskId }.fold(0L) { n,r -> n+r.seconds }
    return goals.map { goal ->
        val group=linked[goal.id].orEmpty()
        GoalProgress(goal,group,group.sumOf { totals[it.id] ?: 0L },today,group.sumOf { recent[it.id] ?: 0L })
    }
}

data class Slot(val task:Task,val start:Long,val end:Long,val assumed:Boolean,val due:String)

fun FocusState.agenda(today:LocalDate, minute:Int, rest:Int, liveSeconds:Long=0): List<Slot> {
    val deadlines=goals.associate { it.id to it.due }
    val saved=records.groupBy { it.review?.taskId }
    fun deadline(t:Task)=listOfNotNull(t.schedule?.due,deadlines[t.goalId]).filter { it.isNotEmpty() }.minOrNull() ?: ""
    val order=compareByDescending<Task> { it.id==active?.taskId }
        .thenByDescending { deadline(it).let { day -> day.isNotEmpty() && day<=today.toString() } }
        .thenByDescending { it.schedule?.priority ?: 1 }
        .thenBy { deadline(it).ifEmpty { "9999-12-31" } }
        .then(taskOrder(today))
    var cursor=minute.toLong()
    return tasks.filter { it.planned(today) && !it.finished(today) }.sortedWith(order).map { t ->
        val spent=saved[t.id].orEmpty().sumOf { if(!t.recurring || it.date()==today) it.seconds else 0L }
        val remaining=t.estimate*60L-spent
        // 未估时或用完预算仍未勾选时，预留一个可继续工作的时段。
        val live=if(active?.taskId==t.id && active.cycle?.onBreak!=true) liveSeconds else 0L
        val minutes=(((if(remaining>0) remaining else 1500L)-live+59)/60).coerceAtLeast(1)
        Slot(t,cursor,cursor+minutes,remaining<=0,deadline(t)).also { cursor=it.end+rest }
    }
}
