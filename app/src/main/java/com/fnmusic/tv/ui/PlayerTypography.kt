package com.fnmusic.tv.ui

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.fnmusic.tv.R
import com.fnmusic.tv.core.model.preferences.LyricsFontFamily
import com.fnmusic.tv.core.model.preferences.LyricsFontSize
import java.io.File

private val NotoSansSc = FontFamily(
    Font(R.font.noto_sans_sc, FontWeight.Normal),
    Font(R.font.noto_sans_sc, FontWeight.Medium),
    Font(R.font.noto_sans_sc, FontWeight.SemiBold),
    Font(R.font.noto_sans_sc, FontWeight.Bold),
)

private val NotoSerifSc = FontFamily(
    Font(R.font.noto_serif_sc, FontWeight.Normal),
    Font(R.font.noto_serif_sc, FontWeight.Medium),
    Font(R.font.noto_serif_sc, FontWeight.SemiBold),
    Font(R.font.noto_serif_sc, FontWeight.Bold),
)

internal fun LyricsFontFamily.composeFontFamily(customFontFile: File?): FontFamily = when (this) {
    LyricsFontFamily.System -> FontFamily.Default
    LyricsFontFamily.Sans -> NotoSansSc
    LyricsFontFamily.Serif -> NotoSerifSc
    LyricsFontFamily.Custom -> customFontFile
        ?.let { file -> runCatching { FontFamily(Font(file)) }.getOrNull() }
        ?: FontFamily.Default
}

internal fun lyricsFontFamilyLabel(family: LyricsFontFamily): String = when (family) {
    LyricsFontFamily.System -> "系统默认"
    LyricsFontFamily.Sans -> "思源黑体"
    LyricsFontFamily.Serif -> "思源宋体"
    LyricsFontFamily.Custom -> "自定义"
}

internal fun lyricsFontSizeLabel(size: LyricsFontSize): String = when (size) {
    LyricsFontSize.Small -> "小"
    LyricsFontSize.Medium -> "标准"
    LyricsFontSize.Large -> "大"
    LyricsFontSize.ExtraLarge -> "特大"
}

private const val LYRICS_STAGE_BASE_TEXT_SCALE = 1.08f

internal fun LyricsFontSize.stageTextScale(): Float = LYRICS_STAGE_BASE_TEXT_SCALE * scale
