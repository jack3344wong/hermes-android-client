package com.personalhub.hermesclient.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.commonmark.ext.gfm.strikethrough.Strikethrough
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.*
import org.commonmark.node.*
import org.commonmark.node.Paragraph
import org.commonmark.parser.Parser

private val parser = Parser.builder()
    .extensions(listOf(TablesExtension.create(), StrikethroughExtension.create()))
    .build()

private fun Node.children() = generateSequence(firstChild) { it.next }

@Composable
internal fun MarkdownReply(source: String, size: Int) {
    val document = remember(source) { parser.parse(source) }
    Blocks(document, size)
}

@Composable
private fun Blocks(parent: Node, size: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        parent.children().forEach { node ->
            when (node) {
                is Paragraph -> InlineText(node, size)
                is Heading -> InlineText(node, size + (7 - node.level), bold = true)
                is TableBlock -> MarkdownTable(node, size)
                is ThematicBreak -> HorizontalDivider(Modifier.padding(vertical = 4.dp))
                is FencedCodeBlock -> CodeBlock(node.literal, size)
                is IndentedCodeBlock -> CodeBlock(node.literal, size)
                is HtmlBlock -> CodeBlock(node.literal, size)
                is BlockQuote -> Row(Modifier.height(IntrinsicSize.Min)) {
                    Spacer(Modifier.width(3.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outline))
                    Spacer(Modifier.width(10.dp))
                    Blocks(node, size)
                }
                is ListBlock -> {
                    val start = (node as? OrderedList)?.markerStartNumber ?: 1
                    node.children().forEachIndexed { index, item ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(if (node is OrderedList) "${start + index}." else "•", fontSize = size.sp)
                            Blocks(item, size)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeBlock(literal: String, size: Int) {
    Text(literal.removeSuffix("\n"),
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant)
            .horizontalScroll(rememberScrollState()).padding(10.dp),
        fontFamily = FontFamily.Monospace, fontSize = size.sp,
        lineHeight = (size * 1.45f).sp, softWrap = false)
}

private fun AnnotatedString.Builder.inlineChildren(parent: Node, linkColor: Color, codeColor: Color) {
    parent.children().forEach { node ->
        when (node) {
            is org.commonmark.node.Text -> append(node.literal)
            is SoftLineBreak, is HardLineBreak -> append('\n')
            is HtmlInline -> append(node.literal)
            is Code -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeColor)) { append(node.literal) }
            is StrongEmphasis -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { inlineChildren(node, linkColor, codeColor) }
            is Emphasis -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { inlineChildren(node, linkColor, codeColor) }
            is Strikethrough -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { inlineChildren(node, linkColor, codeColor) }
            is Link -> {
                val url = runCatching { java.net.URI(node.destination) }.getOrNull()
                if (url?.scheme?.lowercase() in setOf("https", "http") && !url?.host.isNullOrEmpty()) {
                    val styles = TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline))
                    withLink(LinkAnnotation.Url(node.destination, styles)) { inlineChildren(node, linkColor, codeColor) }
                } else inlineChildren(node, linkColor, codeColor)
            }
            else -> inlineChildren(node, linkColor, codeColor)
        }
    }
}

@Composable
private fun formatted(node: Node): AnnotatedString {
    val colors = MaterialTheme.colorScheme
    return remember(node, colors.primary, colors.surfaceVariant) {
        buildAnnotatedString { inlineChildren(node, colors.primary, colors.surfaceVariant) }
    }
}

@Composable
private fun InlineText(node: Node, size: Int, bold: Boolean = false) {
    Text(formatted(node), fontSize = size.sp, lineHeight = (size * 1.5f).sp,
        fontWeight = if (bold) FontWeight.Bold else null)
}

@Composable
private fun MarkdownTable(table: TableBlock, size: Int) {
    val rows = remember(table) {
        table.children().flatMap { section -> section.children() }
            .map { row -> row.children().filterIsInstance<TableCell>().toList() }.toList()
    }
    val columns = rows.maxOfOrNull { it.size } ?: return
    if (columns == 0) return
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val baseStyle = androidx.compose.material3.LocalTextStyle.current.copy(fontSize = size.sp, lineHeight = (size * 1.45f).sp)
    val content = rows.map { row -> row.map { formatted(it) } }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val widths = remember(content, maxWidth, density, baseStyle, measurer) {
            val preferred = List(columns) { c ->
                val pixels = content.maxOf { row ->
                    val cell = row.getOrNull(c)
                    if (cell == null) 0 else measurer.measure(cell, baseStyle.copy(fontWeight = FontWeight.Bold), softWrap = false).size.width
                }
                (with(density) { pixels.toDp() } + 20.dp).coerceIn(68.dp, maxOf(140.dp, maxWidth * 0.62f))
            }
            val extra = (maxWidth - preferred.fold(0.dp) { sum, width -> sum + width }).coerceAtLeast(0.dp) / columns
            preferred.map { it + extra }
        }
        Column(Modifier.horizontalScroll(rememberScrollState())) {
            rows.forEachIndexed { r, row ->
                val header = row.firstOrNull()?.isHeader == true
                Row(Modifier.background(if (header) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)) {
                    widths.forEachIndexed { c, width ->
                        val align = when (row.getOrNull(c)?.alignment) {
                            TableCell.Alignment.RIGHT -> TextAlign.End
                            TableCell.Alignment.CENTER -> TextAlign.Center
                            else -> TextAlign.Start
                        }
                        Text(content[r].getOrNull(c) ?: AnnotatedString(""), Modifier.width(width).padding(8.dp),
                            style = baseStyle, fontWeight = if (header) FontWeight.Bold else null, textAlign = align)
                    }
                }
                HorizontalDivider(Modifier.width(widths.fold(0.dp) { sum, width -> sum + width }))
            }
        }
    }
}
