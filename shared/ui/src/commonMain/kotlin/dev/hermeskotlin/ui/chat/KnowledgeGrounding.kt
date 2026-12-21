package dev.hermeskotlin.ui.chat

import dev.hermeskotlin.core.chat.ChatMessage
import dev.hermeskotlin.core.chat.ChatSession
import dev.hermeskotlin.core.chat.ToolActivity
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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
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

private val STRICT_SLUG = Regex("""^[a-z0-9][a-z0-9_-]{1,127}$""")
private val WIKI_LINK = Regex("""\[\[([^\[\]|\r\n]+?)(?:\|([^\[\]\r\n]*?))?]]""")
private val JSON_SLUG = Regex(""""slug"\s*:\s*"((?:[^"\\]|\\.)*)"""")
private val JSON_TITLE = Regex(""""title"\s*:\s*"((?:[^"\\]|\\.)*)"""")
private const val KNOWLEDGE_TOOL_PREFIX = "knowledge_"

internal fun isValidKnowledgeSlug(slug: String): Boolean =
    STRICT_SLUG.matches(slug) && !slug.all { it.isDigit() }

/**
 * Merges all knowledge notes used in a single assistant turn:
 * 1. Hook citations ([citations])
 * 2. `knowledge_*` tool activities (`tool.input`, `tool.output`, `tool.summary`)
 * 3. Valid inline `[[slug]]` / `[[slug|alias]]` wikilinks in [ChatMessage.Assistant.text]
 *
 * Deduplicates by `slug` in first-seen order and upgrades titles whenever a richer human title is found.
 */
fun replyKnowledgeNotes(reply: ChatMessage.Assistant, citations: List<Citation>): List<CitedNote> =
    mergeKnowledgeNotes(
        hookNotes = citations.flatMap { it.notes },
        tools = reply.tools,
        text = reply.text,
    )

/**
 * Per-reply merged knowledge notes across a conversation, matching hook [citations] to each reply's preceding
 * prompt via [replySources] and combining them with each reply's `knowledge_*` tools and inline wikilinks.
 */
fun replyKnowledgeNotes(messages: List<ChatMessage>, citations: List<Citation>): Map<String, List<CitedNote>> {
    val hookByReply = replySources(messages, citations)
    val found = LinkedHashMap<String, List<CitedNote>>()
    for (m in messages) {
        if (m !is ChatMessage.Assistant) continue
        val notes = mergeKnowledgeNotes(
            hookNotes = hookByReply[m.key].orEmpty(),
            tools = m.tools,
            text = m.text,
        )
        if (notes.isNotEmpty()) found[m.key] = notes
    }
    return found
}

/**
 * Collects known `slug -> title` mappings from all [citations] and `knowledge_*` tool calls across [messages]
 * so inline `[[slug]]` links in chat can display human titles immediately when available.
 */
fun knownKnowledgeTitles(messages: List<ChatMessage>, citations: List<Citation>): Map<String, String> {
    val titles = LinkedHashMap<String, String>()
    fun record(slug: String, title: String) {
        val s = slug.trim()
        val t = title.trim()
        if (s.isEmpty() || t.isEmpty() || t == s) return
        if (s !in titles) titles[s] = t
    }
    for (citation in citations) {
        for (note in citation.notes) {
            record(note.slug, note.title)
        }
    }
    for (message in messages) {
        if (message !is ChatMessage.Assistant) continue
        for (tool in message.tools) {
            if (!tool.name.startsWith(KNOWLEDGE_TOOL_PREFIX)) continue
            for (note in extractToolKnowledgeNotes(tool)) {
                record(note.slug, note.title)
            }
        }
    }
    return titles
}

internal fun mergeKnowledgeNotes(
    hookNotes: List<CitedNote>,
    tools: List<ToolActivity>,
    text: String,
): List<CitedNote> {
    val bySlug = LinkedHashMap<String, CitedNote>()
    fun add(slug: String, title: String) {
        val s = slug.trim()
        if (s.isEmpty()) return
        val t = title.trim().ifBlank { s }
        val existing = bySlug[s]
        if (existing == null) {
            bySlug[s] = CitedNote(s, t)
        } else if ((existing.title.isBlank() || existing.title == s) && t != s) {
            bySlug[s] = CitedNote(s, t)
        }
    }
    for (note in hookNotes) {
        add(note.slug, note.title)
    }
    for (tool in tools) {
        if (!tool.name.startsWith(KNOWLEDGE_TOOL_PREFIX)) continue
        for (note in extractToolKnowledgeNotes(tool)) {
            add(note.slug, note.title)
        }
    }
    for (note in extractInlineWikiLinks(text)) {
        add(note.slug, note.title)
    }
    return bySlug.values.toList()
}

private fun extractToolKnowledgeNotes(tool: ToolActivity): List<CitedNote> {
    val out = ArrayList<CitedNote>()
    tool.input?.let { out += extractJsonSlugTitles(it) }
    tool.output?.let {
        out += extractJsonSlugTitles(it)
        out += extractInlineWikiLinks(it)
    }
    tool.summary?.let {
        out += extractJsonSlugTitles(it)
        out += extractInlineWikiLinks(it)
    }
    return out
}

private fun extractJsonSlugTitles(raw: String): List<CitedNote> {
    if ("\"slug\"" !in raw) return emptyList()
    val trimmed = raw.trim()
    val parsed = runCatching { Json.parseToJsonElement(trimmed) }.getOrNull()
    if (parsed != null) {
        val out = ArrayList<CitedNote>()
        collectJsonSlugTitles(parsed, out)
        return out
    }
    return extractClippedJsonSlugTitles(trimmed)
}

private fun collectJsonSlugTitles(element: JsonElement, out: MutableList<CitedNote>) {
    when (element) {
        is JsonObject -> {
            val slug = (element["slug"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
            if (slug != null && isValidKnowledgeSlug(slug)) {
                val title = (element["title"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
                    ?.takeIf { it.isNotEmpty() } ?: slug
                out += CitedNote(slug, title)
            }
            for (value in element.values) {
                collectJsonSlugTitles(value, out)
            }
        }
        is JsonArray -> {
            for (item in element) {
                collectJsonSlugTitles(item, out)
            }
        }
        else -> Unit
    }
}

private fun extractClippedJsonSlugTitles(raw: String): List<CitedNote> {
    val scopes = ArrayList<StringBuilder>()
    val completed = ArrayList<String>()
    var inString = false
    var escaped = false
    for (c in raw) {
        if (inString) {
            scopes.lastOrNull()?.append(c)
            if (escaped) {
                escaped = false
            } else if (c == '\\') {
                escaped = true
            } else if (c == '"') {
                inString = false
            }
        } else {
            when (c) {
                '"' -> {
                    inString = true
                    scopes.lastOrNull()?.append(c)
                }
                '{' -> scopes.add(StringBuilder())
                '}' -> if (scopes.isNotEmpty()) {
                    completed += scopes.removeAt(scopes.lastIndex).toString()
                }
                else -> scopes.lastOrNull()?.append(c)
            }
        }
    }
    for (open in scopes) {
        completed += open.toString()
    }
    val out = ArrayList<CitedNote>()
    for (ownFields in completed) {
        val slugMatch = JSON_SLUG.findAll(ownFields).firstOrNull { m ->
            m.range.first == 0 || ownFields[m.range.first - 1] != '\\'
        } ?: continue
        val slug = unescapeJsonString(slugMatch.groupValues[1]).trim()
        if (!isValidKnowledgeSlug(slug)) continue
        val titleMatch = JSON_TITLE.findAll(ownFields).firstOrNull { m ->
            m.range.first == 0 || ownFields[m.range.first - 1] != '\\'
        }
        val title = titleMatch?.let { unescapeJsonString(it.groupValues[1]).trim() }
            ?.takeIf { it.isNotEmpty() } ?: slug
        out += CitedNote(slug, title)
    }
    return out
}

private fun unescapeJsonString(value: String): String {
    if ('\\' !in value) return value
    val out = StringBuilder(value.length)
    var i = 0
    while (i < value.length) {
        val c = value[i]
        if (c == '\\' && i + 1 < value.length) {
            when (val next = value[i + 1]) {
                '"', '\\', '/' -> out.append(next)
                'n' -> out.append('\n')
                'r' -> out.append('\r')
                't' -> out.append('\t')
                'u' -> if (i + 5 < value.length) {
                    val code = value.substring(i + 2, i + 6).toIntOrNull(16)
                    if (code != null) {
                        out.append(code.toChar())
                        i += 6
                        continue
                    } else {
                        out.append(c).append(next)
                    }
                } else {
                    out.append(c).append(next)
                }
                else -> out.append(next)
            }
            i += 2
        } else {
            out.append(c)
            i++
        }
    }
    return out.toString()
}

internal fun extractInlineWikiLinks(text: String): List<CitedNote> {
    if ("[[" !in text) return emptyList()
    val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
    val mask = protectedCodeMask(normalized)
    val out = ArrayList<CitedNote>()
    for (match in WIKI_LINK.findAll(normalized)) {
        val start = match.range.first
        if (mask[start] || (start > 0 && normalized[start - 1] == '!')) continue
        val after = normalized.getOrNull(match.range.last + 1)
        if (after == '(' || after == ':') continue
        val rawInner = match.groupValues[1]
        val rawAlias = match.groupValues[2]
        if (rawInner.firstOrNull()?.isWhitespace() == true) continue
        if (match.groups[2] == null && rawInner.lastOrNull()?.isWhitespace() == true) continue
        if (rawAlias.startsWith('|')) continue
        val slug = rawInner.trim().substringBefore('#').trim()
        if (!isValidKnowledgeSlug(slug)) continue
        val alias = rawAlias.trim().takeIf { it.isNotEmpty() }
        out += CitedNote(slug, alias ?: slug)
    }
    return out
}

/** Masks characters inside fenced code blocks (``` / ~~~), indented code blocks, and inline backtick spans. */
private fun protectedCodeMask(text: String): BooleanArray {
    val chars = text.toCharArray()
    val mask = BooleanArray(chars.size)
    var lineStart = 0
    var fenceStart = -1
    var fenceChar = ' '
    var fenceRun = 0
    var previousBlank = true
    var flatContext = true
    var inIndentedCode = false
    while (lineStart < chars.size) {
        var lineEnd = lineStart
        while (lineEnd < chars.size && chars[lineEnd] != '\n') lineEnd++
        val next = if (lineEnd < chars.size) lineEnd + 1 else lineEnd
        var c = lineStart
        var indent = 0
        while (c < lineEnd && (chars[c] == ' ' || chars[c] == '\t')) {
            indent += if (chars[c] == '\t') 4 - indent % 4 else 1
            c++
        }
        val blank = c == lineEnd
        if (fenceStart < 0 && !blank && indent >= 4 && (inIndentedCode || (previousBlank && flatContext))) {
            inIndentedCode = true
            for (k in lineStart until next) mask[k] = true
            lineStart = next
            previousBlank = false
            continue
        }
        if (!blank) inIndentedCode = false
        val candidate = chars.getOrNull(c)
        if (candidate == '`' || candidate == '~') {
            var run = 0
            while (c + run < lineEnd && chars[c + run] == candidate) run++
            if (run >= 3) {
                val bare = (c + run until lineEnd).all { chars[it] == ' ' || chars[it] == '\t' }
                if (fenceStart >= 0 && candidate == fenceChar && run >= fenceRun && bare) {
                    for (k in fenceStart until next) mask[k] = true
                    fenceStart = -1
                } else if (fenceStart < 0) {
                    fenceStart = lineStart
                    fenceChar = candidate
                    fenceRun = run
                }
            }
        }
        if (!blank && fenceStart < 0) {
            flatContext = indent == 0 && !CODE_LIST_MARKER.containsMatchIn(text.substring(c, lineEnd))
        }
        previousBlank = blank
        lineStart = next
    }
    if (fenceStart >= 0) for (k in fenceStart until chars.size) mask[k] = true
    var i = 0
    while (i < chars.size) {
        if (chars[i] != '`' || mask[i]) {
            i++
            continue
        }
        val run = backtickRunLength(chars, i)
        var j = i + run
        var close = -1
        while (j < chars.size) {
            if (chars[j] == '\n' && isBlankLineAt(chars, j + 1)) break
            if (chars[j] == '`' && !mask[j]) {
                val other = backtickRunLength(chars, j)
                if (other == run) {
                    close = j
                    break
                }
                j += other
            } else {
                j++
            }
        }
        if (close >= 0) {
            for (k in i until close + run) mask[k] = true
            i = close + run
        } else {
            i += run
        }
    }
    return mask
}

private val CODE_LIST_MARKER = Regex("""^(?:[-*+]|\d{1,9}[.)])(?:\s|$)""")

private fun backtickRunLength(chars: CharArray, index: Int): Int {
    var n = 0
    while (index + n < chars.size && chars[index + n] == '`') n++
    return n
}

private fun isBlankLineAt(chars: CharArray, index: Int): Boolean {
    var i = index
    while (i < chars.size && chars[i] != '\n') {
        if (!chars[i].isWhitespace()) return false
        i++
    }
    return true
}
