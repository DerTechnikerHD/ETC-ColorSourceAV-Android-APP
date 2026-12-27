package io.github.dertechnikerhd.colorsourceremote

import android.app.Application
import android.content.Context
import android.net.Network
import android.os.Build
import android.os.SystemClock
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

/** Warum es keine Verbindung gibt. */
enum class Problem { NoAnswer, NotAConsole }

data class RemoteState(
    val tab: Tab = Tab.Channels,
    val connected: Boolean = false,
    val connecting: Boolean = false,
    val demo: Boolean = false,
    val host: String = "",
    val port: Int = 8080,
    val ownIp: String? = null,
    val problem: Problem = Problem.NoAnswer,
    val vpn: Boolean = false,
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

/** Minimiert und so lange keine Antwort: aufgeben, um den Akku zu schonen. */
private const val GIVE_UP_MS = 10 * 60_000L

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
    /** Fehlerbericht als Text. */
    fun report(): String
}

class RemoteViewModel @JvmOverloads constructor(
    app: Application,
    private val routesOver: (Network?) -> List<Route> = ::routesOver,
) : AndroidViewModel(app), RemoteActions {
    private val prefs = app.getSharedPreferences("console", Context.MODE_PRIVATE)
    private val tracker = LanTracker(app)
    private val report = Report()
    @Volatile private var routeName = ""   // Weg, auf dem der Status zuletzt ankam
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
    private var tiltNext = false   // abwechselnd, sonst wartet Tilt, solange Pan gedreht wird
    private val wake = Mailbox<Unit>(Mailbox.CONFLATED)

    private var visible = false
    private var lastAnswer = 0L

    /** App ist sichtbar. */
    fun start() {
        visible = true
        checkNow = true
        lastAnswer = SystemClock.elapsedRealtime()
        if (jobs.isNotEmpty()) return
        _state.update { it.copy(connecting = it.host.isNotEmpty() && !it.demo) }
        tracker.start()
        jobs = listOf(
            viewModelScope.launch { pollStatus() },
            viewModelScope.launch { pollView() },
            viewModelScope.launch { sendLoop() },
            viewModelScope.launch { searchWhenOffline() },
            viewModelScope.launch { tracker.lan.collect { l ->
                report.note("network", "own address ${l.ownIp ?: "none, no Wi-Fi or cable"}")
                _state.update { it.copy(ownIp = l.ownIp) }
                checkNow = true
            } },
        )
    }

    /** App ist minimiert: Eine bestehende Verbindung bleibt, sonst gibt es nichts zu halten. */
    fun hide() {
        visible = false
        clearQueue()
        val s = _state.value
        if (!s.connected || s.demo) stop()
    }

    private fun clearQueue() = synchronized(lock) { queue.clear(); pan = 0; tilt = 0 }

    fun stop() {
        ConnectionService.stop(getApplication())
        jobs.forEach { it.cancel() }
        jobs = emptyList()
        tracker.stop()
        clearQueue()
        _state.update { it.copy(searching = false, connected = false, connecting = false) }
    }

    override fun onCleared() = stop()

    private suspend fun get(path: String): String? = withContext(Dispatchers.IO) {
        val s = _state.value
        demo?.let { return@withContext it.handle(path) }
        if (s.demo || s.host.isEmpty()) return@withContext null
        // Nur der erprobte Weg: Ein Befehl darf nicht doppelt ankommen
        val route = routes().first()
        val reply = httpGet(route, s.host, s.port, path)
        val topic = path.split('/').take(if (path.startsWith("cs/get")) 3 else 2).joinToString("/")
        if (reply.body == null) report.note(topic, reply.problem)
        else if (path.startsWith("cs/get")) report.sample(path, reply.body)
        reply.body
    }

    /** Alle Wege, der erprobte zuerst. */
    private fun routes() = routesOver(tracker.lan.value.network).sortedByDescending { it.name == routeName }

    /** Fragt den Status auf jedem Weg ab, bis eine Konsole antwortet. */
    private suspend fun askStatus(): Pair<Status?, Problem> = withContext(Dispatchers.IO) {
        val s = _state.value
        demo?.let { return@withContext it.handle("cs/get/status")?.let(::parseStatus) to Problem.NoAnswer }
        var problem = Problem.NoAnswer
        if (s.demo || s.host.isEmpty()) return@withContext null to problem
        for (route in routes()) {
            val reply = httpGet(route, s.host, s.port, "cs/get/status")
            val status = reply.body?.let(::parseStatus)
            val topic = "status of ${s.host}:${s.port} via ${route.name}"
            if (status != null) {
                routeName = route.name
                report.note(topic, "ok")
                report.sample("cs/get/status", reply.body)
                return@withContext status to problem
            }
            if (reply.answered) problem = Problem.NotAConsole
            report.note(topic, reply.body?.let { "unexpected answer: " + it.brief(800) } ?: reply.problem)
        }
        null to problem
    }

    private suspend fun pollStatus() {
        var misses = 0
        while (true) {
            checkNow = false
            val before = _state.value
            val (status, problem) = askStatus()
            val vpn = status == null && tracker.vpn()
            val now = _state.value
            // Adresse inzwischen geändert: Antwort gehört zur alten Konsole
            if (now.host == before.host && now.port == before.port && now.demo == before.demo) {
                misses = if (status != null) 0 else misses + 1
                if (status != null) lastAnswer = SystemClock.elapsedRealtime()
                // Eine einzelne verlorene Antwort trennt noch nicht
                val lost = status == null && (misses >= 2 || !now.connected)
                if (lost) { patchKnown = false; clearQueue() }
                _state.update { it.copy(connected = it.connected && !lost || status != null, connecting = false, status = status ?: it.status, problem = problem, vpn = vpn) }
            }
            if (!visible && SystemClock.elapsedRealtime() - lastAnswer > GIVE_UP_MS) return stop()
            var waited = 0
            val pause = if (!_state.value.connected) 3000 else if (visible) 300 else 2000
            while (waited < pause && !checkNow) { delay(50); waited += 50 }
        }
    }

    private suspend fun pollView() {
        while (true) {
            val s = _state.value
            if (s.connected && visible) {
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
                    pan != 0 && !(tiltNext && tilt != 0) -> "cs/param/pan/wheel/${signed(pan)}".also { pan = 0; tiltNext = true }
                    tilt != 0 -> "cs/param/tilt/wheel/${signed(tilt)}".also { tilt = 0; tiltNext = false }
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
        clearQueue()
        demo = null
        patchKnown = false
        report.newConnection()
        prefs.edit().putString("host", host).putInt("port", port).apply()
        _state.update { cleared(it).copy(host = host, port = port, connecting = true) }
        checkNow = true
    }

    override fun demo(on: Boolean) {
        clearQueue()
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
        var hits = emptyList<String>()
        for (route in routesOver(lan.network)) {
            hits = findConsoles(route, neighbours(ip), _state.value.port, report)
            if (hits.isNotEmpty()) break
        }
        _state.update { it.copy(searching = false, found = hits) }
        // Nur bei einem eindeutigen Treffer von selbst verbinden
        val s = _state.value
        if (hits.size == 1 && !s.connected && !s.demo) connect(hits[0], s.port)
    }

    override fun report(): String {
        val app = getApplication<Application>()
        val version = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull()
        val s = _state.value
        return """
            ETC ColorSource AV Remote $version
            Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}
            Own address: ${s.ownIp ?: "none"}, VPN: ${if (tracker.vpn()) "on" else "off"}
            Console: ${s.host.ifEmpty { "none" }}:${s.port}, connected: ${if (s.demo) "demo" else if (s.connected) "yes" else "no"}
        """.trimIndent() + "\n\n" + report.text()
    }

    private suspend fun searchWhenOffline() {
        var offline = 0
        var sinceSearch = 60
        while (true) {
            delay(1000)
            val s = _state.value
            offline = if (s.connected || s.demo || s.ownIp == null || !visible) 0 else offline + 1
            sinceSearch++
            val patience = if (s.host.isEmpty()) 1 else 8
            if (offline >= patience && sinceSearch >= 60) { sinceSearch = 0; runSearch() }
        }
    }
}
