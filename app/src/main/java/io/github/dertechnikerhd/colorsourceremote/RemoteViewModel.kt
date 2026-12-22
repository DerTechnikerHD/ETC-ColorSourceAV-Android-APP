package io.github.dertechnikerhd.colorsourceremote

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel as Mailbox
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Tab { Channels, Stage, Playbacks, Cues, Console }

data class RemoteState(
    val tab: Tab = Tab.Channels,
    val connected: Boolean = false,
    val connecting: Boolean = false,
    val demo: Boolean = false,
    val host: String = "",
    val port: Int = 8080,
    val ownIp: String? = null,
    val searching: Boolean = false,
    val found: List<String>? = null,
    val status: Status = Status(),
    val channels: List<Channel> = emptyList(),
    val playbackPage: Int = 1,
    val playbacks: List<Playback> = emptyList(),
    val cues: List<Cue> = emptyList(),
    val patch: List<Fixture> = emptyList(),
) {
    val selected get() = channels.filter { it.selected }
}

private fun signed(n: Int) = if (n > 0) "+$n" else "$n"

interface RemoteActions {
    fun open(tab: Tab)
    fun send(path: String)
    /** Reglerbewegung: nur der neueste Wert zählt, ältere werden übersprungen. */
    fun slide(key: String, path: String)
    fun move(pan: Int, tilt: Int)
    fun connect(host: String, port: Int)
    fun search()
    fun demo(on: Boolean)
}

class RemoteViewModel(app: Application) : AndroidViewModel(app), RemoteActions {
    private val prefs = app.getSharedPreferences("console", Context.MODE_PRIVATE)
    private val tracker = LanTracker(app)
    private val _state = MutableStateFlow(
        RemoteState(host = prefs.getString("host", "")!!, port = prefs.getInt("port", 8080))
    )
    val state: StateFlow<RemoteState> = _state

    private var demo: DemoConsole? = null
    private var jobs = emptyList<Job>()
    private var checkNow = true
    private var patchKnown = false

    private val lock = Any()
    private val queue = ArrayDeque<Pair<String?, String>>()
    private var pan = 0
    private var tilt = 0
    private val wake = Mailbox<Unit>(Mailbox.CONFLATED)

    /** Läuft nur, solange die App sichtbar ist. */
    fun start() {
        if (jobs.isNotEmpty()) return
        tracker.start()
        checkNow = true
        jobs = listOf(
            viewModelScope.launch { pollStatus() },
            viewModelScope.launch { pollView() },
            viewModelScope.launch { sendLoop() },
            viewModelScope.launch { searchWhenOffline() },
            viewModelScope.launch { tracker.lan.collect { l -> _state.update { it.copy(ownIp = l.ownIp) }; checkNow = true } },
        )
    }

    fun stop() {
        jobs.forEach { it.cancel() }
        jobs = emptyList()
        tracker.stop()
        synchronized(lock) { queue.clear(); pan = 0; tilt = 0 }
        _state.update { it.copy(searching = false) }
    }

    override fun onCleared() = stop()

    private suspend fun get(path: String): String? = withContext(Dispatchers.IO) {
        val s = _state.value
        demo?.handle(path) ?: if (s.demo || s.host.isEmpty()) null else httpGet(tracker.lan.value.network, s.host, s.port, path)
    }

    private suspend fun pollStatus() {
        while (true) {
            checkNow = false
            val before = _state.value
            val status = get("cs/get/status")?.let(::parseStatus)
            val now = _state.value
            // Adresse inzwischen geändert: Antwort gehört zur alten Konsole
            if (now.host == before.host && now.port == before.port && now.demo == before.demo) {
                if (status == null) patchKnown = false
                _state.update { it.copy(connected = status != null, connecting = false, status = status ?: it.status) }
            }
            var waited = 0
            val pause = if (status != null) 300 else 3000
            while (waited < pause && !checkNow) { delay(50); waited += 50 }
        }
    }

    private suspend fun pollView() {
        while (true) {
            val s = _state.value
            if (s.connected) {
                if (!patchKnown) get("cs/get/patch")?.let(::parsePatch)?.let { p ->
                    patchKnown = true
                    _state.update { it.copy(patch = p) }
                }
                when (s.tab) {
                    Tab.Channels, Tab.Stage -> get("cs/get/channels")?.let(::parseChannels)?.let { c -> _state.update { it.copy(channels = c) } }
                    Tab.Playbacks -> get("cs/get/playbacks")?.let(::parsePlaybacks)?.let { (n, p) -> _state.update { it.copy(playbackPage = n, playbacks = p) } }
                    Tab.Cues -> get("cs/get/cueList")?.let(::parseCues)?.let { c -> _state.update { it.copy(cues = c) } }
                    Tab.Console -> {}
                }
            }
            delay(150)
        }
    }

    // ── Befehle ──────────────────────────────────────────────

    private suspend fun sendLoop() {
        for (signal in wake) while (true) {
            val path = synchronized(lock) {
                when {
                    queue.isNotEmpty() -> queue.removeFirst().second
                    pan != 0 -> "cs/param/pan/wheel/${signed(pan)}".also { pan = 0 }
                    tilt != 0 -> "cs/param/tilt/wheel/${signed(tilt)}".also { tilt = 0 }
                    else -> null
                }
            } ?: break
            get(path)
        }
    }

    // Ohne Verbindung nichts aufheben: ein GO darf nicht Minuten später losgehen
    private fun enqueue(key: String?, path: String) {
        if (!_state.value.connected) return
        synchronized(lock) {
            if (key != null) queue.removeAll { it.first == key }
            queue.addLast(key to path)
        }
        wake.trySend(Unit)
    }

    override fun send(path: String) = enqueue(null, path)
    override fun slide(key: String, path: String) = enqueue(key, path)
    override fun move(pan: Int, tilt: Int) {
        if (!_state.value.connected) return
        synchronized(lock) { this.pan += pan; this.tilt += tilt }
        wake.trySend(Unit)
    }

    override fun open(tab: Tab) = _state.update { it.copy(tab = tab) }

    // ── Verbindung ───────────────────────────────────────────

    override fun connect(host: String, port: Int) {
        synchronized(lock) { queue.clear() }
        demo = null
        patchKnown = false
        prefs.edit().putString("host", host).putInt("port", port).apply()
        _state.update { cleared(it).copy(host = host, port = port, connecting = true) }
        checkNow = true
    }

    override fun demo(on: Boolean) {
        synchronized(lock) { queue.clear() }
        demo = if (on) DemoConsole() else null
        patchKnown = false
        _state.update { cleared(it).copy(demo = on, tab = if (on) Tab.Channels else it.tab) }
        checkNow = true
    }

    private fun cleared(s: RemoteState) =
        RemoteState(tab = s.tab, host = s.host, port = s.port, ownIp = s.ownIp, searching = s.searching, found = s.found)

    override fun search() {
        viewModelScope.launch { runSearch() }
    }

    private suspend fun runSearch() {
        val lan = tracker.lan.value
        val ip = lan.ownIp
        if (ip == null || _state.value.searching) return
        _state.update { it.copy(searching = true, found = null) }
        val hits = findConsoles(lan.network, neighbours(ip), _state.value.port)
        _state.update { it.copy(searching = false, found = hits) }
        // Nur bei einem eindeutigen Treffer von selbst verbinden
        val s = _state.value
        if (hits.size == 1 && !s.connected && !s.demo) connect(hits[0], s.port)
    }

    private suspend fun searchWhenOffline() {
        var offline = 0
        var sinceSearch = 60
        while (true) {
            delay(1000)
            val s = _state.value
            offline = if (s.connected || s.demo || s.ownIp == null) 0 else offline + 1
            sinceSearch++
            val patience = if (s.host.isEmpty()) 1 else 8
            if (offline >= patience && sinceSearch >= 60) { sinceSearch = 0; runSearch() }
        }
    }
}
