package id.pondok.core

/** Decides which node_modules folders are skipped. Nested ones ship with the script and cannot be reinstalled. */
object NodeModules {
    private fun index(path: String) = path.split('/').indexOf("node_modules")

    /** A ZIP may have one wrapper folder, so depth 0 and 1 both count as the project root. */
    fun skipInZip(path: String) = index(path) in 0..1

    fun skipInFolder(path: String) = index(path) == 0

    /** Under root/scripts/<name>/ only the top-level node_modules is skipped; elsewhere all are. */
    fun skipInBackup(path: String): Boolean {
        val i = index(path)
        return i >= 0 && !(path.startsWith("root/scripts/") && i >= 4)
    }
}
