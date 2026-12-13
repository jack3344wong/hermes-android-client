package com.personalhub.hermesclient.ui.chat

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private val approvalLabels = mapOf(
    "once" to "允许一次",
    "session" to "本会话允许",
    "always" to "始终允许",
    "deny" to "拒绝"
)

/**
 * Renders an approval confirmation card or a clarify choice/input menu above the composer.
 * Callbacks are suspend and return an error message (null on success); the card stays until
 * the interaction is cleared by a successful response or a settled event.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InteractionPrompt(
    interaction: Interaction,
    onApproval: suspend (String) -> String?,
    onClarify: suspend (String) -> String?
) {
    val scope = rememberCoroutineScope()
    var busy by remember(interaction) { mutableStateOf(false) }
    var error by remember(interaction) { mutableStateOf<String?>(null) }
    Surface(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer,
        tonalElevation = 2.dp
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (interaction) {
                is Interaction.Approval -> {
                    Text("⚠️ 需要审批",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer)
                    if (interaction.command.isNotBlank()) {
                        Text(interaction.command,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace))
                    }
                    if (interaction.description.isNotBlank()) {
                        Text(interaction.description, style = MaterialTheme.typography.bodySmall)
                    }
                    interaction.edit?.takeIf { it.isNotBlank() }?.let {
                        Text("可编辑内容：$it", style = MaterialTheme.typography.bodySmall)
                    }
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        interaction.choices.forEach { choice ->
                            Button(
                                onClick = {
                                    busy = true; error = null
                                    scope.launch { error = onApproval(choice); busy = false }
                                },
                                enabled = !busy,
                                colors = if (choice == "deny") {
                                    ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                                } else ButtonDefaults.buttonColors()
                            ) { Text(approvalLabels[choice] ?: choice) }
                        }
                    }
                }
                is Interaction.Clarify -> {
                    Text("❓ 需要你确认",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer)
                    Text(interaction.question, style = MaterialTheme.typography.bodyMedium)
                    val selected = remember(interaction) { mutableStateListOf<String>() }
                    var custom by remember(interaction) { mutableStateOf("") }
                    if (interaction.choices.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            interaction.choices.forEach { c ->
                                FilterChip(
                                    selected = c in selected,
                                    onClick = {
                                        if (interaction.multiSelect) {
                                            if (c in selected) selected.remove(c) else selected.add(c)
                                        } else {
                                            selected.clear(); selected.add(c)
                                        }
                                    },
                                    label = { Text(c) }
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        custom, { custom = it }, Modifier.fillMaxWidth(),
                        label = { Text(if (interaction.choices.isEmpty()) "输入回答" else "或输入自定义回答") },
                        maxLines = 3
                    )
                    val answer = custom.trim().ifBlank { selected.joinToString(", ") }
                    Button(
                        onClick = {
                            busy = true; error = null
                            scope.launch { error = onClarify(answer); busy = false }
                        },
                        enabled = !busy && answer.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("提交回答") }
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
    }
}