package cn.qishi.focus

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class AchievementTest {
    private val zone=ZoneId.of("Asia/Shanghai")
    private val today=LocalDate.of(2027,1,2)
    private fun row(offset:Int,seconds:Long=600,target:Long=0,review:Review?=null) =
        Record("r$offset",today.plusDays(offset.toLong()).atStartOfDay(zone).toInstant().toEpochMilli(),
            seconds,target,"学习",review)
    private fun book(rows:List<Record>,goal:Long=600) = Habits(rows,today,goal,zone).achievements
    private fun Achievements.first(type:Milestone)=medals.first { it.type==type }

    @Test fun emptyAndFutureAreLockedAndInitialGoalIsAchievable() {
        val empty=book(listOf(row(1,10000,60,Review(note="未来"))))
        assertEquals(24,empty.medals.map { it.id }.distinct().size)
        assertTrue(empty.earned.isEmpty())
        assertEquals(0,empty.activeDays)
        assertEquals(Milestone.SESSIONS,empty.next!!.type)
        assertTrue(empty.medals.all { it.progress==0.0 })
    }

    @Test fun sortedDaysAndBackfillsDetermineFirstCrossingNotImportOrder() {
        val a=row(-2,1800)
        val b=row(0,1800)
        val c=row(-1,1800)
        val original=book(listOf(b,a))
        assertEquals(today.minusDays(2),original.first(Milestone.SESSIONS).earned)
        assertEquals(today,original.first(Milestone.HOURS).earned)
        val filled=book(listOf(b,c,a))
        assertEquals(today.minusDays(1),filled.first(Milestone.HOURS).earned)
        assertEquals(setOf(Milestone.CHECK_IN,Milestone.DAILY_GOAL),filled.newlyEarned(original).map { it.type }.toSet())
        assertTrue(original.newlyEarned(filled).isEmpty())
        assertEquals(filled.medals,book(listOf(a,b,c)).medals)
    }

    @Test fun calendarAndGalleryShareTheGoalButCheckInsNeedNoTarget() {
        val rows=listOf(row(-3),row(-2,1),row(-1,300),row(-1,300).copy(id="extra"))
        val history=book(rows)
        assertEquals(3,history.currentDays)
        assertEquals(3,history.activeDays)
        assertEquals(1,history.currentGoals)
        assertEquals(1,history.bestGoals)
        assertEquals(today.minusDays(1),history.first(Milestone.CHECK_IN).earned)
        assertNull(history.first(Milestone.DAILY_GOAL).earned)
        val lower=book(rows,1)
        assertEquals(3,lower.bestGoals)
        assertTrue(lower.newlyEarned(history).isEmpty())
        assertEquals(0L,lower.first(Milestone.TARGETS).value)
    }

    @Test fun interruptedStreakRetainsPastMedals() {
        val dated=book((-10..-4).map { row(it) } + row(0))
        assertEquals(1,dated.currentGoals)
        assertEquals(7,dated.bestGoals)
        assertEquals(1,dated.currentDays)
        assertEquals(today.minusDays(4),dated.medals.first { it.type==Milestone.CHECK_IN && it.target==7 }.earned)
        val next=dated.medals.first { it.type==Milestone.CHECK_IN && it.target==30 }
        assertEquals("29 天",next.remaining)
        assertEquals(1.0/30,next.progress,0.00001)
        assertEquals(2,dated.earned.count { it.type==Milestone.DAILY_GOAL })
    }

    @Test fun feedbackNeedsRatingOrContentAndEachTargetIsCountedOnce() {
        val rows=listOf(row(-4,60,60,Review("task")),row(-3,59,60,Review(note="   ")),
            row(-2,80,60,Review(rating=2)),row(-1,60,0,Review(note="完成",rating=4)),row(0,60,0,Review(note="完成")))
        val report=book(rows)
        assertEquals(3L,report.first(Milestone.REVIEWS).value)
        assertEquals(today.minusDays(2),report.first(Milestone.REVIEWS).earned)
        assertEquals(2L,report.first(Milestone.TARGETS).value)
        assertEquals(5L,report.first(Milestone.SESSIONS).value)
    }

    @Test fun timeBoundaryAndFullCollection() {
        assertNull(book(listOf(row(0,3599))).first(Milestone.HOURS).earned)
        assertEquals(today,book(listOf(row(0,3600))).first(Milestone.HOURS).earned)
        val history=book((-199..0).map { row(it,9000,60,Review(rating=5)) })
        assertEquals(24,history.earned.size)
        assertNull(history.next)
        assertTrue(history.medals.all { it.progress==1.0 })
        assertTrue(history.newlyEarned(history).isEmpty())
    }
}
