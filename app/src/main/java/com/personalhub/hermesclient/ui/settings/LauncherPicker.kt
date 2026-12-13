package com.personalhub.hermesclient.ui.settings

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.personalhub.hermesclient.R

private enum class LauncherIcon(val alias: String, val title: String, val preview: Int) {
    Morse("Morse", "信使", R.drawable.preview_morse),
    Matrix("Matrix", "点羽", R.drawable.preview_matrix),
    Eclipse("Eclipse", "日蚀", R.drawable.preview_eclipse);

    fun component(context: Context) = ComponentName(context, context.packageName + ".Launcher" + alias)
}

// Android persists enabled components across upgrades. No separate preference to drift out of sync.
private fun currentIcon(context: Context): LauncherIcon =
    LauncherIcon.entries.firstOrNull {
        context.packageManager.getComponentEnabledSetting(it.component(context)) ==
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    } ?: LauncherIcon.Morse

private fun selectIcon(context: Context, icon: LauncherIcon) {
    val pm = context.packageManager
    val flags = PackageManager.DONT_KILL_APP
    val updates = LauncherIcon.entries.sortedByDescending { it == icon }.map {
        it.component(context) to if (it == icon) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
    }
    if (Build.VERSION.SDK_INT >= 33) {
        pm.setComponentEnabledSettings(updates.map { (component, state) ->
            PackageManager.ComponentEnabledSetting(component, state, flags)
        })
    } else {
        // Always enable the new entry first so the app remains launchable.
        val before = updates.associate { it.first to pm.getComponentEnabledSetting(it.first) }
        try {
            updates.forEach { (component, state) -> pm.setComponentEnabledSetting(component, state, flags) }
        } catch (e: RuntimeException) {
            before.entries.reversed().forEach { (component, state) ->
                pm.setComponentEnabledSetting(component, state, flags)
            }
            throw e
        }
    }
}

@Composable
internal fun LauncherPicker() {
    val context = LocalContext.current
    var selected by remember { mutableStateOf(currentIcon(context)) }
    var failed by remember { mutableStateOf(false) }
    Text("桌面图标", style = MaterialTheme.typography.labelMedium)
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LauncherIcon.entries.forEach { icon ->
            val active = selected == icon
            Surface(selected = active, onClick = {
                if (!active || failed) {
                    failed = runCatching { selectIcon(context, icon) }.isFailure
                    selected = currentIcon(context)
                    // Disabling the alias that roots the current task makes Android drop that task,
                    // which would leave the user on the launcher. Relaunch on the newly enabled
                    // alias so the app stays open and returns to Settings.
                    if (!failed) runCatching {
                        context.startActivity(
                            Intent.makeMainActivity(icon.component(context))
                                .putExtra("settings", true)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
                        )
                    }
                }
            }, modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.medium,
                color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(painterResource(icon.preview), null, Modifier.size(52.dp).clip(RoundedCornerShape(11.dp)))
                    Spacer(Modifier.height(6.dp))
                    Text(icon.title, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
    if (failed) Text("未能切换桌面图标，请重试", color = MaterialTheme.colorScheme.error)
    else Text("点选即生效，桌面刷新可能需要几秒。", style = MaterialTheme.typography.bodySmall)
}
