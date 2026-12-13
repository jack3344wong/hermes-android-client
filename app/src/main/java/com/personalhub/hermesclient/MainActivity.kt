package com.personalhub.hermesclient

import android.os.Bundle
import android.content.Intent
import androidx.activity.viewModels
import com.personalhub.hermesclient.ui.chat.ChatViewModel
import com.personalhub.hermesclient.ui.chat.AgentHub
import com.personalhub.hermesclient.ui.chat.DirectChat
import com.personalhub.hermesclient.ui.chat.DirectViewModel
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.personalhub.hermesclient.ui.chat.ChatScreen
import com.personalhub.hermesclient.ui.files.FilesScreen
import com.personalhub.hermesclient.ui.settings.SettingsScreen
import com.personalhub.hermesclient.ui.skills.SkillsScreen
import androidx.compose.runtime.remember
import com.personalhub.hermesclient.ui.theme.Appearance
import com.personalhub.hermesclient.ui.theme.DisplayMode
import com.personalhub.hermesclient.ui.theme.Skin
import com.personalhub.hermesclient.ui.theme.HermesTheme

private enum class Screen { Chat, Settings, Files, Skills, Agents, Direct }

class MainActivity : ComponentActivity() {
    private val server by viewModels<ChatViewModel>()
    private val direct by viewModels<DirectViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("appearance", MODE_PRIVATE)
        setContent {
            var appearance by remember {
                mutableStateOf(Appearance(
                    DisplayMode.entries.find { it.name == prefs.getString("mode", "") } ?: DisplayMode.SYSTEM,
                    Skin.entries.find { it.name == prefs.getString("skin", "") } ?: Skin.HERMES,
                    prefs.getInt("chatSize", 16).coerceIn(14, 20)
                ))
            }
            HermesTheme(appearance) {
                var screen by rememberSaveable {
                    mutableStateOf(when {
                        intent.getBooleanExtra("settings", false) -> Screen.Settings
                        direct.active -> Screen.Direct
                        server.config.isDashConfigured -> Screen.Chat
                        else -> Screen.Agents
                    })
                }
                var draft by rememberSaveable { mutableStateOf("") }
                when (screen) {
                    Screen.Agents -> AgentHub(
                        server, direct,
                        onBack = { screen = if (direct.active) Screen.Direct else Screen.Chat },
                        onSettings = { screen = Screen.Settings },
                        onServer = { profile ->
                            direct.useServer()
                            if (profile != server.profile) {
                                server.config.selectedProfile = profile
                                startActivity(Intent(this, MainActivity::class.java))
                                finish()
                            } else screen = Screen.Chat
                        },
                        onDirect = { screen = Screen.Direct }
                    )
                    Screen.Direct -> DirectChat(direct, appearance.chatSize) { screen = Screen.Agents }
                    Screen.Chat -> ChatScreen(
                        viewModel = server,
                        onAgents = { screen = Screen.Agents },
                        onOpenSettings = { screen = Screen.Settings },
                        onOpenFiles = { screen = Screen.Files },
                        onOpenSkills = { screen = Screen.Skills },
                        chatSize = appearance.chatSize,
                        input = draft,
                        onInputChange = { draft = it }
                    )
                    Screen.Settings -> SettingsScreen(onBack = { screen = if (direct.active || !server.config.isDashConfigured) Screen.Agents else Screen.Chat },
                        onConnectionSaved = {
                            startActivity(android.content.Intent(this, MainActivity::class.java).putExtra("settings", true))
                            finish()
                        },
                        appearance = appearance, onAppearance = { value ->
                            appearance = value
                            prefs.edit().putString("mode", value.mode.name)
                                .putString("skin", value.skin.name).putInt("chatSize", value.chatSize).apply()
                        })
                    Screen.Skills -> SkillsScreen(onBack = { screen = Screen.Chat })
                    Screen.Files -> FilesScreen(
                        onBack = { screen = Screen.Chat },
                        onReferenceFile = { path ->
                            draft = listOf(draft.trimEnd(), "服务器文件：$path").filter { it.isNotEmpty() }.joinToString("\n")
                            screen = Screen.Chat
                        }
                    )
                }
            }
        }
    }
}
