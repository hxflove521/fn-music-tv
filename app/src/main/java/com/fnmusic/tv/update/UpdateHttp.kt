package com.fnmusic.tv.update

import java.net.URI
import okhttp3.HttpUrl
import okhttp3.Response

internal const val MAX_UPDATE_REDIRECTS = 5

internal object UpdateHostPolicy {
    private val GITHUB_ASSET_HOSTS = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "github-releases.githubusercontent.com",
    )

    fun allowsRedirect(from: URI, to: URI): Boolean {
        if (!to.scheme.equals("https", ignoreCase = true)) return false
        val targetHost = to.host ?: return false
        val originHost = from.host ?: return false
        if (targetHost.equals(originHost, ignoreCase = true)) return true
        val originTrusted = GITHUB_ASSET_HOSTS.any { originHost.equals(it, ignoreCase = true) }
        val targetTrusted = GITHUB_ASSET_HOSTS.any { targetHost.equals(it, ignoreCase = true) }
        return originTrusted && targetTrusted
    }

    fun sameDistributionHost(manifestHost: String, apkHost: String): Boolean {
        if (manifestHost.equals(apkHost, ignoreCase = true)) return true
        val manifestTrusted = GITHUB_ASSET_HOSTS.any { manifestHost.equals(it, ignoreCase = true) }
        val apkTrusted = GITHUB_ASSET_HOSTS.any { apkHost.equals(it, ignoreCase = true) }
        return manifestTrusted && apkTrusted
    }
}

internal fun Response.trustedRedirectLocation(
    origin: URI,
    remainingRedirects: Int,
): Pair<HttpUrl, URI>? {
    if (code !in setOf(301, 302, 303, 307, 308)) return null
    val location = header("Location") ?: return null
    if (remainingRedirects <= 0) throw UpdateFailure("更新地址重定向次数过多")
    val resolved = request.url.resolve(location) ?: throw UpdateFailure("更新地址重定向无效")
    val target = validateHttpsUri(resolved.toString(), "更新地址")
    if (!UpdateHostPolicy.allowsRedirect(origin, target)) {
        throw UpdateFailure("更新地址发生了跨域跳转")
    }
    return resolved to target
}
