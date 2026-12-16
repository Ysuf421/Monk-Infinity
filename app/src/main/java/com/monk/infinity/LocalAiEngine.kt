package com.monk.infinity

import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Optional on-device language model.
 * The model weights are deliberately kept outside the APK because they are
 * hundreds of MB and may have separate license/acceptance requirements.
 */
class LocalAiEngine(
    private val cacheDirectory: File
) {
    private var engine: Engine? = null
    private var conversation: Conversation? = null

    val isReady: Boolean
        get() = conversation != null

    suspend fun load(modelFile: File) = withContext(Dispatchers.IO) {
        require(modelFile.exists() && modelFile.length() > 0L) {
            "Файл модели не найден или пуст."
        }
        closeInternal()
        val newEngine = Engine(
            EngineConfig(
                modelPath = modelFile.absolutePath,
                cacheDir = cacheDirectory.absolutePath
            )
        )
        try {
            newEngine.initialize()
            val newConversation = newEngine.createConversation(
                ConversationConfig(
                    systemInstruction = Contents.of(
                        "Ты MONK INFINITY — полезный, спокойный и честный русскоязычный помощник. " +
                            "Отвечай ясно, учитывай контекст диалога, не выдумывай факты и прямо говори о неопределённости. " +
                            "Если пользователь просит выполнить действие на Android, объясняй необходимые разрешения и спрашивай подтверждение."
                    )
                )
            )
            engine = newEngine
            conversation = newConversation
        } catch (error: Throwable) {
            runCatching { newEngine.close() }
            throw error
        }
    }

    suspend fun ask(prompt: String): String = withContext(Dispatchers.IO) {
        val activeConversation = conversation
            ?: throw IllegalStateException("Сначала импортируй совместимую модель MONK.")
        activeConversation.sendMessage(prompt).text
            .ifBlank { "Модель не вернула текстовый ответ. Попробуй переформулировать вопрос." }
    }

    suspend fun close() = withContext(Dispatchers.IO) {
        closeInternal()
    }

    private fun closeInternal() {
        runCatching { conversation?.close() }
        conversation = null
        runCatching { engine?.close() }
        engine = null
    }
}
