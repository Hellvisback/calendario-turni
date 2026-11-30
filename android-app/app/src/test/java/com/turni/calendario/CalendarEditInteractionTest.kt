package com.turni.calendario

import com.turni.calendario.model.ReperibilitaConfig
import com.turni.calendario.model.ReperibilitaMode
import com.turni.calendario.repository.DatabaseSnapshot
import com.turni.calendario.repository.ShiftRepository
import com.turni.calendario.sync.DatabaseRestore
import com.turni.calendario.ui.screens.calendarCycleMarkerLayout
import com.turni.calendario.ui.screens.calendarNeedsSelectiveEraser
import com.turni.calendario.ui.screens.calendarPeriodContains
import com.turni.calendario.ui.screens.calendarPaintCellReveal
import com.turni.calendario.ui.screens.calendarPaintDates
import com.turni.calendario.ui.screens.CalendarPaintRequest
import com.turni.calendario.ui.screens.rotationCycleNumber
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class CalendarEditInteractionTest {
    private val start=LocalDate.of(2026,10,28)

    @Test fun firstPeriodTapDoesNotPreviewOtherDays() {
        for(offset in -42L..42L)assertFalse(calendarPeriodContains(start,null,start.plusDays(offset)))
    }

    @Test fun completedPeriodIncludesBothEndsInEitherDirection() {
        val end=start.plusDays(5)
        for(offset in -2L..8L){
            val expected=offset in 0L..5L
            assertEquals(expected,calendarPeriodContains(start,end,start.plusDays(offset)))
            assertEquals(expected,calendarPeriodContains(end,start,start.plusDays(offset)))
        }
    }

    @Test fun rotationCycleMarkersContinueAcrossMonthBoundaries() {
        assertEquals(1,rotationCycleNumber(start,start,7))
        assertNull(rotationCycleNumber(start,start.minusDays(7),7))
        assertNull(rotationCycleNumber(start,start.plusDays(6),7))
        assertEquals(2,rotationCycleNumber(start,start.plusDays(7),7))
        assertEquals(9,rotationCycleNumber(start,start.plusDays(56),7))
        assertNull(rotationCycleNumber(start,start,0))
        assertNull(rotationCycleNumber(null,start,7))
    }

    @Test fun onlyMultipleAssignmentsNeedTheSelectiveEraser() {
        assertFalse(calendarNeedsSelectiveEraser(0))
        assertFalse(calendarNeedsSelectiveEraser(1))
        assertTrue(calendarNeedsSelectiveEraser(2))
        assertTrue(calendarNeedsSelectiveEraser(5))
    }

    @Test fun singleShiftAndOnCallEraseCanBeUndoneTogether() {
        val original=DatabaseSnapshot.capture()
        try {
            seedLegacyDemoRepository()
            ShiftRepository.calendarShifts.clear()
            ShiftRepository.dayExtraInfo.clear()
            ShiftRepository.reperibilitaConfig=ReperibilitaConfig(mode=ReperibilitaMode.MANUALE)
            val definition=ShiftRepository.shiftDefinitions.first{it.workProfileId==ShiftRepository.activeWorkProfileId}
            ShiftRepository.replaceShift(start,definition.id)
            ShiftRepository.setDayOnCallManual(start,true)
            ShiftRepository.clearWorkDayShifts(start,clearOnCall=true)
            assertTrue(ShiftRepository.getShiftsForDate(start).isEmpty())
            assertFalse(ShiftRepository.isOnCall(start))
            assertTrue(ShiftRepository.undo())
            assertEquals(definition.id,ShiftRepository.getShiftsForDate(start).single().shiftDefId)
            assertTrue(ShiftRepository.isOnCall(start))
        }finally{DatabaseRestore.apply(original)}
    }

    @Test fun rangePaintIncludesEveryInteriorDayAcrossMonthInBothDirections() {
        val end=start.plusDays(6)
        val visible=List(42){start.minusDays(8).plusDays(it.toLong())}
        val expected=(0L..6L).map{start.plusDays(it)}.toSet()
        assertEquals(expected,calendarPaintDates(CalendarPaintRequest(start,"test",1,end),visible))
        assertEquals(expected,calendarPaintDates(CalendarPaintRequest(end,"test",2,start),visible))
        assertEquals(expected.take(2).toSet(),calendarPaintDates(CalendarPaintRequest(start,"test",3,end),expected.take(2)))
        assertTrue(calendarPaintDates(CalendarPaintRequest(start,"test",4,end),listOf(start.minusDays(1))).isEmpty())
    }
    @Test fun appliedRangeUpdatesAllDaysAndOneUndoRestoresTheWholeOperation() {
        val original=DatabaseSnapshot.capture()
        try {
            seedLegacyDemoRepository()
            ShiftRepository.calendarShifts.clear()
            ShiftRepository.dayExtraInfo.clear()
            val model=ShiftRepository.shiftDefinitions.first{it.workProfileId==ShiftRepository.activeWorkProfileId}
            ShiftRepository.applyShiftRange(model.id,start.plusDays(6),start)
            for(offset in 0L..6L)assertEquals(model.id,ShiftRepository.getShiftsForDate(start.plusDays(offset)).single().shiftDefId)
            assertTrue(ShiftRepository.undo())
            assertTrue(ShiftRepository.calendarShifts.isEmpty())
        } finally {DatabaseRestore.apply(original)}
    }

    @Test fun rotationPaintRequestTracksPerDateDefinitionsAndStaggersReveal() {
        val d0 = start
        val d1 = start.plusDays(1)
        val d2 = start.plusDays(2)
        val request = CalendarPaintRequest(
            date = d0,
            definitionId = "MAT",
            sequence = 7L,
            endDate = d2,
            perDateDefinitions = mapOf(d0 to "MAT", d1 to "POM", d2 to "NOT"),
        )
        val visible = listOf(d0.minusDays(1), d0, d1, d2, d2.plusDays(1))
        val dates = calendarPaintDates(request, visible)
        assertEquals(setOf(d0, d1, d2), dates)
        assertEquals("MAT", request.definitionFor(d0))
        assertEquals("POM", request.definitionFor(d1))
        assertEquals("NOT", request.definitionFor(d2))

        val r0 = calendarPaintCellReveal(d0, dates, 0.45f)
        val r1 = calendarPaintCellReveal(d1, dates, 0.45f)
        val r2 = calendarPaintCellReveal(d2, dates, 0.45f)
        assertTrue(r0 > r1 && r1 >= r2)
        assertEquals(1f, calendarPaintCellReveal(d0, dates, 1f), .001f)
        assertEquals(1f, calendarPaintCellReveal(d1, dates, 1f), .001f)
        assertEquals(1f, calendarPaintCellReveal(d2, dates, 1f), .001f)
    }

    @Test fun cycleMarkerPillClearsSelectionStrokeAndDateRowOnNarrowCells() {
        for (cellWidthDp in listOf(46.85f, 54.3f)) {
            val center = cellWidthDp * 0.5f
            val rightPill = calendarCycleMarkerLayout(cellWidthDp, cycleMarkerOnLeft = false, digitCount = 1)
            assertTrue(rightPill.centerYDp - rightPill.heightDp / 2f >= 7.5f)
            assertTrue(rightPill.centerXDp + rightPill.widthDp / 2f <= cellWidthDp - 3.2f)
            assertTrue(rightPill.centerXDp - rightPill.widthDp / 2f >= center + 10.0f)

            val leftPill = calendarCycleMarkerLayout(cellWidthDp, cycleMarkerOnLeft = true, digitCount = 1)
            assertTrue(leftPill.centerYDp - leftPill.heightDp / 2f >= 7.5f)
            assertTrue(leftPill.centerXDp - leftPill.widthDp / 2f >= 3.2f)
            assertTrue(leftPill.centerXDp + leftPill.widthDp / 2f <= center - 10.0f)
        }
    }
}
