package com.example.model

enum class AiMode(
    val id: String,
    val label: String,
    val subtitle: String
) {
    ASSISTANT(
        id = "assistant",
        label = "Assistente",
        subtitle = "Respostas rápidas e organizadas"
    ),
    CODE(
        id = "code",
        label = "Código",
        subtitle = "Arquitetura, Kotlin e debugging"
    ),
    CREATIVE(
        id = "creative",
        label = "Criativo",
        subtitle = "Roteiros, textos e brainstorm"
    ),
    TUTOR(
        id = "tutor",
        label = "Tutor",
        subtitle = "Explicações didáticas passo a passo"
    )
}

enum class MessageRole {
    USER,
    ASSISTANT
}

data class ChatMessage(
    val id: String,
    val role: MessageRole,
    val text: String,
    val imageUri: String? = null,
    val mode: AiMode = AiMode.ASSISTANT,
    val isStreaming: Boolean = false,
    val timestampMillis: Long = System.currentTimeMillis()
)

data class PromptTemplate(
    val id: String,
    val title: String,
    val description: String,
    val category: String,
    val prompt: String,
    val recommendedMode: AiMode
)

sealed interface GenerationState {
    data object Idle : GenerationState
    data object Thinking : GenerationState
    data object Streaming : GenerationState
    data class Error(val message: String) : GenerationState
}

enum class AppTab {
    CHAT,
    EXPLORE
}
