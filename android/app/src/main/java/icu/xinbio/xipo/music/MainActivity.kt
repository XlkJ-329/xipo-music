package icu.xinbio.xipo.music

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import icu.xinbio.xipo.music.data.LyricsParser
import icu.xinbio.xipo.music.gl.SpatialLyricsState
import icu.xinbio.xipo.music.gl.XipoStageView
import icu.xinbio.xipo.music.ui.ArtistDetailSheet
import icu.xinbio.xipo.music.ui.AuthDialog
import icu.xinbio.xipo.music.ui.FloatingListPanel
import icu.xinbio.xipo.music.ui.FloatingSettingsCard
import icu.xinbio.xipo.music.ui.HomeDashboard
import icu.xinbio.xipo.music.ui.MinimalEdgeStatusBar
import icu.xinbio.xipo.music.ui.PersonalRadarSheet
import icu.xinbio.xipo.music.ui.PlayerCapsuleBar
import icu.xinbio.xipo.music.ui.PlayerFloatingPopovers
import icu.xinbio.xipo.music.ui.PlaylistPickerDialog
import icu.xinbio.xipo.music.ui.SongDetailSheet
import icu.xinbio.xipo.music.ui.TopHeaderAndSearch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        icu.xinbio.xipo.music.data.CoverImageCache.getLoader(applicationContext)

        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

        setContent {
            val vm: XipoViewModel = viewModel()
            val state by vm.ui.collectAsState()
            val lifecycleOwner = LocalLifecycleOwner.current

            DisposableEffect(lifecycleOwner) {
                val obs = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) vm.onAppResumed()
                }
                lifecycleOwner.lifecycle.addObserver(obs)
                onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
            }

            // Auto-hide system bars only in hidden-dock / pure stage modes for true bezel-less immersion
            LaunchedEffect(state.dockHidden, state.pureMode) {
                if (state.dockHidden || state.pureMode) {
                    insetsController.hide(WindowInsetsCompat.Type.systemBars())
                } else {
                    insetsController.show(WindowInsetsCompat.Type.systemBars())
                }
            }

            XipoRootScreen(vm = vm, state = state)
        }
    }
}

@Composable
private fun XipoRootScreen(vm: XipoViewModel, state: XipoUiState) {
    val accentColor = remember(state.settings.accentTheme) { Color(state.settings.accentTheme.argb) }
    val activeTrack = state.activeTrack
    var stageOrbited by remember { mutableStateOf(false) }
    var volumeAnchorX by remember { mutableFloatStateOf(0f) }
    var lyricsAnchorX by remember { mutableFloatStateOf(0f) }
    var qualityAnchorX by remember { mutableFloatStateOf(0f) }
    val focusManager = LocalFocusManager.current

    val effectiveTimeSec = (state.playback.currentTimeSec + state.settings.lyricsOffsetMs / 1000.0).coerceAtLeast(0.0)
    val activeLyricIdx = remember(state.lyrics, effectiveTimeSec) {
        if (state.lyrics.synced) LyricsParser.findActiveIndex(state.lyrics.lines, effectiveTimeSec) else -1
    }

    val spatialLyricsState = remember(
        state.lyrics,
        activeLyricIdx,
        effectiveTimeSec,
        state.playback.playing,
        activeTrack?.id,
        state.settings.lyricsPreset,
        state.settings.lyricsDisplayMode,
        state.settings.lyricsFont,
        state.settings.lyricsScale,
        state.settings.lyricsLetterSpacing,
        state.settings.lyricsLineHeight,
        state.settings.lyricsOpacity,
        state.settings.accentTheme,
        state.showStageLyrics,
        state.showHome
    ) {
        SpatialLyricsState(
            lines = state.lyrics.lines,
            activeIndex = activeLyricIdx,
            currentTimeSec = effectiveTimeSec,
            playing = state.playback.playing,
            fallbackTitle = activeTrack?.let { "${it.title} · ${it.artist}" } ?: "汐珀音乐",
            preset = state.settings.lyricsPreset,
            displayMode = state.settings.lyricsDisplayMode,
            font = state.settings.lyricsFont,
            scale = state.settings.lyricsScale,
            letterSpacing = state.settings.lyricsLetterSpacing,
            lineHeight = state.settings.lyricsLineHeight,
            opacity = state.settings.lyricsOpacity,
            accentArgb = state.settings.accentTheme.argb.toInt(),
            visible = state.showStageLyrics && !state.showHome
        )
    }

    // Android Back gesture cleanly unwinds overlays/modes without abruptly exiting
    BackHandler(
        enabled = state.personalRadarOpen || state.songDetailTrack != null || state.artistDetailName != null || state.authOpen ||
            state.playlistPickTrack != null || state.dockHidden || state.pureMode || state.settingsOpen ||
            state.panelOpen || state.searchFocused || state.lyricsPopOpen || state.volumePopOpen || state.qualityPopOpen || !state.showHome
    ) {
        when {
            state.personalRadarOpen -> vm.closePersonalRadar()
            state.songDetailTrack != null -> vm.openSongDetail(null)
            state.artistDetailName != null -> vm.openArtistDetail(null)
            state.authOpen -> vm.closeAuth()
            state.playlistPickTrack != null -> vm.openPlaylistPicker(null)
            state.dockHidden -> vm.restoreDockFromMinimal()
            state.pureMode -> vm.togglePureMode()
            state.lyricsPopOpen || state.volumePopOpen || state.qualityPopOpen -> vm.closePopovers()
            state.searchFocused -> vm.setSearchFocused(false)
            state.settingsOpen -> vm.closeSettings()
            state.panelOpen && state.panelTab == ListPanelTab.PLAYLISTS && state.playlistDetailId != null -> vm.openPlaylistDetail(null)
            state.panelOpen -> vm.closePanel()
            !state.showHome -> vm.setShowHome(true)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF020307))
    ) {
        // 1. ALWAYS-LIVE PURE NATIVE OPENGL ES 3.0 3D STAGE + 3D SPATIAL LYRICS
        XipoStageView(
            mode = state.settings.stageMode,
            quality = state.settings.renderQuality,
            playing = state.playback.playing,
            interactive = !state.showHome,
            fpsLimit = state.settings.fpsLimit,
            cameraMotion = state.settings.cameraMotion,
            bloomStrength = state.settings.bloomStrength,
            lyricsState = spatialLyricsState,
            coverBitmap = state.activeCoverBitmap,
            palette = state.stagePalette,
            resetCameraTick = state.cameraResetTick,
            onCameraReset = {
                stageOrbited = false
                vm.showToast("视角已回正")
            },
            onOrbitChanged = { stageOrbited = it },
            modifier = Modifier.fillMaxSize()
        )

        // Subtle atmospheric scrim (gentle dim when Home Bento floats over live 3D stage)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    if (state.showHome) {
                        Brush.verticalGradient(
                            listOf(Color(0x8402040A), Color(0x4402040A), Color(0x6602040A))
                        )
                    } else {
                        Brush.verticalGradient(
                            listOf(Color(0x6802040A), Color.Transparent, Color.Transparent, Color(0x8802040A))
                        )
                    }
                )
        )

        // 2. FOREGROUND STRUCTURAL UI LAYER (Home Bento + Bottom Capsule; Top Bar & Search float above so dropdown NEVER squishes Home!)
        val isCompactScreen = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 600
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(if (!state.dockHidden && !state.pureMode) Modifier.statusBarsPadding().navigationBarsPadding() else Modifier)
        ) {
            if (!state.pureMode && !state.dockHidden) {
                val topReserve = if (isCompactScreen && state.showHome) 100.dp else 58.dp
                Spacer(Modifier.height(topReserve))
            }

            Box(modifier = Modifier.weight(1f)) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = state.showHome && !state.pureMode && !state.dockHidden,
                    enter = fadeIn(tween(260)) + scaleIn(initialScale = 0.97f, animationSpec = tween(260, easing = FastOutSlowInEasing)),
                    exit = fadeOut(tween(180)) + scaleOut(targetScale = 0.98f, animationSpec = tween(180))
                ) {
                    HomeDashboard(
                        state = state,
                        onPlayList = vm::playFromList,
                        onOpenTab = vm::openPanelTab,
                        onOpenPlaylistDetail = vm::openPlaylistDetail,
                        onOpenPersonalRadar = vm::openPersonalRadar,
                        onPlayPersonalRadar = { vm.playFromPersonalRadar(0, fromShortcut = true) },
                        onJumpUpNext = {
                            if (state.queueTracks.isNotEmpty()) vm.playNext()
                            else if (state.tracks.isNotEmpty()) vm.playFromPersonalRadar(0)
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            AnimatedContent(
                targetState = state.dockHidden,
                transitionSpec = {
                    (fadeIn(tween(220)) + slideInVertically(initialOffsetY = { it / 2 }))
                        .togetherWith(fadeOut(tween(160)) + slideOutVertically(targetOffsetY = { it / 2 }))
                },
                label = "dockMinimalTransition"
            ) { isHidden ->
                if (isHidden) {
                    val dur = if (state.playback.durationSec > 0) state.playback.durationSec else (activeTrack?.durationSec ?: 0.0)
                    val prog = if (dur > 0) (state.playback.currentTimeSec / dur).toFloat() else 0f
                    MinimalEdgeStatusBar(
                        progress = prog,
                        playing = state.playback.playing,
                        onRestore = vm::restoreDockFromMinimal
                    )
                } else {
                    PlayerCapsuleBar(
                        state = state,
                        accentColor = accentColor,
                        onSeekRatio = { ratio ->
                            val dur = if (state.playback.durationSec > 0) state.playback.durationSec else (activeTrack?.durationSec ?: 0.0)
                            if (dur > 0) vm.seekToSec(dur * ratio)
                        },
                        onOpenSongDetail = { vm.openSongDetail(activeTrack) },
                        onOpenArtistDetail = { artist -> vm.openArtistDetail(artist) },
                        onTogglePlay = vm::togglePlayMain,
                        onPrev = vm::playPrev,
                        onNext = vm::playNext,
                        onCycleRepeat = vm::cycleRepeatMode,
                        onToggleLike = { activeTrack?.let { vm.toggleFavorite(it.id) } },
                        onPickPlaylist = { activeTrack?.let { vm.openPlaylistPicker(it) } },
                        onDownload = vm::downloadCurrentOffline,
                        onOpenQueue = { vm.openPanelTab(ListPanelTab.QUEUE) },
                        onToggleLyricsPop = vm::toggleLyricsPopover,
                        onToggleVolumePop = vm::toggleVolumePopover,
                        onToggleQualityPop = vm::toggleQualityPopover,
                        onHideMinimal = vm::hideDockMinimal,
                        onTogglePureMode = vm::togglePureMode,
                        onAdjustOffsetMs = { delta ->
                            vm.updateSettings {
                                it.copy(lyricsOffsetMs = (it.lyricsOffsetMs + delta).coerceIn(-5000, 5000))
                            }
                        },
                        onResetOffset = { vm.updateSettings { it.copy(lyricsOffsetMs = 0) } },
                        onToggleLyricsVisible = vm::toggleStageLyrics,
                        onResetCamera = vm::triggerCameraReset,
                        onSetVolume = { v -> vm.updateSettings { it.copy(volume = v) } },
                        onVolumeAnchorX = { volumeAnchorX = it },
                        onLyricsAnchorX = { lyricsAnchorX = it },
                        onQualityAnchorX = { qualityAnchorX = it }
                    )
                }
            }
        }

        // 2.2 TRANSPARENT OUTSIDE-CLICK DISMISS SCRIM for search dropdown, bottom popovers & unpinned list panel
        val panelDismissable = state.panelOpen && !state.panelPinned && !state.pureMode && !state.dockHidden
        if (state.searchFocused || state.volumePopOpen || state.lyricsPopOpen || state.qualityPopOpen || panelDismissable) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(state.searchFocused, state.volumePopOpen, state.lyricsPopOpen, state.qualityPopOpen, panelDismissable) {
                        detectTapGestures {
                            if (state.searchFocused) {
                                focusManager.clearFocus(force = true)
                                vm.setSearchFocused(false)
                            }
                            if (state.volumePopOpen || state.lyricsPopOpen || state.qualityPopOpen) {
                                vm.closePopovers()
                            }
                            if (panelDismissable) {
                                vm.closePanel()
                            }
                        }
                    }
            )
        }

        // 2.3 FLOATING BOTTOM POPOVERS (Quality, Volume & Lyrics Calibration — centered right above their buttons, NEVER squishing Home!)
        PlayerFloatingPopovers(
            state = state,
            volumeAnchorXPx = volumeAnchorX,
            lyricsAnchorXPx = lyricsAnchorX,
            qualityAnchorXPx = qualityAnchorX,
            onAdjustOffsetMs = { delta ->
                vm.updateSettings {
                    it.copy(lyricsOffsetMs = (it.lyricsOffsetMs + delta).coerceIn(-5000, 5000))
                }
            },
            onResetOffset = { vm.updateSettings { it.copy(lyricsOffsetMs = 0) } },
            onToggleLyricsVisible = vm::toggleStageLyrics,
            onResetCamera = vm::triggerCameraReset,
            onSetVolume = { v -> vm.updateSettings { it.copy(volume = v) } },
            onSelectQuality = { tier ->
                vm.updateSettings { it.copy(audioQuality = tier) }
                vm.showToast("音源品质：${tier.title}")
            },
            onSelectEnhance = { mode ->
                vm.updateSettings { it.copy(audioEnhance = mode) }
                vm.showToast("听感增强：${mode.title}")
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (isCompactScreen) 128.dp else 92.dp)
        )

        // 2.5 FLOATING TOP BAR + SEARCH DROPDOWN OVERLAY (never pushes or squishes HomeDashboard!)
        AnimatedVisibility(
            visible = !state.pureMode && !state.dockHidden,
            enter = fadeIn(tween(240)) + slideInVertically(initialOffsetY = { -it / 2 }),
            exit = fadeOut(tween(180)) + slideOutVertically(targetOffsetY = { -it / 2 }),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
        ) {
            TopHeaderAndSearch(
                state = state,
                accentColor = accentColor,
                onBrandClick = { vm.setShowHome(true) },
                onQueryChange = vm::setSearchQuery,
                onFocusChange = vm::setSearchFocused,
                onCommitTerm = vm::commitSearchTerm,
                onClearHistory = vm::clearSearchHistory,
                onPlayResults = vm::playFromList,
                onToggleFavorite = vm::toggleFavorite,
                onEnqueueNext = vm::enqueueNext,
                onPickPlaylist = vm::openPlaylistPicker,
                onToggleHome = vm::toggleHome,
                onToggleSettings = vm::toggleSettings,
                onOpenAuth = vm::openAuth,
                showResetPill = false,
                onResetCamera = {
                    stageOrbited = false
                    vm.triggerCameraReset()
                }
            )
        }

        // 3. TOP-LEFT FLOATING 5-TAB LIST PANEL (Animated slide-in + 7s auto-collapse unless pinned)
        AnimatedVisibility(
            visible = state.panelOpen && !state.pureMode && !state.dockHidden,
            enter = fadeIn(tween(220)) + slideInHorizontally(initialOffsetX = { -it / 4 }) + scaleIn(initialScale = 0.96f),
            exit = fadeOut(tween(180)) + slideOutHorizontally(targetOffsetX = { -it / 4 }) + scaleOut(targetScale = 0.96f),
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(start = 18.dp, top = 64.dp, bottom = 100.dp)
        ) {
            FloatingListPanel(
                state = state,
                accentColor = accentColor,
                onSelectTab = vm::openPanelTab,
                onTogglePin = vm::togglePanelPin,
                onClose = vm::closePanel,
                onPlayList = vm::playFromList,
                onJumpQueue = vm::jumpQueue,
                onRemoveQueue = vm::removeFromQueue,
                onClearQueue = vm::clearQueue,
                onClearRecent = vm::clearRecentHistory,
                onRemoveLocalTrack = vm::removeLocalTrack,
                onToggleFavorite = vm::toggleFavorite,
                onOpenPlaylistDetail = vm::openPlaylistDetail,
                onRenamePlaylist = vm::renamePlaylist,
                onAddTrackToPlaylist = vm::addTrackToPlaylist,
                onRemoveTrackFromPlaylist = vm::removeTrackFromPlaylist,
                onEnqueueNext = vm::enqueueNext,
                onCreatePlaylist = { vm.createPlaylist(it) },
                onDeletePlaylist = vm::deletePlaylist,
                onInteraction = vm::touchPanelInteraction
            )
        }

        // 4. TOP-RIGHT FLOATING FIXED-HEIGHT 5-TAB SETTINGS CARD (Animated slide-in)
        AnimatedVisibility(
            visible = state.settingsOpen && !state.pureMode && !state.dockHidden,
            enter = fadeIn(tween(220)) + slideInHorizontally(initialOffsetX = { it / 4 }) + scaleIn(initialScale = 0.96f),
            exit = fadeOut(tween(180)) + slideOutHorizontally(targetOffsetX = { it / 4 }) + scaleOut(targetScale = 0.96f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(end = 18.dp, top = 66.dp)
        ) {
            FloatingSettingsCard(
                state = state,
                accentColor = accentColor,
                onClose = vm::closeSettings,
                onUpdateSettings = vm::updateSettings,
                onRefreshCatalog = { vm.refreshCatalog(forceNetwork = true, silent = false) },
                onClearCache = vm::clearAutoCache,
                onOpenDownloads = vm::openDownloadsFromSettings,
                onCheckUpdate = { vm.checkForUpdate(silent = false) },
                onToast = vm::showToast
            )
        }

        // 5. SONG DETAIL SHEET & ARTIST DETAIL SHEET (Animated modal entrance)
        AnimatedVisibility(
            visible = state.songDetailTrack != null,
            enter = fadeIn(tween(220)) + scaleIn(initialScale = 0.94f, animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMedium)),
            exit = fadeOut(tween(160)) + scaleOut(targetScale = 0.96f)
        ) {
            state.songDetailTrack?.let { detailTrack ->
                SongDetailSheet(
                    track = detailTrack,
                    state = state,
                    accentColor = accentColor,
                    onDismiss = { vm.openSongDetail(null) },
                    onTogglePlayTrack = { t ->
                        if (state.activeTrack?.id == t.id) vm.togglePlayMain()
                        else vm.playFromList(listOf(t), 0, null)
                    },
                    onEnqueueNext = vm::enqueueNext,
                    onPlayAlbumList = { list, idx -> vm.playFromList(list, idx, detailTrack.album.ifBlank { null }) },
                    onToggleFavorite = vm::toggleFavorite,
                    onPickPlaylist = vm::openPlaylistPicker,
                    onDownload = vm::downloadCurrentOffline,
                    onOpenArtist = { artist -> vm.openArtistDetail(artist) }
                )
            }
        }

        AnimatedVisibility(
            visible = state.artistDetailName != null,
            enter = fadeIn(tween(220)) + scaleIn(initialScale = 0.94f, animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMedium)),
            exit = fadeOut(tween(160)) + scaleOut(targetScale = 0.96f)
        ) {
            state.artistDetailName?.let { artist ->
                ArtistDetailSheet(
                    artistName = artist,
                    state = state,
                    accentColor = accentColor,
                    onDismiss = { vm.openArtistDetail(null) },
                    onPlayTracks = { list, idx -> vm.playFromList(list, idx, artist) },
                    onEnqueueNext = vm::enqueueNext,
                    onOpenSongDetail = { t -> vm.openSongDetail(t) },
                    onToggleFavorite = vm::toggleFavorite,
                    onPickPlaylist = vm::openPlaylistPicker
                )
            }
        }

        // 5.5 PERSONAL RADAR SHEET (Habit-weighted infinite recommendation + category ratio sliders)
        AnimatedVisibility(
            visible = state.personalRadarOpen,
            enter = fadeIn(tween(220)) + scaleIn(initialScale = 0.94f, animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMedium)),
            exit = fadeOut(tween(160)) + scaleOut(targetScale = 0.96f)
        ) {
            PersonalRadarSheet(
                state = state,
                accentColor = accentColor,
                onDismiss = vm::closePersonalRadar,
                onPlayAt = { vm.playFromPersonalRadar(it) },
                onEnqueueNext = vm::enqueueNext,
                onOpenSongDetail = { t -> vm.openSongDetail(t) },
                onToggleFavorite = vm::toggleFavorite,
                onPickPlaylist = vm::openPlaylistPicker,
                onLoadMore = { vm.loadMorePersonalRadar() },
                onRefresh = vm::refreshPersonalRadar,
                onUpdateWeight = vm::updateTasteWeight,
                onApplyPreset = vm::applyTastePreset
            )
        }

        // 6. ADD-TO-PLAYLIST & AUTH MODALS (Animated)
        AnimatedVisibility(
            visible = state.playlistPickTrack != null,
            enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.94f),
            exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.96f)
        ) {
            state.playlistPickTrack?.let { pick ->
                PlaylistPickerDialog(
                    track = pick,
                    state = state,
                    onDismiss = { vm.openPlaylistPicker(null) },
                    onAdd = vm::addTrackToPlaylist,
                    onCreateAndAdd = { name, tid ->
                        val pl = vm.createPlaylist(name)
                        vm.addTrackToPlaylist(pl.id, tid)
                    }
                )
            }
        }

        val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) vm.updateUserAvatar(uri)
        }

        AnimatedVisibility(
            visible = state.authOpen,
            enter = fadeIn(tween(200)) + scaleIn(initialScale = 0.94f),
            exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.96f)
        ) {
            AuthDialog(
                state = state,
                accentColor = accentColor,
                onDismiss = vm::closeAuth,
                onLogin = vm::login,
                onRegister = vm::register,
                onPickAvatar = { avatarPicker.launch("image/*") },
                onLogout = vm::logout
            )
        }

        // 7. FLOATING GLASS TOAST (Animated pop-in/out)
        AnimatedVisibility(
            visible = state.toast.isNotEmpty(),
            enter = fadeIn(tween(180)) + slideInVertically(initialOffsetY = { -it / 2 }) + scaleIn(initialScale = 0.92f),
            exit = fadeOut(tween(160)) + slideOutVertically(targetOffsetY = { -it / 2 }),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 64.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color(0xE6101624),
                border = BorderStroke(1.dp, Color(0x30FFFFFF)),
                shadowElevation = 16.dp
            ) {
                Text(
                    text = state.toast,
                    color = Color.White,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }
    }
}
