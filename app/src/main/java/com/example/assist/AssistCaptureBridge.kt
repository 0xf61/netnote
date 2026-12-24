package com.example.assist

import android.app.assist.AssistStructure
import android.graphics.Bitmap
import android.os.Build
import com.example.capture.SourceAppInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AssistCapturePayload(
    val sessionId: Long,
    val bitmap: Bitmap? = null,
    val savedFileName: String? = null,
    val sourceApp: SourceAppInfo? = null,
    val assistScreenText: String = "",
    val webUrl: String? = null,
    val screenshotAttempted: Boolean = false
)

/**
 * In-process reactive handoff between Android's VoiceInteractionSession
 * (instant silent screenshot + AssistStructure) and the translucent QuickCaptureActivity overlay.
 */
object AssistCaptureBridge {

    private val _payload = MutableStateFlow<AssistCapturePayload?>(null)
    val payload: StateFlow<AssistCapturePayload?> = _payload.asStateFlow()

    fun beginSession(sessionId: Long) {
        _payload.value = AssistCapturePayload(sessionId = sessionId)
    }

    fun updateScreenshot(sessionId: Long, bitmap: Bitmap?, savedFileName: String?) {
        val cur = _payload.value
        if (cur == null || cur.sessionId != sessionId) {
            _payload.value = AssistCapturePayload(
                sessionId = sessionId,
                bitmap = bitmap,
                savedFileName = savedFileName,
                screenshotAttempted = true
            )
        } else {
            _payload.value = cur.copy(
                bitmap = bitmap ?: cur.bitmap,
                savedFileName = savedFileName ?: cur.savedFileName,
                screenshotAttempted = true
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

    fun clearSession(sessionId: Long? = null) {
        val cur = _payload.value ?: return
        if (sessionId == null || cur.sessionId == sessionId) {
            _payload.value = null
        }
    }

    /**
     * Converts Android HARDWARE bitmaps returned by onHandleScreenshot into software ARGB_8888
     * so Jetpack Compose ImageBitmap and ML Kit / JPEG saving work without pixel access errors.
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
