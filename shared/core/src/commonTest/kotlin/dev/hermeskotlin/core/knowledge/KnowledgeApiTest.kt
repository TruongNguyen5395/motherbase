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
}
