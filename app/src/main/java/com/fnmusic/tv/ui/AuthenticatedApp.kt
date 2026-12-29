package com.fnmusic.tv.ui

import android.graphics.Bitmap
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.key
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Border
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Text
import com.fnmusic.tv.AuthenticatedAppDependencies
import com.fnmusic.tv.R
import com.fnmusic.tv.core.data.preferences.RecentlyPlayedTrack
import com.fnmusic.tv.core.data.repository.FolderEntry
import com.fnmusic.tv.core.data.repository.FolderFile
import com.fnmusic.tv.core.data.repository.FolderListing
import com.fnmusic.tv.core.data.repository.SessionState
import com.fnmusic.tv.core.model.Album
import com.fnmusic.tv.core.model.AppError
import com.fnmusic.tv.core.model.AppException
import com.fnmusic.tv.core.model.Artist
import com.fnmusic.tv.core.model.CoverVariant
import com.fnmusic.tv.core.model.Page
import com.fnmusic.tv.core.model.Playlist
import com.fnmusic.tv.core.model.SearchResults
import com.fnmusic.tv.core.model.Track
import com.fnmusic.tv.core.model.audioFormatLabel
import com.fnmusic.tv.core.model.preferences.HomeEntry
import com.fnmusic.tv.core.model.preferences.HomeSection
import com.fnmusic.tv.core.model.preferences.HomeVisibility
import com.fnmusic.tv.core.model.playback.QueueSource
import com.fnmusic.tv.core.model.playback.QueueKind
import com.fnmusic.tv.core.model.playback.MAX_ACTIVE_QUEUE_ITEMS
import com.fnmusic.tv.core.model.playback.QueuePageItem
import com.fnmusic.tv.core.model.playback.QueuePageSegment
import com.fnmusic.tv.core.model.playback.boundedQueueWindow
import com.fnmusic.tv.core.playback.PlaybackUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

private val LocalAuthenticatedDependencies = staticCompositionLocalOf<AuthenticatedAppDependencies> {
    error("Missing authenticated app dependencies")
}

internal val LocalLibraryRetainedState = staticCompositionLocalOf<LibraryRetainedStateStore> {
    error("Missing library retained state")
}

private const val FULL_CATALOG_PAGE_SIZE = 12

@Composable
internal fun AuthenticatedApp(
    container: AuthenticatedAppDependencies,
    session: SessionState.SignedIn,
    playback: PlaybackUiState,
    onExitApplication: () -> Unit,
) {
    var stack by remember(session.user.guid) { mutableStateOf(listOf<LibraryRoute>(LibraryRoute.Home)) }
    var lastHomeBackAt by remember(session.user.guid) { mutableStateOf(0L) }
    val route = stack.last()
    val context = LocalContext.current
    val stateHolder = rememberSaveableStateHolder()
    val retainedScope = rememberCoroutineScope()
    val retainedState = remember(session.user.guid, retainedScope) {
        LibraryRetainedStateStore(retainedScope)
    }
    val routeStateLifecycle = remember(session.user.guid) { LibraryRouteStateLifecycle() }
    val playerVisualContinuity = remember(session.user.guid) { PlayerVisualContinuity() }
    val open: (LibraryRoute) -> Unit = { stack = stack + it }
    val root: (LibraryRoute) -> Unit = { stack = listOf(it) }
    val back: () -> Unit = { if (stack.size > 1) stack = stack.dropLast(1) }
    LaunchedEffect(route) {
        container.updateController.setAutomaticPromptAllowed(route !is LibraryRoute.Player)
    }
    DisposableEffect(container.updateController) {
        onDispose { container.updateController.setAutomaticPromptAllowed(true) }
    }
    LaunchedEffect(route.storageKey()) { lastHomeBackAt = 0L }
    LaunchedEffect(stack) {
        routeStateLifecycle.update(stack).forEach { removedRoute ->
            stateHolder.removeState(removedRoute.storageKey())
            retainedState.remove(removedRoute.retainedStateKeys())
        }
    }
    BackHandler {
        when {
            stack.size > 1 -> stack = stack.dropLast(1)
            route == LibraryRoute.My -> root(LibraryRoute.Home)
            route == LibraryRoute.Home -> {
                val now = SystemClock.elapsedRealtime()
                if (isHomeBackConfirmed(lastHomeBackAt, now)) {
                    lastHomeBackAt = 0L
                    onExitApplication()
                } else {
                    lastHomeBackAt = now
                    Toast.makeText(context, "再按一次退出", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    LaunchedEffect(playback.error) {
        if (playback.error?.requiresSessionVerification == true) {
            container.authenticatedActions.verifyCurrentSession()
        }
    }
    val nowPlayingIdentity = playback.nowPlayingIdentity
    LaunchedEffect(nowPlayingIdentity?.namespace) {
        nowPlayingIdentity?.namespace?.let(container.recentlyPlayedStore::bindNamespace)
    }
    LaunchedEffect(nowPlayingIdentity?.namespace, nowPlayingIdentity?.mediaId, playback.isPlaying) {
        val identity = nowPlayingIdentity
        if (playback.isPlaying && identity != null && identity.mediaId.isNotBlank()) {
            container.recentlyPlayedStore.record(
                namespace = identity.namespace,
                track = RecentlyPlayedTrack(
                    mediaId = identity.mediaId,
                    title = identity.title,
                    artist = identity.artist,
                    coverId = identity.coverId,
                ),
            )
        }
    }

    stateHolder.SaveableStateProvider(route.storageKey()) {
        CompositionLocalProvider(
            LocalAuthenticatedDependencies provides container,
            LocalLibraryRetainedState provides retainedState,
        ) {
            when (route) {
        LibraryRoute.Home -> BrowseHome(
            container,
            playback,
            onMy = { root(LibraryRoute.My) },
            onFavorites = { open(LibraryRoute.Favorites) },
            onAll = { open(LibraryRoute.AllPlaylists) },
            onPlaylist = { open(LibraryRoute.PlaylistDetail(it)) },
            onAlbum = { open(LibraryRoute.AlbumDetail(it)) },
            onPlayer = { open(LibraryRoute.Player(null)) },
            onSearch = { open(LibraryRoute.Search(it)) },
        )
        LibraryRoute.My -> BrowseMy(
            container,
            session,
            playback,
            onHome = { root(LibraryRoute.Home) },
            onArtists = { open(LibraryRoute.Artists) },
            onAlbums = { open(LibraryRoute.Albums) },
            onAllTracks = { open(LibraryRoute.AllTracks) },
            onFolders = { open(LibraryRoute.Folders) },
            onArtist = { open(LibraryRoute.ArtistDetail(it)) },
            onAlbum = { open(LibraryRoute.AlbumDetail(it)) },
            onSettings = { open(LibraryRoute.Settings) },
            onPlayer = { open(LibraryRoute.Player(null)) },
        )
        LibraryRoute.AllPlaylists -> AllPlaylists(container, onOpen = { open(LibraryRoute.PlaylistDetail(it)) })
        is LibraryRoute.PlaylistDetail -> TrackCollection(
            container = container,
            stateKey = "playlist:${route.playlist.guid.value}:tracks",
            title = route.playlist.name,
            coverId = route.playlist.coverId,
            loader = { container.musicRepository.playlistTracks(route.playlist.guid.value, it) },
            queueSource = { sort -> QueueSource.Playlist(route.playlist.guid.value, sort) },
            onPlayer = { open(LibraryRoute.Player(it)) },
            detailHeader = TrackDetailHeader(
                kind = "歌单",
                declaredTrackCount = route.playlist.trackCount,
                onBack = back,
            ),
        )
        LibraryRoute.Artists -> ArtistGrid(container, onOpen = { open(LibraryRoute.ArtistDetail(it)) })
        LibraryRoute.Albums -> AlbumGrid(container, onOpen = { open(LibraryRoute.AlbumDetail(it)) })
        LibraryRoute.AllTracks -> TrackCollection(
            container = container,
            stateKey = "all-tracks",
            title = "全部歌曲",
            coverId = null,
            loader = container.musicRepository::allTracks,
            queueSource = QueueSource::LibraryAllTracks,
            onPlayer = { open(LibraryRoute.Player(it)) },
            detailHeader = TrackDetailHeader(
                kind = "音乐库",
                artworkFallback = CollectionArtworkFallback.Collection,
                onBack = back,
            ),
            primaryAction = TrackCollectionPrimaryAction.StartRoam {
                open(LibraryRoute.Player(null))
            },
        )
        LibraryRoute.Favorites -> {
            val favoriteState by container.musicRepository.favoriteState.collectAsStateWithLifecycle()
            TrackCollection(
                container = container,
                stateKey = "favorites:tracks",
                title = "收藏",
                loader = container.musicRepository::favoriteTracks,
                queueSource = QueueSource::Favorites,
                onPlayer = { open(LibraryRoute.Player(it)) },
                detailHeader = TrackDetailHeader(
                    kind = "收藏",
                    artworkFallback = CollectionArtworkFallback.Favorites,
                    onBack = back,
                ),
                contentRevision = favoriteState.revision,
                emptyMessage = "还没有收藏歌曲",
            )
        }
        is LibraryRoute.ArtistDetail -> ArtistDetail(
            container = container,
            artist = route.artist,
            onBack = back,
            onAlbum = { open(LibraryRoute.AlbumDetail(it)) },
            onPlayer = { open(LibraryRoute.Player(it)) },
        )
        is LibraryRoute.AlbumDetail -> TrackCollection(
            container = container,
            stateKey = "album:${route.album.guid.value}:tracks",
            title = route.album.name,
            subtitle = route.album.artistName.orEmpty(),
            coverId = route.album.coverId,
            loader = { container.musicRepository.albumTracks(route.album.guid.value, it) },
            queueSource = { sort -> QueueSource.Album(route.album.guid.value, sort) },
            onPlayer = { open(LibraryRoute.Player(it)) },
            detailHeader = TrackDetailHeader(
                kind = "专辑",
                extraMetadata = route.album.releaseDate,
                declaredTrackCount = route.album.trackCount,
                onBack = back,
            ),
        )
        is LibraryRoute.Player -> ImmersivePlayer(
            container = container,
            playback = playback,
            visualContinuity = playerVisualContinuity,
            onExitRoam = {
                retainedScope.launch {
                    stack = if (container.playbackController.exitRoamDurably()) {
                        stack.dropLast(1) + LibraryRoute.Player(null)
                    } else {
                        listOf(LibraryRoute.Home)
                    }
                }
            },
            onSearchArtist = { open(LibraryRoute.Search(it)) },
        )
        is LibraryRoute.Search -> SearchScreen(
            container = container,
            initialQuery = route.query,
            onBack = back,
            onArtist = { open(LibraryRoute.ArtistDetail(it)) },
            onPlaylist = { open(LibraryRoute.PlaylistDetail(it)) },
            onPlayer = { open(LibraryRoute.Player(it)) },
        )
        LibraryRoute.Folders -> FolderBrowser(
            container = container,
            path = null,
            onBack = back,
            onFolder = { open(LibraryRoute.Folder(it)) },
            onPlayer = { open(LibraryRoute.Player(it)) },
        )
        is LibraryRoute.Folder -> FolderBrowser(
            container = container,
            path = route.path,
            onBack = back,
            onFolder = { open(LibraryRoute.Folder(it)) },
            onPlayer = { open(LibraryRoute.Player(it)) },
        )
                LibraryRoute.Settings -> SettingsScreen(container)
            }
        }
    }
}

@Composable
private fun LibraryTopBar(
    playback: PlaybackUiState,
    selectedHome: Boolean,
    onHome: () -> Unit,
    onMy: () -> Unit,
    onPlayer: () -> Unit,
    modifier: Modifier = Modifier,
    nowPlayingFocus: FocusRequester,
    homeTabFocus: FocusRequester,
    myTabFocus: FocusRequester,
    contentDownFocus: FocusRequester,
) {
    Row(
        Modifier.fillMaxWidth().height(70.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (playback.hasMedia) {
            NowPlayingPill(
                playback = playback,
                onClick = onPlayer,
                modifier = modifier
                    .focusProperties {
                        right = homeTabFocus
                        down = contentDownFocus
                    }
                    .focusRequester(nowPlayingFocus),
            )
        } else {
            Spacer(Modifier)
        }
        SegmentedLibraryTabs(
            selectedHome = selectedHome,
            playbackAvailable = playback.hasMedia,
            homeFocus = homeTabFocus,
            myFocus = myTabFocus,
            nowPlayingFocus = nowPlayingFocus,
            contentDownFocus = contentDownFocus,
            onHome = onHome,
            onMy = onMy,
        )
    }
}

@Composable
private fun SegmentedLibraryTabs(
    selectedHome: Boolean,
    playbackAvailable: Boolean,
    homeFocus: FocusRequester,
    myFocus: FocusRequester,
    nowPlayingFocus: FocusRequester,
    contentDownFocus: FocusRequester,
    onHome: () -> Unit,
    onMy: () -> Unit,
    leftOfHomeFocus: FocusRequester? = null,
) {
    val containerShape = CircleShape
    Row(
        modifier = Modifier
            .size(width = 162.dp, height = 49.dp)
            .background(FnColors.Surface, containerShape)
            .border(0.5.dp, FnColors.Border.copy(alpha = 0.6f), containerShape)
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LibraryTab(
            label = "首页",
            selected = selectedHome,
            modifier = Modifier
                .focusProperties {
                    left = leftOfHomeFocus ?: if (playbackAvailable) nowPlayingFocus else FocusRequester.Cancel
                    right = myFocus
                    down = contentDownFocus
                }
                .focusRequester(homeFocus),
            onClick = { if (!selectedHome) onHome() },
        )
        LibraryTab(
            label = "我的",
            selected = !selectedHome,
            modifier = Modifier
                .focusProperties {
                    left = homeFocus
                    right = FocusRequester.Cancel
                    down = contentDownFocus
                }
                .focusRequester(myFocus),
            onClick = { if (selectedHome) onMy() },
        )
    }
}

@Composable
private fun LibraryTab(
    label: String,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val shape = CircleShape
    Button(
        onClick = onClick,
        modifier = modifier
            .size(width = 78.dp, height = 43.dp)
            .semantics { this.selected = selected },
        shape = ButtonDefaults.shape(shape, shape, shape, shape, shape),
        scale = ButtonDefaults.scale(focusedScale = 1.025f),
        colors = ButtonDefaults.colors(
            containerColor = if (selected) FnColors.Coral else Color.Transparent,
            contentColor = if (selected) FnColors.CheckText else FnColors.Muted,
            focusedContainerColor = if (selected) FnColors.Coral else FnColors.FocusFill,
            focusedContentColor = if (selected) FnColors.CheckText else FnColors.Text,
            pressedContainerColor = FnColors.Coral,
            pressedContentColor = FnColors.CheckText,
        ),
        border = ButtonDefaults.border(
            border = Border(BorderStroke(0.dp, Color.Transparent), shape = shape),
            focusedBorder = Border(BorderStroke(1.5.dp, FnColors.Coral), shape = shape),
            pressedBorder = Border(BorderStroke(1.5.dp, FnColors.Coral), shape = shape),
        ),
        contentPadding = PaddingValues(0.dp),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(label, fontSize = 21.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
        }
    }
}

@Composable
internal fun NowPlayingPill(
    playback: PlaybackUiState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onTitleTextLayout: (TextLayoutResult) -> Unit = {},
) {
    val shape = CircleShape
    val coverId = playback.coverId
    val fontScale = LocalDensity.current.fontScale
    val pillHeight = (42f + (fontScale - 1f).coerceAtLeast(0f) * 28f).dp
    Button(
        onClick = onClick,
        modifier = modifier
            .size(width = 186.dp, height = pillHeight)
            .semantics { contentDescription = "当前播放：${playback.title}" },
        shape = ButtonDefaults.shape(shape, shape, shape, shape, shape),
        scale = ButtonDefaults.scale(focusedScale = 1.04f),
        colors = ButtonDefaults.colors(
            containerColor = FnColors.Surface,
            contentColor = FnColors.Text,
            focusedContainerColor = FnColors.FocusFill,
            focusedContentColor = FnColors.Text,
            pressedContainerColor = FnColors.FocusFill,
            pressedContentColor = FnColors.Text,
        ),
        border = ButtonDefaults.border(
            border = Border(BorderStroke(0.5.dp, FnColors.Border), shape = shape),
            focusedBorder = Border(BorderStroke(1.5.dp, FnColors.Coral), shape = shape),
            pressedBorder = Border(BorderStroke(1.5.dp, FnColors.Coral), shape = shape),
        ),
        contentPadding = PaddingValues(start = 5.dp, top = 4.5.dp, end = 9.dp, bottom = 4.5.dp),
    ) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            if (coverId != null) {
                RemoteArtwork(
                    container = LocalAuthenticatedDependencies.current,
                    coverId = coverId,
                    variant = CoverVariant.Compact,
                    modifier = Modifier.size(27.dp),
                    shape = CircleShape,
                    contentScale = ContentScale.Crop,
                    placeholderContent = { NowPlayingArtworkFallback(playback.title) },
                )
            } else {
                NowPlayingArtworkFallback(playback.title)
            }
            Spacer(Modifier.width(7.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(3.5.dp).background(if (playback.isPlaying) FnColors.Coral else FnColors.Muted, CircleShape))
                    Spacer(Modifier.width(3.5.dp))
                    Text(
                        if (playback.isPlaying) "正在播放" else "已暂停",
                        color = FnColors.Muted,
                        fontSize = 9.sp,
                        lineHeight = 9.sp,
                        style = TextStyle(
                            fontFamily = LocalAppFontFamily.current,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.height(1.5.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        playback.title.ifBlank { "正在播放" },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(
                            fontFamily = LocalAppFontFamily.current,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = onTitleTextLayout,
                        modifier = Modifier.weight(1f),
                    )
                    if (playback.artist.isNotBlank()) {
                        Spacer(Modifier.width(4.5.dp))
                        Text(
                            playback.artist,
                            color = FnColors.Muted,
                            fontSize = 9.sp,
                            lineHeight = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(0.62f, fill = false),
                        )
                    }
                }
            }
            Spacer(Modifier.width(5.dp))
            Text("›", color = FnColors.Text, fontSize = 17.sp, lineHeight = 17.sp)
        }
    }
}

@Composable
private fun NowPlayingArtworkFallback(title: String) {
    Box(
        Modifier.size(27.dp).background(FnColors.IconBackdrop, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            title.trim().take(1).ifBlank { "音" }.uppercase(),
            color = FnColors.Teal,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun BrowseHome(
    container: AuthenticatedAppDependencies,
    playback: PlaybackUiState,
    onMy: () -> Unit,
    onFavorites: () -> Unit,
    onAll: () -> Unit,
    onPlaylist: (Playlist) -> Unit,
    onAlbum: (Album) -> Unit,
    onPlayer: () -> Unit,
    onSearch: (String) -> Unit,
) {
    val retainedStore = LocalLibraryRetainedState.current
    val context = LocalContext.current
    val preferences by container.appPreferences.state.collectAsStateWithLifecycle()
    val visibility = preferences.homeVisibility
    val playlistState = retainedStore.list<Playlist>("playlists")
    val albumState = retainedStore.paged<Album>("grid:albums")
    val favoritePreviewState = retainedStore.paged<Track>("home:favorites-preview")
    val recentTracksState = retainedStore.paged<Track>("home:recent-tracks")
    val favoriteLibraryState by container.musicRepository.favoriteState.collectAsStateWithLifecycle()
    val playlistSnapshot = playlistState.snapshot
    val playlists = playlistSnapshot.entries
    val albums = albumState.snapshot.entries
    val favoriteTracks = favoritePreviewState.snapshot.entries
    val recentTracksSnapshot = recentTracksState.snapshot
    val recentTracks = recentTracksSnapshot.entries.take(HOME_RECENT_TRACK_LIMIT)
    val recentSection = recentTracksSection(recentTracksSnapshot.initialLoadCompleted, recentTracks.size)
    val recentAlbums = albums.take(HOME_RECENT_ALBUM_LIMIT)
    val recentAlbumsLoaded = albumState.snapshot.initialLoadCompleted
    val recentlyPlayedState by container.recentlyPlayedStore.state.collectAsStateWithLifecycle()
    val recentPlayed = recentlyPlayedState.items.take(HOME_RECENT_PLAYED_LIMIT)
    val roamArtwork = remember(albums, playlists) {
        featureArtworkSlots(
            primary = albums.map { FeatureArtworkItem(it.name, it.coverId) },
            fallback = playlists.map { FeatureArtworkItem(it.name, it.coverId) },
        )
    }
    val favoriteArtwork = remember(favoriteTracks) {
        featureArtworkSlots(
            primary = favoriteTracks.map { FeatureArtworkItem(it.title, it.coverId) },
        )
    }
    val playlistArtwork = remember(playlists) {
        featureArtworkSlots(primary = playlists.map { FeatureArtworkItem(it.name, it.coverId) })
    }
    val recentPlayedArtwork = remember(albums, playlists, playback.nowPlayingIdentity?.coverId, playback.title) {
        featureArtworkSlots(
            primary = listOfNotNull(
                playback.nowPlayingIdentity?.coverId?.let { FeatureArtworkItem(playback.title, it) },
            ) + albums.map { FeatureArtworkItem(it.name, it.coverId) },
            fallback = playlists.map { FeatureArtworkItem(it.name, it.coverId) },
        )
    }
    var actionError by remember { mutableStateOf<AppError?>(null) }
    var roamActionRunning by remember { mutableStateOf(false) }
    var focusedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var initialFocusRequested by remember { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val contentFocus = remember { FocusRequester() }
    val searchFieldFocus = remember { FocusRequester() }
    val searchSubmitFocus = remember { FocusRequester() }
    val nowPlayingFocus = remember { FocusRequester() }
    val homeTabFocus = remember { FocusRequester() }
    val myTabFocus = remember { FocusRequester() }
    val roamFocus = remember { FocusRequester() }
    val favoritesFocus = remember { FocusRequester() }
    val recentPlayedEntryFocus = remember { FocusRequester() }
    val playlistsEntryFocus = remember { FocusRequester() }
    val recentPlayedRowFocus = remember { FocusRequester() }
    val recentRowFocus = remember { FocusRequester() }
    val albumRowFocus = remember { FocusRequester() }
    val myPlaylistsRowFocus = remember { FocusRequester() }
    val nowPlayingEntryFocus = remember { FocusRequester() }
    val nowPlayingCardArtwork = remember(playback.nowPlayingIdentity?.coverId, playback.title) {
        featureArtworkSlots(
            primary = listOfNotNull(
                playback.nowPlayingIdentity?.coverId?.let { FeatureArtworkItem(playback.title, it) },
            ),
        )
    }
    // “听点什么”卡片按用户配置的顺序排列；无当前播放时“最近在听”不占位，有当前播放时“最近播放”不占位
    val homeEntries: List<Pair<String, FocusRequester>> = buildList {
        visibility.entries.forEach { entry ->
            when (entry) {
                HomeEntry.RecentListening -> if (playback.hasMedia) {
                    add(HOME_CARD_NOW_PLAYING to nowPlayingEntryFocus)
                }
                HomeEntry.Roam -> add(HOME_CARD_ROAM to roamFocus)
                HomeEntry.Favorites -> add(HOME_CARD_FAVORITES to favoritesFocus)
                HomeEntry.RecentPlayed -> if (!playback.hasMedia) {
                    add(HOME_CARD_RECENT_PLAYED to recentPlayedEntryFocus)
                }
                HomeEntry.Playlists -> add(HOME_CARD_PLAYLISTS to playlistsEntryFocus)
            }
        }
    }
    val rowOneFirstFocus = homeEntries.firstOrNull()?.second
    val rowTwoFirstFocus = homeEntries.getOrNull(2)?.second
    val firstEntryFocus = rowOneFirstFocus ?: rowTwoFirstFocus
    val sectionUpFocus = rowTwoFirstFocus ?: rowOneFirstFocus ?: homeTabFocus
    val focusableSections = homeFocusableSections(
        visibility = visibility,
        hasRecentPlayed = recentPlayed.isNotEmpty(),
        hasRecentTracks = recentTracks.isNotEmpty(),
        hasRecentAlbums = recentAlbums.isNotEmpty(),
        hasMyPlaylists = playlists.isNotEmpty(),
    )
    val sectionFocusOrder: List<Pair<HomeSection, FocusRequester>> = focusableSections.map { section ->
        section to when (section) {
            HomeSection.RecentPlayed -> recentPlayedRowFocus
            HomeSection.RecentAddedTracks -> recentRowFocus
            HomeSection.RecentAddedAlbums -> albumRowFocus
            HomeSection.MyPlaylists -> myPlaylistsRowFocus
        }
    }
    val firstSectionFocus = sectionFocusOrder.firstOrNull()?.second
    fun sectionUpTarget(section: HomeSection): FocusRequester {
        val index = sectionFocusOrder.indexOfFirst { it.first == section }
        return sectionFocusOrder.getOrNull(index - 1)?.second ?: sectionUpFocus
    }
    fun sectionDownTarget(section: HomeSection): FocusRequester? {
        val index = sectionFocusOrder.indexOfFirst { it.first == section }
        return sectionFocusOrder.getOrNull(index + 1)?.second
    }
    fun homeCardFocusModifier(index: Int, key: String, focus: FocusRequester): Modifier = Modifier
        .focusProperties {
            // 左列向上回搜索胶囊，右列向上回“首页”tab
            up = homeEntries.getOrNull(index - 2)?.second
                ?: if (index % 2 == 0) searchFieldFocus else homeTabFocus
            down = homeEntries.getOrNull(index + 2)?.second ?: firstSectionFocus ?: FocusRequester.Cancel
            left = if (index % 2 == 1) {
                homeEntries.getOrNull(index - 1)?.second ?: FocusRequester.Cancel
            } else {
                FocusRequester.Cancel
            }
            right = if (index % 2 == 0) {
                homeEntries.getOrNull(index + 1)?.second ?: FocusRequester.Cancel
            } else {
                FocusRequester.Cancel
            }
        }
        .focusRequester(focus)
        .then(if (focusedKey == key) Modifier.focusRequester(contentFocus) else Modifier)
        .onFocusChanged { if (it.isFocused) focusedKey = key }
    val contentScroll = rememberScrollState()
    val scope = rememberCoroutineScope()

    fun playRecentTrack(track: Track) {
        scope.launch {
            val queue = runCatching { container.musicRepository.prepareQueue(recentTracks) }
                .getOrElse { failure ->
                    actionError = (failure as? AppException)?.error ?: AppError.Unknown(failure.message)
                    return@launch
                }
            val startIndex = queue.indexOfFirst { it.track.guid == track.guid }
            if (startIndex < 0) {
                actionError = AppError.UnavailableTrack
                return@launch
            }
            val transition = runCatching { container.playbackController.playQueue(queue, startIndex) }
                .getOrElse { failure ->
                    actionError = AppError.Unknown(failure.message)
                    return@launch
                }
            if (transition == null) {
                actionError = AppError.TranscodeUnavailable
                return@launch
            }
            runCatching { transition.awaitCommitted() }
                .onSuccess {
                    actionError = null
                    onPlayer()
                }
                .onFailure { actionError = AppError.Unknown(it.message) }
        }
    }
    LaunchedEffect(Unit) {
        retainedStore.loadListOnce(playlistState, container.musicRepository::playlists)
        retainedStore.loadFirstPageOnce(
            albumState,
            { page -> container.musicRepository.albums(page, FULL_CATALOG_PAGE_SIZE) },
        ) { it.guid.value }
        retainedStore.loadFirstPageOnce(
            recentTracksState,
            container.musicRepository::recentlyAddedTracks,
        ) { it.guid.value }
    }
    LaunchedEffect(favoriteLibraryState.revision) {
        retainedStore.loadFirstPageForRevision(
            state = favoritePreviewState,
            revision = favoriteLibraryState.revision,
            loader = container.musicRepository::favoriteTracks,
            key = { it.guid.value },
        )
    }
    LaunchedEffect(playback.hasMedia, focusedKey, visibility, recentPlayed, recentTracks, recentAlbums) {
        if (initialFocusRequested) return@LaunchedEffect
        val availableKeys = buildList {
            addAll(homeEntries.map { it.first })
            focusableSections.forEach { section ->
                when (section) {
                    HomeSection.RecentPlayed -> addAll(recentPlayed.indices.map { "recent-played:$it" })
                    HomeSection.RecentAddedTracks -> addAll(recentTracks.map { "recent:${it.guid.value}" })
                    HomeSection.RecentAddedAlbums -> addAll(recentAlbums.map { "album:${it.guid.value}" })
                    HomeSection.MyPlaylists -> addAll(playlists.map { "playlist:${it.guid.value}" })
                }
            }
        }
        focusedKey = focusedKey?.takeIf(availableKeys::contains) ?: availableKeys.firstOrNull()
        yield()
        if (focusedKey != null) {
            runCatching { contentFocus.requestFocus() }
            initialFocusRequested = true
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 64.dp, vertical = 24.dp)) {
        Row(
            Modifier.fillMaxWidth().height(70.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HomeSearchEntry(
                value = searchQuery,
                onValueChange = { searchQuery = it.take(80) },
                onSubmit = { keyword ->
                    searchQuery = keyword
                    onSearch(keyword)
                },
                entryFocus = searchFieldFocus,
                submitFocus = searchSubmitFocus,
                upFocus = null,
                downFocus = firstEntryFocus ?: firstSectionFocus ?: contentFocus,
                getRightFocus = { homeTabFocus },
            )
            SegmentedLibraryTabs(
                selectedHome = true,
                playbackAvailable = false,
                homeFocus = homeTabFocus,
                myFocus = myTabFocus,
                nowPlayingFocus = nowPlayingFocus,
                contentDownFocus = firstEntryFocus ?: firstSectionFocus ?: contentFocus,
                leftOfHomeFocus = searchFieldFocus,
                onHome = {},
                onMy = onMy,
            )
        }
        Spacer(Modifier.height(12.dp))
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(contentScroll),
        ) {
            Text("听点什么", fontSize = 34.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            homeEntries.chunked(2).forEachIndexed { rowIndex, rowEntries ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    rowEntries.forEachIndexed { slot, entry ->
                        val index = rowIndex * 2 + slot
                        HomeEntrySlot(
                            entryKey = entry.first,
                            focusModifier = homeCardFocusModifier(index, entry.first, entry.second),
                            playback = playback,
                            nowPlayingArtwork = nowPlayingCardArtwork,
                            roamArtwork = roamArtwork,
                            favoriteArtwork = favoriteArtwork,
                            recentPlayedArtwork = recentPlayedArtwork,
                            playlistArtwork = playlistArtwork,
                            onNowPlaying = onPlayer,
                            onRoam = {
                                if (playback.queueKind == QueueKind.Roam) {
                                    onPlayer()
                                } else if (!roamActionRunning && !playback.roamBusy) {
                                    roamActionRunning = true
                                    scope.launch {
                                        try {
                                            if (container.playbackController.startRoam()) {
                                                actionError = null
                                                onPlayer()
                                            } else {
                                                actionError = container.playbackController.state.value.roamError
                                                    ?: AppError.Unknown()
                                            }
                                        } finally {
                                            roamActionRunning = false
                                        }
                                    }
                                }
                            },
                            onFavorites = onFavorites,
                            onRecentPlayed = {
                                if (playback.hasMedia) {
                                    onPlayer()
                                } else {
                                    Toast.makeText(context, "还没有播放记录", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onPlaylists = onAll,
                        )
                    }
                }
                Spacer(Modifier.height(if (rowIndex == 0) 14.dp else 18.dp))
            }
            Spacer(Modifier.height(18.dp))
            visibility.sections.forEach { section ->
                when (section) {
                    HomeSection.RecentPlayed -> {
                        Text("最近播放", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        if (recentPlayed.isEmpty()) {
                            Text("还没有播放记录", color = FnColors.Muted, fontSize = 14.sp)
                        } else {
                            LazyRow(
                                contentPadding = PaddingValues(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(18.dp),
                            ) {
                                itemsIndexed(
                                    recentPlayed,
                                    key = { _, item -> "recent-played:${item.mediaId}" },
                                ) { index, item ->
                                    val key = "recent-played:$index"
                                    HomePlaylistLockup(
                                        title = item.title.ifBlank { "未知歌曲" },
                                        subtitle = item.artist.ifBlank { "最近播放" },
                                        coverId = item.coverId,
                                        modifier = Modifier
                                            .focusProperties {
                                                up = sectionUpTarget(HomeSection.RecentPlayed)
                                                down = sectionDownTarget(HomeSection.RecentPlayed)
                                                    ?: FocusRequester.Cancel
                                            }
                                            .then(
                                                if (index == 0) {
                                                    Modifier.focusRequester(recentPlayedRowFocus)
                                                } else {
                                                    Modifier
                                                },
                                            )
                                            .then(if (focusedKey == key) Modifier.focusRequester(contentFocus) else Modifier)
                                            .onFocusChanged { if (it.isFocused) focusedKey = key },
                                        onClick = {
                                            focusedKey = key
                                            scope.launch {
                                                val queueIndex = playback.queueItems.indexOfFirst { it.mediaId == item.mediaId }
                                                if (queueIndex >= 0) {
                                                    container.playbackController.selectQueueItem(queueIndex)
                                                    onPlayer()
                                                    return@launch
                                                }
                                                val track = runCatching {
                                                    container.musicRepository.trackMetadata(item.mediaId)
                                                }.getOrElse {
                                                    Toast.makeText(context, "播放失败", Toast.LENGTH_SHORT).show()
                                                    return@launch
                                                }
                                                val queue = runCatching {
                                                    container.musicRepository.prepareQueue(listOf(track))
                                                }.getOrElse {
                                                    Toast.makeText(context, "播放失败", Toast.LENGTH_SHORT).show()
                                                    return@launch
                                                }
                                                val transition = runCatching {
                                                    container.playbackController.playQueue(queue, 0)
                                                }.getOrElse {
                                                    Toast.makeText(context, "播放失败", Toast.LENGTH_SHORT).show()
                                                    return@launch
                                                }
                                                if (transition == null) {
                                                    Toast.makeText(context, "播放失败", Toast.LENGTH_SHORT).show()
                                                    return@launch
                                                }
                                                runCatching { transition.awaitCommitted() }
                                                    .onSuccess { onPlayer() }
                                                    .onFailure { Toast.makeText(context, "播放失败", Toast.LENGTH_SHORT).show() }
                                            }
                                        },
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                    }
                    HomeSection.RecentAddedTracks -> {
                        Text("最近添加歌曲", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        when (recentSection) {
                            RecentTracksSection.Loading -> Text(
                                "正在加载最近添加的歌曲…",
                                color = FnColors.Muted,
                                fontSize = 14.sp,
                            )
                            RecentTracksSection.Empty -> Text(
                                "音乐库里还没有歌曲",
                                color = FnColors.Muted,
                                fontSize = 14.sp,
                            )
                            RecentTracksSection.Content -> LazyRow(
                                contentPadding = PaddingValues(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(18.dp),
                            ) {
                                itemsIndexed(recentTracks, key = { _, track -> track.guid.value }) { index, track ->
                                    val key = "recent:${track.guid.value}"
                                    HomePlaylistLockup(
                                        title = track.title,
                                        subtitle = track.artistName ?: track.albumName ?: "歌曲",
                                        coverId = track.coverId,
                                        modifier = Modifier
                                            .focusProperties {
                                                up = sectionUpTarget(HomeSection.RecentAddedTracks)
                                                down = sectionDownTarget(HomeSection.RecentAddedTracks)
                                                    ?: FocusRequester.Cancel
                                            }
                                            .then(if (index == 0) Modifier.focusRequester(recentRowFocus) else Modifier)
                                            .then(if (focusedKey == key) Modifier.focusRequester(contentFocus) else Modifier)
                                            .onFocusChanged { if (it.isFocused) focusedKey = key },
                                        onClick = {
                                            focusedKey = key
                                            playRecentTrack(track)
                                        },
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                    }
                    HomeSection.RecentAddedAlbums -> {
                        Text("最近添加专辑", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        when {
                            recentAlbums.isNotEmpty() -> LazyRow(
                                contentPadding = PaddingValues(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(18.dp),
                            ) {
                                itemsIndexed(recentAlbums, key = { _, album -> album.guid.value }) { index, album ->
                                    val key = "album:${album.guid.value}"
                                    HomePlaylistLockup(
                                        title = album.name,
                                        subtitle = album.artistName ?: "专辑",
                                        coverId = album.coverId,
                                        modifier = Modifier
                                            .focusProperties {
                                                up = sectionUpTarget(HomeSection.RecentAddedAlbums)
                                                down = sectionDownTarget(HomeSection.RecentAddedAlbums)
                                                    ?: FocusRequester.Cancel
                                            }
                                            .then(if (index == 0) Modifier.focusRequester(albumRowFocus) else Modifier)
                                            .then(if (focusedKey == key) Modifier.focusRequester(contentFocus) else Modifier)
                                            .onFocusChanged { if (it.isFocused) focusedKey = key },
                                        onClick = {
                                            focusedKey = key
                                            onAlbum(album)
                                        },
                                    )
                                }
                            }
                            recentAlbumsLoaded -> Text(
                                "音乐库里还没有专辑",
                                color = FnColors.Muted,
                                fontSize = 14.sp,
                            )
                            else -> Text(
                                "正在加载最近添加的专辑…",
                                color = FnColors.Muted,
                                fontSize = 14.sp,
                            )
                        }
                        Spacer(Modifier.height(18.dp))
                    }
                    HomeSection.MyPlaylists -> {
                        Text("我的歌单", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        when {
                            playlists.isNotEmpty() -> LazyRow(
                                contentPadding = PaddingValues(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(18.dp),
                            ) {
                                itemsIndexed(playlists, key = { _, playlist -> "playlist:${playlist.guid.value}" }) { index, playlist ->
                                    val key = "playlist:${playlist.guid.value}"
                                    HomePlaylistLockup(
                                        title = playlist.name,
                                        subtitle = "歌单",
                                        coverId = playlist.coverId,
                                        modifier = Modifier
                                            .focusProperties {
                                                up = sectionUpTarget(HomeSection.MyPlaylists)
                                                down = sectionDownTarget(HomeSection.MyPlaylists)
                                                    ?: FocusRequester.Cancel
                                            }
                                            .then(if (index == 0) Modifier.focusRequester(myPlaylistsRowFocus) else Modifier)
                                            .then(if (focusedKey == key) Modifier.focusRequester(contentFocus) else Modifier)
                                            .onFocusChanged { if (it.isFocused) focusedKey = key },
                                        onClick = {
                                            focusedKey = key
                                            onPlaylist(playlist)
                                        },
                                    )
                                }
                            }
                            playlistSnapshot.initialLoadCompleted -> Text(
                                "音乐库里还没有歌单",
                                color = FnColors.Muted,
                                fontSize = 14.sp,
                            )
                            else -> Text(
                                "正在加载歌单…",
                                color = FnColors.Muted,
                                fontSize = 14.sp,
                            )
                        }
                        Spacer(Modifier.height(18.dp))
                    }
                }
            }
            (actionError ?: playlistSnapshot.error ?: recentTracksSnapshot.error ?: albumState.snapshot.error)
                ?.let { InlineError(it) }
        }
    }
}

/**
 * 首页左上角的搜索入口：默认是收起的小胶囊（只有图标 + “搜索”），获得焦点或点击后展开成大输入框。
 * 展开/收起只切换同一个 FocusRequester 挂载的节点，且收起前一定先把焦点交给外部目标，
 * 因此焦点不会残留在即将隐藏的控件上。
 */
@Composable
private fun HomeSearchEntry(
    value: String,
    onValueChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    entryFocus: FocusRequester,
    submitFocus: FocusRequester,
    upFocus: FocusRequester?,
    downFocus: FocusRequester?,
    getRightFocus: () -> FocusRequester?,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var pillFocused by remember { mutableStateOf(false) }
    var entryHadFocus by remember { mutableStateOf(false) }
    var areaFocused by remember { mutableStateOf(false) }

    LaunchedEffect(expanded) {
        if (!expanded) return@LaunchedEffect
        yield()
        // 展开后 requester 已重新挂到输入框上，这里把焦点接回来
        runCatching { entryFocus.requestFocus() }
    }

    if (!expanded) {
        // 固定高度，展开/收起时同一行的高度不跳动
        Box(Modifier.height(52.dp), contentAlignment = Alignment.Center) {
            val shape = RoundedCornerShape(20.dp)
            Button(
                onClick = { expanded = true },
                modifier = Modifier
                    .width(132.dp)
                    .height(40.dp)
                    .onFocusChanged {
                        pillFocused = it.isFocused
                        if (it.isFocused) expanded = true
                    }
                    .focusProperties {
                        upFocus?.let { up = it }
                        downFocus?.let { down = it }
                        left = FocusRequester.Cancel
                        right = getRightFocus() ?: FocusRequester.Cancel
                    }
                    .focusRequester(entryFocus)
                    .semantics { contentDescription = "搜索" },
                shape = ButtonDefaults.shape(shape, shape, shape, shape, shape),
                scale = ButtonDefaults.scale(focusedScale = 1.06f),
                colors = ButtonDefaults.colors(
                    containerColor = FnColors.Surface,
                    contentColor = FnColors.Muted,
                    focusedContainerColor = FnColors.FocusFill,
                    focusedContentColor = FnColors.Text,
                    pressedContainerColor = FnColors.Coral,
                    pressedContentColor = FnColors.CheckText,
                ),
                border = ButtonDefaults.border(
                    border = Border(
                        BorderStroke(1.dp, if (pillFocused) FnColors.Coral else FnColors.Border),
                        shape = shape,
                    ),
                    focusedBorder = Border(BorderStroke(1.5.dp, FnColors.Coral), shape = shape),
                    pressedBorder = Border(BorderStroke(1.5.dp, FnColors.Coral), shape = shape),
                ),
                contentPadding = PaddingValues(horizontal = 12.dp),
            ) {
                SearchGlyph(color = if (pillFocused) FnColors.Coral else FnColors.Muted)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = value.ifBlank { "搜索" },
                    color = if (pillFocused) FnColors.Text else FnColors.Muted,
                    fontSize = 13.sp,
                    lineHeight = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    } else {
        // 焦点在“输入框 ↔ 搜索按钮”之间移动时，父节点的聚合焦点会先经历一次 false
        // （旧节点失活早于新节点激活）。若在这里立即收起，刚拿到焦点的按钮会随布局一起被移除，
        // 焦点被回填到卡片上——“搜索”按钮因此永远点不上。改为延迟确认：这段时间内焦点
        // 若又回到本区域（areaFocused 变回 true），挂起的收起会被 LaunchedEffect 取消。
        LaunchedEffect(areaFocused) {
            if (areaFocused) {
                entryHadFocus = true
                return@LaunchedEffect
            }
            if (!entryHadFocus) return@LaunchedEffect
            delay(120)
            if (!areaFocused) {
                entryHadFocus = false
                expanded = false
            }
        }
        Box(
            Modifier
                .height(52.dp)
                .onFocusChanged { state -> areaFocused = state.hasFocus },
            contentAlignment = Alignment.CenterStart,
        ) {
            SearchQueryBar(
                value = value,
                onValueChange = onValueChange,
                onSubmit = {
                    expanded = false
                    if (value.isNotBlank()) onSubmit(value.trim())
                },
                placeholder = "歌曲、演唱者或歌单名",
                inputFocusRequester = entryFocus,
                submitFocusRequester = submitFocus,
                upFocus = upFocus,
                // 输入框向下先落到“搜索”按钮（编辑态按一下即可退出编辑并提交），按钮再向下进内容区
                downFocus = submitFocus,
                submitDownFocus = downFocus,
                submitRightFocus = getRightFocus(),
                inputRightFocus = getRightFocus(),
            )
        }
    }
}

@Composable
private fun SearchGlyph(color: Color) {
    Canvas(Modifier.size(15.dp)) {
        val stroke = 1.8.dp.toPx()
        val radius = size.minDimension * 0.30f
        val center = androidx.compose.ui.geometry.Offset(size.width * 0.44f, size.height * 0.44f)
        drawCircle(color = color, radius = radius, center = center, style = Stroke(width = stroke))
        drawLine(
            color = color,
            start = androidx.compose.ui.geometry.Offset(center.x + radius * 0.78f, center.y + radius * 0.78f),
            end = androidx.compose.ui.geometry.Offset(size.width * 0.92f, size.height * 0.92f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun SearchQueryBar(
    value: String,
    onValueChange: (String) -> Unit,
    onSubmit: () -> Unit,
    placeholder: String,
    inputFocusRequester: FocusRequester,
    submitFocusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    upFocus: FocusRequester? = null,
    downFocus: FocusRequester? = null,
    submitDownFocus: FocusRequester? = null,
    submitRightFocus: FocusRequester? = null,
    inputRightFocus: FocusRequester? = null,
) {
    // 有内容时右键先落到“搜索”按钮；空内容时按钮 disabled、不可聚焦，退到外部右邻（首页 tab）
    val inputRightTarget = if (value.isNotBlank()) submitFocusRequester else inputRightFocus
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TvTextField(
            value = value,
            onValueChange = onValueChange,
            label = "",
            placeholder = placeholder,
            modifier = Modifier.width(470.dp),
            upFocus = upFocus,
            downFocus = downFocus,
            // 编辑态：左键留在输入框移光标，右键退出编辑并落到 inputRightTarget（有内容时是“搜索”按钮）
            leftFocus = null,
            rightFocus = inputRightTarget,
            inputModifier = Modifier
                .focusRequester(inputFocusRequester)
                .focusProperties {
                    upFocus?.let { up = it }
                    downFocus?.let { down = it }
                    left = FocusRequester.Cancel
                    if (inputRightTarget != null) right = inputRightTarget
                },
            onSubmitShortcut = onSubmit.takeIf { value.isNotBlank() },
        )
        SearchSubmitButton(
            enabled = value.isNotBlank(),
            focusRequester = submitFocusRequester,
            leftFocus = inputFocusRequester,
            upFocus = upFocus,
            downFocus = submitDownFocus ?: downFocus,
            rightFocus = submitRightFocus,
            onClick = onSubmit,
            modifier = Modifier.height(52.dp),
        )
    }
}

@Composable
private fun SearchSubmitButton(
    enabled: Boolean,
    focusRequester: FocusRequester,
    leftFocus: FocusRequester,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    upFocus: FocusRequester? = null,
    downFocus: FocusRequester? = null,
    rightFocus: FocusRequester? = null,
) {
    val shape = RoundedCornerShape(10.dp)
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .width(92.dp)
            .focusProperties {
                upFocus?.let { up = it }
                downFocus?.let { down = it }
                left = leftFocus
                right = rightFocus ?: FocusRequester.Cancel
            }
            .focusRequester(focusRequester)
            .semantics { contentDescription = "开始搜索" },
        shape = ButtonDefaults.shape(shape, shape, shape, shape, shape),
        scale = ButtonDefaults.scale(focusedScale = 1.04f),
        colors = ButtonDefaults.colors(
            containerColor = FnColors.Surface,
            contentColor = FnColors.Text,
            focusedContainerColor = FnColors.Coral,
            focusedContentColor = FnColors.CheckText,
            pressedContainerColor = FnColors.Coral,
            pressedContentColor = FnColors.CheckText,
            disabledContainerColor = FnColors.Disabled,
            disabledContentColor = FnColors.Muted,
        ),
        border = ButtonDefaults.border(
            border = Border(BorderStroke(0.5.dp, FnColors.Border), shape = shape),
            focusedBorder = Border(BorderStroke(1.5.dp, FnColors.Coral), shape = shape),
            pressedBorder = Border(BorderStroke(1.5.dp, FnColors.Coral), shape = shape),
        ),
        contentPadding = PaddingValues(0.dp),
    ) {
        Text("搜索", fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SearchScreen(
    container: AuthenticatedAppDependencies,
    initialQuery: String,
    onBack: () -> Unit,
    onArtist: (Artist) -> Unit,
    onPlaylist: (Playlist) -> Unit,
    onPlayer: (Track) -> Unit,
) {
    var query by rememberSaveable(initialQuery) { mutableStateOf(initialQuery) }
    var submitted by rememberSaveable(initialQuery) { mutableStateOf(initialQuery.trim()) }
    var loading by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<SearchResults?>(null) }
    var searchError by remember { mutableStateOf<AppError?>(null) }
    var actionError by remember { mutableStateOf<AppError?>(null) }
    var startPending by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val queryFocus = remember { FocusRequester() }
    val submitFocus = remember { FocusRequester() }
    val backFocus = remember { FocusRequester() }
    val firstTrackFocus = remember { FocusRequester() }
    val firstArtistFocus = remember { FocusRequester() }
    val firstPlaylistFocus = remember { FocusRequester() }
    val scroll = rememberScrollState()

    LaunchedEffect(submitted) {
        if (submitted.isEmpty()) {
            loading = false
            results = null
            searchError = null
            return@LaunchedEffect
        }
        loading = true
        searchError = null
        results = null
        runCatching { container.musicRepository.search(submitted) }
            .onSuccess { results = it }
            .onFailure { failure ->
                searchError = (failure as? AppException)?.error ?: AppError.Unknown(failure.message)
            }
        loading = false
    }

    LaunchedEffect(Unit) {
        yield()
        runCatching { queryFocus.requestFocus() }
    }

    fun playTrack(track: Track) {
        if (startPending) return
        startPending = true
        scope.launch {
            val queue = runCatching { container.musicRepository.prepareQueue(results?.tracks.orEmpty()) }
                .getOrElse { failure ->
                    actionError = (failure as? AppException)?.error ?: AppError.Unknown(failure.message)
                    startPending = false
                    return@launch
                }
            val index = queue.indexOfFirst { it.track.guid == track.guid }
            if (index < 0) {
                actionError = AppError.UnavailableTrack
                startPending = false
                return@launch
            }
            val transition = runCatching { container.playbackController.playQueue(queue, index) }
                .getOrElse { failure ->
                    actionError = AppError.Unknown(failure.message)
                    startPending = false
                    return@launch
                }
            if (transition == null) {
                actionError = AppError.TranscodeUnavailable
                startPending = false
                return@launch
            }
            runCatching { transition.awaitCommitted() }
                .onSuccess {
                    actionError = null
                    onPlayer(track)
                }
                .onFailure { actionError = AppError.Unknown(it.message) }
            startPending = false
        }
    }

    Column(Modifier.fillMaxSize().background(FnColors.Background).padding(horizontal = 64.dp, vertical = 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DetailBackButton(modifier = Modifier.focusRequester(backFocus), onClick = onBack)
            Spacer(Modifier.width(16.dp))
            Text("搜索", fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(14.dp))
        val firstGroupFocus = when {
            results?.tracks?.isNotEmpty() == true -> firstTrackFocus
            results?.artists?.isNotEmpty() == true -> firstArtistFocus
            results?.playlists?.isNotEmpty() == true -> firstPlaylistFocus
            else -> null
        }
        SearchQueryBar(
            value = query,
            onValueChange = { query = it.take(80) },
            onSubmit = { if (query.isNotBlank()) submitted = query.trim() },
            placeholder = "歌曲、演唱者或歌单名",
            inputFocusRequester = queryFocus,
            submitFocusRequester = submitFocus,
            upFocus = backFocus,
            // 不显式给目标时，方向键会被 readOnly 的输入框自己吃掉，结果区永远选不中
            downFocus = firstGroupFocus,
        )
        Spacer(Modifier.height(18.dp))
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)) {
            val snapshot = results
            when {
                loading -> Text("正在搜索“$submitted”…", color = FnColors.Muted, fontSize = 15.sp)
                searchError != null -> InlineError(searchError!!)
                submitted.isEmpty() -> Text(
                    "输入关键字后按“搜索”，可查找歌曲、演唱者和歌单",
                    color = FnColors.Muted,
                    fontSize = 15.sp,
                )
                snapshot == null -> Text(
                    "没有找到与“$submitted”相关的歌曲、演唱者或歌单",
                    color = FnColors.Muted,
                    fontSize = 15.sp,
                )
                snapshot.isEmpty -> Text(
                    "没有找到与“$submitted”相关的歌曲、演唱者或歌单",
                    color = FnColors.Muted,
                    fontSize = 15.sp,
                )
                else -> SearchResultGroups(
                    results = snapshot,
                    onPlayTrack = ::playTrack,
                    onArtist = onArtist,
                    onPlaylist = onPlaylist,
                    queryFocus = queryFocus,
                    firstTrackFocus = firstTrackFocus,
                    firstArtistFocus = firstArtistFocus,
                    firstPlaylistFocus = firstPlaylistFocus,
                )
            }
            actionError?.let { InlineError(it) }
        }
    }
}

@Composable
private fun SearchResultGroups(
    results: SearchResults,
    onPlayTrack: (Track) -> Unit,
    onArtist: (Artist) -> Unit,
    onPlaylist: (Playlist) -> Unit,
    queryFocus: FocusRequester,
    firstTrackFocus: FocusRequester,
    firstArtistFocus: FocusRequester,
    firstPlaylistFocus: FocusRequester,
) {
    val context = LocalContext.current
    val trackFocuses = remember(results) { List(results.tracks.size) { FocusRequester() } }
    val artistFocuses = remember(results) { List(results.artists.size) { FocusRequester() } }
    val playlistFocuses = remember(results) { List(results.playlists.size) { FocusRequester() } }
    // 最后一行歌曲的焦点，用于「歌曲 -> 演唱者」和「演唱者 -> 歌曲」的上下跳转
    val lastTrackFocus = when {
        results.tracks.size > 1 -> trackFocuses.last()
        results.tracks.size == 1 -> firstTrackFocus
        else -> null
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (results.tracks.isNotEmpty()) {
            SearchSectionTitle("歌曲", results.trackTotal)
            results.tracks.forEachIndexed { index, track ->
                val focus = if (index == 0) firstTrackFocus else trackFocuses[index]
                DetailTrackRow(
                    index = index,
                    track = track,
                    // 搜索结果不做置灰：不可播时给出提示，但条目本身始终可聚焦、可按
                    enabled = true,
                    modifier = Modifier
                        .focusRequester(focus)
                        .focusProperties {
                            up = when {
                                index == 0 -> queryFocus
                                index == 1 -> firstTrackFocus
                                else -> trackFocuses[index - 1]
                            }
                            down = when {
                                index < results.tracks.lastIndex -> trackFocuses[index + 1]
                                results.artists.isNotEmpty() -> firstArtistFocus
                                results.playlists.isNotEmpty() -> firstPlaylistFocus
                                else -> FocusRequester.Cancel
                            }
                        },
                    onClick = {
                        if (isTrackPlayable(track)) {
                            onPlayTrack(track)
                        } else {
                            Toast.makeText(context, "该歌曲当前不可播放", Toast.LENGTH_SHORT).show()
                        }
                    },
                )
            }
            Spacer(Modifier.height(8.dp))
        }
        if (results.artists.isNotEmpty()) {
            SearchSectionTitle("演唱者", results.artistTotal)
            LazyRow(
                contentPadding = PaddingValues(4.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                itemsIndexed(results.artists, key = { _, item -> item.guid.value }) { index, artist ->
                    ArtistLockup(
                        title = artist.name,
                        subtitle = artist.trackCount?.let { "$it 首歌曲" } ?: "演唱者",
                        coverId = artist.coverId,
                        modifier = Modifier
                            .focusRequester(if (index == 0) firstArtistFocus else artistFocuses[index])
                            .focusProperties {
                                up = lastTrackFocus ?: queryFocus
                                down = if (results.playlists.isNotEmpty()) firstPlaylistFocus else FocusRequester.Cancel
                            },
                        onClick = { onArtist(artist) },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        if (results.playlists.isNotEmpty()) {
            SearchSectionTitle("歌单", results.playlistTotal)
            LazyRow(
                contentPadding = PaddingValues(4.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                itemsIndexed(results.playlists, key = { _, item -> item.guid.value }) { index, playlist ->
                    HomePlaylistLockup(
                        title = playlist.name,
                        subtitle = playlist.trackCount?.let { "歌单 · $it 首" } ?: "歌单",
                        coverId = playlist.coverId,
                        modifier = Modifier
                            .focusRequester(if (index == 0) firstPlaylistFocus else playlistFocuses[index])
                            .focusProperties {
                                up = when {
                                    results.artists.isNotEmpty() -> firstArtistFocus
                                    lastTrackFocus != null -> lastTrackFocus
                                    else -> queryFocus
                                }
                                down = FocusRequester.Cancel
                            },
                        onClick = { onPlaylist(playlist) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchSectionTitle(title: String, total: Int) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(title, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(8.dp))
        Text("共 $total 条", color = FnColors.Muted, fontSize = 12.sp)
    }
}

internal data class FeatureArtworkItem(
    val title: String,
    val coverId: String?,
)
internal const val HOME_RECENT_TRACK_LIMIT = 12
internal const val HOME_RECENT_ALBUM_LIMIT = 12
internal const val HOME_RECENT_PLAYED_LIMIT = 12
internal const val HOME_CARD_NOW_PLAYING = "now-playing"
internal const val HOME_CARD_ROAM = "roam"
internal const val HOME_CARD_FAVORITES = "favorites"
internal const val HOME_CARD_RECENT_PLAYED = "recent-played-entry"
internal const val HOME_CARD_PLAYLISTS = "playlists-entry"

/**
 * 首页可按上下焦点遍历的栏目：既要在可见性开关里打开，也要真的有内容（首项才能挂上 FocusRequester）。
 * 空栏目会让遥控器向下焦点断链，必须从链表中剔除。
 */
internal fun homeFocusableSections(
    visibility: HomeVisibility,
    hasRecentPlayed: Boolean,
    hasRecentTracks: Boolean,
    hasRecentAlbums: Boolean,
    hasMyPlaylists: Boolean = false,
): List<HomeSection> = visibility.sections.filter { section ->
    when (section) {
        HomeSection.RecentPlayed -> hasRecentPlayed
        HomeSection.RecentAddedTracks -> hasRecentTracks
        HomeSection.RecentAddedAlbums -> hasRecentAlbums
        HomeSection.MyPlaylists -> hasMyPlaylists
    }
}

internal enum class RecentTracksSection { Loading, Empty, Content }

internal fun recentTracksSection(initialLoadCompleted: Boolean, count: Int): RecentTracksSection = when {
    count > 0 -> RecentTracksSection.Content
    initialLoadCompleted -> RecentTracksSection.Empty
    else -> RecentTracksSection.Loading
}

internal fun featureArtworkSlots(
    primary: List<FeatureArtworkItem>,
    fallback: List<FeatureArtworkItem> = emptyList(),
    limit: Int = 3,
): List<FeatureArtworkItem> {
    if (limit <= 0) return emptyList()
    return (primary + fallback)
        .asSequence()
        .mapNotNull { item ->
            item.coverId?.trim()?.takeIf(String::isNotEmpty)?.let { item.copy(coverId = it) }
        }
        .distinctBy { it.coverId }
        .take(limit)
        .toList()
}

/**
 * “听点什么”里的一张入口卡片；具体展示哪一张由 [entryKey] 决定，
 * 位置与焦点由调用方算好后通过 [focusModifier] 传入。
 */
@Composable
private fun RowScope.HomeEntrySlot(
    entryKey: String,
    focusModifier: Modifier,
    playback: PlaybackUiState,
    nowPlayingArtwork: List<FeatureArtworkItem>,
    roamArtwork: List<FeatureArtworkItem>,
    favoriteArtwork: List<FeatureArtworkItem>,
    recentPlayedArtwork: List<FeatureArtworkItem>,
    playlistArtwork: List<FeatureArtworkItem>,
    onNowPlaying: () -> Unit,
    onRoam: () -> Unit,
    onFavorites: () -> Unit,
    onRecentPlayed: () -> Unit,
    onPlaylists: () -> Unit,
) {
    val modifier = Modifier.weight(1f).then(focusModifier)
    when (entryKey) {
        HOME_CARD_NOW_PLAYING -> RecentListeningCard(
            title = playback.title,
            artist = playback.artist,
            artwork = nowPlayingArtwork,
            isPlaying = playback.isPlaying,
            modifier = modifier,
            onClick = onNowPlaying,
        )
        HOME_CARD_ROAM -> HomeFeatureCard(
            title = "随机漫游",
            kind = HomeArtworkKind.Roam,
            artwork = roamArtwork,
            modifier = modifier,
            onClick = onRoam,
        )
        HOME_CARD_FAVORITES -> HomeFeatureCard(
            title = "收藏",
            kind = HomeArtworkKind.Favorites,
            artwork = favoriteArtwork,
            modifier = modifier,
            onClick = onFavorites,
        )
        HOME_CARD_RECENT_PLAYED -> HomeFeatureCard(
            title = "最近播放",
            kind = HomeArtworkKind.RecentPlayed,
            artwork = recentPlayedArtwork,
            modifier = modifier,
            onClick = onRecentPlayed,
        )
        HOME_CARD_PLAYLISTS -> HomeFeatureCard(
            title = "我的歌单",
            kind = HomeArtworkKind.PlaylistGrid,
            artwork = playlistArtwork,
            modifier = modifier,
            onClick = onPlaylists,
        )
    }
}

/** “最近在听”卡片高度；卡片里的 CD 直径按它的 80% 计算（150dp → 120dp）。 */
private val RecentListeningCardHeight = 150.dp

private data class HomeCardSurface(
    val background: Brush,
    val onText: Color,
    val border: Color,
    val overlay: Brush? = null,
)

@Composable
private fun homeCardSurface(kind: HomeArtworkKind): HomeCardSurface {
    if (!PlayerColors.DarkTheme) {
        val background = when (kind) {
            HomeArtworkKind.Roam -> Brush.horizontalGradient(listOf(Color(0xFFE6F2ED), Color(0xFFF3F8F5)))
            HomeArtworkKind.Favorites -> Brush.horizontalGradient(listOf(Color(0xFFFCEBE5), Color(0xFFFFF4F0)))
            HomeArtworkKind.Collection,
            HomeArtworkKind.RecentPlayed,
            HomeArtworkKind.PlaylistGrid,
            -> Brush.horizontalGradient(listOf(Color(0xFFECF0F4), Color(0xFFF8F7F3)))
        }
        return HomeCardSurface(
            background = background,
            onText = FnColors.Text,
            border = FnColors.Border.copy(alpha = 0.7f),
            overlay = Brush.horizontalGradient(
                0f to Color(0xE6F6F4F0),
                0.42f to Color(0x80F6F4F0),
                1f to Color(0x1AF6F4F0),
            ),
        )
    }
    val background = when (kind) {
        HomeArtworkKind.Roam -> Brush.horizontalGradient(listOf(Color(0xFF071D19), Color(0xFF102823)))
        HomeArtworkKind.Favorites -> Brush.horizontalGradient(listOf(Color(0xFF1C1110), Color(0xFF2A1615)))
        HomeArtworkKind.Collection,
        HomeArtworkKind.RecentPlayed,
        HomeArtworkKind.PlaylistGrid,
        -> Brush.horizontalGradient(listOf(Color(0xFF17201E), Color(0xFF22302D)))
    }
    return HomeCardSurface(
        background = background,
        onText = Color(0xFFF4F2EC),
        border = Color.White.copy(alpha = 0.05f),
        overlay = Brush.horizontalGradient(
            0f to Color.Black.copy(alpha = 0.27f),
            0.38f to Color.Black.copy(alpha = 0.06f),
            1f to Color.Black.copy(alpha = 0.13f),
        ),
    )
}

/**
 * “听点什么”的第一张卡（有当前播放时）：左上角是“最近在听”图标（与其它卡片同坐标），
 * 左下角是文字标签，卡片中间是旋转的 CD（播放时转、暂停停），CD 右侧是歌曲名与演唱者两行。
 */
@Composable
private fun RecentListeningCard(
    title: String,
    artist: String,
    artwork: List<FeatureArtworkItem>,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    val surface = homeCardSurface(HomeArtworkKind.RecentPlayed)
    // CD 直径取卡片高度的 80%，封面与中心孔按同一比例放大
    val discSize = RecentListeningCardHeight * 0.8f
    Button(
        onClick = onClick,
        modifier = modifier.height(RecentListeningCardHeight),
        shape = ButtonDefaults.shape(shape, shape, shape, shape, shape),
        scale = ButtonDefaults.scale(focusedScale = 1.018f),
        colors = ButtonDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = surface.onText,
            focusedContainerColor = Color.Transparent,
            focusedContentColor = surface.onText,
            pressedContainerColor = Color.Transparent,
            pressedContentColor = surface.onText,
        ),
        border = ButtonDefaults.border(
            border = Border(BorderStroke(0.5.dp, surface.border), shape = shape),
            focusedBorder = Border(BorderStroke(1.5.dp, FnColors.Coral), shape = shape),
            pressedBorder = Border(BorderStroke(1.5.dp, FnColors.Coral), shape = shape),
        ),
        contentPadding = PaddingValues(0.dp),
    ) {
        Box(Modifier.fillMaxSize().background(surface.background)) {
            // 左上角：与其它卡片完全同一坐标基准的“最近在听”图标
            FeatureGlyph(
                kind = HomeArtworkKind.RecentPlayed,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 20.dp, top = 18.dp)
                    .size(48.dp),
            )
            // 左下角：文字标签，样式与其它卡片标题一致
            Text(
                "最近在听",
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 20.dp, bottom = 18.dp),
                fontSize = 20.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            // 卡片右半：CD 与右侧歌曲信息作为一个整体右对齐（不再贴着左侧图标列），
            // 右侧留 24dp 内边距、文字列限宽，保证放大后的 CD 不会顶到卡片右边缘
            Row(
                Modifier
                    .fillMaxSize()
                    .padding(start = 108.dp, end = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.End),
            ) {
                RecentListeningDisc(
                    coverId = artwork.firstOrNull { it.coverId != null }?.coverId,
                    isPlaying = isPlaying,
                    diameter = discSize,
                )
                Column(
                    Modifier.widthIn(max = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        title.ifBlank { "未知歌曲" },
                        fontSize = 16.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        artist.ifBlank { "未知演唱者" },
                        color = surface.onText.copy(alpha = 0.62f),
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * CD 转盘：深色唱片 + 同心纹路 + 圆形封面 + 中心孔。
 * 正在播放时旋转，暂停/停止即停在当前角度；转速与播放页唱片保持一致（24 秒一圈、线性）。
 */
@Composable
private fun RecentListeningDisc(coverId: String?, isPlaying: Boolean, diameter: androidx.compose.ui.unit.Dp) {
    val rotation = remember { Animatable(0f) }
    // 封面（唱片标签）与中心孔都按唱片直径等比缩放
    val coverSize = diameter * 0.45f
    val holeSize = diameter * 0.10f
    LaunchedEffect(isPlaying) {
        while (isActive && isPlaying) {
            rotation.snapTo(rotation.value % 360f)
            rotation.animateTo(rotation.value + 360f, tween(durationMillis = 24_000, easing = LinearEasing))
        }
    }
    Box(Modifier.size(diameter), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = rotation.value }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val radius = size.minDimension / 2f
                drawCircle(Color(0xFF0A0E0F), radius = radius)
                var groove = radius * 0.96f
                while (groove > radius * 0.36f) {
                    drawCircle(
                        color = Color.White.copy(alpha = 0.05f),
                        radius = groove,
                        style = Stroke(width = 0.5.dp.toPx()),
                    )
                    groove -= radius * 0.11f
                }
                drawCircle(
                    color = Color.White.copy(alpha = 0.10f),
                    radius = radius - 0.5.dp.toPx(),
                    style = Stroke(width = 0.5.dp.toPx()),
                )
            }
            if (coverId != null) {
                RemoteArtwork(
                    container = LocalAuthenticatedDependencies.current,
                    coverId = coverId,
                    variant = CoverVariant.Compact,
                    fallbackVariant = CoverVariant.Grid,
                    modifier = Modifier.size(coverSize).clip(CircleShape),
                    shape = CircleShape,
                    contentScale = ContentScale.Crop,
                )
            } else {
                Box(Modifier.size(coverSize).background(Color(0xFF23282A), CircleShape))
            }
        }
        Box(
            Modifier
                .size(holeSize)
                .background(Color(0xFF0A0E0F), CircleShape)
                .border(0.5.dp, Color.White.copy(alpha = 0.2f), CircleShape),
        )
    }
}

@Composable
private fun HomeFeatureCard(
    title: String,
    kind: HomeArtworkKind,
    artwork: List<FeatureArtworkItem>,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    val surface = homeCardSurface(kind)
    val onArtworkText = surface.onText
    Button(
        onClick = onClick,
        modifier = modifier.height(150.dp),
        shape = ButtonDefaults.shape(shape, shape, shape, shape, shape),
        scale = ButtonDefaults.scale(focusedScale = 1.018f),
        colors = ButtonDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = surface.onText,
            focusedContainerColor = Color.Transparent,
            focusedContentColor = surface.onText,
            pressedContainerColor = Color.Transparent,
            pressedContentColor = surface.onText,
        ),
        border = ButtonDefaults.border(
            border = Border(BorderStroke(0.5.dp, surface.border), shape = shape),
            focusedBorder = Border(BorderStroke(1.5.dp, FnColors.Coral), shape = shape),
            pressedBorder = Border(BorderStroke(1.5.dp, FnColors.Coral), shape = shape),
        ),
        contentPadding = PaddingValues(0.dp),
    ) {
        Box(Modifier.fillMaxSize().background(surface.background)) {
            FeatureCoverDeck(kind, artwork, Modifier.fillMaxSize())
            surface.overlay?.let { overlay -> Box(Modifier.fillMaxSize().background(overlay)) }
            FeatureGlyph(
                kind = kind,
                modifier = Modifier.align(Alignment.TopStart).padding(start = 20.dp, top = 18.dp).size(48.dp),
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    modifier = Modifier.align(Alignment.BottomStart).padding(start = 20.dp, bottom = 16.dp),
                    color = onArtworkText.copy(alpha = 0.62f),
                    fontSize = 13.sp,
                    lineHeight = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                title,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 20.dp, bottom = if (subtitle != null) 36.dp else 18.dp),
                fontSize = 20.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun FeatureCoverDeck(
    kind: HomeArtworkKind,
    artwork: List<FeatureArtworkItem>,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val placements = deckPlacements(kind, artwork.size)
    Box(modifier.clipToBounds()) {
        placements.forEach { placement ->
            val item = artwork.getOrNull(placement.itemIndex) ?: return@forEach
            val artworkShape = RoundedCornerShape(7.dp)
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .size(112.dp)
                    .graphicsLayer {
                        translationX = with(density) { placement.translationXDp.dp.toPx() }
                        translationY = with(density) { placement.translationYDp.dp.toPx() }
                        rotationZ = placement.rotation
                        shadowElevation = with(density) { 7.dp.toPx() }
                        shape = artworkShape
                        clip = true
                    }
                    .border(
                        0.5.dp,
                        if (PlayerColors.DarkTheme) Color.White.copy(alpha = 0.22f) else FnColors.Border,
                        artworkShape,
                    ),
            ) {
                val coverId = item.coverId
                if (coverId != null) {
                    RemoteArtwork(
                        container = LocalAuthenticatedDependencies.current,
                        coverId = coverId,
                        variant = CoverVariant.Grid,
                        fallbackVariant = CoverVariant.Compact,
                        modifier = Modifier.fillMaxSize(),
                        shape = artworkShape,
                        contentScale = ContentScale.Crop,
                        placeholderContent = {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .background(
                                        if (PlayerColors.DarkTheme) Color(0xFF242927) else FnColors.Control,
                                        artworkShape,
                                    ),
                            )
                        },
                    )
                } else {
                    InitialArtworkPlaceholder(
                        text = item.title,
                        accent = if (kind == HomeArtworkKind.Roam) FnColors.Teal else FnColors.Coral,
                        modifier = Modifier.fillMaxSize(),
                        shape = artworkShape,
                    )
                }
            }
        }
    }
}

private fun deckPlacements(kind: HomeArtworkKind, artworkCount: Int): List<DeckPlacement> =
    when (kind) {
        HomeArtworkKind.Roam -> when (artworkCount.coerceAtMost(3)) {
            1 -> listOf(DeckPlacement(0, -72f, 3f, 0f))
            2 -> listOf(
                DeckPlacement(0, -118f, 7f, -8f),
                DeckPlacement(1, -24f, 5f, 8f),
            )
            3 -> listOf(
                DeckPlacement(0, -146f, 6f, -11f),
                DeckPlacement(1, -76f, 8f, 0f),
                DeckPlacement(2, -8f, 3f, 10f),
            )
            else -> emptyList()
        }
        HomeArtworkKind.Favorites -> when (artworkCount.coerceAtMost(3)) {
            1 -> listOf(DeckPlacement(0, -72f, 0f, 0f))
            2 -> listOf(
                DeckPlacement(0, -118f, 7f, -6f),
                DeckPlacement(1, -24f, 7f, 6f),
            )
            3 -> listOf(
                DeckPlacement(0, -140f, 8f, -7f),
                DeckPlacement(2, -8f, 8f, 7f),
                DeckPlacement(1, -72f, 0f, 0f),
            )
            else -> emptyList()
        }
        // “我的歌单”与“收藏”用同一套取图链路、同一组位置/尺寸/裁切：有歌单时显示封面缩略图，
        // 没有封面时 placements 为空，卡片就只剩图标（空态）
        HomeArtworkKind.PlaylistGrid -> when (artworkCount.coerceAtMost(3)) {
            1 -> listOf(DeckPlacement(0, -72f, 0f, 0f))
            2 -> listOf(
                DeckPlacement(0, -118f, 7f, -6f),
                DeckPlacement(1, -24f, 7f, 6f),
            )
            3 -> listOf(
                DeckPlacement(0, -140f, 8f, -7f),
                DeckPlacement(2, -8f, 8f, 7f),
                DeckPlacement(1, -72f, 0f, 0f),
            )
            else -> emptyList()
        }
        HomeArtworkKind.Collection,
        HomeArtworkKind.RecentPlayed,
        -> emptyList()
    }

private data class DeckPlacement(
    val itemIndex: Int,
    val translationXDp: Float,
    val translationYDp: Float,
    val rotation: Float,
)

@Composable
private fun FeatureGlyph(
    kind: HomeArtworkKind,
    modifier: Modifier = Modifier,
    tint: Color = if (kind == HomeArtworkKind.Roam) FnColors.Teal else FnColors.Coral,
) {
    Box(
        modifier
            .background(FnColors.IconBackdrop.copy(alpha = 0.92f), CircleShape)
            .border(
                0.5.dp,
                if (PlayerColors.DarkTheme) Color.White.copy(alpha = 0.14f) else FnColors.Border.copy(alpha = 0.7f),
                CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (kind == HomeArtworkKind.RecentPlayed || kind == HomeArtworkKind.PlaylistGrid) {
            // 用户提供的图标：vector drawable，path 原样保留，颜色由 tint 跟随卡片图标色
            Image(
                painter = painterResource(
                    if (kind == HomeArtworkKind.RecentPlayed) {
                        R.drawable.ic_home_recent_played
                    } else {
                        R.drawable.ic_home_playlist
                    },
                ),
                contentDescription = null,
                colorFilter = ColorFilter.tint(tint),
                modifier = Modifier.size(25.dp),
            )
            return@Box
        }
        Canvas(Modifier.size(25.dp)) {
            if (kind == HomeArtworkKind.Favorites) {
                drawPath(heartPath(size), color = tint, style = Stroke(width = 2.2.dp.toPx()))
            } else {
                val stroke = 2.1.dp.toPx()
                val startX = size.width * 0.08f
                val endX = size.width * 0.88f
                fun point(x: Float, y: Float) = androidx.compose.ui.geometry.Offset(x, y)
                drawLine(tint, point(startX, size.height * 0.24f), point(size.width * 0.34f, size.height * 0.24f), stroke, StrokeCap.Round)
                drawLine(tint, point(size.width * 0.34f, size.height * 0.24f), point(size.width * 0.67f, size.height * 0.76f), stroke, StrokeCap.Round)
                drawLine(tint, point(size.width * 0.67f, size.height * 0.76f), point(endX, size.height * 0.76f), stroke, StrokeCap.Round)
                drawLine(tint, point(startX, size.height * 0.76f), point(size.width * 0.34f, size.height * 0.76f), stroke, StrokeCap.Round)
                drawLine(tint, point(size.width * 0.34f, size.height * 0.76f), point(size.width * 0.67f, size.height * 0.24f), stroke, StrokeCap.Round)
                drawLine(tint, point(size.width * 0.67f, size.height * 0.24f), point(endX, size.height * 0.24f), stroke, StrokeCap.Round)
                drawLine(tint, point(endX, size.height * 0.24f), point(size.width * 0.75f, size.height * 0.12f), stroke, StrokeCap.Round)
                drawLine(tint, point(endX, size.height * 0.24f), point(size.width * 0.75f, size.height * 0.36f), stroke, StrokeCap.Round)
                drawLine(tint, point(endX, size.height * 0.76f), point(size.width * 0.75f, size.height * 0.64f), stroke, StrokeCap.Round)
                drawLine(tint, point(endX, size.height * 0.76f), point(size.width * 0.75f, size.height * 0.88f), stroke, StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun HomePlaylistLockup(
    title: String,
    subtitle: String,
    coverId: String?,
    modifier: Modifier = Modifier,
    fallback: HomeArtworkKind? = null,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    Button(
        onClick = onClick,
        modifier = modifier
            .size(width = 190.dp, height = 174.dp)
            .onFocusChanged { focused = it.isFocused },
        shape = ButtonDefaults.shape(shape, shape, shape, shape, shape),
        scale = ButtonDefaults.scale(focusedScale = 1.018f),
        colors = ButtonDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = FnColors.Text,
            focusedContainerColor = Color.Transparent,
            focusedContentColor = FnColors.Text,
            pressedContainerColor = Color.Transparent,
            pressedContentColor = FnColors.Text,
        ),
        contentPadding = PaddingValues(0.dp),
    ) {
        Column(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .then(if (focused) Modifier.border(1.5.dp, FnColors.Coral, shape) else Modifier)
                    .clip(shape),
            ) {
                PlaylistTileArtwork(
                    title = title,
                    coverId = coverId,
                    accent = FnColors.Coral,
                    modifier = Modifier.fillMaxSize(),
                    featureArtwork = fallback,
                )
            }
            Spacer(Modifier.height(7.dp))
            Text(title, fontSize = 18.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Text(subtitle, color = FnColors.Muted, fontSize = 12.sp, lineHeight = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

internal fun isHomeBackConfirmed(
    previousBackAt: Long,
    currentBackAt: Long,
    windowMs: Long = 2_000L,
): Boolean = previousBackAt > 0L && currentBackAt >= previousBackAt &&
    currentBackAt - previousBackAt <= windowMs

@Composable
private fun BrowseMy(
    container: AuthenticatedAppDependencies,
    session: SessionState.SignedIn,
    playback: PlaybackUiState,
    onHome: () -> Unit,
    onArtists: () -> Unit,
    onAlbums: () -> Unit,
    onAllTracks: () -> Unit,
    onFolders: () -> Unit,
    onArtist: (Artist) -> Unit,
    onAlbum: (Album) -> Unit,
    onSettings: () -> Unit,
    onPlayer: () -> Unit,
) {
    val retainedStore = LocalLibraryRetainedState.current
    val artistState = retainedStore.paged<Artist>("grid:artists")
    val albumState = retainedStore.paged<Album>("grid:albums")
    val artists = artistState.snapshot.entries
    val albums = albumState.snapshot.entries
    val artistsLoaded = artistState.snapshot.initialLoadCompleted
    val albumsLoaded = albumState.snapshot.initialLoadCompleted
    var focusedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var initialFocusRequested by remember { mutableStateOf(false) }
    val contentFocus = remember { FocusRequester() }
    val nowPlayingFocus = remember { FocusRequester() }
    val homeTabFocus = remember { FocusRequester() }
    val myTabFocus = remember { FocusRequester() }
    val settingsFocus = remember { FocusRequester() }
    val switchAccountFocus = remember { FocusRequester() }
    val artistRowFocus = remember { FocusRequester() }
    val albumRowFocus = remember { FocusRequester() }
    val libraryRowFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val scope = retainedStore.scope
    LaunchedEffect(Unit) {
        retainedStore.loadFirstPageOnce(
            artistState,
            { page -> container.musicRepository.artists(page, FULL_CATALOG_PAGE_SIZE) },
        ) { it.guid.value }
        retainedStore.loadFirstPageOnce(
            albumState,
            { page -> container.musicRepository.albums(page, FULL_CATALOG_PAGE_SIZE) },
        ) { it.guid.value }
    }
    LaunchedEffect(artistsLoaded, albumsLoaded, playback.hasMedia, focusedKey) {
        if (initialFocusRequested) return@LaunchedEffect
        val allContentLoaded = artistsLoaded && albumsLoaded
        val restoringChrome = focusedKey == "settings" || focusedKey == "switch-account" ||
            playback.hasMedia && focusedKey == "now-playing"
        if (!allContentLoaded && !restoringChrome) return@LaunchedEffect
        val availableKeys = buildList {
            if (allContentLoaded) {
                addAll(artists.take(8).map { "artist:${it.guid.value}" })
                add("all-artists")
                addAll(albums.take(8).map { "album:${it.guid.value}" })
                add("all-albums")
                add("folders")
                add("all-tracks")
            }
            if (playback.hasMedia) add("now-playing")
            add("settings")
            add("switch-account")
        }
        focusedKey = focusedKey?.takeIf(availableKeys::contains) ?: availableKeys.firstOrNull()
        yield()
        if (focusedKey != null) {
            runCatching { contentFocus.requestFocus() }
            initialFocusRequested = true
        }
    }
    // 页面左右留白按宽度断点：窄屏（手机 / 平板竖屏）收到 20dp，避免固定 64dp 挤压顶部资料条
    val narrowScreen = LocalConfiguration.current.screenWidthDp < 600
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = if (narrowScreen) 20.dp else 64.dp)
            .padding(top = if (narrowScreen) 12.dp else 24.dp),
    ) {
        LibraryTopBar(
            playback = playback,
            selectedHome = false,
            onHome = onHome,
            onMy = {},
            onPlayer = {
                focusedKey = "now-playing"
                onPlayer()
            },
            modifier = Modifier
                .then(if (focusedKey == "now-playing") Modifier.focusRequester(contentFocus) else Modifier)
                .onFocusChanged { if (it.isFocused) focusedKey = "now-playing" },
            nowPlayingFocus = nowPlayingFocus,
            homeTabFocus = homeTabFocus,
            myTabFocus = myTabFocus,
            contentDownFocus = settingsFocus,
        )
        Spacer(Modifier.height(12.dp))
        ProfileStrip(
            username = session.user.username,
            serverName = session.server.name,
            focusedKey = focusedKey,
            restoredFocus = contentFocus,
            settingsFocus = settingsFocus,
            switchAccountFocus = switchAccountFocus,
            homeTabFocus = homeTabFocus,
            myTabFocus = myTabFocus,
            artistRowFocus = artistRowFocus,
            onFocused = { focusedKey = it },
            onSettings = {
                focusedKey = "settings"
                onSettings()
            },
            onSwitchAccount = {
                focusedKey = "switch-account"
                scope.launch { container.authenticatedActions.switchAccount() }
            },
        )
        Spacer(Modifier.height(10.dp))
        LazyColumn(state = listState) {
            item {
                MediaBand(
                    "歌手",
                    artists.take(8).map {
                        val key = "artist:${it.guid.value}"
                        BandEntry(
                            it.name,
                            "${it.trackCount ?: 0} 首歌曲",
                            it.coverId,
                            BandKind.Artist,
                            key,
                            action = {
                                focusedKey = key
                                onArtist(it)
                            },
                        )
                    },
                    BandEntry(
                        "全部歌手",
                        "浏览完整列表",
                        null,
                        BandKind.Artist,
                        "all-artists",
                        action = {
                            focusedKey = "all-artists"
                            onArtists()
                        },
                    ),
                    focusedKey,
                    contentFocus,
                    rowFocusRequester = artistRowFocus,
                    upFocusRequester = settingsFocus,
                    downFocusRequester = albumRowFocus,
                    onFocused = { focusedKey = it },
                )
            }
            item {
                MediaBand(
                    "专辑",
                    albums.take(8).map {
                        val key = "album:${it.guid.value}"
                        BandEntry(
                            it.name,
                            it.artistName.orEmpty(),
                            it.coverId,
                            BandKind.Album,
                            key,
                            action = {
                                focusedKey = key
                                onAlbum(it)
                            },
                        )
                    },
                    BandEntry(
                        "全部专辑",
                        "浏览完整列表",
                        null,
                        BandKind.Album,
                        "all-albums",
                        action = {
                            focusedKey = "all-albums"
                            onAlbums()
                        },
                    ),
                    focusedKey,
                    contentFocus,
                    rowFocusRequester = albumRowFocus,
                    upFocusRequester = artistRowFocus,
                    downFocusRequester = libraryRowFocus,
                    onFocused = { focusedKey = it },
                )
            }
            item {
                MediaBand(
                    "音乐库",
                    listOf(
                        BandEntry(
                            "按文件夹",
                            "按目录浏览音乐文件",
                            null,
                            BandKind.Library,
                            "folders",
                            iconRes = R.drawable.ic_library_folders,
                            action = {
                                focusedKey = "folders"
                                onFolders()
                            },
                        ),
                    ),
                    BandEntry(
                        "全部歌曲",
                        "完整曲库",
                        null,
                        BandKind.Library,
                        "all-tracks",
                        iconRes = R.drawable.ic_library_all_tracks,
                        action = {
                            focusedKey = "all-tracks"
                            onAllTracks()
                        },
                    ),
                    focusedKey,
                    contentFocus,
                    rowFocusRequester = libraryRowFocus,
                    upFocusRequester = albumRowFocus,
                    downFocusRequester = FocusRequester.Cancel,
                    onFocused = { focusedKey = it },
                )
            }
        }
    }
}

@Composable
private fun ProfileStrip(
    username: String,
    serverName: String,
    focusedKey: String?,
    restoredFocus: FocusRequester,
    settingsFocus: FocusRequester,
    switchAccountFocus: FocusRequester,
    homeTabFocus: FocusRequester,
    myTabFocus: FocusRequester,
    artistRowFocus: FocusRequester,
    onFocused: (String) -> Unit,
    onSettings: () -> Unit,
    onSwitchAccount: () -> Unit,
) {
    // 横向宽度断点：平板竖屏 / 手机等窄屏下缩小头像与间距、按钮只留文字，
    // 按钮宽度一律由内容决定，文字不会再被固定宽度裁掉
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth < 460.dp
        val avatarSize = if (compact) 32.dp else 40.dp
        val gap = if (compact) 8.dp else 12.dp
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(start = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ProfileAvatar(username, Modifier.size(avatarSize))
            Spacer(Modifier.width(gap))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                Text(
                    username.ifBlank { "音乐用户" },
                    fontSize = 18.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                ServerChip(serverName)
            }
            Spacer(Modifier.width(gap))
            ProfileActionButton(
                label = "设置",
                glyph = ProfileGlyph.Settings,
                showGlyph = !compact,
                modifier = Modifier
                    .focusProperties {
                        left = FocusRequester.Cancel
                        right = switchAccountFocus
                        up = homeTabFocus
                        down = artistRowFocus
                    }
                    .focusRequester(settingsFocus)
                    .then(if (focusedKey == "settings") Modifier.focusRequester(restoredFocus) else Modifier)
                    .onFocusChanged { if (it.isFocused) onFocused("settings") },
                onClick = onSettings,
            )
            Spacer(Modifier.width(if (compact) 6.dp else 8.dp))
            ProfileActionButton(
                label = "切换账号",
                glyph = ProfileGlyph.SwitchAccount,
                showGlyph = !compact,
                modifier = Modifier
                    .focusProperties {
                        left = settingsFocus
                        right = FocusRequester.Cancel
                        up = myTabFocus
                        down = artistRowFocus
                    }
                    .focusRequester(switchAccountFocus)
                    .then(if (focusedKey == "switch-account") Modifier.focusRequester(restoredFocus) else Modifier)
                    .onFocusChanged { if (it.isFocused) onFocused("switch-account") },
                onClick = onSwitchAccount,
            )
        }
    }
}

@Composable
private fun ProfileAvatar(username: String, modifier: Modifier = Modifier) {
    Box(
        modifier.background(
            brush = Brush.linearGradient(
                listOf(Color(0xFFFF8A70), Color(0xFFD6A35E), Color(0xFF70C8AF)),
            ),
            shape = CircleShape,
        ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            username.trim().take(1).ifBlank { "音" }.uppercase(),
            color = FnColors.CheckText,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun ServerChip(serverName: String) {
    val shape = CircleShape
    Row(
        modifier = Modifier
            .widthIn(max = 132.dp)
            .height(18.dp)
            .border(
                0.5.dp,
                if (PlayerColors.DarkTheme) Color.White.copy(alpha = 0.17f) else FnColors.Border,
                shape,
            )
            .padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ProfileGlyphCanvas(
            ProfileGlyph.Server,
            Modifier.size(11.dp),
            if (PlayerColors.DarkTheme) Color(0xFF9FA5A8) else FnColors.Muted,
        )
        Spacer(Modifier.width(5.dp))
        Text(
            serverName.ifBlank { "NAS" },
            color = if (PlayerColors.DarkTheme) Color(0xFFB7BBBE) else FnColors.Muted,
            fontSize = 10.sp,
            lineHeight = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private enum class ProfileGlyph { Settings, SwitchAccount, Server }

@Composable
private fun ProfileActionButton(
    label: String,
    glyph: ProfileGlyph,
    showGlyph: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = CircleShape
    Button(
        onClick = onClick,
        modifier = modifier.height(36.dp),
        shape = ButtonDefaults.shape(shape, shape, shape, shape, shape),
        scale = ButtonDefaults.scale(focusedScale = 1.035f),
        colors = ButtonDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = FnColors.Text,
            focusedContainerColor = FnColors.Coral.copy(alpha = 0.08f),
            focusedContentColor = FnColors.Coral,
            pressedContainerColor = FnColors.Coral.copy(alpha = 0.13f),
            pressedContentColor = FnColors.Coral,
        ),
        border = ButtonDefaults.border(
            border = Border(BorderStroke(0.5.dp, FnColors.Border), shape = shape),
            focusedBorder = Border(BorderStroke(1.2.dp, FnColors.Coral), shape = shape),
            pressedBorder = Border(BorderStroke(1.2.dp, FnColors.Coral), shape = shape),
        ),
        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 0.dp),
    ) {
        if (showGlyph) {
            ProfileGlyphCanvas(glyph, Modifier.size(15.dp), LocalContentColor.current)
            Spacer(Modifier.width(6.dp))
        }
        Text(label, fontSize = 13.sp, lineHeight = 15.sp, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun ProfileGlyphCanvas(
    glyph: ProfileGlyph,
    modifier: Modifier = Modifier,
    color: Color,
) {
    Canvas(modifier) {
        val stroke = 1.45.dp.toPx()
        when (glyph) {
            ProfileGlyph.Settings -> {
                drawCircle(color, size.minDimension * 0.24f, center, style = Stroke(stroke))
                drawCircle(color, size.minDimension * 0.06f, center)
                repeat(8) { index ->
                    val angle = index * Math.PI.toFloat() / 4f
                    val inner = size.minDimension * 0.34f
                    val outer = size.minDimension * 0.46f
                    drawLine(
                        color,
                        androidx.compose.ui.geometry.Offset(center.x + kotlin.math.cos(angle) * inner, center.y + kotlin.math.sin(angle) * inner),
                        androidx.compose.ui.geometry.Offset(center.x + kotlin.math.cos(angle) * outer, center.y + kotlin.math.sin(angle) * outer),
                        stroke,
                        StrokeCap.Round,
                    )
                }
            }
            ProfileGlyph.SwitchAccount -> {
                drawLine(color, androidx.compose.ui.geometry.Offset(size.width * 0.15f, size.height * 0.33f), androidx.compose.ui.geometry.Offset(size.width * 0.82f, size.height * 0.33f), stroke, StrokeCap.Round)
                drawLine(color, androidx.compose.ui.geometry.Offset(size.width * 0.82f, size.height * 0.33f), androidx.compose.ui.geometry.Offset(size.width * 0.66f, size.height * 0.17f), stroke, StrokeCap.Round)
                drawLine(color, androidx.compose.ui.geometry.Offset(size.width * 0.82f, size.height * 0.33f), androidx.compose.ui.geometry.Offset(size.width * 0.66f, size.height * 0.49f), stroke, StrokeCap.Round)
                drawLine(color, androidx.compose.ui.geometry.Offset(size.width * 0.85f, size.height * 0.69f), androidx.compose.ui.geometry.Offset(size.width * 0.18f, size.height * 0.69f), stroke, StrokeCap.Round)
                drawLine(color, androidx.compose.ui.geometry.Offset(size.width * 0.18f, size.height * 0.69f), androidx.compose.ui.geometry.Offset(size.width * 0.34f, size.height * 0.53f), stroke, StrokeCap.Round)
                drawLine(color, androidx.compose.ui.geometry.Offset(size.width * 0.18f, size.height * 0.69f), androidx.compose.ui.geometry.Offset(size.width * 0.34f, size.height * 0.85f), stroke, StrokeCap.Round)
            }
            ProfileGlyph.Server -> {
                val shape = androidx.compose.ui.geometry.CornerRadius(1.5.dp.toPx())
                drawRoundRect(color, topLeft = androidx.compose.ui.geometry.Offset(size.width * 0.06f, size.height * 0.08f), size = androidx.compose.ui.geometry.Size(size.width * 0.88f, size.height * 0.34f), cornerRadius = shape, style = Stroke(stroke))
                drawRoundRect(color, topLeft = androidx.compose.ui.geometry.Offset(size.width * 0.06f, size.height * 0.58f), size = androidx.compose.ui.geometry.Size(size.width * 0.88f, size.height * 0.34f), cornerRadius = shape, style = Stroke(stroke))
            }
        }
    }
}

private enum class BandKind { Artist, Album, Library }

private data class BandEntry(
    val title: String,
    val subtitle: String,
    val coverId: String?,
    val kind: BandKind,
    val focusKey: String,
    val action: (() -> Unit)?,
    val iconRes: Int? = null,
)

internal fun mediaBandReturnFocusKey(
    entryKeys: List<String>,
    terminalKey: String,
    lastFocusedKey: String?,
): String = lastFocusedKey
    ?.takeIf { it == terminalKey || it in entryKeys }
    ?: entryKeys.firstOrNull()
    ?: terminalKey

@Composable
private fun MediaBand(
    title: String,
    entries: List<BandEntry>,
    terminalEntry: BandEntry,
    focusedKey: String?,
    focusRequester: FocusRequester,
    rowFocusRequester: FocusRequester,
    upFocusRequester: FocusRequester,
    downFocusRequester: FocusRequester,
    onFocused: (String) -> Unit,
) {
    var lastFocusedEntryKey by rememberSaveable(terminalEntry.focusKey) {
        mutableStateOf<String?>(null)
    }
    val entryKeys = entries.map(BandEntry::focusKey)
    val returnFocusKey = mediaBandReturnFocusKey(
        entryKeys = entryKeys,
        terminalKey = terminalEntry.focusKey,
        lastFocusedKey = lastFocusedEntryKey,
    )
    Column {
        Text(title, fontSize = 25.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        LazyRow(
            contentPadding = PaddingValues(4.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            itemsIndexed(entries, key = { _, entry -> entry.focusKey }) { index, entry ->
                BandLockup(
                    entry,
                    Modifier
                        .focusProperties {
                            if (index == 0) left = FocusRequester.Cancel
                            up = upFocusRequester
                            down = downFocusRequester
                        }
                        .then(if (returnFocusKey == entry.focusKey) Modifier.focusRequester(rowFocusRequester) else Modifier)
                        .then(if (focusedKey == entry.focusKey) Modifier.focusRequester(focusRequester) else Modifier)
                        .onFocusChanged {
                            if (it.isFocused) {
                                lastFocusedEntryKey = entry.focusKey
                                onFocused(entry.focusKey)
                            }
                        },
                )
            }
            item {
                BandLockup(
                    terminalEntry,
                    Modifier
                        .focusProperties {
                            if (entries.isEmpty()) left = FocusRequester.Cancel
                            right = FocusRequester.Cancel
                            up = upFocusRequester
                            down = downFocusRequester
                        }
                        .then(if (returnFocusKey == terminalEntry.focusKey) Modifier.focusRequester(rowFocusRequester) else Modifier)
                        .then(if (focusedKey == terminalEntry.focusKey) Modifier.focusRequester(focusRequester) else Modifier)
                        .onFocusChanged {
                            if (it.isFocused) {
                                lastFocusedEntryKey = terminalEntry.focusKey
                                onFocused(terminalEntry.focusKey)
                            }
                        },
                )
            }
        }
    }
}

@Composable
private fun BandLockup(entry: BandEntry, modifier: Modifier = Modifier) {
    when (entry.kind) {
        BandKind.Artist -> ArtistLockup(
            entry.title,
            entry.subtitle,
            entry.coverId,
            modifier = modifier,
            enabled = entry.action != null,
        ) { entry.action?.invoke() }
        BandKind.Album -> AlbumLockup(
            entry.title,
            entry.subtitle,
            entry.coverId,
            modifier = modifier,
            enabled = entry.action != null,
        ) { entry.action?.invoke() }
        BandKind.Library -> MyLibraryLockup(
            entry.title,
            entry.subtitle,
            iconRes = entry.iconRes,
            modifier = modifier,
            enabled = entry.action != null,
        ) { entry.action?.invoke() }
    }
}

@Composable
private fun MyLibraryLockup(
    title: String,
    subtitle: String,
    iconRes: Int? = null,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    val artworkShape = RoundedCornerShape(4.dp)
    Button(
        enabled = enabled,
        onClick = onClick,
        modifier = modifier.size(width = 170.dp, height = 95.dp),
        shape = ButtonDefaults.shape(shape, shape, shape, shape, shape),
        scale = ButtonDefaults.scale(focusedScale = 1.025f),
        colors = lockupButtonColors(),
        border = lockupButtonBorder(shape),
        contentPadding = PaddingValues(7.dp),
    ) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            if (iconRes != null) {
                Box(
                    Modifier.size(73.dp).clip(artworkShape).background(FnColors.IconBackdrop),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(iconRes),
                        contentDescription = null,
                        modifier = Modifier.size(66.dp),
                    )
                }
            } else {
                CollectionArtworkFallbackContent(
                    title = title,
                    fallback = CollectionArtworkFallback.Collection,
                    modifier = Modifier.size(73.dp),
                    shape = artworkShape,
                )
            }
            Spacer(Modifier.width(9.dp))
            LockupLabels(title, subtitle, Modifier.weight(1f))
        }
    }
}

@Composable
private fun AllPlaylists(container: AuthenticatedAppDependencies, onOpen: (Playlist) -> Unit) {
    val retainedStore = LocalLibraryRetainedState.current
    val playlistState = retainedStore.list<Playlist>("playlists")
    val playlists = playlistState.snapshot.entries
    LaunchedEffect(Unit) {
        retainedStore.loadListOnce(playlistState, container.musicRepository::playlists)
    }
    GridPage("全部歌单", playlists, { it.guid.value }) { playlist, modifier ->
        PlaylistTile(playlist.name, "歌单", playlist.coverId, FnColors.Coral, modifier = modifier) { onOpen(playlist) }
    }
}

@Composable
private fun ArtistGrid(container: AuthenticatedAppDependencies, onOpen: (Artist) -> Unit) {
    PagedCatalogPage(
        stateKey = "artists",
        title = "全部歌手",
        totalLabel = { "$it 位歌手" },
        loader = { page -> container.musicRepository.artists(page, FULL_CATALOG_PAGE_SIZE) },
        key = { it.guid.value },
    ) { artist, modifier ->
        ArtistLockup(artist.name, "${artist.trackCount ?: 0} 首歌曲", artist.coverId, modifier = modifier) { onOpen(artist) }
    }
}

@Composable
private fun AlbumGrid(container: AuthenticatedAppDependencies, onOpen: (Album) -> Unit) {
    PagedCatalogPage(
        stateKey = "albums",
        title = "全部专辑",
        totalLabel = { "$it 张专辑" },
        loader = { page -> container.musicRepository.albums(page, FULL_CATALOG_PAGE_SIZE) },
        key = { it.guid.value },
    ) { album, modifier ->
        AlbumLockup(album.name, album.artistName.orEmpty(), album.coverId, modifier = modifier) { onOpen(album) }
    }
}

@Composable
private fun <T> PagedCatalogPage(
    stateKey: String,
    title: String,
    totalLabel: (Int) -> String,
    loader: suspend (Int) -> Page<T>,
    key: (T) -> String,
    item: @Composable (T, Modifier) -> Unit,
) {
    val retainedStore = LocalLibraryRetainedState.current
    val retained = retainedStore.paged<T>("grid:$stateKey")
    val snapshot = retained.snapshot
    val entries = snapshot.entries
    var currentPage by rememberSaveable(stateKey) { mutableStateOf(1) }
    var focusedKey by rememberSaveable(stateKey) { mutableStateOf<String?>(null) }
    var lastFocusedIndex by rememberSaveable(stateKey) { mutableStateOf(0) }
    var pendingPage by remember(stateKey) { mutableStateOf<Int?>(null) }
    var pagerFocusedTarget by remember(stateKey) { mutableStateOf<CatalogPagerTarget?>(null) }
    var initialFocusRequested by remember(stateKey) { mutableStateOf(false) }
    val previousPageFocus = remember(stateKey) { FocusRequester() }
    val nextPageFocus = remember(stateKey) { FocusRequester() }

    fun load(target: Int) {
        if (retained.loading || target > 1 && !retained.snapshot.hasNext) return
        retained.loading = true
        retainedStore.scope.launch {
            runCatching { loader(target) }
                .onSuccess { retained.snapshot = retainLoadedPage(retained.snapshot, it, key) }
                .onFailure {
                    retained.snapshot = retained.snapshot.copy(
                        error = (it as? AppException)?.error ?: AppError.Unknown(),
                        initialLoadCompleted = retained.snapshot.initialLoadCompleted || target == 1,
                    )
                }
            retained.loading = false
        }
    }
    LaunchedEffect(stateKey) {
        if (shouldLoadInitialPage(retained.snapshot)) {
            load(1)
        }
    }

    Box(Modifier.fillMaxSize()) {
        val columns = 4
        val rows = 3
        val pageSize = FULL_CATALOG_PAGE_SIZE
        val horizontalPadding = 64.dp
        val verticalPadding = 44.dp
        val gridHeight = 95.dp * rows + 14.dp * (rows - 1) + 8.dp
        val totalPages = catalogPageCount(snapshot.total, entries.size, pageSize)
        val visibleEntries = catalogPageEntries(entries, currentPage, pageSize)
        val itemFocuses = remember(stateKey, pageSize) { List(pageSize) { FocusRequester() } }
        val retryFocus = remember(stateKey) { FocusRequester() }
        val canPrevious = currentPage > 1
        val canNext = currentPage < totalPages
        val returnItemFocus = itemFocuses[
            lastFocusedIndex.coerceIn(0, visibleEntries.lastIndex.coerceAtLeast(0)),
        ]

        fun showPage(target: Int) {
            if (target !in 1..totalPages) return
            val start = catalogPageStartIndex(target, pageSize)
            if (start < entries.size) {
                currentPage = target
                pendingPage = null
            } else {
                pendingPage = target
                if (!retained.loading) load(target)
            }
        }

        LaunchedEffect(snapshot.initialLoadCompleted, entries, pageSize, focusedKey) {
            if (!snapshot.initialLoadCompleted || entries.isEmpty() || initialFocusRequested) return@LaunchedEffect
            val retainedIndex = focusedKey?.let { retainedKey -> entries.indexOfFirst { key(it) == retainedKey } } ?: -1
            val targetPage = if (retainedIndex >= 0) retainedIndex / pageSize + 1 else currentPage.coerceIn(1, totalPages)
            if (currentPage != targetPage) {
                currentPage = targetPage
                return@LaunchedEffect
            }
            val targetIndex = if (retainedIndex >= 0) retainedIndex % pageSize else 0
            focusedKey = key(visibleEntries.getOrElse(targetIndex) { visibleEntries.first() })
            lastFocusedIndex = targetIndex.coerceAtMost(visibleEntries.lastIndex)
            yield()
            runCatching { itemFocuses[lastFocusedIndex].requestFocus() }
            initialFocusRequested = true
        }

        LaunchedEffect(snapshot.initialLoadCompleted, entries, snapshot.error) {
            if (
                !snapshot.initialLoadCompleted ||
                entries.isNotEmpty() ||
                snapshot.error == null ||
                initialFocusRequested
            ) return@LaunchedEffect
            yield()
            runCatching { retryFocus.requestFocus() }
            initialFocusRequested = true
        }

        LaunchedEffect(snapshot.initialLoadCompleted, totalPages, pageSize) {
            if (snapshot.initialLoadCompleted && currentPage > totalPages) currentPage = totalPages
        }

        LaunchedEffect(currentPage, pageSize, entries.size, snapshot.page, snapshot.hasNext) {
            if (
                snapshot.initialLoadCompleted &&
                !retained.loading &&
                shouldPrefetchCatalogContinuation(currentPage, pageSize, entries.size, snapshot.hasNext)
            ) {
                load(snapshot.page + 1)
            }
        }

        LaunchedEffect(pendingPage, entries.size, snapshot.hasNext, retained.loading, snapshot.error) {
            val target = pendingPage ?: return@LaunchedEffect
            if (catalogPageStartIndex(target, pageSize) < entries.size) {
                currentPage = target.coerceAtMost(totalPages)
                pendingPage = null
            } else if (!retained.loading && snapshot.hasNext && snapshot.error == null) {
                load(target)
            } else if (!retained.loading) {
                pendingPage = null
            }
        }

        LaunchedEffect(canPrevious, canNext, pagerFocusedTarget) {
            when {
                pagerFocusedTarget == CatalogPagerTarget.Previous && !canPrevious && canNext -> {
                    yield()
                    runCatching { nextPageFocus.requestFocus() }
                }

                pagerFocusedTarget == CatalogPagerTarget.Next && !canNext && canPrevious -> {
                    yield()
                    runCatching { previousPageFocus.requestFocus() }
                }
            }
        }

        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = horizontalPadding, vertical = verticalPadding),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontSize = 40.sp, fontWeight = FontWeight.Bold)
                snapshot.total?.let { total ->
                    Spacer(Modifier.width(14.dp))
                    Text(totalLabel(total), color = FnColors.Muted, fontSize = 12.sp)
                }
                snapshot.error?.let { error ->
                    Spacer(Modifier.width(18.dp))
                    Text(appErrorMessage(error), color = FnColors.Coral, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(20.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(gridHeight),
                userScrollEnabled = false,
                contentPadding = PaddingValues(4.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(
                    count = visibleEntries.size,
                    key = { index -> key(visibleEntries[index]) },
                ) { index ->
                    val entry = visibleEntries[index]
                    val entryKey = key(entry)
                    val column = index % columns
                    val nextRowIndex = index + columns
                    val pagerTarget = catalogPagerTarget(column, columns, canPrevious, canNext)
                    item(
                        entry,
                        Modifier
                            .focusProperties {
                                left = itemFocuses.getOrNull(index - 1)
                                    ?.takeIf { column > 0 }
                                    ?: FocusRequester.Cancel
                                right = itemFocuses.getOrNull(index + 1)
                                    ?.takeIf { column < columns - 1 && index + 1 < visibleEntries.size }
                                    ?: FocusRequester.Cancel
                                up = itemFocuses.getOrNull(index - columns) ?: FocusRequester.Cancel
                                down = if (nextRowIndex < visibleEntries.size) {
                                    itemFocuses[nextRowIndex]
                                } else {
                                    when (pagerTarget) {
                                        CatalogPagerTarget.Previous -> previousPageFocus
                                        CatalogPagerTarget.Next -> nextPageFocus
                                        null -> FocusRequester.Cancel
                                    }
                                }
                            }
                            .focusRequester(itemFocuses[index])
                            .onFocusChanged {
                                if (it.isFocused) {
                                    focusedKey = entryKey
                                    lastFocusedIndex = index
                                }
                            },
                    )
                }

                if (visibleEntries.isEmpty() && snapshot.error != null) {
                    item {
                        CatalogRetryButton(
                            loading = retained.loading,
                            modifier = Modifier.focusRequester(retryFocus),
                        ) { load(1) }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            CatalogPager(
                currentPage = currentPage,
                totalPages = totalPages,
                canPrevious = canPrevious,
                canNext = canNext,
                previousFocus = previousPageFocus,
                nextFocus = nextPageFocus,
                upFocus = returnItemFocus,
                onPagerFocused = { pagerFocusedTarget = it },
                onPrevious = { showPage(currentPage - 1) },
                onNext = { showPage(currentPage + 1) },
            )
        }
    }
}

@Composable
private fun <T> GridPage(
    title: String,
    entries: List<T>,
    key: (T) -> String,
    item: @Composable (T, Modifier) -> Unit,
) {
    var focusedKey by rememberSaveable(title) { mutableStateOf<String?>(null) }
    var initialFocusRequested by remember(title) { mutableStateOf(false) }
    val contentFocus = remember(title) { FocusRequester() }
    val gridState = rememberLazyGridState()
    LaunchedEffect(entries, focusedKey) {
        if (entries.isEmpty() || initialFocusRequested) return@LaunchedEffect
        val keys = entries.map(key)
        focusedKey = focusedKey?.takeIf(keys::contains) ?: keys.first()
        yield()
        runCatching { contentFocus.requestFocus() }
        initialFocusRequested = true
    }
    Column(Modifier.fillMaxSize().padding(64.dp, 44.dp)) {
        Text(title, fontSize = 40.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(20.dp))
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(4),
            contentPadding = PaddingValues(4.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(entries, key = key) { entry ->
                val entryKey = key(entry)
                item(
                    entry,
                    Modifier.then(if (focusedKey == entryKey) Modifier.focusRequester(contentFocus) else Modifier)
                        .onFocusChanged { if (it.isFocused) focusedKey = entryKey },
                )
            }
        }
    }
}

private enum class ArtistDetailSection { Songs, Albums }

private data class TrackDetailTab(
    val key: String,
    val label: String,
    val selected: Boolean,
    val onFocus: () -> Unit,
    val onSelect: () -> Unit,
)

private data class TrackDetailHeader(
    val kind: String,
    val declaredTrackCount: Int? = null,
    val extraMetadata: String? = null,
    val artworkFallback: CollectionArtworkFallback = CollectionArtworkFallback.Initial,
    val tabs: List<TrackDetailTab> = emptyList(),
    val onBack: () -> Unit,
)

private enum class CollectionArtworkFallback { Initial, Artist, Favorites, Collection }

private sealed interface TrackCollectionPrimaryAction {
    data object PlayAll : TrackCollectionPrimaryAction
    data class StartRoam(val onStarted: () -> Unit) : TrackCollectionPrimaryAction
}

@Composable
private fun ArtistDetail(
    container: AuthenticatedAppDependencies,
    artist: Artist,
    onBack: () -> Unit,
    onAlbum: (Album) -> Unit,
    onPlayer: (Track) -> Unit,
) {
    val stateKey = "artist:${artist.guid.value}"
    val retainedStore = LocalLibraryRetainedState.current
    val albumState = retainedStore.paged<Album>("$stateKey:albums")
    val albumSnapshot = albumState.snapshot
    val albums = albumSnapshot.entries
    var selectedSection by rememberSaveable(stateKey) { mutableStateOf(ArtistDetailSection.Songs) }
    var focusedArea by rememberSaveable(stateKey) { mutableStateOf("songs") }
    fun loadAlbums(target: Int) {
        if (albumState.loading || target > 1 && !albumState.snapshot.hasNext) return
        albumState.loading = true
        retainedStore.scope.launch {
            runCatching { container.musicRepository.artistAlbums(artist.guid.value, target) }
                .onSuccess {
                    albumState.snapshot = retainLoadedPage(albumState.snapshot, it) { album -> album.guid.value }
                }
                .onFailure {
                    albumState.snapshot = albumState.snapshot.copy(
                        error = (it as? AppException)?.error ?: AppError.Unknown(),
                        initialLoadCompleted = albumState.snapshot.initialLoadCompleted || target == 1,
                    )
                }
            albumState.loading = false
        }
    }
    LaunchedEffect(stateKey) {
        if (shouldLoadInitialPage(albumState.snapshot)) loadAlbums(1)
    }
    val tabs = ArtistDetailSection.entries.map { section ->
        TrackDetailTab(
            key = "artist-tab:${section.name}",
            label = if (section == ArtistDetailSection.Songs) "歌曲" else "专辑",
            selected = selectedSection == section,
            onFocus = { focusedArea = "tabs" },
            onSelect = {
                selectedSection = section
                focusedArea = "tabs"
            },
        )
    }
    TrackCollection(
        container = container,
        stateKey = "$stateKey:tracks",
        title = artist.name,
        coverId = artist.coverId,
        loader = { container.musicRepository.artistTracks(artist.guid.value, it) },
        queueSource = { sort -> QueueSource.Artist(artist.guid.value, sort) },
        onPlayer = onPlayer,
        initialFocusEnabled = selectedSection == ArtistDetailSection.Songs && focusedArea == "songs",
        onFocusOwnerChanged = { focusedArea = "songs" },
        detailHeader = TrackDetailHeader(
            kind = "歌手",
            declaredTrackCount = artist.trackCount,
            extraMetadata = artist.albumCount?.let { "$it 张专辑" },
            artworkFallback = CollectionArtworkFallback.Artist,
            tabs = tabs,
            onBack = onBack,
        ),
        showTrackList = selectedSection == ArtistDetailSection.Songs,
        alternateContent = {
            ArtistAlbumGrid(
                stateKey = "$stateKey:album-grid",
                snapshot = albumSnapshot,
                loading = albumState.loading,
                initialFocusEnabled = selectedSection == ArtistDetailSection.Albums && focusedArea == "albums",
                onLoad = ::loadAlbums,
                onFocused = { focusedArea = "albums" },
                onAlbum = onAlbum,
            )
        },
    )
}

@Composable
private fun ArtistAlbumGrid(
    stateKey: String,
    snapshot: RetainedPageSnapshot<Album>,
    loading: Boolean,
    initialFocusEnabled: Boolean,
    onLoad: (Int) -> Unit,
    onFocused: () -> Unit,
    onAlbum: (Album) -> Unit,
) {
    val albums = snapshot.entries
    var focusedKey by rememberSaveable(stateKey) { mutableStateOf<String?>(null) }
    var initialFocusRequested by remember(stateKey) { mutableStateOf(false) }
    val restoredFocus = remember(stateKey) { FocusRequester() }
    val gridState = rememberLazyGridState()
    LaunchedEffect(snapshot.initialLoadCompleted, albums, initialFocusEnabled, focusedKey) {
        if (!initialFocusEnabled || !snapshot.initialLoadCompleted || albums.isEmpty() || initialFocusRequested) return@LaunchedEffect
        val availableKeys = albums.map { it.guid.value }
        val targetKey = focusedKey?.takeIf(availableKeys::contains) ?: availableKeys.first()
        if (focusedKey != targetKey) {
            focusedKey = targetKey
            return@LaunchedEffect
        }
        repeat(3) {
            withFrameNanos { }
            if (runCatching { restoredFocus.requestFocus() }.getOrDefault(false)) {
                initialFocusRequested = true
                return@LaunchedEffect
            }
        }
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        state = gridState,
        modifier = Modifier.fillMaxSize().padding(top = 12.dp),
        contentPadding = PaddingValues(4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (albums.isEmpty() && loading) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text("正在加载专辑", color = FnColors.Muted, fontSize = 16.sp, modifier = Modifier.padding(vertical = 20.dp))
            }
        }
        items(albums, key = { it.guid.value }) { album ->
            val index = albums.indexOf(album)
            DetailAlbumCard(
                album = album,
                modifier = Modifier
                    .then(if (focusedKey == album.guid.value) Modifier.focusRequester(restoredFocus) else Modifier)
                    .onFocusChanged {
                        if (it.isFocused) {
                            focusedKey = album.guid.value
                            onFocused()
                            if (snapshot.hasNext && index >= albums.size - 6) onLoad(snapshot.page + 1)
                        }
                    },
                onClick = {
                    focusedKey = album.guid.value
                    onAlbum(album)
                },
            )
        }
        if (albums.isEmpty() && !loading && snapshot.error != null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Button(onClick = { onLoad(1) }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Text("专辑加载失败，重试")
                }
            }
        }
        if (snapshot.hasNext) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Button(
                    enabled = !loading,
                    onClick = { onLoad(snapshot.page + 1) },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Text(if (loading) "正在加载" else "加载更多专辑")
                }
            }
        }
    }
}

@Composable
private fun DetailAlbumCard(album: Album, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val container = LocalAuthenticatedDependencies.current
    val albumCoverId = album.coverId
    val shape = RoundedCornerShape(6.dp)
    Button(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(106.dp)
            .onFocusChanged { state ->
                if (state.isFocused && albumCoverId != null) {
                    container.artworkBitmapCache.prefetch(albumCoverId, CoverVariant.Grid)
                }
            },
        shape = ButtonDefaults.shape(shape, shape, shape, shape, shape),
        scale = ButtonDefaults.scale(focusedScale = 1.025f),
        colors = ButtonDefaults.colors(
            containerColor = FnColors.Surface,
            contentColor = FnColors.Text,
            focusedContainerColor = FnColors.FocusFill,
            focusedContentColor = FnColors.Text,
            pressedContainerColor = FnColors.FocusFill,
            pressedContentColor = FnColors.Text,
        ),
        contentPadding = PaddingValues(9.dp),
    ) {
        val contentColor = LocalContentColor.current
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            val artworkShape = RoundedCornerShape(4.dp)
            if (albumCoverId != null) {
                RemoteArtwork(
                    container = container,
                    coverId = albumCoverId,
                    variant = CoverVariant.Compact,
                    modifier = Modifier.size(88.dp),
                    shape = artworkShape,
                    contentScale = ContentScale.Crop,
                    placeholderContent = {
                        InitialArtworkPlaceholder(album.name, FnColors.Coral, Modifier.fillMaxSize(), artworkShape)
                    },
                )
            } else {
                InitialArtworkPlaceholder(album.name, FnColors.Coral, Modifier.size(88.dp), artworkShape)
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                Text(
                    album.name,
                    color = contentColor,
                    fontSize = 16.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val metadata = listOfNotNull(
                    album.releaseDate?.takeIf(String::isNotBlank),
                    album.trackCount?.let { "$it 首" },
                ).joinToString(" · ")
                if (metadata.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        metadata,
                        color = contentColor.copy(alpha = 0.68f),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private const val FOLDER_QUEUE_PAGE_SIZE = 50
private const val FOLDER_SORT = "path,asc"

/** 按服务端曲目路径分层浏览文件夹与音频文件。 */
@Composable
private fun FolderBrowser(
    container: AuthenticatedAppDependencies,
    path: String?,
    onBack: () -> Unit,
    onFolder: (String) -> Unit,
    onPlayer: (Track) -> Unit,
) {
    var listing by remember(path) { mutableStateOf<FolderListing?>(null) }
    var loading by remember(path) { mutableStateOf(true) }
    var error by remember(path) { mutableStateOf<AppError?>(null) }
    var focusedKey by rememberSaveable(path) { mutableStateOf<String?>(null) }
    var initialFocusRequested by remember(path) { mutableStateOf(false) }
    val restoredFocus = remember(path) { FocusRequester() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(path) {
        loading = true
        error = null
        runCatching {
            val tree = container.musicRepository.folderTree()
            tree.listing(path ?: tree.rootPath)
        }.onSuccess { listing = it }.onFailure {
            error = (it as? AppException)?.error ?: AppError.Unknown(it.message)
        }
        loading = false
    }
    val current = listing
    LaunchedEffect(current, loading, focusedKey) {
        if (initialFocusRequested || loading || current == null) return@LaunchedEffect
        val keys = buildList {
            addAll(current.subfolders.map { "dir:${it.path}" })
            addAll(current.files.filter { isTrackPlayable(it.track) }.map { "file:${it.track.guid.value}" })
            add("folder-play-all")
            add("folder-back")
        }
        val target = focusedKey?.takeIf(keys::contains) ?: keys.firstOrNull()
        if (target != focusedKey) {
            focusedKey = target
            return@LaunchedEffect
        }
        repeat(3) {
            withFrameNanos { }
            if (runCatching { restoredFocus.requestFocus() }.getOrDefault(false)) {
                initialFocusRequested = true
                return@LaunchedEffect
            }
        }
    }
    fun play(selected: Track?) {
        val folder = current ?: return
        scope.launch {
            error = null
            val all = runCatching { container.musicRepository.folderTracks(folder.path) }.getOrElse {
                error = (it as? AppException)?.error ?: AppError.Unknown(it.message)
                return@launch
            }
            val target = (selected ?: all.firstOrNull(::isTrackPlayable))?.takeIf(::isTrackPlayable)
            if (target == null) {
                error = AppError.Empty
                return@launch
            }
            val pages = all.chunked(FOLDER_QUEUE_PAGE_SIZE).mapIndexed { pageIndex, chunk ->
                Page(chunk, pageIndex + 1, FOLDER_QUEUE_PAGE_SIZE, all.size, FOLDER_SORT)
            }
            val selectedIndex = all.indexOfFirst { it.guid == target.guid }
            val window = if (selectedIndex >= 0) exactTrackQueueWindow(pages, selectedIndex) else null
            if (window == null) {
                error = AppError.CollectionChanged
                return@launch
            }
            val queue = runCatching { container.musicRepository.prepareQueue(window.items) }.getOrElse {
                error = (it as? AppException)?.error ?: AppError.Unknown(it.message)
                return@launch
            }
            val segmentIds = window.segments.flatMap(QueuePageSegment::mediaIds)
            val queueIndex = queue.indexOfFirst { it.track.guid == target.guid }
            if (queue.isEmpty() || queueIndex < 0 || queue.map { it.track.guid.value } != segmentIds) {
                error = AppError.TranscodeUnavailable
                return@launch
            }
            val transition = runCatching {
                container.playbackController.playQueue(
                    tracks = queue,
                    startIndex = queueIndex,
                    source = QueueSource.Folder(folder.path, FOLDER_SORT),
                    windowStart = window.segments.first().sourceStartIndex,
                    firstPage = window.segments.first().page,
                    lastPage = window.segments.last().page,
                    knownTotal = all.size,
                    segments = window.segments,
                )
            }.getOrElse {
                error = AppError.Unknown(it.message)
                return@launch
            }
            if (transition == null) {
                error = AppError.TranscodeUnavailable
                return@launch
            }
            runCatching { transition.awaitCommitted() }
                .onSuccess { onPlayer(target) }
                .onFailure { error = AppError.Unknown(it.message) }
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 42.dp, vertical = 24.dp)) {
        Row(Modifier.fillMaxWidth().height(124.dp), verticalAlignment = Alignment.Top) {
            DetailBackButton(
                modifier = Modifier
                    .then(if (focusedKey == "folder-back") Modifier.focusRequester(restoredFocus) else Modifier)
                    .onFocusChanged { if (it.isFocused) focusedKey = "folder-back" },
                onClick = onBack,
            )
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                Text("文件夹", color = FnColors.Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(
                    current?.name ?: "音乐文件夹",
                    fontSize = 28.sp,
                    lineHeight = 32.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                val subtitle = buildList {
                    current?.path?.let(::add)
                    current?.let { add("${it.subfolders.size} 个文件夹 · ${it.totalTrackCount} 首歌曲") }
                }.joinToString("  ·  ")
                if (subtitle.isNotBlank()) {
                    Text(subtitle, color = FnColors.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.width(16.dp))
            val playShape = RoundedCornerShape(6.dp)
            Button(
                enabled = (current?.totalTrackCount ?: 0) > 0,
                onClick = { play(null) },
                modifier = Modifier
                    .then(if (focusedKey == "folder-play-all") Modifier.focusRequester(restoredFocus) else Modifier)
                    .onFocusChanged { if (it.isFocused) focusedKey = "folder-play-all" }
                    .align(Alignment.CenterVertically)
                    .height(44.dp),
                shape = ButtonDefaults.shape(playShape, playShape, playShape, playShape, playShape),
                scale = ButtonDefaults.scale(focusedScale = 1.035f),
                colors = ButtonDefaults.colors(
                    containerColor = FnColors.Surface,
                    contentColor = FnColors.Text,
                    focusedContainerColor = FnColors.FocusFill,
                    focusedContentColor = FnColors.Text,
                    pressedContainerColor = FnColors.FocusFill,
                    pressedContentColor = FnColors.Text,
                ),
                border = ButtonDefaults.border(
                    border = Border(BorderStroke(1.dp, FnColors.Coral.copy(alpha = 0.76f)), shape = playShape),
                    focusedBorder = Border(BorderStroke(1.5.dp, FnColors.Coral), shape = playShape),
                    pressedBorder = Border(BorderStroke(1.5.dp, FnColors.Coral), shape = playShape),
                ),
                contentPadding = PaddingValues(horizontal = 19.dp, vertical = 0.dp),
            ) {
                Text("▶  播放全部", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(18.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(FnColors.Divider))
        DetailTrackColumnHeader()
        Box(Modifier.fillMaxWidth().height(1.dp).background(FnColors.Divider.copy(alpha = 0.8f)))
        val currentError = error
        LazyColumn(Modifier.weight(1f)) {
            if (currentError != null) {
                item { InlineError(currentError) }
            }
            if (loading) {
                item {
                    Text("正在读取文件夹", color = FnColors.Muted, fontSize = 16.sp, modifier = Modifier.padding(vertical = 20.dp))
                }
            }
            if (!loading && error == null && current != null && current.subfolders.isEmpty() && current.files.isEmpty()) {
                item {
                    Text("此文件夹没有歌曲", color = FnColors.Muted, fontSize = 17.sp, modifier = Modifier.padding(vertical = 24.dp))
                }
            }
            items(current?.subfolders.orEmpty(), key = { "dir:${it.path}" }) { folder ->
                val key = "dir:${folder.path}"
                FolderRow(
                    entry = folder,
                    modifier = Modifier
                        .then(if (focusedKey == key) Modifier.focusRequester(restoredFocus) else Modifier)
                        .onFocusChanged { if (it.isFocused) focusedKey = key },
                ) {
                    focusedKey = key
                    onFolder(folder.path)
                }
            }
            itemsIndexed(current?.files.orEmpty(), key = { _, file -> "file:${file.track.guid.value}" }) { index, file ->
                val key = "file:${file.track.guid.value}"
                DetailTrackRow(
                    index = index,
                    track = file.track,
                    enabled = isTrackPlayable(file.track),
                    primaryLabel = file.fileName,
                    secondaryLabel = buildList {
                        file.track.artistName?.let(::add)
                        file.track.title.takeIf { it != file.fileName.substringBeforeLast('.') }?.let(::add)
                    }.joinToString("  ·  ").ifBlank { null },
                    modifier = Modifier
                        .then(if (focusedKey == key) Modifier.focusRequester(restoredFocus) else Modifier)
                        .onFocusChanged { if (it.isFocused) focusedKey = key },
                ) {
                    focusedKey = key
                    play(file.track)
                }
            }
        }
    }
}

@Composable
private fun FolderRow(
    entry: FolderEntry,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(5.dp)
    Button(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(58.dp)
            .semantics { contentDescription = "文件夹 ${entry.name}，${entry.trackCount} 首歌曲" },
        shape = ButtonDefaults.shape(shape, shape, shape, shape, shape),
        scale = ButtonDefaults.scale(focusedScale = 1f),
        colors = ButtonDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = FnColors.Text,
            focusedContainerColor = FnColors.FocusFill,
            focusedContentColor = FnColors.Text,
            pressedContainerColor = FnColors.FocusFill,
            pressedContentColor = FnColors.Text,
        ),
        contentPadding = PaddingValues(horizontal = 15.dp, vertical = 0.dp),
    ) {
        val contentColor = LocalContentColor.current
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(54.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(22.dp)) {
                    drawPath(folderPath(size), contentColor)
                }
            }
            Text(
                entry.name,
                color = contentColor,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${entry.fileCount} 个文件",
                color = contentColor.copy(alpha = 0.72f),
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(220.dp),
            )
            Text(
                "${entry.trackCount} 首",
                color = contentColor.copy(alpha = 0.72f),
                fontSize = 13.sp,
                textAlign = TextAlign.End,
                modifier = Modifier.width(84.dp),
            )
            Spacer(Modifier.width(70.dp))
        }
    }
}

@Composable
private fun TrackCollection(
    container: AuthenticatedAppDependencies,
    stateKey: String,
    title: String,
    subtitle: String = "",
    coverId: String? = null,
    loader: suspend (Int) -> Page<Track>,
    queueSource: (String) -> QueueSource,
    onPlayer: (Track) -> Unit,
    initialFocusEnabled: Boolean = true,
    onFocusOwnerChanged: () -> Unit = {},
    detailHeader: TrackDetailHeader,
    primaryAction: TrackCollectionPrimaryAction = TrackCollectionPrimaryAction.PlayAll,
    showTrackList: Boolean = true,
    alternateContent: @Composable () -> Unit = {},
    contentRevision: Long = 0L,
    emptyMessage: String = "暂无歌曲",
) {
    val retainedStore = LocalLibraryRetainedState.current
    val retained = retainedStore.tracks(stateKey)
    val snapshot = retained.snapshot
    val tracks = snapshot.tracks
    val loadedPages = snapshot.loadedPages
    val page = snapshot.page
    val hasNext = snapshot.hasNext
    val loading = retained.loading
    val error = snapshot.error
    val expectedTotal = snapshot.expectedTotal
    val expectedSort = snapshot.expectedSort
    var focusedKey by rememberSaveable(stateKey) { mutableStateOf<String?>(null) }
    var initialFocusRequested by remember(stateKey) { mutableStateOf(false) }
    val restoredFocus = remember(stateKey) { FocusRequester() }
    val listState = rememberLazyListState()
    val actionScope = rememberCoroutineScope()
    var primaryActionRunning by remember(stateKey) { mutableStateOf(false) }
    var loadedContentRevision by rememberSaveable(stateKey) { mutableStateOf<Long?>(null) }
    fun setError(value: AppError?) {
        retained.snapshot = retained.snapshot.copy(error = value)
    }
    fun load(target: Int) {
        if (retained.loading) return
        retained.loading = true
        retainedStore.scope.launch {
            runCatching { loader(target) }
                .onSuccess {
                    retained.snapshot = retainTrackCollectionPage(retained.snapshot, it, target)
                }
                .onFailure {
                    retained.snapshot = retained.snapshot.copy(
                        error = (it as? AppException)?.error ?: AppError.Unknown(),
                        initialLoadCompleted = retained.snapshot.initialLoadCompleted || target == 1,
                    )
                }
            retained.loading = false
        }
    }
    fun play(index: Int) {
        val target = tracks.getOrNull(index)?.takeIf(::isTrackPlayable) ?: return
        val window = exactTrackQueueWindow(loadedPages, index) ?: run {
            setError(AppError.CollectionChanged)
            return
        }
        val sort = expectedSort ?: run {
            setError(AppError.CollectionChanged)
            return
        }
        actionScope.launch {
            val queue = runCatching { container.musicRepository.prepareQueue(window.items) }
                .getOrElse { failure ->
                    setError((failure as? AppException)?.error ?: AppError.Unknown(failure.message))
                    return@launch
                }
            val queueIds = queue.map { it.track.guid.value }
            val segmentIds = window.segments.flatMap(QueuePageSegment::mediaIds)
            val queueIndex = queue.indexOfFirst { it.track.guid == target.guid }
            if (queueIds != segmentIds || queueIndex < 0) {
                setError(AppError.TranscodeUnavailable)
                return@launch
            }
            if (queue.isEmpty()) {
                setError(AppError.TranscodeUnavailable)
                return@launch
            }
            val transition = runCatching {
                container.playbackController.playQueue(
                    tracks = queue,
                    startIndex = queueIndex,
                    source = queueSource(sort),
                    windowStart = window.segments.first().sourceStartIndex,
                    firstPage = window.segments.first().page,
                    lastPage = window.segments.last().page,
                    knownTotal = expectedTotal,
                    segments = window.segments,
                )
            }.getOrElse {
                setError(AppError.Unknown(it.message))
                return@launch
            }
            if (transition == null) {
                setError(AppError.TranscodeUnavailable)
                return@launch
            }
            runCatching { transition.awaitCommitted() }
                .onSuccess {
                    setError(null)
                    onPlayer(target)
                }
                .onFailure { setError(AppError.Unknown(it.message)) }
        }
    }
    fun runPrimaryAction() {
        when (val action = primaryAction) {
            TrackCollectionPrimaryAction.PlayAll -> play(tracks.indexOfFirst(::isTrackPlayable))
            is TrackCollectionPrimaryAction.StartRoam -> {
                if (primaryActionRunning) return
                if (container.playbackController.state.value.queueKind == QueueKind.Roam) {
                    action.onStarted()
                    return
                }
                primaryActionRunning = true
                actionScope.launch {
                    if (container.playbackController.startRoam()) {
                        setError(null)
                        action.onStarted()
                    } else {
                        setError(container.playbackController.state.value.roamError ?: AppError.Unknown())
                    }
                    primaryActionRunning = false
                }
            }
        }
    }
    LaunchedEffect(stateKey, contentRevision) {
        if (loadedContentRevision != null && loadedContentRevision != contentRevision) {
            retained.snapshot = RetainedTrackCollectionSnapshot()
            initialFocusRequested = false
        }
        loadedContentRevision = contentRevision
        if (!retained.snapshot.initialLoadCompleted) {
            load(1)
        }
    }
    val playableTracks = tracks.filter(::isTrackPlayable)
    val primaryActionEnabled = when (primaryAction) {
        TrackCollectionPrimaryAction.PlayAll -> playableTracks.isNotEmpty()
        is TrackCollectionPrimaryAction.StartRoam -> true
    }
    val primaryActionLabel = when (primaryAction) {
        TrackCollectionPrimaryAction.PlayAll -> "播放全部"
        is TrackCollectionPrimaryAction.StartRoam -> "随机漫游"
    }
    LaunchedEffect(snapshot.initialLoadCompleted, tracks, focusedKey, initialFocusEnabled, showTrackList, primaryActionEnabled) {
        if (!initialFocusEnabled || !snapshot.initialLoadCompleted || initialFocusRequested) return@LaunchedEffect
        val availableKeys = buildList {
            if (primaryActionEnabled) add("primary-action")
            detailHeader.tabs.filter { it.selected }.forEach { add(it.key) }
            if (showTrackList) addAll(playableTracks.map { it.guid.value })
            add("detail-back")
        }
        val targetKey = focusedKey?.takeIf(availableKeys::contains) ?: availableKeys.firstOrNull()
        if (focusedKey != targetKey) {
            focusedKey = targetKey
            return@LaunchedEffect
        }
        if (targetKey != null) {
            repeat(3) {
                withFrameNanos { }
                if (runCatching { restoredFocus.requestFocus() }.getOrDefault(false)) {
                    initialFocusRequested = true
                    return@LaunchedEffect
                }
            }
        }
    }
    DetailTrackCollection(
        container = container,
        header = detailHeader,
        title = title,
        subtitle = subtitle,
        coverId = coverId,
        trackCount = detailHeader.declaredTrackCount ?: expectedTotal?.takeIf { it > 0 },
        tracks = tracks,
        loading = loading,
        error = error,
        hasNext = hasNext,
        listState = listState,
        focusedKey = focusedKey,
        restoredFocus = restoredFocus,
        primaryActionLabel = primaryActionLabel,
        primaryActionEnabled = primaryActionEnabled,
        showTrackList = showTrackList,
        onFocusKey = {
            focusedKey = it
            onFocusOwnerChanged()
        },
        onPrimaryAction = ::runPrimaryAction,
        onTrackFocused = { index, key ->
            focusedKey = key
            onFocusOwnerChanged()
            if (hasNext && index >= tracks.size - 15) load(page + 1)
        },
        onTrack = ::play,
        onLoadMore = { load(page + 1) },
        alternateContent = alternateContent,
        emptyMessage = emptyMessage,
    )
}

@Composable
private fun DetailTrackCollection(
    container: AuthenticatedAppDependencies,
    header: TrackDetailHeader,
    title: String,
    subtitle: String,
    coverId: String?,
    trackCount: Int?,
    tracks: List<Track>,
    loading: Boolean,
    error: AppError?,
    hasNext: Boolean,
    listState: androidx.compose.foundation.lazy.LazyListState,
    focusedKey: String?,
    restoredFocus: FocusRequester,
    primaryActionLabel: String,
    primaryActionEnabled: Boolean,
    showTrackList: Boolean,
    onFocusKey: (String) -> Unit,
    onPrimaryAction: () -> Unit,
    onTrackFocused: (Int, String) -> Unit,
    onTrack: (Int) -> Unit,
    onLoadMore: () -> Unit,
    alternateContent: @Composable () -> Unit,
    emptyMessage: String,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 42.dp, vertical = 24.dp)) {
        Row(Modifier.fillMaxWidth().height(184.dp), verticalAlignment = Alignment.Top) {
            DetailBackButton(
                modifier = Modifier
                    .then(if (focusedKey == "detail-back") Modifier.focusRequester(restoredFocus) else Modifier)
                    .onFocusChanged { if (it.isFocused) onFocusKey("detail-back") },
                onClick = header.onBack,
            )
            Spacer(Modifier.width(18.dp))
            val artworkShape = RoundedCornerShape(6.dp)
            CollectionArtwork(
                container = container,
                title = title,
                coverId = coverId,
                fallback = header.artworkFallback,
                modifier = Modifier.size(184.dp),
                shape = artworkShape,
            )
            Spacer(Modifier.width(24.dp))
            Column(Modifier.weight(1f).fillMaxHeight()) {
                if (header.kind.isNotBlank() && header.kind != title) {
                    Text(header.kind, color = FnColors.Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(7.dp))
                }
                Text(
                    title,
                    fontSize = 31.sp,
                    lineHeight = 35.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val metadata = buildList {
                    if (subtitle.isNotBlank()) add(subtitle)
                    trackCount?.let { add("$it 首歌曲") }
                    header.extraMetadata?.takeIf(String::isNotBlank)?.let(::add)
                }.joinToString("  ·  ")
                if (metadata.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(metadata, color = FnColors.Muted, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    header.tabs.forEach { tab ->
                        DetailTabButton(
                            label = tab.label,
                            selected = tab.selected,
                            modifier = Modifier
                                .then(if (focusedKey == tab.key) Modifier.focusRequester(restoredFocus) else Modifier)
                                .onFocusChanged {
                                    if (it.isFocused) {
                                        onFocusKey(tab.key)
                                        tab.onFocus()
                                    }
                                },
                            onClick = tab.onSelect,
                        )
                    }
                    val primaryShape = RoundedCornerShape(6.dp)
                    Button(
                        enabled = primaryActionEnabled,
                        onClick = onPrimaryAction,
                        modifier = Modifier
                            .then(if (focusedKey == "primary-action") Modifier.focusRequester(restoredFocus) else Modifier)
                            .onFocusChanged { if (it.isFocused) onFocusKey("primary-action") }
                            .height(44.dp),
                        shape = ButtonDefaults.shape(
                            primaryShape,
                            primaryShape,
                            primaryShape,
                            primaryShape,
                            primaryShape,
                        ),
                        scale = ButtonDefaults.scale(focusedScale = 1.035f),
                        colors = ButtonDefaults.colors(
                            containerColor = FnColors.Surface,
                            contentColor = FnColors.Text,
                            focusedContainerColor = FnColors.FocusFill,
                            focusedContentColor = FnColors.Text,
                            pressedContainerColor = FnColors.FocusFill,
                            pressedContentColor = FnColors.Text,
                        ),
                        border = ButtonDefaults.border(
                            border = Border(BorderStroke(1.dp, FnColors.Coral.copy(alpha = 0.76f)), shape = primaryShape),
                            focusedBorder = Border(BorderStroke(1.5.dp, FnColors.Coral), shape = primaryShape),
                            pressedBorder = Border(BorderStroke(1.5.dp, FnColors.Coral), shape = primaryShape),
                        ),
                        contentPadding = PaddingValues(horizontal = 19.dp, vertical = 0.dp),
                    ) {
                        Text("▶  $primaryActionLabel", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(FnColors.Divider))
        if (showTrackList) {
            DetailTrackColumnHeader()
            Box(Modifier.fillMaxWidth().height(1.dp).background(FnColors.Divider.copy(alpha = 0.8f)))
            LazyColumn(Modifier.weight(1f), state = listState) {
                if (error != null) {
                    item { InlineError(error) }
                }
                if (tracks.isEmpty() && loading) {
                    item {
                        Text("正在加载歌曲", color = FnColors.Muted, fontSize = 16.sp, modifier = Modifier.padding(vertical = 20.dp))
                    }
                }
                if (tracks.isEmpty() && !loading && error == null) {
                    item {
                        Text(
                            emptyMessage,
                            color = FnColors.Muted,
                            fontSize = 17.sp,
                            modifier = Modifier.padding(vertical = 24.dp),
                        )
                    }
                }
                itemsIndexed(tracks, key = { _, track -> track.guid.value }) { index, track ->
                    DetailTrackRow(
                        index = index,
                        track = track,
                        enabled = isTrackPlayable(track),
                        modifier = Modifier
                            .then(if (focusedKey == track.guid.value) Modifier.focusRequester(restoredFocus) else Modifier)
                            .onFocusChanged { if (it.isFocused) onTrackFocused(index, track.guid.value) },
                        onClick = { onTrack(index) },
                    )
                }
                if (hasNext) {
                    item {
                        Button(
                            enabled = !loading,
                            onClick = onLoadMore,
                            modifier = Modifier.fillMaxWidth().height(52.dp).padding(top = 5.dp),
                        ) {
                            Text(if (loading) "正在加载" else "加载更多")
                        }
                    }
                }
            }
        } else {
            Box(Modifier.weight(1f).fillMaxWidth()) { alternateContent() }
        }
    }
}

@Composable
private fun CollectionArtwork(
    container: AuthenticatedAppDependencies,
    title: String,
    coverId: String?,
    fallback: CollectionArtworkFallback,
    modifier: Modifier,
    shape: Shape,
) {
    val resolvedShape = if (fallback == CollectionArtworkFallback.Artist) CircleShape else shape
    if (coverId != null) {
        RemoteArtwork(
            container = container,
            coverId = coverId,
            variant = CoverVariant.Grid,
            modifier = modifier,
            shape = resolvedShape,
            contentScale = ContentScale.Crop,
            placeholderContent = {
                CollectionArtworkFallbackContent(title, fallback, Modifier.fillMaxSize(), resolvedShape)
            },
        )
    } else {
        CollectionArtworkFallbackContent(title, fallback, modifier, resolvedShape)
    }
}

@Composable
private fun CollectionArtworkFallbackContent(
    title: String,
    fallback: CollectionArtworkFallback,
    modifier: Modifier,
    shape: Shape,
) {
    when (fallback) {
        CollectionArtworkFallback.Artist -> ArtistAvatarPlaceholder(
            title = title,
            modifier = modifier,
            fontSize = 58.sp,
        )
        CollectionArtworkFallback.Favorites -> Box(modifier.clip(shape)) {
            HomeFeatureArtwork(HomeArtworkKind.Favorites, Modifier.fillMaxSize())
        }
        CollectionArtworkFallback.Collection -> Box(modifier.clip(shape)) {
            HomeFeatureArtwork(HomeArtworkKind.Collection, Modifier.fillMaxSize())
        }
        CollectionArtworkFallback.Initial -> InitialArtworkPlaceholder(
            text = title,
            accent = FnColors.Coral,
            modifier = modifier,
            shape = shape,
        )
    }
}

@Composable
private fun DetailBackButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = CircleShape
    Button(
        onClick = onClick,
        modifier = modifier.size(46.dp).semantics { contentDescription = "返回" },
        shape = ButtonDefaults.shape(shape, shape, shape, shape, shape),
        scale = ButtonDefaults.scale(focusedScale = 1.08f),
        colors = ButtonDefaults.colors(
            containerColor = FnColors.Surface,
            contentColor = FnColors.Text,
            focusedContainerColor = FnColors.FocusFill,
            focusedContentColor = FnColors.Text,
            pressedContainerColor = FnColors.FocusFill,
            pressedContentColor = FnColors.Text,
        ),
        contentPadding = PaddingValues(0.dp),
    ) {
        Text("‹", fontSize = 36.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun DetailTabButton(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(5.dp)
    Button(
        onClick = onClick,
        modifier = modifier.height(40.dp).semantics { this.selected = selected },
        shape = ButtonDefaults.shape(shape, shape, shape, shape, shape),
        scale = ButtonDefaults.scale(focusedScale = 1.04f),
        colors = ButtonDefaults.colors(
            containerColor = if (selected) FnColors.Coral.copy(alpha = 0.2f) else Color.Transparent,
            contentColor = if (selected) FnColors.Coral else FnColors.Muted,
            focusedContainerColor = FnColors.FocusFill,
            focusedContentColor = FnColors.Text,
            pressedContainerColor = FnColors.FocusFill,
            pressedContentColor = FnColors.Text,
        ),
        contentPadding = PaddingValues(horizontal = 17.dp, vertical = 0.dp),
    ) {
        Text(label, fontSize = 15.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
    }
}

@Composable
private fun DetailTrackColumnHeader() {
    Row(
        Modifier.fillMaxWidth().height(34.dp).padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("#", color = FnColors.Muted, fontSize = 12.sp, modifier = Modifier.width(54.dp))
        Text("歌曲", color = FnColors.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text("歌手", color = FnColors.Muted, fontSize = 12.sp, modifier = Modifier.width(220.dp))
        Text("格式", color = FnColors.Muted, fontSize = 12.sp, textAlign = TextAlign.End, modifier = Modifier.width(84.dp))
        Text("时长", color = FnColors.Muted, fontSize = 12.sp, textAlign = TextAlign.End, modifier = Modifier.width(70.dp))
    }
}

@Composable
private fun DetailTrackRow(
    index: Int,
    track: Track,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    primaryLabel: String? = null,
    secondaryLabel: String? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(5.dp)
    val audioFormat = track.audioFormatLabel() ?: "—"
    val title = primaryLabel ?: track.title
    val subtitle = secondaryLabel ?: track.albumName
    Button(
        enabled = enabled,
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(58.dp)
            .semantics {
                contentDescription = "${index + 1}. $title ${track.artistName.orEmpty()} $audioFormat"
            },
        shape = ButtonDefaults.shape(shape, shape, shape, shape, shape),
        scale = ButtonDefaults.scale(focusedScale = 1f),
        colors = ButtonDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = FnColors.Text,
            focusedContainerColor = FnColors.FocusFill,
            focusedContentColor = FnColors.Text,
            pressedContainerColor = FnColors.FocusFill,
            pressedContentColor = FnColors.Text,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = FnColors.Muted.copy(alpha = 0.5f),
        ),
        contentPadding = PaddingValues(horizontal = 15.dp, vertical = 0.dp),
    ) {
        val contentColor = LocalContentColor.current
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                (index + 1).toString().padStart(2, '0'),
                color = contentColor.copy(alpha = 0.66f),
                fontSize = 13.sp,
                modifier = Modifier.width(54.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                Text(title, color = contentColor, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                subtitle?.takeIf(String::isNotBlank)?.let {
                    Text(it, color = contentColor.copy(alpha = 0.6f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Text(
                track.artistName.orEmpty(),
                color = contentColor.copy(alpha = 0.72f),
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(220.dp),
            )
            Text(
                audioFormat,
                color = contentColor.copy(alpha = 0.72f),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier.width(84.dp),
            )
            Text(
                formatDuration(track.durationMs ?: 0),
                color = contentColor.copy(alpha = 0.72f),
                fontSize = 14.sp,
                textAlign = TextAlign.End,
                modifier = Modifier.width(70.dp),
            )
        }
    }
}

internal data class ExactTrackQueueWindow(
    val items: List<Track>,
    val segments: List<QueuePageSegment>,
)

internal fun exactTrackQueueWindow(
    pages: List<Page<Track>>,
    selectedIndex: Int,
    maxSize: Int = MAX_ACTIVE_QUEUE_ITEMS,
): ExactTrackQueueWindow? {
    val first = pages.firstOrNull() ?: return null
    if (first.pageSize <= 0 || maxSize < first.pageSize) return null
    val rawWindowSize = maxSize / first.pageSize * first.pageSize
    if (pages.withIndex().any { (index, page) ->
            page.page != first.page + index ||
                page.pageSize != first.pageSize ||
                page.total != first.total ||
                page.sort != first.sort ||
                page.items.size > page.pageSize
        }
    ) return null

    val allItems = pages.flatMap(Page<Track>::items)
    val selected = allItems.getOrNull(selectedIndex)?.takeIf(::isTrackPlayable) ?: return null
    val bounded = boundedQueueWindow(
        items = allItems,
        selectedIndex = selectedIndex,
        maxSize = rawWindowSize,
        pageSize = first.pageSize,
    )
    val windowStart = bounded.startIndex
    val windowEnd = windowStart + bounded.items.size
    var loadedOffset = 0
    val retainedPages = buildList {
        pages.forEach { page ->
            val pageStart = loadedOffset
            val pageEnd = pageStart + page.items.size
            loadedOffset = pageEnd
            if (pageEnd <= windowStart || pageStart >= windowEnd) return@forEach
            if (pageStart < windowStart || pageEnd > windowEnd) return null
            add(page)
        }
    }
    if (retainedPages.flatMap(Page<Track>::items) != bounded.items) return null
    val playableIds = bounded.items.filter(::isTrackPlayable).map { it.guid.value }
    if (playableIds.distinct().size != playableIds.size) return null

    val segments = retainedPages.map { page ->
        val sourceStartIndex = (page.page - 1) * page.pageSize
        QueuePageSegment(
            page = page.page,
            rawRowCount = page.items.size,
            playableItems = page.items.mapIndexedNotNull { index, track ->
                track.takeIf(::isTrackPlayable)?.let {
                    QueuePageItem(it.guid.value, sourceStartIndex + index)
                }
            },
            sort = page.sort,
            knownTotal = page.total,
            pageSize = page.pageSize,
            sourceStartIndex = sourceStartIndex,
        )
    }
    if (segments.flatMap(QueuePageSegment::mediaIds) != playableIds) return null
    if (selected.guid.value !in playableIds) return null
    return ExactTrackQueueWindow(items = bounded.items, segments = segments)
}

private fun isTrackPlayable(track: Track): Boolean =
    track.accessStatus == null || track.accessStatus == 0

@Composable
private fun PlaylistTile(
    title: String,
    subtitle: String,
    coverId: String?,
    accent: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    featureArtwork: HomeArtworkKind? = null,
    onClick: () -> Unit,
) {
    val cardShape = RoundedCornerShape(8.dp)
    Button(
        enabled = enabled,
        onClick = onClick,
        modifier = modifier.size(width = 193.dp, height = 142.dp),
        shape = ButtonDefaults.shape(
            shape = cardShape,
            focusedShape = cardShape,
            pressedShape = cardShape,
            disabledShape = cardShape,
            focusedDisabledShape = cardShape,
        ),
        scale = ButtonDefaults.scale(focusedScale = 1.025f),
        colors = ButtonDefaults.colors(
            containerColor = FnColors.Surface,
            contentColor = FnColors.Text,
            focusedContainerColor = FnColors.FocusFill,
            focusedContentColor = FnColors.Text,
        ),
        contentPadding = PaddingValues(0.dp),
    ) {
        Column(Modifier.fillMaxSize()) {
            PlaylistTileArtwork(
                title = title,
                coverId = coverId,
                accent = accent,
                modifier = Modifier.fillMaxWidth().height(108.dp),
                featureArtwork = featureArtwork,
            )
            Row(
                Modifier.fillMaxWidth().height(34.dp).padding(horizontal = 9.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    title,
                    fontSize = 13.sp,
                    lineHeight = 15.sp,
                    maxLines = if (subtitle.isBlank()) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (subtitle.isNotBlank()) {
                    Text(subtitle, color = FnColors.Muted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun PlaylistTileArtwork(
    title: String,
    coverId: String?,
    accent: Color,
    modifier: Modifier = Modifier,
    featureArtwork: HomeArtworkKind? = null,
) {
    val container = LocalAuthenticatedDependencies.current
    val shape = RectangleShape
    if (featureArtwork != null) {
        HomeFeatureArtwork(featureArtwork, modifier)
    } else if (coverId != null) {
        RemoteArtwork(
            container = container,
            coverId = coverId,
            variant = CoverVariant.Grid,
            modifier = modifier,
            shape = shape,
            contentScale = ContentScale.Crop,
            placeholderContent = {
                InitialArtworkPlaceholder(title, accent, Modifier.fillMaxSize(), shape)
            },
        )
    } else {
        InitialArtworkPlaceholder(title, accent, modifier, shape)
    }
}

private enum class HomeArtworkKind { Roam, Favorites, Collection, RecentPlayed, PlaylistGrid }

@Composable
private fun HomeFeatureArtwork(kind: HomeArtworkKind, modifier: Modifier) {
    Canvas(modifier) {
        val shortEdge = minOf(size.width, size.height)
        fun point(x: Float, y: Float) = androidx.compose.ui.geometry.Offset(size.width * x, size.height * y)
        fun drawVinyl(center: androidx.compose.ui.geometry.Offset, radius: Float, label: Color) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF38393D),
                        Color(0xFF0B0C0E),
                        Color(0xFF27282C),
                        Color(0xFF08090A),
                    ),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )
            listOf(0.58f, 0.72f, 0.86f).forEach { scale ->
                drawCircle(
                    Color.White.copy(alpha = 0.08f),
                    radius * scale,
                    center,
                    style = Stroke(shortEdge * 0.006f),
                )
            }
            drawCircle(label, radius * 0.24f, center)
            drawCircle(Color(0xFFF8F2E7), radius * 0.055f, center)
        }

        when (kind) {
            HomeArtworkKind.Roam -> {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(Color(0xFFEAE6DF), Color(0xFFC5CDCB)),
                        start = point(0.08f, 0f),
                        end = point(0.94f, 1f),
                    ),
                )
                drawVinyl(point(0.69f, 0.51f), shortEdge * 0.43f, FnColors.Warning)

                val sleeveEdge = size.height * 0.84f
                val sleeveTopLeft = point(0.12f, 0.08f)
                val sleeveSize = androidx.compose.ui.geometry.Size(sleeveEdge, sleeveEdge)
                val sleeveCorner = androidx.compose.ui.geometry.CornerRadius(shortEdge * 0.065f)
                drawRoundRect(
                    color = Color.Black.copy(alpha = 0.20f),
                    topLeft = sleeveTopLeft + androidx.compose.ui.geometry.Offset(shortEdge * 0.035f, shortEdge * 0.045f),
                    size = sleeveSize,
                    cornerRadius = sleeveCorner,
                )
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFFFF4938),
                            FnColors.Coral,
                            Color(0xFFEC477E),
                            Color(0xFF7569D8),
                        ),
                        start = sleeveTopLeft,
                        end = sleeveTopLeft + androidx.compose.ui.geometry.Offset(sleeveEdge, sleeveEdge),
                    ),
                    topLeft = sleeveTopLeft,
                    size = sleeveSize,
                    cornerRadius = sleeveCorner,
                )
                val orangeWave = Path().apply {
                    moveTo(sleeveTopLeft.x, sleeveTopLeft.y + sleeveEdge * 0.68f)
                    cubicTo(
                        sleeveTopLeft.x + sleeveEdge * 0.18f, sleeveTopLeft.y + sleeveEdge * 0.48f,
                        sleeveTopLeft.x + sleeveEdge * 0.32f, sleeveTopLeft.y + sleeveEdge * 0.56f,
                        sleeveTopLeft.x + sleeveEdge * 0.48f, sleeveTopLeft.y + sleeveEdge * 0.42f,
                    )
                    cubicTo(
                        sleeveTopLeft.x + sleeveEdge * 0.66f, sleeveTopLeft.y + sleeveEdge * 0.24f,
                        sleeveTopLeft.x + sleeveEdge * 0.78f, sleeveTopLeft.y + sleeveEdge * 0.24f,
                        sleeveTopLeft.x + sleeveEdge, sleeveTopLeft.y + sleeveEdge * 0.05f,
                    )
                    lineTo(sleeveTopLeft.x + sleeveEdge, sleeveTopLeft.y + sleeveEdge)
                    lineTo(sleeveTopLeft.x, sleeveTopLeft.y + sleeveEdge)
                    close()
                }
                drawPath(orangeWave, Color(0xFFFFA538).copy(alpha = 0.84f))
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(Color.White.copy(alpha = 0.18f), Color.Transparent),
                        start = sleeveTopLeft,
                        end = sleeveTopLeft + androidx.compose.ui.geometry.Offset(sleeveEdge * 0.72f, sleeveEdge),
                    ),
                    topLeft = sleeveTopLeft,
                    size = sleeveSize,
                    cornerRadius = sleeveCorner,
                )
            }

            HomeArtworkKind.Favorites -> {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFFFF304D),
                            Color(0xFFFF563F),
                            Color(0xFFFF9D37),
                            Color(0xFFFFD45A),
                        ),
                        start = point(0.08f, 0.06f),
                        end = point(0.94f, 0.92f),
                    ),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFD91442).copy(alpha = 0.72f), Color.Transparent),
                        center = point(0.20f, 0.20f),
                        radius = shortEdge * 0.78f,
                    ),
                    radius = shortEdge * 0.78f,
                    center = point(0.20f, 0.20f),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFFFDA70).copy(alpha = 0.65f), Color.Transparent),
                        center = point(0.89f, 0.89f),
                        radius = shortEdge * 0.62f,
                    ),
                    radius = shortEdge * 0.62f,
                    center = point(0.89f, 0.89f),
                )
                val heartSize = androidx.compose.ui.geometry.Size(shortEdge * 0.56f, shortEdge * 0.56f)
                val heartOrigin = androidx.compose.ui.geometry.Offset(
                    (size.width - heartSize.width) / 2f,
                    (size.height - heartSize.height) / 2f - shortEdge * 0.015f,
                )
                withTransform({ translate(heartOrigin.x + shortEdge * 0.035f, heartOrigin.y + shortEdge * 0.055f) }) {
                    drawPath(heartPath(heartSize), Color(0xFF9E1731).copy(alpha = 0.18f))
                }
                withTransform({ translate(heartOrigin.x, heartOrigin.y) }) {
                    drawPath(heartPath(heartSize), Color(0xFFFFDDD8).copy(alpha = 0.78f))
                }
            }

            HomeArtworkKind.Collection,
            HomeArtworkKind.RecentPlayed,
            -> {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(Color(0xFF124A3A), Color(0xFF267A60), FnColors.Teal),
                        start = point(0f, 0.10f),
                        end = point(1f, 0.90f),
                    ),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFB4ECD7).copy(alpha = 0.30f), Color.Transparent),
                        center = point(0.88f, 0.12f),
                        radius = shortEdge * 0.72f,
                    ),
                    radius = shortEdge * 0.72f,
                    center = point(0.88f, 0.12f),
                )
                val discCenter = point(0.70f, 0.50f)
                drawCircle(Color.Black.copy(alpha = 0.18f), shortEdge * 0.36f, discCenter + point(0.015f, 0.035f))
                drawVinyl(discCenter, shortEdge * 0.35f, FnColors.Coral)

                val coverEdge = size.height * 0.70f
                val corner = androidx.compose.ui.geometry.CornerRadius(shortEdge * 0.045f)
                drawRoundRect(
                    color = Color.Black.copy(alpha = 0.18f),
                    topLeft = point(0.16f, 0.20f),
                    size = androidx.compose.ui.geometry.Size(coverEdge, coverEdge),
                    cornerRadius = corner,
                )
                drawRoundRect(
                    color = Color(0xFFE7C95D),
                    topLeft = point(0.12f, 0.13f),
                    size = androidx.compose.ui.geometry.Size(coverEdge, coverEdge),
                    cornerRadius = corner,
                )
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(Color(0xFFF4EFE5), Color(0xFFD5E0DB)),
                        start = point(0.19f, 0.17f),
                        end = point(0.53f, 0.84f),
                    ),
                    topLeft = point(0.19f, 0.17f),
                    size = androidx.compose.ui.geometry.Size(coverEdge, coverEdge),
                    cornerRadius = corner,
                )
                drawRoundRect(
                    color = FnColors.Coral,
                    topLeft = point(0.24f, 0.24f),
                    size = androidx.compose.ui.geometry.Size(coverEdge * 0.23f, coverEdge * 0.62f),
                    cornerRadius = corner,
                )
                drawRoundRect(
                    color = Color(0xFF202528),
                    topLeft = point(0.35f, 0.24f),
                    size = androidx.compose.ui.geometry.Size(coverEdge * 0.14f, coverEdge * 0.62f),
                    cornerRadius = corner,
                )
                drawRoundRect(
                    color = FnColors.Teal,
                    topLeft = point(0.43f, 0.24f),
                    size = androidx.compose.ui.geometry.Size(coverEdge * 0.09f, coverEdge * 0.62f),
                    cornerRadius = corner,
                )
            }

            HomeArtworkKind.PlaylistGrid -> {
                drawRect(Color(0xFF171C1F))
                val borderInset = shortEdge * 0.012f
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.13f),
                    topLeft = androidx.compose.ui.geometry.Offset(borderInset, borderInset),
                    size = androidx.compose.ui.geometry.Size(
                        size.width - borderInset * 2f,
                        size.height - borderInset * 2f,
                    ),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(shortEdge * 0.07f),
                    style = Stroke(
                        width = 1.dp.toPx(),
                        pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(
                            floatArrayOf(4.dp.toPx(), 4.dp.toPx()),
                        ),
                    ),
                )
                val cellSize = shortEdge * 0.15f
                val gap = shortEdge * 0.055f
                val gridWidth = cellSize * 2f + gap
                val gridHeight = cellSize * 2f + gap
                val gridOrigin = androidx.compose.ui.geometry.Offset(
                    (size.width - gridWidth) / 2f,
                    (size.height - gridHeight) / 2f,
                )
                repeat(2) { row ->
                    repeat(2) { column ->
                        drawRoundRect(
                            color = Color(0xFF858B8E),
                            topLeft = androidx.compose.ui.geometry.Offset(
                                gridOrigin.x + column * (cellSize + gap),
                                gridOrigin.y + row * (cellSize + gap),
                            ),
                            size = androidx.compose.ui.geometry.Size(cellSize, cellSize),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(shortEdge * 0.035f),
                            style = Stroke(width = 2.dp.toPx()),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtistLockup(
    title: String,
    subtitle: String,
    coverId: String?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val container = LocalAuthenticatedDependencies.current
    val shape = RoundedCornerShape(8.dp)
    Button(
        enabled = enabled,
        onClick = onClick,
        modifier = modifier
            .size(width = 170.dp, height = 95.dp)
            .onFocusChanged { state ->
                if (state.isFocused && coverId != null) {
                    container.artworkBitmapCache.prefetch(coverId, CoverVariant.Grid)
                }
            },
        shape = ButtonDefaults.shape(shape, shape, shape, shape, shape),
        scale = ButtonDefaults.scale(focusedScale = 1.025f),
        colors = lockupButtonColors(),
        border = lockupButtonBorder(shape),
        contentPadding = PaddingValues(7.dp),
    ) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            if (coverId != null) {
                RemoteArtwork(
                    container = container,
                    coverId = coverId,
                    variant = CoverVariant.Compact,
                    modifier = Modifier.size(61.dp),
                    shape = CircleShape,
                    contentScale = ContentScale.Crop,
                    placeholderContent = { ArtistAvatarPlaceholder(title, Modifier.size(61.dp)) },
                )
            } else {
                ArtistAvatarPlaceholder(title, Modifier.size(61.dp))
            }
            Spacer(Modifier.width(10.dp))
            LockupLabels(title, subtitle, Modifier.weight(1f))
        }
    }
}

@Composable
private fun ArtistAvatarPlaceholder(
    title: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 23.sp,
) {
    Box(
        modifier.background(Color(0xFF2D4A46), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            title.trim().take(1).ifBlank { "音" }.uppercase(),
            color = FnColors.Teal,
            fontSize = fontSize,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun AlbumLockup(
    title: String,
    subtitle: String,
    coverId: String?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val container = LocalAuthenticatedDependencies.current
    val shape = RoundedCornerShape(8.dp)
    val artworkShape = RoundedCornerShape(4.dp)
    Button(
        enabled = enabled,
        onClick = onClick,
        modifier = modifier
            .size(width = 165.dp, height = 95.dp)
            .onFocusChanged { state ->
                if (state.isFocused && coverId != null) {
                    container.artworkBitmapCache.prefetch(coverId, CoverVariant.Grid)
                }
            },
        shape = ButtonDefaults.shape(shape, shape, shape, shape, shape),
        scale = ButtonDefaults.scale(focusedScale = 1.025f),
        colors = lockupButtonColors(),
        border = lockupButtonBorder(shape),
        contentPadding = PaddingValues(7.dp),
    ) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            if (coverId != null) {
                RemoteArtwork(
                    container = container,
                    coverId = coverId,
                    variant = CoverVariant.Compact,
                    modifier = Modifier.size(73.dp),
                    shape = artworkShape,
                    contentScale = ContentScale.Crop,
                    placeholderContent = {
                        InitialArtworkPlaceholder(title, FnColors.Coral, Modifier.fillMaxSize(), artworkShape)
                    },
                )
            } else {
                InitialArtworkPlaceholder(title, FnColors.Coral, Modifier.size(73.dp), artworkShape)
            }
            Spacer(Modifier.width(9.dp))
            LockupLabels(title, subtitle, Modifier.weight(1f))
        }
    }
}

@Composable
private fun LockupLabels(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.Center) {
        Text(title, fontSize = 12.sp, lineHeight = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (subtitle.isNotBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(subtitle, color = FnColors.Muted, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun lockupButtonColors() = ButtonDefaults.colors(
    containerColor = Color.Transparent,
    contentColor = FnColors.Text,
    focusedContainerColor = FnColors.Selected,
    focusedContentColor = FnColors.Text,
    pressedContainerColor = FnColors.Selected,
    pressedContentColor = FnColors.Text,
    disabledContainerColor = Color.Transparent,
)

@Composable
private fun lockupButtonBorder(shape: Shape) = ButtonDefaults.border(
    border = Border(BorderStroke(1.5.dp, Color.Transparent), shape = shape),
    focusedBorder = Border(BorderStroke(1.5.dp, FnColors.Coral), shape = shape),
    pressedBorder = Border(BorderStroke(1.5.dp, FnColors.Coral), shape = shape),
)

@Composable
private fun CatalogPager(
    currentPage: Int,
    totalPages: Int,
    canPrevious: Boolean,
    canNext: Boolean,
    previousFocus: FocusRequester,
    nextFocus: FocusRequester,
    upFocus: FocusRequester,
    onPagerFocused: (CatalogPagerTarget?) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(48.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CatalogPageArrowButton(
            direction = CatalogPagerTarget.Previous,
            enabled = canPrevious,
            modifier = Modifier
                .focusProperties {
                    left = FocusRequester.Cancel
                    right = if (canNext) nextFocus else FocusRequester.Cancel
                    up = upFocus
                }
                .focusRequester(previousFocus)
                .onFocusChanged { if (it.isFocused) onPagerFocused(CatalogPagerTarget.Previous) },
            onClick = onPrevious,
        )
        Row(
            modifier = Modifier.width(82.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(currentPage.toString(), color = FnColors.Muted, fontSize = 13.sp)
            Spacer(Modifier.width(6.dp))
            Text("/", color = FnColors.Muted, fontSize = 13.sp)
            Spacer(Modifier.width(6.dp))
            Text(totalPages.toString(), color = FnColors.Muted, fontSize = 13.sp)
        }
        CatalogPageArrowButton(
            direction = CatalogPagerTarget.Next,
            enabled = canNext,
            modifier = Modifier
                .focusProperties {
                    left = if (canPrevious) previousFocus else FocusRequester.Cancel
                    right = FocusRequester.Cancel
                    up = upFocus
                }
                .focusRequester(nextFocus)
                .onFocusChanged { if (it.isFocused) onPagerFocused(CatalogPagerTarget.Next) },
            onClick = onNext,
        )
    }
}

@Composable
private fun CatalogPageArrowButton(
    direction: CatalogPagerTarget,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = CircleShape
    Button(
        enabled = enabled,
        onClick = onClick,
        modifier = modifier
            .size(42.dp)
            .semantics {
                contentDescription = if (direction == CatalogPagerTarget.Previous) "上一页" else "下一页"
            },
        shape = ButtonDefaults.shape(shape, shape, shape, shape, shape),
        scale = ButtonDefaults.scale(focusedScale = 1.05f),
        colors = ButtonDefaults.colors(
            containerColor = FnColors.Surface,
            contentColor = FnColors.Muted,
            focusedContainerColor = FnColors.Coral.copy(alpha = 0.09f),
            focusedContentColor = FnColors.Coral,
            pressedContainerColor = FnColors.Coral.copy(alpha = 0.14f),
            pressedContentColor = FnColors.Coral,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = FnColors.Muted.copy(alpha = 0.5f),
        ),
        border = ButtonDefaults.border(
            border = Border(BorderStroke(1.5.dp, Color.Transparent), shape = shape),
            focusedBorder = Border(BorderStroke(1.5.dp, FnColors.Coral), shape = shape),
            pressedBorder = Border(BorderStroke(1.5.dp, FnColors.Coral), shape = shape),
        ),
        contentPadding = PaddingValues(0.dp),
    ) {
        val contentColor = LocalContentColor.current
        Canvas(Modifier.size(15.dp)) {
            val left = if (direction == CatalogPagerTarget.Previous) size.width * 0.66f else size.width * 0.34f
            val right = if (direction == CatalogPagerTarget.Previous) size.width * 0.34f else size.width * 0.66f
            drawLine(
                color = contentColor,
                start = androidx.compose.ui.geometry.Offset(left, size.height * 0.18f),
                end = androidx.compose.ui.geometry.Offset(right, size.height * 0.50f),
                strokeWidth = 1.8.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawLine(
                color = contentColor,
                start = androidx.compose.ui.geometry.Offset(right, size.height * 0.50f),
                end = androidx.compose.ui.geometry.Offset(left, size.height * 0.82f),
                strokeWidth = 1.8.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun CatalogRetryButton(
    loading: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    Button(
        enabled = !loading,
        onClick = onClick,
        modifier = modifier.size(width = 170.dp, height = 95.dp),
        shape = ButtonDefaults.shape(shape, shape, shape, shape, shape),
        scale = ButtonDefaults.scale(focusedScale = 1.025f),
        colors = lockupButtonColors(),
        border = lockupButtonBorder(shape),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
            Text(if (loading) "正在加载" else "重试", fontSize = 12.sp)
            Text("重新加载列表", color = FnColors.Muted, fontSize = 9.sp)
        }
    }
}

@Composable
private fun RemoteArtwork(
    container: AuthenticatedAppDependencies,
    coverId: String,
    variant: CoverVariant,
    modifier: Modifier = Modifier,
    fallbackVariant: CoverVariant? = null,
    shape: Shape = RoundedCornerShape(8.dp),
    contentScale: ContentScale = ContentScale.Fit,
    placeholderContent: (@Composable () -> Unit)? = null,
) {
    val bitmap = rememberRemoteArtworkBitmap(container, coverId, variant, fallbackVariant)
    if (bitmap != null) {
        Image(bitmap.asImageBitmap(), null, modifier.clip(shape), contentScale = contentScale)
    } else {
        Box(modifier.background(FnColors.Surface, shape), contentAlignment = Alignment.Center) {
            if (placeholderContent != null) {
                placeholderContent()
            } else {
                InitialArtworkPlaceholder(
                    text = "",
                    accent = FnColors.Teal,
                    modifier = Modifier.fillMaxSize(),
                    shape = shape,
                )
            }
        }
    }
}

@Composable
private fun rememberRemoteArtworkBitmap(
    container: AuthenticatedAppDependencies,
    coverId: String?,
    variant: CoverVariant,
    fallbackVariant: CoverVariant? = null,
): Bitmap? {
    val initialBitmap = remember(container, coverId, variant, fallbackVariant) {
        coverId?.let { id ->
            container.artworkBitmapCache.peek(id, variant)
                ?: fallbackVariant?.let { container.artworkBitmapCache.peek(id, it) }
        }
    }
    val bitmap by produceState(initialBitmap, container, coverId, variant, fallbackVariant) {
        value = coverId?.let { id ->
            container.artworkBitmapCache.getProgressively(
                coverId = id,
                variant = variant,
                fallbackVariant = fallbackVariant,
                onIntermediate = { value = it },
            )
        }
    }
    return if (coverId == null) null else bitmap
}

@Composable
private fun InlineError(error: AppError) {
    Text(appErrorMessage(error), color = FnColors.Coral, fontSize = 18.sp, modifier = Modifier.padding(top = 12.dp))
}

internal fun appErrorMessage(error: AppError): String = when (error) {
    AppError.NetworkUnavailable -> "NAS 暂时不可用"
    AppError.HttpsRequired -> "NAS 要求 HTTPS 连接"
    is AppError.CertificateUntrusted -> "NAS 证书不受信任"
    AppError.HttpRedirect -> "NAS 返回了异常跳转"
    AppError.Empty -> "暂无内容"
    AppError.UnavailableTrack -> "歌曲不可访问"
    AppError.TranscodeUnavailable -> "转码暂不可用，请稍后重试"
    AppError.CollectionChanged -> "列表已更新，请返回后重新载入"
    else -> "加载失败，请重试"
}

internal fun formatDuration(ms: Long): String {
    val totalSeconds = (ms / 1_000).coerceAtLeast(0)
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
