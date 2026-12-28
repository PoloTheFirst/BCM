// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.data.auth

import com.bookcovermatcher.core.remote.AccessToken
import com.bookcovermatcher.core.remote.AuthFailure
import com.bookcovermatcher.core.remote.SourceAccount
import com.bookcovermatcher.core.remote.TokenResult

internal object OneDriveWriteConsent {
    private const val GRAPH = "https://graph.microsoft.com/"
    const val READ_SCOPE = "${GRAPH}Files.Read ${GRAPH}User.Read offline_access"
    const val WRITE_SCOPE = "${GRAPH}Files.ReadWrite ${GRAPH}User.Read"

    // A saved workbook may outlive the in-memory browse session. Never infer a key from a label.
    fun canStart(expected: String, active: SourceAccount?, signedOut: Boolean): Boolean =
        expected.startsWith("microsoft:") && expected.substringAfter(':').isNotBlank() &&
            expected.none { it.isWhitespace() || it.isISOControl() } &&
            (active?.key == expected || (active == null && signedOut))

    /** Verify the delegated grant and its actual Graph identity before exposing a token to the uploader. */
    suspend fun verify(
        expected: String,
        scope: String?,
        raw: String?,
        current: () -> Boolean,
        identify: suspend (String) -> SourceAccount?,
    ): TokenResult {
        if (!current()) return TokenResult.Failure(AuthFailure.CANCELLED)
        if (raw.isNullOrBlank() || raw.any { it.isWhitespace() || it.isISOControl() }) {
            return TokenResult.Failure(AuthFailure.SERVICE_ERROR)
        }
        // Microsoft may return either short Graph scopes or fully qualified ones.
        val granted = scope.orEmpty().split(' ').map { it.removePrefix(GRAPH) }
        if ("Files.ReadWrite" !in granted || "User.Read" !in granted) {
            return TokenResult.Failure(AuthFailure.CONSENT_DECLINED)
        }
        val identity = identify(raw)
        if (!current()) return TokenResult.Failure(AuthFailure.CANCELLED)
        if (identity?.key != expected) return TokenResult.Failure(AuthFailure.INTERACTION_REQUIRED)
        return TokenResult.Success(AccessToken.of(raw))
    }
}
