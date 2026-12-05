package com.laragon.android.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.laragon.android.LaragonApp
import com.laragon.android.core.AppTemplate
import com.laragon.android.core.DatabaseInfo
import com.laragon.android.core.LaragonSettings
import com.laragon.android.core.LogCategory
import com.laragon.android.core.LogEntry
import com.laragon.android.core.NetworkUtils
import com.laragon.android.core.QueryResult
import com.laragon.android.core.QuickAppScaffolder
import com.laragon.android.core.SiteInfo
import com.laragon.android.server.CaughtEmail
import com.laragon.android.server.EmbeddedSmtpServer
import com.laragon.android.server.ServicesRuntimeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

data class TerminalLine(
    val text: String,
    val isCommand: Boolean = false,
    val isError: Boolean = false
)

class LaragonViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as LaragonApp
    private val controller = app.controller
    val workspace = controller.workspace
    private val logManager = controller.logManager

    val settings: StateFlow<LaragonSettings> = controller.settings
    val runtimeState: StateFlow<ServicesRuntimeState> = controller.runtimeState
    val emails: StateFlow<List<CaughtEmail>> = controller.emails
    val logs: StateFlow<List<LogEntry>> = logManager.entries

    private val _sites = MutableStateFlow<List<SiteInfo>>(emptyList())
    val sites: StateFlow<List<SiteInfo>> = _sites.asStateFlow()

    private val _currentDir = MutableStateFlow(workspace.wwwDir)
    val currentDir: StateFlow<File> = _currentDir.asStateFlow()

    private val _dirEntries = MutableStateFlow<List<File>>(emptyList())
    val dirEntries: StateFlow<List<File>> = _dirEntries.asStateFlow()

    private val _databases = MutableStateFlow<List<DatabaseInfo>>(emptyList())
    val databases: StateFlow<List<DatabaseInfo>> = _databases.asStateFlow()

    private val _selectedDb = MutableStateFlow("laragon")
    val selectedDb: StateFlow<String> = _selectedDb.asStateFlow()

    private val _tables = MutableStateFlow<List<String>>(emptyList())
    val tables: StateFlow<List<String>> = _tables.asStateFlow()

    private val _queryResult = MutableStateFlow<QueryResult?>(null)
    val queryResult: StateFlow<QueryResult?> = _queryResult.asStateFlow()

    private val _lanIp = MutableStateFlow("127.0.0.1")
    val lanIp: StateFlow<String> = _lanIp.asStateFlow()

    private val _dailyQuote = MutableStateFlow("")
    val dailyQuote: StateFlow<String> = _dailyQuote.asStateFlow()

    private val _terminalLines = MutableStateFlow(
        listOf(
            TerminalLine("Laragon for Android Terminal"),
            TerminalLine("Root: ${workspace.laragonRoot.absolutePath}"),
            TerminalLine("Type 'laragon help' or any Linux shell command (ls, pwd, cat, mkdir...).")
        )
    )
    val terminalLines: StateFlow<List<TerminalLine>> = _terminalLines.asStateFlow()

    private val _terminalCwd = MutableStateFlow(workspace.wwwDir)
    val terminalCwd: StateFlow<File> = _terminalCwd.asStateFlow()

    private val _snackbar = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbar: SharedFlow<String> = _snackbar.asSharedFlow()

    private val _requestedSitesSubTab = MutableStateFlow(0)
    val requestedSitesSubTab: StateFlow<Int> = _requestedSitesSubTab.asStateFlow()

    private val _requestedToolsSubTab = MutableStateFlow(0)
    val requestedToolsSubTab: StateFlow<Int> = _requestedToolsSubTab.asStateFlow()

    private var lastPublicStorageState = workspace.isUsingPublicStorage

    init {
        refreshAll()
        startStatusLoop()
    }

    fun requestSitesSubTab(index: Int) {
        _requestedSitesSubTab.value = index
    }

    fun requestToolsSubTab(index: Int) {
        _requestedToolsSubTab.value = index
    }

    fun refreshStorageState() {
        val currentPublic = workspace.isUsingPublicStorage
        if (currentPublic != lastPublicStorageState) {
            lastPublicStorageState = currentPublic
            controller.onStoragePermissionChanged()
            _currentDir.value = workspace.wwwDir
            _terminalCwd.value = workspace.wwwDir
            refreshAll()
            emitSnackbar("Document Root: ${workspace.wwwDir.absolutePath}")
        } else {
            controller.refreshRuntimeState()
        }
    }

    fun refreshAll() {
        refreshSites()
        refreshDirectory(_currentDir.value)
        refreshDatabases()
        controller.refreshEmails()
        controller.refreshRuntimeState()
        _lanIp.value = NetworkUtils.getLocalIpAddress()
        val quotes = workspace.loadQuotes()
        if (quotes.isNotEmpty() && _dailyQuote.value.isEmpty()) {
            _dailyQuote.value = quotes.random()
        }
    }

    private fun startStatusLoop() {
        viewModelScope.launch(Dispatchers.IO) {
            while (true) {
                controller.refreshRuntimeState()
                _lanIp.value = NetworkUtils.getLocalIpAddress()
                delay(4000)
            }
        }
    }

    fun toggleAllServices() {
        val st = runtimeState.value
        val anyRunning = st.httpRunning || st.smtpRunning || st.phpRunning || st.mariaDbRunning
        if (anyRunning) {
            controller.stopAll()
        } else {
            controller.startAll()
        }
    }

    fun toggleHttp() {
        if (runtimeState.value.httpRunning) controller.stopHttp() else controller.startHttp()
    }

    fun toggleSmtp() {
        if (runtimeState.value.smtpRunning) controller.stopSmtp() else controller.startSmtp()
    }

    fun togglePhp() {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = controller.togglePhp()
            if (!ok) {
                emitSnackbar("libphp.so belum dibundel — jalankan native-build/build-all.ps1")
            }
        }
    }

    fun toggleMariaDb() {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = controller.toggleMariaDb()
            if (!ok) {
                emitSnackbar("libmariadbd.so belum dibundel — jalankan native-build/build-all.ps1")
            }
        }
    }

    fun openPhpMyAdmin() {
        if (!runtimeState.value.httpRunning) {
            controller.startHttp()
        }
        openInBrowser("http://127.0.0.1:${runtimeState.value.httpPort}/phpmyadmin/")
    }

    fun saveAndRestart(newSettings: LaragonSettings) {
        controller.updateSettings(newSettings)
        controller.restartAll()
        emitSnackbar("Settings saved & services restarted")
    }

    fun refreshSites() {
        _sites.value = workspace.listSites()
    }

    fun createQuickApp(name: String, template: AppTemplate, onDone: (Boolean) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = QuickAppScaffolder.createProject(workspace.wwwDir, name, template)
            result.onSuccess {
                if (settings.value.autoCreateDatabase) {
                    controller.databaseManager.createDatabase(name.trim())
                }
                logManager.log(LogCategory.SYSTEM, "Quick app created: $name (${template.labelEn})")
                refreshSites()
                refreshDirectory(_currentDir.value)
                refreshDatabases()
                emitSnackbar("Project '$name' created!")
                withContext(Dispatchers.Main) { onDone(true) }
            }.onFailure { err ->
                emitSnackbar(err.message ?: "Failed to create project")
                withContext(Dispatchers.Main) { onDone(false) }
            }
        }
    }

    fun deleteSite(site: SiteInfo) {
        viewModelScope.launch(Dispatchers.IO) {
            site.directory.deleteRecursively()
            logManager.log(LogCategory.SYSTEM, "Deleted site: ${site.name}")
            refreshSites()
            refreshDirectory(_currentDir.value)
            emitSnackbar("Deleted '${site.name}'")
        }
    }

    fun navigateToDir(dir: File) {
        if (dir.exists() && dir.isDirectory) {
            _currentDir.value = dir
            refreshDirectory(dir)
        }
    }

    fun navigateUp() {
        val current = _currentDir.value
        val rootCanonical = workspace.laragonRoot.canonicalPath
        val parent = current.parentFile ?: return
        if (parent.canonicalPath.startsWith(rootCanonical)) {
            navigateToDir(parent)
        }
    }

    fun refreshDirectory(dir: File = _currentDir.value) {
        val files = dir.listFiles()
            ?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
            .orEmpty()
        _dirEntries.value = files
    }

    fun createFileInCurrentDir(name: String, isFolder: Boolean) {
        val clean = name.trim()
        if (clean.isEmpty() || clean.contains("/") || clean.contains("\\") || clean == "..") {
            emitSnackbar("Invalid name")
            return
        }
        val target = File(_currentDir.value, clean)
        if (target.exists()) {
            emitSnackbar("Already exists")
            return
        }
        if (isFolder) target.mkdirs() else target.writeText("")
        refreshDirectory()
        refreshSites()
    }

    fun saveEditedFile(file: File, content: String) {
        workspace.writeFileSafely(file, content)
        refreshDirectory()
        emitSnackbar("Saved ${file.name}")
    }

    fun deleteEntry(file: File) {
        file.deleteRecursively()
        refreshDirectory()
        refreshSites()
        emitSnackbar("Deleted ${file.name}")
    }

    fun refreshDatabases() {
        val dbManager = controller.databaseManager
        val list = dbManager.listDatabases()
        _databases.value = list
        if (list.isNotEmpty() && list.none { it.name == _selectedDb.value }) {
            _selectedDb.value = list.first().name
        }
        _tables.value = dbManager.listTables(_selectedDb.value)
    }

    fun selectDatabase(name: String) {
        _selectedDb.value = name
        _tables.value = controller.databaseManager.listTables(name)
        _queryResult.value = null
    }

    fun createDatabase(name: String) {
        controller.databaseManager.createDatabase(name).onSuccess {
            logManager.log(LogCategory.DATABASE, "Created database '$name'")
            refreshDatabases()
            selectDatabase(name.trim())
            emitSnackbar("Database '$name' created")
        }.onFailure {
            emitSnackbar(it.message ?: "Failed to create database")
        }
    }

    fun deleteDatabase(name: String) {
        if (controller.databaseManager.deleteDatabase(name)) {
            logManager.log(LogCategory.DATABASE, "Deleted database '$name'")
            refreshDatabases()
            emitSnackbar("Database '$name' deleted")
        }
    }

    fun runSql(sql: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val dbManager = controller.databaseManager
            val res = dbManager.executeQuery(_selectedDb.value, sql)
            _queryResult.value = res
            if (res.error == null) {
                logManager.log(LogCategory.DATABASE, "[${_selectedDb.value}] ${res.affectedMessage}")
                _tables.value = dbManager.listTables(_selectedDb.value)
                refreshDatabases()
            } else {
                logManager.log(LogCategory.ERROR, "SQL error: ${res.error}")
            }
        }
    }

    fun exportSelectedDatabase() {
        viewModelScope.launch(Dispatchers.IO) {
            controller.databaseManager.exportSqlDump(_selectedDb.value)
                .onSuccess { file ->
                    logManager.log(LogCategory.DATABASE, "Exported ${file.name}")
                    emitSnackbar("Exported to data/${file.name}")
                }
                .onFailure {
                    emitSnackbar(it.message ?: "Export failed")
                }
        }
    }

    fun sendTestEmail(from: String, to: String, subject: String, body: String) {
        viewModelScope.launch(Dispatchers.IO) {
            if (!runtimeState.value.smtpRunning) {
                controller.startSmtp()
                delay(200)
            }
            val port = runtimeState.value.smtpPort
            EmbeddedSmtpServer.sendTestEmail(
                port = port,
                from = from,
                to = to,
                subject = subject,
                body = body
            ).onSuccess {
                emitSnackbar("Test email caught on port $port")
            }.onFailure { err ->
                emitSnackbar("SMTP send failed: ${err.message}")
            }
        }
    }

    fun clearAllEmails() = controller.clearEmails()
    fun deleteEmail(id: String) = controller.deleteEmail(id)

    fun runTerminalCommand(rawCommand: String) {
        val cmd = rawCommand.trim()
        if (cmd.isEmpty()) return

        appendTerminalLine("$ $cmd", isCommand = true)

        when {
            cmd == "clear" -> {
                _terminalLines.value = emptyList()
                return
            }
            cmd.startsWith("cd ") -> {
                val arg = cmd.removePrefix("cd ").trim()
                val target = if (arg == "~") workspace.laragonRoot else File(_terminalCwd.value, arg).canonicalFile
                if (target.exists() && target.isDirectory) {
                    _terminalCwd.value = target
                    appendTerminalLine(target.absolutePath)
                } else {
                    appendTerminalLine("cd: no such directory: $arg", isError = true)
                }
                return
            }
            cmd == "laragon" || cmd == "laragon help" -> {
                appendTerminalLine(
                    """
                    Laragon Android CLI Commands:
                      laragon status  - Show HTTP, PHP, MariaDB, and SMTP status
                      laragon start   - Start all enabled services
                      laragon stop    - Stop all services
                      laragon root    - Show Document Root (www/) path
                      laragon sites   - List websites in www/
                      laragon ip      - Show local & LAN IP addresses
                      clear           - Clear terminal output
                    """.trimIndent()
                )
                return
            }
            cmd == "laragon status" -> {
                val st = runtimeState.value
                appendTerminalLine(
                    "HTTP: ${if (st.httpRunning) "ON (:${st.httpPort})" else "OFF"} | " +
                        "PHP: ${if (st.phpRunning) "ON (:${st.phpPort})" else if (st.phpBinaryFound) "OFF" else "NOT BUNDLED"} | " +
                        "MariaDB: ${if (st.mariaDbRunning) "ON (:${st.mariaDbPort})" else if (st.mariaDbBinaryFound) "OFF" else "NOT BUNDLED"} | " +
                        "SMTP: ${if (st.smtpRunning) "ON (:${st.smtpPort})" else "OFF"}"
                )
                return
            }
            cmd == "laragon start" -> {
                controller.startAll()
                appendTerminalLine("Started Laragon services.")
                return
            }
            cmd == "laragon stop" -> {
                controller.stopAll()
                appendTerminalLine("Stopped Laragon services.")
                return
            }
            cmd == "laragon root" -> {
                appendTerminalLine("Document Root: ${workspace.wwwDir.absolutePath}")
                appendTerminalLine("Public Storage: ${workspace.isUsingPublicStorage}")
                return
            }
            cmd == "laragon sites" -> {
                val list = workspace.listSites()
                if (list.isEmpty()) appendTerminalLine("(no sites in www/)")
                else list.forEach { s ->
                    appendTerminalLine("- ${s.name} -> http://${s.name}.localhost:${runtimeState.value.httpPort}")
                }
                return
            }
            cmd == "laragon ip" -> {
                appendTerminalLine("Loopback: 127.0.0.1 | LAN IP: ${NetworkUtils.getLocalIpAddress()}")
                return
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val proc = ProcessBuilder("sh", "-c", cmd)
                    .directory(_terminalCwd.value)
                    .redirectErrorStream(true)
                    .start()
                val finished = proc.waitFor(8, TimeUnit.SECONDS)
                val out = proc.inputStream.bufferedReader().readText().trimEnd()
                if (out.isNotEmpty()) {
                    out.lines().take(80).forEach { appendTerminalLine(it) }
                }
                if (!finished) {
                    proc.destroyForcibly()
                    appendTerminalLine("[Command timed out after 8s]", isError = true)
                }
                logManager.log(LogCategory.TERMINAL, "$cmd (exit=${if (finished) proc.exitValue() else -1})")
            } catch (e: Exception) {
                appendTerminalLine("Error: ${e.message}", isError = true)
            }
        }
    }

    private fun appendTerminalLine(text: String, isCommand: Boolean = false, isError: Boolean = false) {
        val current = _terminalLines.value.toMutableList()
        current.add(TerminalLine(text, isCommand, isError))
        _terminalLines.value = if (current.size > 250) current.takeLast(250) else current
    }

    fun openInBrowser(url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(intent)
        } catch (e: Exception) {
            emitSnackbar("Cannot open browser: ${e.message}")
        }
    }

    fun copyToClipboard(label: String, text: String) {
        val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        emitSnackbar("Copied: $text")
    }

    fun clearLogs() = logManager.clear()

    fun buildPrettyUrl(siteName: String): String {
        val cfg = settings.value
        val port = runtimeState.value.httpPort
        val host = cfg.hostnamePattern.replace("{name}", siteName)
        return "http://$host:$port"
    }

    fun buildLocalhostSiteUrl(siteName: String): String {
        return "http://127.0.0.1:${runtimeState.value.httpPort}/$siteName/"
    }

    private fun emitSnackbar(msg: String) {
        _snackbar.tryEmit(msg)
    }
}
