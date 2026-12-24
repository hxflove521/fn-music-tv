package com.fnmusic.tv.ui

import com.fnmusic.tv.core.model.preferences.HomeEntry
import com.fnmusic.tv.core.model.preferences.HomeSection
import com.fnmusic.tv.core.model.preferences.HomeVisibility
import com.fnmusic.tv.core.model.preferences.homeEntriesFromStored
import com.fnmusic.tv.core.model.preferences.homeSectionsFromStored
import com.fnmusic.tv.core.model.preferences.withDefaultsAppended
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeFocusOrderTest {
    @Test
    fun `all visible and populated sections keep configured order`() {
        assertEquals(
            listOf(
                HomeSection.RecentPlayed,
                HomeSection.RecentAddedTracks,
                HomeSection.RecentAddedAlbums,
                HomeSection.MyPlaylists,
            ),
            homeFocusableSections(
                visibility = HomeVisibility(),
                hasRecentPlayed = true,
                hasRecentTracks = true,
                hasRecentAlbums = true,
                hasMyPlaylists = true,
            ),
        )
    }

    @Test
    fun `custom section order is preserved`() {
        val visibility = HomeVisibility(
            sections = listOf(
                HomeSection.MyPlaylists,
                HomeSection.RecentAddedAlbums,
                HomeSection.RecentAddedTracks,
                HomeSection.RecentPlayed,
            ),
        )
        assertEquals(
            listOf(HomeSection.MyPlaylists, HomeSection.RecentAddedAlbums),
            homeFocusableSections(
                visibility = visibility,
                hasRecentPlayed = false,
                hasRecentTracks = false,
                hasRecentAlbums = true,
                hasMyPlaylists = true,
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
                    sections = listOf(HomeSection.RecentPlayed, HomeSection.RecentAddedAlbums),
                ),
                hasRecentPlayed = false,
                hasRecentTracks = true,
                hasRecentAlbums = true,
            ),
        )
    }

    @Test
    fun `stored order preserves hidden items`() {
        assertEquals(
            listOf(HomeEntry.Playlists, HomeEntry.Roam),
            homeEntriesFromStored("Playlists,Roam"),
        )
        assertEquals(
            listOf(HomeSection.MyPlaylists, HomeSection.RecentAddedAlbums),
            homeSectionsFromStored("MyPlaylists,RecentAddedAlbums"),
        )
    }

    @Test
    fun `legacy migration appends new items without changing existing order`() {
        assertEquals(
            listOf(
                HomeEntry.Playlists,
                HomeEntry.Roam,
                HomeEntry.Favorites,
                HomeEntry.RecentPlayed,
                HomeEntry.RecentListening,
            ),
            homeEntriesFromStored("Playlists,Roam,Favorites,RecentPlayed")
                .withDefaultsAppended(HomeEntry.entries),
        )
    }
}
