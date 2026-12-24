package com.fnmusic.tv.core.data.server

import android.util.Base64
import com.fnmusic.tv.core.model.AppError
import com.fnmusic.tv.core.model.AppException
import java.io.IOException
import java.security.cert.CertificateException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

data class ConnectionTarget(
    val server: NormalizedServer,
    val relayMode: Boolean,
)

data class ConnectionAccess(
    val encodedAccessCode: String? = null,
    val relayMode: Boolean = false,
) {
    fun headers(token: String? = null): Map<String, String> = buildMap {
        if (token != null) put("Authorization", token)
        val cookies = buildList {
            if (token != null && relayMode) add("music-token=$token")
            if (relayMode) add("mode=relay")
        }
        if (cookies.isNotEmpty()) put("Cookie", cookies.joinToString("; "))
        if (encodedAccessCode != null) {
            put("x-access-code", encodedAccessCode)
            put("x-access-source", "app")
        }
    }

    companion object {
        fun from(accessCode: String, relayMode: Boolean): ConnectionAccess {
            val encoded = accessCode.takeIf(String::isNotBlank)?.let {
                Base64.encodeToString(it.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            }
            return ConnectionAccess(encoded, relayMode)
        }
    }
}

class ConnectionResolver internal constructor(
    private val client: OkHttpClient,
    private val fnLookupUrl: String,
    private val fnConnectSigner: FnConnectSigner,
) {
    constructor(
        client: OkHttpClient,
        fnLookupUrl: String = FN_LOOKUP_URL,
    ) : this(client, fnLookupUrl, FnConnectSigner())

    suspend fun resolve(input: String, useHttps: Boolean): ConnectionTarget {
        val trimmed = input.trim()
        if (!isFnId(trimmed)) {
            val normalized = (ServerUrlNormalizer.normalize(trimmed, useHttps) as? ServerUrlResult.Valid)?.server
                ?: throw AppException(AppError.Unknown("invalid_server"))
            return ConnectionTarget(normalized, relayMode = false)
        }
        return resolveFnId(trimmed, useHttps)
    }

    /**
     * Resolves only the FN Connect relay candidates, which use a publicly trusted certificate
     * and therefore work even when the NAS uses a self-signed HTTPS certificate.
     */
    suspend fun resolveRelay(input: String): ConnectionTarget? {
        val trimmed = input.trim()
        if (!isFnId(trimmed)) return null
        val candidates = buildCandidates(trimmed, lookup(trimmed), httpsOnly = true, relayOnly = true)
        if (candidates.isEmpty()) return null
        val probeClient = client.newBuilder()
            .connectTimeout(1, TimeUnit.SECONDS)
            .readTimeout(1, TimeUnit.SECONDS)
            .writeTimeout(1, TimeUnit.SECONDS)
            .build()
        val results = coroutineScope {
            candidates.map { candidate -> async { candidate to probe(probeClient, candidate) } }.awaitAll()
        }
        val selected = results.firstOrNull { it.second == ProbeOutcome.Reachable }?.first ?: return null
        val normalized = (ServerUrlNormalizer.normalize(selected.url.toString(), selected.url.isHttps) as ServerUrlResult.Valid).server
        return ConnectionTarget(normalized, relayMode = true)
    }

    suspend fun verifyAccessCode(target: ConnectionTarget, accessCode: String): ConnectionAccess {
        val access = ConnectionAccess.from(accessCode, target.relayMode)
        val request = Request.Builder()
            .url(target.server.origin.resolve(ACCESS_CODE_PATH) ?: error("Invalid access-code path"))
            .apply {
                for ((name, value) in access.headers()) {
                    header(name, value)
                }
            }
            .get()
            .build()
        val response = client.newCall(request).await()
        response.use {
            return when {
                it.isSuccessful -> access
                accessCode.isBlank() && it.code in ACCESS_CODE_REJECTION_CODES ->
                    throw AppException(AppError.AccessCodeRequired)
                it.code in ACCESS_CODE_REJECTION_CODES -> throw AppException(AppError.InvalidAccessCode)
                else -> access
            }
        }
    }

    private suspend fun resolveFnId(fnId: String, useHttps: Boolean): ConnectionTarget {
        val params = lookup(fnId)
        val candidates = buildCandidates(fnId, params, httpsOnly = useHttps)
        val probeClient = client.newBuilder()
            .connectTimeout(1, TimeUnit.SECONDS)
            .readTimeout(1, TimeUnit.SECONDS)
            .writeTimeout(1, TimeUnit.SECONDS)
            .build()
        val results = coroutineScope {
            candidates.map { candidate -> async { candidate to probe(probeClient, candidate) } }.awaitAll()
        }
        val selected = results.firstOrNull { it.second == ProbeOutcome.Reachable }?.first
        if (selected == null) {
            val certificateFailures = results.count { it.second == ProbeOutcome.CertificateUntrusted }
            if (certificateFailures > 0) {
                throw AppException(AppError.FnIdCandidateCertificateUntrusted(certificateFailures))
            }
            throw AppException(AppError.FnIdNoReachableCandidate(candidates.size))
        }
        val normalized = (ServerUrlNormalizer.normalize(selected.url.toString(), selected.url.isHttps) as ServerUrlResult.Valid).server
        return ConnectionTarget(normalized, selected.relayMode)
    }

    private suspend fun lookup(fnId: String): FnConnectionParams {
        val body = "{\"fnId\":${Json.encodeToString(fnId)}}"
        val authx = fnConnectSigner.authx(FN_LOOKUP_PATH, body)
            ?: throw AppException(AppError.FnConnectNotConfigured)
        val request = Request.Builder()
            .url(fnLookupUrl)
            .header("authx", authx)
            .post(body.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val response = try {
            client.newCall(request).await()
        } catch (cause: IOException) {
            if (cause.isCertificateFailure()) {
                throw AppException(AppError.FnIdLookupCertificateUntrusted, cause)
            }
            throw AppException(AppError.FnIdLookupUnavailable, cause)
        } catch (cause: CertificateException) {
            throw AppException(AppError.FnIdLookupCertificateUntrusted, cause)
        }
        response.use {
            if (!it.isSuccessful) throw AppException(AppError.FnIdLookupRejected(it.code))
            val root = runCatching { Json.parseToJsonElement(it.body.string()).jsonObject }.getOrNull()
                ?: throw AppException(AppError.FnIdLookupRejected())
            val code = root.int("code")
            if (code != 0) throw AppException(AppError.FnIdLookupRejected(code))
            val data = root["data"] as? JsonObject ?: throw AppException(AppError.FnIdLookupRejected(code))
            val ports = data["port"] as? JsonObject
            return FnConnectionParams(
                internalIpv4 = data.strings("ipv4"),
                publicIpv4 = data.strings("publicIpv4"),
                publicIpv6 = data.strings("publicIpv6"),
                relayAddresses = data.strings("fn"),
                httpPort = ports?.int("httpPort") ?: DEFAULT_HTTP_PORT,
                httpsPort = ports?.int("httpsPort") ?: DEFAULT_HTTPS_PORT,
            )
        }
    }

    private suspend fun probe(probeClient: OkHttpClient, candidate: ProbeCandidate): ProbeOutcome {
        val request = Request.Builder().url(candidate.url)
            .apply { if (candidate.relayMode) header("Cookie", "mode=relay") }
            .get()
            .build()
        return try {
            probeClient.newCall(request).await().use { ProbeOutcome.Reachable }
        } catch (cause: IOException) {
            if (cause.isCertificateFailure()) ProbeOutcome.CertificateUntrusted else ProbeOutcome.Unreachable
        } catch (_: CertificateException) {
            ProbeOutcome.CertificateUntrusted
        }
    }

    internal fun buildCandidates(
        fnId: String,
        params: FnConnectionParams,
        httpsOnly: Boolean = false,
        relayOnly: Boolean = false,
    ): List<ProbeCandidate> = buildList {
        fun addIp(host: String, ipv6: Boolean = false) {
            val serialized = if (ipv6) "[$host]" else host
            if (!httpsOnly) addCandidate("http://$serialized:${params.httpPort}", relayMode = false)
            addCandidate("https://$serialized:${params.httpsPort}", relayMode = false)
        }
        if (!relayOnly) {
            params.internalIpv4.forEach { addIp(it) }
            params.publicIpv6.forEach { addIp(it, ipv6 = true) }
            params.publicIpv4.forEach { addIp(it) }
        }
        val relays = params.relayAddresses.ifEmpty { listOf("$fnId.5ddd.com") }
        relays.forEach { relay ->
            val host = relay.substringBeforeLast(':').takeIf { relay.substringAfterLast(':').toIntOrNull() != null } ?: relay
            addCandidate("https://$host", relayMode = true)
        }
    }

    private fun MutableList<ProbeCandidate>.addCandidate(value: String, relayMode: Boolean) {
        value.toHttpUrlOrNull()?.let { add(ProbeCandidate(it, relayMode)) }
    }

    companion object {
        fun isFnId(value: String): Boolean = FN_ID.matches(value.trim())

        private val FN_ID = Regex("^[A-Za-z0-9][A-Za-z0-9_-]{5,}$")
        private const val ACCESS_CODE_PATH = "access_code_verify"
        private val ACCESS_CODE_REJECTION_CODES = setOf(401, 403, 429)
        private const val FN_LOOKUP_PATH = "/api/v1/fn/con"
        private const val FN_LOOKUP_URL = "https://5ddd.com$FN_LOOKUP_PATH"
        private const val DEFAULT_HTTP_PORT = 5666
        private const val DEFAULT_HTTPS_PORT = 5667
        private val JSON_MEDIA_TYPE = "application/json".toMediaType()
    }
}

internal data class FnConnectionParams(
    val internalIpv4: List<String>,
    val publicIpv4: List<String>,
    val publicIpv6: List<String>,
    val relayAddresses: List<String>,
    val httpPort: Int,
    val httpsPort: Int,
)

internal data class ProbeCandidate(val url: HttpUrl, val relayMode: Boolean)

private enum class ProbeOutcome { Reachable, CertificateUntrusted, Unreachable }

private fun JsonObject.int(name: String): Int? = this[name]?.jsonPrimitive?.intOrNull

private fun JsonObject.strings(name: String): List<String> =
    (this[name] as? JsonArray)?.mapNotNull { runCatching { it.jsonPrimitive.content }.getOrNull() }.orEmpty()

private fun Throwable.isCertificateFailure(): Boolean =
    generateSequence(this) { it.cause }.any { it is SSLException || it is CertificateException }

private suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            if (continuation.isActive) continuation.resume(response) else response.close()
        }
    })
}
