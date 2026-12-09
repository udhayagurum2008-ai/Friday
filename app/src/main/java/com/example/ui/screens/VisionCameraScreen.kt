package com.example.ui.screens

import android.Manifest
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.core.vision.OnDeviceVisionProcessor
import com.example.ui.theme.DeepCyanContainer
import com.example.ui.theme.DeepGlassSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.MidnightDeck
import com.example.ui.theme.NeuralIndigo
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SilverMist
import com.example.ui.theme.StarlightWhite
import com.example.ui.theme.SubtleOutline
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "VisionCameraScreen"

enum class VisionMode(val label: String) {
    PHOTO("Photo"),
    OCR("Read Text"),
    QR("Scan QR"),
    TRANSLATE("Translate")
}

@Composable
fun VisionCameraScreen(
    initialMode: String,
    initialUseFrontCamera: Boolean,
    initialCountdownSeconds: Int,
    targetLanguage: String,
    visionProcessor: OnDeviceVisionProcessor,
    onSpeakResult: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPerm = granted
    }

    var mode by remember {
        mutableStateOf(
            when (initialMode.lowercase()) {
                "ocr", "read" -> VisionMode.OCR
                "qr", "barcode" -> VisionMode.QR
                "translate" -> VisionMode.TRANSLATE
                else -> VisionMode.PHOTO
            }
        )
    }
    var useFrontCamera by remember { mutableStateOf(initialUseFrontCamera) }
    var isProcessing by remember { mutableStateOf(false) }
    var countdown by remember { mutableIntStateOf(0) }
    var resultText by remember { mutableStateOf("") }
    var detectedUrl by remember { mutableStateOf<String?>(null) }

    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
    }
    val previewView = remember { PreviewView(context) }

    // Bind CameraX whenever permission or camera facing changes
    DisposableEffect(hasCameraPerm, useFrontCamera) {
        if (!hasCameraPerm) return@DisposableEffect onDispose {}
        val providerFuture = ProcessCameraProvider.getInstance(context)
        val executor = ContextCompat.getMainExecutor(context)
        val listener = Runnable {
            runCatching {
                val cameraProvider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val selector = if (useFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture)
            }.onFailure {
                Log.e(TAG, "Failed binding CameraX preview", it)
            }
        }
        providerFuture.addListener(listener, executor)
        onDispose {
            runCatching { providerFuture.get().unbindAll() }
        }
    }

    fun captureAndProcess() {
        if (isProcessing || !hasCameraPerm) return
        isProcessing = true
        detectedUrl = null

        if (mode == VisionMode.PHOTO) {
            val fileName = "FRIDAY_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.jpg"
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Friday")
                }
            }
            val outputOptions = ImageCapture.OutputFileOptions.Builder(
                context.contentResolver,
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                values
            ).build()

            imageCapture.takePicture(
                outputOptions,
                ContextCompat.getMainExecutor(context),
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        isProcessing = false
                        val msg = if (useFrontCamera) "Selfie saved to your gallery." else "Photo saved to your gallery."
                        resultText = msg
                        onSpeakResult(msg)
                    }

                    override fun onError(exception: ImageCaptureException) {
                        isProcessing = false
                        val msg = "Couldn't capture photo: ${exception.localizedMessage}"
                        resultText = msg
                        onSpeakResult(msg)
                    }
                }
            )
            return
        }

        // In-memory capture for ML Kit OCR, QR scan, or Live Translate
        imageCapture.takePicture(
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val bitmap = imageProxyToBitmap(image)
                    image.close()
                    if (bitmap == null) {
                        isProcessing = false
                        resultText = "Couldn't decode camera frame."
                        return
                    }
                    scope.launch {
                        when (mode) {
                            VisionMode.OCR -> {
                                val ocr = visionProcessor.recognizeText(bitmap)
                                val text = ocr.getOrNull().orEmpty()
                                if (text.isBlank()) {
                                    resultText = "No readable text found. Move closer and try again."
                                    onSpeakResult(resultText)
                                } else {
                                    resultText = text
                                    onSpeakResult("Here is what I read: ${text.take(450)}")
                                }
                            }
                            VisionMode.QR -> {
                                val qr = visionProcessor.scanQrOrBarcode(bitmap).getOrNull()
                                if (qr == null) {
                                    resultText = "No QR code or barcode detected. Point steadily at the code."
                                    onSpeakResult(resultText)
                                } else {
                                    resultText = qr.displayValue
                                    if (qr.isUrl) detectedUrl = qr.rawValue
                                    onSpeakResult("Scanned code: ${qr.displayValue.take(200)}")
                                }
                            }
                            VisionMode.TRANSLATE -> {
                                val ocr = visionProcessor.recognizeText(bitmap).getOrNull().orEmpty()
                                if (ocr.isBlank()) {
                                    resultText = "No text found to translate."
                                    onSpeakResult(resultText)
                                } else {
                                    val target = targetLanguage.ifBlank { "english" }
                                    val translated = visionProcessor.translateOnDevice(ocr, target)
                                    translated.onSuccess { out ->
                                        resultText = "Original:\n$ocr\n\nTranslated ($target):\n$out"
                                        onSpeakResult("Translated to $target: ${out.take(400)}")
                                    }.onFailure { err ->
                                        resultText = "Detected text: $ocr\n\nTranslation error: ${err.localizedMessage}"
                                        onSpeakResult("I read the text, but couldn't download the $target language pack right now.")
                                    }
                                }
                            }
                            VisionMode.PHOTO -> Unit
                        }
                        bitmap.recycle()
                        isProcessing = false
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    isProcessing = false
                    resultText = "Capture error: ${exception.localizedMessage}"
                }
            }
        )
    }

    // Auto-run voice-requested countdown photo or instant scan once camera is ready
    LaunchedEffect(hasCameraPerm, initialMode, initialCountdownSeconds) {
        if (!hasCameraPerm) {
            permLauncher.launch(Manifest.permission.CAMERA)
            return@LaunchedEffect
        }
        if (mode == VisionMode.PHOTO && initialCountdownSeconds > 0) {
            delay(700L)
            for (sec in initialCountdownSeconds downTo 1) {
                countdown = sec
                onSpeakResult(sec.toString())
                delay(1000L)
            }
            countdown = 0
            captureAndProcess()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianVoid)
    ) {
        if (hasCameraPerm) {
            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text("Camera Access Needed", style = MaterialTheme.typography.headlineMedium, color = StarlightWhite)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Allow Camera permission for Friday OCR reading, QR scanning, live text translation, and hands-free photos.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SilverMist,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = { permLauncher.launch(Manifest.permission.CAMERA) },
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = ObsidianVoid),
                    modifier = Modifier.testTag("grant_camera_button")
                ) {
                    Text("Allow Camera", fontWeight = FontWeight.Bold)
                }
            }
        }

        // Top HUD bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ObsidianVoid.copy(alpha = 0.72f))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("vision_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back), tint = StarlightWhite)
                }
                Text("FRIDAY VISION", style = MaterialTheme.typography.titleMedium, color = ElectricCyan)
            }
            IconButton(
                onClick = { useFrontCamera = !useFrontCamera },
                modifier = Modifier.testTag("vision_flip_camera_button")
            ) {
                Icon(Icons.Rounded.Cameraswitch, contentDescription = "Switch camera", tint = StarlightWhite)
            }
        }

        // Countdown overlay for hands-free photos/selfies
        if (countdown > 0) {
            Surface(
                color = ObsidianVoid.copy(alpha = 0.65f),
                shape = CircleShape,
                border = BorderStroke(2.dp, ElectricCyan),
                modifier = Modifier
                    .size(110.dp)
                    .align(Alignment.Center)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = countdown.toString(),
                        style = MaterialTheme.typography.displayLarge,
                        color = ElectricCyan
                    )
                }
            }
        }

        // Bottom Controls & Live Result Sheet
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(MidnightDeck.copy(alpha = 0.88f))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (resultText.isNotBlank()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = DeepGlassSurface),
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.55f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = resultText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = StarlightWhite,
                            maxLines = 6
                        )
                        detectedUrl?.let { url ->
                            Button(
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldOk, contentColor = ObsidianVoid),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("Open Link", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Mode selector chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                VisionMode.entries.forEach { m ->
                    FilterChip(
                        selected = mode == m,
                        onClick = {
                            mode = m
                            resultText = ""
                            detectedUrl = null
                        },
                        label = { Text(m.label, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = DeepCyanContainer,
                            selectedLabelColor = ElectricCyan,
                            labelColor = SilverMist
                        ),
                        border = BorderStroke(1.dp, if (mode == m) ElectricCyan else SubtleOutline)
                    )
                }
            }

            // Shutter / Scan action button
            Button(
                onClick = { captureAndProcess() },
                enabled = hasCameraPerm && !isProcessing,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (mode == VisionMode.TRANSLATE) NeuralIndigo else ElectricCyan,
                    contentColor = if (mode == VisionMode.TRANSLATE) Color.White else ObsidianVoid
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("vision_capture_button")
            ) {
                if (isProcessing) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), color = ObsidianVoid, strokeWidth = 2.5.dp)
                } else {
                    val icon = when (mode) {
                        VisionMode.PHOTO -> Icons.Rounded.CameraAlt
                        VisionMode.OCR -> Icons.Rounded.DocumentScanner
                        VisionMode.QR -> Icons.Rounded.QrCodeScanner
                        VisionMode.TRANSLATE -> Icons.Rounded.Translate
                    }
                    val label = when (mode) {
                        VisionMode.PHOTO -> if (useFrontCamera) "Take Selfie" else "Take Photo"
                        VisionMode.OCR -> "Read Text Aloud"
                        VisionMode.QR -> "Scan QR / Barcode"
                        VisionMode.TRANSLATE -> "Scan & Translate"
                    }
                    Icon(icon, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text(label, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun imageProxyToBitmap(image: ImageProxy): Bitmap? {
    val buffer = image.planes.firstOrNull()?.buffer ?: return null
    val bytes = ByteArray(buffer.remaining())
    buffer.get(bytes)
    val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
    val rotation = image.imageInfo.rotationDegrees
    if (rotation == 0) return raw
    val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
    val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
    raw.recycle()
    return rotated
}
