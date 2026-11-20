package com.personalhub.hermesclient.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.personalhub.hermesclient.data.ProjectInfo
import kotlinx.coroutines.launch

@Composable
internal fun ProjectEditorDialog(
    project: ProjectInfo?,
    viewModel: ChatViewModel,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
    onDelete: (ProjectInfo) -> Unit
) {
    val originalName = rememberSaveable(project?.id) { project?.name.orEmpty() }
    val originalDescription = rememberSaveable(project?.id) { project?.description.orEmpty() }
    var name by rememberSaveable(project?.id) { mutableStateOf(originalName) }
    var description by rememberSaveable(project?.id) { mutableStateOf(originalDescription) }
    var path by rememberSaveable(project?.id) { mutableStateOf("") }
    var replacing by rememberSaveable(project?.id) { mutableStateOf<String?>(null) }
    var removing by rememberSaveable(project?.id) { mutableStateOf<String?>(null) }
    var browsing by rememberSaveable(project?.id) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun submit(close: Boolean = false, action: suspend () -> String?) {
        busy = true
        error = null
        scope.launch {
            try {
                error = action()
                if (error == null) {
                    path = ""
                    replacing = null
                    removing = null
                    onSaved()
                    if (close) onDismiss()
                }
            } finally {
                busy = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (project == null) "新建项目" else "编辑项目") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), enabled = !busy,
                    label = { Text("项目名称") }, singleLine = true)
                OutlinedTextField(description, { description = it }, Modifier.fillMaxWidth(), enabled = !busy,
                    label = { Text("描述（可选）") }, maxLines = 3)

                if (project != null) {
                    HorizontalDivider()
                    Text("工作区目录", style = MaterialTheme.typography.titleSmall)
                    if (project.folders.isEmpty()) Text("请添加一个工作区目录")
                    for (folder in project.folders) {
                        val primary = folder == project.primaryPath
                        if (primary) Text("主目录", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                        Text(folder, style = MaterialTheme.typography.bodyMedium)
                        if (removing == folder) {
                            Text("从「${project.name}」移除此工作区关联？目录和文件会保留。")
                            Row {
                                TextButton(onClick = { removing = null }, enabled = !busy) { Text("取消") }
                                TextButton(onClick = {
                                    submit { viewModel.changeProjectFolder(project.id, folder, remove = true) }
                                }, enabled = !busy) { Text("移除", color = MaterialTheme.colorScheme.error) }
                            }
                        } else {
                            Row {
                                if (!primary) TextButton(onClick = {
                                    submit { viewModel.changeProjectFolder(project.id, folder, remove = false) }
                                }, enabled = !busy) { Text("设为主目录") }
                                TextButton(onClick = {
                                    replacing = folder
                                    removing = null
                                    path = folder
                                }, enabled = !busy) { Text("更换") }
                                TextButton(onClick = { removing = folder }, enabled = !busy) { Text("移除") }
                            }
                        }
                        HorizontalDivider()
                    }
                    replacing?.let { Text("正在更换 $it", style = MaterialTheme.typography.labelMedium) }
                }

                Text(when {
                    project == null -> "主目录"
                    replacing != null -> "新工作区路径"
                    else -> "添加工作区路径"
                }, style = MaterialTheme.typography.titleSmall)
                if (path.isNotBlank()) Text(path, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { browsing = true }, enabled = !busy) {
                    Text(if (path.isBlank()) "浏览 Ubuntu 目录" else "重新选择目录")
                }
                Text("新会话从主目录开始。", style = MaterialTheme.typography.bodySmall)
                if (project != null) {
                    Row {
                        replacing?.let {
                            TextButton(onClick = { replacing = null; path = "" }, enabled = !busy) { Text("取消更换") }
                        }
                        TextButton(
                            onClick = { submit { viewModel.addProjectFolder(project.id, path, replacing) } },
                            enabled = !busy && path.isNotBlank()
                        ) { Text(if (replacing == null) "添加目录" else "确认更换") }
                    }
                    TextButton(onClick = { onDelete(project) }, enabled = !busy) {
                        Text("删除项目", color = MaterialTheme.colorScheme.error)
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    submit(close = true) {
                        if (project == null) viewModel.createProject(name, description, path)
                        else viewModel.updateProject(project.id,
                            name.takeUnless { it == originalName },
                            description.takeUnless { it == originalDescription })
                    }
                },
                enabled = !busy && name.isNotBlank() && if (project == null) path.isNotBlank() else path.isBlank()
            ) { Text(if (busy) "处理中…" else if (project == null) "新建" else "保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("关闭") } }
    )
    if (browsing) {
        ProjectFolderPicker(
            files = viewModel.files,
            standalone = viewModel.config.workspace,
            initialPath = path.ifBlank { project?.primaryPath.orEmpty() },
            onDismiss = { browsing = false },
            onSelect = {
                path = it
                error = null
                browsing = false
            }
        )
    }
}

@Composable
internal fun NamedDeleteDialog(
    kind: String, name: String, detail: String, onDismiss: () -> Unit, delete: suspend () -> String?
) {
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("删除$kind") },
        text = {
            Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("将删除$kind「$name」。", style = MaterialTheme.typography.titleSmall)
                Text(detail)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                busy = true
                scope.launch {
                    try {
                        error = delete()
                        if (error == null) onDismiss()
                    } finally {
                        busy = false
                    }
                }
            }, enabled = !busy) {
                Text(if (busy) "删除中…" else "删除$kind", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("取消") } }
    )
}
