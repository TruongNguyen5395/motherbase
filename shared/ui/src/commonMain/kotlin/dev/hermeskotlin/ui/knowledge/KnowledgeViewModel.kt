package dev.hermeskotlin.ui.knowledge

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.hermeskotlin.core.gateway.GatewayUrl
import dev.hermeskotlin.core.gateway.SavedGateway
import dev.hermeskotlin.core.knowledge.IngestAnalyzeRequest
import dev.hermeskotlin.core.knowledge.IngestApprovedCreate
import dev.hermeskotlin.core.knowledge.IngestApprovedUpdate
import dev.hermeskotlin.core.knowledge.IngestCommitRequest
import dev.hermeskotlin.core.knowledge.IngestCommitResult
import dev.hermeskotlin.core.knowledge.IngestCreateCandidate
import dev.hermeskotlin.core.knowledge.IngestJob
import dev.hermeskotlin.core.knowledge.IngestJobSummary
import dev.hermeskotlin.core.knowledge.IngestLanguage
import dev.hermeskotlin.core.knowledge.IngestModelOption
import dev.hermeskotlin.core.knowledge.IngestPlan
import dev.hermeskotlin.core.knowledge.IngestPromptPreset
import dev.hermeskotlin.core.knowledge.IngestPrunedCandidate
import dev.hermeskotlin.core.knowledge.IngestSettingsUpdate
import dev.hermeskotlin.core.knowledge.IngestUpdateCandidate
import dev.hermeskotlin.core.knowledge.KnowledgeApi
import dev.hermeskotlin.core.knowledge.KnowledgeAvailability
import dev.hermeskotlin.core.knowledge.KnowledgeEnrichResult
import dev.hermeskotlin.core.knowledge.KnowledgeGraph
import dev.hermeskotlin.core.knowledge.KnowledgeStore
import dev.hermeskotlin.core.knowledge.KnowledgeTypeInfo
import dev.hermeskotlin.core.knowledge.NewNote
import dev.hermeskotlin.core.knowledge.Note
import dev.hermeskotlin.core.knowledge.NoteDetail
import dev.hermeskotlin.core.knowledge.NoteEdit
import dev.hermeskotlin.core.knowledge.NoteSort
import dev.hermeskotlin.core.knowledge.NoteSummary
import dev.hermeskotlin.core.knowledge.NoteType
import dev.hermeskotlin.core.knowledge.Tag
import dev.hermeskotlin.core.knowledge.UploadedKnowledgeAsset
import dev.hermeskotlin.core.knowledge.isMissing
import dev.hermeskotlin.core.network.ApiResult
import dev.hermeskotlin.core.network.errorMessage
import dev.hermeskotlin.ui.components.TimeWords
import dev.hermeskotlin.ui.components.fill
import dev.hermeskotlin.ui.components.localMoment
import dev.hermeskotlin.ui.components.relativeTime
import dev.hermeskotlin.ui.tasks.parseUtcOrOffsetIsoMillis
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Clock

/** The note on show: what the list already knew of it, then the whole note once it has loaded. */
data class OpenNote(
    val slug: String,
    val summary: NoteSummary? = null,
    val detail: NoteDetail? = null,
    val loading: Boolean = true,
    /** The gateway has no note with this slug (a link to one that isn't written yet). */
    val missing: Boolean = false,
    val error: String? = null,
) {
    val title: String get() = detail?.note?.title ?: summary?.title ?: slug
}

/** A note being written: a new one, or the edit of [original]. */
data class NoteDraft(
    /** The slug of the note being edited; null for a new note. */
    val slug: String? = null,
    val title: String = "",
    val body: String = "",
    val type: String = NoteType.Note.key,
    val tags: List<String> = emptyList(),
    /** For a new note: the slug it is to get (a link to it was already written), or null to let the gateway choose. */
    val wantedSlug: String? = null,
    val original: Note? = null,
    /** Changes with every editor that opens, so the text fields start over from the draft. */
    val session: Int = 0,
) {
    val dirty: Boolean
        get() = if (original == null) title.isNotBlank() || body.isNotBlank() || tags.isNotEmpty()
        else title != original.title || body != original.body || type != original.type || tags != original.tags
}

/** The graph of every note, or of the ones with [tag]. [placed] is the last one that loaded; it stays while the next loads. */
data class GraphState(
    val tag: String? = null,
    val loading: Boolean = false,
    val placed: PlacedGraph? = null,
    /** Why it couldn't load, in the gateway's words (empty when it gave none). */
    val error: String? = null,
)

/** The graph around the open note: [depth] steps out from [slug]. */
data class LocalGraphState(
    val slug: String,
    val depth: Int = 1,
    val loading: Boolean = true,
    val placed: PlacedGraph? = null,
    val error: String? = null,
)

/** Two-tier enrichment state inside the note editor. */
data class EnrichState(
    val open: Boolean = false,
    val loading: Boolean = false,
    val synthesizing: Boolean = false,
    val result: KnowledgeEnrichResult? = null,
    val selectedSlugs: Set<String> = emptySet(),
    val selectedTags: Set<String> = emptySet(),
    val error: String? = null,
)

/** Whether the new-note screen is in manual Markdown editing or 2-step AI Ingest mode. */
enum class CreateMode { Manual, Ingest }

/** Lifecycle phase of the 2-step AI Ingest workflow. */
enum class IngestPhase { Input, Analyzing, Review, Committing, Done }

/** An uploaded file or image attached to a 2-step AI Ingest input. */
data class IngestAttachment(
    val assetId: Int,
    val filename: String,
    val mime: String,
    val sizeBytes: Long,
    val isImage: Boolean,
)

/** Full UI state for the 2-step AI Ingest flow inside the new-note pane. */
data class IngestUiState(
    val mode: CreateMode = CreateMode.Manual,
    val phase: IngestPhase = IngestPhase.Input,
    val contextText: String = "",
    val urls: List<String> = emptyList(),
    val attachments: List<IngestAttachment> = emptyList(),
    val uploadingAttachment: Boolean = false,
    val language: IngestLanguage = IngestLanguage.Vi,
    val crossCheck: Boolean = true,
    val webSearch: Boolean = true,
    val jobId: String? = null,
    val step: String = "",
    val progressCurrent: Int = 0,
    val progressTotal: Int = 0,
    val warnings: List<String> = emptyList(),
    val plan: IngestPlan? = null,
    val creates: List<IngestCreateCandidate> = emptyList(),
    val updates: List<IngestUpdateCandidate> = emptyList(),
    val pruned: List<IngestPrunedCandidate> = emptyList(),
    val approvedNewTags: Set<String> = emptySet(),
    val result: IngestCommitResult? = null,
    val error: String? = null,
    val unsupportedOnGateway: Boolean = false,
    val session: Int = 0,
    val settingsLoaded: Boolean = false,
    val settingsLoading: Boolean = false,
    val savingSettings: Boolean = false,
    val presets: List<IngestPromptPreset> = emptyList(),
    val availableModels: List<IngestModelOption> = emptyList(),
    val selectedPresetId: String = "first-principles",
    val promptPrefix: String = "",
    val selectedModel: String = "auto",
    val defaultPresetId: String = "first-principles",
    val defaultPromptPrefix: String = "",
    val defaultModel: String = "auto",
    val settingsSavedNotice: Boolean = false,
    val promptSession: Int = 0,
) {
    val canAnalyze: Boolean
        get() = contextText.isNotBlank() || urls.isNotEmpty() || attachments.isNotEmpty()
    val selectedCreateCount: Int
        get() = creates.count { it.selected }
    val selectedUpdateCount: Int
        get() = updates.count { it.selected }
    val canCommit: Boolean
        get() = selectedCreateCount > 0 || selectedUpdateCount > 0
    val dirty: Boolean
        get() = phase != IngestPhase.Done &&
            (contextText.isNotBlank() || urls.isNotEmpty() || attachments.isNotEmpty() || plan != null)
    internal val hasActiveJob: Boolean
        get() = (phase == IngestPhase.Analyzing || phase == IngestPhase.Review || phase == IngestPhase.Committing) &&
            !jobId.isNullOrBlank()
    val isBackgroundActive: Boolean
        get() = mode == CreateMode.Ingest && hasActiveJob
}

enum class KnowledgeErrorKind { MoreNotes, Save, Delete, Upload, Enrich }

/** Something that went wrong in the background, said once in a banner: [why] is the gateway's own reason. */
data class KnowledgeError(val kind: KnowledgeErrorKind, val why: String?)

data class KnowledgeUiState(
    val availability: KnowledgeAvailability = KnowledgeAvailability.Unknown,
    val notes: List<NoteSummary> = emptyList(),
    val total: Int = 0,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    /** Why the list couldn't load, in the gateway's words. */
    val listError: String? = null,
    val query: String = "",
    val tag: String? = null,
    val type: String? = null,
    val sourceId: String? = null,
    val sourceTitle: String? = null,
    val sort: NoteSort = NoteSort.Updated,
    val tags: List<Tag> = emptyList(),
    val types: List<KnowledgeTypeInfo> = emptyList(),
    val open: OpenNote? = null,
    val draft: NoteDraft? = null,
    val ingest: IngestUiState = IngestUiState(),
    val ingestJobs: List<IngestJobSummary> = emptyList(),
    val saving: Boolean = false,
    val uploadingAsset: Boolean = false,
    val enrich: EnrichState = EnrichState(),
    val titleMissing: Boolean = false,
    val confirmDiscard: Boolean = false,
    val confirmDelete: Boolean = false,
    val deleting: Boolean = false,
    val error: KnowledgeError? = null,
    val sessionExpired: Boolean = false,
    /** The page shows the graph of all notes instead of the list. */
    val showGraph: Boolean = false,
    val graph: GraphState = GraphState(),
    val localGraph: LocalGraphState? = null,
) {
    val searching: Boolean get() = query.isNotBlank()
    val filtered: Boolean get() = tag != null || type != null || sourceId != null
    val hasMore: Boolean get() = notes.size < total

    /** Title of every note this screen knows, so `[[slug]]` can read as the note's title. */
    val titles: Map<String, String>
        get() = buildMap {
            for (n in notes) put(n.slug, n.title)
            open?.detail?.let { d ->
                for (n in d.backlinks + d.related) put(n.slug, n.title)
                put(d.note.slug, d.note.title)
            }
        }

    /** Back has something to close: the editor, a confirmation or the open note. */
    val canGoBack: Boolean get() = draft != null || open != null || confirmDelete
}

/**
 * The Knowledge page's state and what it can do: list, search, filter, read, create, edit, delete. Other
 * screens that need notes (a graph, a chat's citations) can build on [state] and [openNote].
 *
 * Every answer is checked against the gateway it was asked of ([epoch] changes with [bind]) and, for the list,
 * against the latest search ([listSeq]), so a late one never lands on what the user has moved on to.
 */
class KnowledgeViewModel(
    private val api: KnowledgeApi,
    private val store: KnowledgeStore,
    /** Whether the gateway connection is up; a drop and a return reloads what's on screen. */
    private val connected: Flow<Boolean> = emptyFlow(),
    private val searchDebounceMs: Long = SEARCH_DEBOUNCE_MS,
    /** Where graph layouts run: off the main thread. */
    private val layoutDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val ingestPollIntervalMs: Long = INGEST_POLL_INTERVAL_MS,
) : ViewModel() {

    private val _state = MutableStateFlow(KnowledgeUiState())
    val state: StateFlow<KnowledgeUiState> = _state.asStateFlow()

    private var gateway: GatewayUrl? = null
    private var boundTo: SavedGateway? = null
    private var epoch = 0
    private var listSeq = 0
    private var noteSeq = 0
    private var enrichSeq = 0
    private var ingestSeq = 0
    private var ingestSettingsSeq = 0
    private var sessions = 0
    private var ingestSessions = 0
    private var ingestPromptSessions = 0
    private var activeIngestUploads = 0
    private var listJob: Job? = null
    private var searchJob: Job? = null
    private var noteJob: Job? = null
    private var tagsJob: Job? = null
    private var enrichJob: Job? = null
    private var ingestJob: Job? = null
    private var ingestPollJob: Job? = null
    private var ingestJobsJob: Job? = null
    private var ingestSettingsJob: Job? = null
    private var graphSeq = 0
    private var localSeq = 0
    private var graphJob: Job? = null
    private var localJob: Job? = null
    private var history = emptyList<String>()

    /** Layouts already made, by gateway and tag (or centre and depth); a reload that finds the same graph reuses them. */
    private val layouts = object : LinkedHashMap<String, Pair<Long, PlacedGraph>>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, PlacedGraph>>): Boolean = size > MAX_LAYOUTS
    }

    init {
        viewModelScope.launch {
            var wasUp: Boolean? = null
            connected.collect { up ->
                if (up && wasUp == false) reload()
                wasUp = up
            }
        }
        viewModelScope.launch {
            store.ingestJobs.collect { map ->
                val url = gateway ?: return@collect
                _state.update { it.copy(ingestJobs = map[url].orEmpty()) }
            }
        }
    }

    /** Points the page at [target]; the same gateway again keeps what's there. Everything of another gateway goes. */
    fun bind(target: SavedGateway) {
        if (boundTo == target) return
        boundTo = target
        gateway = target.gatewayUrl
        epoch++
        listSeq++
        noteSeq++
        enrichSeq++
        ingestSeq++
        ingestSettingsSeq++
        activeIngestUploads = 0
        listJob?.cancel()
        searchJob?.cancel()
        noteJob?.cancel()
        tagsJob?.cancel()
        enrichJob?.cancel()
        ingestJob?.cancel()
        ingestPollJob?.cancel()
        ingestJobsJob?.cancel()
        ingestSettingsJob?.cancel()
        graphJob?.cancel()
        localJob?.cancel()
        graphSeq++
        localSeq++
        history = emptyList()
        _state.value = KnowledgeUiState(
            availability = store.availabilityOf(target.gatewayUrl),
            ingestJobs = store.ingestJobsOf(target.gatewayUrl),
        )
        reload()
    }

    /** Loads the list and the tags again; the note on show and an open editor stay as they are. */
    fun reload() {
        gateway ?: return
        loadList()
        loadTags()
        refreshIngestJobs()
        _state.value.open?.takeIf { _state.value.draft == null }?.let { loadNote(it.slug) }
        if (_state.value.showGraph) loadGraph()
        _state.value.localGraph?.let { loadLocalGraph(it.slug, it.depth) }
        if (_state.value.availability == KnowledgeAvailability.Unknown) checkPlugin()
    }

    private fun refreshIngestJobs() {
        val url = gateway ?: return
        val mine = epoch
        ingestJobsJob?.cancel()
        ingestJobsJob = viewModelScope.launch {
            store.refreshIngestJobs(url)
            if (mine == epoch) _state.update { it.copy(ingestJobs = store.ingestJobsOf(url)) }
        }
    }

    private fun checkPlugin() {
        val url = gateway ?: return
        val mine = epoch
        viewModelScope.launch {
            val found = store.check(url)
            if (mine == epoch) _state.update { it.copy(availability = found) }
        }
    }

    // --- list

    fun setQuery(text: String) {
        if (text == _state.value.query) return
        _state.update { it.copy(query = text) }
        searchJob?.cancel()
        if (text.isBlank()) {
            loadList()
            return
        }
        // The list stays as it is until the user stops typing.
        searchJob = viewModelScope.launch {
            delay(searchDebounceMs)
            loadList()
        }
    }

    fun setTag(tag: String?) {
        if (tag == _state.value.tag) return
        _state.update { it.copy(tag = tag) }
        loadList()
    }

    fun setType(type: String?) {
        if (type == _state.value.type) return
        _state.update { it.copy(type = type) }
        loadList()
    }

    fun filterBySource(sourceId: String?, title: String? = null) {
        val clean = sourceId?.takeIf { it.isNotBlank() }
        val cleanTitle = if (clean != null) title?.takeIf { it.isNotBlank() } else null
        if (clean == _state.value.sourceId && cleanTitle == _state.value.sourceTitle) return
        _state.update { it.copy(sourceId = clean, sourceTitle = cleanTitle) }
        loadList()
    }

    fun clearSourceFilter() = filterBySource(null, null)

    fun setSort(sort: NoteSort) {
        if (sort == _state.value.sort) return
        _state.update { it.copy(sort = sort) }
        loadList()
    }

    fun clearFilters() {
        _state.update { it.copy(tag = null, type = null, sourceId = null, sourceTitle = null) }
        loadList()
    }

    private fun loadList() {
        val url = gateway ?: return
        val mine = epoch
        val seq = ++listSeq
        listJob?.cancel()
        val s = _state.value
        val limit = if (s.sort == NoteSort.Title && s.query.isBlank()) AZ_LIST_LIMIT else KnowledgeApi.PAGE_SIZE
        _state.update { it.copy(loading = true, loadingMore = false, listError = null) }
        listJob = viewModelScope.launch {
            val result = api.listNotes(
                url,
                query = s.query.trim(),
                tag = s.tag,
                type = s.type,
                sort = s.sort,
                limit = limit,
                sourceId = s.sourceId,
            )
            if (mine != epoch || seq != listSeq) return@launch
            when (result) {
                is ApiResult.Success -> _state.update {
                    it.copy(loading = false, notes = result.value.notes, total = result.value.total, listError = null)
                }
                // Every route answers 404 on a gateway without the plugin.
                else -> if (result.isMissing) _state.update { it.copy(availability = KnowledgeAvailability.Missing, loading = false) }
                else failed(result) { why -> copy(loading = false, listError = why) }
            }
        }
    }

    /** The next page of the list, as many as the gateway has. */
    fun loadMore() {
        val url = gateway ?: return
        val s = _state.value
        if (s.loading || s.loadingMore || !s.hasMore) return
        val mine = epoch
        val seq = listSeq
        val limit = if (s.sort == NoteSort.Title && s.query.isBlank()) AZ_LIST_LIMIT else KnowledgeApi.PAGE_SIZE
        _state.update { it.copy(loadingMore = true) }
        viewModelScope.launch {
            val result = api.listNotes(
                url,
                query = s.query.trim(),
                tag = s.tag,
                type = s.type,
                sort = s.sort,
                limit = limit,
                offset = s.notes.size,
                sourceId = s.sourceId,
            )
            if (mine != epoch || seq != listSeq) return@launch
            when (result) {
                is ApiResult.Success -> _state.update { cur ->
                    val known = cur.notes.mapTo(HashSet()) { it.slug }
                    cur.copy(
                        loadingMore = false,
                        notes = cur.notes + result.value.notes.filter { it.slug !in known },
                        total = result.value.total,
                    )
                }
                else -> failed(result) { why -> copy(loadingMore = false, error = KnowledgeError(KnowledgeErrorKind.MoreNotes, why)) }
            }
        }
    }

    private fun loadTags() {
        val url = gateway ?: return
        val mine = epoch
        tagsJob?.cancel()
        tagsJob = viewModelScope.launch {
            val tagsDeferred = async { api.listTags(url) }
            val typesDeferred = async { api.listTypes(url) }
            val tagsResult = tagsDeferred.await()
            val typesResult = typesDeferred.await()
            if (mine != epoch) return@launch
            // The tags and types only help to filter and complete; when they can't load the page still works.
            if (tagsResult is ApiResult.Success) _state.update { it.copy(tags = tagsResult.value.sortedByDescending(Tag::count)) }
            else if (tagsResult is ApiResult.SessionExpired) _state.update { it.copy(sessionExpired = true) }
            if (typesResult is ApiResult.Success) _state.update { it.copy(types = typesResult.value) }
            else if (typesResult is ApiResult.SessionExpired) _state.update { it.copy(sessionExpired = true) }
        }
    }

    /** Registers a custom note type on the gateway and selects it on the active draft if present. */
    fun createType(keyOrLabel: String, onCreated: (String) -> Unit = {}) {
        val url = gateway ?: return
        val label = keyOrLabel.trim()
        if (label.isEmpty()) return
        val key = normalizeTypeKey(label)
        val mine = epoch
        viewModelScope.launch {
            when (val result = api.putType(url, key, label)) {
                is ApiResult.Success -> {
                    if (mine != epoch) return@launch
                    val raw = result.value
                    val resolvedKey = raw.key.ifBlank { key }
                    val resolved = raw.copy(
                        key = resolvedKey,
                        label = raw.label.ifBlank { label },
                    )
                    _state.update { cur ->
                        val updatedTypes = cur.types.filterNot { it.key == resolvedKey } + resolved
                        cur.copy(
                            types = updatedTypes,
                            draft = cur.draft?.copy(type = resolvedKey),
                        )
                    }
                    onCreated(resolvedKey)
                }
                else -> {
                    if (mine != epoch) return@launch
                    failed(result) { why -> copy(error = KnowledgeError(KnowledgeErrorKind.Save, why)) }
                }
            }
        }
    }

    // --- the graph

    /** Switches the page between the list and the graph of all notes. */
    fun showGraph(show: Boolean) {
        if (show == _state.value.showGraph) return
        _state.update { it.copy(showGraph = show) }
        // Notes may have changed since it was last drawn; the layout is reused when the links are the same.
        if (show) loadGraph()
    }

    fun setGraphTag(tag: String?) {
        if (tag == _state.value.graph.tag) return
        // The old graph stays on screen until the new one is placed.
        _state.update { it.copy(graph = it.graph.copy(tag = tag)) }
        loadGraph()
    }

    private fun loadGraph() {
        val url = gateway ?: return
        val mine = epoch
        val seq = ++graphSeq
        graphJob?.cancel()
        val tag = _state.value.graph.tag
        _state.update { it.copy(graph = it.graph.copy(loading = true, error = null)) }
        graphJob = viewModelScope.launch {
            val result = api.graph(url, tag = tag)
            if (mine != epoch || seq != graphSeq) return@launch
            when (result) {
                is ApiResult.Success -> {
                    val placed = place("${url.value}|tag=${tag.orEmpty()}", result.value)
                    if (mine != epoch || seq != graphSeq) return@launch
                    _state.update { it.copy(graph = it.graph.copy(loading = false, placed = placed, error = null)) }
                }
                else -> if (result.isMissing) _state.update { it.copy(availability = KnowledgeAvailability.Missing, graph = it.graph.copy(loading = false)) }
                else failed(result) { why -> copy(graph = graph.copy(loading = false, error = why ?: "")) }
            }
        }
    }

    /** Loads the graph around [slug] for the open note's graph section; the depth chosen last stays. */
    fun loadLocalGraph(slug: String, depth: Int? = null) {
        val url = gateway ?: return
        val mine = epoch
        val seq = ++localSeq
        localJob?.cancel()
        val steps = (depth ?: _state.value.localGraph?.takeIf { it.slug == slug }?.depth ?: 1).coerceIn(1, 3)
        val same = _state.value.localGraph?.takeIf { it.slug == slug }
        _state.update { it.copy(localGraph = LocalGraphState(slug, steps, loading = true, placed = same?.placed)) }
        localJob = viewModelScope.launch {
            val result = api.graph(url, center = slug, depth = steps)
            if (mine != epoch || seq != localSeq) return@launch
            when (result) {
                is ApiResult.Success -> {
                    val placed = place("${url.value}|center=$slug|depth=$steps", result.value)
                    if (mine != epoch || seq != localSeq) return@launch
                    _state.update { it.copy(localGraph = LocalGraphState(slug, steps, loading = false, placed = placed)) }
                }
                else -> if (result.isMissing) _state.update { it.copy(availability = KnowledgeAvailability.Missing, localGraph = it.localGraph?.copy(loading = false)) }
                else failed(result) { why -> copy(localGraph = localGraph?.copy(loading = false, error = why ?: "")) }
            }
        }
    }

    fun setLocalDepth(depth: Int) {
        val current = _state.value.localGraph ?: return
        if (depth == current.depth) return
        loadLocalGraph(current.slug, depth)
    }

    /** The layout for [key]: the one made before when it was of the same graph, else a new one made off the main thread. */
    private suspend fun place(key: String, graph: KnowledgeGraph): PlacedGraph {
        val signature = GraphLayout.signature(graph)
        layouts[key]?.takeIf { it.first == signature }?.let { return it.second }
        val placed = withContext(layoutDispatcher) { GraphLayout.place(graph) }
        layouts[key] = signature to placed
        return placed
    }

    // --- one note

    /** Shows [slug]: from the list, a link in another note or another screen. */
    fun openNote(slug: String, summary: NoteSummary? = null) {
        val current = _state.value.open
        if (current != null && current.slug != slug) history = history + current.slug
        val keepIngest = _state.value.ingest.hasActiveJob
        if (!keepIngest) {
            ingestJob?.cancel()
            ingestPollJob?.cancel()
            ingestSeq++
            activeIngestUploads = 0
        }
        _state.update {
            it.copy(
                open = it.open?.takeIf { o -> o.slug == slug } ?: OpenNote(slug, summary = summary),
                draft = null,
                ingest = if (keepIngest) it.ingest.copy(mode = CreateMode.Ingest) else freshIngestState(it.ingest),
                confirmDelete = false,
            )
        }
        loadNote(slug)
    }

    private fun loadNote(slug: String) {
        val url = gateway ?: return
        val mine = epoch
        val seq = ++noteSeq
        noteJob?.cancel()
        _state.update { it.copy(open = it.open?.copy(loading = true, error = null, missing = false)) }
        noteJob = viewModelScope.launch {
            val result = api.getNote(url, slug)
            if (mine != epoch || seq != noteSeq) return@launch
            when {
                result is ApiResult.Success -> _state.update {
                    it.copy(open = OpenNote(slug, summary = result.value.note.toSummary(), detail = result.value, loading = false))
                }
                result is ApiResult.Failed && result.status == 404 -> _state.update {
                    it.copy(open = OpenNote(slug, summary = it.open?.summary, loading = false, missing = true))
                }
                else -> failed(result) { why -> copy(open = open?.copy(loading = false, error = why ?: "")) }
            }
        }
    }

    fun retryNote() {
        _state.value.open?.let { loadNote(it.slug) }
    }

    /** Back out of whatever is on top: a prompt, the editor, the note (to the one linked from, if any). True when something closed. */
    fun back(): Boolean {
        val s = _state.value
        when {
            s.confirmDelete -> dismissDelete()
            s.confirmDiscard -> _state.update { it.copy(confirmDiscard = false) }
            s.draft != null -> cancelEdit()
            s.open != null -> closeNote()
            else -> return false
        }
        return true
    }

    fun closeNote() {
        val previous = history.lastOrNull()
        noteJob?.cancel()
        noteSeq++
        if (previous != null) {
            history = history.dropLast(1)
            _state.update { it.copy(open = OpenNote(previous, summary = it.notes.firstOrNull { n -> n.slug == previous }), confirmDelete = false) }
            loadNote(previous)
        } else {
            _state.update { it.copy(open = null, confirmDelete = false) }
        }
    }

    /** Closes the open note and clears back-navigation history so the filtered note list is shown immediately. */
    fun closeNoteToList() {
        history = emptyList()
        noteJob?.cancel()
        noteSeq++
        _state.update { it.copy(open = null, confirmDelete = false) }
    }

    // --- writing

    fun startCreate(title: String = "", slug: String? = null) {
        val tag = _state.value.tag
        enrichJob?.cancel()
        enrichSeq++
        val keepIngest = _state.value.ingest.hasActiveJob
        if (!keepIngest) {
            ingestJob?.cancel()
            ingestPollJob?.cancel()
            ingestSeq++
            activeIngestUploads = 0
        }
        _state.update {
            it.copy(
                draft = NoteDraft(title = title, wantedSlug = slug, tags = listOfNotNull(tag), session = ++sessions),
                ingest = if (keepIngest) it.ingest.copy(mode = CreateMode.Manual) else freshIngestState(it.ingest, session = ++ingestSessions),
                titleMissing = false,
                saving = false,
                uploadingAsset = false,
                enrich = EnrichState(),
            )
        }
    }

    fun startEdit() {
        val note = _state.value.open?.detail?.note ?: return
        enrichJob?.cancel()
        enrichSeq++
        val keepIngest = _state.value.ingest.hasActiveJob
        if (!keepIngest) {
            ingestJob?.cancel()
            ingestPollJob?.cancel()
            ingestSeq++
            activeIngestUploads = 0
        }
        _state.update {
            it.copy(
                draft = NoteDraft(
                    slug = note.slug, title = note.title, body = note.body, type = note.type,
                    tags = note.tags, original = note, session = ++sessions,
                ),
                ingest = if (keepIngest) it.ingest.copy(mode = CreateMode.Manual) else freshIngestState(it.ingest),
                titleMissing = false,
                saving = false,
                uploadingAsset = false,
                enrich = EnrichState(),
            )
        }
    }

    fun editDraft(change: (NoteDraft) -> NoteDraft) {
        _state.update { s -> s.draft?.let { s.copy(draft = change(it), titleMissing = false) } ?: s }
    }

    fun setDraftTitle(title: String) = editDraft { it.copy(title = title) }
    fun setDraftBody(body: String) = editDraft { it.copy(body = body) }
    fun setDraftType(type: String) = editDraft { it.copy(type = type) }

    fun addDraftTag(raw: String) {
        val tag = normalizeTag(raw) ?: return
        editDraft { d -> if (d.tags.any { it.equals(tag, ignoreCase = true) }) d else d.copy(tags = d.tags + tag) }
    }

    fun removeDraftTag(tag: String) = editDraft { d -> d.copy(tags = d.tags - tag) }

    /** Uploads an image or attachment for the note editor and invokes [onUploaded] with its embed snippet. */
    fun uploadAsset(
        bytes: ByteArray,
        mime: String,
        filename: String,
        onUploaded: (UploadedKnowledgeAsset) -> Unit,
    ) {
        val url = gateway ?: return
        val mine = epoch
        _state.update { it.copy(uploadingAsset = true, error = null) }
        viewModelScope.launch {
            val result = api.uploadAsset(url, bytes = bytes, filename = filename, mimeType = mime)
            if (mine != epoch) return@launch
            when (result) {
                is ApiResult.Success -> {
                    _state.update { it.copy(uploadingAsset = false) }
                    onUploaded(result.value)
                }
                else -> failed(result) { why ->
                    copy(uploadingAsset = false, error = KnowledgeError(KnowledgeErrorKind.Upload, why))
                }
            }
        }
    }

    fun reportUploadError(message: String) {
        _state.update { it.copy(error = KnowledgeError(KnowledgeErrorKind.Upload, message)) }
    }

    /** Runs Tier-1 retrieval (`synthesize = false`) or Tier-2 AI synthesis (`synthesize = true`) for the active draft. */
    fun requestEnrich(synthesize: Boolean = false) {
        val url = gateway ?: return
        val draft = _state.value.draft ?: return
        if (draft.body.isBlank() && draft.title.isBlank()) return
        val current = _state.value.enrich
        if (current.loading || current.synthesizing) return
        val mine = epoch
        val seq = ++enrichSeq
        enrichJob?.cancel()
        _state.update {
            it.copy(
                enrich = it.enrich.copy(
                    open = true,
                    loading = !synthesize,
                    synthesizing = synthesize,
                    error = null,
                ),
            )
        }
        enrichJob = viewModelScope.launch {
            val result = api.enrich(
                url = url,
                title = draft.title,
                body = draft.body,
                slug = draft.slug,
                synthesize = synthesize,
            )
            if (mine != epoch || seq != enrichSeq) return@launch
            when (result) {
                is ApiResult.Success -> {
                    val incoming = result.value
                    _state.update { cur ->
                        val prev = cur.enrich
                        val merged = if (synthesize && prev.result != null) {
                            KnowledgeEnrichResult(
                                suggestions = incoming.suggestions.ifEmpty { prev.result.suggestions },
                                suggestedTags = incoming.suggestedTags.ifEmpty { prev.result.suggestedTags },
                                enrichmentMarkdown = incoming.enrichmentMarkdown,
                                synthesizedBy = incoming.synthesizedBy,
                            )
                        } else {
                            incoming
                        }
                        val selectedSlugs = if (!synthesize || prev.result == null) {
                            merged.suggestions.take(3).mapTo(linkedSetOf()) { it.slug }
                        } else {
                            prev.selectedSlugs
                        }
                        val selectedTags = if (!synthesize || prev.result == null) {
                            merged.suggestedTags.toSet()
                        } else {
                            prev.selectedTags
                        }
                        cur.copy(
                            enrich = EnrichState(
                                open = true,
                                loading = false,
                                synthesizing = false,
                                result = merged,
                                selectedSlugs = selectedSlugs,
                                selectedTags = selectedTags,
                                error = null,
                            ),
                        )
                    }
                }
                else -> failed(result) { why ->
                    copy(
                        enrich = enrich.copy(loading = false, synthesizing = false, error = why ?: ""),
                        error = KnowledgeError(KnowledgeErrorKind.Enrich, why),
                    )
                }
            }
        }
    }

    fun toggleEnrichNote(slug: String) {
        _state.update { s ->
            val cur = s.enrich.selectedSlugs
            val next = if (slug in cur) cur - slug else cur + slug
            s.copy(enrich = s.enrich.copy(selectedSlugs = next))
        }
    }

    fun toggleEnrichTag(tag: String) {
        _state.update { s ->
            val cur = s.enrich.selectedTags
            val next = if (tag in cur) cur - tag else cur + tag
            s.copy(enrich = s.enrich.copy(selectedTags = next))
        }
    }

    fun dismissEnrich() {
        enrichJob?.cancel()
        enrichSeq++
        _state.update { it.copy(enrich = EnrichState()) }
    }

    /**
     * Non-destructively appends selected related wikilinks to the end of `draft.body` and merges selected tags.
     * Returns the appended Markdown block so the editor's [TextFieldState] can stay synchronized.
     */
    fun appendEnrichLinks(sectionTitle: String = "Related ideas & connections"): String? {
        val s = _state.value
        val draft = s.draft ?: return null
        val res = s.enrich.result ?: return null
        val chosen = res.suggestions.filter { it.slug in s.enrich.selectedSlugs }
        val block = if (chosen.isNotEmpty()) {
            buildString {
                append("## ").append(sectionTitle.trim().ifEmpty { "Related ideas & connections" }).append('\n')
                for (hit in chosen) {
                    val label = hit.title.ifBlank { hit.slug }
                    append("- [[").append(hit.slug).append('|').append(label).append("]]")
                    val snippet = hit.snippet.trim().replace('\n', ' ')
                    if (snippet.isNotBlank()) {
                        val clipped = if (snippet.length > 140) snippet.take(140).trimEnd() + "…" else snippet
                        append(" — ").append(clipped)
                    }
                    append('\n')
                }
            }.trimEnd()
        } else {
            ""
        }
        val mergedTags = mergeDraftTags(draft.tags, s.enrich.selectedTags)
        val nextBody = if (block.isNotEmpty()) appendMarkdownToBody(draft.body, block) else draft.body
        _state.update { cur ->
            cur.copy(
                draft = cur.draft?.copy(body = nextBody, tags = mergedTags),
                enrich = EnrichState(),
            )
        }
        return block.takeIf { it.isNotEmpty() }
    }

    /**
     * Non-destructively appends the synthesized enrichment section to the end of `draft.body` and merges selected tags.
     * Returns the appended Markdown block so the editor's [TextFieldState] can stay synchronized.
     */
    fun appendEnrichSynthesis(): String? {
        val s = _state.value
        val draft = s.draft ?: return null
        val markdown = s.enrich.result?.enrichmentMarkdown?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val mergedTags = mergeDraftTags(draft.tags, s.enrich.selectedTags)
        val nextBody = appendMarkdownToBody(draft.body, markdown)
        _state.update { cur ->
            cur.copy(
                draft = cur.draft?.copy(body = nextBody, tags = mergedTags),
                enrich = EnrichState(),
            )
        }
        return markdown
    }

    /** Asks before throwing away what was typed; an editor with nothing new in it just closes. */
    fun cancelEdit() {
        val s = _state.value
        val draft = s.draft ?: return
        if (s.ingest.isBackgroundActive) {
            _state.update { it.copy(draft = null, confirmDiscard = false, titleMissing = false) }
            return
        }
        val ingestDirty = s.ingest.mode == CreateMode.Ingest && s.ingest.dirty
        if ((draft.dirty || ingestDirty) && !s.saving) _state.update { it.copy(confirmDiscard = true) }
        else discardDraft()
    }

    fun discardDraft() {
        enrichJob?.cancel()
        enrichSeq++
        val keepIngest = _state.value.ingest.hasActiveJob
        if (!keepIngest) {
            ingestJob?.cancel()
            ingestPollJob?.cancel()
            ingestSeq++
            activeIngestUploads = 0
        }
        _state.update {
            it.copy(
                draft = null,
                ingest = if (keepIngest) it.ingest.copy(mode = CreateMode.Ingest) else freshIngestState(it.ingest),
                confirmDiscard = false,
                titleMissing = false,
                saving = false,
                uploadingAsset = false,
                enrich = EnrichState(),
            )
        }
    }

    fun keepEditing() = _state.update { it.copy(confirmDiscard = false) }

    /** Saves the draft; a second tap while it is on its way does nothing. */
    fun save() {
        val url = gateway ?: return
        val s = _state.value
        val draft = s.draft ?: return
        if (s.saving) return
        if (draft.title.isBlank()) {
            _state.update { it.copy(titleMissing = true) }
            return
        }
        val original = draft.original
        val edit = original?.let { diff(it, draft) }
        if (original != null && edit == null) {
            // Nothing changed: back to the note.
            discardDraft()
            return
        }
        val mine = epoch
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            val result = if (original == null) {
                api.createNote(
                    url,
                    NewNote(draft.title.trim(), draft.body, draft.type, draft.tags, slug = draft.wantedSlug),
                )
            } else {
                api.updateNote(url, original.slug, edit!!)
            }
            if (mine != epoch) return@launch
            when (result) {
                is ApiResult.Success -> {
                    val note = result.value
                    val previous = _state.value.open?.takeIf { it.slug == note.slug }?.detail
                    enrichJob?.cancel()
                    enrichSeq++
                    val keepIngest = _state.value.ingest.hasActiveJob
                    if (!keepIngest) {
                        ingestJob?.cancel()
                        ingestPollJob?.cancel()
                        ingestSeq++
                        activeIngestUploads = 0
                    }
                    _state.update {
                        it.copy(
                            draft = null,
                            ingest = if (keepIngest) it.ingest.copy(mode = CreateMode.Ingest) else freshIngestState(it.ingest),
                            saving = false,
                            uploadingAsset = false,
                            enrich = EnrichState(),
                            confirmDiscard = false,
                            open = OpenNote(
                                note.slug,
                                summary = note.toSummary(),
                                detail = NoteDetail(note, previous?.backlinks.orEmpty(), previous?.related.orEmpty()),
                                loading = true,
                            ),
                        )
                    }
                    loadNote(note.slug)
                    _state.value.localGraph?.takeIf { it.slug == note.slug }?.let { loadLocalGraph(it.slug, it.depth) }
                    loadList()
                    loadTags()
                    if (_state.value.showGraph) loadGraph()
                }
                else -> failed(result) { why -> copy(saving = false, error = KnowledgeError(KnowledgeErrorKind.Save, why)) }
            }
        }
    }

    // --- 2-step AI ingest

    fun setCreateMode(mode: CreateMode) {
        if (mode == _state.value.ingest.mode) return
        _state.update { it.copy(ingest = it.ingest.copy(mode = mode)) }
        if (mode == CreateMode.Ingest && !_state.value.ingest.settingsLoaded) {
            loadIngestSettings()
        }
    }

    /** Loads gateway-stored AI Ingest prompt presets, models, and defaults (`GET /ingest/settings`). */
    fun loadIngestSettings(force: Boolean = false) {
        val url = gateway ?: return
        val cur = _state.value.ingest
        if (!force && (cur.settingsLoaded || cur.settingsLoading)) return
        val mine = epoch
        val seq = ++ingestSettingsSeq
        ingestSettingsJob?.cancel()
        _state.update { it.copy(ingest = it.ingest.copy(settingsLoading = true)) }
        ingestSettingsJob = viewModelScope.launch {
            val result = api.getIngestSettings(url)
            if (mine != epoch || seq != ingestSettingsSeq) return@launch
            when {
                result is ApiResult.Success -> {
                    val settings = result.value
                    _state.update { s ->
                        val prev = s.ingest
                        val firstHydrate = !prev.settingsLoaded
                        val resolvedDefaultPreset = settings.defaultPresetId.ifBlank { "first-principles" }
                        val resolvedDefaultModel = settings.defaultModel.ifBlank { "auto" }
                        s.copy(
                            ingest = prev.copy(
                                settingsLoaded = true,
                                settingsLoading = false,
                                presets = settings.presets,
                                availableModels = settings.availableModels,
                                defaultPresetId = resolvedDefaultPreset,
                                defaultPromptPrefix = settings.defaultPromptPrefix,
                                defaultModel = resolvedDefaultModel,
                                selectedPresetId = if (firstHydrate) resolvedDefaultPreset else prev.selectedPresetId,
                                promptPrefix = if (firstHydrate) settings.defaultPromptPrefix else prev.promptPrefix,
                                selectedModel = if (firstHydrate) resolvedDefaultModel else prev.selectedModel,
                                promptSession = if (firstHydrate) ++ingestPromptSessions else prev.promptSession,
                            ),
                        )
                    }
                }
                result is ApiResult.Failed && result.status == 404 -> {
                    _state.update { it.copy(ingest = it.ingest.copy(settingsLoading = false)) }
                }
                result is ApiResult.SessionExpired -> {
                    failed(result) { copy(ingest = ingest.copy(settingsLoading = false)) }
                }
                else -> {
                    _state.update { it.copy(ingest = it.ingest.copy(settingsLoading = false)) }
                }
            }
        }
    }

    /** Applies a loaded prompt preset to the current ingest session and bumps [IngestUiState.promptSession]. */
    fun selectIngestPreset(presetId: String) {
        val preset = _state.value.ingest.presets.firstOrNull { it.id == presetId } ?: return
        _state.update {
            it.copy(
                ingest = it.ingest.copy(
                    selectedPresetId = preset.id,
                    promptPrefix = preset.promptPrefix,
                    settingsSavedNotice = false,
                    promptSession = ++ingestPromptSessions,
                ),
            )
        }
    }

    /** Updates the editable prompt prefix for the current ingest session without bumping [IngestUiState.promptSession]. */
    fun setIngestPromptPrefix(prefix: String) {
        if (prefix == _state.value.ingest.promptPrefix) return
        _state.update {
            it.copy(
                ingest = it.ingest.copy(
                    promptPrefix = prefix,
                    settingsSavedNotice = false,
                ),
            )
        }
    }

    /** Selects the AI model option for the current ingest session (`auto` when blank). */
    fun setIngestModel(modelId: String) {
        val clean = modelId.ifBlank { "auto" }
        if (clean == _state.value.ingest.selectedModel) return
        _state.update {
            it.copy(
                ingest = it.ingest.copy(
                    selectedModel = clean,
                    settingsSavedNotice = false,
                ),
            )
        }
    }

    /** Persists the current preset, prompt prefix, and model as gateway defaults (`PUT /ingest/settings`). */
    fun saveIngestDefaults() {
        val url = gateway ?: return
        val cur = _state.value.ingest
        if (cur.savingSettings) return
        val mine = epoch
        val seq = ++ingestSettingsSeq
        ingestSettingsJob?.cancel()
        val update = IngestSettingsUpdate(
            defaultPresetId = cur.selectedPresetId,
            defaultPromptPrefix = cur.promptPrefix,
            defaultModel = cur.selectedModel,
        )
        _state.update {
            it.copy(
                ingest = it.ingest.copy(
                    settingsLoading = false,
                    savingSettings = true,
                    settingsSavedNotice = false,
                    error = null,
                ),
            )
        }
        ingestSettingsJob = viewModelScope.launch {
            val result = api.updateIngestSettings(url, update)
            if (mine != epoch || seq != ingestSettingsSeq) return@launch
            when (result) {
                is ApiResult.Success -> {
                    val settings = result.value
                    _state.update { s ->
                        s.copy(
                            ingest = s.ingest.copy(
                                settingsLoaded = true,
                                savingSettings = false,
                                presets = settings.presets,
                                availableModels = settings.availableModels,
                                defaultPresetId = settings.defaultPresetId.ifBlank { cur.selectedPresetId },
                                defaultPromptPrefix = settings.defaultPromptPrefix,
                                defaultModel = settings.defaultModel.ifBlank { cur.selectedModel },
                                settingsSavedNotice = true,
                                error = null,
                            ),
                        )
                    }
                }
                else -> failed(result) { why ->
                    copy(ingest = ingest.copy(savingSettings = false, error = why ?: ""))
                }
            }
        }
    }

    /** Creates and persists a new custom prompt preset, selecting it (and optionally setting it as default). */
    fun createCustomIngestPreset(
        name: String,
        description: String,
        promptPrefix: String,
        setAsDefault: Boolean = false,
    ) {
        val url = gateway ?: return
        val cleanName = name.trim()
        val cleanPrefix = promptPrefix.trim()
        if (cleanName.isEmpty() || cleanPrefix.isEmpty()) return
        val cur = _state.value.ingest
        if (cur.savingSettings) return
        val mine = epoch
        val seq = ++ingestSettingsSeq
        ingestSettingsJob?.cancel()
        val presetId = normalizeCustomPresetId(cleanName, cur.presets.mapTo(HashSet()) { it.id })
        val nextCustom = cur.presets.filter { !it.builtIn } + IngestPromptPreset(
            id = presetId,
            name = cleanName,
            description = description.trim(),
            promptPrefix = cleanPrefix,
            builtIn = false,
        )
        val update = IngestSettingsUpdate(
            defaultPresetId = if (setAsDefault) presetId else null,
            defaultPromptPrefix = if (setAsDefault) cleanPrefix else null,
            customPresets = nextCustom,
        )
        _state.update {
            it.copy(
                ingest = it.ingest.copy(
                    settingsLoading = false,
                    savingSettings = true,
                    settingsSavedNotice = false,
                    error = null,
                ),
            )
        }
        ingestSettingsJob = viewModelScope.launch {
            val result = api.updateIngestSettings(url, update)
            if (mine != epoch || seq != ingestSettingsSeq) return@launch
            when (result) {
                is ApiResult.Success -> {
                    var settings = result.value
                    val created = settings.presets.firstOrNull { it.id == presetId }
                        ?: settings.presets.lastOrNull { !it.builtIn && it.name == cleanName }
                        ?: settings.presets.lastOrNull { !it.builtIn }
                    if (setAsDefault && created != null && settings.defaultPresetId != created.id) {
                        val defaultRes = api.updateIngestSettings(
                            url,
                            IngestSettingsUpdate(
                                defaultPresetId = created.id,
                                defaultPromptPrefix = created.promptPrefix,
                            ),
                        )
                        if (mine != epoch || seq != ingestSettingsSeq) return@launch
                        if (defaultRes is ApiResult.Success) {
                            settings = defaultRes.value
                        }
                    }
                    val resolvedId = created?.id ?: presetId
                    val resolvedPrefix = created?.promptPrefix ?: cleanPrefix
                    _state.update { s ->
                        s.copy(
                            ingest = s.ingest.copy(
                                settingsLoaded = true,
                                savingSettings = false,
                                presets = settings.presets,
                                availableModels = settings.availableModels,
                                defaultPresetId = settings.defaultPresetId.ifBlank { s.ingest.defaultPresetId },
                                defaultPromptPrefix = settings.defaultPromptPrefix,
                                defaultModel = settings.defaultModel.ifBlank { s.ingest.defaultModel },
                                selectedPresetId = resolvedId,
                                promptPrefix = resolvedPrefix,
                                settingsSavedNotice = setAsDefault,
                                promptSession = ++ingestPromptSessions,
                                error = null,
                            ),
                        )
                    }
                }
                else -> failed(result) { why ->
                    copy(ingest = ingest.copy(savingSettings = false, error = why ?: ""))
                }
            }
        }
    }

    /** Deletes a custom prompt preset and falls back to a built-in preset if it was active or default. */
    fun deleteCustomIngestPreset(presetId: String) {
        val url = gateway ?: return
        val cur = _state.value.ingest
        if (cur.savingSettings) return
        if (cur.presets.none { it.id == presetId && !it.builtIn }) return
        val mine = epoch
        val seq = ++ingestSettingsSeq
        ingestSettingsJob?.cancel()
        val remaining = cur.presets.filter { !it.builtIn && it.id != presetId }
        val resetDefault = cur.defaultPresetId == presetId
        val fallbackBuiltIn = cur.presets.firstOrNull { it.builtIn && it.id == "first-principles" }
            ?: cur.presets.firstOrNull { it.builtIn }
        val update = IngestSettingsUpdate(
            defaultPresetId = if (resetDefault) (fallbackBuiltIn?.id ?: "first-principles") else cur.defaultPresetId,
            defaultPromptPrefix = if (resetDefault) fallbackBuiltIn?.promptPrefix else null,
            customPresets = remaining,
        )
        _state.update {
            it.copy(
                ingest = it.ingest.copy(
                    settingsLoading = false,
                    savingSettings = true,
                    settingsSavedNotice = false,
                    error = null,
                ),
            )
        }
        ingestSettingsJob = viewModelScope.launch {
            val result = api.updateIngestSettings(url, update)
            if (mine != epoch || seq != ingestSettingsSeq) return@launch
            when (result) {
                is ApiResult.Success -> {
                    val settings = result.value
                    val wasSelected = _state.value.ingest.selectedPresetId == presetId
                    val fallback = settings.presets.firstOrNull { it.builtIn && it.id == settings.defaultPresetId }
                        ?: settings.presets.firstOrNull { it.builtIn }
                        ?: settings.presets.firstOrNull()
                    _state.update { s ->
                        val prev = s.ingest
                        s.copy(
                            ingest = prev.copy(
                                settingsLoaded = true,
                                savingSettings = false,
                                presets = settings.presets,
                                availableModels = settings.availableModels,
                                defaultPresetId = settings.defaultPresetId.ifBlank { "first-principles" },
                                defaultPromptPrefix = settings.defaultPromptPrefix,
                                defaultModel = settings.defaultModel.ifBlank { prev.defaultModel },
                                selectedPresetId = if (wasSelected) (fallback?.id ?: "first-principles") else prev.selectedPresetId,
                                promptPrefix = if (wasSelected) (fallback?.promptPrefix ?: settings.defaultPromptPrefix) else prev.promptPrefix,
                                promptSession = if (wasSelected) ++ingestPromptSessions else prev.promptSession,
                                settingsSavedNotice = false,
                                error = null,
                            ),
                        )
                    }
                }
                else -> failed(result) { why ->
                    copy(ingest = ingest.copy(savingSettings = false, error = why ?: ""))
                }
            }
        }
    }

    fun setIngestContext(text: String) {
        _state.update { it.copy(ingest = it.ingest.copy(contextText = text, error = null)) }
    }

    /** Validates (`http://` or `https://`), trims, deduplicates, and adds [rawUrl] to the ingest URL list. */
    fun addIngestUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        val hasValidScheme = trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        if (!hasValidScheme) return false
        val afterScheme = trimmed.substringAfter("://")
        if (afterScheme.isBlank() || afterScheme.any { it.isWhitespace() }) return false
        if (trimmed in _state.value.ingest.urls) return false
        _state.update { it.copy(ingest = it.ingest.copy(urls = it.ingest.urls + trimmed, error = null)) }
        return true
    }

    fun removeIngestUrl(url: String) {
        _state.update { it.copy(ingest = it.ingest.copy(urls = it.ingest.urls - url)) }
    }

    /** Uploads a file or image via `/assets` and appends it to the ingest attachment list. */
    fun uploadIngestAttachment(bytes: ByteArray, mime: String, filename: String) {
        val url = gateway ?: return
        val mine = epoch
        val session = _state.value.ingest.session
        activeIngestUploads++
        _state.update {
            it.copy(
                ingest = it.ingest.copy(uploadingAttachment = true, error = null),
                error = null,
            )
        }
        viewModelScope.launch {
            val result = api.uploadAsset(url, bytes = bytes, filename = filename, mimeType = mime)
            if (mine != epoch || _state.value.ingest.session != session) return@launch
            activeIngestUploads = maxOf(0, activeIngestUploads - 1)
            val stillUploading = activeIngestUploads > 0
            when (result) {
                is ApiResult.Success -> {
                    val uploaded = result.value
                    val attachment = IngestAttachment(
                        assetId = uploaded.assetId,
                        filename = uploaded.filename.ifBlank { filename },
                        mime = uploaded.mime.ifBlank { mime },
                        sizeBytes = uploaded.sizeBytes,
                        isImage = uploaded.isImage,
                    )
                    _state.update { cur ->
                        val next = cur.ingest.attachments.filterNot { it.assetId == attachment.assetId } + attachment
                        cur.copy(
                            ingest = cur.ingest.copy(
                                attachments = next,
                                uploadingAttachment = stillUploading,
                            ),
                        )
                    }
                }
                else -> failed(result) { why ->
                    copy(
                        ingest = ingest.copy(uploadingAttachment = stillUploading),
                        error = KnowledgeError(KnowledgeErrorKind.Upload, why),
                    )
                }
            }
        }
    }

    fun removeIngestAttachment(assetId: Int) {
        _state.update {
            it.copy(
                ingest = it.ingest.copy(
                    attachments = it.ingest.attachments.filterNot { a -> a.assetId == assetId },
                ),
            )
        }
    }

    fun setIngestLanguage(language: IngestLanguage) {
        _state.update { it.copy(ingest = it.ingest.copy(language = language)) }
    }

    fun setIngestCrossCheck(enabled: Boolean) {
        _state.update { it.copy(ingest = it.ingest.copy(crossCheck = enabled)) }
    }

    fun setIngestWebSearch(enabled: Boolean) {
        _state.update { it.copy(ingest = it.ingest.copy(webSearch = enabled)) }
    }

    /** Starts Step 1 (`POST /ingest/analyze`) and polls until `ready_for_review`, `failed`, or `cancelled`. */
    fun startIngestAnalyze() {
        val url = gateway ?: return
        val cur = _state.value.ingest
        if (!cur.canAnalyze) return
        if (cur.phase == IngestPhase.Analyzing || cur.phase == IngestPhase.Committing) return
        val mine = epoch
        val seq = ++ingestSeq
        ingestJob?.cancel()
        ingestPollJob?.cancel()
        val request = IngestAnalyzeRequest(
            context = cur.contextText.trim(),
            urls = cur.urls,
            assetIds = cur.attachments.map { it.assetId },
            language = cur.language,
            crossCheck = cur.crossCheck,
            webSearch = cur.webSearch,
            promptPrefix = cur.promptPrefix.takeIf { it.isNotBlank() || cur.settingsLoaded },
            model = cur.selectedModel,
        )
        _state.update {
            it.copy(
                ingest = it.ingest.copy(
                    phase = IngestPhase.Analyzing,
                    jobId = null,
                    step = "",
                    progressCurrent = 0,
                    progressTotal = 0,
                    warnings = emptyList(),
                    plan = null,
                    creates = emptyList(),
                    updates = emptyList(),
                    pruned = emptyList(),
                    approvedNewTags = emptySet(),
                    result = null,
                    error = null,
                    unsupportedOnGateway = false,
                ),
            )
        }
        ingestJob = viewModelScope.launch {
            val result = api.startIngestAnalyze(url, request)
            if (mine != epoch || seq != ingestSeq) return@launch
            when {
                result is ApiResult.Success -> {
                    val job = result.value
                    val terminal = applyAnalyzeSnapshot(url, job)
                    if (!terminal) {
                        val resolvedId = job.jobId.ifBlank { _state.value.ingest.jobId.orEmpty() }
                        if (resolvedId.isBlank()) {
                            _state.update {
                                it.copy(
                                    ingest = it.ingest.copy(
                                        phase = IngestPhase.Input,
                                        error = "Gateway did not return an ingest job id.",
                                    ),
                                )
                            }
                        } else {
                            pollAnalyzeJob(url, mine, seq, resolvedId)
                        }
                    }
                }
                result is ApiResult.Failed && result.status == 404 -> _state.update {
                    it.copy(
                        ingest = it.ingest.copy(
                            phase = IngestPhase.Input,
                            unsupportedOnGateway = true,
                            error = null,
                        ),
                    )
                }
                else -> failed(result) { why ->
                    copy(ingest = ingest.copy(phase = IngestPhase.Input, error = why ?: ""))
                }
            }
        }
    }

    private fun pollAnalyzeJob(url: GatewayUrl, mine: Int, seq: Int, jobId: String) {
        ingestPollJob?.cancel()
        ingestPollJob = viewModelScope.launch {
            while (mine == epoch && seq == ingestSeq) {
                delay(ingestPollIntervalMs)
                if (mine != epoch || seq != ingestSeq) return@launch
                when (val res = api.getIngestJob(url, jobId)) {
                    is ApiResult.Success -> {
                        if (applyAnalyzeSnapshot(url, res.value, fallbackJobId = jobId)) return@launch
                    }
                    else -> {
                        if (res.isMissing) store.removeIngestJob(url, jobId)
                        failed(res) { why ->
                            copy(ingest = ingest.copy(phase = IngestPhase.Input, error = why ?: ""))
                        }
                        return@launch
                    }
                }
            }
        }
    }

    /** Applies a Step-1 job snapshot; returns true when polling should stop. */
    private fun applyAnalyzeSnapshot(url: GatewayUrl, job: IngestJob, fallbackJobId: String = ""): Boolean {
        val resolvedId = job.jobId.ifBlank { fallbackJobId }.ifBlank { _state.value.ingest.jobId.orEmpty() }
        val normalizedJob = if (job.jobId.isBlank() && resolvedId.isNotBlank()) job.copy(jobId = resolvedId) else job
        return when (job.status) {
            "ready_for_review" -> {
                val plan = job.plan
                if (plan == null) {
                    val err = job.error ?: "Empty ingest plan."
                    if (resolvedId.isNotBlank()) {
                        store.syncIngestJob(
                            url,
                            normalizedJob.copy(status = "failed", error = err)
                                .toSummary(ingestFallbackTitle(url, resolvedId)),
                        )
                    }
                    _state.update {
                        it.copy(
                            ingest = it.ingest.copy(
                                phase = IngestPhase.Input,
                                jobId = resolvedId.ifBlank { it.ingest.jobId },
                                step = job.step,
                                warnings = job.warnings,
                                error = err,
                            ),
                        )
                    }
                } else {
                    if (resolvedId.isNotBlank()) {
                        store.syncIngestJob(url, normalizedJob.toSummary(ingestFallbackTitle(url, resolvedId)))
                    }
                    val defaultTags = plan.suggestedNewTags
                        .map { it.name }
                        .filter { it.isNotBlank() }
                        .toSet()
                    _state.update {
                        it.copy(
                            ingest = it.ingest.copy(
                                phase = IngestPhase.Review,
                                jobId = resolvedId.ifBlank { it.ingest.jobId },
                                step = job.step,
                                progressCurrent = job.progressCurrent,
                                progressTotal = job.progressTotal,
                                warnings = job.warnings,
                                plan = plan,
                                creates = plan.creates,
                                updates = plan.updates,
                                pruned = plan.pruned,
                                approvedNewTags = defaultTags,
                                error = null,
                            ),
                        )
                    }
                }
                true
            }
            "failed" -> {
                val err = job.error ?: "Ingest analysis failed."
                if (resolvedId.isNotBlank()) {
                    store.syncIngestJob(
                        url,
                        normalizedJob.copy(error = err).toSummary(ingestFallbackTitle(url, resolvedId)),
                    )
                }
                _state.update {
                    it.copy(
                        ingest = it.ingest.copy(
                            phase = IngestPhase.Input,
                            jobId = resolvedId.ifBlank { it.ingest.jobId },
                            step = job.step,
                            warnings = job.warnings,
                            error = err,
                        ),
                    )
                }
                true
            }
            "cancelled" -> {
                if (resolvedId.isNotBlank()) {
                    store.syncIngestJob(url, normalizedJob.toSummary(ingestFallbackTitle(url, resolvedId)))
                }
                _state.update {
                    it.copy(
                        ingest = it.ingest.copy(
                            phase = IngestPhase.Input,
                            jobId = null,
                            step = "",
                            error = null,
                        ),
                    )
                }
                true
            }
            else -> {
                if (resolvedId.isNotBlank()) {
                    store.syncIngestJob(url, normalizedJob.toSummary(ingestFallbackTitle(url, resolvedId)))
                }
                _state.update {
                    it.copy(
                        ingest = it.ingest.copy(
                            phase = IngestPhase.Analyzing,
                            jobId = resolvedId.ifBlank { it.ingest.jobId },
                            step = job.step,
                            progressCurrent = job.progressCurrent,
                            progressTotal = job.progressTotal,
                            warnings = job.warnings,
                        ),
                    )
                }
                false
            }
        }
    }

    fun toggleIngestCreate(id: String) {
        _state.update { s ->
            s.copy(
                ingest = s.ingest.copy(
                    creates = s.ingest.creates.map { if (it.id == id) it.copy(selected = !it.selected) else it },
                ),
            )
        }
    }

    fun toggleIngestUpdate(id: String) {
        _state.update { s ->
            s.copy(
                ingest = s.ingest.copy(
                    updates = s.ingest.updates.map { if (it.id == id) it.copy(selected = !it.selected) else it },
                ),
            )
        }
    }

    fun toggleIngestNewTag(tagName: String) {
        _state.update { s ->
            val cur = s.ingest.approvedNewTags
            val next = if (tagName in cur) cur - tagName else cur + tagName
            s.copy(ingest = s.ingest.copy(approvedNewTags = next))
        }
    }

    /** Moves a pruned candidate back into [IngestUiState.creates] with `selected = true`. */
    fun restorePrunedCandidate(id: String) {
        _state.update { s ->
            val candidate = s.ingest.pruned.firstOrNull { it.id == id } ?: return@update s
            val restored = IngestCreateCandidate(
                id = candidate.id,
                title = candidate.title,
                type = candidate.type,
                tags = candidate.tags,
                selected = true,
            )
            val nextCreates = if (s.ingest.creates.any { it.id == candidate.id }) {
                s.ingest.creates.map { if (it.id == candidate.id) it.copy(selected = true) else it }
            } else {
                s.ingest.creates + restored
            }
            s.copy(
                ingest = s.ingest.copy(
                    pruned = s.ingest.pruned.filterNot { it.id == id },
                    creates = nextCreates,
                ),
            )
        }
    }

    /** Returns from Review to Input while preserving context, URLs, attachments, and options. */
    fun returnToIngestInput() {
        ingestSeq++
        ingestJob?.cancel()
        ingestPollJob?.cancel()
        _state.update { s ->
            s.copy(
                ingest = s.ingest.copy(
                    phase = IngestPhase.Input,
                    step = "",
                    progressCurrent = 0,
                    progressTotal = 0,
                    plan = null,
                    creates = emptyList(),
                    updates = emptyList(),
                    pruned = emptyList(),
                    approvedNewTags = emptySet(),
                    result = null,
                    error = null,
                ),
            )
        }
    }

    /** Starts Step 2 (`POST /ingest/jobs/{jobId}/commit`) and polls until `completed`, `failed`, or `cancelled`. */
    fun commitIngest() {
        val url = gateway ?: return
        val cur = _state.value.ingest
        val jobId = cur.jobId?.takeIf { it.isNotBlank() } ?: return
        if (cur.phase != IngestPhase.Review || !cur.canCommit) return
        val mine = epoch
        val seq = ++ingestSeq
        ingestJob?.cancel()
        ingestPollJob?.cancel()

        val suggestedNewLower = cur.plan?.suggestedNewTags
            ?.mapTo(HashSet()) { it.name.lowercase() }
            .orEmpty()
        val approvedLower = cur.approvedNewTags.mapTo(HashSet()) { it.lowercase() }

        val approvedCreates = cur.creates
            .filter { it.selected }
            .map { c ->
                val candidateNewLower = suggestedNewLower + c.newTags.map { it.lowercase() }
                val seen = HashSet<String>()
                val filteredTags = (c.tags + c.newTags).filter { tag ->
                    val lower = tag.lowercase()
                    val allowed = lower !in candidateNewLower || lower in approvedLower
                    allowed && seen.add(lower)
                }
                IngestApprovedCreate(
                    id = c.id,
                    title = c.title,
                    type = c.type,
                    tags = filteredTags,
                    provenance = c.provenance,
                    summary = c.summary,
                    hasMermaid = c.hasMermaid,
                )
            }
        val approvedUpdates = cur.updates
            .filter { it.selected }
            .map { u ->
                IngestApprovedUpdate(
                    id = u.id,
                    slug = u.slug,
                    changeSummary = u.changeSummary,
                    hasContradiction = u.hasContradiction,
                    contradictionDetail = u.contradictionDetail,
                )
            }
        val approvedNewTagProposals = cur.plan?.suggestedNewTags
            .orEmpty()
            .filter { it.name in cur.approvedNewTags }

        val request = IngestCommitRequest(
            language = cur.language,
            creates = approvedCreates,
            updates = approvedUpdates,
            newTags = approvedNewTagProposals,
        )

        val totalCommitItems = approvedCreates.size + approvedUpdates.size
        _state.update {
            it.copy(
                ingest = it.ingest.copy(
                    phase = IngestPhase.Committing,
                    step = "",
                    progressCurrent = 0,
                    progressTotal = totalCommitItems,
                    error = null,
                ),
            )
        }
        store.syncIngestJob(
            url,
            IngestJobSummary(
                jobId = jobId,
                status = "committing",
                step = "",
                progressCurrent = 0,
                progressTotal = totalCommitItems,
                language = cur.language.key,
                title = ingestFallbackTitle(url, jobId),
            ),
        )
        ingestJob = viewModelScope.launch {
            val res = api.commitIngestJob(url, jobId, request)
            if (mine != epoch || seq != ingestSeq) return@launch
            when (res) {
                is ApiResult.Success -> {
                    val job = res.value
                    val terminal = applyCommitSnapshot(url, job, fallbackJobId = jobId)
                    if (!terminal) {
                        pollCommitJob(url, mine, seq, job.jobId.ifBlank { jobId })
                    }
                }
                else -> {
                    if (res.isMissing) {
                        store.removeIngestJob(url, jobId)
                    } else if (cur.plan != null) {
                        store.syncIngestJob(
                            url,
                            IngestJobSummary(
                                jobId = jobId,
                                status = "ready_for_review",
                                step = cur.step,
                                progressCurrent = cur.progressCurrent,
                                progressTotal = cur.progressTotal,
                                language = cur.language.key,
                                title = ingestFallbackTitle(url, jobId),
                            ),
                        )
                    }
                    failed(res) { why ->
                        copy(ingest = ingest.copy(phase = IngestPhase.Review, error = why ?: ""))
                    }
                }
            }
        }
    }

    private fun pollCommitJob(url: GatewayUrl, mine: Int, seq: Int, jobId: String) {
        ingestPollJob?.cancel()
        ingestPollJob = viewModelScope.launch {
            while (mine == epoch && seq == ingestSeq) {
                delay(ingestPollIntervalMs)
                if (mine != epoch || seq != ingestSeq) return@launch
                when (val res = api.getIngestJob(url, jobId)) {
                    is ApiResult.Success -> {
                        if (applyCommitSnapshot(url, res.value, fallbackJobId = jobId)) return@launch
                    }
                    else -> {
                        if (res.isMissing) store.removeIngestJob(url, jobId)
                        failed(res) { why ->
                            copy(ingest = ingest.copy(phase = IngestPhase.Review, error = why ?: ""))
                        }
                        return@launch
                    }
                }
            }
        }
    }

    /** Applies a Step-2 job snapshot; returns true when polling should stop. */
    private fun applyCommitSnapshot(url: GatewayUrl, job: IngestJob, fallbackJobId: String = ""): Boolean {
        val resolvedId = job.jobId.ifBlank { fallbackJobId }.ifBlank { _state.value.ingest.jobId.orEmpty() }
        val normalizedJob = if (job.jobId.isBlank() && resolvedId.isNotBlank()) job.copy(jobId = resolvedId) else job
        return when (job.status) {
            "completed" -> {
                if (resolvedId.isNotBlank()) {
                    store.syncIngestJob(url, normalizedJob.toSummary(ingestFallbackTitle(url, resolvedId)))
                }
                _state.update {
                    it.copy(
                        ingest = it.ingest.copy(
                            phase = IngestPhase.Done,
                            jobId = resolvedId.ifBlank { it.ingest.jobId },
                            step = job.step,
                            progressCurrent = job.progressCurrent,
                            progressTotal = job.progressTotal,
                            warnings = job.warnings,
                            result = job.result ?: IngestCommitResult(),
                            error = null,
                        ),
                    )
                }
                loadList()
                loadTags()
                if (_state.value.showGraph) loadGraph()
                true
            }
            "failed" -> {
                val err = job.error ?: "Ingest commit failed."
                if (resolvedId.isNotBlank()) {
                    store.syncIngestJob(
                        url,
                        normalizedJob.copy(error = err).toSummary(ingestFallbackTitle(url, resolvedId)),
                    )
                }
                _state.update {
                    val fallbackPlan = it.ingest.plan ?: job.plan
                    val nextPhase = if (fallbackPlan != null) IngestPhase.Review else IngestPhase.Input
                    val defaultTags = if (it.ingest.plan == null && fallbackPlan != null) {
                        fallbackPlan.suggestedNewTags.map { t -> t.name }.filter { n -> n.isNotBlank() }.toSet()
                    } else {
                        it.ingest.approvedNewTags
                    }
                    it.copy(
                        ingest = it.ingest.copy(
                            phase = nextPhase,
                            plan = fallbackPlan,
                            creates = if (it.ingest.plan == null && fallbackPlan != null) fallbackPlan.creates else it.ingest.creates,
                            updates = if (it.ingest.plan == null && fallbackPlan != null) fallbackPlan.updates else it.ingest.updates,
                            pruned = if (it.ingest.plan == null && fallbackPlan != null) fallbackPlan.pruned else it.ingest.pruned,
                            approvedNewTags = defaultTags,
                            step = job.step,
                            warnings = job.warnings,
                            error = err,
                        ),
                    )
                }
                true
            }
            "cancelled" -> {
                if (resolvedId.isNotBlank()) {
                    store.syncIngestJob(url, normalizedJob.toSummary(ingestFallbackTitle(url, resolvedId)))
                }
                _state.update {
                    val fallbackPlan = it.ingest.plan ?: job.plan
                    val nextPhase = if (fallbackPlan != null) IngestPhase.Review else IngestPhase.Input
                    it.copy(
                        ingest = it.ingest.copy(
                            phase = nextPhase,
                            plan = fallbackPlan,
                            step = "",
                            error = null,
                        ),
                    )
                }
                true
            }
            else -> {
                if (resolvedId.isNotBlank()) {
                    store.syncIngestJob(url, normalizedJob.toSummary(ingestFallbackTitle(url, resolvedId)))
                }
                _state.update {
                    val fallbackPlan = it.ingest.plan ?: job.plan
                    val defaultTags = if (it.ingest.plan == null && fallbackPlan != null) {
                        fallbackPlan.suggestedNewTags.map { t -> t.name }.filter { n -> n.isNotBlank() }.toSet()
                    } else {
                        it.ingest.approvedNewTags
                    }
                    it.copy(
                        ingest = it.ingest.copy(
                            phase = IngestPhase.Committing,
                            jobId = resolvedId.ifBlank { it.ingest.jobId },
                            plan = fallbackPlan,
                            creates = if (it.ingest.plan == null && fallbackPlan != null) fallbackPlan.creates else it.ingest.creates,
                            updates = if (it.ingest.plan == null && fallbackPlan != null) fallbackPlan.updates else it.ingest.updates,
                            pruned = if (it.ingest.plan == null && fallbackPlan != null) fallbackPlan.pruned else it.ingest.pruned,
                            approvedNewTags = defaultTags,
                            step = job.step,
                            progressCurrent = job.progressCurrent,
                            progressTotal = job.progressTotal,
                            warnings = job.warnings,
                        ),
                    )
                }
                false
            }
        }
    }

    /** Cancels active ingest polling and sends best-effort `DELETE /ingest/jobs/{jobId}` when a job is active. */
    fun cancelIngest() {
        val url = gateway
        val cur = _state.value.ingest
        val activeJobId = cur.jobId?.takeIf { it.isNotBlank() }
        val returnPhase = if (cur.phase == IngestPhase.Committing && cur.plan != null) {
            IngestPhase.Review
        } else {
            IngestPhase.Input
        }
        ingestSeq++
        ingestJob?.cancel()
        ingestPollJob?.cancel()
        _state.update {
            it.copy(
                ingest = it.ingest.copy(
                    phase = returnPhase,
                    jobId = if (returnPhase == IngestPhase.Review) cur.jobId else null,
                    step = "",
                    error = null,
                ),
            )
        }
        if (url != null && activeJobId != null) {
            store.removeIngestJob(url, activeJobId)
            viewModelScope.launch {
                api.cancelIngestJob(url, activeJobId)
            }
        }
    }

    /** Brings a minimized in-memory ingest job back to front or fetches and resumes a server-side job by [jobId]. */
    fun resumeIngestJob(jobId: String) {
        val cleanId = jobId.trim()
        if (cleanId.isEmpty()) return
        val url = gateway ?: return
        val cur = _state.value
        val existing = cur.ingest
        val canBringToFront = existing.jobId == cleanId && (
            (existing.phase == IngestPhase.Review && existing.plan != null) ||
                existing.phase == IngestPhase.Analyzing ||
                existing.phase == IngestPhase.Committing
            )
        if (canBringToFront) {
            if (cur.draft?.original != null) {
                enrichJob?.cancel()
                enrichSeq++
            }
            _state.update { s ->
                s.copy(
                    draft = s.draft?.takeIf { it.original == null } ?: NoteDraft(session = ++sessions),
                    ingest = s.ingest.copy(mode = CreateMode.Ingest),
                    confirmDiscard = false,
                    titleMissing = false,
                    enrich = if (s.draft?.original != null) EnrichState() else s.enrich,
                )
            }
            return
        }

        val mine = epoch
        val seq = ++ingestSeq
        ingestJob?.cancel()
        ingestPollJob?.cancel()
        enrichJob?.cancel()
        enrichSeq++
        activeIngestUploads = 0
        val cached = store.ingestJobsOf(url).firstOrNull { it.jobId == cleanId }
        _state.update { s ->
            s.copy(
                draft = s.draft?.takeIf { it.original == null } ?: NoteDraft(session = ++sessions),
                ingest = freshIngestState(
                    s.ingest,
                    mode = CreateMode.Ingest,
                    language = cached?.language?.takeIf { it.isNotBlank() }?.let { IngestLanguage.of(it) } ?: s.ingest.language,
                    crossCheck = s.ingest.crossCheck,
                    webSearch = s.ingest.webSearch,
                    session = ++ingestSessions,
                ).copy(
                    phase = IngestPhase.Analyzing,
                    jobId = cleanId,
                    step = cached?.step.orEmpty(),
                    progressCurrent = cached?.progressCurrent ?: 0,
                    progressTotal = cached?.progressTotal ?: 0,
                    error = null,
                ),
                confirmDiscard = false,
                titleMissing = false,
                saving = false,
                uploadingAsset = false,
                enrich = EnrichState(),
            )
        }
        ingestJob = viewModelScope.launch {
            val res = api.getIngestJob(url, cleanId)
            if (mine != epoch || seq != ingestSeq) return@launch
            when {
                res is ApiResult.Success -> {
                    val job = res.value
                    if (job.language.isNotBlank()) {
                        _state.update { it.copy(ingest = it.ingest.copy(language = IngestLanguage.of(job.language))) }
                    }
                    when (job.status) {
                        "committing" -> {
                            val terminal = applyCommitSnapshot(url, job, fallbackJobId = cleanId)
                            if (!terminal) {
                                pollCommitJob(url, mine, seq, job.jobId.ifBlank { cleanId })
                            }
                        }
                        "completed" -> {
                            applyCommitSnapshot(url, job, fallbackJobId = cleanId)
                        }
                        else -> {
                            val terminal = applyAnalyzeSnapshot(url, job, fallbackJobId = cleanId)
                            if (!terminal) {
                                pollAnalyzeJob(url, mine, seq, job.jobId.ifBlank { cleanId })
                            }
                        }
                    }
                }
                res is ApiResult.Failed && res.status == 404 -> {
                    store.removeIngestJob(url, cleanId)
                    failed(res) { why ->
                        copy(ingest = ingest.copy(phase = IngestPhase.Input, jobId = null, error = why ?: ""))
                    }
                }
                else -> {
                    failed(res) { why ->
                        copy(ingest = ingest.copy(phase = IngestPhase.Input, error = why ?: ""))
                    }
                }
            }
        }
    }

    /** Dismisses an ingest job from the active list, cancels it on the gateway, and resets local state if it matches. */
    fun dismissIngestJob(jobId: String) {
        val cleanId = jobId.trim()
        if (cleanId.isEmpty()) return
        val url = gateway ?: return
        store.removeIngestJob(url, cleanId)
        val remaining = store.ingestJobsOf(url)
        if (_state.value.ingest.jobId == cleanId) {
            ingestSeq++
            ingestJob?.cancel()
            ingestPollJob?.cancel()
            activeIngestUploads = 0
            _state.update { s ->
                s.copy(
                    ingestJobs = remaining,
                    ingest = freshIngestState(
                        s.ingest,
                        mode = s.ingest.mode,
                        language = s.ingest.language,
                        crossCheck = s.ingest.crossCheck,
                        webSearch = s.ingest.webSearch,
                        session = ++ingestSessions,
                    ),
                )
            }
        } else {
            _state.update { it.copy(ingestJobs = remaining) }
        }
        viewModelScope.launch {
            api.cancelIngestJob(url, cleanId)
        }
    }

    private fun IngestJob.toSummary(fallbackTitle: String): IngestJobSummary = IngestJobSummary(
        jobId = jobId,
        status = status,
        step = step,
        progressCurrent = progressCurrent,
        progressTotal = progressTotal,
        language = language,
        title = plan?.sourceTitle?.takeIf { it.isNotBlank() }
            ?: result?.sourceTitle?.takeIf { it.isNotBlank() }
            ?: fallbackTitle,
        error = error,
    )

    private fun ingestFallbackTitle(url: GatewayUrl, jobId: String): String {
        val cur = _state.value.ingest
        return cur.plan?.sourceTitle?.takeIf { it.isNotBlank() }
            ?: store.ingestJobsOf(url).firstOrNull { it.jobId == jobId }?.title?.takeIf { it.isNotBlank() }
            ?: cur.urls.firstOrNull()?.takeIf { it.isNotBlank() }
            ?: cur.attachments.firstOrNull()?.filename?.takeIf { it.isNotBlank() }
            ?: cur.contextText.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(60).orEmpty()
    }

    /** Resets the ingest flow to a fresh Input session while keeping the selected language, options, and cached settings. */
    fun resetIngestForNew() {
        ingestSeq++
        ingestJob?.cancel()
        ingestPollJob?.cancel()
        activeIngestUploads = 0
        _state.update { s ->
            val cur = s.ingest
            s.copy(
                ingest = freshIngestState(
                    cur,
                    mode = CreateMode.Ingest,
                    language = cur.language,
                    crossCheck = cur.crossCheck,
                    webSearch = cur.webSearch,
                    session = ++ingestSessions,
                ),
            )
        }
    }

    /** Creates a clean [IngestUiState] while preserving cached gateway settings and resetting active selections to defaults. */
    private fun freshIngestState(
        cur: IngestUiState,
        mode: CreateMode = CreateMode.Manual,
        language: IngestLanguage = IngestLanguage.Vi,
        crossCheck: Boolean = true,
        webSearch: Boolean = true,
        session: Int = cur.session,
    ): IngestUiState = IngestUiState(
        mode = mode,
        language = language,
        crossCheck = crossCheck,
        webSearch = webSearch,
        session = session,
        settingsLoaded = cur.settingsLoaded,
        settingsLoading = cur.settingsLoading,
        presets = cur.presets,
        availableModels = cur.availableModels,
        selectedPresetId = cur.defaultPresetId,
        promptPrefix = cur.defaultPromptPrefix,
        selectedModel = cur.defaultModel,
        defaultPresetId = cur.defaultPresetId,
        defaultPromptPrefix = cur.defaultPromptPrefix,
        defaultModel = cur.defaultModel,
        settingsSavedNotice = false,
        promptSession = ++ingestPromptSessions,
    )

    // --- delete

    fun askDelete() {
        if (_state.value.open?.detail != null) _state.update { it.copy(confirmDelete = true) }
    }

    fun dismissDelete() = _state.update { it.copy(confirmDelete = false) }

    /** Deletes the open note after the user said yes; a second tap does nothing. */
    fun confirmDelete() {
        val url = gateway ?: return
        val s = _state.value
        val slug = s.open?.slug ?: return
        if (s.deleting) return
        val mine = epoch
        _state.update { it.copy(deleting = true, confirmDelete = false, error = null) }
        viewModelScope.launch {
            val result = api.deleteNote(url, slug)
            if (mine != epoch) return@launch
            when (result) {
                is ApiResult.Success -> {
                    history = history.filterNot { it == slug }
                    noteJob?.cancel()
                    noteSeq++
                    _state.update {
                        it.copy(
                            deleting = false,
                            open = null,
                            notes = it.notes.filterNot { n -> n.slug == slug },
                            total = maxOf(0, it.total - 1),
                        )
                    }
                    // A note it was linked from may be left with a dead link; and the tag counts changed.
                    loadTags()
                    if (_state.value.showGraph) loadGraph()
                    history.lastOrNull()?.let { previous ->
                        history = history.dropLast(1)
                        openNote(previous)
                    }
                }
                else -> failed(result) { why -> copy(deleting = false, error = KnowledgeError(KnowledgeErrorKind.Delete, why)) }
            }
        }
    }

    fun dismissError() = _state.update { it.copy(error = null) }

    fun consumeSessionExpired() = _state.update { it.copy(sessionExpired = false) }

    /** One place for what a failed call does: an expired sign-in, or [show]. */
    private fun failed(result: ApiResult<*>, show: KnowledgeUiState.(why: String?) -> KnowledgeUiState) {
        when {
            result is ApiResult.SessionExpired -> _state.update {
                val nextIngestPhase = when (it.ingest.phase) {
                    IngestPhase.Analyzing -> IngestPhase.Input
                    IngestPhase.Committing -> IngestPhase.Review
                    else -> it.ingest.phase
                }
                it.copy(
                    sessionExpired = true,
                    loading = false,
                    loadingMore = false,
                    saving = false,
                    deleting = false,
                    uploadingAsset = false,
                    enrich = it.enrich.copy(loading = false, synthesizing = false),
                    ingest = it.ingest.copy(
                        phase = nextIngestPhase,
                        uploadingAttachment = false,
                        settingsLoading = false,
                        savingSettings = false,
                    ),
                )
            }
            else -> _state.update { it.show(result.errorMessage) }
        }
    }

    companion object {
        const val SEARCH_DEBOUNCE_MS = 300L
        const val INGEST_POLL_INTERVAL_MS = 1_500L
        private const val MAX_LAYOUTS = 12
        private const val AZ_LIST_LIMIT = 500
    }
}

/** A tag as typed: no `#`, no stray spaces; null when nothing is left. */
internal fun normalizeTag(raw: String): String? =
    raw.trim().trimStart('#').trim().split(Regex("\\s+")).joinToString("-").lowercase().takeIf { it.isNotEmpty() }

/** Normalizes a user-entered type name or key into a slug-safe `kn_types` key. */
internal fun normalizeTypeKey(raw: String): String {
    val folded = foldForAlphaSort(raw.trim())
    val slug = folded.replace(Regex("[^a-z0-9]+"), "-").trim('-')
    return slug.ifBlank { "custom-type" }
}

/** Normalizes a user-entered custom preset name into a unique `custom-...` kebab-case identifier. */
internal fun normalizeCustomPresetId(name: String, existingIds: Set<String> = emptySet()): String {
    val folded = foldForAlphaSort(name.trim())
    val slug = folded.replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "preset" }
    val base = if (slug.startsWith("custom-")) slug else "custom-$slug"
    if (base !in existingIds) return base
    var suffix = 2
    while ("$base-$suffix" in existingIds) suffix++
    return "$base-$suffix"
}

/** Ordered list of note type keys: built-in types first, then custom gateway types (deduplicated). */
internal fun allTypeKeys(customTypes: List<KnowledgeTypeInfo>, activeType: String? = null): List<String> = buildList {
    val seen = HashSet<String>()
    for (builtIn in NoteType.entries) {
        if (seen.add(builtIn.key)) add(builtIn.key)
    }
    for (custom in customTypes) {
        val key = custom.key.trim()
        if (key.isNotEmpty() && seen.add(key)) add(key)
    }
    val extra = activeType?.trim()?.takeIf { it.isNotEmpty() }
    if (extra != null && seen.add(extra)) add(extra)
}

/** Merges [selectedTags] into [existing] while normalizing and avoiding case-insensitive duplicates. */
private fun mergeDraftTags(existing: List<String>, selectedTags: Set<String>): List<String> {
    if (selectedTags.isEmpty()) return existing
    val seen = existing.mapTo(HashSet()) { it.lowercase() }
    val added = ArrayList<String>()
    for (raw in selectedTags) {
        val normalized = normalizeTag(raw) ?: continue
        if (seen.add(normalized.lowercase())) added += normalized
    }
    return if (added.isEmpty()) existing else existing + added
}

/** Appends [addition] to the end of [existingBody] without modifying or overwriting existing text. */
internal fun appendMarkdownToBody(existingBody: String, addition: String): String {
    val clean = addition.trim()
    if (clean.isEmpty()) return existingBody
    val sep = when {
        existingBody.isBlank() -> ""
        existingBody.endsWith("\n\n") -> ""
        existingBody.endsWith("\n") -> "\n"
        else -> "\n\n"
    }
    return "$existingBody$sep$clean\n"
}

/** Folds a Vietnamese or Latin accented character to its ASCII base letter; other characters stay as-is. */
internal fun foldVietnameseChar(c: Char): Char = when (c) {
    'À', 'Á', 'Â', 'Ã', 'Ă', 'Ạ', 'Ả', 'Ấ', 'Ầ', 'Ẩ', 'Ẫ', 'Ậ', 'Ắ', 'Ằ', 'Ẳ', 'Ẵ', 'Ặ', 'Ä', 'Å' -> 'A'
    'à', 'á', 'â', 'ã', 'ă', 'ạ', 'ả', 'ấ', 'ầ', 'ẩ', 'ẫ', 'ậ', 'ắ', 'ằ', 'ẳ', 'ẵ', 'ặ', 'ä', 'å' -> 'a'
    'Ç' -> 'C'
    'ç' -> 'c'
    'Đ' -> 'D'
    'đ' -> 'd'
    'È', 'É', 'Ê', 'Ẹ', 'Ẻ', 'Ẽ', 'Ế', 'Ề', 'Ể', 'Ễ', 'Ệ', 'Ë' -> 'E'
    'è', 'é', 'ê', 'ẹ', 'ẻ', 'ẽ', 'ế', 'ề', 'ể', 'ễ', 'ệ', 'ë' -> 'e'
    'Ì', 'Í', 'Ỉ', 'Ĩ', 'Ị', 'Î', 'Ï' -> 'I'
    'ì', 'í', 'ỉ', 'ĩ', 'ị', 'î', 'ï' -> 'i'
    'Ñ' -> 'N'
    'ñ' -> 'n'
    'Ò', 'Ó', 'Ô', 'Õ', 'Ơ', 'Ọ', 'Ỏ', 'Ố', 'Ồ', 'Ổ', 'Ỗ', 'Ộ', 'Ớ', 'Ờ', 'Ở', 'Ỡ', 'Ợ', 'Ö', 'Ø' -> 'O'
    'ò', 'ó', 'ô', 'õ', 'ơ', 'ọ', 'ỏ', 'ố', 'ồ', 'ổ', 'ỗ', 'ộ', 'ớ', 'ờ', 'ở', 'ỡ', 'ợ', 'ö', 'ø' -> 'o'
    'Ù', 'Ú', 'Ủ', 'Ũ', 'Ụ', 'Ư', 'Ứ', 'Ừ', 'Ử', 'Ữ', 'Ự', 'Ü' -> 'U'
    'ù', 'ú', 'ủ', 'ũ', 'ụ', 'ư', 'ứ', 'ừ', 'ử', 'ữ', 'ự', 'ü' -> 'u'
    'Ỳ', 'Ý', 'Ỷ', 'Ỹ', 'Ỵ', 'Ÿ' -> 'Y'
    'ỳ', 'ý', 'ỷ', 'ỹ', 'ỵ', 'ÿ' -> 'y'
    else -> c
}

/** First sortable section header for [title]: `'A'..'Z'` (folding Vietnamese diacritics) or `'#'`. */
internal fun noteInitialLetter(title: String): Char {
    for (ch in title) {
        if (ch.isWhitespace() || ch in '\u0300'..'\u036F') continue
        val folded = foldVietnameseChar(ch).uppercaseChar()
        return if (folded in 'A'..'Z') folded else '#'
    }
    return '#'
}

/** Lowercase, diacritic-folded sort key so Vietnamese titles group and sort cleanly under A–Z. */
internal fun foldForAlphaSort(text: String): String = buildString(text.length) {
    for (ch in text) {
        if (ch in '\u0300'..'\u036F') continue
        append(foldVietnameseChar(ch).lowercaseChar())
    }
}

/** Formats an ISO timestamp for note list rows: compact relative age within 7 days, short local date otherwise. */
internal fun formatNoteTimestamp(
    iso: String,
    nowMillis: Long = Clock.System.now().toEpochMilliseconds(),
): String {
    val trimmed = iso.trim()
    if (trimmed.isEmpty()) return ""
    val millis = parseUtcOrOffsetIsoMillis(trimmed)
        ?: return trimmed.take(10).takeIf { it.length == 10 && it[4] == '-' && it[7] == '-' }.orEmpty()
    val ageMs = nowMillis - millis
    if (ageMs in 0L until 7L * 24 * 60 * 60 * 1000) {
        return relativeTime(millis / 1000.0, nowMillis)
    }
    val at = localMoment(millis)
    val now = localMoment(nowMillis)
    val words = TimeWords.current
    val monthDay = fill(words.monthDay, words.monthsShort[at.month - 1], at.day)
    return if (at.year == now.year) monthDay else fill(words.withYear, monthDay, at.year)
}

/** Tags to offer while [typed] is written: not yet on the note, starting with it first, then containing it; the most used first. */
internal fun tagSuggestions(all: List<Tag>, typed: String, selected: List<String>, max: Int = 6): List<Tag> {
    val needle = normalizeTag(typed) ?: return emptyList()
    val taken = selected.mapTo(HashSet()) { it.lowercase() }
    val open = all.filter { it.name.lowercase() !in taken }
    val starting = open.filter { it.name.lowercase().startsWith(needle) }
    val containing = open.filter { !it.name.lowercase().startsWith(needle) && needle in it.name.lowercase() }
    return (starting + containing).take(max)
}

/** What changed between [original] and [draft], or null if nothing did. */
private fun diff(original: Note, draft: NoteDraft): NoteEdit? {
    val edit = NoteEdit(
        title = draft.title.trim().takeIf { it != original.title },
        body = draft.body.takeIf { it != original.body },
        type = draft.type.takeIf { it != original.type },
        tags = draft.tags.takeIf { it != original.tags },
    )
    return edit.takeIf { it.title != null || it.body != null || it.type != null || it.tags != null }
}
