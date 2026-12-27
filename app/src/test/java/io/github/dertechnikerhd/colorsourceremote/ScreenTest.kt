package io.github.dertechnikerhd.colorsourceremote

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.geometry.Offset
import java.io.File
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Bedient jede Seite und legt mit -Dshots=ORDNER Bilder davon ab. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w380dp-h800dp-xhdpi")
class ScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val demo = DemoConsole()
    private val state = mutableStateOf(RemoteState(connected = true, host = "192.168.4.20", ownIp = "192.168.4.7"))

    private val actions = object : RemoteActions {
        override fun open(tab: Tab) { state.value = state.value.copy(tab = tab) }
        override fun send(path: String) { demo.handle(path); refresh() }
        override fun slide(key: String, path: String) = send(path)
        override fun move(pan: Int, tilt: Int) { demo.log += "move $pan $tilt" }
        override fun connect(host: String, port: Int) { demo.log += "connect $host $port" }
        override fun search() { demo.log += "search" }
        override fun demo(on: Boolean) { demo.log += "demo $on" }
        override fun report() = "Testbericht"
    }

    private fun t(id: Int, vararg args: Any) = rule.activity.getString(id, *args)

    private fun refresh() {
        val (page, pb) = parsePlaybacks(demo.handle("cs/get/playbacks")!!)!!
        state.value = state.value.copy(
            status = parseStatus(demo.handle("cs/get/status")!!)!!, channels = parseChannels(demo.handle("cs/get/channels")!!)!!,
            playbackPage = page, playbacks = pb, cues = parseCues(demo.handle("cs/get/cueList")!!)!!, patch = parsePatch(demo.handle("cs/get/patch")!!)!!,
        )
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        val dir = System.getProperty("shots").orEmpty().ifEmpty { return }
        File(dir).mkdirs()
        val view = rule.activity.window.decorView
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(image))
        File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Beide Räder gleichzeitig eine Vierteldrehung: Pan im Uhrzeigersinn, Tilt dagegen. */
    private fun bothThumbs() {
        demo.log.clear()
        val pan = rule.onNodeWithContentDescription(t(R.string.wheel, "Pan")).fetchSemanticsNode().boundsInRoot
        val tilt = rule.onNodeWithContentDescription(t(R.string.wheel, "Tilt")).fetchSemanticsNode().boundsInRoot
        val r = pan.width * .35f
        fun on(c: Offset, deg: Int) = c + Offset(cos(Math.toRadians(deg.toDouble())).toFloat(), sin(Math.toRadians(deg.toDouble())).toFloat()) * r
        rule.onRoot().performTouchInput {
            down(0, on(pan.center, 135)); down(1, on(tilt.center, 45))
            for (d in 5..90 step 5) { updatePointerTo(0, on(pan.center, 135 + d)); updatePointerTo(1, on(tilt.center, 45 - d)); move() }
            up(0); up(1)
        }
        rule.waitForIdle()
        val moves = demo.log.filter { it.startsWith("move ") }.map { m -> m.split(' ').drop(1).map(String::toInt) }
        // Normal: 96 Schritte je Umdrehung, also 24 für ein Viertel
        assertEquals(24.0, moves.sumOf { it[0] }.toDouble(), 1.0)
        assertEquals(-24.0, moves.sumOf { it[1] }.toDouble(), 1.0)
        assertTrue("greifen ineinander", moves.indexOfFirst { it[1] != 0 } < moves.indexOfLast { it[0] != 0 })
    }

    private fun tour(prefix: String) {
        refresh()
        rule.setContent { RemoteTheme { RemoteApp(state.value, actions) } }
        shot("${prefix}1_kanaele")
        rule.onNodeWithContentDescription(t(R.string.channel_info, 3, 13)).performClick()
        rule.onNodeWithContentDescription(t(R.string.channel_info, 4, 50)).performClick()
        assertTrue("cs/chan/select/3" in demo.log && "cs/chan/add/4" in demo.log)
        rule.onNodeWithContentDescription(t(R.string.level)).performSemanticsAction(SemanticsActions.SetProgress) { it(.6f) }
        assertTrue("cs/chan/at/60" in demo.log)
        shot("${prefix}2_helligkeit")
        rule.onNodeWithText(t(R.string.colour)).performClick()
        rule.onNodeWithContentDescription(t(R.string.hue)).performTouchInput { click(percentOffset(.6f, .5f)) }
        assertTrue(demo.log.any { it.startsWith("cs/color/hs/2") })
        shot("${prefix}3_farbe")
        rule.onNodeWithText(t(R.string.position)).performClick()
        bothThumbs()
        shot("${prefix}4_position")
        if (!prefix.startsWith("handy")) {
            rule.onNodeWithText(t(R.string.tab_playbacks)).assertDoesNotExist()   // Navigation macht den Daumen Platz
            rule.onNodeWithText(t(R.string.blackout)).assertIsDisplayed()
            rule.onNodeWithText(t(R.string.done)).performClick()
        }
        rule.onNodeWithText(t(R.string.clear_selection)).performClick()
        rule.onNodeWithText(t(R.string.tab_stage)).performClick(); shot("${prefix}5_buehne")
        rule.onNodeWithText(t(R.string.patch_list)).performClick(); shot("${prefix}6_patch")
        rule.onNodeWithText(t(R.string.tab_playbacks)).performClick(); shot("${prefix}7_playbacks")
        rule.onNodeWithContentDescription(t(R.string.playback_start, 2)).performClick()
        assertEquals(listOf("cs/playback/2/activate", "cs/playback/2/execute"), demo.log.takeLast(2))
        rule.onNodeWithText(t(R.string.tab_cues)).performClick()
        rule.onNodeWithText("GO").performClick()
        assertTrue("cs/playback/go" in demo.log)
        shot("${prefix}8_cues")
        rule.onNodeWithText(t(R.string.blackout)).performClick()
        assertTrue("cs/key/blackout" in demo.log)
        rule.onNodeWithText(t(R.string.tab_console)).performClick()
        state.value = state.value.copy(found = listOf("192.168.4.20", "192.168.4.31"))
        shot("${prefix}9_konsole")
        rule.onNodeWithText("192.168.4.31").performClick()
        assertTrue("connect 192.168.4.31 8080" in demo.log)
    }

    @Test fun handy() = tour("handy")
    @Test @Config(qualifiers = "en-w380dp-h800dp-xhdpi") fun `handy englisch`() = tour("handy_en")
    @Test @Config(qualifiers = "en-w800dp-h380dp-xhdpi") fun `quer englisch`() = tour("quer_en")
    @Test @Config(qualifiers = "de-w1100dp-h700dp-mdpi") fun tablet() = tour("tablet")
    @Test @Config(qualifiers = "de-w800dp-h380dp-xhdpi") fun quer() = tour("quer")

    @Test @Config(qualifiers = "de-w640dp-h340dp-xhdpi", fontScale = 1.3f) fun `klein quer`() {
        refresh()
        demo.handle("cs/chan/select/4"); refresh()
        rule.setContent { RemoteTheme { RemoteApp(state.value, actions) } }
        rule.onNodeWithText(t(R.string.position)).performClick()
        shot("kleinquer_position")
        bothThumbs()
        // Ohne Pan/Tilt sind die Räder aus
        demo.handle("cs/chan/select/1"); refresh()
        rule.onNodeWithText(t(R.string.no_pan_tilt)).assertIsDisplayed()
        demo.log.clear()
        rule.onNodeWithContentDescription(t(R.string.wheel, "Pan")).performTouchInput { swipe(percentOffset(.2f, .5f), percentOffset(.5f, .1f)) }
        assertTrue(demo.log.none { it.startsWith("move") })
        // Zurück beendet nur die Räder
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.onNodeWithText(t(R.string.tab_playbacks)).assertIsDisplayed()
    }

    @Test fun `Drehen des Handys behaelt Position und Auswahl`() {
        demo.handle("cs/chan/select/4"); refresh()
        val wide = mutableStateOf(false)
        rule.setContent { RemoteTheme { Box(if (wide.value) Modifier.requiredSize(800.dp, 380.dp) else Modifier.fillMaxSize()) { RemoteApp(state.value, actions) } } }
        rule.onNodeWithText(t(R.string.position)).performClick()
        rule.onNodeWithText(t(R.string.speed_fine)).performClick()
        wide.value = true
        rule.onNodeWithText(t(R.string.done)).assertExists()
        rule.onNodeWithContentDescription(t(R.string.wheel, "Tilt")).assertExists()
        rule.onNodeWithText(t(R.string.speed_fine)).assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, t(R.string.on)))
    }

    @Test fun `Auswahl aufheben laesst das Licht an`() {
        demo.handle("cs/chan/select/4"); demo.handle("cs/chan/at/80"); refresh()
        val before = state.value.channels.map { it.level }
        rule.setContent { RemoteTheme { RemoteApp(state.value, actions) } }
        rule.onNodeWithText(t(R.string.clear_selection)).performClick()
        assertEquals("cs/key/clearselection", demo.log.last())
        assertTrue(state.value.selected.isEmpty())
        assertEquals(before, state.value.channels.map { it.level })
    }

    @Test @Config(qualifiers = "de-w340dp-h640dp-xhdpi", fontScale = 1.3f) fun klein() {
        refresh()
        demo.handle("cs/chan/select/4"); refresh()
        rule.setContent { RemoteTheme { RemoteApp(state.value, actions) } }
        shot("klein_kanaele")
        rule.onNodeWithText(t(R.string.position)).performClick()
        bothThumbs()
        shot("klein_position")
        state.value = RemoteState(ownIp = "192.168.4.7", host = "192.168.4.20")
        shot("klein_offline")
        rule.onNodeWithText(t(R.string.demo_start)).performClick()
        assertTrue("demo true" in demo.log)
    }

    @Test fun `Volle Buehne bleibt bedienbar`() {
        refresh()
        // 80 Kanäle quer über das ganze Raster der Konsole
        state.value = state.value.copy(
            tab = Tab.Stage, channels = List(80) { Channel(it + 1, 50, 0xFFFFFF, false) },
            patch = List(80) { Fixture(it + 1, "ETC", "PAR", 1, 1, 5, 0f, 0f, Cell(it / 16, it % 16)) },
        )
        rule.setContent { RemoteTheme { RemoteApp(state.value, actions) } }
        shot("buehne_voll")
        val a = rule.onNodeWithContentDescription(t(R.string.channel_info, 1, 50)).fetchSemanticsNode().boundsInRoot
        val b = rule.onNodeWithContentDescription(t(R.string.channel_info, 2, 50)).fetchSemanticsNode().boundsInRoot
        assertTrue("$a $b überlappen", a.right <= b.left && a.width >= 40 * rule.density.density)
        demo.log.clear()
        rule.onNodeWithContentDescription(t(R.string.channel_info, 80, 50)).performScrollTo().performClick()
        assertEquals("cs/chan/select/80", demo.log.last())
    }

    // ── Playback-Fader ───────────────────────────────────────

    private fun openPlaybacks() {
        refresh()
        state.value = state.value.copy(tab = Tab.Playbacks)
        rule.setContent { RemoteTheme { RemoteApp(state.value, actions) } }
        demo.log.clear()
    }

    private fun playback(n: Int) = rule.onNodeWithContentDescription(t(R.string.playback_level, n, state.value.playbacks[n - 1].name))
    private fun SemanticsNodeInteraction.shows(percent: Int) = assertTextContains(t(R.string.percent, percent))
    private val sentLevels get() = demo.log.filter { "/level/" in it }

    @Test fun `Playback-Fader folgt dem Finger ohne Sprung`() {
        openPlaybacks()
        playback(2).shows(24)   // 60 von 255
        // Weit rechts vom Pegel anfassen: Er wandert mit, springt aber nicht zum Finger
        playback(2).performTouchInput { swipe(percentOffset(.6f, .5f), percentOffset(.9f, .5f)) }
        val levels = sentLevels.map { it.removePrefix("cs/playback/2/level/").toFloat() }
        assertTrue("$levels", levels.size > 3 && levels == levels.sorted() && levels.first() < .35f && levels.last() in .45f..54f / 100)
        assertEquals(sentLevels, demo.log)   // sonst nichts, vor allem kein Start
        shot("playback_fader")
        playback(2).performTouchInput { swipe(percentOffset(.9f, .5f), percentOffset(.05f, .5f)) }
        assertEquals("cs/playback/2/level/0.00", demo.log.last())
        playback(2).shows(0)
    }

    @Test fun `Playback-Fader per Bedienungshilfe, Starttaste bleibt`() {
        openPlaybacks()
        playback(3).performSemanticsAction(SemanticsActions.SetProgress) { it(.7f) }
        assertEquals(listOf("cs/playback/3/level/0.70"), demo.log)
        rule.onNodeWithContentDescription(t(R.string.playback_start, 3)).performClick()
        // Helligkeit und Parameter sind am Pult zwei getrennte Befehle
        assertEquals(listOf("cs/playback/3/activate", "cs/playback/3/execute"), demo.log.drop(1))
        assertEquals(1, sentLevels.size)
    }

    @Test @Config(qualifiers = "de-w380dp-h560dp-xhdpi") fun `Scrollen und Antippen verstellen keinen Playback`() {
        openPlaybacks()
        val before = playback(4).fetchSemanticsNode().boundsInRoot.top
        playback(4).performTouchInput { swipe(percentOffset(.5f, .5f), percentOffset(.55f, -.5f), 1000) }
        assertTrue("Liste hat gescrollt", playback(4).fetchSemanticsNode().boundsInRoot.top < before)
        // Schneller schräger Wisch: seitlich weit genug für einen Fader, aber vor allem senkrecht
        playback(4).performTouchInput { down(center); moveBy(Offset(viewConfiguration.touchSlop * 2, viewConfiguration.touchSlop * 5)); moveBy(Offset(40f, 60f)); up() }
        playback(4).performTouchInput { click(percentOffset(.9f, .5f)) }
        rule.waitForIdle()
        assertEquals(emptyList<String>(), demo.log)
    }

    @Test fun `Alte Abfrage laesst den Playback-Fader nicht zurueckspringen`() {
        openPlaybacks()
        val old = state.value
        playback(2).performTouchInput { down(percentOffset(.2f, .5f)); repeat(10) { moveBy(Offset(width * .05f, 0f)) } }
        val set = (sentLevels.last().substringAfterLast('/').toFloat() * 100).toInt()
        assertTrue("$set", set > 60)
        state.value = old
        rule.mainClock.advanceTimeBy(3000)   // Finger ruht auf dem Fader
        playback(2).shows(set)
        playback(2).performTouchInput { up() }
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(300)
        playback(2).shows(set)
        // Danach gilt wieder, was die Konsole meldet
        rule.mainClock.advanceTimeBy(1500)
        playback(2).shows(24)
    }

    @Test fun `Seitenwechsel beendet das Ziehen`() {
        openPlaybacks()
        playback(2).performTouchInput { down(percentOffset(.2f, .5f)); repeat(5) { moveBy(Offset(width * .05f, 0f)) } }
        demo.handle("cs/playbacks/changePage/1"); refresh()
        rule.waitForIdle()
        demo.log.clear()
        playback(2).shows(24)
        rule.onRoot().performTouchInput { repeat(5) { moveBy(Offset(20f, 0f)) }; up() }
        rule.waitForIdle()
        assertEquals(emptyList<String>(), demo.log)
        playback(2).shows(24)
    }

    private fun trouble(prefix: String) {
        state.value = RemoteState(tab = Tab.Console, ownIp = "192.168.4.7", host = "192.168.4.20", vpn = true, found = emptyList())
        rule.setContent { RemoteTheme { RemoteApp(state.value, actions) } }
        rule.onNodeWithText(t(R.string.hint_vpn)).assertIsDisplayed()
        shot("${prefix}_fehler_oben")
        rule.onNodeWithText(t(R.string.report_share)).performScrollTo()
        shot("${prefix}_fehler_unten")
        rule.onNodeWithText(t(R.string.report_share)).performClick()
        val chooser = org.robolectric.Shadows.shadowOf(rule.activity).nextStartedActivity
        @Suppress("DEPRECATION") val send = chooser.getParcelableExtra<android.content.Intent>(android.content.Intent.EXTRA_INTENT)!!
        assertEquals("Testbericht", send.getStringExtra(android.content.Intent.EXTRA_TEXT))
        state.value = state.value.copy(problem = Problem.NotAConsole)
        rule.onNodeWithText(t(R.string.status_not_console, "192.168.4.20")).assertExists()
    }

    @Test fun `Fehlerhilfe deutsch`() = trouble("de")
    @Test @Config(qualifiers = "en-w380dp-h800dp-xhdpi") fun `Fehlerhilfe englisch`() = trouble("en")

    private fun language(expected: String, demoShow: String) {
        refresh()
        rule.setContent { RemoteTheme { RemoteApp(state.value, actions) } }
        rule.onNodeWithText(expected).assertIsDisplayed()
        rule.onNodeWithText(demoShow).assertIsDisplayed()
    }

    // Deutsch gibt es in jedem deutschsprachigen Land, alle anderen Sprachen bekommen Englisch
    @Test @Config(qualifiers = "de-rAT-w380dp-h800dp-xhdpi") fun `Sprache Oesterreich`() = language("Bühne", "Frühlingskonzert (Demo)")
    @Test @Config(qualifiers = "en-rGB-w380dp-h800dp-xhdpi") fun `Sprache Englisch`() = language("Stage", "Spring Concert (Demo)")
    @Test @Config(qualifiers = "fr-rFR-w380dp-h800dp-xhdpi") fun `Sprache Franzoesisch`() = language("Stage", "Spring Concert (Demo)")
}
