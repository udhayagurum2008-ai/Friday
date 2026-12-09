package com.example.core.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.Uri
import android.util.Log
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.sqrt

private const val TAG = "VoskWakeWordEngine"
private const val VOSK_SAMPLE_RATE = 16_000
private const val MODEL_DIR_NAME = "vosk-model"

@Singleton
class VoskWakeWordEngine @Inject constructor(
    @ApplicationContext private val context: Context
) : WakeWordEngine {

    override val engineName: String = "Vosk Offline"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var listeningJob: Job? = null
    private var model: Model? = null

    private val _isRunning = MutableStateFlow(false)
    override val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _amplitude = MutableStateFlow(0f)
    override val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

    val modelDirectory: File
        get() = File(context.filesDir, MODEL_DIR_NAME)

    override fun isAvailable(): Boolean {
        val dir = resolveModelRoot(modelDirectory) ?: return false
        return File(dir, "am/final.mdl").exists() ||
            File(dir, "conf/model.conf").exists() ||
            File(dir, "final.mdl").exists()
    }

    private fun resolveModelRoot(base: File): File? {
        if (!base.exists() || !base.isDirectory) return null
        if (File(base, "am/final.mdl").exists() || File(base, "conf/model.conf").exists()) {
            return base
        }
        // Handle zip archives that extract into a single nested folder
        val children = base.listFiles()?.filter { it.isDirectory }.orEmpty()
        return children.firstOrNull { child ->
            File(child, "am/final.mdl").exists() || File(child, "conf/model.conf").exists()
        }
    }

    /**
     * Imports a user-selected Vosk model ZIP (e.g. vosk-model-small-en-in-0.4.zip) into local app storage.
     */
    fun importModelZip(uri: Uri): Result<String> = runCatching {
        stop()
        model?.close()
        model = null
        if (modelDirectory.exists()) {
            modelDirectory.deleteRecursively()
        }
        modelDirectory.mkdirs()

        val canonicalBase = modelDirectory.canonicalPath
        context.contentResolver.openInputStream(uri)?.use { raw ->
            ZipInputStream(raw).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val outFile = File(modelDirectory, entry.name)
                    // Zip-slip path traversal protection
                    if (!outFile.canonicalPath.startsWith(canonicalBase + File.separator)) {
                        throw SecurityException("Unsafe archive entry: ${entry.name}")
                    }
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { fos ->
                            zis.copyTo(fos)
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } ?: error("Could not read selected model ZIP")

        val root = resolveModelRoot(modelDirectory)
            ?: error("ZIP does not contain a valid Vosk model (missing am/final.mdl or conf/model.conf)")
        root.absolutePath
    }

    override fun start(
        phrases: List<String>,
        sensitivity: Float,
        onWakeDetected: (matchedPhrase: String, trailingCommand: String?) -> Unit,
        onError: (String) -> Unit
    ) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            onError("Microphone permission required for Vosk wake word")
            return
        }

        val modelRoot = resolveModelRoot(modelDirectory)
        if (modelRoot == null) {
            onError("Vosk model not installed")
            return
        }

        stop()
        _isRunning.value = true

        val normalizedPhrases = phrases
            .map { it.trim().lowercase() }
            .filter { it.isNotBlank() }
            .ifEmpty { listOf("ok friday", "hey friday") }

        listeningJob = scope.launch {
            var recorder: AudioRecord? = null
            var recognizer: Recognizer? = null
            try {
                val loadedModel = model ?: Model(modelRoot.absolutePath).also { model = it }
                val grammarArray = normalizedPhrases + listOf("okay friday", "[unk]")
                val grammarJson = grammarArray.joinToString(
                    prefix = "[",
                    postfix = "]",
                    separator = ","
                ) { "\"${it.replace("\"", "")}\"" }

                recognizer = Recognizer(loadedModel, VOSK_SAMPLE_RATE.toFloat(), grammarJson)

                val minBuffer = AudioRecord.getMinBufferSize(
                    VOSK_SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(4096)

                recorder = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    VOSK_SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuffer * 2
                )

                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    onError("Failed to initialize AudioRecord for Vosk")
                    return@launch
                }

                recorder.startRecording()
                val pcmBuffer = ShortArray(2048)

                while (isActive && _isRunning.value) {
                    val read = recorder.read(pcmBuffer, 0, pcmBuffer.size)
                    if (read <= 0) continue

                    // Compute smooth RMS amplitude for orb animation
                    var sumSquares = 0.0
                    for (i in 0 until read) {
                        val s = pcmBuffer[i].toDouble()
                        sumSquares += s * s
                    }
                    val rms = sqrt(sumSquares / read) / 12_000.0
                    _amplitude.value = rms.toFloat().coerceIn(0f, 1f)

                    val isFinal = recognizer.acceptWaveForm(pcmBuffer, read)
                    val jsonStr = if (isFinal) recognizer.result else recognizer.partialResult
                    val heard = extractVoskText(jsonStr, isFinal)

                    if (heard.isNotBlank()) {
                        val matched = normalizedPhrases.firstOrNull { phrase ->
                            heard.contains(phrase) || heard.contains(phrase.replace("ok ", "okay "))
                        }
                        if (matched != null) {
                            Log.i(TAG, "Vosk wake phrase spotted: '$matched' from '$heard'")
                            _isRunning.value = false
                            _amplitude.value = 0f
                            onWakeDetected(matched, null)
                            break
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Vosk wake loop error", e)
                if (_isRunning.value) {
                    onError(e.localizedMessage ?: "Vosk wake error")
                }
            } finally {
                _isRunning.value = false
                _amplitude.value = 0f
                runCatching { recorder?.stop() }
                runCatching { recorder?.release() }
                runCatching { recognizer?.close() }
            }
        }
    }

    private fun extractVoskText(jsonStr: String?, isFinal: Boolean): String {
        if (jsonStr.isNullOrBlank()) return ""
        return runCatching {
            val obj = JSONObject(jsonStr)
            val key = if (isFinal) "text" else "partial"
            obj.optString(key, "").trim().lowercase()
        }.getOrDefault("")
    }

    override fun stop() {
        _isRunning.value = false
        _amplitude.value = 0f
        listeningJob?.cancel()
        listeningJob = null
    }
}
