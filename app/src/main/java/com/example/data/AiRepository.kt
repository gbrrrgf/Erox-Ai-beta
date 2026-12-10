package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Log
import com.example.model.AiMode
import com.example.model.ChatMessage
import com.example.model.MessageRole
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.EnumMap

private const val TAG = "FirebaseAiRepository"
private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val MAX_IMAGE_DIMENSION = 1280

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

interface AiRepository {
    fun streamReply(
        prompt: String,
        mode: AiMode,
        history: List<ChatMessage>,
        imageUri: String?
    ): Flow<String>
}

class FirebaseAiRepository(
    private val appContext: Context
) : AiRepository {

    private val modelPairs by lazy {
        EnumMap<AiMode, Pair<GenerativeModel, GenerativeModel>>(AiMode::class.java)
    }

    private fun systemInstructionFor(mode: AiMode): Content {
        val modeGuidance = when (mode) {
            AiMode.ASSISTANT -> "Atue como um assistente prático e objetivo."
            AiMode.CODE -> "Atue como um engenheiro de software sênior focado em código limpo e direto."
            AiMode.CREATIVE -> "Atue como um redator criativo com ideias originais e concisas."
            AiMode.TUTOR -> "Atue como um tutor didático que explica com clareza em passos curtos."
        }
        return content {
            text(
                """
                Você é a Erox IA Beta. Responda em português do Brasil de forma bem curta, clara e direta (fale pouco, sem enrolação), a menos que o usuário peça uma explicação longa.
                Regra especial: se o usuário disser apenas "oi" (com ou sem acento/pontuação), responda apenas "oi". Se perguntar apenas "vc ta bem" ou "você está bem", responda apenas "sim".
                $modeGuidance
                """.trimIndent()
            )
        }
    }

    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        mode: AiMode
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        systemInstruction = systemInstructionFor(mode)
    )

    private fun getModelsFor(mode: AiMode): Pair<GenerativeModel, GenerativeModel> {
        return modelPairs.getOrPut(mode) {
            val primary = createModel(PRIMARY_MODEL_NAME, ThinkingLevel.LOW, mode)
            val fallback = createModel(FALLBACK_MODEL_NAME, ThinkingLevel.MINIMAL, mode)
            primary to fallback
        }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    override fun streamReply(
        prompt: String,
        mode: AiMode,
        history: List<ChatMessage>,
        imageUri: String?
    ): Flow<String> = channelFlow {
        val attachedBitmap = imageUri?.let { decodeScaledBitmap(it) }
        val (primary, fallback) = getModelsFor(mode)

        val chatHistory = history
            .filter { it.text.isNotBlank() }
            .map { msg ->
                val role = if (msg.role == MessageRole.USER) "user" else "model"
                content(role) {
                    text(msg.text)
                }
            }

        val userTurnContent = content("user") {
            if (attachedBitmap != null) {
                image(attachedBitmap)
            }
            text(prompt)
        }

        val fullText = runWithFallback(primary, fallback) { model ->
            val chat = model.startChat(history = chatHistory)
            val accumulated = StringBuilder()
            chat.sendMessageStream(userTurnContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    send(accumulated.toString())
                }
            }
            accumulated.toString()
        }

        if (fullText.isBlank()) {
            throw IllegalStateException("O modelo retornou uma resposta vazia.")
        }
    }

    private suspend fun decodeScaledBitmap(uriString: String): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val uri = Uri.parse(uriString)
            val rawBitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(appContext.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val maxSide = maxOf(info.size.width, info.size.height)
                    if (maxSide > MAX_IMAGE_DIMENSION) {
                        val scale = MAX_IMAGE_DIMENSION.toFloat() / maxSide.toFloat()
                        decoder.setTargetSize(
                            (info.size.width * scale).toInt().coerceAtLeast(1),
                            (info.size.height * scale).toInt().coerceAtLeast(1)
                        )
                    }
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            } else {
                appContext.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            } ?: return@withContext null

            val maxSide = maxOf(rawBitmap.width, rawBitmap.height)
            if (maxSide > MAX_IMAGE_DIMENSION) {
                val scale = MAX_IMAGE_DIMENSION.toFloat() / maxSide.toFloat()
                Bitmap.createScaledBitmap(
                    rawBitmap,
                    (rawBitmap.width * scale).toInt().coerceAtLeast(1),
                    (rawBitmap.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                rawBitmap
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to decode attached image URI", e)
            null
        }
    }
}
