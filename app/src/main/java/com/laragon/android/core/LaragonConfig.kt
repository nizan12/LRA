package com.laragon.android.core

data class LaragonSettings(
    val language: String = "id",
    val autoStartAll: Boolean = false,
    val autoVirtualHosts: Boolean = true,
    val autoCreateDatabase: Boolean = true,
    val hostnamePattern: String = "{name}.localhost",
    val httpEnabled: Boolean = true,
    val httpPort: Int = 8080,
    val bindLan: Boolean = false,
    val smtpEnabled: Boolean = true,
    val smtpPort: Int = 1025,
    val phpProxyEnabled: Boolean = true,
    val phpProxyPort: Int = 9000,
    val mysqlEnabled: Boolean = true,
    val mysqlPort: Int = 3306
)

object LaragonConfig {

    fun parseIni(text: String): LaragonSettings {
        var settings = LaragonSettings()
        var currentSection = ""

        text.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) {
                return@forEach
            }
            if (line.startsWith("[") && line.endsWith("]")) {
                currentSection = line.substring(1, line.length - 1).trim().lowercase()
                return@forEach
            }
            val eqIndex = line.indexOf('=')
            if (eqIndex <= 0) return@forEach

            val key = line.substring(0, eqIndex).trim()
            val value = line.substring(eqIndex + 1).trim()

            settings = applySetting(settings, currentSection, key, value)
        }
        return settings
    }

    private fun applySetting(
        current: LaragonSettings,
        section: String,
        key: String,
        value: String
    ): LaragonSettings {
        return when (section) {
            "preferences", "" -> when (key) {
                "Lang" -> current.copy(language = normalizeLanguage(value))
                "AutoStartAll" -> current.copy(autoStartAll = parseBool(value, current.autoStartAll))
                "AutoVirtualHosts" -> current.copy(autoVirtualHosts = parseBool(value, current.autoVirtualHosts))
                "AutoCreateDatabase" -> current.copy(autoCreateDatabase = parseBool(value, current.autoCreateDatabase))
                "HostnamePattern" -> if (value.isNotEmpty()) current.copy(hostnamePattern = value) else current
                else -> current
            }
            "http" -> when (key) {
                "Use" -> current.copy(httpEnabled = parseBool(value, current.httpEnabled))
                "Port" -> current.copy(httpPort = parsePort(value, current.httpPort))
                "BindLan" -> current.copy(bindLan = parseBool(value, current.bindLan))
                else -> current
            }
            "smtp" -> when (key) {
                "Use" -> current.copy(smtpEnabled = parseBool(value, current.smtpEnabled))
                "Port" -> current.copy(smtpPort = parsePort(value, current.smtpPort))
                else -> current
            }
            "php" -> when (key) {
                "Use" -> current.copy(phpProxyEnabled = parseBool(value, current.phpProxyEnabled))
                "Port" -> current.copy(phpProxyPort = parsePort(value, current.phpProxyPort))
                else -> current
            }
            "mysql" -> when (key) {
                "Use" -> current.copy(mysqlEnabled = parseBool(value, current.mysqlEnabled))
                "Port" -> current.copy(mysqlPort = parsePort(value, current.mysqlPort))
                else -> current
            }
            else -> current
        }
    }

    fun toIni(settings: LaragonSettings): String {
        fun b(flag: Boolean) = if (flag) "-1" else "0"
        return buildString {
            appendLine("[preferences]")
            appendLine("Lang=${settings.language}")
            appendLine("AutoStartAll=${b(settings.autoStartAll)}")
            appendLine("AutoVirtualHosts=${b(settings.autoVirtualHosts)}")
            appendLine("AutoCreateDatabase=${b(settings.autoCreateDatabase)}")
            appendLine("HostnamePattern=${settings.hostnamePattern}")
            appendLine()
            appendLine("[http]")
            appendLine("Use=${b(settings.httpEnabled)}")
            appendLine("Port=${settings.httpPort}")
            appendLine("BindLan=${b(settings.bindLan)}")
            appendLine()
            appendLine("[smtp]")
            appendLine("Use=${b(settings.smtpEnabled)}")
            appendLine("Port=${settings.smtpPort}")
            appendLine()
            appendLine("[php]")
            appendLine("Use=${b(settings.phpProxyEnabled)}")
            appendLine("Port=${settings.phpProxyPort}")
            appendLine()
            appendLine("[mysql]")
            appendLine("Use=${b(settings.mysqlEnabled)}")
            appendLine("Port=${settings.mysqlPort}")
        }
    }

    private fun parseBool(raw: String, default: Boolean): Boolean {
        return when (raw.lowercase()) {
            "-1", "1", "true", "yes", "on" -> true
            "0", "false", "no", "off" -> false
            else -> default
        }
    }

    private fun parsePort(raw: String, default: Int): Int {
        val parsed = raw.toIntOrNull() ?: return default
        return if (parsed in 1024..65535) parsed else default
    }

    private fun normalizeLanguage(raw: String): String {
        return when (raw.lowercase()) {
            "id", "indonesian", "indonesia" -> "id"
            "en", "english" -> "en"
            else -> "id"
        }
    }
}
