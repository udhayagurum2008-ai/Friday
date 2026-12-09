package com.example.service

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import com.example.R
import com.example.core.voice.FridayRuntimeController
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlin.math.abs

private const val TAG = "FridayOverlayService"

/**
 * Floating draggable glowing Friday orb bubble rendered above other apps via SYSTEM_ALERT_WINDOW.
 * - Single tap: wakes Friday hands-free immediately over the current app (great for Screen Intelligence!).
 * - Drag: reposition smoothly anywhere along screen edges.
 * - Long press: dismisses the floating bubble.
 */
@AndroidEntryPoint
class FridayOverlayService : Service() {

    @Inject
    lateinit var runtimeController: FridayRuntimeController

    private var windowManager: WindowManager? = null
    private var bubbleView: View? = null

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("ClickableViewAccessibility")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (bubbleView != null) return START_STICKY

        val wm = getSystemService(WindowManager::class.java) ?: return START_NOT_STICKY
        windowManager = wm

        val density = resources.displayMetrics.density
        val sizePx = (58 * density).toInt()
        val padPx = (14 * density).toInt()

        val orb = ImageView(this).apply {
            setImageResource(R.drawable.ic_friday_mic)
            setBackgroundResource(R.drawable.bg_friday_bubble)
            setPadding(padPx, padPx, padPx, padPx)
            contentDescription = getString(R.string.cd_orb_activate)
            elevation = 14 * density
        }

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (resources.displayMetrics.widthPixels - sizePx - (16 * density).toInt()).coerceAtLeast(0)
            y = (resources.displayMetrics.heightPixels * 0.45f).toInt()
        }

        var initialX = 0
        var initialY = 0
        var downRawX = 0f
        var downRawY = 0f
        var downTimeMs = 0L
        var moved = false

        orb.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    downRawX = event.rawX
                    downRawY = event.rawY
                    downTimeMs = System.currentTimeMillis()
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) moved = true
                    params.x = initialX + dx
                    params.y = initialY + dy
                    runCatching { wm.updateViewLayout(orb, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val heldMs = System.currentTimeMillis() - downTimeMs
                    if (!moved) {
                        if (heldMs > 750L) {
                            stopSelf()
                        } else {
                            runtimeController.onOrbTapped()
                        }
                    }
                    true
                }
                else -> false
            }
        }

        runCatching {
            wm.addView(orb, params)
            bubbleView = orb
        }.onFailure {
            Log.e(TAG, "Failed adding floating bubble overlay", it)
            stopSelf()
        }

        return START_STICKY
    }

    override fun onDestroy() {
        bubbleView?.let { v ->
            runCatching { windowManager?.removeView(v) }
        }
        bubbleView = null
        super.onDestroy()
    }

    companion object {
        fun start(context: Context): Boolean {
            if (!Settings.canDrawOverlays(context)) return false
            return runCatching {
                context.startService(Intent(context, FridayOverlayService::class.java))
            }.isSuccess
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, FridayOverlayService::class.java))
            }
        }
    }
}
