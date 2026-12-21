package com.turni.calendario

import com.turni.calendario.model.*
import com.turni.calendario.ui.screens.ShiftMetric
import com.turni.calendario.ui.screens.reportGroupedDistribution
import com.turni.calendario.ui.screens.reportMetrics
import com.turni.calendario.ui.screens.reportRingBoundaries
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ReportMetricsTest {
    private val date=LocalDate.of(2026,10,26)
    @Test fun distributionIncludesEveryAssignedCategoryAndAllDayModel() {
        val definitions=ShiftCategory.values().mapIndexed { index,category ->
            ShiftDefinition("id$index","Personalizzato $index","X$index",category=category,isAllDay=index>0)
        }
        val assigned=definitions.mapIndexed { index,definition -> AssignedShift("a$index",date,definition.id) }
        val metrics=reportMetrics(assigned,definitions)
        assertEquals(definitions.map{it.id},metrics.map{it.definition.id})
        assertEquals(assigned.size,metrics.sumOf{it.count})
        assertEquals(4,reportRingBoundaries(metrics.map{it.count},10f,100f,10f).size)
    }
    @Test fun identicalNamesRemainDistinctAndUnusedDefinitionsStayOut() {
        val definitions=listOf(ShiftDefinition("a","POM","POM"),ShiftDefinition("b","POM","POM"),ShiftDefinition("unused","Notte","NOT"))
        val metrics=reportMetrics(listOf(AssignedShift("1",date,"b"),AssignedShift("2",date,"a"),AssignedShift("3",date,"b")),definitions)
        assertEquals(listOf("a","b"),metrics.map{it.definition.id})
        assertEquals(listOf(1,2),metrics.map{it.count})
    }
    @Test fun renamingDoesNotChangeDistributionAndActualHoursRemainAccurate() {
        val model=ShiftDefinition("custom","Notte serale","NS",startTime="22:00",endTime="06:00",breakMinutes=30)
        val assignments=listOf(AssignedShift("1",date,model.id,customEndTime="07:00",overtimeHours=.5f))
        val original=reportMetrics(assignments,listOf(model)).single()
        val renamed=reportMetrics(assignments,listOf(model.copy(name="Z",shortCode="Z"))).single()
        assertEquals(9f,original.hours,.001f)
        assertEquals(original.hours,renamed.hours,0f)
        assertEquals(original.count,renamed.count)
    }
    @Test fun emptyPeriodHasNoInventedDefaultModels() {
        assertTrue(reportMetrics(emptyList(),listOf(ShiftDefinition("a","Mattina","MAT"))).isEmpty())
    }
    @Test fun monthlyDistributionGroupsSingleDayShiftsIntoOther() {
        val mat = ShiftMetric(ShiftDefinition("mat", "MAT", "MAT"), count = 10, hours = 80f)
        val pom = ShiftMetric(ShiftDefinition("pom", "POM", "POM"), count = 8, hours = 64f)
        val rip = ShiftMetric(ShiftDefinition("rip", "RIP", "RIP", category = ShiftCategory.RIPOSO, isAllDay = true), count = 5, hours = 0f)
        val not = ShiftMetric(ShiftDefinition("not", "NOT", "NOT"), count = 4, hours = 32f)
        val form = ShiftMetric(ShiftDefinition("for", "FOR", "FOR"), count = 1, hours = 6f)
        val riu = ShiftMetric(ShiftDefinition("riu", "RIU", "RIU"), count = 1, hours = 2f)

        val slices = reportGroupedDistribution(listOf(form, mat, riu, pom, rip, not), periodDays = 31)

        assertEquals(listOf("mat", "pom", "rip", "not", "__other__"), slices.map { it.id })
        assertEquals(listOf(10, 8, 5, 4, 2), slices.map { it.count })
        assertEquals("Altro", slices.last().label)
        assertTrue(slices.last().isOther)
        assertNull(slices.last().definition)
        assertEquals(listOf("for", "riu"), slices.last().members.map { it.definition.id })
        assertEquals(8f, slices.last().hours, 0.001f)
    }
    @Test fun annualDistributionGroupsRareModelsBelowEightPercent() {
        val mat = ShiftMetric(ShiftDefinition("mat", "MAT", "MAT"), count = 100, hours = 800f)
        val pom = ShiftMetric(ShiftDefinition("pom", "POM", "POM"), count = 90, hours = 720f)
        val not = ShiftMetric(ShiftDefinition("not", "NOT", "NOT"), count = 63, hours = 504f)
        val rareA = ShiftMetric(ShiftDefinition("ra", "CORSO", "COR"), count = 4, hours = 24f)
        val rareB = ShiftMetric(ShiftDefinition("rb", "RIUN", "RIU"), count = 3, hours = 9f)

        val slices = reportGroupedDistribution(listOf(rareB, mat, rareA, pom, not), periodDays = 365)

        assertEquals(listOf("mat", "pom", "not", "__other__"), slices.map { it.id })
        assertEquals(listOf(100, 90, 63, 7), slices.map { it.count })
        assertEquals(listOf("ra", "rb"), slices.last().members.map { it.definition.id })
        assertEquals(33f, slices.last().hours, 0.001f)
    }
    @Test fun shortPeriodWithOnlySingleDayShiftsDoesNotCollapseIntoOther() {
        val a = ShiftMetric(ShiftDefinition("a", "MAT", "MAT"), count = 1, hours = 8f)
        val b = ShiftMetric(ShiftDefinition("b", "POM", "POM"), count = 1, hours = 8f)

        val slices = reportGroupedDistribution(listOf(a, b), periodDays = 2)

        assertEquals(listOf("a", "b"), slices.map { it.id })
        assertTrue(slices.none { it.isOther })
    }
}
