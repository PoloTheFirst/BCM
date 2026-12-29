// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.core.excel

import com.bookcovermatcher.core.TestWorkbooks
import com.bookcovermatcher.core.TestWorkbooks.MAIN_NS
import com.bookcovermatcher.core.TestWorkbooks.R_NS
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WorkbookWriteSafetyTest {
    @get:Rule val temp = TemporaryFolder()
    private val writer = WorkbookRecordWriter
    private val sheetPath = "xl/worksheets/sheet1.xml"
    private val macro = byteArrayOf(17, 23, 4, -1)
    private val headings = listOf("Title", "Author", "Label")
    private val current = listOf("Old title", "Old author", "Old label")
    private val values = mapOf(0 to "New book", 1 to "New author", 2 to "New label")

    private fun text(ref: String, value: String) = """<c r="$ref" t="inlineStr"><is><t>$value</t></is></c>"""
    private fun cells(row: Int, labels: List<String>) =
        labels.mapIndexed { col, value -> text("${'A' + col}$row", value) }.joinToString("")

    private fun table(id: Int = 1, ref: String = "A1:C2", labels: List<String> = headings, type: String = "worksheet"): String {
        val columns = labels.mapIndexed { i, label -> """<tableColumn id="${i + 1}" name="$label"/>""" }.joinToString("")
        return """<table xmlns="$MAIN_NS" id="$id" name="Books$id" displayName="Books$id" ref="$ref" tableType="$type">
            <tableColumns count="3">$columns</tableColumns></table>"""
    }

    private fun fixture(
        tables: List<String> = emptyList(), before: String = "", attrs: String = "",
        body: String = cells(2, current), after: String = "", tail: String = "", note: Boolean = false,
    ): File {
        val extras = mutableMapOf(
            "xl/vbaProject.bin" to macro,
            "xl/sharedStrings.xml" to """<sst xmlns="$MAIN_NS"><si><t>Stored author</t></si></sst>""".toByteArray(),
        )
        var refs = ""
        var rels = ""
        for ((index, xml) in tables.withIndex()) {
            val id = index + 1
            extras["xl/tables/table$id.xml"] = xml.toByteArray()
            refs += """<tablePart r:id="rId$id"/>"""
            rels += """<Relationship Id="rId$id" Type="$R_NS/table" Target="../tables/table$id.xml"/>"""
        }
        if (tables.isNotEmpty()) {
            extras["xl/worksheets/_rels/sheet1.xml.rels"] = TestWorkbooks.sheetRels(null, null)
                .replace("</Relationships>", "$rels</Relationships>").toByteArray()
            refs = """<tableParts count="${tables.size}">$refs</tableParts>"""
        }
        val legacy = if (note) """<legacyDrawing r:id="rId2"/>""" else ""
        extras[sheetPath] = """<worksheet xmlns="$MAIN_NS" xmlns:r="$R_NS">$before<sheetData>
            <row r="1">${cells(1, headings)}</row><row r="2" $attrs>$body</row>$after
            </sheetData>$tail$legacy$refs</worksheet>""".toByteArray()
        val book = TestWorkbooks.xlsx("LIST", extra = extras,
            commentsXml = if (note) TestWorkbooks.comments(listOf("Editor"),
                TestWorkbooks.comment("C3", 0, "<t>Do not use</t>")) else null,
            vmlXml = if (note) TestWorkbooks.vml(TestWorkbooks.noteShape(2, 2)) else null)
        return temp.newFile().also { file ->
            ZipOutputStream(file.outputStream()).use { zip ->
                for (path in book.entryNames) {
                    zip.putNextEntry(ZipEntry(path))
                    zip.write(requireNotNull(book.read(path)))
                    zip.closeEntry()
                }
            }
        }
    }

    private fun sha(source: File) = MessageDigest.getInstance("SHA-256").digest(source.readBytes())
        .joinToString("") { "%02x".format(it) }

    private fun rejected(source: File, row: Int? = null, column: Int = 1) {
        val before = sha(source)
        val target = writer.inspect(source).single()
        val draft = if (row == null) values else mapOf(column to "Changed")
        assertThrows(RecordIssue::class.java) {
            writer.preflight(source, before, target, row, draft, null)
        }
        val output = temp.newFile()
        assertThrows(RecordIssue::class.java) {
            if (row == null) writer.append(source, before, output, target, values, null, includeExisting = true)
            else writer.update(source, before, output, target, row, mapOf(column to "Changed"))
        }
        assertEquals(0L, output.length())
        assertEquals(before, sha(source))
    }

    @Test fun preflightChecksExpansionAndEditingWithoutWritingOrGrantingConsent() {
        val source = fixture(listOf(table()), after = """<row r="3">${text("C3", "Retain")}</row>""")
        val target = writer.inspect(source).single()
        assertEquals(mapOf("C3" to "Retain"), target.includedCells)
        val before = sha(source)
        val files = temp.root.listFiles()!!.toSet()
        val draft = values.toMutableMap()
        val photo = TestWorkbooks.JPEG.copyOf()
        writer.preflight(source, before, target, null, draft, photo)
        writer.preflight(source, before, target, 1, mapOf(1 to "Edit"), null)
        assertEquals(files, temp.root.listFiles()!!.toSet())
        assertEquals(before, sha(source))
        assertEquals(target, writer.inspect(source).single())
        assertEquals(values, draft)
        assertArrayEquals(TestWorkbooks.JPEG, photo)
        val out = temp.newFile()
        assertThrows(RecordIssue::class.java) { writer.append(source, before, out, target, draft, photo) }
        assertEquals(0L, out.length())
        assertEquals(before, sha(source))
    }

    @Test fun preflightRejectsInvalidPhotosAndDraftsAndSubmitStillRechecksSource() {
        val source = fixture()
        val target = writer.inspect(source).single()
        val before = sha(source)
        assertThrows(RecordIssue::class.java) {
            writer.preflight(source, before, target, null, values, TestWorkbooks.PNG)
        }
        assertThrows(RecordIssue::class.java) {
            writer.preflight(source, before, target, null, headings.indices.associateWith { headings[it] }, null)
        }
        assertThrows(RecordIssue::class.java) {
            writer.preflight(source, before, target, 1, target.existingValues(1), null)
        }
        writer.preflight(source, before, target, null, values, null)
        writer.preflight(source, before, target, 1, values, null)
        val newer = fixture(attrs = """ht="23"""")
        val out = temp.newFile()
        assertThrows(RecordIssue::class.java) { writer.append(newer, before, out, target, values, null) }
        assertThrows(RecordIssue::class.java) { writer.update(newer, before, out, target, 1, values) }
        assertThrows(RecordIssue::class.java) { writer.preflight(newer, before, target, 1, values, null) }
        assertEquals(0L, out.length())
        assertEquals(before, sha(source))
    }

    @Test fun plainListsCannotAppendIntoUnmaterializedArrayResultsLinksOrNotes() {
        for (source in listOf(
            fixture(body = cells(2, current.take(2)) +
                """<c r="C2"><f t="array" ref="C2:C3">ROW(C2:C3)</f><v>2</v></c>"""),
            fixture(tail = """<hyperlinks><hyperlink ref="C3" location="LIST!A2"/></hyperlinks>"""),
            fixture(note = true),
        )) {
            assertNotNull(writer.inspect(source).single().appendProblem)
            rejected(source)
        }
    }

    @Test fun unsupportedTablesCannotBeEditedAsOneFlatCatalogue() {
        val more = listOf("Code", "Category", "Location")
        val second = """<row r="3">${cells(3, more)}</row><row r="4">${cells(4, listOf("T8", "Personal", "Tower"))}</row>"""
        val source = fixture(listOf(table(), table(2, "A3:C4", more)), after = second)
        assertEquals("Code", writer.inspect(source).single().existingValues(2)[0])
        rejected(source, 2, 0)
        rejected(source, 3, 2)
        rejected(fixture(listOf(table(type = "queryTable"))), 1)
    }

    @Test fun aSharedStringMissingFromThePreviewCannotBeOverwrittenAsBlank() {
        for (tables in listOf(emptyList(), listOf(table()))) {
            val source = fixture(tables, body = text("A2", "Old title") +
                """<c r="B2" t="s"><v> 0 </v></c>""" + text("C2", "Old label"))
            assertEquals("", writer.inspect(source).single().existingValues(1)[1])
            rejected(source, 1)
        }
    }

    @Test fun anAddressInTheWrongRowCannotBeDuplicatedOrSilentlyEdited() {
        for (tables in listOf(emptyList(), listOf(table()))) {
            val misplaced = fixture(tables, body = cells(2, current).replace("B2", "B3"))
            rejected(misplaced)
            val collision = fixture(tables, after = """<row r="3">${text("B2", "Another author")}</row>""")
            rejected(collision, 1)
        }
    }

    @Test fun hiddenAndZeroHeightRowsAndOnlyAffectedHiddenColumnsAreGuarded() {
        for (tables in listOf(emptyList(), listOf(table()))) {
            for (attr in listOf("""hidden="1"""", """collapsed="true"""", """ht="0" customHeight="1"""")) {
                rejected(fixture(tables, attrs = attr), 1)
                rejected(fixture(tables, after = """<row r="3" $attr/>"""))
            }
            rejected(fixture(tables, before = """<sheetFormatPr defaultRowHeight="15" zeroHeight="1"/>"""))
            val hidden = fixture(tables, before = """<cols><col min="2" max="2" hidden="1"/></cols>""")
            rejected(hidden)
            rejected(hidden, 1)
            val target = writer.inspect(hidden).single()
            val edited = temp.newFile()
            writer.update(hidden, sha(hidden), edited, target, 1, mapOf(2 to "Visible edit"))
            val added = temp.newFile()
            writer.append(edited, sha(edited), added, writer.inspect(edited).single(), mapOf(0 to "Another"), null)
            val reopened = writer.inspect(added).single()
            assertEquals("Old author", reopened.existingValues(1)[1])
            assertEquals("Visible edit", reopened.existingValues(1)[2])
            assertEquals("Another", reopened.existingValues(2)[0])
            JavaZipSource(ZipFile(added)).use { assertArrayEquals(macro, it.read("xl/vbaProject.bin")) }
        }
    }
}
