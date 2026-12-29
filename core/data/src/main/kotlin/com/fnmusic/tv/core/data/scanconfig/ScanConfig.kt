package com.fnmusic.tv.core.data.scanconfig

import com.fnmusic.tv.core.model.PlayerStyle
import com.fnmusic.tv.core.model.preferences.AppThemeMode
import com.fnmusic.tv.core.model.preferences.AudioSpectrumBarWidth
import com.fnmusic.tv.core.model.preferences.AudioSpectrumColorMode
import com.fnmusic.tv.core.model.preferences.AudioSpectrumStyle
import com.fnmusic.tv.core.model.preferences.FontScope
import com.fnmusic.tv.core.model.preferences.SPECTRUM_OPACITY_DEFAULT
import com.fnmusic.tv.core.model.preferences.HomeEntry
import com.fnmusic.tv.core.model.preferences.HomeSection
import com.fnmusic.tv.core.model.preferences.LyricsBackgroundKind
import com.fnmusic.tv.core.model.preferences.LyricsBackgroundPolicy
import com.fnmusic.tv.core.model.preferences.LyricsFontFamily
import com.fnmusic.tv.core.model.preferences.LyricsFontSize

/**
 * 手机配置页读取的电视端当前状态。所有字段都是渲染播放与歌词外观所需的只读快照。
 */
data class ScanConfigState(
    val playerStyle: PlayerStyle,
    val lyricsFontSize: LyricsFontSize,
    val lyricsFontFamily: LyricsFontFamily,
    val customFontName: String?,
    val customFontValid: Boolean,
    val hasLocalBackground: Boolean,
    val backgroundUrl: String?,
    val backgroundKind: LyricsBackgroundKind,
    val backgroundPolicy: LyricsBackgroundPolicy,
    val homeEntries: List<HomeEntry>,
    val homeSections: List<HomeSection>,
    val remainingSeconds: Long,
    val spectrumStyle: AudioSpectrumStyle = AudioSpectrumStyle.Bars,
    val spectrumColorMode: AudioSpectrumColorMode = AudioSpectrumColorMode.Dynamic,
    val spectrumOpacity: Int = SPECTRUM_OPACITY_DEFAULT,
    val spectrumBarWidth: AudioSpectrumBarWidth = AudioSpectrumBarWidth.Medium,
    val appThemeMode: AppThemeMode = AppThemeMode.Dark,
    val fontScope: FontScope = FontScope.Lyrics,
)

/**
 * 手机配置页提交的一次外观修改。只处理非空字段，布尔开关用于清除已有资源。
 */
data class ScanConfigUpdate(
    val playerStyle: PlayerStyle? = null,
    val lyricsFontSize: LyricsFontSize? = null,
    val lyricsFontFamily: LyricsFontFamily? = null,
    val backgroundUrl: String? = null,
    val backgroundKind: LyricsBackgroundKind? = null,
    val clearBackgroundUrl: Boolean = false,
    val clearBackgroundImage: Boolean = false,
    val backgroundPolicy: LyricsBackgroundPolicy? = null,
    val spectrumStyle: AudioSpectrumStyle? = null,
    val spectrumColorMode: AudioSpectrumColorMode? = null,
    val spectrumOpacity: Int? = null,
    val spectrumBarWidth: AudioSpectrumBarWidth? = null,
    val appThemeMode: AppThemeMode? = null,
    val fontScope: FontScope? = null,
    val clearCustomFont: Boolean = false,
    val homeEntries: List<HomeEntry>? = null,
    val homeSections: List<HomeSection>? = null,
)

sealed interface ScanConfigResult {
    data object Ok : ScanConfigResult

    data class Rejected(val code: String) : ScanConfigResult
}

/**
 * 电视端配置服务把请求交给应用层实现：读写偏好、落盘字体与背景图片都在这里完成。
 */
interface ScanConfigHandler {
    fun state(): ScanConfigState

    fun update(update: ScanConfigUpdate): ScanConfigResult

    fun saveFont(fileName: String, bytes: ByteArray): ScanConfigResult

    /** 保存上传的动态背景（图片或视频），扩展名与类型都由服务端按文件头判断。 */
    fun saveBackground(
        bytes: ByteArray,
        extension: String,
        kind: LyricsBackgroundKind,
    ): ScanConfigResult

    /** 清除“最近在听”：停播并清掉续播状态，首页第一张卡回落到无当前播放。 */
    fun clearRecentListening(): ScanConfigResult
}
