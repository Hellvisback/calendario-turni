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

class AvailabilityCalloutTest {

    @Test
    fun availabilityCalloutCrudDoesNotEnableOnCall() {
        val before = DatabaseSnapshot.capture()
        try {
            val day = LocalDate.of(2026, 12, 11)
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

            assertFalse(ShiftRepository.isOnCall(day))
            assertNull(ShiftRepository.getDayExtraInfo(day).isOnCallManual)

            // Save
            ShiftRepository.saveAvailabilityCallout(
                date = day,
                callout = OnCallCallout(
                    id = "av-1",
                    callTime = " 18:10 ",
                    startTime = "18:30",
                    endTime = "20:00",
                    overtimeHours = 1.5f,
                    notes = "  Copertura turno  "
                )
            )
            assertFalse(ShiftRepository.isOnCall(day))
            assertNull(ShiftRepository.getDayExtraInfo(day).isOnCallManual)

            val saved = ShiftRepository.getAvailabilityCallouts(day)
            assertEquals(1, saved.size)
            assertEquals("18:10", saved[0].callTime)
            assertEquals("Copertura turno", saved[0].notes)
            assertEquals(1.5f, saved[0].overtimeHours, 0.0001f)

            val statsAfterSave = ShiftRepository.getComprehensiveReportStats(day, day)
            assertEquals(1, statsAfterSave.countAvailabilityCallouts)
            assertEquals(1.5f, statsAfterSave.availabilityOvertimeHours, 0.0001f)
            assertEquals(0, statsAfterSave.countOnCallCallouts)
            assertEquals(0f, statsAfterSave.onCallOvertimeHours, 0.0001f)
            assertEquals(0, statsAfterSave.countReperibilita)
            assertEquals(1.5f, statsAfterSave.totalOvertimeHours, 0.0001f)
            assertEquals(1.5f, statsAfterSave.totalHours, 0.0001f)
            assertEquals(1, statsAfterSave.workedDays)

            // Edit in-place
            ShiftRepository.saveAvailabilityCallout(
                date = day,
                callout = OnCallCallout(
                    id = "av-1",
                    callTime = "18:15",
                    overtimeHours = 0f,
                    notes = "Solo telefonata"
                )
            )
            assertFalse(ShiftRepository.isOnCall(day))
            assertEquals(1, ShiftRepository.getAvailabilityCallouts(day).size)
            assertEquals(0f, ShiftRepository.getAvailabilityCallouts(day).single().overtimeHours, 0.0001f)

            val statsZero = ShiftRepository.getComprehensiveReportStats(day, day)
            assertEquals(1, statsZero.countAvailabilityCallouts)
            assertEquals(0f, statsZero.availabilityOvertimeHours, 0.0001f)
            assertEquals(0, statsZero.workedDays)
            assertEquals(0, statsZero.countReperibilita)

            // Remove
            ShiftRepository.removeAvailabilityCallout(day, "av-1")
            assertTrue(ShiftRepository.getAvailabilityCallouts(day).isEmpty())
            assertFalse(ShiftRepository.isOnCall(day))
            assertTrue(ShiftRepository.undo())
            assertEquals(1, ShiftRepository.getAvailabilityCallouts(day).size)
        } finally {
            DatabaseRestore.apply(before)
        }
    }

    @Test
    fun availabilityAndOnCallCalloutsCoexistOnSameDay() {
        val before = DatabaseSnapshot.capture()
        try {
            val day = LocalDate.of(2026, 12, 15)
            val def = ShiftDefinition("m1", "Mattina", "MAT", "06:00", "14:00", workProfileId = "principale")
            val shift = AssignedShift("s1", day, "m1", isOvertime = true, overtimeHours = 1.0f)
            val base = DatabaseSnapshot(
                definitions = listOf(def),
                rotations = emptyList(),
                shifts = mapOf(day to listOf(shift)),
                extras = mapOf(day to DayExtraInfo(day, overtimeHours = 1.0f)),
                profiles = listOf(WorkProfile("principale", "Lavoro 1")),
                activeWorkProfileId = "principale",
                activeRotationId = "",
                defaultRotationId = "",
                preferences = AppPreferences(autoBackupDaily = false),
                onCall = ReperibilitaConfig(),
                alarms = SmartAlarmsConfig(),
                holidayIds = emptySet(),
                extrasByProfile = mapOf("principale" to mapOf(day to DayExtraInfo(day, overtimeHours = 1.0f)))
            )
            DatabaseRestore.apply(base)

            // Add availability callout first (must not turn on reperibilita).
            ShiftRepository.saveAvailabilityCallout(day, OnCallCallout(id = "av-1", overtimeHours = 2.0f))
            assertFalse(ShiftRepository.isOnCall(day))

            // Add on-call callout on the same day.
            ShiftRepository.saveOnCallCallout(day, OnCallCallout(id = "oc-1", overtimeHours = 1.5f))
            assertTrue(ShiftRepository.isOnCall(day))

            // Both lists preserved independently.
            assertEquals(listOf("av-1"), ShiftRepository.getAvailabilityCallouts(day).map { it.id })
            assertEquals(listOf("oc-1"), ShiftRepository.getOnCallCallouts(day).map { it.id })

            val stats = ShiftRepository.getComprehensiveReportStats(day, day)
            assertEquals(1, stats.countReperibilita)
            assertEquals(1, stats.countOnCallCallouts)
            assertEquals(1.5f, stats.onCallOvertimeHours, 0.0001f)
            assertEquals(1, stats.countAvailabilityCallouts)
            assertEquals(2.0f, stats.availabilityOvertimeHours, 0.0001f)
            assertEquals(4.5f, stats.totalOvertimeHours, 0.0001f) // 1.0 shift + 1.5 on-call + 2.0 availability
            assertEquals(12.5f, stats.totalHours, 0.0001f) // 8.0 shift + 4.5 overtime
            assertEquals(1, stats.workedDays)

            // Clear all shifts wipes both callout lists across all profiles while keeping notes.
            ShiftRepository.saveDayAnnotations(day, "Nota preservata", emptyList())
            ShiftRepository.clearAllShifts()
            assertTrue(ShiftRepository.getOnCallCallouts(day).isEmpty())
            assertTrue(ShiftRepository.getAvailabilityCallouts(day).isEmpty())
            assertEquals("Nota preservata", ShiftRepository.getDayExtraInfo(day).notes)
        } finally {
            DatabaseRestore.apply(before)
        }
    }

    @Test
    fun backupRoundTripAndLegacyV6WithoutAvailabilityCallouts() {
        val before = DatabaseSnapshot.capture()
        try {
            val day = LocalDate.of(2026, 12, 19)
            val onCall = OnCallCallout(id = "oc-1", callTime = "21:00", overtimeHours = 1.0f, notes = "Reperibilità")
            val availability = OnCallCallout(
                id = "av-1",
                callTime = "17:30",
                startTime = "18:00",
                endTime = "20:30",
                overtimeHours = 2.5f,
                notes = "Disponibilità"
            )
            val extra = DayExtraInfo(
                date = day,
                isOnCallManual = false,
                onCallCallouts = listOf(onCall),
                availabilityCallouts = listOf(availability)
            )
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
            DatabaseRestore.apply(restored)
            assertEquals(listOf(onCall), ShiftRepository.getOnCallCallouts(day))
            assertEquals(listOf(availability), ShiftRepository.getAvailabilityCallouts(day))
            assertEquals(false, ShiftRepository.getDayExtraInfo(day).isOnCallManual)

            // Backward compatibility: legacy v6 JSON missing availabilityCallouts parses as emptyList().
            val legacyObj = JSONObject(json)
            legacyObj.getJSONArray("dayExtraInfo").getJSONObject(0).remove("availabilityCallouts")
            legacyObj.getJSONObject("dayExtraInfoByProfile").getJSONArray("principale").getJSONObject(0).remove("availabilityCallouts")
            val legacyRestored = DatabaseRestore.parse(legacyObj.toString(), snapshot)
            assertEquals(emptyList<OnCallCallout>(), legacyRestored.extras[day]?.availabilityCallouts)
            assertEquals(emptyList<OnCallCallout>(), legacyRestored.extrasByProfile["principale"]?.get(day)?.availabilityCallouts)
            assertEquals(listOf(onCall), legacyRestored.extras[day]?.onCallCallouts)

            // Validation rejects invalid availabilityCallouts overtimeHours in both extras and extrasByProfile.
            val badArr = JSONArray().put(JSONObject().put("id", "bad-av").put("overtimeHours", -1.0))
            val badExtras = JSONObject(json)
            badExtras.getJSONArray("dayExtraInfo").getJSONObject(0).put("availabilityCallouts", badArr)
            try {
                DatabaseRestore.parse(badExtras.toString(), snapshot)
                fail("Expected IllegalArgumentException for invalid availabilityCallouts in dayExtraInfo")
            } catch (_: IllegalArgumentException) {
                // Expected
            }

            val badByProfile = JSONObject(json)
            badByProfile.getJSONObject("dayExtraInfoByProfile")
                .getJSONArray("principale")
                .getJSONObject(0)
                .put("availabilityCallouts", badArr)
            try {
                DatabaseRestore.parse(badByProfile.toString(), snapshot)
                fail("Expected IllegalArgumentException for invalid availabilityCallouts in dayExtraInfoByProfile")
            } catch (_: IllegalArgumentException) {
                // Expected
            }
        } finally {
            DatabaseRestore.apply(before)
        }
    }
}
