package com.happen.app.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

class HttpTest {
    /** Sends the caller on to another host name and records which headers arrive there. */
    private fun redirecting(call: suspend (String) -> HttpReply): Pair<Int, List<String>> {
        val atOtherHost = CopyOnWriteArrayList<String>()
        ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).use { server ->
            thread(isDaemon = true) {
                runCatching {
                    while (true) server.accept().use { s ->
                        val lines = s.getInputStream().bufferedReader().let { r -> generateSequence { r.readLine()?.ifEmpty { null } }.toList() }
                        val moved = lines.first().startsWith("GET /start")
                        if (!moved) atOtherHost += lines
                        val head = if (moved) "302 Found\r\nLocation: http://localhost:${server.localPort}/other" else "200 OK"
                        s.getOutputStream().write("HTTP/1.1 $head\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    }
                }
            }
            return runBlocking { call("http://127.0.0.1:${server.localPort}/start") }.status to atOtherHost
        }
    }

    @Test fun aKeyNeverFollowsARedirect() {
        val (status, seen) = redirecting { http(it, mapOf("x-api-key" to "SECRET")) }
        assertEquals(emptyList<String>(), seen); assertEquals(302, status)
    }
}
