package com.laragon.android.server

import android.content.Context
import com.laragon.android.core.LaragonSettings
import com.laragon.android.core.LogCategory
import com.laragon.android.core.LogManager
import com.laragon.android.core.PhpMyAdminManager
import com.laragon.android.core.WorkspaceManager
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket

data class NativeStackStatus(
    val phpBinaryFound: Boolean = false,
    val mariaDbBinaryFound: Boolean = false,
    val phpRunning: Boolean = false,
    val mariaDbRunning: Boolean = false,
    val phpMyAdminReady: Boolean = false,
    val phpBinaryPath: String = "",
    val mariaDbBinaryPath: String = "",
    val lastError: String? = null
)

class NativeStackManager(
    private val context: Context,
    private val workspace: WorkspaceManager,
    private val logManager: LogManager
) {
    private val nativeLibDir = File(context.applicationInfo.nativeLibraryDir)
    private val phpBinary = File(nativeLibDir, PHP_BINARY_NAME)
    private val mariaDbBinary = File(nativeLibDir, MARIADB_BINARY_NAME)

    private var phpProcess: Process? = null
    private var mariaDbProcess: Process? = null
    private var lastError: String? = null

    fun isPhpBinaryBundled(): Boolean = phpBinary.isFile
    fun isMariaDbBinaryBundled(): Boolean = mariaDbBinary.isFile

    fun isPhpRunning(port: Int): Boolean {
        val alive = phpProcess?.isAlive == true
        return alive || isPortOpen(port = port)
    }

    fun isMariaDbRunning(port: Int): Boolean {
        val alive = mariaDbProcess?.isAlive == true
        return alive || isPortOpen(port = port)
    }

    fun currentStatus(cfg: LaragonSettings): NativeStackStatus {
        return NativeStackStatus(
            phpBinaryFound = isPhpBinaryBundled(),
            mariaDbBinaryFound = isMariaDbBinaryBundled(),
            phpRunning = isPhpRunning(cfg.phpProxyPort),
            mariaDbRunning = isMariaDbRunning(cfg.mysqlPort),
            phpMyAdminReady = PhpMyAdminManager.isExtracted(workspace.phpMyAdminDir),
            phpBinaryPath = phpBinary.absolutePath,
            mariaDbBinaryPath = mariaDbBinary.absolutePath,
            lastError = lastError
        )
    }

    @Synchronized
    fun startMariaDb(cfg: LaragonSettings): Boolean {
        if (isMariaDbRunning(cfg.mysqlPort)) return true
        if (!mariaDbBinary.isFile) {
            val msg = "Bundled $MARIADB_BINARY_NAME not found in ${nativeLibDir.absolutePath}. Build ARM64 binaries via native-build/."
            lastError = msg
            logManager.log(LogCategory.DATABASE, msg)
            return false
        }

        return try {
            workspace.ensureInitialized()
            extractMariaDbShareIfBundled()
            val sharePath = workspace.mariaDbShareDir.takeIf { it.exists() && it.list()?.isNotEmpty() == true }?.absolutePath
            workspace.myCnfFile.writeText(
                generateMyCnf(
                    dataDir = workspace.mariaDbDataDir.absolutePath,
                    tmpDir = workspace.mariaDbTmpDir.absolutePath,
                    socketPath = workspace.mariaDbSocketFile.absolutePath,
                    mysqlPort = cfg.mysqlPort,
                    shareDir = sharePath
                )
            )

            // Initialize MariaDB system tables on first launch via --bootstrap
            val mysqlSysDir = File(workspace.mariaDbDataDir, "mysql")
            if (!mysqlSysDir.exists()) {
                val sysTables = File(workspace.mariaDbShareDir, "sql/mysql_system_tables.sql")
                val sysData = File(workspace.mariaDbShareDir, "sql/mysql_system_tables_data.sql")
                if (sysTables.isFile && sysData.isFile) {
                    logManager.log(LogCategory.DATABASE, "Bootstrapping MariaDB system tables...")
                    val bootstrapSql = buildMariaDbBootstrapSql(
                        systemTablesSql = sysTables.readText(),
                        systemDataSql = sysData.readText()
                    )
                    val initProc = ProcessBuilder(
                        mariaDbBinary.absolutePath,
                        "--defaults-file=${workspace.myCnfFile.absolutePath}",
                        "--bootstrap",
                        "--skip-grant-tables=0",
                        "--loose-innodb-buffer-pool-size=16M"
                    ).apply {
                        environment()["LD_LIBRARY_PATH"] = nativeLibDir.absolutePath
                        redirectErrorStream(true)
                    }.start()
                    initProc.outputStream.bufferedWriter().use { writer ->
                        writer.write(bootstrapSql)
                        writer.flush()
                    }
                    streamOutput(initProc, LogCategory.DATABASE, "mariadbd-bootstrap")
                    val exitCode = initProc.waitFor()
                    logManager.log(LogCategory.DATABASE, "MariaDB bootstrap finished (exit=$exitCode)")
                } else {
                    logManager.log(LogCategory.ERROR, "MariaDB bootstrap SQL files missing in ${workspace.mariaDbShareDir.absolutePath}/sql")
                }
            }

            val proc = ProcessBuilder(
                mariaDbBinary.absolutePath,
                "--defaults-file=${workspace.myCnfFile.absolutePath}"
            ).apply {
                environment()["LD_LIBRARY_PATH"] = nativeLibDir.absolutePath
                redirectErrorStream(true)
            }.start()

            mariaDbProcess = proc
            streamOutput(proc, LogCategory.DATABASE, "mariadbd")

            val ready = waitForPort(port = cfg.mysqlPort, timeoutMs = 4_000)
            if (ready) {
                lastError = null
                logManager.log(LogCategory.DATABASE, "MariaDB started on 127.0.0.1:${cfg.mysqlPort}")
            } else {
                logManager.log(LogCategory.ERROR, "MariaDB process started but port ${cfg.mysqlPort} did not respond")
            }
            ready
        } catch (e: Exception) {
            lastError = e.message
            logManager.log(LogCategory.ERROR, "Failed to start MariaDB: ${e.message}")
            false
        }
    }

    @Synchronized
    fun stopMariaDb() {
        val proc = mariaDbProcess ?: return
        try {
            proc.destroy()
            if (proc.isAlive) proc.destroyForcibly()
            logManager.log(LogCategory.DATABASE, "MariaDB stopped")
        } catch (_: Exception) {
        } finally {
            mariaDbProcess = null
        }
    }

    @Synchronized
    fun startPhp(cfg: LaragonSettings): Boolean {
        if (isPhpRunning(cfg.phpProxyPort)) return true
        if (!phpBinary.isFile) {
            val msg = "Bundled $PHP_BINARY_NAME not found in ${nativeLibDir.absolutePath}. Build ARM64 binaries via native-build/."
            lastError = msg
            logManager.log(LogCategory.PHP, msg)
            return false
        }

        return try {
            workspace.ensureInitialized()
            workspace.phpIniFile.writeText(
                generatePhpIni(
                    sessionsDir = workspace.phpSessionsDir.absolutePath,
                    tmpDir = workspace.phpTmpDir.absolutePath,
                    mysqlPort = cfg.mysqlPort,
                    smtpPort = cfg.smtpPort
                )
            )
            workspace.phpRouterFile.parentFile?.mkdirs()
            workspace.phpRouterFile.writeText(
                generatePhpRouterScript(
                    wwwDir = workspace.wwwDir.absolutePath,
                    phpMyAdminDir = workspace.phpMyAdminDir.absolutePath
                )
            )

            val proc = ProcessBuilder(
                phpBinary.absolutePath,
                "-S",
                "127.0.0.1:${cfg.phpProxyPort}",
                "-t",
                workspace.wwwDir.absolutePath,
                "-c",
                workspace.phpIniFile.absolutePath,
                workspace.phpRouterFile.absolutePath
            ).apply {
                environment()["LD_LIBRARY_PATH"] = nativeLibDir.absolutePath
                redirectErrorStream(true)
            }.start()

            phpProcess = proc
            streamOutput(proc, LogCategory.PHP, "php")

            val ready = waitForPort(port = cfg.phpProxyPort, timeoutMs = 3_000)
            if (ready) {
                lastError = null
                logManager.log(LogCategory.PHP, "PHP server started on 127.0.0.1:${cfg.phpProxyPort}")
            } else {
                logManager.log(LogCategory.ERROR, "PHP process started but port ${cfg.phpProxyPort} did not respond")
            }
            ready
        } catch (e: Exception) {
            lastError = e.message
            logManager.log(LogCategory.ERROR, "Failed to start PHP: ${e.message}")
            false
        }
    }

    @Synchronized
    fun stopPhp() {
        val proc = phpProcess ?: return
        try {
            proc.destroy()
            if (proc.isAlive) proc.destroyForcibly()
            logManager.log(LogCategory.PHP, "PHP server stopped")
        } catch (_: Exception) {
        } finally {
            phpProcess = null
        }
    }

    @Synchronized
    fun stopAll() {
        stopPhp()
        stopMariaDb()
    }

    private fun extractMariaDbShareIfBundled() {
        val target = workspace.mariaDbShareDir
        if (target.exists() && (target.list()?.isNotEmpty() == true)) return
        try {
            val entries = context.assets.list("mariadb_share").orEmpty()
            if (entries.isEmpty()) return
            copyAssetTree("mariadb_share", target)
        } catch (_: Exception) {
        }
    }

    private fun copyAssetTree(assetPath: String, destDir: File) {
        val children = context.assets.list(assetPath).orEmpty()
        if (children.isEmpty()) {
            destDir.parentFile?.mkdirs()
            context.assets.open(assetPath).use { input ->
                destDir.outputStream().use { out -> input.copyTo(out) }
            }
        } else {
            destDir.mkdirs()
            for (child in children) {
                copyAssetTree("$assetPath/$child", File(destDir, child))
            }
        }
    }

    private fun streamOutput(proc: Process, category: LogCategory, tag: String) {
        Thread({
            try {
                proc.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        if (line.isNotBlank()) {
                            logManager.log(category, "[$tag] $line")
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }, "LaragonProcLog-$tag").apply {
            isDaemon = true
            start()
        }
    }

    private fun waitForPort(host: String = "127.0.0.1", port: Int, timeoutMs: Int): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (isPortOpen(host, port, 150)) return true
            try {
                Thread.sleep(100)
            } catch (_: InterruptedException) {
                break
            }
        }
        return false
    }

    companion object {
        const val PHP_BINARY_NAME = "libphp.so"
        const val MARIADB_BINARY_NAME = "libmariadbd.so"

        fun isPortOpen(host: String = "127.0.0.1", port: Int, timeoutMs: Int = 200): Boolean {
            return try {
                Socket().use { s ->
                    s.connect(InetSocketAddress(host, port), timeoutMs)
                    true
                }
            } catch (_: Exception) {
                false
            }
        }

        fun generatePhpIni(
            sessionsDir: String,
            tmpDir: String,
            mysqlPort: Int,
            smtpPort: Int
        ): String {
            return """
                [PHP]
                engine = On
                memory_limit = 256M
                upload_max_filesize = 64M
                post_max_size = 64M
                max_execution_time = 120
                date.timezone = Asia/Jakarta
                sys_temp_dir = "$tmpDir"
                upload_tmp_dir = "$tmpDir"

                [Session]
                session.save_handler = files
                session.save_path = "$sessionsDir"

                [MySQLi]
                mysqli.default_port = $mysqlPort
                mysqli.default_host = 127.0.0.1

                [Pdo_mysql]
                pdo_mysql.default_socket =

                [mail function]
                SMTP = 127.0.0.1
                smtp_port = $smtpPort
            """.trimIndent() + "\n"
        }

        fun generateMyCnf(
            dataDir: String,
            tmpDir: String,
            socketPath: String,
            mysqlPort: Int,
            shareDir: String? = null
        ): String {
            val langLine = if (!shareDir.isNullOrBlank()) {
                "lc-messages-dir=$shareDir/english"
            } else {
                "# lc-messages-dir=auto"
            }
            return """
                [mysqld]
                datadir=$dataDir
                tmpdir=$tmpDir
                socket=$socketPath
                bind-address=127.0.0.1
                port=$mysqlPort
                character-set-server=utf8mb4
                collation-server=utf8mb4_unicode_ci
                innodb_buffer_pool_size=32M
                max_connections=32
                $langLine

                [client]
                host=127.0.0.1
                port=$mysqlPort
                socket=$socketPath
            """.trimIndent() + "\n"
        }

        fun generatePhpRouterScript(wwwDir: String, phpMyAdminDir: String): String {
            val escapedWww = wwwDir.replace("\\", "/").replace("'", "\\'")
            val escapedPma = phpMyAdminDir.replace("\\", "/").replace("'", "\\'")
            return """
                <?php
                ${'$'}uri = parse_url(${'$'}_SERVER['REQUEST_URI'] ?? '/', PHP_URL_PATH) ?: '/';
                ${'$'}wwwRoot = realpath('$escapedWww') ?: '$escapedWww';
                ${'$'}pmaRoot = realpath('$escapedPma') ?: '$escapedPma';

                if (${'$'}uri === '/phpmyadmin' || strpos(${'$'}uri, '/phpmyadmin/') === 0) {
                    ${'$'}rel = substr(${'$'}uri, strlen('/phpmyadmin'));
                    if (${'$'}rel === '' || ${'$'}rel === '/') {
                        ${'$'}rel = '/index.php';
                    }
                    ${'$'}target = realpath(${'$'}pmaRoot . ${'$'}rel);
                    if (${'$'}target && strpos(${'$'}target, ${'$'}pmaRoot) === 0) {
                        if (is_dir(${'$'}target)) {
                            ${'$'}target = ${'$'}target . '/index.php';
                        }
                        if (is_file(${'$'}target)) {
                            if (strtolower(pathinfo(${'$'}target, PATHINFO_EXTENSION)) === 'php') {
                                chdir(dirname(${'$'}target));
                                require ${'$'}target;
                                return true;
                            }
                            return serveStatic(${'$'}target);
                        }
                    }
                    http_response_code(404);
                    echo 'Not Found in phpMyAdmin';
                    return true;
                }

                ${'$'}candidate = realpath(${'$'}wwwRoot . ${'$'}uri);
                if (${'$'}candidate && strpos(${'$'}candidate, ${'$'}wwwRoot) === 0 && is_file(${'$'}candidate)) {
                    return false;
                }
                return false;

                function serveStatic(string ${'$'}file): bool {
                    ${'$'}ext = strtolower(pathinfo(${'$'}file, PATHINFO_EXTENSION));
                    ${'$'}types = [
                        'css' => 'text/css; charset=UTF-8',
                        'js' => 'application/javascript; charset=UTF-8',
                        'json' => 'application/json; charset=UTF-8',
                        'png' => 'image/png',
                        'jpg' => 'image/jpeg',
                        'jpeg' => 'image/jpeg',
                        'gif' => 'image/gif',
                        'svg' => 'image/svg+xml',
                        'ico' => 'image/x-icon',
                        'woff' => 'font/woff',
                        'woff2' => 'font/woff2',
                        'ttf' => 'font/ttf',
                    ];
                    header('Content-Type: ' . (${'$'}types[${'$'}ext] ?? 'application/octet-stream'));
                    readfile(${'$'}file);
                    return true;
                }
            """.trimIndent() + "\n"
        }

        fun buildMariaDbBootstrapSql(systemTablesSql: String, systemDataSql: String): String {
            return buildString {
                appendLine("CREATE DATABASE IF NOT EXISTS mysql;")
                appendLine("USE mysql;")
                appendLine(systemTablesSql)
                appendLine(systemDataSql)
                appendLine("CREATE USER IF NOT EXISTS 'root'@'127.0.0.1' IDENTIFIED BY '';")
                appendLine("GRANT ALL PRIVILEGES ON *.* TO 'root'@'127.0.0.1' WITH GRANT OPTION;")
                appendLine("CREATE USER IF NOT EXISTS 'root'@'localhost' IDENTIFIED BY '';")
                appendLine("GRANT ALL PRIVILEGES ON *.* TO 'root'@'localhost' WITH GRANT OPTION;")
                appendLine("FLUSH PRIVILEGES;")
            }
        }
    }
}
