package icu.xinbio.xipo.music.gl

import android.graphics.Bitmap
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import icu.xinbio.xipo.music.audio.AudioSpectrumBus
import icu.xinbio.xipo.music.model.RenderQuality
import icu.xinbio.xipo.music.model.StageMode
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Pure Native OpenGL ES 3.0 Renderer running on its own dedicated GL thread.
 * Drives 6 full 3D stages + Multi-pass HDR Bloom + True 3D Spatial Lyrics + 360° Inertial Orbit.
 */
class XipoStageRenderer : GLSurfaceView.Renderer {

    private val bloom = BloomPipeline()
    private val lyrics3D = Lyrics3DLayer()

    private var activeStage: NativeGlStage? = null
    private var activeMode: StageMode? = null
    private var activeQuality: RenderQuality = RenderQuality.HIGH

    @Volatile var desiredMode: StageMode = StageMode.TOPOGRAPHY
    @Volatile var desiredQuality: RenderQuality = RenderQuality.HIGH
    @Volatile var playing: Boolean = false
    @Volatile var bloomStrength: Float = 0.78f
    @Volatile var fpsLimit: Int = 60
    @Volatile var cameraMotion: Boolean = true

    // Thread-safe cover & lyric watermark mailboxes
    private val coverLock = Any()
    private var pendingCoverDirty = false
    private var pendingCoverBitmap: Bitmap? = null
    private var pendingPalette: StagePalette = StagePalette()
    @Volatile private var latestLyricKey = ""
    @Volatile private var latestLyricText = ""

    // Spherical orbit state (guarded by orbitLock)
    private val orbitLock = Any()
    private var curYaw = 0f
    private var curPitch = 0.24f
    private var curDist = 17.8f
    private var tgtYaw = 0f
    private var tgtPitch = 0.24f
    private var tgtDist = 17.8f

    private var surfaceW = 1
    private var surfaceH = 1
    private var startNano = System.nanoTime()
    private var lastFrameNano = System.nanoTime()

    private val viewMat = FloatArray(16)
    private val projMat = FloatArray(16)
    private val viewProjMat = FloatArray(16)
    private val lyricViewMat = FloatArray(16)
    private val lyricViewProjMat = FloatArray(16)
    private val camPos = FloatArray(3)
    private val binsBuf = FloatArray(AudioSpectrumBus.BAND_COUNT)

    fun setLyricsState(state: SpatialLyricsState) {
        lyrics3D.updateState(state)
        val activeLine = if (state.lines.isNotEmpty() && state.activeIndex in state.lines.indices) {
            state.lines[state.activeIndex]
        } else null
        if (activeLine != null) {
            latestLyricKey = "${state.activeIndex}:${activeLine.text}"
            latestLyricText = activeLine.text
        } else {
            latestLyricKey = "fallback:${state.fallbackTitle}"
            latestLyricText = state.fallbackTitle
        }
    }

    fun setCover(bitmap: Bitmap?, palette: StagePalette) {
        synchronized(coverLock) {
            pendingCoverBitmap = bitmap
            pendingPalette = palette
            pendingCoverDirty = true
        }
    }

    fun orbitBy(dxPx: Float, dyPx: Float) {
        val cfg = activeStage?.cameraConfig ?: return
        synchronized(orbitLock) {
            tgtYaw -= dxPx * 0.0065f
            tgtPitch = (tgtPitch + dyPx * 0.0052f).coerceIn(cfg.minPitch, cfg.maxPitch)
        }
    }

    fun zoomBy(scaleFactor: Float) {
        val cfg = activeStage?.cameraConfig ?: return
        if (scaleFactor <= 0.01f) return
        synchronized(orbitLock) {
            tgtDist = (tgtDist / scaleFactor).coerceIn(cfg.minDistance, cfg.maxDistance)
        }
    }

    fun resetCamera() {
        val cfg = activeStage?.cameraConfig ?: return
        synchronized(orbitLock) {
            val twoPi = (PI * 2.0).toFloat()
            curYaw = ((((curYaw + PI.toFloat()) % twoPi) + twoPi) % twoPi) - PI.toFloat()
            tgtYaw = cfg.defaultYaw
            tgtPitch = cfg.defaultPitch
            tgtDist = cfg.defaultDistance
        }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0.008f, 0.012f, 0.026f, 1f)
        bloom.init()
        lyrics3D.init()
        startNano = System.nanoTime()
        lastFrameNano = startNano
        ensureStage()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        surfaceW = max(1, width)
        surfaceH = max(1, height)
        GLES30.glViewport(0, 0, surfaceW, surfaceH)
        val scale = desiredQuality.scale
        bloom.resize((surfaceW * scale).toInt().coerceAtLeast(128), (surfaceH * scale).toInt().coerceAtLeast(128))
    }

    private fun ensureStage() {
        val wantMode = desiredMode
        val wantQuality = desiredQuality
        if (activeStage != null && activeMode == wantMode && activeQuality == wantQuality) return

        activeStage?.dispose()
        val particleGrid = when (wantQuality) {
            RenderQuality.LOW -> 128
            RenderQuality.MEDIUM -> 160
            RenderQuality.HIGH -> 182
            RenderQuality.ULTRA -> 184
        }
        val stage: NativeGlStage = when (wantMode) {
            StageMode.TOPOGRAPHY -> SonicTopographyStage(wantQuality.gridDiv)
            StageMode.STARFIELD -> OpenSourceParticleStage(presetIndex = 5, gridSize = particleGrid)
            StageMode.PARTICLES -> OpenSourceParticleStage(presetIndex = 0, gridSize = particleGrid)
            StageMode.PANORAMA -> PanoramaStage()
        }
        stage.init()
        activeStage = stage
        activeMode = wantMode
        activeQuality = wantQuality

        val cfg = stage.cameraConfig
        synchronized(orbitLock) {
            curYaw = cfg.defaultYaw; tgtYaw = cfg.defaultYaw
            curPitch = cfg.defaultPitch; tgtPitch = cfg.defaultPitch
            curDist = cfg.defaultDistance; tgtDist = cfg.defaultDistance
        }
        synchronized(coverLock) {
            pendingCoverDirty = true
        }
        if (surfaceW > 1 && surfaceH > 1) {
            val scale = wantQuality.scale
            bloom.resize((surfaceW * scale).toInt().coerceAtLeast(128), (surfaceH * scale).toInt().coerceAtLeast(128))
        }
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val limit = fpsLimit
        if (limit in 24..119) {
            val minNs = 1_000_000_000L / limit
            val elapsed = now - lastFrameNano
            if (elapsed < minNs - 1_500_000L) {
                val sleepMs = (minNs - elapsed) / 1_000_000L
                if (sleepMs in 1..30) {
                    try { Thread.sleep(sleepMs) } catch (_: InterruptedException) {}
                }
            }
        }

        val frameNow = System.nanoTime()
        val dt = ((frameNow - lastFrameNano) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.05f)
        lastFrameNano = frameNow
        val timeSec = ((frameNow - startNano) / 1_000_000_000.0).toFloat()

        ensureStage()
        val stage = activeStage ?: return

        // Consume latest cover bitmap/palette on GL thread
        var coverBmp: Bitmap? = null
        var coverPal: StagePalette? = null
        synchronized(coverLock) {
            if (pendingCoverDirty) {
                coverBmp = pendingCoverBitmap
                coverPal = pendingPalette
                pendingCoverDirty = false
            }
        }
        if (coverPal != null) {
            stage.onCoverUpdated(coverBmp, coverPal!!)
        }

        // Read lock-free real-time PCM FFT spectrum from ExoPlayer's FftAudioProcessor
        AudioSpectrumBus.copyBinsInto(binsBuf)
        val isPlaying = playing
        val staleMs = (frameNow / 1_000_000L) - AudioSpectrumBus.lastAudioFrameMs
        val hasLivePcm = isPlaying && staleMs < 350L

        val bass: Float
        val mid: Float
        val treble: Float
        val energy: Float
        val beat: Float
        if (hasLivePcm) {
            bass = AudioSpectrumBus.bass
            mid = AudioSpectrumBus.mid
            treble = AudioSpectrumBus.treble
            energy = AudioSpectrumBus.energy
            beat = AudioSpectrumBus.beat
        } else if (isPlaying) {
            // Smooth procedural fallback only during initial network buffering before first PCM packet
            bass = (0.32f + 0.18f * sin(timeSec * 2.4f)).coerceIn(0f, 1f)
            mid = (0.26f + 0.14f * cos(timeSec * 1.9f)).coerceIn(0f, 1f)
            treble = (0.20f + 0.12f * sin(timeSec * 3.1f)).coerceIn(0f, 1f)
            energy = bass * 0.45f + mid * 0.35f + treble * 0.2f
            beat = max(0f, sin(timeSec * 4.4f)) * 0.35f
            for (i in binsBuf.indices) {
                binsBuf[i] = (0.22f + 0.2f * sin(timeSec * 2.8f + i * 0.14f)).coerceIn(0f, 1f)
            }
        } else {
            bass = 0f; mid = 0f; treble = 0f; energy = 0f; beat = 0f
            for (i in binsBuf.indices) binsBuf[i] *= 0.85f
        }

        // Smooth spherical orbit interpolation
        val damp = 1f - exp(-8.8f * dt)
        val yaw: Float; val pitch: Float; val dist: Float
        synchronized(orbitLock) {
            curYaw += (tgtYaw - curYaw) * damp
            curPitch += (tgtPitch - curPitch) * damp
            curDist += (tgtDist - curDist) * damp
            yaw = curYaw; pitch = curPitch; dist = curDist
        }

        val cfg = stage.cameraConfig
        val aspect = surfaceW.toFloat() / max(1, surfaceH).toFloat()
        val isPortrait = aspect < 0.85f
        // Pull camera back dynamically on narrow portrait phones so 3D terrain & silk cover fit edge-to-edge
        val portraitDistMul = if (isPortrait) {
            when (activeMode) {
                StageMode.TOPOGRAPHY -> (0.82f / aspect).coerceIn(1.25f, 1.78f)
                StageMode.PARTICLES -> (0.84f / aspect).coerceIn(1.22f, 1.82f)
                StageMode.STARFIELD -> (0.85f / aspect).coerceIn(1.15f, 1.48f)
                StageMode.PANORAMA, null -> 1.0f
            }
        } else 1.0f
        val effectiveDist = dist * portraitDistMul
        val portraitPitchOffset = if (isPortrait && activeMode == StageMode.TOPOGRAPHY) 0.06f else 0f

        val driftYaw = if (cameraMotion) {
            if (activeMode == StageMode.PARTICLES) sin(timeSec * 0.34f) * 0.14f
            else sin(timeSec * 0.18f) * 0.024f
        } else 0f
        val finalYaw = yaw + driftYaw
        val finalPitch = (pitch + portraitPitchOffset).coerceIn(-1.2f, 1.32f)
        val cosP = cos(finalPitch)
        camPos[0] = cfg.targetX + sin(finalYaw) * cosP * effectiveDist
        camPos[1] = cfg.targetY + sin(finalPitch) * effectiveDist
        camPos[2] = cfg.targetZ + cos(finalYaw) * cosP * effectiveDist

        Matrix.perspectiveM(projMat, 0, 45f, aspect, 0.1f, 240f)
        Matrix.setLookAtM(
            viewMat, 0,
            camPos[0], camPos[1], camPos[2],
            cfg.targetX, cfg.targetY, cfg.targetZ,
            0f, 1f, 0f
        )
        Matrix.multiplyMM(viewProjMat, 0, projMat, 0, viewMat, 0)

        val audio = FrameAudio(binsBuf, bass, mid, treble, energy, beat, isPlaying)

        // Pass 1: Render 3D stage (free 360° orbit) + fixed front-facing lyrics into offscreen HDR Bloom FBO
        bloom.beginSceneCapture()
        if (stage is PanoramaStage) {
            stage.updateLyricWatermark(latestLyricKey, latestLyricText)
        }
        stage.render(viewMat, projMat, viewProjMat, camPos, timeSec, dt, audio)

        // Fixed straight-on camera for lyrics so rotating/pinching the 3D stage never tilts or skews lyrics
        Matrix.setLookAtM(
            lyricViewMat, 0,
            0f, 0f, 14.5f,
            0f, 0f, 0f,
            0f, 1f, 0f
        )
        Matrix.multiplyMM(lyricViewProjMat, 0, projMat, 0, lyricViewMat, 0)
        // Dynamically clamp lyric plane width inside viewport while keeping portrait typography bold & comfortable
        val visibleWidthAtZ0 = 2f * 14.5f * 0.41421356f * aspect
        val widthBudget = if (isPortrait) 0.94f else 0.86f
        val maxFitScale = ((visibleWidthAtZ0 * widthBudget) / 12.6f).coerceIn(0.30f, 0.96f)
        val lyricAnchorY = when {
            isPortrait && activeMode == StageMode.TOPOGRAPHY -> 2.15f
            isPortrait && activeMode == StageMode.PANORAMA -> 0.15f
            isPortrait && activeMode == StageMode.PARTICLES -> 0.45f
            isPortrait -> 1.25f
            activeMode == StageMode.TOPOGRAPHY -> 1.90f
            activeMode == StageMode.PANORAMA -> 0.05f
            else -> 0.55f
        }

        lyrics3D.render(
            viewProjMat = lyricViewProjMat,
            anchorX = 0f,
            anchorY = lyricAnchorY,
            anchorZ = 0f,
            anchorScale = maxFitScale,
            cameraYawRad = 0f,
            timeSec = timeSec,
            dt = dt,
            beat = beat,
            energy = energy,
            isPortrait = isPortrait,
            isPanorama = activeMode == StageMode.PANORAMA
        )

        // Pass 2: Curated built-in per-stage HDR Bloom preset
        val stageBloomPreset = when (activeMode) {
            StageMode.TOPOGRAPHY -> 0.78f
            StageMode.STARFIELD -> 0.46f
            StageMode.PARTICLES -> 0.26f
            StageMode.PANORAMA -> 0.12f
            null -> 0.50f
        }
        val effectiveBloom = if (desiredQuality == RenderQuality.LOW) 0f else stageBloomPreset
        bloom.finishAndComposite(surfaceW, surfaceH, effectiveBloom)
    }

    fun release() {
        activeStage?.dispose()
        activeStage = null
        lyrics3D.dispose()
        bloom.dispose()
    }
}
