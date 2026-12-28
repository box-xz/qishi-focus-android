package cn.qishi.focus

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class RoadmapTest {
    private val today=LocalDate.of(2026,12,28)
    private val day=today.toString()
    private val goal=Goal("g","Java",3,"2026-12-29")
    private val task=Task("t","Redis","学习",60,false,1,Schedule(day),goal.id,listOf(Step("缓存",day)))
    private val start=today.minusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val record=Record("r",start,1800,0,"学习",Review("t"))
    private val state=FocusState(goals=listOf(goal),tasks=listOf(task),records=listOf(record))

    @Test fun historicalTotalsDeadlineAndUnlink() {
        val p=state.progress(today).single()
        assertEquals(16,p.percent)
        assertEquals(today.plusDays(34),p.projected)
        assertEquals(75L,p.dailyMinutes)
        assertEquals(150L,state.progress(today.plusDays(1)).single().dailyMinutes)
        assertNull(state.progress(today.plusDays(2)).single().dailyMinutes)
        val unlinked=state.removeGoal("g")
        assertEquals(listOf(task.copy(goalId=null)),unlinked.tasks)
        assertEquals(state.records,unlinked.records)
        assertEquals(0L,state.unlink("t").progress(today).single().seconds)
    }

    @Test fun orderBudgetAndRest() {
        val urgent=task.copy(id="u",estimate=0,schedule=Schedule(day,day,priority=0))
        val high=task.copy(id="h",schedule=Schedule(day,priority=2))
        val all=state.copy(tasks=listOf(task,high,urgent,task.copy(id="later",schedule=Schedule("2027-01-01")),
            task.copy(id="done",done=true)))
        val slots=all.agenda(today,1300,5)
        assertEquals(listOf("u","h","t"),slots.map { it.task.id })
        assertTrue(slots.first().assumed)
        assertEquals(listOf(1300L,1330L,1395L),slots.map { it.start })
        assertEquals(1425L,slots.last().end)
        val running=all.start(Moment(1,1,1),"t").agenda(today,1300,5,600)
        assertEquals("t",running.first().task.id)
        assertEquals(1320L,running.first().end)
        assertEquals(1300L,all.agenda(today,1300,0).first().start)
    }

    @Test fun recurringChecklistAndDailyBudget() {
        val repeat=task.copy(schedule=Schedule(day,interval=1))
        assertTrue(task.steps.first().done(task,today.plusDays(1)))
        assertFalse(repeat.steps.first().done(repeat,today.plusDays(1)))
        assertEquals(listOf(Step("新"),Step("缓存",day),Step("缓存")),task.editSteps(listOf("新","缓存","缓存")))
        assertEquals(60L,state.copy(tasks=listOf(repeat)).agenda(today,0,0).single().end)
        assertTrue(state.copy(tasks=listOf(repeat.mark(today,true))).agenda(today,0,0).isEmpty())
    }
}
