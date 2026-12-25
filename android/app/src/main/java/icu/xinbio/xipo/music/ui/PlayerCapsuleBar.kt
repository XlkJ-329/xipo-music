package icu.xinbio.xipo.music.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import icu.xinbio.xipo.music.ListPanelTab
import icu.xinbio.xipo.music.XipoUiState
import icu.xinbio.xipo.music.model.AudioEnhanceMode
import icu.xinbio.xipo.music.model.AudioQualityTier
import icu.xinbio.xipo.music.model.RepeatMode
import kotlin.math.roundToInt

fun fmtDuration(sec: Double): String {
    if (sec.isNaN() || sec < 0.0) return "0:00"
    val total = sec.toInt()
    val m = total / 60
    val s = total % 60
    return "$m:${s.toString().padStart(2, '0')}"
}

/**
 * Dynamic centered short luminous progress pill shown in minimal hidden-UI mode.
 * Gently breathes when playing; tapping smoothly springs back into the full player capsule.
 */
@Composable
fun MinimalEdgeStatusBar(
    progress: Float,
    playing: Boolean,
    onRestore: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "minimalPillPulse")
    val pulse by infinite.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = AnimRepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )
    val smoothProg by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "minimalProg"
    )
    val glowAlpha = if (playing) pulse else 0.55f

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .bounceClick(pressedScale = 0.94f, onClick = onRestore),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            modifier = Modifier
                .padding(bottom = 16.dp)
                .width(172.dp)
                .height(6.dp),
            shape = RoundedCornerShape(999.dp),
            color = Color(0x36FFFFFF),
            border = BorderStroke(0.6.dp, Color(0x30FFFFFF)),
            shadowElevation = if (playing) 10.dp else 4.dp
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(smoothProg.coerceAtLeast(0.05f))
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color(0xFF67E8F9).copy(alpha = glowAlpha),
                                    Color(0xFFA7F3D0).copy(alpha = glowAlpha),
                                    Color.White.copy(alpha = glowAlpha)
                                )
                            )
                        )
                )
            }
        }
    }
}

@Composable
fun PlayerCapsuleBar(
    state: XipoUiState,
    accentColor: Color,
    onSeekRatio: (Float) -> Unit,
    onOpenSongDetail: () -> Unit,
    onOpenArtistDetail: (String) -> Unit,
    onTogglePlay: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleLike: () -> Unit,
    onPickPlaylist: () -> Unit,
    onDownload: () -> Unit,
    onOpenQueue: () -> Unit,
    onToggleLyricsPop: () -> Unit,
    onToggleVolumePop: () -> Unit,
    onToggleQualityPop: () -> Unit = {},
    onHideMinimal: () -> Unit,
    onTogglePureMode: () -> Unit,
    onAdjustOffsetMs: (Int) -> Unit,
    onResetOffset: () -> Unit,
    onToggleLyricsVisible: () -> Unit,
    onResetCamera: () -> Unit,
    onSetVolume: (Float) -> Unit,
    onVolumeAnchorX: (Float) -> Unit = {},
    onLyricsAnchorX: (Float) -> Unit = {},
    onQualityAnchorX: (Float) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val active = state.activeTrack
    val pb = state.playback
    val dur = if (pb.durationSec > 0) pb.durationSec else (active?.durationSec ?: 0.0)
    val progress = if (dur > 0.0) (pb.currentTimeSec / dur).toFloat().coerceIn(0f, 1f) else 0f
    val liked = active != null && state.favorites.contains(active.id)
    val downloaded = active != null && state.cacheStats.downloadedHashes.contains(active.sha256)

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedContent(
            targetState = state.pureMode,
            transitionSpec = {
                (fadeIn(tween(240)) + scaleIn(initialScale = 0.94f, animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow)))
                    .togetherWith(fadeOut(tween(180)) + scaleOut(targetScale = 0.96f, animationSpec = tween(180)))
            },
            label = "capsulePureTransition"
        ) { isPure ->
            if (isPure) {
                // ==================== PURE IMMERSIVE COMPACT CAPSULE ====================
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    Surface(
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .widthIn(max = 468.dp)
                            .fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = Color(0xD811141C),
                        border = BorderStroke(1.dp, Color(0x1EFFFFFF)),
                        shadowElevation = 18.dp
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) {
                            ScrubProgressRail(progress = progress, onSeekRatio = onSeekRatio)
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CapIconButton(Icons.Rounded.SkipPrevious, "上一首", onClick = onPrev)
                                    PlayOrbButton(playing = pb.playing, loading = pb.loading, onClick = onTogglePlay)
                                    CapIconButton(Icons.Rounded.SkipNext, "下一首", onClick = onNext)
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    CapIconButton(
                                        icon = Icons.Rounded.CenterFocusStrong,
                                        desc = "退出纯净模式",
                                        boxActive = true,
                                        onClick = onTogglePureMode
                                    )
                                    Text(
                                        text = "${fmtDuration(pb.currentTimeSec)} / ${fmtDuration(dur)}",
                                        color = Color(0xB8CBD5E1),
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                // ==================== FULL FLOATING CAPSULE (Popovers float outside in MainActivity so Home NEVER squishes!) ====================
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .widthIn(max = 1140.dp)
                            .fillMaxWidth(),
                        horizontalAlignment = Alignment.End
                    ) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(22.dp),
                            color = Color(0xEB0B0F1A),
                            border = BorderStroke(1.dp, Color(0x26FFFFFF)),
                            shadowElevation = 24.dp
                        ) {
                            BoxWithConstraints(modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)) {
                                val isWide = maxWidth >= 700.dp

                                Column(modifier = Modifier.fillMaxWidth()) {
                                    ScrubProgressRail(progress = progress, onSeekRatio = onSeekRatio)
                                    Spacer(Modifier.height(8.dp))

                                    if (isWide) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            // Left: Cover + Title -> Song Detail Sheet; Artist -> Artist Detail Sheet
                                            Row(
                                                modifier = Modifier.weight(1f),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(40.dp)
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(Color(0xFF182032))
                                                        .bounceClick(pressedScale = 0.90f) {
                                                            if (active == null) onTogglePlay() else onOpenSongDetail()
                                                        },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(Icons.Rounded.MusicNote, null, tint = Color(0x557EE0D6), modifier = Modifier.size(18.dp))
                                                    val coverModel: Any? = state.activeCoverBitmap ?: active?.coverUrl?.takeIf { it.isNotBlank() }
                                                    if (coverModel != null) {
                                                        AsyncImage(
                                                            model = coverModel,
                                                            contentDescription = active?.title,
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier.fillMaxSize()
                                                        )
                                                    }
                                                }
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Row(
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(6.dp))
                                                            .bounceClick(pressedScale = 0.97f) {
                                                                if (active == null) onTogglePlay() else onOpenSongDetail()
                                                            },
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Text(
                                                            text = active?.title ?: "汐珀音乐",
                                                            color = Color.White,
                                                            fontSize = 13.5.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f, fill = false)
                                                        )
                                                        if (active != null) {
                                                            val enhance = state.settings.audioEnhance
                                                            val pillLabel = when (enhance) {
                                                                AudioEnhanceMode.MASTER -> enhance.shortLabel
                                                                AudioEnhanceMode.SPATIAL -> enhance.shortLabel
                                                                AudioEnhanceMode.PURE -> state.settings.audioQuality.shortLabel
                                                            }
                                                            val pillAccent = when (enhance) {
                                                                AudioEnhanceMode.MASTER -> Color(0xFFF0D49C)
                                                                AudioEnhanceMode.SPATIAL -> Color(0xFF7EE0D6)
                                                                AudioEnhanceMode.PURE -> null
                                                            }
                                                            QualityPillButton(
                                                                label = pillLabel,
                                                                active = state.qualityPopOpen,
                                                                highlightTint = pillAccent,
                                                                onClick = onToggleQualityPop,
                                                                modifier = Modifier.onGloballyPositioned { coords ->
                                                                    onQualityAnchorX(coords.positionInRoot().x + coords.size.width * 0.5f)
                                                                }
                                                            )
                                                        }
                                                    }
                                                    if (active != null) {
                                                        val artistNames = remember(active.artist) { splitArtistNames(active.artist) }
                                                        Row(
                                                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            artistNames.forEachIndexed { aIdx, name ->
                                                                if (aIdx > 0) {
                                                                    Text(" / ", color = Color(0x66CBD5E1), fontSize = 11.5.sp)
                                                                }
                                                                Text(
                                                                    text = name,
                                                                    color = Color(0xB8CBD5E1),
                                                                    fontSize = 11.5.sp,
                                                                    maxLines = 1,
                                                                    modifier = Modifier
                                                                        .clip(RoundedCornerShape(4.dp))
                                                                        .clickable { onOpenArtistDetail(name) }
                                                                        .padding(horizontal = 1.dp, vertical = 1.dp)
                                                                )
                                                            }
                                                            Icon(
                                                                Icons.Rounded.ChevronRight,
                                                                "歌手页",
                                                                tint = Color(0x70CBD5E1),
                                                                modifier = Modifier.size(13.dp)
                                                            )
                                                        }
                                                    } else {
                                                        Text(
                                                            text = "点击播放开启无损声场",
                                                            color = Color(0xA6CBD5E1),
                                                            fontSize = 11.5.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            }

                                            // Center: Strictly Symmetrical 2-1-2 Transport (⇄ ⏮ [▶] ⏭ ☰) pinned dead-center!
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                val effMode = state.effectiveRepeatMode
                                                val repIcon = when (effMode) {
                                                    RepeatMode.ONE -> Icons.Rounded.RepeatOne
                                                    RepeatMode.SHUFFLE -> Icons.Rounded.Shuffle
                                                    RepeatMode.SEQUENCE -> Icons.Rounded.Repeat
                                                }
                                                CapIconButton(
                                                    icon = repIcon,
                                                    desc = "播放模式",
                                                    tint = if (effMode != RepeatMode.SEQUENCE) Color(0xFF7EE0D6) else Color(0xFFCBD5E1),
                                                    onClick = onCycleRepeat
                                                )
                                                CapIconButton(Icons.Rounded.SkipPrevious, "上一首", onClick = onPrev)
                                                PlayOrbButton(playing = pb.playing, loading = pb.loading, onClick = onTogglePlay)
                                                CapIconButton(Icons.Rounded.SkipNext, "下一首", onClick = onNext)
                                                CapIconButton(
                                                    icon = Icons.Rounded.QueueMusic,
                                                    desc = "播放队列",
                                                    tint = if (state.panelOpen && state.panelTab == ListPanelTab.QUEUE) Color(0xFF7EE0D6) else Color(0xFFCBD5E1),
                                                    boxActive = state.panelOpen,
                                                    onClick = onOpenQueue
                                                )
                                            }

                                            // Right: Extra track actions (♡ + ↓) + utility controls (词 🔊 ≡ ⛶) + Time
                                            Row(
                                                modifier = Modifier.weight(1f),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.End)
                                            ) {
                                                val heartScale by animateFloatAsState(
                                                    targetValue = if (liked) 1.12f else 1.0f,
                                                    animationSpec = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium),
                                                    label = "heartPop"
                                                )
                                                CapIconButton(
                                                    icon = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                                    desc = "喜欢",
                                                    tint = if (liked) Color(0xFFF43F5E) else Color(0xFFCBD5E1),
                                                    iconScale = heartScale,
                                                    onClick = onToggleLike
                                                )
                                                CapIconButton(Icons.Rounded.Add, "加入歌单", onClick = onPickPlaylist)
                                                CapIconButton(
                                                    icon = Icons.Rounded.Download,
                                                    desc = "离线下载",
                                                    tint = if (downloaded) Color(0xFF6EE7B7) else Color(0xFFCBD5E1),
                                                    onClick = onDownload
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .padding(horizontal = 3.dp)
                                                        .width(1.dp)
                                                        .height(16.dp)
                                                        .background(Color(0x22FFFFFF))
                                                )
                                                val lyrBg by animateColorAsState(
                                                    if (state.lyricsPopOpen) Color(0x28FFFFFF) else Color.Transparent,
                                                    tween(180), label = "lyrBg"
                                                )
                                                val lyrTint by animateColorAsState(
                                                    if (state.lyricsPopOpen) Color.White
                                                    else if (state.showStageLyrics && !state.showHome) Color(0xFF7EE0D6)
                                                    else Color(0xFFCBD5E1),
                                                    tween(180), label = "lyrTint"
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .onGloballyPositioned { coords ->
                                                            onLyricsAnchorX(coords.positionInRoot().x + coords.size.width * 0.5f)
                                                        }
                                                        .clip(RoundedCornerShape(9.dp))
                                                        .background(lyrBg)
                                                        .bounceClick(onClick = onToggleLyricsPop),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(text = "词", color = lyrTint, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                                }
                                                Box(
                                                    modifier = Modifier.onGloballyPositioned { coords ->
                                                        onVolumeAnchorX(coords.positionInRoot().x + coords.size.width * 0.5f)
                                                    }
                                                ) {
                                                    CapIconButton(
                                                        icon = if (state.settings.volume <= 0.01f) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                                                        desc = "音量",
                                                        boxActive = state.volumePopOpen,
                                                        onClick = onToggleVolumePop
                                                    )
                                                }
                                                CapIconButton(
                                                    icon = Icons.Rounded.FilterList,
                                                    desc = "隐藏界面仅留动态短条",
                                                    onClick = onHideMinimal
                                                )
                                                CapIconButton(
                                                    icon = Icons.Rounded.CenterFocusStrong,
                                                    desc = "纯净舞台模式",
                                                    onClick = onTogglePureMode
                                                )
                                                Spacer(Modifier.width(3.dp))
                                                Text(
                                                    text = "${fmtDuration(pb.currentTimeSec)} / ${fmtDuration(dur)}",
                                                    color = Color(0xB8CBD5E1),
                                                    fontSize = 11.5.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    } else {
                                        // Redesigned Flagship Phone Portrait 2-Row Capsule Bar (zero title truncation, 100% control parity!)
                                        val isFav = active != null && state.favorites.contains(active.id)
                                        val effectiveRepeat = state.effectiveRepeatMode
                                        val enhance = state.settings.audioEnhance
                                        val pillLabel = when (enhance) {
                                            AudioEnhanceMode.MASTER -> enhance.shortLabel
                                            AudioEnhanceMode.SPATIAL -> enhance.shortLabel
                                            AudioEnhanceMode.PURE -> state.settings.audioQuality.shortLabel
                                        }
                                        val pillAccent = when (enhance) {
                                            AudioEnhanceMode.MASTER -> Color(0xFFF0D49C)
                                            AudioEnhanceMode.SPATIAL -> Color(0xFF7EE0D6)
                                            AudioEnhanceMode.PURE -> null
                                        }
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            // Row 1: Full readable track info + Quality/Enhance pill + Like & Add-to-Playlist
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(9.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(40.dp)
                                                        .clip(RoundedCornerShape(9.dp))
                                                        .background(Color(0xFF182032))
                                                        .bounceClick { if (active == null) onTogglePlay() else onOpenSongDetail() }
                                                ) {
                                                    val coverModel: Any? = state.activeCoverBitmap ?: active?.coverUrl?.takeIf { it.isNotBlank() }
                                                    if (coverModel != null) {
                                                        AsyncImage(
                                                            model = coverModel,
                                                            contentDescription = active?.title,
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier.fillMaxSize()
                                                        )
                                                    }
                                                }
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Text(
                                                            text = active?.title ?: "汐珀音乐",
                                                            color = Color.White,
                                                            fontSize = 13.5.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier
                                                                .weight(1f, fill = false)
                                                                .clickable { if (active == null) onTogglePlay() else onOpenSongDetail() }
                                                        )
                                                        if (active != null) {
                                                            QualityPillButton(
                                                                label = pillLabel,
                                                                active = state.qualityPopOpen,
                                                                highlightTint = pillAccent,
                                                                onClick = onToggleQualityPop,
                                                                modifier = Modifier.onGloballyPositioned { coords ->
                                                                    onQualityAnchorX(coords.positionInRoot().x + coords.size.width * 0.5f)
                                                                }
                                                            )
                                                        }
                                                    }
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Text(
                                                            text = active?.artist ?: "轻点播放开启无损声场",
                                                            color = Color(0x99CBD5E1),
                                                            fontSize = 11.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier
                                                                .weight(1f, fill = false)
                                                                .clickable(enabled = active != null) { active?.let { onOpenArtistDetail(it.artist) } }
                                                        )
                                                        if (dur > 0.0) {
                                                            Text(
                                                                text = "${fmtDuration(pb.currentTimeSec)} / ${fmtDuration(dur)}",
                                                                color = Color(0x78CBD5E1),
                                                                fontSize = 10.sp,
                                                                fontFamily = FontFamily.Monospace,
                                                                maxLines = 1
                                                            )
                                                        }
                                                    }
                                                }
                                                CapIconButton(
                                                    icon = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                                    desc = "喜欢",
                                                    tint = if (isFav) Color(0xFFF472B6) else Color(0xB8CBD5E1),
                                                    onClick = onToggleLike
                                                )
                                                CapIconButton(
                                                    icon = Icons.Rounded.Add,
                                                    desc = "加入歌单",
                                                    tint = Color(0xB8CBD5E1),
                                                    onClick = onPickPlaylist
                                                )
                                                CapIconButton(
                                                    icon = Icons.Rounded.FilterList,
                                                    desc = "隐藏界面仅留动态短条",
                                                    tint = Color(0xB8CBD5E1),
                                                    onClick = onHideMinimal
                                                )
                                            }

                                            // Row 2: Perfectly symmetric transport bar — Play Orb mathematically DEAD CENTER (3 left + Play + 3 right)
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(
                                                    modifier = Modifier.weight(1f),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceEvenly
                                                ) {
                                                    CapIconButton(
                                                        icon = when (effectiveRepeat) {
                                                            RepeatMode.SEQUENCE -> Icons.Rounded.Repeat
                                                            RepeatMode.SHUFFLE -> Icons.Rounded.Shuffle
                                                            RepeatMode.ONE -> Icons.Rounded.RepeatOne
                                                        },
                                                        desc = "播放模式",
                                                        tint = if (effectiveRepeat == RepeatMode.SEQUENCE) Color(0x99CBD5E1) else Color(0xFF7EE0D6),
                                                        onClick = onCycleRepeat
                                                    )
                                                    Box(
                                                        modifier = Modifier
                                                            .size(30.dp)
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .background(if (state.lyricsPopOpen) Color(0x28FFFFFF) else Color.Transparent)
                                                            .onGloballyPositioned { coords ->
                                                                onLyricsAnchorX(coords.positionInRoot().x + coords.size.width * 0.5f)
                                                            }
                                                            .bounceClick(onClick = onToggleLyricsPop),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Text(
                                                            "词",
                                                            color = if (state.showStageLyrics || state.lyricsPopOpen) Color(0xFF7EE0D6) else Color(0xB8CBD5E1),
                                                            fontSize = 13.5.sp,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                    CapIconButton(Icons.Rounded.SkipPrevious, "上一首", onClick = onPrev)
                                                }

                                                PlayOrbButton(playing = pb.playing, loading = pb.loading, onClick = onTogglePlay)

                                                Row(
                                                    modifier = Modifier.weight(1f),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceEvenly
                                                ) {
                                                    CapIconButton(Icons.Rounded.SkipNext, "下一首", onClick = onNext)
                                                    Box(
                                                        modifier = Modifier.onGloballyPositioned { coords ->
                                                            onVolumeAnchorX(coords.positionInRoot().x + coords.size.width * 0.5f)
                                                        }
                                                    ) {
                                                        CapIconButton(
                                                            icon = if (state.settings.volume <= 0.01f) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                                                            desc = "音量",
                                                            tint = if (state.volumePopOpen) Color(0xFF7EE0D6) else Color(0xB8CBD5E1),
                                                            onClick = onToggleVolumePop
                                                        )
                                                    }
                                                    CapIconButton(Icons.Rounded.QueueMusic, "播放队列", onClick = onOpenQueue)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScrubProgressRail(
    progress: Float,
    onSeekRatio: (Float) -> Unit
) {
    val latestSeek by rememberUpdatedState(onSeekRatio)
    var dragging by remember { mutableStateOf(false) }
    var dragRatio by remember { mutableFloatStateOf(progress.coerceIn(0f, 1f)) }
    val targetRatio = if (dragging) dragRatio else progress.coerceIn(0f, 1f)
    val smoothProg by animateFloatAsState(
        targetValue = targetRatio,
        animationSpec = tween(if (dragging) 0 else 120, easing = FastOutSlowInEasing),
        label = "scrubProg"
    )
    val railHeight = if (dragging) 5.dp else 3.5.dp

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(20.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val r = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    dragRatio = r
                    latestSeek(r)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        val r = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        dragRatio = r
                        latestSeek(r)
                    },
                    onDragEnd = {
                        latestSeek(dragRatio)
                        dragging = false
                    },
                    onDragCancel = { dragging = false }
                ) { change, _ ->
                    change.consume()
                    val r = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    dragRatio = r
                    latestSeek(r)
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val barWidth = maxWidth
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(railHeight)
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0x26FFFFFF))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(smoothProg)
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xFF7EE0D6), Color(0xFFF8FAFC))
                        )
                    )
            )
        }
        val thumbSize = if (dragging) 12.dp else 8.dp
        val thumbOffset = ((barWidth - thumbSize) * smoothProg).coerceAtLeast(0.dp)
        Box(
            modifier = Modifier
                .padding(start = thumbOffset)
                .size(thumbSize)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

@Composable
private fun QualityPillButton(
    label: String,
    active: Boolean,
    highlightTint: Color? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = highlightTint ?: Color(0xFF7EE0D6)
    val lit = active || highlightTint != null
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .bounceClick(pressedScale = 0.92f, onClick = onClick),
        shape = RoundedCornerShape(6.dp),
        color = if (lit) accent.copy(alpha = if (active) 0.24f else 0.16f) else Color(0x18FFFFFF),
        border = BorderStroke(0.8.dp, if (lit) accent.copy(alpha = if (active) 0.65f else 0.45f) else Color(0x26FFFFFF))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                color = if (lit) accent else Color(0xE8F1F5F9),
                fontSize = 9.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = "音质与听感",
                tint = if (lit) accent.copy(alpha = 0.85f) else Color(0x99CBD5E1),
                modifier = Modifier.size(11.dp)
            )
        }
    }
}

@Composable
private fun SpecBadge(text: String, highlight: Boolean) {
    Surface(
        shape = RoundedCornerShape(5.dp),
        color = if (highlight) Color(0x1EFFFFFF) else Color(0x10FFFFFF),
        border = BorderStroke(0.8.dp, Color(0x22FFFFFF))
    ) {
        Text(
            text = text,
            color = if (highlight) Color(0xFFF1F5F9) else Color(0xB8CBD5E1),
            fontSize = 9.5.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun CapIconButton(
    icon: ImageVector,
    desc: String,
    tint: Color = Color(0xFFCBD5E1),
    boxActive: Boolean = false,
    iconScale: Float = 1f,
    onClick: () -> Unit
) {
    val bgColor by animateColorAsState(
        targetValue = if (boxActive) Color(0x28FFFFFF) else Color.Transparent,
        animationSpec = tween(180),
        label = "capBtnBg"
    )
    val iconColor by animateColorAsState(
        targetValue = if (boxActive) Color.White else tint,
        animationSpec = tween(180),
        label = "capBtnTint"
    )
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(bgColor)
            .bounceClick(pressedScale = 0.86f, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = desc,
            tint = iconColor,
            modifier = Modifier.size(18.dp).scale(iconScale)
        )
    }
}

@Composable
private fun PlayOrbButton(playing: Boolean, loading: Boolean, onClick: () -> Unit) {
    val orbBg by animateColorAsState(
        targetValue = if (playing) Color(0x30FFFFFF) else Color(0x20FFFFFF),
        animationSpec = tween(220),
        label = "playOrbBg"
    )
    val orbBorder by animateColorAsState(
        targetValue = if (playing) Color(0x887EE0D6) else Color(0x55FFFFFF),
        animationSpec = tween(220),
        label = "playOrbBorder"
    )
    Surface(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .bounceClick(pressedScale = 0.88f, onClick = onClick),
        shape = CircleShape,
        color = orbBg,
        border = BorderStroke(1.3.dp, orbBorder)
    ) {
        Box(contentAlignment = Alignment.Center) {
            AnimatedContent(
                targetState = if (loading) 0 else if (playing) 1 else 2,
                transitionSpec = {
                    (fadeIn(tween(150)) + scaleIn(initialScale = 0.72f))
                        .togetherWith(fadeOut(tween(120)) + scaleOut(targetScale = 0.72f))
                },
                label = "playIconMorph"
            ) { stateCode ->
                when (stateCode) {
                    0 -> CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = Color.White,
                        strokeWidth = 2.dp
                    )
                    1 -> Icon(Icons.Rounded.Pause, "暂停", tint = Color.White, modifier = Modifier.size(21.dp))
                    else -> Icon(Icons.Rounded.PlayArrow, "播放", tint = Color.White, modifier = Modifier.size(21.dp))
                }
            }
        }
    }
}

@Composable
fun PlayerFloatingPopovers(
    state: XipoUiState,
    volumeAnchorXPx: Float,
    lyricsAnchorXPx: Float,
    qualityAnchorXPx: Float = 0f,
    onAdjustOffsetMs: (Int) -> Unit,
    onResetOffset: () -> Unit,
    onToggleLyricsVisible: () -> Unit,
    onResetCamera: () -> Unit,
    onSetVolume: (Float) -> Unit,
    onSelectQuality: (AudioQualityTier) -> Unit = {},
    onSelectEnhance: (AudioEnhanceMode) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val active = state.activeTrack
    val density = LocalDensity.current
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val maxWPx = with(density) { maxWidth.toPx() }
        val padPx = with(density) { 12.dp.toPx() }

        // Lock anchor X when popover opens so label width changes (e.g. "无损 SQ" -> "臻品母带") NEVER shift the open popover!
        val lockedQualAnchorX = remember(state.qualityPopOpen) { qualityAnchorXPx }
        val qualWidthPx = with(density) { 264.dp.toPx() }
        val qualX = if (lockedQualAnchorX > 0f) {
            (lockedQualAnchorX - qualWidthPx * 0.5f).coerceIn(padPx, (maxWPx - qualWidthPx - padPx).coerceAtLeast(padPx))
        } else with(density) { 116.dp.toPx() }

        AnimatedVisibility(
            visible = state.qualityPopOpen && !state.pureMode && !state.dockHidden,
            enter = fadeIn(tween(180)) + slideInVertically(initialOffsetY = { it / 4 }) + scaleIn(initialScale = 0.94f),
            exit = fadeOut(tween(140)) + slideOutVertically(targetOffsetY = { it / 5 }) + scaleOut(targetScale = 0.96f),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset { IntOffset(qualX.roundToInt(), 0) }
        ) {
            AudioQualityPopover(
                selectedQuality = state.settings.audioQuality,
                selectedEnhance = state.settings.audioEnhance,
                onSelectQuality = onSelectQuality,
                onSelectEnhance = onSelectEnhance
            )
        }

        // Lyrics calibration popover centered directly over the "词" button
        val lyrWidthPx = with(density) { 256.dp.toPx() }
        val lyrX = if (lyricsAnchorXPx > 0f) {
            (lyricsAnchorXPx - lyrWidthPx * 0.5f).coerceIn(padPx, (maxWPx - lyrWidthPx - padPx).coerceAtLeast(padPx))
        } else (maxWPx - lyrWidthPx - with(density) { 132.dp.toPx() }).coerceAtLeast(padPx)

        AnimatedVisibility(
            visible = state.lyricsPopOpen && !state.pureMode && !state.dockHidden,
            enter = fadeIn(tween(180)) + slideInVertically(initialOffsetY = { it / 4 }) + scaleIn(initialScale = 0.94f),
            exit = fadeOut(tween(140)) + slideOutVertically(targetOffsetY = { it / 5 }) + scaleOut(targetScale = 0.96f),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset { IntOffset(lyrX.roundToInt(), 0) }
        ) {
            LyricsCalibrationPopover(
                trackTitle = active?.title ?: "暂无播放曲目",
                offsetMs = state.settings.lyricsOffsetMs,
                lyricsVisible = state.showStageLyrics && !state.showHome,
                onStep = onAdjustOffsetMs,
                onReset = onResetOffset,
                onToggleVisible = onToggleLyricsVisible,
                onResetCamera = onResetCamera
            )
        }

        // Vertical volume popover centered directly over the "🔊" button
        val volWidthPx = with(density) { 46.dp.toPx() }
        val volX = if (volumeAnchorXPx > 0f) {
            (volumeAnchorXPx - volWidthPx * 0.5f).coerceIn(padPx, (maxWPx - volWidthPx - padPx).coerceAtLeast(padPx))
        } else (maxWPx - volWidthPx - with(density) { 165.dp.toPx() }).coerceAtLeast(padPx)

        AnimatedVisibility(
            visible = state.volumePopOpen && !state.lyricsPopOpen && !state.pureMode && !state.dockHidden,
            enter = fadeIn(tween(180)) + expandVertically(expandFrom = Alignment.Bottom) + scaleIn(initialScale = 0.92f),
            exit = fadeOut(tween(140)) + shrinkVertically(shrinkTowards = Alignment.Bottom),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset { IntOffset(volX.roundToInt(), 0) }
        ) {
            VerticalVolumePopover(
                volume = state.settings.volume,
                onSetVolume = onSetVolume
            )
        }
    }
}

@Composable
private fun AudioQualityPopover(
    selectedQuality: AudioQualityTier,
    selectedEnhance: AudioEnhanceMode,
    onSelectQuality: (AudioQualityTier) -> Unit,
    onSelectEnhance: (AudioEnhanceMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.width(264.dp),
        shape = RoundedCornerShape(16.dp),
        color = Color(0xF60B0F1A),
        border = BorderStroke(1.dp, Color(0x28FFFFFF)),
        shadowElevation = 24.dp
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(
                "听感增强",
                color = Color.White,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
            )
            AudioEnhanceMode.entries.forEach { mode ->
                val isSel = mode == selectedEnhance
                val modeTint = when (mode) {
                    AudioEnhanceMode.MASTER -> Color(0xFFF0D49C)
                    AudioEnhanceMode.SPATIAL -> Color(0xFF7EE0D6)
                    AudioEnhanceMode.PURE -> Color(0xFF94A3B8)
                }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(11.dp))
                        .bounceClick(pressedScale = 0.96f) { onSelectEnhance(mode) },
                    shape = RoundedCornerShape(11.dp),
                    color = if (isSel) modeTint.copy(alpha = 0.18f) else Color(0x0EFFFFFF),
                    border = BorderStroke(0.8.dp, if (isSel) modeTint.copy(alpha = 0.60f) else Color(0x16FFFFFF))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                mode.title,
                                color = if (isSel) (if (mode == AudioEnhanceMode.PURE) Color.White else modeTint) else Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                mode.subtitle,
                                color = Color(0x80CBD5E1),
                                fontSize = 10.5.sp
                            )
                        }
                        if (isSel) {
                            Icon(
                                Icons.Rounded.Check,
                                "当前模式",
                                tint = if (mode == AudioEnhanceMode.PURE) Color(0xFF7EE0D6) else modeTint,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp)
                    .height(0.8.dp)
                    .background(Color(0x1AFFFFFF))
            )

            Text(
                "音源品质",
                color = Color(0xAACBD5E1),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                AudioQualityTier.entries.forEach { tier ->
                    val isSel = tier == selectedQuality
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .bounceClick(pressedScale = 0.96f) { onSelectQuality(tier) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSel) Color(0x227EE0D6) else Color(0x0EFFFFFF),
                        border = BorderStroke(0.8.dp, if (isSel) Color(0x667EE0D6) else Color(0x16FFFFFF))
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    tier.shortLabel,
                                    color = if (isSel) Color(0xFF9AFCE0) else Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (isSel) {
                                    Icon(Icons.Rounded.Check, null, tint = Color(0xFF7EE0D6), modifier = Modifier.size(13.dp))
                                }
                            }
                            Text(
                                tier.subtitle,
                                color = Color(0x75CBD5E1),
                                fontSize = 9.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LyricsCalibrationPopover(
    trackTitle: String,
    offsetMs: Int,
    lyricsVisible: Boolean,
    onStep: (Int) -> Unit,
    onReset: () -> Unit,
    onToggleVisible: () -> Unit,
    onResetCamera: () -> Unit,
    modifier: Modifier = Modifier
) {
    val offsetLabel = if (offsetMs == 0) "0.0s"
    else "${if (offsetMs > 0) "+" else ""}${String.format("%.1f", offsetMs / 1000.0)}s"

    Surface(
        modifier = modifier.width(256.dp),
        shape = RoundedCornerShape(16.dp),
        color = Color(0xEB101520),
        border = BorderStroke(1.dp, Color(0x26FFFFFF)),
        shadowElevation = 24.dp
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("歌词校准", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                Text(offsetLabel, color = Color(0xCCE2E8F0), fontSize = 12.5.sp, fontFamily = FontFamily.Monospace)
            }
            Text(
                text = trackTitle,
                color = Color(0x88CBD5E1),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CalibBtn("-0.1", Modifier.weight(1f)) { onStep(-100) }
                CalibBtn("0", Modifier.weight(1f)) { onReset() }
                CalibBtn("+0.1", Modifier.weight(1f)) { onStep(100) }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CalibBtn(if (lyricsVisible) "隐藏立体歌词" else "显示立体歌词", Modifier.weight(1f), onToggleVisible)
                CalibBtn("回正 3D 视角", Modifier.weight(1f), onResetCamera)
            }
        }
    }
}

@Composable
private fun CalibBtn(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .bounceClick(pressedScale = 0.93f, onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = Color(0x16FFFFFF),
        border = BorderStroke(0.8.dp, Color(0x1EFFFFFF))
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, color = Color(0xFFF1F5F9), fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun VerticalVolumePopover(
    volume: Float,
    onSetVolume: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val pct = (volume * 100f).roundToInt().coerceIn(0, 100)
    Surface(
        modifier = modifier.width(46.dp),
        shape = RoundedCornerShape(23.dp),
        color = Color(0xEB101520),
        border = BorderStroke(1.dp, Color(0x26FFFFFF)),
        shadowElevation = 24.dp
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "$pct",
                color = Color(0xCCE2E8F0),
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
            Box(
                modifier = Modifier
                    .width(34.dp)
                    .height(124.dp)
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            val v = (1f - offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            onSetVolume(v)
                        }
                    }
                    .pointerInput(Unit) {
                        detectVerticalDragGestures { change, _ ->
                            change.consume()
                            val v = (1f - change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            onSetVolume(v)
                        }
                    },
                contentAlignment = Alignment.BottomCenter
            ) {
                Box(
                    modifier = Modifier
                        .width(5.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0x28FFFFFF)),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(volume.coerceIn(0f, 1f))
                            .background(Color.White)
                    )
                }
                Box(
                    modifier = Modifier
                        .padding(bottom = (110.dp * volume.coerceIn(0f, 1f)))
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                )
            }
        }
    }
}
