package com.turni.calendario.ui.screens

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.turni.calendario.model.*
import com.turni.calendario.repository.ShiftRepository
import com.turni.calendario.ui.components.*
import com.turni.calendario.ui.theme.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.*
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class CalendarDayInfo(val date:LocalDate,val isCurrentMonth:Boolean)
enum class CalendarEditMode(val label:String,val icon:ImageVector) {
    REPLACE("Cambia",siteVector("swap")), RANGE("Periodo",siteVector("calendar")),
    ADD("Più turni",siteVector("layers")), ROTATION("Rotazioni",siteVector("rotation"))
}

fun getCompactShiftCode(shiftDefId:String,fallback:String):String =
    fallback.ifBlank{shiftDefId.take(4)}.take(4).uppercase(Locale.ROOT)

fun getMonthGridDays(targetMonth:YearMonth,weekStartMonday:Boolean):List<CalendarDayInfo> {
    val first=targetMonth.atDay(1)
    val leading=if(weekStartMonday) first.dayOfWeek.value-1 else first.dayOfWeek.value%7
    val count=((leading+targetMonth.lengthOfMonth()+6)/7)*7
    return List(count){i->val date=first.minusDays(leading.toLong()).plusDays(i.toLong());CalendarDayInfo(date,YearMonth.from(date)==targetMonth)}
}

/** Short drags work anywhere in the grid; a deliberate fling can commit sooner. */
fun monthSwipeDirection(distance:Float,velocity:Float,width:Float,density:Float):Int {
    if(width<=0||density<=0)return 0
    val threshold=(width*.10f).coerceIn(24*density,40*density)
    return when {
        abs(distance)>=threshold -> if(distance<0)1 else -1
        abs(distance)>=12*density&&abs(velocity)>=500*density&&distance*velocity>0 -> if(distance<0)1 else -1
        else -> 0
    }
}

@Composable
fun CalendarScreen(active:Boolean=true,onEditModeActiveChanged:(Boolean)->Unit={},editRequest:Int=0,onOpenSettings:()->Unit={},onNavigateToTurni:(Int)->Unit={},toggleEditOnRequest:Boolean=false) {
    var monthKey by rememberSaveable{mutableStateOf(YearMonth.now().toString())}
    val month=remember(monthKey){YearMonth.parse(monthKey)}
    val todayMonth=YearMonth.now()
    val todayButtonState=remember{MutableTransitionState(month!=todayMonth)}
    todayButtonState.targetState=month!=todayMonth
    var selectedDate by remember{mutableStateOf<LocalDate?>(null)}
    var lastDate by remember{mutableStateOf(LocalDate.now())}
    var editing by remember{mutableStateOf(false)}
    var editSession by remember{mutableStateOf(0L)}
    // One clock drives visible viewport geometry and matching hit targets.
    val editProgress=animateFloatAsState(if(editing)1f else 0f,
        spring(dampingRatio=1f,stiffness=170f),label="calendarEditGeometry")
    var mode by remember{mutableStateOf(CalendarEditMode.REPLACE)}
    var brush by remember{mutableStateOf(ShiftRepository.shiftDefinitions.filter{it.workProfileId==ShiftRepository.activeWorkProfileId}.sortedChronologically().firstOrNull()?.id?:"")}
    var rotationId by remember{mutableStateOf(ShiftRepository.defaultRotationId.ifBlank{ShiftRepository.activeRotationId}.ifBlank{ShiftRepository.getRotationsSortedByDefault().firstOrNull()?.id.orEmpty()})}
    var anchor by remember{mutableStateOf<LocalDate?>(null)}
    var rangeEnd by remember{mutableStateOf<LocalDate?>(null)}
    var editTool by remember{mutableStateOf<String?>(null)}
    var rangeGesture by remember{mutableStateOf<CalendarEditMode?>(null)}
    var eraseAnchor by remember{mutableStateOf<LocalDate?>(null)}
    var bellAnchor by remember{mutableStateOf<LocalDate?>(null)}
    var eraseDate by remember{mutableStateOf<LocalDate?>(null)}
    var workMenu by remember{mutableStateOf(false)}
    var lastWorkMenuDismissMs by remember{mutableStateOf(0L)}
    var feedback by remember{mutableStateOf<ActionFeedback?>(null)}
    var paintRequest by remember{mutableStateOf<CalendarPaintRequest?>(null)}
    var paintSequence by remember{mutableStateOf(0L)}
    fun nextPaintSequence():Long{paintSequence+=1L;return paintSequence}
    fun paintDay(date:LocalDate,definitionId:String){paintRequest=CalendarPaintRequest(date,definitionId,nextPaintSequence())}
    val scope=rememberCoroutineScope();val drag=remember{mutableStateOf(0f)}
    var motion by remember{mutableStateOf<Job?>(null)}
    var width by remember{mutableStateOf(1f)}
    var dragging by remember{mutableStateOf(false)}
    val density=LocalDensity.current.density
    val layout = rememberTurniLayoutMetrics()
    fun closeEditor(){editing=false;paintRequest=null;anchor=null;rangeEnd=null;eraseAnchor=null;bellAnchor=null;rangeGesture=null}
    LaunchedEffect(editRequest){if(editRequest>0){if(toggleEditOnRequest&&editing){closeEditor()}else{if(!editing){editSession+=1L;paintRequest=null};editing=true;selectedDate=null}}}
    LaunchedEffect(com.turni.calendario.widget.WidgetUpdateManager.openCalendarRequest){
        if(com.turni.calendario.widget.WidgetUpdateManager.openCalendarRequest>0){
            selectedDate=null
            workMenu=false
            if(editing)closeEditor()
            com.turni.calendario.widget.WidgetUpdateManager.openCalendarRequest=0
        }
    }
    LaunchedEffect(editing,active){onEditModeActiveChanged(active&&editing)}
    LaunchedEffect(active){if(!active){selectedDate=null;workMenu=false;anchor=null;rangeEnd=null;rangeGesture=null;eraseAnchor=null;bellAnchor=null}}
    DisposableEffect(Unit){onDispose{onEditModeActiveChanged(false)}}
    LaunchedEffect(active,ShiftRepository.selectedDateFromWidget){if(active)ShiftRepository.selectedDateFromWidget?.let{
        monthKey=YearMonth.from(it).toString();lastDate=it;selectedDate=it;ShiftRepository.selectedDateFromWidget=null
    }}
    val rotationIds = ShiftRepository.rotations.map { it.id }
    LaunchedEffect(
        editing,
        mode,
        ShiftRepository.activeWorkProfileId,
        ShiftRepository.defaultRotationId,
        ShiftRepository.rotations.size,
        rotationIds,
    ) {
        val activeRotations = ShiftRepository.getRotationsSortedByDefault()
        if (rotationId.isBlank() || activeRotations.none { it.id == rotationId }) {
            rotationId = activeRotations.firstOrNull()?.id.orEmpty()
        }
    }
    var lastBrushProfileId by remember { mutableStateOf(ShiftRepository.activeWorkProfileId) }
    LaunchedEffect(ShiftRepository.activeWorkProfileId, ShiftRepository.shiftDefinitions.size) {
        val currentProfileId = ShiftRepository.activeWorkProfileId
        val activeDefs = ShiftRepository.shiftDefinitions
            .filter { it.workProfileId == currentProfileId }
            .sortedChronologically()
        if (lastBrushProfileId != currentProfileId || (brush != "eraser" && (brush.isBlank() || activeDefs.none { it.id == brush }))) {
            brush = activeDefs.firstOrNull()?.id ?: ""
            lastBrushProfileId = currentProfileId
        }
    }
    BackHandler(active&&(editing||(!layout.isTabletLandscape&&selectedDate!=null)||workMenu)){when{workMenu->{workMenu=false;lastWorkMenuDismissMs=SystemClock.uptimeMillis()};!layout.isTabletLandscape&&selectedDate!=null->selectedDate=null;eraseAnchor!=null->{eraseAnchor=null;feedback=null};bellAnchor!=null->{bellAnchor=null;feedback=null};rangeGesture!=null->{rangeGesture=null;anchor=null;rangeEnd=null;feedback=null};else->closeEditor()}}
    fun changeMonth(direction:Int){
        motion?.cancel()
        if(direction!=0)Snapshot.withMutableSnapshot {
            monthKey=month.plusMonths(direction.toLong()).toString()
            drag.value+=direction*width
            selectedDate=null
        }
        motion=scope.launch {
            val position=Animatable(drag.value)
            position.animateTo(0f,spring(1f,440f)){drag.value=value}
        }
    }
    fun removeAt(date:LocalDate){
        val shifts=ShiftRepository.getShiftsForDate(date).filter{ShiftRepository.getShiftDefinition(it.shiftDefId)?.workProfileId==ShiftRepository.activeWorkProfileId}
        if(calendarNeedsSelectiveEraser(shifts.size))eraseDate=date
        else {
            ShiftRepository.clearWorkDayShifts(date,clearOnCall=true)
            paintDay(date,"");feedback=ActionFeedback("Giornata cancellata",true)
        }
    }
    fun dayClick(date:LocalDate){
        if(dragging||abs(drag.value)>1f)return
        if(!editing){selectedDate=date;lastDate=date;return}
        if(editTool=="eraser"){
            val first=eraseAnchor
            if(first==null)removeAt(date)else{
                ShiftRepository.clearWorkShiftRange(first,date)
                paintRequest=CalendarPaintRequest(first,"",nextPaintSequence(),date)
                eraseAnchor=null;anchor=null;rangeEnd=null
                feedback=ActionFeedback("Periodo cancellato · puoi annullare",true)
            }
            return
        }
        if(editTool=="bell"){
            val first=bellAnchor
            if(first!=null){
                val target=!ShiftRepository.isOnCall(first)
                ShiftRepository.setDayOnCallRange(first,date,target)
                bellAnchor=null
                feedback=ActionFeedback(if(target)"Reperibilità attivata sul periodo" else "Reperibilità rimossa dal periodo",!target)
            }else{
                val wasOnCall=ShiftRepository.isOnCall(date)
                ShiftRepository.setDayOnCallManual(date,!wasOnCall)
                feedback=ActionFeedback(if(wasOnCall)"Reperibilità rimossa" else "Reperibilità attivata",wasOnCall)
            }
            return
        }
        if(rangeGesture!=null&&anchor!=null){
            val first=anchor!!
            val adding=rangeGesture==CalendarEditMode.ADD
            ShiftRepository.applyShiftRange(brush,first,date,addSecondary=adding)
            paintRequest=CalendarPaintRequest(first,brush,nextPaintSequence(),date)
            anchor=null;rangeEnd=null;rangeGesture=null
            feedback=ActionFeedback(if(adding)"Turni aggiunti al periodo" else "Periodo applicato")
            return
        }
        when(mode){
            CalendarEditMode.REPLACE->{
                ShiftRepository.replaceShift(date,brush);paintDay(date,brush);feedback=ActionFeedback("Turno aggiornato",false)
            }
            CalendarEditMode.ADD->{
                ShiftRepository.addSecondaryShift(date,brush);paintDay(date,brush);feedback=ActionFeedback("Turno aggiunto",false)
            }
            CalendarEditMode.RANGE->if(anchor==null){anchor=date;rangeEnd=null}else{
                val start=minOf(anchor!!,date);val end=maxOf(anchor!!,date)
                ShiftRepository.applyShiftRange(brush,start,end)
                paintRequest=CalendarPaintRequest(start,if(brush=="eraser")"" else brush,nextPaintSequence(),end)
                anchor=null;rangeEnd=null;feedback=ActionFeedback(if(brush=="eraser")"Turni eliminati" else "Periodo applicato",brush=="eraser")
            }
            CalendarEditMode.ROTATION->{
                val activeRotations=ShiftRepository.getRotationsSortedByDefault()
                val rotation=activeRotations.firstOrNull{it.id==rotationId}?:activeRotations.firstOrNull()
                if(rotation==null){
                    anchor=null
                    feedback=ActionFeedback("Crea una rotazione in Turni",true)
                }else{
                    if(rotationId!=rotation.id)rotationId=rotation.id
                    if(anchor==null||date.isBefore(anchor)){anchor=date}else{
                        val startDate=anchor!!
                        val offset=ChronoUnit.DAYS.between(startDate,date).toInt()
                        ShiftRepository.applyRotation(rotation.id,startDate,offset+1)
                        rotation.daySequence.takeIf{it.isNotEmpty()}?.let{seq->
                            val perDate=(0..offset).associate{i->startDate.plusDays(i.toLong()) to seq[i%seq.size]}
                            paintRequest=CalendarPaintRequest(startDate,seq.first(),nextPaintSequence(),date,perDate)
                        }
                        anchor=null;feedback=ActionFeedback("Rotazione applicata",false)
                    }
                }
            }
        }
    }
    val isTabletLandscape = layout.isTabletLandscape
    val horizontalPad = when {
        layout.isTabletPortrait -> 16.dp
        layout.isTablet -> 20.dp
        layout.isCompactWidth -> 6.dp
        else -> 8.dp
    }
    val topBarHeight = if (layout.isLandscapePhone) 44.dp else 56.dp
    val weekdayHeaderHeight = if (layout.isLandscapePhone) 22.dp else 28.dp
    val gridBottomPadding = when {
        isTabletLandscape -> 0.dp
        layout.isLandscapePhone -> 52.dp
        else -> 62.dp
    }
    val calendarMaxWidth = Dp.Unspecified
    val minLandscapeWeekHeight = 94.dp
    val displayedSelection = if (isTabletLandscape) (if (editing) null else (selectedDate ?: lastDate)) else selectedDate
    val editBottomInset = if (isTabletLandscape) 0.dp else 136.dp
    val editHeaderContent: @Composable () -> Unit = {
            Row(Modifier.fillMaxWidth().height(topBarHeight),verticalAlignment=Alignment.CenterVertically) {
                Row(Modifier.weight(1f),verticalAlignment=Alignment.CenterVertically) {
                    IconButton(onClick={changeMonth(-1)},modifier=Modifier.size(if(layout.isCompactWidth)30.dp else 32.dp)){SiteIcon("chevron-left","Mese precedente",Modifier.size(21.dp))}
                    Row(
                        modifier = Modifier.weight(1f, fill = false),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            month.month.getDisplayName(TextStyle.FULL, Locale.ITALIAN)
                                .replaceFirstChar { it.titlecase(Locale.ITALIAN) },
                            color = TextPrimary,
                            fontSize = if (layout.isCompactWidth) 16.5.sp else 18.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Text(
                            "${month.year}",
                            Modifier.padding(start = if (layout.isCompactWidth) 5.dp else 8.dp),
                            color = TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Normal,
                            maxLines = 1,
                        )
                    }
                    IconButton(onClick={changeMonth(1)},modifier=Modifier.size(if(layout.isCompactWidth)30.dp else 32.dp)){SiteIcon("chevron-right","Mese successivo",Modifier.size(21.dp))}
                    AnimatedVisibility(
                        visibleState=todayButtonState,
                        enter=fadeIn(tween(240))+expandHorizontally(spring(1f,550f),expandFrom=Alignment.Start)+slideInVertically(tween(280)){it/5},
                        exit=fadeOut(tween(160))+shrinkHorizontally(tween(260),shrinkTowards=Alignment.Start)+slideOutVertically(tween(220)){it/5}
                    ) {
                        CalendarTodayButton(enabled=month!=todayMonth) {
                            motion?.cancel()
                            // Even a distant month returns in one short slide, never a multi-page leap.
                            val direction=if(month.isBefore(todayMonth))1 else -1
                            Snapshot.withMutableSnapshot {
                                monthKey=todayMonth.toString()
                                drag.value=direction*width
                                selectedDate=null
                            }
                            motion=scope.launch {
                                val position=Animatable(drag.value)
                                position.animateTo(0f,spring(1f,440f)){drag.value=value}
                            }
                        }
                    }
                }
                if(!editing){
                    Row(
                        Modifier.widthIn(max = when {
                            isTabletLandscape -> 240.dp
                            layout.isCompactWidth -> 118.dp
                            else -> 132.dp
                        }),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.End,
                    ) {
                    Box {
                        val profileMaxW = when {
                            isTabletLandscape -> 220.dp
                            todayButtonState.currentState || todayButtonState.targetState -> if (layout.isCompactWidth) 56.dp else 64.dp
                            layout.isCompactWidth -> 84.dp
                            else -> 96.dp
                        }
                        Row(Modifier.widthIn(max=profileMaxW).heightIn(min=if(layout.isLandscapePhone)40.dp else 44.dp).bouncyClickable{
                            if(!workMenu && SystemClock.uptimeMillis() - lastWorkMenuDismissMs > 260L) {
                                workMenu = true
                            }
                        }.padding(horizontal=if(layout.isCompactWidth)3.dp else 5.dp),
                            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(if(layout.isCompactWidth)3.dp else 4.dp)) {
                            Icon(workProfileIcon(ShiftRepository.activeWorkProfile.iconKey),null,tint=TextSecondary,modifier=Modifier.size(16.dp))
                            Text(ShiftRepository.activeWorkProfile.name,color=TextSecondary,fontSize=11.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                        }
                        SiteWorkMenu(
                            workMenu,
                            onDismiss={
                                workMenu=false
                                lastWorkMenuDismissMs=SystemClock.uptimeMillis()
                            },
                            onChoose={id->
                                ShiftRepository.setActiveWorkProfile(id)
                                workMenu=false
                                lastWorkMenuDismissMs=SystemClock.uptimeMillis()
                                selectedDate=null
                            }
                        )
                    }
                    if (!isTabletLandscape) {
                        IconButton(onClick=onOpenSettings,modifier=Modifier.size(if(layout.isCompactWidth)32.dp else 36.dp)){SiteIcon("settings","Impostazioni",Modifier.size(21.dp))}
                    }
                    }
                }
            }
    }
    val monthGridArea: @Composable ColumnScope.() -> Unit = {
            Box(Modifier.weight(1f).fillMaxWidth().padding(bottom=gridBottomPadding)
                .clip(RoundedCornerShape(20.dp)).onSizeChanged{width=it.width.toFloat()}
                .pointerInput(monthKey,editing){
                    val velocity=VelocityTracker()
                    var gestureDistance=0f
                    detectHorizontalDragGestures(onDragStart={motion?.cancel();dragging=true;gestureDistance=0f;velocity.resetTracking()},
                        onHorizontalDrag={change,amount->change.consume();velocity.addPosition(change.uptimeMillis,change.position)
                            gestureDistance+=amount
                            drag.value=(drag.value+amount).coerceIn(-width,width)},
                        onDragCancel={dragging=false;changeMonth(0)},
                        onDragEnd={dragging=false;changeMonth(monthSwipeDirection(gestureDistance,velocity.calculateVelocity().x,width,density))})
                }) {
                // Precomposed neighbors: header + grid slide together as one seamless card.
                val days=if(ShiftRepository.appPreferences.weekStartMonday)listOf("L","M","M","G","V","S","D")else listOf("D","L","M","M","G","V","S")
                val weekHeaderBg=CalendarSurface;val weekHeaderWeekendBg=CalendarWeekend;val weekHeaderBrand=ObsidianPrimary;val weekHeaderDark=TurniThemeState.dark
                val weekStartMon=ShiftRepository.appPreferences.weekStartMonday
                for(delta in -1..1) {
                    val pageMonth = month.plusMonths(delta.toLong())
                    key(pageMonth) {
                    var gridHeightPx by remember { mutableStateOf(0f) }
                    val gridBottomInsetPx=with(LocalDensity.current){editBottomInset.toPx()}
                    val weekCount = remember(pageMonth, weekStartMon) {
                        (getMonthGridDays(pageMonth, weekStartMon).size / 7).coerceAtLeast(1)
                    }
                    Column(Modifier.fillMaxSize().graphicsLayer{translationX=delta*width+drag.value}) {
                        Row(
                            Modifier.fillMaxWidth().height(weekdayHeaderHeight).drawBehind{
                                drawRect(weekHeaderBg)
                                val cellW=size.width/7f
                                for(column in 0 until 7){
                                    val isWknd=if(weekStartMon)column>=5 else column==0||column==6
                                    if(isWknd)drawRect(weekHeaderWeekendBg,Offset(column*cellW,0f),Size(cellW,size.height))
                                }
                                val reveal=if(delta==0)editProgress.value else if(editing)1f else 0f
                                val visibleGridH=(gridHeightPx-gridBottomInsetPx*reveal).coerceAtLeast(0f)
                                drawCalendarEditHatch(
                                    editReveal=reveal,
                                    dark=weekHeaderDark,
                                    brand=weekHeaderBrand,
                                    totalHeight=size.height+visibleGridH,
                                    yOffset=0f,
                                )
                            },
                            verticalAlignment=Alignment.CenterVertically
                        ){
                            days.forEachIndexed { _, day ->
                                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment=Alignment.Center) {
                                    Text(day,color=TextSecondary,fontSize=if(layout.isLandscapePhone)11.sp else 12.sp,textAlign=TextAlign.Center)
                                }
                            }
                        }
                        val onLongClickHandler: (LocalDate) -> Unit = { date ->
                            if(editTool=="eraser"){
                                eraseAnchor=date;bellAnchor=null;anchor=null;rangeEnd=null;rangeGesture=null
                                feedback=ActionFeedback("Inizio selezionato · tocca l’ultimo giorno da cancellare")
                            }else if(editTool=="bell"){
                                bellAnchor=date;eraseAnchor=null;anchor=null;rangeEnd=null;rangeGesture=null
                                feedback=ActionFeedback("Inizio reperibilità · tocca l’ultimo giorno")
                            }else{
                                rangeGesture=mode;anchor=date;rangeEnd=null;eraseAnchor=null;bellAnchor=null
                                feedback=ActionFeedback(if(mode==CalendarEditMode.ADD)"Inizio selezionato · aggiungi turni fino all’ultimo giorno" else "Inizio selezionato · tocca l’ultimo giorno del periodo")
                            }
                        }
                        val effectiveMode = if(eraseAnchor!=null||bellAnchor!=null||rangeGesture!=null)CalendarEditMode.RANGE else mode
                        val effectiveBrush = when{eraseAnchor!=null->"eraser";bellAnchor!=null->"bell";else->brush}
                        val effectiveAnchor = eraseAnchor?:bellAnchor?:anchor
                        val effectiveRangeEnd = if(eraseAnchor!=null||bellAnchor!=null)null else rangeEnd
                        val longPressEnabled = editing&&(editTool=="eraser"||editTool=="bell"||mode==CalendarEditMode.REPLACE||mode==CalendarEditMode.ADD)
                        // Keep the callback present: nullable branches here replace the page and its wave state.
                        if (layout.isLandscapePhone) {
                            val scrollState = rememberScrollState()
                            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                                val minGridHeight = minLandscapeWeekHeight * weekCount + if (editing) 136.dp else 0.dp
                                val targetHeight = maxOf(maxHeight, minGridHeight)
                                Box(Modifier.fillMaxSize().verticalScroll(scrollState)) {
                                    NativeMonthGrid(
                                        pageMonth, displayedSelection, editing, effectiveMode, effectiveBrush, rotationId,
                                        effectiveAnchor, effectiveRangeEnd,
                                        Modifier.fillMaxWidth().height(targetHeight).onSizeChanged { gridHeightPx = it.height.toFloat() },
                                        paintRequest = paintRequest, editSession = editSession, editProgress = editProgress,
                                        animate = delta == 0,
                                        onPaintConsumed = { sequence -> if (paintRequest?.sequence == sequence) paintRequest = null },
                                        onClick = { dayClick(it) },
                                        onPreview = { if (editing && mode == CalendarEditMode.RANGE && anchor != null && editTool != "eraser" && editTool != "bell") rangeEnd = it },
                                        longPressEnabled = longPressEnabled,
                                        onLongClick = onLongClickHandler,
                                        editingBottomInset = editBottomInset,
                                        hatchHeaderOffset = weekdayHeaderHeight,
                                        minWeekHeight = minLandscapeWeekHeight,
                                    )
                                }
                            }
                        } else {
                            NativeMonthGrid(
                                pageMonth, displayedSelection, editing, effectiveMode, effectiveBrush, rotationId,
                                effectiveAnchor, effectiveRangeEnd,
                                Modifier.weight(1f).fillMaxWidth().onSizeChanged { gridHeightPx = it.height.toFloat() },
                                paintRequest = paintRequest, editSession = editSession, editProgress = editProgress,
                                animate = delta == 0,
                                onPaintConsumed = { sequence -> if (paintRequest?.sequence == sequence) paintRequest = null },
                                onClick = { dayClick(it) },
                                onPreview = { if (editing && mode == CalendarEditMode.RANGE && anchor != null && editTool != "eraser" && editTool != "bell") rangeEnd = it },
                                longPressEnabled = longPressEnabled,
                                onLongClick = onLongClickHandler,
                                editingBottomInset = editBottomInset,
                                hatchHeaderOffset = weekdayHeaderHeight,
                            )
                        }
                    }
                    }
                }
            }
    }
    Box(Modifier.fillMaxSize().background(ObsidianBackground)) {
        if (isTabletLandscape) {
            Row(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(start = 4.dp, end = 18.dp, top = 6.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    editHeaderContent()
                    monthGridArea()
                }
                Box(Modifier.width(384.dp).fillMaxHeight()) {
                    AnimatedContent(
                        targetState = editing,
                        transitionSpec = {
                            (fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.97f)) togetherWith
                                (fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.97f))
                        },
                        label = "tabletCalendarSidePane",
                    ) { isEditingPane ->
                        if (isEditingPane) {
                            NativeEditToolbar(
                                mode, brush, rotationId, editTool,
                                onTool = { editTool = if (editTool == it) null else it; anchor = null; rangeEnd = null; eraseAnchor = null; bellAnchor = null; rangeGesture = null },
                                onMode = { mode = it; editTool = null; anchor = null; rangeEnd = null; eraseAnchor = null; bellAnchor = null; rangeGesture = null },
                                onBrush = { brush = it; editTool = null; eraseAnchor = null; bellAnchor = null; rangeGesture = null; anchor = null; rangeEnd = null },
                                onRotation = { rotationId = it; editTool = null; eraseAnchor = null; bellAnchor = null; rangeGesture = null },
                                onUndo = { if (ShiftRepository.undo()) { rangeGesture = null; eraseAnchor = null; bellAnchor = null; anchor = null; rangeEnd = null; feedback = ActionFeedback("Modifica annullata", false) } },
                                onClose = { closeEditor() },
                                onNavigateToTurni = onNavigateToTurni,
                                verticalPane = true,
                            )
                        } else {
                            NativeDayCard(
                                selectedDate ?: lastDate,
                                onClose = { selectedDate = null },
                                onFeedback = { feedback = it },
                                onDateChange = { lastDate = it; selectedDate = it; if (YearMonth.from(it) != month) monthKey = YearMonth.from(it).toString() },
                                onNavigateToTurni = onNavigateToTurni,
                                embedded = true,
                            )
                        }
                    }
                }
            }
        } else {
            Column(
                Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal=horizontalPad),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    Modifier
                        .then(if (calendarMaxWidth != Dp.Unspecified) Modifier.widthIn(max = calendarMaxWidth) else Modifier)
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    editHeaderContent()
                    monthGridArea()
                }
            }
            AnimatedVisibility(selectedDate!=null&&!editing&&eraseDate==null,enter=slideInVertically(spring(.9f,340f)){(56*density).roundToInt()}+fadeIn(),
                exit=slideOutVertically(spring(1f,440f)){(56*density).roundToInt()}+fadeOut(),
                modifier=Modifier.align(Alignment.BottomCenter).statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal=17.dp).keyboardAwarePanelClearance(if(layout.isLandscapePhone)76.dp else 96.dp)) {
                NativeDayCard(lastDate,onClose={selectedDate=null},
                    onFeedback={feedback=it},onDateChange={lastDate=it;selectedDate=it;if(YearMonth.from(it)!=month)monthKey=YearMonth.from(it).toString()},
                    onNavigateToTurni=onNavigateToTurni)
            }
            AnimatedVisibility(editing,enter=slideInVertically(spring(.95f,380f)){it}+fadeIn(),
                exit=slideOutVertically(spring(1f,420f)){it}+fadeOut(),
                modifier=Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal=if(layout.isTablet)20.dp else 8.dp).padding(bottom=if(layout.isTablet)12.dp else 6.dp).then(if(layout.isTablet||layout.isLandscapePhone)Modifier.widthIn(max=760.dp).fillMaxWidth() else Modifier)) {
                NativeEditToolbar(mode,brush,rotationId,editTool,onTool={editTool=if(editTool==it)null else it;anchor=null;rangeEnd=null;eraseAnchor=null;bellAnchor=null;rangeGesture=null},onMode={mode=it;editTool=null;anchor=null;rangeEnd=null;eraseAnchor=null;bellAnchor=null;rangeGesture=null},onBrush={brush=it;editTool=null;eraseAnchor=null;bellAnchor=null;rangeGesture=null;anchor=null;rangeEnd=null},
                    onRotation={rotationId=it;editTool=null;eraseAnchor=null;bellAnchor=null;rangeGesture=null},onUndo={if(ShiftRepository.undo()){rangeGesture=null;eraseAnchor=null;bellAnchor=null;anchor=null;rangeEnd=null;feedback=ActionFeedback("Modifica annullata",false)}},onClose={closeEditor()},onNavigateToTurni=onNavigateToTurni)
            }
        }
        MagicalActionFeedbackHUD(feedback,onDismiss={feedback=null},modifier=Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top=8.dp))
        eraseDate?.let{date->
            NativeElementEraser(date,onClose={eraseDate=null},onRemove={id->
                ShiftRepository.removeAssignedShift(date,id,clearOnCall=true);paintDay(date,"")
                feedback=ActionFeedback("Turno eliminato",true)
            })
        }
    }
}

fun workProfileIcon(key:String):ImageVector=siteVector(when(key){
    "train","transit"->"train";"hospital","medical","health"->"hospital"
    "wrench","build","factory"->"wrench";"groups","people"->"users"
    "laptop","computer"->"laptop";"truck","local_shipping","shipping"->"truck"
    "business","building"->"building";else->"briefcase"
})

internal fun formatOvertime(hours:Float):String = calendarOvertimeLabel(hours).removePrefix("+")

/** A bounded, accessible action with surface feedback; text is never scaled or blurred. */
@Composable
private fun CalendarTodayButton(enabled:Boolean,onClick:()->Unit) {
    val interactions=remember{MutableInteractionSource()}
    val pressed by interactions.collectIsPressedAsState()
    val fill by animateColorAsState(if(pressed)ObsidianPrimaryContainer else ObsidianPrimarySubtle,spring(1f,650f))
    val offset by animateFloatAsState(if(pressed)1.5f else 0f,spring(.85f,650f))
    val shape=RoundedCornerShape(10.dp)
    Box(
        Modifier.size(width=46.dp,height=44.dp)
            .semantics{contentDescription="Torna al mese di oggi"}
            .clickable(enabled=enabled,interactionSource=interactions,indication=null,role=Role.Button,onClick=onClick),
        contentAlignment=Alignment.Center
    ) {
        Box(
            Modifier.size(width=42.dp,height=32.dp)
                .graphicsLayer{translationY=offset*density}
                .background(fill,shape).border(1.dp,BrandInk.copy(alpha=.65f),shape),
            contentAlignment=Alignment.Center
        ) {
            Text("Oggi",color=BrandInk,fontSize=11.sp,fontWeight=FontWeight.SemiBold,maxLines=1)
        }
    }
}
