package com.fnmusic.tv.core.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
import androidx.media3.datasource.TransferListener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class TranscodeAwareDataSourceTest {
    private val playlistUri = Uri.parse("https://nas.local/music/api/v1/track/hls/guid-1/preset.m3u8")
    private val segmentUri = Uri.parse("https://nas.local/music/api/v1/track/hls/guid-1/00000.m4s")
    private val playlist = "#EXTM3U\n#EXT-X-ENDLIST\n"

    @Test
    fun `extracts guid from playlist and segment urls`() {
        assertEquals("guid-1", hlsTranscodeGuid(playlistUri))
        assertEquals("guid-1", hlsTranscodeGuid(segmentUri))
        assertEquals(null, hlsTranscodeGuid(Uri.parse("https://nas.local/music/api/v1/track/stream?guid=x")))
        assertTrue(isHlsPlaylistUri(playlistUri))
        assertFalse(isHlsPlaylistUri(segmentUri))
    }

    @Test
    fun `gone hls segment is renewed and reopened`() {
        val delegate = FakeDataSource(mutableListOf(Reply.Status(410), Reply.Body("segment-bytes")))
        var renewals = 0
        val source = TranscodeAwareDataSource(delegate, TranscodeSessionRenewer { renewals++; true })

        assertEquals("segment-bytes".length.toLong(), source.open(DataSpec(segmentUri)))
        assertEquals("segment-bytes", source.readAll())
        assertEquals(1, renewals)
        assertEquals(2, delegate.openCount)
    }

    @Test
    fun `resource not found playlist body is renewed before hls parsing`() {
        val delegate = FakeDataSource(
            mutableListOf(Reply.Body("{\"code\":100005,\"msg\":\"resource not found\"}"), Reply.Body(playlist)),
        )
        var renewedGuid: String? = null
        val source = TranscodeAwareDataSource(delegate, TranscodeSessionRenewer { renewedGuid = it; true })

        assertEquals(playlist.length.toLong(), source.open(DataSpec(playlistUri)))
        assertEquals(playlist, source.readAll())
        assertEquals("guid-1", renewedGuid)
        assertEquals(2, delegate.openCount)
    }

    @Test
    fun `resource not found segment body is renewed before audio parsing`() {
        val delegate = FakeDataSource(
            mutableListOf(Reply.Body("{\"code\":100005,\"msg\":\"resource not found\"}"), Reply.Body("audio-fragment")),
        )
        var renewedGuid: String? = null
        val source = TranscodeAwareDataSource(delegate, TranscodeSessionRenewer { renewedGuid = it; true })

        assertEquals("audio-fragment".length.toLong(), source.open(DataSpec(segmentUri)))
        assertEquals("audio-fragment", source.readAll())
        assertEquals("guid-1", renewedGuid)
        assertEquals(2, delegate.openCount)
    }

    @Test
    fun `valid playlist is passed through without renewal`() {
        val delegate = FakeDataSource(mutableListOf(Reply.Body(playlist)))
        val source = TranscodeAwareDataSource(delegate, TranscodeSessionRenewer { fail("unexpected renewal"); false })

        assertEquals(playlist, source.open(DataSpec(playlistUri)).let { source.readAll() })
        assertEquals(1, delegate.openCount)
    }

    @Test
    fun `non hls gone response is not swallowed`() {
        val delegate = FakeDataSource(mutableListOf(Reply.Status(410)))
        val source = TranscodeAwareDataSource(delegate, TranscodeSessionRenewer { fail("unexpected renewal"); false })
        val direct = Uri.parse("https://nas.local/music/api/v1/track/stream?guid=guid-1")

        runCatching { source.open(DataSpec(direct)) }
            .onSuccess { fail("expected 410") }
            .onFailure { assertTrue(it is InvalidResponseCodeException) }
        assertEquals(1, delegate.openCount)
    }

    private sealed interface Reply {
        data class Body(val text: String) : Reply
        data class Status(val code: Int) : Reply
    }

    private class FakeDataSource(private val replies: MutableList<Reply>) : DataSource {
        var openCount = 0
        private var body = ByteArray(0)
        private var position = 0
        private var uri: Uri? = null

        override fun addTransferListener(transferListener: TransferListener) = Unit

        override fun open(dataSpec: DataSpec): Long {
            openCount++
            uri = dataSpec.uri
            when (val reply = replies.removeAt(0)) {
                is Reply.Status -> throw InvalidResponseCodeException(
                    reply.code, "gone", null, emptyMap(), dataSpec, ByteArray(0),
                )
                is Reply.Body -> {
                    body = reply.text.toByteArray()
                    position = 0
                    return body.size.toLong()
                }
            }
        }

        override fun read(buffer: ByteArray, offset: Int, readLength: Int): Int {
            if (position >= body.size) return C.RESULT_END_OF_INPUT
            val count = readLength.coerceAtMost(body.size - position)
            System.arraycopy(body, position, buffer, offset, count)
            position += count
            return count
        }

        override fun getUri(): Uri? = uri

        override fun getResponseHeaders(): Map<String, List<String>> = emptyMap()

        override fun close() = Unit
    }

    private fun DataSource.readAll(): String {
        val out = StringBuilder()
        val buffer = ByteArray(64)
        while (true) {
            val count = read(buffer, 0, buffer.size)
            if (count == C.RESULT_END_OF_INPUT) break
            out.append(String(buffer, 0, count))
        }
        return out.toString()
    }
}
