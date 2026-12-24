package com.fnmusic.tv.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class RecentTracksSectionTest {
    @Test
    fun `shows loading until the first page arrives`() {
        assertEquals(
            RecentTracksSection.Loading,
            recentTracksSection(initialLoadCompleted = false, count = 0),
        )
    }

    @Test
    fun `shows empty state when the first page has no tracks`() {
        assertEquals(
            RecentTracksSection.Empty,
            recentTracksSection(initialLoadCompleted = true, count = 0),
        )
    }

    @Test
    fun `shows content as soon as tracks exist`() {
        assertEquals(
            RecentTracksSection.Content,
            recentTracksSection(initialLoadCompleted = false, count = 3),
        )
        assertEquals(
            RecentTracksSection.Content,
            recentTracksSection(initialLoadCompleted = true, count = 3),
        )
    }
}
