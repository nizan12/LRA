package com.laragon.android.core

import android.content.Context
import java.io.File
import java.io.InputStream
import java.security.SecureRandom
import java.util.zip.ZipInputStream

object PhpMyAdminManager {

    private const val ASSET_ZIP = "phpmyadmin.zip"
    private const val BLOWFISH_CHARS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"

    fun isExtracted(targetDir: File): Boolean {
        return File(targetDir, "index.php").isFile
    }

    fun ensureExtracted(
        context: Context,
        targetDir: File,
        mysqlPort: Int,
        tempDir: File
    ): Boolean {
        return try {
            if (!targetDir.exists()) targetDir.mkdirs()
            if (!tempDir.exists()) tempDir.mkdirs()

            if (!isExtracted(targetDir)) {
                context.assets.open(ASSET_ZIP).use { stream ->
                    extractZipSafely(stream, targetDir)
                }
            }

            val configFile = File(targetDir, "config.inc.php")
            val secret = randomBlowfishSecret()
            configFile.writeText(
                generateConfigIncPhp(
                    mysqlHost = "127.0.0.1",
                    mysqlPort = mysqlPort,
                    tempDir = tempDir.absolutePath,
                    blowfishSecret = secret
                )
            )
            isExtracted(targetDir)
        } catch (_: Exception) {
            false
        }
    }

    fun extractZipSafely(inputStream: InputStream, targetDir: File): Int {
        if (!targetDir.exists()) targetDir.mkdirs()
        val canonicalRoot = targetDir.canonicalPath
        var extractedFiles = 0

        ZipInputStream(inputStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val rawName = entry.name.replace('\\', '/')
                // Strip the single top-level directory (e.g. phpMyAdmin-5.2.2-english/)
                val slashIdx = rawName.indexOf('/')
                val relativePath = if (slashIdx >= 0) rawName.substring(slashIdx + 1) else rawName

                if (relativePath.isNotBlank()) {
                    if (relativePath.contains("..")) {
                        throw SecurityException("Blocked unsafe zip entry: $rawName")
                    }
                    val destFile = File(targetDir, relativePath)
                    val canonicalDest = destFile.canonicalPath
                    if (canonicalDest != canonicalRoot && !canonicalDest.startsWith(canonicalRoot + File.separator)) {
                        throw SecurityException("Blocked zip-slip target: $rawName")
                    }

                    if (entry.isDirectory) {
                        destFile.mkdirs()
                    } else {
                        destFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
                        destFile.outputStream().use { out ->
                            zis.copyTo(out)
                        }
                        extractedFiles++
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return extractedFiles
    }

    fun generateConfigIncPhp(
        mysqlHost: String,
        mysqlPort: Int,
        tempDir: String,
        blowfishSecret: String
    ): String {
        val escapedSecret = blowfishSecret.replace("'", "\\'")
        val escapedTemp = tempDir.replace("\\", "/").replace("'", "\\'")
        return """
            <?php
            declare(strict_types=1);
            ${'$'}cfg['blowfish_secret'] = '$escapedSecret';
            ${'$'}i = 1;
            ${'$'}cfg['Servers'][${'$'}i]['auth_type'] = 'cookie';
            ${'$'}cfg['Servers'][${'$'}i]['host'] = '$mysqlHost';
            ${'$'}cfg['Servers'][${'$'}i]['port'] = '$mysqlPort';
            ${'$'}cfg['Servers'][${'$'}i]['compress'] = false;
            ${'$'}cfg['Servers'][${'$'}i]['AllowNoPassword'] = true;
            ${'$'}cfg['TempDir'] = '$escapedTemp';
            ${'$'}cfg['UploadDir'] = '';
            ${'$'}cfg['SaveDir'] = '';
        """.trimIndent() + "\n"
    }

    private fun randomBlowfishSecret(): String {
        val rng = SecureRandom()
        return buildString(32) {
            repeat(32) {
                append(BLOWFISH_CHARS[rng.nextInt(BLOWFISH_CHARS.length)])
            }
        }
    }
}
