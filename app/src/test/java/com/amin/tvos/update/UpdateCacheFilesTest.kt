package com.amin.tvos.update

import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UpdateCacheFilesTest {
    @get:Rule val temporary = TemporaryFolder()
    private val current = UpdateCacheFiles.Archive("com.amin.tvos.debug", 68, "0.24.8")
    private val now = 200_000_000L

    @Test fun onlyInstalledOrOlderManagedPackagesAreRemoved() {
        val cache = temporary.newFolder("cache")
        val updates = File(cache, "updates").apply { mkdir() }
        val fixtures = mapOf(
            "Aminema-0.21.0-all-genres-debug.apk" to current.copy(versionCode = 57, versionName = "0.21.0"),
            "Aminema-0.24.8-debug.apk" to current,
            "Aminema-0.24.9-debug.apk" to current.copy(versionCode = 69),
            "Aminema-0.24.10-preview.apk" to current.copy(versionName = "0.24.10"),
            "Aminema-0.23.1-debug.apk" to current.copy(packageName = "another.app", versionCode = 66),
            "Aminema-0.20.1-debug.apk" to null,
            "Aminema-0.1.1-debug.apk" to current.copy(versionCode = 0),
            "private-backup.apk" to current
        )
        fixtures.keys.forEach { File(updates, it).writeBytes(ByteArray(5)) }
        val outside = File(cache, "Aminema-0.24.8-debug.apk").apply { writeText("not in update cache") }
        assertEquals(10L, UpdateCacheFiles.prune(cache, current, now) { fixtures[it.name] })
        assertEquals(fixtures.keys - setOf("Aminema-0.21.0-all-genres-debug.apk", "Aminema-0.24.8-debug.apk"),
            updates.list().orEmpty().toSet())
        assertTrue(outside.isFile)
    }

    @Test fun cleansOnlyStaleRecognizedPartials() {
        val cache = temporary.newFolder("cache")
        val updates = File(cache, "updates").apply { mkdir() }
        fun partial(name: String, modified: Long) = File(updates, name).apply {
            writeBytes(ByteArray(7))
            assertTrue(setLastModified(modified))
        }
        val stale = partial(".aminema-update-123.part", 1_000L)
        val fresh = partial(".aminema-update-456.part", now - 1_000L)
        val unrelated = partial("private.part", 1_000L)
        assertEquals(7L, UpdateCacheFiles.prune(cache, current, now) { error("Not an APK") })
        assertFalse(stale.exists())
        assertTrue(fresh.isFile)
        assertTrue(unrelated.isFile)
    }

    @Test fun neverReadsOrDeletesAnArchiveSymlinkOrNestedDirectory() {
        val cache = temporary.newFolder("cache")
        val updates = File(cache, "updates").apply { mkdir() }
        val outside = temporary.newFile("private.apk")
        val link = File(updates, "Aminema-0.22.0-debug.apk")
        Files.createSymbolicLink(link.toPath(), outside.toPath())
        val nested = File(updates, "nested").apply { mkdir() }
        File(nested, "Aminema-0.23.0-debug.apk").writeText("leave it")
        assertEquals(0L, UpdateCacheFiles.prune(cache, current, now) { error("Out of scope") })
        assertTrue(outside.exists())
        assertTrue(Files.isSymbolicLink(link.toPath()))
        assertTrue(nested.isDirectory)
    }

    @Test fun rejectsPathTraversalBeforeSelectingDownloadTarget() {
        val updates = temporary.newFolder("updates")
        assertEquals(File(updates, "Aminema-0.24.9-debug.apk"),
            UpdateCacheFiles.apkTarget(updates, "Aminema-0.24.9-debug.apk"))
        assertThrows(IllegalArgumentException::class.java) { UpdateCacheFiles.apkTarget(updates, "../other.apk") }
        assertThrows(IllegalArgumentException::class.java) { UpdateCacheFiles.apkTarget(updates, "bad.zip") }
    }
}
