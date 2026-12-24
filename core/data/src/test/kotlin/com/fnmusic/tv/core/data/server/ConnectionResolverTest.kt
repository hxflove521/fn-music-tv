package com.fnmusic.tv.core.data.server

import com.fnmusic.tv.core.model.AppError
import com.fnmusic.tv.core.model.AppException
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ConnectionResolverTest {
    @Test fun `direct https input uses the standard port`() = runBlocking {
        val resolver = ConnectionResolver(OkHttpClient())

        val target = resolver.resolve("https://nas.example.com", useHttps = false)

        assertEquals("https://nas.example.com/music/api/v1/", target.server.apiBase.toString())
    }

    @Test fun `fnid lookup probes returned addresses and selects the first reachable candidate`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(
                MockResponse.Builder().body(
                    """{"code":0,"msg":"","data":{"ipv4":["127.0.0.1"],"publicIpv4":[],"publicIpv6":[],"fn":[],"port":{"httpPort":${server.port},"httpsPort":1}}}""",
                ).build(),
            )
            server.enqueue(MockResponse.Builder().code(204).build())
            val resolver = ConnectionResolver(
                client = OkHttpClient(),
                fnLookupUrl = server.url("api/v1/fn/con").toString(),
                fnConnectSigner = testSigner(),
            )

            val target = resolver.resolve("sample123", useHttps = false)

            assertEquals("http://127.0.0.1:${server.port}/music/api/v1/", target.server.apiBase.toString())
            assertTrue(!target.relayMode)
            val lookup = server.takeRequest()
            assertEquals("POST", lookup.method)
            assertEquals(
                "nonce=123456&timestamp=1700000000000&sign=49870382dce6ff180806efc57273f8bf",
                lookup.headers["authx"],
            )
        }
    }

    @Test fun `signer clears temporary credential bytes after use`() {
        val prefix = "test-prefix".toByteArray()
        val apiKey = "test-key".toByteArray()
        val credentials = object : FnConnectCredentials {
            override val isConfigured = true
            override fun authxPrefix(): ByteArray = prefix
            override fun apiKey(): ByteArray = apiKey
        }

        val header = FnConnectSigner(
            credentials = credentials,
            nonceProvider = { "123456" },
            timestampProvider = { "1700000000000" },
        ).authx("/api/v1/fn/con", """{"fnId":"sample123"}""")

        assertNotNull(header)
        assertTrue(prefix.all { it == 0.toByte() })
        assertTrue(apiKey.all { it == 0.toByte() })
    }

    @Test fun `unconfigured signer produces no header`() {
        val credentials = object : FnConnectCredentials {
            override val isConfigured = false
            override fun authxPrefix(): ByteArray = error("must not be read")
            override fun apiKey(): ByteArray = error("must not be read")
        }

        assertNull(FnConnectSigner(credentials).authx("/api/v1/fn/con", "{}"))
    }

    @Test fun `signer clears prefix when api key loading fails`() {
        val prefix = "test-prefix".toByteArray()
        val credentials = object : FnConnectCredentials {
            override val isConfigured = true
            override fun authxPrefix(): ByteArray = prefix
            override fun apiKey(): ByteArray = error("unreadable")
        }

        assertTrue(runCatching { FnConnectSigner(credentials).authx("/api/v1/fn/con", "{}") }.isFailure)
        assertTrue(prefix.all { it == 0.toByte() })
    }

    @Test fun `generated credentials match the build environment`() {
        val expectedPrefix = System.getenv("FN_CONNECT_AUTHX_PREFIX")
        val expectedApiKey = System.getenv("FN_CONNECT_API_KEY")
        if (expectedPrefix == null && expectedApiKey == null) {
            assertFalse(GeneratedFnConnectCredentials.isConfigured)
            return
        }

        assertNotNull(expectedPrefix)
        assertNotNull(expectedApiKey)
        assertTrue(GeneratedFnConnectCredentials.isConfigured)
        val expectedPrefixBytes = expectedPrefix!!.toByteArray()
        val expectedApiKeyBytes = expectedApiKey!!.toByteArray()
        val actualPrefix = GeneratedFnConnectCredentials.authxPrefix()
        val actualApiKey = GeneratedFnConnectCredentials.apiKey()
        try {
            assertArrayEquals(expectedPrefixBytes, actualPrefix)
            assertArrayEquals(expectedApiKeyBytes, actualApiKey)
        } finally {
            expectedPrefixBytes.fill(0)
            expectedApiKeyBytes.fill(0)
            actualPrefix.fill(0)
            actualApiKey.fill(0)
        }
    }

    @Test fun `access code is encoded and relay headers are returned for every request`() {
        val access = ConnectionAccess.from("safe-code", relayMode = true)

        assertEquals("c2FmZS1jb2Rl", access.encodedAccessCode)
        assertEquals("music-token=token; mode=relay", access.headers("token")["Cookie"])
        assertEquals("app", access.headers()["x-access-source"])
    }

    @Test fun `missing required access code has a dedicated error`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().code(401).build())
            val normalized = ServerUrlNormalizer.normalize(server.url("/").toString(), false) as ServerUrlResult.Valid
            val resolver = ConnectionResolver(OkHttpClient())

            val error = runCatching {
                resolver.verifyAccessCode(ConnectionTarget(normalized.server, false), "")
            }.exceptionOrNull() as AppException

            assertEquals(AppError.AccessCodeRequired, error.error)
        }
    }

    @Test fun `access code verification preserves relay request headers`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().code(204).build())
            val normalized = ServerUrlNormalizer.normalize(server.url("/").toString(), false) as ServerUrlResult.Valid
            val resolver = ConnectionResolver(OkHttpClient())

            val access = resolver.verifyAccessCode(ConnectionTarget(normalized.server, relayMode = true), "safe-code")

            val request = server.takeRequest()
            assertEquals("c2FmZS1jb2Rl", access.encodedAccessCode)
            assertEquals("mode=relay", request.headers["Cookie"])
            assertEquals("c2FmZS1jb2Rl", request.headers["x-access-code"])
            assertEquals("app", request.headers["x-access-source"])
        }
    }

    @Test fun `unconfigured signer reports missing fn connect configuration`() = runBlocking {
        val credentials = object : FnConnectCredentials {
            override val isConfigured = false
            override fun authxPrefix(): ByteArray = error("must not be read")
            override fun apiKey(): ByteArray = error("must not be read")
        }
        val resolver = ConnectionResolver(
            client = OkHttpClient(),
            fnLookupUrl = "https://fn-lookup.example.com/api/v1/fn/con",
            fnConnectSigner = FnConnectSigner(credentials),
        )

        val error = runCatching { resolver.resolve("sample123", useHttps = true) }.exceptionOrNull() as AppException

        assertEquals(AppError.FnConnectNotConfigured, error.error)
    }

    @Test fun `fnid lookup rejection preserves upstream error code`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().body("""{"code":5000,"msg":"invalid sign","data":null}""").build())
            val resolver = ConnectionResolver(
                client = OkHttpClient(),
                fnLookupUrl = server.url("api/v1/fn/con").toString(),
                fnConnectSigner = testSigner(),
            )

            val error = runCatching { resolver.resolve("sample123", useHttps = true) }.exceptionOrNull() as AppException

            assertEquals(AppError.FnIdLookupRejected(5000), error.error)
        }
    }

    @Test fun `fnid lookup http failure preserves status code`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().code(401).build())
            val resolver = ConnectionResolver(
                client = OkHttpClient(),
                fnLookupUrl = server.url("api/v1/fn/con").toString(),
                fnConnectSigner = testSigner(),
            )

            val error = runCatching { resolver.resolve("sample123", useHttps = true) }.exceptionOrNull() as AppException

            assertEquals(AppError.FnIdLookupRejected(401), error.error)
        }
    }

    @Test fun `fnid lookup certificate failure is distinct from nas certificate error`() = runBlocking {
        val heldCertificate = HeldCertificate.Builder().addSubjectAlternativeName("127.0.0.1").build()
        val serverCertificates = HandshakeCertificates.Builder().heldCertificate(heldCertificate).build()
        val server = MockWebServer()
        server.useHttps(serverCertificates.sslSocketFactory())
        server.start()
        try {
            val resolver = ConnectionResolver(
                client = OkHttpClient(),
                fnLookupUrl = "https://127.0.0.1:${server.port}/api/v1/fn/con",
                fnConnectSigner = testSigner(),
            )

            val error = runCatching { resolver.resolve("sample123", useHttps = true) }.exceptionOrNull() as AppException

            assertEquals("cause=${error.cause}", AppError.FnIdLookupCertificateUntrusted, error.error)
        } finally {
            server.close()
        }
    }

    @Test fun `fnid lookup network failure reports lookup unavailable`() = runBlocking {
        val server = MockWebServer()
        server.start()
        val url = server.url("api/v1/fn/con").toString()
        server.close()
        val resolver = ConnectionResolver(
            client = OkHttpClient(),
            fnLookupUrl = url,
            fnConnectSigner = testSigner(),
        )

        val error = runCatching { resolver.resolve("sample123", useHttps = true) }.exceptionOrNull() as AppException

        assertEquals(AppError.FnIdLookupUnavailable, error.error)
    }

    @Test fun `unreachable fnid candidates report candidate count`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(
                MockResponse.Builder().body(
                    """{"code":0,"msg":"","data":{"ipv4":["127.0.0.1"],"publicIpv4":[],"publicIpv6":[],"fn":[],"port":{"httpPort":1,"httpsPort":1}}}""",
                ).build(),
            )
            val resolver = ConnectionResolver(
                client = OkHttpClient(),
                fnLookupUrl = server.url("api/v1/fn/con").toString(),
                fnConnectSigner = testSigner(),
            )

            val error = runCatching { resolver.resolve("sample123", useHttps = true) }.exceptionOrNull() as AppException

            assertEquals(AppError.FnIdNoReachableCandidate(2), error.error)
        }
    }

    @Test fun `https switch restricts fnid candidates to https addresses`() {
        val params = FnConnectionParams(
            internalIpv4 = listOf("192.168.1.10"),
            publicIpv4 = listOf("1.2.3.4"),
            publicIpv6 = emptyList(),
            relayAddresses = listOf("sample123.5ddd.com"),
            httpPort = 5666,
            httpsPort = 5667,
        )
        val resolver = ConnectionResolver(client = OkHttpClient(), fnLookupUrl = "https://example.invalid/api/v1/fn/con")

        val httpsOnly = resolver.buildCandidates("sample123", params, httpsOnly = true)
        val all = resolver.buildCandidates("sample123", params, httpsOnly = false)

        assertEquals(3, httpsOnly.size)
        assertTrue(httpsOnly.all { it.url.isHttps })
        assertEquals(5, all.size)
        assertTrue(all.any { !it.url.isHttps })

        val relayOnly = resolver.buildCandidates("sample123", params, httpsOnly = true, relayOnly = true)
        assertEquals(1, relayOnly.size)
        assertEquals("https://sample123.5ddd.com/", relayOnly.single().url.toString())
        assertTrue(relayOnly.single().relayMode)
    }

    @Test fun `certificate failures on fnid candidates are reported distinctly`() = runBlocking {
        val heldCertificate = HeldCertificate.Builder().addSubjectAlternativeName("127.0.0.1").build()
        val serverCertificates = HandshakeCertificates.Builder().heldCertificate(heldCertificate).build()
        val secureServer = MockWebServer()
        secureServer.useHttps(serverCertificates.sslSocketFactory())
        secureServer.start()
        val lookupServer = MockWebServer()
        lookupServer.start()
        lookupServer.enqueue(
            MockResponse.Builder().body(
                """{"code":0,"msg":"","data":{"ipv4":["127.0.0.1"],"publicIpv4":[],"publicIpv6":[],"fn":[],"port":{"httpPort":1,"httpsPort":${secureServer.port}}}}""",
            ).build(),
        )
        try {
            val resolver = ConnectionResolver(
                client = OkHttpClient(),
                fnLookupUrl = lookupServer.url("api/v1/fn/con").toString(),
                fnConnectSigner = testSigner(),
            )

            val error = runCatching { resolver.resolve("sample123", useHttps = true) }.exceptionOrNull() as AppException

            assertEquals(AppError.FnIdCandidateCertificateUntrusted(1), error.error)
        } finally {
            lookupServer.close()
            secureServer.close()
        }
    }

    private fun testSigner(): FnConnectSigner = FnConnectSigner(
        credentials = object : FnConnectCredentials {
            override val isConfigured = true
            override fun authxPrefix(): ByteArray = "test-prefix".toByteArray()
            override fun apiKey(): ByteArray = "test-key".toByteArray()
        },
        nonceProvider = { "123456" },
        timestampProvider = { "1700000000000" },
    )
}
