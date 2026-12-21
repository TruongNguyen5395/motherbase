package dev.hermeskotlin.ui.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import dev.hermeskotlin.ui.rememberDesktopWeb
import dev.hermeskotlin.ui.resources.*
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.io.encoding.Base64
import org.jetbrains.compose.resources.getString

@Composable
internal actual fun rememberTempFileFactory(): TempFileFactory = remember {
    DirectoryTempFileFactory(
        { File(System.getProperty("java.io.tmpdir"), "motherbase-viewer") },
        deleteOnJvmExit = true,
    )
}

/**
 * PDF parsing and drawing live in a bounded child of the bundled Java runtime. Without the runtime's launcher there's
 * no child to start, so the viewer says PDFs don't open here rather than blaming the document.
 */
@Composable
internal actual fun rememberPdfOpener(): suspend (ByteArray) -> PdfOpen = remember {
    { bytes ->
        if (pdfWorkerLauncher().canExecute()) openDesktopPdf(bytes)
        else PdfOpen.Failed(getString(Res.string.desktop_pdf_unsupported))
    }
}

@Composable
internal actual fun rememberPdfFileOpener(): suspend (TempFileHandle) -> PdfOpen = remember {
    { handle ->
        if (!pdfWorkerLauncher().canExecute()) {
            PdfOpen.Failed(getString(Res.string.desktop_pdf_unsupported))
        } else {
            val fileHandle = handle as? FileTempHandle
            if (fileHandle != null) {
                openDesktopPdf(fileHandle.file)
            } else {
                val out = ByteArrayOutputStream()
                handle.streamTo { out.write(it) }
                openDesktopPdf(out.toByteArray())
            }
        }
    }
}

/** A widget in the app's own browser, where the runtime has one; elsewhere it says it can't show. */
@Composable
internal actual fun WidgetWebView(html: String, theme: WidgetTheme, name: String, modifier: Modifier, onFailure: (String) -> Unit, prewrapped: Boolean, keepWheel: Boolean, onTitle: ((String?) -> Unit)?) {
    val web = rememberDesktopWeb()
    if (web == null) {
        val failure = rememberUpdatedState(onFailure)
        LaunchedEffect(Unit) { failure.value(getString(Res.string.desktop_widgets_unsupported)) }
        return
    }
    val document = remember(html, theme, prewrapped) { if (prewrapped) html else widgetDocument(html, theme, widgetFont) }
    val keepsWheel: (String?, Boolean) -> Boolean = if (keepWheel) { _, _ -> true } else ::widgetKeepsWheel
    web.Widget(document, name, modifier, keepsWheel = keepsWheel, onFailure = onFailure, onTitle = { onTitle?.invoke(it) })
}

/** A wheel turned over a widget scrolls it while it has page left that way; at its end, the chat scrolls on. */
private fun widgetKeepsWheel(title: String?, down: Boolean): Boolean {
    val report = widgetReport(title) ?: WidgetReport()
    return if (down) !report.atBottom else !report.atTop
}

/** Geist as base64, which every widget's document embeds; read once. */
private val widgetFont: String by lazy {
    val bytes = WidgetTheme::class.java.classLoader?.getResourceAsStream("geist_regular.ttf")?.use { it.readBytes() }
    bytes?.let { Base64.encode(it) }.orEmpty()
}
