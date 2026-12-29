// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.ui

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.bookcovermatcher.MainViewModel
import com.bookcovermatcher.data.SavedWorkbook

/** Request access to the one chosen document. A read-only provider still permits import. */
internal object OpenWorkbookDocument : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: android.content.Context, input: Array<String>): android.content.Intent =
        super.createIntent(context, input).addFlags(
            android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION,
        )
}

/** A device may have no document provider or a profile that blocks Android Files. */
internal fun launchWorkbookDocument(launch: (Array<String>) -> Unit): Boolean = try {
    launch(arrayOf("*/*"))
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}

internal val LocalGooglePicker = androidx.compose.runtime.staticCompositionLocalOf<(SavedWorkbook?) -> Unit> {
    error("Missing Drive picker host")
}

/** Ask Android for one document. No private provider authority, account scope or silent fallback. */
@Composable
internal fun rememberDrivePicker(vm: MainViewModel): () -> Unit {
    val googlePicker = LocalGooglePicker.current
    var show by rememberSaveable { mutableStateOf(false) }
    var unavailable by rememberSaveable { mutableStateOf(false) }
    val documents = rememberLauncherForActivityResult(OpenWorkbookDocument) { uri ->
        if (uri != null) vm.importWorkbook(uri, validateDocument = true, activate = true)
    }
    if (show) DriveChoiceDialog(
        unavailable = unavailable,
        onPicker = { show = false; googlePicker(null) },
        onFiles = {
            show = false
            if (!launchWorkbookDocument { documents.launch(it) }) {
                show = true
                unavailable = true
            }
        },
        onDismiss = { show = false },
    )
    return { unavailable = false; show = true }
}

@Composable
internal fun DriveChoiceDialog(
    unavailable: Boolean,
    onPicker: () -> Unit,
    onFiles: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (unavailable) "Files unavailable" else "Open from Google Drive") },
        text = {
            val caption = MaterialTheme.typography.bodyMedium
            val muted = MaterialTheme.colorScheme.onSurfaceVariant
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content),
            ) {
                Text("Choose your account, select one .xlsx or .xlsm workbook and tap Insert.")
                Button(
                    onClick = onPicker,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) { Text("Google Picker", textAlign = TextAlign.Center) }
                Text("You’ll review changes before saving.", style = caption, color = muted)
                HorizontalDivider()
                if (unavailable) {
                    Text("Android Files is unavailable. Enable it or use Google Picker above.")
                } else {
                    Text("In Android Files, open the side menu and choose Drive.", style = caption, color = muted)
                    OutlinedButton(
                        onClick = onFiles,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    ) { Text("Open Android Files", textAlign = TextAlign.Center) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") }
        },
    )
}
