package com.example.domain.command.impl

import android.net.Uri
import com.example.core.device.LocationHelper
import com.example.domain.command.CommandCategory
import com.example.domain.command.CommandMatch
import com.example.domain.command.CommandResult
import com.example.domain.command.FridayCommand
import com.example.domain.command.ToolDescriptor
import com.example.domain.command.ToolParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

@Singleton
class WeatherCommand @Inject constructor(
    private val locationHelper: LocationHelper
) : FridayCommand {

    override val id: String = "get_weather"
    override val displayName: String = "Live Weather"
    override val category: CommandCategory = CommandCategory.NAVIGATION
    override val priority: Int = 92

    override val keywords: List<String> = listOf(
        "weather", "temperature", "forecast", "is it raining", "how hot"
    )

    override val examplePhrases: List<String> = listOf(
        "What's the weather?",
        "Weather in Chennai",
        "Temperature in Bengaluru"
    )

    override val toolDescriptor: ToolDescriptor = ToolDescriptor(
        name = "get_weather",
        description = "Fetch real-time weather conditions and temperature for the user's current GPS location or a specified city.",
        parameters = listOf(
            ToolParameterSpec("location", "string", "Optional city name; leave empty for current GPS location", required = false)
        )
    )

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private val cityRegex = Regex("(?:weather|temperature|forecast)\\s+(?:in|for|at)\\s+([a-z\\s]{2,40})$")

    override fun parse(normalizedInput: String, rawInput: String): CommandMatch? {
        val isWeather = normalizedInput.contains("weather") ||
            normalizedInput.contains("temperature") ||
            normalizedInput.contains("forecast") ||
            normalizedInput.contains("is it raining")
        if (!isWeather) return null

        val city = cityRegex.find(normalizedInput)?.groupValues?.get(1)?.trim().orEmpty()
        return CommandMatch(
            command = this,
            params = mapOf("location" to city),
            confidence = 0.94f,
            summary = if (city.isNotBlank()) "Weather in $city" else "Local weather"
        )
    }

    override suspend fun execute(params: Map<String, String>, userName: String): CommandResult {
        val cityQuery = params["location"]?.trim().orEmpty()
        return withContext(Dispatchers.IO) {
            try {
                val (lat, lon, displayPlace) = if (cityQuery.isNotBlank()) {
                    geocodeCity(cityQuery)
                        ?: return@withContext CommandResult.Error("I couldn't find weather data for $cityQuery, $userName.", id)
                } else {
                    if (!locationHelper.hasLocationPermission()) {
                        return@withContext CommandResult.Error(
                            "Grant Location permission in Self-Check for local weather, or ask like \"Weather in Chennai\", $userName.",
                            id
                        )
                    }
                    val loc = locationHelper.getCurrentLocation()
                        ?: return@withContext CommandResult.Error(
                            "Couldn't get a GPS fix right now — try asking \"Weather in <city>\", $userName.",
                            id
                        )
                    val place = locationHelper.reverseGeocode(loc.latitude, loc.longitude) ?: "your area"
                    Triple(loc.latitude, loc.longitude, place)
                }

                val forecastUrl = "https://api.open-meteo.com/v1/forecast" +
                    "?latitude=$lat&longitude=$lon" +
                    "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,wind_speed_10m" +
                    "&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=1"

                val responseStr = fetchJson(forecastUrl)
                    ?: return@withContext CommandResult.Error("Couldn't reach the weather service right now — check your internet connection, $userName.", id)

                val root = JSONObject(responseStr)
                val current = root.getJSONObject("current")
                val temp = current.getDouble("temperature_2m").roundToInt()
                val feelsLike = current.getDouble("apparent_temperature").roundToInt()
                val humidity = current.getInt("relative_humidity_2m")
                val code = current.getInt("weather_code")
                val condition = wmoCodeToCondition(code)

                val daily = root.optJSONObject("daily")
                val high = daily?.optJSONArray("temperature_2m_max")?.optDouble(0)?.roundToInt()
                val low = daily?.optJSONArray("temperature_2m_min")?.optDouble(0)?.roundToInt()
                val rangeNote = if (high != null && low != null) " Today's high is $high° and low is $low°." else ""

                CommandResult.Success(
                    spokenResponse = "It's $temp°C and $condition in $displayPlace, feeling like $feelsLike° with $humidity% humidity.$rangeNote",
                    commandId = id
                )
            } catch (e: Exception) {
                CommandResult.Error("Couldn't fetch weather right now: ${e.localizedMessage ?: "network error"}", id)
            }
        }
    }

    private fun geocodeCity(city: String): Triple<Double, Double, String>? {
        val url = "https://geocoding-api.open-meteo.com/v1/search?name=${Uri.encode(city)}&count=1&language=en&format=json"
        val jsonStr = fetchJson(url) ?: return null
        val results = JSONObject(jsonStr).optJSONArray("results") ?: return null
        if (results.length() == 0) return null
        val first = results.getJSONObject(0)
        val lat = first.getDouble("latitude")
        val lon = first.getDouble("longitude")
        val name = first.optString("name", city)
        return Triple(lat, lon, name)
    }

    private fun fetchJson(url: String): String? {
        val req = Request.Builder().url(url).get().build()
        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()
            }
        }.getOrNull()
    }

    private fun wmoCodeToCondition(code: Int): String = when (code) {
        0 -> "clear sky"
        1, 2 -> "partly cloudy"
        3 -> "overcast"
        45, 48 -> "foggy"
        51, 53, 55 -> "light drizzle"
        61, 63, 65 -> "rainy"
        71, 73, 75 -> "snowy"
        80, 81, 82 -> "rain showers"
        95, 96, 99 -> "thunderstorms"
        else -> "mild conditions"
    }
}
