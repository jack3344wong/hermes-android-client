package com.personalhub.hermesclient.ui.chat

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.personalhub.hermesclient.R
import com.personalhub.hermesclient.data.HermesConfig
import com.personalhub.hermesclient.data.ModelInfo
import com.personalhub.hermesclient.data.ModelProvider
import com.personalhub.hermesclient.data.ProjectInfo
import com.personalhub.hermesclient.data.SessionInfo
import com.personalhub.hermesclient.data.SkillCommand
import com.personalhub.hermesclient.data.applySkillChoice
import com.personalhub.hermesclient.data.atomicSkillDeletion
import com.personalhub.hermesclient.data.leadingSkills
import com.personalhub.hermesclient.data.skillTrigger
import com.personalhub.hermesclient.ui.files.FilePreviewScreen
import com.personalhub.hermesclient.ui.files.createDocumentIntent
import com.personalhub.hermesclient.ui.files.pickAttachment
import com.personalhub.hermesclient.ui.files.saveWorkspaceFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val EFFORT_LEVELS = listOf("none", "minimal", "low", "medium", "high", "xhigh", "max", "ultra")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    chatSize: Int,
    onAgents: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenSkills: () -> Unit,
    input: String,
    onInputChange: (String) -> Unit,
    viewModel: ChatViewModel = viewModel()
) {
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val isStreaming by viewModel.isStreaming.collectAsStateWithLifecycle()
    val attachment by viewModel.attachment.collectAsStateWithLifecycle()
    val uploading by viewModel.uploading.collectAsStateWithLifecycle()
    val providers by viewModel.modelProviders.collectAsStateWithLifecycle()
    val currentModel by viewModel.currentModel.collectAsStateWithLifecycle()
    val currentEffort by viewModel.currentEffort.collectAsStateWithLifecycle()
    val modelLoading by viewModel.modelLoading.collectAsStateWithLifecycle()
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val currentSessionId by viewModel.currentSessionId.collectAsStateWithLifecycle()
    val currentSessionTitle by viewModel.currentSessionTitle.collectAsStateWithLifecycle()
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val hiddenProjects by viewModel.hiddenProjects.collectAsStateWithLifecycle()
    var hideId by rememberSaveable { mutableStateOf<String?>(null) }
    var restoringProjects by rememberSaveable { mutableStateOf(false) }
    val currentProject by viewModel.currentProject.collectAsStateWithLifecycle()
    val sessionCwd by viewModel.sessionCwd.collectAsStateWithLifecycle()
    val agentPhoto by viewModel.agentPhoto.collectAsStateWithLifecycle()
    val agentLabel by viewModel.agentLabel.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) {
        viewModel.refreshCurrentAgentIdentity()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onChatVisible() }
    val reconnecting by viewModel.reconnecting.collectAsStateWithLifecycle()
    val interaction by viewModel.interaction.collectAsStateWithLifecycle()
    val running by viewModel.runningStatus.collectAsStateWithLifecycle()
    var cursor by remember { mutableIntStateOf(input.length) }
    var skillMenuExpanded by remember { mutableStateOf(false) }
    val trigger = skillTrigger(input, cursor)
    val query = trigger?.query
    val showSkills = (query != null || skillMenuExpanded) && !isStreaming
    val recentSkills by viewModel.recentSkills.collectAsStateWithLifecycle()
    var skillRevision by remember { mutableIntStateOf(0) }
    var skillOptions by remember(showSkills, currentSessionId, currentProject?.id) {
        mutableStateOf<List<SkillCommand>?>(null)
    }
    var skillError by remember(showSkills, currentSessionId, currentProject?.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(showSkills, currentSessionId, currentProject?.id, skillRevision) {
        if (showSkills) {
            skillOptions = null
            skillError = null
            try {
                skillOptions = viewModel.availableSkillCommands()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                skillError = e.message ?: "无法读取技能"
            }
        }
    }
    LaunchedEffect(isStreaming) {
        if (isStreaming) skillMenuExpanded = false
    }
    val selectSkill: (SkillCommand) -> Unit = { skill ->
        val chosen = applySkillChoice(input, trigger, skill.command, skillOptions.orEmpty())
        cursor = chosen.length
        onInputChange(chosen)
        viewModel.recordSkillChoice(skill.command)
    }

    var catalogError by remember { mutableStateOf<String?>(null) }
    var showModelMenu by remember { mutableStateOf(false) }
    var pendingConfirm by remember { mutableStateOf<Pair<String, String>?>(null) }
    var confirmMsg by remember { mutableStateOf("") }
    var deleteSessionTarget by remember { mutableStateOf<SessionInfo?>(null) }
    var deleteProjectTarget by remember { mutableStateOf<ProjectInfo?>(null) }
    var creatingProject by rememberSaveable { mutableStateOf(false) }
    var editingProjectId by rememberSaveable { mutableStateOf<String?>(null) }
    var showGit by remember(currentProject?.id, sessionCwd) { mutableStateOf(false) }
    val gitFolders = currentProject?.let { (listOf(it.primaryPath) + it.folders).filter(String::isNotBlank).distinct() }
        ?: emptyList()
    var drawerMsg by remember { mutableStateOf<String?>(null) }
    var drawerLoading by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val snackbar = remember { SnackbarHostState() }
    val resolver = LocalContext.current.applicationContext.contentResolver
    val latestInput by rememberUpdatedState(input)
    var selecting by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    var downloadPath by rememberSaveable { mutableStateOf<String?>(null) }
    var downloadRoot by rememberSaveable { mutableStateOf<String?>(null) }
    // 产物应用内预览目标：非空时在对话上叠加全屏预览层，返回后对话状态原样保留。
    var previewPath by rememberSaveable { mutableStateOf<String?>(null) }
    var previewRoot by rememberSaveable { mutableStateOf<String?>(null) }
    val fileRoots = currentProject?.let { (listOf(it.primaryPath) + it.folders).filter { p -> p.startsWith('/') }.distinct() }
        ?: listOfNotNull(sessionCwd?.takeIf { it.startsWith('/') })
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            selecting = true
            scope.launch {
                try {
                    viewModel.setAttachment(pickAttachment(resolver, uri))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    snackbar.showSnackbar(e.message ?: "无法打开文件")
                } finally {
                    selecting = false
                }
            }
        }
    }
    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data
        val path = downloadPath
        val root = downloadRoot
        downloadPath = null
        downloadRoot = null
        if (result.resultCode == Activity.RESULT_OK && uri != null && path != null && root != null) {
            downloading = true
            scope.launch {
                val status = try {
                    saveWorkspaceFile(resolver, viewModel.files, root, path, uri)
                    "已保存到手机"
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    e.message ?: "下载失败"
                } finally {
                    downloading = false
                }
                snackbar.showSnackbar(status)
            }
        }
    }

    LaunchedEffect(
        messages.size,
        messages.lastOrNull()?.text?.length,
        messages.lastOrNull()?.reasoning?.length,
        messages.lastOrNull()?.tools?.size
    ) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1)
    }

    BackHandler(enabled = drawerState.isOpen) { scope.launch { drawerState.close() } }
    // 预览打开时系统返回键先关闭预览层，回到原对话。
    BackHandler(enabled = previewPath != null) { previewPath = null; previewRoot = null }
    LaunchedEffect(drawerState.isOpen) {
        if (drawerState.isOpen) {
            drawerMsg = null
            drawerLoading = true
            try {
                val projectError = viewModel.loadProjects()
                val project = viewModel.currentProject.value
                val sessionError = if (project == null) viewModel.loadSessions()
                    else viewModel.loadProjectSessions(project)
                drawerMsg = projectError ?: sessionError
            } finally {
                drawerLoading = false
            }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            SessionDrawer(
                sessions = sessions,
                projects = projects,
                hiddenCount = hiddenProjects.size,
                onShowHidden = { restoringProjects = true },
                onHide = { hideId = it.id },
                selectedProjectId = currentProject?.id,
                currentId = currentSessionId,
                message = drawerMsg,
                loading = drawerLoading,
                onSelectProject = { p ->
                    viewModel.selectProject(p)
                    scope.launch { drawerMsg = viewModel.loadProjectSessions(p) }
                },
                onClearProject = {
                    viewModel.selectProject(null)
                    scope.launch { drawerMsg = viewModel.loadSessions() }
                },
                onNew = {
                    viewModel.newSession()
                    drawerMsg = null
                    scope.launch { drawerState.close() }
                },
                onCreateProject = { creatingProject = true },
                onEditProject = { editingProjectId = it.id },
                onOpenSkills = onOpenSkills,
                onOpenFiles = onOpenFiles,
                onOpenSettings = onOpenSettings,
                onShowAll = { scope.launch { drawerMsg = viewModel.loadSessions() } },
                onOpen = { id ->
                    scope.launch {
                        drawerMsg = viewModel.openSession(id)
                        drawerState.close()
                    }
                },
                onDelete = { deleteSessionTarget = it }
            )
        }
    ) {
      Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            val hasSessionTitle = !currentSessionTitle.isNullOrBlank()
                            val subtitle = if (hasSessionTitle) {
                                listOfNotNull(agentLabel, currentProject?.name).joinToString(" · ")
                            } else {
                                currentProject?.name.orEmpty()
                            }
                            Text(
                                currentSessionTitle?.takeIf { it.isNotBlank() } ?: agentLabel,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (subtitle.isNotBlank()) {
                                Text(
                                    subtitle,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Default.Menu, contentDescription = "会话和项目", tint = MaterialTheme.colorScheme.primary)
                        }
                    },
                    actions = {
                        TextButton(onClick = onAgents, enabled = !downloading) { Text("智能体") }
                        if (gitFolders.isNotEmpty()) {
                            TextButton(onClick = { showGit = true }) { Text("Git") }
                        }
                        IconButton(onClick = onOpenSettings, enabled = !downloading) {
                            Icon(Icons.Default.Settings, contentDescription = "设置", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                )
            }
        ) { padding ->
            Column(
                Modifier
                    .padding(padding)
                    .fillMaxSize()
            ) {
                if (messages.isEmpty()) {
                    ChatWelcome(
                        agentPhoto = agentPhoto,
                        modifier = Modifier.weight(1f),
                        projectName = currentProject?.name,
                        needsLogin = !viewModel.config.isDashConfigured,
                        onOpenFiles = onOpenFiles,
                        onOpenSkills = onOpenSkills,
                        onOpenSettings = onOpenSettings
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(22.dp)
                    ) {
                        items(messages, key = { it.id }) { msg ->
                            MessageBubble(
                                msg, chatSize, fileRoots, !downloading,
                                assistantName = agentLabel, agentPhoto = agentPhoto,
                                canRefresh = currentSessionId != null && !isStreaming,
                                onDownload = { file ->
                                    downloadPath = file.path
                                    downloadRoot = file.root
                                    saveFile.launch(createDocumentIntent(file.name))
                                },
                                onPreview = { file ->
                                    previewPath = file.path
                                    previewRoot = file.root
                                },
                                onRefresh = {
                                    scope.launch {
                                        snackbar.showSnackbar(viewModel.refreshSession() ?: "已重新加载会话")
                                    }
                                }
                            )
                        }
                    }
                }

                ModelDropdown(
                    expanded = showModelMenu,
                    onDismiss = { showModelMenu = false },
                    providers = providers,
                    current = currentModel,
                    effort = currentEffort,
                    loading = modelLoading,
                    error = catalogError,
                    onRefresh = { scope.launch { catalogError = viewModel.loadModels() } },
                    onEffort = { lv -> scope.launch { viewModel.applyEffort(lv).error?.let { catalogError = it } } },
                    onModel = { prov, model ->
                        showModelMenu = false
                        scope.launch {
                            val r = viewModel.applyModel(prov, model, false)
                            if (r.confirmRequired) {
                                confirmMsg = r.confirmMessage ?: "该模型可能费用较高，确认切换？"
                                pendingConfirm = prov to model
                            } else if (!r.ok) {
                                snackbar.showSnackbar(r.error ?: "切换失败")
                            }
                        }
                    }
                )

                if (reconnecting) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                            .background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.small)
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                        Text("正在重新连接，随后继续更新进度",
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (query != null && showSkills && !skillMenuExpanded) {
                    SkillSuggestions(
                        query, skillOptions, skillError, recentSkills,
                        onRetry = { skillRevision++ }, onSelect = selectSkill
                    )
                }
                interaction?.let { active ->
                    InteractionPrompt(
                        interaction = active,
                        onApproval = viewModel::respondApproval,
                        onClarify = viewModel::respondClarify
                    )
                }
                AnimatedVisibility(visible = running != RunningStatus.Hidden, enter = fadeIn(), exit = fadeOut()) {
                    RunningStatusBar(running)
                }
                ChatComposer(
                    input = input,
                    onInputChange = onInputChange,
                    onCursorChange = { cursor = it },
                    model = currentModel?.model?.takeIf(String::isNotBlank),
                    effort = currentEffort,
                    onModel = {
                        showModelMenu = true
                        scope.launch { catalogError = viewModel.loadModels() }
                    },
                    skillMenu = {
                        ComposerSkillMenu(
                            expanded = skillMenuExpanded && !isStreaming,
                            enabled = !isStreaming,
                            onExpandedChange = { skillMenuExpanded = it },
                            options = skillOptions,
                            error = skillError,
                            recent = recentSkills,
                            onRetry = { skillRevision++ },
                            onSelect = selectSkill
                        )
                    },
                    attachment = attachment,
                    streaming = isStreaming,
                    uploading = uploading,
                    selecting = selecting,
                    onPick = { pickFile.launch(arrayOf("*/*")) },
                    onRemove = { viewModel.setAttachment(null) },
                    onStop = viewModel::stopStreaming,
                    onSend = {
                        viewModel.sendMessage(input) {
                            if (latestInput == input) onInputChange("")
                        }
                    }
                )
            }
        }
        val previewTargetPath = previewPath
        val previewTargetRoot = previewRoot
        if (previewTargetPath != null && previewTargetRoot != null) {
            FilePreviewScreen(
                root = previewTargetRoot,
                path = previewTargetPath,
                files = viewModel.files,
                chatSize = chatSize,
                onBack = { previewPath = null; previewRoot = null },
                onDownload = {
                    // 下载回退：关闭预览层，走原有 SAF 保存流程，结果经 snackbar 提示。
                    downloadPath = previewTargetPath
                    downloadRoot = previewTargetRoot
                    previewPath = null
                    previewRoot = null
                    saveFile.launch(createDocumentIntent(previewTargetPath.substringAfterLast('/')))
                }
            )
        }
      }
    }

    if (showGit && gitFolders.isNotEmpty()) {
        ProjectGitDialog(
            git = viewModel.git,
            folders = gitFolders,
            onClose = { showGit = false },
            onCommitted = {
                showGit = false
                scope.launch { snackbar.showSnackbar("Git 提交已保存到服务器") }
            }
        )
    }

    pendingConfirm?.let { (prov, model) ->
        AlertDialog(
            onDismissRequest = { pendingConfirm = null },
            title = { Text("确认切换模型") },
            text = { Text(confirmMsg) },
            confirmButton = {
                TextButton(onClick = {
                    pendingConfirm = null
                    scope.launch { viewModel.applyModel(prov, model, true).error?.let { snackbar.showSnackbar(it) } }
                }) { Text("确认") }
            },
            dismissButton = { TextButton(onClick = { pendingConfirm = null }) { Text("取消") } }
        )
    }

    val editedProject = projects.firstOrNull { it.id == editingProjectId }
    if (creatingProject || editedProject != null) {
        ProjectEditorDialog(
            project = editedProject,
            viewModel = viewModel,
            onDismiss = { creatingProject = false; editingProjectId = null },
            onSaved = {
                scope.launch {
                    val project = viewModel.currentProject.value
                    drawerMsg = if (project == null) viewModel.loadSessions() else viewModel.loadProjectSessions(project)
                }
            },
            onDelete = {
                editingProjectId = null
                deleteProjectTarget = it
            }
        )
    }
    deleteSessionTarget?.let { session ->
        val time = formatTime(session.lastActive)
        val detail = listOfNotNull(time.ifBlank { null }, "会话 ID：${session.id}")
            .joinToString("\n")
        NamedDeleteDialog("会话", session.displayName, "$detail\n此操作不可撤销。",
            onDismiss = { deleteSessionTarget = null }) {
            viewModel.deleteSession(session.id)
        }
    }
    projects.firstOrNull { it.id == hideId }?.let { project ->
        val selected = currentProject?.id == project.id
        val blocked = selected && isStreaming
        AlertDialog(
            onDismissRequest = { hideId = null },
            title = { Text("移除项目？") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("仅从本机的项目列表移除「${project.name}」。服务器工作区、文件和历史会话全部保留。")
                    Text("可在「会话与项目 → 已移除」中恢复。")
                    if (blocked) Text("请等待当前回复结束。")
                    else if (selected) Text("当前将返回普通会话。")
                }
            },
            confirmButton = {
                TextButton(enabled = !blocked, onClick = {
                    if (viewModel.setProjectHidden(project.id, true)) {
                        hideId = null
                        if (selected) scope.launch { drawerMsg = viewModel.loadSessions() }
                    }
                }) { Text("仅从本机移除") }
            },
            dismissButton = { TextButton(onClick = { hideId = null }) { Text("取消") } }
        )
    }
    if (restoringProjects && hiddenProjects.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { restoringProjects = false },
            title = { Text("本机已移除的项目") },
            text = {
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(hiddenProjects, key = { it.id }) { project ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(project.name, Modifier.weight(1f))
                            TextButton(onClick = {
                                if (hiddenProjects.size == 1) restoringProjects = false
                                viewModel.setProjectHidden(project.id, false)
                            }) { Text("恢复") }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { restoringProjects = false }) { Text("完成") } }
        )
    }

    deleteProjectTarget?.let { project ->
        val detail = "主目录：${project.primaryPath.ifBlank { "未设置" }}\n将移除项目登记和工作区关联，磁盘文件和历史会话会保留。"
        NamedDeleteDialog("服务器项目", project.name, detail, onDismiss = { deleteProjectTarget = null }) {
            val error = viewModel.deleteProject(project.id)
            if (error == null) {
                val current = viewModel.currentProject.value
                drawerMsg = if (current == null) viewModel.loadSessions() else viewModel.loadProjectSessions(current)
            }
            error
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatWelcome(
    agentPhoto: android.graphics.Bitmap?,
    modifier: Modifier,
    projectName: String?,
    needsLogin: Boolean,
    onOpenFiles: () -> Unit,
    onOpenSkills: () -> Unit,
    onOpenSettings: () -> Unit
) {
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        if (maxHeight < 248.dp) {
            Text(
                "开始新对话",
                Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            return@BoxWithConstraints
        }
        Column(
            Modifier.widthIn(max = 420.dp).fillMaxWidth()
                .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (agentPhoto != null) AgentFace(agentPhoto,"",Modifier.size(78.dp))
            else Image(painterResource(if (MaterialTheme.colorScheme.background.luminance() < 0.4f) R.drawable.ic_wing_light else R.drawable.ic_launcher_hermes), null, Modifier.size(78.dp))
            Text(
                "开始新对话",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            if (projectName != null) {
                Text(projectName, color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge)
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                OutlinedButton(onClick = onOpenFiles, shape = MaterialTheme.shapes.small) {
                    Icon(painterResource(R.drawable.ic_workspace), null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("服务器文件")
                }
                OutlinedButton(onClick = onOpenSkills, shape = MaterialTheme.shapes.small) { Text("已安装技能") }
            }
            if (needsLogin) {
                TextButton(onClick = onOpenSettings) { Text("登录 Dashboard") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SessionDrawer(
    sessions: List<SessionInfo>,
    projects: List<ProjectInfo>,
    hiddenCount: Int,
    onShowHidden: () -> Unit,
    onHide: (ProjectInfo) -> Unit,
    selectedProjectId: String?,
    currentId: String?,
    message: String?,
    loading: Boolean,
    onSelectProject: (ProjectInfo) -> Unit,
    onClearProject: () -> Unit,
    onNew: () -> Unit,
    onCreateProject: () -> Unit,
    onEditProject: (ProjectInfo) -> Unit,
    onOpenSkills: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenSettings: () -> Unit,
    onShowAll: () -> Unit,
    onOpen: (String) -> Unit,
    onDelete: (SessionInfo) -> Unit
) {
    ModalDrawerSheet(
        Modifier.widthIn(max = 336.dp).fillMaxWidth(0.92f),
        drawerContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        drawerShape = RoundedCornerShape(topEnd = 20.dp, bottomEnd = 20.dp)
    ) {
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("会话与项目", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    Button(onClick = onNew, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("新建会话")
                    }
                }
            }
            item {
                Column(Modifier.padding(horizontal = 12.dp)) {
                    WorkspaceRow("服务器文件", false, onOpenFiles, icon = { Icon(painterResource(R.drawable.ic_workspace), null) })
                    WorkspaceRow("已安装技能", false, onOpenSkills, icon = { Text("/") })
                    WorkspaceRow("设置", false, onOpenSettings, icon = { Icon(Icons.Default.Settings, null) })
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
            }
            if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            message?.let {
                item {
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    SectionLabel("项目", Modifier.weight(1f))
                    if (selectedProjectId != null) TextButton(onClick = onClearProject) { Text("退出项目") }
                    if (hiddenCount > 0) TextButton(onClick = onShowHidden) { Text("已移除") }
                    TextButton(onClick = onCreateProject) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("新建项目", Modifier.padding(start = 4.dp))
                    }
                }
            }
            if (projects.isEmpty()) {
                item {
                    Text(
                        "暂无项目，可直接新建普通会话或创建项目",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }
            } else {
                items(projects, key = { "p_${it.id}" }) { p ->
                    var menu by remember { mutableStateOf(false) }
                    Box {
                        WorkspaceRow(p.name, selectedProjectId == p.id,
                            onClick = { onSelectProject(p) }, onEdit = { onEditProject(p) },
                            onLongClick = { menu = true })
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("打开项目") }, onClick = {
                                menu = false
                                onSelectProject(p)
                            })
                            if (selectedProjectId == p.id) {
                                DropdownMenuItem(text = { Text("退出项目") }, onClick = {
                                    menu = false
                                    onClearProject()
                                })
                            }
                            DropdownMenuItem(text = { Text("编辑项目") }, onClick = {
                                menu = false
                                onEditProject(p)
                            })
                            DropdownMenuItem(text = { Text("移除项目") }, onClick = {
                                menu = false
                                onHide(p)
                            })
                        }
                    }
                }
            }
            item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
            item {
                Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    SectionLabel("最近会话", Modifier.weight(1f))
                    TextButton(onClick = onShowAll) { Text("全部会话") }
                }
            }
            if (sessions.isEmpty()) {
                if (!loading && message == null) item {
                    Text(
                        "暂无会话",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                items(sessions, key = { "s_${it.id}" }) { s ->
                    SessionRow(
                        s = s,
                        isCurrent = s.id == currentId,
                        onOpen = { onOpen(s.id) },
                        onDelete = { onDelete(s) }
                    )
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun WorkspaceRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    icon: @Composable () -> Unit = { Icon(painterResource(R.drawable.ic_workspace), null) }
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp)
            .clip(MaterialTheme.shapes.small)
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick,
                onLongClickLabel = if (onLongClick != null) "项目快捷菜单" else null)
            .padding(start = 12.dp, end = 4.dp)
            .heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) { icon() }
        Text(title, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        onEdit?.let {
            IconButton(onClick = it) {
                Icon(Icons.Default.Edit, "编辑项目：$title", tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 16.dp, top = 10.dp, bottom = 4.dp)
    )
}

@Composable
private fun SessionRow(s: SessionInfo, isCurrent: Boolean, onOpen: () -> Unit, onDelete: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .clip(MaterialTheme.shapes.small)
            .background(if (isCurrent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable { onOpen() }
            .padding(start = 12.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                s.displayName,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isCurrent) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface
            )
            Text(
                buildString {
                    append(formatTime(s.lastActive))
                    append(" · ${s.messageCount} 条")
                    if (s.model.isNotBlank()) append(" · ${s.model}")
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = onDelete) {
            Icon(
                Icons.Default.Delete,
                contentDescription = "删除会话：${s.displayName}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun formatTime(epochSeconds: Double): String {
    if (epochSeconds <= 0.0) return ""
    return try {
        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date((epochSeconds * 1000).toLong()))
    } catch (e: Exception) {
        ""
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelDropdown(
    expanded: Boolean,
    onDismiss: () -> Unit,
    providers: List<ModelProvider>,
    current: ModelInfo?,
    effort: String,
    loading: Boolean,
    error: String?,
    onRefresh: () -> Unit,
    onEffort: (String) -> Unit,
    onModel: (String, String) -> Unit
) {
    if (!expanded) return
    var query by rememberSaveable { mutableStateOf("") }
    val matches = remember(providers, query) {
        val term = query.trim()
        providers.mapNotNull { p ->
            val models = if (p.displayName.contains(term, true) || p.slug.contains(term, true)) p.models
                else p.models.filter { it.contains(term, true) }
            if (models.isEmpty()) null else p.copy(models = models)
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("模型与思考", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                TextButton(onClick = onRefresh, enabled = !loading) { Text("刷新目录") }
            }
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                label = { Text("搜索模型或提供商") },
                modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium
            )
            if (loading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false),
                contentPadding = PaddingValues(vertical = 12.dp)) {
                item {
                    Text("思考强度", style = MaterialTheme.typography.labelMedium)
                    Row(Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        EFFORT_LEVELS.forEach { level ->
                            FilterChip(selected = effort == level, enabled = !loading,
                                onClick = { onEffort(level) }, label = { Text(level) })
                        }
                    }
                    Text("当前智能体模型 · ${matches.sumOf { it.models.size }} 个",
                        modifier = Modifier.padding(vertical = 8.dp),
                        style = MaterialTheme.typography.labelMedium)
                }
                if (!loading && matches.isEmpty()) item {
                    Text(if (query.isBlank()) "暂无可用模型，可刷新目录重试" else "没有匹配的模型",
                        modifier = Modifier.padding(vertical = 18.dp))
                }
                matches.forEach { p ->
                    item {
                        Text("${p.displayName} · ${p.models.size}",
                            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant,
                                MaterialTheme.shapes.small).padding(10.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelLarge)
                    }
                    items(p.models) { m ->
                        val selected = current?.provider == p.slug && current.model == m
                        Row(Modifier.fillMaxWidth().clickable(enabled = !loading) { onModel(p.slug, m) }
                            .padding(horizontal = 10.dp, vertical = 14.dp)) {
                            Text(m, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            if (selected) Text("已选", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SkillSuggestions(
    query: String,
    options: List<SkillCommand>?,
    error: String?,
    recent: List<String>,
    onRetry: () -> Unit,
    onSelect: (SkillCommand) -> Unit
) {
    val search = query.removePrefix("/")
    val matches = remember(search, options, recent) {
        options.orEmpty().filter {
            it.command.contains(search, ignoreCase = true) || it.description.contains(search, ignoreCase = true)
        }.sortedWith(compareBy(
            { !it.command.startsWith(query, ignoreCase = true) },
            { if (search.isBlank()) recent.indexOf(it.command).let { rank -> if (rank < 0) Int.MAX_VALUE else rank } else 0 }
        ))
    }
    OutlinedCard(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Text(
            "选择技能",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
        when {
            error != null -> {
                Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 12.dp))
                TextButton(onClick = onRetry) { Text("重试") }
            }
            options == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
            matches.isEmpty() -> Text("没有匹配的可调用技能", Modifier.padding(12.dp))
            else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 180.dp)) {
                items(matches, key = { it.command }) { skill ->
                    Column(
                        Modifier.fillMaxWidth().clickable { onSelect(skill) }.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(skill.command, style = MaterialTheme.typography.titleSmall)
                        if (skill.description.isNotBlank()) {
                            Text(skill.description, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun ChatComposer(
    input: String,
    onInputChange: (String) -> Unit,
    onCursorChange: (Int) -> Unit,
    model: String?,
    effort: String,
    onModel: () -> Unit,
    skillMenu: @Composable () -> Unit,
    attachment: ChatAttachment?,
    streaming: Boolean,
    uploading: Boolean,
    selecting: Boolean,
    onPick: () -> Unit,
    onRemove: () -> Unit,
    onStop: () -> Unit,
    onSend: () -> Unit
) {
    var editor by remember { mutableStateOf(TextFieldValue(input, TextRange(input.length))) }
    LaunchedEffect(input) {
        if (editor.text != input) editor = TextFieldValue(input, TextRange(input.length))
    }
    OutlinedCard(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        attachment?.let {
            Row(
                Modifier.fillMaxWidth().padding(8.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.small)
                    .padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(painterResource(R.drawable.ic_attachment), null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f)) {
                    Text(it.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (uploading) "正在上传…" else "待发送", style = MaterialTheme.typography.labelSmall)
                }
                IconButton(onClick = onRemove, enabled = !streaming) { Icon(Icons.Default.Close, "移除附件") }
            }
        }
        Column(Modifier.fillMaxWidth()) {
            val primary = MaterialTheme.colorScheme.primary
            val highlight = MaterialTheme.colorScheme.primaryContainer
            BasicTextField(
                value = if (editor.text == input) editor else TextFieldValue(input, TextRange(input.length)),
                onValueChange = {
                    val deletion = atomicSkillDeletion(input, it.text, editor.selection.end, it.selection.end)
                    val next = if (deletion == null) it else TextFieldValue(deletion.text, TextRange(deletion.cursor))
                    editor = next
                    onCursorChange(next.selection.end)
                    if (next.text != input) onInputChange(next.text)
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                maxLines = 4,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(primary),
                visualTransformation = VisualTransformation { source ->
                    val styled = buildAnnotatedString {
                        append(source)
                        leadingSkills(source.text).forEach { token ->
                            addStyle(SpanStyle(color = primary, background = highlight,
                                fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold),
                                token.start, token.end)
                        }
                    }
                    TransformedText(styled, OffsetMapping.Identity)
                },
                decorationBox = { content ->
                    Box {
                        if (input.isEmpty()) Text(
                            "输入消息，或键入 / 调用技能",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        content()
                    }
                }
            )
            HorizontalDivider(Modifier.padding(horizontal = 10.dp))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onPick, enabled = !streaming && !selecting) {
                    Icon(painterResource(R.drawable.ic_attachment), "上传文件", tint = MaterialTheme.colorScheme.primary)
                }
                skillMenu()
                TextButton(
                    onClick = onModel,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        Text(model ?: "选择模型", maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelMedium)
                        Text("思考 · ${effort.ifBlank { "默认" }} ▾", maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                FilledIconButton(
                    onClick = if (streaming) onStop else onSend,
                    enabled = streaming || (!selecting && input.trim() != "/" && (input.isNotBlank() || attachment != null)),
                    shape = MaterialTheme.shapes.small
                ) {
                    if (streaming) {
                        val action = if (uploading) "取消上传" else "停止接收"
                        Box(Modifier.size(14.dp).background(MaterialTheme.colorScheme.onPrimary, RoundedCornerShape(2.dp))
                            .semantics { contentDescription = action })
                    } else {
                        Icon(painterResource(R.drawable.ic_send_up), "发送")
                    }
                }
            }
        }
    }
}

@Composable
internal fun MessageBubble(
    msg: MessageUi,
    chatSize: Int,
    fileRoots: List<String>,
    canDownload: Boolean,
    canRefresh: Boolean,
    onDownload: (ChatResultFile) -> Unit,
    onRefresh: () -> Unit,
    onPreview: (ChatResultFile) -> Unit = {},
    assistantName: String = "Hermes",
    agentPhoto: android.graphics.Bitmap? = null
) {
    val isUser = msg.role == "user"
    val files = remember(msg.text, fileRoots, msg.streaming) {
        if (isUser || msg.streaming) emptyList() else resultFiles(msg.text, fileRoots)
    }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Card(
            colors = CardDefaults.cardColors(
                containerColor = if (isUser) {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                } else {
                    MaterialTheme.colorScheme.background
                },
                contentColor = MaterialTheme.colorScheme.onSurface
            ),
            shape = if (isUser) RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp) else MaterialTheme.shapes.small,
            modifier = if (isUser) Modifier.fillMaxWidth(0.86f) else Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(if (isUser) 12.dp else 2.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!isUser) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (agentPhoto != null) AgentFace(agentPhoto,"",Modifier.size(28.dp))
                        else Image(painterResource(if (MaterialTheme.colorScheme.background.luminance() < 0.4f) R.drawable.ic_wing_light else R.drawable.ic_launcher_hermes), null, Modifier.size(28.dp))
                        Text(assistantName, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
                    }
                }
                if (!isUser && msg.reasoning.isNotBlank()) {
                    ReasoningSection(msg.reasoning)
                }
                if (!isUser && msg.tools.isNotEmpty()) {
                    var expanded by remember { mutableStateOf(false) }
                    OutlinedCard(Modifier.fillMaxWidth()) {
                        TextButton(onClick = { expanded = !expanded }) {
                            Text(if (expanded) "工具过程 ▴" else "工具过程 · ${msg.tools.size} 项 ▾")
                        }
                        if (expanded) msg.tools.forEach { ToolCard(it) }
                    }
                }
                msg.attachmentName?.let { Text("附件 · $it", style = MaterialTheme.typography.labelMedium) }
                if (msg.text.isNotBlank()) {
                    SelectionContainer {
                        if (isUser) Text(msg.text, fontSize = chatSize.sp, lineHeight = (chatSize * 1.5f).sp)
                        else MarkdownReply(msg.text, chatSize)
                    }
                } else if (!isUser && msg.streaming && msg.error == null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.width(14.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("思考中…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (msg.error != null) {
                    Text(
                        msg.error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (canRefresh) {
                        TextButton(onClick = onRefresh) { Text("刷新会话") }
                    }
                }
                files.forEach { file ->
                    OutlinedCard(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(file.name, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            TextButton(onClick = { onPreview(file) }, enabled = canDownload) {
                                Icon(painterResource(R.drawable.ic_preview), null, Modifier.size(20.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("预览")
                            }
                            TextButton(onClick = { onDownload(file) }, enabled = canDownload) {
                                Icon(painterResource(R.drawable.ic_download), null, Modifier.size(20.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("下载")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReasoningSection(reasoning: String) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Row(
            Modifier.heightIn(min = 48.dp).clickable { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (expanded) "思考过程 ▴" else "思考过程 ▾",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (expanded) {
            Text(
                reasoning,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        HorizontalDivider(Modifier.padding(vertical = 6.dp))
    }
}

@Composable
private fun ToolCard(tool: ToolCallUi) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
    ) {
        Row(
            Modifier.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(tool.emoji.ifBlank { "🔧" })
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(tool.tool, style = MaterialTheme.typography.labelMedium)
                Text(
                    tool.label,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            when (tool.status) {
                "completed" -> Text("✓", color = MaterialTheme.colorScheme.primary)
                "running" -> CircularProgressIndicator(Modifier.width(14.dp), strokeWidth = 2.dp)
                "unknown" -> Text("未确认", style = MaterialTheme.typography.labelSmall)
                else -> Text("•")
            }
        }
    }
}

@Composable
private fun RunningStatusBar(status: RunningStatus) {
    val text = when (status) {
        is RunningStatus.Waiting -> "等待 ${status.assistant} …"
        is RunningStatus.Tool -> "${status.emoji} ${status.label}"
        RunningStatus.Replying -> "回复中 …"
        RunningStatus.Reconnecting -> "正在重新连接 …"
        else -> ""
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
