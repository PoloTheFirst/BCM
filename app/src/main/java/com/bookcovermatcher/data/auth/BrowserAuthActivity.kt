// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.data.auth

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService

/** Non-exported bridge; AppAuth validates OAuth state before delivering the browser response. */
class BrowserAuthActivity : ComponentActivity() {
    private lateinit var service: AuthorizationService
    private val launcher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val session = BrowserAuthSessions.find(intent.getStringExtra("provider"))
        val ticket = intent.getStringExtra("attempt")
        if (session != null && ticket != null) {
            // AppAuth supplies an explicit error for user cancellation and for missing browsers.
            // A malformed result, or an OK-only payload on a cancelled activity, is not a grant.
            try {
                val error = result.data?.let(AuthorizationException::fromIntent)
                val response = if (result.resultCode == RESULT_OK && error == null)
                    result.data?.let(AuthorizationResponse::fromIntent) else null
                session.complete(ticket, response, error, applicationContext)
            } catch (_: Exception) {
                session.complete(ticket, null, null, applicationContext)
            }
        }
        // The session owns the separate service used for the token exchange.
        finish()
    }
    override fun onDestroy() {
        if (::service.isInitialized) service.dispose()
        super.onDestroy()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val session = BrowserAuthSessions.find(intent.getStringExtra("provider"))
        val ticket = intent.getStringExtra("attempt")
        if (session == null || ticket == null || session.attempt != ticket) { finish(); return }
        if (savedInstanceState == null) {
            try {
                val request = requireNotNull(session.pendingRequest(ticket))
                service = AuthorizationService(applicationContext)
                launcher.launch(service.getAuthorizationRequestIntent(request))
            } catch (_: Exception) {
                session.complete(ticket, null, AuthorizationException.GeneralErrors.PROGRAM_CANCELED_AUTH_FLOW, applicationContext)
                finish()
            }
        }
    }
}
