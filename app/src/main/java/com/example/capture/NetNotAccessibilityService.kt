package com.example.capture

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Minimal, screenshot-only AccessibilityService for silent, dialog-free full-screen capture
 * on Android 11+ (API 30+).
 *
 * Strictly does NOT intercept hardware keys (no flagRequestFilterKeyEvents / no onKeyEvent)
 * so Volume keys and Power button (ACTION_ASSIST) always work natively.
 */
class NetNotAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString()?.trim().orEmpty()
            if (pkg.isNotBlank() &&
                pkg != packageName &&
                pkg != "com.android.systemui" &&
                pkg != "android"
            ) {
                lastForegroundPackage = pkg
            }
        }
    }

    override fun onInterrupt() {
        // No-op: screenshot-only service
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (activeInstance === this) {
            activeInstance = null
        }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
        }
        super.onDestroy()
    }

    companion object {
        @Volatile
        private var activeInstance: NetNotAccessibilityService? = null

        @Volatile
        var lastForegroundPackage: String? = null
            private set

        fun isRunning(): Boolean = activeInstance != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

        fun isServiceEnabled(context: Context): Boolean {
            if (activeInstance != null) return true
            val expectedComponent = ComponentName(context, NetNotAccessibilityService::class.java)
            val expectedFlat = expectedComponent.flattenToString()
            val expectedShort = expectedComponent.flattenToShortString()
            val enabledSetting = runCatching {
                Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                )
            }.getOrNull().orEmpty()
            if (enabledSetting.isBlank()) return false
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabledSetting)
            while (splitter.hasNext()) {
                val entry = splitter.next().trim()
                if (entry.equals(expectedFlat, ignoreCase = true) ||
                    entry.equals(expectedShort, ignoreCase = true) ||
                    entry.endsWith("/${NetNotAccessibilityService::class.java.name}", ignoreCase = true)
                ) {
                    return true
                }
            }
            return false
        }

        fun openAccessibilitySettings(context: Context) {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
        }

        /**
         * Takes a silent full-screen screenshot of the default display via AccessibilityService
         * without triggering the system MediaProjection confirmation dialog.
         */
        fun captureSilentScreenshot(onResult: (Bitmap?, String?) -> Unit) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                onResult(null, "Sessiz ekran yakalama Android 11+ gerektirir")
                return
            }
            val service = activeInstance
            if (service == null) {
                onResult(null, "Sessiz ekran yakalama servisi aktif değil")
                return
            }
            try {
                service.takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    service.mainExecutor,
                    object : TakeScreenshotCallback {
                        override fun onSuccess(result: ScreenshotResult) {
                            val hb = result.hardwareBuffer
                            val cs = result.colorSpace
                            var hwBitmap: Bitmap? = null
                            try {
                                hwBitmap = Bitmap.wrapHardwareBuffer(hb, cs)
                                val softCopy = hwBitmap?.copy(Bitmap.Config.ARGB_8888, false)
                                if (softCopy != null) {
                                    onResult(softCopy, null)
                                } else {
                                    onResult(null, "Ekran görüntüsü dönüştürülemedi")
                                }
                            } catch (t: Throwable) {
                                onResult(null, t.localizedMessage ?: "Ekran görüntüsü alınamadı")
                            } finally {
                                runCatching { hwBitmap?.recycle() }
                                runCatching { hb.close() }
                            }
                        }

                        override fun onFailure(errorCode: Int) {
                            val msg = when (errorCode) {
                                ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT ->
                                    "Çok kısa sürede tekrar SS istendi, biraz bekleyin"
                                ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS ->
                                    "Erişilebilirlik ekran yakalama izni eksik"
                                else -> "Sessiz ekran görüntüsü alınamadı (kod: $errorCode)"
                            }
                            onResult(null, msg)
                        }
                    }
                )
            } catch (t: Throwable) {
                onResult(null, t.localizedMessage ?: "Sessiz ekran görüntüsü başlatılamadı")
            }
        }

        suspend fun captureSilentScreenshotSuspend(timeoutMs: Long = 2600L): Pair<Bitmap?, String?> {
            if (!isRunning()) return null to "Sessiz ekran yakalama servisi aktif değil"
            return withTimeoutOrNull(timeoutMs) {
                suspendCancellableCoroutine { cont ->
                    captureSilentScreenshot { bmp, err ->
                        if (cont.isActive) {
                            cont.resume(bmp to err)
                        } else {
                            bmp?.recycle()
                        }
                    }
                }
            } ?: (null to "Sessiz ekran yakalama zaman aşımına uğradı")
        }
    }
}
