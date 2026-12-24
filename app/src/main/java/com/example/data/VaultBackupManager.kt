package com.example.data

import android.content.Context
import android.util.Base64
import com.example.model.VaultItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

sealed class BackupImportResult {
    data class Success(val itemsCount: Int, val mediaCount: Int) : BackupImportResult()
    data class Error(val message: String) : BackupImportResult()
}

data class BackupExportResult(
    val envelopeJson: String,
    val itemsCount: Int,
    val mediaCount: Int
)

/**
 * Genuine End-to-End Encrypted (AES-256-GCM) Vault Backup Export / Import Manager.
 *
 * All notes, tags, due dates, OCR index, source app metadata, image attachments, and voice audio
 * files are serialized into a single inner payload and encrypted with the user's 256-bit Master Key
 * (`AES/GCM/NoPadding`, random 96-bit IV, 128-bit authentication tag).
 *
 * Opening the exported file in a text editor reveals ONLY the non-sensitive envelope metadata and
 * the Base64-encoded AES-256-GCM ciphertext (`encryptedPayload`) — zero plaintext note data.
 */
object VaultBackupManager {
    private const val BACKUP_FORMAT = "netnot-e2e-backup-v1"
    private const val MAX_SINGLE_MEDIA_BYTES = 8 * 1024 * 1024 // 8 MB safety cap per attachment
    private val INLINE_IMAGE_REGEX = Regex("""!\[image]\(([^)]+)\)""")

    suspend fun exportEncryptedBackup(
        context: Context,
        repository: VaultRepository
    ): BackupExportResult = withContext(Dispatchers.IO) {
        require(repository.crypto.isUnlocked()) { "Kasa kilidi açık değil" }

        val activeItems = repository.getAllActiveItemsSnapshot()
        val itemsArray = JSONArray()
        val referencedImages = linkedSetOf<String>()
        val referencedVoices = linkedSetOf<String>()

        activeItems.forEach { item ->
            itemsArray.put(JSONObject(item.toPayloadJson()))
            item.imageFileName?.takeIf { it.isNotBlank() }?.let { referencedImages.add(File(it).name) }
            INLINE_IMAGE_REGEX.findAll(item.content).forEach { match ->
                match.groupValues.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }?.let {
                    referencedImages.add(File(it).name)
                }
            }
            item.audioFileName?.takeIf { it.isNotBlank() }?.let { referencedVoices.add(File(it).name) }
        }

        val attachmentsDir = File(context.filesDir, "attachments")
        val voiceDir = File(context.filesDir, "voice_notes")
        val attachmentsObj = JSONObject()
        val voiceObj = JSONObject()
        var mediaCount = 0

        referencedImages.forEach { safeName ->
            val file = File(attachmentsDir, safeName)
            if (file.exists() && file.isFile && file.length() in 1..MAX_SINGLE_MEDIA_BYTES) {
                val encoded = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
                attachmentsObj.put(safeName, encoded)
                mediaCount++
            }
        }

        referencedVoices.forEach { safeName ->
            val file = File(voiceDir, safeName)
            if (file.exists() && file.isFile && file.length() in 1..MAX_SINGLE_MEDIA_BYTES) {
                val encoded = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
                voiceObj.put(safeName, encoded)
                mediaCount++
            }
        }

        val innerPlaintextJson = JSONObject().apply {
            put("schemaVersion", 1)
            put("exportedAt", System.currentTimeMillis())
            put("items", itemsArray)
            put("attachments", attachmentsObj)
            put("voiceNotes", voiceObj)
        }.toString()

        // Encrypt the ENTIRE backup payload with the active 256-bit Vault Master Key (AES-256-GCM)
        val encryptedBlob = repository.crypto.encryptPayload(innerPlaintextJson)
        val integrityHash = repository.crypto.sha256Hex(encryptedBlob)

        val outerEnvelope = JSONObject().apply {
            put("format", BACKUP_FORMAT)
            put("cipher", "AES-256-GCM")
            put("kdf", "PBKDF2-HMAC-SHA256")
            put("vaultFingerprint", repository.crypto.getVaultFingerprint())
            put("exportedAt", System.currentTimeMillis())
            put("itemCount", activeItems.size)
            put("mediaCount", mediaCount)
            put("ciphertextSha256", integrityHash)
            put("encryptedPayload", encryptedBlob)
        }.toString(2)

        BackupExportResult(
            envelopeJson = outerEnvelope,
            itemsCount = activeItems.size,
            mediaCount = mediaCount
        )
    }

    suspend fun importEncryptedBackup(
        context: Context,
        repository: VaultRepository,
        rawFileContent: String
    ): BackupImportResult = withContext(Dispatchers.IO) {
        if (!repository.crypto.isUnlocked()) {
            return@withContext BackupImportResult.Error("Kasa kilidi açık değil")
        }

        val outer = runCatching { JSONObject(rawFileContent.trim()) }.getOrNull()
            ?: return@withContext BackupImportResult.Error("Geçersiz yedek dosyası formatı")

        val format = outer.optString("format", "")
        val encryptedPayload = outer.optString("encryptedPayload", "")
        if (format != BACKUP_FORMAT || encryptedPayload.isBlank()) {
            return@withContext BackupImportResult.Error("Bu dosya geçerli bir NetNot E2E yedeği değil")
        }

        val expectedHash = outer.optString("ciphertextSha256", "")
        if (expectedHash.isNotBlank()) {
            val actualHash = repository.crypto.sha256Hex(encryptedPayload)
            if (!actualHash.equals(expectedHash, ignoreCase = true)) {
                return@withContext BackupImportResult.Error("Yedek dosyası bütünlük doğrulamasından geçemedi (bozulmuş dosya)")
            }
        }

        // Authenticate & decrypt using the active Vault Master Key (AES-256-GCM tag verification)
        val decryptedPlaintext = repository.crypto.decryptPayload(encryptedPayload)
            ?: return@withContext BackupImportResult.Error(
                "Şifre çözülemedi: Bu yedek farklı bir 12 kelimelik kasa anahtarıyla oluşturulmuş"
            )

        val inner = runCatching { JSONObject(decryptedPlaintext) }.getOrNull()
            ?: return@withContext BackupImportResult.Error("Çözülen yedek içeriği okunamadı")

        var restoredMedia = 0
        val attachmentsDir = File(context.filesDir, "attachments").apply { mkdirs() }
        val voiceDir = File(context.filesDir, "voice_notes").apply { mkdirs() }

        inner.optJSONObject("attachments")?.let { obj ->
            val keys = obj.keys()
            while (keys.hasNext()) {
                val rawName = keys.next()
                val safeName = File(rawName).name
                if (safeName.isBlank() || safeName.startsWith(".")) continue
                val b64 = obj.optString(rawName, "")
                if (b64.isNotBlank()) {
                    runCatching {
                        val bytes = Base64.decode(b64, Base64.NO_WRAP)
                        File(attachmentsDir, safeName).writeBytes(bytes)
                        restoredMedia++
                    }
                }
            }
        }

        inner.optJSONObject("voiceNotes")?.let { obj ->
            val keys = obj.keys()
            while (keys.hasNext()) {
                val rawName = keys.next()
                val safeName = File(rawName).name
                if (safeName.isBlank() || safeName.startsWith(".")) continue
                val b64 = obj.optString(rawName, "")
                if (b64.isNotBlank()) {
                    runCatching {
                        val bytes = Base64.decode(b64, Base64.NO_WRAP)
                        File(voiceDir, safeName).writeBytes(bytes)
                        restoredMedia++
                    }
                }
            }
        }

        val itemsArr = inner.optJSONArray("items") ?: JSONArray()
        var restoredItems = 0
        for (i in 0 until itemsArr.length()) {
            val itemObj = itemsArr.optJSONObject(i) ?: continue
            val parsed = VaultItem.fromPayloadJson(itemObj.toString()) ?: continue
            if (!parsed.isDeleted) {
                repository.saveItem(parsed)
                restoredItems++
            }
        }

        repository.refreshWidgetCache()
        BackupImportResult.Success(itemsCount = restoredItems, mediaCount = restoredMedia)
    }
}
