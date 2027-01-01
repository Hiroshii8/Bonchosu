package com.hiroshi.bonchosu.excel

import com.hiroshi.bonchosu.core.dates.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

// Pure Kotlin, shared by both platforms.
// A .xlsx file is a zip of XML parts. This writes the small subset we need (text, numbers, dates, bold headers,
// column widths, a frozen header row and dropdown lists) and reads cell values back from files saved by
// Excel, Google Sheets, LibreOffice or WPS.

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

    fun toBytes(sheets: List<Sheet>): ByteArray {
        require(sheets.isNotEmpty())
        val parts = mutableListOf(
            "[Content_Types].xml" to contentTypes(sheets.size),
            "_rels/.rels" to ROOT_RELS,
            "xl/workbook.xml" to workbook(sheets),
            "xl/_rels/workbook.xml.rels" to workbookRels(sheets.size),
            "xl/styles.xml" to STYLES,
        )
        sheets.forEachIndexed { i, s -> parts.add("xl/worksheets/sheet${i + 1}.xml" to sheet(s)) }
        return Zip.write(parts.map { (name, xml) -> name to xml.encodeToByteArray() })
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
            """<c r="$ref" s="$style"><v>${plainDecimal(cell.value, cell.exponent)}</v></c>"""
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

    /** [value] / 10^[exponent], written out in full: (-5, 2) is "-0.05". */
    private fun plainDecimal(value: Long, exponent: Int): String {
        if (exponent == 0) return value.toString()
        val digits = value.toString().removePrefix("-").padStart(exponent + 1, '0')
        return (if (value < 0) "-" else "") + digits.dropLast(exponent) + "." + digits.takeLast(exponent)
    }

    /** "A1"-style reference for 0-based [col] and 1-based [row]. */
    fun ref(col: Int, row: Int): String = Xlsx.columnName(col) + row

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /** XML 1.0 can't carry most control characters; drop them rather than write a broken file. */
    private fun clean(s: String) = s.filter { it == '\t' || it == '\n' || it == '\r' || it >= ' ' }

    /** Excel sheet names: max 31 chars, none of : \ / ? * [ ]. */
    private fun sheetName(s: String) = s.replace(Regex("""[:\\/?*\[\]]"""), " ").take(31)
}



object Xlsx {

    fun serial(d: LocalDate): Long = ExcelSerial.serial(d)

    fun fromSerial(v: Double): LocalDateTime = ExcelSerial.fromSerial(v)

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

    fun read(file: ByteArray): LinkedHashMap<String, List<List<ReadCell>>> {
        val parts = Zip.read(file, MAX_PART_BYTES) { it.endsWith(".xml") || it.endsWith(".rels") }
        if (parts.isNullOrEmpty()) throw XlsxFormatException("not an .xlsx file")
        val workbook = parts["xl/workbook.xml"] ?: throw XlsxFormatException("not an .xlsx file")
        val targets = parts["xl/_rels/workbook.xml.rels"]?.let(XmlElement::parse)
            ?.children("Relationship")?.associate { it.attr("Id") to it.attr("Target") }.orEmpty()
        val shared = parts["xl/sharedStrings.xml"]?.let { XmlElement.parse(it).children("si").map(::richText) }.orEmpty()
        val dateStyles = parts["xl/styles.xml"]?.let { dateStyles(XmlElement.parse(it)) }.orEmpty()

        val result = LinkedHashMap<String, List<List<ReadCell>>>()
        val sheetsEl = XmlElement.parse(workbook).children("sheets").firstOrNull() ?: return result
        sheetsEl.children("sheet").forEachIndexed { i, s ->
            val rid = s.anyAttr("id") // r:id
            val target = targets[rid]?.let { t -> if (t.startsWith("/")) t.drop(1) else "xl/" + t.removePrefix("./") }
                ?: "xl/worksheets/sheet${i + 1}.xml"
            val xml = parts[target] ?: return@forEachIndexed
            result[s.attr("name")] = rows(XmlElement.parse(xml), shared, dateStyles)
        }
        return result
    }

    private fun rows(sheet: XmlElement, shared: List<String>, dateStyles: Set<Int>): List<List<ReadCell>> {
        val data = sheet.firstDescendant("sheetData") ?: return emptyList()
        val out = ArrayList<List<ReadCell>>()
        for (row in data.children("row")) {
            val index = row.attr("r").toIntOrNull()?.minus(1) ?: out.size
            if (index >= MAX_ROWS) break
            while (out.size < index) out.add(emptyList()) // keep blank rows so row numbers match the sheet
            val cells = ArrayList<ReadCell>()
            for (c in row.children("c")) {
                val col = c.attr("r").takeIf { it.isNotEmpty() }?.let(Xlsx::columnIndex) ?: cells.size
                while (cells.size < col) cells.add(ReadCell(""))
                cells.add(readCell(c, shared, dateStyles))
            }
            out.add(cells)
        }
        return out
    }

    private fun readCell(c: XmlElement, shared: List<String>, dateStyles: Set<Int>): ReadCell {
        val v = c.children("v").firstOrNull()?.text
        return when (c.attr("t")) {
            "s" -> ReadCell(v?.trim()?.toIntOrNull()?.let { shared.getOrNull(it) }.orEmpty())
            "inlineStr" -> ReadCell(c.children("is").firstOrNull()?.let(::richText).orEmpty())
            "str", "e" -> ReadCell(v.orEmpty())
            "b" -> ReadCell(if (v == "1") "TRUE" else "FALSE")
            else -> {
                val n = v?.trim()?.toDoubleOrNull() ?: return ReadCell(v.orEmpty())
                val style = c.attr("s").toIntOrNull() ?: 0
                val date = if (style in dateStyles) Xlsx.fromSerial(n) else null
                ReadCell(plain(n), number = n, date = date)
            }
        }
    }

    /** 35000.0 → "35000"; keeps real decimals. */
    private fun plain(n: Double) = if (n == kotlin.math.floor(n) && kotlin.math.abs(n) < 1e15) n.toLong().toString() else n.toString()

    /** Text of a string item, joining rich-text runs and skipping phonetic hints. */
    private fun richText(el: XmlElement): String {
        val direct = el.children("t")
        if (direct.isNotEmpty()) return direct.joinToString("") { it.text }
        return el.children("r").joinToString("") { r -> r.children("t").joinToString("") { it.text } }
    }

    /** Indexes of cell styles whose number format is a date or time. */
    private fun dateStyles(root: XmlElement): Set<Int> {
        val custom = root.children("numFmts").firstOrNull()?.children("numFmt")
            ?.associate { it.attr("numFmtId").toInt() to it.attr("formatCode") }.orEmpty()
        fun isDate(id: Int): Boolean = id in 14..22 || id in 45..47 || id in 27..36 || id in 50..58 ||
            custom[id]?.let { code ->
                val bare = code.replace(Regex("""\[[^\]]*]|"[^"]*"|\\."""), "").lowercase()
                bare.contains('y') || bare.contains('d') || (bare.contains('m') && bare.contains('h'))
            } == true
        val xfs = root.children("cellXfs").firstOrNull() ?: return emptySet()
        return xfs.children("xf").withIndex().filter { (_, xf) -> isDate(xf.attr("numFmtId").toIntOrNull() ?: 0) }.map { it.index }.toSet()
    }
}
