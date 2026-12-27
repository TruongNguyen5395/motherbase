package dev.hermeskotlin.core.knowledge

import dev.hermeskotlin.core.gateway.GatewayUrl
import dev.hermeskotlin.core.network.ApiResult
import dev.hermeskotlin.core.network.HermesJson
import dev.hermeskotlin.core.network.apiCall
import dev.hermeskotlin.core.network.map
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
private data class NotesEnvelope(val notes: List<NoteSummary> = emptyList(), val total: Int = 0)

@Serializable
private data class NoteEnvelope(
    val note: Note = Note(),
    val backlinks: List<NoteSummary> = emptyList(),
    val related: List<NoteSummary> = emptyList(),
)

@Serializable
private data class ResultsEnvelope(val results: List<SearchHit> = emptyList())

@Serializable
private data class TagsEnvelope(val tags: List<Tag> = emptyList())

@Serializable
private data class TagEnvelope(val tag: Tag = Tag())

@Serializable
private data class TypesEnvelope(val types: List<KnowledgeTypeInfo> = emptyList())

@Serializable
private data class TypeEnvelope(val type: KnowledgeTypeInfo = KnowledgeTypeInfo())

@Serializable
private data class CitationsEnvelope(val citations: List<Citation> = emptyList())

@Serializable
private data class IngestJobsEnvelope(val jobs: List<IngestJobSummary> = emptyList())

/** A picture a note shows: its bytes and the type the gateway said they have. */
class KnowledgeAsset(val bytes: ByteArray, val contentType: String?)

/**
 * The Knowledge plugin's REST API on the gateway (`/api/plugins/motherbase-knowledge/...`): the user's personal
 * notes. A gateway without the plugin answers 404 to every route, which [health] reports as
 * [ApiResult.Failed] with status 404 (see [isMissing]).
 */
class KnowledgeApi(private val client: HttpClient) {

    suspend fun health(url: GatewayUrl): ApiResult<KnowledgeHealth> = apiCall {
        client.get(url.resolve("api/plugins/$PLUGIN/health"))
    }.map { lenientJson.decodeFromString<KnowledgeHealth>(it.bodyAsText()) }

    /** The notes, newest first unless [sort] says otherwise. With [query] they come in the order of the search score. */
    suspend fun listNotes(
        url: GatewayUrl,
        query: String? = null,
        tag: String? = null,
        type: String? = null,
        sort: NoteSort = NoteSort.Updated,
        limit: Int = PAGE_SIZE,
        offset: Int = 0,
        sourceId: String? = null,
    ): ApiResult<NotesPage> = apiCall {
        client.get(url.resolve("api/plugins/$PLUGIN/notes")) {
            query?.takeIf { it.isNotBlank() }?.let { parameter("q", it) }
            tag?.let { parameter("tag", it) }
            type?.let { parameter("type", it) }
            sourceId?.takeIf { it.isNotBlank() }?.let { parameter("source_id", it) }
            parameter("sort", sort.key)
            parameter("limit", limit)
            parameter("offset", offset)
        }
    }.map {
        val env = lenientJson.decodeFromString<NotesEnvelope>(it.bodyAsText())
        NotesPage(env.notes, env.total)
    }

    suspend fun getNote(url: GatewayUrl, slug: String): ApiResult<NoteDetail> = apiCall {
        client.get(url.resolve("api/plugins/$PLUGIN/notes/${slug.encodeURLPathPart()}"))
    }.map {
        val env = lenientJson.decodeFromString<NoteEnvelope>(it.bodyAsText())
        NoteDetail(env.note, env.backlinks, env.related)
    }

    suspend fun createNote(url: GatewayUrl, note: NewNote): ApiResult<Note> = apiCall {
        client.post(url.resolve("api/plugins/$PLUGIN/notes")) {
            contentType(ContentType.Application.Json)
            setBody(
                buildJsonObject {
                    put("title", note.title)
                    put("body", note.body)
                    put("type", note.type)
                    put("tags", note.tags.toJson())
                    note.status?.let { put("status", it) }
                    note.slug?.let { put("slug", it) }
                    note.sourceId?.let { put("source_id", it) }
                },
            )
        }
    }.map { lenientJson.decodeFromString<NoteEnvelope>(it.bodyAsText()).note }

    /** Sends only the fields [edit] sets. */
    suspend fun updateNote(url: GatewayUrl, slug: String, edit: NoteEdit): ApiResult<Note> = apiCall {
        client.patch(url.resolve("api/plugins/$PLUGIN/notes/${slug.encodeURLPathPart()}")) {
            contentType(ContentType.Application.Json)
            setBody(
                buildJsonObject {
                    edit.title?.let { put("title", it) }
                    edit.body?.let { put("body", it) }
                    edit.type?.let { put("type", it) }
                    edit.tags?.let { put("tags", it.toJson()) }
                    edit.status?.let { put("status", it) }
                },
            )
        }
    }.map { lenientJson.decodeFromString<NoteEnvelope>(it.bodyAsText()).note }

    suspend fun deleteNote(url: GatewayUrl, slug: String): ApiResult<Unit> = apiCall {
        client.delete(url.resolve("api/plugins/$PLUGIN/notes/${slug.encodeURLPathPart()}"))
    }.map { }

    /** Passages that match [query], best passage per note. */
    suspend fun search(
        url: GatewayUrl,
        query: String,
        tag: String? = null,
        type: String? = null,
        limit: Int = 8,
        sourceId: String? = null,
    ): ApiResult<List<SearchHit>> = apiCall {
        client.get(url.resolve("api/plugins/$PLUGIN/search")) {
            parameter("q", query)
            tag?.let { parameter("tag", it) }
            type?.let { parameter("type", it) }
            sourceId?.takeIf { it.isNotBlank() }?.let { parameter("source_id", it) }
            parameter("limit", limit)
        }
    }.map { lenientJson.decodeFromString<ResultsEnvelope>(it.bodyAsText()).results }

    suspend fun listTags(url: GatewayUrl): ApiResult<List<Tag>> = apiCall {
        client.get(url.resolve("api/plugins/$PLUGIN/tags"))
    }.map { lenientJson.decodeFromString<TagsEnvelope>(it.bodyAsText()).tags }

    suspend fun putTag(url: GatewayUrl, name: String, description: String): ApiResult<Tag> = apiCall {
        client.put(url.resolve("api/plugins/$PLUGIN/tags/${name.encodeURLPathPart()}")) {
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject { put("description", description) })
        }
    }.map { lenientJson.decodeFromString<TagEnvelope>(it.bodyAsText()).tag }

    suspend fun listTypes(url: GatewayUrl): ApiResult<List<KnowledgeTypeInfo>> = apiCall {
        client.get(url.resolve("api/plugins/$PLUGIN/types"))
    }.map { lenientJson.decodeFromString<TypesEnvelope>(it.bodyAsText()).types }

    suspend fun putType(
        url: GatewayUrl,
        key: String,
        label: String,
        description: String = "",
    ): ApiResult<KnowledgeTypeInfo> = apiCall {
        client.put(url.resolve("api/plugins/$PLUGIN/types/${key.encodeURLPathPart()}")) {
            contentType(ContentType.Application.Json)
            setBody(
                buildJsonObject {
                    put("label", label)
                    put("description", description)
                },
            )
        }
    }.map { lenientJson.decodeFromString<TypeEnvelope>(it.bodyAsText()).type }

    /** The link graph; with [center] and [depth] (1 to 3) only the neighbourhood of one note. */
    suspend fun graph(
        url: GatewayUrl,
        tag: String? = null,
        center: String? = null,
        depth: Int? = null,
    ): ApiResult<KnowledgeGraph> = apiCall {
        client.get(url.resolve("api/plugins/$PLUGIN/graph")) {
            tag?.let { parameter("tag", it) }
            center?.let { parameter("center", it) }
            depth?.let { parameter("depth", it) }
        }
    }.map { lenientJson.decodeFromString<KnowledgeGraph>(it.bodyAsText()) }

    /** A picture a note shows (`![alt](kn-asset:<id>)`), through the signed-in client: the id is never a URL. */
    suspend fun asset(url: GatewayUrl, assetId: String): ApiResult<KnowledgeAsset> = apiCall {
        client.get(url.resolve("api/plugins/$PLUGIN/assets/${assetId.encodeURLPathPart()}"))
    }.map { KnowledgeAsset(it.bodyAsBytes(), it.contentType()?.toString()) }

    /** Uploads binary bytes to the Knowledge store (`POST /assets`) and returns metadata + Markdown embed snippet. */
    suspend fun uploadAsset(
        url: GatewayUrl,
        bytes: ByteArray,
        filename: String,
        mimeType: String? = null,
        alt: String = "",
    ): ApiResult<UploadedKnowledgeAsset> = apiCall {
        client.post(url.resolve("api/plugins/$PLUGIN/assets")) {
            filename.takeIf { it.isNotBlank() }?.let {
                parameter("filename", it)
                header("X-Asset-Filename", it.encodeURLPathPart())
            }
            alt.takeIf { it.isNotBlank() }?.let { parameter("alt", it) }
            val resolvedType = mimeType
                ?.takeIf { it.isNotBlank() }
                ?.let { runCatching { ContentType.parse(it) }.getOrNull() }
                ?: ContentType.Application.OctetStream
            contentType(resolvedType)
            setBody(bytes)
        }
    }.map { lenientJson.decodeFromString<UploadedKnowledgeAsset>(it.bodyAsText()) }

    suspend fun assetMeta(url: GatewayUrl, assetId: String): ApiResult<KnowledgeAssetMeta> = apiCall {
        client.get(url.resolve("api/plugins/$PLUGIN/assets/${assetId.encodeURLPathPart()}/meta"))
    }.map { lenientJson.decodeFromString<KnowledgeAssetMeta>(it.bodyAsText()) }

    /** Suggests related notes/tags and optionally synthesizes enrichment Markdown for the draft note. */
    suspend fun enrich(
        url: GatewayUrl,
        title: String,
        body: String,
        slug: String? = null,
        synthesize: Boolean = false,
        limit: Int = 6,
    ): ApiResult<KnowledgeEnrichResult> = apiCall {
        client.post(url.resolve("api/plugins/$PLUGIN/enrich")) {
            contentType(ContentType.Application.Json)
            setBody(
                buildJsonObject {
                    put("title", title)
                    put("body", body)
                    put("synthesize", synthesize)
                    put("limit", limit)
                    slug?.let { put("slug", it) }
                },
            )
        }
    }.map { lenientJson.decodeFromString<KnowledgeEnrichResult>(it.bodyAsText()) }

    suspend fun getSession(url: GatewayUrl, sessionId: String): ApiResult<SessionGrounding> = apiCall {
        client.get(url.resolve("api/plugins/$PLUGIN/sessions/${sessionId.encodeURLPathPart()}"))
    }.map { lenientJson.decodeFromString<SessionGrounding>(it.bodyAsText()) }

    suspend fun setSession(url: GatewayUrl, sessionId: String, enabled: Boolean): ApiResult<SessionGrounding> = apiCall {
        client.put(url.resolve("api/plugins/$PLUGIN/sessions/${sessionId.encodeURLPathPart()}")) {
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject { put("enabled", enabled) })
        }
    }.map { lenientJson.decodeFromString<SessionGrounding>(it.bodyAsText()) }

    /** The notes a session's replies were grounded in, newest first. */
    suspend fun citations(url: GatewayUrl, sessionId: String, limit: Int = 50): ApiResult<List<Citation>> = apiCall {
        client.get(url.resolve("api/plugins/$PLUGIN/sessions/${sessionId.encodeURLPathPart()}/citations")) {
            parameter("limit", limit)
        }
    }.map { lenientJson.decodeFromString<CitationsEnvelope>(it.bodyAsText()).citations }

    /** Reads gateway-stored AI Ingest settings, prompt presets, and selectable models (`GET /ingest/settings`). */
    suspend fun getIngestSettings(url: GatewayUrl): ApiResult<IngestSettings> = apiCall {
        client.get(url.resolve("api/plugins/$PLUGIN/ingest/settings"))
    }.map { lenientJson.decodeFromString<IngestSettings>(it.bodyAsText()) }

    /** Persists partial AI Ingest defaults and/or custom prompt presets (`PUT /ingest/settings`). */
    suspend fun updateIngestSettings(url: GatewayUrl, update: IngestSettingsUpdate): ApiResult<IngestSettings> = apiCall {
        client.put(url.resolve("api/plugins/$PLUGIN/ingest/settings")) {
            contentType(ContentType.Application.Json)
            setBody(
                buildJsonObject {
                    update.defaultPresetId?.let { put("default_preset_id", it) }
                    update.defaultPromptPrefix?.let { put("default_prompt_prefix", it) }
                    update.defaultModel?.let { put("default_model", it) }
                    update.customPresets?.let { presets ->
                        put(
                            "custom_presets",
                            JsonArray(
                                presets.map { preset ->
                                    buildJsonObject {
                                        put("id", preset.id)
                                        put("name", preset.name)
                                        put("description", preset.description)
                                        put("prompt_prefix", preset.promptPrefix)
                                    }
                                },
                            ),
                        )
                    }
                },
            )
        }
    }.map { lenientJson.decodeFromString<IngestSettings>(it.bodyAsText()) }

    /** Starts Step 1 of 2-step AI Ingest (`POST /ingest/analyze`) and returns the initial job snapshot. */
    suspend fun startIngestAnalyze(url: GatewayUrl, request: IngestAnalyzeRequest): ApiResult<IngestJob> = apiCall {
        client.post(url.resolve("api/plugins/$PLUGIN/ingest/analyze")) {
            contentType(ContentType.Application.Json)
            setBody(
                buildJsonObject {
                    put("context", request.context)
                    put("urls", request.urls.toJson())
                    put("asset_ids", JsonArray(request.assetIds.map { JsonPrimitive(it) }))
                    put("language", request.language.key)
                    put("cross_check", request.crossCheck)
                    put("web_search", request.webSearch)
                    request.promptPrefix?.let { put("prompt_prefix", it) }
                    request.model?.takeIf { it.isNotBlank() }?.let { put("model", it) }
                },
            )
        }
    }.map { lenientJson.decodeFromString<IngestJob>(it.bodyAsText()) }

    /** Lists active or recently failed AI Ingest jobs (`GET /ingest/jobs`). */
    suspend fun listIngestJobs(
        url: GatewayUrl,
        activeOnly: Boolean = true,
        limit: Int = 10,
    ): ApiResult<List<IngestJobSummary>> = apiCall {
        client.get(url.resolve("api/plugins/$PLUGIN/ingest/jobs")) {
            parameter("active_only", activeOnly)
            parameter("limit", limit)
        }
    }.map { lenientJson.decodeFromString<IngestJobsEnvelope>(it.bodyAsText()).jobs }

    /** Polls the current state of an ingest job (`GET /ingest/jobs/{jobId}`). */
    suspend fun getIngestJob(url: GatewayUrl, jobId: String): ApiResult<IngestJob> = apiCall {
        client.get(url.resolve("api/plugins/$PLUGIN/ingest/jobs/${jobId.encodeURLPathPart()}"))
    }.map { lenientJson.decodeFromString<IngestJob>(it.bodyAsText()) }

    /** Starts Step 2 of 2-step AI Ingest (`POST /ingest/jobs/{jobId}/commit`) with user-approved candidates. */
    suspend fun commitIngestJob(
        url: GatewayUrl,
        jobId: String,
        request: IngestCommitRequest,
    ): ApiResult<IngestJob> = apiCall {
        client.post(url.resolve("api/plugins/$PLUGIN/ingest/jobs/${jobId.encodeURLPathPart()}/commit")) {
            contentType(ContentType.Application.Json)
            setBody(
                buildJsonObject {
                    put("language", request.language.key)
                    put(
                        "creates",
                        JsonArray(
                            request.creates.map { item ->
                                buildJsonObject {
                                    put("id", item.id)
                                    put("title", item.title)
                                    put("type", item.type)
                                    put("tags", item.tags.toJson())
                                    put("provenance", item.provenance)
                                    put("summary", item.summary)
                                    put("has_mermaid", item.hasMermaid)
                                }
                            },
                        ),
                    )
                    put(
                        "updates",
                        JsonArray(
                            request.updates.map { item ->
                                buildJsonObject {
                                    put("id", item.id)
                                    put("slug", item.slug)
                                    put("change_summary", item.changeSummary)
                                    put("has_contradiction", item.hasContradiction)
                                    put("contradiction_detail", item.contradictionDetail)
                                }
                            },
                        ),
                    )
                    put(
                        "new_tags",
                        JsonArray(
                            request.newTags.map { tag ->
                                buildJsonObject {
                                    put("name", tag.name)
                                    put("description", tag.description)
                                }
                            },
                        ),
                    )
                },
            )
        }
    }.map { lenientJson.decodeFromString<IngestJob>(it.bodyAsText()) }

    /** Cancels a running or pending ingest job (`DELETE /ingest/jobs/{jobId}`). */
    suspend fun cancelIngestJob(url: GatewayUrl, jobId: String): ApiResult<Unit> = apiCall {
        client.delete(url.resolve("api/plugins/$PLUGIN/ingest/jobs/${jobId.encodeURLPathPart()}"))
    }.map { }

    companion object {
        const val PLUGIN = "motherbase-knowledge"
        const val PAGE_SIZE = 50
        private val lenientJson = Json(HermesJson) { isLenient = true }

        private fun List<String>.toJson() = JsonArray(map(::JsonPrimitive))
    }
}

/** For the result of [KnowledgeApi.health]: the gateway has no Knowledge plugin (every route answers 404). */
val ApiResult<*>.isMissing: Boolean get() = this is ApiResult.Failed && status == 404
