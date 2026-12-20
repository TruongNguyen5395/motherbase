package dev.hermeskotlin.ui.knowledge

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.CircleAlert
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Maximize
import com.composables.icons.lucide.Network
import com.composeunstyled.Text
import com.composeunstyled.UnstyledIcon
import com.composeunstyled.theme.Theme
import dev.hermeskotlin.core.knowledge.NoteType
import dev.hermeskotlin.designsystem.accent
import dev.hermeskotlin.designsystem.bodySmall
import dev.hermeskotlin.designsystem.caption
import dev.hermeskotlin.designsystem.colors
import dev.hermeskotlin.designsystem.components.Button
import dev.hermeskotlin.designsystem.components.ButtonSize
import dev.hermeskotlin.designsystem.components.ButtonVariant
import dev.hermeskotlin.designsystem.components.Chip
import dev.hermeskotlin.designsystem.components.IconButton
import dev.hermeskotlin.designsystem.components.SectionLabel
import dev.hermeskotlin.designsystem.components.SegmentedControl
import dev.hermeskotlin.designsystem.components.Spinner
import dev.hermeskotlin.designsystem.danger
import dev.hermeskotlin.designsystem.stroke
import dev.hermeskotlin.designsystem.success
import dev.hermeskotlin.designsystem.surface
import dev.hermeskotlin.designsystem.surface2
import dev.hermeskotlin.designsystem.text
import dev.hermeskotlin.designsystem.textSecondary
import dev.hermeskotlin.designsystem.textTertiary
import dev.hermeskotlin.designsystem.typography
import dev.hermeskotlin.designsystem.warning
import dev.hermeskotlin.ui.components.EmptyState
import dev.hermeskotlin.ui.resources.*
import org.jetbrains.compose.resources.stringResource
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

private const val MIN_ZOOM = 0.5f
private const val MAX_ZOOM = 12f

/** Zoom from which every node is named, not only the best linked ones. */
private const val LABEL_ALL_ZOOM = 2.5f

/** Where the graph sits in its window: how far it is zoomed and moved. Kept apart so a button can reset it. */
@Stable
internal class GraphViewport {
    var zoom by mutableFloatStateOf(1f)
    var pan by mutableStateOf(Offset.Zero)
    fun reset() {
        zoom = 1f
        pan = Offset.Zero
    }
}

/** The colour of each kind of note, taken from the theme so it reads on both the light and the dark one. */
@Composable
private fun typeColors(): Map<NoteType, Color> {
    val accent = Theme[colors][accent]
    val success = Theme[colors][success]
    val warning = Theme[colors][warning]
    val danger = Theme[colors][danger]
    val neutral = Theme[colors][textTertiary]
    return remember(accent, success, warning, danger, neutral) {
        mapOf(
            NoteType.Concept to accent,
            NoteType.SourceSummary to success,
            NoteType.Entity to warning,
            NoteType.Experience to danger,
            NoteType.Comparison to rotateHue(accent, 140f),
            NoteType.Analysis to rotateHue(accent, 220f),
            NoteType.Note to neutral,
        )
    }
}

internal fun rotateHue(color: Color, degrees: Float): Color {
    val r = color.red; val g = color.green; val b = color.blue
    val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
    val d = mx - mn
    var h = when {
        d == 0f -> 0f
        mx == r -> 60f * (((g - b) / d) % 6f)
        mx == g -> 60f * ((b - r) / d + 2f)
        else -> 60f * ((r - g) / d + 4f)
    }
    if (h < 0f) h += 360f
    // A grey has no hue to turn: give it a hue and some colour, so the result is told apart from the neutral.
    val s = if (mx == 0f) 0f else max(d / mx, 0.45f)
    val v = mx.coerceIn(0.55f, 0.95f)
    return Color.hsv(((h + degrees) % 360f + 360f) % 360f, s, v)
}

/** Everything about one placed graph that drawing needs, made once: edge paths and label order. */
private class GraphDrawData(val graph: PlacedGraph) {
    val edges = Path().apply {
        for (i in 0 until graph.edgeCount) {
            moveTo(graph.xs[graph.edgeFrom[i]], graph.ys[graph.edgeFrom[i]])
            lineTo(graph.xs[graph.edgeTo[i]], graph.ys[graph.edgeTo[i]])
        }
    }

    /** Degree from which a node is named at any zoom: about the best linked tenth. */
    val labelDegree: Int = run {
        if (graph.size <= 40) 0 else graph.degrees.sortedDescending()[graph.size / 10]
    }

    fun edgesOf(node: Int): Path = Path().apply {
        for (n in graph.neighbours[node]) {
            moveTo(graph.xs[node], graph.ys[node])
            lineTo(graph.xs[n], graph.ys[n])
        }
    }
}

/**
 * The notes as dots joined by their links, sized by how many links they have and coloured by type. Drag to move,
 * pinch (a touch screen) or the wheel (a mouse or trackpad) to zoom, tap a dot to open that note, hover a dot to
 * light up what it links to. Positions come ready from [GraphLayout]; a frame only moves, scales and draws them.
 */
@Composable
internal fun GraphCanvas(
    graph: PlacedGraph,
    viewport: GraphViewport,
    onOpen: (slug: String) -> Unit,
    modifier: Modifier = Modifier,
    /** The note this graph is about or the one on show: drawn with a ring. */
    centerSlug: String? = null,
    description: String,
) {
    val data = remember(graph) { GraphDrawData(graph) }
    val palette = typeColors()
    val edgeColor = Theme[colors][textTertiary]
    val lit = Theme[colors][accent]
    val ink = Theme[colors][text]
    val labelStyle = Theme[typography][caption]
    val measurer = rememberTextMeasurer(cacheSize = 512)
    var size by remember { mutableStateOf(IntSize.Zero) }
    var hovered by remember(graph) { mutableIntStateOf(-1) }
    val centerIndex = remember(graph, centerSlug) { centerSlug?.let { graph.indexOf(it) } ?: -1 }
    val hoveredEdges = remember(data, hovered) { if (hovered >= 0) data.edgesOf(hovered) else null }
    val hoveredSet = remember(graph, hovered) {
        if (hovered < 0) null else HashSet<Int>().also { s ->
            s += hovered
            for (n in graph.neighbours[hovered]) s += n
        }
    }

    // The pixel of a node: centre of the window, plus the move, plus its place scaled.
    fun baseScale(): Float = min(size.width, size.height) / 2f * 0.86f
    fun scale(): Float = baseScale() * viewport.zoom
    fun screenX(i: Int, s: Float) = size.width / 2f + viewport.pan.x + graph.xs[i] * s
    fun screenY(i: Int, s: Float) = size.height / 2f + viewport.pan.y + graph.ys[i] * s

    fun radiusPx(i: Int, density: Float): Float {
        val share = if (graph.maxDegree == 0) 0f else sqrt(graph.degrees[i].toFloat() / graph.maxDegree)
        return (3.5f + 8f * share) * density * viewport.zoom.pow(0.3f)
    }

    fun nodeAt(at: Offset, density: Float, slop: Float): Int {
        val s = scale()
        var best = -1
        var bestD = Float.MAX_VALUE
        for (i in 0 until graph.size) {
            val dx = screenX(i, s) - at.x
            val dy = screenY(i, s) - at.y
            val d2 = dx * dx + dy * dy
            val reach = radiusPx(i, density) + slop
            if (d2 <= reach * reach && d2 < bestD) {
                best = i
                bestD = d2
            }
        }
        return best
    }

    fun zoomAt(factor: Float, at: Offset, move: Offset) {
        val old = viewport.zoom
        val next = (old * factor).coerceIn(MIN_ZOOM, MAX_ZOOM)
        val centre = Offset(size.width / 2f, size.height / 2f)
        // The point under [at] stays under it.
        val moved = (at - centre) - ((at - centre) - viewport.pan) * (next / old) + move
        val reach = baseScale() * next
        val limit = Offset(size.width / 2f + reach, size.height / 2f + reach)
        viewport.zoom = next
        viewport.pan = Offset(moved.x.coerceIn(-limit.x, limit.x), moved.y.coerceIn(-limit.y, limit.y))
    }

    Canvas(
        modifier
            .clipToBounds()
            .onSizeChanged { size = it }
            .semantics { contentDescription = description }
            .pointerInput(graph) {
                // Hover (a mouse) and the wheel; neither takes events from the gestures below.
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val change = event.changes.firstOrNull() ?: continue
                        when (event.type) {
                            PointerEventType.Move -> if (!change.pressed) hovered = nodeAt(change.position, density, 4f * density)
                            PointerEventType.Exit -> hovered = -1
                            PointerEventType.Scroll -> {
                                val dy = event.changes.fold(0f) { acc, c -> acc + c.scrollDelta.y }
                                if (dy != 0f) {
                                    zoomAt(exp(-dy * 0.12f), change.position, Offset.Zero)
                                    event.changes.forEach { it.consume() }
                                }
                            }
                            else -> Unit
                        }
                    }
                }
            }
            .pointerInput(graph) {
                detectTransformGestures { centroid, pan, zoom, _ -> zoomAt(zoom, centroid, pan) }
            }
            .pointerInput(graph) {
                detectTapGestures { at ->
                    val hit = nodeAt(at, density, 10f * density)
                    if (hit >= 0) onOpen(graph.nodes[hit].slug)
                }
            },
    ) {
        val s = scale()
        val cx = size.width / 2f + viewport.pan.x
        val cy = size.height / 2f + viewport.pan.y
        val dim = hoveredSet != null
        // All links in one path, made once; the stroke is thinned by the zoom so it stays a hairline.
        withTransform({
            translate(cx, cy)
            scale(s, s, Offset.Zero)
        }) {
            drawPath(data.edges, edgeColor.copy(alpha = if (dim) 0.12f else 0.32f), style = Stroke(width = 1f / s * density))
            hoveredEdges?.let { drawPath(it, lit, style = Stroke(width = 1.8f / s * density)) }
        }
        val zoomedIn = viewport.zoom >= LABEL_ALL_ZOOM
        val margin = 24f * density
        for (i in 0 until graph.size) {
            val x = screenX(i, s)
            val y = screenY(i, s)
            if (x < -margin || y < -margin || x > size.width + margin || y > size.height + margin) continue
            val r = radiusPx(i, density)
            val on = hoveredSet == null || i in hoveredSet
            val colour = palette[NoteType.of(graph.nodes[i].type)] ?: edgeColor
            drawCircle(colour.copy(alpha = if (on) 1f else 0.25f), r, Offset(x, y))
            if (i == centerIndex) drawCircle(ink, r + 3f * density, Offset(x, y), style = Stroke(width = 1.5f * density))
        }
        // Names: the best linked notes, the ones lit by hover, the one in focus, and everything once zoomed in.
        for (i in 0 until graph.size) {
            val named = i == hovered || i == centerIndex || (hoveredSet != null && i in hoveredSet) ||
                (hoveredSet == null && (zoomedIn || graph.degrees[i] >= data.labelDegree))
            if (!named) continue
            val x = screenX(i, s)
            val y = screenY(i, s)
            if (x < -margin || y < -margin || x > size.width + margin || y > size.height + margin) continue
            val title = graph.nodes[i].title.ifBlank { graph.nodes[i].slug }
            val laid = measurer.measure(
                title, labelStyle.copy(color = ink), overflow = TextOverflow.Ellipsis, maxLines = 1,
                constraints = Constraints(maxWidth = (170f * density).toInt()),
            )
            val at = Offset(x - laid.size.width / 2f, y + radiusPx(i, density) + 2f * density)
            drawText(laid, topLeft = at, shadow = null)
        }
    }
}

/** Who is who: a dot and the name of each kind of note in the graph. */
@Composable
private fun Legend(graph: PlacedGraph, modifier: Modifier = Modifier) {
    val palette = typeColors()
    val present = remember(graph) { graph.nodes.map { NoteType.of(it.type) }.distinct().sortedBy { it.ordinal } }
    Row(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Theme[colors][surface].copy(alpha = 0.88f))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (type in present) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).background(palette[type] ?: Theme[colors][textTertiary], CircleShape))
                Text(typeLabel(type.key), style = Theme[typography][caption], color = Theme[colors][textSecondary], maxLines = 1)
            }
        }
    }
}

/** The graph of every note on the Knowledge page: tag chips, the graph, its legend. */
@Composable
internal fun GraphPane(state: KnowledgeUiState, actions: KnowledgeActions, modifier: Modifier = Modifier) {
    val graph = state.graph
    Column(modifier.fillMaxSize()) {
        val tags = remember(state.tags, graph.tag) { shownTags(state.tags, graph.tag) }
        if (tags.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Chip(stringResource(Res.string.knowledge_filter_all_tags), selected = graph.tag == null, onClick = { actions.graphTag(null) })
                for (tag in tags) {
                    Chip("#${tag.name}", selected = graph.tag == tag.name, onClick = { actions.graphTag(if (graph.tag == tag.name) null else tag.name) }, count = tag.count.takeIf { it > 0 })
                }
            }
        }
        Box(Modifier.fillMaxSize()) {
            val placed = graph.placed
            when {
                placed == null && graph.error != null -> EmptyState(
                    Lucide.CircleAlert,
                    stringResource(Res.string.knowledge_graph_failed),
                    graph.error.ifBlank { stringResource(Res.string.knowledge_graph_failed) },
                    error = true,
                    action = { Button(stringResource(Res.string.app_try_again), onClick = actions.reload, variant = ButtonVariant.Secondary, size = ButtonSize.Small) },
                )
                placed == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Spinner() }
                placed.size == 0 -> EmptyState(Lucide.Network, stringResource(Res.string.knowledge_graph_empty_title), stringResource(Res.string.knowledge_graph_empty_body))
                else -> {
                    val viewport = remember(placed) { GraphViewport() }
                    GraphCanvas(
                        placed,
                        viewport,
                        onOpen = { actions.openNote(it, null) },
                        Modifier.fillMaxSize(),
                        centerSlug = state.open?.slug,
                        description = stringResource(Res.string.knowledge_graph_description, placed.size, placed.edgeCount),
                    )
                    Legend(placed, Modifier.align(Alignment.BottomStart).padding(8.dp))
                    Row(Modifier.align(Alignment.TopEnd).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (graph.loading) Spinner(Modifier.size(16.dp))
                        IconButton(Lucide.Maximize, contentDescription = stringResource(Res.string.knowledge_graph_reset), onClick = viewport::reset)
                    }
                }
            }
        }
    }
}

/**
 * A collapsible "Graph" section in a note: the notes it links to and from, [LocalGraphState.depth] steps out. Folded
 * on a phone ([startOpen] false), open beside the list in a wide window. Tap a dot to open that note.
 */
@Composable
internal fun LocalGraphSection(state: KnowledgeUiState, open: OpenNote, actions: KnowledgeActions, startOpen: Boolean) {
    var expanded by rememberSaveable(startOpen) { mutableStateOf(startOpen) }
    val slug = open.slug
    LaunchedEffect(slug, expanded) { if (expanded) actions.loadLocalGraph(slug) }
    val local = state.localGraph?.takeIf { it.slug == slug }
    val label = stringResource(if (expanded) Res.string.knowledge_graph_hide else Res.string.knowledge_graph_show)
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClickLabel = label) { expanded = !expanded }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            UnstyledIcon(if (expanded) Lucide.ChevronDown else Lucide.ChevronRight, contentDescription = label, tint = Theme[colors][textTertiary], modifier = Modifier.size(16.dp))
            Box(Modifier.weight(1f)) { SectionLabel(stringResource(Res.string.knowledge_graph_section)) }
        }
        if (expanded) {
            val one = stringResource(Res.string.knowledge_graph_depth_1)
            val two = stringResource(Res.string.knowledge_graph_depth_2)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                SegmentedControl(
                    options = listOf(1, 2),
                    selected = (local?.depth ?: 1).coerceIn(1, 2),
                    onSelect = actions.localDepth,
                    optionLabel = { if (it == 1) one else two },
                )
            }
            Box(
                Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(12.dp)).background(Theme[colors][surface2]),
                contentAlignment = Alignment.Center,
            ) {
                val placed = local?.placed
                when {
                    placed != null && placed.size > 1 -> {
                        val viewport = remember(placed) { GraphViewport() }
                        GraphCanvas(
                            placed, viewport,
                            onOpen = { if (it != slug) actions.openNote(it, null) },
                            Modifier.fillMaxSize(),
                            centerSlug = slug,
                            description = stringResource(Res.string.knowledge_graph_description, placed.size, placed.edgeCount),
                        )
                        Row(Modifier.align(Alignment.TopEnd).padding(2.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (local.loading) Spinner(Modifier.size(16.dp))
                            IconButton(Lucide.Maximize, contentDescription = stringResource(Res.string.knowledge_graph_reset), onClick = viewport::reset)
                        }
                    }
                    placed != null && !local.loading -> Text(
                        stringResource(Res.string.knowledge_graph_local_empty),
                        style = Theme[typography][bodySmall], color = Theme[colors][textTertiary], modifier = Modifier.padding(16.dp),
                    )
                    local?.error != null && placed == null -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(16.dp)) {
                        Text(local.error.ifBlank { stringResource(Res.string.knowledge_graph_failed) }, style = Theme[typography][bodySmall], color = Theme[colors][textTertiary])
                        Button(stringResource(Res.string.app_try_again), onClick = { actions.loadLocalGraph(slug) }, variant = ButtonVariant.Secondary, size = ButtonSize.Small)
                    }
                    else -> Spinner()
                }
            }
        }
    }
}
