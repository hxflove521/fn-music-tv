package com.fnmusic.tv.core.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SpectrumAudioProcessorTest {
    @Before fun setUp() {
        AudioSpectrumSource.clear()
    }

    @Test
    fun `processor passes through pcm formats and ignores encoded audio`() {
        val processor = SpectrumAudioProcessor()
        val pcm16 = AudioProcessor.AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT)
        val pcmFloat = AudioProcessor.AudioFormat(48_000, 1, C.ENCODING_PCM_FLOAT)
        val encoded = AudioProcessor.AudioFormat(44_100, 2, C.ENCODING_AC3)

        assertEquals(pcm16, processor.configure(pcm16))
        assertTrue(processor.isActive)
        assertEquals(pcmFloat, processor.configure(pcmFloat))
        assertTrue(processor.isActive)
        assertEquals(AudioProcessor.AudioFormat.NOT_SET, processor.configure(encoded))
        assertFalse(processor.isActive)
    }

    @Test
    fun `queue input passes pcm audio through unchanged and publishes spectrum`() {
        var now = 100_000_000L
        val processor = SpectrumAudioProcessor(clockNanos = { now })
        processor.configure(AudioProcessor.AudioFormat(44_100, 1, C.ENCODING_PCM_16BIT))
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)

        val buffer = ByteBuffer.allocate(2048 * 2)
            .order(ByteOrder.nativeOrder())
            .apply {
                repeat(2048) { index ->
                    val value = 20_000 * sin(2.0 * Math.PI * 440 * index / 44_100)
                    putShort(value.toInt().toShort())
                }
                flip()
            }
        val expected = ByteArray(buffer.remaining()).also { buffer.duplicate().get(it) }

        processor.queueInput(buffer)

        assertEquals(buffer.limit(), buffer.position())
        val output = processor.getOutput()
        assertTrue(output.hasRemaining())
        assertArrayEquals(expected, ByteArray(output.remaining()).also { output.get(it) })
        assertTrue(AudioSpectrumSource.isRecent())
        val peak = AudioSpectrumSource.snapshot().maxOrNull()!!
        assertTrue("peak=$peak", peak > 0.15f)

        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        assertFalse(AudioSpectrumSource.isRecent())
        assertTrue(AudioSpectrumSource.snapshot().all { it == 0f })
    }

    @Test
    fun `throttles spectrum publication to avoid excessive updates`() {
        var now = 100_000_000L
        val processor = SpectrumAudioProcessor(clockNanos = { now })
        processor.configure(AudioProcessor.AudioFormat(44_100, 1, C.ENCODING_PCM_16BIT))
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        val buffer = pcm16Silence(2048)

        processor.queueInput(buffer.duplicate().apply { rewind() })
        assertTrue(AudioSpectrumSource.isRecent())

        AudioSpectrumSource.clear()
        processor.queueInput(buffer.duplicate().apply { rewind() })
        assertFalse(AudioSpectrumSource.isRecent())

        now += 30_000_000L
        processor.queueInput(buffer.duplicate().apply { rewind() })
        assertTrue(AudioSpectrumSource.isRecent())
    }

    private fun pcm16Silence(frames: Int): ByteBuffer {
        val buffer = ByteBuffer.allocate(frames * 2).order(ByteOrder.nativeOrder())
        repeat(frames) { buffer.putShort(0) }
        buffer.flip()
        return buffer
    }
}
