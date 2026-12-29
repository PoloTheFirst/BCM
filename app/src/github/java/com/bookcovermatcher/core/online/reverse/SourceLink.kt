// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.core.online.reverse

import java.net.URI

/** A link deliberately returned by the reader. It is never crawled or attributed to an API. */
internal object SourceLink {
    /** Accept a browser's page title and one URL. Never guess between multiple destinations. */
    fun fromShare(text: String): String? {
        if (text.length > 8192 || text.any { it.category == CharCategory.FORMAT }) return null
        val links = text.split(Regex("\\s+")).filter { "://" in it }
        val value = links.singleOrNull() ?: return null
        return parse(value)?.toASCIIString()?.takeIf { it.length <= 2048 }
    }

    fun parse(raw: String): URI? {
        val value = raw.trim()
        if (value.length !in 10..2048 || value.any { it.isWhitespace() || it.isISOControl() }) return null
        val uri = runCatching { URI(value) }.getOrNull() ?: return null
        val host = uri.host ?: return null
        if (uri.scheme != "https" || uri.userInfo != null || uri.port !in listOf(-1, 443)) return null
        if ('.' !in host || host.substringAfterLast('.').none { it.isLetter() }) return null
        return uri
    }
}
