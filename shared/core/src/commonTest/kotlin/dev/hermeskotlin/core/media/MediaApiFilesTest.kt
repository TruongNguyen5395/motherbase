package dev.hermeskotlin.core.media

import dev.hermeskotlin.core.gateway.GatewayUrl
import dev.hermeskotlin.core.network.ApiResult
import dev.hermeskotlin.core.network.createHttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class MediaApiFilesTest {

    private val url = GatewayUrl.parse("https://hermes.example.ts.net")
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    @Test
    fun readTextAsksForThePathInTheProfile() = runTest {
        var asked: String? = null
        val api = MediaApi(createHttpClient(MockEngine { request ->
            asked = "${request.url.encodedPath}?${request.url.encodedQuery}"
            respond(
                """{"binary":false,"byteSize":900000,"language":"markdown","mimeType":"text/markdown","path":"/opt/a b.md","text":"# Hi","truncated":true}""",
                HttpStatusCode.OK, json,
            )
        }))

        val text = assertIs<ApiResult.Success<FileText>>(api.readText(url, "/opt/a b.md", "rin")).value

        assertEquals("/api/fs/read-text?path=%2Fopt%2Fa+b.md&profile=rin", asked)
        assertEquals(FileText("# Hi", 900_000, truncated = true, binary = false, language = "markdown"), text)
    }

    @Test
    fun aNewFolderIsAskedForByPath() = runTest {
        var asked: String? = null
        val api = MediaApi(createHttpClient(MockEngine { request ->
            asked = "${request.method.value} ${request.url.encodedPath} ${request.body.toByteArray().decodeToString()}"
            respond("""{"ok":true,"path":"/home/me/projects/site"}""", HttpStatusCode.OK, json)
        }))

        assertIs<ApiResult.Success<Unit>>(api.makeFolder(url, "~/projects/site"))
        assertEquals("""POST /api/files/mkdir {"path":"~/projects/site"}""", asked)
    }

    @Test
    fun aFolderTheGatewayRefusesSaysWhy() = runTest {
        val api = MediaApi(createHttpClient(MockEngine {
            respond("""{"detail":"A file already exists at that path"}""", HttpStatusCode.Conflict, json)
        }))

        assertEquals("A file already exists at that path", assertIs<ApiResult.Failed>(api.makeFolder(url, "/srv/a")).message)
    }

    @Test
    fun aGatewayWithoutMkdirSaysItCantMakeFolders() = runTest {
        // An older dashboard's own 404, FastAPI's, a proxy's non-JSON page, and the GET-only catch-all's 405.
        val replies = listOf(
            Triple("""{"detail":"No such API endpoint: /api/files/mkdir"}""", HttpStatusCode.NotFound, json),
            Triple("""{"detail":"Not Found"}""", HttpStatusCode.NotFound, json),
            Triple("<html>404</html>", HttpStatusCode.NotFound, headersOf(HttpHeaders.ContentType, "text/html")),
            Triple("""{"detail":"Method Not Allowed"}""", HttpStatusCode.MethodNotAllowed, json),
        )
        for ((body, status, headers) in replies) {
            val api = MediaApi(createHttpClient(MockEngine { respond(body, status, headers) }))
            assertEquals(MediaApi.NO_MKDIR, assertIs<ApiResult.Failed>(api.makeFolder(url, "/srv/a")).message, body)
        }
    }

    @Test
    fun plainTextHasNoLanguage() = runTest {
        val api = MediaApi(createHttpClient(MockEngine {
            respond("""{"binary":false,"byteSize":2,"language":"text","text":"hi","truncated":false}""", HttpStatusCode.OK, json)
        }))
        assertEquals(null, assertIs<ApiResult.Success<FileText>>(api.readText(url, "/a.txt")).value.language)
    }

    @Test
    fun aMissingFileIsReportedNotRetriedElsewhere() = runTest {
        val paths = mutableListOf<String>()
        val api = MediaApi(createHttpClient(MockEngine { request ->
            paths += request.url.encodedPath
            respond("""{"detail":"File not found"}""", HttpStatusCode.NotFound, json)
        }))

        val result = assertIs<ApiResult.Failed>(api.download(url, "/gone.txt"))

        assertEquals(404, result.status)
        assertEquals(listOf("/api/fs/download"), paths)
    }

    @Test
    fun aGatewayWithoutFsDownloadFallsBackToManagedFiles() = runTest {
        val paths = mutableListOf<String>()
        val api = MediaApi(createHttpClient(MockEngine { request ->
            paths += request.url.encodedPath
            if (request.url.encodedPath == "/api/fs/download") {
                respond("""{"detail":"Not Found"}""", HttpStatusCode.NotFound, json)
            } else {
                respond("bytes", HttpStatusCode.OK)
            }
        }))

        val bytes = assertIs<ApiResult.Success<ByteArray>>(api.download(url, "/a.txt")).value

        assertEquals("bytes", bytes.decodeToString())
        assertEquals(listOf("/api/fs/download", "/api/files/download"), paths)
    }

    @Test
    fun aProfilesFileIsntFetchedFromTheHostInstead() = runTest {
        val paths = mutableListOf<String>()
        val api = MediaApi(createHttpClient(MockEngine { request ->
            paths += request.url.encodedPath
            respond("""{"detail":"Not Found"}""", HttpStatusCode.NotFound, json)
        }))

        val result = assertIs<ApiResult.Failed>(api.download(url, "/a.txt", "rin"))

        assertEquals(MediaApi.NO_PROFILE_DOWNLOAD, result.message)
        assertEquals(listOf("/api/fs/download"), paths)
    }

    @Test
    fun aFileOverTheCapIsRefusedWhileItStreams() = runTest {
        val api = MediaApi(createHttpClient(MockEngine { respond("x".repeat(2_000), HttpStatusCode.OK) }), maxDownloadBytes = 1_000)

        val result = assertIs<ApiResult.Failed>(api.download(url, "/big.bin"))

        assertEquals(413, result.status)
        assertEquals(MediaApi.TOO_LARGE, result.message)
    }

    @Test
    fun aFileAtTheCapComesWhole() = runTest {
        val api = MediaApi(createHttpClient(MockEngine { respond("x".repeat(1_000), HttpStatusCode.OK) }), maxDownloadBytes = 1_000)
        assertEquals(1_000, assertIs<ApiResult.Success<ByteArray>>(api.download(url, "/ok.bin")).value.size)
    }

    @Test
    fun workspaceRelativeReadsAndDownloadsForwardSessionId() = runTest {
        val queries = mutableListOf<String>()
        val api = MediaApi(createHttpClient(MockEngine { request ->
            queries += "${request.url.encodedPath}?profile=${request.url.parameters["profile"]}&session=${request.url.parameters["session_id"]}"
            if (request.url.encodedPath == "/api/fs/read-text") {
                respond("""{"text":"ok","byteSize":2,"truncated":false,"binary":false}""", HttpStatusCode.OK, json)
            } else {
                respond("pdf", HttpStatusCode.OK)
            }
        }))

        assertIs<ApiResult.Success<FileText>>(api.readText(url, "attachments/spec.pdf", profile = "default", sessionId = "s-42"))
        assertIs<ApiResult.Success<ByteArray>>(api.download(url, "attachments/spec.pdf", profile = "default", sessionId = "s-42"))

        assertEquals(
            listOf(
                "/api/fs/read-text?profile=default&session=s-42",
                "/api/fs/download?profile=default&session=s-42",
            ),
            queries,
        )
    }

    @Test
    fun downloadToStreamsPastTheMemoryCapAndReportsProgress() = runTest {
        val payload = "abcd".repeat(30_000) // 120 KB, larger than small memory cap in test
        val api = MediaApi(
            createHttpClient(MockEngine {
                respond(payload, HttpStatusCode.OK, headersOf(HttpHeaders.ContentLength, payload.length.toString()))
            }),
            maxDownloadBytes = 1_000,
        )
        val collected = mutableListOf<Byte>()
        val progress = mutableListOf<Pair<Long, Long?>>()

        val bytesWritten = assertIs<ApiResult.Success<Long>>(
            api.downloadTo(url, "/large.bin", maxBytes = null, onProgress = { done, total -> progress += done to total }) { chunk ->
                chunk.forEach { collected += it }
            },
        ).value

        assertEquals(payload.length.toLong(), bytesWritten)
        assertEquals(payload, collected.toByteArray().decodeToString())
        assertEquals(payload.length.toLong() to payload.length.toLong(), progress.last())
    }

    @Test
    fun readTextHeadUsesRangeAndParsesContentRangeAndUtf8Boundary() = runTest {
        var sentRange: String? = null
        // 3-byte UTF-8 char at cut boundary: "hi" + first 2 bytes of "ệ" (0xE1 0xBB 0x87)
        val raw = byteArrayOf('h'.code.toByte(), 'i'.code.toByte(), 0xE1.toByte(), 0xBB.toByte())
        val api = MediaApi(createHttpClient(MockEngine { request ->
            sentRange = request.headers[HttpHeaders.Range]
            respond(
                raw,
                HttpStatusCode.PartialContent,
                headersOf(
                    HttpHeaders.ContentRange to listOf("bytes 0-3/90000000"),
                    HttpHeaders.ContentLength to listOf(raw.size.toString()),
                ),
            )
        }))

        val head = assertIs<ApiResult.Success<FileText>>(api.readTextHead(url, "/huge.log", "default", maxBytes = 4)).value

        assertEquals("bytes=0-3", sentRange)
        assertEquals("hi", head.text)
        assertEquals(90_000_000L, head.byteSize)
        assertEquals(true, head.truncated)
        assertEquals(false, head.binary)
    }

    @Test
    fun readTextHeadMarksBinaryWhenNulBytesPresent() = runTest {
        val api = MediaApi(createHttpClient(MockEngine {
            respond(
                byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x00, 0x01),
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentLength, "75000000"),
            )
        }))

        val head = assertIs<ApiResult.Success<FileText>>(api.readTextHead(url, "/archive.zip", maxBytes = 6)).value

        assertEquals("", head.text)
        assertEquals(true, head.binary)
        assertEquals(75_000_000L, head.byteSize)
    }

    @Test
    fun readFullTextDecodesUtf8DocumentAndEnforcesMaxBytes() = runTest {
        val html = "<!doctype html><meta charset=\"utf-8\"><p>Tóm tắt dữ liệu</p>"
        val htmlBytes = html.encodeToByteArray()
        val api = MediaApi(createHttpClient(MockEngine { request ->
            when (request.url.parameters["path"]) {
                "/opt/diagram.html" -> respond(
                    htmlBytes,
                    HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentLength, htmlBytes.size.toString()),
                )
                "/opt/huge.html" -> respond(
                    "x".repeat(2_000),
                    HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentLength, "2000"),
                )
                else -> respond(byteArrayOf(0x00, 0x01, 0x02), HttpStatusCode.OK)
            }
        }))

        val full = assertIs<ApiResult.Success<FileText>>(
            api.readFullText(url, "/opt/diagram.html", profile = "default", maxBytes = 1_024, language = "html"),
        ).value
        assertEquals(html, full.text)
        assertEquals(htmlBytes.size.toLong(), full.byteSize)
        assertEquals(false, full.truncated)
        assertEquals(false, full.binary)
        assertEquals("html", full.language)

        val tooBig = assertIs<ApiResult.Failed>(api.readFullText(url, "/opt/huge.html", maxBytes = 1_024))
        assertEquals(413, tooBig.status)

        val binary = assertIs<ApiResult.Success<FileText>>(api.readFullText(url, "/opt/bin.html", maxBytes = 1_024)).value
        assertEquals(true, binary.binary)
        assertEquals("", binary.text)
    }
}
