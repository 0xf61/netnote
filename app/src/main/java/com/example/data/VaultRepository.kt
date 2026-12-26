package com.example.data

import android.content.Context
import com.example.crypto.VaultCryptoManager
import com.example.data.local.DeviceEntity
import com.example.data.local.EncryptedItemEntity
import com.example.data.local.SpaceEntity
import com.example.data.local.SpaceHierarchyDao
import com.example.data.local.SpaceMemberEntity
import com.example.data.local.UserEntity
import com.example.data.local.VaultDao
import com.example.data.local.VaultPreferences
import com.example.model.DeviceInfo
import com.example.model.PERSONAL_SPACE_ID
import com.example.model.SpaceMemberInfo
import com.example.model.SpaceRole
import com.example.model.SpaceSummary
import com.example.model.SyncBlobDto
import com.example.model.VaultItem
import com.example.model.VaultItemType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class VaultRepository(
    private val context: Context,
    private val dao: VaultDao,
    private val spaceDao: SpaceHierarchyDao,
    val crypto: VaultCryptoManager,
    val preferences: VaultPreferences,
    private val onWidgetRefreshRequested: () -> Unit = {}
) {
    private val unlockEpoch = MutableStateFlow(0)
    private val unlockedSpaceKeys = ConcurrentHashMap<String, ByteArray>()
    private val decryptCache = ConcurrentHashMap<String, Pair<String, VaultItem>>()

    fun clearDecryptCache() {
        decryptCache.clear()
    }

    private fun decryptEntityCached(entity: EncryptedItemEntity): VaultItem? {
        val cached = decryptCache[entity.id]
        if (cached != null &&
            cached.first == entity.contentHash &&
            cached.second.spaceId == entity.spaceId &&
            cached.second.keyVersion == entity.keyVersion
        ) {
            return cached.second
        }
        val plainJson = decryptForSpace(entity.spaceId, entity.encryptedPayload) ?: return null
        val item = VaultItem.fromPayloadJson(plainJson)?.copy(
            spaceId = entity.spaceId,
            keyVersion = entity.keyVersion
        ) ?: return null
        if (entity.contentHash.isNotEmpty()) {
            decryptCache[entity.id] = entity.contentHash to item
        }
        return item
    }

    @Volatile
    private var activeUserId: String = ""
    @Volatile
    private var activeDeviceId: String = ""

    fun getCurrentUserId(): String = activeUserId
    fun getCurrentDeviceId(): String = activeDeviceId

    /**
     * Reactive stream of decrypted active items across Personal Space and all unlocked Team Spaces.
     */
    val activeItemsFlow: Flow<List<VaultItem>> = combine(
        dao.observeActiveEncryptedItems(),
        spaceDao.observeActiveMembers(),
        unlockEpoch
    ) { entities, _, _ ->
        if (!crypto.isUnlocked()) {
            clearDecryptCache()
            emptyList()
        } else {
            val activeIds = HashSet<String>(entities.size * 2)
            val decryptedItems = entities.mapNotNull { entity ->
                activeIds.add(entity.id)
                decryptEntityCached(entity)
            }.sortedWith(
                compareByDescending<VaultItem> { it.isPinned }
                    .thenByDescending { it.updatedAt }
            )
            decryptCache.keys.retainAll(activeIds)
            decryptedItems
        }
    }.flowOn(Dispatchers.Default)

    /**
     * Reactive stream of Spaces (Personal + encrypted corporate/team Spaces).
     */
    val spacesFlow: Flow<List<SpaceSummary>> = combine(
        spaceDao.observeSpaces(),
        spaceDao.observeActiveMembers(),
        unlockEpoch
    ) { spaceEntities, allMembers, _ ->
        val personal = SpaceSummary(
            spaceId = PERSONAL_SPACE_ID,
            name = "Personal",
            ownerId = activeUserId,
            keyVersion = 1,
            isPersonal = true,
            memberCount = 1,
            keyFingerprint = crypto.getVaultFingerprint().take(8),
            hasUnlockedKey = crypto.isUnlocked()
        )
        val teamSpaces = spaceEntities.map { space ->
            val keyBytes = unlockedSpaceKeys[space.spaceId]
            val decryptedName = if (keyBytes != null) {
                crypto.decryptWithKeyBytes(keyBytes, space.nameEncrypted) ?: "Locked Space"
            } else {
                "Locked Space"
            }
            val membersCount = allMembers.count { it.spaceId == space.spaceId && !it.isRevoked }
            SpaceSummary(
                spaceId = space.spaceId,
                name = decryptedName,
                ownerId = space.ownerId,
                keyVersion = space.keyVersion,
                isPersonal = false,
                memberCount = membersCount.coerceAtLeast(1),
                keyFingerprint = if (keyBytes != null) crypto.computeFingerprint(keyBytes).take(8) else "LOCKED",
                hasUnlockedKey = keyBytes != null
            )
        }
        listOf(personal) + teamSpaces
    }.flowOn(Dispatchers.Default)

    /**
     * Reactive stream of decrypted ACL metadata (members & wrapped keys) across all Spaces.
     */
    val spaceMembersFlow: Flow<List<SpaceMemberInfo>> = combine(
        spaceDao.observeActiveMembers(),
        spaceDao.observeUsers(),
        unlockEpoch
    ) { members, users, _ ->
        val userMap = users.associateBy { it.userId }
        members.map { m ->
            val u = userMap[m.userId]
            val pubFp = u?.publicKey?.let {
                runCatching {
                    crypto.computeFingerprint(android.util.Base64.decode(it, android.util.Base64.NO_WRAP)).take(8)
                }.getOrDefault("----")
            } ?: "----"
            SpaceMemberInfo(
                spaceId = m.spaceId,
                userId = m.userId,
                email = u?.email ?: m.userId,
                role = runCatching { SpaceRole.valueOf(m.role) }.getOrDefault(SpaceRole.EDITOR),
                keyVersion = m.keyVersion,
                publicKeyFingerprint = pubFp,
                encryptedKeyPreview = m.encryptedSpaceKey.take(14) + "…",
                joinedAt = m.joinedAt,
                isRevoked = m.isRevoked
            )
        }
    }.flowOn(Dispatchers.Default)

    /**
     * Reactive stream of authorized devices linked to the user's Root Identity.
     */
    val devicesFlow: Flow<List<DeviceInfo>> = spaceDao.observeActiveDevices().combine(unlockEpoch) { devices, _ ->
        devices.map { d ->
            DeviceInfo(
                deviceId = d.deviceId,
                userId = d.userId,
                deviceName = d.deviceName,
                lastSeenAt = d.lastSeenAt,
                isCurrentDevice = d.deviceId == activeDeviceId,
                isActive = d.isActive
            )
        }
    }.flowOn(Dispatchers.Default)

    fun notifyKeyUpdated() {
        unlockEpoch.value = unlockEpoch.value + 1
    }

    /**
     * Ensures the user has a Root Identity RSA-2048 Key Pair sealed with their Master Key,
     * registers this Android device in `devices`, and unlocks all joined `Space_Key`s.
     */
    suspend fun ensureRootIdentityAndUnlockSpaces() = withContext(Dispatchers.Default) {
        if (!crypto.isUnlocked()) return@withContext
        val settings = preferences.getCurrentSettings()
        val deviceId = preferences.ensureDeviceId()
        activeDeviceId = deviceId

        val existingPub = settings.rootPublicKey
        val existingEncPriv = settings.encryptedRootPrivateKey
        val restored = if (!existingPub.isNullOrBlank() && !existingEncPriv.isNullOrBlank()) {
            crypto.restoreRootIdentity(existingPub, existingEncPriv)
        } else {
            false
        }

        val userId = if (restored && settings.userId.isNotBlank()) {
            settings.userId
        } else {
            val (pubB64, encPrivBlob) = crypto.generateAndActivateRootIdentity()
            val newUserId = settings.userId.ifBlank { "usr_" + UUID.randomUUID().toString().take(8) }
            preferences.saveRootIdentity(newUserId, settings.userEmail, pubB64, encPrivBlob)
            newUserId
        }
        activeUserId = userId

        // Upsert current user (`users` table) & current device (`devices` table)
        spaceDao.upsertUser(
            UserEntity(
                userId = userId,
                email = settings.userEmail,
                publicKey = crypto.getRootPublicKeyBase64(),
                createdAt = System.currentTimeMillis()
            )
        )
        spaceDao.upsertDevice(
            DeviceEntity(
                deviceId = deviceId,
                userId = userId,
                deviceName = settings.deviceAlias,
                lastSeenAt = System.currentTimeMillis(),
                isActive = true
            )
        )

        // Unwrap every Space_Key assigned to this user using our Root Private Key
        unlockAllSpacesForCurrentUser()
        notifyKeyUpdated()
    }

    private suspend fun unlockAllSpacesForCurrentUser() {
        unlockedSpaceKeys.clear()
        clearDecryptCache()
        val allSpaces = spaceDao.getAllSpaces()
        for (space in allSpaces) {
            val myMembership = spaceDao.getMembership(space.spaceId, activeUserId)
            if (myMembership != null && !myMembership.isRevoked) {
                val unwrapped = crypto.unwrapSpaceKeyForActiveUser(myMembership.encryptedSpaceKey)
                if (unwrapped != null && unwrapped.size == 32) {
                    unlockedSpaceKeys[space.spaceId] = unwrapped
                }
            }
        }
    }

    /**
     * Creates a new Zero-Knowledge encrypted Space.
     * Generates a fresh 256-bit `Space_Key`, encrypts the Space name (`nameEncrypted`),
     * and wraps `Space_Key` with the owner's Root Public Key into `space_members`.
     */
    suspend fun createSpace(rawName: String): SpaceSummary = withContext(Dispatchers.Default) {
        require(crypto.isUnlocked() && crypto.hasRootIdentity()) { "Root identity key is not ready" }
        val cleanName = rawName.trim().ifBlank { "New Team Space" }
        val spaceId = "spc_" + UUID.randomUUID().toString().take(8)
        val spaceKey = crypto.generateSpaceKeyBytes()
        val nameEncrypted = crypto.encryptWithKeyBytes(spaceKey, cleanName)
        val wrappedForOwner = crypto.wrapSpaceKeyForPublicKey(spaceKey, crypto.getRootPublicKeyBase64())
        val now = System.currentTimeMillis()

        spaceDao.upsertSpace(
            SpaceEntity(
                spaceId = spaceId,
                nameEncrypted = nameEncrypted,
                ownerId = activeUserId,
                keyVersion = 1,
                updatedAt = now
            )
        )
        spaceDao.upsertMember(
            SpaceMemberEntity(
                spaceId = spaceId,
                userId = activeUserId,
                role = SpaceRole.ADMIN.name,
                encryptedSpaceKey = wrappedForOwner,
                keyVersion = 1,
                joinedAt = now,
                isRevoked = false
            )
        )
        unlockedSpaceKeys[spaceId] = spaceKey
        notifyKeyUpdated()

        SpaceSummary(
            spaceId = spaceId,
            name = cleanName,
            ownerId = activeUserId,
            keyVersion = 1,
            isPersonal = false,
            memberCount = 1,
            keyFingerprint = crypto.computeFingerprint(spaceKey).take(8),
            hasUnlockedKey = true
        )
    }

    /**
     * Invites a team member to a Space using REAL asymmetric RSA-OAEP-SHA256 key wrapping.
     * If `recipientPublicKeyB64` is blank, generates a new ephemeral keypair for local demo/testing
     * so the user can test ACL & Key Rotation end-to-end immediately.
     */
    suspend fun inviteMemberToSpace(
        spaceId: String,
        memberEmail: String,
        recipientPublicKeyB64: String,
        role: SpaceRole
    ): SpaceMemberInfo = withContext(Dispatchers.Default) {
        val space = spaceDao.getSpaceById(spaceId) ?: error("Space not found")
        val spaceKey = unlockedSpaceKeys[spaceId] ?: error("Space key is locked")

        val pubKeyToUse = recipientPublicKeyB64.trim().ifBlank {
            crypto.generateEphemeralMemberPublicKeyPair().first
        }
        val wrappedSpaceKey = crypto.wrapSpaceKeyForPublicKey(spaceKey, pubKeyToUse)
        val cleanEmail = memberEmail.trim().ifBlank { "team@netnot.local" }
        val newUserId = "usr_" + crypto.sha256Hex(cleanEmail + pubKeyToUse.take(16)).take(8)
        val now = System.currentTimeMillis()

        spaceDao.upsertUser(
            UserEntity(
                userId = newUserId,
                email = cleanEmail,
                publicKey = pubKeyToUse,
                createdAt = now
            )
        )
        spaceDao.upsertMember(
            SpaceMemberEntity(
                spaceId = spaceId,
                userId = newUserId,
                role = role.name,
                encryptedSpaceKey = wrappedSpaceKey,
                keyVersion = space.keyVersion,
                joinedAt = now,
                isRevoked = false
            )
        )
        notifyKeyUpdated()

        val fp = crypto.computeFingerprint(android.util.Base64.decode(pubKeyToUse, android.util.Base64.NO_WRAP)).take(8)
        SpaceMemberInfo(
            spaceId = spaceId,
            userId = newUserId,
            email = cleanEmail,
            role = role,
            keyVersion = space.keyVersion,
            publicKeyFingerprint = fp,
            encryptedKeyPreview = wrappedSpaceKey.take(14) + "…",
            joinedAt = now,
            isRevoked = false
        )
    }

    /**
     * Zero-Knowledge Access Revocation & Key Rotation:
     * 1. Marks the departing member `isRevoked = 1`.
     * 2. Generates a brand-new 256-bit `Space_Key` (`keyVersion + 1`).
     * 3. Decrypts the Space name + every item in the Space using the old key and re-encrypts
     *    everything with the new key.
     * 4. Asymmetrically re-wraps the new `Space_Key` ONLY for the remaining active members!
     * Returns pair(newKeyVersion, reEncryptedItemsCount).
     */
    suspend fun revokeMemberAndRotateSpaceKey(spaceId: String, targetUserId: String): Pair<Int, Int> =
        withContext(Dispatchers.Default) {
            require(spaceId != PERSONAL_SPACE_ID) { "Cannot remove members from Personal space" }
            val space = spaceDao.getSpaceById(spaceId) ?: error("Space not found")
            val oldKey = unlockedSpaceKeys[spaceId] ?: error("Space key is locked")

            val newVersion = space.keyVersion + 1
            val newKey = crypto.generateSpaceKeyBytes()
            val plainSpaceName = crypto.decryptWithKeyBytes(oldKey, space.nameEncrypted) ?: "Team Space"
            val newNameEncrypted = crypto.encryptWithKeyBytes(newKey, plainSpaceName)

            // 1. Revoke target user
            spaceDao.revokeMember(spaceId, targetUserId)

            // 2. Re-encrypt all items in this Space under the new Space_Key
            val spaceEntities = dao.getAllItemsBySpace(spaceId)
            val reEncryptedItems = spaceEntities.mapNotNull { entity ->
                val plainJson = crypto.decryptWithKeyBytes(oldKey, entity.encryptedPayload) ?: return@mapNotNull null
                val parsed = VaultItem.fromPayloadJson(plainJson) ?: return@mapNotNull null
                val updatedPayload = parsed.copy(keyVersion = newVersion).toPayloadJson()
                val newEnc = crypto.encryptWithKeyBytes(newKey, updatedPayload)
                EncryptedItemEntity(
                    id = entity.id,
                    spaceId = spaceId,
                    keyVersion = newVersion,
                    itemType = entity.itemType,
                    encryptedPayload = newEnc,
                    contentHash = crypto.sha256Hex(newEnc),
                    updatedAt = entity.updatedAt,
                    isDeleted = entity.isDeleted
                )
            }
            if (reEncryptedItems.isNotEmpty()) {
                dao.upsertAll(reEncryptedItems)
            }

            // 3. Persist updated Space metadata
            spaceDao.upsertSpace(
                space.copy(
                    nameEncrypted = newNameEncrypted,
                    keyVersion = newVersion,
                    updatedAt = System.currentTimeMillis()
                )
            )

            // 4. Re-wrap the new Space_Key ONLY for remaining non-revoked members
            val remainingMembers = spaceDao.getActiveMembersForSpace(spaceId)
                .filter { it.userId != targetUserId }
            val reWrappedMembers = remainingMembers.mapNotNull { member ->
                val user = spaceDao.getUserById(member.userId) ?: return@mapNotNull null
                val wrappedNew = crypto.wrapSpaceKeyForPublicKey(newKey, user.publicKey)
                member.copy(
                    encryptedSpaceKey = wrappedNew,
                    keyVersion = newVersion
                )
            }
            if (reWrappedMembers.isNotEmpty()) {
                spaceDao.upsertMembers(reWrappedMembers)
            }

            unlockedSpaceKeys[spaceId] = newKey
            clearDecryptCache()
            notifyKeyUpdated()
            refreshWidgetCache()
            newVersion to reEncryptedItems.size
        }

    // --- Multi-Device Linking (PIN-Sealed Root Identity Bundle) ---

    suspend fun generateDeviceLinkingToken(pin: String): String = withContext(Dispatchers.Default) {
        val settings = preferences.getCurrentSettings()
        val unsealedPhrase = settings.sealedRecoveryPhrase?.let { crypto.unsealPhraseFromDeviceStorage(it) }
            ?: error("Recovery phrase not found")
        val bundle = JSONObject().apply {
            put("phrase", unsealedPhrase)
            put("userId", activeUserId)
            put("email", settings.userEmail)
            put("rootPublicKey", settings.rootPublicKey ?: "")
            put("encryptedRootPrivateKey", settings.encryptedRootPrivateKey ?: "")
        }.toString()
        crypto.sealPairingBundle(bundle, pin)
    }

    suspend fun revokeDevice(deviceId: String) {
        if (deviceId != activeDeviceId) {
            spaceDao.revokeDevice(deviceId)
            notifyKeyUpdated()
        }
    }

    suspend fun saveItem(item: VaultItem): VaultItem = withContext(Dispatchers.Default) {
        val now = System.currentTimeMillis()
        val targetSpaceId = item.spaceId.ifBlank { PERSONAL_SPACE_ID }
        val spaceKeyVersion = if (targetSpaceId == PERSONAL_SPACE_ID) {
            1
        } else {
            spaceDao.getSpaceById(targetSpaceId)?.keyVersion ?: 1
        }
        val updated = item.copy(
            spaceId = targetSpaceId,
            keyVersion = spaceKeyVersion,
            updatedAt = now
        )
        val json = updated.toPayloadJson()
        val encrypted = encryptForSpace(targetSpaceId, json)
        val hash = crypto.sha256Hex(encrypted)
        dao.upsert(
            EncryptedItemEntity(
                id = updated.id,
                spaceId = targetSpaceId,
                keyVersion = spaceKeyVersion,
                itemType = updated.type.name,
                encryptedPayload = encrypted,
                contentHash = hash,
                updatedAt = updated.updatedAt,
                isDeleted = updated.isDeleted
            )
        )
        refreshWidgetCache()
        updated
    }

    private fun encryptForSpace(spaceId: String, plaintext: String): String {
        return if (spaceId == PERSONAL_SPACE_ID) {
            crypto.encryptPayload(plaintext)
        } else {
            val spaceKey = unlockedSpaceKeys[spaceId]
                ?: error("This Space's key is not unlocked on your device")
            crypto.encryptWithKeyBytes(spaceKey, plaintext)
        }
    }

    private fun decryptForSpace(spaceId: String, encodedBlob: String): String? {
        return if (spaceId == PERSONAL_SPACE_ID) {
            crypto.decryptPayload(encodedBlob)
        } else {
            val spaceKey = unlockedSpaceKeys[spaceId] ?: return null
            crypto.decryptWithKeyBytes(spaceKey, encodedBlob)
        }
    }

    suspend fun softDeleteItem(item: VaultItem) {
        saveItem(item.copy(isDeleted = true))
    }

    suspend fun togglePin(item: VaultItem) {
        saveItem(item.copy(isPinned = !item.isPinned))
    }

    suspend fun toggleTaskCompleted(item: VaultItem) {
        saveItem(item.copy(isCompleted = !item.isCompleted))
    }

    suspend fun getAllActiveItemsSnapshot(): List<VaultItem> = withContext(Dispatchers.Default) {
        if (!crypto.isUnlocked()) {
            clearDecryptCache()
            return@withContext emptyList()
        }
        val activeEntities = dao.getAllEncryptedItemsForSync().filter { !it.isDeleted }
        val activeIds = HashSet<String>(activeEntities.size * 2)
        val items = activeEntities
            .mapNotNull { entity ->
                activeIds.add(entity.id)
                decryptEntityCached(entity)
            }
            .filter { !it.isDeleted }
            .sortedWith(compareByDescending<VaultItem> { it.isPinned }.thenByDescending { it.updatedAt })
        decryptCache.keys.retainAll(activeIds)
        items
    }

    suspend fun toggleTaskCompletedById(itemId: String): Boolean = withContext(Dispatchers.Default) {
        if (!crypto.isUnlocked()) return@withContext false
        val entity = dao.getById(itemId) ?: return@withContext false
        if (entity.isDeleted) return@withContext false
        val plainJson = decryptForSpace(entity.spaceId, entity.encryptedPayload) ?: return@withContext false
        val parsed = VaultItem.fromPayloadJson(plainJson)?.copy(
            spaceId = entity.spaceId,
            keyVersion = entity.keyVersion
        ) ?: return@withContext false
        saveItem(parsed.copy(isCompleted = !parsed.isCompleted))
        true
    }

    suspend fun switchRecoveryPhrase(newPhrase: String, reEncryptExisting: Boolean): Int =
        withContext(Dispatchers.Default) {
            val existingPersonal = if (reEncryptExisting && crypto.isUnlocked()) {
                dao.getAllItemsBySpace(PERSONAL_SPACE_ID).mapNotNull { entity ->
                    crypto.decryptPayload(entity.encryptedPayload)?.let { VaultItem.fromPayloadJson(it) }
                }
            } else {
                emptyList()
            }

            crypto.unlockWithRecoveryPhrase(newPhrase)
            clearDecryptCache()
            val sealed = crypto.sealPhraseForDeviceStorage(newPhrase)
            preferences.saveSealedPhrase(sealed, confirmed = true)

            if (reEncryptExisting && existingPersonal.isNotEmpty()) {
                val reEncrypted = existingPersonal.map { item ->
                    val enc = crypto.encryptPayload(item.toPayloadJson())
                    EncryptedItemEntity(
                        id = item.id,
                        spaceId = PERSONAL_SPACE_ID,
                        keyVersion = 1,
                        itemType = item.type.name,
                        encryptedPayload = enc,
                        contentHash = crypto.sha256Hex(enc),
                        updatedAt = item.updatedAt,
                        isDeleted = item.isDeleted
                    )
                }
                dao.upsertAll(reEncrypted)
            }
            ensureRootIdentityAndUnlockSpaces()
            refreshWidgetCache()
            existingPersonal.size
        }

    suspend fun exportEncryptedBlobs(sinceMillis: Long = 0L): List<SyncBlobDto> = withContext(Dispatchers.Default) {
        val entities = if (sinceMillis > 0L) {
            dao.getItemsUpdatedSince(sinceMillis)
        } else {
            dao.getAllEncryptedItemsForSync()
        }
        entities.map { entity ->
            SyncBlobDto(
                id = entity.id,
                spaceId = entity.spaceId,
                keyVersion = entity.keyVersion,
                itemType = entity.itemType,
                encryptedPayload = entity.encryptedPayload,
                contentHash = entity.contentHash,
                updatedAt = entity.updatedAt,
                isDeleted = entity.isDeleted
            )
        }
    }

    suspend fun mergeRemoteBlobs(remoteBlobs: List<SyncBlobDto>): Int = withContext(Dispatchers.Default) {
        if (!crypto.isUnlocked() || remoteBlobs.isEmpty()) return@withContext 0
        val localById = remoteBlobs
            .map { it.id }
            .distinct()
            .chunked(500)
            .flatMap { chunk -> dao.getByIds(chunk) }
            .associateBy { it.id }
        val pendingById = LinkedHashMap<String, EncryptedItemEntity>()
        for (blob in remoteBlobs) {
            val current = pendingById[blob.id] ?: localById[blob.id]
            if (current != null && blob.updatedAt <= current.updatedAt && blob.keyVersion <= current.keyVersion) {
                continue
            }
            val decrypted = decryptForSpace(blob.spaceId, blob.encryptedPayload) ?: continue
            val parsed = VaultItem.fromPayloadJson(decrypted) ?: continue
            if (parsed.id != blob.id || parsed.spaceId != blob.spaceId || parsed.updatedAt != blob.updatedAt) {
                continue
            }
            pendingById[blob.id] = EncryptedItemEntity(
                id = blob.id,
                spaceId = blob.spaceId,
                keyVersion = blob.keyVersion,
                itemType = parsed.type.name,
                encryptedPayload = blob.encryptedPayload,
                contentHash = crypto.sha256Hex(blob.encryptedPayload),
                updatedAt = blob.updatedAt,
                isDeleted = blob.isDeleted || parsed.isDeleted
            )
        }
        if (pendingById.isNotEmpty()) {
            dao.upsertAll(pendingById.values.toList())
            preferences.setLastSyncTimestamp(System.currentTimeMillis())
            refreshWidgetCache()
        }
        pendingById.size
    }

    suspend fun refreshWidgetCache() = withContext(Dispatchers.Default) {
        val prefs = preferences.getCurrentSettings()
        val decrypted = getAllActiveItemsSnapshot()

        val upcomingPool = decrypted
            .filter { it.dueDateMillis != null || it.isTaskNote }
            .sortedWith(
                compareBy<VaultItem> { it.isCompleted }
                    .thenBy { it.dueDateMillis ?: Long.MAX_VALUE }
                    .thenByDescending { it.updatedAt }
            )

        val widgetItems = if (upcomingPool.isNotEmpty()) {
            upcomingPool.take(4)
        } else {
            decrypted.take(4)
        }

        val pendingTasksCount = decrypted.count { it.isTaskNote && !it.isCompleted }
        val totalNotesCount = decrypted.size
        val previewArray = JSONArray()
        widgetItems.forEach { item ->
            previewArray.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("type", item.type.name)
                    put("title", if (prefs.widgetPrivacyMask) "••• ENCRYPTED ITEM •••" else item.title.ifBlank { "Untitled" })
                    put("completed", item.isCompleted)
                    put("isTask", item.isTaskNote)
                    put("dueDateMillis", item.dueDateMillis ?: -1L)
                    put("priority", item.priority.name)
                }
            )
        }

        val widgetPrefs = context.getSharedPreferences("netnot_widget_cache", Context.MODE_PRIVATE)
        widgetPrefs.edit()
            .putInt("pending_tasks", pendingTasksCount)
            .putInt("total_notes", totalNotesCount)
            .putBoolean("privacy_mask", prefs.widgetPrivacyMask)
            .putString("fingerprint", crypto.getVaultFingerprint().ifEmpty { "LOCKED" })
            .putString("items_json", previewArray.toString())
            .apply()

        onWidgetRefreshRequested()
    }
}
