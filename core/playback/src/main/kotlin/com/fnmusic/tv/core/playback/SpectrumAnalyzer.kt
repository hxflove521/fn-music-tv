package com.fnmusic.tv.core.playback

import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * 将单声道 PCM 时域采样转换为对数分布的频段能量（0..1），纯 Kotlin 实现以便单元测试。
 * 分析过程复用内部缓冲，避免音频线程频繁分配。
 */
internal class SpectrumAnalyzer(
    private val fftSize: Int = 512,
    private val bandCount: Int = AudioSpectrumSource.BAND_COUNT,
) {
    init {
        require(fftSize > 0 && fftSize and (fftSize - 1) == 0) { "fftSize must be a power of two" }
        require(bandCount > 0)
    }

    private val real = FloatArray(fftSize)
    private val imag = FloatArray(fftSize)
    private val window = FloatArray(fftSize) { index ->
        (0.5 - 0.5 * cos(2.0 * Math.PI * index / (fftSize - 1))).toFloat()
    }
    private val bits = 31 - fftSize.countLeadingZeroBits()
    private val bitReversed = IntArray(fftSize) { index -> reverseBits(index) }
    private val smoothed = FloatArray(bandCount)
    private val target = FloatArray(bandCount)

    /** 分析一窗单声道采样并更新平滑后的频段能量；采样不足时补零。 */
    fun analyze(samples: FloatArray, sampleRateHz: Int): FloatArray {
        if (sampleRateHz <= 0) return reset()
        for (index in 0 until fftSize) {
            val sample = if (index < samples.size) samples[index] else 0f
            val destination = bitReversed[index]
            real[destination] = sample * window[index]
            imag[destination] = 0f
        }
        transform()

        val minFrequency = 45f
        val maxFrequency = minOf(14_000f, sampleRateHz / 2f)
        val ratio = maxFrequency / minFrequency
        val hzPerBin = sampleRateHz.toFloat() / fftSize
        val lastBin = fftSize / 2 - 1
        for (band in 0 until bandCount) {
            val low = minFrequency * ratio.pow(band / bandCount.toFloat())
            val high = minFrequency * ratio.pow((band + 1) / bandCount.toFloat())
            val from = max(1, floor(low / hzPerBin).toInt())
            val to = min(lastBin, max(from, ceil(high / hzPerBin).toInt()))
            var peak = 0f
            for (bin in from..to) {
                val magnitude = hypot(real[bin], imag[bin]) / (fftSize / 2f)
                if (magnitude > peak) peak = magnitude
            }
            // 高频能量天然偏低，做轻微倾斜补偿，并映射到 audible dB 区间。
            val tiltDb = (band / bandCount.toFloat()) * 9f
            val db = 20f * log10(peak + 1e-6f) + tiltDb
            target[band] = ((db + 66f) / 56f).coerceIn(0f, 1f)
        }
        for (band in 0 until bandCount) {
            val previous = smoothed[band]
            val next = target[band]
            smoothed[band] = when {
                next > previous -> previous + (next - previous) * 0.65f
                else -> max(next, previous * 0.84f)
            }
        }
        return smoothed.copyOf()
    }

    fun reset(): FloatArray {
        smoothed.fill(0f)
        return smoothed.copyOf()
    }

    private fun transform() {
        var length = 2
        while (length <= fftSize) {
            val half = length / 2
            val angle = -2.0 * Math.PI / length
            val stepRe = cos(angle).toFloat()
            val stepIm = sin(angle).toFloat()
            var start = 0
            while (start < fftSize) {
                var twiddleRe = 1f
                var twiddleIm = 0f
                for (index in 0 until half) {
                    val even = start + index
                    val odd = even + half
                    val oddRe = real[odd] * twiddleRe - imag[odd] * twiddleIm
                    val oddIm = real[odd] * twiddleIm + imag[odd] * twiddleRe
                    real[odd] = real[even] - oddRe
                    imag[odd] = imag[even] - oddIm
                    real[even] += oddRe
                    imag[even] += oddIm
                    val nextRe = twiddleRe * stepRe - twiddleIm * stepIm
                    twiddleIm = twiddleRe * stepIm + twiddleIm * stepRe
                    twiddleRe = nextRe
                }
                start += length
            }
            length *= 2
        }
    }

    private fun reverseBits(value: Int): Int {
        var result = 0
        var remaining = value
        repeat(bits) {
            result = (result shl 1) or (remaining and 1)
            remaining = remaining shr 1
        }
        return result
    }
}
