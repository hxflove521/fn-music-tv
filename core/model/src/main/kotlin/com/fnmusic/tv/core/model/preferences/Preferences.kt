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

enum class LyricsBackgroundKind { Image, Video }

/**
 * 全屏歌词动态背景（GIF/视频）与歌曲封面的选源策略。
 * - [CoverFirst]：歌曲有封面时用封面，没有才用动态背景。
 * - [AlwaysBackground]：只要有动态背景就用，忽略封面（默认，保持原有行为）。
 * - [Random]：每次进入全屏歌词或切歌时，在封面与动态背景之间随机二选一；两者都存在时才随机。
 */
enum class LyricsBackgroundPolicy { CoverFirst, AlwaysBackground, Random }

/** 首页四个入口块，顺序即页面上的排列顺序。 */
enum class HomeEntry { Roam, Favorites, RecentPlayed, Playlists }

/** 首页三个内容栏目，至少保留一个。 */
enum class HomeSection { RecentPlayed, RecentAddedTracks, RecentAddedAlbums }

data class HomeVisibility(
    val entries: Set<HomeEntry> = HomeEntry.entries.toSet(),
    val sections: Set<HomeSection> = HomeSection.entries.toSet(),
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
    val lyricsBackgroundUri: String? = null,
    val lyricsBackgroundUrl: String? = null,
    val lyricsBackgroundKind: LyricsBackgroundKind = LyricsBackgroundKind.Image,
    val lyricsBackgroundPolicy: LyricsBackgroundPolicy = LyricsBackgroundPolicy.AlwaysBackground,
    val homeVisibility: HomeVisibility = HomeVisibility(),
)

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

fun lyricsBackgroundPolicyFromStored(raw: String?): LyricsBackgroundPolicy =
    raw?.let { stored -> LyricsBackgroundPolicy.entries.firstOrNull { it.name == stored } }
        ?: LyricsBackgroundPolicy.AlwaysBackground

fun lyricsBackgroundKindFromStored(raw: String?): LyricsBackgroundKind =
    raw?.let { stored -> LyricsBackgroundKind.entries.firstOrNull { it.name == stored } }
        ?: LyricsBackgroundKind.Image

fun homeVisibilityFromStored(entriesRaw: String?, sectionsRaw: String?): HomeVisibility = HomeVisibility(
    entries = homeEntriesFromStored(entriesRaw),
    sections = homeSectionsFromStored(sectionsRaw),
)

fun homeEntriesFromStored(raw: String?): Set<HomeEntry> {
    if (raw == null) return HomeEntry.entries.toSet()
    val parsed = raw.split(',').mapNotNull { token -> HomeEntry.entries.firstOrNull { it.name == token } }
    return parsed.toSet().ifEmpty { HomeEntry.entries.toSet() }
}

fun homeSectionsFromStored(raw: String?): Set<HomeSection> {
    if (raw == null) return HomeSection.entries.toSet()
    val parsed = raw.split(',').mapNotNull { token -> HomeSection.entries.firstOrNull { it.name == token } }
    // 至少保留一个栏目，损坏或清空存储时回落到全部可见。
    return parsed.toSet().ifEmpty { HomeSection.entries.toSet() }
}
