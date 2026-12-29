// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher.core.online

import java.net.URI

/**
 * Reads a **DLsite** books search page (`https://www.dlsite.com/books/fsr/=/keyword/…`) into
 * [ProductSearchResult]s.
 *
 * Why this provider: DLsite is where a large part of the Japanese doujinshi / digital-works
 * catalogue lives, which is exactly the use case the workbook workflow is built for. Its public
 * keyword search is a plain HTML page served to non-browser clients, so it can be read without
 * credentials, cookies or an API key — verified live (the page answers the app's own user agent).
 *
 * What is read, and only what the page really contains: the work id (`RJ…`), the title, the circle
 * name and the shop price. There is **no** stock status, description or rating in the listing
 * markup, so those fields stay null and the card shows `—` rather than an invented value.
 *
 * Access constraints: `robots.txt` asks crawlers for a 10-second delay and disallows the paged
 * result URLs. The app therefore issues **one** request per user-initiated search, never paginates
 * and never retries on its own.
 *
 * Plain Kotlin/JVM: unit-tested against a captured page (`app/src/test/resources/fixtures`).
 */
object DlsiteResponseParser {

    const val SOURCE_NAME = "DLsite"
    const val PROVIDER_ID = "dl"

    const val SITE = "https://www.dlsite.com"

    /** The section the app searches: DLsite's books / doujinshi catalogue. */
    const val SECTION = "books"

    private val WORK_ID = Regex("(?:RJ|BJ|VJ)[0-9]{6,10}")
    val ITEM_PATH = Regex("/(?:books|maniax|home|pro|girls|bl)(?:-touch)?/work/=/product_id/((?:RJ|BJ|VJ)[0-9]{6,10})[.]html")

    fun isWorkId(text: String) = WORK_ID.matches(text)

    /** Only a product path from the shop itself may supply an identifier. Ignore referral parameters. */
    fun workIdOf(url: String): String? {
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", true) || uri.host?.lowercase() !in setOf("dlsite.com", "www.dlsite.com") ||
            uri.rawUserInfo != null || uri.port !in setOf(-1, 443)) return null
        return ITEM_PATH.matchEntire(uri.rawPath.orEmpty())?.groupValues?.get(1)
    }

    private const val MAX_TITLE = 300
    private const val MAX_ITEM_CHARS = 24_000
    private const val MAX_MAKER_CHARS = 120

    /**
     * Either marker proves the body really is a search-results page. Without one, an empty parse
     * would be indistinguishable from an age gate, a block page or a JS-only shell, and reporting
     * "no results" for those would be a lie.
     */
    private val RESULTS_PAGE = Regex("""\bid\s*=\s*["']search_result_(?:list|img_box)["']""")
    private val EMPTY_PAGE = Regex("""\bclass\s*=\s*["'][^"']*\bsearch_result_empty\b|検索結果はありません|該当する作品がありません""")
    private val GATE = Regex("""(?i)access denied|just a moment[.]|cf-chl-|verify you are human|年齢認証|年齢確認ページ""")
    private val ITEM_START = Regex("""<li\b[^>]{0,2500}?\bdata-list_item_product_id\s*=\s*["']([A-Za-z]{2}[0-9]{4,12})["']""")

    private fun blockFor(name: String) = Regex(
        """<dd\b[^>]{0,500}?\bclass\s*=\s*["'][^"']*\b$name\b[^"']*["'][^>]*>([\s\S]{0,1200}?)</dd>""",
    )
    private val NAME_BLOCK = blockFor("work_name")
    private val MAKER_BLOCK = blockFor("maker_name")
    private val ANCHOR = Regex("""<a\b[^>]*?\bhref\s*=\s*["']([^"']+)["'][^>]*>([\s\S]*?)</a>""")
    private val TITLE_ATTR = Regex("""\btitle\s*=\s*(?:"([^"]*)"|'([^']*)')""")

    /** The work's author block, when a page carries one (`作者`). Absent on ordinary listing pages. */
    private val AUTHOR_BLOCK = Regex("""<dd\s+class="author_name"[^>]*>([\s\S]{0,600}?)</dd>""")

    /** The author as a table row (`<th>作者</th><td>…</td>`), used by some DLsite layouts. */
    private val AUTHOR_LABEL = Regex("""作者\s*</th>\s*<td[^>]*>([\s\S]{0,300}?)</td>""")
    private val PRICE_BASE = Regex("<span\\s+class=\"work_price_base\"[^>]*>\\s*([0-9][0-9,]*)\\s*</span>")
    private val PRICE_SUFFIX = Regex("<span\\s+class=\"work_price_suffix\"[^>]*>([^<]{0,12})</span>")

    /** The listing carries a 240×240 JPEG of the real cover; the full-size one is the fallback. */
    private val COVER_THUMB = Regex("(?:https?:)?//img\\.dlsite\\.jp/[^\"'\\s]+?_img_main_240x240\\.jpg")
    private val COVER_FULL = Regex("(?:https?:)?//img\\.dlsite\\.jp/[^\"'\\s]+?_img_main\\.jpg")

    class ParseException(message: String) : RuntimeException(message)
    class AccessGate : RuntimeException("The shop requires a browser.")

    /**
     * The public search URL for [query].
     *
     * The keyword is a **path segment** on DLsite, and the site only accepts its own form encoding
     * there: a space must be `+`. Measured 2026-10-23 with the app's user agent —
     * `keyword/Blue+Archive` → 200 with 30 works, while `keyword/Blue%20Archive` → **403**. This used
     * to translate spaces to `%20`, which is why any multi-word query failed.
     *
     * Characters that are not safe in a path are still percent-encoded by the encoder (`+` → `%2B`,
     * `&` → `%26`, `#` → `%23`), so the `+` produced here only ever means "space".
     */
    fun searchUrl(query: String): String {
        val encoded = ProviderLinks.encode(query.trim(), QueryForm.PLUS)
        return "$SITE/$SECTION/fsr/=/keyword/$encoded"
    }

    /**
     * @return at most [limit] results in the order the shop lists them. An empty list means the shop
     *   genuinely had no hit; a body that is not a result page throws [ParseException].
     */
    fun parse(html: String, limit: Int): List<ProductSearchResult> {
        if (limit <= 0) return emptyList()
        if (!RESULTS_PAGE.containsMatchIn(html)) {
            if (GATE.containsMatchIn(html)) throw AccessGate()
            throw ParseException("The reply is not a DLsite search result page.")
        }
        val starts = ITEM_START.findAll(html).toList()
        if (starts.isEmpty()) {
            if (GATE.containsMatchIn(html)) throw AccessGate()
            if (EMPTY_PAGE.containsMatchIn(html)) return emptyList()
            throw ParseException("DLsite did not return a readable list.")
        }

        val out = ArrayList<ProductSearchResult>(minOf(limit, starts.size))
        for ((index, start) in starts.withIndex()) {
            if (out.size >= limit) break
            val id = start.groupValues[1].uppercase()
            if (!WORK_ID.matches(id)) continue
            val from = start.range.first
            val to = minOf(starts.getOrNull(index + 1)?.range?.first ?: html.length, from + MAX_ITEM_CHARS)
            parseItem(id, html.substring(from, to))?.let(out::add)
        }
        if (out.isEmpty()) throw ParseException("No DLsite item had a matching product link and title.")
        return out
    }

    /**
     * The work's author (`作者`) when the fetched HTML really carries it.
     *
     * DLsite *listing* pages usually only print the circle, so this stays empty rather than borrowing
     * the circle: an author is only ever reported when the page states one.
     */
    internal fun authorOf(block: String): List<String> {
        val raw = AUTHOR_BLOCK.find(block)?.groupValues?.get(1)
            ?: AUTHOR_LABEL.find(block)?.groupValues?.get(1)
        return raw
            ?.let { HtmlText.clean(it) }
            ?.trim()
            ?.take(MAX_MAKER_CHARS)
            ?.takeIf { it.isNotEmpty() }
            ?.let { listOf(it) }
            .orEmpty()
    }

    private fun parseItem(id: String, block: String): ProductSearchResult? {
        val nameBlock = NAME_BLOCK.find(block)?.groupValues?.get(1) ?: return null
        val anchor = ANCHOR.find(nameBlock) ?: return null
        val link = HtmlText.unescape(anchor.groupValues[1]).trim()
        val href = if (link.startsWith("/") && !link.startsWith("//")) SITE + link else link
        if (workIdOf(href) != id) return null

        val attribute = TITLE_ATTR.find(anchor.value)?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }
        val title = HtmlText.clean(attribute ?: anchor.groupValues[2])
            .take(MAX_TITLE)
        if (title.isEmpty()) return null

        val maker = MAKER_BLOCK.find(block)?.groupValues?.get(1)
            ?.let { inner -> ANCHOR.find(inner)?.groupValues?.get(2) ?: inner }
            ?.let { HtmlText.clean(it) }
            ?.take(MAX_MAKER_CHARS)
            ?.takeIf { it.isNotEmpty() }

        return ProductSearchResult(
            id = id,
            title = title,
            // The circle is its own field: a shop listing has no author, so authors stays empty.
            authors = authorOf(block),
            circle = maker,
            publishedYear = null,
            // The listing has no publisher field; the circle is not a publisher, so it is not copied.
            publishers = emptyList(),
            pageCount = null,
            languages = emptyList(),
            coverUrl = coverOf(block),
            detailUrl = href,
            source = SOURCE_NAME,
            providerId = PROVIDER_ID,
            identifier = id,
            priceText = priceOf(block),
            isMarketplace = true,
        )
    }

    private fun coverOf(block: String): String? {
        val raw = (COVER_THUMB.find(block) ?: COVER_FULL.find(block))?.value ?: return null
        val url = if (raw.startsWith("//")) "https:$raw" else raw
        return url.takeIf { it.startsWith("https://img.dlsite.jp/") }
    }

    /** `924円` — the page's own digits and its own currency suffix, or null when it shows none. */
    private fun priceOf(block: String): String? {
        val amount = PRICE_BASE.find(block)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val suffix = PRICE_SUFFIX.find(block)?.groupValues?.get(1)?.let { HtmlText.clean(it) }.orEmpty()
        return amount + suffix
    }
}
