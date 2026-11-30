package app.carry.core.sync

/** Which srvsvc share types we show in the folder picker (MS-SRVS). */
object ShareFilter {
    const val STYPE_DISKTREE = 0
    const val STYPE_PRINTQ = 1
    const val STYPE_DEVICE = 2
    const val STYPE_IPC = 3

    fun diskTree(type: Int, name: String): Boolean {
        if (ShareNames.tidy(name) == null) return false
        val kind = type and 0xFFFF
        if (kind == STYPE_IPC || kind == STYPE_PRINTQ || kind == STYPE_DEVICE) return false
        return kind == STYPE_DISKTREE
    }

    /** Level-0 listings have no type; drop obvious IPC and print names. */
    fun looksLikeDiskShare(name: String): Boolean {
        val tidy = ShareNames.tidy(name) ?: return false
        val upper = tidy.uppercase()
        if (upper == "IPC" || upper.startsWith("IPC")) return false
        if (upper.contains("PRINT")) return false
        return true
    }
}