package com.personalhub.hermesclient.data

/** Events emitted by the Hermes /v1/chat/completions SSE stream. */
sealed class StreamEvent {
    /** A chunk of the model's hidden reasoning (`delta.reasoning_content`). */
    data class Reasoning(val text: String) : StreamEvent()
    /** A chunk of the visible answer (`delta.content`). */
    data class Content(val text: String) : StreamEvent()
    /** A tool started: `{tool, emoji, label, toolCallId, status:"running"}`. */
    data class ToolStart(val tool: String, val emoji: String, val label: String, val id: String) : StreamEvent()
    /** A tool finished: `{tool, toolCallId, status:"completed"}`. */
    data class ToolEnd(val id: String, val status: String) : StreamEvent()
    /** Stream finished (`[DONE]` or finish_reason=stop). */
    object Done : StreamEvent()
    /** Transport / HTTP / parse error. */
    data class Error(val message: String) : StreamEvent()
    /** The session id this turn belongs to (from the X-Hermes-Session-Id response header). */
    data class SessionId(val id: String) : StreamEvent()
}