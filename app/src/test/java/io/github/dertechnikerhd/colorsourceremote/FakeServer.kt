package io.github.dertechnikerhd.colorsourceremote

import java.net.ServerSocket
import kotlin.concurrent.thread

/** Kleiner HTTP-Server auf diesem Rechner, der wie eine Konsole antwortet. */
class FakeServer(private val answer: (String) -> String?) : AutoCloseable {
    private val socket = ServerSocket(0)
    val port get() = socket.localPort

    init {
        thread(isDaemon = true) {
            while (!socket.isClosed) runCatching {
                val c = socket.accept()
                thread(isDaemon = true) {
                    runCatching {
                        c.use {
                            val input = it.getInputStream().bufferedReader()
                            val path = input.readLine().split(' ')[1]
                            while (!input.readLine().isNullOrEmpty()) { /* Kopfzeilen überspringen */ }
                            val body = answer(path)
                            val bytes = (body ?: "").toByteArray()
                            val head = "HTTP/1.1 ${if (body != null) "200 OK" else "404 Not Found"}\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                            it.getOutputStream().apply { write(head.toByteArray()); write(bytes); flush() }
                        }
                    }
                }
            }
        }
    }
    override fun close() = socket.close()
}
