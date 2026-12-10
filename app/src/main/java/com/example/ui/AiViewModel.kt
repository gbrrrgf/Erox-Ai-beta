package com.example.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiRepository
import com.example.data.FirebaseAiRepository
import com.example.model.AiMode
import com.example.model.AppTab
import com.example.model.ChatMessage
import com.example.model.GenerationState
import com.example.model.MessageRole
import com.example.model.PromptTemplate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

private const val TAG = "AiViewModel"

data class AiUiState(
    val messages: List<ChatMessage> = emptyList(),
    val selectedMode: AiMode = AiMode.ASSISTANT,
    val inputText: String = "",
    val pendingImageUri: String? = null,
    val generationState: GenerationState = GenerationState.Idle,
    val activeTab: AppTab = AppTab.CHAT,
    val isDarkTheme: Boolean = true,
    val selectedCategory: String = "Todos",
    val promptTemplates: List<PromptTemplate> = defaultPromptTemplates()
)

class AiViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val aiRepository: AiRepository by lazy {
        FirebaseAiRepository(application.applicationContext)
    }

    private val _uiState = MutableStateFlow(AiUiState())
    val uiState: StateFlow<AiUiState> = _uiState.asStateFlow()

    private var activeGenerationJob: Job? = null

    fun onInputChanged(text: String) {
        _uiState.update { it.copy(inputText = text) }
    }

    fun onModeSelected(mode: AiMode) {
        _uiState.update { it.copy(selectedMode = mode) }
    }

    fun onImageSelected(uri: String?) {
        _uiState.update { it.copy(pendingImageUri = uri) }
    }

    fun onSelectTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun onToggleTheme() {
        _uiState.update { it.copy(isDarkTheme = !it.isDarkTheme) }
    }

    fun onSelectCategory(category: String) {
        _uiState.update { it.copy(selectedCategory = category) }
    }

    fun onNewConversation() {
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        _uiState.update {
            it.copy(
                messages = emptyList(),
                inputText = "",
                pendingImageUri = null,
                generationState = GenerationState.Idle
            )
        }
    }

    fun onStopGeneration() {
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        _uiState.update { state ->
            val updatedMessages = state.messages.map { msg ->
                if (msg.isStreaming) msg.copy(isStreaming = false) else msg
            }
            state.copy(
                messages = updatedMessages,
                generationState = GenerationState.Idle
            )
        }
    }

    fun onUsePromptTemplate(template: PromptTemplate) {
        _uiState.update {
            it.copy(
                activeTab = AppTab.CHAT,
                selectedMode = template.recommendedMode
            )
        }
        sendMessage(overridePrompt = template.prompt, overrideMode = template.recommendedMode)
    }

    fun sendMessage(overridePrompt: String? = null, overrideMode: AiMode? = null) {
        val currentState = _uiState.value
        if (currentState.generationState is GenerationState.Thinking ||
            currentState.generationState is GenerationState.Streaming
        ) {
            return
        }

        val promptText = (overridePrompt ?: currentState.inputText).trim()
        val imageUri = if (overridePrompt == null) currentState.pendingImageUri else null
        if (promptText.isEmpty() && imageUri == null) return

        val modeToUse = overrideMode ?: currentState.selectedMode
        val displayPrompt = promptText.ifEmpty { "Analise esta imagem anexada." }

        val userMessage = ChatMessage(
            id = UUID.randomUUID().toString(),
            role = MessageRole.USER,
            text = displayPrompt,
            imageUri = imageUri,
            mode = modeToUse
        )
        val assistantMessageId = UUID.randomUUID().toString()
        val assistantPlaceholder = ChatMessage(
            id = assistantMessageId,
            role = MessageRole.ASSISTANT,
            text = "",
            mode = modeToUse,
            isStreaming = true
        )

        val historySnapshot = currentState.messages

        _uiState.update { state ->
            state.copy(
                messages = state.messages + userMessage + assistantPlaceholder,
                inputText = if (overridePrompt == null) "" else state.inputText,
                pendingImageUri = if (overridePrompt == null) null else state.pendingImageUri,
                generationState = GenerationState.Thinking
            )
        }

        activeGenerationJob = viewModelScope.launch {
            try {
                aiRepository.streamReply(
                    prompt = displayPrompt,
                    mode = modeToUse,
                    history = historySnapshot,
                    imageUri = imageUri
                ).collect { accumulatedText ->
                    _uiState.update { state ->
                        val updated = state.messages.map { msg ->
                            if (msg.id == assistantMessageId) {
                                msg.copy(text = accumulatedText, isStreaming = true)
                            } else {
                                msg
                            }
                        }
                        state.copy(
                            messages = updated,
                            generationState = GenerationState.Streaming
                        )
                    }
                }

                _uiState.update { state ->
                    val finalized = state.messages.map { msg ->
                        if (msg.id == assistantMessageId) msg.copy(isStreaming = false) else msg
                    }
                    state.copy(
                        messages = finalized,
                        generationState = GenerationState.Idle
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Gemini streaming timed out after fallback attempt", e)
                removeFailedPlaceholderAndReportError(
                    assistantMessageId = assistantMessageId,
                    errorMessage = "A resposta demorou mais que o esperado. Tente novamente."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Gemini streaming failed", e)
                removeFailedPlaceholderAndReportError(
                    assistantMessageId = assistantMessageId,
                    errorMessage = e.localizedMessage ?: "Não foi possível gerar a resposta."
                )
            } finally {
                activeGenerationJob = null
            }
        }
    }

    private fun removeFailedPlaceholderAndReportError(
        assistantMessageId: String,
        errorMessage: String
    ) {
        _uiState.update { state ->
            val cleaned = state.messages
                .filterNot { it.id == assistantMessageId && it.text.isBlank() }
                .map { msg ->
                    if (msg.id == assistantMessageId) msg.copy(isStreaming = false) else msg
                }
            state.copy(
                messages = cleaned,
                generationState = GenerationState.Error(errorMessage)
            )
        }
    }
}

private fun defaultPromptTemplates(): List<PromptTemplate> = listOf(
    PromptTemplate(
        id = "p1",
        title = "Resumir texto complexo",
        description = "Transforme artigos longos em 5 pontos objetivos com ação prática.",
        category = "Produtividade",
        prompt = "Resuma em 5 tópicos curtos os benefícios da organização semanal.",
        recommendedMode = AiMode.ASSISTANT
    ),
    PromptTemplate(
        id = "p2",
        title = "Arquitetura MVVM em Kotlin",
        description = "Estruture um ViewModel limpo com StateFlow e tratamento de erros.",
        category = "Código",
        prompt = "Mostre um exemplo curto de ViewModel em Kotlin com StateFlow.",
        recommendedMode = AiMode.CODE
    ),
    PromptTemplate(
        id = "p3",
        title = "Roteiro de vídeo curto",
        description = "Crie um roteiro de 45 segundos com gancho forte e fechamento claro.",
        category = "Criativo",
        prompt = "Crie um roteiro curto de 30 segundos apresentando um app de inteligência artificial.",
        recommendedMode = AiMode.CREATIVE
    ),
    PromptTemplate(
        id = "p4",
        title = "Entender Redes Neurais",
        description = "Explicação intuitiva sem matemática pesada usando analogias reais.",
        category = "Estudos",
        prompt = "Explique em poucas linhas como funcionam redes neurais com uma analogia simples.",
        recommendedMode = AiMode.TUTOR
    ),
    PromptTemplate(
        id = "p5",
        title = "Plano de estudos semanal",
        description = "Organize 30 minutos por dia para aprender um novo idioma ou tecnologia.",
        category = "Produtividade",
        prompt = "Monte um plano curto de 30 minutos por dia para estudar Jetpack Compose.",
        recommendedMode = AiMode.TUTOR
    ),
    PromptTemplate(
        id = "p6",
        title = "Revisão de código limpo",
        description = "Checklist de legibilidade, corrotinas e performance em Android.",
        category = "Código",
        prompt = "Liste 4 boas práticas essenciais para corrotinas no Android.",
        recommendedMode = AiMode.CODE
    )
)
