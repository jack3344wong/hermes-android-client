package com.personalhub.hermesclient.ui.chat

import android.graphics.Bitmap
import com.personalhub.hermesclient.data.InstalledSkill
import android.util.Base64
import com.personalhub.hermesclient.data.textOrEmpty
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

internal data class AgentRow(val raw: JSONObject) {
    val name = raw.textOrEmpty("name")
    val meta = raw.optJSONObject("ui_meta")?.optJSONObject("hermes-bots") ?: JSONObject()
    val title = meta.textOrEmpty("title").ifBlank { raw.textOrEmpty("bot_title") }
        .ifBlank { raw.textOrEmpty("display_name") }.ifBlank { name }
    val summary = listOf("description","model").map { raw.textOrEmpty(it) }.filter(String::isNotBlank).joinToString(" · ")
    val revision = raw.optJSONObject("ui_meta_revisions")?.optInt("hermes-bots")
}

internal fun JSONObject.rows(key: String): List<JSONObject> {
    val array = getJSONArray(key)
    return List(array.length()) { array.getJSONObject(it) }
}

internal suspend fun ChatViewModel.roster(): List<AgentRow> {
    val reply = profileCall("profiles.list", JSONObject().put("include_sessions",false))
    return reply.rows("profiles").map(::AgentRow).filter { it.name.isNotBlank() }
}

internal suspend fun ChatViewModel.face(name: String): Bitmap? {
    val reply = profileCall("profiles.get_asset", JSONObject().put("name",name).put("asset","avatar"))
    if (!reply.getBoolean("found")) return null
    return withContext(Dispatchers.Default) {
        val data = reply.getString("data").substringAfter(',')
        require(data.length <= 2800000)
        avatarBitmap(Base64.decode(data, Base64.DEFAULT))
    }
}

internal data class ToolChoice(val name: String, val label: String, val description: String, val enabled: Boolean)
internal data class AgentState(val row: AgentRow?, val description: String, val soul: String,
    val model: String, val provider: String, val tools: List<ToolChoice>,
    val skills: List<InstalledSkill>, val roots: List<String> = emptyList()) {
    val disabled = skills.filterNot { it.enabled }.map { it.name }.toSet()
    val enabled = tools.filter { it.enabled }.map { it.name }.toSet()
}

private fun JSONObject.strings(key: String): List<String> {
    val values = optJSONArray(key) ?: return emptyList()
    return List(values.length()) { values.getString(it) }
}

internal suspend fun ChatViewModel.agentState(id: String): AgentState {
    val source = id.ifEmpty { "default" }
    val row = roster().first { it.name == source }
    val value = profileCall("profiles.describe",JSONObject().put("name",source))
    check(value.getString("name") == source) { "档案不匹配，请刷新后重试" }
    val tools = value.rows("toolsets").map {
        ToolChoice(it.getString("name"),it.getString("label"),it.textOrEmpty("description"),id.isEmpty() || it.getBoolean("enabled"))
    }
    // describe only enumerates local folders. The dashboard resolves shared roots and qualified names.
    val skills = dashboardApi.getInstalledSkills(source)
    if (id.isEmpty()) {
        val path = row.raw.textOrEmpty("path").trimEnd('/')
        require(path.startsWith("/")) { "服务器未提供默认档案的绝对路径" }
        val roots = listOf("$path/skills") + dashboardApi.skillSettings(source).strings("external_dirs").map {
            if (it.startsWith("/") || it.startsWith("~/")) it else "$path/$it"
        }
        return AgentState(null,"","","","",tools,skills.map { it.copy(enabled=true) },roots.distinct())
    }
    val model = value.getJSONObject("model")
    return AgentState(row,value.getString("description"),value.getString("soul"),
        model.textOrEmpty("default"),model.textOrEmpty("provider"),tools,skills)
}

internal class ProfileFound(val notice: String) : Exception(notice)

internal data class AgentChanges(val id: String, val title: String, val description: String, val soul: String,
    val model: String, val provider: String, val tools: Set<String>, val avatar: Bitmap?, val avatarChanged: Boolean,
    val disabled: Set<String>, val shareCredentials: Boolean)

internal suspend fun ChatViewModel.saveAgent(old: AgentState, change: AgentChanges, confirmed: Boolean, createdId: String,
    created: (String) -> Unit): String? = with(change) {
    val creating = old.row == null
    val args = JSONObject().put("name",id)
    val changedTools = creating || tools != old.enabled
    val changedModel = model != old.model || provider != old.provider
    if (changedModel) require(model.isNotBlank() && provider.isNotBlank()) { "请同时填写供应商和模型 ID" }
    if (changedTools) require(tools.isNotEmpty()) { "服务器会把空列表恢复为默认工具，请至少保留一项" }
    var modelProvisioned = false
    if (creating && createdId.isEmpty()) {
        val canonical = id.lowercase()
        if (roster().any { it.name.equals(canonical, true) }) {
            throw ProfileFound("服务器已有「$canonical」，未重复创建。请点「编辑」核对设置。")
        }
        val body = JSONObject().put("name",canonical).put("description",description)
            .put("no_skills",true).put("mirror_credentials",shareCredentials).put("share_auth",shareCredentials)
            .put("clone_channels",false)
        if (soul.isNotBlank()) body.put("soul",soul)
        if (changedModel) body.put("model",model).put("provider",provider)
        val (error,result) = dashboardApi.postJson("/api/profiles",body)
        currentCoroutineContext().ensureActive()
        if (result?.optBoolean("ok") != true) {
            // A proxy may have lost the reply after the server committed the directory.
            // Never write into a same-name profile without an acknowledged create.
            val found = try { roster().any { it.name.equals(canonical,true) } }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { false }
            if (found) throw ProfileFound("已在服务器找到「$canonical」。创建回执未收到，请稍后点「编辑」核对头像、模型和工具。")
            if (error?.startsWith("HTTP 4") == true) error(error)
            error("暂未确认「$canonical」的创建结果。请稍后刷新智能体列表，避免重复创建。")
        }
        args.put("name",result.textOrEmpty("name").ifBlank { canonical }.lowercase())
        check(args.getString("name") == canonical) { "服务器返回的档案标识不匹配，请刷新列表" }
        created(args.getString("name"))
        modelProvisioned = result.optBoolean("model_set") == true
    } else if (creating) {
        args.put("name",createdId).put("description",description).put("soul",soul)
    } else {
        val latest = agentState(id)
        check((description == old.description || latest.description == old.description || latest.description == description) &&
            (soul == old.soul || latest.soul == old.soul || latest.soul == soul) &&
            (!changedTools || latest.enabled == old.enabled || latest.enabled == tools) &&
            (!changedModel || (latest.model == old.model && latest.provider == old.provider) ||
                (latest.model == model && latest.provider == provider))) { "服务器档案已变动，请重新打开核对" }
        if (description != old.description) args.put("description",description)
        if (soul != old.soul) args.put("soul",soul)
    }
    if (creating || disabled != old.disabled) {
        val target = args.getString("name")
        val current = dashboardApi.skillSettings(target)
        val previous = current.strings("disabled").toSet()
        val next = if (creating) disabled else
            (previous - (old.disabled - disabled)) + (disabled - old.disabled)
        val patch = JSONObject().put("disabled",JSONArray(next.sorted()))
        if (creating) patch.put("external_dirs",JSONArray((current.strings("external_dirs") + old.roots).distinct()))
        dashboardApi.updateSkills(target,patch)
        val actual = dashboardApi.getInstalledSkills(target).associate { it.name to it.enabled }
        val expected = if (creating) old.skills.map { it.name } else (old.disabled - disabled) + (disabled - old.disabled)
        check(expected.all { actual[it] == (it !in disabled) }) { "技能库与预期不一致，请刷新后核对服务器目录和权限" }
    }
    if (title != old.row?.title.orEmpty() || avatarChanged) {
        val meta = JSONObject(old.row?.meta?.toString() ?: "{}")
        if (title != old.row?.title.orEmpty()) {
            if (title.isBlank()) meta.remove("title") else meta.put("title",title)
        }
        if (avatarChanged) {
            if (avatar != null) meta.put("imageKind","photo") else meta.remove("imageKind")
        }
        args.put("ui_meta",JSONObject().put("hermes-bots",meta))
        args.put("ui_meta_expected_revisions",JSONObject().put("hermes-bots",old.row?.revision ?: 0))
    }
    if (changedTools) args.put("enabled_toolsets",JSONArray(tools.toList()))
    if (changedModel && !modelProvisioned) {
        val pin = JSONObject().put("name",args.getString("name")).put("model",model).put("provider",provider)
        if (confirmed) pin.put("confirm_expensive_model",true)
        val reply = profileCall("profiles.configure",pin)
        if (reply.optBoolean("confirm_required")) return@with reply.optString("confirm_message","确认更换此模型？")
        check(reply.optJSONObject("applied")?.optBoolean("model") == true) { "模型未保存，请检查此档案的供应商 ID、模型 ID 和服务器凭据" }
    }
    if (args.length() > 1) {
        val reply = profileCall("profiles.configure",args)
        if (reply.optBoolean("confirm_required")) return@with reply.optString("confirm_message","确认更换此模型？")
        val applied = reply.getJSONObject("applied")
        val missed = mapOf("soul" to "角色指令","description" to "简介","model" to "模型",
            "ui_meta" to "显示名","toolsets" to "工具").filter { (key,_) ->
                args.has(if (key=="toolsets") "enabled_toolsets" else key) && !applied.optBoolean(key)
            }.values
        check(reply.optBoolean("ok") && missed.isEmpty()) {
            "部分设置可能已更新，请重新打开核对。未确认保存 " + missed.joinToString()
        }
    }
    if (avatarChanged) {
        val asset = JSONObject().put("name",args.getString("name")).put("asset","avatar")
        if (avatar == null) asset.put("clear",true)
        else asset.put("data",withContext(Dispatchers.Default) { avatar.avatarUrl() })
        check(profileCall("profiles.set_asset",asset).optBoolean("ok")) { "头像未保存，请重新打开核对其他修改" }
    }
    if (title.isNotBlank()) rememberAgentTitle(args.getString("name"), title)
    null
}

/**
 * Idempotently fill ONLY the missing stages of an already-created profile.
 * Never re-POST creation and never overwrite unrelated configuration: every group
 * is read back first and written only when it is absent or differs from the task.
 * Returns a model-confirm message when the server requires expense confirmation, else null.
 */
internal suspend fun ChatViewModel.completeMissingAgentStages(
    task: PendingAgentTask,
    avatar: Bitmap?,
    confirmed: Boolean,
    onProgress: (String) -> Unit
): String? {
    val id = task.canonicalId
    require(id.isNotBlank()) { "缺少档案标识" }

    // 1) Shared skill roots + disabled switches — write only when actually missing.
    onProgress("正在核对技能目录与开关…")
    val skillCfg = dashboardApi.skillSettings(id)
    val curExternal = skillCfg.strings("external_dirs")
    val curDisabled = skillCfg.strings("disabled").toSet()
    val missingRoots = task.skillRoots.filter { it !in curExternal }
    if (missingRoots.isNotEmpty() || curDisabled != task.disabledSkills) {
        val patch = JSONObject()
        if (curDisabled != task.disabledSkills) patch.put("disabled", JSONArray(task.disabledSkills.sorted()))
        if (missingRoots.isNotEmpty()) patch.put("external_dirs", JSONArray((curExternal + task.skillRoots).distinct()))
        dashboardApi.updateSkills(id, patch)
        val installed = dashboardApi.getInstalledSkills(id)
        val actualDisabled = installed.filterNot { it.enabled }.map { it.name }.toSet()
        check(actualDisabled == task.disabledSkills) { "技能开关与预期不一致，请刷新后核对服务器目录和权限" }
        val after = dashboardApi.skillSettings(id)
        check(task.skillRoots.all { it in after.strings("external_dirs") }) { "共享技能目录未生效，请刷新后核对" }
    }

    // 2) Model — only when the user explicitly picked one and it differs from the server.
    if (task.model.isNotBlank() && task.provider.isNotBlank()) {
        onProgress("正在核对模型…")
        val modelDesc = profileCall("profiles.describe", JSONObject().put("name", id))
        val curModel = modelDesc.optJSONObject("model")
        val curDefault = curModel?.textOrEmpty("default").orEmpty()
        val curProvider = curModel?.textOrEmpty("provider").orEmpty()
        if (curDefault != task.model || curProvider != task.provider) {
            val pin = JSONObject().put("name", id).put("model", task.model).put("provider", task.provider)
            if (confirmed) pin.put("confirm_expensive_model", true)
            val reply = profileCall("profiles.configure", pin)
            if (reply.optBoolean("confirm_required")) return reply.optString("confirm_message", "确认更换此模型？")
            check(reply.optJSONObject("applied")?.optBoolean("model") == true) { "模型未保存，请检查此档案的供应商 ID、模型 ID 和服务器凭据" }
        }
    }

    // 3) Display name / toolsets / description / soul — only missing or differing groups.
    onProgress("正在核对显示名、工具集与简介…")
    val row = roster().firstOrNull { it.name.equals(id, ignoreCase = true) }
        ?: error("服务器未找到档案「$id」，请刷新智能体列表")
    val desc = profileCall("profiles.describe", JSONObject().put("name", id))
    val args = JSONObject().put("name", id)
    var touched = false
    val wantPhoto = task.hasAvatar && avatar != null

    val curTitle = row.meta.textOrEmpty("title")
    if (curTitle != task.displayTitle || (wantPhoto && row.meta.textOrEmpty("imageKind") != "photo")) {
        val meta = JSONObject(row.meta.toString())
        meta.put("title", task.displayTitle)
        if (wantPhoto) meta.put("imageKind", "photo")
        args.put("ui_meta", JSONObject().put("hermes-bots", meta))
        args.put("ui_meta_expected_revisions", JSONObject().put("hermes-bots", row.revision ?: 0))
        touched = true
    }

    val curTools = desc.rows("toolsets").filter { it.optBoolean("enabled") }.map { it.getString("name") }.toSet()
    val pinned = desc.optBoolean("toolsets_pinned", false)
    if ((!pinned || curTools != task.tools) && task.tools.isNotEmpty()) {
        args.put("enabled_toolsets", JSONArray(task.tools.sorted()))
        touched = true
    }

    val curDesc = desc.textOrEmpty("description").trim()
    if (task.description.isNotBlank() && curDesc != task.description.trim()) {
        args.put("description", task.description)
        touched = true
    }
    val curSoul = desc.textOrEmpty("soul")
    if (task.soul.isNotBlank() && curSoul != task.soul) {
        args.put("soul", task.soul)
        touched = true
    }

    if (touched) {
        val reply = profileCall("profiles.configure", args)
        if (reply.optBoolean("confirm_required")) return reply.optString("confirm_message", "确认更换此模型？")
        val applied = reply.optJSONObject("applied") ?: JSONObject()
        val missed = buildList {
            if (args.has("ui_meta") && !applied.optBoolean("ui_meta")) add("显示名")
            if (args.has("enabled_toolsets") && !applied.optBoolean("toolsets")) add("工具")
            if (args.has("description") && !applied.optBoolean("description")) add("简介")
            if (args.has("soul") && !applied.optBoolean("soul")) add("角色指令")
        }
        check(reply.optBoolean("ok") && missed.isEmpty()) {
            "部分设置可能已更新，请重新打开核对。未确认保存 " + missed.joinToString()
        }
    }

    // 4) Avatar — upload only when intended and not already present.
    if (task.hasAvatar && avatar != null && !row.raw.optBoolean("has_avatar", false)) {
        onProgress("正在上传头像…")
        val asset = JSONObject().put("name", id).put("asset", "avatar")
            .put("data", withContext(Dispatchers.Default) { avatar.avatarUrl() })
        check(profileCall("profiles.set_asset", asset).optBoolean("ok")) { "头像未保存，请重新打开核对其他修改" }
    }
    return null
}
