package cn.qishi.focus

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class FeaturesTest {
    @Test fun plansAndWeeklyComparison() {
        val monday=LocalDate.of(2026,12,28)
        val day=monday.plusDays(2)
        val item=task.copy(schedule=Schedule(day.toString(),"",7,2))
        assertTrue(item.planned(day))
        assertFalse(item.planned(day.plusDays(1)))
        val completed=item.mark(day,true)
        assertTrue(completed.finished(day))
        assertTrue(completed.planned(day.plusWeeks(1)))
        assertFalse(completed.finished(day.plusWeeks(1)))
        val delayed=item.copy(schedule=item.schedule!!.copy(defer=day.plusDays(1).toString()))
        assertFalse(delayed.planned(day))
        assertTrue(delayed.planned(day.plusDays(1)))
        val other=task.copy(id="t2")
        val list=listOf(item,other)
        val reordered=FocusState(tasks=list).reorder(list,1,0)
        assertEquals("t2",reordered.tasks.sortedWith(taskOrder(day)).first().id)
        val zone=java.time.ZoneId.of("Asia/Shanghai")
        fun row(n:Long,sec:Long,rating:Int=0)=Record(n.toString(),monday.plusDays(n).atTime(9,15)
            .atZone(zone).toInstant().toEpochMilli(),sec,0,"阅读",Review(rating=rating))
        val report=Weekly(FocusState(dailyGoal=60,records=listOf(row(-7,3600),row(-4,7200),
            row(0,3600,5),row(2,1800,4))),monday,day,zone)
        assertEquals("较上周同期增加 50%",report.change)
        assertEquals("1 / 3 天",report.lines[1].second)
        assertEquals("08:00–10:00 · 4.5 分（2 次）",report.lines.last().second)
    }

    @Test fun completeImageOrMinimumFillForAnyAspectRatio() {
        for ((w,h) in listOf(390f to 844f, 360f to 800f, 840f to 390f)) {
            for ((iw,ih) in listOf(841 to 1870,1600 to 900,1024 to 1024,450 to 2400)) {
                val fit=wallpaperFrame(w,h,iw,ih,true)
                val fill=wallpaperFrame(w,h,iw,ih,false)
                assertTrue(fit.left>=-.001f && fit.top>=-.001f)
                assertTrue(fill.left<=.001f && fill.top<=.001f)
                for (r in listOf(fit,fill)) {
                    assertEquals(iw.toFloat()/ih,r.width/r.height,.0001f)
                    assertTrue(kotlin.math.abs(r.left)<.001f || kotlin.math.abs(r.top)<.001f)
                    assertEquals(w,2*r.left+r.width,.001f)
                    assertEquals(h,2*r.top+r.height,.001f)
                }
            }
        }
    }

    @Test fun wallpaperColorPreferenceOverridesAutomaticMode() {
        assertTrue(Scene("night").usesLightText(0,false))
        assertFalse(Scene("custom",false).usesLightText(1,true))
        assertTrue(Scene("lake",true).usesLightText(0,false))
        assertFalse(Scene("mist").usesLightText(2,false))
        assertTrue(Scene("custom").usesLightText(2,true))
    }

    private val task=Task("math","微积分","学习",45,false,5)
    private val active=FocusState(tasks=listOf(task),device=Device(pomodoro=true,plan=Plan(1,1,2,2,true)))
        .start(at(0),"math")
    private fun at(ms:Long)=Moment(100000+ms,ms,1)

    @Test fun shortRestAndLongRest() {
        val rest=active.advance(at(61000))!!.first
        assertEquals(60L,rest.records.single().seconds)
        assertEquals(task.id,rest.records.single().review!!.taskId)
        assertEquals(rest.records.single().id,rest.active!!.cycle!!.lastId)
        assertEquals(59000L,rest.active!!.remaining(at(61000),30))
        assertNull(rest.advance(at(61000)))
        val second=rest.advance(at(120000))!!.first
        assertEquals(2,second.active!!.cycle!!.round)
        assertEquals(task.id,second.active!!.taskId)
        val long=second.advance(at(180000))!!.first
        assertEquals(120L,long.active!!.target)
        val ready=long.advance(at(300000))!!.first
        assertNull(ready.active!!.since)
        assertTrue(ready.active!!.cycle!!.ready)
        assertEquals(2,ready.records.size)
        assertEquals(1,ready.active!!.nextRound(at(310000)).cycle!!.round)
    }

    @Test fun neverInventsUnattendedSessions() {
        val late=active.advance(at(86400000))!!.first
        assertEquals(1,late.records.size)
        assertTrue(late.active!!.cycle!!.ready)
        assertNull(late.advance(at(86400000)))
        val rest=active.advance(at(60000))!!.first
        assertNull(rest.advance(at(131000))!!.first.active!!.since)
        val paused=rest.copy(active=rest.active!!.pause(at(64000)))
        assertNull(paused.advance(at(900000)))
        assertEquals(56000L,paused.active!!.resume(at(900000)).remaining(at(900000),1))
    }

    @Test fun taskCompletionAndDeletePreserveReview() {
        val paused=active.copy(active=active.active!!.pause(at(3000)))
        assertSame(paused,paused.unlink(task.id))
        val review=Review(task.id,"完成第一章",4)
        val saved=paused.finish("r",true,review,true)
        assertTrue(saved.tasks.first().done)
        assertEquals(3L,saved.records.single().seconds)
        assertEquals(review.copy(taskId=null),saved.unlink(task.id).records.single().review)
        assertFalse(paused.finish("r",false,review,true).tasks.first().done)
    }

    @Test fun mergeKeepsLocalAndDeduplicates() {
        val other=active.advance(at(60000))!!.first.copy(active=null)
        val first=Merge(FocusState(dailyGoal=90),other)
        assertEquals(1,first.added)
        assertEquals(1,first.taskCount)
        assertEquals(90,first.state.dailyGoal)
        val second=Merge(first.state,other)
        assertEquals(2,second.duplicates)
        assertEquals(first.state,second.state)
        val conflict=Merge(first.state,other.copy(tasks=listOf(task.copy(done=true)),
            records=listOf(other.records.single().copy(review=null))))
        assertEquals(2,conflict.conflicts)
        assertEquals(first.state,conflict.state)
    }

    @Test fun streakAndTodayCountSavedTime() {
        val today=LocalDate.of(2026,1,1)
        val records=(1L..3L).map { n->Record("r$n",today.minusDays(n).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(),600,0,"") }
        val days=Habits(records,today,600)
        assertEquals(3,days.current)
        assertEquals(3,days.best)
        assertEquals(3,days.week)
        assertEquals(99,days.percent(599))
        assertEquals(0,Habits(records,today.plusDays(1),600).current)
    }
}
