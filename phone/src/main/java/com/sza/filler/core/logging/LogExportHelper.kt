package com.sza.filler.core.logging

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.sza.filler.R
import com.sza.filler.core.debug.StrictModeHelper
import com.sza.filler.util.queryIntentActivitiesCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

// Ported from FastMediaSorter (core/logging/LogExportHelper.kt; DIAGNOSTIC-REPORT 0.15; FILLER-0084).
// Deliberate differences:
// - writes temporary export ZIPs into `File(context.cacheDir, LoggingHelper.LOG_DIR_NAME)` so FileProvider
//   permissions stay restricted strictly to the `logs/` subdirectory;
// - omits PrivateDiagnosticValues redaction (Filler holds no exchange credentials or server addresses);
// - uses AppLog instead of Timber and Filler string resources (`R.string.settings_logs_*`).

/**
 * Packages local session, crash, and watch logs into a ZIP archive for user-initiated Share or SAF save.
 */
object LogExportHelper {

    sealed class ExportResult {
        data object Success : ExportResult()
        data object SaveSuccess : ExportResult()
        data object NoLogs : ExportResult()
        data class Error(val message: String) : ExportResult()
    }

    private const val TAG = "LogExportHelper"
    private const val AUTHORITY_SUFFIX = ".fileprovider"
    private const val MIB = 1024L * 1024L
    private const val ARCHIVE_FILE_CEILING_BYTES = 16 * MIB
    private const val ARCHIVE_HEAD_BYTES = 1 * MIB
    private const val ARCHIVE_TAIL_BYTES = 7 * MIB

    /**
     * Package all log files into a ZIP under `cacheDir/logs/` and share via Intent. The ZIP is built
     * on [Dispatchers.IO]; the chooser starts on the caller's context, so call from Main.
     */
    suspend fun exportLogs(context: Context): ExportResult {
        val zipFile = withContext(Dispatchers.IO) { buildLogsZip(context) } ?: return ExportResult.NoLogs
        return shareZipFile(context, zipFile)
    }

    /**
     * Package all log files into a cache ZIP and return a shareable content:// URI, or null when
     * there are no logs or packaging failed. Performs disk I/O - call off the main thread.
     */
    fun buildLogsZipUri(context: Context, extraFiles: List<File> = emptyList()): Uri? {
        val zipFile = buildLogsZip(context, extraFiles) ?: return null
        return try {
            FileProvider.getUriForFile(context, "${context.packageName}$AUTHORITY_SUFFIX", zipFile)
        } catch (e: IllegalArgumentException) {
            AppLog.e(TAG, "Failed to resolve FileProvider URI for log ZIP", e)
            null
        }
    }

    private fun buildLogsZip(
        context: Context,
        extraFiles: List<File> = emptyList(),
    ): File? = StrictModeHelper.allowDiskIO {
        try {
            val logFiles = (LoggingHelper.getExportableLogFiles(context) + extraFiles)
                .distinctBy { file -> file.absolutePath }
            if (logFiles.isEmpty()) return@allowDiskIO null

            val exportDir = File(context.cacheDir, LoggingHelper.LOG_DIR_NAME)
            if (!exportDir.exists()) exportDir.mkdirs()
            deleteStaleArchives(exportDir)
            val cacheZip = File(exportDir, DiagnosticArchive.fileName())

            ZipOutputStream(FileOutputStream(cacheZip)).use { zos ->
                writeEntries(zos, logFiles, context)
            }
            cacheZip
        } catch (e: Exception) {
            AppLog.e(TAG, "Failed to build logs ZIP", e)
            null
        }
    }

    /**
     * Write all log files as a ZIP directly into a URI chosen by the user via SAF.
     */
    suspend fun writeZipToUri(context: Context, destUri: Uri): ExportResult = withContext(Dispatchers.IO) {
        try {
            val logFiles = LoggingHelper.getExportableLogFiles(context)
            if (logFiles.isEmpty()) return@withContext ExportResult.NoLogs

            context.contentResolver.openOutputStream(destUri)?.use { out ->
                ZipOutputStream(BufferedOutputStream(out)).use { zos ->
                    writeEntries(zos, logFiles, context)
                }
            } ?: return@withContext ExportResult.Error(context.getString(R.string.settings_logs_failed))

            ExportResult.SaveSuccess
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.e(TAG, "Failed to write logs ZIP to URI", e)
            ExportResult.Error(context.getString(R.string.settings_logs_failed))
        }
    }

    private fun deleteStaleArchives(exportDir: File) {
        exportDir.listFiles { file -> DiagnosticArchive.isArchiveName(file.name) }?.forEach { it.delete() }
    }

    private fun writeEntries(zos: ZipOutputStream, files: List<File>, context: Context) {
        zos.putNextEntry(ZipEntry(DiagnosticArchive.ENVIRONMENT_ENTRY))
        zos.write(DiagnosticArchive.environmentSummary(context).toByteArray(Charsets.UTF_8))
        zos.closeEntry()
        files.filter { it.exists() }.forEach { file ->
            zos.putNextEntry(ZipEntry(file.name))
            writeBounded(file, zos)
            zos.closeEntry()
        }
    }

    /**
     * DIAGNOSTIC-REPORT rule 4 archive size guard: a file above [ceilingBytes] is packed as its
     * head and tail around a `[Diag] LOG TRUNCATED` marker so startup context and recent failures survive.
     */
    internal fun writeBounded(
        file: File,
        out: OutputStream,
        ceilingBytes: Long = ARCHIVE_FILE_CEILING_BYTES,
        headBytes: Long = ARCHIVE_HEAD_BYTES,
        tailBytes: Long = ARCHIVE_TAIL_BYTES,
    ) {
        val length = file.length()
        if (length <= ceilingBytes) {
            FileInputStream(file).use { fis -> fis.copyTo(out) }
            return
        }
        val dropped = length - headBytes - tailBytes
        RandomAccessFile(file, "r").use { raf ->
            copyRange(raf, 0L, headBytes, out)
            val marker = "\n[Diag] LOG TRUNCATED | dropped_middle_bytes=$dropped" +
                " | kept_head_bytes=$headBytes | kept_tail_bytes=$tailBytes\n"
            out.write(marker.toByteArray(Charsets.UTF_8))
            copyRange(raf, length - tailBytes, tailBytes, out)
        }
    }

    private fun copyRange(raf: RandomAccessFile, start: Long, count: Long, out: OutputStream) {
        raf.seek(start)
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var remaining = count
        while (remaining > 0) {
            val read = raf.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (read < 0) break
            out.write(buffer, 0, read)
            remaining -= read
        }
    }

    private fun shareZipFile(context: Context, zipFile: File): ExportResult {
        return try {
            val uri: Uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}$AUTHORITY_SUFFIX",
                zipFile,
            )

            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.settings_logs_subject))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            if (context.packageManager.queryIntentActivitiesCompat(intent, 0).isEmpty()) {
                return ExportResult.Error(context.getString(R.string.settings_logs_no_share_target))
            }

            val chooser = Intent.createChooser(intent, context.getString(R.string.settings_logs_chooser_title))
            if (context !is Activity) {
                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            ExportResult.Success
        } catch (e: ActivityNotFoundException) {
            AppLog.w(TAG, "No app can handle log sharing", e)
            ExportResult.Error(context.getString(R.string.settings_logs_no_share_target))
        } catch (e: Exception) {
            AppLog.e(TAG, "Failed to share logs ZIP", e)
            ExportResult.Error(context.getString(R.string.settings_logs_failed))
        }
    }
}
