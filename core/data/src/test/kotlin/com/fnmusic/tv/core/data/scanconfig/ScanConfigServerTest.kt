package com.fnmusic.tv.core.data.scanconfig

import com.fnmusic.tv.core.model.PlayerStyle
import com.fnmusic.tv.core.model.preferences.AudioSpectrumBarWidth
import com.fnmusic.tv.core.model.preferences.AppThemeMode
import com.fnmusic.tv.core.model.preferences.AudioSpectrumColorMode
import com.fnmusic.tv.core.model.preferences.AudioSpectrumStyle
import com.fnmusic.tv.core.model.preferences.HomeEntry
import com.fnmusic.tv.core.model.preferences.HomeSection
import com.fnmusic.tv.core.model.preferences.LyricsBackgroundKind
import com.fnmusic.tv.core.model.preferences.LyricsBackgroundPolicy
import com.fnmusic.tv.core.model.preferences.LyricsFontFamily
import com.fnmusic.tv.core.model.preferences.LyricsFontSize
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanConfigServerTest {
    private data class HttpResponse(val status: Int, val body: String)

    private val defaultState = ScanConfigState(
        playerStyle = PlayerStyle.Poster,
        lyricsFontSize = LyricsFontSize.Medium,
        lyricsFontFamily = LyricsFontFamily.System,
        customFontName = null,
        customFontValid = false,
        hasLocalBackground = false,
        backgroundUrl = null,
        backgroundKind = LyricsBackgroundKind.Image,
        backgroundPolicy = LyricsBackgroundPolicy.AlwaysBackground,
        homeEntries = HomeEntry.entries.toList(),
        homeSections = HomeSection.entries.toList(),
        remainingSeconds = 0,
    )

    @Test
    fun servesEmbeddedPageWithSecurityHeaders() {
        val server = newServer()
        val started = server.start() as ScanConfigServer.StartResult.Started
        try {
            val connection = URL(started.url.substringBefore('#')).openConnection() as HttpURLConnection
            connection.connectTimeout = 3000
            connection.readTimeout = 3000
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            assertEquals(200, connection.responseCode)
            assertEquals("no-store", connection.getHeaderField("Cache-Control"))
            assertEquals("no-referrer", connection.getHeaderField("Referrer-Policy"))
            assertEquals("nosniff", connection.getHeaderField("X-Content-Type-Options"))
            val csp = connection.getHeaderField("Content-Security-Policy")
            assertTrue(csp.contains("default-src 'none'"))
            assertTrue(csp.contains("connect-src 'self'"))
            assertTrue(body.contains("飞牛音乐"))
            assertTrue(body.contains("X-Config-Key"))
            assertTrue(body.contains("location.hash"))
            assertTrue(body.contains("id=\"spectra\""))
            assertTrue(body.contains("class=\"group\""))
        } finally {
            server.close()
        }
    }

    @Test
    fun rejectsApiRequestsWithoutKey() {
        val handler = FakeHandler(defaultState)
        val server = newServer(handler)
        val started = server.start() as ScanConfigServer.StartResult.Started
        try {
            val response = request("${baseUrl(started.url)}/api/state", "GET", null, null)
            assertEquals(401, response.status)
            assertTrue(response.body.contains("unauthorized"))
        } finally {
            server.close()
        }
    }

    @Test
    fun rejectsApiRequestsWithWrongKey() {
        val handler = FakeHandler(defaultState)
        val server = newServer(handler)
        val started = server.start() as ScanConfigServer.StartResult.Started
        try {
            val response = request("${baseUrl(started.url)}/api/state", "GET", null, "AAAA")
            assertEquals(401, response.status)
        } finally {
            server.close()
        }
    }

    @Test
    fun returnsCurrentState() {
        val handler = FakeHandler(
            defaultState.copy(
                playerStyle = PlayerStyle.Lyrics,
                lyricsFontSize = LyricsFontSize.Large,
                lyricsFontFamily = LyricsFontFamily.Serif,
                customFontName = "font.ttf",
                customFontValid = true,
                backgroundUrl = "https://example.com/bg.gif",
                backgroundKind = LyricsBackgroundKind.Video,
                backgroundPolicy = LyricsBackgroundPolicy.CoverFirst,
                spectrumStyle = AudioSpectrumStyle.Dots,
                spectrumColorMode = AudioSpectrumColorMode.Theme,
                spectrumOpacity = 60,
                spectrumBarWidth = AudioSpectrumBarWidth.Thick,
                appThemeMode = AppThemeMode.Light,
            ),
        )
        val server = newServer(handler)
        val started = server.start() as ScanConfigServer.StartResult.Started
        try {
            val response = request("${baseUrl(started.url)}/api/state", "GET", null, keyOf(started.url))
            assertEquals(200, response.status)
            assertTrue(response.body.contains("\"playerStyle\":\"Lyrics\""))
            assertTrue(response.body.contains("\"lyricsFontSize\":\"Large\""))
            assertTrue(response.body.contains("\"lyricsFontFamily\":\"Serif\""))
            assertTrue(response.body.contains("\"customFontName\":\"font.ttf\""))
            assertTrue(response.body.contains("\"customFontValid\":true"))
            assertTrue(response.body.contains("\"backgroundUrl\":\"https://example.com/bg.gif\""))
            assertTrue(response.body.contains("\"backgroundKind\":\"Video\""))
            assertTrue(response.body.contains("\"backgroundPolicy\":\"CoverFirst\""))
            assertTrue(response.body.contains("\"spectrumStyle\":\"Dots\""))
            assertTrue(response.body.contains("\"spectrumColorMode\":\"Theme\""))
            assertTrue(response.body.contains("\"spectrumOpacity\":60"))
            assertTrue(response.body.contains("\"spectrumBarWidth\":\"Thick\""))
            assertTrue(response.body.contains("\"appThemeMode\":\"Light\""))
            assertTrue(
                response.body.contains(
                    "\"homeEntries\":[\"RecentListening\",\"Roam\",\"Favorites\",\"RecentPlayed\",\"Playlists\"]",
                ),
            )
            assertTrue(
                response.body.contains(
                    "\"homeSections\":[\"RecentPlayed\",\"RecentAddedTracks\",\"RecentAddedAlbums\",\"MyPlaylists\"]",
                ),
            )
            assertTrue(response.body.contains("\"remainingSeconds\":"))
        } finally {
            server.close()
        }
    }

    @Test
    fun appliesSettingsUpdate() {
        val handler = FakeHandler(defaultState)
        val server = newServer(handler)
        val started = server.start() as ScanConfigServer.StartResult.Started
        try {
            val response = request(
                "${baseUrl(started.url)}/api/settings",
                "POST",
                """{"playerStyle":"Cover","lyricsFontSize":"ExtraLarge","lyricsFontFamily":"Custom","backgroundUrl":"https://example.com/a.mp4","backgroundKind":"Video","clearBackgroundImage":true,"backgroundPolicy":"Random","spectrumStyle":"Wave","spectrumColorMode":"Theme","spectrumOpacity":40,"spectrumBarWidth":"Thin","appThemeMode":"System"}""".toByteArray(),
                keyOf(started.url),
                contentType = "application/json",
            )
            assertEquals(200, response.status)
            val update = handler.updates.single()
            assertEquals(PlayerStyle.Cover, update.playerStyle)
            assertEquals(LyricsFontSize.ExtraLarge, update.lyricsFontSize)
            assertEquals(LyricsFontFamily.Custom, update.lyricsFontFamily)
            assertEquals("https://example.com/a.mp4", update.backgroundUrl)
            assertEquals(LyricsBackgroundKind.Video, update.backgroundKind)
            assertTrue(update.clearBackgroundImage)
            assertEquals(LyricsBackgroundPolicy.Random, update.backgroundPolicy)
            assertEquals(AudioSpectrumStyle.Wave, update.spectrumStyle)
            assertEquals(AudioSpectrumColorMode.Theme, update.spectrumColorMode)
            assertEquals(40, update.spectrumOpacity)
            assertEquals(AudioSpectrumBarWidth.Thin, update.spectrumBarWidth)
            assertEquals(AppThemeMode.System, update.appThemeMode)
        } finally {
            server.close()
        }
    }

    @Test
    fun appliesHomeVisibilityUpdate() {
        val handler = FakeHandler(defaultState)
        val server = newServer(handler)
        val started = server.start() as ScanConfigServer.StartResult.Started
        try {
            val response = request(
                "${baseUrl(started.url)}/api/settings",
                "POST",
                """{"homeEntries":["Playlists","Roam"],"homeSections":["MyPlaylists","RecentAddedAlbums"]}""".toByteArray(),
                keyOf(started.url),
                contentType = "application/json",
            )
            assertEquals(200, response.status)
            val update = handler.updates.single()
            assertEquals(listOf(HomeEntry.Playlists, HomeEntry.Roam), update.homeEntries)
            assertEquals(listOf(HomeSection.MyPlaylists, HomeSection.RecentAddedAlbums), update.homeSections)
        } finally {
            server.close()
        }
    }

    @Test
    fun rejectsUnknownHomeVisibilityValues() {
        val handler = FakeHandler(defaultState)
        val server = newServer(handler)
        val started = server.start() as ScanConfigServer.StartResult.Started
        try {
            val unknownEntry = request(
                "${baseUrl(started.url)}/api/settings",
                "POST",
                """{"homeEntries":["Roam","Vinyl"]}""".toByteArray(),
                keyOf(started.url),
                contentType = "application/json",
            )
            assertEquals(400, unknownEntry.status)
            val wrongType = request(
                "${baseUrl(started.url)}/api/settings",
                "POST",
                """{"homeSections":"RecentPlayed"}""".toByteArray(),
                keyOf(started.url),
                contentType = "application/json",
            )
            assertEquals(400, wrongType.status)
            assertTrue(handler.updates.isEmpty())
        } finally {
            server.close()
        }
    }

    @Test
    fun rejectsInvalidSettingsPayload() {
        val handler = FakeHandler(defaultState)
        val server = newServer(handler)
        val started = server.start() as ScanConfigServer.StartResult.Started
        try {
            val unknownStyle = request(
                "${baseUrl(started.url)}/api/settings",
                "POST",
                """{"playerStyle":"Vinyl"}""".toByteArray(),
                keyOf(started.url),
                contentType = "application/json",
            )
            assertEquals(400, unknownStyle.status)
            val badUrl = request(
                "${baseUrl(started.url)}/api/settings",
                "POST",
                """{"backgroundUrl":"javascript:alert(1)"}""".toByteArray(),
                keyOf(started.url),
                contentType = "application/json",
            )
            assertEquals(400, badUrl.status)
            val badOpacity = request(
                "${baseUrl(started.url)}/api/settings",
                "POST",
                """{"spectrumOpacity":150}""".toByteArray(),
                keyOf(started.url),
                contentType = "application/json",
            )
            assertEquals(400, badOpacity.status)
            val badColor = request(
                "${baseUrl(started.url)}/api/settings",
                "POST",
                """{"spectrumColorMode":"Rainbow"}""".toByteArray(),
                keyOf(started.url),
                contentType = "application/json",
            )
            assertEquals(400, badColor.status)
            val badBarWidth = request(
                "${baseUrl(started.url)}/api/settings",
                "POST",
                """{"spectrumBarWidth":"Giant"}""".toByteArray(),
                keyOf(started.url),
                contentType = "application/json",
            )
            assertEquals(400, badBarWidth.status)
            val badTheme = request(
                "${baseUrl(started.url)}/api/settings",
                "POST",
                """{"appThemeMode":"Sepia"}""".toByteArray(),
                keyOf(started.url),
                contentType = "application/json",
            )
            assertEquals(400, badTheme.status)
            assertTrue(handler.updates.isEmpty())
        } finally {
            server.close()
        }
    }

    @Test
    fun forwardsRejectedResultFromHandler() {
        val handler = FakeHandler(defaultState).apply {
            nextResult = ScanConfigResult.Rejected("custom_font_missing")
        }
        val server = newServer(handler)
        val started = server.start() as ScanConfigServer.StartResult.Started
        try {
            val response = request(
                "${baseUrl(started.url)}/api/settings",
                "POST",
                """{"lyricsFontFamily":"Custom"}""".toByteArray(),
                keyOf(started.url),
                contentType = "application/json",
            )
            assertEquals(422, response.status)
            assertTrue(response.body.contains("custom_font_missing"))
        } finally {
            server.close()
        }
    }

    @Test
    fun acceptsFontUploadWithSfntHeader() {
        val handler = FakeHandler(defaultState)
        val server = newServer(handler)
        val started = server.start() as ScanConfigServer.StartResult.Started
        try {
            val font = ByteArray(64).apply {
                this[0] = 0x00
                this[1] = 0x01
                this[4] = 0x10
            }
            val response = request(
                "${baseUrl(started.url)}/api/font?name=My%20Font.ttf",
                "POST",
                font,
                keyOf(started.url),
                contentType = "application/octet-stream",
            )
            assertEquals(200, response.status)
            assertEquals("My Font.ttf", handler.savedFontName)
            assertTrue(handler.savedFontBytes!!.contentEquals(font))
        } finally {
            server.close()
        }
    }

    @Test
    fun rejectsFontUploadWithoutSfntHeader() {
        val handler = FakeHandler(defaultState)
        val server = newServer(handler)
        val started = server.start() as ScanConfigServer.StartResult.Started
        try {
            val response = request(
                "${baseUrl(started.url)}/api/font?name=bad.ttf",
                "POST",
                ByteArray(64) { 0x5a },
                keyOf(started.url),
                contentType = "application/octet-stream",
            )
            assertEquals(415, response.status)
            assertTrue(response.body.contains("unsupported_font"))
            assertEquals(0, handler.savedFontBytes?.size ?: 0)
        } finally {
            server.close()
        }
    }

    @Test
    fun acceptsGifBackgroundAndRejectsUnknownImage() {
        val handler = FakeHandler(defaultState)
        val server = newServer(handler)
        val started = server.start() as ScanConfigServer.StartResult.Started
        try {
            val gif = "GIF89a".toByteArray() + ByteArray(16)
            val accepted = request(
                "${baseUrl(started.url)}/api/background",
                "POST",
                gif,
                keyOf(started.url),
                contentType = "application/octet-stream",
            )
            assertEquals(200, accepted.status)
            assertEquals("gif", handler.savedBackgroundExtension)

            val rejected = request(
                "${baseUrl(started.url)}/api/background",
                "POST",
                ByteArray(32) { 0x01 },
                keyOf(started.url),
                contentType = "application/octet-stream",
            )
            assertEquals(415, rejected.status)
            assertTrue(rejected.body.contains("unsupported_background"))
        } finally {
            server.close()
        }
    }

    @Test
    fun rejectsOversizedUploadFromHeaders() {
        val server = newServer()
        val started = server.start() as ScanConfigServer.StartResult.Started
        try {
            val port = started.port
            Socket("127.0.0.1", port).use { socket ->
                val key = keyOf(started.url)
                val request = buildString {
                    append("POST /api/font HTTP/1.1\r\n")
                    append("Host: 127.0.0.1\r\n")
                    append("X-Config-Key: ").append(key).append("\r\n")
                    append("Content-Length: ").append(13 * 1024 * 1024).append("\r\n")
                    append("\r\n")
                }
                socket.getOutputStream().write(request.toByteArray(Charsets.US_ASCII))
                socket.getOutputStream().flush()
                socket.soTimeout = 3000
                val response = socket.getInputStream().bufferedReader().readText()
                assertTrue(response.contains("413"))
                assertTrue(response.contains("payload_too_large"))
            }
        } finally {
            server.close()
        }
    }

    @Test
    fun stopsAfterCloseRequest() {
        val closeReason = AtomicReference<ScanConfigServer.CloseReason?>()
        val closed = CountDownLatch(1)
        val server = newServer()
        server.onClosed = {
            closeReason.set(it)
            closed.countDown()
        }
        val started = server.start() as ScanConfigServer.StartResult.Started
        val response = request(
            "${baseUrl(started.url)}/api/close",
            "POST",
            ByteArray(0),
            keyOf(started.url),
        )
        assertEquals(200, response.status)
        assertTrue(closed.await(3, TimeUnit.SECONDS))
        assertEquals(ScanConfigServer.CloseReason.Requested, closeReason.get())
        val rejected = runCatching { request("${baseUrl(started.url)}/api/state", "GET", null, keyOf(started.url)) }
        assertTrue(rejected.exceptionOrNull() is ConnectException)
    }

    @Test
    fun expiresAfterTtl() {
        val closeReason = AtomicReference<ScanConfigServer.CloseReason?>()
        val closed = CountDownLatch(1)
        val server = ScanConfigServer(
            preferredPort = 0,
            handler = FakeHandler(defaultState),
            ttlMillis = 400,
            lanAddressProvider = { "127.0.0.1" },
        )
        server.onClosed = {
            closeReason.set(it)
            closed.countDown()
        }
        val started = server.start() as ScanConfigServer.StartResult.Started
        assertTrue(closed.await(5, TimeUnit.SECONDS))
        assertEquals(ScanConfigServer.CloseReason.Expired, closeReason.get())
        val rejected = runCatching { request("${baseUrl(started.url)}/api/state", "GET", null, keyOf(started.url)) }
        assertTrue(rejected.exceptionOrNull() is ConnectException)
    }

    @Test
    fun shutsDownAfterRepeatedUnauthorizedAttempts() {
        val closeReason = AtomicReference<ScanConfigServer.CloseReason?>()
        val closed = CountDownLatch(1)
        val server = newServer()
        server.onClosed = {
            closeReason.set(it)
            closed.countDown()
        }
        val started = server.start() as ScanConfigServer.StartResult.Started
        val statuses = (1..8).map { attempt ->
            runCatching {
                request("${baseUrl(started.url)}/api/state", "GET", null, "wrong-$attempt").status
            }.getOrDefault(-1)
        }
        assertEquals(7, statuses.count { it == 401 })
        assertEquals(429, statuses.last())
        assertTrue(closed.await(3, TimeUnit.SECONDS))
        assertEquals(ScanConfigServer.CloseReason.Failed, closeReason.get())
    }

    @Test
    fun fallsBackToEphemeralPortWhenPreferredPortIsBusy() {
        java.net.ServerSocket(0).use { occupied ->
            val server = ScanConfigServer(
                preferredPort = occupied.localPort,
                handler = FakeHandler(defaultState),
                lanAddressProvider = { "127.0.0.1" },
            )
            val started = server.start() as ScanConfigServer.StartResult.Started
            try {
                assertTrue(started.fallbackPort)
                assertTrue(started.port != occupied.localPort)
                assertEquals(200, request("${baseUrl(started.url)}/", "GET", null, null).status)
            } finally {
                server.close()
            }
        }
    }

    @Test
    fun failsClearlyWithoutLanAddress() {
        val server = ScanConfigServer(
            preferredPort = 0,
            handler = FakeHandler(defaultState),
            lanAddressProvider = { null },
        )
        assertEquals(ScanConfigServer.StartResult.Failed("no_lan_address"), server.start())
    }

    @Test
    fun acceptsVideoUploadsByFileHeader() {
        val handler = FakeHandler(defaultState)
        val server = newServer(handler)
        val started = server.start() as ScanConfigServer.StartResult.Started
        try {
            val mp4 = "0000ftypisom".toByteArray()
            val response = request(
                "${baseUrl(started.url)}/api/video?name=bg.mp4",
                "POST",
                mp4,
                keyOf(started.url),
            )
            assertEquals(200, response.status)
            assertEquals("mp4", handler.savedBackgroundExtension)
            assertEquals(LyricsBackgroundKind.Video, handler.savedBackgroundKind)

            val webm = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 0, 0, 0, 0)
            val webmResponse = request(
                "${baseUrl(started.url)}/api/video?name=bg.webm",
                "POST",
                webm,
                keyOf(started.url),
            )
            assertEquals(200, webmResponse.status)
            assertEquals("webm", handler.savedBackgroundExtension)
        } finally {
            server.close()
        }
    }

    @Test
    fun rejectsUnknownVideoHeaderAndBackgroundPolicy() {
        val handler = FakeHandler(defaultState)
        val server = newServer(handler)
        val started = server.start() as ScanConfigServer.StartResult.Started
        try {
            val invalidVideo = request(
                "${baseUrl(started.url)}/api/video",
                "POST",
                ByteArray(16),
                keyOf(started.url),
            )
            assertEquals(415, invalidVideo.status)
            assertTrue(invalidVideo.body.contains("unsupported_background"))

            val invalidPolicy = request(
                "${baseUrl(started.url)}/api/settings",
                "POST",
                """{"backgroundPolicy":"Vinyl"}""".toByteArray(),
                keyOf(started.url),
                contentType = "application/json",
            )
            assertEquals(400, invalidPolicy.status)
            assertTrue(handler.updates.isEmpty())
        } finally {
            server.close()
        }
    }

    private fun newServer(handler: ScanConfigHandler = FakeHandler(defaultState)): ScanConfigServer =
        ScanConfigServer(
            preferredPort = 0,
            handler = handler,
            lanAddressProvider = { "127.0.0.1" },
        )

    private fun request(
        url: String,
        method: String,
        body: ByteArray?,
        key: String?,
        contentType: String = "application/octet-stream",
    ): HttpResponse {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 3000
        connection.readTimeout = 3000
        if (key != null) connection.setRequestProperty("X-Config-Key", key)
        if (body != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", contentType)
            connection.setFixedLengthStreamingMode(body.size)
            connection.outputStream.use { it.write(body) }
        }
        return try {
            val status = connection.responseCode
            val stream = if (status >= 400) connection.errorStream else connection.inputStream
            HttpResponse(status, stream?.use { it.readBytes().decodeToString() }.orEmpty())
        } finally {
            connection.disconnect()
        }
    }

    private fun keyOf(url: String): String = url.substringAfter('#', "")

    private fun baseUrl(url: String): String = url.substringBefore('#').trimEnd('/')

    private class FakeHandler(initial: ScanConfigState) : ScanConfigHandler {
        private val current = initial
        val updates = mutableListOf<ScanConfigUpdate>()
        var savedFontName: String? = null
        var savedFontBytes: ByteArray? = null
        var savedBackgroundExtension: String? = null
        var clearRecentListeningCalls = 0
        var nextResult: ScanConfigResult = ScanConfigResult.Ok

        override fun state(): ScanConfigState = current

        override fun update(update: ScanConfigUpdate): ScanConfigResult {
            updates += update
            return nextResult
        }

        override fun saveFont(fileName: String, bytes: ByteArray): ScanConfigResult {
            savedFontName = fileName
            savedFontBytes = bytes
            return nextResult
        }

        override fun saveBackground(
            bytes: ByteArray,
            extension: String,
            kind: LyricsBackgroundKind,
        ): ScanConfigResult {
            savedBackgroundExtension = extension
            savedBackgroundKind = kind
            return nextResult
        }

        override fun clearRecentListening(): ScanConfigResult {
            clearRecentListeningCalls += 1
            return nextResult
        }

        var savedBackgroundKind: LyricsBackgroundKind? = null
    }
}
