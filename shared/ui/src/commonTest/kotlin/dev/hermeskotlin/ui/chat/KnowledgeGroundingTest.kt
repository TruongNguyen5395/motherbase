package dev.hermeskotlin.ui.chat

import dev.hermeskotlin.core.auth.AuthApi
import dev.hermeskotlin.core.auth.PersistentCookiesStorage
import dev.hermeskotlin.core.chat.ChatMessage
import dev.hermeskotlin.core.chat.ChatSession
import dev.hermeskotlin.core.chat.ToolActivity
import dev.hermeskotlin.core.connection.ConnectionState
import dev.hermeskotlin.core.connection.GatewayConnection
import dev.hermeskotlin.core.gateway.GatewayUrl
import dev.hermeskotlin.core.knowledge.Citation
import dev.hermeskotlin.core.knowledge.CitedNote
import dev.hermeskotlin.core.knowledge.KnowledgeApi
import dev.hermeskotlin.core.knowledge.KnowledgeAvailability
import dev.hermeskotlin.core.knowledge.KnowledgeStore
import dev.hermeskotlin.core.network.createHttpClient
import dev.hermeskotlin.core.rpc.RpcTransport
import dev.hermeskotlin.core.sessions.SessionsApi
import dev.hermeskotlin.core.storage.InMemoryKeyValueStore
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class KnowledgeGroundingTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val scope = CoroutineScope(dispatcher)
    private val url = GatewayUrl.parse("https://hermes.example.ts.net")
    private val json = headersOf(HttpHeaders.ContentType, "application/json")
    private val base = "/api/plugins/motherbase-knowledge"

    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest fun tearDown() {
        scope.cancel()
        Dispatchers.resetMain()
    }

    /** Every gateway call in the order it was made: `rpc <method>` on the socket, `GET`/`PUT <path>` over HTTP. */
    private val events = mutableListOf<String>()

    /** A socket that is ready at once and creates `stored-9` for a new chat. */
    private inner class Socket : RpcTransport {
        private val inbound = Channel<String>(Channel.UNLIMITED).apply {
            trySend("""{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{}}}""")
        }
        override val incoming: Flow<String> = inbound.receiveAsFlow()
        override suspend fun send(text: String) {
            val frame = Json.parseToJsonElement(text).jsonObject
            val id = frame["id"] ?: return
            val method = frame["method"]?.jsonPrimitive?.content
            events += "rpc $method"
            val result = when (method) {
                "session.create" -> """{"session_id":"rt9","stored_session_id":"stored-9","info":{}}"""
                "prompt.submit" -> """{"status":"streaming"}"""
                else -> "{}"
            }
            inbound.send("""{"jsonrpc":"2.0","id":$id,"result":$result}""")
        }
        override suspend fun close(code: Short, reason: String) { inbound.close() }
    }

    /** How the plugin answers; each test sets what it cares about. */
    private var health: suspend () -> HttpStatusCode = { HttpStatusCode.OK }
    private var getSession: suspend (String) -> Pair<HttpStatusCode, String> = { id -> HttpStatusCode.OK to """{"session_id":"$id","enabled":false}""" }
    private var putSession: suspend (String, Boolean) -> Pair<HttpStatusCode, String> = { id, on -> HttpStatusCode.OK to """{"session_id":"$id","enabled":$on}""" }
    private var citationsJson: (String) -> String = { """{"citations":[]}""" }

    private suspend fun MockRequestHandleScope.answer(request: HttpRequestData): HttpResponseData {
        val path = request.url.encodedPath
        if (path == "/api/auth/ws-ticket") return respond("""{"ticket":"T","ttl_seconds":30}""", HttpStatusCode.OK, json)
        events += "${request.method.value} ${path.removePrefix(base)}"
        if (path == "$base/health") return respond("{}", health(), json)
        val id = path.removePrefix("$base/sessions/").substringBefore('/')
        if (path.endsWith("/citations")) return respond(citationsJson(id), HttpStatusCode.OK, json)
        val (status, body) = if (request.method == HttpMethod.Put) {
            val on = Json.parseToJsonElement(String(request.body.toByteArray())).jsonObject["enabled"]!!.jsonPrimitive.content.toBoolean()
            putSession(id, on)
        } else getSession(id)
        return respond(body, status, json)
    }

    private lateinit var connection: GatewayConnection
    private lateinit var store: KnowledgeStore
    private val errors = mutableListOf<String>()

    private fun controller(): KnowledgeGroundingController {
        val engine = MockEngineConfig()
        engine.dispatcher = dispatcher
        engine.addHandler { answer(it) }
        val client = createHttpClient(MockEngine(engine), PersistentCookiesStorage(InMemoryKeyValueStore()))
        connection = GatewayConnection(AuthApi(client, PersistentCookiesStorage(InMemoryKeyValueStore())), { _, _ -> Socket() }, scope)
        sessions = SessionsApi(client)
        val api = KnowledgeApi(client)
        store = KnowledgeStore(api)
        return KnowledgeGroundingController(api, store, scope, onError = { errors += it })
    }

    private lateinit var sessions: SessionsApi

    private fun chat(storedId: String?) = ChatSession(url, storedId, null, connection, sessions, scope)

    private suspend fun connect() {
        connection.start(url)
        connection.state.first { it is ConnectionState.Connected }
    }

    private fun puts() = events.filter { it.startsWith("PUT") }

    @Test
    fun theSwitchIsOffByDefaultAndNeverAsksAboutANewChat() = runTest(dispatcher) {
        val c = controller()
        val chat = chat(null)
        c.follow(url, chat)
        assertTrue(c.state.value.available)
        assertFalse(c.state.value.enabled)
        assertEquals(emptyList(), events.filter { it.contains("/sessions/") })
    }

    @Test
    fun aGatewayWithoutThePluginHasNoSwitch() = runTest(dispatcher) {
        health = { HttpStatusCode.NotFound }
        val c = controller()
        c.follow(url, chat("s1"))
        assertEquals(KnowledgeAvailability.Missing, store.availabilityOf(url))
        assertFalse(c.state.value.available)
        // Nothing is asked about the chat either, and a tap does nothing.
        assertEquals(emptyList(), events.filter { it.contains("/sessions/") })
        c.toggle()
        assertEquals(emptyList(), puts())
    }

    @Test
    fun aStoredChatReadsItsSwitchAndItsCitations() = runTest(dispatcher) {
        getSession = { id -> HttpStatusCode.OK to """{"session_id":"$id","enabled":true}""" }
        citationsJson = { """{"citations":[{"at":"2026-11-02T09:00:00Z","prompt":"hi","notes":[{"slug":"a","title":"A"}]}]}""" }
        val c = controller()
        c.follow(url, chat("s1"))
        assertTrue(c.state.value.enabled)
        assertTrue(c.state.value.ready)
        assertEquals(listOf("a"), c.citations.value.single().notes.map { it.slug })
    }

    @Test
    fun aTapWritesTheSwitchOnce() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        putSession = { id, on -> gate.await(); HttpStatusCode.OK to """{"session_id":"$id","enabled":$on}""" }
        val c = controller()
        c.follow(url, chat("s1"))
        c.toggle()
        // Optimistic: it shows on while the write is on its way, and a second tap is ignored.
        assertTrue(c.state.value.enabled)
        assertTrue(c.state.value.saving)
        c.toggle()
        gate.complete(Unit)
        assertEquals(listOf("PUT /sessions/s1"), puts())
        assertTrue(c.state.value.enabled)
        assertFalse(c.state.value.saving)
    }

    @Test
    fun aRefusedWriteIsPutBackWithTheReason() = runTest(dispatcher) {
        putSession = { _, _ -> HttpStatusCode.BadRequest to """{"detail":"database is locked"}""" }
        val c = controller()
        c.follow(url, chat("s1"))
        c.toggle()
        assertFalse(c.state.value.enabled)
        assertFalse(c.state.value.saving)
        assertEquals(listOf("database is locked"), errors)
    }

    @Test
    fun aNewChatsChoiceIsWrittenOnceItsSessionExistsAndBeforeTheFirstPrompt() = runTest(dispatcher) {
        val c = controller()
        connect()
        val chat = chat(null)
        chat.start()
        c.follow(url, chat)
        c.toggle()
        // Nothing to write to yet; the choice is only remembered, and shows.
        assertTrue(c.state.value.enabled)
        assertEquals(emptyList(), puts())

        assertTrue(chat.send("What did I note about rsync?"))

        assertEquals(listOf("PUT /sessions/stored-9"), puts())
        assertTrue(events.indexOf("PUT /sessions/stored-9") < events.indexOf("rpc prompt.submit"), events.toString())
        assertTrue(c.state.value.enabled)
        // And a stored chat of its own now: the next tap writes at once.
        c.toggle()
        assertEquals(2, puts().size)
        assertFalse(c.state.value.enabled)
    }

    @Test
    fun aPromptSentBeforeAStoredChatsSwitchIsReadDoesNotTurnItOff() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        health = { gate.await(); HttpStatusCode.OK }
        getSession = { id -> HttpStatusCode.OK to """{"session_id":"$id","enabled":true}""" }
        val c = controller()
        val chat = chat("s1")
        c.follow(url, chat)
        // The prompt goes while the plugin is still being looked for, so the switch has not been read yet.
        chat.beforePrompt!!.invoke("s1")
        gate.complete(Unit)
        // The read still decides: the switch shows on, and nothing was written.
        assertTrue(c.state.value.enabled)
        assertTrue(c.state.value.ready)
        assertEquals(emptyList(), puts())
    }

    @Test
    fun aNewChatLeftOffSendsNoWrite() = runTest(dispatcher) {
        val c = controller()
        connect()
        val chat = chat(null)
        chat.start()
        c.follow(url, chat)
        assertTrue(chat.send("hello"))
        assertEquals(emptyList(), puts())
        assertFalse(c.state.value.enabled)
    }

    @Test
    fun aChoiceThatCouldNotBeWrittenLeavesTheFirstPromptGoingAndSaysWhy() = runTest(dispatcher) {
        putSession = { _, _ -> HttpStatusCode.InternalServerError to """{"detail":"plugin broke"}""" }
        val c = controller()
        connect()
        val chat = chat(null)
        chat.start()
        c.follow(url, chat)
        c.toggle()
        assertTrue(chat.send("hello"))
        assertTrue(events.contains("rpc prompt.submit"))
        assertFalse(c.state.value.enabled)
        assertEquals(1, errors.size)
    }

    @Test
    fun anAnswerForAChatLeftBehindIsDropped() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        getSession = { id ->
            if (id == "s1") gate.await()
            HttpStatusCode.OK to """{"session_id":"$id","enabled":${id == "s1"}}"""
        }
        citationsJson = { id -> """{"citations":[{"at":"2026-11-02T09:00:00Z","prompt":"p","notes":[{"slug":"$id","title":"T"}]}]}""" }
        val c = controller()
        c.follow(url, chat("s1"))
        assertFalse(c.state.value.ready)
        c.follow(url, chat("s2"))
        assertFalse(c.state.value.enabled)
        gate.complete(Unit)
        // The first chat's answer came in late: neither its switch nor its notes are shown on the second.
        assertFalse(c.state.value.enabled)
        assertEquals(listOf("s2"), c.citations.value.single().notes.map { it.slug })
    }

    @Test
    fun aWriteThatEndsAfterAnotherChatOpenedChangesNothingThere() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        putSession = { id, on -> gate.await(); HttpStatusCode.OK to """{"session_id":"$id","enabled":$on}""" }
        val c = controller()
        c.follow(url, chat("s1"))
        c.toggle()
        c.follow(url, chat("s2"))
        gate.complete(Unit)
        assertFalse(c.state.value.enabled)
        assertFalse(c.state.value.saving)
        assertEquals(emptyList(), errors)
    }

    // --- matching a reply to its citation record ---

    private fun ask(key: String, text: String) = ChatMessage.User(key, text)
    private fun reply(key: String) = ChatMessage.Assistant(key, text = "ok")
    private fun cited(at: String, prompt: String, vararg slugs: String) = Citation(at, prompt, slugs.map { CitedNote(it, it.uppercase()) })

    @Test
    fun aReplyTakesTheNotesOfItsPromptsRecord() {
        val found = replySources(
            listOf(ask("u1", "Tell me about focus"), reply("a1"), ask("u2", "Something else"), reply("a2")),
            listOf(cited("2026-11-02T09:00:00Z", "Tell me about focus", "deep-work", "flow")),
        )
        assertEquals(listOf("deep-work", "flow"), found["a1"]?.map { it.slug })
        assertFalse("a2" in found)
    }

    @Test
    fun theLatestRecordOfASamePromptWins() {
        val found = replySources(
            listOf(ask("u1", "again"), reply("a1")),
            listOf(
                cited("2026-11-02T09:00:00Z", "again", "old"),
                cited("2026-11-02T10:30:00.250Z", "again", "new"),
                cited("2026-11-02T10:30:00Z", "again", "middle"),
            ),
        )
        assertEquals(listOf("new"), found["a1"]?.map { it.slug })
    }

    @Test
    fun lineEndsAndOuterSpacesDoNotBreakTheMatch() {
        val found = replySources(
            listOf(ask("u1", "  first line\r\nsecond line \r\n"), reply("a1")),
            listOf(cited("2026-11-02T09:00:00Z", "first line\nsecond line", "a")),
        )
        assertEquals(listOf("a"), found["a1"]?.map { it.slug })
    }

    @Test
    fun aLongPromptMatchesOnItsFirst500Characters() {
        val long = "x".repeat(480) + " " + "y".repeat(300)
        val recorded = long.take(500).trim()
        val found = replySources(listOf(ask("u1", long), reply("a1")), listOf(cited("2026-11-02T09:00:00Z", recorded, "a")))
        assertEquals(listOf("a"), found["a1"]?.map { it.slug })
        // A prompt that only shares the start up to 499 characters is another prompt.
        val other = replySources(listOf(ask("u1", "x".repeat(499) + "z"), reply("a1")), listOf(cited("2026-11-02T09:00:00Z", recorded, "a")))
        assertTrue(other.isEmpty())
    }

    @Test
    fun noMatchNoRecordsAndEmptyNotesShowNothing() {
        assertTrue(replySources(listOf(ask("u1", "hi"), reply("a1")), emptyList()).isEmpty())
        assertTrue(replySources(listOf(ask("u1", "hi"), reply("a1")), listOf(cited("2026-11-02T09:00:00Z", "other", "a"))).isEmpty())
        assertTrue(replySources(listOf(ask("u1", "hi"), reply("a1")), listOf(Citation("2026-11-02T09:00:00Z", "hi", emptyList()))).isEmpty())
        // A reply with no prompt before it has nothing to match.
        assertTrue(replySources(listOf(reply("a1")), listOf(cited("2026-11-02T09:00:00Z", "hi", "a"))).isEmpty())
    }

    // --- unified knowledge extraction (citations + knowledge_* tools + inline wikilinks) ---

    @Test
    fun replyKnowledgeNotesMergesCitationsToolsAndInlineWikilinks() {
        val msg = ChatMessage.Assistant(
            key = "a1",
            text = "See [[spaced-repetition]] and [[dual-coding|Dual Coding Theory]] for details.",
            tools = listOf(
                ToolActivity(
                    id = "t1",
                    name = "knowledge_read",
                    input = """{"slug":"spaced-repetition"}""",
                    output = """{"note":{"slug":"spaced-repetition","title":"Spaced Repetition"}}""",
                ),
                ToolActivity(
                    id = "t2",
                    name = "knowledge_search",
                    output = """{"results":[{"slug":"active-recall","title":"Active Recall"}]}""",
                ),
                ToolActivity(
                    id = "t3",
                    name = "knowledge_upsert_note",
                    input = """{"slug":"study-plan","title":"Study Plan"}""",
                    output = """Updated [[study-plan|Study Plan]] and linked [[feynman-technique]].""",
                ),
                ToolActivity(
                    id = "t4",
                    name = "read_file",
                    input = """{"slug":"ignored-non-knowledge"}""",
                    output = """{"slug":"also-ignored","title":"Nope"}""",
                ),
            ),
        )
        val citations = listOf(
            Citation(
                at = "2026-11-02T09:00:00Z",
                prompt = "How should I study?",
                notes = listOf(CitedNote("hook-note", "Hook Grounded Note")),
            ),
        )

        val notes = replyKnowledgeNotes(msg, citations)
        assertEquals(
            listOf(
                CitedNote("hook-note", "Hook Grounded Note"),
                CitedNote("spaced-repetition", "Spaced Repetition"),
                CitedNote("active-recall", "Active Recall"),
                CitedNote("study-plan", "Study Plan"),
                CitedNote("feynman-technique", "feynman-technique"),
                CitedNote("dual-coding", "Dual Coding Theory"),
            ),
            notes,
        )
    }

    @Test
    fun replyKnowledgeNotesDeduplicatesAndPrefersHumanTitleOverRawSlug() {
        val msg = ChatMessage.Assistant(
            key = "a1",
            text = "First [[memory-palace]] then [[memory-palace|Memory Palace]] and [[chunking|Chunking]] and [[chunking]].",
            tools = listOf(
                ToolActivity(
                    id = "t1",
                    name = "knowledge_list",
                    output = """{"notes":[{"slug":"retrieval-practice"},{"slug":"retrieval-practice","title":"Retrieval Practice"}]}""",
                ),
            ),
        )
        val citations = listOf(
            Citation(
                at = "2026-11-02T09:00:00Z",
                prompt = "p",
                notes = listOf(CitedNote("memory-palace", "memory-palace")),
            ),
        )

        val notes = replyKnowledgeNotes(msg, citations)
        assertEquals(
            listOf(
                CitedNote("memory-palace", "Memory Palace"),
                CitedNote("retrieval-practice", "Retrieval Practice"),
                CitedNote("chunking", "Chunking"),
            ),
            notes,
        )
    }

    @Test
    fun replyKnowledgeNotesIgnoresCodeFencesInlineCodeBashAndBracketedLinks() {
        val msg = ChatMessage.Assistant(
            key = "a1",
            text = buildString {
                appendLine("Check `[[inline-code-note]]` and [[1]](https://example.com) and [[valid-note]].")
                appendLine("Bash: [[ -f foo ]] and [[-f foo]] and [[a == b]] and [[12]] and ![[pic.png]].")
                appendLine("```bash")
                appendLine("if [[ -n \"\$x\" ]]; then echo [[fenced-note]]; fi")
                appendLine("```")
                appendLine("Also [[UpperCase]] and [[a]] and [[bad slug]] should be ignored, while [[good_slug-2#sec|Good 2]] works.")
            },
        )

        val notes = replyKnowledgeNotes(msg, emptyList())
        assertEquals(
            listOf(
                CitedNote("valid-note", "valid-note"),
                CitedNote("good_slug-2", "Good 2"),
            ),
            notes,
        )
    }

    @Test
    fun replyKnowledgeNotesHandlesClippedJsonAndNestedSourceTitle() {
        val msg = ChatMessage.Assistant(
            key = "a1",
            text = "Done.",
            tools = listOf(
                ToolActivity(
                    id = "t1",
                    name = "knowledge_read",
                    output = """{"note":{"slug":"deep-work","source":{"title":"Blog Post"},"title":"Deep Work","body":"long truncated text""",
                ),
                ToolActivity(
                    id = "t2",
                    name = "knowledge_search",
                    output = """{"results":[{"slug":"first-hit","title":"First Hit"},{"slug":"second-hit","title":"Second Hit","snippet":"cut""",
                ),
            ),
        )

        val notes = replyKnowledgeNotes(msg, emptyList())
        assertEquals(
            listOf(
                CitedNote("deep-work", "Deep Work"),
                CitedNote("first-hit", "First Hit"),
                CitedNote("second-hit", "Second Hit"),
            ),
            notes,
        )
    }

    @Test
    fun conversationReplyKnowledgeNotesAttributesHookCitationsPerTurn() {
        val messages = listOf(
            ask("u1", "First prompt"),
            ChatMessage.Assistant("a1", text = "Using [[inline-one]]."),
            ask("u2", "Second prompt"),
            ChatMessage.Assistant("a2", text = "Using [[inline-two]]."),
        )
        val citations = listOf(
            Citation("2026-11-02T09:00:00Z", "First prompt", listOf(CitedNote("cited-one", "Cited One"))),
        )

        val perReply = replyKnowledgeNotes(messages, citations)
        assertEquals(
            listOf(CitedNote("cited-one", "Cited One"), CitedNote("inline-one", "inline-one")),
            perReply["a1"],
        )
        assertEquals(
            listOf(CitedNote("inline-two", "inline-two")),
            perReply["a2"],
        )
    }

    @Test
    fun knownKnowledgeTitlesAggregatesAcrossMessagesAndCitations() {
        val messages = listOf(
            ask("u1", "First"),
            ChatMessage.Assistant(
                key = "a1",
                text = "See [[alpha]] and [[beta]].",
                tools = listOf(
                    ToolActivity(
                        id = "t1",
                        name = "knowledge_read",
                        output = """{"note":{"slug":"beta","title":"Beta Note"}}""",
                    ),
                ),
            ),
            ask("u2", "Second"),
            ChatMessage.Assistant(
                key = "a2",
                text = "Also [[gamma]].",
                tools = listOf(
                    ToolActivity(
                        id = "t2",
                        name = "knowledge_search",
                        output = """{"results":[{"slug":"gamma","title":"Gamma Guide"},{"slug":"raw-only"}]}""",
                    ),
                    ToolActivity(
                        id = "t3",
                        name = "terminal",
                        output = """{"slug":"delta","title":"Should Ignore"}""",
                    ),
                ),
            ),
        )
        val citations = listOf(
            Citation("2026-11-02T09:00:00Z", "First", listOf(CitedNote("alpha", "Alpha Note"))),
            Citation("2026-11-02T09:05:00Z", "Second", listOf(CitedNote("untitl", "untitl"))),
        )

        val titles = knownKnowledgeTitles(messages, citations)
        assertEquals(
            mapOf(
                "alpha" to "Alpha Note",
                "beta" to "Beta Note",
                "gamma" to "Gamma Guide",
            ),
            titles,
        )
    }
}
