package com.fnmusic.tv.ui

import android.content.Context
import android.graphics.Typeface
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class CustomFontState(
    val fileName: String? = null,
    val filePath: String? = null,
    val valid: Boolean = false,
)

internal sealed interface FontImportResult {
    data object Ok : FontImportResult

    data class Rejected(val code: String) : FontImportResult
}

/**
 * 自定义歌词字体的落盘与校验。字体文件会被复制到应用私有目录再加载，
 * 不依赖 SAF 授权；每次替换都写入新文件名，避免 Compose 按路径缓存旧字形。
 */
internal class CustomFontStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("custom_font", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(loadState())
    val state: StateFlow<CustomFontState> = _state.asStateFlow()

    @Synchronized
    fun importFont(displayName: String?, bytes: ByteArray): FontImportResult {
        FontFileValidator.validate(bytes)?.let { return FontImportResult.Rejected(it) }
        val directory = fontDirectory()
        val stamp = System.currentTimeMillis()
        val temporary = File(directory, "font_$stamp.tmp")
        return try {
            temporary.writeBytes(bytes)
            if (!typefaceUsable(temporary)) {
                FontImportResult.Rejected("invalid_font")
            } else {
                val stored = File(directory, "font_$stamp.ttf")
                if (!temporary.renameTo(stored)) {
                    temporary.delete()
                    return FontImportResult.Rejected("io_error")
                }
                val previous = prefs.getString(KEY_STORED_FILE, null)
                val name = displayName?.trim()?.takeIf { it.isNotEmpty() } ?: "自定义字体.ttf"
                prefs.edit()
                    .putString(KEY_STORED_FILE, stored.name)
                    .putString(KEY_DISPLAY_NAME, name)
                    .apply()
                if (previous != null && previous != stored.name) {
                    runCatching { File(directory, previous).delete() }
                }
                _state.value = CustomFontState(fileName = name, filePath = stored.absolutePath, valid = true)
                FontImportResult.Ok
            }
        } catch (cause: Exception) {
            runCatching { temporary.delete() }
            FontImportResult.Rejected("io_error")
        }
    }

    @Synchronized
    fun clear() {
        storedFile()?.let { runCatching { it.delete() } }
        prefs.edit().clear().apply()
        _state.value = CustomFontState()
    }

    private fun loadState(): CustomFontState {
        val storedName = prefs.getString(KEY_STORED_FILE, null) ?: return CustomFontState()
        val displayName = prefs.getString(KEY_DISPLAY_NAME, null)
        val file = File(appContext.filesDir, FONT_DIRECTORY).resolve(storedName)
        val valid = FontFileValidator.validate(file) == null && typefaceUsable(file)
        return CustomFontState(
            fileName = displayName,
            filePath = file.absolutePath,
            valid = valid,
        )
    }

    private fun storedFile(): File? {
        val storedName = prefs.getString(KEY_STORED_FILE, null) ?: return null
        return File(appContext.filesDir, FONT_DIRECTORY).resolve(storedName)
    }

    private fun fontDirectory(): File {
        val directory = File(appContext.filesDir, FONT_DIRECTORY)
        if (!directory.isDirectory) directory.mkdirs()
        return directory
    }

    private fun typefaceUsable(file: File): Boolean = runCatching {
        Typeface.createFromFile(file)
    }.getOrNull() != null

    private companion object {
        const val FONT_DIRECTORY = "fonts"
        const val KEY_STORED_FILE = "stored_file"
        const val KEY_DISPLAY_NAME = "display_name"
    }
}
