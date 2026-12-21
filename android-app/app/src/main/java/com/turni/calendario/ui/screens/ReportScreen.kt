package com.turni.calendario.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import com.turni.calendario.ui.components.SiteIcon
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.turni.calendario.model.ShiftCategory
import com.turni.calendario.model.ShiftDefinition
import com.turni.calendario.model.WorkProfile
import com.turni.calendario.model.dayTagMetrics
import com.turni.calendario.repository.ShiftRepository
import com.turni.calendario.ui.components.bouncyClickable
import com.turni.calendario.ui.theme.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.*

private enum class ReportPeriodMode(val label: String) { MESE("Mese"), ANNO("Anno"), PERSONALIZZATO("Personalizzato") }
private typealias ReportProgress = Animatable<Float, AnimationVector1D>
private data class WorkReportSummary(
    val profile: WorkProfile, val metrics: List<ShiftMetric>, val hours: Float,
    val days: Int, val count: Int, val overtime: Float, val permission: Float,
    val travel: Int, val onCallDays: Int, val onCallCallouts: Int = 0, val onCallOvertime: Float = 0f,
    val availabilityCallouts: Int = 0, val availabilityOvertime: Float = 0f
)
private fun reportNumber(value: Float) = String.format(Locale.ITALIAN, "%.1f", value)
private fun hourLabel(value: Float) = reportNumber(value) + " h"
private val reportInk get() = TextPrimary
private val reportMuted get() = TextSecondary

@OptIn(ExperimentalAnimationApi::class)
@Composable
fun ReportScreen(
    active: Boolean = true,
    onOpenSettings: () -> Unit = {},
    onOpenDate: (LocalDate) -> Unit = {},
    onOpenTurni: (() -> Unit)? = null,
) {
    var mode by remember { mutableStateOf(ReportPeriodMode.MESE) }
    var month by remember { mutableStateOf(YearMonth.now()) }
    var year by remember { mutableStateOf(LocalDate.now().year) }
    var from by remember { mutableStateOf(LocalDate.now().withDayOfMonth(1)) }
    var until by remember { mutableStateOf(LocalDate.now()) }
    var picking by remember { mutableStateOf<Int?>(null) }
    var draftFrom by remember { mutableStateOf(from) }
    var draftUntil by remember { mutableStateOf(until) }
    var pickerField by remember { mutableStateOf(0) }
    var dateBottom by remember { mutableStateOf(150f) }
    var rootTop by remember { mutableStateOf(0f) }
    LaunchedEffect(active) { if(!active)picking=null }
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val layout = rememberTurniLayoutMetrics()
    val screenWidthDp = layout.screenWidthDp.dp
    val pickerWidth = minOf(280, layout.screenWidthDp - 32).dp
    val availableWidthDp = if (layout.isTabletLandscape) (layout.screenWidthDp - 88).coerceAtLeast(320).dp else screenWidthDp
    val constrainedContent = !layout.isTabletLandscape && (layout.isTablet || layout.isLandscapePhone)
    val contentWidthDp = if (constrainedContent) minOf(layout.screenWidthDp.toFloat(), 780f).dp else availableWidthDp
    val contentStartDp = ((availableWidthDp - contentWidthDp) / 2f).coerceAtLeast(0.dp)
    val leftPickerX = contentStartDp + if (layout.isTabletLandscape) 4.dp else if (layout.isCompactWidth) 12.dp else 16.dp
    val rightPickerX = (contentStartDp + contentWidthDp - pickerWidth - if (layout.isTabletLandscape) 22.dp else if (layout.isCompactWidth) 12.dp else 16.dp).coerceAtLeast(leftPickerX)
    val pickerX = remember { Animatable(leftPickerX, Dp.VectorConverter) }
    var wasPickingOpen by remember { mutableStateOf(false) }
    LaunchedEffect(picking, pickerField, rightPickerX) {
        val target = if (pickerField == 0) leftPickerX else rightPickerX
        if (picking != null) {
            if (!wasPickingOpen) {
                pickerX.snapTo(target)
            } else {
                pickerX.animateTo(target, spring(1f, 380f))
            }
            wasPickingOpen = true
        } else {
            wasPickingOpen = false
        }
    }
    val start = when (mode) { ReportPeriodMode.MESE -> month.atDay(1); ReportPeriodMode.ANNO -> LocalDate.of(year, 1, 1); else -> from }
    val end = when (mode) { ReportPeriodMode.MESE -> month.atEndOfMonth(); ReportPeriodMode.ANNO -> LocalDate.of(year, 12, 31); else -> until }
    // Observe actual collections, not their size: replacing a shift must refresh every metric.
    val activeProfileId = ShiftRepository.activeWorkProfileId
    val calendarSnapshot = ShiftRepository.calendarShifts.mapValues { it.value.toList() }
    val extrasByProfileSnapshot = ShiftRepository.dayExtraInfoByProfile.mapValues { it.value.toMap() }
    val extrasSnapshot = extrasByProfileSnapshot[activeProfileId].orEmpty()
    val reperibilitaByProfileSnapshot = ShiftRepository.reperibilitaByProfile.toMap()
    val reperibilitaConfig = reperibilitaByProfileSnapshot[activeProfileId] ?: ShiftRepository.reperibilitaConfigFor(activeProfileId)
    val definitions = ShiftRepository.shiftDefinitions.toList()
    val activeDefinitions = remember(definitions, activeProfileId) { definitions.filter { it.workProfileId == activeProfileId } }
    val dayTags = ShiftRepository.dayTagsFor(activeProfileId)
    val tagMetrics = remember(start, end, extrasSnapshot, dayTags) { dayTagMetrics(dayTags, extrasSnapshot, start, end) }
    val allRules = ShiftRepository.statisticsRules.toList()
    val rules = ShiftRepository.statisticsRulesFor(activeProfileId)
    val assignments = remember(start, end, calendarSnapshot, definitions, allRules, ShiftRepository.appPreferences, ShiftRepository.enabledHolidayIds) {
        val byId = definitions.associateBy { it.id }
        val rulesByProfile = definitions.map { it.workProfileId }.distinct().associateWith { ShiftRepository.statisticsRulesFor(it) }
        calendarSnapshot.filterKeys { !it.isBefore(start) && !it.isAfter(end) }.values.flatten().mapNotNull { assigned ->
            val profileId = byId[assigned.shiftDefId]?.workProfileId
            val profileRules = if (profileId != null) rulesByProfile[profileId] ?: emptyList() else rules
            ShiftRepository.statisticsEntry(assigned, byId, profileRules)
        }
    }
    val computedStats by key(start, end, allRules, calendarSnapshot, extrasByProfileSnapshot, definitions, ShiftRepository.appPreferences, ShiftRepository.enabledHolidayIds,
        reperibilitaByProfileSnapshot, reperibilitaConfig, ShiftRepository.rotations.toList(), ShiftRepository.activeRotationIdByProfile.toMap(), activeProfileId) {
        // A changed period gets its own loading state; never render the previous totals.
        produceState<com.turni.calendario.repository.ComprehensiveReportStats?>(null) {
        val snapshot=androidx.compose.runtime.snapshots.Snapshot.takeSnapshot()
        try {
            value=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                snapshot.enter{ShiftRepository.getComprehensiveReportStats(start,end)}
            }
        } finally {snapshot.dispose()}
        }
    }
    val stats=computedStats?:com.turni.calendario.repository.ComprehensiveReportStats(0,0f,0f,0,0,0,0,0,0,emptyMap())
    val metrics = remember(assignments, definitions) { reportMetrics(assignments,definitions) }
    val profiles = ShiftRepository.workProfiles.toList()
    val workSummaries = remember(start, end, assignments, definitions, metrics, profiles, extrasByProfileSnapshot, reperibilitaByProfileSnapshot) {
        val byId = definitions.associateBy { it.id }
        val byWork = assignments.mapNotNull { assigned -> byId[assigned.shiftDefId]?.let { assigned to it } }
            .groupBy { it.second.workProfileId }
        val metricsByWork = metrics.groupBy { it.definition.workProfileId }
        profiles.map { work ->
            val shifts = byWork[work.id].orEmpty()
            val workMetrics = metricsByWork[work.id].orEmpty()
            val permissionTotal = shifts.sumOf { (assigned, def) ->
                if (def.category == ShiftCategory.LAVORO && !def.isAllDay) {
                    val baseHours = def.copy(
                        startTime = assigned.customStartTime ?: def.startTime,
                        endTime = assigned.customEndTime ?: def.endTime,
                    ).durationHoursFloat
                    assigned.effectivePermissionHours().coerceIn(0f, baseHours).toDouble()
                } else 0.0
            }.toFloat()
            val profileExtrasInPeriod = extrasByProfileSnapshot[work.id].orEmpty()
                .filterKeys { !it.isBefore(start) && !it.isAfter(end) }
                .values
            val workCallouts = profileExtrasInPeriod.flatMap { it.onCallCallouts }
            val onCallCalloutsCount = workCallouts.size
            val onCallOvertimeTotal = workCallouts.sumOf {
                (if (it.overtimeHours.isFinite()) it.overtimeHours.coerceAtLeast(0f) else 0f).toDouble()
            }.toFloat()
            val workAvailabilityCallouts = profileExtrasInPeriod.flatMap { it.availabilityCallouts }
            val availabilityCalloutsCount = workAvailabilityCallouts.size
            val availabilityOvertimeTotal = workAvailabilityCallouts.sumOf {
                (if (it.overtimeHours.isFinite()) it.overtimeHours.coerceAtLeast(0f) else 0f).toDouble()
            }.toFloat()
            val totalCalloutOvertime = onCallOvertimeTotal + availabilityOvertimeTotal
            val onCallDaysCount = generateSequence(start) { it.plusDays(1) }
                .takeWhile { !it.isAfter(end) }
                .count { ShiftRepository.isOnCall(it, work.id) }
            WorkReportSummary(
                work,
                workMetrics,
                workMetrics.sumOf { it.hours.toDouble() }.toFloat() + totalCalloutOvertime,
                shifts.filter { it.second.category == ShiftCategory.LAVORO }.map { it.first.date }.distinct().size,
                shifts.size,
                shifts.sumOf { it.first.effectiveOvertimeHours().toDouble() }.toFloat() + totalCalloutOvertime,
                permissionTotal,
                shifts.count { it.first.isTrasferta },
                onCallDaysCount,
                onCallCalloutsCount,
                onCallOvertimeTotal,
                availabilityCalloutsCount,
                availabilityOvertimeTotal
            )
        }
    }
    // Reset atomically with activation/data, before anything can be drawn. Resetting
    // a retained clock in LaunchedEffect flashed completed charts for one frame.
    val progress = remember(mode, start, end, active, computedStats) { Animatable(if(active)0f else 1f) }
    LaunchedEffect(progress) {
        if(active&&computedStats!=null)progress.animateTo(1f,spring(dampingRatio=1f,stiffness=55f))
    }
    val periodKey = "$mode/$start/$end"
    val hasOnCallCard = stats.countReperibilita > 0 || stats.countOnCallCallouts > 0
    val hasAvailabilityCard = stats.countAvailabilityCallouts > 0
    val shapeKeys = metrics.map { "model:"+it.definition.id } +
        (if(hasOnCallCard) listOf("oncall") else emptyList()) +
        (if(hasAvailabilityCard) listOf("availability") else emptyList())
    val shapePlan = remember(shapeKeys) { reportShapePlan(shapeKeys) }
    val periodDays = (java.time.temporal.ChronoUnit.DAYS.between(start, end).toInt() + 1).coerceAtLeast(1)
    val gridCards: List<String> = buildList {
        metrics.forEachIndexed { idx, _ -> add("m:$idx") }
        if (hasOnCallCard) add("oncall")
        if (hasAvailabilityCard) add("availability")
    }
    val periodControlsContent: @Composable () -> Unit = {
        AnimatedVisibility(mode==ReportPeriodMode.PERSONALIZZATO,enter=expandVertically(spring())+fadeIn(),exit=shrinkVertically(spring())+fadeOut()) {
            Column(Modifier.padding(bottom=8.dp)) {
                Row(Modifier.fillMaxWidth().padding(top=12.dp).onGloballyPositioned { dateBottom=it.boundsInRoot().bottom-rootTop+6*density.density },horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    listOf(draftFrom,draftUntil).forEachIndexed { index,date ->
                        val iconMotion=remember { Animatable(0f) }
                        Column(Modifier.weight(1f)) {
                            Text(if(index==0) "Dal" else "Al",Modifier.padding(start=4.dp,bottom=5.dp),fontSize=11.sp,color=reportMuted)
                            Surface(shape=RoundedCornerShape(13.dp),color=if(picking==index) ObsidianSurfaceHigh else ObsidianSurface,modifier=Modifier.fillMaxWidth().bouncyClickable {
                                val wasClosed = picking == null
                                pickerField = index
                                val nextPicking = if (picking == index) null else index
                                if (wasClosed && nextPicking != null) {
                                    scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                                        pickerX.snapTo(if (index == 0) leftPickerX else rightPickerX)
                                    }
                                }
                                picking = nextPicking
                                scope.launch { iconMotion.snapTo(0f);iconMotion.animateTo(1f,tween(560));iconMotion.snapTo(0f) }
                            }) {
                                Row(Modifier.padding(horizontal=9.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically) {
                                    Text(date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")),Modifier.weight(1f),fontSize=12.sp,color=reportInk)
                                    SiteIcon("calendar-days",null,Modifier.size(14.dp),tint=reportInk,progress=iconMotion.value)
                                }
                            }
                        }
                    }
                }
                val hasPendingRange = draftFrom != from || draftUntil != until
                val applyContentColor = if (hasPendingRange) OnBrand else Color(currentTurniPalette.onPrimaryContainer)
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (hasPendingRange) ObsidianPrimary else ObsidianPrimaryContainer,
                    border = if (hasPendingRange) null else BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .bouncyClickable { from = draftFrom; until = draftUntil; picking = null }
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            SiteIcon("check", null, Modifier.size(16.dp), tint = applyContentColor)
                            Text(
                                "Applica periodo",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = applyContentColor
                            )
                        }
                    }
                }
            }
        }
        AnimatedVisibility(mode!=ReportPeriodMode.PERSONALIZZATO) {
            Row(Modifier.fillMaxWidth().padding(top=12.dp,bottom=8.dp).height(50.dp),verticalAlignment=Alignment.CenterVertically) {
                ReportIconButton("chevron-left","Periodo precedente") { if(mode==ReportPeriodMode.ANNO)year-- else month=month.minusMonths(1) }
                Crossfade(if(mode==ReportPeriodMode.ANNO) "$year" else month.month.getDisplayName(TextStyle.FULL,Locale.ITALIAN).replaceFirstChar { it.titlecase(Locale.ITALIAN) },Modifier.weight(1f),tween(420)) { title ->
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically) {
                        Text(title,fontSize=18.sp,fontWeight=FontWeight.Bold,color=reportInk)
                        if(mode==ReportPeriodMode.MESE)Text("${month.year}",Modifier.padding(start=8.dp),fontSize=11.sp,color=reportMuted)
                    }
                }
                ReportIconButton("chevron-right","Periodo successivo") { if(mode==ReportPeriodMode.ANNO)year++ else month=month.plusMonths(1) }
            }
        }
    }
    val heroCardContent: @Composable () -> Unit = {
        ReportHero(
            hours = stats.totalHours,
            days = stats.workedDays,
            assignments = assignments.size,
            overtime = stats.totalOvertimeHours,
            permission = stats.totalPermissionHours,
            metrics = metrics,
            periodDays = periodDays,
            animation = progress,
            active = active,
            ready = computedStats != null,
            periodKey = periodKey,
            onCallCallouts = stats.countOnCallCallouts,
            onCallOvertime = stats.onCallOvertimeHours,
            availabilityCallouts = stats.countAvailabilityCallouts,
            availabilityOvertime = stats.availabilityOvertimeHours
        )
    }
    val metricRowContent: @Composable (List<String>, Int, Int) -> Unit = { row, rowIndex, metricsPerRow ->
        Row(Modifier.fillMaxWidth().padding(bottom=6.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            row.forEachIndexed { column, cardKey ->
                val globalIndex = rowIndex * metricsPerRow + column
                val shape = shapePlan.getOrElse(globalIndex) { shapePlan.last() }
                when {
                    cardKey.startsWith("m:") -> {
                        val metric = metrics[cardKey.removePrefix("m:").toInt()]
                        key(metric.definition.id) {
                            ReportMetric(
                                metric.definition.name,
                                metric.definition.color,
                                metric.count,
                                metric.hours,
                                metric.definition.isAllDay && metric.hours == 0f,
                                shape,
                                globalIndex,
                                progress,
                                Modifier.weight(1f),
                                definitionId = metric.definition.id,
                            )
                        }
                    }
                    cardKey == "oncall" -> {
                        key("oncall") {
                            ReportMetric(
                                "Reperibilità",
                                ColorReperibilita,
                                stats.countReperibilita,
                                0f,
                                false,
                                shape,
                                globalIndex,
                                progress,
                                Modifier.weight(1f),
                                onCall = true,
                                onCallCallouts = stats.countOnCallCallouts,
                            )
                        }
                    }
                    cardKey == "availability" -> {
                        key("availability") {
                            ReportMetric(
                                "Disponibilità",
                                Color(currentTurniPalette.success.ink),
                                stats.countAvailabilityCallouts,
                                stats.availabilityOvertimeHours,
                                false,
                                shape,
                                globalIndex,
                                progress,
                                Modifier.weight(1f),
                                availability = true,
                                availabilityOvertime = stats.availabilityOvertimeHours,
                            )
                        }
                    }
                }
            }
            repeat(metricsPerRow - row.size) {
                Spacer(Modifier.weight(1f))
            }
        }
    }
    val emptyModelsCard: @Composable () -> Unit = {
        Surface(shape = RoundedCornerShape(20.dp), color = ObsidianSurface, modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(ObsidianPrimaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    SiteIcon("layers", null, Modifier.size(21.dp), tint = BrandInk)
                }
                Text(
                    text = "Nessun modello di turno configurato",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = reportInk,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "Crea i tuoi primi modelli di turno per \"${ShiftRepository.activeWorkProfile.name}\" nella scheda Turni e inizia a registrarli nel calendario per vedere le statistiche.",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = reportMuted,
                    textAlign = TextAlign.Center,
                )
                if (onOpenTurni != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ObsidianPrimary,
                        modifier = Modifier.padding(top = 4.dp).bouncyClickable(onClick = onOpenTurni),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SiteIcon("plus", null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onPrimary)
                            Text(
                                text = "Crea modelli di turno",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                }
            }
        }
    }
    val emptyPeriodCard: @Composable () -> Unit = {
        Surface(shape=RoundedCornerShape(18.dp),color=ObsidianSurface,modifier=Modifier.fillMaxWidth()) {
            Text("Nessun turno nel periodo selezionato",Modifier.fillMaxWidth().padding(20.dp),fontSize=12.sp,color=reportMuted,textAlign=TextAlign.Center)
        }
    }
    val workHeadingCard: @Composable () -> Unit = {
        Surface(shape=RoundedCornerShape(topStart=24.dp,topEnd=24.dp),color=ObsidianSurface,modifier=Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(start=14.dp,end=14.dp,top=16.dp,bottom=6.dp),verticalAlignment=Alignment.CenterVertically) {
                Text("Per lavoro",Modifier.weight(1f),fontSize=16.sp,fontWeight=FontWeight.Bold,color=reportInk)
                Text("${profiles.size} profili",fontSize=10.sp,color=reportMuted)
            }
        }
    }
    Box(Modifier.fillMaxSize().background(ObsidianBackground).onGloballyPositioned { rootTop=it.boundsInRoot().top }) {
    if (layout.isTabletLandscape) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(start = 4.dp, end = 22.dp, top = 8.dp, bottom = 14.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 8.dp).heightIn(min = 44.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text("Statistiche", Modifier.weight(1f).padding(start = 4.dp), color = reportInk, fontSize = 23.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.6).sp)
                Box(Modifier.widthIn(max = 360.dp).fillMaxWidth()) {
                    ReportSegments(mode) { mode = it; picking = null }
                }
                Surface(shape = RoundedCornerShape(14.dp), color = ObsidianSurface, modifier = Modifier.size(40.dp)) {
                    Box(Modifier.bouncyClickable(onClick = onOpenSettings), contentAlignment = Alignment.Center) {
                        SiteIcon("settings", "Impostazioni", Modifier.size(21.dp), tint = reportInk)
                    }
                }
            }
            periodControlsContent()
            Row(
                Modifier.weight(1f).fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Column(
                    Modifier
                        .weight(0.43f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                ) {
                    heroCardContent()
                    if (profiles.size > 1) {
                        Text(
                            "I giorni lavorati del resoconto sono date uniche, anche con più lavori nello stesso giorno.",
                            Modifier.padding(horizontal = 5.dp, vertical = 10.dp),
                            fontSize = 11.sp, lineHeight = 18.sp, color = reportMuted,
                        )
                    } else {
                        Spacer(Modifier.height(14.dp))
                    }
                    workHeadingCard()
                    workSummaries.forEachIndexed { index, summary ->
                        ReportWorkSection(summary, index, workSummaries.lastIndex, ShiftRepository.activeWorkProfileId, progress)
                    }
                    Spacer(Modifier.height(16.dp))
                }
                val metricsPerRow = when {
                    density.fontScale > 1.3f -> 1
                    gridCards.size >= 5 -> 3
                    else -> 2
                }
                val metricRows = gridCards.chunked(metricsPerRow)
                LazyColumn(Modifier.weight(0.57f).fillMaxHeight()) {
                    items(metricRows.size, key = { "tablet-metrics:$periodKey:$it" }) { rowIndex ->
                        metricRowContent(metricRows[rowIndex], rowIndex, metricsPerRow)
                    }
                    if (activeDefinitions.isEmpty() && metrics.isEmpty() && !hasOnCallCard && !hasAvailabilityCard) {
                        item("tablet-empty-models") { emptyModelsCard() }
                    } else if (metrics.isEmpty() && !hasOnCallCard && !hasAvailabilityCard) {
                        item("tablet-empty") { emptyPeriodCard() }
                    }
                    if (dayTags.isNotEmpty()) dayTagReport(tagMetrics, periodKey, onOpenDate)
                    item("tablet-bottom") { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    } else {
    LazyColumn(
        Modifier
            .align(Alignment.TopCenter)
            .then(if (constrainedContent) Modifier.widthIn(max = 780.dp) else Modifier)
            .fillMaxWidth()
            .fillMaxHeight()
            .statusBarsPadding()
            .padding(horizontal = if (layout.isCompactWidth) 12.dp else 16.dp)
    ) {
        item("period-controls") {
        Column {
        Row(Modifier.fillMaxWidth().padding(top=8.dp,bottom=14.dp).heightIn(min=44.dp),verticalAlignment=Alignment.CenterVertically) {
            Text("Statistiche",Modifier.weight(1f).padding(start=4.dp),color=reportInk,fontSize=23.sp,fontWeight=FontWeight.Bold,letterSpacing=(-.6).sp)
            Surface(shape=RoundedCornerShape(14.dp),color=ObsidianSurface,modifier=Modifier.size(40.dp)) {
                Box(Modifier.bouncyClickable(onClick=onOpenSettings),contentAlignment=Alignment.Center) { SiteIcon("settings","Impostazioni",Modifier.size(21.dp),tint=reportInk) }
            }
        }
        ReportSegments(mode) { mode=it; picking=null }
        periodControlsContent()
        }
        }
        item("hero:$periodKey") { heroCardContent() }
        item("hero-gap") { Spacer(Modifier.height(12.dp)) }
        val metricsPerRow = when {
            density.fontScale > 1.3f -> 1
            layout.screenWidthDp >= 840 -> 4
            layout.screenWidthDp >= 600 -> 3
            else -> 2
        }
        val metricRows = gridCards.chunked(metricsPerRow)
        items(metricRows.size, key = { "metrics:$periodKey:$it" }) { rowIndex ->
            metricRowContent(metricRows[rowIndex], rowIndex, metricsPerRow)
        }
        if (activeDefinitions.isEmpty() && metrics.isEmpty() && !hasOnCallCard && !hasAvailabilityCard) item("empty-models") {
            emptyModelsCard()
        } else if (metrics.isEmpty() && !hasOnCallCard && !hasAvailabilityCard) item("empty") {
            emptyPeriodCard()
        }
        if(profiles.size>1) item("work-note") {
            Text("I giorni lavorati del resoconto sono date uniche, anche con più lavori nello stesso giorno.",
                Modifier.padding(horizontal=5.dp,vertical=10.dp),fontSize=11.sp,lineHeight=18.sp,color=reportMuted)
        }
        item("work-heading") {
            Spacer(Modifier.height(4.dp))
            workHeadingCard()
        }
        itemsIndexed(workSummaries,key={_,summary -> "work:${summary.profile.id}"}) { index,summary ->
            ReportWorkSection(summary,index,workSummaries.lastIndex,ShiftRepository.activeWorkProfileId,progress)
        }
        if(dayTags.isNotEmpty())dayTagReport(tagMetrics,periodKey,onOpenDate)
        item("dock-clearance") { Spacer(Modifier.height(if (layout.isLandscapePhone) 98.dp else 118.dp)) }
    }
    }
    AnimatedVisibility(picking!=null,modifier=Modifier.zIndex(10f).offset { IntOffset(pickerX.value.roundToPx(),dateBottom.roundToInt()) }.width(pickerWidth),
        enter=fadeIn(tween(260))+scaleIn(tween(420,easing=CubicBezierEasing(.16f,1f,.3f,1f)),initialScale=.32f,transformOrigin=TransformOrigin(if(pickerField==0).25f else .75f,0f))+slideInVertically(tween(380)){ -it/6 },
        exit=fadeOut(tween(170))+scaleOut(tween(240,easing=FastOutSlowInEasing),targetScale=.35f,transformOrigin=TransformOrigin(if(pickerField==0).25f else .75f,0f))) {
        ReportDatePicker(if(pickerField==0)draftFrom else draftUntil,{picking=null}) { date -> if(pickerField==0){draftFrom=date;if(draftUntil<date)draftUntil=date}else{draftUntil=date;if(draftFrom>date)draftFrom=date};picking=null }
    }
    }
}

@Composable
private fun ReportIconButton(icon:String,label:String,onClick:()->Unit) {
    val motion=remember{Animatable(0f)};val scope=rememberCoroutineScope()
    Box(Modifier.size(40.dp).bouncyClickable { onClick();scope.launch { motion.snapTo(0f);motion.animateTo(1f,tween(460));motion.snapTo(0f) } },contentAlignment=Alignment.Center) {
        SiteIcon(icon,label,Modifier.size(20.dp).graphicsLayer { scaleX=1f+.10f*sin(motion.value*PI).toFloat();scaleY=scaleX },tint=reportInk,progress=motion.value)
    }
}
@Composable
private fun ReportWorkTotal(value:Float,label:String,animation:ReportProgress,modifier:Modifier,decimal:Boolean=false,suffix:String="") {
    Column(modifier) {
        Row(verticalAlignment=Alignment.Bottom) {
            ReportAnimatedValue(value,animation,decimal,fontSize=20.sp,fontWeight=FontWeight.Bold)
            if(suffix.isNotEmpty())Text(suffix,fontSize=10.sp,color=reportMuted)
        }
        Text(label,Modifier.padding(top=3.dp),fontSize=11.sp,color=reportMuted)
    }
}

/** Draw-only count-up; final text reserves stable space and supplies accessible semantics. */
@Composable
private fun ReportAnimatedValue(value:Float,animation:ReportProgress,decimal:Boolean=false,suffix:String="",
    modifier:Modifier=Modifier,fontSize:TextUnit,color:Color=reportInk,fontWeight:FontWeight?=null,
    lineHeight:TextUnit=TextUnit.Unspecified,letterSpacing:TextUnit=TextUnit.Unspecified) {
    val finalLabel=remember(value,decimal,suffix){(if(decimal)reportNumber(value)else value.roundToInt().toString())+suffix}
    val labels=remember(decimal,suffix){ReportCountLabel(decimal,suffix)}
    val density=LocalDensity.current
    val paint=remember(fontSize,color,fontWeight,letterSpacing,density){android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply{
        textSize=with(density){fontSize.toPx()};this.color=color.toArgb()
        typeface=android.graphics.Typeface.create("sans-serif",if((fontWeight?:FontWeight.Normal).weight>=600)android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        textAlign=android.graphics.Paint.Align.CENTER
        if(letterSpacing!=TextUnit.Unspecified)this.letterSpacing=letterSpacing.value/fontSize.value
    }}
    Box(modifier.semantics{text=AnnotatedString(finalLabel)}){
        Text(finalLabel,Modifier.clearAndSetSemantics{}.graphicsLayer{alpha=0f},fontSize=fontSize,color=color,fontWeight=fontWeight,lineHeight=lineHeight,letterSpacing=letterSpacing)
        Canvas(Modifier.matchParentSize()){
            val step=(value*animation.value*(if(decimal)10f else 1f)).roundToInt()
            val label=labels.at(step)
            drawContext.canvas.nativeCanvas.drawText(label,size.width/2f,size.height/2f-(paint.ascent()+paint.descent())/2f,paint)
        }
    }
}

@Composable
private fun ReportWorkSection(summary:WorkReportSummary,index:Int,lastIndex:Int,activeWorkId:String,animation:ReportProgress) {
    val work=summary.profile
    Surface(shape=RoundedCornerShape(bottomStart=if(index==lastIndex)24.dp else 0.dp,bottomEnd=if(index==lastIndex)24.dp else 0.dp),
        color=ObsidianSurface,modifier=Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start=14.dp,end=14.dp,bottom=if(index==lastIndex)16.dp else 0.dp)) {
            if(index>0)Divider(Modifier.padding(top=16.dp),color=ObsidianBorderSubtle)
            Row(Modifier.padding(top=12.dp,bottom=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                Box(Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(ObsidianSurfaceHigh),contentAlignment=Alignment.Center) {
                    SiteIcon(work.iconKey.takeIf { it.isNotBlank() } ?: "briefcase-business",null,Modifier.size(18.dp),tint=BrandInk)
                }
                Column {
                    Text(work.name,fontSize=14.sp,fontWeight=FontWeight.SemiBold,color=reportInk)
                    if(work.id==activeWorkId)Text("Calendario in uso",fontSize=11.sp,color=reportMuted)
                }
            }
            Row(Modifier.fillMaxWidth().padding(bottom=11.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                ReportWorkTotal(summary.hours,"Ore lavorate",animation,Modifier.weight(1.3f),true," h")
                ReportWorkTotal(summary.days.toFloat(),"Giorni",animation,Modifier.weight(1f))
                ReportWorkTotal(summary.count.toFloat(),"Turni",animation,Modifier.weight(1f))
            }
            Column(Modifier.padding(top=10.dp,bottom=14.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
                val dark = TurniThemeState.dark
                val cardSurface = ObsidianSurface
                val hairlineColor = Color(currentTurniPalette.outline).copy(alpha = 0.28f)
                summary.metrics.forEach { metric -> Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    val swatchColor = shiftDisplayColor(metric.definition.color, dark, metric.definition.id)
                    val swatchShape = RoundedCornerShape(3.dp)
                    Box(
                        Modifier
                            .size(9.dp)
                            .clip(swatchShape)
                            .background(swatchColor)
                            .then(if (contrastRatio(cardSurface, swatchColor) < 1.35f) Modifier.border(0.6.dp, hairlineColor, swatchShape) else Modifier)
                    )
                    Text(metric.definition.name,Modifier.weight(1f),fontSize=11.sp,color=reportInk)
                    Text("${metric.count}",fontSize=11.sp,fontWeight=FontWeight.SemiBold,color=reportInk)
                    Text(if(metric.definition.isAllDay && metric.hours==0f) "—" else hourLabel(metric.hours),Modifier.width(48.dp),fontSize=11.sp,color=reportMuted,textAlign=TextAlign.End)
                } }
            }
            if (summary.overtime > 0f) {
                val breakdown = buildList {
                    if (summary.onCallOvertime > 0f) add("${hourLabel(summary.onCallOvertime)} rep.")
                    if (summary.availabilityOvertime > 0f) add("${hourLabel(summary.availabilityOvertime)} disp.")
                }
                val totalCalloutOt = summary.onCallOvertime + summary.availabilityOvertime
                val overtimeText = when {
                    breakdown.isNotEmpty() && totalCalloutOt < summary.overtime ->
                        "${hourLabel(summary.overtime)} (di cui ${breakdown.joinToString(", ")})"
                    breakdown.size == 1 && summary.onCallOvertime > 0f ->
                        "${hourLabel(summary.overtime)} (da reperibilità)"
                    breakdown.size == 1 && summary.availabilityOvertime > 0f ->
                        "${hourLabel(summary.overtime)} (da disponibilità)"
                    breakdown.isNotEmpty() ->
                        "${hourLabel(summary.overtime)} (${breakdown.joinToString(", ")})"
                    else -> hourLabel(summary.overtime)
                }
                ReportWorkExtra("Straordinari", overtimeText)
            }
            if (summary.permission > 0f) ReportWorkExtra("Permessi", "−" + hourLabel(summary.permission))
            if (summary.travel > 0) ReportWorkExtra("Trasferte", "${summary.travel}")
            if (summary.onCallDays > 0) ReportWorkExtra("Reperibilità", "${summary.onCallDays} giorni")
            if (summary.onCallCallouts > 0) {
                val calloutText = if (summary.onCallOvertime > 0f) {
                    "${summary.onCallCallouts} · +${hourLabel(summary.onCallOvertime)}"
                } else {
                    "${summary.onCallCallouts} · 0 h straord."
                }
                ReportWorkExtra("Chiamate reperibilità", calloutText)
            }
            if (summary.availabilityCallouts > 0) {
                val availText = if (summary.availabilityOvertime > 0f) {
                    "${summary.availabilityCallouts} · +${hourLabel(summary.availabilityOvertime)}"
                } else {
                    "${summary.availabilityCallouts} · 0 h straord."
                }
                ReportWorkExtra("Chiamate disponibilità", availText)
            }
            if (summary.count == 0 && summary.onCallCallouts == 0 && summary.availabilityCallouts == 0) Text("Nessun turno nel periodo", Modifier.padding(vertical = 10.dp), fontSize = 10.sp, color = reportMuted)
        }
    }
}
@Composable
private fun ReportWorkExtra(label:String,value:String) { Row(Modifier.fillMaxWidth().padding(bottom=6.dp)) { Text(label,Modifier.weight(1f),fontSize=11.sp,color=reportMuted);Text(value,fontSize=11.sp,fontWeight=FontWeight.SemiBold,color=reportInk) } }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReportHero(
    hours: Float,
    days: Int,
    assignments: Int,
    overtime: Float,
    permission: Float,
    metrics: List<ShiftMetric>,
    periodDays: Int,
    animation: ReportProgress,
    active: Boolean = true,
    ready: Boolean = true,
    periodKey: String = "",
    onCallCallouts: Int = 0,
    onCallOvertime: Float = 0f,
    availabilityCallouts: Int = 0,
    availabilityOvertime: Float = 0f
) {
    val dark = TurniThemeState.dark
    val palette = currentTurniPalette
    val density = LocalDensity.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val largeText = density.fontScale > 1.3f
    val fill = Color(palette.surface)
    val titleInk = TextPrimary
    val mutedInk = TextSecondary
    val trackFillColor = ObsidianSurfaceContainer.copy(alpha = if (dark) 0.56f else 0.72f)
    val trackBorderColor = ObsidianBorderSubtle.copy(alpha = 0.42f)
    val hairlineColor = Color(palette.outline).copy(alpha = 0.34f)
    val otherColor = remember(palette, dark) {
        lerp(Color(palette.surfaceHighest), Color(palette.outline), if (dark) 0.48f else 0.42f)
    }
    val slices = remember(metrics, periodDays) { reportGroupedDistribution(metrics, periodDays) }
    val pigments = remember(slices, dark, otherColor) {
        slices.map { slice ->
            if (slice.isOther || slice.definition == null) otherColor
            else shiftDisplayColor(slice.definition.color, dark, slice.definition.id)
        }
    }
    val totalCount = remember(slices) {
        slices.sumOf { it.count }.coerceAtLeast(1)
    }
    var focusedSliceId by remember(slices) { mutableStateOf<String?>(null) }
    val selectedSliceIndex = remember(slices, focusedSliceId) {
        focusedSliceId?.let { id -> slices.indexOfFirst { it.id == id }.takeIf { it >= 0 } }
    }
    val segmentAlphas: List<State<Float>> = slices.mapIndexed { index, slice ->
        key(slice.id) {
            val target = if (selectedSliceIndex == null || selectedSliceIndex == index) 1f else 0.30f
            animateFloatAsState(
                targetValue = target,
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                label = "reportSliceAlpha"
            )
        }
    }
    val segmentLifts: List<State<Float>> = slices.mapIndexed { index, slice ->
        key(slice.id) {
            val target = if (selectedSliceIndex == index) 3.5f else 0f
            animateFloatAsState(
                targetValue = target,
                animationSpec = spring(dampingRatio = 0.62f, stiffness = 420f),
                label = "reportSliceLift"
            )
        }
    }

    // Normalized 190 x 190 corner-arc geometry centered at (132, 36), mid-radius 100.
    // Top border (y = 0) -> 201.10 deg; right border (x = 190) -> 54.55 deg.
    // Sweeps CCW in screen coords (decreasing angle) with 20 deg bleed on each side.
    val arcCx = 132f
    val arcCy = 36f
    val arcInnerR = 89f
    val arcOuterR = 111f
    val arcMidR = 100f
    val leadingDeg = 20f
    val visibleDeg = 146.55f
    val trailingDeg = 20f
    val arcStartAngle = 201.10f + leadingDeg // 221.10 deg
    val totalArcDeg = leadingDeg + visibleDeg + trailingDeg // 186.55 deg

    val boundaries = remember(slices) {
        reportRingBoundaries(slices.map { it.count }, leadingDeg, visibleDeg, trailingDeg)
    }
    val arcRevealAnim = remember(periodKey, slices, active) {
        Animatable(if (active) 0f else 1f)
    }
    LaunchedEffect(arcRevealAnim, active, ready) {
        if (active && ready) {
            delay(75L)
            arcRevealAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 840, easing = CubicBezierEasing(0.20f, 0.92f, 0.30f, 1.0f))
            )
        }
    }

    val trackPath = remember {
        Path().also {
            buildRoundedAnnularSectorPath(
                path = it,
                cx = arcCx,
                cy = arcCy,
                innerR = arcInnerR - 2.5f,
                outerR = arcOuterR + 2.5f,
                startDeg = arcStartAngle,
                endDeg = arcStartAngle - totalArcDeg,
                baseCornerR = 0f
            )
        }
    }
    val pillPathBuffer = remember { Path() }

    val selectedOtherSlice = remember(slices, focusedSliceId) {
        slices.firstOrNull { it.isOther && it.id == focusedSliceId }
    }
    var lastOtherSlice by remember { mutableStateOf<ReportDistributionSlice?>(null) }
    if (selectedOtherSlice != null) lastOtherSlice = selectedOtherSlice
    val layout = rememberTurniLayoutMetrics()
    val tightHero = layout.isCompactWidth
    val compactHero = screenWidthDp < 400
    val arcScale = when {
        tightHero -> 0.78f
        compactHero -> 0.84f
        else -> 0.94f
    }
    val kpiEndClearance = when {
        tightHero -> 114.dp
        compactHero -> 128.dp
        else -> 156.dp
    }
    val specularAlpha = if (dark) 0.16f else 0.0f
    val sheenMix = if (dark) 0.10f else 0.14f
    val pillBrushes = remember(pigments, boundaries, sheenMix) {
        val degToRad = (PI / 180.0).toFloat()
        boundaries.mapIndexed { index, boundary ->
            val midDist = (boundary.startDistance + boundary.endDistance) * 0.5f
            val midAngleRad = (arcStartAngle - midDist) * degToRad
            val cosM = cos(midAngleRad)
            val sinM = sin(midAngleRad)
            val baseColor = pigments[index]
            val highlightColor = lerp(baseColor, Color.White, sheenMix)
            Brush.linearGradient(
                colors = listOf(highlightColor, baseColor),
                start = Offset(arcCx + arcOuterR * cosM, arcCy + arcOuterR * sinM),
                end = Offset(arcCx + arcInnerR * cosM, arcCy + arcInnerR * sinM)
            )
        }
    }
    val specularStroke = remember(arcScale, density.density) { Stroke(width = 1f / arcScale) }
    val trackStroke = remember(arcScale) { Stroke(width = 0.85f / arcScale) }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = fill,
        border = BorderStroke(1.dp, ObsidianBorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = (animation.value * 1.7f).coerceIn(0f, 1f)
                translationY = (1f - animation.value) * 12f
                val s = 0.985f + 0.015f * animation.value
                scaleX = s
                scaleY = s
            }
    ) {
        Box(Modifier.clip(RoundedCornerShape(24.dp))) {
            // 1. Sculpted rounded-capsule annular sectors sweeping from top to right edge
            Canvas(Modifier.matchParentSize()) {
                val reveal = arcRevealAnim.value
                val revealClamped = reveal.coerceIn(0f, 1.08f)
                val headDeg = totalArcDeg * reveal.coerceIn(0f, 1f)
                val scalePx = density.density * arcScale
                val sliceCount = boundaries.size
                val degToRad = (PI / 180.0).toFloat()

                translate(left = size.width - 190f * scalePx) {
                    scale(scalePx, scalePx, pivot = Offset.Zero) {
                        // Recessed curved track channel behind pills
                        drawPath(path = trackPath, color = trackFillColor)
                        drawPath(path = trackPath, color = trackBorderColor, style = trackStroke)

                        for (index in 0 until sliceCount) {
                            val boundary = boundaries[index]
                            val segSpan = boundary.endDistance - boundary.startDistance
                            if (segSpan <= 0.1f) continue

                            // Breathable gap (~3.2 deg total) between adjacent internal pills
                            val maxGap = (segSpan * 0.35f).coerceAtLeast(0f)
                            val gapHalf = minOf(1.6f, maxGap * 0.5f)
                            val segStartDist = boundary.startDistance + if (index == 0) 0f else gapHalf
                            val segEndDist = boundary.endDistance - if (index == sliceCount - 1) 0f else gapHalf
                            if (segEndDist <= segStartDist + 0.25f) continue

                            // Staggered radial bloom pop + progressive sweep extension
                            val staggerStart = (index * 0.065f).coerceAtMost(0.45f)
                            val localT = ((revealClamped - staggerStart) / (1f - staggerStart)).coerceIn(0f, 1f)
                            if (headDeg <= segStartDist && localT <= 0f) break
                            val bloomScale = when {
                                localT <= 0f -> 0.84f
                                localT < 0.72f -> {
                                    val p = localT / 0.72f
                                    val eased = 1f - (1f - p) * (1f - p)
                                    0.84f + (1.035f - 0.84f) * eased
                                }
                                else -> {
                                    val p = ((localT - 0.72f) / 0.28f).coerceIn(0f, 1f)
                                    1.035f + (1.0f - 1.035f) * p
                                }
                            }
                            val effectiveEndDist = minOf(segEndDist, maxOf(segStartDist, headDeg))
                            if (effectiveEndDist <= segStartDist + 0.2f) continue

                            val segStartDeg = arcStartAngle - segStartDist
                            val segEndDeg = arcStartAngle - effectiveEndDist
                            val lift = segmentLifts[index].value
                            val baseHalfThick = ((arcOuterR - arcInnerR) * 0.5f) * bloomScale
                            val innerR = (arcMidR - baseHalfThick).coerceAtLeast(arcInnerR - 6f)
                            val outerR = arcMidR + baseHalfThick + lift

                            val innerArcLen = innerR * (segStartDeg - segEndDeg) * degToRad
                            val cornerR = minOf(5.2f, (outerR - innerR) * 0.46f, innerArcLen * 0.33f)

                            buildRoundedAnnularSectorPath(
                                path = pillPathBuffer,
                                cx = arcCx,
                                cy = arcCy,
                                innerR = innerR,
                                outerR = outerR,
                                startDeg = segStartDeg,
                                endDeg = segEndDeg,
                                baseCornerR = cornerR
                            )

                            val baseColor = pigments[index]
                            val segAlpha = segmentAlphas[index].value * localT.coerceIn(0f, 1f)
                            drawPath(path = pillPathBuffer, brush = pillBrushes[index], alpha = segAlpha)

                            if (!dark || contrastRatio(fill, baseColor) < 1.35f) {
                                drawPath(
                                    path = pillPathBuffer,
                                    color = hairlineColor.copy(alpha = hairlineColor.alpha * segAlpha),
                                    style = specularStroke
                                )
                            } else {
                                drawPath(
                                    path = pillPathBuffer,
                                    color = Color.White.copy(alpha = specularAlpha * segAlpha),
                                    style = specularStroke
                                )
                            }
                        }
                    }
                }
            }

            // 2. Contenuto testuale pulito a sinistra + legenda e pillole in basso
            Column(
                modifier = Modifier.padding(
                    start = if (tightHero) 13.dp else 16.dp,
                    end = if (tightHero) 13.dp else 16.dp,
                    top = if (tightHero) 13.dp else 16.dp,
                    bottom = if (tightHero) 12.dp else 14.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(if (tightHero) 10.dp else 12.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = kpiEndClearance),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Resoconto totale",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = mutedInk,
                            maxLines = 1
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = ObsidianSurfaceContainer
                        ) {
                            Text(
                                text = "Tutti i lavori",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                color = mutedInk,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            ReportAnimatedValue(
                                value = hours,
                                animation = animation,
                                decimal = true,
                                fontSize = if (largeText) 30.sp else if (tightHero) 34.sp else 38.sp,
                                lineHeight = if (largeText) 34.sp else if (tightHero) 36.sp else 40.sp,
                                letterSpacing = (-1.1).sp,
                                fontWeight = FontWeight.Bold,
                                color = titleInk
                            )
                            Text(
                                text = "h",
                                modifier = Modifier.padding(bottom = if (largeText) 4.dp else 5.dp),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                                color = mutedInk
                            )
                        }
                        Text(
                            text = "ore lavorate",
                            fontSize = 11.sp,
                            color = mutedInk
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            ReportAnimatedValue(
                                value = days.toFloat(),
                                animation = animation,
                                fontSize = if (tightHero) 18.sp else 20.sp,
                                lineHeight = if (tightHero) 20.sp else 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = titleInk
                            )
                            Text(
                                text = "giorni",
                                fontSize = 10.sp,
                                color = mutedInk,
                                modifier = Modifier.padding(bottom = 2.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(18.dp)
                                .background(ObsidianBorderSubtle)
                        )
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            ReportAnimatedValue(
                                value = assignments.toFloat(),
                                animation = animation,
                                fontSize = if (tightHero) 18.sp else 20.sp,
                                lineHeight = if (tightHero) 20.sp else 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = titleInk
                            )
                            Text(
                                text = "turni",
                                fontSize = 10.sp,
                                color = mutedInk,
                                modifier = Modifier.padding(bottom = 2.dp)
                            )
                        }
                    }
                }

                // 3. Legenda compatta interattiva + eventuale "Altro"
                if (slices.isNotEmpty()) {
                    Divider(color = ObsidianBorderSubtle)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        slices.forEachIndexed { index, slice ->
                            val isSelected = focusedSliceId == slice.id
                            val legendColor = pigments[index]
                            val chipBg = if (isSelected) ObsidianSurfaceHigh else Color.Transparent
                            val chipShape = RoundedCornerShape(10.dp)
                            val pct = ((slice.count.toFloat() / totalCount.toFloat()) * 100f).roundToInt()
                            Surface(
                                shape = chipShape,
                                color = chipBg,
                                modifier = Modifier.bouncyClickable {
                                    focusedSliceId = if (isSelected) null else slice.id
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(legendColor)
                                            .then(
                                                if (contrastRatio(fill, legendColor) < 1.35f) {
                                                    Modifier.border(0.6.dp, hairlineColor, CircleShape)
                                                } else Modifier
                                            )
                                    )
                                    Text(
                                        text = slice.label,
                                        fontSize = 11.sp,
                                        color = if (focusedSliceId == null || isSelected) titleInk else mutedInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${slice.count}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (focusedSliceId == null || isSelected) titleInk else mutedInk
                                    )
                                    if (isSelected) {
                                        val detailText = if (slice.isOther || (slice.definition?.isAllDay == true && slice.hours == 0f)) {
                                            "· $pct%"
                                        } else {
                                            "· ${hourLabel(slice.hours)} ($pct%)"
                                        }
                                        Text(
                                            text = detailText,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = mutedInk
                                        )
                                    }
                                }
                            }
                        }
                    }
                    AnimatedVisibility(
                        visible = selectedOtherSlice != null,
                        enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                        exit = shrinkVertically(tween(160)) + fadeOut(tween(140))
                    ) {
                        lastOtherSlice?.let { other ->
                            Text(
                                text = "Altro include: ${other.members.joinToString(" · ") { "${it.definition.name} ${it.count}" }}",
                                fontSize = 10.sp,
                                lineHeight = 14.sp,
                                color = mutedInk,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                    }
                }

                // 4. Pillole semantiche compatte per extra
                if (overtime > 0f || permission > 0f || onCallCallouts > 0 || availabilityCallouts > 0) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (overtime > 0f) {
                            val bg = Color(palette.overtime.fill)
                            val ink = readableInk(bg, Color(palette.overtime.ink))
                            ReportSemanticPill(
                                text = "+${hourLabel(overtime)} straordinari",
                                background = bg,
                                ink = ink
                            )
                        }
                        if (permission > 0f) {
                            val bg = Color(palette.warning.fill)
                            val ink = readableInk(bg, Color(palette.warning.ink))
                            ReportSemanticPill(
                                text = "−${hourLabel(permission)} permessi",
                                background = bg,
                                ink = ink
                            )
                        }
                        if (onCallCallouts > 0) {
                            val bg = Color(palette.onCall.fill)
                            val ink = readableInk(bg, Color(palette.onCall.ink))
                            val calloutLabel = buildString {
                                append("$onCallCallouts ")
                                append(if (onCallCallouts == 1) "chiamata" else "chiamate")
                                append(" rep.")
                                if (onCallOvertime > 0f) {
                                    append(" · +${hourLabel(onCallOvertime)}")
                                }
                            }
                            ReportSemanticPill(
                                text = calloutLabel,
                                background = bg,
                                ink = ink,
                                icon = "phone-call"
                            )
                        }
                        if (availabilityCallouts > 0) {
                            val bg = Color(palette.success.fill)
                            val ink = readableInk(bg, Color(palette.success.ink))
                            val availLabel = buildString {
                                append("$availabilityCallouts ")
                                append(if (availabilityCallouts == 1) "chiamata" else "chiamate")
                                append(" disp.")
                                if (availabilityOvertime > 0f) {
                                    append(" · +${hourLabel(availabilityOvertime)}")
                                }
                            }
                            ReportSemanticPill(
                                text = availLabel,
                                background = bg,
                                ink = ink,
                                icon = "phone-call"
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun buildRoundedAnnularSectorPath(
    path: Path,
    cx: Float,
    cy: Float,
    innerR: Float,
    outerR: Float,
    startDeg: Float,
    endDeg: Float,
    baseCornerR: Float
) {
    path.reset()
    val sweepDeg = startDeg - endDeg
    if (sweepDeg <= 0.05f || outerR <= innerR + 0.05f) return

    val degToRad = (PI / 180.0).toFloat()
    val radToDeg = (180.0 / PI).toFloat()
    val outerRect = Rect(cx - outerR, cy - outerR, cx + outerR, cy + outerR)
    val innerRect = Rect(cx - innerR, cy - innerR, cx + innerR, cy + innerR)

    if (baseCornerR <= 0.05f) {
        val sr = startDeg * degToRad
        val er = endDeg * degToRad
        path.moveTo(cx + outerR * cos(sr), cy + outerR * sin(sr))
        path.arcTo(outerRect, startDeg, -sweepDeg, false)
        path.lineTo(cx + innerR * cos(er), cy + innerR * sin(er))
        path.arcTo(innerRect, endDeg, sweepDeg, false)
        path.close()
        return
    }

    val halfThick = (outerR - innerR) * 0.46f
    val maxCornerDeg = sweepDeg * 0.45f
    val rawR = minOf(baseCornerR, halfThick)
    val rawOuterOff = (rawR / outerR) * radToDeg
    val rawInnerOff = (rawR / innerR) * radToDeg
    val scaleFactor = minOf(1f, maxCornerDeg / maxOf(rawOuterOff, rawInnerOff, 0.001f))
    val rOff = rawR * scaleFactor
    val oOff = rawOuterOff * scaleFactor
    val iOff = rawInnerOff * scaleFactor

    val outerStartTrim = startDeg - oOff
    val innerEndTrim = endDeg + iOff

    val osRad = outerStartTrim * degToRad
    val sRad = startDeg * degToRad
    val eRad = endDeg * degToRad
    val ieRad = innerEndTrim * degToRad

    // 1. Start on outer arc after top-start corner
    path.moveTo(cx + outerR * cos(osRad), cy + outerR * sin(osRad))
    // 2. Outer arc sweeping CCW (negative angle delta)
    path.arcTo(outerRect, outerStartTrim, -(sweepDeg - 2f * oOff).coerceAtLeast(0f), false)
    // 3. Rounded corner: outer-end -> end radial edge
    path.quadraticTo(
        cx + outerR * cos(eRad), cy + outerR * sin(eRad),
        cx + (outerR - rOff) * cos(eRad), cy + (outerR - rOff) * sin(eRad)
    )
    // 4. End radial edge toward inner arc
    path.lineTo(cx + (innerR + rOff) * cos(eRad), cy + (innerR + rOff) * sin(eRad))
    // 5. Rounded corner: end radial edge -> inner arc
    path.quadraticTo(
        cx + innerR * cos(eRad), cy + innerR * sin(eRad),
        cx + innerR * cos(ieRad), cy + innerR * sin(ieRad)
    )
    // 6. Inner arc sweeping CW (positive angle delta)
    path.arcTo(innerRect, innerEndTrim, (sweepDeg - 2f * iOff).coerceAtLeast(0f), false)
    // 7. Rounded corner: inner-start -> start radial edge
    path.quadraticTo(
        cx + innerR * cos(sRad), cy + innerR * sin(sRad),
        cx + (innerR + rOff) * cos(sRad), cy + (innerR + rOff) * sin(sRad)
    )
    // 8. Start radial edge toward outer arc
    path.lineTo(cx + (outerR - rOff) * cos(sRad), cy + (outerR - rOff) * sin(sRad))
    // 9. Rounded corner: start radial edge -> outer arc start
    path.quadraticTo(
        cx + outerR * cos(sRad), cy + outerR * sin(sRad),
        cx + outerR * cos(osRad), cy + outerR * sin(osRad)
    )
    path.close()
}

@Composable
private fun ReportSemanticPill(
    text: String,
    background: Color,
    ink: Color,
    icon: String? = null
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = background
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                SiteIcon(icon, null, Modifier.size(11.dp), tint = ink)
            }
            Text(
                text = text,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = ink,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ReportSegments(selected:ReportPeriodMode,onSelect:(ReportPeriodMode)->Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(ObsidianSurfaceHigh).padding(4.dp)) {
        val tabWidth=maxWidth/3
        val offset by animateDpAsState(tabWidth*selected.ordinal,spring(dampingRatio=.86f,stiffness=240f))
        Box(Modifier.offset(x=offset).width(tabWidth).height(42.dp).clip(RoundedCornerShape(14.dp)).background(ObsidianPrimary))
        Row { ReportPeriodMode.values().forEach { mode -> Box(Modifier.width(tabWidth).height(42.dp).bouncyClickable { onSelect(mode) },contentAlignment=Alignment.Center) {
            Text(mode.label,color=if(mode==selected)MaterialTheme.colorScheme.onPrimary else reportMuted,fontWeight=FontWeight.Medium,fontSize=12.sp,maxLines=1)
        } } }
    }
}

@Composable
private fun ReportMetric(
    name: String,
    color: Color,
    count: Int,
    hours: Float,
    allDay: Boolean,
    shape: String,
    index: Int,
    animation: ReportProgress,
    modifier: Modifier,
    onCall: Boolean = false,
    definitionId: String? = null,
    onCallCallouts: Int = 0,
    availability: Boolean = false,
    availabilityOvertime: Float = 0f
) {
    val dark = TurniThemeState.dark
    val style = TurniThemeState.style
    val palette = currentTurniPalette
    val tone = remember(color, dark, onCall, availability, style, definitionId, palette) {
        if (availability) {
            val fill = Color(palette.success.fill)
            val ink = Color(palette.success.ink)
            MetricColorStyle(fill, ink, readableInk(fill, ink.copy(alpha = 0.86f)))
        } else {
            metricColorStyle(color, dark, onCall, style, definitionId)
        }
    }
    val background = tone.fill
    val ink = tone.ink
    val secondaryInk = tone.secondaryInk
    val face = remember(background, ink, dark) {
        Brush.linearGradient(
            listOf(
                readableChartTint(background, Color.White, ink, if (dark) .03f else .04f),
                background,
                readableChartTint(background, if (dark) Color.Black else ink, ink, if (dark) .03f else .02f)
            ),
            start = Offset(20f, 10f),
            end = Offset(140f, 150f)
        )
    }
    val path = remember(shape) { reportShapePath(shape, 160f, 160f) }
    Box(
        modifier
            .aspectRatio(1f)
            .graphicsLayer {
                val entrance = reportEntranceProgress(animation.value, index)
                alpha = entrance
                translationY = (1f - entrance) * 12f
                scaleX = 0.94f + 0.06f * entrance
                scaleY = scaleX
                rotationZ = (if (index % 2 == 0) -0.8f else 0.8f) * (1f - entrance)
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.matchParentSize()) {
            scale(size.width / 160f, size.height / 160f, pivot = Offset.Zero) {
                drawPath(path, face)
            }
        }
        Column(
            Modifier.fillMaxWidth(.76f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(name, color = ink, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            ReportAnimatedValue(count.toFloat(), animation, fontSize = 30.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1.3).sp, color = ink)
            if (onCall || availability || allDay) {
                val subtitle = when {
                    onCall && onCallCallouts > 0 ->
                        "${if (count == 1) "giorno" else "giorni"} · $onCallCallouts ${if (onCallCallouts == 1) "chiamata" else "chiamate"}"
                    onCall -> "giornate"
                    availability && availabilityOvertime > 0f ->
                        "${if (count == 1) "chiamata" else "chiamate"} · +${hourLabel(availabilityOvertime)}"
                    availability ->
                        "${if (count == 1) "chiamata" else "chiamate"} · 0 h"
                    else -> "Giornata intera"
                }
                Text(subtitle, color = secondaryInk, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
            } else {
                ReportAnimatedValue(hours, animation, true, " h", fontSize = 11.sp, color = secondaryInk, lineHeight = 14.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun ReportDatePicker(selected:LocalDate,onClose:()->Unit,onDate:(LocalDate)->Unit) {
    var month by remember(selected){mutableStateOf(YearMonth.from(selected))}
    Surface(Modifier.fillMaxWidth().shadow(14.dp,RoundedCornerShape(22.dp)),shape=RoundedCornerShape(22.dp),color=ObsidianSurface) {
        Column(Modifier.padding(10.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("Seleziona data",Modifier.weight(1f),fontSize=11.sp,color=TextSecondary)
                ReportIconButton("x","Chiudi calendario",onClose)
            }
            AppDateGrid(month,selected,{month=it},compact=true,select=onDate)
        }
    }
}

/** One period clock also advances widgets that have not entered the lazy viewport yet. */
internal fun reportEntranceProgress(progress:Float,index:Int):Float =
    (progress*1.5f-index.coerceIn(0,5)*.045f).coerceIn(0f,1f)
