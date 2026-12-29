package com.fnmusic.tv.core.data.preferences

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class RecentlyPlayedTrack(
    val mediaId: String,
    val title: String,
    val artist: String = "",
    val coverId: String? = null,
)

data class RecentlyPlayedState(
    val namespace: String? = null,
    val items: List<RecentlyPlayedTrack> = emptyList(),
)

/**
 * 按账号隔离的最近播放历史：记录实际播放过的歌曲，按最近时间倒序、按 mediaId 去重并持久化。
 * 与当前播放队列解耦，换队列或重启 APP 后仍然保留。
 */
class RecentlyPlayedStore(context: Context) {
    private val store = context.getSharedPreferences("recently_played", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val _state = MutableStateFlow(RecentlyPlayedState())
    val state: StateFlow<RecentlyPlayedState> = _state.asStateFlow()

    fun bindNamespace(namespace: String) {
        val current = _state.value
        if (current.namespace == namespace) return
        _state.value = RecentlyPlayedState(namespace, read(namespace))
    }

    fun record(namespace: String, track: RecentlyPlayedTrack) {
        val mediaId = track.mediaId.trim()
        if (mediaId.isEmpty()) return
        val cleaned = track.copy(mediaId = mediaId)
        val current = _state.value
        val existing = if (current.namespace == namespace) current.items else read(namespace)
        val updated = (listOf(cleaned) + existing.filterNot { it.mediaId == mediaId })
            .take(MAX_RECENTLY_PLAYED)
        if (current.namespace == namespace && current.items == updated) return
        store.edit().putString(key(namespace), json.encodeToString(updated)).apply()
        _state.value = RecentlyPlayedState(namespace, updated)
    }

    private fun read(namespace: String): List<RecentlyPlayedTrack> {
        val raw = store.getString(key(namespace), null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<RecentlyPlayedTrack>>(raw) }
            .getOrDefault(emptyList())
            .filter { it.mediaId.isNotBlank() }
            .distinctBy { it.mediaId }
            .take(MAX_RECENTLY_PLAYED)
    }

    private fun key(namespace: String): String = "history:$namespace"

    companion object {
        const val MAX_RECENTLY_PLAYED = 24
    }
}
