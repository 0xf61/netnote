package com.example.assist

import android.app.assist.AssistContent
import android.app.assist.AssistStructure
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.view.View
import android.view.ViewGroup
import com.example.QuickCaptureActivity
import com.example.capture.SourceAppResolver
import com.example.ui.screens.AttachmentImageHelper
import java.util.concurrent.Executors

/**
 * Official Android Digital Assistant service (Play-compliant, zero AccessibilityService).
 * When assigned as the default Digital Assistant ("Asistan Ata"), long-pressing Power
 * silently delivers the active screen's Bitmap + AssistStructure without leaving the user's app.
 */
class NetNotVoiceInteractionService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
    }
}

class NetNotVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession {
        return NetNotVoiceInteractionSession(this)
    }
}

class NetNotVoiceInteractionSession(
    private val serviceContext: Context
) : VoiceInteractionSession(serviceContext) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor()

    private var currentSessionId: Long = 0L
    private var overlayLaunched = false
    private var screenshotArrived = false
    private var assistArrived = false

    private val fallbackLaunchRunnable = Runnable {
        launchOverlayAndCloseSession()
    }

    override fun onCreate() {
        super.onCreate()
        // Keep background app alive & interactive until our translucent overlay appears
        setUiEnabled(false)
    }

    override fun onCreateContentView(): View {
        return View(serviceContext).apply {
            layoutParams = ViewGroup.LayoutParams(1, 1)
            alpha = 0f
        }
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        currentSessionId = System.nanoTime()
        overlayLaunched = false
        screenshotArrived = false
        assistArrived = false
        AssistCaptureBridge.beginSession(currentSessionId)

        // Wait briefly for onHandleScreenshot + onHandleAssist (typically < 90ms),
        // with a 320ms hard cap so FLAG_SECURE banking apps still open instantly.
        mainHandler.removeCallbacks(fallbackLaunchRunnable)
        mainHandler.postDelayed(fallbackLaunchRunnable, 320L)
    }

    override fun onHandleAssist(state: AssistState) {
        super.onHandleAssist(state)
        processAssistData(
            data = state.assistData,
            structure = state.assistStructure,
            content = state.assistContent
        )
    }

    @Suppress("DEPRECATION")
    override fun onHandleAssist(
        data: Bundle?,
        structure: AssistStructure?,
        content: AssistContent?
    ) {
        super.onHandleAssist(data, structure, content)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            processAssistData(data, structure, content)
        }
    }

    private fun processAssistData(
        data: Bundle?,
        structure: AssistStructure?,
        content: AssistContent?
    ) {
        val sessionId = currentSessionId
        val pkgFromStructure = structure?.activityComponent?.packageName
            ?.trim()
            ?.takeIf { it.isNotBlank() && it != serviceContext.packageName }
        val pkgFromBundle = data?.getString(Intent.EXTRA_ASSIST_PACKAGE)
            ?.trim()
            ?.takeIf { it.isNotBlank() && it != serviceContext.packageName }
        val pkg = pkgFromStructure ?: pkgFromBundle

        val sourceApp = pkg?.let { SourceAppResolver.resolvePackage(serviceContext, it) }
        val webUrl = content?.webUri?.toString()?.takeIf { it.isNotBlank() }
        val screenText = AssistCaptureBridge.extractAssistText(structure)

        AssistCaptureBridge.updateAssistContext(
            sessionId = sessionId,
            sourceApp = sourceApp,
            screenText = screenText,
            webUrl = webUrl
        )
        assistArrived = true
        maybeLaunchOverlayNow()
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        super.onHandleScreenshot(screenshot)
        val sessionId = currentSessionId
        val softBitmap = AssistCaptureBridge.toSoftwareBitmap(screenshot)
        screenshotArrived = true

        if (softBitmap != null) {
            // Immediately publish bitmap for instant UI display while saving PNG/JPG on IO thread
            AssistCaptureBridge.updateScreenshot(sessionId, softBitmap, null)
            ioExecutor.execute {
                val savedFile = runCatching {
                    AttachmentImageHelper.saveBitmap(serviceContext, softBitmap)
                }.getOrNull()
                if (savedFile != null) {
                    AssistCaptureBridge.updateScreenshot(sessionId, softBitmap, savedFile)
                }
            }
        } else {
            AssistCaptureBridge.updateScreenshot(sessionId, null, null)
        }
        maybeLaunchOverlayNow()
    }

    private fun maybeLaunchOverlayNow() {
        if (screenshotArrived && assistArrived) {
            mainHandler.removeCallbacks(fallbackLaunchRunnable)
            launchOverlayAndCloseSession()
        } else if (screenshotArrived) {
            // Give AssistStructure up to 80ms more if screenshot arrived first
            mainHandler.removeCallbacks(fallbackLaunchRunnable)
            mainHandler.postDelayed(fallbackLaunchRunnable, 80L)
        }
    }

    private fun launchOverlayAndCloseSession() {
        if (overlayLaunched) return
        overlayLaunched = true
        mainHandler.removeCallbacks(fallbackLaunchRunnable)

        val sessionId = currentSessionId
        val intent = Intent(serviceContext, QuickCaptureActivity::class.java).apply {
            action = QuickCaptureActivity.ACTION_ASSIST_OVERLAY
            putExtra(QuickCaptureActivity.EXTRA_ASSIST_SESSION_ID, sessionId)
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            )
        }
        runCatching { serviceContext.startActivity(intent) }
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacksAndMessages(null)
        ioExecutor.shutdown()
    }
}
