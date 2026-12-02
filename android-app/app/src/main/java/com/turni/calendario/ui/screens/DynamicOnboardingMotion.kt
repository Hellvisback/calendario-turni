package com.turni.calendario.ui.screens

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal const val SCROLL_LAST_CHAPTER = 4

/** Continuous normalized chapter progress `0f..4f` from vertical scroll pixels. */
internal fun scrollytellingProgress(scrollPx: Int, chapterSpanPx: Float): Float {
    if (chapterSpanPx <= 0f) return 0f
    return (scrollPx.toFloat() / chapterSpanPx).coerceIn(0f, SCROLL_LAST_CHAPTER.toFloat())
}

/**
 * Piecewise-linear chapter progress (`0f..anchors.lastIndex`) across measured chapter Y offsets.
 * Guarantees exact `0f, 1f, 2f, 3f, 4f` alignment even when chapters have different heights
 * (e.g. expanded accordions, large system fonts, or tall interactive practice).
 */
internal fun piecewiseScrollyProgress(scrollPx: Float, anchors: FloatArray): Float {
    if (anchors.size < 2) return 0f
    if (scrollPx <= anchors[0]) return 0f
    val lastIdx = anchors.lastIndex
    if (scrollPx >= anchors[lastIdx]) return lastIdx.toFloat()
    for (i in 0 until lastIdx) {
        val a = anchors[i]
        val b = anchors[i + 1]
        if (scrollPx <= b) {
            val span = (b - a).coerceAtLeast(1f)
            return (i + ((scrollPx - a) / span).coerceIn(0f, 1f)).coerceIn(0f, lastIdx.toFloat())
        }
    }
    return lastIdx.toFloat()
}

/**
 * Compute strictly monotonic scroll target Y offsets for Chapters 0..4 from measured chapter tops
 * and the actual measured height of the pinned calendar stage.
 * - Chapters 0, 1, 2, 4 land with their top right below [stageHeightPx] (zero clipping).
 * - Chapter 3 (`GesturePractice`) lands flush at the top of the viewport (`chTops[3]`).
 */
internal fun computeScrollChapterAnchors(
    chTops: FloatArray,
    stageHeightPx: Float,
): FloatArray {
    val result = FloatArray(5)
    if (chTops.size < 5) return result
    val safeStage = stageHeightPx.coerceAtLeast(0f)
    result[0] = 0f
    result[1] = (chTops[1] - safeStage).coerceAtLeast(result[0] + 1f)
    result[2] = (chTops[2] - safeStage).coerceAtLeast(result[1] + 1f)
    result[3] = chTops[3].coerceAtLeast(result[2] + 1f)
    result[4] = (chTops[4] - safeStage).coerceAtLeast(result[3] + 1f)
    return result
}

/** Nearest chapter index (`0..4`) for persistence and coarse step indicators. */
internal fun activeChapterForProgress(progress: Float): Int =
    progress.coerceIn(0f, SCROLL_LAST_CHAPTER.toFloat()).roundToInt().coerceIn(0, SCROLL_LAST_CHAPTER)

/** Cubic Hermite smoothstep mapping `[start, end]` -> `[0f, 1f]`. */
internal fun smoothRange(value: Float, start: Float, end: Float): Float {
    if (end <= start) return if (value >= end) 1f else 0f
    val t = ((value - start) / (end - start)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** Smooth bell curve peaking at `1f` inside `[peakStart, peakEnd]` and zero outside `[fadeInStart, fadeOutEnd]`. */
internal fun smoothWindow(
    value: Float,
    fadeInStart: Float,
    peakStart: Float,
    peakEnd: Float,
    fadeOutEnd: Float,
): Float = smoothRange(value, fadeInStart, peakStart) * (1f - smoothRange(value, peakEnd, fadeOutEnd))

/**
 * Deterministic 14-day demo shift pattern anchored to real calendar dates relative to [today]'s
 * Monday week anchor, matching `initialCalendarPractice` so every date preserves its OWN shift
 * tile when toggling `Lunedì <-> Domenica` and when docking into Chapter 3.
 */
private val stageDateShiftPattern = intArrayOf(0, 0, 1, 1, 2, 3, 3, 0, 0, 1, 2, 3, 4, 3)

internal fun stageDemoPatternIndexForDate(date: LocalDate, today: LocalDate): Int {
    val baseMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val offset = ChronoUnit.DAYS.between(baseMonday, date).toInt()
    val mod = Math.floorMod(offset, stageDateShiftPattern.size)
    return stageDateShiftPattern[mod]
}

/**
 * Dynamic, non-colliding feature cell indices for the 14-day TurniSync stage calendar,
 * anchored to REAL calendar dates relative to [today]'s Monday week start so every badge
 * (`+1h`, `TR`, `+1h|TR`, note, tag, `• •`, bell, holiday) physically glides WITH its real date
 * when toggling `Lun <-> Dom`.
 */
internal data class StageCellIndices(
    val todayIndex: Int,
    val holidayIndex: Int,
    val overtimeIndex: Int,
    val travelIndex: Int,
    val overtimeTravelIndex: Int,
    val noteIndex: Int,
    val tagIndex: Int,
    val extraDotsIndex: Int,
    val bellIndex: Int,
)

internal fun computeStageCellIndices(dates: List<LocalDate>, today: LocalDate): StageCellIndices {
    val todayIdx = dates.indexOfFirst { it == today }.takeIf { it >= 0 } ?: 0
    val baseMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    fun pickByMondayOffsets(
        preferredOffsets: IntArray,
        avoid: Set<Int>,
        requireWorkingShift: Boolean = false,
    ): Int {
        for (off in preferredOffsets) {
            val targetDate = baseMonday.plusDays(off.toLong())
            val idx = dates.indexOf(targetDate)
            if (idx in 0..13 && idx !in avoid &&
                (!requireWorkingShift || stageDemoPatternIndexForDate(targetDate, today) in 0..2)
            ) {
                return idx
            }
        }
        if (requireWorkingShift) {
            val workingFallback = (0..13).firstOrNull {
                it !in avoid && stageDemoPatternIndexForDate(dates[it], today) in 0..2
            }
            if (workingFallback != null) return workingFallback
        }
        return (0..13).first { it !in avoid }
    }

    // Anchored to exact weekday dates (Sun day+6 holiday, Mon2 day+7 overtime matching practice,
    // Wed day+2 note, Thu day+3 dots, Wed2 day+9 bell matching practice, Tue2 day+8 pure travel,
    // Tue1 day+1 overtime+travel, Fri1 day+4 tag) with full collision avoidance and week-3 fallbacks
    // when Sunday-start shifts the window past baseMonday+13, guaranteeing working shifts for bands.
    val holidayIdx = pickByMondayOffsets(intArrayOf(6, 13, 5, 12, 4, 19), setOf(todayIdx))
    val overtimeIdx = pickByMondayOffsets(
        intArrayOf(7, 1, 0, 2, 8, 14, 15),
        setOf(holidayIdx),
        requireWorkingShift = true,
    )
    val noteIdx = pickByMondayOffsets(intArrayOf(2, 3, 1, 8, 10, 16), setOf(todayIdx, holidayIdx, overtimeIdx))
    val extraDotsIdx = pickByMondayOffsets(intArrayOf(3, 4, 2, 10, 15, 17), setOf(todayIdx, holidayIdx, overtimeIdx, noteIdx))
    val bellIdx = pickByMondayOffsets(intArrayOf(9, 8, 10, 4, 16, 17), setOf(todayIdx, holidayIdx, overtimeIdx, noteIdx, extraDotsIdx))
    val travelIdx = pickByMondayOffsets(
        intArrayOf(8, 10, 4, 1, 14, 15, 16),
        setOf(holidayIdx, overtimeIdx, extraDotsIdx),
        requireWorkingShift = true,
    )
    val overtimeTravelIdx = pickByMondayOffsets(
        intArrayOf(1, 4, 10, 0, 2, 14, 15, 16, 17),
        setOf(holidayIdx, overtimeIdx, extraDotsIdx, travelIdx),
        requireWorkingShift = true,
    )
    val tagIdx = pickByMondayOffsets(intArrayOf(4, 10, 15, 1, 8, 17, 11), setOf(todayIdx, holidayIdx, noteIdx, bellIdx))
    return StageCellIndices(
        todayIndex = todayIdx,
        holidayIndex = holidayIdx,
        overtimeIndex = overtimeIdx,
        travelIndex = travelIdx,
        overtimeTravelIndex = overtimeTravelIdx,
        noteIndex = noteIdx,
        tagIndex = tagIdx,
        extraDotsIndex = extraDotsIdx,
        bellIndex = bellIdx,
    )
}

/**
 * Per-tile fly-in transform for the 14 real calendar shift tiles as the user scrolls from
 * Chapter 0 (`p = 0f`) into Chapter 1 (`p = 1f`).
 *
 * At `p = 0f`, outer hero tiles flank the bare calendar perimeter cleanly (never obscuring the
 * weekday letters or titles); all 14 tiles lock strictly to neutral `(0, 0, 0°, 1f, 1f)` by `p = 0.78f`
 * so Chapter 1 (`p = 1.0f`) is 100% crisp and settled.
 */
internal data class TileFlyInTransform(
    val offsetXFraction: Float,
    val offsetYFraction: Float,
    val rotationZ: Float,
    val scale: Float,
    val alpha: Float,
)

internal fun evaluateTileFlyIn(index: Int, progress: Float): TileFlyInTransform {
    val safeIndex = index.coerceIn(0, 13)
    val col = safeIndex % 7
    val row = safeIndex / 7
    val p = progress.coerceIn(0f, SCROLL_LAST_CHAPTER.toFloat())

    val centeredCol = (col - 3f) / 3f // -1f .. +1f
    val rowSign = if (row == 0) -1f else 1f
    val arcPhase = (safeIndex * 0.85f) - PI.toFloat() * 0.35f

    // Phase 1: Chapter 0 (Inizio) -> Chapter 1 (Lavoro) fly-in assembly (slow, legible settle before p = 1.0!)
    if (p < 1.5f) {
        val startP = 0.03f + (row * 0.16f) + (col * 0.038f)
        val endP = (startP + 0.44f).coerceAtMost(0.86f)
        val assembled = smoothRange(p, startP, endP)
        val away = 1f - assembled

        if (away <= 0.0001f) {
            return TileFlyInTransform(0f, 0f, 0f, 1f, 1f)
        }

        val isHeroTop = row == 0 && (col == 0 || col == 2 || col == 5)
        val isHeroBottom = row == 1 && (col == 1 || col == 3 || col == 5)
        val isHero = isHeroTop || isHeroBottom

        val offsetX = if (isHero) {
            (centeredCol * 0.32f + cos(arcPhase) * 0.12f) * away
        } else {
            (centeredCol * 1.15f + cos(arcPhase) * 0.18f) * away
        }
        val offsetY = if (row == 0) {
            (-2.03f - (if (col % 2 == 0) 0.04f else 0f) + sin(arcPhase) * 0.03f) * away
        } else {
            (1.42f + (if (col % 2 == 1) 0.06f else 0f) + sin(arcPhase) * 0.04f) * away
        }
        val rotZ = (if (col % 2 == 0) -7.5f else 7.5f) * away * rowSign
        val scale = (if (isHero) 0.90f else 0.82f) + (if (isHero) 0.10f else 0.18f) * assembled
        val alpha = if (isHero) {
            0.94f + 0.06f * assembled
        } else {
            smoothRange(assembled, 0.08f, 0.56f)
        }

        return TileFlyInTransform(
            offsetXFraction = offsetX,
            offsetYFraction = offsetY,
            rotationZ = rotZ,
            scale = scale,
            alpha = alpha.coerceIn(0f, 1f),
        )
    }

    // Chapters 1 -> 4: once assembled in Chapter 1, the shift tiles remain calm and anchored in place
    // so the calendar never violently explodes away when entering Chapter 3 practice.
    return TileFlyInTransform(0f, 0f, 0f, 1f, 1f)
}

/**
 * Every live TurniSync calendar detail annotation that flies dynamically in from OUTSIDE
 * all sides of the calendar during Chapter 1 (Lavoro) -> Chapter 2 (Stile) (`p: 1.12..1.92`),
 * matching the kinetic style of the shift tiles and welding dynamically onto its host shift/day on contact.
 */
internal enum class StageDetailKind {
    OVERTIME_TRAVEL,
    NOTE,
    OVERTIME,
    TAG,
    TRAVEL,
    HOLIDAY,
    BELL,
    EXTRA_DOTS,
}

internal data class StageDetailFlyInTransform(
    val offsetXFraction: Float,
    val offsetYFraction: Float,
    val rotationZ: Float,
    val scale: Float,
    val alpha: Float,
    /** Continuous `0f..1f` dynamic corner-welding & attachment factor triggered right as the badge docks. */
    val attachWeld: Float,
    /** Brief `0f -> 1f -> 0f` tactile lock-in pulse peaking at contact and settling strictly to `0f`. */
    val impactPulse: Float,
)

internal fun evaluateStageDetailFlyIn(
    kind: StageDetailKind,
    progress: Float,
    cellCol: Int? = null,
): StageDetailFlyInTransform {
    val p = progress.coerceIn(0f, SCROLL_LAST_CHAPTER.toFloat())
    val startP: Float
    val endP: Float
    var originX: Float
    val originY: Float
    val arcX: Float
    val arcY: Float
    var originRot: Float
    val initialScale: Float

    when (kind) {
        StageDetailKind.OVERTIME_TRAVEL -> {
            // 9 o'clock (far-left sweeping gently up from underneath) -> welds "+1h | TR" onto row-0 shift without crossing shift text!
            // Scales originX by cellCol so even on Sunday-start (col=2) the pill launches cleanly outside the left rim.
            startP = 1.12f
            endP = 1.54f
            originX = -((cellCol ?: 1).toFloat() + 1.30f)
            originY = 0.34f
            arcX = 0f
            arcY = 0.22f
            originRot = -14f
            initialScale = 0.74f
        }
        StageDetailKind.NOTE -> {
            // 11 o'clock (top-left above card) -> docks Nota icon beside day number
            startP = 1.18f
            endP = 1.60f
            originX = -1.15f
            originY = -1.08f
            arcX = -0.24f
            arcY = 0f
            originRot = -22f
            initialScale = 0.68f
        }
        StageDetailKind.OVERTIME -> {
            // 8 o'clock (far-left / lower-left) -> welds "+1h" onto row-1 shift (stays strictly outside left on both Lun & Dom)
            startP = 1.24f
            endP = 1.66f
            originX = -((cellCol ?: 0).toFloat() + 1.95f)
            originY = 0.88f
            arcX = 0f
            arcY = 0.24f
            originRot = -14f
            initialScale = 0.74f
        }
        StageDetailKind.TAG -> {
            // 1-2 o'clock (upper-right perimeter) -> docks Etichetta icon beside day number cleanly
            startP = 1.30f
            endP = 1.72f
            originX = 1.85f
            originY = -0.72f
            arcX = 0.20f
            arcY = -0.14f
            originRot = 18f
            initialScale = 0.68f
        }
        StageDetailKind.TRAVEL -> {
            // 6-7 o'clock (bottom-left below card) -> welds "TR" onto row-1 shift
            startP = 1.36f
            endP = 1.78f
            originX = -0.45f
            originY = 1.32f
            arcX = -0.20f
            arcY = 0f
            originRot = 13f
            initialScale = 0.74f
        }
        StageDetailKind.HOLIDAY -> {
            // 2-3 o'clock (far-right / upper-right; mirrors to far-left on Sunday-start!) -> frames holiday day
            startP = 1.42f
            endP = 1.83f
            val mirrorLeft = cellCol != null && cellCol <= 2
            originX = if (mirrorLeft) -1.85f else 1.85f
            originY = -0.68f
            arcX = 0f
            arcY = -0.22f
            originRot = if (mirrorLeft) -18f else 18f
            initialScale = 1.34f
        }
        StageDetailKind.BELL -> {
            // 4-5 o'clock (far-right / bottom-right) -> docks Reperibilità bell & chimes
            startP = 1.46f
            endP = 1.88f
            originX = 2.35f
            originY = 1.15f
            arcX = 0.26f
            arcY = 0.16f
            originRot = 26f
            initialScale = 0.72f
        }
        StageDetailKind.EXTRA_DOTS -> {
            // 5-6 o'clock (bottom-center-right) -> docks "• •" multi-shift pill
            startP = 1.50f
            endP = 1.92f
            originX = 1.35f
            originY = 1.52f
            arcX = 0.22f
            arcY = 0f
            originRot = -15f
            initialScale = 0.70f
        }
    }

    if (p <= startP) {
        return StageDetailFlyInTransform(
            offsetXFraction = originX,
            offsetYFraction = originY,
            rotationZ = originRot,
            scale = initialScale,
            alpha = 0f,
            attachWeld = 0f,
            impactPulse = 0f,
        )
    }
    if (p >= endP) {
        return StageDetailFlyInTransform(
            offsetXFraction = 0f,
            offsetYFraction = 0f,
            rotationZ = 0f,
            scale = 1f,
            alpha = 1f,
            attachWeld = 1f,
            impactPulse = 0f,
        )
    }

    val t = smoothRange(p, startP, endP)
    val flyT = smoothRange(t, 0.00f, 0.86f)
    val away = 1f - flyT
    val arc = sin(flyT * PI.toFloat())
    val attachWeld = smoothRange(t, 0.68f, 0.98f)
    val impactPulse = sin(smoothRange(t, 0.70f, 1.00f) * PI.toFloat())
    val alpha = smoothRange(t, 0.02f, 0.30f)
    val scale = initialScale + (1f - initialScale) * flyT + impactPulse * 0.055f

    return StageDetailFlyInTransform(
        offsetXFraction = originX * away + arcX * arc,
        offsetYFraction = originY * away + arcY * arc,
        rotationZ = originRot * away,
        scale = scale,
        alpha = alpha.coerceIn(0f, 1f),
        attachWeld = attachWeld.coerceIn(0f, 1f),
        impactPulse = impactPulse.coerceIn(0f, 1f),
    )
}

/**
 * Magnetic scroll detent for Chapter 3 (interactive practice):
 * - When scrolling down from above Chapter 3 while [armed], flings that approach or cross [anchor3]
 *   settle cleanly onto [anchor3] so the user never accidentally skips the hands-on tutorial.
 * - Once settled, the caller disarms the detent so the next downward swipe continues freely to Chapter 4.
 */
internal fun computeChapter3DetentTarget(
    currentY: Float,
    predictedEndY: Float,
    anchor3: Float,
    armed: Boolean,
    pullWindowPx: Float = 180f,
): Float? {
    if (!armed || anchor3 <= 0f) return null
    if (currentY >= anchor3) return null
    val triggerY = (anchor3 - pullWindowPx.coerceAtLeast(0f)).coerceAtLeast(0f)
    return if (predictedEndY >= triggerY) anchor3 else null
}

/**
 * Clamp a single continuous downward drag from above [anchor3] so it stops crisply at [anchor3]
 * while the Chapter 3 magnetic detent is [armed]. Upward drags are never clamped.
 */
internal fun clampDragForChapter3Detent(
    currentY: Float,
    scrollDeltaY: Float,
    anchor3: Float,
    armed: Boolean,
): Float {
    if (!armed || anchor3 <= 0f || scrollDeltaY <= 0f) return scrollDeltaY
    if (currentY >= anchor3) return scrollDeltaY
    val maxAllowed = (anchor3 - currentY).coerceAtLeast(0f)
    return scrollDeltaY.coerceAtMost(maxAllowed)
}

/** Re-arm the Chapter 3 magnetic detent once the user scrolls meaningfully back above Chapter 3. */
internal fun shouldRearmChapter3Detent(
    currentY: Float,
    anchor3: Float,
    rearmMarginPx: Float,
): Boolean = anchor3 > 0f && currentY < (anchor3 - rearmMarginPx.coerceAtLeast(1f))

/**
 * Pure choreography for Chapter 3 Normal <-> Edit Mode where the calendar stays 100% anchored
 * and solid (`calendarAlpha == 1f`) while every edit-mode element (diagonal background hatch,
 * top coach/lesson header, left & right side edit rails, bottom edit toolbar + staggered brushes,
 * and footer) flies in dynamically from outside the viewport edges and flies back out symmetrically.
 */
internal data class PracticeEditChromeState(
    val calendarAlpha: Float,
    val calendarFocus: Float,
    val hatchReveal: Float,
    val topBannerAlpha: Float,
    val topBannerOffsetYFraction: Float,
    val sideRailsAlpha: Float,
    val leftRailOffsetXFraction: Float,
    val rightRailOffsetXFraction: Float,
    val toolbarAlpha: Float,
    val toolbarOffsetYFraction: Float,
    val toolbarScale: Float,
    val footerAlpha: Float,
    val unlockBarAlpha: Float,
    val unlockBarOffsetYFraction: Float,
)

internal fun evaluatePracticeEditChrome(progress: Float): PracticeEditChromeState {
    val p = progress.coerceIn(0f, 1f)
    // Driven by a linear master clock (~840ms open / ~440ms close) so each element's cubic
    // smoothRange plays at a deliberate, clearly legible multi-directional cadence without double-easing!
    val unlockT = 1f - smoothRange(p, 0.00f, 0.28f)
    val hatchT = smoothRange(p, 0.06f, 0.68f)
    val focusT = smoothRange(p, 0.08f, 0.56f)
    val topT = smoothRange(p, 0.10f, 0.60f)
    val railT = smoothRange(p, 0.12f, 0.64f)
    val barT = smoothRange(p, 0.14f, 0.62f)
    return PracticeEditChromeState(
        calendarAlpha = 1f,
        calendarFocus = focusT,
        hatchReveal = hatchT,
        topBannerAlpha = topT,
        topBannerOffsetYFraction = -(1f - topT),
        sideRailsAlpha = railT,
        leftRailOffsetXFraction = -(1f - railT),
        rightRailOffsetXFraction = +(1f - railT),
        toolbarAlpha = smoothRange(p, 0.14f, 0.52f),
        toolbarOffsetYFraction = 1f - barT,
        toolbarScale = 0.92f + 0.08f * barT,
        footerAlpha = smoothRange(p, 0.68f, 0.98f),
        unlockBarAlpha = unlockT,
        unlockBarOffsetYFraction = 1f - unlockT,
    )
}

/**
 * Multi-directional staggered fly-in transform for each shift brush tile inside `NativeEditToolbar`
 * so tiles converge dramatically from across the screen (far-left, bottom-center, upper-right,
 * bottom-right) with expressive tilt and gentle spring pop before locking crisply in place.
 */
internal data class ToolbarBrushEntrance(
    val offsetXFraction: Float,
    val offsetYFraction: Float,
    val rotationZ: Float,
    val scale: Float,
    val alpha: Float,
)

internal fun evaluateToolbarBrushEntrance(index: Int, progress: Float): ToolbarBrushEntrance {
    val safeIdx = index.coerceIn(0, 8)
    val p = progress.coerceIn(0f, 1f)
    val start = (0.26f + safeIdx * 0.065f).coerceAtMost(0.62f)
    val end = (start + 0.34f).coerceAtMost(0.98f)
    val t = smoothRange(p, start, end)
    val away = 1f - t
    if (away <= 0.0001f) return ToolbarBrushEntrance(0f, 0f, 0f, 1f, 1f)
    val pop = sin(t * PI.toFloat()) * 0.07f
    val originX: Float
    val originY: Float
    val originRot: Float
    when (safeIdx % 6) {
        0 -> { // Leftmost tile: sweeps in from far left / lower-left
            originX = -1.95f
            originY = 0.40f
            originRot = -16f
        }
        1 -> { // 2nd tile: rises from bottom-center-left
            originX = -0.32f
            originY = 1.65f
            originRot = 10f
        }
        2 -> { // Center tile: pops up from bottom-center-right
            originX = 0.26f
            originY = 1.75f
            originRot = -9f
        }
        3 -> { // 4th tile: sweeps cleanly from far right (never slicing over the mode tabs above!)
            originX = 1.95f
            originY = 0.35f
            originRot = 15f
        }
        4 -> { // 5th tile: sweeps in from bottom-right
            originX = 1.55f
            originY = 1.45f
            originRot = -14f
        }
        else -> { // Extra 6th+ tile: glides in from lower-left
            originX = -1.55f
            originY = 1.35f
            originRot = 13f
        }
    }
    return ToolbarBrushEntrance(
        offsetXFraction = originX * away,
        offsetYFraction = originY * away,
        rotationZ = originRot * away,
        scale = 0.64f + 0.36f * t + pop,
        alpha = smoothRange(t, 0.04f, 0.50f),
    )
}

/**
 * Per-corner radii for the interactive practice cell target highlight so corner cells
 * (`dayIndex == 7` bottom-left, `dayIndex == 13` bottom-right) nest concentrically inside
 * the outer rounded calendar card (`outerCardRadiusDp - insetDp`) with zero corner overlap.
 */
internal data class TargetCellCornerRadii(
    val topLeftDp: Float,
    val topRightDp: Float,
    val bottomRightDp: Float,
    val bottomLeftDp: Float,
)

internal fun computePracticeTargetCornerRadii(
    dayIndex: Int,
    outerCardRadiusDp: Float = 18f,
    insetDp: Float = 3.5f,
    innerRadiusDp: Float = 9f,
): TargetCellCornerRadii {
    val safeIdx = dayIndex.coerceIn(0, 13)
    val row = safeIdx / 7
    val col = safeIdx % 7
    val concentric = (outerCardRadiusDp - insetDp).coerceAtLeast(innerRadiusDp)
    val bottomLeft = if (row == 1 && col == 0) concentric else innerRadiusDp
    val bottomRight = if (row == 1 && col == 6) concentric else innerRadiusDp
    return TargetCellCornerRadii(
        topLeftDp = innerRadiusDp,
        topRightDp = innerRadiusDp,
        bottomRightDp = bottomRight,
        bottomLeftDp = bottomLeft,
    )
}

/**
 * Pure choreography state for the upgraded "Hai finito il tutorial!" celebration modal:
 * staggered kinetic entrance (burst ring, elastic crest, 6 skill chips, copy & buttons)
 * paired with a continuous living orbital halo so the celebration feels alive and dynamic.
 */
internal data class TutorialCompletionMotionState(
    val cardAlpha: Float,
    val cardScale: Float,
    val crestScale: Float,
    val crestAlpha: Float,
    val burstProgress: Float,
    val titleAlpha: Float,
    val titleOffsetYFraction: Float,
    val chipsReveal: FloatArray,
    val buttonsAlpha: Float,
    val buttonsOffsetYFraction: Float,
    val orbitAngleDeg: Float,
    val haloPulse: Float,
)

internal fun evaluateTutorialCompletionMotion(
    entrance: Float,
    orbitPhase: Float,
): TutorialCompletionMotionState {
    val e = entrance.coerceIn(0f, 1f)
    val phase = ((orbitPhase % 1f) + 1f) % 1f
    val cardIn = smoothRange(e, 0.00f, 0.34f)
    val crestIn = smoothRange(e, 0.10f, 0.48f)
    val crestPop = sin(crestIn * PI.toFloat()) * 0.14f
    val titleIn = smoothRange(e, 0.28f, 0.62f)
    val buttonsIn = smoothRange(e, 0.56f, 0.94f)
    val chips = FloatArray(6) { idx ->
        val start = 0.36f + idx * 0.055f
        smoothRange(e, start, (start + 0.24f).coerceAtMost(0.96f))
    }
    val haloPulse = 0.5f + 0.5f * sin(phase * 2f * PI.toFloat() * 2f)
    return TutorialCompletionMotionState(
        cardAlpha = cardIn,
        cardScale = 0.86f + 0.14f * cardIn + sin(cardIn * PI.toFloat()) * 0.025f,
        crestScale = 0.45f + 0.55f * crestIn + crestPop,
        crestAlpha = crestIn,
        burstProgress = smoothRange(e, 0.12f, 0.78f),
        titleAlpha = titleIn,
        titleOffsetYFraction = 1f - titleIn,
        chipsReveal = chips,
        buttonsAlpha = buttonsIn,
        buttonsOffsetYFraction = 1f - buttonsIn,
        orbitAngleDeg = phase * 360f,
        haloPulse = haloPulse,
    )
}

/**
 * Physically faithful weekday header motion when toggling `Lunedì <-> Domenica`.
 * - Mon..Sat (`weekdayIndexMon0 in 0..5`) glide smoothly ±1 column with a subtle staggered wave.
 * - Sunday (`weekdayIndexMon0 == 6`, "D") lifts cleanly from its old outer edge and blooms into
 *   its new opposite edge with a cobalt highlight halo so the re-ordering reads effortlessly.
 */
internal data class WeekHeaderMotion(
    val columnPosition: Float,
    val liftFraction: Float,
    val scale: Float,
    val alpha: Float,
    val highlightHalo: Float,
)

internal fun evaluateWeekHeaderMotion(
    weekdayIndexMon0: Int,
    toMonday: Boolean,
    progress: Float,
): WeekHeaderMotion {
    val idx = weekdayIndexMon0.coerceIn(0, 6)
    val p = progress.coerceIn(0f, 1f)
    val fromMonday = !toMonday
    val oldCol = if (fromMonday) idx else (idx + 1) % 7
    val newCol = if (toMonday) idx else (idx + 1) % 7
    if (p >= 0.9999f) {
        return WeekHeaderMotion(newCol.toFloat(), 0f, 1f, 1f, 0f)
    }
    if (idx == 6) {
        // Sunday ("D") wraps between col 6 <-> col 0 with an expressive lift-and-bloom halo
        return if (p < 0.44f) {
            val outT = smoothRange(p, 0.00f, 0.44f)
            val edgeNudge = if (oldCol == 6) 0.34f else -0.34f
            WeekHeaderMotion(
                columnPosition = oldCol + edgeNudge * outT,
                liftFraction = outT,
                scale = 1f - 0.26f * outT,
                alpha = 1f - outT,
                highlightHalo = (1f - outT) * 0.45f,
            )
        } else {
            val inT = smoothRange(p, 0.40f, 0.96f)
            val edgeNudge = if (newCol == 0) -0.36f else 0.36f
            val pop = sin(inT * PI.toFloat())
            WeekHeaderMotion(
                columnPosition = newCol + edgeNudge * (1f - inT),
                liftFraction = 1f - inT,
                scale = 0.74f + 0.26f * inT + 0.16f * pop,
                alpha = smoothRange(inT, 0.0f, 0.55f),
                highlightHalo = sin(smoothRange(p, 0.42f, 1.0f) * PI.toFloat()),
            )
        }
    }
    // Mon..Sat slide smoothly ±1 column in a crisp wave
    val waveOrder = if (toMonday) idx else (5 - idx)
    val stagger = waveOrder * 0.036f
    val localT = smoothRange(p, stagger, (stagger + 0.74f).coerceAtMost(1f))
    val colPos = oldCol + (newCol - oldCol) * localT
    val arc = sin(localT * PI.toFloat())
    return WeekHeaderMotion(
        columnPosition = colPos,
        liftFraction = arc * 0.42f,
        scale = 1f + 0.035f * arc,
        alpha = 1f,
        highlightHalo = 0f,
    )
}

/**
 * Per-cell animated placement for a date moving between `prevDates` and `newDates` during
 * `Lunedì <-> Domenica` toggle:
 * - Same-row dates glide cleanly along their horizontal track (`oldCol -> newCol`).
 * - Row-wrapping or newly entering dates bloom smoothly into their target slot without
 *   streaking diagonally across the calendar grid.
 */
internal data class WeekCellMotion(
    val colPosition: Float,
    val rowPosition: Float,
    val liftFraction: Float,
    val scale: Float,
    val alpha: Float,
)

internal fun evaluateWeekCellMotion(
    oldIndex: Int,
    newIndex: Int,
    toMonday: Boolean,
    progress: Float,
): WeekCellMotion {
    val p = progress.coerceIn(0f, 1f)
    val newCol = (newIndex.coerceIn(0, 13)) % 7
    val newRow = (newIndex.coerceIn(0, 13)) / 7
    if (p >= 0.9999f) {
        return WeekCellMotion(newCol.toFloat(), newRow.toFloat(), 0f, 1f, 1f)
    }
    if (oldIndex in 0..13) {
        val oldCol = oldIndex % 7
        val oldRow = oldIndex / 7
        if (oldRow == newRow) {
            val waveOrder = if (toMonday) newCol else (6 - newCol)
            val stagger = waveOrder * 0.030f + newRow * 0.055f
            val localT = smoothRange(p, stagger, (stagger + 0.72f).coerceAtMost(1f))
            val arc = sin(localT * PI.toFloat())
            return WeekCellMotion(
                colPosition = oldCol + (newCol - oldCol) * localT,
                rowPosition = newRow.toFloat(),
                liftFraction = arc * 0.35f,
                scale = 1f - 0.03f * arc,
                alpha = 1f,
            )
        }
    }
    // Entering or cross-row-wrapped date: bloom crisply into its new cell from its outer edge
    val enterT = smoothRange(p, 0.34f, 0.96f)
    val edgeDir = if (newCol == 0) -0.28f else if (newCol == 6) 0.28f else 0f
    return WeekCellMotion(
        colPosition = newCol + edgeDir * (1f - enterT),
        rowPosition = newRow.toFloat(),
        liftFraction = (1f - enterT) * 0.45f,
        scale = 0.80f + 0.20f * enterT,
        alpha = smoothRange(enterT, 0.0f, 0.70f),
    )
}

/**
 * Pure liquid-metaball entrance choreography for the 4-button `TurniDock` in Chapter 4:
 * central capsule rises -> Cobalt active indicator slides onto Calendar -> liquid neck
 * stretches & pinches off into the Modifica (left) and Turni/Modelli (right) satellites.
 */
internal data class DockEntranceState(
    val pillRise: Float,
    val cobaltSlide: Float,
    val centerIconsPop: Float,
    val metaballDetach: Float,
    val leftSatelliteAlpha: Float,
    val rightSatelliteAlpha: Float,
    val leftSatelliteScale: Float,
    val rightSatelliteScale: Float,
)

internal fun evaluateDockEntrance(progress: Float): DockEntranceState {
    val p = progress.coerceIn(0f, 1f)
    val leftPop = smoothRange(p, 0.46f, 0.90f)
    val rightPop = smoothRange(p, 0.52f, 0.96f)
    return DockEntranceState(
        pillRise = smoothRange(p, 0.00f, 0.46f),
        cobaltSlide = smoothRange(p, 0.18f, 0.66f),
        centerIconsPop = smoothRange(p, 0.14f, 0.58f),
        metaballDetach = smoothRange(p, 0.34f, 0.98f),
        leftSatelliteAlpha = leftPop,
        rightSatelliteAlpha = rightPop,
        leftSatelliteScale = 0.70f + 0.30f * leftPop + 0.10f * sin(leftPop * PI.toFloat()),
        rightSatelliteScale = 0.70f + 0.30f * rightPop + 0.10f * sin(rightPop * PI.toFloat()),
    )
}

/**
 * Pure 4-beat grand finale choreography triggered when tapping "Apri il mio calendario".
 * Smoothly animates personalized work name, chosen style preferences, real shift tiles
 * assembling into the mini calendar, and a crisp celebratory handoff into `MainScreen`.
 */
internal data class SetupLaunchChoreographyState(
    val backdropAlpha: Float,
    val activeBeat: Int,
    val cardAlpha: Float,
    val cardScale: Float,
    val headerReveal: Float,
    val styleChipsReveal: Float,
    val tilesProgress: Float,
    val check1Reveal: Float,
    val check2Reveal: Float,
    val check3Reveal: Float,
    val celebrationRingProgress: Float,
    val progressBarFraction: Float,
)

internal fun evaluateSetupLaunchChoreography(progress: Float): SetupLaunchChoreographyState {
    val p = progress.coerceIn(0f, 1f)
    val activeBeat = when {
        p < 0.24f -> 0
        p < 0.52f -> 1
        p < 0.80f -> 2
        else -> 3
    }
    val cardIn = smoothRange(p, 0.04f, 0.24f)
    val exitZoom = smoothRange(p, 0.90f, 1.00f)
    return SetupLaunchChoreographyState(
        backdropAlpha = smoothRange(p, 0.00f, 0.10f),
        activeBeat = activeBeat,
        cardAlpha = cardIn,
        cardScale = (0.86f + 0.14f * cardIn) * (1f + 0.04f * exitZoom),
        headerReveal = smoothRange(p, 0.12f, 0.32f),
        styleChipsReveal = smoothRange(p, 0.24f, 0.50f),
        tilesProgress = smoothRange(p, 0.44f, 0.82f),
        check1Reveal = smoothRange(p, 0.22f, 0.38f),
        check2Reveal = smoothRange(p, 0.48f, 0.64f),
        check3Reveal = smoothRange(p, 0.74f, 0.88f),
        celebrationRingProgress = smoothRange(p, 0.78f, 0.98f),
        progressBarFraction = smoothRange(p, 0.02f, 0.92f),
    )
}

/**
 * Pure continuous animation state for every layer of the pinned real TurniSync calendar stage.
 * Guarantees 100% settled, razor-sharp rest states at exact integer chapters `0.0, 1.0, 2.0, 3.0, 4.0`
 * AND seamless single-calendar continuity gliding smoothly into Chapter 3's prestabilized slot!
 */
internal data class CalendarStageLayerState(
    val pinnedStageAlpha: Float,
    val pinnedStageScale: Float,
    val pinnedStageTranslationYFraction: Float,
    val practiceDockProgress: Float,
    val practiceCalendarAlpha: Float,
    val scrimAlpha: Float,
    val headerReveal: Float,
    val workChipFocus: Float,
    val weekendTintReveal: Float,
    val overtimeBandReveal: Float,
    val bellBadgeReveal: Float,
    val noteAndDotsReveal: Float,
    val calloutLabelsAlpha: Float,
    val paletteStripReveal: Float,
    val dockReveal: Float,
)

internal fun evaluateCalendarStageLayers(progress: Float): CalendarStageLayerState {
    val p = progress.coerceIn(0f, SCROLL_LAST_CHAPTER.toFloat())

    // Single-calendar dynamic continuity into Chapter 3:
    // As user scrolls from Ch2 -> Ch3 (p: 2.28 -> 2.95), the pinned calendar glides smoothly down
    // into Chapter 3's exact prestabilized slot while staying 100% solid (zero duplicate calendar!).
    // Handoff to interactive Chapter 3 calendar executes only once pixel-aligned at p ≈ 2.985..3.015,
    // and reverses cleanly on the way out to Chapter 4 (p: 3.05 -> 3.68).
    val practiceDockProgress = smoothWindow(p, fadeInStart = 2.28f, peakStart = 2.95f, peakEnd = 3.05f, fadeOutEnd = 3.68f)
    val practiceCalendarAlpha = smoothWindow(p, fadeInStart = 2.984f, peakStart = 2.996f, peakEnd = 3.004f, fadeOutEnd = 3.016f)
    val handoffHide = smoothWindow(p, fadeInStart = 2.988f, peakStart = 2.998f, peakEnd = 3.002f, fadeOutEnd = 3.012f)
    val stageVisible = 1f - handoffHide
    val scrimAlpha = 1f - smoothRange(practiceDockProgress, 0.36f, 0.80f)

    // Header glides in cleanly from top during 0 -> 1, softens cleanly while docking into Chapter 3
    val headerReveal = smoothRange(p, 0.24f, 0.84f) * (1f - smoothRange(practiceDockProgress, 0.04f, 0.54f))
    // Weekend column shading sweeps in during 0 -> 1, locked at 1.0 from Chapter 1 onward
    val weekendTintReveal = smoothRange(p, 0.14f, 0.74f)

    // Work chip & real shift carousel rail peak cleanly across Chapter 1 (Lavoro, 1.0 at p = 1.0!)
    val workChipFocus = smoothWindow(p, fadeInStart = 0.62f, peakStart = 0.90f, peakEnd = 1.18f, fadeOutEnd = 1.42f)
    val paletteStripReveal = smoothWindow(p, fadeInStart = 0.66f, peakStart = 0.94f, peakEnd = 1.18f, fadeOutEnd = 1.42f)

    // Signature TurniSync details sweep in during Lavoro (1.0) -> Stile (2.0) and peak crisply at p = 2.0!
    val overtimeBandReveal = smoothRange(p, 1.24f, 1.70f)
    val bellBadgeReveal = smoothRange(p, 1.46f, 1.88f)
    val noteAndDotsReveal = smoothRange(p, 1.50f, 1.92f)
    val calloutLabelsAlpha = smoothWindow(p, fadeInStart = 1.62f, peakStart = 1.92f, peakEnd = 2.24f, fadeOutEnd = 2.48f)

    // Real TurniDock liquid-metaball reveal across the approach into Chapter 4 (1.0 at p = 4.0!)
    val dockReveal = smoothRange(p, 3.36f, 3.96f)

    return CalendarStageLayerState(
        pinnedStageAlpha = stageVisible,
        pinnedStageScale = 1f,
        pinnedStageTranslationYFraction = 0f,
        practiceDockProgress = practiceDockProgress,
        practiceCalendarAlpha = practiceCalendarAlpha,
        scrimAlpha = scrimAlpha,
        headerReveal = headerReveal,
        workChipFocus = workChipFocus,
        weekendTintReveal = weekendTintReveal,
        overtimeBandReveal = overtimeBandReveal,
        bellBadgeReveal = bellBadgeReveal,
        noteAndDotsReveal = noteAndDotsReveal,
        calloutLabelsAlpha = calloutLabelsAlpha,
        paletteStripReveal = paletteStripReveal,
        dockReveal = dockReveal,
    )
}

/** Format a demo shift start time cleanly in either 24h or 12h mode for the onboarding previews. */
internal fun formatOnboardingDemoTime(hour24: Int, minute: Int, format24h: Boolean): String {
    val h = hour24.coerceIn(0, 23)
    val m = minute.coerceIn(0, 59)
    return if (format24h) {
        "%02d:%02d".format(h, m)
    } else {
        val period = if (h < 12) "AM" else "PM"
        val h12 = when {
            h == 0 -> 12
            h > 12 -> h - 12
            else -> h
        }
        if (m == 0) "$h12 $period" else "%d:%02d %s".format(h12, m, period)
    }
}

/** Parse a standard `HH:mm` string and display it according to [format24h]. */
internal fun formatDemoHhMm(raw: String, format24h: Boolean): String {
    if (format24h) return raw
    val parts = raw.trim().split(":")
    if (parts.size != 2) return raw
    val h = parts[0].toIntOrNull() ?: return raw
    val m = parts[1].toIntOrNull() ?: return raw
    return formatOnboardingDemoTime(h, m, format24h = false)
}
