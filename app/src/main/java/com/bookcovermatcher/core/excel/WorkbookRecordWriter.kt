// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher.core.excel

import com.bookcovermatcher.core.excel.comments.CatalogueField
import com.bookcovermatcher.core.excel.comments.CatalogueReader
import com.bookcovermatcher.core.excel.comments.CatalogueRecord
import com.bookcovermatcher.core.excel.comments.CatalogueTable
import com.bookcovermatcher.core.excel.comments.CommentImageScanner
import com.bookcovermatcher.core.excel.comments.CommentScanResult
import com.bookcovermatcher.core.excel.comments.OoxmlRelationships
import com.bookcovermatcher.core.excel.comments.SheetCells
import com.bookcovermatcher.core.excel.comments.SheetLinks
import com.bookcovermatcher.core.excel.comments.SheetRef
import com.bookcovermatcher.core.excel.comments.WorkbookSheets
import java.io.File
import java.net.URI
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.w3c.dom.Element

/** A source may contain private query parameters. Only the host belongs in summaries. */
internal class TitleLink private constructor(val url: String, val host: String) {
    override fun toString() = host

    companion object {
        fun parse(value: String?): TitleLink? {
            val raw = value?.trim()?.takeIf { it.length in 1..2048 } ?: return null
            val uri = runCatching { URI(raw) }.getOrNull() ?: return null
            if (uri.scheme?.lowercase() !in setOf("https", "http") || uri.rawUserInfo != null) return null
            val host = uri.host?.lowercase()?.takeIf { '.' in it && it.last().isLetter() && it.length <= 253 } ?: return null
            return uri.toASCIIString().takeIf { it.length <= 2048 }?.let { TitleLink(it, host) }
        }
    }
}

/** Positions are zero-based source coordinates. A form index is never a cell address. */
internal data class RecordSheet(
    val sheet: SheetRef,
    val header: Int,
    val row: Int,
    val fields: List<CatalogueField>,
    val starter: Boolean,
    val records: List<CatalogueRecord> = emptyList(),
    val bounds: CatalogueBounds? = null,
    /** Existing cells that would become table members, by Excel address. Append requires review. */
    val includedCells: Map<String, String> = emptyMap(),
    val appendProblem: String? = null,
    /** Cover notes keep their exact coordinates and never become made-up book titles. */
    val includedCovers: Set<String> = emptySet(),
) {
    private val table = CatalogueTable(sheet.name, header, fields, emptyList())
    val calculatedColumns: Set<Int> get() = bounds?.formulas?.keys.orEmpty()
    val title = table.titleField?.takeUnless { it.column in calculatedColumns }
    val coverColumn = table.coverColumn(calculatedColumns)
    val reservationColumn = table.reservationColumn(calculatedColumns)

    private val sourceField = fields.firstOrNull { it.name.lowercase().trim() in setOf("url", "link", "source", "source url", "リンク", "網址", "网址") }
    val hasEditableSource = sourceField != null && sourceField.column !in calculatedColumns

    /** Address the original source row and columns, including gaps in either dimension. */
    fun existingValues(row: Int): Map<Int, String> {
        val record = records.getOrNull(records.binarySearchBy(row) { it.row })
            ?: throw RecordIssue("This row is not a catalogue record. Choose an existing row.")
        return fields.associate { it.column to record.value(it) }
    }

    fun initialValues(
        title: String?, author: String?, circle: String?, url: String?,
        identifier: String? = null, price: String? = null, publisher: String? = null,
        isbns: List<String> = emptyList(),
    ): Map<Int, String> {
        fun named(vararg labels: String) = fields.firstOrNull { it.name.lowercase().trim() in labels }
        val id = identifier?.trim().orEmpty()
        // Store IDs can have ten digits, including a valid ISBN check digit. Their source
        // matters even when the provider supplies no link or the listing cannot be fetched.
        val isbn10 = isbns.singleOrNull { it.length == 10 }
        val isbn13 = isbns.singleOrNull { it.length == 13 }
        val shortField = named("isbn-10", "isbn10", "isbn 10")?.takeUnless { it.column in calculatedColumns }
        val longField = named("isbn-13", "isbn13", "isbn 13")?.takeUnless { it.column in calculatedColumns }
        val isbnField = named("isbn")?.takeUnless { it.column in calculatedColumns }
        val genericCode = named("identifier", "product id", "work id", "商品番号", "作品コード")
        val codeField = when {
            id.replace("-", "").replace(" ", "").uppercase() in isbns ->
                named("identifier")?.takeIf { isbnField == null && shortField == null && longField == null }
            id.matches(Regex("(?i)(RJ|BJ|VJ)[0-9]{4,12}")) ->
                named("dlsite", "dlsite id", "作品番号", "作品id", "rj", "rj番号") ?: genericCode
            else -> genericCode
        }
        return buildMap {
            for ((field, text) in listOf(table.titleField to title, table.authorField to author, table.circleField to circle,
                shortField to isbn10, longField to isbn13, isbnField to (isbn13 ?: isbn10),
                sourceField to url, codeField to identifier, named("price", "価格", "価格（稅込）", "価格（税込）", "値段", "定価", "售價", "价格", "售价") to price,
                named("publisher", "出版社", "出版元", "発行元") to publisher)) {
                if (field != null && field.column !in calculatedColumns && !text.isNullOrBlank()) putIfAbsent(field.column, text)
            }
        }
    }

    fun validate(values: Map<Int, String>): String? = when {
        values.keys.any { c -> fields.none { it.column == c } } -> "The columns changed. Reopen the workbook."
        title != null && values[title.column].isNullOrBlank() -> "Enter a title in column ${title.letter}."
        values.values.none { it.isNotBlank() } -> "Fill in at least one field."
        values.values.any { it.length > 32767 } -> "An Excel cell can contain at most 32,767 characters."
        values.values.any { text -> text.any { it < ' ' && it !in "\t\n\r" || it == '\uFFFE' || it == '\uFFFF' } } ->
            "Remove unsupported control characters from the fields."
        else -> null
    }
}

internal open class RecordIssue(message: String) : Exception(message)
internal fun requireRecord(ok: Boolean, message: String) {
    if (!ok) throw RecordIssue(message)
}

/** Reads only the original. Save to a private temporary file and verify using the same readers as the UI. */
internal object WorkbookRecordWriter {
    private val starter = listOf("Title", "Author", "Circle", "Genre", "Published date", "ISBN", "Source URL", "Notes")
    private const val MAX_BYTES = 512L * 1024 * 1024
    private const val MAX_XML = 8L * 1024 * 1024

    fun inspect(source: File): List<RecordSheet> = JavaZipSource(ZipFile(source), MAX_XML).use { inspect(it) }

    private fun inspect(zip: ZipSource): List<RecordSheet> {
        requireRecord(zip.entryNames.none { it.startsWith("_xmlsignatures/", true) ||
            it.substringAfterLast('/').startsWith("vbaProjectSignature", true) },
            "This workbook is signed. Open an unsigned copy to edit records.")
        val shared = SheetCells.sharedStrings(zip)
        val sheets = WorkbookSheets.list(zip).mapNotNull { sheet ->
            if (!sheet.visibility.equals("visible", true)) return@mapNotNull null
            if (OoxmlRelationships.of(zip, sheet.partPath).any { it.shortType == "pivottable" }) return@mapNotNull null
            val cells = SheetCells.read(zip, sheet.partPath, shared)
            if (cells.isEmpty()) {
                // A sheet of pictures, formatting or formulas is not a blank workbook.
                val xml = zip.readText(sheet.partPath) ?: return@mapNotNull null
                if (Regex("""<(?:\w+:)?(?:row|drawing|legacyDrawing|sheetProtection|mergeCells|tableParts)\b""").containsMatchIn(xml))
                    return@mapNotNull null
                val fields = starter.mapIndexed { i, label -> CatalogueField(label, i) }
                return@mapNotNull RecordSheet(sheet, 0, 1, fields, starter = true)
                    .planAppend(zip, RecordParts(zip), shared)
            }
            val parts = RecordParts(zip)
            val bounds = CatalogueBounds.read(zip, sheet.partPath, cells, parts)
            val table = CatalogueReader.fromSheet(zip, sheet.partPath, bounds, cells, sheet.name,
                allowEmpty = true, links = SheetLinks.read(zip, sheet.partPath), parts = parts)
                ?: return@mapNotNull null
            val end = table.records.lastOrNull()?.row ?: table.headerRow
            if (table.truncation != null || (bounds != null && end != bounds.range.r2) ||
                end - table.headerRow >= CatalogueReader.MAX_RECORDS) return@mapNotNull null
            val target = RecordSheet(sheet, table.headerRow, end + 1, table.fields, starter = false,
                records = table.records, bounds = bounds)
            target.planAppend(zip, parts, shared)
        }
        requireRecord(sheets.isNotEmpty(), "Choose a blank worksheet or a continuous catalogue. For one or two columns, include a Title heading.")
        return sheets
    }

    /** openpyxl emits an empty workbookProtection element even for unlocked workbooks.
     * Read separately so checking a flag never reserializes the original workbook part. */
    private fun RecordParts.checkWorkbookProtection() {
        val workbook = xml("xl/workbook.xml")
        val nodes = workbook.getElementsByTagNameNS("*", "workbookProtection")
        if (nodes.length == 0) return
        val protection = nodes.item(0) as Element
        val attrs = protection.attributes
        val inert = nodes.length == 1 && protection.parentNode == workbook &&
            protection.namespaceURI == workbook.namespaceURI && protection.elements().isEmpty() &&
            protection.textContent.isBlank() && (0 until attrs.length).all { index ->
                val attr = attrs.item(index)
                attr.namespaceURI == "http://www.w3.org/2000/xmlns/" ||
                    (attr.nodeName in setOf("lockStructure", "lockWindows", "lockRevision") &&
                        (attr.nodeValue == "0" || attr.nodeValue == "false"))
            }
        requireRecord(inert, "The workbook is protected. Choose an unprotected copy.")
    }

    /**
     * Check a draft against the original using only in-memory XML. No output sink, grant or approval
     * is created. Both submit paths independently reopen the source and repeat these checks.
     */
    fun preflight(
        source: File, expectedSha: String, target: RecordSheet, row: Int?, values: Map<Int, String>, jpeg: ByteArray?,
        titleLink: TitleLink? = null,
    ) {
        if (row == null) prepareAppend(source, expectedSha, target, values, jpeg, titleLink)
        else prepareUpdate(source, expectedSha, target, row, values)
    }

    private fun checkSize(archive: ZipFile) {
        requireRecord(archive.size() <= 20_000, "This workbook has too many parts to edit safely.")
        var remaining = MAX_BYTES
        for (entry in archive.entries().asSequence()) {
            requireRecord(entry.size in 0..remaining, "This workbook is too large to edit on this device.")
            remaining -= entry.size
        }
    }

    fun append(
        source: File,
        expectedSha: String,
        output: File,
        target: RecordSheet,
        values: Map<Int, String>,
        jpeg: ByteArray?,
        includeExisting: Boolean = false,
        titleLink: TitleLink? = null,
    ) {
        requireRecord(output.canonicalFile != source.canonicalFile && output.length() == 0L, "Choose a new file.")
        requireRecord(includeExisting || (target.includedCells.isEmpty() && target.includedCovers.isEmpty()),
            "Review the existing cells before extending this table.")
        val text = prepareAppend(source, expectedSha, target, values, jpeg, titleLink) { archive, parts ->
            writeCopy(archive, output, parts.render())
        }
        JavaZipSource(ZipFile(output)).use { zip ->
            val table = CatalogueReader.read(zip, target.sheet.partPath, target.sheet.name)
            val record = table?.recordAt(target.row)
            requireRecord(record != null && target.fields.all { record.value(it) == text[it.column].orEmpty() },
                "The new row could not be verified. Check the headings and try again.")
            if (titleLink != null) {
                val saved = record?.links?.get(requireNotNull(target.title).column)
                requireRecord(saved != null && !saved.internal && saved.target == titleLink.url,
                    "Could not verify the title link. The original was left unchanged.")
            }
            val existing = table?.records.orEmpty().associateBy { it.row }
            requireRecord(target.records.all { existing[it.row]?.links == it.links },
                "Could not verify existing links. The original was left unchanged.")
            if (target.bounds != null) {
                if (target.includedCovers.isNotEmpty()) {
                    val reserved = target.includedCovers.map { requireNotNull(SheetCells.refToCell(it)).first }.toSet()
                    requireRecord(reservedCoverRows(zip, target.sheet.partPath, target.reservationColumn, reserved) == reserved,
                        "An existing cover note could not be verified. The original was left unchanged.")
                }
                requireRecord(target.records.all { existing[it.row]?.values == it.values } &&
                    target.includedCells.all { (ref, value) ->
                        val (r, c) = requireNotNull(SheetCells.refToCell(ref))
                        existing[r]?.value(target.fields.single { it.column == c }) == value.trim()
                    }, "Could not verify the previous rows. The original was left unchanged.")
            }
            if (jpeg != null) {
                val scan = CommentImageScanner.scan(zip, "", "") as? CommentScanResult.Success
                val note = scan?.workbook?.comments?.singleOrNull {
                    it.sheetPath == target.sheet.partPath && it.row == target.row && it.col == target.coverColumn
                }
                requireRecord(note?.mediaPaths?.singleOrNull()?.let { zip.read(it)?.contentEquals(jpeg) } == true,
                    "Could not verify this cover. Save without a cover or use a different worksheet.")
            }
        }
    }

    private fun prepareAppend(
        source: File, expectedSha: String, target: RecordSheet, values: Map<Int, String>, jpeg: ByteArray?,
        titleLink: TitleLink?,
        onPrepared: ((ZipFile, RecordParts) -> Unit)? = null,
    ): Map<Int, String> {
        target.validate(values)?.let { throw RecordIssue(it) }
        requireRecord(sha256(source) == expectedSha, "The workbook changed. Reopen it before adding a row.")
        val text = values.mapValues { it.value.trim().replace("\r\n", "\n").replace('\r', '\n') }
            .filterValues { it.isNotEmpty() }.toSortedMap()
        requireRecord(target.fields.any { it.name.trim() != text[it.column].orEmpty() },
            "The new row matches the column headings. Enter different values.")
        ZipFile(source).use { archive ->
            checkSize(archive)
            val zip = JavaZipSource(archive, MAX_XML)
            requireRecord(zip.entryNames.size <= 20_000 && zip.entryNames.distinctBy { it.lowercase() }.size == zip.entryNames.size &&
                zip.entryNames.none { it.startsWith("_xmlsignatures/", true) }, "This workbook cannot be edited safely.")
            RecordParts(zip).checkWorkbookProtection()
            // Rebuild the reviewed plan from the original, including the exact cells entering the table.
            val actual = inspect(zip).singleOrNull { it.sheet == target.sheet }
            requireRecord(actual == target, "The worksheet or proposed row changed. Reopen the workbook.")
            target.appendProblem?.let { throw RecordIssue(it) }
            val parts = RecordParts(zip)
            val sheet = parts.xml(target.sheet.partPath)
            val data = sheet.elements("sheetData").singleOrNull() ?: throw RecordIssue("Worksheet data could not be read.")
            requireRecord(sheet.child("sheetProtection") == null, "This sheet is protected. Choose an unprotected sheet.")
            val written = if (target.starter) target.fields.mapTo(mutableSetOf()) { it.column } else text.keys
            sheet.checkVisibleFields(if (jpeg == null) written else written + target.coverColumn)
            val tables = OoxmlRelationships.of(zip, target.sheet.partPath).filter { it.shortType == "table" }
            requireRecord(tables.size <= 1 && (target.bounds != null || sheet.child("tableParts") == null),
                "This worksheet has multiple tables or an unsupported table layout.")
            val rows = data.checkedRows()
            val last = rows.lastOrNull()?.getAttribute("r")?.toIntOrNull() ?: if (rows.isEmpty()) 0 else Int.MAX_VALUE
            requireRecord(target.bounds != null || last <= target.row && (!target.starter || rows.isEmpty()),
                "There are other rows below this catalogue. Choose a continuous sheet with space at the end.")
            if (target.bounds == null) sheet.child("mergeCells")?.elements("mergeCell")?.forEach {
                requireRecord(rangeOf(it).r2 < target.row, "A merged cell extends into the new row. Choose another sheet.")
            }
            if (target.starter) data.appendRow(target.header, target.fields.associate { it.column to it.name })
            if (target.bounds != null) {
                data.addTableRecord(target.row, text, target.bounds)
            } else data.appendRow(target.row, text)
            sheet.child("dimension")?.let {
                val range = rangeOf(it)
                val first = SheetCells.cellRef(minOf(range.r1, target.header), minOf(range.c1, target.fields.first().column))
                val end = SheetCells.cellRef(maxOf(range.r2, target.row), maxOf(range.c2, target.fields.last().column))
                it.setAttribute("ref", "$first:$end")
            }
            sheet.child("autoFilter")?.extend(target)
            tables.forEach {
                val table = parts.xml(OoxmlRelationships.targetPath(target.sheet.partPath, it)
                    ?: throw RecordIssue("Cannot resolve the Excel table."))
                requireRecord(table.getAttribute("tableType").ifEmpty { "worksheet" } == "worksheet" &&
                    table.getAttribute("headerRowCount").ifEmpty { "1" } == "1" &&
                    table.getAttribute("totalsRowCount").ifEmpty { "0" } == "0" && table.extend(target),
                    "This table has totals or a different range. Choose a simple catalogue.")
                requireRecord(table.child("autoFilter")?.extend(target) != false,
                    "The table filter does not cover the same range.")
            }
            if (titleLink != null) parts.attachTitleLink(target, titleLink)
            if (jpeg != null) parts.attachCover(target, jpeg)
            onPrepared?.invoke(archive, parts)
        }
        return text
    }

    /** Only supplied, changed fields are replaced. All other parts, including note media, stay opaque. */
    fun update(
        source: File,
        expectedSha: String,
        output: File,
        target: RecordSheet,
        row: Int,
        values: Map<Int, String>,
    ) {
        requireRecord(output.canonicalFile != source.canonicalFile && output.length() == 0L, "Choose a new file.")
        val expected = prepareUpdate(source, expectedSha, target, row, values) { archive, parts ->
            writeCopy(archive, output, parts.render())
        }
        JavaZipSource(ZipFile(output), MAX_XML).use { zip ->
            val table = CatalogueReader.read(zip, target.sheet.partPath, target.sheet.name)
            val edited = table?.recordAt(row)
            requireRecord(table != null && edited != null && table.headerRow == target.header &&
                table.records.map { it.row } == target.records.map { it.row } &&
                table.records.indices.all { table.records[it].links == target.records[it].links } &&
                expected.all { (col, text) ->
                    val field = table.fields.singleOrNull { it.column == col }
                    (field?.let(edited::value) ?: "") == text
                }, "The edited row could not be verified. Check the values and try again.")
        }
    }

    private fun prepareUpdate(
        source: File, expectedSha: String, target: RecordSheet, row: Int, values: Map<Int, String>,
        onPrepared: ((ZipFile, RecordParts) -> Unit)? = null,
    ): Map<Int, String> {
        requireRecord(sha256(source) == expectedSha, "The workbook changed. Reopen it before editing a row.")
        val original = target.existingValues(row)
        val changes = values.mapValues { it.value.trim().replace("\r\n", "\n").replace('\r', '\n') }
            .filter { (col, text) -> original[col] != text }
        val expected = original + changes
        target.validate(expected)?.let { throw RecordIssue(it) }
        requireRecord(changes.isNotEmpty(), "Change at least one field before saving.")
        requireRecord(target.fields.any { it.name.trim() != expected[it.column] },
            "The new row matches the column headings. Enter different values.")
        try {
            ZipFile(source).use { archive ->
                checkSize(archive)
                val zip = JavaZipSource(archive, MAX_XML)
                requireRecord(zip.entryNames.size <= 20_000 &&
                    zip.entryNames.distinctBy { it.lowercase() }.size == zip.entryNames.size,
                    "This workbook cannot be edited safely.")
                val actual = inspect(zip).singleOrNull { it.sheet == target.sheet }
                requireRecord(actual == target, "The row or headings changed. Reopen the workbook.")

                // Inspect related parts separately so only the edited worksheet is serialized.
                val readOnly = RecordParts(zip)
                readOnly.checkWorkbookProtection()
                val parts = RecordParts(zip)
                val sheet = parts.xml(target.sheet.partPath)
                requireRecord(sheet.localName == "worksheet" && sheet.child("sheetProtection") == null,
                    "This sheet is protected or unsupported. Choose an unprotected worksheet.")
                val data = sheet.elements("sheetData").singleOrNull() ?: throw RecordIssue("Cannot identify worksheet data.")
                val selected = data.checkedRows().singleOrNull { it.getAttribute("r").toIntOrNull() == row + 1 }
                    ?: throw RecordIssue("Cannot identify a unique row. Reopen the workbook.")
                sheet.checkVisibleRow(row, selected)
                sheet.checkVisibleFields(changes.keys)

                fun touches(range: CellRange) = changes.keys.any { range.contains(row, it) }
                sheet.child("mergeCells")?.elements("mergeCell")?.forEach {
                    requireRecord(!touches(rangeOf(it)), "A changed field belongs to a merged cell. Keep its original value.")
                }
                sheet.child("hyperlinks")?.elements("hyperlink")?.forEach {
                    if (!touches(rangeOf(it))) return@forEach
                    // A single external title link without a display override follows the literal cell text.
                    val title = target.title
                    val link = title?.let { field -> target.records.single { it.row == row }.linkOf(field) }
                    requireRecord(title != null && it.getAttribute("ref") == SheetCells.cellRef(row, title.column) &&
                        !it.hasAttribute("display") && !it.hasAttribute("location") && link != null &&
                        !link.internal && TitleLink.parse(link.target) != null,
                        "Edit linked cells in Excel to keep the address and text together.")
                }
                // Array and data-table formulas can control cells without an <f> of their own.
                val formulas = data.getElementsByTagNameNS("*", "f")
                for (i in 0 until formulas.length) {
                    val formula = formulas.item(i) as Element
                    requireRecord(!formula.hasAttribute("ref") || !touches(rangeOf(formula)),
                        "A formula controls this range. Keep its original values.")
                }
                // An unsupported table may have fallen back to a flat list for display. In that
                // view a second table's header can appear to be an ordinary editable record.
                val tables = OoxmlRelationships.of(zip, target.sheet.partPath).filter { it.shortType == "table" }
                requireRecord(tables.size <= 1 && (target.bounds != null || sheet.child("tableParts") == null),
                    "This worksheet has multiple tables or an unsupported table layout.")
                for (rel in tables) {
                    val table = readOnly.xml(OoxmlRelationships.targetPath(target.sheet.partPath, rel)
                        ?: throw RecordIssue("Cannot resolve the Excel table."))
                    val range = rangeOf(table)
                    if (!touches(range)) continue
                    val columns = table.child("tableColumns")?.elements("tableColumn").orEmpty()
                    requireRecord(row > range.r1 && table.getAttribute("tableType").ifEmpty { "worksheet" } == "worksheet" &&
                        table.getAttribute("headerRowCount").ifEmpty { "1" } == "1" &&
                        columns.size == range.c2 - range.c1 + 1 &&
                        table.getAttribute("totalsRowCount").ifEmpty { "0" } == "0" &&
                        columns.withIndex().none { (i, col) ->
                            range.c1 + i in changes && col.child("calculatedColumnFormula") != null
                        }, "This Excel table has calculated columns, totals or an unsupported layout.")
                }
                // Resolve shared text lazily. Flattening rich runs or phonetic metadata would lose formatting.
                val shared by lazy { readOnly.xml("xl/sharedStrings.xml").elements("si") }
                selected.editFields(row, changes, original) { shared }
                onPrepared?.invoke(archive, parts)
            }
        } catch (_: InvalidRangeException) {
            throw RecordIssue("An Excel range is invalid. This worksheet cannot be edited safely.")
        } catch (_: org.xml.sax.SAXException) {
            throw RecordIssue("This worksheet has invalid XML and cannot be edited safely.")
        }
        return expected
    }

    // The catalogue reader assigns a cell to its enclosing row. Check explicit addresses before
    // writing so a misplaced B3 inside row 2 cannot produce a second B3 or hide an existing value.
    private fun Element.checkedRows(): List<Element> {
        val rows = elements("row")
        var previous = 0
        for (row in rows) {
            val number = row.getAttribute("r").toIntOrNull() ?: 0
            requireRecord(number in (previous + 1)..1_048_576, "This worksheet has ambiguous row addresses.")
            previous = number
            val suffix = number.toString()
            var cell = row.firstChild
            while (cell != null) {
                if (cell is Element && cell.localName == "c" && cell.hasAttribute("r")) {
                    val ref = cell.getAttribute("r")
                    val prefix = ref.length - suffix.length
                    // Fast path for Excel's standard A1 spelling. Avoid allocating a Pair per cell.
                    val matches = prefix > 0 && ref.endsWith(suffix) && ref[prefix - 1] in 'A'..'Z'
                    requireRecord(matches || SheetCells.refToCell(ref)?.first == number - 1,
                        "A cell is stored in the wrong row. Repair the worksheet in Excel.")
                }
                cell = cell.nextSibling
            }
        }
        return rows
    }

    private fun Element.editFields(
        row: Int, changes: Map<Int, String>, original: Map<Int, String>, shared: () -> List<Element>,
    ) {
        var last = -1
        val cells = sortedMapOf<Int, Element>()
        for (cell in elements("c")) {
            val address = SheetCells.refToCell(cell.getAttribute("r"))
                ?: throw RecordIssue("A cell in this row has no valid address.")
            requireRecord(address.first == row && address.second in (last + 1)..16383,
                "Cell addresses in this row are ambiguous. Choose another row.")
            last = address.second
            cells[last] = cell
        }
        for ((col, text) in changes.toSortedMap()) {
            val ref = SheetCells.cellRef(row, col)
            val cell = cells[col] ?: ownerDocument.createElementNS(namespaceURI, "c").apply {
                setAttribute("r", ref)
                val next = cells.tailMap(col).values.firstOrNull() ?: this@editFields.child("extLst")
                this@editFields.insertBefore(this, next)
            }
            requireRecord(cell.child("f") == null, "$ref contains a formula. Keep its original value.")
            val kind = cell.getAttribute("t")
            val content = cell.elements()
            val value = content.singleOrNull()
            // Require the stored value to agree with the preview. An unreadable shared-string
            // index, for example, can appear as an empty field even when it points to existing text.
            val stored = when (kind) {
                "inlineStr" -> if (content.isEmpty()) "" else value
                    ?.takeIf { it.localName == "is" && it.isPlainString() }?.textContent
                "s" -> value?.takeIf { it.localName == "v" }?.textContent?.toIntOrNull()
                    ?.let { shared().getOrNull(it) }?.takeIf { it.isPlainString() }?.textContent
                "str" -> if (content.isEmpty()) "" else value?.takeIf { it.localName == "v" }?.textContent
                "", "n" -> if (content.isEmpty() || (value?.localName == "v" && value.textContent.isBlank())) "" else null
                else -> null
            }
            requireRecord(stored != null && stored.trim() == original[col] &&
                !cell.hasAttribute("cm") && !cell.hasAttribute("vm"),
                "$ref contains a typed value or special data. Only plain text and blank fields can be changed.")
            content.forEach { cell.removeChild(it) }
            if (text.isEmpty()) cell.removeAttribute("t") else {
                cell.setAttribute("t", "inlineStr")
                cell.add("is").add("t").textContent = text
            }
        }
    }

    private fun Element.isPlainString(): Boolean {
        val children = elements()
        return children.isEmpty() || children.singleOrNull()?.localName == "t"
    }

    private fun writeCopy(archive: ZipFile, output: File, changes: MutableMap<String, ByteArray>) {
        ZipOutputStream(output.outputStream().buffered()).use { out ->
            var total = 0L
            for (entry in archive.entries().asSequence()) {
                requireRecord(entry.size in 0..(MAX_BYTES - total), "This workbook is too large to edit on this device.")
                total += entry.size
                out.putNextEntry(ZipEntry(entry.name).apply { time = entry.time })
                val replacement = changes.remove(entry.name)
                if (replacement != null) out.write(replacement) else archive.getInputStream(entry).use { it.copyTo(out) }
                out.closeEntry()
            }
            for ((name, bytes) in changes) {
                out.putNextEntry(ZipEntry(name))
                out.write(bytes)
                out.closeEntry()
            }
        }
    }

    private fun Element.appendRow(index: Int, values: Map<Int, String>) {
        val row = add("row").apply { setAttribute("r", (index + 1).toString()) }
        for ((col, text) in values) {
            // Even text beginning with '=', '+' or '@' is an inline string, never a formula.
            row.add("c").apply {
                setAttribute("r", SheetCells.cellRef(index, col))
                setAttribute("t", "inlineStr")
                add("is").add("t").textContent = text
            }
        }
    }

    private fun rangeOf(element: Element): CellRange {
        val ref = element.getAttribute("ref")
        val range = CellRange.parse(if (':' in ref) ref else "$ref:$ref")
        requireRecord(range.r1 >= 0 && range.r2 < 1_048_576 && range.c1 >= 0 && range.c2 < 16_384,
            "A cell range is outside Excel's limits. This worksheet cannot be edited safely.")
        return range
    }

    private fun Element.extend(target: RecordSheet): Boolean {
        val range = rangeOf(this)
        val previousEnd = target.bounds?.range?.r2 ?: (target.row - 1)
        if (range.r1 != target.header || range.r2 != previousEnd ||
            range.c1 != target.fields.first().column || range.c2 != target.fields.last().column) return false
        setAttribute("ref", SheetCells.cellRef(range.r1, range.c1) + ":" + SheetCells.cellRef(target.row, range.c2))
        return true
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buf)
                if (count < 0) break
                digest.update(buf, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
