package com.fnmusic.tv.core.data.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HlsPlaylistTest {
    @Test fun `incomplete media playlist is not ready`() {
        val info = parseHlsPlaylist(
            """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXTINF:10.0,
            segment0.ts
            """.trimIndent(),
            "http://nas.local/music/api/v1/track/hls/t/preset.m3u8",
        )

        assertTrue(info.hasSegments)
        assertFalse(info.isComplete)
        assertNull(info.variantUrl)
    }

    @Test fun `ended media playlist is ready`() {
        val info = parseHlsPlaylist(
            """
            #EXTM3U
            #EXTINF:10.0,
            segment0.ts
            #EXT-X-ENDLIST
            """.trimIndent(),
            "http://nas.local/music/api/v1/track/hls/t/preset.m3u8",
        )

        assertTrue(info.hasSegments)
        assertTrue(info.isComplete)
    }

    @Test fun `master playlist resolves variant relative to its own location`() {
        val info = parseHlsPlaylist(
            """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=128000
            variant/stream.m3u8
            """.trimIndent(),
            "http://nas.local/music/api/v1/track/hls/t/master.m3u8",
        )

        assertFalse(info.isComplete)
        assertEquals("http://nas.local/music/api/v1/track/hls/t/variant/stream.m3u8", info.variantUrl)
    }

    @Test fun `non playlist response is not ready`() {
        val info = parseHlsPlaylist("""{"code":100005,"msg":"not found"}""", "http://nas.local/x")

        assertFalse(info.hasSegments)
        assertFalse(info.isComplete)
        assertNull(info.variantUrl)
    }
}
