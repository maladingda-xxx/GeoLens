package com.example.geolens.feature.explore

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.example.geolens.domain.Source
import com.example.geolens.domain.discovery.Discovery
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.example.geolens.domain.RecordId
import com.example.geolens.feature.museum.MuseumViewModel
import com.example.geolens.feature.museum.Specimen
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.geolens.R
import com.example.geolens.ui.*
import com.example.geolens.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class NotebookStats(val saved: Int, val favorites: Int, val completed: Int, val days: Int = 0, val categories: Int = 0)

fun ExploreUiState.stats(): NotebookStats {
    val date = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
    return NotebookStats(savedDiscoveries.size,
    savedDiscoveries.count { it.favorite }, progress.count { it.realAchievementEligible },
    savedDiscoveries.map { date.format(java.util.Date(it.discoveredAt)) }.distinct().size,
    savedDiscoveries.filter { it.category != com.example.geolens.domain.observation.ObservationCategory.UNKNOWN }
        .map { it.category }.distinct().size)
}

internal fun greeting(hour: Int) = when (hour) {
    in 5..10 -> "早上好"
    in 11..13 -> "中午好"
    in 14..17 -> "下午好"
    else -> "晚上好"
}

@Composable
fun ExploreScreen(
    viewModel: ExploreViewModel, onLens: () -> Unit, onMuseum: (Boolean) -> Unit,
    onTasks: () -> Unit, onSample: (String) -> Unit, onAchievements: () -> Unit,
    modifier: Modifier, dock: Dp, museum: MuseumViewModel,
    map: com.example.geolens.feature.map.MapViewModel, onPark: (com.example.geolens.data.location.Park) -> Unit,
    onOpen: (RecordId) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var now by remember { mutableStateOf(Calendar.getInstance()) }
    LifecycleResumeEffect(Unit) {
        now = Calendar.getInstance()
        viewModel.refreshSuggestions()
        onPauseOrDispose { }
    }
    val date = remember(now) { SimpleDateFormat("M月d日  EEEE", Locale.CHINA).format(now.time) }
    val cover = state.savedDiscoveries.firstOrNull { it.evolution != null && it.source != Source.MOCK }
        ?: state.savedDiscoveries.firstOrNull { it.source != Source.MOCK }
    val scroll = rememberScrollState()
    val reduced = LocalReducedMotion.current
    var guide by rememberSaveable { mutableStateOf<GuidePhoto?>(null) }
    BoxWithConstraints(modifier) {
        val scale = (maxWidth / 390.dp).coerceIn(1f, 1.4f)
        val margin = 16.dp * scale
        val gap = 8.dp * scale
        val side = (maxWidth - margin * 2 - gap * 2) / 3
        val heroHeight = minOf(maxWidth * .775f, maxHeight * .36f).coerceAtLeast(224.dp)
        val limit = with(LocalDensity.current) { (heroHeight - 68.dp).toPx() }
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = dock + 20.dp)) {
            Box(Modifier.fillMaxWidth().background(Night).clip(RectangleShape)) {
                if (cover != null) Specimen(cover, museum, Modifier.matchParentSize(), 1024)
                else FieldArt(R.drawable.field_alpine, "雪山与湖泊 · 示意",
                    Modifier.matchParentSize().graphicsLayer {
                        if (!reduced) translationY = scroll.value * .18f
                    })
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                    0f to Color.Black.copy(.25f), .3f to Color.Black.copy(.1f), .44f to Color.Transparent,
                    .68f to Color.Transparent, .91f to Color.Black.copy(.46f), 1f to Color.Black.copy(.32f))))
                Column(Modifier.fillMaxWidth().heightIn(min = heroHeight), verticalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.statusBarsPadding().padding(horizontal = margin).padding(top = 14.dp * scale, bottom = 4.dp)) {
                        Text(date, color = Paper, fontSize = 13.sp * scale, lineHeight = 20.sp * scale)
                        Text("探索", color = Paper, style = type.displaySmall.copy(
                            shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(.35f), blurRadius = 12f)), fontSize = 34.sp * scale,
                            lineHeight = 43.sp * scale, modifier = Modifier.semantics { heading() })
                    }
                    Row(Modifier.fillMaxWidth().clickable { if (cover == null) onLens() else onOpen(cover.id) }
                        .heightIn(min = 60.dp * scale).padding(horizontal = margin, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Glyph(if (cover == null) Mark.Camera else Mark.Book, 26.dp * scale, Paper)
                        Text(if (cover == null) "拍下你的第一件自然发现" else "重温发现 · " + cover.analysis.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Paper, style = type.bodyLarge, fontSize = 16.sp * scale,
                            lineHeight = 23.sp * scale, modifier = Modifier.weight(1f, false))
                        Glyph(Mark.Next, 16.dp * scale, Paper)
                    }
                }
            }
            val empty = state.notebookReady && state.savedDiscoveries.isEmpty()
            Row(Modifier.padding(horizontal = margin).fillMaxWidth().clickable {
                if (empty) onLens() else onMuseum(false)
            }.heightIn(min = 52.dp * scale), verticalAlignment = Alignment.CenterVertically) {
                SectionTitle(if (empty) "试试这些发现" else "最近发现", scale, Modifier.weight(1f))
                if (empty) Text("开始探索", color = palette.primary, style = type.bodyMedium, fontSize = 14.sp * scale)
                Glyph(Mark.Next, 17.dp * scale, if (empty) palette.primary else palette.onSurfaceVariant)
            }
            RecentPhotos(state.savedDiscoveries, state.notebookReady, museum, margin, gap, side, scale,
                onOpen, onGuide = { guide = it })
            Column(Modifier.padding(horizontal = margin)) {
                if (!com.example.geolens.BuildConfig.LAB) {
                    NearbyParks(map, onPark)
                    HorizontalDivider(Modifier.padding(vertical = 12.dp))
                    state.suggestions.firstOrNull()?.let { suggestion ->
                        Kicker("今日观察")
                        Text(suggestion.template.goal, style = type.bodyLarge)
                        Link("查看任务", onTasks, Mark.Task)
                    }
                }
                SectionTitle(if (com.example.geolens.BuildConfig.LAB) "地貌探索" else "地貌科普案例", scale, Modifier.padding(top = 15.dp * scale, bottom = 9.dp * scale))
                Terrain("河谷", GuidePhoto.BEND, scale) { onSample("river-valley") }
                Spacer(Modifier.height(6.dp * scale))
                Terrain("台地边缘", GuidePhoto.MESA, scale) { onSample("plateau-edge") }
                Spacer(Modifier.height(16.dp))
                val active = state.progress.count { !it.completed }
                IndexRow(Mark.Task, "探索任务", if (active == 0) null else "$active 项进行中", onTasks)
                HorizontalDivider(color = palette.outlineVariant, thickness = Dp.Hairline)
                IndexRow(Mark.Medal, "探索足迹", null, onAchievements)
            }
        }
        // Fade content out below the floating controls, including the system gesture area.
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(dock)
            .background(Brush.verticalGradient(.08f to Color.Transparent,
                .6f to palette.surface.copy(alpha = .78f), .85f to palette.surface)))
        Box(Modifier.fillMaxWidth().graphicsLayer {
            alpha = if (reduced) { if (scroll.value > limit) 1f else 0f }
                else ((scroll.value - limit + 56.dp.toPx()) / 56.dp.toPx()).coerceIn(0f, 1f)
        }.background(Night.copy(.94f)).statusBarsPadding().padding(10.dp).clearAndSetSemantics {},
            contentAlignment = Alignment.Center) {
            Text("探索", color = Paper, style = type.titleMedium)
        }
    }
    guide?.let { photo ->
        GuideSheet(examples.first { it.photo == photo }, { guide = null }) {
            guide = null
            onLens()
        }
    }
}

@Composable
private fun SectionTitle(label: String, scale: Float, modifier: Modifier) {
    Text(label, modifier.semantics { heading() }, style = type.headlineSmall,
        fontSize = 21.sp * scale, lineHeight = 29.sp * scale)
}

private data class Example(val photo: GuidePhoto, val title: String, val prompt: String)

private val examples = listOf(
    Example(GuidePhoto.FERN, "蕨类", "看看叶片两侧的小叶是怎样排列的。再翻到叶背，找找有没有成排的小圆点。"),
    Example(GuidePhoto.SANDSTONE, "砂岩", "沿着一条纹理看过去。它在哪里变细，又在哪里和另一组纹理相交？"),
    Example(GuidePhoto.CONE, "松果", "从松果底部选一片鳞片，沿斜线向上数一数。换个方向，还能找到另一条螺旋线吗？"),
)

@Composable
private fun RecentPhotos(
    recent: List<Discovery>, ready: Boolean, museum: MuseumViewModel,
    margin: Dp, gap: Dp, side: Dp, scale: Float, onOpen: (RecordId) -> Unit, onGuide: (GuidePhoto) -> Unit,
) {
    val tile = Modifier.size(side).clip(RoundedCornerShape(12.dp * scale)).background(palette.surfaceContainer)
    if (!ready) {
        Row(Modifier.padding(horizontal = margin), horizontalArrangement = Arrangement.spacedBy(gap)) {
            repeat(3) { Box(tile) }
        }
        Spacer(Modifier.height(25.dp * scale))
        return
    }
    LazyRow(contentPadding = PaddingValues(horizontal = margin), horizontalArrangement = Arrangement.spacedBy(gap)) {
        items(if (recent.isEmpty() || com.example.geolens.BuildConfig.LAB) recent.size.coerceIn(3, 12) else recent.size.coerceAtMost(12),
            key = { recent.getOrNull(it)?.id?.toString() ?: "example-$it" },
            contentType = { if (it < recent.size) "record" else "example" }) { index ->
            val record = recent.getOrNull(index)
            val example = if (record == null) examples[index - recent.size] else null
            Column(Modifier.width(side).photoTap {
                if (record != null) onOpen(record.id) else onGuide(requireNotNull(example).photo)
            }) {
                if (record != null) {
                    Box(tile) {
                        Specimen(record, museum, Modifier.matchParentSize(), 512)
                        if (record.source == Source.MOCK) {
                            Text(record.source.fieldLabel, Modifier.align(Alignment.BottomStart).padding(6.dp)
                                .background(Night.copy(.72f), RoundedCornerShape(7.dp)).padding(horizontal = 5.dp, vertical = 2.dp),
                                color = Paper, fontSize = 10.sp * scale, lineHeight = 14.sp * scale)
                        }
                    }
                    val title = record.analysis.title.let {
                        if (record.source == Source.MOCK) it.removeSuffix(" · 流程演示") else it
                    }
                    Text(title, Modifier.padding(top = 4.dp), style = type.bodyMedium, fontSize = 14.sp * scale,
                        lineHeight = 21.sp * scale, maxLines = 1, overflow = TextOverflow.Ellipsis)
                } else if (example != null) {
                    GuideImage(example.photo, tile)
                    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(example.title, style = type.bodyMedium, fontSize = 14.sp * scale, lineHeight = 21.sp * scale)
                        Text("示例", Modifier.padding(start = 5.dp), style = type.bodySmall,
                            fontSize = 11.sp * scale, lineHeight = 17.sp * scale, color = palette.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GuideSheet(example: Example, onDismiss: () -> Unit, onLens: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = palette.surface,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = gutter).padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            GuideImage(example.photo, Modifier.fillMaxWidth().height(220.dp).clip(MaterialTheme.shapes.large))
            Text("${example.title} · 观察示例", style = type.headlineSmall)
            Text(example.prompt, style = type.bodyLarge)
            Action("打开镜头", onLens, mark = Mark.Camera)
        }
    }
}

@Composable
private fun Modifier.photoTap(onClick: () -> Unit): Modifier {
    val input = remember { MutableInteractionSource() }
    val pressed by input.collectIsPressedAsState()
    val reduced = LocalReducedMotion.current
    val factor by animateFloatAsState(if (pressed && !reduced) .965f else 1f,
        if (reduced) snap() else spring(.76f, 900f), label = "轻按照片")
    return graphicsLayer {
        scaleX = factor
        scaleY = factor
        alpha = if (pressed) .86f else 1f
    }.clickable(input, null, role = Role.Button, onClick = onClick)
}

@Composable
private fun Terrain(label: String, photo: GuidePhoto, scale: Float, onOpen: () -> Unit) {
    Box(Modifier.fillMaxWidth().aspectRatio(if (photo == GuidePhoto.MESA) 3.45f else 3f).photoTap(onOpen).clip(RoundedCornerShape(14.dp * scale))
        .background(palette.surfaceContainer)) {
        GuideImage(photo, Modifier.matchParentSize())
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            .28f to Color.Transparent, 1f to Color.Black.copy(.52f))))
        Text(label, Modifier.align(Alignment.BottomStart).padding(12.dp * scale), color = Paper,
            style = type.titleMedium, fontSize = 16.sp * scale, lineHeight = 22.sp * scale)
    }
}

@Composable
fun Notebook(stats: NotebookStats, onMuseum: (Boolean) -> Unit, onTasks: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(vertical = 4.dp)) {
        listOf("发现" to stats.saved, "收藏" to stats.favorites, "完成任务" to stats.completed).forEachIndexed { index, (label, count) ->
            if (index > 0) VerticalDivider(Modifier.padding(vertical = 8.dp))
            Column(Modifier.weight(1f).clickable(role = Role.Button, onClick = { if (index == 2) onTasks() else onMuseum(index == 1) })
                .padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(count.toString(), style = type.headlineMedium, color = palette.primary)
                Note(label)
            }
        }
    }
}
