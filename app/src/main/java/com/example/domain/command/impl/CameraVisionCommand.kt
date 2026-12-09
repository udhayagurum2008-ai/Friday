package com.example.domain.command.impl

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import com.example.domain.command.CommandCategory
import com.example.domain.command.CommandMatch
import com.example.domain.command.CommandResult
import com.example.domain.command.FridayCommand
import com.example.domain.command.ToolDescriptor
import com.example.domain.command.ToolParameterSpec
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Launches Friday's live CameraX + ML Kit Vision viewfinder for hands-free photos/selfies
 * with voice countdown, OCR text reading, QR/barcode scanning, live camera translation,
 * or standard Android video recording.
 */
@Singleton
class CameraVisionCommand @Inject constructor(
    @ApplicationContext private val context: Context
) : FridayCommand {

    override val id: String = "camera_vision"
    override val displayName: String = "Camera, OCR & QR Vision"
    override val category: CommandCategory = CommandCategory.SCREEN_CONTROL
    override val priority: Int = 90

    override val keywords: List<String> = listOf(
        "take a photo", "take photo", "take a selfie", "selfie", "record video",
        "scan qr", "qr code", "read this text", "camera translate", "translate from camera"
    )

    override val examplePhrases: List<String> = listOf(
        "Take a selfie",
        "Take a photo in 3 seconds",
        "Record a video",
        "Scan QR code",
        "Read this text",
        "Live translate from camera to English"
    )

    override val toolDescriptor: ToolDescriptor = ToolDescriptor(
        name = "camera_vision",
        description = "Take a photo or selfie with countdown, record video, scan a QR/barcode, read printed text aloud with camera OCR, or translate text using the camera.",
        parameters = listOf(
            ToolParameterSpec("mode", "string", "One of: photo, video, ocr, qr, translate"),
            ToolParameterSpec("camera", "string", "front or back (for photo mode)", required = false),
            ToolParameterSpec("countdown", "integer", "Countdown seconds before photo (e.g., 3)", required = false),
            ToolParameterSpec("language", "string", "Target language for camera translation (default english)", required = false)
        )
    )

    override fun parse(normalizedInput: String, rawInput: String): CommandMatch? {
        if (normalizedInput.contains("record video") || normalizedInput.contains("record a video") || normalizedInput.contains("shoot video")) {
            return CommandMatch(this, mapOf("mode" to "video"), 0.93f, "Record video")
        }

        if (normalizedInput.contains("scan qr") || normalizedInput.contains("scan a qr") || normalizedInput.contains("qr code") || normalizedInput.contains("scan barcode")) {
            return CommandMatch(this, mapOf("mode" to "qr"), 0.94f, "Scan QR code")
        }

        if (normalizedInput.contains("read this text") || normalizedInput.contains("read text from camera") || normalizedInput.contains("scan text") || normalizedInput == "ocr") {
            return CommandMatch(this, mapOf("mode" to "ocr"), 0.93f, "Camera OCR read aloud")
        }

        if (normalizedInput.contains("translate from camera") || normalizedInput.contains("live translate") || normalizedInput.contains("camera translate")) {
            val lang = Regex("(?:to|into)\\s+([a-z]+)").find(normalizedInput)?.groupValues?.get(1) ?: "english"
            return CommandMatch(this, mapOf("mode" to "translate", "language" to lang), 0.93f, "Camera translate -> $lang")
        }

        if (normalizedInput.contains("selfie") || normalizedInput.contains("take a photo") || normalizedInput.contains("take photo") || normalizedInput.contains("take picture") || normalizedInput.contains("take a picture")) {
            val camera = if (normalizedInput.contains("selfie") || normalizedInput.contains("front")) "front" else "back"
            val countdown = Regex("(\\d+)\\s*sec").find(normalizedInput)?.groupValues?.get(1) ?: "3"
            return CommandMatch(
                this,
                mapOf("mode" to "photo", "camera" to camera, "countdown" to countdown),
                0.93f,
                "Take $camera photo (${countdown}s)"
            )
        }

        return null
    }

    override suspend fun execute(params: Map<String, String>, userName: String): CommandResult {
        val mode = params["mode"]?.lowercase()?.trim() ?: "photo"
        val camera = params["camera"]?.lowercase()?.trim() ?: "back"
        val countdown = params["countdown"]?.toIntOrNull()?.coerceIn(0, 10) ?: 3
        val lang = params["language"]?.trim()?.ifBlank { "english" } ?: "english"

        if (mode == "video") {
            val started = runCatching {
                context.startActivity(
                    Intent(MediaStore.ACTION_VIDEO_CAPTURE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }.isSuccess
            return if (started) {
                CommandResult.Success("Opening video camera, $userName.", commandId = id)
            } else {
                CommandResult.Error("Couldn't launch video recorder on this device.", id)
            }
        }

        val route = "vision_camera?mode=${Uri.encode(mode)}&front=${camera == "front"}&countdown=$countdown&lang=${Uri.encode(lang)}"
        val spoken = when (mode) {
            "ocr" -> "Opening Friday Vision to read text aloud."
            "qr" -> "Opening QR and barcode scanner."
            "translate" -> "Opening live camera translator for $lang."
            else -> if (camera == "front") "Opening selfie camera with a $countdown second countdown." else "Opening camera with a $countdown second countdown."
        }
        return CommandResult.Success(
            spokenResponse = spoken,
            commandId = id,
            navigateToRoute = route
        )
    }
}
