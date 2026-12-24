package com.fnmusic.tv.core.data.pairing

/**
 * URL 安全的 Base64（无填充）。配对密钥和手机端载荷都用它编码，避免依赖 API 26 才有的 java.util.Base64。
 */
internal object Base64Url {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    fun encode(bytes: ByteArray): String {
        val builder = StringBuilder((bytes.size + 2) / 3 * 4)
        var index = 0
        while (index < bytes.size) {
            val first = bytes[index].toInt() and 0xff
            val second = if (index + 1 < bytes.size) bytes[index + 1].toInt() and 0xff else 0
            val third = if (index + 2 < bytes.size) bytes[index + 2].toInt() and 0xff else 0
            builder.append(ALPHABET[first ushr 2])
            builder.append(ALPHABET[((first and 0x03) shl 4) or (second ushr 4)])
            if (index + 1 < bytes.size) {
                builder.append(ALPHABET[((second and 0x0f) shl 2) or (third ushr 6)])
            }
            if (index + 2 < bytes.size) {
                builder.append(ALPHABET[third and 0x3f])
            }
            index += 3
        }
        return builder.toString()
    }

    fun decode(text: String): ByteArray? {
        val trimmed = text.trim().trimEnd('=')
        if (trimmed.isEmpty()) return null
        val output = ByteArray(trimmed.length * 3 / 4)
        var buffer = 0
        var bits = 0
        var written = 0
        for (character in trimmed) {
            val value = when (character) {
                '+' -> 62
                '/' -> 63
                else -> ALPHABET.indexOf(character)
            }
            if (value < 0) return null
            buffer = (buffer shl 6) or value
            bits += 6
            if (bits >= 8) {
                bits -= 8
                output[written] = ((buffer ushr bits) and 0xff).toByte()
                written += 1
            }
        }
        return output.copyOf(written)
    }
}
