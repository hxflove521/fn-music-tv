package com.fnmusic.tv.core.model.preferences

import com.fnmusic.tv.core.model.PlayerStyle

enum class CacheBudget(val megabytes: Int) {
    Small(32), Medium(64), Default(128), Large(256);

    val artworkBytes: Long get() = megabytes * 1024L * 1024L
}

enum class LyricsFontSize(val scale: Float) {
    Small(0.86f),
    Medium(1f),
    Large(1.16f),
    ExtraLarge(1.34f),
}

enum class LyricsFontFamily { System, Sans, Serif, Custom }

/** 所选字体的作用范围：[Lyrics] 仅用于歌词，[WholeApp] 应用到整个应用界面。 */
enum class FontScope { Lyrics, WholeApp }

/** 播放器音频频谱样式；[Off] 表示关闭频谱显示。 */
enum class AudioSpectrumStyle { Off, Bars, Dots, Wave, Radial }

/** 应用主题；[System] 跟随系统昼夜，[Dark] 固定黑夜，[Light] 固定白天。 */
enum class AppThemeMode { System, Light, Dark }

/** 频谱配色；[Theme] 跟随封面主题色，[Dynamic] 按频段与能量显示彩色。 */
enum class AudioSpectrumColorMode { Theme, Dynamic }

/** 频谱柱宽度档位：fillFraction 为柱宽占槽位的比例，widthDp 用于线条类样式。 */
enum class AudioSpectrumBarWidth(val fillFraction: Float, val widthDp: Int) {
    Thin(0.46f, 3),
    Medium(0.66f, 6),
    Thick(0.84f, 12),
}

const val SPECTRUM_OPACITY_MIN = 20
const val SPECTRUM_OPACITY_MAX = 100
const val SPECTRUM_OPACITY_DEFAULT = 80

const val EQUALIZER_BAND_COUNT = 5
val EQUALIZER_BAND_FREQUENCIES_HZ = intArrayOf(60, 230, 910, 3600, 14000)
const val EQUALIZER_GAIN_MIN = -12f
const val EQUALIZER_GAIN_MAX = 12f

/** 音效均衡预设；[Custom] 使用用户保存的 5 段自定义增益，[Flat] 为原声（直通）。 */
enum class EqualizerPreset(val label: String, val gains: FloatArray?) {
    Flat("原声", floatArrayOf(0f, 0f, 0f, 0f, 0f)),
    Pop("流行", floatArrayOf(-1f, 2f, 4f, 2f, -1f)),
    Rock("摇滚", floatArrayOf(5f, 3f, -2f, 3f, 5f)),
    Jazz("爵士", floatArrayOf(3f, 1f, 0f, 2f, 4f)),
    Classical("古典", floatArrayOf(4f, 2f, -1f, 3f, 4f)),
    Electronic("电子", floatArrayOf(6f, 3f, -1f, 2f, 5f)),
    Vocal("人声", floatArrayOf(-2f, 2f, 5f, 3f, 0f)),
    Bass("低音增强", floatArrayOf(8f, 5f, 0f, -1f, -1f)),
    Treble("高音增强", floatArrayOf(-1f, 0f, 2f, 6f, 8f)),
    Custom("自定义", null),
}

enum class LyricsBackgroundKind { Image, Video }

/**
 * 全屏歌词动态背景（GIF/视频）与歌曲封面的选源策略。
 * - [CoverFirst]：歌曲有封面时用封面，没有才用动态背景。
 * - [AlwaysBackground]：只要有动态背景就用，忽略封面（默认，保持原有行为）。
 * - [Random]：每次进入全屏歌词或切歌时，在封面与动态背景之间随机二选一；两者都存在时才随机。
 */
enum class LyricsBackgroundPolicy { CoverFirst, AlwaysBackground, Random }

/** 首页入口卡片，列表顺序即页面上的排列顺序。 */
enum class HomeEntry { RecentListening, Roam, Favorites, RecentPlayed, Playlists }

/** 首页内容栏目，至少保留一个；列表顺序即页面上的排列顺序。 */
enum class HomeSection { RecentPlayed, RecentAddedTracks, RecentAddedAlbums, MyPlaylists }

data class HomeVisibility(
    val entries: List<HomeEntry> = HomeEntry.entries.toList(),
    val sections: List<HomeSection> = HomeSection.entries.toList(),
) {
    fun shows(entry: HomeEntry): Boolean = entry in entries

    fun shows(section: HomeSection): Boolean = section in sections
}

data class AppPreferencesState(
    val playerStyle: PlayerStyle = PlayerStyle.Poster,
    val cacheBudget: CacheBudget = CacheBudget.Default,
    val onlineLyricsMatchingEnabled: Boolean = true,
    val lyricsFontSize: LyricsFontSize = LyricsFontSize.Medium,
    val lyricsFontFamily: LyricsFontFamily = LyricsFontFamily.System,
    val fontScope: FontScope = FontScope.Lyrics,
    val lyricsBackgroundUri: String? = null,
    val lyricsBackgroundUrl: String? = null,
    val lyricsBackgroundKind: LyricsBackgroundKind = LyricsBackgroundKind.Image,
    val lyricsBackgroundPolicy: LyricsBackgroundPolicy = LyricsBackgroundPolicy.AlwaysBackground,
    val spectrumStyle: AudioSpectrumStyle = AudioSpectrumStyle.Bars,
    val spectrumColorMode: AudioSpectrumColorMode = AudioSpectrumColorMode.Dynamic,
    val spectrumOpacity: Int = SPECTRUM_OPACITY_DEFAULT,
    val spectrumBarWidth: AudioSpectrumBarWidth = AudioSpectrumBarWidth.Medium,
    val appThemeMode: AppThemeMode = AppThemeMode.Dark,
    val homeVisibility: HomeVisibility = HomeVisibility(),
    val equalizerPreset: EqualizerPreset = EqualizerPreset.Flat,
    val equalizerCustomGains: List<Float> = List(EQUALIZER_BAND_COUNT) { 0f },
)

/** 当前生效的 5 段增益（dB）；自定义预设取已保存的自定义增益。 */
fun AppPreferencesState.equalizerGains(): FloatArray =
    (equalizerPreset.gains ?: equalizerCustomGains.toFloatArray()).copyOf()

data class CacheUsage(
    val artworkBytes: Long,
    val indexBytes: Long = 0,
) {
    val totalBytes: Long get() = artworkBytes + indexBytes
}

fun playerStyleFromStored(raw: String?): PlayerStyle = when {
    raw == null -> PlayerStyle.Poster
    else -> PlayerStyle.entries.firstOrNull { it.name == raw } ?: PlayerStyle.Cover
}

fun lyricsFontSizeFromStored(raw: String?): LyricsFontSize =
    raw?.let { stored -> LyricsFontSize.entries.firstOrNull { it.name == stored } } ?: LyricsFontSize.Medium

fun lyricsFontFamilyFromStored(raw: String?): LyricsFontFamily =
    raw?.let { stored -> LyricsFontFamily.entries.firstOrNull { it.name == stored } } ?: LyricsFontFamily.System

fun fontScopeFromStored(raw: String?): FontScope =
    raw?.let { stored -> FontScope.entries.firstOrNull { it.name == stored } } ?: FontScope.Lyrics

fun lyricsBackgroundPolicyFromStored(raw: String?): LyricsBackgroundPolicy =
    raw?.let { stored -> LyricsBackgroundPolicy.entries.firstOrNull { it.name == stored } }
        ?: LyricsBackgroundPolicy.AlwaysBackground

fun lyricsBackgroundKindFromStored(raw: String?): LyricsBackgroundKind =
    raw?.let { stored -> LyricsBackgroundKind.entries.firstOrNull { it.name == stored } }
        ?: LyricsBackgroundKind.Image

fun audioSpectrumStyleFromStored(raw: String?): AudioSpectrumStyle =
    raw?.let { stored -> AudioSpectrumStyle.entries.firstOrNull { it.name == stored } }
        ?: AudioSpectrumStyle.Bars

fun audioSpectrumColorModeFromStored(raw: String?): AudioSpectrumColorMode =
    raw?.let { stored -> AudioSpectrumColorMode.entries.firstOrNull { it.name == stored } }
        ?: AudioSpectrumColorMode.Dynamic

fun spectrumOpacityFromStored(raw: Int?): Int =
    (raw ?: SPECTRUM_OPACITY_DEFAULT).coerceIn(SPECTRUM_OPACITY_MIN, SPECTRUM_OPACITY_MAX)

fun audioSpectrumBarWidthFromStored(raw: String?): AudioSpectrumBarWidth =
    raw?.let { stored -> AudioSpectrumBarWidth.entries.firstOrNull { it.name == stored } }
        ?: AudioSpectrumBarWidth.Medium

fun appThemeModeFromStored(raw: String?): AppThemeMode =
    raw?.let { stored -> AppThemeMode.entries.firstOrNull { it.name == stored } }
        ?: AppThemeMode.Dark

fun equalizerPresetFromStored(raw: String?): EqualizerPreset =
    raw?.let { stored -> EqualizerPreset.entries.firstOrNull { it.name == stored } }
        ?: EqualizerPreset.Flat

fun equalizerGainsFromStored(raw: String?): List<Float> {
    if (raw.isNullOrBlank()) return List(EQUALIZER_BAND_COUNT) { 0f }
    val parsed = raw.split(',').mapNotNull { it.trim().toFloatOrNull() }
    return if (parsed.size == EQUALIZER_BAND_COUNT) {
        parsed.map { it.coerceIn(EQUALIZER_GAIN_MIN, EQUALIZER_GAIN_MAX) }
    } else {
        List(EQUALIZER_BAND_COUNT) { 0f }
    }
}

fun homeVisibilityFromStored(entriesRaw: String?, sectionsRaw: String?): HomeVisibility = HomeVisibility(
    entries = homeEntriesFromStored(entriesRaw),
    sections = homeSectionsFromStored(sectionsRaw),
)

fun homeEntriesFromStored(raw: String?): List<HomeEntry> =
    orderedFromStored(raw, HomeEntry.entries)

fun homeSectionsFromStored(raw: String?): List<HomeSection> =
    orderedFromStored(raw, HomeSection.entries)

/** 按存储顺序解析，保留用户主动隐藏的项；损坏或清空时回落到全部可见。 */
private fun <T : Enum<T>> orderedFromStored(raw: String?, defaults: List<T>): List<T> {
    if (raw == null) return defaults
    val parsed = raw.split(',').mapNotNull { token -> defaults.firstOrNull { it.name == token } }
    return parsed.distinct().ifEmpty { defaults }
}

/** 旧版偏好迁移：保留原有顺序，并把新增项追加到末尾。 */
fun <T : Enum<T>> List<T>.withDefaultsAppended(defaults: List<T>): List<T> {
    val result = toMutableList()
    defaults.filterNot(result::contains).forEach(result::add)
    return result
}
