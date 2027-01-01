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
            "/url", "/goto" -> setOf("url", "q")
            "/imgres" -> setOf("imgrefurl")
            else -> return Route.Search
        }
        val param = uri.rawQuery.orEmpty().split('&').singleOrNull {
            URLDecoder.decode(it.substringBefore('='), "UTF-8") in keys
        } ?: return Route.Block
        if (uri.rawPath == "/goto" && !param.startsWith("url=")) return Route.Block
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

    private val imageExtensions = setOf("jpg", "jpeg", "gif", "webp", "png", "svg", "avif", "bmp", "ico", "heic", "tiff", "jfif")
    private val redirectPattern = Regex(
        "https://www[.]google[.]com/goto[?]url=CA[A-Za-z0-9_-]{10,}(?:=|%3[Dd]){0,2}" +
            "(?:&gsessionid=[A-Za-z0-9_.-]{1,2048}(?:=|%3[Dd]){0,2})?"
    )

    /** An opaque, first-party redirect is for a single selection only. Never use it as a record URL. */
    fun googleRedirect(raw: String): String? = raw.takeIf { it.length <= 32768 && redirectPattern.matches(it) }

    // Lens overlays the photo. Its source is often a separate, zero-size /goto (All)
    // or /imgres (Images) anchor. Both scans must ignore placeholders and imgurl.
    // Keep the Google wrapper for route() to validate. Never run page code or read src.
    private val LINK_READER = """
        const google = new Set([${google.joinToString { "'$it'" }}]);
        const images = new Set([${imageExtensions.joinToString { "'$it'" }}]);
        const opaque = new RegExp('^${redirectPattern.pattern}$');
        const selector = 'a[href],area[href],[data-lpage],[data-imgrefurl],[data-href],[data-url]';
        function read(el, links, redirects) {
            if (!el.matches(selector)) return;
            const visible = el.getClientRects().length && getComputedStyle(el).visibility === 'visible';
            const values = [el.href];
            if (visible) {
                for (const key of ['data-lpage','data-imgrefurl','data-href','data-url']) {
                    values.push(el.getAttribute(key));
                }
            }
            for (const raw of values) {
                if (typeof raw !== 'string' || !raw || raw.length > 32768) continue;
                if (!raw.startsWith('https://') && !raw.startsWith('/')) continue;
                if (redirects && raw === el.href && opaque.test(raw)) {
                    redirects.set(raw, el);
                    continue;
                }
                try {
                    const u = new URL(raw, location.href);
                    if (u.protocol !== 'https:' || u.username || u.password || u.port) continue;
                    let link = u.href, page = u;
                    if (google.has(u.hostname)) {
                        if (!['/url','/goto','/imgres'].includes(u.pathname)) continue;
                        const keys = u.pathname === '/imgres' ? ['imgrefurl'] : ['url','q'];
                        const fields = [...u.searchParams].filter(([key]) => keys.includes(key));
                        if (fields.length !== 1) continue;
                        const [key, value] = fields[0];
                        if (u.pathname === '/goto' && key !== 'url') continue;
                        page = new URL(value);
                        link = u.origin + u.pathname + '?' + key + '=' + encodeURIComponent(value);
                        if (link.length > 4096) continue;
                    } else if (!visible) {
                        // display:contents anchors have no box of their own. Only
                        // a rendered child photo can associate one with a page.
                        const img = el.querySelector('img');
                        if (!img || !img.naturalWidth || !img.getClientRects().length ||
                            getComputedStyle(img).visibility !== 'visible') continue;
                    }
                    if (page.protocol !== 'https:' || page.username || page.password || page.port ||
                        google.has(page.hostname) || page.href.length > 2048) continue;
                    const file = decodeURIComponent(page.pathname).replace(/\/+$/, '').split('/').pop().split(';')[0];
                    if (file.includes('.') && images.has(file.split('.').pop().toLowerCase())) continue;
                    if (!links.has(page.href) || u.pathname === '/imgres') links.set(page.href, link);
                } catch (_) {}
            }
        }
    """

    val RESULT_LINKS = """(() => {
        $LINK_READER
        const links = new Map();
        for (const card of document.querySelectorAll(selector)) {
            read(card, links);
            if (links.size >= 160) break;
        }
        return Array.from(links.values()).slice(0, 160);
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

    /** Validate a selected page before associating its link or caption with a record. */
    fun landingPage(raw: String): String? {
        val url = (route(raw, tapped = true) as? Route.Result)?.url ?: return null
        val file = URI(url).path.orEmpty().trimEnd('/').substringAfterLast('/').substringBefore(';')
        return url.takeUnless { file.substringAfterLast('.', "").lowercase() in imageExtensions }
    }

    /** Keep non-product sources available for manual review. Image URLs are not landing pages. */
    fun sources(links: Sequence<String>): List<Match> = links.take(160).mapNotNull {
        val url = landingPage(it) ?: return@mapNotNull null
        products(sequenceOf(url)).firstOrNull() ?: Match(url, url.removePrefix("https://"))
    }.distinctBy { it.url }.take(48).toList()

    /** A split card can repeat a listing with different referral parameters or locale paths.
     * Require every candidate to identify the same exact product. sources() intentionally
     * skips invalid links for the page list, which would hide conflicts on a single card. */
    fun cardProduct(candidates: List<String>): Match? {
        if (candidates.size !in 1..12) return null
        var chosen: Match? = null
        for (candidate in candidates) {
            val page = landingPage(candidate) ?: return null
            val match = products(sequenceOf(page)).singleOrNull()
                ?: LensProductTitle.listing(page)?.let { Match(it, it.removePrefix("https://")) }
                ?: return null
            if (chosen != null && chosen.url != match.url) return null
            chosen = match
        }
        return chosen
    }

    // Only after an explicit pick. Keep the visible pixels and caption tied to one
    // image, even if the card only offers a Google preview with no source link yet.
    fun hitTest(x: Float, y: Float): String {
        require(x in 0f..1f && y in 0f..1f)
        return """(() => {
            $LINK_READER
            const v = window.visualViewport || {width: innerWidth, height: innerHeight, offsetLeft: 0, offsetTop: 0};
            const x = $x * v.width + v.offsetLeft, y = $y * v.height + v.offsetTop;
            const target = document.elementFromPoint(x, y);
            if (!target) return null;
            const links = new Map(), redirects = new Map();
            let box = null, picked = null, scope = null, nested = false;
            const cardSelector = 'article,figure,[role="listitem"],[data-snc]';
            const imageSelector = 'img,[role="img"]';
            function inspectImage(el) {
                if (el.matches('[role="img"]') && el.querySelector('img')) return false;
                const r = el.getBoundingClientRect();
                if (r.width < 32 || r.height < 32 || getComputedStyle(el).visibility !== 'visible') return false;
                if (!box && x >= r.left && x <= r.right && y >= r.top && y <= r.bottom &&
                    (!el.matches('img') || el.naturalWidth)) {
                    box = [(r.left-v.offsetLeft)/v.width,(r.top-v.offsetTop)/v.height,
                           (r.right-v.offsetLeft)/v.width,(r.bottom-v.offsetTop)/v.height];
                    picked = el;
                }
                return r.width >= 48 && r.height >= 48;
            }
            // A semantic image can wrap the tapped IMG, and the IMG itself can hold
            // both product attributes. Do not ignore any other image, even a hidden one.
            function onlyPickedPhoto(root) {
                if (!picked || !root.contains(picked)) return false;
                const photos = root.querySelectorAll(imageSelector);
                return photos.length <= 12 && Array.from(photos).every(el => el === picked ||
                    (picked.matches('img') && el.matches('[role="img"]') && el.contains(picked)));
            }
            for (let node=target, i=0; node && node !== document.body && i<18; node=node.parentElement,i++) {
                if (node.matches(imageSelector)) inspectImage(node);
                const bounds = node.getBoundingClientRect();
                if (bounds.height > v.height * 1.25 || bounds.width > v.width * 1.3) break;
                const photos = node.querySelectorAll(imageSelector);
                if (photos.length > 12 || Array.from(photos).filter(inspectImage).length > 1) break;
                const children = node.querySelectorAll(selector);
                if (children.length > 12) break;
                scope = node;
                read(node, links, redirects);
                for (const child of children) read(child, links, redirects);
                if ((links.size || redirects.size) && box) break;
                if (nested || node.matches('article,[role="listitem"],[data-snc]')) break;
                const tile = node.querySelector(':scope > [data-is-server-presized-tile]');
                if (tile) {
                    // A tile may wrap only the photo, with the title link beside the
                    // wrapper. Allow exactly its semantic parent, never a grid or list.
                    const owner = node.parentElement;
                    if (!picked || !tile.contains(picked) || !owner || !owner.matches(cardSelector) ||
                        owner.querySelector(cardSelector) || !onlyPickedPhoto(owner) ||
                        owner.querySelectorAll('[data-is-server-presized-tile]').length !== 1) break;
                    const anchors = owner.querySelectorAll(selector);
                    if (owner.matches(selector) || !anchors.length || anchors.length > 12 ||
                        Array.from(anchors).some(el => !el.matches('a[href]') ||
                            !(el.parentElement === owner || (el.parentElement.parentElement === owner &&
                              el.parentElement.matches('figcaption,h2,h3,h4,[role="heading"]'))))) break;
                    nested = true;
                }
            }
            // All and Images can put the source in a zero-sized link, with the
            // caption in a different anchor. Never borrow a neighbour's title.
            const placeholder = /^${LensCaption.boilerplate.pattern}$/i;
            function usable(value) {
                const text = (value || '').trim();
                return text.length >= 2 && text.length <= 300 && !placeholder.test(text) &&
                    !/[\r\n…⋯]|\.{3}|:\/\//.test(text) ? text : '';
            }
            function rendered(el) {
                return el.getClientRects().length && getComputedStyle(el).visibility === 'visible';
            }
            function selectedCaption() {
                if (!picked || !scope) return '';
                // A conflicting caption must not suppress a verified title lookup.
                const labels = new Set();
                function suggest(value) {
                    const text = usable(value);
                    if (text) labels.add(text.replace(/\s+/g, ' '));
                }
                function unique() { return labels.size === 1 ? labels.values().next().value : ''; }
                suggest(picked.getAttribute('alt'));
                suggest(picked.getAttribute('aria-label'));
                suggest(picked.getAttribute('title'));
                const fallback = unique();
                const card = scope.closest(cardSelector) || scope;
                function belongs(el) {
                    return card.contains(el) && (el.closest(cardSelector) || card) === card &&
                        !el.closest('aside,nav,footer,[role="navigation"]');
                }
                const photos = card.querySelectorAll(imageSelector);
                if (photos.length > 12 || Array.from(photos).filter(inspectImage).length > 1) return fallback;
                const targets = [card, ...card.querySelectorAll(selector)];
                if (targets.length > 13) return fallback;
                for (const el of targets) {
                    const pages = new Map(), jumps = new Map();
                    read(el, pages, jumps);
                    if ([...pages.keys()].some(url => !links.has(url)) ||
                        [...jumps.keys()].some(url => !redirects.has(url))) return fallback;
                    if (!pages.size && !jumps.size) continue;
                    if (rendered(el) && belongs(el) && el.matches('a,area')) {
                        suggest(el.getAttribute('aria-label'));
                        suggest(el.getAttribute('title'));
                        suggest(el.innerText);
                    }
                }
                for (const el of card.querySelectorAll('h2,h3,h4,[role="heading"],figcaption')) {
                    if (rendered(el) && belongs(el)) suggest(el.innerText);
                }
                const labelled = picked.closest('[aria-label]');
                if (labelled && belongs(labelled) && (!labels.size || labelled.matches('[role="img"]')))
                    suggest(labelled.getAttribute('aria-label'));
                return unique();
            }
            // Only native provider parsers can establish whether distinct URLs are aliases.
            // Keep candidates separate from actionable links until all of them agree.
            if (nested || links.size > 1 || (links.size && redirects.size)) {
                const empty = {links: [], box, caption: ''};
                if (!scope || !onlyPickedPhoto(scope) || !links.size || links.size > 12 ||
                    redirects.size || picked.closest('header,nav,footer,form[role="search"]') ||
                    scope.querySelector(cardSelector)) return empty;
                for (const el of [scope, ...scope.querySelectorAll(selector)]) {
                    if (!el.matches(selector)) continue;
                    const pages = new Map(), jumps = new Map();
                    read(el, pages, jumps);
                    if (!pages.size || jumps.size) return empty;
                }
                return {links: [], box, caption: '', productLinks: Array.from(links.values()),
                        productCaption: selectedCaption()};
            }
            // Opaque first-party redirects stay transient until a single pick is resolved.
            if (picked && !picked.closest('header,form[role="search"]') && !links.size && redirects.size === 1) {
                return {links: [], box, caption: selectedCaption(), redirect: redirects.keys().next().value};
            }
            const single = links.size === 1;
            return {links: single ? Array.from(links.values()) : [], box, caption: single ? selectedCaption() : ''};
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
