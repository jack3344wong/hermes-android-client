package com.personalhub.hermesclient.ui.chat

/**
 * An interactive server prompt awaiting a user response, surfaced above the composer.
 * approval.request / clarify.request open one; approval.settled / clarify.settled (or a
 * successful respond) close it. Carries the exact fields the respond RPCs require.
 */
sealed class Interaction {
    abstract val promptId: String
    abstract val executionGeneration: Int
    abstract val sessionId: String

    data class Approval(
        override val promptId: String,
        override val executionGeneration: Int,
        override val sessionId: String,
        val command: String,
        val description: String,
        val choices: List<String>,
        val edit: String?,
        val timeoutS: Int?
    ) : Interaction()

    data class Clarify(
        override val promptId: String,
        override val executionGeneration: Int,
        override val sessionId: String,
        val question: String,
        val choices: List<String>,
        val multiSelect: Boolean,
        val timeoutS: Int?
    ) : Interaction()
}