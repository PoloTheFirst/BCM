// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import android.content.Intent
import com.bookcovermatcher.data.auth.BrowserAuthSessions
import com.bookcovermatcher.data.auth.BrowserAuthSession
import com.bookcovermatcher.data.auth.microsoftFailure
import com.bookcovermatcher.data.auth.microsoftSignInFailure
import com.bookcovermatcher.core.remote.AuthState
import com.bookcovermatcher.core.remote.RemoteFailure
import net.openid.appauth.AuthorizationException
import org.junit.Test
import org.junit.runner.RunWith

/** Runtime dependency regression guard for the local browser-auth replacement. */
@RunWith(AndroidJUnit4::class)
class MsalDependencyDeviceTest {
    // Local-only request fixture. Keep the packaged redirect so the manifest is checked too.
    private fun fixture() = BrowserAuthSession("microsoft", "11111111-1111-4111-8111-111111111111")

    @Test fun unconfiguredMicrosoftClientCannotStartSignInOrWrite() {
        for (client in listOf("", "00000000-0000-0000-0000-000000000000")) {
            val missing = BrowserAuthSession("microsoft", client)
            assertNull(missing.request())
            assertNull(missing.request(write = true))
        }
    }

    @Test fun brokenBrowserReturnsDoNotLookLikeCancellationOrRefusedConsent() {
        fun result(error: AuthorizationException?) = microsoftSignInFailure(microsoftFailure(error))
        val missing = AuthState.Failed(RemoteFailure.SignInNotCompleted)
        assertEquals(missing, result(null))
        assertEquals(missing, result(AuthorizationException.GeneralErrors.PROGRAM_CANCELED_AUTH_FLOW))
        assertEquals(AuthState.SignedOut, result(AuthorizationException.GeneralErrors.USER_CANCELED_AUTH_FLOW))
        assertEquals(AuthState.Failed(RemoteFailure.Offline), result(AuthorizationException.GeneralErrors.NETWORK_ERROR))
        assertEquals(AuthState.Failed(RemoteFailure.PermissionDenied),
            result(AuthorizationException.AuthorizationRequestErrors.ACCESS_DENIED))
        assertEquals(AuthState.Failed(RemoteFailure.SignInRejected),
            result(AuthorizationException.AuthorizationRequestErrors.STATE_MISMATCH))
        val invalid = AuthorizationException.fromOAuthTemplate(
            AuthorizationException.AuthorizationRequestErrors.INVALID_REQUEST,
            "invalid_request", "private fixture", null,
        )
        val restored = AuthorizationException.fromIntent(invalid.toIntent())
        assertEquals(AuthState.Failed(RemoteFailure.SignInRejected), result(restored))
        assertFalse(result(restored).toString().contains("private"))
    }

    @Test fun browserStateAndPkce() {
        val session = fixture()
        val first = requireNotNull(session.request())
        val second = requireNotNull(session.request())
        assertNotEquals(first.state, second.state)
        assertNotEquals(first.codeVerifier, second.codeVerifier)
        assertEquals("S256", first.codeVerifierChallengeMethod)
        assertTrue(first.scope!!.contains("offline_access"))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(Intent.ACTION_VIEW, first.redirectUri).addCategory(Intent.CATEGORY_BROWSABLE).setPackage(context.packageName)
        fun handled(candidate: Intent) = context.packageManager.queryIntentActivities(candidate, 0)
            .any { it.activityInfo.name == "net.openid.appauth.RedirectUriReceiverActivity" }
        assertTrue("The configured callback must resolve", handled(intent))
        val wrongPath = first.redirectUri.buildUpon().appendPath("unexpected").build()
        assertFalse("Other paths must not match", handled(Intent(intent).setData(wrongPath)))
    }

    @Test fun oneDriveWriteUsesExplicitConsentAndNoOfflineAccess() {
        val session = fixture()
        val write = requireNotNull(session.request(write = true))
        val browse = requireNotNull(session.request())
        assertEquals("consent", write.prompt)
        assertEquals("select_account", browse.prompt)
        assertEquals("S256", write.codeVerifierChallengeMethod)
        assertNotEquals(browse.state, write.state)
        assertNotEquals(browse.codeVerifier, write.codeVerifier)
        assertEquals(setOf("https://graph.microsoft.com/Files.ReadWrite", "https://graph.microsoft.com/User.Read"),
            write.scope!!.split(' ').toSet())
        assertEquals(setOf("https://graph.microsoft.com/Files.Read", "https://graph.microsoft.com/User.Read", "offline_access"),
            browse.scope!!.split(' ').toSet())
        assertNull(BrowserAuthSessions.find("google"))
    }

    @Test fun microsoftUsesAppAuthAndGooglePickerHasItsIdentityClient() {
        val loader = InstrumentationRegistry.getInstrumentation().targetContext.classLoader
        listOf("com.microsoft.identity.client.PublicClientApplication",
            "com.microsoft.device.display.DisplayMask").forEach { name ->
            assertTrue(name, runCatching { Class.forName(name, false, loader) }.exceptionOrNull() is ClassNotFoundException)
        }
        Class.forName("net.openid.appauth.AuthorizationService", false, loader)
        Class.forName("com.google.android.gms.auth.api.identity.Identity", false, loader)
    }
}
