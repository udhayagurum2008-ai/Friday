package com.example.domain.command.impl

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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

@Singleton
class SpotifyMusicCommand @Inject constructor(
    @ApplicationContext private val context: Context
) : FridayCommand {

    override val id: String = "play_music"
    override val displayName: String = "Spotify & Music"
    override val category: CommandCategory = CommandCategory.MUSIC
    override val priority: Int = 90

    override val keywords: List<String> = listOf(
        "play", "spotify", "youtube music", "liked songs", "playlist", "album", "artist"
    )

    override val examplePhrases: List<String> = listOf(
        "Play Arijit Singh on Spotify",
        "Play my liked songs",
        "Play album Starboy on Spotify",
        "Play lofi beats on YouTube Music"
    )

    override val toolDescriptor: ToolDescriptor = ToolDescriptor(
        name = "play_music",
        description = "Play a song, artist, album, playlist, or liked songs on Spotify, YouTube Music, or YouTube.",
        parameters = listOf(
            ToolParameterSpec("query", "string", "Song, artist, album, or playlist query"),
            ToolParameterSpec("type", "string", "One of: song, artist, album, playlist, liked", required = false),
            ToolParameterSpec("app", "string", "One of: spotify, youtube_music, youtube", required = false)
        )
    )

    private val playRegex = Regex("^play\\s+(.+)$")

    override fun parse(normalizedInput: String, rawInput: String): CommandMatch? {
        val match = playRegex.find(normalizedInput) ?: return null
        var body = match.groupValues[1].trim()
        if (body.isBlank()) return null

        // Determine target app
        var app = "spotify"
        when {
            body.endsWith(" on youtube music") || body.endsWith(" on yt music") -> {
                app = "youtube_music"
                body = body.removeSuffix(" on youtube music").removeSuffix(" on yt music").trim()
            }
            body.endsWith(" on youtube") || body.endsWith(" on yt") -> {
                app = "youtube"
                body = body.removeSuffix(" on youtube").removeSuffix(" on yt").trim()
            }
            body.endsWith(" on spotify") -> {
                app = "spotify"
                body = body.removeSuffix(" on spotify").trim()
            }
            body.startsWith("spotify ") -> {
                app = "spotify"
                body = body.removePrefix("spotify ").trim()
            }
        }

        // Determine media type
        var type = "song"
        when {
            body.contains("liked songs") || body == "my likes" || body == "liked music" -> {
                type = "liked"
                body = "liked songs"
            }
            body.startsWith("artist ") || body.startsWith("songs by ") -> {
                type = "artist"
                body = body.removePrefix("artist ").removePrefix("songs by ").trim()
            }
            body.startsWith("album ") || body.startsWith("the album ") -> {
                type = "album"
                body = body.removePrefix("album ").removePrefix("the album ").trim()
            }
            body.startsWith("playlist ") || body.startsWith("my playlist ") || body.endsWith(" playlist") -> {
                type = "playlist"
                body = body.removePrefix("playlist ").removePrefix("my playlist ").removeSuffix(" playlist").trim()
            }
            body.startsWith("song ") || body.startsWith("the song ") -> {
                type = "song"
                body = body.removePrefix("song ").removePrefix("the song ").trim()
            }
        }

        val cleanQuery = body.ifBlank { "music" }
        return CommandMatch(
            command = this,
            params = mapOf("query" to cleanQuery, "type" to type, "app" to app),
            confidence = 0.92f,
            summary = "Play $type '$cleanQuery' on $app"
        )
    }

    override suspend fun execute(params: Map<String, String>, userName: String): CommandResult {
        val query = params["query"]?.trim().orEmpty()
        val type = params["type"] ?: "song"
        val app = params["app"] ?: "spotify"

        return when (app) {
            "youtube_music" -> playOnYouTubeMusic(query, userName)
            "youtube" -> playOnYouTube(query, userName)
            else -> playOnSpotify(query, type, userName)
        }
    }

    private fun playOnSpotify(query: String, type: String, userName: String): CommandResult {
        val spotifyPkg = "com.spotify.music"
        val isInstalled = isPackageInstalled(spotifyPkg)

        if (type == "liked") {
            val likedIntent = Intent(Intent.ACTION_VIEW, Uri.parse("spotify:collection:tracks")).apply {
                if (isInstalled) setPackage(spotifyPkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (tryStartActivity(likedIntent)) {
                return CommandResult.Success(
                    spokenResponse = "Playing your liked songs on Spotify, $userName.",
                    commandId = id
                )
            }
        }

        if (isInstalled) {
            val searchIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                setPackage(spotifyPkg)
                putExtra(SearchManager.QUERY, query)
                when (type) {
                    "artist" -> {
                        putExtra(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE)
                        putExtra(MediaStore.EXTRA_MEDIA_ARTIST, query)
                    }
                    "album" -> {
                        putExtra(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Albums.ENTRY_CONTENT_TYPE)
                        putExtra(MediaStore.EXTRA_MEDIA_ALBUM, query)
                    }
                    "playlist" -> {
                        putExtra(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Playlists.ENTRY_CONTENT_TYPE)
                        putExtra(MediaStore.EXTRA_MEDIA_TITLE, query)
                    }
                    else -> {
                        putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                        putExtra(MediaStore.EXTRA_MEDIA_TITLE, query)
                    }
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (tryStartActivity(searchIntent)) {
                return CommandResult.Success(
                    spokenResponse = "Playing $query on Spotify, $userName.",
                    commandId = id
                )
            }

            // Fallback to Spotify deep link URI (no API key needed)
            val fallbackUri = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("spotify:search:${Uri.encode(query)}")
            ).apply {
                setPackage(spotifyPkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (tryStartActivity(fallbackUri)) {
                return CommandResult.Success(
                    spokenResponse = "Searching Spotify for $query, $userName.",
                    commandId = id
                )
            }
        }

        // Web fallback if Spotify app isn't installed
        val webIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://open.spotify.com/search/${Uri.encode(query)}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (tryStartActivity(webIntent)) {
            CommandResult.Success(
                spokenResponse = "Spotify app isn't installed, so I opened $query on Spotify web, $userName.",
                commandId = id
            )
        } else {
            CommandResult.Error("I couldn't launch Spotify on this device.", id)
        }
    }

    private fun playOnYouTubeMusic(query: String, userName: String): CommandResult {
        val pkg = "com.google.android.apps.youtube.music"
        if (isPackageInstalled(pkg)) {
            val intent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                setPackage(pkg)
                putExtra(SearchManager.QUERY, query)
                putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (tryStartActivity(intent)) {
                return CommandResult.Success("Playing $query on YouTube Music, $userName.", commandId = id)
            }
        }
        val web = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://music.youtube.com/search?q=${Uri.encode(query)}")
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        return if (tryStartActivity(web)) {
            CommandResult.Success("Searching YouTube Music for $query, $userName.", commandId = id)
        } else {
            CommandResult.Error("Couldn't open YouTube Music.", id)
        }
    }

    private fun playOnYouTube(query: String, userName: String): CommandResult {
        val pkg = "com.google.android.youtube"
        if (isPackageInstalled(pkg)) {
            val intent = Intent(Intent.ACTION_SEARCH).apply {
                setPackage(pkg)
                putExtra("query", query)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (tryStartActivity(intent)) {
                return CommandResult.Success("Searching YouTube for $query, $userName.", commandId = id)
            }
        }
        val web = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(query)}")
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        return if (tryStartActivity(web)) {
            CommandResult.Success("Opening YouTube search for $query, $userName.", commandId = id)
        } else {
            CommandResult.Error("Couldn't open YouTube.", id)
        }
    }

    private fun isPackageInstalled(pkg: String): Boolean {
        return try {
            context.packageManager.getPackageInfo(pkg, PackageManager.GET_ACTIVITIES)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun tryStartActivity(intent: Intent): Boolean {
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
