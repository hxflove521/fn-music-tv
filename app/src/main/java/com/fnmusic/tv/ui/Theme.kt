package com.fnmusic.tv.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontFamily
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme
import androidx.tv.material3.lightColorScheme

/** 当前应用到整个 APP 的字体；显式指定 TextStyle 的少数组件也会读取它。 */
internal val LocalAppFontFamily = staticCompositionLocalOf<FontFamily> { FontFamily.Default }

private fun typographyWithFont(fontFamily: FontFamily): Typography {
    val base = Typography()
    return base.copy(
        displayLarge = base.displayLarge.copy(fontFamily = fontFamily),
        displayMedium = base.displayMedium.copy(fontFamily = fontFamily),
        displaySmall = base.displaySmall.copy(fontFamily = fontFamily),
        headlineLarge = base.headlineLarge.copy(fontFamily = fontFamily),
        headlineMedium = base.headlineMedium.copy(fontFamily = fontFamily),
        headlineSmall = base.headlineSmall.copy(fontFamily = fontFamily),
        titleLarge = base.titleLarge.copy(fontFamily = fontFamily),
        titleMedium = base.titleMedium.copy(fontFamily = fontFamily),
        titleSmall = base.titleSmall.copy(fontFamily = fontFamily),
        bodyLarge = base.bodyLarge.copy(fontFamily = fontFamily),
        bodyMedium = base.bodyMedium.copy(fontFamily = fontFamily),
        bodySmall = base.bodySmall.copy(fontFamily = fontFamily),
        labelLarge = base.labelLarge.copy(fontFamily = fontFamily),
        labelMedium = base.labelMedium.copy(fontFamily = fontFamily),
        labelSmall = base.labelSmall.copy(fontFamily = fontFamily),
    )
}

private data class FnPalette(
    val Background: Color,
    val Surface: Color,
    val Text: Color,
    val Muted: Color,
    val Coral: Color,
    val FocusFill: Color,
    val Selected: Color,
    val SelectedFocused: Color,
    val Teal: Color,
    val Warning: Color,
    val IconBackdrop: Color,
    val Border: Color,
    val Control: Color,
    val Button: Color,
    val ButtonFocused: Color,
    val Disabled: Color,
    val Panel: Color,
    val Divider: Color,
    val CheckOn: Color,
    val CheckText: Color,
    val Decor: Color,
)

private val DarkPalette = FnPalette(
    Background = Color(0xFF101214),
    Surface = Color(0xFF171A1E),
    Text = Color(0xFFF4F2EC),
    Muted = Color(0xFFA9ADB4),
    Coral = Color(0xFFFF7657),
    FocusFill = lerp(Color(0xFFFF7657), Color(0xFF171A1E), 0.42f),
    Selected = Color(0xFF4B3936),
    SelectedFocused = Color(0xFF513B37),
    Teal = Color(0xFF55C5A5),
    Warning = Color(0xFFE8C36A),
    IconBackdrop = Color(0xFF23282C),
    Border = Color(0xFF454A50),
    Control = Color(0xFF292D31),
    Button = Color(0xFF414047),
    ButtonFocused = Color(0xFF4A464F),
    Disabled = Color(0xFF292A2F),
    Panel = Color(0xFF151A19),
    Divider = Color(0xFF2A302F),
    CheckOn = Color(0xFFE8C36A),
    CheckText = Color(0xFF17201E),
    Decor = Color(0xFF141719),
)

private val LightPalette = FnPalette(
    Background = Color(0xFFF6F4F0),
    Surface = Color(0xFFFFFFFF),
    Text = Color(0xFF1C2024),
    Muted = Color(0xFF636B74),
    Coral = Color(0xFFE45B3C),
    FocusFill = lerp(Color(0xFFE45B3C), Color(0xFFFFFFFF), 0.84f),
    Selected = Color(0xFFFBE3DC),
    SelectedFocused = Color(0xFFF6CFC3),
    Teal = Color(0xFF189C80),
    Warning = Color(0xFFB58020),
    IconBackdrop = Color(0xFFE8EBF0),
    Border = Color(0xFFCBD1D8),
    Control = Color(0xFFECEFF2),
    Button = Color(0xFFE7EAEE),
    ButtonFocused = lerp(Color(0xFFE45B3C), Color(0xFFFFFFFF), 0.78f),
    Disabled = Color(0xFFE2E5E9),
    Panel = Color(0xFFFFFFFF),
    Divider = Color(0xFFE3E7EB),
    CheckOn = Color(0xFF189C80),
    CheckText = Color(0xFFFFFFFF),
    Decor = Color(0xFFEBE8E2),
)

/**
 * 全局语义色板。UI 中统一通过 [FnColors] 取色，主题切换时由 [FnMusicTheme] 更新，
 * 使用快照状态保证组合与绘制阶段都能自动刷新。
 */
object FnColors {
    var Background: Color by mutableStateOf(DarkPalette.Background)
    var Surface: Color by mutableStateOf(DarkPalette.Surface)
    var Text: Color by mutableStateOf(DarkPalette.Text)
    var Muted: Color by mutableStateOf(DarkPalette.Muted)
    var Coral: Color by mutableStateOf(DarkPalette.Coral)
    var FocusFill: Color by mutableStateOf(DarkPalette.FocusFill)
    var Selected: Color by mutableStateOf(DarkPalette.Selected)
    var SelectedFocused: Color by mutableStateOf(DarkPalette.SelectedFocused)
    var Teal: Color by mutableStateOf(DarkPalette.Teal)
    var Warning: Color by mutableStateOf(DarkPalette.Warning)
    var IconBackdrop: Color by mutableStateOf(DarkPalette.IconBackdrop)
    var Border: Color by mutableStateOf(DarkPalette.Border)
    var Control: Color by mutableStateOf(DarkPalette.Control)
    var Button: Color by mutableStateOf(DarkPalette.Button)
    var ButtonFocused: Color by mutableStateOf(DarkPalette.ButtonFocused)
    var Disabled: Color by mutableStateOf(DarkPalette.Disabled)
    var Panel: Color by mutableStateOf(DarkPalette.Panel)
    var Divider: Color by mutableStateOf(DarkPalette.Divider)
    var CheckOn: Color by mutableStateOf(DarkPalette.CheckOn)
    var CheckText: Color by mutableStateOf(DarkPalette.CheckText)
    var Decor: Color by mutableStateOf(DarkPalette.Decor)

    internal fun applyTheme(darkTheme: Boolean) {
        val palette = if (darkTheme) DarkPalette else LightPalette
        Background = palette.Background
        Surface = palette.Surface
        Text = palette.Text
        Muted = palette.Muted
        Coral = palette.Coral
        FocusFill = palette.FocusFill
        Selected = palette.Selected
        SelectedFocused = palette.SelectedFocused
        Teal = palette.Teal
        Warning = palette.Warning
        IconBackdrop = palette.IconBackdrop
        Border = palette.Border
        Control = palette.Control
        Button = palette.Button
        ButtonFocused = palette.ButtonFocused
        Disabled = palette.Disabled
        Panel = palette.Panel
        Divider = palette.Divider
        CheckOn = palette.CheckOn
        CheckText = palette.CheckText
        Decor = palette.Decor
    }
}

@Composable
fun FnMusicTheme(
    darkTheme: Boolean = true,
    appFontFamily: FontFamily? = null,
    content: @Composable () -> Unit,
) {
    FnColors.applyTheme(darkTheme)
    PlayerColors.applyTheme(darkTheme)
    val typography = remember(appFontFamily) {
        appFontFamily?.let(::typographyWithFont) ?: Typography()
    }
    val scheme = if (darkTheme) {
        darkColorScheme(
            primary = FnColors.Coral,
            secondary = FnColors.Teal,
            background = FnColors.Background,
            surface = FnColors.Surface,
            onPrimary = FnColors.CheckText,
            onSecondary = FnColors.CheckText,
            onBackground = FnColors.Text,
            onSurface = FnColors.Text,
        )
    } else {
        lightColorScheme(
            primary = FnColors.Coral,
            secondary = FnColors.Teal,
            background = FnColors.Background,
            surface = FnColors.Surface,
            onPrimary = FnColors.Surface,
            onSecondary = FnColors.Surface,
            onBackground = FnColors.Text,
            onSurface = FnColors.Text,
        )
    }
    MaterialTheme(colorScheme = scheme, typography = typography) {
        CompositionLocalProvider(
            LocalContentColor provides FnColors.Text,
            LocalAppFontFamily provides (appFontFamily ?: FontFamily.Default),
            content = content,
        )
    }
}
