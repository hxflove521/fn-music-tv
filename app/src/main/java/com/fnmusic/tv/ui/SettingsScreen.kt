package com.fnmusic.tv.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.focusable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Text
import com.fnmusic.tv.AuthenticatedAppDependencies
import com.fnmusic.tv.BuildConfig
import com.fnmusic.tv.R
import com.fnmusic.tv.core.data.preferences.AppPreferences
import com.fnmusic.tv.core.model.PlayerStyle
import com.fnmusic.tv.core.model.preferences.AppThemeMode
import com.fnmusic.tv.core.model.preferences.AudioSpectrumBarWidth
import com.fnmusic.tv.core.model.preferences.AudioSpectrumColorMode
import com.fnmusic.tv.core.model.preferences.AudioSpectrumStyle
import com.fnmusic.tv.core.model.preferences.CacheBudget
import com.fnmusic.tv.core.model.preferences.CacheUsage
import com.fnmusic.tv.core.model.preferences.EQUALIZER_BAND_COUNT
import com.fnmusic.tv.core.model.preferences.EQUALIZER_BAND_FREQUENCIES_HZ
import com.fnmusic.tv.core.model.preferences.EQUALIZER_GAIN_MAX
import com.fnmusic.tv.core.model.preferences.EQUALIZER_GAIN_MIN
import com.fnmusic.tv.core.model.preferences.EqualizerPreset
import com.fnmusic.tv.core.model.preferences.FontScope
import com.fnmusic.tv.core.model.preferences.equalizerGains
import com.fnmusic.tv.core.model.preferences.LyricsBackgroundKind
import com.fnmusic.tv.core.model.preferences.LyricsBackgroundPolicy
import com.fnmusic.tv.core.model.preferences.LyricsFontFamily
import com.fnmusic.tv.core.model.preferences.LyricsFontSize
import com.fnmusic.tv.update.UpdateCheckSource
import com.fnmusic.tv.update.UpdateUiState
import java.io.File
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

private fun appThemeModeLabel(mode: AppThemeMode): String = when (mode) {
    AppThemeMode.System -> "跟随系统"
    AppThemeMode.Light -> "白天"
    AppThemeMode.Dark -> "黑夜"
}

private fun fontScopeLabel(scope: FontScope): String = when (scope) {
    FontScope.Lyrics -> "仅歌词"
    FontScope.WholeApp -> "全应用"
}

@Composable
internal fun SettingsScreen(container: AuthenticatedAppDependencies) {
    val preferences by container.appPreferences.state.collectAsStateWithLifecycle()
    val customFont by container.customFontStore.state.collectAsStateWithLifecycle()
    val pairingPort by container.appPreferences.pairingPort.collectAsStateWithLifecycle()
    val updateState by container.updateController.state.collectAsStateWithLifecycle()
    val scope = LocalLibraryRetainedState.current.scope
    val themeFocuses = remember { List(AppThemeMode.entries.size) { FocusRequester() } }
    val styleFocuses = remember { List(PlayerStyle.entries.size) { FocusRequester() } }
    val spectrumToggleFocus = remember { FocusRequester() }
    val spectrumStyleFocuses = remember { List(AudioSpectrumStyle.entries.size - 1) { FocusRequester() } }
    val spectrumColorFocuses = remember { List(AudioSpectrumColorMode.entries.size) { FocusRequester() } }
    val spectrumOpacityFocuses = remember { List(spectrumOpacityChoices.size) { FocusRequester() } }
    val spectrumBarWidthFocuses = remember { List(spectrumBarWidthChoices.size) { FocusRequester() } }
    var lastSpectrumStyle by remember { mutableStateOf(
        preferences.spectrumStyle.takeUnless { it == AudioSpectrumStyle.Off } ?: AudioSpectrumStyle.Bars,
    ) }
    val onlineLyricsFocus = remember { FocusRequester() }
    val lyricsSizeFocuses = remember { List(LyricsFontSize.entries.size) { FocusRequester() } }
    val lyricsFamilyFocuses = remember { List(LyricsFontFamily.entries.size) { FocusRequester() } }
    val fontScopeFocuses = remember { List(FontScope.entries.size) { FocusRequester() } }
    val backgroundClearFocus = remember { FocusRequester() }
    val backgroundUrlFocus = remember { FocusRequester() }
    val backgroundUrlApplyFocus = remember { FocusRequester() }
    val backgroundUrlClearFocus = remember { FocusRequester() }
    val policyFocuses = remember { List(LyricsBackgroundPolicy.entries.size) { FocusRequester() } }
    val fontClearFocus = remember { FocusRequester() }
    val scanConfigFocus = remember { FocusRequester() }
    val context = LocalContext.current
    var scanConfigVisible by remember { mutableStateOf(false) }
    val scanConfigController = remember(container) {
        ScanConfigController(
            context,
            container.appPreferences,
            container.customFontStore,
            onClearRecentListening = {
                scope.launch { container.playbackController.clearRecentListening() }
            },
        )
    }
    var backgroundUrlInput by remember { mutableStateOf(preferences.lyricsBackgroundUrl.orEmpty()) }
    val cacheFocuses = remember { List(CacheBudget.entries.size) { FocusRequester() } }
    val clearCacheFocus = remember { FocusRequester() }
    val recentListeningClearFocus = remember { FocusRequester() }
    val pairingPortFocus = remember { FocusRequester() }
    val updateFocus = remember { FocusRequester() }
    val equalizerPresetFocuses = remember { List(EqualizerPreset.entries.size) { FocusRequester() } }
    val equalizerMinusFocuses = remember { List(EQUALIZER_BAND_COUNT) { FocusRequester() } }
    val equalizerPlusFocuses = remember { List(EQUALIZER_BAND_COUNT) { FocusRequester() } }
    var usage by remember { mutableStateOf(CacheUsage(artworkBytes = 0, indexBytes = 0)) }
    var pairingPortInput by remember { mutableStateOf(pairingPort.toString()) }

    LaunchedEffect(preferences.lyricsBackgroundUrl) {
        backgroundUrlInput = preferences.lyricsBackgroundUrl.orEmpty()
    }

    suspend fun refreshUsage() {
        usage = container.musicRepository.cacheUsage()
    }

    LaunchedEffect(Unit) {
        container.musicRepository.applyArtworkBudget()
        refreshUsage()
    }
    LaunchedEffect(Unit) {
        yield()
        runCatching { themeFocuses[preferences.appThemeMode.ordinal].requestFocus() }
    }

    Box(Modifier.fillMaxSize().background(FnColors.Background)) {
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset(x = 84.dp, y = (-132).dp)
                .size(280.dp)
                .background(FnColors.Decor, CircleShape),
        )
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 70.dp, y = 104.dp)
                .size(230.dp)
                .background(FnColors.Decor.copy(alpha = 0.72f), CircleShape),
        )

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 40.dp, vertical = 28.dp),
        ) {
            Text("设置", fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text("播放、歌词外观与系统偏好", color = FnColors.Muted, fontSize = 13.sp, lineHeight = 16.sp)
            Spacer(Modifier.height(18.dp))

            SettingsSection("外观主题", "白天、黑夜或随系统自动切换") {
                SettingsRow(
                    label = "主题模式",
                    hint = "切换后全应用立即生效",
                    height = 68.dp,
                ) {
                    AppThemeMode.entries.forEachIndexed { index, mode ->
                        SettingsChoiceButton(
                            label = appThemeModeLabel(mode),
                            selected = preferences.appThemeMode == mode,
                            onClick = { container.appPreferences.setAppThemeMode(mode) },
                            modifier = Modifier
                                .width(96.dp)
                                .focusProperties {
                                    up = FocusRequester.Cancel
                                    down = styleFocuses.first()
                                    left = themeFocuses.getOrNull(index - 1) ?: FocusRequester.Cancel
                                    right = themeFocuses.getOrNull(index + 1) ?: FocusRequester.Cancel
                                }
                                .focusRequester(themeFocuses[index])
                                .semantics { contentDescription = "主题模式：${appThemeModeLabel(mode)}" },
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))

            SettingsSection("播放", "界面布局与实时音频频谱") {
                SettingsRow(
                    label = "播放界面",
                    hint = "选择歌曲详情页的整体布局",
                    height = 68.dp,
                ) {
                    PlayerStyle.entries.forEachIndexed { index, style ->
                        SettingsChoiceButton(
                            label = playerStyleLabel(style),
                            selected = preferences.playerStyle == style,
                            onClick = { container.appPreferences.setPlayerStyle(style) },
                            modifier = Modifier
                                .width(96.dp)
                                .focusProperties {
                                    up = themeFocuses.first()
                                    left = styleFocuses.getOrNull(index - 1) ?: FocusRequester.Cancel
                                    right = styleFocuses.getOrNull(index + 1) ?: FocusRequester.Cancel
                                    down = spectrumToggleFocus
                                }
                                .focusRequester(styleFocuses[index])
                                .semantics { contentDescription = "播放界面：${playerStyleLabel(style)}" },
                        )
                    }
                }
                SettingsDivider()
                SettingsRow(
                    label = "音频频谱",
                    hint = "随音乐实时跳动；播放页样式菜单中也可快捷切换",
                    height = 68.dp,
                ) {
                    val spectrumEnabled = preferences.spectrumStyle != AudioSpectrumStyle.Off
                    SettingsChoiceButton(
                        label = if (spectrumEnabled) "已开启" else "已关闭",
                        selected = spectrumEnabled,
                        onClick = {
                            container.appPreferences.setSpectrumStyle(
                                if (spectrumEnabled) AudioSpectrumStyle.Off else lastSpectrumStyle,
                            )
                        },
                        modifier = Modifier
                            .width(88.dp)
                            .focusProperties {
                                up = styleFocuses.first()
                                down = if (spectrumEnabled) spectrumStyleFocuses.first() else equalizerPresetFocuses.first()
                                left = FocusRequester.Cancel
                                right = if (spectrumEnabled) spectrumStyleFocuses.first() else FocusRequester.Cancel
                            }
                            .focusRequester(spectrumToggleFocus)
                            .semantics {
                                contentDescription = if (spectrumEnabled) "关闭音频频谱" else "开启音频频谱"
                            },
                    )
                    AudioSpectrumStyle.entries.filter { it != AudioSpectrumStyle.Off }
                        .forEachIndexed { index, style ->
                            SettingsChoiceButton(
                                label = spectrumStyleLabel(style),
                                selected = preferences.spectrumStyle == style,
                                enabled = spectrumEnabled,
                                onClick = {
                                    lastSpectrumStyle = style
                                    container.appPreferences.setSpectrumStyle(style)
                                },
                                modifier = Modifier
                                    .width(96.dp)
                                    .focusProperties {
                                        up = spectrumToggleFocus
                                        down = spectrumColorFocuses.first()
                                        left = if (index == 0) {
                                            spectrumToggleFocus
                                        } else {
                                            spectrumStyleFocuses[index - 1]
                                        }
                                        right = spectrumStyleFocuses.getOrNull(index + 1)
                                            ?: FocusRequester.Cancel
                                    }
                                    .focusRequester(spectrumStyleFocuses[index])
                                    .semantics {
                                        contentDescription = "音频频谱样式：${spectrumStyleLabel(style)}"
                                    },
                            )
                        }
                }
                SettingsDivider()
                SettingsRow(
                    label = "频谱色彩",
                    hint = "动态彩色随频段与能量变化；主题色随封面变化",
                    height = 68.dp,
                ) {
                    val spectrumEnabled = preferences.spectrumStyle != AudioSpectrumStyle.Off
                    AudioSpectrumColorMode.entries.forEachIndexed { index, mode ->
                        SettingsChoiceButton(
                            label = spectrumColorModeLabel(mode),
                            selected = preferences.spectrumColorMode == mode,
                            enabled = spectrumEnabled,
                            onClick = { container.appPreferences.setSpectrumColorMode(mode) },
                            modifier = Modifier
                                .width(96.dp)
                                .focusProperties {
                                    up = spectrumStyleFocuses.first()
                                    down = spectrumOpacityFocuses.first()
                                    left = spectrumColorFocuses.getOrNull(index - 1)
                                        ?: FocusRequester.Cancel
                                    right = spectrumColorFocuses.getOrNull(index + 1)
                                        ?: FocusRequester.Cancel
                                }
                                .focusRequester(spectrumColorFocuses[index])
                                .semantics {
                                    contentDescription = "频谱色彩：${spectrumColorModeLabel(mode)}"
                                },
                        )
                    }
                }
                SettingsDivider()
                SettingsRow(
                    label = "频谱透明度",
                    hint = "调节播放页底部频谱的明暗强弱",
                    height = 68.dp,
                ) {
                    val spectrumEnabled = preferences.spectrumStyle != AudioSpectrumStyle.Off
                    spectrumOpacityChoices.forEachIndexed { index, percent ->
                        SettingsChoiceButton(
                            label = "$percent%",
                            selected = preferences.spectrumOpacity == percent,
                            enabled = spectrumEnabled,
                            onClick = { container.appPreferences.setSpectrumOpacity(percent) },
                            modifier = Modifier
                                .width(72.dp)
                                .focusProperties {
                                    up = spectrumColorFocuses.first()
                                    down = spectrumBarWidthFocuses.first()
                                    left = spectrumOpacityFocuses.getOrNull(index - 1)
                                        ?: FocusRequester.Cancel
                                    right = spectrumOpacityFocuses.getOrNull(index + 1)
                                        ?: FocusRequester.Cancel
                                }
                                .focusRequester(spectrumOpacityFocuses[index])
                                .semantics { contentDescription = "频谱透明度：$percent%" },
                        )
                    }
                }
                SettingsDivider()
                SettingsRow(
                    label = "频谱柱粗细",
                    hint = "调节播放页底部频谱柱的宽度与线条粗细",
                    height = 68.dp,
                ) {
                    val spectrumEnabled = preferences.spectrumStyle != AudioSpectrumStyle.Off
                    spectrumBarWidthChoices.forEachIndexed { index, width ->
                        SettingsChoiceButton(
                            label = spectrumBarWidthLabel(width),
                            selected = preferences.spectrumBarWidth == width,
                            enabled = spectrumEnabled,
                            onClick = { container.appPreferences.setSpectrumBarWidth(width) },
                            modifier = Modifier
                                .width(96.dp)
                                .focusProperties {
                                    up = spectrumOpacityFocuses.first()
                                    down = equalizerPresetFocuses.first()
                                    left = spectrumBarWidthFocuses.getOrNull(index - 1)
                                        ?: FocusRequester.Cancel
                                    right = spectrumBarWidthFocuses.getOrNull(index + 1)
                                        ?: FocusRequester.Cancel
                                }
                                .focusRequester(spectrumBarWidthFocuses[index])
                                .semantics {
                                    contentDescription = "频谱柱粗细：${spectrumBarWidthLabel(width)}"
                                },
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            SettingsSection("音效均衡", "预设音效与 5 段自定义均衡") {
                SettingsRow(
                    label = "均衡预设",
                    hint = "原声、场景预设或自定义；切换后立即生效",
                    height = 124.dp,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val presetRows = EqualizerPreset.entries.chunked(6)
                        val rowSize = presetRows.first().size
                        presetRows.forEachIndexed { rowIndex, rowPresets ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                rowPresets.forEach { preset ->
                                    val index = EqualizerPreset.entries.indexOf(preset)
                                    val column = index % rowSize
                                    SettingsChoiceButton(
                                        label = preset.label,
                                        selected = preferences.equalizerPreset == preset,
                                        onClick = { container.appPreferences.setEqualizerPreset(preset) },
                                        modifier = Modifier
                                            .width(96.dp)
                                            .focusProperties {
                                                up = if (rowIndex == 0) {
                                                    if (preferences.spectrumStyle == AudioSpectrumStyle.Off) {
                                                        spectrumToggleFocus
                                                    } else {
                                                        spectrumBarWidthFocuses.first()
                                                    }
                                                } else {
                                                    equalizerPresetFocuses.getOrNull(column)
                                                        ?: equalizerPresetFocuses.first()
                                                }
                                                down = if (rowIndex == presetRows.lastIndex) {
                                                    equalizerMinusFocuses.first()
                                                } else {
                                                    equalizerPresetFocuses.getOrNull(index + rowSize)
                                                        ?: equalizerPresetFocuses.last()
                                                }
                                                left = when {
                                                    column > 0 -> equalizerPresetFocuses.getOrNull(index - 1)
                                                    rowIndex > 0 -> equalizerPresetFocuses.getOrNull(rowSize - 1)
                                                    else -> FocusRequester.Cancel
                                                } ?: FocusRequester.Cancel
                                                right = when {
                                                    column < rowPresets.lastIndex ->
                                                        equalizerPresetFocuses.getOrNull(index + 1)
                                                    rowIndex < presetRows.lastIndex ->
                                                        equalizerPresetFocuses.getOrNull((rowIndex + 1) * rowSize)
                                                    else -> FocusRequester.Cancel
                                                } ?: FocusRequester.Cancel
                                            }
                                            .focusRequester(equalizerPresetFocuses[index])
                                            .semantics { contentDescription = "均衡预设：${preset.label}" },
                                    )
                                }
                            }
                        }
                    }
                }
                SettingsDivider()
                val gains = preferences.equalizerGains()
                SettingsRow(
                    label = "自定义均衡",
                    hint = "5 段频率 ±12 dB；调节任一频段自动切到自定义",
                    height = 306.dp,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (band in 0 until EQUALIZER_BAND_COUNT) {
                            EqualizerBandRow(
                                frequencyHz = EQUALIZER_BAND_FREQUENCIES_HZ[band],
                                gainDb = gains[band],
                                onGainChange = { container.appPreferences.setEqualizerBandGain(band, it) },
                                minusFocus = equalizerMinusFocuses[band],
                                plusFocus = equalizerPlusFocuses[band],
                                minusUp = if (band == 0) equalizerPresetFocuses.last() else equalizerMinusFocuses[band - 1],
                                minusDown = equalizerMinusFocuses.getOrNull(band + 1) ?: lyricsSizeFocuses.first(),
                                plusUp = if (band == 0) equalizerPresetFocuses.last() else equalizerPlusFocuses[band - 1],
                                plusDown = equalizerPlusFocuses.getOrNull(band + 1) ?: lyricsSizeFocuses.first(),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            SettingsSection("歌词与外观", "字号、字体与动态背景") {
                SettingsRow(
                    label = "全屏歌词字号",
                    hint = "全屏歌词页正文大小",
                    height = 68.dp,
                ) {
                    LyricsFontSize.entries.forEachIndexed { index, size ->
                        SettingsChoiceButton(
                            label = lyricsFontSizeLabel(size),
                            selected = preferences.lyricsFontSize == size,
                            onClick = { container.appPreferences.setLyricsFontSize(size) },
                            modifier = Modifier
                                .width(72.dp)
                                .focusProperties {
                                    up = equalizerMinusFocuses.last()
                                    down = lyricsFamilyFocuses.first()
                                    left = lyricsSizeFocuses.getOrNull(index - 1) ?: FocusRequester.Cancel
                                    right = lyricsSizeFocuses.getOrNull(index + 1) ?: FocusRequester.Cancel
                                }
                                .focusRequester(lyricsSizeFocuses[index])
                                .semantics { contentDescription = "全屏歌词字号：${lyricsFontSizeLabel(size)}" },
                        )
                    }
                }
                SettingsDivider()
                SettingsRow(
                    label = "全屏歌词字体",
                    hint = "系统、思源黑体、思源宋体或自定义字体",
                    height = 104.dp,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LyricsFontFamily.entries.forEachIndexed { index, family ->
                                SettingsChoiceButton(
                                    label = lyricsFontFamilyLabel(family),
                                    selected = preferences.lyricsFontFamily == family,
                                    onClick = {
                                        if (family == LyricsFontFamily.Custom && !customFont.valid) {
                                            Toast.makeText(
                                                context,
                                                "请先在扫码配置页（网页）上传字体文件",
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        } else {
                                            container.appPreferences.setLyricsFontFamily(family)
                                        }
                                    },
                                    modifier = Modifier
                                        .width(96.dp)
                                        .focusProperties {
                                            up = lyricsSizeFocuses.first()
                                            down = fontScopeFocuses.first()
                                            left = lyricsFamilyFocuses.getOrNull(index - 1) ?: FocusRequester.Cancel
                                            right = lyricsFamilyFocuses.getOrNull(index + 1) ?: FocusRequester.Cancel
                                        }
                                        .focusRequester(lyricsFamilyFocuses[index])
                                        .semantics { contentDescription = "全屏歌词字体：${lyricsFontFamilyLabel(family)}" },
                                )
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SettingsActionButton(
                                label = "清除自定义字体",
                                enabled = customFont.fileName != null,
                                onClick = {
                                    container.customFontStore.clear()
                                    if (preferences.lyricsFontFamily == LyricsFontFamily.Custom) {
                                        container.appPreferences.setLyricsFontFamily(LyricsFontFamily.System)
                                    }
                                },
                                modifier = Modifier
                                    .width(124.dp)
                                    .focusProperties {
                                        up = fontScopeFocuses.first()
                                        down = backgroundUrlFocus
                                        left = FocusRequester.Cancel
                                        right = FocusRequester.Cancel
                                    }
                                    .focusRequester(fontClearFocus),
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    customFontStatus(customFont),
                                    color = FnColors.Muted,
                                    fontSize = 10.sp,
                                    lineHeight = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "电视端不支持系统文件选择，请在扫码配置页（网页）上传字体文件",
                                    color = FnColors.Muted,
                                    fontSize = 10.sp,
                                    lineHeight = 12.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                SettingsDivider()
                SettingsRow(
                    label = "字体应用范围",
                    hint = "仅歌词或应用到全应用的所有界面文字",
                    height = 68.dp,
                ) {
                    FontScope.entries.forEachIndexed { index, scope ->
                        SettingsChoiceButton(
                            label = fontScopeLabel(scope),
                            selected = preferences.fontScope == scope,
                            onClick = { container.appPreferences.setFontScope(scope) },
                            modifier = Modifier
                                .width(96.dp)
                                .focusProperties {
                                    up = lyricsFamilyFocuses.first()
                                    down = fontClearFocus
                                    left = fontScopeFocuses.getOrNull(index - 1) ?: FocusRequester.Cancel
                                    right = fontScopeFocuses.getOrNull(index + 1) ?: FocusRequester.Cancel
                                }
                                .focusRequester(fontScopeFocuses[index])
                                .semantics { contentDescription = "字体应用范围：${fontScopeLabel(scope)}" },
                        )
                    }
                }
                SettingsDivider()
                SettingsRow(
                    label = "动态背景",
                    hint = "本地上传或网络图片/视频，全屏歌词页生效",
                    height = 150.dp,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SettingsActionButton(
                                label = "清除本地背景",
                                enabled = preferences.lyricsBackgroundUri != null,
                                onClick = {
                                    releaseLyricsBackgroundUri(context, preferences.lyricsBackgroundUri)
                                    container.appPreferences.setLyricsBackground(
                                        null,
                                        preferences.lyricsBackgroundKind,
                                    )
                                },
                                modifier = Modifier
                                    .width(124.dp)
                                    .focusProperties {
                                        up = lyricsFamilyFocuses.first()
                                        down = backgroundUrlFocus
                                        left = FocusRequester.Cancel
                                        right = FocusRequester.Cancel
                                    }
                                    .focusRequester(backgroundClearFocus),
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    lyricsBackgroundStatus(
                                        preferences.lyricsBackgroundUri,
                                        preferences.lyricsBackgroundUrl,
                                        preferences.lyricsBackgroundKind,
                                    ),
                                    color = FnColors.Muted,
                                    fontSize = 10.sp,
                                    lineHeight = 12.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "电视端不支持系统文件选择，请在扫码配置页（网页）上传图片/视频",
                                    color = FnColors.Muted,
                                    fontSize = 10.sp,
                                    lineHeight = 12.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TvTextField(
                                value = backgroundUrlInput,
                                onValueChange = { backgroundUrlInput = it.take(600) },
                                label = "网络背景地址",
                                modifier = Modifier.width(360.dp),
                                upFocus = fontClearFocus,
                                downFocus = policyFocuses.first(),
                                leftFocus = FocusRequester.Cancel,
                                rightFocus = backgroundUrlApplyFocus,
                                inputModifier = Modifier.focusRequester(backgroundUrlFocus).focusProperties {
                                    up = fontClearFocus
                                    down = policyFocuses.first()
                                    left = FocusRequester.Cancel
                                    right = backgroundUrlApplyFocus
                                },
                            )
                            SettingsActionButton(
                                label = "应用",
                                enabled = backgroundUrlInput.isNotBlank(),
                                onClick = {
                                    val url = normalizedImageUrl(backgroundUrlInput)
                                    if (url == null) {
                                        Toast.makeText(context, "请输入 http(s) 背景地址", Toast.LENGTH_SHORT).show()
                                    } else {
                                        backgroundUrlInput = url
                                        releaseLyricsBackgroundUri(context, preferences.lyricsBackgroundUri)
                                        container.appPreferences.setLyricsBackground(
                                            url,
                                            backgroundKindFromUrl(url),
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .width(74.dp)
                                    .focusProperties {
                                        up = fontClearFocus
                                        down = policyFocuses.first()
                                        left = backgroundUrlFocus
                                        right = backgroundUrlClearFocus
                                    }
                                    .focusRequester(backgroundUrlApplyFocus),
                            )
                            SettingsActionButton(
                                label = "清除",
                                enabled = preferences.lyricsBackgroundUrl != null,
                                onClick = {
                                    container.appPreferences.setLyricsBackground(
                                        null,
                                        preferences.lyricsBackgroundKind,
                                    )
                                },
                                modifier = Modifier
                                    .width(74.dp)
                                    .focusProperties {
                                        up = fontClearFocus
                                        down = policyFocuses.first()
                                        left = backgroundUrlApplyFocus
                                        right = FocusRequester.Cancel
                                    }
                                    .focusRequester(backgroundUrlClearFocus),
                            )
                        }
                        Text(
                            "支持静态图、GIF/动态 WebP 与 MP4/MOV/WebM 视频；上传按文件头判型，地址按扩展名判型",
                            color = FnColors.Muted,
                            fontSize = 10.sp,
                            lineHeight = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                SettingsDivider()
                SettingsRow(
                    label = "动态背景选源",
                    hint = "歌曲封面与动态背景如何取舍",
                    height = 92.dp,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LyricsBackgroundPolicy.entries.forEachIndexed { index, policy ->
                                SettingsChoiceButton(
                                    label = backgroundPolicyLabel(policy),
                                    selected = preferences.lyricsBackgroundPolicy == policy,
                                    onClick = { container.appPreferences.setLyricsBackgroundPolicy(policy) },
                                    modifier = Modifier
                                        .width(96.dp)
                                        .focusProperties {
                                            up = fontClearFocus
                                            down = onlineLyricsFocus
                                            left = if (index == 0) {
                                                FocusRequester.Cancel
                                            } else {
                                                policyFocuses[index - 1]
                                            }
                                            right = if (index == LyricsBackgroundPolicy.entries.lastIndex) {
                                                FocusRequester.Cancel
                                            } else {
                                                policyFocuses[index + 1]
                                            }
                                        }
                                        .focusRequester(policyFocuses[index]),
                                )
                            }
                        }
                        Text(
                            "封面优先：有封面用封面，无封面才用动态背景；随机：每次进入全屏歌词或切歌时随机二选一",
                            color = FnColors.Muted,
                            fontSize = 10.sp,
                            lineHeight = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                SettingsDivider()
                SettingsRow(
                    label = "在线歌词",
                    hint = "本地没有歌词时自动联网匹配",
                    height = 68.dp,
                ) {
                    SettingsCheckbox(
                        label = "在线匹配",
                        selected = preferences.onlineLyricsMatchingEnabled,
                        onClick = {
                            container.appPreferences.setOnlineLyricsMatchingEnabled(
                                !preferences.onlineLyricsMatchingEnabled,
                            )
                        },
                        modifier = Modifier
                            .focusProperties {
                                up = policyFocuses.first()
                                down = cacheFocuses.first()
                                left = FocusRequester.Cancel
                                right = FocusRequester.Cancel
                            }
                            .focusRequester(onlineLyricsFocus),
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            SettingsSection("缓存与维护", "缓存空间、扫码配置与软件更新") {
                SettingsRow(
                    label = "图片磁盘缓存上限",
                    hint = "超出上限时自动清理最旧的图片缓存",
                    height = 92.dp,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            CacheBudget.entries.forEachIndexed { index, budget ->
                                SettingsChoiceButton(
                                    label = "${budget.megabytes} MB",
                                    selected = preferences.cacheBudget == budget,
                                    onClick = {
                                        scope.launch {
                                            container.appPreferences.setCacheBudget(budget)
                                            container.musicRepository.applyArtworkBudget()
                                            refreshUsage()
                                        }
                                    },
                                    modifier = Modifier
                                        .width(104.dp)
                                        .focusProperties {
                                            up = onlineLyricsFocus
                                            down = recentListeningClearFocus
                                            left = cacheFocuses.getOrNull(index - 1)
                                                ?: FocusRequester.Cancel
                                            right = cacheFocuses.getOrNull(index + 1)
                                                ?: clearCacheFocus
                                        }
                                        .focusRequester(cacheFocuses[index]),
                                )
                            }
                        }
                        Text(
                            "当前 ${formatBytes(usage.totalBytes)}（图片 ${formatBytes(usage.artworkBytes)} / 资料 ${formatBytes(usage.indexBytes)}）",
                            color = FnColors.Muted,
                            fontSize = 10.sp,
                            lineHeight = 12.sp,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    SettingsActionButton(
                        label = "清除图片和资料缓存",
                        onClick = {
                            scope.launch {
                                container.authenticatedActions.clearAllEvictableCaches()
                                refreshUsage()
                            }
                        },
                        modifier = Modifier
                            .width(166.dp)
                            .focusProperties {
                                up = onlineLyricsFocus
                                down = recentListeningClearFocus
                                left = cacheFocuses.last()
                                right = FocusRequester.Cancel
                            }
                            .focusRequester(clearCacheFocus),
                    )
                }
                SettingsDivider()
                SettingsRow(
                    label = "最近在听",
                    hint = "首页第一张卡展示当前歌曲；清除将停播并清掉续播进度",
                    height = 68.dp,
                ) {
                    Spacer(Modifier.weight(1f))
                    SettingsActionButton(
                        label = "清除最近在听",
                        onClick = {
                            scope.launch {
                                container.playbackController.clearRecentListening()
                                Toast.makeText(context, "已清除最近在听", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier
                            .width(140.dp)
                            .focusProperties {
                                up = clearCacheFocus
                                down = pairingPortFocus
                                left = FocusRequester.Cancel
                                right = FocusRequester.Cancel
                            }
                            .focusRequester(recentListeningClearFocus),
                    )
                }
                SettingsDivider()
                SettingsRow(
                    label = "扫码配对端口",
                    hint = "扫码登录的临时端口，默认 ${AppPreferences.DEFAULT_PAIRING_PORT}（1024-65535），改后需重新扫码",
                    height = 68.dp,
                ) {
                    TvTextField(
                        value = pairingPortInput,
                        onValueChange = { input ->
                            val digits = input.filter { it.isDigit() }.take(5)
                            pairingPortInput = digits
                            digits.toIntOrNull()?.let { container.appPreferences.setPairingPort(it) }
                        },
                        label = "端口",
                        modifier = Modifier.width(150.dp),
                        upFocus = recentListeningClearFocus,
                        downFocus = scanConfigFocus,
                        inputModifier = Modifier.focusRequester(pairingPortFocus).focusProperties {
                            up = recentListeningClearFocus
                            down = scanConfigFocus
                            left = FocusRequester.Cancel
                            right = FocusRequester.Cancel
                        },
                    )
                }
                SettingsDivider()
                SettingsRow(
                    label = "扫码配置",
                    hint = "手机扫码调整外观并上传字体、图片或视频；保存后立即生效，链接 5 分钟内有效",
                    height = 68.dp,
                ) {
                    SettingsActionButton(
                        label = "显示配置二维码",
                        onClick = { scanConfigVisible = true },
                        modifier = Modifier
                            .width(150.dp)
                            .focusProperties {
                                up = pairingPortFocus
                                down = if (container.updateController.enabled) {
                                    updateFocus
                                } else {
                                    FocusRequester.Cancel
                                }
                                left = FocusRequester.Cancel
                                right = FocusRequester.Cancel
                            }
                            .focusRequester(scanConfigFocus),
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            SettingsSection("关于", "版本信息与软件更新") {
                Row(
                    Modifier.fillMaxWidth().height(114.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                Row(
                    Modifier.width(238.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_brand_logo),
                        contentDescription = null,
                        modifier = Modifier.size(46.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(R.string.about_brand), fontSize = 17.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
                        Text(
                            stringResource(R.string.about_tagline),
                            color = FnColors.Muted,
                            fontSize = 10.sp,
                            lineHeight = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            stringResource(R.string.about_copyright),
                            color = FnColors.Muted.copy(alpha = 0.72f),
                            fontSize = 9.sp,
                            lineHeight = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                AboutDivider()
                Column(
                    Modifier
                        .weight(1f)
                        .padding(horizontal = 26.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AboutValue(
                        stringResource(R.string.about_version_label),
                        stringResource(
                            R.string.about_version_format,
                            BuildConfig.VERSION_NAME,
                            BuildConfig.VERSION_CODE,
                        ),
                    )
                    AboutValue(stringResource(R.string.about_author_label), stringResource(R.string.about_author))
                    AboutValue(stringResource(R.string.about_github_label), stringResource(R.string.about_github))
                }
                if (container.updateController.enabled) {
                    AboutDivider()
                    Column(
                        Modifier.width(175.dp).padding(start = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text("软件更新", color = FnColors.Muted, fontSize = 12.sp, lineHeight = 14.sp)
                        SettingsActionButton(
                            label = updateButtonLabel(updateState),
                            leading = "↓",
                            enabled = (updateState as? UpdateUiState.Checking)?.source != UpdateCheckSource.Manual,
                            onClick = container.updateController::checkManually,
                            modifier = Modifier
                                .width(128.dp)
                                .height(36.dp)
                                .focusProperties {
                                    up = scanConfigFocus
                                    down = FocusRequester.Cancel
                                    left = FocusRequester.Cancel
                                    right = FocusRequester.Cancel
                                }
                                .focusRequester(updateFocus),
                        )
                    }
                }
                }
            }
        }
    }
    if (scanConfigVisible) {
        ScanConfigDialog(
            preferredPort = pairingPort,
            handler = scanConfigController,
            onDismiss = { scanConfigVisible = false },
        )
    }
}

@Composable
private fun SettingsSection(
    title: String,
    subtitle: String,
    content: @Composable () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(FnColors.Panel, RoundedCornerShape(12.dp))
            .border(0.75.dp, FnColors.Border, RoundedCornerShape(12.dp))
            .padding(horizontal = 22.dp, vertical = 8.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.width(3.dp).height(16.dp).background(FnColors.Coral, RoundedCornerShape(2.dp)))
                Text(title, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
            }
            Text(subtitle, color = FnColors.Muted, fontSize = 11.sp, lineHeight = 14.sp)
        }
        SettingsDivider()
        content()
    }
}

@Composable
private fun SettingsRow(
    label: String,
    hint: String? = null,
    height: androidx.compose.ui.unit.Dp,
    content: @Composable () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = height).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier.width(164.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                label,
                color = FnColors.Text,
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (hint != null) {
                Text(
                    hint,
                    color = FnColors.Muted,
                    fontSize = 10.sp,
                    lineHeight = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Row(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            content()
        }
    }
}

@Composable
private fun SettingsDivider() {
    Box(Modifier.fillMaxWidth().height(0.5.dp).background(FnColors.Divider))
}

@Composable
private fun AboutDivider() {
    Box(Modifier.width(0.5.dp).height(82.dp).background(FnColors.Divider))
}

@Composable
private fun AboutValue(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = FnColors.Muted, fontSize = 12.sp, modifier = Modifier.width(63.dp))
        Text(
            value,
            modifier = Modifier.weight(1f),
            fontSize = 13.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SettingsChoiceButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(18.dp)
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(36.dp),
        shape = ButtonDefaults.shape(shape, shape, shape, shape, shape),
        scale = ButtonDefaults.scale(focusedScale = 1.025f),
        colors = ButtonDefaults.colors(
            containerColor = if (selected) FnColors.Selected else FnColors.Control,
            contentColor = FnColors.Text,
            focusedContainerColor = if (selected) FnColors.SelectedFocused else FnColors.FocusFill,
            focusedContentColor = FnColors.Text,
            pressedContainerColor = FnColors.FocusFill,
            pressedContentColor = FnColors.Text,
            disabledContainerColor = FnColors.Disabled,
            disabledContentColor = FnColors.Muted.copy(alpha = 0.55f),
        ),
        border = ButtonDefaults.border(
            border = Border(
                BorderStroke(if (selected) 1.5.dp else 0.5.dp, if (selected) FnColors.Coral else FnColors.Border),
                shape = shape,
            ),
            focusedBorder = Border(BorderStroke(1.5.dp, FnColors.Coral), shape = shape),
            pressedBorder = Border(BorderStroke(1.5.dp, FnColors.Coral), shape = shape),
        ),
        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 0.dp),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(label, fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
private fun SettingsActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leading: String? = null,
) {
    val shape = RoundedCornerShape(18.dp)
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(34.dp),
        shape = ButtonDefaults.shape(shape, shape, shape, shape, shape),
        scale = ButtonDefaults.scale(focusedScale = 1.025f),
        colors = ButtonDefaults.colors(
            containerColor = FnColors.Control,
            contentColor = FnColors.Text,
            focusedContainerColor = FnColors.Coral,
            focusedContentColor = FnColors.Text,
            pressedContainerColor = FnColors.Coral,
            pressedContentColor = FnColors.Text,
            disabledContainerColor = FnColors.Disabled,
            disabledContentColor = FnColors.Muted,
        ),
        border = ButtonDefaults.border(
            border = Border(BorderStroke(0.5.dp, FnColors.Border), shape = shape),
            focusedBorder = Border(BorderStroke(1.5.dp, FnColors.Coral), shape = shape),
            pressedBorder = Border(BorderStroke(1.5.dp, FnColors.Coral), shape = shape),
        ),
        contentPadding = PaddingValues(0.dp),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (leading != null) Text(leading, fontSize = 16.sp, lineHeight = 16.sp)
                Text(label, fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

@Composable
internal fun SettingsCheckbox(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .width(166.dp)
            .height(34.dp)
            .onFocusChanged { focused = it.isFocused }
            .background(FnColors.Control, RoundedCornerShape(5.dp))
            .border(
                if (focused) 1.5.dp else 0.5.dp,
                if (focused) FnColors.Coral else FnColors.Border,
                RoundedCornerShape(5.dp),
            )
            .toggleable(
                value = selected,
                role = Role.Checkbox,
                onValueChange = { onClick() },
            )
            .semantics { contentDescription = label }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Box(
            Modifier
                .size(16.dp)
                .background(if (selected) FnColors.Warning else Color.Transparent, RoundedCornerShape(2.dp))
                .border(1.5.dp, if (selected) FnColors.Warning else FnColors.Muted, RoundedCornerShape(2.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Text("✓", color = FnColors.CheckText, fontSize = 12.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        Text(label, fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

private fun updateButtonLabel(state: UpdateUiState): String = when (state) {
    is UpdateUiState.Checking -> "正在检查…"
    is UpdateUiState.UpToDate -> "已是最新版本"
    is UpdateUiState.Error -> if (state.manifest == null) "检查失败，重试" else "检查更新"
    else -> "检查更新"
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> "%.1f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
    bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    else -> "%.1f KB".format(bytes / 1024.0)
}

private fun releaseLyricsBackgroundUri(context: Context, uri: String?) {
    if (uri.isNullOrBlank()) return
    if (uri.startsWith("file:")) {
        runCatching { Uri.parse(uri).path?.let { File(it).delete() } }
        return
    }
    runCatching {
        context.contentResolver.releasePersistableUriPermission(
            Uri.parse(uri),
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
    }
}

private fun lyricsBackgroundStatus(uri: String?, url: String?, kind: LyricsBackgroundKind): String = when {
    uri != null && kind == LyricsBackgroundKind.Video -> "当前使用本地视频"
    uri != null -> "当前使用本地图片"
    url != null && kind == LyricsBackgroundKind.Video -> "当前使用网络视频"
    url != null -> "当前使用网络图片"
    else -> "未设置，歌词页显示歌曲封面"
}

private fun backgroundKindFromUrl(url: String): LyricsBackgroundKind {
    val path = url.substringBefore('?').substringBefore('#').lowercase()
    return if (VIDEO_BACKGROUND_EXTENSIONS.any(path::endsWith)) {
        LyricsBackgroundKind.Video
    } else {
        LyricsBackgroundKind.Image
    }
}

private val VIDEO_BACKGROUND_EXTENSIONS = listOf(".mp4", ".m4v", ".mov", ".webm", ".mkv")

private fun backgroundPolicyLabel(policy: LyricsBackgroundPolicy): String = when (policy) {
    LyricsBackgroundPolicy.CoverFirst -> "封面优先"
    LyricsBackgroundPolicy.AlwaysBackground -> "强制背景"
    LyricsBackgroundPolicy.Random -> "随机"
}

private fun customFontStatus(state: CustomFontState): String = when {
    state.fileName == null -> "未设置自定义字体"
    state.valid -> "已加载：${state.fileName}"
    else -> "${state.fileName} 无效，已回落系统字体"
}

private fun normalizedImageUrl(raw: String): String? {
    val trimmed = raw.trim()
    val supported = trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true)
    return trimmed.takeIf { supported }
}

@Composable
private fun EqualizerBandRow(
    frequencyHz: Int,
    gainDb: Float,
    onGainChange: (Float) -> Unit,
    minusFocus: FocusRequester,
    plusFocus: FocusRequester,
    minusUp: FocusRequester,
    minusDown: FocusRequester,
    plusUp: FocusRequester,
    plusDown: FocusRequester,
) {
    Row(
        Modifier.fillMaxWidth().height(44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = if (frequencyHz >= 1000) "${frequencyHz / 1000} kHz" else "${frequencyHz} Hz",
            color = FnColors.Muted,
            fontSize = 12.sp,
            maxLines = 1,
            modifier = Modifier.width(64.dp),
        )
        Box(
            Modifier
                .weight(1f)
                .height(8.dp)
                .clip(CircleShape)
                .background(FnColors.Control),
        ) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterEnd) {
                    if (gainDb < 0f) {
                        Box(
                            Modifier
                                .fillMaxWidth((-gainDb / EQUALIZER_GAIN_MAX).coerceIn(0f, 1f))
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(FnColors.Teal),
                        )
                    }
                }
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                    if (gainDb > 0f) {
                        Box(
                            Modifier
                                .fillMaxWidth((gainDb / EQUALIZER_GAIN_MAX).coerceIn(0f, 1f))
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(FnColors.Coral),
                        )
                    }
                }
            }
            Box(
                Modifier
                    .align(Alignment.Center)
                    .width(2.dp)
                    .height(10.dp)
                    .background(FnColors.Border),
            )
        }
        Text(
            text = "${if (gainDb > 0f) "+" else ""}${"%.1f".format(gainDb)} dB",
            color = if (gainDb > 0f) FnColors.Coral else FnColors.Text,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            textAlign = TextAlign.End,
            modifier = Modifier.width(64.dp),
        )
        EqualizerStepButton(
            label = "−",
            description = "降低 ${frequencyHz} Hz 频段增益",
            enabled = gainDb > EQUALIZER_GAIN_MIN,
            onClick = { onGainChange(gainDb - 1f) },
            modifier = Modifier
                .focusProperties {
                    up = minusUp
                    down = minusDown
                    left = FocusRequester.Cancel
                    right = plusFocus
                }
                .focusRequester(minusFocus),
        )
        EqualizerStepButton(
            label = "+",
            description = "提高 ${frequencyHz} Hz 频段增益",
            enabled = gainDb < EQUALIZER_GAIN_MAX,
            onClick = { onGainChange(gainDb + 1f) },
            modifier = Modifier
                .focusProperties {
                    up = plusUp
                    down = plusDown
                    left = minusFocus
                    right = FocusRequester.Cancel
                }
                .focusRequester(plusFocus),
        )
    }
}

@Composable
private fun EqualizerStepButton(
    label: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(
                when {
                    !enabled -> FnColors.Disabled.copy(alpha = 0.4f)
                    focused -> FnColors.Coral
                    else -> FnColors.Control
                },
            )
            .border(
                if (focused) 1.5.dp else 0.5.dp,
                if (focused) FnColors.Coral else FnColors.Border,
                CircleShape,
            )
            .clickable(enabled = enabled, onClick = onClick)
            .focusable(enabled = enabled)
            .onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = FnColors.Text)
    }
}
