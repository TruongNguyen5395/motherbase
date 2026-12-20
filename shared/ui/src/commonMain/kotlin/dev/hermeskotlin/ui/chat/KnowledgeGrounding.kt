package dev.hermeskotlin.ui.chat

import dev.hermeskotlin.core.chat.ChatMessage
import dev.hermeskotlin.core.chat.ChatSession
import dev.hermeskotlin.core.gateway.GatewayUrl
import dev.hermeskotlin.core.knowledge.Citation
import dev.hermeskotlin.core.knowledge.CitedNote
import dev.hermeskotlin.core.knowledge.KnowledgeApi
import dev.hermeskotlin.core.knowledge.KnowledgeAvailability
import dev.hermeskotlin.core.knowledge.KnowledgeStore
import dev.hermeskotlin.core.network.ApiResult
import dev.hermeskotlin.core.network.errorMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Instant

/**
 * What the composer's "Based on knowledge" switch shows. [available] is false where the gateway has no
 * Knowledge plugin: then there is no switch. [ready] is false while the chat's own state is still being read, and
 * [saving] while a change is on its way: the switch ignores taps then, so one tap never sends twice.
 */
data class GroundingState(
    val available: Boolean = false,
    val enabled: Boolean = false,
    val ready: Boolean = true,
    val saving: Boolean = false,
)

/**
 * "Based on knowledge" for the open chat. The switch lives on the gateway, per stored session (the plugin adds the
 * best passages of the user's notes to each prompt while it's on). It is off for a new chat. A new chat has no stored
 * session until its first prompt is sent, so a choice made before that is kept here and written by
 * [ChatSession.beforePrompt], after the session exists and before the prompt goes: the first turn is grounded too.
 *
 * Also reads which notes each reply was grounded in ([citations]), when a chat opens and after each turn.
 * Everything is keyed by the chat it was asked for: an answer that arrives after another chat was opened is dropped.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class KnowledgeGroundingController(
    private val api: KnowledgeApi?,
    private val store: KnowledgeStore?,
    private val scope: CoroutineScope,
    /** Says why a change was refused; it has been put back by then. */
    private val onError: suspend (String) -> Unit = {},
) {
    private val _state = MutableStateFlow(GroundingState())
    val state: StateFlow<GroundingState> = _state.asStateFlow()

    private val _citations = MutableStateFlow<List<Citation>>(emptyList())

    /** The notes the open chat's replies were grounded in, newest first. */
    val citations: StateFlow<List<Citation>> = _citations.asStateFlow()

    private var follow: Job? = null
    private var chat: ChatSession? = null
    private var url: GatewayUrl? = null

    /** Bumped for every chat followed; what was asked for an earlier one is dropped. */
    private var generation = 0L

    /** A new chat's choice, until its session exists. */
    private var pending = false

    /** The stored session whose state is known (read or written), so it isn't read again over a choice. */
    private var knownFor: String? = null
    private var startedNew = false
    private val applyLock = Mutex()

    /** Follows [chat] on [url]; null when no chat is open. */
    fun follow(url: GatewayUrl?, chat: ChatSession?) {
        follow?.cancel()
        this.chat?.beforePrompt = null
        generation++
        val gen = generation
        this.url = url
        this.chat = chat
        pending = false
        knownFor = null
        startedNew = chat?.state?.value?.storedSessionId == null
        _state.value = GroundingState()
        _citations.value = emptyList()
        if (api == null || store == null || url == null || chat == null) return
        chat.beforePrompt = { id -> applyPending(gen, url, id) }
        follow = scope.launch {
            if (store.availabilityOf(url) == KnowledgeAvailability.Unknown) launch { store.check(url) }
            val present = store.availability.map { it[url] == KnowledgeAvailability.Present }.distinctUntilChanged()
            val moments = chat.state.map { Moment(it.storedSessionId, it.running) }.distinctUntilChanged()
            var wasRunning = false
            combine(present, moments) { p, m -> p to m }.collectLatest { (available, moment) ->
                if (gen != generation) return@collectLatest
                _state.update { it.copy(available = available) }
                val id = moment.storedSessionId
                val turnEnded = wasRunning && !moment.running
                wasRunning = moment.running
                if (!available || id == null) return@collectLatest
                when {
                    knownFor == id -> if (turnEnded && _state.value.enabled) loadCitations(gen, url, id)
                    startedNew && knownFor == null -> applyPending(gen, url, id)
                    else -> load(gen, url, id)
                }
            }
        }
    }

    private data class Moment(val storedSessionId: String?, val running: Boolean)

    /** Turns the switch the other way. Ignored while a read or a write is under way. */
    fun toggle() {
        val api = api ?: return
        val url = url ?: return
        val shown = _state.value
        if (!shown.available || !shown.ready || shown.saving) return
        val id = chat?.state?.value?.storedSessionId
        val next = !shown.enabled
        if (id == null) {
            // No session yet: remembered, and written with the first prompt.
            pending = next
            _state.update { it.copy(enabled = next) }
            return
        }
        if (knownFor != id) return
        val gen = generation
        _state.update { it.copy(enabled = next, saving = true) }
        scope.launch {
            val result = api.setSession(url, id, next)
            if (gen != generation) return@launch
            if (result is ApiResult.Success) {
                _state.update { it.copy(enabled = result.value.enabled, saving = false) }
            } else {
                _state.update { it.copy(enabled = !next, saving = false) }
                onError(result.errorMessage.orEmpty())
            }
        }
    }

    /** Writes a new chat's choice once, when its session exists; a choice of off needs no write. */
    private suspend fun applyPending(gen: Long, url: GatewayUrl, id: String) {
        val api = api ?: return
        applyLock.withLock {
            // Only the first session of a chat started here: a stored chat, or the next id after the gateway
            // rotates the session, is read by load(), which this must not get ahead of.
            if (gen != generation || !startedNew || knownFor != null) return
            knownFor = id
            if (!pending) {
                _state.update { it.copy(enabled = false, ready = true) }
                return
            }
            // Not cut short by the chat's next moment: the first prompt waits for this to end.
            val result = withContext(NonCancellable) { withTimeoutOrNull(PUT_WAIT_MS) { api.setSession(url, id, true) } }
            if (gen != generation) return
            if (result is ApiResult.Success) {
                _state.update { it.copy(enabled = result.value.enabled, ready = true) }
            } else {
                pending = false
                _state.update { it.copy(enabled = false, ready = true) }
                onError(result?.errorMessage ?: "No answer from the gateway.")
            }
        }
    }

    /** Reads a stored chat's switch and the notes its replies were grounded in. */
    private suspend fun load(gen: Long, url: GatewayUrl, id: String) {
        val api = api ?: return
        _state.update { it.copy(ready = false, enabled = false) }
        val read = api.getSession(url, id)
        if (gen != generation || chat?.state?.value?.storedSessionId != id) return
        knownFor = id
        _state.update { it.copy(enabled = (read as? ApiResult.Success)?.value?.enabled == true, ready = true) }
        loadCitations(gen, url, id)
    }

    private suspend fun loadCitations(gen: Long, url: GatewayUrl, id: String) {
        val api = api ?: return
        val read = api.citations(url, id)
        if (gen != generation || chat?.state?.value?.storedSessionId != id) return
        if (read is ApiResult.Success) _citations.value = read.value
    }

    private companion object {
        const val PUT_WAIT_MS = 5_000L
    }
}

/** The notes a reply was grounded in, by the key of the reply. */
fun replySources(messages: List<ChatMessage>, citations: List<Citation>): Map<String, List<CitedNote>> {
    if (citations.isEmpty()) return emptyMap()
    val latest = HashMap<String, Citation>()
    for (c in citations) {
        val key = promptKey(c.prompt)
        val have = latest[key]
        if (have == null || isLater(c.at, have.at)) latest[key] = c
    }
    val found = LinkedHashMap<String, List<CitedNote>>()
    var prompt: ChatMessage.User? = null
    for (m in messages) {
        when (m) {
            is ChatMessage.User -> prompt = m
            is ChatMessage.Assistant -> {
                val p = prompt ?: continue
                if (m.streaming) continue
                val hit = promptKeys(p.sentText ?: p.text).firstNotNullOfOrNull { latest[it] } ?: continue
                if (hit.notes.isNotEmpty()) found[m.key] = hit.notes
            }
            else -> Unit
        }
    }
    return found
}

/** A prompt as the plugin records it: line ends as `\n`, trimmed, its first 500 characters. */
internal fun promptKey(text: String): String = text.replace("\r\n", "\n").replace('\r', '\n').trim().take(PROMPT_KEY_CHARS).trim()

/** The forms a prompt of the chat may have been recorded in: cut then trimmed, or trimmed then cut. */
private fun promptKeys(text: String): List<String> {
    val plain = text.replace("\r\n", "\n").replace('\r', '\n')
    return listOf(promptKey(plain), plain.take(PROMPT_KEY_CHARS).trim()).distinct()
}

private fun isLater(a: String, b: String): Boolean {
    val x = runCatching { Instant.parse(a) }.getOrNull()
    val y = runCatching { Instant.parse(b) }.getOrNull()
    return if (x != null && y != null) x > y else a > b
}

private const val PROMPT_KEY_CHARS = 500
