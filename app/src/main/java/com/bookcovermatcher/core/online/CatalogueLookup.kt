// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher.core.online

/**
 * The user's text stays editable. Each active provider gets a separate request, or none.
 * In particular a pasted address must never become a keyword sent to unrelated services.
 */
internal class CatalogueLookup(raw: String) {
    private val text = OnlineQuery.foldWidth(raw).trim()
    private val fields = OnlineQuery.parse(text)
    val address = ADDRESS.containsMatchIn(text)
    private val targeted = TARGET.matchEntire(text)?.takeIf {
        ProviderCatalog.byId(it.groupValues[1])?.itemTemplate != null
    }
    val scoped: Boolean get() = targeted != null
    private val isbn = OnlineQuery.normalizeCode(text.removePrefixIgnoreCase("isbn:"))
        .takeIf { ISBN.matches(it) } ?: fields.code.takeIf { ISBN.matches(it) }
    private val workId = if (targeted != null) null else if (address) DlsiteResponseParser.workIdOf(text)
        else fields.code.takeIf { DlsiteResponseParser.isWorkId(it) }

    /** A named item (e.g. mb:1234) goes only to its own provider. */
    fun browserItem(spec: ProviderSpec): String? {
        if (address) {
            ProviderLinks.validate(text, spec)
            // Only provider-defined item routes qualify. Discard fragments and tracking parameters.
            val uri = java.net.URI(text)
            val path = uri.rawPath.orEmpty()
            val route = spec.itemPath
            val host = uri.host.lowercase().removePrefix("www.")
            if (host == spec.host && route != null && route.matches(path)) {
                val query = spec.itemParameter?.let { name ->
                    val id = uri.rawQuery.orEmpty().split('&').singleOrNull {
                        it.startsWith("$name=") && NUMBER.matches(it.substringAfter('='))
                    } ?: throw ProviderLinks.UnsafeLinkException("Missing item number.")
                    "?$id"
                }.orEmpty()
                return "https://${uri.host}$path$query"
            }
            throw ProviderLinks.UnsafeLinkException("Use a product page or a title.")
        }
        if (targeted != null) {
            if (!targeted.groupValues[1].equals(spec.id, true) || spec.itemTemplate == null ||
                !NUMBER.matches(targeted.groupValues[2])) {
                throw ProviderLinks.UnsafeLinkException("This ID belongs to another provider.")
            }
            return spec.itemTemplate.replace("{id}", targeted.groupValues[2])
        }
        if (workId != null && spec.id == DlsiteResponseParser.PROVIDER_ID) {
            return "${DlsiteResponseParser.SITE}/books/work/=/product_id/$workId.html"
        }
        return null
    }

    /** A null value means skip this provider. The caller must also check user selection and activation. */
    fun requestFor(spec: ProviderSpec): String? {
        if (!spec.selectable) return null
        if (workId != null) return workId.takeIf { spec.id == DlsiteResponseParser.PROVIDER_ID }
        if (address || targeted != null) return runCatching { browserItem(spec) }.getOrNull()
        if (spec.id == "sy") return null
        if (isbn != null) return "isbn:$isbn".takeIf { ProviderCapabilities.isSecondary(spec.id) }
        if (!ProviderCapabilities.canSearch(spec.id, fields)) return null
        when (spec.id) {
            DlsiteResponseParser.PROVIDER_ID, "mb", "tr" -> return fields.copy(author = "").keyword()
            "mal", "di" -> return fields.title.ifBlank { null }
            "eh" -> return fields.copy(code = "").keyword()
        }
        val terms = listOf(fields.code, fields.title, fields.author.takeIf { it.isNotBlank() }?.let {
            val author = if (' ' in it) "\"${it.replace("\"", "")}\"" else it
            if (spec.id == GoogleBooksResponseParser.PROVIDER_ID) "inauthor:$author" else "author:$author"
        })
        return terms.filterNotNull().filter { it.isNotBlank() }.joinToString(" ").ifBlank { null }
    }

    /** Strip field labels for a browser's free-text form. Keep ordinary text and spacing untouched. */
    fun browserTerms(query: String): String = if (FIELD.containsMatchIn(text)) fields.keyword() else query

    /**
     * Rank before the display cap. An exact title from the third provider must not disappear behind
     * the first provider's entire first page. Equal evidence keeps the site's original order.
     */
    fun rank(items: List<ProductSearchResult>, limit: Int): List<ProductSearchResult> {
        val unique = OnlineAggregator.merge(listOf(items), limit = items.size)
        return unique.map { item ->
            val score = when {
                workId != null && workId == item.id -> 2.0
                isbn != null && isbn == OnlineQuery.normalizeCode(item.identifier.orEmpty()) -> 2.0
                else -> {
                    val evidence = listOf(
                        fields.title to item.title,
                        fields.circle to item.circle.orEmpty(),
                        fields.author to item.authors.joinToString(" "),
                    ).filter { it.first.isNotBlank() }
                    if (evidence.isEmpty()) 0.0
                    else evidence.sumOf { (wanted, actual) ->
                        CandidateMatcher.similarity(wanted.take(300), actual.take(300))
                    } / evidence.size
                }
            }
            item to score
        }.sortedWith(compareByDescending<Pair<ProductSearchResult, Double>> { it.second }
            .thenBy { OnlineAggregator.rankOf(it.first) }).take(limit).map { it.first }
    }

    private fun String.removePrefixIgnoreCase(prefix: String) =
        if (startsWith(prefix, true)) drop(prefix.length) else this

    private companion object {
        val ADDRESS = Regex("""(?i)://|(?:^|\s)(?:www\.|//|https?:|file:|data:|mailto:|content:|javascript:)""")
        val TARGET = Regex("""([a-zA-Z]{2,8}):\s*([\s\S]*)""")
        val NUMBER = Regex("[0-9]{1,12}")
        val ISBN = Regex("""(?:97[89][0-9]{10}|[0-9]{9}[0-9X])""")
        val FIELD = Regex("""(?i)(?:^|\s)(?:title|t|circle|c|author|a|code|id|r):""")
    }
}
