package dev.hermeskotlin.core.knowledge

import dev.hermeskotlin.core.gateway.GatewayUrl
import dev.hermeskotlin.core.network.ApiResult
import dev.hermeskotlin.core.network.createHttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KnowledgeApiTest {

    private val gateway = GatewayUrl.parse("https://hermes.example.ts.net")
    private val json = headersOf(HttpHeaders.ContentType, "application/json")
    private val base = "/api/plugins/motherbase-knowledge"

    private fun api(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) =
        KnowledgeApi(createHttpClient(MockEngine(handler)))

    private inline fun <reified T> ApiResult<*>.ok(): T = assertIs<T>(assertIs<ApiResult.Success<*>>(this).value)

    private val noteJson = """{"slug":"deep-work","title":"Deep work","type":"concept","status":"active","tags":["focus"],
        "summary":"Work without distraction.","created_at":"2026-11-01T08:00:00Z","updated_at":"2026-11-02T09:00:00Z",
        "body":"See [[flow]]","source":{"id":"s1","title":"A book","url":"https://example.com/b","source_type":"book","ingested_at":"2026-11-01T08:00:00Z"},
        "links":[{"target":"flow","alias":null,"exists":false}],"future_field":{"x":1}}"""

    @Test
    fun healthReadsTheCountsAndAMissingPluginIs404() = runTest {
        val present = api { respond("""{"ok":true,"notes":12,"chunks":80,"pending_embeddings":3,"vector":true}""", HttpStatusCode.OK, json) }
        val health = present.health(gateway).ok<KnowledgeHealth>()
        assertTrue(health.ok && health.vector)
        assertEquals(12, health.notes)
        assertEquals(3, health.pendingEmbeddings)

        val absent = api { respond("""{"detail":"Not Found"}""", HttpStatusCode.NotFound, json) }
        assertTrue(absent.health(gateway).isMissing)
        assertFalse(present.health(gateway).isMissing)
        // A gateway that is down is not a missing plugin.
        val down = api { respond("{}", HttpStatusCode.BadGateway, json) }
        assertFalse(down.health(gateway).isMissing)
    }

    @Test
    fun listsNotesWithTheFiltersAsQueryParameters() = runTest {
        var seen: HttpRequestData? = null
        val api = api { req ->
            seen = req
            respond(
                """{"notes":[{"slug":"a","title":"A","type":"experience","tags":["x","y"],"snippet":"…hit…"},{"slug":"b","title":"B","type":"strange-new-type"}],"total":7}""",
                HttpStatusCode.OK,
                json,
            )
        }
        val page = api.listNotes(gateway, query = "focus", tag = "x", type = "experience", sort = NoteSort.Title, limit = 20, offset = 40).ok<NotesPage>()
        val url = seen!!.url
        assertEquals("$base/notes", url.encodedPath)
        assertEquals(HttpMethod.Get, seen!!.method)
        assertEquals("focus", url.parameters["q"])
        assertEquals("x", url.parameters["tag"])
        assertEquals("experience", url.parameters["type"])
        assertEquals("title", url.parameters["sort"])
        assertEquals("20", url.parameters["limit"])
        assertEquals("40", url.parameters["offset"])
        assertEquals(7, page.total)
        assertEquals("…hit…", page.notes[0].snippet)
        assertEquals(NoteType.Experience, page.notes[0].noteType)
        // Missing fields take defaults; an unknown type reads as a plain note.
        assertEquals(NoteType.Note, page.notes[1].noteType)
        assertEquals(emptyList(), page.notes[1].tags)
        assertEquals("active", page.notes[1].status)
    }

    @Test
    fun aBlankQueryAndNoFiltersSendNoSuchParameters() = runTest {
        var seen: HttpRequestData? = null
        api { req -> seen = req; respond("""{"notes":[],"total":0}""", HttpStatusCode.OK, json) }
            .listNotes(gateway, query = "  ")
        val params = seen!!.url.parameters
        assertNull(params["q"])
        assertNull(params["tag"])
        assertNull(params["type"])
        assertEquals("updated", params["sort"])
    }

    @Test
    fun getsANoteWithBacklinksAndRelated() = runTest {
        var path: String? = null
        val api = api { req ->
            path = req.url.encodedPath
            respond("""{"note":$noteJson,"backlinks":[{"slug":"x","title":"X"}],"related":[{"slug":"y","title":"Y"},{"slug":"z","title":"Z"}]}""", HttpStatusCode.OK, json)
        }
        val detail = api.getNote(gateway, "deep work/é").ok<NoteDetail>()
        assertEquals("$base/notes/deep%20work%2F%C3%A9", path)
        assertEquals("Deep work", detail.note.title)
        assertEquals("book", detail.note.source?.sourceType)
        assertFalse(detail.note.links.single().exists)
        assertNull(detail.note.links.single().alias)
        assertEquals(listOf("x"), detail.backlinks.map { it.slug })
        assertEquals(2, detail.related.size)
    }

    @Test
    fun createSendsTheFieldsAndReadsTheNote() = runTest {
        var body: String? = null
        var method: HttpMethod? = null
        val api = api { req ->
            method = req.method
            body = req.body.toByteArray().decodeToString()
            assertEquals("$base/notes", req.url.encodedPath)
            respond("""{"note":$noteJson}""", HttpStatusCode.Created, json)
        }
        val note = api.createNote(gateway, NewNote("Deep work", "Body", type = "concept", tags = listOf("focus", "work"))).ok<Note>()
        assertEquals(HttpMethod.Post, method)
        val sent = Json.parseToJsonElement(body!!).jsonObject
        assertEquals("Deep work", sent["title"]!!.jsonPrimitive.content)
        assertEquals("Body", sent["body"]!!.jsonPrimitive.content)
        assertEquals("concept", sent["type"]!!.jsonPrimitive.content)
        assertEquals(listOf("focus", "work"), sent["tags"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertFalse("slug" in sent)
        assertEquals("deep-work", note.slug)
    }

    @Test
    fun patchSendsOnlyTheFieldsThatChange() = runTest {
        var body: String? = null
        var method: HttpMethod? = null
        val api = api { req ->
            method = req.method
            body = req.body.toByteArray().decodeToString()
            assertEquals("$base/notes/deep-work", req.url.encodedPath)
            respond("""{"note":$noteJson}""", HttpStatusCode.OK, json)
        }
        api.updateNote(gateway, "deep-work", NoteEdit(body = "New body", tags = emptyList())).ok<Note>()
        assertEquals(HttpMethod.Patch, method)
        val sent = Json.parseToJsonElement(body!!).jsonObject
        assertEquals(setOf("body", "tags"), sent.keys)
        assertEquals(JsonArray(emptyList()), sent["tags"])
    }

    @Test
    fun deleteSucceedsAndAFailureCarriesTheGatewaysWords() = runTest {
        var method: HttpMethod? = null
        val ok = api { req -> method = req.method; respond("""{"deleted":true}""", HttpStatusCode.OK, json) }
        assertIs<ApiResult.Success<Unit>>(ok.deleteNote(gateway, "a"))
        assertEquals(HttpMethod.Delete, method)

        val gone = api { respond("""{"detail":"No note called a"}""", HttpStatusCode.NotFound, json) }
        val failed = assertIs<ApiResult.Failed>(gone.deleteNote(gateway, "a"))
        assertEquals("No note called a", failed.message)
    }

    @Test
    fun searchReturnsPassages() = runTest {
        var seen: HttpRequestData? = null
        val api = api { req ->
            seen = req
            respond("""{"results":[{"slug":"a","title":"A","type":"note","tags":["t"],"heading":"Intro","snippet":"…","score":0.9},{"slug":"b","title":"B"}]}""", HttpStatusCode.OK, json)
        }
        val hits = api.search(gateway, "tập trung", tag = "t", type = "note", limit = 3).ok<List<SearchHit>>()
        assertEquals("$base/search", seen!!.url.encodedPath)
        assertEquals("tập trung", seen!!.url.parameters["q"])
        assertEquals("3", seen!!.url.parameters["limit"])
        assertEquals("Intro", hits[0].heading)
        assertNull(hits[1].heading)
        assertEquals(0.0, hits[1].score)
    }

    @Test
    fun tagsListAndPut() = runTest {
        var body: String? = null
        val api = api { req ->
            when (req.method) {
                HttpMethod.Get -> respond("""{"tags":[{"name":"focus","description":"","count":4},{"name":"misc"}]}""", HttpStatusCode.OK, json)
                else -> {
                    body = req.body.toByteArray().decodeToString()
                    assertEquals("$base/tags/deep%20focus", req.url.encodedPath)
                    respond("""{"tag":{"name":"deep focus","description":"Hard thinking","count":1}}""", HttpStatusCode.OK, json)
                }
            }
        }
        val tags = api.listTags(gateway).ok<List<Tag>>()
        assertEquals(listOf("focus", "misc"), tags.map { it.name })
        assertEquals(4, tags[0].count)
        val tag = api.putTag(gateway, "deep focus", "Hard thinking").ok<Tag>()
        assertEquals("Hard thinking", tag.description)
        assertEquals("Hard thinking", Json.parseToJsonElement(body!!).jsonObject["description"]!!.jsonPrimitive.content)
    }

    @Test
    fun graphTakesACenterAndDepth() = runTest {
        var seen: HttpRequestData? = null
        val api = api { req ->
            seen = req
            respond("""{"nodes":[{"slug":"a","title":"A","type":"concept","tags":[],"degree":2}],"edges":[{"source":"a","target":"b"}]}""", HttpStatusCode.OK, json)
        }
        val graph = api.graph(gateway, center = "a", depth = 2).ok<KnowledgeGraph>()
        assertEquals("$base/graph", seen!!.url.encodedPath)
        assertEquals("a", seen!!.url.parameters["center"])
        assertEquals("2", seen!!.url.parameters["depth"])
        assertNull(seen!!.url.parameters["tag"])
        assertEquals(2, graph.nodes.single().degree)
        assertEquals("b", graph.edges.single().target)
    }

    @Test
    fun anAssetComesBackAsBytesWithItsType() = runTest {
        var seen: HttpRequestData? = null
        val api = api { req ->
            seen = req
            respond(byteArrayOf(1, 2, 3), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "image/webp"))
        }
        val asset = api.asset(gateway, "ab12").ok<KnowledgeAsset>()
        assertEquals("$base/assets/ab12", seen!!.url.encodedPath)
        // The id travels in the path only: no token or query on it.
        assertEquals("", seen!!.url.encodedQuery)
        assertEquals(listOf<Byte>(1, 2, 3), asset.bytes.toList())
        assertEquals("image/webp", asset.contentType)
    }

    @Test
    fun sessionGroundingAndCitations() = runTest {
        val requests = mutableListOf<String>()
        var putBody: String? = null
        val api = api { req ->
            requests += "${req.method.value} ${req.url.encodedPath}"
            when {
                req.url.encodedPath.endsWith("/citations") -> respond(
                    """{"citations":[{"at":"2026-11-02T09:00:00Z","prompt":"How do I focus?","notes":[{"slug":"deep-work","title":"Deep work"}]}]}""",
                    HttpStatusCode.OK,
                    json,
                )
                req.method == HttpMethod.Put -> {
                    putBody = req.body.toByteArray().decodeToString()
                    respond("""{"session_id":"s-1","enabled":true}""", HttpStatusCode.OK, json)
                }
                else -> respond("""{"session_id":"s-1","enabled":false}""", HttpStatusCode.OK, json)
            }
        }
        assertFalse(api.getSession(gateway, "s-1").ok<SessionGrounding>().enabled)
        assertTrue(api.setSession(gateway, "s-1", true).ok<SessionGrounding>().enabled)
        assertEquals(true, Json.parseToJsonElement(putBody!!).jsonObject["enabled"]!!.jsonPrimitive.content.toBoolean())
        val citations = api.citations(gateway, "s-1", limit = 5).ok<List<Citation>>()
        assertEquals("deep-work", citations.single().notes.single().slug)
        assertEquals(
            listOf("GET $base/sessions/s-1", "PUT $base/sessions/s-1", "GET $base/sessions/s-1/citations"),
            requests,
        )
    }

    @Test
    fun aBadReplyBecomesAFailureNotACrash() = runTest {
        val api = api { respond("<html>not json</html>", HttpStatusCode.OK, json) }
        assertIs<ApiResult.Failed>(api.listNotes(gateway))
        assertIs<ApiResult.Failed>(api.health(gateway))
    }

    @Test
    fun anExpiredSignInIsReportedAsSuch() = runTest {
        val api = api { respond("{}", HttpStatusCode.Unauthorized, json) }
        assertEquals(ApiResult.SessionExpired, api.listNotes(gateway))
    }

    @Test
    fun listNotesAndSearchForwardSourceIdFilter() = runTest {
        val seen = mutableListOf<HttpRequestData>()
        val api = api { req ->
            seen += req
            when (req.url.encodedPath) {
                "$base/notes" -> respond("""{"notes":[],"total":0}""", HttpStatusCode.OK, json)
                else -> respond("""{"results":[]}""", HttpStatusCode.OK, json)
            }
        }
        api.listNotes(gateway, sourceId = "42").ok<NotesPage>()
        api.search(gateway, query = "focus", sourceId = "42").ok<List<SearchHit>>()
        api.search(gateway, query = "focus", sourceId = "  ").ok<List<SearchHit>>()
        assertEquals("42", seen[0].url.parameters["source_id"])
        assertEquals("42", seen[1].url.parameters["source_id"])
        assertNull(seen[2].url.parameters["source_id"])
    }

    @Test
    fun noteTypeHelpersAndMultiSourceNoteDecodeCleanly() = runTest {
        assertEquals(NoteType.Concept, NoteType.builtInOrNull("concept"))
        assertNull(NoteType.builtInOrNull("playbook"))
        assertNull(NoteType.builtInOrNull(null))
        assertEquals("Reading log", NoteType.formatCustomLabel(" reading-log "))
        assertEquals("Field notes", NoteType.formatCustomLabel("field_notes"))

        val api = api {
            respond(
                """{"note":{"slug":"multi","title":"Multi","sources":[{"id":"s1","title":"One","source_type":"article"},{"id":"s2","title":"Two","source_type":"video"}]}}""",
                HttpStatusCode.OK,
                json,
            )
        }
        val detail = api.getNote(gateway, "multi").ok<NoteDetail>()
        assertEquals(listOf("s1", "s2"), detail.note.sources.map { it.id })
    }

    @Test
    fun typesListAndPut() = runTest {
        var putBody: String? = null
        val api = api { req ->
            when (req.method) {
                HttpMethod.Get -> {
                    assertEquals("$base/types", req.url.encodedPath)
                    respond(
                        """{"types":[{"key":"concept","label":"Concept","description":"Core ideas","built_in":true,"count":5},{"key":"playbook","label":"Playbook","description":"Runbooks","built_in":false,"count":2}]}""",
                        HttpStatusCode.OK,
                        json,
                    )
                }
                else -> {
                    putBody = req.body.toByteArray().decodeToString()
                    assertEquals("$base/types/reading%20log", req.url.encodedPath)
                    respond(
                        """{"type":{"key":"reading-log","label":"Reading log","description":"Books and essays","built_in":false,"count":0}}""",
                        HttpStatusCode.OK,
                        json,
                    )
                }
            }
        }
        val types = api.listTypes(gateway).ok<List<KnowledgeTypeInfo>>()
        assertEquals(listOf("concept", "playbook"), types.map { it.key })
        assertTrue(types[0].builtIn)
        assertFalse(types[1].builtIn)
        assertEquals(5, types[0].count)

        val created = api.putType(gateway, "reading log", "Reading log", "Books and essays").ok<KnowledgeTypeInfo>()
        assertEquals("reading-log", created.key)
        assertEquals("Reading log", created.label)
        assertFalse(created.builtIn)
        val sent = Json.parseToJsonElement(putBody!!).jsonObject
        assertEquals("Reading log", sent["label"]!!.jsonPrimitive.content)
        assertEquals("Books and essays", sent["description"]!!.jsonPrimitive.content)
    }

    @Test
    fun uploadAssetAndAssetMeta() = runTest {
        val requests = mutableListOf<HttpRequestData>()
        val bodies = mutableListOf<ByteArray>()
        val api = api { req ->
            requests += req
            bodies += req.body.toByteArray()
            when {
                req.url.encodedPath == "$base/assets" && req.method == HttpMethod.Post -> respond(
                    """{"asset_id":7,"mime":"image/png","filename":"diagram.png","size_bytes":4,"is_image":true,"markdown":"![Architecture diagram](kn-asset:7)"}""",
                    HttpStatusCode.Created,
                    json,
                )
                else -> respond(
                    """{"asset_id":7,"mime":"image/png","filename":"diagram.png","size_bytes":4,"is_image":true}""",
                    HttpStatusCode.OK,
                    json,
                )
            }
        }

        val payload = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
        val uploaded = api.uploadAsset(
            gateway,
            bytes = payload,
            filename = "diagram.png",
            mimeType = "image/png",
            alt = "Architecture diagram",
        ).ok<UploadedKnowledgeAsset>()

        val uploadReq = requests[0]
        assertEquals(HttpMethod.Post, uploadReq.method)
        assertEquals("$base/assets", uploadReq.url.encodedPath)
        assertEquals("diagram.png", uploadReq.url.parameters["filename"])
        assertEquals("Architecture diagram", uploadReq.url.parameters["alt"])
        assertEquals("diagram.png", uploadReq.headers["X-Asset-Filename"])
        assertEquals(ContentType.Image.PNG, uploadReq.body.contentType)
        assertEquals(payload.toList(), bodies[0].toList())
        assertEquals(7, uploaded.assetId)
        assertEquals("image/png", uploaded.mime)
        assertEquals(4L, uploaded.sizeBytes)
        assertTrue(uploaded.isImage)
        assertEquals("![Architecture diagram](kn-asset:7)", uploaded.markdown)

        // Default mime fallback + non-ASCII filename URL-encoded safely in header + blank alt omitted
        api.uploadAsset(gateway, bytes = byteArrayOf(1, 2), filename = "ảnh sơ đồ.png", mimeType = null, alt = "  ")
            .ok<UploadedKnowledgeAsset>()
        val fallbackReq = requests[1]
        assertEquals("ảnh sơ đồ.png", fallbackReq.url.parameters["filename"])
        assertNull(fallbackReq.url.parameters["alt"])
        assertEquals("%E1%BA%A3nh%20s%C6%A1%20%C4%91%E1%BB%93.png", fallbackReq.headers["X-Asset-Filename"])
        assertEquals(ContentType.Application.OctetStream, fallbackReq.body.contentType)

        val meta = api.assetMeta(gateway, "7").ok<KnowledgeAssetMeta>()
        val metaReq = requests[2]
        assertEquals(HttpMethod.Get, metaReq.method)
        assertEquals("$base/assets/7/meta", metaReq.url.encodedPath)
        assertEquals(7, meta.assetId)
        assertEquals("diagram.png", meta.filename)
        assertEquals(4L, meta.sizeBytes)
        assertTrue(meta.isImage)
    }

    @Test
    fun enrichSupportsFastRetrievalAndOptionalSynthesis() = runTest {
        val bodies = mutableListOf<String>()
        val api = api { req ->
            assertEquals(HttpMethod.Post, req.method)
            assertEquals("$base/enrich", req.url.encodedPath)
            val raw = req.body.toByteArray().decodeToString()
            bodies += raw
            val parsed = Json.parseToJsonElement(raw).jsonObject
            if (parsed["synthesize"]!!.jsonPrimitive.content.toBoolean()) {
                respond(
                    """{"suggestions":[{"slug":"flow","title":"Flow","type":"concept","tags":["focus"],"snippet":"Deep focus","score":0.88}],"suggested_tags":["focus"],"enrichment_markdown":"## Related\n- [[flow]]","synthesized_by":"hermes-synth"}""",
                    HttpStatusCode.OK,
                    json,
                )
            } else {
                respond(
                    """{"suggestions":[{"slug":"flow","title":"Flow","type":"concept","tags":["focus"],"snippet":"Deep focus","score":0.88}],"suggested_tags":["focus","habits"]}""",
                    HttpStatusCode.OK,
                    json,
                )
            }
        }

        val fast = api.enrich(gateway, title = "Deep work", body = "Working in long blocks", synthesize = false).ok<KnowledgeEnrichResult>()
        val fastSent = Json.parseToJsonElement(bodies[0]).jsonObject
        assertEquals("Deep work", fastSent["title"]!!.jsonPrimitive.content)
        assertEquals("Working in long blocks", fastSent["body"]!!.jsonPrimitive.content)
        assertFalse(fastSent["synthesize"]!!.jsonPrimitive.content.toBoolean())
        assertEquals(6, fastSent["limit"]!!.jsonPrimitive.content.toInt())
        assertFalse("slug" in fastSent)
        assertEquals(listOf("flow"), fast.suggestions.map { it.slug })
        assertEquals(listOf("focus", "habits"), fast.suggestedTags)
        assertNull(fast.enrichmentMarkdown)
        assertNull(fast.synthesizedBy)

        val full = api.enrich(
            gateway,
            title = "Deep work",
            body = "Working in long blocks",
            slug = "deep-work",
            synthesize = true,
            limit = 4,
        ).ok<KnowledgeEnrichResult>()
        val fullSent = Json.parseToJsonElement(bodies[1]).jsonObject
        assertEquals("deep-work", fullSent["slug"]!!.jsonPrimitive.content)
        assertTrue(fullSent["synthesize"]!!.jsonPrimitive.content.toBoolean())
        assertEquals(4, fullSent["limit"]!!.jsonPrimitive.content.toInt())
        assertEquals("## Related\n- [[flow]]", full.enrichmentMarkdown)
        assertEquals("hermes-synth", full.synthesizedBy)
    }

    @Test
    fun ingestLanguageDefaultsToVietnameseOnUnknownOrNull() {
        assertEquals(IngestLanguage.Vi, IngestLanguage.of("vi"))
        assertEquals(IngestLanguage.En, IngestLanguage.of("en"))
        assertEquals(IngestLanguage.Auto, IngestLanguage.of("auto"))
        assertEquals(IngestLanguage.Vi, IngestLanguage.of("fr"))
        assertEquals(IngestLanguage.Vi, IngestLanguage.of(null))
    }

    @Test
    fun startIngestAnalyzeSendsPayloadAndParsesJob() = runTest {
        var sentBody: String? = null
        var seen: HttpRequestData? = null
        val api = api { req ->
            seen = req
            sentBody = req.body.toByteArray().decodeToString()
            respond(
                """{"job_id":"job-123","status":"analyzing","step":"extracting","progress_current":1,"progress_total":4,"language":"vi","warnings":["slow url"]}""",
                HttpStatusCode.Accepted,
                json,
            )
        }

        val job = api.startIngestAnalyze(
            gateway,
            IngestAnalyzeRequest(
                context = "Notes about distributed consensus",
                urls = listOf("https://example.com/raft"),
                assetIds = listOf(11, 12),
                language = IngestLanguage.Vi,
                crossCheck = true,
                webSearch = false,
            ),
        ).ok<IngestJob>()

        assertEquals(HttpMethod.Post, seen!!.method)
        assertEquals("$base/ingest/analyze", seen!!.url.encodedPath)
        val sent = Json.parseToJsonElement(sentBody!!).jsonObject
        assertEquals("Notes about distributed consensus", sent["context"]!!.jsonPrimitive.content)
        assertEquals(listOf("https://example.com/raft"), sent["urls"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals(listOf(11, 12), sent["asset_ids"]!!.jsonArray.map { it.jsonPrimitive.content.toInt() })
        assertEquals("vi", sent["language"]!!.jsonPrimitive.content)
        assertTrue(sent["cross_check"]!!.jsonPrimitive.content.toBoolean())
        assertFalse(sent["web_search"]!!.jsonPrimitive.content.toBoolean())

        assertEquals("job-123", job.jobId)
        assertEquals("analyzing", job.status)
        assertEquals("extracting", job.step)
        assertEquals(1, job.progressCurrent)
        assertEquals(4, job.progressTotal)
        assertEquals("vi", job.language)
        assertEquals(listOf("slow url"), job.warnings)
        assertNull(job.plan)
        assertNull(job.result)
        assertFalse("prompt_prefix" in sent)
        assertFalse("model" in sent)
    }

    @Test
    fun startIngestAnalyzeForwardsPromptPrefixAndModelWhenPresent() = runTest {
        val bodies = mutableListOf<String>()
        val api = api { req ->
            bodies += req.body.toByteArray().decodeToString()
            respond(
                """{"job_id":"job-custom","status":"analyzing","step":"extracting","progress_current":0,"progress_total":3,"language":"en"}""",
                HttpStatusCode.Accepted,
                json,
            )
        }

        api.startIngestAnalyze(
            gateway,
            IngestAnalyzeRequest(
                context = "Protocol specification",
                language = IngestLanguage.En,
                promptPrefix = "Analyze from first principles.",
                model = "anthropic/claude-sonnet-4",
            ),
        ).ok<IngestJob>()

        val first = Json.parseToJsonElement(bodies[0]).jsonObject
        assertEquals("Analyze from first principles.", first["prompt_prefix"]!!.jsonPrimitive.content)
        assertEquals("anthropic/claude-sonnet-4", first["model"]!!.jsonPrimitive.content)

        // Blank model is omitted; empty non-null promptPrefix is preserved so caller can clear server default.
        api.startIngestAnalyze(
            gateway,
            IngestAnalyzeRequest(
                context = "Another memo",
                promptPrefix = "",
                model = "   ",
            ),
        ).ok<IngestJob>()

        val second = Json.parseToJsonElement(bodies[1]).jsonObject
        assertEquals("", second["prompt_prefix"]!!.jsonPrimitive.content)
        assertFalse("model" in second)
    }

    @Test
    fun getAndUpdateIngestSettingsSendExpectedPayloads() = runTest {
        val requests = mutableListOf<HttpRequestData>()
        val putBodies = mutableListOf<String>()
        val api = api { req ->
            requests += req
            when (req.method) {
                HttpMethod.Get -> respond(
                    """{
                      "default_preset_id": "first-principles",
                      "default_prompt_prefix": "Deconstruct assumptions first.",
                      "default_model": "auto",
                      "presets": [
                        {
                          "id": "first-principles",
                          "name": "First Principles",
                          "description": "Strip down to fundamentals",
                          "prompt_prefix": "Deconstruct assumptions first.",
                          "built_in": true
                        },
                        {
                          "id": "custom-arch",
                          "name": "Architecture",
                          "description": "Focus on trade-offs",
                          "prompt_prefix": "Highlight architecture trade-offs.",
                          "built_in": false
                        }
                      ],
                      "available_models": [
                        {"id": "auto", "label": "Auto (Gateway default)", "provider": "", "model": ""},
                        {"id": "anthropic/claude-sonnet-4", "label": "Claude Sonnet 4", "provider": "anthropic", "model": "claude-sonnet-4"}
                      ]
                    }""",
                    HttpStatusCode.OK,
                    json,
                )
                else -> {
                    putBodies += req.body.toByteArray().decodeToString()
                    respond(
                        """{
                          "default_preset_id": "custom-arch",
                          "default_prompt_prefix": "Highlight architecture trade-offs.",
                          "default_model": "anthropic/claude-sonnet-4",
                          "presets": [
                            {
                              "id": "first-principles",
                              "name": "First Principles",
                              "description": "Strip down to fundamentals",
                              "prompt_prefix": "Deconstruct assumptions first.",
                              "built_in": true
                            },
                            {
                              "id": "custom-arch",
                              "name": "Architecture",
                              "description": "Focus on trade-offs",
                              "prompt_prefix": "Highlight architecture trade-offs.",
                              "built_in": false
                            }
                          ],
                          "available_models": [
                            {"id": "auto", "label": "Auto (Gateway default)", "provider": "", "model": ""},
                            {"id": "anthropic/claude-sonnet-4", "label": "Claude Sonnet 4", "provider": "anthropic", "model": "claude-sonnet-4"}
                          ]
                        }""",
                        HttpStatusCode.OK,
                        json,
                    )
                }
            }
        }

        val loaded = api.getIngestSettings(gateway).ok<IngestSettings>()
        assertEquals(HttpMethod.Get, requests[0].method)
        assertEquals("$base/ingest/settings", requests[0].url.encodedPath)
        assertEquals("first-principles", loaded.defaultPresetId)
        assertEquals("Deconstruct assumptions first.", loaded.defaultPromptPrefix)
        assertEquals("auto", loaded.defaultModel)
        assertEquals(2, loaded.presets.size)
        assertTrue(loaded.presets[0].builtIn)
        assertFalse(loaded.presets[1].builtIn)
        assertEquals("Architecture", loaded.presets[1].name)
        assertEquals(listOf("auto", "anthropic/claude-sonnet-4"), loaded.availableModels.map { it.id })
        assertEquals("anthropic", loaded.availableModels[1].provider)

        // Partial update omits null fields
        val updatedDefaults = api.updateIngestSettings(
            gateway,
            IngestSettingsUpdate(
                defaultPresetId = "custom-arch",
                defaultPromptPrefix = "Highlight architecture trade-offs.",
                defaultModel = "anthropic/claude-sonnet-4",
            ),
        ).ok<IngestSettings>()
        assertEquals(HttpMethod.Put, requests[1].method)
        assertEquals("$base/ingest/settings", requests[1].url.encodedPath)
        val defaultsPayload = Json.parseToJsonElement(putBodies[0]).jsonObject
        assertEquals(setOf("default_preset_id", "default_prompt_prefix", "default_model"), defaultsPayload.keys)
        assertEquals("custom-arch", defaultsPayload["default_preset_id"]!!.jsonPrimitive.content)
        assertEquals("Highlight architecture trade-offs.", defaultsPayload["default_prompt_prefix"]!!.jsonPrimitive.content)
        assertEquals("anthropic/claude-sonnet-4", defaultsPayload["default_model"]!!.jsonPrimitive.content)
        assertEquals("custom-arch", updatedDefaults.defaultPresetId)

        // Custom presets update serializes id, name, description, prompt_prefix only
        api.updateIngestSettings(
            gateway,
            IngestSettingsUpdate(
                customPresets = listOf(
                    IngestPromptPreset(
                        id = "custom-arch",
                        name = "Architecture",
                        description = "Focus on trade-offs",
                        promptPrefix = "Highlight architecture trade-offs.",
                        builtIn = false,
                    ),
                ),
            ),
        ).ok<IngestSettings>()
        val presetsPayload = Json.parseToJsonElement(putBodies[1]).jsonObject
        assertEquals(setOf("custom_presets"), presetsPayload.keys)
        val sentPreset = presetsPayload["custom_presets"]!!.jsonArray.single().jsonObject
        assertEquals(setOf("id", "name", "description", "prompt_prefix"), sentPreset.keys)
        assertEquals("custom-arch", sentPreset["id"]!!.jsonPrimitive.content)
        assertEquals("Architecture", sentPreset["name"]!!.jsonPrimitive.content)
        assertEquals("Focus on trade-offs", sentPreset["description"]!!.jsonPrimitive.content)
        assertEquals("Highlight architecture trade-offs.", sentPreset["prompt_prefix"]!!.jsonPrimitive.content)
    }

    @Test
    fun getIngestJobEncodesPathAndDecodesFullPlan() = runTest {
        var seen: HttpRequestData? = null
        val api = api { req ->
            seen = req
            respond(
                """{
                  "job_id": "job/a b",
                  "status": "ready_for_review",
                  "step": "plan_ready",
                  "progress_current": 4,
                  "progress_total": 4,
                  "language": "vi",
                  "warnings": ["trimmed pdf"],
                  "plan": {
                    "source_title": "Raft Paper Notes",
                    "source_type": "article",
                    "extracted_sources": [
                      {"kind": "url", "label": "raft.pdf", "char_count": 12400, "url": "https://example.com/raft", "warning": null},
                      {"kind": "asset", "label": "diagram.png", "char_count": 320, "asset_id": 7, "warning": "ocr partial"}
                    ],
                    "key_takeaways": ["Leader election prevents split brain"],
                    "creates": [
                      {
                        "id": "c1",
                        "title": "Raft Leader Election",
                        "type": "concept",
                        "tags": ["distributed-systems"],
                        "new_tags": ["consensus"],
                        "provenance": "source+web",
                        "summary": "Randomized election timeouts break ties.",
                        "has_mermaid": true,
                        "quality_bar": {"compound": "yes", "depth": "high", "distinct": "yes", "signal": "strong"}
                      }
                    ],
                    "updates": [
                      {
                        "id": "u1",
                        "slug": "deep-work",
                        "title": "Deep work",
                        "change_summary": "Add distributed systems analogy",
                        "has_contradiction": true,
                        "contradiction_detail": "Existing note claims single-threaded focus only"
                      }
                    ],
                    "pruned": [
                      {
                        "id": "p1",
                        "title": "Minor Footnote",
                        "type": "note",
                        "reason": "Too trivial for standalone note",
                        "failed_criterion": "depth",
                        "tags": ["misc"]
                      }
                    ],
                    "suggested_new_tags": [
                      {"name": "consensus", "description": "Distributed agreement protocols"}
                    ],
                    "web_insights": [
                      {
                        "angle": "Production adoption",
                        "summary": "Used in etcd and CockroachDB.",
                        "citations": [{"title": "etcd docs", "url": "https://etcd.io"}]
                      }
                    ],
                    "contradictions": ["Single-threaded vs replicated state"],
                    "open_threads": ["Compare Raft with Multi-Paxos"]
                  }
                }""",
                HttpStatusCode.OK,
                json,
            )
        }

        val job = api.getIngestJob(gateway, "job/a b").ok<IngestJob>()
        assertEquals(HttpMethod.Get, seen!!.method)
        assertEquals("$base/ingest/jobs/job%2Fa%20b", seen!!.url.encodedPath)
        assertEquals("ready_for_review", job.status)
        val plan = assertNotNull(job.plan)
        assertEquals("Raft Paper Notes", plan.sourceTitle)
        assertEquals("article", plan.sourceType)
        assertEquals(2, plan.extractedSources.size)
        assertEquals(12400, plan.extractedSources[0].charCount)
        assertEquals(7, plan.extractedSources[1].assetId)
        assertEquals("ocr partial", plan.extractedSources[1].warning)
        assertEquals(listOf("Leader election prevents split brain"), plan.keyTakeaways)

        val create = plan.creates.single()
        assertEquals("c1", create.id)
        assertEquals(listOf("distributed-systems"), create.tags)
        assertEquals(listOf("consensus"), create.newTags)
        assertTrue(create.hasMermaid)
        assertTrue(create.selected)
        assertEquals("high", create.qualityBar.depth)

        val update = plan.updates.single()
        assertEquals("u1", update.id)
        assertEquals("deep-work", update.slug)
        assertTrue(update.hasContradiction)
        assertEquals("Existing note claims single-threaded focus only", update.contradictionDetail)
        assertTrue(update.selected)

        val pruned = plan.pruned.single()
        assertEquals("p1", pruned.id)
        assertEquals("depth", pruned.failedCriterion)
        assertEquals(listOf("misc"), pruned.tags)

        assertEquals("consensus", plan.suggestedNewTags.single().name)
        assertEquals("etcd docs", plan.webInsights.single().citations.single().title)
        assertEquals(listOf("Single-threaded vs replicated state"), plan.contradictions)
        assertEquals(listOf("Compare Raft with Multi-Paxos"), plan.openThreads)
    }

    @Test
    fun commitAndCancelIngestJobSendExpectedPayloadsAndMapErrors() = runTest {
        val requests = mutableListOf<HttpRequestData>()
        var commitBody: String? = null
        val api = api { req ->
            requests += req
            when {
                req.method == HttpMethod.Post && req.url.encodedPath.endsWith("/commit") -> {
                    commitBody = req.body.toByteArray().decodeToString()
                    respond(
                        """{
                          "job_id": "job 9",
                          "status": "completed",
                          "step": "done",
                          "progress_current": 2,
                          "progress_total": 2,
                          "result": {
                            "source_id": "src-9",
                            "source_title": "Raft Paper Notes",
                            "created_notes": [{"slug": "raft-leader-election", "title": "Raft Leader Election", "type": "concept", "tags": ["consensus"]}],
                            "updated_notes": [{"slug": "deep-work", "title": "Deep work", "type": "concept", "tags": ["focus"]}],
                            "created_tags": ["consensus"],
                            "warnings": ["skipped duplicate link"]
                          }
                        }""",
                        HttpStatusCode.OK,
                        json,
                    )
                }
                req.method == HttpMethod.Delete -> respond("""{"cancelled":true}""", HttpStatusCode.OK, json)
                else -> respond("{}", HttpStatusCode.NotFound, json)
            }
        }

        val committed = api.commitIngestJob(
            gateway,
            "job 9",
            IngestCommitRequest(
                language = IngestLanguage.En,
                creates = listOf(
                    IngestApprovedCreate(
                        id = "c1",
                        title = "Raft Leader Election",
                        type = "concept",
                        tags = listOf("consensus"),
                        provenance = "source+web",
                        summary = "Election overview",
                        hasMermaid = true,
                    ),
                ),
                updates = listOf(
                    IngestApprovedUpdate(
                        id = "u1",
                        slug = "deep-work",
                        changeSummary = "Add analogy",
                        hasContradiction = true,
                        contradictionDetail = "Clarify scope",
                    ),
                ),
                newTags = listOf(IngestNewTagProposal("consensus", "Agreement protocols")),
            ),
        ).ok<IngestJob>()

        assertEquals("$base/ingest/jobs/job%209/commit", requests[0].url.encodedPath)
        val sent = Json.parseToJsonElement(commitBody!!).jsonObject
        assertEquals("en", sent["language"]!!.jsonPrimitive.content)
        val sentCreate = sent["creates"]!!.jsonArray.single().jsonObject
        assertEquals("c1", sentCreate["id"]!!.jsonPrimitive.content)
        assertTrue(sentCreate["has_mermaid"]!!.jsonPrimitive.content.toBoolean())
        assertEquals(listOf("consensus"), sentCreate["tags"]!!.jsonArray.map { it.jsonPrimitive.content })
        val sentUpdate = sent["updates"]!!.jsonArray.single().jsonObject
        assertEquals("deep-work", sentUpdate["slug"]!!.jsonPrimitive.content)
        assertEquals("Add analogy", sentUpdate["change_summary"]!!.jsonPrimitive.content)
        assertTrue(sentUpdate["has_contradiction"]!!.jsonPrimitive.content.toBoolean())
        assertEquals("Clarify scope", sentUpdate["contradiction_detail"]!!.jsonPrimitive.content)
        val sentTag = sent["new_tags"]!!.jsonArray.single().jsonObject
        assertEquals("consensus", sentTag["name"]!!.jsonPrimitive.content)
        assertEquals("Agreement protocols", sentTag["description"]!!.jsonPrimitive.content)

        val result = assertNotNull(committed.result)
        assertEquals("src-9", result.sourceId)
        assertEquals(listOf("raft-leader-election"), result.createdNotes.map { it.slug })
        assertEquals(listOf("deep-work"), result.updatedNotes.map { it.slug })
        assertEquals(listOf("consensus"), result.createdTags)
        assertEquals(listOf("skipped duplicate link"), result.warnings)

        assertIs<ApiResult.Success<Unit>>(api.cancelIngestJob(gateway, "job 9"))
        assertEquals(HttpMethod.Delete, requests[1].method)
        assertEquals("$base/ingest/jobs/job%209", requests[1].url.encodedPath)

        val missing = api { respond("""{"detail":"Not Found"}""", HttpStatusCode.NotFound, json) }
        val failed404 = assertIs<ApiResult.Failed>(missing.startIngestAnalyze(gateway, IngestAnalyzeRequest(context = "hi")))
        assertEquals(404, failed404.status)
        assertTrue(failed404.isMissing)

        val invalid = api { respond("""{"detail":"Provide context, urls, or assets"}""", HttpStatusCode.UnprocessableEntity, json) }
        val failed422 = assertIs<ApiResult.Failed>(invalid.startIngestAnalyze(gateway, IngestAnalyzeRequest()))
        assertEquals(422, failed422.status)
        assertEquals("Provide context, urls, or assets", failed422.message)
    }

    @Test
    fun listsActiveIngestJobs() = runTest {
        var seen: HttpRequestData? = null
        val api = api { req ->
            seen = req
            respond(
                """{
                  "jobs": [
                    {
                      "job_id": "job-run",
                      "status": "analyzing",
                      "step": "synthesizing",
                      "progress_current": 2,
                      "progress_total": 4,
                      "language": "vi",
                      "title": "Distributed Consensus",
                      "created_at": "2026-12-27T04:00:00Z",
                      "updated_at": "2026-12-27T04:01:00Z"
                    },
                    {
                      "job_id": "job-ready",
                      "status": "ready_for_review",
                      "step": "plan_ready",
                      "progress_current": 4,
                      "progress_total": 4,
                      "language": "en",
                      "title": "Raft Paper Notes"
                    },
                    {
                      "job_id": "job-fail",
                      "status": "failed",
                      "step": "extracting",
                      "title": "Broken PDF",
                      "error": "Timeout fetching source"
                    }
                  ]
                }""",
                HttpStatusCode.OK,
                json,
            )
        }

        val jobs = api.listIngestJobs(gateway).ok<List<IngestJobSummary>>()
        assertEquals(HttpMethod.Get, seen!!.method)
        assertEquals("$base/ingest/jobs", seen!!.url.encodedPath)
        assertEquals("true", seen!!.url.parameters["active_only"])
        assertEquals("10", seen!!.url.parameters["limit"])
        assertEquals(3, jobs.size)

        val running = jobs[0]
        assertEquals("job-run", running.jobId)
        assertEquals("synthesizing", running.step)
        assertEquals(2, running.progressCurrent)
        assertEquals(4, running.progressTotal)
        assertEquals("Distributed Consensus", running.title)
        assertTrue(running.isRunning)
        assertFalse(running.isReadyForReview)
        assertFalse(running.isFailed)

        val ready = jobs[1]
        assertEquals("job-ready", ready.jobId)
        assertEquals("en", ready.language)
        assertFalse(ready.isRunning)
        assertTrue(ready.isReadyForReview)
        assertFalse(ready.isFailed)

        val failed = jobs[2]
        assertEquals("job-fail", failed.jobId)
        assertEquals("Timeout fetching source", failed.error)
        assertFalse(failed.isRunning)
        assertFalse(failed.isReadyForReview)
        assertTrue(failed.isFailed)
    }
}

class KnowledgeStoreTest {
    private val a = GatewayUrl.parse("https://a.example.ts.net")
    private val b = GatewayUrl.parse("https://b.example.ts.net")
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    private fun store(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) =
        KnowledgeStore(KnowledgeApi(createHttpClient(MockEngine(handler))))

    @Test
    fun remembersPerGatewayWhetherThePluginIsThere() = runTest {
        val store = store { req ->
            if (req.url.host.startsWith("a.")) respond("""{"ok":true}""", HttpStatusCode.OK, json)
            else respond("""{"detail":"Not Found"}""", HttpStatusCode.NotFound, json)
        }
        assertEquals(KnowledgeAvailability.Unknown, store.availabilityOf(a))
        assertEquals(KnowledgeAvailability.Present, store.check(a))
        assertEquals(KnowledgeAvailability.Missing, store.check(b))
        assertEquals(KnowledgeAvailability.Present, store.availabilityOf(a))
        assertEquals(KnowledgeAvailability.Missing, store.availabilityOf(b))
    }

    @Test
    fun aGatewayThatCantBeReachedKeepsItsLastAnswer() = runTest {
        var up = true
        val store = store { if (up) respond("""{"ok":true}""", HttpStatusCode.OK, json) else respond("{}", HttpStatusCode.BadGateway, json) }
        assertEquals(KnowledgeAvailability.Unknown, store.also { up = false }.check(a))
        up = true
        store.check(a)
        up = false
        assertEquals(KnowledgeAvailability.Present, store.check(a))
    }

    @Test
    fun aNewerRequestToOpenANoteIsNotDroppedByConsumingTheOlder() = runTest {
        val store = store { respond("{}", HttpStatusCode.OK, json) }
        store.requestOpen(a, "one")
        val first = store.pendingOpen.value!!
        store.requestOpen(a, "two")
        store.consume(first)
        assertEquals("two", store.pendingOpen.value?.slug)
        store.consume(store.pendingOpen.value!!)
        assertNull(store.pendingOpen.value)
    }

    @Test
    fun tracksIngestJobsPerGatewayAndClearsOn404OrTerminalSync() = runTest {
        val store = store { req ->
            if (req.url.host.startsWith("a.")) {
                respond(
                    """{"jobs":[{"job_id":"job-1","status":"analyzing","title":"Alpha"}]}""",
                    HttpStatusCode.OK,
                    json,
                )
            } else {
                respond("""{"detail":"Not Found"}""", HttpStatusCode.NotFound, json)
            }
        }
        assertEquals(listOf("job-1"), store.refreshIngestJobs(a).map { it.jobId })
        assertEquals(emptyList(), store.refreshIngestJobs(b))
        assertEquals(1, store.ingestJobsOf(a).size)
        assertTrue(store.ingestJobsOf(b).isEmpty())

        store.syncIngestJob(a, IngestJobSummary(jobId = "job-1", status = "ready_for_review", title = "Alpha Plan"))
        assertEquals("Alpha Plan", store.ingestJobsOf(a).single().title)
        assertTrue(store.ingestJobsOf(a).single().isReadyForReview)

        store.syncIngestJob(a, IngestJobSummary(jobId = "job-1", status = "completed"))
        assertTrue(store.ingestJobsOf(a).isEmpty())
    }
}
