// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.webkit.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.core.graphics.createBitmap
import com.bookcovermatcher.online.LensCaption
import com.bookcovermatcher.online.LensPage
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

internal class LensSelection(
    val sources: List<LensPage.Match>,
    val image: Bitmap?,
    val all: Boolean,
    val caption: String = "",
    val redirect: String? = null,
)

/** Draw the visible part of the selected image in memory, including any provider-applied blur.
 * Never fetch arbitrary thumbnail URLs or capture other windows. */
private fun WebView.preview(bounds: JSONArray?, x: Float, y: Float): Bitmap? {
    if (bounds == null || bounds.length() != 4 || width == 0 || height == 0) return null
    val values = List(4) { bounds.optDouble(it).toFloat().coerceIn(0f, 1f) }
    val (left, top, right, bottom) = values
    if (x !in left..right || y !in top..bottom) return null
    val w = (right - left) * width
    val h = (bottom - top) * height
    if (minOf(w, h) < 24f) return null
    val ratio = minOf(1f, 1200f / maxOf(w, h))
    return runCatching {
        createBitmap((w * ratio).roundToInt(), (h * ratio).roundToInt()).also {
            val canvas = Canvas(it)
            canvas.scale(ratio, ratio)
            canvas.translate(-scrollX - left * width, -scrollY - top * height)
            draw(canvas)
        }
    }.getOrNull()
}

internal fun WebView.pickLensResult(
    x: Float?, y: Float?, current: () -> Boolean, show: (LensSelection) -> Unit,
) {
    val page = url ?: return
    if (LensPage.route(page, false) != LensPage.Route.Search) return
    val all = x == null || y == null
    val script = if (x == null || y == null) LensPage.RESULT_LINKS else LensPage.hitTest(x, y)
    val startX = scrollX
    val startY = scrollY
    evaluateJavascript(script) { raw ->
        if (!isAttachedToWindow || url != page || !current()) return@evaluateJavascript
        val card = if (all) null else runCatching { JSONObject(raw) }.getOrNull()
        val links = if (all) runCatching { JSONArray(raw) }.getOrNull() else card?.optJSONArray("links")
        val image = if (x != null && y != null && startX == scrollX && startY == scrollY)
            preview(card?.optJSONArray("box"), x, y) else null
        val candidates = card?.optJSONArray("productLinks")
        val sources = if (candidates == null) {
            LensPage.sources((0 until (links?.length() ?: 0)).asSequence().map { links!!.optString(it) })
        } else if (image != null && candidates.length() in 1..12) {
            listOfNotNull(LensPage.cardProduct(List(candidates.length()) { candidates.optString(it) }))
        } else emptyList()
        val label = card?.optString(if (candidates == null) "caption" else "productCaption").orEmpty()
        val redirect = if (sources.isEmpty() && image != null)
            card?.optString("redirect")?.let(LensPage::googleRedirect) else null
        val caption = if (redirect != null) label
            else sources.singleOrNull()?.let { LensCaption.title(label, it.url) }.orEmpty()
        show(LensSelection(sources, image, all, caption, redirect))
    }
}

@Composable
internal fun LensPickerActions(armed: Boolean, arm: () -> Unit, links: () -> Unit, settings: () -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content),
        verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content)) {
        FilledTonalButton(arm, Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(WorkspaceSpacing.nestedPanel)) {
            Text(if (armed) "Cancel pick" else "Pick result")
        }
        OutlinedButton(links, Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(WorkspaceSpacing.nestedPanel)) {
            Text("Page links")
        }
        TextButton(settings, Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(WorkspaceSpacing.nestedPanel)) {
            Text("SafeSearch")
        }
    }
}

@Composable
internal fun LensSelectionDialog(
    selection: LensSelection, pick: (String) -> Unit, useImage: (Bitmap) -> Unit,
    links: () -> Unit, dismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(if (selection.all) "Page links" else "Selected result") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content)) {
                selection.image?.let { image ->
                    Image(image.asImageBitmap(), "Visible result preview", Modifier.fillMaxWidth().heightIn(max = 190.dp))
                    FilledTonalButton({ useImage(image) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("Use image as cover")
                    }
                }
                if (selection.redirect != null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("Checking this Google link…")
                } else if (selection.sources.isEmpty()) {
                    Text(if (selection.all) "No page links found. Open the result in Google, then try again."
                         else "No page link on this card. Open its preview or check Page links.")
                    if (!selection.all) OutlinedButton(links, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("Page links")
                    }
                } else {
                    if (selection.caption.isNotBlank()) {
                        Text(selection.caption, style = MaterialTheme.typography.titleMedium)
                        Text("Import this link and review the suggested details.")
                    } else if (selection.sources.any { com.bookcovermatcher.online.LensProductTitle.supports(it.url) }) {
                        Text("Choose a source to import. BCM checks supported shops for a missing title using the product ID.")
                    } else Text("Choose a source to import. Exact products can fill the record.")
                    selection.sources.forEach { source ->
                        OutlinedButton({ pick(source.url) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text(source.label, Modifier.fillMaxWidth(), textAlign = TextAlign.Start)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(dismiss) { Text("Back to Lens") } },
    )
}

@SuppressLint("SetJavaScriptEnabled")
internal fun WebView.configureLens() {
    isSaveEnabled = false
    importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_YES
    settings.apply {
        javaScriptEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        cacheMode = WebSettings.LOAD_NO_CACHE
        javaScriptCanOpenWindowsAutomatically = false
        setSupportMultipleWindows(false)
    }
    CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
}
