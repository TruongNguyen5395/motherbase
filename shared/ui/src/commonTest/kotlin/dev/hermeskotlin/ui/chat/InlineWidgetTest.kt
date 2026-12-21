package dev.hermeskotlin.ui.chat

import dev.hermeskotlin.core.chat.ReplyMedia
import dev.hermeskotlin.core.media.FileText
import dev.hermeskotlin.core.media.GatewayFile
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InlineWidgetTest {
    private val theme = WidgetTheme("#111111", "#222222", "#333333", "#444444", "#555555", false, 16f)

    @Test
    fun olderOrUnknownWebViewsCannotRunWidgetsWithoutNetworkIsolation() {
        assertTrue(supportsWidgetIsolation("152.0.7977.0"))
        assertTrue(supportsWidgetIsolation("155.0.8059.43"))
        listOf(null, "", "unknown", "151.0.0.0").forEach { assertFalse(supportsWidgetIsolation(it)) }
    }

    @Test
    fun onlyExplicitWorkspaceHtmlIsEligible() {
        fun item(path: String, preview: Boolean = true) = ReplyMedia(path, path.substringAfterLast('/'), false, preview = preview)
        assertEquals(GatewayFile("/tmp/chart.HTML"), widgetFile(item("/tmp/chart.HTML")))
        assertEquals(GatewayFile("~/chart.htm"), widgetFile(item("~/chart.htm")))
        assertEquals(GatewayFile("/tmp/chart.html"), widgetFile(item("file:///tmp/chart.html")))
        assertNull(widgetFile(item("/tmp/chart.html", preview = false)))
        listOf("https://example.com/a.html", "data:text/html,a", "//example.com/a.html", "chart.html", "/tmp/a.pdf").forEach {
            assertNull(widgetFile(item(it)), it)
        }
    }

    @Test
    fun partialBinaryEmptyAndLargeDocumentsAreNotExecuted() {
        fun text(value: String = "<p>hello</p>", size: Long = 12, truncated: Boolean = false, binary: Boolean = false) =
            FileText(value, size, truncated, binary)
        assertNull(widgetProblem(text()))
        assertNull(widgetProblem(text(size = 940 * 1024)))
        assertEquals(FileProblem.WidgetUnreadable, widgetProblem(text(truncated = true)))
        assertEquals(FileProblem.WidgetNotHtml, widgetProblem(text(binary = true)))
        assertEquals(FileProblem.WidgetEmpty, widgetProblem(text(value = "  ")))
        assertEquals(
            FileProblem.WidgetTooBig(MAX_WIDGET_BYTES.toLong()),
            widgetProblem(text(size = MAX_WIDGET_BYTES.toLong() + 1)),
        )
        assertEquals(
            FileProblem.WidgetTooBig(1_024L),
            widgetProblem(text(value = "é".repeat(513), size = 513), maxBytes = 1_024),
        )
    }

    @Test
    fun utf8ByteSizeCountsMultiByteAndSurrogatePairs() {
        assertEquals(5L, utf8ByteSize("hello"))
        assertEquals(2L, utf8ByteSize("é"))
        assertEquals(3L, utf8ByteSize("ệ"))
        assertEquals(4L, utf8ByteSize("😀"))
        val mixed = "Tóm tắt dữ liệu 😀"
        assertEquals(mixed.encodeToByteArray().size.toLong(), utf8ByteSize(mixed))
    }

    @Test
    fun wrapperDeclaresUtf8CharsetAheadOfEmbeddedFontInOuterAndSrcdoc() {
        val fakeBigFont = "A".repeat(4_096)
        val html = "<!doctype html><html><head><meta charset=\"utf-8\"></head><body><p>Dữ liệu tiếng Việt</p></body></html>"
        val result = widgetDocument(html, theme, fakeBigFont)
        val outerMeta = result.indexOf("<meta charset=\"utf-8\">")
        assertTrue(outerMeta in 0..128, "outer <meta charset=utf-8> must be inside HTML5 prescan window: $outerMeta")
        val srcdocStart = result.indexOf("srcdoc=\"")
        assertTrue(srcdocStart > 0)
        val innerMeta = result.indexOf("&lt;meta charset=&quot;utf-8&quot;&gt;", srcdocStart)
        val fontStart = result.indexOf("data:font/ttf;base64,", srcdocStart)
        assertTrue(innerMeta in (srcdocStart + 1)..(srcdocStart + 128), "srcdoc <meta charset=utf-8> must precede font: $innerMeta")
        assertTrue(innerMeta < fontStart)
        assertTrue(result.contains("Dữ liệu tiếng Việt"))
    }

    @Test
    fun wrapperKeepsHostileMarkupInsideTheSandboxedDocument() {
        val html = "\" onload=\"alert(1)\"><script>parent.document.body.remove()</script></iframe><p>&quoted</p>"
        val result = widgetDocument(html, theme, "Zm9udA==")
        assertTrue(result.contains("srcdoc=\"&lt;!doctype html&gt;"))
        assertTrue(result.contains("sandbox=\"allow-scripts\""))
        assertFalse(result.contains("allow-same-origin"))
        assertEquals(1, Regex("<iframe ").findAll(result).count())
        assertEquals(1, Regex("</iframe>").findAll(result).count())
        assertFalse(result.contains(html))
        assertTrue(result.contains("&lt;/iframe&gt;"))
        assertTrue(result.contains("&amp;quoted"))
        assertTrue(result.contains("connect-src 'none'"))
        assertTrue(result.contains("form-action 'none'"))
    }

    @Test
    fun preludeUsesResolvedAppearanceAndPrecedesPageStyles() {
        val result = widgetDocument("<style>:root{--accent:red}</style>", theme, "Zm9udA==")
        assertTrue(result.indexOf("--accent:#333333") < result.indexOf("--accent:red"))
        listOf("--foreground:#111111", "--muted-foreground:#222222", "--border:#444444", "--card:#555555",
            "color-scheme:light", "font-size:16.0px", "data:font/ttf;base64,Zm9udA==").forEach {
            assertTrue(result.contains(it), it)
        }
        assertTrue(widgetDocument("<p>dark</p>", theme.copy(dark = true), "").contains("color-scheme:dark"))
    }

    @Test
    fun themeColorsKeepTheirTransparency() {
        // Herald's dark-theme line: white at 7%, which as #ffffff drew solid white widget borders.
        assertEquals("#ffffff12", cssColor(0x12ffffff))
        assertEquals("#16161aff", cssColor(0xff16161a.toInt()))
        assertEquals("#00000000", cssColor(0))
    }

    @Test
    fun theWidgetReportsOnlyThroughTheWrapperTitle() {
        val result = widgetDocument("<p>tall</p>", theme, "")
        // Inside the sandboxed document, ahead of the widget's own markup.
        assertTrue(result.indexOf("parent.postMessage({heraldReport:v},'*')") in 0 until result.indexOf("&lt;p&gt;tall"))
        // The wrapper takes only a well-formed report from its own frame, and only as its title.
        assertTrue(result.contains("e.source===f.contentWindow"))
        assertTrue(result.contains("/^t?b?\\|[0-9,;-]{0,500}\\|[0-9a-z]{1,8}$/.test(v))document.title='$WIDGET_REPORT'+v"))
    }

    @Test
    fun aReportReadsItsEndsAndAreas() {
        assertEquals(WidgetReport(atTop = true, atBottom = false, keeps = listOf(WidgetArea(0f, 10f, 300f, 40f))),
            widgetReport("${WIDGET_REPORT}t|0,10,300,40|k3x9a"))
        assertEquals(WidgetReport(atTop = false, atBottom = true, keeps = listOf(WidgetArea(-5f, 0f, 1f, 1f))),
            widgetReport("${WIDGET_REPORT}b|-5,0,1,1;1,2,3;x,1,2,3|k3x9a"))
        assertEquals(WidgetReport(), widgetReport("${WIDGET_REPORT}tb||k3x9a"))
        assertNull(widgetReport("HTML widget"))
        assertNull(widgetReport(null))
    }

    @Test
    fun dragsGoToTheTranscriptOnlyAtThePagesEnd() {
        val middle = WidgetReport(atTop = false, atBottom = false)
        val top = WidgetReport(atTop = true, atBottom = false)
        val fixed = WidgetReport()
        // A finger moving up scrolls the page down: the widget keeps it while there's page below.
        assertTrue(widgetKeepsDrag(top, 10f, 10f, 0f, -8f))
        assertFalse(widgetKeepsDrag(top, 10f, 10f, 0f, 8f))
        assertTrue(widgetKeepsDrag(middle, 10f, 10f, 1f, 8f))
        assertFalse(widgetKeepsDrag(fixed, 10f, 10f, 1f, -8f))
        // Sideways, a slider: the transcript scrolls only up and down.
        assertTrue(widgetKeepsDrag(fixed, 10f, 10f, 8f, -3f))
        // On an inner scroller or a canvas, the widget keeps every drag.
        val canvas = fixed.copy(keeps = listOf(WidgetArea(0f, 100f, 200f, 50f)))
        assertTrue(widgetKeepsDrag(canvas, 20f, 120f, 0f, 8f))
        assertFalse(widgetKeepsDrag(canvas, 20f, 160f, 0f, 8f))
        // Held from the touch itself, before any movement.
        assertTrue(widgetKeepsTouch(canvas, 20f, 120f))
        assertFalse(widgetKeepsTouch(canvas, 20f, 160f))
    }

    @Test
    fun loaderPreservesTheFileAndGatewayFailure() = runTest {
        val file = GatewayFile("/tmp/chart.html")
        val expected = FileLoad.Ready(FileText("<p>profile B</p>", 16, false, false))
        val files = WidgetFiles("gateway/profile B", { requested ->
            assertEquals(file, requested)
            expected
        }, { FileDownload.Failed("not used") })
        assertEquals(expected, loadWidget(files, file))
        val failed = files.copy(load = { FileLoad.Failed("Profile unavailable") })
        assertEquals(FileLoad.Failed("Profile unavailable"), loadWidget(failed, file))
    }

    @Test
    fun cancelledLoadsAndDownloadsStayCancelled() = runTest {
        val files = WidgetFiles("chat", { throw kotlinx.coroutines.CancellationException("left chat") },
            { throw kotlinx.coroutines.CancellationException("left chat") })
        kotlin.test.assertFailsWith<kotlinx.coroutines.CancellationException> { loadWidget(files, GatewayFile("/tmp/a.html")) }
        kotlin.test.assertFailsWith<kotlinx.coroutines.CancellationException> { downloadWidget(files, GatewayFile("/tmp/a.html")) }
        assertTrue(loadWidget(files.copy(load = { error("offline") }), GatewayFile("/tmp/a.html")) is FileLoad.Failed)
    }

    @Test
    fun downloadFailuresRemainRecoverable() = runTest {
        val files = WidgetFiles("chat", { FileLoad.Loading }, { throw IllegalStateException("offline") })
        assertTrue(downloadWidget(files, GatewayFile("/tmp/chart.html")) is FileDownload.Failed)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun loaderTimesOutAndRejectsTruncatedText() = runTest {
        val file = GatewayFile("/tmp/chart.html")
        val files = WidgetFiles("chat", { awaitCancellation() }, { FileDownload.Failed("not used") })
        assertTrue(loadWidget(files, file) is FileLoad.Failed)
        assertEquals(20_000, testScheduler.currentTime)
        assertTrue(loadWidget(files.copy(load = { FileLoad.Ready(FileText("partial", 900_000, true, false)) }), file) is FileLoad.Failed)
    }

    @Test
    fun artifactKindsMatchHtmlSvgAndMermaid() {
        assertEquals(ArtifactKind.Html, artifactKind(GatewayFile("/tmp/report.html")))
        assertEquals(ArtifactKind.Html, artifactKind(GatewayFile("~/card.HTM")))
        assertEquals(ArtifactKind.Svg, artifactKind(GatewayFile("/tmp/logo.svg")))
        assertEquals(ArtifactKind.Mermaid, artifactKind(GatewayFile("/tmp/flow.mmd")))
        assertEquals(ArtifactKind.Mermaid, artifactKind(GatewayFile("/tmp/flow.mermaid")))
        assertNull(artifactKind(GatewayFile("/tmp/app.kt")))
        assertNull(artifactKind(GatewayFile("/tmp/report.pdf")))
    }

    @Test
    fun svgAndMermaidDocumentsKeepSandboxAndSafeEscaping() {
        val svgHtml = svgWidgetHtml("<svg viewBox=\"0 0 10 10\"><rect width=\"10\" height=\"10\"/></svg>")
        assertTrue(svgHtml.contains("class=\"svg-sheet\""))
        assertTrue(svgHtml.contains("<svg viewBox=\"0 0 10 10\">"))

        val diagram = "graph TD\n  A[\"</script><img onerror=alert(1)>\"] --> B"
        val doc = mermaidDocument(diagram, theme.copy(dark = true), "window.mermaid={};")
        assertTrue(doc.contains("connect-src 'none'"))
        assertTrue(doc.contains("securityLevel:'strict'"))
        assertTrue(doc.contains("theme:'dark'"))
        assertTrue(doc.contains("useMaxWidth:false"))
        assertTrue(doc.contains("isInline=false"))
        assertFalse(doc.contains("\"</script>"))
        assertTrue(doc.contains("<\\/script>"))

        val inlineDoc = mermaidDocument(diagram, theme, "window.mermaid={};", inline = true)
        assertTrue(inlineDoc.contains("isInline=true"))
    }

    @Test
    fun mermaidReportedHeightCoexistsWithWidgetScrollReport() {
        val title = "${WIDGET_REPORT}tb||m1|h=284"
        assertEquals(WidgetReport(atTop = true, atBottom = true), widgetReport(title))
        assertEquals(284, mermaidReportedHeight(title))
        assertEquals(WidgetReport(atTop = false, atBottom = true), widgetReport("${WIDGET_REPORT}b||m2|h=420"))
        assertEquals(420, mermaidReportedHeight("${WIDGET_REPORT}b||m2|h=420"))
        assertNull(mermaidReportedHeight("${WIDGET_REPORT}tb||m3"))
        assertNull(mermaidReportedHeight("${WIDGET_REPORT}tb||m4|h=0"))
        assertNull(mermaidReportedHeight("${WIDGET_REPORT}tb||m5|h=99999"))
        assertNull(mermaidReportedHeight("plain title"))
    }
}
