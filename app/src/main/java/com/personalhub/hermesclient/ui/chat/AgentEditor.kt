package com.personalhub.hermesclient.ui.chat

import android.graphics.Bitmap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personalhub.hermesclient.data.ModelProvider
import kotlinx.coroutines.*

@Composable
internal fun AgentList(server: ChatViewModel, direct: Boolean, revision: Int, refresh: () -> Unit,
    edit: (String) -> Unit, open: (String) -> Unit) {
    var rows by remember(revision) { mutableStateOf<List<AgentRow>?>(null) }
    var error by remember(revision) { mutableStateOf("") }
    LaunchedEffect(revision) {
        try {
            val loaded = server.roster()
            server.rememberAgentTitles(loaded)
            rows = loaded
        } catch (e: CancellationException) { throw e }
          catch (e: Exception) {
            val (problem,json) = server.dashboardApi.getJson("/api/profiles")
            val fallback = json?.takeIf { it.optJSONArray("profiles") != null }?.rows("profiles")?.map(::AgentRow)
            if (fallback != null) server.rememberAgentTitles(fallback)
            rows = fallback
            error = problem ?: e.message ?: "未连接智能体管理服务"
        }
    }
    Row {
        TextButton(onClick = refresh) { Text("刷新") }
        TextButton(onClick = { edit("") }, enabled = rows != null) { Text("新建智能体") }
    }
    if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
    if (rows == null && error.isBlank()) LinearProgressIndicator(Modifier.fillMaxWidth())
    rows.orEmpty().forEach { row ->
        key(row.name,revision) {
            val selected = !direct && (server.profile == row.name ||
                server.profile.isBlank() && row.raw.optBoolean("is_default"))
            var image by remember { mutableStateOf<Bitmap?>(null) }
            LaunchedEffect(row) {
                if (row.raw.optBoolean("has_avatar",true)) {
                    try { image = server.face(row.name) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { /* Editor offers a fresh read. */ }
                }
            }
            OutlinedCard(onClick = { server.rememberAgentTitle(row.name, row.title); open(row.name) }, modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.outlinedCardColors(containerColor = if (selected)
                    MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow)) {
                Row(Modifier.padding(start=12.dp,top=12.dp,bottom=12.dp,end=4.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AgentFace(image,row.name,Modifier.size(44.dp))
                    Column(Modifier.weight(1f)) {
                        Text(row.title, style = MaterialTheme.typography.titleMedium)
                        if (selected) Text("当前使用",style = MaterialTheme.typography.labelSmall)
                        Text("ID · ${row.name}",style = MaterialTheme.typography.labelMedium)
                        if (row.summary.isNotBlank()) Text(row.summary,style = MaterialTheme.typography.bodySmall,maxLines=3)
                    }
                    TextButton(onClick = { edit(row.name) }) { Text("编辑") }
                }
            }
        }
    }
}

@Composable
internal fun AgentEditor(server: ChatViewModel, id: String, chat: (String) -> Unit, done: (String) -> Unit) {
    var retry by remember { mutableIntStateOf(0) }
    var initial by remember { mutableStateOf<AgentState?>(null) }
    var problem by remember { mutableStateOf("") }
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var photoChanged by remember { mutableStateOf(false) }
    var providers by remember { mutableStateOf<List<ModelProvider>>(emptyList()) }
    var catalogStatus by remember { mutableStateOf("正在读取模型目录…") }
    LaunchedEffect(retry) {
        problem = ""
        try {
            val state = server.agentState(id)
            if (id.isNotEmpty() && state.row?.raw?.optBoolean("has_avatar",true) != false) photo = server.face(id)
            initial = state
        } catch (e: CancellationException) { throw e }
          catch (e: Exception) { problem = e.message ?: "读取档案失败" }
    }
    LaunchedEffect(initial) {
        if (initial == null) return@LaunchedEffect
        val (err, list) = server.dashboardApi.getModelProviders(false,id.ifEmpty { "default" })
        providers = list
        catalogStatus = err ?: if (list.isEmpty()) "目录为空，可手动填写供应商和模型 ID" else ""
    }
    val old = initial
    if (old == null) {
        if (problem.isBlank()) LinearProgressIndicator(Modifier.fillMaxWidth())
        else {
            Text(problem,color=MaterialTheme.colorScheme.error)
            TextButton(onClick={retry++}) { Text("重新读取") }
        }
        return
    }
    var name by remember { mutableStateOf(id) }
    var title by remember { mutableStateOf(old.row?.title.orEmpty()) }
    var description by remember { mutableStateOf(old.description) }
    var soul by remember { mutableStateOf(old.soul) }
    var provider by remember { mutableStateOf(old.provider) }
    var model by remember { mutableStateOf(old.model) }
    var tools by remember { mutableStateOf(old.enabled) }
    var disabled by remember { mutableStateOf(old.disabled) }
    var section by remember { mutableIntStateOf(-1) }
    var showModels by remember { mutableStateOf(false) }
    var shareCredentials by remember { mutableStateOf(true) }
    var askSharing by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val task by server.agentTask.collectAsStateWithLifecycle()
    val taskRunning by server.agentTaskRunning.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val new = id.isEmpty()
    val creating = new && taskRunning
    val enabled = !saving && !creating
    fun draft(): AgentChanges {
        // Preserve the user's input casing for the display name; the internal ID stays lowercase.
        val resolvedTitle = title.trim().ifBlank { name.trim() }
        return AgentChanges(name.trim(),resolvedTitle,description,soul,model.trim(),provider.trim(),tools,photo,photoChanged,disabled,shareCredentials)
    }
    fun startCreate() {
        if (creating) return
        server.startCreateAgent(old, draft())
        done("已提交创建「${title.trim().ifBlank { name.trim() }}」，可在列表查看进度。")
    }
    fun saveEdit(accepted: Boolean) {
        if (saving) return
        saving = true
        problem = ""
        scope.launch {
            try {
                val warning = server.saveAgent(old,draft(),accepted,"") { }
                if (warning != null) confirm = warning else done("已保存智能体。请新建会话使用最新设置。")
            } catch (e: ProfileFound) {
                done(e.notice)
            } catch (e: CancellationException) { throw e }
              catch (e: Exception) {
                problem = e.message ?: "未能确认保存结果，请返回列表刷新核对"
            } finally { saving = false }
        }
    }
    if (askSharing) AlertDialog(
        onDismissRequest = { askSharing = false },
        title = { Text("为「${name.trim()}」共享凭据？") },
        text = { Text("Hermes 会在服务器上复制启动档案的环境配置，可能包含模型、工具和其他服务密钥，并共享账号登录。使用时会消耗相应额度。仅为可信智能体开启。") },
        confirmButton = { TextButton(onClick = { askSharing = false; startCreate() }) { Text("共享并创建") } },
        dismissButton = { TextButton(onClick = { askSharing = false }) { Text("返回修改") } })
    if (confirm != null) AlertDialog(onDismissRequest={confirm=null}, title={Text("确认模型费用")},
        text={Text(confirm.orEmpty())},confirmButton={TextButton(onClick={confirm=null;saveEdit(true)}) {Text("继续")}},
        dismissButton={TextButton(onClick={confirm=null}) {Text("取消")}})
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AgentFace(photo,name,Modifier.size(48.dp))
        Text(title.ifBlank { name.ifBlank { "新智能体" } },Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
        Button(enabled=enabled && name.isNotBlank(),onClick={
            if (new) { if (shareCredentials) askSharing=true else startCreate() }
            else saveEdit(false)
        }) {
            Text(if (new) (if (creating) "创建中…" else "创建") else if (saving) "保存中…" else "保存")
        }
    }
    if (saving && !new) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Text("正在保存设置…", style = MaterialTheme.typography.bodySmall)
    }
    if (problem.isNotEmpty()) Text(problem,color=MaterialTheme.colorScheme.error)
    fun toggle(key: String) { tools = if (key in tools) tools-key else tools+key }
    fun expand(index: Int) { section = if (section == index) -1 else index }
    val allSkills = old.skills.map { it.name }.toSet()
    val dirty = photoChanged || title != old.row?.title.orEmpty() || description != old.description ||
        soul != old.soul || model != old.model || provider != old.provider || tools != old.enabled || disabled != old.disabled
    if (!new) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text("服务器 ID · $id",Modifier.weight(1f),style=MaterialTheme.typography.labelMedium)
            FilledTonalButton(onClick={chat(id)},enabled=enabled && !dirty) { Text("与智能体聊天") }
        }
    } else {
        OutlinedTextField(name,{name=it},Modifier.fillMaxWidth(),singleLine=true,
            label={Text("Profile 名称")},enabled=enabled)
        Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
            Text("共享服务器模型与凭据",Modifier.weight(1f),style=MaterialTheme.typography.titleSmall)
            Switch(shareCredentials,{shareCredentials=it},enabled=enabled)
        }
        Text(if (shareCredentials) "创建时复制模型和工具密钥。未指定模型时继承服务器模型。后续更换密钥需单独更新。"
             else "不复制密钥，模型凭据需单独配置。服务器的共享登录策略仍可能生效。",
            style=MaterialTheme.typography.bodySmall)
        Text("新建时共享默认技能库，全部技能和工具集初始开启，包括终端与文件读写。",
            style=MaterialTheme.typography.bodySmall)
        if (creating) Text("正在服务器初始化，安装默认插件可能需要 1～2 分钟。可返回列表查看进度，请勿重复创建。",
            style=MaterialTheme.typography.bodySmall)
    }
    AgentGroup("它是谁") {
        Setting("名称与简介",title.ifBlank { name },enabled,section==0) { expand(0) }
        if (section==0) {
            OutlinedTextField(title,{title=it},Modifier.fillMaxWidth(),singleLine=true,label={Text("显示名称")},enabled=enabled)
            OutlinedTextField(description,{description=it},Modifier.fillMaxWidth(),label={Text("职责简介")},enabled=enabled)
        }
        HorizontalDivider()
        Setting("头像与图标",if (photo==null) "默认" else "已设置",enabled,section==1) { expand(1) }
        if (section==1) AvatarPicker(photo,name,enabled) { photo=it;photoChanged=true }
        HorizontalDivider()
        Setting("角色指令",if (soul.isBlank()) "SOUL.md" else "已填写",enabled,section==4) { expand(4) }
        if (section==4) OutlinedTextField(soul,{soul=it},Modifier.fillMaxWidth(),label={Text("角色指令 · SOUL.md")},
            minLines=5,maxLines=12,enabled=enabled)
    }
    AgentGroup("它如何思考") {
        Setting("AI 模型",model.ifBlank { "服务器默认" },enabled,section==2) { expand(2) }
        if (section==2) {
            Text("用于新会话。可用性取决于该档案的供应商凭据。",style=MaterialTheme.typography.bodySmall)
            if (catalogStatus.isNotEmpty()) Text(catalogStatus)
            OutlinedButton(onClick={showModels=true},enabled=enabled && providers.isNotEmpty()) {Text("从目录选择")}
            OutlinedTextField(provider,{provider=it},Modifier.fillMaxWidth(),label={Text("供应商 ID")},singleLine=true,enabled=enabled)
            OutlinedTextField(model,{model=it},Modifier.fillMaxWidth(),label={Text("模型 ID")},singleLine=true,enabled=enabled)
        }
        old.tools.filter { it.name in setOf("memory","session_search") }.forEach {
            HorizontalDivider()
            ToolSwitch(it,tools,enabled,::toggle)
        }
    }
    AgentGroup("它能使用什么") {
        Setting("技能","${allSkills.size-disabled.size} / ${allSkills.size} 已开启",enabled,false) { section=5 }
        HorizontalDivider()
        Setting("动作与工具集","${tools.size} / ${old.tools.size} 已开启",enabled,false) { section=3 }
        if ("skills" !in tools && old.tools.any { it.name=="skills" })
            Text("技能工具已关闭。请在工具集中开启后再调用技能。",color=MaterialTheme.colorScheme.error)
    }
    val autonomous = old.tools.filter { it.name in setOf("cronjob","delegation","todo") }
    if (autonomous.isNotEmpty()) AgentGroup("它如何自主工作") {
        autonomous.forEachIndexed { i,t ->
            if (i>0) HorizontalDivider()
            ToolSwitch(t,tools,enabled,::toggle)
        }
    }
    Text("仅修改这个智能体。保存后请新建会话，工具仍受服务器权限和凭据限制。",style=MaterialTheme.typography.bodySmall)
    if (section==3 || section==5) {
        val skills = section==5
        val entries = remember(section) {
            if (skills) old.skills.map { ToolChoice(it.name,it.name,listOf(it.category,it.description).filter(String::isNotBlank).joinToString(" · "),true) }
            else old.tools.map { it.copy(label=toolLabels[it.name] ?: it.label.ifBlank { it.name }) }
        }
        var query by remember { mutableStateOf("") }
        val visible = remember(query,entries) { entries.filter {
            it.name.contains(query,true) || it.label.contains(query,true) || it.description.contains(query,true)
        } }
        val selected = if (skills) allSkills-disabled else tools
        AlertDialog(onDismissRequest={section=-1}, title={
            Text((if (skills) "技能" else "工具集")+" · ${selected.size} / ${entries.size}")
        },text={
            Column {
                OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),singleLine=true,label={Text("搜索名称或说明")})
                Row {
                    TextButton(onClick={ if (skills) disabled=emptySet() else tools=entries.map { it.name }.toSet() }) { Text("全部开启") }
                    if (skills) TextButton(onClick={disabled=allSkills-"hermes-agent"}) { Text("仅留必需") }
                }
                if (visible.isEmpty()) Text("没有匹配项")
                LazyColumn(Modifier.heightIn(max=380.dp)) {
                    items(visible) { item ->
                        val checked = item.name in selected
                        val locked = skills && item.name=="hermes-agent"
                        Row(Modifier.fillMaxWidth().clickable(enabled=!locked) {
                            if (!skills) toggle(item.name)
                            else disabled=if (checked) disabled+item.name else disabled-item.name
                        }.padding(vertical=10.dp),verticalAlignment=Alignment.CenterVertically) {
                            Checkbox(checked,null,Modifier.padding(end=10.dp),enabled=!locked)
                            Column {
                                Text(item.label,style=MaterialTheme.typography.titleSmall)
                                Text(if (locked) "服务器必需" else item.description,style=MaterialTheme.typography.bodySmall,maxLines=2,
                                    overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        },confirmButton={TextButton(onClick={section=-1}) {Text("完成")}})
    }
    if (showModels) {
        var filter by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest={showModels=false},title={Text("选择默认模型")},text={
            Column {
                OutlinedTextField(filter,{filter=it},singleLine=true,label={Text("搜索模型或供应商")})
                LazyColumn(Modifier.heightIn(max=360.dp)) {
                    providers.forEach { vendor ->
                        items(vendor.models.filter { it.contains(filter,true) || vendor.displayName.contains(filter,true) }) { item ->
                            ListItem(headlineContent={Text(item)},supportingContent={Text(vendor.displayName)},
                                modifier=Modifier.clickable { provider=vendor.slug;model=item;showModels=false })
                        }
                    }
                }
            }
        },confirmButton={TextButton(onClick={showModels=false}) { Text("关闭") }})
    }
}


private val toolLabels = mapOf(
    "web" to "网页搜索与提取", "browser" to "浏览器操作", "terminal" to "终端与进程",
    "file" to "文件读写", "code_execution" to "代码执行", "vision" to "图像理解",
    "image_gen" to "图像生成", "tts" to "语音合成", "stt" to "语音识别",
    "skills" to "技能", "memory" to "长期记忆", "session_search" to "历史会话搜索",
    "cronjob" to "定时任务", "delegation" to "委派子智能体", "clarify" to "向用户提问",
    "todo" to "任务清单", "connections" to "外部连接", "computer_use" to "电脑操作"
)

@Composable
private fun AgentGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title,style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.primary)
    Surface(shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=4.dp),content=content)
    }
}

@Composable
private fun Setting(label: String, value: String, enabled: Boolean, expanded: Boolean, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled=enabled,onClick=click).heightIn(min=54.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        Text(label,style=MaterialTheme.typography.titleSmall)
        Text(value,Modifier.weight(1f),style=MaterialTheme.typography.bodySmall,
            textAlign=androidx.compose.ui.text.style.TextAlign.End,maxLines=2,
            overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Text(if (expanded) "⌄" else "›",style=MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun ToolSwitch(tool: ToolChoice, tools: Set<String>, enabled: Boolean, change: (String)->Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=54.dp),verticalAlignment=Alignment.CenterVertically) {
        Text(toolLabels[tool.name] ?: tool.label,Modifier.weight(1f),style=MaterialTheme.typography.titleSmall)
        Switch(tool.name in tools,{change(tool.name)},enabled=enabled)
    }
}