package icu.xinbio.xipo.music

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.drawable.BitmapDrawable
import android.media.ExifInterface
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import icu.xinbio.xipo.music.audio.XipoAudioCore
import icu.xinbio.xipo.music.data.AppStateStore
import icu.xinbio.xipo.music.data.AudioCacheManager
import icu.xinbio.xipo.music.data.AvatarFetch
import icu.xinbio.xipo.music.data.CatalogRepository
import icu.xinbio.xipo.music.data.LyricsParser
import icu.xinbio.xipo.music.data.MusicCategory
import icu.xinbio.xipo.music.data.NativeAuthRepository
import icu.xinbio.xipo.music.data.NativeReleaseRepository
import icu.xinbio.xipo.music.data.PersonalRecommender
import icu.xinbio.xipo.music.data.SearchEngine
import icu.xinbio.xipo.music.data.TasteMixWeights
import icu.xinbio.xipo.music.data.TrackAnalyticsEngine
import icu.xinbio.xipo.music.data.UpdateInfo
import icu.xinbio.xipo.music.gl.StagePalette
import icu.xinbio.xipo.music.model.AppSettings
import icu.xinbio.xipo.music.model.CacheStats
import icu.xinbio.xipo.music.model.CatalogSourceMode
import icu.xinbio.xipo.music.model.HistoryEntry
import icu.xinbio.xipo.music.model.ParsedLyrics
import icu.xinbio.xipo.music.model.PlaybackSnapshot
import icu.xinbio.xipo.music.model.Playlist
import icu.xinbio.xipo.music.model.RepeatMode
import icu.xinbio.xipo.music.model.Track
import icu.xinbio.xipo.music.model.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

enum class ListPanelTab(val label: String) {
    QUEUE("当前队列"),
    PLAYLISTS("我的歌单"),
    LIKES("我喜欢"),
    DOWNLOADS("离线下载"),
    RECENT("最近播放")
}

data class XipoUiState(
    val settings: AppSettings = AppSettings(),
    val tracks: List<Track> = emptyList(),
    val rawFileCount: Int = 0,
    val catalogLabel: String = "正在连接曲库…",
    val queueIds: List<String> = emptyList(),
    val queueIndex: Int = -1,
    val queueSourceName: String? = null,
    val shuffleOrder: List<Int> = emptyList(),
    val playback: PlaybackSnapshot = PlaybackSnapshot(),
    val lyrics: ParsedLyrics = ParsedLyrics(),
    val favorites: Set<String> = emptySet(),
    val playlists: List<Playlist> = emptyList(),
    val history: List<HistoryEntry> = emptyList(),
    val searchHistory: List<String> = emptyList(),
    val searchQuery: String = "",
    val searchResults: List<Track> = emptyList(),
    val searchFocused: Boolean = false,
    val cacheStats: CacheStats = CacheStats(),
    val todayListenSec: Int = 0,
    val todayTracksPlayed: Int = 0,
    val showHome: Boolean = true,
    val showStageLyrics: Boolean = true,
    val pureMode: Boolean = false,
    val dockHidden: Boolean = false,
    val lyricsPopOpen: Boolean = false,
    val volumePopOpen: Boolean = false,
    val qualityPopOpen: Boolean = false,
    val panelOpen: Boolean = false,
    val panelTab: ListPanelTab = ListPanelTab.QUEUE,
    val panelPinned: Boolean = false,
    val panelInteractionTick: Long = 0L,
    val settingsOpen: Boolean = false,
    val authOpen: Boolean = false,
    val authConfigured: Boolean = false,
    val user: UserProfile? = null,
    val userAvatarPath: String? = null,
    val userAvatarVersion: Long = 0L,
    val isOnline: Boolean = true,
    val cloudSyncing: Boolean = false,
    val cloudSyncStatus: String = "已开启",
    val songDetailTrack: Track? = null,
    val artistDetailName: String? = null,
    val playlistDetailId: String? = null,
    val personalRadarOpen: Boolean = false,
    val personalRadarIds: List<String> = emptyList(),
    val tasteAutoMode: Boolean = true,
    val tasteMix: TasteMixWeights = TasteMixWeights(),
    val inPersonalRadioQueue: Boolean = false,
    val updateStatus: String = "已是最新版本",
    val updateInfo: UpdateInfo? = null,
    val updateProgressPct: Int = -1,
    val playlistPickTrack: Track? = null,
    val activeCoverBitmap: Bitmap? = null,
    val stagePalette: StagePalette = StagePalette(),
    val cameraResetTick: Int = 0,
    val toast: String = ""
) {
    val trackMap: Map<String, Track> get() = tracks.associateBy { it.id }
    val queueTracks: List<Track>
        get() {
            val map = trackMap
            return queueIds.mapNotNull { map[it] }
        }
    val activeTrack: Track?
        get() = queueTracks.getOrNull(queueIndex)
    val effectiveRepeatMode: RepeatMode
        get() = if (inPersonalRadioQueue && settings.repeatMode == RepeatMode.SHUFFLE) {
            RepeatMode.SEQUENCE
        } else settings.repeatMode
    val upNextTrack: Track?
        get() {
            val list = queueTracks
            if (list.isEmpty()) return null
            return when (effectiveRepeatMode) {
                RepeatMode.ONE -> activeTrack
                RepeatMode.SHUFFLE -> {
                    if (shuffleOrder.size == list.size) {
                        val pos = shuffleOrder.indexOf(queueIndex)
                        val nextIdx = if (pos >= 0) shuffleOrder[(pos + 1) % shuffleOrder.size] else shuffleOrder.first()
                        list.getOrNull(nextIdx)
                    } else list.getOrNull((queueIndex + 1) % list.size)
                }
                RepeatMode.SEQUENCE -> list.getOrNull((queueIndex + 1) % list.size)
            }
        }
    val personalRadarTracks: List<Track>
        get() {
            val map = trackMap
            return personalRadarIds.mapNotNull { map[it] }
        }
}

class XipoViewModel(application: Application) : AndroidViewModel(application) {
    private val appCtx = application.applicationContext
    private val store = AppStateStore(appCtx)
    private val catalogRepo = CatalogRepository(appCtx)
    private val cacheMgr = AudioCacheManager(appCtx)
    private val authRepo = NativeAuthRepository(appCtx)
    private val analytics = TrackAnalyticsEngine(appCtx)
    private val releaseRepo = NativeReleaseRepository(appCtx)
    private val searchEngine = SearchEngine()
    private val imageLoader = icu.xinbio.xipo.music.data.CoverImageCache.getLoader(appCtx)

    private val _ui = MutableStateFlow(
        authRepo.currentProfile().let { profile ->
            val savedQ = store.loadQueue()
            XipoUiState(
                settings = store.loadSettings(),
                queueIds = savedQ.ids,
                queueIndex = savedQ.index,
                queueSourceName = savedQ.sourceName,
                inPersonalRadioQueue = savedQ.personalRadio,
                personalRadarIds = savedQ.radarIds,
                favorites = store.loadFavorites().toSet(),
                playlists = store.loadPlaylists(),
                history = store.loadHistory(),
                searchHistory = store.loadSearchHistory(),
                cacheStats = cacheMgr.stats(),
                authConfigured = authRepo.isConfigured(),
                user = profile,
                userAvatarPath = existingAvatarPath(profile?.uid),
                isOnline = checkNetworkOnline(),
                tasteAutoMode = store.loadTasteAutoMode(),
                tasteMix = store.loadTasteMix()
            )
        }
    )
    val ui: StateFlow<XipoUiState> = _ui.asStateFlow()

    private var toastJob: Job? = null
    private var warmJob: Job? = null
    private var coverWarmJob: Job? = null
    private var radarLoadingMore = false
    private var lastLoadedTrackId: String? = null
    private var sessionTrack: Track? = null
    private var sessionListenedMs: Long = 0L
    private var lastSyncAtMs: Long = 0L
    private var lastMeRefreshAtMs: Long = 0L
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    private fun buildShuffleOrder(size: Int, anchorIndex: Int): List<Int> {
        if (size <= 0) return emptyList()
        val anchor = anchorIndex.coerceIn(0, size - 1)
        val rest = (0 until size).filter { it != anchor }.shuffled(Random)
        return listOf(anchor) + rest
    }

    private fun persistQueueState(st: XipoUiState = _ui.value) {
        store.saveQueue(
            AppStateStore.SavedQueue(
                ids = st.queueIds,
                index = st.queueIndex,
                sourceName = st.queueSourceName,
                personalRadio = st.inPersonalRadioQueue,
                radarIds = st.personalRadarIds
            )
        )
    }

    private fun avatarFileFor(uid: String): File {
        val dir = File(appCtx.filesDir, "avatars").apply { mkdirs() }
        val safe = uid.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return File(dir, "$safe.jpg")
    }

    private fun existingAvatarPath(uid: String?): String? {
        if (uid.isNullOrBlank()) return null
        val f = avatarFileFor(uid)
        return if (f.isFile && f.length() > 100L) f.absolutePath else null
    }

    private fun checkNetworkOnline(): Boolean = runCatching {
        val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return@runCatching false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(true)

    init {
        val initSettings = _ui.value.settings
        cacheMgr.maxCacheBytes = initSettings.cacheMaxBytes
        analytics.switchAccount(_ui.value.user?.uid)
        cacheMgr.retentionScoreProvider = { sha256 ->
            val st = _ui.value
            val t = st.tracks.firstOrNull { it.sha256.equals(sha256, ignoreCase = true) }
            if (t == null) 0.0 else {
                val isFav = st.favorites.contains(t.id)
                val inPl = st.playlists.any { pl -> pl.trackIds.contains(t.id) }
                analytics.retentionScoreFor(t.id, isFavorite = isFav, inPlaylist = inPl)
            }
        }
        XipoAudioCore.getOrCreatePlayer(appCtx)
        XipoAudioCore.setVolume(initSettings.volume)
        XipoAudioCore.setEnhanceMode(initSettings.audioEnhance)
        XipoAudioCore.setCallbacks(
            onEnded = { onTrackEnded() },
            onNext = { playNext() },
            onPrev = { playPrev() }
        )

        // Observe Media3 playback state
        viewModelScope.launch {
            XipoAudioCore.snapshot.collect { snap ->
                _ui.update { it.copy(playback = snap) }
            }
        }

        // Daily listen timer + active-track session listen accumulator for smart LFU-DA analytics
        viewModelScope.launch {
            while (true) {
                delay(1000L)
                if (_ui.value.playback.playing) {
                    sessionListenedMs += 1000L
                    _ui.update { it.copy(todayListenSec = it.todayListenSec + 1) }
                }
            }
        }

        // Automatic background sync whenever device is online
        runCatching {
            val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    _ui.update { it.copy(isOnline = true) }
                    if (_ui.value.user != null) {
                        syncProfileAndAvatar(force = true)
                        syncCloudNow()
                    }
                }
                override fun onLost(network: Network) {
                    val online = checkNetworkOnline()
                    _ui.update { it.copy(isOnline = online) }
                }
            }
            cm.registerDefaultNetworkCallback(cb)
            networkCallback = cb
        }

        refreshCatalog(forceNetwork = false, silent = true)
        if (_ui.value.user != null) {
            syncProfileAndAvatar(force = true)
            syncCloudNow()
        }
        if (initSettings.autoCheckUpdate) {
            checkForUpdate(silent = true)
        }
    }

    override fun onCleared() {
        super.onCleared()
        networkCallback?.let { cb ->
            runCatching {
                val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                cm.unregisterNetworkCallback(cb)
            }
        }
        networkCallback = null
    }

    fun onAppResumed() {
        val online = checkNetworkOnline()
        _ui.update { it.copy(isOnline = online) }
        if (online && _ui.value.user != null) {
            if (System.currentTimeMillis() - lastMeRefreshAtMs > 15_000L) {
                syncProfileAndAvatar(force = false)
            }
            if (System.currentTimeMillis() - lastSyncAtMs > 60_000L) {
                syncCloudNow()
            }
        }
    }

    fun showToast(msg: String) {
        _ui.update { it.copy(toast = msg) }
        toastJob?.cancel()
        toastJob = viewModelScope.launch {
            delay(2200L)
            _ui.update { it.copy(toast = "") }
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val next = transform(_ui.value.settings)
        store.saveSettings(next)
        XipoAudioCore.setVolume(next.volume)
        XipoAudioCore.setEnhanceMode(next.audioEnhance)
        if (next.cacheMaxBytes != cacheMgr.maxCacheBytes) {
            cacheMgr.trimCache(next.cacheMaxBytes)
        }
        val sourceChanged =
            next.sourceMode != _ui.value.settings.sourceMode ||
                next.customCatalogUrl != _ui.value.settings.customCatalogUrl
        _ui.update {
            it.copy(
                settings = next,
                cacheStats = cacheMgr.stats(),
                showHome = if (next.stageMode != it.settings.stageMode) false else it.showHome
            )
        }
        if (sourceChanged) {
            refreshCatalog(forceNetwork = true, silent = false)
        }
    }

    fun refreshCatalog(forceNetwork: Boolean = true, silent: Boolean = false) {
        val s = _ui.value.settings
        viewModelScope.launch {
            val result = catalogRepo.loadCatalog(s.sourceMode, s.customCatalogUrl, forceNetwork)
            withContext(Dispatchers.Default) {
                searchEngine.buildIndex(result.tracks)
            }
            val validIds = result.tracks.map { it.id }.toHashSet()
            val curState = _ui.value
            val preservedQueue = curState.queueIds.filter { it in validIds }.distinct()
            val preservedRadar = curState.personalRadarIds.filter { it in validIds }.distinct()
            // Only generate an auto-recommended list when none exists (never regenerate a non-empty list!)
            val seededRadar = withContext(Dispatchers.Default) {
                val effMix = if (curState.tasteAutoMode) {
                    PersonalRecommender.inferAutoMix(result.tracks, curState.favorites, curState.history, curState.playlists)
                } else curState.tasteMix
                if (preservedRadar.isNotEmpty()) {
                    effMix to preservedRadar
                } else {
                    val batch = PersonalRecommender.nextBatch(
                        catalog = result.tracks,
                        favorites = curState.favorites,
                        history = curState.history,
                        playlists = curState.playlists,
                        mix = effMix,
                        excludeIds = emptySet(),
                        batchSize = 30
                    )
                    effMix to batch.map { it.id }.distinct()
                }
            }
            _ui.update { st ->
                val finalQueue = if (preservedQueue.isNotEmpty()) preservedQueue
                else if (result.tracks.isNotEmpty()) seededRadar.second.ifEmpty { result.tracks.take(30).map { it.id } }
                else emptyList()
                val finalIdx = if (finalQueue.isEmpty()) -1 else st.queueIndex.coerceIn(0, finalQueue.lastIndex)
                val finalInRadio = if (preservedQueue.isNotEmpty()) st.inPersonalRadioQueue else finalQueue.isNotEmpty()
                val finalSource = if (preservedQueue.isNotEmpty()) st.queueSourceName else if (finalInRadio) "私人推荐" else null
                val finalShuffle = if (st.shuffleOrder.size == finalQueue.size) st.shuffleOrder else buildShuffleOrder(finalQueue.size, finalIdx)
                st.copy(
                    tracks = result.tracks,
                    rawFileCount = result.rawFileCount,
                    catalogLabel = result.sourceLabel,
                    queueIds = finalQueue,
                    queueIndex = finalIdx,
                    queueSourceName = finalSource,
                    inPersonalRadioQueue = finalInRadio,
                    shuffleOrder = finalShuffle,
                    tasteMix = if (st.tasteAutoMode) seededRadar.first else st.tasteMix,
                    personalRadarIds = seededRadar.second
                )
            }
            persistQueueState()
            if (!silent) {
                showToast("已载入 ${result.tracks.size} 首曲目（${result.sourceLabel}）")
            }
            _ui.value.activeTrack?.let { loadTrackVisualAndLyrics(it) }
            warmHomeAndPlaylistCovers()

            // Stale-while-revalidate: if cold start served cached disk catalog, silently refresh from B2
            // in the background so newly added tracks & word-by-word lyrics metadata take effect automatically.
            if (!forceNetwork && result.fromCache && s.sourceMode != CatalogSourceMode.DEMO && checkNetworkOnline()) {
                val fresh = catalogRepo.loadCatalog(s.sourceMode, s.customCatalogUrl, forceNetwork = true)
                if (fresh.isLiveBucket && fresh.tracks.isNotEmpty() && !fresh.fromCache) {
                    withContext(Dispatchers.Default) {
                        searchEngine.buildIndex(fresh.tracks)
                    }
                    val prevActiveWordUrl = _ui.value.activeTrack?.wordLyricsUrl.orEmpty()
                    _ui.update { st ->
                        st.copy(
                            tracks = fresh.tracks,
                            rawFileCount = fresh.rawFileCount,
                            catalogLabel = fresh.sourceLabel
                        )
                    }
                    val nextActive = _ui.value.activeTrack
                    if (nextActive != null && nextActive.wordLyricsUrl != prevActiveWordUrl) {
                        loadTrackVisualAndLyrics(nextActive)
                    }
                }
            }
        }
    }

    fun setSearchQuery(q: String) {
        _ui.update { it.copy(searchQuery = q) }
        viewModelScope.launch(Dispatchers.Default) {
            val res = if (q.isBlank()) emptyList() else searchEngine.search(q, 80)
            _ui.update { it.copy(searchResults = res) }
        }
    }

    fun setSearchFocused(focused: Boolean) {
        _ui.update {
            it.copy(
                searchFocused = focused,
                lyricsPopOpen = if (focused) false else it.lyricsPopOpen,
                volumePopOpen = if (focused) false else it.volumePopOpen,
                qualityPopOpen = if (focused) false else it.qualityPopOpen
            )
        }
    }

    fun commitSearchTerm(term: String) {
        val clean = term.trim()
        if (clean.isEmpty()) return
        val next = (listOf(clean) + _ui.value.searchHistory.filter { it != clean }).take(16)
        store.saveSearchHistory(next)
        _ui.update { it.copy(searchHistory = next) }
    }

    fun clearSearchHistory() {
        store.saveSearchHistory(emptyList())
        _ui.update { it.copy(searchHistory = emptyList()) }
    }

    fun playFromList(list: List<Track>, startIndex: Int = 0, sourceName: String? = null) {
        if (list.isEmpty()) return
        val targetId = list.getOrNull(startIndex.coerceIn(0, list.lastIndex))?.id
        val deduped = list.distinctBy { it.id }
        val idx = deduped.indexOfFirst { it.id == targetId }.coerceAtLeast(0)
        val ids = deduped.map { it.id }
        val cleanSource = sourceName?.trim()?.ifBlank { null }
        _ui.update {
            it.copy(
                queueIds = ids,
                queueIndex = idx,
                queueSourceName = cleanSource,
                shuffleOrder = buildShuffleOrder(ids.size, idx),
                inPersonalRadioQueue = false,
                searchFocused = false
            )
        }
        persistQueueState()
        startPlayback(deduped[idx])
    }

    fun openPersonalRadar() {
        _ui.update {
            it.copy(
                personalRadarOpen = true,
                songDetailTrack = null,
                artistDetailName = null,
                searchFocused = false,
                lyricsPopOpen = false,
                volumePopOpen = false
            )
        }
        if (_ui.value.personalRadarIds.isEmpty() && _ui.value.tracks.isNotEmpty()) {
            refreshPersonalRadar()
        }
    }

    fun closePersonalRadar() = _ui.update { it.copy(personalRadarOpen = false) }

    fun refreshPersonalRadar() {
        val st = _ui.value
        if (st.tracks.isEmpty()) return
        viewModelScope.launch(Dispatchers.Default) {
            val effMix = if (st.tasteAutoMode) {
                PersonalRecommender.inferAutoMix(st.tracks, st.favorites, st.history, st.playlists)
            } else st.tasteMix
            val batch = PersonalRecommender.nextBatch(
                catalog = st.tracks,
                favorites = st.favorites,
                history = st.history,
                playlists = st.playlists,
                mix = effMix,
                excludeIds = emptySet(),
                batchSize = 30
            )
            val newIds = batch.map { it.id }.distinct()
            _ui.update {
                it.copy(
                    tasteMix = if (it.tasteAutoMode) effMix else it.tasteMix,
                    personalRadarIds = newIds
                )
            }
            persistQueueState()
        }
    }

    fun loadMorePersonalRadar(autoAdvanceAfter: Boolean = false) {
        val st = _ui.value
        if (radarLoadingMore || st.tracks.isEmpty()) return
        val existingSet = (st.personalRadarIds + st.queueIds).toHashSet()
        if (existingSet.size >= st.tracks.size) {
            if (autoAdvanceAfter && st.queueTracks.isNotEmpty()) {
                _ui.update { it.copy(queueIndex = 0) }
                persistQueueState()
                startPlayback(st.queueTracks[0])
            }
            return
        }
        radarLoadingMore = true
        viewModelScope.launch {
            try {
                val more = withContext(Dispatchers.Default) {
                    val cur = _ui.value
                    val effMix = if (cur.tasteAutoMode) {
                        PersonalRecommender.inferAutoMix(cur.tracks, cur.favorites, cur.history, cur.playlists)
                    } else cur.tasteMix
                    PersonalRecommender.nextBatch(
                        catalog = cur.tracks,
                        favorites = cur.favorites,
                        history = cur.history,
                        playlists = cur.playlists,
                        mix = effMix,
                        excludeIds = (cur.personalRadarIds + cur.queueIds).toHashSet(),
                        batchSize = 20
                    )
                }
                if (more.isNotEmpty()) {
                    val curIds = _ui.value.queueIds.toHashSet()
                    val curRadarSet = _ui.value.personalRadarIds.toHashSet()
                    val addRadar = more.map { it.id }.filter { it !in curRadarSet }.distinct()
                    val addQueue = more.map { it.id }.filter { it !in curIds }.distinct()
                    val firstNewIdx = _ui.value.queueIds.size
                    _ui.update { cur ->
                        val nextRadar = cur.personalRadarIds + addRadar
                        val nextQueue = if (cur.inPersonalRadioQueue) cur.queueIds + addQueue else cur.queueIds
                        cur.copy(personalRadarIds = nextRadar, queueIds = nextQueue)
                    }
                    persistQueueState()
                    if (autoAdvanceAfter && addQueue.isNotEmpty()) {
                        val nextTrack = _ui.value.queueTracks.getOrNull(firstNewIdx)
                        if (nextTrack != null) {
                            _ui.update { it.copy(queueIndex = firstNewIdx) }
                            persistQueueState()
                            startPlayback(nextTrack)
                        }
                    }
                }
            } finally {
                radarLoadingMore = false
            }
        }
    }

    fun updateTasteWeight(category: MusicCategory, value: Float) {
        val nextMix = _ui.value.tasteMix.withWeight(category, value)
        store.saveTasteAutoMode(false)
        store.saveTasteMix(nextMix)
        _ui.update { it.copy(tasteAutoMode = false, tasteMix = nextMix) }
        refreshPersonalRadar()
    }

    fun applyTastePreset(auto: Boolean, customMix: TasteMixWeights? = null) {
        val st = _ui.value
        val nextMix = if (auto) {
            PersonalRecommender.inferAutoMix(st.tracks, st.favorites, st.history, st.playlists)
        } else (customMix ?: st.tasteMix)
        store.saveTasteAutoMode(auto)
        store.saveTasteMix(nextMix)
        _ui.update { it.copy(tasteAutoMode = auto, tasteMix = nextMix) }
        refreshPersonalRadar()
    }

    fun playFromPersonalRadar(startIndex: Int = 0, fromShortcut: Boolean = false) {
        val st = _ui.value
        // If already playing a non-empty auto-recommended queue and user taps the shortcut again, DO NOT regenerate!
        if (fromShortcut && st.inPersonalRadioQueue && st.queueTracks.isNotEmpty()) {
            val active = st.activeTrack ?: st.queueTracks.first()
            if (lastLoadedTrackId != active.id || !st.playback.playing) {
                startPlayback(active)
            }
            return
        }
        val list = st.personalRadarTracks.distinctBy { it.id }
        if (list.isEmpty()) {
            if (st.tracks.isNotEmpty()) {
                viewModelScope.launch {
                    val effMix = withContext(Dispatchers.Default) {
                        if (st.tasteAutoMode) PersonalRecommender.inferAutoMix(st.tracks, st.favorites, st.history, st.playlists)
                        else st.tasteMix
                    }
                    val batch = withContext(Dispatchers.Default) {
                        PersonalRecommender.nextBatch(
                            catalog = st.tracks,
                            favorites = st.favorites,
                            history = st.history,
                            playlists = st.playlists,
                            mix = effMix,
                            excludeIds = emptySet(),
                            batchSize = 30
                        ).distinctBy { it.id }
                    }
                    if (batch.isNotEmpty()) {
                        val ids = batch.map { it.id }
                        if (_ui.value.settings.repeatMode == RepeatMode.SHUFFLE) {
                            updateSettings { it.copy(repeatMode = RepeatMode.SEQUENCE) }
                        }
                        _ui.update {
                            it.copy(
                                personalRadarIds = ids,
                                queueIds = ids,
                                queueIndex = 0,
                                queueSourceName = "私人推荐",
                                inPersonalRadioQueue = true,
                                searchFocused = false
                            )
                        }
                        persistQueueState()
                        startPlayback(batch[0])
                    }
                }
            }
            return
        }
        // Auto-recommend only allows SEQUENCE or ONE (already randomized by engine)
        if (st.settings.repeatMode == RepeatMode.SHUFFLE) {
            updateSettings { it.copy(repeatMode = RepeatMode.SEQUENCE) }
        }
        val idx = startIndex.coerceIn(0, list.lastIndex)
        val ids = list.map { it.id }
        _ui.update {
            it.copy(
                queueIds = ids,
                queueIndex = idx,
                queueSourceName = "私人推荐",
                inPersonalRadioQueue = true,
                searchFocused = false
            )
        }
        persistQueueState()
        startPlayback(list[idx])
    }

    fun jumpQueue(index: Int) {
        val list = _ui.value.queueTracks
        if (index !in list.indices) return
        _ui.update { st ->
            val nextShuffle = if (st.effectiveRepeatMode == RepeatMode.SHUFFLE) {
                buildShuffleOrder(list.size, index)
            } else st.shuffleOrder
            st.copy(queueIndex = index, shuffleOrder = nextShuffle)
        }
        persistQueueState()
        startPlayback(list[index])
    }

    fun removeFromQueue(index: Int) {
        _ui.update { st ->
            if (index !in st.queueIds.indices) return@update st
            val nextIds = st.queueIds.toMutableList().apply { removeAt(index) }
            val nextIdx = when {
                nextIds.isEmpty() -> -1
                index < st.queueIndex -> st.queueIndex - 1
                else -> st.queueIndex.coerceAtMost(nextIds.lastIndex)
            }
            st.copy(
                queueIds = nextIds,
                queueIndex = nextIdx,
                queueSourceName = if (nextIds.isEmpty()) null else st.queueSourceName,
                inPersonalRadioQueue = if (nextIds.isEmpty()) false else st.inPersonalRadioQueue,
                shuffleOrder = buildShuffleOrder(nextIds.size, nextIdx)
            )
        }
        persistQueueState()
    }

    fun clearQueue() {
        XipoAudioCore.getOrCreatePlayer(appCtx).pause()
        warmJob?.cancel()
        lastLoadedTrackId = null
        _ui.update {
            it.copy(
                queueIds = emptyList(),
                queueIndex = -1,
                queueSourceName = null,
                shuffleOrder = emptyList(),
                inPersonalRadioQueue = false,
                personalRadarIds = emptyList()
            )
        }
        persistQueueState()
        showToast("已清空队列")
    }

    fun clearRecentHistory() {
        store.saveHistory(emptyList())
        _ui.update { it.copy(history = emptyList()) }
        showToast("已清空最近播放")
    }

    fun enqueueNext(track: Track) {
        _ui.update { st ->
            val list = st.queueIds.toMutableList()
            val existingIdx = list.indexOf(track.id)
            var curIdx = st.queueIndex
            if (existingIdx >= 0 && existingIdx != curIdx) {
                list.removeAt(existingIdx)
                if (existingIdx < curIdx) curIdx -= 1
            }
            if (existingIdx != curIdx) {
                val insertAt = (curIdx + 1).coerceIn(0, list.size)
                list.add(insertAt, track.id)
            }
            val nextIdx = if (curIdx < 0) 0 else curIdx
            st.copy(
                queueIds = list,
                queueIndex = nextIdx,
                shuffleOrder = buildShuffleOrder(list.size, nextIdx)
            )
        }
        persistQueueState()
        showToast("已加入下一首：${track.title}")
    }

    fun togglePlayMain() {
        val st = _ui.value
        val active = st.activeTrack
        if (active == null) {
            if (st.tracks.isNotEmpty()) {
                _ui.update { it.copy(showHome = false, searchFocused = false, lyricsPopOpen = false, volumePopOpen = false, qualityPopOpen = false) }
                playFromPersonalRadar(0)
            }
            return
        }
        val willPlay = lastLoadedTrackId != active.id || !st.playback.playing
        if (lastLoadedTrackId != active.id) {
            startPlayback(active)
        } else {
            XipoAudioCore.togglePlayPause(appCtx)
        }
        if (willPlay && st.showHome) {
            _ui.update { it.copy(showHome = false, searchFocused = false, lyricsPopOpen = false, volumePopOpen = false, qualityPopOpen = false) }
        }
    }

    fun playNext() {
        val st = _ui.value
        val list = st.queueTracks
        if (list.isEmpty()) return

        // In auto-recommended queue, reaching the end appends a fresh batch and advances into it!
        if (st.inPersonalRadioQueue && st.queueIndex >= list.lastIndex) {
            loadMorePersonalRadar(autoAdvanceAfter = true)
            return
        }

        val nextIdx = when (st.effectiveRepeatMode) {
            RepeatMode.SHUFFLE -> {
                val order = if (st.shuffleOrder.size == list.size) st.shuffleOrder else buildShuffleOrder(list.size, st.queueIndex)
                val pos = order.indexOf(st.queueIndex)
                val target = if (pos >= 0 && pos + 1 < order.size) {
                    order[pos + 1]
                } else {
                    // Completed full shuffle cycle: reshuffle avoiding immediate repeat
                    val fresh = buildShuffleOrder(list.size, st.queueIndex)
                    _ui.update { it.copy(shuffleOrder = fresh) }
                    if (fresh.size > 1) fresh[1] else fresh[0]
                }
                if (st.shuffleOrder.size != list.size) {
                    _ui.update { it.copy(shuffleOrder = order) }
                }
                target
            }
            else -> (st.queueIndex + 1) % list.size
        }
        _ui.update { it.copy(queueIndex = nextIdx) }
        persistQueueState()
        startPlayback(list[nextIdx])
    }

    fun playPrev() {
        val st = _ui.value
        val list = st.queueTracks
        if (list.isEmpty()) return
        if (st.playback.currentTimeSec > 4.0) {
            XipoAudioCore.seekToSec(0.0)
            return
        }
        val prevIdx = when (st.effectiveRepeatMode) {
            RepeatMode.SHUFFLE -> {
                val order = if (st.shuffleOrder.size == list.size) st.shuffleOrder else buildShuffleOrder(list.size, st.queueIndex)
                val pos = order.indexOf(st.queueIndex)
                if (pos > 0) order[pos - 1] else order.last()
            }
            else -> if (st.queueIndex <= 0) list.lastIndex else st.queueIndex - 1
        }
        _ui.update { it.copy(queueIndex = prevIdx) }
        persistQueueState()
        startPlayback(list[prevIdx])
    }

    private fun flushPlaybackSession(completed: Boolean, skipped: Boolean) {
        val prev = sessionTrack ?: return
        val listened = sessionListenedMs
        sessionTrack = null
        sessionListenedMs = 0L
        if (listened < 1500L && !completed) return
        val durMs = (prev.durationSec * 1000.0).toLong().coerceAtLeast(0L)
        analytics.recordPlaySession(
            track = prev,
            listenedMs = if (completed && durMs > listened) durMs else listened,
            durationMs = durMs,
            completed = completed,
            skipped = skipped
        )
        if (_ui.value.user != null && checkNetworkOnline()) {
            viewModelScope.launch(Dispatchers.IO) {
                flushPendingAnalyticsLocked()
            }
        }
    }

    private suspend fun flushPendingAnalyticsLocked() {
        val (ids, arr) = analytics.peekPendingBatch(50)
        if (ids.isEmpty()) return
        runCatching {
            if (authRepo.pushAnalyticsEvents(arr)) {
                analytics.ackPendingEvents(ids.toSet())
            }
        }
    }

    private fun onTrackEnded() {
        flushPlaybackSession(completed = true, skipped = false)
        val st = _ui.value
        if (st.effectiveRepeatMode == RepeatMode.ONE) {
            st.activeTrack?.let { startPlayback(it) }
        } else {
            playNext()
        }
    }

    fun seekToSec(sec: Double) {
        XipoAudioCore.seekToSec(sec)
    }

    fun cycleRepeatMode() {
        val st = _ui.value
        val cur = st.effectiveRepeatMode
        val next = if (st.inPersonalRadioQueue) {
            // Auto-recommend is already randomized; only SEQUENCE <-> ONE
            if (cur == RepeatMode.ONE) RepeatMode.SEQUENCE else RepeatMode.ONE
        } else {
            val order = RepeatMode.entries
            order[(order.indexOf(cur) + 1) % order.size]
        }
        updateSettings { it.copy(repeatMode = next) }
        if (next == RepeatMode.SHUFFLE && st.queueIds.isNotEmpty()) {
            _ui.update { it.copy(shuffleOrder = buildShuffleOrder(it.queueIds.size, it.queueIndex)) }
        }
        val label = if (st.inPersonalRadioQueue && next == RepeatMode.SEQUENCE) "顺序播放" else next.label
        showToast(label)
    }

    private fun peekUpcomingTracks(count: Int): List<Track> {
        val st = _ui.value
        val list = st.queueTracks
        if (list.isEmpty()) return emptyList()
        val out = ArrayList<Track>(count)
        when (st.effectiveRepeatMode) {
            RepeatMode.ONE -> Unit
            RepeatMode.SHUFFLE -> {
                val order = if (st.shuffleOrder.size == list.size) st.shuffleOrder else return emptyList()
                val pos = order.indexOf(st.queueIndex).coerceAtLeast(0)
                for (step in 1..count) {
                    val idx = order[(pos + step) % order.size]
                    list.getOrNull(idx)?.let { if (it.id != st.activeTrack?.id) out.add(it) }
                }
            }
            RepeatMode.SEQUENCE -> {
                for (step in 1..count) {
                    val idx = st.queueIndex + step
                    if (idx in list.indices) out.add(list[idx])
                    else if (!st.inPersonalRadioQueue && list.isNotEmpty()) out.add(list[idx % list.size])
                }
            }
        }
        return out.distinctBy { it.id }
    }

    private fun startPlayback(track: Track) {
        if (sessionTrack != null && sessionTrack?.id != track.id) {
            flushPlaybackSession(completed = false, skipped = true)
        }
        sessionTrack = track
        sessionListenedMs = 0L
        lastLoadedTrackId = track.id
        val uri = cacheMgr.resolvePlayableUri(track)
        XipoAudioCore.playUri(appCtx, track, uri)

        // Record play history (keep latest 500 played tracks)
        val nextHist = (listOf(HistoryEntry(track.id, System.currentTimeMillis())) +
            _ui.value.history.filter { it.trackId != track.id }).take(500)
        store.saveHistory(nextHist)
        _ui.update {
            it.copy(
                history = nextHist,
                todayTracksPlayed = it.todayTracksPlayed + 1
            )
        }

        loadTrackVisualAndLyrics(track)

        // In auto-recommend queue: ONLY load next batch once playback reaches the very last track!
        val cur = _ui.value
        if (cur.inPersonalRadioQueue && cur.queueIds.isNotEmpty() && cur.queueIndex >= cur.queueIds.lastIndex) {
            loadMorePersonalRadar(autoAdvanceAfter = false)
        }

        // Coordinated background warm cache (current + next 2 upcoming tracks matching true shuffle/order)
        // Waits 700ms so ExoPlayer gets full bandwidth for instant start, matching adapted xipo-library.js!
        scheduleWarmCache(track)
    }

    private fun scheduleWarmCache(currentTrack: Track) {
        warmJob?.cancel()
        val s = _ui.value.settings
        if (!s.autoCache && !s.precacheNext) return
        warmJob = viewModelScope.launch(Dispatchers.IO) {
            // Let ExoPlayer build a comfortable lossless RAM buffer first so background downloads NEVER starve active audio
            delay(3500L)
            var waitCycles = 0
            while (_ui.value.playback.loading && waitCycles < 20) {
                delay(500L)
                waitCycles++
            }
            val targets = ArrayList<Track>(3)
            if (s.autoCache && !currentTrack.isDemo) targets.add(currentTrack)
            if (s.precacheNext) {
                peekUpcomingTracks(2).filterTo(targets) { !it.isDemo && it.id != currentTrack.id }
            }
            var anyCached = false
            for (item in targets) {
                if (cacheMgr.cacheTrack(item, offline = false)) {
                    anyCached = true
                }
            }
            if (anyCached) {
                _ui.update { it.copy(cacheStats = cacheMgr.stats()) }
            }
        }
    }

    private fun loadTrackVisualAndLyrics(track: Track) {
        viewModelScope.launch {
            val localLrc = cacheMgr.findLocalLyricsFile(track)
            val localWord = cacheMgr.findLocalWordLyricsFile(track)
            val parsed = LyricsParser.loadForTrack(
                track = track,
                localFile = localLrc,
                localWordFile = localWord,
                onFetchedRaw = { raw ->
                    if (_ui.value.settings.autoCache) cacheMgr.saveLyricsToCache(track, raw)
                },
                onFetchedWordRaw = { raw ->
                    if (_ui.value.settings.autoCache) cacheMgr.saveWordLyricsToCache(track, raw)
                }
            )
            _ui.update { if (it.activeTrack?.id == track.id) it.copy(lyrics = parsed) else it }
        }
        viewModelScope.launch(Dispatchers.IO) {
            val localCover = cacheMgr.findLocalCoverFile(track)
            val bmp = if (localCover != null) {
                runCatching { BitmapFactory.decodeFile(localCover.absolutePath) }.getOrNull()
                    ?: loadBitmapForUrl(track.coverUrl)
            } else {
                loadBitmapForUrl(track.coverUrl)
            }
            val palette = extractStagePalette(bmp, track)
            _ui.update {
                if (it.activeTrack?.id == track.id) it.copy(activeCoverBitmap = bmp, stagePalette = palette) else it
            }
        }
    }

    private suspend fun loadBitmapForUrl(url: String): Bitmap? {
        if (url.isBlank()) return null
        return runCatching {
            val req = ImageRequest.Builder(appCtx)
                .data(url)
                .allowHardware(false)
                .size(384)
                .build()
            val res = imageLoader.execute(req)
            if (res is SuccessResult) (res.drawable as? BitmapDrawable)?.bitmap else null
        }.getOrNull()
    }

    /**
     * Pure Ajin cover-art palette extraction: extracts real dominant, complementary secondary,
     * and luminous highlight colors directly from the track's cover bitmap (lifting dark/muddy
     * colors cleanly like Ajin's `lyricPaletteColorToHex(..., 0.42)`), falling back to Ajin's
     * iconic cobalt/coral/cyan default for monochrome or missing covers.
     */
    private fun extractStagePalette(bmp: Bitmap?, track: Track? = null): StagePalette {
        val ajinDefault = StagePalette(
            primaryR = 0.08f, primaryG = 0.48f, primaryB = 1.0f,
            accentR = 1.0f, accentG = 0.34f, accentB = 0.18f,
            deepR = 0.01f, deepG = 0.015f, deepB = 0.03f,
            highlightR = 0.25f, highlightG = 0.90f, highlightB = 1.0f,
            themeId = "ajin-default"
        )
        if (bmp == null || bmp.width <= 0 || bmp.height <= 0) return ajinDefault

        return runCatching {
            val w = bmp.width
            val h = bmp.height
            val step = max(1, min(w, h) / 36)
            // 12 hue buckets to find distinct primary + secondary cover colors without muddiness
            val bucketR = FloatArray(12); val bucketG = FloatArray(12); val bucketB = FloatArray(12)
            val bucketW = FloatArray(12)
            var totalColorful = 0f
            var totalPixels = 0

            var y = 0
            while (y < h) {
                var x = 0
                while (x < w) {
                    val px = bmp.getPixel(x, y)
                    if (Color.alpha(px) >= 128) {
                        totalPixels++
                        val rf = Color.red(px) / 255f
                        val gf = Color.green(px) / 255f
                        val bf = Color.blue(px) / 255f
                        val mx = max(rf, max(gf, bf))
                        val mn = min(rf, min(gf, bf))
                        val lum = (mx + mn) * 0.5f
                        val chroma = mx - mn
                        if (chroma > 0.08f && lum in 0.10f..0.92f) {
                            var hue = when (mx) {
                                rf -> (gf - bf) / chroma + (if (gf < bf) 6f else 0f)
                                gf -> (bf - rf) / chroma + 2f
                                else -> (rf - gf) / chroma + 4f
                            } / 6f
                            val bIdx = ((hue * 12f).toInt().coerceIn(0, 11))
                            val weight = chroma * chroma * (1.15f - abs(lum - 0.52f))
                            bucketR[bIdx] += rf * weight
                            bucketG[bIdx] += gf * weight
                            bucketB[bIdx] += bf * weight
                            bucketW[bIdx] += weight
                            totalColorful += 1f
                        }
                    }
                    x += step
                }
                y += step
            }
            if (totalPixels == 0 || totalColorful / totalPixels < 0.03f) return ajinDefault

            val ranked = (0 until 12).filter { bucketW[it] > 0.001f }.sortedByDescending { bucketW[it] }
            if (ranked.isEmpty()) return ajinDefault
            val pIdx = ranked.first()
            val sIdx = ranked.drop(1).firstOrNull { idx ->
                val dist = min(abs(idx - pIdx), 12 - abs(idx - pIdx))
                dist >= 2
            } ?: pIdx

            fun bucketRgb(idx: Int): FloatArray {
                val wt = bucketW[idx].coerceAtLeast(0.001f)
                return floatArrayOf(
                    (bucketR[idx] / wt).coerceIn(0f, 1f),
                    (bucketG[idx] / wt).coerceIn(0f, 1f),
                    (bucketB[idx] / wt).coerceIn(0f, 1f)
                )
            }
            val pRgb = bucketRgb(pIdx)
            val sRgb = if (sIdx != pIdx) bucketRgb(sIdx) else floatArrayOf(
                (pRgb[0] * 0.45f + 0.55f).coerceIn(0f, 1f),
                (pRgb[1] * 0.45f + 0.32f).coerceIn(0f, 1f),
                (pRgb[2] * 0.45f + 0.16f).coerceIn(0f, 1f)
            )
            // Luminous highlight derived from primary lifted toward bright pearl-cyan
            val hR = (pRgb[0] * 0.65f + 0.35f).coerceIn(0f, 1f)
            val hG = (pRgb[1] * 0.65f + 0.35f).coerceIn(0f, 1f)
            val hB = (pRgb[2] * 0.65f + 0.35f).coerceIn(0f, 1f)

            StagePalette(
                primaryR = pRgb[0], primaryG = pRgb[1], primaryB = pRgb[2],
                accentR = sRgb[0], accentG = sRgb[1], accentB = sRgb[2],
                deepR = pRgb[0] * 0.04f, deepG = pRgb[1] * 0.04f, deepB = pRgb[2] * 0.05f,
                highlightR = hR, highlightG = hG, highlightB = hB,
                themeId = "ajin-cover"
            )
        }.getOrElse { ajinDefault }
    }

    fun toggleFavorite(trackId: String) {
        val next = _ui.value.favorites.toMutableSet()
        val added = if (next.contains(trackId)) {
            next.remove(trackId); false
        } else {
            next.add(trackId); true
        }
        store.saveFavorites(next.toList())
        _ui.update { it.copy(favorites = next, panelInteractionTick = it.panelInteractionTick + 1) }
        showToast(if (added) "已加入「我喜欢」" else "已取消喜欢")
        if (_ui.value.user != null) {
            viewModelScope.launch {
                runCatching { authRepo.pushFavoriteToggle(trackId, added) }
            }
        }
    }

    fun downloadCurrentOffline() {
        val t = _ui.value.activeTrack ?: return
        if (t.isDemo) {
            showToast("已在本地")
            return
        }
        if (_ui.value.cacheStats.downloadedHashes.contains(t.sha256.lowercase())) {
            showToast("已离线保存：${t.title}")
            return
        }
        showToast("正在下载：${t.title}")
        viewModelScope.launch {
            val ok = cacheMgr.cacheTrack(t, offline = true) { pct ->
                if (pct in 1..99 && pct % 25 == 0) {
                    _ui.update { it.copy(toast = "下载中 $pct% · ${t.title}") }
                }
            }
            _ui.update { it.copy(cacheStats = cacheMgr.stats()) }
            showToast(if (ok) "已下载：${t.title}" else "下载失败")
        }
    }

    fun removeLocalTrack(sha256: String) {
        val nextStats = cacheMgr.removeLocalTrack(sha256)
        _ui.update { it.copy(cacheStats = nextStats, panelInteractionTick = it.panelInteractionTick + 1) }
        showToast("已移除本地缓存")
    }

    fun clearAutoCache() {
        val nextStats = cacheMgr.clearAutoCache()
        _ui.update { it.copy(cacheStats = nextStats) }
        showToast("已清理自动缓存")
    }

    fun clearOfflineDownloads() {
        val nextStats = cacheMgr.clearOfflineDownloads()
        _ui.update { it.copy(cacheStats = nextStats) }
        showToast("已清空离线下载")
    }

    fun createPlaylist(name: String): Playlist {
        val clean = name.trim().ifBlank { "新建歌单" }
        val pl = Playlist(id = UUID.randomUUID().toString(), name = clean, trackIds = emptyList())
        val next = listOf(pl) + _ui.value.playlists
        store.savePlaylists(next)
        _ui.update { it.copy(playlists = next, panelInteractionTick = it.panelInteractionTick + 1) }
        showToast("已创建歌单：$clean")
        pushPlaylistsAsync(next)
        return pl
    }

    fun deletePlaylist(id: String) {
        val next = _ui.value.playlists.filter { it.id != id }
        store.savePlaylists(next)
        _ui.update {
            it.copy(
                playlists = next,
                playlistDetailId = if (it.playlistDetailId == id) null else it.playlistDetailId,
                panelInteractionTick = it.panelInteractionTick + 1
            )
        }
        showToast("已删除歌单")
        pushPlaylistsAsync(next)
    }

    fun renamePlaylist(id: String, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        val next = _ui.value.playlists.map { pl ->
            if (pl.id == id) pl.copy(name = clean, updatedAt = System.currentTimeMillis()) else pl
        }
        store.savePlaylists(next)
        _ui.update { it.copy(playlists = next) }
        showToast("已重命名为：$clean")
        pushPlaylistsAsync(next)
    }

    fun addTrackToPlaylist(playlistId: String, trackId: String) {
        val next = _ui.value.playlists.map { pl ->
            if (pl.id == playlistId && !pl.trackIds.contains(trackId)) {
                pl.copy(trackIds = pl.trackIds + trackId, updatedAt = System.currentTimeMillis())
            } else pl
        }
        store.savePlaylists(next)
        _ui.update { it.copy(playlists = next, playlistPickTrack = null) }
        showToast("已加入歌单")
        pushPlaylistsAsync(next)
    }

    fun removeTrackFromPlaylist(playlistId: String, trackId: String) {
        val next = _ui.value.playlists.map { pl ->
            if (pl.id == playlistId) pl.copy(trackIds = pl.trackIds.filter { it != trackId }, updatedAt = System.currentTimeMillis()) else pl
        }
        store.savePlaylists(next)
        _ui.update { it.copy(playlists = next) }
        showToast("已从歌单移除")
        pushPlaylistsAsync(next)
    }

    private fun warmHomeAndPlaylistCovers(priorityPlaylistId: String? = null) {
        val st = _ui.value
        if (st.tracks.isEmpty()) return
        coverWarmJob?.cancel()
        coverWarmJob = viewModelScope.launch(Dispatchers.IO) {
            val map = st.trackMap
            val urls = LinkedHashSet<String>(900)
            st.activeTrack?.coverUrl?.takeIf { it.isNotBlank() }?.let { urls.add(it) }
            // Highest priority: currently opened playlist (instant full list covers!)
            if (priorityPlaylistId != null) {
                st.playlists.firstOrNull { it.id == priorityPlaylistId }?.trackIds?.forEach { tid ->
                    map[tid]?.coverUrl?.takeIf { it.isNotBlank() }?.let { urls.add(it) }
                }
            }
            // First cover of every personal playlist for instant Home cards
            for (pl in st.playlists) {
                pl.trackIds.firstNotNullOfOrNull { map[it]?.coverUrl?.takeIf { u -> u.isNotBlank() } }?.let { urls.add(it) }
            }
            // Active queue, personal radar, recent history & favorites
            st.queueIds.take(40).mapNotNull { map[it]?.coverUrl }.filter { it.isNotBlank() }.forEach { urls.add(it) }
            st.personalRadarIds.take(40).mapNotNull { map[it]?.coverUrl }.filter { it.isNotBlank() }.forEach { urls.add(it) }
            st.history.take(60).mapNotNull { map[it.trackId]?.coverUrl }.filter { it.isNotBlank() }.forEach { urls.add(it) }
            st.favorites.take(120).mapNotNull { map[it]?.coverUrl }.filter { it.isNotBlank() }.forEach { urls.add(it) }
            // Full contents of every personal playlist so opening ANY playlist is 100% instant
            for (pl in st.playlists) {
                for (tid in pl.trackIds) {
                    map[tid]?.coverUrl?.takeIf { it.isNotBlank() }?.let { urls.add(it) }
                }
            }
            if (urls.isNotEmpty()) {
                icu.xinbio.xipo.music.data.CoverImageCache.prefetchBatched(appCtx, urls.toList(), batchSize = 5, delayMs = 120L)
            }
        }
    }

    private fun pushPlaylistsAsync(next: List<Playlist>) {
        if (_ui.value.user == null) return
        viewModelScope.launch {
            runCatching { authRepo.pushPlaylistsOnly(next) }
        }
    }

    // ==================== UI Visibility Controls ====================
    fun toggleHome() = _ui.update { it.copy(showHome = !it.showHome, pureMode = false, dockHidden = false, searchFocused = false) }
    fun setShowHome(v: Boolean) = _ui.update { it.copy(showHome = v, searchFocused = false) }
    fun toggleStageLyrics() = _ui.update {
        if (it.showHome) it.copy(showHome = false, showStageLyrics = true)
        else it.copy(showStageLyrics = !it.showStageLyrics)
    }
    fun toggleLyricsPopover() = _ui.update { it.copy(lyricsPopOpen = !it.lyricsPopOpen, volumePopOpen = false, qualityPopOpen = false) }
    fun toggleVolumePopover() = _ui.update { it.copy(volumePopOpen = !it.volumePopOpen, lyricsPopOpen = false, qualityPopOpen = false) }
    fun toggleQualityPopover() = _ui.update { it.copy(qualityPopOpen = !it.qualityPopOpen, lyricsPopOpen = false, volumePopOpen = false) }
    fun closePopovers() = _ui.update { it.copy(lyricsPopOpen = false, volumePopOpen = false, qualityPopOpen = false) }

    fun togglePureMode() = _ui.update { st ->
        val next = !st.pureMode
        if (next) st.copy(
            pureMode = true,
            showHome = false,
            dockHidden = false,
            panelOpen = false,
            settingsOpen = false,
            lyricsPopOpen = false,
            volumePopOpen = false,
            searchFocused = false
        ) else st.copy(pureMode = false)
    }

    fun hideDockMinimal() = _ui.update {
        it.copy(
            dockHidden = true,
            pureMode = false,
            showHome = false,
            panelOpen = false,
            settingsOpen = false,
            lyricsPopOpen = false,
            volumePopOpen = false,
            searchFocused = false
        )
    }

    fun restoreDockFromMinimal() = _ui.update { it.copy(dockHidden = false) }

    fun openPanelTab(tab: ListPanelTab) = _ui.update {
        if (it.panelOpen && it.panelTab == tab) {
            if (tab == ListPanelTab.PLAYLISTS && it.playlistDetailId != null) {
                it.copy(playlistDetailId = null, panelInteractionTick = it.panelInteractionTick + 1)
            } else {
                it.copy(panelOpen = false, playlistDetailId = null)
            }
        } else {
            it.copy(
                panelOpen = true,
                panelTab = tab,
                playlistDetailId = if (tab == ListPanelTab.PLAYLISTS) it.playlistDetailId else null,
                settingsOpen = false,
                searchFocused = false,
                panelInteractionTick = it.panelInteractionTick + 1
            )
        }
    }
    fun openDownloadsFromSettings() = _ui.update {
        it.copy(settingsOpen = false, panelOpen = true, panelTab = ListPanelTab.DOWNLOADS, playlistDetailId = null, searchFocused = false, panelInteractionTick = it.panelInteractionTick + 1)
    }
    fun touchPanelInteraction() = _ui.update { it.copy(panelInteractionTick = it.panelInteractionTick + 1) }
    fun closePanel() = _ui.update { it.copy(panelOpen = false, playlistDetailId = null) }
    fun togglePanelPin() {
        val nextPinned = !_ui.value.panelPinned
        _ui.update { it.copy(panelPinned = nextPinned, panelInteractionTick = it.panelInteractionTick + 1) }
        showToast(if (nextPinned) "已固定列表" else "已取消固定")
    }
    fun openSongDetail(track: Track?) = _ui.update {
        it.copy(songDetailTrack = track, artistDetailName = null, searchFocused = false, lyricsPopOpen = false, volumePopOpen = false)
    }
    fun openArtistDetail(artistName: String?) = _ui.update {
        it.copy(artistDetailName = artistName?.trim()?.ifBlank { null }, songDetailTrack = null, searchFocused = false, lyricsPopOpen = false, volumePopOpen = false)
    }
    fun openPlaylistDetail(playlistId: String?) {
        _ui.update {
            if (playlistId != null) {
                it.copy(
                    panelOpen = true,
                    panelTab = ListPanelTab.PLAYLISTS,
                    playlistDetailId = playlistId,
                    settingsOpen = false,
                    searchFocused = false,
                    lyricsPopOpen = false,
                    volumePopOpen = false,
                    qualityPopOpen = false,
                    panelInteractionTick = it.panelInteractionTick + 1
                )
            } else {
                it.copy(
                    playlistDetailId = null,
                    panelInteractionTick = it.panelInteractionTick + 1
                )
            }
        }
        if (playlistId != null) warmHomeAndPlaylistCovers(priorityPlaylistId = playlistId)
    }
    fun toggleSettings() = _ui.update { it.copy(settingsOpen = !it.settingsOpen, searchFocused = false, panelOpen = if (!it.panelPinned) false else it.panelOpen) }
    fun closeSettings() = _ui.update { it.copy(settingsOpen = false) }
    fun openAuth() {
        _ui.update { it.copy(authOpen = true, searchFocused = false) }
        if (_ui.value.user != null) {
            syncProfileAndAvatar(force = true)
        }
    }
    fun closeAuth() = _ui.update { it.copy(authOpen = false) }
    fun openPlaylistPicker(track: Track?) = _ui.update { it.copy(playlistPickTrack = track) }
    fun triggerCameraReset() {
        _ui.update { it.copy(showHome = false, lyricsPopOpen = false, cameraResetTick = it.cameraResetTick + 1) }
        showToast("视角已回正")
    }

    fun login(username: String, password: String, onError: (String) -> Unit) {
        viewModelScope.launch {
            try {
                val p = authRepo.login(username, password)
                analytics.switchAccount(p.uid)
                _ui.update {
                    it.copy(
                        user = p,
                        userAvatarPath = existingAvatarPath(p.uid),
                        userAvatarVersion = System.currentTimeMillis(),
                        cloudSyncStatus = "已开启"
                    )
                }
                showToast("欢迎回来，${p.username}")
                syncProfileAndAvatar(force = true)
                syncCloudNow()
            } catch (e: Exception) {
                onError(e.message ?: "登录失败")
            }
        }
    }

    fun register(username: String, password: String, onError: (String) -> Unit) {
        viewModelScope.launch {
            try {
                val p = authRepo.register(username, password)
                analytics.switchAccount(p.uid)
                _ui.update {
                    it.copy(
                        user = p,
                        userAvatarPath = existingAvatarPath(p.uid),
                        userAvatarVersion = System.currentTimeMillis(),
                        cloudSyncStatus = "已开启"
                    )
                }
                showToast("已登录：${p.username}")
                syncProfileAndAvatar(force = true)
                syncCloudNow()
            } catch (e: Exception) {
                onError(e.message ?: "注册失败")
            }
        }
    }

    /**
     * Syncs server-assigned 6-digit numericUid and cross-device cloud avatar via GET /api/v1/me
     * and GET/PUT /api/v1/profile/avatar, isolated strictly by original uid and never blocking playback.
     */
    private fun syncProfileAndAvatar(force: Boolean) {
        val currentUser = _ui.value.user ?: return
        if (!checkNetworkOnline()) return
        val expectedUid = currentUser.uid
        lastMeRefreshAtMs = System.currentTimeMillis()
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val me = authRepo.refreshMe() ?: return@runCatching
                if (_ui.value.user?.uid != expectedUid) return@runCatching
                _ui.update { if (it.user?.uid == expectedUid) it.copy(user = me) else it }

                val localFile = avatarFileFor(expectedUid)
                val hasLocal = localFile.isFile && localFile.length() > 100L
                val remoteTs = me.avatarUpdatedAt
                val cloudEmptyWithLocal = (remoteTs == null || remoteTs <= 0L) && hasLocal

                // 1. Upload pending avatar OR migrate an existing pre-cloud local avatar when cloud is still empty
                if ((authRepo.avatarPendingUpload(expectedUid) || cloudEmptyWithLocal) && hasLocal) {
                    val bytes = runCatching {
                        val raw = localFile.readBytes()
                        if (raw.size in 100..65536) {
                            raw
                        } else {
                            // Re-compress oversized legacy local avatar <= 65000B before uploading
                            val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: return@runCatching null
                            val side = minOf(bmp.width, bmp.height)
                            val sq = Bitmap.createBitmap(bmp, (bmp.width - side) / 2, (bmp.height - side) / 2, side, side)
                            if (sq !== bmp) bmp.recycle()
                            val scaled = Bitmap.createScaledBitmap(sq, 256, 256, true)
                            if (scaled !== sq) sq.recycle()
                            var outBytes = ByteArray(0)
                            for (q in intArrayOf(82, 72, 60, 48)) {
                                val baos = ByteArrayOutputStream()
                                scaled.compress(Bitmap.CompressFormat.JPEG, q, baos)
                                outBytes = baos.toByteArray()
                                if (outBytes.size <= 65_000) break
                            }
                            scaled.recycle()
                            if (outBytes.size in 100..65536) {
                                FileOutputStream(localFile).use { it.write(outBytes) }
                                outBytes
                            } else null
                        }
                    }.getOrNull()

                    val up = if (bytes != null) runCatching { authRepo.uploadAvatar(bytes, "image/jpeg") }.getOrNull() else null
                    if (up != null && _ui.value.user?.uid == expectedUid) {
                        authRepo.setAvatarPending(expectedUid, false)
                        authRepo.recordAvatarVersion(expectedUid, up.avatarUpdatedAt, up.etag)
                        authRepo.updateCachedAvatarUpdatedAt(expectedUid, up.avatarUpdatedAt)
                        _ui.update {
                            if (it.user?.uid == expectedUid) {
                                it.copy(
                                    user = it.user.copy(avatarUpdatedAt = up.avatarUpdatedAt),
                                    userAvatarPath = localFile.absolutePath,
                                    userAvatarVersion = up.avatarUpdatedAt
                                )
                            } else it
                        }
                        return@runCatching
                    }
                }

                // 2. Compare me.avatarUpdatedAt vs local cached version & download if changed or missing
                val numUid = me.numericUid
                val localVer = authRepo.avatarLocalVersion(expectedUid)
                if (remoteTs != null && remoteTs > 0L && !numUid.isNullOrBlank()) {
                    if (force || remoteTs != localVer || !hasLocal) {
                        val etag = if (hasLocal) authRepo.avatarLocalEtag(expectedUid) else null
                        when (val fetch = authRepo.downloadAvatar(numUid, etag)) {
                            is AvatarFetch.Fresh -> {
                                // Validate image dimensions safely before accepting bytes
                                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                BitmapFactory.decodeByteArray(fetch.bytes, 0, fetch.bytes.size, bounds)
                                if (bounds.outWidth in 1..2048 && bounds.outHeight in 1..2048) {
                                    if (_ui.value.user?.uid != expectedUid) return@runCatching
                                    val tmp = File(localFile.parentFile, "${localFile.name}.tmp")
                                    FileOutputStream(tmp).use { it.write(fetch.bytes) }
                                    if (localFile.exists()) localFile.delete()
                                    if (!tmp.renameTo(localFile)) {
                                        tmp.copyTo(localFile, overwrite = true)
                                        tmp.delete()
                                    }
                                    authRepo.recordAvatarVersion(expectedUid, remoteTs, fetch.etag)
                                    _ui.update {
                                        if (it.user?.uid == expectedUid) {
                                            it.copy(
                                                userAvatarPath = localFile.absolutePath,
                                                userAvatarVersion = System.currentTimeMillis()
                                            )
                                        } else it
                                    }
                                }
                            }
                            is AvatarFetch.NotModified -> {
                                if (_ui.value.user?.uid == expectedUid && hasLocal) {
                                    authRepo.recordAvatarVersion(expectedUid, remoteTs, authRepo.avatarLocalEtag(expectedUid))
                                }
                            }
                            is AvatarFetch.Missing -> Unit
                        }
                    }
                }
            }
        }
    }

    fun updateUserAvatar(uri: Uri) {
        val uid = _ui.value.user?.uid ?: return
        viewModelScope.launch {
            val prepared: Pair<String, ByteArray>? = withContext(Dispatchers.IO) {
                runCatching {
                    // Read EXIF orientation first to orient upright and strip all metadata on re-encode
                    val orientation = runCatching {
                        appCtx.contentResolver.openInputStream(uri)?.use {
                            ExifInterface(it).getAttributeInt(
                                ExifInterface.TAG_ORIENTATION,
                                ExifInterface.ORIENTATION_NORMAL
                            )
                        } ?: ExifInterface.ORIENTATION_NORMAL
                    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    appCtx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                    val maxDim = maxOf(opts.outWidth, opts.outHeight).coerceAtLeast(1)
                    var sample = 1
                    while (maxDim / sample > 768) sample *= 2
                    val decOpts = BitmapFactory.Options().apply { inSampleSize = sample }
                    var raw = appCtx.contentResolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it, null, decOpts)
                    } ?: return@runCatching null

                    val mtx = Matrix()
                    when (orientation) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> mtx.postRotate(90f)
                        ExifInterface.ORIENTATION_ROTATE_180 -> mtx.postRotate(180f)
                        ExifInterface.ORIENTATION_ROTATE_270 -> mtx.postRotate(270f)
                        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> mtx.postScale(-1f, 1f)
                        ExifInterface.ORIENTATION_FLIP_VERTICAL -> mtx.postScale(1f, -1f)
                    }
                    if (!mtx.isIdentity) {
                        val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, mtx, true)
                        if (rotated !== raw) raw.recycle()
                        raw = rotated
                    }

                    val side = minOf(raw.width, raw.height)
                    val left = (raw.width - side) / 2
                    val top = (raw.height - side) / 2
                    val cropped = Bitmap.createBitmap(raw, left, top, side, side)
                    if (cropped !== raw) raw.recycle()

                    // Compress strictly <= 65536 bytes per server contract (re-encoding strips EXIF/GPS)
                    var targetDim = 256
                    var bytes = ByteArray(0)
                    for (dimStep in 0 until 2) {
                        val scaled = Bitmap.createScaledBitmap(cropped, targetDim, targetDim, true)
                        for (q in intArrayOf(88, 78, 68, 58, 48, 38)) {
                            val baos = ByteArrayOutputStream()
                            scaled.compress(Bitmap.CompressFormat.JPEG, q, baos)
                            bytes = baos.toByteArray()
                            if (bytes.size <= 65_000) break
                        }
                        if (scaled !== cropped) scaled.recycle()
                        if (bytes.size <= 65_000) break
                        targetDim = 192
                    }
                    cropped.recycle()
                    if (bytes.isEmpty() || bytes.size > 65_536) return@runCatching null

                    // Atomic write to uid-partitioned avatar path
                    val out = avatarFileFor(uid)
                    val tmp = File(out.parentFile, "${out.name}.tmp")
                    FileOutputStream(tmp).use { it.write(bytes) }
                    if (out.exists()) out.delete()
                    if (!tmp.renameTo(out)) {
                        tmp.copyTo(out, overwrite = true)
                        tmp.delete()
                    }
                    out.absolutePath to bytes
                }.getOrNull()
            }

            if (prepared == null) {
                showToast("头像读取失败")
                return@launch
            }
            val (savedPath, bytes) = prepared
            if (_ui.value.user?.uid != uid) return@launch
            authRepo.setAvatarPending(uid, true)
            _ui.update {
                it.copy(userAvatarPath = savedPath, userAvatarVersion = System.currentTimeMillis())
            }

            if (!checkNetworkOnline()) {
                showToast("头像已保存，联网后自动同步")
                return@launch
            }
            val uploaded = withContext(Dispatchers.IO) {
                runCatching { authRepo.uploadAvatar(bytes, "image/jpeg") }.getOrNull()
            }
            if (uploaded != null && _ui.value.user?.uid == uid) {
                authRepo.setAvatarPending(uid, false)
                authRepo.recordAvatarVersion(uid, uploaded.avatarUpdatedAt, uploaded.etag)
                authRepo.updateCachedAvatarUpdatedAt(uid, uploaded.avatarUpdatedAt)
                _ui.update {
                    if (it.user?.uid == uid) {
                        it.copy(user = it.user.copy(avatarUpdatedAt = uploaded.avatarUpdatedAt))
                    } else it
                }
                showToast("头像已更新并同步")
            } else {
                showToast("头像已本地保存，稍后自动重试")
            }
        }
    }

    fun syncCloudNow() {
        if (_ui.value.user == null || _ui.value.cloudSyncing || !checkNetworkOnline()) return
        viewModelScope.launch {
            _ui.update { it.copy(cloudSyncing = true, cloudSyncStatus = "同步中…") }
            try {
                val res = authRepo.syncAll(_ui.value.favorites, _ui.value.playlists, pushLocalFavorites = true)
                lastSyncAtMs = res.syncedAtMs
                store.saveFavorites(res.mergedFavorites.toList())
                store.savePlaylists(res.mergedPlaylists)

                // Sync cloud listening analytics & LFU-DA smart cache retention scores
                withContext(Dispatchers.IO) {
                    flushPendingAnalyticsLocked()
                    runCatching { authRepo.fetchAnalyticsRetention(500) }
                        .getOrNull()
                        ?.let { analytics.updateCloudRetention(it) }
                    runCatching { authRepo.fetchAnalyticsProfile() }
                        .getOrNull()
                        ?.let { prof ->
                            analytics.updateCloudProfile(prof)
                            if (prof.totalPlays >= 5 && _ui.value.tasteAutoMode) {
                                store.saveTasteMix(prof.categoryWeights)
                                _ui.update { it.copy(tasteMix = prof.categoryWeights) }
                            }
                        }
                }

                val timeLabel = java.text.SimpleDateFormat("HH:mm", java.util.Locale.CHINA).format(java.util.Date(res.syncedAtMs))
                _ui.update {
                    it.copy(
                        favorites = res.mergedFavorites,
                        playlists = res.mergedPlaylists,
                        cloudSyncing = false,
                        cloudSyncStatus = "已同步 · $timeLabel"
                    )
                }
                warmHomeAndPlaylistCovers()
            } catch (_: Exception) {
                _ui.update { it.copy(cloudSyncing = false, cloudSyncStatus = if (it.isOnline) "已开启" else "等待联网") }
            }
        }
    }

    fun logout() {
        flushPlaybackSession(completed = false, skipped = false)
        viewModelScope.launch {
            authRepo.logout()
            analytics.switchAccount(null)
            lastSyncAtMs = 0L
            lastMeRefreshAtMs = 0L
            runCatching { imageLoader.memoryCache?.clear() }
            _ui.update {
                it.copy(
                    user = null,
                    userAvatarPath = null,
                    userAvatarVersion = System.currentTimeMillis(),
                    authOpen = false,
                    cloudSyncing = false,
                    cloudSyncStatus = "已开启"
                )
            }
            showToast("已退出登录")
        }
    }

    fun checkForUpdate(silent: Boolean = false) {
        viewModelScope.launch {
            if (!silent) _ui.update { it.copy(updateStatus = "检查中…") }
            try {
                val info = releaseRepo.checkUpdate()
                if (info.hasUpdate) {
                    _ui.update { it.copy(updateStatus = "发现新版本 v${info.version}", updateInfo = info) }
                    if (!silent) {
                        showToast("发现新版本 v${info.version}，正在下载安装包…")
                        installUpdate(info)
                    }
                } else {
                    _ui.update { it.copy(updateStatus = "已是最新版本", updateInfo = null) }
                    if (!silent) showToast("当前已是最新版本")
                }
            } catch (_: Exception) {
                _ui.update { it.copy(updateStatus = "已是最新版本") }
                if (!silent) showToast("暂未检测到更新源或已是最新版")
            }
        }
    }

    fun installUpdate(info: UpdateInfo) {
        viewModelScope.launch {
            try {
                releaseRepo.downloadAndInstall(info) { recv, total, stage ->
                    val pct = if (total > 0) ((recv * 100L) / total).toInt().coerceIn(0, 100) else 0
                    val status = when (stage) {
                        "downloading" -> "下载中 $pct%"
                        "verifying" -> "校验签名中…"
                        "need_permission" -> "请允许安装未知来源应用"
                        else -> "正在调起安装…"
                    }
                    _ui.update { it.copy(updateStatus = status, updateProgressPct = pct) }
                }
            } catch (e: Exception) {
                _ui.update { it.copy(updateStatus = "更新失败", updateProgressPct = -1) }
                showToast("更新失败：${e.message ?: "网络异常"}")
            }
        }
    }
}
