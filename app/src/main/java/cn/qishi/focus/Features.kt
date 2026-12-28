package cn.qishi.focus

import java.time.LocalDate
import java.util.UUID

data class Task(val id:String, val title:String, val category:String, val estimate:Int, val done:Boolean, val created:Long,
                val schedule:Schedule?=null, val goalId:String?=null, val steps:List<Step> = emptyList())
data class Review(val taskId:String?=null, val note:String="", val rating:Int=0) {
    fun clean() = copy(note=note.trim()).takeUnless { it.taskId==null && it.rating==0 && it.note.isEmpty() }
}
data class Plan(val focus:Int=25, val shortRest:Int=5, val longRest:Int=15, val rounds:Int=4, val autoNext:Boolean=false) {
    init { require(focus in 1..180 && shortRest in 1..60 && longRest in shortRest..120 && rounds in 2..12) }
}
data class Cycle(val plan:Plan, val round:Int=1, val phase:String="focus", val lastId:String?=null) {
    val onBreak get() = phase!="focus"
    val ready get() = phase=="ready"
    val last get() = round==plan.rounds
    val rest get() = if(last) plan.longRest else plan.shortRest
    val nextRound get() = if(last) 1 else round+1
}
data class Scene(
    val id:String="lake",
    val lightText:Boolean?=null,
    val blur:Boolean=false,
    val transparency:Int=22,
    val fit:Boolean=true
) {
    fun usesLightText(theme:Int,systemDark:Boolean) =
        lightText ?: (id=="night" || theme==1 || (theme==2 && systemDark))
}
data class Preset(val name:String,val category:String,val down:Boolean,val minutes:Int,val pomodoro:Boolean,
                  val plan:Plan,val scene:Scene,val sound:String,val volume:Int)
data class Device(val theme:Int=0,val scene:Scene=Scene(),val pomodoro:Boolean=false,val plan:Plan=Plan(),
                  val presets:List<Preset> = emptyList(),val volume:Int=35,val clockSize:Int=100,
                  val opacity:Int=100,val color:Int=0,val showToday:Boolean=true,val awake:Boolean=false)

fun FocusState.unlink(id:String): FocusState {
    if(active?.taskId==id) return this
    return copy(tasks=tasks.filterNot { it.id==id },records=records.map {
        if(it.review?.taskId==id) it.copy(review=it.review.copy(taskId=null).clean()) else it
    })
}

fun Session.nextRound(now:Moment):Session {
    val c = requireNotNull(cycle)
    require(c.onBreak)
    return Session(now.wall,category,c.plan.focus*60L,now,taskId=taskId,cycle=Cycle(c.plan,c.nextRound))
}

// 以已用时间计算截止点。进程重新打开时最多结算实际开始的这一轮，避免在休眠期间生成记录。
fun FocusState.advance(now:Moment):Pair<FocusState,String>? {
    val a=active ?: return null
    val c=a.cycle ?: return null
    if(a.since==null) return null
    val late=a.elapsed(now)-a.target*1000
    if(late<0) return null
    if(!c.onBreak) {
        val row=Record(UUID.randomUUID().toString(),a.start,a.target,a.target,a.category,a.taskId?.let { Review(it) })
        val done=copy(records=(records+row).sortedByDescending { it.start })
        val end=now.wall-late
        val rest=Session(end,a.category,c.rest*60L,now,accrued=late,taskId=a.taskId,
            cycle=c.copy(phase="rest",lastId=row.id))
        if(late<c.rest*60000L) return done.copy(active=rest) to "第 ${c.round} 轮完成，休息 ${c.rest} 分钟"
        return done.copy(active=rest.waitForNext()) to "专注已记录，休息结束"
    }
    if(!c.last && c.plan.autoNext && late<=10000L) {
        return copy(active=a.nextRound(now)) to "休息结束，第 ${c.nextRound} 轮开始"
    }
    return copy(active=a.waitForNext()) to if(c.last) "本组完成，准备好后可开始新一组" else "休息结束，可以开始下一轮"
}
private fun Session.waitForNext() = copy(since=null,accrued=0,target=cycle!!.plan.focus*60L,cycle=cycle.copy(phase="ready"))

data class DayTotal(val count:Int=0,val seconds:Long=0,val targets:Int=0,val reviews:Int=0)
class Habits(records:List<Record>,val today:LocalDate,val goal:Long,zone:java.time.ZoneId=java.time.ZoneId.systemDefault()) {
    val days=records.groupBy { it.date(zone) }.mapValues { (_,rows)->
        DayTotal(rows.size, rows.sumOf(Record::seconds), rows.count { it.reached },
            rows.count { r -> r.review?.let { it.rating>0 || it.note.isNotBlank() }==true })
    }
    val achievements=Achievements(days,today,goal)
    val current get() = achievements.currentGoals
    val best get() = achievements.bestGoals
    val week get() = achievements.weekGoals
    val todayTotal get() = days[today] ?: DayTotal()
    fun percent(seconds:Long) = if(seconds>=goal) 100 else (100*seconds/goal).toInt()
}

class Merge(local:FocusState, other:FocusState) {
    private val rows=local.records.associateBy { it.id }
    private val tasks=local.tasks.associateBy { it.id }
    private val goals=local.goals.associateBy { it.id }
    private val extraGoals=other.goals.filter { it.id !in goals }
    val goalCount=extraGoals.size
    private val extra=other.records.filter { it.id !in rows }
    private val extraTasks=other.tasks.filter { it.id !in tasks }
    private val names=(local.categories+other.categories).distinct()
    val conflicts=other.goals.count { it.id in goals && it!=goals[it.id] } +
        other.records.count { it.id in rows && it!=rows[it.id] } +
        other.tasks.count { it.id in tasks && it!=tasks[it.id] }
    val added=extra.size
    val taskCount=extraTasks.size
    val categories=names.size-local.categories.size
    val duplicates=other.goals.size-goalCount+other.records.size+other.tasks.size-added-taskCount-conflicts
    val state=local.copy(records=(local.records+extra).sortedByDescending { it.start },
        categories=names,goals=local.goals+extraGoals,tasks=(local.tasks+extraTasks).sortedByDescending { it.created })
}
