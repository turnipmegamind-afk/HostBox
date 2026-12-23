package id.pondok.core

import java.io.File

/** Finds the menu image a WhatsApp script reads, without running the script. */
object MenuImages {
    const val DEFAULT = "/root/bots/whatsapp/data/menu.jpg"
    private val NAME = Regex("""(?i)^menu[^/]*\.(jpe?g|png|webp)$""")
    private val JOIN = Regex("""(?:[\w$]+\.)?(?:join|resolve)\(\s*__dirname\s*,([^)]*)\)""")
    private val CONCAT = Regex("""__dirname\s*\+\s*['"`]([^'"`\n]+)['"`]""")
    private val LITERAL = Regex("""(?i)['"`]([^'"`\n]+\.(?:jpe?g|png|webp))['"`]""")
    private val QUOTED = Regex("""['"`]([^'"`]*)['"`]""")
    private val SKIP = setOf("node_modules", "session", "sesi", "vendor", ".git", ".cache")

    fun target(root: File?, directory: String): String {
        if (!directory.startsWith("/root/scripts/")) return DEFAULT
        val fallback = "$directory/data/menu.jpg"
        if (root == null || !root.isDirectory) return fallback
        val relative = existing(root) ?: referenced(root) ?: return fallback
        return "$directory/$relative"
    }

    /** Relative path of an existing menu image, preferring data/menu.jpg. */
    fun existing(root: File?): String? {
        if (root == null || !root.isDirectory) return null
        val found = ArrayList<Pair<Int, String>>()
        fun walk(dir: File, depth: Int) {
            if (depth > 3) return
            dir.listFiles()?.forEach { file ->
                if (file.isDirectory) {
                    if (file.name !in SKIP) walk(file, depth + 1)
                } else if (NAME.matches(file.name)) {
                    relative(root, file.path)?.let { rel ->
                        val priority = if (rel.equals("data/menu.jpg", ignoreCase = true)) 0 else depth + 1
                        found += priority to rel
                    }
                }
            }
        }
        walk(root, 0)
        return found.sortedWith(compareBy<Pair<Int, String>> { it.first }.thenBy { it.second }).firstOrNull()?.second
    }

    private fun referenced(root: File): String? {
        val files = ArrayList<File>()
        fun walk(dir: File, depth: Int) {
            if (depth > 2 || files.size >= 40) return
            dir.listFiles()?.sortedBy { it.name }?.forEach { file ->
                if (file.isDirectory) {
                    if (file.name !in SKIP) walk(file, depth + 1)
                } else if (file.extension.lowercase() in setOf("js", "mjs", "cjs") && file.length() in 1..1_000_000L) {
                    files += file
                }
            }
        }
        walk(root, 0)
        for (file in files) {
            val text = runCatching { file.readText() }.getOrNull() ?: continue
            for (match in JOIN.findAll(text)) {
                val args = match.groupValues[1]
                val parts = QUOTED.findAll(args).map { it.groupValues[1] }.toList()
                if (parts.isEmpty()) continue
                val rest = args.replace(QUOTED, "").replace(",", "").trim()
                if (rest.isNotEmpty()) continue
                relative(root, parts.joinToString("/"))?.let { return it }
            }
            for (match in CONCAT.findAll(text)) {
                relative(root, match.groupValues[1])?.let { return it }
            }
            for (match in LITERAL.findAll(text)) {
                val raw = match.groupValues[1]
                if (raw.contains('$') || raw.startsWith("http", true) || raw.startsWith("data:", true)) continue
                relative(root, raw)?.let { return it }
            }
        }
        return null
    }

    private fun relative(root: File, raw: String): String? {
        var path = raw.replace('\\', '/').trim()
        while (path.startsWith("./")) path = path.substring(2)
        if (path.isEmpty() || path.startsWith("/") || path.contains("://")) return null
        val base = runCatching { root.canonicalFile }.getOrNull() ?: return null
        val file = runCatching { File(base, path).canonicalFile }.getOrNull() ?: return null
        if (!file.path.startsWith(base.path + File.separator)) return null
        if (!NAME.matches(file.name)) return null
        return file.relativeTo(base).invariantSeparatorsPath
    }
}
