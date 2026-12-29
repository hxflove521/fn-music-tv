package com.fnmusic.tv.core.data.preferences

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class RecentlyPlayedStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before fun setUp() {
        context.getSharedPreferences("recently_played", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun track(id: String, title: String = id) = RecentlyPlayedTrack(id, title, "artist-$id", "cover-$id")

    @Test fun `records newest first and moves replayed track to front`() {
        val store = RecentlyPlayedStore(context)
        store.bindNamespace("server:a")
        store.record("server:a", track("a"))
        store.record("server:a", track("b"))
        store.record("server:a", track("c"))
        store.record("server:a", track("b", "b-again"))

        assertEquals(
            listOf("b", "c", "a"),
            store.state.value.items.map { it.mediaId },
        )
        assertEquals("b-again", store.state.value.items.first().title)
    }

    @Test fun `keeps history within limit`() {
        val store = RecentlyPlayedStore(context)
        store.bindNamespace("server:a")
        repeat(RecentlyPlayedStore.MAX_RECENTLY_PLAYED + 5) { index ->
            store.record("server:a", track("track-$index"))
        }
        val items = store.state.value.items
        assertEquals(RecentlyPlayedStore.MAX_RECENTLY_PLAYED, items.size)
        assertEquals("track-${RecentlyPlayedStore.MAX_RECENTLY_PLAYED + 4}", items.first().mediaId)
    }

    @Test fun `isolates history by namespace and survives restart`() {
        val store = RecentlyPlayedStore(context)
        store.bindNamespace("server:a")
        store.record("server:a", track("a"))
        store.bindNamespace("server:b")
        assertEquals(emptyList<RecentlyPlayedTrack>(), store.state.value.items)
        store.record("server:b", track("b"))

        val restarted = RecentlyPlayedStore(context)
        restarted.bindNamespace("server:a")
        assertEquals(listOf("a"), restarted.state.value.items.map { it.mediaId })
        restarted.bindNamespace("server:b")
        assertEquals(listOf("b"), restarted.state.value.items.map { it.mediaId })
        assertNotEquals(restarted.state.value.items.map { it.mediaId }, listOf("a"))
    }

    @Test fun `ignores blank media id`() {
        val store = RecentlyPlayedStore(context)
        store.bindNamespace("server:a")
        store.record("server:a", track("   "))
        assertEquals(emptyList<RecentlyPlayedTrack>(), store.state.value.items)
    }
}
