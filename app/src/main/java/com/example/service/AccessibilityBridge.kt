package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityNodeInfo
import com.example.domain.command.FuzzyMatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.lang.ref.WeakReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.math.min

private const val TAG = "AccessibilityBridge"

/**
 * Singleton bridge between [FridayAccessibilityService] and Friday's screen-control commands.
 * Provides full accessibility tree reading, fuzzy tap-by-text, directional gesture scrolling,
 * Android global actions (back/home/recents/notifications/screenshot/lock), and API 30+ screenshots.
 */
@Singleton
class AccessibilityBridge @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private var serviceRef: WeakReference<AccessibilityService>? = null

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    fun attach(service: AccessibilityService) {
        serviceRef = WeakReference(service)
        _isConnected.value = true
    }

    fun detach() {
        serviceRef = null
        _isConnected.value = false
    }

    fun isAccessibilityEnabled(): Boolean {
        if (_isConnected.value && serviceRef?.get() != null) return true
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        return enabled.contains(context.packageName) && enabled.contains("FridayAccessibilityService")
    }

    fun readScreenText(maxChars: Int = 3500): Result<String> {
        val service = serviceRef?.get()
            ?: return Result.failure(IllegalStateException("Friday Screen Control Accessibility Service is not enabled."))
        val root = service.rootInActiveWindow
            ?: return Result.failure(IllegalStateException("No active screen content is available right now."))

        val lines = LinkedHashSet<String>()
        collectTextNodes(root, lines, depth = 0)
        if (lines.isEmpty()) {
            return Result.failure(IllegalStateException("I couldn't find any readable text on this screen."))
        }
        val combined = lines.joinToString("\n")
        return Result.success(
            if (combined.length > maxChars) combined.take(maxChars) + "…" else combined
        )
    }

    /**
     * Structured summary of active app package, clickable buttons, and editable inputs for App Agent mode.
     */
    fun getInteractiveScreenSnapshot(maxChars: Int = 3200): Result<String> {
        val service = serviceRef?.get()
            ?: return Result.failure(IllegalStateException("Friday Screen Control Accessibility Service is not enabled."))
        val root = service.rootInActiveWindow
            ?: return Result.failure(IllegalStateException("No active app window detected."))

        val pkg = root.packageName?.toString().orEmpty()
        val entries = LinkedHashSet<String>()
        collectInteractiveNodes(root, entries, depth = 0)
        if (entries.isEmpty()) {
            return readScreenText(maxChars)
        }
        val body = "App: $pkg\n" + entries.joinToString("\n")
        return Result.success(if (body.length > maxChars) body.take(maxChars) + "…" else body)
    }

    /**
     * Types text into the currently focused editable field (or first visible editable field) via Accessibility.
     */
    fun typeTextIntoEditableNode(text: String): Result<String> {
        val service = serviceRef?.get()
            ?: return Result.failure(IllegalStateException("Friday Screen Control Accessibility Service is not enabled."))
        val root = service.rootInActiveWindow
            ?: return Result.failure(IllegalStateException("No active window found to type into."))

        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        val target = if (focused != null && focused.isEditable) focused else findFirstEditableNode(root, 0)
            ?: return Result.failure(IllegalStateException("No text input field is currently visible on this screen."))

        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val ok = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        return if (ok) Result.success("Typed \"$text\".")
        else Result.failure(IllegalStateException("Android blocked typing into that field."))
    }

    fun tapByText(query: String): Result<String> {
        val service = serviceRef?.get()
            ?: return Result.failure(IllegalStateException("Friday Screen Control Accessibility Service is not enabled."))
        val root = service.rootInActiveWindow
            ?: return Result.failure(IllegalStateException("No active window found to tap."))

        val targetNorm = FuzzyMatcher.normalize(query)
        if (targetNorm.isBlank()) {
            return Result.failure(IllegalArgumentException("Tell me which button or text to tap."))
        }

        val candidates = mutableListOf<Pair<AccessibilityNodeInfo, Float>>()
        collectTapCandidates(root, targetNorm, candidates, depth = 0)

        val best = candidates.maxByOrNull { it.second }
            ?: return Result.failure(IllegalStateException("I couldn't find \"$query\" on the screen."))

        val node = best.first
        val label = (node.text?.toString() ?: node.contentDescription?.toString() ?: query).trim()

        // Try direct ACTION_CLICK on node or its nearest clickable parent
        var clickable: AccessibilityNodeInfo? = node
        while (clickable != null && !clickable.isClickable) {
            clickable = clickable.parent
        }
        if (clickable != null && clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return Result.success("Tapped $label.")
        }

        // Fallback: dispatch a precise touch gesture at the center of the node's screen bounds
        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (!rect.isEmpty) {
            val cx = rect.exactCenterX().coerceAtLeast(1f)
            val cy = rect.exactCenterY().coerceAtLeast(1f)
            val path = Path().apply { moveTo(cx, cy) }
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0L, 60L))
                .build()
            val dispatched = service.dispatchGesture(gesture, null, null)
            if (dispatched) {
                return Result.success("Tapped $label.")
            }
        }

        return Result.failure(IllegalStateException("Found \"$label\", but Android blocked tapping it."))
    }

    fun scroll(direction: String): Result<String> {
        val service = serviceRef?.get()
            ?: return Result.failure(IllegalStateException("Friday Screen Control Accessibility Service is not enabled."))

        val dm = context.resources.displayMetrics
        val w = dm.widthPixels.toFloat().coerceAtLeast(400f)
        val h = dm.heightPixels.toFloat().coerceAtLeast(800f)

        val path = Path()
        val label: String
        when (direction.lowercase().trim()) {
            "down" -> {
                path.moveTo(w * 0.5f, h * 0.72f)
                path.lineTo(w * 0.5f, h * 0.28f)
                label = "Scrolled down."
            }
            "up" -> {
                path.moveTo(w * 0.5f, h * 0.28f)
                path.lineTo(w * 0.5f, h * 0.72f)
                label = "Scrolled up."
            }
            "left" -> {
                path.moveTo(w * 0.80f, h * 0.5f)
                path.lineTo(w * 0.20f, h * 0.5f)
                label = "Swiped left."
            }
            "right" -> {
                path.moveTo(w * 0.20f, h * 0.5f)
                path.lineTo(w * 0.80f, h * 0.5f)
                label = "Swiped right."
            }
            else -> {
                path.moveTo(w * 0.5f, h * 0.72f)
                path.lineTo(w * 0.5f, h * 0.28f)
                label = "Scrolled down."
            }
        }

        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 280L))
            .build()
        val ok = service.dispatchGesture(gesture, null, null)
        return if (ok) Result.success(label)
        else Result.failure(IllegalStateException("Couldn't perform scroll gesture right now."))
    }

    fun performGlobal(action: String): Result<String> {
        val service = serviceRef?.get()
            ?: return Result.failure(IllegalStateException("Friday Screen Control Accessibility Service is not enabled."))

        val (globalCode, successText) = when (action.lowercase().trim()) {
            "back" -> AccessibilityService.GLOBAL_ACTION_BACK to "Went back."
            "home", "close_app" -> AccessibilityService.GLOBAL_ACTION_HOME to if (action == "close_app") "Closed the current app." else "Going home."
            "recents" -> AccessibilityService.GLOBAL_ACTION_RECENTS to "Opened recent apps."
            "notifications" -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS to "Opened notifications."
            "quick_settings" -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS to "Opened Quick Settings."
            "screenshot" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT to "Screenshot captured."
                } else {
                    return Result.failure(IllegalStateException("Taking screenshots requires Android 9 or higher."))
                }
            }
            "lock" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN to "Locking screen."
                } else {
                    return Result.failure(IllegalStateException("Locking the screen requires Android 9 or higher."))
                }
            }
            else -> return Result.failure(IllegalArgumentException("Unknown global action: $action"))
        }

        val ok = service.performGlobalAction(globalCode)
        return if (ok) Result.success(successText)
        else Result.failure(IllegalStateException("Android declined that action right now."))
    }

    suspend fun captureScreenshotBitmap(): Result<Bitmap> {
        val service = serviceRef?.get()
            ?: return Result.failure(IllegalStateException("Friday Screen Control Accessibility Service is not enabled."))

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return Result.failure(IllegalStateException("Live screenshot vision requires Android 11 or higher."))
        }

        return suspendCancellableCoroutine { cont ->
            try {
                service.takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    context.mainExecutor,
                    object : AccessibilityService.TakeScreenshotCallback {
                        override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                            try {
                                val hwBitmap = Bitmap.wrapHardwareBuffer(
                                    screenshot.hardwareBuffer,
                                    screenshot.colorSpace
                                )
                                screenshot.hardwareBuffer.close()
                                if (hwBitmap == null) {
                                    if (cont.isActive) {
                                        cont.resume(Result.failure(IllegalStateException("Screenshot buffer was empty.")))
                                    }
                                    return
                                }
                                val swBitmap = hwBitmap.copy(Bitmap.Config.ARGB_8888, false)
                                hwBitmap.recycle()
                                val scaled = downscaleForVision(swBitmap, maxDimension = 1280)
                                if (scaled !== swBitmap) swBitmap.recycle()
                                if (cont.isActive) cont.resume(Result.success(scaled))
                            } catch (e: Exception) {
                                Log.e(TAG, "Failed converting screenshot bitmap", e)
                                if (cont.isActive) cont.resume(Result.failure(e))
                            }
                        }

                        override fun onFailure(errorCode: Int) {
                            Log.w(TAG, "takeScreenshot failed with errorCode=$errorCode")
                            if (cont.isActive) {
                                cont.resume(Result.failure(IllegalStateException("Screenshot capture failed (code $errorCode).")))
                            }
                        }
                    }
                )
            } catch (e: Exception) {
                if (cont.isActive) cont.resume(Result.failure(e))
            }
        }
    }

    private fun downscaleForVision(source: Bitmap, maxDimension: Int): Bitmap {
        val maxSide = maxOf(source.width, source.height)
        if (maxSide <= maxDimension) return source
        val scale = maxDimension.toFloat() / maxSide.toFloat()
        val targetW = (source.width * scale).toInt().coerceAtLeast(1)
        val targetH = (source.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, targetW, targetH, true)
    }

    private fun collectTextNodes(node: AccessibilityNodeInfo, out: MutableSet<String>, depth: Int) {
        if (depth > 28 || out.size > 160) return
        if (!node.isVisibleToUser) return

        val text = node.text?.toString()?.trim().orEmpty()
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        if (text.isNotBlank()) out.add(text)
        else if (desc.isNotBlank()) out.add(desc)

        val count = min(node.childCount, 60)
        for (i in 0 until count) {
            val child = node.getChild(i) ?: continue
            collectTextNodes(child, out, depth + 1)
        }
    }

    private fun collectTapCandidates(
        node: AccessibilityNodeInfo,
        targetNorm: String,
        out: MutableList<Pair<AccessibilityNodeInfo, Float>>,
        depth: Int
    ) {
        if (depth > 28) return
        if (!node.isVisibleToUser) return

        val label = listOfNotNull(
            node.text?.toString()?.trim()?.takeIf { it.isNotBlank() },
            node.contentDescription?.toString()?.trim()?.takeIf { it.isNotBlank() }
        ).firstOrNull().orEmpty()

        if (label.isNotBlank()) {
            val normLabel = FuzzyMatcher.normalize(label)
            val score = when {
                normLabel == targetNorm -> 1.0f
                normLabel.contains(targetNorm) -> 0.88f
                targetNorm.contains(normLabel) && normLabel.length >= 3 -> 0.80f
                else -> FuzzyMatcher.similarity(targetNorm, normLabel)
            }
            if (score >= 0.62f) {
                val clickBoost = if (node.isClickable) 0.06f else 0f
                out.add(node to (score + clickBoost))
            }
        }

        val count = min(node.childCount, 60)
        for (i in 0 until count) {
            val child = node.getChild(i) ?: continue
            collectTapCandidates(child, targetNorm, out, depth + 1)
        }
    }

    private fun collectInteractiveNodes(node: AccessibilityNodeInfo, out: MutableSet<String>, depth: Int) {
        if (depth > 24 || out.size > 90) return
        if (!node.isVisibleToUser) return

        val label = listOfNotNull(
            node.text?.toString()?.trim()?.takeIf { it.isNotBlank() },
            node.contentDescription?.toString()?.trim()?.takeIf { it.isNotBlank() },
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) node.hintText?.toString()?.trim()?.takeIf { it.isNotBlank() } else null
        ).firstOrNull().orEmpty()

        if (label.isNotBlank()) {
            val tag = when {
                node.isEditable -> "[INPUT]"
                node.isClickable -> "[BUTTON]"
                else -> "[TEXT]"
            }
            out.add("$tag $label")
        }

        val count = min(node.childCount, 50)
        for (i in 0 until count) {
            val child = node.getChild(i) ?: continue
            collectInteractiveNodes(child, out, depth + 1)
        }
    }

    private fun findFirstEditableNode(node: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
        if (depth > 24 || !node.isVisibleToUser) return null
        if (node.isEditable) return node
        val count = min(node.childCount, 50)
        for (i in 0 until count) {
            val child = node.getChild(i) ?: continue
            findFirstEditableNode(child, depth + 1)?.let { return it }
        }
        return null
    }
}
