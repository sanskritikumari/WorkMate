package com.workmate.app.mock

import com.workmate.app.core.util.DevSettings
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import java.io.IOException

/**
 * Answers every request from MockBackend instead of the network. The request still goes through
 * Retrofit, OkHttp and the auth interceptor, so the whole client stack is exercised for real.
 */
class MockInterceptor(private val backend: MockBackend, private val dev: DevSettings) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (dev.offline.value) throw IOException("Simulated offline (demo setting)")
        if (backend.latencyMs > 0) Thread.sleep(backend.latencyMs)
        val body = request.body?.let { b -> Buffer().also { b.writeTo(it) }.readUtf8() }
        val url = request.url
        val token = request.header("Authorization")?.removePrefix("Bearer ")?.trim()
        val query = url.queryParameterNames.associateWith { url.queryParameter(it).orEmpty() }
        val result = backend.handle(request.method, url.encodedPath, query, body, token)
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(result.code)
            .message(if (result.code < 400) "OK" else "Error")
            .body(result.body.toResponseBody("application/json; charset=utf-8".toMediaType()))
            .build()
    }
}
