package com.fnmusic.tv.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Text
import com.fnmusic.tv.core.data.scanconfig.ScanConfigHandler
import com.fnmusic.tv.core.data.scanconfig.ScanConfigServer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

private sealed interface ScanConfigDialogState {
    data object Starting : ScanConfigDialogState
    data class Waiting(val url: String, val expiresAtMillis: Long) : ScanConfigDialogState
    data class Failed(val message: String) : ScanConfigDialogState
    data class Closed(val message: String) : ScanConfigDialogState
}

/**
 * 扫码配置弹窗：临时在局域网内监听，二维码链接只在本机内嵌页面打开。
 * 关闭弹窗、手机点“完成”、手机页面卸载或超时都会停止服务并销毁密钥。
 */
@Composable
internal fun ScanConfigDialog(
    preferredPort: Int,
    handler: ScanConfigHandler,
    onDismiss: () -> Unit,
) {
    val events = remember { MutableStateFlow<ScanConfigDialogState>(ScanConfigDialogState.Starting) }
    val state by events.collectAsState()
    val server = remember { ScanConfigServer(preferredPort, handler) }
    val closeFocus = remember { FocusRequester() }
    var remainingSeconds by remember { mutableLongStateOf(0L) }

    DisposableEffect(server) {
        server.onClosed = { reason ->
            events.value = when (reason) {
                ScanConfigServer.CloseReason.Expired ->
                    ScanConfigDialogState.Closed("配置链接已过期，服务已停止。")
                ScanConfigServer.CloseReason.Requested ->
                    ScanConfigDialogState.Closed("手机端已完成配置，服务已停止。")
                ScanConfigServer.CloseReason.Failed ->
                    ScanConfigDialogState.Failed("配置服务已停止，请重试。")
            }
        }
        events.value = when (val result = server.start()) {
            is ScanConfigServer.StartResult.Started ->
                ScanConfigDialogState.Waiting(result.url, result.expiresAtMillis)
            is ScanConfigServer.StartResult.Failed ->
                ScanConfigDialogState.Failed(scanConfigStartFailureMessage(result.reason))
        }
        onDispose { server.close() }
    }

    LaunchedEffect(state) {
        val waiting = state as? ScanConfigDialogState.Waiting ?: return@LaunchedEffect
        while (true) {
            remainingSeconds = ((waiting.expiresAtMillis - System.currentTimeMillis()) / 1000).coerceAtLeast(0L)
            if (remainingSeconds <= 0L) break
            delay(1000)
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.width(640.dp)
                .background(FnColors.Surface, RoundedCornerShape(10.dp))
                .padding(horizontal = 28.dp, vertical = 24.dp)
                .semantics { contentDescription = "扫码配置" },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("扫码配置", fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
            when (val current = state) {
                ScanConfigDialogState.Starting -> {
                    Text("正在准备配置服务…", color = FnColors.Muted, fontSize = 18.sp)
                }
                is ScanConfigDialogState.Failed -> {
                    Text(
                        current.message,
                        color = FnColors.Coral,
                        fontSize = 18.sp,
                        textAlign = TextAlign.Center,
                    )
                }
                is ScanConfigDialogState.Closed -> {
                    Text(
                        current.message,
                        color = FnColors.Warning,
                        fontSize = 18.sp,
                        textAlign = TextAlign.Center,
                    )
                }
                is ScanConfigDialogState.Waiting -> {
                    Text(
                        "手机与电视连接同一局域网，扫描下方二维码后可调整播放样式、歌词字号/字体与背景图。",
                        color = FnColors.Muted,
                        fontSize = 16.sp,
                        textAlign = TextAlign.Center,
                    )
                    val qrSizePx = with(LocalDensity.current) { 300.dp.roundToPx() }
                    val qrBitmap = remember(current.url, qrSizePx) { qrCodeBitmap(current.url, qrSizePx) }
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "扫码配置二维码",
                            modifier = Modifier.size(300.dp),
                            filterQuality = FilterQuality.None,
                        )
                    }
                    Text(
                        current.url.substringBefore('#'),
                        color = FnColors.Muted,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${remainingSeconds} 秒后失效 · 属于一次性临时链接",
                        color = FnColors.Warning,
                        fontSize = 16.sp,
                    )
                }
            }
            Text(
                "手机页面关闭或点击“完成”后，配置服务会立即停止。",
                color = FnColors.Muted,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
            )
            LoginActionButton(
                onClick = onDismiss,
                modifier = Modifier.width(180.dp).height(48.dp).focusRequester(closeFocus),
            ) {
                Text("关闭", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            }
            LaunchedEffect(Unit) { closeFocus.requestFocus() }
        }
    }
}

private fun scanConfigStartFailureMessage(reason: String): String = when (reason) {
    "no_lan_address" -> "电视未连接局域网，请检查网络后重试。"
    "bind_failed" -> "无法开启配置端口，请在设置中更换端口后重试。"
    else -> "配置服务启动失败，请重试。"
}
