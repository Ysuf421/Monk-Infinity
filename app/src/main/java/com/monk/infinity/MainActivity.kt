package com.monk.infinity

import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        setContent {
            MonkInfinityScreen(
                onRecognized = { phrase ->
                    val answer = makeOfflineReply(phrase)
                    tts?.speak(answer, TextToSpeech.QUEUE_FLUSH, null, "monk_reply")
                    answer
                }
            )
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale.forLanguageTag("ru-RU"))
            tts?.setSpeechRate(0.94f)
            tts?.setPitch(0.88f)
            if (result == TextToSpeech.LANG_MISSING_DATA) {
                tts?.setLanguage(Locale.getDefault())
            }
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
                "Пока я умею распознавать речь, отвечать голосом и выполнять несколько простых локальных команд. Следующий этап — подключить локальную языковую модель."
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
        super.onDestroy()
    }
}

@Composable
private fun MonkInfinityScreen(onRecognized: (String) -> String) {
    var status by remember { mutableStateOf("СИСТЕМА ГОТОВА") }
    var recognizedText by remember { mutableStateOf("Я слушаю. С чего начнём?") }
    val speechLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            recognizedText = onRecognized(spoken)
            status = "MONK ОТВЕЧАЕТ"
        } else {
            status = "ОЖИДАНИЕ КОМАНДЫ"
        }
    }
    val transition = rememberInfiniteTransition(label = "core")
    val pulse by transition.animateFloat(
        initialValue = 0.88f, targetValue = 1.08f,
        animationSpec = infiniteRepeatable(tween(1800), RepeatMode.Reverse),
        label = "pulse"
    )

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

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Canvas(Modifier.size(270.dp)) {
                    val c = center
                    val radius = size.minDimension * 0.29f * pulse
                    drawCircle(Brush.radialGradient(listOf(Color(0xAA8C55FF), Color(0x3344CFFF), Color.Transparent), c, radius * 1.8f), radius * 1.8f, c)
                    drawCircle(Color(0xFF9A63FF).copy(alpha = 0.75f), radius * 1.15f, c, style = Stroke(width = 2.dp.toPx()))
                    drawCircle(Color(0xFF42D9FF).copy(alpha = 0.8f), radius * 0.91f, c, style = Stroke(width = 3.dp.toPx()))
                    drawCircle(Brush.radialGradient(listOf(Color(0xFFE7D8FF), Color(0xFF8C4DFF), Color(0xFF183D76)), c, radius), radius * 0.72f, c)
                    drawCircle(Color.White.copy(alpha = 0.55f), radius * 0.12f, c - Offset(radius * 0.22f, radius * 0.24f))
                }
                Spacer(Modifier.height(18.dp))
                Text(status, color = Color(0xFF63DFFF), fontSize = 10.sp, letterSpacing = 3.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                Text(recognizedText, color = Color(0xFFE8E3F5), fontSize = 17.sp)
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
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
                    modifier = Modifier.fillMaxWidth().height(58.dp)
                ) {
                    Text("НАЧАТЬ ДИАЛОГ", letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(14.dp))
                Text("VOICE  •  OFFLINE COMMANDS  •  LOCAL TTS", color = Color(0xFF77718D), fontSize = 9.sp, letterSpacing = 1.2.sp)
            }
        }
    }
}
