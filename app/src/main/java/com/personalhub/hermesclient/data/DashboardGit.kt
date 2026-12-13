package com.personalhub.hermesclient.data

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException

data class GitStatus(val branch: String?, val detached: Boolean, val staged: Int, val conflicted: Int, val changed: Int)

data class GitChange(val path: String, val status: String, val staged: Boolean, val added: Int, val removed: Int)

/** Git operations use the existing HTTPS Dashboard session. */
class DashboardGit(private val dashboard: DashboardApi) {
    suspend fun root(folder: String): String? {
        val paths = JSONObject(get("worktrees", "path" to folder)).getJSONArray("worktrees")
        val normalized = folder.trimEnd('/')
        return (0 until paths.length())
            .map { paths.getJSONObject(it).getString("path") }
            .filter { root -> normalized == root || normalized.startsWith("$root/") }
            .maxByOrNull { it.length }
    }

    suspend fun status(path: String): GitStatus? {
        val body = get("status", "path" to path)
        if (body.trim() == "null") return null
        val json = JSONObject(body)
        return GitStatus(
            branch = json.textOrEmpty("branch").ifBlank { null },
            detached = json.getBoolean("detached"),
            staged = json.getInt("staged"),
            conflicted = json.getInt("conflicted"),
            changed = json.getInt("changed")
        )
    }

    suspend fun changes(path: String): List<GitChange> {
        val files = JSONObject(get("review/list", "path" to path)).getJSONArray("files")
        return (0 until files.length()).map { index ->
            val file = files.getJSONObject(index)
            GitChange(
                path = file.getString("path"),
                status = file.getString("status"),
                staged = file.getBoolean("staged"),
                added = file.getInt("added"),
                removed = file.getInt("removed")
            )
        }
    }

    suspend fun diff(path: String, file: GitChange): String {
        val working = JSONObject(get("file-diff", "path" to path, "file" to file.path)).getString("diff")
        if (!file.staged) return working
        val staged = JSONObject(
            get("review/diff", "path" to path, "file" to file.path, "staged" to "true")
        ).getString("diff")
        return when {
            staged.isBlank() || staged == working -> working
            working.isBlank() -> "已暂存\n$staged"
            else -> "工作区与上一提交的差异\n$working\n\n已暂存\n$staged"
        }
    }

    suspend fun stageAll(path: String) {
        post("stage", JSONObject().put("path", path))
    }

    suspend fun commit(path: String, message: String) {
        post("commit", JSONObject().put("path", path).put("message", message).put("push", false))
    }

    private suspend fun get(route: String, vararg query: Pair<String, String>): String =
        dashboard.authenticatedRequest("/api/git/$route", { url ->
            val target = url.newBuilder()
            for ((name, value) in query) target.addQueryParameter(name, value)
            Request.Builder().url(target.build()).build()
        }) { response ->
            response.body?.string() ?: throw IOException("服务器未返回 Git 数据")
        }

    private suspend fun post(route: String, payload: JSONObject) {
        val result = dashboard.authenticatedRequest("/api/git/review/$route", { url ->
            val body = payload.toString().toRequestBody("application/json".toMediaType())
            Request.Builder().url(url).post(body).build()
        }) { response ->
            JSONObject(response.body?.string() ?: throw IOException("服务器未确认 Git 操作"))
        }
        if (!result.optBoolean("ok")) throw IOException("服务器未确认 Git 操作")
    }
}
