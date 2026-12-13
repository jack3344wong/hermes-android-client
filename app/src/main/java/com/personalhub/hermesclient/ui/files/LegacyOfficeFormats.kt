package com.personalhub.hermesclient.ui.files

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.time.LocalDate

/**
 * 旧版二进制 Office（Office 97-2003）端侧轻量解析：
 * - OLE2 Compound Binary 容器（FAT / DIFAT / MiniFAT / 目录）
 * - .xls：BIFF8 Workbook/Book 流（BOUNDSHEET、SST+CONTINUE、LABELSST、NUMBER、RK/MULRK、
 *   FORMULA 缓存值、BOOLERR、LABEL、日期 XF/FORMAT 识别、DATE1904、CODEPAGE），
 *   并兼容政务老系统常见的伪 .xls（HTML 表格 / SpreadsheetML 2003 XML）
 * - .doc：WordDocument FIB + 1Table/0Table 的 CLX/PlcPcd Piece Table，还原中文/ASCII 文本
 * - .ppt：PowerPoint Document 记录流，按 SlideContainer 分页提取 TextChars/TextBytesAtom
 * 加密（FILEPASS / fEncrypted / CurrentUser 加密令牌 / EncryptedPackage）与损坏文件给出明确提示。
 * 不引入 Apache POI 等第三方库。
 */

// ------------------------------------------------------------ OLE2 容器

internal class Ole2Entry(val name: String, val type: Int, val startSector: Int, val size: Long)

internal class Ole2File private constructor(
    private val data: ByteArray,
    private val sectorShift: Int,
    private val miniSectorShift: Int,
    private val miniCutoff: Long,
    private val fat: IntArray,
    private val miniFat: IntArray,
    private val entries: List<Ole2Entry>,
    private val miniStream: ByteArray
) {
    fun streamNames(): List<String> = entries.filter { it.type == 2 }.map { it.name }

    fun readStream(name: String): ByteArray? {
        val e = entries.firstOrNull { it.type == 2 && it.name.equals(name, ignoreCase = true) } ?: return null
        if (e.size <= 0 || e.startSector < 0) return ByteArray(0)
        return if (e.size < miniCutoff && miniStream.isNotEmpty()) {
            readChain(e.startSector, e.size.toInt(), mini = true)
        } else {
            readChain(e.startSector, e.size.toInt(), mini = false)
        }
    }

    private fun readChain(start: Int, size: Int, mini: Boolean): ByteArray {
        val sectorSize = if (mini) 1 shl miniSectorShift else 1 shl sectorShift
        val source = if (mini) miniStream else data
        val out = ByteArrayOutputStream(size.coerceAtLeast(0))
        val buffer = ByteArray(sectorSize)
        var sector = start
        var remaining = size.toLong()
        var guard = 0
        while (sector >= 0 && remaining > 0 && guard++ < 4_000_000) {
            val base = if (mini) sector.toLong() * sectorSize else (sector.toLong() + 1) * sectorSize
            if (base < 0 || base >= source.size.toLong()) break
            val at = base.toInt()
            val n = minOf(sectorSize.toLong(), source.size - at.toLong(), remaining).toInt()
            if (n <= 0) break
            System.arraycopy(source, at, buffer, 0, n)
            out.write(buffer, 0, n)
            remaining -= n
            val table = if (mini) miniFat else fat
            sector = if (sector < table.size) table[sector] else -2
        }
        return out.toByteArray()
    }

    companion object {
        fun isSignature(bytes: ByteArray): Boolean = bytes.size >= 512 &&
            bytes[0] == 0xD0.toByte() && bytes[1] == 0xCF.toByte() &&
            bytes[2] == 0x11.toByte() && bytes[3] == 0xE0.toByte() &&
            bytes[4] == 0xA1.toByte() && bytes[5] == 0xB1.toByte() &&
            bytes[6] == 0x1A.toByte() && bytes[7] == 0xE1.toByte()

        /** 解析失败（签名不符或结构损坏）返回 null，由调用方转换为「文件已损坏」提示。 */
        fun parse(bytes: ByteArray): Ole2File? {
            if (!isSignature(bytes)) return null
            return runCatching { parseInner(bytes) }.getOrNull()
        }

        private fun collectChain(data: ByteArray, fat: IntArray, start: Int, sectorSize: Int, maxBytes: Long): ByteArray {
            val out = ByteArrayOutputStream()
            var sector = start
            var guard = 0
            var total = 0L
            while (sector >= 0 && sector < fat.size && guard++ < 4_000_000 && total < maxBytes) {
                val at = (sector.toLong() + 1) * sectorSize
                if (at + sectorSize > data.size) break
                out.write(data, at.toInt(), sectorSize)
                total += sectorSize
                sector = fat[sector]
            }
            return out.toByteArray()
        }

        private fun parseInner(bytes: ByteArray): Ole2File? {
            val sectorShift = oleU16(bytes, 0x1E)
            val miniSectorShift = oleU16(bytes, 0x20)
            if (sectorShift != 9 && sectorShift != 12) return null
            if (miniSectorShift != 6) return null
            val sectorSize = 1 shl sectorShift
            if (bytes.size < sectorSize * 2) return null
            val numFatSectors = oleU32(bytes, 0x2C).toInt()
            val firstDirSector = oleU32(bytes, 0x30).toInt()
            val miniCutoff = oleU32(bytes, 0x38)
            val firstMiniFatSector = oleU32(bytes, 0x3C).toInt()
            val numMiniFatSectors = oleU32(bytes, 0x40).toInt()
            val firstDifatSector = oleU32(bytes, 0x44).toInt()
            val numDifatSectors = oleU32(bytes, 0x48).toInt()
            if (numFatSectors <= 0 || numFatSectors > 1_000_000 || firstDirSector < 0) return null

            // DIFAT：头部 109 项 + DIFAT 扇区链
            val fatSectors = ArrayList<Int>()
            for (i in 0 until 109) {
                val v = oleU32(bytes, 0x4C + i * 4).toInt()
                if (v >= 0) fatSectors.add(v)
            }
            val difatPerSector = sectorSize / 4 - 1
            var ds = firstDifatSector
            var guard = 0
            while (ds >= 0 && guard++ <= numDifatSectors + 16) {
                val base = (ds.toLong() + 1) * sectorSize
                if (base + sectorSize > bytes.size) break
                for (i in 0 until difatPerSector) {
                    val v = oleU32(bytes, (base + i * 4).toInt()).toInt()
                    if (v >= 0) fatSectors.add(v)
                }
                ds = oleU32(bytes, (base + difatPerSector * 4).toInt()).toInt()
            }
            if (fatSectors.isEmpty()) return null

            // FAT
            val perSector = sectorSize / 4
            val fat = IntArray(fatSectors.size * perSector)
            fatSectors.forEachIndexed { idx, fs ->
                val base = (fs.toLong() + 1) * sectorSize
                if (base + sectorSize <= bytes.size) {
                    for (i in 0 until perSector) fat[idx * perSector + i] = oleU32(bytes, (base + i * 4).toInt()).toInt()
                }
            }

            // 目录
            val dirBytes = collectChain(bytes, fat, firstDirSector, sectorSize, 8L * 1024 * 1024)
            val entries = ArrayList<Ole2Entry>()
            var root: Ole2Entry? = null
            var i = 0
            while (i + 128 <= dirBytes.size) {
                val nameLen = oleU16(dirBytes, i + 0x40)
                val type = dirBytes[i + 0x42].toInt() and 0xFF
                if (type in 1..5 && nameLen in 2..64) {
                    val name = String(dirBytes, i, (nameLen - 2).coerceAtMost(64), Charsets.UTF_16LE)
                        .trimEnd('\u0000')
                    val start = oleU32(dirBytes, i + 0x74).toInt()
                    val size = oleU32(dirBytes, i + 0x78) // v3 为 32 位有效，v4 高 32 位通常为 0
                    val entry = Ole2Entry(name, type, start, size)
                    entries.add(entry)
                    if (type == 5 && root == null) root = entry
                }
                i += 128
            }
            val rootEntry = root ?: return null

            // MiniFAT 与 mini stream 容器
            val miniFat: IntArray
            if (firstMiniFatSector >= 0 && numMiniFatSectors in 1..1_000_000) {
                val mfBytes = collectChain(bytes, fat, firstMiniFatSector, sectorSize, 8L * 1024 * 1024)
                miniFat = IntArray(mfBytes.size / 4) { oleU32(mfBytes, it * 4).toInt() }
            } else miniFat = IntArray(0)
            val miniStream = if (rootEntry.startSector >= 0 && rootEntry.size > 0) {
                collectChain(bytes, fat, rootEntry.startSector, sectorSize, 256L * 1024 * 1024)
            } else ByteArray(0)

            return Ole2File(bytes, sectorShift, miniSectorShift, miniCutoff, fat, miniFat, entries, miniStream)
        }
    }
}

private fun oleU16(b: ByteArray, off: Int): Int =
    (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8)

private fun oleU32(b: ByteArray, off: Int): Long =
    (b[off].toLong() and 0xFF) or ((b[off + 1].toLong() and 0xFF) shl 8) or
        ((b[off + 2].toLong() and 0xFF) shl 16) or ((b[off + 3].toLong() and 0xFF) shl 24)

// ------------------------------------------------------------ 公共工具

private fun legacyCharset(codepage: Int): Charset = runCatching {
    Charset.forName(
        when (codepage) {
            936 -> "GBK"
            950 -> "Big5"
            932 -> "Shift_JIS"
            949 -> "x-windows-949"
            1251 -> "windows-1251"
            65001 -> "UTF-8"
            else -> "windows-1252"
        }
    )
}.getOrDefault(Charset.forName("windows-1252"))

private fun legacyNumber(v: Double): String =
    if (v == Math.floor(v) && !v.isInfinite() && Math.abs(v) < 1e15) v.toLong().toString() else v.toString()

private fun legacyDate(serial: Double, date1904: Boolean): String {
    if (serial < 0 || serial > 2958465.99999) return legacyNumber(serial)
    return runCatching {
        val days = serial.toLong()
        val frac = serial - days
        val epoch = if (date1904) LocalDate.of(1904, 1, 1) else LocalDate.of(1899, 12, 30)
        val date = epoch.plusDays(days)
        if (frac < 1.0 / 86400) date.toString()
        else {
            val secs = Math.round(frac * 86400).toInt()
            val hh = (secs / 3600).toString().padStart(2, '0')
            val mm = ((secs % 3600) / 60).toString().padStart(2, '0')
            "$date $hh:$mm"
        }
    }.getOrDefault(legacyNumber(serial))
}

private fun isLegacyDateFormat(code: String): Boolean {
    val cleaned = code.replace(Regex("\"[^\"]*\""), "").replace(Regex("\\\\."), "")
    if (cleaned.contains("General", ignoreCase = true)) return false
    val noColor = cleaned.replace(Regex("\\[[^\\]]*\\]"), "")
    return noColor.any { it in "ymdhs" } && !noColor.contains('#') && !noColor.contains('0')
}

private val XLS_ERROR_CODES = mapOf(
    0x00 to "#NULL!", 0x07 to "#DIV/0!", 0x0F to "#VALUE!", 0x17 to "#REF!",
    0x1D to "#NAME?", 0x24 to "#NUM!", 0x2A to "#N/A"
)

/** 过滤控制字符（保留制表/换行），防止 NUL 等进入 UI 文本与无障碍树。 */
private fun sanitizeLegacyText(s: String): String =
    if (s.any { it < ' ' && it != '\t' && it != '\n' }) {
        s.filter { it == '\t' || it == '\n' || it >= ' ' }
    } else s

// ------------------------------------------------------------ .xls (BIFF)

internal object LegacyOfficeFormats {

    private const val ENCRYPTED_MSG = "文件已加密（旧版 Office 密码保护），暂不支持应用内预览，请下载后查看"
    private const val MAX_SST = 200_000
    private const val MAX_DOC_TEXT = 2_000_000

    /** .xls 入口：OLE2 走 BIFF 解析；纯文本走伪 xls（HTML 表格 / SpreadsheetML）。 */
    fun parseXlsAuto(bytes: ByteArray): List<Pair<String, TableData>> {
        if (Ole2File.isSignature(bytes)) return parseXls(bytes)
        val head = String(bytes, 0, minOf(bytes.size, 4096), Charsets.UTF_8)
        val trimmed = head.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        if (trimmed.startsWith("<")) {
            val text = decodeText(bytes).removePrefix("\uFEFF")
            val tl = text.lowercase()
            return when {
                tl.contains("urn:schemas-microsoft-com:office:spreadsheet") ||
                    (tl.contains("<workbook") && tl.contains("worksheet")) -> parseSpreadsheetMl(bytes)
                tl.contains("<table") || tl.contains("<html") -> parseHtmlTables(text)
                else -> throw OfficeParseException("文件已损坏或不是有效的旧版 .xls 文件")
            }
        }
        throw OfficeParseException("文件已损坏或不是有效的旧版 .xls 文件")
    }

    fun parseXls(bytes: ByteArray): List<Pair<String, TableData>> {
        val ole = Ole2File.parse(bytes) ?: throw OfficeParseException("文件已损坏或不是有效的旧版 .xls 文件")
        if (ole.streamNames().any { it.equals("EncryptedPackage", ignoreCase = true) || it.equals("EncryptionInfo", ignoreCase = true) }) {
            throw OfficeParseException(ENCRYPTED_MSG)
        }
        val wb = ole.readStream("Workbook") ?: ole.readStream("Book")
            ?: throw OfficeParseException("文件已损坏或缺少 Workbook 流")
        return parseBiff(wb)
    }

    // ---- BIFF 全局记录扫描

    private class BiffGlobals(
        var biff8: Boolean = true,
        var codepage: Int = 1252,
        var date1904: Boolean = false,
        val formats: HashMap<Int, String> = HashMap(),
        val xfFormats: ArrayList<Int> = ArrayList(),
        val sheets: ArrayList<Pair<String, Int>> = ArrayList(),
        var sst: List<String> = emptyList()
    )

    private fun parseBiff(data: ByteArray): List<Pair<String, TableData>> {
        val g = BiffGlobals()
        var p = 0
        while (p + 4 <= data.size) {
            val type = oleU16(data, p)
            val len = oleU16(data, p + 2)
            val body = p + 4
            if (body + len > data.size) break
            when (type) {
                0x0809 -> { // BOF
                    val vers = if (len >= 2) oleU16(data, body) else 0x0600
                    g.biff8 = vers >= 0x0600 || len >= 16
                }
                0x0042 -> if (len >= 2) g.codepage = oleU16(data, body) // CODEPAGE
                0x0022 -> if (len >= 2) g.date1904 = oleU16(data, body) != 0 // DATE1904
                0x002F -> throw OfficeParseException(ENCRYPTED_MSG) // FILEPASS
                0x041E -> if (len >= 4) { // FORMAT（BIFF8 为 XLUnicodeRichExtendedString）
                    val ifmt = oleU16(data, body)
                    g.formats[ifmt] = readBiffStringAt(data, body + 2, g).first
                }
                0x00E0 -> if (len >= 4) g.xfFormats.add(oleU16(data, body + 2)) // XF
                0x0085 -> if (len >= 8) { // BOUNDSHEET
                    val pos = oleU32(data, body).toInt()
                    val (name, _) = readBiffShortString(data, body + 6, g)
                    if (name.isNotBlank() && pos in 0 until data.size) g.sheets.add(name to pos)
                }
                0x00FC -> g.sst = parseSst(data, body, len, g) // SST（含后续 CONTINUE）
                0x000A -> { // EOF：全局区结束
                    p = body + len
                    break
                }
            }
            p = body + len
        }
        if (g.sheets.isEmpty()) throw OfficeParseException("工作簿中没有工作表")

        val dateStyles = buildDateStyles(g)
        val out = ArrayList<Pair<String, TableData>>()
        g.sheets.take(OfficeFormats.MAX_SHEETS).forEach { (name, pos) ->
            out.add(name to parseBiffSheet(data, pos, g, dateStyles))
        }
        return out
    }

    private fun buildDateStyles(g: BiffGlobals): Set<Int> {
        val builtin = ((14..22) + (45..47)).toSet()
        val custom = g.formats.filterValues { isLegacyDateFormat(it) }.keys
        val dateIds = builtin + custom
        val out = HashSet<Int>()
        g.xfFormats.forEachIndexed { idx, ifmt -> if (ifmt in dateIds) out.add(idx) }
        return out
    }

    // ---- BIFF 字符串（BIFF8 含富文本/注音与 CONTINUE 跨界；BIFF5 为 1 字节长度 + 代码页 8-bit）

    private fun readBiffStringAt(data: ByteArray, pos: Int, g: BiffGlobals): Pair<String, Int> {
        return if (g.biff8) {
            if (pos + 3 > data.size) return "" to 0
            val cch = oleU16(data, pos)
            val grbit = data[pos + 2].toInt() and 0xFF
            var header = 3
            var cRun = 0
            var cbExt = 0
            if (grbit and 0x08 != 0) { cRun = oleU16(data, pos + header); header += 2 }
            if (grbit and 0x04 != 0) { cbExt = oleU32(data, pos + header).toInt(); header += 4 }
            val high = grbit and 0x01 != 0
            val unit = if (high) 2 else 1
            val avail = (data.size - pos - header) / unit
            val take = minOf(cch, avail)
            val sb = StringBuilder(take)
            if (high) {
                for (i in 0 until take) sb.append(oleU16(data, pos + header + i * 2).toChar())
            } else {
                val cs = legacyCharset(g.codepage)
                sb.append(String(data, pos + header, take, cs))
            }
            sanitizeLegacyText(sb.toString()) to (header + take * unit + cRun * 4 + cbExt)
        } else {
            if (pos + 1 > data.size) return "" to 0
            val cch = data[pos].toInt() and 0xFF
            val take = minOf(cch, data.size - pos - 1)
            sanitizeLegacyText(String(data, pos + 1, take, legacyCharset(g.codepage))) to (1 + take)
        }
    }

    /** BIFF8 BOUNDSHEET/FORMAT 的短字符串（XLUnicodeString：cch 为 1 字节 + grbit 1 字节）。 */
    private fun readBiffShortString(data: ByteArray, pos: Int, g: BiffGlobals): Pair<String, Int> {
        if (!g.biff8) return readBiffStringAt(data, pos, g)
        if (pos + 2 > data.size) return "" to 0
        val cch = data[pos].toInt() and 0xFF
        val grbit = data[pos + 1].toInt() and 0xFF
        val high = grbit and 0x01 != 0
        val unit = if (high) 2 else 1
        val take = minOf(cch, (data.size - pos - 2) / unit)
        val sb = StringBuilder(take)
        if (high) {
            for (i in 0 until take) sb.append(oleU16(data, pos + 2 + i * 2).toChar())
        } else {
            sb.append(String(data, pos + 2, take, legacyCharset(g.codepage)))
        }
        return sanitizeLegacyText(sb.toString()) to (2 + take * unit)
    }

    /** SST + CONTINUE 跨段字符串解析（BIFF8 在续段首字节重发压缩标志）。 */
    private fun parseSst(data: ByteArray, body: Int, len: Int, g: BiffGlobals): List<String> {
        if (len < 8) return emptyList()
        val unique = oleU32(data, body + 4).toInt().coerceIn(0, MAX_SST)
        val segs = ArrayList<IntArray>()
        segs.add(intArrayOf(body + 8, body + len))
        var p = body + len
        while (p + 4 <= data.size && segs.size < 100_000) {
            val t = oleU16(data, p)
            val l = oleU16(data, p + 2)
            if (t != 0x003C || p + 4 + l > data.size) break
            segs.add(intArrayOf(p + 4, p + 4 + l))
            p += 4 + l
        }
        return try {
            if (g.biff8) parseSst8(data, segs, unique) else parseSst5(data, segs, unique, g.codepage)
        } catch (e: OfficeParseException) {
            throw e
        } catch (e: Exception) {
            throw OfficeParseException("文件已损坏（SST 字符串表异常）")
        }
    }

    private class SegCursor(val data: ByteArray, val segs: List<IntArray>) {
        var si = 0
        var off = segs[0][0]
        fun available(): Int = if (si < segs.size) segs[si][1] - off else 0
        /** 段耗尽时前进到下一段起点（不读任何字节）；无段可进返回 false。 */
        fun nextSegmentIfNeeded(): Boolean {
            while (si < segs.size && off >= segs[si][1]) {
                si++
                if (si < segs.size) off = segs[si][0]
            }
            return si < segs.size
        }
        /** 字符数据跨段时：进入下一段并消费续段首字节（BIFF8 重发的压缩标志）；无需换段返回 null。 */
        fun nextSegmentFlag(): Int? {
            if (si < segs.size && off < segs[si][1]) return null
            if (!nextSegmentIfNeeded()) throw OfficeParseException("文件已损坏（SST 数据不完整）")
            return data[off++].toInt() and 0xFF
        }
        fun byte(): Int {
            if (!nextSegmentIfNeeded()) throw OfficeParseException("文件已损坏（SST 数据不完整）")
            return data[off++].toInt() and 0xFF
        }
        fun u16(): Int {
            val a = byte(); val b = byte()
            return a or (b shl 8)
        }
        fun u32(): Long {
            val a = byte().toLong(); val b = byte().toLong(); val c = byte().toLong(); val d = byte().toLong()
            return a or (b shl 8) or (c shl 16) or (d shl 24)
        }
        /** 原始前进（富文本/注音跳过用），跨段不读标志字节。 */
        fun skipRaw(n0: Int) {
            var n = n0
            while (n > 0) {
                if (!nextSegmentIfNeeded()) throw OfficeParseException("文件已损坏（SST 数据不完整）")
                val take = minOf(n, segs[si][1] - off)
                off += take
                n -= take
            }
        }
        fun done(): Boolean = !nextSegmentIfNeeded()
    }

    private fun parseSst8(data: ByteArray, segs: List<IntArray>, unique: Int): List<String> {
        val out = ArrayList<String>(minOf(unique, 4096))
        val cur = SegCursor(data, segs)
        for (n in 0 until unique) {
            if (cur.done()) break
            val cch = cur.u16()
            val grbit = cur.byte()
            var cRun = 0
            var cbExt = 0
            if (grbit and 0x08 != 0) cRun = cur.u16()
            if (grbit and 0x04 != 0) cbExt = cur.u32().toInt()
            var high = grbit and 0x01 != 0
            val sb = StringBuilder(cch.coerceAtMost(32768))
            var left = cch
            while (left > 0) {
                cur.nextSegmentFlag()?.let { high = it and 0x01 != 0 }
                val unit = if (high) 2 else 1
                var take = minOf(cur.available() / unit, left)
                if (take <= 0) {
                    if (cur.done()) break
                    // 段尾剩余不足一个字符：耗尽本段，下一轮读取续段标志字节
                    cur.skipRaw(cur.available())
                    continue
                }
                if (high) {
                    for (i in 0 until take) sb.append(oleU16(data, cur.off + i * 2).toChar())
                    cur.off += take * 2
                } else {
                    for (i in 0 until take) sb.append((data[cur.off + i].toInt() and 0xFF).toChar())
                    cur.off += take
                }
                left -= take
            }
            if (cRun > 0) cur.skipRaw(cRun * 4)
            if (cbExt > 0) cur.skipRaw(cbExt)
            out.add(sanitizeLegacyText(sb.toString()))
        }
        return out
    }

    private fun parseSst5(data: ByteArray, segs: List<IntArray>, unique: Int, codepage: Int): List<String> {
        val out = ArrayList<String>(minOf(unique, 4096))
        val cur = SegCursor(data, segs)
        val cs = legacyCharset(codepage)
        for (n in 0 until unique) {
            if (cur.done()) break
            val cch = cur.byte()
            val sb = StringBuilder(cch)
            var left = cch
            while (left > 0) {
                if (!cur.nextSegmentIfNeeded()) break
                val take = minOf(cur.available(), left)
                if (take <= 0) break
                sb.append(String(data, cur.off, take, cs))
                cur.off += take
                left -= take
            }
            out.add(sanitizeLegacyText(sb.toString()))
        }
        return out
    }

    // ---- 工作表子流

    private fun parseBiffSheet(
        data: ByteArray, pos: Int, g: BiffGlobals, dateStyles: Set<Int>
    ): TableData {
        val cells = HashMap<Int, HashMap<Int, String>>()
        var maxCol = -1
        var maxRow = -1
        var colTruncated = false
        var rowTruncated = false
        var pendingFormula: Pair<Int, Int>? = null

        fun setCell(r: Int, c: Int, value: String) {
            if (r >= OfficeFormats.MAX_ROWS) { rowTruncated = true; return }
            if (c >= OfficeFormats.MAX_COLS) { colTruncated = true; return }
            if (value.isEmpty()) return
            cells.getOrPut(r) { HashMap() }[c] = value
            if (r > maxRow) maxRow = r
            if (c > maxCol) maxCol = c
        }

        fun xfDate(xf: Int): Boolean = xf in dateStyles

        fun numberCell(r: Int, c: Int, xf: Int, v: Double) {
            setCell(r, c, if (xfDate(xf)) legacyDate(v, g.date1904) else legacyNumber(v))
        }

        fun decodeRk(rk: Int): Double {
            val fx100 = rk and 0x01 != 0
            val fInt = rk and 0x02 != 0
            var v = if (fInt) {
                (rk shr 2).toDouble()
            } else {
                val bits = (rk.toLong() and 0xFFFFFFFCL) shl 32
                java.lang.Double.longBitsToDouble(bits)
            }
            if (fx100) v /= 100.0
            return v
        }

        var p = pos
        while (p + 4 <= data.size) {
            val type = oleU16(data, p)
            val len = oleU16(data, p + 2)
            val body = p + 4
            if (body + len > data.size) break
            when (type) {
                0x000A -> { p = body + len; break } // EOF
                0x002F -> throw OfficeParseException(ENCRYPTED_MSG)
                0x00FD -> if (len >= 10) { // LABELSST
                    val r = oleU16(data, body); val c = oleU16(data, body + 2)
                    val isst = oleU32(data, body + 6).toInt()
                    setCell(r, c, g.sst.getOrElse(isst) { "" })
                }
                0x0203 -> if (len >= 14) { // NUMBER
                    val r = oleU16(data, body); val c = oleU16(data, body + 2); val xf = oleU16(data, body + 4)
                    // 小端 8 字节 IEEE754：低 4 字节在前
                    val bits = oleU32(data, body + 6) or (oleU32(data, body + 10) shl 32)
                    numberCell(r, c, xf, java.lang.Double.longBitsToDouble(bits))
                }
                0x027E -> if (len >= 10) { // RK
                    val r = oleU16(data, body); val c = oleU16(data, body + 2); val xf = oleU16(data, body + 4)
                    numberCell(r, c, xf, decodeRk(oleU32(data, body + 6).toInt()))
                }
                0x00BD -> if (len >= 10) { // MULRK
                    val r = oleU16(data, body)
                    var c = oleU16(data, body + 2)
                    var q = body + 4
                    while (q + 6 <= body + len - 2) {
                        val xf = oleU16(data, q)
                        numberCell(r, c, xf, decodeRk(oleU32(data, q + 2).toInt()))
                        c++; q += 6
                    }
                }
                0x0205 -> if (len >= 8) { // BOOLERR
                    val r = oleU16(data, body); val c = oleU16(data, body + 2)
                    val v = data[body + 6].toInt() and 0xFF
                    val isErr = data[body + 7].toInt() and 0xFF
                    setCell(r, c, if (isErr != 0) (XLS_ERROR_CODES[v] ?: "#ERR") else if (v != 0) "TRUE" else "FALSE")
                }
                0x0204 -> { // LABEL（BIFF5/7 直接内嵌字符串）
                    if (len >= 8) {
                        val r = oleU16(data, body); val c = oleU16(data, body + 2)
                        setCell(r, c, readBiffStringAt(data, body + 6, g).first)
                    }
                }
                0x0006 -> if (len >= 20) { // FORMULA：只取缓存值
                    val r = oleU16(data, body); val c = oleU16(data, body + 2); val xf = oleU16(data, body + 4)
                    val res = body + 6
                    val b0 = data[res].toInt() and 0xFF
                    val b1 = data[res + 1].toInt() and 0xFF
                    val b6 = data[res + 6].toInt() and 0xFF
                    if (b0 == 0 && b1 == 0 && b6 == 0xFF) {
                        // 特殊缓存值：res+2=类型（0 字符串/1 布尔/2 错误/3 空），res+3=值
                        when (data[res + 2].toInt() and 0xFF) {
                            0 -> pendingFormula = r to c // 字符串结果在后续 STRING 记录
                            1 -> setCell(r, c, if ((data[res + 3].toInt() and 0xFF) != 0) "TRUE" else "FALSE")
                            2 -> setCell(r, c, XLS_ERROR_CODES[data[res + 3].toInt() and 0xFF] ?: "#ERR")
                            else -> Unit // 3=空结果
                        }
                    } else {
                        val bits = oleU32(data, res) or (oleU32(data, res + 4) shl 32)
                        numberCell(r, c, xf, java.lang.Double.longBitsToDouble(bits))
                    }
                }
                0x0207 -> { // STRING：公式的字符串缓存结果
                    val target = pendingFormula
                    if (target != null && len >= 3) {
                        setCell(target.first, target.second, readBiffStringAt(data, body, g).first)
                    }
                    pendingFormula = null
                }
            }
            p = body + len
        }

        val rows = ArrayList<List<String>>()
        if (maxRow >= 0) {
            for (r in 0..maxRow) {
                val rowMap = cells[r]
                val row = ArrayList<String>(maxCol + 1)
                for (c in 0..maxCol) row.add(rowMap?.get(c) ?: "")
                rows.add(row)
            }
        }
        return TableData(rows, rowTruncated, colTruncated, false)
    }

    // ---- 伪 .xls：HTML 表格

    private fun parseHtmlTables(text: String): List<Pair<String, TableData>> {
        val tables = ArrayList<List<List<String>>>()
        var table: MutableList<MutableList<String>>? = null
        var row: MutableList<String>? = null
        var cell: StringBuilder? = null
        var i = 0
        fun flushCell() { cell?.let { row?.add(collapse(it.toString())) }; cell = null }
        fun flushRow() { flushCell(); row?.let { if (it.isNotEmpty()) table?.add(it) }; row = null }
        fun flushTable() { flushRow(); table?.let { if (it.isNotEmpty()) tables.add(it) }; table = null }
        while (i < text.length) {
            val lt = text.indexOf('<', i)
            if (lt < 0) { cell?.append(text.substring(i)); break }
            cell?.append(text, i, lt)
            val gt = text.indexOf('>', lt)
            if (gt < 0) break
            val raw = text.substring(lt + 1, gt).trim()
            val closing = raw.startsWith("/")
            val name = raw.trimStart('/').takeWhile { it.isLetterOrDigit() }.lowercase()
            when (name) {
                "table" -> if (closing) flushTable() else { flushTable(); table = ArrayList() }
                "tr" -> if (closing) flushRow() else { flushRow(); row = ArrayList() }
                "td", "th" -> if (closing) flushCell() else { flushCell(); cell = StringBuilder() }
                "br" -> cell?.append(' ')
            }
            i = gt + 1
        }
        flushTable()
        if (tables.isEmpty()) throw OfficeParseException("文件中没有找到可解析的表格")
        return tables.mapIndexed { idx, t ->
            val rows = t.take(OfficeFormats.MAX_TABLE_ROWS).map { r -> r.take(OfficeFormats.MAX_TABLE_COLS) }
            "表格${idx + 1}" to TableData(
                rows,
                t.size > OfficeFormats.MAX_TABLE_ROWS,
                t.any { it.size > OfficeFormats.MAX_TABLE_COLS },
                false
            )
        }
    }

    private fun collapse(s: String): String =
        unescape(s).filter { it == '\n' || it >= ' ' }.replace(Regex("\\s+"), " ").trim()

    private fun unescape(s: String): String = s
        .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&")
        .replace(Regex("&#(\\d+);")) { m ->
            m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: m.value
        }

    // ---- 伪 .xls：SpreadsheetML 2003

    private fun parseSpreadsheetMl(bytes: ByteArray): List<Pair<String, TableData>> {
        val sheets = ArrayList<Pair<String, TableData>>()
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(ByteArrayInputStream(bytes), null)
        }
        var sheetName = ""
        var rows = ArrayList<List<String>>()
        var curRow: MutableList<String>? = null
        var curCol = 0
        var inData = false
        val dataBuf = StringBuilder()
        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "Worksheet" -> {
                        sheetName = attrLocal(parser, "Name") ?: ""
                        rows = ArrayList()
                    }
                    "Row" -> {
                        curRow = ArrayList()
                        curCol = (attrLocal(parser, "Index")?.toIntOrNull() ?: 1) - 1
                    }
                    "Cell" -> curCol = (attrLocal(parser, "Index")?.toIntOrNull() ?: (curCol + 1)) - 1
                    "Data" -> { inData = true; dataBuf.setLength(0) }
                }
                XmlPullParser.TEXT -> if (inData) dataBuf.append(parser.text)
                XmlPullParser.END_TAG -> when (parser.name) {
                    "Data" -> inData = false
                    "Cell" -> {
                        val r = curRow
                        if (r != null) {
                            while (r.size < curCol) r.add("")
                            if (curCol < OfficeFormats.MAX_TABLE_COLS) r.add(sanitizeLegacyText(dataBuf.toString()).trim())
                        }
                        curCol++
                    }
                    "Row" -> {
                        curRow?.let {
                            if (rows.size < OfficeFormats.MAX_TABLE_ROWS && it.isNotEmpty()) {
                                rows.add(it)
                            }
                        }
                        curRow = null
                    }
                    "Worksheet" -> {
                        val name = sheetName.ifBlank { "Sheet${sheets.size + 1}" }
                        val cols = rows.maxOfOrNull { it.size } ?: 0
                        sheets.add(name to TableData(rows, false, cols > OfficeFormats.MAX_TABLE_COLS, false))
                    }
                }
            }
            ev = parser.next()
        }
        if (sheets.isEmpty()) throw OfficeParseException("文件中没有找到可解析的工作表")
        return sheets
    }

    private fun attrLocal(p: XmlPullParser, local: String): String? {
        for (i in 0 until p.attributeCount) {
            if (p.getAttributeName(i) == local) return p.getAttributeValue(i)
        }
        return null
    }

    // ------------------------------------------------------------ .doc (Word 97-2003)

    fun parseDoc(bytes: ByteArray): List<DocBlock> {
        val ole = Ole2File.parse(bytes) ?: throw OfficeParseException("文件已损坏或不是有效的旧版 .doc 文件")
        if (ole.streamNames().any { it.equals("EncryptedPackage", ignoreCase = true) }) {
            throw OfficeParseException(ENCRYPTED_MSG)
        }
        val wd = ole.readStream("WordDocument")
            ?: throw OfficeParseException("文件已损坏或缺少 WordDocument 流")
        if (wd.size < 0x200 || oleU16(wd, 0) != 0xA5EC) {
            throw OfficeParseException("文件已损坏或不是有效的旧版 .doc 文件")
        }
        val flags = oleU16(wd, 0x0A)
        if (flags and 0x0100 != 0) throw OfficeParseException(ENCRYPTED_MSG) // fEncrypted
        val nFib = oleU16(wd, 2)
        if (nFib < 0x00C1) {
            throw OfficeParseException("Word 97 之前的旧版本文件暂不支持应用内预览，请下载后查看")
        }
        val primary = if (flags and 0x0200 != 0) "1Table" else "0Table"
        val fallback = if (primary == "1Table") "0Table" else "1Table"
        val table = ole.readStream(primary) ?: ole.readStream(fallback)
            ?: throw OfficeParseException("文件已损坏或缺少 $primary 流")

        val ccpText = oleU32(wd, 0x4C).toInt()
        val fcClx = oleU32(wd, 0x01A2).toInt()
        val lcbClx = oleU32(wd, 0x01A6).toInt()
        if (fcClx < 0 || lcbClx <= 0 || fcClx.toLong() + lcbClx > table.size.toLong()) {
            throw OfficeParseException("文件已损坏（缺少 Piece Table）")
        }

        // CLX：跳过 Prc（0x01 前缀），定位 Pcdt（0x02 前缀）
        var p = fcClx
        val clxEnd = fcClx + lcbClx
        var plcStart = -1
        var plcLen = 0
        while (p < clxEnd) {
            when (table[p].toInt() and 0xFF) {
                1 -> {
                    val cb = oleU16(table, p + 1)
                    p += 3 + cb
                }
                2 -> {
                    plcLen = oleU32(table, p + 1).toInt()
                    plcStart = p + 5
                    p = clxEnd
                }
                else -> throw OfficeParseException("文件已损坏（CLX 结构异常）")
            }
        }
        if (plcStart < 0 || plcLen < 12 || plcStart + plcLen > table.size) {
            throw OfficeParseException("文件已损坏（Piece Table 异常）")
        }
        val n = (plcLen - 4) / 12
        val sb = StringBuilder()
        val cp1252 = Charset.forName("windows-1252")
        for (i in 0 until n) {
            val cpStart = oleU32(table, plcStart + i * 4).toInt()
            val cpEnd = oleU32(table, plcStart + (i + 1) * 4).toInt()
            val count = cpEnd - cpStart
            if (count <= 0) continue
            val pcd = plcStart + (n + 1) * 4 + i * 8
            if (pcd + 8 > table.size) break
            val fcRaw = oleU32(table, pcd + 2)
            val compressed = (fcRaw ushr 30) and 1L == 1L
            val fc = (fcRaw and 0x3FFFFFFFL).toInt()
            if (compressed) {
                val at = fc / 2
                if (at < 0 || at.toLong() + count > wd.size.toLong()) continue
                sb.append(String(wd, at, count, cp1252))
            } else {
                if (fc < 0 || fc.toLong() + count * 2L > wd.size.toLong()) continue
                sb.append(String(wd, fc, count * 2, Charsets.UTF_16LE))
            }
            if (sb.length >= MAX_DOC_TEXT) break
        }
        var text = sb.toString()
        if (ccpText in 1 until text.length) text = text.substring(0, ccpText)
        return docTextToBlocks(text)
    }

    /** 文本流 → DocBlock：\x07 单元格/行标记重建表格，\r 段落，\x0B 软换行，\x01 图片占位。 */
    internal fun docTextToBlocks(text: String): List<DocBlock> {
        val blocks = ArrayList<DocBlock>()
        val para = StringBuilder()
        val cell = StringBuilder()
        var row = ArrayList<String>()
        val tableRows = ArrayList<List<String>>()
        var inTable = false

        fun flushPara() {
            val t = para.toString().trimEnd()
            if (t.isNotBlank()) blocks.add(DocBlock.Para(t, null, 0))
            para.setLength(0)
        }
        fun flushTable() {
            if (tableRows.isNotEmpty()) blocks.add(DocBlock.Table(tableRows.toList()))
            tableRows.clear()
        }

        for (raw in text) {
            val ch = when (raw) {
                '\r' -> '\n'
                '\u000B' -> '\n'
                '\u0001' -> {
                    if (inTable) cell.append("[图片]") else para.append("[图片]")
                    continue
                }
                '\u0007' -> '\u0007'
                '\t' -> '\t'
                '\n' -> '\n'
                else -> if (raw < ' ') continue else raw
            }
            when {
                ch == '\u0007' -> {
                    if (!inTable) { flushPara(); inTable = true }
                    val c = cell.toString()
                    if (c.isBlank() && row.isNotEmpty()) {
                        // 行标记：结束当前行
                        tableRows.add(row)
                        row = ArrayList()
                    } else {
                        row.add(c.trim())
                    }
                    cell.setLength(0)
                }
                ch == '\n' -> {
                    if (inTable) {
                        if (row.isEmpty() && cell.isBlank()) {
                            // 表格结束后的段落
                            inTable = false
                            flushTable()
                        } else {
                            cell.append(' ') // 单元格内换行合并
                        }
                    } else flushPara()
                }
                else -> if (inTable) cell.append(ch) else para.append(ch)
            }
            if (blocks.size >= OfficeFormats.MAX_DOC_BLOCKS) break
        }
        if (inTable) {
            val c = cell.toString()
            if (c.isNotBlank()) row.add(c.trim())
            if (row.isNotEmpty()) tableRows.add(row)
            flushTable()
        } else flushPara()
        if (blocks.isEmpty()) blocks.add(DocBlock.Para("（文档没有可显示的文本内容）", null, 0))
        return blocks
    }

    // ------------------------------------------------------------ .ppt (PowerPoint 97-2003)

    fun parsePpt(bytes: ByteArray): List<SlidePage> {
        val ole = Ole2File.parse(bytes) ?: throw OfficeParseException("文件已损坏或不是有效的旧版 .ppt 文件")
        if (ole.streamNames().any { it.equals("EncryptedPackage", ignoreCase = true) }) {
            throw OfficeParseException(ENCRYPTED_MSG)
        }
        // CurrentUserAtom：记录头(8) + size(4) 之后的 header 令牌 0xF3D1C4DF 表示加密演示文稿
        ole.readStream("Current User")?.let { cu ->
            if (cu.size >= 16 && (oleU32(cu, 12) == 0xF3D1C4DFL || oleU32(cu, 8) == 0xF3D1C4DFL)) {
                throw OfficeParseException(ENCRYPTED_MSG)
            }
        }
        val doc = ole.readStream("PowerPoint Document")
            ?: throw OfficeParseException("文件已损坏或缺少 PowerPoint Document 流")

        val pages = ArrayList<ArrayList<String>>()
        var current: ArrayList<String>? = null
        val cp1252 = Charset.forName("windows-1252")

        fun walk(from: Int, to: Int, depth: Int) {
            if (depth > 14) return
            var p = from
            while (p + 8 <= to) {
                val verInstance = oleU16(doc, p)
                val type = oleU16(doc, p + 2)
                val len = oleU32(doc, p + 4)
                if (len > (to - p - 8).toLong()) break
                val body = p + 8
                val end = body + len.toInt()
                val container = (verInstance and 0xF) == 0xF
                when (type) {
                    1006 -> { // RT_Slide：一页幻灯片
                        val saved = current
                        val page = ArrayList<String>()
                        pages.add(page)
                        current = page
                        if (container) walk(body, end, depth + 1)
                        current = saved
                    }
                    1008, 1009 -> Unit // Notes / SlideListWithText：跳过，避免重复文本
                    4000 -> if (len >= 2) { // TextCharsAtom（UTF-16LE）
                        val n = (len.toInt() / 2) * 2
                        current?.add(String(doc, body, n, Charsets.UTF_16LE))
                    }
                    4008 -> if (len >= 1) { // TextBytesAtom（8-bit）
                        current?.add(String(doc, body, len.toInt(), cp1252))
                    }
                    else -> if (container) walk(body, end, depth + 1)
                }
                p = end
            }
        }

        try {
            walk(0, doc.size, 0)
        } catch (e: OfficeParseException) {
            throw e
        } catch (e: Exception) {
            throw OfficeParseException("文件已损坏（记录流解析失败）")
        }
        if (pages.isEmpty()) throw OfficeParseException("演示文稿中没有幻灯片")

        return pages.map { texts ->
            val lines = ArrayList<String>()
            for (t in texts) {
                for (line in t.split('\r', '\u000B', '\n')) {
                    val s = line.trim().filter { it >= ' ' }
                    if (s.isNotEmpty() && !s.all { it.isDigit() }) lines.add(s)
                }
            }
            if (lines.isEmpty()) SlidePage("", emptyList())
            else SlidePage(lines.first(), lines.drop(1))
        }
    }
}
