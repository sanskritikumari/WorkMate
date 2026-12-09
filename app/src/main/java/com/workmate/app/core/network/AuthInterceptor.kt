package com.workmate.app.core.network

import com.workmate.app.core.security.SessionStore
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject
import javax.inject.Singleton

/** Adds "Authorization: Bearer <token>" to every request; reports 401 so the app can sign out. */
@Singleton
class AuthInterceptor @Inject constructor(private val session: SessionStore) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val token = session.cachedToken()
        val request = chain.request().newBuilder().apply {
            if (token != null) header("Authorization", "Bearer $token")
            header("Accept", "application/json")
        }.build()
        val response = chain.proceed(request)
        if (response.code == 401 && token != null) session.onUnauthorized()
        return response
    }
}
