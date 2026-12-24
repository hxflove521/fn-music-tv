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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import com.fnmusic.tv.core.data.pairing.LanPairingServer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

private sealed interface PairingDialogState {
    data object Starting : PairingDialogState
    data class Waiting(val url: String, val expiresAtMillis: Long) : PairingDialogState
    data class Failed(val message: String) : PairingDialogState
}

/**
 * 扫码登录对话框：临时在局域网内监听，二维码里的链接只在本机内嵌页面打开。
 * 关闭弹窗即停止监听并销毁密钥。
 */
@Composable
internal fun LoginPairingDialog(
    preferredPort: Int,
    onDismiss: () -> Unit,
    onCredentials: (String, CharArray, CharArray) -> Unit,
) {
    val events = remember { MutableStateFlow<PairingDialogState>(PairingDialogState.Starting) }
    val state by events.collectAsState()
    val currentOnCredentials by rememberUpdatedState(onCredentials)
    val mainScope = rememberCoroutineScope()
    val server = remember { LanPairingServer(preferredPort) }
    val closeFocus = remember { FocusRequester() }
    var remainingSeconds by remember { mutableLongStateOf(0L) }

    DisposableEffect(server) {
        server.onCredentials = { credentials ->
            mainScope.launch {
                currentOnCredentials(credentials.username, credentials.password, credentials.accessCode)
            }
        }
        server.onClosed = { reason ->
            when (reason) {
                LanPairingServer.CloseReason.Expired ->
                    events.value = PairingDialogState.Failed("配对已过期，请重新扫码。")
                LanPairingServer.CloseReason.Failed ->
                    events.value = PairingDialogState.Failed("配对服务已停止，请重新扫码。")
                else -> Unit
            }
        }
        events.value = when (val result = server.start()) {
            is LanPairingServer.StartResult.Started ->
                PairingDialogState.Waiting(result.url, result.expiresAtMillis)
            is LanPairingServer.StartResult.Failed ->
                PairingDialogState.Failed(pairingStartFailureMessage(result.reason))
        }
        onDispose { server.close() }
    }

    LaunchedEffect(state) {
        val waiting = state as? PairingDialogState.Waiting ?: return@LaunchedEffect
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
                .semantics { contentDescription = "手机扫码登录" },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("手机扫码登录", fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
            when (val current = state) {
                PairingDialogState.Starting -> {
                    Text("正在准备配对…", color = FnColors.Muted, fontSize = 18.sp)
                }
                is PairingDialogState.Failed -> {
                    Text(
                        current.message,
                        color = FnColors.Coral,
                        fontSize = 18.sp,
                        textAlign = TextAlign.Center,
                    )
                }
                is PairingDialogState.Waiting -> {
                    Text(
                        "手机与电视连接同一局域网，扫描下方二维码后输入账号密码。",
                        color = FnColors.Muted,
                        fontSize = 16.sp,
                        textAlign = TextAlign.Center,
                    )
                    val qrSizePx = with(LocalDensity.current) { 300.dp.roundToPx() }
                    val qrBitmap = remember(current.url, qrSizePx) { qrCodeBitmap(current.url, qrSizePx) }
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "配对二维码",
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
                        "${remainingSeconds} 秒后失效 · 仅可使用一次",
                        color = FnColors.Warning,
                        fontSize = 16.sp,
                    )
                }
            }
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

private fun pairingStartFailureMessage(reason: String): String = when (reason) {
    "no_lan_address" -> "电视未连接局域网，请检查网络后重试。"
    "bind_failed" -> "无法开启配对端口，请在设置中更换端口后重试。"
    else -> "配对服务启动失败，请重试。"
}
