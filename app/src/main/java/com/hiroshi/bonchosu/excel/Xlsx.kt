package com.hiroshi.bonchosu.excel

import java.math.BigDecimal
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory

// Pure Kotlin/JVM, no Android imports: unit-tested on the JVM.
// A .xlsx file is a zip of XML parts. This writes the small subset we need (text, numbers, dates, bold headers,
// column widths, a frozen header row and dropdown lists) and reads cell values back from files saved by
// Excel, Google Sheets, LibreOffice or WPS. Apache POI would do the same at 10+ MB, and is awkward on Android.

/** One cell. */
sealed interface Cell {
    data class Text(val value: String, val bold: Boolean = false) : Cell
    /** Minor units: 1250000 shows as 1,250,000, or as 12,500.00 with [exponent] 2. */
    data class Money(val value: Long, val bold: Boolean = false, val exponent: Int = 0) : Cell
    /** A plain number; [percent] shows 0.25 as 25%. */
    data class Number(val value: Double, val percent: Boolean = false, val bold: Boolean = false) : Cell
    data class Date(val value: LocalDate) : Cell
    data object Empty : Cell
}

/** A dropdown on a column: [range] like "B2:B1000", [source] like "Lists!\$A\$2:\$A\$4". */
data class Dropdown(val range: String, val source: String)

data class Sheet(
    val name: String,
    val rows: List<List<Cell>>,
    /** Width in characters, per column from A. */
    val widths: List<Int> = emptyList(),
    val freezeHeader: Boolean = false,
    val dropdowns: List<Dropdown> = emptyList(),
)

object XlsxWriter {

    // Style indexes into cellXfs below.
    private const val S_BOLD = 1
    private const val S_MONEY = 2
    private const val S_DATE = 3
    private const val S_PERCENT = 4
    private const val S_MONEY_BOLD = 5
    private const val S_NUMBER = 6
    private const val S_DECIMAL = 7
    private const val S_DECIMAL_BOLD = 8

    fun write(sheets: List<Sheet>, out: OutputStream) {
        require(sheets.isNotEmpty())
        ZipOutputStream(out).use { zip ->
            zip.put("[Content_Types].xml", contentTypes(sheets.size))
            zip.put("_rels/.rels", ROOT_RELS)
            zip.put("xl/workbook.xml", workbook(sheets))
            zip.put("xl/_rels/workbook.xml.rels", workbookRels(sheets.size))
            zip.put("xl/styles.xml", STYLES)
            sheets.forEachIndexed { i, s -> zip.put("xl/worksheets/sheet${i + 1}.xml", sheet(s)) }
        }
    }

    fun toBytes(sheets: List<Sheet>): ByteArray = ByteArrayOutputStream().also { write(sheets, it) }.toByteArray()

    private fun ZipOutputStream.put(name: String, xml: String) {
        putNextEntry(ZipEntry(name))
        write(xml.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private fun sheet(s: Sheet): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        if (s.freezeHeader) {
            append("""<sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>""")
        }
        if (s.widths.isNotEmpty()) {
            append("<cols>")
            s.widths.forEachIndexed { i, w -> append("""<col min="${i + 1}" max="${i + 1}" width="$w" customWidth="1"/>""") }
            append("</cols>")
        }
        append("<sheetData>")
        s.rows.forEachIndexed { r, row ->
            append("""<row r="${r + 1}">""")
            row.forEachIndexed { c, cell -> cell(ref(c, r + 1), cell)?.let(::append) }
            append("</row>")
        }
        append("</sheetData>")
        if (s.dropdowns.isNotEmpty()) {
            append("""<dataValidations count="${s.dropdowns.size}">""")
            s.dropdowns.forEach {
                append("""<dataValidation type="list" allowBlank="1" showErrorMessage="0" sqref="${it.range}"><formula1>${esc(it.source)}</formula1></dataValidation>""")
            }
            append("</dataValidations>")
        }
        append("</worksheet>")
    }

    private fun cell(ref: String, cell: Cell): String? = when (cell) {
        Cell.Empty -> null
        is Cell.Text -> if (cell.value.isEmpty()) null else
            """<c r="$ref" t="inlineStr"${if (cell.bold) " s=\"$S_BOLD\"" else ""}><is><t xml:space="preserve">${esc(clean(cell.value))}</t></is></c>"""
        is Cell.Money -> {
            val style = if (cell.exponent == 0) (if (cell.bold) S_MONEY_BOLD else S_MONEY) else (if (cell.bold) S_DECIMAL_BOLD else S_DECIMAL)
            """<c r="$ref" s="$style"><v>${BigDecimal.valueOf(cell.value, cell.exponent).toPlainString()}</v></c>"""
        }
        is Cell.Number -> """<c r="$ref" s="${if (cell.percent) S_PERCENT else S_NUMBER}"><v>${cell.value}</v></c>"""
        is Cell.Date -> """<c r="$ref" s="$S_DATE"><v>${Xlsx.serial(cell.value)}</v></c>"""
    }

    private fun workbook(sheets: List<Sheet>) = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>""")
        sheets.forEachIndexed { i, s -> append("""<sheet name="${esc(sheetName(s.name))}" sheetId="${i + 1}" r:id="rId${i + 1}"/>""") }
        append("</sheets></workbook>")
    }

    private fun workbookRels(n: Int) = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        for (i in 1..n) append("""<Relationship Id="rId$i" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet$i.xml"/>""")
        append("""<Relationship Id="rId${n + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        append("</Relationships>")
    }

    private fun contentTypes(n: Int) = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        for (i in 1..n) append("""<Override PartName="/xl/worksheets/sheet$i.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        append("</Types>")
    }

    private const val ROOT_RELS = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>"""

    // 0 default · 1 bold · 2 #,##0 · 3 yyyy-mm-dd · 4 0% · 5 bold #,##0 · 6 0.##
    private const val STYLES = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><numFmts count="2"><numFmt numFmtId="164" formatCode="yyyy-mm-dd"/><numFmt numFmtId="165" formatCode="0.0%"/></numFmts><fonts count="2"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><name val="Calibri"/></font></fonts><fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills><borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="9"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/><xf numFmtId="3" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/><xf numFmtId="164" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/><xf numFmtId="165" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/><xf numFmtId="3" fontId="1" fillId="0" borderId="0" xfId="0" applyNumberFormat="1" applyFont="1"/><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="4" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/><xf numFmtId="4" fontId="1" fillId="0" borderId="0" xfId="0" applyNumberFormat="1" applyFont="1"/></cellXfs></styleSheet>"""

    /** "A1"-style reference for 0-based [col] and 1-based [row]. */
    fun ref(col: Int, row: Int): String = Xlsx.columnName(col) + row

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /** XML 1.0 can't carry most control characters; drop them rather than write a broken file. */
    private fun clean(s: String) = s.filter { it == '\t' || it == '\n' || it == '\r' || it >= ' ' }

    /** Excel sheet names: max 31 chars, none of : \ / ? * [ ]. */
    private fun sheetName(s: String) = s.replace(Regex("""[:\\/?*\[\]]"""), " ").take(31)
}

/** A cell value read back from a file. Numbers stay numbers; [date] is set when the cell is formatted as a date. */
data class ReadCell(val text: String, val number: Double? = null, val date: LocalDateTime? = null)

class XlsxFormatException(message: String) : Exception(message)

object Xlsx {
    private val EPOCH = LocalDate.of(1899, 12, 30) // Excel's day 0 (1900 date system, including its leap-year bug)

    fun serial(d: LocalDate): Long = ChronoUnit.DAYS.between(EPOCH, d)

    fun fromSerial(v: Double): LocalDateTime {
        val days = kotlin.math.floor(v).toLong()
        val seconds = Math.round((v - days) * 86_400)
        return EPOCH.atStartOfDay().plusDays(days).plusSeconds(seconds)
    }

    /** 0 → A, 25 → Z, 26 → AA. */
    fun columnName(col: Int): String {
        var n = col + 1
        val sb = StringBuilder()
        while (n > 0) { val r = (n - 1) % 26; sb.append('A' + r); n = (n - 1) / 26 }
        return sb.reverse().toString()
    }

    /** "C12" → 2. */
    fun columnIndex(ref: String): Int {
        var n = 0
        for (ch in ref) { if (!ch.isLetter()) break; n = n * 26 + (ch.uppercaseChar() - 'A' + 1) }
        return n - 1
    }
}

/** Reads every sheet of a workbook as rows of cells (by name, in workbook order). */
object XlsxReader {
    /** Guards against zip bombs: no single part may unpack beyond this. */
    private const val MAX_PART_BYTES = 30L * 1024 * 1024
    const val MAX_ROWS = 20_000

    fun read(input: InputStream): LinkedHashMap<String, List<List<ReadCell>>> {
        val parts = unzip(input)
        val workbook = parts["xl/workbook.xml"] ?: throw XlsxFormatException("not an .xlsx file")
        val rels = parts["xl/_rels/workbook.xml.rels"]?.let(::parse)
        val targets = rels?.let { r -> children(r.documentElement, "Relationship").associate { it.getAttribute("Id") to it.getAttribute("Target") } }.orEmpty()
        val shared = parts["xl/sharedStrings.xml"]?.let { sharedStrings(parse(it)) }.orEmpty()
        val dateStyles = parts["xl/styles.xml"]?.let { dateStyles(parse(it)) }.orEmpty()

        val result = LinkedHashMap<String, List<List<ReadCell>>>()
        val sheetsEl = children(parse(workbook).documentElement, "sheets").firstOrNull() ?: return result
        children(sheetsEl, "sheet").forEachIndexed { i, s ->
            val rid = attr(s, "id") // r:id
            val target = targets[rid]?.let { t -> if (t.startsWith("/")) t.drop(1) else "xl/" + t.removePrefix("./") }
                ?: "xl/worksheets/sheet${i + 1}.xml"
            val xml = parts[target] ?: return@forEachIndexed
            result[s.getAttribute("name")] = rows(parse(xml), shared, dateStyles)
        }
        return result
    }

    private fun rows(doc: org.w3c.dom.Document, shared: List<String>, dateStyles: Set<Int>): List<List<ReadCell>> {
        val data = descendants(doc.documentElement, "sheetData").firstOrNull() ?: return emptyList()
        val out = ArrayList<List<ReadCell>>()
        for (row in children(data, "row")) {
            val index = row.getAttribute("r").toIntOrNull()?.minus(1) ?: out.size
            if (index >= MAX_ROWS) break
            while (out.size < index) out.add(emptyList()) // keep blank rows so row numbers match the sheet
            val cells = ArrayList<ReadCell>()
            for (c in children(row, "c")) {
                val col = c.getAttribute("r").takeIf { it.isNotEmpty() }?.let(Xlsx::columnIndex) ?: cells.size
                while (cells.size < col) cells.add(ReadCell(""))
                cells.add(readCell(c, shared, dateStyles))
            }
            out.add(cells)
        }
        return out
    }

    private fun readCell(c: Element, shared: List<String>, dateStyles: Set<Int>): ReadCell {
        val v = children(c, "v").firstOrNull()?.textContent
        return when (c.getAttribute("t")) {
            "s" -> ReadCell(v?.trim()?.toIntOrNull()?.let { shared.getOrNull(it) }.orEmpty())
            "inlineStr" -> ReadCell(children(c, "is").firstOrNull()?.let(::richText).orEmpty())
            "str", "e" -> ReadCell(v.orEmpty())
            "b" -> ReadCell(if (v == "1") "TRUE" else "FALSE")
            else -> {
                val n = v?.trim()?.toDoubleOrNull() ?: return ReadCell(v.orEmpty())
                val style = c.getAttribute("s").toIntOrNull() ?: 0
                val date = if (style in dateStyles) Xlsx.fromSerial(n) else null
                ReadCell(plain(n), number = n, date = date)
            }
        }
    }

    /** 35000.0 → "35000"; keeps real decimals. */
    private fun plain(n: Double) = if (n == kotlin.math.floor(n) && kotlin.math.abs(n) < 1e15) n.toLong().toString() else n.toString()

    private fun sharedStrings(doc: org.w3c.dom.Document) = children(doc.documentElement, "si").map(::richText)

    /** Text of a string item, joining rich-text runs and skipping phonetic hints. */
    private fun richText(el: Element): String {
        val direct = children(el, "t")
        if (direct.isNotEmpty()) return direct.joinToString("") { it.textContent }
        return children(el, "r").joinToString("") { r -> children(r, "t").joinToString("") { it.textContent } }
    }

    /** Indexes of cell styles whose number format is a date or time. */
    private fun dateStyles(doc: org.w3c.dom.Document): Set<Int> {
        val root = doc.documentElement
        val custom = children(root, "numFmts").firstOrNull()?.let { nf ->
            children(nf, "numFmt").associate { it.getAttribute("numFmtId").toInt() to it.getAttribute("formatCode") }
        }.orEmpty()
        fun isDate(id: Int): Boolean = id in 14..22 || id in 45..47 || id in 27..36 || id in 50..58 ||
            custom[id]?.let { code ->
                val bare = code.replace(Regex("""\[[^\]]*]|"[^"]*"|\\."""), "").lowercase()
                bare.contains('y') || bare.contains('d') || (bare.contains('m') && bare.contains('h'))
            } == true
        val xfs = children(root, "cellXfs").firstOrNull() ?: return emptySet()
        return children(xfs, "xf").withIndex().filter { (_, xf) -> isDate(xf.getAttribute("numFmtId").toIntOrNull() ?: 0) }.map { it.index }.toSet()
    }

    private fun unzip(input: InputStream): Map<String, ByteArray> {
        val parts = HashMap<String, ByteArray>()
        ZipInputStream(input).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                if (e.isDirectory) continue
                val name = e.name.removePrefix("/")
                if (!name.endsWith(".xml") && !name.endsWith(".rels")) continue
                val buf = ByteArrayOutputStream()
                val chunk = ByteArray(16 * 1024)
                var total = 0L
                while (true) {
                    val n = zip.read(chunk)
                    if (n < 0) break
                    total += n
                    if (total > MAX_PART_BYTES) throw XlsxFormatException("file too large")
                    buf.write(chunk, 0, n)
                }
                parts[name] = buf.toByteArray()
            }
        }
        if (parts.isEmpty()) throw XlsxFormatException("not an .xlsx file")
        return parts
    }

    private fun parse(bytes: ByteArray): org.w3c.dom.Document {
        val f = DocumentBuilderFactory.newInstance()
        f.isNamespaceAware = true
        // No DTDs or external entities: a spreadsheet never needs them, and they're how XML files attack readers.
        runCatching { f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { f.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { f.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        f.isExpandEntityReferences = false
        return try {
            f.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
        } catch (e: Exception) {
            throw XlsxFormatException("broken file: ${e.message}")
        }
    }

    private fun localName(n: Node) = (n.localName ?: n.nodeName).substringAfter(':')

    private fun children(el: Element, name: String): List<Element> {
        val out = ArrayList<Element>()
        var n = el.firstChild
        while (n != null) { if (n is Element && localName(n) == name) out.add(n); n = n.nextSibling }
        return out
    }

    private fun descendants(el: Element, name: String): List<Element> {
        val list = el.getElementsByTagNameNS("*", name)
        return (0 until list.length).map { list.item(it) as Element }
    }

    /** An attribute by local name, whatever its namespace prefix (r:id, x:id…). */
    private fun attr(el: Element, local: String): String {
        val attrs = el.attributes
        for (i in 0 until attrs.length) {
            val a = attrs.item(i)
            if (localName(a) == local && a.nodeName.contains(':')) return a.nodeValue
        }
        return el.getAttribute(local)
    }
}
