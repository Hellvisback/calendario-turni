package com.turni.calendario.ui.components

import android.content.Context
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.compose.ui.zIndex
import com.turni.calendario.R
import com.turni.calendario.ui.screens.evaluateDockEntrance
import com.turni.calendario.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.io.DataInputStream
import kotlin.math.*

private class DockContours(frames:Array<FloatArray>,step:Float){
    // Prepare immutable native paths on the loader's IO thread. The UI thread never emits
    // 1,500 path commands per frame; 181 phases retain sub-pixel motion at phone sizes.
    private val paths=Array(181){phase->
        val position=phase.toFloat()/180f*(frames.size-1)
        val a=position.toInt();val b=min(a+1,frames.lastIndex);val mix=position-a
        val heights=FloatArray(frames[0].size){i->frames[a][i]+(frames[b][i]-frames[a][i])*mix}
        Path().apply{
            var start=-1
            fun close(end:Int){if(start>=0){for(j in end downTo start)lineTo(j*step,heights[j]);close();start=-1}}
            for(i in heights.indices){val h=heights[i]
                if(h>.001f){if(start<0){start=i;moveTo(i*step,-h)}else lineTo(i*step,-h)}else close(i-1)
            };close(heights.lastIndex)
        }
    }
    fun path(progress:Float):Path=paths[(progress.coerceIn(0f,1f)*180f).roundToInt()]
}
private object DockContourAssets{
    @Volatile var cache:DockContours?=null
    fun load(context:Context):DockContours=cache?:synchronized(this){cache?:context.resources.openRawResource(R.raw.dock_contours).use{raw->
        DataInputStream(raw.buffered()).use{input->val count=input.readInt();val samples=input.readInt();val step=input.readFloat();input.readFloat();DockContours(Array(count){FloatArray(samples){input.readFloat()}},step).also{cache=it}}
    }}
}
private fun smooth(a:Float,b:Float,value:Float):Float {val p=((value-a)/(b-a)).coerceIn(0f,1f);return p*p*(3-2*p)}

/** Original contour, baked off-device. Animation state is read only in draw/placement phases. */
@Composable
fun TurniDock(
    calendarSelected:Boolean,
    onCalendar:()->Unit,
    onStatistics:()->Unit,
    onEdit:()->Unit,
    onModels:()->Unit,
    modifier:Modifier=Modifier,
    primarySelected:Boolean=true,
    entranceProgress:(()->Float)?=null,
    rippleTriggerKey:Int=0,
){
    // A timed material response leaves enough frames for the neck to form and pinch off.
    // Only the baked contour, placement and icon opacity observe this animation.
    val progress=animateFloatAsState(if(calendarSelected)1f else 0f,
        tween(if(calendarSelected)740 else 660,easing=FastOutSlowInEasing))
    val selected=animateFloatAsState(if(calendarSelected)1f else 0f,spring(.9f,360f))
    val activeAlpha=animateFloatAsState(if(primarySelected)1f else 0f)
    val context=LocalContext.current.applicationContext
    val contours by produceState(DockContourAssets.cache,context){if(value==null)value=withContext(Dispatchers.IO){DockContourAssets.load(context)}}
    val showSatellites by remember(entranceProgress){derivedStateOf{
        if(entranceProgress!=null) evaluateDockEntrance(entranceProgress()).metaballDetach>.015f
        else progress.value>.015f
    }}
    val layout=rememberTurniLayoutMetrics()
    val dockHeight=if(layout.isLandscapePhone)76.dp else 92.dp
    val body=DockBody;val active=DockSelected
    BoxWithConstraints(
        modifier.widthIn(max=412.dp).fillMaxWidth().padding(horizontal=8.dp).height(dockHeight),
        contentAlignment=Alignment.Center
    ){
        val width=maxWidth.value
        val height=maxHeight.value
        val halfHeight=height/2f
        val scale=minOf(width/380f,height/92f,1.08f)
        val centerX=width*0.5f
        val contourOffsetX=(width-380f*scale)*0.5f
        val left=centerX-28.5f*scale
        val right=centerX+28.5f*scale
        Canvas(Modifier.fillMaxSize()){
            val ent=entranceProgress?.let{evaluateDockEntrance(it())}
            val contourP=ent?.metaballDetach?:progress.value
            val selP=ent?.cobaltSlide?:selected.value
            val bodyAlpha=ent?.pillRise?:1f
            if(bodyAlpha<=0.005f)return@Canvas
            val unit=size.width/width
            drawContext.canvas.save();drawContext.canvas.scale(unit,unit)
            if(ent!=null){
                val s=0.76f+0.24f*ent.pillRise
                drawContext.canvas.translate(centerX,halfHeight+(1f-ent.pillRise)*22f)
                drawContext.canvas.scale(s,s)
                drawContext.canvas.translate(-centerX,-halfHeight)
            }
            if(contours!=null){
                drawContext.canvas.save();drawContext.canvas.translate(contourOffsetX,halfHeight);drawContext.canvas.scale(scale,scale)
                drawPath(contours!!.path(contourP),body.copy(alpha=body.alpha*bodyAlpha));drawContext.canvas.restore()
            }else{
                // Brief first-frame fallback while the tiny asset is read on IO.
                drawRoundRect(body.copy(alpha=body.alpha*bodyAlpha),Offset(left-34*scale,halfHeight-34*scale),androidx.compose.ui.geometry.Size(right-left+68*scale,68*scale),androidx.compose.ui.geometry.CornerRadius(34*scale))
                if(calendarSelected&&contourP>0.4f)listOf(left-71*scale,right+71*scale).forEach{drawCircle(body.copy(alpha=body.alpha*contourP),23*scale,Offset(it,halfHeight))}
            }
            drawCircle(active.copy(alpha=activeAlpha.value*bodyAlpha),34*scale-3f,Offset(left+(right-left)*selP,halfHeight));drawContext.canvas.restore()
        }
        DockAction(
            name="report",label="Statistiche",
            modifier=Modifier.offset(x=(left-width/2).dp).size(44.dp).zIndex(1f).graphicsLayer{
                if(entranceProgress!=null){
                    val ent=evaluateDockEntrance(entranceProgress())
                    alpha=ent.centerIconsPop
                    val s=0.74f+0.26f*ent.centerIconsPop
                    scaleX=s;scaleY=s
                    translationY=(1f-ent.pillRise)*22f*density
                }
            },
            selected=!calendarSelected&&primarySelected,onClick=onStatistics,
            rippleTriggerKey=rippleTriggerKey,rippleDelayMs=95L,
        )
        DockAction(
            name="calendar",label="Calendario",
            modifier=Modifier.offset(x=(right-width/2).dp).size(44.dp).zIndex(1f).graphicsLayer{
                if(entranceProgress!=null){
                    val ent=evaluateDockEntrance(entranceProgress())
                    alpha=ent.centerIconsPop
                    val s=0.74f+0.26f*ent.centerIconsPop
                    scaleX=s;scaleY=s
                    translationY=(1f-ent.pillRise)*22f*density
                }
            },
            selected=calendarSelected&&primarySelected,onClick=onCalendar,
            rippleTriggerKey=rippleTriggerKey,rippleDelayMs=190L,
        )
        if(showSatellites){
            DockAction(
                name="edit",label="Modifica turni",
                modifier=Modifier.offset{
                    val cp=entranceProgress?.let{evaluateDockEntrance(it()).metaballDetach}?:progress.value
                    IntOffset(((left-width/2-71*scale*smooth(.06f,.96f,cp)).dp).roundToPx(),0)
                }.size(44.dp).graphicsLayer{
                    if(entranceProgress!=null){
                        val ent=evaluateDockEntrance(entranceProgress())
                        alpha=ent.leftSatelliteAlpha
                        scaleX=ent.leftSatelliteScale;scaleY=ent.leftSatelliteScale
                        translationY=(1f-ent.pillRise)*22f*density
                    }else{
                        alpha=smooth(0.58f,0.88f,progress.value)
                        val satScale=0.62f+0.38f*smooth(0.54f,0.90f,progress.value)
                        scaleX=satScale;scaleY=satScale
                    }
                },
                selected=false,onClick=onEdit,enabled=calendarSelected,
                rippleTriggerKey=rippleTriggerKey,rippleDelayMs=0L,
            )
            DockAction(
                name="clock",label="Turni e lavori",
                modifier=Modifier.offset{
                    val cp=entranceProgress?.let{evaluateDockEntrance(it()).metaballDetach}?:progress.value
                    IntOffset(((right-width/2+71*scale*smooth(.06f,.96f,cp)).dp).roundToPx(),0)
                }.size(44.dp).graphicsLayer{
                    if(entranceProgress!=null){
                        val ent=evaluateDockEntrance(entranceProgress())
                        alpha=ent.rightSatelliteAlpha
                        scaleX=ent.rightSatelliteScale;scaleY=ent.rightSatelliteScale
                        translationY=(1f-ent.pillRise)*22f*density
                    }else{
                        alpha=smooth(0.58f,0.88f,progress.value)
                        val satScale=0.62f+0.38f*smooth(0.54f,0.90f,progress.value)
                        scaleX=satScale;scaleY=satScale
                    }
                },
                selected=false,onClick=onModels,enabled=calendarSelected,
                rippleTriggerKey=rippleTriggerKey,rippleDelayMs=285L,
            )
        }
    }
}
@Composable
fun TurniNavRail(
    calendarSelected: Boolean,
    statisticsSelected: Boolean,
    editModeActive: Boolean,
    modelsSelected: Boolean,
    settingsSelected: Boolean,
    onCalendar: () -> Unit,
    onStatistics: () -> Unit,
    onEdit: () -> Unit,
    onModels: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val primarySelected = calendarSelected || statisticsSelected
    val indicatorOffset by animateDpAsState(
        targetValue = if (calendarSelected) 0.dp else 56.dp,
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 360f),
        label = "railPrimaryIndicator",
    )
    val primaryAlpha by animateFloatAsState(
        targetValue = if (primarySelected) 1f else 0f,
        animationSpec = tween(220),
        label = "railPrimaryAlpha",
    )
    Column(
        modifier = modifier
            .width(88.dp)
            .fillMaxHeight()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 12.dp, end = 8.dp, top = 12.dp, bottom = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(64.dp)
                    .clip(RoundedCornerShape(32.dp))
                    .background(DockBody)
                    .padding(vertical = 6.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                Box(
                    Modifier
                        .offset { IntOffset(0, indicatorOffset.roundToPx()) }
                        .size(52.dp)
                        .graphicsLayer { alpha = primaryAlpha }
                        .clip(CircleShape)
                        .background(DockSelected),
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    RailAction(
                        name = "calendar",
                        label = "Calendario",
                        selected = calendarSelected,
                        onClick = onCalendar,
                        modifier = Modifier.size(52.dp),
                    )
                    RailAction(
                        name = "report",
                        label = "Statistiche",
                        selected = statisticsSelected,
                        onClick = onStatistics,
                        modifier = Modifier.size(52.dp),
                    )
                }
            }
            Column(
                modifier = Modifier
                    .width(64.dp)
                    .clip(RoundedCornerShape(32.dp))
                    .background(DockBody)
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                RailAction(
                    name = "edit",
                    label = "Modifica turni",
                    selected = editModeActive,
                    onClick = onEdit,
                    showSelectedCircle = true,
                    modifier = Modifier.size(52.dp),
                )
                RailAction(
                    name = "clock",
                    label = "Turni e lavori",
                    selected = modelsSelected,
                    onClick = onModels,
                    showSelectedCircle = true,
                    modifier = Modifier.size(52.dp),
                )
            }
        }
        Spacer(Modifier.weight(1f))
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(DockBody),
            contentAlignment = Alignment.Center,
        ) {
            RailAction(
                name = "settings",
                label = "Impostazioni",
                selected = settingsSelected,
                onClick = onSettings,
                showSelectedCircle = true,
                modifier = Modifier.size(52.dp),
            )
        }
    }
}

@Composable
private fun RailAction(
    name: String,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showSelectedCircle: Boolean = false,
) {
    val motion = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val circleAlpha by animateFloatAsState(
        targetValue = if (showSelectedCircle && selected) 1f else 0f,
        animationSpec = tween(220),
        label = "railActionCircle",
    )
    Box(
        modifier
            .clip(CircleShape)
            .bouncyClickable {
                scope.launch {
                    motion.stop()
                    motion.snapTo(0f)
                    motion.animateTo(1f, tween(if (name == "clock") 760 else 720, easing = FastOutSlowInEasing))
                    motion.snapTo(0f)
                }
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        if (showSelectedCircle) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = circleAlpha }
                    .clip(CircleShape)
                    .background(DockSelected),
            )
        }
        SiteIconMotion(name, label, Modifier.size(23.dp), if (selected) DockOnSelected else DockInk) { motion.value }
    }
}

@Composable
private fun DockAction(
    name:String,
    label:String,
    modifier:Modifier,
    selected:Boolean,
    onClick:()->Unit,
    enabled:Boolean=true,
    rippleTriggerKey:Int=0,
    rippleDelayMs:Long=0L,
){
    val motion=remember{Animatable(0f)};val scope=rememberCoroutineScope()
    LaunchedEffect(rippleTriggerKey){
        if(rippleTriggerKey>0){
            if(rippleDelayMs>0L)delay(rippleDelayMs)
            motion.stop();motion.snapTo(0f)
            motion.animateTo(1f,tween(if(name=="clock")760 else 700,easing=FastOutSlowInEasing))
            motion.snapTo(0f)
        }
    }
    Box(modifier.clip(CircleShape).bouncyClickable(enabled=enabled){scope.launch{motion.stop();motion.snapTo(0f);motion.animateTo(1f,tween(if(name=="clock")760 else 720,easing=FastOutSlowInEasing));motion.snapTo(0f)};onClick()},contentAlignment=Alignment.Center){
        SiteIconMotion(name,label,Modifier.size(23.dp),if(selected)DockOnSelected else DockInk){motion.value}
    }
}
