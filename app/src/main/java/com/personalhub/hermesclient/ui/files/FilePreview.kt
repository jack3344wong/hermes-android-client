package com.personalhub.hermesclient.ui.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personalhub.hermesclient.R
import com.personalhub.hermesclient.data.DashboardFiles
import com.personalhub.hermesclient.ui.chat.MarkdownReply
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.charset.Charset
import java.util.Locale
import kotlin.math.roundToInt

/** 产物应用内预览：Markdown/纯文本/代码、图片（双指缩放）、PDF（PdfRenderer 逐页渲染）、
 * csv/tsv/xlsx/docx/pptx（端侧解析，见 OfficeFormats/OfficeViews）。 */

internal enum class PreviewKind {
    Markdown, PlainText, Code, Image, Pdf,
    Delimited, Xlsx, Docx, Pptx, LegacyXls, LegacyDoc, LegacyPpt, Unsupported
}

private val CODE_EXTENSIONS = setOf(
    "kt", "kts", "java", "py", "js", "mjs", "cjs", "ts", "jsx", "tsx", "c", "h", "cc", "cpp", "hpp",
    "cs", "go", "rs", "rb", "php", "sh", "bash", "zsh", "fish", "sql", "html", "htm", "css", "scss",
    "less", "vue", "swift", "lua", "pl", "r", "dart", "scala", "groovy", "gradle", "proto", "diff", "patch"
)
private val TEXT_EXTENSIONS = setOf(
    "txt", "log", "json", "jsonl", "yaml", "yml", "toml", "ini", "conf", "cfg",
    "properties", "tex", "adoc", "rst", "srt", "vtt", "env"
)
private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp")

/** 文本类只读取前 512 KB 并提示截断；图片/PDF/Office 设下载上限，超限回退下载。 */
private const val TEXT_LIMIT = 512 * 1024
private const val IMAGE_LIMIT = 20L * 1024 * 1024
private const val PDF_LIMIT = 50L * 1024 * 1024
private const val OFFICE_LIMIT = 20L * 1024 * 1024
private const val PDF_PAGE_WIDTH_CAP = 1440

internal fun previewKind(name: String): PreviewKind {
    val lower = name.lowercase(Locale.ROOT)
    val dot = lower.lastIndexOf('.')
    // README 这类无扩展名文件按纯文本预览；以点结尾的名称视为不可识别。
    if (dot < 0) return PreviewKind.PlainText
    if (dot == lower.length - 1) return PreviewKind.Unsupported
    val ext = lower.substring(dot + 1)
    return when {
        ext == "md" || ext == "markdown" -> PreviewKind.Markdown
        ext == "pdf" -> PreviewKind.Pdf
        ext == "csv" || ext == "tsv" -> PreviewKind.Delimited
        ext == "xlsx" || ext == "xlsm" -> PreviewKind.Xlsx
        ext == "docx" -> PreviewKind.Docx
        ext == "pptx" -> PreviewKind.Pptx
        ext == "xls" -> PreviewKind.LegacyXls
        ext == "doc" -> PreviewKind.LegacyDoc
        ext == "ppt" -> PreviewKind.LegacyPpt
        ext in IMAGE_EXTENSIONS -> PreviewKind.Image
        ext in CODE_EXTENSIONS -> PreviewKind.Code
        ext in TEXT_EXTENSIONS -> PreviewKind.PlainText
        else -> PreviewKind.Unsupported
    }
}

/** 不可重试的预览失败（格式超限、无法解码等），与网络错误区分开。 */
private class PreviewPermanentException(message: String) : IOException(message)

private sealed interface PreviewContent {
    class TextBody(val text: String, val truncated: Boolean) : PreviewContent
    class Picture(val bitmap: Bitmap) : PreviewContent
    class PdfDoc(val file: File, val pageCount: Int) : PreviewContent
    class Sheet(val data: TableData) : PreviewContent
    class Workbook(val wb: XlsxWorkbook) : PreviewContent
    class LegacyWorkbook(val sheets: List<Pair<String, TableData>>) : PreviewContent
    class Document(val blocks: List<DocBlock>) : PreviewContent
    class Slides(val pages: List<SlidePage>) : PreviewContent
}

private sealed interface PreviewState {
    object Loading : PreviewState
    object UnsupportedFormat : PreviewState
    class Failed(val message: String, val retryable: Boolean) : PreviewState
    class Shown(val content: PreviewContent) : PreviewState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FilePreviewScreen(
    root: String,
    path: String,
    files: DashboardFiles,
    chatSize: Int,
    onBack: () -> Unit,
    onDownload: () -> Unit
) {
    val name = path.substringAfterLast('/')
    val kind = remember(name) { previewKind(name) }
    var attempt by remember { mutableIntStateOf(0) }
    var state by remember {
        mutableStateOf<PreviewState>(
            when (kind) {
                PreviewKind.Unsupported -> PreviewState.UnsupportedFormat
                else -> PreviewState.Loading
            }
        )
    }
    val context = LocalContext.current

    LaunchedEffect(root, path, kind, attempt) {
        if (kind == PreviewKind.Unsupported) return@LaunchedEffect
        state = PreviewState.Loading
        state = try {
            PreviewState.Shown(loadPreviewContent(context, files, root, path, kind))
        } catch (e: CancellationException) {
            throw e
        } catch (e: PreviewPermanentException) {
            PreviewState.Failed(e.message ?: "无法预览该文件", retryable = false)
        } catch (e: OfficeParseException) {
            PreviewState.Failed(e.message ?: "文件已损坏，无法解析", retryable = false)
        } catch (e: Exception) {
            PreviewState.Failed(networkMessage(e), retryable = true)
        }
    }

    // 退出预览时清理写入缓存目录的临时 PDF。
    DisposableEffect(Unit) {
        onDispose {
            val current = state
            if (current is PreviewState.Shown && current.content is PreviewContent.PdfDoc) {
                runCatching { current.content.file.delete() }
            }
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize()) {
            TopAppBar(
                title = {
                    Text(
                        name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回对话")
                    }
                },
                actions = {
                    TextButton(onClick = onDownload) {
                        Icon(painterResource(R.drawable.ic_download), null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("下载")
                    }
                }
            )
            when (val current = state) {
                PreviewState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "正在加载预览…",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                PreviewState.UnsupportedFormat -> PreviewNotice(
                    message = "该格式暂不支持应用内预览，请下载后查看",
                    retryable = false,
                    onRetry = null,
                    onDownload = onDownload
                )
                is PreviewState.Failed -> PreviewNotice(
                    message = current.message,
                    retryable = current.retryable,
                    onRetry = { attempt++ },
                    onDownload = onDownload
                )
                is PreviewState.Shown -> when (val content = current.content) {
                    is PreviewContent.TextBody -> TextPreview(kind, content, chatSize)
                    is PreviewContent.Picture -> ZoomableImage(content.bitmap)
                    is PreviewContent.PdfDoc -> PdfPreview(content)
                    is PreviewContent.Sheet -> TableView(content.data, chatSize)
                    is PreviewContent.Workbook -> XlsxView(content.wb, chatSize, onDownload)
                    is PreviewContent.LegacyWorkbook -> LegacyWorkbookView(content.sheets, chatSize)
                    is PreviewContent.Document -> DocView(content.blocks, chatSize)
                    is PreviewContent.Slides -> SlidesView(content.pages, chatSize)
                }
            }
        }
    }
}

private fun networkMessage(e: Exception): String = when (e) {
    is UnknownHostException, is ConnectException, is SocketTimeoutException ->
        "网络连接失败，请检查网络后重试"
    else -> e.message?.takeIf { it.isNotBlank() } ?: "预览失败，请重试或下载查看"
}

private suspend fun loadPreviewContent(
    context: Context,
    files: DashboardFiles,
    root: String,
    path: String,
    kind: PreviewKind
): PreviewContent = when (kind) {
    PreviewKind.Markdown, PreviewKind.PlainText, PreviewKind.Code -> {
        val fetched = files.fetchLimited(root, path, TEXT_LIMIT.toLong())
        PreviewContent.TextBody(decodeText(fetched.bytes), fetched.truncated)
    }
    PreviewKind.Image -> {
        val fetched = files.fetchLimited(root, path, IMAGE_LIMIT)
        if (fetched.truncated) throw PreviewPermanentException("图片超过 20 MB 预览上限，请下载后查看")
        val bitmap = BitmapFactory.decodeByteArray(fetched.bytes, 0, fetched.bytes.size)
            ?: throw PreviewPermanentException("无法解码该图片，请下载后查看")
        PreviewContent.Picture(bitmap)
    }
    PreviewKind.Pdf -> {
        val fetched = files.fetchLimited(root, path, PDF_LIMIT)
        if (fetched.truncated) throw PreviewPermanentException("PDF 超过 50 MB 预览上限，请下载后查看")
        // 清理上一次预览遗留的临时文件，再写入本次内容。
        runCatching {
            context.cacheDir.listFiles()
                ?.filter { it.name.startsWith("preview-") && it.name.endsWith(".pdf") }
                ?.forEach { it.delete() }
        }
        val file = File(context.cacheDir, "preview-${System.currentTimeMillis()}.pdf")
        file.writeBytes(fetched.bytes)
        val pageCount = runCatching {
            PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { it.pageCount }
        }.getOrElse {
            runCatching { file.delete() }
            throw PreviewPermanentException("无法解析该 PDF，请下载后查看")
        }
        if (pageCount <= 0) {
            runCatching { file.delete() }
            throw PreviewPermanentException("该 PDF 没有可显示的页面，请下载后查看")
        }
        PreviewContent.PdfDoc(file, pageCount)
    }
    PreviewKind.Delimited -> {
        val fetched = files.fetchLimited(root, path, TEXT_LIMIT.toLong())
        val text = decodeText(fetched.bytes).removePrefix("\uFEFF")
        val delimiter = if (path.endsWith(".tsv", ignoreCase = true)) '\t' else ','
        PreviewContent.Sheet(OfficeFormats.parseDelimited(text, delimiter, fetched.truncated))
    }
    PreviewKind.Xlsx -> PreviewContent.Workbook(OfficeFormats.parseXlsxStructure(fetchOffice(files, root, path)))
    PreviewKind.Docx -> PreviewContent.Document(OfficeFormats.parseDocx(fetchOffice(files, root, path)))
    PreviewKind.Pptx -> PreviewContent.Slides(OfficeFormats.parsePptx(fetchOffice(files, root, path)))
    PreviewKind.LegacyXls -> PreviewContent.LegacyWorkbook(
        LegacyOfficeFormats.parseXlsAuto(fetchLegacy(files, root, path))
    )
    PreviewKind.LegacyDoc -> PreviewContent.Document(
        LegacyOfficeFormats.parseDoc(fetchLegacy(files, root, path))
    )
    PreviewKind.LegacyPpt -> PreviewContent.Slides(
        LegacyOfficeFormats.parsePpt(fetchLegacy(files, root, path))
    )
    PreviewKind.Unsupported -> throw PreviewPermanentException("该格式暂不支持应用内预览")
}

/** Office 容器抓取：20 MB 上限；OLE2 头（加密 OOXML 或伪装扩展名的旧版文件）直接拒绝。 */
private suspend fun fetchOffice(files: DashboardFiles, root: String, path: String): ByteArray {
    val fetched = files.fetchLimited(root, path, OFFICE_LIMIT)
    if (fetched.truncated) throw PreviewPermanentException("文件超过 20 MB 预览上限，请下载后查看")
    if (OfficeFormats.isOle2(fetched.bytes)) {
        throw PreviewPermanentException("这是加密的或旧版二进制 Office 文件，暂不支持应用内预览，请下载后查看")
    }
    return fetched.bytes
}

/** 旧版 Office 抓取：同样 20 MB 上限；OLE2 属正常形态，交由 LegacyOfficeFormats 识别加密/损坏。 */
private suspend fun fetchLegacy(files: DashboardFiles, root: String, path: String): ByteArray {
    val fetched = files.fetchLimited(root, path, OFFICE_LIMIT)
    if (fetched.truncated) throw PreviewPermanentException("文件超过 20 MB 预览上限，请下载后查看")
    return fetched.bytes
}

/** UTF-8 优先；替换字符密度高时回退 GBK（旧 Windows 中文文档常见）。 */
internal fun decodeText(bytes: ByteArray): String {
    val utf8 = String(bytes, Charsets.UTF_8)
    val replaced = utf8.count { it == '\uFFFD' }
    if (replaced * 100 < utf8.length) return utf8
    return runCatching { String(bytes, Charset.forName("GBK")) }.getOrDefault(utf8)
}

@Composable
private fun TextPreview(kind: PreviewKind, content: PreviewContent.TextBody, chatSize: Int) {
    Column(Modifier.fillMaxSize()) {
        if (content.truncated) {
            Text(
                "文件较大，仅显示前 512 KB 内容，完整文件请下载查看",
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                style = MaterialTheme.typography.labelMedium
            )
        }
        if (content.text.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("（空文件）", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Column
        }
        SelectionContainer {
            when (kind) {
                PreviewKind.Markdown -> Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                ) { MarkdownReply(content.text, chatSize) }
                PreviewKind.Code -> Text(
                    content.text,
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState())
                        .padding(16.dp),
                    fontFamily = FontFamily.Monospace,
                    fontSize = (chatSize - 1).sp,
                    lineHeight = ((chatSize - 1) * 1.45f).sp,
                    softWrap = false
                )
                else -> Text(
                    content.text,
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    fontSize = chatSize.sp,
                    lineHeight = (chatSize * 1.5f).sp
                )
            }
        }
    }
}

@Composable
private fun ZoomableImage(bitmap: Bitmap) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        scale = (scale * zoomChange).coerceIn(1f, 8f)
        offset = if (scale > 1f) {
            val limit = 1500f * (scale - 1f)
            Offset(
                (offset.x + panChange.x).coerceIn(-limit, limit),
                (offset.y + panChange.y).coerceIn(-limit, limit)
            )
        } else Offset.Zero
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .transformable(transformState)
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    if (scale > 1f) {
                        scale = 1f
                        offset = Offset.Zero
                    } else {
                        scale = 2.5f
                    }
                })
            },
        contentAlignment = Alignment.Center
    ) {
        Image(
            bitmap.asImageBitmap(),
            contentDescription = null,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
            contentScale = ContentScale.Fit
        )
        if (scale > 1f) {
            TextButton(
                onClick = { scale = 1f; offset = Offset.Zero },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(12.dp)
            ) { Text("重置缩放") }
        }
    }
}

@Composable
private fun PdfPreview(content: PreviewContent.PdfDoc) {
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val widthPx = with(density) { configuration.screenWidthDp.dp.toPx() }
        .roundToInt()
        .coerceIn(360, PDF_PAGE_WIDTH_CAP)
    val renderer = remember(content.file) {
        runCatching { PdfRenderer(ParcelFileDescriptor.open(content.file, ParcelFileDescriptor.MODE_READ_ONLY)) }
            .getOrNull()
    }
    DisposableEffect(renderer) {
        onDispose { runCatching { renderer?.let { r -> synchronized(r) { r.close() } } } }
    }
    if (renderer == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("无法打开该 PDF，请下载后查看", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
        contentPadding = PaddingValues(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(content.pageCount) { index ->
            var page by remember(index) { mutableStateOf<Bitmap?>(null) }
            LaunchedEffect(index, renderer) {
                page = withContext(Dispatchers.IO) {
                    runCatching {
                        synchronized(renderer) {
                            renderer.openPage(index).use { pdfPage ->
                                val scale = widthPx.toFloat() / pdfPage.width.coerceAtLeast(1)
                                val bitmap = Bitmap.createBitmap(
                                    widthPx,
                                    (pdfPage.height.coerceAtLeast(1) * scale).roundToInt().coerceAtLeast(1),
                                    Bitmap.Config.ARGB_8888
                                )
                                bitmap.eraseColor(AndroidColor.WHITE)
                                pdfPage.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                bitmap
                            }
                        }
                    }.getOrNull()
                }
            }
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val rendered = page
                if (rendered != null) {
                    Image(
                        rendered.asImageBitmap(),
                        contentDescription = "第 ${index + 1} 页",
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    }
                }
                Text(
                    "第 ${index + 1} / ${content.pageCount} 页",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

@Composable
internal fun PreviewNotice(
    message: String,
    retryable: Boolean,
    onRetry: (() -> Unit)?,
    onDownload: () -> Unit
) {
    Box(
        Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (retryable && onRetry != null) {
                    Button(onClick = onRetry) { Text("重试") }
                }
                OutlinedButton(onClick = onDownload) {
                    Icon(painterResource(R.drawable.ic_download), null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("下载")
                }
            }
        }
    }
}
