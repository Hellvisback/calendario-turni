package com.turni.calendario.alarm

enum class AlarmPermissionStep {
    EXACT_ALARM,
    NOTIFICATIONS_RUNTIME,
    NOTIFICATIONS_SETTINGS,
    FULL_SCREEN_INTENT,
}

data class AlarmPermissionSnapshot(
    val sdkInt: Int,
    val exactAlarmGranted: Boolean,
    val notificationsEnabled: Boolean,
    val runtimePostNotificationsGranted: Boolean,
    val notificationChannelBlocked: Boolean,
    val fullScreenIntentGranted: Boolean,
)

fun corePermissionsReady(snapshot: AlarmPermissionSnapshot): Boolean {
    val exactReady = snapshot.sdkInt < 31 || snapshot.exactAlarmGranted
    val runtimeNotificationsReady = snapshot.sdkInt < 33 || snapshot.runtimePostNotificationsGranted
    return exactReady &&
        snapshot.notificationsEnabled &&
        runtimeNotificationsReady &&
        !snapshot.notificationChannelBlocked
}

fun allRequiredPermissionsReady(snapshot: AlarmPermissionSnapshot): Boolean =
    corePermissionsReady(snapshot) && (snapshot.sdkInt < 34 || snapshot.fullScreenIntentGranted)

fun resolveNextAlarmPermissionStep(
    snapshot: AlarmPermissionSnapshot,
    runtimeAlreadyRequested: Boolean,
    includeFullScreen: Boolean = true,
): AlarmPermissionStep? {
    if (snapshot.sdkInt >= 31 && !snapshot.exactAlarmGranted) {
        return AlarmPermissionStep.EXACT_ALARM
    }
    if (snapshot.sdkInt >= 33 && !snapshot.runtimePostNotificationsGranted && !runtimeAlreadyRequested) {
        return AlarmPermissionStep.NOTIFICATIONS_RUNTIME
    }
    if (
        !snapshot.notificationsEnabled ||
        snapshot.notificationChannelBlocked ||
        (snapshot.sdkInt >= 33 && !snapshot.runtimePostNotificationsGranted)
    ) {
        return AlarmPermissionStep.NOTIFICATIONS_SETTINGS
    }
    if (includeFullScreen && snapshot.sdkInt >= 34 && !snapshot.fullScreenIntentGranted) {
        return AlarmPermissionStep.FULL_SCREEN_INTENT
    }
    return null
}
