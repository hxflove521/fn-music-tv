package com.fnmusic.tv.core.playback

import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpectrumAnalyzerTest {
    @Test
    fun `silence produces zero bands`() {
        val analyzer = SpectrumAnalyzer()
        val levels = analyzer.analyze(FloatArray(512), 44_100)

        assertEquals(AudioSpectrumSource.BAND_COUNT, levels.size)
        assertTrue(levels.all { it == 0f })
    }

    @Test
    fun `low tone concentrates energy in corresponding low bands`() {
        val analyzer = SpectrumAnalyzer()
        val samples = sineWave(frequencyHz = 440f, sampleRateHz = 44_100)
        var levels = FloatArray(AudioSpectrumSource.BAND_COUNT)
        repeat(8) { levels = analyzer.analyze(samples, 44_100) }

        val peakBand = levels.indices.maxByOrNull { levels[it] }!!
        assertTrue("peak band was $peakBand", peakBand in 24..27)
        assertTrue(levels[peakBand] > 0.5f)
        assertTrue(levels.sliceArray(48..63).maxOrNull()!! < 0.2f)
    }

    @Test
    fun `high tone concentrates energy in corresponding high bands`() {
        val analyzer = SpectrumAnalyzer()
        val samples = sineWave(frequencyHz = 5_000f, sampleRateHz = 44_100)
        var levels = FloatArray(AudioSpectrumSource.BAND_COUNT)
        repeat(8) { levels = analyzer.analyze(samples, 44_100) }

        val peakBand = levels.indices.maxByOrNull { levels[it] }!!
        assertTrue("peak band was $peakBand", peakBand in 50..54)
        assertTrue(levels[peakBand] > 0.5f)
        assertTrue(levels.sliceArray(0..17).maxOrNull()!! < 0.2f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `fft size must be a power of two`() {
        SpectrumAnalyzer(fftSize = 500)
    }

    private fun sineWave(frequencyHz: Float, sampleRateHz: Int, size: Int = 2048): FloatArray =
        FloatArray(size) { index ->
            0.6f * sin(2.0 * Math.PI * frequencyHz * index / sampleRateHz).toFloat()
        }
}
