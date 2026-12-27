package io.github.dertechnikerhd.colorsourceremote

import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Farbe des Scheinwerfers, ohne Angabe Glühlampenweiß. */
private val Channel.light: Color
    get() {
        val c = Color(0xFF000000.toInt() or rgb)
        return if (maxOf(c.red, c.green, c.blue) > 10 / 255f) c else Pult.Tungsten
    }

/** Antippen fügt hinzu oder nimmt weg, ganz ohne Strg-Taste. */
private fun toggle(state: RemoteState, actions: RemoteActions, ch: Channel) = actions.send(
    when {
        ch.selected -> "cs/chan/subtract/${ch.number}"
        state.selected.isEmpty() -> "cs/chan/select/${ch.number}"
        else -> "cs/chan/add/${ch.number}"
    }
)

@Composable
fun Offline(state: RemoteState, actions: RemoteActions) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        Text(
            when {
                state.ownIp == null -> stringResource(R.string.offline_wifi)
                state.searching -> stringResource(R.string.offline_searching)
                state.host.isEmpty() -> stringResource(R.string.offline_none)
                state.connecting -> stringResource(R.string.connecting_to, state.host)
                state.problem == Problem.NotAConsole -> stringResource(R.string.status_not_console, state.host)
                else -> stringResource(R.string.offline_no_answer, state.host)
            },
            style = MaterialTheme.typography.titleMedium, color = Pult.Text, textAlign = TextAlign.Center,
        )
        if (state.vpn) Text(stringResource(R.string.hint_vpn), style = MaterialTheme.typography.bodyLarge, color = Pult.Amber, textAlign = TextAlign.Center)
        Key(stringResource(R.string.set_up_console), { actions.open(Tab.Console) }, Modifier.widthIn(min = 240.dp), color = Pult.Amber)
        Key(stringResource(R.string.demo_start), { actions.demo(true) }, Modifier.widthIn(min = 240.dp))
    }
}

// ── Kanäle ───────────────────────────────────────────────────

@Composable
fun ChannelsScreen(state: RemoteState, actions: RemoteActions, wide: Boolean, regler: Regler) =
    WithControls(state, actions, wide, regler) { ChannelGrid(state, actions, wide, it) }

@Composable
fun ChannelGrid(state: RemoteState, actions: RemoteActions, wide: Boolean, modifier: Modifier) {
    val models = remember(state.patch) { state.patch.associate { it.channel to it.model } }
    val shown = if (models.isEmpty()) state.channels else state.channels.filter { it.number in models }
    if (shown.isEmpty()) return Hint(stringResource(R.string.patch_empty), modifier)
    BoxWithConstraints(modifier) {
    val roomy = wide && maxHeight >= 500.dp   // Tablet
    LazyVerticalGrid(
        GridCells.Adaptive(if (roomy) 132.dp else if (wide) 100.dp else 80.dp), Modifier.fillMaxSize(),
        contentPadding = PaddingValues(6.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        items(shown, key = { it.number }) { ch -> ChannelTile(ch, models[ch.number].orEmpty(), if (roomy) 112.dp else 84.dp) { toggle(state, actions, ch) } }
    }
    }
}

@Composable
private fun channelInfo(ch: Channel) = stringResource(if (ch.selected) R.string.channel_info_selected else R.string.channel_info, ch.number, ch.level)

/** Gedämpfte Scheinwerferfarbe: helle Schrift hat damit auf jeder Farbe mindestens 4,5:1. */
internal fun lightFill(light: Color): Color =
    lerp(Pult.Surface, light, if (.30f * light.red + .59f * light.green + .11f * light.blue > .55f) .30f else .43f)

/** Ab 18 % Helligkeit ist dunkle Schrift besser lesbar. */
internal fun textOn(background: Color) = if (background.luminance() > .18f) Pult.OnAmber else Pult.Text

/** Die Kachel ist der Scheinwerfer: Füllhöhe = Helligkeit, Füllfarbe = echte Farbe. */
@Composable
private fun ChannelTile(ch: Channel, model: String, height: Dp, onClick: () -> Unit) {
    val base = if (ch.selected) Pult.AmberDim else Pult.Surface
    val light = ch.light
    val fill = lightFill(light)
    val info = channelInfo(ch)
    Box(
        Modifier
            .height(height)
            .clip(KeyShape)
            .drawBehind {
                drawRect(base)
                if (ch.level > 0) {
                    val top = size.height * (1 - ch.level / 100f)
                    drawRect(fill, Offset(0f, top), Size(size.width, size.height - top))
                    drawRect(light, Offset(0f, top), Size(size.width, 3.dp.toPx()))
                }
            }
            .border(if (ch.selected) 3.dp else 1.dp, if (ch.selected) Pult.Amber else Pult.Line, KeyShape)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = info }
            .padding(horizontal = 8.dp, vertical = 5.dp)
    ) {
        Text("${ch.number}", style = MaterialTheme.typography.titleLarge.copy(shadow = Shadow(Pult.Housing, blurRadius = 14f)), color = if (ch.selected && ch.level < 55) Pult.Amber else Pult.Text)
        Text(model.removePrefix("ColorSource "), Modifier.padding(top = 27.dp), style = MaterialTheme.typography.bodySmall, color = if (ch.level > 0) Pult.Text else Pult.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("${ch.level}", Modifier.align(Alignment.BottomEnd), style = MaterialTheme.typography.titleMedium, color = if (ch.level > 0) Pult.Text else Pult.TextDim)
    }
}

/** Inhalt plus Regler: unten am Handy, rechts auf breiten Schirmen. */
@Composable
private fun WithControls(state: RemoteState, actions: RemoteActions, wide: Boolean, regler: Regler, content: @Composable (Modifier) -> Unit) {
    if (wide) Row(Modifier.fillMaxSize()) {
        content(Modifier.weight(1f).fillMaxHeight())
        Controls(state, actions, regler, Modifier.width(300.dp).fillMaxHeight().background(Pult.Surface).verticalScroll(rememberScrollState()))
    } else Column(Modifier.fillMaxSize()) {
        content(Modifier.weight(1f).fillMaxWidth())
        Controls(state, actions, regler, Modifier.fillMaxWidth().background(Pult.Surface))
    }
}

enum class Control(@StringRes val label: Int) { Level(R.string.level), Colour(R.string.colour), Position(R.string.position) }

/** Was gerade geregelt wird. Liegt über den Seiten, damit es das Drehen des Handys übersteht. */
data class Regler(val control: Control, val onControl: (Control) -> Unit, val speed: Speed, val onSpeed: (Speed) -> Unit)

@Composable
fun selectionText(selected: List<Channel>) = when (selected.size) {
    0 -> stringResource(R.string.tap_channel)
    in 1..4 -> stringResource(if (selected.size == 1) R.string.channel_one else R.string.channel_list, selected.joinToString(", ") { "${it.number}" })
    else -> stringResource(R.string.channel_count, selected.size)
}

@Composable
private fun Controls(state: RemoteState, actions: RemoteActions, regler: Regler, modifier: Modifier) {
    val selected = state.selected
    val movers = remember(state.patch) { state.patch.filter { it.moves }.map { it.channel }.toSet() }

    Column(modifier.padding(10.dp), Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                selectionText(selected),
                Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = if (selected.isEmpty()) Pult.TextDim else Pult.Amber, maxLines = 1,
            )
            if (selected.isEmpty()) {
                val all = state.patch.map { it.channel }.ifEmpty { state.channels.map { it.number } }
                Key(stringResource(R.string.select_all), { actions.send("cs/chan/select/${all.min()}"); actions.send("cs/chan/thru/${all.max()}") }, enabled = all.isNotEmpty())
            } else Key(stringResource(R.string.clear_selection), { actions.send("cs/key/clearselection") })
        }
        if (selected.isEmpty()) return@Column

        val choices = Control.entries.filter { it != Control.Position || selected.any { c -> c.number in movers } }
        val current = if (regler.control in choices) regler.control else Control.Level
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            choices.forEach { c -> Key(stringResource(c.label), { regler.onControl(c) }, Modifier.weight(1f), active = c == current, style = MaterialTheme.typography.bodyMedium) }
        }
        when (current) {
            Control.Level -> LevelControl(selected, actions)
            Control.Colour -> ColourControl(selected, actions)
            Control.Position -> WheelPair(regler.speed, regler.onSpeed, actions)
        }
    }
}

/** Waagerechter Fader, groß genug für den Daumen. value 0..1 */
@Composable
private fun Fader(label: String, value: Float, track: Brush, thumb: Color, fill: Boolean, onChange: (Float) -> Unit) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val change by rememberUpdatedState(onChange)
    val v = (dragging ?: value).coerceIn(0f, 1f)
    // Nach dem Loslassen den Wert halten, bis die Konsole ihn bestätigt hat
    LaunchedEffect(dragging) { if (dragging != null) { kotlinx.coroutines.delay(900); dragging = null } }
    Box(
        Modifier
            .fillMaxWidth().height(56.dp).clip(KeyShape).background(Pult.Key)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(v, 0f..1f)
                setProgress { dragging = it; change(it); true }
            }
            .pointerInput(Unit) { detectTapGestures { val x = (it.x / size.width).coerceIn(0f, 1f); dragging = x; change(x) } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { p, _ -> p.consume(); val x = (p.position.x / size.width).coerceIn(0f, 1f); dragging = x; change(x) }
            }
            .drawBehind {
                drawRect(track, size = if (fill) Size(size.width * v, size.height) else size)
                val w = 6.dp.toPx()
                val x = (size.width - w) * v
                drawRect(Pult.Housing, Offset(x - 2.dp.toPx(), 0f), Size(w + 4.dp.toPx(), size.height))
                drawRect(thumb, Offset(x, 0f), Size(w, size.height))
            }
    )
}

@Composable
private fun LevelControl(selected: List<Channel>, actions: RemoteActions) {
    val level = selected.maxOf { it.level }
    val light = selected.first().light
    fun set(v: Int) = actions.slide("level", "cs/chan/at/$v")
    Fader(stringResource(R.string.level), level / 100f, Brush.horizontalGradient(listOf(lerp(Pult.Key, light, .25f), light)), Pult.Text, fill = true) { set((it * 100).roundToInt()) }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(0, 25, 50, 75, 100).forEach { v ->
            val t = when (v) { 0 -> stringResource(R.string.level_off); 100 -> stringResource(R.string.level_full); else -> stringResource(R.string.percent, v) }
            Key(t, { set(v) }, Modifier.weight(1f), active = level == v, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ColourControl(selected: List<Channel>, actions: RemoteActions) {
    val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(selected.first().rgb or 0xFF000000.toInt(), it) }
    // Beim Ziehen gilt der eigene Wert, die Konsole meldet leicht gerundet zurück
    var hue by remember(selected.map { it.number }) { mutableFloatStateOf(hsv[0]) }
    var sat by remember(selected.map { it.number }) { mutableFloatStateOf(hsv[1]) }
    fun set() = actions.slide("colour", "cs/color/hs/${hue.roundToInt().coerceIn(0, 359)}/${(sat * 100).roundToInt()}")
    val rainbow = remember { Brush.horizontalGradient((0..12).map { Color.hsv(it * 30f % 360, 1f, 1f) }) }
    Fader(stringResource(R.string.hue), hue / 359f, rainbow, Color.White, fill = false) { hue = it * 359; if (sat < .05f) sat = 1f; set() }
    Fader(stringResource(R.string.saturation), sat, Brush.horizontalGradient(listOf(Color.White, Color.hsv(hue.coerceIn(0f, 359f), 1f, 1f))), Color.White, fill = false) { sat = it; set() }
}

@Composable
private fun Hint(text: String, modifier: Modifier = Modifier.fillMaxSize()) = Box(modifier.padding(24.dp), Alignment.Center) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = Pult.TextDim, textAlign = TextAlign.Center)
}

// ── Bühne ────────────────────────────────────────────────────

@Composable
fun StageScreen(state: RemoteState, actions: RemoteActions, wide: Boolean, regler: Regler) {
    var list by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(8.dp), Arrangement.spacedBy(6.dp)) {
            Key(stringResource(R.string.stage_plan), { list = false }, Modifier.weight(1f), active = !list)
            Key(stringResource(R.string.patch_list), { list = true }, Modifier.weight(1f), active = list)
        }
        if (state.patch.isEmpty()) Hint(stringResource(R.string.patch_empty))
        else if (list) PatchList(state.patch)
        else WithControls(state, actions, wide, regler) { StagePlan(state, actions, it) }
    }
}

@Composable
fun StagePlan(state: RemoteState, actions: RemoteActions, modifier: Modifier) {
    val channels = remember(state.channels) { state.channels.associateBy { it.number } }
    // Ein Kreis je Kanal. Kennt die Konsole Plätze, bleiben Kanäle ohne Platz weg.
    val placed = remember(state.patch) { state.patch.distinctBy { it.channel }.let { all -> if (all.any { it.cell != null }) all.filter { it.cell != null } else all } }
    val cells = placed.mapNotNull { it.cell }
    BoxWithConstraints(modifier.padding(8.dp)) {
        val icon = if (maxWidth < 440.dp) 42.dp else 56.dp
        // Leere Ränder des Rasters weglassen. Passt es dann noch nicht, lässt sich der Plan schieben.
        val top = cells.minOfOrNull { it.row } ?: 0
        val left = cells.minOfOrNull { it.column } ?: 0
        val rows = cells.maxOfOrNull { it.row - top + 1 } ?: 1
        val columns = cells.maxOfOrNull { it.column - left + 1 } ?: 1
        val width = max(maxWidth, (icon + 2.dp) * columns)
        val height = max(maxHeight, (icon + 2.dp) * rows)
        Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState()).verticalScroll(rememberScrollState())) {
        Box(Modifier.size(width, height)) {
        placed.forEach { f ->
            val ch = channels[f.channel] ?: return@forEach
            val x = f.cell?.let { width / columns * (it.column - left + .5f) - icon / 2 } ?: ((width - icon) * f.x)
            val y = f.cell?.let { height / rows * (it.row - top + .5f) - icon / 2 } ?: ((height - icon) * f.y)
            val bg = lerp(Pult.Surface, ch.light, ch.level / 100f)
            val info = channelInfo(ch)
            Box(
                Modifier
                    .offset(x, y)
                    .size(icon).clip(CircleShape).background(bg)
                    .border(if (ch.selected) 4.dp else 1.5.dp, if (ch.selected) Pult.Amber else Pult.LineStrong, CircleShape)
                    .clickable { toggle(state, actions, ch) }
                    .semantics(mergeDescendants = true) { contentDescription = info },
                Alignment.Center,
            ) { Text("${ch.number}", style = MaterialTheme.typography.titleMedium, color = textOn(bg)) }
        }
        }
        }
    }
}

@Composable
private fun PatchList(patch: List<Fixture>) = LazyColumn(Modifier.fillMaxSize()) {
    items(patch) { f ->
        Row(Modifier.fillMaxWidth().ruled().padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${f.channel}", Modifier.width(48.dp), style = MaterialTheme.typography.titleLarge, color = Pult.Text)
            Column(Modifier.weight(1f)) {
                Text(f.model, style = MaterialTheme.typography.bodyLarge, color = Pult.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(f.maker, style = MaterialTheme.typography.bodyMedium, color = Pult.TextDim)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("DMX ${f.dmx}–${f.dmx + f.footprint - 1}", style = MaterialTheme.typography.bodyLarge, color = Pult.Text)
                Text(stringResource(R.string.universe, f.universe), style = MaterialTheme.typography.bodyMedium, color = Pult.TextDim)
            }
        }
    }
}

private fun Modifier.ruled() = drawBehind { drawRect(Pult.Line, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }

// ── Playbacks ────────────────────────────────────────────────

@Composable
fun PlaybacksScreen(state: RemoteState, actions: RemoteActions) = Column(Modifier.fillMaxSize()) {
    Row(Modifier.padding(8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Key(stringResource(R.string.back), { actions.send("cs/playbacks/changePage/-1") }, Modifier.weight(1f))
        Text(stringResource(R.string.page, state.playbackPage), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = Pult.Text, textAlign = TextAlign.Center)
        Key(stringResource(R.string.next), { actions.send("cs/playbacks/changePage/1") }, Modifier.weight(1f))
    }
    val used = state.playbacks.filter { it.used }
    if (used.isEmpty()) Hint(stringResource(R.string.no_playbacks))
    else LazyVerticalGrid(
        GridCells.Adaptive(300.dp), contentPadding = PaddingValues(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Seite im Schlüssel: Ein gehaltener Pegel darf nicht auf die nächste Seite mitwandern
        items(used, key = { "${state.playbackPage}/${it.number}" }) { p ->
            PlaybackRow(p, { actions.slide("playback/${p.number}", playbackLevel(p.number, it)) }) {
                actions.send("cs/playback/${p.number}/activate")   // nur die Helligkeit
                actions.send("cs/playback/${p.number}/execute")    // nur Farbe, Position und der Rest
            }
        }
    }
}

/** Die Konsole erwartet 0.0 bis 1.0, immer mit Punkt. */
fun playbackLevel(number: Int, percent: Int) =
    "cs/playback/$number/level/" + String.format(Locale.ROOT, "%.2f", percent.coerceIn(0, 100) / 100f)

/**
 * Die Zeile ist der Fader. Ziehen verschiebt den Pegel ab seinem jetzigen Stand, er springt nie zum Finger.
 * Antippen tut nichts, und wer eher senkrecht wischt, scrollt die Liste.
 */
@Composable
private fun PlaybackRow(p: Playback, onLevel: (Int) -> Unit, onGo: () -> Unit) {
    var own by remember { mutableStateOf<Float?>(null) }   // gilt vor der Abfrage, die hinterherhinkt
    var held by remember { mutableStateOf(false) }
    val level = own ?: (p.level / 255f)
    val now by rememberUpdatedState(level)
    val change by rememberUpdatedState(onLevel)
    fun set(v: Float) {
        val before = own?.let { (it * 100).roundToInt() }
        own = v
        val percent = (v * 100).roundToInt()
        if (percent != before) change(percent)
    }
    // Nach dem Loslassen den Wert halten, bis die Konsole ihn bestätigt hat
    LaunchedEffect(held, own) { if (!held && own != null) { kotlinx.coroutines.delay(900); own = null } }
    val title = stringResource(R.string.playback_level, p.number, p.name.ifEmpty { stringResource(R.string.unnamed) })
    Row(Modifier.fillMaxWidth().height(68.dp).clip(KeyShape).background(Pult.Surface), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).fillMaxHeight()
                .semantics(mergeDescendants = true) {
                    contentDescription = title
                    progressBarRangeInfo = ProgressBarRangeInfo(level, 0f..1f)
                    setProgress { set(it.coerceIn(0f, 1f)); true }
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()   // hält der Finger gerade die rollende Liste an, zählt er nicht
                        val start = awaitHorizontalTouchSlopOrCancellation(down.id) { c, _ ->
                            val way = c.position - down.position
                            if (abs(way.x) > abs(way.y)) c.consume()
                        } ?: return@awaitEachGesture
                        held = true
                        try {
                            var v = now
                            horizontalDrag(start.id) {
                                v = (v + it.positionChange().x / size.width).coerceIn(0f, 1f)
                                it.consume()
                                set(v)
                            }
                        } finally { held = false }
                    }
                }
                .drawBehind {
                    drawRect(Pult.AmberDim, size = Size(size.width * level, size.height))
                    drawRect(Pult.Amber, Offset(0f, size.height - 5.dp.toPx()), Size(size.width * level, 5.dp.toPx()))
                    val w = 4.dp.toPx()
                    drawRect(Pult.Amber, Offset((size.width - w) * level, 0f), Size(w, size.height))
                }.padding(horizontal = 14.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
        ) {
            Text("${p.number}", style = MaterialTheme.typography.titleLarge, color = Pult.Text)
            Text(p.name.ifEmpty { stringResource(R.string.unnamed) }, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = Pult.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.percent, (level * 100).roundToInt()), style = MaterialTheme.typography.bodyLarge, color = Pult.Text)
        }
        val start = stringResource(R.string.playback_start, p.number)
        Key("GO", onGo, Modifier.width(76.dp).fillMaxHeight().semantics { contentDescription = start }, color = Pult.Go, style = MaterialTheme.typography.titleLarge)
    }
}

// ── Cues ─────────────────────────────────────────────────────

@Composable
fun CuesScreen(state: RemoteState, actions: RemoteActions) = Column(Modifier.fillMaxSize()) {
    val scroll = rememberLazyListState()
    val active = state.cues.indexOfFirst { it.number == state.status.activeCue }
    LaunchedEffect(active) { if (active >= 0) scroll.animateScrollToItem((active - 2).coerceAtLeast(0)) }

    if (state.cues.isEmpty()) Hint(stringResource(R.string.cues_empty), Modifier.weight(1f).fillMaxWidth())
    else LazyColumn(Modifier.weight(1f), scroll) {
        items(state.cues) { cue ->
            val on = cue.number == state.status.activeCue
            val next = cue.number == state.status.pendingCue
            Row(
                Modifier.fillMaxWidth().background(if (on) Pult.AmberDim else Pult.Housing).ruled().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val ink = if (on) Pult.Amber else Pult.Text
                Text(cue.number, Modifier.width(56.dp), style = MaterialTheme.typography.titleLarge, color = ink, maxLines = 1)
                Column(Modifier.weight(1f)) {
                    Text(cue.name.ifEmpty { stringResource(R.string.unnamed) }, style = MaterialTheme.typography.bodyLarge, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (on || next) Text(stringResource(if (on) R.string.cue_running else R.string.cue_next), style = MaterialTheme.typography.bodyMedium, color = Pult.TextDim)
                }
                Text(
                    listOf(R.string.fade_in to cue.fadeIn, R.string.fade_out to cue.fadeOut, R.string.follow to cue.follow)
                        .filter { it.second.isNotEmpty() }.map { stringResource(it.first, it.second) }.joinToString("  "),
                    style = MaterialTheme.typography.bodyMedium, color = Pult.TextDim,
                )
            }
        }
    }
    // Unten, wo der Daumen liegt
    Row(Modifier.background(Pult.Surface).padding(8.dp), Arrangement.spacedBy(8.dp)) {
        Key(stringResource(R.string.back), { actions.send("cs/playback/goback") }, Modifier.weight(1f), height = 76.dp)
        Key("GO", { actions.send("cs/playback/go") }, Modifier.weight(2f), color = Pult.Go, height = 76.dp, style = MaterialTheme.typography.headlineMedium)
        Key(stringResource(R.string.pause), { actions.send("cs/playback/pause") }, Modifier.weight(1f), height = 76.dp)
    }
}

// ── Konsole ──────────────────────────────────────────────────

@Composable
fun ConsoleScreen(state: RemoteState, actions: RemoteActions) {
    val focus = LocalFocusManager.current
    val context = LocalContext.current
    var host by rememberSaveable(state.host) { mutableStateOf(state.host) }
    var port by rememberSaveable(state.port) { mutableStateOf("${state.port}") }
    val portNumber = port.toIntOrNull()?.takeIf { it in 1..65535 }
    val validHost = Regex("""(\d{1,3})(\.\d{1,3}){3}""").matches(host) && host.split('.').all { it.toInt() <= 255 }

    Column(
        Modifier.fillMaxHeight().widthIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(16.dp),
        Arrangement.spacedBy(14.dp),
    ) {
        Text(
            when {
                state.demo -> stringResource(R.string.status_demo)
                state.connected -> stringResource(R.string.status_connected, state.host)
                state.connecting -> stringResource(R.string.connecting_to, state.host)
                state.ownIp == null -> stringResource(R.string.status_no_wifi)
                state.host.isEmpty() -> stringResource(R.string.status_none)
                state.problem == Problem.NotAConsole -> stringResource(R.string.status_not_console, state.host)
                else -> stringResource(R.string.status_no_answer, state.host)
            },
            style = MaterialTheme.typography.titleLarge,
            color = if (state.demo) Pult.Amber else if (state.connected) Pult.Green else Pult.Text,
        )
        if (state.vpn && !state.connected) Text(stringResource(R.string.hint_vpn), style = MaterialTheme.typography.bodyLarge, color = Pult.Amber)
        if (state.demo) Key(stringResource(R.string.demo_end), { actions.demo(false) }, Modifier.fillMaxWidth())

        Key(
            stringResource(if (state.searching) R.string.searching else R.string.search_console), { actions.search() }, Modifier.fillMaxWidth(),
            color = Pult.Amber, enabled = !state.searching && state.ownIp != null, height = 56.dp,
        )
        state.found?.let { found ->
            if (found.isEmpty()) Text(stringResource(R.string.found_none), style = MaterialTheme.typography.bodyLarge, color = Pult.TextDim)
            else if (found.size > 1) Text(stringResource(R.string.found_many), style = MaterialTheme.typography.bodyLarge, color = Pult.TextDim)
            found.forEach { ip -> Key(ip, { actions.connect(ip, state.port) }, Modifier.fillMaxWidth(), active = state.connected && !state.demo && ip == state.host, height = 56.dp) }
        }

        Text(stringResource(R.string.enter_address), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium, color = Pult.Text)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val digits = KeyboardOptions(keyboardType = KeyboardType.Decimal)
            OutlinedTextField(host, { t -> host = t.replace(',', '.').filter { it.isDigit() || it == '.' }.take(15) }, Modifier.weight(2f), label = { Text(stringResource(R.string.ip_address)) }, singleLine = true, keyboardOptions = digits)
            OutlinedTextField(port, { t -> port = t.filter(Char::isDigit).take(5) }, Modifier.weight(1f), label = { Text(stringResource(R.string.port)) }, singleLine = true, isError = portNumber == null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        }
        Key(stringResource(R.string.connect), { focus.clearFocus(); actions.connect(host, portNumber!!) }, Modifier.fillMaxWidth(), enabled = validHost && portNumber != null)
        if (!state.demo) Key(stringResource(R.string.demo_start), { actions.demo(true) }, Modifier.fillMaxWidth())

        Text(stringResource(R.string.report_title), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium, color = Pult.Text)
        Text(stringResource(R.string.report_text), style = MaterialTheme.typography.bodyLarge, color = Pult.TextDim)
        Key(stringResource(R.string.report_share), {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, actions.report())
            context.startActivity(Intent.createChooser(send, null))
        }, Modifier.fillMaxWidth())
    }
}
