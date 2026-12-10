package com.example.ai

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.nehuatl.llamacpp.LlamaAndroid
import java.io.File
import java.util.Locale

@Immutable
data class LocalModelOption(
    val id: String,
    val displayName: String,
    val filePath: String,
    val sizeBytes: Long,
    val isReady: Boolean = sizeBytes > 0L
)

@Immutable
data class OfflineModelConfig(
    val selectedModelId: String = "",
    val temperature: Float = 0.3f,
    val contextLength: Int = 2048,
    val threads: Int = 4,
    val maxTokens: Int = 512,
    val speechRate: Float = 1.0f
)

class OfflineAiEngine(private val context: Context) {

    private val modelsDir: File by lazy {
        File(context.filesDir, "models").apply { mkdirs() }
    }

    private val engineLock = Mutex()
    private var llama: LlamaAndroid? = null
    private var loadedContextId: Int? = null
    private var loadedFilePath: String? = null
    private var loadedContextLength: Int = 0
    private var loadedThreads: Int = 0

    @Volatile
    private var activeTokenSink: ((String) -> Unit)? = null

    fun listAvailableModels(): List<LocalModelOption> {
        return modelsDir.listFiles().orEmpty()
            .filter { it.isFile && isGgufFileName(it.name) && it.length() > 4L }
            .sortedBy { it.name.lowercase(Locale.US) }
            .map { file ->
                LocalModelOption(
                    id = "file:${file.name}",
                    displayName = file.name,
                    filePath = file.absolutePath,
                    sizeBytes = file.length(),
                    isReady = hasGgufMagic(file)
                )
            }
    }

    suspend fun importModelFromUri(uri: Uri): Result<LocalModelOption> = withContext(Dispatchers.IO) {
        runCatching {
            val rawName = resolveDisplayName(uri) ?: "model-${System.currentTimeMillis()}.gguf"
            val sanitized = rawName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val finalName = if (isGgufFileName(sanitized)) sanitized else "$sanitized.gguf"
            val target = File(modelsDir, finalName)

            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                } ?: error("Unable to open the selected file.")

                if (!hasGgufMagic(target)) {
                    target.delete()
                    error("Selected file is not a valid GGUF model.")
                }

                LocalModelOption(
                    id = "file:${target.name}",
                    displayName = target.name,
                    filePath = target.absolutePath,
                    sizeBytes = target.length(),
                    isReady = true
                )
            } catch (e: Throwable) {
                if (target.exists()) target.delete()
                throw e
            }
        }
    }

    suspend fun deleteImportedModel(modelId: String) = engineLock.withLock {
        val fileName = modelId.removePrefix("file:")
        val target = File(modelsDir, fileName)
        if (target.absolutePath == loadedFilePath) {
            releaseLoadedContextLocked()
        }
        if (target.exists() && target.parentFile == modelsDir) {
            target.delete()
        }
    }

    fun isModelLoaded(modelId: String): Boolean {
        if (loadedContextId == null || loadedFilePath == null) return false
        val fileName = modelId.removePrefix("file:")
        return loadedFilePath == File(modelsDir, fileName).absolutePath
    }

    fun streamReply(
        prompt: String,
        history: List<ChatMessageEntity>,
        config: OfflineModelConfig
    ): Flow<String> = callbackFlow {
        val modelFile = resolveModelFile(config.selectedModelId)
            ?: throw IllegalStateException("No local GGUF model is selected. Import a .gguf file first.")

        val engine = getOrCreateLlama()
        val ctxId = ensureContextLoaded(engine, modelFile, config)

        val formattedPrompt = buildPrompt(engine, ctxId, history, prompt)
        val stopTokens = listOf("</s>", "<|im_end|>", "<|eot_id|>", "<|end|>", "\nUser:")

        activeTokenSink = { token ->
            if (token.isNotEmpty()) {
                trySend(token)
            }
        }

        val runner = launch(Dispatchers.IO) {
            try {
                val result = engine.launchCompletion(
                    ctxId,
                    mapOf(
                        "prompt" to formattedPrompt,
                        "temperature" to config.temperature.toDouble(),
                        "n_threads" to config.threads.coerceIn(1, 8),
                        "n_predict" to config.maxTokens.coerceIn(32, 2048),
                        "top_k" to 40,
                        "top_p" to 0.95,
                        "min_p" to 0.05,
                        "penalty_repeat" to 1.1,
                        "emit_partial_completion" to true,
                        "stop" to stopTokens
                    )
                )
                val err = result?.get("error") as? String
                if (!err.isNullOrBlank()) {
                    close(IllegalStateException(err))
                } else {
                    close()
                }
            } catch (e: CancellationException) {
                close(e)
            } catch (e: Throwable) {
                close(e)
            } finally {
                activeTokenSink = null
            }
        }

        awaitClose {
            activeTokenSink = null
            runner.cancel()
            kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                runCatching { engine.stopCompletion(ctxId) }
            }
        }
    }.flowOn(Dispatchers.IO)

    fun unloadModel() {
        activeTokenSink = null
        val id = loadedContextId
        if (id != null) {
            runCatching { llama?.releaseContext(id) }
        }
        loadedContextId = null
        loadedFilePath = null
        loadedContextLength = 0
        loadedThreads = 0
    }

    private fun getOrCreateLlama(): LlamaAndroid {
        return llama ?: LlamaAndroid(context.contentResolver).also { llama = it }
    }

    private suspend fun ensureContextLoaded(
        engine: LlamaAndroid,
        modelFile: File,
        config: OfflineModelConfig
    ): Int = engineLock.withLock {
        val targetThreads = config.threads.coerceIn(1, 8)
        val existingId = loadedContextId
        if (existingId != null &&
            loadedFilePath == modelFile.absolutePath &&
            loadedContextLength == config.contextLength &&
            loadedThreads == targetThreads
        ) {
            return@withLock existingId
        }

        releaseLoadedContextLocked()

        val uri = Uri.fromFile(modelFile)
        val fd = context.contentResolver.openFileDescriptor(uri, "r")?.detachFd()
            ?: error("Unable to open file descriptor for ${modelFile.name}.")

        val params = mapOf(
            "model" to uri.toString(),
            "model_fd" to fd,
            "use_mmap" to false,
            "use_mlock" to false,
            "n_ctx" to config.contextLength.coerceIn(512, 8192),
            "embedding" to false,
            "n_batch" to 512,
            "n_threads" to targetThreads,
            "n_gpu_layers" to 0,
            "vocab_only" to false,
            "lora" to "",
            "lora_scaled" to 1.0,
            "rope_freq_base" to 0.0,
            "rope_freq_scale" to 0.0
        )

        val result = engine.startEngine(params) { token ->
            activeTokenSink?.invoke(token)
        }
        val contextId = (result?.get("contextId") as? Number)?.toInt()
            ?: error("Native llama runtime did not return a context ID.")

        loadedContextId = contextId
        loadedFilePath = modelFile.absolutePath
        loadedContextLength = config.contextLength
        loadedThreads = targetThreads
        contextId
    }

    private fun releaseLoadedContextLocked() {
        val existing = loadedContextId ?: return
        runCatching { llama?.releaseContext(existing) }
        loadedContextId = null
        loadedFilePath = null
        loadedContextLength = 0
        loadedThreads = 0
    }

    private suspend fun buildPrompt(
        engine: LlamaAndroid,
        contextId: Int,
        history: List<ChatMessageEntity>,
        prompt: String
    ): String {
        val messages = buildList<Map<String, Any>> {
            add(mapOf("role" to "system", "content" to SYSTEM_PROMPT))
            history.takeLast(8).forEach { msg ->
                val role = if (msg.role == "user") "user" else "assistant"
                add(mapOf("role" to role, "content" to msg.content))
            }
            add(mapOf("role" to "user", "content" to prompt))
        }

        val nativeFormatted = runCatching {
            engine.getFormattedChat(contextId, messages, "").first()
        }.getOrNull()?.takeIf { it.isNotBlank() }

        if (nativeFormatted != null) return nativeFormatted

        return buildString {
            messages.forEach { m ->
                append("<|im_start|>").append(m["role"]).append("\n")
                append(m["content"]).append("<|im_end|>\n")
            }
            append("<|im_start|>assistant\n")
        }
    }

    private fun resolveModelFile(modelId: String): File? {
        if (!modelId.startsWith("file:")) return null
        val fileName = modelId.removePrefix("file:")
        val target = File(modelsDir, fileName)
        return target.takeIf { it.isFile && it.parentFile == modelsDir && it.length() > 4L }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        }.getOrNull()
    }

    companion object {
        private const val SYSTEM_PROMPT =
            "Answer clearly, accurately, and concisely in plain language."

        fun isGgufFileName(name: String): Boolean =
            name.lowercase(Locale.US).endsWith(".gguf")

        fun hasGgufMagic(file: File): Boolean {
            if (!file.isFile || file.length() < 4L) return false
            return runCatching {
                file.inputStream().use { stream ->
                    val header = ByteArray(4)
                    stream.read(header) == 4 &&
                        header[0] == 'G'.code.toByte() &&
                        header[1] == 'G'.code.toByte() &&
                        header[2] == 'U'.code.toByte() &&
                        header[3] == 'F'.code.toByte()
                }
            }.getOrDefault(false)
        }
    }
}
