package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.ai.LocalAiEngine
import com.example.ai.LocalVisionAiEngine
import com.example.ai.StructuredAiPipeline
import com.example.ai.VisualAiAnalysis
import com.example.assist.AssistCaptureBridge
import com.example.audio.VoiceCaptureManager
import com.example.capture.ScreenCaptureService
import com.example.capture.SourceAppInfo
import com.example.capture.SourceAppResolver
import com.example.crypto.RecoveryWordlist
import com.example.crypto.VaultCryptoManager
import com.example.data.VaultRepository
import com.example.data.local.NetNotDatabase
import com.example.data.local.VaultPreferences
import com.example.model.AppThemeMode
import com.example.model.PERSONAL_SPACE_ID
import com.example.model.VaultItem
import com.example.model.VaultItemType
import com.example.ui.components.DotMatrixWaveform
import com.example.ui.screens.AttachmentImageHelper
import com.example.ui.screens.ScreenshotAnnotatorScreen
import com.example.ui.theme.NetNotTheme
import com.example.widget.NetNotWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val EssentialAccentGold = Color(0xFFFFC107)
private val EssentialAccentOrange = Color(0xFFFF6611)

/**
 * Essential Space-inspired system-wide Quick Capture Overlay Activity.
 *
 * Triggered directly over any active app via:
 * - Power Button Long-Press (when NetNot is assigned as Android Digital Assistant via `ACTION_ASSIST`)
 * - Quick Settings Tile (`NetNotQuickCaptureTileService`)
 * - Share Screenshot / Text -> NetNot (`ACTION_SEND`)
 *
 * Features:
 * - Large centered rounded screenshot visual context card framed by a thin amber-orange accent border
 * - Live on-device Vision + Structured AI analysis badge (auto-extracts bills, dates, appointments)
 * - Clean single-row bottom pill bar: [Mic]  [Not ekle...]  [Send Arrow]
 * - Automatic background Task & Calendar creation on save
 */
class QuickCaptureActivity : ComponentActivity() {

    companion object {
        const val ACTION_ASSIST_OVERLAY = "com.example.ACTION_ASSIST_OVERLAY"
        const val EXTRA_ASSIST_SESSION_ID = "extra_assist_session_id"
    }

    private lateinit var crypto: VaultCryptoManager
    private lateinit var preferences: VaultPreferences
    private lateinit var repository: VaultRepository
    private lateinit var voiceManager: VoiceCaptureManager

    private var isHardwareKeyHeldForVoice = false
    private var activeAssistSessionId: Long? = null

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val newSid = intent.getLongExtra(EXTRA_ASSIST_SESSION_ID, -1L)
        if (newSid > 0L) {
            activeAssistSessionId = newSid
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        crypto = VaultCryptoManager()
        preferences = VaultPreferences(applicationContext)
        val db = NetNotDatabase.getInstance(applicationContext)
        repository = VaultRepository(
            context = applicationContext,
            dao = db.vaultDao(),
            spaceDao = db.spaceHierarchyDao(),
            crypto = crypto,
            preferences = preferences,
            onWidgetRefreshRequested = { NetNotWidgetProvider.requestUpdateAll(applicationContext) }
        )
        voiceManager = VoiceCaptureManager(applicationContext, lifecycleScope)

        val sharedImageUri: Uri? = if (intent?.action == Intent.ACTION_SEND && intent.type?.startsWith("image/") == true) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
        } else null

        val sharedPlainText: String? = if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()?.takeIf { it.isNotEmpty() }
        } else null

        val openDirectMarkup = intent?.getStringExtra(NetNotWidgetProvider.EXTRA_LAUNCH_ACTION) == "ACTION_SCREENSHOT_MARKUP"
        val incomingSessionId = intent?.getLongExtra(EXTRA_ASSIST_SESSION_ID, -1L)?.takeIf { it > 0L }
        activeAssistSessionId = incomingSessionId
        val initialBridgePayload = AssistCaptureBridge.payload.value?.takeIf {
            incomingSessionId == null || it.sessionId == incomingSessionId
        }
        val initialSourceApp = initialBridgePayload?.sourceApp ?: SourceAppResolver.detectForegroundApp(this, intent)

        setContent {
            val bridgePayload by AssistCaptureBridge.payload.collectAsStateWithLifecycle()
            var themeMode by remember { mutableStateOf(AppThemeMode.DARK) }
            var vaultReady by remember { mutableStateOf(false) }
            var showAnnotator by remember { mutableStateOf(openDirectMarkup) }
            var isCapturingScreen by remember { mutableStateOf(false) }
            var capturedFileName by remember { mutableStateOf<String?>(initialBridgePayload?.savedFileName) }
            var capturedBitmap by remember { mutableStateOf<Bitmap?>(initialBridgePayload?.bitmap) }
            var sourceApp by remember { mutableStateOf<SourceAppInfo?>(initialSourceApp) }
            var assistScreenText by remember { mutableStateOf(initialBridgePayload?.assistScreenText.orEmpty()) }
            var visualAnalysis by remember { mutableStateOf<VisualAiAnalysis?>(null) }
            var isAnalyzingImage by remember { mutableStateOf(false) }
            var savedAudioFile by remember { mutableStateOf<String?>(null) }
            var savedAudioDuration by remember { mutableStateOf(0) }
            val voiceState by voiceManager.recordingState.collectAsStateWithLifecycle()
            val scope = rememberCoroutineScope()

            // Sync silent VoiceInteractionSession screenshot + AssistStructure context reactively
            LaunchedEffect(bridgePayload) {
                val p = bridgePayload ?: return@LaunchedEffect
                if (activeAssistSessionId != null && p.sessionId != activeAssistSessionId) return@LaunchedEffect
                if (p.bitmap != null && capturedBitmap == null) {
                    capturedBitmap = p.bitmap
                }
                if (p.savedFileName != null && capturedFileName == null) {
                    capturedFileName = p.savedFileName
                }
                if (p.sourceApp != null) {
                    sourceApp = p.sourceApp
                }
                if (p.assistScreenText.isNotBlank()) {
                    assistScreenText = p.assistScreenText
                }
            }

            val screenCaptureLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult()
            ) { res ->
                val data = res.data
                if (res.resultCode == Activity.RESULT_OK && data != null) {
                    // Hide overlay UI completely while MediaProjection captures the clean screen behind us
                    isCapturingScreen = true
                    ScreenCaptureService.startCapture(this, res.resultCode, data)
                } else {
                    isCapturingScreen = false
                }
            }

            val requestSystemScreenshot: () -> Unit = {
                if (sourceApp == null) {
                    sourceApp = SourceAppResolver.detectForegroundApp(this, intent)
                }
                val mgr = getSystemService(MediaProjectionManager::class.java)
                if (mgr != null) {
                    screenCaptureLauncher.launch(mgr.createScreenCaptureIntent())
                } else {
                    showAnnotator = true
                }
            }

            // Receive freshly captured screenshot from ScreenCaptureService directly into the Essential card
            LaunchedEffect(Unit) {
                ScreenCaptureService.capturedFileFlow.collect { fileName ->
                    isCapturingScreen = false
                    capturedFileName = fileName
                    val bmp = withContext(Dispatchers.IO) {
                        AttachmentImageHelper.loadAttachmentBitmap(this@QuickCaptureActivity, fileName)
                    }
                    capturedBitmap = bmp
                }
            }

            // If launched with a shared screenshot URI, import it straight into the Essential card
            LaunchedEffect(sharedImageUri) {
                if (sharedImageUri != null) {
                    val imported = withContext(Dispatchers.IO) {
                        val bmp = AttachmentImageHelper.decodeUriBitmap(this@QuickCaptureActivity, sharedImageUri)
                        if (bmp != null) {
                            val fname = AttachmentImageHelper.saveBitmap(this@QuickCaptureActivity, bmp)
                            fname to bmp
                        } else null
                    }
                    if (imported != null) {
                        capturedFileName = imported.first
                        capturedBitmap = imported.second
                    }
                }
            }

            // Automatically run lightweight on-device Vision + Structured AI whenever screenshot or AssistStructure text arrives
            LaunchedEffect(capturedFileName, capturedBitmap, assistScreenText, sourceApp) {
                val bmp = capturedBitmap
                if (bmp == null && assistScreenText.isBlank()) return@LaunchedEffect
                isAnalyzingImage = true
                val activeSource = sourceApp
                if (bmp != null) {
                    val analysis = withContext(Dispatchers.Default) {
                        LocalVisionAiEngine.analyzeBitmap(
                            bitmap = bmp,
                            sourceAppName = activeSource?.displayName,
                            sourceAppPackage = activeSource?.packageName
                        )
                    }
                    val combinedText = listOf(analysis.extractedText, assistScreenText)
                        .filter { it.isNotBlank() }
                        .joinToString("\n")
                    val resolvedSource = activeSource ?: SourceAppResolver.inferFromOcrText(combinedText)
                    if (sourceApp == null && resolvedSource != null) {
                        sourceApp = resolvedSource
                    }
                    val enriched = withContext(Dispatchers.Default) {
                        StructuredAiPipeline.extract(
                            title = "",
                            content = "",
                            ocrText = combinedText,
                            sourceAppName = resolvedSource?.displayName,
                            sourceAppPackage = resolvedSource?.packageName
                        )
                    }
                    visualAnalysis = analysis.copy(
                        extractedText = combinedText,
                        structured = enriched
                    )
                } else if (assistScreenText.isNotBlank()) {
                    val structured = withContext(Dispatchers.Default) {
                        StructuredAiPipeline.extract(
                            title = "",
                            content = "",
                            ocrText = assistScreenText,
                            sourceAppName = activeSource?.displayName,
                            sourceAppPackage = activeSource?.packageName
                        )
                    }
                    visualAnalysis = VisualAiAnalysis(
                        extractedText = assistScreenText,
                        detectedObjects = emptyList(),
                        suggestedTitle = structured.structuredTitle,
                        suggestedTags = structured.tags,
                        detectedActions = emptyList(),
                        structured = structured
                    )
                }
                isAnalyzingImage = false
            }

            LaunchedEffect(Unit) {
                val settings = preferences.getCurrentSettings()
                themeMode = settings.themeMode
                val unsealed = settings.sealedRecoveryPhrase?.let { crypto.unsealPhraseFromDeviceStorage(it) }
                if (unsealed != null && RecoveryWordlist.isValidPhrase(unsealed)) {
                    crypto.unlockWithRecoveryPhrase(unsealed)
                    repository.ensureRootIdentityAndUnlockSpaces()
                    vaultReady = true

                    if (sharedPlainText != null) {
                        val isUrl = sharedPlainText.startsWith("http://", true) || sharedPlainText.startsWith("https://", true)
                        val firstLine = sharedPlainText.lines().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
                        val title = if (isUrl) {
                            sharedPlainText.removePrefix("https://").removePrefix("http://").substringBefore("/").take(42)
                        } else firstLine.take(52)
                        val tags = buildList {
                            if (isUrl) add("bağlantı")
                            add("paylaşım")
                            addAll(LocalAiEngine.suggestTags(title, sharedPlainText, 3))
                        }.distinct().take(5)
                        val saved = repository.saveItem(
                            VaultItem(
                                spaceId = PERSONAL_SPACE_ID,
                                type = VaultItemType.NOTE,
                                pageIcon = "",
                                title = title.ifBlank { "Not" },
                                content = sharedPlainText,
                                tags = tags,
                                sourceAppName = sourceApp?.displayName,
                                sourceAppPackage = sourceApp?.packageName
                            )
                        )
                        runBackgroundAiAndToast(saved, "")
                        finish()
                    }
                }
            }

            NetNotTheme(themeMode = themeMode) {
                when {
                    isCapturingScreen -> {
                        // 100% transparent pass-through while capturing underlying screen
                        Box(modifier = Modifier.fillMaxSize().background(Color.Transparent))
                    }

                    showAnnotator -> {
                        ScreenshotAnnotatorScreen(
                            initialBitmap = capturedBitmap,
                            initialUri = if (capturedBitmap == null) sharedImageUri else null,
                            onRequestSystemCapture = requestSystemScreenshot,
                            onSaveAnnotatedImage = { fileName, caption, ocrText, objectTags ->
                                scope.launch(Dispatchers.Default) {
                                    if (vaultReady) {
                                        val cleanOcr = ocrText.trim().ifBlank { visualAnalysis?.extractedText.orEmpty().trim() }
                                        val body = buildString {
                                            append("![image]($fileName)")
                                            if (caption.isNotBlank()) {
                                                appendLine()
                                                append(caption.trim())
                                            }
                                        }.trim()
                                        val structured = StructuredAiPipeline.extract(
                                            title = caption.trim(),
                                            content = caption.trim(),
                                            ocrText = cleanOcr,
                                            sourceAppName = sourceApp?.displayName,
                                            sourceAppPackage = sourceApp?.packageName
                                        )
                                        val title = caption.trim().ifBlank {
                                            if (structured.shouldAutoCreateTaskAndCalendar) structured.structuredTitle
                                            else visualAnalysis?.suggestedTitle ?: "Not"
                                        }
                                        val mergedTags = buildList {
                                            if (structured.shouldAutoCreateTaskAndCalendar) add("task")
                                            addAll(structured.tags)
                                            addAll(objectTags)
                                        }.distinct().take(6)
                                        val saved = repository.saveItem(
                                            VaultItem(
                                                spaceId = PERSONAL_SPACE_ID,
                                                type = VaultItemType.NOTE,
                                                pageIcon = "",
                                                title = title,
                                                content = body,
                                                imageFileName = fileName,
                                                ocrText = cleanOcr.takeIf { it.isNotBlank() },
                                                dueDateMillis = structured.dueDateMillis,
                                                endTimeMillis = structured.endTimeMillis,
                                                priority = structured.priority,
                                                aiSummary = structured.structuredDetails.takeIf { it.isNotBlank() },
                                                tags = mergedTags,
                                                sourceAppName = sourceApp?.displayName,
                                                sourceAppPackage = sourceApp?.packageName
                                            )
                                        )
                                        runBackgroundAiAndToast(saved, cleanOcr)
                                    }
                                    withContext(Dispatchers.Main) { finish() }
                                }
                            },
                            onDismiss = {
                                if (openDirectMarkup && capturedFileName == null) finish() else showAnnotator = false
                            }
                        )
                    }

                    else -> {
                        EssentialSpaceCaptureOverlay(
                            vaultReady = vaultReady,
                            capturedBitmap = capturedBitmap,
                            sourceApp = sourceApp,
                            isAnalyzingImage = isAnalyzingImage,
                            visualAnalysis = visualAnalysis,
                            voiceRecording = voiceState.isRecording,
                            voiceDurationSec = voiceState.elapsedSeconds,
                            voiceAmplitudes = voiceState.amplitudeHistory,
                            hasRecordedAudio = savedAudioFile != null,
                            recordedAudioDuration = savedAudioDuration,
                            onRequestScreenshot = requestSystemScreenshot,
                            onOpenMarkupEditor = { showAnnotator = true },
                            onToggleVoiceRecording = {
                                if (voiceState.isRecording) {
                                    val (fileName, durationSec) = voiceManager.stopRecording()
                                    if (fileName != null && durationSec >= 1) {
                                        savedAudioFile = fileName
                                        savedAudioDuration = durationSec
                                    }
                                } else if (ContextCompat.checkSelfPermission(
                                        this,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                ) {
                                    voiceManager.startRecording()
                                }
                            },
                            onClearRecordedAudio = {
                                savedAudioFile = null
                                savedAudioDuration = 0
                            },
                            onSubmitCapture = { noteText ->
                                scope.launch(Dispatchers.Default) {
                                    if (voiceState.isRecording) {
                                        val (fn, dur) = voiceManager.stopRecording()
                                        if (fn != null && dur >= 1) {
                                            savedAudioFile = fn
                                            savedAudioDuration = dur
                                        }
                                    }
                                    if (!vaultReady) {
                                        withContext(Dispatchers.Main) { finish() }
                                        return@launch
                                    }
                                    val trimmedNote = noteText.trim()
                                    val bmpSnapshot = capturedBitmap
                                    val imgFile = capturedFileName ?: if (bmpSnapshot != null) {
                                        withContext(Dispatchers.IO) {
                                            runCatching { AttachmentImageHelper.saveBitmap(this@QuickCaptureActivity, bmpSnapshot) }.getOrNull()
                                        }
                                    } else null
                                    val audioFile = savedAudioFile
                                    val audioDur = savedAudioDuration
                                    if (trimmedNote.isEmpty() && imgFile == null && audioFile == null && assistScreenText.isBlank()) {
                                        return@launch
                                    }

                                    val ocrBg = listOf(visualAnalysis?.extractedText.orEmpty(), assistScreenText)
                                        .filter { it.isNotBlank() }
                                        .distinct()
                                        .joinToString("\n")
                                    val activeSource = sourceApp
                                    val structured = StructuredAiPipeline.extract(
                                        title = trimmedNote,
                                        content = trimmedNote,
                                        ocrText = ocrBg,
                                        sourceAppName = activeSource?.displayName,
                                        sourceAppPackage = activeSource?.packageName
                                    )

                                    val smartTitle = when {
                                        trimmedNote.isNotBlank() -> trimmedNote.lines().first().take(58)
                                        structured.shouldAutoCreateTaskAndCalendar -> structured.structuredTitle
                                        !visualAnalysis?.suggestedTitle.isNullOrBlank() -> visualAnalysis!!.suggestedTitle
                                        audioFile != null -> "Sesli Not (${audioDur}s)"
                                        activeSource != null -> "${activeSource.displayName} Notu"
                                        else -> "Not"
                                    }

                                    val body = buildString {
                                        if (imgFile != null) {
                                            append("![image]($imgFile)")
                                        }
                                        if (trimmedNote.isNotBlank()) {
                                            if (isNotEmpty()) appendLine()
                                            append(trimmedNote)
                                        }
                                    }.trim()

                                    val tags = buildList {
                                        if (structured.shouldAutoCreateTaskAndCalendar) add("task")
                                        structured.tags.forEach { add(it) }
                                        visualAnalysis?.suggestedTags?.forEach { add(it) }
                                        if (audioFile != null) add("ses")
                                    }.distinct().take(6)

                                    val saved = repository.saveItem(
                                        VaultItem(
                                            spaceId = PERSONAL_SPACE_ID,
                                            type = VaultItemType.NOTE,
                                            pageIcon = "",
                                            title = smartTitle,
                                            content = body,
                                            imageFileName = imgFile,
                                            ocrText = ocrBg.takeIf { it.isNotBlank() },
                                            audioFileName = audioFile,
                                            audioDurationSec = audioDur,
                                            dueDateMillis = structured.dueDateMillis,
                                            endTimeMillis = structured.endTimeMillis,
                                            priority = structured.priority,
                                            aiSummary = structured.structuredDetails.takeIf { it.isNotBlank() },
                                            sourceAppName = activeSource?.displayName,
                                            sourceAppPackage = activeSource?.packageName,
                                            tags = tags
                                        )
                                    )
                                    runBackgroundAiAndToast(saved, ocrBg)
                                    withContext(Dispatchers.Main) { finish() }
                                }
                            },
                            onOpenFullApp = {
                                startActivity(Intent(this, MainActivity::class.java).apply {
                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                                })
                                finish()
                            },
                            onDismiss = { finish() }
                        )
                    }
                }
            }
        }
    }

    private suspend fun runBackgroundAiAndToast(saved: VaultItem, ocrText: String) {
        val existing = runCatching { repository.activeItemsFlow.first() }.getOrDefault(emptyList())
        val outcome = StructuredAiPipeline.processSavedItemInBackground(
            context = applicationContext,
            repository = repository,
            sourceItem = saved,
            existingItems = existing,
            knownOcrText = ocrText,
            forceCalendarSync = true
        )
        val toastMsg = outcome?.userNotice ?: "NetNot'a kaydedildi"
        withContext(Dispatchers.Main) {
            Toast.makeText(applicationContext, toastMsg, Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Power Long-Press / Essential Key hold-to-talk support only (no multi-tap complexity).
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val isAssistKey = event.keyCode == KeyEvent.KEYCODE_ASSIST ||
            event.keyCode == KeyEvent.KEYCODE_VOICE_ASSIST
        if (isAssistKey) {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> {
                    if (event.repeatCount == 0 &&
                        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                    ) {
                        isHardwareKeyHeldForVoice = true
                        voiceManager.startRecording()
                    }
                    return true
                }
                KeyEvent.ACTION_UP -> {
                    if (isHardwareKeyHeldForVoice) {
                        isHardwareKeyHeldForVoice = false
                        val (fileName, durationSec) = voiceManager.stopRecording()
                        if (fileName != null && durationSec >= 1) {
                            lifecycleScope.launch(Dispatchers.Default) {
                                if (crypto.isUnlocked()) {
                                    val holdSource = SourceAppResolver.detectForegroundApp(this@QuickCaptureActivity, intent)
                                    val saved = repository.saveItem(
                                        VaultItem(
                                            spaceId = PERSONAL_SPACE_ID,
                                            type = VaultItemType.NOTE,
                                            pageIcon = "",
                                            title = "Sesli Not (${durationSec}s)",
                                            content = "",
                                            audioFileName = fileName,
                                            audioDurationSec = durationSec,
                                            sourceAppName = holdSource?.displayName,
                                            sourceAppPackage = holdSource?.packageName,
                                            tags = listOf("ses")
                                        )
                                    )
                                    runBackgroundAiAndToast(saved, "")
                                }
                                withContext(Dispatchers.Main) { finish() }
                            }
                        }
                    }
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        super.onDestroy()
        AssistCaptureBridge.clearSession(activeAssistSessionId)
        voiceManager.destroy()
    }
}

/**
 * Essential Space-style Quick Capture Overlay:
 * - Centered large rounded visual context card with thin amber/orange accent border
 * - Subtle live AI insight chip underneath when structured data (bills/dates/events) is detected
 * - Clean single-row bottom pill bar: [Mic]  [Not ekle...]  [Send Arrow]
 */
@Composable
private fun EssentialSpaceCaptureOverlay(
    vaultReady: Boolean,
    capturedBitmap: Bitmap?,
    sourceApp: SourceAppInfo?,
    isAnalyzingImage: Boolean,
    visualAnalysis: VisualAiAnalysis?,
    voiceRecording: Boolean,
    voiceDurationSec: Int,
    voiceAmplitudes: List<Float>,
    hasRecordedAudio: Boolean,
    recordedAudioDuration: Int,
    onRequestScreenshot: () -> Unit,
    onOpenMarkupEditor: () -> Unit,
    onToggleVoiceRecording: () -> Unit,
    onClearRecordedAudio: () -> Unit,
    onSubmitCapture: (String) -> Unit,
    onOpenFullApp: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var draft by remember { mutableStateOf("") }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onToggleVoiceRecording()
    }

    val accentBorderBrush = remember {
        Brush.linearGradient(
            colors = listOf(EssentialAccentGold, EssentialAccentOrange)
        )
    }

    val canSubmit = vaultReady && (
        draft.isNotBlank() ||
            capturedBitmap != null ||
            hasRecordedAudio ||
            voiceRecording
        )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Minimal Floating Actions (stays cleanly over user's active app)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (capturedBitmap == null) {
                    Surface(
                        onClick = onRequestScreenshot,
                        modifier = Modifier.testTag("quick_capture_take_ss"),
                        shape = CircleShape,
                        color = Color(0xFF1A1A1E)
                    ) {
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Screenshot,
                                contentDescription = "Ekran Görüntüsü",
                                tint = EssentialAccentGold,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Ekran Yakala",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White
                            )
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.width(8.dp))
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        onClick = onOpenFullApp,
                        shape = CircleShape,
                        color = Color(0xFF1A1A1E)
                    ) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(44.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.OpenInFull,
                                contentDescription = "Uygulamayı Aç",
                                tint = Color.White.copy(alpha = 0.82f),
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                    Surface(
                        onClick = onDismiss,
                        shape = CircleShape,
                        color = Color(0xFF1A1A1E)
                    ) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(44.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Kapat",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // CENTER: Large Essential Space Visual Context Card with Amber/Orange Accent Border
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 18.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (capturedBitmap != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 240.dp, max = 460.dp)
                                .clip(RoundedCornerShape(26.dp))
                                .background(Color(0xFF101013))
                                .border(
                                    width = 1.75.dp,
                                    brush = accentBorderBrush,
                                    shape = RoundedCornerShape(26.dp)
                                )
                                .testTag("quick_capture_screenshot_card")
                        ) {
                            Image(
                                bitmap = capturedBitmap.asImageBitmap(),
                                contentDescription = "Yakalanan ekran görüntüsü",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 240.dp, max = 460.dp)
                            )

                            if (sourceApp != null) {
                                Surface(
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(12.dp)
                                        .testTag("quick_capture_source_app_badge"),
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.78f),
                                    border = BorderStroke(0.75.dp, EssentialAccentGold.copy(alpha = 0.5f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Apps,
                                            contentDescription = null,
                                            tint = EssentialAccentGold,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = "Kaynak: ${sourceApp.displayName}",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            Surface(
                                onClick = onOpenMarkupEditor,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(12.dp),
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.72f)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Crop,
                                        contentDescription = "Kırp ve Düzenle",
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Kırp",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White
                                    )
                                }
                            }
                        }

                        // Live On-Device AI Context Pill below screenshot
                        when {
                            isAnalyzingImage -> {
                                Surface(
                                    shape = CircleShape,
                                    color = Color(0xFF19191E)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(12.dp),
                                            strokeWidth = 1.6.dp,
                                            color = EssentialAccentGold
                                        )
                                        Text(
                                            text = "AI analiz ediyor...",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color.White.copy(alpha = 0.78f)
                                        )
                                    }
                                }
                            }

                            visualAnalysis?.structured?.shouldAutoCreateTaskAndCalendar == true -> {
                                val st = visualAnalysis.structured
                                Surface(
                                    shape = CircleShape,
                                    color = Color(0xFF1F1912),
                                    border = BorderStroke(0.8.dp, EssentialAccentOrange.copy(alpha = 0.6f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.AutoAwesome,
                                            contentDescription = null,
                                            tint = EssentialAccentGold,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "${st.structuredTitle} · Görev & Takvim",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // Clean Visual Context Placeholder Card (1-tap captures underlying app screen!)
                        Surface(
                            onClick = onRequestScreenshot,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                                .border(
                                    width = 1.5.dp,
                                    brush = accentBorderBrush,
                                    shape = RoundedCornerShape(26.dp)
                                )
                                .testTag("quick_capture_visual_prompt_card"),
                            shape = RoundedCornerShape(26.dp),
                            color = Color(0xFF141418).copy(alpha = 0.92f)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(CircleShape)
                                        .background(EssentialAccentOrange.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Screenshot,
                                        contentDescription = "Ekran Yakala",
                                        tint = EssentialAccentGold,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(14.dp))
                                Text(
                                    text = "Ekran Görüntüsü Yakala",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = if (sourceApp != null) {
                                        "Kaynak: ${sourceApp.displayName}"
                                    } else {
                                        "Görsel bağlam ekle veya alttan not / ses kaydet"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (sourceApp != null) EssentialAccentGold else Color.White.copy(alpha = 0.56f)
                                )
                            }
                        }
                    }

                    if (hasRecordedAudio && !voiceRecording) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF1D1D22)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Mic,
                                    contentDescription = null,
                                    tint = EssentialAccentOrange,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Ses kaydı hazır (${recordedAudioDuration}s)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White
                                )
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Ses kaydını sil",
                                    tint = Color.White.copy(alpha = 0.6f),
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable { onClearRecordedAudio() }
                                )
                            }
                        }
                    }
                }
            }

            // BOTTOM: Clean Single-Row Essential Space Pill Bar: [Mic]  [Not ekle...]  [Send Arrow]
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                shape = RoundedCornerShape(32.dp),
                color = Color(0xFF17171B),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                shadowElevation = 10.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Left: Microphone button
                    Surface(
                        onClick = {
                            val hasMic = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (!hasMic) {
                                micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onToggleVoiceRecording()
                            }
                        },
                        modifier = Modifier.testTag("quick_capture_mic_button"),
                        shape = CircleShape,
                        color = if (voiceRecording) EssentialAccentOrange else Color(0xFF232329)
                    ) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (voiceRecording) Icons.Filled.Stop else Icons.Filled.Mic,
                                contentDescription = if (voiceRecording) "Kaydı Durdur" else "Ses Kaydet",
                                tint = if (voiceRecording) Color.White else Color.White.copy(alpha = 0.88f),
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }

                    // Center: Live Waveform (while recording) OR "Not ekle..." input
                    if (voiceRecording) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                DotMatrixWaveform(amplitudes = voiceAmplitudes, isRecording = true)
                            }
                            Text(
                                text = "${voiceDurationSec}s",
                                style = MaterialTheme.typography.labelLarge,
                                color = EssentialAccentOrange
                            )
                        }
                    } else {
                        BasicTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp, vertical = 8.dp)
                                .testTag("quick_capture_note_input"),
                            maxLines = 3,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White),
                            cursorBrush = SolidColor(EssentialAccentOrange),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(
                                onSend = { if (canSubmit) onSubmitCapture(draft) }
                            ),
                            decorationBox = { inner ->
                                if (draft.isEmpty()) {
                                    Text(
                                        text = "Not ekle...",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = Color.White.copy(alpha = 0.45f)
                                    )
                                }
                                inner()
                            }
                        )
                    }

                    Spacer(modifier = Modifier.width(2.dp))

                    // Right: Send / Save Arrow Button
                    Surface(
                        onClick = { if (canSubmit) onSubmitCapture(draft) },
                        enabled = canSubmit,
                        modifier = Modifier.testTag("quick_capture_send_button"),
                        shape = CircleShape,
                        color = if (canSubmit) EssentialAccentOrange else Color(0xFF26262C)
                    ) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ArrowUpward,
                                contentDescription = "Kaydet",
                                tint = if (canSubmit) Color.White else Color.White.copy(alpha = 0.35f),
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
