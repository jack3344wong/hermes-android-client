package com.personalhub.hermesclient.ui.chat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

internal enum class ProvisionPhase {
    SUBMITTING_CREATE,
    VERIFYING_OWNERSHIP,
    CREATED_CONFIRMED,
    NEEDS_CONFIRM,
    FAILED_RECOVERABLE,
    COMPLETED
}

/**
 * Persisted, secret-free state for a multi-step agent creation task.
 * Survives leaving the editor, backgrounding, and process death without ever storing credentials.
 */
internal data class PendingAgentTask(
    val taskId: String,
    val canonicalId: String,
    val displayTitle: String,
    val description: String,
    val soul: String,
    val model: String,
    val provider: String,
    val tools: Set<String>,
    val disabledSkills: Set<String>,
    val skillRoots: List<String>,
    val shareCredentials: Boolean,
    val hasAvatar: Boolean,
    val avatarFileName: String?,
    val phase: ProvisionPhase,
    val stageMessage: String,
    val preExistingNames: Set<String>,
    val startedAtMs: Long,
    val modelConfirmMessage: String? = null
) {
    val isActive: Boolean
        get() = phase == ProvisionPhase.SUBMITTING_CREATE ||
            phase == ProvisionPhase.VERIFYING_OWNERSHIP ||
            phase == ProvisionPhase.CREATED_CONFIRMED

    fun toJson(): JSONObject = JSONObject().apply {
        put("taskId", taskId)
        put("canonicalId", canonicalId)
        put("displayTitle", displayTitle)
        put("description", description)
        put("soul", soul)
        put("model", model)
        put("provider", provider)
        put("tools", JSONArray(tools.sorted()))
        put("disabledSkills", JSONArray(disabledSkills.sorted()))
        put("skillRoots", JSONArray(skillRoots))
        put("shareCredentials", shareCredentials)
        put("hasAvatar", hasAvatar)
        if (avatarFileName != null) put("avatarFileName", avatarFileName)
        put("phase", phase.name)
        put("stageMessage", stageMessage)
        put("preExistingNames", JSONArray(preExistingNames.sorted()))
        put("startedAtMs", startedAtMs)
        if (modelConfirmMessage != null) put("modelConfirmMessage", modelConfirmMessage)
    }

    companion object {
        fun fromJson(json: JSONObject): PendingAgentTask? {
            val taskId = json.optString("taskId").ifBlank { return null }
            val canonicalId = json.optString("canonicalId").ifBlank { return null }
            val phase = runCatching { ProvisionPhase.valueOf(json.optString("phase")) }.getOrNull() ?: return null
            return PendingAgentTask(
                taskId = taskId,
                canonicalId = canonicalId,
                displayTitle = json.optString("displayTitle").ifBlank { canonicalId },
                description = json.optString("description"),
                soul = json.optString("soul"),
                model = json.optString("model"),
                provider = json.optString("provider"),
                tools = json.stringList("tools").toSet(),
                disabledSkills = json.stringList("disabledSkills").toSet(),
                skillRoots = json.stringList("skillRoots"),
                shareCredentials = json.optBoolean("shareCredentials", true),
                hasAvatar = json.optBoolean("hasAvatar", false),
                avatarFileName = json.optString("avatarFileName").ifBlank { null },
                phase = phase,
                stageMessage = json.optString("stageMessage"),
                preExistingNames = json.stringList("preExistingNames").toSet(),
                startedAtMs = json.optLong("startedAtMs", 0L),
                modelConfirmMessage = json.optString("modelConfirmMessage").ifBlank { null }
            )
        }

        private fun JSONObject.stringList(key: String): List<String> {
            val arr = optJSONArray(key) ?: return emptyList()
            return List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
        }
    }
}

internal class AgentProvisionStore(
    private val context: Context,
    dashboardUrl: String,
    dashUser: String
) {
    private val prefs = context.getSharedPreferences("agent_provision_state", Context.MODE_PRIVATE)
    private val key = "pending:" + JSONArray(listOf(dashboardUrl.trimEnd('/'), dashUser)).toString()
    private val avatarDir = File(context.filesDir, "pending_agent_avatars")

    fun load(): PendingAgentTask? {
        val raw = prefs.getString(key, null) ?: return null
        return runCatching { PendingAgentTask.fromJson(JSONObject(raw)) }.getOrNull()
    }

    fun save(task: PendingAgentTask) {
        prefs.edit().putString(key, task.toJson().toString()).apply()
    }

    fun clear(avatarFileName: String? = null) {
        val current = avatarFileName ?: load()?.avatarFileName
        prefs.edit().remove(key).apply()
        deleteAvatar(current)
    }

    fun saveAvatar(taskId: String, bitmap: Bitmap): String {
        if (!avatarDir.exists()) avatarDir.mkdirs()
        val fileName = "$taskId.png"
        val file = File(avatarDir, fileName)
        FileOutputStream(file).use { out ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) { "头像缓存失败" }
        }
        return fileName
    }

    fun loadAvatar(fileName: String?): Bitmap? {
        if (fileName.isNullOrBlank()) return null
        val file = File(avatarDir, fileName)
        if (!file.isFile) return null
        return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }

    fun deleteAvatar(fileName: String?) {
        if (fileName.isNullOrBlank()) return
        runCatching { File(avatarDir, fileName).delete() }
    }
}
