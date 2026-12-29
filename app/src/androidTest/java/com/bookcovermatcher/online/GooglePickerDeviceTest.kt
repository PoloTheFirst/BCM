// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import android.os.Bundle
import com.bookcovermatcher.data.googledrive.GoogleDriveFiles
import com.bookcovermatcher.ui.PickerStep
import com.bookcovermatcher.ui.launchWorkbookDocument
import com.bookcovermatcher.ui.invalidSelectionIssue
import com.bookcovermatcher.ui.authorizedWorkbookId
import com.bookcovermatcher.ui.googlePickerRequest
import com.bookcovermatcher.ui.pickerError
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status
import com.google.android.gms.auth.api.identity.AuthorizationRequest.Prompt
import com.google.android.gms.auth.api.identity.AuthorizationRequest.ResourceParameter
import com.google.android.gms.auth.api.identity.AuthorizationResult
import org.junit.Assert.*
import org.junit.Test

/** Exercises Play Services' request and result objects without opening an account or contacting Drive. */
class GooglePickerDeviceTest {
    private val scope = "https://www.googleapis.com/auth/drive.file"
    private val id = "sample_123-A"

    @Test fun unavailableAndBlockedDocumentProvidersCanBeRetried() {
        assertFalse(launchWorkbookDocument { throw android.content.ActivityNotFoundException() })
        assertFalse(launchWorkbookDocument { throw SecurityException("blocked profile") })
        var launches = 0
        assertTrue(launchWorkbookDocument { types ->
            assertArrayEquals(arrayOf("*/*"), types)
            launches++
        })
        assertEquals(1, launches)
    }

    @Test fun unavailablePlayServicesAndTimeoutsHaveActionableRedactedMessages() {
        val cases = mapOf(
            CommonStatusCodes.SERVICE_DISABLED to "disabled",
            CommonStatusCodes.SERVICE_VERSION_UPDATE_REQUIRED to "Update",
            CommonStatusCodes.SIGN_IN_REQUIRED to "account",
            CommonStatusCodes.INVALID_ACCOUNT to "account",
            CommonStatusCodes.NETWORK_ERROR to "connection",
            CommonStatusCodes.TIMEOUT to "too long",
        )
        for ((code, hint) in cases) {
            val cause = ApiException(Status(code, "private fixture"))
            val issue = pickerError(java.util.concurrent.ExecutionException(cause))
            val message = issue.message
            assertTrue(message, message.contains(hint))
            assertFalse(message.contains("private"))
            assertEquals(issue, pickerError(cause))
        }
        assertTrue(pickerError(java.util.concurrent.TimeoutException()).message.contains("too long"))
        assertTrue(pickerError(java.util.concurrent.CancellationException()).message.contains("without a workbook"))
    }

    @Test fun noSilentReturnAfterAccountChoiceOrCancelledResolution() {
        val missing = com.bookcovermatcher.ui.incompletePickerMessage(null) { error("No intent") }
        assertTrue(missing.message.contains("Android Files"))
        val cancelled = com.bookcovermatcher.ui.incompletePickerMessage(android.content.Intent()) { result(id) }
        assertEquals(missing, cancelled)
        val issue = com.bookcovermatcher.ui.incompletePickerMessage(android.content.Intent()) {
            throw com.google.android.gms.common.api.ApiException(
                com.google.android.gms.common.api.Status(10, "private account detail"))
        }
        assertTrue(issue.message.contains("certificate"))
        assertFalse(issue.message.contains("private"))
    }

    @Test fun internalErrorsShowTheStageWithoutRawDetails() {
        val exception = ApiException(Status(CommonStatusCodes.INTERNAL_ERROR, "private fixture"))
        val start = pickerError(java.util.concurrent.ExecutionException(exception))
        val returned = pickerError(exception, PickerStep.RESULT)
        val incomplete = com.bookcovermatcher.ui.incompletePickerMessage(android.content.Intent()) { throw exception }
        assertTrue(start.message.contains("authorization"))
        assertTrue(returned.message.contains("selection"))
        assertTrue(incomplete.message.contains("closed"))
        for (issue in listOf(start, returned, incomplete)) {
            assertTrue(issue.message.contains("code 8"))
            assertFalse(issue.message.contains("private"))
        }
    }

    @Test fun missingOrAmbiguousResultsDoNotSilentlyChangeTheSelectedWorkbook() {
        assertTrue(invalidSelectionIssue(result(null), null).message.contains("without a workbook"))
        assertTrue(invalidSelectionIssue(result("other"), id).message.contains("original"))
        assertTrue(invalidSelectionIssue(result("first,second"), null).message.contains("single file"))
    }

    @Test fun firstRequestAndReauthorizationOmitOptionalFiltersThatCanBlockInsert() {
        val pick = googlePickerRequest(null)
        val existing = googlePickerRequest(id)
        for (request in listOf(pick, existing)) {
            assertEquals(listOf(scope), request.requestedScopes.map { it.scopeUri })
            assertTrue(request.optOutIncludingGrantedScopes)
            assertFalse(request.isOfflineAccessRequested)
            assertNull(request.getResourceParameter(ResourceParameter.PICKER_ALLOW_MULTIPLE))
            assertNull(request.getResourceParameter(ResourceParameter.PICKER_ALLOW_FOLDER_SELECTION))
            assertNull(request.getResourceParameter(ResourceParameter.PICKER_MIMETYPES))
            assertNull(request.getResourceParameter(ResourceParameter.PICKER_FILE_IDS))
        }
        assertEquals(Prompt.CONSENT or Prompt.SELECT_ACCOUNT, pick.prompt)
        assertEquals("true", pick.getResourceParameter(ResourceParameter.PICKER_OAUTH_TRIGGER))
        assertEquals(Prompt.SELECT_ACCOUNT, existing.prompt)
        assertNull(existing.getResourceParameter(ResourceParameter.PICKER_OAUTH_TRIGGER))
        assertNull(authorizedWorkbookId(result("another"), id))
    }

    @Test fun allFilesPickerStillRequiresOneExcelWorkbook() {
        assertNull(authorizedWorkbookId(result("first,second"), null))
        val picked = authorizedWorkbookId(result(id), null)
        fun metadata(name: String, mime: String) = GoogleDriveFiles.item(mapOf(
            "id" to picked, "name" to name, "mimeType" to mime))
        assertNull(metadata("book.pdf", "application/pdf"))
        assertNull(metadata("book.xlsx", "application/vnd.google-apps.spreadsheet"))
        assertTrue(metadata("book.xlsx", GoogleDriveFiles.FOLDER)!!.isFolder)
        assertEquals(id, metadata("book.XLSX", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")?.id)
        assertEquals(id, metadata("book.xlsm", "application/vnd.ms-excel.sheet.macroEnabled.12")?.id)
    }

    @Test fun invalidExistingFileIdCannotOpenANewPicker() {
        for (invalid in listOf("", "first,second", "path/other", "file name", "a".repeat(201))) {
            assertTrue(runCatching { googlePickerRequest(invalid) }.exceptionOrNull() is IllegalArgumentException)
        }
    }

    private fun result(ids: String?, scopes: List<String> = listOf(scope), token: String? = "fixture") =
        AuthorizationResult(null, token, null, scopes, null, null, ids?.let {
            Bundle().apply { putString("picked_file_ids", it) }
        })

    @Test fun requireExactScopeAndOneFileAndPreventRescanRedirects() {
        assertEquals(id, authorizedWorkbookId(result(id), null))
        assertEquals(id, authorizedWorkbookId(result(null), id))
        assertNull(authorizedWorkbookId(result("another"), id))
        assertNull(authorizedWorkbookId(result(id, listOf(scope, "unexpected")), null))
        assertNull(authorizedWorkbookId(result(id, emptyList()), id))
        assertNull(authorizedWorkbookId(result(id, token = null), null))
        assertNull(authorizedWorkbookId(result(id, token = "bad\r\nvalue"), null))
        for (bad in listOf(null, "", "abc,def", "path/other", "a".repeat(201))) {
            assertNull(authorizedWorkbookId(result(bad), null))
        }
    }
}
