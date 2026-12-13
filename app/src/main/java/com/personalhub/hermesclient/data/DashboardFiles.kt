package com.personalhub.hermesclient.data

import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

data class WorkspaceFile(
    val name: String,
    val path: String,
    val directory: Boolean,
    val size: Long?,
    val mimeType: String?
)

data class WorkspaceListing(val path: String, val entries: List<WorkspaceFile>)

/** 预览抓取结果：最多 maxBytes+1 字节，truncated 表示文件超出上限被截断。 */
class FetchedFile(val bytes: ByteArray, val truncated: Boolean)

/** Browse and transfer within a workspace selected in the app. Dashboard authenticates each request. */
class DashboardFiles(private val dashboard: DashboardApi) {
    /** Resolve a server directory before attaching it to a project. */
    suspend fun projectDirectory(path: String): String {
        val input = path.trim()
        require('\\' !in input) { "请选择服务器上的 Linux 目录，请使用正斜杠 /" }
        require(input.startsWith('/') && !input.any { it.isISOControl() } &&
            input.split('/').none { it == "." || it == ".." }) { "请选择有效的服务器目录" }
        return directoryJson(input).getString("path")
    }

    suspend fun defaultDirectory(): String = directoryJson(null).getString("path")

    suspend fun projectFolderTree(path: String): WorkspaceListing {
        require('\\' !in path) { "目录中含有反斜杠，请重新选择服务器上的目录" }
        val json = directoryJson(path.trim().ifBlank { null })
        val entries = json.getJSONArray("entries")
        return WorkspaceListing(json.getString("path"), buildList {
            for (i in 0 until entries.length()) {
                val row = entries.optJSONObject(i) ?: continue
                if (row.optBoolean("is_directory") && !row.optString("name").startsWith('.')) {
                    add(readEntry(row))
                }
            }
        })
    }

    suspend fun list(root: String, path: String): WorkspaceListing {
        require('\\' !in root) { "项目路径含有反斜杠。请在项目设置中重新选择服务器主目录，保存后重试。" }
        checkPath(root, path)
        val json = directoryJson(path)
        val resolved = json.getString("path")
        checkPath(root, resolved)
        val entries = json.getJSONArray("entries")
        return WorkspaceListing(resolved, buildList {
            for (i in 0 until entries.length()) {
                val row = entries.optJSONObject(i) ?: continue
                val entry = readEntry(row)
                if (!row.optBoolean("broken_link") && entry.path != resolved && isWithin(root, entry.path)) {
                    add(entry)
                }
            }
        })
    }

    private suspend fun directoryJson(path: String?): JSONObject = dashboard.authenticatedRequest("/api/files", { url ->
        val target = if (path.isNullOrBlank()) url else url.newBuilder().addQueryParameter("path", path).build()
        Request.Builder().url(target).build()
    }) { response ->
        JSONObject(response.body?.string() ?: throw IOException("服务器未返回目录"))
    }

    suspend fun upload(
        root: String,
        directory: String,
        fileName: String,
        mimeType: String?,
        size: Long?,
        openInput: () -> InputStream
    ): WorkspaceFile {
        checkPath(root, directory)
        require(size == null || size in 0..MAX_BYTES) { "单个文件最多 100 MiB" }
        val name = uploadName(fileName)
        val path = "${directory.trimEnd('/')}/$name"
        val file = object : RequestBody() {
            override fun contentType(): MediaType? = mimeType?.toMediaTypeOrNull()
            override fun contentLength() = size ?: -1L
            override fun writeTo(sink: BufferedSink) {
                openInput().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count == -1) break
                        total += count
                        if (total > MAX_BYTES) throw IOException("单个文件最多 100 MiB")
                        sink.write(buffer, 0, count)
                    }
                }
            }
        }
        val multipart = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("path", path)
            .addFormDataPart("overwrite", "false")
            .addFormDataPart("file", name, file)
            .build()
        return dashboard.authenticatedRequest("/api/files/upload-stream", { url ->
            Request.Builder().url(url).post(multipart).build()
        }) { response ->
            val json = JSONObject(response.body?.string() ?: throw IOException("服务器未确认上传"))
            if (!json.optBoolean("ok")) throw IOException("服务器未确认上传")
            readEntry(json.getJSONObject("entry")).also { checkPath(root, it.path) }
        }
    }

    suspend fun download(root: String, path: String, openOutput: () -> OutputStream) {
        checkPath(root, path)
        dashboard.authenticatedRequest("/api/files/download", { url ->
            Request.Builder().url(url.newBuilder().addQueryParameter("path", path).build()).build()
        }) { response ->
            val body = response.body ?: throw IOException("服务器未返回文件")
            // A login page or JSON error must never be written into the selected document.
            if (response.header("Content-Disposition")?.startsWith("attachment", ignoreCase = true) != true) {
                throw IOException("服务器未返回可下载文件")
            }
            body.byteStream().use { input ->
                openOutput().use { output -> input.copyTo(output) }
            }
        }
    }

    /** 为应用内预览抓取最多 maxBytes 字节；鉴权、路径边界与 download 相同。 */
    suspend fun fetchLimited(root: String, path: String, maxBytes: Long): FetchedFile {
        checkPath(root, path)
        return dashboard.authenticatedRequest("/api/files/download", { url ->
            Request.Builder().url(url.newBuilder().addQueryParameter("path", path).build()).build()
        }) { response ->
            val body = response.body ?: throw IOException("服务器未返回文件")
            if (response.header("Content-Disposition")?.startsWith("attachment", ignoreCase = true) != true) {
                throw IOException("服务器未返回可下载文件")
            }
            body.byteStream().use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(32 * 1024)
                var total = 0L
                var truncated = false
                while (total <= maxBytes) {
                    val want = minOf(buffer.size.toLong(), maxBytes + 1 - total).toInt()
                    val count = input.read(buffer, 0, want)
                    if (count == -1) break
                    out.write(buffer, 0, count)
                    total += count
                    if (total > maxBytes) {
                        truncated = true
                        break
                    }
                }
                FetchedFile(out.toByteArray(), truncated)
            }
        }
    }

    private fun readEntry(row: JSONObject) = WorkspaceFile(
        name = row.getString("name"),
        path = row.getString("path"),
        directory = row.optBoolean("is_directory"),
        size = if (row.isNull("size")) null else row.optLong("size"),
        mimeType = if (row.isNull("mime_type")) null else row.optString("mime_type").ifBlank { null }
    )

    private fun checkPath(root: String, path: String) {
        require(isWithin(root, path)) { "路径超出所选工作目录" }
    }

    private fun isWithin(root: String, path: String): Boolean {
        val boundary = root.trimEnd('/')
        return boundary.startsWith('/') && boundary.isNotBlank() &&
            (path == boundary || path.startsWith("$boundary/")) &&
            path.split('/').drop(1).none { it.isBlank() || it == "." || it == ".." || '\u0000' in it }
    }

    private fun uploadName(raw: String): String {
        val clean = raw.trim().map { char ->
            if (char == '/' || char == '\\' || char.isISOControl()) '_' else char
        }.joinToString("").trim('.').ifBlank { "文件" }
        // Independent clients can upload identically named files without colliding.
        val suffix = UUID.randomUUID().toString().replace("-", "").take(16)
        val dot = clean.lastIndexOf('.')
        val stem = if (dot > 0) clean.substring(0, dot) else clean
        val extension = if (dot > 0) clean.substring(dot).take(15) else ""
        return "${stem.take(56)}-$suffix$extension"
    }

    companion object {
        private const val MAX_BYTES = 100L * 1024 * 1024
    }
}
