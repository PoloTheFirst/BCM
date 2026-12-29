// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import com.bookcovermatcher.core.online.*
import java.net.URI
import java.util.concurrent.TimeUnit

/** One explicit request. Product routes are rebuilt on a fixed host, never followed from arbitrary text. */
internal class DoujinShopSource(
    private val id: String,
    private val fetch: (String) -> String = {
        if (id == "sy" && !allowSurugaRequest()) throw ProductSourceException(
            OnlineFailure.RATE_LIMITED, "Suruga-ya accepts one lookup every 30 seconds.")
        HttpJsonClient(followGetRedirects = false).getHtml(it, "ja").body
    },
) : ProductSearchDataSource {
    private val spec = requireNotNull(ProviderCatalog.byId(id))
    override val name = spec.name
    override val maxResults = when (id) { "mb" -> 50; "sy" -> 1; else -> 24 }

    override fun search(query: String, limit: Int): ProductSearchOutcome {
        val text = query.trim()
        if (text.isEmpty() || limit <= 0) return ProductSearchOutcome.Empty(text)
        val item = itemUrl(text)
        val url = item ?: when {
            "://" in text || id == "sy" -> return ProductSearchOutcome.Failed(
                OnlineFailure.BAD_RESPONSE, "Use a $name product page or $id:number.")
            else -> spec.searchTemplate!!.replace("{q}", ProviderLinks.encode(text))
        }
        return try {
            val html = fetch(url)
            val count = limit.coerceAtMost(maxResults)
            val items = when {
                item != null -> listOf(detail(item, html) ?: return unavailable())
                id == "mb" -> MelonbooksResponseParser.parse(html, count).filter { row ->
                    row.coverUrl == null || safeCover(row.coverUrl) != null
                }
                else -> toraResults(html, count) ?: return unavailable()
            }
            if (items.isEmpty()) ProductSearchOutcome.Empty(text)
            else ProductSearchOutcome.Found(text, items, null)
        } catch (e: ProductSourceException) {
            val reason = if (e.failure == OnlineFailure.RATE_LIMITED) "$name is limiting requests. Wait before trying again."
                else "$name could not return a public result. Try the browser."
            ProductSearchOutcome.Failed(e.failure, reason)
        } catch (_: MelonbooksResponseParser.ParseException) {
            unavailable()
        }
    }

    private fun unavailable() = ProductSearchOutcome.Failed(
        OnlineFailure.BAD_RESPONSE, "No verified $name listing on this page. Try the browser.")

    private fun itemUrl(raw: String): String? {
        if ("://" !in raw) return null
        val uri = runCatching { URI(ProviderLinks.validate(raw, spec)) }.getOrNull() ?: return null
        if (uri.host.lowercase().removePrefix("www.") != spec.host || spec.itemPath?.matches(uri.rawPath) != true) return null
        val base = spec.landingUrl!!.trimEnd('/').substringBefore("/tora/ec")
        if (id == "mb") {
            val key = uri.rawQuery.orEmpty().split('&').singleOrNull { it.startsWith("product_id=") }
                ?.substringAfter('=')?.takeIf { it.matches(Regex("[0-9]{1,12}")) } ?: return null
            return spec.itemTemplate!!.replace("{id}", key)
        }
        return base + uri.rawPath.trimEnd('/') + if (id == "tr") "/" else ""
    }

    private fun safeCover(raw: String?): String? {
        if (raw.isNullOrBlank() || raw.contains("bgLogo", true) || raw.contains("now_printing")) return null
        val url = if (raw.startsWith("//")) "https:$raw" else raw
        return runCatching { ProviderLinks.validate(url, spec) }.getOrNull()
    }

    private fun detail(url: String, html: String): ProductSearchResult? {
        val tags = META.findAll(html).take(160).map { it.value }.toList()
        fun meta(property: String) = tags.firstOrNull { attr(it, "property") == property }?.let { attr(it, "content") }
        val canonical = meta("og:url") ?: tags.firstOrNull { attr(it, "rel") == "canonical" }?.let { attr(it, "href") }
        if (canonical == null || itemUrl(canonical) != url) return null
        val key = if (id == "mb") url.substringAfter("product_id=") else url.trimEnd('/').substringAfterLast('/')
        val printed = if (id == "sy") SURUGA_TITLE.find(html)?.groupValues?.get(1) else null
        val title = HtmlText.clean(printed ?: meta("og:title") ?: return null)
        if (title.isBlank() || ERROR_PAGE.containsMatchIn(title)) return null
        val price = if (id == "sy") SURUGA_PRICE.find(html)?.groupValues?.get(1)?.plus("円") else null
        val image = if (id == "sy") SURUGA_IMAGE.find(html)?.groupValues?.get(1) else null
        return product(key, title, url, safeCover(image ?: meta("og:image")), price)
    }

    private fun product(key: String, title: String, url: String, image: String?, price: String? = null): ProductSearchResult {
        // Only known Suruga-ya doujin categories use "book / author / circle". Keep ambiguous names whole.
        val credits = if (id == "sy" && SURUGA_DOUJIN.matches(key)) {
            title.split(SURUGA_SEPARATOR, limit = 4).map { it.trim() }.takeIf { parts ->
                parts.size == 3 && parts.none { it.isBlank() || '/' in it || '／' in it } &&
                    !MULTIPLE_AUTHORS.containsMatchIn(parts[1])
            }
        } else null
        return ProductSearchResult(id = key, title = (credits?.get(0) ?: title).take(300),
            authors = listOfNotNull(credits?.get(1)), circle = credits?.get(2), publishedYear = null,
            publishers = emptyList(), pageCount = null, languages = emptyList(), coverUrl = image,
            detailUrl = url, source = name, providerId = id, identifier = key, priceText = price, isMarketplace = true)
    }

    /** Never use recommendations on a not-found, age-check or access-denied page. */
    private fun toraResults(html: String, count: Int): List<ProductSearchResult>? {
        if (ERROR_PAGE.containsMatchIn(html.take(8192))) return null
        val start = RESULT_LIST.find(html)?.range?.last ?: return null
        val region = html.substring(start + 1).substringBefore("</main>").substringBefore("おすすめ商品")
        val items = linkedMapOf<String, ProductSearchResult>()
        for (match in ANCHOR.findAll(region)) {
            val tag = match.groupValues[1]
            val href = attr(tag, "href") ?: continue
            val url = itemUrl(if (href.startsWith('/')) "https://ec.toranoana.jp$href" else href) ?: continue
            val image = IMG.find(match.groupValues[2])?.value.orEmpty()
            val title = HtmlText.clean(attr(tag, "title") ?: attr(image, "alt") ?: match.groupValues[2])
            if (title.isBlank()) continue
            val key = url.trimEnd('/').substringAfterLast('/')
            val cover = safeCover(attr(image, "data-src") ?: attr(image, "src"))
            items.putIfAbsent(key, product(key, title, url, cover))
            if (items.size == count) break
        }
        return items.values.toList().takeIf { it.isNotEmpty() || "0件" in region }
    }

    private companion object {
        private var lastSuruga: Long? = null
        @Synchronized private fun allowSurugaRequest(): Boolean {
            val now = System.nanoTime()
            if (lastSuruga?.let { now - it < TimeUnit.SECONDS.toNanos(30) } == true) return false
            lastSuruga = now
            return true
        }

        private val META = Regex("""(?i)<(?:meta|link)\s[^>]{1,2048}>""")
        private val ATTR = Regex("""(?i)(?:^|\s)([\w:-]+)\s*=\s*(?:"([^"]*)"|'([^']*)')""")
        private fun attr(tag: String, name: String): String? =
            ATTR.findAll(tag).firstOrNull { it.groupValues[1].equals(name, true) }
                ?.let { HtmlText.unescape(it.groupValues[2].ifEmpty { it.groupValues[3] }) }

        private val SURUGA_TITLE = Regex("""'item_name'\s*:\s*htmlDecode\('([^']{1,500})'\)""")
        private val SURUGA_PRICE = Regex("""'price'\s*:\s*([0-9]{1,9})\b""")
        private val SURUGA_DOUJIN = Regex("ZHOR[EO][0-9]+")
        private val SURUGA_SEPARATOR = Regex("""[\s\p{Z}]/[\s\p{Z}]""")
        private val MULTIPLE_AUTHORS = Regex("""[,，、;；&＆+＋×・]|\s+and\s+|ほか|他$""", RegexOption.IGNORE_CASE)
        private val SURUGA_IMAGE = Regex("""name="image_m"\s+value="([^"]{1,1024})"""")
        private val ERROR_PAGE = Regex("アクセスエラー|ページが見つかりません|年齢確認|Access Denied|Just a moment", RegexOption.IGNORE_CASE)
        private val RESULT_LIST = Regex("""(?i)<(?:div|ul|section)\s[^>]{0,300}(?:search-result|item-list|product-list|catalog-list)[^>]{0,300}>""")
        private val ANCHOR = Regex("""(?is)<a\s([^>]{1,1500})>(.{1,2500}?)</a>""")
        private val IMG = Regex("""(?i)<img\s[^>]{1,1600}>""")
    }
}
