package com.turni.calendario.ui.screens

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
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
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.turni.calendario.alarm.AlarmPermissionSnapshot
import com.turni.calendario.alarm.AlarmPermissionStep
import com.turni.calendario.alarm.ShiftAlarmReceiver
import com.turni.calendario.alarm.ShiftAlarmScheduler
import com.turni.calendario.alarm.ShiftAlarmService
import com.turni.calendario.alarm.allRequiredPermissionsReady
import com.turni.calendario.alarm.corePermissionsReady
import com.turni.calendario.alarm.resolveNextAlarmPermissionStep
import com.turni.calendario.model.ShiftAlarmRule
import com.turni.calendario.model.ShiftCategory
import com.turni.calendario.model.ShiftDefinition
import com.turni.calendario.model.sortedChronologically
import com.turni.calendario.repository.ShiftRepository
import com.turni.calendario.ui.components.AnimatedStatusPopup
import com.turni.calendario.ui.components.PopupType
import com.turni.calendario.ui.components.SiteIcon
import com.turni.calendario.ui.components.SiteIconMotion
import com.turni.calendario.ui.components.bouncyClickable
import com.turni.calendario.ui.theme.BrandInk
import com.turni.calendario.ui.theme.ObsidianPrimary
import com.turni.calendario.ui.theme.ObsidianPrimaryContainer
import com.turni.calendario.ui.theme.ObsidianPrimarySubtle
import com.turni.calendario.ui.theme.ObsidianSurface
import com.turni.calendario.ui.theme.ObsidianSurfaceContainer
import com.turni.calendario.ui.theme.OnBrand
import com.turni.calendario.ui.theme.TextSecondary
import com.turni.calendario.ui.theme.TextPrimary
import com.turni.calendario.ui.theme.currentTurniPalette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun SmartAlarmsSettingsScreen(
    onDismiss: () -> Unit,
    onNavigateToTurni: (() -> Unit)? = null,
    autoStartPermissions: Boolean = false,
    onAutoStartConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val config = ShiftRepository.smartAlarmsConfig
    val activeProfileId = ShiftRepository.activeWorkProfileId
    val hasActiveShifts = ShiftRepository.shiftDefinitions.any { it.workProfileId == activeProfileId }
    var refresh by remember { mutableIntStateOf(0) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var feedbackType by remember { mutableStateOf(PopupType.INFO) }
    var tab by remember { mutableIntStateOf(0) }
    var pendingTest by remember { mutableStateOf(false) }
    var permissionWizardActive by remember { mutableStateOf(false) }
    var lastWizardStep by remember { mutableStateOf<AlarmPermissionStep?>(null) }
    var runtimeNotifRequested by remember { mutableStateOf(false) }
    var fullScreenAskedThisSession by remember { mutableStateOf(false) }
    var pendingTestAlarmAfterPermissions by remember { mutableStateOf(false) }
    var pendingEnableAfterWizard by remember { mutableStateOf(false) }
    LaunchedEffect(pendingTest) {
        if (pendingTest) {
            delay(31_000L)
            pendingTest = false
        }
    }
    val ringing by ShiftAlarmService.ringing.collectAsState()
    val exact = remember(refresh) { ShiftAlarmScheduler.canScheduleExactAlarms(context) }
    val notifications = remember(refresh) { ShiftAlarmScheduler.hasNotificationPermission(context) }
    val fullScreen = remember(refresh) { ShiftAlarmScheduler.canShowFullScreenAlarms(context) }
    // Rendering reads the plan; only explicit actions/storage register alarms with Android.
    val scheduled = remember(config, refresh) {
        if (config.isGlobalEnabled && exact && notifications) ShiftAlarmScheduler.getNextUpcomingAlarm(context) else null
    }
    val alarms = remember(config, refresh) { ShiftAlarmScheduler.getAllUpcomingAlarms(context, 30) }
    val definitions = ShiftRepository.shiftDefinitions
        .filter {
            it.workProfileId == activeProfileId &&
                ((!it.isAllDay && it.category == ShiftCategory.LAVORO) || config.rules.any { rule -> rule.shiftDefId == it.id })
        }
        .sortedChronologically()
    val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    val alarmVolume = remember(refresh) { audio.getStreamVolume(AudioManager.STREAM_ALARM) }

    fun report(message: String, type: PopupType = PopupType.INFO) {
        feedback = message
        feedbackType = type
    }

    fun openSettings(intent: Intent, fallbackToAppDetails: Boolean = false) {
        try {
            context.startActivity(intent)
        } catch (_: RuntimeException) {
            if (fallbackToAppDetails) {
                try {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:${context.packageName}"),
                        ),
                    )
                } catch (_: RuntimeException) {
                    report("Impostazioni non disponibili su questo dispositivo", PopupType.ERROR)
                }
            } else {
                report("Impostazioni non disponibili su questo dispositivo", PopupType.ERROR)
            }
        }
    }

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

    fun isStepSatisfied(step: AlarmPermissionStep, snapshot: AlarmPermissionSnapshot): Boolean = when (step) {
        AlarmPermissionStep.EXACT_ALARM -> snapshot.sdkInt < 31 || snapshot.exactAlarmGranted
        AlarmPermissionStep.NOTIFICATIONS_RUNTIME -> snapshot.sdkInt < 33 || snapshot.runtimePostNotificationsGranted
        AlarmPermissionStep.NOTIFICATIONS_SETTINGS -> {
            snapshot.notificationsEnabled &&
                !snapshot.notificationChannelBlocked &&
                (snapshot.sdkInt < 33 || snapshot.runtimePostNotificationsGranted)
        }
        AlarmPermissionStep.FULL_SCREEN_INTENT -> snapshot.sdkInt < 34 || snapshot.fullScreenIntentGranted
    }

    var advanceWizardRef by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    var skipNextResumeCancel by remember { mutableStateOf(false) }

    fun disableGlobalAlarmsIfEnabled() {
        val latest = ShiftRepository.smartAlarmsConfig
        if (latest.isGlobalEnabled) {
            ShiftRepository.smartAlarmsConfig = latest.copy(isGlobalEnabled = false)
            runCatching { ShiftAlarmScheduler.cancelScheduledAlarm(context) }
            ShiftRepository.notifyDataChanged()
        }
    }

    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        refresh++
        if (granted) {
            if (ShiftRepository.smartAlarmsConfig.isGlobalEnabled) {
                ShiftAlarmScheduler.scheduleNextAlarm(context)
            }
            if (permissionWizardActive) {
                advanceWizardRef?.invoke(pendingTestAlarmAfterPermissions)
                skipNextResumeCancel = permissionWizardActive
            }
        } else {
            val wasEnablingOrWizard = permissionWizardActive || pendingEnableAfterWizard
            permissionWizardActive = false
            lastWizardStep = null
            pendingTestAlarmAfterPermissions = false
            pendingEnableAfterWizard = false
            skipNextResumeCancel = false
            if (wasEnablingOrWizard) {
                disableGlobalAlarmsIfEnabled()
                report("Sveglie non attivate: autorizzazione mancante", PopupType.ERROR)
            } else {
                report("Consenti le notifiche nelle impostazioni per ricevere e fermare le sveglie", PopupType.WARNING)
            }
        }
    }

    fun advancePermissionWizard(forTest: Boolean = false): Boolean {
        ShiftAlarmService.ensureChannel(context)
        if (forTest) pendingTestAlarmAfterPermissions = true
        val snapshot = readAlarmPermissionSnapshot()
        val nextStep = resolveNextAlarmPermissionStep(
            snapshot = snapshot,
            runtimeAlreadyRequested = runtimeNotifRequested,
            includeFullScreen = !fullScreenAskedThisSession,
        )
        val suffix = if (forTest || pendingTestAlarmAfterPermissions) ", poi ripeti la prova" else ""
        return when (nextStep) {
            AlarmPermissionStep.EXACT_ALARM -> {
                permissionWizardActive = true
                lastWizardStep = AlarmPermissionStep.EXACT_ALARM
                openSettings(
                    Intent(
                        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.parse("package:${context.packageName}"),
                    ),
                    fallbackToAppDetails = true,
                )
                report("Consenti Sveglie e promemoria$suffix", PopupType.WARNING)
                false
            }
            AlarmPermissionStep.NOTIFICATIONS_RUNTIME -> {
                permissionWizardActive = true
                lastWizardStep = AlarmPermissionStep.NOTIFICATIONS_RUNTIME
                runtimeNotifRequested = true
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                false
            }
            AlarmPermissionStep.NOTIFICATIONS_SETTINGS -> {
                permissionWizardActive = true
                lastWizardStep = AlarmPermissionStep.NOTIFICATIONS_SETTINGS
                val onlyChannelBlocked = snapshot.notificationsEnabled &&
                    (snapshot.sdkInt < 33 || snapshot.runtimePostNotificationsGranted) &&
                    snapshot.notificationChannelBlocked
                val settingsIntent = if (onlyChannelBlocked) {
                    Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        .putExtra(Settings.EXTRA_CHANNEL_ID, ShiftAlarmReceiver.CHANNEL_ID)
                } else {
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                }
                openSettings(settingsIntent, fallbackToAppDetails = true)
                report("Abilita le notifiche delle sveglie$suffix", PopupType.WARNING)
                false
            }
            AlarmPermissionStep.FULL_SCREEN_INTENT -> {
                permissionWizardActive = true
                lastWizardStep = AlarmPermissionStep.FULL_SCREEN_INTENT
                fullScreenAskedThisSession = true
                if (Build.VERSION.SDK_INT >= 34) {
                    openSettings(
                        Intent(
                            Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                            Uri.parse("package:${context.packageName}"),
                        ),
                        fallbackToAppDetails = true,
                    )
                }
                report("Attiva schermo bloccato per vedere la sveglia", PopupType.WARNING)
                false
            }
            null -> {
                val runTest = pendingTestAlarmAfterPermissions
                val shouldEnable = pendingEnableAfterWizard
                permissionWizardActive = false
                lastWizardStep = null
                pendingTestAlarmAfterPermissions = false
                pendingEnableAfterWizard = false
                skipNextResumeCancel = false
                if (shouldEnable) {
                    val latest = ShiftRepository.smartAlarmsConfig
                    ShiftRepository.smartAlarmsConfig = latest.copy(isGlobalEnabled = true)
                    ShiftRepository.notifyDataChanged()
                }
                ShiftAlarmScheduler.scheduleNextAlarm(context)
                refresh++
                if (runTest) {
                    val ok = ShiftAlarmScheduler.scheduleTestAlarm(context)
                    pendingTest = ok
                    report(
                        if (ok) "Prova programmata tra 10 secondi. Puoi spegnere lo schermo." else "Prova non programmata: controlla le autorizzazioni",
                        if (ok) PopupType.SUCCESS else PopupType.ERROR,
                    )
                } else {
                    report("Sveglie automatiche attive", PopupType.SUCCESS)
                }
                true
            }
        }
    }

    advanceWizardRef = { forTest -> advancePermissionWizard(forTest) }

    LaunchedEffect(autoStartPermissions) {
        if (autoStartPermissions) {
            onAutoStartConsumed()
            pendingEnableAfterWizard = true
            fullScreenAskedThisSession = false
            skipNextResumeCancel = false
            permissionWizardActive = true
            advancePermissionWizard()
        }
    }

    fun updateRule(id: String, update: (ShiftAlarmRule) -> ShiftAlarmRule) {
        ShiftRepository.updateSmartAlarmRule(id, update)
        val latest = ShiftRepository.smartAlarmsConfig
        if (latest.rules.any { it.shiftDefId == id && it.isEnabled } && latest.isGlobalEnabled) {
            val snapshot = readAlarmPermissionSnapshot()
            if (!corePermissionsReady(snapshot)) {
                permissionWizardActive = true
                advancePermissionWizard()
            }
        }
        ShiftAlarmScheduler.scheduleNextAlarm(context)
        refresh++
    }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refresh++
                val snapshot = readAlarmPermissionSnapshot()
                val latest = ShiftRepository.smartAlarmsConfig
                if (permissionWizardActive) {
                    if (skipNextResumeCancel) {
                        skipNextResumeCancel = false
                    } else {
                        val previousStep = lastWizardStep
                        if (previousStep == null || isStepSatisfied(previousStep, snapshot)) {
                            advancePermissionWizard(forTest = pendingTestAlarmAfterPermissions)
                        } else {
                            // Returning without granting stops the wizard cleanly to prevent redirect loops.
                            permissionWizardActive = false
                            lastWizardStep = null
                            pendingTestAlarmAfterPermissions = false
                            pendingEnableAfterWizard = false
                            skipNextResumeCancel = false
                            disableGlobalAlarmsIfEnabled()
                            report("Sveglie non attivate: autorizzazione mancante", PopupType.ERROR)
                        }
                    }
                } else {
                    skipNextResumeCancel = false
                    if (latest.isGlobalEnabled && !allRequiredPermissionsReady(snapshot)) {
                        disableGlobalAlarmsIfEnabled()
                        refresh++
                        report("Sveglie disattivate: mancano le autorizzazioni", PopupType.WARNING)
                    } else if (latest.isGlobalEnabled && allRequiredPermissionsReady(snapshot)) {
                        ShiftAlarmScheduler.scheduleNextAlarm(context)
                    }
                }
            }
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }

    var toolsExpanded by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val bellMotion = remember { Animatable(0f) }
    var bellJob by remember { mutableStateOf<Job?>(null) }
    val toolsMotion = remember { Animatable(0f) }
    var toolsJob by remember { mutableStateOf<Job?>(null) }
    var wasRinging by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        bellJob = scope.triggerAlarmMotion(bellMotion, bellJob, 580)
    }
    LaunchedEffect(ringing) {
        if (ringing) {
            wasRinging = true
            while (true) {
                bellMotion.snapTo(0f)
                bellMotion.animateTo(1f, tween(620, easing = FastOutSlowInEasing))
                bellMotion.snapTo(0f)
                delay(600L)
            }
        } else if (wasRinging) {
            wasRinging = false
            bellMotion.snapTo(0f)
        }
    }
    val activeRules = config.rules.count { it.isEnabled }
    val upcoming = alarms.filter { alarm ->
        config.rules.any { rule ->
            rule.isEnabled && (
                if (alarm.isReperibilita) rule.shiftDefId == "reperibilita"
                else alarm.id == "${alarm.date}_${rule.shiftDefId}"
            )
        }
    }
    val palette = currentTurniPalette

    Box(modifier = Modifier.fillMaxSize()) {
        CloudFeatureScaffold(
            title = "Sveglie",
            onDismiss = onDismiss,
            scrollable = false,
        ) {
            val heroBadgeAlpha by animateFloatAsState(
                targetValue = if (config.isGlobalEnabled) 1f else 0.58f,
                animationSpec = tween(180),
                label = "alarmsHeroBadgeAlpha",
            )
            val heroBadgeFill by animateColorAsState(
                targetValue = if (config.isGlobalEnabled) ObsidianPrimaryContainer else ObsidianSurfaceContainer,
                animationSpec = tween(180),
                label = "alarmsHeroBadgeFill",
            )

            AlarmSettingsCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    NeutralIconBadge(
                        icon = "alarm-clock",
                        size = 46.dp,
                        cornerRadius = 14.dp,
                        iconSize = 22.dp,
                        fill = heroBadgeFill,
                        tint = BrandInk,
                        progress = bellMotion.value,
                        modifier = Modifier.alpha(heroBadgeAlpha),
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .animateContentSize(
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = Spring.StiffnessMediumLow,
                                ),
                            ),
                    ) {
                        Text(
                            text = "Sveglie automatiche",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp,
                            lineHeight = 21.sp,
                            color = TextPrimary,
                        )
                        Text(
                            text = if (config.isGlobalEnabled) {
                                if (activeRules == 1) "1 regola attiva" else "$activeRules regole attive"
                            } else {
                                "In pausa"
                            },
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = TextSecondary,
                        )
                    }
                    TurniSwitch(
                        checked = config.isGlobalEnabled,
                        onCheckedChange = { enabled ->
                            val latest = ShiftRepository.smartAlarmsConfig
                            if (enabled) {
                                val snapshot = readAlarmPermissionSnapshot()
                                if (allRequiredPermissionsReady(snapshot)) {
                                    ShiftRepository.smartAlarmsConfig = latest.copy(isGlobalEnabled = true)
                                    ShiftRepository.notifyDataChanged()
                                    ShiftAlarmScheduler.scheduleNextAlarm(context)
                                    report("Sveglie automatiche attive", PopupType.SUCCESS)
                                } else {
                                    pendingEnableAfterWizard = true
                                    fullScreenAskedThisSession = false
                                    permissionWizardActive = true
                                    advancePermissionWizard()
                                }
                            } else {
                                pendingEnableAfterWizard = false
                                ShiftRepository.smartAlarmsConfig = latest.copy(isGlobalEnabled = false)
                                ShiftRepository.notifyDataChanged()
                                ShiftAlarmScheduler.cancelScheduledAlarm(context)
                                report("Sveglie automatiche disattivate", PopupType.INFO)
                            }
                            bellJob = scope.triggerAlarmMotion(bellMotion, bellJob, 620)
                            refresh++
                        },
                    )
                }
                SettingsDivider()
                val needsCorePermission = config.isGlobalEnabled && (!exact || !notifications)
                val needsFullScreen = config.isGlobalEnabled && !needsCorePermission && Build.VERSION.SDK_INT >= 34 && !fullScreen
                val needsPermission = needsCorePermission || needsFullScreen
                val nextAlarmText = when {
                    needsCorePermission -> "Completa autorizzazioni →"
                    needsFullScreen -> "Attiva schermo bloccato →"
                    scheduled != null -> "Prossima: " + scheduled.triggerDateTime.format(
                        DateTimeFormatter.ofPattern("EEE d MMM · HH:mm", Locale.ITALIAN),
                    )
                    !config.isGlobalEnabled -> "Sveglie in pausa"
                    else -> "Nessuna sveglia programmata"
                }
                val pillFill by animateColorAsState(
                    targetValue = when {
                        needsPermission -> Color(palette.warning.fill)
                        scheduled != null -> ObsidianPrimaryContainer
                        else -> ObsidianSurfaceContainer
                    },
                    animationSpec = tween(180),
                    label = "nextAlarmPillFill",
                )
                val pillInk by animateColorAsState(
                    targetValue = when {
                        needsPermission -> Color(palette.warning.ink)
                        scheduled != null -> BrandInk
                        else -> TextSecondary
                    },
                    animationSpec = tween(180),
                    label = "nextAlarmPillInk",
                )
                val pillIcon = if (needsPermission) "shield-alert" else "alarm-clock"
                AlarmStatusPill(
                    text = nextAlarmText,
                    fill = pillFill,
                    ink = pillInk,
                    icon = pillIcon,
                    progress = bellMotion.value,
                    modifier = if (needsPermission) {
                        Modifier.bouncyClickable {
                            if (needsFullScreen) fullScreenAskedThisSession = false
                            permissionWizardActive = true
                            advancePermissionWizard()
                        }
                    } else {
                        Modifier
                    },
                )
            }

            SlidingSegmentBar(
                items = listOf(
                    "Regole" to "settings",
                    "Prossime sveglie" to "clock",
                ),
                selectedIndex = tab,
                onSelect = { tab = it },
            )

            AnimatedContent(
                targetState = tab,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                transitionSpec = {
                    val forward = targetState > initialState
                    (slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) {
                        if (forward) it / 5 else -it / 5
                    } + fadeIn(tween(220))) togetherWith (slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) {
                        if (forward) -it / 5 else it / 5
                    } + fadeOut(tween(180)))
                },
                label = "smartAlarmsTabContent",
            ) { selectedTab ->
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (selectedTab == 0) {
                        item {
                            val toggleAllFill by animateColorAsState(
                                targetValue = if (activeRules > 0) Color(palette.danger.fill) else ObsidianPrimarySubtle,
                                animationSpec = tween(180),
                                label = "toggleAllAlarmsFill",
                            )
                            val toggleAllInk by animateColorAsState(
                                targetValue = if (activeRules > 0) Color(palette.danger.ink) else BrandInk,
                                animationSpec = tween(180),
                                label = "toggleAllAlarmsInk",
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "$activeRules/${definitions.size + 1} attive",
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    color = TextSecondary,
                                    modifier = Modifier.weight(1f),
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(toggleAllFill)
                                        .bouncyClickable {
                                            val enable = activeRules == 0
                                            val current = ShiftRepository.smartAlarmsConfig
                                            val allIds = (definitions.map { it.id } + "reperibilita").toSet()
                                            val rules = allIds.map { id ->
                                                (current.rules.firstOrNull { it.shiftDefId == id }
                                                    ?: ShiftAlarmRule(
                                                        id,
                                                        isEnabled = false,
                                                        customTime = if (id == "reperibilita") "20:00" else null,
                                                    )).copy(isEnabled = enable)
                                            }
                                            ShiftRepository.smartAlarmsConfig = current.copy(
                                                rules = rules,
                                                disabledAlarmIds = if (enable) emptySet() else current.disabledAlarmIds,
                                            )
                                            if (enable && current.isGlobalEnabled) {
                                                val snapshot = readAlarmPermissionSnapshot()
                                                if (!corePermissionsReady(snapshot)) {
                                                    permissionWizardActive = true
                                                    advancePermissionWizard()
                                                }
                                            }
                                            ShiftAlarmScheduler.scheduleNextAlarm(context)
                                            ShiftRepository.notifyDataChanged()
                                            bellJob = scope.triggerAlarmMotion(bellMotion, bellJob, 560)
                                            refresh++
                                            report(
                                                if (enable) "Tutte le regole sono attive" else "Tutte le regole sono disattivate",
                                                PopupType.SUCCESS,
                                            )
                                        }
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                ) {
                                    Text(
                                        text = if (activeRules > 0) "Disattiva tutte" else "Riattiva tutte",
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = toggleAllInk,
                                    )
                                }
                            }
                        }
                        if (!hasActiveShifts) {
                            item(key = "alarms-empty-shifts") {
                                CloudCard(
                                    title = "Nessun modello di turno",
                                    subtitle = "Crea un turno nel lavoro attivo per impostare una sveglia automatica.",
                                    accent = ExpressivePastel.SKY,
                                ) {
                                    if (onNavigateToTurni != null) {
                                        CloudButton(
                                            label = "Crea un turno",
                                            icon = "plus",
                                            onClick = onNavigateToTurni,
                                        )
                                    }
                                }
                            }
                        }
                        items(definitions, key = { it.id }) { definition ->
                            val rule = config.rules.firstOrNull { it.shiftDefId == definition.id }
                                ?: ShiftAlarmRule(definition.id, isEnabled = false)
                            NativeAlarmRule(
                                title = definition.name,
                                definition = definition,
                                rule = rule,
                                onCall = false,
                                onChange = { updateRule(definition.id, it) },
                                onTimeSaved = {
                                    bellJob = scope.triggerAlarmMotion(bellMotion, bellJob, 560)
                                    report("Orario impostato · $it", PopupType.SUCCESS)
                                },
                            )
                        }
                        item(key = "on-call-rule") {
                            val rule = config.rules.firstOrNull { it.shiftDefId == "reperibilita" }
                                ?: ShiftAlarmRule("reperibilita", isEnabled = false, customTime = "20:00")
                            NativeAlarmRule(
                                title = "Reperibilità",
                                definition = null,
                                rule = rule,
                                onCall = true,
                                onChange = { updateRule("reperibilita", it) },
                                onTimeSaved = {
                                    bellJob = scope.triggerAlarmMotion(bellMotion, bellJob, 560)
                                    report("Orario impostato · $it", PopupType.SUCCESS)
                                },
                            )
                        }
                    } else {
                        item {
                            Text(
                                text = "Prossimi 30 giorni",
                                modifier = Modifier.padding(vertical = 4.dp),
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = TextSecondary,
                            )
                        }
                        if (!config.isGlobalEnabled) {
                            item {
                                CloudCard(
                                    title = "Sveglie in pausa",
                                    subtitle = "Attiva in alto per programmarle.",
                                ) {}
                            }
                        }
                        if (upcoming.isEmpty()) {
                            item {
                                CloudCard(
                                    title = "Nessuna sveglia",
                                    subtitle = "Attiva una regola nei turni.",
                                ) {
                                    CloudButton(
                                        label = "Regole",
                                        icon = "settings",
                                        onClick = { tab = 0 },
                                        secondary = true,
                                    )
                                }
                            }
                        }
                        items(upcoming, key = { it.id }) { alarm ->
                            val alarmActive = alarm.isEnabled && config.isGlobalEnabled
                            val matchedDef = if (alarm.isReperibilita) {
                                null
                            } else {
                                ShiftRepository.shiftDefinitions.firstOrNull { alarm.id == "${alarm.date}_${it.id}" }
                            }
                            val badgeAlpha by animateFloatAsState(
                                targetValue = if (alarmActive) 1f else 0.55f,
                                animationSpec = tween(180),
                                label = "upcomingAlarmBadgeAlpha",
                            )
                            val rowMotion = remember(alarm.id) { Animatable(0f) }
                            var rowMotionJob by remember(alarm.id) { mutableStateOf<Job?>(null) }
                            AlarmSettingsCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    if (alarm.isReperibilita) {
                                        PastelIconBadge(
                                            pastel = ExpressivePastel.AMBER,
                                            icon = "bell",
                                            size = 42.dp,
                                            iconSize = 20.dp,
                                            progress = rowMotion.value,
                                            modifier = Modifier.alpha(badgeAlpha),
                                        )
                                    } else {
                                        PastelBadge(
                                            color = Color(alarm.shiftColorHex),
                                            size = 42.dp,
                                            cornerRadius = 13.dp,
                                            definitionId = matchedDef?.id,
                                            modifier = Modifier.alpha(badgeAlpha),
                                        ) { ink ->
                                            if (matchedDef != null) {
                                                Text(
                                                    text = matchedDef.shortCode.ifBlank { matchedDef.name.take(3) }.take(4),
                                                    color = ink,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                )
                                            } else {
                                                SiteIcon(
                                                    name = "alarm-clock",
                                                    tint = ink,
                                                    progress = rowMotion.value,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = alarm.triggerDateTime.format(
                                                DateTimeFormatter.ofPattern("HH:mm", Locale.ITALIAN),
                                            ),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 22.sp,
                                            lineHeight = 26.sp,
                                            color = if (alarmActive) TextPrimary else TextSecondary,
                                            style = TextStyle(fontFeatureSettings = "tnum"),
                                        )
                                        Text(
                                            text = alarm.triggerDateTime.format(
                                                DateTimeFormatter.ofPattern("EEE d MMM", Locale.ITALIAN),
                                            ),
                                            fontSize = 12.sp,
                                            lineHeight = 17.sp,
                                            color = TextSecondary,
                                        )
                                        Text(
                                            text = alarm.shiftName,
                                            color = TextSecondary,
                                            fontSize = 13.sp,
                                            lineHeight = 18.sp,
                                        )
                                    }
                                    TurniSwitch(
                                        checked = alarm.isEnabled,
                                        onCheckedChange = { enabled ->
                                            ShiftAlarmScheduler.toggleAlarmId(context, alarm.id, enabled)
                                            if (enabled) {
                                                val snapshot = readAlarmPermissionSnapshot()
                                                if (!corePermissionsReady(snapshot)) {
                                                    permissionWizardActive = true
                                                    advancePermissionWizard()
                                                }
                                            }
                                            rowMotionJob = scope.triggerAlarmMotion(rowMotion, rowMotionJob, 540)
                                            refresh++
                                        },
                                        enabled = config.isGlobalEnabled,
                                    )
                                }
                            }
                        }
                    }

                    item {
                        val permissionsOk = exact && notifications
                        val allHealthy = permissionsOk && alarmVolume > 0
                        val toolsChevron by animateFloatAsState(
                            targetValue = if (toolsExpanded) 180f else 0f,
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                            label = "toolsChevronRotation",
                        )
                        AlarmSettingsCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .bouncyClickable {
                                        toolsExpanded = !toolsExpanded
                                        toolsJob = scope.triggerAlarmMotion(toolsMotion, toolsJob, 520)
                                    }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                NeutralIconBadge(
                                    icon = if (allHealthy) "check" else "shield-alert",
                                    size = 42.dp,
                                    cornerRadius = 13.dp,
                                    iconSize = 20.dp,
                                    fill = if (allHealthy) ObsidianSurfaceContainer else Color(palette.warning.fill),
                                    tint = if (allHealthy) BrandInk else Color(palette.warning.ink),
                                    progress = toolsMotion.value,
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = "Verifica e prova",
                                            fontSize = 15.sp,
                                            lineHeight = 20.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TextPrimary,
                                        )
                                        AlarmStatusPill(
                                            text = if (allHealthy) "Pronte" else "Verifica",
                                            fill = if (allHealthy) ObsidianPrimarySubtle else Color(palette.warning.fill),
                                            ink = if (allHealthy) BrandInk else Color(palette.warning.ink),
                                        )
                                    }
                                    Text(
                                        text = if (!permissionsOk) {
                                            "Autorizzazioni da completare"
                                        } else if (alarmVolume == 0) {
                                            "Volume sveglie a zero"
                                        } else {
                                            "Volume $alarmVolume/${audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)}"
                                        },
                                        fontSize = 11.sp,
                                        lineHeight = 15.sp,
                                        color = if (!permissionsOk || alarmVolume == 0) Color(palette.warning.ink) else TextSecondary,
                                    )
                                }
                                SiteIcon(
                                    name = "chevron-down",
                                    tint = BrandInk,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .rotate(toolsChevron),
                                )
                            }
                            AnimatedVisibility(
                                visible = toolsExpanded,
                                enter = expandVertically(spring(stiffness = 260f)) + fadeIn(tween(180)),
                                exit = shrinkVertically() + fadeOut(tween(140)),
                            ) {
                                Column(
                                    modifier = Modifier.padding(top = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    SettingsDivider()
                                    if (Build.VERSION.SDK_INT >= 34) {
                                        AlarmPermissionRow("Schermata della sveglia", fullScreen) {
                                            openSettings(
                                                Intent(
                                                    Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                                                    Uri.parse("package:${context.packageName}"),
                                                ),
                                            )
                                        }
                                        Text(
                                            text = "Mostra la sveglia a schermo bloccato.",
                                            color = TextSecondary,
                                            fontSize = 11.sp,
                                            lineHeight = 16.sp,
                                        )
                                    }
                                    AlarmPermissionRow("Sveglie esatte", exact) {
                                        permissionWizardActive = true
                                        advancePermissionWizard()
                                    }
                                    AlarmPermissionRow("Notifiche delle sveglie", notifications) {
                                        ShiftAlarmService.ensureChannel(context)
                                        openSettings(
                                            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                                .putExtra(Settings.EXTRA_CHANNEL_ID, ShiftAlarmReceiver.CHANNEL_ID),
                                        )
                                    }
                                    SettingsDivider()
                                    Text(
                                        text = "Volume sveglie: $alarmVolume/${audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)}",
                                        color = if (alarmVolume == 0) Color(palette.danger.ink) else TextSecondary,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        CloudButton(
                                            label = "Controlla audio",
                                            icon = "bell",
                                            onClick = { openSettings(Intent(Settings.ACTION_SOUND_SETTINGS)) },
                                            modifier = Modifier.weight(1f),
                                            secondary = true,
                                        )
                                        CloudButton(
                                            label = "Attività in background",
                                            icon = "smartphone",
                                            onClick = {
                                                openSettings(
                                                    Intent(
                                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                        Uri.parse("package:${context.packageName}"),
                                                    ),
                                                )
                                            },
                                            modifier = Modifier.weight(1f),
                                            secondary = true,
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        CloudButton(
                                            label = "Prova tra 10 s",
                                            icon = "timer",
                                            onClick = {
                                                if (corePermissionsReady(readAlarmPermissionSnapshot())) {
                                                    val ok = ShiftAlarmScheduler.scheduleTestAlarm(context)
                                                    pendingTest = ok
                                                    if (ok) {
                                                        bellJob = scope.triggerAlarmMotion(bellMotion, bellJob, 620)
                                                    }
                                                    report(
                                                        if (ok) "Prova programmata tra 10 secondi. Puoi spegnere lo schermo." else "Prova non programmata: controlla le autorizzazioni",
                                                        if (ok) PopupType.SUCCESS else PopupType.ERROR,
                                                    )
                                                } else {
                                                    permissionWizardActive = true
                                                    advancePermissionWizard(forTest = true)
                                                }
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (pendingTest || ringing) {
                                            CloudButton(
                                                label = "Ferma",
                                                icon = "x",
                                                onClick = {
                                                    ShiftAlarmScheduler.cancelTestAlarm(context)
                                                    pendingTest = false
                                                    report("Prova fermata")
                                                },
                                                destructive = true,
                                                modifier = Modifier.weight(0.65f),
                                            )
                                        }
                                    }
                                    Text(
                                        text = "Prova: 20 s · Sveglia: 2 min",
                                        color = TextSecondary,
                                        fontSize = 11.sp,
                                        lineHeight = 16.sp,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        AnimatedStatusPopup(feedback, feedbackType, { feedback = null })
    }
}

private fun CoroutineScope.triggerAlarmMotion(
    motion: Animatable<Float, *>,
    previous: Job?,
    durationMillis: Int = 560,
): Job {
    previous?.cancel()
    return launch {
        motion.snapTo(0f)
        motion.animateTo(1f, tween(durationMillis = durationMillis, easing = FastOutSlowInEasing))
        motion.snapTo(0f)
    }
}

private fun normalizeAlarmTime(raw: String?, fallback: String): String {
    val trimmed = raw?.trim().orEmpty()
    val parsed = runCatching { LocalTime.parse(trimmed) }.getOrNull()
        ?: runCatching { LocalTime.parse(trimmed, DateTimeFormatter.ofPattern("H:mm")) }.getOrNull()
    return (parsed ?: LocalTime.parse(fallback)).format(DateTimeFormatter.ofPattern("HH:mm"))
}

@Composable
private fun AlarmStatusPill(
    text: String,
    fill: Color,
    ink: Color,
    icon: String? = null,
    progress: Float = 0f,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(fill)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (icon != null) {
            SiteIconMotion(
                name = icon,
                description = null,
                modifier = Modifier.size(12.dp),
                tint = ink,
            ) { progress }
        }
        Text(
            text = text,
            color = ink,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AlarmSettingsCard(
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        color = ObsidianSurface,
        shape = RoundedCornerShape(23.dp),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

@Composable
private fun AlarmPermissionRow(
    label: String,
    allowed: Boolean,
    onClick: () -> Unit,
) {
    val palette = currentTurniPalette
    val rowShape = RoundedCornerShape(14.dp)
    val scope = rememberCoroutineScope()
    val motion = remember { Animatable(0f) }
    var motionJob by remember { mutableStateOf<Job?>(null) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(ObsidianSurfaceContainer)
            .bouncyClickable {
                motionJob = scope.triggerAlarmMotion(motion, motionJob, 480)
                onClick()
            }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        NeutralIconBadge(
            icon = if (allowed) "check" else "settings",
            size = 30.dp,
            cornerRadius = 10.dp,
            iconSize = 15.dp,
            fill = if (allowed) ObsidianPrimarySubtle else Color(palette.warning.fill),
            tint = if (allowed) BrandInk else Color(palette.warning.ink),
            progress = motion.value,
        )
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Medium,
            color = TextPrimary,
        )
        if (allowed) {
            AlarmStatusPill(
                text = "Consentite",
                fill = ObsidianPrimarySubtle,
                ink = BrandInk,
            )
        } else {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(ObsidianSurface)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    text = "Consenti",
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = BrandInk,
                )
            }
        }
    }
}

@Composable
private fun NativeAlarmRule(
    title: String,
    definition: ShiftDefinition?,
    rule: ShiftAlarmRule,
    onCall: Boolean,
    onChange: ((ShiftAlarmRule) -> ShiftAlarmRule) -> Unit,
    onTimeSaved: (String) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val defaultTime = if (onCall) "20:00" else "05:00"
    val currentFixedTime = remember(rule.shiftDefId, rule.customTime) {
        normalizeAlarmTime(rule.customTime, defaultTime)
    }
    var expanded by remember(rule.shiftDefId) { mutableStateOf(false) }
    var showTimePicker by remember(rule.shiftDefId) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val iconMotion = remember { Animatable(0f) }
    var iconJob by remember { mutableStateOf<Job?>(null) }
    val clockMotion = remember { Animatable(0f) }
    var clockJob by remember { mutableStateOf<Job?>(null) }

    fun animateIcon() {
        iconJob = scope.triggerAlarmMotion(iconMotion, iconJob, 580)
    }

    LaunchedEffect(rule.isEnabled) {
        if (!rule.isEnabled) showTimePicker = false
    }

    val badgeAlpha by animateFloatAsState(
        targetValue = if (rule.isEnabled) 1f else 0.56f,
        animationSpec = tween(180),
        label = "alarmRuleBadgeAlpha",
    )
    val titleTint by animateColorAsState(
        targetValue = if (rule.isEnabled) TextPrimary else TextSecondary,
        animationSpec = tween(180),
        label = "alarmRuleTitleTint",
    )
    val chevronAngle by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "alarmRuleChevron",
    )

    AlarmSettingsCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .bouncyClickable(enabled = rule.isEnabled) {
                    expanded = !expanded
                    animateIcon()
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (onCall || definition == null) {
                PastelIconBadge(
                    pastel = ExpressivePastel.AMBER,
                    icon = "bell",
                    size = 42.dp,
                    iconSize = 20.dp,
                    progress = iconMotion.value,
                    modifier = Modifier.alpha(badgeAlpha),
                )
            } else {
                PastelBadge(
                    color = Color(definition.colorHex),
                    size = 42.dp,
                    cornerRadius = 13.dp,
                    definitionId = definition.id,
                    modifier = Modifier.alpha(badgeAlpha),
                ) { ink ->
                    Text(
                        text = definition.shortCode.ifBlank { definition.name.take(3) }.take(4),
                        color = ink,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .animateContentSize(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    ),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    color = titleTint,
                )
                Text(
                    text = if (onCall) {
                        "Alle $currentFixedTime · giorno precedente"
                    } else if (rule.customTime == null) {
                        "${rule.minutesBefore} min prima"
                    } else {
                        "Alle $currentFixedTime"
                    },
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = TextSecondary,
                )
            }
            AnimatedVisibility(
                visible = rule.isEnabled,
                enter = fadeIn(tween(150)) + scaleIn(tween(150)),
                exit = fadeOut(tween(120)) + scaleOut(tween(120)),
            ) {
                SiteIcon(
                    name = "chevron-down",
                    contentDescription = "Modifica orario",
                    tint = BrandInk,
                    modifier = Modifier
                        .size(18.dp)
                        .rotate(chevronAngle),
                )
            }
            TurniSwitch(
                checked = rule.isEnabled,
                onCheckedChange = { enabled ->
                    expanded = enabled
                    if (!enabled) showTimePicker = false
                    animateIcon()
                    onChange { it.copy(isEnabled = enabled) }
                },
            )
        }

        AnimatedVisibility(
            visible = rule.isEnabled && expanded,
            enter = expandVertically(spring(dampingRatio = 0.9f, stiffness = 260f)) + fadeIn(tween(180)),
            exit = shrinkVertically(spring(stiffness = 280f)) + fadeOut(tween(140)),
        ) {
            Column(
                modifier = Modifier.padding(top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SettingsDivider()
                if (!onCall) {
                    SlidingSegmentBar(
                        items = listOf(
                            "Anticipo" to "timer",
                            "Orario fisso" to "clock",
                        ),
                        selectedIndex = if (rule.customTime == null) 0 else 1,
                        onSelect = { index ->
                            if (index == 0) {
                                showTimePicker = false
                                onChange { it.copy(customTime = null) }
                            } else {
                                onChange { existing ->
                                    existing.copy(customTime = normalizeAlarmTime(existing.customTime, defaultTime))
                                }
                            }
                            animateIcon()
                        },
                        height = 40.dp,
                    )
                }
                if (rule.customTime == null && !onCall) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(15, 30, 60, 90, 120).forEach { minutes ->
                            val selected = rule.minutesBefore == minutes
                            val chipShape = RoundedCornerShape(12.dp)
                            val chipFill by animateColorAsState(
                                targetValue = if (selected) ObsidianPrimary else ObsidianSurfaceContainer,
                                animationSpec = tween(180),
                                label = "alarmMinutesFill",
                            )
                            val chipInk by animateColorAsState(
                                targetValue = if (selected) OnBrand else TextSecondary,
                                animationSpec = tween(180),
                                label = "alarmMinutesInk",
                            )
                            val interactionSource = remember(minutes) { MutableInteractionSource() }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(chipShape)
                                    .background(chipFill)
                                    .clickable(
                                        interactionSource = interactionSource,
                                        indication = null,
                                    ) {
                                        try {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        } catch (_: Exception) {
                                        }
                                        animateIcon()
                                        onChange { it.copy(minutesBefore = minutes) }
                                    }
                                    .padding(vertical = 11.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "$minutes'",
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                    color = chipInk,
                                )
                            }
                        }
                    }
                } else {
                    val timePillShape = RoundedCornerShape(15.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(timePillShape)
                            .background(ObsidianSurfaceContainer)
                            .bouncyClickable {
                                clockJob = scope.triggerAlarmMotion(clockMotion, clockJob, 520)
                                showTimePicker = true
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        NeutralIconBadge(
                            icon = "clock",
                            size = 38.dp,
                            cornerRadius = 11.dp,
                            iconSize = 18.dp,
                            fill = ObsidianSurface,
                            tint = BrandInk,
                            progress = clockMotion.value,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = if (onCall) "Orario sveglia · giorno precedente" else "Orario fisso",
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = TextSecondary,
                            )
                            Text(
                                text = currentFixedTime,
                                fontSize = 18.sp,
                                lineHeight = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                            )
                        }
                        AlarmStatusPill(
                            text = "Modifica",
                            fill = ObsidianPrimarySubtle,
                            ink = BrandInk,
                        )
                        SiteIconMotion(
                            name = "chevron-right",
                            description = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(16.dp),
                        ) { clockMotion.value }
                    }
                }
            }
        }
    }

    if (showTimePicker && rule.isEnabled) {
        TurniTimePickerDialog(
            title = if (onCall) "Orario reperibilità" else "Sveglia · $title",
            initialTime = currentFixedTime,
            onDismiss = { showTimePicker = false },
            onConfirm = { chosen ->
                showTimePicker = false
                val normalized = normalizeAlarmTime(chosen, currentFixedTime)
                onChange { it.copy(customTime = normalized) }
                animateIcon()
                clockJob = scope.triggerAlarmMotion(clockMotion, clockJob, 520)
                onTimeSaved(normalized)
            },
        )
    }
}
