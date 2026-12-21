package dev.hermeskotlin.ui.knowledge

import dev.hermeskotlin.core.knowledge.GraphEdge
import dev.hermeskotlin.core.knowledge.GraphNode
import dev.hermeskotlin.core.knowledge.KnowledgeGraph
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class GraphLayoutTest {

    private fun node(slug: String, degree: Int = 0) = GraphNode(slug, slug.uppercase(), "note", emptyList(), degree)

    /** A made-up library: [n] notes in clusters of five, a few links between the clusters, some left on their own. */
    private fun library(n: Int, isolated: Int = 5): KnowledgeGraph {
        val nodes = (0 until n).map { node("note-$it") }
        val edges = buildList {
            for (i in 0 until n - isolated) {
                if (i % 5 != 0) add(GraphEdge("note-${i - i % 5}", "note-$i"))
                if (i % 11 == 0 && i + 7 < n - isolated) add(GraphEdge("note-$i", "note-${i + 7}"))
            }
        }
        return KnowledgeGraph(nodes, edges)
    }

    private fun PlacedGraph.assertSane() {
        for (i in 0 until size) {
            assertTrue(!xs[i].isNaN() && !ys[i].isNaN() && !xs[i].isInfinite() && !ys[i].isInfinite(), "node $i is at ${xs[i]}, ${ys[i]}")
            assertTrue(xs[i] in -1f..1f && ys[i] in -1f..1f, "node $i out of bounds: ${xs[i]}, ${ys[i]}")
        }
    }

    @Test
    fun theSameGraphAndSeedGiveTheSamePositions() {
        val g = library(120)
        val a = GraphLayout.place(g, seed = 3)
        val b = GraphLayout.place(g, seed = 3)
        assertContentEquals(a.xs, b.xs)
        assertContentEquals(a.ys, b.ys)
    }

    @Test
    fun theOrderTheGatewayListsThingsInDoesNotMatter() {
        val g = library(60)
        val shuffled = KnowledgeGraph(g.nodes.reversed(), g.edges.reversed())
        val a = GraphLayout.place(g)
        val b = GraphLayout.place(shuffled)
        assertEquals(a.nodes.map { it.slug }, b.nodes.map { it.slug })
        assertContentEquals(a.xs, b.xs)
        assertEquals(GraphLayout.signature(g), GraphLayout.signature(shuffled))
    }

    @Test
    fun aDifferentSeedGivesADifferentLayout() {
        val g = library(60)
        assertNotEquals(GraphLayout.place(g, seed = 1).xs.toList(), GraphLayout.place(g, seed = 2).xs.toList())
    }

    @Test
    fun aBigLibraryStaysInBoundsWithoutNaN() {
        val g = library(320, isolated = 25)
        val placed = GraphLayout.place(g)
        assertEquals(320, placed.size)
        placed.assertSane()
    }

    @Test
    fun noteWithNoLinksStayInsideTheBounds() {
        val g = KnowledgeGraph((0 until 40).map { node("lonely-$it") } + node("hub") + node("spoke"), listOf(GraphEdge("hub", "spoke")))
        val placed = GraphLayout.place(g)
        assertEquals(42, placed.size)
        placed.assertSane()
        // They are spread out, not piled on one spot.
        assertTrue(placed.xs.toSet().size > 30)
    }

    @Test
    fun anEmptyGraphIsEmpty() {
        val placed = GraphLayout.place(KnowledgeGraph())
        assertEquals(0, placed.size)
        assertEquals(0, placed.edgeCount)
        assertEquals(0, placed.maxDegree)
    }

    @Test
    fun aSingleNodeSitsInTheMiddle() {
        val placed = GraphLayout.place(KnowledgeGraph(listOf(node("only"))))
        assertEquals(1, placed.size)
        assertEquals(0f, placed.xs[0])
        assertEquals(0f, placed.ys[0])
        placed.assertSane()
    }

    @Test
    fun twoLinkedNodesAreNotOnTopOfEachOther() {
        val placed = GraphLayout.place(KnowledgeGraph(listOf(node("a"), node("b")), listOf(GraphEdge("a", "b"))))
        placed.assertSane()
        assertTrue(placed.xs[0] != placed.xs[1] || placed.ys[0] != placed.ys[1])
    }

    @Test
    fun selfLoopsDuplicatesAndLinksToUnknownNotesAreIgnored() {
        val g = KnowledgeGraph(
            listOf(node("a"), node("b"), node("b"), node("c")),
            listOf(
                GraphEdge("a", "a"), GraphEdge("a", "b"), GraphEdge("b", "a"), GraphEdge("a", "b"),
                GraphEdge("c", "ghost"), GraphEdge("ghost", "c"),
            ),
        )
        val placed = GraphLayout.place(g)
        assertEquals(3, placed.size, "the repeated note counts once")
        assertEquals(1, placed.edgeCount)
        assertEquals(listOf(1, 1, 0), placed.degrees.toList())
        placed.assertSane()
    }

    @Test
    fun neighboursListBothEndsOfEachLink() {
        val placed = GraphLayout.place(KnowledgeGraph(listOf(node("a"), node("b"), node("c")), listOf(GraphEdge("a", "b"), GraphEdge("c", "b"))))
        val b = placed.indexOf("b")
        assertEquals(setOf("a", "c"), placed.neighbours[b].map { placed.nodes[it].slug }.toSet())
        assertEquals(-1, placed.indexOf("nope"))
    }

    @Test
    fun theGatewaysDegreeCountsWhenItIsLargerThanTheLinksShown() {
        val placed = GraphLayout.place(KnowledgeGraph(listOf(node("a", degree = 9), node("b")), listOf(GraphEdge("a", "b"))))
        assertEquals(9, placed.maxDegree)
        assertEquals(1, placed.degrees[placed.indexOf("b")])
    }

    @Test
    fun hueRotationKeepsAColourVisible() {
        val c = rotateHue(androidx.compose.ui.graphics.Color(0xFF808080), 140f)
        assertTrue(c.red != c.green || c.green != c.blue, "a grey stays a grey")
    }

    @Test
    fun hubDegreeWeightGivesHubsCleanNeighborClearance() {
        val nodes = buildList {
            add(node("hub"))
            for (i in 0 until 16) add(node("leaf-$i"))
            for (i in 0 until 4) add(node("clique-$i"))
            for (i in 0 until 36) add(node("web-$i"))
        }
        val edges = buildList {
            for (i in 0 until 16) add(GraphEdge("hub", "leaf-$i"))
            for (i in 0 until 4) {
                for (j in i + 1 until 4) add(GraphEdge("clique-$i", "clique-$j"))
            }
            for (i in 0 until 36) {
                add(GraphEdge("web-$i", "web-${(i + 1) % 36}"))
                if (i % 3 == 0) add(GraphEdge("web-$i", "web-${(i + 7) % 36}"))
            }
            add(GraphEdge("hub", "web-0"))
            add(GraphEdge("clique-0", "web-18"))
        }
        val placed = GraphLayout.place(KnowledgeGraph(nodes, edges))
        placed.assertSane()

        val hubIdx = placed.indexOf("hub")
        val hubAvgDist = (0 until 16).map { i ->
            val li = placed.indexOf("leaf-$i")
            val dx = placed.xs[hubIdx] - placed.xs[li]
            val dy = placed.ys[hubIdx] - placed.ys[li]
            sqrt(dx * dx + dy * dy)
        }.average()

        var cliqueSum = 0.0
        var cliqueCount = 0
        for (i in 0 until 4) {
            for (j in i + 1 until 4) {
                val a = placed.indexOf("clique-$i")
                val b = placed.indexOf("clique-$j")
                val dx = placed.xs[a] - placed.xs[b]
                val dy = placed.ys[a] - placed.ys[b]
                cliqueSum += sqrt((dx * dx + dy * dy).toDouble())
                cliqueCount++
            }
        }
        val cliqueAvgDist = cliqueSum / cliqueCount

        assertTrue(hubAvgDist > 0.15, "hub leaves should have clean spacing, got $hubAvgDist")
        assertTrue(hubAvgDist > cliqueAvgDist, "hub neighbor clearance ($hubAvgDist) should exceed dense clique edge length ($cliqueAvgDist)")
    }

    @Test
    fun orphansFormOuterPeripheryWithoutCrushingConnectedCore() {
        val nodes = (0 until 24).map { node("core-$it") } + (0 until 24).map { node("orphan-$it") }
        val edges = buildList {
            for (i in 0 until 24) {
                add(GraphEdge("core-$i", "core-${(i + 1) % 24}"))
                add(GraphEdge("core-$i", "core-${(i + 4) % 24}"))
            }
        }
        val placed = GraphLayout.place(KnowledgeGraph(nodes, edges))
        placed.assertSane()

        val avgCoreR = (0 until 24).map { i ->
            val idx = placed.indexOf("core-$i")
            sqrt((placed.xs[idx] * placed.xs[idx] + placed.ys[idx] * placed.ys[idx]).toDouble())
        }.average()
        val avgOrphanR = (0 until 24).map { i ->
            val idx = placed.indexOf("orphan-$i")
            sqrt((placed.xs[idx] * placed.xs[idx] + placed.ys[idx] * placed.ys[idx]).toDouble())
        }.average()

        assertTrue(avgCoreR > 0.15, "connected core should stay spread out, got $avgCoreR")
        assertTrue(avgOrphanR > avgCoreR, "orphans ($avgOrphanR) should sit outside connected core ($avgCoreR)")
    }

    @Test
    fun outlierResistantNormalizationPreventsSquashingMainCluster() {
        val nodes = (0 until 50).map { node("core-$it") } + listOf(node("out-a"), node("out-b"))
        val edges = buildList {
            for (i in 0 until 50) {
                add(GraphEdge("core-$i", "core-${(i + 1) % 50}"))
                add(GraphEdge("core-$i", "core-${(i + 3) % 50}"))
                add(GraphEdge("core-$i", "core-${(i + 7) % 50}"))
            }
            add(GraphEdge("out-a", "out-b"))
        }
        val placed = GraphLayout.place(KnowledgeGraph(nodes, edges))
        placed.assertSane()

        val coreExtents = (0 until 50).map { i ->
            val idx = placed.indexOf("core-$i")
            max(abs(placed.xs[idx]), abs(placed.ys[idx]))
        }.sorted()

        assertTrue(coreExtents[45] >= 0.50f, "90th-percentile core extent should not be crushed by outliers, got ${coreExtents[45]}")
    }

    @Test
    fun compactGraphLabelTrimsSubtitlesAndBudgetScalesWithZoom() {
        assertEquals("System Architecture", compactGraphLabel("System Architecture (Overview) — Integration Patterns"))
        assertEquals("First Principles", compactGraphLabel("First Principles — Mental Model"))
        assertEquals("Ada Lovelace", compactGraphLabel("Ada Lovelace"))
        assertEquals("Domain-Driven Design", compactGraphLabel("Domain-Driven Design (DDD)"))
        // Short leading prefix is preserved rather than collapsing to 2 characters.
        assertEquals("AI — Agents Overview", compactGraphLabel("AI — Agents Overview"))

        assertEquals(6, restingLabelBudget(0.8f, 100))
        assertEquals(10, restingLabelBudget(1.1f, 100))
        assertEquals(20, restingLabelBudget(1.6f, 100))
        assertEquals(32, restingLabelBudget(2.2f, 100))
        assertEquals(80, restingLabelBudget(3.0f, 100))
        assertEquals(4, restingLabelBudget(1.6f, 4))
    }
}
