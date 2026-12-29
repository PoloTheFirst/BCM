// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.plugins.groups

import com.bookcovermatcher.core.online.*
import com.bookcovermatcher.plugins.PlatformGroup
import com.bookcovermatcher.online.ExplicitCatalogueSource

internal class ExplicitDatabaseGroup : PlatformGroup(
    id = "bcm.explicit-database",
    index = 3,
    name = "Explicit Database Search",
    description = "Search public manga and gallery metadata in the app. Some sites contain explicit adult material. Restricted sites open in your browser.",
    entries = listOf(
        ProviderSpec(
            id = "nh",
            itemTemplate = "https://nhentai.net/g/{id}/",
            itemPath = Regex("/g/[0-9]{1,12}/?"),
            name = "nhentai",
            host = "nhentai.net",
            access = ProviderAccess.BROWSER_ONLY,
            shortcutGroup = "Explicit databases",
            note = "Adult gallery. Browser only: automated requests are refused (HTTP 403), age gate handled there.",
            searchTemplate = "https://nhentai.net/search/?q={q}",
            landingUrl = "https://nhentai.net/",
        ),
        ProviderSpec(
            id = "eh",
            itemPath = Regex("/g/[0-9]{1,12}/[a-f0-9]{10}/?"),
            name = "E-Hentai",
            host = "e-hentai.org",
            access = ProviderAccess.AUTOMATED,
            shortcutGroup = "Explicit databases",
            note = "Search public gallery titles or paste a gallery link. Includes adult material.",
            searchTemplate = "https://e-hentai.org/?f_search={q}",
            landingUrl = "https://e-hentai.org/",
        ),
        ProviderSpec(
            id = "dm",
            itemPath = Regex("/comics/[0-9]{1,12}/?"),
            name = "Doujin no Mori",
            host = "doujinnomori.com",
            access = ProviderAccess.BROWSER_ONLY,
            shortcutGroup = "Explicit databases",
            note = "Doujinshi shop. Browser only: its robots.txt disallows the /comics/free-search route.",
            searchTemplate = "https://doujinnomori.com/comics/free-search?keyword={q}",
            landingUrl = "https://doujinnomori.com/",
        ),
        ProviderSpec(
            id = "mal",
            itemTemplate = "https://myanimelist.net/manga/{id}",
            itemPath = Regex("/manga/[0-9]{1,12}(?:/[a-zA-Z0-9_-]*)?"),
            name = "MyAnimeList",
            host = "myanimelist.net",
            access = ProviderAccess.AUTOMATED,
            shortcutGroup = "Explicit databases",
            note = "Search manga titles via Jikan, paste a manga link or use mal:123.",
            searchTemplate = "https://myanimelist.net/manga.php?q={q}&cat=manga",
            landingUrl = "https://myanimelist.net/manga.php",
        ),
        ProviderSpec(
            id = "di",
            itemPath = Regex("/(?:book|works)/[a-zA-Z0-9_-]{1,100}/?"),
            name = "Doujinshi.info",
            host = "doujinshi.info",
            access = ProviderAccess.AUTOMATED,
            shortcutGroup = "Explicit databases",
            note = "Search book titles or paste a book link. If the API is unavailable, use your browser.",
            searchTemplate = "https://www.doujinshi.info/works?query={q}",
            landingUrl = "https://www.doujinshi.info/",
        ),
    ),
    createSources = { listOf("eh", "mal", "di").map { ExplicitCatalogueSource(it) } },
)
