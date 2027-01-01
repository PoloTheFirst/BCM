// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.ui

import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.text.style.TextAlign
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bookcovermatcher.MainViewModel
import com.bookcovermatcher.UiState
import com.bookcovermatcher.data.*
import com.bookcovermatcher.ui.theme.Palette
import java.text.DateFormat
import java.util.Date

@Composable
fun WorkbookSourceInfo(entry: SavedWorkbook, ui: UiState, vm: MainViewModel, compact: Boolean = false) {
    var expanded by rememberSaveable(entry.id) { mutableStateOf(false) }
    var confirmAccount by rememberSaveable(entry.id) { mutableStateOf(false) }
    var importVersion by rememberSaveable(entry.id) { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(OpenWorkbookDocument) { uri ->
        if (uri != null) {
            expanded = false
            if (importVersion) vm.importWorkbook(uri, validateDocument = true, activate = true)
            else vm.relinkLocalWorkbook(entry.id, uri)
        }
    }
    var filesUnavailable by rememberSaveable(entry.id) { mutableStateOf(false) }
    fun launchFiles(importNew: Boolean) {
        importVersion = importNew
        filesUnavailable = !launchWorkbookDocument { picker.launch(it) }
    }
    val googlePicker = LocalGooglePicker.current
    val picked = com.bookcovermatcher.data.googledrive.SelectedDriveFile.isPickerLink(entry)
    val migrateDrive = !picked && WorkbookSourceStatus.needsDriveRelink(entry)
    val oneDrive = entry.origin == WorkbookOrigin.ONEDRIVE
    val local = entry.origin == WorkbookOrigin.LOCAL
    val account = ui.microsoftAccount
    val signedIn = ui.oneDrive.signedIn
    val provider = when (entry.origin) {
        WorkbookOrigin.LOCAL -> "Device / document provider"
        WorkbookOrigin.ONEDRIVE -> "OneDrive"
        WorkbookOrigin.GOOGLE_DRIVE -> "Google Drive"
    }
    val label = when {
        local -> provider
        picked -> savedSourceName(entry)
        else -> "$provider · ${entry.remote?.accountLabel ?: "Account not recorded"}"
    }
    val problem = when {
        migrateDrive -> WorkbookSourceStatus.RELINK_DRIVE
        oneDrive -> WorkbookSourceStatus.accountProblem(entry, account, signedIn)
        else -> null
    }
    val observation = ui.sourceChecks[entry.id]
    // Picker rechecks can verify the same saved bytes without downloading a new copy.
    val lastVerified = if (picked) observation?.lastVerifiedAt ?: entry.remote?.checkedAt else entry.remote?.checkedAt
    val status = problem ?: observation?.text ?: if (local) {
        if (entry.local == null) "Unlinked · original location not recorded" else "Linked · not checked this session"
    } else "Linked · not checked this session"

    val openDetails = Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Show source details") {
        expanded = true
    }.heightIn(min = 48.dp).padding(vertical = 8.dp)
    if (compact) {
        Row(openDetails, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val summary = if (local && entry.local == null) "Local copy" else "$label · $status"
            Text(summary, Modifier.weight(1f), color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
            Text("Source details", color = Palette.Accent, style = MaterialTheme.typography.labelLarge)
        }
    } else {
        Column(openDetails, horizontalAlignment = Alignment.End) {
            Text(label, color = Palette.Text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.End)
            Text(status, color = Palette.Accent2, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.End)
            Text("Source details", color = Palette.Accent, style = MaterialTheme.typography.labelLarge)
        }
    }
    if (expanded) AlertDialog(
        onDismissRequest = { expanded = false },
        title = { Text("Workbook source") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(entry.displayName)
                Spacer(Modifier.height(8.dp))
                Text(label)
                Text(status)
                SavedCopyDetails(entry)
                if (picked) Text("Google Picker doesn't provide the folder. Use Rename in Saved workbooks to label this copy.")
                observation?.checkedAt?.let { Text("Last attempt: ${DateFormat.getDateTimeInstance().format(Date(it))}") }
                lastVerified?.let { Text("Last verified: ${DateFormat.getDateTimeInstance().format(Date(it))}") }
                Text("The saved copy remains available independently of the original.")
                if (filesUnavailable) {
                    Text("Android Files is unavailable. Check your document provider and try again. Your saved copy is unchanged.")
                }
                if (picked) {
                    Text("Check just this file. A changed workbook opens as a separate saved copy.")
                    TextButton(onClick = {
                        expanded = false
                        googlePicker(entry)
                    }, enabled = !ui.libraryBusy) { Text("Check source with Google Picker") }
                } else if (migrateDrive) {
                    Text("In Android Files, choose Drive and select the original workbook. BCM will replace the old account link only if the contents match your saved copy.")
                } else {
                    TextButton(onClick = { vm.checkWorkbookSource(entry.id, verifyContent = true) },
                        enabled = observation?.text != "Checking source…" && !ui.libraryBusy) { Text("Check source") }
                }
                if (local || migrateDrive || picked) {
                    val changed = entry.local?.takeIf { observation?.changed == true }
                    if (changed != null) {
                        Text("Import the current version to open it alongside your saved copy.")
                        TextButton(onClick = {
                            expanded = false
                            vm.importWorkbook(Uri.parse(changed.uri), validateDocument = true, activate = true)
                        }, enabled = !ui.libraryBusy) { Text("Import and open new version") }
                    }
                    TextButton(onClick = {
                        launchFiles(importNew = false)
                    }, enabled = !ui.libraryBusy) {
                        Text(if (migrateDrive) "Re-link Google Drive file" else "Re-link original file")
                    }
                    if (changed == null) TextButton(onClick = {
                        launchFiles(importNew = true)
                    }, enabled = !ui.libraryBusy) { Text("Import a new version") }
                } else if (oneDrive) {
                    TextButton(onClick = { expanded = false; vm.chooseCloudSource(entry.id) }) { Text("Choose source file to re-link") }
                    if (!signedIn || problem == "Different account signed in") TextButton(onClick = {
                        expanded = false
                        vm.openOneDriveBrowser()
                    }) { Text("Open $provider sign-in") }
                    if (entry.remote != null && entry.remote.accountKey == null && account != null && signedIn)
                        TextButton(onClick = { confirmAccount = true }) { Text("Confirm source account") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { expanded = false }) { Text("Close") } },
    )
    if (confirmAccount && oneDrive) AlertDialog(
        onDismissRequest = { confirmAccount = false },
        title = { Text("Confirm original account") },
        text = { Text("Only continue if ${account?.label ?: "this account"} is the account used to import this workbook. The app will verify access to its recorded file before saving this association. Saved workbook bytes will not change.") },
        confirmButton = { TextButton(onClick = { confirmAccount = false; vm.confirmSourceAccount(entry.id) }) { Text("Confirm and verify") } },
        dismissButton = { TextButton(onClick = { confirmAccount = false }) { Text("Cancel") } },
    )
}

@Composable
fun CloudImportLabel(provider: String, label: String?, signedIn: Boolean, expired: Boolean, signingIn: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("From $provider", color = Palette.Text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        Text(when {
            signingIn -> "Signing in…"
            expired -> "Session expired"
            !signedIn -> "Not signed in"
            else -> label ?: "Account unavailable"
        }, color = Palette.Muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
    }
}
