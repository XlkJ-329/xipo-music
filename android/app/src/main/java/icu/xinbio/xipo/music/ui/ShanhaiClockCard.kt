package icu.xinbio.xipo.music.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val DAILY_QUOTES = listOf(
    "“错过落日余晖，还会有满天星辰。”",
    "“山海自有归期，风雨自有相逢。”",
    "“在无损声波的缝隙里，世界慢了下来。”",
    "“所有的温柔，都藏在耳机响起的那一秒。”",
    "“把喧嚣留给白昼，把星河与旋律留给此刻。”",
    "“有些旋律一旦响起，就像翻开一整段夏天。”",
    "“听懂一首歌，往往比遇见一个人更早。”",
    "“风停在耳畔的时候，留给音乐一点空白。”"
)

private enum class PosterScene(val label: String) {
    DAWN("晨曦云海"),
    AZURE("晴空碧海"),
    SUNSET("落日熔金"),
    TWILIGHT("暮蓝山海"),
    AURORA("极光冰原"),
    RAIN("雨夜微光");

    companion object {
        fun forHour(hour: Int): PosterScene = when (hour) {
            in 5..8 -> DAWN
            in 9..14 -> AZURE
            in 15..18 -> SUNSET
            in 19..21 -> TWILIGHT
            in 22..23 -> AURORA
            else -> RAIN
        }
    }
}

@Composable
fun ShanhaiClockCard(
    activeCoverUrl: String? = null,
    coverPool: List<String> = emptyList(),
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val initScene = remember {
        PosterScene.forHour(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)).ordinal
    }
    var quoteIdx by remember { mutableIntStateOf(0) }
    var sceneIdx by remember { mutableIntStateOf(initScene) }
    var coverOffset by remember { mutableIntStateOf(0) }
    var useCoverPoster by remember { mutableStateOf(true) }
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(15_000L)
        }
    }

    // Reset manual cover offset whenever the actively playing song changes so the poster follows playback
    LaunchedEffect(activeCoverUrl) {
        coverOffset = 0
    }

    val effectiveCovers = remember(activeCoverUrl, coverPool) {
        val out = LinkedHashSet<String>()
        if (!activeCoverUrl.isNullOrBlank()) out.add(activeCoverUrl)
        for (u in coverPool) {
            if (u.isNotBlank()) out.add(u)
            if (out.size >= 16) break
        }
        out.toList()
    }

    val displayedCover = if (useCoverPoster && effectiveCovers.isNotEmpty()) {
        effectiveCovers[coverOffset % effectiveCovers.size]
    } else null

    val dateStr = remember(nowMs) {
        SimpleDateFormat("yyyy年MM月dd日EEEE", Locale.CHINA).format(Date(nowMs))
    }
    val timeStr = remember(nowMs) {
        SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(nowMs))
    }

    val backdropKey = if (displayedCover != null) "cover:$displayedCover" else "scene:$sceneIdx"

    Surface(
        modifier = modifier.clip(RoundedCornerShape(22.dp)),
        shape = RoundedCornerShape(22.dp),
        color = Color(0xCC0A1526),
        border = BorderStroke(1.dp, Color(0x24FFFFFF))
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Crossfade(
                targetState = backdropKey,
                animationSpec = tween(durationMillis = 550),
                label = "posterBackdropCrossfade"
            ) { key ->
                if (key.startsWith("cover:")) {
                    val url = key.removePrefix("cover:")
                    Box(modifier = Modifier.fillMaxSize()) {
                        AsyncImage(
                            model = url,
                            contentDescription = "专辑海报",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        // Editorial poster atmospheric lighting & silky top/bottom contrast scrim
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.0f to Color(0xB8060B14),
                                            0.28f to Color(0x48070C16),
                                            0.54f to Color(0x36080E1A),
                                            0.78f to Color(0xBF070C16),
                                            1.0f to Color(0xEB050912)
                                        )
                                    )
                                )
                        )
                    }
                } else {
                    val idx = key.removePrefix("scene:").toIntOrNull() ?: 0
                    val scene = PosterScene.entries[idx % PosterScene.entries.size]
                    CuratedScenicBackdrop(scene = scene, modifier = Modifier.fillMaxSize())
                }
            }

            // Foreground Typography Overlay
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = if (compact) 16.dp else 22.dp, vertical = if (compact) 11.dp else 20.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = dateStr,
                            color = Color(0xE0E2ECFA),
                            fontSize = if (compact) 11.sp else 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(Modifier.height(if (compact) 1.dp else 4.dp))
                        Text(
                            text = timeStr,
                            color = Color.White,
                            fontSize = if (compact) 34.sp else 52.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-1.5).sp
                        )
                    }

                    Column {
                        Text(
                            text = DAILY_QUOTES[quoteIdx],
                            color = Color(0xF5FFFFFF),
                            fontSize = if (compact) 13.5.sp else 17.5.sp,
                            lineHeight = if (compact) 19.sp else 26.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = if (compact) 1 else 3
                        )
                        Spacer(Modifier.height(if (compact) 6.dp else 7.dp))
                        if (!compact) {
                            Text(
                                text = "— 每日热评",
                                color = Color(0xA8CBD5E1),
                                fontSize = 12.sp
                            )
                            Spacer(Modifier.height(14.dp))
                        }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color(0x28FFFFFF),
                            border = BorderStroke(1.dp, Color(0x32FFFFFF)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    quoteIdx = (quoteIdx + 1) % DAILY_QUOTES.size
                                    if (useCoverPoster && effectiveCovers.size > 1) {
                                        coverOffset = (coverOffset + 1) % effectiveCovers.size
                                    } else {
                                        sceneIdx = (sceneIdx + 1) % PosterScene.entries.size
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = if (compact) 11.dp else 13.dp, vertical = if (compact) 5.dp else 6.5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "换一条",
                                    tint = Color(0xEEF1F5F9),
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "换一条",
                                    color = Color(0xF2F1F5F9),
                                    fontSize = if (compact) 11.5.sp else 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        if (effectiveCovers.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color(0x1EFFFFFF),
                                border = BorderStroke(1.dp, Color(0x28FFFFFF)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { useCoverPoster = !useCoverPoster }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = if (compact) 10.dp else 11.dp, vertical = if (compact) 5.dp else 6.5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (useCoverPoster) Icons.Rounded.AutoAwesome else Icons.Rounded.Image,
                                        contentDescription = "切换背景风格",
                                        tint = Color(0xDDE2E8F0),
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = if (useCoverPoster) "画卷" else "封面",
                                        color = Color(0xE0E2E8F0),
                                        fontSize = if (compact) 11.5.sp else 12.sp,
                                        fontWeight = FontWeight.Medium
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

/**
 * 6 curated smooth-Bézier atmospheric poster illustrations (dawn mist, azure horizon,
 * golden sunset, twilight moonlit ridges, aurora peaks, and midnight bokeh rain).
 */
@Composable
private fun CuratedScenicBackdrop(scene: PosterScene, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        fun smoothRidge(yBase: Float, c1x: Float, c1y: Float, c2x: Float, c2y: Float, endY: Float): Path =
            Path().apply {
                moveTo(0f, h * yBase)
                cubicTo(w * c1x, h * c1y, w * c2x, h * c2y, w, h * endY)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }

        when (scene) {
            PosterScene.DAWN -> {
                drawRect(
                    Brush.verticalGradient(
                        listOf(Color(0xFF1B2142), Color(0xFF47375D), Color(0xFFB86B6F), Color(0xFFE9A87C), Color(0xFF1C1E35))
                    )
                )
                val sun = Offset(w * 0.62f, h * 0.45f)
                drawCircle(
                    Brush.radialGradient(listOf(Color(0xD8FFF3D6), Color(0x55F9A884), Color.Transparent), sun, w * 0.52f),
                    radius = w * 0.52f, center = sun
                )
                drawCircle(Color(0xFFFFF4DC), radius = w * 0.085f, center = sun)
                drawPath(smoothRidge(0.56f, 0.24f, 0.44f, 0.68f, 0.54f, 0.48f), Color(0xCC3C2E52))
                drawPath(smoothRidge(0.62f, 0.30f, 0.53f, 0.72f, 0.64f, 0.56f), Color(0xE0211D38))
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC0C0F1E)), startY = h * 0.55f, endY = h))
            }

            PosterScene.AZURE -> {
                drawRect(
                    Brush.verticalGradient(
                        listOf(Color(0xFF0A2444), Color(0xFF124B74), Color(0xFF2882A3), Color(0xFF0E3854), Color(0xFF071729))
                    )
                )
                val glow = Offset(w * 0.72f, h * 0.28f)
                drawCircle(
                    Brush.radialGradient(listOf(Color(0x99E0F7FF), Color(0x337DD3FC), Color.Transparent), glow, w * 0.55f),
                    radius = w * 0.55f, center = glow
                )
                // Soft sunlit cloud wisps
                for ((cx, cy, rx) in listOf(Triple(0.32f, 0.36f, 0.28f), Triple(0.70f, 0.42f, 0.32f))) {
                    drawCircle(
                        Brush.radialGradient(listOf(Color(0x38FFFFFF), Color.Transparent), Offset(w * cx, h * cy), w * rx),
                        radius = w * rx, center = Offset(w * cx, h * cy)
                    )
                }
                drawPath(smoothRidge(0.57f, 0.28f, 0.50f, 0.70f, 0.58f, 0.52f), Color(0xBB0D3A58))
                drawPath(smoothRidge(0.64f, 0.36f, 0.60f, 0.78f, 0.66f, 0.61f), Color(0xE0082238))
                for (i in 0..7) {
                    val ry = h * 0.64f + i * 14f
                    val hw = (w * 0.22f - i * 8f).coerceAtLeast(16f)
                    drawLine(
                        Color(0x55BAE6FD).copy(alpha = (0.45f - i * 0.045f).coerceAtLeast(0.08f)),
                        Offset(w * 0.66f - hw, ry), Offset(w * 0.66f + hw, ry), strokeWidth = 2.6f, cap = StrokeCap.Round
                    )
                }
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xC805101F)), startY = h * 0.60f, endY = h))
            }

            PosterScene.SUNSET -> {
                drawRect(
                    Brush.verticalGradient(
                        listOf(Color(0xFF1A1432), Color(0xFF5A254B), Color(0xFFC45249), Color(0xFFE79253), Color(0xFF160E21))
                    )
                )
                val sun = Offset(w * 0.56f, h * 0.48f)
                drawCircle(
                    Brush.radialGradient(listOf(Color(0xDDFFE8B5), Color(0x66FB7185), Color.Transparent), sun, w * 0.54f),
                    radius = w * 0.54f, center = sun
                )
                drawCircle(Color(0xFFFFEBC2), radius = w * 0.105f, center = sun)
                drawPath(smoothRidge(0.55f, 0.22f, 0.45f, 0.66f, 0.56f, 0.47f), Color(0xCC4B2142))
                drawPath(smoothRidge(0.61f, 0.34f, 0.54f, 0.74f, 0.62f, 0.55f), Color(0xEB22112A))
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xD60C0816)), startY = h * 0.58f, endY = h))
            }

            PosterScene.TWILIGHT -> {
                drawRect(
                    Brush.verticalGradient(
                        listOf(Color(0xFF071124), Color(0xFF102542), Color(0xFF1A3E5E), Color(0xFF0B1C31), Color(0xFF060E1B))
                    )
                )
                val moon = Offset(w * 0.68f, h * 0.40f)
                drawCircle(
                    Brush.radialGradient(listOf(Color(0x99FFF4D6), Color(0x2E7DD3FC), Color.Transparent), moon, w * 0.46f),
                    radius = w * 0.46f, center = moon
                )
                drawCircle(Color(0xFFFEF6DC), radius = w * 0.088f, center = moon)
                for ((sx, sy, r) in listOf(
                    Triple(0.18f, 0.23f, 2.0f), Triple(0.36f, 0.29f, 1.6f), Triple(0.52f, 0.25f, 2.2f),
                    Triple(0.84f, 0.22f, 1.8f), Triple(0.88f, 0.34f, 1.4f), Triple(0.42f, 0.37f, 1.5f)
                )) {
                    drawCircle(Color(0xBBFFFFFF), radius = r, center = Offset(w * sx, h * sy))
                }
                drawPath(smoothRidge(0.55f, 0.25f, 0.43f, 0.65f, 0.53f, 0.47f), Color(0xCC163350))
                drawPath(smoothRidge(0.60f, 0.32f, 0.51f, 0.75f, 0.60f, 0.53f), Color(0xEB0B1D33))
                for (i in 0..8) {
                    val ry = h * 0.60f + i * 12f
                    val hw = (w * 0.13f - i * 4f).coerceAtLeast(10f)
                    drawLine(
                        Color(0x88FDE68A).copy(alpha = (0.50f - i * 0.048f).coerceAtLeast(0.06f)),
                        Offset(moon.x - hw, ry), Offset(moon.x + hw, ry), strokeWidth = 2.6f, cap = StrokeCap.Round
                    )
                }
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC050C17)), startY = h * 0.62f, endY = h))
            }

            PosterScene.AURORA -> {
                drawRect(
                    Brush.verticalGradient(
                        listOf(Color(0xFF040A18), Color(0xFF0A1B30), Color(0xFF0E293A), Color(0xFF07111F))
                    )
                )
                // Flowing emerald & violet aurora curtains
                val aur1 = Offset(w * 0.38f, h * 0.36f)
                val aur2 = Offset(w * 0.72f, h * 0.30f)
                drawCircle(
                    Brush.radialGradient(listOf(Color(0x7834D399), Color(0x282DD4BF), Color.Transparent), aur1, w * 0.58f),
                    radius = w * 0.58f, center = aur1
                )
                drawCircle(
                    Brush.radialGradient(listOf(Color(0x66818CF8), Color(0x22C084FC), Color.Transparent), aur2, w * 0.52f),
                    radius = w * 0.52f, center = aur2
                )
                for ((sx, sy) in listOf(0.16f to 0.22f, 0.30f to 0.18f, 0.58f to 0.21f, 0.80f to 0.26f, 0.46f to 0.32f, 0.88f to 0.40f)) {
                    drawCircle(Color(0xCCFFFFFF), radius = 1.8f, center = Offset(w * sx, h * sy))
                }
                drawPath(smoothRidge(0.58f, 0.24f, 0.46f, 0.68f, 0.56f, 0.49f), Color(0xD80B2031))
                drawPath(smoothRidge(0.64f, 0.36f, 0.56f, 0.76f, 0.64f, 0.58f), Color(0xF0061220))
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xD0040914)), startY = h * 0.60f, endY = h))
            }

            PosterScene.RAIN -> {
                drawRect(
                    Brush.verticalGradient(
                        listOf(Color(0xFF090D18), Color(0xFF111B30), Color(0xFF192742), Color(0xFF0A101E))
                    )
                )
                // Warm & cool city night bokeh orbs
                for ((cx, cy, r, col) in listOf(
                    listOf(0.28f, 0.44f, 0.24f, Color(0x3838BDF8)),
                    listOf(0.74f, 0.38f, 0.28f, Color(0x36F472B6)),
                    listOf(0.58f, 0.56f, 0.22f, Color(0x30FBBF24)),
                    listOf(0.22f, 0.64f, 0.18f, Color(0x2A34D399))
                )) {
                    val c = Offset(w * (cx as Float), h * (cy as Float))
                    val rad = w * (r as Float)
                    drawCircle(Brush.radialGradient(listOf(col as Color, Color.Transparent), c, rad), radius = rad, center = c)
                }
                // Delicate diagonal rain glints
                for (i in 0..16) {
                    val rx = w * ((i * 0.17f + 0.08f) % 1.0f)
                    val ry = h * ((i * 0.13f + 0.15f) % 0.78f)
                    drawLine(
                        Color(0x28E2E8F0),
                        Offset(rx, ry), Offset(rx - 14f, ry + 42f),
                        strokeWidth = 1.5f, cap = StrokeCap.Round
                    )
                }
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xD8060A14)), startY = h * 0.58f, endY = h))
            }
        }
    }
}
