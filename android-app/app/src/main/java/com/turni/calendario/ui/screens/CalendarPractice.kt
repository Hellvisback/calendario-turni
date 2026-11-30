@file:OptIn(androidx.compose.animation.ExperimentalAnimationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.turni.calendario.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.turni.calendario.model.*
import com.turni.calendario.repository.*
import com.turni.calendario.ui.components.*
import com.turni.calendario.ui.theme.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class PracticeLesson(
    val title: String,
    val instruction: String,
    val mode: CalendarEditMode = CalendarEditMode.REPLACE,
    val tool: String? = null
)

private val practiceLessons = listOf(
    PracticeLesson("Cambia un turno", "Scegli un modello nella barra, poi tocca il giorno da modificare."),
    PracticeLesson("Cambia più giorni", "Tieni premuto sul primo giorno, poi tocca l’ultimo (anche a ritroso)."),
    PracticeLesson("Aggiungi più turni", "In Più turni aggiungi senza sostituire. Tieni premuto per un intervallo.", CalendarEditMode.ADD),
    PracticeLesson("Reperibilità", "Attiva la campanella nella barra e tocca il giorno per segnare la reperibilità."),
    PracticeLesson("Ripeti una rotazione", "Scegli Rotazione, poi tocca il giorno iniziale e quello finale.", CalendarEditMode.ROTATION),
    PracticeLesson("Gomma e Annulla", "Cancella un turno con la gomma, poi tocca Annulla per recuperarlo.")
)

/** The production calendar canvas and toolbar, supplied only with local rehearsal data. */
@Composable
internal fun GesturePractice(
    showGuide: Boolean = true,
    interactive: Boolean = showGuide,
    compactPreview: Boolean = false,
    animationsEnabled: Boolean = true,
    requireEditUnlock: Boolean = false,
    weekStartMondayOverride: Boolean? = null,
    timeFormat24hOverride: Boolean? = null,
    calendarAlphaProvider: (() -> Float)? = null,
    closeEditRequestKey: Int = 0,
    onEditModeChanged: (Boolean) -> Unit = {},
    onCalendarBoundsInParent: (topPx: Float, heightPx: Float) -> Unit = { _, _ -> },
    onTutorialCompleted: () -> Unit = {}
) {
    val work = ShiftRepository.activeWorkProfileId
    val models = ShiftRepository.shiftDefinitions.filter { it.workProfileId == work }.ifEmpty { starterShiftDefinitions(work) }
    val defs = models.associateBy { it.id }
    val modelIds = models.map { it.id }
    val modelNames = remember(models) { models.associate { it.id to it.name } }
    val cycle = remember(modelIds) { ShiftRotation("practice", "Sequenza di prova", 4, List(4) { modelIds[it % modelIds.size] }) }
    val today = remember { LocalDate.now() }
    val monday = weekStartMondayOverride ?: ShiftRepository.appPreferences.weekStartMonday
    val timeFormat24h = timeFormat24hOverride ?: ShiftRepository.appPreferences.timeFormat24h
    val dates = remember(today, monday) { calendarPracticeDates(today, monday) }
    val firstDate = dates.first()
    val initial = remember(modelIds, dates, today, requireEditUnlock) {
        if (requireEditUnlock) initialCalendarPracticeForStage(modelIds, dates, today)
        else initialCalendarPractice(modelIds)
    }
    var state by remember(modelIds, dates, requireEditUnlock) { mutableStateOf(initial) }
    var history by remember(modelIds, dates, requireEditUnlock) { mutableStateOf(listOf<CalendarPracticeState>()) }
    var completedLessons by remember(modelIds) { mutableStateOf(emptySet<Int>()) }
    var editing by rememberSaveable(requireEditUnlock, interactive) { mutableStateOf(interactive && !requireEditUnlock) }
    var isTransitioningEdit by remember { mutableStateOf(false) }
    val editChromeAnim = remember { Animatable(if (editing) 1f else 0f) }
    val editChromeMounted by remember { derivedStateOf { editing || editChromeAnim.value > 0.005f } }
    var unlockHint by remember { mutableStateOf("") }
    val classicEditProgress = animateFloatAsState(if (editing) 1f else 0f, spring(.92f, 240f), label = "practiceEditProgress")
    val dynamicHatchProgress = remember(editChromeAnim) {
        derivedStateOf { evaluatePracticeEditChrome(editChromeAnim.value).hatchReveal }
    }
    val editProgress: State<Float> = if (requireEditUnlock) dynamicHatchProgress else classicEditProgress
    var editSession by remember { mutableStateOf(0L) }
    var mode by remember { mutableStateOf(CalendarEditMode.REPLACE) }
    var brush by remember(modelIds) { mutableStateOf(modelIds.first()) }
    var tool by remember { mutableStateOf<String?>(null) }
    var anchor by remember { mutableStateOf<Int?>(null) }
    var eraseChoice by remember { mutableStateOf<Int?>(null) }
    var lesson by remember { mutableStateOf(0) }
    var subStep by remember { mutableStateOf(0) }
    var message by remember { mutableStateOf("") }
    var isSuccessBanner by remember { mutableStateOf(false) }
    var isAdvancing by remember { mutableStateOf(false) }
    var idleHintActive by remember { mutableStateOf(false) }
    var showCompletionDialog by remember { mutableStateOf(false) }
    var advanceJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val accessibility = LocalAccessibilityManager.current
    val densityObj = LocalDensity.current
    val fontScale = densityObj.fontScale
    val largeFont = fontScale > 1.3f

    fun triggerAnimatedEditUnlock() {
        if (isTransitioningEdit || editing) return
        runCatching { haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
        unlockHint = ""
        if (!requireEditUnlock) {
            editing = true
            onEditModeChanged(true)
            editSession++
            scope.launch { editChromeAnim.snapTo(1f) }
            return
        }
        isTransitioningEdit = true
        editing = true
        onEditModeChanged(true)
        editSession++
        message = ""
        isSuccessBanner = false
        scope.launch {
            try {
                // Linear 840ms master clock: every element applies its own cubic smoothRange
                // so hatch stripes, side rails, top coach, toolbar, icons, and shift brushes
                // arrive from different offscreen edges at a deliberate, clearly legible rhythm!
                editChromeAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = 840,
                        easing = LinearEasing,
                    ),
                )
            } finally {
                withContext(NonCancellable) {
                    editChromeAnim.snapTo(if (editing) 1f else 0f)
                    isTransitioningEdit = false
                }
            }
        }
    }

    fun triggerAnimatedEditClose() {
        if (isAdvancing || isTransitioningEdit || !editing) return
        runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
        anchor = null
        eraseChoice = null
        message = ""
        isSuccessBanner = false
        unlockHint = ""
        if (!requireEditUnlock) {
            editing = false
            onEditModeChanged(false)
            scope.launch { editChromeAnim.snapTo(0f) }
            return
        }
        isTransitioningEdit = true
        editing = false
        scope.launch {
            try {
                // Every edit bar, side rail, and calendar hatch smoothly flies back out in unison!
                editChromeAnim.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 440, easing = LinearEasing),
                )
            } finally {
                withContext(NonCancellable) {
                    if (!editing) {
                        editChromeAnim.snapTo(0f)
                        onEditModeChanged(false)
                    }
                    isTransitioningEdit = false
                }
            }
        }
    }

    LaunchedEffect(closeEditRequestKey) {
        if (closeEditRequestKey > 0 && editing && !isTransitioningEdit) {
            triggerAnimatedEditClose()
        }
    }

    val preferredEraseDay = remember(state) {
        if (state.days.getOrNull(2)?.isNotEmpty() == true || 2 in state.bells) 2
        else state.days.indexOfFirst { it.isNotEmpty() }.takeIf { it >= 0 } ?: 2
    }

    val coach = remember(lesson, subStep, mode, tool, brush, anchor, modelIds, modelNames, dates, cycle.id, history.size, preferredEraseDay) {
        evaluatePracticeCoach(
            lesson = lesson,
            subStep = subStep,
            mode = mode,
            tool = tool,
            brush = brush,
            anchor = anchor,
            modelIds = modelIds,
            modelNames = modelNames,
            dates = dates,
            rotationId = cycle.id,
            canUndo = history.isNotEmpty(),
            preferredEraseDay = preferredEraseDay
        )
    }

    // Idle timer: if the user stays still for 2.2s on a step, activate prominent beacon hint
    LaunchedEffect(lesson, coach.subStepIndex, mode, tool, brush, anchor, isAdvancing, editing, animationsEnabled) {
        idleHintActive = false
        if (animationsEnabled && showGuide && editing && !isAdvancing) {
            delay(2200L)
            idleHintActive = true
        }
    }

    // Zero-recomposition pulse states: NEVER read `.value` in GesturePractice's composition body!
    // Paused during edit-open transition & completion dialog so background invalidations never steal frames.
    val shouldAnimatePulse = animationsEnabled && showGuide && !isAdvancing && !isTransitioningEdit && !showCompletionDialog && (editing || requireEditUnlock)
    val zeroFloatState = remember { mutableFloatStateOf(0f) }
    val pulseState: State<Float>
    val waveState: State<Float>
    if (shouldAnimatePulse) {
        val infiniteTransition = rememberInfiniteTransition(label = "practiceCoachPulse")
        pulseState = infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = if (idleHintActive) 560 else 820, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "practicePulseFloat"
        )
        waveState = infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1280, easing = LinearOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "practiceLongPressWave"
        )
    } else {
        pulseState = zeroFloatState
        waveState = zeroFloatState
    }
    val pulseProvider: () -> Float = remember(pulseState) { { pulseState.value } }
    val waveProvider: () -> Float = remember(waveState) { { waveState.value } }

    val feedbackTimeout = accessibility?.calculateRecommendedTimeoutMillis(3800L, containsText = true) ?: 3800L
    LaunchedEffect(message, isAdvancing, feedbackTimeout) {
        if (message.isNotEmpty() && !isAdvancing) {
            delay(feedbackTimeout)
            message = ""
            isSuccessBanner = false
        }
    }

    var paintRequest by remember { mutableStateOf<CalendarPaintRequest?>(null) }
    var paintSequence by remember { mutableStateOf(0L) }

    val initialExtraDotsIndex = remember(dates, today, requireEditUnlock) {
        if (requireEditUnlock) computeStageCellIndices(dates, today).extraDotsIndex else -1
    }
    val preview = remember(state, initial, dates, models, cycle, timeFormat24h, initialExtraDotsIndex) {
        val assignments = state.days.flatMapIndexed { day, values ->
            val keepStageDotOrder = day == initialExtraDotsIndex && values == initial.days.getOrNull(day)
            values.mapIndexed { position, id ->
                AssignedShift(
                    id = "practice-$day-$position",
                    date = dates[day],
                    shiftDefId = id,
                    customStartTime = if (keepStageDotOrder && position > 0) "23:5${(7 + position).coerceAtMost(9)}" else null,
                    overtimeHours = if (position == 0 && day in state.overtime) 1f else 0f,
                    isTrasferta = position == 0 && day in state.travel,
                )
            }
        }
        val extrasMap = buildMap<LocalDate, DayExtraInfo> {
            for (day in state.notes + state.tags) {
                if (day in dates.indices) {
                    val d = dates[day]
                    put(
                        d,
                        DayExtraInfo(
                            date = d,
                            notes = if (day in state.notes) "Nota di prova" else "",
                            tagIds = if (day in state.tags) listOf("practice-tag") else emptyList(),
                        ),
                    )
                }
            }
        }
        val holidaysMap = state.holidays
            .filter { it in dates.indices }
            .associate { dates[it] to "Festività" }
        CalendarGridPreview(
            days = dates.map { CalendarDayInfo(it, true) },
            definitions = models,
            assignments = assignments,
            onCallDates = state.bells.map { dates[it] }.toSet(),
            extras = extrasMap,
            rotations = listOf(cycle),
            timeFormat24h = timeFormat24h,
            holidays = holidaysMap,
        )
    }

    fun change(next: CalendarPracticeState) {
        history = (history + state).takeLast(20)
        state = next
    }

    fun prepareLesson(next: Int) {
        advanceJob?.cancel()
        isAdvancing = false
        isSuccessBanner = false
        idleHintActive = false
        paintRequest = null
        editSession++
        lesson = next.coerceIn(0, practiceLessons.lastIndex)
        subStep = 0
        anchor = null
        eraseChoice = null
        message = ""
        when (lesson) {
            0 -> {
                mode = CalendarEditMode.REPLACE
                tool = null
                brush = modelIds.first()
            }
            1 -> {
                mode = CalendarEditMode.REPLACE
                tool = null
                val currentDay3 = state.days.getOrNull(3)?.firstOrNull()
                brush = modelIds.firstOrNull { it != currentDay3 } ?: modelIds.first()
            }
            2 -> {
                // Start in REPLACE so the user interactively taps "Più turni" as Step 1!
                mode = CalendarEditMode.REPLACE
                tool = null
                val currentDay4 = state.days.getOrNull(4)?.firstOrNull()
                brush = modelIds.firstOrNull { it != currentDay4 } ?: modelIds.first()
            }
            3 -> {
                // Start with tool = null so the user interactively taps the Bell icon as Step 1!
                mode = CalendarEditMode.REPLACE
                tool = null
            }
            4 -> {
                // Start in REPLACE so the user interactively taps "Rotazione" as Step 1!
                mode = CalendarEditMode.REPLACE
                tool = null
            }
            5 -> {
                // Start with tool = null so the user interactively taps the Eraser icon as Step 1!
                mode = CalendarEditMode.REPLACE
                tool = null
            }
        }
        if (!editing) {
            editing = true
        }
    }

    fun celebrateAndAdvance(completedIdx: Int, successMsg: String) {
        runCatching { haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
        completedLessons = completedLessons + completedIdx
        isSuccessBanner = true
        message = successMsg
        if (!showGuide) return
        advanceJob?.cancel()
        isAdvancing = true
        advanceJob = scope.launch {
            delay(800L)
            isAdvancing = false
            isSuccessBanner = false
            val nextUninitialized = (0..practiceLessons.lastIndex).firstOrNull {
                val candidate = (completedIdx + 1 + it) % practiceLessons.size
                candidate !in completedLessons
            }
            if (completedLessons.size == practiceLessons.size) {
                isSuccessBanner = true
                message = "Perfetto! Hai finito il tutorial"
                showCompletionDialog = true
            } else if (completedIdx < practiceLessons.lastIndex) {
                prepareLesson(completedIdx + 1)
            } else if (nextUninitialized != null) {
                prepareLesson(nextUninitialized)
            } else {
                isSuccessBanner = true
                message = "Perfetto! Hai finito il tutorial"
                showCompletionDialog = true
            }
        }
    }

    fun resetPractice() {
        advanceJob?.cancel()
        isAdvancing = false
        isSuccessBanner = false
        showCompletionDialog = false
        state = initial
        history = emptyList()
        completedLessons = emptySet()
        anchor = null
        eraseChoice = null
        prepareLesson(0)
        message = "Esempio ripristinato: ripartiamo dal primo passo."
    }

    fun apply(index: Int) {
        if (index !in state.days.indices || !interactive || !editing || isAdvancing) return
        runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }

        // Lesson 1 Step 0 requires a long-press; guide gently on single tap
        if (showGuide && lesson == 1 && anchor == null && tool == null && mode == CalendarEditMode.REPLACE) {
            isSuccessBanner = false
            idleHintActive = true
            message = "Quasi! Tieni il dito premuto sul giorno ${dates[coach.target.dayIndex ?: index].dayOfMonth} finché non si apre l’intervallo."
            return
        }

        // Guard against tapping a day before picking the required toolbar button in Lessons 2..5
        if (showGuide && lesson == 2 && mode != CalendarEditMode.ADD) {
            isSuccessBanner = false
            idleHintActive = true
            message = "Prima tocca «Più turni» che lampeggia nella barra sotto il calendario."
            return
        }
        if (showGuide && lesson == 3 && tool != "bell") {
            isSuccessBanner = false
            idleHintActive = true
            message = "Prima tocca la campanella (Reperibilità) che lampeggia in alto nella barra."
            return
        }
        if (showGuide && lesson == 4 && mode != CalendarEditMode.ROTATION) {
            isSuccessBanner = false
            idleHintActive = true
            message = "Prima tocca «Rotazione» che lampeggia a destra nella barra modalità."
            return
        }
        if (showGuide && lesson == 5 && tool != "eraser") {
            if (subStep >= 2 && history.isNotEmpty()) {
                isSuccessBanner = false
                idleHintActive = true
                message = "Ora tocca il tasto Annulla (freccia indietro) che lampeggia in alto per recuperare!"
            } else {
                isSuccessBanner = false
                idleHintActive = true
                message = "Prima tocca l’icona della Gomma che lampeggia in alto nella barra."
            }
            return
        }

        if (tool == "bell") {
            val first = anchor
            if (first != null) {
                val (nextState, enabled) = applyBellPracticeRange(state, first, index)
                change(nextState)
                anchor = null
                eraseChoice = null
                paintRequest = null
                val count = kotlin.math.abs(index - first) + 1
                if (lesson == 3) {
                    celebrateAndAdvance(3, "Reperibilità applicata su $count giorni!")
                } else {
                    completedLessons = completedLessons + 3
                    isSuccessBanner = true
                    message = if (enabled) "Reperibilità applicata su $count giorni!" else "Reperibilità rimossa su $count giorni."
                }
            } else {
                val enabled = index !in state.bells
                change(state.copy(bells = if (enabled) state.bells + index else state.bells - index))
                if (lesson == 3) {
                    celebrateAndAdvance(3, "Reperibilità ${if (enabled) "attivata" else "aggiornata"} sul giorno ${dates[index].dayOfMonth}!")
                } else {
                    completedLessons = completedLessons + 3
                    isSuccessBanner = true
                    message = if (enabled) "Reperibilità attivata sul giorno ${dates[index].dayOfMonth}." else "Reperibilità rimossa."
                }
            }
            return
        }

        if (mode == CalendarEditMode.ROTATION && tool != "eraser" && (anchor == null || index < anchor!!)) {
            anchor = index
            subStep = 2
            isSuccessBanner = true
            message = "Ottimo! Inizio rotazione sul giorno ${dates[index].dayOfMonth}: ora tocca il giorno finale lampeggiante."
            return
        }

        if (lesson == 1 && anchor != null && index == anchor) {
            isSuccessBanner = false
            idleHintActive = true
            message = "Hai toccato lo stesso giorno di partenza! Tocca un giorno diverso (es. ${dates[coach.target.dayIndex ?: 6].dayOfMonth}) per chiudere l’intervallo."
            return
        }

        if (lesson == 2 && anchor != null && index == anchor) {
            isSuccessBanner = false
            idleHintActive = true
            message = "Tocca un giorno diverso dal ${dates[anchor!!].dayOfMonth} per aggiungere i turni a tutto l’intervallo."
            return
        }

        if (tool == "eraser" && anchor == null && state.days[index].size > 1 && lesson != 5) {
            eraseChoice = index
            isSuccessBanner = false
            message = "Scegli quale turno eliminare dal giorno ${dates[index].dayOfMonth}."
            return
        }

        val first = anchor ?: index
        val erased = tool == "eraser"
        val nextState = applyCalendarPractice(state, first, index, brush, mode, erased, cycle.daySequence)
        if (lesson == 5 && erased && nextState == state) {
            anchor = null
            isSuccessBanner = false
            idleHintActive = true
            message = "Il giorno ${dates[index].dayOfMonth} è già vuoto! Tocca un giorno con un turno (es. ${dates[preferredEraseDay].dayOfMonth})."
            return
        }
        change(nextState)
        paintSequence++
        paintRequest = if (!erased && mode == CalendarEditMode.ROTATION && cycle.daySequence.isNotEmpty()) {
            val perDate = (first..index).associate { i ->
                dates[i] to cycle.daySequence[(i - first) % cycle.daySequence.size]
            }
            CalendarPaintRequest(dates[first], cycle.daySequence.first(), paintSequence, dates[index], perDate)
        } else {
            CalendarPaintRequest(dates[first], if (erased) "" else brush, paintSequence, dates[index])
        }
        anchor = null
        eraseChoice = null
        val count = kotlin.math.abs(index - first) + 1

        when {
            lesson == 0 && !erased && mode == CalendarEditMode.REPLACE -> {
                if (subStep == 0 && brush == modelIds.first() && modelIds.size > 1) {
                    val targetName = modelNames[recommendedPracticeBrushId(modelIds)] ?: "Pomeriggio"
                    subStep = 0
                    isSuccessBanner = false
                    idleHintActive = true
                    message = "Hai cambiato il giorno! Ora prova a toccare prima $targetName che lampeggia nella barra e poi un giorno."
                } else {
                    celebrateAndAdvance(0, "Benissimo! Hai inserito ${defs[brush]?.name ?: "il turno"} sul giorno ${dates[index].dayOfMonth}. Ora proviamo su più giorni!")
                }
            }
            lesson == 1 && !erased && count > 1 -> {
                celebrateAndAdvance(1, "Grande! Hai aggiornato $count giorni in un colpo solo. Passiamo a Più turni!")
            }
            lesson == 2 && !erased && mode == CalendarEditMode.ADD -> {
                if (subStep <= 1 && count == 1) {
                    subStep = 2
                    isSuccessBanner = true
                    message = "2° turno aggiunto sul ${dates[index].dayOfMonth}! Vedi il pallino sotto? Tocca ancora per un 3° turno!"
                } else {
                    val msg = if (count > 1) {
                        "Perfetto! Turno aggiunto su $count giorni insieme. I pallini (• •) indicano i turni extra. Passiamo alla Reperibilità!"
                    } else {
                        "Ecco i pallini (• •)! I turni extra restano leggibili senza comprimere i riquadri (nel mese intero ne vedi 2 impilati). Passiamo alla Reperibilità!"
                    }
                    celebrateAndAdvance(2, msg)
                }
            }
            lesson == 4 && !erased && mode == CalendarEditMode.ROTATION -> {
                celebrateAndAdvance(4, "Fantastico! Rotazione applicata su $count giorni. Ultimo passo: Gomma e Annulla!")
            }
            lesson == 5 && erased -> {
                subStep = 2
                isSuccessBanner = true
                message = if (count > 1) {
                    "$count giorni eliminati! Ora tocca Annulla in alto."
                } else {
                    "Giorno ${dates[index].dayOfMonth} eliminato! Ora tocca Annulla in alto."
                }
            }
            else -> {
                val achieved = completedLessonForAction(mode, tool, count)
                completedLessons = completedLessons + achieved
                isSuccessBanner = true
                message = if (erased) {
                    "${if (count == 1) "Giorno liberato" else "$count giorni liberati"}. Tocca Annulla per recuperare."
                } else if (count > 1) {
                    "$count giorni aggiornati con un’unica azione."
                } else {
                    "Turno ${if (mode == CalendarEditMode.ADD) "aggiunto" else "cambiato"} sul giorno ${dates[index].dayOfMonth}."
                }
            }
        }
    }

    val brandCol = ObsidianPrimary
    val brandInkCol = BrandInk
    val surfContainerCol = ObsidianSurfaceContainer

    @Composable
    fun PracticeLessonTopHeader(compact: Boolean, modifier: Modifier = Modifier) {
        val palette = currentTurniPalette
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(ObsidianPrimarySubtle)
                        .padding(horizontal = 7.dp, vertical = 1.5.dp)
                ) {
                    Text(
                        text = "Lezione ${lesson + 1}/${practiceLessons.size}",
                        color = BrandInk,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        softWrap = false
                    )
                }
                Text(
                    text = practiceLessons[lesson].title,
                    color = TextPrimary,
                    fontSize = if (compact) 13.5.sp else 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (compact && showGuide && editing && coach.target.dayIndex != null && lesson !in completedLessons) {
                    val targetDayNum = dates.getOrNull(coach.target.dayIndex)?.dayOfMonth ?: 1
                    val isLongPress = coach.target.action == PracticeTargetAction.LONG_PRESS
                    val gestureLabel = if (isLongPress) "Premi sul $targetDayNum" else "Tocca il $targetDayNum"
                    PracticeGestureHintPill(
                        label = gestureLabel,
                        pulseProvider = pulseProvider,
                        surfaceContainer = surfContainerCol,
                        primary = brandCol,
                        brandInk = brandInkCol,
                        onPrimary = OnBrand,
                        emphasized = isLongPress || idleHintActive,
                    )
                } else if (lesson in completedLessons) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(palette.success.fill))
                            .padding(horizontal = 7.dp, vertical = 1.5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        SiteIcon("check", "Completata", Modifier.size(11.dp), Color(palette.success.ink))
                        Text("Fatto", color = Color(palette.success.ink), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    Text(
                        text = "${completedLessons.size}/${practiceLessons.size}",
                        color = TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        softWrap = false
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                practiceLessons.forEachIndexed { idx, item ->
                    val active = idx == lesson
                    val done = idx in completedLessons
                    val segmentColorState = animateColorAsState(
                        when {
                            active -> ObsidianPrimary
                            done -> Color(palette.success.ink)
                            else -> ObsidianSurfaceContainer
                        },
                        tween(180),
                        label = "lessonSegmentColor"
                    )
                    Box(
                        Modifier
                            .weight(1f)
                            .height(if (compact) 7.dp else 18.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .clickable(enabled = editing && !isTransitioningEdit) { prepareLesson(idx) }
                            .semantics {
                                contentDescription = "${idx + 1}: ${item.title}" + if (done) ", provata" else ""
                                selected = active
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(if (active) 4.5.dp else 3.5.dp)
                                .drawBehind {
                                    drawRoundRect(
                                        color = segmentColorState.value,
                                        cornerRadius = CornerRadius(3.dp.toPx()),
                                    )
                                }
                        )
                    }
                }
            }
            InteractiveCoachBanner(
                coach = coach,
                feedbackMessage = message,
                isSuccess = isSuccessBanner,
                isAdvancing = isAdvancing,
                idleHintActive = idleHintActive,
                pulseProvider = pulseProvider,
                largeFont = largeFont,
                compact = compact,
            )
        }
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (showGuide) {
            if (requireEditUnlock) {
                // FIXED-HEIGHT TOP SLOT: calendar top Y NEVER shifts by even 0.1px on Edit Open/Close,
                // while comfortably fitting 2 full coach lines with zero truncation!
                val topSlotHeight = if (largeFont) 156.dp else 118.dp
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(topSlotHeight),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(if (editing) 0f else 1f)
                            .graphicsLayer {
                                val chrome = evaluatePracticeEditChrome(editChromeAnim.value)
                                val dockVis = if (editing || calendarAlphaProvider == null) 1f else calendarAlphaProvider().coerceIn(0f, 1f)
                                alpha = chrome.unlockBarAlpha * dockVis
                                translationY = -chrome.unlockBarOffsetYFraction * 32f * density
                                val s = 0.96f + 0.04f * chrome.unlockBarAlpha
                                scaleX = s
                                scaleY = s
                            }
                            .then(if (editing) Modifier.clearAndSetSemantics {} else Modifier),
                    ) {
                        PracticeEditUnlockBanner(
                            hintMessage = unlockHint,
                            pulseProvider = pulseProvider,
                        )
                    }
                    PracticeLessonTopHeader(
                        compact = true,
                        modifier = Modifier
                            .zIndex(if (editing) 1f else 0f)
                            .graphicsLayer {
                                val chrome = evaluatePracticeEditChrome(editChromeAnim.value)
                                alpha = chrome.topBannerAlpha
                                translationY = chrome.topBannerOffsetYFraction * 62f * density
                                val s = 0.95f + 0.05f * chrome.topBannerAlpha
                                scaleX = s
                                scaleY = s
                            }
                            .then(if (!editing) Modifier.clearAndSetSemantics {} else Modifier),
                    )
                }
            } else if (editChromeMounted) {
                PracticeLessonTopHeader(compact = false)
            }
        }

        // ANCHORED CALENDAR STAGE: stays 100% solid & normal in place while edit chrome & side rails
        // fly in from outside edges on Edit open and fly cleanly back out on Edit close!
        // In dynamic scrollytelling, alpha stays 0 until the traveling stage calendar lands pixel-for-pixel here!
        Box(
            Modifier
                .fillMaxWidth()
                .onPlaced { coords ->
                    onCalendarBoundsInParent(coords.positionInParent().y, coords.size.height.toFloat())
                }
                .graphicsLayer {
                    val a = if (editing || isTransitioningEdit || calendarAlphaProvider == null) {
                        1f
                    } else {
                        calendarAlphaProvider().coerceIn(0f, 1f)
                    }
                    alpha = if (a > 0.995f) 1f else if (a < 0.005f) 0f else a
                },
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(CalendarSurface)
                    .border(1.dp, ObsidianBorder.copy(alpha = 0.50f), RoundedCornerShape(18.dp))
                    .then(
                        if (!editing && requireEditUnlock && !isTransitioningEdit) {
                            Modifier.clickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null,
                            ) {
                                runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                                unlockHint = "Prima tocca il pulsante «Modifica turni» (matita) qui sotto!"
                            }
                        } else Modifier
                    )
                    .padding(if (requireEditUnlock) 0.dp else 4.dp),
            ) {
                if (!requireEditUnlock) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${firstDate.format(DateTimeFormatter.ofPattern("d MMM", Locale.ITALIAN))} — ${dates.last().format(DateTimeFormatter.ofPattern("d MMM", Locale.ITALIAN))}",
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                        if (showGuide && editing && coach.target.dayIndex != null) {
                            val targetDayNum = dates.getOrNull(coach.target.dayIndex)?.dayOfMonth ?: 1
                            val gestureLabel = if (coach.target.action == PracticeTargetAction.LONG_PRESS) {
                                "Tieni premuto sul giorno $targetDayNum"
                            } else {
                                "Tocca il giorno $targetDayNum"
                            }
                            PracticeGestureHintPill(
                                label = gestureLabel,
                                pulseProvider = pulseProvider,
                                surfaceContainer = surfContainerCol,
                                primary = brandCol,
                                brandInk = brandInkCol,
                            )
                        }
                    }
                }
                val clampedScale = fontScale.coerceIn(1f, 1.20f)
                val headerRowHeight = if (requireEditUnlock) (22f * clampedScale).dp else 24.dp
                val gridHeight = if (requireEditUnlock) {
                    // Exact 158dp (+22dp header = 180dp total, 1:1 with PinnedRealTurniSyncStage across all fontScales!)
                    // Gives 79dp/row so full 12dp +1h, TR, and +1h|TR bands render crisply in both Normal & Edit modes.
                    (158f * clampedScale).dp
                } else {
                    animateDpAsState(
                        when {
                            largeFont -> (176.dp * (fontScale / 1.3f)).coerceIn(184.dp, 224.dp)
                            editing -> 144.dp
                            compactPreview -> 162.dp
                            else -> 184.dp
                        },
                        spring(.92f, 240f),
                        label = "practiceGridHeight"
                    ).value
                }
                val practiceHeaderSurface = CalendarSurface
                val practiceHeaderWeekend = CalendarWeekend
                val practiceDarkTheme = TurniThemeState.dark
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(headerRowHeight)
                        .drawBehind {
                            drawRect(practiceHeaderSurface)
                            val cellW = size.width / 7f
                            dates.take(7).forEachIndexed { col, date ->
                                if (date.dayOfWeek.value >= 6) {
                                    drawRect(practiceHeaderWeekend, Offset(col * cellW, 0f), Size(cellW, size.height))
                                }
                            }
                            drawCalendarEditHatch(
                                editReveal = editProgress.value,
                                dark = practiceDarkTheme,
                                brand = brandCol,
                                totalHeight = size.height + gridHeight.toPx(),
                                yOffset = 0f,
                                animatedSweep = requireEditUnlock,
                            )
                        }
                ) {
                    dates.take(7).forEach { date ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = date.format(DateTimeFormatter.ofPattern("EEEEE", Locale.ITALIAN)).uppercase(Locale.ITALIAN),
                                color = if (date.dayOfWeek.value >= 6) BrandInk else TextSecondary,
                                fontSize = 10.5.sp,
                                lineHeight = 12.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().height(gridHeight)) {
                    NativeMonthGrid(
                        month = YearMonth.from(firstDate), selection = null, editing = editing,
                        mode = if (anchor != null && (tool == "eraser" || tool == "bell" || mode != CalendarEditMode.ROTATION)) CalendarEditMode.RANGE else mode,
                        brush = when (tool) { "eraser" -> "eraser"; "bell" -> "bell"; else -> brush }, rotationId = cycle.id,
                        anchor = anchor?.let { dates[it] }, rangeEnd = null,
                        modifier = Modifier.fillMaxSize().then(if (!editing) Modifier.clearAndSetSemantics { contentDescription = "Anteprima del calendario con turni, riposi e ferie" } else Modifier),
                        paintRequest = paintRequest, animate = interactive,
                        editSession = editSession, editProgress = editProgress,
                        onPaintConsumed = { paintRequest = null },
                        onClick = { val idx = dates.indexOf(it); if (idx >= 0) apply(idx) },
                        onPreview = {},
                        longPressEnabled = editing && (tool == "eraser" || tool == "bell" || mode != CalendarEditMode.ROTATION),
                        onLongClick = { date ->
                            if (isAdvancing) return@NativeMonthGrid
                            val idx = dates.indexOf(date)
                            if (idx >= 0) {
                                if (showGuide) {
                                    when {
                                        lesson == 0 && subStep == 0 -> {
                                            isSuccessBanner = false
                                            idleHintActive = true
                                            message = "Prima tocca il turno lampeggiante nella barra in basso."
                                            return@NativeMonthGrid
                                        }
                                        lesson == 2 && mode != CalendarEditMode.ADD -> {
                                            isSuccessBanner = false
                                            idleHintActive = true
                                            message = "Prima tocca «Più turni» che lampeggia nella barra modalità."
                                            return@NativeMonthGrid
                                        }
                                        lesson == 3 && tool != "bell" -> {
                                            isSuccessBanner = false
                                            idleHintActive = true
                                            message = "Prima tocca la campanella (Reperibilità) in alto nella barra."
                                            return@NativeMonthGrid
                                        }
                                        lesson == 4 && mode != CalendarEditMode.ROTATION -> {
                                            isSuccessBanner = false
                                            idleHintActive = true
                                            message = "Prima tocca «Rotazione» che lampeggia nella barra modalità."
                                            return@NativeMonthGrid
                                        }
                                        lesson == 5 && tool != "eraser" -> {
                                            isSuccessBanner = false
                                            idleHintActive = true
                                            message = if (subStep >= 2 && history.isNotEmpty()) "Ora tocca Annulla in alto nella barra per recuperare il turno!" else "Prima tocca l’icona della Gomma in alto nella barra."
                                            return@NativeMonthGrid
                                        }
                                    }
                                }
                                runCatching { haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                                anchor = idx
                                eraseChoice = null
                                when {
                                    tool == "bell" -> {
                                        lesson = 3
                                        subStep = 1
                                        isSuccessBanner = true
                                        message = "Inizio reperibilità · tocca la fine"
                                    }
                                    tool == "eraser" -> {
                                        lesson = 5
                                        subStep = 1
                                        isSuccessBanner = true
                                        val endIdx = if (idx <= 4) 5 else (idx - 2).coerceAtLeast(0)
                                        message = "Inizio gomma sul ${date.dayOfMonth}: tocca il giorno ${dates[endIdx].dayOfMonth}."
                                    }
                                    mode == CalendarEditMode.ADD -> {
                                        lesson = 2
                                        subStep = 2
                                        isSuccessBanner = true
                                        val endIdx = if (idx == 6) 4 else 6
                                        message = "Inizio intervallo in Più turni sul ${date.dayOfMonth}: ora tocca il giorno ${dates[endIdx].dayOfMonth}."
                                    }
                                    else -> {
                                        lesson = 1
                                        subStep = 1
                                        isSuccessBanner = true
                                        val endIdx = if (idx == 6) 4 else 6
                                        message = "Perfetto! Inizio fissato sul giorno ${date.dayOfMonth}: ora tocca il giorno ${dates[endIdx].dayOfMonth} che lampeggia."
                                    }
                                }
                            }
                        },
                        previewData = preview, editingBottomInset = 0.dp,
                        hatchAnimatedSweep = requireEditUnlock,
                        keepExtrasInEditMode = requireEditUnlock,
                        hatchHeaderOffset = headerRowHeight,
                    )
                    if (showGuide && editing && !isAdvancing && coach.target.dayIndex != null) {
                        PracticeGridTargetOverlay(
                            targetDayIndex = coach.target.dayIndex,
                            action = coach.target.action,
                            pulseProvider = pulseProvider,
                            longPressWaveProvider = waveProvider,
                            idleHintActive = idleHintActive,
                            gridHeight = gridHeight
                        )
                    }
                }
            }
            // Side edit-mode chrome rails + cobalt focus border always mounted (0 draw ops when closed!)
            // Flies in from OUTSIDE left/right screen edges on Edit open and flies back out symmetrically!
            PracticeSideEditChromeOverlay(
                chromeProgressProvider = { editChromeAnim.value },
                primary = brandCol,
                brandInk = brandInkCol,
                modifier = Modifier.matchParentSize(),
            )
        }

        @Composable
        fun PracticeEditFooter(modifier: Modifier = Modifier) {
            val prevMotion = rememberIconMotion()
            val resetMotion = rememberIconMotion()
            val skipMotion = rememberIconMotion()
            if (!largeFont) {
                Row(
                    modifier
                        .fillMaxWidth()
                        .height(32.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (lesson > 0) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .dynamicPressClickable(enabled = editing && !isTransitioningEdit, pressScale = 0.93f) {
                                    prevMotion.trigger(440)
                                    prepareLesson(lesson - 1)
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            SiteIconMotion("chevron-left", null, Modifier.size(12.dp), TextSecondary, prevMotion.progress)
                            Text("Precedente", color = TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                        }
                    } else {
                        Text("Guida interattiva", color = TextSecondary, fontSize = 11.sp, modifier = Modifier.padding(start = 4.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    if (interactive) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .dynamicPressClickable(enabled = editing && !isTransitioningEdit, pressScale = 0.93f) {
                                    resetMotion.trigger(520)
                                    resetPractice()
                                }
                                .padding(horizontal = 7.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            SiteIconMotion("undo", null, Modifier.size(12.dp), TextSecondary, resetMotion.progress)
                            Text("Ripristina", color = TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                        }
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(ObsidianPrimarySubtle)
                            .dynamicPressClickable(enabled = editing && !isTransitioningEdit, pressScale = 0.93f) {
                                skipMotion.trigger(440)
                                prepareLesson(if (lesson < practiceLessons.lastIndex) lesson + 1 else 0)
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = if (lesson < practiceLessons.lastIndex) "Salta passo" else "Rivedi da capo",
                            color = BrandInk,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                        SiteIconMotion("chevron-right", null, Modifier.size(12.dp), BrandInk, skipMotion.progress)
                    }
                }
            } else {
                Column(
                    modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (lesson > 0) TextButton(onClick = { if (editing && !isTransitioningEdit) prepareLesson(lesson - 1) }) { Text("Precedente", color = TextSecondary) }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { if (editing && !isTransitioningEdit) prepareLesson(if (lesson < practiceLessons.lastIndex) lesson + 1 else 0) }) {
                            Text(if (lesson < practiceLessons.lastIndex) "Salta passo" else "Rivedi da capo", color = BrandInk, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (interactive) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("Guida interattiva", color = TextSecondary, fontSize = 11.sp, modifier = Modifier.weight(1f))
                            TextButton(onClick = { if (editing && !isTransitioningEdit) resetPractice() }) { Text("Ripristina", color = BrandInk, fontSize = 12.sp) }
                        }
                    }
                }
            }
        }

        @Composable
        fun PracticeToolbarContent() {
            NativeEditToolbar(
                mode = mode,
                brush = brush,
                rotationId = cycle.id,
                tool = tool,
                highlightTarget = if (showGuide && editing && !isAdvancing) coach.target else null,
                highlightPulseProvider = pulseProvider,
                entranceProvider = if (requireEditUnlock) ({ editChromeAnim.value }) else null,
                interactionEnabled = editing && !isTransitioningEdit,
                onTool = { clickedTool ->
                    if (!editing || isTransitioningEdit || isAdvancing) return@NativeEditToolbar
                    runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                    val nextTool = if (tool == clickedTool) null else clickedTool
                    tool = nextTool
                    anchor = null
                    eraseChoice = null
                    when {
                        nextTool == "bell" -> {
                            lesson = 3
                            subStep = 1
                            isSuccessBanner = true
                            message = "Campanella attiva! Tocca il giorno ${dates[5].dayOfMonth} o tieni premuto per più giorni."
                        }
                        nextTool == "eraser" -> {
                            lesson = 5
                            subStep = if (subStep >= 2 && history.isNotEmpty()) 2 else 1
                            isSuccessBanner = true
                            message = if (subStep >= 2) {
                                "Gomma attiva! Oppure tocca Annulla in alto per recuperare la modifica precedente."
                            } else {
                                "Gomma attiva! Tieni premuto sul giorno ${dates[preferredEraseDay].dayOfMonth} per un intervallo (o tocca un giorno)."
                            }
                        }
                        else -> {
                            if (lesson == 3 || (lesson == 5 && subStep <= 1)) subStep = 0
                            isSuccessBanner = false
                            message = if (clickedTool == "bell") "Reperibilità chiusa." else "Gomma chiusa."
                        }
                    }
                },
                onMode = { nextMode ->
                    if (!editing || isTransitioningEdit || isAdvancing) return@NativeEditToolbar
                    runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                    mode = nextMode
                    tool = null
                    anchor = null
                    eraseChoice = null
                    when (nextMode) {
                        CalendarEditMode.ADD -> {
                            lesson = 2
                            subStep = 1
                            isSuccessBanner = true
                            message = "Modalità «Più turni» attiva! Tocca il giorno ${dates[4].dayOfMonth} per aggiungere un 2° turno senza sostituire."
                        }
                        CalendarEditMode.ROTATION -> {
                            lesson = 4
                            subStep = 1
                            isSuccessBanner = true
                            message = "Rotazione attiva! Tocca il giorno ${dates[7].dayOfMonth} per fissare l’inizio."
                        }
                        else -> {
                            if (lesson != 1) lesson = 0
                            subStep = if (lesson == 0 && subStep >= 1 && brush != modelIds.first()) 1 else 0
                            isSuccessBanner = false
                            message = ""
                        }
                    }
                },
                onBrush = { pickedBrush ->
                    if (!editing || isTransitioningEdit || isAdvancing) return@NativeEditToolbar
                    runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                    brush = pickedBrush
                    tool = null
                    if (lesson != 1 && !(lesson == 2 && mode == CalendarEditMode.ADD)) {
                        anchor = null
                    }
                    val pickedName = defs[pickedBrush]?.name.orEmpty()
                    when {
                        lesson == 0 -> {
                            subStep = 1
                            isSuccessBanner = true
                            message = "Ottimo, hai scelto $pickedName! Ora tocca il giorno ${dates[1].dayOfMonth} che lampeggia sul calendario."
                        }
                        lesson == 2 && mode == CalendarEditMode.ADD -> {
                            isSuccessBanner = true
                            message = "$pickedName pronto: tocca il giorno ${dates[4].dayOfMonth} per aggiungerlo senza sostituire."
                        }
                        else -> {
                            isSuccessBanner = false
                            message = "$pickedName selezionato: tocca il giorno evidenziato sul calendario."
                        }
                    }
                },
                onRotation = {
                    if (!editing || isTransitioningEdit || isAdvancing) return@NativeEditToolbar
                    anchor = null
                    if (lesson == 4) subStep = 1
                    isSuccessBanner = true
                    message = "Sequenza pronta! Tocca il giorno ${dates[7].dayOfMonth} lampeggiante per iniziare la rotazione."
                },
                onUndo = {
                    if (!editing || isTransitioningEdit || isAdvancing) return@NativeEditToolbar
                    if (history.isNotEmpty()) {
                        state = history.last()
                        history = history.dropLast(1)
                        anchor = null
                        eraseChoice = null
                        paintRequest = null
                        editSession++
                        if (lesson == 5 && subStep >= 2) {
                            runCatching { haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                            completedLessons = completedLessons + 5
                            isSuccessBanner = true
                            message = "Perfetto! Hai finito il tutorial"
                            if (showGuide) {
                                advanceJob?.cancel()
                                isAdvancing = true
                                advanceJob = scope.launch {
                                    delay(420L)
                                    isAdvancing = false
                                    showCompletionDialog = true
                                }
                            }
                        } else if (lesson == 5) {
                            isSuccessBanner = true
                            message = "Modifica annullata. Ora prova la gomma: tocca Gomma e poi un giorno."
                        } else {
                            completedLessons = completedLessons + 5
                            isSuccessBanner = true
                            message = "Ultima modifica annullata con successo."
                        }
                    } else {
                        isSuccessBanner = false
                        idleHintActive = true
                        message = "Prima cancella o modifica un giorno sul calendario, poi premi Annulla per recuperarlo."
                    }
                },
                onClose = {
                    if (!editing || isTransitioningEdit) return@NativeEditToolbar
                    triggerAnimatedEditClose()
                },
                catalogOverride = models,
                rotationsOverride = listOf(cycle)
            )
        }

        if (requireEditUnlock && interactive) {
            // PRE-MOUNTED FIXED-HEIGHT BOTTOM SLOT:
            // Zero mount/unmount jank, zero layout jump, and full symmetrical fly-in/fly-out from outside!
            val bottomSlotHeight = if (largeFont) 264.dp else 214.dp
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(bottomSlotHeight),
                contentAlignment = Alignment.TopCenter,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(if (editing) 0f else 1f)
                        .graphicsLayer {
                            val chrome = evaluatePracticeEditChrome(editChromeAnim.value)
                            alpha = chrome.unlockBarAlpha
                            translationY = chrome.unlockBarOffsetYFraction * 62f * density
                            val s = 0.94f + 0.06f * chrome.unlockBarAlpha
                            scaleX = s
                            scaleY = s
                        }
                        .then(if (editing) Modifier.clearAndSetSemantics {} else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    PracticeEditUnlockBar(
                        pulseProvider = pulseProvider,
                        morphing = isTransitioningEdit || editing,
                        onTapEdit = ::triggerAnimatedEditUnlock,
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .zIndex(if (editing) 1f else 0f)
                        .graphicsLayer {
                            val chrome = evaluatePracticeEditChrome(editChromeAnim.value)
                            alpha = chrome.toolbarAlpha
                            translationY = chrome.toolbarOffsetYFraction * 204f * density
                            scaleX = chrome.toolbarScale
                            scaleY = chrome.toolbarScale
                        }
                        .then(if (!editing) Modifier.clearAndSetSemantics {} else Modifier),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    PracticeToolbarContent()
                    if (showGuide) {
                        PracticeEditFooter(
                            modifier = Modifier.graphicsLayer {
                                alpha = evaluatePracticeEditChrome(editChromeAnim.value).footerAlpha
                            },
                        )
                    }
                }
            }
        } else {
            if (editChromeMounted) {
                PracticeToolbarContent()
            }
            if (interactive && !editChromeMounted) {
                CloudButton("Riapri la matita", "edit", { editing = true; editSession++; message = "" }, secondary = true)
            }
            if (showGuide && editChromeMounted) {
                PracticeEditFooter()
            } else if (!showGuide && interactive && editing) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Le prove non cambiano il calendario", color = TextSecondary, fontSize = 10.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = ::resetPractice) { Text("Ripristina", color = BrandInk, fontSize = 11.sp) }
                }
            }
        }
        eraseChoice?.let { day ->
            CloudCard("Quale turno del ${dates[day].dayOfMonth}?") {
                state.days[day].forEachIndexed { position, id ->
                    CloudButton(defs[id]?.name ?: "Turno", "eraser", {
                        val remaining = state.days[day].filterIndexed { index, _ -> index != position }
                        change(state.copy(days = state.days.mapIndexed { index, shifts -> if (index == day) remaining else shifts }, bells = state.bells - day))
                        completedLessons = completedLessons + 5
                        eraseChoice = null
                        isSuccessBanner = true
                        message = "Eliminato solo il turno scelto."
                    }, secondary = true)
                }
            }
        }
    }

    if (showCompletionDialog) {
        TutorialCompletionDialog(
            onContinue = {
                showCompletionDialog = false
                if (requireEditUnlock && editing) {
                    isTransitioningEdit = true
                    editing = false
                    scope.launch {
                        try {
                            editChromeAnim.animateTo(0f, tween(320, easing = LinearEasing))
                        } finally {
                            withContext(NonCancellable) {
                                editChromeAnim.snapTo(0f)
                                isTransitioningEdit = false
                                onEditModeChanged(false)
                                onTutorialCompleted()
                            }
                        }
                    }
                } else {
                    editing = false
                    isTransitioningEdit = false
                    scope.launch { editChromeAnim.snapTo(0f) }
                    onEditModeChanged(false)
                    onTutorialCompleted()
                }
            },
            onRetry = {
                showCompletionDialog = false
                resetPractice()
            },
            onDismiss = {
                showCompletionDialog = false
            }
        )
    }
}

@Composable
private fun InteractiveCoachBanner(
    coach: PracticeCoachEvaluation,
    feedbackMessage: String,
    isSuccess: Boolean,
    isAdvancing: Boolean,
    idleHintActive: Boolean,
    pulseProvider: () -> Float,
    largeFont: Boolean,
    compact: Boolean = false,
) {
    val palette = currentTurniPalette
    val activeText = when {
        feedbackMessage.isNotEmpty() -> feedbackMessage
        idleHintActive -> coach.hintInstruction
        else -> coach.instruction
    }
    val successFill = Color(palette.success.fill)
    val successInk = Color(palette.success.ink)
    val surfaceHigh = ObsidianSurfaceHigh
    val primary = ObsidianPrimary
    val brandInk = BrandInk
    val accentInk = if (isSuccess) successInk else brandInk
    val badgeIcon = when {
        isSuccess -> "check"
        coach.target.action == PracticeTargetAction.LONG_PRESS -> "clock"
        coach.target.tool == "bell" -> "bell"
        coach.target.tool == "eraser" -> "eraser"
        coach.target.tool == "undo" -> "undo"
        coach.target.mode == CalendarEditMode.ROTATION -> "rotation"
        coach.target.mode == CalendarEditMode.ADD -> "layers"
        else -> "edit"
    }
    val badgeMotion = rememberIconMotion()
    LaunchedEffect(badgeIcon, isSuccess) { badgeMotion.trigger(560) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(15.dp))
            .drawBehind {
                val p = if (isSuccess) 0f else pulseProvider()
                val r = CornerRadius(15.dp.toPx())
                val fill = when {
                    isSuccess -> successFill
                    idleHintActive -> lerp(surfaceHigh, primary, 0.16f + 0.12f * p)
                    else -> surfaceHigh
                }
                val stroke = when {
                    isSuccess -> successInk.copy(alpha = 0.55f)
                    idleHintActive -> brandInk.copy(alpha = 0.45f + 0.50f * p)
                    else -> brandInk.copy(alpha = 0.22f + 0.25f * p)
                }
                drawRoundRect(color = fill, cornerRadius = r)
                drawRoundRect(color = stroke, cornerRadius = r, style = Stroke(1.5.dp.toPx()))
            }
            .padding(horizontal = 10.dp, vertical = if (compact) 4.5.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 1.5.dp else 3.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        val s = if (!isSuccess) 1f + 0.08f * pulseProvider() else 1f
                        scaleX = s; scaleY = s
                    }
                    .size(if (compact) 21.dp else 24.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (isSuccess) successInk.copy(alpha = 0.16f) else primary.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                SiteIconMotion(badgeIcon, null, Modifier.size(if (compact) 12.5.dp else 14.dp), accentInk, badgeMotion.progress)
            }
            Text(
                text = when {
                    isAdvancing -> "Completato! Passo successivo in arrivo…"
                    isSuccess -> "Ottimo! Continua con il prossimo passo"
                    idleHintActive -> "Suggerimento · ${coach.subStepTitle}"
                    else -> coach.subStepTitle
                },
                color = accentInk,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            // Sub-step dots
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                repeat(coach.totalSubSteps) { idx ->
                    val reached = isAdvancing || idx < coach.subStepIndex
                    val current = !isAdvancing && idx == coach.subStepIndex
                    Box(
                        Modifier
                            .size(width = if (current) 14.dp else 6.dp, height = 6.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    reached -> successInk
                                    current -> accentInk
                                    else -> ObsidianSurfaceContainer
                                }
                            )
                    )
                }
            }
        }
        AnimatedContent(
            targetState = activeText to isSuccess,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(130)) },
            label = "coachInstructionText"
        ) { (text, successState) ->
            Text(
                text = text,
                color = if (successState) successInk else TextPrimary,
                fontSize = if (compact) 11.8.sp else 12.5.sp,
                lineHeight = if (compact) 15.5.sp else 17.5.sp,
                fontWeight = if (successState || idleHintActive) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = if (largeFont) 6 else if (compact) 2 else 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
    }
}

@Composable
private fun PracticeGridTargetOverlay(
    targetDayIndex: Int,
    action: PracticeTargetAction,
    pulseProvider: () -> Float,
    longPressWaveProvider: () -> Float,
    idleHintActive: Boolean,
    gridHeight: Dp
) {
    val safeIndex = targetDayIndex.coerceIn(0, 13)
    val col = safeIndex % 7
    val row = safeIndex / 7
    val accent = BrandInk
    val primary = ObsidianPrimary
    val cornerRadii = remember(safeIndex) {
        computePracticeTargetCornerRadii(
            dayIndex = safeIndex,
            outerCardRadiusDp = 18f,
            insetDp = 0.85f,
            innerRadiusDp = 8.5f,
        )
    }
    val cellOutlinePath = remember { Path() }
    var cachedOutlineSize by remember { mutableStateOf(Size.Zero) }
    var cachedOutlineIndex by remember { mutableIntStateOf(-1) }

    // Pure perimeter-only target highlight: hugs the outer cell edge concentrically (0.85dp inset)
    // so Note, Tag, Bell, • • dots, shift tiles, and +1h/TR bands stay 100% clear with zero overlap!
    Canvas(Modifier.fillMaxWidth().height(gridHeight)) {
        val pulse = pulseProvider()
        val longPressWave = longPressWaveProvider()
        val w = size.width / 7f
        val h = size.height / 2f
        val left = col * w
        val top = row * h
        val inset = 0.85.dp.toPx()
        val strokeWidth = (if (idleHintActive || action == PracticeTargetAction.LONG_PRESS) 1.75.dp else 1.55.dp).toPx() * (0.92f + 0.14f * pulse)

        if (cachedOutlineSize != size || cachedOutlineIndex != safeIndex) {
            cachedOutlineSize = size
            cachedOutlineIndex = safeIndex
            cellOutlinePath.reset()
            cellOutlinePath.addRoundRect(
                RoundRect(
                    rect = Rect(left + inset, top + inset, left + w - inset, top + h - inset),
                    topLeft = CornerRadius(cornerRadii.topLeftDp.dp.toPx()),
                    topRight = CornerRadius(cornerRadii.topRightDp.dp.toPx()),
                    bottomRight = CornerRadius(cornerRadii.bottomRightDp.dp.toPx()),
                    bottomLeft = CornerRadius(cornerRadii.bottomLeftDp.dp.toPx()),
                ),
            )
        }

        // Translucent glowing fill inside the target cell (keeps shift text & metadata 100% legible)
        drawPath(
            path = cellOutlinePath,
            color = primary.copy(alpha = (if (idleHintActive) 0.11f else 0.06f) + 0.09f * pulse),
        )
        // Crisp pulsing concentric border hugging the outer cell rim (zero inward bleed onto icons!)
        drawPath(
            path = cellOutlinePath,
            color = accent.copy(alpha = 0.64f + 0.36f * pulse),
            style = Stroke(width = strokeWidth),
        )

        // For LONG_PRESS steps, draw translucent expanding hold-ripple stroke rings (no opaque dot over shift text!)
        if (action == PracticeTargetAction.LONG_PRESS) {
            val center = Offset(left + w * 0.5f, top + h * 0.54f)
            val maxR = minOf(w, h) * 0.39f
            val r1 = maxR * (0.36f + 0.64f * longPressWave)
            val wave2 = (longPressWave + 0.5f) % 1f
            val r2 = maxR * (0.36f + 0.64f * wave2)
            drawCircle(
                color = accent.copy(alpha = (1f - longPressWave) * 0.50f),
                radius = r1,
                center = center,
                style = Stroke(width = 1.6.dp.toPx()),
            )
            drawCircle(
                color = accent.copy(alpha = (1f - wave2) * 0.32f),
                radius = r2,
                center = center,
                style = Stroke(width = 1.1.dp.toPx()),
            )
        }
    }
}

@Composable
private fun TutorialCompletionDialog(
    onContinue: () -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = currentTurniPalette
    val density = LocalDensity.current.density
    val entranceAnim = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val checkMotion = rememberIconMotion()
    val continueIconMotion = rememberIconMotion()
    val retryIconMotion = rememberIconMotion()

    // Calm, continuous M3 Expressive organic seal rotation (read strictly inside the 96dp Canvas -> 0 recompositions!)
    val infiniteSeal = rememberInfiniteTransition(label = "m3ExpressiveSealSpin")
    val sealPhaseState = infiniteSeal.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 18000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "m3SealPhase",
    )

    fun finish(action: () -> Unit) {
        if (!closing) {
            closing = true
            scope.launch {
                entranceAnim.animateTo(0f, tween(170, easing = FastOutSlowInEasing))
                action()
            }
        }
    }

    LaunchedEffect(Unit) {
        launch {
            delay(160L)
            checkMotion.trigger(640)
        }
        entranceAnim.animateTo(1f, tween(durationMillis = 620, easing = LinearEasing))
    }

    val successFill = Color(palette.success.fill)
    val successInk = Color(palette.success.ink)
    val primary = ObsidianPrimary
    val primaryContainer = Color(palette.primaryContainer)
    val brandInk = BrandInk
    val surfaceCol = ObsidianSurface
    val surfaceCont = ObsidianSurfaceContainer
    val borderCol = ObsidianBorder
    val onBrand = OnBrand

    // Authentic TurniSync 6 mastered toolbar tools (pure iconography + semantic TurniPalette tones, zero clutter)
    val masteredTools = remember(palette, primary, brandInk) {
        listOf(
            Triple("swap", Color(palette.primaryContainer), brandInk),
            Triple("calendar", Color(palette.overtime.fill), Color(palette.overtime.ink)),
            Triple("layers", Color(palette.tertiaryContainer), Color(palette.tertiary)),
            Triple("bell", Color(palette.onCall.fill), Color(palette.onCall.ink)),
            Triple("rotation", Color(palette.secondaryContainer), Color(palette.secondary)),
            Triple("eraser", Color(palette.success.fill), Color(palette.success.ink)),
        )
    }

    Dialog(
        onDismissRequest = { finish(onDismiss) },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp)
                .navigationBarsPadding(),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = surfaceCol,
                border = BorderStroke(1.dp, borderCol.copy(alpha = 0.65f)),
                tonalElevation = 4.dp,
                shadowElevation = 10.dp,
                modifier = Modifier
                    .widthIn(max = 352.dp)
                    .fillMaxWidth()
                    .graphicsLayer {
                        val st = evaluateTutorialCompletionMotion(entranceAnim.value, 0f)
                        alpha = st.cardAlpha
                        scaleX = st.cardScale
                        scaleY = st.cardScale
                    },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 22.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // Material 3 Expressive Organic Rotating Scallop + Bloom Seal (ReportExpressiveShapes.kt)
                    // Static drawWithCache paths rotated strictly on the GPU via graphicsLayer -> 0 Canvas redraws/frame!
                    Box(
                        modifier = Modifier
                            .size(96.dp)
                            .graphicsLayer {
                                val st = evaluateTutorialCompletionMotion(entranceAnim.value, 0f)
                                scaleX = st.crestScale
                                scaleY = st.crestScale
                                alpha = st.crestAlpha
                            }
                            .dynamicPressClickable(pressScale = 0.92f) { checkMotion.trigger(620) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    rotationZ = sealPhaseState.value * 360f
                                    compositingStrategy = CompositingStrategy.Offscreen
                                }
                                .drawWithCache {
                                    val scallop = reportShapePath("scallop", size.width, size.height)
                                    val strokeW = 1.dp.toPx()
                                    onDrawBehind {
                                        drawPath(path = scallop, color = primaryContainer)
                                        drawPath(
                                            path = scallop,
                                            color = primary.copy(alpha = 0.24f),
                                            style = Stroke(width = strokeW),
                                        )
                                    }
                                },
                        )
                        Box(
                            modifier = Modifier
                                .size(66.dp)
                                .graphicsLayer {
                                    val phase = sealPhaseState.value
                                    rotationZ = -phase * 180f
                                    val breath = 1f + 0.025f * kotlin.math.sin(phase * 4f * kotlin.math.PI.toFloat())
                                    scaleX = breath
                                    scaleY = breath
                                    compositingStrategy = CompositingStrategy.Offscreen
                                }
                                .drawWithCache {
                                    val bloom = reportShapePath("bloom", size.width, size.height)
                                    val strokeW = 1.dp.toPx()
                                    onDrawBehind {
                                        drawPath(path = bloom, color = successFill)
                                        drawPath(
                                            path = bloom,
                                            color = successInk.copy(alpha = 0.26f),
                                            style = Stroke(width = strokeW),
                                        )
                                    }
                                },
                        )

                        // Crisp upright check mark centered on the organic M3 Expressive seal
                        SiteIconMotion("check", null, Modifier.size(30.dp), successInk, checkMotion.progress)
                    }

                    // Clean M3 Expressive Headline + Concise Subtitle
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                val st = evaluateTutorialCompletionMotion(entranceAnim.value, 0f)
                                alpha = st.titleAlpha
                                translationY = st.titleOffsetYFraction * 14f * density
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "Hai finito il tutorial!",
                            color = TextPrimary,
                            fontSize = 21.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.4).sp,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = "Pronto a gestire i tuoi turni in un attimo.",
                            color = TextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                        )
                    }

                    // Authentic TurniSync Tonal Tool Capsule (6 mastered toolbar icons cascading in cleanly)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(surfaceCont)
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        masteredTools.forEachIndexed { idx, (iconName, fillCol, inkCol) ->
                            Box(
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .sizeIn(minWidth = 28.dp, minHeight = 28.dp, maxWidth = 36.dp, maxHeight = 36.dp)
                                    .aspectRatio(1f)
                                    .graphicsLayer {
                                        val st = evaluateTutorialCompletionMotion(entranceAnim.value, 0f)
                                        val r = st.chipsReveal[idx]
                                        alpha = r
                                        val s = 0.72f + 0.28f * r
                                        scaleX = s
                                        scaleY = s
                                        translationY = (1f - r) * 8f * density
                                    }
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(fillCol),
                                contentAlignment = Alignment.Center,
                            ) {
                                SiteIcon(iconName, null, Modifier.size(17.dp), inkCol)
                            }
                        }
                    }

                    // Material 3 Expressive Full-Pill Action Buttons
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp)
                            .graphicsLayer {
                                val st = evaluateTutorialCompletionMotion(entranceAnim.value, 0f)
                                alpha = st.buttonsAlpha
                                translationY = st.buttonsOffsetYFraction * 14f * density
                            },
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(50))
                                .background(primary)
                                .semantics { role = Role.Button }
                                .dynamicPressClickable(enabled = !closing, pressScale = 0.96f) {
                                    continueIconMotion.trigger(520)
                                    finish(onContinue)
                                }
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        ) {
                            Text(
                                text = "Continua",
                                color = onBrand,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                            SiteIconMotion("arrow-right", null, Modifier.size(16.dp), onBrand, continueIconMotion.progress)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .clip(RoundedCornerShape(50))
                                .background(surfaceCont)
                                .semantics { role = Role.Button }
                                .dynamicPressClickable(enabled = !closing, pressScale = 0.96f) {
                                    retryIconMotion.trigger(560)
                                    finish(onRetry)
                                }
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
                        ) {
                            SiteIconMotion("rotate-ccw", null, Modifier.size(15.dp), TextSecondary, retryIconMotion.progress)
                            Text(
                                text = "Riprova",
                                color = TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PracticeGestureHintPill(
    label: String,
    pulseProvider: () -> Float,
    surfaceContainer: Color,
    primary: Color,
    brandInk: Color,
    onPrimary: Color = OnBrand,
    emphasized: Boolean = false,
) {
    val contentInk = if (emphasized) onPrimary else brandInk
    Row(
        modifier = Modifier
            .graphicsLayer {
                val s = 1f + (if (emphasized) 0.055f else 0.04f) * pulseProvider()
                scaleX = s; scaleY = s
            }
            .clip(RoundedCornerShape(50))
            .drawBehind {
                val p = pulseProvider()
                drawRoundRect(
                    color = if (emphasized) {
                        primary.copy(alpha = 0.88f + 0.12f * p)
                    } else {
                        lerp(surfaceContainer, primary, 0.16f + 0.20f * p)
                    },
                    cornerRadius = CornerRadius(size.height * 0.5f),
                )
            }
            .padding(horizontal = 8.dp, vertical = 2.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(contentInk)
        )
        Text(
            text = label,
            color = contentInk,
            fontSize = 10.2.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * Anchored-calendar Edit Mode side rails & glowing focus frame that fly in horizontally from
 * outside the left and right edges when entering Edit Mode, and fly cleanly back out on exit.
 */
@Composable
private fun PracticeSideEditChromeOverlay(
    chromeProgressProvider: () -> Float,
    primary: Color,
    brandInk: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val chrome = evaluatePracticeEditChrome(chromeProgressProvider())
        val focus = chrome.calendarFocus
        val railAlpha = chrome.sideRailsAlpha
        if (focus <= 0.005f && railAlpha <= 0.005f) return@Canvas

        val px = this.density
        val cardR = CornerRadius(18f * px)
        // Subtle cobalt edit-mode perimeter frame blooming around the anchored calendar
        if (focus > 0.005f) {
            drawRoundRect(
                color = primary.copy(alpha = 0.52f * focus),
                topLeft = Offset(0.75f * px, 0.75f * px),
                size = Size(size.width - 1.5f * px, size.height - 1.5f * px),
                cornerRadius = cardR,
                style = Stroke(width = 1.6f * px),
            )
        }

        // Left & Right Edit Mode Chrome Rails flying in from OUTSIDE the screen edges
        // and docking cleanly onto the outer flanks of the calendar card (never covering days)!
        if (railAlpha > 0.005f) {
            val railW = 4.2f * px
            val railH = (size.height * 0.56f).coerceIn(64f * px, 118f * px)
            val railTop = (size.height - railH) * 0.5f
            val railR = CornerRadius(railW * 0.5f)
            val flyDistance = 136f * px

            val leftX = -6.5f * px + chrome.leftRailOffsetXFraction * flyDistance
            val rightX = size.width + 2.3f * px + chrome.rightRailOffsetXFraction * flyDistance

            // Soft outer halo behind left & right rails
            drawRoundRect(
                color = primary.copy(alpha = 0.26f * railAlpha),
                topLeft = Offset(leftX - 2.2f * px, railTop - 4f * px),
                size = Size(railW + 4.4f * px, railH + 8f * px),
                cornerRadius = CornerRadius((railW + 4.4f * px) * 0.5f),
            )
            drawRoundRect(
                color = primary.copy(alpha = 0.26f * railAlpha),
                topLeft = Offset(rightX - 2.2f * px, railTop - 4f * px),
                size = Size(railW + 4.4f * px, railH + 8f * px),
                cornerRadius = CornerRadius((railW + 4.4f * px) * 0.5f),
            )

            // Crisp Cobalt Edit Rails embracing the outer calendar flanks
            drawRoundRect(
                color = brandInk.copy(alpha = 0.94f * railAlpha),
                topLeft = Offset(leftX, railTop),
                size = Size(railW, railH),
                cornerRadius = railR,
            )
            drawRoundRect(
                color = brandInk.copy(alpha = 0.94f * railAlpha),
                topLeft = Offset(rightX, railTop),
                size = Size(railW, railH),
                cornerRadius = railR,
            )

            // Secondary subtle upper/lower side accent ticks that also glide in from outside
            val tickH = 12f * px
            val tickGap = 6f * px
            val tickW = 3f * px
            val leftTickX = leftX + (railW - tickW) * 0.5f
            val rightTickX = rightX + (railW - tickW) * 0.5f
            val tickCol = primary.copy(alpha = 0.65f * railAlpha)
            val tickR = CornerRadius(tickW * 0.5f)
            drawRoundRect(tickCol, Offset(leftTickX, railTop - tickGap - tickH), Size(tickW, tickH), tickR)
            drawRoundRect(tickCol, Offset(leftTickX, railTop + railH + tickGap), Size(tickW, tickH), tickR)
            drawRoundRect(tickCol, Offset(rightTickX, railTop - tickGap - tickH), Size(tickW, tickH), tickR)
            drawRoundRect(tickCol, Offset(rightTickX, railTop + railH + tickGap), Size(tickW, tickH), tickR)
        }
    }
}

@Composable
private fun PracticeEditUnlockBanner(
    hintMessage: String,
    pulseProvider: () -> Float,
) {
    val brandInk = BrandInk
    val iconMotion = rememberIconMotion()
    LaunchedEffect(hintMessage) {
        if (hintMessage.isNotBlank()) iconMotion.trigger(560)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        val s = 1f + 0.06f * pulseProvider()
                        scaleX = s; scaleY = s
                    }
                    .size(20.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(ObsidianPrimarySubtle),
                contentAlignment = Alignment.Center,
            ) {
                SiteIconMotion("edit", null, Modifier.size(12.dp), brandInk, iconMotion.progress)
            }
            Text(
                text = "Prova interattiva · 6 passi",
                color = brandInk,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = hintMessage.ifBlank { "Tocca «Modifica turni» sotto il calendario per aprire la barra e provare dal vivo." },
            color = if (hintMessage.isNotBlank()) brandInk else TextSecondary,
            fontSize = 12.sp,
            lineHeight = 16.5.sp,
            fontWeight = if (hintMessage.isNotBlank()) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

@Composable
private fun PracticeEditUnlockBar(
    pulseProvider: () -> Float,
    morphing: Boolean,
    onTapEdit: () -> Unit,
) {
    val primary = ObsidianPrimary
    val onBrand = OnBrand
    val editIconMotion = rememberIconMotion()

    // Pure, uncluttered single "Modifica turni" button — tapping launches the full multi-directional toolbar entrance!
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    val s = if (morphing) 0.94f else 1f + 0.035f * pulseProvider()
                    scaleX = s; scaleY = s
                }
                .clip(RoundedCornerShape(50))
                .drawBehind {
                    val p = pulseProvider()
                    drawRoundRect(
                        color = primary.copy(alpha = 0.14f + 0.14f * p),
                        cornerRadius = CornerRadius(size.height * 0.5f),
                    )
                }
                .padding(5.dp),
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(primary)
                    .drawBehind {
                        val p = pulseProvider()
                        drawRoundRect(
                            color = onBrand.copy(alpha = 0.24f + 0.30f * p),
                            cornerRadius = CornerRadius(size.height * 0.5f),
                            style = Stroke(1.5.dp.toPx()),
                        )
                    }
                    .semantics { role = Role.Button; contentDescription = "Apri modalità modifica" }
                    .dynamicPressClickable(enabled = !morphing, pressScale = 0.94f) {
                        editIconMotion.trigger(560)
                        onTapEdit()
                    }
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                SiteIconMotion("edit", null, Modifier.size(17.dp), onBrand, editIconMotion.progress)
                Text(
                    text = if (morphing) "Apertura modifica…" else "Modifica turni",
                    color = onBrand,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
    }
}
