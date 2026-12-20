package dev.hermeskotlin.ui.knowledge

import dev.hermeskotlin.core.knowledge.GraphEdge
import dev.hermeskotlin.core.knowledge.GraphNode
import dev.hermeskotlin.core.knowledge.KnowledgeGraph
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * A graph with every node placed: positions are in [-1, 1] on both axes. Built once by [GraphLayout.place] and then
 * only read, so drawing never sorts, copies or recomputes anything.
 */
class PlacedGraph internal constructor(
    val nodes: List<GraphNode>,
    val xs: FloatArray,
    val ys: FloatArray,
    /** Each edge once, as indexes into [nodes]; never a self-loop. */
    val edgeFrom: IntArray,
    val edgeTo: IntArray,
) {
    val size: Int get() = nodes.size
    val edgeCount: Int get() = edgeFrom.size

    /** Links of each node: its own count, or the gateway's when that is larger. */
    val degrees: IntArray = IntArray(nodes.size).also { d ->
        for (i in edgeFrom.indices) {
            d[edgeFrom[i]]++
            d[edgeTo[i]]++
        }
        for (i in nodes.indices) d[i] = max(d[i], nodes[i].degree)
    }
    val maxDegree: Int = degrees.maxOrNull() ?: 0

    private val bySlug: Map<String, Int> = HashMap<String, Int>(nodes.size * 2).also { m -> nodes.forEachIndexed { i, n -> m[n.slug] = i } }

    /** The nodes each node is linked to, either way. */
    val neighbours: Array<IntArray> = run {
        val count = IntArray(nodes.size)
        for (i in edgeFrom.indices) {
            count[edgeFrom[i]]++
            count[edgeTo[i]]++
        }
        val lists = Array(nodes.size) { IntArray(count[it]) }
        val fill = IntArray(nodes.size)
        for (i in edgeFrom.indices) {
            lists[edgeFrom[i]][fill[edgeFrom[i]]++] = edgeTo[i]
            lists[edgeTo[i]][fill[edgeTo[i]]++] = edgeFrom[i]
        }
        lists
    }

    fun indexOf(slug: String): Int = bySlug[slug] ?: -1

    companion object {
        val Empty = PlacedGraph(emptyList(), FloatArray(0), FloatArray(0), IntArray(0), IntArray(0))
    }
}

/**
 * A force-directed layout (Fruchterman–Reingold): nodes push each other apart, links pull their ends together and a
 * weak pull to the centre keeps unlinked nodes from drifting off. Pure and deterministic: the same graph and seed
 * always give the same positions, whatever order the gateway listed them in.
 *
 * It costs about `iterations × nodes²`, a few milliseconds a step for 300 notes, so call it off the main thread.
 */
object GraphLayout {
    const val DEFAULT_SEED = 7L

    /** Iterations for [n] nodes: fewer when the graph is big, so a large library still lays out in well under a second. */
    fun iterationsFor(n: Int): Int = when {
        n <= 1 -> 0
        n <= 400 -> 220
        n <= 1_000 -> 120
        else -> 60
    }

    /**
     * A number that says which graph this is, whatever the order of its nodes and edges: the same number means [place]
     * would give the same positions. Cheap: no layout.
     */
    fun signature(graph: KnowledgeGraph): Long {
        var h = 17L
        for (n in graph.nodes) h += mix(n.slug.hashCode().toLong())
        for (e in graph.edges) {
            if (e.source == e.target) continue
            val a = e.source.hashCode().toLong()
            val b = e.target.hashCode().toLong()
            h += mix(min(a, b) * 31 + max(a, b)) xor 0x5bd1e995L
        }
        return h
    }

    private fun mix(v: Long): Long {
        var z = v * -7046029254386353131L
        z = (z xor (z ushr 30)) * -4658895280553007687L
        return z xor (z ushr 27)
    }

    fun place(graph: KnowledgeGraph, seed: Long = DEFAULT_SEED, iterations: Int = iterationsFor(graph.nodes.size)): PlacedGraph {
        // One node per slug, in slug order, so the result doesn't depend on how the gateway ordered them.
        val nodes = graph.nodes.filter { it.slug.isNotEmpty() }.distinctBy { it.slug }.sortedBy { it.slug }
        val n = nodes.size
        val index = HashMap<String, Int>(n * 2)
        nodes.forEachIndexed { i, node -> index[node.slug] = i }

        // Edges between known nodes, once each, no self-loops.
        val seen = HashSet<Long>()
        val from = ArrayList<Int>()
        val to = ArrayList<Int>()
        for (e: GraphEdge in graph.edges) {
            val a = index[e.source] ?: continue
            val b = index[e.target] ?: continue
            if (a == b) continue
            val lo = min(a, b)
            val hi = max(a, b)
            if (seen.add(lo.toLong() * n + hi)) {
                from += lo
                to += hi
            }
        }
        // In a fixed order, so the sums of forces (and the floats in them) come out the same for any input order.
        val order = from.indices.sortedWith(compareBy({ from[it] }, { to[it] }))
        val edgeFrom = IntArray(order.size) { from[order[it]] }
        val edgeTo = IntArray(order.size) { to[order[it]] }

        val x = DoubleArray(n)
        val y = DoubleArray(n)
        for (i in 0 until n) {
            val rng = Rng(seed xor nodes[i].slug.hashCode().toLong() * -7046029254386353131L)
            x[i] = rng.next() * 2 - 1
            y[i] = rng.next() * 2 - 1
        }
        if (n > 1) simulate(x, y, edgeFrom, edgeTo, iterations)
        normalize(x, y)
        return PlacedGraph(nodes, FloatArray(n) { x[it].toFloat() }, FloatArray(n) { y[it].toFloat() }, edgeFrom, edgeTo)
    }

    private fun simulate(x: DoubleArray, y: DoubleArray, from: IntArray, to: IntArray, iterations: Int) {
        val n = x.size
        val side = 2.0
        val k = 0.8 * sqrt(side * side / n)
        val k2 = k * k
        val gravity = 2.5
        val dx = DoubleArray(n)
        val dy = DoubleArray(n)
        var temperature = side * 0.1
        val cooling = if (iterations > 0) temperature / (iterations + 1) else 0.0
        repeat(iterations) {
            dx.fill(0.0)
            dy.fill(0.0)
            for (i in 0 until n) {
                for (j in i + 1 until n) {
                    var ddx = x[i] - x[j]
                    var ddy = y[i] - y[j]
                    var d2 = ddx * ddx + ddy * ddy
                    if (d2 < 1e-9) {
                        // On top of each other: a fixed nudge, so no random draw is needed.
                        ddx = 1e-3 * ((i + j) % 3 - 1 + 0.5)
                        ddy = 1e-3 * ((i * j) % 3 - 1 + 0.5)
                        d2 = ddx * ddx + ddy * ddy
                    }
                    val f = k2 / d2 // force / distance
                    dx[i] += ddx * f
                    dy[i] += ddy * f
                    dx[j] -= ddx * f
                    dy[j] -= ddy * f
                }
            }
            for (e in from.indices) {
                val a = from[e]
                val b = to[e]
                val ddx = x[a] - x[b]
                val ddy = y[a] - y[b]
                val d = sqrt(ddx * ddx + ddy * ddy)
                val f = d / k // force / distance, for an attraction of d²/k
                dx[a] -= ddx * f
                dy[a] -= ddy * f
                dx[b] += ddx * f
                dy[b] += ddy * f
            }
            for (i in 0 until n) {
                dx[i] -= x[i] * gravity * k
                dy[i] -= y[i] * gravity * k
                val len = sqrt(dx[i] * dx[i] + dy[i] * dy[i])
                if (len > 1e-12) {
                    val step = min(len, temperature) / len
                    x[i] = (x[i] + dx[i] * step).coerceIn(-side, side)
                    y[i] = (y[i] + dy[i] * step).coerceIn(-side, side)
                }
            }
            temperature -= cooling
        }
    }

    /** Centres the cloud on the origin and scales it, evenly on both axes, to fit [-1, 1]. */
    private fun normalize(x: DoubleArray, y: DoubleArray) {
        val n = x.size
        if (n == 0) return
        var minX = x[0]; var maxX = x[0]; var minY = y[0]; var maxY = y[0]
        for (i in 1 until n) {
            minX = min(minX, x[i]); maxX = max(maxX, x[i])
            minY = min(minY, y[i]); maxY = max(maxY, y[i])
        }
        val cx = (minX + maxX) / 2
        val cy = (minY + maxY) / 2
        val half = max(maxX - minX, maxY - minY) / 2
        val scale = if (half < 1e-9) 0.0 else 1.0 / half
        for (i in 0 until n) {
            x[i] = ((x[i] - cx) * scale).coerceIn(-1.0, 1.0)
            y[i] = ((y[i] - cy) * scale).coerceIn(-1.0, 1.0)
        }
    }

    /** SplitMix64: small, seeded and the same on every platform. */
    private class Rng(seed: Long) {
        private var s = seed
        /** A value in [0, 1). */
        fun next(): Double {
            s += -7046029254386353131L
            var z = s
            z = (z xor (z ushr 30)) * -4658895280553007687L
            z = (z xor (z ushr 27)) * -7723592293110705685L
            z = z xor (z ushr 31)
            return (z ushr 11).toDouble() / (1L shl 53).toDouble()
        }
    }
}
