package com.turni.calendario

import androidx.compose.ui.graphics.Color
import com.turni.calendario.ui.theme.DarkCalendarBackdrop
import com.turni.calendario.ui.theme.LightCalendarBackdrop
import com.turni.calendario.ui.theme.MIN_OKLAB_DISTINCT_DISTANCE
import com.turni.calendario.ui.theme.MIN_TILE_CONTRAST_RATIO
import com.turni.calendario.ui.theme.checkColorDualThemeReadability
import com.turni.calendario.ui.theme.contrastRatio
import com.turni.calendario.ui.theme.expressiveColorPool
import com.turni.calendario.ui.theme.oklabDistance
import com.turni.calendario.ui.theme.pickBestDefaultColor
import com.turni.calendario.ui.theme.readableInk
import com.turni.calendario.ui.theme.shiftDisplayColor
import com.turni.calendario.ui.theme.suggestDistinctColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartColorSuggestionsTest {

    @Test
    fun suggestDistinctColors_returnsRequestedCountWithoutDuplicates() {
        val suggested = suggestDistinctColors(existingColors = emptyList(), count = 6, dark = false)
        assertEquals(6, suggested.size)
        assertEquals(6, suggested.map { it.hex }.distinct().size)

        val overflow = suggestDistinctColors(existingColors = emptyList(), count = 16, dark = true)
        assertEquals(16, overflow.size)
        assertEquals(16, overflow.map { it.hex }.distinct().size)
    }

    @Test
    fun suggestDistinctColors_avoidsUsedFamiliesAndMaximizesOklabDistance() {
        val coral = 0xFFD9AE9BL
        val azure = 0xFF9EC4DEL
        val mint = 0xFF97C6BFL
        val used = listOf(coral, azure, mint)

        val suggested = suggestDistinctColors(existingColors = used, count = 6, dark = true)
        assertEquals(6, suggested.size)
        assertEquals(6, suggested.map { it.hex }.distinct().size)

        for (candidate in suggested) {
            for (existing in used) {
                assertTrue(
                    "Expected ${candidate.name} to stay distinct from 0x${existing.toString(16)}",
                    oklabDistance(candidate.hex, existing) > MIN_OKLAB_DISTINCT_DISTANCE,
                )
            }
        }

        val bestDefault = pickBestDefaultColor(used, dark = true)
        assertEquals(suggested.first().hex, bestDefault)
    }

    @Test
    fun suggestDistinctColors_recognizesLegacyHexAlias() {
        val legacyMorningAmber = 0xFFF2C46DL
        val canonicalAmber = 0xFFDBC38EL

        val suggestedLight = suggestDistinctColors(
            existingColors = listOf(legacyMorningAmber),
            count = 6,
            dark = false,
        )
        assertTrue(
            "Legacy amber should be recognized as Ambra and excluded",
            suggestedLight.none { it.hex == canonicalAmber },
        )

        val suggestedDark = suggestDistinctColors(
            existingColors = listOf(legacyMorningAmber),
            count = 6,
            dark = true,
        )
        assertTrue(
            "Legacy amber should be recognized as Ambra and excluded in dark mode",
            suggestedDark.none { it.hex == canonicalAmber },
        )
    }

    @Test
    fun suggestDistinctColors_allowsCurrentColorWhenEditing() {
        val amber = 0xFFDBC38EL
        val existing = listOf(amber)
        val suggested = suggestDistinctColors(
            existingColors = existing,
            count = 16,
            currentColor = amber,
            dark = true,
        )
        assertEquals(16, suggested.size)
        assertTrue(suggested.any { it.hex == amber })
    }

    @Test
    fun expressiveColorPool_allColorsHaveReadableContrastInBothThemes() {
        assertEquals(16, expressiveColorPool.size)
        assertEquals(16, expressiveColorPool.map { it.hex }.distinct().size)

        for (candidate in expressiveColorPool) {
            val lightFill = shiftDisplayColor(Color(candidate.hex), dark = false)
            val darkFill = shiftDisplayColor(Color(candidate.hex), dark = true)

            val lightBgContrast = contrastRatio(lightFill, LightCalendarBackdrop)
            val darkBgContrast = contrastRatio(darkFill, DarkCalendarBackdrop)
            assertTrue(
                "${candidate.name} light contrast vs #FFFFFF was $lightBgContrast",
                lightBgContrast >= MIN_TILE_CONTRAST_RATIO,
            )
            assertTrue(
                "${candidate.name} dark contrast vs #192229 was $darkBgContrast",
                darkBgContrast >= 2.2f,
            )

            val lightInk = readableInk(lightFill, Color(0xFF211728))
            val darkInk = readableInk(darkFill, Color(0xFF211728))
            assertTrue(
                "${candidate.name} light ink contrast was ${contrastRatio(lightFill, lightInk)}",
                contrastRatio(lightFill, lightInk) >= 4.5f,
            )
            assertTrue(
                "${candidate.name} dark ink contrast was ${contrastRatio(darkFill, darkInk)}",
                contrastRatio(darkFill, darkInk) >= 4.5f,
            )
        }
    }

    @Test
    fun checkColorDualThemeReadability_flagsExtremesAndAllowsPool() {
        val whiteWarning = checkColorDualThemeReadability(0xFFFFFFFFL)
        assertNotNull(whiteWarning)
        assertTrue(whiteWarning!!.lowOnLight)

        val blackWarning = checkColorDualThemeReadability(0xFF000000L)
        assertNotNull(blackWarning)
        assertTrue(blackWarning!!.lowOnDark)

        for (candidate in expressiveColorPool) {
            assertNull(
                "Expected no contrast warning for ${candidate.name}",
                checkColorDualThemeReadability(candidate.hex),
            )
        }
    }
}
