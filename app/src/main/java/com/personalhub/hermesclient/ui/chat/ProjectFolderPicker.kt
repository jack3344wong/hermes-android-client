package com.personalhub.hermesclient.ui.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.personalhub.hermesclient.R
import com.personalhub.hermesclient.data.DashboardFiles
import com.personalhub.hermesclient.data.HermesConfig
import com.personalhub.hermesclient.data.WorkspaceListing
import kotlinx.coroutines.CancellationException

/**
 * 目录选择器。默认打开服务器主目录，而不是写死的某个项目根目录：主机上被移走的路径
 * （例如已被移走或删除的旧项目目录）只会让对话框停在 HTTP 404，用户还得自己猜怎么退出去。
 * 这里另外给一个路径输入框，长路径可以直接粘贴。
 */
@Composable
internal fun ProjectFolderPicker(
    files: DashboardFiles,
    initialPath: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    var home by rememberSaveable { mutableStateOf("") }
    var path by rememberSaveable { mutableStateOf(initialPath.trim()) }
    var input by rememberSaveable(path) { mutableStateOf(path) }
    var refresh by remember { mutableIntStateOf(0) }
    var listing by remember(path, refresh) { mutableStateOf<WorkspaceListing?>(null) }
    var error by remember(path, refresh) { mutableStateOf<String?>(null) }

    LaunchedEffect(path, refresh) {
        listing = null
        error = null
        try {
            val result = files.projectFolderTree(path)
            listing = result
            if (path.isBlank() && result.path.startsWith('/')) {
                home = result.path
                path = result.path
            } else if (home.isBlank()) {
                home = runCatching { files.defaultDirectory() }.getOrDefault("")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = pickerError(path.ifBlank { "默认目录" }, e.message)
        }
    }

    val current = listing?.path ?: path
    val canSelect = listing != null && current.startsWith('/') && current != "/"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择服务器工作区") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(current, style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        path = current.trimEnd('/').substringBeforeLast('/').ifEmpty { "/" }
                    }, enabled = current.startsWith('/') && current != "/") { Text("上一级") }
                    TextButton(onClick = { path = home }, enabled = current != home) { Text("主目录") }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall,
                        label = { Text("直接输入路径", style = MaterialTheme.typography.labelSmall) }
                    )
                    TextButton(
                        onClick = {
                            val next = input.trim().replace('\\', '/').trimEnd('/').ifEmpty { "/" }
                            path = next
                        },
                        enabled = input.trim().replace('\\', '/').let { it.startsWith("/") && !it.startsWith("//") } && input.trim().trimEnd('/') != current
                    ) { Text("跳转") }
                }
                HorizontalDivider()
                when {
                    error != null -> {
                        Text(error.orEmpty(), color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { refresh++ }) { Text("重试") }
                    }
                    listing == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    listing?.entries.isNullOrEmpty() -> Text("没有子目录")
                    else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 280.dp)) {
                        items(listing?.entries.orEmpty()) { folder ->
                            Row(
                                Modifier.fillMaxWidth().clickable { path = folder.path }.padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(painterResource(R.drawable.ic_workspace), null, tint = MaterialTheme.colorScheme.primary)
                                Text(folder.name, Modifier.weight(1f))
                                Text("›")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSelect(current) }, enabled = canSelect) { Text("选择此目录") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

/** 把 Dashboard 的英文 detail 换成能照着做的提示。 */
private fun pickerError(path: String, raw: String?): String {
    val detail = raw.orEmpty()
    return when {
        detail.contains("Path not found") || detail.contains("HTTP 404") ->
            "目录不存在：$path\n点「上一级」或「主目录」返回，也可以在上面输入路径后点「跳转」。"
        detail.contains("Path is not a directory") || detail.contains("HTTP 400") ->
            "这不是一个目录：$path"
        detail.isBlank() -> "无法读取目录：$path"
        else -> detail
    }
}
