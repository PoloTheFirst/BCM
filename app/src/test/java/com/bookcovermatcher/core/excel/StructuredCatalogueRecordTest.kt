// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.core.excel

import com.bookcovermatcher.core.TestWorkbooks
import com.bookcovermatcher.core.TestWorkbooks.MAIN_NS
import com.bookcovermatcher.core.TestWorkbooks.RELS_NS
import com.bookcovermatcher.core.TestWorkbooks.R_NS
import com.bookcovermatcher.core.excel.comments.CatalogueReader
import com.bookcovermatcher.core.excel.comments.CatalogueTruncation
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StructuredCatalogueRecordTest {
    @get:Rule val temp = TemporaryFolder()
    private val sheet = "xl/worksheets/sheet1.xml"
    private val table = "xl/tables/table1.xml"
    private val macro = byteArrayOf(0, -1, 22, 0, 7)
    private val labels = listOf("ジャンル", "ブック名", "作者", "出版日付", "出版年")
    private val values = mapOf(1 to "New title", 2 to "First author")

    private fun text(ref: String, value: String) = """<c r="$ref" t="inlineStr"><is><t>$value</t></is></c>"""
    private fun sha(file: File) = MessageDigest.getInstance("SHA-256").digest(file.readBytes())
        .joinToString("") { "%02x".format(it) }

    private fun workbook(structured: Boolean = true, occupied: Boolean = false): File {
        val file = temp.newFile()
        val header = labels.mapIndexed { i, label -> text("${'A' + i}1", label) }.joinToString("")
        val detail = (2..3).joinToString("") { row ->
            """<row r="$row">${text("B$row", "Title $row")}${text("C$row", "Author $row")}
                <c r="D$row"><v>44927</v></c><c r="E$row"><f>YEAR(D$row)</f><v>2023</v></c></row>"""
        }
        val parts = if (structured) """<tableParts count="1"><tablePart r:id="rId1"/></tableParts>""" else ""
        val fourth = if (occupied) text("B4", "Keep this") else ""
        ZipOutputStream(file.outputStream()).use { out ->
            fun part(path: String, xml: String) {
                out.putNextEntry(ZipEntry(path))
                out.write(xml.toByteArray())
                out.closeEntry()
            }
            part("[Content_Types].xml", """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                <Default Extension="xml" ContentType="application/xml"/></Types>""")
            part("xl/workbook.xml", TestWorkbooks.workbook("LIST" to 1))
            part("xl/_rels/workbook.xml.rels", TestWorkbooks.workbookRels(1))
            part(sheet, """<worksheet xmlns="$MAIN_NS" xmlns:r="$R_NS"><dimension ref="A1:E999"/>
                <sheetData><row r="1">$header</row>$detail<row r="4" ht="31" customHeight="1">$fourth</row>
                <row r="6">${text("D6", "Footnote")}</row><row r="999">${text("B999", "Distant note")}</row>
                </sheetData>$parts</worksheet>""")
            if (structured) {
                part("xl/worksheets/_rels/sheet1.xml.rels", """<Relationships xmlns="$RELS_NS">
                    <Relationship Id="rId1" Type="$R_NS/table" Target="../tables/table1.xml"/></Relationships>""")
                val columns = labels.mapIndexed { i, label ->
                    val formula = if (i == 4) "<calculatedColumnFormula>YEAR(D2)</calculatedColumnFormula>" else ""
                    """<tableColumn id="${i + 1}" name="$label">$formula</tableColumn>"""
                }.joinToString("")
                part(table, """<table xmlns="$MAIN_NS" id="1" name="Books" displayName="Books" ref="A1:E3">
                    <autoFilter ref="A1:E3"/><tableColumns count="5">$columns</tableColumns></table>""")
            }
            out.putNextEntry(ZipEntry("xl/vbaProject.bin"))
            out.write(macro)
            out.closeEntry()
        }
        return file
    }

    private fun verify(file: File, author: String): RecordSheet {
        val target = WorkbookRecordWriter.inspect(file).single()
        assertEquals(listOf(1, 2, 3), target.records.map { it.row })
        assertEquals("New title", target.existingValues(3)[1])
        assertEquals(author, target.existingValues(3)[2])
        JavaZipSource(ZipFile(file)).use { zip ->
            val parts = RecordParts(zip)
            val rows = parts.xml(sheet).child("sheetData")!!.elements("row")
            assertEquals(listOf("1", "2", "3", "4", "6", "999"), rows.map { it.getAttribute("r") })
            assertEquals("31", rows[3].getAttribute("ht"))
            fun cell(ref: String) = rows.flatMap { it.elements("c") }.single { it.getAttribute("r") == ref }
            assertEquals("YEAR(D4)", cell("E4").child("f")!!.textContent)
            assertEquals("Footnote", cell("D6").textContent)
            assertEquals("Distant note", cell("B999").textContent)
            val root = parts.xml(table)
            assertEquals("A1:E4", root.getAttribute("ref"))
            assertEquals("A1:E4", root.child("autoFilter")!!.getAttribute("ref"))
            assertArrayEquals(macro, zip.read("xl/vbaProject.bin"))
        }
        return target
    }

    @Test fun invalidXmlSurrogateReferencesArePairedOrRejected() {
        val text = "A \uD83D\uDE00 B \uD840\uDC00 &amp;#55357; &#x1F600; &#10;"
        assertEquals(text, validXmlReferences("A &#55357;&#56832; B &#xD840;&#xDC00; &amp;#55357; &#x1F600; &#10;"))
        for (invalid in listOf("&#55357;", "&#56832;", "&#55357;x&#56832;", "&#0;", "&#x110000;")) {
            assertThrows(RecordIssue::class.java) { validXmlReferences(invalid) }
        }
    }

    @Test fun appendAndEditRespectTheExcelTableAndPreserveOutsideNotes() {
        val original = workbook()
        val target = WorkbookRecordWriter.inspect(original).single()
        assertEquals("LIST", target.sheet.name)
        assertEquals("B", target.title?.letter)
        assertEquals(listOf(1, 2), target.records.map { it.row })
        assertEquals(3, target.row)
        val added = temp.newFile()
        WorkbookRecordWriter.append(original, sha(original), added, target, values, null)
        val reopened = verify(added, "First author")
        val edited = temp.newFile()
        WorkbookRecordWriter.update(added, sha(added), edited, reopened, 3, mapOf(2 to "Revised author"))
        verify(edited, "Revised author")
    }

    @Test fun occupiedAppendDestinationIsNeverOverwritten() {
        val original = workbook(occupied = true)
        val before = sha(original)
        val output = temp.newFile()
        assertThrows(RecordIssue::class.java) {
            val target = WorkbookRecordWriter.inspect(original).single()
            WorkbookRecordWriter.append(original, before, output, target, values, null)
        }
        assertEquals(before, sha(original))
        assertEquals(0L, output.length())
    }

    @Test fun withoutAnExplicitTableTheBlankRowStillSignalsTruncation() {
        val original = workbook(structured = false)
        JavaZipSource(ZipFile(original)).use { zip ->
            val list = requireNotNull(CatalogueReader.read(zip, sheet, "LIST"))
            assertEquals(listOf(1, 2), list.records.map { it.row })
            assertEquals(CatalogueTruncation(3, 2, 5), list.truncation)
        }
        assertThrows(RecordIssue::class.java) { WorkbookRecordWriter.inspect(original) }
    }
}
