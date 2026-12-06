package it.repcountergym

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sqrt

private val Bg = Color.Black
private val Panel = Color(0xFF151515)
private val Green = Color(0xFF42D68A)
private val Blue = Color(0xFF55A8FF)
private val Yellow = Color(0xFFFFC857)
private val Red = Color(0xFFFF5D5D)

data class ExerciseProfile(val name: String, val concentric: Float, val eccentric: Float) {
    companion object {
        val all = listOf(
            ExerciseProfile("Chest press", 1.5f, 2.5f),
            ExerciseProfile("Lat machine", 1.5f, 2.5f),
            ExerciseProfile("Leg press", 1.5f, 3.0f),
            ExerciseProfile("Leg extension", 1.5f, 2.5f),
            ExerciseProfile("Leg curl", 1.5f, 2.5f),
            ExerciseProfile("Shoulder press", 1.5f, 2.5f)
        )
    }
}

class MainActivity : ComponentActivity(), SensorEventListener {
    private lateinit var sensorManager: SensorManager
    private var linearSensor: Sensor? = null
    private var usingRawAccel = false
    private val gravity = FloatArray(3)
    private val lin = FloatArray(3)
    private var active by mutableStateOf(false)
    private var reps by mutableIntStateOf(0)
    private var phase by mutableStateOf("PRONTO")
    private var phaseColor by mutableStateOf(Color.Gray)
    private var phaseSeconds by mutableFloatStateOf(0f)
    private var lastHalf by mutableFloatStateOf(0f)
    private var status by mutableStateOf("Fissa il telefono alla parte mobile")
    private var sensitivity by mutableFloatStateOf(1.0f)
    private var profile by mutableStateOf(ExerciseProfile.all[0])
    private var dominantAxis = 0
    private var axisVariance = FloatArray(3)
    private var axisSamples = 0
    private var chosenAxis = 0
    private var smooth = 0f
    private var previous = 0f
    private var lastCross = 0L
    private var lastPositiveCross = 0L
    private var lastNegativeCross = 0L
    private var lastCount = 0L
    private var cycleStart = 0L
    private var halfStart = 0L
    private var positiveSeen = false
    private var negativeSeen = false
    private var upDuration = 0f
    private var downDuration = 0f
    // Stima posizione (doppia integrazione con perdita + scala automatica): indicativa, non misura in cm
    private var lastTs = 0L
    private var vel = 0f
    private var pos = 0f
    private var posMin = 0f
    private var posMax = 0f
    private var barReal by mutableFloatStateOf(0f)
    private var invert by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        linearSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
        if (linearSensor == null) {
            linearSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            usingRawAccel = true
            status = "Sensore lineare non disponibile: uso accelerometro"
        }
        setContent { RepCounterScreen() }
    }

    override fun onResume() {
        super.onResume()
        linearSensor?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    override fun onPause() {
        super.onPause()
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!active || event.values.size < 3) return
        val now = event.timestamp
        val v: FloatArray = if (usingRawAccel) {
            // Filtro passa-alto: rimuove la gravità dall'accelerometro grezzo
            for (i in 0..2) {
                gravity[i] = 0.9f * gravity[i] + 0.1f * event.values[i]
                lin[i] = event.values[i] - gravity[i]
            }
            lin
        } else event.values
        if (axisSamples < 80) {
            for (i in 0..2) axisVariance[i] += v[i] * v[i]
            axisSamples++
            if (axisSamples == 80) chosenAxis = axisVariance.indices.maxByOrNull { axisVariance[it] } ?: 0
            status = "Calibrazione movimento…"
            return
        }

        // A low-pass filter smooths sensor noise. The dominant axis is selected during the first seconds.
        val raw = v[chosenAxis]
        smooth = 0.72f * smooth + 0.28f * raw
        val threshold = 0.35f * sensitivity
        val crossedUp = previous <= threshold && smooth > threshold
        val crossedDown = previous >= -threshold && smooth < -threshold
        val minHalfNanos = 350_000_000L
        val minRepNanos = 900_000_000L

        if (crossedUp) {
            positiveSeen = true
            val elapsed = if (halfStart != 0L) (now - halfStart) / 1e9f else 0f
            if (negativeSeen && elapsed > 0.25f) {
                downDuration = elapsed
                halfStart = now
                negativeSeen = false
                phase = "SALITA"
                phaseColor = Green
                phaseSeconds = upDuration
            } else if (halfStart == 0L) halfStart = now
            lastPositiveCross = now
        }
        if (crossedDown) {
            negativeSeen = true
            val elapsed = if (halfStart != 0L) (now - halfStart) / 1e9f else 0f
            if (positiveSeen && elapsed > 0.25f) {
                upDuration = elapsed
                if (lastCount == 0L || now - lastCount >= minRepNanos) {
                    reps++
                    vibrate()
                    lastCount = now
                }
                halfStart = now
                positiveSeen = false
                phase = "DISCESA"
                phaseColor = Blue
                phaseSeconds = downDuration
            } else if (halfStart == 0L) halfStart = now
            lastNegativeCross = now
        }
        updatePosition(now)
        previous = smooth
        status = "Sensore attivo • asse ${chosenAxis + 1}"
    }

    private fun updatePosition(now: Long) {
        val dt = if (lastTs == 0L) 0f else ((now - lastTs) / 1e9f).coerceIn(0f, 0.05f)
        lastTs = now
        val a = if (abs(smooth) < 0.08f) 0f else smooth   // banda morta contro la deriva
        vel = 0.985f * vel + a * dt
        pos = 0.99f * pos + vel * dt
        posMax = maxOf(pos, 0.997f * posMax + 0.003f * pos)
        posMin = minOf(pos, 0.997f * posMin + 0.003f * pos)
        val range = maxOf(posMax - posMin, 0.02f)
        var n = ((pos - posMin) / range).coerceIn(0f, 1f)
        if (invert) n = 1f - n
        barReal = 0.6f * barReal + 0.4f * n
    }

    private fun vibrate() {
        try {
            val vibrator: Vibrator = if (android.os.Build.VERSION.SDK_INT >= 31) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                (getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)
            }
            vibrator.vibrate(VibrationEffect.createOneShot(35, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Exception) {}
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun resetDetector() {
        reps = 0; phase = "PRONTO"; phaseColor = Color.Gray; phaseSeconds = 0f
        axisVariance = FloatArray(3); axisSamples = 0; chosenAxis = 0
        smooth = 0f; previous = 0f; halfStart = 0L; lastCount = 0L
        positiveSeen = false; negativeSeen = false; upDuration = 0f; downDuration = 0f
        lastTs = 0L; vel = 0f; pos = 0f; posMin = 0f; posMax = 0f; barReal = 0f
    }

    /** Posizione ideale 0..1 al tempo t: spinta (coseno), pausa, ritorno, pausa. */
    private fun idealPos(t: Float, p: ExerciseProfile): Float {
        val pause = 0.5f
        val cycle = p.concentric + pause + p.eccentric + pause
        var x = t % cycle
        if (x < p.concentric) return ((1 - cos(PI * x / p.concentric)) / 2).toFloat()
        x -= p.concentric
        if (x < pause) return 1f
        x -= pause
        if (x < p.eccentric) return ((1 + cos(PI * x / p.eccentric)) / 2).toFloat()
        return 0f
    }

    @Composable
    private fun RepCounterScreen() {
        var selected by remember { mutableStateOf(profile.name) }
        var showSettings by remember { mutableStateOf(false) }
        var recovery by remember { mutableIntStateOf(60) }
        var remaining by remember { mutableIntStateOf(60) }
        var guide by remember { mutableFloatStateOf(0f) }
        LaunchedEffect(active) {
            if (active) {
                val start = withFrameNanos { it }
                while (true) withFrameNanos { t -> guide = idealPos((t - start) / 1e9f, profile) }
            } else guide = 0f
        }
        Surface(Modifier.fillMaxSize(), color = Bg) {
            Column(
                Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("REPCOUNTER GYM", color = Color.LightGray, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(if (active) "● SENSORE ATTIVO" else "● IN PAUSA", color = if (active) Green else Color.Gray, fontSize = 11.sp)
                }
                if (!active) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("SCEGLI ESERCIZIO", color = Color.Gray, fontSize = 12.sp)
                        ExerciseProfile.all.forEach { p ->
                            Row(
                                Modifier.fillMaxWidth().background(if (p.name == selected) Panel else Bg, RoundedCornerShape(12.dp))
                                    .clickable { selected = p.name; profile = p; resetDetector() }.padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(p.name, color = Color.White, fontSize = 16.sp)
                                Text("${p.concentric}s / ${p.eccentric}s", color = Color.Gray, fontSize = 13.sp)
                            }
                        }
                        Text("Tempi indicativi: personalizzabili nella prossima versione", color = Color.Gray, fontSize = 11.sp)
                    }
                } else {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(reps.toString(), color = Color.White, fontSize = 104.sp, fontWeight = FontWeight.Light)
                                Text("RIPETIZIONI", color = Color.Gray, fontSize = 13.sp, letterSpacing = 3.sp)
                            }
                            val near = abs(barReal - guide) < 0.2f
                            MotionBar("TU", barReal, if (near) Green else Yellow)
                            Spacer(Modifier.width(12.dp))
                            MotionBar("GUIDA", guide, Blue)
                        }
                        Spacer(Modifier.height(24.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            MetricCard("FASE", phase, phaseColor, Modifier.weight(1f))
                            MetricCard("TEMPO FASE", if (phaseSeconds > 0) String.format(java.util.Locale.ITALY, "%.1f s", phaseSeconds) else "--", Color.White, Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(18.dp))
                        Text("RIFERIMENTO", color = Color.Gray, fontSize = 11.sp)
                        Text("Salita ${profile.concentric}s  •  Discesa ${profile.eccentric}s", color = Color.White, fontSize = 14.sp)
                        val current = if (phase == "SALITA") upDuration else downDuration
                        val target = if (phase == "SALITA") profile.concentric else profile.eccentric
                        val feedback = when {
                            current <= 0f -> "In attesa del movimento"
                            current < target * 0.75f -> "Troppo veloce"
                            current > target * 1.25f -> "Più lento del riferimento"
                            else -> "Ritmo nel riferimento"
                        }
                        Text(feedback, color = when {
                            current <= 0f -> Color.Gray
                            current < target * .75f -> Yellow
                            current > target * 1.25f -> Yellow
                            else -> Green
                        }, fontSize = 13.sp)
                    }
                }
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(status, color = Color.Gray, fontSize = 11.sp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                if (!active) { profile = ExerciseProfile.all.first { it.name == selected }; resetDetector(); active = true }
                                else { active = false; phase = "IN PAUSA" }
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = if (active) Color(0xFF333333) else Green, contentColor = if (active) Color.White else Color.Black)
                        ) { Text(if (active) "PAUSA" else "AVVIA") }
                        OutlinedButton(onClick = { active = false; resetDetector(); status = "Serie azzerata" }, modifier = Modifier.weight(1f)) { Text("AZZERA", color = Color.White) }
                    }
                    if (active) {
                        Text("Sensibilità", color = Color.Gray, fontSize = 11.sp)
                        Slider(value = sensitivity, onValueChange = { sensitivity = it }, valueRange = 0.5f..2.0f, colors = SliderDefaults.colors(thumbColor = Green, activeTrackColor = Green))
                        TextButton(onClick = { invert = !invert }) {
                            Text(if (invert) "Verso barra: invertito (tocca per normale)" else "La barra va al contrario? Tocca per invertire", color = Color.Gray, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun MotionBar(label: String, value: Float, tint: Color) {
        val h = 220f; val knob = 16f
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.width(34.dp).height(h.dp).background(Panel, RoundedCornerShape(10.dp))) {
                Box(
                    Modifier.offset(y = ((1f - value.coerceIn(0f, 1f)) * (h - knob)).dp)
                        .padding(horizontal = 4.dp).fillMaxWidth().height(knob.dp)
                        .background(tint, RoundedCornerShape(6.dp))
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(label, color = Color.Gray, fontSize = 10.sp)
        }
    }

    @Composable
    private fun MetricCard(label: String, value: String, tint: Color, modifier: Modifier) {
        Column(modifier.background(Panel, RoundedCornerShape(14.dp)).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, color = Color.Gray, fontSize = 10.sp)
            Spacer(Modifier.height(6.dp))
            Text(value, color = tint, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
    }
}
