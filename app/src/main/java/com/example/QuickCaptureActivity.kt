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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.ai.LocalAiEngine
import com.example.ai.LocalVisionAiEngine
import com.example.ai.StructuredAiPipeline
import com.example.ai.VisualAiAnalysis
import com.example.assist.AssistCaptureBridge
import com.example.audio.VoiceCaptureManager
import com.example.capture.NetNotAccessibilityService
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val EssentialAccentGold = Color(0xFFFFC107)
private val EssentialAccentOrange = Color(0xFFFF6611)

private enum class QuickCaptureTypeMode {
    AUTO,
    FORCE_NOTE,
    FORCE_TASK
}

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
        const val EXTRA_HOLD_VOICE_ACTIVE = "extra_hold_voice_active"
        const val EXTRA_REQUEST_MIC_PERMISSION = "extra_request_mic_permission"
    }

    private lateinit var crypto: VaultCryptoManager
    private lateinit var preferences: VaultPreferences
    private lateinit var repository: VaultRepository
    private lateinit var voiceManager: VoiceCaptureManager

    private var isHardwareKeyHeldForVoice = false
    private var activeSubmitCapture: ((String) -> Unit)? = null
    private val activeAssistSessionIdState = mutableStateOf<Long?>(null)
    private val assistLaunchNonceState = mutableStateOf(0L)
    private var latestLaunchIntent: Intent? = null

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        latestLaunchIntent = intent
        val newSid = intent.getLongExtra(EXTRA_ASSIST_SESSION_ID, -1L).takeIf { it > 0L }
        activeAssistSessionIdState.value = newSid
        assistLaunchNonceState.value = System.nanoTime()
        AssistCaptureBridge.markOverlayVisible(newSid)
    }

    override fun onResume() {
        super.onResume()
        AssistCaptureBridge.markOverlayVisible(activeAssistSessionIdState.value)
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
        val requestMicOnStart = intent?.getBooleanExtra(EXTRA_REQUEST_MIC_PERMISSION, false) == true
        activeAssistSessionIdState.value = incomingSessionId
        AssistCaptureBridge.markOverlayVisible(incomingSessionId)
        latestLaunchIntent = intent
        val initialBridgePayload = AssistCaptureBridge.payload.value?.takeIf {
            incomingSessionId == null || it.sessionId == incomingSessionId
        }
        val initialSourceApp = initialBridgePayload?.sourceApp ?: SourceAppResolver.detectForegroundApp(this, intent)
        val initialAssistContextText = initialBridgePayload?.assistScreenText
            ?.takeIf { it.isNotBlank() }
            ?: extractAssistContextText(intent)

        setContent {
            val bridgePayload by AssistCaptureBridge.payload.collectAsStateWithLifecycle()
            val globalHoldVoice by AssistCaptureBridge.holdVoiceState.collectAsStateWithLifecycle()
            val activeSessionId by activeAssistSessionIdState
            val assistLaunchNonce by assistLaunchNonceState
            var themeMode by remember { mutableStateOf(AppThemeMode.DARK) }
            var vaultReady by remember { mutableStateOf(false) }
            var showAnnotator by remember { mutableStateOf(openDirectMarkup) }
            var isCapturingScreen by remember { mutableStateOf(false) }
            var capturedFileName by remember { mutableStateOf<String?>(initialBridgePayload?.savedFileName) }
            var capturedBitmap by remember { mutableStateOf<Bitmap?>(initialBridgePayload?.bitmap) }
            var screenshotErrorMessage by remember { mutableStateOf<String?>(initialBridgePayload?.screenshotErrorMessage) }
            var sourceApp by remember { mutableStateOf<SourceAppInfo?>(initialSourceApp) }
            var assistScreenText by remember { mutableStateOf(initialAssistContextText) }
            var visualAnalysis by remember { mutableStateOf<VisualAiAnalysis?>(null) }
            var isAnalyzingImage by remember { mutableStateOf(false) }
            var savedAudioFile by remember { mutableStateOf<String?>(null) }
            var savedAudioDuration by remember { mutableStateOf(0) }
            var captureTypeMode by remember { mutableStateOf(QuickCaptureTypeMode.AUTO) }
            var handledAutoSubmitNonce by remember { mutableStateOf(0L) }
            var isSavingCapture by remember { mutableStateOf(false) }
            var includeScreenshot by remember { mutableStateOf(false) }
            var inlineCropLeft by remember { mutableStateOf(0f) }
            var inlineCropTop by remember { mutableStateOf(0f) }
            var inlineCropRight by remember { mutableStateOf(1f) }
            var inlineCropBottom by remember { mutableStateOf(1f) }
            val voiceState by voiceManager.recordingState.collectAsStateWithLifecycle()
            val playbackState by voiceManager.playbackState.collectAsStateWithLifecycle()
            val scope = rememberCoroutineScope()

            val activityMicPermLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                if (granted) {
                    voiceManager.startRecording()
                }
            }

            LaunchedEffect(requestMicOnStart) {
                if (requestMicOnStart &&
                    ContextCompat.checkSelfPermission(
                        this@QuickCaptureActivity,
                        Manifest.permission.RECORD_AUDIO
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    activityMicPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }

            // Reset overlay state cleanly whenever a new Digital Assistant ACTION_ASSIST intent arrives via onNewIntent()
            LaunchedEffect(activeSessionId, assistLaunchNonce) {
                if (activeSessionId == null && assistLaunchNonce == 0L) return@LaunchedEffect
                val incoming = latestLaunchIntent ?: intent
                val sid = activeSessionId
                if (sid != null) {
                    AssistCaptureBridge.markOverlayVisible(sid)
                }
                val p = sid?.let { id -> AssistCaptureBridge.payload.value?.takeIf { it.sessionId == id } }
                capturedBitmap = p?.bitmap
                capturedFileName = p?.savedFileName
                includeScreenshot = false
                inlineCropLeft = 0f
                inlineCropTop = 0f
                inlineCropRight = 1f
                inlineCropBottom = 1f
                screenshotErrorMessage = p?.screenshotErrorMessage
                sourceApp = p?.sourceApp ?: SourceAppResolver.detectForegroundApp(this@QuickCaptureActivity, incoming)
                assistScreenText = p?.assistScreenText?.takeIf { it.isNotBlank() }
                    ?: extractAssistContextText(incoming)
                visualAnalysis = null
                captureTypeMode = QuickCaptureTypeMode.AUTO
            }

            // Sync silent AccessibilityService / VoiceInteractionSession screenshot + error feedback reactively
            LaunchedEffect(bridgePayload, activeSessionId) {
                val p = bridgePayload ?: return@LaunchedEffect
                if (activeSessionId != null && p.sessionId != activeSessionId) return@LaunchedEffect
                if (p.bitmap != null) {
                    capturedBitmap = p.bitmap
                    screenshotErrorMessage = null
                }
                if (p.savedFileName != null) {
                    capturedFileName = p.savedFileName
                }
                if (p.screenshotErrorMessage != null && p.bitmap == null) {
                    screenshotErrorMessage = p.screenshotErrorMessage
                }
                if (p.sourceApp != null) {
                    sourceApp = p.sourceApp
                }
                if (p.assistScreenText.isNotBlank()) {
                    assistScreenText = p.assistScreenText
                }
            }

            // Auto-save when global Volume Up Tap+Hold voice recording finishes on ACTION_UP
            LaunchedEffect(globalHoldVoice.autoSubmitNonce, vaultReady) {
                val nonce = globalHoldVoice.autoSubmitNonce
                if (!vaultReady || nonce == 0L || nonce == handledAutoSubmitNonce) return@LaunchedEffect
                if (activeSessionId != null && globalHoldVoice.sessionId != activeSessionId) return@LaunchedEffect
                handledAutoSubmitNonce = nonce
                if (!globalHoldVoice.completedAudioFileName.isNullOrBlank()) {
                    savedAudioFile = globalHoldVoice.completedAudioFileName
                    savedAudioDuration = globalHoldVoice.completedAudioDurationSec
                }
                AssistCaptureBridge.clearGlobalHoldVoice()
                activeSubmitCapture?.invoke("")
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

            val triggerSilentOrProjectionCapture: (Boolean) -> Unit = { fromAutoLaunch ->
                if (sourceApp == null) {
                    sourceApp = SourceAppResolver.detectForegroundApp(this, latestLaunchIntent ?: intent)
                        ?: NetNotAccessibilityService.lastForegroundPackage?.let { pkg ->
                            SourceAppResolver.resolvePackage(this, pkg)
                        }
                }
                if (NetNotAccessibilityService.isRunning()) {
                    scope.launch {
                        // Hide overlay window briefly (~110ms) so underlying app screen is captured cleanly
                        isCapturingScreen = true
                        delay(110L)
                        val (bmp, err) = NetNotAccessibilityService.captureSilentScreenshotSuspend()
                        if (bmp != null) {
                            val savedFile = withContext(Dispatchers.IO) {
                                AttachmentImageHelper.saveBitmap(this@QuickCaptureActivity, bmp)
                            }
                            capturedFileName = savedFile
                            capturedBitmap = bmp
                            screenshotErrorMessage = null
                            isCapturingScreen = false
                        } else {
                            isCapturingScreen = false
                            if (!fromAutoLaunch) {
                                val captureIntent = ScreenCaptureService.createFullScreenCaptureIntent(this@QuickCaptureActivity)
                                if (captureIntent != null) {
                                    screenCaptureLauncher.launch(captureIntent)
                                } else {
                                    screenshotErrorMessage = err
                                    showAnnotator = true
                                }
                            } else if (!err.isNullOrBlank()) {
                                screenshotErrorMessage = err
                            }
                        }
                    }
                } else if (!fromAutoLaunch) {
                    val captureIntent = ScreenCaptureService.createFullScreenCaptureIntent(this)
                    if (captureIntent != null) {
                        screenCaptureLauncher.launch(captureIntent)
                    } else {
                        showAnnotator = true
                    }
                }
            }

            val requestSystemScreenshot: () -> Unit = {
                triggerSilentOrProjectionCapture(false)
            }

            // When AccessibilityService is enabled, silently capture the underlying screen on open with ZERO dialogs
            LaunchedEffect(assistLaunchNonce, activeSessionId) {
                if (sharedImageUri != null || sharedPlainText != null || openDirectMarkup) return@LaunchedEffect
                if (capturedBitmap != null) return@LaunchedEffect
                if (NetNotAccessibilityService.isRunning()) {
                    triggerSilentOrProjectionCapture(true)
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
                    val activeRemoteConfig = withContext(Dispatchers.IO) {
                        runCatching { preferences.getCurrentSettings().remoteAiConfig }.getOrNull()
                    }
                    val analysis = withContext(Dispatchers.Default) {
                        LocalVisionAiEngine.analyzeBitmap(
                            bitmap = bmp,
                            sourceAppName = activeSource?.displayName,
                            sourceAppPackage = activeSource?.packageName,
                            remoteConfig = activeRemoteConfig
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
                                if (!openDirectMarkup) {
                                    // Return to Quick Capture overlay with the edited image so the user adds a note & taps Send ONCE (no double save!)
                                    val editedBmp = AttachmentImageHelper.loadAttachmentBitmap(this@QuickCaptureActivity, fileName)
                                    if (editedBmp != null) {
                                        capturedBitmap = editedBmp
                                    }
                                    capturedFileName = fileName
                                    includeScreenshot = true
                                    inlineCropLeft = 0f
                                    inlineCropTop = 0f
                                    inlineCropRight = 1f
                                    inlineCropBottom = 1f
                                    showAnnotator = false
                                    return@ScreenshotAnnotatorScreen
                                }
                                if (isSavingCapture) return@ScreenshotAnnotatorScreen
                                isSavingCapture = true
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
                                        val cleanCaption = caption.trim()
                                        val title = when {
                                            StructuredAiPipeline.isShortOrGenericUserTitle(cleanCaption) &&
                                                structured.aiHeadline.isNotBlank() &&
                                                (structured.shouldAutoCreateTaskAndCalendar || cleanOcr.isNotBlank()) -> structured.aiHeadline
                                            cleanCaption.isNotBlank() -> cleanCaption
                                            structured.aiHeadline.isNotBlank() -> structured.aiHeadline
                                            else -> visualAnalysis?.suggestedTitle ?: "Not"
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
                                        val resolvedDue = if (structured.shouldAutoCreateTaskAndCalendar) structured.dueDateMillis else null
                                        val saved = repository.saveItem(
                                            VaultItem(
                                                spaceId = PERSONAL_SPACE_ID,
                                                type = VaultItemType.NOTE,
                                                pageIcon = "",
                                                title = title,
                                                content = body,
                                                imageFileName = fileName,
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
                        val submitHandler: (String) -> Unit = { noteText ->
                            if (!isSavingCapture) {
                            isSavingCapture = true
                            scope.launch(Dispatchers.Default) {
                                if (voiceState.isRecording) {
                                    val (fn, dur) = voiceManager.stopRecording()
                                    if (fn != null) {
                                        savedAudioFile = fn
                                        savedAudioDuration = dur.coerceAtLeast(1)
                                    }
                                }
                                if (!vaultReady) {
                                    withContext(Dispatchers.Main) { finish() }
                                    return@launch
                                }
                                val trimmedNote = noteText.trim().ifBlank { voiceState.liveTranscript.trim() }
                                val audioFile = savedAudioFile
                                val audioDur = savedAudioDuration
                                val shouldAttachScreenshot = capturedBitmap != null && (
                                    includeScreenshot || (trimmedNote.isEmpty() && audioFile == null)
                                    )
                                val rawBmp = if (shouldAttachScreenshot) capturedBitmap else null
                                val hasInlineCrop = rawBmp != null && (
                                    inlineCropLeft > 0.015f ||
                                        inlineCropTop > 0.015f ||
                                        inlineCropRight < 0.985f ||
                                        inlineCropBottom < 0.985f
                                    )
                                val bmpSnapshot = if (rawBmp != null && hasInlineCrop) {
                                    withContext(Dispatchers.Default) {
                                        cropBitmapByFractions(
                                            rawBmp,
                                            inlineCropLeft,
                                            inlineCropTop,
                                            inlineCropRight,
                                            inlineCropBottom
                                        )
                                    }
                                } else rawBmp
                                val imgFile = if (!shouldAttachScreenshot) {
                                    null
                                } else if (hasInlineCrop && bmpSnapshot != null) {
                                    withContext(Dispatchers.IO) {
                                        runCatching { AttachmentImageHelper.saveBitmap(this@QuickCaptureActivity, bmpSnapshot) }.getOrNull()
                                    }
                                } else {
                                    capturedFileName ?: if (bmpSnapshot != null) {
                                        withContext(Dispatchers.IO) {
                                            runCatching { AttachmentImageHelper.saveBitmap(this@QuickCaptureActivity, bmpSnapshot) }.getOrNull()
                                        }
                                    } else null
                                }
                                if (trimmedNote.isEmpty() && imgFile == null && audioFile == null && assistScreenText.isBlank()) {
                                    isSavingCapture = false
                                    return@launch
                                }

                                val ocrBg = if (shouldAttachScreenshot) {
                                    listOf(visualAnalysis?.extractedText.orEmpty(), assistScreenText)
                                        .filter { it.isNotBlank() }
                                        .distinct()
                                        .joinToString("\n")
                                } else {
                                    ""
                                }
                                val activeSource = if (shouldAttachScreenshot) sourceApp else null
                                val structured = StructuredAiPipeline.extract(
                                    title = trimmedNote,
                                    content = trimmedNote,
                                    ocrText = ocrBg,
                                    sourceAppName = activeSource?.displayName,
                                    sourceAppPackage = activeSource?.packageName
                                )
                                val aiAnalysis = if (trimmedNote.isNotBlank()) {
                                    LocalAiEngine.analyze(trimmedNote, trimmedNote)
                                } else null

                                val smartTitle = when {
                                    StructuredAiPipeline.isShortOrGenericUserTitle(trimmedNote) &&
                                        structured.aiHeadline.isNotBlank() &&
                                        (structured.shouldAutoCreateTaskAndCalendar || ocrBg.isNotBlank()) -> structured.aiHeadline
                                    trimmedNote.isNotBlank() -> trimmedNote.lines().first().take(58)
                                    structured.aiHeadline.isNotBlank() -> structured.aiHeadline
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

                                val shouldSaveAsTask = when (captureTypeMode) {
                                    QuickCaptureTypeMode.FORCE_NOTE -> false
                                    QuickCaptureTypeMode.FORCE_TASK -> true
                                    QuickCaptureTypeMode.AUTO -> structured.shouldAutoCreateTaskAndCalendar
                                }

                                val tags = buildList {
                                    if (shouldSaveAsTask) add("task")
                                    structured.tags.forEach { add(it) }
                                    aiAnalysis?.suggestedTags?.forEach { add(it) }
                                    visualAnalysis?.suggestedTags?.forEach { add(it) }
                                    if (audioFile != null) add("ses")
                                }.filterNot {
                                    !shouldSaveAsTask && (
                                        it.equals("task", true) ||
                                            it.equals("görev", true) ||
                                            it.equals("gorev", true) ||
                                            it.equals("etkinlik", true)
                                        )
                                }.distinct().take(6)

                                val resolvedDue = if (shouldSaveAsTask) {
                                    structured.dueDateMillis
                                        ?: aiAnalysis?.extractedActions?.firstOrNull()?.dueDateMillis
                                } else {
                                    null
                                }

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
                                        dueDateMillis = resolvedDue,
                                        endTimeMillis = if (shouldSaveAsTask && resolvedDue != null) {
                                            structured.endTimeMillis ?: (resolvedDue + 45L * 60L * 1000L)
                                        } else null,
                                        priority = structured.priority,
                                        aiSummary = structured.structuredDetails.takeIf { it.isNotBlank() }
                                            ?: aiAnalysis?.summary?.takeIf { it.isNotBlank() },
                                        aiHeadline = structured.aiHeadline.takeIf { it.isNotBlank() },
                                        aiTaskTitle = if (shouldSaveAsTask) structured.aiTaskTitle.ifBlank { smartTitle } else null,
                                        aiDetailLines = structured.detailLines,
                                        aiSectionTitle = structured.sectionTitle.takeIf { it.isNotBlank() },
                                        aiCopyableLabel = structured.copyableLabel,
                                        aiCopyableValue = structured.copyableValue,
                                        sourceAppName = activeSource?.displayName,
                                        sourceAppPackage = activeSource?.packageName,
                                        tags = tags
                                    )
                                )
                                runBackgroundAiAndToast(
                                    saved = saved,
                                    ocrText = ocrBg,
                                    allowAutoTaskPromotion = captureTypeMode != QuickCaptureTypeMode.FORCE_NOTE
                                )
                                withContext(Dispatchers.Main) { finish() }
                            }
                            }
                        }
                        activeSubmitCapture = submitHandler

                        val isGlobalVoiceLive = globalHoldVoice.isRecording &&
                            (activeSessionId == null || globalHoldVoice.sessionId == activeSessionId)
                        val aiSuggestedTask = visualAnalysis?.structured?.shouldAutoCreateTaskAndCalendar == true
                        val effectiveTaskSelected = when (captureTypeMode) {
                            QuickCaptureTypeMode.FORCE_NOTE -> false
                            QuickCaptureTypeMode.FORCE_TASK -> true
                            QuickCaptureTypeMode.AUTO -> aiSuggestedTask
                        }

                        EssentialSpaceCaptureOverlay(
                            vaultReady = vaultReady,
                            capturedBitmap = capturedBitmap,
                            includeScreenshot = includeScreenshot,
                            onToggleIncludeScreenshot = { includeScreenshot = !includeScreenshot },
                            cropLeft = inlineCropLeft,
                            cropTop = inlineCropTop,
                            cropRight = inlineCropRight,
                            cropBottom = inlineCropBottom,
                            onCropChanged = { l, t, r, b ->
                                includeScreenshot = true
                                inlineCropLeft = l
                                inlineCropTop = t
                                inlineCropRight = r
                                inlineCropBottom = b
                            },
                            onResetCrop = {
                                inlineCropLeft = 0f
                                inlineCropTop = 0f
                                inlineCropRight = 1f
                                inlineCropBottom = 1f
                            },
                            screenshotErrorMessage = screenshotErrorMessage,
                            sourceApp = sourceApp,
                            isAnalyzingImage = isAnalyzingImage,
                            visualAnalysis = visualAnalysis,
                            isTaskSelected = effectiveTaskSelected,
                            isAiAutoTaskActive = captureTypeMode == QuickCaptureTypeMode.AUTO && aiSuggestedTask,
                            onSelectNoteMode = { captureTypeMode = QuickCaptureTypeMode.FORCE_NOTE },
                            onSelectTaskMode = { captureTypeMode = QuickCaptureTypeMode.FORCE_TASK },
                            voiceRecording = voiceState.isRecording || isGlobalVoiceLive,
                            voiceDurationSec = if (isGlobalVoiceLive) globalHoldVoice.elapsedSeconds else voiceState.elapsedSeconds,
                            voiceAmplitudes = if (isGlobalVoiceLive) globalHoldVoice.amplitudeHistory else voiceState.amplitudeHistory,
                            isGlobalHoldVoice = isGlobalVoiceLive,
                            hasRecordedAudio = savedAudioFile != null,
                            recordedAudioDuration = savedAudioDuration,
                            isAudioPreviewPlaying = playbackState.isPlaying && playbackState.playingFileName == savedAudioFile,
                            onRequestScreenshot = requestSystemScreenshot,
                            onOpenMarkupEditor = { showAnnotator = true },
                            onStartVoiceRecording = {
                                if (ContextCompat.checkSelfPermission(
                                        this,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                ) {
                                    voiceManager.startRecording()
                                }
                            },
                            onStopVoiceRecording = {
                                if (voiceState.isRecording) {
                                    val (fileName, durationSec) = voiceManager.stopRecording()
                                    if (fileName != null && durationSec >= 1) {
                                        savedAudioFile = fileName
                                        savedAudioDuration = durationSec
                                    }
                                }
                            },
                            onToggleAudioPreview = {
                                savedAudioFile?.let { voiceManager.togglePlayback(it) }
                            },
                            onClearRecordedAudio = {
                                voiceManager.stopPlayback()
                                savedAudioFile = null
                                savedAudioDuration = 0
                            },
                            onSubmitCapture = submitHandler,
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

    private suspend fun runBackgroundAiAndToast(
        saved: VaultItem,
        ocrText: String,
        allowAutoTaskPromotion: Boolean = true
    ) {
        val existing = runCatching { repository.activeItemsFlow.first() }.getOrDefault(emptyList())
        val activeRemoteConfig = runCatching { preferences.getCurrentSettings().remoteAiConfig }.getOrNull()
        val outcome = StructuredAiPipeline.processSavedItemInBackground(
            context = applicationContext,
            repository = repository,
            sourceItem = saved,
            existingItems = existing,
            knownOcrText = ocrText,
            forceCalendarSync = true,
            allowAutoTaskPromotion = allowAutoTaskPromotion,
            remoteConfig = activeRemoteConfig
        )
        val toastMsg = outcome?.userNotice ?: if (saved.isTaskNote) "Görev olarak kaydedildi" else "Not olarak kaydedildi"
        withContext(Dispatchers.Main) {
            Toast.makeText(applicationContext, toastMsg, Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Handles dedicated Assist / Voice Assist hardware key hold-to-talk.
     * Volume Up/Down keys are never intercepted so normal system volume always works.
     */
    @android.annotation.SuppressLint("RestrictedApi")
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
                        activeSubmitCapture?.invoke("")
                    }
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun extractAssistContextText(incomingIntent: Intent?): String {
        if (incomingIntent == null) return ""
        val parts = LinkedHashSet<String>()
        runCatching {
            val ctxBundle = incomingIntent.getBundleExtra(Intent.EXTRA_ASSIST_CONTEXT)
            if (ctxBundle != null) {
                for (key in ctxBundle.keySet()) {
                    @Suppress("DEPRECATION")
                    val value = ctxBundle.get(key)
                    if (value is CharSequence) {
                        val trimmed = value.toString().trim()
                        if (trimmed.length >= 2) parts.add(trimmed.take(300))
                    }
                }
            }
        }
        return parts.joinToString("\n").take(1500)
    }

    override fun onDestroy() {
        super.onDestroy()
        AssistCaptureBridge.clearSession(activeAssistSessionIdState.value)
        voiceManager.destroy()
    }
}

/**
 * Essential Space-style Quick Capture Overlay:
 * - Centered large rounded visual context card with thin amber/orange accent border
 * - Subtle live AI insight chip underneath when structured data (bills/dates/events) is detected
 * - Clean single-row bottom pill bar: [Mic]  [Not ekle...]  [Send Arrow]
 */
private fun cropBitmapByFractions(
    source: Bitmap,
    leftF: Float,
    topF: Float,
    rightF: Float,
    bottomF: Float
): Bitmap {
    val l = (leftF.coerceIn(0f, 0.95f) * source.width).roundToInt().coerceIn(0, source.width - 2)
    val t = (topF.coerceIn(0f, 0.95f) * source.height).roundToInt().coerceIn(0, source.height - 2)
    val r = (rightF.coerceIn(leftF + 0.05f, 1f) * source.width).roundToInt().coerceIn(l + 1, source.width)
    val b = (bottomF.coerceIn(topF + 0.05f, 1f) * source.height).roundToInt().coerceIn(t + 1, source.height)
    return Bitmap.createBitmap(source, l, t, r - l, b - t)
}

@Composable
private fun EssentialSpaceCaptureOverlay(
    vaultReady: Boolean,
    capturedBitmap: Bitmap?,
    includeScreenshot: Boolean,
    onToggleIncludeScreenshot: () -> Unit,
    cropLeft: Float,
    cropTop: Float,
    cropRight: Float,
    cropBottom: Float,
    onCropChanged: (Float, Float, Float, Float) -> Unit,
    onResetCrop: () -> Unit,
    screenshotErrorMessage: String?,
    sourceApp: SourceAppInfo?,
    isAnalyzingImage: Boolean,
    visualAnalysis: VisualAiAnalysis?,
    isTaskSelected: Boolean,
    isAiAutoTaskActive: Boolean,
    onSelectNoteMode: () -> Unit,
    onSelectTaskMode: () -> Unit,
    voiceRecording: Boolean,
    voiceDurationSec: Int,
    voiceAmplitudes: List<Float>,
    isGlobalHoldVoice: Boolean,
    hasRecordedAudio: Boolean,
    recordedAudioDuration: Int,
    isAudioPreviewPlaying: Boolean,
    onRequestScreenshot: () -> Unit,
    onOpenMarkupEditor: () -> Unit,
    onStartVoiceRecording: () -> Unit,
    onStopVoiceRecording: () -> Unit,
    onToggleAudioPreview: () -> Unit,
    onClearRecordedAudio: () -> Unit,
    onSubmitCapture: (String) -> Unit,
    onOpenFullApp: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var draft by remember { mutableStateOf("") }
    var isMicHoldToTalk by remember { mutableStateOf(false) }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onStartVoiceRecording()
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
                        val isCropped = cropLeft > 0.015f || cropTop > 0.015f || cropRight < 0.985f || cropBottom < 0.985f
                        var previewBoxSize by remember { mutableStateOf(IntSize.Zero) }
                        val latestCropL by rememberUpdatedState(cropLeft)
                        val latestCropT by rememberUpdatedState(cropTop)
                        val latestCropR by rememberUpdatedState(cropRight)
                        val latestCropB by rememberUpdatedState(cropBottom)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 240.dp, max = 460.dp)
                                .clip(RoundedCornerShape(26.dp))
                                .background(Color(0xFF101013))
                                .border(
                                    width = if (includeScreenshot) 2.dp else 1.dp,
                                    brush = if (includeScreenshot) accentBorderBrush else SolidColor(Color(0xFF3A3A40)),
                                    shape = RoundedCornerShape(26.dp)
                                )
                                .clickable { onToggleIncludeScreenshot() }
                                .onSizeChanged { previewBoxSize = it }
                                .testTag("quick_capture_screenshot_card")
                        ) {
                            Image(
                                bitmap = capturedBitmap.asImageBitmap(),
                                contentDescription = "Yakalanan ekran görüntüsü",
                                contentScale = ContentScale.Fit,
                                alpha = if (includeScreenshot) 1f else 0.45f,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 240.dp, max = 460.dp)
                            )

                            // Inline edge/corner crop overlay — drag any edge or corner directly!
                            Canvas(
                                modifier = Modifier
                                    .matchParentSize()
                                    .pointerInput(capturedBitmap, previewBoxSize) {
                                        var activeEdge: String? = null
                                        detectDragGestures(
                                            onDragStart = { start ->
                                                val vw = previewBoxSize.width.toFloat().coerceAtLeast(1f)
                                                val vh = previewBoxSize.height.toFloat().coerceAtLeast(1f)
                                                val scale = min(vw / capturedBitmap.width, vh / capturedBitmap.height)
                                                val dw = capturedBitmap.width * scale
                                                val dh = capturedBitmap.height * scale
                                                val ox = (vw - dw) / 2f
                                                val oy = (vh - dh) / 2f
                                                val cl = ox + latestCropL * dw
                                                val ct = oy + latestCropT * dh
                                                val cr = ox + latestCropR * dw
                                                val cb = oy + latestCropB * dh
                                                val th = 56f
                                                val nearL = abs(start.x - cl) < th
                                                val nearR = abs(start.x - cr) < th
                                                val nearT = abs(start.y - ct) < th
                                                val nearB = abs(start.y - cb) < th
                                                activeEdge = buildString {
                                                    if (nearT) append('T')
                                                    else if (nearB) append('B')
                                                    if (nearL) append('L')
                                                    else if (nearR) append('R')
                                                }.ifEmpty { null }
                                            },
                                            onDragEnd = { activeEdge = null },
                                            onDragCancel = { activeEdge = null },
                                            onDrag = { change, dragAmount ->
                                                val edge = activeEdge ?: return@detectDragGestures
                                                val vw = previewBoxSize.width.toFloat().coerceAtLeast(1f)
                                                val vh = previewBoxSize.height.toFloat().coerceAtLeast(1f)
                                                val scale = min(vw / capturedBitmap.width, vh / capturedBitmap.height)
                                                val dw = (capturedBitmap.width * scale).coerceAtLeast(1f)
                                                val dh = (capturedBitmap.height * scale).coerceAtLeast(1f)
                                                var nl = latestCropL
                                                var nt = latestCropT
                                                var nr = latestCropR
                                                var nb = latestCropB
                                                val minSpan = 0.12f
                                                if ('L' in edge) nl = (nl + dragAmount.x / dw).coerceIn(0f, nr - minSpan)
                                                if ('R' in edge) nr = (nr + dragAmount.x / dw).coerceIn(nl + minSpan, 1f)
                                                if ('T' in edge) nt = (nt + dragAmount.y / dh).coerceIn(0f, nb - minSpan)
                                                if ('B' in edge) nb = (nb + dragAmount.y / dh).coerceIn(nt + minSpan, 1f)
                                                change.consume()
                                                onCropChanged(nl, nt, nr, nb)
                                            }
                                        )
                                    }
                            ) {
                                val vw = size.width
                                val vh = size.height
                                val scale = min(vw / capturedBitmap.width, vh / capturedBitmap.height)
                                val dw = capturedBitmap.width * scale
                                val dh = capturedBitmap.height * scale
                                val ox = (vw - dw) / 2f
                                val oy = (vh - dh) / 2f
                                val cl = ox + cropLeft * dw
                                val ct = oy + cropTop * dh
                                val cr = ox + cropRight * dw
                                val cb = oy + cropBottom * dh

                                if (isCropped) {
                                    val scrim = Color.Black.copy(alpha = 0.56f)
                                    if (ct > oy) drawRect(scrim, Offset(ox, oy), Size(dw, ct - oy))
                                    if (cb < oy + dh) drawRect(scrim, Offset(ox, cb), Size(dw, oy + dh - cb))
                                    if (cl > ox) drawRect(scrim, Offset(ox, ct), Size(cl - ox, cb - ct))
                                    if (cr < ox + dw) drawRect(scrim, Offset(cr, ct), Size(ox + dw - cr, cb - ct))
                                    drawRect(
                                        color = EssentialAccentGold,
                                        topLeft = Offset(cl, ct),
                                        size = Size(cr - cl, cb - ct),
                                        style = Stroke(width = 3f)
                                    )
                                }
                                // Crisp corner handles so users immediately see they can drag edges
                                val hLen = 28f
                                val stroke = 6f
                                drawLine(EssentialAccentGold, Offset(cl, ct), Offset(cl + hLen, ct), stroke)
                                drawLine(EssentialAccentGold, Offset(cl, ct), Offset(cl, ct + hLen), stroke)
                                drawLine(EssentialAccentGold, Offset(cr, ct), Offset(cr - hLen, ct), stroke)
                                drawLine(EssentialAccentGold, Offset(cr, ct), Offset(cr, ct + hLen), stroke)
                                drawLine(EssentialAccentGold, Offset(cl, cb), Offset(cl + hLen, cb), stroke)
                                drawLine(EssentialAccentGold, Offset(cl, cb), Offset(cl, cb - hLen), stroke)
                                drawLine(EssentialAccentGold, Offset(cr, cb), Offset(cr - hLen, cb), stroke)
                                drawLine(EssentialAccentGold, Offset(cr, cb), Offset(cr, cb - hLen), stroke)
                            }

                            Surface(
                                onClick = onToggleIncludeScreenshot,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(12.dp)
                                    .testTag("quick_capture_source_app_badge"),
                                shape = CircleShape,
                                color = if (includeScreenshot) EssentialAccentOrange.copy(alpha = 0.92f) else Color.Black.copy(alpha = 0.78f),
                                border = BorderStroke(0.75.dp, if (includeScreenshot) EssentialAccentGold else Color(0xFF5A5A60))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Apps,
                                        contentDescription = null,
                                        tint = if (includeScreenshot) Color.Black else EssentialAccentGold,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = if (includeScreenshot) {
                                            "SS Eklenecek ✓"
                                        } else {
                                            "SS eklemek için dokun"
                                        },
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (includeScreenshot) Color.Black else Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isCropped) {
                                    Surface(
                                        onClick = onResetCrop,
                                        shape = CircleShape,
                                        color = Color.Black.copy(alpha = 0.78f)
                                    ) {
                                        Text(
                                            text = "Sıfırla",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = EssentialAccentGold,
                                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
                                        )
                                    }
                                }
                                Surface(
                                    onClick = onOpenMarkupEditor,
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
                                            contentDescription = "Çiz / Düzenle",
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "Çiz",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color.White
                                        )
                                    }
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
                                    text = if (screenshotErrorMessage != null) "Ekran Görüntüsü Alınamadı" else "Ekran Görüntüsü Yakala",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                if (!screenshotErrorMessage.isNullOrBlank()) {
                                    Surface(
                                        modifier = Modifier.testTag("quick_capture_screenshot_error_badge"),
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color(0xFF2B1815),
                                        border = BorderStroke(0.8.dp, EssentialAccentOrange.copy(alpha = 0.65f))
                                    ) {
                                        Text(
                                            text = screenshotErrorMessage,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = EssentialAccentGold,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                }
                                Text(
                                    text = if (sourceApp != null) {
                                        "Kaynak: ${sourceApp.displayName}"
                                    } else if (screenshotErrorMessage != null) {
                                        "Manuel SS için dokunun veya alttan not / ses kaydedin"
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
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(EssentialAccentOrange.copy(alpha = 0.2f))
                                        .clickable { onToggleAudioPreview() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (isAudioPreviewPlaying) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                        contentDescription = if (isAudioPreviewPlaying) "Durdur" else "Dinle",
                                        tint = EssentialAccentOrange,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Text(
                                    text = if (isAudioPreviewPlaying) "Oynatılıyor (${recordedAudioDuration}s)" else "Ses kaydı hazır (${recordedAudioDuration}s)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White
                                )
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(34.dp)
                                        .clickable { onClearRecordedAudio() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Ses kaydını sil",
                                        tint = Color.White.copy(alpha = 0.65f),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // BOTTOM: Compact [ Not | Görev ] Mode Switcher + Single-Row Essential Space Pill Bar
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF17171B),
                    border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.12f)),
                    modifier = Modifier.testTag("quick_capture_type_toggle")
                ) {
                    Row(
                        modifier = Modifier.padding(3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            onClick = onSelectNoteMode,
                            modifier = Modifier.testTag("quick_capture_mode_note"),
                            shape = CircleShape,
                            color = if (!isTaskSelected) Color.White else Color.Transparent
                        ) {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .padding(horizontal = 16.dp, vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Not",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (!isTaskSelected) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = if (!isTaskSelected) Color.Black else Color.White.copy(alpha = 0.72f)
                                )
                            }
                        }

                        Surface(
                            onClick = onSelectTaskMode,
                            modifier = Modifier.testTag("quick_capture_mode_task"),
                            shape = CircleShape,
                            color = if (isTaskSelected) EssentialAccentOrange else Color.Transparent
                        ) {
                            Row(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .padding(horizontal = 16.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                if (isAiAutoTaskActive) {
                                    Icon(
                                        imageVector = Icons.Filled.AutoAwesome,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                                Text(
                                    text = "Görev",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (isTaskSelected) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = if (isTaskSelected) Color.White else Color.White.copy(alpha = 0.72f)
                                )
                            }
                        }
                    }
                }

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
                    // Left: Prominent instant Microphone button
                    // - Press down while idle: starts recording at 0ms (zero lag)
                    //   * Quick release (< 360ms): stays recording hands-free; tap again to finish & save SS + Audio + AI
                    //   * Press & Hold (>= 360ms): releasing immediately stops & saves SS + Audio + AI together
                    val latestVoiceRecording by rememberUpdatedState(voiceRecording)
                    val latestDraft by rememberUpdatedState(draft)
                    val latestStartVoice by rememberUpdatedState(onStartVoiceRecording)
                    val latestSubmit by rememberUpdatedState(onSubmitCapture)

                    Surface(
                        modifier = Modifier
                            .testTag("quick_capture_mic_button")
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    val hasMic = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (!hasMic) {
                                        waitForUpOrCancellation()
                                        micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        return@awaitEachGesture
                                    }

                                    if (latestVoiceRecording) {
                                        // Tap while recording -> finish recording & save SS + Audio + AI together
                                        waitForUpOrCancellation()
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        isMicHoldToTalk = false
                                        latestSubmit(latestDraft)
                                        return@awaitEachGesture
                                    }

                                    // Idle -> start recording IMMEDIATELY on press down
                                    val downAt = System.currentTimeMillis()
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    isMicHoldToTalk = true
                                    latestStartVoice()

                                    val up = waitForUpOrCancellation()
                                    val heldMs = System.currentTimeMillis() - downAt
                                    if (up != null && heldMs >= 360L) {
                                        // Press-and-hold released -> auto-save SS + Audio + AI together
                                        isMicHoldToTalk = false
                                        latestSubmit(latestDraft)
                                    } else {
                                        // Quick tap (< 360ms) -> keep hands-free recording active until user taps Stop or Send
                                        isMicHoldToTalk = false
                                    }
                                }
                            },
                        shape = CircleShape,
                        color = if (voiceRecording) EssentialAccentOrange else EssentialAccentOrange.copy(alpha = 0.22f),
                        border = BorderStroke(
                            width = if (voiceRecording) 1.6.dp else 1.25.dp,
                            color = if (voiceRecording) EssentialAccentGold else EssentialAccentGold.copy(alpha = 0.78f)
                        ),
                        shadowElevation = if (voiceRecording) 8.dp else 2.dp
                    ) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(50.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (voiceRecording) Icons.Filled.Stop else Icons.Filled.Mic,
                                contentDescription = if (voiceRecording) "Kaydı Bitir ve Kaydet" else "Sesli Not Kaydet (Dokun veya Basılı Tut)",
                                tint = if (voiceRecording) Color.White else EssentialAccentGold,
                                modifier = Modifier.size(23.dp)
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
                                text = if (isMicHoldToTalk || isGlobalHoldVoice) "${voiceDurationSec}s · Bırak" else "${voiceDurationSec}s · Bitir",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = EssentialAccentGold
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
}
