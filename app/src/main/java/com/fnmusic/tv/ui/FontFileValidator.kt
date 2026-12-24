package com.fnmusic.tv.ui

import java.io.File
import java.io.RandomAccessFile

/**
 * 字体文件的最小校验：大小上限 + sfnt 魔数。
 * 手机上传、电视本地选择与启动恢复都会先过这一层，避免把随机文件当字体加载。
 */
internal object FontFileValidator {
    const val MAX_FONT_BYTES: Long = 12L * 1024L * 1024L
    private const val HEADER_BYTES = 12

    fun validate(bytes: ByteArray): String? {
        if (bytes.isEmpty()) return "empty"
        if (bytes.size > MAX_FONT_BYTES) return "too_large"
        return if (hasSfntHeader(bytes)) null else "unsupported_font"
    }

    fun validate(file: File): String? {
        if (!file.isFile) return "missing"
        if (file.length() <= 0L) return "empty"
        if (file.length() > MAX_FONT_BYTES) return "too_large"
        val header = runCatching {
            RandomAccessFile(file, "r").use { handle ->
                val buffer = ByteArray(minOf(HEADER_BYTES.toLong(), handle.length()).toInt())
                handle.readFully(buffer)
                buffer
            }
        }.getOrNull() ?: return "unsupported_font"
        return if (hasSfntHeader(header)) null else "unsupported_font"
    }

    private fun hasSfntHeader(bytes: ByteArray): Boolean {
        if (bytes.size < HEADER_BYTES) return false
        if (bytes[0] == 0.toByte() && bytes[1] == 1.toByte() &&
            bytes[2] == 0.toByte() && bytes[3] == 0.toByte()
        ) {
            return true
        }
        val tag = String(bytes, 0, 4, Charsets.US_ASCII)
        return tag == "OTTO" || tag == "true" || tag == "ttcf"
    }
}
