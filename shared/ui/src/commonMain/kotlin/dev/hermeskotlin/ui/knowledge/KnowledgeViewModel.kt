package dev.hermeskotlin.ui.knowledge

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.hermeskotlin.core.gateway.GatewayUrl
import dev.hermeskotlin.core.gateway.SavedGateway
import dev.hermeskotlin.core.knowledge.KnowledgeApi
import dev.hermeskotlin.core.knowledge.KnowledgeAvailability
import dev.hermeskotlin.core.knowledge.KnowledgeGraph
import dev.hermeskotlin.core.knowledge.KnowledgeStore
import dev.hermeskotlin.core.knowledge.NewNote
import dev.hermeskotlin.core.knowledge.Note
import dev.hermeskotlin.core.knowledge.NoteDetail
import dev.hermeskotlin.core.knowledge.NoteEdit
import dev.hermeskotlin.core.knowledge.NoteSort
import dev.hermeskotlin.core.knowledge.NoteSummary
import dev.hermeskotlin.core.knowledge.NoteType
import dev.hermeskotlin.core.knowledge.Tag
import dev.hermeskotlin.core.knowledge.isMissing
import dev.hermeskotlin.core.network.ApiResult
import dev.hermeskotlin.core.network.errorMessage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

enum class KnowledgeErrorKind { MoreNotes, Save, Delete }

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
    val sort: NoteSort = NoteSort.Updated,
    val tags: List<Tag> = emptyList(),
    val open: OpenNote? = null,
    val draft: NoteDraft? = null,
    val saving: Boolean = false,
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
    val filtered: Boolean get() = tag != null || type != null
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
) : ViewModel() {

    private val _state = MutableStateFlow(KnowledgeUiState())
    val state: StateFlow<KnowledgeUiState> = _state.asStateFlow()

    private var gateway: GatewayUrl? = null
    private var boundTo: SavedGateway? = null
    private var epoch = 0
    private var listSeq = 0
    private var noteSeq = 0
    private var sessions = 0
    private var listJob: Job? = null
    private var searchJob: Job? = null
    private var noteJob: Job? = null
    private var tagsJob: Job? = null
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
    }

    /** Points the page at [target]; the same gateway again keeps what's there. Everything of another gateway goes. */
    fun bind(target: SavedGateway) {
        if (boundTo == target) return
        boundTo = target
        gateway = target.gatewayUrl
        epoch++
        listSeq++
        noteSeq++
        listJob?.cancel()
        searchJob?.cancel()
        noteJob?.cancel()
        tagsJob?.cancel()
        graphJob?.cancel()
        localJob?.cancel()
        graphSeq++
        localSeq++
        history = emptyList()
        _state.value = KnowledgeUiState(availability = store.availabilityOf(target.gatewayUrl))
        reload()
    }

    /** Loads the list and the tags again; the note on show and an open editor stay as they are. */
    fun reload() {
        gateway ?: return
        loadList()
        loadTags()
        _state.value.open?.takeIf { _state.value.draft == null }?.let { loadNote(it.slug) }
        if (_state.value.showGraph) loadGraph()
        _state.value.localGraph?.let { loadLocalGraph(it.slug, it.depth) }
        if (_state.value.availability == KnowledgeAvailability.Unknown) checkPlugin()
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

    fun setSort(sort: NoteSort) {
        if (sort == _state.value.sort) return
        _state.update { it.copy(sort = sort) }
        loadList()
    }

    fun clearFilters() {
        _state.update { it.copy(tag = null, type = null) }
        loadList()
    }

    private fun loadList() {
        val url = gateway ?: return
        val mine = epoch
        val seq = ++listSeq
        listJob?.cancel()
        val s = _state.value
        _state.update { it.copy(loading = true, loadingMore = false, listError = null) }
        listJob = viewModelScope.launch {
            val result = api.listNotes(url, query = s.query.trim(), tag = s.tag, type = s.type, sort = s.sort)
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
        _state.update { it.copy(loadingMore = true) }
        viewModelScope.launch {
            val result = api.listNotes(
                url, query = s.query.trim(), tag = s.tag, type = s.type, sort = s.sort, offset = s.notes.size,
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
            val result = api.listTags(url)
            if (mine != epoch) return@launch
            // The tags only help to filter and complete; when they can't load the page still works.
            if (result is ApiResult.Success) _state.update { it.copy(tags = result.value.sortedByDescending(Tag::count)) }
            else if (result is ApiResult.SessionExpired) _state.update { it.copy(sessionExpired = true) }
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
        _state.update { it.copy(open = it.open?.takeIf { o -> o.slug == slug } ?: OpenNote(slug, summary = summary), draft = null, confirmDelete = false) }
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

    // --- writing

    fun startCreate(title: String = "", slug: String? = null) {
        val tag = _state.value.tag
        _state.update {
            it.copy(
                draft = NoteDraft(title = title, wantedSlug = slug, tags = listOfNotNull(tag), session = ++sessions),
                titleMissing = false,
                saving = false,
            )
        }
    }

    fun startEdit() {
        val note = _state.value.open?.detail?.note ?: return
        _state.update {
            it.copy(
                draft = NoteDraft(
                    slug = note.slug, title = note.title, body = note.body, type = note.type,
                    tags = note.tags, original = note, session = ++sessions,
                ),
                titleMissing = false,
                saving = false,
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

    /** Asks before throwing away what was typed; an editor with nothing new in it just closes. */
    fun cancelEdit() {
        val draft = _state.value.draft ?: return
        if (draft.dirty && !_state.value.saving) _state.update { it.copy(confirmDiscard = true) }
        else discardDraft()
    }

    fun discardDraft() {
        _state.update { it.copy(draft = null, confirmDiscard = false, titleMissing = false, saving = false) }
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
                    _state.update {
                        it.copy(
                            draft = null,
                            saving = false,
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
            result is ApiResult.SessionExpired -> _state.update { it.copy(sessionExpired = true, loading = false, loadingMore = false, saving = false, deleting = false) }
            else -> _state.update { it.show(result.errorMessage) }
        }
    }

    companion object {
        const val SEARCH_DEBOUNCE_MS = 300L
        private const val MAX_LAYOUTS = 12
    }
}

/** A tag as typed: no `#`, no stray spaces; null when nothing is left. */
internal fun normalizeTag(raw: String): String? =
    raw.trim().trimStart('#').trim().split(Regex("\\s+")).joinToString("-").lowercase().takeIf { it.isNotEmpty() }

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
