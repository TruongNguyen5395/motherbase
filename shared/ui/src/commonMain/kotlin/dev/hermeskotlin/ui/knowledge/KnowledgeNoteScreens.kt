package dev.hermeskotlin.ui.knowledge

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.placeCursorAtEnd
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.CircleAlert
import com.composables.icons.lucide.ExternalLink
import com.composables.icons.lucide.Image
import com.composables.icons.lucide.Link
import com.composables.icons.lucide.Link2
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Network
import com.composables.icons.lucide.NotebookPen
import com.composables.icons.lucide.Paperclip
import com.composables.icons.lucide.Pencil
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.Search
import com.composables.icons.lucide.Sparkles
import com.composables.icons.lucide.Square
import com.composables.icons.lucide.SquareCheck
import com.composables.icons.lucide.Trash2
import com.composables.icons.lucide.X
import com.composeunstyled.Text
import com.composeunstyled.UnstyledIcon
import com.composeunstyled.theme.Theme
import dev.hermeskotlin.core.chat.OutgoingAttachment
import dev.hermeskotlin.core.knowledge.NoteSource
import dev.hermeskotlin.core.knowledge.NoteSummary
import dev.hermeskotlin.designsystem.accent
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
import dev.hermeskotlin.designsystem.components.IconButton
import dev.hermeskotlin.designsystem.components.MarkdownText
import dev.hermeskotlin.designsystem.components.SectionLabel
import dev.hermeskotlin.designsystem.components.SegmentedControl
import dev.hermeskotlin.designsystem.components.Spinner
import dev.hermeskotlin.designsystem.components.TextField
import dev.hermeskotlin.designsystem.components.handCursor
import dev.hermeskotlin.designsystem.components.verticalScrollWithBar
import dev.hermeskotlin.designsystem.danger
import dev.hermeskotlin.designsystem.heading
import dev.hermeskotlin.designsystem.radii
import dev.hermeskotlin.designsystem.radiusMedium
import dev.hermeskotlin.designsystem.stroke
import dev.hermeskotlin.designsystem.surface
import dev.hermeskotlin.designsystem.surface2
import dev.hermeskotlin.designsystem.text
import dev.hermeskotlin.designsystem.textSecondary
import dev.hermeskotlin.designsystem.textTertiary
import dev.hermeskotlin.designsystem.title
import dev.hermeskotlin.designsystem.typography
import dev.hermeskotlin.designsystem.well
import dev.hermeskotlin.ui.chat.fileDrop
import dev.hermeskotlin.ui.chat.rememberAttachmentPicker
import dev.hermeskotlin.ui.components.EmptyState
import dev.hermeskotlin.ui.resources.*
import dev.hermeskotlin.ui.sessions.SubpageHeader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

private const val MERMAID_STARTER = "```mermaid\nflowchart TD\n    A[Start] --> B[End]\n```"

/** One note, read: its text as Markdown with tappable links, then what links to it and what is close to it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NoteView(
    state: KnowledgeUiState,
    open: OpenNote,
    actions: KnowledgeActions,
    split: Boolean,
    onFilterType: (String) -> Unit = { actions.filterType(it) },
    onFilterTag: (String) -> Unit = { actions.filterTag(it) },
    onFilterSource: (String, String) -> Unit = { id, title -> actions.filterSource(id, title) },
) {
    val note = open.detail?.note
    val actionButtons: @Composable RowScope.() -> Unit = {
        if (note != null) {
            IconButton(Lucide.Pencil, contentDescription = stringResource(Res.string.knowledge_edit), onClick = actions.startEdit)
            IconButton(Lucide.Trash2, contentDescription = stringResource(Res.string.knowledge_delete), onClick = actions.askDelete, tint = Theme[colors][danger])
        }
    }
    Column(Modifier.fillMaxSize()) {
        if (split) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                actionButtons()
                IconButton(Lucide.X, contentDescription = stringResource(Res.string.common_back), onClick = actions.back)
            }
        } else {
            SubpageHeader(open.title, onBack = actions.back, actions = actionButtons)
        }
        when {
            open.missing -> EmptyState(
                Lucide.NotebookPen,
                stringResource(Res.string.knowledge_note_missing_title, open.slug),
                stringResource(Res.string.knowledge_note_missing_body),
                action = {
                    Button(
                        stringResource(Res.string.knowledge_create_it),
                        onClick = { actions.startCreate(open.slug.replace('-', ' ').replaceFirstChar { it.uppercase() }, open.slug) },
                        size = ButtonSize.Small,
                        leadingIcon = Lucide.Plus,
                    )
                },
            )
            note == null && open.error != null -> EmptyState(
                Lucide.CircleAlert,
                stringResource(Res.string.knowledge_note_failed),
                open.error.ifBlank { stringResource(Res.string.knowledge_note_failed) },
                error = true,
                action = { Button(stringResource(Res.string.app_try_again), onClick = actions.retryNote, variant = ButtonVariant.Secondary, size = ButtonSize.Small) },
            )
            note == null -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.TopCenter) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (split) Text(open.title, style = Theme[typography][title], color = Theme[colors][text])
                    Spinner()
                    Text(stringResource(Res.string.knowledge_note_loading), style = Theme[typography][bodySmall], color = Theme[colors][textTertiary])
                }
            }
            else -> {
                val detail = open.detail
                val sources = remember(note.sources, note.source) {
                    note.sources.ifEmpty { listOfNotNull(note.source) }
                }
                Column(
                    Modifier.fillMaxSize().verticalScrollWithBar().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (split) Text(note.title, style = Theme[typography][title], color = Theme[colors][text])
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            typeLabel(note.type, state.types),
                            style = Theme[typography][caption].copy(fontWeight = FontWeight.SemiBold),
                            color = Theme[colors][accentText],
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Theme[colors][accentSoft], CircleShape)
                                .handCursor()
                                .clickable(role = Role.Button) { onFilterType(note.type) }
                                .padding(horizontal = 10.dp, vertical = 3.dp),
                        )
                        val isNew = note.updatedAt.isBlank() || note.updatedAt == note.createdAt
                        val stamp = formatNoteTimestamp(if (isNew) note.createdAt else note.updatedAt)
                        if (stamp.isNotBlank()) {
                            Text(
                                stringResource(if (isNew) Res.string.knowledge_added else Res.string.knowledge_updated, stamp),
                                style = Theme[typography][caption],
                                color = Theme[colors][textTertiary],
                            )
                        }
                    }
                    if (note.tags.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (tag in note.tags) TagPill("#$tag") { onFilterTag(tag) }
                        }
                    }
                    if (sources.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (source in sources) {
                                SourceRow(source, onFilterSource)
                            }
                        }
                    }
                    if (note.body.isBlank()) {
                        Text(stringResource(Res.string.knowledge_empty_body_note), style = Theme[typography][body], color = Theme[colors][textTertiary])
                    } else {
                        MarkdownText(note.body)
                    }
                    LocalGraphSection(state, open, actions, startOpen = split)
                    if (detail != null && detail.backlinks.isNotEmpty()) NoteLinks(stringResource(Res.string.knowledge_backlinks), detail.backlinks, actions)
                    if (detail != null && detail.related.isNotEmpty()) NoteLinks(stringResource(Res.string.knowledge_related), detail.related, actions)
                }
            }
        }
    }
}

@Composable
private fun TagPill(text: String, onClick: () -> Unit) {
    Text(
        text,
        style = Theme[typography][caption],
        color = Theme[colors][textSecondary],
        modifier = Modifier
            .clip(CircleShape)
            .background(Theme[colors][surface2])
            .handCursor()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

/** Where the note came from: clicking filters notes by that source; web links also get an external open button. */
@Composable
private fun SourceRow(source: NoteSource, onFilterSource: (String, String) -> Unit) {
    val uris = LocalUriHandler.current
    val web = source.url?.takeIf { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }
    val label = source.title.ifBlank { source.url ?: "#${source.id}" }
    val canFilter = source.id.isNotBlank()
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .then(
                when {
                    canFilter -> Modifier.handCursor().clickable(role = Role.Button) { onFilterSource(source.id, label) }
                    web != null -> Modifier.handCursor().clickable(role = Role.Button) { runCatching { uris.openUri(web) } }
                    else -> Modifier
                },
            )
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UnstyledIcon(Lucide.Link, contentDescription = stringResource(Res.string.knowledge_source), tint = Theme[colors][textTertiary], modifier = Modifier.size(14.dp))
        Text(
            label,
            style = Theme[typography][bodySmall],
            color = if (canFilter || web != null) Theme[colors][accentText] else Theme[colors][textSecondary],
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (web != null) {
            IconButton(
                Lucide.ExternalLink,
                contentDescription = stringResource(Res.string.knowledge_open_source_url),
                onClick = { runCatching { uris.openUri(web) } },
                iconSize = 15.dp,
            )
        }
    }
}

@Composable
private fun NoteLinks(heading: String, notes: List<NoteSummary>, actions: KnowledgeActions) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SectionLabel(heading)
        for (note in notes) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { actions.openNote(note.slug, note) }.padding(horizontal = 4.dp, vertical = 6.dp),
            ) {
                Text(note.title.ifBlank { note.slug }, style = Theme[typography][body], color = Theme[colors][accentText], maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (note.summary.isNotBlank()) Text(note.summary, style = Theme[typography][caption], color = Theme[colors][textTertiary], maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The editor of a new or an existing note: title, type, tags and the text as Markdown, with a preview. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NoteEditor(state: KnowledgeUiState, draft: NoteDraft, actions: KnowledgeActions, split: Boolean) {
    val isNewNote = draft.original == null
    val ingestActive = isNewNote && state.ingest.mode == CreateMode.Ingest
    val headline = when {
        !isNewNote -> stringResource(Res.string.knowledge_edit_title)
        !ingestActive -> stringResource(Res.string.knowledge_new_title)
        else -> stringResource(
            when (state.ingest.phase) {
                IngestPhase.Review -> Res.string.knowledge_ingest_review_title
                IngestPhase.Done -> Res.string.knowledge_ingest_done_title
                IngestPhase.Input, IngestPhase.Analyzing, IngestPhase.Committing -> Res.string.knowledge_ingest_title
            },
        )
    }
    val saveButton: @Composable RowScope.() -> Unit = {
        if (!ingestActive) {
            Button(stringResource(Res.string.app_save), onClick = actions.save, size = ButtonSize.Small, loading = state.saving)
        }
    }
    Column(Modifier.fillMaxSize()) {
        if (split) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(headline, style = Theme[typography][heading], color = Theme[colors][text], modifier = Modifier.weight(1f))
                Button(stringResource(Res.string.common_cancel), onClick = actions.cancelEdit, variant = ButtonVariant.Ghost, size = ButtonSize.Small)
                saveButton()
            }
        } else {
            SubpageHeader(headline, onBack = actions.cancelEdit, actions = saveButton)
        }
        if (isNewNote) {
            val manualLabel = stringResource(Res.string.knowledge_mode_manual)
            val ingestLabel = stringResource(Res.string.knowledge_mode_ingest)
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                SegmentedControl(
                    options = CreateMode.entries,
                    selected = state.ingest.mode,
                    onSelect = actions.setCreateMode,
                    optionLabel = { if (it == CreateMode.Manual) manualLabel else ingestLabel },
                    optionIcon = { if (it == CreateMode.Manual) Lucide.Pencil else Lucide.Sparkles },
                    enabled = state.ingest.phase != IngestPhase.Analyzing && state.ingest.phase != IngestPhase.Committing,
                )
            }
        }
        if (ingestActive) {
            IngestWorkspace(state = state, actions = actions, split = split)
        } else {
        // The text fields start from the draft each time an editor opens, and keep what is typed through a turn of the screen.
        key(draft.session) {
            val titleField = rememberTextFieldState(draft.title)
            val bodyField = rememberTextFieldState(draft.body)
            LaunchedEffect(titleField) { snapshotFlow { titleField.text.toString() }.collect { actions.setTitle(it) } }
            LaunchedEffect(bodyField) { snapshotFlow { bodyField.text.toString() }.collect { actions.setBody(it) } }
            var preview by rememberSaveable { mutableStateOf(false) }
            var showNewType by rememberSaveable { mutableStateOf(false) }
            val newTypeField = rememberTextFieldState()
            var showLinkPicker by rememberSaveable { mutableStateOf(false) }
            var dropHover by remember { mutableStateOf(false) }
            val scope = rememberCoroutineScope()
            val picker = rememberAttachmentPicker(
                onPicked = { picked ->
                    scope.launch {
                        for (att in picked) {
                            val bytes = readAttachmentBytes(att)
                            if (bytes.isEmpty()) continue
                            actions.uploadAsset(bytes, att.mimeType, att.name) { uploaded ->
                                insertAtCursor(bodyField, uploaded.markdown, ensureBlockSpacing = uploaded.isImage)
                            }
                        }
                    }
                },
                onError = actions.reportUploadError,
            )
            val previewWord = stringResource(Res.string.knowledge_edit_preview)
            val writeWord = stringResource(Res.string.knowledge_edit_write)
            val typeKeys = remember(state.types, draft.type) { allTypeKeys(state.types, draft.type) }

            Column(
                Modifier
                    .fillMaxSize()
                    .fileDrop(onHover = { dropHover = it }, onFiles = picker::attachFiles)
                    .verticalScrollWithBar()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                TextField(
                    titleField,
                    Modifier.fillMaxWidth(),
                    label = stringResource(Res.string.knowledge_field_title),
                    error = if (state.titleMissing) stringResource(Res.string.knowledge_title_required) else null,
                    autofocus = draft.original == null,
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel(stringResource(Res.string.knowledge_field_type))
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (typeKey in typeKeys) {
                            Chip(typeLabel(typeKey, state.types), selected = draft.type == typeKey, onClick = { actions.setType(typeKey) })
                        }
                        Chip(
                            "+ ${stringResource(Res.string.knowledge_type_add)}",
                            selected = showNewType,
                            onClick = { showNewType = !showNewType },
                        )
                    }
                    if (showNewType) {
                        val create = {
                            val raw = newTypeField.text.toString().trim()
                            if (raw.isNotEmpty()) {
                                actions.createType(raw) {
                                    newTypeField.clearText()
                                    showNewType = false
                                }
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextField(
                                newTypeField,
                                Modifier.weight(1f),
                                placeholder = stringResource(Res.string.knowledge_type_name_hint),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                onKeyboardAction = KeyboardActionHandler { create() },
                            )
                            Button(
                                stringResource(Res.string.knowledge_type_create),
                                onClick = create,
                                size = ButtonSize.Small,
                                enabled = newTypeField.text.toString().isNotBlank(),
                            )
                        }
                    }
                }
                TagsEditor(state, draft, actions)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { SectionLabel(stringResource(Res.string.knowledge_edit_write)) }
                        SegmentedControl(
                            options = listOf(false, true),
                            selected = preview,
                            onSelect = { preview = it },
                            optionLabel = { if (it) previewWord else writeWord },
                        )
                    }
                    if (!preview) {
                        FlowRow(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            EditorToolbarChip(
                                icon = Lucide.Image,
                                label = stringResource(Res.string.knowledge_insert_image),
                                enabled = !state.uploadingAsset,
                                onClick = { picker.pickPhotos() },
                            )
                            EditorToolbarChip(
                                icon = Lucide.Paperclip,
                                label = stringResource(Res.string.knowledge_insert_file),
                                enabled = !state.uploadingAsset,
                                onClick = { picker.pickFiles() },
                            )
                            EditorToolbarChip(
                                icon = Lucide.Link2,
                                label = stringResource(Res.string.knowledge_insert_link),
                                active = showLinkPicker,
                                onClick = { showLinkPicker = !showLinkPicker },
                            )
                            EditorToolbarChip(
                                icon = Lucide.Network,
                                label = stringResource(Res.string.knowledge_insert_mermaid),
                                onClick = { insertAtCursor(bodyField, MERMAID_STARTER, ensureBlockSpacing = true) },
                            )
                            if (state.uploadingAsset) {
                                Row(
                                    Modifier.heightIn(min = 28.dp).padding(horizontal = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Spinner(Modifier.size(13.dp))
                                    Text(
                                        stringResource(Res.string.knowledge_uploading_asset),
                                        style = Theme[typography][caption],
                                        color = Theme[colors][textTertiary],
                                    )
                                }
                            }
                        }
                        if (showLinkPicker) {
                            InlineNoteLinkPicker(
                                state = state,
                                excludeSlug = draft.slug,
                                onPick = { target ->
                                    val label = target.title.ifBlank { target.slug }
                                    insertAtCursor(bodyField, "[[${target.slug}|$label]]", ensureBlockSpacing = false)
                                    showLinkPicker = false
                                },
                                onDismiss = { showLinkPicker = false },
                            )
                        }
                    }
                    if (preview) {
                        Box(Modifier.fillMaxWidth().heightIn(min = 260.dp)) {
                            if (draft.body.isBlank()) Text(stringResource(Res.string.knowledge_empty_body_note), style = Theme[typography][body], color = Theme[colors][textTertiary])
                            else MarkdownText(draft.body)
                        }
                    } else {
                        val dropBorder = if (dropHover) {
                            Modifier.border(2.dp, Theme[colors][accent], RoundedCornerShape(Theme[radii][radiusMedium]))
                        } else {
                            Modifier
                        }
                        TextField(
                            bodyField,
                            Modifier.fillMaxWidth().heightIn(min = 260.dp).then(dropBorder),
                            placeholder = stringResource(Res.string.knowledge_field_body),
                            singleLine = false,
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        stringResource(Res.string.knowledge_enrich_button),
                        onClick = { actions.requestEnrich(false) },
                        variant = ButtonVariant.Secondary,
                        size = ButtonSize.Small,
                        enabled = (draft.body.isNotBlank() || draft.title.isNotBlank()) && !state.enrich.loading && !state.enrich.synthesizing,
                        loading = state.enrich.loading,
                        leadingIcon = Lucide.Sparkles,
                    )
                }
                if (state.enrich.open) {
                    EnrichPanel(state = state, bodyField = bodyField, actions = actions)
                }
            }
        }
        }
    }
}

@Composable
private fun EditorToolbarChip(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .heightIn(min = 30.dp)
            .clip(CircleShape)
            .background(Theme[colors][if (active) accentSoft else surface2], CircleShape)
            .border(1.dp, Theme[colors][if (active) accentText else stroke], CircleShape)
            .alpha(if (enabled) 1f else 0.45f)
            .handCursor(enabled)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UnstyledIcon(
            icon,
            contentDescription = null,
            tint = Theme[colors][if (active) accentText else textSecondary],
            modifier = Modifier.size(13.dp),
        )
        Text(
            label,
            style = Theme[typography][caption].copy(fontWeight = FontWeight.Medium),
            color = Theme[colors][if (active) accentText else textSecondary],
            maxLines = 1,
        )
    }
}

@Composable
private fun InlineNoteLinkPicker(
    state: KnowledgeUiState,
    excludeSlug: String?,
    onPick: (NoteSummary) -> Unit,
    onDismiss: () -> Unit,
) {
    val searchField = rememberTextFieldState()
    var query by remember { mutableStateOf("") }
    LaunchedEffect(searchField) { snapshotFlow { searchField.text.toString() }.collect { query = it } }
    val candidates = remember(state.notes, state.open?.detail, excludeSlug, query) {
        val pool = LinkedHashMap<String, NoteSummary>()
        for (n in state.notes) pool[n.slug] = n
        state.open?.detail?.let { d ->
            for (n in d.related + d.backlinks) pool.putIfAbsent(n.slug, n)
        }
        val needle = query.trim()
        pool.values
            .filter { it.slug != excludeSlug }
            .filter {
                needle.isEmpty() ||
                    it.title.contains(needle, ignoreCase = true) ||
                    it.slug.contains(needle, ignoreCase = true)
            }
            .take(8)
    }
    val shape = RoundedCornerShape(Theme[radii][radiusMedium])
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Theme[colors][well], shape)
            .border(1.dp, Theme[colors][stroke], shape)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextField(
                searchField,
                Modifier.weight(1f),
                placeholder = stringResource(Res.string.knowledge_search_hint),
                leadingIcon = Lucide.Search,
                clearable = true,
                autofocus = true,
            )
            IconButton(Lucide.X, contentDescription = stringResource(Res.string.chat_close), onClick = onDismiss, iconSize = 16.dp)
        }
        if (candidates.isEmpty()) {
            Text(
                stringResource(Res.string.knowledge_no_results_title),
                style = Theme[typography][caption],
                color = Theme[colors][textTertiary],
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                for (candidate in candidates) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .handCursor()
                            .clickable(role = Role.Button) { onPick(candidate) }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            candidate.title.ifBlank { candidate.slug },
                            style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.Medium),
                            color = Theme[colors][text],
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            typeLabel(candidate.type, state.types),
                            style = Theme[typography][caption],
                            color = Theme[colors][accentText],
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EnrichPanel(
    state: KnowledgeUiState,
    bodyField: TextFieldState,
    actions: KnowledgeActions,
) {
    val enrich = state.enrich
    val shape = RoundedCornerShape(Theme[radii][radiusMedium])
    val sectionTitle = stringResource(Res.string.knowledge_enrich_section_title)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Theme[colors][well], shape)
            .border(1.dp, Theme[colors][stroke], shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            UnstyledIcon(Lucide.Sparkles, contentDescription = null, tint = Theme[colors][accentText], modifier = Modifier.size(15.dp))
            Text(
                stringResource(Res.string.knowledge_enrich_heading),
                style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.SemiBold),
                color = Theme[colors][text],
                modifier = Modifier.weight(1f),
            )
            IconButton(
                Lucide.X,
                contentDescription = stringResource(Res.string.chat_close),
                onClick = actions.dismissEnrich,
                iconSize = 15.dp,
            )
        }
        when {
            enrich.loading -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Spinner(Modifier.size(16.dp))
                    Text(stringResource(Res.string.knowledge_enrich_loading), style = Theme[typography][bodySmall], color = Theme[colors][textSecondary])
                }
            }
            enrich.error != null -> {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val msg = enrich.error.takeIf { it.isNotBlank() }?.let {
                        stringResource(Res.string.knowledge_error_reason, stringResource(Res.string.knowledge_error_enrich), it)
                    } ?: stringResource(Res.string.knowledge_error_enrich)
                    Text(msg, style = Theme[typography][bodySmall], color = Theme[colors][danger])
                    Button(
                        stringResource(Res.string.app_try_again),
                        onClick = { actions.requestEnrich(false) },
                        variant = ButtonVariant.Secondary,
                        size = ButtonSize.Small,
                    )
                }
            }
            enrich.result != null -> {
                val res = enrich.result
                val empty = res.suggestions.isEmpty() && res.suggestedTags.isEmpty() && res.enrichmentMarkdown.isNullOrBlank()
                if (empty) {
                    Text(
                        stringResource(Res.string.knowledge_enrich_empty),
                        style = Theme[typography][bodySmall],
                        color = Theme[colors][textSecondary],
                    )
                } else {
                    if (res.suggestions.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (hit in res.suggestions) {
                                val checked = hit.slug in enrich.selectedSlugs
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (checked) Theme[colors][accentSoft].copy(alpha = 0.55f) else Theme[colors][surface2])
                                        .handCursor()
                                        .clickable(role = Role.Checkbox) { actions.toggleEnrichNote(hit.slug) }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    UnstyledIcon(
                                        if (checked) Lucide.SquareCheck else Lucide.Square,
                                        contentDescription = null,
                                        tint = Theme[colors][if (checked) accentText else textTertiary],
                                        modifier = Modifier.padding(top = 2.dp).size(15.dp),
                                    )
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                hit.title.ifBlank { hit.slug },
                                                style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.SemiBold),
                                                color = Theme[colors][text],
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            if (hit.score > 0.0) {
                                                Text(
                                                    "${(hit.score * 100).toInt().coerceIn(1, 100)}%",
                                                    style = Theme[typography][caption],
                                                    color = Theme[colors][textTertiary],
                                                )
                                            }
                                        }
                                        if (hit.snippet.isNotBlank()) {
                                            Text(
                                                hit.snippet.trim(),
                                                style = Theme[typography][caption],
                                                color = Theme[colors][textSecondary],
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (res.suggestedTags.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (tag in res.suggestedTags) {
                                Chip("#$tag", selected = tag in enrich.selectedTags, onClick = { actions.toggleEnrichTag(tag) })
                            }
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(
                            stringResource(Res.string.knowledge_enrich_insert_links),
                            onClick = { actions.appendEnrichLinks(sectionTitle)?.let { appendMarkdownSection(bodyField, it) } },
                            variant = ButtonVariant.Secondary,
                            size = ButtonSize.Small,
                            enabled = (enrich.selectedSlugs.isNotEmpty() || enrich.selectedTags.isNotEmpty()) && !enrich.synthesizing,
                        )
                        Button(
                            stringResource(Res.string.knowledge_enrich_synthesize),
                            onClick = { actions.requestEnrich(true) },
                            variant = ButtonVariant.Primary,
                            size = ButtonSize.Small,
                            loading = enrich.synthesizing,
                            enabled = !enrich.synthesizing,
                            leadingIcon = Lucide.Sparkles,
                        )
                    }
                    if (enrich.synthesizing) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Spinner(Modifier.size(15.dp))
                            Text(stringResource(Res.string.knowledge_enrich_synthesizing), style = Theme[typography][caption], color = Theme[colors][textSecondary])
                        }
                    }
                    val synthesized = res.enrichmentMarkdown?.trim()?.takeIf { it.isNotEmpty() }
                    if (synthesized != null) {
                        val previewShape = RoundedCornerShape(Theme[radii][radiusMedium])
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(previewShape)
                                .background(Theme[colors][surface], previewShape)
                                .border(1.dp, Theme[colors][accentText].copy(alpha = 0.45f), previewShape)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MarkdownText(synthesized)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                Button(
                                    stringResource(Res.string.knowledge_enrich_append_section),
                                    onClick = { actions.appendEnrichSynthesis()?.let { appendMarkdownSection(bodyField, it) } },
                                    size = ButtonSize.Small,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

internal suspend fun readAttachmentBytes(att: OutgoingAttachment): ByteArray {
    if (att.bytes.isNotEmpty() || att.source == null) return att.bytes
    val source = att.source ?: return ByteArray(0)
    return withContext(Dispatchers.Default) {
        val chunks = ArrayList<ByteArray>()
        val buf = ByteArray(16_384)
        source.open().use { reader ->
            while (true) {
                val n = reader.read(buf)
                if (n <= 0) break
                chunks += buf.copyOf(n)
            }
        }
        val total = chunks.sumOf { it.size }
        val merged = ByteArray(total)
        var offset = 0
        for (chunk in chunks) {
            chunk.copyInto(merged, offset)
            offset += chunk.size
        }
        merged
    }
}

private fun insertAtCursor(bodyField: TextFieldState, snippet: String, ensureBlockSpacing: Boolean) {
    bodyField.edit {
        val start = selection.min.coerceIn(0, length)
        val end = selection.max.coerceIn(start, length)
        val prefix = if (ensureBlockSpacing && start > 0 && charAt(start - 1) != '\n') "\n\n" else ""
        val suffix = if (ensureBlockSpacing && end < length && charAt(end) != '\n') "\n\n" else ""
        val inserted = "$prefix$snippet$suffix"
        replace(start, end, inserted)
        selection = TextRange(start + inserted.length)
    }
}

private fun appendMarkdownSection(bodyField: TextFieldState, sectionMarkdown: String) {
    val clean = sectionMarkdown.trim()
    if (clean.isEmpty()) return
    bodyField.edit {
        val existing = toString()
        val sep = when {
            existing.isBlank() -> ""
            existing.endsWith("\n\n") -> ""
            existing.endsWith("\n") -> "\n"
            else -> "\n\n"
        }
        replace(length, length, "$sep$clean\n")
        placeCursorAtEnd()
    }
}

/** The tags on the note, each with a way to take it off, and a field that completes from the tags the library has. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagsEditor(state: KnowledgeUiState, draft: NoteDraft, actions: KnowledgeActions) {
    val input = rememberTextFieldState()
    var typed by remember { mutableStateOf("") }
    LaunchedEffect(input) { snapshotFlow { input.text.toString() }.collect { typed = it } }
    val suggestions = remember(state.tags, typed, draft.tags) { tagSuggestions(state.tags, typed, draft.tags) }
    val add = {
        actions.addTag(input.text.toString())
        input.clearText()
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionLabel(stringResource(Res.string.knowledge_field_tags))
        if (draft.tags.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                for (tag in draft.tags) {
                    val remove = stringResource(Res.string.knowledge_tag_remove, tag)
                    Row(
                        Modifier.heightIn(min = 32.dp).clip(CircleShape).background(Theme[colors][accentSoft]).clickable(role = Role.Button, onClickLabel = remove) { actions.removeTag(tag) }.padding(start = 10.dp, end = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("#$tag", style = Theme[typography][bodySmall], color = Theme[colors][accentText])
                        UnstyledIcon(Lucide.X, contentDescription = remove, tint = Theme[colors][accentText], modifier = Modifier.size(12.dp))
                    }
                }
            }
        }
        TextField(
            input,
            Modifier.fillMaxWidth(),
            placeholder = stringResource(Res.string.knowledge_tag_hint),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            onKeyboardAction = KeyboardActionHandler { add() },
            trailing = {
                if (typed.isNotBlank()) IconButton(Lucide.Plus, contentDescription = stringResource(Res.string.knowledge_tag_add), onClick = add)
            },
        )
        if (suggestions.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (tag in suggestions) {
                    Chip("#${tag.name}", selected = false, onClick = {
                        actions.addTag(tag.name)
                        input.clearText()
                    })
                }
            }
        }
    }
}
