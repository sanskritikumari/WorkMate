package com.workmate.app.security

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.workmate.app.core.model.Role
import com.workmate.app.core.model.User
import com.workmate.app.core.network.AuthInterceptor
import com.workmate.app.core.network.TokenRefreshInterceptor
import com.workmate.app.core.network.TokenResponse
import com.workmate.app.core.security.NetworkSecurity
import com.workmate.app.core.security.RootDetector
import com.workmate.app.core.security.SessionStore
import com.workmate.app.core.security.TokenCipher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.CertificatePinner
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.InetAddress
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLPeerUnverifiedException

/** Plain JVM tests against a real local HTTP(S) server: no Android needed for these pieces. */
class TokenAndPinningTest {
    @get:Rule val tmp = TemporaryFolder()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val server = MockWebServer()
    private lateinit var session: SessionStore
    private lateinit var client: OkHttpClient
    private val refreshCalls = AtomicInteger()
    @Volatile private var refreshWorks = true

    private val cipher = object : TokenCipher {
        override fun encrypt(plain: String) = "enc:" + plain.reversed()
        override fun decrypt(encoded: String) = encoded.removePrefix("enc:").reversed()
    }

    @Before fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/auth/refresh" -> {
                    refreshCalls.incrementAndGet()
                    Thread.sleep(50)        // let parallel requests pile up behind the first refresh
                    if (refreshWorks && request.body.readUtf8().contains("rt-1"))
                        MockResponse().setBody(json.encodeToString(TokenResponse.serializer(), TokenResponse("new-access", "rt-2", 900)))
                    else MockResponse().setResponseCode(401).setBody("""{"code":"INVALID_REFRESH","message":"Please sign in again"}""")
                }
                else -> if (request.getHeader("Authorization") == "Bearer new-access") MockResponse().setBody("""{"ok":true}""")
                    else MockResponse().setResponseCode(401).setBody("""{"code":"UNAUTHORIZED","message":"expired"}""")
            }
        }
        server.start()
        val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { tmp.newFile("session.preferences_pb").also { it.delete() } })
        session = SessionStore(store, cipher, json)
        runBlocking { session.save("old-access", User("E1", "Test User", "t@x", Role.EMPLOYEE, "Dev", "Eng", null), "rt-1") }
        val refresh = TokenRefreshInterceptor(session, json, { client }, server.url("/").toString())
        client = OkHttpClient.Builder().addInterceptor(AuthInterceptor(session)).addInterceptor(refresh).build()
    }

    @After fun tearDown() { server.shutdown(); scope.cancel() }

    private fun get(path: String = "/me") = client.newCall(Request.Builder().url(server.url(path)).build()).execute()

    @Test fun `an expired access token is refreshed once and the request retried`() {
        get().use { assertEquals(200, it.code) }
        assertEquals("new-access", session.cachedToken())
        assertEquals("rt-2", session.cachedRefreshToken())
        assertEquals(1, refreshCalls.get())
        assertEquals(3, server.requestCount)            // 401, refresh, retry
    }

    @Test fun `ten parallel 401s cause a single refresh`() {
        val pool = Executors.newFixedThreadPool(10)
        val codes = (1..10).map { pool.submit<Int> { get("/data/$it").use { r -> r.code } } }.map { it.get(10, TimeUnit.SECONDS) }
        pool.shutdown()
        assertTrue(codes.all { it == 200 })
        assertEquals(1, refreshCalls.get())
    }

    @Test fun `a failed refresh ends the session`() = runBlocking {
        refreshWorks = false
        val signal = async(start = CoroutineStart.UNDISPATCHED) { withTimeout(5_000) { session.unauthorized.first() } }
        get().use { assertEquals(401, it.code) }
        signal.await()
        assertEquals(1, refreshCalls.get())
    }

    @Test fun `a request without a token (sign-in) is never retried`() {
        runBlocking { session.clear() }
        get().use { assertEquals(401, it.code) }
        assertEquals(0, refreshCalls.get())
    }

    // ------------------------------------------------------------------ certificate pinning over real TLS

    @Test fun `pinned client accepts the right key and rejects any other`() {
        val root = HeldCertificate.Builder().certificateAuthority(0).build()
        val leaf = HeldCertificate.Builder().addSubjectAlternativeName("localhost").signedBy(root).build()
        val https = MockWebServer().apply {
            useHttps(HandshakeCertificates.Builder().heldCertificate(leaf, root.certificate).build().sslSocketFactory(), false)
            dispatcher = object : Dispatcher() { override fun dispatch(request: RecordedRequest) = MockResponse().setBody("ok") }
            start(InetAddress.getByName("localhost"), 0)
        }
        val trust = HandshakeCertificates.Builder().addTrustedCertificate(root.certificate).build()
        fun call(pins: String): Int {
            val c = OkHttpClient.Builder().sslSocketFactory(trust.sslSocketFactory(), trust.trustManager)
                .apply { NetworkSecurity().certificatePinner(pins)?.let(::certificatePinner) }.build()
            return c.newCall(Request.Builder().url(https.url("/")).build()).execute().use { it.code }
        }
        try {
            assertEquals(200, call(""))                                                   // no pins: normal TLS
            assertEquals(200, call("localhost=" + CertificatePinner.pin(leaf.certificate)))
            assertEquals(200, call("localhost=sha256/AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=;localhost=" + CertificatePinner.pin(root.certificate)))  // backup pin
            val rejected = runCatching { call("localhost=sha256/AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=") }.exceptionOrNull()
            assertTrue("expected a pin failure but got $rejected", rejected is SSLPeerUnverifiedException)
        } finally { https.shutdown() }
    }

    @Test fun `pin specs are parsed and invalid entries dropped`() {
        val pins = NetworkSecurity.parse(" a.example.com=sha256/AAAAAAAAAAAAAAAAAAAAAAAAAAA= ; b.example.com=sha256/BBBBBBBBBBBBBBBBBBBBBBBBBBB=,bad,c.example.com=md5/xyz,=sha256/CCCCCCCCCCCCCCCCCCCC")
        assertEquals(listOf("a.example.com", "b.example.com"), pins.map { it.first })
        assertNull(NetworkSecurity().certificatePinner(""))
    }

    @Test fun `root detection looks for su, root apps and test-keys`() {
        assertFalse(RootDetector({ false }, "release-keys").isProbablyRooted())
        assertTrue(RootDetector({ it == "/system/xbin/su" }, "release-keys").findings().single().contains("/system/xbin/su"))
        assertTrue(RootDetector({ it == "/data/adb/magisk" }, null).isProbablyRooted())
        assertEquals(listOf("Firmware signed with test keys"), RootDetector({ false }, "dev,test-keys").findings())
    }
}
