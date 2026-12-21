@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class,androidx.compose.animation.ExperimentalAnimationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.turni.calendario.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.turni.calendario.model.*
import com.turni.calendario.repository.ShiftRepository
import com.turni.calendario.ui.components.*
import com.turni.calendario.ui.theme.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale
import kotlin.math.roundToInt

private val panelEasing = CubicBezierEasing(.3f, .08f, .3f, 1f)
private val panelDanger get() = ColorNegative
private val panelOvertime get() = Color(currentTurniPalette.overtime.ink)
private val panelOvertimeSurface get() = Color(currentTurniPalette.overtime.fill)
private val panelOvertimeInk get() = panelOvertime
private val panelOncallSurface get() = Color(currentTurniPalette.onCall.fill)
private val panelOncallInk get() = ColorReperibilita
private val panelTravelSurface get() = Color(currentTurniPalette.travel.fill)
private val panelTravelInk get() = ColorTrasferta
private val panelInfoSurface get() = Color(currentTurniPalette.secondaryContainer)
private val panelInfoInk get() = Color(currentTurniPalette.onSecondaryContainer)
private fun panelDate(date: LocalDate, weekday: Boolean = false): String =
    date.format(DateTimeFormatter.ofPattern(if (weekday) "EEEE d MMMM" else "d MMMM", Locale.ITALIAN))
        .replaceFirstChar { it.titlecase(Locale.ITALIAN) }

private fun panelGlyph(icon: ImageVector): String = when (icon.name.substringAfterLast('.')) {
    "ArrowBack" -> "arrow-left"
    "ChevronLeft" -> "chevron-left"
    "ChevronRight" -> "chevron-right"
    "Notifications", "NotificationsActive" -> "bell"
    "Flight", "AirplanemodeActive" -> "plane"
    "Settings", "Tune" -> "settings"
    "SwapHoriz" -> "swap"
    "DateRange", "CalendarMonth" -> "calendar"
    "Layers", "AddCircleOutline" -> "layers"
    "Cached", "Loop", "Repeat" -> "rotation"
    "Delete", "DeleteOutline" -> "trash"
    "Check" -> "check"
    "Close" -> "x"
    "Add" -> "plus"
    "Undo" -> "undo"
    "Notes", "EditNote", "NoteAdd" -> "notebook"
    "Edit" -> "pencil"
    "Eraser", "AutoFixNormal" -> "eraser"
    else -> "clock"
}

/** Targets stay fixed; only the site's outline artwork receives motion. */
/** Remove dock clearance progressively as the keyboard takes that space. */
internal fun panelKeyboardClearance(rest:Float,ime:Float,navigation:Float):Float =
    (rest-(ime-navigation).coerceAtLeast(0f)).coerceAtLeast(minOf(rest,8f))

@Composable
internal fun Modifier.keyboardAwarePanelClearance(rest: Dp): Modifier {
    val ime = WindowInsets.ime
    val navigation = WindowInsets.navigationBars
    val density = LocalDensity.current
    return this.padding(remember(rest, ime, navigation, density) {
        object : PaddingValues {
            override fun calculateLeftPadding(layoutDirection: androidx.compose.ui.unit.LayoutDirection) = 0.dp
            override fun calculateRightPadding(layoutDirection: androidx.compose.ui.unit.LayoutDirection) = 0.dp
            override fun calculateTopPadding() = 0.dp
            override fun calculateBottomPadding() = with(density) {
                panelKeyboardClearance(rest.value, ime.getBottom(this).toDp().value, navigation.getBottom(this).toDp().value).dp
            }
        }
    })
}
@Composable
internal fun PanelIcon(name: String, label: String, onClick: () -> Unit,
    modifier: Modifier = Modifier, width: Dp = 30.dp, height: Dp = 34.dp,
    glyphSize: Dp = 16.dp, tint: Color = if(name=="x")ColorNegative else TextPrimary, background: Color = Color.Transparent,
    activeDot: Boolean = false, dotTint:Color = ObsidianPrimary, enabled: Boolean = true) {
    val phase = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var replay by remember { mutableStateOf<Job?>(null) }
    Box(modifier.size(width, height).clip(RoundedCornerShape(10.dp)).background(background)
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null,
            enabled = enabled,
            role = Role.Button, onClickLabel = label) {
            replay?.cancel()
            replay = scope.launch { phase.snapTo(0f); phase.animateTo(1f, tween(620, easing = panelEasing)); phase.snapTo(0f) }
            onClick()
        }, contentAlignment = Alignment.Center) {
        SiteIconMotion(name, label, Modifier.size(glyphSize), tint = tint) { phase.value }
        if (activeDot) Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(4.dp)
            .clip(RoundedCornerShape(2.dp)).background(dotTint))
    }
}

@Composable
internal fun CalendarAction(icon: ImageVector, label: String, onClick: () -> Unit,
    modifier: Modifier = Modifier, tint: Color = TextPrimary, background: Color = Color.Transparent) {
    PanelIcon(panelGlyph(icon), label, onClick, modifier, 40.dp, 40.dp, 22.dp, tint, background)
}

@Composable
private fun PanelButton(label: String, glyph: String? = null, primary: Boolean = false,
    modifier: Modifier = Modifier, height: Dp = 36.dp, onClick: () -> Unit) {
    val phase = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var replay by remember { mutableStateOf<Job?>(null) }
    val ink = if (primary) catalogInk(ObsidianPrimary) else TextPrimary
    Row(modifier.heightIn(min = height).clip(RoundedCornerShape(12.dp))
        .background(if (primary) ObsidianPrimary else ObsidianSurfaceContainer)
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button) {
            replay?.cancel(); replay = scope.launch { phase.snapTo(0f); phase.animateTo(1f, tween(480, easing = panelEasing)); phase.snapTo(0f) }
            onClick()
        }.padding(horizontal = 7.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        if (glyph != null) { SiteIconMotion(glyph, null, Modifier.size(16.dp), ink) { phase.value }; Spacer(Modifier.width(5.dp)) }
        Text(label, color = ink, fontSize = 11.sp, lineHeight = 15.sp,
            fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun NativeEditToolbar(mode: CalendarEditMode, brush: String, rotationId: String, tool:String?, onTool:(String)->Unit,
    onMode: (CalendarEditMode) -> Unit, onBrush: (String) -> Unit, onRotation: (String) -> Unit,
    onUndo: () -> Unit, onClose: () -> Unit, catalogOverride:List<ShiftDefinition>?=null, rotationsOverride:List<ShiftRotation>?=null, title:String="Modifica turni",
    highlightTarget: PracticeHighlightTarget? = null, highlightPulse: Float = 0f,
    highlightPulseProvider: (() -> Float)? = null,
    entranceProvider: (() -> Float)? = null,
    interactionEnabled: Boolean = true,
    onNavigateToTurni: (Int) -> Unit = {},
    verticalPane: Boolean = false) {
    val effectiveRotations=rotationsOverride?:ShiftRepository.getRotationsSortedByDefault()
    val rotationDefinitions=(catalogOverride?:ShiftRepository.shiftDefinitions).associateBy{it.id}
    val dark = TurniThemeState.dark
    // Read pulse lazily ONLY inside draw/graphicsLayer phases -> 0 recompositions/sec on NativeEditToolbar!
    val pulseFn: () -> Float = remember(highlightPulseProvider, highlightPulse) {
        { (highlightPulseProvider?.invoke() ?: highlightPulse).coerceIn(0f, 1f) }
    }
    val surf = ObsidianSurface
    val surfCont = ObsidianSurfaceContainer
    val primaryCol = ObsidianPrimary
    val brandInkCol = BrandInk
    val dangerCol = ColorNegative
    val containerModifier = when {
        verticalPane -> Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(24.dp))
            .background(surf)
            .border(1.dp, ObsidianBorderSubtle, RoundedCornerShape(24.dp))
            .padding(14.dp)
        entranceProvider != null ->
            // Draw rounded surface without hard outer clip so flying title/icons visibly arrive from outside!
            Modifier.fillMaxWidth().height(178.dp).drawBehind {
                drawRoundRect(color = surf, cornerRadius = CornerRadius(24.dp.toPx()))
            }.padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 12.dp)
        else -> Modifier.fillMaxWidth().height(178.dp).clip(RoundedCornerShape(24.dp))
            .background(surf)
            .padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 12.dp)
    }
    Column(containerModifier) {
        Row(Modifier.fillMaxWidth().height(if (verticalPane) 38.dp else 36.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = TextPrimary, fontSize = if (verticalPane) 16.sp else 14.sp, lineHeight = if (verticalPane) 20.sp else 18.sp,
                fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .graphicsLayer {
                        if (entranceProvider != null) {
                            val t = smoothRange(entranceProvider(), 0.22f, 0.66f)
                            alpha = t
                            translationX = -128f * density * (1f - t)
                        }
                    })
            val undoGuided = highlightTarget?.tool == "undo"
            PanelIcon("undo", "Annulla modifica", onUndo,
                modifier = Modifier
                    .graphicsLayer {
                        var s = if (undoGuided) 1f + 0.08f * pulseFn() else 1f
                        if (entranceProvider != null) {
                            val t = smoothRange(entranceProvider(), 0.24f, 0.66f)
                            alpha = t
                            translationX = 124f * density * (1f - t)
                            s *= (0.72f + 0.28f * t)
                        }
                        scaleX = s; scaleY = s
                    }
                    .drawBehind {
                        if (undoGuided) {
                            val p = pulseFn()
                            val r = CornerRadius(10.dp.toPx())
                            drawRoundRect(lerp(surfCont, primaryCol, 0.14f + 0.22f * p), cornerRadius = r)
                            drawRoundRect(brandInkCol.copy(alpha = 0.45f + 0.55f * p), cornerRadius = r, style = Stroke(2.dp.toPx()))
                        }
                    },
                width = 36.dp, height = 36.dp,
                glyphSize = 18.dp, tint = if (undoGuided) brandInkCol else TextPrimary,
                background = if (undoGuided) Color.Transparent else surfCont,
                enabled = interactionEnabled)
            Spacer(Modifier.width(4.dp))
            listOf("eraser" to "Gomma", "bell" to "Reperibilità").forEachIndexed { toolIdx, (glyph,label) ->
                val selected=tool==glyph
                val guided = highlightTarget?.tool == glyph
                val baseOutlineState = animateColorAsState(if(selected)brandInkCol else Color.Transparent,tween(200),label="toolOutline")
                PanelIcon(glyph,label,{onTool(glyph)},
                    modifier=Modifier
                        .graphicsLayer {
                            var s = if (guided) 1f + 0.08f * pulseFn() else 1f
                            if (entranceProvider != null) {
                                val t = smoothRange(entranceProvider(), 0.30f + toolIdx * 0.07f, 0.72f + toolIdx * 0.07f)
                                alpha = t
                                translationX = (144f + toolIdx * 28f) * density * (1f - t)
                                s *= (0.70f + 0.30f * t)
                            }
                            scaleX = s; scaleY = s
                        }
                        .drawBehind {
                            val r = CornerRadius(10.dp.toPx())
                            if (guided) {
                                val p = pulseFn()
                                drawRoundRect(lerp(surfCont, primaryCol, 0.14f + 0.22f * p), cornerRadius = r)
                                drawRoundRect(brandInkCol.copy(alpha = 0.45f + 0.55f * p), cornerRadius = r, style = Stroke(2.dp.toPx()))
                            } else {
                                val baseOutline = baseOutlineState.value
                                if (baseOutline.alpha > 0.01f) {
                                    drawRoundRect(baseOutline, cornerRadius = r, style = Stroke(2.dp.toPx()))
                                }
                            }
                        }
                        .semantics{this.selected=selected},
                    width=36.dp,height=36.dp,glyphSize=19.dp,
                    tint=if(selected || guided)brandInkCol else TextPrimary,
                    background=when {
                        guided -> Color.Transparent
                        selected -> lerp(surfCont, primaryCol, .18f)
                        else -> surfCont
                    },
                    enabled = interactionEnabled)
                Spacer(Modifier.width(4.dp))
            }
            val closeGuided = highlightTarget?.tool == "x"
            PanelIcon("x", "Chiudi modifica", onClose,
                modifier = Modifier
                    .graphicsLayer {
                        var s = if (closeGuided) 1f + 0.08f * pulseFn() else 1f
                        if (entranceProvider != null) {
                            val t = smoothRange(entranceProvider(), 0.44f, 0.86f)
                            alpha = t
                            translationX = 188f * density * (1f - t)
                            s *= (0.68f + 0.32f * t)
                        }
                        scaleX = s; scaleY = s
                    }
                    .drawBehind {
                        if (closeGuided) {
                            val p = pulseFn()
                            drawRoundRect(dangerCol.copy(alpha = 0.45f + 0.55f * p), cornerRadius = CornerRadius(10.dp.toPx()), style = Stroke(2.dp.toPx()))
                        }
                    },
                width = 36.dp, height = 36.dp, glyphSize = 18.dp,
                tint = dangerCol,
                background = Color(currentTurniPalette.danger.fill),
                enabled = interactionEnabled)
        }
        Spacer(Modifier.height(if (verticalPane) 10.dp else 6.dp))
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .height(if (verticalPane) 50.dp else 48.dp)
                .graphicsLayer {
                    if (entranceProvider != null) {
                        val t = smoothRange(entranceProvider(), 0.28f, 0.74f)
                        alpha = t
                        translationX = -42f * density * (1f - t)
                        translationY = 26f * density * (1f - t)
                        scaleX = 0.90f + 0.10f * t
                        scaleY = 0.92f + 0.08f * t
                    }
                }
                .clip(RoundedCornerShape(13.dp))
                .background(surfCont)
        ) {
            val modes = CalendarEditMode.values().filterNot { it == CalendarEditMode.RANGE }
            val width = maxWidth / modes.size
            val selectedIndexState = animateFloatAsState(modes.indexOf(mode).coerceAtLeast(0).toFloat(), spring(.95f, 380f), label = "editModeSlide")
            Box(Modifier.width(width).fillMaxHeight().graphicsLayer { translationX = size.width * selectedIndexState.value }.padding(3.dp)
                .clip(RoundedCornerShape(10.dp)).background(primaryCol))
            Row(Modifier.fillMaxSize()) {
                modes.forEach { item ->
                    val glyph = when (item) { CalendarEditMode.REPLACE -> "swap"; CalendarEditMode.RANGE -> "calendar"; CalendarEditMode.ADD -> "layers"; CalendarEditMode.ROTATION -> "rotation" }
                    val phase = remember { Animatable(0f) }; val scope = rememberCoroutineScope()
                    var replay by remember { mutableStateOf<Job?>(null) }
                    val modeGuided = highlightTarget?.mode == item && mode != item
                    val ink = when {
                        mode == item -> catalogInk(primaryCol)
                        modeGuided -> brandInkCol
                        else -> TextPrimary
                    }
                    Column(Modifier.weight(1f).fillMaxHeight().padding(3.dp)
                        .graphicsLayer {
                            val s = if (modeGuided) 1f + 0.04f * pulseFn() else 1f
                            scaleX = s; scaleY = s
                        }
                        .clip(RoundedCornerShape(10.dp))
                        .drawBehind {
                            if (modeGuided) {
                                val p = pulseFn()
                                val r = CornerRadius(10.dp.toPx())
                                drawRoundRect(primaryCol.copy(alpha = 0.10f + 0.16f * p), cornerRadius = r)
                                drawRoundRect(brandInkCol.copy(alpha = 0.45f + 0.55f * p), cornerRadius = r, style = Stroke(1.8.dp.toPx()))
                            }
                        }
                        .clickable(
                        interactionSource = remember { MutableInteractionSource() }, indication = null, enabled = interactionEnabled, role = Role.Tab) {
                        replay?.cancel(); replay = scope.launch { phase.snapTo(0f); phase.animateTo(1f, tween(620, easing = panelEasing)); phase.snapTo(0f) }; onMode(item)
                    }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        SiteIconMotion(glyph, item.label, Modifier.size(14.dp), ink) { if (modeGuided) maxOf(phase.value, pulseFn() * 0.4f) else phase.value }
                        Spacer(Modifier.height(2.dp))
                        Text(item.label, color = ink, fontSize = 10.sp, lineHeight = 12.sp, fontWeight = if (modeGuided) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
                    }
                }
            }
        }
        Spacer(Modifier.height(if (verticalPane) 12.dp else 6.dp))
        val activeShifts = if (mode == CalendarEditMode.ROTATION) emptyList()
        else (catalogOverride ?: ShiftRepository.shiftDefinitions.filter { it.workProfileId == ShiftRepository.activeWorkProfileId }.sortedChronologically())
        if (verticalPane) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (mode == CalendarEditMode.ROTATION) {
                    Text(
                        "Rotazioni disponibili",
                        color = TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 2.dp),
                    )
                    if (effectiveRotations.isEmpty()) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(surfCont)
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text("Nessuna rotazione nel profilo", color = TextSecondary, fontSize = 12.sp)
                            PanelButton("Nuova rotazione", "circle-plus", primary = true, height = 38.dp) {
                                onClose(); onNavigateToTurni(2)
                            }
                        }
                    } else {
                        effectiveRotations.forEach { rotation ->
                            val selected = rotation.id == rotationId
                            val outlineState = animateColorAsState(if (selected) brandInkCol else ObsidianBorderSubtle, tween(220), label = "vpRotationOutline")
                            val cardFillState = animateColorAsState(
                                if (selected) lerp(surfCont, primaryCol, if (dark) 0.18f else 0.12f)
                                else surfCont,
                                tween(220),
                                label = "vpRotationFill",
                            )
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .drawBehind {
                                        val r = CornerRadius(14.dp.toPx())
                                        drawRoundRect(cardFillState.value, cornerRadius = r)
                                        drawRoundRect(outlineState.value, cornerRadius = r, style = Stroke(if (selected) 2.dp.toPx() else 1.dp.toPx()))
                                    }
                                    .semantics { this.selected = selected }
                                    .bouncyClickable(enabled = interactionEnabled) { onRotation(rotation.id) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = rotation.name,
                                        color = TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (ShiftRepository.defaultRotationId == rotation.id) {
                                        Spacer(Modifier.width(6.dp))
                                        Box(
                                            Modifier
                                                .size(18.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color(currentTurniPalette.warning.fill)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            SiteIcon("star", "Rotazione predefinita", Modifier.size(12.dp), Color(currentTurniPalette.warning.ink))
                                        }
                                    }
                                    if (selected) {
                                        Spacer(Modifier.width(6.dp))
                                        SiteIcon("check", null, Modifier.size(14.dp), BrandInk)
                                    }
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    rotation.daySequence.take(10).forEach { id ->
                                        val def = id.takeIf { it.isNotBlank() }?.let { rotationDefinitions[it] }
                                        if (def != null) {
                                            val tone = shiftColorStyle(
                                                source = def.color,
                                                dark = dark,
                                                backdrop = surfCont,
                                                definitionId = def.id,
                                            )
                                            val code = def.shortCode.trim().ifBlank { getCompactShiftCode(def.id, def.shortCode) }.take(3)
                                            Box(
                                                Modifier
                                                    .height(18.dp)
                                                    .widthIn(min = 22.dp)
                                                    .clip(RoundedCornerShape(5.dp))
                                                    .background(tone.codeFill)
                                                    .padding(horizontal = 4.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = code,
                                                    color = tone.codeInk,
                                                    style = TextStyle(
                                                        fontSize = 8.sp,
                                                        lineHeight = 9.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                                                    ),
                                                    maxLines = 1,
                                                    softWrap = false,
                                                )
                                            }
                                        } else {
                                            Box(
                                                Modifier
                                                    .size(width = 22.dp, height = 18.dp)
                                                    .clip(RoundedCornerShape(5.dp))
                                                    .background(surf),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text("—", color = TextMuted, fontSize = 8.sp, fontWeight = FontWeight.Medium)
                                            }
                                        }
                                    }
                                    if (rotation.daySequence.size > 10) {
                                        Text(
                                            "+${rotation.daySequence.size - 10}",
                                            color = TextSecondary,
                                            fontSize = 10.sp,
                                            modifier = Modifier.align(Alignment.CenterVertically),
                                        )
                                    }
                                }
                                Text(
                                    "${rotation.daySequence.size} ${if (rotation.daySequence.size == 1) "giorno" else "giorni"}",
                                    color = TextSecondary,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        if (mode == CalendarEditMode.REPLACE) "Turni · Sostituisci" else "Turni · Aggiungi",
                        color = TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 2.dp),
                    )
                    if (activeShifts.isEmpty()) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(surfCont)
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text("Nessun turno nel profilo", color = TextSecondary, fontSize = 12.sp)
                            PanelButton("Crea un turno", "circle-plus", primary = true, height = 38.dp) {
                                onClose(); onNavigateToTurni(0)
                            }
                        }
                    } else {
                        activeShifts.chunked(2).forEach { rowDefs ->
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                rowDefs.forEach { def ->
                                    val selected = tool == null && brush == def.id
                                    val phase = remember { Animatable(0f) }
                                    val scope = rememberCoroutineScope()
                                    var replay by remember { mutableStateOf<Job?>(null) }
                                    val cardFill = if (selected) lerp(surfCont, def.color, if (dark) 0.22f else 0.14f) else surfCont
                                    val outlineColor = if (selected) def.color else ObsidianBorderSubtle
                                    Row(
                                        Modifier
                                            .weight(1f)
                                            .graphicsLayer {
                                                val tapP = kotlin.math.sin(phase.value * Math.PI).toFloat()
                                                val s = 1f + 0.04f * tapP
                                                scaleX = s; scaleY = s
                                            }
                                            .clip(RoundedCornerShape(14.dp))
                                            .drawBehind {
                                                val r = CornerRadius(14.dp.toPx())
                                                drawRoundRect(cardFill, cornerRadius = r)
                                                drawRoundRect(outlineColor, cornerRadius = r, style = Stroke(if (selected) 2.dp.toPx() else 1.dp.toPx()))
                                            }
                                            .semantics { this.selected = selected }
                                            .clickable(enabled = interactionEnabled) {
                                                replay?.cancel()
                                                replay = scope.launch { phase.snapTo(0f); phase.animateTo(1f, tween(520)); phase.snapTo(0f) }
                                                onBrush(def.id)
                                            }
                                            .padding(horizontal = 9.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Box(
                                            Modifier
                                                .size(36.dp, 32.dp)
                                                .clip(RoundedCornerShape(9.dp))
                                                .background(def.color),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                def.shortCode.ifBlank { getCompactShiftCode(def.id, def.shortCode) },
                                                color = catalogInk(def.color),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                textAlign = TextAlign.Center,
                                            )
                                        }
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                            Text(
                                                def.name,
                                                color = TextPrimary,
                                                fontSize = 12.sp,
                                                lineHeight = 15.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                def.timeRangeFormatted,
                                                color = TextSecondary,
                                                fontSize = 10.sp,
                                                lineHeight = 13.sp,
                                                style = TextStyle(fontFeatureSettings = "tnum"),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                                if (rowDefs.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            val (hintIcon, hintText, hintTint) = when {
                tool == "eraser" -> Triple("eraser", "Gomma attiva · Tocca un giorno per rimuovere i turni.", brandInkCol)
                tool == "bell" -> Triple("bell", "Reperibilità attiva · Tocca un giorno per attivarla o rimuoverla.", panelOncallInk)
                mode == CalendarEditMode.REPLACE -> Triple("swap", "Tocca un giorno sul calendario per sostituire il turno.", brandInkCol)
                mode == CalendarEditMode.ADD -> Triple("layers", "Tocca un giorno per aggiungere il turno senza rimuovere quelli esistenti.", brandInkCol)
                else -> Triple("rotation", "Tocca il giorno di inizio sul calendario per applicare la rotazione.", brandInkCol)
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(surfCont)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                SiteIcon(hintIcon, null, Modifier.size(16.dp), hintTint)
                Text(
                    text = hintText,
                    color = TextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
        val unclippedEntranceRow = entranceProvider != null && mode != CalendarEditMode.ROTATION && activeShifts.size <= 5
        Row(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .then(if (unclippedEntranceRow) Modifier else Modifier.horizontalScroll(rememberScrollState())),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            if (mode == CalendarEditMode.ROTATION) {
                effectiveRotations.forEach { rotation ->
                    val selected = rotation.id == rotationId
                    val rotGuided = highlightTarget?.rotationId == rotation.id
                    val outlineState = animateColorAsState(if (selected) brandInkCol else ObsidianBorderSubtle, tween(220), label = "rotationCardOutline")
                    val cardFillState = animateColorAsState(
                        if (selected) lerp(surfCont, primaryCol, if (dark) 0.16f else 0.10f)
                        else surfCont,
                        tween(220),
                        label = "rotationCardFill",
                    )
                    Column(
                        Modifier
                            .graphicsLayer {
                                val s = if (rotGuided) 1f + 0.03f * pulseFn() else 1f
                                scaleX = s; scaleY = s
                            }
                            .widthIn(min = 152.dp, max = 216.dp)
                            .width(IntrinsicSize.Max)
                            .height(58.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .drawBehind {
                                val r = CornerRadius(13.dp.toPx())
                                drawRoundRect(cardFillState.value, cornerRadius = r)
                                if (rotGuided) {
                                    val p = pulseFn()
                                    drawRoundRect(brandInkCol.copy(alpha = 0.5f + 0.5f * p), cornerRadius = r, style = Stroke(2.dp.toPx()))
                                } else {
                                    drawRoundRect(outlineState.value, cornerRadius = r, style = Stroke(if (selected) 2.dp.toPx() else 1.dp.toPx()))
                                }
                            }
                            .semantics { this.selected = selected }
                            .bouncyClickable(enabled = interactionEnabled) { onRotation(rotation.id) }
                            .padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = rotation.name,
                                color = TextPrimary,
                                style = TextStyle(
                                    fontSize = 11.sp,
                                    lineHeight = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (ShiftRepository.defaultRotationId == rotation.id) {
                                Spacer(Modifier.width(4.dp))
                                Box(
                                    Modifier
                                        .size(16.dp)
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(Color(currentTurniPalette.warning.fill)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    SiteIcon("star", "Rotazione predefinita", Modifier.size(11.dp), Color(currentTurniPalette.warning.ink))
                                }
                            }
                            if (selected) {
                                Spacer(Modifier.width(3.dp))
                                SiteIcon("check", null, Modifier.size(12.dp), BrandInk)
                            }
                        }
                        val previewDays = rotation.daySequence.take(7)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            if (previewDays.isNotEmpty()) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    previewDays.forEach { id ->
                                        val def = id.takeIf { it.isNotBlank() }?.let { rotationDefinitions[it] }
                                        if (def != null) {
                                            val tone = shiftColorStyle(
                                                source = def.color,
                                                dark = dark,
                                                backdrop = ObsidianSurfaceContainer,
                                                definitionId = def.id,
                                            )
                                            val code = def.shortCode.trim().ifBlank {
                                                getCompactShiftCode(def.id, def.shortCode)
                                            }.take(2)
                                            Box(
                                                Modifier
                                                    .size(width = 16.dp, height = 14.dp)
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(tone.codeFill),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = code,
                                                    color = tone.codeInk,
                                                    style = TextStyle(
                                                        fontSize = 7.sp,
                                                        lineHeight = 8.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        letterSpacing = (-0.2).sp,
                                                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                                                        lineHeightStyle = LineHeightStyle(
                                                            alignment = LineHeightStyle.Alignment.Center,
                                                            trim = LineHeightStyle.Trim.Both,
                                                        ),
                                                    ),
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    textAlign = TextAlign.Center,
                                                )
                                            }
                                        } else {
                                            Box(
                                                Modifier
                                                    .size(width = 16.dp, height = 14.dp)
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(ObsidianSurface),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = "—",
                                                    color = TextMuted,
                                                    style = TextStyle(
                                                        fontSize = 7.sp,
                                                        lineHeight = 8.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                                                        lineHeightStyle = LineHeightStyle(
                                                            alignment = LineHeightStyle.Alignment.Center,
                                                            trim = LineHeightStyle.Trim.Both,
                                                        ),
                                                    ),
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    textAlign = TextAlign.Center,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            Text(
                                text = "${rotation.daySequence.size} g",
                                color = TextSecondary,
                                style = TextStyle(
                                    fontSize = 9.sp,
                                    lineHeight = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(start = if (previewDays.isNotEmpty()) 4.dp else 0.dp),
                            )
                        }
                    }
                }
                if (effectiveRotations.isEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("Nessuna rotazione nel profilo", color = TextSecondary, fontSize = 12.sp)
                        PanelButton("Crea una rotazione", "circle-plus", primary = true, height = 34.dp) {
                            onClose(); onNavigateToTurni(2)
                        }
                    }
                }
            } else {
                if (activeShifts.isEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("Nessun turno nel profilo", color = TextSecondary, fontSize = 12.sp)
                        PanelButton("Crea un turno", "circle-plus", primary = true, height = 34.dp) {
                            onClose(); onNavigateToTurni(0)
                        }
                    }
                }
                activeShifts.forEachIndexed { brushIdx, def ->
                    val selected = tool==null && brush == def.id
                    val brushGuided = highlightTarget?.brushId == def.id
                    val phase=remember{Animatable(0f)};val scope=rememberCoroutineScope()
                    var replay by remember{mutableStateOf<Job?>(null)}
                    Box(Modifier
                        .graphicsLayer {
                            val tapP = kotlin.math.sin(phase.value * Math.PI).toFloat()
                            val p = if (brushGuided) maxOf(tapP, pulseFn()) else tapP
                            var s = 1f + (if (brushGuided) 0.08f * p else 0.06f * tapP)
                            if (entranceProvider != null) {
                                val tf = evaluateToolbarBrushEntrance(brushIdx, entranceProvider())
                                alpha = tf.alpha
                                translationX = tf.offsetXFraction * 96f * density
                                translationY = tf.offsetYFraction * 72f * density
                                rotationZ = tf.rotationZ
                                s *= tf.scale
                            }
                            scaleX = s; scaleY = s
                        }
                        .size(48.dp, 44.dp).clip(RoundedCornerShape(12.dp))
                        .drawBehind {
                            val r = CornerRadius(12.dp.toPx())
                            if (brushGuided) {
                                val p = pulseFn()
                                drawRoundRect(lerp(surfCont, def.color, 0.18f + 0.24f * p), cornerRadius = r)
                                drawRoundRect(brandInkCol.copy(alpha = 0.5f + 0.5f * p), cornerRadius = r, style = Stroke(2.2.dp.toPx()))
                            } else if (selected) {
                                drawRoundRect(lerp(surfCont, def.color, .2f), cornerRadius = r)
                                drawRoundRect(def.color, cornerRadius = r, style = Stroke(2.dp.toPx()))
                            } else {
                                drawRoundRect(surfCont, cornerRadius = r)
                            }
                        }
                        .clickable(enabled = interactionEnabled) { replay?.cancel();replay=scope.launch{phase.snapTo(0f);phase.animateTo(1f,tween(660));phase.snapTo(0f)};onBrush(def.id) }, contentAlignment = Alignment.Center) {
                        Box(Modifier.size(38.dp, 32.dp).clip(RoundedCornerShape(9.dp)).background(def.color), contentAlignment = Alignment.Center) {
                            Text(def.shortCode.ifBlank { getCompactShiftCode(def.id, def.shortCode) }, color = catalogInk(def.color),
                                fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
        }
    }
}

private sealed interface DayCardPage {
    data object Overview : DayCardPage
    data class SelectShift(val addSecondary: Boolean) : DayCardPage
    data class ShiftDetails(val shiftId: String) : DayCardPage
    data object Annotations : DayCardPage
    data class OnCallCallouts(
        val editingCalloutId: String? = null,
        val startInNewForm: Boolean = false,
        val isAvailability: Boolean = false,
    ) : DayCardPage
}

@Composable
internal fun NativeDayCard(
    date: LocalDate,
    onClose: () -> Unit,
    onFeedback: (ActionFeedback) -> Unit,
    onDateChange: (LocalDate) -> Unit = {},
    onDetailsActive: (Boolean) -> Unit = {},
    onNavigateToTurni: (Int) -> Unit = {},
    embedded: Boolean = false,
) {
    val defs = ShiftRepository.shiftDefinitions.associateBy { it.id }
    val shifts = ShiftRepository.getShiftsForDate(date)
        .filter { defs[it.shiftDefId]?.workProfileId == ShiftRepository.activeWorkProfileId }
        .sortedChronologically(defs)
    var page by remember(date) { mutableStateOf<DayCardPage>(DayCardPage.Overview) }
    BackHandler(enabled = page != DayCardPage.Overview) { page = DayCardPage.Overview }
    val holidays = ShiftRepository.holidaysForDate(date)
    val oncall = ShiftRepository.isOnCall(date)
    val extraInfo = ShiftRepository.getDayExtraInfo(date)
    val note = extraInfo.notes
    val callouts = extraInfo.onCallCallouts
    val availabilityCallouts = extraInfo.availabilityCallouts
    val dayTags = ShiftRepository.dayTags.filter { it.id in extraInfo.tagIds }
    val configuration = LocalConfiguration.current
    val isCompactWidth = configuration.screenWidthDp <= 380
    val isLandscapeCompact = configuration.screenHeightDp < 500
    val cardPadding = when {
        embedded -> 14.dp
        isCompactWidth -> 8.dp
        else -> 10.dp
    }
    val maxPanelHeight = when {
        embedded -> configuration.screenHeightDp.dp
        isLandscapeCompact -> (configuration.screenHeightDp - 80).coerceAtLeast(220).dp
        else -> (configuration.screenHeightDp - 176).coerceAtLeast(220).dp
    }
    val subPageOnClose: () -> Unit = if (embedded) { { page = DayCardPage.Overview } } else onClose
    val effectiveSubPageMaxHeight = if (embedded) configuration.screenHeightDp.dp else maxPanelHeight - cardPadding * 2
    val subPanel = page !is DayCardPage.Overview
    LaunchedEffect(subPanel) { onDetailsActive(subPanel) }
    DisposableEffect(Unit) { onDispose { onDetailsActive(false) } }
    // Single persistent card surface so page transitions never stack shadows or borders.
    Surface(
        modifier = if (embedded) Modifier.fillMaxSize() else Modifier.widthIn(max = 500.dp).fillMaxWidth(),
        shape = RoundedCornerShape(if (embedded) 24.dp else 23.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, if (embedded) ObsidianBorderSubtle else ObsidianBorder),
        shadowElevation = if (embedded) 0.dp else 12.dp,
    ) {
        AnimatedContent(
            targetState = page,
            contentAlignment = if (embedded) Alignment.TopCenter else Alignment.BottomCenter,
            transitionSpec = {
                val goingBack = targetState is DayCardPage.Overview && initialState !is DayCardPage.Overview
                val contentTransform = if (!goingBack) {
                    fadeIn(tween(180, easing = FastOutSlowInEasing)) +
                        slideInVertically(tween(240, easing = CubicBezierEasing(0.20f, 0.90f, 0.22f, 1f))) { it / 28 } togetherWith
                        fadeOut(tween(115, easing = FastOutLinearInEasing))
                } else {
                    fadeIn(tween(170, easing = FastOutSlowInEasing)) +
                        slideInVertically(tween(220, easing = CubicBezierEasing(0.20f, 0.90f, 0.22f, 1f))) { -it / 32 } togetherWith
                        fadeOut(tween(110, easing = FastOutLinearInEasing))
                }
                contentTransform using SizeTransform(clip = true) { _, _ ->
                    spring(dampingRatio = 0.88f, stiffness = 420f)
                }
            },
            label = "daySheetPage",
        ) { currentPage ->
            Column(
                (if (embedded) Modifier.fillMaxSize() else Modifier.fillMaxWidth().heightIn(max = maxPanelHeight))
                    .padding(cardPadding),
            ) {
                when (currentPage) {
                    is DayCardPage.SelectShift -> {
                        SelectShiftContent(
                            date = date,
                            addSecondary = currentPage.addSecondary,
                            onBack = { page = DayCardPage.Overview },
                            onClose = subPageOnClose,
                            onChoose = { id ->
                                if (currentPage.addSecondary) ShiftRepository.addSecondaryShift(date, id)
                                else ShiftRepository.replaceShift(date, id)
                                onFeedback(ActionFeedback(if (currentPage.addSecondary) "Turno aggiunto" else "Turno aggiornato", false))
                                page = DayCardPage.Overview
                            },
                            onNavigateToTurni = { tab ->
                                onClose()
                                onNavigateToTurni(tab)
                            },
                        )
                    }
                    is DayCardPage.Annotations -> {
                        DayAnnotationsContent(date, effectiveSubPageMaxHeight, onBack = { page = DayCardPage.Overview }, onClose = subPageOnClose, onFeedback = onFeedback)
                    }
                    is DayCardPage.ShiftDetails -> {
                        val targetShift = shifts.firstOrNull { it.id == currentPage.shiftId }
                        if (targetShift == null) {
                            LaunchedEffect(currentPage.shiftId) { page = DayCardPage.Overview }
                        } else {
                            ShiftDetailsContent(
                                date = date,
                                shift = targetShift,
                                maxHeight = effectiveSubPageMaxHeight,
                                onBack = { page = DayCardPage.Overview },
                                onClose = subPageOnClose,
                                onFeedback = onFeedback,
                            )
                        }
                    }
                    is DayCardPage.OnCallCallouts -> {
                        val activeCallouts = if (currentPage.isAvailability) availabilityCallouts else callouts
                        OnCallCalloutsContent(
                            date = date,
                            callouts = activeCallouts,
                            initialEditingCalloutId = currentPage.editingCalloutId,
                            initialStartInNewForm = currentPage.startInNewForm,
                            isAvailability = currentPage.isAvailability,
                            maxHeight = effectiveSubPageMaxHeight,
                            onBack = { page = DayCardPage.Overview },
                            onClose = subPageOnClose,
                            onFeedback = onFeedback,
                        )
                    }
                    is DayCardPage.Overview -> {
                        Row(Modifier.fillMaxWidth().heightIn(min = if (embedded) 38.dp else 34.dp), verticalAlignment = Alignment.CenterVertically) {
                            PanelIcon("chevron-left", "Giorno precedente", { onDateChange(date.minusDays(1)) })
                            Text(panelDate(date, true), color = TextPrimary, fontSize = if (embedded) 15.sp else 14.sp, lineHeight = if (embedded) 20.sp else 18.sp,
                                fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1,
                                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            PanelIcon("chevron-right", "Giorno successivo", { onDateChange(date.plusDays(1)) })
                            if (!embedded) {
                                PanelIcon("x", "Chiudi dettaglio", onClose)
                            }
                        }
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = embedded)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            key(date) {
                                Text("${shifts.size} ${if (shifts.size == 1) "turno" else "turni"}", color = TextSecondary,
                                    fontSize = 10.sp, lineHeight = 14.sp, modifier = Modifier.padding(start = 2.dp, bottom = 5.dp))
                                if (holidays.isNotEmpty()) {
                                    val tone = Color(holidayDayColor(TurniThemeState.dark))
                                    Row(Modifier.fillMaxWidth().padding(bottom = 7.dp).clip(RoundedCornerShape(11.dp))
                                        .background(tone.copy(alpha = if (TurniThemeState.dark) .09f else .06f)).padding(horizontal = 9.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        SiteIcon("calendar", null, Modifier.size(17.dp), tint = tone)
                                        Column(Modifier.weight(1f)) {
                                            Text("Festività", color = TextSecondary, fontSize = 9.sp, lineHeight = 12.sp)
                                            Text(holidays.joinToString(" · ") { it.name }, color = TextPrimary, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium)
                                        }
                                    }
                                }
                                val restAlerts = ShiftRepository.minimumRestAlerts.filter { warning -> warning.date == date && shifts.any { it.id == warning.nextId } }
                                val consecutiveAlert = ShiftRepository.consecutiveShiftAlerts.firstOrNull { alert -> alert.date == date && alert.workProfileId == ShiftRepository.activeWorkProfileId }
                                var lastConsecutiveAlert by remember { mutableStateOf(consecutiveAlert) }
                                if (consecutiveAlert != null) lastConsecutiveAlert = consecutiveAlert
                                Column(Modifier.fillMaxWidth()) {
                                    if (restAlerts.isNotEmpty()) {
                                        val warning = currentTurniPalette.warning
                                        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(12.dp))
                                            .background(Color(warning.fill)).border(1.dp, Color(warning.ink).copy(alpha = .28f), RoundedCornerShape(12.dp))
                                            .padding(10.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            SiteIcon("alert-triangle", null, Modifier.padding(top = 1.dp).size(18.dp), Color(warning.ink))
                                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                Text("Riposo minimo non rispettato", color = Color(warning.ink), fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
                                                restAlerts.forEach { Text(it.description, color = Color(warning.ink), fontSize = 11.sp, lineHeight = 15.sp) }
                                            }
                                        }
                                    }
                                    AnimatedVisibility(
                                        visible = consecutiveAlert != null,
                                        enter = fadeIn(tween(220)) + expandVertically(tween(260, easing = panelEasing)),
                                        exit = fadeOut(tween(150)) + shrinkVertically(tween(200)),
                                    ) {
                                        lastConsecutiveAlert?.let { alert ->
                                            val warning = currentTurniPalette.warning
                                            Row(
                                                Modifier
                                                    .fillMaxWidth()
                                                    .padding(bottom = 8.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(Color(warning.fill))
                                                    .border(1.dp, Color(warning.ink).copy(alpha = .28f), RoundedCornerShape(12.dp))
                                                    .padding(10.dp),
                                                verticalAlignment = Alignment.Top,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                SiteIcon("clock", null, Modifier.padding(top = 1.dp).size(18.dp), Color(warning.ink))
                                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                    Text("Turni consecutivi superati", color = Color(warning.ink), fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
                                                    Text(alert.description, color = Color(warning.ink), fontSize = 11.sp, lineHeight = 15.sp)
                                                }
                                            }
                                        }
                                    }
                                    if (shifts.isEmpty()) Text("Nessun turno assegnato", color = TextSecondary, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 2.dp, vertical = 12.dp))
                                    shifts.forEach { shift -> key(shift.id) {
                                        NativeDayShiftRow(date, shift, onDetails = { page = DayCardPage.ShiftDetails(shift.id) }, onFeedback = onFeedback)
                                    } }
                                    AnimatedVisibility(
                                        visible = oncall || callouts.isNotEmpty(),
                                        enter = fadeIn(tween(200)) + expandVertically(tween(240, easing = panelEasing)),
                                        exit = fadeOut(tween(140)) + shrinkVertically(tween(180)),
                                    ) {
                                        Column(
                                            Modifier
                                                .fillMaxWidth()
                                                .padding(top = 2.dp, bottom = 6.dp)
                                                .animateContentSize(tween(240, easing = panelEasing))
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(panelOncallSurface)
                                                .border(1.dp, panelOncallInk.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            if (callouts.isEmpty()) {
                                                Row(
                                                    Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    SiteIcon("bell", null, Modifier.size(16.dp), tint = panelOncallInk)
                                                    Column(Modifier.weight(1f)) {
                                                        Text(
                                                            "Reperibile",
                                                            color = TextPrimary,
                                                            fontSize = 12.sp,
                                                            lineHeight = 15.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            maxLines = 1,
                                                        )
                                                        Text(
                                                            "Nessun intervento",
                                                            color = TextSecondary,
                                                            fontSize = 11.sp,
                                                            lineHeight = 14.sp,
                                                            maxLines = 1,
                                                        )
                                                    }
                                                    Box(
                                                        Modifier
                                                            .clip(RoundedCornerShape(9.dp))
                                                            .background(ObsidianSurface)
                                                            .bouncyClickable {
                                                                page = DayCardPage.OnCallCallouts(startInNewForm = true)
                                                            }
                                                            .padding(horizontal = 9.dp, vertical = 5.dp),
                                                    ) {
                                                        Text(
                                                            "+ Intervento",
                                                            color = panelOncallInk,
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            maxLines = 1,
                                                        )
                                                    }
                                                }
                                            } else {
                                                Row(
                                                    Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                                ) {
                                                    SiteIcon("phone-call", null, Modifier.size(15.dp), tint = panelOncallInk)
                                                    Text(
                                                        "Reperibilità · ${callouts.size} ${if (callouts.size == 1) "intervento" else "interventi"}",
                                                        color = TextPrimary,
                                                        fontSize = 12.sp,
                                                        lineHeight = 16.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        modifier = Modifier.weight(1f),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    Box(
                                                        Modifier
                                                            .clip(RoundedCornerShape(9.dp))
                                                            .background(ObsidianSurface)
                                                            .bouncyClickable {
                                                                page = DayCardPage.OnCallCallouts(startInNewForm = true)
                                                            }
                                                            .padding(horizontal = 9.dp, vertical = 5.dp),
                                                    ) {
                                                        Text(
                                                            "+ Intervento",
                                                            color = panelOncallInk,
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            maxLines = 1,
                                                        )
                                                    }
                                                }
                                                callouts.forEachIndexed { idx, callout ->
                                                    key(callout.id) {
                                                        Column(
                                                            Modifier
                                                                .fillMaxWidth()
                                                                .clip(RoundedCornerShape(10.dp))
                                                                .background(ObsidianSurface)
                                                                .clickable {
                                                                    page = DayCardPage.OnCallCallouts(editingCalloutId = callout.id)
                                                                }
                                                                .padding(start = 8.dp, top = 6.dp, bottom = 6.dp, end = 6.dp),
                                                            verticalArrangement = Arrangement.spacedBy(3.dp),
                                                        ) {
                                                            Row(
                                                                Modifier.fillMaxWidth(),
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                            ) {
                                                                val calloutTitle = when {
                                                                    callout.startTime != null && callout.endTime != null ->
                                                                        "Intervento ${callout.startTime} – ${callout.endTime}"
                                                                    callout.callTime != null ->
                                                                        "Intervento ${callout.callTime}"
                                                                    else -> "Intervento #${idx + 1}"
                                                                }
                                                                Text(
                                                                    calloutTitle,
                                                                    color = TextPrimary,
                                                                    fontSize = 12.sp,
                                                                    lineHeight = 16.sp,
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis,
                                                                    modifier = Modifier.weight(1f),
                                                                )
                                                                if (callout.overtimeHours > 0f) {
                                                                    DetailPill(
                                                                        "+${formatOvertime(callout.overtimeHours)}",
                                                                        panelOvertimeInk,
                                                                        panelOvertimeSurface,
                                                                    )
                                                                } else {
                                                                    DetailPill(
                                                                        "0 h · Senza straord.",
                                                                        TextSecondary,
                                                                        ObsidianSurfaceContainer,
                                                                    )
                                                                }
                                                                PanelIcon(
                                                                    name = "trash",
                                                                    label = "Elimina intervento",
                                                                    onClick = {
                                                                        ShiftRepository.removeOnCallCallout(date, callout.id)
                                                                        onFeedback(ActionFeedback("Intervento eliminato", true))
                                                                    },
                                                                    width = 32.dp,
                                                                    height = 32.dp,
                                                                    glyphSize = 15.dp,
                                                                    tint = panelDanger,
                                                                    background = ObsidianSurfaceContainer,
                                                                )
                                                            }
                                                            if (callout.notes.isNotBlank()) {
                                                                Text(
                                                                    callout.notes,
                                                                    color = TextSecondary,
                                                                    fontSize = 11.sp,
                                                                    lineHeight = 14.sp,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis,
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    AnimatedVisibility(
                                        visible = availabilityCallouts.isNotEmpty(),
                                        enter = fadeIn(tween(200)) + expandVertically(tween(240, easing = panelEasing)),
                                        exit = fadeOut(tween(140)) + shrinkVertically(tween(180)),
                                    ) {
                                        val availTone = currentTurniPalette.success
                                        val availSurface = Color(availTone.fill)
                                        val availInk = Color(availTone.ink)
                                        val availEdge = Color(availTone.edge)
                                        Column(
                                            Modifier
                                                .fillMaxWidth()
                                                .padding(top = 2.dp, bottom = 6.dp)
                                                .animateContentSize(tween(240, easing = panelEasing))
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(availSurface)
                                                .border(1.dp, availEdge.copy(alpha = 0.40f), RoundedCornerShape(14.dp))
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Row(
                                                Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                            ) {
                                                SiteIcon("phone-call", null, Modifier.size(15.dp), tint = availInk)
                                                Text(
                                                    "Disponibilità · ${availabilityCallouts.size} ${if (availabilityCallouts.size == 1) "chiamata" else "chiamate"}",
                                                    color = TextPrimary,
                                                    fontSize = 12.sp,
                                                    lineHeight = 16.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.weight(1f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Box(
                                                    Modifier
                                                        .clip(RoundedCornerShape(9.dp))
                                                        .background(ObsidianSurface)
                                                        .bouncyClickable {
                                                            page = DayCardPage.OnCallCallouts(startInNewForm = true, isAvailability = true)
                                                        }
                                                        .padding(horizontal = 9.dp, vertical = 5.dp),
                                                ) {
                                                    Text(
                                                        "+ Chiamata",
                                                        color = availInk,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                    )
                                                }
                                            }
                                            availabilityCallouts.forEachIndexed { idx, callout ->
                                                key(callout.id) {
                                                    Column(
                                                        Modifier
                                                            .fillMaxWidth()
                                                            .clip(RoundedCornerShape(10.dp))
                                                            .background(ObsidianSurface)
                                                            .clickable {
                                                                page = DayCardPage.OnCallCallouts(editingCalloutId = callout.id, isAvailability = true)
                                                            }
                                                            .padding(start = 8.dp, top = 6.dp, bottom = 6.dp, end = 6.dp),
                                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                                    ) {
                                                        Row(
                                                            Modifier.fillMaxWidth(),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                        ) {
                                                            val calloutTitle = when {
                                                                callout.startTime != null && callout.endTime != null ->
                                                                    "Intervento ${callout.startTime} – ${callout.endTime}"
                                                                callout.callTime != null ->
                                                                    "Chiamata ${callout.callTime}"
                                                                else -> "Chiamata #${idx + 1}"
                                                            }
                                                            Text(
                                                                calloutTitle,
                                                                color = TextPrimary,
                                                                fontSize = 12.sp,
                                                                lineHeight = 16.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                style = TextStyle(fontFeatureSettings = "tnum"),
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                                modifier = Modifier.weight(1f),
                                                            )
                                                            if (callout.overtimeHours > 0f) {
                                                                DetailPill(
                                                                    "+${formatOvertime(callout.overtimeHours)}",
                                                                    panelOvertimeInk,
                                                                    panelOvertimeSurface,
                                                                )
                                                            } else {
                                                                DetailPill(
                                                                    "0 h · Senza straord.",
                                                                    TextSecondary,
                                                                    ObsidianSurfaceContainer,
                                                                )
                                                            }
                                                            PanelIcon(
                                                                name = "trash",
                                                                label = "Elimina chiamata in disponibilità",
                                                                onClick = {
                                                                    ShiftRepository.removeAvailabilityCallout(date, callout.id)
                                                                    onFeedback(ActionFeedback("Chiamata in disponibilità eliminata", true))
                                                                },
                                                                width = 32.dp,
                                                                height = 32.dp,
                                                                glyphSize = 15.dp,
                                                                tint = panelDanger,
                                                                background = ObsidianSurfaceContainer,
                                                            )
                                                        }
                                                        if (callout.notes.isNotBlank()) {
                                                            Text(
                                                                callout.notes,
                                                                color = TextSecondary,
                                                                fontSize = 11.sp,
                                                                lineHeight = 14.sp,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    NativeNotePreview(note, "Nota della giornata")
                                }
                            }
                        }
                        if (dayTags.isNotEmpty()) {
                            FlowRow(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp)
                                    .heightIn(max = 56.dp)
                                    .verticalScroll(rememberScrollState())
                                    .bouncyClickable { page = DayCardPage.Annotations },
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                dayTags.forEach { DayTagChip(it, selected = true, compact = true) }
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(top = 6.dp).heightIn(min = 36.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            val hasAvailability = availabilityCallouts.isNotEmpty()
                            val availTone = currentTurniPalette.success
                            val availInk = if (hasAvailability) Color(availTone.ink) else TextPrimary
                            val availBg = if (hasAvailability) Color(availTone.fill) else ObsidianSurfaceContainer
                            Row(
                                modifier = Modifier
                                    .heightIn(min = 36.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(availBg)
                                    .bouncyClickable {
                                        page = DayCardPage.OnCallCallouts(startInNewForm = true, isAvailability = true)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                SiteIcon("phone-call", "Chiamata in disponibilità", Modifier.size(16.dp), tint = availInk)
                                Text(
                                    text = "Disponibilità",
                                    color = availInk,
                                    fontSize = 11.5.sp,
                                    lineHeight = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            PanelIcon("notebook", "Note ed etichette della giornata", { page = DayCardPage.Annotations }, width = 44.dp, height = 36.dp,
                                glyphSize = 18.dp, tint = if (note.isNotBlank() || dayTags.isNotEmpty()) BrandInk else TextPrimary,
                                background = ObsidianSurfaceContainer, activeDot = note.isNotBlank() || dayTags.isNotEmpty())
                            PanelIcon("bell", "Reperibilità della giornata", {
                                ShiftRepository.setDayOnCallManual(date, !oncall)
                                onFeedback(ActionFeedback(if (oncall) "Reperibilità rimossa" else "Reperibilità attivata", oncall))
                            }, width = 44.dp, height = 36.dp, glyphSize = 18.dp,
                                tint = if (oncall) panelOncallInk else TextPrimary,
                                background = if (oncall) panelOncallSurface else ObsidianSurfaceContainer)
                        }
                        Row(Modifier.fillMaxWidth().padding(top = if (isLandscapeCompact) 8.dp else 13.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (shifts.isNotEmpty()) PanelButton(if (shifts.size > 1) "Cambia turni" else "Cambia turno", "swap",
                                modifier = Modifier.weight(1f), onClick = { page = DayCardPage.SelectShift(false) })
                            PanelButton("Aggiungi turno", "circle-plus", true, Modifier.weight(1f)) { page = DayCardPage.SelectShift(true) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NativeDayShiftRow(date: LocalDate, shift: AssignedShift, onDetails: () -> Unit, onFeedback: (ActionFeedback) -> Unit) {
    val def = ShiftRepository.getShiftDefinition(shift.shiftDefId) ?: return
    val narrow = LocalConfiguration.current.screenWidthDp <= 310
    val hasOvertime = shift.overtimeHours > 0
    val hasPermission = shift.permissionHours > 0f
    val hasNote = shift.notes.isNotBlank()
    val warning = currentTurniPalette.warning
    val gearColor = when {
        hasOvertime -> panelOvertimeInk
        hasPermission -> Color(warning.ink)
        else -> TextPrimary
    }
    val gearBackground = when {
        hasOvertime -> panelOvertimeSurface
        hasPermission -> Color(warning.fill)
        else -> ObsidianSurface
    }
    val tools: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            PanelIcon("settings", "Informazioni turno ${def.name}", onDetails, tint = gearColor, background = gearBackground, activeDot = hasNote, dotTint=ObsidianPrimary)
            PanelIcon("plane", "Trasferta turno ${def.name}", {
                ShiftRepository.toggleShiftTrasferta(date, shift.id)
                onFeedback(ActionFeedback(if (shift.isTrasferta) "Trasferta rimossa" else "Trasferta aggiunta", shift.isTrasferta))
            }, modifier=Modifier.border(if(shift.isTrasferta)1.dp else 0.dp,if(shift.isTrasferta)panelTravelInk.copy(alpha=.6f)else Color.Transparent,RoundedCornerShape(10.dp)),
                tint = if (shift.isTrasferta) panelTravelInk else TextPrimary, background = if (shift.isTrasferta) panelTravelSurface else ObsidianSurface)
            PanelIcon("trash", "Elimina turno ${def.name}", {
                ShiftRepository.removeAssignedShift(date, shift.id); onFeedback(ActionFeedback("Turno eliminato", true))
            }, tint = panelDanger, background = ObsidianSurface)
        }
    }
    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(RoundedCornerShape(14.dp))
        .background(ObsidianSurfaceContainer).padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(def.color), contentAlignment = Alignment.Center) {
                    Text(def.shortCode.ifBlank { getCompactShiftCode(def.id, def.shortCode) }, color = catalogInk(def.color),
                        fontSize = 10.sp, lineHeight = 11.sp, fontWeight = FontWeight.Bold, maxLines = 2, textAlign = TextAlign.Center)
                }
                Column(Modifier.weight(1f)) {
                    Text(def.name, color = TextPrimary, fontSize = 14.sp, lineHeight = 19.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (def.isAllDay) "Tutto il giorno" else "${shift.customStartTime ?: def.startTime} – ${shift.customEndTime ?: def.endTime}",
                        color = TextSecondary, fontSize = 11.sp, lineHeight = 15.sp, maxLines = 1)
                }
            }
            if (!narrow) tools()
        }
        if (narrow) Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            NativeShiftExtraChips(shift, def, Modifier.weight(1f), vertical = true)
            tools()
        } else NativeShiftExtraChips(shift, def, Modifier.fillMaxWidth())
    }
}

@Composable
private fun NativeShiftExtraChips(
    shift: AssignedShift,
    def: ShiftDefinition,
    modifier: Modifier = Modifier,
    vertical: Boolean = false,
) {
    Column(modifier) {
        val displayStartTime = remember(shift, def) { resolvedShiftDisplayStartTime(shift, def) }
        val displayExitTime = remember(shift, def) { resolvedShiftDisplayExitTime(shift, def) }
        val hasExtra = shift.overtimeHours > 0f || shift.permissionHours > 0f || displayStartTime != null || displayExitTime != null
        if(hasExtra) {
            val warning = currentTurniPalette.warning
            val contents: @Composable () -> Unit = {
                if (shift.overtimeHours > 0f) DetailPill("+${formatOvertime(shift.overtimeHours)}", panelOvertimeInk, panelOvertimeSurface)
                if (shift.permissionHours > 0f) DetailPill(
                    "−${formatOvertime(shift.permissionHours)}",
                    Color(warning.ink),
                    Color(warning.fill),
                )
                displayStartTime?.let { DetailPill("Inizio $it", BrandInk, ObsidianSurface) }
                displayExitTime?.let { DetailPill("Fine $it", BrandInk, ObsidianSurface) }
            }
            if (vertical) Column(verticalArrangement = Arrangement.spacedBy(3.dp)) { contents() }
            else FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { contents() }
        }
        NativeNotePreview(shift.notes, "Nota del turno")
    }
}

@Composable
private fun NativeNotePreview(note:String,label:String) {
    if(note.isNotBlank()) {
        Row(Modifier.fillMaxWidth().padding(top=7.dp).clip(RoundedCornerShape(10.dp))
            .background(ObsidianPrimarySubtle).padding(9.dp),horizontalArrangement=Arrangement.spacedBy(7.dp)) {
            SiteIcon("message",label,Modifier.size(16.dp),tint=BrandInk)
            Text(note,color=TextPrimary,fontSize=12.sp,lineHeight=17.sp,modifier=Modifier.weight(1f))
        }
    }
}

@Composable
private fun DetailPill(text: String, color: Color, background: Color) {
    Text(text, color = color, fontSize = 10.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(background).padding(horizontal = 6.dp, vertical = 4.dp))
}

/** One floating, opaque surface; the existing day surface is hidden while this is open. */
@Composable
internal fun NativeBottomDialog(onClose: () -> Unit, bottomInset: Dp = 96.dp, dimAmount: Float = 0f,
    scrollContent: Boolean = true, content: @Composable ColumnScope.(close: () -> Unit) -> Unit) {
    var visible by remember { mutableStateOf(false) }; var closing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val close = { if (!closing) { closing = true; scope.launch { visible = false; delay(260); onClose() } }; Unit }
    LaunchedEffect(Unit) { visible = true }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        val dark = TurniThemeState.dark
        DisposableEffect(view, dark, dimAmount) {
            // Apply immediately and after attachment: showing a dialog can reset its initial system-bar flags.
            val applyChrome = Runnable {
                val window = (view as? DialogWindowProvider)?.window
                    ?: (view.parent as? DialogWindowProvider)?.window
                window?.let {
                    it.setLayout(
                        android.view.WindowManager.LayoutParams.MATCH_PARENT,
                        android.view.WindowManager.LayoutParams.MATCH_PARENT,
                    )
                    it.setDimAmount(dimAmount)
                    it.addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS or
                        android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        android.view.WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR)
                    WindowCompat.setDecorFitsSystemWindows(it, false)
                    it.clearFlags(android.view.WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS or
                        android.view.WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION)
                    it.statusBarColor = android.graphics.Color.TRANSPARENT
                    it.navigationBarColor = android.graphics.Color.TRANSPARENT
                    WindowCompat.getInsetsController(it, it.decorView).apply {
                        isAppearanceLightStatusBars = !dark
                        isAppearanceLightNavigationBars = !dark
                    }
                }
            }
            applyChrome.run()
            view.post(applyChrome)
            onDispose { view.removeCallbacks(applyChrome) }
        }

        val configuration = LocalConfiguration.current
        val isCompactWidth = configuration.screenWidthDp <= 380
        val isLandscapeCompact = configuration.screenHeightDp < 500
        val dialogHorizontalPadding = if (isCompactWidth) 8.dp else 17.dp
        val dialogContentPadding = if (isCompactWidth) 10.dp else 14.dp
        Box(Modifier.fillMaxSize().then(if (bottomInset > 0.dp) Modifier.statusBarsPadding() else Modifier).navigationBarsPadding().imePadding(), contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = close))
            AnimatedVisibility(visible,
                enter = slideInVertically(tween(520, easing = CubicBezierEasing(.2f, .85f, .2f, 1f))) { it / 3 } + fadeIn(tween(380)),
                exit = slideOutVertically(tween(240, easing = panelEasing)) { it / 3 } + fadeOut(tween(220)),
                modifier = Modifier.widthIn(max = 500.dp).fillMaxWidth().padding(horizontal = dialogHorizontalPadding).keyboardAwarePanelClearance(bottomInset)) {
                val maxDialogHeight = when {
                    isLandscapeCompact -> (configuration.screenHeightDp - 110).coerceAtLeast(180).dp
                    bottomInset > 0.dp -> minOf(560, (configuration.screenHeightDp - 176).coerceAtLeast(220)).dp
                    else -> minOf(620, (configuration.screenHeightDp - 100).coerceAtLeast(240)).dp
                }
                Surface(Modifier.fillMaxWidth().heightIn(max = maxDialogHeight),
                    shape = RoundedCornerShape(23.dp), color = ObsidianSurface, border = BorderStroke(1.dp, ObsidianBorder), shadowElevation = 12.dp) {
                    Column(Modifier.padding(dialogContentPadding).then(if (scrollContent) Modifier.verticalScroll(rememberScrollState()) else Modifier)) { content(close) }
                }
            }
        }
    }
}

private fun shiftSpanMinutes(start: LocalTime, end: LocalTime): Long {
    val startMin = start.toSecondOfDay() / 60L
    val endMin = end.toSecondOfDay() / 60L
    val diff = Math.floorMod(endMin - startMin, 1440L)
    return if (diff == 0L) 1440L else diff
}

private fun breakStartOffsetMinutes(
    start: LocalTime,
    totalSpanMin: Long,
    breakMinutes: Int,
    breakStartTime: String?,
): Long {
    val explicit = breakStartTime?.let { raw ->
        runCatching { LocalTime.parse(raw) }.getOrNull()?.let { brk ->
            Math.floorMod(brk.toSecondOfDay() / 60L - start.toSecondOfDay() / 60L, 1440L)
        }
    }
    return explicit ?: ((totalSpanMin - breakMinutes.coerceAtLeast(0)) / 2L).coerceAtLeast(0L)
}

internal data class ActualExitEvaluation(
    val overtimeHours: Float,
    val permissionHours: Float,
    val valid: Boolean,
)

internal fun evaluateActualExitTime(
    startTime: String,
    endTime: String,
    breakMinutes: Int,
    breakStartTime: String?,
    chosenExitTime: String,
    baseDurationMinutes: Long,
    baseHours: Float,
): ActualExitEvaluation {
    val start = runCatching { LocalTime.parse(startTime.trim()) }.getOrNull()
        ?: return ActualExitEvaluation(0f, 0f, false)
    val end = runCatching { LocalTime.parse(endTime.trim()) }.getOrNull()
        ?: return ActualExitEvaluation(0f, 0f, false)
    val chosen = runCatching { LocalTime.parse(chosenExitTime.trim()) }.getOrNull()
        ?: return ActualExitEvaluation(0f, 0f, false)
    if (chosen == end) return ActualExitEvaluation(0f, 0f, true)
    val spanMin = shiftSpanMinutes(start, end)
    val startMin = start.toSecondOfDay() / 60L
    val endMin = end.toSecondOfDay() / 60L
    val chosenMin = chosen.toSecondOfDay() / 60L
    val fromStart = Math.floorMod(chosenMin - startMin, 1440L)
    if (fromStart < spanMin) {
        val perm = calculatePermissionFromExitTime(
            startTime = startTime.trim(),
            endTime = endTime.trim(),
            breakMinutes = breakMinutes,
            breakStartTime = breakStartTime,
            chosenExitTime = chosenExitTime.trim(),
            baseDurationMinutes = baseDurationMinutes,
            baseHours = baseHours,
        )
        return ActualExitEvaluation(overtimeHours = 0f, permissionHours = perm, valid = true)
    }
    val afterEnd = Math.floorMod(chosenMin - endMin, 1440L)
    return if (afterEnd in 1..960) {
        ActualExitEvaluation(overtimeHours = afterEnd / 60f, permissionHours = 0f, valid = true)
    } else {
        ActualExitEvaluation(0f, 0f, false)
    }
}

internal fun calculatePermissionFromExitTime(
    startTime: String,
    endTime: String,
    breakMinutes: Int,
    breakStartTime: String?,
    chosenExitTime: String,
    baseDurationMinutes: Long,
    baseHours: Float,
): Float {
    if (baseDurationMinutes <= 0L || baseHours <= 0f) return 0f
    val start = runCatching { LocalTime.parse(startTime.trim()) }.getOrNull() ?: return 0f
    val end = runCatching { LocalTime.parse(endTime.trim()) }.getOrNull() ?: return 0f
    val chosen = runCatching { LocalTime.parse(chosenExitTime.trim()) }.getOrNull() ?: return 0f
    val totalSpanMin = shiftSpanMinutes(start, end)
    val elapsed = Math.floorMod(chosen.toSecondOfDay() / 60L - start.toSecondOfDay() / 60L, 1440L)
    val breakTaken = if (breakMinutes > 0) {
        val breakStartOffset = breakStartOffsetMinutes(start, totalSpanMin, breakMinutes, breakStartTime)
        (elapsed - breakStartOffset).coerceIn(0L, breakMinutes.toLong())
    } else 0L
    val workedUntilChosenMin = (elapsed - breakTaken).coerceAtLeast(0L)
    return ((baseDurationMinutes - workedUntilChosenMin) / 60f).coerceIn(0f, baseHours)
}

private fun permissionExitTimeString(
    startTime: String,
    endTime: String,
    breakMinutes: Int,
    breakStartTime: String?,
    permissionHours: Float,
    baseDurationMinutes: Long,
): String? {
    if (baseDurationMinutes <= 0L) return endTime
    val start = runCatching { LocalTime.parse(startTime.trim()) }.getOrNull() ?: return null
    val end = runCatching { LocalTime.parse(endTime.trim()) }.getOrNull() ?: return null
    val permMin = (permissionHours.coerceAtLeast(0f) * 60f).roundToInt().toLong()
    if (permMin <= 0L) return end.format(DateTimeFormatter.ofPattern("HH:mm"))
    val targetWorked = (baseDurationMinutes - permMin).coerceIn(0L, baseDurationMinutes)
    val totalSpanMin = shiftSpanMinutes(start, end)
    val offset = if (breakMinutes > 0) {
        val breakStartOffset = breakStartOffsetMinutes(start, totalSpanMin, breakMinutes, breakStartTime)
        if (targetWorked <= breakStartOffset) targetWorked else targetWorked + breakMinutes
    } else targetWorked
    return start.plusMinutes(offset).format(DateTimeFormatter.ofPattern("HH:mm"))
}

internal fun evaluateActualStartTime(
    startTime: String,
    endTime: String,
    breakMinutes: Int,
    breakStartTime: String?,
    chosenStartTime: String,
    baseDurationMinutes: Long,
    baseHours: Float,
): ActualExitEvaluation {
    val start = runCatching { LocalTime.parse(startTime.trim()) }.getOrNull()
        ?: return ActualExitEvaluation(0f, 0f, false)
    val end = runCatching { LocalTime.parse(endTime.trim()) }.getOrNull()
        ?: return ActualExitEvaluation(0f, 0f, false)
    val chosen = runCatching { LocalTime.parse(chosenStartTime.trim()) }.getOrNull()
        ?: return ActualExitEvaluation(0f, 0f, false)
    if (chosen == start) return ActualExitEvaluation(0f, 0f, true)
    val spanMin = shiftSpanMinutes(start, end)
    val startMin = start.toSecondOfDay() / 60L
    val chosenMin = chosen.toSecondOfDay() / 60L
    val afterStart = Math.floorMod(chosenMin - startMin, 1440L)
    if (afterStart < spanMin) {
        val breakSkipped = if (breakMinutes > 0) {
            val breakStartOffset = breakStartOffsetMinutes(start, spanMin, breakMinutes, breakStartTime)
            (afterStart - breakStartOffset).coerceIn(0L, breakMinutes.toLong())
        } else 0L
        val permHours = ((afterStart - breakSkipped).coerceAtLeast(0L) / 60f).coerceIn(0f, baseHours)
        return ActualExitEvaluation(overtimeHours = 0f, permissionHours = permHours, valid = true)
    }
    val beforeStart = Math.floorMod(startMin - chosenMin, 1440L)
    return if (beforeStart in 1..960) {
        ActualExitEvaluation(overtimeHours = beforeStart / 60f, permissionHours = 0f, valid = true)
    } else {
        ActualExitEvaluation(0f, 0f, false)
    }
}

private fun permissionStartTimeString(
    startTime: String,
    endTime: String,
    breakMinutes: Int,
    breakStartTime: String?,
    permissionHours: Float,
    baseDurationMinutes: Long,
): String? {
    if (baseDurationMinutes <= 0L) return startTime
    val start = runCatching { LocalTime.parse(startTime.trim()) }.getOrNull() ?: return null
    val end = runCatching { LocalTime.parse(endTime.trim()) }.getOrNull() ?: return null
    val permMin = (permissionHours.coerceAtLeast(0f) * 60f).roundToInt().toLong().coerceIn(0L, baseDurationMinutes)
    if (permMin <= 0L) return start.format(DateTimeFormatter.ofPattern("HH:mm"))
    val totalSpanMin = shiftSpanMinutes(start, end)
    val offset = if (breakMinutes > 0) {
        val breakStartOffset = breakStartOffsetMinutes(start, totalSpanMin, breakMinutes, breakStartTime)
        if (permMin <= breakStartOffset) permMin else permMin + breakMinutes
    } else permMin
    return start.plusMinutes(offset).format(DateTimeFormatter.ofPattern("HH:mm"))
}

internal fun resolvedShiftDisplayStartTime(
    shift: AssignedShift,
    def: ShiftDefinition,
): String? {
    shift.actualStartTime?.takeIf { it.isNotBlank() }?.let { return it }
    if (def.isAllDay) return null
    val startTime = (shift.customStartTime ?: def.startTime).takeIf { it.isNotBlank() } ?: return null
    val endTime = (shift.customEndTime ?: def.endTime).takeIf { it.isNotBlank() } ?: return null
    val start = runCatching { LocalTime.parse(startTime.trim()) }.getOrNull() ?: return null
    if (shift.startOvertimeHours > 0f) {
        val min = (shift.startOvertimeHours * 60f).roundToInt().toLong()
        if (min > 0L) return start.minusMinutes(min).format(DateTimeFormatter.ofPattern("HH:mm"))
    }
    if (shift.startPermissionHours > 0f) {
        val baseDurationMinutes = def.copy(startTime = startTime, endTime = endTime).durationMinutes
        if (baseDurationMinutes > 0L) {
            return permissionStartTimeString(
                startTime = startTime,
                endTime = endTime,
                breakMinutes = def.breakMinutes,
                breakStartTime = def.breakStartTime,
                permissionHours = shift.startPermissionHours,
                baseDurationMinutes = baseDurationMinutes,
            )
        }
    }
    return null
}

internal fun resolvedShiftDisplayExitTime(
    shift: AssignedShift,
    def: ShiftDefinition,
): String? {
    shift.actualEndTime?.takeIf { it.isNotBlank() }?.let { return it }
    val endPerm = if (shift.endPermissionHours > 0f || shift.startPermissionHours > 0f) shift.endPermissionHours else shift.permissionHours
    if (endPerm <= 0f || def.isAllDay) return null
    val startTime = (shift.customStartTime ?: def.startTime).takeIf { it.isNotBlank() } ?: return null
    val endTime = (shift.customEndTime ?: def.endTime).takeIf { it.isNotBlank() } ?: return null
    val baseDurationMinutes = def.copy(startTime = startTime, endTime = endTime).durationMinutes
    if (baseDurationMinutes <= 0L) return null
    return permissionExitTimeString(
        startTime = startTime,
        endTime = endTime,
        breakMinutes = def.breakMinutes,
        breakStartTime = def.breakStartTime,
        permissionHours = endPerm,
        baseDurationMinutes = baseDurationMinutes,
    )
}

@Composable
private fun ColumnScope.ShiftDetailsContent(
    date: LocalDate,
    shift: AssignedShift,
    maxHeight: Dp,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onFeedback: (ActionFeedback) -> Unit,
) {
    val def = ShiftRepository.getShiftDefinition(shift.shiftDefId)
    if (def == null) {
        LaunchedEffect(shift.id) { onBack() }
        return
    }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val shiftStart = shift.customStartTime ?: def.startTime
    val baseEnd = shift.customEndTime ?: def.endTime
    val effectiveDef = remember(def, shiftStart, baseEnd) {
        def.copy(startTime = shiftStart, endTime = baseEnd)
    }
    val baseDurationMin = effectiveDef.durationMinutes
    val baseHours = effectiveDef.durationHoursFloat
    val timeFormatter = remember { DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT) }
    val baseStart = remember(shiftStart) { runCatching { LocalTime.parse(shiftStart.trim()) }.getOrNull() }
    val base = remember(baseEnd) { runCatching { LocalTime.parse(baseEnd.trim()) }.getOrNull() }
    var notes by remember(shift.id) { mutableStateOf(shift.notes) }

    val initialEndOt = if (shift.endOvertimeHours > 0f || shift.startOvertimeHours > 0f) shift.endOvertimeHours else shift.overtimeHours
    val initialEndPerm = if (shift.endPermissionHours > 0f || shift.startPermissionHours > 0f) shift.endPermissionHours else shift.permissionHours

    var startOtHours by remember(shift.id) {
        mutableStateOf(if (def.isAllDay) 0f else shift.startOvertimeHours.coerceAtLeast(0f))
    }
    var startPermHours by remember(shift.id) {
        val initial = if (shift.startPermissionHours.isFinite()) shift.startPermissionHours else 0f
        mutableStateOf(if (def.isAllDay) 0f else initial.coerceIn(0f, baseHours))
    }
    var actualStart by remember(shift.id) {
        val initialStart = when {
            def.isAllDay -> shiftStart
            !shift.actualStartTime.isNullOrBlank() -> shift.actualStartTime
            shift.startOvertimeHours > 0f && baseStart != null ->
                baseStart.minusMinutes((shift.startOvertimeHours * 60f).roundToInt().toLong()).format(timeFormatter)
            shift.startPermissionHours > 0f ->
                permissionStartTimeString(shiftStart, baseEnd, def.breakMinutes, def.breakStartTime, shift.startPermissionHours, baseDurationMin)
                    ?: shiftStart
            else -> shiftStart
        }
        mutableStateOf(initialStart)
    }
    var startDeltaMin by remember(shift.id) {
        val initialDelta = when {
            def.isAllDay -> 0
            shift.startOvertimeHours > 0f -> -(shift.startOvertimeHours * 60f).roundToInt().coerceIn(0, 960)
            shift.startPermissionHours > 0f -> (shift.startPermissionHours * 60f).roundToInt().coerceIn(0, baseDurationMin.toInt().coerceAtLeast(0))
            else -> 0
        }
        mutableStateOf(initialDelta)
    }
    var startValid by remember(shift.id) {
        mutableStateOf(
            def.isAllDay || evaluateActualStartTime(
                startTime = shiftStart,
                endTime = baseEnd,
                breakMinutes = def.breakMinutes,
                breakStartTime = def.breakStartTime,
                chosenStartTime = actualStart,
                baseDurationMinutes = baseDurationMin,
                baseHours = baseHours,
            ).valid
        )
    }

    var hours by remember(shift.id) {
        mutableStateOf(if (def.isAllDay) 0f else initialEndOt.coerceAtLeast(0f))
    }
    var permHours by remember(shift.id) {
        val initial = if (initialEndPerm.isFinite()) initialEndPerm else 0f
        mutableStateOf(if (def.isAllDay) 0f else initial.coerceIn(0f, baseHours))
    }
    var end by remember(shift.id) {
        val initialEnd = if (def.isAllDay) {
            baseEnd
        } else if (initialEndPerm > 0f && initialEndOt == 0f) {
            shift.actualEndTime
                ?: permissionExitTimeString(shiftStart, baseEnd, def.breakMinutes, def.breakStartTime, initialEndPerm, baseDurationMin)
                ?: baseEnd
        } else {
            shift.actualEndTime ?: baseEnd
        }
        mutableStateOf(initialEnd)
    }
    var deltaOffsetMin by remember(shift.id) {
        val initialDelta = when {
            def.isAllDay -> 0
            initialEndOt > 0f -> (initialEndOt * 60f).roundToInt().coerceIn(0, 960)
            initialEndPerm > 0f -> -(initialEndPerm * 60f).roundToInt().coerceIn(0, baseDurationMin.toInt().coerceAtLeast(0))
            else -> 0
        }
        mutableStateOf(initialDelta)
    }
    var valid by remember(shift.id) {
        mutableStateOf(
            def.isAllDay || evaluateActualExitTime(
                startTime = shiftStart,
                endTime = baseEnd,
                breakMinutes = def.breakMinutes,
                breakStartTime = def.breakStartTime,
                chosenExitTime = end,
                baseDurationMinutes = baseDurationMin,
                baseHours = baseHours,
            ).valid
        )
    }
    var noteTab by remember(shift.id) { mutableStateOf(false) }
    var timeSegment by remember(shift.id) { mutableStateOf(if (shift.startOvertimeHours > 0f || shift.startPermissionHours > 0f || !shift.actualStartTime.isNullOrBlank()) 0 else 1) }
    var showTimePicker by remember(shift.id) { mutableStateOf(false) }
    val warning = currentTurniPalette.warning
    val permInk = Color(warning.ink)
    val permSurface = Color(warning.fill)
    val minDelta = -baseDurationMin.toInt().coerceAtLeast(0)
    val maxDelta = 960
    val minStartDelta = -960
    val maxStartDelta = baseDurationMin.toInt().coerceAtLeast(0)

    val resetTime: () -> Unit = {
        actualStart = shiftStart
        startOtHours = 0f
        startPermHours = 0f
        startDeltaMin = 0
        startValid = true
        end = baseEnd
        hours = 0f
        permHours = 0f
        deltaOffsetMin = 0
        valid = true
    }

    val applyStartTime: (String) -> Unit = { raw ->
        val filtered = raw.filter { char -> char.isDigit() || char == ':' }.take(5)
        actualStart = filtered
        if (def.isAllDay) {
            startOtHours = 0f
            startPermHours = 0f
            startDeltaMin = 0
            startValid = true
        } else {
            val eval = evaluateActualStartTime(
                startTime = shiftStart,
                endTime = baseEnd,
                breakMinutes = def.breakMinutes,
                breakStartTime = def.breakStartTime,
                chosenStartTime = filtered,
                baseDurationMinutes = baseDurationMin,
                baseHours = baseHours,
            )
            startValid = eval.valid
            if (eval.valid) {
                startOtHours = eval.overtimeHours
                startPermHours = eval.permissionHours
                startDeltaMin = when {
                    eval.overtimeHours > 0f -> -(eval.overtimeHours * 60f).roundToInt().coerceIn(1, 960)
                    eval.permissionHours > 0f -> (eval.permissionHours * 60f).roundToInt().coerceIn(0, maxStartDelta)
                    else -> 0
                }
            } else {
                startOtHours = 0f
                startPermHours = 0f
                if (filtered.isBlank()) startDeltaMin = 0
            }
        }
    }

    val applyStartStepMinutes: (Int) -> Unit = { stepMinutes ->
        if (!def.isAllDay && baseStart != null) {
            val currentDelta = when {
                !startValid -> 0
                startOtHours > 0f -> startDeltaMin.coerceIn(minStartDelta, -1)
                startPermHours > 0f -> startDeltaMin.coerceIn(1, maxStartDelta)
                else -> 0
            }
            val clampedDelta = (currentDelta + stepMinutes).coerceIn(minStartDelta, maxStartDelta)
            startDeltaMin = clampedDelta
            startValid = true
            when {
                clampedDelta == 0 -> {
                    actualStart = shiftStart
                    startOtHours = 0f
                    startPermHours = 0f
                }
                clampedDelta < 0 -> {
                    actualStart = baseStart.plusMinutes(clampedDelta.toLong()).format(timeFormatter)
                    startOtHours = -clampedDelta / 60f
                    startPermHours = 0f
                }
                else -> {
                    val nextPerm = (clampedDelta / 60f).coerceIn(0f, baseHours)
                    startPermHours = nextPerm
                    actualStart = permissionStartTimeString(
                        startTime = shiftStart,
                        endTime = baseEnd,
                        breakMinutes = def.breakMinutes,
                        breakStartTime = def.breakStartTime,
                        permissionHours = nextPerm,
                        baseDurationMinutes = baseDurationMin,
                    ) ?: shiftStart
                    startOtHours = 0f
                }
            }
        }
    }

    val applyExitTime: (String) -> Unit = { raw ->
        val filtered = raw.filter { char -> char.isDigit() || char == ':' }.take(5)
        end = filtered
        if (def.isAllDay) {
            hours = 0f
            permHours = 0f
            deltaOffsetMin = 0
            valid = true
        } else {
            val eval = evaluateActualExitTime(
                startTime = shiftStart,
                endTime = baseEnd,
                breakMinutes = def.breakMinutes,
                breakStartTime = def.breakStartTime,
                chosenExitTime = filtered,
                baseDurationMinutes = baseDurationMin,
                baseHours = baseHours,
            )
            valid = eval.valid
            if (eval.valid) {
                hours = eval.overtimeHours
                permHours = eval.permissionHours
                deltaOffsetMin = when {
                    eval.overtimeHours > 0f -> (eval.overtimeHours * 60f).roundToInt().coerceIn(1, maxDelta)
                    eval.permissionHours > 0f -> -(eval.permissionHours * 60f).roundToInt().coerceIn(0, -minDelta)
                    else -> 0
                }
            } else {
                hours = 0f
                permHours = 0f
                if (filtered.isBlank()) deltaOffsetMin = 0
            }
        }
    }

    val applyStepMinutes: (Int) -> Unit = { stepMinutes ->
        if (!def.isAllDay && base != null) {
            val currentDelta = when {
                !valid -> 0
                hours > 0f -> deltaOffsetMin.coerceIn(1, maxDelta)
                permHours > 0f -> deltaOffsetMin.coerceIn(minDelta, -1)
                else -> 0
            }
            val clampedDelta = (currentDelta + stepMinutes).coerceIn(minDelta, maxDelta)
            deltaOffsetMin = clampedDelta
            valid = true
            when {
                clampedDelta == 0 -> {
                    end = baseEnd
                    hours = 0f
                    permHours = 0f
                }
                clampedDelta > 0 -> {
                    end = base.plusMinutes(clampedDelta.toLong()).format(timeFormatter)
                    hours = clampedDelta / 60f
                    permHours = 0f
                }
                else -> {
                    val nextPerm = (-clampedDelta / 60f).coerceIn(0f, baseHours)
                    permHours = nextPerm
                    end = permissionExitTimeString(
                        startTime = shiftStart,
                        endTime = baseEnd,
                        breakMinutes = def.breakMinutes,
                        breakStartTime = def.breakStartTime,
                        permissionHours = nextPerm,
                        baseDurationMinutes = baseDurationMin,
                    ) ?: baseEnd
                    hours = 0f
                }
            }
        }
    }

    val totalOvertime = startOtHours + hours
    val totalPermission = startPermHours + permHours
    val isAttacco = timeSegment == 0
    val activeFieldValid = if (isAttacco) startValid else valid
    val activeOt = if (isAttacco) startOtHours else hours
    val activePerm = if (isAttacco) startPermHours else permHours

    val fieldInk by animateColorAsState(
        targetValue = when {
            !activeFieldValid -> panelDanger
            activeOt > 0f -> panelOvertime
            activePerm > 0f -> permInk
            else -> TextPrimary
        },
        animationSpec = tween(180),
        label = "shiftFieldInk",
    )
    val clockTint by animateColorAsState(
        targetValue = when {
            activeOt > 0f -> panelOvertime
            activePerm > 0f -> permInk
            else -> BrandInk
        },
        animationSpec = tween(180),
        label = "shiftClockTint",
    )
    val canReset = totalOvertime > 0f || totalPermission > 0f || (!def.isAllDay && (actualStart != shiftStart || end != baseEnd))
    val bothValid = startValid && valid

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PanelIcon("arrow-left", "Torna al dettaglio giorno", { focus.clearFocus(); keyboard?.hide(); onBack() }, width = 36.dp, height = 36.dp, glyphSize = 18.dp)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                SiteIcon("settings", null, Modifier.size(12.dp), TextSecondary)
                Text(panelDate(date), color = TextSecondary, fontSize = 11.sp, lineHeight = 14.sp)
            }
            Text(def.name, color = TextPrimary, fontSize = 17.sp, lineHeight = 22.sp,
                fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (def.isAllDay) "Tutto il giorno" else "$shiftStart – $baseEnd",
                color = TextSecondary, fontSize = 11.sp, lineHeight = 15.sp)
        }
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(def.color), contentAlignment = Alignment.Center) {
            Text(def.shortCode, color = catalogInk(def.color), fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 2, textAlign = TextAlign.Center)
        }
        PanelIcon("x", "Chiudi", onClose, width = 34.dp, height = 34.dp, glyphSize = 16.dp)
    }
    Spacer(Modifier.height(10.dp))
    Column(
        Modifier
            .fillMaxWidth()
            .weight(1f, fill = false)
            .verticalScroll(rememberScrollState()),
    ) {
        SlidingSegmentBar(
            items = listOf("Orario" to "timer", "Note turno" to "notebook"),
            selectedIndex = if (noteTab) 1 else 0,
            onSelect = { noteTab = it == 1 },
            height = 42.dp,
            pillColor = ObsidianPrimary,
            pillInk = OnBrand,
        )
        Spacer(Modifier.height(12.dp))
        AnimatedContent(noteTab, transitionSpec = {
            (fadeIn(tween(260)) + slideInVertically(tween(260, easing = panelEasing)) { 4 }) togetherWith fadeOut(tween(100))
        }, label = "shiftDetailTab") { showNotes ->
            if (showNotes) Column {
                Text("Note del turno", color = TextSecondary, fontSize = 11.sp)
                BasicTextField(notes, { notes = it.take(500) }, textStyle = TextStyle(color = TextPrimary, fontSize = 14.sp, lineHeight = 19.sp),
                    cursorBrush = SolidColor(ObsidianPrimary), modifier = Modifier.fillMaxWidth().padding(top = 7.dp).height(130.dp)
                        .clip(RoundedCornerShape(15.dp)).background(ObsidianSurfaceContainer).border(1.dp, ObsidianBorder, RoundedCornerShape(15.dp)).padding(12.dp),
                    decorationBox = { field -> if (notes.isBlank()) Text("Scrivi una nota…", color = TextSecondary, fontSize = 14.sp); field() })
            } else Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(ObsidianSurfaceContainer)
                    .border(1.dp, ObsidianBorder, RoundedCornerShape(18.dp))
                    .animateContentSize(tween(220, easing = panelEasing))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (def.isAllDay) {
                    Text(
                        "Per registrare straordinario o permesso serve un turno con orario definito.",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val segmentOptions = listOf(
                            Triple(0, "Inizio", if (startValid) actualStart else shiftStart),
                            Triple(1, "Fine", if (valid) end else baseEnd),
                        )
                        segmentOptions.forEach { (idx, title, timeLabel) ->
                            val selectedSeg = timeSegment == idx
                            val segHasOt = if (idx == 0) startOtHours > 0f else hours > 0f
                            val segHasPerm = if (idx == 0) startPermHours > 0f else permHours > 0f
                            val fillColor by animateColorAsState(
                                targetValue = if (selectedSeg) ObsidianPrimary else ObsidianSurface,
                                animationSpec = tween(180),
                                label = "timeBoundaryButtonFill",
                            )
                            val borderColor by animateColorAsState(
                                targetValue = if (selectedSeg) ObsidianPrimary else ObsidianBorder,
                                animationSpec = tween(180),
                                label = "timeBoundaryButtonBorder",
                            )
                            val titleColor = if (selectedSeg) OnBrand else TextPrimary
                            val subColor = when {
                                selectedSeg -> OnBrand.copy(alpha = 0.86f)
                                segHasOt -> panelOvertime
                                segHasPerm -> permInk
                                else -> TextSecondary
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = fillColor,
                                border = BorderStroke(1.2.dp, borderColor),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .bouncyClickable { timeSegment = idx }
                                    .semantics {
                                        role = Role.Button
                                        selected = selectedSeg
                                    },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = title,
                                        color = titleColor,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        if (segHasOt || segHasPerm) {
                                            val dotColor = if (selectedSeg) OnBrand else if (segHasOt) panelOvertime else permInk
                                            Box(
                                                Modifier
                                                    .size(6.dp)
                                                    .clip(RoundedCornerShape(3.dp))
                                                    .background(dotColor),
                                            )
                                        }
                                        Text(
                                            text = timeLabel,
                                            color = subColor,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            style = TextStyle(fontFeatureSettings = "tnum"),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Text(if (isAttacco) "Inizio previsto" else "Fine prevista", color = TextSecondary, fontSize = 11.sp)
                            Text(
                                text = if (isAttacco) shiftStart else baseEnd,
                                color = TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                            )
                        }
                        Column(Modifier.weight(1.25f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(if (isAttacco) "Inizio effettivo" else "Fine effettiva", color = TextSecondary, fontSize = 11.sp)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                BasicTextField(
                                    value = if (isAttacco) actualStart else end,
                                    onValueChange = { if (isAttacco) applyStartTime(it) else applyExitTime(it) },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = fieldInk,
                                        fontSize = 19.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                                    cursorBrush = SolidColor(fieldInk),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 44.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(ObsidianSurface)
                                        .padding(horizontal = 9.dp, vertical = 7.dp),
                                    decorationBox = { field -> Box(contentAlignment = Alignment.CenterStart) { field() } },
                                )
                                PanelIcon(
                                    name = "clock",
                                    label = if (isAttacco) "Scegli inizio effettivo" else "Scegli fine effettiva",
                                    onClick = {
                                        focus.clearFocus()
                                        keyboard?.hide()
                                        showTimePicker = true
                                    },
                                    width = 44.dp,
                                    height = 44.dp,
                                    glyphSize = 18.dp,
                                    tint = clockTint,
                                    background = ObsidianSurface,
                                )
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().heightIn(min = 38.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            if (totalOvertime == 0f && totalPermission == 0f) {
                                Text("Orario regolare", color = TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            } else {
                                if (totalOvertime > 0f) {
                                    Text(
                                        "+${formatOvertime(totalOvertime)} · Straordinario",
                                        color = panelOvertime,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (totalPermission > 0f) {
                                    Text(
                                        "−${formatOvertime(totalPermission)} · Permesso",
                                        color = permInk,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        Text(
                            text = "Azzera",
                            color = ColorNegative,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(9.dp))
                                .clickable(enabled = canReset, onClick = resetTime)
                                .padding(horizontal = 8.dp, vertical = 10.dp)
                                .graphicsLayer { alpha = if (canReset) 1f else 0.45f },
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        val steps = listOf(
                            -60 to "−1h",
                            -30 to "−30m",
                            -15 to "−15m",
                            15 to "+15m",
                            30 to "+30m",
                            60 to "+1h",
                        )
                        steps.forEach { (stepMinutes, label) ->
                            // Attacco: negative steps = early arrival (overtime/green), positive = late arrival (permission/amber)
                            // Stacco: negative steps = early exit (permission/amber), positive = late exit (overtime/green)
                            val isOvertimeStep = if (isAttacco) stepMinutes < 0 else stepMinutes > 0
                            val chipEnabled = if (isAttacco) {
                                if (stepMinutes < 0) startDeltaMin > minStartDelta || !startValid else startDeltaMin < maxStartDelta || !startValid
                            } else {
                                if (stepMinutes < 0) deltaOffsetMin > minDelta || !valid else deltaOffsetMin < maxDelta || !valid
                            }
                            val baseTint = if (isOvertimeStep) panelOvertimeSurface else permSurface
                            val chipFill = lerp(ObsidianSurface, baseTint, if (TurniThemeState.dark) 0.55f else 0.45f)
                            val chipInk = readableInk(chipFill, if (isOvertimeStep) panelOvertimeInk else permInk)
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(42.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(chipFill)
                                    .bouncyClickable(enabled = chipEnabled) {
                                        if (isAttacco) applyStartStepMinutes(stepMinutes) else applyStepMinutes(stepMinutes)
                                    }
                                    .padding(horizontal = 2.dp)
                                    .graphicsLayer { alpha = if (chipEnabled) 1f else 0.45f },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = label,
                                    color = chipInk,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                    if (!activeFieldValid) {
                        Text(
                            if (isAttacco) "Controlla l’orario di inizio (HH:mm, massimo 16 ore prima dell’inizio previsto)"
                            else "Controlla l’orario di fine (HH:mm, massimo 16 ore dopo la fine prevista)",
                            color = panelDanger,
                            fontSize = 11.sp,
                        )
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    PanelButton("Salva", "check", true, Modifier.fillMaxWidth(), 44.dp) {
        if (bothValid) {
            focus.clearFocus(); keyboard?.hide()
            val normalizedStart = runCatching {
                LocalTime.parse(actualStart.trim()).format(timeFormatter)
            }.getOrDefault(actualStart.trim())
            val normalizedEnd = runCatching {
                LocalTime.parse(end.trim()).format(timeFormatter)
            }.getOrDefault(end.trim())
            ShiftRepository.setShiftExtraDetails(
                date = date,
                assignedShiftId = shift.id,
                actualEndTime = if (def.isAllDay || (hours <= 0f && permHours <= 0f && normalizedEnd == baseEnd)) null else normalizedEnd,
                overtimeHours = if (def.isAllDay) 0f else totalOvertime,
                notes = notes,
                permissionHours = if (def.isAllDay) 0f else totalPermission,
                actualStartTime = if (def.isAllDay || (startOtHours <= 0f && startPermHours <= 0f && normalizedStart == shiftStart)) null else normalizedStart,
                startOvertimeHours = if (def.isAllDay) 0f else startOtHours,
                startPermissionHours = if (def.isAllDay) 0f else startPermHours,
                endOvertimeHours = if (def.isAllDay) 0f else hours,
                endPermissionHours = if (def.isAllDay) 0f else permHours,
            )
            onFeedback(ActionFeedback("Informazioni salvate", false)); onBack()
        } else onFeedback(ActionFeedback(if (!startValid) "Controlla l’orario di inizio" else "Controlla l’orario di fine", true))
    }
    if (showTimePicker) {
        val pickerInitial = if (isAttacco) {
            runCatching { LocalTime.parse(actualStart.trim()).format(timeFormatter) }.getOrDefault(shiftStart)
        } else {
            runCatching { LocalTime.parse(end.trim()).format(timeFormatter) }.getOrDefault(baseEnd)
        }
        TurniTimePickerDialog(
            title = if (isAttacco) "Inizio effettivo" else "Fine effettiva",
            initialTime = pickerInitial,
            onDismiss = { showTimePicker = false },
            onConfirm = { chosen ->
                showTimePicker = false
                if (isAttacco) applyStartTime(chosen) else applyExitTime(chosen)
            },
        )
    }
}

internal fun formatSmartTimeTyping(previous: String, incoming: String): String {
    if (incoming.length < previous.length) {
        return incoming.filter { it.isDigit() || it == ':' }.take(5)
    }
    if (incoming.length == 1 && incoming[0] in '3'..'9') {
        return "0$incoming:"
    }
    if (incoming.length == 2 && incoming[0] in '0'..'2' && incoming[1] == ':') {
        return "0${incoming[0]}:"
    }
    val digits = incoming.filter { it.isDigit() }.take(4)
    return when (digits.length) {
        0 -> ""
        1 -> if (digits[0] in '3'..'9') "0$digits:" else digits
        2 -> {
            val hh = digits.toInt()
            when {
                hh <= 23 -> "$digits:"
                else -> "0${digits[0]}:${digits[1]}"
            }
        }
        3 -> {
            val hh = digits.substring(0, 2).toInt()
            if (hh <= 23) "${digits.substring(0, 2)}:${digits[2]}"
            else "0${digits[0]}:${digits.substring(1, 3)}"
        }
        else -> "${digits.substring(0, 2)}:${digits.substring(2, 4)}"
    }
}

internal fun normalizeSmartTime(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val (h, m) = if (trimmed.contains(':')) {
        val parts = trimmed.split(':')
        if (parts.size != 2) return null
        val hPart = parts[0]
        val mPart = parts[1]
        if (hPart.isEmpty() || hPart.length > 2 || !hPart.all { it.isDigit() }) return null
        if (mPart.length > 2 || !mPart.all { it.isDigit() }) return null
        val hour = hPart.toIntOrNull() ?: return null
        val minute = when (mPart.length) {
            0 -> 0
            1 -> (mPart + "0").toIntOrNull() ?: return null
            else -> mPart.toIntOrNull() ?: return null
        }
        hour to minute
    } else {
        if (!trimmed.all { it.isDigit() }) return null
        when (trimmed.length) {
            1, 2 -> (trimmed.toIntOrNull() ?: return null) to 0
            3 -> (trimmed.substring(0, 1).toIntOrNull() ?: return null) to (trimmed.substring(1, 3).toIntOrNull() ?: return null)
            4 -> (trimmed.substring(0, 2).toIntOrNull() ?: return null) to (trimmed.substring(2, 4).toIntOrNull() ?: return null)
            else -> return null
        }
    }
    if (h !in 0..23 || m !in 0..59) return null
    val candidate = "%02d:%02d".format(Locale.ROOT, h, m)
    return runCatching { LocalTime.parse(candidate); candidate }.getOrNull()
}

@Composable
private fun ColumnScope.OnCallCalloutsContent(
    date: LocalDate,
    callouts: List<OnCallCallout>,
    initialEditingCalloutId: String?,
    initialStartInNewForm: Boolean,
    isAvailability: Boolean = false,
    maxHeight: Dp,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onFeedback: (ActionFeedback) -> Unit,
) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val timeFormatter = remember { DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT) }
    val accentTone = if (isAvailability) currentTurniPalette.success else currentTurniPalette.onCall
    val accentInk = if (isAvailability) Color(accentTone.ink) else panelOncallInk
    val accentSurface = if (isAvailability) Color(accentTone.fill) else panelOncallSurface
    val screenTitle = if (isAvailability) "Chiamata in disponibilità" else "Intervento reperibilità"
    val saveFeedbackText = if (isAvailability) "Chiamata in disponibilità salvata" else "Intervento salvato"
    val deleteFeedbackText = if (isAvailability) "Chiamata in disponibilità eliminata" else "Intervento eliminato"
    val saveCallout: (OnCallCallout) -> Unit = { saved ->
        if (isAvailability) ShiftRepository.saveAvailabilityCallout(date, saved)
        else ShiftRepository.saveOnCallCallout(date, saved)
    }
    val removeCallout: (String) -> Unit = { id ->
        if (isAvailability) ShiftRepository.removeAvailabilityCallout(date, id)
        else ShiftRepository.removeOnCallCallout(date, id)
    }
    var editingId by remember(date, initialEditingCalloutId, initialStartInNewForm, isAvailability) {
        mutableStateOf(initialEditingCalloutId)
    }
    var inNewForm by remember(date, initialEditingCalloutId, initialStartInNewForm, isAvailability) {
        mutableStateOf(initialStartInNewForm)
    }
    var formSessionKey by remember { mutableStateOf(0) }
    val isEditor = editingId != null || inNewForm
    val existingCallout = remember(callouts, editingId) {
        editingId?.let { id -> callouts.firstOrNull { it.id == id } }
    }

    // Form state synced whenever we switch between callouts or enter a new form session
    var noOvertime by remember(editingId, inNewForm, formSessionKey) {
        mutableStateOf(existingCallout != null && existingCallout.overtimeHours <= 0f)
    }
    var startTime by remember(editingId, inNewForm, formSessionKey) {
        val initial = existingCallout?.startTime.orEmpty()
        mutableStateOf(TextFieldValue(initial, TextRange(initial.length)))
    }
    var endTime by remember(editingId, inNewForm, formSessionKey) {
        val initial = existingCallout?.endTime.orEmpty()
        mutableStateOf(TextFieldValue(initial, TextRange(initial.length)))
    }
    var notes by remember(editingId, inNewForm, formSessionKey) {
        mutableStateOf(existingCallout?.notes.orEmpty())
    }
    var startFieldError by remember(editingId, inNewForm, formSessionKey) {
        mutableStateOf(false)
    }
    var endFieldError by remember(editingId, inNewForm, formSessionKey) {
        mutableStateOf(false)
    }
    var timePickerTarget by remember { mutableStateOf<String?>(null) }

    val parseTime: (String) -> LocalTime? = { raw ->
        normalizeSmartTime(raw)?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
    }
    val applySmartInput: (TextFieldValue, TextFieldValue) -> TextFieldValue = { current, next ->
        val formatted = formatSmartTimeTyping(current.text, next.text)
        val selection = if (formatted != next.text) {
            TextRange(formatted.length)
        } else {
            TextRange(
                next.selection.start.coerceIn(0, formatted.length),
                next.selection.end.coerceIn(0, formatted.length),
            )
        }
        TextFieldValue(formatted, selection)
    }
    val normalizedStart = normalizeSmartTime(startTime.text)
    val normalizedEnd = normalizeSmartTime(endTime.text)
    val hasStartInput = startTime.text.isNotBlank()
    val hasEndInput = endTime.text.isNotBlank()
    val calculatedDuration = if (normalizedStart != null && normalizedEnd != null) {
        calculateCalloutDurationHours(normalizedStart, normalizedEnd)
    } else null
    val computedOvertime = calculatedDuration ?: 0f
    val timeValidationHint = when {
        !hasStartInput || !hasEndInput -> "Inserisci inizio e fine per calcolare gli straordinari"
        normalizedStart == null || normalizedEnd == null -> "Formato orario non valido (usa HH:mm)"
        normalizedStart == normalizedEnd -> "L'orario di fine deve essere diverso dall'inizio"
        calculatedDuration == null -> "Intervento massimo 16 ore (anche oltre mezzanotte)"
        else -> null
    }
    val legacyCalloutHint = if (
        existingCallout != null &&
        existingCallout.startTime == null &&
        existingCallout.endTime == null &&
        (existingCallout.callTime != null || existingCallout.overtimeHours > 0f)
    ) {
        buildString {
            existingCallout.callTime?.let { append("Orario registrato: $it") }
            if (existingCallout.overtimeHours > 0f) {
                if (isNotEmpty()) append(" · ")
                append("Straord. precedente: +${formatOvertime(existingCallout.overtimeHours)}")
            }
        }
    } else null
    val crossesMidnight = remember(normalizedStart, normalizedEnd) {
        if (normalizedStart != null && normalizedEnd != null) {
            val s = runCatching { LocalTime.parse(normalizedStart) }.getOrNull()
            val e = runCatching { LocalTime.parse(normalizedEnd) }.getOrNull()
            s != null && e != null && e.toSecondOfDay() < s.toSecondOfDay()
        } else false
    }

    val handleHeaderBack: () -> Unit = {
        focus.clearFocus(); keyboard?.hide()
        onBack()
    }

    val editorSubtitle = when {
        !isEditor -> null
        existingCallout != null -> if (isAvailability) "Modifica chiamata" else "Modifica intervento"
        callouts.isNotEmpty() -> if (isAvailability) "Chiamata #${callouts.size + 1}" else "Intervento #${callouts.size + 1}"
        else -> null
    }

    // Fixed Header
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PanelIcon("arrow-left", "Indietro", handleHeaderBack, width = 36.dp, height = 36.dp, glyphSize = 18.dp)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                SiteIcon("phone-call", null, Modifier.size(12.dp), accentInk)
                Text(
                    text = if (editorSubtitle != null) "${panelDate(date)} · $editorSubtitle" else panelDate(date),
                    color = TextSecondary,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                screenTitle,
                color = TextPrimary,
                fontSize = 17.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        PanelIcon("x", "Chiudi", onClose, width = 34.dp, height = 34.dp, glyphSize = 16.dp)
    }
    Spacer(Modifier.height(10.dp))

    if (isEditor) {
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 1. Intervention time range card (auto-calculates overtime)
            AnimatedVisibility(
                visible = !noOvertime,
                enter = fadeIn(tween(180)) + expandVertically(tween(220, easing = panelEasing)),
                exit = fadeOut(tween(120)) + shrinkVertically(tween(160)),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(ObsidianSurfaceContainer)
                        .border(1.dp, ObsidianBorder, RoundedCornerShape(16.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Orario intervento",
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        if (startTime.text.isNotBlank() || endTime.text.isNotBlank()) {
                            Text(
                                text = "Azzera",
                                color = ColorNegative,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        startTime = TextFieldValue("")
                                        endTime = TextFieldValue("")
                                        startFieldError = false
                                        endFieldError = false
                                    }
                                    .padding(horizontal = 7.dp, vertical = 4.dp),
                            )
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        // Start time field
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Inizio", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ObsidianSurface)
                                    .border(
                                        if (startFieldError) 1.5.dp else 1.dp,
                                        if (startFieldError) panelDanger.copy(alpha = 0.85f) else ObsidianBorder.copy(alpha = 0.7f),
                                        RoundedCornerShape(12.dp),
                                    )
                                    .padding(start = 10.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                BasicTextField(
                                    value = startTime,
                                    onValueChange = { next ->
                                        startTime = applySmartInput(startTime, next)
                                        startFieldError = false
                                    },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = TextPrimary,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Number,
                                        imeAction = ImeAction.Next,
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onNext = { focus.moveFocus(FocusDirection.Next) },
                                    ),
                                    cursorBrush = SolidColor(panelOvertimeInk),
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(vertical = 10.dp)
                                        .onFocusChanged { state ->
                                            if (!state.isFocused) {
                                                normalizeSmartTime(startTime.text)?.let { normalized ->
                                                    startTime = TextFieldValue(normalized, TextRange(normalized.length))
                                                }
                                            }
                                        },
                                    decorationBox = { field ->
                                        Box(contentAlignment = Alignment.CenterStart) {
                                            if (startTime.text.isBlank()) {
                                                Text("HH:mm", color = TextSecondary, fontSize = 14.sp)
                                            }
                                            field()
                                        }
                                    },
                                )
                                PanelIcon(
                                    name = "clock",
                                    label = "Scegli ora inizio intervento",
                                    onClick = { focus.clearFocus(); keyboard?.hide(); timePickerTarget = "start" },
                                    width = 34.dp,
                                    height = 34.dp,
                                    glyphSize = 16.dp,
                                    tint = panelOvertimeInk,
                                    background = Color.Transparent,
                                )
                            }
                        }

                        Box(
                            Modifier
                                .height(44.dp)
                                .padding(horizontal = 1.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "→",
                                color = TextSecondary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }

                        // End time field
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Fine", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ObsidianSurface)
                                    .border(
                                        if (endFieldError) 1.5.dp else 1.dp,
                                        if (endFieldError) panelDanger.copy(alpha = 0.85f) else ObsidianBorder.copy(alpha = 0.7f),
                                        RoundedCornerShape(12.dp),
                                    )
                                    .padding(start = 10.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                BasicTextField(
                                    value = endTime,
                                    onValueChange = { next ->
                                        endTime = applySmartInput(endTime, next)
                                        endFieldError = false
                                    },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = TextPrimary,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Number,
                                        imeAction = ImeAction.Done,
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onDone = { focus.clearFocus(); keyboard?.hide() },
                                    ),
                                    cursorBrush = SolidColor(panelOvertimeInk),
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(vertical = 10.dp)
                                        .onFocusChanged { state ->
                                            if (!state.isFocused) {
                                                normalizeSmartTime(endTime.text)?.let { normalized ->
                                                    endTime = TextFieldValue(normalized, TextRange(normalized.length))
                                                }
                                            }
                                        },
                                    decorationBox = { field ->
                                        Box(contentAlignment = Alignment.CenterStart) {
                                            if (endTime.text.isBlank()) {
                                                Text("HH:mm", color = TextSecondary, fontSize = 14.sp)
                                            }
                                            field()
                                        }
                                    },
                                )
                                PanelIcon(
                                    name = "clock",
                                    label = "Scegli ora fine intervento",
                                    onClick = { focus.clearFocus(); keyboard?.hide(); timePickerTarget = "end" },
                                    width = 34.dp,
                                    height = 34.dp,
                                    glyphSize = 16.dp,
                                    tint = panelOvertimeInk,
                                    background = Color.Transparent,
                                )
                            }
                        }
                    }

                    // Live status pill
                    if (computedOvertime > 0f) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(panelOvertimeSurface)
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "+${formatOvertime(computedOvertime)} di straordinario",
                                color = panelOvertimeInk,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (crossesMidnight) {
                                Text(
                                    text = "· passa la mezzanotte",
                                    color = panelOvertimeInk.copy(alpha = 0.85f),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = timeValidationHint ?: "Inserisci inizio e fine per calcolare gli straordinari",
                                color = if (hasStartInput && hasEndInput && timeValidationHint != null) panelDanger else TextSecondary,
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                            )
                            if (legacyCalloutHint != null) {
                                Text(
                                    text = legacyCalloutHint,
                                    color = accentInk,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    lineHeight = 14.sp,
                                )
                            }
                        }
                    }
                }
            }

            // 2. Accessible checkbox row for 0h callout without overtime
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (noOvertime) accentSurface else ObsidianSurfaceContainer)
                    .border(
                        1.dp,
                        if (noOvertime) accentInk.copy(alpha = 0.45f) else ObsidianBorder,
                        RoundedCornerShape(16.dp),
                    )
                    .toggleable(
                        value = noOvertime,
                        role = Role.Checkbox,
                        onValueChange = { nextNoOvertime ->
                            noOvertime = nextNoOvertime
                            startFieldError = false
                            endFieldError = false
                        },
                    )
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Checkbox(
                    checked = noOvertime,
                    onCheckedChange = null,
                    colors = CheckboxDefaults.colors(
                        checkedColor = ObsidianPrimary,
                        checkmarkColor = catalogInk(ObsidianPrimary),
                        uncheckedColor = accentInk.copy(alpha = 0.7f),
                    ),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        "Senza straordinario (0 h)",
                        color = TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 17.sp,
                    )
                    Text(
                        if (isAvailability) "Registra solo la chiamata, senza ore extra" else "Registra solo l'intervento, senza ore extra",
                        color = TextSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp,
                    )
                }
            }

            // 3. Compact optional note card
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(ObsidianSurfaceContainer)
                    .border(1.dp, ObsidianBorder, RoundedCornerShape(16.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Nota (opzionale)", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                BasicTextField(
                    value = notes,
                    onValueChange = { notes = it.take(300) },
                    maxLines = 2,
                    textStyle = TextStyle(color = TextPrimary, fontSize = 13.sp, lineHeight = 18.sp),
                    cursorBrush = SolidColor(ObsidianPrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp, max = 72.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(ObsidianSurface)
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    decorationBox = { field ->
                        if (notes.isBlank()) {
                            Text(
                                "Es. guasto quadro, intervento remoto",
                                color = TextSecondary,
                                fontSize = 12.5.sp,
                                lineHeight = 17.sp,
                            )
                        }
                        field()
                    },
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (existingCallout != null) {
                PanelIcon(
                    name = "trash",
                    label = if (isAvailability) "Elimina chiamata in disponibilità" else "Elimina intervento",
                    onClick = {
                        focus.clearFocus(); keyboard?.hide()
                        removeCallout(existingCallout.id)
                        onFeedback(ActionFeedback(deleteFeedbackText, true))
                        onBack()
                    },
                    width = 44.dp,
                    height = 44.dp,
                    glyphSize = 18.dp,
                    tint = panelDanger,
                    background = ObsidianSurfaceContainer,
                )
            }
            PanelButton(
                label = if (isAvailability) "Salva chiamata" else "Salva intervento",
                glyph = "check",
                primary = true,
                modifier = Modifier.weight(1f),
                height = 44.dp,
            ) {
                val trimmedNote = notes.trim().take(300)
                if (noOvertime) {
                    startFieldError = false
                    endFieldError = false
                    focus.clearFocus(); keyboard?.hide()
                    val saved = OnCallCallout(
                        id = existingCallout?.id ?: java.util.UUID.randomUUID().toString(),
                        callTime = existingCallout?.callTime,
                        startTime = null,
                        endTime = null,
                        overtimeHours = 0f,
                        notes = trimmedNote,
                    )
                    saveCallout(saved)
                    onFeedback(ActionFeedback(saveFeedbackText, false))
                    onBack()
                    return@PanelButton
                }
                val rawStart = startTime.text.trim()
                val rawEnd = endTime.text.trim()
                val formattedStart = normalizeSmartTime(rawStart)
                val formattedEnd = normalizeSmartTime(rawEnd)
                val calculated = if (formattedStart != null && formattedEnd != null) {
                    calculateCalloutDurationHours(formattedStart, formattedEnd)
                } else null
                if (rawStart.isEmpty() || rawEnd.isEmpty()) {
                    startFieldError = rawStart.isEmpty()
                    endFieldError = rawEnd.isEmpty()
                    onFeedback(ActionFeedback("Inserisci inizio e fine o spunta 0 h", isError = true))
                    return@PanelButton
                }
                if (formattedStart == null || formattedEnd == null) {
                    startFieldError = formattedStart == null
                    endFieldError = formattedEnd == null
                    onFeedback(ActionFeedback("Formato orario non valido (HH:mm)", isError = true))
                    return@PanelButton
                }
                if (formattedStart == formattedEnd) {
                    startFieldError = true
                    endFieldError = true
                    onFeedback(ActionFeedback("Fine diversa dall'inizio", isError = true))
                    return@PanelButton
                }
                if (calculated == null || calculated <= 0f) {
                    startFieldError = true
                    endFieldError = true
                    onFeedback(ActionFeedback("Durata tra 1 min e 16 ore", isError = true))
                    return@PanelButton
                }
                startTime = TextFieldValue(formattedStart, TextRange(formattedStart.length))
                endTime = TextFieldValue(formattedEnd, TextRange(formattedEnd.length))
                startFieldError = false
                endFieldError = false
                focus.clearFocus(); keyboard?.hide()
                val saved = OnCallCallout(
                    id = existingCallout?.id ?: java.util.UUID.randomUUID().toString(),
                    callTime = existingCallout?.callTime,
                    startTime = formattedStart,
                    endTime = formattedEnd,
                    overtimeHours = calculated,
                    notes = trimmedNote,
                )
                saveCallout(saved)
                onFeedback(ActionFeedback(saveFeedbackText, false))
                onBack()
            }
        }
        timePickerTarget?.let { target ->
            val title = if (target == "start") "Inizio intervento" else "Fine intervento"
            val initial = when (target) {
                "start" -> parseTime(startTime.text)?.format(timeFormatter) ?: "09:00"
                else -> parseTime(endTime.text)?.format(timeFormatter)
                    ?: parseTime(startTime.text)?.plusHours(1)?.format(timeFormatter)
                    ?: "10:00"
            }
            TurniTimePickerDialog(
                title = title,
                initialTime = initial,
                onDismiss = { timePickerTarget = null },
                onConfirm = { chosen ->
                    timePickerTarget = null
                    if (target == "start") {
                        startTime = TextFieldValue(chosen, TextRange(chosen.length))
                        startFieldError = false
                    } else {
                        endTime = TextFieldValue(chosen, TextRange(chosen.length))
                        endFieldError = false
                    }
                },
            )
        }
    } else {
        // List mode
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (callouts.isEmpty()) {
                Text(
                    if (isAvailability) "Nessuna chiamata registrata in questa giornata." else "Nessun intervento registrato in questa giornata.",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 14.dp),
                )
            } else {
                callouts.forEachIndexed { idx, callout ->
                    val calloutTitle = when {
                        callout.startTime != null && callout.endTime != null ->
                            "Intervento ${callout.startTime} – ${callout.endTime}"
                        callout.callTime != null ->
                            if (isAvailability) "Chiamata ${callout.callTime}" else "Intervento ${callout.callTime}"
                        else -> if (isAvailability) "Chiamata #${idx + 1}" else "Intervento #${idx + 1}"
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(13.dp))
                            .background(ObsidianSurfaceContainer)
                            .clickable {
                                editingId = callout.id
                                inNewForm = false
                            }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                calloutTitle,
                                color = TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (callout.notes.isNotBlank()) {
                                Text(
                                    callout.notes,
                                    color = TextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (callout.overtimeHours > 0f) {
                            DetailPill(
                                "+${formatOvertime(callout.overtimeHours)}",
                                panelOvertimeInk,
                                panelOvertimeSurface,
                            )
                        } else {
                            DetailPill("0 h · Senza straord.", TextSecondary, ObsidianSurface)
                        }
                        PanelIcon(
                            name = "trash",
                            label = if (isAvailability) "Elimina chiamata in disponibilità" else "Elimina intervento",
                            onClick = {
                                removeCallout(callout.id)
                                onFeedback(ActionFeedback(deleteFeedbackText, true))
                            },
                            width = 34.dp,
                            height = 34.dp,
                            glyphSize = 16.dp,
                            tint = panelDanger,
                            background = ObsidianSurface,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        PanelButton(
            label = if (isAvailability) "Nuova chiamata" else "Nuovo intervento",
            glyph = "circle-plus",
            primary = true,
            modifier = Modifier.fillMaxWidth(),
            height = 44.dp,
        ) {
            editingId = null
            inNewForm = true
            formSessionKey++
        }
    }
}

@Composable
internal fun NativeElementEraser(date: LocalDate, onClose: () -> Unit, onRemove: (String) -> Unit) {
    NativeBottomDialog(onClose) { close ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Cosa vuoi rimuovere?", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(panelDate(date, true), color = TextSecondary, fontSize = 11.sp, modifier = Modifier.padding(top = 3.dp))
            }
            PanelIcon("x", "Chiudi senza altre modifiche", close, width = 36.dp, height = 36.dp, glyphSize = 18.dp)
        }
        Text("Rimuovi i singoli elementi. Gli altri turni e le note del giorno restano.", color = TextSecondary, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(vertical = 10.dp))
        val defs = ShiftRepository.shiftDefinitions.associateBy { it.id }
    val shifts = ShiftRepository.getShiftsForDate(date)
        .filter { defs[it.shiftDefId]?.workProfileId == ShiftRepository.activeWorkProfileId }
        .sortedChronologically(defs)
        shifts.forEach { shift ->
            val def = ShiftRepository.getShiftDefinition(shift.shiftDefId)
            Row(Modifier.fillMaxWidth().padding(bottom = 7.dp).clip(RoundedCornerShape(15.dp)).background(ObsidianSurfaceContainer).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                if (def != null) Box(Modifier.size(38.dp, 35.dp).clip(RoundedCornerShape(9.dp)).background(def.color), contentAlignment = Alignment.Center) {
                    Text(def.shortCode, color = catalogInk(def.color), fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 2)
                }
                Column(Modifier.weight(1f)) {
                    Text(def?.name ?: "Turno", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("Turno ${shifts.indexOf(shift) + 1} · ${def?.timeRangeFormatted ?: ""}", color = TextSecondary, fontSize = 10.sp)
                }
                PanelIcon("trash", "Rimuovi ${def?.name ?: "turno"}", {
                    onRemove(shift.id)
                    val remaining = ShiftRepository.getShiftsForDate(date).filter { ShiftRepository.getShiftDefinition(it.shiftDefId)?.workProfileId == ShiftRepository.activeWorkProfileId }
                    if (remaining.isEmpty()) close()
                }, width = 44.dp, height = 44.dp, glyphSize = 18.dp, tint = panelDanger, background = ObsidianSurface)
            }
        }

    }
}

@Composable
private fun ColumnScope.SelectShiftContent(
    date: LocalDate,
    addSecondary: Boolean,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onChoose: (String) -> Unit,
    onNavigateToTurni: (Int) -> Unit = {},
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PanelIcon("arrow-left", "Torna al dettaglio giorno", onBack, width = 36.dp, height = 36.dp, glyphSize = 18.dp)
        Column(Modifier.weight(1f)) {
            Text(panelDate(date), color = TextSecondary, fontSize = 11.sp, lineHeight = 14.sp)
            Text(
                if (addSecondary) "Aggiungi turno" else "Cambia turno",
                color = TextPrimary,
                fontSize = 17.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        PanelIcon("x", "Chiudi selezione", onClose, width = 34.dp, height = 34.dp, glyphSize = 16.dp)
    }
    Spacer(Modifier.height(10.dp))
    val activeShifts = ShiftRepository.shiftDefinitions
        .filter { it.workProfileId == ShiftRepository.activeWorkProfileId }
        .sortedChronologically()
    Column(
        Modifier
            .fillMaxWidth()
            .weight(1f, fill = false)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        if (activeShifts.isEmpty()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(ObsidianSurfaceContainer)
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "Nessun turno configurato in questo lavoro",
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                Text(
                    "Crea almeno un modello di turno per poterlo assegnare al calendario.",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    textAlign = TextAlign.Center,
                )
                PanelButton("Crea un turno", "circle-plus", primary = true, height = 40.dp) {
                    onNavigateToTurni(0)
                }
            }
        } else {
            activeShifts.forEach { def ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(ObsidianSurfaceContainer)
                        .clickable { onChoose(def.id) }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(39.dp).clip(RoundedCornerShape(12.dp)).background(def.color), contentAlignment = Alignment.Center) {
                        Text(def.shortCode, color = catalogInk(def.color), fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 2)
                    }
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(def.name, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(def.timeRangeFormatted, color = TextSecondary, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
