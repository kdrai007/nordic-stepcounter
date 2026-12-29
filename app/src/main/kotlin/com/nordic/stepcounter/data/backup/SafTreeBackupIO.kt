package com.nordic.stepcounter.data.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Storage Access Framework helper for user-selected folder trees (ACTION_OPEN_DOCUMENT_TREE).
 * Uses only built-in DocumentsContract APIs with zero extra dependencies.
 */
class SafTreeBackupIO(
    private val context: Context
) {
    fun takePersistablePermission(treeUri: Uri): Result<Unit> {
        return runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
        }
    }

    fun releasePersistablePermission(treeUri: Uri): Result<Unit> {
        return runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.releasePersistableUriPermission(treeUri, flags)
        }
    }

    fun hasPersistedWritePermission(treeUri: Uri): Boolean {
        return runCatching {
            context.contentResolver.persistedUriPermissions.any { permission ->
                permission.uri == treeUri && permission.isWritePermission
            }
        }.getOrDefault(false)
    }

    suspend fun writeAutoBackup(
        treeUri: Uri,
        bytes: ByteArray,
        fileName: String = AUTO_BACKUP_FILENAME
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val treeDocumentId = DocumentsContract.getTreeDocumentId(treeUri)
            val existingDocUri = findExistingDocument(treeUri, treeDocumentId, fileName)
            val targetUri = existingDocUri ?: run {
                val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocumentId)
                DocumentsContract.createDocument(resolver, parentDocUri, BACKUP_MIME_TYPE, fileName)
                    ?: throw IOException("Unable to create $fileName in selected backup folder")
            }

            val outputStream = runCatching { resolver.openOutputStream(targetUri, "wt") }.getOrNull()
                ?: runCatching { resolver.openOutputStream(targetUri, "rwt") }.getOrNull()
                ?: resolver.openOutputStream(targetUri)
                ?: throw IOException("Unable to open output stream for $fileName")

            outputStream.use { stream ->
                stream.write(bytes)
                stream.flush()
            }
            targetUri
        }
    }

    internal fun findExistingDocument(
        treeUri: Uri,
        treeDocumentId: String,
        fileName: String
    ): Uri? {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocumentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME
        )
        return runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                if (idIndex < 0 || nameIndex < 0) return@use null

                while (cursor.moveToNext()) {
                    val displayName = cursor.getString(nameIndex)
                    if (displayName == fileName) {
                        val docId = cursor.getString(idIndex) ?: continue
                        return@use DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    }
                }
                null
            }
        }.getOrNull()
    }

    companion object {
        const val AUTO_BACKUP_FILENAME = "nordic-steps-auto-backup.json"
        const val BACKUP_MIME_TYPE = "application/json"
    }
}
