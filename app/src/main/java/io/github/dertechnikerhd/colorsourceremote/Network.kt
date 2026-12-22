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

    fun stop() { runCatching { manager.unregisterNetworkCallback(callback) } }
}

/** HTTP GET, wie es die Konsole erwartet. null = keine Antwort. */
fun httpGet(network: Network?, host: String, port: Int, path: String): String? = runCatching {
    val url = URL("http", host, port, "/" + path.trimStart('/'))
    val c = (network?.openConnection(url) ?: url.openConnection()) as HttpURLConnection
    c.connectTimeout = 1500
    c.readTimeout = 2000
    c.setRequestProperty("Accept", "application/json")
    try {
        if (c.responseCode == 200) c.inputStream.bufferedReader().readText() else null
    } finally {
        c.disconnect()
    }
}.getOrNull()

/** Alle Adressen im eigenen Netzabschnitt außer der eigenen. */
fun neighbours(ownIp: String): List<String> {
    val prefix = ownIp.substringBeforeLast('.', "")
    return if (prefix.isEmpty()) emptyList() else (1..254).map { "$prefix.$it" }.filter { it != ownIp }
}

/** Sucht Konsolen. Wer auf dem Port antwortet, muss sich mit seinem Status ausweisen. */
suspend fun findConsoles(network: Network?, hosts: List<String>, port: Int): List<String> = coroutineScope {
    val slots = Semaphore(48)
    hosts.map { host ->
        async(Dispatchers.IO) { slots.withPermit { host.takeIf { isConsole(network, it, port) } } }
    }.awaitAll().filterNotNull()
}

private fun isConsole(network: Network?, host: String, port: Int): Boolean {
    val open = runCatching {
        (network?.socketFactory?.createSocket() ?: Socket()).use { it.connect(InetSocketAddress(host, port), 700) }
    }.isSuccess
    return open && httpGet(network, host, port, "cs/get/status")?.let(::parseStatus) != null
}
