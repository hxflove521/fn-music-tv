package com.fnmusic.tv.core.data.repository

import com.fnmusic.tv.core.model.Track
import com.fnmusic.tv.core.model.TrackGuid
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscodePolicyTest {
    @Test fun `cue tracks always require transcode`() {
        assertTrue(track(isCue = true, audioFormat = "FLAC").needsTranscode())
    }

    @Test fun `native mp3 and flac play directly`() {
        assertFalse(track(audioFormat = "MP3").needsTranscode())
        assertFalse(track(audioFormat = "FLAC").needsTranscode())
        assertFalse(track(audioFormat = " flac ").needsTranscode())
    }

    @Test fun `unsupported audio formats require transcode`() {
        assertTrue(track(audioFormat = "APE").needsTranscode())
        assertTrue(track(audioFormat = "M4A").needsTranscode())
        assertTrue(track(audioFormat = "DSD").needsTranscode())
        assertTrue(track(audioFormat = "WAV").needsTranscode())
    }

    @Test fun `unknown format keeps direct playback`() {
        assertFalse(track(audioFormat = null).needsTranscode())
        assertFalse(track(audioFormat = "").needsTranscode())
    }

    private fun track(isCue: Boolean = false, audioFormat: String? = null) = Track(
        guid = TrackGuid("track-1"),
        title = "Song",
        artistName = null,
        albumName = null,
        coverId = null,
        durationMs = 1000L,
        isCue = isCue,
        audioFormat = audioFormat,
    )
}
