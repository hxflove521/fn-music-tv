package com.fnmusic.tv.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AudioFormatLabelTest {
    @Test fun `cue tracks append dot cue to their format`() {
        assertEquals("FLAC.CUE", track(isCue = true, "FLAC").audioFormatLabel())
        assertEquals("AAC.CUE", track(isCue = true, "AAC").audioFormatLabel())
    }

    @Test fun `plain tracks keep their format`() {
        assertEquals("FLAC", track(audioFormat = "FLAC").audioFormatLabel())
        assertEquals("MP3", track(audioFormat = " mp3 ").audioFormatLabel())
    }

    @Test fun `missing format stays missing`() {
        assertNull(track(audioFormat = null).audioFormatLabel())
        assertNull(track(isCue = true, audioFormat = "  ").audioFormatLabel())
    }

    private fun track(isCue: Boolean = false, audioFormat: String? = null) = Track(
        guid = TrackGuid("guid"),
        title = "title",
        artistName = null,
        albumName = null,
        coverId = null,
        durationMs = null,
        isCue = isCue,
        audioFormat = audioFormat,
    )
}
