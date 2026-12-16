package com.monk.infinity

import android.net.Uri
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

@Composable
fun CameraVisionScreen(
    onClose: () -> Unit,
    onPhotoCaptured: (Uri) -> Unit,
    onLiveDescription: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
    }
    val imageAnalysis = remember {
        ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setImageQueueDepth(1)
            .build()
    }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val labeler = remember { ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS) }
    val isAnalyzingFrame = remember { AtomicBoolean(false) }
    val lastAnalysisAt = remember { AtomicLong(0L) }
    val lastSpokenAt = remember { AtomicLong(0L) }
    val lastSpokenSummary = remember { AtomicReference("") }
    var cameraMessage by remember { mutableStateOf("ЗАПУСК MONK VISION…") }
    var liveLabels by remember { mutableStateOf("Наведи камеру на объект — MONK будет распознавать его в реальном времени.") }
    var isCapturing by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val executor = ContextCompat.getMainExecutor(context)
        imageAnalysis.setAnalyzer(analysisExecutor) { proxy ->
            val now = System.currentTimeMillis()
            if (now - lastAnalysisAt.get() < 850L || !isAnalyzingFrame.compareAndSet(false, true)) {
                proxy.close()
            } else {
                val mediaImage = proxy.image
                if (mediaImage == null) {
                    isAnalyzingFrame.set(false)
                    proxy.close()
                } else {
                    lastAnalysisAt.set(now)
                    val input = InputImage.fromMediaImage(mediaImage, proxy.imageInfo.rotationDegrees)
                    labeler.process(input)
                        .addOnSuccessListener(executor) { labels ->
                            val summary = labels
                                .sortedByDescending { it.confidence }
                                .take(6)
                                .joinToString("  •  ") { "${it.text} ${(it.confidence * 100).toInt()}%" }
                            liveLabels = if (summary.isBlank()) "Объекты пока не распознаны — измени угол или освещение." else summary
                            val previous = lastSpokenSummary.get()
                            val speechTime = System.currentTimeMillis()
                            if (summary.isNotBlank() && summary != previous &&
                                speechTime - lastSpokenAt.get() >= 5000L &&
                                lastSpokenSummary.compareAndSet(previous, summary)
                            ) {
                                lastSpokenAt.set(speechTime)
                                onLiveDescription(summary)
                            }
                        }
                        .addOnFailureListener(executor) { error ->
                            liveLabels = "Ошибка анализа кадра: ${error.localizedMessage ?: "повтори попытку"}"
                        }
                        .addOnCompleteListener(executor) {
                            isAnalyzingFrame.set(false)
                            proxy.close()
                        }
                }
            }
        }
        cameraProviderFuture.addListener({
            try {
                val cameraProvider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageCapture,
                    imageAnalysis
                )
                cameraMessage = "LIVE VISION • КАДРЫ НЕ СОХРАНЯЮТСЯ • АНАЛИЗ ~0,85 СЕК"
            } catch (error: Exception) {
                cameraMessage = "КАМЕРА НЕДОСТУПНА: ${error.localizedMessage ?: "ошибка запуска"}"
            }
        }, executor)
        onDispose {
            runCatching { cameraProviderFuture.get().unbindAll() }
            imageAnalysis.clearAnalyzer()
            analysisExecutor.shutdown()
            labeler.close()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
        Column(
            modifier = Modifier.fillMaxSize().padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onClose,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xCC171323))
                ) { Text("ЗАКРЫТЬ") }
                Text("MONK VISION", color = Color.White, fontSize = 13.sp, letterSpacing = 2.sp)
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    color = Color(0xDD100C1E),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text("LIVE VISION • БЕЗ ФОТО", color = Color(0xFF62DFFF), fontSize = 10.sp, letterSpacing = 1.5.sp)
                        Spacer(Modifier.height(7.dp))
                        Text(liveLabels, color = Color.White, fontSize = 14.sp, lineHeight = 20.sp)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(cameraMessage, color = Color.White, fontSize = 10.sp, letterSpacing = 1.sp)
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = {
                        if (isCapturing) return@Button
                        isCapturing = true
                        cameraMessage = "СНИМАЮ ФОТО…"
                        val photoFile = File(context.cacheDir, "monk_vision_${System.currentTimeMillis()}.jpg")
                        val output = ImageCapture.OutputFileOptions.Builder(photoFile).build()
                        imageCapture.takePicture(
                            output,
                            ContextCompat.getMainExecutor(context),
                            object : ImageCapture.OnImageSavedCallback {
                                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                    isCapturing = false
                                    onPhotoCaptured(Uri.fromFile(photoFile))
                                }
                                override fun onError(exception: ImageCaptureException) {
                                    isCapturing = false
                                    cameraMessage = "ОШИБКА СЪЁМКИ: ${exception.localizedMessage ?: "повтори попытку"}"
                                }
                            }
                        )
                    },
                    enabled = !isCapturing,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7042C9)),
                    modifier = Modifier.size(82.dp)
                ) { Text(if (isCapturing) "…" else "СНЯТЬ", fontSize = 12.sp) }
            }
        }
    }
}
