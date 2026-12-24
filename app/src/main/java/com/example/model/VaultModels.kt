package com.example.model

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class VaultItemType(
    val labelTr: String,
    val glyph: String,
    val isAnytypeObject: Boolean = false
) {
    NOTE("Not", "📝", isAnytypeObject = false),
    CAPTURE("Yakalama", "📸", isAnytypeObject = false),
    TASK("Görev", "☑", isAnytypeObject = false),
    VOICE("Ses", "🎙", isAnytypeObject = false),
    PAGE("Sayfa", "📄", isAnytypeObject = true),
    BOOKMARK("Bağlantı", "🔗", isAnytypeObject = true),
    PERSON("Kişi", "👤", isAnytypeObject = true),
    PROJECT("Proje", "◈", isAnytypeObject = true),
    MEETING("Toplantı", "🗓", isAnytypeObject = true);

    fun defaultTemplateContent(): String = when (this) {
        PAGE -> "# Özet\n\n"
        BOOKMARK -> "https://\n\n> Notlar & özet"
        PERSON -> "- Rol / Kurum: \n- İletişim: \n- İlgili Projeler: \n\n"
        PROJECT -> "# Hedef\n\n# Kilometre Taşları\n- [ ] İlk adım\n- [ ] Teslimat\n"
        MEETING -> "# Katılımcılar\n- \n\n# Gündem\n- \n\n# Aksiyon Maddeleri\n- [ ] \n"
        else -> ""
    }
}

enum class TaskPriority(val labelTr: String) {
    LOW("DÜŞÜK"),
    NORMAL("NORMAL"),
    HIGH("ACİL")
}

enum class AppThemeMode(val labelTr: String) {
    DARK("KARANLIK"),
    LIGHT("AYDINLIK"),
    SYSTEM("SİSTEM")
}

enum class EssentialKeyAction(val labelTr: String) {
    VOICE_CAPTURE("Hızlı Sesli Not (Bas-Konuş)"),
    QUICK_NOTE("Hızlı Not (Anytype Blok)"),
    QUICK_TASK("Hızlı Görev Ekle"),
    SCREENSHOT_MARKUP("Ekran Görüntüsü / Çizim")
}

enum class SpaceRole(val labelTr: String) {
    ADMIN("YÖNETİCİ"),
    EDITOR("EDİTÖR")
}

/**
 * Privacy-first Timeboxing visibility layer for corporate / team calendar integration.
 * Personal notes never leak details to teammates; only availability or explicit shared blocks do.
 */
enum class CalendarVisibility(val labelTr: String) {
    PRIVATE_ONLY("SADECE BEN"),
    SPACE_BUSY("MEŞGUL OLARAK GÖRÜN"),
    SPACE_SHARED("SPACE İLE PAYLAŞ")
}

const val PERSONAL_SPACE_ID = "personal"

data class SpaceSummary(
    val spaceId: String,
    val name: String,
    val ownerId: String,
    val keyVersion: Int = 1,
    val isPersonal: Boolean = false,
    val memberCount: Int = 1,
    val keyFingerprint: String = "",
    val hasUnlockedKey: Boolean = true
)

data class SpaceMemberInfo(
    val spaceId: String,
    val userId: String,
    val email: String,
    val role: SpaceRole,
    val keyVersion: Int,
    val publicKeyFingerprint: String,
    val encryptedKeyPreview: String,
    val joinedAt: Long,
    val isRevoked: Boolean = false
)

data class DeviceInfo(
    val deviceId: String,
    val userId: String,
    val deviceName: String,
    val lastSeenAt: Long,
    val isCurrentDevice: Boolean = false,
    val isActive: Boolean = true
)

data class VaultItem(
    val id: String = UUID.randomUUID().toString(),
    val spaceId: String = PERSONAL_SPACE_ID,
    val keyVersion: Int = 1,
    val type: VaultItemType = VaultItemType.NOTE,
    val pageIcon: String = "◈",
    val title: String = "",
    val content: String = "",
    val tags: List<String> = emptyList(),
    val isPinned: Boolean = false,
    val isCompleted: Boolean = false,
    val priority: TaskPriority = TaskPriority.NORMAL,
    val dueDateMillis: Long? = null,
    val endTimeMillis: Long? = null,
    val calendarVisibility: CalendarVisibility = CalendarVisibility.PRIVATE_ONLY,
    val audioFileName: String? = null,
    val audioDurationSec: Int = 0,
    val imageFileName: String? = null,
    val ocrText: String? = null,
    val aiSummary: String? = null,
    val sourceAppName: String? = null,
    val sourceAppPackage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false
) {
    /** Unified tag-based model: a Note acts as a Task when tagged #task / #görev (or legacy VaultItemType.TASK). */
    val isTaskNote: Boolean
        get() = type == VaultItemType.TASK || tags.any {
            it.equals("task", ignoreCase = true) ||
                it.equals("görev", ignoreCase = true) ||
                it.equals("gorev", ignoreCase = true)
        }

    /** Unified tag-based model: a Note acts as a Person when tagged #kişi / #person (or legacy VaultItemType.PERSON). */
    val isPersonNote: Boolean
        get() = type == VaultItemType.PERSON || tags.any {
            it.equals("kişi", ignoreCase = true) ||
                it.equals("kisi", ignoreCase = true) ||
                it.equals("person", ignoreCase = true)
        }

    val hasImageAttachment: Boolean
        get() = !imageFileName.isNullOrBlank() || content.contains("![image](")

    fun toPayloadJson(): String {
        val obj = JSONObject()
        obj.put("id", id)
        obj.put("spaceId", spaceId)
        obj.put("keyVersion", keyVersion)
        obj.put("type", type.name)
        obj.put("pageIcon", pageIcon)
        obj.put("title", title)
        obj.put("content", content)
        val tagArray = JSONArray()
        tags.forEach { tagArray.put(it) }
        obj.put("tags", tagArray)
        obj.put("isPinned", isPinned)
        obj.put("isCompleted", isCompleted)
        obj.put("priority", priority.name)
        if (dueDateMillis != null) obj.put("dueDateMillis", dueDateMillis) else obj.put("dueDateMillis", JSONObject.NULL)
        if (endTimeMillis != null) obj.put("endTimeMillis", endTimeMillis) else obj.put("endTimeMillis", JSONObject.NULL)
        obj.put("calendarVisibility", calendarVisibility.name)
        if (audioFileName != null) obj.put("audioFileName", audioFileName) else obj.put("audioFileName", JSONObject.NULL)
        obj.put("audioDurationSec", audioDurationSec)
        if (imageFileName != null) obj.put("imageFileName", imageFileName) else obj.put("imageFileName", JSONObject.NULL)
        if (ocrText != null) obj.put("ocrText", ocrText) else obj.put("ocrText", JSONObject.NULL)
        if (aiSummary != null) obj.put("aiSummary", aiSummary) else obj.put("aiSummary", JSONObject.NULL)
        if (sourceAppName != null) obj.put("sourceAppName", sourceAppName) else obj.put("sourceAppName", JSONObject.NULL)
        if (sourceAppPackage != null) obj.put("sourceAppPackage", sourceAppPackage) else obj.put("sourceAppPackage", JSONObject.NULL)
        obj.put("createdAt", createdAt)
        obj.put("updatedAt", updatedAt)
        obj.put("isDeleted", isDeleted)
        return obj.toString()
    }

    companion object {
        fun fromPayloadJson(json: String): VaultItem? {
            return try {
                val obj = JSONObject(json)
                val tagsList = mutableListOf<String>()
                val tagsArr = obj.optJSONArray("tags")
                if (tagsArr != null) {
                    for (i in 0 until tagsArr.length()) {
                        val t = tagsArr.optString(i).trim()
                        if (t.isNotEmpty()) tagsList.add(t)
                    }
                }
                VaultItem(
                    id = obj.getString("id"),
                    spaceId = obj.optString("spaceId", PERSONAL_SPACE_ID).ifBlank { PERSONAL_SPACE_ID },
                    keyVersion = obj.optInt("keyVersion", 1),
                    type = runCatching { VaultItemType.valueOf(obj.optString("type", "NOTE")) }
                        .getOrDefault(VaultItemType.NOTE),
                    pageIcon = obj.optString("pageIcon", "◈").ifBlank { "◈" },
                    title = obj.optString("title", ""),
                    content = obj.optString("content", ""),
                    tags = tagsList,
                    isPinned = obj.optBoolean("isPinned", false),
                    isCompleted = obj.optBoolean("isCompleted", false),
                    priority = runCatching { TaskPriority.valueOf(obj.optString("priority", "NORMAL")) }
                        .getOrDefault(TaskPriority.NORMAL),
                    dueDateMillis = if (obj.isNull("dueDateMillis")) null else obj.optLong("dueDateMillis"),
                    endTimeMillis = if (obj.isNull("endTimeMillis")) null else obj.optLong("endTimeMillis"),
                    calendarVisibility = runCatching {
                        CalendarVisibility.valueOf(obj.optString("calendarVisibility", CalendarVisibility.PRIVATE_ONLY.name))
                    }.getOrDefault(CalendarVisibility.PRIVATE_ONLY),
                    audioFileName = if (obj.isNull("audioFileName")) null else obj.optString("audioFileName"),
                    audioDurationSec = obj.optInt("audioDurationSec", 0),
                    imageFileName = if (obj.isNull("imageFileName")) null else obj.optString("imageFileName"),
                    ocrText = if (obj.isNull("ocrText")) null else obj.optString("ocrText").takeIf { it.isNotBlank() },
                    aiSummary = if (obj.isNull("aiSummary")) null else obj.optString("aiSummary"),
                    sourceAppName = if (obj.isNull("sourceAppName")) null else obj.optString("sourceAppName").takeIf { it.isNotBlank() },
                    sourceAppPackage = if (obj.isNull("sourceAppPackage")) null else obj.optString("sourceAppPackage").takeIf { it.isNotBlank() },
                    createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                    updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
                    isDeleted = obj.optBoolean("isDeleted", false)
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}

data class SyncBlobDto(
    val id: String,
    val spaceId: String = PERSONAL_SPACE_ID,
    val keyVersion: Int = 1,
    val itemType: String,
    val encryptedPayload: String,
    val contentHash: String,
    val updatedAt: Long,
    val isDeleted: Boolean
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("id", id)
        put("spaceId", spaceId)
        put("keyVersion", keyVersion)
        put("itemType", itemType)
        put("encryptedPayload", encryptedPayload)
        put("contentHash", contentHash)
        put("updatedAt", updatedAt)
        put("isDeleted", isDeleted)
    }

    companion object {
        fun fromJsonObject(obj: JSONObject): SyncBlobDto? = try {
            SyncBlobDto(
                id = obj.getString("id"),
                spaceId = obj.optString("spaceId", PERSONAL_SPACE_ID).ifBlank { PERSONAL_SPACE_ID },
                keyVersion = obj.optInt("keyVersion", 1),
                itemType = obj.optString("itemType", "NOTE"),
                encryptedPayload = obj.getString("encryptedPayload"),
                contentHash = obj.optString("contentHash", ""),
                updatedAt = obj.getLong("updatedAt"),
                isDeleted = obj.optBoolean("isDeleted", false)
            )
        } catch (_: Exception) {
            null
        }
    }
}

data class DiscoveredPeer(
    val serviceName: String,
    val host: String,
    val port: Int,
    val vaultMatch: Boolean? = null,
    val lastSyncTimeMillis: Long? = null,
    val statusMessage: String = "LAN üzerinde bulundu"
)
