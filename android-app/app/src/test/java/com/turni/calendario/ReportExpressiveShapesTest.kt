package com.turni.calendario

import com.turni.calendario.ui.screens.reportShapeKeys
import com.turni.calendario.ui.screens.reportShapeNormalizedRadius
import com.turni.calendario.ui.screens.reportShapePlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class ReportExpressiveShapesTest {
    @Test
    fun shapePoolHasOrganicShapesWithoutFormalGeometry() {
        assertTrue(reportShapeKeys.size in 10..12)
        assertEquals(reportShapeKeys.size, reportShapeKeys.distinct().size)
        val retired = setOf("hexagon", "octagon", "squircle", "circle", "arch", "cushion")
        assertTrue(reportShapeKeys.none { it in retired })
    }

    @Test
    fun shapePlanMatchesLengthAndAvoidsAdjacentDuplicates() {
        assertTrue(reportShapePlan(emptyList()).isEmpty())

        val single = reportShapePlan(listOf("model:mattina"))
        assertEquals(1, single.size)
        assertTrue(single.single() in reportShapeKeys)

        val keys = List(36) { index -> "model:shift_$index" }
        val plan = reportShapePlan(keys)
        assertEquals(keys.size, plan.size)
        assertEquals(plan, reportShapePlan(keys))
        assertTrue(plan.all { it in reportShapeKeys })

        for (i in 0 until plan.lastIndex) {
            assertFalse("Adjacent shapes must differ at $i", plan[i] == plan[i + 1])
            if (i + 2 < plan.size) {
                assertFalse("Distance-2 shapes must differ at $i", plan[i] == plan[i + 2])
            }
        }
    }

    @Test
    fun everyShapeMaintainsSafeInnerRadiusAndBoundedExtent() {
        val steps = 120
        val namesToVerify = reportShapeKeys + "unknown-fallback"
        for (name in namesToVerify) {
            var minRadius = Double.POSITIVE_INFINITY
            var maxRadius = Double.NEGATIVE_INFINITY
            for (step in 0 until steps) {
                val angle = 2.0 * PI * step / steps
                val r = reportShapeNormalizedRadius(name, angle)
                assertTrue("Radius must be finite for $name", r.isFinite())
                if (r < minRadius) minRadius = r
                if (r > maxRadius) maxRadius = r
            }
            assertTrue("Safe inner radius too small for $name: $minRadius", minRadius >= 0.72)
            assertTrue("Outer radius exceeds bounds for $name: $maxRadius", maxRadius <= 0.99)
        }
    }
}
