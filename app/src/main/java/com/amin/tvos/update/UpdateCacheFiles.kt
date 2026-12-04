package com.amin.tvos.update

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

/** Limits removal to flat, managed entries inside the app's update-cache directory. */
internal object UpdateCacheFiles {
    private val ownedApk = Regex("""Aminema-[0-9]+(?:\.[0-9]+){1,3}(?:-[a-zA-Z0-9-]+)?\.apk""", RegexOption.IGNORE_CASE)
    private val temporaryApk = Regex("""\.aminema-update-[0-9]+\.part""")
    private val safeApkName = Regex("""[A-Za-z0-9][A-Za-z0-9._-]{0,135}\.apk""", RegexOption.IGNORE_CASE)
    private const val PART_LIFETIME_MS = 24 * 60 * 60 * 1000L

    data class Archive(val packageName: String, val versionCode: Long, val versionName: String?)

    fun apkTarget(directory: File, fileName: String): File {
        require(safeApkName.matches(fileName)) { "Invalid APK asset name" }
        return File(directory, fileName).also {
            require(!Files.isSymbolicLink(it.toPath())) { "Invalid APK cache path" }
        }
    }

    fun prune(
        cacheRoot: File,
        installed: Archive,
        nowMillis: Long,
        inspectArchive: (File) -> Archive?
    ): Long {
        val directory = File(cacheRoot.canonicalFile, "updates")
        if (!Files.isDirectory(directory.toPath(), NOFOLLOW_LINKS)) return 0
        return directory.listFiles().orEmpty().sumOf { file ->
            if (!Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS)) return@sumOf 0L
            val obsolete = when {
                temporaryApk.matches(file.name) -> file.lastModified().let {
                    it > 0 && nowMillis >= it && nowMillis - it >= PART_LIFETIME_MS
                }
                ownedApk.matches(file.name) -> {
                    val archive = runCatching { inspectArchive(file) }.getOrNull()
                    archive != null && archive.packageName == installed.packageName &&
                        archive.versionCode > 0 && (archive.versionCode < installed.versionCode ||
                        (archive.versionCode == installed.versionCode &&
                            archive.versionName != null && archive.versionName == installed.versionName))
                }
                else -> false
            }
            if (!obsolete) return@sumOf 0L
            val bytes = file.length()
            if (file.delete()) bytes else 0L
        }
    }
}
