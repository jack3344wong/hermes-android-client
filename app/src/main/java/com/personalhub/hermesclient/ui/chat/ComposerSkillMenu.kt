package com.personalhub.hermesclient.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.personalhub.hermesclient.data.SkillCommand

/**
 * 输入栏旁的“技能”下拉入口：点击后在按钮下方锚定弹出候选技能列表，
 * 交互类似桌面端斜杠补全。仅负责选择技能并回调 onSelect，不自动发送；
 * 斜杠触发词的内联补全仍由 ChatScreen 中的 SkillSuggestions 处理。
 */
@Composable
internal fun ComposerSkillMenu(
    expanded: Boolean,
    enabled: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    options: List<SkillCommand>?,
    recent: List<String>,
    error: String?,
    onRetry: () -> Unit,
    onSelect: (SkillCommand) -> Unit
) {
    var search by remember(expanded) { mutableStateOf("") }
    var recentOnly by remember(expanded) { mutableStateOf(false) }
    val matches = remember(search, options, recent, recentOnly) {
        val query = search.trim().removePrefix("/")
        val all = options.orEmpty()
        if (query.isBlank() && recentOnly) {
            recent.mapNotNull { command -> all.firstOrNull { it.command == command } }
        } else all.filter {
            it.command.contains(query, ignoreCase = true) || it.description.contains(query, ignoreCase = true)
        }.sortedBy { !it.command.removePrefix("/").startsWith(query, ignoreCase = true) }
    }
    Box {
        TextButton(
            onClick = { onExpandedChange(!expanded) },
            enabled = enabled
        ) {
            Text(
                if (expanded) "技能 ▴" else "技能 ▾",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelMedium
            )
        }
        // 锚定在按钮正下方的下拉面板；内容用固定高度的 Column + verticalScroll，
        // 避免在 Material3 DropdownMenu 内嵌套 Lazy 列表带来的滚动冲突。
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            modifier = Modifier.widthIn(min = 260.dp, max = 320.dp)
        ) {
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = recentOnly, onClick = { recentOnly = true }, label = { Text("最近使用") })
                    FilterChip(selected = !recentOnly, onClick = { recentOnly = false }, label = { Text("技能") })
                }
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    singleLine = true,
                    placeholder = { Text("搜索技能命令或说明…", style = MaterialTheme.typography.bodySmall) },
                    textStyle = MaterialTheme.typography.bodyMedium,
                    shape = MaterialTheme.shapes.small
                )
                when {
                    error != null -> Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                        Text(
                            error,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = onRetry) { Text("重试", style = MaterialTheme.typography.labelMedium) }
                        }
                    }
                    options == null -> LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                    matches.isEmpty() -> Text(
                        when {
                            search.isBlank() && recentOnly -> "还没有最近使用的技能"
                            options.isEmpty() -> "当前没有可调用的技能"
                            else -> "没有匹配的技能"
                        },
                        Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    else -> Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        matches.forEach { skill ->
                            OutlinedCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 3.dp),
                                shape = MaterialTheme.shapes.small,
                                border = BorderStroke(
                                    1.dp, MaterialTheme.colorScheme.outlineVariant
                                ),
                                colors = CardDefaults.outlinedCardColors(
                                    containerColor = MaterialTheme.colorScheme.surface
                                )
                            ) {
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onSelect(skill)
                                            onExpandedChange(false)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(skill.command, style = MaterialTheme.typography.titleSmall)
                                    if (skill.description.isNotBlank()) {
                                        Text(
                                            skill.description,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(top = 4.dp))
            }
        }
    }
}
