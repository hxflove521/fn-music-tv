package com.fnmusic.tv.core.data.pairing

import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL
import java.security.SecureRandom
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanPairingServerTest {
    private data class HttpResponse(val status: Int, val body: String)

    @Test
    fun servesEmbeddedPageWithNoStoreHeaders() {
        val server = newServer()
        val started = server.start() as LanPairingServer.StartResult.Started
        try {
            val connection = URL(started.url.substringBefore('#')).openConnection() as HttpURLConnection
            connection.connectTimeout = 3000
            connection.readTimeout = 3000
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            assertEquals(200, connection.responseCode)
            assertEquals("no-store", connection.getHeaderField("Cache-Control"))
            assertEquals("no-referrer", connection.getHeaderField("Referrer-Policy"))
            assertTrue(body.contains("飞牛音乐"))
            assertTrue(body.contains("gcmEncrypt"))
            assertTrue(body.contains("location.hash"))
        } finally {
            server.close()
        }
    }

    @Test
    fun acceptsEncryptedCredentialsOnceAndCloses() {
        val credentials = AtomicReference<PairingCredentials?>()
        val received = CountDownLatch(1)
        val closeReason = AtomicReference<LanPairingServer.CloseReason?>()
        val closed = CountDownLatch(1)
        val server = newServer()
        server.onCredentials = {
            credentials.set(it)
            received.countDown()
        }
        server.onClosed = {
            closeReason.set(it)
            closed.countDown()
        }
        val started = server.start() as LanPairingServer.StartResult.Started
        val base = baseUrl(started.url)
        val key = keyOf(started.url)

        val first = post(
            "$base/submit",
            Base64Url.encode(encrypt(key, """{"u":"tester","p":"secret-1","c":"123456"}""".toByteArray())),
        )
        assertEquals(200, first.status)
        assertEquals("ok", first.body)
        assertTrue(received.await(3, TimeUnit.SECONDS))
        assertEquals("tester", credentials.get()?.username)
        assertEquals("secret-1", credentials.get()?.password?.concatToString())
        assertEquals("123456", credentials.get()?.accessCode?.concatToString())
        assertTrue(closed.await(3, TimeUnit.SECONDS))
        assertEquals(LanPairingServer.CloseReason.Paired, closeReason.get())

        val rejected = runCatching { post("$base/submit", "AAAA") }
        assertTrue(rejected.exceptionOrNull() is ConnectException)
    }

    @Test
    fun acceptsPayloadProducedByEmbeddedPage() {
        // 由内嵌页面的 JS 用固定密钥 00..1f、固定 IV 生成的密文（已用 Node crypto 双向核对）。
        val fixedKeyRandom = object : SecureRandom() {
            override fun nextBytes(bytes: ByteArray) {
                for (index in bytes.indices) bytes[index] = index.toByte()
            }
        }
        val credentials = AtomicReference<PairingCredentials?>()
        val received = CountDownLatch(1)
        val server = LanPairingServer(
            preferredPort = 0,
            random = fixedKeyRandom,
            lanAddressProvider = { "127.0.0.1" },
        )
        server.onCredentials = {
            credentials.set(it)
            received.countDown()
        }
        val started = server.start() as LanPairingServer.StartResult.Started
        assertEquals("AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8", keyOf(started.url).let(Base64Url::encode))

        val response = post(
            "${baseUrl(started.url)}/submit",
            "CwoJCAcGBQQDAgEAW98sMAxKGfiMyv8JQeEFbaUhkMp2fs3RbNl1SMbxCwnFaWINPlE9MzckieH5k3mFLAmitGMkazc",
        )
        assertEquals(200, response.status)
        assertTrue(received.await(3, TimeUnit.SECONDS))
        assertEquals("tester", credentials.get()?.username)
        assertEquals("secret", credentials.get()?.password?.concatToString())
        assertEquals("123456", credentials.get()?.accessCode?.concatToString())
    }

    @Test
    fun rejectsPayloadEncryptedWithAnotherKey() {
        val credentials = AtomicReference<PairingCredentials?>()
        val server = newServer()
        server.onCredentials = { credentials.set(it) }
        val started = server.start() as LanPairingServer.StartResult.Started
        try {
            val wrongKey = ByteArray(32) { 0x5a }
            val response = post(
                "${baseUrl(started.url)}/submit",
                Base64Url.encode(encrypt(wrongKey, """{"u":"tester","p":"secret"}""".toByteArray())),
            )
            assertEquals(400, response.status)
            assertEquals("invalid_payload", response.body)
            assertNull(credentials.get())
        } finally {
            server.close()
        }
    }

    @Test
    fun rejectsGarbageSubmitBody() {
        val server = newServer()
        val started = server.start() as LanPairingServer.StartResult.Started
        try {
            val response = post("${baseUrl(started.url)}/submit", "not base64 at all")
            assertEquals(400, response.status)
            assertEquals("invalid_payload", response.body)
        } finally {
            server.close()
        }
    }

    @Test
    fun expiresAfterTtl() {
        val closeReason = AtomicReference<LanPairingServer.CloseReason?>()
        val closed = CountDownLatch(1)
        val server = LanPairingServer(
            preferredPort = 0,
            ttlMillis = 400,
            lanAddressProvider = { "127.0.0.1" },
        )
        server.onClosed = {
            closeReason.set(it)
            closed.countDown()
        }
        val started = server.start() as LanPairingServer.StartResult.Started
        assertTrue(closed.await(5, TimeUnit.SECONDS))
        assertEquals(LanPairingServer.CloseReason.Expired, closeReason.get())
        val rejected = runCatching { post("${baseUrl(started.url)}/submit", "AAAA") }
        assertTrue(rejected.exceptionOrNull() is ConnectException)
    }

    @Test
    fun fallsBackToEphemeralPortWhenPreferredPortIsBusy() {
        ServerSocket(0).use { occupied ->
            val server = LanPairingServer(preferredPort = occupied.localPort, lanAddressProvider = { "127.0.0.1" })
            val started = server.start() as LanPairingServer.StartResult.Started
            try {
                assertTrue(started.fallbackPort)
                assertTrue(started.port != occupied.localPort)
                assertEquals(200, get("${baseUrl(started.url)}/").status)
            } finally {
                server.close()
            }
        }
    }

    @Test
    fun failsClearlyWithoutLanAddress() {
        val server = LanPairingServer(preferredPort = 0, lanAddressProvider = { null })
        val result = server.start()
        assertEquals(LanPairingServer.StartResult.Failed("no_lan_address"), result)
    }

    @Test
    fun base64UrlRoundTrips() {
        val bytes = ByteArray(37) { (it * 7).toByte() }
        val encoded = Base64Url.encode(bytes)
        assertEquals(false, encoded.contains('='))
        assertTrue(Base64Url.decode(encoded)!!.contentEquals(bytes))
        assertTrue(Base64Url.decode("AAECAw")!!.contentEquals(byteArrayOf(0, 1, 2, 3)))
        assertNull(Base64Url.decode("**"))
    }

    private fun newServer(): LanPairingServer = LanPairingServer(
        preferredPort = 0,
        lanAddressProvider = { "127.0.0.1" },
    )

    private fun get(url: String): HttpResponse = request(url, "GET", null)

    private fun post(url: String, body: String): HttpResponse = request(url, "POST", body)

    private fun request(url: String, method: String, body: String?): HttpResponse {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 3000
        connection.readTimeout = 3000
        if (body != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "text/plain")
            connection.outputStream.use { it.write(body.toByteArray()) }
        }
        return try {
            val status = connection.responseCode
            val stream = if (status >= 400) connection.errorStream else connection.inputStream
            HttpResponse(status, stream?.use { it.readBytes().decodeToString() }.orEmpty())
        } finally {
            connection.disconnect()
        }
    }

    private fun keyOf(url: String): ByteArray = requireNotNull(Base64Url.decode(url.substringAfter('#', "")))

    private fun baseUrl(url: String): String = url.substringBefore('#').trimEnd('/')

    private fun encrypt(key: ByteArray, plaintext: ByteArray, iv: ByteArray = ByteArray(12) { (it + 1).toByte() }): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        return iv + cipher.doFinal(plaintext)
    }
}
