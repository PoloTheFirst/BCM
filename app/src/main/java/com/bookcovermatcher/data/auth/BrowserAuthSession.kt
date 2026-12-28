// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.data.auth

import android.app.Activity
import android.content.Intent
import android.net.Uri
import com.bookcovermatcher.BuildConfig
import com.bookcovermatcher.core.remote.*
import com.bookcovermatcher.data.onedrive.OneDriveAuth
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import net.openid.appauth.*
import net.openid.appauth.AuthState as OAuthState
import java.util.UUID

/** AppAuth distinguishes closing the tab from a missing browser or broken return path. */
internal fun microsoftFailure(error: AuthorizationException?): AuthFailure = when (error) {
    AuthorizationException.GeneralErrors.USER_CANCELED_AUTH_FLOW -> AuthFailure.CANCELLED
    AuthorizationException.GeneralErrors.NETWORK_ERROR -> AuthFailure.NETWORK
    AuthorizationException.AuthorizationRequestErrors.ACCESS_DENIED -> AuthFailure.CONSENT_DECLINED
    null, AuthorizationException.GeneralErrors.PROGRAM_CANCELED_AUTH_FLOW -> AuthFailure.CLIENT_ERROR
    else -> AuthFailure.SERVICE_ERROR
}

internal fun microsoftSignInFailure(failure: AuthFailure): com.bookcovermatcher.core.remote.AuthState =
    when (failure) {
        AuthFailure.CANCELLED -> com.bookcovermatcher.core.remote.AuthState.SignedOut
        AuthFailure.CLIENT_ERROR -> com.bookcovermatcher.core.remote.AuthState.Failed(RemoteFailure.SignInNotCompleted)
        else -> com.bookcovermatcher.core.remote.AuthState.Failed(failure.toRemoteFailure())
    }

/** Local prototype: credentials live only in this process, never in preferences or backups. */
class BrowserAuthSession internal constructor(
    val provider: String,
    private val clientId: String = BuildConfig.MICROSOFT_OAUTH_CLIENT_ID,
) : OneDriveAuth {
    private val mutableState = MutableStateFlow<com.bookcovermatcher.core.remote.AuthState>(com.bookcovermatcher.core.remote.AuthState.SignedOut)
    override val state = mutableState.asStateFlow()
    private var oauth = OAuthState()
    private var service: AuthorizationService? = null
    private var pending: CompletableDeferred<com.bookcovermatcher.core.remote.AuthState>? = null
    private class WriteReply(val response: AuthorizationResponse?, val failure: AuthFailure = AuthFailure.CANCELLED)
    private var pendingWrite: CompletableDeferred<WriteReply>? = null
    internal var attempt: String? = null
        private set
    private val refreshLock = Mutex()
    @Volatile private var epoch = 0L
    val generation: Long get() = epoch
    var account: SourceAccount? = null
        private set
    private val identityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    internal fun pendingRequest(ticket: String): AuthorizationRequest? =
        if (ticket == attempt) request(write = pendingWrite != null) else null

    internal fun request(write: Boolean = false): AuthorizationRequest? {
        if (provider != "microsoft") return null
        val client = clientId
        if (client.isBlank() || client.startsWith("00000000")) return null
        val redirect = BuildConfig.MICROSOFT_OAUTH_REDIRECT
        val config = AuthorizationServiceConfiguration(
            Uri.parse("https://login.microsoftonline.com/consumers/oauth2/v2.0/authorize"),
            Uri.parse("https://login.microsoftonline.com/consumers/oauth2/v2.0/token"),
        )
        return AuthorizationRequest.Builder(config, client, ResponseTypeValues.CODE, Uri.parse(redirect))
            .setScope(if (write) OneDriveWriteConsent.WRITE_SCOPE else OneDriveWriteConsent.READ_SCOPE)
            .setPrompt(if (write) "consent" else "select_account")
            .build() // AppAuth generates a random state and S256 PKCE verifier/challenge.
    }

    override suspend fun signIn(activity: Activity?): com.bookcovermatcher.core.remote.AuthState = withContext(Dispatchers.Main.immediate) {
        if (activity == null || request() == null) return@withContext com.bookcovermatcher.core.remote.AuthState.Failed(AuthFailure.CONFIGURATION.toRemoteFailure())
        if (attempt != null) return@withContext com.bookcovermatcher.core.remote.AuthState.Failed(RemoteFailure.SignInNotCompleted)
        val ticket = UUID.randomUUID().toString()
        val result = CompletableDeferred<com.bookcovermatcher.core.remote.AuthState>()
        pending = result
        attempt = ticket
        try {
            activity.startActivity(Intent(activity, BrowserAuthActivity::class.java).putExtra("provider", provider).putExtra("attempt", ticket))
            withTimeoutOrNull(5 * 60 * 1000L) { result.await() }
                ?: com.bookcovermatcher.core.remote.AuthState.Failed(RemoteFailure.SignInNotCompleted)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            microsoftSignInFailure(AuthFailure.CLIENT_ERROR)
        } finally {
            if (attempt == ticket) { attempt = null; pending = null }
        }
    }

    /** Independent, single-operation grant. Never update the browse session or retain a refresh token. */
    internal suspend fun authorizeWrite(activity: Activity, expected: String): TokenResult = withContext(Dispatchers.Main.immediate) {
        if (attempt != null || !OneDriveWriteConsent.canStart(expected, account,
                state.value == com.bookcovermatcher.core.remote.AuthState.SignedOut)) {
            return@withContext TokenResult.Failure(AuthFailure.INTERACTION_REQUIRED)
        }
        if (request(write = true) == null) return@withContext TokenResult.Failure(AuthFailure.CONFIGURATION)
        val ticket = UUID.randomUUID().toString()
        val generation = epoch
        val reply = CompletableDeferred<WriteReply>()
        pendingWrite = reply
        attempt = ticket
        try {
            activity.startActivity(Intent(activity, BrowserAuthActivity::class.java).putExtra("provider", provider).putExtra("attempt", ticket))
            withTimeoutOrNull(5 * 60_000L) {
                val result = reply.await()
                val response = result.response ?: return@withTimeoutOrNull TokenResult.Failure(result.failure)
                if (ticket != attempt || generation != epoch) return@withTimeoutOrNull TokenResult.Failure(AuthFailure.CANCELLED)
                val exchange = AuthorizationService(activity.applicationContext)
                val token = try {
                    val deferred = CompletableDeferred<TokenResponse?>()
                    exchange.performTokenRequest(response.createTokenExchangeRequest()) { value, error ->
                        deferred.complete(value.takeIf { error == null })
                    }
                    deferred.await()
                } finally {
                    exchange.dispose()
                }
                if (!token?.tokenType.equals("Bearer", ignoreCase = true)) {
                    return@withTimeoutOrNull TokenResult.Failure(AuthFailure.SERVICE_ERROR)
                }
                OneDriveWriteConsent.verify(expected, token?.scope, token?.accessToken,
                    current = { ticket == attempt && generation == epoch },
                    identify = { readAccountIdentity(provider, it) })
            } ?: TokenResult.Failure(AuthFailure.NETWORK)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            TokenResult.Failure(AuthFailure.SERVICE_ERROR)
        } finally {
            if (attempt == ticket) { attempt = null; pendingWrite = null }
        }
    }

    internal fun complete(ticket: String, response: AuthorizationResponse?, error: AuthorizationException?, context: android.content.Context) {
        if (ticket != attempt) return
        if (error != null || response == null || response.authorizationCode.isNullOrBlank()) {
            val failure = microsoftFailure(error)
            pendingWrite?.complete(WriteReply(null, failure))
            pending?.complete(microsoftSignInFailure(failure))
            return
        }
        pendingWrite?.let { reply ->
            reply.complete(WriteReply(response))
            return
        }
        val candidate = OAuthState(response, null)
        val authService = AuthorizationService(context.applicationContext)
        authService.performTokenRequest(response.createTokenExchangeRequest()) { token, failure ->
            if (ticket != attempt) { authService.dispose(); return@performTokenRequest }
            val raw = token?.accessToken
            if (failure == null && !raw.isNullOrBlank()) {
                candidate.update(token, null)
                val generation = epoch
                identityScope.launch {
                    val identity = try { readAccountIdentity(provider, raw) }
                        catch (e: CancellationException) { authService.dispose(); throw e }
                        catch (_: Exception) { null }
                    // Closing the flow or signing out during profile lookup must not install a session.
                    if (generation != epoch || ticket != attempt || pending?.isActive != true) {
                        authService.dispose()
                        return@launch
                    }
                    oauth = candidate
                    service?.dispose()
                    service = authService
                    account = identity
                    epoch++
                    mutableState.value = com.bookcovermatcher.core.remote.AuthState.SignedIn(identity?.label)
                    pending?.complete(mutableState.value)
                }
            } else {
                authService.dispose()
                pending?.complete(microsoftSignInFailure(failure?.let(::microsoftFailure) ?: AuthFailure.SERVICE_ERROR))
            }
        }
    }

    fun cancelPending() {
        attempt = null
        pendingWrite?.complete(WriteReply(null))
        pendingWrite = null
        pending?.complete(com.bookcovermatcher.core.remote.AuthState.SignedOut)
        pending = null
    }

    override suspend fun accessToken(): TokenResult = withContext(Dispatchers.Main.immediate) {
        refreshLock.withLock {
            val authService = service ?: return@withLock TokenResult.Failure(AuthFailure.INTERACTION_REQUIRED)
            val generation = epoch
            val fresh = CompletableDeferred<TokenResult>()
            oauth.performActionWithFreshTokens(authService) { token, _, error ->
                if (generation != epoch) fresh.complete(TokenResult.Failure(AuthFailure.INTERACTION_REQUIRED))
                else if (error == null && !token.isNullOrBlank()) fresh.complete(TokenResult.Success(AccessToken.of(token)))
                else {
                    mutableState.value = com.bookcovermatcher.core.remote.AuthState.Expired(account?.label)
                    fresh.complete(TokenResult.Failure(AuthFailure.INTERACTION_REQUIRED))
                }
            }
            withTimeoutOrNull(60_000) { fresh.await() } ?: TokenResult.Failure(AuthFailure.NETWORK)
        }
    }

    fun clear() {
        account = null
        epoch++
        cancelPending()
        oauth = OAuthState()
        service?.dispose()
        service = null
        mutableState.value = com.bookcovermatcher.core.remote.AuthState.SignedOut
    }
    override suspend fun signOut() = withContext(Dispatchers.Main.immediate) { clear() }
    override suspend fun refreshState() = Unit
}

object BrowserAuthSessions {
    val microsoft = BrowserAuthSession("microsoft")
    suspend fun authorizeOneDriveWrite(activity: Activity, expectedAccountKey: String): TokenResult =
        microsoft.authorizeWrite(activity, expectedAccountKey)
    fun find(provider: String?) = if (provider == "microsoft") microsoft else null
}
