package app.backlit

import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

/** A local stand-in for the game services: one canned reply at a time, or one per part of an address in [routes]. */
class FakeRawg(var status: Int = 200, var body: String = "") {
    @Volatile var asked = ""
    @Volatile var headers = emptyList<String>()
    /** What was sent along with each question, in the same order as [all]. */
    val bodies = java.util.concurrent.CopyOnWriteArrayList<String>()
    val all = java.util.concurrent.CopyOnWriteArrayList<String>()
    val routes = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    val url = "http://127.0.0.1:${socket.localPort}/api"

    init {
        thread(isDaemon = true) {
            while (!socket.isClosed) runCatching {
                socket.accept().use { client ->
                    val reader = client.getInputStream().bufferedReader()
                    val lines = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                    val length = lines.find { it.startsWith("Content-Length:", ignoreCase = true) }?.substringAfter(":")?.trim()?.toInt() ?: 0
                    bodies += CharArray(length).also { var at = 0; while (at < length) at += reader.read(it, at, length - at) }.concatToString()
                    asked = lines.first().split(" ")[1]
                    headers = lines.drop(1)
                    all += asked
                    val bytes = (routes.entries.find { it.key in asked }?.value ?: body).toByteArray()
                    client.getOutputStream().apply {
                        write("HTTP/1.1 $status Reply\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        write(bytes)
                        flush()
                    }
                }
            }
        }
    }

    fun stop() = socket.close()
}
