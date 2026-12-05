package com.laragon.android.server

import com.laragon.android.core.LogCategory
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class CaughtEmail(
    val id: String,
    val file: File,
    val from: String,
    val to: String,
    val subject: String,
    val date: String,
    val body: String,
    val rawContent: String
)

class EmbeddedSmtpServer(
    private val mailDir: File,
    private val port: Int = 1025,
    private val onLog: (LogCategory, String) -> Unit = { _, _ -> },
    private val onEmailReceived: (CaughtEmail) -> Unit = {}
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var workerPool: ExecutorService? = null

    val isRunning: Boolean get() = running.get()
    val actualPort: Int get() = serverSocket?.localPort ?: port

    @Synchronized
    fun start() {
        if (running.get()) return
        if (!mailDir.exists()) mailDir.mkdirs()

        val socket = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port))
        }
        serverSocket = socket
        workerPool = Executors.newCachedThreadPool()
        running.set(true)

        acceptThread = Thread({
            onLog(LogCategory.SYSTEM, "Mail Catcher SMTP listening on 127.0.0.1:${socket.localPort}")
            while (running.get() && !socket.isClosed) {
                try {
                    val client = socket.accept()
                    workerPool?.execute { handleSmtpSession(client) }
                } catch (_: Exception) {
                    if (running.get()) {
                        onLog(LogCategory.ERROR, "SMTP accept loop interrupted")
                    }
                }
            }
        }, "LaragonSmtpAccept").apply {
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
        onLog(LogCategory.SYSTEM, "Mail Catcher SMTP stopped")
    }

    private fun handleSmtpSession(client: Socket) {
        client.use { socket ->
            socket.soTimeout = 15_000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
            val writer = PrintWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true)

            writer.print("220 laragon.android ESMTP MailCatcher\r\n")
            writer.flush()

            var mailFrom = ""
            val rcptTo = mutableListOf<String>()
            var inData = false
            val dataLines = mutableListOf<String>()

            while (true) {
                val line = reader.readLine() ?: break
                if (inData) {
                    if (line == ".") {
                        inData = false
                        val raw = dataLines.joinToString("\r\n")
                        dataLines.clear()
                        val email = saveEmail(mailFrom, rcptTo.joinToString(", "), raw)
                        onEmailReceived(email)
                        onLog(LogCategory.SMTP, "Caught email: '${email.subject}' -> ${email.to}")
                        writer.print("250 2.0.0 OK queued\r\n")
                        writer.flush()
                    } else {
                        val unstuffed = if (line.startsWith("..")) line.substring(1) else line
                        dataLines.add(unstuffed)
                    }
                    continue
                }

                val upper = line.uppercase(Locale.US)
                when {
                    upper.startsWith("EHLO") -> {
                        writer.print("250-laragon.android\r\n250 OK\r\n")
                        writer.flush()
                    }
                    upper.startsWith("HELO") -> {
                        writer.print("250 laragon.android\r\n")
                        writer.flush()
                    }
                    upper.startsWith("MAIL FROM:") -> {
                        mailFrom = extractAddress(line.substringAfter(":"))
                        rcptTo.clear()
                        writer.print("250 2.1.0 Ok\r\n")
                        writer.flush()
                    }
                    upper.startsWith("RCPT TO:") -> {
                        rcptTo.add(extractAddress(line.substringAfter(":")))
                        writer.print("250 2.1.5 Ok\r\n")
                        writer.flush()
                    }
                    upper == "DATA" -> {
                        inData = true
                        dataLines.clear()
                        writer.print("354 End data with <CR><LF>.<CR><LF>\r\n")
                        writer.flush()
                    }
                    upper == "RSET" -> {
                        mailFrom = ""
                        rcptTo.clear()
                        writer.print("250 2.0.0 Ok\r\n")
                        writer.flush()
                    }
                    upper == "NOOP" -> {
                        writer.print("250 2.0.0 Ok\r\n")
                        writer.flush()
                    }
                    upper == "QUIT" -> {
                        writer.print("221 2.0.0 Bye\r\n")
                        writer.flush()
                        break
                    }
                    else -> {
                        writer.print("500 Command unrecognized\r\n")
                        writer.flush()
                    }
                }
            }
        }
    }

    private fun saveEmail(envelopeFrom: String, envelopeTo: String, raw: String): CaughtEmail {
        if (!mailDir.exists()) mailDir.mkdirs()
        val id = "${System.currentTimeMillis()}_${(100..999).random()}"
        val file = File(mailDir, "mail_$id.eml")
        file.writeText(raw, StandardCharsets.UTF_8)
        return parseEmlFile(file, envelopeFrom, envelopeTo)
    }

    fun listCaughtEmails(): List<CaughtEmail> {
        if (!mailDir.exists()) return emptyList()
        return mailDir.listFiles()
            ?.filter { it.isFile && it.extension.equals("eml", ignoreCase = true) }
            ?.sortedByDescending { it.lastModified() }
            ?.map { parseEmlFile(it) }
            .orEmpty()
    }

    fun clearAll() {
        mailDir.listFiles()
            ?.filter { it.isFile && it.extension.equals("eml", ignoreCase = true) }
            ?.forEach { it.delete() }
    }

    fun deleteEmail(id: String) {
        val file = File(mailDir, "mail_$id.eml")
        if (file.exists()) file.delete()
    }

    private fun parseEmlFile(file: File, fallbackFrom: String = "", fallbackTo: String = ""): CaughtEmail {
        val raw = file.readText(StandardCharsets.UTF_8)
        val normalized = raw.replace("\r\n", "\n")
        val splitIdx = normalized.indexOf("\n\n")
        val headerBlock = if (splitIdx >= 0) normalized.substring(0, splitIdx) else normalized
        val bodyBlock = if (splitIdx >= 0) normalized.substring(splitIdx + 2) else ""

        var from = fallbackFrom
        var to = fallbackTo
        var subject = "(No Subject)"
        var date = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(file.lastModified()))

        headerBlock.lineSequence().forEach { line ->
            val colon = line.indexOf(':')
            if (colon > 0) {
                val k = line.substring(0, colon).trim().lowercase(Locale.US)
                val v = line.substring(colon + 1).trim()
                when (k) {
                    "from" -> if (v.isNotEmpty()) from = v
                    "to" -> if (v.isNotEmpty()) to = v
                    "subject" -> if (v.isNotEmpty()) subject = v
                    "date" -> if (v.isNotEmpty()) date = v
                }
            }
        }

        val id = file.nameWithoutExtension.removePrefix("mail_")
        return CaughtEmail(
            id = id,
            file = file,
            from = from.ifBlank { "unknown@localhost" },
            to = to.ifBlank { "dev@localhost" },
            subject = subject,
            date = date,
            body = bodyBlock,
            rawContent = raw
        )
    }

    private fun extractAddress(raw: String): String {
        return raw.trim().removePrefix("<").removeSuffix(">").trim()
    }

    companion object {
        fun sendTestEmail(
            host: String = "127.0.0.1",
            port: Int,
            from: String,
            to: String,
            subject: String,
            body: String
        ): Result<Unit> {
            return try {
                Socket().use { socket ->
                    socket.soTimeout = 5_000
                    socket.connect(InetSocketAddress(host, port), 2_000)
                    val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
                    val writer = PrintWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true)

                    fun expect(prefix: String) {
                        val line = reader.readLine() ?: throw IllegalStateException("Unexpected EOF from SMTP server")
                        if (!line.startsWith(prefix)) {
                            throw IllegalStateException("SMTP error: $line")
                        }
                    }

                    expect("220")
                    writer.print("HELO laragon.android\r\n"); writer.flush()
                    expect("250")
                    writer.print("MAIL FROM:<$from>\r\n"); writer.flush()
                    expect("250")
                    writer.print("RCPT TO:<$to>\r\n"); writer.flush()
                    expect("250")
                    writer.print("DATA\r\n"); writer.flush()
                    expect("354")

                    val dateStr = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.US).format(Date())
                    writer.print("From: $from\r\n")
                    writer.print("To: $to\r\n")
                    writer.print("Subject: $subject\r\n")
                    writer.print("Date: $dateStr\r\n")
                    writer.print("Content-Type: text/plain; charset=UTF-8\r\n")
                    writer.print("\r\n")
                    body.replace("\r\n", "\n").split("\n").forEach { line ->
                        val stuffed = if (line.startsWith(".")) ".$line" else line
                        writer.print("$stuffed\r\n")
                    }
                    writer.print(".\r\n")
                    writer.flush()
                    expect("250")

                    writer.print("QUIT\r\n"); writer.flush()
                }
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }
}
