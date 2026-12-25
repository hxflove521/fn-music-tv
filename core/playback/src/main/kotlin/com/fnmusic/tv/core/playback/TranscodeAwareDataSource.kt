package com.fnmusic.tv.core.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
import androidx.media3.datasource.TransferListener
import java.io.ByteArrayOutputStream

private const val HTTP_GONE = 410
private const val MAX_RENEWALS = 2
private const val PEEK_BYTES = 256

/**
 * 让 HLS 转码播放对会话回收免疫。
 *
 * 飞牛服务端在转码会话失效时有两种表现：刚回收时播放列表与分片返回 410 Gone，
 * 彻底清理后则返回 HTTP 200 + `{"code":100005,...}` 的业务错误 JSON。两种情况都要
 * 重新调用 `track/transcode` 申请会话，再重试同一个请求；否则分片会被当成音频数据
 * 解析，抛出 EOFException / ERROR_CODE_IO_BAD_HTTP_STATUS。
 *
 * 因此每个 HLS 请求会先读入少量头部字节判断响应类型：播放列表整体读入内存（通常几 KB），
 * 音频分片只缓存前 [PEEK_BYTES] 字节，之后仍走原始 DataSource 的流式读取。
 */
@androidx.annotation.OptIn(UnstableApi::class)
class TranscodeAwareDataSourceFactory(
    private val delegate: DataSource.Factory,
    private val renewer: TranscodeSessionRenewer = TranscodeSessionRenewalBridge,
) : DataSource.Factory {
    override fun createDataSource(): DataSource = TranscodeAwareDataSource(delegate.createDataSource(), renewer)
}

@androidx.annotation.OptIn(UnstableApi::class)
internal class TranscodeAwareDataSource(
    private val delegate: DataSource,
    private val renewer: TranscodeSessionRenewer,
) : DataSource {
    private var bufferedBody: ByteArray? = null
    private var bufferedPosition = 0

    override fun addTransferListener(transferListener: TransferListener) =
        delegate.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        val guid = hlsTranscodeGuid(dataSpec.uri)
        val playlist = isHlsPlaylistUri(dataSpec.uri)
        var renewals = 0
        while (true) {
            try {
                val length = delegate.open(dataSpec)
                if (guid == null) return length
                val body = if (playlist) readAll() else readPrefix(PEEK_BYTES)
                when {
                    body.isPlaylist() -> {
                        install(body)
                        return body.size.toLong()
                    }
                    body.isApiError() && renewals < MAX_RENEWALS && renewer.renew(guid) -> Unit
                    else -> {
                        // 正常分片：先交出已预读的头部，剩余部分继续流式读取。
                        install(body)
                        return length
                    }
                }
            } catch (cause: InvalidResponseCodeException) {
                if (
                    guid == null ||
                    cause.responseCode != HTTP_GONE ||
                    renewals >= MAX_RENEWALS ||
                    !renewer.renew(guid)
                ) {
                    throw cause
                }
            }
            runCatching { delegate.close() }
            renewals++
        }
    }

    override fun read(buffer: ByteArray, offset: Int, readLength: Int): Int {
        val body = bufferedBody
        if (body != null && bufferedPosition < body.size) {
            val count = readLength.coerceAtMost(body.size - bufferedPosition)
            System.arraycopy(body, bufferedPosition, buffer, offset, count)
            bufferedPosition += count
            return count
        }
        return delegate.read(buffer, offset, readLength)
    }

    override fun getUri(): Uri? = delegate.uri

    override fun getResponseHeaders(): Map<String, List<String>> = delegate.responseHeaders

    override fun close() {
        bufferedBody = null
        bufferedPosition = 0
        runCatching { delegate.close() }
    }

    private fun install(body: ByteArray) {
        bufferedBody = body
        bufferedPosition = 0
    }

    /** 播放列表很小，整体读入内存后再交给 HLS 解析器。 */
    private fun readAll(): ByteArray = readPrefix(Int.MAX_VALUE)

    private fun readPrefix(limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (out.size() < limit) {
            val count = delegate.read(buffer, 0, buffer.size.coerceAtMost(limit - out.size()))
            if (count == C.RESULT_END_OF_INPUT) break
            if (count > 0) out.write(buffer, 0, count)
        }
        return out.toByteArray()
    }

    private fun ByteArray.isPlaylist(): Boolean =
        String(this, Charsets.UTF_8).trimStart().startsWith("#EXTM3U")

    private fun ByteArray.isApiError(): Boolean =
        String(this, Charsets.UTF_8).trimStart().startsWith("{\"code\":")
}
