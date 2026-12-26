package cn.qishi.focus

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class FocusTest {
    private val start = Moment(1700000000000, 1000, 3)
    private fun at(ms: Long) = Moment(start.wall+ms, start.uptime+ms, start.boot)
    private val timer = FocusState(minutes=1).start(start).active!!

    @Test fun pauseResumeDoesNotCountTheGap() {
        val paused=timer.pause(at(11234))
        assertEquals(11234L,paused.elapsed(at(200000)))
        assertNull(paused.remaining(at(200000),1))
        assertEquals(0,paused.due(at(200000),1))
        val resumed=paused.resume(at(200000))
        assertEquals(48766L,resumed.remaining(at(200000),1))
        assertEquals(0,resumed.due(at(248765),1))
        assertEquals(1,resumed.due(at(248766),1))
    }

    @Test fun alertStagesAreIdempotentAndOvertimeCanBeDisabled() {
        val marked=timer.copy(notified=1)
        assertEquals(0,marked.due(at(60000),1))
        assertEquals(2,marked.due(at(120000),1))
        assertEquals(0,marked.due(at(120000),0))
        assertNull(marked.remaining(at(120000),0))
        assertEquals(2,timer.due(at(600000),1))
        assertEquals(0,marked.copy(notified=2).due(at(900000),1))
    }

    @Test fun usesMonotonicTimeUntilReboot() {
        assertEquals(1150L,timer.elapsed(at(1150).copy(wall=0)))
        assertEquals(90000L,timer.elapsed(at(90000).copy(boot=4,uptime=10)))
        assertEquals(0L,timer.elapsed(at(90000).copy(boot=4,wall=0)))
    }

    @Test fun savesActualElapsedSecondsAndKeepsOriginalClassification() {
        val state=FocusState(minutes=1).start(start)
        assertSame(state,state.start(at(50)))
        assertSame(state,state.finish("unfinished",true))
        val paused=state.copy(active=timer.pause(at(85555)),category="阅读")
        assertTrue(paused.finish("discarded",false).records.isEmpty())
        val saved=paused.finish("saved",true)
        assertNull(saved.active)
        assertEquals(Record("saved",start.wall,85,60,"学习"),saved.records.single())
        val tooShort=state.copy(active=timer.pause(at(990)))
        assertSame(tooShort,tooShort.finish("short",true))
    }

    @Test fun untargetedSessionsAndLongDurations() {
        val free=FocusState(down=false).start(start).active!!
        assertNull(free.remaining(at(3600000),1))
        assertEquals(0,free.due(at(3600000),1))
        assertEquals("01:00:00",digits(3600))
        assertEquals("24:00:00",digits(86400))
        assertEquals("01:05",digits(65))
        assertEquals("1小时2分钟3秒",duration(3723))
    }

    @Test fun summaryCountsGoalsSeparately() {
        val free=Record("1",0,90,0,"学习")
        val stats=Summary(listOf(free, Record("2",0,65,60,"学习"),Record("3",0,55,60,"")))
        assertEquals(210L,stats.seconds)
        assertEquals(2,stats.goals)
        assertEquals("50%",stats.rate)
        assertEquals(listOf("学习" to 155L,"" to 55L),stats.groups)
        assertEquals("—",Summary(listOf(free)).rate)
        assertEquals("—",Summary(emptyList()).rate)
    }

    @Test fun calendarBoundariesUseMondayAndLocalDates() {
        assertEquals(LocalDate.of(2025,12,29),Period.WEEK.first(LocalDate.of(2026,1,1)))
        assertEquals(LocalDate.of(2024,3,1),Period.MONTH.shift(LocalDate.of(2024,2,1),1))
        assertEquals(LocalDate.of(2027,1,1),Period.YEAR.shift(LocalDate.of(2026,1,1),1))
        assertEquals("2024年02月29日",Period.DAY.heading(LocalDate.of(2024,2,29)))
        val r=Record("x",0,4800,0,"")
        assertEquals(LocalDate.of(1969,12,31),r.date(java.time.ZoneOffset.ofHours(-1)))
    }
}
