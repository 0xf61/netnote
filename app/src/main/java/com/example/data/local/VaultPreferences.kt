package com.example.data.local

import android.content.Context
import android.view.KeyEvent
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AppThemeMode
import com.example.model.EssentialKeyAction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.netNotDataStore: DataStore<Preferences> by preferencesDataStore(name = "netnot_vault_prefs")

enum class RemoteAiProvider(
    val labelTr: String,
    val defaultBaseUrl: String,
    val defaultModel: String
) {
    NONE("Kapalı", "", ""),
    OLLAMA("Ollama", "http://192.168.1.100:11434", "llava:latest"),
    OPENROUTER("OpenRouter", "https://openrouter.ai/api/v1", "google/gemini-2.0-flash-001"),
    OPENAI_COMPATIBLE("OpenAI Uyumlu", "https://api.openai.com/v1", "gpt-4o-mini")
}

data class RemoteAiConfig(
    val provider: RemoteAiProvider = RemoteAiProvider.NONE,
    val baseUrl: String = "",
    val apiKey: String = "",
    val modelName: String = ""
) {
    val isConfigured: Boolean
        get() = provider != RemoteAiProvider.NONE &&
            baseUrl.isNotBlank() &&
            modelName.isNotBlank()
}

data class NetNotSettings(
    val sealedRecoveryPhrase: String? = null,
    val vaultBackupConfirmed: Boolean = false,
    val userId: String = "",
    val userDisplayName: String = "NetNot Kullanıcısı",
    val userEmail: String = "ben@netnot.local",
    val userBio: String = "Zero-Knowledge Yerel Kasa",
    val userAvatarFileName: String? = null,
    val deviceId: String = "",
    val rootPublicKey: String? = null,
    val encryptedRootPrivateKey: String? = null,
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val notesGridView: Boolean = true,
    val calendarSyncEnabled: Boolean = false,
    val p2pSyncEnabled: Boolean = true,
    val lanWebUiEnabled: Boolean = false,
    val syncPort: Int = 8473,
    val essentialKeyCode: Int = KeyEvent.KEYCODE_ASSIST,
    val essentialKeyAction: EssentialKeyAction = EssentialKeyAction.SCREENSHOT_MARKUP,
    val essentialDoublePressAction: EssentialKeyAction = EssentialKeyAction.QUICK_NOTE,
    val essentialLongPressAction: EssentialKeyAction = EssentialKeyAction.VOICE_CAPTURE,
    val activeLocalAiModelId: String = "builtin-heuristic",
    val remoteAiConfig: RemoteAiConfig = RemoteAiConfig(),
    val widgetPrivacyMask: Boolean = false,
    val lastSyncTimestamp: Long = 0L,
    val deviceAlias: String = android.os.Build.MODEL ?: "NetNot-Device",
    val savedPeersJson: String = "[]",
    val volumeUpEssentialKeyEnabled: Boolean = true
)

class VaultPreferences(private val context: Context) {

    private object Keys {
        val SEALED_PHRASE = stringPreferencesKey("sealed_recovery_phrase")
        val BACKUP_CONFIRMED = booleanPreferencesKey("vault_backup_confirmed")
        val USER_ID = stringPreferencesKey("root_user_id")
        val USER_DISPLAY_NAME = stringPreferencesKey("root_user_display_name")
        val USER_EMAIL = stringPreferencesKey("root_user_email")
        val USER_BIO = stringPreferencesKey("root_user_bio")
        val USER_AVATAR_FILE = stringPreferencesKey("root_user_avatar_file")
        val DEVICE_ID = stringPreferencesKey("current_device_id")
        val ROOT_PUBLIC_KEY = stringPreferencesKey("root_public_key_b64")
        val ENCRYPTED_ROOT_PRIV_KEY = stringPreferencesKey("encrypted_root_priv_key")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val NOTES_GRID_VIEW = booleanPreferencesKey("notes_grid_view")
        val CALENDAR_SYNC_ENABLED = booleanPreferencesKey("calendar_sync_enabled")
        val P2P_SYNC_ENABLED = booleanPreferencesKey("p2p_sync_enabled")
        val LAN_WEB_UI_ENABLED = booleanPreferencesKey("lan_web_ui_enabled")
        val SYNC_PORT = intPreferencesKey("sync_port")
        val ESSENTIAL_KEY_CODE = intPreferencesKey("essential_key_code")
        val ESSENTIAL_KEY_ACTION = stringPreferencesKey("essential_key_action")
        val ESSENTIAL_DOUBLE_ACTION = stringPreferencesKey("essential_double_action")
        val ESSENTIAL_LONG_ACTION = stringPreferencesKey("essential_long_action")
        val ACTIVE_LOCAL_AI_MODEL = stringPreferencesKey("active_local_ai_model")
        val REMOTE_AI_PROVIDER = stringPreferencesKey("remote_ai_provider")
        val REMOTE_AI_BASE_URL = stringPreferencesKey("remote_ai_base_url")
        val REMOTE_AI_API_KEY = stringPreferencesKey("remote_ai_api_key")
        val REMOTE_AI_MODEL_NAME = stringPreferencesKey("remote_ai_model_name")
        val WIDGET_PRIVACY_MASK = booleanPreferencesKey("widget_privacy_mask")
        val LAST_SYNC_TS = longPreferencesKey("last_sync_ts")
        val DEVICE_ALIAS = stringPreferencesKey("device_alias")
        val SAVED_PEERS_JSON = stringPreferencesKey("saved_lan_peers_json")
        val VOLUME_UP_ESSENTIAL_KEY = booleanPreferencesKey("volume_up_essential_key_enabled")
    }

    val settingsFlow: Flow<NetNotSettings> = context.netNotDataStore.data.map { prefs ->
        NetNotSettings(
            sealedRecoveryPhrase = prefs[Keys.SEALED_PHRASE],
            vaultBackupConfirmed = prefs[Keys.BACKUP_CONFIRMED] ?: false,
            userId = prefs[Keys.USER_ID] ?: "",
            userDisplayName = prefs[Keys.USER_DISPLAY_NAME] ?: "NetNot Kullanıcısı",
            userEmail = prefs[Keys.USER_EMAIL] ?: "ben@netnot.local",
            userBio = prefs[Keys.USER_BIO] ?: "Zero-Knowledge Yerel Kasa",
            userAvatarFileName = prefs[Keys.USER_AVATAR_FILE],
            deviceId = prefs[Keys.DEVICE_ID] ?: "",
            rootPublicKey = prefs[Keys.ROOT_PUBLIC_KEY],
            encryptedRootPrivateKey = prefs[Keys.ENCRYPTED_ROOT_PRIV_KEY],
            themeMode = runCatching {
                AppThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: AppThemeMode.DARK.name)
            }.getOrDefault(AppThemeMode.DARK),
            notesGridView = prefs[Keys.NOTES_GRID_VIEW] ?: true,
            calendarSyncEnabled = prefs[Keys.CALENDAR_SYNC_ENABLED] ?: false,
            p2pSyncEnabled = prefs[Keys.P2P_SYNC_ENABLED] ?: true,
            lanWebUiEnabled = prefs[Keys.LAN_WEB_UI_ENABLED] ?: false,
            syncPort = prefs[Keys.SYNC_PORT] ?: 8473,
            essentialKeyCode = prefs[Keys.ESSENTIAL_KEY_CODE] ?: KeyEvent.KEYCODE_ASSIST,
            essentialKeyAction = runCatching {
                EssentialKeyAction.valueOf(
                    prefs[Keys.ESSENTIAL_KEY_ACTION] ?: EssentialKeyAction.SCREENSHOT_MARKUP.name
                )
            }.getOrDefault(EssentialKeyAction.SCREENSHOT_MARKUP),
            essentialDoublePressAction = runCatching {
                EssentialKeyAction.valueOf(
                    prefs[Keys.ESSENTIAL_DOUBLE_ACTION] ?: EssentialKeyAction.QUICK_NOTE.name
                )
            }.getOrDefault(EssentialKeyAction.QUICK_NOTE),
            essentialLongPressAction = runCatching {
                EssentialKeyAction.valueOf(
                    prefs[Keys.ESSENTIAL_LONG_ACTION] ?: EssentialKeyAction.VOICE_CAPTURE.name
                )
            }.getOrDefault(EssentialKeyAction.VOICE_CAPTURE),
            activeLocalAiModelId = prefs[Keys.ACTIVE_LOCAL_AI_MODEL] ?: "builtin-heuristic",
            remoteAiConfig = RemoteAiConfig(
                provider = runCatching {
                    RemoteAiProvider.valueOf(prefs[Keys.REMOTE_AI_PROVIDER] ?: RemoteAiProvider.NONE.name)
                }.getOrDefault(RemoteAiProvider.NONE),
                baseUrl = prefs[Keys.REMOTE_AI_BASE_URL] ?: "",
                apiKey = prefs[Keys.REMOTE_AI_API_KEY] ?: "",
                modelName = prefs[Keys.REMOTE_AI_MODEL_NAME] ?: ""
            ),
            widgetPrivacyMask = prefs[Keys.WIDGET_PRIVACY_MASK] ?: false,
            lastSyncTimestamp = prefs[Keys.LAST_SYNC_TS] ?: 0L,
            deviceAlias = prefs[Keys.DEVICE_ALIAS] ?: (android.os.Build.MODEL ?: "NetNot-Device"),
            savedPeersJson = prefs[Keys.SAVED_PEERS_JSON] ?: "[]",
            volumeUpEssentialKeyEnabled = prefs[Keys.VOLUME_UP_ESSENTIAL_KEY] ?: true
        )
    }

    suspend fun getCurrentSettings(): NetNotSettings = settingsFlow.first()

    suspend fun saveSealedPhrase(sealed: String, confirmed: Boolean = false) {
        context.netNotDataStore.edit { prefs ->
            prefs[Keys.SEALED_PHRASE] = sealed
            prefs[Keys.BACKUP_CONFIRMED] = confirmed
        }
    }

    suspend fun ensureDeviceId(): String {
        var id = ""
        context.netNotDataStore.edit { prefs ->
            val existing = prefs[Keys.DEVICE_ID]
            if (existing.isNullOrBlank()) {
                id = "dev_" + UUID.randomUUID().toString().take(8)
                prefs[Keys.DEVICE_ID] = id
            } else {
                id = existing
            }
        }
        return id
    }

    suspend fun saveRootIdentity(
        userId: String,
        email: String,
        publicKeyB64: String,
        encryptedPrivateKeyBlob: String
    ) {
        context.netNotDataStore.edit { prefs ->
            prefs[Keys.USER_ID] = userId
            prefs[Keys.USER_EMAIL] = email.trim().ifBlank { "ben@netnot.local" }
            prefs[Keys.ROOT_PUBLIC_KEY] = publicKeyB64
            prefs[Keys.ENCRYPTED_ROOT_PRIV_KEY] = encryptedPrivateKeyBlob
        }
    }

    suspend fun updateProfile(displayName: String, email: String, bio: String, avatarFileName: String?) {
        context.netNotDataStore.edit { prefs ->
            prefs[Keys.USER_DISPLAY_NAME] = displayName.trim().ifBlank { "NetNot Kullanıcısı" }
            prefs[Keys.USER_EMAIL] = email.trim().ifBlank { "ben@netnot.local" }
            prefs[Keys.USER_BIO] = bio.trim()
            if (avatarFileName.isNullOrBlank()) {
                prefs.remove(Keys.USER_AVATAR_FILE)
            } else {
                prefs[Keys.USER_AVATAR_FILE] = avatarFileName
            }
        }
    }

    suspend fun setUserEmail(email: String) {
        context.netNotDataStore.edit {
            it[Keys.USER_EMAIL] = email.trim().ifBlank { "ben@netnot.local" }
        }
    }

    suspend fun setNotesGridView(grid: Boolean) {
        context.netNotDataStore.edit { it[Keys.NOTES_GRID_VIEW] = grid }
    }

    suspend fun setCalendarSyncEnabled(enabled: Boolean) {
        context.netNotDataStore.edit { it[Keys.CALENDAR_SYNC_ENABLED] = enabled }
    }

    suspend fun markBackupConfirmed(confirmed: Boolean) {
        context.netNotDataStore.edit { it[Keys.BACKUP_CONFIRMED] = confirmed }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.netNotDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setP2pSyncEnabled(enabled: Boolean) {
        context.netNotDataStore.edit { it[Keys.P2P_SYNC_ENABLED] = enabled }
    }

    suspend fun setLanWebUiEnabled(enabled: Boolean) {
        context.netNotDataStore.edit { it[Keys.LAN_WEB_UI_ENABLED] = enabled }
    }

    suspend fun setEssentialKeyCode(keyCode: Int) {
        context.netNotDataStore.edit { it[Keys.ESSENTIAL_KEY_CODE] = keyCode }
    }

    suspend fun setEssentialKeyAction(action: EssentialKeyAction) {
        context.netNotDataStore.edit { it[Keys.ESSENTIAL_KEY_ACTION] = action.name }
    }

    suspend fun setEssentialDoublePressAction(action: EssentialKeyAction) {
        context.netNotDataStore.edit { it[Keys.ESSENTIAL_DOUBLE_ACTION] = action.name }
    }

    suspend fun setEssentialLongPressAction(action: EssentialKeyAction) {
        context.netNotDataStore.edit { it[Keys.ESSENTIAL_LONG_ACTION] = action.name }
    }

    suspend fun setActiveLocalAiModelId(modelId: String) {
        context.netNotDataStore.edit { it[Keys.ACTIVE_LOCAL_AI_MODEL] = modelId }
    }

    suspend fun saveRemoteAiConfig(config: RemoteAiConfig) {
        context.netNotDataStore.edit { prefs ->
            prefs[Keys.REMOTE_AI_PROVIDER] = config.provider.name
            prefs[Keys.REMOTE_AI_BASE_URL] = config.baseUrl.trim()
            prefs[Keys.REMOTE_AI_API_KEY] = config.apiKey.trim()
            prefs[Keys.REMOTE_AI_MODEL_NAME] = config.modelName.trim()
        }
    }

    suspend fun setWidgetPrivacyMask(masked: Boolean) {
        context.netNotDataStore.edit { it[Keys.WIDGET_PRIVACY_MASK] = masked }
    }

    suspend fun setLastSyncTimestamp(ts: Long) {
        context.netNotDataStore.edit { it[Keys.LAST_SYNC_TS] = ts }
    }

    suspend fun setDeviceAlias(alias: String) {
        context.netNotDataStore.edit { it[Keys.DEVICE_ALIAS] = alias.trim().ifEmpty { "NetNot-Device" } }
    }

    suspend fun savePeersJson(json: String) {
        context.netNotDataStore.edit { it[Keys.SAVED_PEERS_JSON] = json }
    }

    suspend fun setVolumeUpEssentialKeyEnabled(enabled: Boolean) {
        context.netNotDataStore.edit { it[Keys.VOLUME_UP_ESSENTIAL_KEY] = enabled }
    }
}
