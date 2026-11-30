package app.carry.core.sync

import app.carry.core.sync.ShareNames.tidy

/** Tree paths and share lists while the user is picking a destination folder. */
object FolderPick {
    private const val NODE_SEP = "\u0000"

    data class Crumb(val label: String, val share: String, val folder: String)

    fun nodeId(share: String, folder: String): String = share + NODE_SEP + folder

    fun childFolder(parent: String, name: String): String =
        if (parent.isBlank()) name else "${parent.trimEnd('/')}/$name"

    /** Prefixes from the share root through [folder], always starting at "". */
    fun ancestorChain(folder: String): List<String> {
        if (folder.isBlank()) return listOf("")
        val parts = folder.split('/').filter { it.isNotBlank() }
        val chain = mutableListOf("")
        var path = ""
        for (part in parts) {
            path = if (path.isEmpty()) part else "$path/$part"
            chain += path
        }
        return chain
    }

    fun breadcrumbs(share: String, folder: String): List<Crumb> {
        val crumbs = mutableListOf(Crumb(share, share, ""))
        if (folder.isBlank()) return crumbs
        var path = ""
        for (part in folder.split('/').filter { it.isNotBlank() }) {
            path = if (path.isEmpty()) part else "$path/$part"
            crumbs += Crumb(part, share, path)
        }
        return crumbs
    }

    /**
     * Listed shares, names the user typed, and a saved draft share — de-duplicated and ordered.
     * Invalid share names are dropped.
     */
    fun mergeShares(enumerated: List<String>, typed: List<String>, savedShare: String?): List<String> {
        val out = LinkedHashSet<String>()
        for (name in enumerated + typed + listOfNotNull(savedShare)) {
            val clean = tidy(name) ?: continue
            out += clean
        }
        return out.toList()
    }

    fun manualShare(raw: String): String? = tidy(raw)

    fun freshChildName(existing: List<String>): String {
        val taken = existing.map { it.lowercase() }.toSet()
        if ("new folder" !in taken) return "New folder"
        var number = 2
        while ("new folder $number" in taken) number += 1
        return "New folder $number"
    }

    data class TreeRow(val share: String, val folder: String, val name: String, val depth: Int)

    fun treeRows(shares: List<String>, open: Set<String>, kids: Map<String, List<String>>): List<TreeRow> {
        val rows = mutableListOf<TreeRow>()
        fun walk(share: String, folder: String, name: String, depth: Int) {
            rows += TreeRow(share, folder, name, depth)
            val id = nodeId(share, folder)
            if (id !in open) return
            for (child in kids[id].orEmpty()) {
                walk(share, childFolder(folder, child), child, depth + 1)
            }
        }
        shares.forEach { walk(it, "", it, 0) }
        return rows
    }
}