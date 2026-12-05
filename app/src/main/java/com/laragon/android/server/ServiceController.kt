package com.laragon.android.server

import android.content.Context
import android.content.Intent
import android.os.Build
import com.laragon.android.core.DatabaseManager
import com.laragon.android.core.LaragonSettings
import com.laragon.android.core.LogCategory
import com.laragon.android.core.LogManager
import com.laragon.android.core.PhpMyAdminManager
import com.laragon.android.core.WorkspaceManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ServicesRuntimeState(
    val httpRunning: Boolean = false,
    val httpPort: Int = 8080,
    val smtpRunning: Boolean = false,
    val smtpPort: Int = 1025,
    val phpRunning: Boolean = false,
    val phpPort: Int = 9000,
    val phpBinaryFound: Boolean = false,
    val mariaDbRunning: Boolean = false,
    val mariaDbPort: Int = 3306,
    val mariaDbBinaryFound: Boolean = false,
    val phpMyAdminReady: Boolean = false,
    val isPublicStorage: Boolean = false,
    val documentRootPath: String = "",
    val requestCount: Long = 0L,
    val bindLan: Boolean = false
)

class ServiceController(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val workspace = WorkspaceManager(appContext).apply { ensureInitialized() }
    val logManager = LogManager({ workspace.logsDir })
    var databaseManager = DatabaseManager(workspace.dataDir).apply { ensureDefaultDatabase() }
        private set
    val nativeStack = NativeStackManager(appContext, workspace, logManager)

    private val _settings = MutableStateFlow(workspace.loadSettings())
    val settings: StateFlow<LaragonSettings> = _settings.asStateFlow()

    private val _runtimeState = MutableStateFlow(buildRuntimeSnapshot())
    val runtimeState: StateFlow<ServicesRuntimeState> = _runtimeState.asStateFlow()

    private val _emails = MutableStateFlow<List<CaughtEmail>>(emptyList())
    val emails: StateFlow<List<CaughtEmail>> = _emails.asStateFlow()

    private var httpServer: EmbeddedHttpServer? = null
    private var smtpServer: EmbeddedSmtpServer? = null

    init {
        refreshEmails()
        extractPhpMyAdminAsync()
    }

    private fun extractPhpMyAdminAsync() {
        scope.launch {
            val ok = PhpMyAdminManager.ensureExtracted(
                context = appContext,
                targetDir = workspace.phpMyAdminDir,
                mysqlPort = _settings.value.mysqlPort,
                tempDir = workspace.phpTmpDir
            )
            if (ok) {
                logManager.log(LogCategory.SYSTEM, "phpMyAdmin 5.2.2 ready at /phpmyadmin/")
            }
            refreshRuntimeState()
        }
    }

    fun reloadSettings() {
        _settings.value = workspace.loadSettings()
        refreshRuntimeState()
    }

    fun updateSettings(newSettings: LaragonSettings) {
        workspace.saveSettings(newSettings)
        _settings.value = newSettings
        logManager.log(LogCategory.SYSTEM, "Configuration saved to laragon.ini")
        refreshRuntimeState()
    }

    @Synchronized
    fun onStoragePermissionChanged() {
        val wasHttpRunning = httpServer?.isRunning == true
        workspace.ensureInitialized()
        databaseManager = DatabaseManager(workspace.dataDir).apply { ensureDefaultDatabase() }
        _settings.value = workspace.loadSettings()
        extractPhpMyAdminAsync()
        if (wasHttpRunning) {
            stopHttpInternal()
            startHttpInternal(_settings.value)
        }
        refreshEmails()
        refreshRuntimeState()
        syncForegroundService()
    }

    @Synchronized
    fun startAll() {
        val cfg = _settings.value
        if (cfg.mysqlEnabled && nativeStack.isMariaDbBinaryBundled()) {
            nativeStack.startMariaDb(cfg)
        }
        if (cfg.phpProxyEnabled && nativeStack.isPhpBinaryBundled()) {
            nativeStack.startPhp(cfg)
        }
        if (cfg.httpEnabled) startHttpInternal(cfg)
        if (cfg.smtpEnabled) startSmtpInternal(cfg)
        refreshRuntimeState()
        syncForegroundService()
    }

    @Synchronized
    fun stopAll() {
        stopHttpInternal()
        stopSmtpInternal()
        nativeStack.stopAll()
        refreshRuntimeState()
        syncForegroundService()
    }

    @Synchronized
    fun startHttp() {
        startHttpInternal(_settings.value)
        refreshRuntimeState()
        syncForegroundService()
    }

    @Synchronized
    fun stopHttp() {
        stopHttpInternal()
        refreshRuntimeState()
        syncForegroundService()
    }

    @Synchronized
    fun startSmtp() {
        startSmtpInternal(_settings.value)
        refreshRuntimeState()
        syncForegroundService()
    }

    @Synchronized
    fun stopSmtp() {
        stopSmtpInternal()
        refreshRuntimeState()
        syncForegroundService()
    }

    @Synchronized
    fun togglePhp(): Boolean {
        val cfg = _settings.value
        val result = if (nativeStack.isPhpRunning(cfg.phpProxyPort)) {
            nativeStack.stopPhp()
            true
        } else {
            nativeStack.startPhp(cfg)
        }
        refreshRuntimeState()
        syncForegroundService()
        return result
    }

    @Synchronized
    fun toggleMariaDb(): Boolean {
        val cfg = _settings.value
        val result = if (nativeStack.isMariaDbRunning(cfg.mysqlPort)) {
            nativeStack.stopMariaDb()
            true
        } else {
            nativeStack.startMariaDb(cfg)
        }
        refreshRuntimeState()
        syncForegroundService()
        return result
    }

    @Synchronized
    fun restartAll() {
        stopAll()
        startAll()
    }

    fun refreshRuntimeState() {
        _runtimeState.value = buildRuntimeSnapshot(_runtimeState.value.requestCount)
    }

    private fun buildRuntimeSnapshot(requestCount: Long = 0L): ServicesRuntimeState {
        val cfg = _settings.value
        val stack = nativeStack.currentStatus(cfg)
        return ServicesRuntimeState(
            httpRunning = httpServer?.isRunning == true,
            httpPort = httpServer?.actualPort ?: cfg.httpPort,
            smtpRunning = smtpServer?.isRunning == true,
            smtpPort = smtpServer?.actualPort ?: cfg.smtpPort,
            phpRunning = stack.phpRunning,
            phpPort = cfg.phpProxyPort,
            phpBinaryFound = stack.phpBinaryFound,
            mariaDbRunning = stack.mariaDbRunning,
            mariaDbPort = cfg.mysqlPort,
            mariaDbBinaryFound = stack.mariaDbBinaryFound,
            phpMyAdminReady = stack.phpMyAdminReady,
            isPublicStorage = workspace.isUsingPublicStorage,
            documentRootPath = workspace.wwwDir.absolutePath,
            requestCount = requestCount,
            bindLan = cfg.bindLan
        )
    }

    private fun startHttpInternal(cfg: LaragonSettings) {
        if (httpServer?.isRunning == true) return
        try {
            val bindAddr = if (cfg.bindLan) "0.0.0.0" else "127.0.0.1"
            val server = EmbeddedHttpServer(
                documentRoot = workspace.wwwDir,
                port = cfg.httpPort,
                bindAddress = bindAddr,
                autoVirtualHosts = cfg.autoVirtualHosts,
                phpProxyEnabled = cfg.phpProxyEnabled,
                phpProxyPort = cfg.phpProxyPort,
                phpMyAdminDir = workspace.phpMyAdminDir,
                phpBinaryBundled = nativeStack.isPhpBinaryBundled(),
                mariaDbBinaryBundled = nativeStack.isMariaDbBinaryBundled(),
                mysqlPort = cfg.mysqlPort,
                onLog = { cat, msg -> logManager.log(cat, msg) },
                onRequestCountChanged = { cnt ->
                    _runtimeState.value = _runtimeState.value.copy(requestCount = cnt)
                }
            )
            server.start()
            httpServer = server
        } catch (e: Exception) {
            logManager.log(LogCategory.ERROR, "Failed to start HTTP server: ${e.message}")
        }
    }

    private fun stopHttpInternal() {
        httpServer?.stop()
        httpServer = null
    }

    private fun startSmtpInternal(cfg: LaragonSettings) {
        if (smtpServer?.isRunning == true) return
        try {
            val server = EmbeddedSmtpServer(
                mailDir = workspace.mailDir,
                port = cfg.smtpPort,
                onLog = { cat, msg -> logManager.log(cat, msg) },
                onEmailReceived = { refreshEmails() }
            )
            server.start()
            smtpServer = server
        } catch (e: Exception) {
            logManager.log(LogCategory.ERROR, "Failed to start SMTP server: ${e.message}")
        }
    }

    private fun stopSmtpInternal() {
        smtpServer?.stop()
        smtpServer = null
    }

    fun refreshEmails() {
        val helper = EmbeddedSmtpServer(workspace.mailDir)
        _emails.value = helper.listCaughtEmails()
    }

    fun clearEmails() {
        EmbeddedSmtpServer(workspace.mailDir).clearAll()
        refreshEmails()
    }

    fun deleteEmail(id: String) {
        EmbeddedSmtpServer(workspace.mailDir).deleteEmail(id)
        refreshEmails()
    }

    private fun syncForegroundService() {
        val state = _runtimeState.value
        val anyRunning = state.httpRunning || state.smtpRunning || state.phpRunning || state.mariaDbRunning
        try {
            val intent = Intent(appContext, LaragonForegroundService::class.java)
            if (anyRunning) {
                intent.action = LaragonForegroundService.ACTION_START_OR_UPDATE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    appContext.startForegroundService(intent)
                } else {
                    appContext.startService(intent)
                }
            } else {
                appContext.stopService(intent)
            }
        } catch (e: Exception) {
            logManager.log(LogCategory.ERROR, "Foreground service update failed: ${e.message}")
        }
    }
}
