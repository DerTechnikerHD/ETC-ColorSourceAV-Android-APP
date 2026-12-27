package io.github.dertechnikerhd.colorsourceremote

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val Tab.label
    get() = when (this) {
        Tab.Channels -> R.string.tab_channels
        Tab.Stage -> R.string.tab_stage
        Tab.Playbacks -> R.string.tab_playbacks
        Tab.Cues -> R.string.tab_cues
        Tab.Console -> R.string.tab_console
    }

@Composable
fun RemoteApp(state: RemoteState, actions: RemoteActions) {
    var control by rememberSaveable { mutableStateOf(Control.Level) }
    var speed by rememberSaveable { mutableStateOf(Speed.Normal) }
    val regler = Regler(control, { control = it }, speed, { speed = it })
    BoxWithConstraints(Modifier.fillMaxSize().background(Pult.Surface).safeDrawingPadding()) {
        // Quer oder Tablet: Navigation an die Seite, Regler neben das Raster
        val wide = maxWidth >= 600.dp
        // Pan und Tilt brauchen beide Ränder für die Daumen, die Navigation macht so lange Platz
        val aiming = wide && control == Control.Position && state.connected && (state.tab == Tab.Channels || state.tab == Tab.Stage)
        if (wide) Row(Modifier.fillMaxSize()) {
            if (!aiming) Column(Modifier.width(92.dp).fillMaxHeight(), Arrangement.SpaceEvenly) {
                Tab.entries.forEach { NavItem(it, state.tab == it, side = true, Modifier.weight(1f).fillMaxWidth()) { actions.open(it) } }
            }
            Column(Modifier.weight(1f)) {
                Row(Modifier.fillMaxWidth().padding(8.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                    ShowName(state, Modifier.weight(1f))
                    MasterKeys(state, actions, Modifier.width(100.dp))
                }
                if (aiming) Box(Modifier.weight(1f).fillMaxWidth().background(Pult.Housing)) {
                    AimScreen(state, actions, speed, { speed = it }) { control = Control.Level }
                } else Page(state, actions, wide = true, regler, Modifier.weight(1f))
            }
        } else Column(Modifier.fillMaxSize()) {
            ShowName(state, Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp))
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 8.dp), Arrangement.spacedBy(6.dp)) {
                MasterKeys(state, actions, Modifier.weight(1f))
            }
            Page(state, actions, wide = false, regler, Modifier.weight(1f))
            Row(Modifier.fillMaxWidth().height(64.dp)) {
                Tab.entries.forEach { NavItem(it, state.tab == it, side = false, Modifier.weight(1f).fillMaxHeight()) { actions.open(it) } }
            }
        }
    }
}

@Composable
private fun Page(state: RemoteState, actions: RemoteActions, wide: Boolean, regler: Regler, modifier: Modifier) {
    Box(modifier.fillMaxWidth().background(Pult.Housing)) {
        when {
            state.tab == Tab.Console -> ConsoleScreen(state, actions)
            !state.connected -> Offline(state, actions)
            state.tab == Tab.Channels -> ChannelsScreen(state, actions, wide, regler)
            state.tab == Tab.Stage -> StageScreen(state, actions, wide, regler)
            state.tab == Tab.Playbacks -> PlaybacksScreen(state, actions)
            else -> CuesScreen(state, actions)
        }
    }
}

@Composable
private fun ShowName(state: RemoteState, modifier: Modifier) {
    Row(modifier, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        val color = if (state.connected) Pult.Green else Pult.Red
        val info = stringResource(if (state.connected) R.string.connected else R.string.not_connected)
        Box(Modifier.size(12.dp).semantics { contentDescription = info }.drawBehind { drawCircle(color) })
        Text(
            when {
                !state.connected -> stringResource(R.string.no_console)
                state.status.show.isEmpty() -> stringResource(R.string.unnamed_show)
                else -> state.status.show
            },
            style = MaterialTheme.typography.titleLarge, color = Pult.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MasterKeys(state: RemoteState, actions: RemoteActions, modifier: Modifier) {
    val s = state.status
    val on = state.connected
    val small = MaterialTheme.typography.bodyMedium
    Key(stringResource(R.string.audio_off), { actions.send("cs/key/audiomute") }, modifier, active = on && s.audioMuted, enabled = on, style = small)
    Key(stringResource(R.string.video_off), { actions.send("cs/key/videooff") }, modifier, active = on && s.videoOff, enabled = on, style = small)
    Key(stringResource(R.string.pause), { actions.send("cs/key/mediapause") }, modifier, active = on && s.mediaPaused, enabled = on, style = small)
    Key(stringResource(R.string.blackout), { actions.send("cs/key/blackout") }, modifier, color = Pult.RedDim, active = on && s.blackout, activeColor = Pult.Red, enabled = on, style = small)
}

@Composable
private fun NavItem(tab: Tab, active: Boolean, side: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val ink = if (active) Pult.Amber else Pult.TextDim
    Column(
        modifier
            .background(if (active) Pult.Key else Pult.Surface)
            .drawBehind {
                val w = 3.dp.toPx()
                if (active) drawRect(Pult.Amber, size = if (side) Size(w, size.height) else Size(size.width, w))
            }
            .selectable(active, role = Role.Tab, onClick = onClick),
        Arrangement.spacedBy(5.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(24.dp).drawBehind { icon(tab, ink) })
        FitText(stringResource(tab.label), if (active) Pult.Text else Pult.TextDim, MaterialTheme.typography.labelMedium)
    }
}

/** Symbole aus der Pultwelt, auf einem 24er-Raster gezeichnet. */
private fun DrawScope.icon(tab: Tab, c: Color) {
    val u = size.width / 24
    fun bar(x: Float, y: Float, w: Float, h: Float, a: Float = 1f) = drawRect(c, Offset(x * u, y * u), Size(w * u, h * u), a)
    when (tab) {
        Tab.Channels -> for (x in 0..2) for (y in 0..2) bar(2f + x * 7.2f, 2f + y * 7.2f, 5.6f, 5.6f, if ((x + y) % 2 == 0) 1f else .5f)
        Tab.Stage -> {
            bar(8f, 2f, 8f, 5f)
            drawPath(Path().apply { moveTo(8.5f * u, 9 * u); lineTo(15.5f * u, 9 * u); lineTo(22 * u, 22 * u); lineTo(2 * u, 22 * u); close() }, c, .65f)
        }
        Tab.Playbacks -> listOf(13f, 5f, 9f).forEachIndexed { i, y -> bar(4.2f + i * 7, 2f, 1.6f, 20f, .5f); bar(2f + i * 7, y, 6f, 4f) }
        Tab.Cues -> for (i in 0..2) { bar(2f, 3f + i * 7, 4f, 4f); bar(8f, 3f + i * 7, 14f, 4f, if (i == 1) 1f else .5f) }
        Tab.Console -> { bar(2f, 5f, 20f, 9f, .5f); bar(2f, 16f, 20f, 4f); for (i in 0..3) bar(4f + i * 4.4f, 8f, 2.6f, 3f) }
    }
}
