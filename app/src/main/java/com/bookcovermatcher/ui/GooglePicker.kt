// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.ui

import android.app.Activity
import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.bookcovermatcher.DrivePickerTarget
import com.bookcovermatcher.MainViewModel
import com.bookcovermatcher.core.remote.RemoteFailure
import com.bookcovermatcher.data.SavedWorkbook
import com.bookcovermatcher.data.googledrive.GoogleDriveImportOutcome
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationRequest.Prompt
import com.google.android.gms.auth.api.identity.AuthorizationRequest.ResourceParameter
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible

private const val FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
private val driveFileId = Regex("[A-Za-z0-9_-]{1,200}")

internal fun googlePickerRequest(existing: String?): AuthorizationRequest {
    val request = AuthorizationRequest.builder()
        .setRequestedScopes(listOf(Scope(FILE_SCOPE)))
        .setOptOutIncludingGrantedScopes(true)
    if (existing == null) {
        request.setPrompt(Prompt.CONSENT or Prompt.SELECT_ACCOUNT)
            .addResourceParameter(ResourceParameter.PICKER_OAUTH_TRIGGER, "true")
        // On some Play services builds, Insert hangs with optional filters.
        // Validate a single ID and its Excel metadata when the result returns.
    } else {
        require(driveFileId.matches(existing))
        request.setPrompt(Prompt.SELECT_ACCOUNT)
    }
    return request.build()
}

/** A rescan may reauthorize, but cannot silently switch files. The Drive API checks actual access. */
internal fun authorizedWorkbookId(result: AuthorizationResult, existing: String?): String? {
    if (result.hasResolution() || result.grantedScopes != listOf(FILE_SCOPE)) return null
    val token = result.accessToken
    if (token.isNullOrBlank() || token.any { it.isWhitespace() || it.isISOControl() }) return null
    val selected = result.tokenResponseParams?.getString("picked_file_ids")
    if (existing != null && !selected.isNullOrEmpty() && selected != existing) return null
    return (existing ?: selected)?.takeIf(driveFileId::matches)
}

internal enum class PickerStep { AUTHORIZE, RESULT, INCOMPLETE }

internal data class PickerIssue(val message: String, val failure: RemoteFailure = RemoteFailure.UnexpectedResponse)

private val NO_WORKBOOK = PickerIssue(
    "Google returned without a workbook. Try again or open Drive in Android Files.")
private val CANCELLED = PickerIssue("Google Picker closed without a workbook. You can try again or use Android Files.")
private val LAUNCH_FAILED = PickerIssue("Google Picker couldn’t open. Check Google Play services or use Android Files.")
private const val PICKER_TIMEOUT = "Google Picker took too long to respond. Check your connection and try again."

internal fun pickerError(error: Exception, step: PickerStep = PickerStep.AUTHORIZE): PickerIssue {
    val cause = (error as? java.util.concurrent.ExecutionException)?.cause ?: error
    if (cause is java.util.concurrent.TimeoutException) return PickerIssue(PICKER_TIMEOUT, RemoteFailure.Timeout)
    if (cause is java.util.concurrent.CancellationException) return CANCELLED
    val status = (cause as? ApiException)?.statusCode
    if (status == CommonStatusCodes.CANCELED) return CANCELLED
    if (status == CommonStatusCodes.INTERNAL_ERROR) {
        val message = when (step) {
            PickerStep.AUTHORIZE -> "Google couldn’t start authorization (code 8)."
            PickerStep.RESULT -> "Google couldn’t confirm your file selection (code 8)."
            PickerStep.INCOMPLETE -> "Google Picker closed without a workbook (code 8)."
        }
        return PickerIssue("$message Retry or open Drive in Android Files.")
    }
    if (status == CommonStatusCodes.TIMEOUT) return PickerIssue(PICKER_TIMEOUT, RemoteFailure.Timeout)
    if (status == CommonStatusCodes.NETWORK_ERROR) return PickerIssue(
        "Google Drive couldn’t connect. Check your connection and try again.", RemoteFailure.Offline)
    return PickerIssue(when (status) {
        CommonStatusCodes.SERVICE_VERSION_UPDATE_REQUIRED -> "Update Google Play services, then try Google Picker again."
        CommonStatusCodes.SERVICE_DISABLED -> "Google Play services is disabled. Enable it in Android settings or choose Drive in Files."
        CommonStatusCodes.SIGN_IN_REQUIRED, CommonStatusCodes.INVALID_ACCOUNT ->
            "Check that the Google account with access to this workbook is signed in on this device."
        CommonStatusCodes.DEVELOPER_ERROR -> "Google did not recognize this build. Check the Android OAuth package and signing certificate."
        else -> if (status != null) "Google could not confirm access (code $status). Retry or choose Drive in Files."
            else "Google Drive couldn’t confirm access. Check Google Play services and try again."
    })
}

/** A cancelled activity can carry a Play services status. Never turn that result into a grant. */
internal fun incompletePickerMessage(data: Intent?, read: (Intent) -> AuthorizationResult): PickerIssue {
    if (data == null) return CANCELLED
    return try {
        if (data.hasExtra(ActivityResultContracts.StartIntentSenderForResult.EXTRA_SEND_INTENT_EXCEPTION))
            return LAUNCH_FAILED
        read(data)
        CANCELLED
    } catch (error: Exception) {
        if (error is ApiException) pickerError(error, PickerStep.INCOMPLETE) else CANCELLED
    }
}

internal fun invalidSelectionIssue(result: AuthorizationResult, existing: String?): PickerIssue = when {
    existing != null -> PickerIssue("Google Drive couldn’t confirm this workbook. Choose the account that can access the original.")
    result.tokenResponseParams?.getString("picked_file_ids").isNullOrEmpty() -> NO_WORKBOOK
    else -> PickerIssue("Google couldn’t confirm access to a single file. Select one .xlsx or .xlsm workbook.")
}

internal fun PickerIssue.checkOutcome(): GoogleDriveImportOutcome =
    if (this == CANCELLED) GoogleDriveImportOutcome.Cancelled else GoogleDriveImportOutcome.Failed(failure)

internal fun PickerIssue.messageFor(forUpdate: Boolean): String =
    if (forUpdate && (this == CANCELLED || this == NO_WORKBOOK))
        "Drive access wasn’t confirmed. Your draft is still here. Review the update again to retry."
    else message

private enum class PickerPhase { IDLE, AUTHORIZING, WAITING }

/** Register above the screen router. Keep retry state and the requested ID, never a token or raw error. */
@Composable
internal fun rememberGooglePicker(vm: MainViewModel, forUpdate: Boolean = false): (SavedWorkbook?) -> Unit {
    val context = LocalContext.current.applicationContext
    var phase by rememberSaveable { mutableStateOf(PickerPhase.IDLE) }
    var requested by rememberSaveable { mutableStateOf<DrivePickerTarget?>(null) }
    var failure by rememberSaveable { mutableStateOf<String?>(null) }


    fun finish(issue: PickerIssue? = null, accepted: Boolean = false) {
        val target = requested
        val stale = !forUpdate && issue != null && target != null && phase != PickerPhase.IDLE &&
            !vm.finishDriveSourceCheck(target, issue.checkOutcome())
        val message = if (stale) null else issue?.messageFor(forUpdate)
        phase = PickerPhase.IDLE
        // Retry a rescan against the original file ID. Never turn it into a new file selection.
        if (forUpdate || message == null) requested = null
        if (forUpdate && !accepted) vm.records.authorizationFailed(message)
        else failure = message
    }
    fun accept(result: AuthorizationResult) {
        // Picker identifies the selection by ID. SelectedDriveFile checks folder, file type and ID
        // against Drive metadata before SafeWorkbookDownload validates the workbook bytes.
        val target = requested
        val id = authorizedWorkbookId(result, target?.fileId)
            ?: return finish(invalidSelectionIssue(result, target?.fileId))
        finish(accepted = true)
        if (forUpdate) vm.records.googleAuthorized(id, requireNotNull(result.accessToken))
        else vm.acceptPickedDriveFile(id, requireNotNull(result.accessToken), target)
    }

    val files = rememberLauncherForActivityResult(OpenWorkbookDocument) { uri ->
        if (uri != null) vm.importWorkbook(uri, validateDocument = true, activate = true)
    }
    val resolution = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { response ->
        if (phase != PickerPhase.WAITING) return@rememberLauncherForActivityResult
        when {
            response.resultCode != Activity.RESULT_OK -> finish(incompletePickerMessage(response.data) {
                Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(it)
            })
            response.data == null -> finish(NO_WORKBOOK)
            else -> try {
                val client = Identity.getAuthorizationClient(context)
                accept(client.getAuthorizationResultFromIntent(requireNotNull(response.data)))
            } catch (error: Exception) {
                finish(pickerError(error, PickerStep.RESULT))
            }
        }
    }
    LaunchedEffect(phase, requested) {
        if (phase != PickerPhase.AUTHORIZING) return@LaunchedEffect
        val target = requested
        if (!forUpdate && target != null && !vm.beginDriveSourceCheck(target)) {
            finish()
            return@LaunchedEffect
        }
        try {
            val request = googlePickerRequest(requested?.fileId)
            val result = runInterruptible(Dispatchers.IO) {
                Tasks.await(Identity.getAuthorizationClient(context).authorize(request), 30, TimeUnit.SECONDS)
            }
            val pending = result.pendingIntent
            if (pending == null) {
                accept(result)
            } else {
                phase = PickerPhase.WAITING
                try {
                    resolution.launch(IntentSenderRequest.Builder(pending).build())
                } catch (_: RuntimeException) {
                    currentCoroutineContext().ensureActive()
                    finish(LAUNCH_FAILED)
                }
            }
        } catch (error: Exception) {
            // A disposed composition hands its pending operation to the recreated screen.
            currentCoroutineContext().ensureActive()
            finish(pickerError(error))
        }
    }
    failure?.let { reason ->
        AlertDialog(
            onDismissRequest = { finish() },
            title = { Text("Choose a workbook") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(reason)
                    if (requested == null) Text("Select one .xlsx or .xlsm workbook and tap Insert.")
                    Text("In Files, open ☰, choose your Drive account and select a writable .xlsx or .xlsm file.")
                    if (requested != null) Text("Files imports a separate document link. Retry Google Picker to check the original link.")
                }
            },
            confirmButton = {
                Button(modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), onClick = {
                    try {
                        files.launch(arrayOf("*/*"))
                        finish()
                    } catch (_: Exception) {
                        finish(PickerIssue("Android Files couldn’t start. Check that a document provider is available."))
                    }
                }) { Text("Open Android Files") }
            },
            dismissButton = {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content)) {
                    androidx.compose.material3.OutlinedButton(
                        onClick = {
                            failure = null
                            phase = PickerPhase.AUTHORIZING
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) { Text("Retry Google Picker") }
                    TextButton(onClick = { finish() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("Close")
                    }
                }
            },
        )
    }
    return { entry ->
        if (phase == PickerPhase.IDLE && failure == null) {
            requested = entry?.let(::DrivePickerTarget)
            phase = PickerPhase.AUTHORIZING
        }
    }
}
