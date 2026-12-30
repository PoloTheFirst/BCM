// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.ui

import android.annotation.SuppressLint
import android.webkit.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.core.view.doOnLayout
import com.bookcovermatcher.online.LensPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

// Inspect only Google's SafeSearch choices. The native action delegates to Google's own
// enabled option. Google remains responsible for any restrictions, consent and persistence.
private fun safeSearchChoice(selectOff: Boolean) = """
    (() => {
        if (location.origin + location.pathname !== '${LensPage.SAFE_SEARCH}') return 'unknown';
        const visible = e => {
            if (!e.getClientRects().length || getComputedStyle(e).visibility !== 'visible') return false;
            for (let p = e; p; p = p.parentElement) {
                if (p.matches('[hidden],[inert],[aria-hidden=true]') || getComputedStyle(p).opacity === '0') return false;
            }
            return true;
        };
        const radios = [...document.querySelectorAll('[role=radio][aria-checked]')].filter(visible);
        const off = radios.filter(r => /^(Off|オフ|關閉|关闭)(\s|$)/i.test(r.innerText.trim()));
        if (radios.length !== 3 || off.length !== 1 ||
            radios.filter(r => r.getAttribute('aria-checked') === 'true').length !== 1) return 'unknown';
        // Some WebView builds lay out this document at 100 CSS px. Restore
        // the viewport height so native taps hit the rendered radio group.
        const height = window.visualViewport?.height || innerHeight;
        if (document.documentElement.getBoundingClientRect().height <= 100 && height > 100) {
            document.documentElement.style.minHeight = height + 'px';
            document.body.style.minHeight = height + 'px';
        }
        const option = off[0];
        if (option.getAttribute('aria-checked') === 'true') return 'off';
        if (option.getAttribute('aria-checked') !== 'false' ||
            option.closest('[aria-disabled=true],[disabled],[aria-readonly=true]') ||
            option.querySelector('input:disabled') || getComputedStyle(option).pointerEvents === 'none' ||
            [...document.querySelectorAll('dialog,[role=dialog],[aria-modal=true]')].some(visible)) return 'unavailable';
        if ($selectOff) option.click();
        return 'available';
    })()
"""

private enum class SafeSearchState { Loading, Available, Off, Unavailable, Unknown }

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun LensSafetySettings(canRefresh: Boolean, back: () -> Unit, refresh: () -> Unit) {
    var failed by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf<WebView?>(null) }
    var state by remember { mutableStateOf(SafeSearchState.Loading) }
    var changing by remember { mutableStateOf(false) }
    var unconfirmed by remember { mutableStateOf(false) }

    // Google may hydrate the controls after onPageFinished or change them in place.
    // Read only a fixed state value. Never read cookies, account details or page contents.
    LaunchedEffect(loaded, failed) {
        val view = loaded ?: return@LaunchedEffect
        if (failed) return@LaunchedEffect
        while (isActive && loaded === view && view.isAttachedToWindow) {
            view.evaluateJavascript(safeSearchChoice(false)) { result ->
                if (loaded === view && !failed) {
                    state = when (result) {
                        "\"off\"" -> SafeSearchState.Off
                        "\"available\"" -> SafeSearchState.Available
                        "\"unavailable\"" -> SafeSearchState.Unavailable
                        else -> SafeSearchState.Unknown
                    }
                }
            }
            delay(if (changing) 250 else 1000)
        }
    }

    LaunchedEffect(changing) {
        if (!changing) return@LaunchedEffect
        val view = loaded
        // Google's checked state can update before its network request completes.
        // Wait for the change to settle, then check a fresh GET before reporting Off.
        delay(1600)
        if (view != null && loaded === view && !failed && state == SafeSearchState.Off) {
            withContext(Dispatchers.IO) { CookieManager.getInstance().flush() }
            if (loaded === view && !failed && view.isAttachedToWindow) {
                loaded = null
                state = SafeSearchState.Loading
                view.loadUrl(LensPage.SAFE_SEARCH)
            }
        }
        changing = false
    }

    Dialog(onDismissRequest = back, properties = DialogProperties(
        usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn,
    )) {
        Surface(Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(WorkspaceSpacing.card)) {
                val limit = maxHeight * .6f
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content)) {
                    FlowRow(
                        Modifier.fillMaxWidth().heightIn(max = limit).verticalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content),
                        verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content),
                    ) {
                        TextButton(back, Modifier.heightIn(min = 48.dp)) { Text("Back to Lens") }
                        if (canRefresh) FilledTonalButton(refresh, Modifier.heightIn(min = 48.dp),
                            enabled = !changing && (failed || state != SafeSearchState.Loading)) {
                            Text("Refresh results")
                        }
                        if (!failed && !changing && state == SafeSearchState.Available) {
                            Button(onClick = {
                                val view = loaded ?: return@Button
                                if (changing || !view.isAttachedToWindow) return@Button
                                changing = true
                                unconfirmed = true
                                view.evaluateJavascript(safeSearchChoice(true), null)
                            }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Turn off blur") }
                        }
                        val message = when {
                            failed -> "Google’s settings are unavailable. Return to Lens and try again later."
                            changing || state == SafeSearchState.Loading -> "Checking Google SafeSearch…"
                            state == SafeSearchState.Off -> "Google SafeSearch is off."
                            state == SafeSearchState.Unavailable -> "Google may have locked this setting or need confirmation below."
                            unconfirmed -> "Google hasn’t confirmed Off. Check the options below."
                            state == SafeSearchState.Available -> ""
                            else -> "Choose Off below if Google allows it."
                        }
                        if (message.isNotEmpty()) Text(message, Modifier.fillMaxWidth())
                        if (!canRefresh) Text("Changes may take effect on your next search.")
                    }
                    if (!failed) AndroidView(modifier = Modifier.weight(1f).fillMaxWidth(), factory = { context ->
                        WebView(context).apply {
                            configureLens()
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                                    request.isForMainFrame && LensPage.route(request.url.toString(), false) != LensPage.Route.Search

                                override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                                    loaded = null
                                    state = SafeSearchState.Loading
                                }

                                override fun onPageFinished(view: WebView, url: String) {
                                    if (url == view.url) loaded = view
                                }

                                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                                    if (request.isForMainFrame) failed = true
                                }

                                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                                    failed = true
                                    return true
                                }
                            }
                            // Loading during factory creation can give the settings page a 100px
                            // hit area even though Google draws the choices below it.
                            doOnLayout { post { if (isAttachedToWindow) loadUrl(LensPage.SAFE_SEARCH) } }
                        }
                    }, onRelease = { loaded = null; it.destroy() })
                }
            }
        }
    }
}
