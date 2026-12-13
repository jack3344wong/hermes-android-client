package com.personalhub.hermesclient.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class InstalledSkill(val name: String, val description: String, val category: String, val enabled: Boolean)

data class SkillCommand(val command: String, val description: String)

internal data class SkillInvocation(val command: String, val argument: String)

private val slashToken = Regex("/[a-zA-Z0-9_.:-]*")

internal data class SkillTrigger(val start: Int, val end: Int, val query: String)

internal fun skillTrigger(draft: String, cursor: Int): SkillTrigger? {
    val end = cursor.coerceIn(0, draft.length)
    val start = draft.lastIndexOf('/', end - 1)
    if (start < 0 || !slashToken.matches(draft.substring(start, end))) return null
    if (start > 0) {
        val previous = draft[start - 1]
        if (!previous.isWhitespace() && previous !in "，。！？；：、（【「" &&
            previous !in '\u3400'..'\u9fff') return null
    }
    // A slash followed by another slash or a path component is not a completion token.
    val suffix = draft.substring(end).takeWhile { !it.isWhitespace() }
    if (suffix.contains('/')) return null
    val tokenEnd = end + suffix.takeWhile { it.isLetterOrDigit() && it.code < 128 || it in "_.:-" }.length
    return SkillTrigger(start, tokenEnd, draft.substring(start, end))
}

internal const val MAX_STACKED_SKILLS = 5

internal data class SkillToken(val command: String, val start: Int, val end: Int)

internal fun leadingSkills(draft: String, completeOnly: Boolean = true): List<SkillToken> = buildList {
    var index = 0
    while (index < draft.length) {
        while (index < draft.length && draft[index].isWhitespace()) index++
        val start = index
        while (index < draft.length && !draft[index].isWhitespace()) index++
        val command = draft.substring(start, index)
        if (command.length < 2 || !slashToken.matches(command) ||
            (completeOnly && index == draft.length)) break
        add(SkillToken(command, start, index))
    }
}

internal fun applySkillChoice(
    draft: String,
    trigger: SkillTrigger?,
    command: String,
    knownCommands: List<SkillCommand>
): String {
    val original = if (trigger == null) draft else {
        val before = draft.substring(0, trigger.start).trimEnd()
        val after = draft.substring(trigger.end).trimStart()
        listOf(before, after).filter(String::isNotEmpty).joinToString(" ")
    }
    val skills = leadingSkills(original, completeOnly = false).takeWhile { token ->
        knownCommands.any { it.command.equals(token.command, ignoreCase = true) }
    }
    val argument = original.substring(skills.lastOrNull()?.end ?: 0).trimStart()
    val commands = (skills.map { it.command } + command).distinctBy { it.lowercase(Locale.ROOT) }
    return commands.joinToString(" ") + " " + argument
}

internal data class SkillEdit(val text: String, val cursor: Int)

/** Expand a deletion through a skill token, including its following space when present. */
internal fun atomicSkillDeletion(old: String, new: String, oldCursor: Int, newCursor: Int): SkillEdit? {
    if (new.length >= old.length) return null
    val maxPrefix = maxOf(oldCursor, newCursor).coerceIn(0, new.length)
    val prefix = old.commonPrefixWith(new).length.coerceAtMost(maxPrefix)
    val suffix = old.substring(prefix).commonSuffixWith(new.substring(prefix)).length
    val oldEnd = old.length - suffix
    val newEnd = new.length - suffix
    val inserted = new.substring(prefix, newEnd)
    val touched = leadingSkills(old).filter { token ->
        token.start < oldEnd && (token.end > prefix ||
            (token.end == prefix && inserted.isEmpty() && oldEnd == prefix + 1 && old[prefix] == ' '))
    }
    if (touched.isEmpty()) return null
    val start = minOf(prefix, touched.first().start)
    val last = touched.last().end
    val end = maxOf(oldEnd, if (old.getOrNull(last) == ' ') last + 1 else last)
    return SkillEdit(old.substring(0, start) + inserted + old.substring(end), start + inserted.length)
}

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
