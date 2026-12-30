package com.sza.filler.core.logging

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.sza.core.diagnostics.DiagnosticArchive as CoreDiagnosticArchive
import com.sza.core.diagnostics.DiagnosticArchiveResult
import com.sza.core.diagnostics.DiagnosticBounds
import com.sza.core.diagnostics.DiagnosticEnvironmentFacts
import com.sza.core.diagnostics.DiagnosticLogSource
import com.sza.core.diagnostics.DiagnosticPrivateValues
import com.sza.core.diagnostics.DiagnosticReportBuilder
import com.sza.filler.BuildConfig
import com.sza.filler.R
import com.sza.filler.core.debug.StrictModeHelper
import com.sza.filler.util.queryIntentActivitiesCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.Locale

// Ported from FastMediaSorter (core/logging/LogExportHelper.kt; DIAGNOSTIC-REPORT 0.17; FILLER-0084, FILLER-0260).
// Delegates archive naming, environment.txt formatting, redaction, and bounded compaction to
// com.sza.core:core-diagnostics while keeping consent, collection, FileProvider/SAF sharing, and
// localized UI strings in the host app:
// - writes temporary export ZIPs into `File(context.cacheDir, LoggingHelper.LOG_DIR_NAME)` so FileProvider
//   permissions stay restricted strictly to the `logs/` subdirectory;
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
    internal const val PRODUCT_NAME = "Filler"
    internal const val EDITION_NAME = "phone"
    private const val UNKNOWN = "unknown"
    private val unsafeEntryNameChars = Regex("[^A-Za-z0-9._-]")

    /** `<Product>-logs-<version>-yyyyMMdd-HHmmss.zip` in UTC (`DIAGNOSTIC-REPORT` 0.17). */
    fun archiveFileName(
        versionName: String = BuildConfig.VERSION_NAME,
        nowEpochMillis: Long = System.currentTimeMillis(),
    ): String = CoreDiagnosticArchive.fileName(
        product = PRODUCT_NAME,
        versionName = versionName,
        nowEpochMillis = nowEpochMillis,
    )

    /** True for archive names produced by [archiveFileName], used to prune stale cache exports. */
    internal fun isArchiveName(name: String): Boolean =
        CoreDiagnosticArchive.isArchiveName(name = name, product = PRODUCT_NAME)

    internal fun buildEnvironmentFacts(
        context: Context,
        nowEpochMillis: Long = System.currentTimeMillis(),
    ): DiagnosticEnvironmentFacts = DiagnosticEnvironmentFacts(
        appId = BuildConfig.APPLICATION_ID,
        appVersion = BuildConfig.VERSION_NAME,
        appBuild = BuildConfig.VERSION_CODE.toString(),
        edition = EDITION_NAME,
        buildType = BuildConfig.BUILD_TYPE,
        os = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
        arch = Build.SUPPORTED_ABIS.firstOrNull() ?: UNKNOWN,
        dpiScale = context.resources.displayMetrics.density.toDouble(),
        locale = Locale.getDefault().toLanguageTag(),
        generatedUtc = CoreDiagnosticArchive.formatUtcTimestamp(nowEpochMillis),
    )

    internal fun environmentSummary(
        context: Context,
        nowEpochMillis: Long = System.currentTimeMillis(),
        privateValues: DiagnosticPrivateValues? = null,
    ): String = CoreDiagnosticArchive.environmentSummary(
        facts = buildEnvironmentFacts(context, nowEpochMillis),
        privateValues = privateValues,
    )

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
            val nowEpochMillis = System.currentTimeMillis()
            val cacheZip = File(exportDir, archiveFileName(nowEpochMillis = nowEpochMillis))

            FileOutputStream(cacheZip).use { fos ->
                writeArchiveToStream(
                    context = context,
                    output = fos,
                    files = logFiles,
                    nowEpochMillis = nowEpochMillis,
                )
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
                writeArchiveToStream(context = context, output = out, files = logFiles)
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
        exportDir.listFiles { file -> isArchiveName(file.name) }?.forEach { it.delete() }
    }

    /**
     * Streams a redacted, bounded `DIAGNOSTIC-REPORT` 0.17 ZIP archive directly into [output].
     * Redaction runs line-by-line before compaction inside `DiagnosticReportBuilder.buildZip`.
     */
    internal fun writeArchiveToStream(
        context: Context,
        output: OutputStream,
        files: List<File>,
        bounds: DiagnosticBounds = DiagnosticBounds(),
        nowEpochMillis: Long = System.currentTimeMillis(),
        privateValues: DiagnosticPrivateValues? = null,
        untrustedPredicate: (File) -> Boolean = { file -> !isAppManagedLog(file, context) },
    ): DiagnosticArchiveResult {
        val usedNames = hashSetOf(
            CoreDiagnosticArchive.ENVIRONMENT_ENTRY,
            CoreDiagnosticArchive.REPORT_ENTRY,
        )
        val sources = files.mapIndexed { index, file ->
            val candidate = sanitizeEntryName(file.name, fallbackIndex = index + 1)
            var entryName = candidate
            var suffix = 2
            while (!usedNames.add(entryName)) {
                entryName = "extra_${suffix}_$candidate"
                suffix++
            }
            val sourceBytes = file.length()
            if (!file.isFile || !file.canRead()) {
                AppLog.w(TAG, "${file.name} is missing or unreadable, named in the inventory")
                DiagnosticLogSource.Unreadable(entryName, sourceBytes)
            } else {
                DiagnosticLogSource.Text(
                    name = entryName,
                    sourceBytes = sourceBytes,
                    openReader = { file.bufferedReader(Charsets.UTF_8) },
                    untrustedPreRedaction = untrustedPredicate(file),
                )
            }
        }
        return DiagnosticReportBuilder.buildZip(
            output = output,
            product = PRODUCT_NAME,
            versionName = BuildConfig.VERSION_NAME,
            nowEpochMillis = nowEpochMillis,
            facts = buildEnvironmentFacts(context, nowEpochMillis),
            logs = sources,
            bounds = bounds,
            privateValues = privateValues,
        )
    }

    /** Files written inside the app logs directory are the app's own; external extras are untrusted. */
    private fun isAppManagedLog(file: File, context: Context): Boolean {
        val logsDir = LoggingHelper.getLogsDirectory(context)
        return try {
            val dirPath = logsDir.canonicalPath
            val filePath = file.canonicalPath
            filePath.startsWith(dirPath + File.separator) || filePath == dirPath
        } catch (_: IOException) {
            file.absolutePath.startsWith(logsDir.absolutePath + File.separator)
        }
    }

    private fun sanitizeEntryName(rawName: String, fallbackIndex: Int): String = try {
        DiagnosticReportBuilder.validateEntryName(rawName)
    } catch (_: IllegalArgumentException) {
        val cleaned = rawName.trim().replace(unsafeEntryNameChars, "_").trimStart('.').ifBlank {
            "log_$fallbackIndex.txt"
        }
        DiagnosticReportBuilder.validateEntryName(cleaned)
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
