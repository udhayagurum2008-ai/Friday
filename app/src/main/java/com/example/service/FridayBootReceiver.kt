package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

private const val TAG = "FridayBootReceiver"

class FridayBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == "android.intent.action.QUICKBOOT_POWERON" ||
            action == "com.htc.intent.action.QUICKBOOT_POWERON"
        ) {
            Log.i(TAG, "Received $action — scheduling Friday listener watchdog")
            ServiceWatchdogWorker.schedule(context)
            // On Android 14+, starting a microphone FGS directly from BOOT_COMPLETED may be restricted;
            // attempt safely and let the watchdog handle recovery cleanly.
            FridayListenerService.start(context)
        }
    }
}
