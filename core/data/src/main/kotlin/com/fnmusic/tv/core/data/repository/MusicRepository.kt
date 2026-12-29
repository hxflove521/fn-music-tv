package com.fnmusic.tv.core.data.repository

import android.content.Context
import android.graphics.BitmapFactory
import com.fnmusic.tv.core.data.api.AlbumDto
import com.fnmusic.tv.core.data.api.ApiDecoder
import com.fnmusic.tv.core.data.api.ArtistDto
import com.fnmusic.tv.core.data.api.LyricListDto
import com.fnmusic.tv.core.data.api.parseHlsPlaylist
import com.fnmusic.tv.core.data.api.PlaylistDetailDto
import com.fnmusic.tv.core.data.api.PlaylistDto
import com.fnmusic.tv.core.data.api.SharedLibraryDto
import com.fnmusic.tv.core.data.api.SortedPageListDto
import com.fnmusic.tv.core.data.api.TrackDto
import com.fnmusic.tv.core.data.api.TrackMetadataDto
import com.fnmusic.tv.core.data.api.isRetryableRequestFailure
import com.fnmusic.tv.core.data.local.CachedIndexEntity
import com.fnmusic.tv.core.data.local.CachedLyricEntity
import com.fnmusic.tv.core.data.local.CachedPageEntity
import com.fnmusic.tv.core.data.local.LocalStore
import com.fnmusic.tv.core.data.preferences.AppPreferences
import com.fnmusic.tv.core.model.Album
import com.fnmusic.tv.core.model.AppError
import com.fnmusic.tv.core.model.AppException
import com.fnmusic.tv.core.model.Artist
import com.fnmusic.tv.core.model.CoverVariant
import com.fnmusic.tv.core.model.LyricDocument
import com.fnmusic.tv.core.model.Page
import com.fnmusic.tv.core.model.PlaybackTrack
import com.fnmusic.tv.core.model.Playlist
import com.fnmusic.tv.core.model.RoamWindow
import com.fnmusic.tv.core.model.SearchResults
import com.fnmusic.tv.core.model.SharedLibrary
import com.fnmusic.tv.core.model.Track
import com.fnmusic.tv.core.model.playback.QueueSource
import com.fnmusic.tv.core.model.preferences.CacheUsage
import com.fnmusic.tv.core.lyrics.DefaultLyricsSources
import com.fnmusic.tv.core.lyrics.LyricsMatchCoordinator
import com.fnmusic.tv.core.lyrics.LyricsMatchRequest
import com.fnmusic.tv.core.lyrics.LyricsMatchResult
import com.fnmusic.tv.core.lyrics.hasUsableLines
import com.fnmusic.tv.core.lyrics.parseLyrics
import com.mocharealm.accompanist.lyrics.core.model.SyncedLyrics
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.min
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

private const val MAX_ARTWORK_DOWNLOAD_BYTES = 20 * 1024 * 1024
private const val MAX_ARTWORK_EDGE = 8_192
private const val MAX_ARTWORK_PIXELS = 16_000_000L
private const val ARTWORK_VALIDATION_LONG_EDGE = 128

internal data class ArtworkBounds(val width: Int, val height: Int)

internal fun TrackDto.toFavoriteDomain(): Track = toDomain().copy(isFavorite = true)

data class FavoriteLibraryState(
    val namespace: String? = null,
    val statuses: Map<String, Boolean> = emptyMap(),
    val pending: Set<String> = emptySet(),
    val revision: Long = 0L,
    val error: AppError? = null,
)

internal data class FavoriteMutation(
    val namespace: String,
    val trackGuid: String,
    val confirmed: Boolean,
    val desired: Boolean,
)

internal fun FavoriteLibraryState.bindNamespace(namespace: String): FavoriteLibraryState =
    if (this.namespace == namespace) this else FavoriteLibraryState(namespace = namespace)

internal fun FavoriteLibraryState.observe(trackGuid: String, favorite: Boolean): FavoriteLibraryState =
    if (trackGuid in pending) this else copy(statuses = statuses + (trackGuid to favorite))

internal fun FavoriteLibraryState.beginMutation(
    trackGuid: String,
    fallbackFavorite: Boolean,
): Pair<FavoriteLibraryState, FavoriteMutation> {
    val boundNamespace = checkNotNull(namespace)
    val confirmed = statuses[trackGuid] ?: fallbackFavorite
    val mutation = FavoriteMutation(boundNamespace, trackGuid, confirmed, !confirmed)
    return copy(
        statuses = statuses + (trackGuid to mutation.desired),
        pending = pending + trackGuid,
        error = null,
    ) to mutation
}

internal fun FavoriteLibraryState.complete(mutation: FavoriteMutation): FavoriteLibraryState =
    if (namespace != mutation.namespace) this else copy(
        statuses = statuses + (mutation.trackGuid to mutation.desired),
        pending = pending - mutation.trackGuid,
        revision = revision + 1L,
        error = null,
    )

internal fun FavoriteLibraryState.rollback(
    mutation: FavoriteMutation,
    error: AppError? = this.error,
): FavoriteLibraryState = if (namespace != mutation.namespace) this else copy(
    statuses = statuses + (mutation.trackGuid to mutation.confirmed),
    pending = pending - mutation.trackGuid,
    error = error,
)

internal fun decodeLyrics(response: LyricListDto): Pair<LyricDocument?, SyncedLyrics?> {
    val selected = response.list.firstOrNull { it.guid == response.preferred }
        ?: response.list.firstOrNull { it.isLRC }
        ?: response.list.firstOrNull()
    val document = selected?.toDomain()
    val syncedLyrics = document?.let { parseLyrics(it.content) }?.takeIf(SyncedLyrics::hasUsableLines)
    return document to syncedLyrics
}

internal fun isValidArtworkBytes(bytes: ByteArray): Boolean = isValidArtworkBytes(
    bytes = bytes,
    readBounds = { encoded ->
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(encoded, 0, encoded.size, options)
        ArtworkBounds(options.outWidth, options.outHeight)
    },
    decodeSampled = { encoded, sample ->
        BitmapFactory.decodeByteArray(
            encoded,
            0,
            encoded.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        )?.let { bitmap ->
            bitmap.recycle()
            true
        } ?: false
    },
)

internal fun isValidArtworkBytes(
    bytes: ByteArray,
    readBounds: (ByteArray) -> ArtworkBounds?,
    decodeSampled: (ByteArray, Int) -> Boolean,
): Boolean {
    if (bytes.isEmpty() || bytes.size > MAX_ARTWORK_DOWNLOAD_BYTES) return false
    val bounds = runCatching { readBounds(bytes) }.getOrNull() ?: return false
    if (
        bounds.width !in 1..MAX_ARTWORK_EDGE ||
        bounds.height !in 1..MAX_ARTWORK_EDGE ||
        bounds.width.toLong() * bounds.height > MAX_ARTWORK_PIXELS
    ) {
        return false
    }

    var sample = 1
    while (
        bounds.width / sample > ARTWORK_VALIDATION_LONG_EDGE ||
        bounds.height / sample > ARTWORK_VALIDATION_LONG_EDGE
    ) {
        sample *= 2
    }
    return runCatching { decodeSampled(bytes, sample) }.getOrDefault(false)
}

class MusicRepository internal constructor(
    context: Context,
    private val session: SessionRepository,
    private val preferences: AppPreferences,
    private val localStore: LocalStore,
    metadataCapacityBytes: Int,
    repositoryScope: CoroutineScope,
    onlineLyricsMatcher: suspend (LyricsMatchRequest) -> LyricsMatchResult,
) {
    constructor(
        context: Context,
        session: SessionRepository,
        preferences: AppPreferences,
        localStore: LocalStore,
    ) : this(
        context = context,
        session = session,
        preferences = preferences,
        localStore = localStore,
        metadataCapacityBytes = METADATA_CAPACITY_BYTES,
        repositoryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        onlineLyricsMatcher = defaultOnlineLyricsMatcher(),
    )

    private val responses = SerializedResponseCache(metadataCapacityBytes, repositoryScope)
    private val onlineLyricsResolver = OnlineLyricsResolver(
        localStore = localStore,
        responses = responses,
        namespace = session::cacheNamespace,
        matcher = onlineLyricsMatcher,
    )
    private val favoriteMutationMutex = Mutex()
    private val _favoriteState = MutableStateFlow(FavoriteLibraryState())
    val favoriteState: StateFlow<FavoriteLibraryState> = _favoriteState.asStateFlow()
    @Volatile
    private var folderTreeCache: Pair<String, FolderTree>? = null
    private val artworkCache = ArtworkCache(
        root = context.cacheDir.resolve("artwork"),
        memoryCapacityBytes = ARTWORK_MEMORY_CAPACITY_BYTES,
        diskBudgetBytes = { preferences.state.value.cacheBudget.artworkBytes },
        isValid = ::isValidArtworkBytes,
        scope = repositoryScope,
    )

    init {
        repositoryScope.launch { artworkCache.initialize() }
    }

    suspend fun playlists(): List<Playlist> = cachedIndex<List<PlaylistDto>, List<Playlist>>(
        key = "playlists",
        fetch = { session.authenticated { it.playlists() } },
    ) { list -> list.map(PlaylistDto::toDomain) }

    suspend fun playlist(guid: String): Playlist = cachedIndex<PlaylistDetailDto, Playlist>(
        key = "playlist:$guid",
        fetch = { session.authenticated { it.playlist(guid) } },
    ) { it.toDomain() }

    suspend fun playlistTracks(guid: String, page: Int) = cachedPage<TrackDto, Track>(
        sourceKey = "playlist:$guid",
        page = page,
        fetch = { session.authenticated { it.playlistTracks(guid, page) } },
    ) { it.toDomain() }.also(::observeFavoriteTracks)

    suspend fun artists(page: Int, size: Int = 50) = cachedPage<ArtistDto, Artist>(
        sourceKey = sizedPageSourceKey("artists", size),
        page = page,
        pageSize = size,
        fetch = { session.authenticated { it.artists(page, size) } },
    ) { it.toDomain() }

    suspend fun artist(guid: String): Artist = cachedIndex<ArtistDto, Artist>(
        key = "artist:$guid",
        fetch = { session.authenticated { it.artist(guid) } },
    ) { it.toDomain() }

    suspend fun artistTracks(guid: String, page: Int) = cachedPage<TrackDto, Track>(
        sourceKey = "artist-tracks:$guid",
        page = page,
        fetch = { session.authenticated { it.artistTracks(guid, page) } },
    ) { it.toDomain() }.also(::observeFavoriteTracks)

    suspend fun artistAlbums(guid: String, page: Int) = cachedPage<AlbumDto, Album>(
        sourceKey = "artist-albums:$guid",
        page = page,
        fetch = { session.authenticated { it.artistAlbums(guid, page) } },
    ) { it.toDomain() }

    suspend fun albums(page: Int, size: Int = 50) = cachedPage<AlbumDto, Album>(
        sourceKey = sizedPageSourceKey("albums", size),
        page = page,
        pageSize = size,
        fetch = { session.authenticated { it.albums(page, size) } },
    ) { it.toDomain() }

    suspend fun album(guid: String): Album = cachedIndex<AlbumDto, Album>(
        key = "album:$guid",
        fetch = { session.authenticated { it.album(guid) } },
    ) { it.toDomain() }

    suspend fun albumTracks(guid: String, page: Int) = cachedPage<TrackDto, Track>(
        sourceKey = "album-tracks:$guid",
        page = page,
        fetch = { session.authenticated { it.albumTracks(guid, page) } },
    ) { it.toDomain() }.also(::observeFavoriteTracks)

    suspend fun allTracks(page: Int) = cachedPage<TrackDto, Track>(
        sourceKey = "all-tracks",
        page = page,
        fetch = { session.authenticated { it.allTracks(page) } },
    ) { it.toDomain() }.also(::observeFavoriteTracks)

    /**
     * “最近添加”：直接用服务端 track/list 的 createdAt,desc 排序取第一页，
     * 与“全部歌曲”共用同一份分页缓存，不做客户端聚合。
     */
    suspend fun recentlyAddedTracks(page: Int = 1) = allTracks(page)

    suspend fun favoriteTracks(page: Int): Page<Track> {
        val namespace = session.cacheNamespace()
        val response = session.authenticated { it.favoriteTracks(page, FAVORITE_PAGE_SIZE) }
        val result = Page(
            items = response.list.map(TrackDto::toFavoriteDomain),
            page = page,
            pageSize = FAVORITE_PAGE_SIZE,
            total = response.total,
            sort = FAVORITE_SORT,
        )
        observeFavoriteTracks(result, namespace)
        return result
    }

    suspend fun toggleFavorite(trackGuid: String, fallbackFavorite: Boolean): Result<Boolean> =
        favoriteMutationMutex.withLock {
            val namespace = session.cacheNamespace()
            bindFavoriteNamespace(namespace)
            val (optimisticState, mutation) = _favoriteState.value.beginMutation(trackGuid, fallbackFavorite)
            _favoriteState.value = optimisticState
            try {
                session.authenticated { api ->
                    if (mutation.desired) api.createFavorite(trackGuid) else api.deleteFavorite(trackGuid)
                }
                _favoriteState.update { it.complete(mutation) }
                Result.success(mutation.desired)
            } catch (cause: CancellationException) {
                _favoriteState.update { it.rollback(mutation) }
                throw cause
            } catch (cause: Exception) {
                val error = (cause as? AppException)?.error ?: AppError.Unknown(cause.message)
                _favoriteState.update { it.rollback(mutation, error) }
                Result.failure(cause)
            }
        }

    fun clearFavoriteState() {
        _favoriteState.value = FavoriteLibraryState()
    }

    suspend fun queuePage(source: QueueSource, page: Int): Page<Track> = when (source) {
        is QueueSource.Playlist -> playlistTracks(source.guid, page)
        is QueueSource.Artist -> artistTracks(source.guid, page)
        is QueueSource.Album -> albumTracks(source.guid, page)
        is QueueSource.LibraryAllTracks -> allTracks(page)
        is QueueSource.Favorites -> favoriteTracks(page)
        is QueueSource.Folder -> folderQueuePage(source.path, page, source.sort)
    }

    /**
     * 服务端 track/list 返回 audioSpec.path，按所有曲目的目录构建文件夹树；
     * 曲库分页与树在同一次会话内复用，避免进入子目录时重复拉取上千首曲目。
     */
    suspend fun folderTree(): FolderTree {
        val namespace = session.cacheNamespace()
        folderTreeCache?.takeIf { it.first == namespace }?.let { return it.second }
        val sourceKey = sizedPageSourceKey("all-tracks", FOLDER_SCAN_PAGE_SIZE)
        val tracks = mutableListOf<Track>()
        var page = 1
        while (true) {
            val response = cachedPage<TrackDto, Track>(
                sourceKey = sourceKey,
                page = page,
                pageSize = FOLDER_SCAN_PAGE_SIZE,
                fetch = { session.authenticated { it.allTracks(page, FOLDER_SCAN_PAGE_SIZE) } },
            ) { it.toDomain() }.also(::observeFavoriteTracks)
            tracks += response.items
            if (response.items.isEmpty() || tracks.size >= response.total || page >= MAX_FOLDER_SCAN_PAGES) break
            page++
        }
        return buildFolderTree(tracks).also { folderTreeCache = namespace to it }
    }

    suspend fun folderListing(path: String): FolderListing? = folderTree().listing(path)

    suspend fun folderTracks(path: String): List<Track> = folderTree().tracks(path)

    private suspend fun folderQueuePage(path: String, page: Int, sort: String): Page<Track> {
        val tracks = folderTracks(path)
        val start = (page - 1) * PAGE_SIZE
        val items = if (start >= tracks.size) emptyList() else tracks.subList(start, minOf(start + PAGE_SIZE, tracks.size))
        return Page(items, page, PAGE_SIZE, tracks.size, sort)
    }

    suspend fun sharedLibraries(): List<SharedLibrary> = cachedIndex<List<SharedLibraryDto>, List<SharedLibrary>>(
        key = "shared-libraries",
        fetch = { session.authenticated { it.sharedLibraries() } },
    ) { list -> list.map(SharedLibraryDto::toDomain) }

    /**
     * 服务端搜索：track/artist/playlist 三个接口并发取第一页，关键字为空时直接返回空结果，
     * 与列表页共用收藏状态（结果里的 isFavorite 会同步到本地收藏快照）。
     */
    suspend fun search(keyword: String): SearchResults {
        val query = keyword.trim()
        if (query.isEmpty()) return SearchResults()
        val namespace = session.cacheNamespace()
        return coroutineScope {
            val tracksRequest = async { session.authenticated { it.searchTracks(query) } }
            val artistsRequest = async { session.authenticated { it.searchArtists(query) } }
            val playlistsRequest = async { session.authenticated { it.searchPlaylists(query) } }
            val tracks = tracksRequest.await()
            val artists = artistsRequest.await()
            val playlists = playlistsRequest.await()
            val mappedTracks = tracks.list.map(TrackDto::toDomain)
            mappedTracks.forEach { observeFavoriteTrack(it, namespace) }
            SearchResults(
                tracks = mappedTracks,
                artists = artists.list.map(ArtistDto::toDomain),
                playlists = playlists.list.map(PlaylistDto::toDomain),
                trackTotal = tracks.total,
                artistTotal = artists.total,
                playlistTotal = playlists.total,
            )
        }
    }

    suspend fun trackMetadata(trackGuid: String): Track = cachedIndex<TrackMetadataDto, Track>(
        key = "track-metadata:$trackGuid",
        fetch = { session.authenticated { it.metadata(trackGuid) } },
    ) { it.toDomain() }.also(::observeFavoriteTrack)

    suspend fun currentTrackMetadata(trackGuid: String): CurrentResourceResult<Track> = currentResource {
        withCurrentResourceRetry { trackMetadata(trackGuid) }
    }

    suspend fun prepare(track: Track): PlaybackTrack {
        if (track.accessStatus != null && track.accessStatus != 0) throw AppException(AppError.UnavailableTrack)
        val refreshed = trackMetadata(track.guid.value)
        val api = session.requireApi()
        val streamUrl = if (refreshed.needsTranscode()) {
            resolveHlsUrl(refreshed)
        } else {
            api.streamUrl(refreshed.guid.value).toString()
        }
        return PlaybackTrack(
            refreshed,
            streamUrl,
            refreshed.coverId?.let { api.coverUrl(it, CoverVariant.Player.width).toString() },
        )
    }

    suspend fun prepareQueue(tracks: List<Track>): List<PlaybackTrack> {
        val api = session.requireApi()
        // 服务端的转码会话会自行回收，一次性为整队列申请只会得到一批很快失效的会话。
        // 这里只给出由 guid 推导出的播放列表地址，真正申请转码由播放数据源按需触发。
        return tracks.asSequence()
            .filter { it.accessStatus == null || it.accessStatus == 0 }
            .take(250)
            .map { track ->
                val streamUrl = if (track.needsTranscode()) {
                    api.hlsPlaylistUrl(track.guid.value)
                } else {
                    api.streamUrl(track.guid.value).toString()
                }
                PlaybackTrack(
                    track,
                    streamUrl,
                    track.coverId?.let { api.coverUrl(it, CoverVariant.Player.width).toString() },
                )
            }
            .toList()
    }

    /** 播放数据源在 HLS 会话失效（410 Gone / resource not found）时重新申请转码。 */
    suspend fun renewTranscode(guid: String): Boolean = try {
        session.authenticated { api ->
            api.transcode(guid)
            val playlistUrl = api.hlsPlaylistUrl(guid)
            val deadline = System.currentTimeMillis() + RENEW_READY_TIMEOUT_MS
            while (System.currentTimeMillis() < deadline) {
                val text = runCatching { api.hlsPlaylist(playlistUrl) }.getOrNull()
                if (text != null) {
                    val playlist = parseHlsPlaylist(text, playlistUrl)
                    if (playlist.isComplete && playlist.hasSegments) return@authenticated true
                }
                delay(HLS_POLL_INTERVAL_MS)
            }
            false
        }
    } catch (cause: CancellationException) {
        throw cause
    } catch (_: Exception) {
        false
    }

    private suspend fun resolveHlsUrl(track: Track): String = session.authenticated { api ->
        val result = api.transcode(track.guid.value)
        val rawUrl = result.url?.takeIf(String::isNotBlank)
            ?: throw AppException(AppError.TranscodeUnavailable)
        var playlistUrl = api.transcodeStreamUrl(rawUrl)
        var variantHops = 0
        val deadline = System.currentTimeMillis() + HLS_READY_TIMEOUT_MS
        repeat(MAX_HLS_POLLS) {
            val playlist = parseHlsPlaylist(api.hlsPlaylist(playlistUrl), playlistUrl)
            val variant = playlist.variantUrl
            if (variant != null) {
                if (++variantHops > MAX_HLS_VARIANT_HOPS) throw AppException(AppError.TranscodeUnavailable)
                playlistUrl = variant
                return@repeat
            }
            if (playlist.isComplete && playlist.hasSegments) return@authenticated playlistUrl
            if (System.currentTimeMillis() >= deadline) throw AppException(AppError.TranscodeUnavailable)
            delay(HLS_POLL_INTERVAL_MS)
        }
        throw AppException(AppError.TranscodeUnavailable)
    }

    suspend fun lyrics(trackGuid: String): Pair<LyricDocument?, SyncedLyrics?> =
        decodeLyrics(lyricResponse(trackGuid))

    private suspend fun firstPartyCurrentLyrics(trackGuid: String): CurrentResourceResult<CurrentLyrics> = currentResource {
        val (document, syncedLyrics) = withCurrentResourceRetry { lyrics(trackGuid) }
        document?.takeIf { it.content.isNotBlank() }?.let { CurrentLyrics(it, syncedLyrics) }
    }

    suspend fun currentLyrics(
        track: Track,
        onlineMatchingEnabled: Boolean = preferences.state.value.onlineLyricsMatchingEnabled,
    ): CurrentResourceResult<CurrentLyrics> = resolveLyricsWithFallback(
        onlineMatchingEnabled = onlineMatchingEnabled,
        online = { onlineLyricsResolver.resolve(track) },
        firstParty = { firstPartyCurrentLyrics(track.guid.value) },
    )

    suspend fun startRoam(): RoamWindow? {
        val namespace = session.cacheNamespace()
        return session.authenticated { it.roamStart(session.deviceId) }?.let {
            RoamWindow(null, it.current.toDomain(), it.next?.toDomain())
        }.also { observeFavoriteWindow(it, namespace) }
    }

    suspend fun nextRoam(roamId: String): RoamWindow {
        val namespace = session.cacheNamespace()
        return session.authenticated { it.roamNext(session.deviceId, roamId).toDomain() }
            .also { observeFavoriteWindow(it, namespace) }
    }

    suspend fun previousRoam(roamId: String): RoamWindow {
        val namespace = session.cacheNamespace()
        return session.authenticated { it.roamPrevious(session.deviceId, roamId).toDomain() }
            .also { observeFavoriteWindow(it, namespace) }
    }

    suspend fun artwork(coverId: String, variant: CoverVariant): ByteArray? = try {
        loadArtwork(coverId, variant)
    } catch (cause: CancellationException) {
        throw cause
    } catch (_: AppException) {
        null
    }

    suspend fun currentArtwork(
        coverId: String,
        variant: CoverVariant,
    ): CurrentResourceResult<ByteArray> = currentResource {
        withCurrentResourceRetry { loadArtwork(coverId, variant) }
    }

    suspend fun invalidateNamespace(namespace: String, includeEssential: Boolean = false) {
        folderTreeCache = null
        responses.invalidateNamespace(namespace)
        artworkCache.clearNamespace(namespace)
        localStore.clearNamespace(namespace, includeEssential)
    }

    suspend fun clearLocalNamespace(includeEssential: Boolean) {
        val namespace = runCatching(session::cacheNamespace).getOrNull() ?: return
        invalidateNamespace(namespace, includeEssential)
    }

    suspend fun clearArtwork() = artworkCache.clearAll()

    suspend fun clearAllEvictableCaches() {
        responses.invalidateAll()
        artworkCache.clearAll()
        localStore.clearAllEvictable()
    }

    suspend fun cacheUsage(): CacheUsage = CacheUsage(
        artworkBytes = artworkCache.usageBytes(),
        indexBytes = localStore.physicalBytes(),
    )

    suspend fun applyArtworkBudget() = artworkCache.applyBudget()

    private fun observeFavoriteTracks(page: Page<Track>) {
        page.items.forEach(::observeFavoriteTrack)
    }

    private fun observeFavoriteTracks(page: Page<Track>, namespace: String) {
        page.items.forEach { observeFavoriteTrack(it, namespace) }
    }

    private fun observeFavoriteWindow(window: RoamWindow?, namespace: String) {
        window ?: return
        listOfNotNull(window.previous, window.current, window.next)
            .forEach { observeFavoriteTrack(it.track, namespace) }
    }

    private fun observeFavoriteTrack(track: Track) {
        val namespace = runCatching(session::cacheNamespace).getOrNull() ?: return
        observeFavoriteTrack(track, namespace)
    }

    private fun observeFavoriteTrack(track: Track, namespace: String) {
        if (runCatching(session::cacheNamespace).getOrNull() != namespace) return
        bindFavoriteNamespace(namespace)
        _favoriteState.update { it.observe(track.guid.value, track.isFavorite) }
    }

    private fun bindFavoriteNamespace(namespace: String) {
        if (_favoriteState.value.namespace != namespace) {
            _favoriteState.update { it.bindNamespace(namespace) }
        }
    }

    private suspend fun loadArtwork(coverId: String, variant: CoverVariant): ByteArray? {
        val namespace = session.cacheNamespace()
        return artworkCache.get(namespace, coverId, variant) {
            session.authenticated { it.cover(coverId, variant.width) }
        }
    }

    private suspend fun lyricResponse(trackGuid: String): LyricListDto {
        val namespace = session.cacheNamespace()
        val key = ResponseCacheKey(namespace, "lyric", trackGuid)
        var decodedResponse: LyricListDto? = null
        val payload = responses.getOrFetch(
            key = key,
            persist = { encoded ->
                bestEffort {
                    localStore.saveLyric(CachedLyricEntity(namespace, trackGuid, encoded, now()))
                }
            },
        ) {
            try {
                session.authenticated { it.lyrics(trackGuid) }
                    .also { decodedResponse = it }
                    .let(ApiDecoder.json::encodeToString)
            } catch (cause: CancellationException) {
                throw cause
            } catch (cause: AppException) {
                if (cause.error != AppError.NetworkUnavailable) throw cause
                val cached = fallback { localStore.lyric(namespace, trackGuid) } ?: throw cause
                decodedResponse = validatePayload<LyricListDto>(cached.payload) ?: throw cause
                cached.payload
            }
        }
        return decodedResponse ?: ApiDecoder.json.decodeFromString(payload)
    }

    private suspend inline fun <reified Dto, Domain> cachedPage(
        sourceKey: String,
        page: Int,
        pageSize: Int = PAGE_SIZE,
        crossinline fetch: suspend () -> SortedPageListDto<Dto>,
        noinline transform: (Dto) -> Domain,
    ): Page<Domain> {
        val namespace = session.cacheNamespace()
        val key = ResponseCacheKey(namespace, "page", sourceKey, page)
        var decodedResponse: SortedPageListDto<Dto>? = null
        val payload = responses.getOrFetch(
            key = key,
            persist = { encoded ->
                bestEffort {
                    val response = decodedResponse
                        ?: ApiDecoder.json.decodeFromString<SortedPageListDto<Dto>>(encoded)
                    localStore.savePage(
                        CachedPageEntity(
                            namespace = namespace,
                            sourceKey = sourceKey,
                            page = page,
                            payload = encoded,
                            total = response.total,
                            sort = response.sort,
                            accessedAt = now(),
                        ),
                    )
                }
            },
        ) {
            try {
                fetch().also { decodedResponse = it }.let(ApiDecoder.json::encodeToString)
            } catch (cause: CancellationException) {
                throw cause
            } catch (cause: AppException) {
                if (cause.error != AppError.NetworkUnavailable) throw cause
                val cached = fallback { localStore.page(namespace, sourceKey, page) } ?: throw cause
                decodedResponse = validatePayload<SortedPageListDto<Dto>>(cached.payload) ?: throw cause
                cached.payload
            }
        }
        return (decodedResponse ?: ApiDecoder.json.decodeFromString<SortedPageListDto<Dto>>(payload))
            .toDomainPage(page, pageSize, transform)
    }

    private suspend inline fun <reified Dto, Domain> cachedIndex(
        key: String,
        crossinline fetch: suspend () -> Dto,
        transform: (Dto) -> Domain,
    ): Domain {
        val namespace = session.cacheNamespace()
        val cacheKey = ResponseCacheKey(namespace, "index", key)
        var decodedResponse: Dto? = null
        val payload = responses.getOrFetch(
            key = cacheKey,
            persist = { encoded ->
                bestEffort {
                    localStore.saveIndex(CachedIndexEntity(namespace, key, encoded, now()))
                }
            },
        ) {
            try {
                fetch().also { decodedResponse = it }.let(ApiDecoder.json::encodeToString)
            } catch (cause: CancellationException) {
                throw cause
            } catch (cause: AppException) {
                if (cause.error != AppError.NetworkUnavailable) throw cause
                val cached = fallback { localStore.index(namespace, key) } ?: throw cause
                decodedResponse = validatePayload<Dto>(cached.payload) ?: throw cause
                cached.payload
            }
        }
        return transform(decodedResponse ?: ApiDecoder.json.decodeFromString(payload))
    }

    private suspend fun <T> currentResource(block: suspend () -> T?): CurrentResourceResult<T> = try {
        block()?.let { CurrentResourceResult.Ready(it) } ?: CurrentResourceResult.Absent
    } catch (cause: CancellationException) {
        throw cause
    } catch (cause: AppException) {
        when (cause.error) {
            AppError.NotFound, AppError.Empty -> CurrentResourceResult.Absent
            else -> CurrentResourceResult.Failure(cause.error, cause.isRetryableRequestFailure)
        }
    }

    private suspend fun bestEffort(block: suspend () -> Unit) {
        try {
            block()
        } catch (cause: CancellationException) {
            throw cause
        } catch (_: Exception) {
            // Room remains a fallback tier; a disk write failure must not fail a valid network response.
        }
    }

    private suspend fun <T> fallback(block: suspend () -> T): T? = try {
        block()
    } catch (cause: CancellationException) {
        throw cause
    } catch (_: Exception) {
        null
    }

    private inline fun <reified T> validatePayload(payload: String): T? = try {
        ApiDecoder.json.decodeFromString(payload)
    } catch (_: Exception) {
        null
    }

    private fun now(): Long = System.currentTimeMillis()

    private companion object {
        const val METADATA_CAPACITY_BYTES = 8 * 1024 * 1024
        const val ARTWORK_MEMORY_CAPACITY_BYTES = 24 * 1024 * 1024
        const val PAGE_SIZE = 50
        const val FOLDER_SCAN_PAGE_SIZE = 500
        const val MAX_FOLDER_SCAN_PAGES = 32
        const val FAVORITE_PAGE_SIZE = 50
        const val FAVORITE_SORT = "favoriteAt,desc"
        const val HLS_READY_TIMEOUT_MS = 60_000L
        const val RENEW_READY_TIMEOUT_MS = 20_000L
        const val HLS_POLL_INTERVAL_MS = 1_000L
        const val MAX_HLS_VARIANT_HOPS = 3
        const val MAX_HLS_POLLS = 90

        fun defaultOnlineLyricsMatcher(): suspend (LyricsMatchRequest) -> LyricsMatchResult {
            val client = okhttp3.OkHttpClient.Builder()
                .retryOnConnectionFailure(false)
                .connectTimeout(1_200L, TimeUnit.MILLISECONDS)
                .readTimeout(1_800L, TimeUnit.MILLISECONDS)
                .writeTimeout(1_800L, TimeUnit.MILLISECONDS)
                .build()
            val coordinator = LyricsMatchCoordinator(DefaultLyricsSources.create(client))
            return coordinator::match
        }
    }
}

internal fun sizedPageSourceKey(sourceKey: String, size: Int): String {
    require(size > 0)
    return "$sourceKey:size=$size"
}

internal fun <Dto, Domain> SortedPageListDto<Dto>.toDomainPage(
    page: Int,
    pageSize: Int,
    transform: (Dto) -> Domain,
): Page<Domain> {
    require(pageSize > 0)
    return Page(list.map(transform), page, pageSize, total, sort)
}

internal suspend fun resolveLyricsWithFallback(
    onlineMatchingEnabled: Boolean,
    online: suspend () -> CurrentLyrics?,
    firstParty: suspend () -> CurrentResourceResult<CurrentLyrics>,
): CurrentResourceResult<CurrentLyrics> {
    if (!onlineMatchingEnabled) return firstParty()
    return try {
        online()?.let { CurrentResourceResult.Ready(it) } ?: firstParty()
    } catch (cause: CancellationException) {
        throw cause
    } catch (_: Exception) {
        firstParty()
    }
}
