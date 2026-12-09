package com.shieldguard.app.data.scanner

import java.io.File
import java.nio.file.Files
import java.util.Locale

/**
 * Shared iterative storage traversal helpers that protect restricted Android system subtrees,
 * avoid following symbolic links, and prevent recursion stack overflows on deep directories.
 */
object StorageTreeScanner {

    fun isSymlink(file: File): Boolean =
        runCatching { Files.isSymbolicLink(file.toPath()) }.getOrDefault(false)

    fun walkRegularFiles(
        root: File,
        storageRoot: File,
        minFileSizeBytes: Long = 0L,
        onDirectory: (File) -> Unit = {},
        shouldAbort: () -> Unit = {},
    ): List<File> {
        if (!root.exists() || !root.isDirectory) return emptyList()
        val results = ArrayList<File>()
        val stack = ArrayDeque<File>()
        stack.addLast(root)

        while (stack.isNotEmpty()) {
            shouldAbort()
            val dir = stack.removeLast()
            if (isSymlink(dir)) continue
            if (JunkCategorizer.isRestrictedAndroidSystemSubtree(storageRoot, dir)) continue

            onDirectory(dir)
            val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
            for (child in children) {
                shouldAbort()
                if (isSymlink(child)) continue
                val childNameLower = child.name.lowercase(Locale.ROOT)
                if (child.isDirectory) {
                    if (childNameLower == ".thumbnails" || childNameLower == "lost.dir") continue
                    if (!JunkCategorizer.isRestrictedAndroidSystemSubtree(storageRoot, child)) {
                        stack.addLast(child)
                    }
                } else if (child.isFile && child.length() >= minFileSizeBytes) {
                    results += child
                }
            }
        }
        return results
    }
}
