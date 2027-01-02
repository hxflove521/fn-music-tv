package com.fnmusic.tv.core.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class EqualizerAudioProcessorTest {
    @Before fun setUp() {
        EqualizerState.setGains(FloatArray(5))
    }

    @Test
    fun `processor accepts pcm formats and rejects encoded audio`() {
        val processor = EqualizerAudioProcessor()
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
    fun `flat gains pass pcm through unchanged`() {
        val processor = EqualizerAudioProcessor()
        processor.configure(AudioProcessor.AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT))
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        val input = sinePcm16(frames = 1024, sampleRate = 44_100, frequencyHz = 230f, channels = 2)
        val expected = ByteArray(input.remaining()).also { input.duplicate().get(it) }

        processor.queueInput(input)

        val output = processor.getOutput()
        assertArrayEquals(expected, ByteArray(output.remaining()).also { output.get(it) })
    }

    @Test
    fun `boosting band changes audio and flat resets to passthrough`() {
        val processor = EqualizerAudioProcessor()
        processor.configure(AudioProcessor.AudioFormat(44_100, 1, C.ENCODING_PCM_16BIT))
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        val input = sinePcm16(frames = 4096, sampleRate = 44_100, frequencyHz = 230f, channels = 1)
        val original = ByteArray(input.remaining()).also { input.duplicate().get(it) }

        EqualizerState.setGains(floatArrayOf(0f, 12f, 0f, 0f, 0f))
        processor.queueInput(input.duplicate().apply { rewind() })
        val boostedOutput = processor.getOutput()
        val boosted = ByteArray(boostedOutput.remaining()).also { boostedOutput.get(it) }
        assertTrue("boosted signal should differ", !original.contentEquals(boosted))
        assertTrue("boosted signal should be louder", averageMagnitude(boosted) > averageMagnitude(original))

        EqualizerState.setGains(FloatArray(5))
        processor.queueInput(sinePcm16(frames = 4096, sampleRate = 44_100, frequencyHz = 230f, channels = 1))
        val restoredOutput = processor.getOutput()
        val restored = ByteArray(restoredOutput.remaining()).also { restoredOutput.get(it) }
        assertArrayEquals(original, restored)
    }

    @Test
    fun `supports float pcm without producing non finite samples`() {
        val processor = EqualizerAudioProcessor()
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        EqualizerState.setGains(floatArrayOf(8f, 4f, 0f, 4f, 8f))
        val input = ByteBuffer.allocate(1024 * 2 * 4).order(ByteOrder.LITTLE_ENDIAN)
        repeat(1024 * 2) { index ->
            input.putFloat((0.5f * sin(2.0 * Math.PI * 440 * (index / 2) / 48_000.0)).toFloat())
        }
        input.flip()

        processor.queueInput(input)
        val output = processor.getOutput()
        assertEquals(input.limit(), output.remaining())
        val view = output.order(ByteOrder.LITTLE_ENDIAN)
        while (view.hasRemaining()) {
            val sample = view.float
            assertTrue(sample.isFinite())
            assertTrue("sample=$sample", abs(sample) <= 1f)
        }
    }

    private fun sinePcm16(frames: Int, sampleRate: Int, frequencyHz: Float, channels: Int): ByteBuffer {
        val buffer = ByteBuffer.allocate(frames * channels * 2).order(ByteOrder.LITTLE_ENDIAN)
        repeat(frames) { frame ->
            val value = (16_000f * sin(2.0 * Math.PI * frequencyHz * frame / sampleRate)).toInt().toShort()
            repeat(channels) { buffer.putShort(value) }
        }
        buffer.flip()
        return buffer
    }

    private fun averageMagnitude(pcm: ByteArray): Float {
        val view = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
        var total = 0f
        var count = 0
        while (view.remaining() >= 2) {
            total += abs(view.short / 32768f)
            count++
        }
        return total / count
    }
}
