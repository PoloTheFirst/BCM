// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import java.net.URI

/** Optional review text for one explicitly selected card. The URL is never a source of title words. */
internal object LensCaption {
    private val spaces = Regex("""[\p{Z}\s]+""")
    private val price = Regex("""(?:[¥￥$]\s*[\d,]+(?:\.\d{2})?|[\d,]+\s*円)(?:\s*[（(]税込[）)])?""")
    private val shopSuffix = Regex(
        """(?:[｜|]|\s[-–—])\s*(?:Yahoo!(?:フリマ(?:（旧PayPayフリマ）)?|オークション)|""" +
            """メルカリ|ラクマ|駿河屋|とらのあな|メロンブックス|DLsite|MyAnimeList\.net)$""",
        RegexOption.IGNORE_CASE,
    )
    private val boothHost = Regex("""(?:[a-z0-9-]+\.)?booth\.pm""")
    private val boothItem = Regex("""/(?:ja/)?items/[1-9][0-9]*/?""")
    private val boothCaption = Regex("""同人誌 ?「([^「」]+)」 - ([^「」|｜<>]{1,80}) - BOOTH""")
    private val quotedZine = Regex("""同人誌 ?「([^「」]+)」""")
    private val minneItem = Regex("""/items/[1-9][0-9]*/?""")
    private val creemaItem = Regex("""/item/[1-9][0-9]*/detail/?""")
    private val yahooPrefix = Regex("""^Yahoo!オークション\s*[-–—]\s*""")
    private val seller = Regex("""の通販 by .{1,80}｜ラクマ$""")
    // Also embedded as a JS regex literal so a placeholder never suppresses a better heading.
    internal val boilerplate = Regex(
        """(?:google(?: lens| images)?|images?|all|visit(?: site)?|see more|more|open|cover|thumbnail|visual matches|exact matches|""" +
            """(?:view|open|visit|select|see|show)(?: the)? (?:image|page|website|result)|(?:book|product) (?:cover|photo|image)|""" +
            """(?:image|photo|result) ?(?:#?[0-9]+|from .*)|preview|photo|picture|shop|website|source|sponsored|""" +
            """amazon(?: japan)?|minne|creema|booth|mercari|画像を表示|表紙|サムネイル|サイトにアクセス|""" +
            """画像|すべて|検索結果|同人誌|中古|商品詳細|メルカリ|ラクマ|Yahoo!.*|DLsite|駿河屋|\d+\s*[×x]\s*\d+|""" +
            """(?:.* · )?[a-z]{0,8}\d{4,}|[a-z0-9.-]+\.[a-z]{2,})""",
        RegexOption.IGNORE_CASE,
    )

    private fun String.withoutShop() = replace(seller, "").replace(shopSuffix, "").trim()

    /** Keep the selected title as written. Discard truncated or ambiguous text instead of completing it. */
    fun title(raw: String, sourceUrl: String): String {
        if (raw.length !in 2..512 || raw.any { it.isISOControl() || it.category == CharCategory.FORMAT }) return ""
        val uri = URI(LensPage.landingPage(sourceUrl) ?: return "")
        if (uri.path.orEmpty().trim('/').isBlank()) return ""
        var text = raw.trim().replace(spaces, " ")
        if (text.contains("…") || text.contains("...") || text.contains("⋯") || text.contains("://")) return ""
        val host = uri.host.lowercase().removePrefix("www.")
        if (text.contains("Yahoo!", true) && host != "yahoo.co.jp" && !host.endsWith(".yahoo.co.jp")) return ""
        val booth = boothHost.matches(uri.host.lowercase())
        val zineListing = (host == "minne.com" && minneItem.matches(uri.rawPath)) ||
            (host in setOf("creema.jp", "tw.creema.net") && creemaItem.matches(uri.rawPath)) ||
            LensProductTitle.baseSeller(uri) != null
        if (zineListing && text.startsWith("同人誌") && '「' in text) {
            text = quotedZine.matchEntire(text)?.groupValues?.get(1)?.trim() ?: return ""
        } else if (text.endsWith(" - BOOTH", ignoreCase = true) || (booth && text.startsWith("同人誌"))) {
            if (!booth || !boothItem.matches(uri.rawPath)) return ""
            val (title, shop) = boothCaption.matchEntire(text)?.destructured ?: return ""
            if (shop.isBlank() || " - " in shop) return ""
            // The quoted title is already delimited. Keep its punctuation, dates and numbers.
            text = title.trim()
        } else {
            text = text.replace(yahooPrefix, "").withoutShop()
            price.find(text)?.let { match ->
                if (match.range.last != text.lastIndex) return ""
                text = text.take(match.range.first).trimEnd(' ', '|', '｜', '-', '–', '—').withoutShop()
            }
        }
        if (text.length !in 2..180 || text.first() in "=+-@" || text.count(Char::isLetter) < 2 ||
            text.any { it in "|｜<>\uFFFD" } || boilerplate.matches(text) ||
            text.contains(host, ignoreCase = true)) return ""
        return text
    }
}
