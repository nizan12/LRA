package com.laragon.android.core

import com.laragon.android.server.EmbeddedHttpServer
import com.laragon.android.server.NativeStackManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class NativeStackAndPhpMyAdminTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    @Test
    fun extractsZipSafelyAndBlocksZipSlip() {
        val zipBytes = ByteArrayOutputStream().use { baos ->
            ZipOutputStream(baos).use { zos ->
                zos.putNextEntry(ZipEntry("phpMyAdmin-5.2.2-english/index.php"))
                zos.write("<?php echo 'ok';".toByteArray())
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("phpMyAdmin-5.2.2-english/themes/style.css"))
                zos.write("body{}".toByteArray())
                zos.closeEntry()
            }
            baos.toByteArray()
        }

        val target = tempFolder.newFolder("pma")
        val count = PhpMyAdminManager.extractZipSafely(ByteArrayInputStream(zipBytes), target)
        assertEquals(2, count)
        assertTrue(File(target, "index.php").isFile)
        assertTrue(File(target, "themes/style.css").isFile)

        val evilZip = ByteArrayOutputStream().use { baos ->
            ZipOutputStream(baos).use { zos ->
                zos.putNextEntry(ZipEntry("pkg/../../evil.txt"))
                zos.write("bad".toByteArray())
                zos.closeEntry()
            }
            baos.toByteArray()
        }
        var blocked = false
        try {
            PhpMyAdminManager.extractZipSafely(ByteArrayInputStream(evilZip), target)
        } catch (_: SecurityException) {
            blocked = true
        }
        assertTrue(blocked)
    }

    @Test
    fun generatesConfigsAndRouterScript() {
        val cfgPhp = PhpMyAdminManager.generateConfigIncPhp("127.0.0.1", 3306, "/tmp/pma", "secret32")
        assertTrue(cfgPhp.contains("\$cfg['Servers'][\$i]['port'] = '3306'"))
        assertTrue(cfgPhp.contains("\$cfg['blowfish_secret'] = 'secret32'"))

        val phpIni = NativeStackManager.generatePhpIni("/tmp/sess", "/tmp/php", 3306, 1025)
        assertTrue(phpIni.contains("mysqli.default_port = 3306"))
        assertTrue(phpIni.contains("smtp_port = 1025"))

        val myCnf = NativeStackManager.generateMyCnf("/data/mysql", "/tmp", "/tmp/mysql.sock", 3306, "/share")
        assertTrue(myCnf.contains("port=3306"))
        assertTrue(myCnf.contains("lc-messages-dir=/share/english"))

        val router = NativeStackManager.generatePhpRouterScript("/sdcard/laragon/www", "/sdcard/laragon/etc/apps/phpMyAdmin")
        assertTrue(router.contains("'/phpmyadmin'"))

        val bootstrap = NativeStackManager.buildMariaDbBootstrapSql("CREATE TABLE db (id INT);", "INSERT INTO db VALUES (1);")
        assertTrue(bootstrap.contains("USE mysql;"))
        assertTrue(bootstrap.contains("'root'@'127.0.0.1'"))
        assertTrue(bootstrap.contains("FLUSH PRIVILEGES;"))
    }

    @Test
    fun servesPhpMyAdminRedirectStatusAndReverseProxy() {
        val www = tempFolder.newFolder("www")
        val pma = tempFolder.newFolder("pma")
        File(pma, "index.php").writeText("<?php echo 'pma';")

        // 1. Offline PHP: /phpmyadmin -> 302, /phpmyadmin/ -> 200 status page
        val offlineServer = EmbeddedHttpServer(
            documentRoot = www,
            port = 0,
            phpProxyEnabled = false,
            phpMyAdminDir = pma
        )
        offlineServer.start()
        try {
            val redir = rawGet(offlineServer.actualPort, "/phpmyadmin")
            assertTrue(redir.startsWith("HTTP/1.1 302 Found"))
            assertTrue(redir.contains("Location: /phpmyadmin/"))

            val statusPage = rawGet(offlineServer.actualPort, "/phpmyadmin/")
            assertTrue(statusPage.startsWith("HTTP/1.1 200 OK"))
            assertTrue(statusPage.contains("phpMyAdmin 5.2.2"))
        } finally {
            offlineServer.stop()
        }

        // 2. Mock PHP server online: /phpmyadmin/ forwards cleanly
        val mockPhp = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
        val mockThread = Thread {
            try {
                mockPhp.accept().use { client ->
                    val body = "MOCK_PHPMYADMIN_RESPONSE"
                    val resp = "HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body"
                    client.getOutputStream().write(resp.toByteArray(StandardCharsets.UTF_8))
                    client.getOutputStream().flush()
                }
            } catch (_: Exception) {
            }
        }.apply { isDaemon = true; start() }

        val proxyServer = EmbeddedHttpServer(
            documentRoot = www,
            port = 0,
            phpProxyEnabled = true,
            phpProxyPort = mockPhp.localPort,
            phpMyAdminDir = pma
        )
        proxyServer.start()
        try {
            val proxied = rawGet(proxyServer.actualPort, "/phpmyadmin/")
            assertTrue(proxied.contains("MOCK_PHPMYADMIN_RESPONSE"))
        } finally {
            proxyServer.stop()
            mockPhp.close()
            mockThread.interrupt()
        }
    }

    private fun rawGet(port: Int, path: String): String {
        Socket().use { s ->
            s.connect(InetSocketAddress("127.0.0.1", port), 2000)
            s.getOutputStream().write("GET $path HTTP/1.1\r\nHost: 127.0.0.1\r\nConnection: close\r\n\r\n".toByteArray())
            s.getOutputStream().flush()
            return s.getInputStream().readBytes().toString(StandardCharsets.UTF_8)
        }
    }
}
