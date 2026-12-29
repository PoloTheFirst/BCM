// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher.core.excel.comments

import com.bookcovermatcher.core.excel.ZipSource
import com.bookcovermatcher.core.excel.CatalogueBounds
import com.bookcovermatcher.core.excel.RecordParts
import com.bookcovermatcher.core.excel.reservedCoverRows

/**
 * One column of a catalogue table, as the workbook spells it.
 *
 * [index] is the column's position in [CatalogueTable.fields] and therefore in every record's
 * [CatalogueRecord.values]; [column] is its zero-based source column. The two are only equal while no
 * column is skipped, so nothing may use one as the other.
 *
 * A column can exist **without** a header: a blank header cell between two named columns is still a
 * column of the table, and dropping it would shift every value to its right by one. [name] is then empty
 * and [label] falls back to the column letter, so nothing in the UI prints an unnamed blank.
 */
data class CatalogueField(val name: String, val index: Int, val column: Int = index) {

    /** False when the workbook left this column's header cell blank. The column is still real. */
    val hasHeader: Boolean get() = name.trim().isNotEmpty()

    /** What the UI prints: the workbook's own header, or `Column F` when the header cell is blank. */
    val label: String get() = if (hasHeader) name.trim() else "Column " + CatalogueFiltering.columnLetter(column)

    /** Excel's letter for this column, so a header can be read as a cell reference. */
    val letter: String get() = CatalogueFiltering.columnLetter(column)
}

/** One catalogue row: the values of [CatalogueTable.fields], in field order. */
data class CatalogueRecord(
    val row: Int,
    val values: List<String>,
    /**
     * The same cells as the workbook **displays** them — a date-formatted serial as `2026-10-31`, a
     * percentage-formatted fraction as `12.35%`. Empty when the parser had no styles to read (or was built
     * from fixture cells), and [display] then falls back to [values].
     *
     * [values] is never replaced: the raw stored text is what filters, searches and the canonical catalog
     * keep using, and the formatted text exists only for the screen.
     */
    val displayValues: List<String> = emptyList(),
    /**
     * The workbook's own hyperlinks of this row, keyed by source column. A cell without an entry simply has
     * no link — nothing is inferred from its text.
     */
    val links: Map<Int, CellLink> = emptyMap(),
) {
    /** The stored text of [field]; what the workbook actually contains. */
    fun value(field: CatalogueField): String = values.getOrNull(field.index)?.trim().orEmpty()

    /** The text of [field] as the workbook shows it; falls back to [value] when nothing is formatted. */
    fun display(field: CatalogueField): String =
        displayValues.getOrNull(field.index)?.trim()?.takeIf { it.isNotEmpty() } ?: value(field)

    /** Every column's display text, aligned with [values] — what the table view draws. */
    fun displays(): List<String> = if (displayValues.size == values.size) displayValues else values

    /** The link the workbook stores for [field]'s cell, or null when that cell has none. */
    fun linkOf(field: CatalogueField): CellLink? = links[field.column]
}

/**
 * What a catalogue reader left **below** the empty row that ended the table.
 *
 * A sheet ends a table with a blank row, so the reader stops at the first all-empty row after data
 * has started. That is the documented rule (and the authentic workbook never breaks it), but when
 * data *does* continue below such a row the user would otherwise be shown fewer records than the
 * sheet holds, with nothing explaining the difference (QA defect XLS-01). This value carries the
 * fact to the report instead of changing the stop rule, which would risk merging two unrelated
 * tables that share a sheet.
 */
data class CatalogueTruncation(
    /** The all-empty row the table stopped at, zero-based, as the sheet stores it. */
    val blankRow: Int,
    /** How many rows below it carry data in this table's columns. */
    val skippedRows: Int,
    /** The first of those rows, zero-based — what a message points the user at. */
    val firstSkippedRow: Int,
)

private val titleHeaders = setOf(
    "タイトル", "書名", "书名", "ブック名", "作品名", "作品タイトル", "title", "book title", "book name",
)
private val coverHeaders = setOf("cover", "表紙", "封面", "image")

/**
 * A worksheet that looks like a catalogue table.
 *
 * Columns and labels come from the sheet. A full table uses structural header detection. A compact
 * list needs an exact title heading so picture captions cannot silently become catalogue records.
 *
 * An image is associated with a record only through a verified legacy comment on the **same worksheet
 * row**. Nothing is inferred from image order, filenames or neighbouring cells.
 */
data class CatalogueTable(
    val sheetName: String,
    val headerRow: Int,
    val fields: List<CatalogueField>,
    val records: List<CatalogueRecord>,
    /** Rows the blank-row stop rule left unread, or null when the table ended with the sheet. */
    val truncation: CatalogueTruncation? = null,
) {
    private fun alias(vararg needles: String): CatalogueField? = fields.firstOrNull { field ->
        val name = field.name.lowercase()
        needles.any { name.contains(it) }
    }

    val titleField: CatalogueField? by lazy {
        fields.firstOrNull { it.name.trim().lowercase() in titleHeaders }
            ?: alias("タイトル", "書名", "ブック名", "作品名", "title", "book name")
    }
    internal fun coverColumn(calculated: Set<Int>): Int =
        fields.firstOrNull { it.name.lowercase() in coverHeaders }?.column
            ?: titleField?.column?.takeUnless { it in calculated } ?: fields.first().column

    // A fallback for placing a new picture cannot identify the purpose of an existing note.
    internal fun reservationColumn(calculated: Set<Int>): Int? {
        val matches = fields.filter { it.name.trim().lowercase() in coverHeaders }
            .ifEmpty { fields.filter { it.name.trim().lowercase() in titleHeaders } }
        return matches.singleOrNull()?.column?.takeIf { it !in calculated && it == coverColumn(calculated) }
    }

    val authorField: CatalogueField? by lazy { alias("作者", "著者", "author", "writer", "artist") }
    val circleField: CatalogueField? by lazy { alias("サークル", "circle", "社团", "社團") }
    val genreField: CatalogueField? by lazy { alias("ジャンル", "genre", "分類", "类型", "類型") }
    val dateField: CatalogueField? by lazy { alias("発行", "発売", "出版", "日付", "年月", "date", "year") }
    val formatField: CatalogueField? by lazy { alias("形式", "種別", "タイプ", "サイズ", "format", "type") }

    /** The columns a compact card shows: aliases when present, otherwise the first three. */
    val identifyingFields: List<CatalogueField>
        get() {
            val picked = listOfNotNull(titleField, authorField, circleField).distinctBy { it.index }
            return if (picked.isNotEmpty()) picked else fields.take(3)
        }

    /** Columns worth offering as filters: 2..40 distinct non-blank values, not one value per row. */
    fun categoricalFields(maxValues: Int = 40): List<CatalogueField> = fields.filter { field ->
        val distinct = records.asSequence().map { it.value(field) }.filter { it.isNotEmpty() }.toSet()
        distinct.size in 2..maxValues && distinct.size < records.size
    }

    fun valuesOf(field: CatalogueField): List<String> =
        records.asSequence().map { it.display(field) }.filter { it.isNotEmpty() }.distinct().sorted().toList()

    fun recordAt(row: Int): CatalogueRecord? = records.firstOrNull { it.row == row }

    /** Case-insensitive search across every column of [record], by stored text and by displayed text. */
    fun matches(record: CatalogueRecord, needle: String): Boolean {
        val n = needle.trim()
        if (n.isEmpty()) return true
        return fields.any { field ->
            record.value(field).contains(n, ignoreCase = true) || record.display(field).contains(n, ignoreCase = true)
        }
    }
}

object CatalogueReader {

    /** Headers are looked for only in the first rows of a sheet, where real tables start. */
    const val HEADER_SCAN_ROWS = 12
    const val MAX_RECORDS = 5000
    const val MIN_HEADER_CELLS = 3

    /**
     * Detects a catalogue table in [sheetPath] and reads its records.
     *
     * Requires a detected table or a compact title list, and at least one record for the viewer.
     */
    fun read(
        zip: ZipSource,
        sheetPath: String,
        sheetName: String,
        shared: List<String> = SheetCells.sharedStrings(zip),
        maxRecords: Int = MAX_RECORDS,
        styles: WorkbookStyles = WorkbookStyles.EMPTY,
    ): CatalogueTable? {
        val cells = SheetCells.read(zip, sheetPath, shared)
        // The workbook's own hyperlinks, kept beside the values so a cell's destination never replaces its text.
        val links = runCatching { SheetLinks.read(zip, sheetPath) }.getOrDefault(emptyMap())
        val parts = RecordParts(zip)
        val bounds = runCatching { CatalogueBounds.read(zip, sheetPath, cells, parts) }.getOrNull()
        return fromSheet(zip, sheetPath, bounds, cells, sheetName, maxRecords, styles, links, parts = parts)
    }

    // A verified cover-only row inside an explicit Excel table is not a book or a table boundary.
    // Ordinary gaps, unbounded sheets and notes beyond the declared range keep the blank-row rule.
    internal fun fromSheet(
        zip: ZipSource, path: String, bounds: CatalogueBounds?, cells: List<CellValue>, sheetName: String,
        maxRecords: Int = MAX_RECORDS, styles: WorkbookStyles = WorkbookStyles.EMPTY,
        links: Map<Long, CellLink> = emptyMap(), allowEmpty: Boolean = false, parts: RecordParts = RecordParts(zip),
    ): CatalogueTable? {
        val within = bounds?.cells(cells) ?: cells
        val first = fromCells(within, sheetName, maxRecords, styles, links, allowEmpty, bounds?.range?.r1)
        if (bounds == null || first?.truncation == null) return first
        val present = within.filter { it.text.isNotEmpty() }.mapTo(hashSetOf()) { it.row }
        val last = minOf(bounds.range.r2, first.headerRow + maxRecords)
        val gaps = (first.headerRow + 1..last).filterTo(linkedSetOf()) { it !in present }
        val rows = reservedCoverRows(zip, path, first.reservationColumn(bounds.formulas.keys), gaps, parts)
        if (rows.isEmpty()) return first
        return fromCells(within, sheetName, maxRecords, styles, links, allowEmpty, bounds.range.r1, rows)
    }

    /** Same detection over already-read cells, so a caller that scanned a sheet once can reuse them. */
    fun fromCells(
        cells: List<CellValue>,
        sheetName: String,
        maxRecords: Int = MAX_RECORDS,
        styles: WorkbookStyles = WorkbookStyles.EMPTY,
        links: Map<Long, CellLink> = emptyMap(),
        // Only the record editor needs a schema before the first data row exists.
        allowEmpty: Boolean = false,
        declaredHeader: Int? = null,
        reservedRows: Set<Int> = emptySet(),
    ): CatalogueTable? {
        if (cells.isEmpty()) return null
        val byRow = cells.groupBy { it.row }
        val headerRow = declaredHeader ?: detectHeaderRow(byRow) ?: return null
        val headerCells = byRow[headerRow].orEmpty().sortedBy { it.col }

        // Every column between the first and the last header belongs to the table. A blank header cell is
        // still a column: dropping it would shift every value to its right one column to the left, which
        // is exactly how the columns at the right edge of a wide worksheet end up unreadable. A gap column
        // is kept when it has a header or carries data; a completely empty one adds nothing and is skipped.
        val firstColumn = headerCells.first().col
        val lastColumn = headerCells.last().col
        val dataColumns = cells.asSequence()
            .filter { it.row > headerRow && it.col in firstColumn..lastColumn }
            .map { it.col }
            .toSet()
        val columns = (firstColumn..lastColumn).filter { col ->
            headerCells.any { it.col == col } || col in dataColumns
        }
        val headerByColumn = headerCells.associateBy { it.col }
        val fields = columns.mapIndexed { index, col ->
            CatalogueField(headerByColumn[col]?.text.orEmpty(), index, col)
        }
        val byRowCol = cells.associateBy { it.row * 100_000L + it.col }
        val headerTexts = columns.map { col -> headerByColumn[col]?.text?.trim().orEmpty() }

        val records = ArrayList<CatalogueRecord>()
        var truncation: CatalogueTruncation? = null
        val lastRow = headerRow + maxRecords
        for (row in (headerRow + 1)..lastRow) {
            val rowCells = columns.map { col -> byRowCol[row * 100_000L + col] }
            val values = rowCells.map { cell -> cell?.text.orEmpty() }
            if (values.all { it.isEmpty() }) {
                if (declaredHeader != null && row in reservedRows) continue
                if (records.isNotEmpty()) {
                    // The table ends here — but say so when data continues below, instead of silently
                    // reporting fewer records than the sheet holds.
                    truncation = truncationBelow(byRowCol, columns, row, lastRow)
                    break
                } else continue
            }
            // A repeated header row is not a record.
            if (values.map { it.trim() } == headerTexts) continue
            // The display spelling comes from each cell's own number format; the stored value above is
            // left untouched, so a filter or a stored record still sees exactly what Excel stored.
            val displays = rowCells.map { cell ->
                if (cell == null) "" else styles.display(cell.styleIndex, cell.text, cell.numeric) ?: cell.text
            }
            // Hyperlinks are attached by source column, so a cell can never show its neighbour's link.
            val rowLinks = LinkedHashMap<Int, CellLink>()
            for (col in columns) {
                links[SheetLinks.key(row, col)]?.let { rowLinks[col] = it }
            }
            records.add(CatalogueRecord(row, values, displays, rowLinks))
        }
        if (!allowEmpty && records.isEmpty()) return null
        return CatalogueTable(sheetName, headerRow, fields, records, truncation)
    }

    /**
     * Counts the rows below [blankRow] that carry data in the table's own columns.
     *
     * Only rows the reader would have read ([blankRow] + 1 .. [lastRow]) are examined, and only the table's
     * columns count: a note written in a far column, or a comment shape, is not a record. Returns null when
     * nothing follows the blank row, which is the normal end of a table.
     */
    private fun truncationBelow(
        byRowCol: Map<Long, CellValue>,
        columns: List<Int>,
        blankRow: Int,
        lastRow: Int,
    ): CatalogueTruncation? {
        var skipped = 0
        var first = 0
        for (row in (blankRow + 1)..lastRow) {
            val hasData = columns.any { col -> byRowCol[row * 100_000L + col]?.text?.isNotBlank() == true }
            if (!hasData) continue
            if (skipped == 0) first = row
            skipped++
        }
        return if (skipped == 0) null else CatalogueTruncation(blankRow, skipped, first)
    }

    /** The row with the most short, text-like, distinct cells near the top of the sheet. */
    private fun detectHeaderRow(byRow: Map<Int, List<CellValue>>): Int? {
        var best: Int? = null
        var bestCount = 0
        for (row in 0 until HEADER_SCAN_ROWS) {
            val cells = byRow[row] ?: continue
            val usable = cells.filter { cell ->
                val text = cell.text.trim()
                text.isNotEmpty() && text.length <= 40 && text.count { it.isDigit() } < text.length
            }.distinctBy { it.col }
            if (usable.size > bestCount) {
                bestCount = usable.size
                best = row
            }
        }
        if (bestCount >= MIN_HEADER_CELLS) return best

        // Fallback for a reading list, e.g. "Title" or "Author | Title". Only the first populated
        // row can qualify. Reject side data and duplicate titles rather than inventing columns.
        val first = byRow.keys.minOrNull()?.takeIf { it in 0 until HEADER_SCAN_ROWS } ?: return null
        val headers = byRow.getValue(first)
        if (headers.size !in 1..2 || headers.count { it.text.trim().lowercase() in titleHeaders } != 1) return null
        if (headers.any { it.numeric || it.text.isBlank() || it.text.length > 40 || it.text.all(Char::isDigit) }) return null
        val columns = headers.map { it.col }.toSet()
        if (columns.size != headers.size || byRow.values.any { cells -> cells.any { it.col !in columns } }) return null
        return first
    }
}
