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
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Optional on-device language model with private, local conversation memory. */
class LocalAiEngine(private val privateDirectory: File) {
    private val operationLock = Mutex()
    private val memoryFile = File(privateDirectory, "monk-brain-memory.json")
    private val maxStoredMessages = 24
    @Volatile private var engine: Engine? = null
    @Volatile private var conversation: Conversation? = null
    private var restoreHistoryOnNextPrompt = false
    val isReady: Boolean get() = conversation != null

    suspend fun load(modelFile: File) = withContext(Dispatchers.IO) {
        operationLock.withLock {
            require(modelFile.exists() && modelFile.isFile && modelFile.length() > 0L) { "Файл модели не найден или пуст." }
            closeInternal()
            val candidate = Engine(EngineConfig(modelPath = modelFile.absolutePath, cacheDir = File(privateDirectory, "litert-cache").absolutePath))
            var initialized = false
            try {
                candidate.initialize()
                initialized = true
                val candidateConversation = candidate.createConversation(ConversationConfig(systemInstruction = Contents.of(
                    "Ты MONK INFINITY — полезный, спокойный и честный русскоязычный помощник. Отвечай ясно, не выдумывай факты и прямо говори о неопределённости. Учитывай только переданный контекст переписки и не утверждай, что помнишь сведения, которых в нём нет. Для действий на Android объясняй необходимые разрешения и спрашивай подтверждение."
                )))
                engine = candidate
                conversation = candidateConversation
                restoreHistoryOnNextPrompt = readMemory().length() > 0
            } catch (error: Throwable) {
                if (initialized) runCatching { candidate.close() }
                throw error
            }
        }
    }

    suspend fun ask(prompt: String): String = withContext(Dispatchers.IO) {
        operationLock.withLock {
            val activeConversation = conversation ?: throw IllegalStateException("Сначала импортируй совместимую модель MONK.")
            val normalized = prompt.trim().lowercase()
            if (normalized in listOf("очисти память", "удали память", "забудь историю", "сбрось память")) {
                memoryFile.delete()
                restoreHistoryOnNextPrompt = false
                runCatching { conversation?.close() }
                conversation = engine?.createConversation(ConversationConfig(systemInstruction = Contents.of(
                    "Ты MONK INFINITY — полезный, спокойный и честный русскоязычный помощник. Отвечай ясно, не выдумывай факты и прямо говори о неопределённости. Для действий на Android объясняй необходимые разрешения и спрашивай подтверждение."
                )))
                return@withLock "Локальная память MONK очищена. Контекст текущего диалога также сброшен."
            }
            if (normalized in listOf("что ты помнишь", "что ты помнишь обо мне", "покажи память")) {
                val saved = readMemory()
                return@withLock if (saved.length() == 0) "Пока в локальной памяти нет сохранённых сообщений." else "В локальной памяти сохранены последние ${saved.length()} сообщений диалога. Они хранятся только на этом устройстве."
            }
            val history = readMemory()
            val context = buildString {
                if (restoreHistoryOnNextPrompt && history.length() > 0) {
                    append("Контекст последних сообщений диалога (это история переписки, не проверенные факты о пользователе):\n")
                    for (i in 0 until history.length()) {
                        val item = history.optJSONObject(i) ?: continue
                        append(if (item.optString("role") == "user") "Пользователь: " else "MONK: ")
                        append(item.optString("text"))
                        append('\n')
                    }
                    append("\nНовый запрос пользователя: ")
                }
                append(prompt)
            }
            val answer = activeConversation.sendMessage(context).toString().ifBlank { "Модель не вернула текстовый ответ. Попробуй переформулировать вопрос." }
            restoreHistoryOnNextPrompt = false
            history.put(JSONObject().put("role", "user").put("text", prompt.take(4000)))
            history.put(JSONObject().put("role", "assistant").put("text", answer.take(4000)))
            trimAndSave(history)
            answer
        }
    }

    private fun readMemory(): JSONArray = runCatching { if (!memoryFile.exists()) JSONArray() else JSONArray(memoryFile.readText(Charsets.UTF_8)) }.getOrElse { JSONArray() }

    private fun trimAndSave(history: JSONArray) {
        val trimmed = JSONArray()
        val start = (history.length() - maxStoredMessages).coerceAtLeast(0)
        for (i in start until history.length()) trimmed.put(history.getJSONObject(i))
        runCatching {
            privateDirectory.mkdirs()
            val temp = File(privateDirectory, "monk-brain-memory.tmp")
            temp.writeText(trimmed.toString(), Charsets.UTF_8)
            if (!temp.renameTo(memoryFile)) { memoryFile.writeText(trimmed.toString(), Charsets.UTF_8); temp.delete() }
        }
    }

    suspend fun close() = withContext(Dispatchers.IO) { operationLock.withLock { closeInternal() } }
    private fun closeInternal() {
        val oldConversation = conversation
        val oldEngine = engine
        conversation = null
        engine = null
        runCatching { oldConversation?.close() }
        runCatching { oldEngine?.close() }
    }
}