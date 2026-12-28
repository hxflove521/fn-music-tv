package com.fnmusic.tv.core.playback

/**
 * 播放服务与界面同处一个进程，音频管线将实时频谱发布到这里，界面按帧读取。
 * 使用不可变快照，避免跨线程共享可变数组。
 */
object AudioSpectrumSource {
    const val BAND_COUNT = 32

    @Volatile
    private var snapshot: FloatArray = FloatArray(BAND_COUNT)

    @Volatile
    private var updatedAtMs: Long = 0L

    fun publish(levels: FloatArray) {
        snapshot = levels.copyOf(BAND_COUNT)
        updatedAtMs = System.currentTimeMillis()
    }

    fun snapshot(): FloatArray = snapshot.copyOf()

    fun clear() {
        snapshot = FloatArray(BAND_COUNT)
        updatedAtMs = 0L
    }

    fun isRecent(maxAgeMs: Long = 500L): Boolean =
        updatedAtMs > 0L && System.currentTimeMillis() - updatedAtMs <= maxAgeMs
}
