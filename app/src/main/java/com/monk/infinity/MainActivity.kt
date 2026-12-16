package com.monk.infinity

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.os.StatFs
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.io.File
import kotlin.math.cos
import kotlin.math.sin

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var selectedVoicePreset: String = "MONK ORIGINAL"
    private var selectedSystemVoiceName: String = ""
    private val availableRussianVoices = mutableStateListOf<String>()
    private val localAi by lazy { LocalAiEngine(filesDir) }

    private fun applySystemVoice(name: String) {
        if (name.isBlank()) {
            selectedSystemVoiceName = ""
            getSharedPreferences("monk_voice", Context.MODE_PRIVATE)
                .edit().remove("system_voice").apply()
            tts?.setLanguage(Locale.forLanguageTag("ru-RU"))
            applyVoicePreset(selectedVoicePreset)
            return
        }
        val voice = tts?.voices?.firstOrNull { it.name == name } ?: return
        val result = tts?.setVoice(voice)
        if (result == TextToSpeech.SUCCESS) {
            selectedSystemVoiceName = name
            getSharedPreferences("monk_voice", Context.MODE_PRIVATE)
                .edit().putString("system_voice", name).apply()
            applyVoicePreset(selectedVoicePreset)
        }
    }

    private fun applyVoicePreset(preset: String) {
        // Keep natural pitch and conversational speed; avoid robotic effects.
        selectedVoicePreset = "MONK NATURAL"
        getSharedPreferences("monk_voice", Context.MODE_PRIVATE)
            .edit().putString("preset", "MONK NATURAL").apply()
        tts?.setPitch(1.0f)
        tts?.setSpeechRate(0.96f)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val voicePrefs = getSharedPreferences("monk_voice", Context.MODE_PRIVATE)
        selectedVoicePreset = voicePrefs.getString("preset", "MONK NATURAL") ?: "MONK NATURAL"
        selectedSystemVoiceName = voicePrefs.getString("system_voice", "") ?: ""
        tts = TextToSpeech(this, this)
        setContent {
            MonkInfinityScreen(
                onRecognized = { phrase ->
                    val answer = if (localAi.isReady) {
                        runCatching { localAi.ask(phrase) }.getOrElse {
                            "Локальная модель сообщила об ошибке: ${it.localizedMessage ?: "неизвестная ошибка"}"
                        }
                    } else {
                        makeOfflineReply(phrase)
                    }
                    speakLongText(answer, "monk_reply")
                    answer
                },
                onLoadModel = { uri, onResult -> importAndLoadModel(uri, onResult) },
                onAnalyzePhoto = { uri, onResult ->
                    analyzePhoto(uri, onResult)
                },
                onSpeak = { text ->
                    speakLongText(text, "monk_vision_reply")
                },
                onLiveDescription = { labels ->
                    lifecycleScope.launch {
                        val spoken = if (localAi.isReady) {
                            runCatching {
                                localAi.ask("Ты анализируешь живой видеопоток. Сейчас локальный детектор камеры распознал только следующие признаки: $labels. Скажи одну короткую естественную фразу по-русски, начиная со слов «Я вижу». Не добавляй предметы и детали, которых нет в списке, и не утверждай, что понимаешь всю сцену.")
                            }.getOrElse { "Я вижу: $labels." }
                        } else {
                            "Я вижу: $labels."
                        }
                        speakLongText(spoken, "monk_live_vision")
                    }
                },
                onDiagnostics = { getDeviceDiagnostics() },
                selectedVoicePreset = selectedVoicePreset,
                onSelectVoicePreset = { preset -> applyVoicePreset(preset) },
                availableRussianVoices = availableRussianVoices,
                selectedSystemVoiceName = selectedSystemVoiceName,
                onSelectSystemVoice = { name -> applySystemVoice(name) }
            )
        }
    }

    private fun importAndLoadModel(uri: Uri, onResult: (String) -> Unit) {
        lifecycleScope.launch {
            try {
                val modelFile = withContext(Dispatchers.IO) {
                    val destination = java.io.File(filesDir, "monk-local-model.litertlm")
                    contentResolver.openInputStream(uri)?.use { input ->
                        destination.outputStream().use { output -> input.copyTo(output) }
                    } ?: throw IllegalStateException("Не удалось прочитать выбранный файл.")
                    destination
                }
                localAi.load(modelFile)
                onResult("МОДЕЛЬ MONK ПОДКЛЮЧЕНА. Теперь ответы генерируются локально на устройстве.")
            } catch (error: Exception) {
                onResult("Не удалось загрузить модель: ${error.localizedMessage ?: "проверь формат и совместимость файла"}")
            }
        }
    }

    private fun analyzePhoto(uri: Uri, onResult: (String) -> Unit) {
        try {
            // CameraX stores captures as file:// URIs; gallery images use content:// URIs.
            val image = if (uri.scheme == "file") {
                val bitmap = BitmapFactory.decodeFile(uri.path)
                    ?: throw IllegalArgumentException("Не удалось декодировать фотографию")
                InputImage.fromBitmap(bitmap, 0)
            } else {
                InputImage.fromFilePath(this, uri)
            }
            val labeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

            labeler.process(image)
                .addOnSuccessListener { labels ->
                    recognizer.process(image)
                        .addOnSuccessListener { recognized ->
                            val objects = labels
                                .sortedByDescending { it.confidence }
                                .take(20)
                                .joinToString(", ") {
                                    "${it.text} (${(it.confidence * 100).toInt()}%)"
                                }
                            val visibleText = recognized.text
                                .trim()
                                .take(10000)

                            val answer = buildString {
                                append("Результат анализа фотографии.\n\n")
                                if (objects.isNotBlank()) {
                                    append("Что удалось распознать: ")
                                    append(objects)
                                    append(".\n\n")
                                } else {
                                    append("Объекты уверенно не распознаны. Попробуй фото чётче и ближе.\n\n")
                                }
                                if (visibleText.isNotBlank()) {
                                    append("Текст на изображении:\n")
                                    append(visibleText)
                                    append("\n\n")
                                } else {
                                    append("Читаемый текст на фотографии не найден.\n\n")
                                }
                                append("Распознавание объектов сейчас использует базовую модель ML Kit с более чем 400 общими категориями. Это не полный анализ сцены: модель может пропускать мелкие предметы и ошибаться. Текущий OCR-модуль распознаёт латинский шрифт; распознавание кириллицы и полноценное визуальное понимание подключим отдельными моделями MONK VISION.")
                            }
                            labeler.close()
                            recognizer.close()
                            onResult(answer)
                        }
                        .addOnFailureListener { error ->
                            labeler.close()
                            recognizer.close()
                            onResult("Не удалось прочитать текст на фото: ${error.localizedMessage ?: "неизвестная ошибка"}")
                        }
                }
                .addOnFailureListener { error ->
                    labeler.close()
                    recognizer.close()
                    onResult("Не удалось распознать объекты: ${error.localizedMessage ?: "неизвестная ошибка"}")
                }
        } catch (error: Exception) {
            onResult("Не удалось открыть фотографию: ${error.localizedMessage ?: "проверь формат файла"}")
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale.forLanguageTag("ru-RU"))
            if (result == TextToSpeech.LANG_MISSING_DATA) {
                tts?.setLanguage(Locale.getDefault())
            }
            applyVoicePreset(selectedVoicePreset)
            val russianVoices = tts?.voices.orEmpty()
                .filter { it.locale.language == "ru" }
                .sortedBy { it.name }
            availableRussianVoices.clear()
            availableRussianVoices.addAll(russianVoices.sortedByDescending { it.quality }.map { it.name })
            if (selectedSystemVoiceName.isNotBlank()) {
                applySystemVoice(selectedSystemVoiceName)
            } else {
                // Automatically select the highest-quality Russian voice installed on the device.
                val bestVoice = russianVoices.maxByOrNull { it.quality }
                if (bestVoice != null) {
                    tts?.setVoice(bestVoice)
                    selectedSystemVoiceName = bestVoice.name
                    getSharedPreferences("monk_voice", Context.MODE_PRIVATE)
                        .edit().putString("system_voice", bestVoice.name).apply()
                }
            }
        }
    }

    // Android TTS has a per-utterance input limit. Split long vision results
    // without truncating the on-screen text, then queue every part in order.
    private fun speakLongText(text: String, utterancePrefix: String) {
        val maxLength = (TextToSpeech.getMaxSpeechInputLength() - 100).coerceAtLeast(500)
        val chunks = mutableListOf<String>()
        var remaining = text.trim()
        while (remaining.isNotEmpty()) {
            if (remaining.length <= maxLength) {
                chunks += remaining
                break
            }
            var cut = remaining.lastIndexOf(' ', maxLength)
            if (cut < maxLength / 2) cut = maxLength
            chunks += remaining.substring(0, cut).trim()
            remaining = remaining.substring(cut).trim()
        }
        chunks.forEachIndexed { index, chunk ->
            val queueMode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            tts?.speak(chunk, queueMode, null, "${utterancePrefix}_$index")
        }
    }

    private fun getDeviceDiagnostics(): String {
        val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memory = ActivityManager.MemoryInfo().also { activityManager.getMemoryInfo(it) }
        val storage = StatFs(filesDir.absolutePath)
        val freeStorageMb = storage.availableBytes / (1024L * 1024L)
        val totalStorageMb = storage.totalBytes / (1024L * 1024L)
        val totalRamMb = memory.totalMem / (1024L * 1024L)
        val freeRamMb = memory.availMem / (1024L * 1024L)
        return buildString {
            append("ДИАГНОСТИКА УСТРОЙСТВА\n\n")
            append("Модель: ${Build.MANUFACTURER} ${Build.MODEL}\n")
            append("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n")
            append("Архитектура: ${Build.SUPPORTED_ABIS.joinToString()}\n")
            append("ОЗУ: ${totalRamMb} МБ всего, ${freeRamMb} МБ свободно\n")
            append("Хранилище приложения: ${freeStorageMb} МБ свободно из ${totalStorageMb} МБ\n")
            append("\nЭти данные помогут выбрать размер локальной языковой модели. Это оценка доступной памяти сейчас; Android может менять её во время работы.")
        }
    }

    private fun makeOfflineReply(input: String): String {
        val text = input.lowercase(Locale("ru", "RU"))
        return when {
            "привет" in text || "здравствуй" in text ->
                "Привет. Я Монк. Рад тебя слышать."
            "как дела" in text ->
                "Всё работает штатно. Готов помочь."
            "который час" in text || "сколько времени" in text ->
                "Сейчас ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())}."
            "какое число" in text || "какая дата" in text ->
                "Сегодня ${SimpleDateFormat("d MMMM yyyy", Locale("ru")).format(Date())}."
            "помощь" in text || "что ты умеешь" in text ->
                "Пока я умею распознавать речь, анализировать на фото базовые объекты и текст, отвечать голосом и выполнять несколько простых локальных команд. Следующий этап — подключить локальную языковую и мультимодальную модели."
            "открой настройки" in text ->
                "Команда получена. Управление приложениями добавим после настройки безопасных разрешений."
            "пока" in text || "до свидания" in text ->
                "До связи. Я буду готов, когда ты вернёшься."
            else ->
                "Я услышал: $input. Пока мой автономный режим ограничен простыми командами. Полноценную локальную модель подключим следующим этапом."
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        lifecycleScope.launch { localAi.close() }
        super.onDestroy()
    }
}

@Composable
private fun MonkInfinityScreen(
    onRecognized: suspend (String) -> String,
    onLoadModel: (Uri, (String) -> Unit) -> Unit,
    onAnalyzePhoto: (Uri, (String) -> Unit) -> Unit,
    onSpeak: (String) -> Unit,
    onLiveDescription: (String) -> Unit,
    onDiagnostics: () -> String,
    selectedVoicePreset: String,
    onSelectVoicePreset: (String) -> Unit,
    availableRussianVoices: List<String>,
    selectedSystemVoiceName: String,
    onSelectSystemVoice: (String) -> Unit
) {
    val context = LocalContext.current
    var status by remember { mutableStateOf("СИСТЕМА ГОТОВА") }
    var showCamera by remember { mutableStateOf(false) }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showCamera = true
        } else {
            status = "ДОСТУП К КАМЕРЕ НЕ РАЗРЕШЁН"
        }
    }
    var recognizedText by remember { mutableStateOf("Я слушаю. С чего начнём?") }
    var isAnalyzing by remember { mutableStateOf(false) }
    var promptText by remember { mutableStateOf("") }
    var voiceMenuExpanded by remember { mutableStateOf(false) }
    var systemVoiceMenuExpanded by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    val speechLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            coroutineScope.launch {
                status = "MONK ДУМАЕТ…"
                recognizedText = onRecognized(spoken)
                status = "MONK ОТВЕЧАЕТ"
            }
        } else {
            status = "ОЖИДАНИЕ КОМАНДЫ"
        }
    }
    val modelLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            status = "ИМПОРТ И ЗАПУСК ЛОКАЛЬНОЙ МОДЕЛИ…"
            onLoadModel(uri) { message ->
                recognizedText = message
                status = if (message.startsWith("МОДЕЛЬ MONK ПОДКЛЮЧЕНА")) "ЛОКАЛЬНЫЙ ИИ ГОТОВ" else "ОШИБКА ЗАГРУЗКИ МОДЕЛИ"
            }
        }
    }
    val photoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            isAnalyzing = true
            status = "MONK VISION АНАЛИЗИРУЕТ ФОТО"
            onAnalyzePhoto(uri) { answer ->
                recognizedText = answer
                status = "АНАЛИЗ ЗАВЕРШЁН"
                isAnalyzing = false
                onSpeak(answer)
            }
        }
    }

    val transition = rememberInfiniteTransition(label = "core")
    val pulse by transition.animateFloat(
        initialValue = 0.88f, targetValue = 1.08f,
        animationSpec = infiniteRepeatable(tween(1800), RepeatMode.Reverse),
        label = "pulse"
    )
    val orbitAngle by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(14000)),
        label = "orbit"
    )
    val shimmer by transition.animateFloat(
        initialValue = 0.25f, targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(2200), RepeatMode.Reverse),
        label = "shimmer"
    )

    if (showCamera) {
        CameraVisionScreen(
            onClose = { showCamera = false },
            onLiveDescription = onLiveDescription,
            onPhotoCaptured = { uri ->
                showCamera = false
                isAnalyzing = true
                status = "MONK VISION АНАЛИЗИРУЕТ ФОТО"
                onAnalyzePhoto(uri) { answer ->
                    recognizedText = answer
                    status = "АНАЛИЗ ЗАВЕРШЁН"
                    isAnalyzing = false
                    onSpeak(answer)
                }
            }
        )
        return
    }

    Box(
        modifier = Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFF090713), Color(0xFF100B20), Color(0xFF05060C)))
        )
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 34.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("MONK", color = Color(0xFFEDE7FF), fontSize = 14.sp, letterSpacing = 7.sp, fontWeight = FontWeight.Bold)
                Text("INFINITY", color = Color(0xFF9B83FF), fontSize = 11.sp, letterSpacing = 5.sp)
            }

            Column(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Canvas(Modifier.size(230.dp)) {
                    val c = center
                    val radius = size.minDimension * 0.29f * pulse
                    val orbitRadius = radius * 1.48f
                    drawCircle(
                        Brush.radialGradient(
                            listOf(Color(0xBB8C55FF), Color(0x5544CFFF), Color.Transparent),
                            c, radius * 2.15f
                        ), radius * 2.15f, c
                    )
                    drawCircle(Color(0xFF9A63FF).copy(alpha = 0.18f), orbitRadius, c, style = Stroke(width = 1.dp.toPx()))
                    drawCircle(Color(0xFF42D9FF).copy(alpha = 0.14f), orbitRadius * 0.78f, c, style = Stroke(width = 1.dp.toPx()))
                    drawArc(
                        color = Color(0xFFB18AFF).copy(alpha = 0.75f),
                        startAngle = orbitAngle, sweepAngle = 92f, useCenter = false,
                        topLeft = androidx.compose.ui.geometry.Offset(c.x - orbitRadius, c.y - orbitRadius),
                        size = androidx.compose.ui.geometry.Size(orbitRadius * 2f, orbitRadius * 2f),
                        style = Stroke(width = 2.4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                    )
                    drawArc(
                        color = Color(0xFF48DFFF).copy(alpha = 0.7f),
                        startAngle = -orbitAngle * 1.35f, sweepAngle = 58f, useCenter = false,
                        topLeft = androidx.compose.ui.geometry.Offset(c.x - orbitRadius * 0.78f, c.y - orbitRadius * 0.78f),
                        size = androidx.compose.ui.geometry.Size(orbitRadius * 1.56f, orbitRadius * 1.56f),
                        style = Stroke(width = 1.8.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                    )
                    for (i in 0 until 12) {
                        val angle = Math.toRadians((orbitAngle + i * 30f).toDouble())
                        val distance = orbitRadius * if (i % 3 == 0) 1f else 0.78f
                        val x = c.x + cos(angle).toFloat() * distance
                        val y = c.y + sin(angle).toFloat() * distance
                        val dot = if (i % 3 == 0) 3.2.dp.toPx() else 1.5.dp.toPx()
                        drawCircle(
                            if (i % 3 == 0) Color(0xFF70E8FF).copy(alpha = shimmer)
                            else Color(0xFFC5A8FF).copy(alpha = 0.55f),
                            dot, androidx.compose.ui.geometry.Offset(x, y)
                        )
                    }
                    drawCircle(Color(0xFF9A63FF).copy(alpha = 0.75f), radius * 1.15f, c, style = Stroke(width = 2.dp.toPx()))
                    drawCircle(Color(0xFF42D9FF).copy(alpha = 0.8f), radius * 0.91f, c, style = Stroke(width = 3.dp.toPx()))
                    drawCircle(Brush.radialGradient(listOf(Color(0xFFF4E9FF), Color(0xFF9B5BFF), Color(0xFF183D76)), c, radius), radius * 0.72f, c)
                    drawCircle(Color.White.copy(alpha = 0.35f * shimmer), radius * 0.22f, androidx.compose.ui.geometry.Offset(c.x - radius * 0.2f, c.y - radius * 0.24f))
                }
                Spacer(Modifier.height(18.dp))
                Text(status, color = Color(0xFF63DFFF), fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 70.dp, max = 190.dp),
                    color = Color(0x55221A38),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Text(
                        recognizedText,
                        modifier = Modifier.padding(14.dp).verticalScroll(rememberScrollState()),
                        color = Color(0xFFE8E3F5),
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { voiceMenuExpanded = true },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(22.dp)
                    ) {
                        Text("ГОЛОС: $selectedVoicePreset", letterSpacing = 1.sp)
                    }
                    DropdownMenu(
                        expanded = voiceMenuExpanded,
                        onDismissRequest = { voiceMenuExpanded = false }
                    ) {
                        listOf("MONK NATURAL").forEach { preset ->
                            DropdownMenuItem(
                                text = { Text(preset) },
                                onClick = {
                                    onSelectVoicePreset(preset)
                                    voiceMenuExpanded = false
                                    status = "ВЫБРАН $preset"
                                }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { systemVoiceMenuExpanded = true },
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        shape = RoundedCornerShape(22.dp)
                    ) {
                        Text(
                            if (selectedSystemVoiceName.isBlank()) "СИСТЕМНЫЙ ГОЛОС: АВТО" else "ГОЛОС: ${selectedSystemVoiceName.take(28)}",
                            letterSpacing = 0.7.sp
                        )
                    }
                    DropdownMenu(
                        expanded = systemVoiceMenuExpanded,
                        onDismissRequest = { systemVoiceMenuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Автоматический голос Android") },
                            onClick = {
                                onSelectSystemVoice("")
                                systemVoiceMenuExpanded = false
                                status = "АВТОМАТИЧЕСКИЙ ГОЛОС"
                            }
                        )
                        availableRussianVoices.forEach { voiceName ->
                            DropdownMenuItem(
                                text = { Text(voiceName) },
                                onClick = {
                                    onSelectSystemVoice(voiceName)
                                    systemVoiceMenuExpanded = false
                                    status = "ВЫБРАН СИСТЕМНЫЙ ГОЛОС"
                                }
                            )
                        }
                    }
                }
                if (availableRussianVoices.isEmpty()) {
                    Text("MONK выбирает самый качественный установленный русский голос. Для более живого звучания установи нейроголос в настройках Android → Преобразование текста в речь.", color = Color(0xFFAAA1C2), fontSize = 10.sp)
                }
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = { onSpeak("Привет. Я MONK. Рад тебя слышать. Чем могу помочь?") },
                    modifier = Modifier.fillMaxWidth().height(42.dp),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text("ПРОСЛУШАТЬ ВЫБРАННЫЙ ГОЛОС", letterSpacing = 0.8.sp)
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        status = "СЛУШАЮ..."
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                            putExtra(RecognizerIntent.EXTRA_PROMPT, "Говорите с MONK")
                        }
                        runCatching { speechLauncher.launch(intent) }
                            .onFailure { status = "ГОЛОСОВОЙ ВВОД НЕДОСТУПЕН" }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7042C9)),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth().height(54.dp)
                ) {
                    Text("НАЧАТЬ ДИАЛОГ", letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { cameraPermissionLauncher.launch(android.Manifest.permission.CAMERA) },
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    Text("ОТКРЫТЬ КАМЕРУ", letterSpacing = 1.3.sp)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Для локального ИИ выбери совместимый файл .litertlm (модель загружается отдельно от APK).",
                    color = Color(0xFFAAA1C2),
                    fontSize = 10.sp,
                    lineHeight = 14.sp
                )
                OutlinedButton(
                    onClick = { modelLauncher.launch(arrayOf("*/*")) },
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    Text("ИМПОРТИРОВАТЬ МОДЕЛЬ ИИ", letterSpacing = 1.sp)
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = promptText,
                    onValueChange = { promptText = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Напиши вопрос MONK…", color = Color(0xFF89839B)) },
                    singleLine = false,
                    maxLines = 3,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFF8C63E8),
                        unfocusedBorderColor = Color(0xFF51466B),
                        cursorColor = Color(0xFF9B83FF)
                    )
                )
                Button(
                    onClick = {
                        val question = promptText.trim()
                        if (question.isNotEmpty()) {
                            promptText = ""
                            coroutineScope.launch {
                                status = "MONK ДУМАЕТ…"
                                recognizedText = onRecognized(question)
                                status = "MONK ОТВЕЧАЕТ"
                            }
                        }
                    },
                    enabled = promptText.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF453078))
                ) { Text("ОТПРАВИТЬ ВОПРОС") }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { photoLauncher.launch("image/*") },
                    enabled = !isAnalyzing,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth().height(54.dp)
                ) {
                    Text(if (isAnalyzing) "АНАЛИЗИРУЮ ФОТО..." else "АНАЛИЗИРОВАТЬ ФОТО", letterSpacing = 1.3.sp)
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = {
                    recognizedText = onDiagnostics()
                    status = "ДИАГНОСТИКА ГОТОВА"
                }) {
                    Text("ДАННЫЕ УСТРОЙСТВА", color = Color(0xFF9D8BCE), letterSpacing = 1.sp)
                }
                Spacer(Modifier.height(12.dp))
                Text("VOICE  •  PHOTO VISION  •  LOCAL TTS", color = Color(0xFF77718D), fontSize = 9.sp, letterSpacing = 1.1.sp)
            }
        }
    }
}
