package com.containarr

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress
import java.net.ServerSocket

@RunWith(AndroidJUnit4::class)
class ConnectionTest {
    @Test
    fun localNetworkPermissionIsScopedToLanServers() {
        for (host in listOf("10.0.2.2", "172.16.0.1", "192.168.1.1", "169.254.1.1", "Box.LOCAL.", "[fd00::1]", "fe80::1")) {
            assertTrue(host, isLocalServer(host))
        }
        for (host in listOf("127.0.0.1", "::1", "203.0.113.1", "2001:db8::1")) {
            assertFalse(host, isLocalServer(host))
        }
    }

    @Test
    fun sessionsStayOnTheirOwnPortAndLoginErrorsAreDistinct() = runBlocking {
        val loopback = InetAddress.getByName("127.0.0.1")
        ServerSocket(0, 4, loopback).use { first ->
            ServerSocket(0, 4, loopback).use { second ->
                val server = async(Dispatchers.IO) {
                    val requests = mutableListOf<String>()
                    for ((index, socket) in listOf(first, first, second, second).withIndex()) {
                        socket.soTimeout = 5000
                        socket.accept().use { peer ->
                            peer.soTimeout = 5000
                            val headers = peer.getInputStream().bufferedReader().lineSequence().takeWhile { it.isNotEmpty() }.toList()
                            requests.add(headers.firstOrNull { it.startsWith("Cookie:", true) }.orEmpty())
                            val status = if (index < 2) "200 OK" else "401 Unauthorized"
                            val cookie = if (index == 0) "Set-Cookie: session=test; Path=/; HttpOnly\r\n" else ""
                            peer.getOutputStream().write("HTTP/1.1 $status\r\n${cookie}Content-Length: 2\r\nConnection: close\r\n\r\n{}".toByteArray())
                        }
                    }
                    requests
                }
                val a = ApiClient("http://127.0.0.1:${first.localPort}")
                val b = ApiClient("http://127.0.0.1:${second.localPort}")
                a.objectRequest("/api/v1/auth/login", "POST")
                a.objectRequest("/api/v1/auth/state")
                val login = runCatching { b.objectRequest("/api/v1/auth/login", "POST") }.exceptionOrNull() as ApiException
                assertFalse(login.unauthorized)
                assertEquals("Invalid username or password.", login.message)
                val expired = runCatching { b.objectRequest("/api/v1/app") }.exceptionOrNull() as ApiException
                assertTrue(expired.unauthorized)
                val cookies = server.await()
                assertTrue(cookies[1].contains("session=test"))
                assertEquals(listOf("", ""), cookies.drop(2))
            }
        }
    }

    @Test
    fun unavailableLogoFallsBackInsteadOfThrowing() = runBlocking {
        val port = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        assertNull(ApiClient("http://127.0.0.1:$port").image("/api/v1/app/test/logo"))
    }
}
