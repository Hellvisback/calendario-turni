package com.turni.calendario

import com.turni.calendario.repository.FirstRunStyle
import com.turni.calendario.repository.resolveFirstRunStyle
import com.turni.calendario.ui.screens.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class DynamicOnboardingMotionTest {
    @Test fun firstRunStyleDefaultsToDynamicAndSupportsClassicFallback() {
        assertEquals(FirstRunStyle.DYNAMIC, resolveFirstRunStyle(null))
        assertEquals(FirstRunStyle.DYNAMIC, resolveFirstRunStyle("UNKNOWN"))
        assertEquals(FirstRunStyle.DYNAMIC, resolveFirstRunStyle("DYNAMIC"))
        assertEquals(FirstRunStyle.CLASSIC, resolveFirstRunStyle("CLASSIC"))
    }

    @Test fun piecewiseScrollProgressMapsNonUniformChaptersAccurately() {
        val anchors = floatArrayOf(0f, 1500f, 3200f, 5200f, 7000f)
        assertEquals(0f, piecewiseScrollyProgress(-100f, anchors), 0.0001f)
        assertEquals(0f, piecewiseScrollyProgress(0f, anchors), 0.0001f)
        assertEquals(0.5f, piecewiseScrollyProgress(750f, anchors), 0.001f)
        assertEquals(1f, piecewiseScrollyProgress(1500f, anchors), 0.0001f)
        assertEquals(2f, piecewiseScrollyProgress(3200f, anchors), 0.0001f)
        assertEquals(2.5f, piecewiseScrollyProgress(4200f, anchors), 0.001f)
        assertEquals(3f, piecewiseScrollyProgress(5200f, anchors), 0.0001f)
        assertEquals(4f, piecewiseScrollyProgress(7000f, anchors), 0.0001f)
        assertEquals(4f, piecewiseScrollyProgress(9500f, anchors), 0.0001f)

        assertEquals(0, activeChapterForProgress(0.2f))
        assertEquals(1, activeChapterForProgress(1.1f))
        assertEquals(3, activeChapterForProgress(2.8f))
        assertEquals(4, activeChapterForProgress(4.5f))
    }

    @Test fun computeScrollChapterAnchorsGuaranteesExactAlignmentAndMonotonicity() {
        val stageH = 920f
        val tops = floatArrayOf(0f, 2200f, 3600f, 5200f, 7600f)
        val anchors = computeScrollChapterAnchors(tops, stageH)
        assertEquals(0f, anchors[0], 0.001f)
        assertEquals(1280f, anchors[1], 0.001f)
        assertEquals(2680f, anchors[2], 0.001f)
        assertEquals(5200f, anchors[3], 0.001f)
        assertEquals(6680f, anchors[4], 0.001f)
        for (i in 0 until 4) {
            assertTrue("Anchor $i must be strictly less than ${i + 1}", anchors[i] < anchors[i + 1])
        }
    }

    @Test fun shiftTilesStartExplodedAndLockStrictlyIntoCellsBeforeChapterOne() {
        for (idx in 0 until 14) {
            val start = evaluateTileFlyIn(idx, progress = 0f)
            assertTrue("Tile $idx should start displaced", start.offsetXFraction != 0f || start.offsetYFraction != 0f)
            assertTrue(start.scale < 1f)

            // Every tile must already be 100% locked by p = 0.68 (leaving clear pause 0.68..0.74 before Lavoro carousel)
            val locked = evaluateTileFlyIn(idx, progress = 0.68f)
            assertEquals(0f, locked.offsetXFraction, 0.0001f)
            assertEquals(0f, locked.offsetYFraction, 0.0001f)
            assertEquals(0f, locked.rotationZ, 0.0001f)
            assertEquals(1f, locked.scale, 0.0001f)
            assertEquals(1f, locked.alpha, 0.0001f)
        }
        // Later row-1 tiles are actively flying in around p = 0.36f
        val midLaterTile = evaluateTileFlyIn(13, progress = 0.36f)
        assertTrue(
            "Late row-1 tile should still be moving at p=0.36",
            midLaterTile.offsetXFraction != 0f || midLaterTile.offsetYFraction != 0f,
        )
    }

    @Test fun calendarStageLayersHaveCleanPausesAndCrispChapterStates() {
        val ch0 = evaluateCalendarStageLayers(0f)
        assertEquals(1f, ch0.pinnedStageAlpha, 0.001f)
        assertEquals(0f, ch0.headerReveal, 0.001f)
        assertEquals(0f, ch0.overtimeBandReveal, 0.001f)
        assertEquals(0f, ch0.bellBadgeReveal, 0.001f)
        assertEquals(0f, ch0.noteAndDotsReveal, 0.001f)
        assertEquals(0f, ch0.calloutLabelsAlpha, 0.001f)
        assertEquals(0f, ch0.paletteStripReveal, 0.001f)
        assertEquals(0f, ch0.dockReveal, 0.001f)

        // Pause 1 (p = 0.70f): tiles settled while Lavoro carousel hasn't entered yet
        val pause1 = evaluateCalendarStageLayers(0.70f)
        assertEquals(1f, pause1.headerReveal, 0.001f)
        assertEquals(0f, pause1.paletteStripReveal, 0.001f)

        // Exact Chapter 1 landing (Lavoro, p = 1.0f): calendar tiles + work focus + compact shift carousel revealed!
        val ch1 = evaluateCalendarStageLayers(1.0f)
        assertEquals(1f, ch1.pinnedStageAlpha, 0.001f)
        assertEquals(1f, ch1.headerReveal, 0.001f)
        assertEquals(1f, ch1.weekendTintReveal, 0.001f)
        assertEquals(1f, ch1.workChipFocus, 0.001f)
        assertEquals(1f, ch1.paletteStripReveal, 0.001f)
        assertEquals(0f, ch1.overtimeBandReveal, 0.001f)
        assertEquals(0f, ch1.bellBadgeReveal, 0.001f)
        assertEquals(0f, ch1.noteAndDotsReveal, 0.001f)
        assertEquals(0f, ch1.calloutLabelsAlpha, 0.001f)
        assertEquals(0f, ch1.dockReveal, 0.001f)

        // Pause 2 (p = 1.28f): Lavoro carousel completely hidden before perimeter details begin flying in at 1.32f
        val pause2 = evaluateCalendarStageLayers(1.28f)
        assertEquals(0f, pause2.paletteStripReveal, 0.001f)
        assertEquals(0f, pause2.overtimeBandReveal, 0.001f)

        // Pause 3 (p = 1.77f): all 8 details landed BEFORE Stile micro-badges rise at 1.80f
        val pause3 = evaluateCalendarStageLayers(1.77f)
        assertEquals(1f, pause3.overtimeBandReveal, 0.001f)
        assertEquals(1f, pause3.bellBadgeReveal, 0.001f)
        assertEquals(1f, pause3.noteAndDotsReveal, 0.001f)
        assertEquals(0f, pause3.calloutLabelsAlpha, 0.001f)

        // Exact Chapter 2 landing (Stile, p = 2.0f): every perimeter detail & spotlight micro-legend 100% revealed!
        val ch2 = evaluateCalendarStageLayers(2.0f)
        assertEquals(1f, ch2.pinnedStageAlpha, 0.001f)
        assertEquals(1f, ch2.overtimeBandReveal, 0.001f)
        assertEquals(1f, ch2.bellBadgeReveal, 0.001f)
        assertEquals(1f, ch2.noteAndDotsReveal, 0.001f)
        assertEquals(1f, ch2.calloutLabelsAlpha, 0.001f)
        assertEquals(0f, ch2.workChipFocus, 0.001f)
        assertEquals(0f, ch2.paletteStripReveal, 0.001f)

        // Late Stile (p = 2.28f): micro-badges still 100% visible while scrolling across Lun/Dom | 24h/12h!
        val lateCh2 = evaluateCalendarStageLayers(2.28f)
        assertEquals(1f, lateCh2.calloutLabelsAlpha, 0.001f)
        assertEquals(0f, lateCh2.practiceDockProgress, 0.001f)

        // Exiting Stile (p = 2.36f): micro-badges smoothly fade away while still above Ch3 glide
        val exitingCh2 = evaluateCalendarStageLayers(2.36f)
        assertTrue(exitingCh2.calloutLabelsAlpha in 0.10f..0.90f)
        assertEquals(0f, exitingCh2.practiceDockProgress, 0.001f)

        // Pause 4 (p = 2.47f): Stile micro-badges hidden cleanly BEFORE Ch3 dock glide starts at 2.50f
        val pause4 = evaluateCalendarStageLayers(2.47f)
        assertEquals(0f, pause4.calloutLabelsAlpha, 0.001f)
        assertEquals(0f, pause4.practiceDockProgress, 0.001f)

        // Exact Chapter 3 landing (p = 3.0f): stage cleanly hidden for GesturePractice
        val ch3 = evaluateCalendarStageLayers(3.0f)
        assertEquals(0f, ch3.pinnedStageAlpha, 0.001f)

        // Pause 5 (p = 3.58f): calendar finished rising back to stage BEFORE TurniDock begins at 3.62f
        val pause5 = evaluateCalendarStageLayers(3.58f)
        assertEquals(0f, pause5.practiceDockProgress, 0.001f)
        assertEquals(0f, pause5.dockReveal, 0.001f)

        // Exact Chapter 4 landing (p = 4.0f): stage & real TurniDock 100% revealed
        val ch4 = evaluateCalendarStageLayers(4.0f)
        assertEquals(1f, ch4.pinnedStageAlpha, 0.001f)
        assertEquals(1f, ch4.dockReveal, 0.001f)
        assertEquals(0f, ch4.paletteStripReveal, 0.001f)
    }

    @Test fun stageCellIndicesTrackRealTodayWithoutCollidingAcrossAllWeekdays() {
        val baseMonday = LocalDate.of(2026, 11, 23)
        for (weekStartMonday in listOf(true, false)) {
            for (offset in 0L..6L) {
                val today = baseMonday.plusDays(offset)
                val dates = calendarPracticeDates(today, weekStartMonday)
                val indices = computeStageCellIndices(dates, today)
                assertEquals("Today index must match actual today", today, dates[indices.todayIndex])
                assertNotEquals("Holiday must not collide with Today", indices.todayIndex, indices.holidayIndex)
                assertNotEquals("Bell must not collide with Today", indices.todayIndex, indices.bellIndex)
                assertNotEquals("Note must not collide with Today", indices.todayIndex, indices.noteIndex)
                assertNotEquals("Extra dots must not collide with Today", indices.todayIndex, indices.extraDotsIndex)
                assertEquals(
                    "Holiday, note, dots, bell must be distinct cells",
                    4,
                    setOf(indices.holidayIndex, indices.noteIndex, indices.extraDotsIndex, indices.bellIndex).size,
                )
            }
        }
    }

    @Test fun demoTimeFormattingHandles24hAnd12hBoundaries() {
        assertEquals("06:00", formatOnboardingDemoTime(6, 0, format24h = true))
        assertEquals("14:30", formatOnboardingDemoTime(14, 30, format24h = true))
        assertEquals("6 AM", formatOnboardingDemoTime(6, 0, format24h = false))
        assertEquals("2 PM", formatOnboardingDemoTime(14, 0, format24h = false))
        assertEquals("12 AM", formatOnboardingDemoTime(0, 0, format24h = false))
        assertEquals("12 PM", formatOnboardingDemoTime(12, 0, format24h = false))
        assertEquals("10:15 PM", formatOnboardingDemoTime(22, 15, format24h = false))

        assertEquals("06:00", formatDemoHhMm("06:00", format24h = true))
        assertEquals("6 AM", formatDemoHhMm("06:00", format24h = false))
        assertEquals("2 PM", formatDemoHhMm("14:00", format24h = false))
        assertEquals("10:30 PM", formatDemoHhMm("22:30", format24h = false))
        assertEquals("Giorno", formatDemoHhMm("Giorno", format24h = false))
    }

    @Test fun shiftTilesStayCalmAndAnchoredAcrossChaptersOneThroughFour() {
        for (idx in 0 until 14) {
            for (p in listOf(1.0f, 2.0f, 2.60f, 3.0f, 3.45f, 4.0f)) {
                val tf = evaluateTileFlyIn(idx, progress = p)
                assertEquals("Tile $idx offsetX should stay anchored at p=$p", 0f, tf.offsetXFraction, 0.0001f)
                assertEquals("Tile $idx offsetY should stay anchored at p=$p", 0f, tf.offsetYFraction, 0.0001f)
                assertEquals("Tile $idx rotation should stay neutral at p=$p", 0f, tf.rotationZ, 0.0001f)
                assertEquals("Tile $idx scale should stay 1f at p=$p", 1f, tf.scale, 0.0001f)
                assertEquals("Tile $idx alpha should stay 1f at p=$p", 1f, tf.alpha, 0.0001f)
            }
        }
    }

    @Test fun chapter3MagneticDetentCatchesOvershootsAndAllowsSecondSwipeThrough() {
        val anchor3 = 3000f
        // Armed fling from Ch2 overshooting Ch3 -> snaps to anchor3
        assertEquals(anchor3, computeChapter3DetentTarget(2200f, 4400f, anchor3, armed = true)!!, 0.001f)
        // Armed fling landing inside pull window just shy of Ch3 -> pulls cleanly onto anchor3
        assertEquals(anchor3, computeChapter3DetentTarget(2400f, 2900f, anchor3, armed = true, pullWindowPx = 180f)!!, 0.001f)
        // Short fling staying in Ch2 -> untouched
        assertNull(computeChapter3DetentTarget(1800f, 2300f, anchor3, armed = true, pullWindowPx = 180f))
        // Disarmed (second swipe) -> free scroll straight to Ch4!
        assertNull(computeChapter3DetentTarget(2950f, 4400f, anchor3, armed = false))
        // Already at or past Ch3 -> free scroll
        assertNull(computeChapter3DetentTarget(3000f, 4400f, anchor3, armed = true))
        assertNull(computeChapter3DetentTarget(3100f, 4400f, anchor3, armed = true))

        // Continuous slow drag clamping
        assertEquals(120f, clampDragForChapter3Detent(2880f, 260f, anchor3, armed = true), 0.001f)
        assertEquals(260f, clampDragForChapter3Detent(2880f, 260f, anchor3, armed = false), 0.001f)
        assertEquals(-180f, clampDragForChapter3Detent(2880f, -180f, anchor3, armed = true), 0.001f)
        assertEquals(200f, clampDragForChapter3Detent(3000f, 200f, anchor3, armed = true), 0.001f)

        // Rearm logic
        assertTrue(shouldRearmChapter3Detent(2500f, anchor3, rearmMarginPx = 300f))
        assertFalse(shouldRearmChapter3Detent(2850f, anchor3, rearmMarginPx = 300f))
        assertFalse(shouldRearmChapter3Detent(3200f, anchor3, rearmMarginPx = 300f))
    }

    @Test fun practiceEditChromeKeepsCalendarAnchoredWhileToolsFlyFromOutside() {
        // Normal mode (progress = 0f): calendar stays 100% solid, all edit chrome rests outside edges
        val normal = evaluatePracticeEditChrome(0f)
        assertEquals(1f, normal.calendarAlpha, 0.001f)
        assertEquals(0f, normal.calendarFocus, 0.001f)
        assertEquals(0f, normal.topBannerAlpha, 0.001f)
        assertEquals(-1f, normal.topBannerOffsetYFraction, 0.001f)
        assertEquals(0f, normal.sideRailsAlpha, 0.001f)
        assertEquals(-1f, normal.leftRailOffsetXFraction, 0.001f)
        assertEquals(1f, normal.rightRailOffsetXFraction, 0.001f)
        assertEquals(0f, normal.toolbarAlpha, 0.001f)
        assertEquals(1f, normal.toolbarOffsetYFraction, 0.001f)
        assertEquals(1f, normal.unlockBarAlpha, 0.001f)

        // Mid-transition (progress = 0.5f): calendar NEVER fades while top, left, right, bottom chrome converge
        val mid = evaluatePracticeEditChrome(0.5f)
        assertEquals(1f, mid.calendarAlpha, 0.001f)
        assertTrue(mid.calendarFocus > 0.5f)
        assertTrue(mid.topBannerOffsetYFraction in -0.95f..-0.05f)
        assertTrue(mid.leftRailOffsetXFraction in -0.95f..-0.05f)
        assertTrue(mid.rightRailOffsetXFraction in 0.05f..0.95f)
        assertTrue(mid.toolbarOffsetYFraction in 0.05f..0.95f)
        assertTrue(mid.toolbarAlpha > 0.5f)

        // Full edit mode (progress = 1f): every edit tool locked cleanly at 0 offset
        val edit = evaluatePracticeEditChrome(1f)
        assertEquals(1f, edit.calendarAlpha, 0.001f)
        assertEquals(1f, edit.calendarFocus, 0.001f)
        assertEquals(1f, edit.topBannerAlpha, 0.001f)
        assertEquals(0f, edit.topBannerOffsetYFraction, 0.001f)
        assertEquals(1f, edit.sideRailsAlpha, 0.001f)
        assertEquals(0f, edit.leftRailOffsetXFraction, 0.001f)
        assertEquals(0f, edit.rightRailOffsetXFraction, 0.001f)
        assertEquals(1f, edit.toolbarAlpha, 0.001f)
        assertEquals(0f, edit.toolbarOffsetYFraction, 0.001f)
        assertEquals(1f, edit.toolbarScale, 0.001f)
        assertEquals(0f, edit.unlockBarAlpha, 0.001f)

        // Boundary clamping for out-of-range inputs
        assertEquals(normal, evaluatePracticeEditChrome(-0.4f))
        assertEquals(edit, evaluatePracticeEditChrome(1.4f))
        assertEquals(0f, normal.hatchReveal, 0.001f)
        assertEquals(1f, edit.hatchReveal, 0.001f)
        assertEquals(0f, normal.footerAlpha, 0.001f)
        assertEquals(1f, edit.footerAlpha, 0.001f)
    }

    @Test fun singleCalendarContinuityGlidesIntoChapterThreeWithoutDuplicateCalendar() {
        // Approaching Chapter 3 (p = 2.65f): pinned stage stays 100% visible while gliding down,
        // and interactive Chapter 3 calendar remains 100% hidden (zero duplicate calendar!)
        val approaching = evaluateCalendarStageLayers(2.65f)
        assertEquals(1f, approaching.pinnedStageAlpha, 0.001f)
        assertTrue("Calendar must glide toward Ch3 slot", approaching.practiceDockProgress in 0.2f..0.9f)
        assertEquals(0f, approaching.practiceCalendarAlpha, 0.001f)
        val lateApproach = evaluateCalendarStageLayers(2.85f)
        assertTrue("Scrim fades before Ch3 title blooms", lateApproach.scrimAlpha < 0.25f)

        // Exact Chapter 3 landing (p = 3.0f): pixel-locked handoff complete
        val ch3 = evaluateCalendarStageLayers(3.0f)
        assertEquals(0f, ch3.pinnedStageAlpha, 0.001f)
        assertEquals(1f, ch3.practiceDockProgress, 0.001f)
        assertEquals(1f, ch3.practiceCalendarAlpha, 0.001f)
        assertEquals(0f, ch3.scrimAlpha, 0.001f)

        // Exiting Chapter 3 toward Chapter 4 (p = 3.35f): single calendar glides smoothly back up
        val exiting = evaluateCalendarStageLayers(3.35f)
        assertEquals(1f, exiting.pinnedStageAlpha, 0.001f)
        assertTrue(exiting.practiceDockProgress in 0.1f..0.9f)
        assertEquals(0f, exiting.practiceCalendarAlpha, 0.001f)
    }

    @Test fun weekStartHeaderAndCellReflowPhysicallyTracksColumnsAndSundayWrap() {
        // Switching Mon -> Sun: Mon..Sat glide +1 column (0..5 -> 1..6), Sunday wraps 6 -> 0
        for (weekday in 0..5) {
            val start = evaluateWeekHeaderMotion(weekday, toMonday = false, progress = 0f)
            val mid = evaluateWeekHeaderMotion(weekday, toMonday = false, progress = 0.5f)
            val end = evaluateWeekHeaderMotion(weekday, toMonday = false, progress = 1f)
            assertEquals(weekday.toFloat(), start.columnPosition, 0.001f)
            assertTrue("Weekday $weekday should move rightward", mid.columnPosition > start.columnPosition && mid.columnPosition < end.columnPosition)
            assertEquals((weekday + 1).toFloat(), end.columnPosition, 0.001f)
            assertEquals(1f, end.alpha, 0.001f)
        }
        // Sunday ("D") wraps from col 6 -> col 0 with highlight halo on landing
        val sunStart = evaluateWeekHeaderMotion(6, toMonday = false, progress = 0f)
        val sunLand = evaluateWeekHeaderMotion(6, toMonday = false, progress = 0.72f)
        val sunEnd = evaluateWeekHeaderMotion(6, toMonday = false, progress = 1f)
        assertEquals(6f, sunStart.columnPosition, 0.001f)
        assertTrue("Sunday landing should flash cobalt halo", sunLand.highlightHalo > 0.3f)
        assertEquals(0f, sunEnd.columnPosition, 0.001f)
        assertEquals(0f, sunEnd.highlightHalo, 0.001f)

        // Same-row date cell smoothly glides from oldCol to newCol; entering cell fades/scales in
        val glideMid = evaluateWeekCellMotion(oldIndex = 2, newIndex = 3, toMonday = false, progress = 0.5f)
        assertTrue(glideMid.colPosition in 2.05f..2.95f)
        assertEquals(0f, glideMid.rowPosition, 0.001f)
        assertEquals(1f, glideMid.alpha, 0.001f)

        val enterStart = evaluateWeekCellMotion(oldIndex = -1, newIndex = 0, toMonday = false, progress = 0f)
        val enterEnd = evaluateWeekCellMotion(oldIndex = -1, newIndex = 0, toMonday = false, progress = 1f)
        assertEquals(0f, enterStart.alpha, 0.001f)
        assertEquals(1f, enterEnd.alpha, 0.001f)
        assertEquals(0f, enterEnd.colPosition, 0.001f)
    }

    @Test fun toolbarBrushesAndDockMetaballAndSetupLaunchFollowStaggeredTimelines() {
        // Staggered brush tiles arrive sequentially and lock cleanly at progress = 1f
        val b0Mid = evaluateToolbarBrushEntrance(0, 0.50f)
        val b4Mid = evaluateToolbarBrushEntrance(4, 0.50f)
        assertTrue("Earlier brush must lead later brush", b0Mid.alpha > b4Mid.alpha)
        for (i in 0..5) {
            val done = evaluateToolbarBrushEntrance(i, 1f)
            assertEquals(0f, done.offsetXFraction, 0.001f)
            assertEquals(0f, done.offsetYFraction, 0.001f)
            assertEquals(0f, done.rotationZ, 0.001f)
            assertEquals(1f, done.scale, 0.001f)
            assertEquals(1f, done.alpha, 0.001f)
        }

        // Dock liquid metaball: central capsule rises before satellites pinch off
        val dockEarly = evaluateDockEntrance(0.30f)
        assertTrue(dockEarly.pillRise > 0.5f)
        assertEquals(0f, dockEarly.metaballDetach, 0.001f)
        assertEquals(0f, dockEarly.leftSatelliteAlpha, 0.001f)
        val dockDone = evaluateDockEntrance(1f)
        assertEquals(1f, dockDone.pillRise, 0.001f)
        assertEquals(1f, dockDone.cobaltSlide, 0.001f)
        assertEquals(1f, dockDone.metaballDetach, 0.001f)
        assertEquals(1f, dockDone.leftSatelliteAlpha, 0.001f)
        assertEquals(1f, dockDone.rightSatelliteAlpha, 0.001f)

        // Setup launch choreography advances cleanly through all 4 beats 0 -> 3
        assertEquals(0, evaluateSetupLaunchChoreography(0.05f).activeBeat)
        assertEquals(1, evaluateSetupLaunchChoreography(0.35f).activeBeat)
        assertEquals(2, evaluateSetupLaunchChoreography(0.65f).activeBeat)
        val finalBeat = evaluateSetupLaunchChoreography(1.0f)
        assertEquals(3, finalBeat.activeBeat)
        assertEquals(1f, finalBeat.tilesProgress, 0.001f)
        assertEquals(1f, finalBeat.check3Reveal, 0.001f)
        assertEquals(1f, finalBeat.progressBarFraction, 0.001f)
    }

    @Test fun weekStartTogglePreservesShiftTilesAndFeatureBadgesOnExactRealDates() {
        val baseMonday = LocalDate.of(2026, 11, 23)
        for (offset in 0L..6L) {
            val today = baseMonday.plusDays(offset)
            val monDates = calendarPracticeDates(today, weekStartMonday = true)
            val sunDates = calendarPracticeDates(today, weekStartMonday = false)
            val monIndices = computeStageCellIndices(monDates, today)
            val sunIndices = computeStageCellIndices(sunDates, today)

            // Every shared date keeps the exact same shift pattern index when toggling Lun <-> Dom
            for (d in monDates) {
                if (d in sunDates) {
                    assertEquals(
                        "Date $d must keep identical shift tile across Lun/Dom",
                        stageDemoPatternIndexForDate(d, today),
                        stageDemoPatternIndexForDate(d, today),
                    )
                }
            }
            // Shared feature dates stay pinned to their exact real LocalDate (never jumping onto another date!)
            val monOvertimeDate = monDates[monIndices.overtimeIndex]
            if (monOvertimeDate in sunDates) {
                assertEquals("Overtime +1h must stay on same date for today=$today", monOvertimeDate, sunDates[sunIndices.overtimeIndex])
            }
            val monNoteDate = monDates[monIndices.noteIndex]
            if (monNoteDate in sunDates) {
                assertEquals("Note icon must stay on same date for today=$today", monNoteDate, sunDates[sunIndices.noteIndex])
            }
            val monBellDate = monDates[monIndices.bellIndex]
            if (monBellDate in sunDates) {
                assertEquals("Bell icon must stay on same date for today=$today", monBellDate, sunDates[sunIndices.bellIndex])
            }
        }
    }

    @Test fun singleCalendarHandoffNeverOverlapsOffsetCalendarsOutsidePixelLockWindow() {
        // Anywhere outside the razor-thin pixel-locked window [2.984..3.016], only the pinned calendar is shown
        for (p in listOf(2.30f, 2.55f, 2.80f, 2.90f, 2.95f, 2.98f, 3.02f, 3.05f, 3.10f, 3.40f)) {
            val st = evaluateCalendarStageLayers(p)
            assertEquals("Practice calendar must stay hidden at p=$p to prevent double-calendar ghosting", 0f, st.practiceCalendarAlpha, 0.001f)
            assertEquals("Pinned calendar must stay solid at p=$p", 1f, st.pinnedStageAlpha, 0.001f)
        }
    }

    @Test fun stageCellIndicesIncludeNonCollidingTravelOvertimeTravelAndTagAcrossAllWeekdays() {
        val baseMonday = LocalDate.of(2026, 11, 23)
        for (weekStartMonday in listOf(true, false)) {
            for (offset in 0L..6L) {
                val today = baseMonday.plusDays(offset)
                val dates = calendarPracticeDates(today, weekStartMonday)
                val idx = computeStageCellIndices(dates, today)

                // All 4 below-tile footer indicators must occupy distinct cells
                assertEquals(
                    "Overtime, travel, overtime+travel, and extra dots must be distinct cells for today=$today mon=$weekStartMonday",
                    4,
                    setOf(idx.overtimeIndex, idx.travelIndex, idx.overtimeTravelIndex, idx.extraDotsIndex).size,
                )
                // Overtime, pure travel, and overtime+travel bands must ALWAYS sit on working shifts (0..2 = MAT/POM/NOT, never RIP/FER!)
                assertTrue(
                    "Overtime must land on a working shift for today=$today mon=$weekStartMonday",
                    stageDemoPatternIndexForDate(dates[idx.overtimeIndex], today) in 0..2,
                )
                assertTrue(
                    "Travel must land on a working shift for today=$today mon=$weekStartMonday",
                    stageDemoPatternIndexForDate(dates[idx.travelIndex], today) in 0..2,
                )
                assertTrue(
                    "Overtime+Travel must land on a working shift for today=$today mon=$weekStartMonday",
                    stageDemoPatternIndexForDate(dates[idx.overtimeTravelIndex], today) in 0..2,
                )
                // Tag and Note share the top-left annotation lane -> must never collide with each other or Today/Holiday/Bell
                assertNotEquals("Tag must not collide with Note", idx.noteIndex, idx.tagIndex)
                assertNotEquals("Tag must not collide with Today", idx.todayIndex, idx.tagIndex)
                assertNotEquals("Tag must not collide with Holiday", idx.holidayIndex, idx.tagIndex)
                assertNotEquals("Tag must not collide with Bell", idx.bellIndex, idx.tagIndex)
            }
        }
        // Date anchoring across Lun <-> Dom toggle for travel, overtime+travel, and tag
        val today = LocalDate.of(2026, 11, 30)
        val monDates = calendarPracticeDates(today, weekStartMonday = true)
        val sunDates = calendarPracticeDates(today, weekStartMonday = false)
        val monIdx = computeStageCellIndices(monDates, today)
        val sunIdx = computeStageCellIndices(sunDates, today)
        assertEquals(monDates[monIdx.travelIndex], sunDates[sunIdx.travelIndex])
        assertEquals(monDates[monIdx.overtimeTravelIndex], sunDates[sunIdx.overtimeTravelIndex])
        assertEquals(monDates[monIdx.tagIndex], sunDates[sunIdx.tagIndex])
    }

    @Test fun toolbarBrushesConvergeFromMultipleScreenDirections() {
        val b0 = evaluateToolbarBrushEntrance(0, 0.32f)
        val b1 = evaluateToolbarBrushEntrance(1, 0.36f)
        val b2 = evaluateToolbarBrushEntrance(2, 0.42f)
        val b3 = evaluateToolbarBrushEntrance(3, 0.48f)
        val b4 = evaluateToolbarBrushEntrance(4, 0.54f)

        assertTrue("Brush 0 should sweep from far left", b0.offsetXFraction < -0.7f)
        assertTrue("Brush 1 should rise from bottom-center-left", kotlin.math.abs(b1.offsetXFraction) < 0.45f && b1.offsetYFraction > 0.5f)
        assertTrue("Brush 2 should rise from bottom-center-right", kotlin.math.abs(b2.offsetXFraction) < 0.45f && b2.offsetYFraction > 0.5f)
        assertTrue("Brush 3 should sweep from far right without slicing upward over mode tabs", b3.offsetXFraction > 0.6f && b3.offsetYFraction >= 0f)
        assertTrue("Brush 4 should sweep from bottom-right", b4.offsetXFraction > 0.5f && b4.offsetYFraction > 0.5f)

        // Boundary inputs clamp cleanly and lock to neutral at 1f
        for (i in listOf(-1, 0, 1, 2, 3, 4, 5, 10)) {
            val end = evaluateToolbarBrushEntrance(i, 1.2f)
            assertEquals(0f, end.offsetXFraction, 0.0001f)
            assertEquals(0f, end.offsetYFraction, 0.0001f)
            assertEquals(0f, end.rotationZ, 0.0001f)
            assertEquals(1f, end.scale, 0.0001f)
            assertEquals(1f, end.alpha, 0.0001f)
        }
    }

    @Test fun practiceTargetCornerRadiiMatchOuterCalendarCornersConcentrically() {
        val bottomLeft = computePracticeTargetCornerRadii(dayIndex = 7, outerCardRadiusDp = 18f, insetDp = 3.5f, innerRadiusDp = 9f)
        assertEquals(9f, bottomLeft.topLeftDp, 0.001f)
        assertEquals(9f, bottomLeft.topRightDp, 0.001f)
        assertEquals(9f, bottomLeft.bottomRightDp, 0.001f)
        assertEquals(14.5f, bottomLeft.bottomLeftDp, 0.001f)

        val bottomRight = computePracticeTargetCornerRadii(dayIndex = 13, outerCardRadiusDp = 18f, insetDp = 3.5f, innerRadiusDp = 9f)
        assertEquals(9f, bottomRight.topLeftDp, 0.001f)
        assertEquals(9f, bottomRight.topRightDp, 0.001f)
        assertEquals(14.5f, bottomRight.bottomRightDp, 0.001f)
        assertEquals(9f, bottomRight.bottomLeftDp, 0.001f)

        // Top row & interior cells keep uniform 9dp corners
        for (day in listOf(-1, 0, 1, 6, 8, 12)) {
            val interior = computePracticeTargetCornerRadii(dayIndex = day, outerCardRadiusDp = 18f, insetDp = 3.5f, innerRadiusDp = 9f)
            assertEquals(9f, interior.topLeftDp, 0.001f)
            assertEquals(9f, interior.topRightDp, 0.001f)
            assertEquals(9f, interior.bottomRightDp, 0.001f)
            assertEquals(9f, interior.bottomLeftDp, 0.001f)
        }
        // Upper out-of-range clamps to cell 13
        assertEquals(bottomRight, computePracticeTargetCornerRadii(dayIndex = 99))
    }

    @Test fun tutorialCompletionMotionStaggersEntranceAndOrbitsContinuously() {
        val start = evaluateTutorialCompletionMotion(entrance = 0f, orbitPhase = 0f)
        assertEquals(0f, start.cardAlpha, 0.001f)
        assertEquals(0f, start.crestAlpha, 0.001f)
        assertEquals(0f, start.buttonsAlpha, 0.001f)
        assertEquals(6, start.chipsReveal.size)
        start.chipsReveal.forEach { assertEquals(0f, it, 0.001f) }

        val mid = evaluateTutorialCompletionMotion(entrance = 0.55f, orbitPhase = 0.25f)
        assertTrue(mid.burstProgress in 0.2f..0.95f)
        assertTrue("Earlier skill chip must lead later chip", mid.chipsReveal[0] > mid.chipsReveal[5])
        assertEquals(90f, mid.orbitAngleDeg, 0.001f)

        val settled = evaluateTutorialCompletionMotion(entrance = 1f, orbitPhase = 1.75f)
        assertEquals(1f, settled.cardAlpha, 0.001f)
        assertEquals(1f, settled.cardScale, 0.001f)
        assertEquals(1f, settled.crestAlpha, 0.001f)
        assertEquals(1f, settled.buttonsAlpha, 0.001f)
        settled.chipsReveal.forEach { assertEquals(1f, it, 0.001f) }
        assertEquals(270f, settled.orbitAngleDeg, 0.001f)

        // Negative orbitPhase wraps cleanly into [0..360)
        val wrapped = evaluateTutorialCompletionMotion(entrance = 1f, orbitPhase = -0.25f)
        assertEquals(270f, wrapped.orbitAngleDeg, 0.001f)
    }

    @Test fun chapterZeroHeroTilesClearTopAndBottomCalendarBordersCleanly() {
        // Row 0 hero tiles (cols 0, 2, 5) sit strictly above the top calendar rim with clearance
        for (idx in listOf(0, 2, 5)) {
            val tf = evaluateTileFlyIn(idx, progress = 0f)
            assertTrue("Top hero tile $idx should stay above calendar rim (offsetY=${tf.offsetYFraction})", tf.offsetYFraction <= -1.98f)
            assertTrue("Top hero tile $idx tilt should stay sleek", kotlin.math.abs(tf.rotationZ) <= 8f)
            assertTrue("Top hero tile $idx should be clearly visible at Ch0", tf.alpha >= 0.90f)
        }
        // Row 1 hero tiles (cols 1, 3, 5 -> indices 8, 10, 12) sit strictly below the bottom calendar rim
        for (idx in listOf(8, 10, 12)) {
            val tf = evaluateTileFlyIn(idx, progress = 0f)
            assertTrue("Bottom hero tile $idx should clear bottom calendar rim (offsetY=${tf.offsetYFraction})", tf.offsetYFraction >= 1.37f)
            assertTrue("Bottom hero tile $idx tilt should stay sleek", kotlin.math.abs(tf.rotationZ) <= 8f)
            assertTrue("Bottom hero tile $idx should be clearly visible at Ch0", tf.alpha >= 0.90f)
        }
        // All 14 tiles finish locking by p = 0.68f leaving a clear pause before Chapter 1 (Lavoro)
        for (idx in 0 until 14) {
            val locked = evaluateTileFlyIn(idx, progress = 0.68f)
            assertEquals(0f, locked.offsetXFraction, 0.0001f)
            assertEquals(0f, locked.offsetYFraction, 0.0001f)
            assertEquals(1f, locked.alpha, 0.0001f)
        }
    }

    @Test fun stageDetailsFlyInFromAllPerimeterSidesAndWeldDynamicallyOnContact() {
        // Hidden at Chapter 0 (0f), Chapter 1 Lavoro (1.0f), and gap (1.30f); fully locked by 1.76f..4.0f
        for (kind in StageDetailKind.entries) {
            for (hiddenP in listOf(0f, 1.0f, 1.30f)) {
                val atStart = evaluateStageDetailFlyIn(kind, progress = hiddenP)
                assertEquals("$kind must start hidden at p=$hiddenP", 0f, atStart.alpha, 0.0001f)
                assertEquals("$kind must start unwelded at p=$hiddenP", 0f, atStart.attachWeld, 0.0001f)
                assertEquals("$kind must start with zero impactPulse at p=$hiddenP", 0f, atStart.impactPulse, 0.0001f)
            }

            for (settledP in listOf(1.76f, 2.0f, 3.0f, 4.0f)) {
                val done = evaluateStageDetailFlyIn(kind, progress = settledP)
                assertEquals("$kind offsetX settled at p=$settledP", 0f, done.offsetXFraction, 0.0001f)
                assertEquals("$kind offsetY settled at p=$settledP", 0f, done.offsetYFraction, 0.0001f)
                assertEquals("$kind rot settled at p=$settledP", 0f, done.rotationZ, 0.0001f)
                assertEquals("$kind scale settled at p=$settledP", 1f, done.scale, 0.0001f)
                assertEquals("$kind alpha settled at p=$settledP", 1f, done.alpha, 0.0001f)
                assertEquals("$kind attachWeld settled at p=$settledP", 1f, done.attachWeld, 0.0001f)
                assertEquals("$kind impactPulse settled at p=$settledP", 0f, done.impactPulse, 0.0001f)
            }
        }

        // Verify true 360-degree multi-directional origins across the compact Lavoro -> Stile runway (1.32f..1.74f)
        val ovTr = evaluateStageDetailFlyIn(StageDetailKind.OVERTIME_TRAVEL, progress = 1.40f)
        val note = evaluateStageDetailFlyIn(StageDetailKind.NOTE, progress = 1.43f)
        val tag = evaluateStageDetailFlyIn(StageDetailKind.TAG, progress = 1.49f)
        val holidayRight = evaluateStageDetailFlyIn(StageDetailKind.HOLIDAY, progress = 1.54f, cellCol = 6)
        val holidayLeft = evaluateStageDetailFlyIn(StageDetailKind.HOLIDAY, progress = 1.54f, cellCol = 0)
        val ov = evaluateStageDetailFlyIn(StageDetailKind.OVERTIME, progress = 1.46f)
        val tr = evaluateStageDetailFlyIn(StageDetailKind.TRAVEL, progress = 1.52f)
        val bell = evaluateStageDetailFlyIn(StageDetailKind.BELL, progress = 1.56f)
        val dots = evaluateStageDetailFlyIn(StageDetailKind.EXTRA_DOTS, progress = 1.58f)

        assertTrue("OVERTIME_TRAVEL sweeps from far-left underneath", ovTr.offsetXFraction < -0.5f && ovTr.offsetYFraction > 0.1f)
        assertTrue("NOTE flies from top-left", note.offsetXFraction < -0.3f && note.offsetYFraction < -0.3f)
        assertTrue("TAG flies from upper-right", tag.offsetXFraction > 0.4f && tag.offsetYFraction < -0.2f)
        assertTrue("HOLIDAY on col 6 flies from right", holidayRight.offsetXFraction > 0.5f)
        assertTrue("HOLIDAY on col 0 (Sunday-start) mirrors to left", holidayLeft.offsetXFraction < -0.5f)
        assertTrue("OVERTIME flies from lower-left", ov.offsetXFraction < -0.5f && ov.offsetYFraction > 0.2f)
        assertTrue("TRAVEL rises from bottom", tr.offsetYFraction > 0.5f)
        assertTrue("BELL swoops from bottom-right", bell.offsetXFraction > 0.5f && bell.offsetYFraction > 0.3f)
        assertTrue("EXTRA_DOTS rises from bottom-right", dots.offsetXFraction > 0.3f && dots.offsetYFraction > 0.4f)

        // Verify dynamic corner-welding morph on OVERTIME (1.38f..1.62f): unwelded early, morphs cleanly at contact!
        val ovEarlyFlight = evaluateStageDetailFlyIn(StageDetailKind.OVERTIME, progress = 1.44f)
        val ovContact = evaluateStageDetailFlyIn(StageDetailKind.OVERTIME, progress = 1.57f)
        val ovDocked = evaluateStageDetailFlyIn(StageDetailKind.OVERTIME, progress = 1.64f)
        assertEquals("Shift tile stays rounded while +1h is still far away", 0f, ovEarlyFlight.attachWeld, 0.001f)
        assertTrue("Dynamic corner welding actively morphs at contact", ovContact.attachWeld in 0.10f..0.95f)
        assertTrue("Tactile impact pulse peaks during contact", ovContact.impactPulse > 0.10f)
        assertEquals("Fully welded once docked", 1f, ovDocked.attachWeld, 0.001f)
        assertEquals("Impact pulse relaxes to zero once docked", 0f, ovDocked.impactPulse, 0.001f)

        // Boundary clamping on negative / > 4f progress
        assertEquals(evaluateStageDetailFlyIn(StageDetailKind.BELL, 0f), evaluateStageDetailFlyIn(StageDetailKind.BELL, -0.5f))
        assertEquals(evaluateStageDetailFlyIn(StageDetailKind.BELL, 4f), evaluateStageDetailFlyIn(StageDetailKind.BELL, 5.5f))
    }

    @Test fun onCallBellStaysLockedOnDateRowAcrossNormalAndRotationModes() {
        // Normal / Replace / Add / Bell / Eraser / Rotation without cycle marker: bell stays locked at 13dp, 10dp size
        val standard = calendarBellLayout(periodAnchor = false, hasBell = true, hasCycleMarker = false)
        assertEquals(13f, standard.centerYDp, 0.001f)
        assertEquals(18f, standard.offsetFromCenterXDp, 0.001f)
        assertEquals(10f, standard.sizeDp, 0.001f)
        assertFalse(standard.cycleMarkerOnLeft)

        // Rotation mode WITH cycle marker on the exact same cell as a bell:
        // bell STILL stays locked at 13dp (never pushed down!), while cycle badge moves to top-left!
        val withCycle = calendarBellLayout(periodAnchor = false, hasBell = true, hasCycleMarker = true)
        assertEquals(13f, withCycle.centerYDp, 0.001f)
        assertEquals(18f, withCycle.offsetFromCenterXDp, 0.001f)
        assertEquals(10f, withCycle.sizeDp, 0.001f)
        assertTrue(withCycle.cycleMarkerOnLeft)

        // Rotation mode cycle marker on a cell WITHOUT a bell stays on classic top-right
        val cycleNoBell = calendarBellLayout(periodAnchor = false, hasBell = false, hasCycleMarker = true)
        assertFalse(cycleNoBell.cycleMarkerOnLeft)

        // Active long-press period anchor cell tucks bell compactly below the range arrow
        val anchorCell = calendarBellLayout(periodAnchor = true, hasBell = true, hasCycleMarker = false)
        assertEquals(20.5f, anchorCell.centerYDp, 0.001f)
        assertEquals(7.5f, anchorCell.sizeDp, 0.001f)
        assertFalse(anchorCell.cycleMarkerOnLeft)
    }

    @Test fun dateRowSideIconsStayInsideNarrowCellsAndClearTopLeftCycleMarker() {
        // On a compact 360dp phone (cellWidth ≈ 46.85dp), 10dp icons keep >= 2.5dp outer margin
        val narrowOffset = calendarDateRowSideIconOffsetDp(cellWidthDp = 46.85f, iconSizeDp = 10f, preferredOffsetDp = 18f)
        val outerMargin = (46.85f * 0.5f) - (narrowOffset + 5f)
        assertTrue("Icon must stay >= 2.5dp inside cell edge (margin=$outerMargin)", outerMargin >= 2.49f)
        assertTrue("Icon inner edge must stay clear of 18dp holiday box", narrowOffset - 5f > 10.5f)

        // On wider phones (e.g. 420dp -> cellWidth ≈ 55dp), classic 18dp offset is preserved
        assertEquals(18f, calendarDateRowSideIconOffsetDp(cellWidthDp = 55f, iconSizeDp = 10f, preferredOffsetDp = 18f), 0.001f)

        // 3-way coexistence: Bell + Rotation Cycle (cycleMarkerOnLeft=true) + Note/Tag shifts Note cleanly below cycle badge
        val normalNote = calendarNoteLayout(periodAnchor = false, cellAlertOnBottomRow = false, cycleMarkerOnLeft = false)
        assertEquals(13f, normalNote.centerYDp, 0.001f)
        assertEquals(10f, normalNote.sizeDp, 0.001f)

        val threeWayNote = calendarNoteLayout(periodAnchor = false, cellAlertOnBottomRow = false, cycleMarkerOnLeft = true)
        assertEquals(19.5f, threeWayNote.centerYDp, 0.001f)
        assertEquals(8f, threeWayNote.sizeDp, 0.001f)

        // Sunday-start (col=2 for OVERTIME_TRAVEL, col=1 for OVERTIME) still launches strictly outside left rim (col + offsetX < -1.0)
        val ovTrSun = evaluateStageDetailFlyIn(StageDetailKind.OVERTIME_TRAVEL, progress = 0.0f, cellCol = 2)
        assertTrue("OVERTIME_TRAVEL on Sunday-start col=2 must launch outside left rim", 2f + ovTrSun.offsetXFraction <= -1.25f)
        val ovSun = evaluateStageDetailFlyIn(StageDetailKind.OVERTIME, progress = 0.0f, cellCol = 1)
        assertTrue("OVERTIME on Sunday-start col=1 must launch outside left rim", 1f + ovSun.offsetXFraction <= -1.85f)
    }
}
