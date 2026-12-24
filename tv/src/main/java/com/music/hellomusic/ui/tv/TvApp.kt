package com.music.hellomusic.ui.tv

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.media3.session.MediaController
import com.music.hellomusic.R
import com.music.hellomusic.data.YtMusicRepository
import com.music.hellomusic.data.model.BrowseType
import com.music.hellomusic.data.model.SearchFilter
import com.music.hellomusic.data.model.SearchResult
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.data.settings.TvSettings
import com.music.hellomusic.playback.PlayerState
import com.music.hellomusic.playback.playSongs
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import com.music.hellomusic.ui.MainViewModel
import com.music.hellomusic.ui.theme.HelloMusicTheme
import com.music.hellomusic.ui.tv.components.LocalTvChrome
import com.music.hellomusic.ui.tv.components.TvChrome
import com.music.hellomusic.ui.tv.components.TvNavigationBar
import com.music.hellomusic.ui.tv.components.rememberDominantCardColor
import com.music.hellomusic.ui.tv.dialogs.TvAccountDialog
import com.music.hellomusic.ui.tv.dialogs.TvProfileMenu
import com.music.hellomusic.ui.tv.dialogs.TvSongMenu
import com.music.hellomusic.ui.tv.dialogs.TvUpdateDialog
import com.music.hellomusic.ui.tv.focus.ProvideTvFocusEngine
import com.music.hellomusic.ui.tv.focus.TvFocusEngine
import com.music.hellomusic.ui.tv.focus.tvFocusInput
import com.music.hellomusic.ui.tv.mix.TvMix
import com.music.hellomusic.ui.tv.player.TvNowPlayingScreen
import com.music.hellomusic.ui.tv.screens.TvBrowseScreen
import com.music.hellomusic.ui.tv.screens.TvDetailScreen
import com.music.hellomusic.ui.tv.screens.TvLibraryScreen
import com.music.hellomusic.ui.tv.screens.TvListenNowScreen
import com.music.hellomusic.ui.tv.screens.TvMixScreen
import com.music.hellomusic.ui.tv.screens.TvRadioScreen
import com.music.hellomusic.ui.tv.screens.TvSearchScreen
import com.music.hellomusic.ui.tv.screens.TvSettingsScreen
import com.music.hellomusic.ui.tv.screens.TvVideosScreen
import com.music.hellomusic.ui.tv.theme.TvThemeColors
import kotlinx.coroutines.delay

/** The places the app can be. [isPage] is false for the player, which opens over the pages. */
enum class TvDestination(val label: String, val isPage: Boolean = true) {
    NOW_PLAYING("Now Playing", isPage = false),
    LISTEN_NOW("Listen Now"),
    BROWSE("Browse"),
    VIDEOS("Videos"),
    RADIO("Radio"),
    LIBRARY("Library"),
    SEARCH("Search"),

    /** Reached from the profile menu, not the navigation bar. */
    SETTINGS("Settings"),
    ;

    companion object {
        /** The navigation bar, in order (Search on the left of Listen Now). */
        val tabs: List<TvDestination> = listOf(
            SEARCH,
            LISTEN_NOW,
            BROWSE,
            VIDEOS,
            RADIO,
            LIBRARY,
            NOW_PLAYING,
        )
    }
}

/** A pushed album, playlist or artist page, or one of the TV's own mixes. */
data class TvDetailRoute(
    val browseId: String,
    val title: String,
    val subtitle: String,
    val thumbnailUrl: String?,
    val type: BrowseType,
    val mix: TvMix? = null,
)

typealias TvOpenDetail = (browseId: String, title: String, subtitle: String, thumbnailUrl: String?, type: BrowseType) -> Unit

@Composable
fun TvApp(
    viewModel: MainViewModel,
    mediaController: MediaController?,
    playerState: PlayerState,
    modifier: Modifier = Modifier,
    catalog: TvCatalog = rememberTvCatalog(),
) {
    val setupVersionCompleted by TvSettings.tvSetupVersionCompleted.collectAsState()
    val savedLanguages by AppSettings.musicLanguages.collectAsState()
    var isRunningSetup by remember(setupVersionCompleted) {
        mutableStateOf(setupVersionCompleted < 2 || savedLanguages.isEmpty())
    }
    val appScope = androidx.compose.runtime.rememberCoroutineScope()
    var isNowPlayingOpen by remember { mutableStateOf(false) }
    // The video the player was opened for, until it has started showing it.
    var openedForVideo by remember { mutableStateOf<String?>(null) }
    val googleAccounts by viewModel.googleAccounts.collectAsState()
    val activeAccountId by viewModel.activeAccountId.collectAsState()
    val activeProfileId by viewModel.activeProfileId.collectAsState()

    val initialProfileLocked = remember {
        val profId = viewModel.activeProfileId.value
            ?: viewModel.googleAccounts.value.firstOrNull { it.accountId == viewModel.activeAccountId.value }
                ?.let { acc ->
                    if (acc.profiles.isNotEmpty()) {
                        acc.profiles.firstOrNull { !it.isBrandAccount }?.profileId
                            ?: acc.profiles.firstOrNull()?.profileId
                    } else {
                        "default:${acc.accountId}"
                    }
                }
            ?: viewModel.googleAccounts.value.firstOrNull()?.let { acc ->
                if (acc.profiles.isNotEmpty()) {
                    acc.profiles.firstOrNull { !it.isBrandAccount }?.profileId
                        ?: acc.profiles.firstOrNull()?.profileId
                } else {
                    "default:${acc.accountId}"
                }
            }
        profId != null && TvSettings.isProfileLocked(profId)
    }

    var sessionAuthenticated by remember { mutableStateOf(!initialProfileLocked) }
    var showAccountDialog by remember { mutableStateOf(initialProfileLocked) }

    val currentActiveProfileId = remember(googleAccounts, activeAccountId, activeProfileId) {
        if (activeProfileId != null) {
            activeProfileId
        } else {
            val account = googleAccounts.firstOrNull { it.accountId == activeAccountId }
                ?: googleAccounts.firstOrNull()
            if (account != null) {
                if (account.profiles.isNotEmpty()) {
                    account.profiles.firstOrNull { !it.isBrandAccount }?.profileId
                        ?: account.profiles.firstOrNull()?.profileId
                } else {
                    "default:${account.accountId}"
                }
            } else {
                null
            }
        }
    }
    val isCurrentProfileLocked = currentActiveProfileId != null && TvSettings.isProfileLocked(currentActiveProfileId)

    LaunchedEffect(isCurrentProfileLocked) {
        if (isCurrentProfileLocked && !sessionAuthenticated) {
            showAccountDialog = true
        }
    }

    // Offered once per launch, and not over first-time setup. Settings'
    // "Software Update" row reopens it after it is dismissed.
    val update by viewModel.updateAvailable.collectAsState()
    var updateDismissed by remember { mutableStateOf(false) }

    val spatialAudio by TvSettings.spatialAudioEnabled.collectAsState()
    LaunchedEffect(spatialAudio) {
        com.music.hellomusic.ui.tv.audio.TvSpatialAudioEngine.setEnabled(spatialAudio)
    }

    val signedIn by viewModel.signedIn.collectAsState()
    LaunchedEffect(signedIn) {
        if (!signedIn) {
            TvSettings.wipeAllPins()
        }
    }

    val focusEngine = remember { TvFocusEngine() }
    ProvideTvFocusEngine(focusEngine) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .tvFocusInput(focusEngine)
            .escapeIsBack()
            .tvCanvas(playerState.song?.thumbnailUrl),
    ) {
        AnimatedContent(
            targetState = isRunningSetup,
            transitionSpec = { fadeIn(tween(220)).togetherWith(fadeOut(tween(160))) },
            label = "tvAppView",
            modifier = Modifier.fillMaxSize(),
        ) { setup ->
            if (setup) {
                com.music.hellomusic.ui.tv.onboarding.TvSetupScreen(
                    viewModel = viewModel,
                    onComplete = {
                        isRunningSetup = false
                        val chosen = AppSettings.musicLanguages.value
                        if (chosen.isNotEmpty()) {
                            viewModel.refresh(MainViewModel.Feed.HOME)
                            catalog.showVideos(force = true)
                            if (playerState.song == null) {
                                appScope.launch {
                                    val fetched = coroutineScope {
                                        chosen.take(3).map { lang ->
                                            async {
                                                YtMusicRepository.search("$lang hit songs", SearchFilter.SONGS)
                                                    .getOrDefault(emptyList())
                                                    .mapNotNull { res ->
                                                        when (res) {
                                                            is SearchResult.TopTrack -> res.song
                                                            is SearchResult.Track -> res.song
                                                            is SearchResult.Browse -> null
                                                        }
                                                    }
                                            }
                                        }.awaitAll()
                                    }
                                    val tracks = fetched.flatten().distinctBy { it.videoId }.take(25)
                                    if (tracks.isNotEmpty()) {
                                        mediaController?.playSongs(tracks, 0)
                                    }
                                }
                            }
                        }
                    },
                )
            } else {
                Box(modifier = Modifier.fillMaxSize()) {
                    // A page the player asked for, opened once it has closed.
                    var openAfterPlayer by remember { mutableStateOf<TvDetailRoute?>(null) }
                    // The pages stay alive under the player, so closing it comes
                    // back to the same tab, scroll position and focused card.
                    TvMainShell(
                        viewModel = viewModel,
                        catalog = catalog,
                        mediaController = mediaController,
                        playerState = playerState,
                        covered = isNowPlayingOpen,
                        requested = openAfterPlayer,
                        onRequestTaken = { openAfterPlayer = null },
                        onOpenNowPlaying = { video ->
                            openedForVideo = video
                            isNowPlayingOpen = true
                        },
                        onOpenAccount = {
                            sessionAuthenticated = false
                            showAccountDialog = true
                        },
                        onRunSetupAgain = { isRunningSetup = true },
                    )
                    AnimatedVisibility(
                        visible = isNowPlayingOpen,
                        enter = scaleIn(initialScale = 0.94f, animationSpec = tween(260)) + fadeIn(tween(220)),
                        exit = fadeOut(tween(180)) + scaleOut(targetScale = 0.97f, animationSpec = tween(180)),
                    ) {
                        // The player places its own focus (scrubber or stage).
                        Box(modifier = Modifier.fillMaxSize().focusGroup()) {
                            // Always over dark artwork, whatever the pages' look.
                            HelloMusicTheme(darkTheme = true) {
                                TvNowPlayingScreen(
                                    viewModel = viewModel,
                                    mediaController = mediaController,
                                    playerState = playerState,
                                    startWithVideo = openedForVideo != null && openedForVideo == playerState.song?.videoId,
                                    onVideoStarted = { openedForVideo = null },
                                    onBack = {
                                        openedForVideo = null
                                        isNowPlayingOpen = false
                                    },
                                    onOpenDetail = { id, title, subtitle, thumb ->
                                        openAfterPlayer = TvDetailRoute(
                                            id, title, subtitle, thumb,
                                            com.music.hellomusic.ui.tv.screens.browseTypeOf(id),
                                        )
                                        isNowPlayingOpen = false
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showAccountDialog && !isRunningSetup) {
            TvAccountDialog(
                viewModel = viewModel,
                onDismiss = {
                    sessionAuthenticated = true
                    showAccountDialog = false
                },
                allowPhoneSignIn = false,
            )
        }

        val pendingUpdate = update
        if (pendingUpdate != null && !updateDismissed && !isRunningSetup && !showAccountDialog) {
            TvUpdateDialog(update = pendingUpdate, onDismiss = { updateDismissed = true })
        }
    }
    }
}

/**
 * The screen-filling background. Daylight is ice blue falling to warm grey, with
 * broad washes of pearl, lavender and silver that have no edge to find; the dark
 * looks are a soft top-to-bottom gradient, lit by the playing song's colour.
 * Drawn behind everything in one pass; the tint animates in the draw phase.
 */
@Composable
private fun Modifier.tvCanvas(artworkUrl: String?): Modifier {
    val palette = TvThemeColors.current
    val top = palette.canvasTop
    val bottom = palette.canvasBottom
    if (!palette.isDark) return drawWithCache {
        val base = Brush.verticalGradient(listOf(top, bottom))
        val washes = listOf(
            wash(Color(0xFFF7FAFF), 0.80f, 0.16f, 0.02f, 0.62f),
            wash(Color(0xFFDCD8F2), 0.70f, 0.96f, 0.30f, 0.60f),
            wash(Color(0xFFBFD3F0), 0.60f, 0.02f, 0.72f, 0.55f),
            wash(Color(0xFFE9E5E4), 0.75f, 0.58f, 1.06f, 0.60f),
        )
        onDrawBehind {
            drawRect(base)
            washes.forEach { drawRect(it) }
        }
    }
    val tintSource = rememberDominantCardColor(
        artworkUrl = if (palette.tintsCanvas) artworkUrl else null,
        defaultColor = top,
    )
    val tint = animateColorAsState(tintSource, tween(900), label = "canvasTint")
    return drawBehind {
        drawRect(Brush.verticalGradient(listOf(top, bottom)))
        if (palette.tintsCanvas) {
            drawRect(
                Brush.radialGradient(
                    colors = listOf(tint.value.copy(alpha = 0.55f), Color.Transparent),
                    center = Offset(size.width * 0.5f, -size.height * 0.15f),
                    radius = size.width * 0.75f,
                ),
            )
        }
    }
}

/** One wash of light, placed and sized in fractions of the canvas; it eases out so it has no rim. */
private fun androidx.compose.ui.draw.CacheDrawScope.wash(color: Color, strength: Float, x: Float, y: Float, radius: Float): Brush =
    Brush.radialGradient(
        0f to color.copy(alpha = strength),
        0.25f to color.copy(alpha = strength * 0.82f),
        0.5f to color.copy(alpha = strength * 0.43f),
        0.75f to color.copy(alpha = strength * 0.12f),
        1f to color.copy(alpha = 0f),
        center = Offset(size.width * x, size.height * y),
        radius = size.width * radius,
    )

@Composable
private fun TvMainShell(
    viewModel: MainViewModel,
    catalog: TvCatalog,
    mediaController: MediaController?,
    playerState: PlayerState,
    covered: Boolean,
    requested: TvDetailRoute?,
    onRequestTaken: () -> Unit,
    onOpenNowPlaying: (video: String?) -> Unit,
    onOpenAccount: () -> Unit,
    onRunSetupAgain: () -> Unit,
) {
    val chrome = remember { TvChrome() }
    // What had focus when the player opened over this shell; it gets it back on close.
    var focusBeforePlayer by remember { mutableStateOf<FocusRequester?>(null) }
    val openNowPlaying: (String?) -> Unit = { video ->
        if (!covered) focusBeforePlayer = chrome.lastFocused
        onOpenNowPlaying(video)
    }
    val stateHolder = rememberSaveableStateHolder()
    var destination by remember { mutableStateOf(TvDestination.LISTEN_NOW) }
    val detailStack = remember { mutableStateListOf<TvDetailRoute>() }
    val tabFocus = remember { FocusRequester() }
    var barHasFocus by remember { mutableStateOf(false) }
    // The card each pushed page was opened from, so Back can hand focus back to it.
    val returnFocus = remember { mutableListOf<FocusRequester?>() }

    val signedIn by viewModel.signedIn.collectAsState()
    val activeProfileId by viewModel.activeProfileId.collectAsState()
    LaunchedEffect(signedIn, activeProfileId) {
        if (!signedIn) {
            if (detailStack.isNotEmpty()) {
                detailStack.clear()
                returnFocus.clear()
                viewModel.clearDetail()
            }
            chrome.contentScrolled = false
            destination = TvDestination.LISTEN_NOW
        } else if (detailStack.isNotEmpty()) {
            detailStack.clear()
            returnFocus.clear()
            viewModel.clearDetail()
        }
    }

    val select: (TvDestination) -> Unit = { next ->
        if (detailStack.isNotEmpty()) {
            detailStack.clear()
            returnFocus.clear()
            viewModel.clearDetail()
        }
        if (next != destination) {
            chrome.contentScrolled = false
            destination = next
        }
    }
    val push: (TvDetailRoute) -> Unit = { route ->
        // The page already on top is where a repeated press was going anyway.
        if (detailStack.lastOrNull()?.browseId != route.browseId) {
            returnFocus.add(chrome.lastFocused)
            detailStack.add(route)
        }
    }
    val openDetail: TvOpenDetail = { browseId, title, subtitle, thumb, type ->
        push(TvDetailRoute(browseId, title, subtitle, thumb, type))
    }
    var menuSong by remember { mutableStateOf<Song?>(null) }
    var profileOpen by remember { mutableStateOf(false) }
    // Settings has no tab to press Down from, so opening it moves focus into it.
    var enterSettings by remember { mutableStateOf(0) }
    val actions = rememberTvActions(
        controller = mediaController,
        openDetail = openDetail,
        openMix = { mix -> push(TvDetailRoute("mix:${mix.kind.name}", mix.title, "", null, BrowseType.PLAYLIST, mix)) },
        openNowPlaying = openNowPlaying,
        songMenu = { menuSong = it },
    )
    val activeDetail = detailStack.lastOrNull()
    val contentFocus = remember { FocusRequester() }
    val detailFocus = remember { FocusRequester() }
    var pendingReturn by remember { mutableStateOf<FocusRequester?>(null) }
    val popDetail: () -> Unit = {
        val left = detailStack.removeAt(detailStack.lastIndex)
        pendingReturn = returnFocus.removeLastOrNull()
        chrome.epoch++
        if (left.mix == null) viewModel.closeDetail()
    }
    // Leaving a pushed page: put focus back on the card that opened it.
    var depth by remember { mutableStateOf(0) }
    LaunchedEffect(detailStack.size) {
        val popped = detailStack.size < depth
        depth = detailStack.size
        if (!popped) return@LaunchedEffect
        delay(16)
        val back = pendingReturn
        pendingReturn = null
        if (back == null || !runCatching { back.requestFocus() }.getOrDefault(false)) {
            runCatching { (if (detailStack.isEmpty()) contentFocus else detailFocus).requestFocus() }
        }
    }

    // Back goes up to the navigation bar; from there, to Listen Now; from there it
    // leaves the app. Pushed pages have their own handler, above this one.
    BackHandler(enabled = !covered && (!barHasFocus || destination != TvDestination.LISTEN_NOW)) {
        when {
            !barHasFocus -> {
                chrome.scrollToTopRequests++
                runCatching { tabFocus.requestFocus() }
            }
            else -> select(TvDestination.LISTEN_NOW)
        }
    }

    LaunchedEffect(enterSettings) {
        if (enterSettings == 0) return@LaunchedEffect
        delay(80)
        runCatching { contentFocus.requestFocus() }
    }

    LaunchedEffect(Unit) {
        delay(60)
        runCatching { tabFocus.requestFocus() }
    }
    // The tab bar only ever sits over a page at its top: taking focus sends the
    // page home, rather than leaving the bar floating over scrolled content.
    LaunchedEffect(barHasFocus) {
        if (barHasFocus) chrome.scrollToTopRequests++
    }
    var wasCovered by remember { mutableStateOf(false) }
    LaunchedEffect(covered) {
        if (covered) {
            wasCovered = true
        } else if (wasCovered) {
            wasCovered = false
            delay(40)
            val back = focusBeforePlayer
            focusBeforePlayer = null
            val route = requested
            if (route != null) {
                // Closed to go to an album or artist: the new page takes focus itself,
                // and Back from it returns to where the player was opened.
                onRequestTaken()
                if (detailStack.lastOrNull()?.browseId != route.browseId) {
                    returnFocus.add(back)
                    detailStack.add(route)
                }
            } else if (back == null || !runCatching { back.requestFocus() }.getOrDefault(false)) {
                runCatching { tabFocus.requestFocus() }
            }
        }
    }

    // The bar floats over pushed pages too, stepping aside as they scroll.
    val barVisible = !chrome.contentScrolled || barHasFocus
    val barProgress by animateFloatAsState(if (barVisible) 1f else 0f, tween(260), label = "barProgress")

    CompositionLocalProvider(LocalTvChrome provides chrome, LocalTvActions provides actions) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = if (covered) 0f else 1f }
                .focusProperties { onEnter = { if (covered) cancelFocusChange() } }
                .focusGroup(),
        ) {
            // The tab's page stays composed under a pushed page — not drawn, and
            // fenced off from focus — so Back lands on the card that pushed it.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = if (activeDetail == null) 1f else 0f }
                    .focusProperties { onEnter = { if (detailStack.isNotEmpty()) cancelFocusChange() } }
                    .focusGroup(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        // Down from the tab bar enters the page at its top, never at
                        // a row remembered from further down.
                        .focusRequester(contentFocus)
                        .upToBar(tabFocus)
                        .focusGroup(),
                ) {
                    stateHolder.SaveableStateProvider(destination.name) {
                        when (destination) {
                            TvDestination.LISTEN_NOW -> TvListenNowScreen(viewModel)
                            TvDestination.BROWSE -> TvBrowseScreen(viewModel, catalog)
                            TvDestination.VIDEOS -> TvVideosScreen(viewModel, catalog)
                            TvDestination.RADIO -> TvRadioScreen(viewModel)
                            TvDestination.LIBRARY -> TvLibraryScreen(
                                viewModel = viewModel,
                                playerState = playerState,
                                onOpenAccount = onOpenAccount,
                            )
                            TvDestination.SEARCH -> TvSearchScreen(viewModel)
                            TvDestination.SETTINGS -> TvSettingsScreen(
                                viewModel = viewModel,
                                onOpenAccount = onOpenAccount,
                                onRunSetupAgain = onRunSetupAgain,
                            )
                            // The player isn't a page; the bar opens it over them.
                            TvDestination.NOW_PLAYING -> Unit
                        }
                    }
                }
            }

            if (activeDetail != null) {
                // Composed after the page beneath, so it hears Back first.
                BackHandler(enabled = !covered, onBack = popDetail)
                key(activeDetail.browseId) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .focusRequester(detailFocus)
                            .upToBar(tabFocus)
                            .focusGroup(),
                    ) {
                        val mix = activeDetail.mix
                        if (mix != null) {
                            TvMixScreen(mix, viewModel, mediaController, playerState)
                        } else {
                            TvDetailScreen(activeDetail, viewModel, mediaController, playerState)
                        }
                    }
                }
            }

            TvNavigationBar(
                destination = destination,
                avatarUrl = rememberAvatarUrl(viewModel),
                tabFocus = tabFocus,
                // Down from the bar goes into whatever page is on top.
                contentFocus = if (activeDetail != null) detailFocus else contentFocus,
                onSelect = select,
                onOpenNowPlaying = { openNowPlaying(null) },
                onOpenProfile = { profileOpen = true },
                onOpenSettings = { select(TvDestination.SETTINGS) },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .zIndex(10f)
                    .graphicsLayer {
                        alpha = barProgress
                        translationY = -(1f - barProgress) * 72.dp.toPx()
                    }
                    .onFocusChanged { barHasFocus = it.hasFocus },
            )
        }

        menuSong?.let { song ->
            TvSongMenu(
                song = song,
                viewModel = viewModel,
                mediaController = mediaController,
                onNavigateToDetail = openDetail,
                onDismiss = { menuSong = null },
            )
        }
        if (profileOpen) {
            TvProfileMenu(
                viewModel = viewModel,
                onDismiss = { profileOpen = false },
                onOpenAccount = onOpenAccount,
                onOpenSettings = {
                    select(TvDestination.SETTINGS)
                    enterSettings++
                },
            )
        }
    }
}

/** A keyboard's Escape is the remote's Back. */
@Composable
private fun Modifier.escapeIsBack(): Modifier {
    val back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher ?: return this
    return onKeyEvent { event ->
        if (event.key != Key.Escape) return@onKeyEvent false
        if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) back.onBackPressed()
        true
    }
}

/** Up and out of a page always lands on the open tab, not on whichever part of the bar is nearest. */
private fun Modifier.upToBar(tabFocus: FocusRequester): Modifier = focusProperties {
    onExit = { if (requestedFocusDirection == FocusDirection.Up) tabFocus.requestFocus() }
}

/** The active profile's picture, or null when nobody is signed in. */
@Composable
private fun rememberAvatarUrl(viewModel: MainViewModel): String? {
    val googleAccounts by viewModel.googleAccounts.collectAsState()
    val activeAccountId by viewModel.activeAccountId.collectAsState()
    val activeProfileId by viewModel.activeProfileId.collectAsState()
    val account by viewModel.account.collectAsState()
    val signedIn by viewModel.signedIn.collectAsState()
    if (!signedIn) return null
    return remember(googleAccounts, activeAccountId, activeProfileId, account) {
        googleAccounts.firstOrNull { it.accountId == activeAccountId }
            ?.profiles?.firstOrNull { it.profileId == activeProfileId }
            ?.avatar
            ?: account?.thumbnailUrl
    }
}

/** The Hello Music mark, for the few places that show the app itself. */
@Composable
fun TvAppMark(modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 96.dp) {
    Box(
        modifier = modifier
            .size(size)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(size * 0.225f))
            .background(
                Brush.linearGradient(listOf(Color(0xFFFF5468), Color(0xFFE3173A))),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_logo),
            contentDescription = "Hello Music",
            tint = Color.White,
            modifier = Modifier.size(size * 0.52f),
        )
    }
}
