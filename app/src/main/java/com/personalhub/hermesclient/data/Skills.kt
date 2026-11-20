package com.personalhub.hermesclient.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class InstalledSkill(val name: String, val description: String, val category: String, val enabled: Boolean)

data class SkillCommand(val command: String, val description: String)

internal data class SkillInvocation(val command: String, val argument: String)

private val slashToken = Regex("/[a-zA-Z0-9_.:-]*")

internal fun skillQuery(draft: String): String? =
    draft.trimStart().takeIf { slashToken.matches(it) }

internal fun skillInvocation(prompt: String): SkillInvocation? {
    val token = prompt.takeWhile { !it.isWhitespace() }
    return token.takeIf { slashToken.matches(it) }?.let {
        SkillInvocation(it.lowercase(Locale.ROOT), prompt.substring(it.length).trimStart())
    }
}

internal fun JSONArray.installedSkills(): List<InstalledSkill> =
    (0 until length()).mapNotNull { index ->
        val row = optJSONObject(index) ?: return@mapNotNull null
        val name = row.textOrEmpty("name").ifBlank { return@mapNotNull null }
        InstalledSkill(name, row.textOrEmpty("description"), row.textOrEmpty("category"), row.optBoolean("enabled", true))
    }.sortedWith(compareBy({ it.category.lowercase(Locale.ROOT) }, { it.name.lowercase(Locale.ROOT) }))

/** The server advertises slash-callable skills separately from executable commands and aliases. */
internal fun JSONObject.skillCommands(): List<SkillCommand> {
    val skills = getJSONObject("skills")
    val reserved = optJSONObject("canon")
    val pairs = optJSONArray("pairs") ?: JSONArray()
    return (0 until pairs.length()).mapNotNull { index ->
        val pair = pairs.optJSONArray(index) ?: return@mapNotNull null
        val command = pair.optString(0)
        if (command.length <= 1 || !slashToken.matches(command) || !skills.has(command) ||
            reserved?.has(command.lowercase(Locale.ROOT)) == true) return@mapNotNull null
        SkillCommand(command, pair.optString(1))
    }.distinctBy { it.command.lowercase(Locale.ROOT) }
}

internal fun displaySkillInvocation(raw: String, preview: String): String {
    val prefix = "[IMPORTANT: The user has invoked the \""
    val header = raw.lineSequence().firstOrNull().orEmpty()
    if (!header.startsWith(prefix)) return raw
    val name = header.removePrefix(prefix).substringBefore('"', "").takeIf { it.isNotBlank() } ?: return raw
    val bundle = " skill bundle," in header
    if (!bundle && !header.endsWith("The full skill content is loaded below.]")) return raw
    if (skillInvocation(preview) != null) return preview
    val argument = if (bundle) {
        raw.substringBefore("\n\n[Loaded as part of the ").substringAfter("\nUser instruction: ", "")
    } else {
        raw.substringAfterLast("\nThe user has provided the following instruction alongside the skill invocation: ", "")
            .substringBefore("\n\n[Runtime note:")
    }
    return listOf("/" + name.removePrefix("/"), argument.trim()).filter { it.isNotBlank() }.joinToString(" ")
}
