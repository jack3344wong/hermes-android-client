package com.personalhub.hermesclient.ui.files

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * 端侧表格/Office 预览解析：csv/tsv、xlsx（多工作表）、docx、pptx。
 * 只使用 Android 自带的 ZipInputStream + XmlPullParser，不引入第三方库、不联网转换。
 * 旧版二进制格式（doc/xls/ppt）与加密 OOXML（OLE2 容器）不解析，由界面提示并回退下载。
 */

internal class TableData(
    val rows: List<List<String>>,
    val rowTruncated: Boolean,
    val colTruncated: Boolean,
    val fetchTruncated: Boolean
) {
    val columnCount: Int get() = rows.maxOfOrNull { it.size } ?: 0
}

internal class XlsxSheetRef(val name: String, val entry: String)

/** 保留原始字节：切换工作表时按需重新进入 zip 解析对应 sheet，避免一次性展开全部内容。 */
internal class XlsxWorkbook(val bytes: ByteArray, val sheets: List<XlsxSheetRef>)

internal sealed interface DocBlock {
    class Heading(val level: Int, val text: String) : DocBlock
    class Para(val text: String, val listMarker: String?, val indent: Int) : DocBlock
    class Table(val rows: List<List<String>>) : DocBlock
    object ImagePlaceholder : DocBlock
}

internal class SlidePage(val title: String, val body: List<String>)

internal class OfficeParseException(message: String) : IOException(message)

internal object OfficeFormats {
    const val MAX_SHEETS = 20
    const val MAX_ROWS = 500
    const val MAX_COLS = 60
    const val MAX_TABLE_ROWS = 1000
    const val MAX_TABLE_COLS = 50
    const val MAX_SLIDES = 200
    const val MAX_DOC_BLOCKS = 3000
    /** 解压总量上限（zip 炸弹防护）。 */
    private const val DECOMPRESS_BUDGET = 100L * 1024 * 1024

    fun isOle2(bytes: ByteArray): Boolean = bytes.size >= 4 &&
        bytes[0] == 0xD0.toByte() && bytes[1] == 0xCF.toByte() &&
        bytes[2] == 0x11.toByte() && bytes[3] == 0xE0.toByte()

    // ---------------------------------------------------------------- csv/tsv

    /** RFC4180 风格解析：引号字段、转义双引号、字段内换行；行数/列数超限截断。 */
    fun parseDelimited(text: String, delimiter: Char, fetchTruncated: Boolean): TableData {
        val rows = ArrayList<List<String>>()
        val row = ArrayList<String>()
        val field = StringBuilder()
        var inQuotes = false
        var colTruncated = false
        var rowTruncated = false
        var i = 0

        fun endField() {
            if (row.size < MAX_TABLE_COLS) row.add(field.toString()) else colTruncated = true
            field.setLength(0)
        }
        fun endRow() {
            endField()
            if (row.size > 1 || row.any { it.isNotBlank() }) {
                if (rows.size < MAX_TABLE_ROWS) rows.add(ArrayList(row)) else rowTruncated = true
            }
            row.clear()
        }

        while (i < text.length) {
            if (rowTruncated) break
            val c = text[i]
            when {
                inQuotes -> when (c) {
                    '"' -> if (i + 1 < text.length && text[i + 1] == '"') {
                        field.append('"'); i++
                    } else inQuotes = false
                    else -> field.append(c)
                }
                c == '"' -> inQuotes = true
                c == delimiter -> endField()
                c == '\r' -> Unit
                c == '\n' -> endRow()
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return TableData(rows, rowTruncated, colTruncated, fetchTruncated)
    }

    // ------------------------------------------------------------------ xlsx

    fun parseXlsxStructure(bytes: ByteArray): XlsxWorkbook {
        val entries = readZipEntries(bytes) {
            it == "xl/workbook.xml" || it == "xl/_rels/workbook.xml.rels"
        }
        val wb = entries["xl/workbook.xml"] ?: throw OfficeParseException("文件已损坏或缺少 workbook.xml")
        val rels = entries["xl/_rels/workbook.xml.rels"] ?: throw OfficeParseException("文件已损坏或缺少 workbook 关系表")
        val relMap = HashMap<String, String>()
        run {
            val p = newParser(rels)
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && p.name == "Relationship") {
                    val id = attrByLocal(p, "Id")
                    val target = attrByLocal(p, "Target")
                    if (id != null && target != null) relMap[id] = target
                }
                ev = p.next()
            }
        }
        val sheets = ArrayList<XlsxSheetRef>()
        run {
            val p = newParser(wb)
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && p.name == "sheet" && sheets.size < MAX_SHEETS) {
                    val name = attrByLocal(p, "name") ?: ""
                    val rid = relIdAttr(p)
                    val target = rid?.let { relMap[it] }
                    if (name.isNotBlank() && target != null) {
                        sheets.add(XlsxSheetRef(name, normalizeXlPath(target)))
                    }
                }
                ev = p.next()
            }
        }
        if (sheets.isEmpty()) throw OfficeParseException("工作簿中没有工作表")
        return XlsxWorkbook(bytes, sheets)
    }

    fun parseXlsxSheet(wb: XlsxWorkbook, sheetIndex: Int): TableData {
        val ref = wb.sheets.getOrElse(sheetIndex) { throw OfficeParseException("工作表不存在") }
        val entries = readZipEntries(wb.bytes) {
            it == ref.entry || it == "xl/sharedStrings.xml" || it == "xl/styles.xml"
        }
        val sheetData = entries[ref.entry] ?: throw OfficeParseException("文件已损坏或缺少工作表数据")
        val shared = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) } ?: emptyList()
        val dateStyles = entries["xl/styles.xml"]?.let { parseDateStyles(it) } ?: emptySet()

        val rows = ArrayList<List<String>>()
        var colTruncated = false
        var rowTruncated = false
        val p = newParser(sheetData)
        var ev = p.eventType
        outer@ while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG && p.name == "row") {
                if (rows.size >= MAX_ROWS) {
                    rowTruncated = true
                    break@outer
                }
                val (cells, trunc) = parseSheetRow(p, shared, dateStyles)
                if (trunc) colTruncated = true
                rows.add(cells)
            }
            ev = p.next()
        }
        return TableData(rows, rowTruncated, colTruncated, false)
    }

    /** 解析 <row>…</row>；调用时 parser 停在 row 的 START_TAG，返回时停在 row 的 END_TAG。 */
    private fun parseSheetRow(
        p: XmlPullParser,
        shared: List<String>,
        dateStyles: Set<Int>
    ): Pair<List<String>, Boolean> {
        val cells = ArrayList<String>()
        var colTrunc = false
        var type: String? = null
        var style = -1
        var col = -1
        var inV = false
        var inT = false
        val v = StringBuilder()
        val t = StringBuilder()
        while (true) {
            when (p.next()) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "c" -> {
                        type = attrByLocal(p, "t")
                        style = attrByLocal(p, "s")?.toIntOrNull() ?: -1
                        val r = attrByLocal(p, "r")
                        col = if (r != null) colFromRef(r) else cells.size
                        v.setLength(0); t.setLength(0)
                    }
                    "v" -> inV = true
                    "t" -> inT = true
                    // <f> 公式本体跳过，只取缓存值 <v>
                }
                XmlPullParser.TEXT -> {
                    if (inV) v.append(p.text)
                    if (inT) t.append(p.text)
                }
                XmlPullParser.END_TAG -> when (p.name) {
                    "v" -> inV = false
                    "t" -> inT = false
                    "c" -> {
                        val value = cellValue(type, v.toString(), t.toString(), style, shared, dateStyles)
                        if (col in 0 until MAX_COLS) {
                            while (cells.size < col) cells.add("")
                            if (cells.size == col) cells.add(value) else cells[col] = value
                        } else colTrunc = true
                    }
                    "row" -> return Pair(cells, colTrunc)
                }
                XmlPullParser.END_DOCUMENT -> return Pair(cells, colTrunc)
            }
        }
    }

    private fun cellValue(
        type: String?, v: String, inline: String, style: Int,
        shared: List<String>, dateStyles: Set<Int>
    ): String = when (type) {
        "s" -> shared.getOrNull(v.trim().toIntOrNull() ?: -1) ?: ""
        "inlineStr" -> inline
        "b" -> if (v.trim() == "1") "TRUE" else "FALSE"
        "e" -> v.trim().ifBlank { "#ERR" }
        "str" -> v
        else -> {
            val raw = v.trim()
            when {
                raw.isEmpty() -> inline
                style >= 0 && style in dateStyles -> excelDateTime(raw)
                else -> raw
            }
        }
    }

    /** Excel 序列号（1900 日期系统，纪元 1899-12-30）转日期/时间文本。 */
    private fun excelDateTime(raw: String): String {
        val serial = raw.toDoubleOrNull() ?: return raw
        if (serial < 0 || serial > 2958465.99999) return raw
        return try {
            val days = serial.toLong()
            val frac = serial - days
            val date = java.time.LocalDate.of(1899, 12, 30).plusDays(days)
            if (frac < 1.0 / 86400) date.toString()
            else {
                val secs = Math.round(frac * 86400).toInt()
                val hh = (secs / 3600).toString().padStart(2, '0')
                val mm = ((secs % 3600) / 60).toString().padStart(2, '0')
                "$date $hh:$mm"
            }
        } catch (e: Exception) {
            raw
        }
    }

    private fun parseSharedStrings(data: ByteArray): List<String> {
        val out = ArrayList<String>()
        val p = newParser(data)
        var ev = p.eventType
        var inSi = false
        var inT = false
        val sb = StringBuilder()
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "si" -> { inSi = true; sb.setLength(0) }
                    "t" -> if (inSi) inT = true
                }
                XmlPullParser.TEXT -> if (inT) sb.append(p.text)
                XmlPullParser.END_TAG -> when (p.name) {
                    "t" -> inT = false
                    "si" -> if (inSi) { inSi = false; out.add(sb.toString()) }
                }
            }
            ev = p.next()
        }
        return out
    }

    /** 返回「日期格式」的单元格样式索引集合（cellXfs 下标）。 */
    private fun parseDateStyles(data: ByteArray): Set<Int> {
        val customDateIds = HashSet<Int>()
        val cellXfs = ArrayList<Int>()
        val p = newParser(data)
        var ev = p.eventType
        var inCellXfs = false
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "numFmt" -> {
                        val id = attrByLocal(p, "numFmtId")?.toIntOrNull()
                        val code = attrByLocal(p, "formatCode").orEmpty()
                        if (id != null && isDateFormatCode(code)) customDateIds.add(id)
                    }
                    "cellXfs" -> inCellXfs = true
                    "xf" -> if (inCellXfs) cellXfs.add(attrByLocal(p, "numFmtId")?.toIntOrNull() ?: 0)
                }
                XmlPullParser.END_TAG -> if (p.name == "cellXfs") inCellXfs = false
            }
            ev = p.next()
        }
        val dateIds = ((14..22) + (45..47)).toSet() + customDateIds
        val out = HashSet<Int>()
        cellXfs.forEachIndexed { index, fmtId -> if (fmtId in dateIds) out.add(index) }
        return out
    }

    private fun isDateFormatCode(code: String): Boolean {
        val cleaned = code.replace(Regex("\"[^\"]*\""), "").replace(Regex("\\\\."), "")
        if (cleaned.contains("General", ignoreCase = true)) return false
        // [Red] 等颜色标记不是日期记号；排除后看是否含 y/m/d/h 时间记号。
        val noColor = cleaned.replace(Regex("\\[[^\\]]*\\]"), "")
        return noColor.any { it in "ymdhs" } && !noColor.contains('#') && !noColor.contains('0')
    }

    private fun colFromRef(ref: String): Int {
        var col = 0
        for (ch in ref) {
            when (ch) {
                in 'A'..'Z' -> col = col * 26 + (ch - 'A' + 1)
                in 'a'..'z' -> col = col * 26 + (ch - 'a' + 1)
                else -> return col - 1
            }
        }
        return col - 1
    }

    private fun normalizeXlPath(target: String): String {
        val t = target.removePrefix("/")
        return when {
            t.startsWith("xl/") -> t
            t.startsWith("../") -> t.removePrefix("../")
            else -> "xl/$t"
        }
    }

    // ------------------------------------------------------------------ docx

    fun parseDocx(bytes: ByteArray): List<DocBlock> {
        val entries = readZipEntries(bytes) { it == "word/document.xml" || it == "word/numbering.xml" }
        val doc = entries["word/document.xml"] ?: throw OfficeParseException("文件已损坏或缺少 document.xml")
        val numbering = entries["word/numbering.xml"]?.let { parseNumbering(it) } ?: emptyMap()
        val blocks = ArrayList<DocBlock>()
        val counters = HashMap<Pair<Int, Int>, Int>()
        val p = newParser(doc)
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT && blocks.size < MAX_DOC_BLOCKS) {
            if (ev == XmlPullParser.START_TAG) {
                when (p.name) {
                    "p" -> parseParagraph(p, numbering, counters)?.let { blocks.add(it) }
                    "tbl" -> blocks.add(parseDocTable(p))
                }
            }
            ev = p.next()
        }
        return blocks
    }

    /** 调用时 parser 停在 <w:p>，返回时停在 </w:p>。 */
    private fun parseParagraph(
        p: XmlPullParser,
        numbering: Map<Int, String>,
        counters: HashMap<Pair<Int, Int>, Int>
    ): DocBlock? {
        var style: String? = null
        var numId: Int? = null
        var ilvl = 0
        var hasDrawing = false
        val text = StringBuilder()
        while (true) {
            when (p.next()) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "pStyle" -> style = attrByLocal(p, "val")
                    "numId" -> numId = attrByLocal(p, "val")?.toIntOrNull()
                    "ilvl" -> ilvl = attrByLocal(p, "val")?.toIntOrNull() ?: 0
                    "t" -> captureText(p, "t", text)
                    "tab" -> text.append('\t')
                    "br" -> text.append('\n')
                    "drawing", "pict", "object" -> hasDrawing = true
                }
                XmlPullParser.END_TAG -> if (p.name == "p") {
                    val raw = text.toString()
                    val body = raw.trim()
                    val level = headingLevel(style)
                    return when {
                        level != null && body.isNotEmpty() -> DocBlock.Heading(level, body)
                        body.isEmpty() && hasDrawing -> DocBlock.ImagePlaceholder
                        body.isEmpty() -> null
                        else -> {
                            val withImage = if (hasDrawing) "$body [图片]" else body
                            val nid = numId?.takeIf { it > 0 }
                            val marker = nid?.let {
                                val key = nid to ilvl
                                val next = (counters[key] ?: 0) + 1
                                counters[key] = next
                                if (numbering[nid] == "decimal") "$next." else "•"
                            }
                            DocBlock.Para(if (marker != null) withImage else raw.replace("\n", " ").trim().let { if (hasDrawing) it else raw.trimEnd() }, marker, ilvl)
                        }
                    }
                }
                XmlPullParser.END_DOCUMENT -> return null
            }
        }
    }

    private fun headingLevel(style: String?): Int? {
        if (style == null) return null
        Regex("(?i)^heading\\s*([1-9])$").find(style)?.let { return it.groupValues[1].toInt() }
        Regex("^标题\\s*([1-9])$").find(style)?.let { return it.groupValues[1].toInt() }
        Regex("^([1-9])$").find(style)?.let { return it.groupValues[1].toInt() }
        if (style.equals("Title", ignoreCase = true)) return 1
        return null
    }

    /** 调用时 parser 停在 <w:tbl>，返回时停在 </w:tbl>。 */
    private fun parseDocTable(p: XmlPullParser): DocBlock.Table {
        val rows = ArrayList<List<String>>()
        var row: ArrayList<String>? = null
        var cell: StringBuilder? = null
        while (true) {
            when (p.next()) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "tr" -> row = ArrayList()
                    "tc" -> cell = StringBuilder()
                    "t" -> cell?.let { captureText(p, "t", it) }
                    "tab" -> cell?.append('\t')
                    "br" -> cell?.append(' ')
                }
                XmlPullParser.END_TAG -> when (p.name) {
                    "tc" -> {
                        val c = cell
                        if (c != null) {
                            val r = row
                            if (r != null && r.size < MAX_TABLE_COLS) r.add(c.toString().trim())
                            cell = null
                        }
                    }
                    "tr" -> {
                        row?.let { if (rows.size < MAX_TABLE_ROWS) rows.add(it) }
                        row = null
                    }
                    "tbl" -> return DocBlock.Table(rows)
                }
                XmlPullParser.END_DOCUMENT -> return DocBlock.Table(rows)
            }
        }
    }

    /** numbering.xml：numId → "bullet" | "decimal"（取 abstractNum 首层格式）。 */
    private fun parseNumbering(data: ByteArray): Map<Int, String> {
        val abstractFmt = HashMap<Int, String>()
        val numToAbstract = HashMap<Int, Int>()
        val p = newParser(data)
        var ev = p.eventType
        var currentAbstract: Int? = null
        var currentNum: Int? = null
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "abstractNum" -> currentAbstract = attrByLocal(p, "abstractNumId")?.toIntOrNull()
                    "num" -> currentNum = attrByLocal(p, "numId")?.toIntOrNull()
                    "abstractNumId" -> currentNum?.let { n ->
                        attrByLocal(p, "val")?.toIntOrNull()?.let { numToAbstract[n] = it }
                    }
                    "numFmt" -> currentAbstract?.let { abs ->
                        if (!abstractFmt.containsKey(abs)) {
                            abstractFmt[abs] = attrByLocal(p, "val") ?: "bullet"
                        }
                    }
                }
                XmlPullParser.END_TAG -> when (p.name) {
                    "abstractNum" -> currentAbstract = null
                    "num" -> currentNum = null
                }
            }
            ev = p.next()
        }
        val out = HashMap<Int, String>()
        for ((numId, absId) in numToAbstract) {
            val fmt = abstractFmt[absId] ?: "bullet"
            out[numId] = if (fmt == "decimal" || fmt.startsWith("decimal")) "decimal" else "bullet"
        }
        return out
    }

    // ------------------------------------------------------------------ pptx

    fun parsePptx(bytes: ByteArray): List<SlidePage> {
        val entries = readZipEntries(bytes) {
            it == "ppt/presentation.xml" || it == "ppt/_rels/presentation.xml.rels" ||
                (it.startsWith("ppt/slides/slide") && it.endsWith(".xml"))
        }
        val pres = entries["ppt/presentation.xml"] ?: throw OfficeParseException("文件已损坏或缺少 presentation.xml")
        val rels = entries["ppt/_rels/presentation.xml.rels"] ?: throw OfficeParseException("文件已损坏或缺少演示文稿关系表")
        val relMap = HashMap<String, String>()
        run {
            val p = newParser(rels)
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && p.name == "Relationship") {
                    val id = attrByLocal(p, "Id")
                    val target = attrByLocal(p, "Target")
                    if (id != null && target != null) relMap[id] = target
                }
                ev = p.next()
            }
        }
        val targets = ArrayList<String>()
        run {
            val p = newParser(pres)
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && p.name == "sldId" && targets.size < MAX_SLIDES) {
                    relIdAttr(p)?.let { rid ->
                        relMap[rid]?.let { t ->
                            targets.add(
                                when {
                                    t.startsWith("/") -> t.removePrefix("/")
                                    t.startsWith("slides/") -> "ppt/$t"
                                    t.startsWith("../") -> t.removePrefix("../")
                                    t.startsWith("ppt/") -> t
                                    else -> "ppt/$t"
                                }
                            )
                        }
                    }
                }
                ev = p.next()
            }
        }
        if (targets.isEmpty()) throw OfficeParseException("演示文稿中没有幻灯片")
        return targets.mapNotNull { entries[it]?.let(::parseSlide) }
    }

    private fun parseSlide(data: ByteArray): SlidePage {
        var title = ""
        val body = ArrayList<String>()
        var inSp = false
        var phType: String? = null
        val shapeLines = ArrayList<String>()
        var lineBuf: StringBuilder? = null
        val p = newParser(data)
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "sp" -> { inSp = true; phType = null; shapeLines.clear() }
                    "ph" -> if (inSp) phType = attrByLocal(p, "type")
                    "p" -> if (inSp) lineBuf = StringBuilder()
                    "t" -> lineBuf?.let { captureText(p, "t", it) }
                    "br" -> lineBuf?.append(' ')
                }
                XmlPullParser.END_TAG -> when (p.name) {
                    "p" -> {
                        lineBuf?.let { if (it.isNotBlank()) shapeLines.add(it.toString().trim()) }
                        lineBuf = null
                    }
                    "sp" -> {
                        if (inSp && shapeLines.isNotEmpty()) {
                            if (phType == "title" || phType == "ctrTitle") {
                                if (title.isBlank()) title = shapeLines.joinToString(" ")
                                else body.addAll(shapeLines)
                            } else body.addAll(shapeLines)
                        }
                        inSp = false
                    }
                }
            }
            ev = p.next()
        }
        return SlidePage(title, body)
    }

    // ---------------------------------------------------------------- 工具

    private fun relIdAttr(p: XmlPullParser): String? {
        for (i in 0 until p.attributeCount) {
            if (p.getAttributeName(i) == "id" &&
                p.getAttributeNamespace(i)?.contains("relationships") == true
            ) return p.getAttributeValue(i)
        }
        return null
    }

    /** 读取 <tag>…</tag> 之间的文本（含富文本 run），parser 停在 END_TAG。 */
    private fun captureText(p: XmlPullParser, tag: String, out: StringBuilder) {
        while (true) {
            when (p.next()) {
                XmlPullParser.TEXT -> out.append(p.text)
                XmlPullParser.END_TAG -> if (p.name == tag) return
                XmlPullParser.END_DOCUMENT -> return
            }
        }
    }

    private fun newParser(data: ByteArray): XmlPullParser =
        Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(ByteArrayInputStream(data), null)
        }

    private fun attrByLocal(p: XmlPullParser, local: String): String? {
        for (i in 0 until p.attributeCount) {
            if (p.getAttributeName(i) == local) return p.getAttributeValue(i)
        }
        return null
    }

    /** 单次顺序扫描 zip，收集全部命中的条目；带解压总量上限。 */
    private fun readZipEntries(bytes: ByteArray, wanted: (String) -> Boolean): Map<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        var total = 0L
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zin ->
                val buffer = ByteArray(32 * 1024)
                while (true) {
                    val entry = zin.nextEntry ?: break
                    val name = entry.name
                    if (entry.isDirectory || !wanted(name)) continue
                    val bos = ByteArrayOutputStream()
                    while (true) {
                        val n = zin.read(buffer)
                        if (n == -1) break
                        bos.write(buffer, 0, n)
                        total += n
                        if (total > DECOMPRESS_BUDGET) {
                            throw OfficeParseException("文件解压后过大，无法安全预览，请下载后查看")
                        }
                    }
                    out[name] = bos.toByteArray()
                }
            }
        } catch (e: OfficeParseException) {
            throw e
        } catch (e: IOException) {
            throw OfficeParseException("文件已损坏或不是有效的 ZIP/OOXML 容器")
        } catch (e: IllegalArgumentException) {
            throw OfficeParseException("文件已损坏或不是有效的 ZIP/OOXML 容器")
        }
        return out
    }
}
