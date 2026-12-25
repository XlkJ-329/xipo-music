package icu.xinbio.xipo.music.gl

import android.graphics.Bitmap
import android.opengl.GLSurfaceView
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.viewinterop.AndroidView
import icu.xinbio.xipo.music.model.RenderQuality
import icu.xinbio.xipo.music.model.StageMode
import kotlin.math.hypot

/**
 * Pure Native OpenGL ES 3.0 Stage View with 360° touch orbit, 2-finger pinch zoom,
 * and double-tap camera reset (双击回正).
 */
@Composable
fun XipoStageView(
    mode: StageMode,
    quality: RenderQuality,
    playing: Boolean,
    interactive: Boolean,
    fpsLimit: Int,
    cameraMotion: Boolean,
    bloomStrength: Float,
    lyricsState: SpatialLyricsState,
    coverBitmap: Bitmap?,
    palette: StagePalette,
    resetCameraTick: Int,
    onCameraReset: () -> Unit,
    onOrbitChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val renderer = remember { XipoStageRenderer() }

    LaunchedEffect(mode, quality, playing, fpsLimit, cameraMotion, bloomStrength) {
        renderer.desiredMode = mode
        renderer.desiredQuality = quality
        renderer.playing = playing
        renderer.fpsLimit = fpsLimit
        renderer.cameraMotion = cameraMotion
        renderer.bloomStrength = bloomStrength
    }

    LaunchedEffect(lyricsState) {
        renderer.setLyricsState(lyricsState)
    }

    LaunchedEffect(coverBitmap, palette) {
        renderer.setCover(coverBitmap, palette)
    }

    LaunchedEffect(resetCameraTick) {
        if (resetCameraTick > 0) {
            renderer.resetCamera()
            onOrbitChanged(false)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                GLSurfaceView(ctx).apply {
                    setEGLContextClientVersion(3)
                    setEGLConfigChooser(8, 8, 8, 8, 24, 0)
                    preserveEGLContextOnPause = true
                    setRenderer(renderer)
                    renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                }
            },
            update = { /* state pushed atomically via LaunchedEffect */ }
        )

        if (interactive) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(renderer) {
                        var lastTapTime = 0L
                        var lastTapX = 0f
                        var lastTapY = 0f

                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var movedTotal = 0f
                            var multiTouch = false
                            val downX = down.position.x
                            val downY = down.position.y

                            while (true) {
                                val event = awaitPointerEvent()
                                val pressedCount = event.changes.count { it.pressed }
                                if (pressedCount == 0) break

                                if (pressedCount >= 2) {
                                    multiTouch = true
                                    val zoom = event.calculateZoom()
                                    if (zoom != 1f) {
                                        renderer.zoomBy(zoom)
                                        onOrbitChanged(true)
                                    }
                                    val pan = event.calculatePan()
                                    if (pan.x != 0f || pan.y != 0f) {
                                        renderer.orbitBy(pan.x * 0.5f, pan.y * 0.5f)
                                        onOrbitChanged(true)
                                    }
                                    event.changes.forEach { it.consume() }
                                } else {
                                    val pan = event.calculatePan()
                                    val dist = hypot(pan.x, pan.y)
                                    movedTotal += dist
                                    if (dist > 0.2f && !multiTouch) {
                                        renderer.orbitBy(pan.x, pan.y)
                                        onOrbitChanged(true)
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                            }

                            // Double-tap anywhere on stage smoothly resets camera (双击回正)
                            if (!multiTouch && movedTotal < 28f) {
                                val now = System.currentTimeMillis()
                                val dtTap = now - lastTapTime
                                val dPos = hypot(downX - lastTapX, downY - lastTapY)
                                if (dtTap in 40L..420L && dPos < 110f) {
                                    lastTapTime = 0L
                                    renderer.resetCamera()
                                    onOrbitChanged(false)
                                    onCameraReset()
                                } else {
                                    lastTapTime = now
                                    lastTapX = downX
                                    lastTapY = downY
                                }
                            }
                        }
                    }
            )
        }
    }

    DisposableEffect(renderer) {
        onDispose {
            // Surface teardown cleans GL context automatically
        }
    }
}
