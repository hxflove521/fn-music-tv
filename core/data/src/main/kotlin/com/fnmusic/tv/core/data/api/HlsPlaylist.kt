package com.fnmusic.tv.core.data.api

import java.net.URI

internal data class HlsPlaylistInfo(
    val hasSegments: Boolean,
    val isComplete: Boolean,
    val variantUrl: String? = null,
)

internal fun parseHlsPlaylist(text: String, baseUrl: String): HlsPlaylistInfo {
    if (!text.trimStart().startsWith("#EXTM3U")) return HlsPlaylistInfo(hasSegments = false, isComplete = false)
    val base = runCatching { URI(baseUrl) }.getOrNull()
    var master = false
    var variantUrl: String? = null
    var hasSegments = false
    var isComplete = false
    text.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .forEach { line ->
            when {
                line.startsWith("#EXT-X-STREAM-INF") -> master = true
                line == "#EXT-X-ENDLIST" -> isComplete = true
                line.startsWith("#") -> Unit
                master && variantUrl == null -> variantUrl = resolveHlsReference(base, line)
                else -> hasSegments = true
            }
        }
    return HlsPlaylistInfo(hasSegments, isComplete, variantUrl)
}

private fun resolveHlsReference(base: URI?, reference: String): String =
    base?.let { runCatching { it.resolve(reference).toString() }.getOrNull() } ?: reference
