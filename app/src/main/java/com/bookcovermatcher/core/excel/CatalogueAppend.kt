// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.core.excel

import com.bookcovermatcher.core.excel.comments.CatalogueReader
import com.bookcovermatcher.core.excel.comments.LegacyCommentParser
import com.bookcovermatcher.core.excel.comments.MediaRefKind
import com.bookcovermatcher.core.excel.comments.OoxmlRelationships
import com.bookcovermatcher.core.excel.comments.SheetCells
import com.bookcovermatcher.core.excel.comments.VmlNoteParser
import org.w3c.dom.Element

// A short, contiguous extension can be reviewed cell by cell. Never jump across a blank row,
// shift a footer or try to rewrite references in macros, drawings, defined names or formulas.
private const val MAX_INCLUDED_ROWS = 8
private const val MAX_INCLUDED_CELLS = 32
private const val TOO_LARGE = "Too much data follows the table to review safely. Make space in Excel first."

/**
 * Excel can leave a cover note on an otherwise empty row, even with no worksheet row element.
 * Require an unambiguous legacy comment paired with its VML note. A missing picture relationship
 * is a broken note, not an empty placeholder. A text comment might be a footer and still blocks.
 */
internal fun reservedCoverRows(
    zip: ZipSource, path: String, column: Int, candidates: Set<Int>,
): Set<Int> {
    if (candidates.isEmpty()) return emptySet()
    val rels = OoxmlRelationships.of(zip, path)
    fun part(type: String) = rels.singleOrNull { it.shortType == type }
        ?.let { OoxmlRelationships.targetPath(path, it) }
    val comments = part("comments")?.let(zip::readText) ?: return emptySet()
    val notes = LegacyCommentParser.parse(comments)
    if (!notes.wellFormed) return emptySet()
    val matches = notes.comments.filter { it.col == column && it.row in candidates }.groupBy { it.row }
    if (matches.isEmpty()) return emptySet()
    val drawing = part("vmldrawing") ?: return emptySet()
    val shapes = VmlNoteParser.parse(zip.readText(drawing) ?: return emptySet())
        .filter { it.col == column }.groupBy { it.row }
    val media by lazy { OoxmlRelationships.of(zip, drawing).groupBy { it.id } }
    return matches.keys.filterTo(linkedSetOf()) { row ->
        val note = matches[row]?.singleOrNull() ?: return@filterTo false
        if (note.ref != SheetCells.cellRef(row, column) || note.text.isNotBlank()) return@filterTo false
        val shape = shapes[row]?.singleOrNull() ?: return@filterTo false
        if (shape.refs.isEmpty()) return@filterTo true
        val ref = shape.refs.singleOrNull() ?: return@filterTo false
        if (ref.kind != MediaRefKind.RELID) return@filterTo false
        val image = media[ref.value]?.singleOrNull() ?: return@filterTo false
        val file = OoxmlRelationships.targetPath(drawing, image) ?: return@filterTo false
        image.shortType == "image" && file.startsWith("xl/media/") && ImageMime.sniff(zip.read(file)) != null
    }
}

/** A blocked append must not prevent editing existing records in this table. */
internal fun RecordSheet.planTableAppend(zip: ZipSource, parts: RecordParts, shared: List<String>): RecordSheet {
    return try {
        val table = requireNotNull(bounds)
        val area = table.range
        val worksheet = parts.xml(sheet.partPath)
        val data = worksheet.elements("sheetData").singleOrNull() ?: throw RecordIssue("Cannot identify worksheet data.")
        val rows = data.elements("row")
        val numbers = rows.map { it.getAttribute("r").toIntOrNull() ?: 0 }
        requireRecord(numbers.all { it in 1..1_048_576 } && numbers.zipWithNext().all { it.first < it.second },
            "This worksheet has ambiguous row addresses.")
        val included = linkedMapOf<String, String>()
        val covers = linkedSetOf<String>()
        val reserved = reservedCoverRows(zip, sheet.partPath, coverColumn, (row until row + MAX_INCLUDED_ROWS).toSet())
        var next = row
        while (true) {
            requireRecord(next < SheetCells.MAX_ROWS && next - header <= CatalogueReader.MAX_RECORDS,
                "This table has reached the supported row limit.")
            val index = numbers.binarySearch(next + 1)
            val candidate = rows.getOrNull(index)
            requireRecord(candidate == null || (candidate.getAttribute("hidden") in setOf("", "0", "false") &&
                candidate.getAttribute("collapsed") in setOf("", "0", "false")),
                "Row ${next + 1} is hidden. Make space for the record in Excel.")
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
        extension.checkReferences(worksheet, zip, sheet.partPath, included.keys, covers)
        copy(row = next, includedCells = included, includedCovers = covers)
    } catch (e: RecordIssue) {
        copy(appendProblem = e.message)
    } catch (_: InvalidRangeException) {
        copy(appendProblem = "A worksheet range is invalid. Make space in Excel before adding a record.")
    } catch (_: org.xml.sax.SAXException) {
        copy(appendProblem = "Cannot verify the worksheet notes. Check this workbook in Excel.")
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
private fun CellRange.checkReferences(sheet: Element, zip: ZipSource, path: String, reviewed: Set<String>, covers: Set<String>) {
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
    for (rel in OoxmlRelationships.of(zip, path)) {
        if (rel.shortType !in setOf("comments", "threadedcomment", "vmldrawing")) continue
        val part = OoxmlRelationships.targetPath(path, rel) ?: throw RecordIssue("Cannot verify the worksheet notes.")
        if (rel.shortType == "vmldrawing") {
            val xml = zip.readText(part) ?: throw RecordIssue("Cannot verify the worksheet drawing.")
            for (shape in VmlNoteParser.parse(xml)) {
                val r = shape.row ?: throw RecordIssue("Cannot locate an existing picture note.")
                val c = shape.col ?: throw RecordIssue("Cannot locate an existing picture note.")
                if (SheetCells.cellRef(r, c) in covers) continue
                requireRecord(!contains(r, c), "A picture note uses ${SheetCells.cellRef(r, c)}. Make space in Excel.")
            }
        } else {
            val notes = RecordParts(zip).xml(part)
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
