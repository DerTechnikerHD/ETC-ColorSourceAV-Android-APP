package io.github.dertechnikerhd.colorsourceremote

import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** Protokoll für Fehlerberichte, auf Englisch. Bleibt im Speicher, verschickt wird es nur von Hand. */
class Report {
    private val lines = ArrayDeque<String>()
    private val last = HashMap<String, String>()

    /** Gleiches je Thema nur einmal, sonst füllt die ständige Abfrage alles. */
    @Synchronized fun note(topic: String, text: String) {
        if (last.put(topic, text) == text) return
        lines.addLast("${LocalTime.now().truncatedTo(ChronoUnit.SECONDS)} $topic: $text")
        if (lines.size > 80) lines.removeFirst()
    }

    /** Beispielantwort, einmal je Verbindung: zeigt, ob die Konsole so antwortet wie angenommen. */
    @Synchronized fun sample(path: String, body: String) {
        if ("$path sample" !in last) note("$path sample", body.brief(800))
    }

    @Synchronized fun newConnection() { last.clear() }
    @Synchronized fun text() = lines.joinToString("\n")
}

fun String.brief(max: Int) = replace(Regex("\\s+"), " ").let { if (it.length > max) it.take(max) + "… (${it.length} characters)" else it }
