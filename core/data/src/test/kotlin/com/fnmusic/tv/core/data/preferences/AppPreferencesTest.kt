package com.fnmusic.tv.core.data.preferences

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fnmusic.tv.core.data.local.AppDatabase
import com.fnmusic.tv.core.data.local.LocalStore
import com.fnmusic.tv.core.model.PlayerStyle
import com.fnmusic.tv.core.model.preferences.AudioSpectrumBarWidth
import com.fnmusic.tv.core.model.preferences.AppThemeMode
import com.fnmusic.tv.core.model.preferences.AudioSpectrumColorMode
import com.fnmusic.tv.core.model.preferences.AudioSpectrumStyle
import com.fnmusic.tv.core.model.preferences.EQUALIZER_GAIN_MAX
import com.fnmusic.tv.core.model.preferences.EqualizerPreset
import com.fnmusic.tv.core.model.preferences.CacheBudget
import com.fnmusic.tv.core.model.preferences.equalizerGains
import com.fnmusic.tv.core.model.preferences.HomeEntry
import com.fnmusic.tv.core.model.preferences.HomeSection
import com.fnmusic.tv.core.model.preferences.LyricsBackgroundKind
import com.fnmusic.tv.core.model.preferences.LyricsBackgroundPolicy
import com.fnmusic.tv.core.model.preferences.LyricsFontFamily
import com.fnmusic.tv.core.model.preferences.LyricsFontSize
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AppPreferencesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var localStore: LocalStore

    @Before fun setUp() {
        context.deleteDatabase(AppDatabase.NAME)
        context.getSharedPreferences("app_preferences", Context.MODE_PRIVATE).edit().clear().commit()
        localStore = LocalStore(context)
    }

    @After fun tearDown() {
        localStore.database.close()
        context.deleteDatabase(AppDatabase.NAME)
    }

    @Test fun `binding an existing account syncs service facing preferences`() = runBlocking {
        localStore.saveSettings("server:user", PlayerStyle.Cover.name, CacheBudget.Small.name)
        val shared = context.getSharedPreferences("app_preferences", Context.MODE_PRIVATE)
        shared.edit()
            .putString("player_style", PlayerStyle.Poster.name)
            .putString("cache_budget", CacheBudget.Large.name)
            .commit()

        val preferences = AppPreferences(context, localStore)
        preferences.bindNamespace("server:user")

        assertEquals(PlayerStyle.Cover, preferences.state.value.playerStyle)
        assertEquals(CacheBudget.Small, preferences.state.value.cacheBudget)
        assertEquals(PlayerStyle.Cover.name, shared.getString("player_style", null))
        assertEquals(CacheBudget.Small.name, shared.getString("cache_budget", null))
    }

    @Test fun `online lyric matching defaults on and restores the account setting`() = runBlocking {
        assertTrue(AppPreferences(context, localStore).state.value.onlineLyricsMatchingEnabled)
        localStore.saveSettings(
            namespace = "server:user",
            style = PlayerStyle.Poster.name,
            budget = CacheBudget.Default.name,
            onlineLyricsMatchingEnabled = false,
        )

        val preferences = AppPreferences(context, localStore)
        preferences.bindNamespace("server:user")

        assertFalse(preferences.state.value.onlineLyricsMatchingEnabled)
        assertFalse(
            context.getSharedPreferences("app_preferences", Context.MODE_PRIVATE)
                .getBoolean("online_lyrics_matching", true),
        )
    }

    @Test fun `removed player styles degrade to cover without failing the read`() = runBlocking {
        val shared = context.getSharedPreferences("app_preferences", Context.MODE_PRIVATE)
        shared.edit()
            .putString("player_style", "Vinyl")
            .putString("lyrics_font_size", "Huge")
            .putString("lyrics_font_family", "Unknown")
            .commit()

        val preferences = AppPreferences(context, localStore)
        preferences.bindNamespace("server:user")

        assertEquals(PlayerStyle.Cover, preferences.state.value.playerStyle)
        assertEquals(LyricsFontSize.Medium, preferences.state.value.lyricsFontSize)
        assertEquals(LyricsFontFamily.System, preferences.state.value.lyricsFontFamily)
        assertEquals(PlayerStyle.Cover.name, shared.getString("player_style", null))
    }

    @Test fun `lyrics appearance preferences survive account binding and restarts`() = runBlocking {
        val preferences = AppPreferences(context, localStore)
        preferences.bindNamespace("server:user")
        preferences.setLyricsFontSize(LyricsFontSize.Large)
        preferences.setLyricsFontFamily(LyricsFontFamily.Serif)
        preferences.setLyricsBackground("content://media/picked/42", LyricsBackgroundKind.Image)

        val restarted = AppPreferences(context, localStore)
        restarted.bindNamespace("server:user")

        assertEquals(LyricsFontSize.Large, restarted.state.value.lyricsFontSize)
        assertEquals(LyricsFontFamily.Serif, restarted.state.value.lyricsFontFamily)
        assertEquals("content://media/picked/42", restarted.state.value.lyricsBackgroundUri)
        assertEquals(null, restarted.state.value.lyricsBackgroundUrl)
        assertEquals(LyricsBackgroundKind.Image, restarted.state.value.lyricsBackgroundKind)

        restarted.setLyricsBackground(null, LyricsBackgroundKind.Image)
        assertEquals(null, restarted.state.value.lyricsBackgroundUri)
        assertEquals(null, restarted.state.value.lyricsBackgroundUrl)
    }

    @Test fun `unified background persists kind policy and migrates legacy video keys`() = runBlocking {
        val preferences = AppPreferences(context, localStore)
        preferences.bindNamespace("server:user")

        preferences.setLyricsBackground("content://media/picked/42", LyricsBackgroundKind.Image)
        preferences.setLyricsBackground("https://example.com/bg.mp4", LyricsBackgroundKind.Video)
        assertEquals(null, preferences.state.value.lyricsBackgroundUri)
        assertEquals("https://example.com/bg.mp4", preferences.state.value.lyricsBackgroundUrl)
        assertEquals(LyricsBackgroundKind.Video, preferences.state.value.lyricsBackgroundKind)

        preferences.setLyricsBackgroundPolicy(LyricsBackgroundPolicy.Random)

        val restarted = AppPreferences(context, localStore)
        restarted.bindNamespace("server:user")
        assertEquals("https://example.com/bg.mp4", restarted.state.value.lyricsBackgroundUrl)
        assertEquals(LyricsBackgroundKind.Video, restarted.state.value.lyricsBackgroundKind)
        assertEquals(LyricsBackgroundPolicy.Random, restarted.state.value.lyricsBackgroundPolicy)

        // 旧版本把视频背景单独存到 lyrics_video_*，升级后应迁移到统一字段而不是丢失。
        val shared = context.getSharedPreferences("app_preferences", Context.MODE_PRIVATE)
        shared.edit()
            .remove("lyrics_background_uri")
            .remove("lyrics_background_url")
            .remove("lyrics_background_kind")
            .putString("lyrics_video_uri", "content://media/picked/legacy-video")
            .putString("lyrics_video_url", "https://example.com/legacy.mp4")
            .commit()

        val migrated = AppPreferences(context, localStore)
        migrated.bindNamespace("server:user")
        assertEquals("content://media/picked/legacy-video", migrated.state.value.lyricsBackgroundUri)
        assertEquals(LyricsBackgroundKind.Video, migrated.state.value.lyricsBackgroundKind)
        assertEquals(null, shared.getString("lyrics_video_uri", null))
        assertEquals(null, shared.getString("lyrics_video_url", null))
    }

    @Test fun `home visibility persists across account binding and never hides every section`() = runBlocking {
        val preferences = AppPreferences(context, localStore)
        preferences.bindNamespace("server:user")
        assertTrue(
            preferences.setHomeVisibility(
                entries = listOf(HomeEntry.Playlists, HomeEntry.Roam),
                sections = listOf(HomeSection.MyPlaylists, HomeSection.RecentAddedAlbums),
            ),
        )

        val restarted = AppPreferences(context, localStore)
        restarted.bindNamespace("server:user")

        assertEquals(
            listOf(HomeEntry.Playlists, HomeEntry.Roam),
            restarted.state.value.homeVisibility.entries,
        )
        assertEquals(
            listOf(HomeSection.MyPlaylists, HomeSection.RecentAddedAlbums),
            restarted.state.value.homeVisibility.sections,
        )

        assertFalse(restarted.setHomeVisibility(emptyList(), emptyList()))
        assertEquals(
            listOf(HomeSection.MyPlaylists, HomeSection.RecentAddedAlbums),
            restarted.state.value.homeVisibility.sections,
        )
    }

    @Test fun `spectrum style defaults on and falls back on unknown stored value`() = runBlocking {
        val preferences = AppPreferences(context, localStore)
        preferences.bindNamespace("server:user")
        assertEquals(AudioSpectrumStyle.Bars, preferences.state.value.spectrumStyle)

        preferences.setSpectrumStyle(AudioSpectrumStyle.Radial)
        assertEquals(AudioSpectrumStyle.Radial, AppPreferences(context, localStore).state.value.spectrumStyle)

        context.getSharedPreferences("app_preferences", Context.MODE_PRIVATE)
            .edit().putString("audio_spectrum_style", "Removed").commit()
        assertEquals(AudioSpectrumStyle.Bars, AppPreferences(context, localStore).state.value.spectrumStyle)
    }

    @Test fun `spectrum color mode and opacity persist and clamp invalid values`() = runBlocking {
        val preferences = AppPreferences(context, localStore)
        assertEquals(AudioSpectrumColorMode.Dynamic, preferences.state.value.spectrumColorMode)
        assertEquals(80, preferences.state.value.spectrumOpacity)

        preferences.setSpectrumColorMode(AudioSpectrumColorMode.Theme)
        preferences.setSpectrumOpacity(40)
        assertEquals(AudioSpectrumColorMode.Theme, AppPreferences(context, localStore).state.value.spectrumColorMode)
        assertEquals(40, AppPreferences(context, localStore).state.value.spectrumOpacity)

        preferences.setSpectrumOpacity(5)
        assertEquals(20, preferences.state.value.spectrumOpacity)
        preferences.setSpectrumOpacity(150)
        assertEquals(100, preferences.state.value.spectrumOpacity)

        context.getSharedPreferences("app_preferences", Context.MODE_PRIVATE)
            .edit().putString("audio_spectrum_color_mode", "Removed").commit()
        assertEquals(AudioSpectrumColorMode.Dynamic, AppPreferences(context, localStore).state.value.spectrumColorMode)
    }

    @Test fun `spectrum bar width persists and falls back for unknown values`() {
        val preferences = AppPreferences(context, localStore)
        assertEquals(AudioSpectrumBarWidth.Medium, preferences.state.value.spectrumBarWidth)

        preferences.setSpectrumBarWidth(AudioSpectrumBarWidth.Thin)
        assertEquals(AudioSpectrumBarWidth.Thin, AppPreferences(context, localStore).state.value.spectrumBarWidth)
        preferences.setSpectrumBarWidth(AudioSpectrumBarWidth.Thick)
        assertEquals(AudioSpectrumBarWidth.Thick, AppPreferences(context, localStore).state.value.spectrumBarWidth)

        context.getSharedPreferences("app_preferences", Context.MODE_PRIVATE)
            .edit().putString("audio_spectrum_bar_width", "Removed").commit()
        assertEquals(AudioSpectrumBarWidth.Medium, AppPreferences(context, localStore).state.value.spectrumBarWidth)
    }

    @Test fun `app theme mode persists and falls back for unknown values`() {
        val preferences = AppPreferences(context, localStore)
        assertEquals(AppThemeMode.Dark, preferences.state.value.appThemeMode)

        preferences.setAppThemeMode(AppThemeMode.Light)
        assertEquals(AppThemeMode.Light, AppPreferences(context, localStore).state.value.appThemeMode)
        preferences.setAppThemeMode(AppThemeMode.System)
        assertEquals(AppThemeMode.System, AppPreferences(context, localStore).state.value.appThemeMode)

        context.getSharedPreferences("app_preferences", Context.MODE_PRIVATE)
            .edit().putString("app_theme_mode", "Removed").commit()
        assertEquals(AppThemeMode.Dark, AppPreferences(context, localStore).state.value.appThemeMode)
    }

    @Test fun `equalizer preset and custom gains persist`() {
        val preferences = AppPreferences(context, localStore)
        assertEquals(EqualizerPreset.Flat, preferences.state.value.equalizerPreset)
        assertArrayEquals(floatArrayOf(0f, 0f, 0f, 0f, 0f), preferences.state.value.equalizerGains(), 0.001f)

        preferences.setEqualizerPreset(EqualizerPreset.Rock)
        assertEquals(EqualizerPreset.Rock, AppPreferences(context, localStore).state.value.equalizerPreset)
        assertArrayEquals(EqualizerPreset.Rock.gains, AppPreferences(context, localStore).state.value.equalizerGains(), 0.001f)

        preferences.setEqualizerBandGain(2, 7f)
        val restored = AppPreferences(context, localStore).state.value
        val rockGains = EqualizerPreset.Rock.gains!!
        assertEquals(EqualizerPreset.Custom, restored.equalizerPreset)
        assertArrayEquals(
            floatArrayOf(rockGains[0], rockGains[1], 7f, rockGains[3], rockGains[4]),
            restored.equalizerGains(),
            0.001f,
        )

        preferences.setEqualizerBandGain(2, 99f)
        assertEquals(EQUALIZER_GAIN_MAX, AppPreferences(context, localStore).state.value.equalizerGains()[2], 0.001f)
    }
}
