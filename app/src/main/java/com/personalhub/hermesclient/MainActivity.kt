package com.personalhub.hermesclient

import android.os.Bundle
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

private enum class Screen { Chat, Settings, Files, Skills }

class MainActivity : ComponentActivity() {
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
                var screen by rememberSaveable { mutableStateOf(if (intent.getBooleanExtra("settings", false)) Screen.Settings else Screen.Chat) }
                var draft by rememberSaveable { mutableStateOf("") }
                when (screen) {
                    Screen.Chat -> ChatScreen(
                        onOpenSettings = { screen = Screen.Settings },
                        onOpenFiles = { screen = Screen.Files },
                        onOpenSkills = { screen = Screen.Skills },
                        chatSize = appearance.chatSize,
                        input = draft,
                        onInputChange = { draft = it }
                    )
                    Screen.Settings -> SettingsScreen(onBack = { screen = Screen.Chat },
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
