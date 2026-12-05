package com.laragon.android.core

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat
import java.io.File

data class SiteInfo(
    val name: String,
    val directory: File,
    val fileCount: Int,
    val hasPhp: Boolean,
    val hasIndex: Boolean
)

class WorkspaceManager(private val context: Context) {

    @Suppress("DEPRECATION")
    val publicLaragonRoot: File by lazy {
        File(Environment.getExternalStorageDirectory(), "laragon")
    }

    val privateFallbackRoot: File by lazy {
        context.getExternalFilesDir(null) ?: context.filesDir
    }

    val internalRuntimeDir: File by lazy {
        File(context.filesDir, "runtime")
    }

    fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    val isUsingPublicStorage: Boolean
        get() = hasAllFilesAccess()

    val laragonRoot: File
        get() = if (hasAllFilesAccess()) publicLaragonRoot else privateFallbackRoot

    val wwwDir: File get() = File(laragonRoot, "www")
    val etcDir: File get() = File(laragonRoot, "etc")
    val appsDir: File get() = File(etcDir, "apps")
    val phpMyAdminDir: File get() = File(appsDir, "phpMyAdmin")
    val usrDir: File get() = File(laragonRoot, "usr")
    val mailDir: File get() = File(usrDir, "mail")
    val dataDir: File get() = File(laragonRoot, "data")
    val logsDir: File get() = File(laragonRoot, "logs")

    val iniFile: File get() = File(etcDir, "laragon.ini")
    val sitesConfFile: File get() = File(etcDir, "sites.conf")
    val phpIniFile: File get() = File(etcDir, "php.ini")
    val myCnfFile: File get() = File(etcDir, "my.cnf")
    val procfileFile: File get() = File(usrDir, "Procfile")
    val quotesFile: File get() = File(usrDir, "quotes.txt")

    // Internal POSIX runtime paths (safe for MariaDB datadir/socket & PHP sessions)
    val mariaDbDataDir: File get() = File(internalRuntimeDir, "mariadb/data")
    val mariaDbTmpDir: File get() = File(internalRuntimeDir, "mariadb/tmp")
    val mariaDbShareDir: File get() = File(internalRuntimeDir, "mariadb/share")
    val mariaDbSocketFile: File get() = File(internalRuntimeDir, "mariadb/mysql.sock")
    val phpSessionsDir: File get() = File(internalRuntimeDir, "php/sessions")
    val phpTmpDir: File get() = File(internalRuntimeDir, "php/tmp")
    val phpRouterFile: File get() = File(internalRuntimeDir, "php/router.php")

    fun ensureInitialized() {
        listOf(
            wwwDir,
            etcDir,
            appsDir,
            phpMyAdminDir,
            usrDir,
            mailDir,
            dataDir,
            logsDir,
            mariaDbDataDir,
            mariaDbTmpDir,
            mariaDbShareDir,
            phpSessionsDir,
            phpTmpDir
        ).forEach { dir ->
            if (!dir.exists()) dir.mkdirs()
        }

        seedAssetIfMissing("default_index.html", File(wwwDir, "index.html"))
        seedAssetIfMissing("default_index.php", File(wwwDir, "index.php"))
        seedAssetIfMissing("quotes.txt", quotesFile)

        if (!iniFile.exists()) {
            iniFile.writeText(LaragonConfig.toIni(LaragonSettings()))
        }
        if (!sitesConfFile.exists()) {
            sitesConfFile.writeText(
                """
                # Laragon for Android - Quick App Configuration
                AutoCreateDatabase=true
                Cached=true

                Blank=empty project
                PHP Starter=index.php + SQLite/MariaDB demo
                Landing Page=Responsive HTML5 + CSS starter
                REST API Mock=JSON API endpoints + test client
                WordPress=WordPress starter for bundled PHP + MariaDB
                Laravel=Laravel starter for bundled PHP + MariaDB
                """.trimIndent() + "\n"
            )
        }
        if (!procfileFile.exists()) {
            procfileFile.writeText(
                """
                # Laragon Android Procfile
                # Format: Name: command
                ; Example: php -S 127.0.0.1:9000
                """.trimIndent() + "\n"
            )
        }
        if (!phpIniFile.exists()) {
            phpIniFile.writeText(
                com.laragon.android.server.NativeStackManager.generatePhpIni(
                    sessionsDir = phpSessionsDir.absolutePath,
                    tmpDir = phpTmpDir.absolutePath,
                    mysqlPort = 3306,
                    smtpPort = 1025
                )
            )
        }
        if (!myCnfFile.exists()) {
            myCnfFile.writeText(
                com.laragon.android.server.NativeStackManager.generateMyCnf(
                    dataDir = mariaDbDataDir.absolutePath,
                    tmpDir = mariaDbTmpDir.absolutePath,
                    socketPath = mariaDbSocketFile.absolutePath,
                    mysqlPort = 3306,
                    shareDir = mariaDbShareDir.takeIf { it.exists() && it.list()?.isNotEmpty() == true }?.absolutePath
                )
            )
        }
    }

    private fun seedAssetIfMissing(assetName: String, target: File) {
        if (target.exists()) return
        try {
            context.assets.open(assetName).use { input ->
                target.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
        } catch (_: Exception) {
            // Optional asset
        }
    }

    fun loadSettings(): LaragonSettings {
        return if (iniFile.exists()) {
            LaragonConfig.parseIni(iniFile.readText())
        } else {
            LaragonSettings()
        }
    }

    fun saveSettings(settings: LaragonSettings) {
        if (!etcDir.exists()) etcDir.mkdirs()
        iniFile.writeText(LaragonConfig.toIni(settings))
    }

    fun listSites(): List<SiteInfo> {
        if (!wwwDir.exists()) return emptyList()
        return wwwDir.listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith(".") }
            ?.sortedBy { it.name.lowercase() }
            ?.map { dir ->
                val children = dir.listFiles()?.toList().orEmpty()
                val hasPhp = children.any { it.isFile && it.extension.equals("php", ignoreCase = true) }
                val hasIndex = children.any {
                    it.isFile && (
                        it.name.equals("index.html", ignoreCase = true) ||
                            it.name.equals("index.htm", ignoreCase = true) ||
                            it.name.equals("index.php", ignoreCase = true)
                        )
                }
                SiteInfo(
                    name = dir.name,
                    directory = dir,
                    fileCount = children.size,
                    hasPhp = hasPhp,
                    hasIndex = hasIndex
                )
            }
            .orEmpty()
    }

    fun loadQuotes(): List<String> {
        if (!quotesFile.exists()) return emptyList()
        return quotesFile.readLines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    fun editableConfigFiles(): List<File> {
        return listOf(iniFile, sitesConfFile, phpIniFile, myCnfFile, procfileFile)
    }

    fun readFileSafely(file: File): String {
        return if (file.exists() && file.isFile) file.readText() else ""
    }

    fun writeFileSafely(file: File, content: String) {
        file.parentFile?.let { if (!it.exists()) it.mkdirs() }
        file.writeText(content)
    }
}
