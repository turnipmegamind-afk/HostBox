package id.pondok.core

/** Matches packages that can be served by the modules bundled with the APK. */
object NpmVersions {
    private val plain = Regex("""^(\d+)\.(\d+)\.(\d+)$""")
    private val wildcard = Regex("""^(\d+)\.(\d+)\.x$""")

    private data class Version(val major: Int, val minor: Int, val patch: Int) : Comparable<Version> {
        override fun compareTo(other: Version) = compareValuesBy(this, other, { it.major }, { it.minor }, { it.patch })
    }

    private fun parse(text: String): Version? = plain.matchEntire(text)?.let {
        val major = it.groupValues[1].toIntOrNull() ?: return null
        val minor = it.groupValues[2].toIntOrNull() ?: return null
        val patch = it.groupValues[3].toIntOrNull() ?: return null
        Version(major, minor, patch)
    }

    /**
     * A newer bundled release still satisfies caret, tilde and exact requirements, so a
     * security update such as CVE-2026-48063 is not discarded in favour of an older npm install.
     */
    fun matches(bundled: String, requested: String): Boolean {
        val have = parse(bundled) ?: return false
        if (requested == "*") return true
        val body = when {
            requested.startsWith("^") || requested.startsWith("~") -> requested.substring(1)
            else -> requested
        }
        val want = parse(body)
        if (want != null) {
            return when {
                requested.startsWith("^") -> have.major == want.major && have >= want
                requested.startsWith("~") -> have.major == want.major && have.minor == want.minor && have >= want
                else -> have.major == want.major && have.minor == want.minor && have >= want
            }
        }
        val range = wildcard.matchEntire(requested) ?: return false
        val major = range.groupValues[1].toIntOrNull() ?: return false
        val minor = range.groupValues[2].toIntOrNull() ?: return false
        return have.major == major && have.minor == minor && have >= Version(major, minor, 0)
    }
}
