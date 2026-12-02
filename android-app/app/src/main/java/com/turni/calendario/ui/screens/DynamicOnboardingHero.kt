package com.turni.calendario.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.turni.calendario.model.ShiftDefinition
import com.turni.calendario.repository.starterShiftDefinitions
import com.turni.calendario.ui.components.SiteIconMotion
import com.turni.calendario.ui.components.TurniDock
import com.turni.calendario.ui.theme.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Lightweight, zero-recomposition articulated icon motion controller for all onboarding logos & icons.
 * Reads occur exclusively inside `SiteIconMotion`'s draw phase so triggering animations never recomposes parents.
 */
internal class IconMotionController(private val scope: CoroutineScope) {
    private val anim = Animatable(0f)
    private var job: Job? = null
    val progress: () -> Float = { anim.value }

    fun trigger(durationMs: Int = 560) {
        job?.cancel()
        job = scope.launch {
            anim.snapTo(0f)
            anim.animateTo(1f, tween(durationMillis = durationMs, easing = FastOutSlowInEasing))
            anim.snapTo(0f)
        }
    }
}

@Composable
internal fun rememberIconMotion(): IconMotionController {
    val scope = rememberCoroutineScope()
    return remember(scope) { IconMotionController(scope) }
}

/**
 * GPU-driven spring press compression + subtle highlight + haptic feedback for interactive onboarding controls.
 * Scale and tint are evaluated solely in `graphicsLayer` / `drawWithContent` phases (zero layout thrash).
 */
internal fun Modifier.dynamicPressClickable(
    enabled: Boolean = true,
    pressScale: Float = 0.962f,
    passThroughWhenDisabled: Boolean = false,
    onClick: () -> Unit,
): Modifier = composed {
    if (!enabled && passThroughWhenDisabled) return@composed this
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (isPressed && enabled) pressScale else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 520f),
        label = "dynPressScale",
    )
    val tintAlphaState = animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.09f else 0f,
        animationSpec = spring(dampingRatio = 0.9f, stiffness = 500f),
        label = "dynPressTint",
    )
    val pressTint = ObsidianPrimary
    this
        .graphicsLayer {
            val s = scaleState.value
            scaleX = s
            scaleY = s
        }
        .drawWithContent {
            drawContent()
            val a = tintAlphaState.value
            if (a > 0.002f) drawRect(pressTint.copy(alpha = a))
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClick = {
                runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                onClick()
            },
        )
}

/**
 * Cached pre-rendered shift tile bitmaps (standard rounded bottom + flat-bottom variant for welded `+1h` overtime).
 * Replaces 28+ per-frame Skia `Path.reset()` + rotated `drawText` calls with 14 hardware-accelerated bitmap blits.
 */
private class BakedShiftTileCache(
    val key: String,
    val roundedTiles: Array<Bitmap>,
    val flatBottomTiles: Array<Bitmap>,
) {
    fun recycle() {
        roundedTiles.forEach { if (!it.isRecycled) it.recycle() }
        flatBottomTiles.forEach { if (!it.isRecycled) it.recycle() }
    }
}

private fun bakeShiftTileBitmaps(
    tones: List<ShiftColorStyle>,
    codes: List<String>,
    times: List<String>,
    widthPx: Int,
    heightPx: Int,
    density: Float,
    fontScale: Float,
    mediumTypeface: Typeface,
    key: String,
): BakedShiftTileCache {
    val w = widthPx.coerceAtLeast(8)
    val h = heightPx.coerceAtLeast(8)
    val r = 5f * density
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    val rect = RectF()

    fun drawSingleTile(tone: ShiftColorStyle, code: String, time: String, flatBottom: Boolean): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(bmp)
        val wf = w.toFloat()
        val hf = h.toFloat()
        val midY = hf * 0.50f
        val botR = if (flatBottom) 0f else r

        // Bottom half (timeFill)
        paint.style = Paint.Style.FILL
        paint.color = tone.timeFill.toArgb()
        if (flatBottom) {
            c.drawRect(0f, midY, wf, hf, paint)
        } else {
            rect.set(0f, 0f, wf, hf)
            c.drawRoundRect(rect, botR, botR, paint)
        }

        // Top half (codeFill) using RRect + square join strip (zero Path tessellation)
        paint.color = tone.codeFill.toArgb()
        rect.set(0f, 0f, wf, midY + r.coerceAtMost(midY))
        c.drawRoundRect(rect, r, r, paint)
        c.drawRect(0f, (midY - r).coerceAtLeast(0f), wf, midY + 0.5f, paint)
        // Re-assert bottom half below midY cleanly so top rounded overlap never bleeds below midY
        paint.color = tone.timeFill.toArgb()
        if (flatBottom) {
            c.drawRect(0f, midY, wf, hf, paint)
        } else {
            val joinH = (hf - midY - botR).coerceAtLeast(0f)
            if (joinH > 0f) c.drawRect(0f, midY, wf, midY + joinH + 0.5f, paint)
            rect.set(0f, midY, wf, hf)
            c.drawRoundRect(rect, botR, botR, paint)
            c.drawRect(0f, midY, wf, (midY + botR).coerceAtMost(hf), paint)
        }

        // Left signature accent stripe (exact NativeMonthCanvas match)
        paint.color = tone.accent.toArgb()
        rect.set(2f * density, 4.5f * density, 3.5f * density, (hf - 4.5f * density).coerceAtLeast(6f * density))
        c.drawRoundRect(rect, 1f * density, 1f * density, paint)

        // Centered code text
        val cx = wf * 0.5f
        textPaint.typeface = Typeface.DEFAULT_BOLD
        textPaint.color = tone.codeInk.toArgb()
        textPaint.textSize = 10f * density * fontScale
        val maxCodeW = (wf - 8f * density).coerceAtLeast(10f * density)
        val measuredCode = textPaint.measureText(code).coerceAtLeast(1f)
        if (measuredCode > maxCodeW) textPaint.textSize *= (maxCodeW / measuredCode)
        val codeBase = hf * 0.27f - (textPaint.ascent() + textPaint.descent()) * 0.5f
        c.drawText(code, cx, codeBase, textPaint)

        // Centered start time (supporting 24h and compact 12h AM/PM)
        val suffix = time.takeLast(3)
        val maxTimeW = (wf - 3f * density).coerceAtLeast(10f * density)
        textPaint.typeface = mediumTypeface
        textPaint.color = tone.timeInk.toArgb()
        if (suffix != " AM" && suffix != " PM") {
            textPaint.textSize = 9.2f * density * fontScale
            val m = textPaint.measureText(time).coerceAtLeast(1f)
            if (m > maxTimeW) textPaint.textSize *= (maxTimeW / m)
            val base = hf * 0.74f - (textPaint.ascent() + textPaint.descent()) * 0.5f
            c.drawText(time, cx, base, textPaint)
        } else {
            val main = time.dropLast(3)
            val suf = suffix.trim()
            textPaint.textSize = 9.2f * density * fontScale
            val mainW = textPaint.measureText(main)
            textPaint.textSize = 9.2f * 0.68f * density * fontScale
            val sufW = textPaint.measureText(suf)
            val gap = 1.5f * density * fontScale
            val fit = minOf(1f, maxTimeW / (mainW + gap + sufW).coerceAtLeast(1f))
            val left = cx - (mainW + gap + sufW) * fit * 0.5f
            textPaint.textAlign = Paint.Align.LEFT
            textPaint.textSize = 9.2f * density * fontScale * fit
            val base = hf * 0.74f - (textPaint.ascent() + textPaint.descent()) * 0.5f
            c.drawText(main, left, base, textPaint)
            textPaint.textSize = 9.2f * 0.68f * density * fontScale * fit
            c.drawText(suf, left + (mainW + gap) * fit, base, textPaint)
            textPaint.textAlign = Paint.Align.CENTER
        }
        return bmp
    }

    val rounded = Array(tones.size) { i -> drawSingleTile(tones[i], codes[i], times[i], flatBottom = false) }
    val flat = Array(tones.size) { i -> drawSingleTile(tones[i], codes[i], times[i], flatBottom = true) }
    return BakedShiftTileCache(key, rounded, flat)
}

/**
 * Pinned, GPU-accelerated, 100% authentic TurniSync calendar stage driven continuously
 * by [progressProvider] (`0f..4f`).
 *
 * Fidelity & 60fps performance contract:
 * - Mirrors `NativeMonthCanvas` pixel-for-pixel.
 * - Pre-renders the shift tiles into tiny hardware-blitted Bitmaps (zero per-frame `Path.reset()`
 *   tessellation and zero rotated glyph-atlas thrashing during fly-in or scroll).
 * - Animates week-start (`Lun <-> Dom`), time format (`24h <-> 12h`), and theme transitions
 *   exclusively inside draw/`graphicsLayer` phases.
 * - Renders a lush, multi-stop vertical gradient scrim rising behind and beneath `TurniDock` in Ch4.
 */
@Composable
internal fun PinnedRealTurniSyncStage(
    progressProvider: () -> Float,
    workName: String,
    workIconKey: String,
    models: List<ShiftDefinition>,
    hasUserModels: Boolean,
    weekStartMonday: Boolean,
    timeFormat24h: Boolean,
    interactive: Boolean = true,
    imeCompact: Boolean,
    practiceCalendarTargetTopPx: Float = 0f,
    dockCaptionLabel: String? = null,
    onCoreMeasuredHeightPx: (Int) -> Unit,
    onDockIconTapped: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = TurniThemeState.dark
    val palette = remember(dark) { turniPalette(dark) }
    val densityObj = LocalDensity.current
    val density = densityObj.density
    val fontScale = densityObj.fontScale.coerceAtMost(1.35f)
    val activeModels = remember(models) {
        if (models.isNotEmpty()) models else starterShiftDefinitions("demo")
    }
    val today = remember { LocalDate.now() }
    val monthLabel = remember(today) {
        today.format(DateTimeFormatter.ofPattern("MMMM", Locale.ITALIAN))
            .replaceFirstChar { it.titlecase(Locale.ITALIAN) }
    }
    val yearLabel = remember(today) { today.year.toString() }
    val dates = remember(today, weekStartMonday) { calendarPracticeDates(today, weekStartMonday) }
    val cellIndices = remember(dates, today) { computeStageCellIndices(dates, today) }
    val italianWeekLetters = remember { listOf("L", "M", "M", "G", "V", "S", "D") }
    val tileTones = remember(activeModels, dark, palette) {
        activeModels.map { def ->
            shiftColorStyle(def.color, dark, Color(palette.surface), definitionId = def.id)
        }
    }
    val compactCodes = remember(activeModels) {
        activeModels.map { def -> getCompactShiftCode(def.id, def.shortCode) }
    }
    val startLabels = remember(activeModels, timeFormat24h) {
        activeModels.map { def ->
            if (def.isAllDay) "– –" else calendarStartLabel(def.startTime, timeFormat24h)
        }
    }
    val dayNumbers = remember(dates) { dates.map { it.dayOfMonth.toString() } }
    val datePatternIndices = remember(dates, today) {
        IntArray(14) { i -> stageDemoPatternIndexForDate(dates[i], today) }
    }

    // Zero-flash draw-phase animations when toggling Week Start (Lun/Dom), Time (24h/12h), Theme, or Badges!
    val weekReorderAnim = remember { Animatable(1f) }
    var lastObservedMonday by remember { mutableStateOf(weekStartMonday) }
    var animSyncedMonday by remember { mutableStateOf(weekStartMonday) }
    var prevDates by remember { mutableStateOf(dates) }
    var prevDayNumbers by remember { mutableStateOf(dayNumbers) }
    var prevDatePatternIndices by remember { mutableStateOf(datePatternIndices) }
    if (lastObservedMonday != weekStartMonday) {
        val oldDates = calendarPracticeDates(today, lastObservedMonday)
        prevDates = oldDates
        prevDayNumbers = oldDates.map { it.dayOfMonth.toString() }
        prevDatePatternIndices = IntArray(14) { i -> stageDemoPatternIndexForDate(oldDates[i], today) }
        lastObservedMonday = weekStartMonday
    }
    var stageCalendarTopPx by remember { mutableFloatStateOf(0f) }
    var stageCalendarHeightPx by remember { mutableFloatStateOf(0f) }

    val timeRippleAnim = remember { Animatable(1f) }
    val themeBreathAnim = remember { Animatable(1f) }
    val featureSpotlightAnim = remember { Animatable(0f) }
    var spotlightFeature by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(weekStartMonday) {
        if (animSyncedMonday != weekStartMonday) {
            weekReorderAnim.snapTo(0f)
            animSyncedMonday = weekStartMonday
            weekReorderAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = 820,
                    easing = LinearEasing,
                ),
            )
            prevDates = dates
            prevDayNumbers = dayNumbers
            prevDatePatternIndices = datePatternIndices
        }
    }

    var prev24h by remember { mutableStateOf(timeFormat24h) }
    LaunchedEffect(timeFormat24h) {
        if (prev24h != timeFormat24h) {
            prev24h = timeFormat24h
            timeRippleAnim.snapTo(0f)
            timeRippleAnim.animateTo(1f, spring(dampingRatio = 0.76f, stiffness = 210f))
        }
    }

    var prevDark by remember { mutableStateOf(dark) }
    LaunchedEffect(dark) {
        if (prevDark != dark) {
            prevDark = dark
            themeBreathAnim.snapTo(0f)
            themeBreathAnim.animateTo(1f, spring(dampingRatio = 0.80f, stiffness = 220f))
        }
    }

    val scope = rememberCoroutineScope()
    var spotlightJob by remember { mutableStateOf<Job?>(null) }
    var userTappedBadge by remember { mutableStateOf(false) }
    fun pulseStageFeature(feature: String, userInitiated: Boolean = true) {
        if (userInitiated) userTappedBadge = true
        spotlightFeature = feature
        spotlightJob?.cancel()
        spotlightJob = scope.launch {
            featureSpotlightAnim.snapTo(0f)
            featureSpotlightAnim.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
            delay(if (userInitiated) 680L else 860L)
            featureSpotlightAnim.animateTo(0f, tween(380, easing = FastOutSlowInEasing))
            if (spotlightFeature == feature) spotlightFeature = null
        }
    }

    // Isolated zero-UI side effect so crossing p = 1.80..2.18 NEVER recomposes the stage Canvas!
    StageHolidayAutoSpotlightEffect(
        progressProvider = progressProvider,
        userTappedBadgeProvider = { userTappedBadge },
        onPulseHoliday = { pulseStageFeature("holiday", userInitiated = false) },
    )

    // Articulated icon motion triggers for calendar header icons + month micro-nudge
    val leftChevMotion = rememberIconMotion()
    val rightChevMotion = rememberIconMotion()
    val workChipMotion = rememberIconMotion()
    val gearMotion = rememberIconMotion()
    val monthNudgeAnim = remember { Animatable(0f) }

    LaunchedEffect(workIconKey, workName) {
        workChipMotion.trigger(520)
    }

    // Smooth GPU color cross-fades for theme transitions — stored as State<Color> (NO `by` delegate!)
    // so reading `.value` inside Canvas/drawBehind produces ZERO recompositions during the 320ms fade!
    val animBgState = animateColorAsState(ObsidianBackground, tween(320, easing = FastOutSlowInEasing), label = "stageBg")
    val animSurfaceState = animateColorAsState(CalendarSurface, tween(320, easing = FastOutSlowInEasing), label = "stageSurf")
    val animWeekendState = animateColorAsState(CalendarWeekend, tween(320, easing = FastOutSlowInEasing), label = "stageWknd")
    val animTodayFillState = animateColorAsState(CalendarToday, tween(320, easing = FastOutSlowInEasing), label = "stageToday")

    // Pre-allocated native drawing tools (zero per-frame allocations)
    val mediumTypeface = remember { Typeface.create("sans-serif-medium", Typeface.NORMAL) }
    val bellOutline = remember {
        PathParser().parsePathString(
            "M10.27 21a2 2 0 0 0 3.46 0M3.26 15.33A1 1 0 0 0 4 17h16a1 1 0 0 0 .74-1.67C19.41 13.96 18 12.5 18 8A6 6 0 0 0 6 8c0 4.5-1.41 5.96-2.74 7.33"
        ).toPath()
    }
    val messageOutline = remember {
        PathParser().parsePathString("M4 4h16v16l-5-4H4V4ZM8 8h8M8 12h5").toPath()
    }
    val tagOutline = remember {
        PathParser().parsePathString("M20.59 13.41 13.42 20.59a2 2 0 0 1-2.83 0L2 12V2h10l8.59 8.58a2 2 0 0 1 0 2.83ZM7 7h.01").toPath()
    }
    val bandClipPath = remember { Path() }
    val tileWeldClipPath = remember { Path() }
    val weekendPath = remember { Path() }
    var cachedWeekendW by remember { mutableFloatStateOf(-1f) }
    var cachedWeekendH by remember { mutableFloatStateOf(-1f) }
    var cachedWeekendMonday by remember { mutableStateOf(weekStartMonday) }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER } }
    val bitmapPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
    val digitBounds = remember(density, fontScale) { mutableMapOf<String, RectF>() }
    val digitPath = remember { android.graphics.Path() }
    val prebakedDayOffsetX = remember(dayNumbers, density, fontScale) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.LEFT
            textSize = 12.5f * density * fontScale
            typeface = Typeface.DEFAULT_BOLD
        }
        val tmpPath = android.graphics.Path()
        val rect = RectF()
        FloatArray(dayNumbers.size) { i ->
            val t = dayNumbers[i]
            tmpPath.rewind()
            p.getTextPath(t, 0, t.length, 0f, 0f, tmpPath)
            tmpPath.computeBounds(rect, true)
            rect.centerX()
        }
    }
    val prebakedDayOffsetY = remember(dayNumbers, density, fontScale) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.LEFT
            textSize = 12.5f * density * fontScale
            typeface = Typeface.DEFAULT_BOLD
        }
        val tmpPath = android.graphics.Path()
        val rect = RectF()
        FloatArray(dayNumbers.size) { i ->
            val t = dayNumbers[i]
            tmpPath.rewind()
            p.getTextPath(t, 0, t.length, 0f, 0f, tmpPath)
            tmpPath.computeBounds(rect, true)
            rect.centerY()
        }
    }
    val prebakedHeaderBaselineDelta = remember(density, fontScale) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 10.5f * density * fontScale
            typeface = Typeface.DEFAULT_BOLD
        }
        (p.ascent() + p.descent()) * 0.5f
    }
    val cardClipPath = remember { Path() }
    var cachedClipW by remember { mutableFloatStateOf(-1f) }
    var cachedClipH by remember { mutableFloatStateOf(-1f) }
    var cachedScrimBrush by remember { mutableStateOf<Brush?>(null) }
    var cachedScrimBgArgb by remember { mutableIntStateOf(0) }
    var cachedScrimStartY by remember { mutableFloatStateOf(-1f) }
    var cachedScrimEndY by remember { mutableFloatStateOf(-1f) }
    val cellColPos = remember { FloatArray(14) }
    val cellRowPos = remember { FloatArray(14) }
    val cellLiftPx = remember { FloatArray(14) }
    val cellScale = remember { FloatArray(14) }
    val cellAlpha = remember { FloatArray(14) }
    val modelSignature = remember(activeModels, dark, timeFormat24h, fontScale) {
        buildString {
            append(dark); append('|'); append(timeFormat24h); append('|')
            append(fontScale.toBits()); append('|')
            activeModels.forEach { append(it.id); append(':'); append(it.shortCode); append(':'); append(it.startTime); append(':'); append(it.colorHex); append(';') }
        }
    }

    // Bounded 8-entry LRU bitmap tile cache (covers ALL Dark/Light x 24h/12h combinations with ZERO evictions!)
    val tileCacheMap = remember { LinkedHashMap<String, BakedShiftTileCache>(10, 0.75f, true) }
    var lastBakedChipW by remember { mutableIntStateOf(0) }
    var lastBakedChipH by remember { mutableIntStateOf(0) }
    // Pre-warm all 4 (Dark/Light x 24h/12h) bitmap sets ONCE during idle after first layout so
    // Dark <-> Light and 24h <-> 12h switches hit the tile cache in 0.0ms with ZERO mid-animation uploads!
    LaunchedEffect(lastBakedChipW, lastBakedChipH, activeModels, fontScale) {
        val wPx = lastBakedChipW
        val hPx = lastBakedChipH
        if (wPx < 8 || hPx < 8) return@LaunchedEffect
        delay(350L)
        val combos = listOf(false to true, true to true, false to false, true to false)
        for ((isDark, is24h) in combos) {
            val sig = buildString {
                append(isDark); append('|'); append(is24h); append('|')
                append(fontScale.toBits()); append('|')
                activeModels.forEach { append(it.id); append(':'); append(it.shortCode); append(':'); append(it.startTime); append(':'); append(it.colorHex); append(';') }
            }
            val k = "$sig|$wPx:$hPx"
            if (tileCacheMap.containsKey(k)) continue
            val p = turniPalette(isDark)
            val tones = activeModels.map { def -> shiftColorStyle(def.color, isDark, Color(p.surface), definitionId = def.id) }
            val times = activeModels.map { def -> if (def.isAllDay) "– –" else calendarStartLabel(def.startTime, is24h) }
            val prebaked = withContext(Dispatchers.Default) {
                bakeShiftTileBitmaps(
                    tones = tones,
                    codes = compactCodes,
                    times = times,
                    widthPx = wPx,
                    heightPx = hPx,
                    density = density,
                    fontScale = fontScale,
                    mediumTypeface = mediumTypeface,
                    key = k,
                )
            }
            if (!tileCacheMap.containsKey(k)) {
                tileCacheMap[k] = prebaked
                if (tileCacheMap.size > 8) {
                    val eldestKey = tileCacheMap.keys.firstOrNull { it != k }
                    if (eldestKey != null) tileCacheMap.remove(eldestKey)?.recycle()
                }
            } else {
                prebaked.recycle()
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            tileCacheMap.values.forEach { it.recycle() }
            tileCacheMap.clear()
        }
    }

    val textPrimary = TextPrimary
    val textSecondary = TextSecondary
    val borderCol = ObsidianBorder
    val brand = ObsidianPrimary
    val onBrand = OnBrand
    val brandInk = BrandInk
    val amber = ColorReperibilita
    val holidayInk = Color(holidayDayColor(dark))
    val secondaryInk = Color(palette.secondary)
    val overtimeBand = remember(palette, dark) {
        lerp(Color(palette.overtime.fill), Color(palette.overtime.ink), if (dark) .17f else .06f)
    }
    val overtimeText = remember(overtimeBand, palette) {
        readableInk(overtimeBand, Color(palette.overtime.ink))
    }
    val travelBand = remember(palette, dark) {
        lerp(Color(palette.calendar), Color(palette.travel.edge), if (dark) .27f else .17f)
    }
    val travelText = remember(travelBand, palette) {
        readableInk(travelBand, Color(palette.travel.edge))
    }

    AnimatedContent(
        targetState = imeCompact,
        transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
        modifier = modifier.fillMaxWidth(),
        label = "stageImeMode",
    ) { compact ->
        if (compact) {
            val compactBg = ObsidianBackground
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(compactBg),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(ObsidianSurface)
                        .border(1.dp, ObsidianPrimary.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SiteIconMotion(workIconKey, null, Modifier.size(16.dp), BrandInk, workChipMotion.progress)
                    Text(
                        text = workName.ifBlank { "Il mio lavoro" },
                        color = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        tileTones.take(5).forEach { tone ->
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(tone.codeFill),
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                        .background(Brush.verticalGradient(listOf(compactBg, Color.Transparent))),
                )
            }
        } else {
            val railHeight = (56f * fontScale.coerceIn(1f, 1.24f)).dp
            val bottomSkirtHeight = 26.dp

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val layers = evaluateCalendarStageLayers(progressProvider())
                        val rawAlpha = layers.pinnedStageAlpha
                        alpha = if (rawAlpha > 0.995f) 1f else if (rawAlpha < 0.005f) 0f else rawAlpha
                        scaleX = layers.pinnedStageScale
                        scaleY = layers.pinnedStageScale
                        translationY = layers.pinnedStageTranslationYFraction * size.height
                    },
            ) {
                // Lush tall multi-stop vertical gradient scrim rising softly up INTO TurniDock in Chapter 4!
                // Fades out smoothly while gliding into Chapter 3 so Chapter 3's title stays 100% clear!
                Canvas(modifier = Modifier.matchParentSize()) {
                    val layers = evaluateCalendarStageLayers(progressProvider())
                    val scrimA = layers.scrimAlpha
                    if (layers.pinnedStageAlpha <= 0.005f || scrimA <= 0.005f) return@Canvas
                    val animBg = animBgState.value
                    val bgArgb = animBg.toArgb()
                    val skirtPx = bottomSkirtHeight.toPx()
                    val railPx = railHeight.toPx()
                    val dockBoost = layers.dockReveal
                    val coreBottomY = (size.height - skirtPx).coerceAtLeast(0f)
                    // Solid backdrop behind header, calendar, and upper half of dock; taller lush fade in Ch4
                    val fadeStartY = (coreBottomY - railPx * (0.18f + 0.34f * dockBoost)).coerceAtLeast(0f)
                    val fadeEndY = (coreBottomY + skirtPx * (0.42f + 0.58f * dockBoost)).coerceAtMost(size.height)
                    if (fadeStartY > 0f) {
                        drawRect(color = animBg, topLeft = Offset.Zero, size = Size(size.width, fadeStartY), alpha = scrimA)
                    }
                    val brush = if (
                        cachedScrimBrush != null &&
                        cachedScrimBgArgb == bgArgb &&
                        abs(cachedScrimStartY - fadeStartY) < 0.5f &&
                        abs(cachedScrimEndY - fadeEndY) < 0.5f
                    ) {
                        cachedScrimBrush!!
                    } else {
                        Brush.verticalGradient(
                            0.00f to animBg.copy(alpha = 1.00f),
                            0.18f to animBg.copy(alpha = 0.98f),
                            0.36f to animBg.copy(alpha = 0.90f),
                            0.52f to animBg.copy(alpha = 0.74f),
                            0.68f to animBg.copy(alpha = 0.50f),
                            0.82f to animBg.copy(alpha = 0.26f),
                            0.93f to animBg.copy(alpha = 0.09f),
                            1.00f to Color.Transparent,
                            startY = fadeStartY,
                            endY = fadeEndY,
                        ).also {
                            cachedScrimBrush = it
                            cachedScrimBgArgb = bgArgb
                            cachedScrimStartY = fadeStartY
                            cachedScrimEndY = fadeEndY
                        }
                    }
                    drawRect(
                        brush = brush,
                        topLeft = Offset(0f, fadeStartY),
                        size = Size(size.width, (fadeEndY - fadeStartY).coerceAtLeast(1f)),
                        alpha = scrimA,
                    )
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    // Core measured stage area (measured without the translucent lower feather skirt)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onSizeChanged { s ->
                                if (s.height > 0) onCoreMeasuredHeightPx(s.height)
                            }
                            .padding(start = 16.dp, end = 16.dp, top = 7.dp, bottom = 3.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        // 1. Isolated REAL TurniSync Calendar Top Header (zero mid-scroll recompositions!)
                        StageCalendarHeader(
                            progressProvider = progressProvider,
                            interactive = interactive,
                            monthLabel = monthLabel,
                            yearLabel = yearLabel,
                            workName = workName,
                            workIconKey = workIconKey,
                            leftChevMotion = leftChevMotion,
                            rightChevMotion = rightChevMotion,
                            workChipMotion = workChipMotion,
                            gearMotion = gearMotion,
                            monthNudgeAnim = monthNudgeAnim,
                            onSettingsTapped = { onDockIconTapped("settings") },
                        )

                        // 2. SINGLE-CANVAS GPU-ACCELERATED AUTHENTIC TURNYSYNC 2-WEEK CALENDAR STAGE
                        // Matches GesturePractice's exact 180dp height 1:1 (22dp header + 158dp grid) across
                        // every fontScale and glides dynamically into Chapter 3's prestabilized slot!
                        val clampedStageScale = fontScale.coerceIn(1f, 1.20f)
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height((180f * clampedStageScale).dp)
                                .onPlaced { coords ->
                                    val topInStage = coords.positionInParent().y
                                    if (abs(stageCalendarTopPx - topInStage) > 0.5f) stageCalendarTopPx = topInStage
                                    val hPx = coords.size.height.toFloat()
                                    if (hPx > 0f && abs(stageCalendarHeightPx - hPx) > 0.5f) stageCalendarHeightPx = hPx
                                }
                                .onSizeChanged { sz ->
                                    if (sz.width > 0) {
                                        val cW = ((sz.width / 7f) - 8f * density).coerceAtLeast(20f * density).roundToInt().coerceAtLeast(8)
                                        val cH = (30f * clampedStageScale * density).roundToInt().coerceAtLeast(8)
                                        if (cW != lastBakedChipW) lastBakedChipW = cW
                                        if (cH != lastBakedChipH) lastBakedChipH = cH
                                    }
                                }
                                .graphicsLayer {
                                    val layers = evaluateCalendarStageLayers(progressProvider())
                                    val dockP = layers.practiceDockProgress
                                    val tb = themeBreathAnim.value
                                    val breath = 0.985f + 0.015f * tb
                                    transformOrigin = TransformOrigin(0.5f, 0f)
                                    scaleX = breath
                                    scaleY = breath
                                    translationY = if (dockP > 0.001f && practiceCalendarTargetTopPx > 0f && stageCalendarTopPx > 0f) {
                                        dockP * (practiceCalendarTargetTopPx - stageCalendarTopPx)
                                    } else 0f
                                },
                        ) {
                            val progress = progressProvider()
                            val layers = evaluateCalendarStageLayers(progress)
                            if (layers.pinnedStageAlpha <= 0.005f) return@Canvas

                            val px = this.density
                            fun dpPx(v: Float) = v * px

                            val cardRadius = dpPx(18f)
                            val w = size.width
                            val h = size.height
                            val cellW = w / 7f
                            val headerH = dpPx(22f * clampedStageScale)
                            val gridTop = headerH
                            val cellH = (h - gridTop) / 2f

                            if (abs(cachedClipW - w) > 0.5f || abs(cachedClipH - h) > 0.5f) {
                                cachedClipW = w
                                cachedClipH = h
                                cardClipPath.reset()
                                cardClipPath.addRoundRect(RoundRect(Rect(0f, 0f, w, h), CornerRadius(cardRadius)))
                            }

                            val animSurface = animSurfaceState.value
                            val animWeekend = animWeekendState.value
                            val animTodayFill = animTodayFillState.value

                            val wt = if (animSyncedMonday != weekStartMonday) 0f else weekReorderAnim.value
                            val weekReordering = wt < 0.999f
                            val timeRipple = timeRippleAnim.value
                            val spotlightAmt = featureSpotlightAnim.value

                            // Ensure pre-rendered shift tile bitmaps match current size, theme, models & 12h/24h
                            val chipH = dpPx(30f * clampedStageScale)
                            val chipW = (cellW - dpPx(8f)).coerceAtLeast(dpPx(20f))
                            val chipWPx = chipW.roundToInt().coerceAtLeast(8)
                            val chipHPx = chipH.roundToInt().coerceAtLeast(8)
                            val cacheKey = "$modelSignature|$chipWPx:$chipHPx"
                            val baked = tileCacheMap[cacheKey] ?: bakeShiftTileBitmaps(
                                tones = tileTones,
                                codes = compactCodes,
                                times = startLabels,
                                widthPx = chipWPx,
                                heightPx = chipHPx,
                                density = px,
                                fontScale = fontScale,
                                mediumTypeface = mediumTypeface,
                                key = cacheKey,
                            ).also { created ->
                                tileCacheMap[cacheKey] = created
                                if (tileCacheMap.size > 8) {
                                    val eldestKey = tileCacheMap.keys.firstOrNull()
                                    if (eldestKey != null && eldestKey != cacheKey) {
                                        tileCacheMap.remove(eldestKey)?.recycle()
                                    }
                                }
                            }

                            fun drawCenteredText(
                                text: String,
                                cx: Float,
                                cy: Float,
                                fontSp: Float,
                                color: Color,
                                bold: Boolean = false,
                                alpha: Float = 1f,
                                maxWidthDp: Float = Float.MAX_VALUE,
                                optical: Boolean = false,
                            ) {
                                if (alpha <= 0.005f) return
                                paint.color = color.copy(alpha = color.alpha * alpha).toArgb()
                                paint.textSize = dpPx(fontSp) * fontScale
                                paint.typeface = if (bold) Typeface.DEFAULT_BOLD else mediumTypeface
                                val measured = paint.measureText(text).coerceAtLeast(1f)
                                val maxW = if (maxWidthDp == Float.MAX_VALUE) Float.MAX_VALUE else dpPx(maxWidthDp)
                                val fit = minOf(1f, maxW / measured)
                                paint.textSize *= fit
                                if (optical) {
                                    paint.textAlign = Paint.Align.LEFT
                                    val bounds = digitBounds.getOrPut("$text:${paint.textSize.toBits()}:$bold") {
                                        digitPath.rewind()
                                        paint.getTextPath(text, 0, text.length, 0f, 0f, digitPath)
                                        RectF().also { digitPath.computeBounds(it, true) }
                                    }
                                    drawContext.canvas.nativeCanvas.drawText(
                                        text,
                                        cx - bounds.centerX(),
                                        cy - bounds.centerY(),
                                        paint,
                                    )
                                    paint.textAlign = Paint.Align.CENTER
                                } else {
                                    drawContext.canvas.nativeCanvas.drawText(
                                        text,
                                        cx,
                                        cy - (paint.ascent() + paint.descent()) / 2f,
                                        paint,
                                    )
                                }
                            }

                            // A. Calendar Card Background + Fast-Path Geometry Weekend Columns (zero Skia stencil clip during scroll!)
                            drawRoundRect(
                                color = animSurface,
                                topLeft = Offset.Zero,
                                size = Size(w, h),
                                cornerRadius = CornerRadius(cardRadius),
                            )

                            val useStencilClip = weekReordering || layers.weekendTintReveal < 0.999f
                            if (useStencilClip) {
                                drawContext.canvas.save()
                                drawContext.canvas.clipPath(cardClipPath)
                            }

                            if (layers.weekendTintReveal > 0.005f) {
                                val sweepH = if (layers.weekendTintReveal >= 0.999f) h else h * (0.25f + 0.75f * layers.weekendTintReveal)
                                val baseColColor = animWeekend.copy(alpha = animWeekend.alpha * layers.weekendTintReveal)
                                if (!useStencilClip) {
                                    if (abs(cachedWeekendW - w) > 0.5f ||
                                        abs(cachedWeekendH - h) > 0.5f ||
                                        cachedWeekendMonday != weekStartMonday
                                    ) {
                                        cachedWeekendW = w
                                        cachedWeekendH = h
                                        cachedWeekendMonday = weekStartMonday
                                        val cr = CornerRadius(cardRadius)
                                        weekendPath.reset()
                                        if (weekStartMonday) {
                                            weekendPath.addRoundRect(
                                                RoundRect(
                                                    left = 5f * cellW,
                                                    top = 0f,
                                                    right = w,
                                                    bottom = h,
                                                    topRightCornerRadius = cr,
                                                    bottomRightCornerRadius = cr,
                                                ),
                                            )
                                        } else {
                                            weekendPath.addRoundRect(
                                                RoundRect(
                                                    left = 0f,
                                                    top = 0f,
                                                    right = cellW,
                                                    bottom = h,
                                                    topLeftCornerRadius = cr,
                                                    bottomLeftCornerRadius = cr,
                                                ),
                                            )
                                            weekendPath.addRoundRect(
                                                RoundRect(
                                                    left = 6f * cellW,
                                                    top = 0f,
                                                    right = w,
                                                    bottom = h,
                                                    topRightCornerRadius = cr,
                                                    bottomRightCornerRadius = cr,
                                                ),
                                            )
                                        }
                                    }
                                    drawPath(weekendPath, baseColColor)
                                } else if (!weekReordering) {
                                    if (weekStartMonday) {
                                        drawRect(baseColColor, Offset(5f * cellW, 0f), Size(2f * cellW, sweepH))
                                    } else {
                                        drawRect(baseColColor, Offset(0f, 0f), Size(cellW, sweepH))
                                        drawRect(baseColColor, Offset(6f * cellW, 0f), Size(cellW, sweepH))
                                    }
                                } else {
                                    // Saturday (S) glides smoothly col 5 <-> col 6; Sunday (D) peels off its old
                                    // outer edge WITHOUT overlapping Saturday and rolls cleanly in on the opposite edge!
                                    val satT = smoothRange(wt, 0.04f, 0.76f)
                                    val satCol = if (weekStartMonday) (6f - satT) else (5f + satT)
                                    val satLeft = satCol * cellW
                                    val satRight = satLeft + cellW
                                    drawRect(baseColColor, Offset(satLeft, 0f), Size(cellW, sweepH))

                                    val sunOut = 1f - smoothRange(wt, 0.00f, 0.42f)
                                    val sunIn = smoothRange(wt, 0.36f, 0.94f)
                                    val edgeShimmer = sin(sunIn * PI.toFloat())
                                    if (weekStartMonday) {
                                        // Dom -> Lun: old D peels out to the left edge (col 0), new D rolls in from right edge (col 6)
                                        if (sunOut > 0.01f) {
                                            val outW = cellW * sunOut
                                            drawRect(baseColColor.copy(alpha = baseColColor.alpha * sunOut), Offset(0f, 0f), Size(outW, sweepH))
                                        }
                                        if (sunIn > 0.01f) {
                                            val inLeft = maxOf(satRight, w - cellW * sunIn)
                                            val inW = (w - inLeft).coerceAtLeast(0f)
                                            if (inW > 0.5f) {
                                                drawRect(baseColColor.copy(alpha = baseColColor.alpha * sunIn), Offset(inLeft, 0f), Size(inW, sweepH))
                                                if (edgeShimmer > 0.02f) {
                                                    drawLine(
                                                        color = brand.copy(alpha = 0.42f * edgeShimmer),
                                                        start = Offset(inLeft, 0f),
                                                        end = Offset(inLeft, sweepH),
                                                        strokeWidth = dpPx(1.5f),
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        // Lun -> Dom: old D peels out to the right edge (never overlapping gliding S), new D rolls in from left edge (col 0)
                                        if (sunOut > 0.01f) {
                                            val outLeft = maxOf(satRight, 6f * cellW + cellW * (1f - sunOut))
                                            val outW = (w - outLeft).coerceAtLeast(0f)
                                            if (outW > 0.5f) {
                                                drawRect(baseColColor.copy(alpha = baseColColor.alpha * sunOut), Offset(outLeft, 0f), Size(outW, sweepH))
                                            }
                                        }
                                        if (sunIn > 0.01f) {
                                            val inW = cellW * sunIn
                                            drawRect(baseColColor.copy(alpha = baseColColor.alpha * sunIn), Offset(0f, 0f), Size(inW, sweepH))
                                            if (edgeShimmer > 0.02f) {
                                                drawLine(
                                                    color = brand.copy(alpha = 0.42f * edgeShimmer),
                                                    start = Offset(inW, 0f),
                                                    end = Offset(inW, sweepH),
                                                    strokeWidth = dpPx(1.5f),
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Precompute per-cell animated placements into reused FloatArrays (zero per-frame allocs!)
                            for (idx in 0 until 14) {
                                if (!weekReordering) {
                                    cellColPos[idx] = (idx % 7).toFloat()
                                    cellRowPos[idx] = (idx / 7).toFloat()
                                    cellLiftPx[idx] = 0f
                                    cellScale[idx] = 1f
                                    cellAlpha[idx] = 1f
                                } else {
                                    val oldIdx = prevDates.indexOf(dates[idx])
                                    val cm = evaluateWeekCellMotion(oldIdx, idx, weekStartMonday, wt)
                                    cellColPos[idx] = cm.colPosition
                                    cellRowPos[idx] = cm.rowPosition
                                    cellLiftPx[idx] = cm.liftFraction * dpPx(3.5f)
                                    cellScale[idx] = cm.scale
                                    cellAlpha[idx] = cm.alpha
                                }
                            }

                            // Real Today Cell Background Highlight (tracks Today's physical date cell!)
                            val todayIdx = cellIndices.todayIndex
                            val todayCellLeft = (cellColPos[todayIdx] * cellW + dpPx(1f)).coerceIn(dpPx(1f), w - cellW + dpPx(1f))
                            val todayCellTop = gridTop + cellRowPos[todayIdx] * cellH + dpPx(1f)
                            val todayColor = animTodayFill.copy(alpha = animTodayFill.alpha * cellAlpha[todayIdx])
                            if (!useStencilClip && todayIdx == 7) {
                                bandClipPath.reset()
                                bandClipPath.addRoundRect(
                                    RoundRect(
                                        left = todayCellLeft,
                                        top = todayCellTop,
                                        right = todayCellLeft + cellW - dpPx(2f),
                                        bottom = todayCellTop + cellH - dpPx(2f),
                                        topLeftCornerRadius = CornerRadius(dpPx(10f)),
                                        topRightCornerRadius = CornerRadius(dpPx(10f)),
                                        bottomRightCornerRadius = CornerRadius(dpPx(10f)),
                                        bottomLeftCornerRadius = CornerRadius((cardRadius - dpPx(1f)).coerceAtLeast(dpPx(10f))),
                                    ),
                                )
                                drawPath(bandClipPath, todayColor)
                            } else if (!useStencilClip && todayIdx == 13) {
                                bandClipPath.reset()
                                bandClipPath.addRoundRect(
                                    RoundRect(
                                        left = todayCellLeft,
                                        top = todayCellTop,
                                        right = todayCellLeft + cellW - dpPx(2f),
                                        bottom = todayCellTop + cellH - dpPx(2f),
                                        topLeftCornerRadius = CornerRadius(dpPx(10f)),
                                        topRightCornerRadius = CornerRadius(dpPx(10f)),
                                        bottomRightCornerRadius = CornerRadius((cardRadius - dpPx(1f)).coerceAtLeast(dpPx(10f))),
                                        bottomLeftCornerRadius = CornerRadius(dpPx(10f)),
                                    ),
                                )
                                drawPath(bandClipPath, todayColor)
                            } else {
                                drawRoundRect(
                                    color = todayColor,
                                    topLeft = Offset(todayCellLeft, todayCellTop),
                                    size = Size(cellW - dpPx(2f), cellH - dpPx(2f)),
                                    cornerRadius = CornerRadius(dpPx(10f)),
                                )
                            }

                            // Directional cobalt header sweep track while toggling Lunedì <-> Domenica
                            if (weekReordering) {
                                val sweepPeak = sin(wt * PI.toFloat())
                                val trackSpan = w * 0.34f
                                val trackLeft = if (weekStartMonday) (w - trackSpan) * (1f - wt) else (w - trackSpan) * wt
                                drawRoundRect(
                                    color = brand.copy(alpha = 0.55f * sweepPeak),
                                    topLeft = Offset(trackLeft, headerH - dpPx(1.8f)),
                                    size = Size(trackSpan, dpPx(1.8f)),
                                    cornerRadius = CornerRadius(dpPx(1f)),
                                )
                            }

                            // Weekday Header Row: zero-allocation fast path during steady scroll!
                            val headerCenterY = headerH * 0.54f
                            if (!weekReordering) {
                                paint.textSize = dpPx(10.5f) * fontScale
                                paint.typeface = Typeface.DEFAULT_BOLD
                                paint.textAlign = Paint.Align.CENTER
                                val brandInkArgb = brandInk.toArgb()
                                val secInkArgb = textSecondary.toArgb()
                                val headerBaseY = headerCenterY - prebakedHeaderBaselineDelta
                                for (weekdayMon0 in 0 until 7) {
                                    val c = if (weekStartMonday) weekdayMon0 else (weekdayMon0 + 1) % 7
                                    paint.color = if (weekdayMon0 >= 5) brandInkArgb else secInkArgb
                                    drawContext.canvas.nativeCanvas.drawText(
                                        italianWeekLetters[weekdayMon0],
                                        c * cellW + cellW * 0.5f,
                                        headerBaseY,
                                        paint,
                                    )
                                }
                            } else {
                                for (weekdayMon0 in 0 until 7) {
                                    val letter = italianWeekLetters[weekdayMon0]
                                    val isWeekend = weekdayMon0 >= 5
                                    val hm = evaluateWeekHeaderMotion(weekdayMon0, weekStartMonday, wt)
                                    if (hm.alpha <= 0.008f) continue
                                    val hcx = hm.columnPosition * cellW + cellW * 0.5f
                                    val hcy = headerCenterY - hm.liftFraction * dpPx(4.5f)
                                    if (hm.highlightHalo > 0.01f) {
                                        val pillW = dpPx(20f) * (0.85f + 0.15f * hm.highlightHalo)
                                        val pillH = dpPx(15.5f) * (0.85f + 0.15f * hm.highlightHalo)
                                        drawRoundRect(
                                            color = brand.copy(alpha = 0.28f * hm.highlightHalo),
                                            topLeft = Offset(hcx - pillW * 0.5f, hcy - pillH * 0.5f),
                                            size = Size(pillW, pillH),
                                            cornerRadius = CornerRadius(pillH * 0.5f),
                                        )
                                    }
                                    drawCenteredText(
                                        text = letter,
                                        cx = hcx,
                                        cy = hcy,
                                        fontSp = 10.5f * hm.scale,
                                        color = if (isWeekend) brandInk else textSecondary,
                                        bold = true,
                                        alpha = hm.alpha,
                                    )
                                }
                            }

                            // Ghost fade-out for exiting/wrapping edge dates (keeping their OWN real date shift!)
                            if (weekReordering && wt < 0.44f) {
                                val exitAlpha = 1f - smoothRange(wt, 0.0f, 0.42f)
                                val exitScale = 1f - 0.16f * (1f - exitAlpha)
                                for (oldIdx in prevDates.indices) {
                                    val oldDate = prevDates[oldIdx]
                                    val newIdx = dates.indexOf(oldDate)
                                    val sameRowStay = newIdx >= 0 && (newIdx / 7) == (oldIdx / 7)
                                    if (!sameRowStay && exitAlpha > 0.01f) {
                                        val oc = oldIdx % 7
                                        val orow = oldIdx / 7
                                        val nudge = (if (oc == 0) -0.30f else if (oc == 6) 0.30f else 0f) * (1f - exitAlpha) * cellW
                                        val ox = oc * cellW + nudge
                                        val oy = gridTop + orow * cellH
                                        val ocx = ox + cellW * 0.5f
                                        drawCenteredText(
                                            text = prevDayNumbers.getOrElse(oldIdx) { oldDate.dayOfMonth.toString() },
                                            cx = ocx,
                                            cy = oy + dpPx(13f),
                                            fontSp = 12.5f * exitScale,
                                            color = textPrimary,
                                            bold = true,
                                            alpha = exitAlpha * 0.78f,
                                            optical = true,
                                        )
                                        val oldDefIdx = prevDatePatternIndices[oldIdx] % baked.roundedTiles.size
                                        val oldBmp = baked.roundedTiles[oldDefIdx]
                                        bitmapPaint.alpha = (exitAlpha * 0.72f * 255f).roundToInt().coerceIn(0, 255)
                                        val tileLeft = ox + dpPx(4f)
                                        val tileTop = oy + dpPx(27f)
                                        val pxC = tileLeft + chipW * 0.5f
                                        val pyC = tileTop + chipH * 0.5f
                                        drawContext.canvas.save()
                                        drawContext.canvas.translate(pxC, pyC)
                                        drawContext.canvas.scale(exitScale, exitScale)
                                        drawContext.canvas.translate(-pxC, -pyC)
                                        drawContext.canvas.nativeCanvas.drawBitmap(oldBmp, tileLeft, tileTop, bitmapPaint)
                                        drawContext.canvas.restore()
                                    }
                                }
                            }

                            // Subtle week row divider matching NativeMonthGrid 1:1
                            if (layers.weekendTintReveal > 0.01f) {
                                drawLine(
                                    color = borderCol.copy(alpha = 0.45f * layers.weekendTintReveal),
                                    start = Offset(0f, gridTop + cellH),
                                    end = Offset(w, gridTop + cellH),
                                    strokeWidth = dpPx(0.5f),
                                )
                            }

                            // Short-circuit detail evaluation when p <= 1.30f (saves 8 transform calls per frame in Ch0..Ch1!)
                            val showDetails = progress > 1.30f
                            val overtimeTf = if (showDetails) evaluateStageDetailFlyIn(StageDetailKind.OVERTIME, progress, cellIndices.overtimeIndex % 7) else null
                            val travelTf = if (showDetails) evaluateStageDetailFlyIn(StageDetailKind.TRAVEL, progress, cellIndices.travelIndex % 7) else null
                            val overtimeTravelTf = if (showDetails) evaluateStageDetailFlyIn(StageDetailKind.OVERTIME_TRAVEL, progress, cellIndices.overtimeTravelIndex % 7) else null
                            val bellTf = if (showDetails) evaluateStageDetailFlyIn(StageDetailKind.BELL, progress, cellIndices.bellIndex % 7) else null
                            val noteTf = if (showDetails) evaluateStageDetailFlyIn(StageDetailKind.NOTE, progress, cellIndices.noteIndex % 7) else null
                            val tagTf = if (showDetails) evaluateStageDetailFlyIn(StageDetailKind.TAG, progress, cellIndices.tagIndex % 7) else null
                            val holidayTf = if (showDetails) evaluateStageDetailFlyIn(StageDetailKind.HOLIDAY, progress, cellIndices.holidayIndex % 7) else null
                            val extraDotsTf = if (showDetails) evaluateStageDetailFlyIn(StageDetailKind.EXTRA_DOTS, progress, cellIndices.extraDotsIndex % 7) else null

                            // Day Numbers + Today Pill + Interactive Feature Spotlight Rings (zero-allocation fast path!)
                            val fastDayText = !weekReordering && spotlightAmt <= 0.01f
                            if (fastDayText) {
                                paint.textSize = dpPx(12.5f) * fontScale
                                paint.typeface = Typeface.DEFAULT_BOLD
                                paint.textAlign = Paint.Align.LEFT
                            }
                            val onBrandArgb = onBrand.toArgb()
                            val textPrimaryArgb = textPrimary.toArgb()
                            for (idx in 0 until 14) {
                                val cAlpha = cellAlpha[idx]
                                if (cAlpha <= 0.008f) continue
                                val x = cellColPos[idx] * cellW
                                val y = gridTop + cellRowPos[idx] * cellH - cellLiftPx[idx]
                                val cx = x + cellW * 0.5f
                                val numY = y + dpPx(13f)
                                val isToday = idx == cellIndices.todayIndex
                                val isHoliday = idx == cellIndices.holidayIndex
                                val isBell = idx == cellIndices.bellIndex
                                val isNote = idx == cellIndices.noteIndex
                                val isTag = idx == cellIndices.tagIndex
                                val isOvertimeCell = idx == cellIndices.overtimeIndex
                                val isTravelCell = idx == cellIndices.travelIndex
                                val isOvertimeTravelCell = idx == cellIndices.overtimeTravelIndex
                                val isDotsCell = idx == cellIndices.extraDotsIndex

                                if (spotlightAmt > 0.01f) {
                                    val isSpotlit = (spotlightFeature == "overtime" && (isOvertimeCell || isOvertimeTravelCell)) ||
                                        (spotlightFeature == "travel" && (isTravelCell || isOvertimeTravelCell)) ||
                                        (spotlightFeature == "bell" && isBell) ||
                                        (spotlightFeature == "dots" && isDotsCell) ||
                                        (spotlightFeature == "note" && isNote) ||
                                        (spotlightFeature == "tag" && isTag) ||
                                        (spotlightFeature == "holiday" && isHoliday)
                                    if (isSpotlit) {
                                        val spotFill = if (spotlightFeature == "holiday") holidayInk else brand
                                        val spotStroke = if (spotlightFeature == "holiday") holidayInk else brandInk
                                        val spotA = spotlightAmt * cAlpha
                                        drawRoundRect(
                                            color = spotFill.copy(alpha = 0.18f * spotA),
                                            topLeft = Offset(x + dpPx(1.5f), y + dpPx(1.5f)),
                                            size = Size(cellW - dpPx(3f), cellH - dpPx(3f)),
                                            cornerRadius = CornerRadius(dpPx(10f)),
                                        )
                                        drawRoundRect(
                                            color = spotStroke.copy(alpha = 0.88f * spotA),
                                            topLeft = Offset(x + dpPx(1.5f), y + dpPx(1.5f)),
                                            size = Size(cellW - dpPx(3f), cellH - dpPx(3f)),
                                            cornerRadius = CornerRadius(dpPx(10f)),
                                            style = Stroke(dpPx(1.6f)),
                                        )
                                    }
                                }

                                if (isToday) {
                                    drawRoundRect(
                                        color = brand.copy(alpha = cAlpha),
                                        topLeft = Offset(cx - dpPx(10f), y + dpPx(3f)),
                                        size = Size(dpPx(20f), dpPx(20f)),
                                        cornerRadius = CornerRadius(dpPx(5f)),
                                    )
                                }

                                val bellWeld = bellTf?.attachWeld ?: 0f
                                if (!weekReordering && cellScale[idx] == 1f) {
                                    val inkArgb = when {
                                        isToday -> onBrandArgb
                                        isBell && bellWeld > 0.01f -> lerp(textPrimary, amber, bellWeld).toArgb()
                                        else -> textPrimaryArgb
                                    }
                                    if (!fastDayText) {
                                        paint.textSize = dpPx(12.5f) * fontScale
                                        paint.typeface = Typeface.DEFAULT_BOLD
                                        paint.textAlign = Paint.Align.LEFT
                                    }
                                    paint.color = inkArgb
                                    drawContext.canvas.nativeCanvas.drawText(
                                        dayNumbers[idx],
                                        cx - prebakedDayOffsetX[idx],
                                        numY - prebakedDayOffsetY[idx],
                                        paint,
                                    )
                                } else {
                                    val dayInk = when {
                                        isToday -> onBrand
                                        isBell && bellWeld > 0.01f -> lerp(textPrimary, amber, bellWeld)
                                        else -> textPrimary
                                    }
                                    drawCenteredText(
                                        text = dayNumbers[idx],
                                        cx = cx,
                                        cy = numY,
                                        fontSp = 12.5f * cellScale[idx],
                                        color = dayInk,
                                        bold = true,
                                        alpha = cAlpha,
                                        optical = true,
                                    )
                                }
                            }
                            paint.textAlign = Paint.Align.CENTER

                            // Restore stencil clip before airborne Ch0->Ch1 tiles / Ch1->Ch2 flying details (settled p >= 1.78f).
                            // When !useStencilClip we never called clipPath at all -> draw border cleanly right here!
                            val clipOverlayElements = useStencilClip && progress >= 1.78f
                            if (useStencilClip && !clipOverlayElements) {
                                drawContext.canvas.restore()
                            }
                            if (!clipOverlayElements) {
                                drawRoundRect(
                                    color = borderCol.copy(alpha = 0.50f),
                                    topLeft = Offset.Zero,
                                    size = Size(w, h),
                                    cornerRadius = CornerRadius(cardRadius),
                                    style = Stroke(dpPx(1f)),
                                )
                            }

                            // B. 14 HARDWARE-BLITTED AUTHENTIC SHIFT TILES (DATE-ANCHORED + DYNAMIC CORNER WELDING!)
                            val chipAlphaMod = if (hasUserModels) 1f else 0.94f
                            val tileCornerR = dpPx(5f)
                            val tilesSettled = progress >= 0.68f

                            for (idx in 0 until 14) {
                                val tfX: Float
                                val tfY: Float
                                val tfRot: Float
                                val tfScale: Float
                                val tfAlpha: Float
                                if (tilesSettled) {
                                    tfX = 0f; tfY = 0f; tfRot = 0f; tfScale = 1f; tfAlpha = 1f
                                } else {
                                    val tf = evaluateTileFlyIn(idx, progress)
                                    tfX = tf.offsetXFraction
                                    tfY = tf.offsetYFraction
                                    tfRot = tf.rotationZ
                                    tfScale = tf.scale
                                    tfAlpha = tf.alpha
                                }
                                val cAlpha = cellAlpha[idx]
                                if (tfAlpha <= 0.008f || cAlpha <= 0.008f) continue

                                val col = idx % 7
                                val row = idx / 7
                                val x = cellColPos[idx] * cellW
                                val y = gridTop + cellRowPos[idx] * cellH - cellLiftPx[idx]
                                val tileLeft = x + dpPx(4f)
                                val tileTop = y + dpPx(27f)

                                val defIdx = datePatternIndices[idx] % baked.roundedTiles.size
                                val footerDetailTf = if (showDetails) {
                                    when (idx) {
                                        cellIndices.overtimeIndex -> overtimeTf
                                        cellIndices.travelIndex -> travelTf
                                        cellIndices.overtimeTravelIndex -> overtimeTravelTf
                                        else -> null
                                    }
                                } else null
                                val weld = footerDetailTf?.attachWeld ?: 0f
                                val impact = footerDetailTf?.impactPulse ?: 0f

                                // Crisp flip ripple on 24h/12h toggle!
                                val localTimeT = if (timeRipple < 0.999f) {
                                    val delayFrac = (col * 0.055f + row * 0.08f)
                                    ((timeRipple - delayFrac) / (1f - delayFrac).coerceAtLeast(0.2f)).coerceIn(0f, 1f)
                                } else 1f
                                val timeScaleY = 0.80f + 0.20f * localTimeT
                                val timeScaleX = 1.05f - 0.05f * localTimeT
                                val timeLiftY = -dpPx(3f) * sin(localTimeT * PI.toFloat())
                                val dockScale = 1f + 0.024f * impact
                                val dockNudgeY = dpPx(1.1f) * impact

                                val tx = tfX * chipW * 1.18f
                                val flyYUnit = if (row == 0) dpPx(30f) else chipH
                                val ty = tfY * flyYUnit * 1.38f + timeLiftY + dockNudgeY
                                val sx = tfScale * cellScale[idx] * timeScaleX * dockScale
                                val sy = tfScale * cellScale[idx] * timeScaleY * dockScale
                                val tileAlpha = tfAlpha * cAlpha * chipAlphaMod

                                bitmapPaint.alpha = (tileAlpha * 255f).roundToInt().coerceIn(0, 255)

                                val needsMatrix = tx != 0f || ty != 0f || tfRot != 0f || sx != 1f || sy != 1f
                                if (needsMatrix) {
                                    val pivotX = tileLeft + chipW * 0.5f
                                    val pivotY = tileTop + chipH * 0.5f
                                    drawContext.canvas.save()
                                    drawContext.canvas.translate(pivotX + tx, pivotY + ty)
                                    if (tfRot != 0f) drawContext.canvas.rotate(tfRot)
                                    if (sx != 1f || sy != 1f) drawContext.canvas.scale(sx, sy)
                                    drawContext.canvas.translate(-pivotX, -pivotY)
                                }

                                // Dynamic bottom-corner morph: stays 100% rounded while band is airborne,
                                // smoothly flattens 5dp -> 0dp right as +1h / TR / +1h|TR docks & welds!
                                when {
                                    weld <= 0.001f -> {
                                        drawContext.canvas.nativeCanvas.drawBitmap(
                                            baked.roundedTiles[defIdx],
                                            tileLeft,
                                            tileTop,
                                            bitmapPaint,
                                        )
                                    }
                                    weld >= 0.999f -> {
                                        drawContext.canvas.nativeCanvas.drawBitmap(
                                            baked.flatBottomTiles[defIdx],
                                            tileLeft,
                                            tileTop,
                                            bitmapPaint,
                                        )
                                    }
                                    else -> {
                                        val topR = CornerRadius(tileCornerR)
                                        val botR = CornerRadius(tileCornerR * (1f - weld))
                                        tileWeldClipPath.reset()
                                        tileWeldClipPath.addRoundRect(
                                            RoundRect(
                                                left = tileLeft,
                                                top = tileTop,
                                                right = tileLeft + chipW,
                                                bottom = tileTop + chipH,
                                                topLeftCornerRadius = topR,
                                                topRightCornerRadius = topR,
                                                bottomRightCornerRadius = botR,
                                                bottomLeftCornerRadius = botR,
                                            ),
                                        )
                                        drawContext.canvas.save()
                                        drawContext.canvas.clipPath(tileWeldClipPath)
                                        drawContext.canvas.nativeCanvas.drawBitmap(
                                            baked.flatBottomTiles[defIdx],
                                            tileLeft,
                                            tileTop,
                                            bitmapPaint,
                                        )
                                        drawContext.canvas.restore()
                                    }
                                }

                                if (needsMatrix) {
                                    drawContext.canvas.restore()
                                }
                            }

                            // C. ALL 8 MULTI-DIRECTIONAL FLY-IN CALENDAR DETAILS (DYNAMIC DOCK & WELD!)
                            val bandFullH = dpPx(12f * clampedStageScale)
                            val bandMaxR = minOf(dpPx(5f), bandFullH * 0.5f)

                            // Helper to draw a single full-width dynamically welding footer band (+1h or TR)
                            fun drawFlyingFooterBand(
                                cellIdx: Int,
                                detailTf: StageDetailFlyInTransform,
                                fill: Color,
                                ink: Color,
                                caption: String,
                            ) {
                                val cAlpha = cellAlpha[cellIdx]
                                val a = detailTf.alpha * cAlpha * chipAlphaMod
                                if (a <= 0.008f) return
                                val x = cellColPos[cellIdx] * cellW
                                val y = gridTop + cellRowPos[cellIdx] * cellH - cellLiftPx[cellIdx]
                                val tileLeft = x + dpPx(4f)
                                val bandTop = y + dpPx(27f) + chipH + dpPx(1.1f) * detailTf.impactPulse
                                val pivotX = tileLeft + chipW * 0.5f
                                val pivotY = bandTop + bandFullH * 0.5f
                                val tx = detailTf.offsetXFraction * cellW
                                val ty = detailTf.offsetYFraction * cellH
                                val weld = detailTf.attachWeld
                                val airborne = (1f - weld).coerceIn(0f, 1f)
                                val topR = CornerRadius(bandMaxR * airborne)
                                val botR = CornerRadius(bandMaxR)

                                drawContext.canvas.save()
                                drawContext.canvas.translate(pivotX + tx, pivotY + ty)
                                if (detailTf.rotationZ != 0f) drawContext.canvas.rotate(detailTf.rotationZ)
                                val s = detailTf.scale * cellScale[cellIdx]
                                if (s != 1f) drawContext.canvas.scale(s, s)
                                drawContext.canvas.translate(-pivotX, -pivotY)

                                // Soft airborne depth shadow while floating outside/over the calendar
                                if (airborne > 0.04f) {
                                    drawRoundRect(
                                        color = Color.Black.copy(alpha = (if (dark) 0.30f else 0.14f) * airborne * a),
                                        topLeft = Offset(tileLeft, bandTop + dpPx(2f) * airborne),
                                        size = Size(chipW, bandFullH),
                                        cornerRadius = botR,
                                    )
                                }

                                bandClipPath.reset()
                                bandClipPath.addRoundRect(
                                    RoundRect(
                                        left = tileLeft,
                                        top = bandTop,
                                        right = tileLeft + chipW,
                                        bottom = bandTop + bandFullH,
                                        topLeftCornerRadius = topR,
                                        topRightCornerRadius = topR,
                                        bottomRightCornerRadius = botR,
                                        bottomLeftCornerRadius = botR,
                                    ),
                                )
                                drawPath(bandClipPath, fill.copy(alpha = a))

                                // Subtle luminous weld sheen right as top edge fuses to shift tile
                                if (detailTf.impactPulse > 0.02f) {
                                    drawLine(
                                        color = Color.White.copy(alpha = 0.34f * detailTf.impactPulse * a),
                                        start = Offset(tileLeft + dpPx(2f), bandTop + dpPx(0.5f)),
                                        end = Offset(tileLeft + chipW - dpPx(2f), bandTop + dpPx(0.5f)),
                                        strokeWidth = dpPx(1f),
                                    )
                                }

                                drawCenteredText(
                                    text = caption,
                                    cx = pivotX,
                                    cy = bandTop + bandFullH * 0.5f,
                                    fontSp = 8.5f,
                                    color = ink,
                                    bold = true,
                                    alpha = a,
                                    maxWidthDp = (chipW / px - 2.5f).coerceAtLeast(8f),
                                )
                                drawContext.canvas.restore()
                            }

                            // 1. Overtime (+1h) flying in from far-left / lower-left
                            if (overtimeTf != null) drawFlyingFooterBand(
                                cellIdx = cellIndices.overtimeIndex,
                                detailTf = overtimeTf,
                                fill = overtimeBand,
                                ink = overtimeText,
                                caption = "+1h",
                            )

                            // 2. Pure Travel (TR) flying in from bottom-left
                            if (travelTf != null) drawFlyingFooterBand(
                                cellIdx = cellIndices.travelIndex,
                                detailTf = travelTf,
                                fill = travelBand,
                                ink = travelText,
                                caption = "TR",
                            )

                            // 3. Split Overtime + Travel (+1h | TR, exact NativeMonthCanvas 1.0 : 0.59 share!)
                            if (overtimeTravelTf != null) run {
                                val cellIdx = cellIndices.overtimeTravelIndex
                                val cAlpha = cellAlpha[cellIdx]
                                val a = overtimeTravelTf.alpha * cAlpha * chipAlphaMod
                                if (a > 0.008f) {
                                    val x = cellColPos[cellIdx] * cellW
                                    val y = gridTop + cellRowPos[cellIdx] * cellH - cellLiftPx[cellIdx]
                                    val tileLeft = x + dpPx(4f)
                                    val bandTop = y + dpPx(27f) + chipH + dpPx(1.1f) * overtimeTravelTf.impactPulse
                                    val weld = overtimeTravelTf.attachWeld
                                    val airborne = (1f - weld).coerceIn(0f, 1f)
                                    val gap = dpPx(1f)
                                    val usableW = (chipW - gap).coerceAtLeast(2f)
                                    val ovW = usableW * (1f / 1.59f)
                                    val trLeftBase = tileLeft + ovW + gap
                                    val trW = (tileLeft + chipW - trLeftBase).coerceAtLeast(1f)
                                    // Subtle split-zip convergence as the two halves lock onto the shift tile
                                    val zipSpread = dpPx(2.2f) * airborne
                                    val ovLeft = tileLeft - zipSpread * 0.5f
                                    val trLeft = trLeftBase + zipSpread * 0.5f
                                    val splitR = minOf(bandMaxR, trW * 0.5f)
                                    val outerTopR = CornerRadius(splitR * airborne)
                                    val innerTopR = CornerRadius(dpPx(2.2f) * airborne)
                                    val outerBotR = CornerRadius(splitR)
                                    val innerBotR = CornerRadius(dpPx(2.2f) * airborne)

                                    val pivotX = tileLeft + chipW * 0.5f
                                    val pivotY = bandTop + bandFullH * 0.5f
                                    val tx = overtimeTravelTf.offsetXFraction * cellW
                                    val ty = overtimeTravelTf.offsetYFraction * cellH

                                    drawContext.canvas.save()
                                    drawContext.canvas.translate(pivotX + tx, pivotY + ty)
                                    if (overtimeTravelTf.rotationZ != 0f) drawContext.canvas.rotate(overtimeTravelTf.rotationZ)
                                    val s = overtimeTravelTf.scale * cellScale[cellIdx]
                                    if (s != 1f) drawContext.canvas.scale(s, s)
                                    drawContext.canvas.translate(-pivotX, -pivotY)

                                    if (airborne > 0.04f) {
                                        drawRoundRect(
                                            color = Color.Black.copy(alpha = (if (dark) 0.28f else 0.13f) * airborne * a),
                                            topLeft = Offset(ovLeft, bandTop + dpPx(2f) * airborne),
                                            size = Size(chipW + zipSpread, bandFullH),
                                            cornerRadius = outerBotR,
                                        )
                                    }

                                    // Left segment (+1h)
                                    bandClipPath.reset()
                                    bandClipPath.addRoundRect(
                                        RoundRect(
                                            left = ovLeft,
                                            top = bandTop,
                                            right = ovLeft + ovW,
                                            bottom = bandTop + bandFullH,
                                            topLeftCornerRadius = outerTopR,
                                            topRightCornerRadius = innerTopR,
                                            bottomRightCornerRadius = innerBotR,
                                            bottomLeftCornerRadius = outerBotR,
                                        ),
                                    )
                                    drawPath(bandClipPath, overtimeBand.copy(alpha = a))

                                    // Right segment (TR)
                                    bandClipPath.reset()
                                    bandClipPath.addRoundRect(
                                        RoundRect(
                                            left = trLeft,
                                            top = bandTop,
                                            right = trLeft + trW,
                                            bottom = bandTop + bandFullH,
                                            topLeftCornerRadius = innerTopR,
                                            topRightCornerRadius = outerTopR,
                                            bottomRightCornerRadius = outerBotR,
                                            bottomLeftCornerRadius = innerBotR,
                                        ),
                                    )
                                    drawPath(bandClipPath, travelBand.copy(alpha = a))

                                    if (overtimeTravelTf.impactPulse > 0.02f) {
                                        drawLine(
                                            color = Color.White.copy(alpha = 0.34f * overtimeTravelTf.impactPulse * a),
                                            start = Offset(tileLeft + dpPx(2f), bandTop + dpPx(0.5f)),
                                            end = Offset(tileLeft + chipW - dpPx(2f), bandTop + dpPx(0.5f)),
                                            strokeWidth = dpPx(1f),
                                        )
                                    }

                                    drawCenteredText(
                                        text = "+1h",
                                        cx = ovLeft + ovW * 0.5f,
                                        cy = bandTop + bandFullH * 0.5f,
                                        fontSp = 8.2f,
                                        color = overtimeText,
                                        bold = true,
                                        alpha = a,
                                        maxWidthDp = (ovW / px - 2f).coerceAtLeast(6f),
                                    )
                                    drawCenteredText(
                                        text = "TR",
                                        cx = trLeft + trW * 0.5f,
                                        cy = bandTop + bandFullH * 0.5f,
                                        fontSp = 8.2f,
                                        color = travelText,
                                        bold = true,
                                        alpha = a,
                                        maxWidthDp = (trW / px - 1.5f).coerceAtLeast(6f),
                                    )
                                    drawContext.canvas.restore()
                                }
                            }

                            // 4. Multi-Shift Overflow Micro-Pill (• •) flying in from bottom-center-right
                            if (extraDotsTf != null) run {
                                val cellIdx = cellIndices.extraDotsIndex
                                val cAlpha = cellAlpha[cellIdx]
                                val a = extraDotsTf.alpha * cAlpha
                                if (a > 0.008f) {
                                    val x = cellColPos[cellIdx] * cellW
                                    val y = gridTop + cellRowPos[cellIdx] * cellH - cellLiftPx[cellIdx]
                                    val cx = x + cellW * 0.5f
                                    val dotSpacing = minOf(dpPx(6f), (cellW - dpPx(14f)) / 2f)
                                    val dotR = minOf(dpPx(1.8f), dotSpacing * 0.3f)
                                    val pillY = y + cellH - dpPx(6f)
                                    val pillW = dotSpacing + dotR * 2f + dpPx(5f)
                                    val pillH = dotR * 2f + dpPx(2.4f)
                                    val tx = extraDotsTf.offsetXFraction * cellW
                                    val ty = extraDotsTf.offsetYFraction * cellH
                                    val s = extraDotsTf.scale * cellScale[cellIdx]

                                    drawContext.canvas.save()
                                    drawContext.canvas.translate(cx + tx, pillY + ty)
                                    if (extraDotsTf.rotationZ != 0f) drawContext.canvas.rotate(extraDotsTf.rotationZ)
                                    if (s != 1f) drawContext.canvas.scale(s, s)
                                    drawContext.canvas.translate(-cx, -pillY)

                                    val pillTopLeft = Offset(cx - pillW * 0.5f, pillY - pillH * 0.5f)
                                    val pillR = CornerRadius(pillH * 0.5f)
                                    drawRoundRect(
                                        color = animSurface.copy(alpha = 0.92f * a),
                                        topLeft = pillTopLeft,
                                        size = Size(pillW, pillH),
                                        cornerRadius = pillR,
                                    )
                                    drawRoundRect(
                                        color = borderCol.copy(alpha = 0.85f * a),
                                        topLeft = pillTopLeft,
                                        size = Size(pillW, pillH),
                                        cornerRadius = pillR,
                                        style = Stroke(dpPx(0.55f)),
                                    )
                                    val dotOutline = readableIndicator(animSurface, borderCol).copy(alpha = a)
                                    val dotStrokeW = minOf(dpPx(0.4f), dotR * 0.22f)
                                    val d1 = activeModels[0].color.copy(alpha = a)
                                    val d2 = activeModels[2 % activeModels.size].color.copy(alpha = a)
                                    val p1 = Offset(cx - dotSpacing * 0.5f, pillY)
                                    val p2 = Offset(cx + dotSpacing * 0.5f, pillY)
                                    drawCircle(d1, dotR, p1)
                                    drawCircle(dotOutline, dotR, p1, style = Stroke(dotStrokeW))
                                    drawCircle(d2, dotR, p2)
                                    drawCircle(dotOutline, dotR, p2, style = Stroke(dotStrokeW))
                                    drawContext.canvas.restore()
                                }
                            }

                            // 5. Holiday Red Rounded Frame (Festa) flying in from far-right / upper-right (or far-left on Sun-start)
                            if (holidayTf != null) run {
                                val cellIdx = cellIndices.holidayIndex
                                val cAlpha = cellAlpha[cellIdx]
                                val a = holidayTf.alpha * cAlpha
                                if (a > 0.008f && cellIdx != cellIndices.todayIndex) {
                                    val x = cellColPos[cellIdx] * cellW
                                    val y = gridTop + cellRowPos[cellIdx] * cellH - cellLiftPx[cellIdx]
                                    val cx = x + cellW * 0.5f
                                    val numY = y + dpPx(13f)
                                    val holBoost = if (spotlightFeature == "holiday") spotlightAmt else 0f
                                    val tx = holidayTf.offsetXFraction * cellW
                                    val ty = holidayTf.offsetYFraction * cellH
                                    val s = holidayTf.scale * (1f + 0.08f * holBoost) * cellScale[cellIdx]

                                    drawContext.canvas.save()
                                    drawContext.canvas.translate(cx + tx, numY + ty)
                                    if (holidayTf.rotationZ != 0f) drawContext.canvas.rotate(holidayTf.rotationZ)
                                    if (s != 1f) drawContext.canvas.scale(s, s)
                                    drawContext.canvas.translate(-cx, -numY)

                                    if (holBoost > 0.01f) {
                                        drawRoundRect(
                                            color = holidayInk.copy(alpha = 0.22f * holBoost * a),
                                            topLeft = Offset(cx - dpPx(10f), numY - dpPx(10f)),
                                            size = Size(dpPx(20f), dpPx(20f)),
                                            cornerRadius = CornerRadius(dpPx(5.5f)),
                                        )
                                    }
                                    drawRoundRect(
                                        color = holidayInk.copy(alpha = a),
                                        topLeft = Offset(cx - dpPx(9f), numY - dpPx(9f)),
                                        size = Size(dpPx(18f), dpPx(18f)),
                                        cornerRadius = CornerRadius(dpPx(5f)),
                                        style = Stroke(dpPx(1.1f + 0.5f * holBoost)),
                                    )
                                    drawContext.canvas.restore()
                                }
                            }

                            // Shared side-icon horizontal offset matching NativeMonthCanvas 1:1 (stays cleanly inside cell edge)
                            val sideIconOffsetX = dpPx(calendarDateRowSideIconOffsetDp(cellW / px, 10f, 18f))

                            // 6. On-Call Bell (Reperibilità) flying in from bottom-right with chime ring settle
                            if (bellTf != null) run {
                                val cellIdx = cellIndices.bellIndex
                                val cAlpha = cellAlpha[cellIdx]
                                val a = bellTf.alpha * cAlpha
                                if (a > 0.008f) {
                                    val x = cellColPos[cellIdx] * cellW
                                    val y = gridTop + cellRowPos[cellIdx] * cellH - cellLiftPx[cellIdx]
                                    val cx = x + cellW * 0.5f
                                    val numY = y + dpPx(13f)
                                    val bx = cx + sideIconOffsetX
                                    val by = numY
                                    val tx = bellTf.offsetXFraction * cellW
                                    val ty = bellTf.offsetYFraction * cellH
                                    val extraBellScale = if (spotlightFeature == "bell") 1f + 0.28f * spotlightAmt else 1f
                                    val bellSize = dpPx(10f) * bellTf.scale * extraBellScale * cellScale[cellIdx]
                                    val dockChimeDeg = if (bellTf.impactPulse > 0.01f) {
                                        sin(bellTf.attachWeld * 2f * PI.toFloat()) * 14f * bellTf.impactPulse
                                    } else 0f
                                    val spotChimeDeg = if (spotlightFeature == "bell" && spotlightAmt > 0.01f) {
                                        sin(spotlightAmt * 4f * PI.toFloat()) * 18f
                                    } else 0f
                                    val totalRot = bellTf.rotationZ + dockChimeDeg + spotChimeDeg
                                    val s = bellSize / 24f

                                    drawContext.canvas.save()
                                    drawContext.canvas.translate(bx + tx, by + ty)
                                    if (totalRot != 0f) drawContext.canvas.rotate(totalRot)
                                    drawContext.canvas.translate(-bellSize * 0.5f, -bellSize * 0.5f)
                                    drawContext.canvas.scale(s, s)
                                    drawPath(
                                        path = bellOutline,
                                        color = amber.copy(alpha = a),
                                        style = Stroke(1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                                    )
                                    drawContext.canvas.restore()
                                }
                            }

                            // 7. Day Note (Nota) flying in from top-left
                            if (noteTf != null) run {
                                val cellIdx = cellIndices.noteIndex
                                val cAlpha = cellAlpha[cellIdx]
                                val a = noteTf.alpha * cAlpha
                                if (a > 0.008f) {
                                    val x = cellColPos[cellIdx] * cellW
                                    val y = gridTop + cellRowPos[cellIdx] * cellH - cellLiftPx[cellIdx]
                                    val cx = x + cellW * 0.5f
                                    val numY = y + dpPx(13f)
                                    val nx = cx - sideIconOffsetX
                                    val ny = numY
                                    val tx = noteTf.offsetXFraction * cellW
                                    val ty = noteTf.offsetYFraction * cellH
                                    val noteScale = if (spotlightFeature == "note") 1f + 0.30f * spotlightAmt else 1f
                                    val noteSize = dpPx(10f) * noteTf.scale * noteScale * cellScale[cellIdx]
                                    val s = noteSize / 24f

                                    drawContext.canvas.save()
                                    drawContext.canvas.translate(nx + tx, ny + ty)
                                    if (noteTf.rotationZ != 0f) drawContext.canvas.rotate(noteTf.rotationZ)
                                    drawContext.canvas.translate(-noteSize * 0.5f, -noteSize * 0.5f)
                                    drawContext.canvas.scale(s, s)
                                    drawPath(
                                        path = messageOutline,
                                        color = (if (spotlightFeature == "note") lerp(secondaryInk, brandInk, spotlightAmt) else secondaryInk).copy(alpha = a),
                                        style = Stroke(1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                                    )
                                    drawContext.canvas.restore()
                                }
                            }

                            // 8. Day Tag (Etichetta) flying in from top-right
                            if (tagTf != null) run {
                                val cellIdx = cellIndices.tagIndex
                                val cAlpha = cellAlpha[cellIdx]
                                val a = tagTf.alpha * cAlpha
                                if (a > 0.008f) {
                                    val x = cellColPos[cellIdx] * cellW
                                    val y = gridTop + cellRowPos[cellIdx] * cellH - cellLiftPx[cellIdx]
                                    val cx = x + cellW * 0.5f
                                    val numY = y + dpPx(13f)
                                    val nx = cx - sideIconOffsetX
                                    val ny = numY
                                    val tx = tagTf.offsetXFraction * cellW
                                    val ty = tagTf.offsetYFraction * cellH
                                    val tagScale = if (spotlightFeature == "tag") 1f + 0.30f * spotlightAmt else 1f
                                    val tagSize = dpPx(10f) * tagTf.scale * tagScale * cellScale[cellIdx]
                                    val s = tagSize / 24f

                                    drawContext.canvas.save()
                                    drawContext.canvas.translate(nx + tx, ny + ty)
                                    if (tagTf.rotationZ != 0f) drawContext.canvas.rotate(tagTf.rotationZ)
                                    drawContext.canvas.translate(-tagSize * 0.5f, -tagSize * 0.5f)
                                    drawContext.canvas.scale(s, s)
                                    drawPath(
                                        path = tagOutline,
                                        color = (if (spotlightFeature == "tag") lerp(secondaryInk, brandInk, spotlightAmt) else secondaryInk).copy(alpha = a),
                                        style = Stroke(1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                                    )
                                    drawContext.canvas.restore()
                                }
                            }

                            if (clipOverlayElements) {
                                drawContext.canvas.restore()
                                // Crisp Card Border drawn cleanly above clipped settled interior
                                drawRoundRect(
                                    color = borderCol.copy(alpha = 0.50f),
                                    topLeft = Offset.Zero,
                                    size = Size(w, h),
                                    cornerRadius = CornerRadius(cardRadius),
                                    style = Stroke(dpPx(1f)),
                                )
                            }
                        }

                        // 3. Contextual Morphing Bottom Rail — isolated leaf composables prevent stage recomposition on scroll!
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(railHeight),
                            contentAlignment = Alignment.Center,
                        ) {
                            val compactBadgeFont = densityObj.fontScale > 1.08f || maxWidth < 312.dp
                            val holidayDayText = dayNumbers.getOrElse(cellIndices.holidayIndex) { "6" }
                            StageMicroDetailLegend(
                                progressProvider = progressProvider,
                                interactive = interactive,
                                compactBadgeFont = compactBadgeFont,
                                holidayDayText = holidayDayText,
                                overtimeBand = overtimeBand,
                                overtimeText = overtimeText,
                                travelBand = travelBand,
                                travelText = travelText,
                                palette = palette,
                                secondaryInk = secondaryInk,
                                holidayInk = holidayInk,
                                textPrimary = textPrimary,
                                spotlightFeature = spotlightFeature,
                                onPulseFeature = ::pulseStageFeature,
                            )

                            StageWorkModelsCarousel(
                                progressProvider = progressProvider,
                                interactive = interactive,
                                maxRailWidth = maxWidth,
                                fontScale = fontScale,
                                activeModels = activeModels,
                                tileTones = tileTones,
                                compactCodes = compactCodes,
                                startLabels = startLabels,
                                onModelTapped = { workChipMotion.trigger(460) },
                            )

                            StageDockHost(
                                progressProvider = progressProvider,
                                railHeight = railHeight,
                                onDockIconTapped = onDockIconTapped,
                            )
                        }
                    }

                    // Extended translucent gradient skirt + optional floating animated tooltip when tapping a dock button
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(bottomSkirtHeight),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        androidx.compose.animation.AnimatedVisibility(
                            visible = dockCaptionLabel != null,
                            enter = fadeIn(tween(150)) + scaleIn(spring(dampingRatio = 0.7f, stiffness = 460f), initialScale = 0.85f),
                            exit = fadeOut(tween(160)) + scaleOut(tween(150), targetScale = 0.90f),
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(ObsidianSurface)
                                    .border(1.dp, ObsidianPrimary.copy(alpha = 0.45f), RoundedCornerShape(50))
                                    .padding(horizontal = 10.dp, vertical = 2.5.dp),
                            ) {
                                Text(
                                    text = dockCaptionLabel.orEmpty(),
                                    color = BrandInk,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StageHolidayAutoSpotlightEffect(
    progressProvider: () -> Float,
    userTappedBadgeProvider: () -> Boolean,
    onPulseHoliday: () -> Unit,
) {
    var holidayAutoHintPlayed by remember { mutableStateOf(false) }
    val settledOnCh2 by remember(progressProvider) {
        derivedStateOf { progressProvider() in 1.90f..2.14f }
    }
    LaunchedEffect(settledOnCh2) {
        if (settledOnCh2 && !holidayAutoHintPlayed && !userTappedBadgeProvider()) {
            delay(760L)
            if (!holidayAutoHintPlayed && !userTappedBadgeProvider()) {
                holidayAutoHintPlayed = true
                onPulseHoliday()
            }
        }
    }
}

@Composable
private fun StageCalendarHeader(
    progressProvider: () -> Float,
    interactive: Boolean,
    monthLabel: String,
    yearLabel: String,
    workName: String,
    workIconKey: String,
    leftChevMotion: IconMotionController,
    rightChevMotion: IconMotionController,
    workChipMotion: IconMotionController,
    gearMotion: IconMotionController,
    monthNudgeAnim: Animatable<Float, *>,
    onSettingsTapped: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val headerInteractive by remember(progressProvider) {
        derivedStateOf { evaluateCalendarStageLayers(progressProvider()).headerReveal > 0.25f }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val r = evaluateCalendarStageLayers(progressProvider()).headerReveal
                alpha = r
                translationY = -18f * density * (1f - r)
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .dynamicPressClickable(enabled = interactive && headerInteractive, pressScale = 0.88f, passThroughWhenDisabled = true) {
                        leftChevMotion.trigger(420)
                        scope.launch {
                            monthNudgeAnim.snapTo(-1f)
                            monthNudgeAnim.animateTo(0f, spring(dampingRatio = 0.58f, stiffness = 420f))
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                SiteIconMotion("chevron-left", null, Modifier.size(13.dp), TextSecondary, leftChevMotion.progress)
            }
            Row(
                modifier = Modifier.graphicsLayer {
                    translationX = monthNudgeAnim.value * 5f * density
                },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = monthLabel,
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                )
                Text(
                    text = yearLabel,
                    color = BrandInk,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                )
            }
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .dynamicPressClickable(enabled = interactive && headerInteractive, pressScale = 0.88f, passThroughWhenDisabled = true) {
                        rightChevMotion.trigger(420)
                        scope.launch {
                            monthNudgeAnim.snapTo(1f)
                            monthNudgeAnim.animateTo(0f, spring(dampingRatio = 0.58f, stiffness = 420f))
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                SiteIconMotion("chevron-right", null, Modifier.size(13.dp), TextSecondary, rightChevMotion.progress)
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        val focus = evaluateCalendarStageLayers(progressProvider()).workChipFocus
                        val s = 1f + 0.06f * focus
                        scaleX = s
                        scaleY = s
                    }
                    .clip(RoundedCornerShape(10.dp))
                    .background(ObsidianSurface)
                    .border(1.dp, ObsidianPrimary.copy(alpha = 0.48f), RoundedCornerShape(10.dp))
                    .dynamicPressClickable(enabled = interactive && headerInteractive, pressScale = 0.94f, passThroughWhenDisabled = true) { workChipMotion.trigger(560) }
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    SiteIconMotion(workIconKey, null, Modifier.size(12.dp), BrandInk, workChipMotion.progress)
                    Text(
                        text = workName.ifBlank { "Il mio lavoro" },
                        color = TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 104.dp),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .dynamicPressClickable(enabled = interactive && headerInteractive, pressScale = 0.88f, passThroughWhenDisabled = true) {
                        gearMotion.trigger(620)
                        onSettingsTapped()
                    },
                contentAlignment = Alignment.Center,
            ) {
                SiteIconMotion("settings", null, Modifier.size(15.dp), TextSecondary, gearMotion.progress)
            }
        }
    }
}

@Composable
private fun StageMicroDetailLegend(
    progressProvider: () -> Float,
    interactive: Boolean,
    compactBadgeFont: Boolean,
    holidayDayText: String,
    overtimeBand: Color,
    overtimeText: Color,
    travelBand: Color,
    travelText: Color,
    palette: TurniPalette,
    secondaryInk: Color,
    holidayInk: Color,
    textPrimary: Color,
    spotlightFeature: String?,
    onPulseFeature: (String) -> Unit,
) {
    val calloutsInteractive by remember(progressProvider) {
        derivedStateOf { evaluateCalendarStageLayers(progressProvider()).calloutLabelsAlpha > 0.25f }
    }
    val badgesEnabled = interactive && calloutsInteractive
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val a = evaluateCalendarStageLayers(progressProvider()).calloutLabelsAlpha
                alpha = a
                translationY = 10f * density * (1f - a)
            },
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(
                if (compactBadgeFont) 4.dp else 5.dp,
                Alignment.CenterHorizontally,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MicroDetailBadge(
                tag = "+1h",
                label = if (compactBadgeFont) "Extra" else "Ore extra",
                fill = overtimeBand,
                ink = overtimeText,
                compact = compactBadgeFont,
                active = spotlightFeature == "overtime",
                enabled = badgesEnabled,
                onClick = { onPulseFeature("overtime") },
            )
            MicroDetailBadge(
                tag = "TR",
                label = if (compactBadgeFont) "Trasf." else "Trasferta",
                fill = travelBand,
                ink = travelText,
                compact = compactBadgeFont,
                active = spotlightFeature == "travel",
                enabled = badgesEnabled,
                onClick = { onPulseFeature("travel") },
            )
            MicroDetailBadge(
                icon = "bell",
                label = if (compactBadgeFont) "Reper." else "Reperibilità",
                fill = Color(palette.onCall.fill),
                ink = Color(palette.onCall.ink),
                compact = compactBadgeFont,
                active = spotlightFeature == "bell",
                enabled = badgesEnabled,
                onClick = { onPulseFeature("bell") },
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(
                if (compactBadgeFont) 4.dp else 5.dp,
                Alignment.CenterHorizontally,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MicroDetailBadge(
                tag = "• •",
                label = if (compactBadgeFont) "Turni" else "Più turni",
                fill = ObsidianPrimarySubtle,
                ink = BrandInk,
                compact = compactBadgeFont,
                active = spotlightFeature == "dots",
                enabled = badgesEnabled,
                onClick = { onPulseFeature("dots") },
            )
            MicroDetailBadge(
                icon = "message",
                label = "Nota",
                fill = Color(palette.secondaryContainer),
                ink = secondaryInk,
                compact = compactBadgeFont,
                active = spotlightFeature == "note",
                enabled = badgesEnabled,
                onClick = { onPulseFeature("note") },
            )
            MicroDetailBadge(
                icon = "tag",
                label = if (compactBadgeFont) "Tag" else "Etichetta",
                fill = Color(palette.secondaryContainer),
                ink = secondaryInk,
                compact = compactBadgeFont,
                active = spotlightFeature == "tag",
                enabled = badgesEnabled,
                onClick = { onPulseFeature("tag") },
            )
            MicroDetailBadge(
                tag = holidayDayText,
                label = "Festa",
                fill = Color.Transparent,
                ink = textPrimary,
                outlinedBorderColor = holidayInk,
                activeAccent = holidayInk,
                compact = compactBadgeFont,
                active = spotlightFeature == "holiday",
                enabled = badgesEnabled,
                onClick = { onPulseFeature("holiday") },
            )
        }
    }
}

@Composable
private fun StageWorkModelsCarousel(
    progressProvider: () -> Float,
    interactive: Boolean,
    maxRailWidth: androidx.compose.ui.unit.Dp,
    fontScale: Float,
    activeModels: List<ShiftDefinition>,
    tileTones: List<ShiftColorStyle>,
    compactCodes: List<String>,
    startLabels: List<String>,
    onModelTapped: () -> Unit,
) {
    val paletteInteractive by remember(progressProvider) {
        derivedStateOf { evaluateCalendarStageLayers(progressProvider()).paletteStripReveal > 0.25f }
    }
    val stripTileW = (43f * fontScale.coerceIn(1f, 1.16f)).dp
    val stripTileH = (30f * fontScale.coerceIn(1f, 1.20f)).dp
    val containerModifier = Modifier
        .wrapContentWidth(Alignment.CenterHorizontally)
        .widthIn(max = maxRailWidth)
        .graphicsLayer {
            val r = evaluateCalendarStageLayers(progressProvider()).paletteStripReveal
            alpha = r
            translationY = 12f * density * (1f - r)
            scaleX = 0.95f + 0.05f * r
            scaleY = 0.95f + 0.05f * r
        }
        .clip(RoundedCornerShape(10.dp))
        .background(ObsidianSurface)
        .border(0.85.dp, ObsidianBorder.copy(alpha = 0.50f), RoundedCornerShape(10.dp))
    val maybeScrollModifier = if (activeModels.size > 5) {
        containerModifier.horizontalScroll(rememberScrollState())
    } else {
        containerModifier
    }
    Row(
        modifier = maybeScrollModifier.padding(horizontal = 5.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(activeModels.size) { idx ->
            val tone = tileTones[idx % tileTones.size]
            Box(
                modifier = Modifier
                    .width(stripTileW)
                    .height(stripTileH)
                    .clip(RoundedCornerShape(5.dp))
                    .background(tone.codeFill)
                    .dynamicPressClickable(
                        enabled = interactive && paletteInteractive,
                        pressScale = 0.91f,
                        passThroughWhenDisabled = true,
                        onClick = onModelTapped,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 2.dp),
                ) {
                    Text(
                        text = compactCodes[idx % compactCodes.size],
                        color = tone.codeInk,
                        fontSize = 9.5.sp,
                        lineHeight = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                    )
                    Text(
                        text = startLabels[idx % startLabels.size],
                        color = tone.timeInk,
                        fontSize = 8.5.sp,
                        lineHeight = 9.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                    )
                }
            }
        }
    }
}

@Composable
private fun StageDockHost(
    progressProvider: () -> Float,
    railHeight: androidx.compose.ui.unit.Dp,
    onDockIconTapped: (String) -> Unit,
) {
    val nearDock by remember(progressProvider) {
        derivedStateOf { progressProvider() > 3.05f }
    }
    var dockLatched by remember { mutableStateOf(false) }
    if (nearDock && !dockLatched) dockLatched = true

    val dockSettled by remember(progressProvider) {
        derivedStateOf { progressProvider() >= 3.88f }
    }
    var dockRippleKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(dockSettled) {
        if (dockSettled) dockRippleKey++
    }

    if (dockLatched && nearDock) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(railHeight),
            contentAlignment = Alignment.Center,
        ) {
            TurniDock(
                calendarSelected = true,
                onCalendar = { onDockIconTapped("calendar") },
                onStatistics = { onDockIconTapped("report") },
                onEdit = { onDockIconTapped("edit") },
                onModels = { onDockIconTapped("clock") },
                entranceProgress = { evaluateCalendarStageLayers(progressProvider()).dockReveal },
                rippleTriggerKey = dockRippleKey,
                modifier = Modifier
                    .requiredHeight(92.dp)
                    .graphicsLayer {
                        val baseScale = 0.72f
                        scaleX = baseScale
                        scaleY = baseScale
                    },
            )
        }
    }
}

@Composable
private fun MicroDetailBadge(
    label: String,
    fill: Color,
    ink: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    tag: String? = null,
    icon: String? = null,
    outlinedBorderColor: Color? = null,
    active: Boolean = false,
    activeAccent: Color = ObsidianPrimary,
    enabled: Boolean = true,
) {
    val iconMotion = rememberIconMotion()
    LaunchedEffect(active) {
        if (active) iconMotion.trigger(560)
    }
    val borderColorState = animateColorAsState(
        if (active) activeAccent.copy(alpha = 0.85f) else ObsidianBorder.copy(alpha = 0.45f),
        tween(180),
        label = "microBadgeBorder",
    )
    val bgColorState = animateColorAsState(
        if (active) lerp(ObsidianSurface, activeAccent, 0.14f) else ObsidianSurface,
        tween(180),
        label = "microBadgeBg",
    )
    Row(
        modifier = modifier
            .heightIn(min = 24.dp)
            .clip(RoundedCornerShape(8.5.dp))
            .drawBehind {
                val r = CornerRadius(8.5.dp.toPx())
                drawRoundRect(color = bgColorState.value, cornerRadius = r)
                drawRoundRect(
                    color = borderColorState.value,
                    cornerRadius = r,
                    style = Stroke(if (active) 1.25.dp.toPx() else 0.9.dp.toPx()),
                )
            }
            .dynamicPressClickable(enabled = enabled, pressScale = 0.93f, passThroughWhenDisabled = true) {
                iconMotion.trigger(620)
                onClick()
            }
            .padding(horizontal = if (compact) 4.5.dp else 5.5.dp, vertical = 2.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 4.dp),
    ) {
        Box(
            modifier = Modifier
                .height(17.dp)
                .widthIn(min = if (outlinedBorderColor != null) 17.dp else if (compact) 18.dp else 20.dp)
                .clip(RoundedCornerShape(4.5.dp))
                .background(fill)
                .then(
                    if (outlinedBorderColor != null) {
                        Modifier.border(1.15.dp, outlinedBorderColor, RoundedCornerShape(4.5.dp))
                    } else Modifier
                )
                .padding(horizontal = if (outlinedBorderColor != null) 3.dp else if (compact) 3.dp else 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (icon != null) {
                SiteIconMotion(icon, null, Modifier.size(10.dp), ink, iconMotion.progress)
            } else {
                Text(
                    text = tag.orEmpty(),
                    color = ink,
                    fontSize = if (compact) 7.5.sp else 8.sp,
                    lineHeight = 9.sp,
                    fontWeight = FontWeight.Black,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        Text(
            text = label,
            color = TextPrimary,
            fontSize = if (compact) 8.8.sp else 9.6.sp,
            lineHeight = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * High-contrast, animated Theme & Format control panel for Chapter 1.
 * Every tap plays articulated icon motion, spring physics, and updates the live calendar dynamically!
 */
@Composable
internal fun ScrollyStyleControlsCard(
    weekStartMonday: Boolean,
    timeFormat24h: Boolean,
    entranceTriggerKey: Int = 0,
    onWeekStartChanged: (Boolean) -> Unit,
    onTimeFormatChanged: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val mode = TurniThemeState.mode
    val largeFont = LocalDensity.current.fontScale > 1.3f

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val choices = remember {
            listOf(
                Triple(ThemeMode.LIGHT, "Chiaro", "sun"),
                Triple(ThemeMode.DARK, "Scuro", "moon"),
                Triple(ThemeMode.AUTOMATIC, "Auto", "smartphone"),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            choices.forEachIndexed { idx, (themeMode, label, icon) ->
                val active = mode == themeMode
                val iconMotion = rememberIconMotion()
                val checkMotion = rememberIconMotion()
                val cardPopAnim = remember { Animatable(1f) }

                LaunchedEffect(entranceTriggerKey) {
                    if (entranceTriggerKey > 0) {
                        delay(idx * 90L)
                        iconMotion.trigger(600)
                    }
                }

                LaunchedEffect(active) {
                    if (active) {
                        iconMotion.trigger(620)
                        checkMotion.trigger(460)
                        cardPopAnim.snapTo(0.95f)
                        cardPopAnim.animateTo(1f, spring(dampingRatio = 0.58f, stiffness = 420f))
                    }
                }

                // Store as State<Color> (NO `by` delegate!) so reading inside drawBehind produces ZERO 60fps recompositions!
                val bgState = animateColorAsState(
                    if (active) ObsidianPrimarySubtle else ObsidianSurface,
                    tween(180),
                    label = "scrollyThemeBg",
                )
                val borderColState = animateColorAsState(
                    if (active) ObsidianPrimary else ObsidianBorder.copy(alpha = 0.55f),
                    tween(180),
                    label = "scrollyThemeBorder",
                )
                val badgeBgState = animateColorAsState(
                    if (active) ObsidianPrimary else ObsidianSurfaceContainer,
                    tween(180),
                    label = "scrollyThemeIconBg",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer {
                            val s = cardPopAnim.value
                            scaleX = s
                            scaleY = s
                        }
                        .clip(RoundedCornerShape(14.dp))
                        .drawBehind {
                            val r = CornerRadius(14.dp.toPx())
                            drawRoundRect(color = bgState.value, cornerRadius = r)
                            drawRoundRect(
                                color = borderColState.value,
                                cornerRadius = r,
                                style = Stroke(if (active) 1.5.dp.toPx() else 1.dp.toPx()),
                            )
                        }
                        .semantics {
                            selected = active
                            stateDescription = if (active) "$label selezionato" else label
                            role = Role.Tab
                        }
                        .dynamicPressClickable(pressScale = 0.94f) {
                            iconMotion.trigger(620)
                            TurniThemeState.setMode(context, themeMode)
                        }
                        .padding(vertical = 8.dp, horizontal = 6.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .drawBehind {
                                    drawRoundRect(color = badgeBgState.value, cornerRadius = CornerRadius(8.dp.toPx()))
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            SiteIconMotion(
                                name = icon,
                                description = null,
                                modifier = Modifier.size(15.dp),
                                tint = if (active) OnBrand else TextPrimary,
                                progress = iconMotion.progress,
                            )
                        }
                        Text(
                            text = label,
                            color = if (active) BrandInk else TextPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = active,
                        enter = scaleIn(spring(dampingRatio = 0.55f, stiffness = 480f)) + fadeIn(tween(140)),
                        exit = scaleOut(tween(120)) + fadeOut(tween(110)),
                        modifier = Modifier.align(Alignment.TopEnd),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(15.dp)
                                .clip(CircleShape)
                                .background(ObsidianPrimary),
                            contentAlignment = Alignment.Center,
                        ) {
                            SiteIconMotion("check", null, Modifier.size(9.dp), OnBrand, checkMotion.progress)
                        }
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = ObsidianSurface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (!largeFont) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ScrollySegmentSwitch(
                        title = "Settimana",
                        titleIcon = "calendar",
                        left = "Lun",
                        right = "Dom",
                        leftSelected = weekStartMonday,
                        weekStripPreview = true,
                        entranceTriggerKey = entranceTriggerKey,
                        entranceDelayMs = 240L,
                        modifier = Modifier.weight(1f),
                        onLeft = { onWeekStartChanged(true) },
                        onRight = { onWeekStartChanged(false) },
                    )
                    ScrollySegmentSwitch(
                        title = "Orario",
                        titleIcon = "clock",
                        left = "24h",
                        right = "12h",
                        leftSelected = timeFormat24h,
                        entranceTriggerKey = entranceTriggerKey,
                        entranceDelayMs = 330L,
                        modifier = Modifier.weight(1f),
                        onLeft = { onTimeFormatChanged(true) },
                        onRight = { onTimeFormatChanged(false) },
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ScrollySegmentSwitch(
                        title = "Settimana",
                        titleIcon = "calendar",
                        left = "Lunedì",
                        right = "Domenica",
                        leftSelected = weekStartMonday,
                        weekStripPreview = true,
                        entranceTriggerKey = entranceTriggerKey,
                        entranceDelayMs = 240L,
                        modifier = Modifier.fillMaxWidth(),
                        onLeft = { onWeekStartChanged(true) },
                        onRight = { onWeekStartChanged(false) },
                    )
                    ScrollySegmentSwitch(
                        title = "Orario",
                        titleIcon = "clock",
                        left = "24 ore",
                        right = "12 ore",
                        leftSelected = timeFormat24h,
                        entranceTriggerKey = entranceTriggerKey,
                        entranceDelayMs = 330L,
                        modifier = Modifier.fillMaxWidth(),
                        onLeft = { onTimeFormatChanged(true) },
                        onRight = { onTimeFormatChanged(false) },
                    )
                }
            }
        }
    }
}

/**
 * Dynamic GPU-sliding segment pill switch (`Lun | Dom`, `24h | 12h`) with articulated header icon
 * and elastic horizontal glide + micro squash-stretch read solely in `graphicsLayer`.
 */
@Composable
private fun ScrollySegmentSwitch(
    title: String,
    titleIcon: String,
    left: String,
    right: String,
    leftSelected: Boolean,
    weekStripPreview: Boolean = false,
    entranceTriggerKey: Int = 0,
    entranceDelayMs: Long = 0L,
    modifier: Modifier = Modifier,
    onLeft: () -> Unit,
    onRight: () -> Unit,
) {
    val iconMotion = rememberIconMotion()
    LaunchedEffect(entranceTriggerKey) {
        if (entranceTriggerKey > 0) {
            if (entranceDelayMs > 0L) delay(entranceDelayMs)
            iconMotion.trigger(560)
        }
    }
    var prevSelected by remember { mutableStateOf(leftSelected) }
    LaunchedEffect(leftSelected) {
        if (prevSelected != leftSelected) {
            prevSelected = leftSelected
            iconMotion.trigger(540)
        }
    }
    val slideFrac = animateFloatAsState(
        targetValue = if (leftSelected) 0f else 1f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 260f),
        label = "segSlideFrac",
    )
    val brandCol = ObsidianPrimary
    val mutedDot = TextSecondary.copy(alpha = 0.36f)

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .dynamicPressClickable(pressScale = 0.95f) {
                    iconMotion.trigger(540)
                    if (leftSelected) onRight() else onLeft()
                }
                .padding(vertical = 1.dp),
        ) {
            SiteIconMotion(titleIcon, null, Modifier.size(11.dp), BrandInk, iconMotion.progress)
            Text(title, color = TextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (weekStripPreview) {
                // Live 7-slot micro-week strip showing Sunday (cobalt) wrapping between end (Lun) <-> start (Dom)
                Canvas(
                    modifier = Modifier
                        .width(42.dp)
                        .height(10.dp),
                ) {
                    val f = slideFrac.value.coerceIn(0f, 1f)
                    val step = size.width / 7f
                    val cy = size.height * 0.5f
                    val baseR = 1.8.dp.toPx()
                    // 5 weekday dots + Saturday gliding +1 slot rightward as f: 0 -> 1
                    for (i in 0..5) {
                        val slot = i + f
                        val cx = slot * step + step * 0.5f
                        val isSat = i == 5
                        drawCircle(
                            color = if (isSat) brandCol.copy(alpha = 0.65f) else mutedDot,
                            radius = if (isSat) baseR * 1.15f else baseR,
                            center = Offset(cx, cy),
                        )
                    }
                    // Sunday (cobalt pill) arcing smoothly from slot 6 (Lun) <-> slot 0 (Dom)
                    val sunSlot = 6f * (1f - f)
                    val sunCx = sunSlot * step + step * 0.5f
                    val arcLift = sin(f * PI.toFloat()) * 2.2.dp.toPx()
                    drawCircle(
                        color = brandCol,
                        radius = baseR * (1.28f + 0.25f * sin(f * PI.toFloat())),
                        center = Offset(sunCx, cy - arcLift),
                    )
                }
            }
        }
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(ObsidianSurfaceContainer)
                .padding(2.5.dp),
        ) {
            val pillWidth = maxWidth / 2f
            // Sliding Cobalt Pill Indicator (GPU graphicsLayer only — zero layout recomposition!)
            Box(
                modifier = Modifier
                    .width(pillWidth)
                    .height(33.dp)
                    .graphicsLayer {
                        val f = slideFrac.value
                        translationX = f * size.width
                        val midFlight = sin(f.coerceIn(0f, 1f) * PI.toFloat())
                        scaleX = 1f + 0.08f * midFlight
                        scaleY = 1f - 0.05f * midFlight
                    }
                    .clip(RoundedCornerShape(8.dp))
                    .background(ObsidianPrimary),
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                listOf(Triple(left, leftSelected, onLeft), Triple(right, !leftSelected, onRight))
                    .forEach { (label, active, action) ->
                        val ink = if (active) OnBrand else TextSecondary
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 33.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .semantics { selected = active; role = Role.Tab }
                                .dynamicPressClickable(pressScale = 0.94f) {
                                    iconMotion.trigger(540)
                                    if (!active) action()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                color = ink,
                                fontSize = 11.5.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                    }
            }
        }
    }
}

/**
 * Material 3 Expressive 4-beat grand finale choreography shown when tapping "Apri il mio calendario".
 * Smoothly visualizes the user's real work profile, chosen theme/week/time preferences, and shift
 * models assembling dynamically into a miniature calendar before crossfading into `MainScreen`.
 */
@Composable
internal fun SetupCompletionLaunchOverlay(
    progressProvider: () -> Float,
    workName: String,
    workIconKey: String,
    themeLabel: String,
    weekStartMonday: Boolean,
    timeFormat24h: Boolean,
    models: List<ShiftDefinition>,
    rotationsCount: Int,
    modifier: Modifier = Modifier,
) {
    val dark = TurniThemeState.dark
    val palette = remember(dark) { turniPalette(dark) }
    val densityObj = LocalDensity.current
    val density = densityObj.density
    val safeWorkName = workName.ifBlank { "Il mio lavoro" }
    val weekLabel = if (weekStartMonday) "Lun–Dom" else "Dom–Sab"
    val timeLabel = if (timeFormat24h) "24 ore" else "12 ore"
    val previewDefs = remember(models) {
        if (models.isNotEmpty()) models else starterShiftDefinitions("launch-demo")
    }
    val previewTones = remember(previewDefs, dark, palette) {
        previewDefs.map { def ->
            shiftColorStyle(def.color, dark, Color(palette.surface), definitionId = def.id)
        }
    }
    val previewCodes = remember(previewDefs) {
        previewDefs.map { def -> getCompactShiftCode(def.id, def.shortCode) }
    }
    val weekLetters = remember(weekStartMonday) {
        if (weekStartMonday) listOf("L", "M", "M", "G", "V", "S", "D")
        else listOf("D", "L", "M", "M", "G", "V", "S")
    }

    val activeBeat by remember(progressProvider) {
        derivedStateOf { evaluateSetupLaunchChoreography(progressProvider()).activeBeat }
    }
    val check1Done by remember(progressProvider) {
        derivedStateOf { evaluateSetupLaunchChoreography(progressProvider()).check1Reveal > 0.65f }
    }
    val check2Done by remember(progressProvider) {
        derivedStateOf { evaluateSetupLaunchChoreography(progressProvider()).check2Reveal > 0.65f }
    }
    val check3Done by remember(progressProvider) {
        derivedStateOf { evaluateSetupLaunchChoreography(progressProvider()).check3Reveal > 0.65f }
    }

    val badgeIconMotion = rememberIconMotion()
    LaunchedEffect(activeBeat) { badgeIconMotion.trigger(560) }

    val bg = ObsidianBackground
    val surface = CalendarSurface
    val surfaceCont = ObsidianSurfaceContainer
    val weekendCol = CalendarWeekend
    val borderCol = ObsidianBorder
    val primary = ObsidianPrimary
    val brandInk = BrandInk
    val successFill = Color(palette.success.fill)
    val successInk = Color(palette.success.ink)
    val textPrimary = TextPrimary
    val textSecondary = TextSecondary
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER } }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = evaluateSetupLaunchChoreography(progressProvider()).backdropAlpha
            }
            .background(bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 360.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Top expressive badge morphing from calendar -> check on final beat
            val isFinalBeat = activeBeat >= 3
            val crestFillState = animateColorAsState(
                if (isFinalBeat) successFill else ObsidianPrimarySubtle,
                tween(220),
                label = "launchCrestFill",
            )
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .graphicsLayer {
                        val st = evaluateSetupLaunchChoreography(progressProvider())
                        val pop = 0.72f + 0.28f * st.cardAlpha + 0.08f * sin(st.celebrationRingProgress * PI.toFloat())
                        scaleX = pop
                        scaleY = pop
                    }
                    .clip(RoundedCornerShape(18.dp))
                    .drawBehind {
                        val r = CornerRadius(18.dp.toPx())
                        drawRoundRect(crestFillState.value, cornerRadius = r)
                        drawRoundRect(
                            color = (if (isFinalBeat) successInk else primary).copy(alpha = 0.38f),
                            cornerRadius = r,
                            style = Stroke(1.5.dp.toPx()),
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                SiteIconMotion(
                    name = if (isFinalBeat) "check" else workIconKey,
                    description = null,
                    modifier = Modifier.size(26.dp),
                    tint = if (isFinalBeat) successInk else brandInk,
                    progress = badgeIconMotion.progress,
                )
            }

            // Kinetic Headline + Subtitle
            val headline = when (activeBeat) {
                0 -> "Configurazione completata"
                1 -> "Applichiamo il tuo stile"
                2 -> if (models.isNotEmpty()) "Prepariamo i tuoi turni" else "Prepariamo il calendario"
                else -> "Tutto pronto!"
            }
            val subtitle = when (activeBeat) {
                0 -> "Stiamo elaborando i dati per «$safeWorkName»…"
                1 -> "Impostiamo $themeLabel · $weekLabel · $timeLabel"
                2 -> if (models.isNotEmpty()) {
                    "Carichiamo ${models.size} ${if (models.size == 1) "modello" else "modelli"}" +
                        if (rotationsCount > 0) " e $rotationsCount ${if (rotationsCount == 1) "rotazione" else "rotazioni"}…" else " e gli strumenti…"
                } else {
                    "Prepariamo gli strumenti di modifica e il tuo spazio…"
                }
                else -> "Apriamo il tuo calendario personale…"
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                AnimatedContent(
                    targetState = headline,
                    modifier = Modifier.fillMaxWidth(),
                    transitionSpec = {
                        ((fadeIn(tween(200)) + scaleIn(initialScale = 0.94f, animationSpec = tween(220))) togetherWith
                            fadeOut(tween(140))) using SizeTransform(clip = false)
                    },
                    label = "launchHeadline",
                ) { text ->
                    Text(
                        text = text,
                        color = textPrimary,
                        fontSize = 22.sp,
                        lineHeight = 27.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.5).sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                AnimatedContent(
                    targetState = subtitle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 38.dp),
                    transitionSpec = {
                        (fadeIn(tween(180)) togetherWith fadeOut(tween(120))) using SizeTransform(clip = false)
                    },
                    label = "launchSubtitle",
                ) { text ->
                    Text(
                        text = text,
                        color = textSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // Centerpiece Live Expressive Mini-Calendar Assembly Canvas
            val miniCardClip = remember { Path() }
            var miniClipW by remember { mutableFloatStateOf(-1f) }
            var miniClipH by remember { mutableFloatStateOf(-1f) }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(158.dp)
                    .graphicsLayer {
                        val st = evaluateSetupLaunchChoreography(progressProvider())
                        alpha = st.cardAlpha
                        scaleX = st.cardScale
                        scaleY = st.cardScale
                    },
            ) {
                val st = evaluateSetupLaunchChoreography(progressProvider())
                val px = this.density
                fun dpPx(v: Float) = v * px

                val cardW = (size.width * 0.92f).coerceAtMost(dpPx(308f))
                val cardH = dpPx(140f)
                val left = (size.width - cardW) * 0.5f
                val top = (size.height - cardH) * 0.5f
                val cardR = dpPx(18f)

                if (abs(miniClipW - cardW) > 0.5f || abs(miniClipH - cardH) > 0.5f) {
                    miniClipW = cardW
                    miniClipH = cardH
                    miniCardClip.reset()
                    miniCardClip.addRoundRect(RoundRect(Rect(left, top, left + cardW, top + cardH), CornerRadius(cardR)))
                }

                // Soft cobalt radial halo breathing behind the mini calendar
                val haloRadius = cardW * (0.58f + 0.14f * st.tilesProgress)
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to primary.copy(alpha = if (dark) 0.24f else 0.14f),
                        0.65f to primary.copy(alpha = if (dark) 0.08f else 0.04f),
                        1.0f to Color.Transparent,
                        center = Offset(size.width * 0.5f, size.height * 0.5f),
                        radius = haloRadius,
                    ),
                    radius = haloRadius,
                    center = Offset(size.width * 0.5f, size.height * 0.5f),
                )

                // Celebratory expanding ring on final beat
                if (st.celebrationRingProgress > 0.01f) {
                    val rp = st.celebrationRingProgress
                    val ringAlpha = (1f - rp) * 0.65f
                    val pad = dpPx(26f) * rp
                    drawRoundRect(
                        color = lerp(primary, successInk, rp).copy(alpha = ringAlpha),
                        topLeft = Offset(left - pad, top - pad),
                        size = Size(cardW + pad * 2f, cardH + pad * 2f),
                        cornerRadius = CornerRadius(cardR + pad * 0.5f),
                        style = Stroke(dpPx(2.4f) * (1f - 0.5f * rp)),
                    )
                }

                // Mini Calendar Surface
                drawRoundRect(
                    color = surface,
                    topLeft = Offset(left, top),
                    size = Size(cardW, cardH),
                    cornerRadius = CornerRadius(cardR),
                )

                // Weekend columns sweeping in during Beat 1 — clipped cleanly to rounded card (ZERO double-alpha seam!)
                val cellW = cardW / 7f
                val headerH = dpPx(30f)
                val gridTop = top + headerH
                val rowH = (cardH - headerH - dpPx(8f)) / 2f
                if (st.styleChipsReveal > 0.01f) {
                    val wkH = cardH * (0.25f + 0.75f * st.styleChipsReveal)
                    val wkColor = weekendCol.copy(alpha = weekendCol.alpha * st.styleChipsReveal)
                    drawContext.canvas.save()
                    drawContext.canvas.clipPath(miniCardClip)
                    if (weekStartMonday) {
                        drawRect(wkColor, Offset(left + 5f * cellW, top), Size(2f * cellW, wkH))
                    } else {
                        drawRect(wkColor, Offset(left, top), Size(cellW, wkH))
                        drawRect(wkColor, Offset(left + 6f * cellW, top), Size(cellW, wkH))
                    }
                    drawContext.canvas.restore()
                }

                // Mini Calendar Header Bar (weekday letters matching user's week start)
                if (st.headerReveal > 0.01f) {
                    val ha = st.headerReveal
                    paint.typeface = Typeface.DEFAULT_BOLD
                    paint.textSize = dpPx(9.2f)
                    for (c in 0 until 7) {
                        val isWk = if (weekStartMonday) c >= 5 else (c == 0 || c == 6)
                        paint.color = (if (isWk) brandInk else textSecondary).copy(alpha = ha).toArgb()
                        val cx = left + c * cellW + cellW * 0.5f
                        val cy = top + headerH * 0.56f
                        drawContext.canvas.nativeCanvas.drawText(
                            weekLetters[c],
                            cx,
                            cy - (paint.ascent() + paint.descent()) * 0.5f,
                            paint,
                        )
                    }
                }

                // 14 Miniature Authentic Shift Tiles flying in from outside into their REAL weekday slots
                // (respecting Lun–Dom vs Dom–Sab so working shifts sit on Mon–Fri and rest on Sat/Sun!)
                val tp = st.tilesProgress
                val tileW = cellW - dpPx(6f)
                val tileH = dpPx(26f)
                val tileR = CornerRadius(dpPx(6f))
                val weekdayShiftOrder = intArrayOf(0, 0, 1, 1, 2, 3, 3, 0, 1, 1, 2, 3, 4, 3)
                for (slot in 0 until 14) {
                    val col = slot % 7
                    val row = slot / 7
                    val monBasedCol = if (weekStartMonday) col else Math.floorMod(col - 1, 7)
                    val patternIdx = weekdayShiftOrder[row * 7 + monBasedCol]
                    val start = slot * 0.048f
                    val end = (start + 0.34f).coerceAtMost(1f)
                    val localT = smoothRange(tp, start, end)
                    if (localT <= 0.005f) continue
                    val away = 1f - localT
                    val angle = slot * 0.72f - 1.2f
                    val dx = cos(angle) * dpPx(72f) * away
                    val dy = (if (row == 0) -dpPx(48f) else dpPx(56f)) * away
                    val sc = 0.65f + 0.35f * localT + 0.08f * sin(localT * PI.toFloat())
                    val rot = (if (slot % 2 == 0) -12f else 12f) * away
                    val tAlpha = smoothRange(localT, 0.0f, 0.55f)

                    val tx = left + col * cellW + dpPx(3f)
                    val ty = gridTop + row * rowH + (rowH - tileH) * 0.5f
                    val tone = previewTones[patternIdx % previewTones.size]
                    val code = previewCodes[patternIdx % previewCodes.size]

                    val pivX = tx + tileW * 0.5f
                    val pivY = ty + tileH * 0.5f
                    drawContext.canvas.save()
                    drawContext.canvas.translate(pivX + dx, pivY + dy)
                    if (rot != 0f) drawContext.canvas.rotate(rot)
                    drawContext.canvas.scale(sc, sc)
                    drawContext.canvas.translate(-pivX, -pivY)

                    drawRoundRect(
                        color = tone.codeFill.copy(alpha = tAlpha),
                        topLeft = Offset(tx, ty),
                        size = Size(tileW, tileH),
                        cornerRadius = tileR,
                    )
                    drawRoundRect(
                        color = tone.accent.copy(alpha = tAlpha),
                        topLeft = Offset(tx + dpPx(2f), ty + dpPx(4.5f)),
                        size = Size(dpPx(1.8f), tileH - dpPx(9f)),
                        cornerRadius = CornerRadius(dpPx(1f)),
                    )
                    paint.typeface = Typeface.DEFAULT_BOLD
                    paint.textSize = dpPx(8.6f)
                    paint.color = tone.codeInk.copy(alpha = tAlpha).toArgb()
                    drawContext.canvas.nativeCanvas.drawText(
                        code,
                        pivX,
                        pivY - (paint.ascent() + paint.descent()) * 0.5f,
                        paint,
                    )
                    drawContext.canvas.restore()
                }

                // Crisp Card Border
                drawRoundRect(
                    color = lerp(borderCol.copy(alpha = 0.55f), primary.copy(alpha = 0.65f), st.celebrationRingProgress),
                    topLeft = Offset(left, top),
                    size = Size(cardW, cardH),
                    cornerRadius = CornerRadius(cardR),
                    style = Stroke(dpPx(1.2f)),
                )
            }

            // 3 Personalized Style Chips flying cleanly in from left, bottom, right
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf(
                    Triple(themeLabel, -36f, 0f),
                    Triple(weekLabel, 0f, 22f),
                    Triple(timeLabel, 36f, 0f),
                ).forEachIndexed { idx, (label, fromX, fromY) ->
                    Box(
                        modifier = Modifier
                            .graphicsLayer {
                                val st = evaluateSetupLaunchChoreography(progressProvider())
                                val t = smoothRange(st.styleChipsReveal, idx * 0.14f, (idx * 0.14f + 0.72f).coerceAtMost(1f))
                                alpha = t
                                translationX = fromX * density * (1f - t)
                                translationY = fromY * density * (1f - t)
                                val s = 0.85f + 0.15f * t
                                scaleX = s; scaleY = s
                            }
                            .clip(RoundedCornerShape(50))
                            .background(ObsidianSurface)
                            .border(1.dp, borderCol.copy(alpha = 0.45f), RoundedCornerShape(50))
                            .padding(horizontal = 11.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = label,
                            color = textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                }
            }

            // 3 Dynamic Live Checklist Items ticking off smoothly
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ObsidianSurface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SetupLaunchChecklistRow(
                        label = "Profilo «$safeWorkName»",
                        done = check1Done,
                        successFill = successFill,
                        successInk = successInk,
                        surfaceCont = surfaceCont,
                    )
                    SetupLaunchChecklistRow(
                        label = "Aspetto $themeLabel · $weekLabel · $timeLabel",
                        done = check2Done,
                        successFill = successFill,
                        successInk = successInk,
                        surfaceCont = surfaceCont,
                    )
                    SetupLaunchChecklistRow(
                        label = if (models.isNotEmpty()) {
                            "${models.size} ${if (models.size == 1) "modello pronto" else "modelli pronti"} sul calendario"
                        } else {
                            "Calendario e strumenti pronti"
                        },
                        done = check3Done,
                        successFill = successFill,
                        successInk = successInk,
                        surfaceCont = surfaceCont,
                    )
                }
            }

            // Continuous GPU Expressive Progress Ribbon
            Canvas(
                modifier = Modifier
                    .fillMaxWidth(0.76f)
                    .height(5.dp),
            ) {
                val frac = evaluateSetupLaunchChoreography(progressProvider()).progressBarFraction
                val r = CornerRadius(size.height * 0.5f)
                drawRoundRect(color = surfaceCont, size = size, cornerRadius = r)
                val fillW = (size.width * frac).coerceAtLeast(size.height)
                drawRoundRect(
                    color = lerp(primary, successInk, smoothRange(frac, 0.78f, 1f)),
                    size = Size(fillW.coerceAtMost(size.width), size.height),
                    cornerRadius = r,
                )
            }
        }
    }
}

@Composable
private fun SetupLaunchChecklistRow(
    label: String,
    done: Boolean,
    successFill: Color,
    successInk: Color,
    surfaceCont: Color,
) {
    val checkMotion = rememberIconMotion()
    val popScale = remember { Animatable(1f) }
    LaunchedEffect(done) {
        if (done) {
            checkMotion.trigger(520)
            popScale.snapTo(0.84f)
            popScale.animateTo(1f, spring(dampingRatio = 0.56f, stiffness = 460f))
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .graphicsLayer {
                    val s = popScale.value
                    scaleX = s; scaleY = s
                }
                .clip(CircleShape)
                .background(if (done) successFill else surfaceCont),
            contentAlignment = Alignment.Center,
        ) {
            if (done) {
                SiteIconMotion("check", null, Modifier.size(12.dp), successInk, checkMotion.progress)
            } else {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(TextSecondary.copy(alpha = 0.4f)),
                )
            }
        }
        Text(
            text = label,
            color = if (done) TextPrimary else TextSecondary,
            fontSize = 12.5.sp,
            fontWeight = if (done) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
