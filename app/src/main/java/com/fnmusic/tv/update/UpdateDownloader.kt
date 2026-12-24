package com.fnmusic.tv.update

import android.content.Context
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import kotlin.coroutines.coroutineContext

internal interface UpdateApkDownloader {
    suspend fun download(manifest: UpdateManifest, onProgress: (Long) -> Unit): File
    fun cleanAll()
}

internal class UpdateDownloader(
    context: Context,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build(),
) : UpdateApkDownloader {
    private val directory = File(context.cacheDir, "updates")

    override suspend fun download(manifest: UpdateManifest, onProgress: (Long) -> Unit): File = coroutineScope {
        directory.mkdirs()
        val partial = File(directory, "${manifest.versionCode}.apk.part")
        val verified = File(directory, "${manifest.versionCode}.apk")
        partial.delete()
        verified.delete()
        val activeCall = AtomicReference<Call>()
        val cancellationWatcher = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                activeCall.get()?.cancel()
            }
        }
        try {
            withContext(Dispatchers.IO) {
                var currentRequest = Request.Builder().url(manifest.apkUrl).build()
                var remainingRedirects = MAX_UPDATE_REDIRECTS
                while (remainingRedirects >= 0) {
                    val call = client.newCall(currentRequest)
                    activeCall.set(call)
                    val response = call.execute()
                    val redirect = response.trustedRedirectLocation(
                        validateHttpsUri(currentRequest.url.toString(), "APK 地址"),
                        remainingRedirects,
                    )
                    if (redirect != null) {
                        response.close()
                        currentRequest = currentRequest.newBuilder().url(redirect.first).build()
                        remainingRedirects -= 1
                        continue
                    }
                    return@withContext response.use { downloadBody(it, manifest, partial, verified, onProgress) }
                }
                throw UpdateFailure("更新地址重定向次数过多")
            }
        } catch (error: IOException) {
            partial.delete()
            verified.delete()
            coroutineContext.ensureActive()
            throw error
        } catch (error: Throwable) {
            partial.delete()
            verified.delete()
            throw error
        } finally {
            cancellationWatcher.cancel()
        }
    }

    private suspend fun downloadBody(
        response: okhttp3.Response,
        manifest: UpdateManifest,
        partial: File,
        verified: File,
        onProgress: (Long) -> Unit,
    ): File {
        if (!response.isSuccessful) throw UpdateFailure("下载更新失败（${response.code}）")
        val responseLength = response.body.contentLength()
        if (responseLength >= 0 && responseLength != manifest.apkSize) {
            throw UpdateFailure("更新文件大小不一致")
        }
        val digest = MessageDigest.getInstance("SHA-256")
        response.body.byteStream().use { input ->
            partial.outputStream().buffered().use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0L
                while (true) {
                    coroutineContext.ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > manifest.apkSize) throw UpdateFailure("更新文件大于预期")
                    digest.update(buffer, 0, count)
                    output.write(buffer, 0, count)
                    onProgress(total)
                }
                if (total != manifest.apkSize) throw UpdateFailure("更新文件不完整")
            }
        }
        val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
        if (actualSha != manifest.apkSha256) throw UpdateFailure("更新文件校验失败")
        if (!partial.renameTo(verified)) throw UpdateFailure("无法保存已校验的更新文件")
        return verified
    }

    override fun cleanAll() {
        directory.listFiles()?.forEach(File::delete)
    }
}
