// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.core.excel

import com.bookcovermatcher.core.excel.comments.CommentImageScanner
import com.bookcovermatcher.core.excel.comments.CommentScanResult
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WorkbookRecordEditTest {
    @get:Rule val temp = TemporaryFolder()
    private val ns = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private val office = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private val pkg = "http://schemas.openxmlformats.org/package/2006/relationships"
    private val sheet = "xl/worksheets/books.xml"
    private val cells = """
        <c r="B4" t="s" s="2"><v>0</v></c>
        <c r="C4" s="3"><v>44927</v></c>
        <c r="F4"><f>1+1</f><v>2</v></c>
        <c r="H4" t="b"><v>1</v></c>
        <c r="J4" t="inlineStr" s="4"><is><t>Old note</t></is></c>
    """.trimIndent()

    private fun book(
        data: String = cells,
        extra: String = "",
        workbookProtection: String = "",
        parts: Map<String, String> = emptyMap(),
    ): File {
        val header = listOf("B" to "Title", "C" to "Date", "D" to "Author", "F" to "Total", "H" to "Read", "J" to "Notes")
            .joinToString("") { (col, name) -> """<c r="${col}2" t="inlineStr"><is><t>$name</t></is></c>""" }
        val files = mapOf(
            "[Content_Types].xml" to """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="xml" ContentType="application/xml"/></Types>""",
            "xl/workbook.xml" to """<workbook xmlns="$ns" xmlns:r="$office">$workbookProtection<sheets><sheet name="Books" sheetId="1" r:id="rId1"/></sheets></workbook>""",
            "xl/_rels/workbook.xml.rels" to """<Relationships xmlns="$pkg"><Relationship Id="rId1" Type="$office/worksheet" Target="worksheets/books.xml"/></Relationships>""",
            "xl/sharedStrings.xml" to """<sst xmlns="$ns"><si><t>Shared</t></si></sst>""",
            "xl/worksheets/untouched.xml" to """<worksheet xmlns="$ns"><sheetData/></worksheet>""",
            "xl/vbaProject.bin" to "macro data stays opaque",
            sheet to """<worksheet xmlns="$ns"><dimension ref="B2:J5"/><sheetData>
                <row r="2">$header</row>
                <row r="4" ht="27" customHeight="1">$data</row>
                <row r="5"><c r="B5" t="s"><v>0</v></c></row>
                </sheetData>$extra</worksheet>""",
        ) + parts
        val file = temp.newFile()
        ZipOutputStream(file.outputStream()).use { out ->
            for ((name, contents) in files) {
                out.putNextEntry(ZipEntry(name))
                out.write(contents.toByteArray())
                out.closeEntry()
            }
        }
        return file
    }

    private fun sha(file: File) = MessageDigest.getInstance("SHA-256").digest(file.readBytes())
        .joinToString("") { "%02x".format(it) }

    private fun assertOnlyWorksheetChanged(original: File, copy: File) {
        JavaZipSource(ZipFile(original)).use { a ->
            JavaZipSource(ZipFile(copy)).use { b ->
                assertEquals(a.entryNames, b.entryNames)
                for (name in a.entryNames - sheet) assertArrayEquals(name, a.read(name), b.read(name))
            }
        }
    }

    @Test fun onlyChangedTextAndMissingCellsAreWrittenWithRealCoordinates() {
        val source = book(extra = """<autoFilter ref="B2:J5"/><mergeCells><mergeCell ref="B5:D5"/></mergeCells>""")
        val target = WorkbookRecordWriter.inspect(source).single()
        assertEquals(listOf(3, 4), target.records.map { it.row })
        val initial = target.existingValues(3)
        assertEquals(mapOf(1 to "Shared", 2 to "44927", 3 to "", 5 to "2", 7 to "TRUE", 9 to "Old note"), initial)
        val values = initial + mapOf(1 to "=2+2 <作品>", 3 to "New\r\nAuthor", 9 to "")
        val copy = temp.newFile()
        val hash = sha(source)
        WorkbookRecordWriter.update(source, hash, copy, target, 3, values)
        assertEquals(hash, sha(source))
        assertOnlyWorksheetChanged(source, copy)
        val reopened = WorkbookRecordWriter.inspect(copy).single()
        assertEquals(values + (3 to "New\nAuthor"), reopened.existingValues(3))
        assertEquals(target.existingValues(4), reopened.existingValues(4))
        JavaZipSource(ZipFile(copy)).use { zip ->
            val xml = RecordParts(zip).xml(sheet)
            assertEquals("B2:J5", xml.child("autoFilter")!!.getAttribute("ref"))
            val row = xml.child("sheetData")!!.elements("row").single { it.getAttribute("r") == "4" }
            assertEquals("27", row.getAttribute("ht"))
            val cells = row.elements("c").associateBy { it.getAttribute("r") }
            assertEquals(listOf("B4", "C4", "D4", "F4", "H4", "J4"), cells.keys.toList())
            assertEquals("inlineStr", cells.getValue("B4").getAttribute("t"))
            assertEquals("2", cells.getValue("B4").getAttribute("s"))
            assertEquals("3", cells.getValue("C4").getAttribute("s"))
            assertFalse(cells.getValue("C4").hasAttribute("t"))
            assertEquals("1+1", cells.getValue("F4").child("f")!!.textContent)
            assertEquals("b", cells.getValue("H4").getAttribute("t"))
            assertEquals("4", cells.getValue("J4").getAttribute("s"))
            assertTrue(cells.getValue("J4").elements().isEmpty())
        }
    }

    @Test fun editingTitleWithPhotoPreservesExistingCoverAndUnspecifiedFields() {
        val seed = book()
        val source = temp.newFile()
        val jpeg = byteArrayOf(-1, -40, -1, -32, 7, -1, -39)
        WorkbookRecordWriter.append(seed, sha(seed), source, WorkbookRecordWriter.inspect(seed).single(),
            mapOf(1 to "Earlier", 3 to "Keep author"), jpeg)
        val target = WorkbookRecordWriter.inspect(source).single()
        val copy = temp.newFile()
        WorkbookRecordWriter.update(source, sha(source), copy, target, 5, mapOf(1 to "Revised"))
        assertOnlyWorksheetChanged(source, copy)
        val reopened = WorkbookRecordWriter.inspect(copy).single()
        assertEquals(target.existingValues(5) + (1 to "Revised"), reopened.existingValues(5))
        JavaZipSource(ZipFile(copy)).use { zip ->
            val note = (CommentImageScanner.scan(zip, "", "") as CommentScanResult.Success).workbook.comments.single()
            assertEquals(5, note.row)
            assertEquals(1, note.col)
            assertArrayEquals(jpeg, zip.read(note.mediaPaths.single()))
        }
    }

    private fun rejected(source: File, values: Map<Int, String>, row: Int = 3, hash: String = sha(source)) {
        val before = sha(source)
        val output = temp.newFile()
        assertThrows(RecordIssue::class.java) {
            val target = WorkbookRecordWriter.inspect(source).single()
            WorkbookRecordWriter.update(source, hash, output, target, row, values)
        }
        assertEquals(before, sha(source))
        assertEquals(0L, output.length())
    }

    @Test fun formulaRangesTypedValuesAndMergedOrLinkedTargetsStayIntact() {
        val edit = mapOf(1 to "Another")
        for (col in listOf(2, 5, 7)) rejected(book(), mapOf(col to "changed"))
        rejected(book(data = cells.replace("<f>", """<f t="array" ref="F4:J4">""")), mapOf(9 to "Changed"))
        rejected(book(extra = """<mergeCells><mergeCell ref="B4:C4"/></mergeCells>"""), edit)
        rejected(book(extra = """<mergeCells><mergeCell ref="bad"/></mergeCells>"""), edit)
        rejected(book(extra = """<hyperlinks><hyperlink ref="B4" location="Books!J4"/></hyperlinks>"""), edit)
        rejected(book(data = cells + """<c r="B4" t="s"><v>0</v></c>"""), edit)
    }

    @Test fun richTextMustNotBeFlattenedOrRemovedFromOtherFields() {
        val runs = """<r><rPr><b/></rPr><t>Keep</t></r><r><t> format</t></r>"""
        val source = book(data = cells.replace("<t>Old note</t>", runs),
            parts = mapOf("xl/sharedStrings.xml" to """<sst xmlns="$ns"><si>$runs</si></sst>"""))
        rejected(source, mapOf(1 to "Flattened"))
        rejected(source, mapOf(9 to "Flattened"))
        val output = temp.newFile()
        WorkbookRecordWriter.update(source, sha(source), output, WorkbookRecordWriter.inspect(source).single(),
            3, mapOf(3 to "Plain text"))
        assertOnlyWorksheetChanged(source, output)
        JavaZipSource(ZipFile(output)).use { zip ->
            val xml = RecordParts(zip).xml(sheet)
            assertEquals(2, xml.getElementsByTagNameNS("*", "r").length)
            assertEquals(1, xml.getElementsByTagNameNS("*", "b").length)
        }
    }

    @Test fun inertWorkbookProtectionSurvivesAppendThenEditWithoutChangingTheWorkbookPart() {
        for (xml in listOf(
            "<workbookProtection/>",
            """<workbookProtection lockStructure="0" lockWindows="false" lockRevision="0"/>""",
            """<workbookProtection lockStructure="false"/>""",
        )) {
            val original = book(workbookProtection = xml)
            val target = WorkbookRecordWriter.inspect(original).single()
            val added = temp.newFile()
            WorkbookRecordWriter.append(original, sha(original), added, target, mapOf(1 to "Added"), null)
            assertOnlyWorksheetChanged(original, added)
            val reopened = WorkbookRecordWriter.inspect(added).single()
            assertEquals("Added", reopened.existingValues(target.row)[1])
            val edited = temp.newFile()
            WorkbookRecordWriter.update(added, sha(added), edited, reopened, target.row, mapOf(1 to "Edited"))
            assertOnlyWorksheetChanged(original, edited)
            assertEquals("Edited", WorkbookRecordWriter.inspect(edited).single().existingValues(target.row)[1])
        }
    }

    @Test fun bothWritersRejectLocksPasswordsAndUnknownProtectionSettings() {
        for (xml in listOf(
            """<workbookProtection lockStructure="1"/>""",
            """<workbookProtection lockWindows="true"/>""",
            """<workbookProtection lockRevision="1" lockStructure="0"/>""",
            """<workbookProtection workbookPassword="1234" lockStructure="false"/>""",
            """<workbookProtection revisionsPassword="0000"/>""",
            """<workbookProtection workbookHashValue="AA=="/>""",
            """<workbookProtection lockStructure="unknown"/>""",
            """<workbookProtection newLock="false"/>""",
            """<workbookProtection><unknown/></workbookProtection>""",
            """<workbookProtection/><workbookProtection lockStructure="1"/>""",
        )) {
            val original = book(workbookProtection = xml)
            val values = mapOf(1 to "Change")
            rejected(original, values)
            val hash = sha(original)
            val copy = temp.newFile()
            val target = WorkbookRecordWriter.inspect(original).single()
            assertThrows(RecordIssue::class.java) {
                WorkbookRecordWriter.append(original, hash, copy, target, values, null)
            }
            assertEquals(hash, sha(original))
            assertEquals(0L, copy.length())
        }
    }

    @Test fun unsignedUnprotectedAndFreshSourcesOnly() {
        val edit = mapOf(1 to "Change")
        rejected(book(workbookProtection = """<workbookProtection lockStructure="1"/>"""), edit)
        rejected(book(extra = """<sheetProtection sheet="1"/>"""), edit)
        rejected(book(parts = mapOf("_xmlsignatures/sig1.xml" to "<sig/>")), edit)
        rejected(book(parts = mapOf("xl/vbaProjectSignature.bin" to "signature")), edit)
        val source = book()
        rejected(source, edit, hash = "stale")
        rejected(source, edit, row = 1)
        rejected(source, edit, row = 2)
        rejected(source, mapOf(1 to "Shared"))
        rejected(source, mapOf(1 to ""))
        rejected(source, mapOf(4 to "absent"))
        val before = sha(source)
        assertThrows(RecordIssue::class.java) {
            WorkbookRecordWriter.update(source, before, source, WorkbookRecordWriter.inspect(source).single(), 3, edit)
        }
        assertEquals(before, sha(source))
    }

    @Test fun tableCalculatedColumnsAreGuardedWithoutTouchingTheTablePart() {
        val table = """<table xmlns="$ns" ref="B2:J5"><tableColumns><tableColumn id="1"><calculatedColumnFormula>1</calculatedColumnFormula></tableColumn>""" +
            (2..9).joinToString("") { """<tableColumn id="$it"/>""" } + "</tableColumns></table>"
        val source = book(parts = mapOf(
            "xl/worksheets/_rels/books.xml.rels" to """<Relationships xmlns="$pkg"><Relationship Id="rId9" Type="$office/table" Target="../tables/table.xml"/></Relationships>""",
            "xl/tables/table.xml" to table,
        ))
        rejected(source, mapOf(1 to "Forbidden"))
        val output = temp.newFile()
        WorkbookRecordWriter.update(source, sha(source), output, WorkbookRecordWriter.inspect(source).single(),
            3, mapOf(3 to "Allowed"))
        assertOnlyWorksheetChanged(source, output)
    }
}
