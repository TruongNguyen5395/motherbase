package dev.hermeskotlin.ui.knowledge

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.CircleAlert
import com.composables.icons.lucide.ExternalLink
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Maximize
import com.composables.icons.lucide.Network
import com.composables.icons.lucide.Search
import com.composables.icons.lucide.X
import com.composeunstyled.Text
import com.composeunstyled.UnstyledIcon
import com.composeunstyled.theme.Theme
import dev.hermeskotlin.core.knowledge.GraphNode
import dev.hermeskotlin.core.knowledge.NoteType
import dev.hermeskotlin.designsystem.LocalDesktopLayout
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
import dev.hermeskotlin.designsystem.components.TextField
import dev.hermeskotlin.designsystem.components.handCursor
import dev.hermeskotlin.designsystem.danger
import dev.hermeskotlin.designsystem.strokeStrong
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

/** Zoom from which every node is eligible for a non-overlapping label. */
private const val LABEL_ALL_ZOOM = 2.6f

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

/**
 * Resolves a note `type` key (any of the 7 built-in [NoteType]s or custom gateway types) to a deterministic theme-aware colour.
 */
@Composable
internal fun rememberTypeColorResolver(): (String) -> Color {
    val accent = Theme[colors][accent]
    val success = Theme[colors][success]
    val warning = Theme[colors][warning]
    val danger = Theme[colors][danger]
    val neutral = Theme[colors][textTertiary]
    return remember(accent, success, warning, danger, neutral) {
        val builtIn = mapOf(
            NoteType.Concept.key to accent,
            NoteType.SourceSummary.key to success,
            NoteType.Entity.key to warning,
            NoteType.Experience.key to danger,
            NoteType.Comparison.key to rotateHue(accent, 140f),
            NoteType.Analysis.key to rotateHue(accent, 220f),
            NoteType.Note.key to neutral,
        )
        val customCache = HashMap<String, Color>()
        val resolver: (String) -> Color = { rawType ->
            val key = rawType.ifBlank { NoteType.Note.key }
            builtIn[key] ?: customCache.getOrPut(key) {
                val degrees = ((key.lowercase().hashCode() and 0x7fffffff) % 11) * 31f + 28f
                rotateHue(accent, degrees)
            }
        }
        resolver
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

/** Everything about one placed graph that drawing needs, made once: edge paths, degree order, and LOD thresholds. */
private class GraphDrawData(val graph: PlacedGraph) {
    val edges = Path().apply {
        for (i in 0 until graph.edgeCount) {
            moveTo(graph.xs[graph.edgeFrom[i]], graph.ys[graph.edgeFrom[i]])
            lineTo(graph.xs[graph.edgeTo[i]], graph.ys[graph.edgeTo[i]])
        }
    }

    val priorityOrder: IntArray = (0 until graph.size)
        .sortedWith(compareByDescending<Int> { graph.degrees[it] }.thenBy { graph.nodes[it].slug })
        .toIntArray()

    val top8Degree: Int
    val top22Degree: Int
    val hubDegree: Int

    init {
        if (graph.size == 0) {
            top8Degree = 0
            top22Degree = 0
            hubDegree = Int.MAX_VALUE
        } else {
            val idx8 = (graph.size * 0.08f).toInt().coerceIn(0, graph.size - 1)
            val idx22 = (graph.size * 0.22f).toInt().coerceIn(0, graph.size - 1)
            top8Degree = max(2, graph.degrees[priorityOrder[idx8]])
            top22Degree = max(1, graph.degrees[priorityOrder[idx22]])
            hubDegree = max(4, top8Degree)
        }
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
 * pinch (a touch screen) or the wheel (a mouse or trackpad) to zoom. On desktop, hover previews connections and a
 * click opens the note; on touch screens, first tap focuses a node and its 1-hop links and a second tap opens it.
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
    highlightQuery: String = "",
    hideOrphans: Boolean = false,
    focusedIndex: Int = -1,
    onFocusIndexChange: ((Int) -> Unit)? = null,
) {
    val data = remember(graph) { GraphDrawData(graph) }
    val resolveColor = rememberTypeColorResolver()
    val edgeColor = Theme[colors][textTertiary]
    val lit = Theme[colors][accent]
    val ink = Theme[colors][text]
    val surfaceBg = Theme[colors][surface]
    val labelBg = surfaceBg.copy(alpha = 0.82f)
    val surfaceHalo = surfaceBg.copy(alpha = 0.85f)
    val labelStyle = Theme[typography][caption]
    val normalLabelStyle = remember(labelStyle, ink) { labelStyle.copy(color = ink) }
    val dimLabelStyle = remember(labelStyle, edgeColor) { labelStyle.copy(color = edgeColor) }
    val measurer = rememberTextMeasurer(cacheSize = 512)
    val desktop = LocalDesktopLayout.current

    var size by remember { mutableStateOf(IntSize.Zero) }
    var hovered by remember(graph) { mutableIntStateOf(-1) }
    var internalFocused by remember(graph) { mutableIntStateOf(-1) }
    val effectiveFocused = if (onFocusIndexChange != null) focusedIndex else internalFocused
    fun setFocused(idx: Int) {
        if (onFocusIndexChange != null) onFocusIndexChange(idx) else internalFocused = idx
    }

    LaunchedEffect(graph, hideOrphans, effectiveFocused) {
        if (effectiveFocused !in 0 until graph.size || (hideOrphans && graph.neighbours[effectiveFocused].isEmpty())) {
            if (effectiveFocused != -1) setFocused(-1)
        }
    }

    val centerIndex = remember(graph, centerSlug) { centerSlug?.let { graph.indexOf(it) } ?: -1 }
    val activeNode = when {
        hovered >= 0 -> hovered
        effectiveFocused in 0 until graph.size -> effectiveFocused
        else -> -1
    }
    val activeEdges = remember(data, activeNode) { if (activeNode >= 0) data.edgesOf(activeNode) else null }
    val activeSet = remember(graph, activeNode) {
        if (activeNode < 0) null
        else HashSet<Int>(graph.neighbours[activeNode].size + 1).also { s ->
            s += activeNode
            for (n in graph.neighbours[activeNode]) s += n
        }
    }
    val activeNeighborsSorted = remember(graph, activeNode) {
        if (activeNode < 0) IntArray(0)
        else graph.neighbours[activeNode]
            .sortedWith(compareByDescending<Int> { graph.degrees[it] }.thenBy { graph.nodes[it].slug })
            .toIntArray()
    }

    val trimmedQuery = remember(highlightQuery) { highlightQuery.trim() }
    val matchedSet = remember(graph, trimmedQuery) {
        if (trimmedQuery.isEmpty()) null
        else HashSet<Int>().apply {
            for (i in 0 until graph.size) {
                val n = graph.nodes[i]
                if (n.title.contains(trimmedQuery, ignoreCase = true) ||
                    n.slug.contains(trimmedQuery, ignoreCase = true) ||
                    n.tags.any { it.contains(trimmedQuery, ignoreCase = true) }
                ) {
                    add(i)
                }
            }
        }
    }
    val matchedPriorityOrder = remember(data, matchedSet) {
        if (matchedSet == null) IntArray(0) else data.priorityOrder.filter { it in matchedSet }.toIntArray()
    }

    val placedBoxes = remember { ArrayList<Rect>(64) }

    val currentDesktop by rememberUpdatedState(desktop)
    val currentFocused by rememberUpdatedState(effectiveFocused)
    val currentOnOpen by rememberUpdatedState(onOpen)
    val currentOnFocusChange by rememberUpdatedState(onFocusIndexChange)
    val currentHideOrphans by rememberUpdatedState(hideOrphans)

    // The pixel of a node: centre of the window, plus the move, plus its place scaled.
    fun baseScale(): Float = min(size.width, size.height) / 2f * 0.86f
    fun scale(): Float = baseScale() * viewport.zoom
    fun screenX(i: Int, s: Float) = size.width / 2f + viewport.pan.x + graph.xs[i] * s
    fun screenY(i: Int, s: Float) = size.height / 2f + viewport.pan.y + graph.ys[i] * s

    fun radiusPx(i: Int, density: Float): Float {
        val share = if (graph.maxDegree == 0) 0f else sqrt(graph.degrees[i].toFloat() / graph.maxDegree)
        return (2.3f + 5.2f * share) * density * viewport.zoom.pow(0.28f)
    }

    fun nodeAt(at: Offset, density: Float, slop: Float, skipOrphans: Boolean): Int {
        val s = scale()
        var best = -1
        var bestD = Float.MAX_VALUE
        for (i in 0 until graph.size) {
            if (skipOrphans && graph.neighbours[i].isEmpty()) continue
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
                            PointerEventType.Move -> if (!change.pressed) {
                                hovered = nodeAt(change.position, density, 4f * density, currentHideOrphans)
                            }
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
                    val hit = nodeAt(at, density, 12f * density, currentHideOrphans)
                    if (currentDesktop) {
                        if (hit >= 0) currentOnOpen(graph.nodes[hit].slug)
                    } else {
                        val next = when {
                            hit < 0 -> -1
                            hit == currentFocused -> {
                                currentOnOpen(graph.nodes[hit].slug)
                                return@detectTapGestures
                            }
                            else -> hit
                        }
                        val cb = currentOnFocusChange
                        if (cb != null) cb(next) else internalFocused = next
                    }
                }
            },
    ) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        val s = scale()
        if (s <= 0f) return@Canvas
        val cx = size.width / 2f + viewport.pan.x
        val cy = size.height / 2f + viewport.pan.y
        val dim = activeSet != null || matchedSet != null

        // All links in one path, made once; the stroke is thinned by the zoom so it stays a hairline.
        withTransform({
            translate(cx, cy)
            scale(s, s, Offset.Zero)
        }) {
            drawPath(
                data.edges,
                edgeColor.copy(alpha = if (dim) 0.08f else 0.24f),
                style = Stroke(width = 1f / s * density),
            )
            activeEdges?.let {
                drawPath(it, lit.copy(alpha = 0.85f), style = Stroke(width = 1.6f / s * density))
            }
        }

        val margin = 24f * density
        for (i in 0 until graph.size) {
            if (hideOrphans && graph.neighbours[i].isEmpty()) continue
            val x = screenX(i, s)
            val y = screenY(i, s)
            if (x < -margin || y < -margin || x > size.width + margin || y > size.height + margin) continue
            val r = radiusPx(i, density)
            val on = when {
                activeSet != null -> i in activeSet
                matchedSet != null -> i in matchedSet
                else -> true
            }
            val isMatch = matchedSet != null && i in matchedSet
            val colour = resolveColor(graph.nodes[i].type)
            if (on && graph.degrees[i] >= data.hubDegree) {
                drawCircle(surfaceHalo, r + 1.4f * density, Offset(x, y))
            }
            drawCircle(colour.copy(alpha = if (on) 1f else 0.18f), r, Offset(x, y))
            if (isMatch && i != activeNode) {
                drawCircle(lit.copy(alpha = 0.72f), r + 2.2f * density, Offset(x, y), style = Stroke(width = 1.4f * density))
            }
            if (i == centerIndex) {
                drawCircle(ink, r + 2.8f * density, Offset(x, y), style = Stroke(width = 1.5f * density))
            }
            if (i == activeNode) {
                drawCircle(lit, r + 3.2f * density, Offset(x, y), style = Stroke(width = 1.8f * density))
            }
        }

        // Screen-space AABB collision-free label LOD: active node, center note, then neighbors / matches / hubs.
        placedBoxes.clear()
        val labelMargin = 48f * density
        val maxLabelWidthPx = (156f * density).toInt().coerceAtLeast(1)
        val zoom = viewport.zoom

        fun tryDrawLabel(i: Int, force: Boolean) {
            if (i !in 0 until graph.size) return
            if (hideOrphans && graph.neighbours[i].isEmpty()) return
            if (!force && zoom < LABEL_ALL_ZOOM && placedBoxes.size >= 55) return
            val x = screenX(i, s)
            val y = screenY(i, s)
            if (x < -labelMargin || y < -labelMargin || x > size.width + labelMargin || y > size.height + labelMargin) return
            val title = graph.nodes[i].title.ifBlank { graph.nodes[i].slug }
            val laid = measurer.measure(
                title,
                if (force || activeSet == null || i in activeSet) normalLabelStyle else dimLabelStyle,
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
                constraints = Constraints(maxWidth = maxLabelWidthPx),
            )
            val r = radiusPx(i, density)
            val at = Offset(x - laid.size.width / 2f, y + r + 3f * density)
            val rect = Rect(
                at.x - 5f * density,
                at.y - 2f * density,
                at.x + laid.size.width + 5f * density,
                at.y + laid.size.height + 2f * density,
            )
            if (!force) {
                for (b in 0 until placedBoxes.size) {
                    if (placedBoxes[b].overlaps(rect)) return
                }
            }
            placedBoxes.add(rect)
            drawRoundRect(
                color = labelBg,
                topLeft = Offset(at.x - 4f * density, at.y - 1f * density),
                size = Size(laid.size.width + 8f * density, laid.size.height + 2f * density),
                cornerRadius = CornerRadius(4f * density),
            )
            drawText(laid, topLeft = at)
        }

        if (activeNode >= 0) tryDrawLabel(activeNode, force = true)
        if (centerIndex >= 0 && centerIndex != activeNode) tryDrawLabel(centerIndex, force = true)

        if (activeSet != null) {
            for (n in activeNeighborsSorted) {
                if (n != activeNode && n != centerIndex) tryDrawLabel(n, force = false)
            }
        } else if (matchedSet != null) {
            for (n in matchedPriorityOrder) {
                if (n != activeNode && n != centerIndex) tryDrawLabel(n, force = false)
            }
        } else {
            val degreeFloor = when {
                zoom < 0.85f -> data.top8Degree
                zoom < 1.6f -> data.top22Degree
                zoom < LABEL_ALL_ZOOM -> if (graph.size <= 35) 0 else 1
                else -> 0
            }
            for (idx in data.priorityOrder.indices) {
                val i = data.priorityOrder[idx]
                if (i == activeNode || i == centerIndex) continue
                if (graph.degrees[i] < degreeFloor) break
                tryDrawLabel(i, force = false)
            }
        }
    }
}

/** Floating focus bar shown on touch devices when a node is selected, letting the user inspect links before opening. */
@Composable
private fun FocusedNodeCard(
    node: GraphNode,
    degree: Int,
    color: Color,
    onOpen: (() -> Unit)?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier
            .widthIn(max = 420.dp)
            .clip(shape)
            .background(Theme[colors][surface].copy(alpha = 0.96f), shape)
            .border(1.dp, Theme[colors][strokeStrong], shape)
            .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Text(
            node.title.ifBlank { node.slug },
            style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.SemiBold),
            color = Theme[colors][text],
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            UnstyledIcon(Lucide.Network, contentDescription = null, tint = Theme[colors][textTertiary], modifier = Modifier.size(13.dp))
            Text(degree.toString(), style = Theme[typography][caption], color = Theme[colors][textTertiary], maxLines = 1)
        }
        if (onOpen != null) {
            Button(
                stringResource(Res.string.knowledge_graph_open_note),
                onClick = onOpen,
                size = ButtonSize.Small,
                trailingIcon = Lucide.ExternalLink,
            )
        }
        Box(
            Modifier
                .size(28.dp)
                .clip(CircleShape)
                .handCursor()
                .clickable(role = Role.Button, onClickLabel = stringResource(Res.string.chat_close), onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            UnstyledIcon(Lucide.X, contentDescription = stringResource(Res.string.chat_close), tint = Theme[colors][textTertiary], modifier = Modifier.size(15.dp))
        }
    }
}

/** Who is who: a dot and the name of each kind of note in the graph. */
@Composable
private fun Legend(graph: PlacedGraph, resolveColor: (String) -> Color, modifier: Modifier = Modifier) {
    val builtInByKey = remember { NoteType.entries.associateBy { it.key } }
    val present = remember(graph) {
        val distinct = graph.nodes.map { it.type.ifBlank { NoteType.Note.key } }.distinct()
        val builtIns = distinct.mapNotNull { builtInByKey[it] }.sortedBy { it.ordinal }.map { it.key }
        val custom = distinct.filter { it !in builtInByKey }.sorted()
        builtIns + custom
    }
    Row(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Theme[colors][surface].copy(alpha = 0.88f))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (key in present) {
            val label = if (key in builtInByKey) {
                typeLabel(key)
            } else {
                key.replace('-', ' ').replace('_', ' ').replaceFirstChar { it.uppercase() }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).background(resolveColor(key), CircleShape))
                Text(label, style = Theme[typography][caption], color = Theme[colors][textSecondary], maxLines = 1)
            }
        }
    }
}

/** The graph of every note on the Knowledge page: search & filters, the graph, touch focus card, its legend. */
@Composable
internal fun GraphPane(state: KnowledgeUiState, actions: KnowledgeActions, modifier: Modifier = Modifier) {
    val graph = state.graph
    val placed = graph.placed
    val desktop = LocalDesktopLayout.current
    val resolveColor = rememberTypeColorResolver()

    val searchState = rememberTextFieldState()
    var searchQuery by remember { mutableStateOf("") }
    LaunchedEffect(searchState) { snapshotFlow { searchState.text.toString() }.collect { searchQuery = it } }

    val hasOrphans = remember(placed) {
        placed != null && placed.edgeCount > 0 && placed.nodes.indices.any { placed.neighbours[it].isEmpty() }
    }
    var hideOrphans by rememberSaveable { mutableStateOf(false) }

    Column(modifier.fillMaxSize()) {
        if (placed != null && placed.size > 0) {
            TextField(
                searchState,
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                placeholder = stringResource(Res.string.knowledge_search_hint),
                leadingIcon = Lucide.Search,
                clearable = true,
            )
        }
        val tags = remember(state.tags, graph.tag) { shownTags(state.tags, graph.tag) }
        if (tags.isNotEmpty() || hasOrphans) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (hasOrphans) {
                    Chip(
                        stringResource(Res.string.knowledge_graph_hide_orphans),
                        selected = hideOrphans,
                        onClick = { hideOrphans = !hideOrphans },
                    )
                }
                if (tags.isNotEmpty()) {
                    Chip(stringResource(Res.string.knowledge_filter_all_tags), selected = graph.tag == null, onClick = { actions.graphTag(null) })
                    for (tag in tags) {
                        Chip("#${tag.name}", selected = graph.tag == tag.name, onClick = { actions.graphTag(if (graph.tag == tag.name) null else tag.name) }, count = tag.count.takeIf { it > 0 })
                    }
                }
            }
        }
        Box(Modifier.fillMaxSize()) {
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
                    var focusedIndex by remember(placed) { mutableIntStateOf(-1) }
                    GraphCanvas(
                        placed,
                        viewport,
                        onOpen = { actions.openNote(it, null) },
                        Modifier.fillMaxSize(),
                        centerSlug = state.open?.slug,
                        description = stringResource(Res.string.knowledge_graph_description, placed.size, placed.edgeCount),
                        highlightQuery = searchQuery,
                        hideOrphans = hideOrphans && hasOrphans,
                        focusedIndex = focusedIndex,
                        onFocusIndexChange = { focusedIndex = it },
                    )
                    Column(
                        Modifier.align(Alignment.BottomStart).padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (!desktop && focusedIndex in 0 until placed.size) {
                            val focusedNode = placed.nodes[focusedIndex]
                            FocusedNodeCard(
                                node = focusedNode,
                                degree = placed.degrees[focusedIndex],
                                color = resolveColor(focusedNode.type),
                                onOpen = { actions.openNote(focusedNode.slug, null) },
                                onDismiss = { focusedIndex = -1 },
                            )
                        }
                        Legend(placed, resolveColor)
                    }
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
    val desktop = LocalDesktopLayout.current
    val resolveColor = rememberTypeColorResolver()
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
                        var focusedIndex by remember(placed) { mutableIntStateOf(-1) }
                        GraphCanvas(
                            placed, viewport,
                            onOpen = { if (it != slug) actions.openNote(it, null) },
                            Modifier.fillMaxSize(),
                            centerSlug = slug,
                            description = stringResource(Res.string.knowledge_graph_description, placed.size, placed.edgeCount),
                            focusedIndex = focusedIndex,
                            onFocusIndexChange = { focusedIndex = it },
                        )
                        if (!desktop && focusedIndex in 0 until placed.size) {
                            val focusedNode = placed.nodes[focusedIndex]
                            FocusedNodeCard(
                                node = focusedNode,
                                degree = placed.degrees[focusedIndex],
                                color = resolveColor(focusedNode.type),
                                onOpen = if (focusedNode.slug != slug) ({ actions.openNote(focusedNode.slug, null) }) else null,
                                onDismiss = { focusedIndex = -1 },
                                modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp),
                            )
                        }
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
