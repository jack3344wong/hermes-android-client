package com.personalhub.hermesclient.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Simple in-memory cookie jar (single-host dashboard session). */
class InMemoryCookieJar : CookieJar {
    private val cookies = mutableListOf<Cookie>()
    @Synchronized
    override fun saveFromResponse(url: HttpUrl, newCookies: List<Cookie>) {
        newCookies.forEach { nc -> cookies.removeAll { it.name == nc.name }; cookies.add(nc) }
    }
    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> = cookies.filter { it.matches(url) }
    @Synchronized
    fun clear() = cookies.clear()
}

data class ModelProvider(val slug: String, val displayName: String, val models: List<String>, val isCurrent: Boolean)
data class ModelInfo(val model: String, val provider: String)
data class SetModelResult(val ok: Boolean, val confirmRequired: Boolean, val confirmMessage: String?, val error: String?)
data class SessionInfo(
    val id: String,
    val title: String,
    val preview: String,
    val model: String,
    val lastActive: Double,
    val messageCount: Int,
    val isActive: Boolean
) {
    val displayName: String get() = title.ifBlank { preview.ifBlank { "未命名会话 · ${id.takeLast(8)}" } }
}
data class StoredMessage(val role: String, val text: String, val reasoning: String)
data class ProjectInfo(
    val id: String, val name: String, val primaryPath: String, val archived: Boolean,
    val folderCount: Int, val folders: List<String> = emptyList(), val description: String = ""
) {
    fun containsCwd(cwd: String): Boolean = (folders + primaryPath).any { path ->
        val base = path.trimEnd('/')
        base.isNotBlank() && (cwd == base || cwd.startsWith("$base/"))
    }
}

internal fun JSONObject.textOrEmpty(key: String): String = if (isNull(key)) "" else optString(key)

internal fun JSONObject.toProjectInfo(): ProjectInfo? {
    val id = textOrEmpty("id").ifBlank { textOrEmpty("slug") }
    if (id.isBlank()) return null
    val rows = optJSONArray("folders")
    val folders = buildList {
        if (rows != null) for (i in 0 until rows.length()) {
            val path = rows.optJSONObject(i)?.textOrEmpty("path").orEmpty()
            if (path.isNotBlank()) add(path)
        }
    }
    return ProjectInfo(
        id, textOrEmpty("name").ifBlank { textOrEmpty("slug").ifBlank { id } },
        textOrEmpty("primary_path"), optBoolean("archived"), folders.size, folders,
        textOrEmpty("description")
    )
}

/**
 * Client for the Hermes Dashboard management API (8443, basic-auth cookie session).
 * Provides session/project/model/file management — everything the /v1 chat API lacks.
 */
class DashboardApi(private val config: HermesConfig, private val profile: String) {

    internal val cookieJar = InMemoryCookieJar()
    private val client = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .addInterceptor { chain ->
            val request = chain.request()
            val path = request.url.encodedPath
            if (request.url.queryParameter("profile") != null || profile.isBlank() || !path.contains("/api/") || path.endsWith("/api/profiles") ||
                path.contains("/api/auth/")) {
                chain.proceed(request)
            } else {
                val url = request.url.newBuilder().setQueryParameter("profile", profile).build()
                chain.proceed(request.newBuilder().url(url).build())
            }
        }
        .followRedirects(false)
        .dns(LanDns(config))
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    // Default plugin provisioning alone can wait 120 seconds. Never replay creation on disconnect.
    private val provisionClient by lazy {
        client.newBuilder().retryOnConnectionFailure(false)
            .connectionPool(okhttp3.ConnectionPool(0, 1, TimeUnit.SECONDS))
            .readTimeout(210, TimeUnit.SECONDS).callTimeout(225, TimeUnit.SECONDS).build()
    }
    private val catalogClient = client.newBuilder().readTimeout(90, TimeUnit.SECONDS).build()
    private val jsonMediaType = "application/json".toMediaType()
    private val fileClient = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .build()

    @Volatile
    var loggedIn: Boolean = false
        private set
    private var loggedInBase: String? = null
    // 登录并发去重 + 失败退避：多个调用方同时 ensureLoggedIn 时只发一次登录请求；
    // 失败后短时间内不再重复请求，避免把服务端限流（每 IP 10 次/60 秒）放大成 429。
    private val loginMutex = Mutex()
    @Volatile private var loginFailureUntil: Long = 0L
    @Volatile private var lastLoginError: String? = null

    private fun base() = config.dashboardUrl.trimEnd('/')

    /** POST /auth/password-login. Returns null on success, error string on failure. */
    suspend fun login(username: String, password: String): String? =
        loginMutex.withLock { submitLogin(username, password) }

    private suspend fun submitLogin(username: String, password: String): String? = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("provider", "basic")
            put("username", username)
            put("password", password)
        }.toString().toRequestBody(jsonMediaType)
        try {
            val target = base()
            val req = Request.Builder().url(target + "/auth/password-login").post(body).build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val accepted = runCatching { JSONObject(resp.body?.string().orEmpty()).optBoolean("ok") }.getOrDefault(false)
                    if (accepted && cookieJar.loadForRequest(req.url).isNotEmpty()) {
                        loggedInBase = target
                        loggedIn = true
                        loginFailureUntil = 0L
                        lastLoginError = null
                        null
                    } else "登录响应缺少成功标记或会话 Cookie，请检查 Dashboard 地址"
                } else {
                    val message = when (resp.code) {
                        401 -> "用户名或密码错误，请核对 Dashboard 登录信息"
                        429 -> "登录尝试过于频繁，请约 1 分钟后再试"
                        in 300..399 -> "Dashboard 地址返回重定向（HTTP ${resp.code}），请填写最终地址"
                        else -> "登录失败 HTTP ${resp.code} ${resp.message}"
                    }
                    // 失败后退避：被限流等满一个窗口，其它短暂等待。
                    loginFailureUntil = System.currentTimeMillis() + if (resp.code == 429) 65_000L else 15_000L
                    lastLoginError = message
                    message
                }
            }
        } catch (e: Exception) {
            "登录失败: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    fun logout() { cookieJar.clear(); loggedIn = false; loggedInBase = null }

    /** POST /api/auth/ws-ticket (cookie auth) → single-use WS ticket. Returns (error, ticket). */
    suspend fun mintWsTicket(): Pair<String?, String?> = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(base() + "/api/auth/ws-ticket")
            .post("".toRequestBody(jsonMediaType)).build()
        try {
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string() ?: ""
                if (!resp.isSuccessful) return@withContext Pair("ws-ticket HTTP ${resp.code}: ${text.take(120)}", null)
                val t = try { JSONObject(text).optString("ticket") } catch (e: Exception) { "" }
                if (t.isBlank()) Pair("ws-ticket 空票据", null) else Pair(null, t)
            }
        } catch (e: Exception) {
            Pair("ws-ticket 失败: ${e.message ?: e.javaClass.simpleName}", null)
        }
    }

    /** GET a JSON endpoint. Returns Pair(errorOrNull, jsonObjectOrNull). */
    suspend fun getJson(path: String, http: OkHttpClient = client): Pair<String?, JSONObject?> = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(base() + path).get().build()
        try {
            http.newCall(req).execute().use { resp ->
                val text = resp.body?.string() ?: ""
                if (!resp.isSuccessful) return@withContext Pair("HTTP ${resp.code}: ${text.take(160)}", null)
                Pair(null, try { JSONObject(text) } catch (e: Exception) { null })
            }
        } catch (e: Exception) {
            Pair("请求失败: ${e.message ?: e.javaClass.simpleName}", null)
        }
    }

    /** POST a JSON body. Returns Pair(errorOrNull, jsonObjectOrNull). */
    suspend fun postJson(path: String, body: JSONObject): Pair<String?, JSONObject?> = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(base() + path)
            .post(body.toString().toRequestBody(jsonMediaType)).build()
        try {
            val http = if (path == "/api/profiles") provisionClient else client
            http.newCall(req).execute().use { resp ->
                val text = resp.body?.string() ?: ""
                if (!resp.isSuccessful) return@withContext Pair("HTTP ${resp.code}: ${text.take(160)}", null)
                Pair(null, try { JSONObject(text) } catch (e: Exception) { JSONObject() })
            }
        } catch (e: Exception) {
            Pair("请求失败: ${e.message ?: e.javaClass.simpleName}", null)
        }
    }

    /** Log in with stored credentials if not already. Returns null when logged in. */
    suspend fun ensureLoggedIn(): String? {
        if (loggedIn && loggedInBase == base()) return null
        if (!config.isDashConfigured) return "未配置 Dashboard 密码（请在设置页填写并登录）"
        // 退避期内直接返回上次的错误，不再发请求。
        if (System.currentTimeMillis() < loginFailureUntil) return lastLoginError ?: "登录失败，请稍后再试"
        // 单飞：并发调用时只让第一个真正登录，其余等锁后复用结果。
        return loginMutex.withLock {
            if (loggedIn && loggedInBase == base()) return@withLock null
            if (System.currentTimeMillis() < loginFailureUntil) return@withLock (lastLoginError ?: "登录失败，请稍后再试")
            submitLogin(config.dashUser, config.dashPass)
        }
    }

    /** Use the Dashboard session over HTTPS. Only auth rejection is retried. */
    internal suspend fun <T : Any> authenticatedRequest(
        path: String,
        request: (HttpUrl) -> Request,
        read: (Response) -> T
    ): T {
        val url = (base() + path).toHttpUrl()
        require(url.isHttps) { "Dashboard 需要 HTTPS 地址" }

        suspend fun attempt(): T? = withContext(Dispatchers.IO) {
            coroutineScope {
                val req = request(url)
                // A stale pooled connection can be retried for catalog reads, never replay writes.
                val call = (if (req.method == "GET" && path.startsWith("/api/") &&
                    path.substringBefore('?') in setOf("/api/skills","/api/config")) client else fileClient).newCall(req)
                val cancelCall = launch(start = CoroutineStart.UNDISPATCHED) {
                    try {
                        awaitCancellation()
                    } finally {
                        call.cancel()
                    }
                }
                try {
                    call.execute().use { response ->
                        when {
                            response.code == 401 -> null
                            !response.isSuccessful -> {
                                val body = response.peekBody(512).string()
                                val detail = runCatching { JSONObject(body).optString("detail") }.getOrNull()
                                throw IOException(listOfNotNull("Dashboard 请求失败（HTTP ${response.code}）", detail?.ifBlank { null }).joinToString(" "))
                            }
                            else -> read(response)
                        }
                    }
                } finally {
                    cancelCall.cancel()
                }
            }
        }

        ensureLoggedIn()?.let { throw IOException(it) }
        attempt()?.let { return it }
        logout()
        ensureLoggedIn()?.let { throw IOException(it) }
        return attempt() ?: throw IOException("Dashboard 登录已失效，请在设置中重新登录")
    }

    internal suspend fun skillSettings(target: String): JSONObject {
        require(target.isNotBlank())
        return authenticatedRequest("/api/config?include_defaults=false", { url ->
            Request.Builder().url(url.newBuilder().setQueryParameter("profile",target).build()).build()
        }) { response ->
            JSONObject(response.body!!.string()).optJSONObject("skills") ?: JSONObject()
        }
    }

    internal suspend fun updateSkills(target: String, patch: JSONObject) {
        require(target.isNotBlank())
        val body = JSONObject().put("profile",target).put("config",JSONObject().put("skills",patch))
        authenticatedRequest("/api/config", { url ->
            Request.Builder().url(url.newBuilder().setQueryParameter("profile",target).build())
                .put(body.toString().toRequestBody(jsonMediaType)).build()
        }) { response ->
            check(JSONObject(response.body!!.string()).optBoolean("ok")) { "服务器未确认技能设置" }
        }
    }

    suspend fun getInstalledSkills(target: String = profile): List<InstalledSkill> =
        authenticatedRequest("/api/skills", { url ->
            Request.Builder().url(if (target.isBlank()) url else url.newBuilder().setQueryParameter("profile",target).build()).build() }) { response ->
            val body = response.body?.string() ?: throw IOException("服务器未返回技能列表")
            JSONArray(body).installedSkills()
        }

    /** GET /api/model/options → providers with their model id lists. */
    suspend fun getModelProviders(refresh: Boolean = true, target: String = ""): Pair<String?, List<ModelProvider>> {
        val suffix = if (target.isBlank()) "" else "&profile=" + android.net.Uri.encode(target)
        val (err, json) = getJson("/api/model/options?refresh=$refresh$suffix", if (refresh) catalogClient else client)
        if (json == null) return Pair(err ?: "无数据", emptyList())
        val arr = json.optJSONArray("providers") ?: return Pair("服务器返回的模型目录格式异常", emptyList())
        val out = mutableListOf<ModelProvider>()
        for (i in 0 until arr.length()) {
            val p = arr.optJSONObject(i) ?: continue
            val slug = p.optString("slug")
            val name = p.optString("display_name").ifBlank {
                p.optString("label").ifBlank { p.optString("name").ifBlank { slug } }
            }
            val mArr = p.optJSONArray("models")
            val models = mutableListOf<String>()
            if (mArr != null) for (j in 0 until mArr.length()) {
                when (val m = mArr.opt(j)) {
                    is String -> models.add(m)
                    is JSONObject -> models.add(m.optString("id").ifBlank { m.optString("name") })
                }
            }
            val ids = models.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            if (slug.isNotBlank() && ids.isNotEmpty()) out.add(ModelProvider(slug, name, ids, p.optBoolean("is_current")))
        }
        return Pair(null, out)
    }

    /** GET /api/model/info → the active model + provider. */
    suspend fun getModelInfo(): ModelInfo? {
        val (_, json) = getJson("/api/model/info")
        return json?.let { ModelInfo(it.optString("model"), it.optString("provider")) }
    }

    /** GET /api/config → agent.reasoning_effort (best effort, "" if unset). */
    suspend fun getReasoningEffort(): String {
        val (_, json) = getJson("/api/config")
        return json?.optJSONObject("agent")?.optString("reasoning_effort")?.ifBlank { "" } ?: ""
    }

    /** POST /api/model/set. reasoningEffort=null leaves it unchanged. */
    suspend fun setModel(provider: String, model: String, reasoningEffort: String?, confirmExpensive: Boolean): SetModelResult {
        val body = JSONObject().apply {
            put("scope", "main")
            put("provider", provider)
            put("model", model)
            if (reasoningEffort != null) put("reasoning_effort", reasoningEffort)
            if (confirmExpensive) put("confirm_expensive_model", true)
        }
        val (err, json) = postJson("/api/model/set", body)
        if (err != null) return SetModelResult(false, false, null, err)
        if (json == null) return SetModelResult(true, false, null, null)
        val ok = json.optBoolean("ok", true)
        val confirmRequired = json.optBoolean("confirm_required", false)
        val confirmMessage = json.optString("confirm_message").ifBlank { null }
        return SetModelResult(ok, confirmRequired, confirmMessage, if (!ok && !confirmRequired) "设置失败" else null)
    }

    /** DELETE a JSON endpoint. Returns error string or null on success. */
    suspend fun deleteJson(path: String): String? = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(base() + path).delete().build()
        try {
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) null else "HTTP ${resp.code} ${resp.message}"
            }
        } catch (e: Exception) {
            "请求失败: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    /** GET /api/sessions?order=recent → recent sessions (newest first). */
    suspend fun getSessions(limit: Int = 50, cwdPrefix: String? = null): Pair<String?, List<SessionInfo>> {
        var path = "/api/sessions?limit=$limit&order=recent"
        if (!cwdPrefix.isNullOrBlank()) path += "&cwd_prefix=" + java.net.URLEncoder.encode(cwdPrefix, "UTF-8")
        val (err, json) = getJson(path)
        if (json == null) return Pair(err ?: "无数据", emptyList())
        val arr = json.optJSONArray("sessions") ?: return Pair(null, emptyList())
        val out = mutableListOf<SessionInfo>()
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            val id = s.optString("id").ifBlank { s.optString("session_id") }
            if (id.isBlank()) continue
            out.add(
                SessionInfo(
                    id = id,
                    title = s.textOrEmpty("title"),
                    preview = s.textOrEmpty("preview"),
                    model = s.textOrEmpty("model"),
                    lastActive = s.optDouble("last_active", s.optDouble("started_at", 0.0)),
                    messageCount = s.optInt("message_count", 0),
                    isActive = s.optBoolean("is_active", false)
                )
            )
        }
        return Pair(null, out)
    }

    /** GET /api/sessions/{id}/messages → user/assistant history (hidden rows skipped). */
    suspend fun getSessionMessages(id: String): Pair<String?, List<StoredMessage>> {
        val (err, json) = getJson("/api/sessions/$id/messages?inline_images=false")
        if (json == null) return Pair(err ?: "无数据", emptyList())
        val arr = json.optJSONArray("messages") ?: return Pair(null, emptyList())
        val out = mutableListOf<StoredMessage>()
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            if (m.optString("display_kind") == "hidden") continue
            val role = m.optString("role")
            if (role != "user" && role != "assistant") continue
            val rawText = if (!m.isNull("display_content")) contentToText(m.opt("display_content"))
                       else contentToText(m.opt("content"))
            val text = if (role == "user") displaySkillInvocation(
                rawText, m.optJSONObject("display_metadata")?.textOrEmpty("title_preview").orEmpty()
            ) else rawText
            val reasoning = m.optString("reasoning").ifBlank { m.optString("reasoning_content") }
            if (text.isBlank() && reasoning.isBlank()) continue
            out.add(StoredMessage(role, text, reasoning))
        }
        return Pair(null, out)
    }

    /** GET /api/sessions/{id} → the session's recorded cwd (null when unset). */
    suspend fun getSessionCwd(id: String): String? {
        val (_, json) = getJson("/api/sessions/$id")
        return json?.textOrEmpty("cwd")?.ifBlank { null }
    }

    /** GET /api/sessions/{id} → the server's display title (title, else preview, else null). */
    suspend fun getSessionTitle(id: String): String? {
        val (_, json) = getJson("/api/sessions/$id")
        val title = json?.textOrEmpty("title").orEmpty()
        val preview = json?.textOrEmpty("preview").orEmpty()
        return title.ifBlank { preview }.ifBlank { null }
    }

    /** DELETE /api/sessions/{id} — needs a revision fence + request_id or the server returns 409. */
    suspend fun deleteSession(id: String): String? {
        val (snapErr, snap) = getJson("/api/sessions/$id/mutation-snapshot")
        if (snap == null) return snapErr ?: "无法获取会话版本信息"
        val revision = snap.optInt("runtime_revision", 0)
        val gen = if (snap.isNull("runtime_generation")) null else snap.optInt("runtime_generation")
        val reqId = java.util.UUID.randomUUID().toString()
        val sb = StringBuilder("/api/sessions/$id?request_id=$reqId&expected_revision=$revision")
        if (gen != null) sb.append("&expected_generation=$gen")
        return deleteJson(sb.toString())
    }

    /** GET /api/chat/workspaces → named projects (multi-folder workspaces). */
    suspend fun getProjects(): Pair<String?, List<ProjectInfo>> {
        val (err, json) = getJson("/api/chat/workspaces")
        if (json == null) return Pair(err ?: "无数据", emptyList())
        val arr = json.optJSONArray("projects") ?: return Pair(null, emptyList())
        return Pair(null, (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.toProjectInfo() })
    }

    /** Flatten a stored message content (String or list of parts) to plain text. */
    private fun contentToText(any: Any?): String = when (any) {
        null -> ""
        is String -> any
        is org.json.JSONArray -> buildString {
            for (i in 0 until any.length()) {
                when (val part = any.opt(i)) {
                    is String -> append(part)
                    is JSONObject -> {
                        val t = part.optString("text")
                        if (t.isNotBlank()) append(t)
                        else when (part.optString("type")) {
                            "image", "image_url" -> append("[图片]")
                            "tool_use", "tool_call" -> append("[工具调用]")
                            "tool_result" -> append("[工具结果]")
                        }
                    }
                }
            }
        }
        is JSONObject -> any.optString("text")
        else -> any.toString()
    }
}
