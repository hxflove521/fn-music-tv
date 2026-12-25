package com.fnmusic.tv.core.data.repository

import com.fnmusic.tv.core.model.Track

private val NATIVE_FORMATS = setOf("mp3", "flac")

/**
 * 与飞牛音乐服务一致的自动转码策略：CUE 分轨与播放器不能原生解码的格式走服务端 MP3/HLS 转码。
 * 格式未知时保持直连，避免误触发转码。
 */
internal fun Track.needsTranscode(): Boolean {
    if (isCue) return true
    val format = audioFormat?.trim()?.lowercase().orEmpty()
    return format.isNotEmpty() && format !in NATIVE_FORMATS
}
