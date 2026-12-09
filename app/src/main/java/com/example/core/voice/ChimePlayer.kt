package com.example.core.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

private const val TAG = "ChimePlayer"
private const val SAMPLE_RATE = 24_000

@Singleton
class ChimePlayer @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun playWakeChime() {
        hapticTick(30L)
        scope.launch {
            playTones(
                listOf(
                    ToneSegment(freqHz = 587.33, durationMs = 75, gain = 0.24), // D5
                    ToneSegment(freqHz = 880.00, durationMs = 115, gain = 0.28) // A5
                )
            )
        }
    }

    fun playSuccessChime() {
        hapticTick(18L)
        scope.launch {
            playTones(
                listOf(
                    ToneSegment(freqHz = 783.99, durationMs = 65, gain = 0.18), // G5
                    ToneSegment(freqHz = 1046.50, durationMs = 90, gain = 0.20) // C6
                )
            )
        }
    }

    fun playCancelChime() {
        hapticTick(24L)
        scope.launch {
            playTones(
                listOf(
                    ToneSegment(freqHz = 440.00, durationMs = 80, gain = 0.18),
                    ToneSegment(freqHz = 329.63, durationMs = 100, gain = 0.16)
                )
            )
        }
    }

    fun hapticTick(durationMs: Long = 22L) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator?.vibrate(
                VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE)
            )
        } catch (e: Exception) {
            Log.d(TAG, "Haptic unavailable: ${e.message}")
        }
    }

    private data class ToneSegment(
        val freqHz: Double,
        val durationMs: Int,
        val gain: Double
    )

    private fun playTones(segments: List<ToneSegment>) {
        try {
            val totalSamples = segments.sumOf { (SAMPLE_RATE * it.durationMs) / 1000 }
            val pcm = ShortArray(totalSamples)
            var cursor = 0
            for (seg in segments) {
                val count = (SAMPLE_RATE * seg.durationMs) / 1000
                for (i in 0 until count) {
                    val t = i.toDouble() / SAMPLE_RATE
                    val progress = i.toDouble() / count.coerceAtLeast(1)
                    val attack = (progress * 14.0).coerceAtMost(1.0)
                    val decay = exp(-3.4 * progress)
                    val envelope = attack * decay
                    val fundamental = sin(2.0 * PI * seg.freqHz * t)
                    val shimmer = 0.25 * sin(2.0 * PI * seg.freqHz * 2.0 * t)
                    val sample = ((fundamental + shimmer) * envelope * seg.gain * Short.MAX_VALUE)
                        .toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    pcm[cursor++] = sample.toShort()
                }
            }

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            track.write(pcm, 0, pcm.size)
            track.play()
            val totalDurationMs = segments.sumOf { it.durationMs }.toLong() + 60L
            Thread.sleep(totalDurationMs)
            track.stop()
            track.release()
        } catch (e: Exception) {
            Log.w(TAG, "Chime playback skipped: ${e.message}")
        }
    }
}
