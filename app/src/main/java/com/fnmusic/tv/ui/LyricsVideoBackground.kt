package com.fnmusic.tv.ui

import android.graphics.Matrix
import android.net.Uri
import android.view.TextureView
import android.view.View
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlin.math.max
import kotlinx.coroutines.delay

internal sealed interface LyricsVideoSource {
    val key: String
    val uri: String

    data class Local(override val uri: String) : LyricsVideoSource {
        override val key: String get() = "video-local:$uri"
    }

    data class Remote(override val uri: String) : LyricsVideoSource {
        override val key: String get() = "video-remote:$uri"
    }
}

/**
 * 全屏歌词的视频背景：静音、循环、短边铺满裁切。
 *
 * 解码器只在本组件进入组合时创建，离开歌词页立即 release；地址切换以 [LyricsVideoSource.key]
 * 为键重建播放器。任何准备/解码失败都通过 [fallback] 回落到歌曲封面。
 *
 * 使用 [TextureView] 而不是 SurfaceView：SurfaceView 独立窗口层会盖住 Compose 的歌词与渐变遮罩，
 * 且无法参与 Compose 的裁剪；TextureView 通过 Matrix 实现等比铺满。
 */
@OptIn(UnstableApi::class)
@Composable
internal fun LyricsVideoBackground(
    source: LyricsVideoSource,
    modifier: Modifier = Modifier,
    fallback: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    var failed by remember(source.key) { mutableStateOf(false) }
    if (failed) {
        fallback()
        return
    }
    val player = remember(source.key) {
        ExoPlayer.Builder(context).build().apply {
            volume = 0f
            repeatMode = Player.REPEAT_MODE_ONE
            setMediaItem(MediaItem.fromUri(Uri.parse(source.uri)))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                failed = true
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> player.pause()
                Lifecycle.Event.ON_START -> player.play()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // 网络地址长时间无法准备时按失败处理，避免一直停在空背景。
    LaunchedEffect(player) {
        delay(VIDEO_PREPARE_TIMEOUT_MILLIS)
        if (!failed && player.playbackState != Player.STATE_READY) failed = true
    }
    Box(modifier) {
        // 首帧到达前用歌曲封面垫底，避免切歌/加载瞬间黑屏。
        fallback()
        VideoSurface(player = player, modifier = Modifier.fillMaxSize())
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoSurface(player: Player, modifier: Modifier = Modifier) {
    var videoWidth by remember { mutableIntStateOf(0) }
    var videoHeight by remember { mutableIntStateOf(0) }
    var layoutWidth by remember { mutableIntStateOf(0) }
    var layoutHeight by remember { mutableIntStateOf(0) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                videoWidth = videoSize.width
                videoHeight = videoSize.height
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    // 在组合作用域读取尺寸状态，尺寸变化时触发重组，让下面的 update 重新计算铺满矩阵。
    val targetWidth = videoWidth
    val targetHeight = videoHeight
    val measured = layoutWidth > 0 && layoutHeight > 0
    AndroidView(
        factory = { viewContext ->
            TextureView(viewContext).apply {
                isFocusable = false
                isClickable = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
        },
        modifier = modifier.onSizeChanged { size ->
            layoutWidth = size.width
            layoutHeight = size.height
        },
        update = { view ->
            player.setVideoTextureView(view)
            if (measured) applyFillTransform(view, targetWidth, targetHeight)
        },
    )
}

private fun applyFillTransform(view: TextureView, videoWidth: Int, videoHeight: Int) {
    if (videoWidth <= 0 || videoHeight <= 0 || view.width <= 0 || view.height <= 0) return
    val scale = max(
        view.width.toFloat() / videoWidth,
        view.height.toFloat() / videoHeight,
    )
    val matrix = Matrix().apply {
        setScale(
            scale * videoWidth / view.width,
            scale * videoHeight / view.height,
            view.width / 2f,
            view.height / 2f,
        )
    }
    view.setTransform(matrix)
}

private const val VIDEO_PREPARE_TIMEOUT_MILLIS = 20_000L
