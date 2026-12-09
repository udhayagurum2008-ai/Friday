package com.example.domain.command.impl

import android.content.Context
import android.media.AudioManager
import com.example.domain.command.CommandCategory
import com.example.domain.command.CommandMatch
import com.example.domain.command.CommandResult
import com.example.domain.command.FridayCommand
import com.example.domain.command.ToolDescriptor
import com.example.domain.command.ToolParameterSpec
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

@Singleton
class VolumeCommand @Inject constructor(
    @ApplicationContext private val context: Context
) : FridayCommand {

    override val id: String = "set_volume"
    override val displayName: String = "Volume Control"
    override val category: CommandCategory = CommandCategory.DEVICE
    override val priority: Int = 94

    override val keywords: List<String> = listOf(
        "volume", "louder", "quieter", "mute", "unmute", "max volume", "half volume"
    )

    override val examplePhrases: List<String> = listOf(
        "Set volume to 60%",
        "Volume up",
        "Mute media",
        "Set alarm volume to 80%"
    )

    override val toolDescriptor: ToolDescriptor = ToolDescriptor(
        name = "set_volume",
        description = "Adjust media, ring, alarm, or call volume by percentage, step up/down, or mute/unmute.",
        parameters = listOf(
            ToolParameterSpec("stream", "string", "media, ring, alarm, or call", required = false),
            ToolParameterSpec("level", "string", "0-100 percentage, or up, down, mute, unmute, max, half")
        )
    )

    private val numberRegex = Regex("(\\d{1,3})\\s*%?")

    override fun parse(normalizedInput: String, rawInput: String): CommandMatch? {
        val isVolumeIntent = normalizedInput.contains("volume") ||
            normalizedInput.contains("louder") ||
            normalizedInput.contains("quieter") ||
            normalizedInput == "mute" ||
            normalizedInput == "unmute" ||
            normalizedInput.startsWith("mute ") ||
            normalizedInput.startsWith("unmute ")

        if (!isVolumeIntent) return null

        val stream = when {
            normalizedInput.contains("alarm") -> "alarm"
            normalizedInput.contains("ring") || normalizedInput.contains("ringer") -> "ring"
            normalizedInput.contains("call") || normalizedInput.contains("voice") -> "call"
            else -> "media"
        }

        val numMatch = numberRegex.find(normalizedInput)
        val level = when {
            normalizedInput.contains("unmute") -> "unmute"
            normalizedInput.contains("mute") || normalizedInput.contains("silent") -> "mute"
            normalizedInput.contains("max") || normalizedInput.contains("full") -> "100"
            normalizedInput.contains("half") || normalizedInput.contains("medium") -> "50"
            numMatch != null -> numMatch.groupValues[1].toInt().coerceIn(0, 100).toString()
            normalizedInput.contains("up") || normalizedInput.contains("increase") ||
                normalizedInput.contains("raise") || normalizedInput.contains("louder") ||
                normalizedInput.contains("higher") -> "up"
            normalizedInput.contains("down") || normalizedInput.contains("decrease") ||
                normalizedInput.contains("lower") || normalizedInput.contains("quieter") ||
                normalizedInput.contains("softer") -> "down"
            else -> return null
        }

        return CommandMatch(
            command = this,
            params = mapOf("stream" to stream, "level" to level),
            confidence = 0.95f,
            summary = "Set $stream volume to $level"
        )
    }

    override suspend fun execute(params: Map<String, String>, userName: String): CommandResult {
        val am = context.getSystemService(AudioManager::class.java)
            ?: return CommandResult.Error("Audio manager is unavailable.", id)

        val streamName = params["stream"] ?: "media"
        val streamType = when (streamName) {
            "alarm" -> AudioManager.STREAM_ALARM
            "ring" -> AudioManager.STREAM_RING
            "call" -> AudioManager.STREAM_VOICE_CALL
            else -> AudioManager.STREAM_MUSIC
        }

        val levelStr = params["level"] ?: "up"
        val maxVol = am.getStreamMaxVolume(streamType).coerceAtLeast(1)
        val currentVol = am.getStreamVolume(streamType)
        val step = (maxVol * 0.15f).roundToInt().coerceAtLeast(1)

        return try {
            when (levelStr) {
                "mute" -> {
                    am.setStreamVolume(streamType, 0, AudioManager.FLAG_SHOW_UI)
                    CommandResult.Success("Muted $streamName volume, $userName.", commandId = id)
                }
                "unmute" -> {
                    val restored = if (currentVol == 0) (maxVol * 0.5f).roundToInt().coerceAtLeast(1) else currentVol
                    am.setStreamVolume(streamType, restored, AudioManager.FLAG_SHOW_UI)
                    val pct = ((restored.toFloat() / maxVol) * 100).roundToInt()
                    CommandResult.Success("Unmuted $streamName volume to $pct percent, $userName.", commandId = id)
                }
                "up" -> {
                    val next = (currentVol + step).coerceAtMost(maxVol)
                    am.setStreamVolume(streamType, next, AudioManager.FLAG_SHOW_UI)
                    val pct = ((next.toFloat() / maxVol) * 100).roundToInt()
                    CommandResult.Success("${streamName.replaceFirstChar { it.uppercase() }} volume is now at $pct percent.", commandId = id)
                }
                "down" -> {
                    val next = (currentVol - step).coerceAtLeast(0)
                    am.setStreamVolume(streamType, next, AudioManager.FLAG_SHOW_UI)
                    val pct = ((next.toFloat() / maxVol) * 100).roundToInt()
                    CommandResult.Success("${streamName.replaceFirstChar { it.uppercase() }} volume lowered to $pct percent.", commandId = id)
                }
                else -> {
                    val pct = levelStr.toIntOrNull()?.coerceIn(0, 100)
                        ?: return CommandResult.Error("I didn't catch the volume percentage, $userName.", id)
                    val target = ((pct / 100f) * maxVol).roundToInt().coerceIn(0, maxVol)
                    am.setStreamVolume(streamType, target, AudioManager.FLAG_SHOW_UI)
                    CommandResult.Success("Set $streamName volume to $pct percent, $userName.", commandId = id)
                }
            }
        } catch (e: SecurityException) {
            CommandResult.Error("Do Not Disturb is blocking ring volume changes on this device.", id)
        } catch (e: Exception) {
            CommandResult.Error("Couldn't change volume: ${e.localizedMessage}", id)
        }
    }
}
