package io.github.dertechnikerhd.colorsourceremote

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/** Schrift muss auf jeder Scheinwerferfarbe lesbar sein. */
class ReadableTest {
    private val lights = (0..255 step 17).let { s -> s.flatMap { r -> s.flatMap { g -> s.map { b -> Color(r, g, b) } } } }

    private fun contrast(a: Color, b: Color): Float {
        val (dark, bright) = listOf(a.luminance(), b.luminance()).sorted()
        return (bright + .05f) / (dark + .05f)
    }

    @Test fun `Schrift auf Kacheln`() = lights.forEach {
        val c = contrast(Pult.Text, lightFill(it))
        assertTrue("$it: $c", c >= 4.5f)
    }

    /** Die Zahlen in den Kreisen sind groß und fett, da genügt 3:1. */
    @Test fun `Zahl in der Buehnenansicht`() = lights.forEach { light ->
        for (level in 0..100 step 5) {
            val bg = lerp(Pult.Surface, light, level / 100f)
            val c = contrast(textOn(bg), bg)
            assertTrue("$light $level: $c", c >= 3f)
        }
    }
}
