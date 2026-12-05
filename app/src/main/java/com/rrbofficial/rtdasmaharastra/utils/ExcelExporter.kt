package com.rrbofficial.rtdasmaharastra.utils

import com.rrbofficial.rtdasmaharastra.model.StationData
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ExcelExporter {
    private const val NS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private const val REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val PKG = "http://schemas.openxmlformats.org/package/2006/relationships"
    private fun esc(s: String) = s.filter { it == '\n' || it == '\t' || it == '\r' || it.code in 32..0xD7FF || it.code in 0xE000..0xFFFD }
        .take(32767).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    private fun col(i: Int): String {
        var n = i + 1; val b = StringBuilder()
        while (n > 0) { n--; b.append(('A'.code + n % 26).toChar()); n /= 26 }
        return b.reverse().toString()
    }
    fun export(stations: List<StationData>, outputStream: OutputStream) {
        require(stations.isNotEmpty())
        val keys = stations.flatMap { it.measurements.keys }.distinct()
        val headers = listOf("Sr. No.", "Project", "Station Type", "District", "Station Name", "Location ID") + keys + listOf("Updated On", "Original popup")
        require(headers.size <= 16384 && stations.size < 1048576)
        val last = "${col(headers.lastIndex)}${stations.size + 1}"
        val sheet = buildString {
            append("""<worksheet xmlns="$NS"><dimension ref="A1:$last"/><sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews><cols><col min="1" max="1" width="10" customWidth="1"/><col min="2" max="${headers.size}" width="27" customWidth="1"/></cols><sheetData>""")
            fun row(n: Int, values: List<String>, head: Boolean = false) {
                append("""<row r="$n"${if (head) " ht=\"36\" customHeight=\"1\"" else ""}>""")
                values.forEachIndexed { i, v ->
                    val ref = "${col(i)}$n"
                    val num = if (!head && (i == 0 || i in 6 until 6 + keys.size)) v.toDoubleOrNull()?.takeIf { it.isFinite() } else null
                    if (num != null) append("""<c r="$ref" t="n"><v>$num</v></c>""")
                    else append("""<c r="$ref" s="${if (head) 1 else 0}" t="inlineStr"><is><t xml:space="preserve">${esc(v)}</t></is></c>""")
                }
                append("</row>")
            }
            row(1, headers, true)
            stations.forEachIndexed { i, s -> row(i + 2, listOf((i + 1).toString(), s.projectName, s.stationTypeName, s.districtName, s.stationName, s.locationId) + keys.map { s.measurements[it] ?: "NA" } + listOf(s.updatedOn, s.rawData)) }
            append("""</sheetData><autoFilter ref="A1:$last"/></worksheet>""")
        }
        ZipOutputStream(outputStream).use { zip ->
            fun part(name: String, xml: String) {
                zip.putNextEntry(ZipEntry(name)); zip.write(("<?xml version=\"1.0\" encoding=\"UTF-8\"?>" + xml.trim()).toByteArray(Charsets.UTF_8)); zip.closeEntry()
            }
            part("[Content_Types].xml", """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/><Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/></Types>""")
            part("_rels/.rels", """<Relationships xmlns="$PKG"><Relationship Id="rId1" Type="$REL/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
            part("xl/workbook.xml", """<workbook xmlns="$NS" xmlns:r="$REL"><bookViews><workbookView/></bookViews><sheets><sheet name="Station Measurements" sheetId="1" r:id="rId1"/></sheets></workbook>""")
            part("xl/_rels/workbook.xml.rels", """<Relationships xmlns="$PKG"><Relationship Id="rId1" Type="$REL/worksheet" Target="worksheets/sheet1.xml"/><Relationship Id="rId2" Type="$REL/styles" Target="styles.xml"/></Relationships>""")
            part("xl/styles.xml", """<styleSheet xmlns="$NS"><fonts count="2"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font></fonts><fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill><fill><patternFill patternType="solid"><fgColor rgb="FF124C80"/><bgColor indexed="64"/></patternFill></fill></fills><borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="2"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment wrapText="1" vertical="center"/></xf></cellXfs><cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>""")
            part("xl/worksheets/sheet1.xml", sheet)
        }
    }
}
