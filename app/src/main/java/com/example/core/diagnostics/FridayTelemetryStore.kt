package com.example.core.diagnostics

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class TelemetryEvent(
    val id: Long,
    val timestampLabel: String,
    val category: String,
    val message: String,
    val latencyMs: Long? = null,
    val isError: Boolean = false
)

/**
 * In-memory live telemetry store for Friday's Debug Console.
 * Tracks wake detections, offline parser hits, Gemini tool calls, App Agent steps, and errors
 * strictly in RAM (never sent off-device).
 */
@Singleton
class FridayTelemetryStore @Inject constructor() {

    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)
    private var counter = 0L

    private val _events = MutableStateFlow<List<TelemetryEvent>>(emptyList())
    val events: StateFlow<List<TelemetryEvent>> = _events.asStateFlow()

    fun record(
        category: String,
        message: String,
        latencyMs: Long? = null,
        isError: Boolean = false
    ) {
        val entry = TelemetryEvent(
            id = ++counter,
            timestampLabel = timeFormat.format(Date()),
            category = category.uppercase(),
            message = message,
            latencyMs = latencyMs,
            isError = isError
        )
        _events.update { current ->
            (listOf(entry) + current).take(MAX_EVENTS)
        }
    }

    fun clear() {
        _events.value = emptyList()
    }

    companion object {
        private const val MAX_EVENTS = 80
    }
}
