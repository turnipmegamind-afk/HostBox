package id.pondok.core

/** Parses lines produced by "apt-get -o APT::Status-Fd=1". */
object AptProgress {
    data class Progress(val downloading: Boolean, val percent: Int, val message: String)

    fun parse(line: String): Progress? {
        val parts = line.split(':', limit = 4)
        if (parts.size < 4) return null
        val downloading = when (parts[0]) {
            "dlstatus" -> true
            "pmstatus" -> false
            else -> return null
        }
        // Architecture-qualified names ("pkg:arm64") add one field.
        val rest = parts[2].toDoubleOrNull()?.let { it to parts[3] }
            ?: parts[3].split(':', limit = 2).let { p -> (p[0].toDoubleOrNull() ?: return null) to p.getOrElse(1) { "" } }
        return Progress(downloading, rest.first.toInt().coerceIn(0, 100), rest.second.trim())
    }
}

/** Removes secrets before anything is written to a log. */
object Redactor {
    private val rules = listOf(
        Regex("\\b\\d{6,12}:[A-Za-z0-9_-]{30,}") to "[token]",
        Regex("\\beyJ[A-Za-z0-9_-]{20,}(\\.[A-Za-z0-9_-]+)*") to "[token]",
        Regex("(?i)((?:password|passwd|token|secret|api[_-]?key|identified by)[\"']?\\s*[=: ]\\s*)(\"[^\"]*\"|'[^']*'|\\S+)") to "$1[hidden]",
        Regex("(?i)((?:pairing[ _-]?code|kode[ _-]?pairing)\\D{0,5})[A-Z0-9]{4}-?[A-Z0-9]{4}") to "$1[hidden]",
        Regex("(?<![\\d.])\\+?\\d{10,15}(?![\\d.])") to "[number]",
    )

    fun clean(line: String): String = rules.fold(line) { acc, (regex, replacement) -> regex.replace(acc, replacement) }

    fun mask(secret: String): String = if (secret.length <= 8) "••••" else "••••" + secret.takeLast(4)
}

object Shell {
    /** Single-quotes a value for POSIX sh. */
    fun quote(value: String): String {
        require(value.indexOf('\u0000') < 0) { "NUL byte" }
        return "'" + value.replace("'", "'\\''") + "'"
    }
}

object Validate {
    private val name = Regex("[a-z][a-z0-9_-]{0,31}")
    private val envKey = Regex("[A-Za-z_][A-Za-z0-9_]{0,63}")

    fun isName(value: String) = name.matches(value)
    fun isDatabaseName(value: String) = Regex("[a-z][a-z0-9_]{0,62}").matches(value) &&
        value !in setOf("mysql", "postgres", "information_schema", "performance_schema", "sys", "template0", "template1")
    fun isUserPort(port: Int) = port in 1024..65535
    fun isEnvKey(value: String) = envKey.matches(value) && value !in setOf("LD_PRELOAD", "LD_LIBRARY_PATH", "PATH")
    fun isHttpsUrl(value: String) = value.startsWith("https://") && value.none { it.isWhitespace() }

    fun parseEnv(text: String): Map<String, String> = text.lines().filter { it.isNotBlank() }.associate {
        val key = it.substringBefore('=').trim()
        require('=' in it && isEnvKey(key)) { CoreText.pick("Variabel tidak valid: $key", "Invalid variable: $key") }
        key to it.substringAfter('=')
    }

    private val destructive = Regex("(?i)\\b(drop|delete|truncate|alter|update|grant|revoke|replace)\\b")
    /** Deliberately over-cautious: a keyword inside a string also asks for confirmation. */
    fun isDestructiveSql(sql: String) = destructive.containsMatchIn(sql)

    private val tunnelUrl = Regex("https://[a-z0-9-]+\\.trycloudflare\\.com")
    fun findTunnelUrl(line: String): String? = tunnelUrl.find(line)?.value
}

/** Language for the few messages produced here; the app sets [english] from its language setting. */
object CoreText {
    @Volatile var english = false
    fun pick(id: String, en: String) = if (english) en else id
}
