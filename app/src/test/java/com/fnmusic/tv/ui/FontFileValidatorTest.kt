package com.fnmusic.tv.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FontFileValidatorTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun acceptsTrueTypeAndOpenTypeHeaders() {
        assertNull(FontFileValidator.validate(fontBytes(0x00, 0x01, 0x00, 0x00)))
        assertNull(FontFileValidator.validate(fontBytes('O'.code, 'T'.code, 'T'.code, 'O'.code)))
        assertNull(FontFileValidator.validate(fontBytes('t'.code, 'r'.code, 'u'.code, 'e'.code)))
        assertNull(FontFileValidator.validate(fontBytes('t'.code, 't'.code, 'c'.code, 'f'.code)))
    }

    @Test
    fun rejectsEmptyAndUnsupportedFiles() {
        assertEquals("empty", FontFileValidator.validate(ByteArray(0)))
        assertEquals("unsupported_font", FontFileValidator.validate(ByteArray(32) { 0x5a }))
        assertEquals("unsupported_font", FontFileValidator.validate(fontBytes('R'.code, 'I'.code, 'F'.code, 'F'.code)))
    }

    @Test
    fun rejectsOversizedFontFiles() {
        val bytes = ByteArray((FontFileValidator.MAX_FONT_BYTES + 1).toInt())
        bytes[0] = 0x00
        bytes[1] = 0x01
        assertEquals("too_large", FontFileValidator.validate(bytes))
    }

    @Test
    fun validatesFilesOnDisk() {
        val good = temporaryFolder.newFile("good.ttf").apply {
            writeBytes(fontBytes(0x00, 0x01, 0x00, 0x00))
        }
        assertNull(FontFileValidator.validate(good))

        val bad = temporaryFolder.newFile("bad.ttf").apply {
            writeBytes(ByteArray(16) { 0x11 })
        }
        assertEquals("unsupported_font", FontFileValidator.validate(bad))
        assertEquals("missing", FontFileValidator.validate(File(temporaryFolder.root, "absent.ttf")))
    }

    private fun fontBytes(vararg header: Int): ByteArray {
        val bytes = ByteArray(16)
        header.forEachIndexed { index, value -> bytes[index] = value.toByte() }
        return bytes
    }
}
