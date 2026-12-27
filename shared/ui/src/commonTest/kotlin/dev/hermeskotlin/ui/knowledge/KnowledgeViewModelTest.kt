package dev.hermeskotlin.ui.knowledge

import androidx.lifecycle.ViewModelStore
import dev.hermeskotlin.core.gateway.SavedGateway
import dev.hermeskotlin.core.knowledge.IngestLanguage
import dev.hermeskotlin.core.knowledge.IngestModelOption
import dev.hermeskotlin.core.knowledge.IngestPromptPreset
import dev.hermeskotlin.core.knowledge.IngestSettings
import dev.hermeskotlin.core.knowledge.KnowledgeApi
import dev.hermeskotlin.core.knowledge.KnowledgeAvailability
import dev.hermeskotlin.core.knowledge.KnowledgeStore
import dev.hermeskotlin.core.knowledge.NoteSort
import dev.hermeskotlin.core.knowledge.Tag
import dev.hermeskotlin.core.network.createHttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class KnowledgeViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val viewModels = ViewModelStore()
    private val clients = mutableListOf<io.ktor.client.HttpClient>()
    private var nextVm = 0
    private val gatewayA = SavedGateway("https://a.example.ts.net")
    private val gatewayB = SavedGateway("https://b.example.ts.net")
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)
    @AfterTest fun tearDown() {
        viewModels.clear()
        clients.forEach { it.close() }
        clients.clear()
        Dispatchers.resetMain()
    }

    private fun runVmTest(block: suspend kotlinx.coroutines.test.TestScope.() -> Unit) = runTest {
        try {
            block()
        } finally {
            viewModels.clear()
            clients.forEach { it.close() }
            clients.clear()
            realDelay(30)
        }
    }

    private fun track(vm: KnowledgeViewModel): KnowledgeViewModel = vm.also { viewModels.put("vm-${nextVm++}", it) }

    private fun noteJson(slug: String, title: String, type: String = "note", tags: String = "[]", body: String = "Body of $title") =
        """{"slug":"$slug","title":"$title","type":"$type","status":"active","tags":$tags,"summary":"About $title.","created_at":"2026-11-01T08:00:00Z","updated_at":"2026-11-02T09:00:00Z","body":${Json.encodeToString(kotlinx.serialization.serializer<String>(), body)},"links":[]}"""

    /** Lock-free snapshot list so test assertions can iterate while MockEngine appends on Dispatchers.Default. */
    private class SnapshotList<T> : Iterable<T> {
        private val items = MutableStateFlow<List<T>>(emptyList())
        val size: Int get() = items.value.size
        fun isEmpty(): Boolean = items.value.isEmpty()
        fun clear() { items.value = emptyList() }
        operator fun plusAssign(item: T) { items.update { it + item } }
        override fun iterator(): Iterator<T> = items.value.iterator()
        override fun toString(): String = items.value.toString()
    }

    /** A made-up gateway: a handful of notes, a log of what was asked, and gates to hold answers back. */
    private class Server(val json: io.ktor.http.Headers) {
        val lock = Mutex()
        val notes = linkedMapOf(
            "deep-work" to Triple("Deep work", "concept", listOf("focus")),
            "morning-run" to Triple("Morning run", "experience", listOf("health", "focus")),
            "flow" to Triple("Flow", "concept", emptyList<String>()),
        )
        val noteSources = mutableMapOf("deep-work" to "src-42", "flow" to "src-42")
        val customTypes = mutableListOf<Pair<String, String>>()
        val log = SnapshotList<String>()
        val bodies = SnapshotList<String>()
        var pluginInstalled = true
        var fail = false
        val gates = mutableListOf<Pair<String, CompletableDeferred<Unit>>>()

        /** Holds back every request whose log line contains [match], until the returned gate is completed. */
        fun hold(match: String): CompletableDeferred<Unit> = CompletableDeferred<Unit>().also { gates += match to it }
        var nextSlug = "new-note"
        var nextAssetId = 42
        var ingestUnsupported = false
        var ingestAnalyzeStartJson: String =
            """{"job_id":"job-1","status":"analyzing","step":"extracting","progress_current":1,"progress_total":3,"language":"vi"}"""
        var ingestJobsListJson: String = """{"jobs":[]}"""
        val ingestJobPolls = mutableListOf<String>()
        var ingestLastJobJson: String = ingestAnalyzeStartJson
        var ingestCommitStartJson: String =
            """{"job_id":"job-1","status":"committing","step":"writing","progress_current":1,"progress_total":2,"language":"vi"}"""
        var lastCommitBody: String? = null
        var lastAnalyzeBody: String? = null
        var lastSettingsPutBody: String? = null
        val cancelledIngestJobs = SnapshotList<String>()
        var onIngestCancelled: CompletableDeferred<String>? = null
        var ingestDefaultPresetId = "first-principles"
        var ingestDefaultPromptPrefix = "Analyze from first principles."
        var ingestDefaultModel = "auto"
        val ingestBuiltInPresets = listOf(
            IngestPromptPreset(
                id = "first-principles",
                name = "First Principles",
                description = "Break down to fundamentals",
                promptPrefix = "Analyze from first principles.",
                builtIn = true,
            ),
            IngestPromptPreset(
                id = "executive",
                name = "Executive Brief",
                description = "Key decisions and trade-offs",
                promptPrefix = "Summarize decisions, trade-offs, and metrics.",
                builtIn = true,
            ),
        )
        val ingestCustomPresets = mutableListOf<IngestPromptPreset>()
        val ingestAvailableModels = listOf(
            IngestModelOption(id = "auto", label = "Auto (Gateway default)"),
            IngestModelOption(
                id = "anthropic/claude-sonnet-4",
                label = "Claude Sonnet 4",
                provider = "anthropic",
                model = "claude-sonnet-4",
            ),
        )
        private val settingsJson = Json { encodeDefaults = true }

        fun ingestSettingsJson(): String = settingsJson.encodeToString(
            IngestSettings.serializer(),
            IngestSettings(
                defaultPresetId = ingestDefaultPresetId,
                defaultPromptPrefix = ingestDefaultPromptPrefix,
                defaultModel = ingestDefaultModel,
                presets = ingestBuiltInPresets + ingestCustomPresets,
                availableModels = ingestAvailableModels,
            ),
        )

        fun summary(slug: String): String {
            val (title, type, tags) = notes.getValue(slug)
            return """{"slug":"$slug","title":"$title","type":"$type","tags":[${tags.joinToString(",") { "\"$it\"" }}],"summary":"About $title."}"""
        }
    }

    private class Harness(val server: Server, val vm: KnowledgeViewModel, val store: KnowledgeStore)

    private fun harness(
        connected: kotlinx.coroutines.flow.Flow<Boolean> = kotlinx.coroutines.flow.emptyFlow(),
        server: Server = Server(json),
        ingestPollIntervalMs: Long = 50L,
    ): Harness {
        val client = createHttpClient(
            MockEngine { req ->
                val host = req.url.host.substringBefore('.')
                val path = req.url.encodedPath.removePrefix("/api/plugins/motherbase-knowledge/")
                val line = "${req.method.value} $host/$path?${req.url.encodedQuery}"
                val bodyText = if (req.method != HttpMethod.Get) req.body.toByteArray().decodeToString() else null
                val matchingGates = server.lock.withLock {
                    server.log += line
                    if (bodyText != null) server.bodies += bodyText
                    server.gates.filter { line.contains(it.first) }.map { it.second }
                }
                if (!server.pluginInstalled) return@MockEngine respond("""{"detail":"Not Found"}""", HttpStatusCode.NotFound, json)
                if (server.fail) return@MockEngine respond("""{"detail":"database is locked"}""", HttpStatusCode.InternalServerError, json)
                matchingGates.forEach { it.await() }
                server.lock.withLock { reply(server, req, path) }
            },
        ).also { clients += it }
        val api = KnowledgeApi(client)
        val store = KnowledgeStore(api)
        return Harness(
            server,
            track(KnowledgeViewModel(api, store, connected, searchDebounceMs = 300, ingestPollIntervalMs = ingestPollIntervalMs)),
            store,
        )
    }

    private fun io.ktor.client.engine.mock.MockRequestHandleScope.reply(server: Server, req: HttpRequestData, path: String) = when {
        path == "health" -> respond("""{"ok":true}""", HttpStatusCode.OK, json)
        path == "tags" -> respond("""{"tags":[{"name":"focus","count":2},{"name":"health","count":1},{"name":"focus-time","count":0}]}""", HttpStatusCode.OK, json)
        path == "types" && req.method == HttpMethod.Get -> respond(
            """{"types":[${server.customTypes.joinToString(",") { """{"key":"${it.first}","label":"${it.second}","built_in":false,"count":0}""" }}]}""",
            HttpStatusCode.OK, json,
        )
        path.startsWith("types/") && req.method == HttpMethod.Put -> {
            val key = path.removePrefix("types/")
            val sent = Json.parseToJsonElement(server.bodies.last()).jsonObject
            val label = sent["label"]?.jsonPrimitive?.content ?: key
            server.customTypes.removeAll { it.first == key }
            server.customTypes += key to label
            respond("""{"type":{"key":"$key","label":"$label","built_in":false,"count":0}}""", HttpStatusCode.OK, json)
        }
        path == "assets" && req.method == HttpMethod.Post -> {
            val filename = req.url.parameters["filename"] ?: "file.bin"
            val assetId = server.nextAssetId++
            val isImg = !filename.endsWith(".pdf", ignoreCase = true)
            val mime = if (isImg) "image/png" else "application/pdf"
            respond(
                """{"asset_id":$assetId,"mime":"$mime","filename":"$filename","size_bytes":4,"is_image":$isImg,"markdown":"![$filename](kn-asset:$assetId)"}""",
                HttpStatusCode.OK, json,
            )
        }
        path == "ingest/settings" && req.method == HttpMethod.Get -> {
            if (server.ingestUnsupported) respond("""{"detail":"Not Found"}""", HttpStatusCode.NotFound, json)
            else respond(server.ingestSettingsJson(), HttpStatusCode.OK, json)
        }
        path == "ingest/settings" && req.method == HttpMethod.Put -> {
            val raw = server.bodies.last()
            server.lastSettingsPutBody = raw
            val sent = Json.parseToJsonElement(raw).jsonObject
            sent["default_preset_id"]?.jsonPrimitive?.content?.let { server.ingestDefaultPresetId = it }
            sent["default_prompt_prefix"]?.jsonPrimitive?.content?.let { server.ingestDefaultPromptPrefix = it }
            sent["default_model"]?.jsonPrimitive?.content?.let { server.ingestDefaultModel = it }
            sent["custom_presets"]?.jsonArray?.let { arr ->
                server.ingestCustomPresets.clear()
                arr.forEachIndexed { idx, el ->
                    val obj = el.jsonObject
                    val id = obj["id"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: "custom-${idx + 1}"
                    server.ingestCustomPresets += IngestPromptPreset(
                        id = id,
                        name = obj["name"]?.jsonPrimitive?.content.orEmpty(),
                        description = obj["description"]?.jsonPrimitive?.content.orEmpty(),
                        promptPrefix = obj["prompt_prefix"]?.jsonPrimitive?.content.orEmpty(),
                        builtIn = false,
                    )
                }
            }
            respond(server.ingestSettingsJson(), HttpStatusCode.OK, json)
        }
        path == "ingest/analyze" && req.method == HttpMethod.Post -> {
            server.lastAnalyzeBody = server.bodies.last()
            if (server.ingestUnsupported) respond("""{"detail":"Not Found"}""", HttpStatusCode.NotFound, json)
            else respond(server.ingestAnalyzeStartJson, HttpStatusCode.Accepted, json)
        }
        path.startsWith("ingest/jobs/") && path.endsWith("/commit") && req.method == HttpMethod.Post -> {
            server.lastCommitBody = server.bodies.last()
            respond(server.ingestCommitStartJson, HttpStatusCode.Accepted, json)
        }
        path == "ingest/jobs" && req.method == HttpMethod.Get -> {
            if (server.ingestUnsupported) respond("""{"detail":"Not Found"}""", HttpStatusCode.NotFound, json)
            else respond(server.ingestJobsListJson, HttpStatusCode.OK, json)
        }
        path.startsWith("ingest/jobs/") && req.method == HttpMethod.Get -> {
            val payload = if (server.ingestJobPolls.isNotEmpty()) {
                server.ingestJobPolls.removeAt(0).also { server.ingestLastJobJson = it }
            } else {
                server.ingestLastJobJson
            }
            respond(payload, HttpStatusCode.OK, json)
        }
        path.startsWith("ingest/jobs/") && req.method == HttpMethod.Delete -> {
            val jobId = path.removePrefix("ingest/jobs/")
            server.cancelledIngestJobs += jobId
            server.onIngestCancelled?.complete(jobId)
            respond("""{"cancelled":true}""", HttpStatusCode.OK, json)
        }
        path == "enrich" && req.method == HttpMethod.Post -> {
            val sent = Json.parseToJsonElement(server.bodies.last()).jsonObject
            val synthesize = sent["synthesize"]?.jsonPrimitive?.booleanOrNull == true
            val synthJson = if (synthesize) ""","enrichment_markdown":"## Connections\nSee [[deep-work|Deep work]].","synthesized_by":"test-model"""" else ""
            respond(
                """{"suggestions":[{"slug":"deep-work","title":"Deep work","type":"concept","tags":["focus"],"snippet":"Focus deeply","score":0.92},{"slug":"flow","title":"Flow","type":"concept","tags":[],"snippet":"Total absorption","score":0.85},{"slug":"morning-run","title":"Morning run","type":"experience","tags":["health"],"snippet":"Morning clarity","score":0.75},{"slug":"extra","title":"Extra note","type":"note","tags":[],"snippet":"Fourth item","score":0.50}],"suggested_tags":["focus","productivity"]$synthJson}""",
                HttpStatusCode.OK, json,
            )
        }
        path == "notes" && req.method == HttpMethod.Get -> {
            val q = req.url.parameters["q"]
            val tag = req.url.parameters["tag"]
            val type = req.url.parameters["type"]
            val sourceId = req.url.parameters["source_id"]
            val shown = server.notes.filter { (slug, n) ->
                (q == null || n.first.contains(q, ignoreCase = true)) &&
                    (tag == null || tag in n.third) &&
                    (type == null || type == n.second) &&
                    (sourceId == null || server.noteSources[slug] == sourceId)
            }.keys
            respond("""{"notes":[${shown.joinToString(",") { server.summary(it) }}],"total":${shown.size}}""", HttpStatusCode.OK, json)
        }
        path == "notes" && req.method == HttpMethod.Post -> {
            val sent = Json.parseToJsonElement(server.bodies.last()).jsonObject
            val title = sent["title"]!!.jsonPrimitive.content
            server.notes[server.nextSlug] = Triple(title, sent["type"]!!.jsonPrimitive.content, emptyList())
            respond("""{"note":${noteJson(server.nextSlug, title)}}""", HttpStatusCode.Created, json)
        }
        path == "graph" -> {
            val tag = req.url.parameters["tag"]
            val center = req.url.parameters["center"]
            val links = listOf("deep-work" to "flow", "morning-run" to "flow", "deep-work" to "deep-work")
            var slugs = server.notes.filter { (_, n) -> tag == null || tag in n.third }.keys
            if (center != null) {
                slugs = slugs.filter { it == center || links.any { (a, b) -> (a == center && b == it) || (b == center && a == it) } }.toSet()
            }
            val edges = links.filter { (a, b) -> a in slugs && b in slugs }
            respond(
                """{"nodes":[${slugs.joinToString(",") { "{\"slug\":\"$it\",\"title\":\"${server.notes.getValue(it).first}\",\"type\":\"${server.notes.getValue(it).second}\",\"tags\":[],\"degree\":1}" }}],"edges":[${edges.joinToString(",") { "{\"source\":\"${it.first}\",\"target\":\"${it.second}\"}" }}]}""",
                HttpStatusCode.OK, json,
            )
        }
        path.startsWith("notes/") -> {
            val slug = path.removePrefix("notes/")
            if (slug !in server.notes) respond("""{"detail":"No note"}""", HttpStatusCode.NotFound, json)
            else when (req.method) {
                HttpMethod.Get -> respond(
                    """{"note":${noteJson(slug, server.notes.getValue(slug).first)},"backlinks":[${server.summary("flow")}],"related":[]}""",
                    HttpStatusCode.OK, json,
                )
                HttpMethod.Patch -> {
                    val sent = Json.parseToJsonElement(server.bodies.last()).jsonObject
                    val old = server.notes.getValue(slug)
                    val title = sent["title"]?.jsonPrimitive?.content ?: old.first
                    server.notes[slug] = Triple(title, old.second, old.third)
                    respond("""{"note":${noteJson(slug, title)}}""", HttpStatusCode.OK, json)
                }
                else -> {
                    server.notes.remove(slug)
                    respond("""{"deleted":true}""", HttpStatusCode.OK, json)
                }
            }
        }
        else -> respond("{}", HttpStatusCode.NotFound, json)
    }

    /** Waits in real time: the gateway's answers come from another thread, which a test's virtual clock knows nothing of. */
    private suspend fun Harness.until(check: (KnowledgeUiState) -> Boolean): KnowledgeUiState = vm.state.untilReal(check)

    private suspend fun kotlinx.coroutines.flow.StateFlow<KnowledgeUiState>.untilReal(check: (KnowledgeUiState) -> Boolean): KnowledgeUiState =
        withContext(Dispatchers.Default) { withTimeout(5_000) { first(check) } }

    /** Gives a late answer, if one is coming, the time to arrive. */
    private suspend fun realDelay(ms: Long) = withContext(Dispatchers.Default) { delay(ms) }

    /** Advances virtual time in steps while allowing MockEngine responses on Dispatchers.Default to settle. */
    private suspend fun Harness.pollUntil(stepMs: Long = 50L, check: (KnowledgeUiState) -> Boolean): KnowledgeUiState {
        repeat(40) {
            if (check(vm.state.value)) return vm.state.value
            delay(stepMs)
            realDelay(20)
            if (check(vm.state.value)) return vm.state.value
        }
        return until(check)
    }

    private suspend fun Harness.ready(gateway: SavedGateway = gatewayA): KnowledgeUiState {
        vm.bind(gateway)
        return until {
            !it.loading &&
                it.notes.isNotEmpty() &&
                it.tags.isNotEmpty() &&
                it.availability != KnowledgeAvailability.Unknown
        }
    }

    @Test
    fun bindingLoadsTheNotesAndTheTagsMostUsedFirst() = runVmTest {
        val h = harness()
        val s = h.ready()
        assertEquals(listOf("deep-work", "morning-run", "flow"), s.notes.map { it.slug })
        assertEquals(3, s.total)
        assertEquals(listOf("focus", "health", "focus-time"), s.tags.map { it.name })
        assertEquals(KnowledgeAvailability.Present, h.until { it.availability == KnowledgeAvailability.Present }.availability)
        // Binding the same gateway again asks nothing new.
        val asked = h.server.log.size
        h.vm.bind(gatewayA)
        assertEquals(asked, h.server.log.size)
    }

    @Test
    fun searchWaitsForTheUserToStopTypingAndAsksOnce() = runVmTest {
        val h = harness()
        h.ready()
        h.server.log.clear()
        h.vm.setQuery("r")
        h.vm.setQuery("ru")
        h.vm.setQuery("run")
        delay(299)
        assertTrue(h.server.log.none { "q=" in it }, "asked before the pause: ${h.server.log}")
        delay(2)
        val s = h.until { !it.loading && it.query == "run" && it.notes.size == 1 }
        assertEquals("morning-run", s.notes.single().slug)
        assertEquals(1, h.server.log.count { "notes?" in it && "q=run" in it }, h.server.log.toString())
        // Emptying the box shows the whole list again at once.
        h.vm.setQuery("")
        assertEquals(3, h.until { it.notes.size == 3 && !it.loading }.notes.size)
    }

    @Test
    fun anOlderSearchAnswerNeverReplacesANewerOne() = runVmTest {
        val h = harness()
        h.ready()
        val slow = h.server.hold("type=concept")
        h.vm.setType("concept")
        // The first request is held back; the user changes the filter again, and that one answers at once.
        h.vm.setType("experience")
        val s = h.until { !it.loading && it.type == "experience" }
        assertEquals(listOf("morning-run"), s.notes.map { it.slug })
        slow.complete(Unit)
        realDelay(200)
        assertEquals(listOf("morning-run"), h.vm.state.value.notes.map { it.slug })
    }

    @Test
    fun tagTypeAndSortGoToTheGatewayAndClearOnRequest() = runVmTest {
        val h = harness()
        h.ready()
        h.server.log.clear()
        h.vm.setTag("focus")
        h.until { !it.loading && it.notes.size == 2 }
        h.vm.setType("experience")
        assertEquals(listOf("morning-run"), h.until { !it.loading && it.notes.size == 1 }.notes.map { it.slug })
        h.vm.setSort(NoteSort.Title)
        h.until { !it.loading && it.sort == NoteSort.Title }
        assertTrue(h.server.log.any { "tag=focus" in it && "type=experience" in it && "sort=title" in it }, h.server.log.toString())
        h.vm.clearFilters()
        val s = h.until { !it.loading && it.notes.size == 3 }
        assertNull(s.tag)
        assertNull(s.type)
    }

    @Test
    fun openingANoteLoadsItWithItsBacklinks() = runVmTest {
        val h = harness()
        val s = h.ready()
        h.vm.openNote("deep-work", s.notes.first())
        assertEquals("Deep work", h.vm.state.value.open?.title)
        val open = h.until { it.open?.detail != null }.open!!
        assertEquals(listOf("flow"), open.detail!!.backlinks.map { it.slug })
        assertFalse(open.loading)
    }

    @Test
    fun aLinkToANoteThatDoesNotExistSaysSoAndOffersToWriteIt() = runVmTest {
        val h = harness()
        h.ready()
        h.vm.openNote("not-written-yet")
        val open = h.until { it.open?.missing == true }.open!!
        assertNull(open.detail)
        h.vm.startCreate(title = "Not written yet", slug = "not-written-yet")
        val draft = h.vm.state.value.draft!!
        assertEquals("not-written-yet", draft.wantedSlug)
        assertEquals("Not written yet", draft.title)
    }

    @Test
    fun backStepsOutOfALinkedNoteToTheOneItWasLinkedFrom() = runVmTest {
        val h = harness()
        h.ready()
        h.vm.openNote("deep-work")
        h.until { it.open?.detail != null }
        h.vm.openNote("flow")
        assertEquals("flow", h.until { it.open?.detail?.note?.slug == "flow" }.open?.slug)
        assertTrue(h.vm.back())
        assertEquals("deep-work", h.until { it.open?.detail?.note?.slug == "deep-work" }.open?.slug)
        assertTrue(h.vm.back())
        assertNull(h.vm.state.value.open)
        assertFalse(h.vm.back())
    }

    @Test
    fun creatingANoteSavesItOnceEvenOnADoubleTapAndOpensIt() = runVmTest {
        val h = harness()
        h.ready()
        val gate = h.server.hold("POST a/notes")
        h.vm.startCreate()
        h.vm.setDraftTitle("  Cold showers ")
        h.vm.setDraftBody("Tried it for a week.")
        h.vm.setDraftType("experience")
        h.vm.addDraftTag("#Health")
        h.vm.addDraftTag("health")
        h.vm.addDraftTag("  ")
        h.vm.save()
        h.vm.save()
        assertTrue(h.vm.state.value.saving)
        gate.complete(Unit)
        val s = h.until { it.draft == null && it.open?.detail != null && !it.loading }
        assertEquals(1, h.server.log.count { it.startsWith("POST") }, h.server.log.toString())
        val sent = Json.parseToJsonElement(h.server.bodies.single()).jsonObject
        assertEquals("Cold showers", sent["title"]!!.jsonPrimitive.content)
        assertEquals("experience", sent["type"]!!.jsonPrimitive.content)
        assertEquals("[\"health\"]", sent["tags"].toString())
        assertEquals("new-note", s.open?.slug)
        assertFalse(s.saving)
        // The list shows the new note too.
        assertTrue(h.until { n -> n.notes.any { it.slug == "new-note" } }.notes.isNotEmpty())
    }

    @Test
    fun aNewNoteNeedsATitle() = runVmTest {
        val h = harness()
        h.ready()
        h.server.log.clear()
        h.vm.startCreate()
        h.vm.setDraftBody("Just a body")
        h.vm.save()
        assertTrue(h.vm.state.value.titleMissing)
        assertTrue(h.server.log.isEmpty())
        h.vm.setDraftTitle("Now a title")
        assertFalse(h.vm.state.value.titleMissing)
    }

    @Test
    fun aFailedSaveKeepsTheEditorAndSaysWhy() = runVmTest {
        val h = harness()
        h.ready()
        h.vm.startCreate()
        h.vm.setDraftTitle("Won't save")
        h.server.fail = true
        h.vm.save()
        val s = h.until { it.error != null }
        assertEquals(KnowledgeErrorKind.Save, s.error?.kind)
        assertTrue(s.error?.why.orEmpty().contains("database is locked"), s.error?.why)
        assertNotNull(s.draft)
        assertFalse(s.saving)
        // The user can try again.
        h.server.fail = false
        h.vm.save()
        h.until { it.draft == null }
    }

    @Test
    fun editingSendsOnlyWhatChangedAndNothingWhenNothingDid() = runVmTest {
        val h = harness()
        h.ready()
        h.vm.openNote("flow")
        h.until { it.open?.detail != null }
        h.vm.startEdit()
        h.server.log.clear()
        h.vm.save()
        assertTrue(h.server.log.none { it.startsWith("PATCH") })
        assertNull(h.vm.state.value.draft)

        h.vm.startEdit()
        h.vm.setDraftTitle("Flow state")
        h.vm.save()
        val s = h.until { it.draft == null && it.open?.detail?.note?.title == "Flow state" && it.notes.firstOrNull { n -> n.slug == "flow" }?.title == "Flow state" }
        assertEquals(1, h.server.log.count { it.startsWith("PATCH") })
        assertEquals(setOf("title"), Json.parseToJsonElement(h.server.bodies.single()).jsonObject.keys)
        assertEquals("Flow state", s.notes.first { it.slug == "flow" }.title)
    }

    @Test
    fun leavingAnEditorWithTypedTextAsksFirst() = runVmTest {
        val h = harness()
        h.ready()
        h.vm.startCreate()
        h.vm.cancelEdit()
        assertNull(h.vm.state.value.draft) // nothing typed: just closes
        h.vm.startCreate()
        h.vm.setDraftTitle("Half a thought")
        assertTrue(h.vm.back())
        assertTrue(h.vm.state.value.confirmDiscard)
        assertNotNull(h.vm.state.value.draft)
        h.vm.keepEditing()
        assertFalse(h.vm.state.value.confirmDiscard)
        h.vm.cancelEdit()
        h.vm.discardDraft()
        assertNull(h.vm.state.value.draft)
    }

    @Test
    fun deletingAsksFirstAndHappensOnce() = runVmTest {
        val h = harness()
        h.ready()
        h.vm.openNote("flow")
        h.until { it.open?.detail != null }
        h.server.log.clear()
        h.vm.askDelete()
        assertTrue(h.vm.state.value.confirmDelete)
        assertTrue(h.server.log.none { it.startsWith("DELETE") })
        h.vm.dismissDelete()
        assertFalse(h.vm.state.value.confirmDelete)
        h.vm.askDelete()
        val gate = h.server.hold("DELETE a/notes/flow")
        h.vm.confirmDelete()
        h.vm.confirmDelete()
        gate.complete(Unit)
        val s = h.until { !it.deleting && it.open == null }
        assertEquals(1, h.server.log.count { it.startsWith("DELETE") })
        assertEquals(listOf("deep-work", "morning-run"), s.notes.map { it.slug })
        assertEquals(2, s.total)
    }

    @Test
    fun anAnswerFromTheGatewayTheUserLeftIsDropped() = runVmTest {
        val h = harness()
        // Gateway A's list is held back.
        val gate = h.server.hold("GET a/notes?")
        h.vm.bind(gatewayA)
        h.vm.bind(gatewayB)
        val s = h.until { !it.loading && it.notes.isNotEmpty() }
        assertEquals(3, s.notes.size)
        h.server.notes.clear()
        gate.complete(Unit)
        realDelay(200)
        // A's answer (it had the three notes too, but was read after clearing) must not touch B's screen.
        assertEquals(3, h.vm.state.value.notes.size)
        assertTrue(h.server.log.any { it.contains("b/notes") })
    }

    @Test
    fun aSaveThatFinishesAfterSwitchingGatewayChangesNothing() = runVmTest {
        val h = harness()
        h.ready()
        val gate = h.server.hold("POST a/notes")
        h.vm.startCreate()
        h.vm.setDraftTitle("Late")
        h.vm.save()
        h.vm.bind(gatewayB)
        h.until { !it.loading && it.notes.isNotEmpty() }
        gate.complete(Unit)
        realDelay(200)
        val s = h.vm.state.value
        assertNull(s.open)
        assertNull(s.draft)
        assertFalse(s.saving)
    }

    @Test
    fun aGatewayWithoutThePluginIsReportedAsSuchNotAsAnError() = runVmTest {
        val h = harness(server = Server(json).also { it.pluginInstalled = false })
        h.vm.bind(gatewayA)
        val s = h.until { it.availability == KnowledgeAvailability.Missing && !it.loading }
        assertNull(s.listError)
        assertTrue(s.notes.isEmpty())
    }

    @Test
    fun aListThatFailsSaysWhyAndReloadRecovers() = runVmTest {
        val server = Server(json).also { it.fail = true }
        val h = harness(server = server)
        h.vm.bind(gatewayA)
        val s = h.until { it.listError != null }
        assertTrue(s.listError!!.contains("database is locked"))
        assertEquals(KnowledgeAvailability.Unknown, s.availability)
        server.fail = false
        h.vm.reload()
        h.until { it.listError == null && it.notes.size == 3 }
    }

    @Test
    fun aReturnedConnectionReloadsWhatIsOnScreen() = runVmTest {
        val up = MutableStateFlow(true)
        val h = harness(connected = up)
        h.ready()
        h.vm.openNote("flow")
        h.until { it.open?.detail != null }
        h.server.log.clear()
        up.value = false
        assertTrue(h.server.log.isEmpty())
        up.value = true
        h.until { h.server.log.any { it.contains("notes/flow") } && h.server.log.any { it.contains("/notes?") } }
    }

    @Test
    fun anExpiredSignInIsPassedOn() = runVmTest {
        val client = createHttpClient(MockEngine { respond("{}", HttpStatusCode.Unauthorized, json) }).also { clients += it }
        val api = KnowledgeApi(client)
        val vm = track(KnowledgeViewModel(api, KnowledgeStore(api)))
        vm.bind(gatewayA)
        vm.state.untilReal { it.sessionExpired }
        vm.consumeSessionExpired()
        assertFalse(vm.state.value.sessionExpired)
    }

    @Test
    fun loadMoreAppendsTheNextPageWithoutRepeats() = runVmTest {
        var offsets = mutableListOf<String?>()
        val client = createHttpClient(
            MockEngine { req ->
                val path = req.url.encodedPath.substringAfterLast('/')
                when (path) {
                    "notes" -> {
                        val offset = req.url.parameters["offset"]
                        offsets += offset
                        val items = if (offset == "0") listOf("a", "b") else listOf("b", "c")
                        respond(
                            """{"notes":[${items.joinToString(",") { """{"slug":"$it","title":"T $it"}""" }}],"total":3}""",
                            HttpStatusCode.OK, json,
                        )
                    }
                    "tags" -> respond("""{"tags":[]}""", HttpStatusCode.OK, json)
                    else -> respond("{}", HttpStatusCode.OK, json)
                }
            },
        )
        val api = KnowledgeApi(client)
        val vm = track(KnowledgeViewModel(api, KnowledgeStore(api)))
        vm.bind(gatewayA)
        vm.state.untilReal { !it.loading && it.notes.size == 2 }
        assertTrue(vm.state.value.hasMore)
        vm.loadMore()
        val s = vm.state.untilReal { !it.loadingMore && it.notes.size == 3 }
        assertEquals(listOf("a", "b", "c"), s.notes.map { it.slug })
        assertFalse(s.hasMore)
        assertEquals(listOf<String?>("0", "2"), offsets)
    }

    @Test
    fun tagSuggestionsStartWithWhatIsTypedAndSkipWhatIsTaken() {
        val all = listOf(Tag("focus", count = 5), Tag("deep-focus", count = 3), Tag("health", count = 2), Tag("focus-time", count = 1))
        assertEquals(listOf("focus", "focus-time", "deep-focus"), tagSuggestions(all, "Foc", emptyList()).map { it.name })
        assertEquals(listOf("focus-time", "deep-focus"), tagSuggestions(all, "#foc", listOf("Focus")).map { it.name })
        assertEquals(emptyList(), tagSuggestions(all, "  ", emptyList()))
        assertEquals(emptyList(), tagSuggestions(all, "zzz", emptyList()))
        assertEquals(1, tagSuggestions(all, "f", emptyList(), max = 1).size)
    }

    @Test
    fun tagsAreTidied() {
        assertEquals("deep-work", normalizeTag("  #Deep  Work "))
        assertNull(normalizeTag(" # "))
        assertNull(normalizeTag(""))
        assertEquals("tiếng-việt", normalizeTag("Tiếng Việt"))
    }

    // --- the graph

    @Test
    fun showingTheGraphLoadsAllNotesPlacedAndDropsDuplicateLinks() = runVmTest {
        val h = harness()
        h.ready()
        h.vm.showGraph(true)
        val graph = h.until { it.graph.placed != null }.graph
        assertFalse(graph.loading)
        val placed = graph.placed!!
        assertEquals(3, placed.size)
        // The self-loop the gateway sent is dropped; the two real links stay.
        assertEquals(2, placed.edgeCount)
        assertTrue(placed.xs.all { it in -1f..1f } && placed.ys.all { it in -1f..1f })
        assertTrue(h.server.log.any { it.startsWith("GET a/graph?") && "center" !in it })
    }

    @Test
    fun theGraphTagFilterAsksForThatTagOnly() = runVmTest {
        val h = harness()
        h.ready()
        h.vm.showGraph(true)
        h.until { it.graph.placed?.size == 3 }
        h.vm.setGraphTag("focus")
        val graph = h.until { it.graph.tag == "focus" && it.graph.placed?.size == 2 && !it.graph.loading }.graph
        assertEquals(setOf("deep-work", "morning-run"), graph.placed!!.nodes.map { it.slug }.toSet())
        assertTrue(h.server.log.any { "graph?" in it && "tag=focus" in it })
        // The list's own filter is not touched.
        assertNull(h.vm.state.value.tag)
    }

    @Test
    fun theLocalGraphAsksForTheNoteAndTheDepthChosen() = runVmTest {
        val h = harness()
        h.ready()
        h.vm.openNote("deep-work")
        h.vm.loadLocalGraph("deep-work")
        val local = h.until { it.localGraph?.placed != null && it.localGraph?.loading == false }.localGraph!!
        assertEquals(setOf("deep-work", "flow"), local.placed!!.nodes.map { it.slug }.toSet())
        assertTrue(h.server.log.any { "center=deep-work" in it && "depth=1" in it })
        h.vm.setLocalDepth(2)
        h.until { it.localGraph?.depth == 2 && it.localGraph?.loading == false }
        assertTrue(h.server.log.any { "center=deep-work" in it && "depth=2" in it })
    }

    @Test
    fun aReloadOfTheSameGraphKeepsTheLayoutAndANewLinkMakesANewOne() = runVmTest {
        val h = harness()
        h.ready()
        h.vm.showGraph(true)
        val first = h.until { it.graph.placed != null }.graph.placed!!
        h.vm.showGraph(false)
        h.vm.showGraph(true)
        h.until { it.graph.placed != null && !it.graph.loading }
        assertTrue(first === h.vm.state.value.graph.placed, "the same links should reuse the layout")
        h.server.notes["new-one"] = Triple("New one", "note", emptyList())
        h.vm.reload()
        val second = h.until { it.graph.placed?.size == 4 && !it.graph.loading }.graph.placed!!
        assertTrue(first !== second)
    }

    @Test
    fun aGraphAnswerAfterSwitchingGatewayIsDropped() = runVmTest {
        val h = harness()
        h.ready()
        val slow = h.server.hold("GET a/graph")
        h.vm.showGraph(true)
        h.vm.bind(gatewayB)
        assertNull(h.vm.state.value.graph.placed)
        slow.complete(Unit)
        realDelay(300)
        assertFalse(h.vm.state.value.showGraph)
        assertNull(h.vm.state.value.graph.placed)
    }

    @Test
    fun aLocalGraphAnswerAfterSwitchingGatewayIsDropped() = runVmTest {
        val h = harness()
        h.ready()
        val slow = h.server.hold("GET a/graph")
        h.vm.loadLocalGraph("deep-work")
        h.vm.bind(gatewayB)
        slow.complete(Unit)
        realDelay(300)
        assertNull(h.vm.state.value.localGraph)
    }

    @Test
    fun aGatewayWithoutThePluginHasNoGraph() = runVmTest {
        val h = harness()
        h.server.pluginInstalled = false
        h.vm.bind(gatewayA)
        h.vm.showGraph(true)
        val s = h.until { it.availability == KnowledgeAvailability.Missing && !it.graph.loading }
        assertNull(s.graph.placed)
        assertNull(s.graph.error)
    }

    @Test
    fun aFailedGraphSaysWhyAndLoadsAgainOnReload() = runVmTest {
        val h = harness()
        h.ready()
        h.server.fail = true
        h.vm.showGraph(true)
        val failed = h.until { it.graph.error != null }.graph
        assertTrue(failed.error!!.endsWith("database is locked"), failed.error)
        h.server.fail = false
        h.vm.reload()
        assertNotNull(h.until { it.graph.placed != null }.graph.placed)
    }

    @Test
    fun filterBySourcePassesSourceIdToListNotesAndMarksFiltered() = runVmTest {
        val h = harness()
        h.ready()
        h.server.log.clear()
        h.vm.filterBySource("src-42", "Cal Newport Podcast")
        val s = h.until { !it.loading && it.sourceId == "src-42" }
        assertTrue(s.filtered)
        assertEquals("Cal Newport Podcast", s.sourceTitle)
        assertEquals(listOf("deep-work", "flow"), s.notes.map { it.slug })
        assertTrue(h.server.log.any { "notes?" in it && "source_id=src-42" in it }, h.server.log.toString())

        h.vm.clearSourceFilter()
        val cleared = h.until { !it.loading && it.sourceId == null }
        assertFalse(cleared.filtered)
        assertNull(cleared.sourceTitle)
        assertEquals(3, cleared.notes.size)
    }

    @Test
    fun createTypeNormalizesKeyCallsPutTypeAndUpdatesStateAndDraft() = runVmTest {
        assertEquals("case-study", normalizeTypeKey("  Case Study! "))
        assertEquals("phan-tich", normalizeTypeKey("Phân Tích"))
        assertEquals("custom-type", normalizeTypeKey("---"))

        val h = harness()
        h.ready()
        h.vm.startCreate(title = "My Note")
        val created = CompletableDeferred<String>()
        h.vm.createType("Decision Log") { created.complete(it) }
        val s = h.until { it.types.any { t -> t.key == "decision-log" } }
        val createdKey = withContext(Dispatchers.Default) { withTimeout(5_000) { created.await() } }
        assertEquals("decision-log", createdKey)
        assertEquals("Decision Log", s.types.first { it.key == "decision-log" }.label)
        assertEquals("decision-log", s.draft?.type)
        assertTrue(h.server.log.any { it.startsWith("PUT a/types/decision-log") }, h.server.log.toString())
    }

    @Test
    fun noteInitialLetterFoldsVietnameseDiacriticsAndNonLetters() {
        assertEquals('D', noteInitialLetter("Định vị"))
        assertEquals('O', noteInitialLetter("Ổ Nướng"))
        assertEquals('A', noteInitialLetter("Ăn sáng"))
        assertEquals('E', noteInitialLetter("Êm đềm"))
        assertEquals('U', noteInitialLetter("Ước mơ"))
        assertEquals('Y', noteInitialLetter("Ý tưởng"))
        assertEquals('#', noteInitialLetter("123"))
        assertEquals('#', noteInitialLetter("   "))
        assertEquals("dinh vi", foldForAlphaSort("Định vị"))
    }

    @Test
    fun titleSortRequestsFullAzPageLimit() = runVmTest {
        val h = harness()
        h.ready()
        h.server.log.clear()
        h.vm.setSort(NoteSort.Title)
        h.until { !it.loading && it.sort == NoteSort.Title }
        assertTrue(h.server.log.any { "notes?" in it && "sort=title" in it && "limit=500" in it }, h.server.log.toString())
    }

    @Test
    fun enrichSuggestionsAndSynthesisAppendNonDestructively() = runVmTest {
        val h = harness()
        h.ready()
        h.vm.startCreate(title = "Working draft")
        val initialBody = "Original paragraph kept intact."
        h.vm.setDraftBody(initialBody)
        h.vm.addDraftTag("focus")

        // Tier 1: fast retrieval suggestions
        h.vm.requestEnrich(synthesize = false)
        val tier1 = h.until { !it.enrich.loading && it.enrich.result != null }
        assertTrue(tier1.enrich.open)
        assertEquals(4, tier1.enrich.result!!.suggestions.size)
        // Top 3 pre-selected
        assertEquals(setOf("deep-work", "flow", "morning-run"), tier1.enrich.selectedSlugs)
        assertEquals(setOf("focus", "productivity"), tier1.enrich.selectedTags)

        val linksBlock = h.vm.appendEnrichLinks("Related ideas & connections")
        assertNotNull(linksBlock)
        val afterLinks = h.vm.state.value
        assertFalse(afterLinks.enrich.open)
        assertTrue(afterLinks.draft!!.body.startsWith(initialBody), afterLinks.draft!!.body)
        assertTrue("[[deep-work|Deep work]]" in afterLinks.draft!!.body)
        assertTrue("[[flow|Flow]]" in afterLinks.draft!!.body)
        assertTrue("[[morning-run|Morning run]]" in afterLinks.draft!!.body)
        assertFalse("[[extra|Extra note]]" in afterLinks.draft!!.body)
        assertEquals(listOf("focus", "productivity"), afterLinks.draft!!.tags)

        // Tier 2: AI synthesis
        val bodyBeforeTier2 = afterLinks.draft!!.body
        h.vm.requestEnrich(synthesize = true)
        val tier2 = h.until { !it.enrich.synthesizing && it.enrich.result?.enrichmentMarkdown != null }
        assertEquals("## Connections\nSee [[deep-work|Deep work]].", tier2.enrich.result!!.enrichmentMarkdown)

        val synthBlock = h.vm.appendEnrichSynthesis()
        assertNotNull(synthBlock)
        val afterSynth = h.vm.state.value
        assertFalse(afterSynth.enrich.open)
        assertTrue(afterSynth.draft!!.body.startsWith(bodyBeforeTier2), afterSynth.draft!!.body)
        assertTrue(afterSynth.draft!!.body.contains("## Connections\nSee [[deep-work|Deep work]]."))
    }

    @Test
    fun uploadAssetTracksStateAndReturnsMarkdown() = runVmTest {
        val h = harness()
        h.ready()
        h.vm.startCreate(title = "With image")
        val uploadedMarkdown = CompletableDeferred<String>()
        h.vm.uploadAsset(byteArrayOf(1, 2, 3, 4), "image/png", "diagram.png") { uploadedMarkdown.complete(it.markdown) }
        h.until { !it.uploadingAsset }
        val markdown = withContext(Dispatchers.Default) { withTimeout(5_000) { uploadedMarkdown.await() } }
        assertEquals("![diagram.png](kn-asset:42)", markdown)
    }

    // --- 2-step AI ingest

    @Test
    fun ingestDefaultsToVietnameseAndManagesUrlsAndAttachments() = runVmTest {
        val h = harness()
        h.ready()
        h.vm.startCreate()
        val initial = h.vm.state.value.ingest
        assertEquals(CreateMode.Manual, initial.mode)
        assertEquals(IngestLanguage.Vi, initial.language)
        assertTrue(initial.crossCheck)
        assertTrue(initial.webSearch)
        assertFalse(initial.canAnalyze)

        h.vm.setCreateMode(CreateMode.Ingest)
        assertEquals(CreateMode.Ingest, h.vm.state.value.ingest.mode)

        // URL validation, trimming, and deduplication
        assertFalse(h.vm.addIngestUrl("ftp://example.com/file"))
        assertFalse(h.vm.addIngestUrl("not-a-url"))
        assertFalse(h.vm.addIngestUrl("https://"))
        assertFalse(h.vm.addIngestUrl("https://example.com/with space"))
        assertTrue(h.vm.addIngestUrl("  https://example.com/article  "))
        assertFalse(h.vm.addIngestUrl("https://example.com/article"))
        assertTrue(h.vm.addIngestUrl("http://example.com/notes"))
        assertEquals(
            listOf("https://example.com/article", "http://example.com/notes"),
            h.vm.state.value.ingest.urls,
        )
        assertTrue(h.vm.state.value.ingest.canAnalyze)

        h.vm.removeIngestUrl("http://example.com/notes")
        assertEquals(listOf("https://example.com/article"), h.vm.state.value.ingest.urls)

        // Attachment upload and removal
        h.vm.uploadIngestAttachment(byteArrayOf(1, 2, 3, 4), "application/pdf", "paper.pdf")
        val afterUpload = h.until { !it.ingest.uploadingAttachment && it.ingest.attachments.size == 1 }.ingest
        assertEquals(42, afterUpload.attachments.single().assetId)
        assertEquals("paper.pdf", afterUpload.attachments.single().filename)
        assertFalse(afterUpload.attachments.single().isImage)

        h.vm.removeIngestAttachment(42)
        assertTrue(h.vm.state.value.ingest.attachments.isEmpty())
    }

    @Test
    fun ingestFullAnalyzeReviewRestorePrunedAndCommitFlow() = runVmTest {
        val h = harness()
        h.ready()
        h.vm.startCreate()
        h.vm.setCreateMode(CreateMode.Ingest)
        h.vm.setIngestContext("Notes on spaced repetition and memory retention")
        assertTrue(h.vm.addIngestUrl("https://example.com/srs"))
        h.vm.uploadIngestAttachment(byteArrayOf(1, 2, 3, 4), "image/png", "curve.png")
        h.until { !it.ingest.uploadingAttachment && it.ingest.attachments.size == 1 }

        val planJson = """{
          "job_id": "job-1",
          "status": "ready_for_review",
          "step": "plan_ready",
          "progress_current": 3,
          "progress_total": 3,
          "language": "vi",
          "plan": {
            "source_title": "Spaced Repetition Guide",
            "source_type": "article",
            "key_takeaways": ["Active recall compounds over time"],
            "creates": [
              {
                "id": "c1",
                "title": "Spaced Repetition",
                "type": "concept",
                "tags": ["focus", "memory-science"],
                "new_tags": ["memory-science", "dropped-tag"],
                "provenance": "source",
                "summary": "Reviewing right before forgetting.",
                "has_mermaid": true
              },
              {
                "id": "c2",
                "title": "Unselected Draft",
                "type": "note",
                "tags": ["focus"],
                "summary": "Will be toggled off."
              }
            ],
            "updates": [
              {
                "id": "u1",
                "slug": "deep-work",
                "title": "Deep work",
                "change_summary": "Link study intervals",
                "has_contradiction": false
              },
              {
                "id": "u2",
                "slug": "flow",
                "title": "Flow",
                "change_summary": "Skipped update"
              }
            ],
            "pruned": [
              {
                "id": "p1",
                "title": "Forgetting Curve",
                "type": "concept",
                "reason": "Overlap with main note",
                "failed_criterion": "distinct",
                "tags": ["focus"]
              }
            ],
            "suggested_new_tags": [
              {"name": "memory-science", "description": "Cognitive retention research"},
              {"name": "dropped-tag", "description": "Unwanted tag"}
            ]
          }
        }"""
        val completedJson = """{
          "job_id": "job-1",
          "status": "completed",
          "step": "done",
          "progress_current": 3,
          "progress_total": 3,
          "result": {
            "source_id": "src-99",
            "source_title": "Spaced Repetition Guide",
            "created_notes": [
              {"slug": "spaced-repetition", "title": "Spaced Repetition", "type": "concept", "tags": ["focus", "memory-science"]},
              {"slug": "forgetting-curve", "title": "Forgetting Curve", "type": "concept", "tags": ["focus"]}
            ],
            "updated_notes": [
              {"slug": "deep-work", "title": "Deep work", "type": "concept", "tags": ["focus"]}
            ],
            "created_tags": ["memory-science"]
          }
        }"""

        h.server.ingestJobPolls += """{"job_id":"job-1","status":"analyzing","step":"synthesizing","progress_current":2,"progress_total":3,"language":"vi"}"""
        h.server.ingestJobPolls += planJson

        h.vm.startIngestAnalyze()
        val review = h.pollUntil { it.ingest.phase == IngestPhase.Review }.ingest
        assertEquals("job-1", review.jobId)
        assertEquals("Spaced Repetition Guide", review.plan?.sourceTitle)
        assertEquals(2, review.selectedCreateCount)
        assertEquals(2, review.selectedUpdateCount)
        assertEquals(setOf("memory-science", "dropped-tag"), review.approvedNewTags)
        assertEquals(1, review.pruned.size)

        // Toggle off c2, u2, and dropped-tag; restore p1 from pruned
        h.vm.toggleIngestCreate("c2")
        h.vm.toggleIngestUpdate("u2")
        h.vm.toggleIngestNewTag("dropped-tag")
        h.vm.restorePrunedCandidate("p1")

        val edited = h.vm.state.value.ingest
        assertEquals(2, edited.selectedCreateCount) // c1 + restored p1
        assertEquals(1, edited.selectedUpdateCount) // u1 only
        assertTrue(edited.pruned.isEmpty())
        assertEquals(setOf("memory-science"), edited.approvedNewTags)
        assertTrue(edited.canCommit)

        // Commit and poll to Done; verify list & tags reload
        h.server.log.clear()
        h.server.ingestJobPolls += completedJson
        h.vm.commitIngest()
        val done = h.pollUntil { it.ingest.phase == IngestPhase.Done }.ingest
        assertEquals("src-99", done.result?.sourceId)
        assertEquals(2, done.result?.createdNotes?.size)
        assertEquals(listOf("memory-science"), done.result?.createdTags)

        // Verify commit payload only includes selected creates/updates and filters out unapproved new tag
        val commitSent = Json.parseToJsonElement(h.server.lastCommitBody!!).jsonObject
        assertEquals("vi", commitSent["language"]!!.jsonPrimitive.content)
        val sentCreates = commitSent["creates"]!!.jsonArray
        assertEquals(listOf("c1", "p1"), sentCreates.map { it.jsonObject["id"]!!.jsonPrimitive.content })
        val c1Tags = sentCreates[0].jsonObject["tags"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals(listOf("focus", "memory-science"), c1Tags)
        val sentUpdates = commitSent["updates"]!!.jsonArray
        assertEquals(listOf("u1"), sentUpdates.map { it.jsonObject["id"]!!.jsonPrimitive.content })
        val sentNewTags = commitSent["new_tags"]!!.jsonArray
        assertEquals(listOf("memory-science"), sentNewTags.map { it.jsonObject["name"]!!.jsonPrimitive.content })

        // List & tags reloaded on completion
        h.until { h.server.log.any { it.startsWith("GET a/notes?") } && h.server.log.any { it.startsWith("GET a/tags?") } }

        // Done phase is not dirty, so cancelEdit closes without confirmation
        assertFalse(h.vm.state.value.ingest.dirty)
        h.vm.cancelEdit()
        assertNull(h.vm.state.value.draft)
        assertFalse(h.vm.state.value.confirmDiscard)
    }

    @Test
    fun ingest404SetsUnsupportedOnGatewayAndReturnsToInput() = runVmTest {
        val h = harness()
        h.ready()
        h.server.ingestUnsupported = true
        h.vm.startCreate()
        h.vm.setCreateMode(CreateMode.Ingest)
        h.vm.setIngestContext("Some content")

        h.vm.startIngestAnalyze()
        val s = h.until { it.ingest.unsupportedOnGateway && it.ingest.phase == IngestPhase.Input }.ingest
        assertTrue(s.unsupportedOnGateway)
        assertNull(s.error)
    }

    @Test
    fun cancellingDuringAnalyzingStopsPollingAndDeletesServerJob() = runVmTest {
        val h = harness()
        h.ready()
        h.vm.startCreate()
        h.vm.setCreateMode(CreateMode.Ingest)
        h.vm.setIngestContext("Long document to analyze")

        h.vm.startIngestAnalyze()
        h.until { it.ingest.phase == IngestPhase.Analyzing && it.ingest.jobId == "job-1" }

        val cancelled = CompletableDeferred<String>()
        h.server.onIngestCancelled = cancelled
        h.vm.cancelIngest()
        assertEquals(IngestPhase.Input, h.vm.state.value.ingest.phase)
        assertNull(h.vm.state.value.ingest.jobId)
        assertEquals("job-1", withContext(Dispatchers.Default) { withTimeout(5_000) { cancelled.await() } })
        assertTrue("job-1" in h.server.cancelledIngestJobs)
    }

    @Test
    fun returnToIngestInputPreservesInputsAndDiscardPromptsWhenDirty() = runVmTest {
        val h = harness()
        h.ready()
        h.vm.startCreate()
        h.vm.setCreateMode(CreateMode.Ingest)
        h.vm.setIngestContext("Architecture memo")
        h.vm.addIngestUrl("https://example.com/arch")
        h.vm.setIngestLanguage(IngestLanguage.En)
        h.vm.setIngestCrossCheck(false)
        h.vm.setIngestWebSearch(false)

        h.server.ingestAnalyzeStartJson = """{
          "job_id": "job-2",
          "status": "ready_for_review",
          "step": "plan_ready",
          "plan": {"source_title": "Arch Memo", "creates": [{"id": "c1", "title": "Memo", "type": "note"}]}
        }"""

        h.vm.startIngestAnalyze()
        h.until { it.ingest.phase == IngestPhase.Review }

        h.vm.returnToIngestInput()
        val backToInput = h.vm.state.value.ingest
        assertEquals(IngestPhase.Input, backToInput.phase)
        assertEquals("Architecture memo", backToInput.contextText)
        assertEquals(listOf("https://example.com/arch"), backToInput.urls)
        assertEquals(IngestLanguage.En, backToInput.language)
        assertFalse(backToInput.crossCheck)
        assertFalse(backToInput.webSearch)
        assertNull(backToInput.plan)

        // Dirty ingest input prompts confirmation on cancelEdit
        assertTrue(backToInput.dirty)
        h.vm.cancelEdit()
        assertTrue(h.vm.state.value.confirmDiscard)
        assertNotNull(h.vm.state.value.draft)

        // Reset keeps mode and options while clearing content
        h.vm.keepEditing()
        h.vm.resetIngestForNew()
        val fresh = h.vm.state.value.ingest
        assertEquals(CreateMode.Ingest, fresh.mode)
        assertEquals(IngestLanguage.En, fresh.language)
        assertFalse(fresh.crossCheck)
        assertFalse(fresh.webSearch)
        assertEquals("", fresh.contextText)
        assertTrue(fresh.urls.isEmpty())

        h.vm.discardDraft()
        assertNull(h.vm.state.value.draft)
        assertEquals(CreateMode.Manual, h.vm.state.value.ingest.mode)
    }

    @Test
    fun minimizingOrOpeningNoteDuringAnalyzeKeepsPollingAndResumesToReview() = runVmTest {
        val h = harness()
        h.ready()
        h.vm.startCreate()
        h.vm.setCreateMode(CreateMode.Ingest)
        h.vm.setIngestContext("Background analysis notes")

        val planJson = """{
          "job_id": "job-1",
          "status": "ready_for_review",
          "step": "plan_ready",
          "progress_current": 3,
          "progress_total": 3,
          "language": "vi",
          "plan": {
            "source_title": "Background Guide",
            "source_type": "article",
            "creates": [
              {"id": "c1", "title": "First Concept", "type": "concept", "tags": ["focus"]},
              {"id": "c2", "title": "Second Concept", "type": "concept", "tags": ["focus"]}
            ]
          }
        }"""
        val pollGate = h.server.hold("GET a/ingest/jobs/job-1")
        h.server.ingestJobPolls += planJson

        h.vm.startIngestAnalyze()
        val analyzing = h.until {
            it.ingest.phase == IngestPhase.Analyzing &&
                it.ingest.jobId == "job-1" &&
                it.ingestJobs.any { j -> j.jobId == "job-1" && j.isRunning }
        }
        assertTrue(analyzing.ingest.isBackgroundActive)
        assertEquals(1, h.store.ingestJobsOf(gatewayA.gatewayUrl).size)

        // Minimize via cancelEdit without discard confirmation and without cancelling polling
        h.vm.cancelEdit()
        assertNull(h.vm.state.value.draft)
        assertFalse(h.vm.state.value.confirmDiscard)
        assertEquals(IngestPhase.Analyzing, h.vm.state.value.ingest.phase)
        assertEquals("job-1", h.vm.state.value.ingest.jobId)

        // Opening another note while analyzing also preserves background polling
        h.vm.openNote("deep-work")
        h.until { it.open?.detail?.note?.slug == "deep-work" }
        assertEquals(IngestPhase.Analyzing, h.vm.state.value.ingest.phase)
        assertEquals("job-1", h.vm.state.value.ingest.jobId)

        // Release poll: transitions to Review in background and syncs store + state
        pollGate.complete(Unit)
        val readyInBg = h.pollUntil {
            it.ingest.phase == IngestPhase.Review &&
                it.ingestJobs.any { j -> j.jobId == "job-1" && j.isReadyForReview }
        }
        assertNull(readyInBg.draft)
        assertEquals("deep-work", readyInBg.open?.slug)
        assertEquals("Background Guide", h.store.ingestJobsOf(gatewayA.gatewayUrl).single().title)
        assertTrue(h.store.ingestJobsOf(gatewayA.gatewayUrl).single().isReadyForReview)

        // Resuming brings the Review pane straight to front
        h.vm.resumeIngestJob("job-1")
        val resumed = h.vm.state.value
        assertNotNull(resumed.draft)
        assertEquals(CreateMode.Ingest, resumed.ingest.mode)
        assertEquals(IngestPhase.Review, resumed.ingest.phase)
        assertEquals("Background Guide", resumed.ingest.plan?.sourceTitle)
        assertEquals(2, resumed.ingest.selectedCreateCount)

        // Checkbox selections survive another minimize + resume cycle
        h.vm.toggleIngestCreate("c2")
        assertEquals(1, h.vm.state.value.ingest.selectedCreateCount)
        h.vm.cancelEdit()
        assertNull(h.vm.state.value.draft)
        h.vm.resumeIngestJob("job-1")
        assertNotNull(h.vm.state.value.draft)
        assertEquals(1, h.vm.state.value.ingest.selectedCreateCount)
    }

    @Test
    fun bindingDiscoversServerReadyIngestJobAndResumesItsPlan() = runVmTest {
        val server = Server(json).apply {
            ingestJobsListJson = """{
              "jobs": [
                {
                  "job_id": "job-remote",
                  "status": "ready_for_review",
                  "step": "plan_ready",
                  "progress_current": 4,
                  "progress_total": 4,
                  "language": "en",
                  "title": "Remote Research"
                }
              ]
            }"""
            ingestLastJobJson = """{
              "job_id": "job-remote",
              "status": "ready_for_review",
              "step": "plan_ready",
              "progress_current": 4,
              "progress_total": 4,
              "language": "en",
              "plan": {
                "source_title": "Remote Research",
                "source_type": "article",
                "creates": [
                  {"id": "c1", "title": "Remote Finding", "type": "concept", "tags": ["focus"]}
                ]
              }
            }"""
        }
        val h = harness(server = server)
        h.ready()
        val discovered = h.until { it.ingestJobs.any { j -> j.jobId == "job-remote" && j.isReadyForReview } }
        assertEquals("Remote Research", discovered.ingestJobs.single().title)

        h.vm.resumeIngestJob("job-remote")
        val resumed = h.until { it.ingest.phase == IngestPhase.Review && it.ingest.jobId == "job-remote" }
        assertNotNull(resumed.draft)
        assertEquals(CreateMode.Ingest, resumed.ingest.mode)
        assertEquals(IngestLanguage.En, resumed.ingest.language)
        assertEquals("Remote Research", resumed.ingest.plan?.sourceTitle)
        assertEquals(listOf("c1"), resumed.ingest.creates.map { it.id })
    }

    @Test
    fun dismissIngestJobRemovesFromListAndCancelsOnGateway() = runVmTest {
        val server = Server(json).apply {
            ingestJobsListJson = """{
              "jobs": [
                {"job_id": "job-failed", "status": "failed", "title": "Broken Source", "error": "Timeout"},
                {"job_id": "job-keep", "status": "ready_for_review", "title": "Ready Source"}
              ]
            }"""
        }
        val h = harness(server = server)
        h.ready()
        h.until { it.ingestJobs.size == 2 }

        val cancelled = CompletableDeferred<String>()
        h.server.onIngestCancelled = cancelled
        h.vm.dismissIngestJob("job-failed")

        assertEquals(listOf("job-keep"), h.vm.state.value.ingestJobs.map { it.jobId })
        assertEquals(listOf("job-keep"), h.store.ingestJobsOf(gatewayA.gatewayUrl).map { it.jobId })
        assertEquals("job-failed", withContext(Dispatchers.Default) { withTimeout(5_000) { cancelled.await() } })
        assertTrue("job-failed" in h.server.cancelledIngestJobs)
    }

    @Test
    fun switchingToIngestLoadsSettingsAndHydratesDefaults() = runVmTest {
        val h = harness()
        h.ready()
        h.vm.startCreate()
        assertFalse(h.vm.state.value.ingest.settingsLoaded)

        h.vm.setCreateMode(CreateMode.Ingest)
        val loaded = h.until { it.ingest.settingsLoaded && !it.ingest.settingsLoading }.ingest
        assertEquals(listOf("first-principles", "executive"), loaded.presets.map { it.id })
        assertEquals(listOf("auto", "anthropic/claude-sonnet-4"), loaded.availableModels.map { it.id })
        assertEquals("first-principles", loaded.defaultPresetId)
        assertEquals("Analyze from first principles.", loaded.defaultPromptPrefix)
        assertEquals("auto", loaded.defaultModel)
        assertEquals("first-principles", loaded.selectedPresetId)
        assertEquals("Analyze from first principles.", loaded.promptPrefix)
        assertEquals("auto", loaded.selectedModel)
        assertTrue(loaded.promptSession > 0)

        // Resetting for a new ingest or re-entering create preserves cached settings without re-fetching.
        h.server.log.clear()
        h.vm.selectIngestPreset("executive")
        h.vm.setIngestModel("anthropic/claude-sonnet-4")
        h.vm.resetIngestForNew()
        val afterReset = h.vm.state.value.ingest
        assertTrue(afterReset.settingsLoaded)
        assertEquals(2, afterReset.presets.size)
        assertEquals("first-principles", afterReset.selectedPresetId)
        assertEquals("Analyze from first principles.", afterReset.promptPrefix)
        assertEquals("auto", afterReset.selectedModel)

        h.vm.startCreate()
        val afterStartCreate = h.vm.state.value.ingest
        assertTrue(afterStartCreate.settingsLoaded)
        assertEquals(2, afterStartCreate.presets.size)
        h.vm.setCreateMode(CreateMode.Ingest)
        realDelay(50)
        assertTrue(h.server.log.none { "ingest/settings" in it }, h.server.log.toString())

        // Binding to a different gateway clears cached settings.
        h.vm.bind(gatewayB)
        assertFalse(h.vm.state.value.ingest.settingsLoaded)
        assertTrue(h.vm.state.value.ingest.presets.isEmpty())
    }

    @Test
    fun selectingPresetEditsPrefixAndModelAndForwardsThemToAnalyze() = runVmTest {
        val h = harness()
        h.ready()
        h.vm.startCreate()
        h.vm.setCreateMode(CreateMode.Ingest)
        val loaded = h.until { it.ingest.settingsLoaded && !it.ingest.settingsLoading }.ingest

        val initialPromptSession = loaded.promptSession
        h.vm.selectIngestPreset("executive")
        val afterPreset = h.vm.state.value.ingest
        assertEquals("executive", afterPreset.selectedPresetId)
        assertEquals("Summarize decisions, trade-offs, and metrics.", afterPreset.promptPrefix)
        assertTrue(afterPreset.promptSession > initialPromptSession)

        // Typing into the prompt prefix does not bump promptSession.
        val afterPresetSession = afterPreset.promptSession
        h.vm.setIngestPromptPrefix("Custom edited prompt instructions")
        assertEquals("Custom edited prompt instructions", h.vm.state.value.ingest.promptPrefix)
        assertEquals(afterPresetSession, h.vm.state.value.ingest.promptSession)

        h.vm.setIngestModel("anthropic/claude-sonnet-4")
        assertEquals("anthropic/claude-sonnet-4", h.vm.state.value.ingest.selectedModel)

        h.vm.setIngestContext("Design doc for replication protocol")
        h.vm.startIngestAnalyze()
        h.until { it.ingest.phase == IngestPhase.Analyzing && it.ingest.jobId == "job-1" }

        val sent = Json.parseToJsonElement(h.server.lastAnalyzeBody!!).jsonObject
        assertEquals("Custom edited prompt instructions", sent["prompt_prefix"]!!.jsonPrimitive.content)
        assertEquals("anthropic/claude-sonnet-4", sent["model"]!!.jsonPrimitive.content)
    }

    @Test
    fun saveIngestDefaultsPersistsViaPutAndSetsNotice() = runVmTest {
        val h = harness()
        h.ready()
        h.vm.startCreate()
        h.vm.setCreateMode(CreateMode.Ingest)
        h.until { it.ingest.settingsLoaded && !it.ingest.settingsLoading }

        h.vm.selectIngestPreset("executive")
        h.vm.setIngestPromptPrefix("Focus on key decisions and risks.")
        h.vm.setIngestModel("anthropic/claude-sonnet-4")
        h.vm.saveIngestDefaults()

        val saved = h.until { !it.ingest.savingSettings && it.ingest.settingsSavedNotice }.ingest
        assertTrue(saved.settingsSavedNotice)
        assertEquals("executive", saved.defaultPresetId)
        assertEquals("Focus on key decisions and risks.", saved.defaultPromptPrefix)
        assertEquals("anthropic/claude-sonnet-4", saved.defaultModel)

        val sent = Json.parseToJsonElement(h.server.lastSettingsPutBody!!).jsonObject
        assertEquals("executive", sent["default_preset_id"]!!.jsonPrimitive.content)
        assertEquals("Focus on key decisions and risks.", sent["default_prompt_prefix"]!!.jsonPrimitive.content)
        assertEquals("anthropic/claude-sonnet-4", sent["default_model"]!!.jsonPrimitive.content)

        // Subsequent edits clear the saved notice.
        h.vm.setIngestModel("auto")
        assertFalse(h.vm.state.value.ingest.settingsSavedNotice)
    }

    @Test
    fun createAndDeleteCustomIngestPresetsUpdateSettingsViaPut() = runVmTest {
        val h = harness()
        h.ready()
        h.vm.startCreate()
        h.vm.setCreateMode(CreateMode.Ingest)
        val loaded = h.until { it.ingest.settingsLoaded && !it.ingest.settingsLoading }.ingest
        val sessionBeforeCreate = loaded.promptSession

        h.vm.createCustomIngestPreset(
            name = "Deep Audit",
            description = "Challenge assumptions",
            promptPrefix = "Audit every claim rigorously.",
            setAsDefault = true,
        )

        val createdState = h.until {
            !it.ingest.savingSettings && it.ingest.presets.any { p -> !p.builtIn && p.name == "Deep Audit" }
        }.ingest
        val customPreset = createdState.presets.single { !it.builtIn }
        assertEquals("custom-deep-audit", customPreset.id)
        assertEquals("Challenge assumptions", customPreset.description)
        assertEquals("Audit every claim rigorously.", customPreset.promptPrefix)
        assertEquals("custom-deep-audit", createdState.selectedPresetId)
        assertEquals("Audit every claim rigorously.", createdState.promptPrefix)
        assertEquals("custom-deep-audit", createdState.defaultPresetId)
        assertTrue(createdState.settingsSavedNotice)
        assertTrue(createdState.promptSession > sessionBeforeCreate)

        val sessionBeforeDelete = createdState.promptSession
        h.vm.deleteCustomIngestPreset("custom-deep-audit")
        val deletedState = h.until {
            !it.ingest.savingSettings && it.ingest.presets.none { p -> p.id == "custom-deep-audit" }
        }.ingest
        assertEquals(listOf("first-principles", "executive"), deletedState.presets.map { it.id })
        assertEquals("first-principles", deletedState.selectedPresetId)
        assertEquals("Analyze from first principles.", deletedState.promptPrefix)
        assertEquals("first-principles", deletedState.defaultPresetId)
        assertTrue(deletedState.promptSession > sessionBeforeDelete)
    }
}
