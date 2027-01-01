// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import com.bookcovermatcher.core.online.HtmlText
import com.bookcovermatcher.core.online.reverse.SourceLink
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

/** Optional lookup for a single chosen product. Never request a URL supplied by the WebView. */
internal object LensProductTitle {
    private val minne = Regex("/items/([1-9][0-9]{0,15})/?")
    private val creema = Regex("/item/([1-9][0-9]{0,15})/detail/?")
    private val booth = Regex("/(?:ja/|en/)?items/([1-9][0-9]{0,15})/?")
    private val boothHost = Regex("""(?:[a-z0-9-]+\.)?booth\.pm""")
    private val mercari = Regex("/item/(m[0-9]{8,15})/?")
    private val amazon = Regex("/(?:-/[a-z]{2}/)?(?:[^/]+/)?(?:dp|gp/product)/([A-Z0-9]{10})(?:/ref=[^/]*)?/?")

    private val baseHost = Regex("""(?!www\.|xn--)([a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)\.thebase\.in""")
    private val baseItem = Regex("/items/[1-9][0-9]{0,15}")

    /** A BASE item belongs to its seller. Never merge the same number across two shops. */
    internal fun baseSeller(uri: URI): String? {
        val host = uri.host?.lowercase() ?: return null
        if (uri.scheme != "https" || uri.rawAuthority.lowercase() != host || !baseItem.matches(uri.rawPath)) return null
        return baseHost.matchEntire(host)?.groupValues?.get(1)
    }

    // Rebuild provider routes. Drop affiliate tags, query strings and localized slugs.
    internal fun listing(raw: String): String? {
        val uri = SourceLink.parse(raw) ?: return null
        val host = uri.host.lowercase()
        baseSeller(uri)?.let { seller -> return "https://$seller.thebase.in/items/${uri.rawPath.substringAfterLast('/')}" }
        fun item(pattern: Regex, prefix: String, suffix: String = "") =
            pattern.matchEntire(uri.rawPath)?.groupValues?.get(1)?.let { "https://$prefix$it$suffix" }
        return when (host) {
            "minne.com", "www.minne.com" -> item(minne, "minne.com/items/")
            "creema.jp", "www.creema.jp", "tw.creema.net" -> item(creema, "www.creema.jp/item/", "/detail")
            "jp.mercari.com" -> item(mercari, "jp.mercari.com/item/")
            "amazon.co.jp", "www.amazon.co.jp" -> item(amazon, "www.amazon.co.jp/dp/")
            else -> if (boothHost.matches(host)) item(booth, "booth.pm/ja/items/") else null
        }
    }

    fun supports(url: String) = listing(url) != null

    suspend fun lookup(url: String): String = runInterruptible(Dispatchers.IO) {
        resolve(url) { it.openConnection() as HttpURLConnection }
    }

    internal fun resolve(url: String, connect: (URL) -> HttpURLConnection): String {
        val target = listing(url) ?: return ""
        val start = System.nanoTime()
        return try {
            // Minne routes a cookie-free first visit to the same product with this fixed flag.
            // Construct it locally. Never replay a Location header or a caller's query string.
            val endpoint = if (target.startsWith("https://minne.com/")) "$target?_session_init" else target
            val connection = connect(URL(endpoint))
            try {
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.connectTimeout = 3000
                connection.readTimeout = 3000
                connection.setRequestProperty("User-Agent", "BookCoverMatcher/3.0 (Android; on-device cover matcher)")
                connection.setRequestProperty("Accept", "text/html,application/xhtml+xml")
                connection.setRequestProperty("Accept-Language", "ja")
                if (connection.responseCode != HttpURLConnection.HTTP_OK) return ""
                val type = connection.contentType?.substringBefore(';')?.trim()?.lowercase()
                if (type != "text/html" && type != "application/xhtml+xml") return ""
                // Keep only the head, even for a very long or slow response.
                val bytes = ByteArray(512 * 1024)
                var size = 0
                connection.inputStream.use { input ->
                    while (size < bytes.size) {
                        if (Thread.currentThread().isInterrupted || System.nanoTime() - start > 6_000_000_000L) return ""
                        val n = input.read(bytes, size, minOf(8192, bytes.size - size))
                        if (n <= 0) break
                        val from = (size - 6).coerceAtLeast(0)
                        size += n
                        if (String(bytes, from, size - from, Charsets.US_ASCII).contains("</head>", true)) break
                    }
                }
                parse(target, String(bytes, 0, size, Charsets.UTF_8))
            } finally {
                connection.disconnect()
            }
        } catch (_: IOException) {
            ""
        } catch (_: SecurityException) {
            ""
        }
    }

    private val markers = Regex("""(?i)<!--|<(?:script|style|title|meta|link|body|/head)\b""")
    private val attributes = Regex("""(?i)\s+([\w:-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>"']+))""")
    private val errorTitle = Regex(
        "アクセスエラー|ページが見つかりません|年齢確認|access denied|just a moment|robot check|captcha|not found",
        RegexOption.IGNORE_CASE,
    )

    /** Require the page's declared identity. Ignore scripts, comments, recommendations and navigation. */
    private fun parse(target: String, html: String): String {
        val seller = baseSeller(URI(target))
        var siteName: String? = null
        var verified = false
        var pos = 0
        var title: String? = null
        var documentTitle: String? = null
        while (pos < html.length) {
            val marker = markers.find(html, pos) ?: break
            val tag = marker.value.drop(1).lowercase()
            if (tag == "body" || tag == "/head") break
            val closing = when (tag) {
                "!--" -> "-->"
                "script", "style", "title" -> "</$tag>"
                else -> ">"
            }
            val start = marker.range.last + 1
            val end = html.indexOf(closing, start, ignoreCase = true)
            if (end < 0) break
            pos = end + closing.length
            if (end - start > 4096) continue
            if (tag == "title") documentTitle = HtmlText.unescape(html.substring(start, end).substringAfter('>')).trim()
            if (tag != "meta" && tag != "link") continue
            val attrs = attributes.findAll(html.substring(start, end)).associate {
                it.groupValues[1].lowercase() to HtmlText.unescape(it.groupValues.drop(2).firstOrNull(String::isNotEmpty).orEmpty())
            }
            val name = (if (tag == "link") attrs["rel"] else attrs["property"] ?: attrs["name"])?.lowercase()
            val value = attrs[if (tag == "link") "href" else "content"] ?: continue
            when (name) {
                "og:url", "canonical" -> {
                    if (seller != null) {
                        if ((name == "canonical") != (tag == "link") || value != target) return ""
                    } else if (listing(value) != target) return ""
                    verified = true
                }
                "og:title" -> {
                    if (seller != null && tag != "meta") return ""
                    if (title != null && title != value) return ""
                    title = value
                }
                "og:site_name" -> if (seller != null && tag == "meta") {
                    if (siteName != null && siteName != value) return ""
                    siteName = value
                }
            }
        }
        if (!verified) return ""
        val raw = if (target.startsWith("https://www.amazon.co.jp/")) {
            // A book page often has a canonical link and a structured document title but no OG title.
            val text = title ?: documentTitle ?: return ""
            text.removePrefix("Amazon.co.jp: ").substringBefore(" | ").substringBefore(" eBook : ")
                .removeSuffix(" (Japanese Edition)")
        } else if (seller != null) {
            // BASE appends its store attribution to the OG title. Only remove the
            // declared shop's suffix once the seller and item URL both match.
            val text = title ?: return ""
            val shop = siteName ?: seller
            if (shop.length !in 1..80 || shop.any { it in "|｜<>" || it.isISOControl() }) return ""
            val cleaned = text.removeSuffix(" | $shop powered by BASE")
            if (cleaned.contains("powered by BASE", ignoreCase = true)) return ""
            cleaned
        } else title ?: return ""
        if (errorTitle.containsMatchIn(raw)) return ""
        return LensCaption.title(raw, target)
    }
}
