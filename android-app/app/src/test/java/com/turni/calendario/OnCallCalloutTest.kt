package com.turni.calendario

import com.turni.calendario.model.*
import com.turni.calendario.repository.DatabaseSnapshot
import com.turni.calendario.repository.ShiftRepository
import com.turni.calendario.sync.DatabaseRestore
import com.turni.calendario.sync.GoogleDriveBackupHelper
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class OnCallCalloutTest {

    @Test
    fun zeroOvertimeCalloutOnEmptyDayCountsCalloutWithoutWorkedDay() {
        val before = DatabaseSnapshot.capture()
        try {
            val day = LocalDate.of(2026, 12, 10)
            val base = DatabaseSnapshot(
                definitions = listOf(ShiftDefinition("m1", "Mattina", "MAT", "06:00", "14:00", workProfileId = "principale")),
                rotations = emptyList(),
                shifts = emptyMap(),
                extras = emptyMap(),
                profiles = listOf(WorkProfile("principale", "Lavoro 1")),
                activeWorkProfileId = "principale",
                activeRotationId = "",
                defaultRotationId = "",
                preferences = AppPreferences(autoBackupDaily = false),
                onCall = ReperibilitaConfig(),
                alarms = SmartAlarmsConfig(),
                holidayIds = emptySet()
            )
            DatabaseRestore.apply(base)

            ShiftRepository.saveOnCallCallout(
                date = day,
                callout = OnCallCallout(
                    id = "c1",
                    callTime = "22:10",
                    startTime = null,
                    endTime = null,
                    overtimeHours = 0f,
                    notes = "Solo verifica telefonica"
                )
            )

            val stats = ShiftRepository.getComprehensiveReportStats(day, day)
            assertEquals(1, stats.countOnCallCallouts)
            assertEquals(0f, stats.onCallOvertimeHours, 0.0001f)
            assertEquals(0f, stats.totalOvertimeHours, 0.0001f)
            assertEquals(0, stats.workedDays)
            assertTrue(ShiftRepository.isOnCall(day))
            assertEquals(true, ShiftRepository.getDayExtraInfo(day).isOnCallManual)
        } finally {
            DatabaseRestore.apply(before)
        }
    }

    @Test
    fun calculateCalloutDurationHoursHandlesMidnightRolloverAndInvalidInputs() {
        assertEquals(2.5f, calculateCalloutDurationHours("23:15", "01:45")!!, 0.0001f)
        assertEquals(2.5f, calculateCalloutDurationHours(" 23:00 ", " 01:30 ")!!, 0.0001f)
        assertEquals(16f, calculateCalloutDurationHours("08:00", "00:00")!!, 0.0001f)
        assertNull(calculateCalloutDurationHours("08:00", "08:00"))
        assertNull(calculateCalloutDurationHours("08:00", "00:01")) // 16h 01m > 16h
        assertNull(calculateCalloutDurationHours("invalid", "10:00"))
        assertNull(calculateCalloutDurationHours("10:00", ""))
        assertNull(calculateCalloutDurationHours(null, "10:00"))
    }

    @Test
    fun multipleCalloutsAndShiftOvertimeAggregateWithoutDoubleCounting() {
        val before = DatabaseSnapshot.capture()
        try {
            val day = LocalDate.of(2026, 12, 12)
            val def = ShiftDefinition("m1", "Mattina", "MAT", "06:00", "14:00", workProfileId = "principale")
            val shift = AssignedShift("s1", day, "m1", isOvertime = true, overtimeHours = 1.5f)
            val base = DatabaseSnapshot(
                definitions = listOf(def),
                rotations = emptyList(),
                shifts = mapOf(day to listOf(shift)),
                extras = mapOf(day to DayExtraInfo(day, overtimeHours = 1.5f)),
                profiles = listOf(WorkProfile("principale", "Lavoro 1")),
                activeWorkProfileId = "principale",
                activeRotationId = "",
                defaultRotationId = "",
                preferences = AppPreferences(autoBackupDaily = false),
                onCall = ReperibilitaConfig(),
                alarms = SmartAlarmsConfig(),
                holidayIds = emptySet(),
                extrasByProfile = mapOf("principale" to mapOf(day to DayExtraInfo(day, overtimeHours = 1.5f)))
            )
            DatabaseRestore.apply(base)

            ShiftRepository.saveOnCallCallout(day, OnCallCallout(id = "c1", callTime = "19:00", overtimeHours = 2.0f))
            ShiftRepository.saveOnCallCallout(day, OnCallCallout(id = "c2", callTime = "23:30", overtimeHours = 0.5f))

            // Legacy dayExtraInfo.overtimeHours remains exclusively the shift overtime cache.
            assertEquals(1.5f, ShiftRepository.getDayExtraInfo(day).overtimeHours, 0.0001f)

            val stats = ShiftRepository.getComprehensiveReportStats(day, day)
            assertEquals(2, stats.countOnCallCallouts)
            assertEquals(2.5f, stats.onCallOvertimeHours, 0.0001f)
            assertEquals(4.0f, stats.totalOvertimeHours, 0.0001f)
            assertEquals(1, stats.workedDays)
            assertEquals(12.0f, stats.totalHours, 0.0001f) // 8h shift + 1.5h shift OT + 2.5h callout OT
        } finally {
            DatabaseRestore.apply(before)
        }
    }

    @Test
    fun calloutsAreIsolatedByProfileAndSupportUndoAndSafeguard() {
        val before = DatabaseSnapshot.capture()
        try {
            val day = LocalDate.of(2026, 12, 14)
            val p1 = WorkProfile("p1", "Profilo 1", isDefault = true)
            val p2 = WorkProfile("p2", "Profilo 2", isDefault = false)
            val base = DatabaseSnapshot(
                definitions = listOf(ShiftDefinition("m1", "Mattina", "MAT", "06:00", "14:00", workProfileId = "p1")),
                rotations = emptyList(),
                shifts = emptyMap(),
                extras = emptyMap(),
                profiles = listOf(p1, p2),
                activeWorkProfileId = "p1",
                activeRotationId = "",
                defaultRotationId = "",
                preferences = AppPreferences(autoBackupDaily = false),
                onCall = ReperibilitaConfig(),
                alarms = SmartAlarmsConfig(),
                holidayIds = emptySet()
            )
            DatabaseRestore.apply(base)

            val longNote = "a".repeat(350)
            ShiftRepository.saveOnCallCallout(
                day,
                OnCallCallout(id = "c-p1", callTime = " 20:00 ", startTime = " ", endTime = "", overtimeHours = 99f, notes = "  $longNote  "),
                profileId = "p1"
            )
            ShiftRepository.saveOnCallCallout(
                day,
                OnCallCallout(id = "c-p2", callTime = "03:15", overtimeHours = 1.25f, notes = "Intervento P2"),
                profileId = "p2"
            )

            val p1List = ShiftRepository.getOnCallCallouts(day, "p1")
            assertEquals(1, p1List.size)
            assertEquals("20:00", p1List[0].callTime)
            assertNull(p1List[0].startTime)
            assertNull(p1List[0].endTime)
            assertEquals(24f, p1List[0].overtimeHours, 0.0001f)
            assertEquals(300, p1List[0].notes.length)

            assertEquals(1, ShiftRepository.getOnCallCallouts(day, "p2").size)
            assertEquals("c-p2", ShiftRepository.getOnCallCallouts(day, "p2").single().id)

            // Updating an existing callout by id works in-place.
            ShiftRepository.saveOnCallCallout(day, OnCallCallout(id = "c-p1", overtimeHours = 1.0f), profileId = "p1")
            assertEquals(1, ShiftRepository.getOnCallCallouts(day, "p1").size)
            assertEquals(1.0f, ShiftRepository.getOnCallCallouts(day, "p1").single().overtimeHours, 0.0001f)

            // Clearing shifts or turning off manual on-call does not wipe callouts.
            ShiftRepository.clearDayShifts(day)
            ShiftRepository.setDayOnCallManual(day, false)
            assertEquals(1, ShiftRepository.getOnCallCallouts(day, "p1").size)

            // Removing non-existing callout does not push an empty undo snapshot.
            ShiftRepository.removeOnCallCallout(day, "non-existent", "p1")
            assertTrue(ShiftRepository.undo()) // Undoes setDayOnCallManual(false)
            assertEquals(true, ShiftRepository.getDayExtraInfo(day, "p1").isOnCallManual)

            ShiftRepository.removeOnCallCallout(day, "c-p1", "p1")
            assertTrue(ShiftRepository.getOnCallCallouts(day, "p1").isEmpty())
            assertTrue(ShiftRepository.undo())
            assertEquals(1, ShiftRepository.getOnCallCallouts(day, "p1").size)
        } finally {
            DatabaseRestore.apply(before)
        }
    }

    @Test
    fun backupRoundTripsCalloutsHandlesLegacyV6AndRejectsInvalidOvertime() {
        val day = LocalDate.of(2026, 12, 18)
        val callout = OnCallCallout(
            id = "call-1",
            callTime = "21:40",
            startTime = "22:00",
            endTime = "00:30",
            overtimeHours = 2.5f,
            notes = "Guasto linea"
        )
        val extra = DayExtraInfo(date = day, isOnCallManual = true, onCallCallouts = listOf(callout))
        val snapshot = DatabaseSnapshot(
            definitions = listOf(ShiftDefinition("m1", "Mattina", "MAT", "06:00", "14:00", workProfileId = "principale")),
            rotations = emptyList(),
            shifts = emptyMap(),
            extras = mapOf(day to extra),
            profiles = listOf(WorkProfile("principale", "Lavoro 1")),
            activeWorkProfileId = "principale",
            activeRotationId = "",
            defaultRotationId = "",
            preferences = AppPreferences(autoBackupDaily = false),
            onCall = ReperibilitaConfig(),
            alarms = SmartAlarmsConfig(),
            holidayIds = emptySet(),
            extrasByProfile = mapOf("principale" to mapOf(day to extra))
        )

        val json = GoogleDriveBackupHelper.exportDatabaseToJson(snapshot)
        assertEquals(6, JSONObject(json).getInt("version"))

        val restored = DatabaseRestore.parse(json, snapshot)
        assertEquals(snapshot, restored)
        assertEquals(listOf(callout), restored.extrasByProfile["principale"]?.get(day)?.onCallCallouts)

        // Legacy v6 without onCallCallouts key parses as emptyList().
        val legacyObj = JSONObject(json)
        legacyObj.getJSONArray("dayExtraInfo").getJSONObject(0).remove("onCallCallouts")
        legacyObj.getJSONObject("dayExtraInfoByProfile").getJSONArray("principale").getJSONObject(0).remove("onCallCallouts")
        val legacyRestored = DatabaseRestore.parse(legacyObj.toString(), snapshot)
        assertEquals(emptyList<OnCallCallout>(), legacyRestored.extras[day]?.onCallCallouts)
        assertEquals(emptyList<OnCallCallout>(), legacyRestored.extrasByProfile["principale"]?.get(day)?.onCallCallouts)

        // Reject negative, >24, and NaN overtimeHours in extras and extrasByProfile.
        listOf<Any>(-0.5, 24.5, "NaN").forEach { invalidValue ->
            val bad = JSONObject(json)
            val badArr = JSONArray().put(
                JSONObject()
                    .put("id", "bad-1")
                    .put("overtimeHours", invalidValue)
            )
            bad.getJSONArray("dayExtraInfo").getJSONObject(0).put("onCallCallouts", badArr)
            try {
                DatabaseRestore.parse(bad.toString(), snapshot)
                fail("Expected IllegalArgumentException for overtimeHours=$invalidValue in dayExtraInfo")
            } catch (_: IllegalArgumentException) {
                // Expected
            }

            val badProfile = JSONObject(json)
            badProfile.getJSONObject("dayExtraInfoByProfile")
                .getJSONArray("principale")
                .getJSONObject(0)
                .put("onCallCallouts", badArr)
            try {
                DatabaseRestore.parse(badProfile.toString(), snapshot)
                fail("Expected IllegalArgumentException for overtimeHours=$invalidValue in dayExtraInfoByProfile")
            } catch (_: IllegalArgumentException) {
                // Expected
            }
        }
    }

    @Test
    fun comprehensiveStatsCountOnCallDayWhenCalloutExistsOnSecondaryProfile() {
        val before = DatabaseSnapshot.capture()
        try {
            val day = LocalDate.of(2026, 12, 18)
            val p1 = WorkProfile("p1", "Primario", isDefault = true)
            val p2 = WorkProfile("p2", "Secondario", isDefault = false)
            ShiftRepository.workProfiles.clear()
            ShiftRepository.workProfiles.addAll(listOf(p1, p2))
            ShiftRepository.activeWorkProfileId = p1.id
            ShiftRepository.dayExtraInfoByProfile.clear()
            ShiftRepository.reperibilitaByProfile.clear()
            ShiftRepository.calendarShifts.clear()

            ShiftRepository.saveOnCallCallout(
                date = day,
                callout = OnCallCallout(id = "sec-1", callTime = "03:00", overtimeHours = 0f),
                profileId = p2.id
            )

            val stats = ShiftRepository.getComprehensiveReportStats(day, day)
            assertEquals(1, stats.countReperibilita)
            assertEquals(1, stats.countOnCallCallouts)
            assertEquals(0f, stats.onCallOvertimeHours, 0.001f)
            assertEquals(0, stats.workedDays)
        } finally {
            DatabaseRestore.apply(before)
        }
    }

    @Test
    fun threeCalloutsOnSameDayAggregateCountAndOvertimeExactly() {
        val before = DatabaseSnapshot.capture()
        try {
            val day = LocalDate.of(2026, 12, 20)
            val base = DatabaseSnapshot(
                definitions = listOf(ShiftDefinition("m1", "Mattina", "MAT", "06:00", "14:00", workProfileId = "principale")),
                rotations = emptyList(),
                shifts = emptyMap(),
                extras = emptyMap(),
                profiles = listOf(WorkProfile("principale", "Lavoro 1")),
                activeWorkProfileId = "principale",
                activeRotationId = "",
                defaultRotationId = "",
                preferences = AppPreferences(autoBackupDaily = false),
                onCall = ReperibilitaConfig(),
                alarms = SmartAlarmsConfig(),
                holidayIds = emptySet()
            )
            DatabaseRestore.apply(base)

            ShiftRepository.saveOnCallCallout(
                day,
                OnCallCallout(id = "c1", callTime = "06:00", startTime = "06:00", endTime = "07:30", overtimeHours = 1.5f)
            )
            ShiftRepository.saveOnCallCallout(
                day,
                OnCallCallout(id = "c2", callTime = "14:00", startTime = null, endTime = null, overtimeHours = 0f, notes = "Solo telefonata")
            )
            ShiftRepository.saveOnCallCallout(
                day,
                OnCallCallout(id = "c3", callTime = "23:15", startTime = "23:15", endTime = "01:45", overtimeHours = 2.5f)
            )

            val stats = ShiftRepository.getComprehensiveReportStats(day, day)
            assertEquals(3, stats.countOnCallCallouts)
            assertEquals(4.0f, stats.onCallOvertimeHours, 0.0001f)
            assertEquals(4.0f, stats.totalOvertimeHours, 0.0001f)
            assertEquals(1, stats.workedDays)
            assertEquals(4.0f, stats.totalHours, 0.0001f)
            assertTrue(ShiftRepository.isOnCall(day))
        } finally {
            DatabaseRestore.apply(before)
        }
    }
}
