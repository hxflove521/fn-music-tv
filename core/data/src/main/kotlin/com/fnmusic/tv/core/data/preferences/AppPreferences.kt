package com.fnmusic.tv.core.data.preferences

import android.content.Context
import com.fnmusic.tv.core.data.local.LocalStore
import com.fnmusic.tv.core.model.PlayerStyle
import com.fnmusic.tv.core.model.preferences.AppPreferencesState
import com.fnmusic.tv.core.model.preferences.AppThemeMode
import com.fnmusic.tv.core.model.preferences.AudioSpectrumBarWidth
import com.fnmusic.tv.core.model.preferences.AudioSpectrumColorMode
import com.fnmusic.tv.core.model.preferences.AudioSpectrumStyle
import com.fnmusic.tv.core.model.preferences.CacheBudget
import com.fnmusic.tv.core.model.preferences.EQUALIZER_BAND_COUNT
import com.fnmusic.tv.core.model.preferences.EQUALIZER_GAIN_MAX
import com.fnmusic.tv.core.model.preferences.EQUALIZER_GAIN_MIN
import com.fnmusic.tv.core.model.preferences.EqualizerPreset
import com.fnmusic.tv.core.model.preferences.equalizerGains
import com.fnmusic.tv.core.model.preferences.equalizerGainsFromStored
import com.fnmusic.tv.core.model.preferences.equalizerPresetFromStored
import com.fnmusic.tv.core.model.preferences.FontScope
import com.fnmusic.tv.core.model.preferences.HomeEntry
import com.fnmusic.tv.core.model.preferences.HomeSection
import com.fnmusic.tv.core.model.preferences.HomeVisibility
import com.fnmusic.tv.core.model.preferences.LyricsBackgroundKind
import com.fnmusic.tv.core.model.preferences.LyricsBackgroundPolicy
import com.fnmusic.tv.core.model.preferences.LyricsFontFamily
import com.fnmusic.tv.core.model.preferences.LyricsFontSize
import com.fnmusic.tv.core.model.preferences.appThemeModeFromStored
import com.fnmusic.tv.core.model.preferences.audioSpectrumBarWidthFromStored
import com.fnmusic.tv.core.model.preferences.audioSpectrumColorModeFromStored
import com.fnmusic.tv.core.model.preferences.audioSpectrumStyleFromStored
import com.fnmusic.tv.core.model.preferences.spectrumOpacityFromStored
import com.fnmusic.tv.core.model.preferences.homeEntriesFromStored
import com.fnmusic.tv.core.model.preferences.homeSectionsFromStored
import com.fnmusic.tv.core.model.preferences.homeVisibilityFromStored
import com.fnmusic.tv.core.model.preferences.lyricsBackgroundKindFromStored
import com.fnmusic.tv.core.model.preferences.withDefaultsAppended
import com.fnmusic.tv.core.model.preferences.lyricsBackgroundPolicyFromStored
import com.fnmusic.tv.core.model.preferences.fontScopeFromStored
import com.fnmusic.tv.core.model.preferences.lyricsFontFamilyFromStored
import com.fnmusic.tv.core.model.preferences.lyricsFontSizeFromStored
import com.fnmusic.tv.core.model.preferences.playerStyleFromStored
import com.fnmusic.tv.core.model.preferences.SPECTRUM_OPACITY_DEFAULT
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppPreferences(context: Context, private val localStore: LocalStore) {
    private val store = context.getSharedPreferences("app_preferences", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<AppPreferencesState> = _state.asStateFlow()
    private val _pairingPort = MutableStateFlow(readPairingPort())
    val pairingPort: StateFlow<Int> = _pairingPort.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var namespace: String? = null

    suspend fun bindNamespace(value: String) {
        namespace = value
        val account = localStore.account(value)
        val migratedNamespace = store.getString(MIGRATED_NAMESPACE, null)
        val base = when {
            account != null -> AppPreferencesState(
                playerStyle = playerStyleFromStored(account.playerStyle),
                cacheBudget = account.cacheBudget?.let { runCatching { CacheBudget.valueOf(it) }.getOrNull() } ?: CacheBudget.Default,
                onlineLyricsMatchingEnabled = account.onlineLyricsMatchingEnabled,
            )
            migratedNamespace == null -> read().also { store.edit().putString(MIGRATED_NAMESPACE, value).apply() }
            else -> AppPreferencesState()
        }
        val initial = base.withStoredLyricsAppearance()
        _state.value = initial
        store.edit()
            .putString(PLAYER_STYLE, initial.playerStyle.name)
            .putString(CACHE_BUDGET, initial.cacheBudget.name)
            .putBoolean(ONLINE_LYRICS_MATCHING, initial.onlineLyricsMatchingEnabled)
            .apply()
        localStore.saveSettings(
            value,
            initial.playerStyle.name,
            initial.cacheBudget.name,
            initial.onlineLyricsMatchingEnabled,
        )
    }

    fun setPlayerStyle(style: PlayerStyle) {
        store.edit().putString(PLAYER_STYLE, style.name).apply()
        _state.value = _state.value.copy(playerStyle = style)
        persist()
    }

    fun setCacheBudget(budget: CacheBudget) {
        store.edit().putString(CACHE_BUDGET, budget.name).apply()
        _state.value = _state.value.copy(cacheBudget = budget)
        persist()
    }

    fun setOnlineLyricsMatchingEnabled(enabled: Boolean) {
        store.edit().putBoolean(ONLINE_LYRICS_MATCHING, enabled).apply()
        _state.value = _state.value.copy(onlineLyricsMatchingEnabled = enabled)
        persist()
    }

    fun setLyricsFontSize(size: LyricsFontSize) {
        store.edit().putString(LYRICS_FONT_SIZE, size.name).apply()
        _state.value = _state.value.copy(lyricsFontSize = size)
    }

    fun setLyricsFontFamily(family: LyricsFontFamily) {
        store.edit().putString(LYRICS_FONT_FAMILY, family.name).apply()
        _state.value = _state.value.copy(lyricsFontFamily = family)
    }

    fun setFontScope(scope: FontScope) {
        store.edit().putString(FONT_SCOPE, scope.name).apply()
        _state.value = _state.value.copy(fontScope = scope)
    }

    fun setLyricsBackgroundPolicy(policy: LyricsBackgroundPolicy) {
        store.edit().putString(LYRICS_BACKGROUND_POLICY, policy.name).apply()
        _state.value = _state.value.copy(lyricsBackgroundPolicy = policy)
    }

    fun setSpectrumStyle(style: AudioSpectrumStyle) {
        store.edit().putString(AUDIO_SPECTRUM_STYLE, style.name).apply()
        _state.value = _state.value.copy(spectrumStyle = style)
    }

    fun setSpectrumColorMode(mode: AudioSpectrumColorMode) {
        store.edit().putString(AUDIO_SPECTRUM_COLOR_MODE, mode.name).apply()
        _state.value = _state.value.copy(spectrumColorMode = mode)
    }

    fun setSpectrumOpacity(percent: Int) {
        val clamped = spectrumOpacityFromStored(percent)
        store.edit().putInt(AUDIO_SPECTRUM_OPACITY, clamped).apply()
        _state.value = _state.value.copy(spectrumOpacity = clamped)
    }

    fun setSpectrumBarWidth(width: AudioSpectrumBarWidth) {
        store.edit().putString(AUDIO_SPECTRUM_BAR_WIDTH, width.name).apply()
        _state.value = _state.value.copy(spectrumBarWidth = width)
    }

    fun setAppThemeMode(mode: AppThemeMode) {
        store.edit().putString(APP_THEME_MODE, mode.name).apply()
        _state.value = _state.value.copy(appThemeMode = mode)
    }

    fun setEqualizerPreset(preset: EqualizerPreset) {
        store.edit().putString(EQUALIZER_PRESET, preset.name).apply()
        _state.value = _state.value.copy(equalizerPreset = preset)
    }

    fun setEqualizerBandGain(index: Int, gainDb: Float) {
        if (index !in 0 until EQUALIZER_BAND_COUNT) return
        val clamped = gainDb.coerceIn(EQUALIZER_GAIN_MIN, EQUALIZER_GAIN_MAX)
        val updated = _state.value.equalizerGains().also { it[index] = clamped }.toList()
        store.edit()
            .putString(EQUALIZER_CUSTOM_GAINS, updated.joinToString(","))
            .putString(EQUALIZER_PRESET, EqualizerPreset.Custom.name)
            .apply()
        _state.value = _state.value.copy(
            equalizerPreset = EqualizerPreset.Custom,
            equalizerCustomGains = updated,
        )
    }

    /**
     * 统一设置动态背景：图片与视频共用一个来源字段，类型由调用方按文件头/MIME/扩展名判断。
     * 写入新值时同时清理旧版分开存储的视频键。
     */
    fun setLyricsBackground(source: String?, kind: LyricsBackgroundKind) {
        val remote = source != null &&
            (source.startsWith("http://", ignoreCase = true) || source.startsWith("https://", ignoreCase = true))
        store.edit().apply {
            if (source == null) {
                remove(LYRICS_BACKGROUND_URI)
                remove(LYRICS_BACKGROUND_URL)
                remove(LYRICS_BACKGROUND_KIND)
            } else {
                if (remote) {
                    putString(LYRICS_BACKGROUND_URL, source)
                    remove(LYRICS_BACKGROUND_URI)
                } else {
                    putString(LYRICS_BACKGROUND_URI, source)
                    remove(LYRICS_BACKGROUND_URL)
                }
                putString(LYRICS_BACKGROUND_KIND, kind.name)
            }
            remove(LEGACY_LYRICS_VIDEO_URI)
            remove(LEGACY_LYRICS_VIDEO_URL)
        }.apply()
        _state.value = _state.value.copy(
            lyricsBackgroundUri = if (source != null && !remote) source else null,
            lyricsBackgroundUrl = if (source != null && remote) source else null,
            lyricsBackgroundKind = if (source != null) kind else _state.value.lyricsBackgroundKind,
        )
    }

    /**
     * 保存首页入口与栏目的可见性与顺序；栏目全部关闭时拒绝修改并返回 false。
     */
    fun setHomeVisibility(entries: List<HomeEntry>, sections: List<HomeSection>): Boolean {
        if (sections.isEmpty()) return false
        val orderedEntries = entries.distinct()
        val orderedSections = sections.distinct()
        store.edit()
            .putString(HOME_ENTRIES, orderedEntries.joinToString(",") { it.name })
            .putString(HOME_SECTIONS, orderedSections.joinToString(",") { it.name })
            .putInt(HOME_LAYOUT_VERSION, HOME_LAYOUT_VERSION_CURRENT)
            .apply()
        _state.value = _state.value.copy(
            homeVisibility = HomeVisibility(orderedEntries, orderedSections),
        )
        return true
    }

    fun setPairingPort(port: Int) {
        if (port !in PAIRING_PORT_RANGE) return
        store.edit().putInt(PAIRING_PORT, port).apply()
        _pairingPort.value = port
    }

    private fun persist() {
        val currentNamespace = namespace ?: return
        val current = _state.value
        scope.launch {
            localStore.saveSettings(
                currentNamespace,
                current.playerStyle.name,
                current.cacheBudget.name,
                current.onlineLyricsMatchingEnabled,
            )
        }
    }

    private fun read() = AppPreferencesState(
        playerStyle = playerStyleFromStored(store.getString(PLAYER_STYLE, null)),
        cacheBudget = store.getString(CACHE_BUDGET, null)?.let { runCatching { CacheBudget.valueOf(it) }.getOrNull() }
            ?: CacheBudget.Default,
        onlineLyricsMatchingEnabled = store.getBoolean(ONLINE_LYRICS_MATCHING, true),
    ).withStoredLyricsAppearance()

    private fun AppPreferencesState.withStoredLyricsAppearance(): AppPreferencesState {
        var backgroundUri = store.getString(LYRICS_BACKGROUND_URI, null)
        var backgroundUrl = store.getString(LYRICS_BACKGROUND_URL, null)
        var backgroundKind = lyricsBackgroundKindFromStored(store.getString(LYRICS_BACKGROUND_KIND, null))
        // 兼容旧版分开存储的动态视频背景：迁移到统一字段，不丢用户已设置的背景。
        val legacyVideo = store.getString(LEGACY_LYRICS_VIDEO_URI, null)
            ?: store.getString(LEGACY_LYRICS_VIDEO_URL, null)
        if (legacyVideo != null) {
            if (backgroundUri == null && backgroundUrl == null) {
                val remote = legacyVideo.startsWith("http://", ignoreCase = true) ||
                    legacyVideo.startsWith("https://", ignoreCase = true)
                if (remote) backgroundUrl = legacyVideo else backgroundUri = legacyVideo
                backgroundKind = LyricsBackgroundKind.Video
                store.edit().apply {
                    if (remote) {
                        putString(LYRICS_BACKGROUND_URL, legacyVideo)
                        remove(LYRICS_BACKGROUND_URI)
                    } else {
                        putString(LYRICS_BACKGROUND_URI, legacyVideo)
                        remove(LYRICS_BACKGROUND_URL)
                    }
                    putString(LYRICS_BACKGROUND_KIND, LyricsBackgroundKind.Video.name)
                    remove(LEGACY_LYRICS_VIDEO_URI)
                    remove(LEGACY_LYRICS_VIDEO_URL)
                }.apply()
            } else {
                store.edit().remove(LEGACY_LYRICS_VIDEO_URI).remove(LEGACY_LYRICS_VIDEO_URL).apply()
            }
        }
        val entriesRaw = store.getString(HOME_ENTRIES, null)
        val sectionsRaw = store.getString(HOME_SECTIONS, null)
        val homeVisibility = if (store.getInt(HOME_LAYOUT_VERSION, 1) < HOME_LAYOUT_VERSION_CURRENT) {
            // 旧版偏好没有“最近在听”入口与“我的歌单”栏目，按原有顺序补齐新项后升级版本号
            HomeVisibility(
                entries = homeEntriesFromStored(entriesRaw).withDefaultsAppended(HomeEntry.entries),
                sections = homeSectionsFromStored(sectionsRaw).withDefaultsAppended(HomeSection.entries),
            ).also { migrated ->
                store.edit()
                    .putString(HOME_ENTRIES, migrated.entries.joinToString(",") { it.name })
                    .putString(HOME_SECTIONS, migrated.sections.joinToString(",") { it.name })
                    .putInt(HOME_LAYOUT_VERSION, HOME_LAYOUT_VERSION_CURRENT)
                    .apply()
            }
        } else {
            homeVisibilityFromStored(entriesRaw, sectionsRaw)
        }
        return copy(
            lyricsFontSize = lyricsFontSizeFromStored(store.getString(LYRICS_FONT_SIZE, null)),
            lyricsFontFamily = lyricsFontFamilyFromStored(store.getString(LYRICS_FONT_FAMILY, null)),
            fontScope = fontScopeFromStored(store.getString(FONT_SCOPE, null)),
            lyricsBackgroundUri = backgroundUri,
            lyricsBackgroundUrl = backgroundUrl,
            lyricsBackgroundKind = backgroundKind,
            lyricsBackgroundPolicy = lyricsBackgroundPolicyFromStored(
                store.getString(LYRICS_BACKGROUND_POLICY, null),
            ),
            spectrumStyle = audioSpectrumStyleFromStored(store.getString(AUDIO_SPECTRUM_STYLE, null)),
            spectrumColorMode = audioSpectrumColorModeFromStored(
                store.getString(AUDIO_SPECTRUM_COLOR_MODE, null),
            ),
            spectrumOpacity = spectrumOpacityFromStored(
                store.getInt(AUDIO_SPECTRUM_OPACITY, SPECTRUM_OPACITY_DEFAULT),
            ),
            spectrumBarWidth = audioSpectrumBarWidthFromStored(
                store.getString(AUDIO_SPECTRUM_BAR_WIDTH, null),
            ),
            appThemeMode = appThemeModeFromStored(store.getString(APP_THEME_MODE, null)),
            homeVisibility = homeVisibility,
            equalizerPreset = equalizerPresetFromStored(store.getString(EQUALIZER_PRESET, null)),
            equalizerCustomGains = equalizerGainsFromStored(store.getString(EQUALIZER_CUSTOM_GAINS, null)),
        )
    }

    private fun readPairingPort(): Int =
        store.getInt(PAIRING_PORT, DEFAULT_PAIRING_PORT).takeIf { it in PAIRING_PORT_RANGE } ?: DEFAULT_PAIRING_PORT

    companion object {
        const val DEFAULT_PAIRING_PORT = 8765
        val PAIRING_PORT_RANGE = 1024..65535
        private const val PLAYER_STYLE = "player_style"
        private const val CACHE_BUDGET = "cache_budget"
        private const val ONLINE_LYRICS_MATCHING = "online_lyrics_matching"
        private const val MIGRATED_NAMESPACE = "room_migrated_namespace"
        private const val PAIRING_PORT = "pairing_port"
        private const val LYRICS_FONT_SIZE = "lyrics_font_size"
        private const val LYRICS_FONT_FAMILY = "lyrics_font_family"
        private const val FONT_SCOPE = "font_scope"
        private const val LYRICS_BACKGROUND_URI = "lyrics_background_uri"
        private const val LYRICS_BACKGROUND_URL = "lyrics_background_url"
        private const val LYRICS_BACKGROUND_KIND = "lyrics_background_kind"
        private const val LYRICS_BACKGROUND_POLICY = "lyrics_background_policy"
        private const val AUDIO_SPECTRUM_STYLE = "audio_spectrum_style"
        private const val AUDIO_SPECTRUM_COLOR_MODE = "audio_spectrum_color_mode"
        private const val AUDIO_SPECTRUM_OPACITY = "audio_spectrum_opacity"
        private const val AUDIO_SPECTRUM_BAR_WIDTH = "audio_spectrum_bar_width"
        private const val APP_THEME_MODE = "app_theme_mode"
        private const val EQUALIZER_PRESET = "equalizer_preset"
        private const val EQUALIZER_CUSTOM_GAINS = "equalizer_custom_gains"
        private const val LEGACY_LYRICS_VIDEO_URI = "lyrics_video_uri"
        private const val LEGACY_LYRICS_VIDEO_URL = "lyrics_video_url"
        private const val HOME_ENTRIES = "home_visible_entries"
        private const val HOME_SECTIONS = "home_visible_sections"
        private const val HOME_LAYOUT_VERSION = "home_layout_version"
        private const val HOME_LAYOUT_VERSION_CURRENT = 2
    }
}
