package dev.hermeskotlin.ui.knowledge

import dev.hermeskotlin.core.knowledge.GraphEdge
import dev.hermeskotlin.core.knowledge.GraphNode
import dev.hermeskotlin.core.knowledge.KnowledgeGraph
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
}
