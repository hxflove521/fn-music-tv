package com.fnmusic.tv.core.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.fnmusic.tv.core.model.preferences.EQUALIZER_BAND_COUNT
import com.fnmusic.tv.core.model.preferences.EQUALIZER_BAND_FREQUENCIES_HZ
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 全局均衡器增益状态；由应用层在偏好变化时写入，播放服务内的 [EqualizerAudioProcessor] 实时读取。
 * 播放服务与应用同进程，无需重启播放即可生效。
 */
object EqualizerState {
    private const val DEFAULT_VERSION = 0L

    @Volatile
    private var gains: FloatArray = FloatArray(EQUALIZER_BAND_COUNT)

    @Volatile
    private var version: Long = DEFAULT_VERSION

    fun currentGains(): FloatArray = gains.copyOf()

    fun stateVersion(): Long = version

    fun setGains(values: FloatArray) {
        if (values.size != EQUALIZER_BAND_COUNT) return
        gains = values.copyOf()
        version++
    }
}

/**
 * 5 段 peek EQ 音频处理器（60 / 230 / 910 / 3600 / 14000 Hz，±12 dB）。
 * 支持 16-bit 与 float PCM；全 0 dB 时直通，避免不必要的运算与音质损失。
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal class EqualizerAudioProcessor : BaseAudioProcessor() {
    private var filters: Array<Array<PeakingFilter>> = emptyArray()
    private var appliedVersion = -1L
    private var appliedSampleRate = 0
    private var bypass = true
    private var threadLock = Any()

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT,
            C.ENCODING_PCM_FLOAT,
            -> inputAudioFormat
            else -> AudioProcessor.AudioFormat.NOT_SET
        }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val format = inputAudioFormat
        val channels = format.channelCount
        val bytesPerSample = when (format.encoding) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_FLOAT -> 4
            else -> {
                val pcm = ByteArray(inputBuffer.remaining())
                inputBuffer.get(pcm)
                val output = replaceOutputBuffer(pcm.size)
                output.put(pcm)
                output.flip()
                return
            }
        }
        if (channels <= 0) return
        ensureCoefficients(format.sampleRate, channels)

        // 使用独立副本处理，避免与管线复用的 DirectByteBuffer 别名冲突。
        val pcm = ByteArray(inputBuffer.remaining())
        inputBuffer.get(pcm)
        if (!bypass) {
            val view = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
            val frames = pcm.size / (bytesPerSample * channels)
            val is16Bit = format.encoding == C.ENCODING_PCM_16BIT
            for (frame in 0 until frames) {
                var offset = frame * bytesPerSample * channels
                repeat(channels) { channel ->
                    val bandFilters = filters[channel]
                    var sample = if (is16Bit) {
                        view.getShort(offset) / 32768f
                    } else {
                        view.getFloat(offset)
                    }
                    for (band in bandFilters.indices) {
                        sample = bandFilters[band].process(sample)
                    }
                    sample = sample.coerceIn(-1f, 1f)
                    if (is16Bit) {
                        view.putShort(offset, (sample * 32767f).roundToInt().toShort())
                    } else {
                        view.putFloat(offset, sample)
                    }
                    offset += bytesPerSample
                }
            }
        }
        val output = replaceOutputBuffer(pcm.size)
        output.put(pcm)
        output.flip()
    }

    private fun ensureCoefficients(sampleRate: Int, channels: Int) {
        if (appliedVersion == EqualizerState.stateVersion() &&
            appliedSampleRate == sampleRate &&
            filters.size == channels
        ) {
            return
        }
        synchronized(threadLock) {
            val version = EqualizerState.stateVersion()
            if (appliedVersion == version && appliedSampleRate == sampleRate && filters.size == channels) {
                return
            }
            val gains = EqualizerState.currentGains()
            bypass = gains.none { abs(it) > 0.01f }
            if (filters.size != channels) {
                filters = Array(channels) { Array(EQUALIZER_BAND_COUNT) { PeakingFilter() } }
            }
            for (channel in filters.indices) {
                for (band in 0 until EQUALIZER_BAND_COUNT) {
                    filters[channel][band].configure(
                        sampleRate = sampleRate,
                        frequencyHz = EQUALIZER_BAND_FREQUENCIES_HZ[band].toFloat(),
                        gainDb = gains[band],
                    )
                }
            }
            appliedVersion = version
            appliedSampleRate = sampleRate
        }
    }

    override fun onQueueEndOfStream() = resetFilters()

    override fun onFlush(metadata: AudioProcessor.StreamMetadata) = resetFilters()

    override fun onReset() {
        resetFilters()
        appliedVersion = -1L
        appliedSampleRate = 0
    }

    private fun resetFilters() {
        filters.forEach { channel -> channel.forEach(PeakingFilter::reset) }
    }
}

/** RBJ cookbook peaking EQ 双二阶滤波器（Transposed Direct Form II）。 */
private class PeakingFilter {
    private var b0 = 1f
    private var b1 = 0f
    private var b2 = 0f
    private var a1 = 0f
    private var a2 = 0f
    private var z1 = 0f
    private var z2 = 0f
    private var active = false

    fun configure(sampleRate: Int, frequencyHz: Float, gainDb: Float) {
        active = abs(gainDb) > 0.01f && frequencyHz < sampleRate * 0.45f
        if (!active) {
            b0 = 1f; b1 = 0f; b2 = 0f; a1 = 0f; a2 = 0f
            reset()
            return
        }
        val omega = 2.0 * Math.PI * frequencyHz / sampleRate
        val alpha = sin(omega) / (2.0 * 1.0)
        val cosOmega = cos(omega)
        val a = 10.0.pow(gainDb / 40.0)
        val a0 = 1.0 + alpha / a
        b0 = ((1.0 + alpha * a) / a0).toFloat()
        b1 = ((-2.0 * cosOmega) / a0).toFloat()
        b2 = ((1.0 - alpha * a) / a0).toFloat()
        a1 = ((-2.0 * cosOmega) / a0).toFloat()
        a2 = ((1.0 - alpha / a) / a0).toFloat()
    }

    fun process(input: Float): Float {
        if (!active) return input
        val output = b0 * input + z1
        z1 = b1 * input - a1 * output + z2
        z2 = b2 * input - a2 * output
        return output
    }

    fun reset() {
        z1 = 0f
        z2 = 0f
    }
}
