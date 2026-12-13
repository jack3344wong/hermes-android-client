package com.personalhub.hermesclient.ui.chat

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.personalhub.hermesclient.data.DashboardGit
import com.personalhub.hermesclient.data.GitChange
import com.personalhub.hermesclient.data.GitStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private data class GitSnapshot(val root: String, val status: GitStatus, val changes: List<GitChange>)

@Composable
internal fun ProjectGitDialog(
    git: DashboardGit,
    folders: List<String>,
    onClose: () -> Unit,
    onCommitted: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var folder by remember(folders) { mutableStateOf(folders.first()) }
    var folderMenu by remember { mutableStateOf(false) }
    var snapshot by remember(folder) { mutableStateOf<GitSnapshot?>(null) }
    var message by remember(folder) { mutableStateOf("") }
    var error by remember(folder) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(true) }
    var confirming by remember { mutableStateOf(false) }
    var diffFile by remember { mutableStateOf<GitChange?>(null) }

    suspend fun readSnapshot(): GitSnapshot? {
        val root = git.root(folder) ?: return null
        val status = git.status(root) ?: return null
        return GitSnapshot(root, status, git.changes(root))
    }

    suspend fun refresh() {
        busy = true
        error = null
        try {
            snapshot = readSnapshot()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "无法读取 Git 状态"
        } finally {
            busy = false
        }
    }

    LaunchedEffect(folder) { refresh() }
    val current = snapshot
    val commitMessage = message.trim()
    val canCommit = !busy && error == null && current != null &&
        current.changes.isNotEmpty() && current.status.conflicted == 0 &&
        !current.status.detached && commitMessage.isNotEmpty()

    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text("Git 变更") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (folders.size > 1) {
                    Row {
                        TextButton(onClick = { folderMenu = true }, enabled = !busy) {
                            Text(folder, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        DropdownMenu(expanded = folderMenu, onDismissRequest = { folderMenu = false }) {
                            folders.forEach { path ->
                                DropdownMenuItem(text = { Text(path) }, onClick = {
                                    folderMenu = false
                                    folder = path
                                })
                            }
                        }
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (current == null && !busy && error == null) Text("此目录没有可用的 Git 工作区。")
                if (current != null) {
                    Text(current.root, style = MaterialTheme.typography.bodySmall)
                    val branch = current.status.branch ?: "分离 HEAD"
                    Text("$branch · ${current.changes.size} 项变更 · ${current.status.staged} 项已暂存")
                    when {
                        current.status.conflicted > 0 -> Text("请先在服务器上解决 Git 冲突。")
                        current.status.detached -> Text("请先在服务器上切换到分支。")
                        current.changes.isEmpty() -> Text("工作区没有待提交的变更。")
                    }
                    LazyColumn(Modifier.heightIn(max = 180.dp)) {
                        items(current.changes) { file ->
                            TextButton(onClick = { diffFile = file }, enabled = !busy) {
                                val state = when (file.status) {
                                    "?" -> "新增"
                                    "A" -> "新增"
                                    "D" -> "删除"
                                    "R" -> "重命名"
                                    "U" -> "冲突"
                                    else -> "修改"
                                }
                                Text("$state  ${file.path}", maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    if (current.changes.isNotEmpty()) {
                        OutlinedTextField(
                            value = message,
                            onValueChange = { message = it },
                            enabled = !busy,
                            label = { Text("提交说明") },
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { confirming = true }, enabled = canCommit) { Text("提交全部变更") }
        },
        dismissButton = {
            TextButton(onClick = { scope.launch { refresh() } }, enabled = !busy) { Text("刷新") }
            TextButton(onClick = onClose, enabled = !busy) { Text("关闭") }
        }
    )

    diffFile?.let { file ->
        if (current != null) GitDiffDialog(git, current.root, file) { diffFile = null }
    }
    if (confirming && current != null) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("提交全部变更？") },
            text = { Text("将暂存并提交 ${current.status.branch} 分支的全部变更（含新文件），提交保存在服务器上。\n\n$commitMessage") },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("取消") } },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    busy = true
                    scope.launch {
                        var stagingStarted = false
                        try {
                            val latest = readSnapshot()
                            if (latest != current) {
                                snapshot = latest
                                error = "工作区已有新变化，请刷新核对后再提交。"
                                return@launch
                            }
                            stagingStarted = true
                            git.stageAll(current.root)
                            val staged = git.status(current.root)
                            check(staged != null && staged.staged > 0 &&
                                staged.conflicted == 0 && staged.branch == current.status.branch) {
                                "暂存区或分支状态发生变化"
                            }
                            git.commit(current.root, commitMessage)
                            onCommitted()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            val detail = e.message ?: "Git 操作失败"
                            error = if (stagingStarted) {
                                "$detail。请刷新核对提交结果和暂存区后再试。"
                            } else detail
                        } finally {
                            busy = false
                        }
                    }
                }) { Text("确认提交") }
            }
        )
    }
}

@Composable
private fun GitDiffDialog(git: DashboardGit, root: String, file: GitChange, onClose: () -> Unit) {
    var diff by remember(root, file) { mutableStateOf<String?>(null) }
    LaunchedEffect(root, file) {
        diff = try {
            git.diff(root, file).ifBlank { "没有可显示的文本差异。" }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.message ?: "无法读取差异"
        }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(file.path, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            val content = diff
            if (content == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else Text(
                content,
                modifier = Modifier.heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()),
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodySmall
            )
        },
        confirmButton = { TextButton(onClick = onClose) { Text("返回") } }
    )
}
