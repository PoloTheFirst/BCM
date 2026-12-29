// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.core.excel

import com.bookcovermatcher.core.excel.comments.CatalogueReader
import com.bookcovermatcher.core.excel.comments.OoxmlRelationships
import com.bookcovermatcher.core.excel.comments.SheetCells
import com.bookcovermatcher.core.excel.comments.VmlNoteParser
import org.w3c.dom.Element

// A short, contiguous extension can be reviewed cell by cell. Never jump across a blank row,
// shift a footer or try to rewrite references in macros, drawings, defined names or formulas.
private const val MAX_INCLUDED_ROWS = 8
private const val MAX_INCLUDED_CELLS = 32
private const val TOO_LARGE = "Too much data follows the table to review safely. Make space in Excel first."

private const val REL_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
private const val VML_NS = "urn:schemas-microsoft-com:vml"
private const val EXCEL_NS = "urn:schemas-microsoft-com:office:excel"
private const val OFFICE_NS = "urn:schemas-microsoft-com:office:office"

/**
 * A scanner may recover a partial drawing. A write must prove the sheet references one complete
 * drawing, with one empty comment and one unambiguous note at the same address. Keep this cache
 * separate from the parts rendered by the writer.
 */
internal fun reservedCoverRows(
    zip: ZipSource, path: String, column: Int?, candidates: Set<Int>, parts: RecordParts = RecordParts(zip),
): Set<Int> {
    if (column == null || candidates.isEmpty()) return emptySet()
    val rels = OoxmlRelationships.of(zip, path)
    val comments = rels.singleOrNull { it.shortType == "comments" } ?: return emptySet()
    val drawing = rels.singleOrNull { it.shortType == "vmldrawing" } ?: return emptySet()
    if (rels.any { it.id.isBlank() } || rels.distinctBy { it.id }.size != rels.size) return emptySet()
    val commentsPath = OoxmlRelationships.targetPath(path, comments) ?: return emptySet()
    val drawingPath = OoxmlRelationships.targetPath(path, drawing) ?: return emptySet()
    return try {
        val links = parts.xml(OoxmlRelationships.relsPathOf(path))
        if (links.elements("Relationship").size != rels.size) return emptySet()
        val sheet = parts.xml(path)
        val legacy = sheet.elements("legacyDrawing").singleOrNull() ?: return emptySet()
        if (legacy.namespaceURI != sheet.namespaceURI || legacy.getAttributeNS(REL_NS, "id") != drawing.id)
            return emptySet()
        val root = parts.xml(commentsPath)
        if (root.localName != "comments" || root.namespaceURI != sheet.namespaceURI) return emptySet()
        val authors = root.elements("authors").singleOrNull()?.elements("author") ?: return emptySet()
        val list = root.elements("commentList").singleOrNull() ?: return emptySet()
        val notes = list.elements("comment")
        if (list.namespaceURI != root.namespaceURI ||
            notes.size != root.getElementsByTagNameNS("*", "comment").length) return emptySet()
        val byCell = notes.groupBy { SheetCells.refToCell(it.getAttribute("ref")) }
        val matches = candidates.filter { row ->
            val note = byCell[row to column]?.singleOrNull() ?: return@filter false
            val author = note.getAttribute("authorId").toIntOrNull() ?: return@filter false
            note.getAttribute("ref") == SheetCells.cellRef(row, column) && author in authors.indices &&
                note.namespaceURI == root.namespaceURI && note.hasEmptyText()
        }
        if (matches.isEmpty()) return emptySet()
        val vml = parts.xml(drawingPath)
        val shapes = vml.elements("shape")
        if (vml.localName != "xml" || shapes.size != vml.getElementsByTagNameNS("*", "shape").length)
            return emptySet()
        val ids = shapes.groupingBy { it.getAttribute("id") }.eachCount()
        val byRow = shapes.mapNotNull { shape ->
            val clients = shape.elements("ClientData")
            if (clients.none { it.getAttribute("ObjectType").equals("Note", true) }) return@mapNotNull null
            val client = clients.singleOrNull() ?: return emptySet()
            if (client.namespaceURI != EXCEL_NS || shape.namespaceURI != VML_NS) return emptySet()
            fun coordinate(name: String): Int? = client.elements(name).singleOrNull()
                ?.takeIf { it.namespaceURI == EXCEL_NS && shape.getElementsByTagNameNS("*", name).length == 1 }
                ?.textContent?.trim()?.toIntOrNull()
            val row = coordinate("Row") ?: return emptySet()
            val col = coordinate("Column") ?: return emptySet()
            if (col == column) row to shape else null
        }.groupBy({ it.first }, { it.second })
        val media by lazy {
            parts.xml(OoxmlRelationships.relsPathOf(drawingPath))
            OoxmlRelationships.of(zip, drawingPath).groupBy { it.id }
        }
        val verified = mutableMapOf<String, Boolean>()
        matches.filterTo(linkedSetOf()) { row ->
            val shape = byRow[row]?.singleOrNull() ?: return@filterTo false
            val id = shape.getAttribute("id")
            if (id.isBlank() || ids[id] != 1 || shape.elements("textbox").any { it.textContent.isNotBlank() })
                return@filterTo false
            shape.hasSafeFill { relId ->
                val image = media[relId]?.singleOrNull() ?: return@hasSafeFill false
                val file = OoxmlRelationships.targetPath(drawingPath, image) ?: return@hasSafeFill false
                image.shortType == "image" && file.startsWith("xl/media/") &&
                    verified.getOrPut(file) { ImageMime.sniff(zip.read(file)) != null }
            }
        }
    } catch (_: RecordIssue) {
        emptySet()
    } catch (_: org.xml.sax.SAXException) {
        emptySet()
    }
}

private fun Element.hasEmptyText(): Boolean {
    if (textContent.isNotBlank()) return false
    val text = elements().singleOrNull() ?: return false
    if (text.localName != "text" || text.namespaceURI != namespaceURI) return false
    val children = text.elements()
    fun Element.isText() = localName == "t" && namespaceURI == text.namespaceURI && elements().isEmpty()
    if (children.singleOrNull()?.isText() == true) return true
    return children.all { run ->
        run.localName == "r" && run.namespaceURI == namespaceURI &&
            run.elements("t").singleOrNull()?.isText() == true &&
            run.elements().all { it.localName == "t" || it.localName == "rPr" }
    }
}

/** A plain colour or no fill is allowed. A picture fill needs exactly one working relationship. */
private fun Element.hasSafeFill(verifiedImage: (String) -> Boolean): Boolean {
    val fills = elements().filter { it.localName == "fill" || it.localName == "imagedata" }
    if (fills.size != getElementsByTagNameNS("*", "fill").length + getElementsByTagNameNS("*", "imagedata").length)
        return false
    if (fills.isEmpty()) return true
    val fill = fills.singleOrNull() ?: return false
    if (fill.namespaceURI != VML_NS) return false
    val refs = (0 until fill.attributes.length).map { fill.attributes.item(it) }
        .filter { it.localName.lowercase() in setOf("src", "relid", "id") }
    if (refs.isEmpty()) return fill.localName == "fill" && fill.getAttribute("type") in setOf("", "solid")
    val ref = refs.singleOrNull() ?: return false
    return ((ref.namespaceURI == OFFICE_NS && ref.localName == "relid") ||
        (ref.namespaceURI == REL_NS && ref.prefix == "r" && ref.localName == "id")) &&
        ref.nodeValue.isNotBlank() && verifiedImage(ref.nodeValue)
}

/** A blocked append must not prevent editing existing records in this table. */
internal fun RecordSheet.planAppend(zip: ZipSource, parts: RecordParts, shared: List<String>): RecordSheet {
    return try {
        val worksheet = parts.xml(sheet.partPath)
        val data = worksheet.elements("sheetData").singleOrNull() ?: throw RecordIssue("Cannot identify worksheet data.")
        val rows = data.elements("row")
        val numbers = rows.map { it.getAttribute("r").toIntOrNull() ?: 0 }
        requireRecord(numbers.all { it in 1..1_048_576 } && numbers.zipWithNext().all { it.first < it.second },
            "This worksheet has ambiguous row addresses.")
        val table = bounds
        if (table == null) {
            // Plain lists can have array results, links and notes without a destination row in sheetData.
            requireRecord(worksheet.child("tableParts") == null, "This worksheet has an unsupported table layout.")
            requireRecord((numbers.lastOrNull() ?: 0) <= row && (!starter || rows.isEmpty()),
                "There are other rows below this catalogue. Choose a continuous sheet with space at the end.")
            worksheet.checkVisibleRow(row, null)
            val extension = CellRange(if (starter) header else row, row, fields.first().column, fields.last().column)
            extension.checkReferences(worksheet, zip, sheet.partPath, emptySet(), emptySet(), parts)
            return this
        }
        val area = table.range
        val included = linkedMapOf<String, String>()
        val covers = linkedSetOf<String>()
        val reserved = reservedCoverRows(zip, sheet.partPath, reservationColumn,
            (row until row + MAX_INCLUDED_ROWS).toSet(), parts)
        var next = row
        while (true) {
            requireRecord(next < SheetCells.MAX_ROWS && next - header <= CatalogueReader.MAX_RECORDS,
                "This table has reached the supported row limit.")
            val index = numbers.binarySearch(next + 1)
            val candidate = rows.getOrNull(index)
            worksheet.checkVisibleRow(next, candidate)
            val cells = candidate?.addressedCells(next).orEmpty().filter { (col, cell) ->
                col in area.c1..area.c2 && !cell.isStyleOnly()
            }
            if (cells.isEmpty()) {
                if (next !in reserved) break
                covers.add(SheetCells.cellRef(next, coverColumn))
                requireRecord(included.size + covers.size <= MAX_INCLUDED_CELLS, TOO_LARGE)
                next++
                continue
            }
            requireRecord(next - row < MAX_INCLUDED_ROWS &&
                included.size + covers.size + cells.size <= MAX_INCLUDED_CELLS, TOO_LARGE)
            val values = cells.mapValues { (column, cell) ->
                val address = SheetCells.cellRef(next, column)
                requireRecord(column !in table.formulas, "$address is in a calculated column. Make space in Excel.")
                cell.reviewValue(shared).also { included[address] = it }
            }
            requireRecord(fields.any { values[it.column]?.trim() != it.name.trim() },
                "Row ${next + 1} repeats the headings. Keep the catalogues separate.")
            next++
        }
        val extension = CellRange(row, next, area.c1, area.c2)
        extension.checkReferences(worksheet, zip, sheet.partPath, included.keys, covers, parts)
        copy(row = next, includedCells = included, includedCovers = covers)
    } catch (e: RecordIssue) {
        copy(appendProblem = e.message)
    } catch (_: InvalidRangeException) {
        copy(appendProblem = "A worksheet range is invalid. Make space in Excel before adding a record.")
    } catch (_: org.xml.sax.SAXException) {
        copy(appendProblem = "Cannot verify the worksheet notes. Check this workbook in Excel.")
    }
}

private val visibleFlags = setOf("", "0", "false")

internal fun Element.checkVisibleRow(index: Int, row: Element?) {
    val hiddenDefault = child("sheetFormatPr")?.getAttribute("zeroHeight").orEmpty() !in visibleFlags
    val hidden = row?.getAttribute("hidden").orEmpty()
    val height = row?.getAttribute("ht").orEmpty()
    requireRecord(hidden in visibleFlags && (!hiddenDefault || hidden.isNotEmpty()) &&
        row?.getAttribute("collapsed").orEmpty() in visibleFlags &&
        (height.isEmpty() || height.toDoubleOrNull()?.let { it.isFinite() && it > 0 } == true),
        "Row ${index + 1} is hidden. Unhide it in Excel before writing.")
}

/** Only fields this operation writes are relevant. Other columns may be hidden intentionally. */
internal fun Element.checkVisibleFields(fields: Set<Int>) {
    for (group in elements("cols")) for (column in group.elements("col")) {
        if (column.getAttribute("hidden") in visibleFlags && column.getAttribute("width").toDoubleOrNull() != 0.0)
            continue
        val first = column.getAttribute("min").toIntOrNull()
        val last = column.getAttribute("max").toIntOrNull()
        requireRecord(first != null && last != null && first in 1..last && last <= 16_384 &&
            fields.none { it + 1 in first..last }, "Unhide the selected columns in Excel before writing.")
    }
}

internal fun Element.addressedCells(row: Int): java.util.SortedMap<Int, Element> {
    val result = sortedMapOf<Int, Element>()
    var previous = -1
    for (cell in elements()) {
        val at = SheetCells.refToCell(cell.getAttribute("r"))
        requireRecord(cell.localName == "c" && cell.namespaceURI == namespaceURI && at != null &&
            at.first == row && at.second in (previous + 1)..16383,
            "Row ${row + 1} contains ambiguous cells. Make space in Excel.")
        previous = requireNotNull(at).second
        result[previous] = cell
    }
    return result
}

private fun Element.simpleCell() = (0 until attributes.length).all {
    attributes.item(it).nodeName in setOf("r", "s", "t")
}

internal fun Element.isStyleOnly(): Boolean = simpleCell() && elements().isEmpty() && textContent.isBlank() &&
    getAttribute("t") in setOf("", "n", "str", "inlineStr")

/** Only plain, fully displayable values may enter the table. A formula's cached result is not consent. */
private fun Element.reviewValue(shared: List<String>): String {
    val value = elements().singleOrNull()
    val raw = value?.takeIf { it.localName == "v" && it.elements().isEmpty() }?.textContent
    val text = when (getAttribute("t")) {
        "s" -> raw?.trim()?.toIntOrNull()?.let(shared::getOrNull)
        "inlineStr" -> value?.takeIf { it.localName == "is" }?.elements()?.singleOrNull()
            ?.takeIf { it.localName == "t" && it.elements().isEmpty() }?.textContent
        "str" -> raw
        "", "n" -> raw?.takeIf { it.toDoubleOrNull()?.isFinite() == true }
        "b" -> when (raw) { "1" -> "TRUE"; "0" -> "FALSE"; else -> null }
        else -> null
    }
    requireRecord(simpleCell() && !text.isNullOrBlank() && text.length <= 32767,
        "${getAttribute("r")} contains a formula or unsupported data. Make space in Excel.")
    return requireNotNull(text)
}

/** Inspect the extension only. A hyperlink or legacy picture note elsewhere keeps its original address. */
private fun CellRange.checkReferences(
    sheet: Element, zip: ZipSource, path: String, reviewed: Set<String>, covers: Set<String>, parts: RecordParts,
) {
    fun check(ref: String) {
        val other = CellRange.parse(if (':' in ref) ref else "$ref:$ref")
        requireRecord(other.r2 < r1 || other.r1 > r2 || other.c2 < c1 || other.c1 > c2,
            "A merge, link, note or formula uses $ref. Make space in Excel.")
    }
    for (name in listOf("mergeCell", "hyperlink", "f")) {
        val refs = sheet.getElementsByTagNameNS("*", name)
        for (i in 0 until refs.length) {
            val item = refs.item(i) as Element
            val ref = item.getAttribute("ref")
            // A single hyperlink on an already occupied, disclosed cell remains attached at the
            // same address. Never let a range or a link on a blank destination inherit new text.
            if (name == "hyperlink" && ref in reviewed) continue
            if (name != "f" || item.hasAttribute("ref")) check(ref)
        }
    }
    val rels = OoxmlRelationships.of(zip, path)
    for (legacy in sheet.elements("legacyDrawing")) {
        val id = legacy.getAttributeNS(REL_NS, "id")
        requireRecord(id.isNotBlank() && rels.singleOrNull { it.id == id }?.shortType == "vmldrawing",
            "Cannot verify the worksheet drawing.")
    }
    for (rel in rels) {
        if (rel.shortType !in setOf("comments", "threadedcomment", "vmldrawing")) continue
        val part = OoxmlRelationships.targetPath(path, rel) ?: throw RecordIssue("Cannot verify the worksheet notes.")
        if (rel.shortType == "vmldrawing") {
            parts.xml(part) // Scanner output alone can be partial for a truncated file.
            val xml = zip.readText(part) ?: throw RecordIssue("Cannot verify the worksheet drawing.")
            for (shape in VmlNoteParser.parse(xml)) {
                val r = shape.row ?: throw RecordIssue("Cannot locate an existing picture note.")
                val c = shape.col ?: throw RecordIssue("Cannot locate an existing picture note.")
                if (SheetCells.cellRef(r, c) in covers) continue
                requireRecord(!contains(r, c), "A picture note uses ${SheetCells.cellRef(r, c)}. Make space in Excel.")
            }
        } else {
            val notes = parts.xml(part)
            val tag = if (rel.shortType == "comments") "comment" else "ThreadedComment"
            val entries = notes.getElementsByTagNameNS("*", tag)
            for (i in 0 until entries.length) {
                val ref = (entries.item(i) as Element).getAttribute("ref")
                if (tag == "comment" && ref in covers) continue
                check(ref)
            }
        }
    }
}
