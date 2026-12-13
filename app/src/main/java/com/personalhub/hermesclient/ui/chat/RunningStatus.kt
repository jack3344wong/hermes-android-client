package com.personalhub.hermesclient.ui.chat

/**
 * State of the current turn, shown as a running indicator between the message list and the input
 * area. It disappears when the turn ends, errors, or stops, and is replaced by the existing
 * InteractionPrompt card when an approval or clarify request arrives.
 */
sealed class RunningStatus {
    /** No turn in progress. */
    object Hidden : RunningStatus()
    /** Waiting for the assistant to produce the first content or tool event. */
    data class Waiting(val assistant: String) : RunningStatus()
    /** A tool is executing on the server. */
    data class Tool(val emoji: String, val label: String) : RunningStatus()
    /** Streaming reply text (a delta, interim, or reasoning token has arrived). */
    object Replying : RunningStatus()
    /** The gateway WebSocket dropped; reconnection is in progress. */
    object Reconnecting : RunningStatus()
}