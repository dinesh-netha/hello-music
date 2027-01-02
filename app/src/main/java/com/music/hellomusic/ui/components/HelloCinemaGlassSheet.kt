package com.music.hellomusic.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.hellomusic.data.YtMusicRepository
import com.music.hellomusic.data.cinema.CinemaAlternative
import com.music.hellomusic.data.cinema.CinemaLanguage
import com.music.hellomusic.data.cinema.CinemaMusicCategory
import com.music.hellomusic.data.cinema.CinemaPerson
import com.music.hellomusic.data.cinema.CinemaRole
import com.music.hellomusic.data.cinema.CinemaSelection
import com.music.hellomusic.data.cinema.HelloCinemaCatalog
import com.music.hellomusic.data.cinema.HelloCinemaMatcher
import com.music.hellomusic.data.cinema.HelloCinemaPortraitLoader
import com.music.hellomusic.data.cinema.HelloCinemaSessionGate
import com.music.hellomusic.data.model.BrowseType
import com.music.hellomusic.data.model.SearchFilter
import com.music.hellomusic.data.model.SearchResult
import com.music.hellomusic.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * Global state bus opening the Hello Cinema Liquid Glass sheet from any Home
 * "Top Picks for You" language card without bloating MainActivity.
 */
object HelloCinemaSheetBus {
    private val _openedLanguage = MutableStateFlow<CinemaLanguage?>(null)
    val openedLanguage: StateFlow<CinemaLanguage?> = _openedLanguage.asStateFlow()

    fun open(language: CinemaLanguage) {
        _openedLanguage.value = language
    }

    fun dismiss() {
        _openedLanguage.value = null
    }
}

@Composable
fun HelloCinemaSheetHost(
    onPlayCinemaSongs: (songs: List<Song>, selection: CinemaSelection, shuffle: Boolean) -> Unit,
) {
    val activeLang by HelloCinemaSheetBus.openedLanguage.collectAsStateWithLifecycle()
    HelloCinemaGlassOverlay(
        initialLanguage = activeLang,
        onPlayCinemaSongs = onPlayCinemaSongs,
        onDismiss = { HelloCinemaSheetBus.dismiss() },
    )
}

private val GlassInkPrimary = Color(0xFF111111)
private val GlassInkSecondary = Color(0xFF4A4A4F)
private val GlassPillUnselected = Color.White.copy(alpha = 0.62f)
private val GlassPillBorder = Color.Black.copy(alpha = 0.08f)
private val SheetCornerShape = RoundedCornerShape(28.dp)

/**
 * Premium White Frosted Liquid Glass discovery overlay for Hello Cinema.
 *
 * Uses the navigation bar's single-source-of-truth [Modifier.liquidGlass] engine
 * with a milky white translucent frost tint (`#FAFAFA` @ 0.80f), crisp black
 * typography, strictly separated Actor / Composer / Independent Artist carousels,
 * dedicated BGM-Only category, strict multi-condition song validation, and
 * intelligent compatible alternative suggestions when 0 matches exist.
 */
@Composable
fun HelloCinemaGlassOverlay(
    initialLanguage: CinemaLanguage?,
    onPlayCinemaSongs: (songs: List<Song>, selection: CinemaSelection, shuffle: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    AnimatedVisibility(
        visible = initialLanguage != null,
        enter = fadeIn(tween(260)) + slideInVertically(
            animationSpec = tween(420),
            initialOffsetY = { it / 5 },
        ) + scaleIn(tween(420), initialScale = 0.94f),
        exit = fadeOut(tween(200)) + slideOutVertically(
            animationSpec = tween(260),
            targetOffsetY = { it / 5 },
        ) + scaleOut(tween(220), targetScale = 0.96f),
    ) {
        val seedLang = initialLanguage ?: return@AnimatedVisibility
        BackHandler(onBack = onDismiss)
        HelloCinemaGlassContent(
            seedLanguage = seedLang,
            onPlayCinemaSongs = onPlayCinemaSongs,
            onDismiss = onDismiss,
        )
    }
}

@Composable
private fun HelloCinemaGlassContent(
    seedLanguage: CinemaLanguage,
    onPlayCinemaSongs: (songs: List<Song>, selection: CinemaSelection, shuffle: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val mainScrollState = rememberScrollState()

    // Rule 2: ONLY preselect the language associated with the opened card.
    // Actor, Composer, and Independent Artist MUST remain unselected until manual tap.
    var selectedLanguage by remember(seedLanguage) { mutableStateOf(seedLanguage) }
    var selectedActor by remember(seedLanguage) { mutableStateOf<CinemaPerson?>(null) }
    var selectedComposer by remember(seedLanguage) { mutableStateOf<CinemaPerson?>(null) }
    var selectedIndie by remember(seedLanguage) { mutableStateOf<CinemaPerson?>(null) }
    var selectedCategory by remember(seedLanguage) { mutableStateOf(CinemaMusicCategory.ALL_SONGS) }

    // Batch-preload all portraits for the active language immediately on open / language switch
    LaunchedEffect(selectedLanguage) {
        HelloCinemaPortraitLoader.preloadLanguageAsync(context, selectedLanguage)
    }

    // Separate search queries per role section
    var actorSearch by remember { mutableStateOf("") }
    var composerSearch by remember { mutableStateOf("") }
    var indieSearch by remember { mutableStateOf("") }

    var debouncedActorSearch by remember { mutableStateOf("") }
    var debouncedComposerSearch by remember { mutableStateOf("") }
    var debouncedIndieSearch by remember { mutableStateOf("") }

    LaunchedEffect(actorSearch) {
        delay(220L)
        debouncedActorSearch = actorSearch
    }
    LaunchedEffect(composerSearch) {
        delay(220L)
        debouncedComposerSearch = composerSearch
    }
    LaunchedEffect(indieSearch) {
        delay(220L)
        debouncedIndieSearch = indieSearch
    }

    // Dynamic expansion when user types an emerging musician/composer not yet in seed list
    LaunchedEffect(debouncedComposerSearch, selectedLanguage) {
        val q = debouncedComposerSearch.trim()
        if (q.length >= 3) {
            withContext(Dispatchers.IO) {
                runCatching {
                    YtMusicRepository.search("$q music director", SearchFilter.ARTISTS)
                        .getOrNull()
                        ?.filterIsInstance<SearchResult.Browse>()
                        ?.map { it.item }
                        ?.filter { it.type == BrowseType.ARTIST }
                        ?.take(2)
                        ?.forEach { art ->
                            if (art.title.contains(q, ignoreCase = true)) {
                                HelloCinemaCatalog.registerDynamicPerson(art.title, CinemaRole.COMPOSER, selectedLanguage)
                            }
                        }
                }
            }
        }
    }
    LaunchedEffect(debouncedIndieSearch, selectedLanguage) {
        val q = debouncedIndieSearch.trim()
        if (q.length >= 3) {
            withContext(Dispatchers.IO) {
                runCatching {
                    YtMusicRepository.search(q, SearchFilter.ARTISTS)
                        .getOrNull()
                        ?.filterIsInstance<SearchResult.Browse>()
                        ?.map { it.item }
                        ?.filter { it.type == BrowseType.ARTIST }
                        ?.take(3)
                        ?.forEach { art ->
                            if (art.title.contains(q, ignoreCase = true)) {
                                HelloCinemaCatalog.registerDynamicPerson(art.title, CinemaRole.INDEPENDENT_ARTIST, selectedLanguage)
                            }
                        }
                }
            }
        }
    }

    // Optional full A-Z "View All" directory sub-page for one role at a time
    var viewAllRole by remember { mutableStateOf<CinemaRole?>(null) }

    val selection = remember(selectedLanguage, selectedActor, selectedComposer, selectedIndie, selectedCategory) {
        CinemaSelection(
            language = selectedLanguage,
            actor = selectedActor,
            composer = selectedComposer,
            independentArtist = selectedIndie,
            category = selectedCategory,
        )
    }

    var matchingSongs by remember { mutableStateOf<List<Song>?>(null) }
    var searchingSongs by remember { mutableStateOf(false) }
    var alternatives by remember { mutableStateOf<List<CinemaAlternative>>(emptyList()) }
    var searchJob by remember { mutableStateOf<Job?>(null) }

    fun fetchVerifiedMatches(scrollToResults: Boolean = false, afterFetch: ((List<Song>) -> Unit)? = null) {
        searchJob?.cancel()
        val activeSel = selection
        val cached = HelloCinemaMatcher.cachedMatches(activeSel)
        if (cached != null) {
            matchingSongs = cached
            alternatives = if (cached.isEmpty()) HelloCinemaMatcher.suggestAlternatives(activeSel) else emptyList()
            searchingSongs = false
            if (scrollToResults) {
                scope.launch { mainScrollState.animateScrollTo(mainScrollState.maxValue) }
            }
            if (cached.isNotEmpty()) afterFetch?.invoke(cached)
            return
        }

        searchingSongs = true
        searchJob = scope.launch {
            val verified = withContext(Dispatchers.IO) {
                HelloCinemaMatcher.fetchFastMatchingSongs(activeSel)
            }
            matchingSongs = verified
            alternatives = if (verified.isEmpty()) {
                HelloCinemaMatcher.suggestAlternatives(activeSel)
            } else {
                emptyList()
            }
            searchingSongs = false
            if (scrollToResults) {
                mainScrollState.animateScrollTo(mainScrollState.maxValue)
            }
            if (verified.isNotEmpty()) {
                afterFetch?.invoke(verified)
            }
        }
    }

    // Automatically & rapidly pre-resolve matching songs as soon as user selects options!
    LaunchedEffect(selection) {
        searchJob?.cancel()
        val cached = HelloCinemaMatcher.cachedMatches(selection)
        if (cached != null) {
            matchingSongs = cached
            alternatives = if (cached.isEmpty()) HelloCinemaMatcher.suggestAlternatives(selection) else emptyList()
            searchingSongs = false
            return@LaunchedEffect
        }
        matchingSongs = null
        alternatives = emptyList()
        if (selection.hasPersonSelection || selection.category != CinemaMusicCategory.ALL_SONGS) {
            searchingSongs = true
            delay(110L)
            fetchVerifiedMatches(scrollToResults = false)
        } else {
            searchingSongs = false
        }
    }

    // Gesture-based vertical drag dismissal
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val animatedDragY by animateFloatAsState(
        targetValue = dragOffsetY,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "cinemaSheetDrag",
    )

    val useRealGlass = isGlassSupported()
    val glassModifier = if (useRealGlass) {
        Modifier.liquidGlass(
            shape = SheetCornerShape,
            surfaceTint = Color(0xFFFAFAFA).copy(alpha = 0.82f),
        )
    } else {
        Modifier
            .clip(SheetCornerShape)
            .background(Color(0xFFFAFAFA).copy(alpha = 0.93f))
            .border(0.75.dp, Color.White.copy(alpha = 0.75f), SheetCornerShape)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.34f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.94f)
                .offset { IntOffset(0, animatedDragY.roundToInt()) }
                .then(glassModifier)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}, // consume taps inside glass sheet
                )
                .padding(top = 10.dp, bottom = 16.dp),
        ) {
            // Top drag handle
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                if (dragOffsetY > 180f) onDismiss() else dragOffsetY = 0f
                            },
                            onDragCancel = { dragOffsetY = 0f },
                            onVerticalDrag = { _, dragAmount ->
                                dragOffsetY = (dragOffsetY + dragAmount).coerceAtLeast(0f)
                            },
                        )
                    }
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .width(40.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.18f)),
                )
            }

            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (viewAllRole != null) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(GlassPillUnselected)
                            .border(0.5.dp, GlassPillBorder, CircleShape)
                            .clickable { viewAllRole = null },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = GlassInkPrimary, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = viewAllRole?.sectionTitle ?: "Hello Cinema",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = GlassInkPrimary,
                    )
                    Text(
                        text = if (viewAllRole != null) {
                            "Alphabetical & cross-language directory"
                        } else {
                            "Discover music through cinema"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = GlassInkSecondary,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(GlassPillUnselected)
                        .border(0.5.dp, GlassPillBorder, CircleShape)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = GlassInkPrimary, modifier = Modifier.size(18.dp))
                }
            }

            val directoryRole = viewAllRole
            if (directoryRole != null) {
                RoleDirectorySubPage(
                    role = directoryRole,
                    preferredLanguage = selectedLanguage,
                    selectedPerson = when (directoryRole) {
                        CinemaRole.ACTOR -> selectedActor
                        CinemaRole.COMPOSER -> selectedComposer
                        CinemaRole.INDEPENDENT_ARTIST -> selectedIndie
                    },
                    onSelectPerson = { chosen ->
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        when (directoryRole) {
                            CinemaRole.ACTOR -> selectedActor = if (selectedActor?.id == chosen?.id) null else chosen
                            CinemaRole.COMPOSER -> selectedComposer = if (selectedComposer?.id == chosen?.id) null else chosen
                            CinemaRole.INDEPENDENT_ARTIST -> selectedIndie = if (selectedIndie?.id == chosen?.id) null else chosen
                        }
                        viewAllRole = null
                    },
                )
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(mainScrollState)
                        .padding(horizontal = 18.dp),
                ) {
                    Spacer(Modifier.height(8.dp))

                    // 1. Language Row
                    CinemaSectionHeading(title = "Language")
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CinemaLanguage.entries.forEach { lang ->
                            FrostedCinemaPill(
                                label = lang.displayName,
                                selected = lang == selectedLanguage,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    selectedLanguage = lang
                                },
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    // 2. SECTION 1 — SELECT ACTOR (Strictly Actors Only)
                    val actors = remember(selectedLanguage, debouncedActorSearch, selectedActor) {
                        val list = HelloCinemaCatalog.searchPeople(
                            role = CinemaRole.ACTOR,
                            query = debouncedActorSearch,
                            preferredLanguage = selectedLanguage,
                            crossLanguageSearch = debouncedActorSearch.isNotBlank(),
                        )
                        val sel = selectedActor
                        if (sel != null && list.none { it.id == sel.id }) listOf(sel) + list else list
                    }
                    SeparateRoleCarouselSection(
                        role = CinemaRole.ACTOR,
                        people = actors,
                        selectedPerson = selectedActor,
                        searchQuery = actorSearch,
                        onSearchQueryChange = { actorSearch = it },
                        onClearSelection = { selectedActor = null },
                        onViewAll = { viewAllRole = CinemaRole.ACTOR },
                        onTogglePerson = { person ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            selectedActor = if (selectedActor?.id == person.id) null else person
                        },
                    )

                    Spacer(Modifier.height(16.dp))

                    // 3. SECTION 2 — SELECT MUSIC COMPOSER (Strictly Composers Only)
                    val composers = remember(selectedLanguage, debouncedComposerSearch, selectedComposer) {
                        val list = HelloCinemaCatalog.searchPeople(
                            role = CinemaRole.COMPOSER,
                            query = debouncedComposerSearch,
                            preferredLanguage = selectedLanguage,
                            crossLanguageSearch = debouncedComposerSearch.isNotBlank(),
                        )
                        val sel = selectedComposer
                        if (sel != null && list.none { it.id == sel.id }) listOf(sel) + list else list
                    }
                    SeparateRoleCarouselSection(
                        role = CinemaRole.COMPOSER,
                        people = composers,
                        selectedPerson = selectedComposer,
                        searchQuery = composerSearch,
                        onSearchQueryChange = { composerSearch = it },
                        onClearSelection = { selectedComposer = null },
                        onViewAll = { viewAllRole = CinemaRole.COMPOSER },
                        onTogglePerson = { person ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            selectedComposer = if (selectedComposer?.id == person.id) null else person
                        },
                    )

                    Spacer(Modifier.height(16.dp))

                    // 4. SECTION 3 — INDEPENDENT ARTISTS & SINGER-SONGWRITERS (Strictly Separate)
                    val indies = remember(selectedLanguage, debouncedIndieSearch, selectedIndie) {
                        val list = HelloCinemaCatalog.searchPeople(
                            role = CinemaRole.INDEPENDENT_ARTIST,
                            query = debouncedIndieSearch,
                            preferredLanguage = selectedLanguage,
                            crossLanguageSearch = debouncedIndieSearch.isNotBlank(),
                        )
                        val sel = selectedIndie
                        if (sel != null && list.none { it.id == sel.id }) listOf(sel) + list else list
                    }
                    SeparateRoleCarouselSection(
                        role = CinemaRole.INDEPENDENT_ARTIST,
                        people = indies,
                        selectedPerson = selectedIndie,
                        searchQuery = indieSearch,
                        onSearchQueryChange = { indieSearch = it },
                        onClearSelection = { selectedIndie = null },
                        onViewAll = { viewAllRole = CinemaRole.INDEPENDENT_ARTIST },
                        onTogglePerson = { person ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            selectedIndie = if (selectedIndie?.id == person.id) null else person
                        },
                    )

                    Spacer(Modifier.height(16.dp))

                    // 5. Music Category Row (with dedicated prominent BGM Only button)
                    CinemaSectionHeading(title = "Music Category")
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CinemaMusicCategory.entries.forEach { cat ->
                            FrostedCinemaPill(
                                label = cat.displayName,
                                selected = cat == selectedCategory,
                                leadingIcon = if (cat.isBgmOnly) Icons.Rounded.GraphicEq else null,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    selectedCategory = cat
                                },
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    // 6. Verified Matched Songs / Skeleton / Intelligent Alternatives
                    if (searchingSongs) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            repeat(4) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(54.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color.Black.copy(alpha = 0.06f)),
                                )
                            }
                        }
                    } else if (matchingSongs != null) {
                        val list = matchingSongs.orEmpty()
                        if (list.isEmpty()) {
                            NoMatchingSongsAlternativesCard(
                                alternatives = alternatives,
                                onSelectAlternative = { alt ->
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    selectedLanguage = alt.targetSelection.language
                                    selectedActor = alt.targetSelection.actor
                                    selectedComposer = alt.targetSelection.composer
                                    selectedIndie = alt.targetSelection.independentArtist
                                    selectedCategory = alt.targetSelection.category
                                },
                            )
                        } else {
                            AnimatedContent(
                                targetState = list.size,
                                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(150)) },
                                label = "matchedSongCount",
                            ) { count ->
                                Text(
                                    text = "$count Verified Matching ${if (count == 1) "Song" else "Songs"}",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = GlassInkPrimary,
                                    modifier = Modifier.padding(bottom = 8.dp),
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                list.forEachIndexed { idx, song ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(Color.White.copy(alpha = 0.58f))
                                            .border(0.5.dp, GlassPillBorder, RoundedCornerShape(14.dp))
                                            .clickable {
                                                HelloCinemaSessionGate.activate(selection)
                                                val ordered = list.subList(idx, list.size) + list.subList(0, idx)
                                                onPlayCinemaSongs(ordered, selection, false)
                                                onDismiss()
                                            }
                                            .padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        AsyncImage(
                                            model = song.thumbnailUrl,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(Color.Black.copy(alpha = 0.08f)),
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                text = song.title,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = GlassInkPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = HelloCinemaCatalog.creditOrUnavailable(song),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = GlassInkSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = "Play",
                                            tint = GlassInkPrimary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                }

                // Pinned Bottom Frosted Bar: Selected Combination + Instant Show / Play All / Shuffle
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White.copy(alpha = 0.72f))
                        .border(0.75.dp, GlassPillBorder, RoundedCornerShape(20.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    searchingSongs -> "Finding matching songs…"
                                    matchingSongs != null -> "${matchingSongs!!.size} matching ${if (matchingSongs!!.size == 1) "song" else "songs"} ready"
                                    else -> "Selected Combination"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = GlassInkSecondary,
                            )
                            Text(
                                text = selection.summaryLabel(),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = GlassInkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (selection.hasPersonSelection || selectedCategory != CinemaMusicCategory.ALL_SONGS) {
                            Text(
                                text = "Clear all",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = Color(0xFFB91C1C),
                                modifier = Modifier
                                    .clickable {
                                        selectedActor = null
                                        selectedComposer = null
                                        selectedIndie = null
                                        selectedCategory = CinemaMusicCategory.ALL_SONGS
                                    }
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PressScaleButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                fetchVerifiedMatches(scrollToResults = true)
                            },
                            modifier = Modifier.weight(1.25f),
                            filledDark = true,
                        ) {
                            Icon(Icons.Rounded.Search, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = if (searchingSongs) "Finding…" else "Show Songs",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = Color.White,
                                maxLines = 1,
                            )
                        }

                        PressScaleButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val ready = matchingSongs
                                if (!ready.isNullOrEmpty()) {
                                    HelloCinemaSessionGate.activate(selection)
                                    onPlayCinemaSongs(ready, selection, false)
                                    onDismiss()
                                } else {
                                    fetchVerifiedMatches(scrollToResults = true) { verified ->
                                        HelloCinemaSessionGate.activate(selection)
                                        onPlayCinemaSongs(verified, selection, false)
                                        onDismiss()
                                    }
                                }
                            },
                            modifier = Modifier.weight(0.9f),
                            filledDark = false,
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = GlassInkPrimary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Play All", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = GlassInkPrimary, maxLines = 1)
                        }

                        PressScaleButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val ready = matchingSongs
                                if (!ready.isNullOrEmpty()) {
                                    HelloCinemaSessionGate.activate(selection)
                                    onPlayCinemaSongs(ready, selection, true)
                                    onDismiss()
                                } else {
                                    fetchVerifiedMatches(scrollToResults = true) { verified ->
                                        HelloCinemaSessionGate.activate(selection)
                                        onPlayCinemaSongs(verified, selection, true)
                                        onDismiss()
                                    }
                                }
                            },
                            modifier = Modifier.weight(0.9f),
                            filledDark = false,
                        ) {
                            Icon(Icons.Rounded.Shuffle, contentDescription = null, tint = GlassInkPrimary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Shuffle", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = GlassInkPrimary, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SeparateRoleCarouselSection(
    role: CinemaRole,
    people: List<CinemaPerson>,
    selectedPerson: CinemaPerson?,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onClearSelection: () -> Unit,
    onViewAll: () -> Unit,
    onTogglePerson: (CinemaPerson) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CinemaSectionHeading(title = role.sectionTitle, modifier = Modifier.weight(1f))
            if (selectedPerson != null) {
                Text(
                    text = "Clear",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = Color(0xFFB91C1C),
                    modifier = Modifier
                        .clickable(onClick = onClearSelection)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            Text(
                text = "View All",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = GlassInkPrimary,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(GlassPillUnselected)
                    .border(0.5.dp, GlassPillBorder, CircleShape)
                    .clickable(onClick = onViewAll)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }

        Spacer(Modifier.height(6.dp))

        // Dedicated search bar for this role only
        FrostedInlineSearchField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            placeholder = role.searchPlaceholder,
        )

        Spacer(Modifier.height(10.dp))

        if (people.isEmpty()) {
            Text(
                text = "No matching ${role.sectionTitle.removePrefix("Select ").lowercase()} found.",
                style = MaterialTheme.typography.bodySmall,
                color = GlassInkSecondary,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        } else {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(horizontal = 2.dp),
            ) {
                items(people, key = { it.id }) { person ->
                    CircularPersonPortraitItem(
                        person = person,
                        selected = selectedPerson?.id == person.id,
                        onClick = { onTogglePerson(person) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CircularPersonPortraitItem(
    person: CinemaPerson,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val loaderGen by HelloCinemaPortraitLoader.generation.collectAsStateWithLifecycle()
    val portraitUrl by produceState(
        initialValue = HelloCinemaPortraitLoader.cachedUrl(person),
        key1 = person.id,
        key2 = loaderGen,
    ) {
        val cached = HelloCinemaPortraitLoader.cachedUrl(person)
        value = cached ?: HelloCinemaPortraitLoader.resolvePortrait(person)
    }
    var imageLoaded by remember(person.id, portraitUrl) { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (selected) 1.07f else 1.0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "portraitScale",
    )

    val initials = remember(person.name) {
        person.name.split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercaseChar().toString() }
    }

    Column(
        modifier = modifier
            .width(76.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(66.dp)
                .clip(CircleShape)
                .background(
                    if (selected) Color(0xFF111111).copy(alpha = 0.14f)
                    else Color.White.copy(alpha = 0.55f),
                )
                .border(
                    width = if (selected) 2.5.dp else 1.dp,
                    color = if (selected) GlassInkPrimary else GlassPillBorder,
                    shape = CircleShape,
                )
                .padding(if (selected) 3.dp else 0.dp),
            contentAlignment = Alignment.Center,
        ) {
            // Always draw crisp monogram initials behind the portrait until the bitmap renders
            if (!imageLoaded) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFFE5E5EA), Color(0xFFD1D1D6)),
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = initials,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = GlassInkPrimary,
                    )
                }
            }
            if (!portraitUrl.isNullOrBlank()) {
                val imageModel: Any = remember(portraitUrl) {
                    val p = portraitUrl!!
                    if (p.startsWith("http://") || p.startsWith("https://")) p else File(p)
                }
                AsyncImage(
                    model = imageModel,
                    contentDescription = person.name,
                    contentScale = ContentScale.Crop,
                    onSuccess = { imageLoaded = true },
                    onError = { imageLoaded = false },
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape),
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(
            text = person.name,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 11.5.sp,
                lineHeight = 14.sp,
            ),
            color = if (selected) GlassInkPrimary else GlassInkSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun RoleDirectorySubPage(
    role: CinemaRole,
    preferredLanguage: CinemaLanguage,
    selectedPerson: CinemaPerson?,
    onSelectPerson: (CinemaPerson?) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var crossLanguage by remember { mutableStateOf(true) }
    var selectedLetter by remember { mutableStateOf<Char?>(null) }

    val results = remember(role, query, preferredLanguage, crossLanguage, selectedLetter) {
        HelloCinemaCatalog.searchPeople(
            role = role,
            query = query,
            preferredLanguage = preferredLanguage,
            crossLanguageSearch = crossLanguage,
            letterFilter = selectedLetter,
        )
    }

    val letters = remember { ('A'..'Z').toList() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp),
    ) {
        FrostedInlineSearchField(
            value = query,
            onValueChange = { query = it },
            placeholder = "${role.searchPlaceholder} (typo-tolerant)",
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FrostedCinemaPill(
                label = if (crossLanguage) "All Languages" else "${preferredLanguage.displayName} Only",
                selected = crossLanguage,
                onClick = { crossLanguage = !crossLanguage },
            )
            FrostedCinemaPill(
                label = "A–Z All",
                selected = selectedLetter == null,
                onClick = { selectedLetter = null },
            )
            letters.forEach { ch ->
                FrostedCinemaPill(
                    label = ch.toString(),
                    selected = selectedLetter == ch,
                    onClick = { selectedLetter = if (selectedLetter == ch) null else ch },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 80.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
        ) {
            items(results, key = { it.id }) { person ->
                CircularPersonPortraitItem(
                    person = person,
                    selected = selectedPerson?.id == person.id,
                    onClick = { onSelectPerson(person) },
                )
            }
        }
    }
}

@Composable
private fun NoMatchingSongsAlternativesCard(
    alternatives: List<CinemaAlternative>,
    onSelectAlternative: (CinemaAlternative) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.66f))
            .border(0.75.dp, GlassPillBorder, RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "No matching songs found for this combination.",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = GlassInkPrimary,
        )
        Text(
            text = if (alternatives.isNotEmpty()) {
                "Hello Cinema never substitutes unrelated tracks. Try one of these verified collaborations:"
            } else {
                "Hello Cinema never substitutes unrelated tracks. Try adjusting the actor, composer, language, or category above."
            },
            style = MaterialTheme.typography.bodySmall,
            color = GlassInkSecondary,
        )
        alternatives.forEach { alt ->
            val altPortrait by produceState(
                initialValue = alt.person?.let(HelloCinemaPortraitLoader::cachedUrl),
                key1 = alt.title,
            ) {
                if (value == null && alt.person != null) {
                    value = HelloCinemaPortraitLoader.resolvePortrait(alt.person!!)
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = 0.05f))
                    .clickable { onSelectAlternative(alt) }
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.7f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!altPortrait.isNullOrBlank()) {
                        val altModel: Any = remember(altPortrait) {
                            val p = altPortrait!!
                            if (p.startsWith("http://") || p.startsWith("https://")) p else File(p)
                        }
                        AsyncImage(
                            model = altModel,
                            contentDescription = alt.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().clip(CircleShape),
                        )
                    } else {
                        Text(
                            text = alt.title.take(2).uppercase(),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = GlassInkPrimary,
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = alt.title,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = GlassInkPrimary,
                    )
                    Text(
                        text = alt.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = GlassInkSecondary,
                    )
                }
                Text(
                    text = "Select",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = GlassInkPrimary,
                )
            }
        }
    }
}

@Composable
private fun CinemaSectionHeading(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        color = GlassInkPrimary,
        modifier = modifier,
    )
}

@Composable
private fun FrostedInlineSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.62f))
            .border(0.75.dp, GlassPillBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = GlassInkSecondary,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodySmall,
                    color = GlassInkSecondary.copy(alpha = 0.75f),
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = GlassInkPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                ),
                cursorBrush = SolidColor(GlassInkPrimary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Clear search",
                tint = GlassInkSecondary,
                modifier = Modifier
                    .size(16.dp)
                    .clickable { onValueChange("") },
            )
        }
    }
}

@Composable
private fun FrostedCinemaPill(
    label: String,
    selected: Boolean,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1.0f,
        animationSpec = tween(120),
        label = "cinemaPillScale",
    )

    Row(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(if (selected) GlassInkPrimary else GlassPillUnselected)
            .border(
                width = 0.75.dp,
                color = if (selected) GlassInkPrimary else GlassPillBorder,
                shape = CircleShape,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = if (selected) Color.White else GlassInkPrimary,
                modifier = Modifier.size(15.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            ),
            color = if (selected) Color.White else GlassInkPrimary,
        )
    }
}

@Composable
private fun PressScaleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filledDark: Boolean,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1.0f,
        animationSpec = tween(120),
        label = "cinemaActionScale",
    )
    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(if (filledDark) GlassInkPrimary else Color.White.copy(alpha = 0.68f))
            .border(
                width = 0.75.dp,
                color = if (filledDark) GlassInkPrimary else GlassPillBorder,
                shape = CircleShape,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(vertical = 13.dp, horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content()
    }
}
