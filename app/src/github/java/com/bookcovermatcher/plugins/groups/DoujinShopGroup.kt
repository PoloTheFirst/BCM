// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.plugins.groups

import com.bookcovermatcher.core.online.*
import com.bookcovermatcher.plugins.PlatformGroup
import com.bookcovermatcher.online.DoujinShopSource

internal class DoujinShopGroup : PlatformGroup(
    id = "bcm.doujin-shop",
    index = 2,
    name = "Doujin Shop Search",
    description = "Search public listings or paste a shop product link. Some listings are for adults.",
    entries = listOf(
        ProviderSpec(
            id = "mb",
            itemTemplate = "https://www.melonbooks.co.jp/detail/detail.php?product_id={id}",
            itemPath = Regex("/detail/detail[.]php"),
            itemParameter = "product_id",
            name = "Melonbooks",
            host = "melonbooks.co.jp",
            access = ProviderAccess.AUTOMATED,
            shortcutGroup = "Doujin shops",
            note = "Search by keyword, product link or mb:123456.",
            searchTemplate = "https://www.melonbooks.co.jp/search/search.php?mode=search&name={q}",
            landingUrl = "https://www.melonbooks.co.jp/",
        ),
        ProviderSpec(
            id = "sy",
            itemTemplate = "https://www.suruga-ya.jp/product/detail/{id}",
            itemPath = Regex("/product/detail/[a-zA-Z0-9_-]{1,48}/?"),
            name = "Suruga-ya",
            host = "suruga-ya.jp",
            access = ProviderAccess.AUTOMATED,
            shortcutGroup = "Doujin shops",
            note = "Paste a product link or use sy:501000001. Keyword search opens in your browser.",
            searchTemplate = "https://www.suruga-ya.jp/search?category=&search_word={q}",
            landingUrl = "https://www.suruga-ya.jp/",
        ),
        ProviderSpec(
            id = "tr",
            itemTemplate = "https://ec.toranoana.jp/tora/ec/item/{id}/",
            itemPath = Regex("/(?:tora|joshi)(?:_r)?/ec/item/[0-9]{1,16}/?"),
            name = "Toranoana",
            host = "ec.toranoana.jp",
            access = ProviderAccess.AUTOMATED,
            shortcutGroup = "Doujin shops",
            note = "Search by keyword, product link or tr:040031349232. Restricted pages require the browser.",
            searchTemplate = "https://ec.toranoana.jp/tora/ec/app/catalog/list?searchWord={q}",
            landingUrl = "https://ec.toranoana.jp/tora/ec/",
        ),
    ),
    createSources = { listOf("mb", "sy", "tr").map { DoujinShopSource(it) } },
)
