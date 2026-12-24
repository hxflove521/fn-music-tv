package com.fnmusic.tv.ui

import com.fnmusic.tv.core.model.preferences.HomeSection
import com.fnmusic.tv.core.model.preferences.HomeVisibility
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeFocusOrderTest {
    @Test
    fun `all visible and populated sections keep page order`() {
        assertEquals(
            listOf(
                HomeSection.RecentPlayed,
                HomeSection.RecentAddedTracks,
                HomeSection.RecentAddedAlbums,
            ),
            homeFocusableSections(
                visibility = HomeVisibility(),
                hasRecentPlayed = true,
                hasRecentTracks = true,
                hasRecentAlbums = true,
            ),
        )
    }

    @Test
    fun `empty first section is skipped so focus can still move down`() {
        assertEquals(
            listOf(HomeSection.RecentAddedTracks, HomeSection.RecentAddedAlbums),
            homeFocusableSections(
                visibility = HomeVisibility(),
                hasRecentPlayed = false,
                hasRecentTracks = true,
                hasRecentAlbums = true,
            ),
        )
    }

    @Test
    fun `hidden section without content is removed from the focus chain`() {
        assertEquals(
            listOf(HomeSection.RecentAddedAlbums),
            homeFocusableSections(
                visibility = HomeVisibility(
                    sections = setOf(HomeSection.RecentPlayed, HomeSection.RecentAddedAlbums),
                ),
                hasRecentPlayed = false,
                hasRecentTracks = true,
                hasRecentAlbums = true,
            ),
        )
    }
}
