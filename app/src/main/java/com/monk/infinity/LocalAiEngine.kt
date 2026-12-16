package com.monk.infinity

import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Optional on-device language model.
 * Model weights stay outside the APK because they are large and may have
 * separate license and acceptance requirements.
 */
class LocalAiEngine(
    private val cacheDirectory: File
) {
    private val operationLock = Mutex()

    @Volatile
    private var engine: Engine? = null

    @Volatile
    private var conversation: Conversation? = null

    val isReady: Boolean
        get() = conversation != null

    suspend fun load(modelFile: File) = withContext(Dispatchers.IO) {
        operationLock.withLock {
            require(modelFile.exists() && modelFile.isFile && modelFile.length() > 0L) {
                "Файл модели не найден или пуст."
            }

            closeInternal()

            val candidate = Engine(
                EngineConfig(
                    modelPath = modelFile.absolutePath,
                    cacheDir = cacheDirectory.absolutePath
                )
            )

            // LiteRT-LM requires initialize() to succeed before close() is called.
            var initialized = false
            try {
                candidate.initialize()
                initialized = true

                val candidateConversation = candidate.createConversation(
                    ConversationConfig(
                        systemInstruction = Contents.of(
                            "Ты MONK INFINITY — полезный, спокойный и честный русскоязычный помощник. " +
                                "Отвечай ясно, учитывай контекст диалога, не выдумывай факты и прямо говори о неопределённости. " +
                                "Если пользователь просит выполнить действие на Android, объясняй необходимые разрешения и спрашивай подтверждение."
                        )
                    )
                )

                engine = candidate
                conversation = candidateConversation
            } catch (error: Throwable) {
                if (initialized) {
                    runCatching { candidate.close() }
                }
                throw error
            }
        }
    }

    suspend fun ask(prompt: String): String = withContext(Dispatchers.IO) {
        operationLock.withLock {
            val activeConversation = conversation
                ?: throw IllegalStateException("Сначала импортируй совместимую модель MONK.")

            activeConversation.sendMessage(prompt).toString()
                .ifBlank { "Модель не вернула текстовый ответ. Попробуй переформулировать вопрос." }
        }
    }

    suspend fun close() = withContext(Dispatchers.IO) {
        operationLock.withLock {
            closeInternal()
        }
    }

    private fun closeInternal() {
        val oldConversation = conversation
        val oldEngine = engine
        conversation = null
        engine = null

        runCatching { oldConversation?.close() }
        runCatching { oldEngine?.close() }
    }
}
