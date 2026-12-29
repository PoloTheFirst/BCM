// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.core.author

/** Only known profile images may select APK assets. Never open a path taken directly from Markdown. */
internal object AuthorArtwork {
    const val ROOT = "https://raw.githubusercontent.com/PoloTheFirst/PoloTheFirst/main/"
    val badges = setOf("version", "feature", "platform").flatMap { name ->
        listOf("docs/badges/$name-dark.svg", "docs/badges/$name-light.svg")
    }.toSet()
    val paths = badges + setOf("assets/2_PC-A.png", "assets/polothefirst.svg")

    fun asset(url: String, dark: Boolean): String? {
        val resolved = AuthorUrls.resolve(url) ?: return null
        val path = resolved.removePrefix(ROOT)
        val file = when {
            path in badges -> path.substringAfterLast('/').substringBefore('-') +
                if (dark) "-dark.svg" else "-light.svg"
            path == "assets/2_PC-A.png" -> "banner.webp"
            path == "assets/polothefirst.svg" -> "polothefirst.svg"
            resolved == "https://raw.githubusercontent.com/PoloTheFirst/PoloTheFirst/output/pacman-contribution-graph-dark.svg" ->
                "pacman-contribution-graph-dark.svg"
            resolved.startsWith("https://img.shields.io/badge/") -> {
                when (resolved.substringBefore('?').substringAfterLast('/').removePrefix("-").lowercase()) {
                    "bash-1f425f", "bash-1f425f.svg" -> "badge-bash.svg"
                    "java-ed8b00" -> "badge-java.svg"
                    "kotlin-d36391" -> "badge-kotlin.svg"
                    "git-f05032" -> "badge-git.svg"
                    else -> return null
                }
            }
            else -> return null
        }
        return "author/$file"
    }
}
