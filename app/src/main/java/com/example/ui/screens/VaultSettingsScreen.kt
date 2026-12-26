package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.example.QuickCaptureActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.ai.LocalAiModelRuntime
import com.example.ai.ModelDownloadStatus
import com.example.assist.DigitalAssistantHelper
import com.example.capture.NetNotAccessibilityService
import com.example.capture.SourceAppResolver
import com.example.data.local.NetNotSettings
import com.example.data.local.RemoteAiConfig
import com.example.data.local.RemoteAiProvider
import com.example.model.AppThemeMode
import com.example.model.EssentialKeyAction
import com.example.ui.components.NothingCard
import com.example.ui.theme.DangerCrimson
import com.example.ui.theme.FiraCodeFontFamily
import com.example.ui.theme.PhosphorGreen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VaultSettingsScreen(
    recoveryPhrase: String,
    vaultFingerprint: String,
    settings: NetNotSettings,
    localAiModels: List<LocalAiModelRuntime>,
    isCalibratingKey: Boolean,
    onImportPhrase: (phrase: String, reEncryptLocal: Boolean) -> Unit,
    onThemeModeChange: (AppThemeMode) -> Unit,
    onEssentialKeyActionChange: (EssentialKeyAction) -> Unit,
    onEssentialDoublePressChange: (EssentialKeyAction) -> Unit,
    onEssentialLongPressChange: (EssentialKeyAction) -> Unit,
    onStartCalibrateKey: () -> Unit,
    onCancelCalibrateKey: () -> Unit,
    onDownloadAiModel: (String) -> Unit,
    onImportCustomVlm: (Uri) -> Unit,
    onCancelAiDownload: (String) -> Unit,
    onDeleteAiModel: (String) -> Unit,
    onSelectAiModel: (String) -> Unit,
    onSaveRemoteAiConfig: (RemoteAiConfig) -> Unit = {},
    onTestRemoteAiConnection: (RemoteAiConfig, (Result<String>) -> Unit) -> Unit = { _, cb ->
        cb(Result.failure(IllegalStateException("Bağlantı testi yapılandırılmadı")))
    },
    onWidgetPrivacyMaskChange: (Boolean) -> Unit,
    onDeviceAliasChange: (String) -> Unit,
    onOpenSpaceManager: () -> Unit,
    onExportEncryptedBackup: (Uri) -> Unit,
    onImportEncryptedBackup: (Uri) -> Unit,
    onCopyFeedback: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val clipboard = LocalClipboardManager.current
    var revealPhrase by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importInput by remember { mutableStateOf("") }
    var reEncryptLocal by remember { mutableStateOf(false) }
    var aliasDraft by remember(settings.deviceAlias) { mutableStateOf(settings.deviceAlias) }
    var remoteProvider by remember(settings.remoteAiConfig.provider) { mutableStateOf(settings.remoteAiConfig.provider) }
    var remoteBaseUrl by remember(settings.remoteAiConfig.baseUrl) { mutableStateOf(settings.remoteAiConfig.baseUrl) }
    var remoteApiKey by remember(settings.remoteAiConfig.apiKey) { mutableStateOf(settings.remoteAiConfig.apiKey) }
    var remoteModelName by remember(settings.remoteAiConfig.modelName) { mutableStateOf(settings.remoteAiConfig.modelName) }
    var showRemoteApiKey by remember { mutableStateOf(false) }
    var isTestingRemoteAi by remember { mutableStateOf(false) }
    var remoteTestSuccess by remember { mutableStateOf<Boolean?>(null) }
    var remoteTestMessage by remember { mutableStateOf<String?>(null) }
    var hasUsageAccess by remember { mutableStateOf(SourceAppResolver.hasUsageStatsPermission(context)) }
    var isDefaultAssistant by remember { mutableStateOf(DigitalAssistantHelper.isDefaultDigitalAssistant(context)) }
    var hasSilentAccessibility by remember { mutableStateOf(NetNotAccessibilityService.isServiceEnabled(context)) }
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasCalendarPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED
        )
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
    }

    val calendarPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { res ->
        hasCalendarPermission = res[Manifest.permission.WRITE_CALENDAR] == true
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) onExportEncryptedBackup(uri)
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportEncryptedBackup(uri)
    }

    val importCustomVlmLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportCustomVlm(uri)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasUsageAccess = SourceAppResolver.hasUsageStatsPermission(context)
                isDefaultAssistant = DigitalAssistantHelper.isDefaultDigitalAssistant(context)
                hasSilentAccessibility = NetNotAccessibilityService.isServiceEnabled(context)
                hasMicPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                hasCalendarPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.WRITE_CALENDAR
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val words = remember(recoveryPhrase) { recoveryPhrase.split(" ").filter { it.isNotBlank() } }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Anahtar İçe Aktar", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = importInput,
                        onValueChange = { importInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FiraCodeFontFamily),
                        placeholder = { Text("12 kelime") }
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = reEncryptLocal, onCheckedChange = { reEncryptLocal = it })
                        Text("Yerel kayıtları yeniden şifrele", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onImportPhrase(importInput, reEncryptLocal)
                        showImportDialog = false
                        importInput = ""
                    }
                ) { Text("Etkinleştir") }
            },
            dismissButton = { TextButton(onClick = { showImportDialog = false }) { Text("İptal") } }
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Offline Local AI Models
        item {
            NothingCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Text("Yerel AI & Görsel VLM", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                    }
                    Text(
                        text = "ÇEVRİMDIŞI",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FiraCodeFontFamily),
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Görselleri derinlemesine yorumlamak için cihaz içi MediaPipe VLM (.task) modeli indirin veya cihazdan içe aktarın.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(10.dp))

                localAiModels.forEachIndexed { idx, runtime ->
                    if (idx > 0) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                    val isSelected = settings.activeLocalAiModelId == runtime.spec.id
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = runtime.spec.name,
                                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (runtime.spec.supportsVision) {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                        ) {
                                            Text(
                                                text = "VLM",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = FiraCodeFontFamily,
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                val sizeText = when {
                                    runtime.spec.isBuiltIn -> "Dahili"
                                    runtime.spec.isCustomImport && runtime.status == ModelDownloadStatus.DOWNLOADED ->
                                        "${runtime.downloadedMb.toInt()} MB"
                                    runtime.spec.isCustomImport -> "Cihazdan (.task)"
                                    else -> "${runtime.spec.expectedSizeMb} MB"
                                }
                                Text(
                                    text = "$sizeText · ${runtime.spec.quantization}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = runtime.spec.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            when (runtime.status) {
                                ModelDownloadStatus.DOWNLOADED -> {
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Surface(
                                            onClick = { onSelectAiModel(runtime.spec.id) },
                                            modifier = Modifier.testTag("select_ai_${runtime.spec.id}"),
                                            shape = CircleShape,
                                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.background
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                if (isSelected) {
                                                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp))
                                                }
                                                Text(
                                                    text = if (isSelected) "Aktif" else "Seç",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                        if (!runtime.spec.isBuiltIn) {
                                            IconButton(onClick = { onDeleteAiModel(runtime.spec.id) }) {
                                                Icon(Icons.Filled.DeleteOutline, contentDescription = "Sil", tint = DangerCrimson, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }

                                ModelDownloadStatus.DOWNLOADING -> {
                                    IconButton(onClick = { onCancelAiDownload(runtime.spec.id) }) {
                                        Icon(Icons.Filled.Close, contentDescription = "İptal", tint = DangerCrimson, modifier = Modifier.size(18.dp))
                                    }
                                }

                                ModelDownloadStatus.NOT_DOWNLOADED, ModelDownloadStatus.ERROR -> {
                                    Surface(
                                        onClick = {
                                            if (runtime.spec.isCustomImport) {
                                                importCustomVlmLauncher.launch(arrayOf("*/*"))
                                            } else {
                                                onDownloadAiModel(runtime.spec.id)
                                            }
                                        },
                                        modifier = Modifier.testTag("download_ai_${runtime.spec.id}"),
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.background
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .padding(horizontal = 12.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (runtime.spec.isCustomImport) Icons.Filled.Upload else Icons.Filled.Download,
                                                contentDescription = if (runtime.spec.isCustomImport) "İçe Aktar" else "İndir",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Text(
                                                text = if (runtime.spec.isCustomImport) "İçe Aktar" else "İndir",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (runtime.status == ModelDownloadStatus.DOWNLOADING) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                LinearProgressIndicator(
                                    progress = { runtime.progress },
                                    modifier = Modifier.fillMaxWidth().height(3.dp),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                val mbLabel = if (runtime.totalMb > 0f) {
                                    "${runtime.downloadedMb.toInt()} / ${runtime.totalMb.toInt()} MB"
                                } else {
                                    "${runtime.downloadedMb.toInt()} MB indiriliyor..."
                                }
                                Text(
                                    text = mbLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FiraCodeFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else if (runtime.status == ModelDownloadStatus.ERROR && !runtime.errorMessage.isNullOrBlank()) {
                            Text(
                                text = runtime.errorMessage,
                                style = MaterialTheme.typography.labelSmall,
                                color = DangerCrimson
                            )
                        }
                    }
                }
            }
        }

        // 1b. Remote Vision AI Provider (Ollama / OpenRouter / OpenAI-Compatible)
        item {
            NothingCard(modifier = Modifier.testTag("remote_vision_ai_card")) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Cloud,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Harici Vision AI (Ollama / OpenRouter)",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = if (settings.remoteAiConfig.isConfigured) "AKTİF" else "OPSİYONEL",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FiraCodeFontFamily),
                        color = if (settings.remoteAiConfig.isConfigured) PhosphorGreen else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Görselleri ve 'Notlarına Sor' sohbetini yerel Ollama sunucunuzda veya OpenRouter / OpenAI uyumlu API ile analiz edin. Hata olursa otomatik olarak çevrimdışı VLM / ML Kit'e düşer.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(12.dp))

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    RemoteAiProvider.entries.forEach { provider ->
                        val selected = remoteProvider == provider
                        Surface(
                            onClick = {
                                val prevDefaultUrl = remoteProvider.defaultBaseUrl
                                val prevDefaultModel = remoteProvider.defaultModel
                                remoteProvider = provider
                                remoteTestSuccess = null
                                remoteTestMessage = null
                                if (provider != RemoteAiProvider.NONE) {
                                    if (remoteBaseUrl.isBlank() || remoteBaseUrl == prevDefaultUrl) {
                                        remoteBaseUrl = provider.defaultBaseUrl
                                    }
                                    if (remoteModelName.isBlank() || remoteModelName == prevDefaultModel) {
                                        remoteModelName = provider.defaultModel
                                    }
                                }
                            },
                            modifier = Modifier.testTag("remote_ai_provider_${provider.name.lowercase()}"),
                            shape = CircleShape,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.background
                        ) {
                            Text(
                                text = provider.labelTr,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }

                if (remoteProvider != RemoteAiProvider.NONE) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = remoteBaseUrl,
                            onValueChange = {
                                remoteBaseUrl = it
                                remoteTestSuccess = null
                                remoteTestMessage = null
                            },
                            label = { Text("Base URL") },
                            placeholder = { Text(remoteProvider.defaultBaseUrl) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FiraCodeFontFamily),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("remote_ai_base_url")
                        )

                        OutlinedTextField(
                            value = remoteApiKey,
                            onValueChange = {
                                remoteApiKey = it
                                remoteTestSuccess = null
                                remoteTestMessage = null
                            },
                            label = {
                                Text(
                                    if (remoteProvider == RemoteAiProvider.OLLAMA) "API Key (opsiyonel)" else "API Key"
                                )
                            },
                            placeholder = { Text("sk-...") },
                            singleLine = true,
                            visualTransformation = if (showRemoteApiKey) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(onClick = { showRemoteApiKey = !showRemoteApiKey }) {
                                    Icon(
                                        imageVector = if (showRemoteApiKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        contentDescription = if (showRemoteApiKey) "Gizle" else "Göster",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            },
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FiraCodeFontFamily),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("remote_ai_api_key")
                        )

                        OutlinedTextField(
                            value = remoteModelName,
                            onValueChange = {
                                remoteModelName = it
                                remoteTestSuccess = null
                                remoteTestMessage = null
                            },
                            label = { Text("Vision Model Adı") },
                            placeholder = { Text(remoteProvider.defaultModel) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FiraCodeFontFamily),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("remote_ai_model_name")
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    val draftConfig = RemoteAiConfig(
                        provider = remoteProvider,
                        baseUrl = remoteBaseUrl.trim(),
                        apiKey = remoteApiKey.trim(),
                        modelName = remoteModelName.trim()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            onClick = {
                                onSaveRemoteAiConfig(draftConfig)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("remote_ai_save_btn"),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary
                        ) {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Kaydet",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                        }

                        Surface(
                            onClick = {
                                if (!isTestingRemoteAi) {
                                    isTestingRemoteAi = true
                                    remoteTestSuccess = null
                                    remoteTestMessage = null
                                    onTestRemoteAiConnection(draftConfig) { res ->
                                        isTestingRemoteAi = false
                                        remoteTestSuccess = res.isSuccess
                                        remoteTestMessage = res.getOrElse {
                                            it.localizedMessage ?: "Bağlantı başarısız"
                                        }
                                    }
                                }
                            },
                            enabled = !isTestingRemoteAi,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("remote_ai_test_btn"),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.background
                        ) {
                            Row(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isTestingRemoteAi) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 1.8.dp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                }
                                Text(
                                    text = if (isTestingRemoteAi) "Test..." else "Bağlantıyı Test Et",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    if (!remoteTestMessage.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = remoteTestMessage.orEmpty(),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FiraCodeFontFamily),
                            color = if (remoteTestSuccess == true) PhosphorGreen else DangerCrimson,
                            modifier = Modifier.testTag("remote_ai_test_status")
                        )
                    }
                } else if (settings.remoteAiConfig.provider != RemoteAiProvider.NONE) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        onClick = {
                            onSaveRemoteAiConfig(RemoteAiConfig(provider = RemoteAiProvider.NONE))
                        },
                        modifier = Modifier.testTag("remote_ai_disable_btn"),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.background
                    ) {
                        Text(
                            text = "Değişikliği Kaydet (Kapat)",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .padding(horizontal = 14.dp, vertical = 9.dp)
                        )
                    }
                }
            }
        }

        // 2. Power Button Digital Assistant & Quick Capture
        item {
            NothingCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Smartphone, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Text("Güç Tuşu & Hızlı Yakala", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                    }
                    Text(
                        text = "ASİSTAN",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FiraCodeFontFamily),
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "Dijital Asistan (Güç Tuşuna Uzun Basma)",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "NetNot'u varsayılan dijital asistan olarak atayın. Güç tuşuna uzun basınca mevcut uygulamanın üzerinde Hızlı Yakala (ACTION_ASSIST) doğrudan açılır; tek dokunuşla ekran görüntüsü yakalayabilir veya sesli/yazılı not ekleyebilirsiniz.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(12.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        onClick = { DigitalAssistantHelper.openAssistantSettings(context) },
                        modifier = Modifier.weight(1f).testTag("btn_assign_system_assistant"),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary
                    ) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Asistan Ata", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary)
                        }
                    }

                    Surface(
                        onClick = {
                            context.startActivity(
                                Intent(context, QuickCaptureActivity::class.java).apply {
                                    action = Intent.ACTION_ASSIST
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                            )
                        },
                        modifier = Modifier.weight(1f).testTag("btn_test_power_capture"),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.background
                    ) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Test Et",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "Asistan & İzin Durumu",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(8.dp))

                PermissionStatusRow(
                    title = "Dijital Asistan (Güç Tuşu)",
                    subtitle = if (isDefaultAssistant) {
                        "Güç tuşuna uzun basınca Hızlı Yakala (ACTION_ASSIST) doğrudan açılır"
                    } else {
                        "Güç tuşuna uzun basınca açılması için NetNot'u seçin"
                    },
                    isGranted = isDefaultAssistant,
                    actionLabel = if (isDefaultAssistant) "Açık" else "Ata",
                    testTag = "status_digital_assistant",
                    onClick = { DigitalAssistantHelper.openAssistantSettings(context) }
                )

                Spacer(modifier = Modifier.height(8.dp))

                PermissionStatusRow(
                    title = "Sessiz Ekran Yakalama (Erişilebilirlik)",
                    subtitle = if (hasSilentAccessibility) {
                        "Diyalogsuz anlık tam ekran SS aktif (tuş yakalama kapalı)"
                    } else {
                        "Her seferinde ekran paylaşım diyaloğu çıkmadan sessiz SS almak için açın"
                    },
                    isGranted = hasSilentAccessibility,
                    actionLabel = if (hasSilentAccessibility) "Açık" else "Aç",
                    testTag = "btn_accessibility_screenshot_settings",
                    onClick = { NetNotAccessibilityService.openAccessibilitySettings(context) }
                )

                Spacer(modifier = Modifier.height(8.dp))

                PermissionStatusRow(
                    title = "Mikrofon İzni (Sesli Not)",
                    subtitle = if (hasMicPermission) "Overlay içinde tek dokunuş / basılı tut kayıt hazır" else "Anlık sesli not için izin gerekli",
                    isGranted = hasMicPermission,
                    actionLabel = if (hasMicPermission) "Açık" else "İzin Ver",
                    testTag = "btn_mic_permission_settings",
                    onClick = { micPermLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                )

                Spacer(modifier = Modifier.height(8.dp))

                PermissionStatusRow(
                    title = "Kaynak Uygulama Algılama",
                    subtitle = if (hasUsageAccess) "Ön plandaki uygulama otomatik eklenir" else "Tüm yakalamalar için kullanım erişimi ver",
                    isGranted = hasUsageAccess,
                    actionLabel = if (hasUsageAccess) "Açık" else "İzin Ver",
                    testTag = "btn_usage_access_settings",
                    onClick = { SourceAppResolver.openUsageStatsSettings(context) }
                )

                Spacer(modifier = Modifier.height(8.dp))

                PermissionStatusRow(
                    title = "Takvim İzni (Otomatik Görev/Etkinlik)",
                    subtitle = if (hasCalendarPermission) "AI tarih tespitleri takvime otomatik eklenir" else "Otomatik takvim eşitlemesi için izin ver",
                    isGranted = hasCalendarPermission,
                    actionLabel = if (hasCalendarPermission) "Açık" else "İzin Ver",
                    testTag = "btn_calendar_permission_settings",
                    onClick = {
                        calendarPermLauncher.launch(
                            arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
                        )
                    }
                )
            }
        }

        // 3. Spaces & Identity (1 clean row)
        item {
            NothingCard(onClick = onOpenSpaceManager) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vault_open_space_manager"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Alanlar & Cihazlar", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Yönet",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // 4. 12-Word Recovery Key
        item {
            NothingCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Kurtarma Anahtarı", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                    Text(
                        text = vaultFingerprint.take(8),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FiraCodeFontFamily),
                        color = PhosphorGreen
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                for (r in 0 until 4) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for (c in 0 until 3) {
                            val idx = r * 3 + c
                            val word = words.getOrNull(idx).orEmpty()
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.background
                            ) {
                                Text(
                                    text = if (revealPhrase) "${idx + 1}. $word" else "${idx + 1}. ••••",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FiraCodeFontFamily),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        onClick = { revealPhrase = !revealPhrase },
                        modifier = Modifier.weight(1f).testTag("vault_toggle_reveal"),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.background
                    ) {
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(if (revealPhrase) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(if (revealPhrase) "Gizle" else "Göster", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Surface(
                        onClick = {
                            clipboard.setText(AnnotatedString(recoveryPhrase))
                            onCopyFeedback("Anahtar kopyalandı")
                        },
                        modifier = Modifier.weight(1f),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.background
                    ) {
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Kopyala", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Surface(
                        onClick = { showImportDialog = true },
                        modifier = Modifier.weight(1f).testTag("vault_import_key_button"),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary
                    ) {
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Key, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Aktar", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                }
            }
        }

        // 4b. E2E Encrypted Export / Import (AES-256-GCM)
        item {
            NothingCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = null,
                            tint = PhosphorGreen,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Şifreli Yedek (E2E)",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                    Text(
                        text = "AES-256-GCM",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FiraCodeFontFamily),
                        color = PhosphorGreen
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Tüm notlar, etiketler, tarihler ve ekler kasa anahtarınızla şifrelenerek dışa veya içe aktarılır. Yedek dosyasında düz metin yer almaz.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = {
                            val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                            exportBackupLauncher.launch("netnot-e2e-backup-$stamp.netnot.json")
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("vault_export_e2e_button"),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary
                    ) {
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Upload,
                                contentDescription = "Şifreli Dışa Aktar",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Dışa Aktar",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }

                    Surface(
                        onClick = {
                            importBackupLauncher.launch(
                                arrayOf("application/json", "text/plain", "application/octet-stream", "*/*")
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("vault_import_e2e_button"),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.background
                    ) {
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Download,
                                contentDescription = "Şifreli İçe Aktar",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "İçe Aktar",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        // 5. Appearance, Widget Privacy & Device Name
        item {
            NothingCard {
                Text("Görünüm", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                Spacer(modifier = Modifier.height(10.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppThemeMode.entries.forEach { mode ->
                        val active = settings.themeMode == mode
                        Surface(
                            onClick = { onThemeModeChange(mode) },
                            modifier = Modifier.weight(1f).testTag("theme_${mode.name.lowercase()}"),
                            shape = CircleShape,
                            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.background
                        ) {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .padding(vertical = 9.dp, horizontal = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = mode.labelTr,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.Widgets, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        Text("Widget gizlilik", style = MaterialTheme.typography.bodyLarge)
                    }
                    Switch(
                        checked = settings.widgetPrivacyMask,
                        onCheckedChange = onWidgetPrivacyMaskChange,
                        modifier = Modifier.testTag("switch_widget_privacy")
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        BasicTextField(
                            value = aliasDraft,
                            onValueChange = { aliasDraft = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            decorationBox = { inner ->
                                if (aliasDraft.isEmpty()) {
                                    Text("Cihaz adı", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                inner()
                            }
                        )
                    }
                    Surface(
                        onClick = {
                            onDeviceAliasChange(aliasDraft)
                            onCopyFeedback("Kaydedildi")
                        },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.background
                    ) {
                        Text(
                            text = "Kaydet",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .padding(horizontal = 16.dp, vertical = 11.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionStatusRow(
    title: String,
    subtitle: String,
    isGranted: Boolean,
    actionLabel: String,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Surface(
            onClick = onClick,
            modifier = Modifier.testTag(testTag),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.background
        ) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelMedium,
                color = if (isGranted) PhosphorGreen else MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            )
        }
    }
}
