package cn.qishi.focus

import java.time.LocalDate

enum class Milestone(
    val label:String, val unit:String, val targets:List<Int>, val names:List<String>, val rule:String
) {
    SESSIONS("专注次数","次",listOf(1,10,50,200),listOf("初见","渐入佳境","积少成多","持之以恒"),
        "每保存一条专注记录计一次，循环钟每轮单独计算。"),
    HOURS("累计时长","小时",listOf(1,10,100,500),listOf("第一小时","拾光","百时之约","岁月如金"),
        "累计所有已保存的专注时长，暂停和休息时间不计入。"),
    CHECK_IN("连续打卡","天",listOf(3,7,30,100),listOf("初芽","一周之约","常青","百日成林"),
        "每天至少保存一次专注，同一天多次只算一天。按历史最长连续天数解锁。"),
    DAILY_GOAL("连续达标","天",listOf(3,7,14,30),listOf("登坡","翻山","越岭","登峰"),
        "每天的专注总时长达到每日目标，按历史最长连续天数解锁。修改目标后会重新计算。"),
    TARGETS("单次达标","次",listOf(1,10,50,100),listOf("正中靶心","稳稳命中","有的放矢","百次达标"),
        "倒计时、循环钟或有目标的补录达到计划时长，计一次达标。正计时没有单次目标。"),
    REVIEWS("专注复盘","次",listOf(1,7,30,100),listOf("落笔","随手记","见微知著","百篇心得"),
        "为一次专注评分或写下非空复盘备注。两者都有也只算一次，单独关联任务不计入。");

    fun threshold(index:Int)=targets[index]*(if(this==HOURS) 3600L else 1L)
    val streak get() = this==CHECK_IN || this==DAILY_GOAL
    fun display(value:Long) = if(this==HOURS) duration(value) else "$value $unit"
}

data class Medal(val type:Milestone, val level:Int, val value:Long, val earned:LocalDate?, val current:Long=value) {
    val id get() = "${type.name}-$level"
    val name get() = type.names[level]
    val target get() = type.targets[level]
    val threshold get() = type.threshold(level)
    val unlocked get() = earned!=null
    val progress get() = if(unlocked) 1.0 else (current.toDouble()/threshold).coerceIn(0.0,1.0)
    val requirement get() = "${type.label} $target ${type.unit}"
    val remaining get() = type.display((threshold-current).coerceAtLeast(0L))
}

private class RunLength {
    private var last:LocalDate?=null
    private var length=0
    var best=0
        private set

    fun add(date:LocalDate) {
        length=if(date.minusDays(1)==last) length+1 else 1
        best=maxOf(best,length)
        last=date
    }
    fun current(today:LocalDate)=if(last==today || last==today.minusDays(1)) length else 0
}

// Rebuild the first qualifying date from saved history, including backfills and merged backups.
class Achievements(days:Map<LocalDate,DayTotal>,today:LocalDate,val goal:Long) {
    val medals:List<Medal>
    val earned:List<Medal>
    val next:Medal?
    val currentDays:Int
    val currentGoals:Int
    val bestGoals:Int
    val activeDays:Int
    val weekGoals:Int

    init {
        val dates=days.keys.filter { it<=today }.sorted()
        val monday=Period.WEEK.first(today)
        val attended=RunLength()
        val met=RunLength()
        val values=LongArray(Milestone.entries.size)
        val first=Milestone.entries.associateWith { mutableListOf<LocalDate>() }
        fun update(type:Milestone, value:Long, date:LocalDate) {
            values[type.ordinal]=value
            val history=first.getValue(type)
            while(history.size<type.targets.size && value>=type.threshold(history.size)) {
                history.add(date)
            }
        }
        var week=0
        var sessions=0L
        var time=0L
        var targets=0L
        var reviews=0L
        for(date in dates) {
            val day=days.getValue(date)
            attended.add(date)
            if(day.seconds>=goal) {
                met.add(date)
                if(date>=monday) week++
            }
            sessions+=day.count
            time+=day.seconds
            targets+=day.targets
            reviews+=day.reviews
            update(Milestone.SESSIONS,sessions,date)
            update(Milestone.HOURS,time,date)
            update(Milestone.CHECK_IN,attended.best.toLong(),date)
            update(Milestone.DAILY_GOAL,met.best.toLong(),date)
            update(Milestone.TARGETS,targets,date)
            update(Milestone.REVIEWS,reviews,date)
        }
        activeDays=dates.size
        currentDays=attended.current(today)
        currentGoals=met.current(today)
        bestGoals=met.best
        weekGoals=week
        medals=Milestone.entries.flatMap { type ->
            val value=values[type.ordinal]
            val current=when(type) {
                Milestone.CHECK_IN -> currentDays.toLong()
                Milestone.DAILY_GOAL -> currentGoals.toLong()
                else -> value
            }
            type.targets.indices.map { i-> Medal(type,i,value,first.getValue(type).getOrNull(i),current) }
        }
        earned=medals.filter { it.unlocked }.sortedByDescending { it.earned }
        next=medals.filterNot { it.unlocked }.maxByOrNull { it.progress }
    }

    fun newlyEarned(previous:Achievements):List<Medal> {
        if(goal!=previous.goal) return emptyList()
        val existing=previous.earned.map { it.id }.toSet()
        return earned.filterNot { it.id in existing }
    }
}
