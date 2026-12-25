package icu.xinbio.xipo.music.audio

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import icu.xinbio.xipo.music.model.AudioEnhanceMode
import icu.xinbio.xipo.music.model.PlaybackSnapshot
import icu.xinbio.xipo.music.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Pure native singleton Media3 ExoPlayer core with zero-latency real-time PCM FFT processor.
 * Shared directly with XipoPlaybackService (MediaSessionService) for lock-screen & notification controls.
 */
@OptIn(UnstableApi::class)
object XipoAudioCore {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile private var player: ExoPlayer? = null
    @Volatile private var enhanceProcessor: AudioEnhanceProcessor? = null
    @Volatile private var fftProcessor: FftAudioProcessor? = null
    @Volatile private var pendingEnhanceMode: AudioEnhanceMode = AudioEnhanceMode.PURE
    @Volatile private var onTrackEndedCallback: (() -> Unit)? = null
    @Volatile private var onNextFromSession: (() -> Unit)? = null
    @Volatile private var onPrevFromSession: (() -> Unit)? = null

    private val _snapshot = MutableStateFlow(PlaybackSnapshot())
    val snapshot: StateFlow<PlaybackSnapshot> = _snapshot.asStateFlow()

    private var tickerStarted = false

    fun getOrCreatePlayer(context: Context): ExoPlayer {
        player?.let { return it }
        val appCtx = context.applicationContext
        val enhance = AudioEnhanceProcessor().also { it.setMode(pendingEnhanceMode) }
        enhanceProcessor = enhance
        val fft = FftAudioProcessor()
        fftProcessor = fft

        val renderersFactory = object : DefaultRenderersFactory(appCtx) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setAudioProcessors(arrayOf(enhance, fft))
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .build()
            }
        }.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                25_000, // minBufferMs: proactively buffer ahead for smooth lossless streaming
                120_000, // maxBufferMs: buffer up to 2 minutes of lossless FLAC in memory
                900,    // bufferForPlaybackMs: fast reliable initial start
                2_000   // bufferForPlaybackAfterRebufferMs: cushion after network hiccup
            )
            .setTargetBufferBytes(32 * 1024 * 1024) // 32MB RAM cap so 120s of lossless FLAC truly stays buffered
            .setBackBuffer(30_000, true)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("XipoMusic-Android/1.0")
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(30_000)
        val mediaSourceFactory = DefaultMediaSourceFactory(appCtx)
            .setDataSourceFactory(DefaultDataSource.Factory(appCtx, httpFactory))

        val exo = ExoPlayer.Builder(appCtx, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttrs, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                emitState(exo)
                if (playbackState == Player.STATE_ENDED) {
                    onTrackEndedCallback?.invoke()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                emitState(exo)
                if (!isPlaying) {
                    AudioSpectrumBus.beat = 0f
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                _snapshot.value = _snapshot.value.copy(
                    playing = false,
                    loading = false,
                    error = error.message ?: "音频解码或网络异常"
                )
            }
        })

        player = exo
        startPositionTicker()
        return exo
    }

    fun setCallbacks(
        onEnded: () -> Unit,
        onNext: () -> Unit,
        onPrev: () -> Unit
    ) {
        onTrackEndedCallback = onEnded
        onNextFromSession = onNext
        onPrevFromSession = onPrev
    }

    internal fun dispatchNext() {
        onNextFromSession?.invoke()
    }

    internal fun dispatchPrev() {
        onPrevFromSession?.invoke()
    }

    fun playUri(context: Context, track: Track, uri: Uri, startPositionMs: Long = 0L) {
        val exo = getOrCreatePlayer(context)
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .apply {
                if (track.coverUrl.isNotBlank()) {
                    setArtworkUri(Uri.parse(track.coverUrl))
                }
            }
            .build()

        val mediaItem = MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(uri)
            .setMediaMetadata(metadata)
            .build()

        exo.setMediaItem(mediaItem, startPositionMs)
        exo.prepare()
        exo.play()

        // Ensure MediaSession foreground service is alive for background/lockscreen playback
        runCatching {
            val intent = Intent(context.applicationContext, XipoPlaybackService::class.java)
            context.applicationContext.startService(intent)
        }
        emitState(exo)
    }

    fun togglePlayPause(context: Context) {
        val exo = getOrCreatePlayer(context)
        if (exo.isPlaying) {
            exo.pause()
        } else {
            if (exo.playbackState == Player.STATE_ENDED) {
                exo.seekTo(0)
            }
            exo.play()
        }
        emitState(exo)
    }

    fun pause() {
        player?.let {
            it.pause()
            emitState(it)
        }
    }

    fun seekToSec(seconds: Double) {
        player?.let {
            val clamped = seconds.coerceAtLeast(0.0)
            val ms = (clamped * 1000.0).toLong()
            it.seekTo(ms)
            _snapshot.value = _snapshot.value.copy(currentTimeSec = clamped)
        }
    }

    fun setVolume(volume: Float) {
        player?.volume = volume.coerceIn(0f, 1f)
    }

    fun setEnhanceMode(mode: AudioEnhanceMode) {
        pendingEnhanceMode = mode
        enhanceProcessor?.setMode(mode)
    }

    private fun emitState(exo: ExoPlayer) {
        val dur = if (exo.duration != C.TIME_UNSET && exo.duration > 0) exo.duration / 1000.0 else _snapshot.value.durationSec
        val pos = (exo.currentPosition.coerceAtLeast(0L)) / 1000.0
        _snapshot.value = PlaybackSnapshot(
            playing = exo.isPlaying,
            loading = exo.playbackState == Player.STATE_BUFFERING,
            currentTimeSec = pos,
            durationSec = dur,
            error = null
        )
    }

    private fun startPositionTicker() {
        if (tickerStarted) return
        tickerStarted = true
        scope.launch {
            while (isActive) {
                val exo = player
                if (exo != null && (exo.isPlaying || exo.playbackState == Player.STATE_BUFFERING)) {
                    emitState(exo)
                }
                delay(60L)
            }
        }
    }
}
