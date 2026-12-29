package com.nordic.stepcounter.data.backup

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.UriPermission
import android.database.MatrixCursor
import android.net.Uri
import android.provider.DocumentsContract
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class SafTreeBackupIOTest {

    private val treeUri: Uri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ABackups")
    private val treeDocId = "primary:Backups"
    private val parentDocUri: Uri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ABackups/document/primary%3ABackups")
    private val childrenUri: Uri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ABackups/document/primary%3ABackups/children")
    private val fileDocId = "primary:Backups/nordic-steps-auto-backup.json"
    private val fileDocUri: Uri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ABackups/document/primary%3ABackups%2Fnordic-steps-auto-backup.json")

    private lateinit var resolver: ContentResolver
    private lateinit var context: Context
    private lateinit var treeIO: SafTreeBackupIO

    @Before
    fun setUp() {
        resolver = mockk(relaxed = true)
        context = mockk(relaxed = true)
        every { context.contentResolver } returns resolver
        treeIO = SafTreeBackupIO(context)

        mockkStatic(DocumentsContract::class)
        every { DocumentsContract.getTreeDocumentId(treeUri) } returns treeDocId
        every { DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId) } returns parentDocUri
        every { DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId) } returns childrenUri
        every { DocumentsContract.buildDocumentUriUsingTree(treeUri, fileDocId) } returns fileDocUri
    }

    @After
    fun tearDown() {
        unmockkStatic(DocumentsContract::class)
    }

    @Test
    fun hasPersistedWritePermission_checksUriAndWriteFlag() {
        val writePerm = mockk<UriPermission>()
        every { writePerm.uri } returns treeUri
        every { writePerm.isWritePermission } returns true
        every { resolver.persistedUriPermissions } returns listOf(writePerm)
        assertTrue(treeIO.hasPersistedWritePermission(treeUri))

        val readOnlyPerm = mockk<UriPermission>()
        every { readOnlyPerm.uri } returns treeUri
        every { readOnlyPerm.isWritePermission } returns false
        every { resolver.persistedUriPermissions } returns listOf(readOnlyPerm)
        assertFalse(treeIO.hasPersistedWritePermission(treeUri))

        every { resolver.persistedUriPermissions } returns emptyList()
        assertFalse(treeIO.hasPersistedWritePermission(treeUri))
    }

    @Test
    fun takeAndReleasePersistablePermission_delegateWithReadWriteFlags() {
        val expectedFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        assertTrue(treeIO.takePersistablePermission(treeUri).isSuccess)
        verify { resolver.takePersistableUriPermission(treeUri, expectedFlags) }

        assertTrue(treeIO.releasePersistablePermission(treeUri).isSuccess)
        verify { resolver.releasePersistableUriPermission(treeUri, expectedFlags) }
    }

    @Test
    fun writeAutoBackup_createsNewDocumentWhenAbsent() = runTest {
        val emptyCursor = MatrixCursor(
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME
            )
        )
        every { resolver.query(childrenUri, any(), null, null, null) } returns emptyCursor
        every {
            DocumentsContract.createDocument(
                resolver,
                parentDocUri,
                SafTreeBackupIO.BACKUP_MIME_TYPE,
                SafTreeBackupIO.AUTO_BACKUP_FILENAME
            )
        } returns fileDocUri

        val written = ByteArrayOutputStream()
        every { resolver.openOutputStream(fileDocUri, "wt") } returns written

        val payload = """{"format":"nordic-step-backup"}""".toByteArray(Charsets.UTF_8)
        val result = treeIO.writeAutoBackup(treeUri, payload)

        assertTrue(result.isSuccess)
        assertEquals(fileDocUri, result.getOrNull())
        assertArrayEquals(payload, written.toByteArray())
    }

    @Test
    fun writeAutoBackup_overwritesExistingDocumentWithoutCreatingDuplicate() = runTest {
        val cursor = MatrixCursor(
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME
            )
        ).apply {
            addRow(arrayOf("other-id", "other.txt"))
            addRow(arrayOf(fileDocId, SafTreeBackupIO.AUTO_BACKUP_FILENAME))
        }
        every { resolver.query(childrenUri, any(), null, null, null) } returns cursor

        val written = ByteArrayOutputStream()
        every { resolver.openOutputStream(fileDocUri, "wt") } returns written

        val payload = """{"updated":true}""".toByteArray(Charsets.UTF_8)
        val result = treeIO.writeAutoBackup(treeUri, payload)

        assertTrue(result.isSuccess)
        assertEquals(fileDocUri, result.getOrNull())
        assertArrayEquals(payload, written.toByteArray())
        verify(exactly = 0) { DocumentsContract.createDocument(any(), any(), any(), any()) }
    }

    @Test
    fun writeAutoBackup_fallsBackToRwtWhenWtUnavailable() = runTest {
        val cursor = MatrixCursor(
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME
            )
        ).apply {
            addRow(arrayOf(fileDocId, SafTreeBackupIO.AUTO_BACKUP_FILENAME))
        }
        every { resolver.query(childrenUri, any(), null, null, null) } returns cursor
        every { resolver.openOutputStream(fileDocUri, "wt") } throws IllegalArgumentException("wt unsupported")

        val written = ByteArrayOutputStream()
        every { resolver.openOutputStream(fileDocUri, "rwt") } returns written

        val payload = """{"mode":"rwt"}""".toByteArray(Charsets.UTF_8)
        val result = treeIO.writeAutoBackup(treeUri, payload)

        assertTrue(result.isSuccess)
        assertArrayEquals(payload, written.toByteArray())
        verify(exactly = 1) { resolver.openOutputStream(fileDocUri, "rwt") }
    }

    @Test
    fun writeAutoBackup_returnsFailureWhenCreateDocumentReturnsNull() = runTest {
        every { resolver.query(childrenUri, any(), null, null, null) } returns null
        every {
            DocumentsContract.createDocument(resolver, parentDocUri, any(), any())
        } returns null

        val result = treeIO.writeAutoBackup(treeUri, "data".toByteArray())
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is IOException)
    }
}
