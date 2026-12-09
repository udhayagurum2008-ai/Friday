package com.example.core.security

import android.app.KeyguardManager
import android.content.Context
import com.example.data.local.FridayPreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Enforces lock-screen safety rules:
 * - Safe commands (time, weather, music/media, flashlight, alarms, timers, battery) work even when locked.
 * - Sensitive commands (calls, SMS/WhatsApp, reading/replying notifications, personal memory,
 *   opening apps, clipboard, screen reading/tapping) require unlocking the phone first when enabled.
 */
@Singleton
class LockScreenGuard @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesRepository: FridayPreferencesRepository
) {
    private val sensitiveCommandIds = setOf(
        "call_contact",
        "send_message",
        "notifications",
        "personal_memory",
        "open_app",
        "screen_control",
        "clipboard"
    )

    fun isDeviceLocked(): Boolean {
        val km = context.getSystemService(KeyguardManager::class.java) ?: return false
        return km.isKeyguardLocked
    }

    suspend fun checkBlockedReason(commandId: String, displayName: String, userName: String): String? {
        if (!isDeviceLocked()) return null
        val settings = preferencesRepository.getCurrentSettings()
        if (!settings.lockScreenRestrictSensitive) return null
        if (commandId !in sensitiveCommandIds) return null
        return "Your phone is locked, $userName. Please unlock it first before I run $displayName."
    }
}
