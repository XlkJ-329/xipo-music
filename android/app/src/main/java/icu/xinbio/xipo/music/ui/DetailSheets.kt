package icu.xinbio.xipo.music.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import icu.xinbio.xipo.music.data.MusicCategory
import icu.xinbio.xipo.music.data.PersonalRecommender
import icu.xinbio.xipo.music.data.TasteMixWeights
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import icu.xinbio.xipo.music.XipoUiState
import icu.xinbio.xipo.music.model.Track

/**
 * Tactile spring press bounce modifier for crisp native button feel.
 */
fun Modifier.bounceClick(
    pressedScale: Float = 0.92f,
    enabled: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "bounceScale"
    )
    this
        .scale(scale)
        .clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            onClick = onClick
        )
}

/* ============================================================================
 * SONG DETAIL SHEET (Triggered by tapping Cover / Title in bottom-left capsule)
 * ============================================================================ */
/** Smartly splits multi-artist strings (preserving band names like K/DA) into individual clickable artist names. */
fun splitArtistNames(raw: String): List<String> {
    val clean = raw.trim()
    if (clean.isEmpty()) return emptyList()
    val splitter = Regex("\\s+/\\s+|、|\\s+&\\s+|\\s+(?:feat\\.|ft\\.)\\s+|(?<!K)/(?!DA)", RegexOption.IGNORE_CASE)
    return clean.split(splitter).map { it.trim() }.filter { it.isNotBlank() }.distinct()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SongDetailSheet(
    track: Track,
    state: XipoUiState,
    accentColor: Color,
    onDismiss: () -> Unit,
    onTogglePlayTrack: (Track) -> Unit,
    onEnqueueNext: (Track) -> Unit,
    onPlayAlbumList: (List<Track>, Int) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onPickPlaylist: (Track) -> Unit,
    onDownload: () -> Unit,
    onOpenArtist: (String) -> Unit
) {
    val isCurrent = state.activeTrack?.id == track.id
    val isPlaying = isCurrent && state.playback.playing
    val liked = state.favorites.contains(track.id)
    val downloaded = state.cacheStats.downloadedHashes.contains(track.sha256)
    val albumTracks = remember(state.tracks, track.album, track.artist) {
        state.tracks.filter {
            track.album.isNotBlank() && it.album.equals(track.album, ignoreCase = true)
        }.ifEmpty { listOf(track) }
    }
    val artistTokens = remember(track.artist) { splitArtistNames(track.artist) }
    val moreByArtist = remember(state.tracks, artistTokens, albumTracks) {
        val albumIds = albumTracks.map { it.id }.toHashSet()
        val primary = artistTokens.firstOrNull() ?: return@remember emptyList<Track>()
        state.tracks.filter { t ->
            t.id !in albumIds && t.artist.contains(primary, ignoreCase = true)
        }.take(12)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xA603060E))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 820.dp)
                .fillMaxWidth(0.90f)
                .fillMaxHeight(if (albumTracks.size <= 2 && moreByArtist.isEmpty()) 0.56f else 0.78f)
                .clickable(enabled = false) {},
            shape = RoundedCornerShape(24.dp),
            color = Color(0xF60C111C),
            border = BorderStroke(1.dp, Color(0x28FFFFFF)),
            shadowElevation = 32.dp
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0x2238BDF8), Color(0x00000000), Color(0x14000000))
                        )
                    )
                    .padding(22.dp)
            ) {
                val wide = maxWidth >= 620.dp
                Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    // Top bar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Album, null, tint = Color(0xFF7EE0D6), modifier = Modifier.size(18.dp))
                            Text("歌曲详情", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                        Surface(
                            modifier = Modifier.size(32.dp).clip(CircleShape).bounceClick(onClick = onDismiss),
                            shape = CircleShape,
                            color = Color(0x16FFFFFF)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Close, "关闭", tint = Color(0xCCCBD5E1), modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    // Hero Metadata Section
                    if (wide) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SongCoverHero(track = track, size = 148.dp)
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(track.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                // Clickable artist chips -> open each individual ArtistDetailSheet!
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    artistTokens.forEach { artistName ->
                                        Surface(
                                            modifier = Modifier.clip(RoundedCornerShape(999.dp)).bounceClick { onOpenArtist(artistName) },
                                            shape = RoundedCornerShape(999.dp),
                                            color = Color(0x207EE0D6),
                                            border = BorderStroke(1.dp, Color(0x447EE0D6))
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(Icons.Rounded.Person, null, tint = Color(0xFF7EE0D6), modifier = Modifier.size(13.dp))
                                                Text(artistName, color = Color(0xFFE0F7FA), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                                Icon(Icons.Rounded.ChevronRight, null, tint = Color(0x997EE0D6), modifier = Modifier.size(14.dp))
                                            }
                                        }
                                    }
                                }
                                Text(
                                    text = "${track.album.ifBlank { "单曲" }} · ${fmtDuration(track.durationSec)}",
                                    color = Color(0x99CBD5E1),
                                    fontSize = 12.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                // Action pills
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                                    DetailPrimaryPill(
                                        icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        label = if (isPlaying) "暂停播放" else "立即播放",
                                        onClick = { onTogglePlayTrack(track) }
                                    )
                                    DetailGhostPill(Icons.AutoMirrored.Rounded.PlaylistPlay, "下一首", onClick = { onEnqueueNext(track) })
                                    DetailGhostPill(
                                        icon = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                        label = if (liked) "已喜欢" else "喜欢",
                                        tint = if (liked) Color(0xFFF43F5E) else Color.White,
                                        onClick = { onToggleFavorite(track.id) }
                                    )
                                    DetailGhostPill(Icons.AutoMirrored.Rounded.PlaylistAdd, "歌单", onClick = { onPickPlaylist(track) })
                                    DetailGhostPill(
                                        icon = if (downloaded) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                                        label = if (downloaded) "已离线" else "下载",
                                        tint = if (downloaded) Color(0xFF6EE7B7) else Color.White,
                                        onClick = onDownload
                                    )
                                }
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                SongCoverHero(track = track, size = 86.dp)
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(track.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Surface(
                                        modifier = Modifier.clip(RoundedCornerShape(999.dp)).bounceClick {
                                            onOpenArtist(artistTokens.firstOrNull() ?: track.artist)
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        color = Color(0x207EE0D6)
                                    ) {
                                        Row(modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text(track.artist, color = Color(0xFF7EE0D6), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Icon(Icons.Rounded.ChevronRight, null, tint = Color(0xFF7EE0D6), modifier = Modifier.size(14.dp))
                                        }
                                    }
                                    Text("${track.album.ifBlank { "单曲" }} · ${fmtDuration(track.durationSec)}", color = Color(0x88CBD5E1), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                DetailPrimaryPill(
                                    icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    label = if (isPlaying) "暂停" else "播放",
                                    compact = true,
                                    modifier = Modifier.weight(1.02f)
                                ) { onTogglePlayTrack(track) }
                                DetailGhostPill(
                                    icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                    label = "下一首",
                                    compact = true,
                                    modifier = Modifier.weight(1.16f)
                                ) { onEnqueueNext(track) }
                                DetailGhostPill(
                                    icon = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    label = if (liked) "已喜欢" else "喜欢",
                                    tint = if (liked) Color(0xFFF43F5E) else Color.White,
                                    compact = true,
                                    modifier = Modifier.weight(1.0f)
                                ) { onToggleFavorite(track.id) }
                                DetailGhostPill(
                                    icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                    label = "歌单",
                                    compact = true,
                                    modifier = Modifier.weight(1.0f)
                                ) { onPickPlaylist(track) }
                            }
                        }
                    }

                    // Clean Album Tracks + More by Same Artist (no lyric timeline editor!)
                    Text(
                        "同专辑曲目 · ${albumTracks.size} 首",
                        color = Color(0xAACBD5E1),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )

                    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        itemsIndexed(albumTracks, key = { idx, t -> "alb_${t.id}_$idx" }) { idx, item ->
                            val active = item.id == state.activeTrack?.id
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onPlayAlbumList(albumTracks, idx) },
                                shape = RoundedCornerShape(12.dp),
                                color = if (active) Color(0x207EE0D6) else Color(0x0AFFFFFF)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xFF162033)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Rounded.MusicNote, null, tint = Color(0x557EE0D6), modifier = Modifier.size(16.dp))
                                        val rowCover = item.coverUrl.ifBlank { track.coverUrl }
                                        if (rowCover.isNotBlank()) {
                                            AsyncImage(model = rowCover, contentDescription = item.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.title, color = if (active) Color(0xFF7EE0D6) else Color.White, fontSize = 13.5.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(item.artist, color = Color(0x80CBD5E1), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text(fmtDuration(item.durationSec), color = Color(0x78CBD5E1), fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
                                    Icon(
                                        Icons.AutoMirrored.Rounded.PlaylistPlay,
                                        "下一首播放",
                                        tint = Color(0x88CBD5E1),
                                        modifier = Modifier.size(18.dp).bounceClick { onEnqueueNext(item) }
                                    )
                                    val itemLiked = state.favorites.contains(item.id)
                                    Icon(
                                        if (itemLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                        "喜欢",
                                        tint = if (itemLiked) Color(0xFFF43F5E) else Color(0x78CBD5E1),
                                        modifier = Modifier.size(18.dp).bounceClick { onToggleFavorite(item.id) }
                                    )
                                }
                            }
                        }

                        if (moreByArtist.isNotEmpty()) {
                            item(key = "more_header") {
                                Text(
                                    "更多来自 ${artistTokens.firstOrNull() ?: track.artist}",
                                    color = Color(0xAACBD5E1),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
                                )
                            }
                            itemsIndexed(moreByArtist, key = { idx, t -> "more_${t.id}_$idx" }) { idx, item ->
                                val active = item.id == state.activeTrack?.id
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onPlayAlbumList(moreByArtist, idx) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (active) Color(0x207EE0D6) else Color(0x0AFFFFFF)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(RoundedCornerShape(7.dp))
                                                .background(Color(0xFF162033)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Rounded.MusicNote, null, tint = Color(0x557EE0D6), modifier = Modifier.size(16.dp))
                                            if (item.coverUrl.isNotBlank()) {
                                                AsyncImage(model = item.coverUrl, contentDescription = item.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.title, color = if (active) Color(0xFF7EE0D6) else Color.White, fontSize = 13.5.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(item.album.ifBlank { item.artist }, color = Color(0x80CBD5E1), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Text(fmtDuration(item.durationSec), color = Color(0x78CBD5E1), fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
                                        Icon(
                                            Icons.AutoMirrored.Rounded.PlaylistPlay,
                                            "下一首播放",
                                            tint = Color(0x88CBD5E1),
                                            modifier = Modifier.size(18.dp).bounceClick { onEnqueueNext(item) }
                                        )
                                        val itemLiked = state.favorites.contains(item.id)
                                        Icon(
                                            if (itemLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                            "喜欢",
                                            tint = if (itemLiked) Color(0xFFF43F5E) else Color(0x78CBD5E1),
                                            modifier = Modifier.size(18.dp).bounceClick { onToggleFavorite(item.id) }
                                        )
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

/* ============================================================================
 * ARTIST DETAIL PAGE (Triggered by tapping Artist Name in capsule or Song Detail)
 * ============================================================================ */
@Composable
fun ArtistDetailSheet(
    artistName: String,
    state: XipoUiState,
    accentColor: Color,
    onDismiss: () -> Unit,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onEnqueueNext: (Track) -> Unit,
    onOpenSongDetail: (Track) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onPickPlaylist: (Track) -> Unit
) {
    val cleanArtist = artistName.trim()
    val artistTracks = remember(state.tracks, cleanArtist) {
        val exact = state.tracks.filter { t ->
            t.artist.equals(cleanArtist, ignoreCase = true) ||
                t.artist.split("/", "、", "&", " feat. ", " ft. ").any { it.trim().equals(cleanArtist, ignoreCase = true) }
        }
        exact.ifEmpty {
            state.tracks.filter { it.artist.contains(cleanArtist, ignoreCase = true) }
        }
    }
    val albums = remember(artistTracks) {
        artistTracks.groupBy { it.album.ifBlank { "精选单曲" } }.entries
            .map { (name, list) -> Triple(name, list.firstOrNull { it.coverUrl.isNotBlank() }?.coverUrl ?: "", list) }
            .sortedByDescending { it.third.size }
    }
    var selectedAlbum by remember { mutableStateOf<String?>(null) }
    val shownTracks = remember(artistTracks, selectedAlbum) {
        if (selectedAlbum == null) artistTracks
        else artistTracks.filter { it.album.ifBlank { "精选单曲" } == selectedAlbum }
    }
    val heroCover = artistTracks.firstOrNull { it.coverUrl.isNotBlank() }?.coverUrl ?: ""

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xA603060E))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 900.dp)
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.84f)
                .clickable(enabled = false) {},
            shape = RoundedCornerShape(24.dp),
            color = Color(0xF60C111C),
            border = BorderStroke(1.dp, Color(0x28FFFFFF)),
            shadowElevation = 32.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0x2434D399), Color(0x00000000), Color(0x10000000))
                        )
                    )
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Hero Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.weight(1f)) {
                        Surface(
                            modifier = Modifier.size(72.dp),
                            shape = CircleShape,
                            color = Color(0xFF182236),
                            border = BorderStroke(2.dp, Color(0x557EE0D6))
                        ) {
                            if (heroCover.isNotBlank()) {
                                AsyncImage(model = heroCover, contentDescription = cleanArtist, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            } else {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(cleanArtist.take(2), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(cleanArtist, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${artistTracks.size} 首 · ${albums.size} 张专辑", color = Color(0x99CBD5E1), fontSize = 12.5.sp)
                        }
                    }
                    Surface(
                        modifier = Modifier.size(32.dp).clip(CircleShape).bounceClick(onClick = onDismiss),
                        shape = CircleShape,
                        color = Color(0x16FFFFFF)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Close, "关闭", tint = Color(0xCCCBD5E1), modifier = Modifier.size(18.dp))
                        }
                    }
                }

                // Horizontal Album Shelf
                if (albums.size > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("TA 的专辑 (${albums.size})", color = Color(0xAACBD5E1), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        if (selectedAlbum != null) {
                            Text(
                                "查看全部歌曲",
                                color = Color(0xFF7EE0D6),
                                fontSize = 12.sp,
                                modifier = Modifier.clickable { selectedAlbum = null }
                            )
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(end = 6.dp)) {
                        items(albums, key = { it.first }) { (albName, cover, list) ->
                            val isSel = selectedAlbum == albName
                            Surface(
                                modifier = Modifier
                                    .width(120.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .bounceClick { selectedAlbum = if (isSel) null else albName },
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSel) Color(0x287EE0D6) else Color(0x10FFFFFF),
                                border = BorderStroke(1.dp, if (isSel) Color(0x777EE0D6) else Color(0x18FFFFFF))
                            ) {
                                Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(92.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(0xFF162033))
                                    ) {
                                        if (cover.isNotBlank()) {
                                            AsyncImage(model = cover, contentDescription = albName, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                        }
                                    }
                                    Text(albName, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${list.size} 首", color = Color(0x78CBD5E1), fontSize = 10.5.sp)
                                }
                            }
                        }
                    }
                }

                // Track list header with Play All button on the top-right (below albums)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (selectedAlbum != null) "专辑《$selectedAlbum》· ${shownTracks.size} 首" else "全部曲目 · ${shownTracks.size} 首",
                        color = Color(0xAACBD5E1),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    DetailPrimaryPill(Icons.Rounded.PlayArrow, "播放") {
                        if (shownTracks.isNotEmpty()) {
                            onPlayTracks(shownTracks, 0)
                            onDismiss()
                        }
                    }
                }
                LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    itemsIndexed(shownTracks, key = { idx, t -> "art_${t.id}_$idx" }) { idx, item ->
                        val active = item.id == state.activeTrack?.id
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onPlayTracks(shownTracks, idx) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) Color(0x227EE0D6) else Color(0x0BFFFFFF)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0xFF162033))
                                        .clickable { onOpenSongDetail(item) }
                                ) {
                                    if (item.coverUrl.isNotBlank()) {
                                        AsyncImage(model = item.coverUrl, contentDescription = item.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.title, color = if (active) Color(0xFF7EE0D6) else Color.White, fontSize = 13.5.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(item.album.ifBlank { "单曲" }, color = Color(0x80CBD5E1), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Text(fmtDuration(item.durationSec), color = Color(0x78CBD5E1), fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
                                Icon(
                                    Icons.AutoMirrored.Rounded.PlaylistPlay,
                                    "下一首播放",
                                    tint = Color(0x88CBD5E1),
                                    modifier = Modifier.size(19.dp).bounceClick { onEnqueueNext(item) }
                                )
                                val liked = state.favorites.contains(item.id)
                                Icon(
                                    if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    "喜欢",
                                    tint = if (liked) Color(0xFFF43F5E) else Color(0x78CBD5E1),
                                    modifier = Modifier.size(18.dp).bounceClick { onToggleFavorite(item.id) }
                                )
                                Icon(
                                    Icons.AutoMirrored.Rounded.PlaylistAdd,
                                    "加入歌单",
                                    tint = Color(0x88CBD5E1),
                                    modifier = Modifier.size(19.dp).bounceClick { onPickPlaylist(item) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PersonalRadarSheet(
    state: XipoUiState,
    accentColor: Color,
    onDismiss: () -> Unit,
    onPlayAt: (Int) -> Unit,
    onEnqueueNext: (Track) -> Unit,
    onOpenSongDetail: (Track) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onPickPlaylist: (Track) -> Unit,
    onLoadMore: () -> Unit,
    onRefresh: () -> Unit,
    onUpdateWeight: (MusicCategory, Float) -> Unit,
    onApplyPreset: (Boolean, TasteMixWeights?) -> Unit
) {
    val tracks = state.personalRadarTracks
    val listState = rememberLazyListState()
    var showTune by remember { mutableStateOf(false) }
    val todayMin = state.todayListenSec / 60
    val topArtist = remember(state.tracks, state.favorites, state.history) {
        PersonalRecommender.topArtist(state.tracks, state.favorites, state.history)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xA603060E))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 900.dp)
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.84f)
                .clickable(enabled = false) {},
            shape = RoundedCornerShape(24.dp),
            color = Color(0xF60C111C),
            border = BorderStroke(1.dp, Color(0x28FFFFFF)),
            shadowElevation = 32.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(accentColor.copy(alpha = 0.14f), Color(0x00000000), Color(0x10000000))
                        )
                    )
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.AutoAwesome, null, tint = Color(0xFF7EE0D6), modifier = Modifier.size(19.dp))
                            Text("私人推荐", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                            if (topArtist != null) {
                                Surface(shape = RoundedCornerShape(999.dp), color = Color(0x1C7EE0D6)) {
                                    Text(
                                        "常听 $topArtist",
                                        color = Color(0xFF9AFCE0),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            "今日已听 $todayMin 分钟 · ${state.todayTracksPlayed} 首",
                            color = Color(0x99CBD5E1),
                            fontSize = 12.sp
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            modifier = Modifier.height(32.dp).clip(RoundedCornerShape(999.dp)).bounceClick { showTune = !showTune },
                            shape = RoundedCornerShape(999.dp),
                            color = if (showTune) Color(0x2E7EE0D6) else Color(0x16FFFFFF),
                            border = BorderStroke(1.dp, if (showTune) Color(0x667EE0D6) else Color(0x22FFFFFF))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(Icons.Rounded.Tune, null, tint = if (showTune) Color(0xFF9AFCE0) else Color.White, modifier = Modifier.size(15.dp))
                                Text("调比例", color = if (showTune) Color(0xFF9AFCE0) else Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                        Surface(
                            modifier = Modifier.size(32.dp).clip(CircleShape).bounceClick(onClick = onDismiss),
                            shape = CircleShape,
                            color = Color(0x16FFFFFF)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Close, "关闭", tint = Color(0xCCCBD5E1), modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                // Expandable Taste Ratio Sliders (国语 / 粤语 / 英语 / 日韩 / 纯音乐)
                if (showTune) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0x12FFFFFF),
                        border = BorderStroke(1.dp, Color(0x1EFFFFFF))
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                val presets = listOf(
                                    Triple("按习惯自动", true, null),
                                    Triple("华语偏多", false, TasteMixWeights(0.60f, 0.22f, 0.10f, 0.04f, 0.04f)),
                                    Triple("欧美氛围", false, TasteMixWeights(0.18f, 0.06f, 0.62f, 0.06f, 0.08f)),
                                    Triple("深夜纯音乐", false, TasteMixWeights(0.15f, 0.05f, 0.15f, 0.05f, 0.60f))
                                )
                                presets.forEach { (label, isAuto, mix) ->
                                    val active = isAuto && state.tasteAutoMode
                                    Surface(
                                        modifier = Modifier.clip(RoundedCornerShape(999.dp)).bounceClick {
                                            onApplyPreset(isAuto, mix)
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (active) Color(0x2E7EE0D6) else Color(0x14FFFFFF),
                                        border = BorderStroke(1.dp, if (active) Color(0x667EE0D6) else Color(0x1EFFFFFF))
                                    ) {
                                        Text(
                                            label,
                                            color = if (active) Color(0xFF9AFCE0) else Color(0xDDE2E8F0),
                                            fontSize = 11.5.sp,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                            MusicCategory.entries.forEach { cat ->
                                val w = state.tasteMix.weightOf(cat)
                                val pct = state.tasteMix.normalizedPercent(cat)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(cat.label, color = Color(0xDDE2E8F0), fontSize = 12.sp, modifier = Modifier.width(44.dp))
                                    Slider(
                                        value = w,
                                        onValueChange = { onUpdateWeight(cat, it) },
                                        valueRange = 0f..1f,
                                        modifier = Modifier.weight(1f).height(26.dp),
                                        colors = SliderDefaults.colors(
                                            thumbColor = Color.White,
                                            activeTrackColor = Color(0xFF7EE0D6),
                                            inactiveTrackColor = Color(0x24FFFFFF)
                                        )
                                    )
                                    Text(
                                        "$pct%",
                                        color = Color(0xAACBD5E1),
                                        fontSize = 11.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        modifier = Modifier.width(34.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // List Action Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("已加载 ${tracks.size} 首", color = Color(0xAACBD5E1), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        DetailGhostPill(Icons.Rounded.Refresh, "换一批") { onRefresh() }
                        DetailPrimaryPill(Icons.Rounded.PlayArrow, "播放") {
                            if (tracks.isNotEmpty()) {
                                onPlayAt(0)
                                onDismiss()
                            }
                        }
                    }
                }

                // Infinite Auto-Extending Track Feed
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    itemsIndexed(tracks, key = { idx, t -> "rad_${t.id}_$idx" }) { idx, item ->
                        val active = item.id == state.activeTrack?.id
                        val catLabel = remember(item.id) { PersonalRecommender.classify(item).label }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onPlayAt(idx) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) Color(0x227EE0D6) else Color(0x0BFFFFFF)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0xFF162033))
                                        .clickable { onOpenSongDetail(item) }
                                ) {
                                    if (item.coverUrl.isNotBlank()) {
                                        AsyncImage(model = item.coverUrl, contentDescription = item.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.title, color = if (active) Color(0xFF7EE0D6) else Color.White, fontSize = 13.5.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${item.artist} · $catLabel", color = Color(0x80CBD5E1), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Text(fmtDuration(item.durationSec), color = Color(0x78CBD5E1), fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
                                Icon(
                                    Icons.AutoMirrored.Rounded.PlaylistPlay,
                                    "下一首播放",
                                    tint = Color(0x88CBD5E1),
                                    modifier = Modifier.size(19.dp).bounceClick { onEnqueueNext(item) }
                                )
                                val liked = state.favorites.contains(item.id)
                                Icon(
                                    if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    "喜欢",
                                    tint = if (liked) Color(0xFFF43F5E) else Color(0x78CBD5E1),
                                    modifier = Modifier.size(18.dp).bounceClick { onToggleFavorite(item.id) }
                                )
                                Icon(
                                    Icons.AutoMirrored.Rounded.PlaylistAdd,
                                    "加入歌单",
                                    tint = Color(0x88CBD5E1),
                                    modifier = Modifier.size(19.dp).bounceClick { onPickPlaylist(item) }
                                )
                            }
                        }
                    }

                    if (tracks.size < state.tracks.size) {
                        item(key = "load_more_footer") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("播放至列表末尾时自动加载新歌", color = Color(0x55CBD5E1), fontSize = 11.5.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SongCoverHero(track: Track, size: androidx.compose.ui.unit.Dp) {
    Surface(
        modifier = Modifier.size(size),
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF162033),
        border = BorderStroke(1.2.dp, Color(0x34FFFFFF)),
        shadowElevation = 20.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(listOf(Color(0xFF1A2842), Color(0xFF0E1626)))
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = Color(0x667EE0D6),
                modifier = Modifier.size(size * 0.34f)
            )
            if (track.coverUrl.isNotBlank()) {
                AsyncImage(model = track.coverUrl, contentDescription = track.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun DetailMetaChip(text: String, highlight: Boolean = false) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (highlight) Color(0x227EE0D6) else Color(0x14FFFFFF),
        border = BorderStroke(0.8.dp, if (highlight) Color(0x447EE0D6) else Color(0x20FFFFFF))
    ) {
        Text(
            text,
            color = if (highlight) Color(0xFF9AFCE0) else Color(0xBBCBD5E1),
            fontSize = 10.5.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun DetailPrimaryPill(
    icon: ImageVector,
    label: String,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.height(if (compact) 34.dp else 36.dp).clip(RoundedCornerShape(999.dp)).bounceClick(onClick = onClick),
        shape = RoundedCornerShape(999.dp),
        color = Color.Transparent
    ) {
        Row(
            modifier = Modifier
                .background(Brush.horizontalGradient(listOf(Color(0xFF38BDF8), Color(0xFF34D399))))
                .padding(horizontal = if (compact) 6.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp, Alignment.CenterHorizontally)
        ) {
            Icon(icon, null, tint = Color(0xFF06101B), modifier = Modifier.size(if (compact) 15.dp else 17.dp))
            Text(
                label,
                color = Color(0xFF06101B),
                fontSize = if (compact) 11.5.sp else 12.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun DetailGhostPill(
    icon: ImageVector,
    label: String,
    tint: Color = Color.White,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.height(if (compact) 34.dp else 36.dp).clip(RoundedCornerShape(999.dp)).bounceClick(onClick = onClick),
        shape = RoundedCornerShape(999.dp),
        color = Color(0x16FFFFFF),
        border = BorderStroke(1.dp, Color(0x22FFFFFF))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (compact) 6.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp, Alignment.CenterHorizontally)
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(if (compact) 14.dp else 16.dp))
            Text(
                label,
                color = Color(0xFFE2E8F0),
                fontSize = if (compact) 11.5.sp else 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
