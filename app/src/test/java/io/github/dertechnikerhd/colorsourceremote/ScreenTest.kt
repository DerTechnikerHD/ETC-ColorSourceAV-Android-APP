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
@Config(sdk = [35], qualifiers = "w380dp-h800dp-xhdpi")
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
    }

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
        val pan = rule.onNodeWithContentDescription("Pan-Rad").fetchSemanticsNode().boundsInRoot
        val tilt = rule.onNodeWithContentDescription("Tilt-Rad").fetchSemanticsNode().boundsInRoot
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
        rule.onNodeWithContentDescription("Kanal 3,", substring = true).performClick()
        rule.onNodeWithContentDescription("Kanal 4,", substring = true).performClick()
        assertTrue("cs/chan/select/3" in demo.log && "cs/chan/add/4" in demo.log)
        rule.onNodeWithContentDescription("Helligkeit").performSemanticsAction(SemanticsActions.SetProgress) { it(.6f) }
        assertTrue("cs/chan/at/60" in demo.log)
        shot("${prefix}2_helligkeit")
        rule.onNodeWithText("Farbe").performClick()
        rule.onNodeWithContentDescription("Farbton").performTouchInput { click(percentOffset(.6f, .5f)) }
        assertTrue(demo.log.any { it.startsWith("cs/color/hs/2") })
        shot("${prefix}3_farbe")
        rule.onNodeWithText("Position").performClick()
        bothThumbs()
        shot("${prefix}4_position")
        if (prefix != "handy") {
            rule.onNodeWithText("Playbacks").assertDoesNotExist()   // Navigation macht den Daumen Platz
            rule.onNodeWithText("Blackout").assertIsDisplayed()
            rule.onNodeWithText("Fertig").performClick()
        }
        rule.onNodeWithText("Auswahl aufheben").performClick()
        rule.onNodeWithText("Bühne").performClick(); shot("${prefix}5_buehne")
        rule.onNodeWithText("Patch-Liste").performClick(); shot("${prefix}6_patch")
        rule.onNodeWithText("Playbacks").performClick(); shot("${prefix}7_playbacks")
        rule.onNodeWithContentDescription("Playback 2 starten").performClick()
        assertTrue("cs/playback/2/execute" in demo.log)
        rule.onNodeWithText("Cues").performClick()
        rule.onNodeWithText("GO").performClick()
        assertTrue("cs/playback/go" in demo.log)
        shot("${prefix}8_cues")
        rule.onNodeWithText("Blackout").performClick()
        assertTrue("cs/key/blackout" in demo.log)
        rule.onNodeWithText("Konsole").performClick()
        state.value = state.value.copy(found = listOf("192.168.4.20", "192.168.4.31"))
        shot("${prefix}9_konsole")
        rule.onNodeWithText("192.168.4.31").performClick()
        assertTrue("connect 192.168.4.31 8080" in demo.log)
    }

    @Test fun handy() = tour("handy")
    @Test @Config(qualifiers = "w1100dp-h700dp-mdpi") fun tablet() = tour("tablet")
    @Test @Config(qualifiers = "w800dp-h380dp-xhdpi") fun quer() = tour("quer")

    @Test @Config(qualifiers = "w640dp-h340dp-xhdpi", fontScale = 1.3f) fun `klein quer`() {
        refresh()
        demo.handle("cs/chan/select/4"); refresh()
        rule.setContent { RemoteTheme { RemoteApp(state.value, actions) } }
        rule.onNodeWithText("Position").performClick()
        shot("kleinquer_position")
        bothThumbs()
        // Ohne Pan/Tilt sind die Räder aus
        demo.handle("cs/chan/select/1"); refresh()
        rule.onNodeWithText("Ohne Pan und Tilt").assertIsDisplayed()
        demo.log.clear()
        rule.onNodeWithContentDescription("Pan-Rad").performTouchInput { swipe(percentOffset(.2f, .5f), percentOffset(.5f, .1f)) }
        assertTrue(demo.log.none { it.startsWith("move") })
        // Zurück beendet nur die Räder
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.onNodeWithText("Playbacks").assertIsDisplayed()
    }

    @Test fun `Drehen des Handys behaelt Position und Auswahl`() {
        demo.handle("cs/chan/select/4"); refresh()
        val wide = mutableStateOf(false)
        rule.setContent { RemoteTheme { Box(if (wide.value) Modifier.requiredSize(800.dp, 380.dp) else Modifier.fillMaxSize()) { RemoteApp(state.value, actions) } } }
        rule.onNodeWithText("Position").performClick()
        rule.onNodeWithText("Fein").performClick()
        wide.value = true
        rule.onNodeWithText("Fertig").assertExists()
        rule.onNodeWithContentDescription("Tilt-Rad").assertExists()
        rule.onNodeWithText("Fein").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "an"))
    }

    @Test @Config(qualifiers = "w340dp-h640dp-xhdpi", fontScale = 1.3f) fun klein() {
        refresh()
        demo.handle("cs/chan/select/4"); refresh()
        rule.setContent { RemoteTheme { RemoteApp(state.value, actions) } }
        shot("klein_kanaele")
        rule.onNodeWithText("Position").performClick()
        bothThumbs()
        shot("klein_position")
        state.value = RemoteState(ownIp = "192.168.4.7", host = "192.168.4.20")
        shot("klein_offline")
        rule.onNodeWithText("Demo ohne Konsole").performClick()
        assertTrue("demo true" in demo.log)
    }
}
