package com.turni.calendario.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.cbrt
import kotlin.math.pow
import kotlin.math.sqrt

internal data class ExpressiveColorCandidate(val hex: Long, val name: String)

internal data class ColorContrastWarning(
    val lowOnLight: Boolean,
    val lowOnDark: Boolean,
    val message: String,
)

internal const val MIN_OKLAB_DISTINCT_DISTANCE = 0.045f
internal const val MIN_TILE_CONTRAST_RATIO = 1.35f

internal val LightCalendarBackdrop = Color(0xFFFFFFFF)
internal val DarkCalendarBackdrop = Color(0xFF192229)

/**
 * Curated 16-color pool: the 8 official ShiftTone colors plus 8 complementary
 * expressive pastels with verified contrast in both light and dark themes.
 */
internal val expressiveColorPool: List<ExpressiveColorCandidate> = listOf(
    // Official ShiftTone colors (dark-base canonical hexes)
    ExpressiveColorCandidate(0xFFDBC38EL, "Ambra"),
    ExpressiveColorCandidate(0xFFD9AE9BL, "Corallo"),
    ExpressiveColorCandidate(0xFFAEBCE4L, "Lavanda"),
    ExpressiveColorCandidate(0xFF97C6BFL, "Menta"),
    ExpressiveColorCandidate(0xFF9EC4DEL, "Azzurro"),
    ExpressiveColorCandidate(0xFFC6AAC4L, "Malva"),
    ExpressiveColorCandidate(0xFFB9CB9AL, "Salvia"),
    ExpressiveColorCandidate(0xFFB8C1C8L, "Perla"),
    // Complementary expressive pastels
    ExpressiveColorCandidate(0xFFE8B482L, "Albicocca"),
    ExpressiveColorCandidate(0xFFE29EB0L, "Rosa Antico"),
    ExpressiveColorCandidate(0xFF7FC4D1L, "Ottanio"),
    ExpressiveColorCandidate(0xFF9EA6E5L, "Indaco"),
    ExpressiveColorCandidate(0xFFC8D68CL, "Pistacchio"),
    ExpressiveColorCandidate(0xFFD99A88L, "Terracotta"),
    ExpressiveColorCandidate(0xFF8FB4D9L, "Carta da Zucchero"),
    ExpressiveColorCandidate(0xFFD1A3D6L, "Orchidea"),
)

private data class Oklab(val l: Double, val a: Double, val b: Double)

private fun srgbChannelToLinear(channel: Int): Double {
    val c = (channel and 0xFF) / 255.0
    return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
}

private fun hexToOklab(hex: Long): Oklab {
    val r = srgbChannelToLinear(((hex shr 16) and 0xFFL).toInt())
    val g = srgbChannelToLinear(((hex shr 8) and 0xFFL).toInt())
    val b = srgbChannelToLinear((hex and 0xFFL).toInt())

    val l = 0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b
    val m = 0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b
    val s = 0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b

    val lRoot = cbrt(l)
    val mRoot = cbrt(m)
    val sRoot = cbrt(s)

    return Oklab(
        l = 0.2104542553 * lRoot + 0.7936177850 * mRoot - 0.0040720468 * sRoot,
        a = 1.9779984951 * lRoot - 2.4285922050 * mRoot + 0.4505937099 * sRoot,
        b = 0.0259040371 * lRoot + 0.7827717662 * mRoot - 0.8086757660 * sRoot,
    )
}

/** Perceptual Euclidean distance between two ARGB hex colors in OKLab space. */
internal fun oklabDistance(hexA: Long, hexB: Long): Float {
    val a = hexToOklab(hexA)
    val b = hexToOklab(hexB)
    val dl = a.l - b.l
    val da = a.a - b.a
    val db = a.b - b.b
    return sqrt(dl * dl + da * da + db * db).toFloat()
}

private fun canonicalizeColorHex(hex: Long, dark: Boolean): Long {
    val opaque = hex or 0xFF000000L
    val resolved = shiftDisplayColor(Color(opaque), dark = dark)
    return 0xFF000000L or (resolved.toArgb().toLong() and 0xFFFFFFFFL)
}

private fun minDistanceTo(candidate: Long, others: List<Long>): Float {
    if (others.isEmpty()) return Float.MAX_VALUE
    var minDist = Float.MAX_VALUE
    for (other in others) {
        val dist = oklabDistance(candidate, other)
        if (dist < minDist) minDist = dist
    }
    return minDist
}

/**
 * Pure, deterministic farthest-point sampling in OKLab space over [expressiveColorPool].
 * Canonicalizes legacy hex aliases through [shiftDisplayColor] so older saved palettes
 * are recognized and not re-suggested.
 */
internal fun suggestDistinctColors(
    existingColors: Collection<Long>,
    count: Int = 6,
    currentColor: Long? = null,
    dark: Boolean = false,
): List<ExpressiveColorCandidate> {
    if (count <= 0) return emptyList()

    val canonicalCurrent = currentColor?.let { canonicalizeColorHex(it, dark) }
    var removedCurrent = false
    val filteredExisting = existingColors.mapNotNull { hex ->
        val canonical = canonicalizeColorHex(hex, dark)
        if (canonicalCurrent != null && !removedCurrent && canonical == canonicalCurrent) {
            removedCurrent = true
            null
        } else {
            canonical
        }
    }.distinct()

    val candidatesWithCanonical = expressiveColorPool.map { candidate ->
        candidate to canonicalizeColorHex(candidate.hex, dark)
    }

    val picked = ArrayList<ExpressiveColorCandidate>(count.coerceAtMost(expressiveColorPool.size))
    val pickedCanonical = ArrayList<Long>(count.coerceAtMost(expressiveColorPool.size))
    val remaining = candidatesWithCanonical.toMutableList()

    // Phase 1: prefer candidates well separated from every existing color.
    while (picked.size < count) {
        val eligible = remaining.filter { (_, canonical) ->
            minDistanceTo(canonical, filteredExisting) > MIN_OKLAB_DISTINCT_DISTANCE
        }
        if (eligible.isEmpty()) break

        val referenceSet = if (pickedCanonical.isEmpty()) {
            filteredExisting
        } else {
            filteredExisting + pickedCanonical
        }

        val best = if (referenceSet.isEmpty()) {
            eligible.first()
        } else {
            eligible.maxByOrNull { (_, canonical) -> minDistanceTo(canonical, referenceSet) }!!
        }

        picked.add(best.first)
        pickedCanonical.add(best.second)
        remaining.remove(best)
    }

    // Phase 2: if fewer than `count` unused candidates remain, maximize distance to picked ones.
    while (picked.size < count && remaining.isNotEmpty()) {
        val referenceSet = if (pickedCanonical.isNotEmpty()) pickedCanonical else filteredExisting
        val best = if (referenceSet.isEmpty()) {
            remaining.first()
        } else {
            remaining.maxByOrNull { (_, canonical) -> minDistanceTo(canonical, referenceSet) }!!
        }

        picked.add(best.first)
        pickedCanonical.add(best.second)
        remaining.remove(best)
    }

    return picked
}

internal fun pickBestDefaultColor(
    existingColors: Collection<Long>,
    dark: Boolean = false,
): Long = suggestDistinctColors(existingColors, count = 1, currentColor = null, dark = dark)
    .firstOrNull()?.hex ?: expressiveColorPool.first().hex

internal fun checkColorDualThemeReadability(hex: Long): ColorContrastWarning? {
    val raw = Color(hex or 0xFF000000L)
    val lightFill = shiftDisplayColor(raw, dark = false)
    val darkFill = shiftDisplayColor(raw, dark = true)
    val lowOnLight = contrastRatio(lightFill, LightCalendarBackdrop) < MIN_TILE_CONTRAST_RATIO
    val lowOnDark = contrastRatio(darkFill, DarkCalendarBackdrop) < MIN_TILE_CONTRAST_RATIO
    if (!lowOnLight && !lowOnDark) return null

    val message = when {
        lowOnLight && lowOnDark -> "Basso contrasto sia nel tema chiaro che scuro"
        lowOnLight -> "Poco leggibile sul tema chiaro: verrà aggiunto un bordo"
        else -> "Poco leggibile sul tema scuro: verrà aggiunto un bordo"
    }
    return ColorContrastWarning(lowOnLight = lowOnLight, lowOnDark = lowOnDark, message = message)
}
