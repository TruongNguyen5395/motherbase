package dev.hermeskotlin.ui.preview

import dev.hermeskotlin.core.knowledge.GraphEdge
import dev.hermeskotlin.core.knowledge.GraphNode
import dev.hermeskotlin.core.knowledge.KnowledgeGraph
import dev.hermeskotlin.core.knowledge.Note
import dev.hermeskotlin.core.knowledge.NoteDetail
import dev.hermeskotlin.core.knowledge.NoteLink
import dev.hermeskotlin.core.knowledge.NoteSource
import dev.hermeskotlin.core.knowledge.NoteSummary
import dev.hermeskotlin.core.knowledge.Tag
import dev.hermeskotlin.ui.knowledge.GraphLayout
import dev.hermeskotlin.ui.knowledge.GraphState
import dev.hermeskotlin.ui.knowledge.KnowledgeUiState
import dev.hermeskotlin.ui.knowledge.LocalGraphState
import dev.hermeskotlin.ui.knowledge.NoteDraft
import dev.hermeskotlin.ui.knowledge.OpenNote

/** Made-up notes for the Knowledge page's previews: nothing here comes from a real library. */
internal object KnowledgeSamples {

    private fun summary(slug: String, title: String, type: String, tags: List<String>, text: String, day: Int) =
        NoteSummary(slug, title, type, "active", tags, text, "2026-11-0${day}T08:00:00Z", "2026-11-1${day}T09:30:00Z")

    val notes = listOf(
        summary("spaced-repetition", "Spaced repetition", "concept", listOf("learning", "memory"), "Reviewing a fact just before it fades makes it last far longer than cramming.", 3),
        summary("evening-walks", "Evening walks", "experience", listOf("habits", "health"), "Two weeks of a 20-minute walk after dinner: sleep came easier and the afternoon slump shrank.", 4),
        summary("flow-state", "Flow state", "concept", listOf("focus"), "A state of full absorption in a task whose difficulty matches the skill.", 5),
        summary("note-taking-podcast", "Podcast: how to take notes that last", "source-summary", listOf("learning", "notes"), "A host and a researcher compare linking ideas with filing them in folders.", 6),
        summary("deep-vs-shallow-work", "Deep versus shallow work", "comparison", listOf("focus"), "Where the hours go, side by side, and what each is worth.", 7),
        summary("ada-lovelace", "Ada Lovelace", "entity", listOf("history"), "Wrote the first published program for a machine that was never finished.", 8),
    )

    val tags = listOf(Tag("learning", count = 3), Tag("focus", count = 2), Tag("habits", count = 2), Tag("memory", count = 1), Tag("notes", count = 1), Tag("health", count = 1), Tag("history", count = 1))

    private val spacedBody = """
        Reviewing something **just before** you would forget it strengthens the memory more than reviewing it again today. The gap grows each time: a day, three days, a week, a month.

        > [!important] The one rule
        > Review when it feels *slightly hard*, not when it feels easy.

        The usual model says recall fades like ¤¤R = e^{-t/S}¤¤ where ¤t¤ is the time since the last review and ¤S¤ the strength of the memory.

        ## How I use it

        1. Write a question for each idea worth keeping.
        2. Answer it out loud before looking.
        3. Move it further out if it was easy, closer in if it wasn't.

        | Review | Gap |
        |---|---|
        | First | 1 day |
        | Second | 3 days |
        | Third | 1 week |

        > [!tip] Start small
        > Five cards a day beats a hundred on Sunday. See [[flow-state]] for why short sessions help, and [[evening-walks]] for where I fit them in.

        > [!warning] Not for everything
        > Understanding a proof is not the same as remembering its statement.

        ```kotlin
        fun nextGapDays(previous: Int, easy: Boolean) = if (easy) previous * 2 else 1
        ```
    """.trimIndent().replace('¤', '$')

    val spacedRepetition = Note(
        slug = "spaced-repetition",
        title = "Spaced repetition",
        type = "concept",
        tags = listOf("learning", "memory"),
        summary = notes[0].summary,
        createdAt = "2026-11-03T08:00:00Z",
        updatedAt = "2026-11-13T09:30:00Z",
        body = spacedBody,
        source = NoteSource("src-1", "A talk on learning, made up for this sample", "https://example.com/talks/learning", "video", "2026-11-03T08:00:00Z"),
        links = listOf(NoteLink("flow-state", null, true), NoteLink("evening-walks", null, true)),
    )

    val detail = NoteDetail(
        note = spacedRepetition,
        backlinks = listOf(notes[3]),
        related = listOf(notes[2], notes[1]),
    )


    fun list(selected: String? = null, query: String = "", tag: String? = null) = KnowledgeUiState(
        notes = notes,
        total = notes.size,
        tags = tags,
        query = query,
        tag = tag,
        open = selected?.let { slug ->
            if (slug == detail.note.slug) OpenNote(slug, summary = notes[0], detail = detail, loading = false) else OpenNote(slug, summary = notes.first { it.slug == slug })
        },
    )

    fun editor() = list(selected = "spaced-repetition").copy(
        draft = NoteDraft(
            slug = "spaced-repetition",
            title = spacedRepetition.title,
            body = spacedBody,
            type = spacedRepetition.type,
            tags = spacedRepetition.tags,
            original = spacedRepetition,
        ),
    )

    /** A made-up web of notes: a few hubs with many links, some in between, and a couple left on their own. */
    val graph: KnowledgeGraph by lazy {
        val kinds = listOf("concept", "source-summary", "entity", "comparison", "analysis", "experience", "note")
        val hubs = listOf("memory", "focus", "habits", "writing")
        val all = hubs + (1..34).map { "idea-$it" } + listOf("loose-end", "stray-thought")
        val edges = linkedSetOf<Pair<String, String>>()
        all.filter { it !in hubs && !it.startsWith("loose") && !it.startsWith("stray") }.forEachIndexed { i, slug ->
            edges += hubs[i % hubs.size] to slug
            if (i % 3 == 0) edges += hubs[(i + 1) % hubs.size] to slug
            if (i % 4 == 1) edges += slug to "idea-${(i * 7) % 34 + 1}"
        }
        edges += "memory" to "focus"
        edges += "habits" to "writing"
        val clean = edges.filter { it.first != it.second }
        val degree = HashMap<String, Int>().apply { for ((a, b) in clean) { merge(a, 1, Int::plus); merge(b, 1, Int::plus) } }
        KnowledgeGraph(
            nodes = all.mapIndexed { i, slug ->
                GraphNode(slug, slug.replace('-', ' ').replaceFirstChar { it.uppercase() }, kinds[i % kinds.size], emptyList(), degree[slug] ?: 0)
            },
            edges = clean.map { GraphEdge(it.first, it.second) },
        )
    }

    fun graphPage(selected: String? = null) = list(selected = selected).copy(
        showGraph = true,
        graph = GraphState(placed = GraphLayout.place(graph)),
    )

    fun noteWithGraph(): KnowledgeUiState {
        val around = KnowledgeGraph(
            nodes = listOf("spaced-repetition", "flow-state", "evening-walks", "note-taking-podcast").map { slug ->
                val n = notes.first { it.slug == slug }
                GraphNode(slug, n.title, n.type, n.tags, 2)
            },
            edges = listOf(
                GraphEdge("spaced-repetition", "flow-state"), GraphEdge("spaced-repetition", "evening-walks"),
                GraphEdge("note-taking-podcast", "spaced-repetition"), GraphEdge("flow-state", "evening-walks"),
            ),
        )
        return list(selected = "spaced-repetition").copy(localGraph = LocalGraphState("spaced-repetition", 1, loading = false, placed = GraphLayout.place(around)))
    }
}
