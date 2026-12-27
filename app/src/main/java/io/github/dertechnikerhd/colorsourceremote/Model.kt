package io.github.dertechnikerhd.colorsourceremote

import org.json.JSONArray
import org.json.JSONObject

data class Status(
    val show: String = "",
    val blackout: Boolean = false,
    val audioMuted: Boolean = false,
    val videoOff: Boolean = false,
    val mediaPaused: Boolean = false,
    val activeCue: String = "",
    val pendingCue: String = "",
)

/** number ist 1-basiert wie auf der Konsole, level 0–100 */
data class Channel(val number: Int, val level: Int, val rgb: Int, val selected: Boolean)

/** level 0–255 */
data class Playback(val number: Int, val name: String, val level: Int, val used: Boolean)

data class Cue(val number: String, val name: String, val fadeIn: String, val fadeOut: String, val follow: String)

/** Platz auf dem Bühnenplan der Konsole, Zeile 0 ist oben. */
data class Cell(val row: Int, val column: Int)

data class Fixture(
    val channel: Int, val maker: String, val model: String,
    val dmx: Int, val universe: Int, val footprint: Int, val x: Float, val y: Float, val cell: Cell? = null,
) {
    /** Die Konsole meldet nicht, ob ein Gerät Pan/Tilt hat. Lieber einmal zu oft anbieten als beim Moving Head gar nicht. */
    val moves get() = footprint >= 7
}

private fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

/** Nur eine echte ColorSource antwortet mit diesen beiden Feldern. */
fun parseStatus(json: String): Status? = runCatching {
    val o = JSONObject(json)
    if (!o.has("activeCue") || !o.has("blackout")) return null
    Status(
        o.optString("fileName"), o.optBoolean("blackout"), o.optBoolean("audioMuted"),
        o.optBoolean("videoOff"), o.optBoolean("mediaPaused"),
        o.optString("activeCue"), o.optString("pendingCue"),
    )
}.getOrNull()

fun parseChannels(json: String): List<Channel>? = runCatching {
    JSONObject(json).optJSONArray("channels").objects().filter { it.optInt("channel", -1) >= 0 }.map {
        val rgb = (it.optInt("r") and 255 shl 16) or (it.optInt("g") and 255 shl 8) or (it.optInt("b") and 255)
        Channel(it.optInt("channel") + 1, it.optInt("level").coerceIn(0, 100), rgb, it.optBoolean("selected"))
    }.sortedBy { it.number }
}.getOrNull()

/** Playback oder Sequenz. contentFlags nennt nur Farbe, Position usw. und ist bei reiner Helligkeit vermutlich 0. */
private val filled = setOf("Mem", "Seq")

fun parsePlaybacks(json: String): Pair<Int, List<Playback>>? = runCatching {
    val o = JSONObject(json)
    o.optInt("playbackPage", 1) to o.optJSONArray("playbacks").objects().mapIndexed { i, p ->
        Playback(i + 1, p.optString("text"), p.optInt("level").coerceIn(0, 255), p.optString("contentType") in filled || p.optInt("contentFlags") > 0)
    }
}.getOrNull()

fun parseCues(json: String): List<Cue>? = runCatching {
    JSONObject(json).optJSONArray("steps").objects().map {
        Cue(it.optString("cue"), it.optString("text"), it.optString("inTime"), it.optString("outTime"), it.optString("followTime"))
    }
}.getOrNull()

/** topo ist der Bühnenplan: 8 Zeilen zu 16 Spalten, je Feld ein Kanal oder -1. Fehlt jede Position, der Reihe nach. */
private fun cells(patch: JSONObject, devices: List<JSONObject>): Map<Int, Cell> {
    val topo = patch.optJSONArray("topo")
    val placed = HashMap<Int, Cell>()
    if (topo != null) for (i in 0 until topo.length()) {
        val channel = topo.optJSONObject(i)?.optInt("channel", -1) ?: -1
        if (channel >= 0) placed.putIfAbsent(channel, Cell(i / 16, i % 16))
    }
    if (placed.isNotEmpty() || devices.any { it.has("x") && it.has("y") }) return placed
    return devices.map { it.optInt("channel") }.distinct().sorted().withIndex().associate { (i, channel) -> channel to Cell(i / 8, i % 8) }
}

fun parsePatch(json: String): List<Fixture>? = runCatching {
    val o = JSONObject(json)
    val devices = o.optJSONArray("devices").objects()
    val cells = cells(o, devices)
    devices.map {
        Fixture(
            it.optInt("channel") + 1, it.optString("manufacturer"), it.optString("model"),
            it.optInt("dmx"), it.optInt("space", 1), it.optInt("footprint", 1),
            it.optDouble("x", 0.0).toFloat().coerceIn(0f, 1f), it.optDouble("y", 0.0).toFloat().coerceIn(0f, 1f),
            cells[it.optInt("channel")],
        )
    }.sortedBy { it.channel }
}.getOrNull()
