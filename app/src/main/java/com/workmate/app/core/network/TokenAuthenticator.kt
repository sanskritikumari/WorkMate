package com.workmate.app.core.network

import com.workmate.app.core.security.SessionStore
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.Authenticator
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.Route
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Provider
import javax.inject.Singleton

/**
 * Called by OkHttp when a request comes back 401. Uses the refresh token once to get a new access
 * token and retries the request; if that fails the session is over and the user is signed out.
 * Synchronized so that ten parallel requests hitting 401 cause one refresh, not ten.
 */
@Singleton
class TokenAuthenticator @Inject constructor(
    private val session: SessionStore,
    private val json: Json,
    private val client: Provider<OkHttpClient>,     // the app's client: refresh goes through the same stack
    @Named("baseUrl") private val baseUrl: String
) : Authenticator {

    override fun authenticate(route: Route?, response: Response): Request? {
        val sentToken = response.request.header("Authorization")?.removePrefix("Bearer ")?.trim() ?: return null   // e.g. a failed login
        if (response.request.header(RETRY_HEADER) != null) return giveUp()                                          // already retried once
        synchronized(this) {
            val current = session.cachedToken() ?: return null
            if (current != sentToken) return retry(response.request, current)       // another thread refreshed meanwhile
            val refresh = session.cachedRefreshToken() ?: return giveUp()
            val tokens = callRefresh(refresh) ?: return giveUp()
            runBlocking { session.updateTokens(tokens.token, tokens.refreshToken) }
            return retry(response.request, tokens.token)
        }
    }

    private fun callRefresh(refreshToken: String): TokenResponse? = runCatching {
        val body = json.encodeToString(RefreshRequest.serializer(), RefreshRequest(refreshToken)).toRequestBody("application/json".toMediaType())
        // Marked as a retry so that a 401 on the refresh call itself ends the session instead of recursing
        val request = Request.Builder().url(baseUrl + "auth/refresh").post(body).header(RETRY_HEADER, "1").build()
        client.get().newCall(request).execute().use { r ->
            if (!r.isSuccessful) null else json.decodeFromString(TokenResponse.serializer(), r.body!!.string())
        }
    }.getOrNull()

    private fun retry(original: Request, token: String) =
        original.newBuilder().header("Authorization", "Bearer $token").header(RETRY_HEADER, "1").build()

    private fun giveUp(): Request? { session.onUnauthorized(); return null }

    companion object { const val RETRY_HEADER = "X-WorkMate-Retry" }
}
