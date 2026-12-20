package dev.hermeskotlin.ui.knowledge

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.BookOpen
import com.composables.icons.lucide.CircleAlert
import com.composables.icons.lucide.Link
import com.composables.icons.lucide.List
import com.composables.icons.lucide.Network
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.NotebookPen
import com.composables.icons.lucide.Pencil
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.RefreshCw
import com.composables.icons.lucide.Search
import com.composables.icons.lucide.Trash2
import com.composables.icons.lucide.X
import com.composeunstyled.Text
import com.composeunstyled.UnstyledIcon
import com.composeunstyled.theme.Theme
import dev.hermeskotlin.core.gateway.SavedGateway
import dev.hermeskotlin.core.knowledge.KnowledgeApi
import dev.hermeskotlin.core.knowledge.KnowledgeAvailability
import dev.hermeskotlin.core.knowledge.NoteSort
import dev.hermeskotlin.core.knowledge.NoteSummary
import dev.hermeskotlin.core.knowledge.NoteType
import dev.hermeskotlin.core.knowledge.Tag
import dev.hermeskotlin.designsystem.accentSoft
import dev.hermeskotlin.designsystem.accentText
import dev.hermeskotlin.designsystem.body
import dev.hermeskotlin.designsystem.bodySmall
import dev.hermeskotlin.designsystem.caption
import dev.hermeskotlin.designsystem.colors
import dev.hermeskotlin.designsystem.components.Button
import dev.hermeskotlin.designsystem.components.ButtonSize
import dev.hermeskotlin.designsystem.components.ButtonVariant
import dev.hermeskotlin.designsystem.components.Chip
import dev.hermeskotlin.designsystem.components.Dialog
import dev.hermeskotlin.designsystem.components.IconButton
import dev.hermeskotlin.designsystem.components.LocalMarkdownPictures
import dev.hermeskotlin.designsystem.components.LocalWikiLinks
import dev.hermeskotlin.designsystem.components.MarkdownPicture
import dev.hermeskotlin.designsystem.components.MarkdownText
import dev.hermeskotlin.designsystem.components.SectionLabel
import dev.hermeskotlin.designsystem.components.SegmentedControl
import dev.hermeskotlin.designsystem.components.Spinner
import dev.hermeskotlin.designsystem.components.TextField
import dev.hermeskotlin.designsystem.components.WikiLinkHandler
import dev.hermeskotlin.designsystem.components.verticalScrollWithBar
import dev.hermeskotlin.designsystem.heading
import dev.hermeskotlin.designsystem.radii
import dev.hermeskotlin.designsystem.radiusMedium
import dev.hermeskotlin.designsystem.stroke
import dev.hermeskotlin.designsystem.surface2
import dev.hermeskotlin.designsystem.text
import dev.hermeskotlin.designsystem.textSecondary
import dev.hermeskotlin.designsystem.textTertiary
import dev.hermeskotlin.designsystem.title
import dev.hermeskotlin.designsystem.typography
import dev.hermeskotlin.ui.PlatformBackHandler
import dev.hermeskotlin.core.media.MediaApi
import dev.hermeskotlin.ui.components.EmptyState
import dev.hermeskotlin.ui.tasks.ProvideChannelMedia
import dev.hermeskotlin.ui.components.ListSkeleton
import dev.hermeskotlin.ui.resources.*
import dev.hermeskotlin.ui.sessions.MessageBanner
import dev.hermeskotlin.ui.sessions.SubpageHeader
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

private val SPLIT_WIDTH = 720.dp
private val LIST_PANE_WIDTH = 360.dp
private val GRAPH_NOTE_WIDTH = 440.dp

/** What the page can do, as the screen calls it; a view model fills it in, a preview leaves it empty. */
internal class KnowledgeActions(
    val setQuery: (String) -> Unit = {},
    val filterTag: (String?) -> Unit = {},
    val filterType: (String?) -> Unit = {},
    val setSort: (NoteSort) -> Unit = {},
    val clearFilters: () -> Unit = {},
    val reload: () -> Unit = {},
    val loadMore: () -> Unit = {},
    val openNote: (slug: String, summary: NoteSummary?) -> Unit = { _, _ -> },
    val retryNote: () -> Unit = {},
    val back: () -> Unit = {},
    val startCreate: (title: String, slug: String?) -> Unit = { _, _ -> },
    val startEdit: () -> Unit = {},
    val setTitle: (String) -> Unit = {},
    val setBody: (String) -> Unit = {},
    val setType: (String) -> Unit = {},
    val addTag: (String) -> Unit = {},
    val removeTag: (String) -> Unit = {},
    val save: () -> Unit = {},
    val cancelEdit: () -> Unit = {},
    val discard: () -> Unit = {},
    val keepEditing: () -> Unit = {},
    val askDelete: () -> Unit = {},
    val dismissDelete: () -> Unit = {},
    val confirmDelete: () -> Unit = {},
    val dismissError: () -> Unit = {},
    val showGraph: (Boolean) -> Unit = {},
    val graphTag: (String?) -> Unit = {},
    val loadLocalGraph: (slug: String) -> Unit = {},
    val localDepth: (Int) -> Unit = {},
)

/**
 * The Knowledge page: the user's notes as a notes app, a list beside the note on a wide window and one at a time on
 * a phone. [openSlug] opens a note another screen asked for (a link, a citation).
 */
@Composable
internal fun KnowledgePage(
    gateway: SavedGateway,
    visible: Boolean,
    onBack: () -> Unit,
    onSessionExpired: () -> Unit,
    openSlug: String? = null,
    onOpenedSlug: () -> Unit = {},
    viewModel: KnowledgeViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val api = koinInject<KnowledgeApi>()
    val mediaApi = koinInject<MediaApi>()
    val scope = rememberCoroutineScope()
    LaunchedEffect(gateway) { viewModel.bind(gateway) }
    LaunchedEffect(state.sessionExpired) {
        if (state.sessionExpired) {
            viewModel.consumeSessionExpired()
            onSessionExpired()
        }
    }
    LaunchedEffect(openSlug, gateway) {
        if (openSlug != null) {
            viewModel.bind(gateway)
            viewModel.openNote(openSlug)
            onOpenedSlug()
        }
    }
    LaunchedEffect(state.error) {
        if (state.error != null) {
            delay(6_000)
            viewModel.dismissError()
        }
    }
    PlatformBackHandler(enabled = visible && state.canGoBack) { viewModel.back() }
    val pictures = remember(gateway, api) { KnowledgePictures(api, gateway.gatewayUrl, scope) }
    val actions = remember(viewModel) {
        KnowledgeActions(
            setQuery = viewModel::setQuery,
            filterTag = viewModel::setTag,
            filterType = viewModel::setType,
            setSort = viewModel::setSort,
            clearFilters = viewModel::clearFilters,
            reload = viewModel::reload,
            loadMore = viewModel::loadMore,
            openNote = viewModel::openNote,
            retryNote = viewModel::retryNote,
            back = { viewModel.back() },
            startCreate = viewModel::startCreate,
            startEdit = viewModel::startEdit,
            setTitle = viewModel::setDraftTitle,
            setBody = viewModel::setDraftBody,
            setType = viewModel::setDraftType,
            addTag = viewModel::addDraftTag,
            removeTag = viewModel::removeDraftTag,
            save = viewModel::save,
            cancelEdit = viewModel::cancelEdit,
            discard = viewModel::discardDraft,
            keepEditing = viewModel::keepEditing,
            askDelete = viewModel::askDelete,
            dismissDelete = viewModel::dismissDelete,
            confirmDelete = viewModel::confirmDelete,
            dismissError = viewModel::dismissError,
            showGraph = viewModel::showGraph,
            graphTag = viewModel::setGraphTag,
            loadLocalGraph = { viewModel.loadLocalGraph(it) },
            localDepth = viewModel::setLocalDepth,
        )
    }
    // Hosts what a note's code fences can open: a mermaid diagram or an html / svg block in a preview.
    // Keyed by gateway: what was typed in the search box or left open belongs to the one it was typed on.
    key(gateway.url) {
        ProvideChannelMedia(gateway = gateway.gatewayUrl, activeChannel = null, mediaApi = mediaApi) {
            KnowledgePageContent(state, actions, onBack, pictures)
        }
    }
}

@Composable
internal fun KnowledgePageContent(
    state: KnowledgeUiState,
    actions: KnowledgeActions,
    onBack: () -> Unit,
    pictures: KnowledgePictures? = null,
) {
    val openNote by rememberUpdatedState(actions.openNote)
    val wiki = remember(state.titles) { WikiLinkHandler(state.titles) { slug -> openNote(slug, null) } }
    val loadPicture: @Composable (String) -> MarkdownPicture? = remember(pictures) {
        { link ->
            val id = assetIdOf(link)
            if (id == null || pictures == null) {
                null
            } else {
                LaunchedEffect(id) { pictures.load(id) }
                pictures[id]
            }
        }
    }
    CompositionLocalProvider(LocalWikiLinks provides wiki, LocalMarkdownPictures provides loadPicture) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val split = maxWidth >= SPLIT_WIDTH
            Column(Modifier.fillMaxSize()) {
                when {
                    state.availability == KnowledgeAvailability.Missing -> {
                        SubpageHeader(stringResource(Res.string.knowledge_title), onBack = onBack)
                        EmptyState(Lucide.BookOpen, stringResource(Res.string.knowledge_missing_title), stringResource(Res.string.knowledge_missing_body))
                    }
                    split -> {
                        PageHeader(state, actions, onBack)
                        if (state.showGraph) {
                            // The graph takes the room; a note opened from it reads beside it.
                            Row(Modifier.fillMaxSize()) {
                                Column(Modifier.weight(1f).fillMaxHeight()) { GraphPane(state, actions) }
                                if (state.open != null || state.draft != null) {
                                    Box(Modifier.width(1.dp).fillMaxHeight().background(Theme[colors][stroke]))
                                    Column(Modifier.width(GRAPH_NOTE_WIDTH).fillMaxHeight()) { DetailPane(state, actions, split = true) }
                                }
                            }
                        } else {
                            Row(Modifier.fillMaxSize()) {
                                Column(Modifier.width(LIST_PANE_WIDTH).fillMaxHeight()) { ListPane(state, actions, selected = state.open?.slug) }
                                Box(Modifier.width(1.dp).fillMaxHeight().background(Theme[colors][stroke]))
                                Column(Modifier.weight(1f).fillMaxHeight()) { DetailPane(state, actions, split = true) }
                            }
                        }
                    }
                    state.draft != null || state.open != null -> DetailPane(state, actions, split = false)
                    else -> {
                        PageHeader(state, actions, onBack)
                        if (state.showGraph) GraphPane(state, actions) else ListPane(state, actions, selected = null)
                    }
                }
            }
            if (state.error != null) {
                val lead = stringResource(
                    when (state.error.kind) {
                        KnowledgeErrorKind.Save -> Res.string.knowledge_error_save
                        KnowledgeErrorKind.Delete -> Res.string.knowledge_error_delete
                        KnowledgeErrorKind.MoreNotes -> Res.string.knowledge_error_more
                    },
                )
                val text = state.error.why?.let { stringResource(Res.string.knowledge_error_reason, lead, it) } ?: lead
                MessageBanner(text, onDismiss = actions.dismissError, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp))
            }
        }
    }
    DeleteDialog(state, actions)
    DiscardDialog(state, actions)
}

@Composable
private fun PageHeader(state: KnowledgeUiState, actions: KnowledgeActions, onBack: () -> Unit) {
    val count = state.total
    SubpageHeader(
        stringResource(Res.string.knowledge_title),
        onBack = onBack,
        subtitle = if (state.notes.isEmpty() && !state.searching && !state.filtered) null else pluralStringResource(Res.plurals.knowledge_notes_count, count, count),
    ) {
        IconButton(
            if (state.showGraph) Lucide.List else Lucide.Network,
            contentDescription = stringResource(if (state.showGraph) Res.string.knowledge_view_list else Res.string.knowledge_view_graph),
            onClick = { actions.showGraph(!state.showGraph) },
        )
        IconButton(Lucide.RefreshCw, contentDescription = stringResource(Res.string.knowledge_refresh), onClick = actions.reload)
        IconButton(Lucide.Plus, contentDescription = stringResource(Res.string.knowledge_new), onClick = { actions.startCreate("", null) })
    }
}

// --- the list

@Composable
private fun ListPane(state: KnowledgeUiState, actions: KnowledgeActions, selected: String?) {
    val query = rememberTextFieldState(state.query)
    LaunchedEffect(query) { snapshotFlow { query.text.toString() }.collect { actions.setQuery(it) } }
    Column(Modifier.fillMaxSize()) {
        TextField(
            query,
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            placeholder = stringResource(Res.string.knowledge_search_hint),
            leadingIcon = Lucide.Search,
            clearable = true,
        )
        FilterRows(state, actions)
        Box(Modifier.fillMaxSize()) {
            when {
                state.listError != null && state.notes.isEmpty() -> EmptyState(
                    Lucide.CircleAlert,
                    stringResource(Res.string.knowledge_list_failed),
                    state.listError,
                    error = true,
                    action = { Button(stringResource(Res.string.app_try_again), onClick = actions.reload, variant = ButtonVariant.Secondary, size = ButtonSize.Small) },
                )
                state.loading && state.notes.isEmpty() -> ListSkeleton()
                state.notes.isEmpty() && (state.searching || state.filtered) -> EmptyState(
                    Lucide.Search,
                    stringResource(Res.string.knowledge_no_results_title),
                    if (state.searching) stringResource(Res.string.knowledge_no_results_search, state.query.trim()) else stringResource(Res.string.knowledge_no_results_filters),
                    action = if (state.filtered) {
                        { Button(stringResource(Res.string.knowledge_clear_filters), onClick = actions.clearFilters, variant = ButtonVariant.Secondary, size = ButtonSize.Small) }
                    } else null,
                )
                state.notes.isEmpty() -> EmptyState(
                    Lucide.BookOpen,
                    stringResource(Res.string.knowledge_empty_title),
                    stringResource(Res.string.knowledge_empty_body),
                    action = { Button(stringResource(Res.string.knowledge_new), onClick = { actions.startCreate("", null) }, size = ButtonSize.Small, leadingIcon = Lucide.Plus) },
                )
                else -> NoteList(state, actions, selected)
            }
        }
    }
}

@Composable
private fun FilterRows(state: KnowledgeUiState, actions: KnowledgeActions) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Chip(stringResource(Res.string.knowledge_filter_all_types), selected = state.type == null, onClick = { actions.filterType(null) })
            for (type in NoteType.entries) {
                Chip(typeLabel(type.key), selected = state.type == type.key, onClick = { actions.filterType(if (state.type == type.key) null else type.key) })
            }
        }
        val tags = remember(state.tags, state.tag) { shownTags(state.tags, state.tag) }
        if (tags.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Chip(stringResource(Res.string.knowledge_filter_all_tags), selected = state.tag == null, onClick = { actions.filterTag(null) })
                for (tag in tags) {
                    Chip("#${tag.name}", selected = state.tag == tag.name, onClick = { actions.filterTag(if (state.tag == tag.name) null else tag.name) }, count = tag.count.takeIf { it > 0 })
                }
            }
        }
        val recent = stringResource(Res.string.knowledge_sort_updated)
        val alphabetical = stringResource(Res.string.knowledge_sort_title)
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.End) {
            SegmentedControl(
                options = NoteSort.entries,
                selected = state.sort,
                onSelect = actions.setSort,
                optionLabel = { if (it == NoteSort.Updated) recent else alphabetical },
                // A search is ordered by how well a note matches; the choice applies once it's cleared.
                enabled = !state.searching,
            )
        }
    }
}

/** The tags worth a chip: the most used ones, and the chosen one wherever it ranks. */
internal fun shownTags(tags: List<Tag>, chosen: String?, max: Int = 12): List<Tag> {
    val top = tags.take(max)
    val extra = chosen?.takeIf { name -> top.none { it.name == name } }?.let { name -> tags.firstOrNull { it.name == name } ?: Tag(name) }
    return if (extra == null) top else listOf(extra) + top
}

@Composable
private fun NoteList(state: KnowledgeUiState, actions: KnowledgeActions, selected: String?) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
        items(state.notes, key = { it.slug }) { note ->
            NoteRow(note, selected = note.slug == selected, searching = state.searching) { actions.openNote(note.slug, note) }
        }
        if (state.hasMore || state.loadingMore) item("more") {
            Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                if (state.loadingMore) Spinner() else Button(stringResource(Res.string.knowledge_show_more), onClick = actions.loadMore, variant = ButtonVariant.Ghost, size = ButtonSize.Small)
            }
        }
    }
}

@Composable
private fun NoteRow(note: NoteSummary, selected: Boolean, searching: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Theme[radii][radiusMedium])
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp)
            .clip(shape)
            .background(if (selected) Theme[colors][accentSoft] else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(note.title.ifBlank { note.slug }, style = Theme[typography][body].copy(fontWeight = FontWeight.SemiBold), color = Theme[colors][text], maxLines = 2, overflow = TextOverflow.Ellipsis)
        val line = (if (searching) note.snippet?.takeIf { it.isNotBlank() } else null) ?: note.summary
        if (line.isNotBlank()) {
            Text(line.trim(), style = Theme[typography][bodySmall], color = Theme[colors][textSecondary], maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(typeLabel(note.type), style = Theme[typography][caption], color = Theme[colors][accentText], maxLines = 1)
            if (note.tags.isNotEmpty()) {
                Text(note.tags.take(3).joinToString(" ") { "#$it" }, style = Theme[typography][caption], color = Theme[colors][textTertiary], maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            }
        }
    }
}

@Composable
internal fun typeLabel(type: String): String = stringResource(
    when (NoteType.of(type)) {
        NoteType.SourceSummary -> Res.string.knowledge_type_source_summary
        NoteType.Concept -> Res.string.knowledge_type_concept
        NoteType.Entity -> Res.string.knowledge_type_entity
        NoteType.Comparison -> Res.string.knowledge_type_comparison
        NoteType.Analysis -> Res.string.knowledge_type_analysis
        NoteType.Experience -> Res.string.knowledge_type_experience
        NoteType.Note -> Res.string.knowledge_type_note
    },
)

// --- the note and the editor

@Composable
private fun DetailPane(state: KnowledgeUiState, actions: KnowledgeActions, split: Boolean) {
    val draft = state.draft
    val open = state.open
    when {
        draft != null -> NoteEditor(state, draft, actions, split)
        open != null -> NoteView(state, open, actions, split)
        else -> EmptyState(Lucide.NotebookPen, stringResource(Res.string.knowledge_title), stringResource(Res.string.knowledge_search_hint))
    }
}

@Composable
internal fun DeleteDialog(state: KnowledgeUiState, actions: KnowledgeActions) {
    Dialog(
        visible = state.confirmDelete,
        onDismissRequest = actions.dismissDelete,
        title = stringResource(Res.string.knowledge_delete_title),
        message = stringResource(Res.string.knowledge_delete_message, state.open?.title.orEmpty()),
        actions = {
            Button(stringResource(Res.string.common_cancel), onClick = actions.dismissDelete, variant = ButtonVariant.Ghost, size = ButtonSize.Small)
            Button(stringResource(Res.string.knowledge_delete_confirm), onClick = actions.confirmDelete, variant = ButtonVariant.Danger, size = ButtonSize.Small, loading = state.deleting)
        },
    )
}

@Composable
internal fun DiscardDialog(state: KnowledgeUiState, actions: KnowledgeActions) {
    Dialog(
        visible = state.confirmDiscard,
        onDismissRequest = actions.keepEditing,
        title = stringResource(Res.string.knowledge_discard_title),
        message = stringResource(Res.string.knowledge_discard_message),
        actions = {
            Button(stringResource(Res.string.knowledge_keep_editing), onClick = actions.keepEditing, variant = ButtonVariant.Ghost, size = ButtonSize.Small)
            Button(stringResource(Res.string.knowledge_discard_confirm), onClick = actions.discard, variant = ButtonVariant.Danger, size = ButtonSize.Small)
        },
    )
}
