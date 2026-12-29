// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import com.bookcovermatcher.core.online.reverse.SourceLink
import java.net.URI
import java.net.URLDecoder

/** A search page may navigate within Google. A picked source returns to BCM without opening it. */
internal object LensPage {
    const val START = "https://bcm.invalid/"
    private val google = setOf("lens.google.com", "www.google.com", "google.com", "images.google.com",
        "consent.google.com", "www.google.co.jp", "www.google.com.hk", "www.google.com.au")

    sealed interface Route {
        data object Search : Route
        data object Block : Route
        class Result(val url: String) : Route
    }

    fun route(raw: String, tapped: Boolean): Route {
        if (raw.length !in 10..32768) return Route.Block
        val uri = runCatching { URI(raw) }.getOrNull() ?: return Route.Block
        if (uri.scheme != "https" || uri.port !in setOf(-1, 443) || uri.rawUserInfo != null) return Route.Block
        val host = uri.host?.lowercase() ?: return Route.Block
        if (host !in google) return result(raw, tapped)
        val keys = when (uri.rawPath) {
            "/url" -> setOf("url", "q")
            "/imgres" -> setOf("imgrefurl")
            else -> return Route.Search
        }
        val param = uri.rawQuery.orEmpty().split('&').singleOrNull { it.substringBefore('=') in keys }
            ?: return Route.Block
        val value = runCatching { URLDecoder.decode(param.substringAfter('=', ""), "UTF-8") }.getOrNull()
            ?: return Route.Block
        return result(value, tapped)
    }

    private fun result(url: String, tapped: Boolean): Route {
        if (!tapped) return Route.Block
        val uri = SourceLink.parse(url) ?: return Route.Block
        val host = uri.host.lowercase()
        if (host in google || host == "bcm.invalid" ||
            listOf("google.com", "googleusercontent.com", "gstatic.com", "googleadservices.com", "doubleclick.net")
                .any { host == it || host.endsWith(".$it") }) return Route.Block
        val ascii = uri.toASCIIString()
        return if (ascii.length <= 2048) Route.Result(ascii) else Route.Block
    }

    // Lens draws a clickable card above its /imgres anchor. The real anchor can have zero
    // layout bounds. Read the page URL in imgrefurl, never the CDN thumbnail in imgurl.
    // Repeated navigation links should not exhaust the bounded result list before reaching
    // the image cards. Ignore same-page Google controls before sending candidate URLs to Kotlin.
    const val RESULT_LINKS = """(() => {
        const links = new Set();
        for (const a of document.links) {
            if (a.protocol !== 'https:' || a.href.length > 4096) continue;
            const wrapped = a.pathname === '/imgres' || a.pathname === '/url';
            if (!wrapped && (a.origin === location.origin || !a.getClientRects().length)) continue;
            links.add(a.href);
            if (links.size >= 160) break;
        }
        return Array.from(links);
    })()"""

    class Match(val url: String, val label: String)

    /** Project only recognized product pages into native actions. No provider requests here. */
    fun products(links: Sequence<String>): List<Match> = links.take(160).mapNotNull {
        val link = (route(it, tapped = true) as? Route.Result)?.url ?: return@mapNotNull null
        val request = DiscoveryRecord.productPage(link) ?: return@mapNotNull null
        // A database slug is a navigation label only. It must never become an opaque product ID.
        val key = request.productId ?: request.query.substringAfterLast('/').takeIf {
            request.providerId == "di" && it.isNotBlank()
        } ?: return@mapNotNull null
        val canonical = if (request.query.startsWith("https://")) request.query else link.substringBefore('?').substringBefore('#')
        if (DiscoveryRecord.productPage(canonical) != request) return@mapNotNull null
        Match(canonical, "${request.providerName} · $key")
    }.distinctBy { DiscoveryRecord.productPage(it.url) }.take(8).toList()

    /** A single user-initiated web upload. Only the re-encoded JPEG is in the form. No native JS bridge. */
    fun upload(base64: String): String {
        require(base64.isNotEmpty() && base64.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "+/=" })
        return """
            <!doctype html><meta name="viewport" content="width=device-width, initial-scale=1">
            <meta name="referrer" content="no-referrer">
            <meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline'; form-action https://lens.google.com https://www.google.com">
            <form method="post" enctype="multipart/form-data" action="https://lens.google.com/v3/upload">
            <input hidden type="file" name="encoded_image"></form>
            <script>
            const bytes = Uint8Array.from(atob('$base64'), c => c.charCodeAt(0));
            const dt = new DataTransfer();
            dt.items.add(new File([bytes], 'cover.jpg', {type:'image/jpeg'}));
            document.querySelector('input').files = dt.files;
            document.forms[0].submit();
            </script>
        """.trimIndent()
    }
}
