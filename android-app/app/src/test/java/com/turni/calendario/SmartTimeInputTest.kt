package com.turni.calendario

import com.turni.calendario.ui.screens.formatSmartTimeTyping
import com.turni.calendario.ui.screens.normalizeSmartTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SmartTimeInputTest {

    @Test
    fun formatSmartTimeTypingHandlesSmartPrefixesAndColonInsertion() {
        assertEquals("06:", formatSmartTimeTyping("", "6"))
        assertEquals("06:3", formatSmartTimeTyping("06:", "06:3"))
        assertEquals("06:30", formatSmartTimeTyping("06:3", "06:30"))
        assertEquals("1", formatSmartTimeTyping("", "1"))
        assertEquals("14:", formatSmartTimeTyping("1", "14"))
        assertEquals("14:30", formatSmartTimeTyping("14:", "14:30"))
        assertEquals("02:", formatSmartTimeTyping("2", "2:"))
        assertEquals("02:5", formatSmartTimeTyping("2", "25"))
        assertEquals("14:", formatSmartTimeTyping("14:", "14::"))
        assertEquals("", formatSmartTimeTyping("", "abc"))
    }

    @Test
    fun formatSmartTimeTypingAllowsBackspaceWithoutTrappingColon() {
        assertEquals("06", formatSmartTimeTyping("06:", "06"))
        assertEquals("0", formatSmartTimeTyping("06", "0"))
        assertEquals("", formatSmartTimeTyping("0", ""))
        assertEquals("14:3", formatSmartTimeTyping("14:30", "14:3"))
    }

    @Test
    fun normalizeSmartTimeParsesShorthandAndRejectsInvalidValues() {
        assertEquals("06:00", normalizeSmartTime("6"))
        assertEquals("06:00", normalizeSmartTime("06"))
        assertEquals("06:00", normalizeSmartTime("6:"))
        assertEquals("06:00", normalizeSmartTime("06:"))
        assertEquals("06:30", normalizeSmartTime("630"))
        assertEquals("14:30", normalizeSmartTime("1430"))
        assertEquals("06:50", normalizeSmartTime("6:5"))
        assertEquals("00:05", normalizeSmartTime("0:05"))
        assertNull(normalizeSmartTime("25"))
        assertNull(normalizeSmartTime(""))
        assertNull(normalizeSmartTime("   "))
        assertNull(normalizeSmartTime("14:60"))
        assertNull(normalizeSmartTime("9999"))
        assertNull(normalizeSmartTime("ab:cd"))
    }
}
