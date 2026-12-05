package com.laragon.android.server

import com.laragon.android.core.LogCategory
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class EmbeddedHttpServer(
    private val documentRoot: File,
    private val port: Int = 8080,
    private val bindAddress: String = "127.0.0.1",
    private val autoVirtualHosts: Boolean = true,
    private val phpProxyEnabled: Boolean = true,
    private val phpProxyPort: Int = 9000,
    private val phpMyAdminDir: File? = null,
    private val phpBinaryBundled: Boolean = false,
    private val mariaDbBinaryBundled: Boolean = false,
    private val mysqlPort: Int = 3306,
    private val onLog: (LogCategory, String) -> Unit = { _, _ -> },
    private val onRequestCountChanged: (Long) -> Unit = {}
) {
    private val running = AtomicBoolean(false)
    private val requestCounter = AtomicLong(0L)
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var workerPool: ExecutorService? = null

    val isRunning: Boolean get() = running.get()
    val actualPort: Int get() = serverSocket?.localPort ?: port

    @Synchronized
    fun start() {
        if (running.get()) return
        if (!documentRoot.exists()) documentRoot.mkdirs()

        val addr = InetAddress.getByName(bindAddress)
        val socket = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress(addr, port))
        }
        serverSocket = socket
        workerPool = Executors.newCachedThreadPool()
        running.set(true)

        acceptThread = Thread({
            onLog(LogCategory.SYSTEM, "HTTP server listening on $bindAddress:${socket.localPort}")
            while (running.get() && !socket.isClosed) {
                try {
                    val client = socket.accept()
                    workerPool?.execute { handleClient(client) }
                } catch (_: Exception) {
                    if (running.get()) {
                        onLog(LogCategory.ERROR, "HTTP accept loop interrupted")
                    }
                }
            }
        }, "LaragonHttpAccept").apply {
            isDaemon = true
            start()
        }
    }

    @Synchronized
    fun stop() {
        if (!running.getAndSet(false)) return
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        workerPool?.shutdownNow()
        workerPool = null
        acceptThread?.interrupt()
        acceptThread = null
        onLog(LogCategory.SYSTEM, "HTTP server stopped")
    }

    private fun handleClient(client: Socket) {
        client.use { socket ->
            socket.soTimeout = 10_000
            val input = BufferedInputStream(socket.getInputStream())
            val output = socket.getOutputStream()

            val requestLine = readLine(input) ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) {
                sendTextResponse(output, 400, "Bad Request", "Invalid HTTP request line")
                return
            }
            val method = parts[0].uppercase(Locale.US)
            val rawTarget = parts[1]

            val headers = linkedMapOf<String, String>()
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    val name = line.substring(0, colon).trim().lowercase(Locale.US)
                    val value = line.substring(colon + 1).trim()
                    headers[name] = value
                }
            }

            val contentLength = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 8 * 1024 * 1024) ?: 0
            val bodyBytes = if (contentLength > 0) readExactBytes(input, contentLength) else ByteArray(0)

            val qIdx = rawTarget.indexOf('?')
            val rawPath = if (qIdx >= 0) rawTarget.substring(0, qIdx) else rawTarget
            val queryString = if (qIdx >= 0) rawTarget.substring(qIdx + 1) else ""
            val decodedPath = try {
                URLDecoder.decode(rawPath, StandardCharsets.UTF_8.name())
            } catch (_: Exception) {
                rawPath
            }

            val count = requestCounter.incrementAndGet()
            onRequestCountChanged(count)

            // Handle /phpmyadmin and /phpmyadmin/*
            if (decodedPath == "/phpmyadmin" || decodedPath.startsWith("/phpmyadmin/")) {
                if (decodedPath == "/phpmyadmin") {
                    sendRedirect(output, "/phpmyadmin/")
                    onLog(LogCategory.HTTP, "$method $rawTarget -> 302 /phpmyadmin/")
                    return
                }
                if (phpProxyEnabled && forwardToPhpServer(method, rawTarget, headers, bodyBytes, output)) {
                    onLog(LogCategory.HTTP, "$method $rawTarget -> phpMyAdmin via PHP :$phpProxyPort")
                    return
                }
                val relPma = decodedPath.removePrefix("/phpmyadmin/")
                val pmaDir = phpMyAdminDir
                if (relPma.isNotEmpty() && pmaDir != null && !relPma.endsWith(".php", ignoreCase = true) && !relPma.contains("..")) {
                    val staticAsset = File(pmaDir, relPma)
                    if (staticAsset.exists() && staticAsset.isFile && staticAsset.canonicalPath.startsWith(pmaDir.canonicalPath)) {
                        serveStaticFile(staticAsset, method, output)
                        onLog(LogCategory.HTTP, "$method $rawTarget -> 200 (phpMyAdmin asset)")
                        return
                    }
                }
                val html = buildPhpMyAdminStatusHtml()
                sendBytesResponse(output, 200, "OK", "text/html; charset=UTF-8", html.toByteArray())
                onLog(LogCategory.HTTP, "$method $rawTarget -> 200 (phpMyAdmin status)")
                return
            }

            val hostHeader = headers["host"].orEmpty()
            val effectiveRoot = resolveEffectiveRoot(hostHeader)

            if (decodedPath == "/" && queryString.split("&").any { it == "q=info" }) {
                if (effectiveRoot.canonicalPath == documentRoot.canonicalPath && !isPhpReachable()) {
                    val infoHtml = buildServerInfoHtml(hostHeader)
                    sendBytesResponse(output, 200, "OK", "text/html; charset=UTF-8", infoHtml.toByteArray())
                    onLog(LogCategory.HTTP, "$method $rawTarget -> 200 (Server Info)")
                    return
                }
            }

            val cleanRelPath = decodedPath.trimStart('/')
            val rawTargetFile = if (cleanRelPath.isEmpty()) effectiveRoot else File(effectiveRoot, cleanRelPath)

            val canonicalRoot = effectiveRoot.canonicalPath
            val canonicalTarget = rawTargetFile.canonicalPath
            val isInsideRoot = canonicalTarget == canonicalRoot ||
                canonicalTarget.startsWith(canonicalRoot + File.separator)
            if (decodedPath.contains("..") || !isInsideRoot) {
                sendTextResponse(output, 403, "Forbidden", "403 Forbidden - Path traversal blocked")
                onLog(LogCategory.HTTP, "$method $rawTarget -> 403 Forbidden")
                return
            }

            if (!rawTargetFile.exists()) {
                sendTextResponse(output, 404, "Not Found", "404 Not Found: $decodedPath")
                onLog(LogCategory.HTTP, "$method $rawTarget -> 404")
                return
            }

            val targetFile = if (rawTargetFile.isDirectory) {
                resolveDirectoryIndex(rawTargetFile)
            } else {
                rawTargetFile
            }

            if (targetFile == null || targetFile.isDirectory) {
                val listing = buildDirectoryListingHtml(effectiveRoot, rawTargetFile, decodedPath)
                sendBytesResponse(output, 200, "OK", "text/html; charset=UTF-8", listing.toByteArray())
                onLog(LogCategory.HTTP, "$method $rawTarget -> 200 (Index)")
                return
            }

            if (targetFile.extension.equals("php", ignoreCase = true)) {
                if (phpProxyEnabled && forwardToPhpServer(method, rawTarget, headers, bodyBytes, output)) {
                    onLog(LogCategory.HTTP, "$method $rawTarget -> PHP :$phpProxyPort")
                    return
                }
                val fallbackHtml = File(targetFile.parentFile, "index.html")
                if (fallbackHtml.exists() && targetFile.name.equals("index.php", ignoreCase = true)) {
                    serveStaticFile(fallbackHtml, method, output)
                    onLog(LogCategory.HTTP, "$method $rawTarget -> 200 (HTML fallback)")
                    return
                }
                val phpNotice = buildPhpNotRunningHtml(targetFile.name)
                sendBytesResponse(output, 503, "Service Unavailable", "text/html; charset=UTF-8", phpNotice.toByteArray())
                onLog(LogCategory.HTTP, "$method $rawTarget -> 503 (Native PHP offline)")
                return
            }

            serveStaticFile(targetFile, method, output)
            onLog(LogCategory.HTTP, "$method $rawTarget -> 200")
        }
    }

    private fun resolveEffectiveRoot(hostHeader: String): File {
        if (!autoVirtualHosts || hostHeader.isBlank()) return documentRoot
        val hostOnly = hostHeader.substringBefore(':').trim().lowercase(Locale.US)
        val siteName = when {
            hostOnly.endsWith(".localhost") -> hostOnly.removeSuffix(".localhost")
            hostOnly.endsWith(".test") -> hostOnly.removeSuffix(".test")
            else -> null
        } ?: return documentRoot

        if (siteName.isEmpty() || siteName.contains('.') || siteName.contains('/')) {
            return documentRoot
        }
        val candidate = File(documentRoot, siteName)
        return if (candidate.exists() && candidate.isDirectory) candidate else documentRoot
    }

    private fun resolveDirectoryIndex(dir: File): File? {
        val phpIndex = File(dir, "index.php")
        val htmlIndex = File(dir, "index.html")
        val htmIndex = File(dir, "index.htm")

        if (phpIndex.exists() && phpIndex.isFile && phpProxyEnabled && isPhpReachable()) {
            return phpIndex
        }
        if (htmlIndex.exists() && htmlIndex.isFile) return htmlIndex
        if (htmIndex.exists() && htmIndex.isFile) return htmIndex
        if (phpIndex.exists() && phpIndex.isFile) return phpIndex
        return null
    }

    private fun isPhpReachable(): Boolean {
        return try {
            Socket().use { s ->
                s.connect(InetSocketAddress("127.0.0.1", phpProxyPort), 150)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun isMariaDbReachable(): Boolean {
        return try {
            Socket().use { s ->
                s.connect(InetSocketAddress("127.0.0.1", mysqlPort), 150)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun forwardToPhpServer(
        method: String,
        rawTarget: String,
        headers: Map<String, String>,
        body: ByteArray,
        clientOut: OutputStream
    ): Boolean {
        return try {
            Socket().use { upstream ->
                upstream.soTimeout = 10_000
                upstream.connect(InetSocketAddress("127.0.0.1", phpProxyPort), 300)
                val upOut = upstream.getOutputStream()
                val reqHeader = buildString {
                    append("$method $rawTarget HTTP/1.1\r\n")
                    append("Host: 127.0.0.1:$phpProxyPort\r\n")
                    append("Connection: close\r\n")
                    for ((k, v) in headers) {
                        if (k != "host" && k != "connection") {
                            append("$k: $v\r\n")
                        }
                    }
                    if (body.isNotEmpty() && !headers.containsKey("content-length")) {
                        append("Content-Length: ${body.size}\r\n")
                    }
                    append("\r\n")
                }
                upOut.write(reqHeader.toByteArray(StandardCharsets.ISO_8859_1))
                if (body.isNotEmpty()) upOut.write(body)
                upOut.flush()

                upstream.getInputStream().copyTo(clientOut)
                clientOut.flush()
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun serveStaticFile(file: File, method: String, output: OutputStream) {
        val mime = mimeTypeFor(file.extension)
        val bytes = if (method == "HEAD") ByteArray(0) else file.readBytes()
        val statusHeader = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Server: Laragon-Android/1.1\r\n")
            append("Content-Type: $mime\r\n")
            append("Content-Length: ${file.length()}\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(statusHeader.toByteArray(StandardCharsets.ISO_8859_1))
        if (bytes.isNotEmpty()) output.write(bytes)
        output.flush()
    }

    private fun sendRedirect(output: OutputStream, location: String) {
        val header = buildString {
            append("HTTP/1.1 302 Found\r\n")
            append("Server: Laragon-Android/1.1\r\n")
            append("Location: $location\r\n")
            append("Content-Length: 0\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(header.toByteArray(StandardCharsets.ISO_8859_1))
        output.flush()
    }

    private fun sendTextResponse(output: OutputStream, code: Int, reason: String, text: String) {
        val html = "<!DOCTYPE html><html><body style='font-family:sans-serif;padding:32px'><h2>$code $reason</h2><p>$text</p></body></html>"
        sendBytesResponse(output, code, reason, "text/html; charset=UTF-8", html.toByteArray())
    }

    private fun sendBytesResponse(
        output: OutputStream,
        code: Int,
        reason: String,
        contentType: String,
        body: ByteArray
    ) {
        val header = buildString {
            append("HTTP/1.1 $code $reason\r\n")
            append("Server: Laragon-Android/1.1\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(header.toByteArray(StandardCharsets.ISO_8859_1))
        output.write(body)
        output.flush()
    }

    private fun buildPhpMyAdminStatusHtml(): String {
        val pmaExtracted = phpMyAdminDir?.let { File(it, "index.php").isFile } == true
        val phpOnline = isPhpReachable()
        val dbOnline = isMariaDbReachable()
        return """
            <!DOCTYPE html>
            <html lang="en">
            <head>
                <meta charset="UTF-8">
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <title>phpMyAdmin - Laragon Android</title>
                <style>
                    body { font-family: system-ui, sans-serif; max-width: 720px; margin: 24px auto; padding: 0 14px; background: #f8fafc; color: #0f172a; }
                    .card { background: #fff; border: 1px solid #e2e8f0; border-radius: 14px; padding: 18px; margin-bottom: 16px; }
                    .ok { color: #059669; font-weight: 600; }
                    .warn { color: #d97706; font-weight: 600; }
                    code, pre { background: #f1f5f9; padding: 3px 7px; border-radius: 6px; font-size: 13px; overflow-wrap: anywhere; word-break: break-word; }
                    pre { padding: 12px; overflow-x: auto; white-space: pre-wrap; }
                    table { width: 100%; border-collapse: collapse; margin-top: 12px; table-layout: fixed; }
                    td { padding: 8px 4px; border-bottom: 1px solid #f1f5f9; vertical-align: top; overflow-wrap: anywhere; word-break: break-word; }
                </style>
            </head>
            <body>
                <div class="card">
                    <h1>phpMyAdmin 5.2.2 (Laragon Android)</h1>
                    <p>phpMyAdmin membutuhkan engine <strong>PHP</strong> dan <strong>MariaDB</strong> yang berjalan secara lokal.</p>
                    <table>
                        <tr><td>Paket phpMyAdmin 5.2.2</td><td class="${if (pmaExtracted) "ok" else "warn"}">${if (pmaExtracted) "Terpasang (${phpMyAdminDir?.absolutePath})" else "Belum diekstrak"}</td></tr>
                        <tr><td>Binary PHP (<code>libphp.so</code>)</td><td class="${if (phpBinaryBundled) "ok" else "warn"}">${if (phpBinaryBundled) "Bundled" else "Belum dibundel"}</td></tr>
                        <tr><td>PHP Server (:9000)</td><td class="${if (phpOnline) "ok" else "warn"}">${if (phpOnline) "ONLINE" else "OFFLINE"}</td></tr>
                        <tr><td>Binary MariaDB (<code>libmariadbd.so</code>)</td><td class="${if (mariaDbBinaryBundled) "ok" else "warn"}">${if (mariaDbBinaryBundled) "Bundled" else "Belum dibundel"}</td></tr>
                        <tr><td>MariaDB Server (:$mysqlPort)</td><td class="${if (dbOnline) "ok" else "warn"}">${if (dbOnline) "ONLINE" else "OFFLINE"}</td></tr>
                        <tr><td>Document Root</td><td><code>${documentRoot.absolutePath}</code></td></tr>
                    </table>
                </div>
                <div class="card">
                    <h3>Cara Mengaktifkan Native PHP + MariaDB ARM64 Tanpa Termux</h3>
                    <p>Di PC Linux/Windows dengan Docker terpasang, jalankan pipeline cross-compile NDK yang sudah disediakan di folder project:</p>
                    <pre>cd laragon-android/native-build
./build-all.ps1   # atau ./build-all.sh di Linux/macOS</pre>
                    <p>Skrip tersebut akan mengkompilasi <code>libphp.so</code> dan <code>libmariadbd.so</code> untuk Android <code>arm64-v8a</code> ke <code>app/src/main/jniLibs/arm64-v8a/</code> dan membangun ulang APK.</p>
                    <p><a href="/">&larr; Kembali ke Beranda Laragon</a></p>
                </div>
            </body>
            </html>
        """.trimIndent()
    }

    private fun buildServerInfoHtml(hostHeader: String): String {
        val sites = documentRoot.listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith(".") }
            ?.sortedBy { it.name.lowercase() }
            .orEmpty()
        val sitesLinks = if (sites.isEmpty()) {
            "<li>No site folders in www/ yet.</li>"
        } else {
            sites.joinToString("") { s ->
                "<li><a href='/${s.name}/'>${s.name}</a> &mdash; <code>http://${s.name}.localhost:$actualPort</code></li>"
            }
        }
        val phpStatus = if (phpProxyEnabled && isPhpReachable()) "Online (127.0.0.1:$phpProxyPort)" else "Offline"
        val mariaStatus = if (isMariaDbReachable()) "Online (127.0.0.1:$mysqlPort)" else "Offline"
        return """
            <!DOCTYPE html>
            <html lang="en">
            <head>
                <meta charset="UTF-8">
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <title>Laragon Android - Server Info</title>
                <style>
                    body { font-family: system-ui, sans-serif; max-width: 760px; margin: 32px auto; padding: 0 20px; color: #0f172a; background: #f8fafc; }
                    .card { background: #fff; border: 1px solid #e2e8f0; border-radius: 12px; padding: 24px; margin-bottom: 16px; }
                    table { width: 100%; border-collapse: collapse; }
                    td { padding: 8px 4px; border-bottom: 1px solid #f1f5f9; }
                    td:first-child { font-weight: 600; width: 42%; color: #475569; }
                    a { color: #0891b2; text-decoration: none; }
                    code { background: #f1f5f9; padding: 2px 6px; border-radius: 4px; }
                </style>
            </head>
            <body>
                <div class="card">
                    <h1>Laragon for Android &mdash; Server Info</h1>
                    <table>
                        <tr><td>Server Software</td><td>Laragon-Android/1.1 (Embedded HTTP)</td></tr>
                        <tr><td>Host</td><td>${hostHeader.ifBlank { "127.0.0.1:$actualPort" }}</td></tr>
                        <tr><td>Document Root</td><td><code>${documentRoot.absolutePath}</code></td></tr>
                        <tr><td>Auto Virtual Hosts</td><td>${if (autoVirtualHosts) "Enabled (*.localhost)" else "Disabled"}</td></tr>
                        <tr><td>Native PHP Engine</td><td>$phpStatus</td></tr>
                        <tr><td>Native MariaDB</td><td>$mariaStatus</td></tr>
                        <tr><td>phpMyAdmin 5.2.2</td><td><a href="/phpmyadmin/">/phpmyadmin/</a></td></tr>
                    </table>
                </div>
                <div class="card">
                    <h2>Active Sites (www/)</h2>
                    <ul>$sitesLinks</ul>
                    <p><a href="/">&larr; Back to Laragon Home</a></p>
                </div>
            </body>
            </html>
        """.trimIndent()
    }

    private fun buildDirectoryListingHtml(root: File, dir: File, reqPath: String): String {
        val normalized = if (reqPath.endsWith("/")) reqPath else "$reqPath/"
        val children = dir.listFiles()?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() })).orEmpty()
        val rows = children.joinToString("") { child ->
            val slash = if (child.isDirectory) "/" else ""
            val size = if (child.isDirectory) "-" else "${child.length()} B"
            "<tr><td><a href='$normalized${child.name}$slash'>${child.name}$slash</a></td><td>$size</td></tr>"
        }
        val parentLink = if (dir.canonicalPath != root.canonicalPath) "<p><a href='../'>&larr; Parent Directory</a></p>" else ""
        return """
            <!DOCTYPE html>
            <html>
            <head><meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Index of $normalized</title>
            <style>body{font-family:system-ui,sans-serif;max-width:760px;margin:28px auto;padding:0 20px;}table{width:100%;border-collapse:collapse;}td,th{text-align:left;padding:8px;border-bottom:1px solid #e2e8f0;}a{color:#0891b2;text-decoration:none;}</style>
            </head>
            <body>
                <h2>Index of $normalized</h2>
                $parentLink
                <table><tr><th>Name</th><th>Size</th></tr>$rows</table>
            </body>
            </html>
        """.trimIndent()
    }

    private fun buildPhpNotRunningHtml(fileName: String): String {
        return """
            <!DOCTYPE html>
            <html>
            <head><meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>PHP Engine Offline</title>
            <style>body{font-family:system-ui,sans-serif;max-width:680px;margin:40px auto;padding:0 20px;color:#1e293b;}.box{background:#fff7ed;border:1px solid #fdba74;border-radius:12px;padding:24px;}code{background:#ffedd5;padding:2px 6px;border-radius:4px;}</style>
            </head>
            <body>
                <div class="box">
                    <h2>Native PHP Engine Offline</h2>
                    <p>Untuk menjalankan <code>$fileName</code>, nyalakan <strong>PHP Engine</strong> di dashboard Laragon Android.</p>
                    <p>Jika status binary <code>libphp.so</code> masih belum dibundel, kompilasi binary ARM64 melalui <code>laragon-android/native-build/</code> agar PHP &amp; MariaDB berjalan langsung di dalam APK tanpa Termux.</p>
                </div>
            </body>
            </html>
        """.trimIndent()
    }

    private fun readLine(input: InputStream): String? {
        val baos = ByteArrayOutputStream()
        var prev = -1
        while (true) {
            val b = input.read()
            if (b == -1) {
                return if (baos.size() == 0) null else baos.toString(StandardCharsets.ISO_8859_1.name())
            }
            if (b == '\n'.code) {
                val raw = baos.toByteArray()
                val len = if (prev == '\r'.code && raw.isNotEmpty()) raw.size - 1 else raw.size
                return String(raw, 0, len, StandardCharsets.ISO_8859_1)
            }
            baos.write(b)
            prev = b
        }
    }

    private fun readExactBytes(input: InputStream, count: Int): ByteArray {
        val buf = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read = input.read(buf, offset, count - offset)
            if (read <= 0) break
            offset += read
        }
        return if (offset == count) buf else buf.copyOf(offset)
    }

    private fun mimeTypeFor(ext: String): String {
        return when (ext.lowercase(Locale.US)) {
            "html", "htm" -> "text/html; charset=UTF-8"
            "css" -> "text/css; charset=UTF-8"
            "js", "mjs" -> "application/javascript; charset=UTF-8"
            "json" -> "application/json; charset=UTF-8"
            "xml" -> "application/xml; charset=UTF-8"
            "svg" -> "image/svg+xml"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "ico" -> "image/x-icon"
            "woff" -> "font/woff"
            "woff2" -> "font/woff2"
            "ttf" -> "font/ttf"
            "txt", "md", "log", "ini", "conf" -> "text/plain; charset=UTF-8"
            "pdf" -> "application/pdf"
            "mp4" -> "video/mp4"
            "webm" -> "video/webm"
            "mp3" -> "audio/mpeg"
            else -> "application/octet-stream"
        }
    }
}
