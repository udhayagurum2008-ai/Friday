package com.example.core.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import com.example.data.local.FridayPreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * 100% On-Device Voice Match Engine.
 * Captures real 16kHz PCM audio via [AudioRecord], extracts a compact acoustic voiceprint
 * (RMS energy, Zero-Crossing Rate, pitch autocorrelation proxy, frame energy variance,
 * and spectral slope), averages 3 enrollment samples, and stores only the numeric signature
 * locally in DataStore—never recording or uploading raw audio.
 */
@Singleton
class VoiceMatchManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesRepository: FridayPreferencesRepository
) {
    private val _isRecordingSample = MutableStateFlow(false)
    val isRecordingSample: StateFlow<Boolean> = _isRecordingSample.asStateFlow()

    private val _enrollmentStep = MutableStateFlow(0)
    val enrollmentStep: StateFlow<Int> = _enrollmentStep.asStateFlow()

    private val _lastVerificationScore = MutableStateFlow<Float?>(null)
    val lastVerificationScore: StateFlow<Float?> = _lastVerificationScore.asStateFlow()

    private val _statusMessage = MutableStateFlow("")
    val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

    private val collectedSamples = mutableListOf<FloatArray>()

    fun resetEnrollmentSession() {
        collectedSamples.clear()
        _enrollmentStep.value = 0
        _statusMessage.value = "Say your wake phrase 3 times to build your local voiceprint."
    }

    suspend fun recordEnrollmentSample(): Result<Int> = withContext(Dispatchers.IO) {
        val pcmResult = capturePcmSnippet(durationMs = 2000L)
        if (pcmResult.isFailure) {
            val err = pcmResult.exceptionOrNull()?.localizedMessage ?: "Audio capture failed"
            _statusMessage.value = err
            return@withContext Result.failure(IllegalStateException(err))
        }

        val samples = pcmResult.getOrThrow()
        val vector = extractVoiceprint(samples)
        if (vector[0] < 0.008f) {
            val msg = "Audio was too quiet — please speak clearly and try that sample again."
            _statusMessage.value = msg
            return@withContext Result.failure(IllegalStateException(msg))
        }

        collectedSamples.add(vector)
        val count = collectedSamples.size
        _enrollmentStep.value = count

        if (count >= 3) {
            val averaged = FloatArray(vector.size) { dim ->
                collectedSamples.map { it[dim] }.average().toFloat()
            }
            val serialized = serializeVector(averaged)
            preferencesRepository.setVoiceProfileSignature(serialized)
            preferencesRepository.setVoiceMatchEnabled(true)
            collectedSamples.clear()
            _statusMessage.value = "Voice Match enrolled! Your voiceprint is stored strictly on-device."
        } else {
            _statusMessage.value = "Sample $count of 3 captured. Speak again for sample ${count + 1}."
        }
        Result.success(count)
    }

    suspend fun verifyLiveVoice(): Result<Float> = withContext(Dispatchers.IO) {
        val settings = preferencesRepository.getCurrentSettings()
        val stored = parseVector(settings.voiceProfileSignature)
            ?: return@withContext Result.failure(IllegalStateException("No voiceprint enrolled yet."))

        val pcmResult = capturePcmSnippet(durationMs = 2000L)
        if (pcmResult.isFailure) {
            return@withContext Result.failure(pcmResult.exceptionOrNull() ?: IllegalStateException("Audio capture failed"))
        }

        val liveVector = extractVoiceprint(pcmResult.getOrThrow())
        val similarity = cosineSimilarity(stored, liveVector)
        _lastVerificationScore.value = similarity
        _statusMessage.value = if (similarity >= 0.78f) {
            "Voice matched (${(similarity * 100).toInt()}% confidence)"
        } else {
            "Low match (${(similarity * 100).toInt()}%) — different speaker or loud background noise"
        }
        Result.success(similarity)
    }

    suspend fun clearVoiceProfile() {
        collectedSamples.clear()
        _enrollmentStep.value = 0
        _lastVerificationScore.value = null
        preferencesRepository.setVoiceProfileSignature("")
        preferencesRepository.setVoiceMatchEnabled(false)
        _statusMessage.value = "Voiceprint deleted from this device."
    }

    @SuppressLint("MissingPermission")
    private fun capturePcmSnippet(durationMs: Long): Result<ShortArray> {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return Result.failure(SecurityException("Microphone permission is required for Voice Match."))
        }

        val sampleRate = 16_000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(3200)

        val totalSamples = ((sampleRate * durationMs) / 1000L).toInt()
        val output = ShortArray(totalSamples)

        var recorder: AudioRecord? = null
        return try {
            _isRecordingSample.value = true
            recorder = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                return Result.failure(IllegalStateException("Could not initialize microphone recorder."))
            }
            recorder.startRecording()
            var offset = 0
            while (offset < totalSamples) {
                val read = recorder.read(output, offset, minOf(1600, totalSamples - offset))
                if (read <= 0) break
                offset += read
            }
            Result.success(output.copyOf(offset))
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            _isRecordingSample.value = false
            runCatching { recorder?.stop() }
            runCatching { recorder?.release() }
        }
    }

    /**
     * Extracts a 5-feature acoustic signature from raw 16kHz PCM speech:
     * [0] Normalized RMS, [1] Zero-Crossing Rate, [2] Pitch Autocorrelation Proxy (85..300Hz),
     * [3] Frame Energy Variance, [4] High-Frequency Delta Energy Ratio.
     */
    internal fun extractVoiceprint(samples: ShortArray): FloatArray {
        if (samples.isEmpty()) return FloatArray(5)
        var sumSq = 0.0
        var zeroCrossings = 0
        var diffEnergy = 0.0

        for (i in samples.indices) {
            val norm = samples[i] / 32768.0
            sumSq += norm * norm
            if (i > 0) {
                if ((samples[i] >= 0) != (samples[i - 1] >= 0)) zeroCrossings++
                val diff = (samples[i] - samples[i - 1]) / 32768.0
                diffEnergy += diff * diff
            }
        }

        val rms = sqrt(sumSq / samples.size).toFloat()
        val zcr = (zeroCrossings.toFloat() / samples.size.toFloat()).coerceIn(0f, 1f)
        val hfRatio = if (sumSq > 1e-6) sqrt(diffEnergy / sumSq).toFloat().coerceIn(0f, 2f) / 2f else 0f

        // Estimate dominant pitch lag between 85Hz (lag 188) and 300Hz (lag 53) at 16kHz
        val centerStart = (samples.size / 4).coerceAtLeast(0)
        val windowLen = minOf(1024, samples.size - centerStart - 200)
        var bestLag = 100
        var bestCorr = -1.0
        if (windowLen > 256) {
            for (lag in 53..188 step 3) {
                var corr = 0.0
                for (i in 0 until windowLen step 2) {
                    corr += (samples[centerStart + i].toDouble() * samples[centerStart + i + lag].toDouble())
                }
                if (corr > bestCorr) {
                    bestCorr = corr
                    bestLag = lag
                }
            }
        }
        val pitchNormalized = ((bestLag - 53f) / (188f - 53f)).coerceIn(0f, 1f)

        // Frame energy variance (cadence)
        val frameSize = 640
        val frameRmsList = mutableListOf<Double>()
        var idx = 0
        while (idx + frameSize <= samples.size) {
            var fSum = 0.0
            for (j in idx until idx + frameSize) {
                val v = samples[j] / 32768.0
                fSum += v * v
            }
            frameRmsList.add(sqrt(fSum / frameSize))
            idx += frameSize
        }
        val meanFrame = frameRmsList.average().takeIf { !it.isNaN() } ?: 0.0
        val variance = if (frameRmsList.isNotEmpty()) {
            sqrt(frameRmsList.map { (it - meanFrame) * (it - meanFrame) }.average()).toFloat()
        } else 0f

        return floatArrayOf(
            rms.coerceIn(0f, 1f),
            zcr,
            pitchNormalized,
            (variance * 4f).coerceIn(0f, 1f),
            hfRatio
        )
    }

    internal fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        if (a.size != b.size || a.isEmpty()) return 0f
        var dot = 0.0
        var magA = 0.0
        var magB = 0.0
        for (i in a.indices) {
            dot += a[i] * b[i]
            magA += a[i] * a[i]
            magB += b[i] * b[i]
        }
        val denom = sqrt(magA) * sqrt(magB)
        if (denom < 1e-6) return 0f
        val cos = (dot / denom).toFloat().coerceIn(0f, 1f)
        // Penalize large pitch-band distance specifically
        val pitchDiff = abs(a[2] - b[2])
        return (cos * (1f - pitchDiff * 0.35f)).coerceIn(0f, 1f)
    }

    private fun serializeVector(v: FloatArray): String =
        v.joinToString(",") { String.format(Locale.US, "%.4f", it) }

    private fun parseVector(raw: String): FloatArray? {
        if (raw.isBlank()) return null
        val parts = raw.split(",").mapNotNull { it.trim().toFloatOrNull() }
        return if (parts.size == 5) parts.toFloatArray() else null
    }
}
