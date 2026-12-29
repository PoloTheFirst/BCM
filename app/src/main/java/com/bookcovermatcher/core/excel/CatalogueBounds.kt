// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.core.excel

import com.bookcovermatcher.core.excel.comments.CellValue
import com.bookcovermatcher.core.excel.comments.OoxmlRelationships
import com.bookcovermatcher.core.excel.comments.SheetCells
import org.w3c.dom.Element

/** The table's declared range excludes independent notes and other cells below its records. */
internal data class CatalogueBounds(
    val range: CellRange,
    val formulas: Map<Int, String>,
) {
    fun cells(all: List<CellValue>) = all.filter { range.contains(it.row, it.col) }

    companion object {
        private const val OFFICE = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"

        fun read(zip: ZipSource, path: String, values: List<CellValue>, parts: RecordParts = RecordParts(zip)): CatalogueBounds? {
            val rel = OoxmlRelationships.of(zip, path).filter { it.shortType == "table" }.singleOrNull() ?: return null
            val tablePath = OoxmlRelationships.targetPath(path, rel) ?: return null
            val sheet = parts.xml(path)
            val references = sheet.elements("tableParts").singleOrNull() ?: return null
            if (references.getAttribute("count").ifEmpty { "1" } != "1") return null
            val reference = references.elements("tablePart").singleOrNull() ?: return null
            if (reference.getAttributeNS(OFFICE, "id") != rel.id || rel.external) return null
            val table = parts.xml(tablePath)
            if (table.localName != "table" || table.getAttribute("headerRowCount").ifEmpty { "1" } != "1" ||
                table.getAttribute("totalsRowCount").ifEmpty { "0" } != "0" ||
                table.getAttribute("tableType").ifEmpty { "worksheet" } != "worksheet") return null
            val range = CellRange.parse(table.getAttribute("ref"))
            if (range.r1 < 0 || range.r2 >= SheetCells.MAX_ROWS || range.c1 < 0 || range.c2 >= SheetCells.MAX_COLS) return null
            val columns = table.child("tableColumns")?.elements("tableColumn") ?: return null
            val headers = values.filter { it.row == range.r1 && it.col in range.c1..range.c2 }.sortedBy { it.col }
            if (headers.size != columns.size || columns.size != range.c2 - range.c1 + 1) return null
            val formulas = mutableMapOf<Int, String>()
            for ((i, column) in columns.withIndex()) {
                val header = headers[i]
                if (header.col != range.c1 + i || header.text.isBlank() ||
                    header.text.trim() != column.getAttribute("name").trim()) return null
                column.child("calculatedColumnFormula")?.let { formulas[header.col] = it.textContent.trim() }
            }
            return CatalogueBounds(range, formulas)
        }
    }

    // Only translate known single-row formulas. Never guess a row reference inside quoted strings,
    // named ranges, external links, array formulas or unsupported Excel syntax.
    fun formulasFor(row: Int): Map<Int, String> {
        val first = range.r1 + 2
        val year = Regex("""YEAR\(([A-Z]{1,3})$first\)""")
        val stars = Regex("""REPT\("★",\s*([A-Z]{1,3})$first\)\s*&\s*REPT\("☆",\s*5\s*-\s*\1(?:$first)\)""")
        return formulas.mapValues { (_, expression) ->
            val column = year.matchEntire(expression)?.groupValues?.get(1)
                ?: stars.matchEntire(expression)?.groupValues?.get(1)
                ?: throw RecordIssue("This table has a calculated column that must be extended in Excel.")
            val index = CellRange.columnLettersToIndex(column)
            requireRecord(index in range.c1..range.c2 && index !in formulas, "A calculated column references an unsupported cell.")
            expression.replace("$column$first", "$column${row + 1}")
        }
    }
}

/** Use the verified blank cells in place. No worksheet coordinate, formula reference or note moves. */
internal fun Element.addTableRecord(
    row: Int,
    values: Map<Int, String>,
    bounds: CatalogueBounds,
) {
    requireRecord(row > bounds.range.r2 && row < SheetCells.MAX_ROWS, "The Excel table changed. Reopen it.")
    val rows = elements("row")
    val numbers = rows.map { it.getAttribute("r").toInt() }
    val existing = rows.getOrNull(numbers.indexOf(row + 1))
    val formulas = bounds.formulasFor(row)
    requireRecord(values.keys.none { it in formulas }, "Excel calculates these fields. Leave them blank.")
    val destination = existing ?: ownerDocument.createElementNS(namespaceURI, "row").apply {
        setAttribute("r", (row + 1).toString())
        val next = numbers.indexOfFirst { it > row + 1 }
        this@addTableRecord.insertBefore(this, rows.getOrNull(next))
    }
    val cells = destination.addressedCells(row)
    val prior = rows.getOrNull(numbers.indexOf(bounds.range.r2 + 1))?.elements("c").orEmpty()
    for (column in (values.keys + formulas.keys).sorted()) {
        val ref = SheetCells.cellRef(row, column)
        val cell = cells[column] ?: ownerDocument.createElementNS(namespaceURI, "c").apply {
            setAttribute("r", ref)
            destination.insertBefore(this, cells.tailMap(column).values.firstOrNull())
        }
        requireRecord(cell.isStyleOnly(), "$ref is occupied. Reopen the workbook.")
        cell.removeAttribute("t")
        val expression = formulas[column]
        if (expression != null) {
            if (!cell.hasAttribute("s")) prior.firstOrNull { it.getAttribute("r") == SheetCells.cellRef(bounds.range.r2, column) }
                ?.getAttribute("s")?.takeIf { it.isNotEmpty() }?.let { cell.setAttribute("s", it) }
            cell.add("f").textContent = expression
        } else {
            cell.setAttribute("t", "inlineStr")
            cell.add("is").add("t").textContent = values.getValue(column)
        }
    }
}
