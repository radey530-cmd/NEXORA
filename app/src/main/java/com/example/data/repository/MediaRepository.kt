package com.example.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.local.MediaTransferDao
import com.example.data.local.MediaTransferEntity
import com.example.data.local.PreferencesManager
import com.example.data.remote.SupabaseRestClient
import com.example.data.remote.SupabaseStorageClient
import com.example.security.CryptoManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.UUID

class MediaRepository(
    private val context: Context,
    private val transferDao: MediaTransferDao,
    private val storageClient: SupabaseStorageClient,
    private val restClient: SupabaseRestClient,
    private val authRepository: AuthRepository,
    private val chatRepository: ChatRepository,
    private val cryptoManager: CryptoManager,
    private val preferencesManager: PreferencesManager
) {
    val transfersFlow: Flow<List<MediaTransferEntity>> = transferDao.observeAll()

    suspend fun enqueueAndUploadUri(
        conversationId: String,
        uri: Uri,
        messageType: String
    ): Result<MediaTransferEntity> {
        val auth = authRepository.session.value
            ?: return Result.failure(IllegalStateException("Sign in required to upload encrypted media"))

        val transferId = UUID.randomUUID().toString()
        val (fileName, mimeType, rawBytes) = readUriMetadataAndBytes(uri).getOrElse {
            return Result.failure(it)
        }

        val prefs = preferencesManager.preferencesFlow.first()
        val processedBytes = if (mimeType.startsWith("image/") && (prefs.dataSaverEnabled || rawBytes.size > 2 * 1024 * 1024)) {
            compressImageAdaptive(rawBytes, quality = if (prefs.dataSaverEnabled) 60 else 82)
        } else {
            rawBytes
        }

        val maxLimitBytes = 50L * 1024L * 1024L
        if (processedBytes.size > maxLimitBytes) {
            return Result.failure(IllegalArgumentException("File exceeds 50 MB limit"))
        }

        val convKey = chatRepository.resolveConversationKey(conversationId)
        val encrypted = cryptoManager.encryptFileBytes(processedBytes, convKey)
        val storagePath = "$conversationId/$transferId.nxe"

        val entity = MediaTransferEntity(
            id = transferId,
            conversationId = conversationId,
            fileName = fileName,
            mimeType = mimeType,
            localUri = uri.toString(),
            remotePath = storagePath,
            totalBytes = encrypted.encryptedBytes.size.toLong(),
            transferredBytes = 0L,
            sha256Hash = encrypted.sha256Hex,
            direction = "UPLOAD",
            status = "ACTIVE"
        )
        transferDao.upsert(entity)

        val uploadRes = storageClient.uploadEncryptedBytes(
            transferId = transferId,
            storagePath = storagePath,
            encryptedBytes = encrypted.encryptedBytes,
            accessToken = auth.accessToken
        ) { sent, total ->
            transferDao.updateProgress(transferId, sent, if (sent >= total) "COMPLETED" else "ACTIVE")
        }

        return uploadRes.map { path ->
            val msgResult = chatRepository.sendMessage(
                conversationId = conversationId,
                plaintext = "$fileName (${processedBytes.size / 1024} KB)",
                messageType = messageType
            )
            val savedMsg = msgResult.getOrNull()
            if (savedMsg != null) {
                val attachJson = JSONObject().apply {
                    put("message_id", savedMsg.id)
                    put("conversation_id", conversationId)
                    put("uploader_id", auth.userId)
                    put("storage_path", path)
                    put("mime_type", mimeType)
                    put("file_name", fileName)
                    put("size_bytes", encrypted.encryptedBytes.size)
                    put("sha256_hash", encrypted.sha256Hex)
                    put("wrapped_file_key", encrypted.wrappedFileKeyB64)
                }.toString()
                restClient.post("attachments", attachJson, auth.accessToken)
            }
            val done = entity.copy(transferredBytes = entity.totalBytes, status = "COMPLETED")
            transferDao.upsert(done)
            done
        }.onFailure { err ->
            transferDao.upsert(entity.copy(status = "FAILED", errorMessage = err.message))
        }
    }

    suspend fun cancelTransfer(transferId: String) {
        storageClient.cancelTransfer(transferId)
        transferDao.getById(transferId)?.let {
            transferDao.upsert(it.copy(status = "CANCELLED"))
        }
    }

    suspend fun removeTransferRecord(transferId: String) {
        transferDao.deleteById(transferId)
    }

    private fun readUriMetadataAndBytes(uri: Uri): Result<Triple<String, String, ByteArray>> {
        return runCatching {
            val resolver = context.contentResolver
            val mime = resolver.getType(uri) ?: "application/octet-stream"
            var name = "nexora_file"
            resolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && nameIndex >= 0) {
                    name = cursor.getString(nameIndex) ?: name
                }
            }
            val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("Unable to read selected file")
            Triple(name, mime, bytes)
        }
    }

    private fun compressImageAdaptive(bytes: ByteArray, quality: Int): ByteArray {
        return runCatching {
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return bytes
            val maxDim = 1600
            val scaled = if (bmp.width > maxDim || bmp.height > maxDim) {
                val ratio = minOf(maxDim.toFloat() / bmp.width, maxDim.toFloat() / bmp.height)
                Bitmap.createScaledBitmap(bmp, (bmp.width * ratio).toInt(), (bmp.height * ratio).toInt(), true)
            } else bmp
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
            out.toByteArray()
        }.getOrDefault(bytes)
    }
}
