package com.example.service

import android.accessibilityservice.AccessibilityService
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

private const val TAG = "FridayAccessibility"

@AndroidEntryPoint
class FridayAccessibilityService : AccessibilityService() {

    @Inject
    lateinit var accessibilityBridge: AccessibilityBridge

    override fun onServiceConnected() {
        super.onServiceConnected()
        accessibilityBridge.attach(this)
        Log.i(TAG, "FridayAccessibilityService connected.")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Screen queries and gestures run on-demand via AccessibilityBridge
    }

    override fun onInterrupt() {
        Log.w(TAG, "FridayAccessibilityService interrupted.")
    }

    override fun onDestroy() {
        accessibilityBridge.detach()
        super.onDestroy()
    }
}
