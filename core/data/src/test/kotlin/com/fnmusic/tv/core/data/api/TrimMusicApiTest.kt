package com.fnmusic.tv.core.data.api

import com.fnmusic.tv.core.data.server.NormalizedServer
import com.fnmusic.tv.core.data.server.ConnectionAccess
import com.fnmusic.tv.core.data.server.FnConnectCredentials
import com.fnmusic.tv.core.data.server.FnConnectSigner
import com.fnmusic.tv.core.data.repository.withCurrentResourceRetry
import com.fnmusic.tv.core.model.AppError
import com.fnmusic.tv.core.model.AppException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TrimMusicApiTest {
    private lateinit var server: MockWebServer

    @Before fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After fun tearDown() {
        server.close()
    }

    @Test fun `password login hashes the utf8 password before sending`() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .body(
                    """{"code":0,"msg":"success","data":{"userToken":"token","user":{"guid":"user-1","name":"test"}}}""",
                )
                .build(),
        )

        val result = api().login("test", "plain-text-password", "device-1")

        assertEquals("token", result.userToken)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/music/api/v1/user/password-login", request.target)
        assertEquals(null, request.headers["Authorization"])
        val payload = ApiDecoder.json.decodeFromString<PasswordLoginRequest>(request.body?.utf8().orEmpty())
        assertEquals("test", payload.username)
        assertEquals("50df0896ecc8b3e44dad34d9578269d46becd5a4b6b76e274baabf15f14854ea", payload.password)
        assertEquals("device-1", payload.deviceId)
    }

    @Test fun `saved password hash is sent without hashing it again`() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .body(
                    """{"code":0,"msg":"success","data":{"userToken":"token","user":{"guid":"user-1","name":"test"}}}""",
                )
                .build(),
        )
        val encoded = "50df0896ecc8b3e44dad34d9578269d46becd5a4b6b76e274baabf15f14854ea"
        val hash = requireNotNull(PasswordHash.parse(encoded))

        api().login("test", hash, "device-1")

        val payload = ApiDecoder.json.decodeFromString<PasswordLoginRequest>(server.takeRequest().body?.utf8().orEmpty())
        assertEquals(encoded, payload.password)
        assertEquals(null, PasswordHash.parse(encoded.uppercase()))
        assertEquals(null, PasswordHash.parse("abc"))
    }

    @Test fun `logout revokes the server token with raw authorization`() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .body("""{"code":0,"msg":"success","data":null}""")
                .build(),
        )
        val origin = server.url("/")
        val api = TrimMusicApi(
            initialServer = NormalizedServer(origin, origin.resolve("music/api/v1/")!!, useHttps = false),
            client = TrimMusicApi.client(),
            token = { "raw-user-token" },
        )

        api.logout()

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/music/api/v1/user/logout", request.target)
        assertEquals("raw-user-token", request.headers["Authorization"])
    }

    @Test fun `favorite endpoints use documented paths payload and paging`() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .body(
                    """{"code":0,"msg":"success","data":{"list":[{"guid":"track-1","title":"Song","isFavorite":true,"accessStatus":0}],"total":1}}""",
                )
                .build(),
        )
        server.enqueue(MockResponse.Builder().body("""{"code":0,"msg":"success","data":null}""").build())
        server.enqueue(MockResponse.Builder().body("""{"code":0,"msg":"success","data":null}""").build())
        val api = api()

        val favorites = api.favoriteTracks(page = 2)
        api.createFavorite("track-1")
        api.deleteFavorite("track-1")

        assertEquals(1, favorites.total)
        assertTrue(favorites.list.single().toDomain().isFavorite)
        val listRequest = server.takeRequest()
        assertEquals("GET", listRequest.method)
        assertEquals(
            "/music/api/v1/favorite-track/list?page=2&size=50&sort=favoriteAt%2Cdesc",
            listRequest.target,
        )
        val createRequest = server.takeRequest()
        assertEquals("POST", createRequest.method)
        assertEquals("/music/api/v1/favorite-track/create", createRequest.target)
        assertEquals(
            FavoriteTrackRequest("track-1"),
            ApiDecoder.json.decodeFromString<FavoriteTrackRequest>(createRequest.body?.utf8().orEmpty()),
        )
        val deleteRequest = server.takeRequest()
        assertEquals("POST", deleteRequest.method)
        assertEquals("/music/api/v1/favorite-track/delete", deleteRequest.target)
        assertEquals(
            FavoriteTrackRequest("track-1"),
            ApiDecoder.json.decodeFromString<FavoriteTrackRequest>(deleteRequest.body?.utf8().orEmpty()),
        )
    }

    @Test fun `relay and access code headers cover login and authenticated requests`() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .body(
                    """{"code":0,"msg":"success","data":{"userToken":"token","user":{"guid":"user-1","name":"test"}}}""",
                )
                .build(),
        )
        server.enqueue(
            MockResponse.Builder()
                .body("""{"code":0,"msg":"success","data":{"guid":"user-1","name":"test"}}""")
                .build(),
        )
        val origin = server.url("/")
        val api = TrimMusicApi(
            initialServer = NormalizedServer(origin, origin.resolve("music/api/v1/")!!, useHttps = false),
            client = TrimMusicApi.client(),
            token = { "raw-user-token" },
            access = ConnectionAccess(encodedAccessCode = "encoded-code", relayMode = true),
        )

        api.login("test", "password", "device-1")
        api.me()

        val login = server.takeRequest()
        assertEquals("mode=relay", login.headers["Cookie"])
        assertEquals("encoded-code", login.headers["x-access-code"])
        assertEquals("app", login.headers["x-access-source"])
        val me = server.takeRequest()
        assertEquals("raw-user-token", me.headers["Authorization"])
        assertEquals("music-token=raw-user-token; mode=relay", me.headers["Cookie"])
        assertEquals("encoded-code", me.headers["x-access-code"])
    }

    @Test fun `playlist tracks use bounded paging and raw authorization`() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .body(
                    """{"code":0,"msg":"success","data":{"list":[{"guid":"track-1","title":"Song","duration":90000,"isCue":false,"artists":[],"audioSpec":{}}],"total":51,"sort":"trackAddedAt,desc"}}""",
                )
                .build(),
        )
        val api = api()

        val page = api.playlistTracks("playlist-1", page = 2)

        assertEquals(51, page.total)
        assertEquals("track-1", page.list.single().guid)
        val request = server.takeRequest()
        assertEquals("raw-user-token", request.headers["Authorization"])
        assertEquals(
            "/music/api/v1/track/playlist-detail/list?playlistGUID=playlist-1&page=2&size=50&sort=trackAddedAt%2Cdesc",
            request.target,
        )
    }

    @Test fun `artist and album catalogs honor the television page size`() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .body("""{"code":0,"msg":"success","data":{"list":[],"total":24,"sort":"trackCount,desc"}}""")
                .build(),
        )
        server.enqueue(
            MockResponse.Builder()
                .body("""{"code":0,"msg":"success","data":{"list":[],"total":24,"sort":"newTrackAddedAt,desc"}}""")
                .build(),
        )
        val api = api()

        api.artists(page = 2, size = 12)
        api.albums(page = 2, size = 12)

        assertEquals(
            "/music/api/v1/artist/list?page=2&size=12&sort=trackCount%2Cdesc",
            server.takeRequest().target,
        )
        assertEquals(
            "/music/api/v1/album/list?page=2&size=12&sort=newTrackAddedAt%2Cdesc",
            server.takeRequest().target,
        )
    }

    @Test fun `track listing uses the server side newest added order`() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .body("""{"code":0,"msg":"success","data":{"list":[],"total":0,"sort":"createdAt,desc"}}""")
                .build(),
        )

        api().allTracks(page = 1)

        assertEquals(
            "/music/api/v1/track/list?page=1&size=50&sort=createdAt%2Cdesc",
            server.takeRequest().target,
        )
    }

    @Test fun `search endpoints encode the keyword and page window`() = runBlocking {
        repeat(3) {
            server.enqueue(
                MockResponse.Builder()
                    .body("""{"code":0,"msg":"success","data":{"list":[],"total":7}}""")
                    .build(),
            )
        }
        val api = api()

        val tracks = api.searchTracks("周杰伦")
        val artists = api.searchArtists("周杰伦", page = 2, size = 20)
        val playlists = api.searchPlaylists("夜曲")

        assertEquals(7, tracks.total)
        assertEquals(7, artists.total)
        assertEquals(7, playlists.total)
        assertEquals(
            "/music/api/v1/search/track?q=%E5%91%A8%E6%9D%B0%E4%BC%A6&page=1&size=50",
            server.takeRequest().target,
        )
        assertEquals(
            "/music/api/v1/search/artist?q=%E5%91%A8%E6%9D%B0%E4%BC%A6&page=2&size=20",
            server.takeRequest().target,
        )
        assertEquals(
            "/music/api/v1/search/playlist?q=%E5%A4%9C%E6%9B%B2&page=1&size=50",
            server.takeRequest().target,
        )
    }

    @Test fun `search decodes track artist and playlist payloads`() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .body(
                    """{"code":0,"msg":"success","data":{"total":1,"list":[{"guid":"track-1","title":"夜曲",
                    |"coverId":"cover-1","duration":269000,"artists":[{"guid":"artist-1","name":"周杰伦"}],
                    |"album":{"guid":"album-1","name":"十一月的萧邦"},"isFavorite":true}]}}""".trimMargin(),
                )
                .build(),
        )
        server.enqueue(
            MockResponse.Builder()
                .body("""{"code":0,"msg":"success","data":{"total":1,"list":[{"guid":"artist-1","name":"周杰伦","trackCount":120,"albumCount":14}]}}""")
                .build(),
        )
        server.enqueue(
            MockResponse.Builder()
                .body("""{"code":0,"msg":"success","data":{"total":1,"list":[{"guid":"playlist-1","name":"周杰伦精选","coverId":"cover-2","trackCount":30}]}}""")
                .build(),
        )
        val api = api()

        val track = api.searchTracks("周杰伦").list.single()
        val artist = api.searchArtists("周杰伦").list.single()
        val playlist = api.searchPlaylists("周杰伦").list.single()

        assertEquals("夜曲", track.title)
        assertEquals("周杰伦", track.artists.single().name)
        assertEquals("十一月的萧邦", track.album?.name)
        assertTrue(track.isFavorite)
        assertEquals(120, artist.trackCount)
        assertEquals(14, artist.albumCount)
        assertEquals("周杰伦精选", playlist.name)
    }

    @Test fun `roam start permits an empty successful result`() = runBlocking {        server.enqueue(
            MockResponse.Builder()
                .body("""{"code":0,"msg":"success","data":null}""")
                .build(),
        )

        assertEquals(null, api().roamStart("device-1"))

        val request = server.takeRequest()
        assertEquals("/music/api/v1/track/roam-start?deviceId=device-1", request.target)
        assertEquals("raw-user-token", request.headers["Authorization"])
    }

    @Test fun `http unauthorized is classified separately from network failure`() {
        server.enqueue(MockResponse.Builder().code(401).body("unauthorized").build())

        val error = assertThrows(AppException::class.java) { runBlocking { api().me() } }

        assertEquals(AppError.Unauthenticated, error.error)
        assertEquals("/music/api/v1/user/me", server.takeRequest().target)
    }

    @Test fun `http1 requests close their connection without transport retries`() = runBlocking {
        repeat(2) {
            server.enqueue(
                MockResponse.Builder()
                    .body(
                        """{"code":0,"msg":"success","data":{"serverGUID":"server-1","serverName":"NAS","serverVersion":"1","mediasrvVersion":"1"}}""",
                    )
                    .build(),
            )
        }
        val client = TrimMusicApi.client()
        val api = api(client)

        api.systemConfig()
        api.systemConfig()

        val first = server.takeRequest()
        val second = server.takeRequest()
        assertEquals("close", first.headers["Connection"])
        assertEquals("close", second.headers["Connection"])
        assertNotEquals(first.connectionIndex, second.connectionIndex)
        assertEquals(2, server.requestCount)
        assertFalse(client.retryOnConnectionFailure)
    }

    @Test fun `cover json responses decode api envelopes without becoming transient failures`() {
        val cases = listOf(
            """{"code":120001,"msg":"invalid token","data":null}""" to AppError.Unauthenticated,
            """{"code":100005,"msg":"missing","data":null}""" to AppError.NotFound,
            """{"code":0,"msg":"success","data":null}""" to AppError.Empty,
            "not-json" to AppError.Unknown("invalid_json"),
            """{"code":0,"data":{"unexpected":true}}""" to AppError.Unknown("invalid_json"),
        )

        cases.forEachIndexed { index, (body, expected) ->
            server.enqueue(
                MockResponse.Builder()
                    .addHeader("Content-Type", "application/json")
                    .body(body)
                    .build(),
            )

            val error = assertThrows(AppException::class.java) {
                runBlocking { api().cover("cover-$index", 320) }
            }

            assertEquals(expected, error.error)
            assertFalse(error.isRetryableRequestFailure)
            assertEquals(index + 1, server.requestCount)
        }
    }

    @Test fun `http status classification distinguishes retryable and terminal requests`() {
        data class Case(val response: MockResponse, val error: AppError, val retryable: Boolean)
        val cases = listOf(
            Case(MockResponse.Builder().code(401).build(), AppError.Unauthenticated, false),
            Case(MockResponse.Builder().code(404).build(), AppError.NotFound, false),
            Case(
                MockResponse.Builder().code(302)
                    .addHeader("Location", "https://other-nas.example/music/api/v1/cover")
                    .build(),
                AppError.HttpsRequired,
                false,
            ),
            Case(
                MockResponse.Builder().code(302)
                    .addHeader("Location", "http://other-nas.example/music/api/v1/cover")
                    .build(),
                AppError.HttpRedirect,
                false,
            ),
            Case(MockResponse.Builder().code(408).build(), AppError.NetworkUnavailable, true),
            Case(MockResponse.Builder().code(429).build(), AppError.NetworkUnavailable, true),
            Case(MockResponse.Builder().code(500).build(), AppError.NetworkUnavailable, true),
            Case(MockResponse.Builder().code(400).build(), AppError.NetworkUnavailable, false),
        )

        cases.forEachIndexed { index, case ->
            server.enqueue(case.response)

            val error = assertThrows(AppException::class.java) {
                runBlocking { api().cover("cover-$index", 320) }
            }

            assertEquals(case.error, error.error)
            assertEquals(case.retryable, error.isRetryableRequestFailure)
            assertEquals(index + 1, server.requestCount)
        }
    }

    @Test fun `current resource retry succeeds within three transient requests`() = runBlocking {
        server.enqueue(MockResponse.Builder().code(408).build())
        server.enqueue(MockResponse.Builder().code(429).build())
        server.enqueue(
            MockResponse.Builder()
                .addHeader("Content-Type", "image/jpeg")
                .body("image")
                .build(),
        )

        val bytes = withCurrentResourceRetry(delaysMillis = listOf(0L, 0L)) {
            api().cover("cover", 320)
        }

        assertArrayEquals("image".toByteArray(), bytes)
        assertEquals(3, server.requestCount)
    }

    @Test fun `current resource retry stops after three server failures`() {
        repeat(3) { server.enqueue(MockResponse.Builder().code(503).build()) }
        server.enqueue(
            MockResponse.Builder()
                .addHeader("Content-Type", "image/jpeg")
                .body("must-not-run")
                .build(),
        )

        val error = assertThrows(AppException::class.java) {
            runBlocking {
                withCurrentResourceRetry(delaysMillis = listOf(0L, 0L)) {
                    api().cover("cover", 320)
                }
            }
        }

        assertEquals(AppError.NetworkUnavailable, error.error)
        assertTrue(error.isRetryableRequestFailure)
        assertEquals(3, server.requestCount)
    }

    @Test fun `current resource retry makes one request for terminal and invalid cover responses`() {
        val responses = listOf(
            MockResponse.Builder().code(401).build(),
            MockResponse.Builder().code(404).build(),
            MockResponse.Builder().code(302)
                .addHeader("Location", "https://other-nas.example/music/api/v1/cover")
                .build(),
            MockResponse.Builder().addHeader("Content-Type", "image/jpeg").build(),
            MockResponse.Builder()
                .addHeader("Content-Type", "application/json")
                .body("""{"code":120001,"data":null}""")
                .build(),
            MockResponse.Builder()
                .addHeader("Content-Type", "application/json")
                .body("""{"code":100005,"data":null}""")
                .build(),
            MockResponse.Builder()
                .addHeader("Content-Type", "application/json")
                .body("""{"code":0,"data":null}""")
                .build(),
            MockResponse.Builder().addHeader("Content-Type", "application/json").body("not-json").build(),
        )

        responses.forEachIndexed { index, response ->
            server.enqueue(response)

            assertThrows(AppException::class.java) {
                runBlocking {
                    withCurrentResourceRetry(delaysMillis = listOf(0L, 0L)) {
                        api().cover("cover-$index", 320)
                    }
                }
            }
            assertEquals(index + 1, server.requestCount)
        }
    }

    @Test fun `cancellation after response headers cancels the call during body decoding`() = runBlocking {
        val headersReceived = CountDownLatch(1)
        val bodyStarted = CountDownLatch(1)
        val callCanceled = CountDownLatch(1)
        val client = TrimMusicApi.client().newBuilder()
            .eventListener(
                object : EventListener() {
                    override fun responseHeadersEnd(call: Call, response: Response) {
                        headersReceived.countDown()
                    }

                    override fun responseBodyStart(call: Call) {
                        bodyStarted.countDown()
                    }

                    override fun canceled(call: Call) {
                        callCanceled.countDown()
                    }
                },
            )
            .build()
        server.enqueue(
            MockResponse.Builder()
                .addHeader("Content-Type", "image/jpeg")
                .body("x".repeat(64 * 1024))
                .throttleBody(1, 1, TimeUnit.SECONDS)
                .build(),
        )
        val request = async(Dispatchers.IO) {
            withCurrentResourceRetry(delaysMillis = listOf(0L, 0L)) {
                api(client).cover("slow-cover", 800)
            }
        }

        assertTrue(headersReceived.await(5, TimeUnit.SECONDS))
        assertTrue(bodyStarted.await(5, TimeUnit.SECONDS))
        request.cancelAndJoin()

        assertTrue(request.isCancelled)
        assertTrue(callCanceled.await(5, TimeUnit.SECONDS))
        assertEquals(1, server.requestCount)
    }

    @Test fun `same host https upgrade is followed and remembered for later requests`() = runBlocking {
        val heldCertificate = HeldCertificate.Builder().addSubjectAlternativeName("127.0.0.1").build()
        val serverCertificates = HandshakeCertificates.Builder().heldCertificate(heldCertificate).build()
        val clientCertificates = HandshakeCertificates.Builder()
            .addTrustedCertificate(heldCertificate.certificate)
            .build()
        val trustedClient = TrimMusicApi.client().newBuilder()
            .sslSocketFactory(clientCertificates.sslSocketFactory(), clientCertificates.trustManager)
            .build()
        val secureServer = MockWebServer()
        secureServer.useHttps(serverCertificates.sslSocketFactory())
        secureServer.start()
        val secureBase = "https://127.0.0.1:${secureServer.port}"
        try {
            server.enqueue(
                MockResponse.Builder()
                    .code(302)
                    .addHeader("Location", "$secureBase/music/api/v1/sys/config")
                    .build(),
            )
            secureServer.enqueue(
                MockResponse.Builder()
                    .body(
                        """{"code":0,"msg":"success","data":{"serverGUID":"server-1","serverName":"NAS","serverVersion":"1","mediasrvVersion":"1"}}""",
                    )
                    .build(),
            )
            secureServer.enqueue(
                MockResponse.Builder()
                    .body("""{"code":0,"msg":"success","data":{"guid":"user-1","name":"test"}}""")
                    .build(),
            )
            val api = TrimMusicApi(
                initialServer = NormalizedServer(
                    "http://127.0.0.1:${server.port}/".toHttpUrl(),
                    "http://127.0.0.1:${server.port}/music/api/v1/".toHttpUrl(),
                    useHttps = false,
                ),
                client = trustedClient,
                token = { "raw-user-token" },
            )

            api.systemConfig()
            assertEquals("$secureBase/music/api/v1/", api.apiBase())
            assertTrue(api.normalizedServer().useHttps)

            api.me()
            assertEquals("/music/api/v1/sys/config", secureServer.takeRequest().target)
            assertEquals("/music/api/v1/user/me", secureServer.takeRequest().target)
            assertEquals(1, server.requestCount)
        } finally {
            secureServer.close()
        }
    }

    @Test fun `self signed certificate is reported as an untrusted certificate`() {
        val heldCertificate = HeldCertificate.Builder().addSubjectAlternativeName("127.0.0.1").build()
        val serverCertificates = HandshakeCertificates.Builder().heldCertificate(heldCertificate).build()
        val secureServer = MockWebServer()
        secureServer.useHttps(serverCertificates.sslSocketFactory())
        secureServer.start()
        try {
            val origin = "https://127.0.0.1:${secureServer.port}/".toHttpUrl()
            val api = TrimMusicApi(
                initialServer = NormalizedServer(origin, origin.resolve("music/api/v1/")!!, useHttps = true),
                client = TrimMusicApi.client(),
                token = { null },
            )

            val error = assertThrows(AppException::class.java) {
                runBlocking { api.systemConfig() }
            }

            assertEquals(AppError.CertificateUntrusted("127.0.0.1"), error.error)
            assertFalse(error.isRetryableRequestFailure)
        } finally {
            secureServer.close()
        }
    }

    @Test fun `redirect chains beyond the hop limit fail with a redirect error`() {
        repeat(6) {
            server.enqueue(
                MockResponse.Builder()
                    .code(302)
                    .addHeader("Location", server.url("music/api/v1/sys/config"))
                    .build(),
            )
        }

        val error = assertThrows(AppException::class.java) {
            runBlocking { api().systemConfig() }
        }

        assertEquals(AppError.HttpRedirect, error.error)
        assertFalse(error.isRetryableRequestFailure)
        assertTrue(server.requestCount in 2..8)
    }

    @Test fun `transcode posts guid and mp3 output and resolves relative hls url`() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .body("""{"code":0,"data":{"status":"success","url":"/music/api/v1/track/hls/t/preset.m3u8"}}""")
                .build(),
        )
        val api = api()

        val result = api.transcode("track-1", bitrate = 192)

        assertEquals("success", result.status)
        assertEquals("/music/api/v1/track/hls/t/preset.m3u8", result.url)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/music/api/v1/track/transcode", request.target)
        val rawBody = request.body?.utf8().orEmpty()
        // codec/channel 带默认值，默认 Json 会省略它们，服务端拿到空 output 会报 100001。
        assertTrue(rawBody, rawBody.contains("\"codec\":\"mp3\""))
        assertTrue(rawBody, rawBody.contains("\"channel\":2"))
        assertTrue(
            request.headers["authx"].orEmpty(),
            request.headers["authx"].orEmpty().matches(Regex("nonce=\\d{6}&timestamp=\\d+&sign=[0-9a-f]{32}")),
        )
        val payload = ApiDecoder.json.decodeFromString<TranscodeRequestDto>(rawBody)
        assertEquals("track-1", payload.guid)
        assertEquals("mp3", payload.output.codec)
        assertEquals(2, payload.output.channel)
        assertEquals(192, payload.output.bitrate)
        assertEquals(
            server.url("/music/api/v1/track/hls/t/preset.m3u8").toString(),
            api.transcodeStreamUrl(requireNotNull(result.url)),
        )
    }

    @Test fun `derived hls playlist url matches the transcode response path`() {
        val api = api()

        assertEquals(
            api.transcodeStreamUrl("/music/api/v1/track/hls/guid-1/preset.m3u8"),
            api.hlsPlaylistUrl("guid-1"),
        )
    }

    @Test fun `transcode quit posts track guid`() = runBlocking {
        server.enqueue(MockResponse.Builder().body("""{"code":0,"data":null}""").build())

        api().transcodeQuit("track-1")

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/music/api/v1/track/transcode/quit", request.target)
        assertEquals("track-1", ApiDecoder.json.decodeFromString<TranscodeQuitRequestDto>(request.body?.utf8().orEmpty()).guid)
    }

    @Test fun `transcode stream url respects reverse proxy prefix`() = runBlocking {
        val origin = server.url("/")
        val prefixed = TrimMusicApi(
            initialServer = NormalizedServer(origin, origin.resolve("proxy/music/api/v1/")!!, useHttps = false),
            client = TrimMusicApi.client(),
            token = { "raw-user-token" },
            signAuthx = ::testAuthx,
        )

        assertEquals(
            server.url("/proxy/music/api/v1/track/hls/t/preset.m3u8").toString(),
            prefixed.transcodeStreamUrl("/music/api/v1/track/hls/t/preset.m3u8"),
        )
    }

    @Test fun `hls playlist request carries auth headers`() = runBlocking {
        val body = "#EXTM3U\n#EXTINF:10.0,\nsegment0.ts\n#EXT-X-ENDLIST\n"
        server.enqueue(MockResponse.Builder().body(body).build())
        val url = server.url("/music/api/v1/track/hls/t/preset.m3u8").toString()

        assertEquals(body, api().hlsPlaylist(url))

        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("raw-user-token", request.headers["Authorization"])
        assertTrue(request.headers["authx"].orEmpty().startsWith("nonce="))
    }

    private fun testAuthx(path: String, payload: String): String? = FnConnectSigner(
        credentials = object : FnConnectCredentials {
            override val isConfigured = true
            override fun authxPrefix(): ByteArray = "test-prefix".toByteArray()
            override fun apiKey(): ByteArray = "test-key".toByteArray()
        },
        nonceProvider = { "123456" },
        timestampProvider = { "1700000000000" },
    ).authx(path, payload)

    private fun api(client: OkHttpClient = TrimMusicApi.client()): TrimMusicApi {
        val origin = server.url("/")
        return TrimMusicApi(
            initialServer = NormalizedServer(origin, origin.resolve("music/api/v1/")!!, useHttps = false),
            client = client,
            token = { "raw-user-token" },
            signAuthx = ::testAuthx,
        )
    }
}
