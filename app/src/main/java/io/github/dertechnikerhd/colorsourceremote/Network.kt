package io.github.dertechnikerhd.colorsourceremote

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.net.URLConnection
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** WLAN oder LAN-Kabel, über das die Konsole erreichbar ist. */
data class Lan(val network: Network?, val ownIp: String?)

/**
 * Hält das WLAN ausdrücklich fest. Bühnennetze haben oft kein Internet, Android
 * würde die Anfragen sonst über das Mobilfunknetz schicken, wo keine Konsole ist.
 */
class LanTracker(context: Context) {
    val lan = MutableStateFlow(Lan(null, null))
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onLinkPropertiesChanged(network: Network, link: LinkProperties) {
            val ip = link.linkAddresses.map { it.address }.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            lan.value = Lan(network, ip?.hostAddress)
        }
        override fun onLost(network: Network) {
            if (lan.value.network == network) lan.value = Lan(null, null)
        }
    }

    fun start() {
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
            .build()
        runCatching { manager.requestNetwork(request, callback) }
    }

    /** Läuft der Datenverkehr dieser App durch ein VPN? */
    fun vpn() = runCatching {
        manager.getNetworkCapabilities(manager.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    }.getOrNull() == true

    fun stop() { runCatching { manager.unregisterNetworkCallback(callback) } }
}

/** Ein Weg zur Konsole. */
class Route(val name: String, val open: (URL) -> URLConnection, val socket: () -> Socket)

/**
 * Zuerst direkt über das WLAN, dann über den Standardweg des Handys. Läuft ein VPN, kann es
 * Apps den direkten Weg verbieten. Der Browser nimmt den Standardweg und kommt trotzdem durch.
 */
fun routesOver(network: Network?): List<Route> = listOfNotNull(
    network?.let { n -> Route("Wi-Fi", n::openConnection) { n.socketFactory.createSocket() } },
    Route("default", URL::openConnection) { Socket() },
)

/** body = null: keine brauchbare Antwort, problem sagt warum. answered = überhaupt eine HTTP-Antwort. */
data class Reply(val body: String?, val problem: String = "", val answered: Boolean = body != null)

private fun Throwable.brief() = "${javaClass.simpleName}: $message"

/** HTTP GET, wie es die Konsole erwartet. */
fun httpGet(route: Route, host: String, port: Int, path: String): Reply = try {
    val c = route.open(URL("http", host, port, "/" + path.trimStart('/'))) as HttpURLConnection
    c.connectTimeout = 1500
    c.readTimeout = 2000
    c.setRequestProperty("Accept", "application/json")
    try {
        val code = c.responseCode
        if (code == 200) Reply(c.inputStream.bufferedReader().readText()) else Reply(null, "HTTP $code", answered = true)
    } finally {
        c.disconnect()
    }
} catch (e: Exception) {
    Reply(null, e.brief())
}

/** Alle Adressen im eigenen Netzabschnitt außer der eigenen. */
fun neighbours(ownIp: String): List<String> {
    val prefix = ownIp.substringBeforeLast('.', "")
    return if (prefix.isEmpty()) emptyList() else (1..254).map { "$prefix.$it" }.filter { it != ownIp }
}

/** Sucht Konsolen. Wer auf dem Port antwortet, muss sich mit seinem Status ausweisen. */
suspend fun findConsoles(route: Route, hosts: List<String>, port: Int, report: Report = Report()): List<String> = coroutineScope {
    val slots = Semaphore(48)
    val errors = ConcurrentHashMap<String, Int>()
    val hits = hosts.map { host ->
        async(Dispatchers.IO) { slots.withPermit { host.takeIf { isConsole(route, it, port, report, errors) } } }
    }.awaitAll().filterNotNull()
    val usual = errors.maxByOrNull { it.value }?.let { ", mostly ${it.key} (${it.value}x)" }.orEmpty()
    report.note("search via ${route.name}", "${hosts.size} addresses on port $port, ${hosts.size - errors.values.sum()} open, consoles: $hits$usual")
    hits
}

private fun isConsole(route: Route, host: String, port: Int, report: Report, errors: ConcurrentHashMap<String, Int>): Boolean {
    try {
        route.socket().use { it.connect(InetSocketAddress(host, port), 700) }
    } catch (e: Exception) {
        // Adresse und Nummern weg, damit sich gleiche Fehler zählen lassen
        errors.merge(e.brief().replace(Regex("\\d+"), "#").brief(120), 1, Int::plus)
        return false
    }
    val reply = httpGet(route, host, port, "cs/get/status")
    if (reply.body?.let(::parseStatus) != null) return true
    report.note("found $host via ${route.name}", "not a console: " + (reply.body?.brief(300) ?: reply.problem))
    return false
}
