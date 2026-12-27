package dev.hermeskotlin.ui.knowledge

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog as WindowDialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.BookOpen
import com.composables.icons.lucide.CircleAlert
import com.composables.icons.lucide.Link
import com.composables.icons.lucide.List
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Network
import com.composables.icons.lucide.NotebookPen
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.RefreshCw
import com.composables.icons.lucide.Search
import com.composables.icons.lucide.Sparkles
import com.composables.icons.lucide.X
import com.composeunstyled.Text
import com.composeunstyled.UnstyledIcon
import com.composeunstyled.theme.Theme
import dev.hermeskotlin.core.gateway.GatewayUrl
import dev.hermeskotlin.core.gateway.SavedGateway
import dev.hermeskotlin.core.knowledge.IngestJobSummary
import dev.hermeskotlin.core.knowledge.IngestLanguage
import dev.hermeskotlin.core.knowledge.KnowledgeApi
import dev.hermeskotlin.core.knowledge.KnowledgeAvailability
import dev.hermeskotlin.core.knowledge.KnowledgeTypeInfo
import dev.hermeskotlin.core.knowledge.NoteSort
import dev.hermeskotlin.core.knowledge.NoteSummary
import dev.hermeskotlin.core.knowledge.NoteType
import dev.hermeskotlin.core.knowledge.Tag
import dev.hermeskotlin.core.knowledge.UploadedKnowledgeAsset
import dev.hermeskotlin.core.media.FileText
import dev.hermeskotlin.core.media.GatewayFile
import dev.hermeskotlin.core.media.MediaApi
import dev.hermeskotlin.core.network.ApiResult
import dev.hermeskotlin.core.network.map
import dev.hermeskotlin.designsystem.accent
import dev.hermeskotlin.designsystem.accentSoft
import dev.hermeskotlin.designsystem.accentText
import dev.hermeskotlin.designsystem.background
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
import dev.hermeskotlin.designsystem.components.LocalFileLinks
import dev.hermeskotlin.designsystem.components.LocalMarkdownPictures
import dev.hermeskotlin.designsystem.components.LocalWikiLinks
import dev.hermeskotlin.designsystem.components.MarkdownPicture
import dev.hermeskotlin.designsystem.components.SegmentedControl
import dev.hermeskotlin.designsystem.components.Spinner
import dev.hermeskotlin.designsystem.components.TextField
import dev.hermeskotlin.designsystem.components.WikiLinkHandler
import dev.hermeskotlin.designsystem.components.handCursor
import dev.hermeskotlin.designsystem.danger
import dev.hermeskotlin.designsystem.inverse
import dev.hermeskotlin.designsystem.onAccent
import dev.hermeskotlin.designsystem.onInverse
import dev.hermeskotlin.designsystem.radii
import dev.hermeskotlin.designsystem.radiusMedium
import dev.hermeskotlin.designsystem.stroke
import dev.hermeskotlin.designsystem.text
import dev.hermeskotlin.designsystem.textSecondary
import dev.hermeskotlin.designsystem.textTertiary
import dev.hermeskotlin.designsystem.title
import dev.hermeskotlin.designsystem.typography
import dev.hermeskotlin.designsystem.well
import dev.hermeskotlin.ui.PlatformBackHandler
import dev.hermeskotlin.ui.chat.FileDownload
import dev.hermeskotlin.ui.chat.FileLoad
import dev.hermeskotlin.ui.chat.FileProblem
import dev.hermeskotlin.ui.chat.GatewayFileViewer
import dev.hermeskotlin.ui.chat.fileError
import dev.hermeskotlin.ui.components.EmptyState
import dev.hermeskotlin.ui.components.ListSkeleton
import dev.hermeskotlin.ui.fullScreenDialogProperties
import dev.hermeskotlin.ui.resources.*
import dev.hermeskotlin.ui.sessions.MessageBanner
import dev.hermeskotlin.ui.sessions.SubpageHeader
import dev.hermeskotlin.ui.tasks.ProvideChannelMedia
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
    val filterSource: (String?, String?) -> Unit = { _, _ -> },
    val clearSourceFilter: () -> Unit = {},
    val setSort: (NoteSort) -> Unit = {},
    val clearFilters: () -> Unit = {},
    val reload: () -> Unit = {},
    val loadMore: () -> Unit = {},
    val openNote: (slug: String, summary: NoteSummary?) -> Unit = { _, _ -> },
    val closeToFilteredList: () -> Unit = {},
    val retryNote: () -> Unit = {},
    val back: () -> Unit = {},
    val startCreate: (title: String, slug: String?) -> Unit = { _, _ -> },
    val startEdit: () -> Unit = {},
    val setTitle: (String) -> Unit = {},
    val setBody: (String) -> Unit = {},
    val setType: (String) -> Unit = {},
    val createType: (String, (String) -> Unit) -> Unit = { _, _ -> },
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
    val uploadAsset: (ByteArray, String, String, (UploadedKnowledgeAsset) -> Unit) -> Unit = { _, _, _, _ -> },
    val reportUploadError: (String) -> Unit = {},
    val requestEnrich: (Boolean) -> Unit = {},
    val toggleEnrichNote: (String) -> Unit = {},
    val toggleEnrichTag: (String) -> Unit = {},
    val dismissEnrich: () -> Unit = {},
    val appendEnrichLinks: (String) -> String? = { null },
    val appendEnrichSynthesis: () -> String? = { null },
    val showGraph: (Boolean) -> Unit = {},
    val graphTag: (String?) -> Unit = {},
    val loadLocalGraph: (slug: String) -> Unit = {},
    val localDepth: (Int) -> Unit = {},
    val setCreateMode: (CreateMode) -> Unit = {},
    val setIngestContext: (String) -> Unit = {},
    val addIngestUrl: (String) -> Boolean = { false },
    val removeIngestUrl: (String) -> Unit = {},
    val uploadIngestAttachment: (ByteArray, String, String) -> Unit = { _, _, _ -> },
    val removeIngestAttachment: (Int) -> Unit = {},
    val setIngestLanguage: (IngestLanguage) -> Unit = {},
    val setIngestCrossCheck: (Boolean) -> Unit = {},
    val setIngestWebSearch: (Boolean) -> Unit = {},
    val selectIngestPreset: (String) -> Unit = {},
    val setIngestPromptPrefix: (String) -> Unit = {},
    val setIngestModel: (String) -> Unit = {},
    val saveIngestDefaults: () -> Unit = {},
    val createCustomIngestPreset: (name: String, description: String, promptPrefix: String, setAsDefault: Boolean) -> Unit = { _, _, _, _ -> },
    val deleteCustomIngestPreset: (String) -> Unit = {},
    val startIngestAnalyze: () -> Unit = {},
    val toggleIngestCreate: (String) -> Unit = {},
    val toggleIngestUpdate: (String) -> Unit = {},
    val toggleIngestNewTag: (String) -> Unit = {},
    val restorePrunedCandidate: (String) -> Unit = {},
    val returnToIngestInput: () -> Unit = {},
    val commitIngest: () -> Unit = {},
    val cancelIngest: () -> Unit = {},
    val resetIngestForNew: () -> Unit = {},
    val resumeIngestJob: (String) -> Unit = {},
    val dismissIngestJob: (String) -> Unit = {},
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
    var viewingAssetId by remember(gateway) { mutableStateOf<String?>(null) }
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
    PlatformBackHandler(enabled = visible && state.canGoBack && viewingAssetId == null) { viewModel.back() }
    val pictures = remember(gateway, api) { KnowledgePictures(api, gateway.gatewayUrl, scope) }
    val actions = remember(viewModel) {
        KnowledgeActions(
            setQuery = viewModel::setQuery,
            filterTag = viewModel::setTag,
            filterType = viewModel::setType,
            filterSource = viewModel::filterBySource,
            clearSourceFilter = viewModel::clearSourceFilter,
            setSort = viewModel::setSort,
            clearFilters = viewModel::clearFilters,
            reload = viewModel::reload,
            loadMore = viewModel::loadMore,
            openNote = viewModel::openNote,
            closeToFilteredList = viewModel::closeNoteToList,
            retryNote = viewModel::retryNote,
            back = { viewModel.back() },
            startCreate = viewModel::startCreate,
            startEdit = viewModel::startEdit,
            setTitle = viewModel::setDraftTitle,
            setBody = viewModel::setDraftBody,
            setType = viewModel::setDraftType,
            createType = viewModel::createType,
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
            uploadAsset = viewModel::uploadAsset,
            reportUploadError = viewModel::reportUploadError,
            requestEnrich = viewModel::requestEnrich,
            toggleEnrichNote = viewModel::toggleEnrichNote,
            toggleEnrichTag = viewModel::toggleEnrichTag,
            dismissEnrich = viewModel::dismissEnrich,
            appendEnrichLinks = viewModel::appendEnrichLinks,
            appendEnrichSynthesis = viewModel::appendEnrichSynthesis,
            showGraph = viewModel::showGraph,
            graphTag = viewModel::setGraphTag,
            loadLocalGraph = { viewModel.loadLocalGraph(it) },
            localDepth = viewModel::setLocalDepth,
            setCreateMode = viewModel::setCreateMode,
            setIngestContext = viewModel::setIngestContext,
            addIngestUrl = viewModel::addIngestUrl,
            removeIngestUrl = viewModel::removeIngestUrl,
            uploadIngestAttachment = viewModel::uploadIngestAttachment,
            removeIngestAttachment = viewModel::removeIngestAttachment,
            setIngestLanguage = viewModel::setIngestLanguage,
            setIngestCrossCheck = viewModel::setIngestCrossCheck,
            setIngestWebSearch = viewModel::setIngestWebSearch,
            selectIngestPreset = viewModel::selectIngestPreset,
            setIngestPromptPrefix = viewModel::setIngestPromptPrefix,
            setIngestModel = viewModel::setIngestModel,
            saveIngestDefaults = viewModel::saveIngestDefaults,
            createCustomIngestPreset = viewModel::createCustomIngestPreset,
            deleteCustomIngestPreset = viewModel::deleteCustomIngestPreset,
            startIngestAnalyze = viewModel::startIngestAnalyze,
            toggleIngestCreate = viewModel::toggleIngestCreate,
            toggleIngestUpdate = viewModel::toggleIngestUpdate,
            toggleIngestNewTag = viewModel::toggleIngestNewTag,
            restorePrunedCandidate = viewModel::restorePrunedCandidate,
            returnToIngestInput = viewModel::returnToIngestInput,
            commitIngest = viewModel::commitIngest,
            cancelIngest = viewModel::cancelIngest,
            resetIngestForNew = viewModel::resetIngestForNew,
            resumeIngestJob = viewModel::resumeIngestJob,
            dismissIngestJob = viewModel::dismissIngestJob,
        )
    }
    // Hosts what a note's code fences can open: a mermaid diagram or an html / svg block in a preview.
    // Keyed by gateway: what was typed in the search box or left open belongs to the one it was typed on.
    key(gateway.url) {
        ProvideChannelMedia(gateway = gateway.gatewayUrl, activeChannel = null, mediaApi = mediaApi) {
            KnowledgePageContent(
                state = state,
                actions = actions,
                onBack = onBack,
                pictures = pictures,
                onOpenAsset = { assetId -> viewingAssetId = assetId },
            )
            viewingAssetId?.let { assetId ->
                KnowledgeAssetViewer(
                    assetId = assetId,
                    gateway = gateway.gatewayUrl,
                    api = api,
                    onDismiss = { viewingAssetId = null },
                )
            }
        }
    }
}

@Composable
internal fun KnowledgePageContent(
    state: KnowledgeUiState,
    actions: KnowledgeActions,
    onBack: () -> Unit,
    pictures: KnowledgePictures? = null,
    onOpenAsset: ((String) -> Unit)? = null,
) {
    val openNote by rememberUpdatedState(actions.openNote)
    val openAsset by rememberUpdatedState(onOpenAsset)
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
    val upstreamFileLinks = LocalFileLinks.current
    val assetAwareFileLinks = remember(upstreamFileLinks) {
        { link: String ->
            val assetId = assetIdOf(link)
            if (assetId != null) {
                openAsset?.invoke(assetId)
            } else {
                upstreamFileLinks?.invoke(link)
            }
            Unit
        }
    }
    val upstreamUris = LocalUriHandler.current
    val assetAwareUris = remember(upstreamUris) {
        object : UriHandler {
            override fun openUri(uri: String) {
                val assetId = assetIdOf(uri)
                if (assetId != null) {
                    openAsset?.invoke(assetId)
                } else {
                    upstreamUris.openUri(uri)
                }
            }
        }
    }
    CompositionLocalProvider(
        LocalWikiLinks provides wiki,
        LocalMarkdownPictures provides loadPicture,
        LocalFileLinks provides assetAwareFileLinks,
        LocalUriHandler provides assetAwareUris,
    ) {
        ProvideInlineMermaid {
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
                            KnowledgeErrorKind.Upload -> Res.string.knowledge_error_upload
                            KnowledgeErrorKind.Enrich -> Res.string.knowledge_error_enrich
                        },
                    )
                    val text = state.error.why?.let { stringResource(Res.string.knowledge_error_reason, lead, it) } ?: lead
                    MessageBanner(text, onDismiss = actions.dismissError, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp))
                }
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
        if (state.ingestJobs.isNotEmpty()) {
            IngestJobsBanner(state.ingestJobs, actions)
        }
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
    val typeKeys = remember(state.types, state.type) { allTypeKeys(state.types, state.type) }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Chip(stringResource(Res.string.knowledge_filter_all_types), selected = state.type == null, onClick = { actions.filterType(null) })
            for (typeKey in typeKeys) {
                Chip(typeLabel(typeKey, state.types), selected = state.type == typeKey, onClick = { actions.filterType(if (state.type == typeKey) null else typeKey) })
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
        val sourceId = state.sourceId
        if (sourceId != null) {
            val sourceLabel = stringResource(Res.string.knowledge_filter_source, state.sourceTitle ?: "#$sourceId")
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier
                        .heightIn(min = 28.dp)
                        .clip(CircleShape)
                        .background(Theme[colors][inverse], CircleShape)
                        .handCursor()
                        .clickable(role = Role.Button, onClickLabel = stringResource(Res.string.knowledge_clear_filters), onClick = actions.clearSourceFilter)
                        .padding(start = 10.dp, end = 8.dp, top = 3.dp, bottom = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    UnstyledIcon(Lucide.Link, contentDescription = null, tint = Theme[colors][onInverse], modifier = Modifier.size(12.dp))
                    Text(
                        sourceLabel,
                        style = Theme[typography][caption].copy(fontWeight = FontWeight.Medium),
                        color = Theme[colors][onInverse],
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    UnstyledIcon(Lucide.X, contentDescription = stringResource(Res.string.knowledge_clear_filters), tint = Theme[colors][onInverse], modifier = Modifier.size(13.dp))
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

@Composable
private fun IngestJobsBanner(jobs: List<IngestJobSummary>, actions: KnowledgeActions) {
    val visible = remember(jobs) {
        jobs.filter { it.isRunning || it.isReadyForReview || it.isFailed }.take(3)
    }
    if (visible.isEmpty()) return
    val shape = RoundedCornerShape(Theme[radii][radiusMedium])
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (job in visible) {
            when {
                job.isRunning -> {
                    val statusText = if (job.status == "committing") {
                        stringResource(
                            Res.string.knowledge_ingest_bg_committing,
                            job.progressCurrent,
                            job.progressTotal.coerceAtLeast(1),
                        )
                    } else {
                        stringResource(
                            Res.string.knowledge_ingest_bg_running,
                            job.progressCurrent,
                            job.progressTotal.coerceAtLeast(1),
                        )
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(Theme[colors][well], shape)
                            .border(1.dp, Theme[colors][stroke], shape)
                            .handCursor()
                            .clickable(role = Role.Button) { actions.resumeIngestJob(job.jobId) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Spinner(Modifier.size(14.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                statusText,
                                style = Theme[typography][caption].copy(fontWeight = FontWeight.Bold),
                                color = Theme[colors][text],
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (job.title.isNotBlank()) {
                                Text(
                                    job.title,
                                    style = Theme[typography][caption],
                                    color = Theme[colors][textSecondary],
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Text(
                            stringResource(Res.string.knowledge_ingest_bg_open),
                            style = Theme[typography][caption].copy(fontWeight = FontWeight.SemiBold),
                            color = Theme[colors][accentText],
                            maxLines = 1,
                        )
                    }
                }
                job.isReadyForReview -> {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(Theme[colors][accentSoft], shape)
                            .border(1.dp, Theme[colors][accentText].copy(alpha = 0.45f), shape)
                            .handCursor()
                            .clickable(role = Role.Button) { actions.resumeIngestJob(job.jobId) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        UnstyledIcon(
                            Lucide.Sparkles,
                            contentDescription = null,
                            tint = Theme[colors][accentText],
                            modifier = Modifier.size(14.dp),
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                stringResource(Res.string.knowledge_ingest_bg_ready),
                                style = Theme[typography][caption].copy(fontWeight = FontWeight.Bold),
                                color = Theme[colors][text],
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (job.title.isNotBlank()) {
                                Text(
                                    job.title,
                                    style = Theme[typography][caption],
                                    color = Theme[colors][textSecondary],
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Text(
                            stringResource(Res.string.knowledge_ingest_bg_open),
                            style = Theme[typography][caption].copy(fontWeight = FontWeight.SemiBold),
                            color = Theme[colors][accentText],
                            maxLines = 1,
                        )
                    }
                }
                job.isFailed -> {
                    val subtitle = job.error?.takeIf { it.isNotBlank() } ?: job.title
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(Theme[colors][danger].copy(alpha = 0.08f), shape)
                            .border(1.dp, Theme[colors][danger].copy(alpha = 0.45f), shape)
                            .handCursor()
                            .clickable(role = Role.Button) { actions.resumeIngestJob(job.jobId) }
                            .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        UnstyledIcon(
                            Lucide.CircleAlert,
                            contentDescription = null,
                            tint = Theme[colors][danger],
                            modifier = Modifier.size(14.dp),
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                stringResource(Res.string.knowledge_ingest_bg_failed),
                                style = Theme[typography][caption].copy(fontWeight = FontWeight.Bold),
                                color = Theme[colors][danger],
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (subtitle.isNotBlank()) {
                                Text(
                                    subtitle,
                                    style = Theme[typography][caption],
                                    color = Theme[colors][textSecondary],
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        IconButton(
                            Lucide.X,
                            contentDescription = stringResource(Res.string.knowledge_ingest_bg_dismiss),
                            onClick = { actions.dismissIngestJob(job.jobId) },
                            iconSize = 14.dp,
                        )
                    }
                }
            }
        }
    }
}

/** The tags worth a chip: the most used ones, and the chosen one wherever it ranks. */
internal fun shownTags(tags: List<Tag>, chosen: String?, max: Int = 12): List<Tag> {
    val top = tags.take(max)
    val extra = chosen?.takeIf { name -> top.none { it.name == name } }?.let { name -> tags.firstOrNull { it.name == name } ?: Tag(name) }
    return if (extra == null) top else listOf(extra) + top
}

private val SCRUB_LETTERS = ('A'..'Z').toList() + '#'

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NoteList(state: KnowledgeUiState, actions: KnowledgeActions, selected: String?) {
    val alphaMode = state.sort == NoteSort.Title && !state.searching && state.notes.isNotEmpty()
    if (!alphaMode) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
            items(state.notes, key = { it.slug }) { note ->
                NoteRow(note, selected = note.slug == selected, searching = state.searching, sort = state.sort, types = state.types) {
                    actions.openNote(note.slug, note)
                }
            }
            if (state.hasMore || state.loadingMore) item("more") {
                Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                    if (state.loadingMore) Spinner() else Button(stringResource(Res.string.knowledge_show_more), onClick = actions.loadMore, variant = ButtonVariant.Ghost, size = ButtonSize.Small)
                }
            }
        }
        return
    }

    val listState = rememberLazyListState()
    val sectionEntries = remember(state.notes) {
        val sorted = state.notes.sortedWith(
            compareBy<NoteSummary> { noteInitialLetter(it.title) == '#' }
                .thenBy { foldForAlphaSort(it.title.ifBlank { it.slug }) }
                .thenBy { it.slug },
        )
        sorted.groupBy { noteInitialLetter(it.title) }.entries.toList()
    }
    val headerIndices = remember(sectionEntries) {
        buildMap {
            var idx = 0
            for ((letter, group) in sectionEntries) {
                put(letter, idx)
                idx += 1 + group.size
            }
        }
    }
    val itemLetters = remember(sectionEntries) {
        buildList {
            for ((letter, group) in sectionEntries) {
                add(letter)
                repeat(group.size) { add(letter) }
            }
        }
    }
    val activeTopLetter by remember(itemLetters) {
        derivedStateOf { itemLetters.getOrNull(listState.firstVisibleItemIndex) }
    }
    var scrubbingLetter by remember { mutableStateOf<Char?>(null) }
    var scrubNonce by remember { mutableIntStateOf(0) }
    var scrubTarget by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    LaunchedEffect(scrubTarget) {
        scrubTarget?.let { (_, index) -> listState.scrollToItem(index) }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 8.dp, top = 4.dp, end = 24.dp, bottom = 4.dp),
        ) {
            for ((letter, group) in sectionEntries) {
                stickyHeader(key = "hdr-$letter") { _ ->
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .background(Theme[colors][background].copy(alpha = 0.94f))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            letter.toString(),
                            style = Theme[typography][caption].copy(fontWeight = FontWeight.Bold),
                            color = Theme[colors][accentText],
                        )
                    }
                }
                items(group, key = { it.slug }) { note ->
                    NoteRow(note, selected = note.slug == selected, searching = false, sort = state.sort, types = state.types) {
                        actions.openNote(note.slug, note)
                    }
                }
            }
            if (state.hasMore || state.loadingMore) item("more") {
                Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                    if (state.loadingMore) Spinner() else Button(stringResource(Res.string.knowledge_show_more), onClick = actions.loadMore, variant = ButtonVariant.Ghost, size = ButtonSize.Small)
                }
            }
        }

        val currentHeaders by rememberUpdatedState(headerIndices)
        Column(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .padding(vertical = 8.dp, horizontal = 2.dp)
                .width(18.dp)
                .pointerInput(sectionEntries) {
                    fun pickAt(y: Float) {
                        if (size.height <= 0) return
                        val slot = ((y / size.height.toFloat()) * SCRUB_LETTERS.size).toInt().coerceIn(0, SCRUB_LETTERS.lastIndex)
                        val tapped = SCRUB_LETTERS[slot]
                        val resolved = if (tapped in currentHeaders) {
                            tapped
                        } else {
                            SCRUB_LETTERS.indices
                                .filter { SCRUB_LETTERS[it] in currentHeaders }
                                .minByOrNull { kotlin.math.abs(it - slot) }
                                ?.let { SCRUB_LETTERS[it] }
                        }
                        if (resolved != null) {
                            scrubbingLetter = resolved
                            currentHeaders[resolved]?.let { idx ->
                                scrubTarget = (++scrubNonce) to idx
                            }
                        }
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        pickAt(down.position.y)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: break
                            if (!change.pressed) break
                            change.consume()
                            pickAt(change.position.y)
                        }
                        scrubbingLetter = null
                    }
                },
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val highlighted = scrubbingLetter ?: activeTopLetter
            for (letter in SCRUB_LETTERS) {
                val available = letter in headerIndices
                val active = letter == highlighted
                Text(
                    letter.toString(),
                    style = Theme[typography][caption].copy(
                        fontSize = 9.sp,
                        lineHeight = 10.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    ),
                    color = when {
                        active -> Theme[colors][accentText]
                        available -> Theme[colors][textSecondary]
                        else -> Theme[colors][textTertiary]
                    },
                    modifier = Modifier.alpha(if (available || active) 1f else 0.35f),
                )
            }
        }

        scrubbingLetter?.let { letter ->
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 34.dp)
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Theme[colors][accent], CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    letter.toString(),
                    style = Theme[typography][title].copy(fontWeight = FontWeight.Bold),
                    color = Theme[colors][onAccent],
                )
            }
        }
    }
}

@Composable
private fun NoteRow(
    note: NoteSummary,
    selected: Boolean,
    searching: Boolean,
    sort: NoteSort,
    types: List<KnowledgeTypeInfo>,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(Theme[radii][radiusMedium])
    val timeLabel = if (sort == NoteSort.Updated) {
        val isNew = note.updatedAt.isBlank() || note.updatedAt == note.createdAt
        val formatted = formatNoteTimestamp(if (isNew) note.createdAt else note.updatedAt)
        if (formatted.isNotBlank()) {
            stringResource(if (isNew) Res.string.knowledge_added else Res.string.knowledge_updated, formatted)
        } else {
            null
        }
    } else {
        null
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp)
            .clip(shape)
            .background(if (selected) Theme[colors][accentSoft] else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(note.title.ifBlank { note.slug }, style = Theme[typography][body].copy(fontWeight = FontWeight.SemiBold), color = Theme[colors][text], maxLines = 2, overflow = TextOverflow.Ellipsis)
        val line = (if (searching) note.snippet?.takeIf { it.isNotBlank() } else null) ?: note.summary
        if (line.isNotBlank()) {
            Text(line.trim(), style = Theme[typography][bodySmall], color = Theme[colors][textSecondary], maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(typeLabel(note.type, types), style = Theme[typography][caption], color = Theme[colors][accentText], maxLines = 1)
            if (note.tags.isNotEmpty()) {
                Text(
                    note.tags.take(3).joinToString(" ") { "#$it" },
                    style = Theme[typography][caption],
                    color = Theme[colors][textTertiary],
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            } else if (timeLabel != null) {
                Spacer(Modifier.weight(1f))
            }
            if (timeLabel != null) {
                Text(timeLabel, style = Theme[typography][caption], color = Theme[colors][textTertiary], maxLines = 1)
            }
        }
    }
}

@Composable
internal fun typeLabel(type: String, customTypes: List<KnowledgeTypeInfo> = emptyList()): String {
    NoteType.builtInOrNull(type)?.let { builtIn ->
        return stringResource(
            when (builtIn) {
                NoteType.SourceSummary -> Res.string.knowledge_type_source_summary
                NoteType.Concept -> Res.string.knowledge_type_concept
                NoteType.Entity -> Res.string.knowledge_type_entity
                NoteType.Comparison -> Res.string.knowledge_type_comparison
                NoteType.Analysis -> Res.string.knowledge_type_analysis
                NoteType.Experience -> Res.string.knowledge_type_experience
                NoteType.Note -> Res.string.knowledge_type_note
            },
        )
    }
    return customTypes.firstOrNull { it.key == type }?.label?.takeIf { it.isNotBlank() }
        ?: NoteType.formatCustomLabel(type)
}

// --- the note and the editor

@Composable
private fun DetailPane(state: KnowledgeUiState, actions: KnowledgeActions, split: Boolean) {
    val draft = state.draft
    val open = state.open
    when {
        draft != null -> NoteEditor(state, draft, actions, split)
        open != null -> NoteView(
            state = state,
            open = open,
            actions = actions,
            split = split,
            onFilterType = { type ->
                actions.filterType(type)
                if (state.showGraph) actions.showGraph(false)
                if (!split) actions.closeToFilteredList()
            },
            onFilterTag = { tag ->
                actions.filterTag(tag)
                if (state.showGraph) actions.showGraph(false)
                if (!split) actions.closeToFilteredList()
            },
            onFilterSource = { id, title ->
                actions.filterSource(id, title)
                if (state.showGraph) actions.showGraph(false)
                if (!split) actions.closeToFilteredList()
            },
        )
        else -> EmptyState(Lucide.NotebookPen, stringResource(Res.string.knowledge_title), stringResource(Res.string.knowledge_search_hint))
    }
}

private sealed interface LoadedKnowledgeAsset {
    data object Loading : LoadedKnowledgeAsset
    data class Ready(val file: GatewayFile) : LoadedKnowledgeAsset
    data class Failed(val problem: FileProblem) : LoadedKnowledgeAsset
}

@Composable
private fun KnowledgeAssetViewer(
    assetId: String,
    gateway: GatewayUrl,
    api: KnowledgeApi,
    onDismiss: () -> Unit,
) {
    var resolved by remember(assetId, gateway) { mutableStateOf<LoadedKnowledgeAsset>(LoadedKnowledgeAsset.Loading) }
    val cachedBytes = remember(assetId, gateway) { mutableMapOf<String, ByteArray>() }
    LaunchedEffect(assetId, gateway) {
        resolved = LoadedKnowledgeAsset.Loading
        when (val metaRes = api.assetMeta(gateway, assetId)) {
            is ApiResult.Success -> {
                val meta = metaRes.value
                val name = meta.filename.ifBlank { inferAssetFilename(assetId, meta.mime, meta.isImage) }
                resolved = LoadedKnowledgeAsset.Ready(GatewayFile("/knowledge-assets/$name"))
            }
            ApiResult.SessionExpired -> {
                resolved = LoadedKnowledgeAsset.Failed(fileError(metaRes, whole = true))
            }
            else -> when (val assetRes = api.asset(gateway, assetId)) {
                is ApiResult.Success -> {
                    val asset = assetRes.value
                    cachedBytes[assetId] = asset.bytes
                    val mime = asset.contentType.orEmpty()
                    val name = inferAssetFilename(assetId, mime, mime.startsWith("image/", ignoreCase = true))
                    resolved = LoadedKnowledgeAsset.Ready(GatewayFile("/knowledge-assets/$name"))
                }
                else -> resolved = LoadedKnowledgeAsset.Failed(fileError(assetRes, whole = true))
            }
        }
    }
    suspend fun fetchBytes(): ApiResult<ByteArray> {
        cachedBytes[assetId]?.let { return ApiResult.Success(it) }
        val res = api.asset(gateway, assetId).map { it.bytes }
        if (res is ApiResult.Success) cachedBytes[assetId] = res.value
        return res
    }
    when (val current = resolved) {
        LoadedKnowledgeAsset.Loading -> {
            WindowDialog(
                onDismissRequest = onDismiss,
                properties = fullScreenDialogProperties(),
            ) {
                Box(
                    Modifier.fillMaxSize().background(Theme[colors][background]),
                    contentAlignment = Alignment.Center,
                ) {
                    Spinner()
                }
            }
        }
        is LoadedKnowledgeAsset.Failed -> {
            val fallbackFile = remember(assetId) { GatewayFile("/knowledge-assets/asset-$assetId") }
            GatewayFileViewer(
                file = fallbackFile,
                onDismiss = onDismiss,
                load = { FileLoad.Failed(current.problem) },
                download = { FileDownload.Failed(current.problem) },
            )
        }
        is LoadedKnowledgeAsset.Ready -> {
            GatewayFileViewer(
                file = current.file,
                onDismiss = onDismiss,
                load = { file ->
                    when (val res = fetchBytes()) {
                        is ApiResult.Success -> {
                            val bytes = res.value
                            val text = bytes.decodeToString()
                            val binary = '\u0000' in text
                            FileLoad.Ready(
                                FileText(
                                    text = if (binary) "" else text,
                                    byteSize = bytes.size.toLong(),
                                    truncated = false,
                                    binary = binary,
                                    language = file.extension.takeIf { it.isNotBlank() },
                                ),
                            )
                        }
                        else -> FileLoad.Failed(fileError(res))
                    }
                },
                download = {
                    when (val res = fetchBytes()) {
                        is ApiResult.Success -> FileDownload.Ready(res.value)
                        else -> FileDownload.Failed(fileError(res, whole = true))
                    }
                },
                stream = { _, maxBytes, onProgress, write ->
                    when (val res = fetchBytes()) {
                        is ApiResult.Success -> {
                            val bytes = res.value
                            if (maxBytes != null && bytes.size.toLong() > maxBytes) {
                                FileProblem.TooLargeToHandOver
                            } else {
                                if (bytes.isNotEmpty()) write(bytes)
                                onProgress?.invoke(bytes.size.toLong(), bytes.size.toLong())
                                null
                            }
                        }
                        else -> fileError(res, whole = true)
                    }
                },
            )
        }
    }
}

private fun inferAssetFilename(assetId: String, mime: String, isImage: Boolean): String {
    val cleanMime = mime.substringBefore(';').trim().lowercase()
    val ext = when (cleanMime) {
        "image/png" -> "png"
        "image/jpeg", "image/jpg" -> "jpg"
        "image/gif" -> "gif"
        "image/webp" -> "webp"
        "image/bmp" -> "bmp"
        "image/svg+xml" -> "svg"
        "application/pdf" -> "pdf"
        "text/markdown" -> "md"
        "text/plain" -> "txt"
        "text/csv" -> "csv"
        "application/json" -> "json"
        "text/html" -> "html"
        else -> if (isImage) "png" else "bin"
    }
    return "asset-$assetId.$ext"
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
