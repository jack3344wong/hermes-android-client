package com.personalhub.hermesclient.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryTopBar(
    title: String,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    refreshing: Boolean,
    canGoBack: Boolean = true
) {
    TopAppBar(
        title = { Text(title, Modifier.semantics { heading() }, fontWeight = FontWeight.SemiBold) },
        navigationIcon = {
            IconButton(onClick = onBack, enabled = canGoBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回聊天")
            }
        },
        actions = {
            IconButton(onClick = onRefresh, enabled = !refreshing) {
                Icon(Icons.Default.Refresh, "刷新")
            }
        }
    )
}

@Composable
internal fun LibraryStatus(
    loading: Boolean,
    loadingLabel: String,
    error: String?,
    detail: String?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!loading && error == null && detail == null) return
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        color = colors.surfaceContainer,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                if (loading) loadingLabel else if (error != null) "加载失败" else requireNotNull(detail),
                style = MaterialTheme.typography.titleSmall
            )
            if (loading) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else if (error != null) {
                Text(error, style = MaterialTheme.typography.bodySmall, color = colors.error)
                TextButton(onClick = onRetry) { Text("重试") }
            }
        }
    }
}
