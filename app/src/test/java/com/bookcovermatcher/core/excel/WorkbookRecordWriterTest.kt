// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher.core.excel

import com.bookcovermatcher.core.excel.comments.CatalogueReader
import com.bookcovermatcher.core.excel.comments.CommentImageScanner
import com.bookcovermatcher.core.excel.comments.CommentScanResult
import com.bookcovermatcher.core.excel.comments.OoxmlRelationships
import com.bookcovermatcher.core.excel.comments.SheetCells
import com.bookcovermatcher.data.ImportResult
import com.bookcovermatcher.data.WorkbookLibrary
import com.bookcovermatcher.WorkbookRecordUi
import com.bookcovermatcher.data.StagedWorkbook
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WorkbookRecordWriterTest {
    @get:Rule val temp = TemporaryFolder()
    private val jpeg = byteArrayOf(-1, -40, -1, -32, 5, -1, -39)
    private val document = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private val rel = "http://schemas.openxmlformats.org/package/2006/relationships"
    private val ns = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private val path = "xl/worksheets/sheet1.xml"
    private val header = """<row r="2"><c r="B2" t="s"><v>0</v></c><c r="D2" t="inlineStr"><is><t>Author</t></is></c><c r="F2" t="inlineStr"><is><t>URL</t></is></c></row>"""
    private val row = """<row r="3"><c r="B3" t="inlineStr"><is><t>Old</t></is></c><c r="C3"><f>1+1</f><v>2</v></c></row>"""

    private fun workbook(rows: String = header + row, tail: String = "", extras: Map<String, String> = emptyMap()): File {
        val file = temp.newFile()
        val parts = mapOf(
            "[Content_Types].xml" to """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/$path" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/></Types>""",
            "_rels/.rels" to """<Relationships xmlns="$rel"><Relationship Id="rId1" Target="xl/workbook.xml" Type="$document/officeDocument"/></Relationships>""",
            "xl/workbook.xml" to """<workbook xmlns="$ns" xmlns:r="$document"><sheets><sheet name="Books" sheetId="1" r:id="rId1"/><sheet name="Hidden" sheetId="2" r:id="rId2" state="hidden"/></sheets></workbook>""",
            "xl/_rels/workbook.xml.rels" to """<Relationships xmlns="$rel"><Relationship Id="rId1" Type="$document/worksheet" Target="worksheets/sheet1.xml"/><Relationship Id="rId2" Type="$document/worksheet" Target="worksheets/sheet2.xml"/><Relationship Id="rId3" Type="$document/sharedStrings" Target="sharedStrings.xml"/></Relationships>""",
            "xl/sharedStrings.xml" to """<sst xmlns="$ns"><si><t>Title</t></si></sst>""",
            path to """<worksheet xmlns="$ns"><dimension ref="B2:F3"/><sheetData>$rows</sheetData>$tail</worksheet>""",
            "xl/worksheets/sheet2.xml" to """<worksheet xmlns="$ns"><sheetData>$header$row</sheetData></worksheet>""",
            "xl/media/old.png" to "existing picture",
        ) + extras
        ZipOutputStream(file.outputStream()).use { archive ->
            for ((name, text) in parts) {
                archive.putNextEntry(ZipEntry(name))
                archive.write(text.toByteArray())
                archive.closeEntry()
            }
        }
        return file
    }
    private fun digest(file: File) = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }

    private val printDrawing = "xl/drawings/vmlDrawing1.vml"
    private val printLinks = "xl/drawings/_rels/vmlDrawing1.vml.rels"
    private val printRef = """<legacyDrawingHF xmlns:r="$document" r:id="rId7"/>"""

    private fun printedBook(refs: String = printRef, extraLink: String = "") = workbook(
        tail = """<headerFooter><oddHeader>&amp;L&amp;G</oddHeader></headerFooter>$refs""",
        extras = mapOf(
            "xl/worksheets/_rels/sheet1.xml.rels" to """<Relationships xmlns="$rel">
                <Relationship Id="rId7" Type="$document/vmlDrawing" Target="../drawings/vmlDrawing1.vml"/>
                $extraLink</Relationships>""".trimIndent(),
            printDrawing to """<xml xmlns:v="urn:schemas-microsoft-com:vml" xmlns:o="urn:schemas-microsoft-com:office:office">
                <v:shape id="LH"><v:imagedata o:relid="rId1"/></v:shape></xml>""".trimIndent(),
            printLinks to """<Relationships xmlns="$rel"><Relationship Id="rId1" Type="$document/image" Target="../media/old.png"/></Relationships>""",
            "xl/vbaProject.bin" to "opaque macro bytes",
        ),
    )

    @Test fun printedLogoStaysSeparateAcrossCoverAppendsAndEdit() {
        val source = printedBook()
        val hash = digest(source)
        fun add(input: File, title: String): File {
            val target = WorkbookRecordWriter.inspect(input).single()
            val values = mapOf(1 to title)
            val out = temp.newFile()
            WorkbookRecordWriter.preflight(input, digest(input), target, null, values, jpeg)
            WorkbookRecordWriter.append(input, digest(input), out, target, values, jpeg)
            return out
        }
        fun verify(file: File, cells: List<String>) {
            JavaZipSource(ZipFile(file)).use { zip ->
                val sheet = RecordParts(zip).xml(path)
                val print = sheet.elements("legacyDrawingHF").single()
                assertEquals("rId7", print.getAttributeNS(document, "id"))
                assertEquals("Expected a separate worksheet note drawing", 1, sheet.elements("legacyDrawing").size)
                val notes = sheet.elements("legacyDrawing").single()
                assertTrue(sheet.elements().indexOf(notes) < sheet.elements().indexOf(print))
                val drawings = OoxmlRelationships.of(zip, path).filter { it.shortType == "vmldrawing" }
                assertEquals(2, drawings.size)
                val targets = drawings.associate { it.id to OoxmlRelationships.targetPath(path, it) }
                assertEquals(printDrawing, targets["rId7"])
                assertEquals("xl/drawings/vmlDrawing2.vml", targets[notes.getAttributeNS(document, "id")])
                JavaZipSource(ZipFile(source)).use { original ->
                    for (part in listOf(printDrawing, printLinks, "xl/media/old.png", "xl/vbaProject.bin", "xl/worksheets/sheet2.xml")) {
                        assertArrayEquals(part, original.read(part), zip.read(part))
                    }
                }
                val matches = WorkbookImageExtractor.extractAll(zip, CellRange.parse("A1:Z99")) { it.bytes }
                assertEquals(cells, matches.map { it.cell })
                matches.forEach { assertArrayEquals(jpeg, it.payload) }
            }
        }
        val first = add(source, "First")
        verify(first, listOf("B4"))
        val second = add(first, "Second")
        verify(second, listOf("B4", "B5"))
        val edited = temp.newFile()
        WorkbookRecordWriter.update(second, digest(second), edited, WorkbookRecordWriter.inspect(second).single(),
            3, mapOf(3 to "Edited author"))
        verify(edited, listOf("B4", "B5"))
        JavaZipSource(ZipFile(edited)).use { zip ->
            val table = CatalogueReader.read(zip, path, "Books")!!
            assertEquals("Old", table.recordAt(2)!!.values.first())
            assertEquals(listOf("First", "", "Edited author", ""), table.recordAt(3)!!.values)
            assertEquals("Second", table.recordAt(4)!!.values.first())
            assertTrue(zip.readText(path)!!.contains("<f>1+1</f>"))
        }
        assertEquals(hash, digest(source))
    }

    @Test fun ambiguousDrawingLinksBlockCoverWrites() {
        val worksheet = """<legacyDrawing xmlns:r="$document" r:id="rId7"/>"""
        val alias = """<Relationship Id="rId8" Type="$document/vmlDrawing" Target="../drawings/vmlDrawing1.vml"/>"""
        for (source in listOf(
            printedBook(""),
            printedBook(worksheet + printRef),
            printedBook(worksheet + printRef.replace("rId7", "rId8"), alias),
            printedBook(printRef.replace("rId7", "rId8")),
            printedBook(printRef + printRef),
        )) {
            val hash = digest(source)
            val sheet = WorkbookRecordWriter.inspect(source).single()
            val values = mapOf(1 to "New")
            val output = temp.newFile()
            assertThrows(RecordIssue::class.java) {
                WorkbookRecordWriter.preflight(source, hash, sheet, null, values, jpeg)
            }
            assertThrows(RecordIssue::class.java) {
                WorkbookRecordWriter.append(source, hash, output, sheet, values, jpeg)
            }
            assertEquals(0L, output.length())
            assertEquals(hash, digest(source))
        }
    }

    @Test fun roundTripGappedColumnsAndCoverPreservesOriginalAndReindexesBothVersions() {
        val source = workbook(tail = """<autoFilter ref="B2:F3"/>""")
        val hash = digest(source)
        val sheet = WorkbookRecordWriter.inspect(source).single()
        assertEquals(listOf("Title", "Column C", "Author", "URL"), sheet.fields.map { it.label })
        val values = sheet.initialValues("=A1+2 <新> & 🎨", "@writer", null, "https://example.org/?a&b")
        assertEquals(setOf(1, 3, 5), values.keys)
        val first = temp.newFile()
        WorkbookRecordWriter.append(source, hash, first, sheet, values, jpeg)
        assertEquals(hash, digest(source))
        val second = temp.newFile()
        val target = WorkbookRecordWriter.inspect(first).single()
        WorkbookRecordWriter.append(first, digest(first), second, target, mapOf(1 to "Second"), jpeg)
        val lib = temp.newFolder()
        val library = WorkbookLibrary(lib)
        for (file in listOf(first, second)) {
            val saved = file.inputStream().use { library.import(it, "Books.xlsx") } as ImportResult.Added
            assertEquals(digest(file), saved.workbook.sha256)
        }
        val reopened = WorkbookLibrary(lib)
        assertEquals(2, reopened.list().size)
        val saved = reopened.list().single { it.sha256 == digest(second) }
        JavaZipSource(ZipFile(reopened.fileOf(saved))).use { zip ->
            val table = CatalogueReader.read(zip, path, "Books")!!
            assertEquals("B2:F5", SheetCells.dimension(zip, path))
            assertEquals("Old", table.recordAt(2)!!.values.first())
            assertEquals(listOf(values[1], "", values[3], values[5]), table.recordAt(3)!!.values)
            assertEquals("Second", table.recordAt(4)!!.values.first())
            assertTrue(zip.readText(path)!!.contains("<f>1+1</f>"))
            assertTrue(zip.readText(path)!!.contains("""autoFilter ref="B2:F5""""))
            assertEquals("existing picture", zip.readText("xl/media/old.png"))
            JavaZipSource(ZipFile(source)).use { assertArrayEquals(it.read("xl/worksheets/sheet2.xml"), zip.read("xl/worksheets/sheet2.xml")) }
            val preview = (CommentImageScanner.scan(zip, "Books", "") as CommentScanResult.Success).workbook
            assertEquals(2, preview.imageCommentCount)
            val matches = WorkbookImageExtractor.extractAll(zip, CellRange.parse("A1:Z99")) { it.bytes }
            assertEquals(listOf("B4", "B5"), matches.map { it.cell })
            matches.forEach { assertArrayEquals(jpeg, it.payload) }
        }
    }

    @Test fun existingNotesAndExcelTableKeepTheirLinksOnAppend() {
        val source = workbook(
            tail = """<legacyDrawing xmlns:r="$document" r:id="rId2"/>""",
            extras = mapOf(
                "xl/worksheets/_rels/sheet1.xml.rels" to """
                    <Relationships xmlns="$rel">
                    <Relationship Id="rId1" Type="$document/comments" Target="../comments/comment1.xml"/>
                    <Relationship Id="rId2" Type="$document/vmlDrawing" Target="../drawings/commentsDrawing1.vml"/>
                    <Relationship Id="rId3" Type="$document/table" Target="../tables/table1.xml"/>
                    </Relationships>""".trimIndent(),
                "xl/tables/table1.xml" to """<table xmlns="$ns" ref="B2:F3"><autoFilter ref="B2:F3"/></table>""",
                "xl/comments/comment1.xml" to """<comments xmlns="$ns"><authors><author>Existing</author></authors><commentList><comment ref="B3" authorId="0"><text><t>Keep</t></text></comment></commentList></comments>""",
                "xl/drawings/commentsDrawing1.vml" to """<xml xmlns:v="urn:schemas-microsoft-com:vml" xmlns:x="urn:schemas-microsoft-com:office:excel"><v:shape id="_x0000_s1025"><x:ClientData ObjectType="Note"><x:Row>2</x:Row><x:Column>1</x:Column></x:ClientData></v:shape></xml>""",
            ),
        )
        val sheet = WorkbookRecordWriter.inspect(source).single()
        val copy = temp.newFile()
        WorkbookRecordWriter.append(source, digest(source), copy, sheet, mapOf(1 to "New"), jpeg)
        JavaZipSource(ZipFile(copy)).use { zip ->
            val preview = (CommentImageScanner.scan(zip, "Books", "") as CommentScanResult.Success).workbook
            assertEquals("Keep", preview.comments.first().text)
            assertEquals("Existing", preview.comments.first().author)
            assertEquals("BCM", preview.comments.last().author)
            assertEquals("B4", WorkbookImageExtractor.plan(zip, CellRange.parse("A1:Z99")).comments.single().cell)
            val table = zip.readText("xl/tables/table1.xml")!!
            assertEquals(2, Regex("B2:F4").findAll(table).count())
        }
    }

    @Test fun emptyAndHeaderOnlySheetsAcceptTextWithoutAPhoto() {
        for (rows in listOf("", header)) {
            val source = workbook(rows)
            val sheet = WorkbookRecordWriter.inspect(source).single()
            assertEquals(rows.isEmpty(), sheet.starter)
            val copy = temp.newFile()
            WorkbookRecordWriter.append(source, digest(source), copy, sheet, mapOf(sheet.title!!.column to "Record"), null)
            JavaZipSource(ZipFile(copy)).use { zip ->
                assertEquals("Record", CatalogueReader.read(zip, path, "Books")!!.records.single().values.first())
                assertFalse(zip.contains("xl/comments1.xml"))
            }
        }
    }

    @Test fun compactTitleListsKeepTheirRealColumnsAndAcceptAFirstOrSubsequentRecord() {
        for (pair in listOf(false, true)) for (hasRecord in listOf(false, true)) {
            val headings = if (pair) {
                """<row r="2"><c r="B2" t="inlineStr"><is><t>著者</t></is></c><c r="D2" t="inlineStr"><is><t>書名</t></is></c></row>"""
            } else {
                """<row r="2"><c r="D2" t="s"><v>0</v></c></row>"""
            }
            val source = workbook(headings + if (hasRecord) """<row r="3"><c r="D3" t="inlineStr"><is><t>Before</t></is></c></row>""" else "")
            val sheet = WorkbookRecordWriter.inspect(source).single()
            assertEquals(if (hasRecord) 3 else 2, sheet.row)
            assertEquals(3, sheet.title!!.column)
            val values = sheet.initialValues("After", "A writer", null, null)
            assertEquals("After", values[3])
            assertEquals(if (pair) "A writer" else null, values[1])
            val output = temp.newFile()
            WorkbookRecordWriter.append(source, digest(source), output, sheet, values, jpeg)
            JavaZipSource(ZipFile(output)).use { zip ->
                val table = CatalogueReader.read(zip, path, sheet.sheet.name)!!
                assertEquals(if (hasRecord) 2 else 1, table.records.size)
                assertEquals("After", table.records.last().value(table.titleField!!))
                if (hasRecord) assertEquals("Before", table.records.first().value(table.titleField!!))
                assertEquals("D${sheet.row + 1}", WorkbookImageExtractor.plan(zip, CellRange.parse("A1:Z99")).comments.single().cell)
            }
        }
    }

    @Test fun compactDetectionDoesNotPromoteCaptionsOrAmbiguousHeadings() {
        fun cell(ref: String, value: String) = """<c r="$ref" t="inlineStr"><is><t>$value</t></is></c>"""
        val values = """<row r="2">${cell("B2", "Sample")}</row>"""
        for (headings in listOf(
            cell("B1", "cover"), cell("B1", "Subtitle"), cell("B1", "Title") + cell("D1", "書名"),
            cell("B1", "A note") + cell("C1", "Caption"), cell("A1", "Title"),
        )) {
            val source = workbook("""<row r="1">$headings</row>$values""")
            assertThrows(RecordIssue::class.java) { WorkbookRecordWriter.inspect(source) }
        }
    }

    @Test fun titleLinkSharesCoverCellAndSurvivesRenameWithoutNewColumns() {
        val source = workbook(header.replace(">URL<", ">Notes<") + row, "<pageMargins/>",
            mapOf("xl/vbaProject.bin" to "opaque macro bytes"))
        val sheet = WorkbookRecordWriter.inspect(source).single()
        val link = requireNotNull(TitleLink.parse("https://shop.example.org/台湾?a=1&b=2#cover"))
        val values = mapOf(1 to "=Literal & Title")
        val before = digest(source)
        WorkbookRecordWriter.preflight(source, before, sheet, null, values, jpeg, link)
        val output = temp.newFile()
        WorkbookRecordWriter.append(source, before, output, sheet, values, jpeg, titleLink = link)
        assertEquals(before, digest(source))
        val saved = WorkbookRecordWriter.inspect(output).single()
        assertEquals(sheet.fields, saved.fields)
        assertEquals(sheet.records, saved.records.dropLast(1))
        assertEquals(values[1], saved.existingValues(3)[1])
        assertEquals(link.url, saved.records.last().links.getValue(1).target)
        assertFalse(saved.records.last().links.getValue(1).internal)
        JavaZipSource(ZipFile(output)).use { zip ->
            val root = RecordParts(zip).xml(path)
            assertEquals("B4", root.child("hyperlinks")!!.child("hyperlink")!!.getAttribute("ref"))
            assertTrue(root.elements().indexOf(root.child("hyperlinks")) < root.elements().indexOf(root.child("pageMargins")))
            assertEquals("opaque macro bytes", zip.readText("xl/vbaProject.bin"))
        }
        val renamed = temp.newFile()
        WorkbookRecordWriter.update(output, digest(output), renamed, saved, 3, mapOf(1 to "Corrected"))
        val reread = WorkbookRecordWriter.inspect(renamed).single()
        assertEquals("Corrected", reread.existingValues(3)[1])
        assertEquals(link.url, reread.records.last().links.getValue(1).target)
    }

    @Test fun keepsEarlierHyperlinksAndRefusesOccupiedDestinations() {
        fun book(ref: String) = workbook(header.replace(">URL<", ">Notes<") + row,
            """<hyperlinks><hyperlink ref="$ref" location="Books!B2"/></hyperlinks>""")
        val source = book("B3")
        val sheet = WorkbookRecordWriter.inspect(source).single()
        val output = temp.newFile()
        val link = requireNotNull(TitleLink.parse("https://shop.example.org/item"))
        val values = mapOf(1 to "New")
        WorkbookRecordWriter.append(source, digest(source), output, sheet, values, null, titleLink = link)
        val records = WorkbookRecordWriter.inspect(output).single().records
        assertEquals("Books!B2", records.first().links.getValue(1).target)
        assertEquals(link.url, records.last().links.getValue(1).target)
        for (blocked in listOf(book("B3:B4"), workbook())) {
            val target = WorkbookRecordWriter.inspect(blocked).single()
            assertThrows(RecordIssue::class.java) {
                WorkbookRecordWriter.preflight(blocked, digest(blocked), target, null, values, null, link)
            }
        }
    }

    @Test fun sourcePreviewFollowsSheetSelectionAndNeverAddsAnUnmappedValue() {
        val file = workbook()
        val mapped = WorkbookRecordWriter.inspect(file).single()
        val other = mapped.copy(fields = mapped.fields.dropLast(1))
        val url = "https://Shop.Example.org/private?page=2#hidden"
        val draft = WorkbookRecordUi(
            source = StagedWorkbook(file, "Example.xlsx", file.length(), digest(file)),
            copyName = "Copy.xlsx", sheets = listOf(mapped, other), cover = null,
            sourceLink = TitleLink.parse(url),
        )
        assertNull(draft.unmappedSourceHost)
        assertNull(draft.titleLink)
        assertEquals(url, mapped.initialValues(null, null, null, url)[5])
        assertTrue(other.initialValues(null, null, null, url).isEmpty())
        val switched = draft.copy(selected = 1)
        assertEquals("shop.example.org", switched.unmappedSourceHost)
        assertEquals(switched.unmappedSourceHost, switched.copy(cloudReview = true).unmappedSourceHost)
        assertEquals(url, switched.copy(cloudReview = true).titleLink?.url)
        assertEquals("shop.example.org", switched.titleLink.toString())
        assertNull(draft.titleLinkCell)
        assertEquals("B4", switched.titleLinkCell)
        assertEquals("B4", switched.copy(cloudReview = true).titleLinkCell)
        assertEquals("B132", switched.copy(sheets = listOf(mapped, other.copy(row = 131))).titleLinkCell)
        assertNull(switched.copy(editRow = 3).titleLinkCell)
        assertNull(switched.copy(editRow = 3).titleLink)
        assertNull(switched.copy(sheets = listOf(other.copy(fields = other.fields.drop(1))), selected = 0).titleLink)
        for (invalid in listOf(null, "bad link", "https://reader@example.org", "file://example.org/x", "javascript:alert(1)", "https://example.org/" + "a".repeat(2050))) {
            assertNull(TitleLink.parse(invalid))
        }
    }

    @Test fun onlyOtherChangedSheetsRequireConfirmationBeforeSaving() {
        val file = workbook()
        val sheet = WorkbookRecordWriter.inspect(file).single()
        val another = sheet.copy(sheet = sheet.sheet.copy(name = "Reading list", partPath = "xl/worksheets/sheet2.xml"))
        val initial = mapOf(0 to mapOf(1 to "Product title"), 1 to mapOf(1 to "Product title"))
        val draft = WorkbookRecordUi(
            source = StagedWorkbook(file, "Example.xlsx", file.length(), digest(file)),
            copyName = "Copy.xlsx", sheets = listOf(sheet, another),
            drafts = initial, initialValues = initial, cover = null, progress = null,
        )
        assertTrue(draft.otherEditedSheets.isEmpty())
        val edited = draft.copy(drafts = initial + (0 to mapOf(1 to "Corrected")))
        assertTrue(edited.otherEditedSheets.isEmpty())
        val switched = edited.copy(selected = 1)
        assertEquals(listOf("Books"), switched.otherEditedSheets)
        assertEquals("Corrected", switched.copy(selected = 0).values[1])
        val restored = switched.copy(drafts = initial + (0 to mapOf(1 to "Product title", 3 to "")))
        assertTrue(restored.otherEditedSheets.isEmpty())
    }

    @Test fun rejectBadInputAndStaleOrProtectedSheetsWithoutChangingEitherFile() {
        for (tail in listOf("", "<sheetProtection sheet=\"1\"/>", """<mergeCells><mergeCell ref="B3:B4"/></mergeCells>""")) {
            val source = workbook(tail = tail)
            val hash = digest(source)
            val sheet = WorkbookRecordWriter.inspect(source).single()
            assertNotNull(sheet.validate(mapOf(3 to "No title")))
            assertNotNull(sheet.validate(mapOf(1 to "Legal", 4 to "Column E is absent")))
            assertNotNull(sheet.validate(mapOf(1 to "bad\u0000")))
            assertNotNull(sheet.validate(mapOf(1 to "Z".repeat(32768))))
            val output = temp.newFile()
            assertThrows(RecordIssue::class.java) {
                WorkbookRecordWriter.append(source, if (tail.isEmpty()) "stale" else hash, output, sheet, mapOf(1 to "New"), null)
            }
            assertEquals(hash, digest(source))
            assertEquals(0L, output.length())
        }
    }

    @Test fun rejectPivotSignatureAndRowsBelowTheFirstTable() {
        val pivot = """<Relationships xmlns="$rel"><Relationship Id="rId1" Type="$document/pivotTable" Target="../pivotTables/pivotTable1.xml"/></Relationships>"""
        for (source in listOf(
            workbook(extras = mapOf("_xmlsignatures/sig.xml" to "<sig/>")),
            workbook(extras = mapOf("xl/worksheets/_rels/sheet1.xml.rels" to pivot)),
            workbook(header + row + """<row r="9"><c r="B9"><v>2</v></c></row>"""),
        )) assertThrows(RecordIssue::class.java) { WorkbookRecordWriter.inspect(source) }
    }
}
