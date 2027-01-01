// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher.core.excel

import com.bookcovermatcher.core.excel.comments.OoxmlRelationship
import com.bookcovermatcher.core.excel.comments.OoxmlRelationships
import com.bookcovermatcher.core.excel.comments.SheetCells
import java.io.ByteArrayOutputStream
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import org.w3c.dom.Element
import org.xml.sax.InputSource

private const val SPREADSHEET = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
private const val OFFICE = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
private const val PACKAGE = "http://schemas.openxmlformats.org/package/2006/relationships"
private const val VML = "urn:schemas-microsoft-com:vml"
private const val MS_OFFICE = "urn:schemas-microsoft-com:office:office"
private const val EXCEL = "urn:schemas-microsoft-com:office:excel"

internal fun Element.elements(name: String? = null): List<Element> = buildList {
    var node = firstChild
    while (node != null) {
        if (node is Element && (name == null || node.localName == name)) add(node)
        node = node.nextSibling
    }
}

internal fun Element.child(name: String) = elements(name).firstOrNull()

internal fun Element.add(name: String, ns: String? = namespaceURI): Element =
    ownerDocument.createElementNS(ns, name).also { appendChild(it) }

// Android's XML transformer can emit separate decimal references for the two UTF-16
// units of one supplementary character. Excel requires one Unicode scalar per reference.
// The input pass also lets a file saved by an earlier preview be repaired on its next edit.
private val numericReference = Regex("""&#(x[0-9a-fA-F]+|[0-9]+);""")
internal fun validXmlReferences(xml: String): String {
    if ("&#" !in xml) return xml
    val result = StringBuilder(xml.length)
    var start = 0
    var high: Char? = null
    for (match in numericReference.findAll(xml)) {
        val raw = match.groupValues[1]
        val code = (if (raw.startsWith('x')) raw.substring(1).toIntOrNull(16) else raw.toIntOrNull())
            ?: throw RecordIssue("Invalid character reference in workbook XML.")
        if (high != null) {
            requireRecord(match.range.first == start && code in 0xDC00..0xDFFF,
                "Incomplete character in workbook XML.")
            result.append(high).append(code.toChar())
            high = null
            start = match.range.last + 1
        } else if (code in 0xD800..0xDBFF) {
            result.append(xml, start, match.range.first)
            high = code.toChar()
            start = match.range.last + 1
        } else {
            requireRecord(code == 9 || code == 10 || code == 13 || code in 0x20..0xD7FF ||
                code in 0xE000..0xFFFD || code in 0x10000..0x10FFFF, "Invalid character in workbook XML.")
        }
    }
    requireRecord(high == null, "Incomplete character in workbook XML.")
    return if (start == 0) xml else result.append(xml, start, xml.length).toString()
}

/** Write only the parts needed by the chosen row. Keep all other package entries opaque. */
internal class RecordParts(private val zip: ZipSource) {
    private val documents = linkedMapOf<String, Element>()
    private val media = linkedMapOf<String, ByteArray>()

    fun xml(path: String, initial: String? = null): Element = documents.getOrPut(path) {
        val raw = (if (zip.contains(path)) zip.readText(path) else initial)
            ?: throw RecordIssue("A required spreadsheet part is missing or too large.")
        val text = validXmlReferences(raw)
        // Android XML factories vary in which security flags they support. Use a character source,
        // refuse DTDs before parsing and never allow an external identifier to be resolved.
        requireRecord("<!DOCTYPE" !in text && '\u0000' !in text, "Unsupported workbook XML.")
        val parser = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isExpandEntityReferences = false
        }.newDocumentBuilder()
        parser.setEntityResolver { _, _ -> throw RecordIssue("External XML references are unsupported.") }
        parser.parse(InputSource(StringReader(text.removePrefix("\uFEFF")))).documentElement
    }

    fun render(): MutableMap<String, ByteArray> {
        val transformer = TransformerFactory.newInstance().newTransformer()
        for ((path, root) in documents) {
            val stream = ByteArrayOutputStream()
            transformer.transform(DOMSource(root.ownerDocument), StreamResult(stream))
            media[path] = validXmlReferences(stream.toString("UTF-8")).toByteArray(Charsets.UTF_8)
        }
        return media
    }

    private fun fresh(prefix: String, suffix: String): String =
        generateSequence(1) { it + 1 }.map { "$prefix$it$suffix" }.first { !zip.contains(it) && !zip.contains(OoxmlRelationships.relsPathOf(it)) }

    private fun relationship(owner: String, type: String, path: String, external: Boolean = false): String {
        val rels = xml(OoxmlRelationships.relsPathOf(owner), """<Relationships xmlns="$PACKAGE"/>""")
        val ids = rels.elements("Relationship").map { it.getAttribute("Id") }.toSet()
        val id = generateSequence(1) { it + 1 }.map { "rId$it" }.first { it !in ids }
        rels.add("Relationship").apply {
            setAttribute("Id", id)
            setAttribute("Type", "$OFFICE/$type")
            setAttribute("Target", if (external) path else "/$path")
            if (external) setAttribute("TargetMode", "External")
        }
        return id
    }

    /** Keep the title as a literal cell value. Excel resolves its click through the sheet relationships. */
    fun attachTitleLink(target: RecordSheet, link: TitleLink) {
        val title = target.title ?: throw RecordIssue("Choose a worksheet with an editable title.")
        requireRecord(!target.hasEditableSource, "Use the existing source column on this sheet.")
        val path = target.sheet.partPath
        val sheet = xml(path)
        val collections = sheet.elements("hyperlinks")
        requireRecord(collections.size <= 1 && collections.size == sheet.getElementsByTagNameNS("*", "hyperlinks").length,
            "This sheet has an unsupported hyperlink layout.")
        val links = collections.singleOrNull() ?: run {
            // CT_Worksheet puts hyperlinks after data validation and before print settings and drawings.
            val later = setOf("printOptions", "pageMargins", "pageSetup", "headerFooter", "rowBreaks", "colBreaks",
                "customProperties", "cellWatches", "ignoredErrors", "smartTags", "drawing", "legacyDrawing",
                "legacyDrawingHF", "drawingHF", "picture", "oleObjects", "controls", "webPublishItems", "tableParts", "extLst")
            val before = sheet.elements().firstOrNull { it.localName in later }
            sheet.ownerDocument.createElementNS(sheet.namespaceURI, "hyperlinks").also { sheet.insertBefore(it, before) }
        }
        links.add("hyperlink").apply {
            setAttribute("ref", SheetCells.cellRef(target.row, title.column))
            setAttributeNS(OFFICE, "r:id", relationship(path, "hyperlink", link.url, external = true))
        }
    }

    private fun contentType(path: String, type: String) {
        val types = xml("[Content_Types].xml")
        types.add("Override").apply {
            setAttribute("PartName", "/$path")
            setAttribute("ContentType", type)
        }
    }

    // Both the cell notes and a print header/footer logo use the vmlDrawing relationship type.
    // Follow the worksheet's explicit references and leave the print drawing and its links opaque.
    private fun noteDrawing(source: String, rels: List<OoxmlRelationship>): String? {
        val sheet = xml(source)
        val paths = mutableSetOf<String>()
        val error = "Cannot distinguish worksheet notes from print images. Save without a cover."
        fun resolve(role: String): String? {
            val nodes = sheet.elements(role)
            requireRecord(nodes.size <= 1 && nodes.size == sheet.getElementsByTagNameNS("*", role).length, error)
            val node = nodes.singleOrNull() ?: return null
            val id = node.getAttributeNS(OFFICE, "id")
            requireRecord(node.namespaceURI == sheet.namespaceURI && id.isNotBlank(), error)
            val rel = rels.singleOrNull { it.id == id }?.takeIf { it.shortType == "vmldrawing" }
                ?: throw RecordIssue(error)
            val path = OoxmlRelationships.targetPath(source, rel) ?: throw RecordIssue(error)
            requireRecord(path.startsWith("xl/") && zip.contains(path) && paths.add(path), error)
            return path
        }
        val notes = resolve("legacyDrawing")
        resolve("legacyDrawingHF")
        requireRecord(paths.size == rels.count { it.shortType == "vmldrawing" }, error)
        return notes
    }

    /** Use a legacy picture note, the association understood by both the offline matcher and catalogue. */
    fun attachCover(target: RecordSheet, jpeg: ByteArray) {
        requireRecord(ImageMime.sniff(jpeg) == "image/jpeg", "Choose a valid cover image.")
        val source = target.sheet.partPath
        val rels = OoxmlRelationships.of(zip, source)
        fun existing(type: String): String? {
            val matches = rels.filter { it.shortType == type }
            if (matches.isEmpty()) return null
            val path = matches.singleOrNull()?.let { OoxmlRelationships.targetPath(source, it) }
            if (path == null || !zip.contains(path) || !path.startsWith("xl/")) throw RecordIssue(
                "This sheet has unsupported notes. Remove the cover to save the text."
            )
            return path
        }
        val cell = SheetCells.cellRef(target.row, target.coverColumn)
        val notesPath = existing("comments") ?: fresh("xl/comments", ".xml").also {
            relationship(source, "comments", it)
            contentType(it, "application/vnd.openxmlformats-officedocument.spreadsheetml.comments+xml")
        }
        val notes = xml(notesPath, """<comments xmlns="$SPREADSHEET"><authors/><commentList/></comments>""")
        val authors = notes.child("authors") ?: throw RecordIssue("Cannot read note authors.")
        val list = notes.child("commentList") ?: throw RecordIssue("Cannot read worksheet notes.")
        requireRecord(list.elements("comment").none { it.getAttribute("ref").equals(cell, true) }, "A note already exists at $cell.")
        val author = authors.elements("author").indexOfFirst { it.textContent == "BCM" }
        val id = if (author >= 0) author else authors.elements("author").size.also { authors.add("author").textContent = "BCM" }
        list.add("comment").apply {
            setAttribute("ref", cell)
            setAttribute("authorId", id.toString())
            add("text").add("t").textContent = "Cover"
        }

        val drawing = noteDrawing(source, rels) ?: fresh("xl/drawings/vmlDrawing", ".vml").also {
            val sheet = xml(source)
            val relId = relationship(source, "vmlDrawing", it)
            val later = setOf("legacyDrawingHF", "picture", "oleObjects", "controls", "webPublishItems", "tableParts", "extLst")
            val before = sheet.elements().firstOrNull { node -> node.localName in later }
            val legacy = sheet.add("legacyDrawing")
            legacy.setAttributeNS(OFFICE, "r:id", relId)
            if (before != null) sheet.insertBefore(legacy, before)
            contentType(it, "application/vnd.openxmlformats-officedocument.vmlDrawing")
        }
        val path = fresh("xl/media/bcmCover", ".jpeg")
        media[path] = jpeg
        contentType(path, "image/jpeg")
        val imageId = relationship(drawing, "image", path)
        val vml = xml(drawing, """<xml xmlns:v="$VML" xmlns:o="$MS_OFFICE" xmlns:x="$EXCEL"/>""")
        if (vml.elements("shapetype").none { it.getAttribute("id") == "_x0000_t202" }) {
            vml.add("v:shapetype", VML).apply {
                setAttribute("id", "_x0000_t202")
                setAttribute("coordsize", "21600,21600")
                setAttributeNS(MS_OFFICE, "o:spt", "202")
                setAttribute("path", "m,l,21600r21600,l21600,xe")
                add("v:stroke", VML).setAttribute("joinstyle", "miter")
                add("v:path", VML).apply {
                    setAttribute("gradientshapeok", "t")
                    setAttributeNS(MS_OFFICE, "o:connecttype", "rect")
                }
            }
        }
        val used = vml.elements("shape").map { it.getAttribute("id") }.toSet()
        val shapeId = generateSequence(1025) { it + 1 }.map { "_x0000_s$it" }.first { it !in used }
        vml.add("v:shape", VML).apply {
            setAttribute("id", shapeId)
            setAttribute("type", "#_x0000_t202")
            setAttribute("style", "position:absolute;width:120pt;height:170pt;visibility:hidden")
            add("v:fill", VML).apply {
                setAttribute("type", "frame")
                setAttribute("aspect", "atMost")
                setAttributeNS(MS_OFFICE, "o:relid", imageId)
            }
            add("v:textbox", VML).add("div", null)
            add("x:ClientData", EXCEL).apply {
                setAttribute("ObjectType", "Note")
                add("x:MoveWithCells", EXCEL)
                add("x:SizeWithCells", EXCEL)
                add("x:AutoFill", EXCEL).textContent = "False"
                add("x:Row", EXCEL).textContent = target.row.toString()
                add("x:Column", EXCEL).textContent = target.coverColumn.toString()
            }
        }
    }
}
