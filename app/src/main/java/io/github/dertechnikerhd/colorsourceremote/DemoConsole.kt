package io.github.dertechnikerhd.colorsourceremote

import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.roundToInt

/** Nachgestellte Konsole: zum Ausprobieren ohne Gerät und für die Tests. */
class DemoConsole {
    private val german = Locale.getDefault().language == "de"
    private class Ch(var level: Int, var rgb: Int, var selected: Boolean = false)

    private val models = listOf("ColorSource Spot", "ColorSource PAR", "ColorSource Linear", "Beam 230")
    private val channels = List(24) { i ->
        Ch(if (i % 6 == 5) 0 else (i * 37 + 40) % 101, Color.HSVToColor(floatArrayOf(i * 47f % 360, if (i % 4 == 0) 0.15f else 0.8f, 1f)))
    }
    private val cues = if (german) listOf("Einlass", "Begrüßung", "Bühne warm", "Solo links", "Gegenlicht blau", "Übergang", "Finale", "Applaus", "Saallicht")
        else listOf("Doors open", "Welcome", "Stage warm", "Solo left", "Backlight blue", "Transition", "Finale", "Applause", "House lights")
    private val playbacks = if (german) listOf("Publikum", "Bühne warm", "Bühne kalt", "Solo", "Nebel", "Effekt", "Rückwand", "Rednerpult")
        else listOf("Audience", "Stage warm", "Stage cool", "Solo", "Haze", "Effect", "Backdrop", "Lectern")
    private val flags = mutableMapOf("blackout" to false, "audiomute" to false, "videooff" to false, "mediapause" to false)
    private var cue = 2
    private var page = 1
    private val levels = List(4) { IntArray(10) { it * 60 % 256 } }   // je Seite
    private var last = 1
    val log = mutableListOf<String>()

    @Synchronized
    fun handle(path: String): String? {
        val p = path.trim('/').split('/')
        if (p.getOrNull(0) != "cs") return null
        if (p[1] != "get") log += path.trim('/')
        when (p[1]) {
            "get" -> return data(p.getOrNull(2))
            "chan" -> channelCommand(p[2], p[3].toInt())
            "key" -> when (p[2]) {
                "clearselection" -> channels.forEach { it.selected = false }
                "clearchannels" -> channels.forEach { it.level = 0 }   // wie am Pult: Licht aus
                in flags -> flags[p[2]] = !flags.getValue(p[2])
            }
            "color" -> {
                val c = Color.HSVToColor(floatArrayOf(p[3].toFloat(), p[4].toFloat() / 100, 1f))
                channels.filter { it.selected }.forEach { it.rgb = c }
            }
            "playback" -> when (p[2]) {
                "go" -> cue = (cue + 1).coerceAtMost(cues.lastIndex)
                "goback" -> cue = (cue - 1).coerceAtLeast(0)
                else -> if (p.getOrNull(3) == "level") playbackLevel(p[2].toIntOrNull(), p.getOrNull(4)?.toFloatOrNull())
            }
            "playbacks" -> page = (page + p[3].toInt()).coerceIn(1, 4)
        }
        return "{}"
    }

    private fun channelCommand(verb: String, n: Int) {
        val ch = channels.getOrNull(n - 1)
        when (verb) {
            "select" -> { channels.forEach { it.selected = false }; ch?.selected = true; last = n }
            "add" -> { ch?.selected = true; last = n }
            "subtract" -> ch?.selected = false
            "thru" -> channels.forEachIndexed { i, c -> if (i + 1 in last..n) c.selected = true }
            "at" -> channels.filter { it.selected }.forEach { it.level = n.coerceIn(0, 100) }
        }
    }

    private fun playbackLevel(n: Int?, value: Float?) {
        if (n != null && value != null && n in 1..10) levels[page - 1][n - 1] = (value.coerceIn(0f, 1f) * 255).roundToInt()
    }

    private fun data(what: String?): String? = when (what) {
        "status" -> JSONObject(mapOf(
            "fileName" to if (german) "Frühlingskonzert (Demo)" else "Spring Concert (Demo)", "activeCue" to "${cue + 1}",
            "pendingCue" to if (cue < cues.lastIndex) "${cue + 2}" else "",
            "blackout" to flags["blackout"], "audioMuted" to flags["audiomute"],
            "videoOff" to flags["videooff"], "mediaPaused" to flags["mediapause"],
        )).toString()
        "channels" -> list("channels", channels.mapIndexed { i, c -> mapOf(
            "channel" to i, "level" to c.level, "selected" to c.selected,
            "r" to Color.red(c.rgb), "g" to Color.green(c.rgb), "b" to Color.blue(c.rgb),
        ) })
        "playbacks" -> JSONObject(list("playbacks", List(10) { i -> mapOf(
            "level" to levels[page - 1][i], "contentFlags" to if (i < playbacks.size) 1 else 0, "text" to playbacks.getOrElse(i) { "" },
        ) })).put("playbackPage", page).toString()
        "cueList" -> list("steps", cues.mapIndexed { i, n -> mapOf(
            "cue" to "${i + 1}", "text" to n, "inTime" to "3.0", "outTime" to "2.5", "followTime" to if (i == 5) "4.0" else "",
        ) })
        "patch" -> JSONObject(list("devices", channels.indices.map { i -> mapOf(
            "channel" to i, "dmx" to 1 + i * 10, "space" to 1, "footprint" to if (i % 4 == 3) 16 else 5,
            "manufacturer" to if (i % 4 == 3) "Clay Paky" else "ETC", "model" to models[i % 4],
        ) })).put("topo", JSONArray(List(128) { i ->
            val row = i / 16 - 1; val column = i % 16 - 4
            JSONObject().put("channel", if (row in 0..2 && column in 0..7) row * 8 + column else -1)
        })).toString()
        else -> null
    }

    private fun list(key: String, items: List<Map<String, Any?>>) =
        JSONObject().put(key, JSONArray(items.map { JSONObject(it) })).toString()
}
