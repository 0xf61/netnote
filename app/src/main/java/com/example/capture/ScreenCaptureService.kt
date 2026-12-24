package com.example.capture

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.example.R
import com.example.ui.screens.AttachmentImageHelper
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Play-compliant, short-lived Android MediaProjection service that captures a single crisp
 * full-screen screenshot on explicit user confirmation, saves it to private storage, and stops immediately.
 */
class ScreenCaptureService : Service() {

    companion object {
        private const val CHANNEL_ID = "netnot_screen_capture"
        private const val NOTIF_ID = 4721
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"

        private val _capturedFileFlow = MutableSharedFlow<String>(extraBufferCapacity = 1)
        val capturedFileFlow: SharedFlow<String> = _capturedFileFlow.asSharedFlow()

        fun createFullScreenCaptureIntent(context: Context): Intent? {
            val mgr = context.getSystemService(MediaProjectionManager::class.java) ?: return null
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                mgr.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
            } else {
                mgr.createScreenCaptureIntent()
            }
        }

        fun startCapture(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, ScreenCaptureService::class.java).apply {
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private val captured = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIF_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            ?: Activity.RESULT_CANCELED
        val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        }

        if (resultCode != Activity.RESULT_OK || resultData == null) {
            cleanupAndStop()
            return START_NOT_STICKY
        }

        // Wait briefly so the consent dialog finishes dismissing before grabbing the underlying frame
        mainHandler.postDelayed({
            captureSingleFrame(resultCode, resultData)
        }, 320L)

        return START_NOT_STICKY
    }

    private fun captureSingleFrame(resultCode: Int, resultData: Intent) {
        try {
            val projectionManager = getSystemService(MediaProjectionManager::class.java)
            val projection = projectionManager.getMediaProjection(resultCode, resultData)
            if (projection == null) {
                cleanupAndStop()
                return
            }
            mediaProjection = projection
            projection.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    cleanupAndStop()
                }
            }, mainHandler)

            val (width, height, densityDpi) = resolveDisplayBounds()
            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            imageReader = reader

            reader.setOnImageAvailableListener({ ir ->
                if (!captured.compareAndSet(false, true)) return@setOnImageAvailableListener
                val image = ir.acquireLatestImage()
                if (image == null) {
                    captured.set(false)
                    return@setOnImageAvailableListener
                }
                try {
                    val plane = image.planes[0]
                    val buffer = plane.buffer
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val rowPadding = rowStride - pixelStride * width
                    val paddedBitmap = Bitmap.createBitmap(
                        width + rowPadding / pixelStride,
                        height,
                        Bitmap.Config.ARGB_8888
                    )
                    paddedBitmap.copyPixelsFromBuffer(buffer)
                    val cropped = Bitmap.createBitmap(paddedBitmap, 0, 0, width, height)
                    if (cropped !== paddedBitmap) paddedBitmap.recycle()

                    val savedName = AttachmentImageHelper.saveBitmap(applicationContext, cropped)
                    cropped.recycle()
                    if (savedName != null) {
                        _capturedFileFlow.tryEmit(savedName)
                    }
                } catch (_: Exception) {
                } finally {
                    image.close()
                    cleanupAndStop()
                }
            }, mainHandler)

            virtualDisplay = projection.createVirtualDisplay(
                "NetNotQuickCapture",
                width,
                height,
                densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                mainHandler
            )

            // Safety timeout in case no frame arrives within 2.5s
            mainHandler.postDelayed({
                if (!captured.get()) {
                    cleanupAndStop()
                }
            }, 2500L)
        } catch (_: Exception) {
            cleanupAndStop()
        }
    }

    private fun resolveDisplayBounds(): Triple<Int, Int, Int> {
        val wm = getSystemService(WindowManager::class.java)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            val dpi = resources.displayMetrics.densityDpi
            Triple(bounds.width().coerceAtLeast(720), bounds.height().coerceAtLeast(1280), dpi)
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)
            Triple(
                metrics.widthPixels.coerceAtLeast(720),
                metrics.heightPixels.coerceAtLeast(1280),
                metrics.densityDpi
            )
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "NetNot Ekran Yakalama",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "İsteğe bağlı ekran görüntüsü yakalama ve çevrimdışı OCR analizi"
                    }
                )
            }
        }
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("NetNot ekran görüntüsü alınıyor")
            .setContentText("Yerel OCR ve çizim için kare yakalanıyor...")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
    }

    private fun cleanupAndStop() {
        try {
            virtualDisplay?.release()
        } catch (_: Exception) {
        }
        virtualDisplay = null
        try {
            imageReader?.setOnImageAvailableListener(null, null)
            imageReader?.close()
        } catch (_: Exception) {
        }
        imageReader = null
        try {
            mediaProjection?.stop()
        } catch (_: Exception) {
        }
        mediaProjection = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        cleanupAndStop()
        super.onDestroy()
    }
}
