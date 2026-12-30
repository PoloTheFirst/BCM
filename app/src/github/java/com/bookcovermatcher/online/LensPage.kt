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
    // Some cards carry the landing page on the card itself. Only read that field on
    // rendered cards. Do not inspect image sources, text, scripts or page state.
    const val RESULT_LINKS = """(() => {
        const links = new Set();
        for (const card of document.querySelectorAll('a[href], area[href], [data-lpage], [data-href], [data-imgrefurl]')) {
            const landing = card.getAttribute('data-lpage') || card.getAttribute('data-imgrefurl') || card.getAttribute('data-href');
            if (landing && landing.length <= 2048 && landing.startsWith('https://') &&
                card.getClientRects().length) {
                links.add(landing);
                if (links.size >= 160) break;
            }
            if (card.protocol !== 'https:' || card.username || card.password) continue;
            if (card.pathname === '/imgres' || card.pathname === '/url') {
                // A long thumbnail or tracking query can dwarf the actual page link.
                // Keep the wrapper origin and the single raw destination for route()
                // to validate and decode once. Never turn imgurl into a product link.
                if (card.href.length > 32768) continue;
                const keys = card.pathname === '/imgres' ? ['imgrefurl'] : ['url', 'q'];
                const fields = card.search.slice(1).split('&').filter(p => keys.includes(p.split('=', 1)[0]));
                if (fields.length !== 1) continue;
                const wrapped = card.origin + card.pathname + '?' + fields[0];
                if (wrapped.length <= 4096) links.add(wrapped);
            } else if (card.origin !== location.origin && card.href.length <= 2048 && card.getClientRects().length) {
                links.add(card.href);
            }
            if (links.size >= 160) break;
        }
        return Array.from(links);
    })()"""

    const val SAFE_SEARCH = "https://www.google.com/safesearch"

    /** Revisit only a GET search URL. Never replay the cover POST or carry an old safe override. */
    fun refreshSearch(raw: String): String? {
        if (route(raw, false) != Route.Search) return null
        val uri = URI(raw)
        if (uri.rawPath != "/search" || uri.host !in google || uri.host == "consent.google.com") return null
        val query = uri.rawQuery?.split('&')?.filterNot {
            URLDecoder.decode(it.substringBefore('='), "UTF-8").equals("safe", ignoreCase = true)
        }?.joinToString("&")?.takeIf { it.isNotBlank() } ?: return null
        return "https://${uri.rawAuthority}/search?$query" + (uri.rawFragment?.let { "#$it" } ?: "")
    }

    /** Keep non-product sources available for manual review. Image URLs are not landing pages. */
    fun sources(links: Sequence<String>): List<Match> = links.take(160).mapNotNull {
        val url = (route(it, true) as? Route.Result)?.url ?: return@mapNotNull null
        val uri = URI(url)
        if (uri.path.orEmpty().substringAfterLast('.', "").lowercase() in
            setOf("jpg", "jpeg", "gif", "webp", "png", "svg", "avif", "bmp", "ico")) return@mapNotNull null
        products(sequenceOf(url)).firstOrNull() ?: Match(url, url.removePrefix("https://"))
    }.distinctBy { it.url }.take(48).toList()

    // Only after an explicit pick. Use viewport fractions for zoom and density independence.
    // Inspect the nearest card, never the containing grid. Capture only rendered image bounds,
    // not image URLs, script state, page text or bytes from another origin.
    fun hitTest(x: Float, y: Float): String {
        require(x in 0f..1f && y in 0f..1f)
        return """(() => {
            const v = window.visualViewport || {width: innerWidth, height: innerHeight, offsetLeft: 0, offsetTop: 0};
            const x = $x * v.width + v.offsetLeft, y = $y * v.height + v.offsetTop;
            const target = document.elementFromPoint(x, y);
            if (!target) return null;
            const links = new Set();
            let box = null;
            const selector = 'a[href], [data-lpage], [data-href], [data-url], [data-imgrefurl]';
            function read(el) {
                for (const raw of [el.href, ...['data-lpage','data-imgrefurl','data-href','data-url'].map(k => el.getAttribute(k))]) {
                    if (typeof raw !== 'string' || !raw || raw.length > 32768 || links.size >= 12) continue;
                    if (!raw.startsWith('https://') && !raw.startsWith('/')) continue;
                    try {
                        const u = new URL(raw, location.href);
                        if (u.protocol !== 'https:' || u.username || u.password) continue;
                        if (u.origin === location.origin && !['/url','/imgres'].includes(u.pathname)) continue;
                        links.add(u.href);
                    } catch (_) {}
                }
            }
            function image(el) {
                if (box || !el.matches('img,[role="img"]') || (el.matches('img') && !el.naturalWidth)) return;
                const r = el.getBoundingClientRect();
                if (r.width < 32 || r.height < 32 || x < r.left || x > r.right || y < r.top || y > r.bottom) return;
                box = [(r.left-v.offsetLeft)/v.width,(r.top-v.offsetTop)/v.height,
                       (r.right-v.offsetLeft)/v.width,(r.bottom-v.offsetTop)/v.height];
            }
            for (let node=target, i=0; node && node !== document.body && i<8; node=node.parentElement,i++) {
                image(node);
                read(node);
                const bounds = node.getBoundingClientRect();
                if (bounds.height > v.height * 1.25 || bounds.width > v.width * 1.3) break;
                const images = node.querySelectorAll('img,[role="img"]');
                if (images.length > 12) break;
                let otherImages = 0;
                for (const img of images) {
                    const r = img.getBoundingClientRect();
                    if (r.width >= 48 && r.height >= 48) otherImages++;
                    image(img);
                }
                if (otherImages > 1) break;
                const children = node.querySelectorAll(selector);
                if (children.length > 10) break;
                for (const child of children) read(child);
                if (links.size && box) break;
            }
            return {links: Array.from(links), box};
        })()"""
    }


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
