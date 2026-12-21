package com.turni.calendario.alarm

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Snooze
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.turni.calendario.ui.theme.CalendarioTurniTheme
import com.turni.calendario.ui.theme.ObsidianPrimary
import com.turni.calendario.ui.theme.OnBrand
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class ShiftAlarmActivity : ComponentActivity() {
    private var intentRefreshTick by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        setContent {
            CalendarioTurniTheme {
                val activeState by ShiftAlarmService.activeState.collectAsState()
                val currentIntent = remember(intentRefreshTick) { intent }
                var hasSeenRinging by remember { mutableStateOf(activeState.ringing) }

                LaunchedEffect(activeState.ringing) {
                    if (activeState.ringing) {
                        hasSeenRinging = true
                    } else if (hasSeenRinging) {
                        finish()
                    } else {
                        delay(350L)
                        if (!ShiftAlarmService.activeState.value.ringing) {
                            finish()
                        }
                    }
                }

                val shiftName = activeState.shiftName.ifBlank {
                    currentIntent.getStringExtra("shift_name") ?: "Turno"
                }
                val message = activeState.message.ifBlank {
                    currentIntent.getStringExtra("message") ?: "È ora di prepararti"
                }
                val isTest = activeState.isTest || currentIntent.getBooleanExtra("is_test", false)

                fun dismiss() {
                    stopService(Intent(this@ShiftAlarmActivity, ShiftAlarmService::class.java))
                    finish()
                }

                fun snooze() {
                    val snoozeIntent = Intent(this@ShiftAlarmActivity, ShiftAlarmService::class.java).apply {
                        action = ShiftAlarmService.ACTION_SNOOZE
                        putExtra("shift_name", shiftName)
                        putExtra("message", message)
                        putExtra("is_test", isTest)
                    }
                    startService(snoozeIntent)
                    finish()
                }

                BackHandler { dismiss() }

                var now by remember { mutableStateOf(LocalDateTime.now()) }
                LaunchedEffect(Unit) {
                    while (true) {
                        now = LocalDateTime.now()
                        delay(1_000L)
                    }
                }
                val timeText = remember(now.hour, now.minute) {
                    now.format(DateTimeFormatter.ofPattern("HH:mm", Locale.ITALIAN))
                }
                val dateText = remember(now.toLocalDate()) {
                    now.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ITALIAN))
                        .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ITALIAN) else it.toString() }
                }

                val transition = rememberInfiniteTransition(label = "alarmLockscreenMotion")
                val angle by transition.animateFloat(
                    initialValue = -9f,
                    targetValue = 9f,
                    animationSpec = infiniteRepeatable(tween(340, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                    label = "alarmBellAngle",
                )
                val haloScale by transition.animateFloat(
                    initialValue = 0.92f,
                    targetValue = 1.18f,
                    animationSpec = infiniteRepeatable(tween(1_150, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                    label = "alarmHaloScale",
                )
                val haloAlpha by transition.animateFloat(
                    initialValue = 0.24f,
                    targetValue = 0.44f,
                    animationSpec = infiniteRepeatable(tween(1_150, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                    label = "alarmHaloAlpha",
                )

                val lockBackground = Color(0xFF0B0E14)
                val cobaltAccent = ObsidianPrimary
                val haloColor = Color(0xFF3B82F6)
                val tonalSurface = Color(0xFF1A2230)
                val secondaryText = Color(0xFFA6B0C3)

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(lockBackground)
                        .systemBarsPadding()
                        .padding(horizontal = 28.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = if (isTest) "SVEGLIA DI PROVA" else "SVEGLIA TURNISYNC",
                        color = haloColor,
                        fontSize = 12.sp,
                        letterSpacing = 1.6.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = timeText,
                        color = Color.White,
                        fontSize = 56.sp,
                        lineHeight = 60.sp,
                        fontWeight = FontWeight.ExtraBold,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = dateText,
                        color = secondaryText,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                    )

                    Spacer(Modifier.weight(1f))

                    Box(
                        modifier = Modifier.size(176.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(164.dp)
                                .scale(haloScale)
                                .background(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            haloColor.copy(alpha = haloAlpha),
                                            cobaltAccent.copy(alpha = haloAlpha * 0.35f),
                                            Color.Transparent,
                                        ),
                                    ),
                                    shape = CircleShape,
                                ),
                        )
                        Surface(
                            shape = CircleShape,
                            color = tonalSurface,
                            modifier = Modifier.size(108.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.Alarm,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(50.dp)
                                        .rotate(angle),
                                    tint = haloColor,
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(24.dp))
                    Text(
                        text = shiftName,
                        color = Color.White,
                        fontSize = 30.sp,
                        lineHeight = 36.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = message,
                        color = secondaryText,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        textAlign = TextAlign.Center,
                    )

                    Spacer(Modifier.weight(1f))

                    Button(
                        onClick = { dismiss() },
                        shape = RoundedCornerShape(28.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = cobaltAccent,
                            contentColor = OnBrand,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(68.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Stop,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Interrompi sveglia",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    FilledTonalButton(
                        onClick = { snooze() },
                        shape = RoundedCornerShape(24.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = tonalSurface,
                            contentColor = Color.White,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Snooze,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Posticipa 5 min",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intentRefreshTick++
    }
}
