// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.core.excel

import com.bookcovermatcher.core.TestWorkbooks
import com.bookcovermatcher.core.TestWorkbooks.MAIN_NS
import com.bookcovermatcher.core.TestWorkbooks.R_NS
import com.bookcovermatcher.core.excel.comments.CatalogueReader
import com.bookcovermatcher.core.excel.comments.CommentImageScanner
import com.bookcovermatcher.core.excel.comments.CommentScanResult
import com.bookcovermatcher.core.excel.comments.SheetCells
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CatalogueAppendTest {
    @get:Rule val temp = TemporaryFolder()
    private val path = "xl/worksheets/sheet1.xml"
    private val table = "xl/tables/table1.xml"
    private val values = mapOf(1 to "New book", 2 to "Author")
    private val occupied = """<row r="128"><c r="V128" s="14" t="s"><v>0</v></c></row>"""
    private val headings = listOf("ジャンル", "ブック名", "作者", "出版日付", "出版年") + (6..24).map { "Field $it" }
    private fun text(ref: String, value: String) = """<c r="$ref" t="inlineStr"><is><t>$value</t></is></c>"""
    private fun sha(file: File) = MessageDigest.getInstance("SHA-256").digest(file.readBytes())
        .joinToString("") { "%02x".format(it) }

    private val originalImage = TestWorkbooks.JPEG + byteArrayOf(42, -1, -39)
    private val originalPath = "xl/media/previous.jpeg"
    private class Reservation(
        val cell: String? = "B128",
        val shape: String? = cell,
        val withFill: Boolean = true,
        val mediaPresent: Boolean = true,
        val external: Boolean = false,
        val duplicateShape: Boolean = false,
        val duplicateNote: Boolean = false,
    )

    private fun fixture(
        after: String = occupied, extra: String = "", note: String = "B2", secondTable: Boolean = false,
        reservation: Reservation? = null, tableEnd: Int = 127,
        rewrite: (String) -> String = { it },
    ): File {
        val header = headings.mapIndexed { i, label -> text(SheetCells.cellRef(0, i), label) }.joinToString("")
        val columns = headings.mapIndexed { i, label ->
            val formula = if (i == 4) "<calculatedColumnFormula>YEAR(D2)</calculatedColumnFormula>" else ""
            """<tableColumn id="${i + 1}" name="$label">$formula</tableColumn>"""
        }.joinToString("")
        val details = (2..127).joinToString("") {
            """<row r="$it">${text("B$it", "Item $it")}<c r="E$it" s="3"><f>YEAR(D$it)</f><v>2025</v></c></row>"""
        }
        val other = if (secondTable) """<Relationship Id="rId4" Type="$R_NS/table" Target="../tables/table2.xml"/>""" else ""
        val rels = TestWorkbooks.sheetRels("../comments1.xml", "../drawings/vmlDrawing1.vml")
            .replace("</Relationships>", """<Relationship Id="rId3" Type="$R_NS/table" Target="../tables/table1.xml"/>$other</Relationships>""")
        val notes = mutableListOf(TestWorkbooks.comment(note, 0, "<t>Keep</t>"))
        val shapes = mutableListOf(TestWorkbooks.noteShape(1, 1))
        val media = mutableMapOf("xl/media/image1.png" to TestWorkbooks.PNG)
        var imageLinks: String? = null
        if (reservation != null) {
            val (row, col) = requireNotNull(SheetCells.refToCell(note))
            shapes[0] = TestWorkbooks.noteShape(row, col)
            reservation.cell?.let {
                notes += TestWorkbooks.comment(it, 0, "<t/>")
                if (reservation.duplicateNote) notes += TestWorkbooks.comment(it, 0, "<t/>")
            }
            reservation.shape?.let {
                val (r, c) = requireNotNull(SheetCells.refToCell(it))
                val fill = if (reservation.withFill) """<v:fill type="frame" o:relid="oldImage"/>""" else ""
                shapes += TestWorkbooks.noteShape(r, c, fill, "_x0000_s1026")
                if (reservation.duplicateShape) shapes += TestWorkbooks.noteShape(r, c, fill, "_x0000_s1027")
            }
            if (reservation.withFill) {
                val links = TestWorkbooks.vmlRels("oldImage" to "../media/previous.jpeg")
                imageLinks = if (reservation.external) links.replace("""Target="../media/previous.jpeg"""",
                    """TargetMode="External" Target="https://example.invalid/previous.jpeg"""") else links
                if (reservation.mediaPresent) media[originalPath] = originalImage
            }
        }
        val book = TestWorkbooks.xlsx("LIST",
            commentsXml = TestWorkbooks.comments(listOf("Editor"), *notes.toTypedArray()),
            vmlXml = TestWorkbooks.vml(*shapes.toTypedArray()),
            vmlRelsXml = imageLinks,
            media = media,
            extra = mapOf(
                "[Content_Types].xml" to """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"/>""".toByteArray(),
                "xl/worksheets/_rels/sheet1.xml.rels" to rels.toByteArray(),
                "xl/sharedStrings.xml" to """<sst xmlns="$MAIN_NS"><si><t>Existing &amp; exact</t></si><si><t>Outside</t></si></sst>""".toByteArray(),
                "xl/vbaProject.bin" to byteArrayOf(0, 42, -1),
                table to """<table xmlns="$MAIN_NS" ref="A1:X$tableEnd" id="1" name="Books" displayName="Books">
                    <autoFilter ref="A1:X$tableEnd"/><tableColumns count="24">$columns</tableColumns></table>""".toByteArray(),
                path to """<worksheet xmlns="$MAIN_NS" xmlns:r="$R_NS"><dimension ref="A1:X999"/><sheetData>
                    <row r="1">$header</row>$details$after<row r="999"><c r="D999" t="s"><v>1</v></c></row>
                    </sheetData>$extra<conditionalFormatting sqref="B2:B128"/>
                    <dataValidations count="1"><dataValidation type="whole" sqref="D2:D128"/></dataValidations>
                    <hyperlinks><hyperlink ref="B3" location="LIST!V128"/></hyperlinks><legacyDrawing r:id="rId2"/>
                    <tableParts count="1"><tablePart r:id="rId3"/></tableParts></worksheet>""".toByteArray(),
            ))
        return temp.newFile().also { file ->
            ZipOutputStream(file.outputStream()).use { archive ->
                for (name in book.entryNames) {
                    archive.putNextEntry(ZipEntry(name))
                    val bytes = requireNotNull(book.read(name))
                    if (name.endsWith(".xml") || name.endsWith(".rels") || name.endsWith(".vml")) {
                        archive.write(rewrite(bytes.toString(Charsets.UTF_8)).toByteArray())
                    } else archive.write(bytes)
                    archive.closeEntry()
                }
            }
        }
    }

    @Test fun reviewedExpansionPreservesEveryAddressAndAddsOnlyTheRequestedRowAndCover() {
        val source = fixture()
        val before = sha(source)
        val target = WorkbookRecordWriter.inspect(source).single()
        assertNull(target.appendProblem)
        assertEquals(128, target.row)
        assertEquals(mapOf("V128" to "Existing & exact"), target.includedCells)
        val out = temp.newFile()
        WorkbookRecordWriter.append(source, before, out, target, values, TestWorkbooks.JPEG, includeExisting = true)
        assertEquals(before, sha(source))
        val reopened = WorkbookRecordWriter.inspect(out).single()
        assertEquals("Existing & exact", reopened.existingValues(127)[21])
        assertEquals("New book", reopened.existingValues(128)[1])
        assertTrue(reopened.includedCells.isEmpty())
        JavaZipSource(ZipFile(out)).use { zip ->
            val parts = RecordParts(zip)
            val root = parts.xml(path)
            val cells = root.child("sheetData")!!.elements("row").flatMap { it.elements("c") }
            fun cell(ref: String) = cells.single { it.getAttribute("r") == ref }
            assertEquals("s", cell("V128").getAttribute("t"))
            assertEquals("14", cell("V128").getAttribute("s"))
            assertEquals("0", cell("V128").textContent)
            assertEquals("1", cell("D999").textContent)
            assertEquals("YEAR(D127)", cell("E127").child("f")!!.textContent)
            assertEquals("YEAR(D129)", cell("E129").child("f")!!.textContent)
            assertEquals("3", cell("E129").getAttribute("s"))
            assertEquals("A1:X129", parts.xml(table).getAttribute("ref"))
            assertEquals("A1:X129", parts.xml(table).child("autoFilter")!!.getAttribute("ref"))
            assertEquals("LIST!V128", root.child("hyperlinks")!!.child("hyperlink")!!.getAttribute("location"))
            assertEquals("B2:B128", root.child("conditionalFormatting")!!.getAttribute("sqref"))
            assertEquals("D2:D128", root.child("dataValidations")!!.child("dataValidation")!!.getAttribute("sqref"))
            val notes = (CommentImageScanner.scan(zip, "", "") as CommentScanResult.Success).workbook.comments
            assertEquals("Keep", notes.single { it.row == 1 && it.col == 1 }.text)
            assertArrayEquals(TestWorkbooks.JPEG, zip.read(notes.single { it.row == 128 && it.col == 1 }.mediaPaths.single()))
            JavaZipSource(ZipFile(source)).use { prior ->
                for (name in listOf("xl/vbaProject.bin", "xl/sharedStrings.xml", "xl/media/image1.png"))
                    assertArrayEquals(prior.read(name), zip.read(name))
            }
        }
    }

    @Test fun reviewedCoverReservationSkipsThePictureOnlyRowAndRetainsBothNotes() {
        verifyReservation(withFill = true)
    }

    @Test fun reviewedCoverReservationAlsoPreservesAnEmptyNoteWithAMatchingPlainShape() {
        verifyReservation(withFill = false)
    }

    private fun verifyReservation(withFill: Boolean) {
        val source = fixture(after = "", reservation = Reservation(withFill = withFill))
        val before = sha(source)
        val target = WorkbookRecordWriter.inspect(source).single()
        assertNull(target.appendProblem)
        assertEquals(128, target.row)
        assertEquals(setOf("B128"), target.includedCovers)
        assertTrue(target.includedCells.isEmpty())
        WorkbookRecordWriter.preflight(source, before, target, null, values, TestWorkbooks.JPEG)
        assertEquals(before, sha(source))
        val out = temp.newFile()
        assertThrows(RecordIssue::class.java) {
            WorkbookRecordWriter.append(source, before, out, target, values, TestWorkbooks.JPEG)
        }
        for (forged in listOf(target.copy(includedCovers = emptySet()), target.copy(includedCovers = setOf("C128")),
            target.copy(row = 127), target.copy(includedCells = mapOf("B128" to "invented")))) {
            assertThrows(RecordIssue::class.java) {
                WorkbookRecordWriter.preflight(source, before, forged, null, values, TestWorkbooks.JPEG)
            }
            assertThrows(RecordIssue::class.java) {
                WorkbookRecordWriter.append(source, before, out, forged, values, TestWorkbooks.JPEG, includeExisting = true)
            }
        }
        assertEquals(0L, out.length())
        WorkbookRecordWriter.append(source, before, out, target, values, TestWorkbooks.JPEG, includeExisting = true)
        assertEquals(before, sha(source))
        val reopened = WorkbookRecordWriter.inspect(out).single()
        assertEquals("New book", reopened.existingValues(128)[1])
        assertTrue(reopened.includedCovers.isEmpty())
        assertTrue(reopened.includedCells.isEmpty())
        JavaZipSource(ZipFile(out)).use { zip ->
            val catalogue = requireNotNull(CatalogueReader.read(zip, path, "LIST"))
            assertEquals("Item 127", catalogue.recordAt(126)?.values?.get(1))
            assertTrue(catalogue.recordAt(127)?.values.orEmpty().all { it.isEmpty() })
            assertEquals("New book", catalogue.recordAt(128)?.values?.get(1))
            assertEquals("Author", catalogue.recordAt(128)?.values?.get(2))
            assertNull(catalogue.recordAt(998))
            val parts = RecordParts(zip)
            val sheet = parts.xml(path)
            val cells = sheet.child("sheetData")!!.elements("row").flatMap { it.elements("c") }
            assertFalse(cells.any { it.getAttribute("r") == "B128" })
            for (n in listOf(127, 129)) {
                val formula = cells.single { it.getAttribute("r") == "E$n" }
                assertEquals("YEAR(D$n)", formula.child("f")!!.textContent)
                assertEquals("3", formula.getAttribute("s"))
            }
            assertEquals("A1:X129", parts.xml(table).getAttribute("ref"))
            assertEquals("A1:X129", parts.xml(table).child("autoFilter")!!.getAttribute("ref"))
            val link = sheet.child("hyperlinks")!!.elements("hyperlink").single()
            assertEquals("B3", link.getAttribute("ref"))
            assertEquals("LIST!V128", link.getAttribute("location"))
            val notes = (CommentImageScanner.scan(zip, "", "") as CommentScanResult.Success).workbook.comments
            assertEquals(3, notes.size)
            assertEquals("Keep", notes.single { it.cell == "B2" }.text)
            val previous = notes.single { it.cell == "B128" }
            assertTrue(previous.text.isBlank())
            assertEquals(127, previous.vmlRow)
            assertEquals(1, previous.vmlCol)
            if (withFill) {
                assertEquals(originalPath, previous.mediaPaths.single())
                assertArrayEquals(originalImage, zip.read(originalPath))
            } else assertTrue(previous.mediaPaths.isEmpty())
            val newCover = notes.single { it.cell == "B129" }.mediaPaths.single()
            assertNotEquals(originalPath, newCover)
            assertArrayEquals(TestWorkbooks.JPEG, zip.read(newCover))
            JavaZipSource(ZipFile(source)).use { prior ->
                for (name in listOf("xl/vbaProject.bin", "xl/sharedStrings.xml", "xl/media/image1.png"))
                    assertArrayEquals(prior.read(name), zip.read(name))
            }
        }
    }

    @Test fun ambiguousOrUnsafeNotesCannotBeApprovedAsCoverReservations() {
        val cases = listOf(
            fixture("", reservation = Reservation(shape = null)),
            fixture("", reservation = Reservation(cell = null, shape = "B128")),
            fixture("", reservation = Reservation(shape = "B129")),
            fixture("", reservation = Reservation(mediaPresent = false)),
            fixture("", reservation = Reservation(external = true)),
            fixture("", reservation = Reservation(duplicateNote = true)),
            fixture("", reservation = Reservation(duplicateShape = true)),
            fixture("", reservation = Reservation(cell = "C128")),
            fixture("", note = "C128", reservation = Reservation()),
            fixture("", note = "B129", reservation = Reservation()),
            fixture("", extra = """<hyperlinks><hyperlink ref="B128" location="LIST!B2"/></hyperlinks>""",
                reservation = Reservation()),
            fixture("", extra = """<hyperlinks><hyperlink ref="B129" location="LIST!B2"/></hyperlinks>""",
                reservation = Reservation()),
        )
        for ((i, source) in cases.withIndex()) {
            val before = sha(source)
            val target = WorkbookRecordWriter.inspect(source).single()
            assertNotNull("Unsafe case $i", target.appendProblem)
            val out = temp.newFile()
            assertThrows(RecordIssue::class.java) {
                WorkbookRecordWriter.append(source, before, out, target, values, TestWorkbooks.JPEG, includeExisting = true)
            }
            assertEquals(0L, out.length())
            assertEquals(before, sha(source))
        }
    }

    @Test fun aFallbackOrAmbiguousCoverColumnCannotAuthorizeAnExistingNote() {
        val cases = listOf(
            fixture("", reservation = Reservation(cell = "A128")) { it.replace("ブック名", "Other") },
            fixture("", reservation = Reservation()) { it.replace("ブック名", "Subtitle") },
            fixture("", reservation = Reservation()) { it.replace("作者", "Title") },
            fixture("", reservation = Reservation()) { it.replace("ブック名", "Cover").replace("作者", "Image") },
            fixture("", reservation = Reservation(cell = "E128")) { it.replace("出版年", "Cover") },
        )
        for ((i, source) in cases.withIndex()) {
            assertNotNull("Unsafe heading $i", WorkbookRecordWriter.inspect(source).single().appendProblem)
        }
    }

    @Test fun aPartialOrAmbiguousDrawingCannotReserveARowEvenWithApproval() {
        val cases = listOf(
            """<legacyDrawing r:id="rId2"/>""" to "",
            """<legacyDrawing r:id="rId2"/>""" to """<legacyDrawing r:id="rId1"/>""",
            """Id="rId1" Type="$R_NS/comments"""" to """Id="rId2" Type="$R_NS/comments"""",
            "<text><t/></text>" to "",
            "<text><t/></text>" to "<text>Keep this</text>",
            "<text><t/></text>" to "<text><t/></text><text><t/></text>",
            "<text><t/></text>" to "<text><t/><t/></text>",
            """authorId="0"""" to """authorId="9"""",
            "_x0000_s1026" to "_x0000_s1025",
            "<x:Row>127" to "<x:Row>8</x:Row><x:Row>127",
            """<v:fill type="frame" o:relid="oldImage"/>""" to """<v:fill type="frame"/>""",
            """o:relid="oldImage"""" to """o:relid=""""",
            """o:relid="oldImage"""" to """o:relid="oldImage"/><v:fill o:relid="oldImage"""",
            "</xml>" to "",
        )
        for ((from, to) in cases) {
            val source = fixture("", reservation = Reservation()) { it.replace(from, to) }
            val target = WorkbookRecordWriter.inspect(source).single()
            assertNotNull("Unsafe replacement $from → $to", target.appendProblem)
            val out = temp.newFile()
            assertThrows(RecordIssue::class.java) {
                WorkbookRecordWriter.append(source, sha(source), out, target, values, null, includeExisting = true)
            }
            assertEquals(0L, out.length())
        }
    }

    @Test fun anEmptyRichTextNoteWithAPlainColourKeepsItsAddress() {
        val source = fixture("", reservation = Reservation()) {
            it.replace("<text><t/></text>", """<text><r><rPr><sz val="9"/></rPr><t/></r></text>""")
                .replace("""<v:fill type="frame" o:relid="oldImage"/>""", """<v:fill color2="ivory"/>""")
        }
        val target = WorkbookRecordWriter.inspect(source).single()
        assertNull(target.appendProblem)
        assertEquals(setOf("B128"), target.includedCovers)
        val out = temp.newFile()
        WorkbookRecordWriter.append(source, sha(source), out, target, values, TestWorkbooks.JPEG, includeExisting = true)
        assertEquals("New book", WorkbookRecordWriter.inspect(out).single().existingValues(128)[1])
    }

    @Test fun aLaterPictureDoesNotCauseAnAppendToSkipABlankGap() {
        val source = fixture("", reservation = Reservation(cell = "B129"))
        val target = WorkbookRecordWriter.inspect(source).single()
        assertNull(target.appendProblem)
        assertEquals(127, target.row)
        assertTrue(target.includedCovers.isEmpty())
        val out = temp.newFile()
        WorkbookRecordWriter.append(source, sha(source), out, target, values, null)
        JavaZipSource(ZipFile(out)).use { zip ->
            assertEquals("A1:X128", RecordParts(zip).xml(table).getAttribute("ref"))
            assertEquals("New book", CatalogueReader.read(zip, path, "LIST")?.recordAt(127)?.values?.get(1))
            val notes = (CommentImageScanner.scan(zip, "", "") as CommentScanResult.Success).workbook.comments
            assertArrayEquals(originalImage, zip.read(notes.single { it.cell == "B129" }.mediaPaths.single()))
        }
    }

    @Test fun anUnrelatedBlankRowInsideADeclaredTableStillEndsTheReadableCatalogue() {
        val source = fixture(after = """<row r="129">${text("B129", "Separate")}</row>""", tableEnd = 129)
        JavaZipSource(ZipFile(source)).use { zip ->
            val catalogue = requireNotNull(CatalogueReader.read(zip, path, "LIST"))
            assertEquals("Item 127", catalogue.recordAt(126)?.values?.get(1))
            assertNull(catalogue.recordAt(128))
            assertEquals(127, catalogue.truncation?.blankRow)
        }
    }

    @Test fun aLinkAttachedToAnOccupiedReviewedCellStaysAtItsOriginalAddress() {
        val source = fixture(extra = """<hyperlinks><hyperlink ref="V128" location="LIST!B2"/></hyperlinks>""")
        val target = WorkbookRecordWriter.inspect(source).single()
        assertNull(target.appendProblem)
        assertEquals(mapOf("V128" to "Existing & exact"), target.includedCells)
        val output = temp.newFile()
        WorkbookRecordWriter.append(source, sha(source), output, target, values, null, includeExisting = true)
        JavaZipSource(ZipFile(output)).use { zip ->
            val links = RecordParts(zip).xml(path).elements("hyperlinks").flatMap { it.elements("hyperlink") }
            assertEquals("LIST!B2", links.single { it.getAttribute("ref") == "V128" }.getAttribute("location"))
        }
    }

    @Test fun styledEmptyCellsAreReusedInPlaceWithoutConsentOrDuplicateCoordinates() {
        val blanks = (0..23).joinToString("") { """<c r="${SheetCells.cellRef(127, it)}" s="${it + 1}" t="n"/>""" }
        val source = fixture("""<row r="128" ht="36">$blanks${text("AA128", "Unrelated")}</row>""")
        val target = WorkbookRecordWriter.inspect(source).single()
        assertTrue(target.includedCells.isEmpty())
        assertEquals(127, target.row)
        val output = temp.newFile()
        WorkbookRecordWriter.append(source, sha(source), output, target, values, null)
        JavaZipSource(ZipFile(output)).use { zip ->
            val row = RecordParts(zip).xml(path).child("sheetData")!!.elements("row").single { it.getAttribute("r") == "128" }
            assertEquals("36", row.getAttribute("ht"))
            val cells = row.addressedCells(127)
            assertEquals(25, cells.size)
            for (i in 0..23) assertEquals((i + 1).toString(), cells.getValue(i).getAttribute("s"))
            assertEquals("New book", cells.getValue(1).textContent)
            assertEquals("YEAR(D128)", cells.getValue(4).child("f")!!.textContent)
            assertEquals("Unrelated", cells.getValue(26).textContent)
        }
    }

    @Test fun everyContiguousRowIncludingATitleIsDisclosedAndConsentCannotOverrideAnAlteredPlan() {
        val source = fixture(occupied + """<row r="129">${text("B129", "Adjacent")}<c r="D129"><v>234</v></c></row>""")
        val hash = sha(source)
        val target = WorkbookRecordWriter.inspect(source).single()
        assertEquals(129, target.row)
        assertEquals(mapOf("V128" to "Existing & exact", "B129" to "Adjacent", "D129" to "234"), target.includedCells)
        val output = temp.newFile()
        assertThrows(RecordIssue::class.java) { WorkbookRecordWriter.append(source, hash, output, target, values, null) }
        for (forged in listOf(target.copy(row = 127), target.copy(includedCells = emptyMap()),
            target.copy(includedCells = mapOf("V128" to "fake")), target.copy(bounds = null))) {
            assertThrows(RecordIssue::class.java) { WorkbookRecordWriter.append(source, hash, output, forged, values, null, true) }
        }
        assertThrows(RecordIssue::class.java) { WorkbookRecordWriter.append(source, "stale", output, target, values, null, true) }
        assertEquals(0L, output.length())
        WorkbookRecordWriter.append(source, hash, output, target, values, null, true)
        val reopened = WorkbookRecordWriter.inspect(output).single()
        assertEquals("Adjacent", reopened.existingValues(128)[1])
        assertEquals("New book", reopened.existingValues(129)[1])
        assertEquals(hash, sha(source))
    }

    @Test fun unsafeRangesAndUnreviewableRowsNeverWriteEvenWithConsent() {
        val cases = listOf(
            fixture("""<row r="128"><c r="C128"><f>SUM(D2:D127)</f><v>7</v></c></row>"""),
            fixture("""<row r="128"><c r="C128"><f>NOW()</f></c></row>"""),
            fixture("""<row r="128">${text("E128", "calculated")}</row>"""),
            fixture("""<row r="128">${text("B128", "one")}${text("B128", "two")}</row>"""),
            fixture(occupied.replace("<row ", """<row hidden="1" """)),
            fixture((128..136).joinToString("") { """<row r="$it">${text("C$it", "More")}</row>""" }),
            fixture(extra = """<mergeCells><mergeCell ref="U128:V128"/></mergeCells>"""),
            fixture(extra = """<hyperlinks><hyperlink ref="C129" location="LIST!B1"/></hyperlinks>"""),
            fixture(extra = """<hyperlinks><hyperlink ref="V128:V129" location="LIST!B1"/></hyperlinks>"""),
            fixture(extra = """<hyperlinks><hyperlink ref="U128" location="LIST!B1"/></hyperlinks>"""),
            fixture(note = "V128"), fixture(note = "B129"),
        )
        for (source in cases) {
            val target = WorkbookRecordWriter.inspect(source).single()
            assertNotNull(target.appendProblem)
            val output = temp.newFile()
            val hash = sha(source)
            assertThrows(RecordIssue::class.java) { WorkbookRecordWriter.append(source, hash, output, target, values, null, true) }
            assertEquals(0L, output.length())
            assertEquals(hash, sha(source))
        }
        val multiple = fixture(secondTable = true)
        val output = temp.newFile()
        assertThrows(RecordIssue::class.java) {
            val target = WorkbookRecordWriter.inspect(multiple).single()
            WorkbookRecordWriter.append(multiple, sha(multiple), output, target, values, null, true)
        }
        assertEquals(0L, output.length())
    }
}
