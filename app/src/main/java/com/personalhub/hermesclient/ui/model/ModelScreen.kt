package com.personalhub.hermesclient.ui.model

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalhub.hermesclient.ui.chat.ChatViewModel
import kotlinx.coroutines.launch

private val EFFORT_LEVELS = listOf("none", "minimal", "low", "medium", "high", "xhigh", "max", "ultra")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelScreen(
    onBack: () -> Unit,
    viewModel: ChatViewModel = viewModel()
) {
    val providers by viewModel.modelProviders.collectAsStateWithLifecycle()
    val current by viewModel.currentModel.collectAsStateWithLifecycle()
    val effort by viewModel.currentEffort.collectAsStateWithLifecycle()
    val loading by viewModel.modelLoading.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var message by remember { mutableStateOf<String?>(null) }
    var pendingConfirm by remember { mutableStateOf<Pair<String, String>?>(null) }
    var confirmMsg by remember { mutableStateOf("") }
    val expanded = remember { mutableStateMapOf<String, Boolean>() }

    LaunchedEffect(Unit) {
        val err = viewModel.loadModels()
        if (err != null) message = err
        current?.provider?.let { expanded[it] = true }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("模型与思考") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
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
            // 当前模型
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text("当前模型", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    if (loading) "加载中…" else (current?.let { "${it.provider} / ${it.model}" } ?: "未知"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // 思考强度
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text("思考强度（reasoning effort）", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // 八个档位用可换行的 FlowRow 更好，这里简化为两行
                }
                FlowChips(
                    levels = EFFORT_LEVELS,
                    selected = effort,
                    enabled = !loading,
                    onSelect = { level ->
                        scope.launch {
                            val r = viewModel.applyEffort(level)
                            message = if (r.ok) "思考强度已设为 $level" else (r.error ?: "设置失败")
                        }
                    }
                )
            }

            HorizontalDivider(Modifier.padding(vertical = 10.dp))
            Text("切换模型（改的是服务器全局当前模型，与桌面端同一个 Hermes）",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp))

            if (loading) {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    providers.forEach { p ->
                        item(key = "h_${p.slug}") {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { expanded[p.slug] = !(expanded[p.slug] ?: false) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    if (expanded[p.slug] == true) "▼" else "▶",
                                    style = MaterialTheme.typography.labelMedium
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(p.displayName.ifBlank { p.slug },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.width(8.dp))
                                Text("(${p.models.size})",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall)
                                if (p.isCurrent) {
                                    Spacer(Modifier.width(8.dp))
                                    Text("· 当前", color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                        if (expanded[p.slug] == true) {
                            p.models.forEach { m ->
                                item(key = "m_${p.slug}_$m") {
                                    val isCur = current?.provider == p.slug && current?.model == m
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                scope.launch {
                                                    val r = viewModel.applyModel(p.slug, m, false)
                                                    when {
                                                        r.confirmRequired -> {
                                                            confirmMsg = r.confirmMessage ?: "该模型可能产生较高费用，确认切换？"
                                                            pendingConfirm = p.slug to m
                                                        }
                                                        r.ok -> message = "已切换到 $m"
                                                        else -> message = r.error ?: "切换失败"
                                                    }
                                                }
                                            }
                                            .padding(horizontal = 32.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(if (isCur) "✓ " else "   ")
                                        Text(
                                            m,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (isCur) MaterialTheme.colorScheme.primary
                                                    else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            message?.let {
                Text(
                    it,
                    color = if (it.contains("失败") || it.contains("错误")) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }
    }

    pendingConfirm?.let { (prov, model) ->
        AlertDialog(
            onDismissRequest = { pendingConfirm = null },
            title = { Text("确认切换") },
            text = { Text(confirmMsg) },
            confirmButton = {
                TextButton(onClick = {
                    pendingConfirm = null
                    scope.launch {
                        val r = viewModel.applyModel(prov, model, true)
                        message = if (r.ok) "已切换到 $model" else (r.error ?: "切换失败")
                    }
                }) { Text("确认") }
            },
            dismissButton = { TextButton(onClick = { pendingConfirm = null }) { Text("取消") } }
        )
    }
}

/** Simple wrapping row of filter chips (Compose FlowRow without the experimental dep). */
@Composable
private fun FlowChips(
    levels: List<String>,
    selected: String,
    enabled: Boolean,
    onSelect: (String) -> Unit
) {
    // 用 LazyColumn 之外的简单换行：这里用 ChunkedRow 手动两行
    val rows = levels.chunked(4)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { lv ->
                    FilterChip(
                        selected = lv == selected,
                        onClick = { onSelect(lv) },
                        enabled = enabled,
                        label = { Text(lv) }
                    )
                }
            }
        }
    }
}