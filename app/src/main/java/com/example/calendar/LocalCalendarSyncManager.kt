package com.example.calendar

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.example.model.CalendarVisibility
import com.example.model.VaultItem
import java.util.Calendar
import java.util.TimeZone

data class DeviceCalendarAccount(
    val id: Long,
    val displayName: String,
    val accountName: String,
    val accountType: String,
    val color: Int,
    val isPrimary: Boolean,
    val isWritable: Boolean
) {
    val isGoogle: Boolean
        get() = accountType.equals("com.google", ignoreCase = true) ||
            accountName.endsWith("@gmail.com", ignoreCase = true)
}

data class DeviceCalendarEvent(
    val eventId: Long,
    val title: String,
    val description: String,
    val startMillis: Long,
    val endMillis: Long,
    val allDay: Boolean,
    val calendarName: String,
    val accountName: String,
    val calendarColor: Int,
    val isGoogleCalendar: Boolean = false
)

data class CalendarSyncReport(
    val accounts: List<DeviceCalendarAccount> = emptyList(),
    val events: List<DeviceCalendarEvent> = emptyList(),
    val errorMessage: String? = null
) {
    val googleAccount: DeviceCalendarAccount?
        get() = accounts.firstOrNull { it.isGoogle && it.isPrimary }
            ?: accounts.firstOrNull { it.isGoogle }

    val primaryWritable: DeviceCalendarAccount?
        get() = accounts.firstOrNull { it.isGoogle && it.isWritable && it.isPrimary }
            ?: accounts.firstOrNull { it.isGoogle && it.isWritable }
            ?: accounts.firstOrNull { it.isWritable && it.isPrimary }
            ?: accounts.firstOrNull { it.isWritable }
}

/**
 * Privacy-first local Android Calendar Provider (`CalendarContract`) two-way sync helper.
 * Reads real Google Calendar and local device calendar events directly on-device
 * (zero cloud proxy), normalizes UTC all-day Google events to local days, and writes
 * NetNot tasks/timeblocks directly into the user's primary Google/local calendar.
 */
object LocalCalendarSyncManager {

    fun hasCalendarPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasWritePermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun listDeviceCalendars(context: Context): List<DeviceCalendarAccount> {
        if (!hasCalendarPermission(context)) return emptyList()
        val accounts = mutableListOf<DeviceCalendarAccount>()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.CALENDAR_COLOR,
            CalendarContract.Calendars.IS_PRIMARY,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL
        )
        runCatching {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                null,
                null,
                null
            )?.use { cursor ->
                val idxId = cursor.getColumnIndex(CalendarContract.Calendars._ID)
                val idxName = cursor.getColumnIndex(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)
                val idxAcc = cursor.getColumnIndex(CalendarContract.Calendars.ACCOUNT_NAME)
                val idxType = cursor.getColumnIndex(CalendarContract.Calendars.ACCOUNT_TYPE)
                val idxColor = cursor.getColumnIndex(CalendarContract.Calendars.CALENDAR_COLOR)
                val idxPrimary = cursor.getColumnIndex(CalendarContract.Calendars.IS_PRIMARY)
                val idxAccess = cursor.getColumnIndex(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL)
                while (cursor.moveToNext()) {
                    val id = if (idxId >= 0) cursor.getLong(idxId) else continue
                    val displayName = if (idxName >= 0) cursor.getString(idxName).orEmpty() else "Calendar"
                    val accName = if (idxAcc >= 0) cursor.getString(idxAcc).orEmpty() else ""
                    val accType = if (idxType >= 0) cursor.getString(idxType).orEmpty() else ""
                    val color = if (idxColor >= 0) cursor.getInt(idxColor) else 0xFFFF6611.toInt()
                    val isPrimary = if (idxPrimary >= 0) cursor.getInt(idxPrimary) == 1 else false
                    val access = if (idxAccess >= 0) cursor.getInt(idxAccess) else 0
                    val isWritable = access >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR
                    accounts.add(
                        DeviceCalendarAccount(
                            id = id,
                            displayName = displayName.ifBlank { accName.ifBlank { "Calendar" } },
                            accountName = accName,
                            accountType = accType,
                            color = color,
                            isPrimary = isPrimary,
                            isWritable = isWritable
                        )
                    )
                }
            }
        }
        return accounts.sortedWith(
            compareByDescending<DeviceCalendarAccount> { it.isGoogle }
                .thenByDescending { it.isPrimary }
                .thenByDescending { it.isWritable }
        )
    }

    /**
     * Full month/range sync report reading Google Calendar + local device calendars.
     * Queries `CalendarContract.Instances` without OEM-breaking `VISIBLE = 1` filters,
     * normalizes UTC all-day dates to local timezone midnight, and falls back to `Events`
     * if `Instances` returns empty.
     */
    fun syncRangeReport(
        context: Context,
        rangeStartMillis: Long,
        rangeEndMillis: Long
    ): CalendarSyncReport {
        if (!hasCalendarPermission(context)) {
            return CalendarSyncReport(errorMessage = "Calendar read permission not granted")
        }

        val accounts = listDeviceCalendars(context)
        val accountMap = accounts.associateBy { it.id }

        // Pad query by +-24h so UTC all-day events at month boundaries are never missed
        val padMs = 24L * 60L * 60L * 1000L
        val queryStart = rangeStartMillis - padMs
        val queryEnd = rangeEndMillis + padMs

        val collected = mutableListOf<DeviceCalendarEvent>()
        var lastError: String? = null

        // Primary query: CalendarContract.Instances (handles recurring Google Calendar events!)
        val uriBuilder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(uriBuilder, queryStart)
        ContentUris.appendId(uriBuilder, queryEnd)

        val instancesProjection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.CALENDAR_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.DESCRIPTION,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.CALENDAR_DISPLAY_NAME,
            CalendarContract.Instances.CALENDAR_COLOR
        )

        runCatching {
            context.contentResolver.query(
                uriBuilder.build(),
                instancesProjection,
                null,
                null,
                "${CalendarContract.Instances.BEGIN} ASC"
            )?.use { cursor ->
                val idxId = cursor.getColumnIndex(CalendarContract.Instances.EVENT_ID)
                val idxCalId = cursor.getColumnIndex(CalendarContract.Instances.CALENDAR_ID)
                val idxTitle = cursor.getColumnIndex(CalendarContract.Instances.TITLE)
                val idxDesc = cursor.getColumnIndex(CalendarContract.Instances.DESCRIPTION)
                val idxBegin = cursor.getColumnIndex(CalendarContract.Instances.BEGIN)
                val idxEnd = cursor.getColumnIndex(CalendarContract.Instances.END)
                val idxAllDay = cursor.getColumnIndex(CalendarContract.Instances.ALL_DAY)
                val idxCalName = cursor.getColumnIndex(CalendarContract.Instances.CALENDAR_DISPLAY_NAME)
                val idxColor = cursor.getColumnIndex(CalendarContract.Instances.CALENDAR_COLOR)

                while (cursor.moveToNext()) {
                    val title = if (idxTitle >= 0) cursor.getString(idxTitle).orEmpty().trim() else ""
                    if (title.isBlank()) continue
                    val rawBegin = if (idxBegin >= 0) cursor.getLong(idxBegin) else continue
                    val rawEnd = if (idxEnd >= 0) cursor.getLong(idxEnd) else rawBegin + 3_600_000L
                    val allDay = if (idxAllDay >= 0) cursor.getInt(idxAllDay) == 1 else false

                    val startMs = if (allDay) normalizeUtcAllDayToLocalStart(rawBegin) else rawBegin
                    val endMs = if (allDay) startMs + 24L * 60L * 60L * 1000L - 1000L else rawEnd
                    if (startMs < rangeStartMillis || startMs >= rangeEndMillis) continue

                    val calId = if (idxCalId >= 0) cursor.getLong(idxCalId) else -1L
                    val acc = accountMap[calId]
                    val calName = if (idxCalName >= 0) cursor.getString(idxCalName).orEmpty() else ""
                    val color = if (idxColor >= 0) cursor.getInt(idxColor) else (acc?.color ?: 0xFFFF6611.toInt())

                    collected.add(
                        DeviceCalendarEvent(
                            eventId = if (idxId >= 0) cursor.getLong(idxId) else 0L,
                            title = title,
                            description = if (idxDesc >= 0) cursor.getString(idxDesc).orEmpty() else "",
                            startMillis = startMs,
                            endMillis = endMs,
                            allDay = allDay,
                            calendarName = calName.ifBlank { acc?.displayName ?: "Calendar" },
                            accountName = acc?.accountName.orEmpty(),
                            calendarColor = if (color == 0) 0xFFFF6611.toInt() else color,
                            isGoogleCalendar = acc?.isGoogle == true
                        )
                    )
                }
            }
        }.onFailure { err ->
            lastError = err.localizedMessage
        }

        // Fallback: query CalendarContract.Events directly if Instances yielded nothing
        if (collected.isEmpty()) {
            val eventsProjection = arrayOf(
                CalendarContract.Events._ID,
                CalendarContract.Events.CALENDAR_ID,
                CalendarContract.Events.TITLE,
                CalendarContract.Events.DESCRIPTION,
                CalendarContract.Events.DTSTART,
                CalendarContract.Events.DTEND,
                CalendarContract.Events.ALL_DAY,
                CalendarContract.Events.CALENDAR_COLOR
            )
            val selection = "${CalendarContract.Events.DELETED} != 1 AND ${CalendarContract.Events.DTSTART} >= ? AND ${CalendarContract.Events.DTSTART} <= ?"
            val selectionArgs = arrayOf(queryStart.toString(), queryEnd.toString())

            runCatching {
                context.contentResolver.query(
                    CalendarContract.Events.CONTENT_URI,
                    eventsProjection,
                    selection,
                    selectionArgs,
                    "${CalendarContract.Events.DTSTART} ASC"
                )?.use { cursor ->
                    val idxId = cursor.getColumnIndex(CalendarContract.Events._ID)
                    val idxCalId = cursor.getColumnIndex(CalendarContract.Events.CALENDAR_ID)
                    val idxTitle = cursor.getColumnIndex(CalendarContract.Events.TITLE)
                    val idxDesc = cursor.getColumnIndex(CalendarContract.Events.DESCRIPTION)
                    val idxStart = cursor.getColumnIndex(CalendarContract.Events.DTSTART)
                    val idxEnd = cursor.getColumnIndex(CalendarContract.Events.DTEND)
                    val idxAllDay = cursor.getColumnIndex(CalendarContract.Events.ALL_DAY)
                    val idxColor = cursor.getColumnIndex(CalendarContract.Events.CALENDAR_COLOR)

                    while (cursor.moveToNext()) {
                        val title = if (idxTitle >= 0) cursor.getString(idxTitle).orEmpty().trim() else ""
                        if (title.isBlank()) continue
                        val rawStart = if (idxStart >= 0) cursor.getLong(idxStart) else continue
                        val rawEnd = if (idxEnd >= 0) cursor.getLong(idxEnd) else rawStart + 3_600_000L
                        val allDay = if (idxAllDay >= 0) cursor.getInt(idxAllDay) == 1 else false

                        val startMs = if (allDay) normalizeUtcAllDayToLocalStart(rawStart) else rawStart
                        val endMs = if (allDay) startMs + 24L * 60L * 60L * 1000L - 1000L else rawEnd
                        if (startMs < rangeStartMillis || startMs >= rangeEndMillis) continue

                        val calId = if (idxCalId >= 0) cursor.getLong(idxCalId) else -1L
                        val acc = accountMap[calId]
                        val color = if (idxColor >= 0) cursor.getInt(idxColor) else (acc?.color ?: 0xFFFF6611.toInt())

                        collected.add(
                            DeviceCalendarEvent(
                                eventId = if (idxId >= 0) cursor.getLong(idxId) else 0L,
                                title = title,
                                description = if (idxDesc >= 0) cursor.getString(idxDesc).orEmpty() else "",
                                startMillis = startMs,
                                endMillis = endMs,
                                allDay = allDay,
                                calendarName = acc?.displayName ?: "Calendar",
                                accountName = acc?.accountName.orEmpty(),
                                calendarColor = if (color == 0) 0xFFFF6611.toInt() else color,
                                isGoogleCalendar = acc?.isGoogle == true
                            )
                        )
                    }
                }
            }.onFailure { err ->
                if (lastError == null) lastError = err.localizedMessage
            }
        }

        val deduped = collected
            .distinctBy { "${it.eventId}_${it.startMillis}_${it.title}" }
            .sortedBy { it.startMillis }

        return CalendarSyncReport(
            accounts = accounts,
            events = deduped,
            errorMessage = if (deduped.isEmpty()) lastError else null
        )
    }

    fun readEventsInRange(
        context: Context,
        rangeStartMillis: Long,
        rangeEndMillis: Long
    ): List<DeviceCalendarEvent> = syncRangeReport(context, rangeStartMillis, rangeEndMillis).events

    /**
     * Inserts a NetNot task/timeblock directly into the user's primary Google Calendar
     * (or fallback writable device calendar). Returns the target calendar name on success, or null.
     */
    fun writeItemToLocalCalendarWithTarget(context: Context, item: VaultItem): String? {
        if (!hasCalendarPermission(context) || !hasWritePermission(context)) return null
        val target = listDeviceCalendars(context).let { accs ->
            accs.firstOrNull { it.isGoogle && it.isWritable && it.isPrimary }
                ?: accs.firstOrNull { it.isGoogle && it.isWritable }
                ?: accs.firstOrNull { it.isWritable && it.isPrimary }
                ?: accs.firstOrNull { it.isWritable }
        } ?: return null

        val startMs = item.dueDateMillis ?: System.currentTimeMillis()
        val endMs = item.endTimeMillis ?: (startMs + 45 * 60 * 1000L)

        val exportTitle = when (item.calendarVisibility) {
            CalendarVisibility.SPACE_BUSY -> "Busy (NetNot)"
            else -> item.title.ifBlank { "NetNot Task" }
        }
        val exportDesc = when (item.calendarVisibility) {
            CalendarVisibility.SPACE_BUSY -> "NetNot encrypted time block"
            else -> item.content.take(280)
        }

        val values = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, target.id)
            put(CalendarContract.Events.TITLE, exportTitle)
            put(CalendarContract.Events.DESCRIPTION, exportDesc)
            put(CalendarContract.Events.DTSTART, startMs)
            put(CalendarContract.Events.DTEND, endMs)
            put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
            put(CalendarContract.Events.AVAILABILITY, CalendarContract.Events.AVAILABILITY_BUSY)
        }

        val insertedUri = runCatching {
            context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
        }.getOrNull()

        if (insertedUri != null) {
            runCatching {
                val eventId = ContentUris.parseId(insertedUri)
                if (eventId > 0L) {
                    context.getSharedPreferences(PREF_CALENDAR_LINKS, Context.MODE_PRIVATE)
                        .edit()
                        .putLong(item.id, eventId)
                        .apply()
                }
            }
        }

        return if (insertedUri != null) {
            if (target.isGoogle) "Google Calendar (${target.accountName.ifBlank { target.displayName }})"
            else target.displayName
        } else null
    }

    /**
     * Deletes the linked device/Google Calendar event for a NetNot item if one was exported.
     * Returns true if a calendar event was deleted.
     */
    fun deleteItemFromLocalCalendar(context: Context, itemId: String): Boolean {
        if (!hasWritePermission(context)) return false
        val prefs = context.getSharedPreferences(PREF_CALENDAR_LINKS, Context.MODE_PRIVATE)
        val eventId = prefs.getLong(itemId, -1L)
        if (eventId <= 0L) return false
        val deleted = runCatching {
            val eventUri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
            context.contentResolver.delete(eventUri, null, null) > 0
        }.getOrDefault(false)
        prefs.edit().remove(itemId).apply()
        return deleted
    }

    fun hasLinkedCalendarEvent(context: Context, itemId: String): Boolean {
        val prefs = context.getSharedPreferences(PREF_CALENDAR_LINKS, Context.MODE_PRIVATE)
        return prefs.getLong(itemId, -1L) > 0L
    }

    private val PREF_CALENDAR_LINKS = "netnot_calendar_links"

    fun writeItemToLocalCalendar(context: Context, item: VaultItem): Boolean {
        return writeItemToLocalCalendarWithTarget(context, item) != null
    }

    fun buildOpenGoogleCalendarIntent(epochMillis: Long): Intent {
        val builder: Uri.Builder = CalendarContract.CONTENT_URI.buildUpon()
        builder.appendPath("time")
        ContentUris.appendId(builder, epochMillis)
        return Intent(Intent.ACTION_VIEW).setData(builder.build())
    }

    /**
     * Android CalendarContract stores all-day event BEGIN timestamps in UTC midnight.
     * Convert that UTC Year/Month/Day into local timezone midnight so it lands on the exact day.
     */
    private fun normalizeUtcAllDayToLocalStart(utcMillis: Long): Long {
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = utcMillis
        }
        val localCal = Calendar.getInstance().apply {
            set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
            set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
            set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return localCal.timeInMillis
    }
}
