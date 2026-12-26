package com.example.location

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.model.VaultItem

/**
 * Lightweight, zero-dependency location reminder manager backed by Android's
 * built-in [LocationManager] proximity alerts and local notifications.
 */
object LocationReminderManager {

    const val ACTION_LOCATION_REMINDER = "com.example.location.ACTION_LOCATION_REMINDER"
    const val EXTRA_ITEM_ID = "extra_item_id"
    const val EXTRA_TITLE = "extra_title"
    const val EXTRA_LOCATION_NAME = "extra_location_name"
    const val CHANNEL_ID = "netnot_location_reminders"
    const val DEFAULT_RADIUS_METERS = 150f

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    fun getLastKnownLocation(context: Context): Pair<Double, Double>? {
        if (!hasLocationPermission(context)) return null
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return null

        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )

        val candidates = mutableListOf<Location>()
        for (provider in providers) {
            val loc = try {
                locationManager.getLastKnownLocation(provider)
            } catch (_: SecurityException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            } catch (_: Exception) {
                null
            }
            if (loc != null && loc.latitude.isFinite() && loc.longitude.isFinite()) {
                candidates.add(loc)
            }
        }

        val best = candidates.maxWithOrNull(
            compareBy<Location> { it.time / 120_000L }
                .thenBy { if (it.hasAccuracy()) -it.accuracy else -Float.MAX_VALUE }
        ) ?: return null

        return Pair(best.latitude, best.longitude)
    }

    @SuppressLint("MissingPermission")
    fun registerProximityReminder(context: Context, item: VaultItem): Boolean {
        val lat = item.locationLat ?: return false
        val lng = item.locationLng ?: return false
        if (!lat.isFinite() || !lng.isFinite()) return false
        if (!hasLocationPermission(context)) return false

        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return false

        ensureNotificationChannel(context)

        val radius = item.locationRadiusMeters.takeIf { it.isFinite() && it > 0f }
            ?: DEFAULT_RADIUS_METERS

        val pendingIntent = buildProximityPendingIntent(
            context = context,
            itemId = item.id,
            title = item.displayTaskTitle,
            locationName = item.locationName.orEmpty(),
            createFlags = PendingIntent.FLAG_UPDATE_CURRENT
        ) ?: return false

        return try {
            locationManager.addProximityAlert(lat, lng, radius, -1L, pendingIntent)
            true
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    fun cancelProximityReminder(context: Context, itemId: String) {
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return

        val pendingIntent = buildProximityPendingIntent(
            context = context,
            itemId = itemId,
            title = "",
            locationName = "",
            createFlags = PendingIntent.FLAG_NO_CREATE
        ) ?: return

        try {
            locationManager.removeProximityAlert(pendingIntent)
        } catch (_: SecurityException) {
            // Permission may have been revoked after alert registration.
        } catch (_: Exception) {
            // Ignore platform cancellation errors safely.
        } finally {
            pendingIntent.cancel()
        }
    }

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "Location Reminders",
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = "Alerts when you enter a saved place for a task"
                    }
                )
            }
        }
    }

    internal fun requestCodeForItem(itemId: String): Int =
        (itemId.hashCode() and 0x7FFFFFFF).coerceAtLeast(1)

    internal fun notificationIdForItem(itemId: String): Int =
        40_000 + (itemId.hashCode() and 0x0FFFFFFF) % 50_000

    private fun buildProximityPendingIntent(
        context: Context,
        itemId: String,
        title: String,
        locationName: String,
        createFlags: Int
    ): PendingIntent? {
        val intent = Intent(context, LocationReminderReceiver::class.java).apply {
            action = ACTION_LOCATION_REMINDER
            putExtra(EXTRA_ITEM_ID, itemId)
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_LOCATION_NAME, locationName)
        }
        val mutabilityFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE
        } else {
            0
        }
        return PendingIntent.getBroadcast(
            context,
            requestCodeForItem(itemId),
            intent,
            createFlags or mutabilityFlag
        )
    }
}

class LocationReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != LocationReminderManager.ACTION_LOCATION_REMINDER) return

        val entering = intent.getBooleanExtra(LocationManager.KEY_PROXIMITY_ENTERING, true)
        if (!entering) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val hasPostPermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasPostPermission) return
        }

        val itemId = intent.getStringExtra(LocationReminderManager.EXTRA_ITEM_ID).orEmpty()
        val title = intent.getStringExtra(LocationReminderManager.EXTRA_TITLE)
            ?.takeIf { it.isNotBlank() } ?: "Task reminder"
        val locationName = intent.getStringExtra(LocationReminderManager.EXTRA_LOCATION_NAME)
            ?.trim().orEmpty()

        LocationReminderManager.ensureNotificationChannel(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openFlags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        val openPendingIntent = PendingIntent.getActivity(
            context,
            LocationReminderManager.requestCodeForItem(itemId),
            openIntent,
            openFlags
        )

        val heading = if (locationName.isNotBlank()) {
            "Arrived at $locationName"
        } else {
            "Location reminder"
        }

        val notification = NotificationCompat.Builder(context, LocationReminderManager.CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(heading)
            .setContentText(title)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openPendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(
                LocationReminderManager.notificationIdForItem(itemId),
                notification
            )
        }
    }
}
