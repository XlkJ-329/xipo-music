package icu.xinbio.xipo.music.ui

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import coil.compose.AsyncImage
import icu.xinbio.xipo.music.BuildConfig
import icu.xinbio.xipo.music.ListPanelTab
import icu.xinbio.xipo.music.R
import icu.xinbio.xipo.music.XipoUiState
import icu.xinbio.xipo.music.model.AccentTheme
import icu.xinbio.xipo.music.model.AppSettings
import icu.xinbio.xipo.music.model.CatalogSourceMode
import icu.xinbio.xipo.music.model.LyricsDisplayMode
import icu.xinbio.xipo.music.model.LyricsFontId
import icu.xinbio.xipo.music.model.LyricsPreset
import icu.xinbio.xipo.music.model.RenderQuality
import icu.xinbio.xipo.music.model.StageMode
import icu.xinbio.xipo.music.model.Track

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TopHeaderAndSearch(
    state: XipoUiState,
    accentColor: Color = Color(0xFF7EE0D6),
    onBrandClick: () -> Unit,
    onQueryChange: (String) -> Unit,
    onFocusChange: (Boolean) -> Unit,
    onCommitTerm: (String) -> Unit,
    onClearHistory: () -> Unit,
    onPlayResults: (List<Track>, Int, String?) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onEnqueueNext: (Track) -> Unit,
    onPickPlaylist: (Track) -> Unit,
    onToggleHome: () -> Unit,
    onToggleSettings: () -> Unit,
    onOpenAuth: () -> Unit,
    showResetPill: Boolean = false,
    onResetCamera: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isCompact = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 600
    val inStage = !state.showHome
    val showSearchPill = !inStage || state.searchFocused
    val focusManager = LocalFocusManager.current
    val searchFocusRequester = remember { FocusRequester() }
    LaunchedEffect(state.searchFocused, inStage) {
        if (!state.searchFocused) {
            focusManager.clearFocus(force = true)
        } else if (inStage) {
            delay(40)
            runCatching { searchFocusRequester.requestFocus() }
        }
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = if (isCompact) 14.dp else 18.dp, vertical = if (isCompact) 8.dp else 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Row 1: Brand / stage search trigger left, centered search pill (wide only), right action buttons
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
        ) {
            // Left Brand on Home; compact search trigger on portrait Stage
            if (!inStage) {
                Row(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onBrandClick)
                        .padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    XipoBrandIcon(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(7.dp))
                    )
                    Text(
                        text = "汐珀音乐",
                        color = Color.White,
                        fontSize = if (isCompact) 15.sp else 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            } else if (isCompact && !state.searchFocused) {
                Box(modifier = Modifier.align(Alignment.CenterStart)) {
                    GlassCircleBtn(
                        active = false,
                        onClick = { onFocusChange(true) }
                    ) {
                        Icon(Icons.Rounded.Search, "唤起搜索框", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
            }

            // Wide-screen dead-center search pill (portrait renders dedicated Row 2 below so it NEVER collides!)
            if (!isCompact) {
                if (showSearchPill) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .then(
                                if (state.searchFocused) {
                                    Modifier.fillMaxWidth(0.28f).widthIn(min = 216.dp, max = 316.dp)
                                } else {
                                    Modifier.fillMaxWidth(0.22f).widthIn(min = 156.dp, max = 252.dp)
                                }
                            )
                            .height(34.dp),
                        shape = RoundedCornerShape(999.dp),
                        color = if (state.searchFocused) Color(0xE8101624) else Color(0xB80C111D),
                        border = BorderStroke(1.dp, if (state.searchFocused) Color(0x557EE0D6) else Color(0x22FFFFFF))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = Color(0x88CBD5E1),
                                modifier = Modifier.size(16.dp)
                            )
                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                if (state.searchQuery.isEmpty()) {
                                    Text(
                                        text = "搜歌曲、歌手、专辑或拼音",
                                        color = Color(0x70CBD5E1),
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = state.searchQuery,
                                    onValueChange = onQueryChange,
                                    singleLine = true,
                                    textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                                    cursorBrush = SolidColor(Color(0xFF7EE0D6)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(searchFocusRequester)
                                        .onFocusChanged { if (it.isFocused) onFocusChange(true) }
                                )
                            }
                            if (state.searchQuery.isNotBlank()) {
                                Text(
                                    text = "${state.searchResults.size} 首",
                                    color = Color(0xFF7EE0D6),
                                    fontSize = 11.5.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "清空",
                                    tint = Color(0xAACBD5E1),
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable { onQueryChange("") }
                                )
                            } else if (state.searchFocused) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "收起搜索",
                                    tint = Color(0x99CBD5E1),
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable {
                                            focusManager.clearFocus(force = true)
                                            onFocusChange(false)
                                        }
                                )
                            }
                        }
                    }
                } else {
                    // Invisible top-center hit area in Stage mode: tapping reveals & focuses the compact search bar
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxWidth(0.26f)
                            .widthIn(min = 176.dp, max = 276.dp)
                            .height(42.dp)
                            .semantics { contentDescription = "唤起搜索框" }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onFocusChange(true) }
                    )
                }
            }

            // Right Glass Action Buttons
            Row(
                modifier = Modifier.align(Alignment.CenterEnd),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GlassCircleBtn(
                    active = state.showHome,
                    onClick = onToggleHome
                ) {
                    Icon(Icons.Rounded.Home, "首页 / 3D 舞台", tint = Color.White, modifier = Modifier.size(18.dp))
                }
                GlassCircleBtn(
                    active = state.settingsOpen,
                    onClick = onToggleSettings
                ) {
                    Icon(Icons.Rounded.Settings, "设置", tint = Color.White, modifier = Modifier.size(18.dp))
                }
                // Top-Right Login / Username + Avatar Glass Pill
                Surface(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onOpenAuth),
                    shape = RoundedCornerShape(999.dp),
                    color = Color(0xA60E1320),
                    border = BorderStroke(1.dp, Color(0x24FFFFFF))
                ) {
                    Row(
                        modifier = Modifier.padding(
                            start = if (state.user != null) 6.dp else 14.dp,
                            end = 14.dp
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        if (state.user != null) {
                            UserAvatarCircle(
                                avatarPath = state.userAvatarPath,
                                avatarVersion = state.userAvatarVersion,
                                initials = state.user.username.take(1).uppercase(),
                                sizeDp = 24,
                                accentColor = accentColor
                            )
                        }
                        Text(
                            text = state.user?.username ?: "登录",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 86.dp)
                        )
                    }
                }
            }
        }

        // Compact Portrait Row 2: Dedicated sleek full-width search bar (zero collision with top buttons!)
        if (isCompact && showSearchPill) {
            Spacer(Modifier.height(8.dp))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp),
                shape = RoundedCornerShape(999.dp),
                color = if (state.searchFocused) Color(0xE8101624) else Color(0xB80C111D),
                border = BorderStroke(1.dp, if (state.searchFocused) Color(0x557EE0D6) else Color(0x22FFFFFF))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = Color(0x88CBD5E1),
                        modifier = Modifier.size(15.dp)
                    )
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (state.searchQuery.isEmpty()) {
                            Text(
                                text = "搜歌曲、歌手、别称或拼音",
                                color = Color(0x70CBD5E1),
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = state.searchQuery,
                            onValueChange = onQueryChange,
                            singleLine = true,
                            textStyle = TextStyle(color = Color.White, fontSize = 12.5.sp),
                            cursorBrush = SolidColor(Color(0xFF7EE0D6)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(searchFocusRequester)
                                .onFocusChanged { if (it.isFocused) onFocusChange(true) }
                        )
                    }
                    if (state.searchQuery.isNotBlank()) {
                        Text(
                            text = "${state.searchResults.size} 首",
                            color = Color(0xFF7EE0D6),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "清空",
                            tint = Color(0xAACBD5E1),
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { onQueryChange("") }
                        )
                    } else if (state.searchFocused) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "收起搜索",
                            tint = Color(0x99CBD5E1),
                            modifier = Modifier
                                .size(16.dp)
                                .clickable {
                                    focusManager.clearFocus(force = true)
                                    onFocusChange(false)
                                }
                        )
                    }
                }
            }
        }

        // Sleek Compact Search Dropdown (works on Home & Stage, auto-collapses on outside tap!)
        if (state.searchFocused) {
            Spacer(Modifier.height(8.dp))
            val isQueryEmpty = state.searchQuery.isBlank()
            Surface(
                modifier = Modifier
                    .then(
                        if (isCompact) Modifier.fillMaxWidth()
                        else Modifier.fillMaxWidth(0.28f).widthIn(min = 216.dp, max = 316.dp)
                    )
                    .then(
                        if (isQueryEmpty) Modifier.heightIn(min = 68.dp, max = 132.dp)
                        else Modifier.heightIn(min = 84.dp, max = 248.dp)
                    ),
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFA090D17),
                border = BorderStroke(1.dp, Color(0x28FFFFFF)),
                shadowElevation = 24.dp
            ) {
                if (isQueryEmpty) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("搜索历史", color = Color(0xAACBD5E1), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (state.searchHistory.isNotEmpty()) {
                                    Text(
                                        "清空",
                                        color = Color(0xFF7EE0D6),
                                        fontSize = 11.5.sp,
                                        modifier = Modifier.clickable(onClick = onClearHistory)
                                    )
                                }
                                Text(
                                    "收起",
                                    color = Color(0x88CBD5E1),
                                    fontSize = 11.5.sp,
                                    modifier = Modifier.clickable {
                                        focusManager.clearFocus(force = true)
                                        onFocusChange(false)
                                    }
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        if (state.searchHistory.isEmpty()) {
                            Text(
                                "暂无搜索历史",
                                color = Color(0x66CBD5E1),
                                fontSize = 12.sp
                            )
                        } else {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                state.searchHistory.take(10).forEach { term ->
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = Color(0x18FFFFFF),
                                        modifier = Modifier.clickable { onQueryChange(term) }
                                    ) {
                                        Text(
                                            term,
                                            color = Color.White,
                                            fontSize = 11.5.sp,
                                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else if (state.searchResults.isEmpty()) {
                    Box(Modifier.fillMaxWidth().padding(vertical = 26.dp), contentAlignment = Alignment.Center) {
                        Text("未找到与「${state.searchQuery}」匹配的曲目", color = Color(0x88CBD5E1), fontSize = 12.5.sp)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        itemsIndexed(state.searchResults, key = { _, t -> t.id }) { idx, t ->
                            val liked = state.favorites.contains(t.id)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (state.activeTrack?.id == t.id) Color(0x207EE0D6) else Color(0x0BFFFFFF))
                                    .clickable {
                                        focusManager.clearFocus(force = true)
                                        onCommitTerm(state.searchQuery)
                                        onPlayResults(state.searchResults, idx, null)
                                    }
                                    .padding(horizontal = 9.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(9.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0xFF192234))
                                ) {
                                    if (t.coverUrl.isNotBlank()) {
                                        AsyncImage(
                                            model = t.coverUrl,
                                            contentDescription = t.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        t.title,
                                        color = Color.White,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${t.artist} · ${t.album}",
                                        color = Color(0x88CBD5E1),
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    "喜欢",
                                    tint = if (liked) Color(0xFFF43F5E) else Color(0xAACBD5E1),
                                    modifier = Modifier.size(17.dp).clickable { onToggleFavorite(t.id) }
                                )
                                Icon(
                                    Icons.AutoMirrored.Rounded.PlaylistPlay,
                                    "下一首播放",
                                    tint = Color(0xAACBD5E1),
                                    modifier = Modifier.size(19.dp).clickable { onEnqueueNext(t) }
                                )
                                Icon(
                                    Icons.AutoMirrored.Rounded.PlaylistAdd,
                                    "加入歌单",
                                    tint = Color(0xAACBD5E1),
                                    modifier = Modifier.size(19.dp).clickable { onPickPlaylist(t) }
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
private fun XipoBrandIcon(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val bmp = remember(ctx) {
        ctx.packageManager.getApplicationIcon(ctx.applicationInfo).toBitmap(128, 128).asImageBitmap()
    }
    Image(
        bitmap = bmp,
        contentDescription = "汐珀音乐",
        contentScale = ContentScale.Crop,
        modifier = modifier
    )
}

@Composable
private fun GlassCircleBtn(
    active: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .bounceClick(pressedScale = 0.88f, onClick = onClick),
        shape = CircleShape,
        color = if (active) Color(0x34FFFFFF) else Color(0xA60E1320),
        border = BorderStroke(1.dp, if (active) Color(0x66FFFFFF) else Color(0x22FFFFFF))
    ) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}

/* ============================================================================
 * TOP-LEFT FLOATING 5-TAB LIST PANEL (Auto-collapses after 7s unless pinned!)
 * ============================================================================ */
@Composable
fun FloatingListPanel(
    state: XipoUiState,
    accentColor: Color,
    onSelectTab: (ListPanelTab) -> Unit,
    onTogglePin: () -> Unit,
    onClose: () -> Unit,
    onPlayList: (List<Track>, Int, String?) -> Unit,
    onJumpQueue: (Int) -> Unit,
    onRemoveQueue: (Int) -> Unit,
    onClearQueue: () -> Unit,
    onClearRecent: () -> Unit,
    onRemoveLocalTrack: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onOpenPlaylistDetail: (String?) -> Unit,
    onRenamePlaylist: (String, String) -> Unit,
    onAddTrackToPlaylist: (String, String) -> Unit,
    onRemoveTrackFromPlaylist: (String, String) -> Unit,
    onEnqueueNext: (Track) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onInteraction: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val map = state.trackMap
    val activeTracks = when (state.panelTab) {
        ListPanelTab.QUEUE -> state.queueTracks
        ListPanelTab.LIKES -> state.favorites.mapNotNull { map[it] }
        ListPanelTab.DOWNLOADS -> {
            val off = state.cacheStats.downloadedHashes
            state.tracks.filter { off.contains(it.sha256.lowercase()) }
        }
        ListPanelTab.RECENT -> state.history.mapNotNull { map[it.trackId] }
        ListPanelTab.PLAYLISTS -> emptyList()
    }
    var newPlName by remember { mutableStateOf("") }
    var listSearchOpen by remember { mutableStateOf(false) }
    var listQuery by remember { mutableStateOf("") }
    var editingPlName by remember(state.playlistDetailId) { mutableStateOf(false) }
    var renameDraft by remember(state.playlistDetailId) { mutableStateOf("") }
    var addSongMode by remember(state.playlistDetailId) { mutableStateOf(false) }
    var addSongQuery by remember(state.playlistDetailId) { mutableStateOf("") }
    val trackListState = rememberLazyListState()
    val plListState = rememberLazyListState()
    val plDetailListState = rememberLazyListState()

    val cleanQuery = listQuery.trim().lowercase()
    val filteredTracks = remember(activeTracks, cleanQuery) {
        if (cleanQuery.isEmpty()) activeTracks.mapIndexed { idx, t -> idx to t }
        else activeTracks.mapIndexedNotNull { idx, t ->
            if (t.title.lowercase().contains(cleanQuery) ||
                t.artist.lowercase().contains(cleanQuery) ||
                t.album.lowercase().contains(cleanQuery)
            ) idx to t else null
        }
    }
    val filteredPlaylists = remember(state.playlists, cleanQuery) {
        if (cleanQuery.isEmpty()) state.playlists
        else state.playlists.filter { it.name.lowercase().contains(cleanQuery) }
    }

    // Center the currently playing track vertically whenever the Queue drawer is opened
    LaunchedEffect(state.panelOpen, state.panelTab) {
        if (state.panelOpen && state.panelTab == ListPanelTab.QUEUE && cleanQuery.isEmpty()) {
            val activeId = state.activeTrack?.id
            val idx = if (state.queueIndex in filteredTracks.indices &&
                filteredTracks[state.queueIndex].second.id == activeId
            ) {
                state.queueIndex
            } else if (activeId != null) {
                filteredTracks.indexOfFirst { it.second.id == activeId }
            } else -1
            if (idx >= 0) {
                withFrameNanos { }
                val vpH = trackListState.layoutInfo.viewportSize.height
                val avgItemH = trackListState.layoutInfo.visibleItemsInfo
                    .firstOrNull()?.size?.takeIf { it > 0 } ?: 140
                val centerOffset = if (vpH > avgItemH) -((vpH - avgItemH) / 2) else 0
                trackListState.scrollToItem(index = idx, scrollOffset = centerOffset)
            }
        }
    }

    // Auto-collapse after 7s of inactivity when NOT pinned; pauses while scrolling, searching, renaming or adding songs
    LaunchedEffect(
        state.panelOpen,
        state.panelPinned,
        state.panelTab,
        state.playlistDetailId,
        state.panelInteractionTick,
        trackListState.isScrollInProgress,
        plListState.isScrollInProgress,
        plDetailListState.isScrollInProgress,
        newPlName,
        listSearchOpen,
        listQuery,
        editingPlName,
        addSongMode,
        addSongQuery
    ) {
        if (state.panelOpen && !state.panelPinned &&
            !trackListState.isScrollInProgress && !plListState.isScrollInProgress && !plDetailListState.isScrollInProgress &&
            newPlName.isBlank() && !listSearchOpen && listQuery.isBlank() && !editingPlName && !addSongMode
        ) {
            delay(7000L)
            onClose()
        }
    }

    Surface(
        modifier = modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth(0.92f)
            .fillMaxHeight(),
        shape = RoundedCornerShape(22.dp),
        color = Color(0xFA090D17),
        border = BorderStroke(1.dp, Color(0x26FFFFFF)),
        shadowElevation = 28.dp
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("歌单 / 队列", color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                        if (state.panelPinned) {
                            Surface(shape = RoundedCornerShape(999.dp), color = Color(0x267EE0D6)) {
                                Text(
                                    "已固定",
                                    color = Color(0xFF7EE0D6),
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "当前歌单：${state.queueSourceName ?: "无"}",
                        color = if (state.queueSourceName != null) Color(0xCC7EE0D6) else Color(0x78CBD5E1),
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .bounceClick(pressedScale = 0.86f) {
                                listSearchOpen = !listSearchOpen
                                if (!listSearchOpen) listQuery = ""
                                onInteraction()
                            },
                        shape = CircleShape,
                        color = if (listSearchOpen || listQuery.isNotBlank()) Color(0x307EE0D6) else Color(0x12FFFFFF)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.Search,
                                "列表内搜索",
                                tint = if (listSearchOpen || listQuery.isNotBlank()) Color(0xFF7EE0D6) else Color(0x88CBD5E1),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .bounceClick(pressedScale = 0.86f, onClick = onTogglePin),
                        shape = CircleShape,
                        color = if (state.panelPinned) Color(0x307EE0D6) else Color(0x12FFFFFF)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.PushPin,
                                "固定",
                                tint = if (state.panelPinned) Color(0xFF7EE0D6) else Color(0x88CBD5E1),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Icon(
                        Icons.Rounded.Close,
                        "关闭",
                        tint = Color(0xAACBD5E1),
                        modifier = Modifier.size(19.dp).bounceClick(onClick = onClose)
                    )
                }
            }

            // Collapsible inline search field inside playlist/queue panel
            AnimatedVisibility(
                visible = listSearchOpen,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .height(34.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0x16FFFFFF),
                    border = BorderStroke(0.8.dp, Color(0x2A7EE0D6))
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(Icons.Rounded.Search, null, tint = Color(0x88CBD5E1), modifier = Modifier.size(15.dp))
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (listQuery.isEmpty()) {
                                Text(
                                    if (state.panelTab == ListPanelTab.PLAYLISTS && state.playlistDetailId == null) "搜索歌单名称…" else "筛选当前列表歌曲或歌手…",
                                    color = Color(0x66CBD5E1),
                                    fontSize = 12.sp
                                )
                            }
                            BasicTextField(
                                value = listQuery,
                                onValueChange = { listQuery = it; onInteraction() },
                                singleLine = true,
                                textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
                                cursorBrush = SolidColor(accentColor),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (listQuery.isNotEmpty()) {
                            Icon(
                                Icons.Rounded.Close,
                                "清空筛选",
                                tint = Color(0x99CBD5E1),
                                modifier = Modifier.size(15.dp).clickable { listQuery = "" }
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ListPanelTab.entries.forEach { tab ->
                    val sel = state.panelTab == tab
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelectTab(tab) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (sel) Color(0x26FFFFFF) else Color.Transparent
                    ) {
                        Text(
                            text = tab.label,
                            color = if (sel) Color.White else Color(0x88CBD5E1),
                            fontSize = 11.sp,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            modifier = Modifier.padding(vertical = 7.dp, horizontal = 2.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            if (state.panelTab == ListPanelTab.PLAYLISTS) {
                val openedPl = state.playlistDetailId?.let { pid -> state.playlists.firstOrNull { it.id == pid } }
                if (openedPl != null) {
                    val plTracks = remember(openedPl.trackIds, state.tracks) {
                        openedPl.trackIds.mapNotNull { map[it] }
                    }
                    val filteredPlTracks = remember(plTracks, cleanQuery) {
                        if (cleanQuery.isEmpty()) plTracks.mapIndexed { idx, t -> idx to t }
                        else plTracks.mapIndexedNotNull { idx, t ->
                            if (t.title.lowercase().contains(cleanQuery) || t.artist.lowercase().contains(cleanQuery)) idx to t else null
                        }
                    }

                    // Level 2 Header: Back to playlists + Playlist title / inline rename + Add song + Play
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .clickable {
                                    editingPlName = false
                                    addSongMode = false
                                    onOpenPlaylistDetail(null)
                                },
                            shape = CircleShape,
                            color = Color(0x18FFFFFF)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回歌单列表", tint = Color.White, modifier = Modifier.size(16.dp))
                            }
                        }

                        if (editingPlName) {
                            Surface(
                                modifier = Modifier.weight(1f).height(32.dp),
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0x18FFFFFF),
                                border = BorderStroke(0.8.dp, Color(0x447EE0D6))
                            ) {
                                Box(Modifier.padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
                                    BasicTextField(
                                        value = renameDraft,
                                        onValueChange = { renameDraft = it; onInteraction() },
                                        singleLine = true,
                                        textStyle = TextStyle(color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                                        cursorBrush = SolidColor(accentColor),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                            Surface(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        if (renameDraft.isNotBlank()) onRenamePlaylist(openedPl.id, renameDraft)
                                        editingPlName = false
                                        onInteraction()
                                    },
                                shape = CircleShape,
                                color = Color(0x287EE0D6)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Check, "保存名称", tint = Color(0xFF7EE0D6), modifier = Modifier.size(15.dp))
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        renameDraft = openedPl.name
                                        editingPlName = true
                                        onInteraction()
                                    }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    openedPl.name,
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Icon(Icons.Rounded.Edit, "重命名歌单", tint = Color(0x77CBD5E1), modifier = Modifier.size(13.dp))
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (addSongMode) Color(0x287EE0D6) else Color(0x18FFFFFF),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    addSongMode = !addSongMode
                                    addSongQuery = ""
                                    onInteraction()
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    if (addSongMode) Icons.Rounded.Close else Icons.Rounded.Add,
                                    "添加歌曲",
                                    tint = if (addSongMode) Color(0xFF7EE0D6) else Color(0xDDE2E8F0),
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    if (addSongMode) "完成" else "加歌",
                                    color = if (addSongMode) Color(0xFF7EE0D6) else Color(0xDDE2E8F0),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        if (plTracks.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color(0x28FFFFFF),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable {
                                        onPlayList(plTracks, 0, openedPl.name)
                                        onInteraction()
                                    }
                            ) {
                                Text(
                                    "播放",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    // Optional inline Add-Song picker right inside the left panel
                    if (addSongMode) {
                        Spacer(Modifier.height(8.dp))
                        val existingIds = remember(openedPl.trackIds) { openedPl.trackIds.toHashSet() }
                        val addCandidates = remember(addSongQuery, state.tracks, existingIds) {
                            val q = addSongQuery.trim().lowercase()
                            val pool = state.tracks.asSequence().filter { it.id !in existingIds }
                            if (q.isEmpty()) pool.take(15).toList()
                            else pool.filter {
                                it.title.lowercase().contains(q) ||
                                    it.artist.lowercase().contains(q) ||
                                    it.album.lowercase().contains(q) ||
                                    icu.xinbio.xipo.music.data.SearchEngine.aliasesForArtist(it.artist).any { al -> al.lowercase().contains(q) }
                            }.take(25).toList()
                        }
                        Surface(
                            modifier = Modifier.fillMaxWidth().height(34.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0x16FFFFFF),
                            border = BorderStroke(0.8.dp, Color(0x337EE0D6))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.Search, null, tint = Color(0xFF7EE0D6), modifier = Modifier.size(14.dp))
                                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                    if (addSongQuery.isEmpty()) Text("搜索曲库添加到「${openedPl.name}」…", color = Color(0x66CBD5E1), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    BasicTextField(
                                        value = addSongQuery,
                                        onValueChange = { addSongQuery = it; onInteraction() },
                                        singleLine = true,
                                        textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
                                        cursorBrush = SolidColor(accentColor),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                if (addSongQuery.isNotEmpty()) {
                                    Icon(Icons.Rounded.Close, "清空", tint = Color(0x88CBD5E1), modifier = Modifier.size(14.dp).clickable { addSongQuery = "" })
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxWidth().weight(1f)
                        ) {
                            itemsIndexed(addCandidates, key = { _, t -> "add_${t.id}" }) { _, cand ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0x0EFFFFFF))
                                        .clickable {
                                            onAddTrackToPlaylist(openedPl.id, cand.id)
                                            onInteraction()
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier.size(32.dp).clip(RoundedCornerShape(7.dp)).background(Color(0x1CFFFFFF)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (cand.coverUrl.isNotBlank()) {
                                            AsyncImage(model = cand.coverUrl, contentDescription = cand.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(cand.title, color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(cand.artist, color = Color(0x88CBD5E1), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Surface(shape = CircleShape, color = Color(0x287EE0D6), modifier = Modifier.size(24.dp)) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Rounded.Add, "加入歌单", tint = Color(0xFF7EE0D6), modifier = Modifier.size(15.dp))
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Spacer(Modifier.height(8.dp))
                        val sub = if (cleanQuery.isNotEmpty()) "匹配 ${filteredPlTracks.size} / ${plTracks.size} 首" else "共 ${plTracks.size} 首"
                        Text(sub, color = Color(0x99CBD5E1), fontSize = 11.5.sp)
                        Spacer(Modifier.height(8.dp))
                        if (filteredPlTracks.isEmpty()) {
                            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                                Text(
                                    if (plTracks.isEmpty()) "歌单里还没有歌曲，点右上角「+ 加歌」添加" else "未找到匹配的歌曲",
                                    color = Color(0x77CBD5E1),
                                    fontSize = 12.sp
                                )
                            }
                        } else {
                            LazyColumn(
                                state = plDetailListState,
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                itemsIndexed(filteredPlTracks, key = { _, pair -> "pl_${openedPl.id}_${pair.second.id}_${pair.first}" }) { _, (origIdx, item) ->
                                    val isCur = state.activeTrack?.id == item.id
                                    val isFav = state.favorites.contains(item.id)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (isCur) Color(0x227EE0D6) else Color(0x0DFFFFFF))
                                            .clickable {
                                                onPlayList(plTracks, origIdx, openedPl.name)
                                                onInteraction()
                                            }
                                            .padding(horizontal = 8.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier.size(34.dp).clip(RoundedCornerShape(7.dp)).background(Color(0x1CFFFFFF)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (item.coverUrl.isNotBlank()) {
                                                AsyncImage(model = item.coverUrl, contentDescription = item.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                item.title,
                                                color = if (isCur) Color(0xFF7EE0D6) else Color.White,
                                                fontSize = 13.sp,
                                                fontWeight = if (isCur) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                item.artist,
                                                color = Color(0x88CBD5E1),
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Icon(
                                            Icons.AutoMirrored.Rounded.PlaylistPlay,
                                            "下一首播放",
                                            tint = Color(0x88CBD5E1),
                                            modifier = Modifier.size(18.dp).clickable {
                                                onEnqueueNext(item)
                                                onInteraction()
                                            }
                                        )
                                        Icon(
                                            if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                            "喜欢",
                                            tint = if (isFav) Color(0xFFF472B6) else Color(0x77CBD5E1),
                                            modifier = Modifier.size(16.dp).clickable {
                                                onToggleFavorite(item.id)
                                                onInteraction()
                                            }
                                        )
                                        Icon(
                                            Icons.Rounded.Close,
                                            "从歌单移出",
                                            tint = Color(0x88F87171),
                                            modifier = Modifier.size(16.dp).clickable {
                                                onRemoveTrackFromPlaylist(openedPl.id, item.id)
                                                onInteraction()
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            modifier = Modifier.weight(1f).height(36.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0x16FFFFFF)
                        ) {
                            Box(Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
                                if (newPlName.isEmpty()) Text("新建歌单名称…", color = Color(0x70CBD5E1), fontSize = 12.5.sp)
                                BasicTextField(
                                    value = newPlName,
                                    onValueChange = { newPlName = it },
                                    singleLine = true,
                                    textStyle = TextStyle(color = Color.White, fontSize = 12.5.sp),
                                    cursorBrush = SolidColor(accentColor),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                        Surface(
                            modifier = Modifier
                                .height(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    if (newPlName.isNotBlank()) {
                                        onCreatePlaylist(newPlName)
                                        newPlName = ""
                                    }
                                },
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0x28FFFFFF)
                        ) {
                            Box(Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                                Text("创建", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    LazyColumn(state = plListState, verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                        itemsIndexed(filteredPlaylists, key = { _, p -> p.id }) { _, pl ->
                            val tracks = pl.trackIds.mapNotNull { map[it] }
                            val thumb = tracks.firstOrNull { it.coverUrl.isNotBlank() }?.coverUrl
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0x10FFFFFF))
                                    .clickable { onOpenPlaylistDetail(pl.id) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0x22FFFFFF)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = Color(0x88CBD5E1), modifier = Modifier.size(18.dp))
                                    if (!thumb.isNullOrBlank()) {
                                        AsyncImage(
                                            model = thumb,
                                            contentDescription = pl.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pl.name, color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${tracks.size} 首", color = Color(0x88CBD5E1), fontSize = 11.5.sp)
                                }
                                if (tracks.isNotEmpty()) {
                                    Icon(
                                        Icons.Rounded.PlayArrow,
                                        "播放歌单",
                                        tint = Color(0xFF7EE0D6),
                                        modifier = Modifier.size(20.dp).clickable { onPlayList(tracks, 0, pl.name) }
                                    )
                                }
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    "删除",
                                    tint = Color(0x88CBD5E1),
                                    modifier = Modifier.size(18.dp).clickable { onDeletePlaylist(pl.id) }
                                )
                            }
                        }
                    }
                }
            } else {
                val tabSourceLabel = when (state.panelTab) {
                    ListPanelTab.LIKES -> "我喜欢"
                    ListPanelTab.DOWNLOADS -> "离线下载"
                    ListPanelTab.RECENT -> "最近播放"
                    else -> state.queueSourceName
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val countText = if (cleanQuery.isNotEmpty()) "匹配 ${filteredTracks.size} / ${activeTracks.size} 首" else "共 ${activeTracks.size} 首"
                    Text(countText, color = Color(0x99CBD5E1), fontSize = 12.sp)
                    if (activeTracks.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (state.panelTab == ListPanelTab.QUEUE || state.panelTab == ListPanelTab.RECENT) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = Color(0x18F87171),
                                    modifier = Modifier.clip(RoundedCornerShape(999.dp)).bounceClick {
                                        if (state.panelTab == ListPanelTab.QUEUE) onClearQueue() else onClearRecent()
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Rounded.DeleteOutline, null, tint = Color(0xFFFCA5A5), modifier = Modifier.size(13.dp))
                                        Spacer(Modifier.width(3.dp))
                                        Text("清空", color = Color(0xFFFCA5A5), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                            if (state.panelTab != ListPanelTab.QUEUE) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = Color(0x22FFFFFF),
                                    modifier = Modifier.clip(RoundedCornerShape(999.dp)).bounceClick {
                                        onPlayList(activeTracks, 0, tabSourceLabel)
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(3.dp))
                                        Text("播放", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                LazyColumn(state = trackListState, verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                    itemsIndexed(filteredTracks, key = { _, pair -> "${pair.second.id}-${pair.first}" }) { _, (origIdx, t) ->
                        val isCur = state.activeTrack?.id == t.id
                        val liked = state.favorites.contains(t.id)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isCur) Color(0x227EE0D6) else Color.Transparent)
                                .clickable {
                                    if (state.panelTab == ListPanelTab.QUEUE) onJumpQueue(origIdx)
                                    else onPlayList(activeTracks, origIdx, tabSourceLabel)
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    t.title,
                                    color = if (isCur) accentColor else Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = if (isCur) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val subLine = if (state.panelTab == ListPanelTab.DOWNLOADS && t.sizeBytes > 0) {
                                    "${t.artist} · ${String.format("%.1f", t.sizeBytes / (1024.0 * 1024.0))} MB"
                                } else t.artist
                                Text(
                                    subLine,
                                    color = Color(0x88CBD5E1),
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                "喜欢",
                                tint = if (liked) Color(0xFFF43F5E) else Color(0x70CBD5E1),
                                modifier = Modifier.size(17.dp).clickable { onToggleFavorite(t.id) }
                            )
                            if (state.panelTab == ListPanelTab.DOWNLOADS) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    "删除本地文件",
                                    tint = Color(0x80CBD5E1),
                                    modifier = Modifier.size(17.dp).clickable { onRemoveLocalTrack(t.sha256) }
                                )
                            }
                            if (state.panelTab == ListPanelTab.QUEUE) {
                                Icon(
                                    Icons.Rounded.Close,
                                    "移出",
                                    tint = Color(0x70CBD5E1),
                                    modifier = Modifier.size(16.dp).clickable { onRemoveQueue(origIdx) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/* ============================================================================
 * TOP-RIGHT FLOATING FIXED-HEIGHT 5-TAB SETTINGS CARD (0.3.19)
 * ============================================================================ */
private enum class SettingsTab(val label: String) {
    GENERAL("通用"), LYRICS("歌词"), VISUAL("视觉"), CACHE("缓存"), ABOUT("关于")
}

@Composable
fun FloatingSettingsCard(
    state: XipoUiState,
    accentColor: Color,
    onClose: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onRefreshCatalog: () -> Unit,
    onClearCache: () -> Unit,
    onOpenDownloads: () -> Unit,
    onCheckUpdate: () -> Unit,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var activeTab by remember { mutableStateOf(SettingsTab.GENERAL) }
    var customUrlDraft by remember(state.settings.customCatalogUrl) { mutableStateOf(state.settings.customCatalogUrl) }
    val s = state.settings

    Surface(
        modifier = modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth(0.92f)
            .height(540.dp),
        shape = RoundedCornerShape(20.dp),
        color = Color(0xF00D111A),
        border = BorderStroke(1.dp, Color(0x24FFFFFF)),
        shadowElevation = 26.dp
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("设置", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Icon(Icons.Rounded.Close, "关闭设置", tint = Color(0xAACBD5E1), modifier = Modifier.size(20.dp).clickable(onClick = onClose))
            }
            Spacer(Modifier.height(10.dp))

            // 5 Equal Tabs
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                SettingsTab.entries.forEach { tab ->
                    val sel = activeTab == tab
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { activeTab = tab }
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            tab.label,
                            color = if (sel) Color.White else Color(0x88CBD5E1),
                            fontSize = 13.sp,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium
                        )
                        Spacer(Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .width(22.dp)
                                .height(2.5.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (sel) accentColor else Color.Transparent)
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (activeTab) {
                    SettingsTab.GENERAL -> {
                        SectionLabel("启动与播放")
                        SettingsGroupCard {
                            ToggleSettingRow("启动时自动播放", s.autoPlayOnLaunch, accentColor) { v ->
                                onUpdateSettings { it.copy(autoPlayOnLaunch = v) }
                            }
                            ToggleSettingRow("跳过启动动画", s.skipSplash, accentColor) { v ->
                                onUpdateSettings { it.copy(skipSplash = v) }
                            }
                        }
                        SectionLabel("显示")
                        SettingsGroupCard {
                            SegmentedRow(
                                label = "目标帧率",
                                options = listOf(30, 45, 60, 90, 120).map { it to "$it" },
                                selected = s.fpsLimit,
                                onSelect = { fps -> onUpdateSettings { it.copy(fpsLimit = fps) } }
                            )
                            SegmentedRow(
                                label = "画面质量",
                                options = RenderQuality.entries.map { it to it.label },
                                selected = s.renderQuality,
                                onSelect = { q -> onUpdateSettings { it.copy(renderQuality = q) } }
                            )
                        }
                        SectionLabel("曲库来源")
                        SettingsGroupCard {
                            SegmentedRow(
                                label = "来源模式",
                                options = CatalogSourceMode.entries.map { it to it.label },
                                selected = s.sourceMode,
                                onSelect = { m -> onUpdateSettings { it.copy(sourceMode = m) } }
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    modifier = Modifier.weight(1f).height(34.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color(0x14FFFFFF)
                                ) {
                                    Box(Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
                                        if (customUrlDraft.isEmpty()) Text("https://bucket/library.json", color = Color(0x60CBD5E1), fontSize = 11.5.sp)
                                        BasicTextField(
                                            value = customUrlDraft,
                                            onValueChange = { customUrlDraft = it },
                                            singleLine = true,
                                            textStyle = TextStyle(color = Color.White, fontSize = 11.5.sp),
                                            cursorBrush = SolidColor(accentColor),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                                SmallPillBtn("载入") {
                                    val clean = customUrlDraft.trim()
                                    onUpdateSettings {
                                        it.copy(
                                            customCatalogUrl = clean,
                                            sourceMode = if (clean.isNotEmpty()) CatalogSourceMode.CUSTOM else CatalogSourceMode.AUTO
                                        )
                                    }
                                }
                                SmallPillBtn("刷新", onRefreshCatalog)
                            }
                            Text(
                                "当前：${state.catalogLabel} · ${state.tracks.size} 首",
                                color = Color(0x88CBD5E1),
                                fontSize = 11.5.sp
                            )
                        }
                    }

                    SettingsTab.LYRICS -> {
                        SectionLabel("动态歌词模板")
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            LyricsPreset.entries.chunked(2).forEach { pair ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    pair.forEach { preset ->
                                        val act = s.lyricsPreset == preset
                                        Surface(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(12.dp))
                                                .bounceClick(pressedScale = 0.95f) {
                                                    onUpdateSettings { it.switchLyricsPreset(preset) }
                                                    onToast("已切换：${preset.title}")
                                                },
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (act) Color(0x28FFFFFF) else Color(0x10FFFFFF),
                                            border = BorderStroke(1.dp, if (act) Color(0x887EE0D6) else Color(0x18FFFFFF))
                                        ) {
                                            Column(Modifier.padding(10.dp)) {
                                                Text(preset.title, color = if (act) Color(0xFF9AFCE0) else Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                                Text(preset.subtitle, color = Color(0x88CBD5E1), fontSize = 11.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        SectionLabel("排版与字号")
                        SettingsGroupCard {
                            SegmentedRow(
                                label = "显示模式",
                                options = listOf(
                                    LyricsDisplayMode.DUAL to LyricsDisplayMode.DUAL.label,
                                    LyricsDisplayMode.TRIPLE to LyricsDisplayMode.TRIPLE.label,
                                    LyricsDisplayMode.IMMERSIVE to LyricsDisplayMode.IMMERSIVE.label
                                ),
                                selected = if (s.lyricsDisplayMode == LyricsDisplayMode.SINGLE) LyricsDisplayMode.DUAL else s.lyricsDisplayMode,
                                onSelect = { m -> onUpdateSettings { it.withLyricChange(displayMode = m) } }
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("字体", color = Color(0xDDE2E8F0), fontSize = 12.5.sp)
                                LyricsFontId.entries.chunked(5).forEach { rowFonts ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                                        rowFonts.forEach { f ->
                                            val act = s.lyricsFont == f
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(28.dp)
                                                    .clip(RoundedCornerShape(7.dp))
                                                    .background(if (act) Color(0x32FFFFFF) else Color(0x14FFFFFF))
                                                    .clickable { onUpdateSettings { it.withLyricChange(font = f) } },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    f.label,
                                                    color = if (act) Color.White else Color(0x99CBD5E1),
                                                    fontSize = 11.sp,
                                                    fontWeight = if (act) FontWeight.Bold else FontWeight.Normal,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            SliderSettingRow("歌词大小", s.lyricsScale, 0.75f..1.45f, String.format("%.2f", s.lyricsScale), accentColor) { v ->
                                onUpdateSettings { it.withLyricChange(scale = v) }
                            }
                            SliderSettingRow("字间距", s.lyricsLetterSpacing, 0.0f..0.12f, String.format("%.3f", s.lyricsLetterSpacing), accentColor) { v ->
                                onUpdateSettings { it.withLyricChange(letterSpacing = v) }
                            }
                            SliderSettingRow("行距", s.lyricsLineHeight, 1.0f..1.6f, String.format("%.2f", s.lyricsLineHeight), accentColor) { v ->
                                onUpdateSettings { it.withLyricChange(lineHeight = v) }
                            }
                            SliderSettingRow("字体透明度", s.lyricsOpacity, 0.25f..1.0f, "${(s.lyricsOpacity * 100).toInt()}%", accentColor) { v ->
                                onUpdateSettings { it.withLyricChange(opacity = v) }
                            }
                        }
                    }

                    SettingsTab.VISUAL -> {
                        SectionLabel("舞台风格")
                        // Clean symmetrical 2x3 grid (no pinned full-width card!)
                        StageMode.entries.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                pair.forEach { st ->
                                    val act = s.stageMode == st
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .bounceClick(pressedScale = 0.95f) {
                                                onUpdateSettings { it.copy(stageMode = st) }
                                                onToast("已切换：${st.title}")
                                            },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (act) Color(0x28FFFFFF) else Color(0x10FFFFFF),
                                        border = BorderStroke(1.dp, if (act) Color(0x887EE0D6) else Color(0x18FFFFFF))
                                    ) {
                                        Column(Modifier.padding(11.dp)) {
                                            Text(st.title, color = if (act) Color(0xFF9AFCE0) else Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                            Spacer(Modifier.height(2.dp))
                                            Text(st.subtitle, color = Color(0x88CBD5E1), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }

                    SettingsTab.CACHE -> {
                        val cs = state.cacheStats
                        val usedMb = cs.bytes / (1024.0 * 1024.0)
                        val dlMb = cs.downloadBytes / (1024.0 * 1024.0)
                        val maxGb = if (s.cacheMaxBytes <= 0L) "不限" else "${s.cacheMaxBytes / (1024L * 1024L * 1024L)} GB"
                        val pct = if (s.cacheMaxBytes > 0L) (cs.bytes.toFloat() / s.cacheMaxBytes.toFloat()).coerceIn(0f, 1f) else 0f

                        SectionLabel("自动缓存")
                        SettingsGroupCard {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("已缓存 ${cs.count} 首", color = Color(0xCCE2E8F0), fontSize = 12.5.sp)
                                Text("${String.format("%.1f", usedMb)} MB / $maxGb", color = Color.White, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color(0x1EFFFFFF))
                            ) {
                                Box(Modifier.fillMaxHeight().fillMaxWidth(pct).background(accentColor))
                            }
                            ToggleSettingRow("边听边缓存", s.autoCache, accentColor) { v ->
                                onUpdateSettings { it.copy(autoCache = v) }
                            }
                            ToggleSettingRow("预缓存下一首", s.precacheNext, accentColor) { v ->
                                onUpdateSettings { it.copy(precacheNext = v) }
                            }
                            val limits = listOf(
                                2L * 1024 * 1024 * 1024 to "2 GB",
                                5L * 1024 * 1024 * 1024 to "5 GB",
                                10L * 1024 * 1024 * 1024 to "10 GB",
                                20L * 1024 * 1024 * 1024 to "20 GB",
                                50L * 1024 * 1024 * 1024 to "50 GB",
                                0L to "不限"
                            )
                            limits.chunked(3).forEach { row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                    row.forEach { (bytes, lbl) ->
                                        val act = s.cacheMaxBytes == bytes
                                        Surface(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(32.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable {
                                                    onUpdateSettings { it.copy(cacheMaxBytes = bytes) }
                                                    onToast("缓存上限：$lbl")
                                                },
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (act) Color(0x2EFFFFFF) else Color(0x12FFFFFF)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(lbl, color = if (act) Color.White else Color(0xAACBD5E1), fontSize = 12.sp)
                                            }
                                        }
                                    }
                                }
                            }
                            SmallPillBtn("清理自动缓存", onClearCache)
                        }

                        SectionLabel("离线下载")
                        SettingsGroupCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(onClick = onOpenDownloads)
                                    .padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "已下载 ${cs.downloadCount} 首 · ${String.format("%.1f", dlMb)} MB",
                                    color = Color(0xDDE2E8F0),
                                    fontSize = 12.5.sp
                                )
                                Text("下载列表 ›", color = accentColor, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }

                    SettingsTab.ABOUT -> {
                        val ctx = LocalContext.current
                        var changelogOpen by remember { mutableStateOf(false) }
                        fun openLink(url: String) {
                            runCatching {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        }

                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0x12FFFFFF),
                            border = BorderStroke(0.8.dp, Color(0x16FFFFFF))
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    XipoBrandIcon(
                                        modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp))
                                    )
                                    Column {
                                        Text("汐珀音乐", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                                        Text(
                                            "v${BuildConfig.VERSION_NAME}",
                                            color = Color(0x99CBD5E1),
                                            fontSize = 11.5.sp,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }
                                }
                                Text(
                                    "${state.tracks.size} 首 · ${state.rawFileCount} 文件",
                                    color = Color(0x88CBD5E1),
                                    fontSize = 11.5.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                        SettingsGroupCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { openLink("https://xinbio.xyz") }
                                    .padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("个人主页", color = Color(0xDDE2E8F0), fontSize = 12.5.sp)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("xinbio.xyz", color = accentColor, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                                    Icon(Icons.Rounded.OpenInNew, null, tint = Color(0x70CBD5E1), modifier = Modifier.size(12.dp))
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { openLink("https://blog.xinbio.xyz") }
                                    .padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("个人博客", color = Color(0xDDE2E8F0), fontSize = 12.5.sp)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("blog.xinbio.xyz", color = accentColor, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                                    Icon(Icons.Rounded.OpenInNew, null, tint = Color(0x70CBD5E1), modifier = Modifier.size(12.dp))
                                }
                            }
                        }
                        SettingsGroupCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { changelogOpen = !changelogOpen }
                                    .padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("最近更新", color = Color(0xDDE2E8F0), fontSize = 12.5.sp)
                                Icon(
                                    if (changelogOpen) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                    "展开更新日志",
                                    tint = Color(0x99CBD5E1),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            AnimatedVisibility(
                                visible = changelogOpen,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut()
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(92.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0x0DFFFFFF))
                                        .verticalScroll(rememberScrollState())
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        ChangelogEntry(
                                            ver = "v1.0.14",
                                            items = listOf(
                                                "全新默认视觉组合：新安装默认启用「逐字染色」，平板默认「音域回响」、手机默认「星河」",
                                                "全景沉浸 8D 声波质感重构：左右声道严格分域永不交叉重叠、大幅降低线条透明度更柔和耐看、增强左右鼓点脉冲律动感，暂停状态下自动转为轻柔静谧态"
                                            )
                                        )
                                        ChangelogEntry(
                                            ver = "v1.0.13",
                                            items = listOf(
                                                "全景沉浸默认精简为 3 行沉浸歌词显示，并进一步放大竖屏歌词字号提升阅读舒适度",
                                                "展开播放队列自动将当前正在播放的曲目滚动至列表正中央；未固定状态下轻点屏幕任意空白处立即收起队列"
                                            )
                                        )
                                        ChangelogEntry(
                                            ver = "v1.0.12",
                                            items = listOf(
                                                "彻底修复播放周期性卡顿：重写音频增强 DSP 核心实现零对象分配（消除每秒 14 万次内存回收抖动），并将无损流式内存缓冲提升至 32MB、后台预缓存避让起播缓冲",
                                                "全景沉浸声波联动修复：移除所有固定半径细线环，所有细线轮廓与 3D 丝绒光晕绑定同一扩散半径随节奏同步向外起伏",
                                                "竖屏体验精修：放大竖屏歌词字号、歌曲详情页 4 按钮单行齐排不换行、底部播放键严格居中对称；修复封面粒子涟漪触发与 3D 丝绸波纹；修复存量本地头像跨设备自动上云同步"
                                            )
                                        )
                                        ChangelogEntry(
                                            ver = "v1.0.11",
                                            items = listOf(
                                                "竖屏 3D 舞台视角自适应后拉，音域回响声浪地形与封面粒子在手机竖屏下完整呈现不裁切",
                                                "重塑手机竖屏首页与顶栏布局：双行独立顶栏彻底消除搜索框重叠，全新紧凑海报卡片、5 格快捷入口、并排状态卡与完整歌单封面架一屏尽览",
                                                "全景沉浸重做：彻底删除歌词背后暗影条，升级为随节拍实时向外扩散的 3D 丝绒声波涟漪与律动呼吸光环，并放宽双语译文行距避免上下贴边"
                                            )
                                        )
                                        ChangelogEntry(
                                            ver = "v1.0.10",
                                            items = listOf(
                                                "全新「全景沉浸」视觉舞台：全屏漫彩流体光影 + 双侧极细声纹光环与流光弧线，支持手动隐藏底栏与自由切换全部歌词字体特效",
                                                "1:1 严格还原开源版「封面粒子」默认参数（182×182 丝绸粒子密度、0.20 柔和景深、关闭白边伪影与过度叠加泛光）",
                                                "视觉舞台精简聚焦为四套高审美精品：音域回响、星河、封面粒子、全景沉浸"
                                            )
                                        )
                                        ChangelogEntry(
                                            ver = "v1.0.9",
                                            items = listOf(
                                                "上线实时 32-bit 流式听感增强引擎（原声无损 / 臻品母带 / 全景立体声），边播边生效、切档零爆音，离线下载仍完整保留原始无损 FLAC",
                                                "精简音源品质选项为「无损 SQ / 高品质 HQ」（移除标准音质，预留 HQ 省流直连支持）",
                                                "封面磁盘缓存扩容至 1GB，后台分批自动预热全部个人歌单、我喜欢与最近播放封面，点开即现零等待",
                                                "移除左侧歌单内右上角冗余的「返回全部歌单」文字，保留左上角返回箭头",
                                                "搜索新增 100+ 国内外常见歌手别称与拼音缩写匹配（如搜「霉霉 / 打雷姐 / 盆栽 / 周董 / E神」均可秒出）",
                                                "在首页点击下方播放按钮开始播放时，自动收起首页丝滑进入 3D 播放舞台"
                                            )
                                        )
                                        ChangelogEntry(
                                            ver = "v1.0.8",
                                            items = listOf(
                                                "新增全局 512MB 歌曲封面持久化磁盘缓存与歌单封面后台预热，忽略源站无缓存头限制，首页与歌单封面秒出且离线可用",
                                                "左侧「我的歌单」支持双层钻取管理：点击首页歌单海报或左侧歌单直接展开该歌单全部歌曲，支持歌单内筛选、加歌、移出、重命名并一键返回歌单列表（右下角播放键仍可直接开播）",
                                                "大幅收窄顶部搜索框与下拉菜单宽度，更精巧居中",
                                                "升级首页左侧海报卡片：默认随当前播放曲目与曲库封面动态渐变呈现电影级专辑海报，并内置 6 套全新平滑矢量意境画卷可一键切换"
                                            )
                                        )
                                        ChangelogEntry(
                                            ver = "v1.0.7",
                                            items = listOf(
                                                "全面接入曲库逐字歌词（lyrics.word），支持双语译文与原生毫秒级逐字时间戳解析，并自动在后台刷新本地目录索引与离线缓存",
                                                "歌词渲染引擎升级为按字形像素宽度精准映射逐字染色边界，中英混排零漂移，并将播放时钟同步频率提升至 60ms"
                                            )
                                        )
                                        ChangelogEntry(
                                            ver = "v1.0.6",
                                            items = listOf(
                                                "还原 Ajin 音域回响标志性的高耸中心山峰与低频动态起峰幅度，同时将默认视角适度后拉以完整呈现宽阔地形与峰顶层次"
                                            )
                                        )
                                        ChangelogEntry(
                                            ver = "v1.0.5",
                                            items = listOf(
                                                "纯净 1:1 复刻 Ajin 音域回响并扩大底部声浪面积，彻底去除混杂配色与多余天空底色",
                                                "恢复经典暖黄「流光渐染」与「水墨轻晕」歌词模板，全新设计第四套「影院聚光」棱镜对焦效果",
                                                "彻底消除唱片、星球、滚筒三种舞台的上下与径向抖动，旋转与流动顺滑稳定",
                                                "接入云端个人听歌偏好分析与智能缓存留存策略，缓存满载优先淘汰偶听/跳过曲目，自动保护常听老歌与收藏歌单"
                                            )
                                        )
                                        ChangelogEntry(
                                            ver = "v1.0.4",
                                            items = listOf(
                                                "音域回响引入官方 8 套高审美精选配色模板与峰值撞色，按曲风特征智能匹配，视角调至黄金中距",
                                                "搜索下拉框精简尺寸，支持点击空白处自动收起",
                                                "音量与歌词校准改为悬浮弹出，不再挤压首页布局且精准对齐按钮正上方",
                                                "缓存与离线下载拆分展示，下载管理回归下载列表",
                                                "所有歌词模板最少显示两行；逐字染色按真实字数语速踩点，不被长间奏拖慢；最近更新改为固定高度内部滚动"
                                            )
                                        )
                                        ChangelogEntry(
                                            ver = "v1.0.3",
                                            items = listOf(
                                                "彻底移除全屏相机抖动，歌词改为稳态逐字染色",
                                                "队列显示当前歌单、支持折叠搜索、真实随机与末尾自动续播",
                                                "修复进度条精准点击跳转，强化提前缓冲与下两首预缓存",
                                                "接入服务端 6 位数字 UID 与跨设备云头像同步"
                                            )
                                        )
                                        ChangelogEntry(
                                            ver = "v1.0.2",
                                            items = listOf(
                                                "6 套舞台 1:1 复刻开源版 GPU 粒子引擎与视野范围",
                                                "新增私人推荐风格比例调节、10 款字体与模板独立记忆"
                                            )
                                        )
                                    }
                                }
                            }
                        }
                        SettingsGroupCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(onClick = onCheckUpdate)
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("检查更新", color = Color(0xDDE2E8F0), fontSize = 13.sp)
                                Text(
                                    "${state.updateStatus} ›",
                                    color = if (state.updateInfo != null) accentColor else Color(0xAACBD5E1),
                                    fontSize = 12.5.sp
                                )
                            }
                            ToggleSettingRow("自动检查更新", s.autoCheckUpdate, accentColor) { v ->
                                onUpdateSettings { it.copy(autoCheckUpdate = v) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChangelogEntry(ver: String, items: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(ver, color = Color(0xFF7EE0D6), fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
        items.forEach { line ->
            Text("· $line", color = Color(0xB8CBD5E1), fontSize = 11.5.sp, lineHeight = 16.sp)
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, color = Color(0x88CBD5E1), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun SettingsGroupCard(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = Color(0x10FFFFFF),
        border = BorderStroke(0.8.dp, Color(0x14FFFFFF))
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            content()
        }
    }
}

@Composable
private fun <T> SegmentedRow(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = Color(0xDDE2E8F0), fontSize = 12.5.sp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(9.dp))
                .background(Color(0x14FFFFFF))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            options.forEach { (value, lbl) ->
                val act = value == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(28.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (act) Color(0x32FFFFFF) else Color.Transparent)
                        .clickable { onSelect(value) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(lbl, color = if (act) Color.White else Color(0x99CBD5E1), fontSize = 11.5.sp, fontWeight = if (act) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}

@Composable
private fun SliderSettingRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String,
    accentColor: Color,
    onChange: (Float) -> Unit
) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = Color(0xDDE2E8F0), fontSize = 12.5.sp)
            Text(valueText, color = Color(0xAACBD5E1), fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = accentColor,
                inactiveTrackColor = Color(0x24FFFFFF)
            )
        )
    }
}

@Composable
private fun ToggleSettingRow(label: String, checked: Boolean, accentColor: Color, onChecked: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Color(0xDDE2E8F0), fontSize = 13.sp)
        Switch(
            checked = checked,
            onCheckedChange = onChecked,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = accentColor.copy(alpha = 0.55f),
                uncheckedTrackColor = Color(0x22FFFFFF)
            )
        )
    }
}

@Composable
private fun SmallPillBtn(label: String, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = Color(0x22FFFFFF)
    ) {
        Box(Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun InfoKeyVal(k: String, v: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(k, color = Color(0x99CBD5E1), fontSize = 12.5.sp)
        Text(v, color = Color.White, fontSize = 12.5.sp, fontFamily = FontFamily.Monospace)
    }
}

@Composable
fun PlaylistPickerDialog(
    track: Track,
    state: XipoUiState,
    onDismiss: () -> Unit,
    onAdd: (String, String) -> Unit,
    onCreateAndAdd: (String, String) -> Unit
) {
    var draft by remember { mutableStateOf("") }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x88000000))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 360.dp)
                .fillMaxWidth(0.88f)
                .clickable(enabled = false) {},
            shape = RoundedCornerShape(18.dp),
            color = Color(0xF5111622),
            border = BorderStroke(1.dp, Color(0x26FFFFFF))
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("加入歌单 · ${track.title}", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        modifier = Modifier.weight(1f).height(36.dp),
                        shape = RoundedCornerShape(9.dp),
                        color = Color(0x16FFFFFF)
                    ) {
                        Box(Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
                            if (draft.isEmpty()) Text("新歌单名称…", color = Color(0x70CBD5E1), fontSize = 12.5.sp)
                            BasicTextField(
                                value = draft,
                                onValueChange = { draft = it },
                                singleLine = true,
                                textStyle = TextStyle(color = Color.White, fontSize = 12.5.sp),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    SmallPillBtn("新建并加入") {
                        if (draft.isNotBlank()) onCreateAndAdd(draft, track.id)
                    }
                }
                state.playlists.forEach { pl ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onAdd(pl.id, track.id) },
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0x12FFFFFF)
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(pl.name, color = Color.White, fontSize = 13.5.sp)
                            Text("${pl.trackIds.size} 首", color = Color(0x88CBD5E1), fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun UserAvatarCircle(
    avatarPath: String?,
    avatarVersion: Long,
    initials: String,
    sizeDp: Int,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val bmp = remember(avatarPath, avatarVersion) {
        if (avatarPath.isNullOrBlank()) null
        else runCatching { BitmapFactory.decodeFile(avatarPath) }.getOrNull()
    }
    Surface(
        modifier = modifier.size(sizeDp.dp),
        shape = CircleShape,
        color = accentColor.copy(alpha = 0.16f),
        border = BorderStroke(if (sizeDp >= 56) 1.2.dp else 0.8.dp, accentColor.copy(alpha = 0.45f))
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "头像",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape)
            )
        } else {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    initials,
                    color = Color.White,
                    fontSize = if (sizeDp >= 56) 22.sp else 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun AuthDialog(
    state: XipoUiState,
    accentColor: Color = Color(0xFF7EE0D6),
    onDismiss: () -> Unit,
    onLogin: (String, String, (String) -> Unit) -> Unit,
    onRegister: (String, String, (String) -> Unit) -> Unit,
    onPickAvatar: () -> Unit,
    onLogout: () -> Unit
) {
    var isRegister by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf("") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xA803060E))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 360.dp)
                .fillMaxWidth(0.86f)
                .clickable(enabled = false) {},
            shape = RoundedCornerShape(24.dp),
            color = Color(0xF60B0F18),
            border = BorderStroke(1.dp, Color(0x22FFFFFF)),
            shadowElevation = 32.dp
        ) {
            Column(
                modifier = Modifier
                    .background(
                        Brush.verticalGradient(
                            listOf(accentColor.copy(alpha = 0.14f), Color(0x00000000), Color(0x0A000000))
                        )
                    )
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        XipoBrandIcon(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                        Text(
                            text = if (state.user != null) "账号" else "汐珀账号",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Surface(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .bounceClick(onClick = onDismiss),
                        shape = CircleShape,
                        color = Color(0x14FFFFFF)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Close, "关闭", tint = Color(0xBBCBD5E1), modifier = Modifier.size(16.dp))
                        }
                    }
                }

                if (state.user != null) {
                    val u = state.user
                    val initials = u.username.take(2).uppercase()
                    val expireDate = remember(u.expires) {
                        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA).format(java.util.Date(u.expires))
                    }

                    // Minimalist Identity Hero with Editable Avatar + 6-Digit Numeric UID
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(78.dp)
                                .bounceClick(pressedScale = 0.93f, onClick = onPickAvatar),
                            contentAlignment = Alignment.Center
                        ) {
                            UserAvatarCircle(
                                avatarPath = state.userAvatarPath,
                                avatarVersion = state.userAvatarVersion,
                                initials = initials,
                                sizeDp = 74,
                                accentColor = accentColor
                            )
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(24.dp),
                                shape = CircleShape,
                                color = Color(0xEE131926),
                                border = BorderStroke(1.dp, Color(0x40FFFFFF))
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Rounded.PhotoCamera,
                                        "更换头像",
                                        tint = Color.White,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }

                        Text(
                            u.username,
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Text(
                            text = if (u.shortNumericUid.isNotEmpty()) "UID ${u.shortNumericUid}" else "UID 同步中…",
                            color = Color(0x99CBD5E1),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }

                    // Minimal Automatic Sync & Session Info (no manual button, no duplicate stats)
                    SettingsGroupCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("自动同步", color = Color(0x99CBD5E1), fontSize = 12.5.sp)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(if (state.isOnline) Color(0xFF4ADE80) else Color(0xFF94A3B8))
                                )
                                Text(
                                    text = when {
                                        !state.isOnline -> "等待联网"
                                        state.cloudSyncing -> "同步中…"
                                        else -> state.cloudSyncStatus
                                    },
                                    color = Color.White,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(0.6.dp).background(Color(0x16FFFFFF)))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("登录有效至", color = Color(0x99CBD5E1), fontSize = 12.5.sp)
                            Text(
                                expireDate,
                                color = Color(0xDDE2E8F0),
                                fontSize = 12.5.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .bounceClick(onClick = onLogout),
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0x14F87171),
                        border = BorderStroke(1.dp, Color(0x32F87171))
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("退出登录", color = Color(0xFFFCA5A5), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                } else {
                    if (!state.authConfigured) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0x10FFFFFF),
                            border = BorderStroke(1.dp, Color(0x18FFFFFF))
                        ) {
                            Text(
                                "未配置账号服务",
                                color = Color(0x99CBD5E1),
                                fontSize = 13.sp,
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(11.dp),
                            color = Color(0x12FFFFFF),
                            border = BorderStroke(1.dp, Color(0x16FFFFFF))
                        ) {
                            Row(modifier = Modifier.fillMaxWidth().padding(3.dp)) {
                                listOf(false to "登录", true to "注册").forEach { (reg, label) ->
                                    val selected = isRegister == reg
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(34.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .bounceClick { isRegister = reg; errorMsg = "" },
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (selected) Color(0x26FFFFFF) else Color.Transparent
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                label,
                                                color = if (selected) Color.White else Color(0x88CBD5E1),
                                                fontSize = 13.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0x12FFFFFF),
                            border = BorderStroke(1.dp, Color(0x20FFFFFF))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Rounded.Person, null, tint = Color(0x88CBD5E1), modifier = Modifier.size(17.dp))
                                Box(modifier = Modifier.weight(1f)) {
                                    if (username.isEmpty()) Text("用户名", color = Color(0x60CBD5E1), fontSize = 13.5.sp)
                                    BasicTextField(
                                        value = username,
                                        onValueChange = { username = it; errorMsg = "" },
                                        singleLine = true,
                                        textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                                        cursorBrush = SolidColor(accentColor),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0x12FFFFFF),
                            border = BorderStroke(1.dp, Color(0x20FFFFFF))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Rounded.Lock, null, tint = Color(0x88CBD5E1), modifier = Modifier.size(17.dp))
                                Box(modifier = Modifier.weight(1f)) {
                                    if (password.isEmpty()) Text("密码（至少 8 位）", color = Color(0x60CBD5E1), fontSize = 13.5.sp)
                                    BasicTextField(
                                        value = password,
                                        onValueChange = { password = it; errorMsg = "" },
                                        singleLine = true,
                                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                        textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                                        cursorBrush = SolidColor(accentColor),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                Icon(
                                    if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    "显示密码",
                                    tint = Color(0x88CBD5E1),
                                    modifier = Modifier.size(17.dp).clickable { passwordVisible = !passwordVisible }
                                )
                            }
                        }

                        if (errorMsg.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0x20F87171),
                                border = BorderStroke(1.dp, Color(0x40F87171))
                            ) {
                                Text(
                                    errorMsg,
                                    color = Color(0xFFFCA5A5),
                                    fontSize = 12.sp,
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .bounceClick(enabled = !submitting) {
                                    if (username.isBlank() || password.length < 8) {
                                        errorMsg = "请输入用户名和至少 8 位密码"
                                    } else {
                                        submitting = true
                                        val cb: (String) -> Unit = { err ->
                                            submitting = false
                                            errorMsg = err
                                        }
                                        if (isRegister) onRegister(username, password, cb) else onLogin(username, password, cb)
                                    }
                                },
                            shape = RoundedCornerShape(12.dp),
                            color = accentColor.copy(alpha = 0.28f),
                            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f))
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (submitting) {
                                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                                } else {
                                    Text(
                                        if (isRegister) "注册" else "登录",
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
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
