package dev.hermeskotlin.ui.knowledge

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.CircleAlert
import com.composables.icons.lucide.Link
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.NotebookPen
import com.composables.icons.lucide.Pencil
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.Trash2
import com.composables.icons.lucide.X
import com.composeunstyled.Text
import com.composeunstyled.UnstyledIcon
import com.composeunstyled.theme.Theme
import dev.hermeskotlin.core.knowledge.NoteSummary
import dev.hermeskotlin.core.knowledge.NoteType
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
import dev.hermeskotlin.designsystem.components.verticalScrollWithBar
import dev.hermeskotlin.designsystem.danger
import dev.hermeskotlin.designsystem.dangerSoft
import dev.hermeskotlin.designsystem.heading
import dev.hermeskotlin.designsystem.surface2
import dev.hermeskotlin.designsystem.text
import dev.hermeskotlin.designsystem.textSecondary
import dev.hermeskotlin.designsystem.textTertiary
import dev.hermeskotlin.designsystem.title
import dev.hermeskotlin.designsystem.typography
import dev.hermeskotlin.ui.components.EmptyState
import dev.hermeskotlin.ui.resources.*
import dev.hermeskotlin.ui.sessions.SubpageHeader
import org.jetbrains.compose.resources.stringResource

/** One note, read: its text as Markdown with tappable links, then what links to it and what is close to it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NoteView(state: KnowledgeUiState, open: OpenNote, actions: KnowledgeActions, split: Boolean) {
    val note = open.detail?.note
    val actionButtons: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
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
                Column(
                    Modifier.fillMaxSize().verticalScrollWithBar().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(Modifier.widthIn(max = 760.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (split) Text(note.title, style = Theme[typography][title], color = Theme[colors][text])
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(typeLabel(note.type), style = Theme[typography][caption].copy(fontWeight = FontWeight.SemiBold), color = Theme[colors][accentText])
                            if (note.updatedAt.length >= 10) {
                                Text(stringResource(Res.string.knowledge_updated, note.updatedAt.take(10)), style = Theme[typography][caption], color = Theme[colors][textTertiary])
                            }
                        }
                        if (note.tags.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                for (tag in note.tags) TagPill("#$tag")
                            }
                        }
                        note.source?.let { source -> SourceRow(source.title, source.url) }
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
}

@Composable
private fun TagPill(text: String) {
    Text(
        text,
        style = Theme[typography][caption],
        color = Theme[colors][textSecondary],
        modifier = Modifier.clip(CircleShape).background(Theme[colors][surface2]).padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

/** Where the note came from; a web address opens in the browser on a tap, and is never fetched by the app. */
@Composable
private fun SourceRow(title: String, url: String?) {
    val uris = LocalUriHandler.current
    val web = url?.takeIf { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }
    Row(
        Modifier.then(if (web != null) Modifier.clip(CircleShape).clickable(role = Role.Button) { runCatching { uris.openUri(web) } } else Modifier),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UnstyledIcon(Lucide.Link, contentDescription = stringResource(Res.string.knowledge_source), tint = Theme[colors][textTertiary], modifier = Modifier.size(14.dp))
        Text(
            title.ifBlank { url.orEmpty() },
            style = Theme[typography][bodySmall],
            color = if (web != null) Theme[colors][accentText] else Theme[colors][textSecondary],
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun NoteLinks(heading: String, notes: List<NoteSummary>, actions: KnowledgeActions) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SectionLabel(heading)
        for (note in notes) {
            Column(
                Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp)).clickable(role = Role.Button) { actions.openNote(note.slug, note) }.padding(horizontal = 4.dp, vertical = 6.dp),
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
    val headline = stringResource(if (draft.original == null) Res.string.knowledge_new_title else Res.string.knowledge_edit_title)
    val saveButton: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        Button(stringResource(Res.string.app_save), onClick = actions.save, size = ButtonSize.Small, loading = state.saving)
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
        // The text fields start from the draft each time an editor opens, and keep what is typed through a turn of the screen.
        key(draft.session) {
            val titleField = rememberTextFieldState(draft.title)
            val bodyField = rememberTextFieldState(draft.body)
            LaunchedEffect(titleField) { snapshotFlow { titleField.text.toString() }.collect { actions.setTitle(it) } }
            LaunchedEffect(bodyField) { snapshotFlow { bodyField.text.toString() }.collect { actions.setBody(it) } }
            var preview by rememberSaveable { mutableStateOf(false) }
            val previewWord = stringResource(Res.string.knowledge_edit_preview)
            val writeWord = stringResource(Res.string.knowledge_edit_write)
            Column(
                Modifier.fillMaxSize().verticalScrollWithBar().padding(horizontal = 16.dp, vertical = 4.dp),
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
                        for (type in NoteType.entries) Chip(typeLabel(type.key), selected = draft.type == type.key, onClick = { actions.setType(type.key) })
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
                    if (preview) {
                        Box(Modifier.fillMaxWidth().heightIn(min = 260.dp)) {
                            if (draft.body.isBlank()) Text(stringResource(Res.string.knowledge_empty_body_note), style = Theme[typography][body], color = Theme[colors][textTertiary])
                            else MarkdownText(draft.body)
                        }
                    } else {
                        TextField(
                            bodyField,
                            Modifier.fillMaxWidth().heightIn(min = 260.dp),
                            placeholder = stringResource(Res.string.knowledge_field_body),
                            singleLine = false,
                        )
                    }
                }
            }
        }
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
