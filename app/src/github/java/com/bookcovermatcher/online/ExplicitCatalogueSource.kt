// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import com.bookcovermatcher.core.online.*
import com.bookcovermatcher.core.wishlist.MiniJson
import java.net.URI

/** Public metadata only. These sources are created by the optional database group. */
internal class ExplicitCatalogueSource(
    private val id: String,
    private val fetch: (url: String, body: String?) -> String = { url, body ->
        val client = HttpJsonClient(followGetRedirects = false)
        when {
            body != null -> client.postJson(url, body)
            url.startsWith("https://e-hentai.org/") -> client.getHtml(url)
            else -> client.getJson(url)
        }.body
    },
) : ProductSearchDataSource {
    private val spec = requireNotNull(ProviderCatalog.byId(id))
    override val name = spec.name
    override val maxResults = requireNotNull(ProviderCapabilities.of(id)).pageSize

    override fun search(query: String, limit: Int): ProductSearchOutcome {
        val text = query.trim()
        if (text.isBlank() || limit <= 0) return ProductSearchOutcome.Empty(text)
        val count = minOf(limit, maxResults)
        return try {
            val lookup = CatalogueLookup(text)
            // Recheck the route even for callers outside the search panel. Never fetch user-supplied URLs.
            val path = lookup.browserItem(spec)?.let { URI(it).rawPath.trimEnd('/') }
            val rows = when (id) {
                "mal" -> {
                    val key = path?.removePrefix("/manga/")?.substringBefore('/')
                    val suffix = key?.let { "/$it" } ?: "?q=${ProviderLinks.encode(text)}&limit=$count"
                    records(fetch("https://api.jikan.moe/v4/manga$suffix", null), key != null) { manga(it, key) }
                }
                "di" -> {
                    val slug = path?.substringAfterLast('/')
                    val suffix = slug?.let { "book/$it" } ?: "search?q=${ProviderLinks.encode(text)}"
                    records(fetch("https://api.doujinshi.info/v1/$suffix", null), slug != null) { book(it, slug) }
                }
                "eh" -> galleries(text, path, count)
                else -> invalid()
            }
            if (rows.isEmpty()) ProductSearchOutcome.Empty(text)
            else ProductSearchOutcome.Found(text, rows.distinctBy { it.id }.take(count), null)
        } catch (e: ProductSourceException) {
            failed(e.failure)
        } catch (_: MiniJson.JsonException) {
            failed(OnlineFailure.BAD_RESPONSE)
        } catch (_: ProviderLinks.UnsafeLinkException) {
            failed(OnlineFailure.BAD_RESPONSE)
        }
    }

    private fun failed(reason: OnlineFailure) = ProductSearchOutcome.Failed(
        reason, "$name could not return verified public records. Try the browser.")

    private fun invalid(): Nothing = throw ProductSourceException(OnlineFailure.BAD_RESPONSE, "Invalid catalogue response.")

    private fun json(body: String): Map<*, *> {
        if (!body.trimStart().startsWith("{")) checkGate(body)
        return MiniJson.parse(body) as? Map<*, *> ?: invalid()
    }

    private fun records(body: String, direct: Boolean, parse: (Map<*, *>) -> ProductSearchResult?): List<ProductSearchResult> {
        val response = json(body)
        val data = response["data"]
        val rows = if (direct) listOf(data as? Map<*, *> ?: invalid()) else data as? List<*> ?: invalid()
        val valid = rows.mapNotNull { (it as? Map<*, *>)?.let(parse) }
        if (valid.isEmpty() && (rows.isNotEmpty() || response["error"] != null)) invalid()
        return valid
    }

    // https://docs.api.jikan.moe/ — never trust arbitrary result URLs or third-party thumbnails.
    private fun manga(row: Map<*, *>, expected: String?): ProductSearchResult? {
        val key = row.number("mal_id") ?: return null
        if (expected != null && expected != key) return null
        val title = row.text("title_japanese") ?: row.text("title") ?: return null
        val authors = row.maps("authors").mapNotNull { it.text("name") }.distinct()
        val thumb = row.obj("images")?.obj("jpg")?.text("image_url")?.takeIf(MANGA_COVER::matches)
        return ProductSearchResult(
            id = key, title = title, authors = authors, publishedYear = row.obj("published")?.year("from"),
            publishers = emptyList(), pageCount = null, languages = emptyList(), coverUrl = thumb,
            detailUrl = "https://myanimelist.net/manga/$key", source = name, providerId = id, identifier = key,
        )
    }

    // https://doujinshi-info.github.io/documentation/ — book details may include tags, searches may omit them.
    private fun book(row: Map<*, *>, expected: String?): ProductSearchResult? {
        val slug = row.text("slug")?.takeIf(SLUG::matches) ?: return null
        if (expected != null && slug != expected) return null
        val key = row.text("id")?.takeIf(SLUG::matches) ?: return null
        val title = row.localized() ?: return null
        fun tags(type: String) = row.maps("tags").filter { it.obj("type")?.text("slug") == type }
            .mapNotNull { it.localized() }.distinct()
        return ProductSearchResult(
            id = key, title = title, authors = tags("artist"), circle = tags("circle").firstOrNull(),
            publishedYear = row.year("date_released"), publishers = emptyList(),
            pageCount = row.number("pages")?.toIntOrNull(), languages = emptyList(),
            coverUrl = row.text("cover")?.takeIf(BOOK_COVER::matches),
            detailUrl = "https://www.doujinshi.info/book/$slug", source = name, providerId = id,
            identifier = key, priceText = row.number("price")?.let { "¥$it" },
        )
    }

    private data class Gallery(val key: String, val token: String) {
        val link get() = "https://e-hentai.org/g/$key/$token/"
    }

    /** The public search supplies titles. A single read-only gdata query can supply the remaining fields.
     * https://ehwiki.org/wiki/API limits this to 25 gallery pairs. Never retrieve gallery pages or images. */
    private fun galleries(text: String, path: String?, count: Int): List<ProductSearchResult> {
        val hits = linkedMapOf<Gallery, String?>()
        if (path == null) {
            val html = fetch(spec.searchUrl(text), null)
            checkGate(html)
            for (link in GALLERY.findAll(html)) {
                val (key, token, rawTitle) = link.destructured
                val title = HtmlText.clean(rawTitle).takeIf { it.isNotBlank() } ?: continue
                hits[Gallery(key, token)] = title
                if (hits.size == count) break
            }
            if (hits.isEmpty()) {
                if (html.contains("No hits found", ignoreCase = true)) return emptyList()
                invalid()
            }
        } else {
            val (key, token) = path.removePrefix("/g/").split('/')
            hits[Gallery(key, token)] = null
        }
        val request = MiniJson.write(mapOf(
            "method" to "gdata", "gidlist" to hits.keys.map { listOf(it.key.toLong(), it.token) }, "namespace" to 1,
        ))
        val metadata = try {
            json(fetch("https://api.e-hentai.org/api.php", request)).maps("gmetadata").associateBy {
                Gallery(it.number("gid").orEmpty(), it.text("token").orEmpty())
            }
        } catch (e: ProductSourceException) {
            if (path != null) throw e
            emptyMap()
        } catch (e: MiniJson.JsonException) {
            if (path != null) throw e
            emptyMap()
        }
        return hits.mapNotNull { (gallery, listedTitle) ->
            val row = metadata[gallery]
            if (row?.get("expunged") == true || row?.get("error") != null) return@mapNotNull null
            val title = row?.text("title_jpn") ?: row?.text("title") ?: listedTitle ?: return@mapNotNull null
            val tags = (row?.get("tags") as? List<*>).orEmpty().filterIsInstance<String>()
            fun names(prefix: String) = tags.filter { it.startsWith(prefix) }
                .map { it.removePrefix(prefix).trim() }.filter { it.isNotBlank() }.distinct()
            ProductSearchResult(
                id = gallery.key, title = HtmlText.unescape(title), authors = names("artist:"),
                circle = names("group:").firstOrNull(), publishedYear = null, publishers = emptyList(),
                pageCount = row?.text("filecount")?.toIntOrNull()?.takeIf { it > 0 }, languages = names("language:"),
                coverUrl = null, detailUrl = gallery.link, source = name, providerId = id, identifier = gallery.key,
            )
        }.ifEmpty { invalid() }
    }

    private fun checkGate(body: String) {
        if (GATE.containsMatchIn(body.take(8192))) throw ProductSourceException(OnlineFailure.BLOCKED, "Access restricted.")
    }

    private fun Map<*, *>.text(key: String) = (get(key) as? String)?.trim()?.takeIf { it.isNotEmpty() }
    private fun Map<*, *>.obj(key: String) = get(key) as? Map<*, *>
    private fun Map<*, *>.maps(key: String) = (get(key) as? List<*>).orEmpty().filterIsInstance<Map<*, *>>()
    private fun Map<*, *>.localized() = obj("name")?.let { it.text("japanese") ?: it.text("english") ?: it.text("romaji") }
    private fun Map<*, *>.year(key: String) = text(key)?.take(4)?.toIntOrNull()?.takeIf { it in 1000..9999 }
    private fun Map<*, *>.number(key: String) = (get(key) as? Number)?.toDouble()
        ?.takeIf { it > 0 && it < 1e12 && it % 1.0 == 0.0 }?.toLong()?.toString()

    private companion object {
        val SLUG = Regex("[A-Za-z0-9_-]{1,100}")
        val MANGA_COVER = Regex("""https://cdn\.myanimelist\.net/images/manga/[0-9]+/[A-Za-z0-9_-]+\.(?:jpg|webp)""")
        val BOOK_COVER = Regex("""https://cdn\.doujinshi\.info/images/[A-Za-z0-9_-]+\.(?:jpg|png|webp)""")
        val GATE = Regex("access denied|just a moment|captcha|temporarily banned|verify you are human", RegexOption.IGNORE_CASE)
        val GALLERY = Regex(
            """<a\s+[^>]{0,300}?\bhref=["']https://e-hentai\.org/g/([0-9]{1,12})/([a-f0-9]{10})/["'][^>]{0,300}>\s*""" +
                """<div\s+class=["']glink["']>([^<]{1,1024})</div>""",
        )
    }
}
