package com.amin.tvos.data

import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Replaces the file only after the new text is completely on disk. A TV box is usually
 * switched off at the wall, and a half-written cache reads as an empty one.
 */
internal fun File.writeTextAtomically(text: String) {
    val pending = File(parentFile, "$name.new")
    try {
        FileOutputStream(pending).use { output ->
            output.write(text.toByteArray())
            output.fd.sync()
        }
        if (!pending.renameTo(this)) throw IOException("Could not replace $name")
    } catch (error: Exception) {
        pending.delete()
        throw error
    }
}
