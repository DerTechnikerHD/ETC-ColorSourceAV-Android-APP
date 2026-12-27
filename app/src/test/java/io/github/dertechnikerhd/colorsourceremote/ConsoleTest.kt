package io.github.dertechnikerhd.colorsourceremote

import android.app.Application
import android.os.Looper
import java.net.SocketException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "de")
class ConsoleTest {
    private fun waitFor(what: String, seconds: Int = 8, check: () -> Boolean) {
        val end = System.currentTimeMillis() + seconds * 1000
        while (!check()) {
            if (System.currentTimeMillis() > end) fail("Zeit abgelaufen: $what")
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(10))
        }
    }

    private fun model() = RemoteViewModel(RuntimeEnvironment.getApplication() as Application)

    private val direct = routesOver(null).single()

    /** So lehnt Android ab, wenn ein VPN den direkten Weg ins WLAN verbietet. */
    private val blocked = Route("Wi-Fi", { throw SocketException("Binding socket to network 101 failed: EPERM") }) {
        throw SocketException("Binding socket to network 101 failed: EPERM")
    }

    @Test fun `VPN sperrt den direkten Weg, Verbindung und Befehle laufen trotzdem`() {
        val demo = DemoConsole()
        FakeServer(demo::handle).use { server ->
            val m = RemoteViewModel(RuntimeEnvironment.getApplication() as Application) { listOf(blocked, direct) }
            m.start()
            m.connect("127.0.0.1", server.port)
            waitFor("Kanäle") { m.state.value.connected && m.state.value.channels.size == 24 }
            m.send("cs/playback/go")
            waitFor("GO") { "cs/playback/go" in demo.log }
            Thread.sleep(300)
            assertEquals("genau einmal", 1, demo.log.count { it == "cs/playback/go" })
            val text = m.report()
            assertTrue(text, "via Wi-Fi: SocketException: Binding socket to network 101 failed: EPERM" in text && "via default: ok" in text)
            assertTrue(text, "cs/get/channels sample" in text)
            m.stop()
        }
    }

    @Test fun `Unerwartete Antwort wird benannt und steht im Bericht`() {
        FakeServer { "{\"cue\": 5}" }.use { server ->
            val m = model()
            m.start()
            m.connect("127.0.0.1", server.port)
            waitFor("Problem") { m.state.value.problem == Problem.NotAConsole }
            assertFalse(m.state.value.connected)
            assertTrue(m.report(), "unexpected answer: {\"cue\": 5}" in m.report())
            m.stop()
        }
        FakeServer { null }.use { assertEquals(Reply(null, "HTTP 404", true), httpGet(direct, "127.0.0.1", it.port, "cs/get/status")) }
    }

    @Test fun `Bericht wiederholt sich nicht und bleibt kurz`() {
        val r = Report()
        repeat(50) { r.note("status", "timeout") }
        assertEquals(1, r.text().lines().size)
        repeat(200) { r.note("status", "$it") }
        assertEquals(80, r.text().lines().size)
    }

    @Test fun `Suche findet nur echte Konsolen`() = runBlocking {
        FakeServer(DemoConsole()::handle).use { real ->
            assertEquals(listOf("127.0.0.1"), findConsoles(direct, listOf("127.0.0.1"), real.port))
        }
        FakeServer { "<html>Router</html>" }.use { assertEquals(emptyList<String>(), findConsoles(direct, listOf("127.0.0.1"), it.port)) }
        FakeServer { "{\"ok\":true}" }.use { assertEquals(emptyList<String>(), findConsoles(direct, listOf("127.0.0.1"), it.port)) }
    }

    @Test fun `Suche deckt das ganze Netz ohne eigene Adresse ab`() {
        val n = neighbours("192.168.4.7")
        assertEquals(253, n.size)
        assertFalse("192.168.4.7" in n)
        assertTrue("192.168.4.1" in n && "192.168.4.254" in n)
    }

    @Test fun `Verbinden, Kanal waehlen, Helligkeit und GO kommen an`() {
        val demo = DemoConsole()
        FakeServer(demo::handle).use { server ->
            val m = model()
            m.start()
            m.connect("127.0.0.1", server.port)
            waitFor("Kanäle") { m.state.value.connected && m.state.value.channels.size == 24 && m.state.value.patch.size == 24 }
            m.send("cs/chan/select/3")
            m.send("cs/chan/add/5")
            waitFor("Auswahl") { m.state.value.selected.map { it.number } == listOf(3, 5) }
            for (v in 1..80) m.slide("level", "cs/chan/at/$v")
            waitFor("Helligkeit") { m.state.value.selected.all { it.level == 80 } }
            assertTrue("alte Reglerwerte werden übersprungen", demo.log.count { it.startsWith("cs/chan/at") } < 40)
            m.move(3, 0); m.move(2, -1)
            waitFor("Position") {
                val sent = demo.log.toList()
                sent.any { "tilt" in it } && sent.filter { "pan" in it }.sumOf { it.substringAfterLast('/').toInt() } == 5
            }
            assertTrue("cs/param/tilt/wheel/-1" in demo.log)
            m.open(Tab.Cues)
            m.send("cs/playback/go")
            waitFor("GO") { m.state.value.status.activeCue == "4" && m.state.value.cues.isNotEmpty() }
            m.stop()
        }
    }

    @Test fun `Playback-Pegel kommen an, alte Werte werden uebersprungen`() {
        val demo = DemoConsole()
        FakeServer { if ("level" in it) Thread.sleep(20); demo.handle(it) }.use { server ->
            val m = model()
            m.start()
            m.open(Tab.Playbacks)
            m.connect("127.0.0.1", server.port)
            waitFor("Playbacks") { m.state.value.connected && m.state.value.playbacks.size == 10 }
            // Zwei Fader zugleich: keiner verdrängt den anderen
            for (v in 1..80) { m.slide("playback/2", playbackLevel(2, v)); m.slide("playback/3", playbackLevel(3, 100 - v)) }
            waitFor("Pegel") { m.state.value.playbacks[1].level == 204 && m.state.value.playbacks[2].level == 51 }
            assertTrue("alte Reglerwerte werden übersprungen", demo.log.toList().count { "level" in it } < 80)
            m.stop()
        }
    }

    @Test fun `Pegelbefehl hat immer einen Punkt und bleibt im Bereich`() {
        val before = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.GERMANY)
            assertEquals("cs/playback/7/level/0.05", playbackLevel(7, 5))
            assertEquals("cs/playback/7/level/1.00", playbackLevel(7, 130))
            assertEquals("cs/playback/7/level/0.00", playbackLevel(7, -3))
        } finally { java.util.Locale.setDefault(before) }
    }

    @Test fun `Playback nur mit Helligkeit wird angezeigt, leeres nicht`() {
        val json = """{"playbackPage":1,"playbacks":[
            {"text":"Nur Licht","level":0,"contentFlags":0,"contentType":"Mem"},
            {"text":"Ablauf","level":0,"contentFlags":0,"contentType":"Seq"},
            {"text":"","level":0,"contentFlags":0,"contentType":""},
            {"text":"Ohne Typ","level":0,"contentFlags":3}]}"""
        assertEquals(listOf(true, true, false, true), parsePlaybacks(json)!!.second.map { it.used })
    }

    @Test fun `Demo-Konsole merkt sich Pegel je Seite`() {
        val demo = DemoConsole()
        fun level(n: Int) = parsePlaybacks(demo.handle("cs/get/playbacks")!!)!!.second[n - 1].level
        demo.handle("cs/playback/2/level/1.0")
        assertEquals(255, level(2))
        demo.handle("cs/playbacks/changePage/1")
        assertEquals(60, level(2))
        demo.handle("cs/playbacks/changePage/-1")
        assertEquals(255, level(2))
        for (bad in listOf("cs/playback/99/level/1.0", "cs/playback/2/level/x", "cs/playback/2/level")) demo.handle(bad)
        assertEquals(255, level(2))
    }

    @Test fun `Pan und Tilt laufen gleichzeitig`() {
        val demo = DemoConsole()
        // Langsame Leitung: Beim Drehen kommt Pan schneller nach, als gesendet wird
        FakeServer { if ("param" in it) Thread.sleep(30); demo.handle(it) }.use { server ->
            val m = model()
            m.start()
            m.connect("127.0.0.1", server.port)
            waitFor("Verbindung") { m.state.value.connected }
            var turns = 0
            waitFor("beide Achsen") { m.move(1, 1); turns++; demo.log.toList().count { "tilt" in it } >= 5 }
            val axes = demo.log.toList().filter { "param" in it }.map { "tilt" in it }
            assertTrue("streng abwechselnd: $axes", axes.zipWithNext().all { (a, b) -> a != b })
            fun sum(axis: String) = demo.log.toList().filter { "/$axis/" in it }.sumOf { it.substringAfterLast('/').toInt() }
            waitFor("nichts verloren") { sum("pan") == turns && sum("tilt") == turns }
            m.stop()
        }
    }

    @Test fun `Drehwinkel springt nicht an der Nahtstelle`() {
        assertEquals(10f, turn(175f, -175f), .01f)
        assertEquals(-10f, turn(-175f, 175f), .01f)
        assertEquals(20f, turn(-10f, 10f), .01f)
    }

    @Test fun `Ohne Verbindung wird kein Befehl aufgehoben`() {
        val demo = DemoConsole()
        var on = true
        FakeServer { if (on) demo.handle(it) else null }.use { server ->
            val m = model()
            m.start()
            m.connect("127.0.0.1", server.port)
            waitFor("Verbindung") { m.state.value.connected }
            on = false
            waitFor("Ausfall") { !m.state.value.connected }
            m.send("cs/playback/go")
            on = true
            waitFor("Wiederkehr") { m.state.value.connected }
            assertFalse("cs/playback/go" in demo.log)
            m.stop()
        }
    }

    @Test fun `Demo laeuft ohne Netz und laesst sich beenden`() {
        val m = model()
        m.start()
        m.demo(true)
        waitFor("Demo") { m.state.value.connected && m.state.value.channels.size == 24 }
        m.demo(false)
        waitFor("Ende") { !m.state.value.connected && m.state.value.channels.isEmpty() }
        m.stop()
    }

    @Test fun `Minimiert bleibt die Verbindung, danach geht es sofort weiter`() {
        val demo = DemoConsole()
        val asked = java.util.Collections.synchronizedList(mutableListOf<String>())
        FakeServer { asked += it; demo.handle(it) }.use { server ->
            val m = model()
            m.start()
            m.connect("127.0.0.1", server.port)
            waitFor("Kanäle") { m.state.value.connected && m.state.value.channels.size == 24 }
            m.hide()
            Thread.sleep(300); asked.clear()
            waitFor("Status im Hintergrund", 15) { asked.count { "status" in it } >= 2 }
            assertTrue("im Hintergrund nur der Status", asked.all { "status" in it })
            assertTrue(m.state.value.connected)
            asked.clear()
            m.start()
            waitFor("Kanäle nach Rückkehr", 2) { asked.any { "channels" in it } }
            assertTrue(m.state.value.connected)
            m.stop()
            Thread.sleep(300); asked.clear()
            Thread.sleep(500); shadowOf(Looper.getMainLooper()).idle()
            assertTrue("nach dem Trennen ist Ruhe", asked.isEmpty() && !m.state.value.connected)
        }
    }

    @Test fun `Eine verlorene Antwort trennt nicht`() {
        val demo = DemoConsole()
        var drop = 0
        FakeServer { if ("status" in it && drop > 0) { drop--; null } else demo.handle(it) }.use { server ->
            val m = model()
            m.start()
            m.connect("127.0.0.1", server.port)
            waitFor("Verbindung") { m.state.value.connected }
            drop = 1
            waitFor("Aussetzer") { assertTrue(m.state.value.connected); drop == 0 }
            repeat(50) { Thread.sleep(10); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(10)); assertTrue(m.state.value.connected) }
            m.stop()
        }
    }

    @Test fun `Dienst zeigt den Hinweis und beendet auf Wunsch`() {
        var ended = false
        ConnectionService.onEnd = { ended = true }
        val c = org.robolectric.Robolectric.buildService(ConnectionService::class.java).create().startCommand(0, 1)
        val note = shadowOf(c.get()).lastForegroundNotification
        assertEquals("Trennen", note.actions.single().title.toString())
        c.get().onStartCommand(android.content.Intent().setAction(ConnectionService.END), 0, 2)
        assertTrue(ended && shadowOf(c.get()).isStoppedBySelf)
        ConnectionService.onEnd = null
    }

    @Test fun `App startet, minimiert und kommt zurueck`() {
        val a = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).setup()
        a.pause().stop().restart().start().resume().pause().stop().destroy()
    }

    /** Echte Konsolen schicken je Gerät keine Position, sondern ein Raster aus 8 Zeilen zu 16 Spalten. */
    @Test fun `Buehnenplan kommt aus dem Raster der Konsole`() {
        val topo = MutableList(128) { """{"channel":-1}""" }
        topo[2 * 16 + 3] = """{"channel":0}"""
        topo[7 * 16 + 15] = """{"channel":4}"""
        val devices = listOf(0, 4, 9).joinToString { """{"channel":$it,"dmx":1,"footprint":5}""" }
        val patch = parsePatch("""{"devices":[$devices],"topo":[${topo.joinToString()}]}""")!!
        assertEquals(listOf(Cell(2, 3), Cell(7, 15), null), patch.map { it.cell })
    }

    @Test fun `Ohne jede Position liegen die Geraete nebeneinander`() {
        val patch = parsePatch("""{"devices":[${(0..9).joinToString { """{"channel":$it}""" }}]}""")!!
        assertEquals(10, patch.map { it.cell }.toSet().size)
        assertEquals(Cell(1, 1), patch.last().cell)
        // Zwei Geräte auf einem Kanal teilen sich den Platz
        assertEquals(listOf(Cell(0, 0), Cell(0, 0)), parsePatch("""{"devices":[{"channel":3},{"channel":3}]}""")!!.map { it.cell })
    }

    @Test fun `Kaputte Antworten stuerzen nicht ab`() {
        assertNull(parseStatus("<html>"))
        assertNull(parseChannels("kaputt"))
        assertEquals(emptyList<Channel>(), parseChannels("{}"))
        assertEquals(emptyList<Fixture>(), parsePatch("{\"devices\":[1,null]}"))
    }
}
