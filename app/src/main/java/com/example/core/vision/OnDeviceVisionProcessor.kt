package com.example.core.vision

import android.graphics.Bitmap
import android.util.Log
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "OnDeviceVision"

data class QrScanResult(
    val rawValue: String,
    val displayValue: String,
    val isUrl: Boolean
)

/**
 * On-device ML Kit vision & language processor:
 * - Text Recognition (OCR)
 * - Barcode / QR Scanning
 * - Automatic Language Identification
 * - Offline Translation via ML Kit Translate
 */
@Singleton
class OnDeviceVisionProcessor @Inject constructor() {

    private val textRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private val barcodeScanner by lazy {
        BarcodeScanning.getClient()
    }

    private val languageIdentifier by lazy {
        LanguageIdentification.getClient()
    }

    suspend fun recognizeText(bitmap: Bitmap): Result<String> {
        return runCatching {
            val image = InputImage.fromBitmap(bitmap, 0)
            val result = textRecognizer.process(image).await()
            result.text.trim()
        }
    }

    suspend fun scanQrOrBarcode(bitmap: Bitmap): Result<QrScanResult?> {
        return runCatching {
            val image = InputImage.fromBitmap(bitmap, 0)
            val barcodes = barcodeScanner.process(image).await()
            val first = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() } ?: return@runCatching null
            val raw = first.rawValue.orEmpty().trim()
            val display = first.displayValue?.trim().takeIf { !it.isNullOrBlank() } ?: raw
            val isUrl = raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)
            QrScanResult(rawValue = raw, displayValue = display, isUrl = isUrl)
        }
    }

    suspend fun identifyLanguageCode(text: String): String {
        return runCatching {
            val code = languageIdentifier.identifyLanguage(text).await()
            if (code == "und") TranslateLanguage.ENGLISH else code
        }.getOrDefault(TranslateLanguage.ENGLISH)
    }

    suspend fun translateOnDevice(
        text: String,
        targetLanguageNameOrCode: String
    ): Result<String> {
        val targetCode = resolveTranslateLanguage(targetLanguageNameOrCode)
            ?: return Result.failure(IllegalArgumentException("Unsupported on-device language: $targetLanguageNameOrCode"))

        val detectedSource = identifyLanguageCode(text)
        val sourceCode = TranslateLanguage.fromLanguageTag(detectedSource) ?: TranslateLanguage.ENGLISH

        if (sourceCode == targetCode) {
            return Result.success(text)
        }

        val options = TranslatorOptions.Builder()
            .setSourceLanguage(sourceCode)
            .setTargetLanguage(targetCode)
            .build()
        val translator = Translation.getClient(options)

        return try {
            val conditions = DownloadConditions.Builder().build()
            translator.downloadModelIfNeeded(conditions).await()
            val translated = translator.translate(text).await()
            Result.success(translated.trim())
        } catch (e: Exception) {
            Log.w(TAG, "ML Kit translation failed ($sourceCode -> $targetCode): ${e.localizedMessage}")
            Result.failure(e)
        } finally {
            translator.close()
        }
    }

    fun resolveTranslateLanguage(raw: String): String? {
        val norm = raw.lowercase().trim()
        val mapped = when (norm) {
            "english", "en" -> TranslateLanguage.ENGLISH
            "hindi", "hi" -> TranslateLanguage.HINDI
            "tamil", "ta" -> TranslateLanguage.TAMIL
            "telugu", "te" -> TranslateLanguage.TELUGU
            "kannada", "kn" -> TranslateLanguage.KANNADA
            "bengali", "bn" -> TranslateLanguage.BENGALI
            "marathi", "mr" -> TranslateLanguage.MARATHI
            "gujarati", "gu" -> TranslateLanguage.GUJARATI
            "urdu", "ur" -> TranslateLanguage.URDU
            "spanish", "es" -> TranslateLanguage.SPANISH
            "french", "fr" -> TranslateLanguage.FRENCH
            "german", "de" -> TranslateLanguage.GERMAN
            "italian", "it" -> TranslateLanguage.ITALIAN
            "portuguese", "pt" -> TranslateLanguage.PORTUGUESE
            "russian", "ru" -> TranslateLanguage.RUSSIAN
            "japanese", "ja" -> TranslateLanguage.JAPANESE
            "korean", "ko" -> TranslateLanguage.KOREAN
            "chinese", "mandarin", "zh" -> TranslateLanguage.CHINESE
            "arabic", "ar" -> TranslateLanguage.ARABIC
            else -> TranslateLanguage.fromLanguageTag(norm)
        }
        return mapped
    }
}
