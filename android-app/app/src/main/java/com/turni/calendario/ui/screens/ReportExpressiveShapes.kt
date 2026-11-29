package com.turni.calendario.ui.screens

import androidx.compose.ui.graphics.Path
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

private data class PolarHarmonic(val frequency: Int, val amplitude: Double, val phase: Double = 0.0)

private data class OrganicShapeSpec(val baseRadius: Double, val harmonics: List<PolarHarmonic>)

internal val reportShapeKeys = listOf(
    "flower",
    "clover",
    "sunny",
    "scallop",
    "cloud",
    "softBurst",
    "pebble",
    "cookie4",
    "softDiamond",
    "droplet",
    "puffy",
    "bloom",
)

private val organicShapeSpecs = mapOf(
    "flower" to OrganicShapeSpec(
        baseRadius = 0.870,
        harmonics = listOf(
            PolarHarmonic(5, 0.088, -5.0 * PI / 2.0),
            PolarHarmonic(10, 0.018, -10.0 * PI / 2.0),
        ),
    ),
    "clover" to OrganicShapeSpec(
        baseRadius = 0.865,
        harmonics = listOf(
            PolarHarmonic(3, 0.095, 3.0 * PI / 2.0),
            PolarHarmonic(6, 0.018, 6.0 * PI / 2.0),
        ),
    ),
    "sunny" to OrganicShapeSpec(
        baseRadius = 0.880,
        harmonics = listOf(
            PolarHarmonic(8, 0.082),
            PolarHarmonic(16, 0.014),
        ),
    ),
    "scallop" to OrganicShapeSpec(
        baseRadius = 0.905,
        harmonics = listOf(
            PolarHarmonic(10, 0.062),
        ),
    ),
    "cloud" to OrganicShapeSpec(
        baseRadius = 0.885,
        harmonics = listOf(
            PolarHarmonic(5, 0.055, -0.4),
            PolarHarmonic(2, 0.024, 0.5),
            PolarHarmonic(3, 0.015, -PI / 2.0),
        ),
    ),
    "softBurst" to OrganicShapeSpec(
        baseRadius = 0.885,
        harmonics = listOf(
            PolarHarmonic(12, 0.074),
            PolarHarmonic(24, 0.014),
        ),
    ),
    "pebble" to OrganicShapeSpec(
        baseRadius = 0.880,
        harmonics = listOf(
            PolarHarmonic(2, 0.060, -0.65),
            PolarHarmonic(3, 0.028, 0.9),
            PolarHarmonic(1, 0.010, -PI / 2.0),
        ),
    ),
    "cookie4" to OrganicShapeSpec(
        baseRadius = 0.885,
        harmonics = listOf(
            PolarHarmonic(4, -0.072),
            PolarHarmonic(8, -0.016),
        ),
    ),
    "softDiamond" to OrganicShapeSpec(
        baseRadius = 0.858,
        harmonics = listOf(
            PolarHarmonic(4, 0.098),
            PolarHarmonic(8, 0.020),
        ),
    ),
    "droplet" to OrganicShapeSpec(
        baseRadius = 0.885,
        harmonics = listOf(
            PolarHarmonic(1, -0.042, PI / 2.0),
            PolarHarmonic(2, 0.042, PI),
            PolarHarmonic(3, 0.062, 3.0 * PI / 2.0),
        ),
    ),
    "puffy" to OrganicShapeSpec(
        baseRadius = 0.895,
        harmonics = listOf(
            PolarHarmonic(7, 0.058, 0.3),
            PolarHarmonic(2, 0.020, -0.4 - PI / 2.0),
        ),
    ),
    "bloom" to OrganicShapeSpec(
        baseRadius = 0.870,
        harmonics = listOf(
            PolarHarmonic(6, 0.086),
            PolarHarmonic(12, 0.018),
        ),
    ),
)

private fun specFor(name: String): OrganicShapeSpec =
    organicShapeSpecs[name] ?: organicShapeSpecs.getValue("scallop")

internal fun reportShapeNormalizedRadius(name: String, angleRadians: Double): Double {
    val spec = specFor(name)
    var radius = spec.baseRadius
    for (harmonic in spec.harmonics) {
        radius += harmonic.amplitude * cos(harmonic.frequency * angleRadians + harmonic.phase)
    }
    return radius
}

private fun evaluatePolarPoint(
    spec: OrganicShapeSpec,
    angle: Double,
    cx: Double,
    cy: Double,
    rx: Double,
    ry: Double,
): DoubleArray {
    var radius = spec.baseRadius
    var derivative = 0.0
    for (harmonic in spec.harmonics) {
        val theta = harmonic.frequency * angle + harmonic.phase
        radius += harmonic.amplitude * cos(theta)
        derivative -= harmonic.frequency * harmonic.amplitude * sin(theta)
    }
    val cosT = cos(angle)
    val sinT = sin(angle)
    val x = cx + rx * radius * cosT
    val y = cy + ry * radius * sinT
    val dx = rx * (derivative * cosT - radius * sinT)
    val dy = ry * (derivative * sinT + radius * cosT)
    return doubleArrayOf(x, y, dx, dy)
}

/** Builds a smooth closed Material 3 Expressive silhouette scaled to [width] x [height]. */
internal fun reportShapePath(name: String, width: Float = 160f, height: Float = 160f): Path {
    if (width <= 0f || height <= 0f) return Path()
    val spec = specFor(name)
    val steps = 64
    val step = 2.0 * PI / steps
    val cx = width * 0.5
    val cy = height * 0.5
    val rx = width * 0.5
    val ry = height * 0.5
    var p = evaluatePolarPoint(spec, 0.0, cx, cy, rx, ry)
    return Path().apply {
        moveTo(p[0].toFloat(), p[1].toFloat())
        for (index in 1..steps) {
            val q = evaluatePolarPoint(spec, index * step, cx, cy, rx, ry)
            cubicTo(
                (p[0] + p[2] * step / 3.0).toFloat(),
                (p[1] + p[3] * step / 3.0).toFloat(),
                (q[0] - q[2] * step / 3.0).toFloat(),
                (q[1] - q[3] * step / 3.0).toFloat(),
                q[0].toFloat(),
                q[1].toFloat(),
            )
            p = q
        }
        close()
    }
}

internal fun reportShapePlan(keys: List<String>): List<String> {
    var seed = 2166136261L.toInt()
    for (char in keys.firstOrNull() ?: "TurniSync") {
        seed = (seed xor char.code) * 16777619
    }
    if (seed == 0) seed = 0x9E3779B9.toInt()
    fun random(): Double {
        seed = seed xor (seed shl 13)
        seed = seed xor (seed ushr 17)
        seed = seed xor (seed shl 5)
        return (seed.toLong() and 0xffffffffL) / 4294967296.0
    }
    val result = mutableListOf<String>()
    var bag = mutableListOf<String>()
    keys.forEach {
        if (bag.isEmpty()) {
            bag = reportShapeKeys.toMutableList()
            for (i in bag.lastIndex downTo 1) {
                val j = floor(random() * (i + 1)).toInt()
                val old = bag[i]
                bag[i] = bag[j]
                bag[j] = old
            }
        }
        val candidate = bag.indexOfFirst {
            it != result.lastOrNull() && it != result.getOrNull(result.size - 2)
        }.coerceAtLeast(0)
        result.add(bag.removeAt(candidate))
    }
    return result
}
