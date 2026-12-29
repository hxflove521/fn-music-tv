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
    private val fftSize: Int = 2048,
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
    private val bandDb = FloatArray(bandCount)
    private var referenceDb = MIN_REFERENCE_DB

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
        var loudestDb = -120f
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
            // 高频能量天然偏低，做轻微倾斜补偿后记录 dB；随后按当前帧最强频段自动归一化。
            val tiltDb = (band / bandCount.toFloat()) * 4f
            val db = 20f * log10(peak + 1e-6f) + tiltDb
            bandDb[band] = db
            if (db > loudestDb) loudestDb = db
        }
        // 自动增益：以当前帧最强频段为参考，并对参考值做慢速平滑，避免整体忽高忽低；
        // 向下保留 36dB 动态范围，静音时门限压到 0。
        val clampedReference = loudestDb.coerceIn(MIN_REFERENCE_DB, MAX_REFERENCE_DB)
        referenceDb = when {
            referenceDb <= MIN_REFERENCE_DB -> clampedReference
            clampedReference > referenceDb -> referenceDb + (clampedReference - referenceDb) * 0.30f
            else -> referenceDb + (clampedReference - referenceDb) * 0.08f
        }
        for (band in 0 until bandCount) {
            target[band] = ((bandDb[band] - (referenceDb - DYNAMIC_RANGE_DB)) / DYNAMIC_RANGE_DB)
                .coerceIn(0f, 1f)
        }
        for (band in 0 until bandCount) {
            val previous = smoothed[band]
            val next = target[band]
            // 放慢起落速度：上升约 0.28、回落约 0.88，避免柱形高频抖动晃眼。
            smoothed[band] = when {
                next > previous -> previous + (next - previous) * 0.28f
                else -> max(next, previous * 0.88f)
            }
        }
        return smoothed.copyOf()
    }

    fun reset(): FloatArray {
        smoothed.fill(0f)
        referenceDb = MIN_REFERENCE_DB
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

    private companion object {
        const val DYNAMIC_RANGE_DB = 36f
        const val MIN_REFERENCE_DB = -42f
        const val MAX_REFERENCE_DB = -12f
    }
}
