package com.personalhub.hermesclient.ui.skills

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Surface
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.personalhub.hermesclient.ui.LibraryStatus
import com.personalhub.hermesclient.ui.LibraryTopBar
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalhub.hermesclient.data.InstalledSkill
import com.personalhub.hermesclient.ui.chat.ChatViewModel
import kotlinx.coroutines.CancellationException

@Composable
fun SkillsScreen(onBack: () -> Unit, viewModel: ChatViewModel = viewModel()) {
    var skills by remember { mutableStateOf<List<InstalledSkill>>(emptyList()) }
    var search by rememberSaveable { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val query = search.trim()
    val visible = remember(skills, query) {
        skills.filter {
            it.name.contains(query, ignoreCase = true) || it.description.contains(query, ignoreCase = true) ||
                it.category.contains(query, ignoreCase = true)
        }
    }
    val grouped = remember(visible) { visible.groupBy { it.category.ifBlank { "未分类" } } }
    LaunchedEffect(revision) {
        loading = true
        error = null
        try {
            skills = viewModel.dashboardApi.getInstalledSkills()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "无法读取已安装技能"
        } finally {
            loading = false
        }
    }

    BackHandler(onBack = onBack)
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { LibraryTopBar("已安装技能", onBack, { revision++ }, loading) }
    ) { padding ->
        val colors = MaterialTheme.colorScheme
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    singleLine = true,
                    label = { Text("搜索技能") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium
                )
            }
            if (loading || error != null || visible.isEmpty()) {
                item {
                    LibraryStatus(
                        loading, "正在读取已安装技能", error,
                        if (query.isEmpty()) "服务器暂无可查看的技能" else "没有匹配的技能",
                        onRetry = { revision++ }
                    )
                }
            } else {
                item {
                    Text(
                        if (query.isEmpty()) "服务器技能 · ${skills.size} 项" else "${visible.size} 项匹配",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                    )
                }
                grouped.forEach { (category, entries) ->
                    item {
                        Text(
                            category,
                            Modifier.padding(start = 4.dp, top = 8.dp).semantics { heading() },
                            color = colors.primary,
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                    items(entries) { skill ->
                        Surface(
                            Modifier.fillMaxWidth(),
                            color = colors.surfaceContainerLow,
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(1.dp, colors.outlineVariant)
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(skill.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold)
                                    Surface(
                                        color = if (skill.enabled) colors.primaryContainer else colors.surfaceVariant,
                                        contentColor = if (skill.enabled) colors.onPrimaryContainer else colors.onSurfaceVariant,
                                        shape = MaterialTheme.shapes.small
                                    ) {
                                        Text(if (skill.enabled) "已启用" else "已停用",
                                            Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                                if (skill.description.isNotBlank()) {
                                    Text(skill.description, color = colors.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
