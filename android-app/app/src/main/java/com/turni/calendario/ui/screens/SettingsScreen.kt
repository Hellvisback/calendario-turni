package com.turni.calendario.ui.screens

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.turni.calendario.BuildConfig
import com.turni.calendario.alarm.AlarmPermissionSnapshot
import com.turni.calendario.alarm.ShiftAlarmReceiver
import com.turni.calendario.alarm.ShiftAlarmScheduler
import com.turni.calendario.alarm.allRequiredPermissionsReady
import com.turni.calendario.model.ReperibilitaMode
import com.turni.calendario.model.ShiftRotation
import com.turni.calendario.repository.FirstRunStore
import com.turni.calendario.repository.ShiftRepository
import com.turni.calendario.sync.GoogleDriveRemote
import com.turni.calendario.ui.components.AnimatedStatusPopup
import com.turni.calendario.ui.components.PopupType
import com.turni.calendario.ui.components.SiteIcon
import com.turni.calendario.ui.components.SiteIconMotion
import com.turni.calendario.ui.components.bouncyClickable
import com.turni.calendario.ui.theme.BrandInk
import com.turni.calendario.ui.theme.CalendarSurface
import com.turni.calendario.ui.theme.CalendarToday
import com.turni.calendario.ui.theme.CalendarWeekend
import com.turni.calendario.ui.theme.ColorMattina
import com.turni.calendario.ui.theme.ColorNegative
import com.turni.calendario.ui.theme.ColorNotte
import com.turni.calendario.ui.theme.ColorPomeriggio
import com.turni.calendario.ui.theme.ColorRiposo
import com.turni.calendario.ui.theme.ObsidianBackground
import com.turni.calendario.ui.theme.ObsidianBorderSubtle
import com.turni.calendario.ui.theme.ObsidianPrimary
import com.turni.calendario.ui.theme.ObsidianSurface
import com.turni.calendario.ui.theme.ObsidianSurfaceContainer
import com.turni.calendario.ui.theme.ObsidianSurfaceHigh
import com.turni.calendario.ui.theme.OnBrand
import com.turni.calendario.ui.theme.TextMuted
import com.turni.calendario.ui.theme.TextPrimary
import com.turni.calendario.ui.theme.TextSecondary
import com.turni.calendario.ui.theme.ThemeMode
import com.turni.calendario.ui.theme.TurniThemeState
import com.turni.calendario.ui.theme.currentTurniPalette
import com.turni.calendario.ui.theme.readableInk
import com.turni.calendario.ui.theme.rememberTurniLayoutMetrics
import com.turni.calendario.ui.theme.shiftColorStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.sin

private enum class SettingsSubScreen {
    NONE,
    APPEARANCE,
    CLOUD_BACKUP,
    GOOGLE_CALENDAR_SYNC,
    IMPORT_SHIFTS,
    PDF_EXPORT,
    REPERIBILITA,
    SMART_ALARMS,
    HOLIDAYS,
    STATISTICS_RULES,
}

@Composable
fun SettingsScreen(
    onSubScreenActiveChanged: (Boolean) -> Unit = {},
    onNavigateToTurni: (ShiftRotation?) -> Unit = {},
    onDismiss: () -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val bellMotion = remember { Animatable(0f) }
    var bellJob by remember { mutableStateOf<Job?>(null) }
    val settingsScroll = rememberScrollState()
    var screen by remember { mutableStateOf(SettingsSubScreen.NONE) }
    var deleteStep by remember { mutableIntStateOf(0) }
    var isDeletingData by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var messageType by remember { mutableStateOf(PopupType.SUCCESS) }
    val googleAccess = rememberGoogleAccess { error ->
        isDeletingData = false
        deleteStep = 0
        messageType = PopupType.ERROR
        message = "Impossibile eliminare i backup su Drive: $error"
    }
    var permissionRefreshTick by remember { mutableIntStateOf(0) }
    var autoStartAlarmPermissions by remember { mutableStateOf(false) }

    fun readAlarmPermissionSnapshot(): AlarmPermissionSnapshot {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        val runtimePostNotificationsGranted = if (Build.VERSION.SDK_INT >= 33) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val channelBlocked = manager
            ?.getNotificationChannel(ShiftAlarmReceiver.CHANNEL_ID)
            ?.importance == NotificationManager.IMPORTANCE_NONE
        return AlarmPermissionSnapshot(
            sdkInt = Build.VERSION.SDK_INT,
            exactAlarmGranted = ShiftAlarmScheduler.canScheduleExactAlarms(context),
            notificationsEnabled = notificationsEnabled,
            runtimePostNotificationsGranted = runtimePostNotificationsGranted,
            notificationChannelBlocked = channelBlocked,
            fullScreenIntentGranted = ShiftAlarmScheduler.canShowFullScreenAlarms(context),
        )
    }

    fun disableAlarmsIfPermissionsMissing() {
        val targetProfileId = ShiftRepository.activeWorkProfileId
        val latest = ShiftRepository.smartAlarmsConfigFor(targetProfileId)
        val allReady = runCatching {
            allRequiredPermissionsReady(readAlarmPermissionSnapshot())
        }.getOrDefault(false)
        if (latest.isGlobalEnabled && !allReady) {
            ShiftRepository.setSmartAlarmsConfigFor(
                targetProfileId,
                latest.copy(isGlobalEnabled = false),
            )
            runCatching { ShiftAlarmScheduler.cancelScheduledAlarm(context) }
            ShiftRepository.notifyDataChanged()
        }
    }

    LaunchedEffect(permissionRefreshTick) {
        if (screen != SettingsSubScreen.SMART_ALARMS) {
            disableAlarmsIfPermissionsMissing()
        }
    }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (screen != SettingsSubScreen.SMART_ALARMS) {
                    disableAlarmsIfPermissionsMissing()
                }
                permissionRefreshTick++
            }
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(screen) {
        onSubScreenActiveChanged(screen != SettingsSubScreen.NONE)
    }
    DisposableEffect(Unit) { onDispose { onSubScreenActiveChanged(false) } }
    BackHandler { if (screen != SettingsSubScreen.NONE) screen = SettingsSubScreen.NONE else onDismiss() }

    val close: () -> Unit = { screen = SettingsSubScreen.NONE }

    Box(Modifier.fillMaxSize().background(ObsidianBackground)) {
        AnimatedContent(
            targetState = screen,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                val openingSub = initialState == SettingsSubScreen.NONE && targetState != SettingsSubScreen.NONE
                val closingSub = initialState != SettingsSubScreen.NONE && targetState == SettingsSubScreen.NONE
                when {
                    openingSub -> (
                        slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 4 } +
                            fadeIn(tween(240, easing = FastOutSlowInEasing))
                        ) togetherWith (
                        slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { -it / 6 } +
                            fadeOut(tween(180))
                        )
                    closingSub -> (
                        slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { -it / 6 } +
                            fadeIn(tween(220, easing = FastOutSlowInEasing))
                        ) togetherWith (
                        slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 4 } +
                            fadeOut(tween(180))
                        )
                    else -> fadeIn(tween(200)) togetherWith fadeOut(tween(160))
                }
            },
            label = "settingsSubScreen",
        ) { destination ->
            Box(Modifier.fillMaxSize().background(ObsidianBackground)) {
                when (destination) {
                    SettingsSubScreen.CLOUD_BACKUP -> CloudBackupScreen(onDismiss = close)
                    SettingsSubScreen.STATISTICS_RULES -> StatisticsRulesScreen(
                        onDismiss = close,
                        onNavigateToTurni = {
                            close()
                            onNavigateToTurni(null)
                        },
                    )
                    SettingsSubScreen.GOOGLE_CALENDAR_SYNC -> GoogleCalendarSyncScreen(onDismiss = close)
                    SettingsSubScreen.IMPORT_SHIFTS -> GeminiShiftImportScreen(
                        onDismiss = close,
                        onNavigateToTurni = { rotation ->
                            close()
                            onNavigateToTurni(rotation)
                        },
                    )
                    SettingsSubScreen.PDF_EXPORT -> PdfExportScreen(onDismiss = close)
                    SettingsSubScreen.REPERIBILITA -> ReperibilitaSettingsScreen(
                        onDismiss = close,
                        onNavigateToTurni = {
                            close()
                            onNavigateToTurni(null)
                        },
                    )
                    SettingsSubScreen.SMART_ALARMS -> SmartAlarmsSettingsScreen(
                        onDismiss = close,
                        onNavigateToTurni = {
                            close()
                            onNavigateToTurni(null)
                        },
                        autoStartPermissions = autoStartAlarmPermissions,
                        onAutoStartConsumed = { autoStartAlarmPermissions = false },
                    )
                    SettingsSubScreen.HOLIDAYS -> HolidaysSettingsScreen(onDismiss = close)
                    SettingsSubScreen.APPEARANCE -> CloudFeatureScaffold(
                        title = "Aspetto e calendario",
                        onDismiss = close,
                    ) {
                        AppearanceSettingsContent()
                    }
                    SettingsSubScreen.NONE -> {
                        val layout = rememberTurniLayoutMetrics()
                        val calendarAndStatsSection: @Composable () -> Unit = {
                            SectionLabel(
                                text = "Calendario e statistiche",
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                            PreferenceGroup {
                                val themeBadge = when (TurniThemeState.mode) {
                                    ThemeMode.AUTOMATIC -> "Sistema"
                                    ThemeMode.LIGHT -> "Chiaro"
                                    ThemeMode.DARK -> "Scuro"
                                }
                                val holidayCount = ShiftRepository.enabledHolidayIds.size
                                PreferenceRow(
                                    pastel = null,
                                    icon = "palette",
                                    title = "Aspetto e calendario",
                                    trailingText = themeBadge,
                                ) {
                                    screen = SettingsSubScreen.APPEARANCE
                                }
                                SettingsDivider(Modifier.padding(horizontal = 4.dp))
                                PreferenceRow(
                                    pastel = ExpressivePastel.CORAL,
                                    icon = "calendar-heart",
                                    title = "Festività",
                                    trailingText = if (holidayCount == 1) "1 attiva" else "$holidayCount attive",
                                ) {
                                    screen = SettingsSubScreen.HOLIDAYS
                                }
                                SettingsDivider(Modifier.padding(horizontal = 4.dp))
                                PreferenceRow(
                                    pastel = null,
                                    icon = "report",
                                    title = "Conteggio statistiche",
                                ) {
                                    screen = SettingsSubScreen.STATISTICS_RULES
                                }
                            }
                        }
                        val onCallAndAlarmsSection: @Composable () -> Unit = {
                            SectionLabel(
                                text = "Reperibilità e sveglie",
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                            PreferenceGroup {
                                val activeProfileId = ShiftRepository.activeWorkProfileId
                                val onCallMode = ShiftRepository.reperibilitaConfigFor(activeProfileId).mode
                                val onCallEnabled = onCallMode != ReperibilitaMode.MANUALE
                                var lastOnCallAutoModeName by rememberSaveable(activeProfileId) {
                                    mutableStateOf(
                                        if (onCallEnabled) onCallMode.name
                                        else ReperibilitaMode.TURNO_SPECIFICO.name
                                    )
                                }
                                LaunchedEffect(activeProfileId, onCallMode) {
                                    if (onCallMode != ReperibilitaMode.MANUALE) {
                                        lastOnCallAutoModeName = onCallMode.name
                                    }
                                }
                                val targetAutoMode = remember(lastOnCallAutoModeName) {
                                    runCatching { ReperibilitaMode.valueOf(lastOnCallAutoModeName) }
                                        .getOrDefault(ReperibilitaMode.TURNO_SPECIFICO)
                                        .takeIf { it != ReperibilitaMode.MANUALE }
                                        ?: ReperibilitaMode.TURNO_SPECIFICO
                                }
                                val onCallStatus = when (onCallMode) {
                                    ReperibilitaMode.TURNO_SPECIFICO -> "Per turno"
                                    ReperibilitaMode.ALTERNATA_STAGIONALE -> "Stagionale"
                                    ReperibilitaMode.MANUALE -> "Disattiva"
                                }
                                val onCallBellMotion = remember { Animatable(0f) }
                                var onCallBellJob by remember { mutableStateOf<Job?>(null) }
                                TogglePreferenceRow(
                                    pastel = ExpressivePastel.AMBER,
                                    icon = "bell",
                                    title = "Reperibilità",
                                    checked = onCallEnabled,
                                    statusText = onCallStatus,
                                    statusActive = onCallEnabled,
                                    switchContentDescription = "Reperibilità automatica",
                                    openContentDescription = "Apri reperibilità",
                                    externalProgress = { onCallBellMotion.value },
                                    onToggle = { enabled ->
                                        val targetProfileId = ShiftRepository.activeWorkProfileId
                                        onCallBellJob?.cancel()
                                        onCallBellJob = scope.launch {
                                            onCallBellMotion.snapTo(0f)
                                            onCallBellMotion.animateTo(1f, tween(580, easing = FastOutSlowInEasing))
                                            onCallBellMotion.snapTo(0f)
                                        }
                                        ShiftRepository.updateReperibilitaConfig(targetProfileId) { current ->
                                            current.copy(
                                                mode = if (enabled) targetAutoMode else ReperibilitaMode.MANUALE,
                                            )
                                        }
                                        messageType = if (enabled) PopupType.SUCCESS else PopupType.INFO
                                        message = if (enabled) "Reperibilità automatica attivata" else "Reperibilità automatica disattivata"
                                    },
                                    onOpen = {
                                        screen = SettingsSubScreen.REPERIBILITA
                                    },
                                )
                                SettingsDivider(Modifier.padding(horizontal = 4.dp))
                                val alarms = ShiftRepository.smartAlarmsConfigFor(activeProfileId)
                                val activeAlarmRules = alarms.rules.count { it.isEnabled }
                                val alarmPermissionsReady = remember(permissionRefreshTick) {
                                    runCatching {
                                        allRequiredPermissionsReady(readAlarmPermissionSnapshot())
                                    }.getOrDefault(false)
                                }
                                val alarmsStatus = when {
                                    !alarms.isGlobalEnabled -> "Disattive"
                                    !alarmPermissionsReady -> "Permessi richiesti"
                                    activeAlarmRules == 1 -> "1 regola attiva"
                                    else -> "$activeAlarmRules regole attive"
                                }
                                TogglePreferenceRow(
                                    pastel = ExpressivePastel.AMBER,
                                    icon = "alarm-clock",
                                    title = "Sveglie",
                                    checked = alarms.isGlobalEnabled,
                                    statusText = alarmsStatus,
                                    statusActive = alarms.isGlobalEnabled,
                                    switchContentDescription = "Sveglie automatiche",
                                    openContentDescription = "Apri sveglie",
                                    externalProgress = { bellMotion.value },
                                    onToggle = { enabled ->
                                        val targetProfileId = ShiftRepository.activeWorkProfileId
                                        val latest = ShiftRepository.smartAlarmsConfigFor(targetProfileId)
                                        bellJob?.cancel()
                                        bellJob = scope.launch {
                                            bellMotion.snapTo(0f)
                                            bellMotion.animateTo(1f, tween(580, easing = FastOutSlowInEasing))
                                            bellMotion.snapTo(0f)
                                        }
                                        if (enabled) {
                                            val allReady = runCatching {
                                                allRequiredPermissionsReady(readAlarmPermissionSnapshot())
                                            }.getOrDefault(false)
                                            if (allReady) {
                                                ShiftRepository.setSmartAlarmsConfigFor(
                                                    targetProfileId,
                                                    latest.copy(isGlobalEnabled = true),
                                                )
                                                ShiftRepository.notifyDataChanged()
                                                runCatching { ShiftAlarmScheduler.scheduleNextAlarm(context) }
                                                messageType = PopupType.SUCCESS
                                                message = "Sveglie automatiche attive"
                                            } else {
                                                autoStartAlarmPermissions = true
                                                screen = SettingsSubScreen.SMART_ALARMS
                                            }
                                        } else {
                                            ShiftRepository.setSmartAlarmsConfigFor(
                                                targetProfileId,
                                                latest.copy(isGlobalEnabled = false),
                                            )
                                            ShiftRepository.notifyDataChanged()
                                            runCatching { ShiftAlarmScheduler.cancelScheduledAlarm(context) }
                                            messageType = PopupType.INFO
                                            message = "Sveglie automatiche disattivate"
                                        }
                                    },
                                    onOpen = {
                                        screen = SettingsSubScreen.SMART_ALARMS
                                    },
                                )
                            }
                        }
                        val importAndShareSection: @Composable () -> Unit = {
                            SectionLabel(
                                text = "Importazione e condivisione",
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                            PreferenceGroup {
                                PreferenceRow(
                                    pastel = null,
                                    icon = "scan-text",
                                    title = "Importa turni con AI",
                                ) {
                                    screen = SettingsSubScreen.IMPORT_SHIFTS
                                }
                                SettingsDivider(Modifier.padding(horizontal = 4.dp))
                                PreferenceRow(
                                    pastel = null,
                                    icon = "file-text",
                                    title = "Esporta e stampa PDF",
                                ) {
                                    screen = SettingsSubScreen.PDF_EXPORT
                                }
                                SettingsDivider(Modifier.padding(horizontal = 4.dp))
                                PreferenceRow(
                                    pastel = null,
                                    icon = "calendar-sync",
                                    title = "Google Calendar",
                                ) {
                                    screen = SettingsSubScreen.GOOGLE_CALENDAR_SYNC
                                }
                            }
                        }
                        val appDataSection: @Composable () -> Unit = {
                            SectionLabel(
                                text = "Dati dell’app",
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                            PreferenceGroup {
                                PreferenceRow(
                                    pastel = null,
                                    icon = "database-backup",
                                    title = "Backup e ripristino",
                                ) {
                                    screen = SettingsSubScreen.CLOUD_BACKUP
                                }
                                SettingsDivider(Modifier.padding(horizontal = 4.dp))
                                PreferenceRow(
                                    pastel = null,
                                    icon = "trash-2",
                                    title = "Elimina dati",
                                    subtitle = "Gestisci dati locali e backup sul cloud",
                                    danger = true,
                                ) {
                                    deleteStep = 1
                                }
                            }
                        }
                        val versionLabel: @Composable () -> Unit = {
                            Text(
                                text = "TurniSync · ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 12.dp),
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                color = TextSecondary,
                            )
                        }

                        if (layout.isTabletLandscape) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .statusBarsPadding()
                                    .verticalScroll(settingsScroll)
                                    .padding(start = 4.dp, end = 24.dp, top = 4.dp, bottom = 24.dp),
                            ) {
                                PreferenceHeading(title = "Impostazioni", onBack = onDismiss)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        calendarAndStatsSection()
                                        onCallAndAlarmsSection()
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        importAndShareSection()
                                        appDataSection()
                                        versionLabel()
                                    }
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .statusBarsPadding(),
                                contentAlignment = Alignment.TopCenter,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .widthIn(max = 680.dp)
                                        .fillMaxWidth()
                                        .verticalScroll(settingsScroll)
                                        .padding(horizontal = 16.dp),
                                ) {
                                    PreferenceHeading(title = "Impostazioni", onBack = onDismiss)
                                    calendarAndStatsSection()
                                    onCallAndAlarmsSection()
                                    importAndShareSection()
                                    appDataSection()
                                    versionLabel()
                                    Spacer(Modifier.height(116.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        if (deleteStep > 0) {
            val deleteBusy = isDeletingData || googleAccess.busy
            PreferenceDeleteDialog(
                step = deleteStep,
                busy = deleteBusy,
                onClose = { if (!deleteBusy) deleteStep = 0 },
                onContinue = { deleteStep = 2 },
                onDelete = { deleteAllAppData, deleteLocalBackups, deleteCloudBackups ->
                    if (!deleteAllAppData) {
                        ShiftRepository.clearAllShifts()
                        deleteStep = 0
                        messageType = PopupType.SUCCESS
                        message = "Turni e dati del calendario eliminati"
                    } else if (deleteCloudBackups) {
                        googleAccess.authorize(GoogleFeature.DRIVE) { token ->
                            isDeletingData = true
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) {
                                        GoogleDriveRemote.deleteAll(token)
                                    }
                                    FirstRunStore.wipeAllLocalData(
                                        context,
                                        deleteLocalBackups = deleteLocalBackups,
                                    )
                                    deleteStep = 0
                                    messageType = PopupType.SUCCESS
                                    message = if (deleteLocalBackups) {
                                        "Dati locali e cloud eliminati"
                                    } else {
                                        "Backup su Drive eliminati · copia locale conservata"
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    deleteStep = 0
                                    messageType = PopupType.ERROR
                                    val reason = e.message?.takeIf { it.isNotBlank() } ?: "errore sconosciuto"
                                    message = "Impossibile eliminare i backup su Drive: $reason"
                                } finally {
                                    isDeletingData = false
                                }
                            }
                        }
                    } else {
                        FirstRunStore.wipeAllLocalData(
                            context,
                            deleteLocalBackups = deleteLocalBackups,
                        )
                        deleteStep = 0
                        messageType = PopupType.SUCCESS
                        message = if (deleteLocalBackups) {
                            "Dati eliminati"
                        } else {
                            "App resettata · backup locale conservato"
                        }
                    }
                },
            )
        }
        AnimatedStatusPopup(
            message = message,
            type = messageType,
            onDismiss = { message = null },
        )
    }
}

@Composable
private fun PreferenceHeading(title: String, onBack: () -> Unit) {
    val activeWork = ShiftRepository.activeWorkProfile
    val hasMultipleProfiles = ShiftRepository.workProfiles.size > 1
    var workMenuOpen by remember { mutableStateOf(false) }
    var lastWorkMenuDismissMs by remember { mutableLongStateOf(0L) }
    val scope = rememberCoroutineScope()
    val workBadgeMotion = remember { Animatable(0f) }
    var workBadgeJob by remember { mutableStateOf<Job?>(null) }
    var lastWorkId by remember { mutableStateOf(activeWork.id) }
    fun pulseWorkBadge() {
        workBadgeJob?.cancel()
        workBadgeJob = scope.launch {
            workBadgeMotion.snapTo(0f)
            workBadgeMotion.animateTo(1f, tween(540, easing = FastOutSlowInEasing))
            workBadgeMotion.snapTo(0f)
        }
    }
    LaunchedEffect(activeWork.id) {
        if (activeWork.id != lastWorkId) {
            lastWorkId = activeWork.id
            pulseWorkBadge()
        }
    }
    val chevronAngle by animateFloatAsState(
        targetValue = if (workMenuOpen) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f),
        label = "workMenuChevron",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 18.dp)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TonalIconButton(
            icon = "arrow-left",
            contentDescription = "Indietro",
            onClick = onBack,
            size = 40.dp,
            cornerRadius = 14.dp,
            fill = ObsidianSurface,
            tint = TextPrimary,
            iconSize = 20.dp,
        )
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            fontSize = 24.sp,
            lineHeight = 28.sp,
            letterSpacing = (-0.6).sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Box(modifier = Modifier.widthIn(max = 142.dp)) {
            val pillShape = RoundedCornerShape(14.dp)
            val workIcon = activeWork.iconKey.takeIf { it.isNotBlank() } ?: "briefcase"
            val pillModifier = if (hasMultipleProfiles) {
                Modifier
                    .clip(pillShape)
                    .bouncyClickable {
                        val now = SystemClock.uptimeMillis()
                        if (!workMenuOpen && now - lastWorkMenuDismissMs > 260L) {
                            pulseWorkBadge()
                            workMenuOpen = true
                        }
                    }
            } else {
                Modifier
            }
            Surface(
                shape = pillShape,
                color = ObsidianSurface,
                modifier = pillModifier,
            ) {
                Row(
                    modifier = Modifier.padding(start = 5.dp, end = if (hasMultipleProfiles) 8.dp else 10.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    NeutralIconBadge(
                        icon = workIcon,
                        size = 24.dp,
                        cornerRadius = 8.dp,
                        iconSize = 13.dp,
                        fill = ObsidianSurfaceContainer,
                        tint = BrandInk,
                        progress = workBadgeMotion.value,
                    )
                    Text(
                        text = activeWork.name,
                        color = TextPrimary,
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (hasMultipleProfiles) {
                        SiteIcon(
                            name = "chevron-down",
                            contentDescription = "Cambia calendario di lavoro",
                            modifier = Modifier
                                .size(12.dp)
                                .rotate(chevronAngle),
                            tint = TextSecondary,
                        )
                    }
                }
            }
            if (hasMultipleProfiles) {
                SiteWorkMenu(
                    open = workMenuOpen,
                    onDismiss = {
                        workMenuOpen = false
                        lastWorkMenuDismissMs = SystemClock.uptimeMillis()
                    },
                    onChoose = { id ->
                        ShiftRepository.setActiveWorkProfile(id)
                        workMenuOpen = false
                        lastWorkMenuDismissMs = SystemClock.uptimeMillis()
                    },
                )
            }
        }
    }
}

@Composable
private fun PreferenceGroup(
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp)
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ),
        shape = RoundedCornerShape(23.dp),
        color = ObsidianSurface,
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
            content()
        }
    }
}

@Composable
private fun SettingsRowIconBadge(
    icon: String,
    pastel: ExpressivePastel?,
    danger: Boolean,
    progress: () -> Float,
) {
    val palette = currentTurniPalette
    val badgeModifier = Modifier.graphicsLayer {
        val pop = sin(progress().coerceIn(0f, 1f) * PI).toFloat()
        val scale = 1f + 0.09f * pop
        scaleX = scale
        scaleY = scale
    }
    when {
        danger -> {
            val tileFill = Color(palette.danger.fill)
            val tint = Color(palette.danger.ink)
            Box(
                modifier = badgeModifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(tileFill),
                contentAlignment = Alignment.Center,
            ) {
                SiteIconMotion(icon, null, Modifier.size(19.dp), tint = tint, progress = progress)
            }
        }
        pastel != null -> {
            PastelBadge(
                color = pastel.sourceColor,
                modifier = badgeModifier,
                size = 38.dp,
                cornerRadius = (38f * 0.31f).dp,
            ) { ink ->
                SiteIconMotion(icon, null, Modifier.size(19.dp), tint = ink, progress = progress)
            }
        }
        else -> {
            Box(
                modifier = badgeModifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianSurfaceContainer),
                contentAlignment = Alignment.Center,
            ) {
                SiteIconMotion(icon, null, Modifier.size(19.dp), tint = BrandInk, progress = progress)
            }
        }
    }
}

@Composable
private fun PreferenceRow(
    pastel: ExpressivePastel?,
    icon: String,
    title: String,
    subtitle: String? = null,
    danger: Boolean = false,
    trailingText: String? = null,
    trailingPill: Boolean = false,
    externalProgress: () -> Float = { 0f },
    showChevron: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = currentTurniPalette
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressAlpha by animateFloatAsState(
        targetValue = if (isPressed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 500f),
        label = "preferenceRowPress",
    )
    val tapHighlight = remember { Animatable(0f) }
    val motion = remember { Animatable(0f) }
    var motionJob by remember { mutableStateOf<Job?>(null) }
    var highlightJob by remember { mutableStateOf<Job?>(null) }
    val iconPhase: () -> Float = { maxOf(motion.value, externalProgress()) }
    val chevronPhase: () -> Float = { maxOf(motion.value, externalProgress()) }
    val highlightBase = if (danger) Color(palette.danger.fill) else ObsidianSurfaceContainer
    val highlightAlpha = (if (danger) 0.42f else 0.72f) * maxOf(pressAlpha, tapHighlight.value)
    val rowShape = RoundedCornerShape(14.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(rowShape)
            .background(highlightBase.copy(alpha = highlightAlpha))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
            ) {
                runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                motionJob?.cancel()
                motionJob = scope.launch {
                    val anim = launch {
                        motion.snapTo(0f)
                        motion.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
                        motion.snapTo(0f)
                    }
                    delay(115L)
                    onClick()
                    anim.join()
                }
                highlightJob?.cancel()
                highlightJob = scope.launch {
                    tapHighlight.snapTo(0.9f)
                    tapHighlight.animateTo(0f, tween(340, easing = FastOutSlowInEasing))
                }
            }
            .padding(horizontal = 4.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsRowIconBadge(
            icon = icon,
            pastel = pastel,
            danger = danger,
            progress = iconPhase,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (danger) Color(palette.danger.ink) else TextPrimary,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    modifier = Modifier.padding(top = 2.dp),
                    color = TextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!trailingText.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            if (trailingPill) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(ObsidianSurfaceContainer)
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = trailingText,
                        color = BrandInk,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Text(
                    text = trailingText,
                    color = TextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (showChevron) {
            Spacer(Modifier.width(6.dp))
            SiteIconMotion(
                name = "chevron-right",
                description = null,
                modifier = Modifier.size(16.dp),
                tint = if (danger) Color(palette.danger.ink).copy(alpha = 0.72f) else TextSecondary,
                progress = chevronPhase,
            )
        }
    }
}

@Composable
private fun TogglePreferenceRow(
    pastel: ExpressivePastel?,
    icon: String,
    title: String,
    checked: Boolean,
    statusText: String? = null,
    statusActive: Boolean = checked,
    subtitle: String? = null,
    switchContentDescription: String = title,
    openContentDescription: String = "Apri $title",
    externalProgress: () -> Float = { 0f },
    onToggle: (Boolean) -> Unit,
    onOpen: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val rowInteraction = remember { MutableInteractionSource() }
    val rowPressed by rowInteraction.collectIsPressedAsState()
    val rowPressAlpha by animateFloatAsState(
        targetValue = if (rowPressed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 500f),
        label = "toggleRowPress",
    )
    val tapHighlight = remember { Animatable(0f) }
    val motion = remember { Animatable(0f) }
    var motionJob by remember { mutableStateOf<Job?>(null) }
    var highlightJob by remember { mutableStateOf<Job?>(null) }

    fun openWithMotion() {
        runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
        motionJob?.cancel()
        motionJob = scope.launch {
            val anim = launch {
                motion.snapTo(0f)
                motion.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
                motion.snapTo(0f)
            }
            delay(115L)
            onOpen()
            anim.join()
        }
        highlightJob?.cancel()
        highlightJob = scope.launch {
            tapHighlight.snapTo(0.9f)
            tapHighlight.animateTo(0f, tween(340, easing = FastOutSlowInEasing))
        }
    }

    val leftIconPhase: () -> Float = { maxOf(motion.value, externalProgress()) }
    val chevronPhase: () -> Float = { maxOf(motion.value, externalProgress()) }
    val rowShape = RoundedCornerShape(14.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(rowShape)
            .background(ObsidianSurfaceContainer.copy(alpha = 0.72f * maxOf(rowPressAlpha, tapHighlight.value)))
            .clickable(
                interactionSource = rowInteraction,
                indication = null,
                role = Role.Button,
                onClickLabel = openContentDescription,
            ) { openWithMotion() }
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SettingsRowIconBadge(
                icon = icon,
                pastel = pastel,
                danger = false,
                progress = leftIconPhase,
            )
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    color = TextPrimary,
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!statusText.isNullOrBlank()) {
                    if (statusActive) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(ObsidianSurfaceContainer)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = statusText,
                                color = BrandInk,
                                fontSize = 10.5.sp,
                                lineHeight = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    } else {
                        Text(
                            text = statusText,
                            color = TextSecondary,
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = TextSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.width(4.dp))
        TurniSwitch(
            checked = checked,
            onCheckedChange = onToggle,
            modifier = Modifier.semantics {
                contentDescription = switchContentDescription
            },
        )
        Spacer(Modifier.width(8.dp))
        SiteIconMotion(
            name = "chevron-right",
            description = null,
            modifier = Modifier.size(16.dp),
            tint = TextSecondary,
            progress = chevronPhase,
        )
        Spacer(Modifier.width(6.dp))
    }
}

@Composable
private fun PreferenceToggle(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.5.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    modifier = Modifier.padding(top = 3.dp),
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = TextSecondary,
                )
            }
        }
        TurniSwitch(
            checked = checked,
            onCheckedChange = onChange,
            modifier = Modifier.semantics { contentDescription = title },
        )
    }
}

@Composable
private fun DeleteOptionRadioRow(
    selected: Boolean,
    title: String,
    subtitle: String,
    onSelect: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val palette = currentTurniPalette
    val targetFill = if (selected) Color(palette.danger.fill) else ObsidianSurfaceContainer
    val tileFill by animateColorAsState(targetFill, tween(180), label = "deleteOptionTileFill")
    val ringColor by animateColorAsState(
        targetValue = if (selected) Color(palette.destructive) else ObsidianBorderSubtle,
        animationSpec = tween(180),
        label = "deleteOptionRing",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) Color(palette.destructive).copy(alpha = 0.45f) else ObsidianBorderSubtle.copy(alpha = 0.55f),
        animationSpec = tween(180),
        label = "deleteOptionBorder",
    )
    val dotScale by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 500f),
        label = "deleteOptionDotScale",
    )
    val inkColor = if (selected) {
        readableInk(targetFill, Color(palette.danger.ink))
    } else {
        TextPrimary
    }
    val subtitleColor = if (selected) {
        inkColor.copy(alpha = 0.85f)
    } else {
        TextSecondary
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(tileFill)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(14.dp),
            )
            .selectable(
                selected = selected,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.RadioButton,
                onClick = {
                    runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                    onSelect()
                },
            )
            .padding(horizontal = 11.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .border(2.dp, ringColor, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (dotScale > 0.01f) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .graphicsLayer {
                            scaleX = dotScale
                            scaleY = dotScale
                        }
                        .clip(CircleShape)
                        .background(Color(palette.destructive)),
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                fontSize = 12.5.sp,
                lineHeight = 16.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = inkColor,
            )
            Text(
                text = subtitle,
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                color = subtitleColor,
            )
        }
    }
}

@Composable
private fun DeleteOptionCheckboxRow(
    checked: Boolean,
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onCheckedChange: (Boolean) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val palette = currentTurniPalette
    val boxFill by animateColorAsState(
        targetValue = if (checked) Color(palette.destructive) else Color.Transparent,
        animationSpec = tween(180),
        label = "deleteCheckboxFill",
    )
    val boxBorder by animateColorAsState(
        targetValue = if (checked) Color(palette.destructive) else ObsidianBorderSubtle,
        animationSpec = tween(180),
        label = "deleteCheckboxBorder",
    )
    val checkScale by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 500f),
        label = "deleteCheckboxScale",
    )
    val tileFill by animateColorAsState(
        targetValue = if (checked) Color(palette.danger.fill).copy(alpha = 0.65f) else ObsidianSurfaceContainer,
        animationSpec = tween(180),
        label = "deleteCheckboxTileFill",
    )
    val tileBorder by animateColorAsState(
        targetValue = if (checked) Color(palette.destructive).copy(alpha = 0.35f) else ObsidianBorderSubtle.copy(alpha = 0.45f),
        animationSpec = tween(180),
        label = "deleteCheckboxTileBorder",
    )
    val titleColor = if (checked) readableInk(tileFill, Color(palette.danger.ink)) else TextPrimary
    val subtitleColor = if (checked) titleColor.copy(alpha = 0.82f) else TextSecondary

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(13.dp))
            .background(tileFill)
            .border(
                width = 1.dp,
                color = tileBorder,
                shape = RoundedCornerShape(13.dp),
            )
            .toggleable(
                value = checked,
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Checkbox,
                onValueChange = { next ->
                    runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                    onCheckedChange(next)
                },
            )
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(boxFill)
                .border(1.8.dp, boxBorder, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (checkScale > 0.01f) {
                SiteIcon(
                    name = "check",
                    contentDescription = null,
                    modifier = Modifier
                        .size(13.dp)
                        .graphicsLayer {
                            scaleX = checkScale
                            scaleY = checkScale
                        },
                    tint = Color(palette.onDestructive),
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = title,
                fontSize = 12.sp,
                lineHeight = 15.5.sp,
                fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Medium,
                color = titleColor,
            )
            Text(
                text = subtitle,
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                color = subtitleColor,
            )
        }
    }
}

@Composable
private fun PreferenceDeleteDialog(
    step: Int,
    busy: Boolean = false,
    onClose: () -> Unit,
    onContinue: () -> Unit,
    onDelete: (deleteAllAppData: Boolean, deleteLocalBackups: Boolean, deleteCloudBackups: Boolean) -> Unit,
) {
    val config = LocalConfiguration.current
    val isLandscapeCompact = config.screenHeightDp < 500
    val isCompact = config.screenWidthDp <= 380 || isLandscapeCompact
    val primaryButtonHeight = if (isCompact) 44.dp else 48.dp
    val secondaryButtonHeight = if (isCompact) 44.dp else 46.dp
    var deleteAllAppData by remember { mutableStateOf(false) }
    var deleteLocalBackups by remember { mutableStateOf(true) }
    var deleteCloudBackups by remember { mutableStateOf(false) }
    var secondsLeft by remember(step) { mutableIntStateOf(if (step == 2) 3 else 0) }
    val trashMotion = remember { Animatable(0f) }
    val palette = currentTurniPalette
    val canContinue = !busy && (step == 1 || secondsLeft == 0)
    val targetActionFill = if (canContinue || busy) Color(palette.destructive) else ObsidianSurfaceHigh
    val targetActionInk = if (canContinue || busy) Color(palette.onDestructive) else TextMuted
    val actionFill by animateColorAsState(targetActionFill, tween(180), label = "deleteActionFill")
    val actionInk by animateColorAsState(targetActionInk, tween(180), label = "deleteActionInk")

    LaunchedEffect(step) {
        if (step == 1) {
            deleteAllAppData = false
            deleteLocalBackups = true
            deleteCloudBackups = false
        }
        trashMotion.snapTo(0f)
        trashMotion.animateTo(1f, tween(480, easing = FastOutSlowInEasing))
        trashMotion.snapTo(0f)
        if (step == 2) {
            secondsLeft = 3
            for (remaining in 2 downTo 0) {
                delay(1000L)
                secondsLeft = remaining
            }
        }
    }

    TurniSafeBottomDialog(
        onClose = { if (!busy) onClose() },
        scrollContent = false,
    ) { finish ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (isLandscapeCompact) 10.dp else 0.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(if (isLandscapeCompact) 36.dp else if (isCompact) 40.dp else 44.dp)
                    .clip(RoundedCornerShape(if (isLandscapeCompact) 11.dp else 14.dp))
                    .background(Color(palette.danger.fill)),
                contentAlignment = Alignment.Center,
            ) {
                SiteIconMotion(
                    "trash-2",
                    null,
                    Modifier.size(if (isLandscapeCompact) 18.dp else if (isCompact) 21.dp else 22.dp),
                    tint = Color(palette.danger.ink),
                ) {
                    trashMotion.value
                }
            }
            if (isLandscapeCompact) {
                Text(
                    text = if (step == 1) "Eliminare i dati?" else "Conferma eliminazione",
                    fontSize = 17.sp,
                    lineHeight = 20.sp,
                    letterSpacing = (-0.4).sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            Box(
                modifier = Modifier
                    .padding(end = if (isLandscapeCompact) 0.dp else 10.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(ObsidianSurfaceContainer)
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "Passaggio $step di 2",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextSecondary,
                )
            }
            TonalIconButton(
                icon = "x",
                contentDescription = "Chiudi",
                onClick = { if (!busy) finish(onClose) },
                size = 34.dp,
                cornerRadius = 11.dp,
                fill = ObsidianSurfaceContainer,
                tint = ColorNegative,
                iconSize = 17.dp,
            )
        }
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
        ) {
            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    fadeIn(tween(200)) togetherWith fadeOut(tween(150))
                },
                label = "deleteDialogStep",
            ) { currentStep ->
                Column(verticalArrangement = Arrangement.spacedBy(if (isLandscapeCompact) 6.dp else if (isCompact) 8.dp else 10.dp)) {
                    if (!isLandscapeCompact) {
                        Text(
                            text = if (currentStep == 1) "Eliminare i dati?" else "Conferma eliminazione",
                            fontSize = if (isCompact) 19.sp else 21.sp,
                            lineHeight = if (isCompact) 23.sp else 25.sp,
                            letterSpacing = (-0.5).sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                        )
                    }
                    Text(
                        text = if (currentStep == 1) {
                            "Nel passaggio successivo potrai scegliere se rimuovere solo i turni del calendario oppure tutti i dati locali e su Google Drive."
                        } else {
                            "Scegli l'operazione da eseguire. Questa azione è irreversibile."
                        },
                        fontSize = if (isLandscapeCompact) 11.5.sp else 12.5.sp,
                        lineHeight = if (isLandscapeCompact) 15.sp else 17.sp,
                        color = if (isLandscapeCompact) TextSecondary else TextPrimary,
                    )
                    if (currentStep == 1) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = ObsidianSurfaceContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "Controllo locale e cloud\nNessun file verrà eliminato finché non confermi la scelta finale.",
                                modifier = Modifier.padding(11.dp),
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                color = TextSecondary,
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier.selectableGroup(),
                            verticalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            DeleteOptionRadioRow(
                                selected = !deleteAllAppData,
                                title = "Elimina solo turni e dati del calendario",
                                subtitle = "Rimuove turni ed extra, mantiene modelli e impostazioni.",
                                onSelect = { if (!busy) deleteAllAppData = false },
                            )
                            DeleteOptionRadioRow(
                                selected = deleteAllAppData,
                                title = "Elimina tutti i dati dell'app",
                                subtitle = "Resetta l'app e riparte dalla configurazione iniziale.",
                                onSelect = { if (!busy) deleteAllAppData = true },
                            )
                            Column(
                                modifier = Modifier.padding(start = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                DeleteOptionCheckboxRow(
                                    checked = deleteLocalBackups,
                                    title = "Elimina dati e backup locali sul dispositivo",
                                    subtitle = "Rimuove database, preferenze e copie locali.",
                                    enabled = deleteAllAppData && !busy,
                                    modifier = Modifier.alpha(if (deleteAllAppData) 1f else 0.42f),
                                    onCheckedChange = { deleteLocalBackups = it },
                                )
                                DeleteOptionCheckboxRow(
                                    checked = deleteCloudBackups,
                                    title = "Elimina anche i backup su Google Drive",
                                    subtitle = "Cancella definitivamente le copie nel cloud.",
                                    enabled = deleteAllAppData && !busy,
                                    modifier = Modifier.alpha(if (deleteAllAppData) 1f else 0.42f),
                                    onCheckedChange = { deleteCloudBackups = it },
                                )
                            }
                        }
                    }
                }
            }
        }
        val primaryActionButton: @Composable (Modifier) -> Unit = { btnModifier ->
            Box(
                modifier = btnModifier
                    .height(primaryButtonHeight)
                    .clip(RoundedCornerShape(14.dp))
                    .background(actionFill)
                    .bouncyClickable(enabled = canContinue) {
                        if (step == 1) onContinue()
                        else if (deleteAllAppData && deleteCloudBackups) {
                            onDelete(deleteAllAppData, deleteLocalBackups, deleteCloudBackups)
                        } else {
                            finish { onDelete(deleteAllAppData, deleteLocalBackups, deleteCloudBackups) }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (busy) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = actionInk,
                        )
                        Text(
                            text = if (isLandscapeCompact) "Eliminazione…" else "Eliminazione in corso…",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = actionInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Text(
                        text = when {
                            step == 1 -> "Continua"
                            secondsLeft > 0 -> "Attendi ${secondsLeft}s…"
                            else -> "Conferma eliminazione"
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = actionInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        val cancelActionButton: @Composable (Modifier) -> Unit = { btnModifier ->
            Box(
                modifier = btnModifier
                    .height(if (isLandscapeCompact) primaryButtonHeight else secondaryButtonHeight)
                    .clip(RoundedCornerShape(14.dp))
                    .background(ObsidianSurfaceContainer)
                    .bouncyClickable(enabled = !busy) { finish(onClose) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Annulla",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (busy) TextMuted else TextPrimary,
                    maxLines = 1,
                )
            }
        }
        if (isLandscapeCompact) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                cancelActionButton(Modifier.weight(1f))
                primaryActionButton(Modifier.weight(1.3f))
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                primaryActionButton(Modifier.fillMaxWidth())
                cancelActionButton(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun AppearanceSettingsContent() {
    val prefs = ShiftRepository.appPreferences

    AppearanceLivePreviewCard()

    CloudCard(title = "Tema") {
        PreferenceThemeSelector()
        SettingsDivider()
        PreferencePaletteSelector()
    }

    CloudCard(title = "Layout e formato") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Inizio settimana",
                    fontSize = 13.5.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                )
                AppearanceStatusChip(
                    text = if (prefs.weekStartMonday) "Lun – Dom" else "Dom – Sab",
                )
            }
            SlidingSegmentBar(
                items = listOf(
                    "Lunedì" to null,
                    "Domenica" to null,
                ),
                selectedIndex = if (prefs.weekStartMonday) 0 else 1,
                onSelect = { index ->
                    ShiftRepository.appPreferences = prefs.copy(weekStartMonday = index == 0)
                    ShiftRepository.notifyDataChanged()
                },
                height = 44.dp,
            )
        }

        SettingsDivider()

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Formato orario",
                    fontSize = 13.5.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                )
                AppearanceStatusChip(
                    text = if (prefs.timeFormat24h) "14:00" else "2:00 PM",
                )
            }
            SlidingSegmentBar(
                items = listOf(
                    "24 ore" to null,
                    "12 ore" to null,
                ),
                selectedIndex = if (prefs.timeFormat24h) 0 else 1,
                onSelect = { index ->
                    ShiftRepository.appPreferences = prefs.copy(timeFormat24h = index == 0)
                    ShiftRepository.notifyDataChanged()
                },
                height = 44.dp,
            )
        }

        SettingsDivider()

        PreferenceToggle(
            title = "Ex turno nel calendario",
            checked = prefs.showExShifts,
        ) {
            ShiftRepository.appPreferences = prefs.copy(showExShifts = it)
            ShiftRepository.notifyDataChanged()
        }
    }
}

private data class PreviewDayCell(
    val weekdayLetter: String,
    val dayNumber: String,
    val isWeekend: Boolean,
    val isToday: Boolean,
    val shiftCode: String,
    val shiftColor: Color,
    val definitionId: String?,
    val time24h: String?,
    val exShiftCode: String? = null,
)

@Composable
private fun AppearanceLivePreviewCard() {
    val prefs = ShiftRepository.appPreferences
    val density = LocalDensity.current
    val previewDays = remember(prefs.weekStartMonday) {
        val monToSat = listOf(
            PreviewDayCell("L", "12", false, false, "M", ColorMattina, "mattina", "06:00"),
            PreviewDayCell("M", "13", false, true, "M", ColorMattina, "mattina", "06:00"),
            PreviewDayCell("M", "14", false, false, "P", ColorPomeriggio, "pomeriggio", "14:00", exShiftCode = "M"),
            PreviewDayCell("G", "15", false, false, "N", ColorNotte, "notte", "22:00"),
            PreviewDayCell("V", "16", false, false, "M", ColorMattina, "mattina", "06:00"),
            PreviewDayCell("S", "17", true, false, "R", ColorRiposo, "riposo", null),
        )
        if (prefs.weekStartMonday) {
            monToSat + PreviewDayCell("D", "18", true, false, "R", ColorRiposo, "riposo", null)
        } else {
            listOf(PreviewDayCell("D", "11", true, false, "R", ColorRiposo, "riposo", null)) + monToSat
        }
    }

    CloudCard(
        title = "",
        modifier = Modifier,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Anteprima calendario",
                color = TextPrimary,
                fontSize = 16.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            AppearanceStatusChip(
                text = "${if (prefs.weekStartMonday) "Lun–Dom" else "Dom–Sab"} · ${if (prefs.timeFormat24h) "24h" else "12h"}",
            )
        }

        // Recessed frame separates CalendarSurface from the enclosing ObsidianSurface card in both themes.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(ObsidianBackground)
                .padding(5.dp),
        ) {
            // Mirror the canvas grid's compact width scaling inside this miniature graphic.
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.1f)),
            ) {
                AnimatedContent(
                    targetState = previewDays,
                    transitionSpec = {
                        fadeIn(tween(220)) togetherWith fadeOut(tween(150))
                    },
                    label = "miniCalendarWeekOrder",
                ) { week ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(CalendarSurface),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(24.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            week.forEach { day ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .background(if (day.isWeekend) CalendarWeekend else CalendarSurface),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = day.weekdayLetter,
                                        color = TextSecondary,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(0.6.dp)
                                .background(ObsidianBorderSubtle.copy(alpha = 0.45f)),
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Max),
                        ) {
                            week.forEach { day ->
                                MiniCalendarCell(
                                    day = day,
                                    timeFormat24h = prefs.timeFormat24h,
                                    showExShifts = prefs.showExShifts,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniCalendarCell(
    day: PreviewDayCell,
    timeFormat24h: Boolean,
    showExShifts: Boolean,
    modifier: Modifier = Modifier,
) {
    val dark = TurniThemeState.dark
    val themeStyle = TurniThemeState.style
    val cellFill by animateColorAsState(
        targetValue = when {
            day.isToday -> CalendarToday
            day.isWeekend -> CalendarWeekend
            else -> CalendarSurface
        },
        animationSpec = tween(200),
        label = "miniCellFill",
    )
    val style = remember(day.shiftColor, dark, themeStyle, cellFill, day.definitionId) {
        shiftColorStyle(day.shiftColor, dark, cellFill, definitionId = day.definitionId)
    }
    val badgeBrush = remember(style.codeFill, style.codeInk) {
        pastelSheenBrush(style.codeFill, style.codeInk)
    }

    Column(
        modifier = modifier
            .background(cellFill)
            .padding(top = 5.dp, bottom = 5.dp, start = 1.5.dp, end = 1.5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(19.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(if (day.isToday) ObsidianPrimary else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = day.dayNumber,
                color = if (day.isToday) OnBrand else TextPrimary,
                fontSize = 10.5.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(badgeBrush)
                .padding(horizontal = 1.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = day.shiftCode,
                color = style.codeInk,
                fontSize = 10.5.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
            )
            AnimatedContent(
                targetState = timeFormat24h,
                transitionSpec = {
                    fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                },
                label = "miniCellTimeFormat",
            ) { use24h ->
                if (day.time24h == null) {
                    Text(
                        text = "– –",
                        color = style.codeInk.copy(alpha = 0.85f),
                        fontSize = 9.sp,
                        lineHeight = 10.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                    )
                } else {
                    MiniTimeLabel(
                        value24h = day.time24h,
                        use24h = use24h,
                        color = style.codeInk,
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (day.exShiftCode != null) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = showExShifts,
                    enter = fadeIn(tween(200)) + scaleIn(tween(200), initialScale = 0.85f),
                    exit = fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.85f),
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(ObsidianSurfaceContainer)
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "ex ${day.exShiftCode}",
                            color = TextSecondary,
                            fontSize = 7.5.sp,
                            lineHeight = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniTimeLabel(value24h: String, use24h: Boolean, color: Color) {
    val label = remember(value24h, use24h) { calendarStartLabel(value24h, use24h) }
    val isMeridiem = label.endsWith(" AM") || label.endsWith(" PM")
    if (isMeridiem) {
        val timePart = label.dropLast(3)
        val meridiemPart = label.takeLast(2)
        val isTwoDigitHour = timePart.length >= 5
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (isTwoDigitHour) 0.5.dp else 1.dp),
        ) {
            Text(
                text = timePart,
                color = color,
                fontSize = if (isTwoDigitHour) 7.2.sp else 8.sp,
                lineHeight = 10.sp,
                letterSpacing = if (isTwoDigitHour) (-0.3).sp else (-0.2).sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = meridiemPart,
                color = color.copy(alpha = 0.88f),
                fontSize = if (isTwoDigitHour) 5.4.sp else 6.sp,
                lineHeight = 8.sp,
                letterSpacing = (-0.2).sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
            )
        }
    } else {
        Text(
            text = label,
            color = color,
            fontSize = 9.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
internal fun PreferenceThemeSelector() {
    val context = LocalContext.current
    val modes = remember { listOf(ThemeMode.AUTOMATIC, ThemeMode.LIGHT, ThemeMode.DARK) }
    val selected = TurniThemeState.mode
    val items = remember {
        listOf(
            "Sistema" to "smartphone",
            "Chiaro" to "sun",
            "Scuro" to "moon",
        )
    }

    SlidingSegmentBar(
        items = items,
        selectedIndex = modes.indexOf(selected).coerceAtLeast(0),
        onSelect = { index ->
            TurniThemeState.setMode(context, modes[index])
        },
        height = 50.dp,
    )
}

@Composable
private fun AppearanceStatusChip(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(ObsidianSurfaceContainer)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            color = BrandInk,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PreferencePaletteSelector() {
    val palette = currentTurniPalette
    val dark = TurniThemeState.dark
    val fontScale = LocalDensity.current.fontScale
    val shiftSwatches = remember { listOf(ColorMattina, ColorPomeriggio, ColorNotte) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ObsidianSurfaceContainer,
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
    ) {
        if (fontScale > 1.3f) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Grafite · Cobalto · Pastelli turni",
                    color = TextPrimary,
                    fontSize = 12.5.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                CalmPaletteSwatchSample(
                    graphiteColor = Color(palette.calendar),
                    graphiteOutline = Color(palette.outline).copy(alpha = 0.5f),
                    cobaltColor = Color(palette.dockSelected),
                    shiftColors = shiftSwatches,
                    dark = dark,
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Grafite e cobalto",
                    color = TextPrimary,
                    fontSize = 12.5.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                CalmPaletteSwatchSample(
                    graphiteColor = Color(palette.calendar),
                    graphiteOutline = Color(palette.outline).copy(alpha = 0.5f),
                    cobaltColor = Color(palette.dockSelected),
                    shiftColors = shiftSwatches,
                    dark = dark,
                )
            }
        }
    }
}

@Composable
private fun CalmPaletteSwatchSample(
    graphiteColor: Color,
    graphiteOutline: Color,
    cobaltColor: Color,
    shiftColors: List<Color>,
    dark: Boolean,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(width = 18.dp, height = 14.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(graphiteColor)
                .border(1.dp, graphiteOutline, RoundedCornerShape(5.dp)),
        )
        Box(
            modifier = Modifier
                .size(width = 18.dp, height = 14.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(cobaltColor),
        )
        Row(
            modifier = Modifier
                .size(width = 36.dp, height = 14.dp)
                .clip(RoundedCornerShape(5.dp)),
        ) {
            shiftColors.forEach { source ->
                val tone = remember(source, dark) {
                    shiftColorStyle(source, dark = dark, backdrop = ObsidianSurfaceContainer)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(tone.codeFill),
                )
            }
        }
    }
}
