package com.personalhub.hermesclient.ui.chat

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.personalhub.hermesclient.data.DashboardApi
import com.personalhub.hermesclient.data.DashboardFiles
import com.personalhub.hermesclient.data.GatewayApi
import com.personalhub.hermesclient.data.HermesApi
import com.personalhub.hermesclient.data.HermesConfig
import com.personalhub.hermesclient.data.LanDns
import com.personalhub.hermesclient.data.ModelInfo
import com.personalhub.hermesclient.data.ModelProvider
import com.personalhub.hermesclient.data.ProjectInfo
import com.personalhub.hermesclient.data.SetModelResult
import com.personalhub.hermesclient.data.SkillCommand
import com.personalhub.hermesclient.data.SessionInfo
import com.personalhub.hermesclient.data.StreamEvent
import com.personalhub.hermesclient.data.skillCommands
import com.personalhub.hermesclient.data.skillInvocation
import com.personalhub.hermesclient.data.toProjectInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.json.JSONArray
import java.io.IOException

class ChatViewModel(app: Application) : AndroidViewModel(app) {

    val config = HermesConfig(app)
    private val api = HermesApi(config)
    val dashboardApi = DashboardApi(config)
    val files = DashboardFiles(dashboardApi)
    private var gatewayApi: GatewayApi? = null
    private val gatewayLock = Mutex()
    private var liveSessionId: String? = null
    private var draftStoredId: String? = null

    private val _messages = MutableStateFlow<List<MessageUi>>(emptyList())
    val messages: StateFlow<List<MessageUi>> = _messages.asStateFlow()

    private val _isStreaming = MutableStateFlow(false)
    val isStreaming: StateFlow<Boolean> = _isStreaming.asStateFlow()
    private val _attachment = MutableStateFlow<ChatAttachment?>(null)
    val attachment: StateFlow<ChatAttachment?> = _attachment.asStateFlow()
    private val _uploading = MutableStateFlow(false)
    val uploading: StateFlow<Boolean> = _uploading.asStateFlow()
    private var uploadedPath: String? = null

    private val _modelProviders = MutableStateFlow<List<ModelProvider>>(emptyList())
    val modelProviders: StateFlow<List<ModelProvider>> = _modelProviders.asStateFlow()
    private val _currentModel = MutableStateFlow<ModelInfo?>(null)
    val currentModel: StateFlow<ModelInfo?> = _currentModel.asStateFlow()
    private val _currentEffort = MutableStateFlow("")
    val currentEffort: StateFlow<String> = _currentEffort.asStateFlow()
    private val _modelLoading = MutableStateFlow(false)
    val modelLoading: StateFlow<Boolean> = _modelLoading.asStateFlow()

    private val _currentSessionId = MutableStateFlow<String?>(null)
    val currentSessionId: StateFlow<String?> = _currentSessionId.asStateFlow()
    private val _currentSessionTitle = MutableStateFlow<String?>(null)
    val currentSessionTitle: StateFlow<String?> = _currentSessionTitle.asStateFlow()
    private val _sessions = MutableStateFlow<List<SessionInfo>>(emptyList())
    val sessions: StateFlow<List<SessionInfo>> = _sessions.asStateFlow()
    private val _projects = MutableStateFlow<List<ProjectInfo>>(emptyList())
    val projects: StateFlow<List<ProjectInfo>> = _projects.asStateFlow()
    private val _currentProject = MutableStateFlow<ProjectInfo?>(null)
    val currentProject: StateFlow<ProjectInfo?> = _currentProject.asStateFlow()
    private val _sessionCwd = MutableStateFlow<String?>(null)
    val sessionCwd: StateFlow<String?> = _sessionCwd.asStateFlow()

    private var job: Job? = null
    private var counter = 0L
    private var sessionsQuery = 0L

    fun setAttachment(attachment: ChatAttachment?) {
        if (_isStreaming.value) return
        _attachment.value = attachment
        uploadedPath = null
    }

    fun sendMessage(text: String, onSubmitted: () -> Unit = {}) {
        val trimmed = text.trim()
        val attachment = _attachment.value
        if (trimmed == "/" || (trimmed.isEmpty() && attachment == null) || _isStreaming.value) return
        if (!config.isDashConfigured) {
            val err = MessageUi(counter++, "assistant", "", "", emptyList(), false,
                "请先在设置里填写 Dashboard 密码并登录，才能使用会话工作目录。")
            _messages.update { it + err }
            return
        }

        val userMsg = MessageUi(counter++, "user", trimmed, "", emptyList(), false, null, attachment?.name)
        val assistantMsg = MessageUi(counter++, "assistant", "", "", emptyList(), true, null)
        _messages.update { it + userMsg + assistantMsg }
        _isStreaming.value = true

        job = viewModelScope.launch {
            try {
                sendViaGateway(trimmed, assistantMsg.id, attachment, onSubmitted)?.let { error ->
                    applyEvent(assistantMsg.id, StreamEvent.Error(error))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                liveSessionId = null
                applyEvent(assistantMsg.id, StreamEvent.Error(e.message ?: "发送失败"))
            }
            _isStreaming.value = false
        }
    }

    suspend fun availableSkillCommands(): List<SkillCommand> {
        val gateway = connectedGateway()
        return skillCatalog(gateway, liveSessionId)
    }

    private suspend fun skillCatalog(gateway: GatewayApi, sessionId: String?): List<SkillCommand> {
        val params = JSONObject()
        sessionId?.let { params.put("session_id", it) }
        return gateway.request("commands.catalog", params).skillCommands()
    }

    fun stopStreaming() {
        job?.cancel()
        job = null
        liveSessionId = null
        _isStreaming.value = false
        _uploading.value = false
        _messages.update { list ->
            list.map { if (it.streaming) it.endStreaming() else it }
        }
    }

    fun clearChat() {
        newSession()
    }

    /** Probe GET /v1/models; returns null on success or an error string. */
    suspend fun testConnection(): String? = api.testConnection()

    /**
     * Log in to the Dashboard management API (8443).
     *
     * [passwordInput] may be empty: an empty field reuses the password already stored, so editing
     * other settings never overwrites the credential. Returns null on success.
     */
    suspend fun loginDashboard(username: String, passwordInput: String): String? {
        val user = username.trim()
        if (user.isEmpty()) return "请先填写 Dashboard 用户名"
        val password = passwordInput.ifEmpty { config.dashPass }
        if (password.isEmpty()) return "请先输入 Dashboard 密码"
        if (!config.saveDashboardCredentials(user, passwordInput)) return "Dashboard 登录信息保存失败，请重试"
        return dashboardApi.login(user, password)
    }

    /** Load model list + current model + reasoning effort. Returns error or null. */
    suspend fun loadModels(): String? {
        if (!_modelLoading.compareAndSet(false, true)) return null
        try {
            dashboardApi.ensureLoggedIn()?.let { return it }
            val (error, providers) = dashboardApi.getModelProviders()
            if (error == null) {
                _modelProviders.value = providers
            } else if (_modelProviders.value.isEmpty()) {
                _modelProviders.value = dashboardApi.getModelProviders(refresh = false).second
            }
            dashboardApi.getModelInfo()?.let { _currentModel.value = it }
            _currentEffort.value = dashboardApi.getReasoningEffort()
            return error?.let { "刷新模型目录失败：$it" }
        } finally {
            _modelLoading.value = false
        }
    }

    suspend fun applyModel(provider: String, model: String, confirm: Boolean): SetModelResult {
        val r = dashboardApi.setModel(provider, model, null, confirm)
        if (r.ok && !r.confirmRequired) _currentModel.value = ModelInfo(model, provider)
        return r
    }

    suspend fun applyEffort(level: String): SetModelResult {
        val cur = _currentModel.value ?: return SetModelResult(false, false, null, "请先加载模型信息")
        val r = dashboardApi.setModel(cur.provider, cur.model, level, false)
        if (r.ok) _currentEffort.value = level
        return r
    }

    /** Load recent sessions, optionally filtered by a project's cwd prefix. */
    suspend fun loadSessions(cwdPrefix: String? = null): String? = loadSessionFolders(listOf(cwdPrefix))

    suspend fun loadProjectSessions(project: ProjectInfo): String? =
        loadSessionFolders((project.folders + project.primaryPath).filter { it.isNotBlank() }.distinct())

    private suspend fun loadSessionFolders(folders: List<String?>): String? {
        val query = ++sessionsQuery
        val loginErr = dashboardApi.ensureLoggedIn()
        if (loginErr != null) return loginErr
        val results = coroutineScope {
            folders.map { path -> async { dashboardApi.getSessions(50, path) } }.awaitAll()
        }
        if (query != sessionsQuery) return null
        _sessions.value = results.singleOrNull()?.second
            ?: results.flatMap { it.second }.distinctBy { it.id }.sortedByDescending { it.lastActive }.take(50)
        return results.firstNotNullOfOrNull { it.first }
    }

    /** Load the project (multi-folder workspace) list. */
    suspend fun loadProjects(): String? {
        val loginErr = dashboardApi.ensureLoggedIn()
        if (loginErr != null) return loginErr
        val (err, list) = dashboardApi.getProjects()
        if (err == null) publishProjects(list)
        return err
    }

    /** Prefer the most specific registered workspace for a historical session. */
    private fun matchProjectByCwd(cwd: String?): ProjectInfo? {
        if (cwd.isNullOrBlank()) return null
        val standalone = config.workspace
        if (standalone.isNotBlank() && (cwd == standalone || cwd.startsWith("$standalone/"))) return null
        return _projects.value.flatMap { project ->
            (project.folders + project.primaryPath).map { it.trimEnd('/') to project }
        }.filter { (path, _) -> path.isNotBlank() && (cwd == path || cwd.startsWith("$path/")) }
            .maxByOrNull { (path, _) -> path.length }?.second
    }

    private fun publishProjects(projects: List<ProjectInfo>) {
        val previous = _currentProject.value
        _projects.value = projects.filterNot { it.archived }
        if (previous == null) return
        val updated = _projects.value.firstOrNull { it.id == previous.id }
        if (_currentSessionId.value == null && previous.primaryPath != updated?.primaryPath) {
            liveSessionId = null
            draftStoredId = null
            uploadedPath = null
            _sessionCwd.value = null
        }
        _currentProject.value = if (_currentSessionId.value != null &&
            _sessionCwd.value?.let { updated?.containsCwd(it) } == false) {
            matchProjectByCwd(_sessionCwd.value)
        } else updated
    }

    suspend fun createProject(name: String, description: String, path: String): String? =
        projectOperation { gateway ->
            val directory = verifyProjectDirectory(path)
            val project = gateway.request("projects.create", JSONObject()
                .put("name", name.trim())
                .put("description", description.trim())
                .put("folders", JSONArray().put(directory))
                .put("primary_path", directory)).readProject()
            publishProjects(_projects.value + project)
            selectProject(project)
        }

    suspend fun updateProject(id: String, name: String?, description: String?): String? {
        if (name == null && description == null) return null
        return projectOperation { gateway ->
            val params = JSONObject().put("id", id)
            name?.let { params.put("name", it.trim()) }
            description?.let { params.put("description", it.trim()) }
            val project = gateway.request("projects.update", params).readProject()
            publishProject(project)
        }
    }

    suspend fun addProjectFolder(id: String, path: String, replace: String? = null): String? =
        projectOperation { gateway ->
            val directory = verifyProjectDirectory(path)
            val previous = gateway.request("projects.get", JSONObject().put("id", id)).readProject()
            if (replace == directory) return@projectOperation
            require(replace == null || replace in previous.folders) { "目录已被其他客户端移除，请重新打开项目" }
            val makePrimary = replace != null && replace == previous.primaryPath
            val attached = gateway.request("projects.add_folder", JSONObject()
                .put("id", id).put("path", directory).put("is_primary", makePrimary)).readProject()
            publishProject(attached)
            if (replace != null) {
                check(directory in attached.folders && (!makePrimary || attached.primaryPath == directory)) {
                    "服务器未确认新目录，旧目录仍在项目中"
                }
                val removed = gateway.request("projects.remove_folder", JSONObject()
                    .put("id", id).put("path", replace)).readProject()
                publishProject(removed)
            }
        }

    suspend fun changeProjectFolder(id: String, path: String, remove: Boolean): String? =
        projectOperation { gateway ->
            val method = if (remove) "projects.remove_folder" else "projects.set_primary"
            val project = gateway.request(method, JSONObject().put("id", id).put("path", path)).readProject()
            publishProject(project)
            check(if (remove) path !in project.folders else project.primaryPath == path) { "服务器未确认目录变更" }
        }

    suspend fun deleteProject(id: String): String? = projectOperation { gateway ->
        gateway.request("projects.delete", JSONObject().put("id", id))
        publishProjects(_projects.value.filterNot { it.id == id })
    }

    private suspend fun verifyProjectDirectory(path: String): String {
        val directory = files.projectDirectory(path)
        val standalone = config.workspace
        require(directory.startsWith('/') && directory != "/" &&
            (standalone.isBlank() || (directory != standalone && !directory.startsWith("$standalone/")))) {
            "请选择独立的项目目录，非项目会话目录已保留"
        }
        return directory
    }

    private fun JSONObject.readProject(): ProjectInfo =
        optJSONObject("project")?.toProjectInfo() ?: throw IOException("服务器未返回项目")

    /**
     * 从服务器重新拉取当前会话的全部消息。
     * 用于 WebSocket 中途断连后取回服务器已经完成、但没能推回手机的回复。
     * 服务器若仍在处理上一轮，拉到的只是已完成的历史，稍后再次刷新即可。
     */
    suspend fun refreshSession(): String? {
        val id = _currentSessionId.value ?: draftStoredId ?: return "暂无可刷新的会话"
        return openSession(id)
    }

    private fun publishProject(project: ProjectInfo) {
        val current = _projects.value
        publishProjects(if (current.any { it.id == project.id }) {
            current.map { if (it.id == project.id) project else it }
        } else current + project)
    }

    private suspend fun projectOperation(operation: suspend (GatewayApi) -> Unit): String? {
        if (_isStreaming.value) return "请等待当前回复结束，再修改项目"
        return try {
            operation(connectedGateway())
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadProjects()
            e.message ?: "项目操作失败"
        }
    }

    /** Open a session: load its history into the chat and make it current. */
    suspend fun openSession(id: String): String? {
        val loginErr = dashboardApi.ensureLoggedIn()
        if (loginErr != null) return loginErr
        val (err, msgs) = dashboardApi.getSessionMessages(id)
        if (err != null) return err
        if (_projects.value.isEmpty()) {
            _projects.value = dashboardApi.getProjects().second
        }
        val cwd = dashboardApi.getSessionCwd(id)
        val project = matchProjectByCwd(cwd)
        if (_isStreaming.value) stopStreaming()
        _messages.value = msgs.map { sm ->
            MessageUi(counter++, sm.role, sm.text, sm.reasoning, emptyList(), false, null)
        }
        _currentSessionId.value = id
        _currentSessionTitle.value = _sessions.value.firstOrNull { it.id == id }?.displayName
            ?: msgs.firstOrNull { it.role == "user" }?.text
                ?.lineSequence()?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }?.take(40)
        _sessionCwd.value = cwd
        liveSessionId = null
        draftStoredId = null
        setAttachment(null)
        _currentProject.value = project
        return null
    }

    /** Start a fresh conversation; the server assigns a session id on the next turn. */
    fun newSession() {
        if (_isStreaming.value) stopStreaming()
        _messages.value = emptyList()
        _currentSessionId.value = null
        _currentSessionTitle.value = null
        _sessionCwd.value = null
        liveSessionId = null
        draftStoredId = null
        setAttachment(null)
    }

    /** Set the working project; new chats are created in its directory (cwd). */
    fun selectProject(project: ProjectInfo?) {
        if (_currentProject.value?.id != project?.id) newSession()
        _currentProject.value = project
    }

    /** Delete a session; clears the chat if it was the open one. */
    suspend fun deleteSession(id: String): String? {
        val loginErr = dashboardApi.ensureLoggedIn()
        if (loginErr != null) return loginErr
        val err = dashboardApi.deleteSession(id)
        if (err == null) {
            sessionsQuery++
            _sessions.value = _sessions.value.filterNot { it.id == id }
            if (_currentSessionId.value == id) newSession()
        }
        return err
    }

    /**
     * Send a turn over the gateway WebSocket (the only channel that can carry a project cwd).
     * Returns a setup error before prompt.submit; null means the turn was handled here.
     */
    private suspend fun sendViaGateway(
        text: String,
        assistantId: Long,
        attachment: ChatAttachment?,
        onSubmitted: () -> Unit
    ): String? {
        val gateway: GatewayApi
        val sid: String
        try {
            gateway = connectedGateway()

            sid = liveSessionId ?: run {
                val existing = _currentSessionId.value
                val response = if (existing == null) {
                    val cwd = _currentProject.value?.primaryPath ?: config.workspace
                    if (cwd.isBlank()) return "请在设置中填写非项目工作目录，或选择已有项目"
                    val params = JSONObject().put("cwd", cwd).put("cwd_explicit", true)
                    val created = gateway.request("session.create", params)
                    if (created.optJSONObject("info")?.optString("cwd") != cwd) {
                        return "服务器未确认工作目录：$cwd"
                    }
                    _sessionCwd.value = cwd
                    created
                } else {
                    val params = JSONObject()
                        .put("session_id", existing)
                        .put("omit_messages", true)
                        .put("inline_images", false)
                    gateway.request("session.resume", params, 30_000)
                }
                if (response.optBoolean("running")) return "会话仍在执行任务，请稍后再试"
                val liveId = response.optString("session_id").ifBlank { return "服务器未返回活动会话 ID" }
                val storedId = response.optString(if (existing == null) "stored_session_id" else "resumed")
                if (existing == null) draftStoredId = storedId.ifBlank { liveId }
                else _currentSessionId.value = storedId.ifBlank { existing }
                liveSessionId = liveId
                liveId
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return e.message ?: "会话连接失败"
        }

        val invocation = skillInvocation(text)
        if (invocation != null) {
            try {
                check(skillCatalog(gateway, sid).any { it.command.equals(invocation.command, ignoreCase = true) }) {
                    "技能 ${invocation.command} 当前不可调用，请输入 / 从列表选择"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                applyEvent(assistantId, StreamEvent.Error(e.message ?: "无法查找技能"))
                return null
            }
        }

        val instruction = invocation?.argument ?: text
        val input = if (attachment == null) instruction else {
            val path = uploadedPath ?: run {
                val root = _currentProject.value?.primaryPath ?: config.workspace
                _uploading.value = true
                try {
                    files.upload(root, "${root.trimEnd('/')}/收件", attachment.name, attachment.mimeType,
                        attachment.size, attachment.openInput).path.also { uploadedPath = it }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    applyEvent(assistantId, StreamEvent.Error(e.message ?: "附件上传失败"))
                    return null
                } finally {
                    _uploading.value = false
                }
            }
            listOf(instruction, "本条消息的服务器附件：$path").filter { it.isNotBlank() }.joinToString("\n")
        }
        val prompt = if (invocation == null) input else {
            try {
                val directive = gateway.request("command.dispatch", JSONObject()
                    .put("session_id", sid)
                    .put("name", invocation.command.removePrefix("/"))
                    .put("arg", input))
                check(directive.optString("type") == "skill" && !directive.isNull("message")) {
                    "服务器未返回技能调用内容"
                }
                directive.getString("message").also { check(it.isNotBlank()) { "技能调用内容为空" } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                applyEvent(assistantId, StreamEvent.Error(e.message ?: "技能调用失败"))
                return null
            }
        }

        coroutineScope {
            val done = CompletableDeferred<Unit>()
            val collector = launch(start = CoroutineStart.UNDISPATCHED) {
                gateway.events.collect { event ->
                    if (event.optString("session_id") == sid && !done.isCompleted &&
                        applyGatewayEvent(assistantId, event)
                    ) {
                        done.complete(Unit)
                    }
                }
            }
            try {
                draftStoredId?.let { _currentSessionId.value = it }
                draftStoredId = null
                val params = JSONObject().put("session_id", sid).put("text", prompt)
                if (invocation != null) params.put("title_preview", text.take(1000))
                val receipt = gateway.request("prompt.submit", params)
                _attachment.value = null
                uploadedPath = null
                onSubmitted()
                when {
                    receipt.optBoolean("voice_stopped") -> applyEvent(assistantId, StreamEvent.Done)
                    receipt.optString("status") in setOf("queued", "steered", "redirected") -> {
                        liveSessionId = null
                        applyEvent(assistantId, StreamEvent.Error("服务器已接收消息，但当前会话已有任务在运行。请稍后重新打开会话查看结果。"))
                    }
                    else -> {
                        val settled = withTimeoutOrNull(600_000) {
                            select {
                                done.onAwait { true }
                                gateway.disconnected.onAwait {
                                    applyEvent(assistantId, StreamEvent.Error("$it，发送结果未知。请先检查服务器会话。"))
                                    true
                                }
                            }
                        }
                        if (settled == null) {
                            liveSessionId = null
                            applyEvent(assistantId, StreamEvent.Error("等待服务器结果超时。请先检查服务器会话。"))
                        }
                    }
                }
            } finally {
                collector.cancel()
            }
        }
        // A brand-new session is only titled by the server after its first turn settles.
        if (_currentSessionTitle.value.isNullOrBlank()) {
            _currentSessionTitle.value = _currentSessionId.value?.let { dashboardApi.getSessionTitle(it) }
                ?: text.lineSequence().firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }?.take(40)
        }
        return null
    }

    private suspend fun connectedGateway(): GatewayApi = gatewayLock.withLock {
        val base = config.dashboardUrl.trimEnd('/')
        val active = gatewayApi
        if (active != null && active.base == base && active.isConnected) return@withLock active
        active?.close()
        liveSessionId = null
        dashboardApi.ensureLoggedIn()?.let { throw IOException(it) }
        val (error, ticket) = dashboardApi.mintWsTicket()
        if (ticket == null) throw IOException(error ?: "无法获取 WS 票据")
        GatewayApi(base, dashboardApi.cookieJar, LanDns(config)).also {
            it.connect(ticket)?.let { message -> throw IOException(message) }
            gatewayApi = it
        }
    }

    /** Returns true for a terminal event on the current turn. */
    private fun applyGatewayEvent(id: Long, event: JSONObject): Boolean {
        val payload = event.optJSONObject("payload") ?: return false
        val text = if (payload.isNull("text")) "" else payload.optString("text")
        when (event.optString("type")) {
            "message.delta" -> if (text.isNotEmpty()) applyEvent(id, StreamEvent.Content(text))
            "message.interim" -> if (text.isNotEmpty() && !payload.optBoolean("already_streamed")) {
                applyEvent(id, StreamEvent.Content(text))
            }
            "reasoning.delta", "thinking.delta" -> if (text.isNotEmpty()) applyEvent(id, StreamEvent.Reasoning(text))
            "tool.start" -> applyEvent(id, StreamEvent.ToolStart(
                payload.optString("name", "tool"), "🔧", payload.optString("context"), payload.optString("tool_id")
            ))
            "tool.complete" -> applyEvent(id, StreamEvent.ToolEnd(payload.optString("tool_id"), "completed"))
            "message.complete" -> {
                val reply = _messages.value.firstOrNull { it.id == id }
                if (text.isNotBlank() && reply?.text.isNullOrBlank()) applyEvent(id, StreamEvent.Content(text))
                when (payload.optString("status")) {
                    "error" -> applyEvent(id, StreamEvent.Error(payload.optString("error").ifBlank { "服务器执行失败" }))
                    "interrupted" -> applyEvent(id, StreamEvent.Error("服务器已中断本轮任务"))
                    else -> applyEvent(id, StreamEvent.Done)
                }
                return true
            }
            "error" -> {
                applyEvent(id, StreamEvent.Error(payload.optString("message").ifBlank { "服务器执行失败" }))
                return true
            }
        }
        return false
    }

    override fun onCleared() {
        gatewayApi?.close()
        super.onCleared()
    }

    private fun applyEvent(id: Long, event: StreamEvent) {
        _messages.update { list ->
            list.map { m ->
                if (m.id != id) m
                else when (event) {
                    is StreamEvent.Reasoning -> m.copy(reasoning = m.reasoning + event.text)
                    is StreamEvent.Content -> m.copy(text = m.text + event.text)
                    is StreamEvent.ToolStart -> m.copy(
                        tools = m.tools + ToolCallUi(event.id, event.tool, event.emoji, event.label, "running")
                    )
                    is StreamEvent.ToolEnd -> m.copy(
                        tools = m.tools.map { t -> if (t.id == event.id) t.copy(status = event.status) else t }
                    )
                    is StreamEvent.Done -> m.endStreaming()
                    is StreamEvent.Error -> m.endStreaming().copy(error = event.message)
                    is StreamEvent.SessionId -> m
                }
            }
        }
    }

    private fun MessageUi.endStreaming() = copy(
        streaming = false,
        tools = tools.map { if (it.status == "running") it.copy(status = "unknown") else it }
    )
}
