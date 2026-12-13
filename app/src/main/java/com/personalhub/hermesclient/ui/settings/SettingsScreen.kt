package com.personalhub.hermesclient.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import com.personalhub.hermesclient.ui.theme.Appearance
import com.personalhub.hermesclient.ui.theme.DisplayMode
import com.personalhub.hermesclient.ui.theme.Skin
import com.personalhub.hermesclient.ui.theme.colors
import com.personalhub.hermesclient.ui.theme.isDark
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalhub.hermesclient.ui.chat.ChatViewModel
import kotlinx.coroutines.launch

/** 连接方式二选一按钮：选中的用实心按钮，未选中的用描边按钮。 */
@Composable
private fun ModeButton(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    if (selected) {
        Button(onClick = onClick, modifier = modifier) { Text(text) }
    } else {
        OutlinedButton(onClick = onClick, modifier = modifier) { Text(text) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onConnectionSaved: () -> Unit,
    appearance: Appearance,
    onAppearance: (Appearance) -> Unit,
    viewModel: ChatViewModel = viewModel()
) {
    var url by remember { mutableStateOf(viewModel.config.baseUrl) }
    var key by remember { mutableStateOf(viewModel.config.apiKey) }
    var dashPass by remember { mutableStateOf("") }
    var showDashPass by remember { mutableStateOf(false) }
    var hasSavedDashPass by remember { mutableStateOf(viewModel.config.dashPass.isNotEmpty()) }
    var saving by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    var loggingIn by remember { mutableStateOf(false) }
    var dashStatus by remember { mutableStateOf<String?>(null) }
    var lanMode by remember { mutableStateOf(viewModel.config.lanMode) }
    var lanIp by remember { mutableStateOf(viewModel.config.lanIp) }
    var wgIp by remember { mutableStateOf(viewModel.config.wireguardIp) }
    var dashboard by remember { mutableStateOf(viewModel.config.dashboardUrl) }
    var username by remember { mutableStateOf(viewModel.config.dashUser) }
    val config = viewModel.config
    val saved = url == config.baseUrl && key == config.apiKey && dashboard == config.dashboardUrl &&
        username == config.dashUser &&
        lanIp == config.lanIp && wgIp == config.wireguardIp && lanMode == config.lanMode
    val scope = rememberCoroutineScope()

    BackHandler(onBack = onBack)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("设置") },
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
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("外观", style = MaterialTheme.typography.titleMedium)
                    LauncherPicker()
                    Text("显示模式", style = MaterialTheme.typography.labelMedium)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DisplayMode.entries.forEach { mode ->
                            FilterChip(appearance.mode == mode, { onAppearance(appearance.copy(mode = mode)) },
                                label = { Text(mode.label) })
                        }
                    }
                    Text("主题配色", style = MaterialTheme.typography.labelMedium)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Skin.entries.forEach { skin ->
                            FilterChip(appearance.skin == skin, { onAppearance(appearance.copy(skin = skin)) },
                                leadingIcon = { Box(Modifier.size(14.dp).background(skin.colors(appearance.isDark()).primary, CircleShape)) },
                                label = { Text(skin.label) })
                        }
                    }
                    Text("消息字号", style = MaterialTheme.typography.labelMedium)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(14, 16, 18, 20).forEach { size ->
                            FilterChip(appearance.chatSize == size, { onAppearance(appearance.copy(chatSize = size)) },
                                label = { Text("${size} sp") })
                        }
                    }
                }
            }

            // ---- 连接方式：在家直连局域网，出门走 WireGuard ----
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("连接方式", style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ModeButton("系统 / VPN", !lanMode) { lanMode = false }
                        ModeButton("局域网", lanMode) { lanMode = true }
                    }
                    if (lanMode) {
                        ConnectionField("局域网 IP（可留空）", lanIp) { lanIp = it }
                    } else {
                        ConnectionField("VPN IP（可留空）", wgIp) { wgIp = it }
                        if (wgIp.isBlank()) {
                            Text(
                                "域名在公网可能解析不到你的内网服务，走 VPN 时建议填写服务器的 VPN 内网 IP。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Text("留空使用系统 DNS。使用 VPN 时，请先在手机上连接自己的隧道。")

                }
            }

            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("服务器地址（含 /v1）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = key,
                onValueChange = { key = it },
                label = { Text("API 密钥（可选）") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                "此项仅用于测试 API 连接，密钥取自服务器的 API_SERVER_KEY。服务器聊天、智能体和项目只需登录下方 Dashboard。在本机加密保存。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        testing = true
                        status = null
                        scope.launch {
                            val err = viewModel.testConnection()
                            status = err ?: "连接成功 ✓ (HTTP 200)"
                            testing = false
                        }
                    },
                    enabled = saved && config.isConfigured && !testing,
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium
                ) { Text(if (testing) "测试中…" else "测试连接") }
            }

            status?.let {
                val ok = it.contains("成功") || it.contains("已保存")
                Text(
                    it,
                    color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Text("Dashboard", style = MaterialTheme.typography.titleMedium)
            ConnectionField("Dashboard HTTPS 地址", dashboard) { dashboard = it }
            ConnectionField("Dashboard 用户名", username) { username = it }
            OutlinedTextField(
                value = dashPass,
                onValueChange = { dashPass = it },
                label = { Text("Dashboard 密码") },
                supportingText = if (hasSavedDashPass) {
                    { Text("已保存，留空沿用；输入则覆盖") }
                } else null,
                singleLine = true,
                enabled = !loggingIn && !saving,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                visualTransformation = if (showDashPass) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    TextButton(
                        onClick = { showDashPass = !showDashPass },
                        enabled = dashPass.isNotEmpty() && !loggingIn && !saving
                    ) { Text(if (showDashPass) "隐藏" else "显示") }
                },
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                "使用启用 Dashboard 时设置的密码。聊天、项目和文件使用同一次登录。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = {
                    val input = dashPass
                    showDashPass = false
                    loggingIn = true
                    dashStatus = null
                    scope.launch {
                        try {
                            val err = viewModel.loginDashboard(username, input)
                            username = viewModel.config.dashUser
                            hasSavedDashPass = viewModel.config.dashPass.isNotEmpty()
                            if (err == null) dashPass = ""
                            dashStatus = err ?: "Dashboard 登录成功 ✓"
                        } finally {
                            loggingIn = false
                        }
                    }
                },
                enabled = saved && !loggingIn && !saving,
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium
            ) { Text(if (loggingIn) "登录中…" else "登录 Dashboard") }
            dashStatus?.let {
                Text(
                    it,
                    color = if (it.contains("成功")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Button(
                onClick = {
                    fun validEndpoint(value: String) = runCatching {
                        val uri = java.net.URI(value.trim())
                        uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null &&
                            uri.query == null && uri.fragment == null
                    }.getOrDefault(false)
                    if (listOf(url, dashboard).any { it.isNotBlank() && !validEndpoint(it) }) {
                        status = "请输入有效的 HTTPS 服务地址"
                    } else if (dashboard.trim() != config.dashboardUrl && hasSavedDashPass && dashPass.isEmpty()) {
                        status = "更换 Dashboard 地址时请重新输入密码"
                    } else if (url.trim() != config.baseUrl && config.apiKey.isNotEmpty() && key == config.apiKey) {
                        status = "更换 API 地址时请清空或更换旧密钥"
                    } else if (listOf(lanIp, wgIp).any { it.isNotBlank() &&
                        !isNumericIp(it.trim()) }) {
                        status = "请输入有效 IP 地址，或留空使用系统 DNS"
                    } else {
                        config.baseUrl = url
                        config.apiKey = key
                        if (dashboard.trim() != config.dashboardUrl || username.trim() != config.dashUser) {
                            config.selectedProfile = ""
                        }
                        config.dashboardUrl = dashboard
                        config.lanMode = lanMode
                        config.lanIp = lanIp
                        config.wireguardIp = wgIp
                        val input = dashPass
                        showDashPass = false
                        saving = true
                        scope.launch {
                            try {
                                if (config.saveDashboardCredentials(username, input)) {
                                    username = config.dashUser
                                    hasSavedDashPass = config.dashPass.isNotEmpty()
                                    dashPass = ""
                                    status = "已保存 ✓"
                                    onConnectionSaved()
                                } else {
                                    status = "Dashboard 登录信息保存失败，请重试"
                                }
                            } finally {
                                saving = false
                            }
                        }
                    }
                },
                enabled = !loggingIn && !saving,
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium
            ) { Text(if (saving) "保存中…" else "保存") }
        }
    }
}

@Composable
private fun ConnectionField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = true,
        modifier = Modifier.fillMaxWidth())
}


private fun isNumericIp(value: String): Boolean {
    if (':' in value) {
        return value.all { it in "0123456789abcdefABCDEF:." } &&
            runCatching { java.net.InetAddress.getByName(value) }.isSuccess
    }
    val parts = value.split('.')
    return parts.size == 4 && parts.all { part ->
        part.length in 1..3 && part.all { it in '0'..'9' } && part.toInt() in 0..255
    }
}
