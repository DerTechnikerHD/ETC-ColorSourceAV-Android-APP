package io.github.dertechnikerhd.colorsourceremote

import android.app.Application
import android.os.Looper
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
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

    @Test fun `Suche findet nur echte Konsolen`() = runBlocking {
        FakeServer(DemoConsole()::handle).use { real ->
            assertEquals(listOf("127.0.0.1"), findConsoles(null, listOf("127.0.0.1"), real.port))
        }
        FakeServer { "<html>Router</html>" }.use { assertEquals(emptyList<String>(), findConsoles(null, listOf("127.0.0.1"), it.port)) }
        FakeServer { "{\"ok\":true}" }.use { assertEquals(emptyList<String>(), findConsoles(null, listOf("127.0.0.1"), it.port)) }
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
            waitFor("Position") { demo.log.any { "tilt" in it } }
            assertEquals(5, demo.log.filter { "pan" in it }.sumOf { it.substringAfterLast('/').toInt() })
            assertTrue("cs/param/tilt/wheel/-1" in demo.log)
            m.open(Tab.Cues)
            m.send("cs/playback/go")
            waitFor("GO") { m.state.value.status.activeCue == "4" && m.state.value.cues.isNotEmpty() }
            m.stop()
        }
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

    @Test fun `Kaputte Antworten stuerzen nicht ab`() {
        assertNull(parseStatus("<html>"))
        assertNull(parseChannels("kaputt"))
        assertEquals(emptyList<Channel>(), parseChannels("{}"))
        assertEquals(emptyList<Fixture>(), parsePatch("{\"devices\":[1,null]}"))
    }
}
