package com.fnmusic.tv.core.data.scanconfig

import com.fnmusic.tv.core.data.pairing.Base64Url
import com.fnmusic.tv.core.data.pairing.defaultLanAddress
import com.fnmusic.tv.core.model.PlayerStyle
import com.fnmusic.tv.core.model.preferences.AppThemeMode
import com.fnmusic.tv.core.model.preferences.AudioSpectrumBarWidth
import com.fnmusic.tv.core.model.preferences.AudioSpectrumColorMode
import com.fnmusic.tv.core.model.preferences.AudioSpectrumStyle
import com.fnmusic.tv.core.model.preferences.FontScope
import com.fnmusic.tv.core.model.preferences.SPECTRUM_OPACITY_MAX
import com.fnmusic.tv.core.model.preferences.SPECTRUM_OPACITY_MIN
import com.fnmusic.tv.core.model.preferences.HomeEntry
import com.fnmusic.tv.core.model.preferences.HomeSection
import com.fnmusic.tv.core.model.preferences.LyricsBackgroundKind
import com.fnmusic.tv.core.model.preferences.LyricsBackgroundPolicy
import com.fnmusic.tv.core.model.preferences.LyricsFontFamily
import com.fnmusic.tv.core.model.preferences.LyricsFontSize
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/**
 * 电视端临时配置服务：手机扫码打开内嵌页面，调整播放样式、歌词外观以及字体/背景图。
 *
 * 安全约定：
 * - 密钥只出现在二维码链接的 URL fragment 里，浏览器不会随请求行发送，电视端因此看不到明文密钥。
 * - 页面发起的每个 /api 请求都携带 X-Config-Key 头，服务端做常量时间比较；错误次数超限立即停止。
 * - 只绑定局域网地址，5 分钟后自动关闭；页面关闭或点“完成”也会主动停止并销毁密钥。
 */
class ScanConfigServer(
    private val preferredPort: Int,
    private val handler: ScanConfigHandler,
    private val ttlMillis: Long = DEFAULT_SCAN_CONFIG_TTL_MILLIS,
    private val random: SecureRandom = SecureRandom(),
    private val clock: () -> Long = System::currentTimeMillis,
    private val lanAddressProvider: () -> String? = ::defaultLanAddress,
) {
    sealed interface StartResult {
        data class Started(
            val url: String,
            val port: Int,
            val fallbackPort: Boolean,
            val expiresAtMillis: Long,
        ) : StartResult

        data class Failed(val reason: String) : StartResult
    }

    enum class CloseReason { Requested, Expired, Failed }

    var onClosed: ((CloseReason) -> Unit)? = null

    private val started = AtomicBoolean(false)
    private val closed = AtomicBoolean(false)
    private val failureLock = Any()
    private var failedAttempts = 0

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var secretKey: ByteArray? = null

    @Volatile
    var expiresAtMillis: Long = 0L
        private set

    fun start(): StartResult {
        if (!started.compareAndSet(false, true)) return StartResult.Failed("already_started")
        val host = lanAddressProvider()
        if (host.isNullOrBlank()) {
            shutdown(CloseReason.Failed, notify = false)
            return StartResult.Failed("no_lan_address")
        }
        val bound = bindSocket(host)
        if (bound == null) {
            shutdown(CloseReason.Failed, notify = false)
            return StartResult.Failed("bind_failed")
        }
        val socket = bound.first
        serverSocket = socket
        val key = ByteArray(KEY_BYTES).also(random::nextBytes)
        secretKey = key
        expiresAtMillis = clock() + ttlMillis
        val url = "http://$host:${socket.localPort}/#" + Base64Url.encode(key)
        thread(isDaemon = true, name = "fn-scan-config") { acceptLoop(socket) }
        return StartResult.Started(url, socket.localPort, bound.second, expiresAtMillis)
    }

    fun close(reason: CloseReason = CloseReason.Requested) {
        shutdown(reason, notify = true)
    }

    /**
     * 只绑定到二维码里使用的局域网地址，不监听其他网卡（如蜂窝或虚拟网卡）。
     */
    private fun bindSocket(host: String): Pair<ServerSocket, Boolean>? {
        if (preferredPort in MIN_PORT..MAX_PORT) {
            runCatching { ServerSocket().apply { bind(InetSocketAddress(host, preferredPort), BACKLOG) } }
                .onSuccess { return it to false }
        }
        return runCatching { ServerSocket().apply { bind(InetSocketAddress(host, 0), BACKLOG) } }
            .getOrNull()
            ?.let { it to true }
    }

    private fun acceptLoop(socket: ServerSocket) {
        runCatching { socket.soTimeout = ACCEPT_TIMEOUT_MILLIS }
        try {
            while (!closed.get()) {
                if (clock() >= expiresAtMillis) {
                    shutdown(CloseReason.Expired, notify = true)
                    return
                }
                val client = try {
                    socket.accept()
                } catch (timeout: SocketTimeoutException) {
                    continue
                }
                try {
                    handle(client)
                } catch (cause: IOException) {
                    // 手机端提前断开或请求不完整，继续等待下一次请求。
                } finally {
                    runCatching { client.close() }
                }
            }
        } catch (cause: Exception) {
            if (!closed.get()) shutdown(CloseReason.Failed, notify = true)
        }
    }

    private fun handle(client: Socket) {
        client.soTimeout = CLIENT_TIMEOUT_MILLIS
        val input = client.getInputStream().buffered()
        val requestLine = readAsciiLine(input)
        val parts = requestLine?.split(' ')
        if (parts == null || parts.size < 2) {
            respondJson(client, STATUS_BAD_REQUEST, errorJson("bad_request"))
            return
        }
        val method = parts[0].uppercase()
        val target = parts[1]
        val path = target.substringBefore('?')
        val query = target.substringAfter('?', "")
        val headers = readHeaders(input)
        if (clock() >= expiresAtMillis) {
            respondJson(client, STATUS_GONE, errorJson("expired"))
            shutdown(CloseReason.Expired, notify = true)
            return
        }
        when {
            method == "GET" && (path == "/" || path == "/index.html") ->
                respond(client, STATUS_OK, SCAN_CONFIG_PAGE_HTML, CONTENT_TYPE_HTML)

            method == "GET" && path == "/api/state" -> {
                if (!authorized(client, headers)) return
                val state = handler.state().copy(remainingSeconds = remainingSeconds())
                respondJson(client, STATUS_OK, stateJson(state))
            }

            method == "POST" && path == "/api/settings" -> {
                if (!authorized(client, headers)) return
                handleSettings(client, input, headers)
            }

            method == "POST" && path == "/api/font" -> {
                if (!authorized(client, headers)) return
                handleFont(client, input, headers, query)
            }

            method == "POST" && path == "/api/background" -> {
                if (!authorized(client, headers)) return
                handleBackground(client, input, headers)
            }

            method == "POST" && path == "/api/video" -> {
                if (!authorized(client, headers)) return
                handleVideo(client, input, headers)
            }

            method == "POST" && path == "/api/recent-listening/clear" -> {
                if (!authorized(client, headers)) return
                when (val result = handler.clearRecentListening()) {
                    ScanConfigResult.Ok -> respondJson(client, STATUS_OK, okJson())
                    is ScanConfigResult.Rejected ->
                        respondJson(client, STATUS_BAD_REQUEST, errorJson(result.code))
                }
            }

            method == "POST" && path == "/api/close" -> {
                if (!authorized(client, headers)) return
                respondJson(client, STATUS_OK, okJson())
                shutdown(CloseReason.Requested, notify = true)
            }

            else -> respond(client, STATUS_NOT_FOUND, "not_found")
        }
    }

    private fun authorized(client: Socket, headers: Map<String, String>): Boolean {
        if (keyMatches(headers["x-config-key"])) return true
        val attempts = synchronized(failureLock) { ++failedAttempts }
        if (attempts >= MAX_FAILED_ATTEMPTS) {
            respondJson(client, STATUS_TOO_MANY_REQUESTS, errorJson("too_many_attempts"))
            shutdown(CloseReason.Failed, notify = true)
        } else {
            respondJson(client, STATUS_UNAUTHORIZED, errorJson("unauthorized"))
        }
        return false
    }

    private fun keyMatches(candidate: String?): Boolean {
        val key = secretKey ?: return false
        if (candidate.isNullOrEmpty()) return false
        val expected = Base64Url.encode(key).toByteArray(Charsets.US_ASCII)
        return MessageDigest.isEqual(candidate.toByteArray(Charsets.US_ASCII), expected)
    }

    private fun handleSettings(client: Socket, input: InputStream, headers: Map<String, String>) {
        val body = readBody(client, input, headers, MAX_SETTINGS_BYTES) ?: return
        val update = parseUpdate(body)
        if (update == null) {
            respondJson(client, STATUS_BAD_REQUEST, errorJson("invalid_payload"))
            return
        }
        respondHandled(client) { handler.update(update) }
    }

    private fun handleFont(
        client: Socket,
        input: InputStream,
        headers: Map<String, String>,
        query: String,
    ) {
        val body = readBody(client, input, headers, MAX_FONT_BYTES) ?: return
        if (!looksLikeFont(body)) {
            respondJson(client, STATUS_UNSUPPORTED_MEDIA_TYPE, errorJson("unsupported_font"))
            return
        }
        val name = queryParam(query, "name")?.let(::sanitizeFileName).orEmpty().ifEmpty { "自定义字体" }
        respondHandled(client) { handler.saveFont(name, body) }
    }

    private fun handleBackground(client: Socket, input: InputStream, headers: Map<String, String>) {
        // 图片与视频共用一个上传入口：先按文件头判断类型，再套用各自的体积上限。
        val body = readBody(client, input, headers, MAX_VIDEO_BYTES) ?: return
        val videoExtension = videoExtension(body)
        if (videoExtension != null) {
            respondHandled(client) {
                handler.saveBackground(body, videoExtension, LyricsBackgroundKind.Video)
            }
            return
        }
        val imageExtension = imageExtension(body)
        if (imageExtension == null) {
            respondJson(client, STATUS_UNSUPPORTED_MEDIA_TYPE, errorJson("unsupported_background"))
            return
        }
        if (body.size > MAX_BACKGROUND_BYTES) {
            respondJson(client, STATUS_PAYLOAD_TOO_LARGE, errorJson("background_too_large"))
            return
        }
        respondHandled(client) {
            handler.saveBackground(body, imageExtension, LyricsBackgroundKind.Image)
        }
    }

    /** 兼容旧版单独的视频上传入口，统一走同一个处理方法。 */
    private fun handleVideo(client: Socket, input: InputStream, headers: Map<String, String>) =
        handleBackground(client, input, headers)

    /**
     * 读取请求体：长度非法或超限时直接回 413 并返回 null，避免把不受信任的大文件读进内存。
     */
    private fun readBody(
        client: Socket,
        input: InputStream,
        headers: Map<String, String>,
        limit: Int,
    ): ByteArray? {
        val length = headers["content-length"]?.toIntOrNull()
        if (length == null || length <= 0) {
            respondJson(client, STATUS_BAD_REQUEST, errorJson("invalid_payload"))
            return null
        }
        if (length > limit) {
            respondJson(client, STATUS_PAYLOAD_TOO_LARGE, errorJson("payload_too_large"))
            return null
        }
        val body = ByteArray(length)
        var read = 0
        while (read < length) {
            val count = input.read(body, read, length - read)
            if (count < 0) {
                respondJson(client, STATUS_BAD_REQUEST, errorJson("invalid_payload"))
                return null
            }
            read += count
        }
        return body
    }

    private fun parseUpdate(body: ByteArray): ScanConfigUpdate? = try {
        val text = body.decodeToString()
        val fields = Json.parseToJsonElement(text) as? JsonObject ?: throw InvalidPayload()
        val styleRaw = fields.optionalString("playerStyle")
        val sizeRaw = fields.optionalString("lyricsFontSize")
        val familyRaw = fields.optionalString("lyricsFontFamily")
        val policyRaw = fields.optionalString("backgroundPolicy")
        val spectrumRaw = fields.optionalString("spectrumStyle")
        val spectrumColorRaw = fields.optionalString("spectrumColorMode")
        val spectrumOpacityRaw = fields.optionalInt("spectrumOpacity")
        val spectrumBarWidthRaw = fields.optionalString("spectrumBarWidth")
        val appThemeModeRaw = fields.optionalString("appThemeMode")
        val fontScopeRaw = fields.optionalString("fontScope")
        val kindRaw = fields.optionalString("backgroundKind")
        val entriesRaw = fields.optionalStringArray("homeEntries")
        val sectionsRaw = fields.optionalStringArray("homeSections")
        val backgroundUrl = fields.optionalString("backgroundUrl")?.also { url ->
            val allowed = url.length <= MAX_URL_LENGTH &&
                (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true))
            if (!allowed) throw InvalidPayload()
        }
        ScanConfigUpdate(
            playerStyle = styleRaw?.let { raw ->
                PlayerStyle.entries.firstOrNull { it.name == raw } ?: throw InvalidPayload()
            },
            lyricsFontSize = sizeRaw?.let { raw ->
                LyricsFontSize.entries.firstOrNull { it.name == raw } ?: throw InvalidPayload()
            },
            lyricsFontFamily = familyRaw?.let { raw ->
                LyricsFontFamily.entries.firstOrNull { it.name == raw } ?: throw InvalidPayload()
            },
            backgroundPolicy = policyRaw?.let { raw ->
                LyricsBackgroundPolicy.entries.firstOrNull { it.name == raw } ?: throw InvalidPayload()
            },
            spectrumStyle = spectrumRaw?.let { raw ->
                AudioSpectrumStyle.entries.firstOrNull { it.name == raw } ?: throw InvalidPayload()
            },
            spectrumColorMode = spectrumColorRaw?.let { raw ->
                AudioSpectrumColorMode.entries.firstOrNull { it.name == raw } ?: throw InvalidPayload()
            },
            spectrumOpacity = spectrumOpacityRaw?.also {
                if (it !in SPECTRUM_OPACITY_MIN..SPECTRUM_OPACITY_MAX) throw InvalidPayload()
            },
            spectrumBarWidth = spectrumBarWidthRaw?.let { raw ->
                AudioSpectrumBarWidth.entries.firstOrNull { it.name == raw } ?: throw InvalidPayload()
            },
            appThemeMode = appThemeModeRaw?.let { raw ->
                AppThemeMode.entries.firstOrNull { it.name == raw } ?: throw InvalidPayload()
            },
            fontScope = fontScopeRaw?.let { raw ->
                FontScope.entries.firstOrNull { it.name == raw } ?: throw InvalidPayload()
            },
            backgroundUrl = backgroundUrl,
            backgroundKind = kindRaw?.let { raw ->
                LyricsBackgroundKind.entries.firstOrNull { it.name == raw } ?: throw InvalidPayload()
            },
            clearBackgroundUrl = fields.optionalBoolean("clearBackgroundUrl"),
            clearBackgroundImage = fields.optionalBoolean("clearBackgroundImage"),
            clearCustomFont = fields.optionalBoolean("clearCustomFont"),
            homeEntries = entriesRaw?.map { raw ->
                HomeEntry.entries.firstOrNull { it.name == raw } ?: throw InvalidPayload()
            },
            homeSections = sectionsRaw?.map { raw ->
                HomeSection.entries.firstOrNull { it.name == raw } ?: throw InvalidPayload()
            },
        )
    } catch (cause: Exception) {
        null
    }

    private fun JsonObject.optionalString(name: String): String? {
        val element = this[name] ?: return null
        if (element is JsonNull) return null
        val primitive = element as? JsonPrimitive ?: throw InvalidPayload()
        if (!primitive.isString) throw InvalidPayload()
        return primitive.content
    }

    private fun JsonObject.optionalInt(name: String): Int? {
        val element = this[name] ?: return null
        if (element is JsonNull) return null
        val primitive = element as? JsonPrimitive ?: throw InvalidPayload()
        if (primitive.isString) throw InvalidPayload()
        return primitive.content.toIntOrNull() ?: throw InvalidPayload()
    }

    private fun JsonObject.optionalBoolean(name: String): Boolean {
        val element = this[name] ?: return false
        if (element is JsonNull) return false
        val primitive = element as? JsonPrimitive ?: throw InvalidPayload()
        if (primitive.isString) throw InvalidPayload()
        return when (primitive.contentOrNull ?: throw InvalidPayload()) {
            "true" -> true
            "false" -> false
            else -> throw InvalidPayload()
        }
    }

    private fun JsonObject.optionalStringArray(name: String): List<String>? {
        val element = this[name] ?: return null
        if (element is JsonNull) return null
        val array = element as? JsonArray ?: throw InvalidPayload()
        return array.map { item ->
            val primitive = item as? JsonPrimitive ?: throw InvalidPayload()
            if (!primitive.isString) throw InvalidPayload()
            primitive.content
        }
    }

    private fun stateJson(state: ScanConfigState): String = buildJsonObject {
        put("ok", true)
        put("playerStyle", state.playerStyle.name)
        put("lyricsFontSize", state.lyricsFontSize.name)
        put("lyricsFontFamily", state.lyricsFontFamily.name)
        put("customFontName", state.customFontName)
        put("customFontValid", state.customFontValid)
        put("hasLocalBackground", state.hasLocalBackground)
        put("backgroundUrl", state.backgroundUrl)
        put("backgroundKind", state.backgroundKind.name)
        put("backgroundPolicy", state.backgroundPolicy.name)
        put("spectrumStyle", state.spectrumStyle.name)
        put("spectrumColorMode", state.spectrumColorMode.name)
        put("spectrumOpacity", state.spectrumOpacity)
        put("spectrumBarWidth", state.spectrumBarWidth.name)
        put("appThemeMode", state.appThemeMode.name)
        put("fontScope", state.fontScope.name)
        put("homeEntries", buildJsonArray {
            state.homeEntries.forEach { add(JsonPrimitive(it.name)) }
        })
        put("homeSections", buildJsonArray {
            state.homeSections.forEach { add(JsonPrimitive(it.name)) }
        })
        put("remainingSeconds", state.remainingSeconds)
    }.toString()

    private fun respondResult(client: Socket, result: ScanConfigResult) {
        when (result) {
            ScanConfigResult.Ok -> respondJson(client, STATUS_OK, okJson())
            is ScanConfigResult.Rejected ->
                respondJson(client, STATUS_UNPROCESSABLE_ENTITY, errorJson(result.code))
        }
    }

    private inline fun respondHandled(client: Socket, block: () -> ScanConfigResult) {
        val result = try {
            block()
        } catch (cause: Exception) {
            null
        }
        if (result == null) {
            respondJson(client, STATUS_INTERNAL_ERROR, errorJson("internal_error"))
        } else {
            respondResult(client, result)
        }
    }

    private fun respondJson(client: Socket, status: Int, body: String) {
        respond(client, status, body, CONTENT_TYPE_JSON)
    }

    private fun respond(client: Socket, status: Int, body: String, contentType: String = CONTENT_TYPE_TEXT) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val head = buildString {
            append("HTTP/1.1 ").append(status).append(' ').append(statusText(status)).append("\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(bytes.size).append("\r\n")
            append("Cache-Control: no-store\r\n")
            append("Pragma: no-cache\r\n")
            append("Referrer-Policy: no-referrer\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            append("X-Frame-Options: DENY\r\n")
            append("Permissions-Policy: camera=(), microphone=(), geolocation=()\r\n")
            if (contentType.startsWith("text/html")) {
                append("Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; ")
                append("script-src 'unsafe-inline'; connect-src 'self'; img-src 'self' data: blob:; ")
                append("base-uri 'none'; form-action 'none'; frame-ancestors 'none'\r\n")
            }
            append("Connection: close\r\n\r\n")
        }.toByteArray(Charsets.US_ASCII)
        val output = client.getOutputStream()
        output.write(head)
        output.write(bytes)
        output.flush()
    }

    private fun readHeaders(input: InputStream): Map<String, String> {
        val headers = LinkedHashMap<String, String>()
        while (true) {
            val line = readAsciiLine(input) ?: break
            if (line.isEmpty()) break
            val separator = line.indexOf(':')
            if (separator > 0) {
                headers[line.substring(0, separator).trim().lowercase()] = line.substring(separator + 1).trim()
            }
        }
        return headers
    }

    private fun readAsciiLine(input: InputStream): String? {
        val builder = StringBuilder()
        while (true) {
            val value = input.read()
            if (value < 0) return builder.toString().takeIf { it.isNotEmpty() }
            if (value == '\n'.code) return builder.toString()
            if (value != '\r'.code) builder.append(value.toChar())
            if (builder.length > MAX_LINE_BYTES) return null
        }
    }

    private fun shutdown(reason: CloseReason, notify: Boolean) {
        if (!closed.compareAndSet(false, true)) return
        runCatching { serverSocket?.close() }
        serverSocket = null
        secretKey?.fill(0)
        secretKey = null
        if (notify) runCatching { onClosed?.invoke(reason) }
    }

    private fun remainingSeconds(): Long = ((expiresAtMillis - clock()) / 1000).coerceAtLeast(0L)

    private fun statusText(status: Int): String = when (status) {
        STATUS_OK -> "OK"
        STATUS_BAD_REQUEST -> "Bad Request"
        STATUS_UNAUTHORIZED -> "Unauthorized"
        STATUS_NOT_FOUND -> "Not Found"
        STATUS_GONE -> "Gone"
        STATUS_PAYLOAD_TOO_LARGE -> "Payload Too Large"
        STATUS_UNSUPPORTED_MEDIA_TYPE -> "Unsupported Media Type"
        STATUS_UNPROCESSABLE_ENTITY -> "Unprocessable Entity"
        STATUS_TOO_MANY_REQUESTS -> "Too Many Requests"
        STATUS_INTERNAL_ERROR -> "Internal Server Error"
        else -> "Error"
    }

    private fun okJson(): String = """{"ok":true}"""

    private fun errorJson(code: String): String =
        buildJsonObject {
            put("ok", false)
            put("error", code)
        }.toString()

    private class InvalidPayload : Exception()

    private companion object {
        const val KEY_BYTES = 32
        const val MAX_SETTINGS_BYTES = 8 * 1024
        const val MAX_FONT_BYTES = 12 * 1024 * 1024
        const val MAX_BACKGROUND_BYTES = 24 * 1024 * 1024
        const val MAX_VIDEO_BYTES = 64 * 1024 * 1024
        const val MAX_URL_LENGTH = 600
        const val MAX_NAME_LENGTH = 120
        const val MAX_LINE_BYTES = 8192
        const val MAX_FAILED_ATTEMPTS = 8
        const val BACKLOG = 8
        const val ACCEPT_TIMEOUT_MILLIS = 250
        const val CLIENT_TIMEOUT_MILLIS = 5000
        const val MIN_PORT = 1024
        const val MAX_PORT = 65535
        const val STATUS_OK = 200
        const val STATUS_BAD_REQUEST = 400
        const val STATUS_UNAUTHORIZED = 401
        const val STATUS_NOT_FOUND = 404
        const val STATUS_GONE = 410
        const val STATUS_PAYLOAD_TOO_LARGE = 413
        const val STATUS_UNSUPPORTED_MEDIA_TYPE = 415
        const val STATUS_UNPROCESSABLE_ENTITY = 422
        const val STATUS_TOO_MANY_REQUESTS = 429
        const val STATUS_INTERNAL_ERROR = 500
        const val CONTENT_TYPE_HTML = "text/html; charset=utf-8"
        const val CONTENT_TYPE_TEXT = "text/plain; charset=utf-8"
        const val CONTENT_TYPE_JSON = "application/json; charset=utf-8"

        fun looksLikeFont(bytes: ByteArray): Boolean {
            if (bytes.size < 12) return false
            val sfnt = bytes[0] == 0.toByte() && bytes[1] == 1.toByte() &&
                bytes[2] == 0.toByte() && bytes[3] == 0.toByte()
            if (sfnt) return true
            val tag = String(bytes, 0, 4, Charsets.US_ASCII)
            return tag == "OTTO" || tag == "true" || tag == "ttcf"
        }

        fun imageExtension(bytes: ByteArray): String? = when {            bytes.size >= 8 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
                bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte() -> "png"

            bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() &&
                bytes[2] == 0xFF.toByte() -> "jpg"

            bytes.size >= 6 && String(bytes, 0, 3, Charsets.US_ASCII) == "GIF" -> "gif"

            bytes.size >= 12 && String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" &&
                String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP" -> "webp"

            bytes.size >= 2 && bytes[0] == 'B'.code.toByte() && bytes[1] == 'M'.code.toByte() -> "bmp"

            else -> null
        }

        /**
         * 只按文件头判断视频格式，不信任扩展名：
         * MP4/MOV 的 `ftyp` box 位于偏移 4；WebM/MKV 以 EBML 头 1A 45 DF A3 开头。
         */
        fun videoExtension(bytes: ByteArray): String? = when {
            bytes.size >= 12 && String(bytes, 4, 4, Charsets.US_ASCII) == "ftyp" -> {
                val brand = String(bytes, 8, 4, Charsets.US_ASCII)
                if (brand.startsWith("qt")) "mov" else "mp4"
            }

            bytes.size >= 4 && bytes[0] == 0x1A.toByte() && bytes[1] == 0x45.toByte() &&
                bytes[2] == 0xDF.toByte() && bytes[3] == 0xA3.toByte() -> "webm"

            else -> null
        }

        fun queryParam(query: String, name: String): String? {
            if (query.isEmpty()) return null
            return query.split('&').firstNotNullOfOrNull { pair ->
                val key = pair.substringBefore('=')
                if (key != name) return@firstNotNullOfOrNull null
                val raw = pair.substringAfter('=', "")
                runCatching { java.net.URLDecoder.decode(raw, "UTF-8") }.getOrNull()
            }
        }

        fun sanitizeFileName(raw: String): String {
            val name = raw.substringAfterLast('/').substringAfterLast('\\').trim()
            return name.take(MAX_NAME_LENGTH)
        }
    }
}

const val DEFAULT_SCAN_CONFIG_TTL_MILLIS: Long = 300_000L
