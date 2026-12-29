// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.bookcovermatcher.AppTab
import com.bookcovermatcher.MainViewModel
import com.bookcovermatcher.SearchResultsTab
import com.bookcovermatcher.core.online.reverse.SourceLink

/** Preview shared text locally. Do not fetch a page, run a search, or create a record here. */
@Composable
internal fun SharedSourceReview(vm: MainViewModel, text: String, dismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var pending by remember(text) { mutableStateOf(false) }
    val link = remember(text) { SourceLink.fromShare(text) }
    val online by vm.online.ui.collectAsState()
    val discovery = vm.online.discovery
    val available = discovery?.reverseAvailable?.invoke() == true
    var title by remember(text) { mutableStateOf("") }
    var failed by remember(text) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text("Review shared source") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    link == null -> Text("Share one HTTPS page from your browser, or paste its link in Image search.")
                    !available -> Text("Enable Reverse image discovery in Plugins before sharing a source.")
                    else -> {
                        Text(java.net.URI(link).host, style = MaterialTheme.typography.titleMedium)
                        Text(link, style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(title, { title = it.take(300) }, Modifier.fillMaxWidth(),
                            singleLine = true, label = { Text("Title (optional)") })
                        Text(if (online.enabled) "Add this page to Image results for review. The link stays closed."
                            else "Adding a source turns on online services. The link stays closed and no cover is sent.")
                        if (failed) Text("The source could not be added. Check your plugins and try again.",
                            color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            if (link != null && available && discovery != null) {
                Button(enabled = !pending, onClick = {
                    if (pending) return@Button
                    pending = true
                    scope.launch {
                        vm.restoreLensReturn()
                        if (vm.online.discovery !== discovery || !discovery.reverseAvailable()) {
                            failed = true
                        } else {
                            if (!online.enabled) vm.online.setEnabled(true)
                            if (discovery.addSourceLink(link, title)) {
                                discovery.showLinkForm(false)
                                vm.online.openCoverTools()
                                vm.selectSearchTab(SearchResultsTab.ONLINE)
                                vm.selectTab(AppTab.SEARCH)
                                dismiss()
                            } else failed = true
                        }
                        pending = false
                    }
                }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(if (online.enabled) "Add to review" else "Turn on and add")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = dismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (link != null && available) "Cancel" else "Close")
            }
        },
    )
}
