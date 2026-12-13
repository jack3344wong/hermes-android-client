package com.personalhub.hermesclient.ui.files

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 表格 / Office 预览视图：csv、tsv、xlsx（多工作表）、docx、pptx。 */

@Composable
private fun TruncationBanner(text: String) {
    Text(
        text,
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        style = MaterialTheme.typography.labelMedium
    )
}

private fun tableNotice(data: TableData): String? {
    val parts = ArrayList<String>()
    if (data.fetchTruncated) parts.add("文件超过预览大小上限")
    if (data.rowTruncated) parts.add("行数超限，仅显示前 ${data.rows.size} 行")
    if (data.colTruncated) parts.add("列数超限，右侧部分列未显示")
    return if (parts.isEmpty()) null else parts.joinToString("；") + "，完整内容请下载查看"
}

@Composable
private fun rememberColumnWidths(rows: List<List<String>>, columns: Int, style: TextStyle): List<Dp> {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(rows, columns, style, measurer, density) {
        val sample = rows.take(60)
        List(columns) { c ->
            var maxPx = measurer.measure("0000", style, softWrap = false).size.width
            for (row in sample) {
                val cell = row.getOrNull(c).orEmpty().ifBlank { " " }
                val w = measurer.measure(cell.take(80), style, softWrap = false).size.width
                if (w > maxPx) maxPx = w
            }
            with(density) { maxPx.toDp() + 26.dp }.coerceIn(64.dp, 280.dp)
        }
    }
}

@Composable
private fun TableRow(cells: List<String>, widths: List<Dp>, style: TextStyle, header: Boolean) {
    val total = widths.fold(0.dp) { sum, w -> sum + w }
    Column(Modifier.width(total)) {
        Row(
            Modifier
                .height(IntrinsicSize.Min)
                .background(if (header) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
        ) {
            widths.forEachIndexed { index, w ->
                Text(
                    cells.getOrNull(index).orEmpty(),
                    Modifier
                        .width(w)
                        .fillMaxHeight()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    style = style,
                    fontWeight = if (header) FontWeight.Bold else null,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
                VerticalDivider(Modifier.fillMaxHeight(), color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        HorizontalDivider(Modifier.width(total), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** 通用表格视图：首行固定，纵横双向滚动；用于 csv/tsv 与 xlsx 单个工作表。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TableView(data: TableData, chatSize: Int, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize()) {
        tableNotice(data)?.let { TruncationBanner(it) }
        if (data.rows.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("（没有可显示的表格内容）", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Column
        }
        val style = MaterialTheme.typography.bodySmall.copy(fontSize = (chatSize - 2).sp)
        val widths = rememberColumnWidths(data.rows, data.columnCount, style)
        val horizontal = rememberScrollState()
        Box(
            Modifier
                .fillMaxSize()
                .horizontalScroll(horizontal)
        ) {
            LazyColumn(Modifier.fillMaxHeight()) {
                stickyHeader { TableRow(data.rows.first(), widths, style, header = true) }
                items(data.rows.size - 1) { index ->
                    TableRow(data.rows[index + 1], widths, style, header = false)
                }
            }
        }
    }
}

/** xlsx：工作表切换（FilterChip），选中表按需解析并缓存。 */
@Composable
internal fun XlsxView(wb: XlsxWorkbook, chatSize: Int, onDownload: () -> Unit) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val cache = remember { mutableStateMapOf<Int, TableData>() }
    var sheet by remember { mutableStateOf<TableData?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(selected, wb) {
        val cached = cache[selected]
        if (cached != null) {
            sheet = cached
            error = null
            return@LaunchedEffect
        }
        sheet = null
        error = null
        sheet = try {
            withContext(Dispatchers.IO) { OfficeFormats.parseXlsxSheet(wb, selected) }
                .also { cache[selected] = it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "无法读取该工作表"
            null
        }
    }
    Column(Modifier.fillMaxSize()) {
        if (wb.sheets.size > 1) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                wb.sheets.forEachIndexed { index, sheetRef ->
                    FilterChip(
                        selected = index == selected,
                        onClick = { selected = index },
                        label = { Text(sheetRef.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }
            }
            HorizontalDivider()
        }
        val current = sheet
        when {
            error != null -> PreviewNotice(
                message = error ?: "无法读取该工作表",
                retryable = false,
                onRetry = null,
                onDownload = onDownload
            )
            current != null -> TableView(current, chatSize)
            else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
    }
}

/** 旧版 .xls：全部工作表已一次性解析，Chip 切换即时显示。 */
@Composable
internal fun LegacyWorkbookView(sheets: List<Pair<String, TableData>>, chatSize: Int) {
    if (sheets.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("（没有可显示的表格内容）", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val index = selected.coerceIn(0, sheets.size - 1)
    Column(Modifier.fillMaxSize()) {
        if (sheets.size > 1) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                sheets.forEachIndexed { i, sheet ->
                    FilterChip(
                        selected = i == index,
                        onClick = { selected = i },
                        label = { Text(sheet.first, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }
            }
            HorizontalDivider()
        }
        TableView(sheets[index].second, chatSize)
    }
}

/** docx：标题/段落/列表/表格/图片占位的文档流。 */
@Composable
internal fun DocView(blocks: List<DocBlock>, chatSize: Int) {
    if (blocks.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("（文档没有可显示的文本内容）", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(blocks) { block ->
            when (block) {
                is DocBlock.Heading -> SelectionContainer {
                    Text(
                        block.text,
                        fontWeight = FontWeight.Bold,
                        fontSize = (chatSize + (6 - block.level).coerceIn(0, 5)).sp,
                        lineHeight = (chatSize * 1.6f).sp,
                        color = if (block.level <= 2) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
                is DocBlock.Para -> SelectionContainer {
                    Row(Modifier.padding(start = (block.indent * 16).dp)) {
                        block.listMarker?.let {
                            Text(it, fontSize = chatSize.sp, lineHeight = (chatSize * 1.5f).sp)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(block.text, fontSize = chatSize.sp, lineHeight = (chatSize * 1.5f).sp)
                    }
                }
                is DocBlock.Table -> DocTableView(block.rows, chatSize)
                DocBlock.ImagePlaceholder -> Text(
                    "[图片]",
                    Modifier
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant,
                            MaterialTheme.shapes.small
                        )
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}

@Composable
private fun DocTableView(rows: List<List<String>>, chatSize: Int) {
    if (rows.isEmpty()) return
    val style = MaterialTheme.typography.bodySmall.copy(fontSize = (chatSize - 2).sp)
    val columns = rows.maxOf { it.size }
    val widths = rememberColumnWidths(rows, columns, style)
    Column(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 4.dp)
    ) {
        rows.forEachIndexed { rowIndex, row ->
            TableRow(row, widths, style, header = rowIndex == 0)
        }
    }
}

/** pptx：按页翻页（左右滑动），标题 + 正文文本。 */
@Composable
internal fun SlidesView(pages: List<SlidePage>, chatSize: Int) {
    if (pages.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("（演示文稿没有可显示的文本内容）", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val pagerState = rememberPagerState(pageCount = { pages.size })
    Column(Modifier.fillMaxSize()) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { page ->
            SlideCard(pages[page], chatSize, page)
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                "第 ${pagerState.currentPage + 1} / ${pages.size} 页 · 左右滑动翻页",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SlideCard(slide: SlidePage, chatSize: Int, index: Int) {
    OutlinedCard(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SelectionContainer {
                Text(
                    slide.title.ifBlank { "幻灯片 ${index + 1}" },
                    fontWeight = FontWeight.Bold,
                    fontSize = (chatSize + 4).sp,
                    lineHeight = (chatSize * 1.5f).sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            HorizontalDivider()
            if (slide.body.isNotEmpty()) {
                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        slide.body.forEach { line ->
                            Text(line, fontSize = chatSize.sp, lineHeight = (chatSize * 1.5f).sp)
                        }
                    }
                }
            } else {
                Text(
                    "（本页无文本内容）",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
