package com.example.ui

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CalendarContract
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.ExtractedActionItem
import com.example.ai.LocalAiAnalysis
import com.example.ai.LocalAiEngine
import com.example.ai.LocalAiModelManager
import com.example.ai.LocalAiModelRuntime
import com.example.ai.LocalVlmRuntime
import com.example.ai.RemoteVisionAiClient
import com.example.ai.StructuredAiPipeline
import com.example.audio.AudioPlaybackState
import com.example.audio.VoiceCaptureManager
import com.example.audio.VoiceRecordingState
import com.example.crypto.RecoveryWordlist
import com.example.crypto.VaultCryptoManager
import com.example.data.BackupImportResult
import com.example.data.VaultBackupManager
import com.example.data.VaultRepository
import com.example.data.local.NetNotDatabase
import com.example.data.local.NetNotSettings
import com.example.data.local.RemoteAiConfig
import com.example.data.local.VaultPreferences
import com.example.model.AppThemeMode
import com.example.model.CalendarVisibility
import com.example.model.DeviceInfo
import com.example.model.EssentialKeyAction
import com.example.model.PERSONAL_SPACE_ID
import com.example.model.SpaceMemberInfo
import com.example.model.SpaceRole
import com.example.model.SpaceSummary
import com.example.model.VaultItem
import com.example.model.VaultItemType
import com.example.sync.P2pLanSyncManager
import com.example.sync.P2pSyncState
import com.example.widget.NetNotWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Calendar

enum class MainDestination(val label: String) {
    NOTES("NOTLAR"),
    ASK("NOTLARINA SOR"),
    CALENDAR("TAKVİM"),
    SYNC("P2P & AĞ"),
    VAULT("KASA")
}

enum class FeedFilter(val label: String) {
    ALL("Tümü"),
    NOTES("Not"),
    TASKS("#task")
}

enum class ItemDetailMode {
    NOTE_DETAIL,
    TASK_DETAIL,
    EDITOR
}

data class NetNotUiState(
    val isLoadingVault: Boolean = true,
    val needsOnboarding: Boolean = false,
    val recoveryPhrase: String = "",
    val vaultFingerprint: String = "",
    val rootPublicKeyB64: String = "",
    val rootPublicKeyFingerprint: String = "",
    val activeUserId: String = "",
    val settings: NetNotSettings = NetNotSettings(),
    val activeDestination: MainDestination = MainDestination.NOTES,
    val activeSpaceId: String = PERSONAL_SPACE_ID,
    val spaces: List<SpaceSummary> = emptyList(),
    val spaceMembers: List<SpaceMemberInfo> = emptyList(),
    val devices: List<DeviceInfo> = emptyList(),
    val feedFilter: FeedFilter = FeedFilter.ALL,
    val selectedTag: String? = null,
    val searchQuery: String = "",
    val allItems: List<VaultItem> = emptyList(),
    val spaceScopedItems: List<VaultItem> = emptyList(),
    val filteredItems: List<VaultItem> = emptyList(),
    val availableTags: List<String> = emptyList(),
    val availableSources: List<String> = emptyList(),
    val selectedCalendarDayMillis: Long = startOfDayMillis(System.currentTimeMillis()),
    val showSpaceManagerSheet: Boolean = false,
    val editingItem: VaultItem? = null,
    val detailMode: ItemDetailMode = ItemDetailMode.NOTE_DETAIL,
    val editorStartInPreview: Boolean = false,
    val showVoiceCaptureSheet: Boolean = false,
    val showScreenshotAnnotator: Boolean = false,
    val annotatorSourceImageFile: String? = null,
    val isCalibratingEssentialKey: Boolean = false,
    val lastPairingPin: String? = null,
    val lastPairingToken: String? = null,
    val canUndoDelete: Boolean = false,
    val snackbarMessage: String? = null
)

fun startOfDayMillis(epochMs: Long): Long {
    val cal = Calendar.getInstance().apply {
        timeInMillis = epochMs
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    return cal.timeInMillis
}

class NetNotViewModel(application: Application) : AndroidViewModel(application) {

    private val crypto = VaultCryptoManager()
    private val preferences = VaultPreferences(application)
    private val database = NetNotDatabase.getInstance(application)

    val repository = VaultRepository(
        context = application,
        dao = database.vaultDao(),
        spaceDao = database.spaceHierarchyDao(),
        crypto = crypto,
        preferences = preferences,
        onWidgetRefreshRequested = { NetNotWidgetProvider.requestUpdateAll(application) }
    )

    val voiceManager = VoiceCaptureManager(application, viewModelScope)
    val syncManager = P2pLanSyncManager(application, repository, viewModelScope)
    val localAiModelManager = LocalAiModelManager(application, viewModelScope)

    val voiceRecordingState: StateFlow<VoiceRecordingState> = voiceManager.recordingState
    val audioPlaybackState: StateFlow<AudioPlaybackState> = voiceManager.playbackState
    val syncState: StateFlow<P2pSyncState> = syncManager.state
    val localAiModels: StateFlow<List<LocalAiModelRuntime>> = localAiModelManager.models

    private val _isLoadingVault = MutableStateFlow(true)
    private val _needsOnboarding = MutableStateFlow(false)
    private val _recoveryPhrase = MutableStateFlow("")
    private val _vaultFingerprint = MutableStateFlow("")
    private val _activeDestination = MutableStateFlow(MainDestination.NOTES)
    private val _activeSpaceId = MutableStateFlow(PERSONAL_SPACE_ID)
    private val _feedFilter = MutableStateFlow(FeedFilter.ALL)
    private val _selectedTag = MutableStateFlow<String?>(null)
    private val _searchQuery = MutableStateFlow("")
    private val _selectedCalendarDay = MutableStateFlow(startOfDayMillis(System.currentTimeMillis()))
    private val _showSpaceManagerSheet = MutableStateFlow(false)
    private val _editingItem = MutableStateFlow<VaultItem?>(null)
    private val _detailMode = MutableStateFlow(ItemDetailMode.NOTE_DETAIL)
    private val _editorStartInPreview = MutableStateFlow(false)
    private val _showVoiceSheet = MutableStateFlow(false)
    private val _showScreenshotAnnotator = MutableStateFlow(false)
    private val _annotatorSourceImageFile = MutableStateFlow<String?>(null)
    private val _isCalibratingKey = MutableStateFlow(false)
    private val _lastPairingPin = MutableStateFlow<String?>(null)
    private val _lastPairingToken = MutableStateFlow<String?>(null)
    private val _lastDeletedItems = MutableStateFlow<List<VaultItem>>(emptyList())
    private val _snackbarMessage = MutableStateFlow<String?>(null)

    private var hardwareHoldRecordingActive = false

    private val settingsFlow = preferences.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = NetNotSettings()
    )

    private val activeItemsFlow = repository.activeItemsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    private val hierarchyFlow = combine(
        repository.spacesFlow,
        repository.spaceMembersFlow,
        repository.devicesFlow,
        _activeSpaceId,
        _showSpaceManagerSheet
    ) { spaces, members, devices, activeSpace, showSheet ->
        HierarchyBundle(spaces, members, devices, activeSpace, showSheet)
    }

    private val filterGroupFlow = combine(
        _feedFilter,
        _selectedTag,
        _searchQuery,
        _selectedCalendarDay,
        _activeDestination
    ) { filter, tag, query, calDay, dest ->
        FilterBundle(filter, tag, query, calDay, dest)
    }

    private val modalGroupFlow = combine(
        _editingItem,
        _showVoiceSheet,
        _isCalibratingKey,
        _snackbarMessage,
        _needsOnboarding
    ) { editing, voice, calibrating, snack, onboarding ->
        ModalBundle(editing, voice, calibrating, snack, onboarding)
    }

    private val pairingFlow = combine(
        _lastPairingPin,
        _lastPairingToken,
        combine(_editorStartInPreview, _detailMode) { prev, mode -> prev to mode },
        _lastDeletedItems,
        combine(_showScreenshotAnnotator, _annotatorSourceImageFile) { s, f -> s to f }
    ) { pin, token, editorMeta, deleted, annot ->
        PairingExtraBundle(
            pin = pin,
            token = token,
            editorStartInPreview = editorMeta.first,
            detailMode = editorMeta.second,
            canUndoDelete = deleted.isNotEmpty(),
            showScreenshotAnnotator = annot.first,
            annotatorSourceImageFile = annot.second
        )
    }

    val uiState: StateFlow<NetNotUiState> = combine(
        combine(_isLoadingVault, _recoveryPhrase, _vaultFingerprint, settingsFlow) { loading, phrase, fp, s ->
            CoreBundle(loading, phrase, fp, s)
        },
        activeItemsFlow,
        hierarchyFlow,
        filterGroupFlow,
        combine(modalGroupFlow, pairingFlow) { m, p -> m to p }
    ) { core, items, hierarchy, filters, modalPair ->
        val modals = modalPair.first
        val pairing = modalPair.second

        val spaceScoped = items.filter { it.spaceId == hierarchy.activeSpaceId }
        val typeFiltered = when (filters.filter) {
            FeedFilter.ALL -> spaceScoped
            FeedFilter.NOTES -> spaceScoped.filter { !it.isTaskNote || it.hasImageAttachment }
            FeedFilter.TASKS -> spaceScoped.filter { it.isTaskNote }
        }
        val tagFiltered = if (filters.tag != null) {
            typeFiltered.filter { item ->
                item.tags.any { it.equals(filters.tag, ignoreCase = true) } ||
                    item.sourceAppName?.equals(filters.tag, ignoreCase = true) == true
            }
        } else {
            typeFiltered
        }
        val searched = if (filters.query.isNotBlank()) {
            LocalAiEngine.semanticSearch(filters.query, tagFiltered)
        } else {
            tagFiltered
        }
        val allTags = spaceScoped.flatMap { it.tags }
            .groupingBy { it.lowercase() }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key }
            .take(12)
        val allSources = spaceScoped
            .mapNotNull { it.sourceAppName?.trim()?.takeIf { s -> s.isNotBlank() } }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key }
            .take(8)

        val liveEditingItem = modals.editingItem?.let { cur ->
            items.firstOrNull { it.id == cur.id } ?: cur
        }

        NetNotUiState(
            isLoadingVault = core.loading,
            needsOnboarding = modals.needsOnboarding,
            recoveryPhrase = core.phrase,
            vaultFingerprint = core.fp,
            rootPublicKeyB64 = crypto.getRootPublicKeyBase64(),
            rootPublicKeyFingerprint = crypto.getRootPublicKeyFingerprint(),
            activeUserId = repository.getCurrentUserId(),
            settings = core.settings,
            activeDestination = filters.destination,
            activeSpaceId = hierarchy.activeSpaceId,
            spaces = hierarchy.spaces,
            spaceMembers = hierarchy.members,
            devices = hierarchy.devices,
            feedFilter = filters.filter,
            selectedTag = filters.tag,
            searchQuery = filters.query,
            allItems = items,
            spaceScopedItems = spaceScoped,
            filteredItems = searched,
            availableTags = allTags,
            availableSources = allSources,
            selectedCalendarDayMillis = filters.calendarDay,
            showSpaceManagerSheet = hierarchy.showSpaceManagerSheet,
            editingItem = liveEditingItem,
            detailMode = pairing.detailMode,
            editorStartInPreview = pairing.editorStartInPreview,
            showVoiceCaptureSheet = modals.showVoiceSheet,
            showScreenshotAnnotator = pairing.showScreenshotAnnotator,
            annotatorSourceImageFile = pairing.annotatorSourceImageFile,
            isCalibratingEssentialKey = modals.isCalibratingKey,
            lastPairingPin = pairing.pin,
            lastPairingToken = pairing.token,
            canUndoDelete = pairing.canUndoDelete,
            snackbarMessage = modals.snackbarMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = NetNotUiState()
    )

    init {
        initializeVault()
    }

    private fun initializeVault() {
        viewModelScope.launch(Dispatchers.Default) {
            val settings = preferences.getCurrentSettings()
            val sealed = settings.sealedRecoveryPhrase
            if (sealed != null) {
                val unsealed = crypto.unsealPhraseFromDeviceStorage(sealed)
                if (unsealed != null && RecoveryWordlist.isValidPhrase(unsealed)) {
                    val fp = crypto.unlockWithRecoveryPhrase(unsealed)
                    _recoveryPhrase.value = unsealed
                    _vaultFingerprint.value = fp
                    _needsOnboarding.value = !settings.vaultBackupConfirmed
                    repository.ensureRootIdentityAndUnlockSpaces()
                    repository.refreshWidgetCache()
                    _isLoadingVault.value = false
                    startSyncIfConfigured(settings)
                    return@launch
                }
            }

            // First launch: generate local 12-word Recovery Phrase + Root Identity RSA-2048 Key Pair
            val freshPhrase = crypto.generateRecoveryPhrase()
            val fp = crypto.unlockWithRecoveryPhrase(freshPhrase)
            val freshSealed = crypto.sealPhraseForDeviceStorage(freshPhrase)
            preferences.saveSealedPhrase(freshSealed, confirmed = false)
            _recoveryPhrase.value = freshPhrase
            _vaultFingerprint.value = fp
            _needsOnboarding.value = true
            repository.ensureRootIdentityAndUnlockSpaces()
            repository.refreshWidgetCache()
            _isLoadingVault.value = false
            startSyncIfConfigured(settings)
        }
    }

    private fun startSyncIfConfigured(settings: NetNotSettings) {
        if (settings.p2pSyncEnabled || settings.lanWebUiEnabled) {
            syncManager.start(
                port = settings.syncPort,
                enableP2pDiscovery = settings.p2pSyncEnabled,
                enableWebUi = settings.lanWebUiEnabled,
                deviceAlias = settings.deviceAlias
            )
        }
    }

    // --- Spaces, Hierarchical Key Chain, ACL & Key Rotation ---

    fun selectSpace(spaceId: String) {
        _activeSpaceId.value = spaceId
        _selectedTag.value = null
    }

    fun openSpaceManagerSheet() {
        _showSpaceManagerSheet.value = true
    }

    fun closeSpaceManagerSheet() {
        _showSpaceManagerSheet.value = false
    }

    fun createSpace(name: String) {
        viewModelScope.launch {
            runCatching { repository.createSpace(name) }
                .onSuccess { created ->
                    _activeSpaceId.value = created.spaceId
                    showMessage("Şifreli Space oluşturuldu: ${created.name} (v1)")
                }
                .onFailure { err ->
                    showMessage("Space oluşturulamadı: ${err.localizedMessage}")
                }
        }
    }

    fun inviteMemberToActiveSpace(email: String, publicKeyB64: String, role: SpaceRole) {
        val spaceId = _activeSpaceId.value
        if (spaceId == PERSONAL_SPACE_ID) {
            showMessage("Önce bir Ekip Space'i seçin veya oluşturun")
            return
        }
        viewModelScope.launch {
            runCatching { repository.inviteMemberToSpace(spaceId, email, publicKeyB64, role) }
                .onSuccess { member ->
                    showMessage("${member.email} davet edildi · Space_Key RSA-OAEP ile sarıldı")
                }
                .onFailure { err ->
                    showMessage("Davet hatası (geçerli açık anahtar kontrol edin): ${err.localizedMessage}")
                }
        }
    }

    fun revokeMemberAndRotate(spaceId: String, targetUserId: String, email: String) {
        viewModelScope.launch {
            runCatching { repository.revokeMemberAndRotateSpaceKey(spaceId, targetUserId) }
                .onSuccess { (newVer, reEncCount) ->
                    showMessage("$email çıkarıldı · Anahtar v$newVer olarak döndürüldü ($reEncCount kayıt yeniden şifrelendi)")
                }
                .onFailure { err ->
                    showMessage("Anahtar döndürme hatası: ${err.localizedMessage}")
                }
        }
    }

    fun generateDeviceLinkingBundle() {
        viewModelScope.launch {
            val pin = crypto.generateSixDigitPin()
            runCatching { repository.generateDeviceLinkingToken(pin) }
                .onSuccess { token ->
                    _lastPairingPin.value = pin
                    _lastPairingToken.value = token
                    showMessage("Tek kullanımlık cihaz eşleştirme kodu üretildi (PIN: $pin)")
                }
                .onFailure { err ->
                    showMessage("Kod üretilemedi: ${err.localizedMessage}")
                }
        }
    }

    fun importDeviceLinkingBundle(token: String, pin: String) {
        val decryptedJson = crypto.unsealPairingBundle(token.trim(), pin.trim())
        if (decryptedJson == null) {
            showMessage("Eşleştirme kodu veya 6 haneli PIN geçersiz")
            return
        }
        runCatching {
            val obj = JSONObject(decryptedJson)
            val phrase = obj.getString("phrase")
            val email = obj.optString("email", "ben@netnot.local")
            val userId = obj.optString("userId", "")
            val rootPub = obj.optString("rootPublicKey", "")
            val encPriv = obj.optString("encryptedRootPrivateKey", "")
            viewModelScope.launch(Dispatchers.Default) {
                crypto.unlockWithRecoveryPhrase(phrase)
                val sealed = crypto.sealPhraseForDeviceStorage(phrase)
                preferences.saveSealedPhrase(sealed, confirmed = true)
                if (rootPub.isNotBlank() && encPriv.isNotBlank()) {
                    preferences.saveRootIdentity(userId, email, rootPub, encPriv)
                }
                _recoveryPhrase.value = phrase
                _vaultFingerprint.value = crypto.getVaultFingerprint()
                _needsOnboarding.value = false
                repository.ensureRootIdentityAndUnlockSpaces()
                repository.refreshWidgetCache()
                showMessage("Cihaz Root Identity zincirine bağlandı")
                syncManager.syncAllPeersNow()
            }
        }.onFailure {
            showMessage("Eşleştirme paketi çözülemedi")
        }
    }

    fun revokeDevice(deviceId: String) {
        viewModelScope.launch {
            repository.revokeDevice(deviceId)
            showMessage("Cihaz yetkisi iptal edildi")
        }
    }

    fun completeOnboarding() {
        viewModelScope.launch {
            preferences.markBackupConfirmed(true)
            _needsOnboarding.value = false
        }
    }

    fun regenerateFreshPhraseForOnboarding() {
        viewModelScope.launch(Dispatchers.Default) {
            val fresh = crypto.generateRecoveryPhrase()
            val fp = crypto.unlockWithRecoveryPhrase(fresh)
            val sealed = crypto.sealPhraseForDeviceStorage(fresh)
            preferences.saveSealedPhrase(sealed, confirmed = false)
            _recoveryPhrase.value = fresh
            _vaultFingerprint.value = fp
            repository.ensureRootIdentityAndUnlockSpaces()
            showMessage("Yeni 12 kelimelik E2E kurtarma anahtarı üretildi")
        }
    }

    fun importRecoveryPhrase(rawInput: String, reEncryptLocalData: Boolean = false) {
        val normalized = RecoveryWordlist.normalizePhrase(rawInput)
        if (!RecoveryWordlist.isValidPhrase(normalized)) {
            showMessage("Geçersiz kurtarma anahtarı: listedeki 12 kelimeyi kontrol edin")
            return
        }
        viewModelScope.launch(Dispatchers.Default) {
            repository.switchRecoveryPhrase(normalized, reEncryptExisting = reEncryptLocalData)
            _recoveryPhrase.value = normalized
            _vaultFingerprint.value = crypto.getVaultFingerprint()
            _needsOnboarding.value = false
            showMessage("E2E kasa anahtarı etkinleştirildi (FP: ${_vaultFingerprint.value.take(8)})")
            syncManager.syncAllPeersNow()
        }
    }

    fun selectDestination(dest: MainDestination) {
        _activeDestination.value = dest
    }

    fun setFeedFilter(filter: FeedFilter) {
        _feedFilter.value = filter
    }

    fun setSelectedTag(tag: String?) {
        _selectedTag.value = if (_selectedTag.value == tag) null else tag
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectCalendarDay(dayStartMillis: Long) {
        _selectedCalendarDay.value = startOfDayMillis(dayStartMillis)
    }

    fun openNewItem(type: VaultItemType, prefilledDueMillis: Long? = null) {
        val activeSpace = _activeSpaceId.value
        val defaultVisibility = if (activeSpace == PERSONAL_SPACE_ID) {
            CalendarVisibility.PRIVATE_ONLY
        } else {
            CalendarVisibility.SPACE_SHARED
        }
        val initialTags = when (type) {
            VaultItemType.TASK -> listOf("task")
            VaultItemType.PERSON -> listOf("kişi")
            else -> emptyList()
        }
        _detailMode.value = ItemDetailMode.EDITOR
        _editorStartInPreview.value = false
        _editingItem.value = VaultItem(
            spaceId = activeSpace,
            type = VaultItemType.NOTE,
            pageIcon = "",
            content = "",
            tags = initialTags,
            dueDateMillis = prefilledDueMillis,
            endTimeMillis = prefilledDueMillis?.let { it + 60 * 60 * 1000L },
            calendarVisibility = defaultVisibility
        )
    }

    /**
     * 1-tap "From clipboard" capture as unified Tag-based Note:
     * Auto-tags URLs with #bağlantı, checklist items with #task, encrypts locally with AES-256-GCM.
     */
    fun captureFromClipboard(rawText: String) {
        val cleaned = rawText.trim()
        if (cleaned.isEmpty()) return
        val isUrl = cleaned.startsWith("http://", ignoreCase = true) ||
            cleaned.startsWith("https://", ignoreCase = true)
        val isChecklist = cleaned.startsWith("- [ ]") || cleaned.startsWith("[] ")
        val firstLine = cleaned.lines().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        val title = when {
            isUrl -> cleaned.removePrefix("https://").removePrefix("http://").substringBefore("/").take(42)
            firstLine.length <= 54 -> firstLine
            else -> firstLine.take(51) + "…"
        }
        val autoTags = buildList {
            if (isChecklist) add("task")
            if (isUrl) add("bağlantı")
            add("pano")
            addAll(LocalAiEngine.suggestTags(title, cleaned, limit = 3))
        }.distinct().take(5)
        viewModelScope.launch {
            val saved = repository.saveItem(
                VaultItem(
                    spaceId = _activeSpaceId.value,
                    type = VaultItemType.NOTE,
                    pageIcon = "",
                    title = title,
                    content = cleaned,
                    tags = autoTags
                )
            )
            triggerBackgroundAiExtraction(saved)
            if (settingsFlow.value.p2pSyncEnabled) {
                syncManager.syncAllPeersNow()
            }
            showMessage("Panodan şifreli olarak yakalandı ✓")
        }
    }

    fun openNoteDetail(item: VaultItem) {
        _detailMode.value = ItemDetailMode.NOTE_DETAIL
        _editorStartInPreview.value = false
        _editingItem.value = item
    }

    fun openTaskDetail(item: VaultItem) {
        _detailMode.value = ItemDetailMode.TASK_DETAIL
        _editorStartInPreview.value = false
        _editingItem.value = item
    }

    fun switchDetailMode(mode: ItemDetailMode) {
        _detailMode.value = mode
    }

    fun openEditor(item: VaultItem, startInPreview: Boolean = false) {
        _detailMode.value = ItemDetailMode.EDITOR
        _editorStartInPreview.value = startInPreview
        _editingItem.value = item
    }

    fun openItemById(id: String) {
        val found = uiState.value.allItems.firstOrNull { it.id == id }
        if (found != null) {
            _editorStartInPreview.value = false
            _detailMode.value = if (found.isTaskNote && !found.hasImageAttachment && found.userNoteText.isBlank()) {
                ItemDetailMode.TASK_DETAIL
            } else {
                ItemDetailMode.NOTE_DETAIL
            }
            _editingItem.value = found
        }
    }

    fun openItemByWikiTitle(title: String) {
        val found = uiState.value.allItems.firstOrNull {
            it.title.equals(title.trim(), ignoreCase = true)
        }
        if (found != null) {
            _detailMode.value = ItemDetailMode.NOTE_DETAIL
            _editingItem.value = found
        } else {
            _detailMode.value = ItemDetailMode.EDITOR
            _editingItem.value = VaultItem(
                spaceId = _activeSpaceId.value,
                type = VaultItemType.NOTE,
                title = title.trim(),
                content = "## ${title.trim()}\n\n"
            )
            showMessage("Yeni bağlantılı not açıldı: [[${title.trim()}]]")
        }
    }

    fun closeEditor() {
        _editingItem.value = null
        voiceManager.stopPlayback()
    }

    fun updateTaskSchedule(item: VaultItem, dueMillis: Long?, repeatRule: String?) {
        viewModelScope.launch {
            val latest = activeItemsFlow.value.firstOrNull { it.id == item.id } ?: item
            val mergedTags = if (latest.isTaskNote) latest.tags else (latest.tags + "task").distinct()
            val updated = latest.copy(
                dueDateMillis = dueMillis,
                endTimeMillis = dueMillis?.let { it + 60L * 60L * 1000L },
                repeatRule = repeatRule?.takeIf { it.isNotBlank() },
                tags = mergedTags
            )
            val saved = repository.saveItem(updated)
            _editingItem.value = saved
            if (dueMillis != null) {
                com.example.calendar.LocalCalendarSyncManager.writeItemToLocalCalendarWithTarget(getApplication(), saved)
            }
            if (settingsFlow.value.p2pSyncEnabled) {
                syncManager.syncAllPeersNow()
            }
            showMessage("Görev zamanı güncellendi")
        }
    }

    fun convertNoteToTask(item: VaultItem) {
        viewModelScope.launch {
            val latest = activeItemsFlow.value.firstOrNull { it.id == item.id } ?: item
            val mergedTags = if (latest.isTaskNote) latest.tags else (latest.tags + "task").distinct()
            val updated = latest.copy(
                tags = mergedTags,
                dueDateMillis = latest.dueDateMillis,
                endTimeMillis = latest.endTimeMillis
            )
            val saved = repository.saveItem(updated)
            _editingItem.value = saved
            _detailMode.value = ItemDetailMode.TASK_DETAIL
            if (saved.dueDateMillis != null) {
                com.example.calendar.LocalCalendarSyncManager.writeItemToLocalCalendarWithTarget(getApplication(), saved)
            }
            showMessage("Görev olarak eklendi")
        }
    }

    fun convertTaskToNote(item: VaultItem) {
        viewModelScope.launch {
            val latest = activeItemsFlow.value.firstOrNull { it.id == item.id } ?: item
            val cleanedTags = latest.tags.filterNot {
                it.equals("task", ignoreCase = true) ||
                    it.equals("görev", ignoreCase = true) ||
                    it.equals("gorev", ignoreCase = true) ||
                    it.equals("etkinlik", ignoreCase = true)
            }
            val updated = latest.copy(
                type = VaultItemType.NOTE,
                isCompleted = false,
                dueDateMillis = null,
                endTimeMillis = null,
                aiTaskTitle = null,
                tags = cleanedTags
            )
            val saved = repository.saveItem(updated)
            _editingItem.value = saved
            _detailMode.value = ItemDetailMode.NOTE_DETAIL
            if (settingsFlow.value.p2pSyncEnabled) {
                syncManager.syncAllPeersNow()
            }
            showMessage("Nota çevrildi")
        }
    }

    fun saveEditedItem(item: VaultItem, closeAfter: Boolean = true) {
        viewModelScope.launch {
            val autoTags = if (item.tags.isEmpty()) {
                LocalAiEngine.suggestTags(item.title, item.content, limit = 3)
            } else {
                item.tags
            }
            val normalized = item.copy(
                type = VaultItemType.NOTE,
                title = item.title.trim().ifBlank { "Başlıksız Not" },
                tags = autoTags
            )
            val saved = repository.saveItem(normalized)
            if (closeAfter) {
                _editingItem.value = null
                // Respect user's explicit NOT / GÖREV choice when saving from NoteEditorScreen
                triggerBackgroundAiExtraction(saved, allowAutoTaskPromotion = false)
            }
            if (settingsFlow.value.p2pSyncEnabled) {
                syncManager.syncAllPeersNow()
            }
        }
    }

    private fun triggerBackgroundAiExtraction(
        sourceItem: VaultItem,
        knownOcrText: String = "",
        allowAutoTaskPromotion: Boolean = true
    ) {
        viewModelScope.launch(Dispatchers.Default) {
            val outcome = StructuredAiPipeline.processSavedItemInBackground(
                context = getApplication(),
                repository = repository,
                sourceItem = sourceItem,
                existingItems = activeItemsFlow.value,
                knownOcrText = knownOcrText,
                allowAutoTaskPromotion = allowAutoTaskPromotion,
                remoteConfig = settingsFlow.value.remoteAiConfig
            )
            val updated = outcome?.createdTask
            if (updated != null && _editingItem.value?.id == updated.id) {
                _editingItem.value = updated
            }
            outcome?.userNotice?.let { showMessage(it) }
        }
    }

    fun reanalyzeItemWithLocalVlm(item: VaultItem) {
        val context = getApplication<Application>()
        val remoteConfig = settingsFlow.value.remoteAiConfig
        if (!remoteConfig.isConfigured && !LocalAiModelManager.hasAnyDownloadedVisionModel(context)) {
            showMessage("Önce Ayarlar → Yerel AI veya Harici Vision AI yapılandırın")
            return
        }
        showMessage(
            if (remoteConfig.isConfigured) {
                "Harici Vision AI görseli analiz ediyor..."
            } else {
                "Yerel VLM görseli analiz ediyor..."
            }
        )
        viewModelScope.launch(Dispatchers.Default) {
            val latest = activeItemsFlow.value.firstOrNull { it.id == item.id } ?: item
            val outcome = StructuredAiPipeline.processSavedItemInBackground(
                context = context,
                repository = repository,
                sourceItem = latest,
                existingItems = activeItemsFlow.value,
                knownOcrText = latest.ocrText.orEmpty(),
                allowAutoTaskPromotion = false,
                forceRunLocalVlm = true,
                remoteConfig = remoteConfig
            )
            val updated = outcome?.createdTask
            if (updated != null && _editingItem.value?.id == updated.id) {
                _editingItem.value = updated
            }
            when {
                outcome?.usedLocalVlm == true -> {
                    showMessage(outcome.userNotice ?: "Görsel AI analizi tamamlandı")
                }
                !LocalVlmRuntime.hasSufficientMemoryForVlm(context) -> {
                    showMessage("Cihaz belleği yerel VLM için yetersiz; çevrimdışı OCR özeti korundu")
                }
                else -> {
                    showMessage("Vision AI çalıştırılamadı; çevrimdışı OCR analizi korundu")
                }
            }
        }
    }

    fun updateItemCollections(item: VaultItem, collections: List<String>) {
        viewModelScope.launch {
            val latest = activeItemsFlow.value.firstOrNull { it.id == item.id } ?: item
            val nonCollectionTags = latest.tags.filterNot {
                it.startsWith("koleksiyon:", ignoreCase = true)
            }
            val collectionTags = collections
                .map { it.trim().removePrefix("koleksiyon:").trim() }
                .filter { it.isNotBlank() }
                .distinctBy { it.lowercase() }
                .map { "koleksiyon:$it" }
            val updated = latest.copy(
                tags = (nonCollectionTags + collectionTags).distinct()
            )
            val saved = repository.saveItem(updated)
            if (_editingItem.value?.id == saved.id) {
                _editingItem.value = saved
            }
            showMessage("Koleksiyonlar güncellendi")
        }
    }

    fun deleteItem(item: VaultItem) {
        deleteItems(listOf(item))
    }

    fun deleteItems(items: List<VaultItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            _lastDeletedItems.value = items
            val ids = items.map { it.id }.toSet()
            items.forEach { repository.softDeleteItem(it) }
            if (_editingItem.value?.id in ids) {
                _editingItem.value = null
            }
            val msg = if (items.size == 1) {
                "Silindi: ${items.first().title.ifBlank { "Not" }}"
            } else {
                "Silindi: ${items.size} not"
            }
            showMessage(msg)
        }
    }

    fun undoLastDelete() {
        val deleted = _lastDeletedItems.value
        if (deleted.isEmpty()) return
        _lastDeletedItems.value = emptyList()
        viewModelScope.launch {
            deleted.forEach { repository.saveItem(it.copy(isDeleted = false)) }
            showMessage(if (deleted.size == 1) "Not geri yüklendi" else "${deleted.size} not geri yüklendi")
        }
    }

    fun clearUndoBuffer() {
        _lastDeletedItems.value = emptyList()
    }

    fun togglePin(item: VaultItem) {
        viewModelScope.launch { repository.togglePin(item) }
    }

    fun toggleTaskComplete(item: VaultItem) {
        viewModelScope.launch { repository.toggleTaskCompleted(item) }
    }

    fun createTaskFromAiAction(action: ExtractedActionItem) {
        viewModelScope.launch {
            val sp = _activeSpaceId.value
            val saved = repository.saveItem(
                VaultItem(
                    spaceId = sp,
                    type = VaultItemType.NOTE,
                    pageIcon = "",
                    title = action.title,
                    priority = action.priority,
                    dueDateMillis = action.dueDateMillis,
                    endTimeMillis = action.dueDateMillis?.let { it + 60 * 60 * 1000L },
                    calendarVisibility = if (sp == PERSONAL_SPACE_ID) CalendarVisibility.PRIVATE_ONLY else CalendarVisibility.SPACE_SHARED,
                    tags = listOf("task")
                )
            )
            if (saved.dueDateMillis != null) {
                com.example.calendar.LocalCalendarSyncManager.writeItemToLocalCalendarWithTarget(getApplication(), saved)
            }
            showMessage("#task takvime ve listeye eklendi: ${action.title}")
        }
    }

    fun analyzeLocally(title: String, content: String): LocalAiAnalysis {
        return LocalAiEngine.analyze(title, content)
    }

    fun findRelatedLocally(item: VaultItem): List<VaultItem> {
        return LocalAiEngine.findRelatedItems(item, uiState.value.allItems)
    }

    fun openVoiceCaptureSheet() {
        voiceManager.resetRecordingState()
        _showVoiceSheet.value = true
    }

    fun closeVoiceCaptureSheet() {
        if (voiceManager.recordingState.value.isRecording) {
            voiceManager.stopRecording()
        }
        voiceManager.stopDictation()
        _showVoiceSheet.value = false
    }

    fun saveVoiceNote(rawTranscript: String, audioFileName: String?, durationSec: Int, formatWithLocalAi: Boolean) {
        viewModelScope.launch {
            val (title, body) = if (formatWithLocalAi && rawTranscript.isNotBlank()) {
                LocalAiEngine.formatRawTranscriptToMarkdown(rawTranscript)
            } else {
                val t = rawTranscript.trim().take(42).ifBlank { "Sesli Not (${durationSec}s)" }
                t to rawTranscript.trim()
            }
            val analysis = LocalAiEngine.analyze(title, body)
            val saved = repository.saveItem(
                VaultItem(
                    spaceId = _activeSpaceId.value,
                    type = VaultItemType.NOTE,
                    pageIcon = "",
                    title = title,
                    content = body,
                    tags = (analysis.suggestedTags + "ses").distinct().take(5),
                    audioFileName = audioFileName,
                    audioDurationSec = durationSec,
                    aiSummary = if (body.isNotBlank()) analysis.summary else null,
                    dueDateMillis = analysis.extractedActions.firstOrNull()?.dueDateMillis
                )
            )
            _showVoiceSheet.value = false
            _detailMode.value = ItemDetailMode.NOTE_DETAIL
            _editingItem.value = saved
            triggerBackgroundAiExtraction(saved, rawTranscript)
            showMessage("Sesli not E2E şifrelenerek kaydedildi")
        }
    }

    fun buildCalendarExportIntent(item: VaultItem): Intent {
        val startMs = item.dueDateMillis ?: System.currentTimeMillis()
        val endMs = item.endTimeMillis ?: (startMs + 60 * 60 * 1000L)
        val exportedTitle = if (item.calendarVisibility == CalendarVisibility.SPACE_BUSY) {
            "Meşgul (NetNot)"
        } else {
            item.title.ifBlank { "NetNot Kaydı" }
        }
        return Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMs)
            putExtra(CalendarContract.Events.TITLE, exportedTitle)
            putExtra(
                CalendarContract.Events.DESCRIPTION,
                if (item.calendarVisibility == CalendarVisibility.SPACE_BUSY) "Özel zaman bloğu"
                else (item.aiSummary ?: item.content.take(400))
            )
        }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { preferences.setThemeMode(mode) }
    }

    fun setP2pSyncEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setP2pSyncEnabled(enabled)
            val s = preferences.getCurrentSettings()
            syncManager.start(s.syncPort, enabled, s.lanWebUiEnabled, s.deviceAlias)
        }
    }

    fun getLanWebSessionKeyHashParam(): String? = crypto.exportWebSessionKeyHashParam()

    fun ensureLanServerLiveIfEnabled() {
        val s = settingsFlow.value
        syncManager.refreshLocalNetworkStatus()
        if (s.lanWebUiEnabled || s.p2pSyncEnabled) {
            syncManager.start(s.syncPort, s.p2pSyncEnabled, s.lanWebUiEnabled, s.deviceAlias)
        }
    }

    fun setLanWebUiEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setLanWebUiEnabled(enabled)
            val s = preferences.getCurrentSettings()
            syncManager.start(s.syncPort, s.p2pSyncEnabled, enabled, s.deviceAlias)
            showMessage(
                if (enabled) "LAN E2E HTTPS Web UI açıldı: https://${syncManager.resolveLocalIpv4()}:${s.syncPort}"
                else "LAN E2E Web UI kapatıldı"
            )
        }
    }

    fun toggleManualLanDiscovery() {
        val current = syncManager.state.value
        if (current.isDiscovering) {
            syncManager.stopManualDiscovery()
            showMessage("Cihaz araması durduruldu")
        } else {
            val s = settingsFlow.value
            syncManager.startManualDiscovery(s.syncPort, s.deviceAlias)
            showMessage("Yerel ağda NetNot cihazları aranıyor...")
        }
    }

    fun removeSavedPeer(host: String, port: Int) {
        syncManager.removeSavedPeer(host, port)
        showMessage("Cihaz listeden kaldırıldı")
    }

    fun exportEncryptedBackupToUri(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val app = getApplication<Application>()
                val exported = VaultBackupManager.exportEncryptedBackup(app, repository)
                withContext(Dispatchers.IO) {
                    app.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { writer ->
                        writer.write(exported.envelopeJson)
                    } ?: error("Dosya yazma akışı açılamadı")
                }
                exported
            }.onSuccess { res ->
                val mediaPart = if (res.mediaCount > 0) " ve ${res.mediaCount} ek" else ""
                showMessage("E2E şifreli yedek kaydedildi: ${res.itemsCount} not$mediaPart (AES-256-GCM)")
            }.onFailure { err ->
                showMessage("Yedekleme hatası: ${err.localizedMessage ?: "Bilinmeyen hata"}")
            }
        }
    }

    fun importEncryptedBackupFromUri(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val app = getApplication<Application>()
                val rawText = withContext(Dispatchers.IO) {
                    app.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: error("Yedek dosyası okunamadı")
                }
                VaultBackupManager.importEncryptedBackup(app, repository, rawText)
            }.onSuccess { result ->
                when (result) {
                    is BackupImportResult.Success -> {
                        val mediaPart = if (result.mediaCount > 0) " ve ${result.mediaCount} ek" else ""
                        showMessage("E2E yedek geri yüklendi: ${result.itemsCount} not$mediaPart")
                    }
                    is BackupImportResult.Error -> {
                        showMessage(result.message)
                    }
                }
            }.onFailure { err ->
                showMessage("İçe aktarma hatası: ${err.localizedMessage ?: "Dosya okunamadı"}")
            }
        }
    }

    fun setWidgetPrivacyMask(masked: Boolean) {
        viewModelScope.launch {
            preferences.setWidgetPrivacyMask(masked)
            repository.refreshWidgetCache()
        }
    }

    fun setDeviceAlias(alias: String) {
        viewModelScope.launch {
            preferences.setDeviceAlias(alias)
            repository.ensureRootIdentityAndUnlockSpaces()
        }
    }

    fun setUserEmail(email: String) {
        viewModelScope.launch {
            preferences.setUserEmail(email)
            repository.ensureRootIdentityAndUnlockSpaces()
            showMessage("Kullanıcı kimlik e-postası güncellendi")
        }
    }

    fun setEssentialKeyAction(action: EssentialKeyAction) {
        viewModelScope.launch {
            preferences.setEssentialKeyAction(action)
        }
    }

    fun setEssentialDoublePressAction(action: EssentialKeyAction) {
        viewModelScope.launch {
            preferences.setEssentialDoublePressAction(action)
        }
    }

    fun setEssentialLongPressAction(action: EssentialKeyAction) {
        viewModelScope.launch {
            preferences.setEssentialLongPressAction(action)
        }
    }

    // --- Offline Local AI Model Manager ---

    fun downloadLocalAiModel(modelId: String) {
        localAiModelManager.startDownload(modelId) { ok, msg ->
            if (ok) {
                viewModelScope.launch { preferences.setActiveLocalAiModelId(modelId) }
            }
            showMessage(msg)
        }
    }

    fun cancelLocalAiDownload(modelId: String) {
        localAiModelManager.cancelDownload(modelId)
        showMessage("Model indirme iptal edildi")
    }

    fun importCustomVlmModel(uri: Uri) {
        showMessage("Yerel VLM (.task) dosyası kopyalanıyor...")
        localAiModelManager.importCustomVlmFromUri(uri) { ok, msg ->
            if (ok) {
                LocalVlmRuntime.release()
                viewModelScope.launch {
                    preferences.setActiveLocalAiModelId(LocalAiModelManager.CUSTOM_VLM_ID)
                }
            }
            showMessage(msg)
        }
    }

    fun deleteLocalAiModel(modelId: String) {
        LocalVlmRuntime.release()
        localAiModelManager.deleteModel(modelId)
        if (settingsFlow.value.activeLocalAiModelId == modelId) {
            viewModelScope.launch { preferences.setActiveLocalAiModelId(LocalAiModelManager.BUILTIN_MODEL_ID) }
        }
        showMessage("Yerel AI modeli cihazdan silindi")
    }

    fun selectLocalAiModel(modelId: String) {
        if (!localAiModelManager.isModelDownloaded(modelId)) {
            showMessage("Önce modeli cihazınıza indirin")
            return
        }
        if (settingsFlow.value.activeLocalAiModelId != modelId) {
            LocalVlmRuntime.release()
        }
        viewModelScope.launch {
            preferences.setActiveLocalAiModelId(modelId)
            val name = LocalAiModelManager.catalog.firstOrNull { it.id == modelId }?.name ?: modelId
            showMessage("Aktif yerel AI modeli: $name")
        }
    }

    fun activeAiModelDisplayName(): String {
        val remote = settingsFlow.value.remoteAiConfig
        if (remote.isConfigured) {
            return "${remote.provider.labelTr}: ${remote.modelName.trim()}"
        }
        val id = settingsFlow.value.activeLocalAiModelId
        return LocalAiModelManager.catalog.firstOrNull { it.id == id }?.name ?: "NetNot Yerleşik NLP"
    }

    // --- Remote Vision AI (Ollama / OpenRouter / OpenAI-Compatible) ---

    fun saveRemoteAiConfig(config: RemoteAiConfig) {
        viewModelScope.launch {
            preferences.saveRemoteAiConfig(config)
            if (config.isConfigured) {
                showMessage("Harici Vision AI kaydedildi: ${config.provider.labelTr} (${config.modelName.trim()})")
            } else {
                showMessage("Harici Vision AI kapatıldı")
            }
        }
    }

    fun testRemoteAiConnection(config: RemoteAiConfig, onResult: (Result<String>) -> Unit) {
        viewModelScope.launch {
            val result = RemoteVisionAiClient.testConnection(config)
            onResult(result)
        }
    }

    // --- Profile & View Preferences ---

    fun updateProfile(displayName: String, email: String, bio: String, avatarFileName: String?) {
        viewModelScope.launch {
            preferences.updateProfile(displayName, email, bio, avatarFileName)
            showMessage("Profil güncellendi")
        }
    }

    fun toggleNotesGridView() {
        viewModelScope.launch {
            val next = !settingsFlow.value.notesGridView
            preferences.setNotesGridView(next)
        }
    }

    fun writeToLocalCalendarOrFallback(item: VaultItem): Boolean {
        val targetName = com.example.calendar.LocalCalendarSyncManager.writeItemToLocalCalendarWithTarget(getApplication(), item)
        if (targetName != null) {
            showMessage("Takvime eklendi: $targetName ✓")
            return true
        }
        return false
    }

    // --- Screenshot Capture & Markup Annotator ---

    fun openScreenshotAnnotator(existingImageFile: String? = null) {
        _annotatorSourceImageFile.value = existingImageFile
        _showScreenshotAnnotator.value = true
    }

    fun closeScreenshotAnnotator() {
        _showScreenshotAnnotator.value = false
        _annotatorSourceImageFile.value = null
    }

    fun saveAnnotatedImage(
        savedFileName: String,
        caption: String,
        ocrText: String = "",
        objectTags: List<String> = emptyList()
    ) {
        val sourceImage = _annotatorSourceImageFile.value
        _showScreenshotAnnotator.value = false
        _annotatorSourceImageFile.value = null
        val activeEdit = _editingItem.value
        val cleanCaption = caption.trim()
        val cleanOcr = ocrText.trim()

        if (activeEdit != null) {
            val latestBase = activeItemsFlow.value.firstOrNull { it.id == activeEdit.id } ?: activeEdit
            val inlineImg = "![image]($savedFileName)"
            val isEditingExistingImage = !sourceImage.isNullOrBlank() && (
                latestBase.imageFileName == sourceImage ||
                    latestBase.content.contains("![image]($sourceImage)")
                )
            val appended = when {
                isEditingExistingImage && latestBase.content.contains("![image]($sourceImage)") -> {
                    latestBase.content.replace("![image]($sourceImage)", inlineImg).trim()
                }
                isEditingExistingImage -> {
                    // Image is already rendered via imageFileName; avoid appending a duplicate inline image block
                    if (cleanCaption.isNotBlank() && !latestBase.content.contains(cleanCaption)) {
                        listOf(latestBase.content.trimEnd(), cleanCaption).filter { it.isNotBlank() }.joinToString("\n").trim()
                    } else {
                        latestBase.content.trim()
                    }
                }
                else -> {
                    buildString {
                        if (latestBase.content.isNotBlank()) {
                            appendLine(latestBase.content.trimEnd())
                        }
                        append(inlineImg)
                        if (cleanCaption.isNotBlank()) {
                            appendLine()
                            append(cleanCaption)
                        }
                    }.trim()
                }
            }
            val combinedOcr = listOf(latestBase.ocrText.orEmpty().trim(), cleanOcr)
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString("\n")
                .takeIf { it.isNotBlank() }
            val updated = latestBase.copy(
                type = VaultItemType.NOTE,
                imageFileName = savedFileName,
                ocrText = combinedOcr,
                content = appended,
                tags = (latestBase.tags + objectTags).distinct().take(6)
            )
            viewModelScope.launch {
                val saved = repository.saveItem(updated)
                _editingItem.value = saved
                triggerBackgroundAiExtraction(saved, cleanOcr)
                showMessage("Görsel eklendi")
            }
        } else {
            val structured = StructuredAiPipeline.extract(
                title = cleanCaption,
                content = cleanCaption,
                ocrText = cleanOcr
            )
            val smartTitle = when {
                StructuredAiPipeline.isShortOrGenericUserTitle(cleanCaption) &&
                    structured.aiHeadline.isNotBlank() &&
                    (structured.shouldAutoCreateTaskAndCalendar || cleanOcr.isNotBlank()) -> structured.aiHeadline
                cleanCaption.isNotBlank() -> cleanCaption
                structured.aiHeadline.isNotBlank() -> structured.aiHeadline
                else -> "Not"
            }
            val mergedTags = buildList {
                if (structured.shouldAutoCreateTaskAndCalendar) add("task")
                addAll(structured.tags)
                addAll(objectTags)
            }.filterNot { tag ->
                !structured.shouldAutoCreateTaskAndCalendar && (
                    tag.equals("task", ignoreCase = true) ||
                        tag.equals("görev", ignoreCase = true) ||
                        tag.equals("gorev", ignoreCase = true) ||
                        tag.equals("etkinlik", ignoreCase = true)
                    )
            }.distinct().take(6)
            val bodyWithImage = buildString {
                append("![image]($savedFileName)")
                if (cleanCaption.isNotBlank()) {
                    appendLine()
                    append(cleanCaption)
                }
            }
            val resolvedDue = if (structured.shouldAutoCreateTaskAndCalendar) structured.dueDateMillis else null
            viewModelScope.launch {
                val saved = repository.saveItem(
                    VaultItem(
                        spaceId = _activeSpaceId.value,
                        type = VaultItemType.NOTE,
                        pageIcon = "",
                        title = smartTitle,
                        content = bodyWithImage,
                        imageFileName = savedFileName,
                        ocrText = cleanOcr.takeIf { it.isNotBlank() },
                        dueDateMillis = resolvedDue,
                        endTimeMillis = if (structured.shouldAutoCreateTaskAndCalendar) structured.endTimeMillis else null,
                        priority = structured.priority,
                        aiSummary = structured.structuredDetails.takeIf { it.isNotBlank() },
                        aiHeadline = structured.aiHeadline.takeIf { it.isNotBlank() },
                        aiTaskTitle = if (structured.shouldAutoCreateTaskAndCalendar) structured.aiTaskTitle else null,
                        aiDetailLines = structured.detailLines,
                        aiSectionTitle = structured.sectionTitle.takeIf { it.isNotBlank() },
                        aiCopyableLabel = structured.copyableLabel,
                        aiCopyableValue = structured.copyableValue,
                        tags = mergedTags
                    )
                )
                _detailMode.value = ItemDetailMode.NOTE_DETAIL
                _editingItem.value = saved
                triggerBackgroundAiExtraction(saved, cleanOcr)
                showMessage("Kaydedildi")
            }
        }
    }

    // --- Multi-Gesture Essential Key (Single / Double / Long-Press Hold-to-Talk) ---

    fun startCalibratingEssentialKey() {
        _isCalibratingKey.value = true
        showMessage("Cihazınızdaki özel tuşa (Essential Key) bir kez basın...")
    }

    fun cancelCalibratingEssentialKey() {
        _isCalibratingKey.value = false
    }

    fun tryCalibrateHardwareKey(keyCode: Int): Boolean {
        if (!_isCalibratingKey.value) return false
        _isCalibratingKey.value = false
        viewModelScope.launch {
            preferences.setEssentialKeyCode(keyCode)
            showMessage("Özel tuş kaydedildi: ${KeyEvent.keyCodeToString(keyCode)}")
        }
        return true
    }

    fun isTrackedHardwareKey(keyCode: Int): Boolean {
        if (_needsOnboarding.value) return false
        val configuredCode = settingsFlow.value.essentialKeyCode
        return keyCode == configuredCode ||
            keyCode == KeyEvent.KEYCODE_ASSIST ||
            keyCode == KeyEvent.KEYCODE_VOICE_ASSIST
    }

    fun onHardwareKeySinglePress() {
        triggerEssentialAction(settingsFlow.value.essentialKeyAction)
    }

    fun onHardwareKeyDoublePress() {
        triggerEssentialAction(settingsFlow.value.essentialDoublePressAction)
    }

    fun onHardwareKeyLongPressStart() {
        val action = settingsFlow.value.essentialLongPressAction
        if (action == EssentialKeyAction.VOICE_CAPTURE) {
            val hasMic = ContextCompat.checkSelfPermission(
                getApplication(),
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (hasMic) {
                hardwareHoldRecordingActive = true
                voiceManager.resetRecordingState()
                _showVoiceSheet.value = true
                voiceManager.startRecording()
                showMessage("Bas-Konuş kayıt başladı — bitirmek için tuşu bırakın")
            } else {
                openVoiceCaptureSheet()
            }
        } else {
            triggerEssentialAction(action)
        }
    }

    fun onHardwareKeyLongPressRelease() {
        if (hardwareHoldRecordingActive) {
            hardwareHoldRecordingActive = false
            val (fileName, durationSec) = voiceManager.stopRecording()
            if (fileName != null && durationSec >= 1) {
                saveVoiceNote(
                    rawTranscript = voiceManager.recordingState.value.liveTranscript,
                    audioFileName = fileName,
                    durationSec = durationSec,
                    formatWithLocalAi = true
                )
            }
        }
    }

    fun triggerEssentialAction(action: EssentialKeyAction) {
        when (action) {
            EssentialKeyAction.VOICE_CAPTURE -> openVoiceCaptureSheet()
            EssentialKeyAction.QUICK_NOTE -> openNewItem(VaultItemType.NOTE)
            EssentialKeyAction.QUICK_TASK -> openNewItem(VaultItemType.TASK, null)
            EssentialKeyAction.SCREENSHOT_MARKUP -> openScreenshotAnnotator(null)
        }
    }

    fun handleLaunchAction(action: String?, itemId: String?) {
        when (action) {
            "ACTION_VOICE_CAPTURE" -> openVoiceCaptureSheet()
            "ACTION_QUICK_NOTE" -> openNewItem(VaultItemType.NOTE)
            "ACTION_QUICK_TASK" -> openNewItem(VaultItemType.TASK, null)
            "ACTION_SCREENSHOT_MARKUP" -> openScreenshotAnnotator(null)
            "ACTION_OPEN_ITEM" -> if (!itemId.isNullOrBlank()) openItemById(itemId)
        }
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    override fun onCleared() {
        super.onCleared()
        LocalVlmRuntime.release()
        voiceManager.destroy()
        if (!com.example.sync.LanServerForegroundService.isRunning) {
            syncManager.stop()
        }
    }

    private data class CoreBundle(
        val loading: Boolean,
        val phrase: String,
        val fp: String,
        val settings: NetNotSettings
    )

    private data class HierarchyBundle(
        val spaces: List<SpaceSummary>,
        val members: List<SpaceMemberInfo>,
        val devices: List<DeviceInfo>,
        val activeSpaceId: String,
        val showSpaceManagerSheet: Boolean
    )

    private data class FilterBundle(
        val filter: FeedFilter,
        val tag: String?,
        val query: String,
        val calendarDay: Long,
        val destination: MainDestination
    )

    private data class ModalBundle(
        val editingItem: VaultItem?,
        val showVoiceSheet: Boolean,
        val isCalibratingKey: Boolean,
        val snackbarMessage: String?,
        val needsOnboarding: Boolean
    )

    private data class PairingExtraBundle(
        val pin: String?,
        val token: String?,
        val editorStartInPreview: Boolean,
        val detailMode: ItemDetailMode,
        val canUndoDelete: Boolean,
        val showScreenshotAnnotator: Boolean,
        val annotatorSourceImageFile: String?
    )
}
