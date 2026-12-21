@file:OptIn(androidx.compose.animation.ExperimentalAnimationApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.turni.calendario.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.turni.calendario.model.ShiftDefinition
import com.turni.calendario.model.ShiftRotation
import com.turni.calendario.repository.*
import com.turni.calendario.sync.DriveAutomaticBackup
import com.turni.calendario.sync.GoogleDriveBackupHelper
import com.turni.calendario.ui.components.ActionFeedback
import com.turni.calendario.ui.components.MagicalActionFeedbackHUD
import com.turni.calendario.ui.components.SiteIcon
import com.turni.calendario.ui.components.SiteIconMotion
import com.turni.calendario.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Continuous vertical scrollytelling onboarding inspired by the reference video.
 *
 * Architecture guarantees:
 * - Zero per-frame Compose recompositions while scrolling: `scrollState.value` is read strictly
 *   inside Canvas draw & `graphicsLayer` phases, and `activeChapter` is isolated to tiny leaf
 *   composables so the 5 chapters never recompose mid-scroll.
 * - `GesturePractice` stays mounted with animations paused offscreen -> zero mid-scroll jank,
 *   zero layout collapse jump, and preserved practice progress.
 * - Stage height is measured dynamically so chapter titles never clip at any fontScale, and
 *   IME opening compacts the stage cleanly while keeping chapter anchors rock-stable.
 */
@Composable
internal fun DynamicFirstRunScreen(onSwitchToClassic: () -> Unit) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val layout = rememberTurniLayoutMetrics()
    val isSplitScreen = layout.isTabletLandscape

    val lastStep = FirstRunStore.LAST_STEP
    var finishing by remember { mutableStateOf(false) }
    var showLaunchOverlay by remember { mutableStateOf(false) }
    val launchProgressAnim = remember { Animatable(0f) }
    var page by rememberSaveable { mutableStateOf("") }
    var requestedRotation by remember { mutableStateOf<ShiftRotation?>(null) }
    var name by rememberSaveable { mutableStateOf(ShiftRepository.activeWorkProfile.name) }
    var feedback by remember { mutableStateOf<ActionFeedback?>(null) }
    var dockCaptionLabel by remember { mutableStateOf<String?>(null) }

    // Chapter 3 edit-mode scroll lock & single-calendar measured slot geometry
    var isPracticeEditLocked by remember { mutableStateOf(false) }
    var closeEditRequestKey by remember { mutableIntStateOf(0) }
    var practiceHostTopInCh3Px by remember { mutableFloatStateOf(0f) }
    var practiceCalendarTopInHostPx by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(dockCaptionLabel) {
        if (dockCaptionLabel != null) {
            delay(1800L)
            dockCaptionLabel = null
        }
    }

    val scrollState = rememberScrollState()
    val defaultStagePx = with(density) { 274.dp.roundToPx() }
    var stageHeightPx by remember { mutableIntStateOf(defaultStagePx) }
    val stageHeightDp = with(density) { stageHeightPx.toDp() }

    // Non-State layout anchor arrays: updated strictly in layout phase (never during scroll)
    val chapterTops = remember { FloatArray(5) { idx -> idx * 1400f } }
    val chapterAnchors = remember { FloatArray(5) { idx -> idx * 1400f } }
    var anchorsMeasured by remember { mutableStateOf(false) }

    // Non-State Chapter 3 magnetic scroll detent holder (zero recompositions while scrolling!)
    val detentState = remember { Chapter3DetentState() }
    val pullWindowPx = with(density) { 185.dp.toPx() }
    val rearmMarginPx = with(density) { 120.dp.toPx() }
    val defaultFling = ScrollableDefaults.flingBehavior()
    val decaySpec = rememberSplineBasedDecay<Float>()
    val detentFlingBehavior = remember(scrollState, defaultFling, decaySpec, pullWindowPx) {
        object : FlingBehavior {
            override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
                val anchor3 = chapterAnchors[3].roundToInt().toFloat()
                val currentY = scrollState.value.toFloat()
                if (detentState.hitInCurrentDrag && initialVelocity > 0f) {
                    // User just hit the magnetic stop during drag -> stay crisply at Chapter 3 and disarm!
                    detentState.hitInCurrentDrag = false
                    detentState.armed = false
                    return 0f
                }
                if (initialVelocity > 0f && detentState.armed && anchor3 > 0f && currentY < anchor3) {
                    val predictedEndY = currentY + decaySpec.calculateTargetValue(0f, initialVelocity)
                    val target = computeChapter3DetentTarget(
                        currentY = currentY,
                        predictedEndY = predictedEndY,
                        anchor3 = anchor3,
                        armed = true,
                        pullWindowPx = pullWindowPx,
                    )
                    if (target != null) {
                        detentState.armed = false
                        detentState.hitInCurrentDrag = false
                        runCatching { haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                        var prev = currentY
                        animate(
                            initialValue = currentY,
                            targetValue = target,
                            initialVelocity = initialVelocity.coerceAtMost(2000f),
                            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 340f),
                        ) { value, _ ->
                            val delta = value - prev
                            scrollBy(delta)
                            prev = value
                        }
                        return 0f
                    }
                }
                return with(defaultFling) { performFling(initialVelocity) }
            }
        }
    }
    val detentNestedScroll = remember(scrollState, rearmMarginPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val anchor3 = chapterAnchors[3].roundToInt().toFloat()
                val currentY = scrollState.value.toFloat()
                if (anchor3 <= 0f) return Offset.Zero
                if (shouldRearmChapter3Detent(currentY, anchor3, rearmMarginPx)) {
                    detentState.armed = true
                    detentState.hitInCurrentDrag = false
                }
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                val scrollDownPx = -available.y
                if (scrollDownPx <= 0f) {
                    // Scrolling UP always works freely
                    detentState.hitInCurrentDrag = false
                    return Offset.Zero
                }
                if (detentState.hitInCurrentDrag) {
                    // Hold steady on the magnetic notch until the finger lifts
                    return Offset(0f, available.y)
                }
                if (detentState.armed && currentY < anchor3) {
                    val allowedDown = clampDragForChapter3Detent(currentY, scrollDownPx, anchor3, armed = true)
                    val excessDown = (scrollDownPx - allowedDown).coerceAtLeast(0f)
                    if (excessDown > 0f || currentY + scrollDownPx >= anchor3 - 0.5f) {
                        detentState.hitInCurrentDrag = true
                        runCatching { haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                        return Offset(0f, -excessDown)
                    }
                }
                return Offset.Zero
            }
        }
    }

    fun recomputeAnchors() {
        val effectiveStage = if (isSplitScreen) 0f else stageHeightPx.toFloat()
        val computed = computeScrollChapterAnchors(chapterTops, effectiveStage)
        for (i in 0..4) chapterAnchors[i] = computed[i]
    }

    val progressState = remember(scrollState) {
        derivedStateOf { piecewiseScrollyProgress(scrollState.value.toFloat(), chapterAnchors) }
    }
    val progressProvider: () -> Float = remember(progressState) { { progressState.value } }

    val close: () -> Unit = { page = "" }
    val persistWorkName: () -> Unit = {
        val trimmed = name.trim()
        if (trimmed.isNotEmpty()) {
            name = trimmed
            val current = ShiftRepository.activeWorkProfile
            if (trimmed != current.name) {
                ShiftRepository.updateWorkProfile(current.copy(name = trimmed))
                ShiftRepository.notifyDataChanged()
            }
        }
    }

    fun scrollToChapter(targetRaw: Int) {
        val target = normalizeFirstRunStep(targetRaw)
        focus.clearFocus()
        keyboard?.hide()
        // Explicit button/header navigation bypasses or disarms Chapter 3 detent cleanly
        if (target >= 3) {
            detentState.armed = false
            detentState.hitInCurrentDrag = false
        } else {
            detentState.armed = true
            detentState.hitInCurrentDrag = false
        }
        runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
        if (activeChapterForProgress(progressProvider()) == 1 && target != 1) persistWorkName()
        scope.launch {
            val dist = abs(target - progressProvider()).coerceAtLeast(0.6f)
            val durationMs = (1050f * dist).roundToInt().coerceIn(950, 1750)
            scrollState.animateScrollTo(
                value = chapterAnchors[target].roundToInt(),
                animationSpec = tween(durationMillis = durationMs, easing = FastOutSlowInEasing),
            )
        }
    }

    fun finishWithCelebration(persistLocalWorkName: Boolean = true) {
        if (!finishing && !showLaunchOverlay) scope.launch {
            finishing = true
            showLaunchOverlay = true
            focus.clearFocus()
            keyboard?.hide()
            runCatching { haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
            try {
                launchProgressAnim.snapTo(0f)
                val saveJob = async {
                    if (persistLocalWorkName) persistWorkName()
                    LocalDatabaseStore.awaitCurrentSave()
                }
                val hapticJob = launch {
                    delay(420L)
                    runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                    delay(760L)
                    runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                    delay(560L)
                    runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                    delay(460L)
                    runCatching { haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                }
                launchProgressAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 2650, easing = LinearEasing),
                )
                hapticJob.cancel()
                saveJob.await()
                FirstRunStore.complete(context)
            } catch (_: TimeoutCancellationException) {
                showLaunchOverlay = false
                name = ShiftRepository.activeWorkProfile.name
                page = ""
                feedback = ActionFeedback("Salvataggio locale non completato: riprova tra poco", true)
            } catch (e: CancellationException) {
                showLaunchOverlay = false
                throw e
            } catch (_: Exception) {
                showLaunchOverlay = false
                name = ShiftRepository.activeWorkProfile.name
                page = ""
                feedback = ActionFeedback("Salvataggio locale non completato: riprova tra poco", true)
            } finally {
                finishing = false
            }
        }
    }

    // Isolated side-effect handler for Back navigation, step restore, detent settle, and auto-persisting workName
    ScrollyStepSyncAndBackHandler(
        progressProvider = progressProvider,
        scrollState = scrollState,
        chapterAnchors = chapterAnchors,
        anchorsMeasured = anchorsMeasured,
        detentState = detentState,
        rearmMarginPx = rearmMarginPx,
        lastStep = lastStep,
        page = page,
        finishing = finishing,
        isPracticeEditLocked = isPracticeEditLocked,
        onClosePage = close,
        onRequestClosePracticeEdit = { closeEditRequestKey++ },
        onScrollToChapter = ::scrollToChapter,
        onLeaveWorkChapter = persistWorkName,
    )

    BackHandler(enabled = showLaunchOverlay) {
        // Prevent interrupting local DB persistence during the brief final launch animation
    }

    Box(modifier = Modifier.fillMaxSize()) {
    AnimatedContent(
        targetState = page,
        transitionSpec = {
            (fadeIn(spring(stiffness = 420f)) + slideInHorizontally(spring(0.95f, 420f)) { it / 16 }) togetherWith
                fadeOut(tween(120)) using null
        },
        label = "scrollySubpage",
    ) { destination ->
        when (destination) {
            "restore" -> CloudBackupScreen(
                onDismiss = close,
                restoreOnly = true,
                onRestored = {
                    name = ShiftRepository.activeWorkProfile.name
                    page = ""
                    finishWithCelebration(persistLocalWorkName = false)
                },
                accountEntry = true,
            )
            "models" -> TurniModelsScreen(
                onDismiss = { name = ShiftRepository.activeWorkProfile.name; close() },
                initialTab = if (requestedRotation != null) 2 else 0,
                initialEditingRotation = requestedRotation,
                onClearInitialRotation = { requestedRotation = null },
            )
            "ai" -> GeminiShiftImportScreen(onDismiss = close, onNavigateToTurni = { requestedRotation = it; page = "models" })
            "work" -> WorkProfileEditorScreen(
                ShiftRepository.activeWorkProfile,
                false,
                close,
                { profile ->
                    ShiftRepository.updateWorkProfile(profile)
                    ShiftRepository.notifyDataChanged()
                    name = profile.name
                    close()
                },
            )
            "holidays" -> HolidaysSettingsScreen(onDismiss = close)
            "oncall" -> ReperibilitaSettingsScreen(onDismiss = close)
            "rules" -> StatisticsRulesScreen(onDismiss = close)
            "alarms" -> SmartAlarmsSettingsScreen(onDismiss = close)
            "labels" -> DayTagsSettingsScreen(onDismiss = close)
            "backup" -> CloudBackupScreen(onDismiss = { name = ShiftRepository.activeWorkProfile.name; close() })
            "google" -> GoogleCalendarSyncScreen(onDismiss = close)
            else -> {
                val activeWorkId = ShiftRepository.activeWorkProfileId
                val activeWork = ShiftRepository.activeWorkProfile
                val profileModels = ShiftRepository.shiftDefinitions.filter { it.workProfileId == activeWorkId }
                val profileRotationsCount = ShiftRepository.rotations.count { it.workProfileId == activeWorkId }
                val starters = missingStarterShiftDefinitions(activeWorkId, ShiftRepository.shiftDefinitions)
                val imeVisible = WindowInsets.ime.getBottom(density) > 0
                val compactStagePx = with(density) { 64.dp.roundToPx() }
                val brandLogoMotion = rememberIconMotion()
                val classicSwapMotion = rememberIconMotion()

                LaunchedEffect(Unit) {
                    delay(240L)
                    brandLogoMotion.trigger(640)
                }

                // When keyboard opens on Chapter 1 (Lavoro), smoothly bring "Il tuo lavoro" directly below the compact bar
                LaunchedEffect(imeVisible) {
                    if (imeVisible) {
                        val p = progressProvider()
                        if (p in 0.4f..1.6f) {
                            val targetY = if (isSplitScreen) {
                                chapterTops[1].roundToInt().coerceAtLeast(0)
                            } else {
                                (chapterTops[1] - compactStagePx).roundToInt().coerceAtLeast(0)
                            }
                            scrollState.animateScrollTo(targetY, tween(240, easing = FastOutSlowInEasing))
                        }
                    }
                }

                val largeFont = density.fontScale > 1.25f

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ObsidianBackground)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .imePadding(),
                ) {
                    // Clean Compact Top Bar + GPU-driven continuous progress line
                    Column(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .then(
                                if (isSplitScreen) {
                                    Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 10.dp)
                                } else {
                                    Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
                                },
                            ),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 30.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(ObsidianPrimarySubtle)
                                    .dynamicPressClickable(pressScale = 0.88f) {
                                        brandLogoMotion.trigger(620)
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                SiteIconMotion("calendar", null, Modifier.size(14.dp), BrandInk, brandLogoMotion.progress)
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "TurniSync",
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Row(
                                modifier = Modifier
                                    .graphicsLayer { alpha = if (isPracticeEditLocked) 0.42f else 1f }
                                    .clip(RoundedCornerShape(50))
                                    .background(ObsidianSurface)
                                    .border(1.dp, ObsidianBorder.copy(alpha = 0.5f), RoundedCornerShape(50))
                                    .dynamicPressClickable(enabled = !finishing && !isPracticeEditLocked, pressScale = 0.93f) {
                                        classicSwapMotion.trigger(520)
                                        persistWorkName()
                                        onSwitchToClassic()
                                    }
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                SiteIconMotion("swap", null, Modifier.size(11.dp), TextSecondary, classicSwapMotion.progress)
                                Text("Classica", color = TextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                        }

                        ScrollyProgressHeader(
                            progressProvider = progressProvider,
                            locked = isPracticeEditLocked,
                            onJumpTo = {
                                if (!isPracticeEditLocked) {
                                    brandLogoMotion.trigger(520)
                                    scrollToChapter(it)
                                }
                            },
                        )
                    }

                    // Main Scrollytelling Viewport
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        // Lock non-IME viewport height so opening the keyboard never shifts chapterAnchors!
                        var stableViewportHeight by remember { mutableStateOf(maxHeight) }
                        if (!imeVisible && maxHeight > 0.dp && maxHeight != stableViewportHeight) {
                            stableViewportHeight = maxHeight
                        }
                        val minChapterBodyHeight = if (isSplitScreen) {
                            stableViewportHeight.coerceAtLeast(360.dp)
                        } else {
                            (stableViewportHeight - stageHeightDp).coerceAtLeast(300.dp)
                        }
                        val extraViewportDp = (stableViewportHeight - 640.dp).coerceIn(0.dp, 160.dp)
                        val sheetTopPad = 16.dp + extraViewportDp * 0.14f
                        val sheetBottomPad = 14.dp + extraViewportDp * 0.08f
                        val sheetItemGap = 8.dp + extraViewportDp * 0.03f

                        val scrollChaptersTrack: @Composable (Modifier) -> Unit = { trackModifier ->
                        // LAYER 1 (Continuous Scroll Track): Magnetic stop at Chapter 3; LOCKS scrolling
                        // completely while Edit Mode is active until user presses red X or completes tutorial!
                        Column(
                            modifier = trackModifier
                                .nestedScroll(detentNestedScroll)
                                .verticalScroll(
                                    state = scrollState,
                                    enabled = !isPracticeEditLocked,
                                    flingBehavior = detentFlingBehavior,
                                ),
                        ) {
                            // Exact measured stage clearance for Chapter 0 (omitted in split-screen!)
                            if (!isSplitScreen) {
                                Spacer(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(stageHeightDp)
                                        .onPlaced { coords ->
                                            if (!imeVisible) {
                                                val y = coords.positionInParent().y
                                                if (abs(chapterTops[0] - y) > 0.5f) {
                                                    chapterTops[0] = y
                                                    recomputeAnchors()
                                                }
                                            }
                                        },
                                )
                            }

                            // ─── CHAPTER 0: Welcome (Exploded Calendar Anatomy) ───────────────────
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = minChapterBodyHeight)
                                    .onPlaced { coords ->
                                        if (isSplitScreen && !imeVisible) {
                                            val y = coords.positionInParent().y
                                            if (abs(chapterTops[0] - y) > 0.5f) {
                                                chapterTops[0] = y
                                                recomputeAnchors()
                                            }
                                        }
                                    },
                            ) {
                                ScrollyChapterSheet(
                                    minHeight = minChapterBodyHeight,
                                    topPadding = sheetTopPad,
                                    bottomPadding = sheetBottomPad,
                                    itemSpacing = sheetItemGap,
                                    splitScreen = isSplitScreen,
                                    bottomContent = {
                                        ScrollyPrimaryButton(
                                            label = "Inizia",
                                            icon = "chevron-down",
                                            onClick = { scrollToChapter(1) },
                                        )
                                        ScrollySecondaryButton(
                                            label = "Ho già un backup · Accedi",
                                            icon = "users",
                                            onClick = { page = "restore" },
                                        )
                                        Text(
                                            text = "I dati restano sul tuo telefono. L’account è facoltativo.",
                                            color = TextSecondary,
                                            fontSize = 11.sp,
                                            modifier = Modifier.align(Alignment.CenterHorizontally),
                                        )
                                    },
                                ) {
                                    ScrollyChapterTitle(
                                        title = "I tuoi turni,\nfinalmente chiari.",
                                        subtitle = "Scorri verso il basso e guarda il calendario comporsi pezzo per pezzo.",
                                        large = true,
                                    )
                                    ScrollCuePillHost(
                                        progressProvider = progressProvider,
                                        scrollState = scrollState,
                                        onClick = { scrollToChapter(1) },
                                    )
                                }
                            }

                            val gap01 = (stableViewportHeight * 0.50f).coerceIn(300.dp, 420.dp)
                            Spacer(Modifier.height(gap01))

                            // ─── CHAPTER 1: Work & Shift Models ──────────────────────────────────
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = minChapterBodyHeight)
                                    .onPlaced { coords ->
                                        if (!imeVisible) {
                                            val y = coords.positionInParent().y
                                            if (abs(chapterTops[1] - y) > 0.5f) {
                                                chapterTops[1] = y
                                                recomputeAnchors()
                                            }
                                        }
                                    },
                            ) {
                                ScrollyChapterSheet(
                                    minHeight = minChapterBodyHeight,
                                    topPadding = 14.dp + extraViewportDp * 0.08f,
                                    bottomPadding = sheetBottomPad,
                                    itemSpacing = sheetItemGap,
                                    splitScreen = isSplitScreen,
                                    bottomContent = {
                                        ScrollyPrimaryButton(
                                            label = "Continua",
                                            icon = "chevron-down",
                                            enabled = name.isNotBlank(),
                                            onClick = { scrollToChapter(2) },
                                        )
                                    },
                                ) {
                                    ScrollyChapterTitle(
                                        title = "Il tuo lavoro e i turni",
                                        subtitle = "Scrivi il nome e prepara i modelli: li vedi subito qui sopra.",
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = ObsidianSurface,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(9.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            BasicTextField(
                                                value = name,
                                                onValueChange = { name = it.take(60) },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                                keyboardActions = KeyboardActions(onDone = {
                                                    persistWorkName()
                                                    focus.clearFocus()
                                                    keyboard?.hide()
                                                }),
                                                textStyle = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary),
                                                cursorBrush = SolidColor(BrandInk),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(11.dp))
                                                    .background(ObsidianSurfaceContainer)
                                                    .semantics { contentDescription = "Nome del lavoro" }
                                                    .padding(horizontal = 11.dp, vertical = 9.dp),
                                                decorationBox = { field ->
                                                    if (name.isBlank()) Text("Es. Reparto, Ufficio, Impianto", color = TextSecondary, fontSize = 13.5.sp)
                                                    field()
                                                },
                                            )
                                            if (name.isBlank()) {
                                                Text(
                                                    text = "Scrivi un nome per il tuo lavoro.",
                                                    color = Color(currentTurniPalette.warning.ink),
                                                    fontSize = 11.sp,
                                                )
                                            }
                                            val detailsSummary = buildList {
                                                if (activeWork.weeklyHours > 0) add("${activeWork.weeklyHours} h/sett")
                                                if (activeWork.minRestHoursBetweenShifts > 0) add("riposo ${activeWork.minRestHoursBetweenShifts} h")
                                                if (activeWork.maxConsecutiveWorkDays > 0) add("max ${activeWork.maxConsecutiveWorkDays} di fila")
                                            }.joinToString(" · ").ifEmpty { "Icona e controlli orario (facoltativo)" }
                                            val workDetailsMotion = rememberIconMotion()
                                            val workDetailsChevMotion = rememberIconMotion()
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(ObsidianSurfaceContainer)
                                                    .dynamicPressClickable(pressScale = 0.97f) {
                                                        workDetailsMotion.trigger(560)
                                                        workDetailsChevMotion.trigger(440)
                                                        persistWorkName()
                                                        page = "work"
                                                    }
                                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                SiteIconMotion(activeWork.iconKey, null, Modifier.size(14.dp), BrandInk, workDetailsMotion.progress)
                                                Text(
                                                    text = detailsSummary,
                                                    color = TextPrimary,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.weight(1f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                SiteIconMotion("chevron-right", null, Modifier.size(13.dp), TextSecondary, workDetailsChevMotion.progress)
                                            }
                                        }
                                    }

                                    if (profileModels.isEmpty() && starters.isNotEmpty()) {
                                        val addStartersAction = {
                                            val missing = missingStarterShiftDefinitions(activeWorkId, ShiftRepository.shiftDefinitions)
                                            if (missing.isNotEmpty()) {
                                                ShiftRepository.shiftDefinitions.addAll(missing)
                                                ShiftRepository.notifyDataChanged()
                                                feedback = ActionFeedback("${missing.size} turni base aggiunti!")
                                            }
                                        }
                                        val starterLabel = if (starters.size == 5) "5 turni base" else "+${starters.size} turni base"
                                        if (!largeFont) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                            ) {
                                                ScrollySecondaryButton(
                                                    label = starterLabel,
                                                    icon = "plus",
                                                    accent = true,
                                                    onClick = addStartersAction,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                ScrollySecondaryButton(
                                                    label = "Crea modelli",
                                                    icon = "clock",
                                                    onClick = { persistWorkName(); page = "models" },
                                                    modifier = Modifier.weight(1f),
                                                )
                                            }
                                        } else {
                                            ScrollySecondaryButton(
                                                label = if (starters.size == 5) "Usa i 5 turni base" else "Aggiungi ${starters.size} turni base",
                                                icon = "plus",
                                                accent = true,
                                                onClick = addStartersAction,
                                            )
                                            ScrollySecondaryButton(
                                                label = "Crea i tuoi modelli",
                                                icon = "clock",
                                                onClick = { persistWorkName(); page = "models" },
                                            )
                                        }
                                    } else {
                                        val modelStatus = buildString {
                                            append("${profileModels.size} ${if (profileModels.size == 1) "modello pronto" else "modelli pronti"}")
                                            if (profileRotationsCount > 0) {
                                                append(" · $profileRotationsCount ${if (profileRotationsCount == 1) "rotazione" else "rotazioni"}")
                                            }
                                        }
                                        val modelsReadyMotion = rememberIconMotion()
                                        val modelsReadyChevMotion = rememberIconMotion()
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(ObsidianSurface)
                                                .dynamicPressClickable(pressScale = 0.97f) {
                                                    modelsReadyMotion.trigger(560)
                                                    modelsReadyChevMotion.trigger(440)
                                                    persistWorkName()
                                                    page = "models"
                                                }
                                                .padding(horizontal = 11.dp, vertical = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                                        ) {
                                            SiteIconMotion("check", null, Modifier.size(14.dp), Color(currentTurniPalette.success.ink), modelsReadyMotion.progress)
                                            Column(Modifier.weight(1f)) {
                                                Text(modelStatus, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                Text("Tocca per modificare modelli e rotazioni", color = TextSecondary, fontSize = 10.5.sp)
                                            }
                                            SiteIconMotion("chevron-right", null, Modifier.size(13.dp), TextSecondary, modelsReadyChevMotion.progress)
                                        }
                                    }

                                    val aiScanMotion = rememberIconMotion()
                                    val aiScanChevMotion = rememberIconMotion()
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(ObsidianSurface)
                                            .dynamicPressClickable(pressScale = 0.97f) {
                                                aiScanMotion.trigger(600)
                                                aiScanChevMotion.trigger(440)
                                                persistWorkName()
                                                page = "ai"
                                            }
                                            .padding(horizontal = 11.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                                    ) {
                                        SiteIconMotion("scan-text", null, Modifier.size(16.dp), BrandInk, aiScanMotion.progress)
                                        Column(Modifier.weight(1f)) {
                                            Text("Hai già un PDF o foto turni?", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                            Text("Importa con AI gratis, senza chiavi.", color = TextSecondary, fontSize = 10.5.sp)
                                        }
                                        SiteIconMotion("chevron-right", null, Modifier.size(13.dp), TextSecondary, aiScanChevMotion.progress)
                                    }
                                }
                            }

                            val gap12 = (stableViewportHeight * 0.54f).coerceIn(320.dp, 440.dp)
                            Spacer(Modifier.height(gap12))

                            // ─── CHAPTER 2: Style & Live Details ─────────────────────────────────
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = minChapterBodyHeight)
                                    .graphicsLayer {
                                        alpha = 1f - smoothRange(progressProvider(), 2.52f, 2.82f)
                                    }
                                    .onPlaced { coords ->
                                        if (!imeVisible) {
                                            val y = coords.positionInParent().y
                                            if (abs(chapterTops[2] - y) > 0.5f) {
                                                chapterTops[2] = y
                                                recomputeAnchors()
                                            }
                                        }
                                    },
                            ) {
                                ScrollyChapterSheet(
                                    minHeight = minChapterBodyHeight,
                                    topPadding = 14.dp + extraViewportDp * 0.08f,
                                    bottomPadding = sheetBottomPad,
                                    itemSpacing = sheetItemGap,
                                    splitScreen = isSplitScreen,
                                ) {
                                    ScrollyChapterTitle(
                                        title = "Scegli il tuo stile",
                                        subtitle = "Tocca colori, settimana e orario: il calendario sopra cambia subito.",
                                    )
                                    Chapter2StyleControlsHost(progressProvider = progressProvider)
                                    Spacer(Modifier.height(10.dp))
                                    ScrollyPrimaryButton(
                                        label = "Continua alla prova",
                                        icon = "chevron-down",
                                        onClick = { scrollToChapter(3) },
                                    )
                                }
                            }

                            val gap23 = (stableViewportHeight * 0.36f).coerceIn(220.dp, 320.dp)
                            Spacer(Modifier.height(gap23))

                            // ─── CHAPTER 3: Real Hands-On Interactive Practice ───────────────────
                            // Magnetic scroll detent pauses here; user taps "Modifica turni" to morph
                            // the calendar dynamically into full interactive Edit Mode!
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = stableViewportHeight)
                                    .background(ObsidianBackground)
                                    .onPlaced { coords ->
                                        if (!imeVisible) {
                                            val y = coords.positionInParent().y
                                            if (abs(chapterTops[3] - y) > 0.5f) {
                                                chapterTops[3] = y
                                                recomputeAnchors()
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.TopCenter,
                            ) {
                            Column(
                                modifier = Modifier
                                    .then(if (isSplitScreen) Modifier.fillMaxWidth() else Modifier.widthIn(max = 680.dp).fillMaxWidth())
                                    .heightIn(min = stableViewportHeight)
                                    .padding(horizontal = if (isSplitScreen) 8.dp else 16.dp),
                                verticalArrangement = if (isSplitScreen) {
                                    Arrangement.spacedBy(18.dp, Alignment.CenterVertically)
                                } else {
                                    Arrangement.SpaceBetween
                                },
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    val soloProvaMotion = rememberIconMotion()
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .graphicsLayer {
                                                val a = if (isPracticeEditLocked) 1f else smoothRange(progressProvider(), 2.74f, 2.96f)
                                                alpha = a
                                                translationY = -12f * density.density * (1f - a)
                                            },
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = "Provalo con un dito!",
                                            color = TextPrimary,
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            letterSpacing = (-0.4).sp,
                                        )
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50))
                                                .background(ObsidianPrimarySubtle)
                                                .dynamicPressClickable(pressScale = 0.92f) { soloProvaMotion.trigger(560) }
                                                .padding(horizontal = 8.dp, vertical = 3.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            SiteIconMotion("edit", null, Modifier.size(10.5.dp), BrandInk, soloProvaMotion.progress)
                                            Text("Solo prova", color = BrandInk, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .onPlaced { coords ->
                                                val y = coords.positionInParent().y
                                                if (abs(practiceHostTopInCh3Px - y) > 0.5f) practiceHostTopInCh3Px = y
                                            },
                                    ) {
                                        GesturePracticeHost(
                                            progressProvider = progressProvider,
                                            scrollState = scrollState,
                                            closeEditRequestKey = closeEditRequestKey,
                                            onEditModeChanged = { locked ->
                                                isPracticeEditLocked = locked
                                                if (locked) {
                                                    // Ensure Chapter 3 is seated cleanly at exact anchor3 before locking
                                                    val targetY = chapterAnchors[3].roundToInt()
                                                    if (abs(scrollState.value - targetY) > 2) {
                                                        scope.launch {
                                                            scrollState.animateScrollTo(targetY, tween(160, easing = FastOutSlowInEasing))
                                                        }
                                                    }
                                                }
                                            },
                                            onCalendarBoundsInHost = { topPx, _ ->
                                                if (abs(practiceCalendarTopInHostPx - topPx) > 0.5f) practiceCalendarTopInHostPx = topPx
                                            },
                                            onTutorialCompleted = {
                                                isPracticeEditLocked = false
                                                if (!finishing) scrollToChapter(4)
                                            },
                                        )
                                    }
                                }
                                // Hide/disable skip button while Edit Mode scroll-lock is active;
                                // anchored cleanly in the bottom thumb zone on taller screens!
                                val skipBtnAlpha by animateFloatAsState(
                                    targetValue = if (isPracticeEditLocked) 0f else 1f,
                                    animationSpec = tween(220),
                                    label = "ch3SkipBtnAlpha",
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp, bottom = sheetBottomPad)
                                        .graphicsLayer { alpha = skipBtnAlpha },
                                ) {
                                    ScrollyPrimaryButton(
                                        label = "Vai al riepilogo finale",
                                        icon = "chevron-down",
                                        enabled = !isPracticeEditLocked,
                                        onClick = { if (!isPracticeEditLocked) scrollToChapter(4) },
                                    )
                                }
                            }
                            }

                            // Generous breathable clearance so Ch3 glide-up settles cleanly before TurniDock rises in Ch4
                            Spacer(Modifier.height((stageHeightDp + stableViewportHeight * 0.24f).coerceIn(340.dp, 480.dp)))

                            // ─── CHAPTER 4: Grand Finale with Liquid-Metaball TurniDock ──────────
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = minChapterBodyHeight)
                                    .onPlaced { coords ->
                                        if (!imeVisible) {
                                            val y = coords.positionInParent().y
                                            if (abs(chapterTops[4] - y) > 0.5f || !anchorsMeasured) {
                                                chapterTops[4] = y
                                                recomputeAnchors()
                                                if (!anchorsMeasured) anchorsMeasured = true
                                            }
                                        }
                                    },
                            ) {
                                ScrollyChapterSheet(
                                    minHeight = minChapterBodyHeight,
                                    topPadding = 14.dp + extraViewportDp * 0.08f,
                                    bottomPadding = sheetBottomPad,
                                    itemSpacing = sheetItemGap,
                                    splitScreen = isSplitScreen,
                                    bottomContent = {
                                        ScrollyPrimaryButton(
                                            label = if (finishing) "Preparazione…" else "Apri il mio calendario",
                                            icon = "check",
                                            enabled = !finishing,
                                            onClick = { finishWithCelebration(persistLocalWorkName = true) },
                                        )
                                        Text(
                                            text = "Puoi modificare tutto quando vuoi nelle Impostazioni.",
                                            color = TextSecondary,
                                            fontSize = 10.5.sp,
                                            modifier = Modifier
                                                .align(Alignment.CenterHorizontally)
                                                .padding(bottom = 2.dp),
                                        )
                                    },
                                ) {
                                    ScrollyChapterTitle(
                                        title = "Tutto pronto!",
                                        subtitle = "Il tuo calendario parte vuoto: l’esempio sopra non viene salvato.",
                                    )
                                    Chapter4RecapHost(
                                        progressProvider = progressProvider,
                                        workName = name.ifBlank { activeWork.name }.ifBlank { "Il mio lavoro" },
                                        modelCount = profileModels.size,
                                        onAddModels = { persistWorkName(); page = "models" },
                                    )
                                    Chapter4SetupOptionsHost(
                                        progressProvider = progressProvider,
                                        page = page,
                                        onOpen = { page = it },
                                    )
                                }
                            }
                        }
                        } // end scrollChaptersTrack

                        if (isSplitScreen) {
                            val leftStageAlpha by remember(progressProvider) {
                                derivedStateOf { 1f - smoothWindow(progressProvider(), 2.52f, 2.75f, 3.25f, 3.48f) }
                            }
                            val leftGuideAlpha by remember(progressProvider) {
                                derivedStateOf { smoothWindow(progressProvider(), 2.65f, 2.85f, 3.15f, 3.35f) }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 32.dp),
                                horizontalArrangement = Arrangement.spacedBy(32.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(0.50f)
                                        .fillMaxHeight(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .widthIn(max = 540.dp)
                                            .fillMaxWidth()
                                            .graphicsLayer { alpha = leftStageAlpha },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        PinnedStageOverlayHost(
                                            progressProvider = progressProvider,
                                            scrollState = scrollState,
                                            detentFlingBehavior = detentFlingBehavior,
                                            detentNestedScroll = detentNestedScroll,
                                            isPracticeEditLocked = isPracticeEditLocked,
                                            practiceCalendarTargetTopPx = 0f,
                                            dockCaptionLabel = dockCaptionLabel,
                                            workName = name,
                                            workIconKey = activeWork.iconKey,
                                            models = profileModels,
                                            imeCompact = imeVisible,
                                            splitScreen = true,
                                            onMeasuredHeightPx = { h ->
                                                if (!imeVisible && h > 0 && abs(stageHeightPx - h) > 2) {
                                                    stageHeightPx = h
                                                    recomputeAnchors()
                                                }
                                            },
                                            onDockIconTapped = { key ->
                                                runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                                                dockCaptionLabel = when (key) {
                                                    "edit" -> "Modifica turni"
                                                    "report" -> "Statistiche"
                                                    "calendar" -> "Calendario"
                                                    "clock" -> "Modelli e rotazioni"
                                                    "settings" -> "Impostazioni"
                                                    else -> null
                                                }
                                            },
                                        )
                                    }
                                    if (leftGuideAlpha > 0.01f) {
                                        SplitScreenGestureGuideCard(
                                            modifier = Modifier
                                                .widthIn(max = 460.dp)
                                                .fillMaxWidth()
                                                .graphicsLayer {
                                                    alpha = leftGuideAlpha
                                                    val s = 0.96f + 0.04f * leftGuideAlpha
                                                    scaleX = s
                                                    scaleY = s
                                                },
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(0.50f)
                                        .fillMaxHeight(),
                                ) {
                                    scrollChaptersTrack(Modifier.fillMaxSize())
                                }
                            }
                        } else {
                            scrollChaptersTrack(Modifier.fillMaxSize())

                            // LAYER 2 (Pinned Stage Overlay):
                            // One continuous calendar traveling with the user, gliding dynamically into
                            // Chapter 3's prestabilized slot and rising back into Chapter 4 with liquid TurniDock!
                            PinnedStageOverlayHost(
                                progressProvider = progressProvider,
                                scrollState = scrollState,
                                detentFlingBehavior = detentFlingBehavior,
                                detentNestedScroll = detentNestedScroll,
                                isPracticeEditLocked = isPracticeEditLocked,
                                practiceCalendarTargetTopPx = practiceHostTopInCh3Px + practiceCalendarTopInHostPx,
                                dockCaptionLabel = dockCaptionLabel,
                                workName = name,
                                workIconKey = activeWork.iconKey,
                                models = profileModels,
                                imeCompact = imeVisible,
                                splitScreen = false,
                                onMeasuredHeightPx = { h ->
                                    if (!imeVisible && h > 0 && abs(stageHeightPx - h) > 2) {
                                        stageHeightPx = h
                                        recomputeAnchors()
                                    }
                                },
                                onDockIconTapped = { key ->
                                    runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                                    dockCaptionLabel = when (key) {
                                        "edit" -> "Modifica turni"
                                        "report" -> "Statistiche"
                                        "calendar" -> "Calendario"
                                        "clock" -> "Modelli e rotazioni"
                                        "settings" -> "Impostazioni"
                                        else -> null
                                    }
                                },
                                modifier = Modifier.align(Alignment.TopCenter),
                            )
                        }

                        MagicalActionFeedbackHUD(feedback, { feedback = null }, Modifier.align(Alignment.TopCenter))
                    }
                }
            }
        }
    }

    if (showLaunchOverlay) {
        val activeWork = ShiftRepository.activeWorkProfile
        val activeWorkId = ShiftRepository.activeWorkProfileId
        val launchModels = ShiftRepository.shiftDefinitions.filter { it.workProfileId == activeWorkId }
        val launchRotations = ShiftRepository.rotations.count { it.workProfileId == activeWorkId }
        val prefs = ShiftRepository.appPreferences
        SetupCompletionLaunchOverlay(
            progressProvider = { launchProgressAnim.value },
            workName = name.ifBlank { activeWork.name }.ifBlank { "Il mio lavoro" },
            workIconKey = activeWork.iconKey,
            themeLabel = TurniThemeState.mode.label,
            weekStartMonday = prefs.weekStartMonday,
            timeFormat24h = prefs.timeFormat24h,
            models = launchModels,
            rotationsCount = launchRotations,
        )
    }
    }
}

private class Chapter3DetentState {
    var armed: Boolean = true
    var hitInCurrentDrag: Boolean = false
}

@Composable
private fun ScrollyStepSyncAndBackHandler(
    progressProvider: () -> Float,
    scrollState: ScrollState,
    chapterAnchors: FloatArray,
    anchorsMeasured: Boolean,
    detentState: Chapter3DetentState,
    rearmMarginPx: Float,
    lastStep: Int,
    page: String,
    finishing: Boolean,
    isPracticeEditLocked: Boolean,
    onClosePage: () -> Unit,
    onRequestClosePracticeEdit: () -> Unit,
    onScrollToChapter: (Int) -> Unit,
    onLeaveWorkChapter: () -> Unit,
) {
    val context = LocalContext.current
    val activeChapter by remember(progressProvider) {
        derivedStateOf { activeChapterForProgress(progressProvider()) }
    }
    var restoredInitialStep by rememberSaveable { mutableStateOf(false) }
    var previousChapter by remember { mutableIntStateOf(0) }

    LaunchedEffect(anchorsMeasured) {
        if (anchorsMeasured && !restoredInitialStep) {
            restoredInitialStep = true
            val savedStep = FirstRunStore.step.coerceIn(0, lastStep)
            previousChapter = savedStep
            if (savedStep >= 3) {
                detentState.armed = false
            }
            if (savedStep > 0) {
                scrollState.scrollTo(chapterAnchors[savedStep].roundToInt())
            }
        }
    }

    // Once a scroll gesture finishes right near Chapter 3, seat crisply on anchor3 and disarm detent
    // so the single-calendar handoff is 100% pixel-locked and the next swipe continues freely!
    LaunchedEffect(scrollState.isScrollInProgress) {
        if (!scrollState.isScrollInProgress) {
            detentState.hitInCurrentDrag = false
            val anchor3 = chapterAnchors[3]
            val currentY = scrollState.value.toFloat()
            if (anchor3 > 0f) {
                val distToAnchor3 = abs(currentY - anchor3)
                val pullSnapThreshold = if (detentState.armed && currentY < anchor3) rearmMarginPx * 0.9f else 64f
                if (distToAnchor3 <= pullSnapThreshold) {
                    detentState.armed = false
                    if (distToAnchor3 > 1.5f) {
                        scrollState.animateScrollTo(anchor3.roundToInt(), tween(180, easing = FastOutSlowInEasing))
                    }
                } else if (currentY >= anchor3) {
                    detentState.armed = false
                } else if (shouldRearmChapter3Detent(currentY, anchor3, rearmMarginPx)) {
                    detentState.armed = true
                }
            }
        }
    }

    LaunchedEffect(activeChapter, restoredInitialStep) {
        if (restoredInitialStep) {
            if (previousChapter == 1 && activeChapter != 1) {
                onLeaveWorkChapter()
            }
            previousChapter = activeChapter
            if (FirstRunStore.step != activeChapter) {
                FirstRunStore.goTo(context, activeChapter)
            }
        }
    }

    BackHandler(!finishing && (isPracticeEditLocked || activeChapter > 0 || page.isNotBlank())) {
        when {
            page.isNotBlank() -> onClosePage()
            isPracticeEditLocked -> onRequestClosePracticeEdit()
            else -> onScrollToChapter(activeChapter - 1)
        }
    }
}

@Composable
private fun GesturePracticeHost(
    progressProvider: () -> Float,
    scrollState: ScrollState,
    closeEditRequestKey: Int,
    onEditModeChanged: (Boolean) -> Unit,
    onCalendarBoundsInHost: (topPx: Float, heightPx: Float) -> Unit,
    onTutorialCompleted: () -> Unit,
) {
    // Keep GesturePractice mounted with animations paused offscreen -> zero mid-scroll composition hitch!
    val shouldPulse by remember(progressProvider, scrollState) {
        derivedStateOf {
            !scrollState.isScrollInProgress && progressProvider() in 2.60f..3.38f
        }
    }
    // Only observe appPreferences when approaching Chapter 3 so Chapter 2 (Stile) Lun/Dom & 24h/12h toggles
    // NEVER trigger offscreen recompositions of GesturePractice / NativeMonthGrid!
    val nearCh3 by remember(progressProvider) {
        derivedStateOf { progressProvider() >= 2.45f }
    }
    var latchedMonday by remember { mutableStateOf(ShiftRepository.appPreferences.weekStartMonday) }
    var latched24h by remember { mutableStateOf(ShiftRepository.appPreferences.timeFormat24h) }
    if (nearCh3) {
        val livePrefs = ShiftRepository.appPreferences
        latchedMonday = livePrefs.weekStartMonday
        latched24h = livePrefs.timeFormat24h
    }
    val calendarAlphaProvider: () -> Float = remember(progressProvider) {
        { evaluateCalendarStageLayers(progressProvider()).practiceCalendarAlpha }
    }
    GesturePractice(
        animationsEnabled = shouldPulse,
        requireEditUnlock = true,
        weekStartMondayOverride = latchedMonday,
        timeFormat24hOverride = latched24h,
        calendarAlphaProvider = calendarAlphaProvider,
        closeEditRequestKey = closeEditRequestKey,
        onEditModeChanged = onEditModeChanged,
        onCalendarBoundsInParent = onCalendarBoundsInHost,
        onTutorialCompleted = onTutorialCompleted,
    )
}

@Composable
private fun Chapter4SetupOptionsHost(
    progressProvider: () -> Float,
    page: String,
    onOpen: (String) -> Unit,
) {
    val context = LocalContext.current
    val reachedCh4 by remember(progressProvider) {
        derivedStateOf { progressProvider() >= 3.35f }
    }
    val inCh4 by remember(progressProvider) {
        derivedStateOf { progressProvider() >= 3.72f }
    }
    var everReachedCh4 by rememberSaveable { mutableStateOf(false) }
    if (reachedCh4 && !everReachedCh4) everReachedCh4 = true
    var entranceKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(inCh4) { if (inCh4) entranceKey++ }

    val automaticBackup by DriveAutomaticBackup.statusFlow.collectAsState()
    val localBackupInfo by produceState<String?>(null, page, everReachedCh4) {
        value = if (everReachedCh4 && page.isEmpty()) {
            withContext(Dispatchers.IO) {
                DriveAutomaticBackup.refresh(context)
                GoogleDriveBackupHelper.getLocalBackupInfo(context)
            }
        } else null
    }
    SetupOptions(
        localBackupInfo = localBackupInfo,
        driveAutoEnabled = automaticBackup.enabled,
        entranceTriggerKey = entranceKey,
        onOpen = onOpen,
    )
}

@Composable
private fun Chapter2StyleControlsHost(progressProvider: () -> Float) {
    val prefs = ShiftRepository.appPreferences
    val inCh2 by remember(progressProvider) { derivedStateOf { progressProvider() in 1.72f..2.45f } }
    var entranceKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(inCh2) { if (inCh2) entranceKey++ }
    ScrollyStyleControlsCard(
        weekStartMonday = prefs.weekStartMonday,
        timeFormat24h = prefs.timeFormat24h,
        entranceTriggerKey = entranceKey,
        onWeekStartChanged = { monday ->
            ShiftRepository.appPreferences = ShiftRepository.appPreferences.copy(weekStartMonday = monday)
            ShiftRepository.notifyDataChanged()
        },
        onTimeFormatChanged = { is24 ->
            ShiftRepository.appPreferences = ShiftRepository.appPreferences.copy(timeFormat24h = is24)
            ShiftRepository.notifyDataChanged()
        },
    )
}

@Composable
private fun Chapter4RecapHost(
    progressProvider: () -> Float,
    workName: String,
    modelCount: Int,
    onAddModels: () -> Unit,
) {
    val nearCh4 by remember(progressProvider) { derivedStateOf { progressProvider() >= 3.10f } }
    var latchedMonday by remember { mutableStateOf(ShiftRepository.appPreferences.weekStartMonday) }
    var latched24h by remember { mutableStateOf(ShiftRepository.appPreferences.timeFormat24h) }
    var latchedThemeLabel by remember { mutableStateOf(TurniThemeState.mode.label) }
    if (nearCh4) {
        val prefs = ShiftRepository.appPreferences
        latchedMonday = prefs.weekStartMonday
        latched24h = prefs.timeFormat24h
        latchedThemeLabel = TurniThemeState.mode.label
    }
    ScrollyCompactRecapCard(
        workName = workName,
        themeLabel = latchedThemeLabel,
        weekStartMonday = latchedMonday,
        timeFormat24h = latched24h,
        modelCount = modelCount,
        onAddModels = onAddModels,
    )
}

@Composable
private fun PinnedStageOverlayHost(
    progressProvider: () -> Float,
    scrollState: ScrollState,
    detentFlingBehavior: FlingBehavior,
    detentNestedScroll: NestedScrollConnection,
    isPracticeEditLocked: Boolean,
    practiceCalendarTargetTopPx: Float,
    dockCaptionLabel: String?,
    workName: String,
    workIconKey: String,
    models: List<ShiftDefinition>,
    imeCompact: Boolean,
    splitScreen: Boolean = false,
    onMeasuredHeightPx: (Int) -> Unit,
    onDockIconTapped: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val prefs = ShiftRepository.appPreferences
    val layoutDirection = LocalLayoutDirection.current
    val stageVisibleForTouch by remember(progressProvider) {
        derivedStateOf { evaluateCalendarStageLayers(progressProvider()).pinnedStageAlpha > 0.12f }
    }
    // Keep touch guard latched while a drag/fling that started on the pinned stage is still active!
    // Otherwise crossing p ≈ 2.95 mid-swipe would remove `.scrollable()` and kill the gesture dead.
    var stageTouchLatched by remember { mutableStateOf(true) }
    LaunchedEffect(stageVisibleForTouch, scrollState.isScrollInProgress, imeCompact, isPracticeEditLocked) {
        if (isPracticeEditLocked) {
            stageTouchLatched = false
        } else if (imeCompact || stageVisibleForTouch) {
            stageTouchLatched = true
        } else if (!scrollState.isScrollInProgress) {
            stageTouchLatched = false
        }
    }

    val touchGuardModifier = if (!isPracticeEditLocked && (stageTouchLatched || imeCompact)) {
        Modifier
            .nestedScroll(detentNestedScroll)
            .scrollable(
                state = scrollState,
                orientation = Orientation.Vertical,
                reverseDirection = ScrollableDefaults.reverseDirection(layoutDirection, Orientation.Vertical, false),
                flingBehavior = detentFlingBehavior,
            )
            .pointerInput(Unit) {
                // Absorb single taps over the opaque calendar so obscured buttons below can never be clicked
                detectTapGestures { }
            }
    } else {
        Modifier
    }

    PinnedRealTurniSyncStage(
        progressProvider = progressProvider,
        workName = workName,
        workIconKey = workIconKey,
        models = models,
        hasUserModels = models.isNotEmpty(),
        weekStartMonday = prefs.weekStartMonday,
        timeFormat24h = prefs.timeFormat24h,
        interactive = !isPracticeEditLocked && stageVisibleForTouch,
        imeCompact = imeCompact,
        practiceCalendarTargetTopPx = practiceCalendarTargetTopPx,
        dockCaptionLabel = dockCaptionLabel,
        splitScreen = splitScreen,
        onCoreMeasuredHeightPx = { h ->
            if (!imeCompact && h > 0) {
                onMeasuredHeightPx(h)
            }
        },
        onDockIconTapped = onDockIconTapped,
        modifier = modifier.then(touchGuardModifier),
    )
}

@Composable
private fun ScrollyCompactRecapCard(
    workName: String,
    themeLabel: String,
    weekStartMonday: Boolean,
    timeFormat24h: Boolean,
    modelCount: Int,
    onAddModels: () -> Unit,
) {
    val palette = currentTurniPalette
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ObsidianSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Text("Lavoro", color = TextSecondary, fontSize = 11.sp, modifier = Modifier.width(50.dp))
                Text(
                    text = workName,
                    color = TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "$themeLabel · ${if (weekStartMonday) "Lun" else "Dom"} · ${if (timeFormat24h) "24h" else "12h"}",
                    color = TextSecondary,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Text("Modelli", color = TextSecondary, fontSize = 11.sp, modifier = Modifier.width(50.dp))
                if (modelCount > 0) {
                    val checkMotion = rememberIconMotion()
                    LaunchedEffect(modelCount) { checkMotion.trigger(520) }
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        SiteIconMotion("check", null, Modifier.size(12.dp), Color(palette.success.ink), checkMotion.progress)
                        Text(
                            text = "$modelCount ${if (modelCount == 1) "modello pronto" else "modelli pronti"}",
                            color = TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                } else {
                    val addMotion = rememberIconMotion()
                    Text(
                        text = "Nessuno (aggiungili dopo)",
                        color = TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(ObsidianPrimarySubtle)
                            .dynamicPressClickable(pressScale = 0.93f) {
                                addMotion.trigger(520)
                                onAddModels()
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        SiteIconMotion("plus", null, Modifier.size(11.dp), BrandInk, addMotion.progress)
                        Text("Aggiungi", color = BrandInk, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun ScrollyChapterSheet(
    minHeight: Dp = Dp.Unspecified,
    topPadding: Dp = 16.dp,
    bottomPadding: Dp = 12.dp,
    itemSpacing: Dp = 8.dp,
    splitScreen: Boolean = false,
    bottomContent: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (splitScreen) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (minHeight != Dp.Unspecified) Modifier.heightIn(min = minHeight) else Modifier)
                .background(ObsidianBackground)
                .padding(horizontal = 8.dp, vertical = topPadding),
            verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(itemSpacing.coerceAtLeast(10.dp)),
                content = content,
            )
            if (bottomContent != null) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    content = bottomContent,
                )
            }
        }
    } else if (bottomContent != null) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (minHeight != Dp.Unspecified) Modifier.heightIn(min = minHeight) else Modifier)
                .background(ObsidianBackground),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .then(if (minHeight != Dp.Unspecified) Modifier.heightIn(min = minHeight) else Modifier)
                    .padding(horizontal = 16.dp)
                    .padding(top = topPadding, bottom = bottomPadding),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(itemSpacing),
                    content = content,
                )
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    content = bottomContent,
                )
            }
        }
    } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(ObsidianBackground),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = topPadding, bottom = bottomPadding),
                verticalArrangement = Arrangement.spacedBy(itemSpacing),
                content = content,
            )
        }
    }
}

@Composable
private fun SplitScreenGestureGuideCard(modifier: Modifier = Modifier) {
    val steps = remember {
        listOf(
            Triple("edit", "Apri modifica", "Tocca la matita per attivare gli strumenti."),
            Triple("calendar", "Tocca un giorno", "Assegna subito il turno selezionato."),
            Triple("swap", "Trascina più giorni", "Scorri per riempire un intero periodo."),
            Triple("rotation", "Applica rotazione", "Stendi la tua sequenza in un gesto."),
            Triple("bell", "Reperibilità", "Segna i giorni di turno attivo."),
            Triple("x", "Salva e chiudi", "La X rossa torna alla vista mese."),
        )
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ObsidianBorderSubtle),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(ObsidianPrimarySubtle),
                    contentAlignment = Alignment.Center,
                ) {
                    SiteIcon("edit", null, Modifier.size(18.dp), BrandInk)
                }
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = "Provalo dal vivo",
                        color = TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.4).sp,
                    )
                    Text(
                        text = "6 gesti rapidi sul calendario qui accanto",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                steps.forEach { (icon, title, desc) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(ObsidianSurfaceContainer)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(ObsidianSurface),
                            contentAlignment = Alignment.Center,
                        ) {
                            SiteIcon(icon, null, Modifier.size(15.dp), if (icon == "x") ColorNegative else BrandInk)
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(desc, color = TextSecondary, fontSize = 11.5.sp, lineHeight = 15.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScrollyChapterTitle(
    title: String,
    subtitle: String,
    large: Boolean = false,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            color = TextPrimary,
            fontSize = if (large) 22.sp else 18.5.sp,
            lineHeight = if (large) 26.sp else 22.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.5).sp,
        )
        Text(
            text = subtitle,
            color = TextSecondary,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

/**
 * Continuous GPU-drawn progress bar + tappable 5-step chapter labels.
 * Reading [progressProvider] inside `Canvas.onDraw` and isolating `activeChapter` to the label row
 * keeps scrolling 100% recomposition-free for the parent screen.
 */
@Composable
private fun ScrollyProgressHeader(
    progressProvider: () -> Float,
    locked: Boolean = false,
    onJumpTo: (Int) -> Unit,
) {
    val labels = remember { listOf("Inizio", "Lavoro", "Stile", "Prova", "Pronto") }
    val trackColor = ObsidianSurfaceContainer
    val fillColor = ObsidianPrimary
    val activeChapter by remember(progressProvider) {
        derivedStateOf { activeChapterForProgress(progressProvider()) }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (locked) 0.45f else 1f },
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp),
        ) {
            val radius = CornerRadius(size.height / 2f, size.height / 2f)
            drawRoundRect(color = trackColor, size = size, cornerRadius = radius)
            val frac = (progressProvider() / SCROLL_LAST_CHAPTER.toFloat()).coerceIn(0f, 1f)
            val activeW = (size.width * (0.06f + 0.94f * frac)).coerceAtMost(size.width)
            drawRoundRect(color = fillColor, size = Size(activeW, size.height), cornerRadius = radius)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            labels.forEachIndexed { idx, label ->
                val isCurrent = idx == activeChapter
                val isDone = idx < activeChapter
                val labelColor = when {
                    isCurrent -> BrandInk
                    isDone -> TextPrimary
                    else -> TextSecondary
                }
                Text(
                    text = label,
                    color = labelColor,
                    fontSize = 10.sp,
                    fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .dynamicPressClickable(enabled = !locked, pressScale = 0.90f) { onJumpTo(idx) }
                        .padding(horizontal = 4.dp, vertical = 1.5.dp),
                )
            }
        }
    }
}

@Composable
private fun ScrollCuePillHost(progressProvider: () -> Float, scrollState: ScrollState, onClick: () -> Unit) {
    val iconMotion = rememberIconMotion()
    val animate by remember(progressProvider, scrollState) {
        derivedStateOf { !scrollState.isScrollInProgress && progressProvider() < 0.35f }
    }
    val dyState: State<Float>? = if (animate) {
        val pulse = rememberInfiniteTransition(label = "scrollCue")
        pulse.animateFloat(
            initialValue = 0f,
            targetValue = 3.5f,
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "scrollCueDy",
        )
    } else null
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(ObsidianPrimarySubtle)
            .dynamicPressClickable(pressScale = 0.94f) {
                iconMotion.trigger(480)
                onClick()
            }
            .padding(horizontal = 10.dp, vertical = 4.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            text = "Scorri in basso per l’animazione",
            color = BrandInk,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
        )
        Box(Modifier.graphicsLayer { translationY = dyState?.value ?: 0f }) {
            SiteIconMotion("chevron-down", null, Modifier.size(12.dp), BrandInk, iconMotion.progress)
        }
    }
}

@Composable
private fun ScrollyPrimaryButton(
    label: String,
    icon: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val iconMotion = rememberIconMotion()
    val shape = RoundedCornerShape(13.dp)
    val fillState = animateColorAsState(
        targetValue = if (enabled) ObsidianPrimary else ObsidianSurfaceContainer,
        animationSpec = tween(160),
        label = "scrollyBtnFill",
    )
    val ink = if (enabled) OnBrand else TextSecondary

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 42.dp)
            .clip(shape)
            .drawBehind {
                drawRoundRect(color = fillState.value, cornerRadius = CornerRadius(13.dp.toPx()))
            }
            .semantics { role = Role.Button }
            .dynamicPressClickable(enabled = enabled, pressScale = 0.962f) {
                iconMotion.trigger(520)
                onClick()
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                text = label,
                color = ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(7.dp))
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(ink.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                SiteIconMotion(icon, null, Modifier.size(12.dp), ink, iconMotion.progress)
            }
        }
    }
}

@Composable
private fun ScrollySecondaryButton(
    label: String,
    icon: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
) {
    val iconMotion = rememberIconMotion()
    val shape = RoundedCornerShape(13.dp)
    val fill = if (accent) ObsidianPrimarySubtle else ObsidianSurface
    val borderColor = if (accent) ObsidianPrimary.copy(alpha = 0.45f) else ObsidianBorder.copy(alpha = 0.45f)
    val ink = if (accent) BrandInk else TextPrimary

    Surface(
        shape = shape,
        color = fill,
        shadowElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .clip(shape)
            .border(1.dp, borderColor, shape)
            .semantics { role = Role.Button }
            .dynamicPressClickable(pressScale = 0.962f) {
                iconMotion.trigger(560)
                onClick()
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            SiteIconMotion(icon, null, Modifier.size(14.dp), ink, iconMotion.progress)
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                color = ink,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
