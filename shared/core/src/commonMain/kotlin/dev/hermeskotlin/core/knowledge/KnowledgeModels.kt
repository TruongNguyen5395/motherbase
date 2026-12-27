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

/** Output language for 2-step AI Ingest (`vi`, `en`, or `auto`). */
enum class IngestLanguage(val key: String) {
    Vi("vi"),
    En("en"),
    Auto("auto");

    companion object {
        fun of(key: String?): IngestLanguage = entries.firstOrNull { it.key == key } ?: Vi
    }
}

/** One extracted source item summarized in an [IngestPlan]. */
@Serializable
data class IngestExtractedSource(
    val kind: String = "",
    val label: String = "",
    @SerialName("char_count") val charCount: Int = 0,
    val url: String? = null,
    @SerialName("asset_id") val assetId: Int? = null,
    val warning: String? = null,
)

/** Four-axis quality bar rationale for a proposed note in an [IngestPlan]. */
@Serializable
data class IngestQualityBar(
    val compound: String = "",
    val depth: String = "",
    val distinct: String = "",
    val signal: String = "",
)

/** A proposed new note in an [IngestPlan]. */
@Serializable
data class IngestCreateCandidate(
    val id: String = "",
    val title: String = "",
    val type: String = NoteType.Concept.key,
    val tags: List<String> = emptyList(),
    @SerialName("new_tags") val newTags: List<String> = emptyList(),
    val provenance: String = "source",
    val summary: String = "",
    @SerialName("has_mermaid") val hasMermaid: Boolean = false,
    @SerialName("quality_bar") val qualityBar: IngestQualityBar = IngestQualityBar(),
    val selected: Boolean = true,
)

/** A proposed update to an existing note in an [IngestPlan]. */
@Serializable
data class IngestUpdateCandidate(
    val id: String = "",
    val slug: String = "",
    val title: String = "",
    @SerialName("change_summary") val changeSummary: String = "",
    @SerialName("has_contradiction") val hasContradiction: Boolean = false,
    @SerialName("contradiction_detail") val contradictionDetail: String = "",
    val selected: Boolean = true,
)

/** A candidate note pruned by the quality bar; the user can restore it to [IngestPlan.creates]. */
@Serializable
data class IngestPrunedCandidate(
    val id: String = "",
    val title: String = "",
    val type: String = NoteType.Concept.key,
    val reason: String = "",
    @SerialName("failed_criterion") val failedCriterion: String = "",
    val tags: List<String> = emptyList(),
)

/** A newly proposed tag requiring user approval before commit. */
@Serializable
data class IngestNewTagProposal(
    val name: String = "",
    val description: String = "",
)

/** A web citation supporting an [IngestWebInsight]. */
@Serializable
data class IngestWebCitation(
    val title: String = "",
    val url: String = "",
)

/** An external web research insight gathered during Step 1 analysis. */
@Serializable
data class IngestWebInsight(
    val angle: String = "",
    val summary: String = "",
    val citations: List<IngestWebCitation> = emptyList(),
)

/** The reviewable plan returned when an ingest job reaches `ready_for_review`. */
@Serializable
data class IngestPlan(
    @SerialName("source_title") val sourceTitle: String = "",
    @SerialName("source_type") val sourceType: String = "article",
    @SerialName("extracted_sources") val extractedSources: List<IngestExtractedSource> = emptyList(),
    @SerialName("key_takeaways") val keyTakeaways: List<String> = emptyList(),
    val creates: List<IngestCreateCandidate> = emptyList(),
    val updates: List<IngestUpdateCandidate> = emptyList(),
    val pruned: List<IngestPrunedCandidate> = emptyList(),
    @SerialName("suggested_new_tags") val suggestedNewTags: List<IngestNewTagProposal> = emptyList(),
    @SerialName("web_insights") val webInsights: List<IngestWebInsight> = emptyList(),
    val contradictions: List<String> = emptyList(),
    @SerialName("open_threads") val openThreads: List<String> = emptyList(),
)

/** Summary of notes and tags persisted when an ingest job completes Step 2 commit. */
@Serializable
data class IngestCommitResult(
    @SerialName("source_id") val sourceId: String = "",
    @SerialName("source_title") val sourceTitle: String = "",
    @SerialName("created_notes") val createdNotes: List<NoteSummary> = emptyList(),
    @SerialName("updated_notes") val updatedNotes: List<NoteSummary> = emptyList(),
    @SerialName("created_tags") val createdTags: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
)

/** Server state snapshot for a 2-step AI Ingest job. */
@Serializable
data class IngestJob(
    @SerialName("job_id") val jobId: String = "",
    val status: String = "",
    val step: String = "",
    @SerialName("progress_current") val progressCurrent: Int = 0,
    @SerialName("progress_total") val progressTotal: Int = 0,
    val language: String = IngestLanguage.Vi.key,
    val warnings: List<String> = emptyList(),
    val plan: IngestPlan? = null,
    val result: IngestCommitResult? = null,
    val error: String? = null,
)

/** Compact summary of an async AI Ingest job returned by `GET /ingest/jobs`. */
@Serializable
data class IngestJobSummary(
    @SerialName("job_id") val jobId: String = "",
    val status: String = "",
    val step: String = "",
    @SerialName("progress_current") val progressCurrent: Int = 0,
    @SerialName("progress_total") val progressTotal: Int = 0,
    val language: String = IngestLanguage.Vi.key,
    val title: String = "",
    val error: String? = null,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
) {
    val isRunning: Boolean get() = status == "queued" || status == "running" || status == "analyzing" || status == "committing"
    val isReadyForReview: Boolean get() = status == "ready_for_review"
    val isFailed: Boolean get() = status == "failed"
}

/** A prompt prefix preset for 2-step AI Ingest (built-in or user-defined). */
@Serializable
data class IngestPromptPreset(
    val id: String = "",
    val name: String = "",
    val description: String = "",
    @SerialName("prompt_prefix") val promptPrefix: String = "",
    @SerialName("built_in") val builtIn: Boolean = false,
)

/** An available model option for 2-step AI Ingest (`auto` or a specific provider/model). */
@Serializable
data class IngestModelOption(
    val id: String = "auto",
    val label: String = "",
    val provider: String = "",
    val model: String = "",
)

/** Gateway-stored AI Ingest defaults, presets, and selectable models (`GET /ingest/settings`). */
@Serializable
data class IngestSettings(
    @SerialName("default_preset_id") val defaultPresetId: String = "first-principles",
    @SerialName("default_prompt_prefix") val defaultPromptPrefix: String = "",
    @SerialName("default_model") val defaultModel: String = "auto",
    val presets: List<IngestPromptPreset> = emptyList(),
    @SerialName("available_models") val availableModels: List<IngestModelOption> = emptyList(),
)

/** Partial update payload for `PUT /ingest/settings`; null fields are omitted. */
data class IngestSettingsUpdate(
    val defaultPresetId: String? = null,
    val defaultPromptPrefix: String? = null,
    val defaultModel: String? = null,
    val customPresets: List<IngestPromptPreset>? = null,
)

/** Request payload for Step 1 (`POST /ingest/analyze`). */
data class IngestAnalyzeRequest(
    val context: String = "",
    val urls: List<String> = emptyList(),
    val assetIds: List<Int> = emptyList(),
    val language: IngestLanguage = IngestLanguage.Vi,
    val crossCheck: Boolean = true,
    val webSearch: Boolean = true,
    val promptPrefix: String? = null,
    val model: String? = null,
)

/** User-approved new note item sent in [IngestCommitRequest]. */
data class IngestApprovedCreate(
    val id: String,
    val title: String,
    val type: String,
    val tags: List<String>,
    val provenance: String = "source",
    val summary: String = "",
    val hasMermaid: Boolean = false,
)

/** User-approved note update item sent in [IngestCommitRequest]. */
data class IngestApprovedUpdate(
    val id: String,
    val slug: String,
    val changeSummary: String = "",
    val hasContradiction: Boolean = false,
    val contradictionDetail: String = "",
)

/** Request payload for Step 2 (`POST /ingest/jobs/{jobId}/commit`). */
data class IngestCommitRequest(
    val language: IngestLanguage = IngestLanguage.Vi,
    val creates: List<IngestApprovedCreate> = emptyList(),
    val updates: List<IngestApprovedUpdate> = emptyList(),
    val newTags: List<IngestNewTagProposal> = emptyList(),
)
