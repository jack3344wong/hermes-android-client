package com.personalhub.hermesclient.ui.chat

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DirectChat(vm: DirectViewModel, chatSize: Int, onAgents: () -> Unit) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    val feedback = remember { SnackbarHostState() }
    var pendingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var saving by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    val rows = vm.messages
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        val text = vm.messages.firstOrNull { it.id == pendingId }?.text
        pendingId = null
        if (uri != null) {
            saving = true
            scope.launch {
                val result = try {
                    withContext(Dispatchers.IO) {
                        if (text.isNullOrEmpty()) throw IOException()
                        val output = resolver.openOutputStream(uri, "wt") ?: throw IOException()
                        output.bufferedWriter(Charsets.UTF_8).use { it.write(text) }
                    }
                    "已保存 Markdown 文件"
                } catch (_: java.io.IOException) {
                    "保存失败，请重新选择位置"
                } catch (_: SecurityException) {
                    "没有写入权限，请重新选择位置"
                } finally {
                    saving = false
                }
                feedback.showSnackbar(result)
            }
        }
    }
    LaunchedEffect(rows.size, rows.lastOrNull()?.text?.length) {
        if (rows.isNotEmpty()) list.scrollToItem(rows.lastIndex)
    }
    Scaffold(
        snackbarHost = { SnackbarHost(feedback) },
        topBar = {
            TopAppBar(title = {
                Column {
                    Text("直连聊天", style = MaterialTheme.typography.titleMedium)
                    Text(vm.connection?.model.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }, actions = {
                TextButton(onClick = { confirmClear = true }, enabled = !vm.busy && !saving && rows.isNotEmpty()) {
                    Text("清空")
                }
                TextButton(onClick = onAgents, enabled = !saving && !vm.busy) { Text("智能体") }
            })
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            if (rows.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("开始新对话", style = MaterialTheme.typography.headlineSmall)
                }
            } else {
                LazyColumn(Modifier.weight(1f), state = list, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(rows, key = { it.id }) { msg ->
                        MessageBubble(msg, chatSize, emptyList(), false, false, {}, {},
                            assistantName = vm.connection?.model.orEmpty())
                        if (msg.role == "assistant" && !msg.streaming && msg.text.isNotBlank()) {
                            TextButton(enabled = !saving, onClick = {
                                pendingId = msg.id
                                save.launch("Reply-${System.currentTimeMillis()}.md")
                            }) { Text("另存到手机") }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(vm.draft, { vm.draft = it }, Modifier.weight(1f),
                    placeholder = { Text("输入消息") }, maxLines = 5, shape = MaterialTheme.shapes.medium)
                Button(onClick = { if (vm.busy) vm.stop() else vm.send() },
                    enabled = vm.busy || vm.draft.isNotBlank(), contentPadding = PaddingValues(12.dp)) {
                    Text(if (vm.busy) "停止" else "发送")
                }
            }
        }
    }
    if (confirmClear) AlertDialog(onDismissRequest = { confirmClear = false },
        title = { Text("清空直连聊天与草稿？") },
        confirmButton = { TextButton(onClick = { vm.clear(); confirmClear = false }) { Text("清空") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("取消") } })
}
