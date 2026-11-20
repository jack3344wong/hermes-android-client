package com.personalhub.hermesclient.ui.files

import android.app.Activity
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalhub.hermesclient.R
import com.personalhub.hermesclient.data.HermesConfig
import com.personalhub.hermesclient.data.WorkspaceFile
import com.personalhub.hermesclient.ui.chat.ChatViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesScreen(
    onBack: () -> Unit,
    onReferenceFile: (String) -> Unit,
    viewModel: ChatViewModel = viewModel()
) {
    val context = LocalContext.current
    val resolver = context.contentResolver
    val scope = rememberCoroutineScope()
    val currentProject by viewModel.currentProject.collectAsStateWithLifecycle()
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val api = viewModel.files
    val unassigned = viewModel.config.workspace
    val initialRoot = currentProject?.primaryPath?.takeIf { it.isNotBlank() } ?: unassigned
    val roots = buildMap {
        put(unassigned, "非项目会话")
        (listOfNotNull(currentProject) + projects).distinctBy { it.id }.forEach { project ->
            val paths = (listOf(project.primaryPath) + project.folders).filter { it.startsWith('/') }.distinct()
            paths.forEach { folder ->
                put(folder, if (paths.size == 1) project.name else "${project.name} · ${folder.substringAfterLast('/')}")
            }
        }
    }

    var root by rememberSaveable { mutableStateOf(initialRoot) }
    var path by rememberSaveable { mutableStateOf(initialRoot) }
    var pendingDownload by rememberSaveable { mutableStateOf<String?>(null) }
    var showRoots by remember { mutableStateOf(false) }
    var entries by remember { mutableStateOf(emptyList<WorkspaceFile>()) }
    var loading by remember { mutableStateOf(true) }
    var transferring by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val busy = loading || transferring

    LaunchedEffect(viewModel) { viewModel.loadProjects() }
    LaunchedEffect(root, path, refresh) {
        loading = true
        entries = emptyList()
        try {
            entries = api.list(root, path).entries
            error = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "无法读取目录"
        } finally {
            loading = false
        }
    }

    val download = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val source = pendingDownload
        pendingDownload = null
        val uri = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && uri != null && source != null) {
            val boundary = root
            transferring = true
            error = null
            status = "正在下载…"
            scope.launch {
                try {
                    saveWorkspaceFile(resolver, api, boundary, source, uri)
                    status = "已保存到手机"
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    status = null
                    error = e.message ?: "下载失败"
                } finally {

                    transferring = false
                }
            }
        }
    }

    fun open(directory: String) {
        path = directory
        status = null
        error = null
    }

    BackHandler {
        if (!transferring) {
            if (path == root) onBack() else open(path.substringBeforeLast('/'))
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("服务器文件") },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = !transferring) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回聊天")
                    }
                },
                actions = {
                    TextButton(enabled = !busy, onClick = { refresh++ }) { Text("刷新") }
                }
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    OutlinedButton(
                        enabled = !transferring,
                        onClick = { showRoots = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Text("${roots[root] ?: root.substringAfterLast('/')} ▾", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    DropdownMenu(expanded = showRoots, onDismissRequest = { showRoots = false }) {
                        roots.forEach { (folder, title) ->
                            DropdownMenuItem(text = { Text(title) }, onClick = {
                                showRoots = false
                                root = folder
                                open(folder)
                            })
                        }
                    }
                }

            }
            Text(path, style = MaterialTheme.typography.bodySmall)
            if (path != root) {
                TextButton(enabled = !transferring, onClick = { open(path.substringBeforeLast('/')) }) {
                    Text("上一级")
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (!busy && entries.isEmpty() && error == null) Text("此目录为空")
            LazyColumn(Modifier.weight(1f)) {
                items(entries) { file ->
                    if (file.directory) {
                        TextButton(enabled = !busy, onClick = { open(file.path) }, modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Icon(painterResource(R.drawable.ic_workspace), null, tint = MaterialTheme.colorScheme.primary)
                                Text(file.name, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
                                Text("›")
                            }
                        }
                    } else {
                        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                            Text(file.name, style = MaterialTheme.typography.bodyLarge)
                            file.size?.let { Text(Formatter.formatShortFileSize(context, it), style = MaterialTheme.typography.bodySmall) }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(enabled = !busy, onClick = {
                                    pendingDownload = file.path
                                    download.launch(createDocumentIntent(file.name, file.mimeType))
                                }) {
                                    Icon(painterResource(R.drawable.ic_download), null, Modifier.size(20.dp))
                                    Text("下载", Modifier.padding(start = 4.dp))
                                }
                                TextButton(enabled = !busy, onClick = { onReferenceFile(file.path) }) { Text("在聊天引用") }
                            }
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}
