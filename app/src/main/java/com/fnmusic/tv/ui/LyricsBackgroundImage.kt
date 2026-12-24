package com.fnmusic.tv.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.ImageDecoder
import android.graphics.Movie
import android.graphics.PixelFormat
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.view.ViewGroup
import android.widget.ImageView
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

internal sealed interface LyricsBackgroundSource {
    val key: String

    data class Local(val uri: String) : LyricsBackgroundSource {
        override val key: String get() = "local:$uri"
    }

    data class Remote(val url: String) : LyricsBackgroundSource {
        override val key: String get() = "remote:$url"
    }
}

private const val MAX_BACKGROUND_BYTES = 24L * 1024L * 1024L

/** 私有目录里保留最近几份背景文件，避免淘汰仍在被动画线程读取的那一份。 */
private const val BACKGROUND_DIRECTORY = "lyrics-background"
private const val MAX_RETAINED_BACKGROUND_FILES = 4

/**
 * 全屏背景只需覆盖电视画面，解码边长压到 1280 可显著降低动图每帧的像素内存
 * （2048 边长单帧约 16 MB，1280 边长约 3.7 MB）。
 */
private const val BACKGROUND_MAX_EDGE = 1_280

private val backgroundHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
}

/**
 * Renders a user supplied lyrics background. Static bitmaps and animated formats (GIF, animated
 * WebP) are both supported: animated drawables keep playing while the view is visible.
 * 解码或绘制失败时通过 [fallback] 回落到歌曲封面。
 */
@Composable
internal fun LyricsBackgroundImage(
    source: LyricsBackgroundSource,
    modifier: Modifier = Modifier,
    fallback: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    val drawable by produceState<Drawable?>(initialValue = null, source.key) {
        value = withContext(Dispatchers.IO) {
            runCatching { loadBackgroundDrawable(context, source) }.getOrNull()
        }
    }
    val loaded = drawable
    if (loaded == null) {
        fallback()
        return
    }
    AndroidView(
        factory = { viewContext ->
            ImageView(viewContext).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                scaleType = ImageView.ScaleType.CENTER_CROP
            }
        },
        modifier = modifier,
        update = { view ->
            if (view.drawable !== loaded) {
                runCatching { view.setImageDrawable(loaded) }
                // loaded 可能是 GuardedDrawable 包装层，必须通过包装层启动内部动图。
                loaded.startAnimationIfNeeded()
            }
        },
    )
    DisposableEffect(loaded) {
        onDispose { loaded.stopAnimationIfNeeded() }
    }
}

private fun Drawable.startAnimationIfNeeded() {
    when (this) {
        is GuardedDrawable -> startAnimation()
        is AnimatedImageDrawable -> runCatching { start() }
    }
}

private fun Drawable.stopAnimationIfNeeded() {
    when (this) {
        is GuardedDrawable -> stopAnimation()
        is AnimatedImageDrawable -> runCatching { stop() }
    }
}

private fun loadBackgroundDrawable(context: Context, source: LyricsBackgroundSource): Drawable? {
    val bytes = readBackgroundBytes(context, source)?.takeIf { it.isNotEmpty() } ?: return null
    val file = runCatching { writeBackgroundFile(context, source, bytes) }.getOrNull()
    return decodeBackgroundDrawable(context, bytes, file)
}

/**
 * 把背景写到应用私有目录，供 `ImageDecoder.createSource(File)` 使用。
 *
 * Android 9 上 `ImageDecoder.createSource(ByteBuffer)` 的 native `ByteArrayStream` 会在 hwui 的
 * AnimatedImageThread 解码后续帧时通过 JNI 回读字节，该固件上直接 `Failed to get JNIEnv` 并
 * SIGABRT（native abort，Java try/catch 无法捕获）。改用文件描述符源可完全绕开这条路径。
 */
private fun writeBackgroundFile(
    context: Context,
    source: LyricsBackgroundSource,
    bytes: ByteArray,
): File {
    val directory = File(context.filesDir, BACKGROUND_DIRECTORY).apply { mkdirs() }
    val digest = MessageDigest.getInstance("SHA-256").digest(source.key.toByteArray(Charsets.UTF_8))
    val name = digest.joinToString("") { "%02x".format(it) } + ".img"
    val file = File(directory, name)
    if (!file.exists() || file.length() != bytes.size.toLong()) {
        val temp = File(directory, "$name.tmp")
        temp.writeBytes(bytes)
        if (file.exists()) file.delete()
        check(temp.renameTo(file)) { "failed to persist lyrics background" }
    }
    pruneBackgroundFiles(directory, keep = file)
    return file
}

private fun pruneBackgroundFiles(directory: File, keep: File) {
    val stale = directory.listFiles()
        ?.filter { it.isFile && it != keep && !it.name.endsWith(".tmp") }
        ?.sortedByDescending(File::lastModified)
        ?.drop(MAX_RETAINED_BACKGROUND_FILES - 1)
        .orEmpty()
    stale.forEach { it.delete() }
}

private fun readBackgroundBytes(context: Context, source: LyricsBackgroundSource): ByteArray? =
    when (source) {
        is LyricsBackgroundSource.Local ->
            context.contentResolver.openInputStream(Uri.parse(source.uri))?.use { stream ->
                stream.readCapped()
            }
        is LyricsBackgroundSource.Remote -> {
            val request = Request.Builder().url(source.url).get().build()
            backgroundHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                response.body?.byteStream()?.use { stream -> stream.readCapped() }
            }
        }
    }

private fun InputStream.readCapped(): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    var total = 0L
    while (true) {
        val read = read(buffer)
        if (read <= 0) break
        total += read
        check(total <= MAX_BACKGROUND_BYTES) { "background image exceeds the size limit" }
        output.write(buffer, 0, read)
    }
    return output.toByteArray()
}

private fun decodeBackgroundDrawable(context: Context, bytes: ByteArray, file: File?): Drawable? {
    // 只使用文件源解码动图；ByteBuffer 源在 Android 9 上会在 hwui 动画线程 native abort。
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && file != null) {
        decodePlatformDrawable(context, file, bytes)?.let { return it }
    }
    decodeMovieDrawable(context, bytes)?.let { return it }
    val bitmap = decodeStaticBitmap(bytes) ?: return null
    return BitmapDrawable(context.resources, bitmap)
}

/**
 * 平台解码路径。动图的每一帧都会按 [BACKGROUND_MAX_EDGE] 缩放后再解码，并强制使用软件位图 +
 * 低内存帧缓存策略；绘制阶段由 [GuardedDrawable] 兜底，异常时退回静态首帧。
 */
@RequiresApi(Build.VERSION_CODES.P)
private fun decodePlatformDrawable(context: Context, file: File, bytes: ByteArray): Drawable? {
    val decoded = runCatching {
        ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)) { decoder, info, _ ->
            val width = info.size.width
            val height = info.size.height
            val longestEdge = maxOf(width, height)
            if (longestEdge > BACKGROUND_MAX_EDGE && width > 0 && height > 0) {
                val scale = BACKGROUND_MAX_EDGE.toFloat() / longestEdge
                decoder.setTargetSize(
                    (width * scale).roundToInt().coerceAtLeast(1),
                    (height * scale).roundToInt().coerceAtLeast(1),
                )
            }
            // 软件位图可避免 Compose 把 AndroidView 绘制到软件画布时对硬件位图的限制。
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE)
            // 低内存策略只保留极少量已解码帧，避免大尺寸 GIF 的帧缓存吃满电视堆内存。
            decoder.setMemorySizePolicy(ImageDecoder.MEMORY_POLICY_LOW_RAM)
        }
    }.getOrNull() ?: return null
    if (decoded !is AnimatedImageDrawable) return decoded
    decoded.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
    val staticFrame = runCatching {
        decodeStaticBitmap(bytes)?.let { BitmapDrawable(context.resources, it) }
    }.getOrNull()
    return GuardedDrawable(decoded, staticFrame)
}

private fun decodeMovieDrawable(context: Context, bytes: ByteArray): Drawable? {
    val movie = runCatching { Movie.decodeByteArray(bytes, 0, bytes.size) }.getOrNull() ?: return null
    if (movie.duration() <= 0) return null
    // Movie 无法在解码阶段缩放，尺寸过大时直接放弃动图，交给静态首帧降级。
    if (maxOf(movie.width(), movie.height()) > BACKGROUND_MAX_EDGE) return null
    val staticFrame = runCatching {
        decodeStaticBitmap(bytes)?.let { BitmapDrawable(context.resources, it) }
    }.getOrNull()
    return GuardedDrawable(MovieDrawable(movie), staticFrame)
}

private fun decodeStaticBitmap(bytes: ByteArray): android.graphics.Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sampleSize = 1
    while (maxOf(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) > BACKGROUND_MAX_EDGE) {
        sampleSize *= 2
    }
    BitmapFactory.decodeByteArray(
        bytes,
        0,
        bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sampleSize },
    )
}.getOrNull()

/**
 * Legacy GIF playback for API levels without [AnimatedImageDrawable]; frames are advanced from the
 * wall clock and the drawable invalidates itself while it is being drawn.
 */
@Suppress("DEPRECATION")
private class MovieDrawable(private val movie: Movie) : Drawable() {
    private var startedAtMs = 0L
    private var visible = true
    private var failed = false

    override fun draw(canvas: Canvas) {
        if (failed) return
        try {
            drawFrame(canvas)
        } catch (_: Throwable) {
            // 损坏或超大 GIF 在解码/绘制单帧时可能抛错，停止播放而不是让渲染线程崩溃。
            failed = true
        }
    }

    private fun drawFrame(canvas: Canvas) {
        val bounds = bounds
        if (bounds.isEmpty) return
        val movieWidth = movie.width().coerceAtLeast(1)
        val movieHeight = movie.height().coerceAtLeast(1)
        val now = SystemClock.uptimeMillis()
        if (startedAtMs == 0L) startedAtMs = now
        val durationMs = movie.duration().takeIf { it > 0 } ?: 1_000
        movie.setTime(((now - startedAtMs) % durationMs).toInt())
        val scale = maxOf(
            bounds.width().toFloat() / movieWidth,
            bounds.height().toFloat() / movieHeight,
        )
        val save = canvas.save()
        canvas.clipRect(bounds)
        canvas.translate(
            bounds.left + (bounds.width() - movieWidth * scale) / 2f,
            bounds.top + (bounds.height() - movieHeight * scale) / 2f,
        )
        canvas.scale(scale, scale)
        movie.draw(canvas, 0f, 0f)
        canvas.restoreToCount(save)
        if (visible) invalidateSelf()
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    override fun getIntrinsicWidth(): Int = movie.width()

    override fun getIntrinsicHeight(): Int = movie.height()

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun setVisible(visible: Boolean, restart: Boolean): Boolean {
        this.visible = visible
        if (visible) invalidateSelf()
        return true
    }
}

/**
 * 动图保护层：绘制异常时停掉动画并退回静态首帧；静态首帧也失败则停止绘制，
 * 避免异常从 Compose/ImageView 的渲染路径抛出导致进程崩溃。
 */
internal class GuardedDrawable(
    private val primary: Drawable,
    private val fallback: Drawable?,
) : Drawable() {
    private var degraded = false
    private var failed = false

    internal val isDisabled: Boolean get() = failed

    private fun active(): Drawable? = if (degraded) fallback else primary

    /**
     * Drawable.setCallback 是 final，包装层无法 override；在宿主设置完回调后手动转发给内部动图，
     * 否则 AnimatedImageDrawable 收不到 invalidateSelf/scheduleSelf，动画停在第一帧。
     */
    internal fun syncHostCallback() {
        val host = callback ?: return
        if (primary.callback !== host) primary.callback = host
        if (fallback != null && fallback.callback !== host) fallback.callback = host
    }

    internal fun startAnimation() {
        syncHostCallback()
        (primary as? AnimatedImageDrawable)?.let { runCatching { it.start() } }
    }

    internal fun stopAnimation() {
        (primary as? AnimatedImageDrawable)?.let { runCatching { it.stop() } }
    }

    override fun draw(canvas: Canvas) {
        if (failed) return
        syncHostCallback()
        val drawable = active()
        if (drawable == null) {
            failed = true
            return
        }
        drawable.setBounds(bounds)
        try {
            drawable.draw(canvas)
        } catch (_: Throwable) {
            if (degraded) {
                failed = true
            } else {
                degraded = true
                (primary as? AnimatedImageDrawable)?.let { runCatching { it.stop() } }
                invalidateSelf()
            }
        }
    }

    override fun getIntrinsicWidth(): Int = (active() ?: primary).intrinsicWidth

    override fun getIntrinsicHeight(): Int = (active() ?: primary).intrinsicHeight

    override fun setAlpha(alpha: Int) {
        primary.alpha = alpha
        fallback?.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        primary.colorFilter = colorFilter
        fallback?.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun setVisible(visible: Boolean, restart: Boolean): Boolean {
        val primaryChanged = primary.setVisible(visible, restart)
        val fallbackChanged = fallback?.setVisible(visible, restart) ?: false
        syncHostCallback()
        return primaryChanged || fallbackChanged
    }

    override fun isStateful(): Boolean = true
}
