package com.personalhub.hermesclient.ui.chat

import java.io.InputStream

data class ChatAttachment(
    val name: String,
    val mimeType: String?,
    val size: Long?,
    val openInput: () -> InputStream
)

/** Immutable UI model for one chat bubble. */
data class MessageUi(
    val id: Long,
    val role: String,            // "user" | "assistant"
    val text: String,            // visible answer (delta.content accumulated)
    val reasoning: String,       // hidden thinking (delta.reasoning_content accumulated)
    val tools: List<ToolCallUi>, // tool-call cards
    val streaming: Boolean,      // still receiving
    val error: String?,          // transport/HTTP error, if any
    val attachmentName: String? = null
)

/** Immutable UI model for one tool call. */
data class ToolCallUi(
    val id: String,
    val tool: String,
    val emoji: String,
    val label: String,
    val status: String           // "running" | "completed" | ...
)
