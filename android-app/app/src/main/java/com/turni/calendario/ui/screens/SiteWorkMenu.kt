package com.turni.calendario.ui.screens

import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.turni.calendario.repository.ShiftRepository
import com.turni.calendario.ui.components.SiteIcon
import com.turni.calendario.ui.components.bouncyClickable
import com.turni.calendario.ui.theme.BrandInk
import com.turni.calendario.ui.theme.ObsidianBorder
import com.turni.calendario.ui.theme.ObsidianPrimaryContainer
import com.turni.calendario.ui.theme.ObsidianSurface
import com.turni.calendario.ui.theme.TextPrimary
import com.turni.calendario.ui.theme.TextSecondary

private class AnchoredWorkMenuPositionProvider(
    private val verticalOffsetPx: Int,
    private val edgeMarginPx: Int,
) : PopupPositionProvider {
    private var lockedPosition: IntOffset? = null

    fun reset() {
        lockedPosition = null
    }

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        lockedPosition?.let { return it }
        val rawX = if (layoutDirection == LayoutDirection.Ltr) {
            anchorBounds.right - popupContentSize.width
        } else {
            anchorBounds.left
        }
        val rawY = anchorBounds.top + verticalOffsetPx
        val maxX = (windowSize.width - popupContentSize.width - edgeMarginPx).coerceAtLeast(0)
        val maxY = (windowSize.height - popupContentSize.height - edgeMarginPx).coerceAtLeast(0)
        val minX = minOf(edgeMarginPx, maxX)
        val minY = minOf(edgeMarginPx, maxY)
        return IntOffset(
            x = rawX.coerceIn(minX, maxX),
            y = rawY.coerceIn(minY, maxY),
        ).also { lockedPosition = it }
    }
}

/** Compact menu anchored to the original work selector, with an interruptible GPU-only reveal. */
@Composable
internal fun SiteWorkMenu(open: Boolean, onDismiss: () -> Unit, onChoose: (String) -> Unit) {
    val density = LocalDensity.current
    val verticalOffsetPx = with(density) { 44.dp.roundToPx() }
    val edgeMarginPx = with(density) { 8.dp.roundToPx() }
    val slideOffsetPx = with(density) { 8.dp.toPx() }

    val expandedStates = remember { MutableTransitionState(false) }
    expandedStates.targetState = open

    val positionProvider = remember(verticalOffsetPx, edgeMarginPx) {
        AnchoredWorkMenuPositionProvider(verticalOffsetPx, edgeMarginPx)
    }

    var displayProfiles by remember { mutableStateOf(ShiftRepository.workProfiles.toList()) }
    var displayActiveId by remember { mutableStateOf(ShiftRepository.activeWorkProfileId) }
    var pendingChoiceId by remember { mutableStateOf<String?>(null) }

    if (open) {
        displayProfiles = ShiftRepository.workProfiles.toList()
        if (pendingChoiceId == null) {
            displayActiveId = ShiftRepository.activeWorkProfileId
        }
    }

    val latestOnChoose by rememberUpdatedState(onChoose)
    LaunchedEffect(expandedStates.isIdle, expandedStates.currentState, pendingChoiceId) {
        val choice = pendingChoiceId
        if (expandedStates.isIdle && !expandedStates.currentState && choice != null) {
            pendingChoiceId = null
            latestOnChoose(choice)
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            pendingChoiceId?.let { choice ->
                pendingChoiceId = null
                latestOnChoose(choice)
            }
        }
    }

    val transition = updateTransition(expandedStates, label = "siteWorkMenu")
    val scaleState = transition.animateFloat(
        transitionSpec = {
            if (targetState) tween(durationMillis = 160, easing = FastOutSlowInEasing)
            else tween(durationMillis = 110, easing = FastOutLinearInEasing)
        },
        label = "siteWorkMenuScale",
    ) { isExpanded -> if (isExpanded) 1f else 0.90f }

    val alphaState = transition.animateFloat(
        transitionSpec = {
            if (targetState) tween(durationMillis = 160, easing = FastOutSlowInEasing)
            else tween(durationMillis = 110, easing = FastOutLinearInEasing)
        },
        label = "siteWorkMenuAlpha",
    ) { isExpanded -> if (isExpanded) 1f else 0f }

    val translationYState = transition.animateFloat(
        transitionSpec = {
            if (targetState) tween(durationMillis = 160, easing = FastOutSlowInEasing)
            else tween(durationMillis = 110, easing = FastOutLinearInEasing)
        },
        label = "siteWorkMenuTranslationY",
    ) { isExpanded -> if (isExpanded) 0f else -slideOffsetPx }

    val visible = expandedStates.currentState || expandedStates.targetState
    if (!visible) {
        positionProvider.reset()
    } else {
        Popup(
            popupPositionProvider = positionProvider,
            onDismissRequest = onDismiss,
            properties = PopupProperties(focusable = true),
        ) {
            Surface(
                color = ObsidianSurface,
                shape = RoundedCornerShape(19.dp),
                shadowElevation = 14.dp,
                border = BorderStroke(0.6.dp, ObsidianBorder),
                modifier = Modifier
                    .width(218.dp)
                    .heightIn(max = 320.dp)
                    .graphicsLayer {
                        scaleX = scaleState.value
                        scaleY = scaleState.value
                        alpha = alphaState.value
                        translationY = translationYState.value
                        transformOrigin = TransformOrigin(0.88f, 0f)
                    },
            ) {
                Column(
                    Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(9.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        "Calendario di lavoro",
                        color = TextSecondary,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp),
                    )
                    displayProfiles.forEach { work ->
                        val active = work.id == displayActiveId
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(
                                    if (active) ObsidianPrimaryContainer else ObsidianSurface,
                                    RoundedCornerShape(12.dp),
                                )
                                .bouncyClickable {
                                    if (!open || pendingChoiceId != null) return@bouncyClickable
                                    if (work.id == displayActiveId) {
                                        onDismiss()
                                    } else {
                                        displayActiveId = work.id
                                        pendingChoiceId = work.id
                                        onDismiss()
                                    }
                                }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                workProfileIcon(work.iconKey),
                                null,
                                Modifier.size(17.dp),
                                tint = if (active) BrandInk else TextSecondary,
                            )
                            Text(
                                work.name,
                                Modifier.weight(1f),
                                fontSize = 12.sp,
                                color = TextPrimary,
                            )
                            if (active) SiteIcon("check", null, Modifier.size(15.dp), BrandInk)
                        }
                    }
                }
            }
        }
    }
}
