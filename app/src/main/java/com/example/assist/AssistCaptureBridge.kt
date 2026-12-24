package com.example.assist

import android.app.assist.AssistStructure
import android.graphics.Bitmap
import android.os.Build
import com.example.capture.SourceAppInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.CopyOnWriteArrayList

data class AssistCapturePayload(
    val sessionId: Long,
    val bitmap: Bitmap? = null,
    val savedFileName: String? = null,
    val sourceApp: SourceAppInfo? = null,
    val assistScreenText: String = "",
    val webUrl: String? = null,
    val screenshotAttempted: Boolean = false,
    val screenshotErrorMessage: String? = null
)

data class GlobalHoldVoiceState(
    val sessionId: Long = -1L,
    val isRecording: Boolean = false,
    val elapsedSeconds: Int = 0,
    val amplitudeHistory: List<Float> = List(28) { 0.08f },
    val completedAudioFileName: String? = null,
    val completedAudioDurationSec: Int = 0,
    val autoSubmitNonce: Long = 0L
)

/**
 * In-process reactive handoff between NetNotVoiceInteractionSession (Digital Assistant
 * screenshot + source app context) and the translucent QuickCaptureActivity overlay.
 */
object AssistCaptureBridge {

    private val _payload = MutableStateFlow<AssistCapturePayload?>(null)
    val payload: StateFlow<AssistCapturePayload?> = _payload.asStateFlow()

    private val _holdVoiceState = MutableStateFlow(GlobalHoldVoiceState())
    val holdVoiceState: StateFlow<GlobalHoldVoiceState> = _holdVoiceState.asStateFlow()

    @Volatile
    private var lastVisibleOverlaySessionId: Long = -1L

    private val overlayVisibleListeners = CopyOnWriteArrayList<(Long) -> Unit>()

    fun beginSession(sessionId: Long) {
        if (lastVisibleOverlaySessionId == sessionId) {
            lastVisibleOverlaySessionId = -1L
        }
        _payload.value = AssistCapturePayload(sessionId = sessionId)
    }

    fun registerOverlayVisibleListener(listener: (Long) -> Unit) {
        overlayVisibleListeners.addIfAbsent(listener)
    }

    fun unregisterOverlayVisibleListener(listener: (Long) -> Unit) {
        overlayVisibleListeners.remove(listener)
    }

    /**
     * Called by QuickCaptureActivity once its window actually starts/resumes so the active
     * VoiceInteractionSession knows startAssistantActivity() succeeded (not blocked by BAL).
     */
    fun markOverlayVisible(sessionId: Long?) {
        if (sessionId == null || sessionId <= 0L) return
        lastVisibleOverlaySessionId = sessionId
        overlayVisibleListeners.forEach { listener ->
            runCatching { listener(sessionId) }
        }
    }

    fun isOverlayVisibleForSession(sessionId: Long): Boolean {
        return sessionId > 0L && lastVisibleOverlaySessionId == sessionId
    }

    fun updateScreenshot(sessionId: Long, bitmap: Bitmap?, savedFileName: String?) {
        val cur = _payload.value
        if (cur == null || cur.sessionId != sessionId) {
            _payload.value = AssistCapturePayload(
                sessionId = sessionId,
                bitmap = bitmap,
                savedFileName = savedFileName,
                screenshotAttempted = true,
                screenshotErrorMessage = null
            )
        } else {
            _payload.value = cur.copy(
                bitmap = bitmap ?: cur.bitmap,
                savedFileName = savedFileName ?: cur.savedFileName,
                screenshotAttempted = true,
                screenshotErrorMessage = if (bitmap != null) null else cur.screenshotErrorMessage
            )
        }
    }

    fun updateScreenshotError(sessionId: Long, errorMessage: String) {
        val cur = _payload.value
        if (cur == null || cur.sessionId != sessionId) {
            _payload.value = AssistCapturePayload(
                sessionId = sessionId,
                screenshotAttempted = true,
                screenshotErrorMessage = errorMessage
            )
        } else {
            _payload.value = cur.copy(
                screenshotAttempted = true,
                screenshotErrorMessage = errorMessage
            )
        }
    }

    fun updateAssistContext(
        sessionId: Long,
        sourceApp: SourceAppInfo?,
        screenText: String,
        webUrl: String?
    ) {
        val cur = _payload.value
        if (cur == null || cur.sessionId != sessionId) {
            _payload.value = AssistCapturePayload(
                sessionId = sessionId,
                sourceApp = sourceApp,
                assistScreenText = screenText,
                webUrl = webUrl
            )
        } else {
            _payload.value = cur.copy(
                sourceApp = sourceApp ?: cur.sourceApp,
                assistScreenText = screenText.ifBlank { cur.assistScreenText },
                webUrl = webUrl ?: cur.webUrl
            )
        }
    }

    fun updateGlobalHoldVoice(
        sessionId: Long,
        isRecording: Boolean,
        elapsedSeconds: Int,
        amplitudes: List<Float>
    ) {
        _holdVoiceState.value = _holdVoiceState.value.copy(
            sessionId = sessionId,
            isRecording = isRecording,
            elapsedSeconds = elapsedSeconds,
            amplitudeHistory = amplitudes
        )
    }

    fun completeGlobalHoldVoice(sessionId: Long, audioFileName: String?, durationSec: Int) {
        _holdVoiceState.value = GlobalHoldVoiceState(
            sessionId = sessionId,
            isRecording = false,
            elapsedSeconds = durationSec,
            completedAudioFileName = audioFileName,
            completedAudioDurationSec = durationSec,
            autoSubmitNonce = System.nanoTime()
        )
    }

    fun clearGlobalHoldVoice() {
        _holdVoiceState.value = GlobalHoldVoiceState()
    }

    fun clearSession(sessionId: Long? = null) {
        val cur = _payload.value ?: return
        if (sessionId == null || cur.sessionId == sessionId) {
            _payload.value = null
        }
    }

    /**
     * Converts Android HARDWARE bitmaps returned by onHandleScreenshot / HardwareBuffer into
     * software ARGB_8888 so Jetpack Compose ImageBitmap and ML Kit / JPEG saving work reliably.
     */
    fun toSoftwareBitmap(src: Bitmap?): Bitmap? {
        if (src == null || src.isRecycled) return null
        return runCatching {
            val isHardware = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && src.config == Bitmap.Config.HARDWARE
            if (isHardware || src.config != Bitmap.Config.ARGB_8888) {
                src.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                src.copy(Bitmap.Config.ARGB_8888, false)
            }
        }.getOrNull()
    }

    /**
     * Walks visible AssistStructure view nodes to collect concise on-screen text context
     * for instant on-device AI extraction (complements OCR even on crisp native UI screens).
     */
    fun extractAssistText(structure: AssistStructure?): String {
        if (structure == null) return ""
        val lines = LinkedHashSet<String>()
        val count = structure.windowNodeCount.coerceAtMost(3)
        for (i in 0 until count) {
            val root = runCatching { structure.getWindowNodeAt(i).rootViewNode }.getOrNull() ?: continue
            collectNodeText(root, lines, depth = 0)
            if (lines.size >= 45) break
        }
        return lines.joinToString("\n").take(2400)
    }

    private fun collectNodeText(
        node: AssistStructure.ViewNode,
        out: MutableSet<String>,
        depth: Int
    ) {
        if (depth > 18 || out.size >= 45) return
        if (node.visibility != android.view.View.VISIBLE) return
        val text = node.text?.toString()?.trim()
        if (!text.isNullOrBlank() && text.length >= 2) {
            out.add(text.take(220))
        }
        val childCount = node.childCount
        for (i in 0 until childCount) {
            val child = node.getChildAt(i) ?: continue
            collectNodeText(child, out, depth + 1)
            if (out.size >= 45) return
        }
    }
}
