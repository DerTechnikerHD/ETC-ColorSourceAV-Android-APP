package io.github.dertechnikerhd.colorsourceremote

import androidx.annotation.StringRes
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Schritte an die Konsole pro voller Raddrehung. Am echten Pult noch abzustimmen. */
enum class Speed(@StringRes val label: Int, val steps: Int) { Fine(R.string.speed_fine, 24), Normal(R.string.speed_normal, 96), Fast(R.string.speed_fast, 360) }

private const val NOTCH = 15f   // Grad je Raste

/** Winkelunterschied auf dem kürzesten Weg, auch über die Nahtstelle bei 180° hinweg. */
fun turn(from: Float, to: Float): Float = ((to - from + 540f) % 360f) - 180f

/**
 * Endlosrad wie der Encoder am Pult: Daumen auflegen und kreisen, im Uhrzeigersinn ist plus.
 * Jedes Rad verfolgt nur seinen eigenen Finger, beide lassen sich gleichzeitig drehen.
 */
@Composable
fun Wheel(name: String, size: Dp, speed: Speed, enabled: Boolean, onStep: (Int) -> Unit) {
    var angle by remember { mutableFloatStateOf(-90f) }
    var held by remember { mutableStateOf(false) }
    val step by rememberUpdatedState(onStep)
    val stepAngle by rememberUpdatedState(360f / speed.steps)
    val haptic = LocalHapticFeedback.current
    val title = stringResource(R.string.wheel, name)
    val plus = stringResource(R.string.wheel_plus, name)
    val minus = stringResource(R.string.wheel_minus, name)

    Box(
        Modifier
            .size(size)
            .systemGestureExclusion()   // sonst löst der Daumen am Rand die Zurück-Geste aus
            .semantics {
                contentDescription = title
                if (enabled) customActions = listOf(
                    CustomAccessibilityAction(plus) { step(1); true },
                    CustomAccessibilityAction(minus) { step(-1); true },
                )
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val middle = Offset(this.size.width / 2f, this.size.height / 2f)
                val dead = this.size.width * .1f   // nahe der Mitte springt der Winkel
                fun direction(p: Offset) = (p - middle).let { if (it.getDistance() < dead) null else atan2(it.y, it.x) * 180f / PI.toFloat() }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    held = true
                    try {
                        var last = direction(down.position)
                        var rest = 0f
                        var notch = 0f
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            change.consume()
                            val now = direction(change.position)
                            if (now != null && last != null) {
                                val d = turn(last, now)
                                angle = (angle + d) % 360f
                                rest += d
                                notch += d
                                val n = (rest / stepAngle).toInt()
                                if (n != 0) { rest -= n * stepAngle; step(n) }
                                if (notch >= NOTCH || notch <= -NOTCH) { notch %= NOTCH; haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick) }
                            }
                            last = now
                        }
                    } finally { held = false }
                }
            }
            .drawBehind {
                val r = this.size.minDimension / 2 - 2.dp.toPx()
                fun at(deg: Float, radius: Float) = (deg * PI.toFloat() / 180f).let { center + Offset(cos(it), sin(it)) * radius }
                drawCircle(if (enabled) Pult.Key else Pult.Surface, r)
                drawCircle(if (held) Pult.Amber else Pult.LineStrong, r, style = Stroke((if (held) 3 else 1).dp.toPx()))
                // Riffelung dreht mit
                for (i in 0 until 24) drawLine(if (enabled) Pult.TextDim else Pult.Line, at(angle + i * NOTCH, r * .97f), at(angle + i * NOTCH, r * .89f), 2.dp.toPx())
                drawCircle(Pult.Housing, r * .42f)
                // Griffmulde
                drawCircle(Pult.Housing, r * .17f, at(angle, r * .66f))
                drawCircle(if (enabled) Pult.Amber else Pult.Line, r * .17f, at(angle, r * .66f), style = Stroke(2.dp.toPx()))
            },
        Alignment.Center,
    ) { Text(name, style = MaterialTheme.typography.titleLarge, color = if (enabled) Pult.Text else Pult.TextDim) }
}

@Composable
fun SpeedKeys(speed: Speed, onSpeed: (Speed) -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Speed.entries.forEach { Key(stringResource(it.label), { onSpeed(it) }, Modifier.weight(1f), active = it == speed, style = MaterialTheme.typography.bodyMedium) }
}

/** Hochformat: beide Räder nebeneinander, eins je Daumen. */
@Composable
fun WheelPair(speed: Speed, onSpeed: (Speed) -> Unit, actions: RemoteActions) {
    SpeedKeys(speed, onSpeed)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val size = min((maxWidth - 12.dp) / 2, 220.dp)
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Wheel("Pan", size, speed, true) { actions.move(it, 0) }
            Wheel("Tilt", size, speed, true) { actions.move(0, it) }
        }
    }
}

/** Querformat: Räder an beiden Rändern, dazwischen weiter Scheinwerfer wählen. */
@Composable
fun AimScreen(state: RemoteState, actions: RemoteActions, speed: Speed, onSpeed: (Speed) -> Unit, onDone: () -> Unit) {
    BackHandler(onBack = onDone)
    val selected = state.selected
    val movers = remember(state.patch) { state.patch.filter { it.moves }.map { it.channel }.toSet() }
    val ready = selected.any { it.number in movers }
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp)) {
        val size = min(min(maxHeight, maxWidth * .31f), 300.dp)
        Row(Modifier.fillMaxSize(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Wheel("Pan", size, speed, ready) { actions.move(it, 0) }
            Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (selected.isEmpty() || ready) selectionText(selected) else stringResource(R.string.no_pan_tilt), Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium, color = if (ready) Pult.Amber else Pult.TextDim, maxLines = 1,
                    )
                    Key(stringResource(R.string.done), onDone, Modifier.widthIn(min = 84.dp))
                }
                SpeedKeys(speed, onSpeed)
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (state.tab == Tab.Stage) StagePlan(state, actions, Modifier.fillMaxSize())
                    else ChannelGrid(state, actions, wide = false, Modifier.fillMaxSize())
                }
            }
            Wheel("Tilt", size, speed, ready) { actions.move(0, it) }
        }
    }
}
