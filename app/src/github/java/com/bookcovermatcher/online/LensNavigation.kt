// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/** Use Google's current search only. The initial POST is never repeated or stored. */
internal object LensNavigation {
    // Only tabs Google offered for this search can switch modes. A forced udm=2 URL
    // can lose the Lens context and show an empty results page.
    const val OTHER_TAB = """(() => {
        if (location.pathname !== '/search') return null;
        let images, visual, all;
        for (const a of document.querySelectorAll('a, [role=tab]')) {
            if (a.textContent.length > 64) continue;
            const label = (a.innerText || '').trim();
            if (!label || label.length > 24 || !a.getClientRects().length ||
                getComputedStyle(a).visibility !== 'visible' || a.closest('[aria-hidden=true]')) continue;
            const active = a.matches('a:not([href])[aria-disabled=true],[aria-current=page],[aria-selected=true]') ||
                a.querySelector('[aria-current=page],[aria-selected=true]') !== null;
            const link = a.href || a.closest('a[href]')?.href || '';
            const item = {link, active};
            if (/^(Images|画像|圖片|图片)$/i.test(label)) images = item;
            else if (/^(Visual matches|見た目で一致|視覺相符項目|外觀相符的項目|视觉匹配项)$/i.test(label)) visual = item;
            else if (/^(All|すべて|全部)$/i.test(label)) all = item;
        }
        if (!all || !(images || visual)) return null;
        if (images?.active || visual?.active) return ['All', all.link];
        return ['Images', (images || visual).link];
    })()"""

    fun tab(page: String, destination: String): String? {
        val current = URI(LensPage.refreshSearch(page) ?: return null)
        val target = LensPage.refreshSearch(destination) ?: return null
        return target.takeIf { current.host == URI(it).host && it != page }
    }

    /** Resolve only a selected Google-owned wrapper. Never load, prefetch or follow the target. */
    fun resolve(redirect: String, connect: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection }): String? {
        val url = LensPage.googleRedirect(redirect) ?: return null
        return try {
            val connection = connect(URL(url))
            try {
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.connectTimeout = 3500
                connection.readTimeout = 4000
                if (connection.responseCode !in setOf(301, 302, 303, 307, 308)) return null
                val target = connection.getHeaderField("Location") ?: return null
                LensPage.landingPage(target)
            } finally {
                connection.disconnect()
            }
        } catch (_: java.io.IOException) { null }
    }
}
