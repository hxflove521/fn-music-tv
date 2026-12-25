package com.fnmusic.tv.core.playback

import android.net.Uri
import java.util.concurrent.ConcurrentHashMap

/**
 * 重新向服务端申请某首歌的 HLS 转码会话。
 *
 * 飞牛音乐的转码会话会在空闲一段时间后自行回收，回收后播放列表与分片请求会返回
 * 410 Gone（更早则会返回业务码 100005 resource not found）。播放器在读取分片时遇到
 * 这种情况需要重新调用 `track/transcode` 才能继续，参考实现也是靠 renew 处理 410。
 */
fun interface TranscodeSessionRenewer {
    /** @return 服务端是否已重新准备好该曲目的 HLS 播放列表。 */
    fun renew(guid: String): Boolean
}

/**
 * 连接播放服务（MediaSessionService）与应用层数据仓库的桥。服务与界面在同一进程，
 * 由应用启动时注册；未注册时续期请求会被安全地忽略。
 */
object TranscodeSessionRenewalBridge : TranscodeSessionRenewer {
    private const val RENEW_COOLDOWN_MS = 2_000L

    @Volatile
    private var target: TranscodeSessionRenewer? = null
    private val renewedAt = ConcurrentHashMap<String, Long>()

    fun register(renewer: TranscodeSessionRenewer?) {
        target = renewer
        if (renewer == null) renewedAt.clear()
    }

    override fun renew(guid: String): Boolean {
        val now = System.currentTimeMillis()
        val last = renewedAt[guid] ?: 0L
        // 多个分片可能同时 410，短时间内只向服务端重新申请一次。
        if (now - last < RENEW_COOLDOWN_MS) return true
        val delegate = target ?: return false
        val renewed = runCatching { delegate.renew(guid) }.getOrDefault(false)
        if (renewed) renewedAt[guid] = now
        return renewed
    }
}

/** 从 `/.../track/hls/<guid>/preset.m3u8` 或分片地址中取出曲目 guid。 */
internal fun hlsTranscodeGuid(uri: Uri?): String? {
    val path = uri?.path ?: return null
    val marker = "/track/hls/"
    val start = path.indexOf(marker)
    if (start < 0) return null
    return path.substring(start + marker.length).substringBefore('/').takeIf(String::isNotBlank)
}

internal fun isHlsPlaylistUri(uri: Uri?): Boolean =
    uri?.path?.endsWith(".m3u8", ignoreCase = true) == true
