package dev.hermeskotlin.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ArrowLeft
import com.composables.icons.lucide.BookOpen
import com.composables.icons.lucide.CircleAlert
import com.composables.icons.lucide.ExternalLink
import com.composables.icons.lucide.Link
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.NotebookPen
import com.composables.icons.lucide.X
import com.composeunstyled.Text
import com.composeunstyled.UnstyledIcon
import com.composeunstyled.theme.Theme
import dev.hermeskotlin.core.gateway.SavedGateway
import dev.hermeskotlin.core.knowledge.KnowledgeApi
import dev.hermeskotlin.core.knowledge.NoteDetail
import dev.hermeskotlin.core.knowledge.NoteSource
import dev.hermeskotlin.core.knowledge.NoteSummary
import dev.hermeskotlin.core.network.ApiResult
import dev.hermeskotlin.core.network.errorMessage
import dev.hermeskotlin.designsystem.accentText
import dev.hermeskotlin.designsystem.background
import dev.hermeskotlin.designsystem.body
import dev.hermeskotlin.designsystem.bodySmall
import dev.hermeskotlin.designsystem.caption
import dev.hermeskotlin.designsystem.colors
import dev.hermeskotlin.designsystem.components.Button
import dev.hermeskotlin.designsystem.components.ButtonSize
import dev.hermeskotlin.designsystem.components.ButtonVariant
import dev.hermeskotlin.designsystem.components.IconButton
import dev.hermeskotlin.designsystem.components.LocalMarkdownPictures
import dev.hermeskotlin.designsystem.components.LocalWikiLinks
import dev.hermeskotlin.designsystem.components.MarkdownPicture
import dev.hermeskotlin.designsystem.components.MarkdownText
import dev.hermeskotlin.designsystem.components.SectionLabel
import dev.hermeskotlin.designsystem.components.Spinner
import dev.hermeskotlin.designsystem.components.WikiLinkHandler
import dev.hermeskotlin.designsystem.components.handCursor
import dev.hermeskotlin.designsystem.components.verticalScrollWithBar
import dev.hermeskotlin.designsystem.surface2
import dev.hermeskotlin.designsystem.text as textColor
import dev.hermeskotlin.designsystem.textSecondary
import dev.hermeskotlin.designsystem.textTertiary
import dev.hermeskotlin.designsystem.title
import dev.hermeskotlin.designsystem.typography
import dev.hermeskotlin.ui.PlatformBackHandler
import dev.hermeskotlin.ui.clearOfWindowControls
import dev.hermeskotlin.ui.components.EmptyState
import dev.hermeskotlin.ui.knowledge.KnowledgePictures
import dev.hermeskotlin.ui.knowledge.ProvideInlineMermaid
import dev.hermeskotlin.ui.knowledge.assetIdOf
import dev.hermeskotlin.ui.knowledge.typeLabel
import dev.hermeskotlin.ui.resources.Res
import dev.hermeskotlin.ui.resources.app_try_again
import dev.hermeskotlin.ui.resources.chat_close
import dev.hermeskotlin.ui.resources.chat_knowledge_group
import dev.hermeskotlin.ui.resources.chat_knowledge_open_page
import dev.hermeskotlin.ui.resources.common_back
import dev.hermeskotlin.ui.resources.knowledge_backlinks
import dev.hermeskotlin.ui.resources.knowledge_empty_body_note
import dev.hermeskotlin.ui.resources.knowledge_note_failed
import dev.hermeskotlin.ui.resources.knowledge_note_loading
import dev.hermeskotlin.ui.resources.knowledge_note_missing_body
import dev.hermeskotlin.ui.resources.knowledge_note_missing_title
import dev.hermeskotlin.ui.resources.knowledge_related
import dev.hermeskotlin.ui.resources.knowledge_source
import dev.hermeskotlin.ui.resources.knowledge_updated
import org.jetbrains.compose.resources.stringResource

/**
 * Right-sidebar quick-read preview for a Knowledge note tapped from chat citations, `knowledge_*` tool groups,
 * or inline `[[wikilinks]]`. Supports an internal navigation stack across linked/related notes and a one-tap
 * jump to the full Knowledge page.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChatKnowledgeNoteRail(
    slug: String,
    gateway: SavedGateway,
    api: KnowledgeApi,
    onOpenInKnowledge: (String) -> Unit,
    onClose: () -> Unit,
    onTitleResolved: (slug: String, title: String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    var stack by remember(slug, gateway.url) { mutableStateOf(listOf(slug)) }
    val currentSlug = stack.last()
    var reloadTick by remember { mutableIntStateOf(0) }
    var detail by remember(gateway.url, currentSlug) { mutableStateOf<NoteDetail?>(null) }
    var loading by remember(gateway.url, currentSlug) { mutableStateOf(true) }
    var missing by remember(gateway.url, currentSlug) { mutableStateOf(false) }
    var error by remember(gateway.url, currentSlug) { mutableStateOf<String?>(null) }

    PlatformBackHandler(enabled = stack.size > 1) {
        if (stack.size > 1) stack = stack.dropLast(1)
    }

    LaunchedEffect(gateway.url, currentSlug, reloadTick) {
        loading = true
        missing = false
        error = null
        when (val result = api.getNote(gateway.gatewayUrl, currentSlug)) {
            is ApiResult.Success -> {
                detail = result.value
                loading = false
                val resolvedTitle = result.value.note.title.trim()
                if (resolvedTitle.isNotEmpty()) onTitleResolved(currentSlug, resolvedTitle)
            }
            is ApiResult.Failed -> {
                detail = null
                loading = false
                if (result.status == 404) {
                    missing = true
                } else {
                    error = result.errorMessage ?: ""
                }
            }
            else -> {
                detail = null
                loading = false
                error = result.errorMessage ?: ""
            }
        }
    }

    val navigateTo: (String) -> Unit = { next ->
        val trimmed = next.trim()
        if (trimmed.isNotEmpty() && trimmed != currentSlug) {
            stack = stack + trimmed
        }
    }
    val loadPicture = rememberKnowledgePictures(gateway, api)
    val railTitles = remember(detail) {
        buildMap {
            detail?.let { d ->
                put(d.note.slug, d.note.title)
                for (summary in d.backlinks + d.related) {
                    if (summary.title.isNotBlank()) put(summary.slug, summary.title)
                }
            }
        }
    }
    val wiki = remember(railTitles, currentSlug) {
        WikiLinkHandler(railTitles, onOpen = navigateTo)
    }

    Column(
        modifier
            .testTag("chat_knowledge_rail")
            .fillMaxSize()
            .background(Theme[colors][background])
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clearOfWindowControls()
                .padding(start = if (stack.size > 1) 4.dp else 14.dp, end = 8.dp, top = 6.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (stack.size > 1) {
                IconButton(
                    Lucide.ArrowLeft,
                    contentDescription = stringResource(Res.string.common_back),
                    onClick = { if (stack.size > 1) stack = stack.dropLast(1) },
                    tint = Theme[colors][textSecondary],
                )
            } else {
                UnstyledIcon(
                    Lucide.BookOpen,
                    contentDescription = null,
                    tint = Theme[colors][textSecondary],
                    modifier = Modifier.size(17.dp),
                )
            }
            Text(
                stringResource(Res.string.chat_knowledge_group),
                style = Theme[typography][title].copy(fontWeight = FontWeight.SemiBold),
                color = Theme[colors][textColor],
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            Button(
                text = stringResource(Res.string.chat_knowledge_open_page),
                onClick = { onOpenInKnowledge(currentSlug) },
                variant = ButtonVariant.Secondary,
                size = ButtonSize.Small,
                leadingIcon = Lucide.ExternalLink,
            )
            IconButton(
                Lucide.X,
                contentDescription = stringResource(Res.string.chat_close),
                onClick = onClose,
                tint = Theme[colors][textSecondary],
            )
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            ProvideInlineMermaid {
                CompositionLocalProvider(
                    LocalWikiLinks provides wiki,
                    LocalMarkdownPictures provides loadPicture,
                ) {
                    val loaded = detail
                    when {
                        loading && loaded == null -> Box(
                            Modifier.fillMaxSize().padding(24.dp),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(currentSlug, style = Theme[typography][title], color = Theme[colors][textColor])
                                Spinner()
                                Text(
                                    stringResource(Res.string.knowledge_note_loading),
                                    style = Theme[typography][bodySmall],
                                    color = Theme[colors][textTertiary],
                                )
                            }
                        }
                        missing -> EmptyState(
                            Lucide.NotebookPen,
                            stringResource(Res.string.knowledge_note_missing_title, currentSlug),
                            stringResource(Res.string.knowledge_note_missing_body),
                        )
                        loaded == null && error != null -> EmptyState(
                            Lucide.CircleAlert,
                            stringResource(Res.string.knowledge_note_failed),
                            error.orEmpty().ifBlank { stringResource(Res.string.knowledge_note_failed) },
                            error = true,
                            action = {
                                Button(
                                    stringResource(Res.string.app_try_again),
                                    onClick = { reloadTick++ },
                                    variant = ButtonVariant.Secondary,
                                    size = ButtonSize.Small,
                                )
                            },
                        )
                        loaded != null -> {
                            val note = loaded.note
                            val noteSources = remember(note) {
                                (listOfNotNull(note.source) + note.sources)
                                    .filter { it.title.isNotBlank() || !it.url.isNullOrBlank() }
                                    .distinctBy { it.id.ifBlank { "${it.title}|${it.url.orEmpty()}" } }
                            }
                            Column(
                                Modifier
                                    .fillMaxSize()
                                    .verticalScrollWithBar()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    note.title.ifBlank { note.slug },
                                    style = Theme[typography][title],
                                    color = Theme[colors][textColor],
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        typeLabel(note.type),
                                        style = Theme[typography][caption].copy(fontWeight = FontWeight.SemiBold),
                                        color = Theme[colors][accentText],
                                    )
                                    if (note.updatedAt.length >= 10) {
                                        Text(
                                            stringResource(Res.string.knowledge_updated, note.updatedAt.take(10)),
                                            style = Theme[typography][caption],
                                            color = Theme[colors][textTertiary],
                                        )
                                    }
                                }
                                if (note.tags.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        for (tag in note.tags) RailTagPill("#$tag")
                                    }
                                }
                                for (src in noteSources) {
                                    RailSourceRow(src)
                                }
                                if (note.body.isBlank()) {
                                    Text(
                                        stringResource(Res.string.knowledge_empty_body_note),
                                        style = Theme[typography][body],
                                        color = Theme[colors][textTertiary],
                                    )
                                } else {
                                    MarkdownText(note.body)
                                }
                                if (loaded.backlinks.isNotEmpty()) {
                                    RailNoteLinks(
                                        heading = stringResource(Res.string.knowledge_backlinks),
                                        notes = loaded.backlinks,
                                        onOpen = navigateTo,
                                    )
                                }
                                if (loaded.related.isNotEmpty()) {
                                    RailNoteLinks(
                                        heading = stringResource(Res.string.knowledge_related),
                                        notes = loaded.related,
                                        onOpen = navigateTo,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberKnowledgePictures(
    gateway: SavedGateway,
    api: KnowledgeApi,
): @Composable (String) -> MarkdownPicture? {
    val scope = rememberCoroutineScope()
    val pictures = remember(gateway.url, api) { KnowledgePictures(api, gateway.gatewayUrl, scope) }
    return remember(pictures) {
        { link ->
            val id = assetIdOf(link)
            if (id == null) {
                null
            } else {
                LaunchedEffect(id) { pictures.load(id) }
                pictures[id]
            }
        }
    }
}

@Composable
private fun RailTagPill(text: String) {
    Text(
        text,
        style = Theme[typography][caption],
        color = Theme[colors][textSecondary],
        modifier = Modifier
            .clip(CircleShape)
            .background(Theme[colors][surface2])
            .padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

@Composable
private fun RailSourceRow(source: NoteSource) {
    val uris = LocalUriHandler.current
    val web = source.url?.takeIf { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }
    Row(
        Modifier.then(
            if (web != null) {
                Modifier.clip(CircleShape).handCursor().clickable(role = Role.Button) { runCatching { uris.openUri(web) } }
            } else {
                Modifier
            },
        ),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UnstyledIcon(
            Lucide.Link,
            contentDescription = stringResource(Res.string.knowledge_source),
            tint = Theme[colors][textTertiary],
            modifier = Modifier.size(14.dp),
        )
        Text(
            source.title.ifBlank { source.url.orEmpty() },
            style = Theme[typography][bodySmall],
            color = if (web != null) Theme[colors][accentText] else Theme[colors][textSecondary],
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RailNoteLinks(
    heading: String,
    notes: List<NoteSummary>,
    onOpen: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SectionLabel(heading)
        for (note in notes) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .handCursor()
                    .clickable(role = Role.Button) { onOpen(note.slug) }
                    .padding(horizontal = 4.dp, vertical = 6.dp),
            ) {
                Text(
                    note.title.ifBlank { note.slug },
                    style = Theme[typography][body],
                    color = Theme[colors][accentText],
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (note.summary.isNotBlank()) {
                    Text(
                        note.summary,
                        style = Theme[typography][caption],
                        color = Theme[colors][textTertiary],
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
