package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.crypto.RecoveryWordlist
import com.example.crypto.VaultCryptoManager
import com.example.data.VaultRepository
import com.example.data.local.NetNotDatabase
import com.example.data.local.VaultPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Nothing OS Essential Space "UPCOMING" style Home Screen Widget for NetNot.
 * Clean, distraction-free dark card showing upcoming dated notes and `#task` items with
 * interactive 1-tap checkboxes and right-aligned date/time tags (red for today/overdue).
 */
class NetNotWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_TOGGLE_TASK) {
            val itemId = intent.getStringExtra(EXTRA_ITEM_ID) ?: return
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val appContext = context.applicationContext
                    val db = NetNotDatabase.getInstance(appContext)
                    val crypto = VaultCryptoManager()
                    val prefs = VaultPreferences(appContext)
                    val settings = prefs.getCurrentSettings()
                    val phrase = settings.sealedRecoveryPhrase?.let { crypto.unsealPhraseFromDeviceStorage(it) }
                    if (phrase != null && RecoveryWordlist.isValidPhrase(phrase)) {
                        crypto.unlockWithRecoveryPhrase(phrase)
                        val repo = VaultRepository(
                            context = appContext,
                            dao = db.vaultDao(),
                            spaceDao = db.spaceHierarchyDao(),
                            crypto = crypto,
                            preferences = prefs,
                            onWidgetRefreshRequested = { requestUpdateAll(appContext) }
                        )
                        repo.ensureRootIdentityAndUnlockSpaces()
                        repo.toggleTaskCompletedById(itemId)
                    }
                } catch (_: Exception) {
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId)
        }
    }

    private data class WidgetRowIds(
        val rowId: Int,
        val checkId: Int,
        val titleId: Int,
        val dateId: Int
    )

    companion object {
        const val EXTRA_LAUNCH_ACTION = "netnot_launch_action"
        const val EXTRA_ITEM_ID = "netnot_item_id"
        const val ACTION_TOGGLE_TASK = "com.example.widget.ACTION_TOGGLE_TASK"

        private val COLOR_TEXT_PRIMARY = Color.parseColor("#FFF2F2F7")
        private val COLOR_TEXT_DONE = Color.parseColor("#FF7A7C84")
        private val COLOR_DATE_URGENT = Color.parseColor("#FFFF3B30")
        private val COLOR_DATE_UPCOMING = Color.parseColor("#FF9A9BA2")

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
            val itemsJson = prefs.getString("items_json", "[]") ?: "[]"

            val views = RemoteViews(context.packageName, R.layout.widget_netnot)
            val rows = listOf(
                WidgetRowIds(R.id.widget_row_1, R.id.widget_check_1, R.id.widget_title_1, R.id.widget_date_1),
                WidgetRowIds(R.id.widget_row_2, R.id.widget_check_2, R.id.widget_title_2, R.id.widget_date_2),
                WidgetRowIds(R.id.widget_row_3, R.id.widget_check_3, R.id.widget_title_3, R.id.widget_date_3),
                WidgetRowIds(R.id.widget_row_4, R.id.widget_check_4, R.id.widget_title_4, R.id.widget_date_4)
            )

            val parsed = runCatching { JSONArray(itemsJson) }.getOrDefault(JSONArray())

            // Header & root tap open NetNot
            val openAppPi = PendingIntent.getActivity(
                context,
                100,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_header, openAppPi)
            views.setOnClickPendingIntent(R.id.widget_empty, openAppPi)

            if (parsed.length() == 0) {
                views.setViewVisibility(R.id.widget_empty, View.VISIBLE)
                rows.forEach { views.setViewVisibility(it.rowId, View.GONE) }
            } else {
                views.setViewVisibility(R.id.widget_empty, View.GONE)
                for (i in rows.indices) {
                    val r = rows[i]
                    if (i < parsed.length()) {
                        val obj = parsed.getJSONObject(i)
                        val itemId = obj.optString("id", "")
                        val title = obj.optString("title", "Başlıksız")
                        val done = obj.optBoolean("completed", false)
                        val dueMillis = obj.optLong("dueDateMillis", -1L)

                        views.setViewVisibility(r.rowId, View.VISIBLE)
                        views.setImageViewResource(
                            r.checkId,
                            if (done) R.drawable.ic_widget_checkbox_checked else R.drawable.ic_widget_checkbox_unchecked
                        )
                        views.setTextViewText(r.titleId, title)
                        views.setTextColor(r.titleId, if (done) COLOR_TEXT_DONE else COLOR_TEXT_PRIMARY)
                        views.setInt(
                            r.titleId,
                            "setPaintFlags",
                            if (done) Paint.STRIKE_THRU_TEXT_FLAG or Paint.ANTI_ALIAS_FLAG else Paint.ANTI_ALIAS_FLAG
                        )

                        val dateBadge = formatUpcomingDate(dueMillis, done)
                        if (dateBadge != null) {
                            views.setViewVisibility(r.dateId, View.VISIBLE)
                            views.setTextViewText(r.dateId, dateBadge.first)
                            views.setTextColor(r.dateId, dateBadge.second)
                        } else {
                            views.setViewVisibility(r.dateId, View.GONE)
                        }

                        // Tapping checkbox toggles completion directly in encrypted Room vault
                        val toggleIntent = Intent(context, NetNotWidgetProvider::class.java).apply {
                            action = ACTION_TOGGLE_TASK
                            putExtra(EXTRA_ITEM_ID, itemId)
                        }
                        val togglePi = PendingIntent.getBroadcast(
                            context,
                            300 + i,
                            toggleIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                        views.setOnClickPendingIntent(r.checkId, togglePi)

                        // Tapping title/date opens that specific note in NetNot
                        val itemIntent = Intent(context, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                            putExtra(EXTRA_LAUNCH_ACTION, "ACTION_OPEN_ITEM")
                            putExtra(EXTRA_ITEM_ID, itemId)
                        }
                        val openItemPi = PendingIntent.getActivity(
                            context,
                            200 + i,
                            itemIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                        views.setOnClickPendingIntent(r.titleId, openItemPi)
                        views.setOnClickPendingIntent(r.dateId, openItemPi)
                    } else {
                        views.setViewVisibility(r.rowId, View.GONE)
                    }
                }
            }

            manager.updateAppWidget(widgetId, views)
        }

        private fun formatUpcomingDate(dueMillis: Long, done: Boolean): Pair<String, Int>? {
            if (dueMillis <= 0L) return null
            val localeTr = Locale.forLanguageTag("tr")
            val nowCal = Calendar.getInstance()
            val dueCal = Calendar.getInstance().apply { timeInMillis = dueMillis }

            val sameDay = nowCal.get(Calendar.YEAR) == dueCal.get(Calendar.YEAR) &&
                nowCal.get(Calendar.DAY_OF_YEAR) == dueCal.get(Calendar.DAY_OF_YEAR)

            val hasExplicitTime = dueCal.get(Calendar.HOUR_OF_DAY) != 0 || dueCal.get(Calendar.MINUTE) != 0
            val timeFmt = SimpleDateFormat("HH:mm", localeTr)
            val dateFmt = SimpleDateFormat("d MMM", localeTr)

            val startOfToday = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis

            val isOverdue = dueMillis < startOfToday
            val text = when {
                sameDay && hasExplicitTime -> timeFmt.format(Date(dueMillis))
                sameDay -> "Bugün"
                hasExplicitTime -> "${dateFmt.format(Date(dueMillis))} / ${timeFmt.format(Date(dueMillis))}"
                else -> dateFmt.format(Date(dueMillis))
            }

            val color = when {
                done -> COLOR_TEXT_DONE
                sameDay || isOverdue -> COLOR_DATE_URGENT
                else -> COLOR_DATE_UPCOMING
            }
            return text to color
        }
    }
}
