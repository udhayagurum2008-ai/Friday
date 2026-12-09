package com.example.domain.command.impl

import com.example.domain.command.CommandCategory
import com.example.domain.command.CommandMatch
import com.example.domain.command.CommandResult
import com.example.domain.command.FridayCommand
import com.example.domain.command.ToolDescriptor
import com.example.domain.command.ToolParameterSpec
import com.example.service.NotificationBridge
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaControlCommand @Inject constructor(
    private val notificationBridge: NotificationBridge
) : FridayCommand {

    override val id: String = "media_control"
    override val displayName: String = "Universal Media Control"
    override val category: CommandCategory = CommandCategory.MUSIC
    override val priority: Int = 95

    override val keywords: List<String> = listOf(
        "pause", "resume", "next song", "skip track", "previous song", "what song is this", "now playing"
    )

    override val examplePhrases: List<String> = listOf(
        "Pause music",
        "Resume playback",
        "Next song",
        "What song is this?"
    )

    override val toolDescriptor: ToolDescriptor = ToolDescriptor(
        name = "media_control",
        description = "Control any active media player (Spotify, YouTube Music, YouTube, podcasts) or inspect the currently playing track.",
        parameters = listOf(
            ToolParameterSpec("action", "string", "One of: play, pause, next, previous, stop, now_playing")
        )
    )

    override fun parse(normalizedInput: String, rawInput: String): CommandMatch? {
        val action = when {
            normalizedInput.contains("what song is") ||
                normalizedInput.contains("what s playing") ||
                normalizedInput.contains("whats playing") ||
                normalizedInput == "now playing" ||
                normalizedInput.contains("which song is") -> "now_playing"

            normalizedInput in setOf("pause", "pause music", "pause song", "pause video", "pause media", "stop music") -> "pause"
            normalizedInput in setOf("resume", "resume music", "resume playback", "continue music", "unpause", "play music") -> "play"
            normalizedInput in setOf("next", "next song", "next track", "skip", "skip song", "skip track") -> "next"
            normalizedInput in setOf("previous", "previous song", "previous track", "last song", "go back a song") -> "previous"
            else -> return null
        }
        return CommandMatch(
            command = this,
            params = mapOf("action" to action),
            confidence = 0.96f,
            summary = "Media $action"
        )
    }

    override suspend fun execute(params: Map<String, String>, userName: String): CommandResult {
        val action = params["action"]?.lowercase()?.trim() ?: "play"

        if (action == "now_playing") {
            val info = notificationBridge.getNowPlaying()
            return if (info != null) {
                val byArtist = if (info.artist.isNotBlank()) " by ${info.artist}" else ""
                val stateWord = if (info.isPlaying) "playing" else "paused"
                CommandResult.Success(
                    spokenResponse = "That's ${info.title}$byArtist — currently $stateWord on ${info.appName}, $userName.",
                    commandId = id
                )
            } else {
                val hint = if (!notificationBridge.isNotificationAccessEnabled()) {
                    " Enable Notification Access in Self-Check so I can read active media metadata."
                } else ""
                CommandResult.Success("Nothing seems to be playing right now, $userName.$hint", commandId = id)
            }
        }

        return notificationBridge.sendMediaAction(action).fold(
            onSuccess = { msg -> CommandResult.Success("$msg", commandId = id) },
            onFailure = { err -> CommandResult.Error(err.localizedMessage ?: "Couldn't control media.", id) }
        )
    }
}
