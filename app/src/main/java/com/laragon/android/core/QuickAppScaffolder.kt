package com.laragon.android.core

import java.io.File

enum class AppTemplate(val id: String, val labelEn: String, val labelId: String) {
    BLANK("blank", "Blank", "Kosong (Blank)"),
    PHP_STARTER("php_starter", "PHP Starter", "PHP Starter"),
    LANDING_PAGE("landing_page", "Landing Page", "Landing Page HTML5"),
    REST_API_MOCK("rest_api", "REST API Mock", "REST API Mock (JSON)"),
    WORDPRESS("wordpress", "WordPress", "WordPress (PHP + MariaDB)"),
    LARAVEL("laravel", "Laravel", "Laravel (PHP + MariaDB)")
}

object QuickAppScaffolder {

    private val validNameRegex = Regex("^[a-zA-Z0-9][a-zA-Z0-9_-]{0,48}$")

    fun isValidProjectName(name: String): Boolean {
        return validNameRegex.matches(name)
    }

    fun createProject(wwwDir: File, projectName: String, template: AppTemplate): Result<File> {
        val trimmed = projectName.trim()
        if (!isValidProjectName(trimmed)) {
            return Result.failure(
                IllegalArgumentException("Invalid project name. Use letters, numbers, '-' or '_' without spaces.")
            )
        }

        if (!wwwDir.exists()) wwwDir.mkdirs()
        val projectDir = File(wwwDir, trimmed)
        if (projectDir.exists()) {
            return Result.failure(IllegalStateException("Project '$trimmed' already exists."))
        }

        if (!projectDir.mkdirs()) {
            return Result.failure(IllegalStateException("Failed to create project directory."))
        }

        when (template) {
            AppTemplate.BLANK -> writeBlank(projectDir, trimmed)
            AppTemplate.PHP_STARTER -> writePhpStarter(projectDir, trimmed)
            AppTemplate.LANDING_PAGE -> writeLandingPage(projectDir, trimmed)
            AppTemplate.REST_API_MOCK -> writeRestApiMock(projectDir, trimmed)
            AppTemplate.WORDPRESS -> writeWordPressStarter(projectDir, trimmed)
            AppTemplate.LARAVEL -> writeLaravelStarter(projectDir, trimmed)
        }

        return Result.success(projectDir)
    }

    private fun writeBlank(dir: File, name: String) {
        File(dir, "index.html").writeText(
            """
            <!DOCTYPE html>
            <html lang="en">
            <head>
                <meta charset="UTF-8">
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <title>$name</title>
            </head>
            <body>
                <h1>$name</h1>
                <p>Created with Laragon for Android.</p>
            </body>
            </html>
            """.trimIndent() + "\n"
        )
    }

    private fun writePhpStarter(dir: File, name: String) {
        File(dir, "index.php").writeText(
            """
            <?php
            header('Content-Type: text/html; charset=UTF-8');
            ${'$'}now = date('Y-m-d H:i:s');
            ${'$'}dbStatus = 'Not tested';
            if (class_exists('mysqli')) {
                ${'$'}conn = @new mysqli('127.0.0.1', 'root', '', '', 3306);
                ${'$'}dbStatus = ${'$'}conn->connect_error ? 'MariaDB offline: ' . ${'$'}conn->connect_error : 'Connected to MariaDB (' . ${'$'}conn->server_info . ')';
            }
            ?>
            <!DOCTYPE html>
            <html lang="en">
            <head>
                <meta charset="UTF-8">
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <title>$name - PHP App</title>
                <style>
                    body { font-family: system-ui, sans-serif; max-width: 720px; margin: 40px auto; padding: 0 20px; color: #1e293b; }
                    .card { background: #f8fafc; border: 1px solid #e2e8f0; border-radius: 12px; padding: 24px; }
                    code { background: #e2e8f0; padding: 2px 6px; border-radius: 4px; }
                </style>
            </head>
            <body>
                <div class="card">
                    <h1>$name</h1>
                    <p>Running on PHP <?= PHP_VERSION ?> inside Laragon for Android.</p>
                    <p>MariaDB: <code><?= htmlspecialchars(${'$'}dbStatus) ?></code></p>
                    <p>Server time: <code><?= ${'$'}now ?></code></p>
                </div>
            </body>
            </html>
            """.trimIndent() + "\n"
        )
        File(dir, "index.html").writeText(
            """
            <!DOCTYPE html>
            <html lang="en">
            <head>
                <meta charset="UTF-8">
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <title>$name - PHP Project</title>
                <style>
                    body { font-family: system-ui, sans-serif; max-width: 680px; margin: 40px auto; padding: 0 20px; color: #1e293b; }
                    .card { background: #f0fdfa; border: 1px solid #99f6e4; border-radius: 12px; padding: 24px; }
                </style>
            </head>
            <body>
                <div class="card">
                    <h2>$name (PHP Starter)</h2>
                    <p>File <code>index.php</code> has been created in this folder.</p>
                    <p>When bundled <code>libphp.so</code> is active on port <code>9000</code>, <code>index.php</code> executes automatically.</p>
                </div>
            </body>
            </html>
            """.trimIndent() + "\n"
        )
    }

    private fun writeLandingPage(dir: File, name: String) {
        File(dir, "style.css").writeText(
            """
            * { box-sizing: border-box; margin: 0; padding: 0; }
            body { font-family: system-ui, -apple-system, sans-serif; background: #0f172a; color: #f8fafc; min-height: 100vh; display: grid; place-items: center; padding: 24px; }
            .hero { max-width: 640px; text-align: center; background: #1e293b; border: 1px solid #334155; padding: 48px 32px; border-radius: 16px; }
            .tag { display: inline-block; padding: 6px 12px; border-radius: 999px; background: rgba(56, 178, 172, 0.18); color: #5eead4; font-size: 13px; margin-bottom: 16px; }
            h1 { font-size: 2.2rem; margin-bottom: 12px; }
            p { color: #94a3b8; line-height: 1.6; margin-bottom: 24px; }
            button { background: #0891b2; color: #fff; border: none; padding: 12px 24px; border-radius: 8px; font-weight: 600; cursor: pointer; }
            """.trimIndent() + "\n"
        )
        File(dir, "app.js").writeText(
            """
            document.getElementById('pingBtn')?.addEventListener('click', () => {
                const out = document.getElementById('status');
                out.textContent = 'Ready at ' + new Date().toLocaleTimeString();
            });
            """.trimIndent() + "\n"
        )
        File(dir, "index.html").writeText(
            """
            <!DOCTYPE html>
            <html lang="en">
            <head>
                <meta charset="UTF-8">
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <title>$name</title>
                <link rel="stylesheet" href="style.css">
            </head>
            <body>
                <main class="hero">
                    <span class="tag">Laragon Android</span>
                    <h1>$name</h1>
                    <p>Responsive HTML5, CSS3, and JavaScript starter ready to customize directly from Laragon's built-in file editor.</p>
                    <button id="pingBtn">Test Interaction</button>
                    <p id="status" style="margin-top: 16px; margin-bottom: 0;"></p>
                </main>
                <script src="app.js"></script>
            </body>
            </html>
            """.trimIndent() + "\n"
        )
    }

    private fun writeRestApiMock(dir: File, name: String) {
        val apiDir = File(dir, "api")
        apiDir.mkdirs()
        File(apiDir, "status.json").writeText(
            """
            {
              "app": "$name",
              "status": "ok",
              "environment": "laragon-android",
              "version": "1.1.0"
            }
            """.trimIndent() + "\n"
        )
        File(apiDir, "users.json").writeText(
            """
            [
              { "id": 1, "name": "Adi Pratama", "role": "admin" },
              { "id": 2, "name": "Siti Rahma", "role": "developer" }
            ]
            """.trimIndent() + "\n"
        )
        File(dir, "index.html").writeText(
            """
            <!DOCTYPE html>
            <html lang="en">
            <head>
                <meta charset="UTF-8">
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <title>$name - REST API Mock</title>
                <style>
                    body { font-family: system-ui, sans-serif; max-width: 720px; margin: 32px auto; padding: 0 20px; color: #0f172a; }
                    pre { background: #0f172a; color: #e2e8f0; padding: 16px; border-radius: 8px; overflow-x: auto; }
                    button { padding: 8px 14px; border: none; background: #0891b2; color: #fff; border-radius: 6px; margin-right: 8px; cursor: pointer; }
                </style>
            </head>
            <body>
                <h1>$name API Tester</h1>
                <p>
                    <button onclick="fetchJson('api/status.json')">GET /api/status.json</button>
                    <button onclick="fetchJson('api/users.json')">GET /api/users.json</button>
                </p>
                <pre id="output">Click an endpoint above...</pre>
                <script>
                    async function fetchJson(url) {
                        const res = await fetch(url);
                        const data = await res.json();
                        document.getElementById('output').textContent = JSON.stringify(data, null, 2);
                    }
                </script>
            </body>
            </html>
            """.trimIndent() + "\n"
        )
    }

    private fun writeWordPressStarter(dir: File, name: String) {
        File(dir, "wp-config-sample.php").writeText(
            """
            <?php
            define('DB_NAME', '$name');
            define('DB_USER', 'root');
            define('DB_PASSWORD', '');
            define('DB_HOST', '127.0.0.1:3306');
            define('DB_CHARSET', 'utf8mb4');
            """.trimIndent() + "\n"
        )
        File(dir, "index.html").writeText(
            """
            <!DOCTYPE html>
            <html lang="en">
            <head>
                <meta charset="UTF-8">
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <title>$name - WordPress Ready</title>
                <style>body{font-family:system-ui,sans-serif;max-width:680px;margin:40px auto;padding:0 20px;line-height:1.6;}code{background:#f1f5f9;padding:2px 6px;border-radius:4px;}</style>
            </head>
            <body>
                <h1>$name (WordPress Folder)</h1>
                <p>Extract WordPress source files into <code>${dir.absolutePath}</code> and create database <code>$name</code> via <strong>phpMyAdmin</strong>.</p>
                <p>Database config template saved in <code>wp-config-sample.php</code>.</p>
            </body>
            </html>
            """.trimIndent() + "\n"
        )
    }

    private fun writeLaravelStarter(dir: File, name: String) {
        File(dir, ".env.example").writeText(
            """
            APP_NAME=$name
            APP_ENV=local
            APP_URL=http://$name.localhost:8080
            DB_CONNECTION=mysql
            DB_HOST=127.0.0.1
            DB_PORT=3306
            DB_DATABASE=$name
            DB_USERNAME=root
            DB_PASSWORD=
            """.trimIndent() + "\n"
        )
        File(dir, "index.html").writeText(
            """
            <!DOCTYPE html>
            <html lang="en">
            <head>
                <meta charset="UTF-8">
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <title>$name - Laravel Ready</title>
                <style>body{font-family:system-ui,sans-serif;max-width:680px;margin:40px auto;padding:0 20px;line-height:1.6;}code{background:#f1f5f9;padding:2px 6px;border-radius:4px;}</style>
            </head>
            <body>
                <h1>$name (Laravel Folder)</h1>
                <p>Place your Laravel project into <code>${dir.absolutePath}</code> and configure <code>.env</code> (template generated in <code>.env.example</code>) to connect to MariaDB <code>127.0.0.1:3306</code>.</p>
            </body>
            </html>
            """.trimIndent() + "\n"
        )
    }
}
