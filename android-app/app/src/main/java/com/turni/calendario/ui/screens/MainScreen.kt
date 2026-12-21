package com.turni.calendario.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.zIndex
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.turni.calendario.model.ShiftRotation
import com.turni.calendario.repository.LocalDatabaseStore
import com.turni.calendario.ui.components.TurniDock
import com.turni.calendario.ui.components.TurniNavRail
import com.turni.calendario.ui.theme.*
import kotlinx.coroutines.delay

sealed class NavItem(val route: String, val label: String, val icon: ImageVector) {
    object Calendario : NavItem("calendar", "Calendario", Icons.Default.CalendarMonth)
    object Report : NavItem("report", "Statistiche", Icons.Default.BarChart)
    object Turni : NavItem("turni", "Turni", Icons.Default.Schedule)
    object Altro : NavItem("altro", "Impostazioni", Icons.Default.Settings)
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
fun MainScreen() {
    var route by rememberSaveable { mutableStateOf("calendar") }
    val editMode = remember { mutableStateOf(false) }
    val editRequest = remember { mutableStateOf(0) }
    var subScreen by remember { mutableStateOf(false) }
    var rotation by remember { mutableStateOf<ShiftRotation?>(null) }
    var turniInitialTab by remember { mutableStateOf(0) }
    var turniTabKey by remember { mutableStateOf(0) }
    val savedScreens=rememberSaveableStateHolder()
    var reportVisited by remember { mutableStateOf(false) }
    if(route=="report")reportVisited=true
    LaunchedEffect(Unit){kotlinx.coroutines.delay(900);reportVisited=true}
    LaunchedEffect(com.turni.calendario.repository.ShiftRepository.selectedDateFromWidget) {
        if(com.turni.calendario.repository.ShiftRepository.selectedDateFromWidget!=null){route="calendar";subScreen=false}
    }
    LaunchedEffect(com.turni.calendario.widget.WidgetUpdateManager.openCalendarRequest) {
        if (com.turni.calendario.widget.WidgetUpdateManager.openCalendarRequest > 0) {
            route = "calendar"
            subScreen = false
            editMode.value = false
            editRequest.value = 0
        }
    }
    val layout = rememberTurniLayoutMetrics()
    val useNavRail = layout.isTabletLandscape
    BackHandler(route != "calendar" && !subScreen) { route = "calendar" }
    val destinationContent: @Composable BoxScope.() -> Unit = {
        AnimatedContent(if(route=="calendar"||route=="report")"primary" else route, transitionSpec = {
            // Destinations fill the same viewport: avoid remeasuring both trees on every slide frame.
            fadeIn(tween(220)) with fadeOut(tween(140)) using null
        }) { destination ->
            savedScreens.SaveableStateProvider(destination) {
            Box(Modifier.fillMaxSize().background(ObsidianBackground)) {
                when (destination) {
                    "primary", "calendar" -> Unit
                    "report" -> Unit // Report composition is retained outside the transition tree.
                    "turni" -> key(turniTabKey) {
                        TurniModelsScreen(onEditorActiveChanged = { subScreen = it },
                            initialTab = if (rotation != null) 2 else turniInitialTab, initialEditingRotation = rotation,
                            onClearInitialRotation = { rotation = null },
                            onDismiss = { route = "calendar"; subScreen = false })
                    }
                    else -> SettingsScreen(onSubScreenActiveChanged = { subScreen = it },
                        onNavigateToTurni = { rotation = it; route = "turni"; subScreen = false },
                        onDismiss = { route = "calendar"; subScreen = false })
                }
            }
            }
        }
        RetainedDestination(visible=route=="calendar") {
            savedScreens.SaveableStateProvider("retained-calendar") {
                CalendarDestination(active=route=="calendar",editRequest=editRequest,
                    toggleEditOnRequest=useNavRail,
                    onEditModeActiveChanged={editMode.value=it;if(!it)editRequest.value=0},onOpenSettings={route="altro"},
                    onNavigateToTurni={tab->turniInitialTab=tab;turniTabKey++;route="turni";subScreen=false;editMode.value=false;editRequest.value=0})
            }
        }
        if(reportVisited) {
            RetainedDestination(visible=route=="report") {
                ReportScreen(active=route=="report",onOpenSettings={route="altro"},onOpenDate={date->com.turni.calendario.repository.ShiftRepository.selectedDateFromWidget=date;route="calendar";subScreen=false})
            }
        }
        var loadWarning by remember { mutableStateOf(LocalDatabaseStore.loadError) }
        val autoRestore by LocalDatabaseStore.autoRestoreEvent.collectAsState()
        com.turni.calendario.ui.components.AnimatedStatusPopup(message=loadWarning,
            type=com.turni.calendario.ui.components.PopupType.ERROR,onDismiss={loadWarning=null},
            modifier=Modifier.align(Alignment.TopCenter))
        if (!useNavRail) {
            MainDockVisibility(visible = { (route == "calendar" || route == "report" || (route=="altro"&&!subScreen)) && !editMode.value },
                enter = slideInVertically(spring(.92f, 380f)) { it } + fadeIn(tween(220)),
                exit = slideOutVertically(spring(1f, 520f)) { it } + fadeOut(tween(160)),
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    TurniDock(calendarSelected = route == "calendar",primarySelected=route!="altro",
                        onCalendar = { route = "calendar"; subScreen = false },
                        onStatistics = { route = "report"; subScreen = false },
                        onEdit = {
                            // A tap during the dock's exit must open the visible calendar editor.
                            route = "calendar"; subScreen = false
                            editMode.value = true; editRequest.value++
                        },
                        onModels = { route = "turni"; subScreen = false },
                        modifier = Modifier.navigationBarsPadding().padding(bottom = 0.dp))
                }
            }
        }
        autoRestore?.let { event ->
            AutoRestoreBannerOverlay(
                shiftCount = event.shiftCount,
                onConsumed = { LocalDatabaseStore.consumeAutoRestoreEvent() },
            )
        }
    }
    if (useNavRail) {
        Row(Modifier.fillMaxSize().background(ObsidianBackground)) {
            AnimatedVisibility(
                visible = !subScreen,
                enter = slideInHorizontally(spring(.92f, 380f)) { -it } + fadeIn(tween(200)),
                exit = slideOutHorizontally(spring(1f, 480f)) { -it } + fadeOut(tween(160)),
            ) {
                TurniNavRail(
                    calendarSelected = route == "calendar",
                    statisticsSelected = route == "report",
                    editModeActive = route == "calendar" && editMode.value,
                    modelsSelected = route == "turni",
                    settingsSelected = route == "altro",
                    onCalendar = { route = "calendar"; subScreen = false },
                    onStatistics = { route = "report"; subScreen = false },
                    onEdit = {
                        if (route == "calendar") {
                            editRequest.value++
                        } else {
                            route = "calendar"
                            subScreen = false
                            editMode.value = true
                            editRequest.value++
                        }
                    },
                    onModels = { route = "turni"; subScreen = false },
                    onSettings = { route = "altro"; subScreen = false },
                )
            }
            Box(Modifier.weight(1f).fillMaxHeight(), content = destinationContent)
        }
    } else {
        Box(Modifier.fillMaxSize().background(ObsidianBackground), content = destinationContent)
    }
}

/** Smooth Material 3 Expressive overlay shown after an automatic local backup restore on startup. */
@Composable
private fun AutoRestoreBannerOverlay(
    shiftCount: Int,
    onConsumed: () -> Unit,
) {
    val palette = currentTurniPalette
    var showSuccess by remember(shiftCount) { mutableStateOf(false) }
    var visible by remember(shiftCount) { mutableStateOf(true) }

    LaunchedEffect(shiftCount) {
        delay(480L)
        showSuccess = true
        delay(1020L)
        visible = false
        delay(280L)
        onConsumed()
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(220)),
        exit = fadeOut(tween(240)),
        modifier = Modifier
            .fillMaxSize()
            .zIndex(20f),
    ) {
        val backdropColor = Color.Black.copy(alpha = if (TurniThemeState.dark) 0.48f else 0.28f)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(backdropColor),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = ObsidianSurface,
                tonalElevation = 6.dp,
                shadowElevation = 12.dp,
                modifier = Modifier
                    .padding(horizontal = 32.dp)
                    .widthIn(min = 240.dp, max = 320.dp)
                    .border(
                        width = 1.dp,
                        color = ObsidianBorderSubtle.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(26.dp),
                    ),
            ) {
                AnimatedContent(
                    targetState = showSuccess,
                    transitionSpec = {
                        (fadeIn(tween(240)) + scaleIn(tween(240), initialScale = 0.92f)) togetherWith
                            (fadeOut(tween(180)) + scaleOut(tween(180), targetScale = 0.92f))
                    },
                    label = "autoRestoreState",
                ) { completed ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (!completed) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(34.dp),
                                strokeWidth = 3.dp,
                                color = ObsidianPrimary,
                                trackColor = ObsidianSurfaceContainer,
                            )
                            Text(
                                text = "Ripristino backup locale…",
                                fontSize = 15.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                textAlign = TextAlign.Center,
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(Color(palette.success.fill)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = Color(palette.success.ink),
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "Backup locale ripristinato",
                                    fontSize = 15.5.sp,
                                    lineHeight = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = if (shiftCount == 1) {
                                        "1 turno caricato automaticamente"
                                    } else {
                                        "$shiftCount turni caricati automaticamente"
                                    },
                                    fontSize = 12.5.sp,
                                    lineHeight = 17.sp,
                                    color = TextSecondary,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Editing state invalidates its destination and dock, never the root navigation tree. */
@Composable
private fun CalendarDestination(active:Boolean,editRequest:State<Int>,onEditModeActiveChanged:(Boolean)->Unit,onOpenSettings:()->Unit,onNavigateToTurni:(Int)->Unit,toggleEditOnRequest:Boolean=false){
    CalendarScreen(active=active,editRequest=editRequest.value,onEditModeActiveChanged=onEditModeActiveChanged,onOpenSettings=onOpenSettings,onNavigateToTurni=onNavigateToTurni,toggleEditOnRequest=toggleEditOnRequest)
}
@Composable
private fun MainDockVisibility(visible:()->Boolean,enter:EnterTransition,exit:ExitTransition,modifier:Modifier,content:@Composable AnimatedVisibilityScope.()->Unit){
    AnimatedVisibility(visible=visible(),enter=enter,exit=exit,modifier=modifier,content=content)
}

/** Retain state with a short arrival motion, without two full-screen alpha buffers. */
@Composable
private fun RetainedDestination(visible:Boolean,content:@Composable ()->Unit) {
    // Prepare the first visible frame during composition, not in a later effect.
    // A retained, inactive page must never flash its previous resting position.
    val arrival=remember(visible){Animatable(if(visible)1f else 0f)}
    LaunchedEffect(arrival){if(visible)arrival.animateTo(0f,tween(240,easing=androidx.compose.animation.core.FastOutSlowInEasing))}
    val hiddenSemantics=if(visible)Modifier else Modifier.clearAndSetSemantics{}
    Box(Modifier.fillMaxSize().then(hiddenSemantics).zIndex(if(visible)0f else -1f).graphicsLayer{translationY=arrival.value*14.dp.toPx();clip=true}.layout{measurable,constraints->
        val child=measurable.measure(constraints)
        layout(child.width,child.height){child.place(if(visible)0 else child.width*2,0)}
    }) { content() }
}
