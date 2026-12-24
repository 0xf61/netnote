package com.example

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.ui.NetNotApp
import com.example.ui.NetNotViewModel
import com.example.widget.NetNotWidgetProvider

class MainActivity : ComponentActivity() {

    private val viewModel: NetNotViewModel by viewModels()
    private val keyHandler = Handler(Looper.getMainLooper())

    private var assistKeyDown = false
    private var longPressTriggered = false

    private val powerAssistLongPressRunnable = Runnable {
        if (assistKeyDown) {
            longPressTriggered = true
            launchEssentialQuickCapture()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)
        setContent {
            NetNotApp(viewModel = viewModel)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    /**
     * Handles dedicated Assist / Voice Assist hardware key long-press.
     * Volume Up/Down keys are never intercepted so normal system volume always works.
     */
    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        val isAssistKey = code == KeyEvent.KEYCODE_ASSIST || code == KeyEvent.KEYCODE_VOICE_ASSIST
        if (!isAssistKey) {
            return super.dispatchKeyEvent(event)
        }

        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (event.repeatCount == 0) {
                    assistKeyDown = true
                    longPressTriggered = false
                    keyHandler.removeCallbacks(powerAssistLongPressRunnable)
                    keyHandler.postDelayed(powerAssistLongPressRunnable, 380L)
                }
                return true
            }

            KeyEvent.ACTION_UP -> {
                keyHandler.removeCallbacks(powerAssistLongPressRunnable)
                assistKeyDown = false
                longPressTriggered = false
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        super.onDestroy()
        keyHandler.removeCallbacksAndMessages(null)
    }

    private fun launchEssentialQuickCapture() {
        startActivity(
            Intent(this, QuickCaptureActivity::class.java).apply {
                action = Intent.ACTION_ASSIST
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
        )
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val extraAction = intent.getStringExtra(NetNotWidgetProvider.EXTRA_LAUNCH_ACTION)
        val itemId = intent.getStringExtra(NetNotWidgetProvider.EXTRA_ITEM_ID)
        if (extraAction != null) {
            viewModel.handleLaunchAction(extraAction, itemId)
            return
        }
        when (intent.action) {
            Intent.ACTION_ASSIST, Intent.ACTION_VOICE_COMMAND -> {
                launchEssentialQuickCapture()
            }
            "com.example.ACTION_VOICE_CAPTURE" -> {
                viewModel.handleLaunchAction("ACTION_VOICE_CAPTURE", null)
            }
            "com.example.ACTION_QUICK_NOTE", Intent.ACTION_CREATE_NOTE -> {
                viewModel.handleLaunchAction("ACTION_QUICK_NOTE", null)
            }
            "com.example.ACTION_QUICK_TASK" -> {
                viewModel.handleLaunchAction("ACTION_QUICK_TASK", null)
            }
        }
    }
}
