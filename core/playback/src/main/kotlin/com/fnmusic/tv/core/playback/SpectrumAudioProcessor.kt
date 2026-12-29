package com.fnmusic.tv.core.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer

/**
 * 透传式音频处理器：不修改任何 PCM 数据，只在数据经过音频输出管线时采样并计算频谱。
 * 相比系统 Visualizer，无需录音权限，对本地文件与 HLS 转码流都有效。
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal class SpectrumAudioProcessor(
    private val analyzer: SpectrumAnalyzer = SpectrumAnalyzer(),
    private val clockNanos: () -> Long = System::nanoTime,
) : BaseAudioProcessor() {
    private val ring = FloatArray(WINDOW_SIZE)
    private val ordered = FloatArray(WINDOW_SIZE)
    private var writePosition = 0
    private var filled = 0
    private var lastPublishNanos = 0L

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
            else -> return
        }
        if (channels <= 0) return
        val source = inputBuffer.duplicate()
        val frameBytes = bytesPerSample * channels
        val frames = source.remaining() / frameBytes
        for (frame in 0 until frames) {
            var mono = 0f
            repeat(channels) { _ ->
                mono += when (format.encoding) {
                    C.ENCODING_PCM_16BIT -> source.short / 32768f
                    else -> source.float
                }
            }
            ring[writePosition] = mono / channels
            writePosition = (writePosition + 1) % WINDOW_SIZE
            if (filled < WINDOW_SIZE) filled++
            if (filled == WINDOW_SIZE) {
                val now = clockNanos()
                if (now - lastPublishNanos >= PUBLISH_INTERVAL_NANOS) {
                    lastPublishNanos = now
                    for (index in 0 until WINDOW_SIZE) {
                        ordered[index] = ring[(writePosition + index) % WINDOW_SIZE]
                    }
                    AudioSpectrumSource.publish(analyzer.analyze(ordered, format.sampleRate))
                }
            }
        }
        // 采样只读取副本，必须把原始 PCM 数据原样写入输出，否则音频管线会静音。
        // 先复制并消费输入，再写入输出，避免与管线复用的 DirectByteBuffer 别名冲突。
        val pcm = ByteArray(inputBuffer.remaining())
        inputBuffer.get(pcm)
        val output = replaceOutputBuffer(pcm.size)
        output.put(pcm)
        output.flip()
    }

    override fun onQueueEndOfStream() = clearWindow()

    override fun onFlush(metadata: AudioProcessor.StreamMetadata) = clearWindow()

    override fun onReset() = clearWindow()

    private fun clearWindow() {
        writePosition = 0
        filled = 0
        lastPublishNanos = 0L
        ring.fill(0f)
        ordered.fill(0f)
        analyzer.reset()
        AudioSpectrumSource.clear()
    }

    private companion object {
        const val WINDOW_SIZE = 2048
        const val PUBLISH_INTERVAL_NANOS = 28_000_000L
    }
}
