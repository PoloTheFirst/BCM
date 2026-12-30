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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.core.graphics.createBitmap
import com.bookcovermatcher.online.LensPage
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

internal class LensSelection(val sources: List<LensPage.Match>, val image: Bitmap?, val all: Boolean)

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
        val sources = LensPage.sources((0 until (links?.length() ?: 0)).asSequence().map { links!!.optString(it) })
        val image = if (x != null && y != null && startX == scrollX && startY == scrollY)
            preview(card?.optJSONArray("box"), x, y) else null
        show(LensSelection(sources, image, all))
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
                if (selection.sources.isEmpty()) {
                    Text(if (selection.all) "No page links found. Open the result in Google, then try again."
                         else "No page link on this card. Open its preview or check Page links.")
                    if (!selection.all) OutlinedButton(links, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("Page links")
                    }
                } else {
                    Text("Choose a source to import. Exact products can fill the record.")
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

/** Separate view with the same first-party cookies. No DOM inspection on the settings page. */
@Composable
internal fun LensSafetySettings(canRefresh: Boolean, back: () -> Unit, refresh: () -> Unit) {
    var failed by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = back, properties = DialogProperties(
        usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn,
    )) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(WorkspaceSpacing.card),
                verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content)) {
                    TextButton(back) { Text("Back to Lens") }
                    if (canRefresh) FilledTonalButton(refresh) { Text("Refresh results") }
                }
                Text("Choose Off for unblurred results if Google allows it. A locked setting can’t be changed here.")
                if (!canRefresh) Text("Changes may take effect on your next search.")
                if (failed) Text("Google’s settings are unavailable. Return to Lens and try again later.")
                else AndroidView(modifier = Modifier.weight(1f).fillMaxWidth(), factory = { context ->
                    WebView(context).apply {
                        configureLens()
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                                request.isForMainFrame && LensPage.route(request.url.toString(), false) != LensPage.Route.Search

                            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                                if (request.isForMainFrame) failed = true
                            }

                            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                                failed = true
                                return true
                            }
                        }
                        loadUrl(LensPage.SAFE_SEARCH)
                    }
                }, onRelease = { it.destroy() })
            }
        }
    }
}
