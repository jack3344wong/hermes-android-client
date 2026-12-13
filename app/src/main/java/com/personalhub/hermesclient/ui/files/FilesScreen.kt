package com.personalhub.hermesclient.ui.files

import android.app.Activity
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.personalhub.hermesclient.ui.LibraryStatus
import com.personalhub.hermesclient.ui.LibraryTopBar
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
    val sessionCwd by viewModel.sessionCwd.collectAsStateWithLifecycle()
    val api = viewModel.files
    var serverHome by rememberSaveable { mutableStateOf("") }
    val roots = buildMap {
        (listOfNotNull(currentProject) + projects).distinctBy { it.id }.forEach { project ->
            val paths = (listOf(project.primaryPath) + project.folders).filter { it.startsWith('/') }.distinct()
            paths.forEach { folder ->
                put(folder, if (paths.size == 1) project.name else "${project.name} · ${folder.substringAfterLast('/')}")
            }
        }
        val activeCwd = sessionCwd?.trim()?.trimEnd('/')
        if (!activeCwd.isNullOrBlank() && activeCwd.startsWith('/') && activeCwd !in this) {
            put(activeCwd, "当前会话目录")
        }
        val home = serverHome.trim().trimEnd('/')
        if (home.startsWith('/') && home !in this) {
            put(home, "服务器默认目录")
        }
    }
    val preferredRoot = currentProject?.primaryPath?.takeIf { it.startsWith('/') }
        ?: sessionCwd?.takeIf { it.startsWith('/') }
        ?: serverHome.takeIf { it.startsWith('/') }
        ?: roots.keys.firstOrNull().orEmpty()

    var root by rememberSaveable { mutableStateOf(preferredRoot) }
    var path by rememberSaveable { mutableStateOf(preferredRoot) }
    var pendingDownload by rememberSaveable { mutableStateOf<String?>(null) }
    var showRoots by remember { mutableStateOf(false) }
    var entries by remember { mutableStateOf(emptyList<WorkspaceFile>()) }
    var loading by remember { mutableStateOf(true) }
    var transferring by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf<String?>(null) }
    var transferError by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val busy = loading || transferring

    LaunchedEffect(viewModel) {
        viewModel.loadProjects()
        if (serverHome.isBlank()) {
            try {
                serverHome = api.defaultDirectory()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (root.isBlank()) {
                    error = e.message ?: "无法读取服务器默认目录"
                    loading = false
                }
            }
        }
    }
    LaunchedEffect(preferredRoot) {
        if (root.isBlank() && preferredRoot.startsWith('/')) {
            root = preferredRoot
            path = preferredRoot
        }
    }
    LaunchedEffect(root, path, refresh) {
        if (root.isBlank() || path.isBlank()) return@LaunchedEffect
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
            transferError = null
            status = null
            scope.launch {
                try {
                    saveWorkspaceFile(resolver, api, boundary, source, uri)
                    status = "已保存到手机"
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    status = null
                    transferError = e.message ?: "下载失败"
                } finally {
                    transferring = false
                }
            }
        }
    }

    fun open(directory: String) {
        path = directory
        status = null
        transferError = null
        error = null
    }

    BackHandler {
        if (!transferring) {
            if (path == root) onBack() else open(path.substringBeforeLast('/'))
        }
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            LibraryTopBar("服务器文件", onBack, { refresh++ }, busy, canGoBack = !transferring)
        }
    ) { padding ->
        val colors = MaterialTheme.colorScheme
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Surface(
                    color = colors.surfaceContainer,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, colors.outlineVariant)
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("工作区", style = MaterialTheme.typography.labelLarge, color = colors.primary)
                        Column {
                            OutlinedButton(
                                enabled = !transferring,
                                onClick = { showRoots = true },
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.small
                            ) {
                                Text(
                                    "${roots[root] ?: root.substringAfterLast('/').ifBlank { "选择目录" }} ▾",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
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
                        Text(path, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant)
                        if (path != root) {
                            TextButton(enabled = !transferring, onClick = { open(path.substringBeforeLast('/')) }) {
                                Text("上一级")
                            }
                        }
                    }
                }
            }

            if (loading || error != null || entries.isEmpty()) {
                item {
                    LibraryStatus(loading, "正在读取目录", error, "此目录为空", onRetry = { refresh++ })
                }
            }
            if (transferring || status != null) {
                item { LibraryStatus(transferring, "正在下载", null, status, onRetry = {}) }
            }
            transferError?.let { message ->
                item {
                    Text("下载失败 · $message", Modifier.padding(horizontal = 4.dp),
                        color = colors.error, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (entries.isNotEmpty()) {
                item {
                    Text("目录内容 · ${entries.size} 项", Modifier.padding(start = 4.dp, top = 6.dp),
                        color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                }
            }

            items(entries, key = { it.path }) { file ->
                val shape = MaterialTheme.shapes.medium
                val border = BorderStroke(1.dp, colors.outlineVariant)
                if (file.directory) {
                    Surface(
                        onClick = { open(file.path) },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                        color = colors.surfaceContainerLow,
                        shape = shape,
                        border = border
                    ) {
                        Row(
                            Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(painterResource(R.drawable.ic_workspace), "文件夹", tint = colors.primary)
                            Text(file.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                            Text("›", color = colors.onSurfaceVariant)
                        }
                    }
                } else {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = colors.surfaceContainerLow,
                        shape = shape,
                        border = border
                    ) {
                        Column(Modifier.padding(start = 14.dp, end = 10.dp, top = 12.dp)) {
                            Text(file.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            file.size?.let {
                                Text(Formatter.formatShortFileSize(context, it), style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant)
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(enabled = !busy, onClick = {
                                    pendingDownload = file.path
                                    download.launch(createDocumentIntent(file.name, file.mimeType))
                                }) {
                                    Icon(painterResource(R.drawable.ic_download), null, Modifier.size(18.dp))
                                    Text("下载", Modifier.padding(start = 4.dp))
                                }
                                TextButton(enabled = !busy, onClick = { onReferenceFile(file.path) }) { Text("在聊天引用") }
                            }
                        }
                    }
                }
            }
        }
    }
}
