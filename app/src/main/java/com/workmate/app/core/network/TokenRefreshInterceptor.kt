package com.workmate.app.core.network

import com.workmate.app.core.security.SessionStore
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Provider
import javax.inject.Singleton

/**
 * When a request comes back 401, uses the refresh token once to get a new access token and retries
 * the request; if that fails the session is over and the user is signed out. Synchronized so that
 * ten parallel requests hitting 401 cause one refresh, not ten.
 *
 * An application interceptor rather than an OkHttp Authenticator: it then also works with the demo
 * build's in-app backend, which answers inside the interceptor chain.
 */
@Singleton
class TokenRefreshInterceptor @Inject constructor(
    private val session: SessionStore,
    private val json: Json,
    private val client: Provider<OkHttpClient>,      // the app's client: refresh goes through the same stack
    @Named("baseUrl") private val baseUrl: String
) : Interceptor {
    private val lock = Any()

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        if (response.code != 401) return response
        val sentToken = request.header("Authorization")?.removePrefix("Bearer ")?.trim() ?: return response   // e.g. a failed sign-in
        if (request.header(RETRY_HEADER) != null) return giveUp(response)                                    // already retried once

        val token = synchronized(lock) {
            val current = session.cachedToken() ?: return response
            if (current != sentToken) {
                current                                                   // another request refreshed meanwhile
            } else {
                val refresh = session.cachedRefreshToken() ?: return giveUp(response)
                val tokens = callRefresh(refresh) ?: return giveUp(response)
                runBlocking { session.updateTokens(tokens.token, tokens.refreshToken) }
                tokens.token
            }
        }
        response.close()
        return chain.proceed(request.newBuilder().header("Authorization", "Bearer $token").header(RETRY_HEADER, "1").build())
    }

    private fun callRefresh(refreshToken: String): TokenResponse? = runCatching {
        val body = json.encodeToString(RefreshRequest.serializer(), RefreshRequest(refreshToken)).toRequestBody("application/json".toMediaType())
        // Marked as a retry so that a 401 on the refresh call itself ends the session instead of recursing
        val request = Request.Builder().url(baseUrl + "auth/refresh").post(body).header(RETRY_HEADER, "1").build()
        client.get().newCall(request).execute().use { r ->
            if (!r.isSuccessful) null else json.decodeFromString(TokenResponse.serializer(), r.body!!.string())
        }
    }.getOrNull()

    private fun giveUp(response: Response): Response { session.onUnauthorized(); return response }

    companion object { const val RETRY_HEADER = "X-WorkMate-Retry" }
}
