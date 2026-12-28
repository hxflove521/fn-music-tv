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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.fnmusic.tv.core.playback.AudioSpectrumSource
import com.fnmusic.tv.core.model.preferences.AudioSpectrumStyle
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

internal fun spectrumStyleLabel(style: AudioSpectrumStyle): String = when (style) {
    AudioSpectrumStyle.Off -> "关闭"
    AudioSpectrumStyle.Bars -> "律动柱"
    AudioSpectrumStyle.Mirror -> "镜像柱"
    AudioSpectrumStyle.Wave -> "流动波"
    AudioSpectrumStyle.Radial -> "环形光环"
}

internal fun spectrumStyleDescription(style: AudioSpectrumStyle): String =
    "音频频谱：${spectrumStyleLabel(style)}"

/**
 * 从播放音频管线读取实时频段能量并绘制。纯装饰组件，不参与焦点导航。
 */
@Composable
internal fun AudioSpectrumVisualizer(
    style: AudioSpectrumStyle,
    accent: Color,
    playing: Boolean,
    modifier: Modifier = Modifier,
) {
    if (style == AudioSpectrumStyle.Off) return
    var levels by remember { mutableStateOf(FloatArray(AudioSpectrumSource.BAND_COUNT)) }
    LaunchedEffect(playing) {
        while (true) {
            val source = AudioSpectrumSource.snapshot()
            val alive = playing && AudioSpectrumSource.isRecent()
            val next = levels.copyOf()
            for (index in next.indices) {
                val target = if (alive) source[index] else 0f
                next[index] = if (target > next[index]) {
                    next[index] + (target - next[index]) * 0.65f
                } else {
                    max(target, next[index] * 0.82f)
                }
            }
            levels = next
            delay(33)
        }
    }
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            when (style) {
                AudioSpectrumStyle.Off -> Unit
                AudioSpectrumStyle.Bars -> drawBars(levels, accent)
                AudioSpectrumStyle.Mirror -> drawMirrorBars(levels, accent)
                AudioSpectrumStyle.Wave -> drawWave(levels, accent)
                AudioSpectrumStyle.Radial -> drawRadial(levels, accent)
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBars(levels: FloatArray, accent: Color) {
    val count = levels.size
    val gap = 3.dp.toPx()
    val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(1f)
    val brush = Brush.verticalGradient(
        colors = listOf(accent, FnColors.Coral),
        startY = 0f,
        endY = size.height,
    )
    for (index in 0 until count) {
        val height = (levels[index] * size.height).coerceAtLeast(2.dp.toPx())
        val x = index * (barWidth + gap)
        drawRoundRect(
            brush = brush,
            topLeft = Offset(x, size.height - height),
            size = Size(barWidth, height),
            cornerRadius = CornerRadius(barWidth / 2f),
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMirrorBars(levels: FloatArray, accent: Color) {
    val count = levels.size
    val gap = 3.dp.toPx()
    val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(1f)
    val halfHeight = size.height / 2f
    val brush = Brush.verticalGradient(
        colors = listOf(accent, FnColors.Coral, accent),
        startY = 0f,
        endY = size.height,
    )
    for (index in 0 until count) {
        val height = (levels[index] * halfHeight * 0.94f).coerceAtLeast(2.dp.toPx())
        val x = index * (barWidth + gap)
        drawRoundRect(
            brush = brush,
            topLeft = Offset(x, halfHeight - height),
            size = Size(barWidth, height * 2f),
            cornerRadius = CornerRadius(barWidth / 2f),
        )
    }
    drawLine(
        color = Color.White.copy(alpha = 0.18f),
        start = Offset(0f, halfHeight),
        end = Offset(size.width, halfHeight),
        strokeWidth = 0.75.dp.toPx(),
    )
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawWave(levels: FloatArray, accent: Color) {
    val count = levels.size
    val centerY = size.height / 2f
    val stepX = size.width / (count - 1)
    val fill = Path().apply {
        moveTo(0f, centerY - amplitude(levels[0], centerY))
        for (index in 1 until count) {
            lineTo(index * stepX, centerY - amplitude(levels[index], centerY))
        }
        for (index in count - 1 downTo 0) {
            lineTo(index * stepX, centerY + amplitude(levels[index], centerY))
        }
        close()
    }
    drawPath(
        path = fill,
        brush = Brush.verticalGradient(
            colors = listOf(accent.copy(alpha = 0.55f), FnColors.Coral.copy(alpha = 0.30f), accent.copy(alpha = 0.55f)),
            startY = 0f,
            endY = size.height,
        ),
    )
    val outline = Path().apply {
        moveTo(0f, centerY - amplitude(levels[0], centerY))
        for (index in 1 until count) {
            lineTo(index * stepX, centerY - amplitude(levels[index], centerY))
        }
    }
    drawPath(path = outline, color = FnColors.Coral, style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round))
    drawLine(
        color = Color.White.copy(alpha = 0.13f),
        start = Offset(0f, centerY),
        end = Offset(size.width, centerY),
        strokeWidth = 0.75.dp.toPx(),
    )
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.amplitude(level: Float, centerY: Float): Float =
    (level * centerY * 0.92f).coerceAtLeast(1.5.dp.toPx())

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawRadial(levels: FloatArray, accent: Color) {
    val center = Offset(size.width / 2f, size.height / 2f)
    val radius = minOf(size.width, size.height) * 0.27f
    val maxLength = minOf(size.width, size.height) * 0.21f
    drawCircle(
        color = Color.White.copy(alpha = 0.14f),
        radius = radius,
        center = center,
        style = Stroke(width = 1.dp.toPx()),
    )
    val count = levels.size
    val brush = Brush.radialGradient(
        colors = listOf(FnColors.Coral, accent),
        center = center,
        radius = radius + maxLength,
    )
    for (index in 0 until count) {
        val angle = -Math.PI / 2 + index * (Math.PI * 2 / count)
        val cos = cos(angle).toFloat()
        val sin = sin(angle).toFloat()
        val length = (levels[index] * maxLength).coerceAtLeast(1.5.dp.toPx())
        drawLine(
            brush = brush,
            start = Offset(center.x + cos * radius, center.y + sin * radius),
            end = Offset(center.x + cos * (radius + length), center.y + sin * (radius + length)),
            strokeWidth = 2.5.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}
