package com.fnmusic.tv.core.data.pairing

import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.thread
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

class PairingCredentials(
    val username: String,
    val password: CharArray,
    val accessCode: CharArray,
)

/**
 * 电视端临时 HTTP 服务：手机扫码打开内嵌页面，页面用 URL fragment 里的密钥加密凭据后回传。
 * 服务面向单次配对：拿到第一份合法凭据或超时后立即关闭并销毁密钥。
 */
class LanPairingServer(
    private val preferredPort: Int,
    private val ttlMillis: Long = DEFAULT_PAIRING_TTL_MILLIS,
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

    enum class CloseReason { Requested, Expired, Paired, Failed }

    var onCredentials: ((PairingCredentials) -> Unit)? = null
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
        val bound = bindSocket()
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
        thread(isDaemon = true, name = "fn-lan-pairing") { acceptLoop(socket) }
        return StartResult.Started(url, socket.localPort, bound.second, expiresAtMillis)
    }

    fun close(reason: CloseReason = CloseReason.Requested) {
        shutdown(reason, notify = true)
    }

    private fun bindSocket(): Pair<ServerSocket, Boolean>? {
        if (preferredPort in MIN_PORT..MAX_PORT) {
            runCatching { ServerSocket().apply { bind(InetSocketAddress(preferredPort), BACKLOG) } }
                .onSuccess { return it to false }
        }
        return runCatching { ServerSocket().apply { bind(InetSocketAddress(0), BACKLOG) } }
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
                var credentials: PairingCredentials? = null
                try {
                    credentials = handle(client)
                } catch (cause: IOException) {
                    // 手机端提前断开或请求不完整，继续等待下一次扫码。
                } finally {
                    runCatching { client.close() }
                }
                if (credentials != null) {
                    shutdown(CloseReason.Paired, notify = true)
                    onCredentials?.invoke(credentials)
                    return
                }
            }
        } catch (cause: Exception) {
            if (!closed.get()) shutdown(CloseReason.Failed, notify = true)
        }
    }

    private fun handle(client: Socket): PairingCredentials? {
        client.soTimeout = CLIENT_TIMEOUT_MILLIS
        val input = client.getInputStream().buffered()
        val requestLine = readAsciiLine(input)
        if (requestLine == null) {
            respond(client, STATUS_BAD_REQUEST, "bad_request")
            return null
        }
        val parts = requestLine.split(' ')
        if (parts.size < 2) {
            respond(client, STATUS_BAD_REQUEST, "bad_request")
            return null
        }
        val method = parts[0].uppercase()
        val path = parts[1].substringBefore('?')
        val headers = LinkedHashMap<String, String>()
        while (true) {
            val line = readAsciiLine(input) ?: break
            if (line.isEmpty()) break
            val separator = line.indexOf(':')
            if (separator > 0) {
                headers[line.substring(0, separator).trim().lowercase()] = line.substring(separator + 1).trim()
            }
        }
        return when {
            method == "GET" && (path == "/" || path == "/index.html") -> {
                respond(client, STATUS_OK, PAIRING_PAGE_HTML, CONTENT_TYPE_HTML)
                null
            }
            method == "POST" && path == "/submit" -> handleSubmit(client, input, headers)
            else -> {
                respond(client, STATUS_NOT_FOUND, "not_found")
                null
            }
        }
    }

    private fun handleSubmit(
        client: Socket,
        input: InputStream,
        headers: Map<String, String>,
    ): PairingCredentials? {
        val length = headers["content-length"]?.toIntOrNull() ?: -1
        if (length < 0 || length > MAX_BODY_BYTES) {
            respond(client, STATUS_PAYLOAD_TOO_LARGE, "invalid_payload")
            return null
        }
        val body = ByteArray(length)
        var read = 0
        while (read < length) {
            val count = input.read(body, read, length - read)
            if (count < 0) {
                respond(client, STATUS_BAD_REQUEST, "invalid_payload")
                return null
            }
            read += count
        }
        val encoded = String(body, Charsets.UTF_8)
        body.fill(0)
        val payload = Base64Url.decode(encoded)
        val credentials = payload?.let(::decrypt)
        payload?.fill(0)
        if (credentials == null) {
            val attempts = synchronized(failureLock) { ++failedAttempts }
            if (attempts >= MAX_FAILED_ATTEMPTS) {
                respond(client, STATUS_TOO_MANY_REQUESTS, "too_many_attempts")
                shutdown(CloseReason.Failed, notify = true)
            } else {
                respond(client, STATUS_BAD_REQUEST, "invalid_payload")
            }
            return null
        }
        respond(client, STATUS_OK, "ok")
        return credentials
    }

    private fun decrypt(payload: ByteArray): PairingCredentials? {
        val key = secretKey ?: return null
        if (payload.size < IV_BYTES + TAG_BYTES) return null
        val iv = payload.copyOfRange(0, IV_BYTES)
        val ciphertext = payload.copyOfRange(IV_BYTES, payload.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BYTES * 8, iv))
        val plaintext = runCatching { cipher.doFinal(ciphertext) }.getOrNull() ?: return null
        return try {
            parseCredentials(plaintext)
        } finally {
            plaintext.fill(0)
        }
    }

    private fun parseCredentials(plaintext: ByteArray): PairingCredentials? {
        val element = try {
            Json.parseToJsonElement(plaintext.decodeToString())
        } catch (cause: Exception) {
            return null
        }
        val fields = element as? JsonObject ?: return null
        val username = (fields["u"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val password = (fields["p"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        if (username.isEmpty() || password.isEmpty()) return null
        val accessCode = (fields["c"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        return PairingCredentials(username, password.toCharArray(), accessCode.toCharArray())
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
            if (contentType.startsWith("text/html")) {
                append("Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; ")
                append("script-src 'unsafe-inline'; connect-src 'self'; img-src 'self' data:; ")
                append("base-uri 'none'; form-action 'none'\r\n")
            }
            append("Connection: close\r\n\r\n")
        }.toByteArray(Charsets.US_ASCII)
        val output = client.getOutputStream()
        output.write(head)
        output.write(bytes)
        output.flush()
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

    private fun statusText(status: Int): String = when (status) {
        STATUS_OK -> "OK"
        STATUS_BAD_REQUEST -> "Bad Request"
        STATUS_NOT_FOUND -> "Not Found"
        STATUS_PAYLOAD_TOO_LARGE -> "Payload Too Large"
        STATUS_TOO_MANY_REQUESTS -> "Too Many Requests"
        else -> "Error"
    }

    private companion object {
        const val KEY_BYTES = 32
        const val IV_BYTES = 12
        const val TAG_BYTES = 16
        const val MAX_BODY_BYTES = 4096
        const val MAX_LINE_BYTES = 8192
        const val MAX_FAILED_ATTEMPTS = 8
        const val BACKLOG = 8
        const val ACCEPT_TIMEOUT_MILLIS = 250
        const val CLIENT_TIMEOUT_MILLIS = 3000
        const val MIN_PORT = 1024
        const val MAX_PORT = 65535
        const val STATUS_OK = 200
        const val STATUS_BAD_REQUEST = 400
        const val STATUS_NOT_FOUND = 404
        const val STATUS_PAYLOAD_TOO_LARGE = 413
        const val STATUS_TOO_MANY_REQUESTS = 429
        const val CONTENT_TYPE_HTML = "text/html; charset=utf-8"
        const val CONTENT_TYPE_TEXT = "text/plain; charset=utf-8"
    }
}

const val DEFAULT_PAIRING_TTL_MILLIS: Long = 120_000L

/**
 * 取电视在局域网内的 IPv4 地址，优先 192.168.x.x。
 */
internal fun defaultLanAddress(): String? = runCatching {
    NetworkInterface.getNetworkInterfaces()
        ?.toList()
        .orEmpty()
        .filter { it.isUp && !it.isLoopback }
        .flatMap { it.inetAddresses.toList() }
        .filterIsInstance<Inet4Address>()
        .filter { !it.isLoopbackAddress && it.isSiteLocalAddress }
        .mapNotNull { it.hostAddress }
        .sortedBy { address -> if (address.startsWith("192.168.")) 0 else 1 }
        .firstOrNull()
}.getOrNull()
