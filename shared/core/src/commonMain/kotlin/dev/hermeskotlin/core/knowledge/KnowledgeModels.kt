package dev.hermeskotlin.core.knowledge

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What a note is, as the gateway's `type` field. An unknown value reads as [Note]. */
enum class NoteType(val key: String) {
    SourceSummary("source-summary"),
    Concept("concept"),
    Entity("entity"),
    Comparison("comparison"),
    Analysis("analysis"),
    Experience("experience"),
    Note("note");

    companion object {
        fun of(key: String?): NoteType = entries.firstOrNull { it.key == key } ?: Note

        fun builtInOrNull(key: String?): NoteType? = entries.firstOrNull { it.key == key }

        fun formatCustomLabel(key: String): String = key
            .trim()
            .replace('-', ' ')
            .replace('_', ' ')
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    }
}

/** A note type registered on the gateway (built-in or custom). */
@Serializable
data class KnowledgeTypeInfo(
    val key: String = "",
    val label: String = "",
    val description: String = "",
    @SerialName("built_in") val builtIn: Boolean = false,
    val count: Int = 0,
)

/** One note in a list: everything but its body. */
@Serializable
data class NoteSummary(
    val slug: String = "",
    val title: String = "",
    val type: String = NoteType.Note.key,
    val status: String = "active",
    val tags: List<String> = emptyList(),
    val summary: String = "",
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
    /** The matching passage, on a list the gateway searched with `q`. */
    val snippet: String? = null,
) {
    val noteType: NoteType get() = NoteType.of(type)
}

/** Where a note came from (an article, a podcast, a video). */
@Serializable
data class NoteSource(
    val id: String = "",
    val title: String = "",
    val url: String? = null,
    @SerialName("source_type") val sourceType: String = "",
    @SerialName("ingested_at") val ingestedAt: String = "",
)

/** A `[[wikilink]]` in a note's body; [exists] is false when no note has that slug (yet). */
@Serializable
data class NoteLink(
    val target: String = "",
    val alias: String? = null,
    val exists: Boolean = true,
)

@Serializable
data class Note(
    val slug: String = "",
    val title: String = "",
    val type: String = NoteType.Note.key,
    val status: String = "active",
    val tags: List<String> = emptyList(),
    val summary: String = "",
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
    val body: String = "",
    val source: NoteSource? = null,
    val links: List<NoteLink> = emptyList(),
    val sources: List<NoteSource> = emptyList(),
) {
    val noteType: NoteType get() = NoteType.of(type)

    fun toSummary() = NoteSummary(slug, title, type, status, tags, summary, createdAt, updatedAt)
}

/** A note with what points at it and what is close to it in meaning. */
data class NoteDetail(
    val note: Note,
    val backlinks: List<NoteSummary> = emptyList(),
    val related: List<NoteSummary> = emptyList(),
)

/** A page of the notes list. */
data class NotesPage(val notes: List<NoteSummary>, val total: Int)

/** A passage that matched a search; [heading] is the section it is in. */
@Serializable
data class SearchHit(
    val slug: String = "",
    val title: String = "",
    val type: String = NoteType.Note.key,
    val tags: List<String> = emptyList(),
    val heading: String? = null,
    val snippet: String = "",
    val score: Double = 0.0,
)

@Serializable
data class Tag(
    val name: String = "",
    val description: String = "",
    val count: Int = 0,
)

@Serializable
data class KnowledgeHealth(
    val ok: Boolean = false,
    val notes: Int = 0,
    val chunks: Int = 0,
    @SerialName("pending_embeddings") val pendingEmbeddings: Int = 0,
    /** Whether search by meaning works; false means keyword search only. */
    val vector: Boolean = false,
)

@Serializable
data class GraphNode(
    val slug: String = "",
    val title: String = "",
    val type: String = NoteType.Note.key,
    val tags: List<String> = emptyList(),
    val degree: Int = 0,
)

@Serializable
data class GraphEdge(val source: String = "", val target: String = "")

@Serializable
data class KnowledgeGraph(
    val nodes: List<GraphNode> = emptyList(),
    val edges: List<GraphEdge> = emptyList(),
)

/** Whether a chat session answers "based on knowledge". */
@Serializable
data class SessionGrounding(
    @SerialName("session_id") val sessionId: String = "",
    val enabled: Boolean = false,
)

@Serializable
data class CitedNote(val slug: String = "", val title: String = "")

/** The notes one reply was grounded in; [prompt] is the user's message it answered. */
@Serializable
data class Citation(
    val at: String = "",
    val prompt: String = "",
    val notes: List<CitedNote> = emptyList(),
)

/** How the notes list is ordered. */
enum class NoteSort(val key: String) { Updated("updated"), Title("title") }

/** The fields of a new note. */
data class NewNote(
    val title: String,
    val body: String,
    val type: String = NoteType.Note.key,
    val tags: List<String> = emptyList(),
    val status: String? = null,
    val slug: String? = null,
    val sourceId: String? = null,
)

/** The fields of a note to change; a null one stays as it is. */
data class NoteEdit(
    val title: String? = null,
    val body: String? = null,
    val type: String? = null,
    val tags: List<String>? = null,
    val status: String? = null,
)

/** Result of uploading a binary asset to the Knowledge store (`POST /assets`). */
@Serializable
data class UploadedKnowledgeAsset(
    @SerialName("asset_id") val assetId: Int = 0,
    val mime: String = "",
    val filename: String = "",
    @SerialName("size_bytes") val sizeBytes: Long = 0L,
    @SerialName("is_image") val isImage: Boolean = true,
    val markdown: String = "",
)

/** Metadata for a stored Knowledge asset (`GET /assets/{id}/meta`). */
@Serializable
data class KnowledgeAssetMeta(
    @SerialName("asset_id") val assetId: Int = 0,
    val mime: String = "",
    val filename: String = "",
    @SerialName("size_bytes") val sizeBytes: Long = 0L,
    @SerialName("is_image") val isImage: Boolean = true,
)

/** Two-tier enrichment response (`POST /enrich`): fast retrieval suggestions plus optional LLM synthesis. */
@Serializable
data class KnowledgeEnrichResult(
    val suggestions: List<SearchHit> = emptyList(),
    @SerialName("suggested_tags") val suggestedTags: List<String> = emptyList(),
    @SerialName("enrichment_markdown") val enrichmentMarkdown: String? = null,
    @SerialName("synthesized_by") val synthesizedBy: String? = null,
)
