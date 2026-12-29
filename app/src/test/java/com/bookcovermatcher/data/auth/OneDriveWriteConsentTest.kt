// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.data.auth

import com.bookcovermatcher.core.remote.AuthFailure
import com.bookcovermatcher.core.remote.SourceAccount
import com.bookcovermatcher.core.remote.TokenResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class OneDriveWriteConsentTest {
    private val saved = SourceAccount("microsoft:user-1", "Same label")
    private val other = SourceAccount("microsoft:user-2", saved.label)
    private val grant = "User.Read Files.ReadWrite"

    @Test fun savedKeyAllowsFreshLoginButRejectsConflictingOrUnknownSession() {
        assertTrue(OneDriveWriteConsent.canStart(saved.key, null, signedOut = true))
        assertTrue(OneDriveWriteConsent.canStart(saved.key, saved, signedOut = false))
        assertFalse(OneDriveWriteConsent.canStart(saved.key, other, signedOut = false))
        assertFalse(OneDriveWriteConsent.canStart(saved.key, null, signedOut = false))
        for (bad in listOf("", "microsoft:", "microsoft: x", "google:user-1")) {
            assertFalse(OneDriveWriteConsent.canStart(bad, null, signedOut = true))
        }
    }

    @Test fun verifiedIdentityCanChangeLabelAndTokenIsRedacted() = runBlocking {
        for (scope in listOf(grant, OneDriveWriteConsent.WRITE_SCOPE)) {
            val result = OneDriveWriteConsent.verify(saved.key, scope, "private-value", { true }) {
                assertEquals("private-value", it)
                saved.copy(label = "Changed label")
            }
            assertEquals("private-value", (result as TokenResult.Success).token.reveal())
            assertFalse(result.toString().contains("private-value"))
        }
    }

    @Test fun sameLabelOrUnavailableIdentityCannotAuthorize() = runBlocking {
        for (identity in listOf(other, null)) {
            val result = OneDriveWriteConsent.verify(saved.key, grant, "token", { true }) { identity }
            assertEquals(TokenResult.Failure(AuthFailure.INTERACTION_REQUIRED), result)
        }
    }

    @Test fun missingWriteOrIdentityScopeRejectedBeforeProfileLookup() = runBlocking {
        for (scope in listOf(null, OneDriveWriteConsent.READ_SCOPE, "Files.ReadWrite",
            "User.Read Files.ReadWrite.All", "User.Read https://invalid.example/Files.ReadWrite")) {
            val result = OneDriveWriteConsent.verify(saved.key, scope, "token", { true }) { error("unexpected lookup") }
            assertEquals(TokenResult.Failure(AuthFailure.CONSENT_DECLINED), result)
        }
    }

    @Test fun signOutBeforeOrDuringIdentityLookupInvalidatesExchange() = runBlocking {
        val cancelled = TokenResult.Failure(AuthFailure.CANCELLED)
        val before = OneDriveWriteConsent.verify(saved.key, grant, "token", { false }) { error("stale lookup") }
        assertEquals(cancelled, before)
        var current = true
        val during = OneDriveWriteConsent.verify(saved.key, grant, "token", { current }) {
            current = false
            saved
        }
        assertEquals(cancelled, during)
    }

    @Test fun invalidTokenNeverReachesTheProfileRequest() = runBlocking {
        for (value in listOf(null, "", " ", "val\nue")) {
            val result = OneDriveWriteConsent.verify(saved.key, grant, value, { true }) { error("invalid token") }
            assertEquals(TokenResult.Failure(AuthFailure.SERVICE_ERROR), result)
        }
    }
}
