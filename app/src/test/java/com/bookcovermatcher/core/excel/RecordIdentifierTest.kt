// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.core.excel

import com.bookcovermatcher.core.excel.comments.CatalogueField
import com.bookcovermatcher.core.excel.comments.SheetRef
import com.bookcovermatcher.core.online.GoogleBooksResponseParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordIdentifierTest {
    private fun sheet(vararg columns: String) = RecordSheet(
        SheetRef("Books", "sheet.xml"), 0, 2,
        columns.mapIndexed { index, label -> CatalogueField(label, index, index + 2) }, false,
    )

    private fun volume(vararg identifiers: Pair<String, String>) = GoogleBooksResponseParser.parse(
        """{"items":[{"id":"0306406152","volumeInfo":{"title":"Sample","industryIdentifiers":[
            ${identifiers.joinToString { (type, value) -> """{"type":"$type","identifier":"$value"}""" }}
        ]}}]}""", 1,
    ).first.single()

    @Test fun productAndVolumeIdsNeverBecomeIsbnsByShape() {
        val target = sheet("ISBN", "Product ID", "Source URL")
        val route = "https://example.org/store"
        for (sku in listOf("1234567890", "0306406152", "9780306406157")) {
            val values = target.initialValues(null, null, null, route, identifier = sku)
            assertEquals(mapOf(3 to sku, 4 to route), values)
        }
        for (item in listOf(volume(), volume("OTHER" to "0306406152"))) {
            val values = target.initialValues(null, null, null, item.detailUrl,
                identifier = item.identifier ?: item.id, isbns = item.isbns)
            assertEquals("0306406152", values[3])
            assertNull(values[2])
        }
    }

    @Test fun typedIsbnsStaySeparateFromAnUnrelatedIdentifierAndUseSourceColumns() {
        val item = volume("OTHER" to "1234567890", "ISBN_10" to "0-306-40615-2", "ISBN_13" to "9780306406157")
        val values = sheet("ISBN-13", "ISBN-10", "Product ID")
            .initialValues(null, null, null, null, identifier = item.identifier, isbns = item.isbns)
        assertEquals(mapOf(2 to "9780306406157", 3 to "0306406152", 4 to "1234567890"), values)
        assertEquals(mapOf(2 to "9780306406157"), sheet("ISBN")
            .initialValues(null, null, null, null, isbns = item.isbns))
    }

    @Test fun duplicateFormatsAreNormalizedWithoutGuessingAProductId() {
        val item = volume("ISBN_10" to "0-8044-2957-x", "ISBN_10" to "080442957X")
        assertEquals(listOf("080442957X"), item.isbns)
        val values = sheet("Product ID", "ISBN", "ISBN-13")
            .initialValues(null, null, null, null, identifier = item.identifier, isbns = item.isbns)
        assertEquals(mapOf(3 to "080442957X"), values)
    }

    @Test fun malformedConflictingAndMislabelledIsbnsAreIgnored() {
        for (item in listOf(
            volume("ISBN_10" to "0306406150", "ISBN_13" to "9780306406150"),
            volume("ISBN_10" to "0000000000", "ISBN_10" to "abcdefghij"),
            volume("ISBN_10" to "9780306406157", "ISBN_13" to "0306406152"),
            volume("ISBN_10" to "0306406152", "ISBN_10" to "080442957X"),
        )) assertTrue(item.isbns.isEmpty())
    }
}
