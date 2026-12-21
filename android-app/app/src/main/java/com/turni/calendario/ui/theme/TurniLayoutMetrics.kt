package com.turni.calendario.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Responsive viewport classification derived from [LocalConfiguration]. */
@Immutable
data class TurniLayoutMetrics(
    val screenWidthDp: Int,
    val screenHeightDp: Int,
    val isCompactWidth: Boolean,
    val isTablet: Boolean,
    val isLandscapePhone: Boolean,
    val isTabletLandscape: Boolean,
    val isTabletPortrait: Boolean,
    val contentMaxWidth: Dp,
)

@Composable
fun rememberTurniLayoutMetrics(): TurniLayoutMetrics {
    val config = LocalConfiguration.current
    val widthDp = config.screenWidthDp
    val heightDp = config.screenHeightDp
    return remember(widthDp, heightDp) {
        val isCompactWidth = widthDp <= 380
        val isTablet = widthDp >= 600 && heightDp >= 500
        val isLandscapePhone = widthDp > heightDp && heightDp < 500
        val isTabletLandscape = isTablet && widthDp >= 840 && widthDp > heightDp
        val isTabletPortrait = isTablet && !isTabletLandscape
        val contentMaxWidth = when {
            isTablet -> 760.dp
            isLandscapePhone -> 680.dp
            else -> Dp.Unspecified
        }
        TurniLayoutMetrics(
            screenWidthDp = widthDp,
            screenHeightDp = heightDp,
            isCompactWidth = isCompactWidth,
            isTablet = isTablet,
            isLandscapePhone = isLandscapePhone,
            isTabletLandscape = isTabletLandscape,
            isTabletPortrait = isTabletPortrait,
            contentMaxWidth = contentMaxWidth,
        )
    }
}
