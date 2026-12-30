package dev.hermeskotlin.core.chat

import dev.hermeskotlin.core.media.GatewayFile
import dev.hermeskotlin.core.sessions.SessionMessage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChatArtifactsTest {

    @Test
    fun extractsModifiedFilesFromWritePatchAndHistoryExcludingFailedTools() {
        val storedPatch = """
            {"mode":"patch","patch":"*** Begin Patch\n*** Update File: src/Main.kt\n@@\n*** Add File: docs/readme.md\n*** Delete File: old.txt\n*** End Patch"}
        """.trimIndent()
        val storedWrite = """{"path":"/opt/data/report.pdf","content":"..."}"""
        val storedFailed = """{"path":"/opt/data/ignored.txt","content":"..."}"""
        val messages = historyToMessages(
            listOf(
                SessionMessage(
                    id = 1,
                    role = "assistant",
                    content = JsonPrimitive("Done"),
                    toolCalls = Json.parseToJsonElement(
                        """[
                            {"id":"t1","function":{"name":"write_file","arguments":$storedWrite}},
                            {"id":"t2","function":{"name":"patch","arguments":$storedPatch}},
                            {"id":"t3","function":{"name":"write_file","arguments":$storedFailed}}
                        ]""",
                    ),
                ),
                SessionMessage(id = 2, role = "tool", toolCallId = "t1", content = JsonPrimitive("""{"resolved_path":"/opt/data/report.pdf"}""")),
                SessionMessage(id = 3, role = "tool", toolCallId = "t2", content = JsonPrimitive("""{"ok":true}""")),
                SessionMessage(id = 4, role = "tool", toolCallId = "t3", content = JsonPrimitive("""{"error":"Permission denied"}""")),
            ),
        )
        val artifacts = extractChatArtifacts(messages)
        assertEquals(
            listOf("docs/readme.md", "src/Main.kt", "/opt/data/report.pdf"),
            artifacts.modifiedFiles.map { it.path },
        )
        assertEquals("readme.md", artifacts.modifiedFiles.first().name)
        assertEquals("docs", artifacts.modifiedFiles.first().folder)
    }

    @Test
    fun extractsUploadsAndPreservesGatewayPathsForPdfsAndFiles() {
        val messages = historyToMessages(
            listOf(
                SessionMessage(id = 1, role = "user", content = JsonPrimitive("@file:attachments/notes.txt\n@file:\"attachments/my spec.pdf\"\n\nCheck both")),
                SessionMessage(id = 2, role = "user", content = JsonPrimitive("@image:/opt/data/images/photo.jpg\n\nLook")),
                SessionMessage(id = 3, role = "user", content = JsonPrimitive("@file:attachments/notes.txt\n\nAgain")),
            ),
        )
        val artifacts = extractChatArtifacts(messages)
        // Newest first, deduplicated by gatewayPath.
        assertEquals(
            listOf("attachments/notes.txt", "/opt/data/images/photo.jpg", "attachments/my spec.pdf"),
            artifacts.uploads.map { it.gatewayPath },
        )
        assertEquals(
            listOf(AttachmentKind.File, AttachmentKind.Image, AttachmentKind.Pdf),
            artifacts.uploads.map { it.kind },
        )
        assertTrue(artifacts.uploads.all { it.canPreview })
    }

    @Test
    fun ignoresReadOnlyToolsWhenBuildingModifiedFiles() {
        val artifacts = extractChatArtifacts(
            listOf(
                ChatMessage.Assistant(
                    key = "a1",
                    tools = listOf(
                        ToolActivity("1", "read_file", editedFiles = extractEditedFilePaths("read_file", Json.parseToJsonElement("""{"path":"/opt/data/a.txt"}"""))),
                        ToolActivity("2", "write_file", editedFiles = extractEditedFilePaths("write_file", Json.parseToJsonElement("""{"path":"/opt/data/out.html"}"""))),
                    ),
                ),
            ),
        )
        assertEquals(listOf("/opt/data/out.html"), artifacts.modifiedFiles.map { it.path })
        assertFalse(artifacts.isEmpty)
    }

    @Test
    fun extractsReferencedFilesFromLinksMediaAndOpenedFilesWithoutDuplicatesOrCodeNoise() {
        val messages = listOf(
            ChatMessage.User(
                key = "u1",
                text = "Check file:///opt/prev/user-notes.txt and [site](https://example.com/a.pdf)",
                attachments = listOf(
                    ShownAttachment("att1", "uploaded.pdf", AttachmentKind.Pdf, gatewayPath = "/opt/prev/uploaded.pdf"),
                ),
            ),
            ChatMessage.Assistant(
                key = "a1",
                tools = listOf(
                    ToolActivity("w1", "write_file", editedFiles = listOf("/opt/curr/edited.md")),
                ),
                text = """
                    See [old](/opt/prev/report.pdf#L12), [edited](/opt/curr/edited.md), [same upload](/opt/prev/uploaded.pdf), [route](/api/fs/download), </div>, [dir](/opt/dir/).
                    `file:///opt/inline-code.txt`
                    ```sh
                    [fence](/opt/fenced.md)
                    file:///opt/fenced.sh
                    ```
                    MEDIA:/opt/prev/chart.png
                    ::preview{file="/opt/prev/widget.html"}
                """.trimIndent(),
            ),
        )
        val artifacts = extractChatArtifacts(
            messages = messages,
            openedFiles = listOf(
                GatewayFile("/opt/docs/nested.md"),
                GatewayFile("/opt/prev/report.pdf", line = 12),
            ),
        )
        assertEquals(
            listOf(
                "/opt/docs/nested.md",
                "/opt/prev/widget.html",
                "/opt/prev/chart.png",
                "/opt/prev/report.pdf",
                "/opt/prev/user-notes.txt",
            ),
            artifacts.referencedFiles.map { it.path },
        )
        assertEquals(12, requireNotNull(artifacts.referencedFiles.first { it.name == "report.pdf" }.line))
    }

    @Test
    fun extractsConversationWebLinksFromUserAndAssistantIncludingInternalHostsAndExcludesCodeAndImages() {
        val messages = listOf(
            ChatMessage.User(
                key = "u1",
                text = """
                    Compare [Staging WIP](http://192.168.1.10:8055/admin/import) and https://en.wikipedia.org/wiki/Foo_(bar).
                    Also check <https://docs.example.com/guide> and `https://ignored-inline.example.com`.
                """.trimIndent(),
                timestamp = 100.0,
            ),
            ChatMessage.Assistant(
                key = "a1",
                text = """
                    Here are the references:
                    - [API Reference](https://api.example.com/v1?page=2)
                    - http://localhost:3000/dashboard, plus http://192.168.1.10:8055/admin/import!
                    - ![Diagram](https://cdn.example.com/ignored-image.png)
                    ```bash
                    curl https://ignored-fenced.example.com/secret
                    ```
                """.trimIndent(),
                timestamp = 200.0,
            ),
        )
        val artifacts = extractChatArtifacts(messages)
        // Newest message first; within a message first-mention order; dedup keeps newest sender/messageKey and adopts earlier Markdown label.
        assertEquals(
            listOf(
                "https://api.example.com/v1?page=2",
                "http://localhost:3000/dashboard",
                "http://192.168.1.10:8055/admin/import",
                "https://en.wikipedia.org/wiki/Foo_(bar)",
                "https://docs.example.com/guide",
            ),
            artifacts.links.map { it.url },
        )
        val staging = artifacts.links.first { it.url == "http://192.168.1.10:8055/admin/import" }
        assertEquals("Staging WIP", staging.label)
        assertEquals("192.168.1.10:8055", staging.host)
        assertEquals(LinkSender.Assistant, staging.sender)
        assertEquals("a1", staging.messageKey)

        val local = artifacts.links.first { it.url == "http://localhost:3000/dashboard" }
        assertEquals(null, local.label)
        assertEquals("localhost:3000", local.host)
        assertEquals(LinkSender.Assistant, local.sender)

        val wiki = artifacts.links.first { it.url == "https://en.wikipedia.org/wiki/Foo_(bar)" }
        assertEquals("en.wikipedia.org", wiki.host)
        assertEquals(LinkSender.User, wiki.sender)
        assertEquals("u1", wiki.messageKey)
    }
}
