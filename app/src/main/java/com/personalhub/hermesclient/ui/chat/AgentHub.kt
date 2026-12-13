package com.personalhub.hermesclient.ui.chat

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personalhub.hermesclient.data.DirectConnection

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentHub(
    server: ChatViewModel,
    direct: DirectViewModel,
    onBack: () -> Unit,
    onSettings: () -> Unit,
    onServer: (String) -> Unit,
    onDirect: () -> Unit
) {
    var phone by rememberSaveable { mutableStateOf(direct.active) }
    var editor by rememberSaveable { mutableStateOf<String?>(null) }
    val creating = editor != null
    val configured = server.config.isDashConfigured
    val canReturn = configured || direct.active
    val task by server.agentTask.collectAsStateWithLifecycle()
    val rosterRevision by server.agentRosterRevision.collectAsStateWithLifecycle()
    fun back() {
        if (creating) editor = null else onBack()
    }
    // Creation never locks navigation: the user may leave the page or background at any time.
    BackHandler(creating || canReturn) { back() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { server.onAgentHubVisible() }
    Scaffold(topBar = {
        TopAppBar(title = { Text(when (editor) { null -> "智能体"; "" -> "新建智能体"; else -> "编辑智能体" }) },
            navigationIcon = {
                if (creating || canReturn) IconButton(onClick = ::back) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                }
            })
    }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(key(editor, phone) { rememberScrollState() }).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!creating) {
                TabRow(selectedTabIndex = if (phone) 1 else 0) {
                    Tab(!phone, { phone = false }, text = { Text("Hermes 服务器") })
                    Tab(phone, { phone = true }, text = { Text("API 直连") })
                }
            }
            if (phone) {
                DirectForm(direct, onDirect)
                return@Column
            }
            if (!creating) {
                TextButton(onClick = onSettings) { Text("服务器连接与外观设置") }
                if (!configured) {
                    Text("填写 Dashboard 地址和登录信息后，即可使用服务器上的智能体。")
                    return@Column
                }
                OutlinedButton(onClick = { onServer("") }, modifier = Modifier.fillMaxWidth()) {
                    Text("使用服务器默认会话")
                }
            }
            task?.let { AgentTaskCard(server, it) }
            var revision by remember { mutableIntStateOf(0) }
            var notice by remember { mutableStateOf("") }
            if (creating) {
                key(editor) {
                    AgentEditor(server, editor.orEmpty(), onServer) { message ->
                        notice = message
                        revision++
                        editor = null
                    }
                }
            } else {
                if (notice.isNotEmpty()) Text(notice)
                AgentList(server, direct.active, revision + rosterRevision, { revision++; notice = "" }, { editor = it }, onServer)
            }
        }
    }
}

/** Non-blocking progress card for a persisted creation task; survives leaving and backgrounding. */
@Composable
private fun AgentTaskCard(server: ChatViewModel, task: PendingAgentTask) {
    val busy by server.agentTaskRunning.collectAsStateWithLifecycle()
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("创建智能体 · ${task.displayTitle}", style = MaterialTheme.typography.titleSmall)
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(task.stageMessage, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (task.phase) {
                    ProvisionPhase.NEEDS_CONFIRM -> {
                        if (task.modelConfirmMessage != null) {
                            Button(onClick = { server.reconcilePendingAgentTask(confirmExpensive = true) }) { Text("继续确认费用") }
                        }
                        TextButton(onClick = { server.dismissAgentTask() }) { Text("清除提示") }
                    }
                    ProvisionPhase.FAILED_RECOVERABLE -> {
                        Button(onClick = { server.reconcilePendingAgentTask() }, enabled = !busy) { Text("重试补齐缺项") }
                        TextButton(onClick = { server.dismissAgentTask() }) { Text("清除提示") }
                    }
                    ProvisionPhase.COMPLETED -> {
                        TextButton(onClick = { server.dismissAgentTask() }) { Text("清除提示") }
                    }
                    else -> {
                        TextButton(onClick = { server.reconcilePendingAgentTask() }, enabled = !busy) { Text("核查并补齐") }
                        TextButton(onClick = { server.dismissAgentTask() }, enabled = !busy) { Text("清除提示") }
                    }
                }
            }
        }
    }
}

@Composable
private fun DirectForm(vm: DirectViewModel, open: () -> Unit) {
    val current = vm.connection
    var base by remember(current) { mutableStateOf(current?.endpoint.orEmpty()) }
    var model by remember(current) { mutableStateOf(current?.model.orEmpty()) }
    var key by remember(current) { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var forget by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<DirectConnection?>(null) }
    Text("普通聊天", style = MaterialTheme.typography.titleLarge)
    Text("使用允许第三方接入的 Token Plan 或按量 API。需要支持 OpenAI Chat Completions 流式接口。")
    OutlinedTextField(base, { base = it }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text("Base URL") }, placeholder = { Text("https://api.example.com/v1") })
    OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("模型 ID") })
    OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth(), singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        label = { Text(if (current == null) "API Key" else "API Key · 同端点留空沿用") })
    Text("当前对话保存在手机上。发送时，消息与本轮对话历史会提交给该端点，费用由供应商计收。", style = MaterialTheme.typography.bodySmall)
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    Button(onClick = {
        try {
            val next = DirectConnection.parse(base, model, key, current)
            if (current != null && (current.endpoint != next.endpoint || current.key != next.key)) pending = next
            else {
                vm.useDirect(next)
                open()
            }
        } catch (e: IllegalArgumentException) {
            error = e.message
        }
    }, enabled = !vm.busy, modifier = Modifier.fillMaxWidth()) { Text("保存并聊天") }
    if (current != null) TextButton(onClick = { forget = true }, enabled = !vm.busy) { Text("移除直连配置") }
    if (forget || pending != null) {
        fun dismiss() {
            forget = false
            pending = null
        }
        AlertDialog(onDismissRequest = ::dismiss,
            title = { Text(if (forget) "移除直连配置？" else "更换端点或密钥？") },
            text = { Text("将清除当前直连对话、草稿和原密钥。") },
            confirmButton = {
                TextButton(onClick = {
                    if (forget) vm.clear(true) else {
                        vm.useDirect(requireNotNull(pending))
                        open()
                    }
                    dismiss()
                }) { Text("确认") }
            }, dismissButton = { TextButton(onClick = ::dismiss) { Text("取消") } })
    }
}