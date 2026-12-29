package com.fnmusic.tv.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.fnmusic.tv.core.model.preferences.AudioSpectrumBarWidth
import com.fnmusic.tv.core.model.preferences.AudioSpectrumColorMode
import com.fnmusic.tv.core.model.preferences.AudioSpectrumStyle
import com.fnmusic.tv.core.playback.AudioSpectrumSource
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

internal val spectrumOpacityChoices = listOf(20, 40, 60, 80, 100)
internal val spectrumBarWidthChoices = AudioSpectrumBarWidth.entries

internal fun spectrumStyleLabel(style: AudioSpectrumStyle): String = when (style) {
    AudioSpectrumStyle.Off -> "关闭"
    AudioSpectrumStyle.Bars -> "律动柱"
    AudioSpectrumStyle.Mirror -> "镜像柱"
    AudioSpectrumStyle.Wave -> "流动波"
    AudioSpectrumStyle.Radial -> "环形光环"
}

internal fun spectrumStyleDescription(style: AudioSpectrumStyle): String =
    "音频频谱：${spectrumStyleLabel(style)}"

internal fun spectrumColorModeLabel(mode: AudioSpectrumColorMode): String = when (mode) {
    AudioSpectrumColorMode.Theme -> "主题色"
    AudioSpectrumColorMode.Dynamic -> "动态彩色"
}

internal fun spectrumBarWidthLabel(width: AudioSpectrumBarWidth): String = when (width) {
    AudioSpectrumBarWidth.Thin -> "细"
    AudioSpectrumBarWidth.Medium -> "标准"
    AudioSpectrumBarWidth.Thick -> "粗"
}

private data class SpectrumFrame(
    val levels: FloatArray = FloatArray(AudioSpectrumSource.BAND_COUNT),
)

private class SpectrumPainting(
    private val levels: FloatArray,
    private val accent: Color,
    private val alpha: Float,
    private val dynamic: Boolean,
) {
    val bandCount: Int get() = levels.size
    val baseAlpha: Float get() = alpha
    val isDynamic: Boolean get() = dynamic

    fun rawLevel(index: Int): Float = levels[index.coerceIn(0, bandCount - 1)]

    /**
     * 绘制高度：真实频段能量叠加钟形包络，中频最高、两端渐低。
     * 真实音乐能量多集中在中低频，直接画平直频谱两端参差；包络只做视觉塑形，不改变分析数据。
     */
    fun level(index: Int): Float {
        val clamped = index.coerceIn(0, bandCount - 1)
        val position = (clamped + 0.5f) / bandCount
        val bell = sin(Math.PI * position).toFloat().coerceAtLeast(0f).pow(0.65f)
        return levels[clamped] * (0.22f + 0.78f * bell)
    }

    fun colorAt(index: Int, count: Int, valueShift: Float = 0f, extraAlpha: Float = 1f): Color {
        val fraction = (index.toFloat() / count.coerceAtLeast(1)).coerceIn(0f, 1f)
        return if (dynamic) {
            // 色相沿频段从冷到暖（蓝→青→绿→黄→红），能量只调饱和度与明度，避免整屏乱闪。
            val energy = level(index.coerceIn(0, bandCount - 1))
            val hue = (215f - fraction * 215f + 360f) % 360f
            Color.hsv(
                hue = hue,
                saturation = (0.62f + energy * 0.26f).coerceIn(0f, 1f),
                value = (0.72f + energy * 0.28f + valueShift).coerceIn(0.2f, 1f),
                alpha = alpha * extraAlpha,
            )
        } else {
            lerp(accent, FnColors.Coral, fraction * 0.45f).copy(alpha = alpha * extraAlpha)
        }
    }

    fun horizontalRainbow(steps: Int = 8, extraAlpha: Float = 1f): List<Color> =
        (0..steps).map { colorAt(it, steps, extraAlpha = extraAlpha) }
}

/**
 * 从播放音频管线读取实时频段能量并绘制。纯装饰组件，不参与焦点导航。
 * [dynamicColor] 为 true 时按频段与能量显示彩色；[opacity] 为百分比（20-100）。
 */
@Composable
internal fun AudioSpectrumVisualizer(
    style: AudioSpectrumStyle,
    accent: Color,
    colorMode: AudioSpectrumColorMode,
    opacity: Int,
    barWidth: AudioSpectrumBarWidth,
    playing: Boolean,
    modifier: Modifier = Modifier,
) {
    if (style == AudioSpectrumStyle.Off) return
    var frame by remember { mutableStateOf(SpectrumFrame()) }
    LaunchedEffect(playing) {
        while (true) {
            val source = AudioSpectrumSource.snapshot()
            frame = SpectrumFrame(if (playing && AudioSpectrumSource.isRecent()) source else FloatArray(source.size))
            delay(33)
        }
    }
    val painting = SpectrumPainting(
        levels = frame.levels,
        accent = accent,
        alpha = (opacity / 100f).coerceIn(0.2f, 1f),
        dynamic = colorMode == AudioSpectrumColorMode.Dynamic,
    )
    val widthDp = barWidth.widthDp
    val fill = barWidth.fillFraction
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            when (style) {
                AudioSpectrumStyle.Off -> Unit
                AudioSpectrumStyle.Bars -> drawBars(painting, fill)
                AudioSpectrumStyle.Mirror -> drawMirrorBars(painting, fill)
                AudioSpectrumStyle.Wave -> drawWave(painting, widthDp)
                AudioSpectrumStyle.Radial -> drawRadial(painting, widthDp)
            }
        }
    }
}

private fun DrawScope.barMetrics(count: Int, fillFraction: Float): Pair<Float, Float> {
    val slot = size.width / count
    val width = (slot * fillFraction).coerceAtLeast(1f)
    return slot to width
}

private fun DrawScope.drawBars(painting: SpectrumPainting, fill: Float) {
    val count = painting.bandCount
    val (slot, barWidth) = barMetrics(count, fill)
    for (index in 0 until count) {
        val height = (painting.level(index) * size.height).coerceAtLeast(2.dp.toPx())
        val top = size.height - height
        val left = index * slot + (slot - barWidth) / 2f
        val brush = Brush.verticalGradient(
            colors = listOf(
                painting.colorAt(index, count, valueShift = -0.25f),
                painting.colorAt(index, count),
            ),
            startY = top,
            endY = size.height,
        )
        drawRoundRect(
            brush = brush,
            topLeft = Offset(left, top),
            size = Size(barWidth, height),
            cornerRadius = CornerRadius(barWidth / 2f),
        )
    }
}

private fun DrawScope.drawMirrorBars(painting: SpectrumPainting, fill: Float) {
    val count = painting.bandCount
    val (slot, barWidth) = barMetrics(count, fill)
    val halfHeight = size.height / 2f
    for (index in 0 until count) {
        val height = (painting.level(index) * halfHeight * 0.94f).coerceAtLeast(2.dp.toPx())
        val left = index * slot + (slot - barWidth) / 2f
        val brush = Brush.verticalGradient(
            colors = listOf(
                painting.colorAt(index, count, valueShift = -0.2f),
                painting.colorAt(index, count),
                painting.colorAt(index, count, valueShift = -0.2f),
            ),
            startY = 0f,
            endY = size.height,
        )
        drawRoundRect(
            brush = brush,
            topLeft = Offset(left, halfHeight - height),
            size = Size(barWidth, height * 2f),
            cornerRadius = CornerRadius(barWidth / 2f),
        )
    }
    drawLine(
        color = Color.White.copy(alpha = 0.18f * painting.baseAlpha),
        start = Offset(0f, halfHeight),
        end = Offset(size.width, halfHeight),
        strokeWidth = 0.75.dp.toPx(),
    )
}

private fun DrawScope.drawWave(painting: SpectrumPainting, widthDp: Int) {
    val count = painting.bandCount
    val centerY = size.height / 2f
    val stepX = size.width / (count - 1)
    fun upperY(index: Int): Float = centerY - amplitude(painting.level(index), centerY)
    fun lowerY(index: Int): Float = centerY + amplitude(painting.level(index), centerY)
    val fill = Path().apply {
        moveTo(0f, upperY(0))
        for (index in 1 until count) lineTo(index * stepX, upperY(index))
        for (index in count - 1 downTo 0) lineTo(index * stepX, lowerY(index))
        close()
    }
    val fillBrush = if (painting.isDynamic) {
        Brush.horizontalGradient(painting.horizontalRainbow(extraAlpha = 0.65f))
    } else {
        Brush.verticalGradient(
            colors = listOf(
                painting.colorAt(0, 1, extraAlpha = 0.55f),
                painting.colorAt(count - 1, 1, extraAlpha = 0.30f),
                painting.colorAt(0, 1, extraAlpha = 0.55f),
            ),
            startY = 0f,
            endY = size.height,
        )
    }
    drawPath(path = fill, brush = fillBrush)
    val outline = Path().apply {
        moveTo(0f, upperY(0))
        for (index in 1 until count) lineTo(index * stepX, upperY(index))
    }
    drawPath(
        path = outline,
        brush = Brush.horizontalGradient(painting.horizontalRainbow()),
        style = Stroke(
            width = (widthDp * 0.25f).dp.toPx().coerceIn(1.dp.toPx(), 4.dp.toPx()),
            cap = StrokeCap.Round,
        ),
    )
    drawLine(
        color = Color.White.copy(alpha = 0.13f * painting.baseAlpha),
        start = Offset(0f, centerY),
        end = Offset(size.width, centerY),
        strokeWidth = 0.75.dp.toPx(),
    )
}

private fun DrawScope.amplitude(level: Float, centerY: Float): Float =
    (level * centerY * 0.92f).coerceAtLeast(1.5.dp.toPx())

private fun DrawScope.drawRadial(painting: SpectrumPainting, widthDp: Int) {
    val center = Offset(size.width / 2f, size.height / 2f)
    val radius = minOf(size.width, size.height) * 0.27f
    val maxLength = minOf(size.width, size.height) * 0.21f
    drawCircle(
        color = Color.White.copy(alpha = 0.14f * painting.baseAlpha),
        radius = radius,
        center = center,
        style = Stroke(width = 1.dp.toPx()),
    )
    val count = painting.bandCount
    val brush = if (painting.isDynamic) {
        Brush.sweepGradient(painting.horizontalRainbow())
    } else {
        Brush.radialGradient(
            colors = listOf(
                painting.colorAt(0, 1),
                painting.colorAt(count - 1, 1),
            ),
            center = center,
            radius = radius + maxLength,
        )
    }
    val strokeWidth = (widthDp * 0.45f).dp.toPx().coerceIn(1.5.dp.toPx(), 6.dp.toPx())
    for (index in 0 until count) {
        val angle = -Math.PI / 2 + index * (Math.PI * 2 / count)
        val cos = cos(angle).toFloat()
        val sin = sin(angle).toFloat()
        val length = (painting.rawLevel(index) * maxLength).coerceAtLeast(1.5.dp.toPx())
        drawLine(
            brush = brush,
            start = Offset(center.x + cos * radius, center.y + sin * radius),
            end = Offset(center.x + cos * (radius + length), center.y + sin * (radius + length)),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round,
        )
    }
}
