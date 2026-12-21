package com.turni.calendario

import com.turni.calendario.alarm.AlarmPermissionSnapshot
import com.turni.calendario.alarm.AlarmPermissionStep
import com.turni.calendario.alarm.allRequiredPermissionsReady
import com.turni.calendario.alarm.corePermissionsReady
import com.turni.calendario.alarm.resolveNextAlarmPermissionStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmPermissionFlowTest {

    @Test
    fun api26AllReadyReturnsNull() {
        val snapshot = AlarmPermissionSnapshot(
            sdkInt = 26,
            exactAlarmGranted = false,
            notificationsEnabled = true,
            runtimePostNotificationsGranted = false,
            notificationChannelBlocked = false,
            fullScreenIntentGranted = false,
        )
        assertTrue(corePermissionsReady(snapshot))
        assertNull(resolveNextAlarmPermissionStep(snapshot, runtimeAlreadyRequested = false))
    }

    @Test
    fun api26NotificationsDisabledGoesToSettings() {
        val snapshot = AlarmPermissionSnapshot(
            sdkInt = 26,
            exactAlarmGranted = false,
            notificationsEnabled = false,
            runtimePostNotificationsGranted = false,
            notificationChannelBlocked = false,
            fullScreenIntentGranted = false,
        )
        assertFalse(corePermissionsReady(snapshot))
        assertEquals(
            AlarmPermissionStep.NOTIFICATIONS_SETTINGS,
            resolveNextAlarmPermissionStep(snapshot, runtimeAlreadyRequested = false),
        )
    }

    @Test
    fun api31RequiresExactAlarmFirst() {
        val snapshot = AlarmPermissionSnapshot(
            sdkInt = 31,
            exactAlarmGranted = false,
            notificationsEnabled = false,
            runtimePostNotificationsGranted = false,
            notificationChannelBlocked = true,
            fullScreenIntentGranted = false,
        )
        assertFalse(corePermissionsReady(snapshot))
        assertEquals(
            AlarmPermissionStep.EXACT_ALARM,
            resolveNextAlarmPermissionStep(snapshot, runtimeAlreadyRequested = false),
        )
    }

    @Test
    fun api31ExactGrantedNotificationsBlockedGoesToSettings() {
        val snapshot = AlarmPermissionSnapshot(
            sdkInt = 31,
            exactAlarmGranted = true,
            notificationsEnabled = true,
            runtimePostNotificationsGranted = false,
            notificationChannelBlocked = true,
            fullScreenIntentGranted = false,
        )
        assertFalse(corePermissionsReady(snapshot))
        assertEquals(
            AlarmPermissionStep.NOTIFICATIONS_SETTINGS,
            resolveNextAlarmPermissionStep(snapshot, runtimeAlreadyRequested = false),
        )
    }

    @Test
    fun api33RequestsRuntimeNotificationsBeforeSettings() {
        val snapshot = AlarmPermissionSnapshot(
            sdkInt = 33,
            exactAlarmGranted = true,
            notificationsEnabled = true,
            runtimePostNotificationsGranted = false,
            notificationChannelBlocked = false,
            fullScreenIntentGranted = false,
        )
        assertFalse(corePermissionsReady(snapshot))
        assertEquals(
            AlarmPermissionStep.NOTIFICATIONS_RUNTIME,
            resolveNextAlarmPermissionStep(snapshot, runtimeAlreadyRequested = false),
        )
    }

    @Test
    fun api33PermanentDenialFallsBackToSettings() {
        val snapshot = AlarmPermissionSnapshot(
            sdkInt = 33,
            exactAlarmGranted = true,
            notificationsEnabled = true,
            runtimePostNotificationsGranted = false,
            notificationChannelBlocked = false,
            fullScreenIntentGranted = false,
        )
        assertEquals(
            AlarmPermissionStep.NOTIFICATIONS_SETTINGS,
            resolveNextAlarmPermissionStep(snapshot, runtimeAlreadyRequested = true),
        )
    }

    @Test
    fun api33DoesNotRequireFullScreenIntent() {
        val snapshot = AlarmPermissionSnapshot(
            sdkInt = 33,
            exactAlarmGranted = true,
            notificationsEnabled = true,
            runtimePostNotificationsGranted = true,
            notificationChannelBlocked = false,
            fullScreenIntentGranted = false,
        )
        assertTrue(corePermissionsReady(snapshot))
        assertNull(resolveNextAlarmPermissionStep(snapshot, runtimeAlreadyRequested = true))
    }

    @Test
    fun api34RequiresFullScreenIntentWhenIncluded() {
        val snapshot = AlarmPermissionSnapshot(
            sdkInt = 34,
            exactAlarmGranted = true,
            notificationsEnabled = true,
            runtimePostNotificationsGranted = true,
            notificationChannelBlocked = false,
            fullScreenIntentGranted = false,
        )
        assertTrue(corePermissionsReady(snapshot))
        assertEquals(
            AlarmPermissionStep.FULL_SCREEN_INTENT,
            resolveNextAlarmPermissionStep(snapshot, runtimeAlreadyRequested = true, includeFullScreen = true),
        )
        assertNull(
            resolveNextAlarmPermissionStep(snapshot, runtimeAlreadyRequested = true, includeFullScreen = false),
        )
    }

    @Test
    fun api34BlockedChannelTakesPriorityOverFullScreenIntent() {
        val snapshot = AlarmPermissionSnapshot(
            sdkInt = 34,
            exactAlarmGranted = true,
            notificationsEnabled = true,
            runtimePostNotificationsGranted = true,
            notificationChannelBlocked = true,
            fullScreenIntentGranted = false,
        )
        assertFalse(corePermissionsReady(snapshot))
        assertEquals(
            AlarmPermissionStep.NOTIFICATIONS_SETTINGS,
            resolveNextAlarmPermissionStep(snapshot, runtimeAlreadyRequested = true, includeFullScreen = true),
        )
    }

    @Test
    fun api35StepByStepResumeProgression() {
        val step1 = AlarmPermissionSnapshot(
            sdkInt = 35,
            exactAlarmGranted = false,
            notificationsEnabled = false,
            runtimePostNotificationsGranted = false,
            notificationChannelBlocked = true,
            fullScreenIntentGranted = false,
        )
        assertEquals(AlarmPermissionStep.EXACT_ALARM, resolveNextAlarmPermissionStep(step1, runtimeAlreadyRequested = false))

        val step2 = step1.copy(exactAlarmGranted = true)
        assertEquals(AlarmPermissionStep.NOTIFICATIONS_RUNTIME, resolveNextAlarmPermissionStep(step2, runtimeAlreadyRequested = false))

        val step3 = step2.copy(runtimePostNotificationsGranted = true, notificationsEnabled = false)
        assertEquals(AlarmPermissionStep.NOTIFICATIONS_SETTINGS, resolveNextAlarmPermissionStep(step3, runtimeAlreadyRequested = true))

        val step4 = step3.copy(notificationsEnabled = true, notificationChannelBlocked = false)
        assertTrue(corePermissionsReady(step4))
        assertEquals(AlarmPermissionStep.FULL_SCREEN_INTENT, resolveNextAlarmPermissionStep(step4, runtimeAlreadyRequested = true))

        val done = step4.copy(fullScreenIntentGranted = true)
        assertTrue(corePermissionsReady(done))
        assertNull(resolveNextAlarmPermissionStep(done, runtimeAlreadyRequested = true))
    }

    @Test
    fun corePermissionsReadyRequiresAllCoreFlagsForApi31AndApi33() {
        val api31MissingExact = AlarmPermissionSnapshot(
            sdkInt = 31,
            exactAlarmGranted = false,
            notificationsEnabled = true,
            runtimePostNotificationsGranted = true,
            notificationChannelBlocked = false,
            fullScreenIntentGranted = true,
        )
        assertFalse(corePermissionsReady(api31MissingExact))

        val api33MissingRuntime = api31MissingExact.copy(
            sdkInt = 33,
            exactAlarmGranted = true,
            runtimePostNotificationsGranted = false,
        )
        assertFalse(corePermissionsReady(api33MissingRuntime))

        val api33Ready = api33MissingRuntime.copy(runtimePostNotificationsGranted = true)
        assertTrue(corePermissionsReady(api33Ready))
    }

    @Test
    fun allRequiredPermissionsReadyChecksFullScreenIntentOnlyOnApi34Plus() {
        val api33WithoutFullScreen = AlarmPermissionSnapshot(
            sdkInt = 33,
            exactAlarmGranted = true,
            notificationsEnabled = true,
            runtimePostNotificationsGranted = true,
            notificationChannelBlocked = false,
            fullScreenIntentGranted = false,
        )
        assertTrue(allRequiredPermissionsReady(api33WithoutFullScreen))

        val api34WithoutFullScreen = api33WithoutFullScreen.copy(sdkInt = 34)
        assertTrue(corePermissionsReady(api34WithoutFullScreen))
        assertFalse(allRequiredPermissionsReady(api34WithoutFullScreen))

        val api34WithFullScreen = api34WithoutFullScreen.copy(fullScreenIntentGranted = true)
        assertTrue(allRequiredPermissionsReady(api34WithFullScreen))

        val api34MissingExactWithFullScreen = api34WithFullScreen.copy(exactAlarmGranted = false)
        assertFalse(allRequiredPermissionsReady(api34MissingExactWithFullScreen))
    }
}
