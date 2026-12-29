package com.fnmusic.tv.ui

import android.content.Context
import android.net.Uri
import com.fnmusic.tv.core.data.preferences.AppPreferences
import com.fnmusic.tv.core.data.scanconfig.ScanConfigHandler
import com.fnmusic.tv.core.data.scanconfig.ScanConfigResult
import com.fnmusic.tv.core.data.scanconfig.ScanConfigState
import com.fnmusic.tv.core.data.scanconfig.ScanConfigUpdate
import com.fnmusic.tv.core.model.preferences.FontScope
import com.fnmusic.tv.core.model.preferences.LyricsBackgroundKind
import com.fnmusic.tv.core.model.preferences.LyricsFontFamily
import java.io.File

/**
 * 把扫码配置请求落到本地偏好与私有文件：字体走 [CustomFontStore]，背景图写入 files/lyrics_background。
 * 所有写入立即更新 AppPreferences，播放页会通过 StateFlow 直接刷新。
 */
internal class ScanConfigController(
    context: Context,
    private val preferences: AppPreferences,
    private val fontStore: CustomFontStore,
    private val onClearRecentListening: () -> Unit = {},
) : ScanConfigHandler {
    private val appContext = context.applicationContext

    override fun state(): ScanConfigState {
        val current = preferences.state.value
        val font = fontStore.state.value
        val backgroundUri = current.lyricsBackgroundUri
        return ScanConfigState(
            playerStyle = current.playerStyle,
            lyricsFontSize = current.lyricsFontSize,
            lyricsFontFamily = current.lyricsFontFamily,
            customFontName = font.fileName,
            customFontValid = font.valid,
            hasLocalBackground = backgroundUri != null,
            backgroundUrl = current.lyricsBackgroundUrl,
            backgroundKind = current.lyricsBackgroundKind,
            backgroundPolicy = current.lyricsBackgroundPolicy,
            spectrumStyle = current.spectrumStyle,
            spectrumColorMode = current.spectrumColorMode,
            spectrumOpacity = current.spectrumOpacity,
            spectrumBarWidth = current.spectrumBarWidth,
            appThemeMode = current.appThemeMode,
            fontScope = current.fontScope,
            homeEntries = current.homeVisibility.entries,
            homeSections = current.homeVisibility.sections,
            remainingSeconds = 0L,
        )
    }

    override fun update(update: ScanConfigUpdate): ScanConfigResult {
        update.playerStyle?.let(preferences::setPlayerStyle)
        update.lyricsFontSize?.let(preferences::setLyricsFontSize)
        update.lyricsFontFamily?.let { family ->
            if (family == LyricsFontFamily.Custom && !fontStore.state.value.valid) {
                return ScanConfigResult.Rejected("custom_font_missing")
            }
            preferences.setLyricsFontFamily(family)
        }
        update.backgroundPolicy?.let(preferences::setLyricsBackgroundPolicy)
        update.spectrumStyle?.let(preferences::setSpectrumStyle)
        update.spectrumColorMode?.let(preferences::setSpectrumColorMode)
        update.spectrumOpacity?.let(preferences::setSpectrumOpacity)
        update.spectrumBarWidth?.let(preferences::setSpectrumBarWidth)
        update.appThemeMode?.let(preferences::setAppThemeMode)
        update.fontScope?.let(preferences::setFontScope)
        if (update.clearCustomFont) {
            fontStore.clear()
            if (preferences.state.value.lyricsFontFamily == LyricsFontFamily.Custom) {
                preferences.setLyricsFontFamily(LyricsFontFamily.System)
            }
        }
        if (update.clearBackgroundImage) clearUploadedBackground()
        if (update.clearBackgroundUrl) {
            preferences.setLyricsBackground(null, preferences.state.value.lyricsBackgroundKind)
        }
        update.backgroundUrl?.let { url ->
            val previous = preferences.state.value.lyricsBackgroundUri
            preferences.setLyricsBackground(url, update.backgroundKind ?: backgroundKindFromUrl(url))
            releaseUploadedBackground(previous)
        }
        if (update.homeEntries != null || update.homeSections != null) {
            val current = preferences.state.value.homeVisibility
            val saved = preferences.setHomeVisibility(
                entries = update.homeEntries ?: current.entries,
                sections = update.homeSections ?: current.sections,
            )
            if (!saved) return ScanConfigResult.Rejected("home_sections_required")
        }
        return ScanConfigResult.Ok
    }

    override fun saveFont(fileName: String, bytes: ByteArray): ScanConfigResult =
        when (val result = fontStore.importFont(fileName, bytes)) {
            FontImportResult.Ok -> {
                preferences.setLyricsFontFamily(LyricsFontFamily.Custom)
                ScanConfigResult.Ok
            }
            is FontImportResult.Rejected -> ScanConfigResult.Rejected(result.code)
        }

    override fun saveBackground(
        bytes: ByteArray,
        extension: String,
        kind: LyricsBackgroundKind,
    ): ScanConfigResult {
        val stored = runCatching { writeBackground(bytes, extension) }.getOrNull()
            ?: return ScanConfigResult.Rejected("io_error")
        val previous = preferences.state.value.lyricsBackgroundUri
        preferences.setLyricsBackground(Uri.fromFile(stored).toString(), kind)
        releaseUploadedBackground(previous)
        return ScanConfigResult.Ok
    }

    override fun clearRecentListening(): ScanConfigResult {
        onClearRecentListening()
        return ScanConfigResult.Ok
    }

    private fun writeBackground(bytes: ByteArray, extension: String): File {
        val directory = File(appContext.filesDir, BACKGROUND_DIRECTORY)
        if (!directory.isDirectory) directory.mkdirs()
        val file = File(directory, "background_${System.currentTimeMillis()}.$extension")
        file.writeBytes(bytes)
        return file
    }

    private fun clearUploadedBackground() {
        val current = preferences.state.value.lyricsBackgroundUri ?: return
        preferences.setLyricsBackground(null, preferences.state.value.lyricsBackgroundKind)
        releaseUploadedBackground(current)
    }

    private fun releaseUploadedBackground(uri: String?) {
        if (uri == null || !uri.startsWith("file:")) return
        val path = runCatching { Uri.parse(uri).path }.getOrNull() ?: return
        runCatching { File(path).delete() }
    }

    private companion object {
        const val BACKGROUND_DIRECTORY = "lyrics_background"

        fun backgroundKindFromUrl(url: String): LyricsBackgroundKind {
            val path = url.substringBefore('?').substringBefore('#').lowercase()
            return if (VIDEO_EXTENSIONS.any(path::endsWith)) {
                LyricsBackgroundKind.Video
            } else {
                LyricsBackgroundKind.Image
            }
        }

        val VIDEO_EXTENSIONS = listOf(".mp4", ".m4v", ".mov", ".webm", ".mkv")
    }
}
