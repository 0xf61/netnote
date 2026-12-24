package com.example.assist

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings

/**
 * Reliable Digital Assistant (Power Button Long-Press) role & settings helper.
 *
 * Works cleanly with Activity-based `ACTION_ASSIST` digital assistants (like Home Assistant
 * Companion) across Android 10–17 / Nothing OS without requiring a `VoiceInteractionService`.
 */
object DigitalAssistantHelper {

    /**
     * Checks whether NetNot is currently selected as the device's default Digital Assistant:
     * 1. Official Android 10+ `RoleManager.isRoleHeld(RoleManager.ROLE_ASSISTANT)`.
     * 2. `Settings.Secure` `"assistant"` / `"voice_interaction_service"` values.
     * 3. Default `ACTION_ASSIST` Activity resolution via `PackageManager`.
     */
    fun isDefaultDigitalAssistant(context: Context): Boolean {
        val pkg = context.packageName

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val holdsRole = runCatching {
                val roleManager = context.getSystemService(RoleManager::class.java)
                roleManager != null && roleManager.isRoleHeld(RoleManager.ROLE_ASSISTANT)
            }.getOrDefault(false)
            if (holdsRole) return true
        }

        val secureMatch = runCatching {
            val assistant = Settings.Secure.getString(context.contentResolver, "assistant").orEmpty()
            val voiceService = Settings.Secure.getString(context.contentResolver, "voice_interaction_service").orEmpty()
            assistant.contains(pkg, ignoreCase = true) || voiceService.contains(pkg, ignoreCase = true)
        }.getOrDefault(false)
        if (secureMatch) return true

        val resolvedAssistPkg = runCatching {
            val assistIntent = Intent(Intent.ACTION_ASSIST)
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.resolveActivity(
                    assistIntent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.resolveActivity(
                    assistIntent,
                    PackageManager.MATCH_DEFAULT_ONLY
                )
            }
            resolved?.activityInfo?.packageName
        }.getOrNull()

        return resolvedAssistPkg == pkg
    }

    /**
     * Opens the system Default Digital Assistant picker screen.
     */
    fun openAssistantSettings(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }.onFailure {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }
        }
    }
}
