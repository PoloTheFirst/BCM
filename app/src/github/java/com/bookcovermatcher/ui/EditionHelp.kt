// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher.ui

import androidx.compose.runtime.Composable

@Composable
internal fun EditionHelp() {
    InfoLine("OCR", "Choose PaddleOCR to read cover text on device or Chrome Lens to send the cover to Google for text recognition.")
    InfoLine("Online search", "Choose catalogue groups in Plugins, then select their platforms in Search.")
    InfoLine("Shops and databases", "Select a source in Search, then enter a title or paste a product link. Suruga-ya needs a link or ID. Use the browser if a site blocks a search.")
    InfoLine("Reverse-image search", "Search with Google Lens and tap a result to import the link. Selected catalogues can fill the form. You can also use the Google app, SauceNAO or IQDB. Share or paste a page from an external app.")
    InfoLine("Prices / stock", "Verify current prices and availability on the product page.")
}
