package com.laragon.android.server

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets

class EmbeddedHttpServerTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private lateinit var wwwDir: File
    private lateinit var server: EmbeddedHttpServer

    @Before
    fun setUp() {
        wwwDir = tempFolder.newFolder("www")
        File(wwwDir, "index.html").writeText("<h1>Laragon Root</h1>")
        File(wwwDir, "style.css").writeText("body { color: teal; }")

        val demoDir = File(wwwDir, "demo").apply { mkdirs() }
        File(demoDir, "index.html").writeText("<h1>Demo VHost</h1>")

        val listingDir = File(wwwDir, "files").apply { mkdirs() }
        File(listingDir, "notes.txt").writeText("hello")

        server = EmbeddedHttpServer(
            documentRoot = wwwDir,
            port = 0,
            bindAddress = "127.0.0.1",
            autoVirtualHosts = true,
            phpProxyEnabled = false
        )
        server.start()
    }

    @After
    fun tearDown() {
        server.stop()
    }

    @Test
    fun servesStaticFilesAndMimeTypes() {
        val rootResp = sendRawHttpRequest("GET / HTTP/1.1\r\nHost: 127.0.0.1\r\nConnection: close\r\n\r\n")
        assertTrue(rootResp.startsWith("HTTP/1.1 200 OK"))
        assertTrue(rootResp.contains("<h1>Laragon Root</h1>"))

        val cssResp = sendRawHttpRequest("GET /style.css HTTP/1.1\r\nHost: 127.0.0.1\r\nConnection: close\r\n\r\n")
        assertTrue(cssResp.contains("Content-Type: text/css"))
        assertTrue(cssResp.contains("body { color: teal; }"))
    }

    @Test
    fun servesInfoEndpoint() {
        val resp = sendRawHttpRequest("GET /?q=info HTTP/1.1\r\nHost: 127.0.0.1\r\nConnection: close\r\n\r\n")
        assertTrue(resp.startsWith("HTTP/1.1 200 OK"))
        assertTrue(resp.contains("Laragon for Android"))
    }

    @Test
    fun resolvesAutoVirtualHost() {
        val resp = sendRawHttpRequest("GET / HTTP/1.1\r\nHost: demo.localhost:${server.actualPort}\r\nConnection: close\r\n\r\n")
        assertTrue(resp.startsWith("HTTP/1.1 200 OK"))
        assertTrue(resp.contains("<h1>Demo VHost</h1>"))
    }

    @Test
    fun generatesDirectoryListingWhenNoIndexExists() {
        val resp = sendRawHttpRequest("GET /files/ HTTP/1.1\r\nHost: 127.0.0.1\r\nConnection: close\r\n\r\n")
        assertTrue(resp.startsWith("HTTP/1.1 200 OK"))
        assertTrue(resp.contains("notes.txt"))
    }

    @Test
    fun blocksPathTraversal() {
        val resp = sendRawHttpRequest("GET /../../etc/passwd HTTP/1.1\r\nHost: 127.0.0.1\r\nConnection: close\r\n\r\n")
        assertEquals("HTTP/1.1 403 Forbidden", resp.lineSequence().first())
    }

    private fun sendRawHttpRequest(rawRequest: String): String {
        Socket().use { socket ->
            socket.connect(InetSocketAddress("127.0.0.1", server.actualPort), 2000)
            socket.getOutputStream().write(rawRequest.toByteArray(StandardCharsets.ISO_8859_1))
            socket.getOutputStream().flush()
            return socket.getInputStream().readBytes().toString(StandardCharsets.UTF_8)
        }
    }
}
