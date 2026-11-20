package com.personalhub.hermesclient.ui.chat

internal data class ChatResultFile(val root: String, val path: String) {
    val name: String get() = path.substringAfterLast('/')
}

/** Detect named files in absolute workspace paths reported by Hermes. */
internal fun resultFiles(text: String, roots: List<String>): List<ChatResultFile> =
    roots.map { it.trimEnd('/') }
        .filter { it.startsWith('/') && it.length > 1 }
        .distinct()
        .sortedByDescending { it.length }
        .flatMap { root ->
            val pattern = Regex("""(?<![\p{L}\p{N}/._-])${Regex.escape(root)}/[^\x00-\x1f`<>*|?"()，。；：]+?\.[A-Za-z0-9]{1,12}(?=[\s`<>*|?"()，。；：,;!]|$)""")
            pattern.findAll(text).mapNotNull { match ->
                val path = match.value
                val segments = path.removePrefix("$root/").split('/')
                if (segments.any { it.isBlank() || it == "." || it == ".." }) null
                else ChatResultFile(root, path)
            }.toList()
        }.distinctBy { it.path }.take(8)
