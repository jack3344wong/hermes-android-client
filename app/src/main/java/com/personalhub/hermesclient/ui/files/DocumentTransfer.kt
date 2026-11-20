package com.personalhub.hermesclient.ui.files

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.personalhub.hermesclient.data.DashboardFiles
import com.personalhub.hermesclient.ui.chat.ChatAttachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Locale

internal suspend fun pickAttachment(resolver: ContentResolver, uri: Uri): ChatAttachment =
    withContext(Dispatchers.IO) {
        val metadata = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val size = if (cursor.isNull(1)) null else cursor.getLong(1).takeIf { it >= 0 }
                (cursor.getString(0) ?: "文件") to size
            }
        ChatAttachment(metadata?.first ?: "文件", resolver.getType(uri), metadata?.second) {
            resolver.openInputStream(uri) ?: throw IOException("无法读取所选文件")
        }
    }

internal fun createDocumentIntent(name: String, mimeType: String? = null): Intent =
    Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = mimeType ?: MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase(Locale.ROOT))
            ?: "application/octet-stream"
        putExtra(Intent.EXTRA_TITLE, name)
    }

internal suspend fun saveWorkspaceFile(
    resolver: ContentResolver, api: DashboardFiles, root: String, path: String, uri: Uri
) {
    var saved = false
    try {
        api.download(root, path) {
            resolver.openOutputStream(uri, "w") ?: throw IOException("无法写入所选保存位置")
        }
        saved = true
    } finally {
        if (!saved) withContext(NonCancellable + Dispatchers.IO) {
            runCatching { DocumentsContract.deleteDocument(resolver, uri) }
        }
    }
}
