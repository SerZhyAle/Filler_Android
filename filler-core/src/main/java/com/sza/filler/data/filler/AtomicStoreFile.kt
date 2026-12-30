package com.sza.filler.data.filler

import android.annotation.TargetApi
import android.os.Build
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Atomic single-file store matching Android's `AtomicFile` `.new`/`.bak` recovery protocol while using
 * `Files.move(..., REPLACE_EXISTING)` so overwrites succeed on both Android and Windows Robolectric hosts.
 * API 24 and 25 have no `java.nio.file`; there a plain rename does the same work (FILLER-0138).
 */
class AtomicStoreFile(private val baseFile: File) {
    private val newFile = File("${baseFile.path}.new")
    private val legacyBackupFile = File("${baseFile.path}.bak")

    fun readBytes(): ByteArray {
        if (legacyBackupFile.exists()) {
            moveReplacing(legacyBackupFile, baseFile)
        }
        if (newFile.exists() && baseFile.exists()) {
            newFile.delete()
        }
        return FileInputStream(baseFile).use { it.readBytes() }
    }

    fun writeBytes(bytes: ByteArray) {
        newFile.parentFile?.mkdirs()
        var complete = false
        try {
            FileOutputStream(newFile).use { out ->
                out.write(bytes)
                out.flush()
                runCatching { out.fd.sync() }
            }
            moveReplacing(newFile, baseFile)
            complete = true
        } finally {
            if (!complete) {
                newFile.delete()
            }
        }
    }

    private fun moveReplacing(source: File, target: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NioReplace.move(source, target)
        } else {
            renameReplacing(source, target)
        }
    }
}

/**
 * The rename of Android replaces an existing target in one step, which `android.util.AtomicFile` relies on too.
 * A refused rename is an error of the save, never a silent loss.
 */
internal fun renameReplacing(source: File, target: File) {
    if (!source.renameTo(target)) {
        throw IOException("Could not move ${source.path} to ${target.path}")
    }
}

/** Kept apart, so API 24 and 25 never load a class that names `java.nio.file`. */
@TargetApi(Build.VERSION_CODES.O)
private object NioReplace {
    fun move(source: File, target: File) {
        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }
}
