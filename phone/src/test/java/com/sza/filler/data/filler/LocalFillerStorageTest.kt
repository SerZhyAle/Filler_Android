package com.sza.filler.data.filler

import android.Manifest
import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.DeadObjectException
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsProvider
import com.sza.filler.data.repository.StorageVolumeSource
import com.sza.filler.domain.filler.FillerFile
import com.sza.filler.domain.filler.FillerTarget
import com.sza.filler.domain.model.StorageVolumeInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.shadows.ShadowEnvironment
import java.io.File
import java.io.FileNotFoundException

// Unit tests for SAF cleanup recovery when the picked tree root or session subfolder is deleted externally
// (FILLER-0218). Exercises LocalFillerStorage against a controllable DocumentsProvider on ShadowContentResolver.

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocalFillerStorageTest {
    private val context = RuntimeEnvironment.getApplication()
    private val journalScope = CoroutineScope(Dispatchers.Unconfined)
    private lateinit var mountDir: File
    private lateinit var volumes: FakeVolumeSource
    private lateinit var journal: FillerSessionJournal
    private lateinit var appStorage: AppFillerStorage
    private lateinit var storage: LocalFillerStorage
    private lateinit var provider: FakeDocumentsProvider
    private lateinit var treeUri: Uri

    @Before
    fun setUp() {
        File(context.noBackupFilesDir, "filler-sessions.json").delete()
        File(context.noBackupFilesDir, "filler-sessions.json.bak").delete()
        File(context.noBackupFilesDir, "filler-sessions.json.new").delete()
        mountDir = File(context.cacheDir, "fake-primary").apply { mkdirs() }
        ShadowEnvironment.setExternalStorageState(mountDir, Environment.MEDIA_MOUNTED)
        volumes = FakeVolumeSource(mountDir.absolutePath)
        journal = FillerSessionJournal(context, journalScope)
        appStorage = AppFillerStorage(context, volumes, journal)
        storage = LocalFillerStorage(context, volumes, journal, appStorage)
        provider = FakeDocumentsProvider()
        registerProvider(provider)
        treeUri = DocumentsContract.buildTreeDocumentUri(AUTHORITY, ROOT_DOC_ID)
    }

    @After
    fun tearDown() = runBlocking { journalScope.coroutineContext.job.cancelAndJoin() }

    @Test
    fun `deleted tree root with active grant clears pending session and validate stays false`() = runTest {
        storage.grant(treeUri.toString())
        val session = seedSession(includePending = true)
        provider.rootMode = RootMode.MISSING_FILE_NOT_FOUND

        assertFalse(storage.validate(session.target))
        assertTrue(storage.cleanup(session))

        val entry = journal.entry(session)
        assertTrue(entry.files.isEmpty())
        assertNull(entry.pendingIndex)
        assertNull(entry.directory)
        journal.finish(session)
        assertTrue(journal.pendingSessions().isEmpty())
    }

    @Test
    fun `deleted tree root reported via enforceTree IllegalArgumentException clears session`() = runTest {
        storage.grant(treeUri.toString())
        val session = seedSession()
        provider.rootMode = RootMode.MISSING_ENFORCE_TREE

        assertTrue(storage.cleanup(session))
        journal.finish(session)
        assertTrue(journal.pendingSessions().isEmpty())
    }

    @Test
    fun `deleted tree root reported via empty cursor clears session`() = runTest {
        storage.grant(treeUri.toString())
        val session = seedSession()
        provider.rootMode = RootMode.MISSING_EMPTY_CURSOR

        assertTrue(storage.cleanup(session))
        journal.finish(session)
        assertTrue(journal.pendingSessions().isEmpty())
    }

    @Test
    fun `deleted session subfolder inside intact tree clears session`() = runTest {
        storage.grant(treeUri.toString())
        val session = seedSession(includePending = true)
        provider.rootMode = RootMode.EXISTS_WRITABLE
        provider.sessionDirMissing = true

        assertTrue(storage.validate(session.target))
        assertTrue(storage.cleanup(session))
        journal.finish(session)
        assertTrue(journal.pendingSessions().isEmpty())
    }

    @Test
    fun `foreign file inside existing session folder keeps session pending`() = runTest {
        storage.grant(treeUri.toString())
        val session = seedSession()
        val sessionDir = "$ROOT_DOC_ID/.filler-${session.id}"
        provider.rootMode = RootMode.EXISTS_WRITABLE
        provider.sessionChildren[sessionDir] = mutableListOf("$sessionDir/keep.txt" to "keep.txt")

        assertFalse(storage.cleanup(session))
        assertTrue(journal.entry(session).files.isEmpty())
        assertEquals(sessionDir, journal.entry(session).directory)
    }

    @Test
    fun `deleted tree root keeps session pending when volume is unmounted`() = runTest {
        storage.grant(treeUri.toString())
        val session = seedSession()
        provider.rootMode = RootMode.MISSING_FILE_NOT_FOUND
        ShadowEnvironment.setExternalStorageState(mountDir, Environment.MEDIA_UNMOUNTED)

        assertFalse(storage.cleanup(session))
        assertEquals(1, journal.entry(session).files.size)
        assertEquals("$ROOT_DOC_ID/.filler-${session.id}", journal.entry(session).directory)
    }

    @Test
    fun `deleted tree root keeps session pending when write grant is missing`() = runTest {
        val session = seedSession()
        provider.rootMode = RootMode.MISSING_FILE_NOT_FOUND

        assertFalse(storage.cleanup(session))
        assertEquals(1, journal.entry(session).files.size)
    }

    @Test
    fun `existing read-only tree root keeps session pending`() = runTest {
        storage.grant(treeUri.toString())
        val session = seedSession()
        provider.rootMode = RootMode.EXISTS_READ_ONLY

        assertFalse(storage.validate(session.target))
        assertFalse(storage.cleanup(session))
        assertEquals(1, journal.entry(session).files.size)
    }

    @Test
    fun `disconnected provider keeps session pending`() = runTest {
        storage.grant(treeUri.toString())
        val session = seedSession()
        val deadProvider = DeadDocumentsProvider()
        deadProvider.attachInfo(context, providerInfo())
        ShadowContentResolver.registerProviderInternal(AUTHORITY, deadProvider)

        assertFalse(storage.cleanup(session))
        assertEquals(1, journal.entry(session).files.size)
    }

    @Test
    fun `deleted tree refuses to clear recorded entry outside the tree`() = runTest {
        storage.grant(treeUri.toString())
        val session = journal.begin(FillerTarget(treeUri.toString(), VOLUME_ID))
        val siblingFile = DocumentsContract.buildDocumentUriUsingTree(
            treeUri,
            "${ROOT_DOC_ID}2/.filler-${session.id}/fill-0.bin",
        )
        journal.setDirectory(session, "$ROOT_DOC_ID/.filler-${session.id}")
        journal.prepareCreate(session, 0)
        journal.recordCreated(session, 0, FillerFile(siblingFile.toString()))
        provider.rootMode = RootMode.MISSING_FILE_NOT_FOUND

        assertFalse(storage.cleanup(session))
        assertEquals(1, journal.entry(session).files.size)
    }

    @Test
    fun `writtenBytes sums recorded session file sizes inside the tree`() = runTest {
        storage.grant(treeUri.toString())
        val session = seedSession()
        val sessionDir = "$ROOT_DOC_ID/.filler-${session.id}"
        val secondUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, "$sessionDir/fill-1.bin")
        journal.prepareCreate(session, 1)
        journal.recordCreated(session, 1, FillerFile(secondUri.toString()))
        provider.rootMode = RootMode.EXISTS_WRITABLE
        provider.sessionChildren[sessionDir] = mutableListOf(
            "$sessionDir/fill-0.bin" to "fill-0.bin",
            "$sessionDir/fill-1.bin" to "fill-1.bin",
            "$sessionDir/foreign.txt" to "foreign.txt",
        )
        provider.documentSizes["$sessionDir/fill-0.bin"] = 25_165_824L
        provider.documentSizes["$sessionDir/fill-1.bin"] = 8_388_608L
        provider.documentSizes["$sessionDir/foreign.txt"] = 999_999L

        assertEquals(33_554_432L, storage.writtenBytes(session))
    }

    private suspend fun seedSession(includePending: Boolean = false) =
        journal.begin(FillerTarget(treeUri.toString(), VOLUME_ID)).also { session ->
            val sessionDir = "$ROOT_DOC_ID/.filler-${session.id}"
            val fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, "$sessionDir/fill-0.bin")
            journal.setDirectory(session, sessionDir)
            journal.prepareCreate(session, 0)
            journal.recordCreated(session, 0, FillerFile(fileUri.toString()))
            if (includePending) journal.prepareCreate(session, 1)
        }

    private fun registerProvider(target: DocumentsProvider) {
        target.attachInfo(context, providerInfo())
        val bridge = QueryBridge(target)
        bridge.attachInfo(context, providerInfo())
        ShadowContentResolver.registerProviderInternal(AUTHORITY, bridge)
    }

    /**
     * Robolectric hands a resolver query to the five-argument `query`, which a [DocumentsProvider] refuses;
     * a device converts it to the Bundle form first. This bridge does the same conversion.
     */
    private class QueryBridge(private val target: DocumentsProvider) : ContentProvider() {
        override fun onCreate(): Boolean = true
        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor? = target.query(uri, projection, null as Bundle?, null)

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            queryArgs: Bundle?,
            cancellationSignal: CancellationSignal?,
        ): Cursor? = target.query(uri, projection, queryArgs, cancellationSignal)

        override fun call(method: String, arg: String?, extras: Bundle?): Bundle? = target.call(method, arg, extras)

        override fun call(authority: String, method: String, arg: String?, extras: Bundle?): Bundle? =
            target.call(authority, method, arg, extras)

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }

    private fun providerInfo() = ProviderInfo().apply {
        authority = AUTHORITY
        exported = true
        grantUriPermissions = true
        readPermission = Manifest.permission.MANAGE_DOCUMENTS
        writePermission = Manifest.permission.MANAGE_DOCUMENTS
    }

    private enum class RootMode {
        EXISTS_WRITABLE,
        EXISTS_READ_ONLY,
        MISSING_FILE_NOT_FOUND,
        MISSING_ENFORCE_TREE,
        MISSING_EMPTY_CURSOR,
    }

    private class FakeVolumeSource(private val mountPath: String) : StorageVolumeSource {
        override fun listVolumes(): List<StorageVolumeInfo> = emptyList()
        override fun mountPathFor(volumeId: String): String? =
            if (volumeId.equals(VOLUME_ID, ignoreCase = true)) mountPath else null
    }

    private class FakeDocumentsProvider : DocumentsProvider() {
        var rootMode: RootMode = RootMode.EXISTS_WRITABLE
        var sessionDirMissing: Boolean = false
        val sessionChildren: MutableMap<String, MutableList<Pair<String, String>>> = mutableMapOf()
        val documentSizes: MutableMap<String, Long> = mutableMapOf()

        override fun onCreate(): Boolean = true

        override fun queryRoots(projection: Array<out String>?): Cursor = MatrixCursor(emptyArray())

        override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean {
            if (parentDocumentId == ROOT_DOC_ID && rootMode == RootMode.MISSING_ENFORCE_TREE) {
                throw IllegalArgumentException(
                    "Failed to determine if $documentId is child of $parentDocumentId: " +
                        "java.io.FileNotFoundException: Missing file for $parentDocumentId at /storage/emulated/0/FillerEdge/sub",
                )
            }
            return documentId == parentDocumentId || documentId.startsWith("$parentDocumentId/")
        }

        override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
            val cols = projection ?: arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_FLAGS,
            )
            if (documentId == ROOT_DOC_ID) {
                return when (rootMode) {
                    RootMode.EXISTS_WRITABLE -> rowCursor(cols, documentId, DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE)
                    RootMode.EXISTS_READ_ONLY -> rowCursor(cols, documentId, 0)
                    RootMode.MISSING_FILE_NOT_FOUND -> throw FileNotFoundException("Missing file for $documentId")
                    RootMode.MISSING_ENFORCE_TREE -> throw FileNotFoundException("Missing file for $documentId")
                    RootMode.MISSING_EMPTY_CURSOR -> MatrixCursor(cols)
                }
            }
            if (sessionDirMissing) throw FileNotFoundException("Missing file for $documentId")
            return rowCursor(cols, documentId, DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE)
        }

        override fun queryChildDocuments(
            parentDocumentId: String,
            projection: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            val cols = projection ?: arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            )
            if (parentDocumentId != ROOT_DOC_ID && sessionDirMissing) {
                throw FileNotFoundException("Missing file for $parentDocumentId")
            }
            val cursor = MatrixCursor(cols)
            sessionChildren[parentDocumentId].orEmpty().forEach { (id, name) ->
                cursor.addRow(
                    cols.map { col ->
                        when (col) {
                            DocumentsContract.Document.COLUMN_DOCUMENT_ID -> id
                            DocumentsContract.Document.COLUMN_DISPLAY_NAME -> name
                            DocumentsContract.Document.COLUMN_SIZE -> documentSizes[id]
                            else -> null
                        }
                    },
                )
            }
            return cursor
        }

        override fun deleteDocument(documentId: String) {
            if (sessionDirMissing && documentId != ROOT_DOC_ID) {
                throw FileNotFoundException("Missing file for $documentId")
            }
        }

        override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor =
            throw FileNotFoundException("Unsupported in test")

        private fun rowCursor(cols: Array<out String>, documentId: String, flags: Int): Cursor {
            val cursor = MatrixCursor(cols)
            cursor.addRow(
                cols.map { col ->
                    when (col) {
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID -> documentId
                        DocumentsContract.Document.COLUMN_FLAGS -> flags
                        DocumentsContract.Document.COLUMN_SIZE -> documentSizes[documentId]
                        else -> null
                    }
                },
            )
            return cursor
        }
    }

    private class DeadDocumentsProvider : ContentProvider() {
        override fun onCreate(): Boolean = true
        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor? = throw DeadObjectException("Provider died")

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }

    private companion object {
        const val AUTHORITY = "com.android.externalstorage.documents"
        const val VOLUME_ID = "primary"
        const val ROOT_DOC_ID = "primary:FillerEdge/sub"
    }
}
