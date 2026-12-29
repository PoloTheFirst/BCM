// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import com.bookcovermatcher.ReverseCandidateUi
import com.bookcovermatcher.core.online.CandidateDecision
import com.bookcovermatcher.core.online.DlsiteResponseParser
import com.bookcovermatcher.core.online.ProductSearchOutcome
import com.bookcovermatcher.core.online.ProviderCatalog
import com.bookcovermatcher.core.online.reverse.SourceLink
import java.net.URI

/** Only the chosen result supplies fields. Never copy a display fallback, score or thumbnail into a record. */
internal object DiscoveryRecord {
    /** Matching a link is local. The UI checks the active selection before sending this one exact query. */
    data class Request(val providerId: String, val providerName: String, val query: String, val productId: String?)

    private fun dlsite(id: String) = Request(DlsiteResponseParser.PROVIDER_ID, DlsiteResponseParser.SOURCE_NAME, id, id)

    fun productPage(link: String): Request? = SourceLink.parse(link)?.let(::exact)

    private fun exact(uri: URI): Request? {
        DlsiteResponseParser.workIdOf(uri.toASCIIString())?.let { return dlsite(it) }
        val host = uri.host.lowercase().removePrefix("www.")
        val spec = ProviderCatalog.AUTOMATED.singleOrNull { it.host == host } ?: return null
        if (spec.itemPath?.matches(uri.rawPath.orEmpty()) != true) return null
        val path = uri.rawPath.trimEnd('/')
        val last = path.substringAfterLast('/')
        fun item(route: String, key: String?) = Request(spec.id, spec.name, route, key)
        // Rebuild the same route used by the provider. Do not forward fragments or referral data.
        return when (spec.id) {
            "mb" -> {
                val parameter = uri.rawQuery.orEmpty().split('&').singleOrNull { it.startsWith("product_id=") }
                    ?: return null
                val key = parameter.substringAfter('=').takeIf(NUMBER::matches) ?: return null
                item(spec.itemTemplate!!.replace("{id}", key), key)
            }
            "sy" -> item(spec.itemTemplate!!.replace("{id}", last), last)
            "tr" -> item("https://ec.toranoana.jp$path/", last)
            "mal" -> {
                val key = path.removePrefix("/manga/").substringBefore('/')
                item(spec.itemTemplate!!.replace("{id}", key), key)
            }
            // A book slug identifies the page. Only the matching API record supplies its opaque ID.
            "di" -> item("https://www.doujinshi.info/book/$last", null)
            // Both the gallery ID and token are required to match.
            "eh" -> item("https://e-hentai.org$path/", path.removePrefix("/g/").substringBefore('/'))
            else -> null
        }
    }

    private fun target(candidate: ReverseCandidateUi, uri: URI?): Request? {
        if (candidate.decision == CandidateDecision.REJECTED) return null
        if (uri != null) return exact(uri)
        if (candidate.sourceUrl != null || !candidate.isSauceNaoOnly) return null
        return candidate.productId.takeIf(DlsiteResponseParser::isWorkId)?.let(::dlsite)
    }

    fun request(candidate: ReverseCandidateUi): Request? {
        val match = target(candidate, candidate.sourceUrl?.let(SourceLink::parse)) ?: return null
        return match.takeIf { candidate.productId.isBlank() || candidate.productId == match.productId }
    }

    fun prepare(candidate: ReverseCandidateUi): ReverseCandidateUi? {
        if (candidate.decision == CandidateDecision.REJECTED) return null
        val uri = candidate.sourceUrl?.let(SourceLink::parse)
        val url = uri?.toASCIIString()
        val id = target(candidate, uri)?.productId.orEmpty()
        val title = candidate.title.trim().takeUnless {
            it == candidate.sourceUrl || it == candidate.productId || it == uri?.host || it == id
        }.orEmpty()
        if (url == null && title.isBlank() && id.isBlank() && candidate.author.isBlank() && candidate.circle.isBlank()) return null
        return candidate.copy(title = title, productId = id, sourceUrl = url)
    }

    /** Require one matching record, including its source, returned identifier and canonical product page. */
    fun enrich(candidate: ReverseCandidateUi, outcome: ProductSearchOutcome): ReverseCandidateUi? {
        val target = request(candidate) ?: return null
        val found = outcome as? ProductSearchOutcome.Found ?: return null
        if (found.query != target.query) return null
        val item = found.results.singleOrNull() ?: return null
        if (item.providerId != target.providerId || SourceLink.parse(item.detailUrl)?.let(::exact) != target) return null
        if (target.productId != null && target.productId != item.id) return null
        if (target.providerId == "di" && !BOOK_ID.matches(item.id)) return null
        if (!item.identifier.isNullOrBlank() && item.identifier != item.id) return null
        return candidate.copy(
            title = candidate.title.ifBlank { item.title },
            author = candidate.author.ifBlank { item.authors.joinToString() },
            circle = candidate.circle.ifBlank { item.circle.orEmpty() },
            productId = candidate.productId.ifBlank { item.id },
            sourceUrl = candidate.sourceUrl ?: item.detailUrl,
            price = candidate.price?.takeIf { it.isNotBlank() } ?: item.priceText,
            publisher = candidate.publisher?.takeIf { it.isNotBlank() } ?: item.publishers.joinToString().ifBlank { null },
        )
    }

    private val NUMBER = Regex("[0-9]{1,12}")
    private val BOOK_ID = Regex("[A-Za-z0-9_-]{1,100}")
}
