package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import org.json.JSONArray

/**
 * Nothing OS minimalist Home Screen Widget for NetNot.
 * Displays E2E vault status, pending task count, up to 3 pinned/recent items (respecting
 * Widget Privacy Mask), and direct Quick Note / Voice Capture triggers.
 */
class NetNotWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId)
        }
    }

    companion object {
        const val EXTRA_LAUNCH_ACTION = "netnot_launch_action"
        const val EXTRA_ITEM_ID = "netnot_item_id"

        fun requestUpdateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, NetNotWidgetProvider::class.java))
            if (ids.isEmpty()) return
            for (id in ids) {
                updateWidget(context, manager, id)
            }
        }

        private fun updateWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val prefs = context.getSharedPreferences("netnot_widget_cache", Context.MODE_PRIVATE)
            val pendingTasks = prefs.getInt("pending_tasks", 0)
            val totalNotes = prefs.getInt("total_notes", 0)
            val itemsJson = prefs.getString("items_json", "[]") ?: "[]"

            val views = RemoteViews(context.packageName, R.layout.widget_netnot)
            views.setTextViewText(R.id.widget_stats, "E2E · $pendingTasks GÖREV · $totalNotes NOT")

            val rowIds = listOf(R.id.widget_item_1, R.id.widget_item_2, R.id.widget_item_3)
            val parsed = runCatching { JSONArray(itemsJson) }.getOrDefault(JSONArray())

            if (parsed.length() == 0) {
                views.setViewVisibility(R.id.widget_item_1, View.VISIBLE)
                views.setTextViewText(R.id.widget_item_1, "• Şifreli kasa hazır · Yeni not veya ses ekleyin")
                views.setViewVisibility(R.id.widget_item_2, View.GONE)
                views.setViewVisibility(R.id.widget_item_3, View.GONE)
            } else {
                for (i in rowIds.indices) {
                    if (i < parsed.length()) {
                        val obj = parsed.getJSONObject(i)
                        val type = obj.optString("type", "NOTE")
                        val title = obj.optString("title", "Başlıksız")
                        val done = obj.optBoolean("completed", false)
                        val prefix = when (type) {
                            "TASK" -> if (done) "☑ " else "☐ "
                            "VOICE" -> "◉ "
                            else -> "• "
                        }
                        views.setViewVisibility(rowIds[i], View.VISIBLE)
                        views.setTextViewText(rowIds[i], "$prefix$title")
                        val itemIntent = Intent(context, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                            putExtra(EXTRA_LAUNCH_ACTION, "ACTION_OPEN_ITEM")
                            putExtra(EXTRA_ITEM_ID, obj.optString("id"))
                        }
                        val pi = PendingIntent.getActivity(
                            context,
                            200 + i,
                            itemIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                        views.setOnClickPendingIntent(rowIds[i], pi)
                    } else {
                        views.setViewVisibility(rowIds[i], View.GONE)
                    }
                }
            }

            // Root opens NetNot
            val openAppPi = PendingIntent.getActivity(
                context,
                100,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_brand, openAppPi)

            // Quick Note trigger
            val notePi = PendingIntent.getActivity(
                context,
                101,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra(EXTRA_LAUNCH_ACTION, "ACTION_QUICK_NOTE")
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_btn_note, notePi)

            // Voice Capture trigger
            val voicePi = PendingIntent.getActivity(
                context,
                102,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra(EXTRA_LAUNCH_ACTION, "ACTION_VOICE_CAPTURE")
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_btn_voice, voicePi)

            manager.updateAppWidget(widgetId, views)
        }
    }
}
