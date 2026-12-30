package com.sza.filler.data.filler

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.RemoteException
import android.os.StatFs
import android.provider.DocumentsContract
import android.util.Log
import com.sza.filler.data.repository.StorageVolumeSource
import com.sza.filler.domain.filler.FillerFile
import com.sza.filler.domain.filler.FillerPlace
import com.sza.filler.domain.filler.FillerSession
import com.sza.filler.domain.filler.FillerStorage
import com.sza.filler.domain.filler.FillerTarget
import com.sza.filler.domain.filler.FillerTargetResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlin.random.Random

// Ported from FastMediaSorter release 48 (data/filler/LocalFillerStorage.kt, S4521). Deliberate differences:
// - no Hilt: the surface constructs one instance per process with the application context (the source's
//   @Singleton and @ApplicationContext);
// - android.util.Log instead of Timber, which this app does not carry;
// - the source's debug line carrying its ticket id at the start of cleanup is dropped: a permanent log never
//   carries a ticket id;
// - the session directory prefix is ".filler-" instead of ".fms-filler-", as in AppFillerStorage;
// - discardPendingCreate, the drop of a precommitted create a dead run abandoned empty, so a resumed run may
//   create files again (owner decision of 2026-11-16, S0049). The source has none. AppFillerStorage and the watch
//   adapter carry the same member: their ownership rules are the same, and a fix to one is made to all.
// - cleanup clears an orphaned session when its recorded volume stays mounted and writable, the persisted write
//   grant still holds, and the provider confirms the tree root (or session subfolder/file) no longer exists
//   (FILLER-0218); missing volumes, revoked grants, read-only folders, and foreign files still keep it pending.
// - writtenBytes sums recorded session-owned file sizes via DocumentsContract (or AppFillerStorage for app-owned
//   Downloads) so resumed runs honor their original cap and report accurate progress and totals (FILLER-0225).

/**
 * [FillerStorage] over a user-granted document tree on a mounted local volume.
 *
 * Ownership is never inferred from a name alone: a file is deleted only when the journal holds its
 * document id inside the session directory this run created, or when it is the single pending create
 * the journal precommitted. Anything else found there is preserved and keeps the session pending.
 */
class LocalFillerStorage(
    private val context: Context,
    private val volumeSource: StorageVolumeSource,
    private val journal: FillerSessionJournal,
    private val appStorage: AppFillerStorage,
) : FillerStorage, FillerTargetResolver {
    private val resolver: ContentResolver
        get() = context.contentResolver

    override suspend fun defaultLocation(): String? = appStorage.defaultLocation()

    override suspend fun grant(location: String): Boolean = io(false) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        resolver.takePersistableUriPermission(Uri.parse(location), flags)
        true
    }

    /** Only the external-storage provider names a real mounted volume; cloud and network trees yield null. */
    override suspend fun place(location: String): FillerPlace? = if (appStorage.isLocation(location)) {
        appStorage.place()
    } else {
        io(null) {
            val tree = Uri.parse(location)
            val root = if (tree.authority == LOCAL_AUTHORITY) rootDocument(tree) else null
            val volumeId = root?.substringBefore(VOLUME_SEPARATOR, "")
            val volume = volumeId?.takeIf { it.isNotEmpty() }?.let { id ->
                volumeSource.listVolumes().firstOrNull { it.isMounted && it.id.equals(id, ignoreCase = true) }
            }
            volume?.let {
                val path = root.orEmpty().substringAfter(VOLUME_SEPARATOR)
                FillerPlace(
                    target = FillerTarget(location, it.id),
                    volumeName = it.displayName.ifEmpty { it.id },
                    folderName = path.substringAfterLast(PATH_SEPARATOR).ifEmpty { it.displayName.ifEmpty { it.id } },
                )
            }
        }
    }

    override suspend fun validate(target: FillerTarget): Boolean = if (appStorage.isLocation(target.location)) {
        appStorage.validate(target)
    } else {
        io(false) {
            val tree = Uri.parse(target.location)
            val root = rootDocument(tree)
            tree.authority == LOCAL_AUTHORITY &&
                root.substringBefore(VOLUME_SEPARATOR).equals(target.volumeId, ignoreCase = true) &&
                hasWriteGrant(tree) &&
                writableMount(target.volumeId) != null &&
                supportsCreate(tree, root)
        }
    }

    /** Measured on the volume itself; a failed read is null, never zero. */
    override suspend fun availableBytes(target: FillerTarget): Long? = if (appStorage.isLocation(target.location)) {
        appStorage.availableBytes(target)
    } else {
        io(null) {
            writableMount(target.volumeId)?.let { path ->
                try {
                    StatFs(path).availableBytes
                } catch (e: IllegalArgumentException) {
                    Log.w(LOG_TAG, "Free space unavailable", e)
                    null
                }
            }
        }
    }

    /** Capacity of the volume, measured like [availableBytes]; null when it cannot be read (FILLER-0114). */
    suspend fun totalBytes(target: FillerTarget): Long? = if (appStorage.isLocation(target.location)) {
        appStorage.totalBytes(target)
    } else {
        io(null) {
            writableMount(target.volumeId)?.let { path ->
                try {
                    StatFs(path).totalBytes
                } catch (e: IllegalArgumentException) {
                    Log.w(LOG_TAG, "Capacity unavailable", e)
                    null
                }
            }
        }
    }

    override suspend fun create(session: FillerSession, index: Int): FillerFile = withContext(Dispatchers.IO) {
        if (appStorage.isLocation(session.target.location)) return@withContext appStorage.create(session, index)
        val tree = Uri.parse(session.target.location)
        val directory = journal.entry(session).directory ?: createSessionDirectory(session, tree)
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, directory)
        val uri = DocumentsContract.createDocument(resolver, parent, FILE_MIME, fileName(index))
            ?: throw IOException("Provider refused to create a filler file")
        FillerFile(uri.toString())
    }

    override suspend fun append(file: FillerFile, count: Int) = withContext(Dispatchers.IO) {
        if (appStorage.isFile(file)) return@withContext appStorage.append(file, count)
        // Fresh random bytes per chunk keep compressing or deduplicating storage from absorbing the fill.
        val bytes = Random.nextBytes(count)
        val output = resolver.openOutputStream(Uri.parse(file.id), APPEND_MODE)
            ?: throw IOException("Provider refused to open a filler file")
        output.use { it.write(bytes) }
    }

    override suspend fun cleanup(session: FillerSession): Boolean = withContext(Dispatchers.IO) {
        if (appStorage.isLocation(session.target.location)) return@withContext appStorage.cleanup(session)
        val tree = Uri.parse(session.target.location)
        if (validate(session.target)) {
            return@withContext guarded(false) {
                val filesGone = deleteRecordedFiles(session, tree)
                val pendingGone = deletePendingCreate(session, tree)
                filesGone && pendingGone && removeSessionDirectory(session, tree)
            }
        }
        guarded(false) {
            clearSessionIfTreeDeleted(session, tree)
        }
    }

    /**
     * When the recorded volume is still mounted and writable and the persisted write grant still holds,
     * a confirmed-missing tree root means no session files remain inside it (FILLER-0218).
     */
    private suspend fun clearSessionIfTreeDeleted(session: FillerSession, tree: Uri): Boolean {
        if (tree.authority != LOCAL_AUTHORITY) return false
        val root = rootDocument(tree)
        if (!root.substringBefore(VOLUME_SEPARATOR).equals(session.target.volumeId, ignoreCase = true)) return false
        if (!hasWriteGrant(tree)) return false
        if (!isConfirmedMissingOnMountedVolume(tree, root, session.target.volumeId)) return false
        val entry = journal.entry(session)
        val recordedDirectory = entry.directory
        val allOwnedByTree =
            (recordedDirectory == null || isWithinTree(root, recordedDirectory)) &&
                entry.files.all { fileId ->
                    val uri = Uri.parse(fileId)
                    uri.authority == tree.authority && isWithinTree(root, DocumentsContract.getDocumentId(uri))
                }
        if (!allOwnedByTree) {
            Log.w(LOG_TAG, "Kept pending session because recorded entries lie outside the deleted tree")
            return false
        }
        Log.i(LOG_TAG, "Clearing pending session because its granted tree no longer exists on the mounted volume")
        entry.files.forEach { fileId -> journal.forgetFile(session, fileId) }
        if (entry.pendingIndex != null) journal.clearPending(session)
        if (recordedDirectory != null) journal.setDirectory(session, null)
        return true
    }

    /** The precommitted create of a dead run, delegated to the adapter of that run's storage (S0049). */
    override suspend fun discardPendingCreate(session: FillerSession): Boolean = withContext(Dispatchers.IO) {
        if (appStorage.isLocation(session.target.location)) {
            return@withContext appStorage.discardPendingCreate(session)
        }
        if (!validate(session.target)) {
            false
        } else {
            val tree = Uri.parse(session.target.location)
            guarded(false) { deletePendingCreate(session, tree) }
        }
    }

    /** Bytes already written by [session]'s recorded files on storage; 0 when none are present or measurable (FILLER-0225). */
    override suspend fun writtenBytes(session: FillerSession): Long = withContext(Dispatchers.IO) {
        if (appStorage.isLocation(session.target.location)) {
            return@withContext appStorage.writtenBytes(session)
        }
        if (!validate(session.target)) return@withContext 0L
        val tree = Uri.parse(session.target.location)
        guarded(0L) {
            val entry = journal.entryOrNull(session) ?: return@guarded 0L
            val directory = entry.directory ?: return@guarded 0L
            val sizesById = childSizes(tree, directory)
            var total = 0L
            for (fileId in entry.files) {
                val uri = Uri.parse(fileId)
                val docId = DocumentsContract.getDocumentId(uri)
                val owned = uri.authority == tree.authority && docId.startsWith(directory + PATH_SEPARATOR)
                if (!owned) continue
                val size = sizesById?.get(docId) ?: documentSize(uri)
                if (size != null && size > 0L) total += size
            }
            total
        }
    }

    private suspend fun createSessionDirectory(session: FillerSession, tree: Uri): String {
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, rootDocument(tree))
        val uri = DocumentsContract.createDocument(
            resolver,
            parent,
            DocumentsContract.Document.MIME_TYPE_DIR,
            directoryName(session),
        ) ?: throw IOException("Provider refused to create the session directory")
        val id = DocumentsContract.getDocumentId(uri)
        journal.setDirectory(session, id)
        return id
    }

    private suspend fun deleteRecordedFiles(session: FillerSession, tree: Uri): Boolean {
        val entry = journal.entry(session)
        val directory = entry.directory
        var complete = true
        entry.files.forEach { fileId ->
            val uri = Uri.parse(fileId)
            val owned = directory != null && uri.authority == tree.authority &&
                DocumentsContract.getDocumentId(uri).startsWith(directory + PATH_SEPARATOR)
            if (owned && deleteIfPresent(tree, uri, session.target.volumeId)) {
                journal.forgetFile(session, fileId)
            } else {
                Log.w(LOG_TAG, "Preserved an unverified or undeletable filler file")
                complete = false
            }
        }
        return complete
    }

    /** The precommitted create may or may not exist; only that one name in the owned directory is ours. */
    private suspend fun deletePendingCreate(session: FillerSession, tree: Uri): Boolean {
        val entry = journal.entry(session)
        val index = entry.pendingIndex ?: return true
        val directory = entry.directory ?: sessionDirectoryOnDisk(session, tree)
        val child = if (directory != null) {
            val entries = children(tree, directory, session.target.volumeId) ?: return false
            entries.firstOrNull { it.second == fileName(index) }?.first
        } else {
            null
        }
        val gone = child == null ||
            deleteIfPresent(tree, DocumentsContract.buildDocumentUriUsingTree(tree, child), session.target.volumeId)
        if (gone) journal.clearPending(session)
        return gone
    }

    /**
     * The directory may have been created without its id reaching the journal. Its name carries the
     * random session id, and it is removed only while empty, so no foreign content can be lost.
     */
    private suspend fun removeSessionDirectory(session: FillerSession, tree: Uri): Boolean {
        val directory = journal.entry(session).directory ?: sessionDirectoryOnDisk(session, tree)
        val removed = directory == null || removeIfEmpty(tree, directory, session.target.volumeId)
        if (removed && journal.entry(session).directory != null) journal.setDirectory(session, null)
        return removed
    }

    private fun removeIfEmpty(tree: Uri, directory: String, volumeId: String): Boolean {
        val children = children(tree, directory, volumeId)
        if (children == null || children.isNotEmpty()) {
            Log.w(LOG_TAG, "Session directory kept, entries=${children?.size}")
            return false
        }
        return deleteIfPresent(tree, DocumentsContract.buildDocumentUriUsingTree(tree, directory), volumeId)
    }

    private fun sessionDirectoryOnDisk(session: FillerSession, tree: Uri): String? =
        children(tree, rootDocument(tree), session.target.volumeId)
            ?.firstOrNull { it.second == directoryName(session) }
            ?.first

    /** Document id and byte size of each child in [directory], or null when unreadable. */
    private fun childSizes(tree: Uri, directory: String): Map<String, Long>? {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, directory)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_SIZE,
        )
        return try {
            resolver.query(uri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                if (idIdx < 0 || sizeIdx < 0) return@use emptyMap()
                buildMap {
                    while (cursor.moveToNext()) {
                        if (!cursor.isNull(idIdx) && !cursor.isNull(sizeIdx)) {
                            put(cursor.getString(idIdx), cursor.getLong(sizeIdx))
                        }
                    }
                }
            }
        } catch (_: FileNotFoundException) {
            null
        } catch (e: IllegalArgumentException) {
            if (isMissingDocumentException(e)) null else throw e
        }
    }

    private fun documentSize(uri: Uri): Long? {
        val projection = arrayOf(DocumentsContract.Document.COLUMN_SIZE)
        return try {
            resolver.query(uri, projection, null, null, null)?.use { cursor ->
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                if (sizeIdx >= 0 && cursor.moveToFirst() && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else null
            }
        } catch (_: FileNotFoundException) {
            null
        } catch (e: IllegalArgumentException) {
            if (isMissingDocumentException(e)) null else throw e
        }
    }

    /** Document id and display name of each child, empty if the parent is gone, or null if unreadable. */
    private fun children(tree: Uri, parent: String, volumeId: String): List<Pair<String, String>>? {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        )
        val rows: List<Pair<String, String>>? = try {
            resolver.query(uri, projection, null, null, null)?.use { cursor ->
                buildList {
                    while (cursor.moveToNext()) add(cursor.getString(0) to cursor.getString(1).orEmpty())
                }
            }
        } catch (_: FileNotFoundException) {
            return if (writableMount(volumeId) != null) emptyList() else null
        } catch (e: IllegalArgumentException) {
            if (writableMount(volumeId) != null && isMissingDocumentException(e)) return emptyList()
            throw e
        }
        if (rows != null) return rows
        return if (isConfirmedMissingOnMountedVolume(tree, parent, volumeId)) emptyList() else null
    }

    private fun deleteIfPresent(tree: Uri, uri: Uri, volumeId: String): Boolean =
        try {
            if (DocumentsContract.deleteDocument(resolver, uri)) {
                true
            } else {
                isConfirmedMissingOnMountedVolume(tree, DocumentsContract.getDocumentId(uri), volumeId)
            }
        } catch (_: FileNotFoundException) {
            // Already gone is the outcome cleanup wants.
            true
        } catch (e: IllegalArgumentException) {
            if (writableMount(volumeId) != null && isMissingDocumentException(e)) true else throw e
        }

    // Re-check mount state after the provider call so an unmount mid-query cannot look like a deletion.
    private fun isConfirmedMissingOnMountedVolume(tree: Uri, documentId: String, volumeId: String): Boolean =
        writableMount(volumeId) != null &&
            isDocumentMissing(tree, documentId) &&
            writableMount(volumeId) != null

    private fun isDocumentMissing(tree: Uri, documentId: String): Boolean {
        val uri = DocumentsContract.buildDocumentUriUsingTree(tree, documentId)
        val projection = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
        val client = try {
            resolver.acquireUnstableContentProviderClient(tree)
        } catch (e: SecurityException) {
            Log.w(LOG_TAG, "Access lost while checking missing document", e)
            return false
        } ?: return false
        return try {
            // A live DocumentsProvider returns null after catching FileNotFoundException in queryDocument().
            client.query(uri, projection, null, null, null)?.use { cursor -> !cursor.moveToFirst() } ?: true
        } catch (_: FileNotFoundException) {
            true
        } catch (e: IllegalArgumentException) {
            isMissingDocumentException(e)
        } catch (e: RemoteException) {
            Log.w(LOG_TAG, "Provider disconnected while checking missing document", e)
            false
        } catch (e: SecurityException) {
            Log.w(LOG_TAG, "Access lost while checking missing document", e)
            false
        } catch (e: UnsupportedOperationException) {
            Log.w(LOG_TAG, "Provider rejected missing-document check", e)
            false
        } finally {
            client.close()
        }
    }

    /** True when the provider explicitly reports that the document itself no longer exists on disk. */
    private fun isMissingDocumentException(error: Throwable): Boolean = when (error) {
        is FileNotFoundException -> true
        is IllegalArgumentException ->
            generateSequence(error.cause) { it.cause }.any { it is FileNotFoundException } ||
                error.message?.contains("FileNotFoundException") == true ||
                error.message?.contains("Missing file for") == true
        else -> false
    }

    private fun isWithinTree(root: String, documentId: String): Boolean {
        if (documentId == root) return true
        val prefix = if (root.endsWith(VOLUME_SEPARATOR) || root.endsWith(PATH_SEPARATOR)) {
            root
        } else {
            root + PATH_SEPARATOR
        }
        return documentId.startsWith(prefix)
    }

    private fun hasWriteGrant(tree: Uri): Boolean =
        resolver.persistedUriPermissions.any { it.uri == tree && it.isWritePermission }

    private fun supportsCreate(tree: Uri, root: String): Boolean {
        val uri = DocumentsContract.buildDocumentUriUsingTree(tree, root)
        val projection = arrayOf(DocumentsContract.Document.COLUMN_FLAGS)
        val flags = resolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getInt(0) else 0
        } ?: 0
        return flags and DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE != 0
    }

    /** Mount path of a mounted, writable volume; a read-only or ejected card yields null. */
    private fun writableMount(volumeId: String): String? =
        volumeSource.mountPathFor(volumeId)
            ?.takeIf { Environment.getExternalStorageState(File(it)) == Environment.MEDIA_MOUNTED }

    private fun rootDocument(tree: Uri): String = DocumentsContract.getTreeDocumentId(tree)

    private suspend fun <T> io(default: T, block: () -> T): T = withContext(Dispatchers.IO) { guarded(default, block) }

    // Providers surface a revoked grant, an ejected card or a malformed address through any of these;
    // each one means "not usable now", which the caller already handles as a refusal.
    private inline fun <T> guarded(default: T, block: () -> T): T =
        try {
            block()
        } catch (e: SecurityException) {
            Log.w(LOG_TAG, "Access lost", e)
            default
        } catch (e: IOException) {
            Log.w(LOG_TAG, "Provider I/O failed", e)
            default
        } catch (e: IllegalArgumentException) {
            Log.w(LOG_TAG, "Provider rejected the address", e)
            default
        } catch (e: UnsupportedOperationException) {
            Log.w(LOG_TAG, "Provider operation unsupported", e)
            default
        } catch (e: RemoteException) {
            Log.w(LOG_TAG, "Provider disconnected", e)
            default
        }

    private fun directoryName(session: FillerSession) = "$DIRECTORY_PREFIX${session.id}"

    private fun fileName(index: Int) = "$FILE_PREFIX$index$FILE_SUFFIX"

    private companion object {
        const val LOG_TAG = "LocalFillerStorage"
        const val LOCAL_AUTHORITY = "com.android.externalstorage.documents"
        const val VOLUME_SEPARATOR = ':'
        const val PATH_SEPARATOR = '/'
        const val APPEND_MODE = "wa"
        const val FILE_MIME = "application/octet-stream"
        const val DIRECTORY_PREFIX = ".filler-"
        const val FILE_PREFIX = "fill-"
        const val FILE_SUFFIX = ".bin"
    }
}
