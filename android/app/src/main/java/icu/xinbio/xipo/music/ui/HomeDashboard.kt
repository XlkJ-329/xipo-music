package icu.xinbio.xipo.music.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import icu.xinbio.xipo.music.ListPanelTab
import icu.xinbio.xipo.music.XipoUiState
import icu.xinbio.xipo.music.data.MusicCategory
import icu.xinbio.xipo.music.data.PersonalRecommender
import icu.xinbio.xipo.music.model.Track

@Composable
fun HomeDashboard(
    state: XipoUiState,
    onPlayList: (List<Track>, Int, String?) -> Unit,
    onOpenTab: (ListPanelTab) -> Unit,
    onOpenPlaylistDetail: (String) -> Unit,
    onOpenPersonalRadar: () -> Unit,
    onPlayPersonalRadar: () -> Unit,
    onJumpUpNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val allTracks = state.tracks
    val recommended = state.personalRadarTracks.ifEmpty { allTracks.take(24) }
    val frequent = if (allTracks.size > 6) allTracks.drop(3).take(16) else allTracks
    val roam = if (allTracks.size > 12) allTracks.reversed().take(20) else allTracks

    val upNext = state.upNextTrack ?: recommended.firstOrNull()
    val todayMin = state.todayListenSec / 60

    val recCover = recommended.firstOrNull { it.coverUrl.isNotBlank() }?.coverUrl
    val plCover = state.playlists.firstNotNullOfOrNull { pl ->
        pl.trackIds.firstNotNullOfOrNull { tid -> state.trackMap[tid]?.coverUrl?.takeIf { it.isNotBlank() } }
    } ?: frequent.firstOrNull { it.coverUrl.isNotBlank() }?.coverUrl
    val recentCover = state.history.firstOrNull()?.let { state.trackMap[it.trackId]?.coverUrl }
        ?: roam.firstOrNull { it.coverUrl.isNotBlank() }?.coverUrl
    val posterCoverPool = remember(state.activeTrack?.coverUrl, state.playlists, state.personalRadarIds, state.history, state.tracks) {
        val map = state.trackMap
        val out = LinkedHashSet<String>()
        state.activeTrack?.coverUrl?.takeIf { it.isNotBlank() }?.let { out.add(it) }
        state.history.take(8).mapNotNull { map[it.trackId]?.coverUrl }.filter { it.isNotBlank() }.forEach { out.add(it) }
        state.personalRadarIds.take(10).mapNotNull { map[it]?.coverUrl }.filter { it.isNotBlank() }.forEach { out.add(it) }
        for (pl in state.playlists) {
            pl.trackIds.firstNotNullOfOrNull { map[it]?.coverUrl?.takeIf { u -> u.isNotBlank() } }?.let { out.add(it) }
        }
        out.take(16)
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .widthIn(max = 1140.dp)
                .fillMaxWidth()
        ) {
        val isWide = maxWidth >= 720.dp

        if (isWide) {
            // Exact 0.3.19 Zero-Scroll Tablet / Landscape Bento Dashboard
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                ShanhaiClockCard(
                    activeCoverUrl = state.activeTrack?.coverUrl,
                    coverPool = posterCoverPool,
                    modifier = Modifier
                        .weight(0.32f)
                        .fillMaxHeight()
                )

                Column(
                    modifier = Modifier
                        .weight(0.68f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Row 1: 5 True Rounded-Square Glass Shortcut Cards in Landscape
                    val rightW = (this@BoxWithConstraints.maxWidth - 14.dp) * 0.68f
                    val availH = this@BoxWithConstraints.maxHeight
                    val sqSize = minOf((rightW - 40.dp) / 5f, (availH * 0.25f).coerceAtLeast(116.dp))
                    val infoRowH = (availH * 0.115f).coerceIn(72.dp, 88.dp)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(sqSize),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ShortcutTile(
                            label = "个性推荐",
                            icon = Icons.Rounded.GraphicEq,
                            tint = Color(0xFF34D399),
                            coverUrl = recCover,
                            selected = false,
                            onClick = onPlayPersonalRadar,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        ShortcutTile(
                            label = "我的歌单",
                            icon = Icons.Rounded.QueueMusic,
                            tint = Color(0xFF818CF8),
                            coverUrl = plCover,
                            selected = state.panelOpen && state.panelTab == ListPanelTab.PLAYLISTS,
                            onClick = { onOpenTab(ListPanelTab.PLAYLISTS) },
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        ShortcutTile(
                            label = "我喜欢",
                            icon = Icons.Rounded.FavoriteBorder,
                            tint = Color(0xFFF472B6),
                            coverUrl = null,
                            selected = state.panelOpen && state.panelTab == ListPanelTab.LIKES,
                            onClick = { onOpenTab(ListPanelTab.LIKES) },
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        ShortcutTile(
                            label = "离线下载",
                            icon = Icons.Rounded.Download,
                            tint = Color(0xFF38BDF8),
                            coverUrl = null,
                            selected = state.panelOpen && state.panelTab == ListPanelTab.DOWNLOADS,
                            onClick = { onOpenTab(ListPanelTab.DOWNLOADS) },
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        ShortcutTile(
                            label = "最近播放",
                            icon = Icons.Rounded.History,
                            tint = Color(0xFFFBBF24),
                            coverUrl = recentCover,
                            selected = state.panelOpen && state.panelTab == ListPanelTab.RECENT,
                            onClick = { onOpenTab(ListPanelTab.RECENT) },
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    }

                    // Row 2: 2 Generous-Height Status Bars
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(infoRowH),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        InfoPillCard(
                            left = "私人推荐",
                            right = "今日 $todayMin 分钟 · 调比例 ›",
                            showPlayDot = false,
                            onClick = onOpenPersonalRadar,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        InfoPillCard(
                            left = "接下来播放",
                            right = upNext?.title ?: "点击开启推荐",
                            showPlayDot = true,
                            onClick = onJumpUpNext,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    }

                    // Row 3: Personal Playlists Horizontal Shelf (falls back to category recommendations ONLY when user has 0 playlists)
                    CommonPlaylistsSection(
                        state = state,
                        onPlayList = onPlayList,
                        onOpenPlaylistDetail = onOpenPlaylistDetail,
                        onOpenPlaylistsTab = { onOpenTab(ListPanelTab.PLAYLISTS) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                }
            }
        } else {
            // Redesigned Flagship Mobile Portrait Bento Layout (100% fits above dock on all phones with zero playlist cutoff!)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ShanhaiClockCard(
                    activeCoverUrl = state.activeTrack?.coverUrl,
                    coverPool = posterCoverPool,
                    compact = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(142.dp)
                )

                // All 5 glass shortcut tiles in one crisp row (matching tablet parity)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(68.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    ShortcutTile(
                        label = "推荐", icon = Icons.Rounded.GraphicEq, tint = Color(0xFF34D399),
                        coverUrl = recCover, selected = false, compact = true,
                        onClick = onPlayPersonalRadar,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    ShortcutTile(
                        label = "歌单", icon = Icons.Rounded.QueueMusic, tint = Color(0xFF818CF8),
                        coverUrl = plCover, selected = state.panelOpen && state.panelTab == ListPanelTab.PLAYLISTS, compact = true,
                        onClick = { onOpenTab(ListPanelTab.PLAYLISTS) },
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    ShortcutTile(
                        label = "喜欢", icon = Icons.Rounded.FavoriteBorder, tint = Color(0xFFF472B6),
                        coverUrl = null, selected = state.panelOpen && state.panelTab == ListPanelTab.LIKES, compact = true,
                        onClick = { onOpenTab(ListPanelTab.LIKES) },
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    ShortcutTile(
                        label = "下载", icon = Icons.Rounded.Download, tint = Color(0xFF38BDF8),
                        coverUrl = null, selected = state.panelOpen && state.panelTab == ListPanelTab.DOWNLOADS, compact = true,
                        onClick = { onOpenTab(ListPanelTab.DOWNLOADS) },
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    ShortcutTile(
                        label = "最近", icon = Icons.Rounded.History, tint = Color(0xFFFBBF24),
                        coverUrl = recentCover, selected = state.panelOpen && state.panelTab == ListPanelTab.RECENT, compact = true,
                        onClick = { onOpenTab(ListPanelTab.RECENT) },
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }

                // Side-by-side 2-column compact Bento status cards
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CompactStatusCard(
                        eyebrow = "私人推荐",
                        value = "今日 $todayMin 分钟 · 调比例 ›",
                        showPlayDot = false,
                        onClick = onOpenPersonalRadar,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    CompactStatusCard(
                        eyebrow = "接下来播放",
                        value = upNext?.title ?: "点击开启推荐",
                        showPlayDot = true,
                        onClick = onJumpUpNext,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }

                CommonPlaylistsSection(
                    state = state,
                    onPlayList = onPlayList,
                    onOpenPlaylistDetail = onOpenPlaylistDetail,
                    onOpenPlaylistsTab = { onOpenTab(ListPanelTab.PLAYLISTS) },
                    compact = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                )
                Spacer(Modifier.height(4.dp))
            }
        }
        }
    }
}

@Composable
private fun ShortcutTile(
    label: String,
    icon: ImageVector,
    tint: Color,
    coverUrl: String?,
    selected: Boolean,
    onClick: () -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(if (compact) 15.dp else 18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(if (compact) 15.dp else 18.dp),
        color = if (selected) Color(0x30FFFFFF) else Color(0xB80A111D),
        border = BorderStroke(1.dp, if (selected) Color(0x66FFFFFF) else Color(0x1EFFFFFF))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(if (compact) 6.dp else 10.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(if (compact) 36.dp else 54.dp)
                    .clip(RoundedCornerShape(if (compact) 10.dp else 14.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(tint.copy(alpha = 0.20f), tint.copy(alpha = 0.08f))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = tint,
                    modifier = Modifier.size(if (compact) 18.dp else 22.dp)
                )
                if (!coverUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = coverUrl,
                        contentDescription = label,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            Spacer(Modifier.height(if (compact) 6.dp else 10.dp))
            Text(
                text = label,
                color = Color(0xF0F1F5F9),
                fontSize = if (compact) 11.sp else 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CompactStatusCard(
    eyebrow: String,
    value: String,
    showPlayDot: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = Color(0xCC0A0F1B),
        border = BorderStroke(1.dp, Color(0x1BFFFFFF))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 13.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = eyebrow,
                color = Color(0x88CBD5E1),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = value,
                    color = Color.White,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (showPlayDot) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color(0x287EE0D6)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "播放",
                            tint = Color(0xFF7EE0D6),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoPillCard(
    left: String,
    right: String,
    showPlayDot: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = Color(0xCC0A0F1B),
        border = BorderStroke(1.dp, Color(0x1BFFFFFF))
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = left,
                color = Color(0x99CBD5E1),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = right,
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (showPlayDot) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(Color(0x287EE0D6)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "播放",
                            tint = Color(0xFF7EE0D6),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    }
}

private data class HomePlaylistCardItem(
    val id: String,
    val playlistId: String?,
    val title: String,
    val tracks: List<Track>,
    val tint: Color
)

@Composable
private fun CommonPlaylistsSection(
    state: XipoUiState,
    onPlayList: (List<Track>, Int, String?) -> Unit,
    onOpenPlaylistDetail: (String) -> Unit,
    onOpenPlaylistsTab: () -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val hasPersonal = state.playlists.isNotEmpty()
    val palette = listOf(
        Color(0xFF0E7490),
        Color(0xFF9F1239),
        Color(0xFF4338CA),
        Color(0xFF0F766E),
        Color(0xFF92400E),
        Color(0xFF6D28D9)
    )

    val itemsList = remember(state.playlists, state.tracks) {
        val map = state.trackMap
        if (state.playlists.isNotEmpty()) {
            state.playlists.mapIndexed { idx, pl ->
                HomePlaylistCardItem(
                    id = "user_${pl.id}",
                    playlistId = pl.id,
                    title = pl.name,
                    tracks = pl.trackIds.mapNotNull { map[it] },
                    tint = palette[idx % palette.size]
                )
            }
        } else {
            // Only show curated category playlists when user has ZERO personal playlists
            val buckets = listOf(
                Triple("rec_mandarin", "国语精选", MusicCategory.MANDARIN),
                Triple("rec_cantonese", "粤语经典", MusicCategory.CANTONESE),
                Triple("rec_english", "欧美热单", MusicCategory.ENGLISH),
                Triple("rec_jpkr", "日韩氛围", MusicCategory.JPKR),
                Triple("rec_inst", "深夜纯音乐", MusicCategory.INSTRUMENTAL)
            )
            buckets.mapIndexedNotNull { idx, (id, title, cat) ->
                val list = state.tracks.filter { PersonalRecommender.classify(it) == cat }.take(30)
                if (list.isEmpty()) null
                else HomePlaylistCardItem(id, null, title, list, palette[idx % palette.size])
            }.ifEmpty {
                listOf(HomePlaylistCardItem("rec_all", null, "精选曲库", state.tracks.take(30), palette[0]))
            }
        }
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        color = Color(0xCC0A0F1B),
        border = BorderStroke(1.dp, Color(0x1BFFFFFF))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (compact) 14.dp else 16.dp, vertical = if (compact) 10.dp else 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (hasPersonal) "我的歌单" else "推荐歌单",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (hasPersonal) "管理 ›" else "新建歌单 ›",
                    color = Color(0x88CBD5E1),
                    fontSize = 12.sp,
                    modifier = Modifier.clickable(onClick = onOpenPlaylistsTab)
                )
            }
            Spacer(Modifier.height(if (compact) 8.dp else 12.dp))
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                val maxCoverByW = if (compact) (maxWidth - 20.dp) / 2.95f else (maxWidth - 28.dp) / 3.15f
                val maxCoverByH = (maxHeight - if (compact) 46.dp else 40.dp).coerceAtLeast(if (compact) 82.dp else 96.dp)
                val coverSquare = minOf(maxCoverByW, maxCoverByH)

                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(itemsList, key = { it.id }) { card ->
                        val cover = card.tracks.firstOrNull { it.coverUrl.isNotBlank() }?.coverUrl
                        val sub = if (card.tracks.isEmpty()) "暂无歌曲" else "${card.tracks.size} 首"

                        Column(
                            modifier = Modifier
                                .width(coverSquare)
                                .clickable {
                                    if (card.playlistId != null) {
                                        onOpenPlaylistDetail(card.playlistId)
                                    } else if (card.tracks.isNotEmpty()) {
                                        onPlayList(card.tracks, 0, card.title)
                                    } else {
                                        onOpenPlaylistsTab()
                                    }
                                }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(coverSquare)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(card.tint.copy(alpha = 0.65f), Color(0xFF0E1729))
                                        )
                                    )
                            ) {
                                Icon(
                                    Icons.Rounded.QueueMusic,
                                    null,
                                    tint = Color(0x55FFFFFF),
                                    modifier = Modifier.size(36.dp).align(Alignment.Center)
                                )
                                if (!cover.isNullOrBlank()) {
                                    AsyncImage(
                                        model = cover,
                                        contentDescription = card.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(8.dp)
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xA6080D16))
                                        .clickable {
                                            if (card.tracks.isNotEmpty()) onPlayList(card.tracks, 0, card.title)
                                            else if (card.playlistId != null) onOpenPlaylistDetail(card.playlistId)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = "播放",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = card.title,
                                color = Color.White,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = sub,
                                color = Color(0x88CBD5E1),
                                fontSize = 11.5.sp,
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
