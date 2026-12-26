package com.example.model

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class VaultItemType(
    val labelTr: String,
    val glyph: String,
    val isAnytypeObject: Boolean = false
) {
    NOTE("Note", "📝", isAnytypeObject = false),
    CAPTURE("Capture", "📸", isAnytypeObject = false),
    TASK("Task", "☑", isAnytypeObject = false),
    VOICE("Voice", "🎙", isAnytypeObject = false),
    PAGE("Page", "📄", isAnytypeObject = true),
    BOOKMARK("Bookmark", "🔗", isAnytypeObject = true),
    PERSON("Person", "👤", isAnytypeObject = true),
    PROJECT("Project", "◈", isAnytypeObject = true),
    MEETING("Meeting", "🗓", isAnytypeObject = true);

    fun defaultTemplateContent(): String = when (this) {
        PAGE -> "# Summary\n\n"
        BOOKMARK -> "https://\n\n> Notes & summary"
        PERSON -> "- Role / Organization: \n- Contact: \n- Related Projects: \n\n"
        PROJECT -> "# Goal\n\n# Milestones\n- [ ] First step\n- [ ] Delivery\n"
        MEETING -> "# Attendees\n- \n\n# Agenda\n- \n\n# Action Items\n- [ ] \n"
        else -> ""
    }
}

enum class TaskPriority(val labelTr: String) {
    LOW("LOW"),
    NORMAL("NORMAL"),
    HIGH("HIGH")
}

enum class AppThemeMode(val labelTr: String) {
    DARK("DARK"),
    LIGHT("LIGHT"),
    SYSTEM("SYSTEM")
}

enum class EssentialKeyAction(val labelTr: String) {
    VOICE_CAPTURE("Quick Voice Note (Push-to-Talk)"),
    QUICK_NOTE("Quick Note (Anytype Block)"),
    QUICK_TASK("Quick Add Task"),
    SCREENSHOT_MARKUP("Screenshot / Markup")
}

enum class SpaceRole(val labelTr: String) {
    ADMIN("ADMIN"),
    EDITOR("EDITOR")
}

/**
 * Privacy-first Timeboxing visibility layer for corporate / team calendar integration.
 * Personal notes never leak details to teammates; only availability or explicit shared blocks do.
 */
enum class CalendarVisibility(val labelTr: String) {
    PRIVATE_ONLY("ONLY ME"),
    SPACE_BUSY("SHOW AS BUSY"),
    SPACE_SHARED("SHARE WITH SPACE")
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
    val aiHeadline: String? = null,
    val aiTaskTitle: String? = null,
    val aiSectionTitle: String? = null,
    val aiDetailLines: List<String> = emptyList(),
    val aiCopyableLabel: String? = null,
    val aiCopyableValue: String? = null,
    val repeatRule: String? = null,
    val sourceAppName: String? = null,
    val sourceAppPackage: String? = null,
    val locationName: String? = null,
    val locationLat: Double? = null,
    val locationLng: Double? = null,
    val locationRadiusMeters: Float = 150f,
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

    /** Clean display title for Library cards & Note Detail (prefers descriptive AI headline when available). */
    val displayHeadline: String
        get() = aiHeadline?.trim()?.takeIf { it.isNotBlank() }
            ?: title.trim().takeIf { it.isNotBlank() }
            ?: userNoteText.lines().firstOrNull { it.isNotBlank() }?.take(54)
            ?: "Note"

    /** Action-oriented task title for For You & Task Detail. */
    val displayTaskTitle: String
        get() = aiTaskTitle?.trim()?.takeIf { it.isNotBlank() }
            ?: title.trim().takeIf { it.isNotBlank() }
            ?: "Task"

    /** User's own note body with inline image markdown markers stripped cleanly. */
    val userNoteText: String
        get() = content.replace(Regex("""!\[[^\]]*]\([^)]+\)"""), "").trim()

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
        if (aiHeadline != null) obj.put("aiHeadline", aiHeadline) else obj.put("aiHeadline", JSONObject.NULL)
        if (aiTaskTitle != null) obj.put("aiTaskTitle", aiTaskTitle) else obj.put("aiTaskTitle", JSONObject.NULL)
        if (aiSectionTitle != null) obj.put("aiSectionTitle", aiSectionTitle) else obj.put("aiSectionTitle", JSONObject.NULL)
        val detailsArray = JSONArray()
        aiDetailLines.forEach { detailsArray.put(it) }
        obj.put("aiDetailLines", detailsArray)
        if (aiCopyableLabel != null) obj.put("aiCopyableLabel", aiCopyableLabel) else obj.put("aiCopyableLabel", JSONObject.NULL)
        if (aiCopyableValue != null) obj.put("aiCopyableValue", aiCopyableValue) else obj.put("aiCopyableValue", JSONObject.NULL)
        if (repeatRule != null) obj.put("repeatRule", repeatRule) else obj.put("repeatRule", JSONObject.NULL)
        if (sourceAppName != null) obj.put("sourceAppName", sourceAppName) else obj.put("sourceAppName", JSONObject.NULL)
        if (sourceAppPackage != null) obj.put("sourceAppPackage", sourceAppPackage) else obj.put("sourceAppPackage", JSONObject.NULL)
        if (locationName != null) obj.put("locationName", locationName) else obj.put("locationName", JSONObject.NULL)
        if (locationLat != null && locationLat.isFinite()) obj.put("locationLat", locationLat) else obj.put("locationLat", JSONObject.NULL)
        if (locationLng != null && locationLng.isFinite()) obj.put("locationLng", locationLng) else obj.put("locationLng", JSONObject.NULL)
        obj.put("locationRadiusMeters", (locationRadiusMeters.takeIf { it.isFinite() && it > 0f } ?: 150f).toDouble())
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
                val detailsList = mutableListOf<String>()
                val detailsArr = obj.optJSONArray("aiDetailLines")
                if (detailsArr != null) {
                    for (i in 0 until detailsArr.length()) {
                        val line = detailsArr.optString(i).trim()
                        if (line.isNotEmpty()) detailsList.add(line)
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
                    aiHeadline = if (obj.isNull("aiHeadline")) null else obj.optString("aiHeadline").takeIf { it.isNotBlank() },
                    aiTaskTitle = if (obj.isNull("aiTaskTitle")) null else obj.optString("aiTaskTitle").takeIf { it.isNotBlank() },
                    aiSectionTitle = if (obj.isNull("aiSectionTitle")) null else obj.optString("aiSectionTitle").takeIf { it.isNotBlank() },
                    aiDetailLines = detailsList,
                    aiCopyableLabel = if (obj.isNull("aiCopyableLabel")) null else obj.optString("aiCopyableLabel").takeIf { it.isNotBlank() },
                    aiCopyableValue = if (obj.isNull("aiCopyableValue")) null else obj.optString("aiCopyableValue").takeIf { it.isNotBlank() },
                    repeatRule = if (obj.isNull("repeatRule")) null else obj.optString("repeatRule").takeIf { it.isNotBlank() },
                    sourceAppName = if (obj.isNull("sourceAppName")) null else obj.optString("sourceAppName").takeIf { it.isNotBlank() },
                    sourceAppPackage = if (obj.isNull("sourceAppPackage")) null else obj.optString("sourceAppPackage").takeIf { it.isNotBlank() },
                    locationName = if (obj.isNull("locationName")) null else obj.optString("locationName").takeIf { it.isNotBlank() },
                    locationLat = if (obj.isNull("locationLat")) null else obj.optDouble("locationLat").takeIf { it.isFinite() },
                    locationLng = if (obj.isNull("locationLng")) null else obj.optDouble("locationLng").takeIf { it.isFinite() },
                    locationRadiusMeters = obj.optDouble("locationRadiusMeters", 150.0)
                        .takeIf { it.isFinite() && it > 0.0 }?.toFloat() ?: 150f,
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
    val statusMessage: String = "Found on LAN"
)
