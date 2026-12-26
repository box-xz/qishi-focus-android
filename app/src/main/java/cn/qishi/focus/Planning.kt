package cn.qishi.focus

import java.time.LocalDate

// Local calendar dates stay independent of UTC offsets and daylight-saving changes.
data class Schedule(val day:String="", val due:String="", val interval:Int=0, val priority:Int=1,
                    val rank:Int=0, val checked:String="", val defer:String="") {
    init {
        require(listOf(day,due,checked,defer).all { it.isEmpty() || (it.length==10 && LocalDate.parse(it).year>=1000) })
        require(due.isEmpty() || due>=day)
        require(interval==0 || (interval in listOf(1,7) && day.isNotEmpty()))
        require(priority in 0..2 && rank>=0)
    }

    fun label(today:LocalDate, done:Boolean) = buildList {
        if(priority!=1) add(if(priority==2) "高优先级" else "低优先级")
        if(interval==1) add("每天")
        if(interval==7) add("每周"+"一二三四五六日"[LocalDate.parse(day).dayOfWeek.value-1])
        if(defer>today.toString()) add("已顺延至 "+defer)
        else if(day>today.toString()) add(day+" 开始")
        if(due.isNotEmpty()) add((if(due<today.toString() && !done) "已过期 · " else "")+due+" 截止")
    }.joinToString(" · ")
}

val Task.recurring get() = (schedule?.interval ?: 0)>0
fun Task.finished(date:LocalDate) = if(recurring) schedule?.checked==date.toString() else done
fun Task.mark(date:LocalDate, value:Boolean) = copy(done=value && !recurring,
    schedule=(schedule ?: Schedule()).copy(checked=if(value) date.toString() else ""))

fun Task.planned(date:LocalDate):Boolean {
    val p=schedule ?: return false
    val key=date.toString()
    if(p.defer>key) return false
    if(!recurring) {
        if(done) return p.checked==key
        val start=p.day.ifEmpty { p.due }
        return start.isNotEmpty() && start<=key
    }
    if(p.day>key || (p.due.isNotEmpty() && p.due<key)) return false
    return p.defer==key || p.interval==1 || LocalDate.parse(p.day).dayOfWeek==date.dayOfWeek
}

private val manualOrder=compareBy<Task> { it.schedule?.rank?.takeIf { n->n>0 } ?: Int.MAX_VALUE }
    .thenByDescending { it.schedule?.priority ?: 1 }.thenByDescending { it.created }

fun taskOrder(today:LocalDate)=compareBy<Task> { it.finished(today) }.then(manualOrder)

fun FocusState.changeTask(id:String, change:(Task)->Task) =
    if(active?.taskId==id) this else copy(tasks=tasks.map { if(it.id==id) change(it) else it })

fun FocusState.reorder(visible:List<Task>, from:Int, to:Int):FocusState {
    if(from==to || from !in visible.indices || to !in visible.indices) return this
    val order=visible.map { it.id }.toMutableList()
    order.add(to,order.removeAt(from))
    val ids=order.toSet()
    var cursor=0
    val ranks=tasks.sortedWith(manualOrder).mapIndexed { i,t ->
        (if(t.id in ids) order[cursor++] else t.id) to i+1
    }.toMap()
    return copy(tasks=tasks.map { task ->
        ranks[task.id]?.let { task.copy(schedule=(task.schedule ?: Schedule()).copy(rank=it)) } ?: task
    })
}
