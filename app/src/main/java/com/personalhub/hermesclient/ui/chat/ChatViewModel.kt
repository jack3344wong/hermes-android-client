package com.personalhub.hermesclient.ui.chat

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.personalhub.hermesclient.data.DashboardApi
import com.personalhub.hermesclient.data.DashboardGit
import com.personalhub.hermesclient.data.DashboardFiles
import com.personalhub.hermesclient.data.GatewayApi
import com.personalhub.hermesclient.data.GatewayRpcException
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
import com.personalhub.hermesclient.data.displaySkillInvocation
import com.personalhub.hermesclient.data.skillCommands
import com.personalhub.hermesclient.data.leadingSkills
import com.personalhub.hermesclient.data.MAX_STACKED_SKILLS
import com.personalhub.hermesclient.data.toProjectInfo
import com.personalhub.hermesclient.data.textOrEmpty
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import org.json.JSONArray
import java.io.IOException
import java.util.UUID

class ChatViewModel(app: Application) : AndroidViewModel(app) {

    val config = HermesConfig(app)
    private val api = HermesApi(config)
    val profile = config.selectedProfile
    val dashboardApi = DashboardApi(config, profile)
    val git = DashboardGit(dashboardApi)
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

    private val scopeKey = JSONArray(listOf(config.dashboardUrl, config.dashUser, profile)).toString()
    private val serverScopeKey = JSONArray(listOf(config.dashboardUrl.trimEnd('/'), config.dashUser)).toString()
    private val uiState = app.getSharedPreferences("chat_session", Application.MODE_PRIVATE)
    private val provisionStore = AgentProvisionStore(app, config.dashboardUrl, config.dashUser)
    private val _agentLabel = MutableStateFlow(loadCachedAgentLabel())
    val agentLabel: StateFlow<String> = _agentLabel.asStateFlow()
    private val _agentPhoto = MutableStateFlow<android.graphics.Bitmap?>(null)
    val agentPhoto: StateFlow<android.graphics.Bitmap?> = _agentPhoto.asStateFlow()
    private val _agentTask = MutableStateFlow(provisionStore.load())
    internal val agentTask: StateFlow<PendingAgentTask?> = _agentTask.asStateFlow()
    private val _agentRosterRevision = MutableStateFlow(0)
    val agentRosterRevision: StateFlow<Int> = _agentRosterRevision.asStateFlow()
    private var agentTaskJob: Job? = null
    private val agentTaskLock = Mutex()
    private val _agentTaskRunning = MutableStateFlow(false)
    internal val agentTaskRunning: StateFlow<Boolean> = _agentTaskRunning.asStateFlow()
    private val _interaction = MutableStateFlow<Interaction?>(null)
    val interaction: StateFlow<Interaction?> = _interaction.asStateFlow()
    private val _runningStatus = MutableStateFlow<RunningStatus>(RunningStatus.Hidden)
    val runningStatus: StateFlow<RunningStatus> = _runningStatus.asStateFlow()
    private val hiddenKey = "hiddenProjects:" + JSONArray(listOf(
        config.dashboardUrl.trimEnd('/'), config.dashUser, profile.ifBlank { "default" }
    ))
    private var hiddenIds = uiState.getStringSet(hiddenKey, emptySet()).orEmpty().toSet()
    private var serverProjects = emptyList<ProjectInfo>()
    private val _hiddenProjects = MutableStateFlow<List<ProjectInfo>>(emptyList())
    val hiddenProjects = _hiddenProjects.asStateFlow()

    // Local visibility only. Always retain the complete roster for refresh and restoration.
    fun setProjectHidden(id: String, hidden: Boolean): Boolean {
        val selected = _currentProject.value?.id == id
        if (hidden && selected && _isStreaming.value) return false
        if (hidden && selected) selectProject(null)
        hiddenIds = if (hidden) hiddenIds + id else hiddenIds - id
        uiState.edit().putStringSet(hiddenKey, hiddenIds).apply()
        publishProjects(serverProjects)
        return true
    }

    private val _recentSkills = MutableStateFlow(
        uiState.getString("recent_skills:$scopeKey", "").orEmpty().lineSequence().filter(String::isNotBlank).toList()
    )
    val recentSkills = _recentSkills.asStateFlow()

    fun recordSkillChoice(command: String) {
        val recent = (listOf(command) + _recentSkills.value.filterNot { it == command }).take(12)
        _recentSkills.value = recent
        uiState.edit().putString("recent_skills:$scopeKey", recent.joinToString("\n")).apply()
    }

    private val _reconnecting = MutableStateFlow(false)
    val reconnecting = _reconnecting.asStateFlow()
    private var navigationRevision = 0L
    private var restoring: Job? = null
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

        job?.cancel()
        _reconnecting.value = false
        val userMsg = MessageUi(counter++, "user", trimmed, "", emptyList(), false, null, attachment?.name)
        val assistantMsg = MessageUi(counter++, "assistant", "", "", emptyList(), true, null)
        _messages.update { it + userMsg + assistantMsg }
        _isStreaming.value = true

        job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                sendViaGateway(trimmed, assistantMsg.id, attachment, onSubmitted)?.let { error ->
                    applyEvent(assistantMsg.id, StreamEvent.Error(error))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                liveSessionId = null
                applyEvent(assistantMsg.id, StreamEvent.Error(e.message ?: "发送失败"))
            } finally {
                if (job === coroutineContext[Job]) {
                    _isStreaming.value = false
                    _reconnecting.value = false
                }
            }
        }
        job?.start()
    }

    suspend fun availableSkillCommands(): List<SkillCommand> {
        val gateway = connectedGateway()
        val id = _currentSessionId.value
        val sid = liveSessionId ?: id?.let {
            resumeGatewaySession(gateway, it).optString("session_id").ifBlank { null }
        }
        if (sid != null) liveSessionId = sid
        return skillCatalog(gateway, sid)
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
        _reconnecting.value = false
        _runningStatus.value = RunningStatus.Hidden
        _interaction.value = null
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

    private fun agentTitleKey(id: String): String =
        "agent_title:$serverScopeKey:${id.ifBlank { "default" }.lowercase()}"

    private fun loadCachedAgentLabel(): String {
        val cached = uiState.getString(agentTitleKey(profile), null)?.trim()
        if (!cached.isNullOrBlank()) return if (cached == "default") "Hermes" else cached
        return profile.ifBlank { "Hermes" }
    }

    internal fun rememberAgentTitle(id: String, title: String) {
        val clean = title.trim()
        if (clean.isBlank()) return
        val normalized = id.ifBlank { "default" }.lowercase()
        uiState.edit().putString(agentTitleKey(normalized), clean).apply()
        val currentId = profile.ifBlank { "default" }.lowercase()
        if (normalized == currentId) {
            _agentLabel.value = if (clean == "default") "Hermes" else clean
        }
    }

    internal fun rememberAgentTitles(rows: List<AgentRow>) {
        val editor = uiState.edit()
        val currentId = profile.ifBlank { "default" }.lowercase()
        for (row in rows) {
            if (row.name.isBlank()) continue
            val id = row.name.lowercase()
            val label = row.title.trim().ifBlank { row.name }
            editor.putString(agentTitleKey(id), label)
            val isCurrent = (profile.isBlank() && row.raw.optBoolean("is_default")) || id == currentId
            if (isCurrent) {
                _agentLabel.value = if (label == "default") "Hermes" else label
            }
        }
        editor.apply()
    }

    internal suspend fun refreshCurrentAgentIdentity() {
        if (!config.isDashConfigured) return
        try {
            val rows = roster()
            rememberAgentTitles(rows)
            val row = rows.firstOrNull {
                if (profile.isBlank()) it.raw.optBoolean("is_default") else it.name.equals(profile, ignoreCase = true)
            } ?: return
            _agentLabel.value = if (row.title == "default") "Hermes" else row.title
            if (row.raw.optBoolean("has_avatar", true)) {
                _agentPhoto.value = face(row.name)
            } else {
                _agentPhoto.value = null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Keep cached display name when offline or on older servers.
        }
    }

    private fun publishAgentTask(task: PendingAgentTask?) {
        _agentTask.value = task
        if (task == null) provisionStore.clear() else provisionStore.save(task)
    }

    internal fun startCreateAgent(old: AgentState, change: AgentChanges) {
        val canonical = change.id.trim().lowercase()
        val existingTask = _agentTask.value
        if (agentTaskJob?.isActive == true) return
        if (existingTask != null && existingTask.canonicalId == canonical &&
            existingTask.phase in setOf(ProvisionPhase.SUBMITTING_CREATE, ProvisionPhase.VERIFYING_OWNERSHIP, ProvisionPhase.CREATED_CONFIRMED)) {
            reconcilePendingAgentTask()
            return
        }
        val taskId = UUID.randomUUID().toString()
        val displayTitle = change.title.trim().ifBlank { change.id.trim() }
        val avatarFile = if (change.avatarChanged && change.avatar != null) {
            runCatching { provisionStore.saveAvatar(taskId, change.avatar) }.getOrNull()
        } else null
        agentTaskJob = viewModelScope.launch {
            _agentTaskRunning.value = true
            try {
                agentTaskLock.withLock {
                    runCreateAgentTask(taskId, old, change.copy(id = canonical, title = displayTitle), avatarFile)
                }
            } finally {
                _agentTaskRunning.value = false
            }
        }
    }

    private suspend fun runCreateAgentTask(
        taskId: String,
        old: AgentState,
        change: AgentChanges,
        avatarFile: String?
    ) {
        val canonical = change.id.lowercase()
        val displayTitle = change.title.ifBlank { canonical }
        val initialDraft = PendingAgentTask(
            taskId = taskId,
            canonicalId = canonical,
            displayTitle = displayTitle,
            description = change.description,
            soul = change.soul,
            model = change.model,
            provider = change.provider,
            tools = change.tools,
            disabledSkills = change.disabled,
            skillRoots = old.roots,
            shareCredentials = change.shareCredentials,
            hasAvatar = avatarFile != null,
            avatarFileName = avatarFile,
            phase = ProvisionPhase.SUBMITTING_CREATE,
            stageMessage = "正在检查服务器档案列表…",
            preExistingNames = emptySet(),
            startedAtMs = System.currentTimeMillis()
        )
        publishAgentTask(initialDraft)
        try {
            val changedModel = change.model.isNotBlank() || change.provider.isNotBlank()
            if (changedModel) require(change.model.isNotBlank() && change.provider.isNotBlank()) { "请同时填写供应商和模型 ID" }
            require(change.tools.isNotEmpty()) { "服务器会把空列表恢复为默认工具，请至少保留一项" }

            val existingRoster = roster()
            rememberAgentTitles(existingRoster)
            if (existingRoster.any { it.name.equals(canonical, ignoreCase = true) }) {
                provisionStore.deleteAvatar(avatarFile)
                publishAgentTask(initialDraft.copy(
                    avatarFileName = null,
                    phase = ProvisionPhase.NEEDS_CONFIRM,
                    stageMessage = "服务器已有「$canonical」，未重复创建。请点「编辑」核对设置。"
                ))
                _agentRosterRevision.update { it + 1 }
                return
            }

            val preExisting = existingRoster.map { it.name.lowercase() }.toSet()
            val submitting = initialDraft.copy(
                preExistingNames = preExisting,
                startedAtMs = System.currentTimeMillis(),
                stageMessage = "正在服务器初始化「$displayTitle」（安装默认插件可能需要 1～2 分钟，可先返回其他页面）…"
            )
            publishAgentTask(submitting)

            val body = JSONObject()
                .put("name", canonical)
                .put("description", change.description)
                .put("no_skills", true)
                .put("mirror_credentials", change.shareCredentials)
                .put("share_auth", change.shareCredentials)
                .put("clone_channels", false)
            if (change.soul.isNotBlank()) body.put("soul", change.soul)
            if (changedModel) body.put("model", change.model).put("provider", change.provider)

            val (error, result) = dashboardApi.postJson("/api/profiles", body)
            currentCoroutineContext().ensureActive()

            if (result?.optBoolean("ok") == true) {
                val returnedName = result.textOrEmpty("name").ifBlank { canonical }.lowercase()
                check(returnedName == canonical) { "服务器返回的档案标识不匹配，请刷新列表" }
                val confirmed = submitting.copy(
                    phase = ProvisionPhase.CREATED_CONFIRMED,
                    stageMessage = "服务器已创建档案，正在补齐技能目录、显示名、工具集与头像…"
                )
                publishAgentTask(confirmed)
                finishPendingAgentStages(confirmed, confirmExpensive = false)
            } else {
                // Never blindly re-POST! If HTTP 4xx and not a 409 conflict, surface the validation error.
                if (error?.startsWith("HTTP 4") == true && !error.startsWith("HTTP 409")) {
                    provisionStore.deleteAvatar(avatarFile)
                    publishAgentTask(submitting.copy(
                        avatarFileName = null,
                        phase = ProvisionPhase.FAILED_RECOVERABLE,
                        stageMessage = "创建被服务器拒绝：$error"
                    ))
                    return
                }
                val verifying = submitting.copy(
                    phase = ProvisionPhase.VERIFYING_OWNERSHIP,
                    stageMessage = "未收到创建回执（可能因切后台或网络波动），正在核查服务器状态…"
                )
                publishAgentTask(verifying)
                verifyAndRecoverTask(verifying, confirmExpensive = false)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val current = _agentTask.value ?: initialDraft
            publishAgentTask(current.copy(
                phase = if (current.phase == ProvisionPhase.SUBMITTING_CREATE) ProvisionPhase.VERIFYING_OWNERSHIP else ProvisionPhase.FAILED_RECOVERABLE,
                stageMessage = e.message ?: "未能确认保存结果，可点击「核查并补齐」继续"
            ))
        }
    }

    internal fun onAgentHubVisible() {
        val task = _agentTask.value ?: return
        if (task.phase != ProvisionPhase.COMPLETED && agentTaskJob?.isActive != true) {
            reconcilePendingAgentTask()
        }
    }

    internal fun reconcilePendingAgentTask(confirmExpensive: Boolean = false) {
        val current = _agentTask.value ?: return
        if (current.phase == ProvisionPhase.COMPLETED) return
        if (agentTaskJob?.isActive == true) return
        agentTaskJob = viewModelScope.launch {
            _agentTaskRunning.value = true
            try {
                agentTaskLock.withLock {
                    val latest = _agentTask.value ?: return@withLock
                    if (latest.phase == ProvisionPhase.COMPLETED) return@withLock
                    when (latest.phase) {
                        ProvisionPhase.SUBMITTING_CREATE, ProvisionPhase.VERIFYING_OWNERSHIP ->
                            verifyAndRecoverTask(latest, confirmExpensive)
                        ProvisionPhase.CREATED_CONFIRMED, ProvisionPhase.FAILED_RECOVERABLE ->
                            finishPendingAgentStages(latest, confirmExpensive)
                        ProvisionPhase.NEEDS_CONFIRM -> {
                            if (confirmExpensive && latest.modelConfirmMessage != null) {
                                finishPendingAgentStages(latest.copy(phase = ProvisionPhase.CREATED_CONFIRMED, modelConfirmMessage = null), confirmExpensive = true)
                            }
                        }
                        ProvisionPhase.COMPLETED -> Unit
                    }
                }
            } finally {
                _agentTaskRunning.value = false
            }
        }
    }

    internal fun dismissAgentTask() {
        val current = _agentTask.value ?: return
        if (agentTaskJob?.isActive == true && current.phase == ProvisionPhase.SUBMITTING_CREATE) return
        agentTaskJob?.cancel()
        _agentTaskRunning.value = false
        provisionStore.clear(current.avatarFileName)
        _agentTask.value = null
    }

    /** Respond to a pending approval.request; returns an error message or null on success. */
    suspend fun respondApproval(choice: String): String? {
        val cur = _interaction.value as? Interaction.Approval ?: return "没有待处理的审批"
        return try {
            connectedGateway().request("approval.respond", JSONObject()
                .put("session_id", cur.sessionId)
                .put("execution_generation", cur.executionGeneration)
                .put("prompt_id", cur.promptId)
                .put("choice", choice))
            _interaction.compareAndSet(cur, null)
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.message ?: "审批回传失败"
        }
    }

    /** Respond to a pending clarify.request; returns an error message or null on success. */
    suspend fun respondClarify(answer: String): String? {
        val cur = _interaction.value as? Interaction.Clarify ?: return "没有待处理的提问"
        return try {
            connectedGateway().request("clarify.respond", JSONObject()
                .put("session_id", cur.sessionId)
                .put("execution_generation", cur.executionGeneration)
                .put("prompt_id", cur.promptId)
                .put("answer", answer))
            _interaction.compareAndSet(cur, null)
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.message ?: "回答回传失败"
        }
    }

    private suspend fun verifyAndRecoverTask(task: PendingAgentTask, confirmExpensive: Boolean) {
        publishAgentTask(task.copy(
            phase = ProvisionPhase.VERIFYING_OWNERSHIP,
            stageMessage = "正在核查服务器是否已创建「${task.displayTitle}」…"
        ))
        try {
            val rows = roster()
            rememberAgentTitles(rows)
            val found = rows.firstOrNull { it.name.equals(task.canonicalId, ignoreCase = true) }
            if (found == null) {
                val elapsedSec = ((System.currentTimeMillis() - task.startedAtMs) / 1000L).coerceAtLeast(0L)
                val hint = if (elapsedSec < 180L) {
                    "暂未在服务器列表中看到「${task.displayTitle}」（已等待 ${elapsedSec} 秒，服务器可能仍在初始化），请勿重复创建，稍后点「核查并补齐」。"
                } else {
                    "未在服务器找到「${task.canonicalId}」。请先刷新智能体列表确认后再决定是否重新创建。"
                }
                publishAgentTask(task.copy(
                    phase = ProvisionPhase.VERIFYING_OWNERSHIP,
                    stageMessage = hint
                ))
                return
            }

            if (task.canonicalId.lowercase() in task.preExistingNames) {
                provisionStore.deleteAvatar(task.avatarFileName)
                publishAgentTask(task.copy(
                    avatarFileName = null,
                    phase = ProvisionPhase.NEEDS_CONFIRM,
                    stageMessage = "服务器在本次操作前已存在「${task.canonicalId}」，为避免覆盖已停止自动补齐，请点「编辑」核对。"
                ))
                _agentRosterRevision.update { it + 1 }
                return
            }

            // Ownership verification via profiles.describe: ensure it does not conflict with an unrelated profile.
            val desc = profileCall("profiles.describe", JSONObject().put("name", task.canonicalId))
            val curDesc = desc.optString("description").trim()
            val curSoul = desc.optString("soul").trim()
            val toolsetsPinned = desc.optBoolean("toolsets_pinned", false)
            val hasAvatarAlready = found.raw.optBoolean("has_avatar", false)
            val curTitle = found.meta.optString("title").trim()

            val descConflict = curDesc.isNotBlank() && curDesc != task.description.trim()
            val soulConflict = task.soul.isNotBlank() && curSoul.isNotBlank() &&
                curSoul != task.soul.trim() && !curSoul.startsWith("# ")
            val titleConflict = curTitle.isNotBlank() && !curTitle.equals(task.displayTitle, ignoreCase = true) && curTitle != task.canonicalId
            val avatarConflict = hasAvatarAlready && !task.hasAvatar

            if (descConflict || soulConflict || titleConflict || avatarConflict) {
                provisionStore.deleteAvatar(task.avatarFileName)
                publishAgentTask(task.copy(
                    avatarFileName = null,
                    phase = ProvisionPhase.NEEDS_CONFIRM,
                    stageMessage = "服务器已存在「${task.canonicalId}」且已有不同配置，为避免覆盖已停止自动补齐，请点「编辑」手动核对。"
                ))
                _agentRosterRevision.update { it + 1 }
                return
            }

            // If shareCredentials was enabled and no explicit model was picked, wait briefly if model hasn't finished inheriting yet.
            val curModel = desc.optJSONObject("model")?.optString("default").orEmpty()
            if (task.shareCredentials && task.model.isBlank() && curModel.isBlank()) {
                val elapsedSec = ((System.currentTimeMillis() - task.startedAtMs) / 1000L).coerceAtLeast(0L)
                if (elapsedSec < 150L) {
                    publishAgentTask(task.copy(
                        phase = ProvisionPhase.VERIFYING_OWNERSHIP,
                        stageMessage = "已检测到「${task.displayTitle}」，服务器仍在完成默认插件与凭据初始化，请稍后点「核查并补齐」。"
                    ))
                    return
                }
            }

            val owned = task.copy(
                phase = ProvisionPhase.CREATED_CONFIRMED,
                stageMessage = "已确认「${task.displayTitle}」归属，正在检查并仅补齐缺项…"
            )
            publishAgentTask(owned)
            finishPendingAgentStages(owned, confirmExpensive)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            publishAgentTask(task.copy(
                phase = ProvisionPhase.VERIFYING_OWNERSHIP,
                stageMessage = "核查失败：${e.message ?: "网络连接异常"}。恢复网络后点「核查并补齐」。"
            ))
        }
    }

    private suspend fun finishPendingAgentStages(task: PendingAgentTask, confirmExpensive: Boolean) {
        try {
            val avatarBitmap = if (task.hasAvatar) provisionStore.loadAvatar(task.avatarFileName) else null
            val warning = completeMissingAgentStages(task, avatarBitmap, confirmExpensive) { progress ->
                publishAgentTask(task.copy(phase = ProvisionPhase.CREATED_CONFIRMED, stageMessage = progress))
            }
            if (warning != null) {
                publishAgentTask(task.copy(
                    phase = ProvisionPhase.NEEDS_CONFIRM,
                    modelConfirmMessage = warning,
                    stageMessage = warning
                ))
                return
            }
            rememberAgentTitle(task.canonicalId, task.displayTitle)
            provisionStore.deleteAvatar(task.avatarFileName)
            publishAgentTask(task.copy(
                avatarFileName = null,
                phase = ProvisionPhase.COMPLETED,
                stageMessage = "智能体「${task.displayTitle}」已创建并核验完成。请新建会话使用最新设置。"
            ))
            _agentRosterRevision.update { it + 1 }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            publishAgentTask(task.copy(
                phase = ProvisionPhase.FAILED_RECOVERABLE,
                stageMessage = "档案已创建，但部分配置未完成：${e.message ?: "网络异常"}。可点击「重试补齐缺项」。"
            ))
            _agentRosterRevision.update { it + 1 }
        }
    }

    /** Prefer the most specific registered workspace for a historical session. */
    private fun matchProjectByCwd(cwd: String?): ProjectInfo? {
        if (cwd.isNullOrBlank()) return null
        return _projects.value.flatMap { project ->
            (project.folders + project.primaryPath).map { it.trimEnd('/') to project }
        }.filter { (path, _) -> path.isNotBlank() && (cwd == path || cwd.startsWith("$path/")) }
            .maxByOrNull { (path, _) -> path.length }?.second
    }

    private fun publishProjects(projects: List<ProjectInfo>) {
        val previous = _currentProject.value
        serverProjects = projects.filterNot { it.archived }
        val (hidden, visible) = serverProjects.partition { it.id in hiddenIds }
        _hiddenProjects.value = hidden
        _projects.value = visible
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
            publishProjects(serverProjects + project)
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
        publishProjects(serverProjects.filterNot { it.id == id })
    }

    private suspend fun verifyProjectDirectory(path: String): String {
        val directory = files.projectDirectory(path)
        require(directory.startsWith('/') && directory != "/") {
            "请选择有效的服务器项目目录"
        }
        return directory
    }

    private fun JSONObject.readProject(): ProjectInfo =
        optJSONObject("project")?.toProjectInfo() ?: throw IOException("服务器未返回项目")

    private fun publishProject(project: ProjectInfo) {
        val current = serverProjects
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

    private fun rememberSession(id: String?) {
        _currentSessionId.value = id
        uiState.edit().putString("session:$scopeKey", id).apply()
    }

    fun onChatVisible() {
        if (!config.isDashConfigured) return
        onAgentHubVisible()
        if (job?.isActive == true || restoring?.isActive == true) return
        val currentId = _currentSessionId.value
        if (currentId != null) {
            // Keep the visible history and its tool cards while checking server state on foreground.
            startObserving(currentId, reloadIfIdle = true)
        } else {
            val saved = uiState.getString("session:$scopeKey", null) ?: return
            restoring = viewModelScope.launch { openSession(saved) }
        }
    }

    /** Open a session and attach to any running turn after loading its saved transcript. */
    suspend fun openSession(id: String): String? {
        if (_currentSessionId.value == id && job?.isActive == true) return null
        val revision = ++navigationRevision
        dashboardApi.ensureLoggedIn()?.let { return it }
        val (err, msgs) = dashboardApi.getSessionMessages(id)
        if (err != null) return err
        val projects = if (serverProjects.isEmpty()) dashboardApi.getProjects().second else serverProjects
        val cwd = dashboardApi.getSessionCwd(id)
        if (revision != navigationRevision) return null
        if (serverProjects.isEmpty()) publishProjects(projects)
        val project = matchProjectByCwd(cwd)
        stopStreaming()
        _messages.value = msgs.map { sm -> storedMessage(sm.role, sm.text, sm.reasoning) }
        rememberSession(id)
        _currentSessionTitle.value = _sessions.value.firstOrNull { it.id == id }?.displayName
            ?: msgs.firstOrNull { it.role == "user" }?.text
                ?.lineSequence()?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }?.take(40)
        _sessionCwd.value = cwd
        draftStoredId = null
        setAttachment(null)
        _currentProject.value = project
        startObserving(id, reloadIfIdle = true)
        return null
    }

    suspend fun refreshSession(): String? {
        val id = _currentSessionId.value ?: draftStoredId ?: return "暂无可刷新的会话"
        return openSession(id)
    }

    private fun storedMessage(role: String, text: String, reasoning: String = "") =
        MessageUi(counter++, role, text, reasoning, emptyList(), false, null)

    private fun startObserving(id: String, reloadIfIdle: Boolean = false) {
        job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                observeExistingTurn(id, reloadIfIdle)
            } finally {
                if (job === coroutineContext[Job]) {
                    _isStreaming.value = false
                    _reconnecting.value = false
                    _runningStatus.value = RunningStatus.Hidden
                }
            }
        }
        job?.start()
    }

    /** Start a fresh conversation; the server assigns a session id on the next turn. */
    fun newSession() {
        navigationRevision++
        stopStreaming()
        _interaction.value = null
        _messages.value = emptyList()
        rememberSession(null)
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

            // Even if the socket stayed open, its old subscription may have been retired.
            // An existing chat always reattaches before a new admission.
            sid = liveSessionId?.takeIf { _currentSessionId.value == null } ?: run {
                val existing = _currentSessionId.value
                val response = if (existing == null) {
                    val explicitCwd = _currentProject.value?.primaryPath?.trim()?.ifBlank { null }
                    val params = JSONObject()
                    if (explicitCwd != null) {
                        params.put("cwd", explicitCwd).put("cwd_explicit", true)
                    }
                    val created = gateway.request("session.create", params)
                    val actualCwd = created.optJSONObject("info")?.optString("cwd")?.trim()?.ifBlank { null }
                    if (explicitCwd != null && actualCwd != explicitCwd) {
                        return "服务器未确认工作目录：$explicitCwd"
                    }
                    _sessionCwd.value = actualCwd ?: explicitCwd
                    created
                } else {
                    resumeGatewaySession(gateway, existing)
                }
                if (response.optBoolean("running") && existing != null) {
                    _messages.update { it.dropLast(2) }
                    observeExistingTurn(existing, reloadIfIdle = true)
                    return null
                }
                val liveId = response.optString("session_id").ifBlank { return "服务器未返回活动会话 ID" }
                val storedId = response.optString("stored_session_id")
                    .ifBlank { response.optString("resumed") }
                if (existing == null) draftStoredId = storedId.ifBlank { liveId }
                else rememberSession(storedId.ifBlank { existing })
                liveSessionId = liveId
                liveId
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return e.message ?: "会话连接失败"
        }

        val tokens = leadingSkills(text, completeOnly = false)
        val commands = if (tokens.isEmpty()) emptyList() else {
            try {
                val available = skillCatalog(gateway, sid)
                check(available.any { it.command.equals(tokens.first().command, ignoreCase = true) }) {
                    "技能 ${tokens.first().command} 当前不可调用，请从技能列表选择"
                }
                tokens.takeWhile { token -> available.any { it.command.equals(token.command, ignoreCase = true) } }
                    .also { selected ->
                        check(selected.map { it.command.lowercase() }.distinct().size == selected.size) {
                            "同一技能只需调用一次"
                        }
                        check(selected.size <= MAX_STACKED_SKILLS) { "每条消息最多调用 $MAX_STACKED_SKILLS 项技能" }
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                applyEvent(assistantId, StreamEvent.Error(e.message ?: "无法查找技能"))
                return null
            }
        }

        val instruction = text.substring(commands.lastOrNull()?.end ?: 0).trimStart()
        val input = if (attachment == null) instruction else {
            val path = uploadedPath ?: run {
                val root = (_currentProject.value?.primaryPath ?: _sessionCwd.value)?.trim()?.trimEnd('/')
                if (root.isNullOrBlank() || !root.startsWith('/')) {
                    applyEvent(assistantId, StreamEvent.Error("当前会话未返回服务器工作目录，请先选择项目或重试"))
                    return null
                }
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
        val prompt = if (commands.isEmpty()) input else {
            try {
                val args = (commands.drop(1).map { it.command } + input).filter(String::isNotBlank).joinToString(" ")
                val directive = gateway.request("command.dispatch", JSONObject()
                    .put("session_id", sid)
                    .put("name", commands.first().command.removePrefix("/"))
                    .put("arg", args))
                val message = directive.optString("message")
                val header = message.lineSequence().firstOrNull().orEmpty()
                check(message.isNotBlank() && (directive.optString("type") == "skill" ||
                    (directive.optString("type") == "send" && header.contains(" skill bundle,")))) {
                    "服务器未返回技能调用内容"
                }
                if (commands.size > 1) {
                    val requested = commands.joinToString(" ") { it.command.lowercase() }
                    check(header.contains("\"$requested\" stacked skill bundle,") &&
                        directive.optString("notice").lineSequence().none { it.startsWith("Skipped missing skills:") }) {
                        "服务器未能加载全部技能。请从列表选择可同时调用的技能。"
                    }
                }
                message
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                applyEvent(assistantId, StreamEvent.Error(e.message ?: "技能调用失败"))
                return null
            }
        }

        val cursor = TurnCursor(sid)
        val submissionId = UUID.randomUUID().toString()
        var submissionAttempted = false
        var confirmed = false
        try {
            receiveGatewayEvents(gateway) { events ->
                draftStoredId?.let { rememberSession(it) }
                draftStoredId = null
                val params = JSONObject()
                    .put("session_id", sid)
                    .put("text", prompt)
                    .put("submission_id", submissionId)
                if (commands.isNotEmpty()) params.put("title_preview", text.take(1000))
                submissionAttempted = true
                _runningStatus.value = RunningStatus.Waiting("Hermes")
                val receipt = gateway.request("prompt.submit", params)
                cursor.admission = receipt.optString("admission_id").ifBlank { null }
                confirmed = true
                _attachment.value = null
                uploadedPath = null
                onSubmitted()
                when {
                    receipt.optBoolean("voice_stopped") -> applyEvent(assistantId, StreamEvent.Done)
                    receipt.optString("status") == "terminal" ->
                        settleFromReceipt(assistantId, receipt)
                    receipt.optString("status") in setOf("steered", "redirected") ->
                        observeExistingTurn(_currentSessionId.value ?: sid, reloadIfIdle = true)
                    else -> consumeTurn(gateway, events, assistantId, cursor)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!submissionAttempted || (gateway.isConnected && !confirmed && e !is IOException &&
                    e.message?.contains("响应超时") != true)) throw e
            val stored = _currentSessionId.value ?: throw e
            observeExistingTurn(stored, reloadIfIdle = true, previousAssistant = assistantId, previousCursor = cursor)
        }
        // A brand-new session is only titled by the server after its first turn settles.
        if (_currentSessionTitle.value.isNullOrBlank()) {
            _currentSessionTitle.value = _currentSessionId.value?.let { dashboardApi.getSessionTitle(it) }
                ?: text.lineSequence().firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }?.take(40)
        }
        return null
    }

    private suspend fun resumeGatewaySession(gateway: GatewayApi, storedId: String): JSONObject =
        gateway.request("session.resume", JSONObject()
            .put("session_id", storedId)
            .put("omit_messages", true), 20_000)

    private suspend fun <T> receiveGatewayEvents(
        gateway: GatewayApi,
        handle: suspend (ReceiveChannel<JSONObject>) -> T
    ): T = coroutineScope {
        val events = Channel<JSONObject>(2048)
        val collector = launch(start = CoroutineStart.UNDISPATCHED) {
            gateway.events.collect { events.send(it) }
        }
        try {
            handle(events)
        } finally {
            collector.cancel()
            events.cancel()
        }
    }

    private data class TurnCursor(
        val sid: String,
        var sequence: Long = 0,
        var epoch: String? = null,
        var admission: String? = null
    ) {
        fun accept(event: JSONObject): Boolean {
            if (event.optString("session_id") != sid) return false
            val next = event.optLong("seq")
            if (next > 0 && next <= sequence) return false
            if (next > 0) sequence = next
            event.optString("replay_epoch").takeIf { it.isNotBlank() }?.let { epoch = it }
            val owner = event.optString("admission_id")
                .ifBlank { event.optJSONObject("payload")?.optString("admission_id").orEmpty() }
            return admission == null || owner.isBlank() || owner == admission
        }
    }

    private suspend fun consumeTurn(
        gateway: GatewayApi,
        events: ReceiveChannel<JSONObject>,
        assistantId: Long,
        cursor: TurnCursor
    ) {
        while (true) {
            val event = if (cursor.admission == null) {
                nextTurnEvent(gateway, events)
            } else withTimeoutOrNull(10_000) { nextTurnEvent(gateway, events) }

            if (event == null) {
                val receipt = gateway.request("prompt.receipt", JSONObject()
                    .put("session_id", cursor.sid)
                    .put("admission_id", cursor.admission)
                    .put("include_result", true), 10_000)
                if (receipt.optString("status") == "terminal") {
                    settleFromReceipt(assistantId, receipt)
                    return
                }
                continue
            }
            if (event.optString("session_id") == cursor.sid && event.optString("type") == "session.replay_gap") {
                throw IOException("实时订阅中断，正在恢复")
            }
            if (cursor.accept(event) && applyGatewayEvent(assistantId, event)) return
        }
    }

    private suspend fun nextTurnEvent(gateway: GatewayApi, events: ReceiveChannel<JSONObject>): JSONObject =
        select {
            events.onReceive { it }
            gateway.disconnected.onAwait { throw IOException(it) }
        }

    private suspend fun settleFromReceipt(id: Long, receipt: JSONObject) {
        val result = receipt.optJSONObject("result")
        val text = result?.optString("final_response").orEmpty()
        if (text.isNotBlank() && text != "null") {
            _messages.update { rows -> rows.map { if (it.id == id) it.copy(text = text) else it } }
        }
        val outcome = receipt.optString("outcome")
        when (outcome) {
            "failed" -> applyEvent(id, StreamEvent.Error("服务器执行失败"))
            "cancelled", "interrupted" -> applyEvent(id, StreamEvent.Error("服务器已中断本轮任务"))
            else -> {
                applyEvent(id, StreamEvent.Done)
                if (text.isBlank() || text == "null") {
                    _currentSessionId.value?.let { syncStoredHistory(it) }
                }
            }
        }
    }

    /** Reattach without submitting the prompt again. Replay restores deltas and tool activity. */
    private suspend fun observeExistingTurn(
        storedId: String,
        reloadIfIdle: Boolean,
        previousAssistant: Long? = null,
        previousCursor: TurnCursor? = null
    ) {
        var retryDelay = 1_000L
        var assistant = previousAssistant
        var knownCursor = previousCursor
        while (_currentSessionId.value == storedId) {
            try {
                val gateway = connectedGateway()
                receiveGatewayEvents(gateway) { events ->
                    val snapshot = resumeGatewaySession(gateway, storedId)
                    val sid = snapshot.optString("session_id").ifBlank {
                        throw IOException("服务器未返回活动会话 ID")
                    }
                    val running = snapshot.optBoolean("running")
                    if (running) _isStreaming.value = true
                    liveSessionId = sid
                    if (!running && assistant == null) {
                        if (reloadIfIdle || _reconnecting.value) syncStoredHistory(storedId)
                        return@receiveGatewayEvents
                    }

                    val epoch = snapshot.optString("replay_epoch").ifBlank { null }
                    val retained = knownCursor?.takeIf {
                        it.sid == sid && it.sequence > 0 && it.epoch == epoch
                    }
                    val replay = replayFor(gateway, sid, snapshot, retained?.sequence ?: 0)
                    val frames = replay.optJSONArray("events") ?: JSONArray()
                    val eventsForSession = (0 until frames.length()).mapNotNull { frames.optJSONObject(it) }
                        .filter { it.optString("session_id") == sid }
                    val watermark = replay.optLong("latest_seq", replay.optLong("last_sequence"))
                    val replayEpoch = replay.optString("replay_epoch").ifBlank { epoch }
                    if (retained != null && !replay.optBoolean("truncated") && replayEpoch == epoch &&
                        replay.optBoolean("incremental")) {
                        val id = assistant ?: error("Missing assistant message")
                        if (eventsForSession.any { retained.accept(it) && applyGatewayEvent(id, it) }) {
                            return@receiveGatewayEvents
                        }
                        if (!running) {
                            syncStoredHistory(storedId)
                            return@receiveGatewayEvents
                        }
                        retained.sequence = maxOf(retained.sequence, watermark)
                        _reconnecting.value = false
                        retryDelay = 1_000L
                        consumeTurn(gateway, events, id, retained)
                        return@receiveGatewayEvents
                    }
                    if (!running) {
                        syncStoredHistory(storedId)
                        return@receiveGatewayEvents
                    }
                    val start = eventsForSession.indexOfLast { it.optString("type") == "message.start" }
                    val inflight = snapshot.optJSONObject("inflight")
                    var replayTurn = if (start >= 0) eventsForSession.drop(start) else emptyList()
                    val completed = replayTurn.lastOrNull { it.optString("type") == "message.complete" }
                    if (completed != null) {
                        val atResume = snapshot.optLong("last_sequence", -1)
                        if (atResume >= 0 && completed.optLong("seq") <= atResume) {
                            replayTurn = emptyList()
                        } else if (atResume < 0 && resumeGatewaySession(gateway, storedId).optBoolean("running")) {
                            replayTurn = emptyList()
                        }
                    }
                    val id = assistant ?: appendLiveAssistant(inflight).also { assistant = it }
                    if (replayTurn.isNotEmpty()) {
                        resetAssistant(id, "")
                        val turnFilter = TurnCursor(sid, admission = knownCursor?.admission)
                        if (replayTurn.any { turnFilter.accept(it) && applyGatewayEvent(id, it) }) {
                            return@receiveGatewayEvents
                        }
                    } else {
                        val partial = inflight?.optString("assistant").orEmpty()
                        if (partial.isNotBlank()) _messages.update { rows ->
                            rows.map { if (it.id == id) it.copy(text = partial) else it }
                        }
                    }
                    _reconnecting.value = false
                    retryDelay = 1_000L
                    val cursor = TurnCursor(sid, watermark, replayEpoch, knownCursor?.admission)
                    knownCursor = cursor
                    consumeTurn(gateway, events, id, cursor)
                }
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val reason = (e as? GatewayRpcException)?.reason
                if (reason in setOf("invalid_params", "not_found", "profile_mismatch", "permission_denied") ||
                    e.message?.contains("session not found", ignoreCase = true) == true) {
                    liveSessionId = null
                    assistant?.let { applyEvent(it, StreamEvent.Error("无法恢复实时进度，已保留聊天记录。")) }
                    return
                }
                liveSessionId = null
                _reconnecting.value = true
                _runningStatus.value = RunningStatus.Reconnecting
                delay(retryDelay)
                retryDelay = (retryDelay * 2).coerceAtMost(10_000)
            }
        }
    }

    private suspend fun replayFor(gateway: GatewayApi, sid: String, snapshot: JSONObject, after: Long): JSONObject {
        val params = JSONObject().put("session_id", sid).put("last_seen", after)
        snapshot.optString("replay_epoch").takeIf { it.isNotBlank() }?.let { params.put("replay_epoch", it) }
        var replay = gateway.request("session.events.since", params, 30_000)
        if (!replay.optBoolean("truncated")) return replay.put("incremental", after > 0)
        var window = 512L
        while (replay.optBoolean("truncated") && replay.optString("replay_epoch").isNotBlank() && window > 0) {
            val latest = replay.optLong("latest_seq", replay.optLong("last_sequence"))
            val epoch = replay.optString("replay_epoch")
            if (epoch.isBlank()) break
            params.put("replay_epoch", epoch).put("last_seen", (latest - window).coerceAtLeast(0))
            replay = gateway.request("session.events.since", params, 30_000)
            window /= 4
        }
        return replay
    }

    private fun appendLiveAssistant(inflight: JSONObject?): Long {
        val id = counter++
        _messages.update { history ->
            val rawUser = inflight?.optString("user").orEmpty()
            val preview = inflight?.optJSONObject("display_metadata")?.optString("title_preview").orEmpty()
            val user = displaySkillInvocation(rawUser, preview)
            val lastUser = history.indexOfLast { it.role == "user" }
            val partial = if (lastUser >= 0 && (user.isBlank() || user == history[lastUser].text)) {
                history.drop(lastUser + 1).filter { it.role == "assistant" }
                    .joinToString("\n") { it.text }
            } else ""
            val prefix = when {
                lastUser >= 0 && (user.isBlank() || user == history[lastUser].text) -> history.take(lastUser + 1)
                user.isNotBlank() -> history + storedMessage("user", user)
                else -> history
            }
            prefix + MessageUi(id, "assistant", partial, "", emptyList(), true, null)
        }
        return id
    }

    private fun resetAssistant(id: Long, partial: String) {
        _messages.update { rows ->
            rows.map { if (it.id == id) it.copy(text = partial, reasoning = "", tools = emptyList(),
                streaming = true, error = null) else it }
        }
    }

    private suspend fun syncStoredHistory(id: String) {
        val (error, history) = dashboardApi.getSessionMessages(id)
        if (error != null) throw IOException(error)
        if (_currentSessionId.value == id) {
            val previous = _messages.value
            _messages.value = history.mapIndexed { index, row ->
                previous.getOrNull(index)?.takeIf { !it.streaming && it.role == row.role && it.text == row.text }
                    ?: storedMessage(row.role, row.text, row.reasoning)
            }
        }
    }

    internal suspend fun profileCall(method: String, params: JSONObject): JSONObject {
        require(method in setOf("profiles.list", "profiles.describe", "profiles.configure", "profiles.get_asset", "profiles.set_asset"))
        return connectedGateway().request(method, params)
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
        GatewayApi(base, dashboardApi.cookieJar, LanDns(config), profile).also {
            it.connect(ticket)?.let { message -> throw IOException(message) }
            gatewayApi = it
        }
    }

    /** Returns true for a terminal event on the current turn. */
    private fun applyGatewayEvent(id: Long, event: JSONObject): Boolean {
        val payload = event.optJSONObject("payload") ?: JSONObject()
        val text = if (payload.isNull("text")) "" else payload.optString("text")
        when (event.optString("type")) {
            "message.delta" -> if (text.isNotEmpty()) { _runningStatus.value = RunningStatus.Replying; applyEvent(id, StreamEvent.Content(text)) }
            "message.interim" -> if (text.isNotEmpty() && !payload.optBoolean("already_streamed")) {
                _runningStatus.value = RunningStatus.Replying
                applyEvent(id, StreamEvent.Content(text))
            }
            "reasoning.delta", "thinking.delta" -> if (text.isNotEmpty()) { _runningStatus.value = RunningStatus.Replying; applyEvent(id, StreamEvent.Reasoning(text)) }
            "tool.start" -> {
                _runningStatus.value = RunningStatus.Tool(
                    payload.optString("emoji", "🔧"),
                    payload.optString("context", payload.optString("name", "工具")))
                applyEvent(id, StreamEvent.ToolStart(
                    payload.optString("name", "tool"), "🔧", payload.optString("context"),
                    payload.optString("tool_id")
                ))
            }
            "tool.complete" -> applyEvent(id, StreamEvent.ToolEnd(payload.optString("tool_id"), "completed"))
            "approval.request" -> {
                _runningStatus.value = RunningStatus.Hidden
                val choicesArr = payload.optJSONArray("choices")
                _interaction.value = Interaction.Approval(
                    promptId = payload.optString("prompt_id"),
                    executionGeneration = payload.optInt("execution_generation"),
                    sessionId = event.optString("session_id"),
                    command = payload.optString("command"),
                    description = payload.optString("description"),
                    choices = if (choicesArr == null) emptyList() else List(choicesArr.length()) { choicesArr.optString(it) }.filter { it.isNotBlank() },
                    edit = payload.optString("edit").ifBlank { null },
                    timeoutS = if (payload.has("timeout_s")) payload.optInt("timeout_s") else null
                )
            }
            "clarify.request" -> {
                _runningStatus.value = RunningStatus.Hidden
                val choicesArr = payload.optJSONArray("choices")
                _interaction.value = Interaction.Clarify(
                    promptId = payload.optString("prompt_id"),
                    executionGeneration = payload.optInt("execution_generation"),
                    sessionId = event.optString("session_id"),
                    question = payload.optString("question"),
                    choices = if (choicesArr == null) emptyList() else List(choicesArr.length()) { choicesArr.optString(it) }.filter { it.isNotBlank() },
                    multiSelect = payload.optBoolean("multi_select", false),
                    timeoutS = if (payload.has("timeout_s")) payload.optInt("timeout_s") else null
                )
            }
            "approval.settled", "clarify.settled" -> {
                _runningStatus.value = RunningStatus.Hidden
                if (_interaction.value?.promptId == payload.optString("prompt_id")) _interaction.value = null
            }
            "message.complete" -> {
                _runningStatus.value = RunningStatus.Hidden
                _interaction.value = null
                val reply = _messages.value.firstOrNull { it.id == id }
                if (text.isNotBlank() && reply?.text != text) {
                    _messages.update { rows -> rows.map { if (it.id == id) it.copy(text = text) else it } }
                }
                when (payload.optString("status")) {
                    "error" -> applyEvent(id, StreamEvent.Error(payload.optString("error").ifBlank { "服务器执行失败" }))
                    "interrupted" -> applyEvent(id, StreamEvent.Error("服务器已中断本轮任务"))
                    else -> applyEvent(id, StreamEvent.Done)
                }
                return true
            }
            "error" -> {
                _runningStatus.value = RunningStatus.Hidden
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
