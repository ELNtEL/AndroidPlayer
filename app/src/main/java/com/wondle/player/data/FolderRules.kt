package com.wondle.player.data

/**
 * Which folders count as part of the library. A rule covers its subfolders until a deeper rule
 * overrides it, and anything without a rule is included, so new folders show up by default.
 */
data class FolderRules(
    val included: Set<String> = emptySet(),
    val excluded: Set<String> = emptySet(),
) {
    fun isIncluded(folder: String): Boolean {
        var path = folder
        while (path.isNotEmpty()) {
            if (path in excluded) return false
            if (path in included) return true
            path = path.substringBeforeLast('/', "")
        }
        return true
    }

    /** Applies to the whole subtree, replacing any rules inside it. */
    fun withFolder(path: String, include: Boolean): FolderRules {
        fun Set<String>.outsideSubtree() =
            filterTo(LinkedHashSet()) { it != path && !it.startsWith("$path/") }
        val base = FolderRules(included.outsideSubtree(), excluded.outsideSubtree())
        return when {
            base.isIncluded(path) == include -> base
            include -> base.copy(included = base.included + path)
            else -> base.copy(excluded = base.excluded + path)
        }
    }
}

enum class FolderState { Included, Excluded, Mixed }

data class FolderNode(
    val path: String,
    val name: String,
    val depth: Int,
    val trackCount: Int,
    val state: FolderState,
)

private const val INTERNAL_ROOT = "/storage/emulated/0"

private fun volumeRootOf(folder: String): String =
    if (folder == INTERNAL_ROOT || folder.startsWith("$INTERNAL_ROOT/")) {
        INTERNAL_ROOT
    } else {
        folder.split('/').filter { it.isNotEmpty() }.take(2).joinToString("/", prefix = "/")
    }

/** Flattens folders that contain music, and their parents, into an indented list. */
fun buildFolderTree(folders: List<String>, rules: FolderRules): List<FolderNode> {
    class Tally(val depth: Int, var total: Int = 0, var included: Int = 0)

    val tallies = HashMap<String, Tally>()
    for ((folder, count) in folders.groupingBy { it }.eachCount()) {
        val root = volumeRootOf(folder)
        val isIncluded = rules.isIncluded(folder)
        var path = folder
        while (true) {
            val depth = path.count { it == '/' } - root.count { it == '/' }
            val tally = tallies.getOrPut(path) { Tally(depth) }
            tally.total += count
            if (isIncluded) tally.included += count
            if (path == root || path.isEmpty()) break
            path = path.substringBeforeLast('/', "")
        }
    }
    return tallies.entries
        // '/' must sort before every other character so children directly follow their parent.
        .sortedBy { it.key.lowercase().replace('/', '\u0001') }
        .map { (path, tally) ->
            FolderNode(
                path = path,
                name = when {
                    path == INTERNAL_ROOT -> "Internal storage"
                    tally.depth == 0 -> "SD card (${path.substringAfterLast('/')})"
                    else -> path.substringAfterLast('/')
                },
                depth = tally.depth,
                trackCount = tally.total,
                state = when (tally.included) {
                    0 -> FolderState.Excluded
                    tally.total -> FolderState.Included
                    else -> FolderState.Mixed
                },
            )
        }
}
