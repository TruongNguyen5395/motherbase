package dev.hermeskotlin.ui.knowledge

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.clearText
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.BookOpen
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.Circle
import com.composables.icons.lucide.CircleAlert
import com.composables.icons.lucide.CircleCheck
import com.composables.icons.lucide.ExternalLink
import com.composables.icons.lucide.FileText
import com.composables.icons.lucide.Globe
import com.composables.icons.lucide.Image
import com.composables.icons.lucide.Link
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Network
import com.composables.icons.lucide.Paperclip
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.RotateCcw
import com.composables.icons.lucide.Sparkles
import com.composables.icons.lucide.Square
import com.composables.icons.lucide.SquareCheck
import com.composables.icons.lucide.Trash2
import com.composables.icons.lucide.TriangleAlert
import com.composables.icons.lucide.X
import com.composeunstyled.Text
import com.composeunstyled.UnstyledIcon
import com.composeunstyled.theme.Theme
import dev.hermeskotlin.core.knowledge.IngestCommitResult
import dev.hermeskotlin.core.knowledge.IngestCreateCandidate
import dev.hermeskotlin.core.knowledge.IngestLanguage
import dev.hermeskotlin.core.knowledge.IngestUpdateCandidate
import dev.hermeskotlin.core.knowledge.NoteSummary
import dev.hermeskotlin.designsystem.accent
import dev.hermeskotlin.designsystem.accentSoft
import dev.hermeskotlin.designsystem.accentText
import dev.hermeskotlin.designsystem.body
import dev.hermeskotlin.designsystem.bodySmall
import dev.hermeskotlin.designsystem.caption
import dev.hermeskotlin.designsystem.code
import dev.hermeskotlin.designsystem.colors
import dev.hermeskotlin.designsystem.components.Button
import dev.hermeskotlin.designsystem.components.ButtonSize
import dev.hermeskotlin.designsystem.components.ButtonVariant
import dev.hermeskotlin.designsystem.components.Chip
import dev.hermeskotlin.designsystem.components.IconButton
import dev.hermeskotlin.designsystem.components.SectionLabel
import dev.hermeskotlin.designsystem.components.SegmentedControl
import dev.hermeskotlin.designsystem.components.Spinner
import dev.hermeskotlin.designsystem.components.TextField
import dev.hermeskotlin.designsystem.components.handCursor
import dev.hermeskotlin.designsystem.components.verticalScrollWithBar
import dev.hermeskotlin.designsystem.danger
import dev.hermeskotlin.designsystem.dangerSoft
import dev.hermeskotlin.designsystem.heading
import dev.hermeskotlin.designsystem.radii
import dev.hermeskotlin.designsystem.radiusLarge
import dev.hermeskotlin.designsystem.radiusMedium
import dev.hermeskotlin.designsystem.stroke
import dev.hermeskotlin.designsystem.success
import dev.hermeskotlin.designsystem.successSoft
import dev.hermeskotlin.designsystem.surface
import dev.hermeskotlin.designsystem.surface2
import dev.hermeskotlin.designsystem.text
import dev.hermeskotlin.designsystem.textSecondary
import dev.hermeskotlin.designsystem.textTertiary
import dev.hermeskotlin.designsystem.typography
import dev.hermeskotlin.designsystem.warning
import dev.hermeskotlin.designsystem.warningSoft
import dev.hermeskotlin.designsystem.well
import dev.hermeskotlin.ui.chat.fileDrop
import dev.hermeskotlin.ui.chat.rememberAttachmentPicker
import dev.hermeskotlin.ui.resources.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * 2-step AI Ingest workspace rendered inside the new-note pane when [CreateMode.Ingest] is active.
 * Handles all five lifecycle phases: Input -> Analyzing -> Review -> Committing -> Done.
 */
@Composable
internal fun IngestWorkspace(
    state: KnowledgeUiState,
    actions: KnowledgeActions,
    split: Boolean,
) {
    when (state.ingest.phase) {
        IngestPhase.Input -> IngestInputScreen(state, actions, split)
        IngestPhase.Analyzing -> IngestProgressScreen(state.ingest, isCommit = false, actions = actions)
        IngestPhase.Review -> IngestReviewScreen(state, actions, split)
        IngestPhase.Committing -> IngestProgressScreen(state.ingest, isCommit = true, actions = actions)
        IngestPhase.Done -> IngestDoneScreen(state, actions, split)
    }
}

// --- Phase 1: Input

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IngestInputScreen(
    state: KnowledgeUiState,
    actions: KnowledgeActions,
    split: Boolean,
) {
    val ingest = state.ingest
    val scope = rememberCoroutineScope()
    var dropHover by remember { mutableStateOf(false) }
    val picker = rememberAttachmentPicker(
        onPicked = { picked ->
            scope.launch {
                for (att in picked) {
                    val bytes = readAttachmentBytes(att)
                    if (bytes.isEmpty()) continue
                    actions.uploadIngestAttachment(bytes, att.mimeType, att.name)
                }
            }
        },
        onError = actions.reportUploadError,
    )

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .fileDrop(onHover = { dropHover = it }, onFiles = picker::attachFiles)
                .verticalScrollWithBar()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (ingest.unsupportedOnGateway) {
                IngestNoticeCard(
                    icon = Lucide.TriangleAlert,
                    tint = Theme[colors][warning],
                    background = Theme[colors][warningSoft],
                    border = Theme[colors][warning].copy(alpha = 0.45f),
                    message = stringResource(Res.string.knowledge_ingest_unsupported),
                    action = {
                        Button(
                            stringResource(Res.string.knowledge_mode_manual),
                            onClick = { actions.setCreateMode(CreateMode.Manual) },
                            variant = ButtonVariant.Secondary,
                            size = ButtonSize.Small,
                        )
                    },
                )
            }

            if (ingest.error != null) {
                IngestErrorCard(ingest.error)
            }

            // Context & focus
            key(ingest.session) {
                val contextField = rememberTextFieldState(ingest.contextText)
                LaunchedEffect(contextField) {
                    snapshotFlow { contextField.text.toString() }.collect { actions.setIngestContext(it) }
                }
                TextField(
                    state = contextField,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp),
                    label = stringResource(Res.string.knowledge_ingest_context_label),
                    placeholder = stringResource(Res.string.knowledge_ingest_context_hint),
                    supportingText = stringResource(Res.string.knowledge_ingest_context_optional),
                    singleLine = false,
                )
            }

            // Source links
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel(stringResource(Res.string.knowledge_ingest_urls_label))
                key(ingest.session) {
                    val urlField = rememberTextFieldState()
                    var urlInvalid by remember { mutableStateOf(false) }
                    LaunchedEffect(urlField) {
                        snapshotFlow { urlField.text.toString() }.collect {
                            if (urlInvalid) urlInvalid = false
                        }
                    }
                    val addUrl = {
                        val raw = urlField.text.toString()
                        if (raw.isNotBlank()) {
                            if (actions.addIngestUrl(raw)) {
                                urlField.clearText()
                                urlInvalid = false
                            } else {
                                urlInvalid = true
                            }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        TextField(
                            state = urlField,
                            modifier = Modifier.weight(1f),
                            placeholder = stringResource(Res.string.knowledge_ingest_url_hint),
                            error = if (urlInvalid) stringResource(Res.string.knowledge_ingest_url_invalid) else null,
                            leadingIcon = Lucide.Link,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            onKeyboardAction = KeyboardActionHandler { addUrl() },
                        )
                        Button(
                            text = stringResource(Res.string.knowledge_ingest_url_add),
                            onClick = addUrl,
                            modifier = Modifier.padding(top = 2.dp),
                            variant = ButtonVariant.Secondary,
                            size = ButtonSize.Small,
                            enabled = urlField.text.toString().isNotBlank(),
                            leadingIcon = Lucide.Plus,
                        )
                    }
                }
                if (ingest.urls.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (url in ingest.urls) {
                            IngestUrlRow(
                                url = url,
                                onRemove = { actions.removeIngestUrl(url) },
                            )
                        }
                    }
                }
            }

            // Attached files
            val fileShape = RoundedCornerShape(Theme[radii][radiusMedium])
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(fileShape)
                    .then(
                        if (dropHover) {
                            Modifier
                                .background(Theme[colors][accentSoft].copy(alpha = 0.35f), fileShape)
                                .border(1.5.dp, Theme[colors][accent], fileShape)
                                .padding(10.dp)
                        } else {
                            Modifier
                        },
                    ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SectionLabel(stringResource(Res.string.knowledge_ingest_files_label))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Button(
                        text = stringResource(Res.string.knowledge_ingest_files_add),
                        onClick = { picker.pickFiles() },
                        variant = ButtonVariant.Secondary,
                        size = ButtonSize.Small,
                        enabled = !ingest.uploadingAttachment,
                        leadingIcon = Lucide.Paperclip,
                    )
                    Button(
                        text = stringResource(Res.string.knowledge_insert_image),
                        onClick = { picker.pickPhotos() },
                        variant = ButtonVariant.Ghost,
                        size = ButtonSize.Small,
                        enabled = !ingest.uploadingAttachment,
                        leadingIcon = Lucide.Image,
                    )
                    if (ingest.uploadingAttachment) {
                        Row(
                            Modifier.heightIn(min = 30.dp).padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Spinner(Modifier.size(14.dp))
                            Text(
                                stringResource(Res.string.knowledge_uploading_asset),
                                style = Theme[typography][caption],
                                color = Theme[colors][textTertiary],
                            )
                        }
                    }
                }
                if (ingest.attachments.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (att in ingest.attachments) {
                            IngestAttachmentChip(
                                attachment = att,
                                onRemove = { actions.removeIngestAttachment(att.assetId) },
                            )
                        }
                    }
                }
            }

            // Output language
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionLabel(stringResource(Res.string.knowledge_ingest_language_label))
                val viLabel = stringResource(Res.string.knowledge_ingest_lang_vi)
                val enLabel = stringResource(Res.string.knowledge_ingest_lang_en)
                val autoLabel = stringResource(Res.string.knowledge_ingest_lang_auto)
                SegmentedControl(
                    options = IngestLanguage.entries,
                    selected = ingest.language,
                    onSelect = actions.setIngestLanguage,
                    optionLabel = { lang ->
                        when (lang) {
                            IngestLanguage.Vi -> viLabel
                            IngestLanguage.En -> enLabel
                            IngestLanguage.Auto -> autoLabel
                        }
                    },
                )
            }

            // Analysis scope
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel(stringResource(Res.string.knowledge_ingest_options_label))
                ScopeToggleRow(
                    checked = ingest.crossCheck,
                    title = stringResource(Res.string.knowledge_ingest_opt_crosscheck),
                    description = stringResource(Res.string.knowledge_ingest_opt_crosscheck_desc),
                    onToggle = { actions.setIngestCrossCheck(!ingest.crossCheck) },
                )
                ScopeToggleRow(
                    checked = ingest.webSearch,
                    title = stringResource(Res.string.knowledge_ingest_opt_websearch),
                    description = stringResource(Res.string.knowledge_ingest_opt_websearch_desc),
                    onToggle = { actions.setIngestWebSearch(!ingest.webSearch) },
                )
            }

            if (ingest.availableModels.isNotEmpty()) {
                IngestModelPickerCard(ingest = ingest, actions = actions)
            }

            if (ingest.presets.isNotEmpty() || ingest.settingsLoaded) {
                IngestPromptSettingsCard(ingest = ingest, actions = actions)
            }
        }

        // Sticky footer CTA
        IngestStickyFooter {
            val hint = stringResource(Res.string.knowledge_ingest_step_hint)
            val ctaLabel = stringResource(Res.string.knowledge_ingest_analyze_cta)
            val canStart = ingest.canAnalyze && !ingest.uploadingAttachment
            val footerError = ingest.error?.takeIf { it.isNotBlank() }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (footerError != null) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        UnstyledIcon(
                            Lucide.CircleAlert,
                            contentDescription = null,
                            tint = Theme[colors][danger],
                            modifier = Modifier.padding(top = 1.dp).size(14.dp),
                        )
                        Text(
                            footerError,
                            style = Theme[typography][caption],
                            color = Theme[colors][danger],
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (split) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            hint,
                            style = Theme[typography][caption],
                            color = Theme[colors][textTertiary],
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            text = ctaLabel,
                            onClick = actions.startIngestAnalyze,
                            enabled = canStart,
                            leadingIcon = Lucide.Sparkles,
                        )
                    }
                } else {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            hint,
                            style = Theme[typography][caption],
                            color = Theme[colors][textTertiary],
                        )
                        Button(
                            text = ctaLabel,
                            onClick = actions.startIngestAnalyze,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = canStart,
                            leadingIcon = Lucide.Sparkles,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun IngestUrlRow(url: String, onRemove: () -> Unit) {
    val shape = RoundedCornerShape(Theme[radii][radiusMedium])
    val badge = remember(url) { urlKindBadge(url) }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Theme[colors][surface2], shape)
            .border(1.dp, Theme[colors][stroke], shape)
            .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            badge,
            style = Theme[typography][caption].copy(fontWeight = FontWeight.SemiBold),
            color = Theme[colors][accentText],
            modifier = Modifier
                .clip(CircleShape)
                .background(Theme[colors][accentSoft], CircleShape)
                .padding(horizontal = 8.dp, vertical = 2.dp),
        )
        Text(
            url,
            style = Theme[typography][bodySmall],
            color = Theme[colors][text],
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            icon = Lucide.X,
            contentDescription = stringResource(Res.string.chat_close),
            onClick = onRemove,
            iconSize = 15.dp,
        )
    }
}

@Composable
private fun IngestAttachmentChip(attachment: IngestAttachment, onRemove: () -> Unit) {
    val shape = CircleShape
    val sizeText = remember(attachment.sizeBytes) {
        if (attachment.sizeBytes > 0L) formatByteSize(attachment.sizeBytes) else ""
    }
    Row(
        Modifier
            .heightIn(min = 32.dp)
            .clip(shape)
            .background(Theme[colors][surface2], shape)
            .border(1.dp, Theme[colors][stroke], shape)
            .padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UnstyledIcon(
            if (attachment.isImage) Lucide.Image else Lucide.FileText,
            contentDescription = null,
            tint = Theme[colors][accentText],
            modifier = Modifier.size(14.dp),
        )
        Text(
            attachment.filename,
            style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.Medium),
            color = Theme[colors][text],
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (sizeText.isNotEmpty()) {
            Text(
                sizeText,
                style = Theme[typography][caption],
                color = Theme[colors][textTertiary],
                maxLines = 1,
            )
        }
        Box(
            Modifier
                .size(22.dp)
                .clip(CircleShape)
                .handCursor()
                .clickable(role = Role.Button, onClick = onRemove),
            contentAlignment = Alignment.Center,
        ) {
            UnstyledIcon(
                Lucide.X,
                contentDescription = stringResource(Res.string.chat_close),
                tint = Theme[colors][textTertiary],
                modifier = Modifier.size(13.dp),
            )
        }
    }
}

@Composable
private fun ScopeToggleRow(
    checked: Boolean,
    title: String,
    description: String,
    onToggle: () -> Unit,
) {
    val shape = RoundedCornerShape(Theme[radii][radiusMedium])
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (checked) Theme[colors][accentSoft].copy(alpha = 0.4f) else Theme[colors][surface2], shape)
            .border(1.dp, if (checked) Theme[colors][accentText].copy(alpha = 0.4f) else Theme[colors][stroke], shape)
            .handCursor()
            .clickable(role = Role.Checkbox, onClick = onToggle)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        UnstyledIcon(
            if (checked) Lucide.SquareCheck else Lucide.Square,
            contentDescription = null,
            tint = Theme[colors][if (checked) accentText else textTertiary],
            modifier = Modifier.padding(top = 2.dp).size(16.dp),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.SemiBold),
                color = Theme[colors][text],
            )
            Text(
                description,
                style = Theme[typography][caption],
                color = Theme[colors][textSecondary],
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IngestModelPickerCard(
    ingest: IngestUiState,
    actions: KnowledgeActions,
) {
    val cardShape = RoundedCornerShape(Theme[radii][radiusMedium])
    val autoLabel = stringResource(Res.string.knowledge_ingest_model_auto)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(Theme[colors][well], cardShape)
            .border(1.dp, Theme[colors][stroke], cardShape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionLabel(
                stringResource(Res.string.knowledge_ingest_model_label),
                modifier = Modifier.weight(1f),
            )
            if (ingest.selectedModel == ingest.defaultModel) {
                MetaPill(
                    label = stringResource(Res.string.knowledge_ingest_default_badge),
                    container = Theme[colors][accentSoft],
                    content = Theme[colors][accentText],
                )
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (option in ingest.availableModels) {
                val label = if (option.id == "auto") autoLabel else option.label.ifBlank { option.id }
                Chip(
                    text = label,
                    selected = ingest.selectedModel == option.id,
                    onClick = { actions.setIngestModel(option.id) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IngestPromptSettingsCard(
    ingest: IngestUiState,
    actions: KnowledgeActions,
) {
    val cardShape = RoundedCornerShape(Theme[radii][radiusMedium])
    var showPromptEditor by rememberSaveable(ingest.session) { mutableStateOf(false) }
    var showNewPreset by rememberSaveable(ingest.session) { mutableStateOf(false) }
    val activePreset = remember(ingest.presets, ingest.selectedPresetId) {
        ingest.presets.firstOrNull { it.id == ingest.selectedPresetId }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(Theme[colors][well], cardShape)
            .border(1.dp, Theme[colors][stroke], cardShape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            SectionLabel(stringResource(Res.string.knowledge_ingest_preset_label))
            Button(
                text = stringResource(
                    if (showPromptEditor) Res.string.knowledge_ingest_preset_hide
                    else Res.string.knowledge_ingest_preset_customize,
                ),
                onClick = { showPromptEditor = !showPromptEditor },
                variant = ButtonVariant.Ghost,
                size = ButtonSize.Small,
                trailingIcon = if (showPromptEditor) Lucide.ChevronDown else Lucide.ChevronRight,
            )
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (preset in ingest.presets) {
                Chip(
                    text = preset.name.ifBlank { preset.id },
                    selected = ingest.selectedPresetId == preset.id,
                    onClick = { actions.selectIngestPreset(preset.id) },
                )
            }
            Chip(
                text = "+ ${stringResource(Res.string.knowledge_ingest_preset_new)}",
                selected = showNewPreset,
                onClick = {
                    val opening = !showNewPreset
                    showNewPreset = opening
                    if (opening) showPromptEditor = true
                },
            )
        }

        if (activePreset != null && (activePreset.description.isNotBlank() || !activePreset.builtIn)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (activePreset.description.isNotBlank()) {
                    Text(
                        activePreset.description,
                        style = Theme[typography][caption],
                        color = Theme[colors][textSecondary],
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                if (!activePreset.builtIn) {
                    IconButton(
                        icon = Lucide.Trash2,
                        contentDescription = stringResource(Res.string.knowledge_ingest_preset_delete),
                        onClick = { actions.deleteCustomIngestPreset(activePreset.id) },
                        enabled = !ingest.savingSettings,
                        tint = Theme[colors][danger],
                        iconSize = 15.dp,
                    )
                }
            }
        }

        if (showPromptEditor) {
            key(ingest.session, ingest.promptSession) {
                val promptField = rememberTextFieldState(ingest.promptPrefix)
                LaunchedEffect(promptField) {
                    snapshotFlow { promptField.text.toString() }.collect { actions.setIngestPromptPrefix(it) }
                }
                TextField(
                    state = promptField,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp),
                    placeholder = stringResource(Res.string.knowledge_ingest_prompt_hint),
                    singleLine = false,
                )
            }
        }

        if (showNewPreset) {
            key(ingest.session) {
                val nameField = rememberTextFieldState()
                val descField = rememberTextFieldState()
                val formShape = RoundedCornerShape(Theme[radii][radiusMedium])
                val canCreate = nameField.text.toString().isNotBlank() &&
                    ingest.promptPrefix.isNotBlank() &&
                    !ingest.savingSettings
                val submitCreate = {
                    val cleanName = nameField.text.toString().trim()
                    val cleanDesc = descField.text.toString().trim()
                    if (cleanName.isNotEmpty() && ingest.promptPrefix.isNotBlank() && !ingest.savingSettings) {
                        actions.createCustomIngestPreset(cleanName, cleanDesc, ingest.promptPrefix, false)
                        nameField.clearText()
                        descField.clearText()
                        showNewPreset = false
                    }
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(formShape)
                        .background(Theme[colors][surface], formShape)
                        .border(1.dp, Theme[colors][stroke], formShape)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextField(
                        state = nameField,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = stringResource(Res.string.knowledge_ingest_preset_name_hint),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    )
                    TextField(
                        state = descField,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = stringResource(Res.string.knowledge_ingest_preset_desc_hint),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        onKeyboardAction = KeyboardActionHandler { submitCreate() },
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            text = stringResource(Res.string.common_cancel),
                            onClick = {
                                nameField.clearText()
                                descField.clearText()
                                showNewPreset = false
                            },
                            variant = ButtonVariant.Ghost,
                            size = ButtonSize.Small,
                        )
                        Button(
                            text = stringResource(Res.string.knowledge_ingest_preset_create),
                            onClick = submitCreate,
                            size = ButtonSize.Small,
                            enabled = canCreate,
                        )
                    }
                }
            }
        }

        if (ingest.settingsLoaded) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    text = stringResource(
                        if (ingest.settingsSavedNotice) Res.string.knowledge_ingest_defaults_saved
                        else Res.string.knowledge_ingest_save_defaults,
                    ),
                    onClick = actions.saveIngestDefaults,
                    variant = ButtonVariant.Secondary,
                    size = ButtonSize.Small,
                    loading = ingest.savingSettings,
                    enabled = !ingest.savingSettings,
                    leadingIcon = if (ingest.settingsSavedNotice) Lucide.Check else null,
                )
            }
        }
    }
}

// --- Phase 2 & 4: Analyzing / Committing progress

private data class ProgressStepItem(val key: String, val label: String)

@Composable
private fun IngestProgressScreen(
    ingest: IngestUiState,
    isCommit: Boolean,
    actions: KnowledgeActions,
) {
    val headingText = stringResource(
        if (isCommit) Res.string.knowledge_ingest_committing_heading
        else Res.string.knowledge_ingest_analyzing_heading,
    )
    val currentStep = ingest.step.trim().lowercase()

    val steps: List<ProgressStepItem> = if (!isCommit) {
        buildList {
            add(ProgressStepItem("extracting", stringResource(Res.string.knowledge_ingest_step_extracting)))
            if (ingest.crossCheck) {
                add(ProgressStepItem("cross_checking", stringResource(Res.string.knowledge_ingest_step_crosschecking)))
            }
            if (ingest.webSearch) {
                add(ProgressStepItem("web_searching", stringResource(Res.string.knowledge_ingest_step_websearching)))
            }
            add(ProgressStepItem("analyzing", stringResource(Res.string.knowledge_ingest_step_analyzing)))
        }
    } else {
        val rawOrder = buildList {
            add("saving_source")
            if (ingest.selectedCreateCount > 0 || currentStep == "writing_notes") add("writing_notes")
            if (ingest.selectedUpdateCount > 0 || currentStep == "updating_notes") add("updating_notes")
        }
        val activeIdx = rawOrder.indexOf(currentStep).let { if (it >= 0) it else 0 }
        rawOrder.mapIndexed { idx, stepKey ->
            val label = when (stepKey) {
                "saving_source" -> stringResource(Res.string.knowledge_ingest_step_saving_source)
                "writing_notes" -> {
                    val total = if (idx == activeIdx && ingest.progressTotal > 0) ingest.progressTotal else ingest.selectedCreateCount
                    val done = when {
                        idx < activeIdx -> total
                        idx == activeIdx -> ingest.progressCurrent.coerceIn(0, maxOf(total, ingest.progressCurrent))
                        else -> 0
                    }
                    stringResource(Res.string.knowledge_ingest_step_writing_notes, done, total)
                }
                "updating_notes" -> {
                    val total = if (idx == activeIdx && ingest.progressTotal > 0) ingest.progressTotal else ingest.selectedUpdateCount
                    val done = when {
                        idx < activeIdx -> total
                        idx == activeIdx -> ingest.progressCurrent.coerceIn(0, maxOf(total, ingest.progressCurrent))
                        else -> 0
                    }
                    stringResource(Res.string.knowledge_ingest_step_updating_notes, done, total)
                }
                else -> stepKey
            }
            ProgressStepItem(stepKey, label)
        }
    }

    val activeIndex = steps.indexOfFirst { it.key == currentStep }.let { if (it >= 0) it else 0 }
    val cardShape = RoundedCornerShape(Theme[radii][radiusLarge])

    Column(
        Modifier
            .fillMaxSize()
            .verticalScrollWithBar()
            .padding(horizontal = 16.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(Theme[colors][well], cardShape)
                .border(1.dp, Theme[colors][stroke], cardShape)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spinner(Modifier.size(20.dp))
                Text(
                    headingText,
                    style = Theme[typography][heading],
                    color = Theme[colors][text],
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                stringResource(Res.string.knowledge_ingest_minimize_hint),
                style = Theme[typography][caption],
                color = Theme[colors][textTertiary],
            )
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                steps.forEachIndexed { index, item ->
                    val completed = index < activeIndex
                    val active = index == activeIndex
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        when {
                            completed -> UnstyledIcon(
                                Lucide.CircleCheck,
                                contentDescription = null,
                                tint = Theme[colors][success],
                                modifier = Modifier.size(16.dp),
                            )
                            active -> Spinner(Modifier.size(16.dp))
                            else -> UnstyledIcon(
                                Lucide.Circle,
                                contentDescription = null,
                                tint = Theme[colors][textTertiary],
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Text(
                            item.label,
                            style = Theme[typography][bodySmall].copy(
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            color = when {
                                active -> Theme[colors][text]
                                completed -> Theme[colors][textSecondary]
                                else -> Theme[colors][textTertiary]
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        if (ingest.warnings.isNotEmpty()) {
            IngestWarningsCard(ingest.warnings)
        }

        Button(
            text = stringResource(Res.string.knowledge_ingest_cancel_job),
            onClick = actions.cancelIngest,
            variant = ButtonVariant.Secondary,
            size = ButtonSize.Small,
        )
    }
}

// --- Phase 3: Review

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IngestReviewScreen(
    state: KnowledgeUiState,
    actions: KnowledgeActions,
    split: Boolean,
) {
    val ingest = state.ingest
    val plan = ingest.plan
    if (plan == null) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Button(
                stringResource(Res.string.knowledge_ingest_edit_inputs),
                onClick = actions.returnToIngestInput,
                variant = ButtonVariant.Secondary,
            )
        }
        return
    }

    val uris = LocalUriHandler.current
    var showPruned by rememberSaveable(ingest.session, ingest.jobId) { mutableStateOf(false) }
    val cardShape = RoundedCornerShape(Theme[radii][radiusMedium])

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScrollWithBar()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (ingest.error != null) {
                IngestErrorCard(ingest.error)
            }

            if (ingest.warnings.isNotEmpty()) {
                IngestWarningsCard(ingest.warnings)
            }

            // Key takeaways card
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(Theme[colors][well], cardShape)
                    .border(1.dp, Theme[colors][stroke], cardShape)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    UnstyledIcon(
                        Lucide.Sparkles,
                        contentDescription = null,
                        tint = Theme[colors][accentText],
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        plan.sourceTitle.ifBlank { stringResource(Res.string.knowledge_ingest_takeaways) },
                        style = Theme[typography][body].copy(fontWeight = FontWeight.SemiBold),
                        color = Theme[colors][text],
                        modifier = Modifier.weight(1f),
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    MetaPill(
                        label = when (ingest.language) {
                            IngestLanguage.Vi -> stringResource(Res.string.knowledge_ingest_lang_vi)
                            IngestLanguage.En -> stringResource(Res.string.knowledge_ingest_lang_en)
                            IngestLanguage.Auto -> stringResource(Res.string.knowledge_ingest_lang_auto)
                        },
                        container = Theme[colors][accentSoft],
                        content = Theme[colors][accentText],
                    )
                    if (plan.extractedSources.isNotEmpty()) {
                        MetaPill(
                            label = "${plan.extractedSources.size} ${stringResource(Res.string.knowledge_source)}",
                            container = Theme[colors][surface2],
                            content = Theme[colors][textSecondary],
                        )
                    }
                }
                if (plan.keyTakeaways.isNotEmpty()) {
                    if (plan.sourceTitle.isNotBlank()) {
                        SectionLabel(stringResource(Res.string.knowledge_ingest_takeaways))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (point in plan.keyTakeaways) {
                            BulletLine(point, Theme[colors][text])
                        }
                    }
                }
            }

            // Notes to create
            if (ingest.creates.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionLabel(
                        "${stringResource(Res.string.knowledge_ingest_creates_heading)} (${ingest.selectedCreateCount}/${ingest.creates.size})",
                    )
                    for (item in ingest.creates) {
                        CreateCandidateCard(
                            item = item,
                            state = state,
                            approvedNewTags = ingest.approvedNewTags,
                            onToggle = { actions.toggleIngestCreate(item.id) },
                        )
                    }
                }
            }

            // Existing notes to update
            if (ingest.updates.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionLabel(
                        "${stringResource(Res.string.knowledge_ingest_updates_heading)} (${ingest.selectedUpdateCount}/${ingest.updates.size})",
                    )
                    for (item in ingest.updates) {
                        UpdateCandidateCard(
                            item = item,
                            onToggle = { actions.toggleIngestUpdate(item.id) },
                        )
                    }
                }
            }

            // New tags to approve
            if (plan.suggestedNewTags.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionLabel(stringResource(Res.string.knowledge_ingest_new_tags_heading))
                    for (tag in plan.suggestedNewTags) {
                        val approved = tag.name in ingest.approvedNewTags
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(cardShape)
                                .background(
                                    if (approved) Theme[colors][accentSoft].copy(alpha = 0.35f) else Theme[colors][surface2],
                                    cardShape,
                                )
                                .border(
                                    1.dp,
                                    if (approved) Theme[colors][accentText].copy(alpha = 0.45f) else Theme[colors][stroke],
                                    cardShape,
                                )
                                .handCursor()
                                .clickable(role = Role.Checkbox) { actions.toggleIngestNewTag(tag.name) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            UnstyledIcon(
                                if (approved) Lucide.SquareCheck else Lucide.Square,
                                contentDescription = null,
                                tint = Theme[colors][if (approved) accentText else textTertiary],
                                modifier = Modifier.padding(top = 2.dp).size(15.dp),
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    "#${tag.name}",
                                    style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.SemiBold),
                                    color = Theme[colors][if (approved) accentText else text],
                                )
                                if (tag.description.isNotBlank()) {
                                    Text(
                                        tag.description,
                                        style = Theme[typography][caption],
                                        color = Theme[colors][textSecondary],
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // External web insights
            if (plan.webInsights.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionLabel(stringResource(Res.string.knowledge_ingest_web_insights_heading))
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(cardShape)
                            .background(Theme[colors][well], cardShape)
                            .border(1.dp, Theme[colors][stroke], cardShape)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        for (insight in plan.webInsights) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    UnstyledIcon(
                                        Lucide.Globe,
                                        contentDescription = null,
                                        tint = Theme[colors][accentText],
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        insight.angle,
                                        style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.SemiBold),
                                        color = Theme[colors][text],
                                    )
                                }
                                if (insight.summary.isNotBlank()) {
                                    Text(
                                        insight.summary,
                                        style = Theme[typography][caption],
                                        color = Theme[colors][textSecondary],
                                    )
                                }
                                val webCitations = insight.citations.filter {
                                    it.url.startsWith("http://", ignoreCase = true) ||
                                        it.url.startsWith("https://", ignoreCase = true)
                                }
                                if (webCitations.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        for (cite in webCitations) {
                                            Row(
                                                Modifier
                                                    .clip(CircleShape)
                                                    .background(Theme[colors][surface2], CircleShape)
                                                    .border(1.dp, Theme[colors][stroke], CircleShape)
                                                    .handCursor()
                                                    .clickable(role = Role.Button) {
                                                        runCatching { uris.openUri(cite.url) }
                                                    }
                                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                UnstyledIcon(
                                                    Lucide.ExternalLink,
                                                    contentDescription = null,
                                                    tint = Theme[colors][accentText],
                                                    modifier = Modifier.size(11.dp),
                                                )
                                                Text(
                                                    cite.title.ifBlank { cite.url },
                                                    style = Theme[typography][caption],
                                                    color = Theme[colors][accentText],
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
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

            // Contradictions
            if (plan.contradictions.isNotEmpty()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(Theme[colors][dangerSoft].copy(alpha = 0.55f), cardShape)
                        .border(1.dp, Theme[colors][danger].copy(alpha = 0.45f), cardShape)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SectionLabel(
                        stringResource(Res.string.knowledge_ingest_contradictions_heading),
                        color = Theme[colors][danger],
                    )
                    for (item in plan.contradictions) {
                        BulletLine(item, Theme[colors][text])
                    }
                }
            }

            // Open threads
            if (plan.openThreads.isNotEmpty()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(Theme[colors][well], cardShape)
                        .border(1.dp, Theme[colors][stroke], cardShape)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SectionLabel(stringResource(Res.string.knowledge_ingest_open_threads_heading))
                    for (thread in plan.openThreads) {
                        BulletLine(thread, Theme[colors][textSecondary])
                    }
                }
            }

            // Pruned candidates (collapsible)
            if (ingest.pruned.isNotEmpty()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(Theme[colors][well], cardShape)
                        .border(1.dp, Theme[colors][stroke], cardShape)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .handCursor()
                            .clickable(role = Role.Button) { showPruned = !showPruned }
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        UnstyledIcon(
                            if (showPruned) Lucide.ChevronDown else Lucide.ChevronRight,
                            contentDescription = null,
                            tint = Theme[colors][textSecondary],
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            stringResource(Res.string.knowledge_ingest_pruned_toggle, ingest.pruned.size),
                            style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.Medium),
                            color = Theme[colors][textSecondary],
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (showPruned) {
                        for (item in ingest.pruned) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Theme[colors][surface], RoundedCornerShape(8.dp))
                                    .border(1.dp, Theme[colors][stroke], RoundedCornerShape(8.dp))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        item.title,
                                        style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.SemiBold),
                                        color = Theme[colors][text],
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        MetaPill(
                                            label = typeLabel(item.type, state.types),
                                            container = Theme[colors][surface2],
                                            content = Theme[colors][textSecondary],
                                        )
                                        if (item.failedCriterion.isNotBlank()) {
                                            MetaPill(
                                                label = item.failedCriterion,
                                                container = Theme[colors][warningSoft],
                                                content = Theme[colors][warning],
                                            )
                                        }
                                    }
                                    if (item.reason.isNotBlank()) {
                                        Text(
                                            item.reason,
                                            style = Theme[typography][caption],
                                            color = Theme[colors][textTertiary],
                                        )
                                    }
                                }
                                Button(
                                    text = stringResource(Res.string.knowledge_ingest_restore),
                                    onClick = { actions.restorePrunedCandidate(item.id) },
                                    variant = ButtonVariant.Secondary,
                                    size = ButtonSize.Small,
                                    leadingIcon = Lucide.RotateCcw,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Sticky commit footer
        IngestStickyFooter {
            val summaryText = stringResource(
                Res.string.knowledge_ingest_commit_summary,
                ingest.selectedCreateCount,
                ingest.selectedUpdateCount,
                ingest.approvedNewTags.size,
            )
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    summaryText,
                    style = Theme[typography][caption].copy(fontWeight = FontWeight.Medium),
                    color = Theme[colors][textSecondary],
                )
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        text = stringResource(Res.string.knowledge_ingest_edit_inputs),
                        onClick = actions.returnToIngestInput,
                        variant = ButtonVariant.Ghost,
                        size = ButtonSize.Small,
                    )
                    Spacer(Modifier.weight(1f))
                    Button(
                        text = stringResource(Res.string.knowledge_ingest_commit_cta),
                        onClick = actions.commitIngest,
                        enabled = ingest.canCommit,
                        size = if (split) ButtonSize.Medium else ButtonSize.Small,
                        leadingIcon = Lucide.Check,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateCandidateCard(
    item: IngestCreateCandidate,
    state: KnowledgeUiState,
    approvedNewTags: Set<String>,
    onToggle: () -> Unit,
) {
    val shape = RoundedCornerShape(Theme[radii][radiusMedium])
    val provenanceLabel = when (item.provenance.trim().lowercase()) {
        "knowledge" -> stringResource(Res.string.knowledge_ingest_provenance_knowledge)
        "web", "web_search" -> stringResource(Res.string.knowledge_ingest_provenance_web)
        "mixed", "source+web", "source_and_web" -> stringResource(Res.string.knowledge_ingest_provenance_mixed)
        else -> stringResource(Res.string.knowledge_ingest_provenance_source)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (item.selected) Theme[colors][accentSoft].copy(alpha = 0.35f) else Theme[colors][surface], shape)
            .border(1.dp, if (item.selected) Theme[colors][accentText].copy(alpha = 0.5f) else Theme[colors][stroke], shape)
            .handCursor()
            .clickable(role = Role.Checkbox, onClick = onToggle)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        UnstyledIcon(
            if (item.selected) Lucide.SquareCheck else Lucide.Square,
            contentDescription = null,
            tint = Theme[colors][if (item.selected) accentText else textTertiary],
            modifier = Modifier.padding(top = 2.dp).size(16.dp),
        )
        Column(
            Modifier.weight(1f).alpha(if (item.selected) 1f else 0.65f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                item.title,
                style = Theme[typography][body].copy(fontWeight = FontWeight.SemiBold),
                color = Theme[colors][text],
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                MetaPill(
                    label = typeLabel(item.type, state.types),
                    container = Theme[colors][accentSoft],
                    content = Theme[colors][accentText],
                )
                MetaPill(
                    label = provenanceLabel,
                    container = Theme[colors][surface2],
                    content = Theme[colors][textSecondary],
                )
                if (item.hasMermaid) {
                    Row(
                        Modifier
                            .clip(CircleShape)
                            .background(Theme[colors][surface2], CircleShape)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        UnstyledIcon(
                            Lucide.Network,
                            contentDescription = null,
                            tint = Theme[colors][accentText],
                            modifier = Modifier.size(11.dp),
                        )
                        Text(
                            stringResource(Res.string.knowledge_ingest_has_mermaid),
                            style = Theme[typography][caption],
                            color = Theme[colors][textSecondary],
                        )
                    }
                }
            }
            if (item.summary.isNotBlank()) {
                Text(
                    item.summary.trim(),
                    style = Theme[typography][bodySmall],
                    color = Theme[colors][textSecondary],
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val newTagSet = remember(item.newTags) { item.newTags.mapTo(HashSet()) { it.lowercase() } }
            val approvedLower = remember(approvedNewTags) { approvedNewTags.mapTo(HashSet()) { it.lowercase() } }
            val displayTags = remember(item.tags, item.newTags) { (item.tags + item.newTags).distinct() }
            if (displayTags.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (tag in displayTags) {
                        val isNew = tag.lowercase() in newTagSet
                        val isApproved = !isNew || tag.lowercase() in approvedLower
                        Text(
                            "#$tag",
                            style = Theme[typography][caption],
                            color = Theme[colors][if (isNew && isApproved) accentText else textTertiary],
                            modifier = Modifier.alpha(if (isApproved) 1f else 0.45f),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UpdateCandidateCard(
    item: IngestUpdateCandidate,
    onToggle: () -> Unit,
) {
    val shape = RoundedCornerShape(Theme[radii][radiusMedium])
    val bg = when {
        item.hasContradiction -> Theme[colors][dangerSoft].copy(alpha = if (item.selected) 0.5f else 0.25f)
        item.selected -> Theme[colors][accentSoft].copy(alpha = 0.35f)
        else -> Theme[colors][surface]
    }
    val strokeColor = when {
        item.hasContradiction -> Theme[colors][danger].copy(alpha = 0.6f)
        item.selected -> Theme[colors][accentText].copy(alpha = 0.5f)
        else -> Theme[colors][stroke]
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg, shape)
            .border(1.dp, strokeColor, shape)
            .handCursor()
            .clickable(role = Role.Checkbox, onClick = onToggle)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        UnstyledIcon(
            if (item.selected) Lucide.SquareCheck else Lucide.Square,
            contentDescription = null,
            tint = Theme[colors][if (item.hasContradiction) danger else if (item.selected) accentText else textTertiary],
            modifier = Modifier.padding(top = 2.dp).size(16.dp),
        )
        Column(
            Modifier.weight(1f).alpha(if (item.selected) 1f else 0.65f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    item.title.ifBlank { item.slug },
                    style = Theme[typography][body].copy(fontWeight = FontWeight.SemiBold),
                    color = Theme[colors][text],
                )
                if (item.hasContradiction) {
                    Row(
                        Modifier
                            .clip(CircleShape)
                            .background(Theme[colors][dangerSoft], CircleShape)
                            .border(1.dp, Theme[colors][danger].copy(alpha = 0.45f), CircleShape)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        UnstyledIcon(
                            Lucide.TriangleAlert,
                            contentDescription = null,
                            tint = Theme[colors][danger],
                            modifier = Modifier.size(11.dp),
                        )
                        Text(
                            stringResource(Res.string.knowledge_ingest_contradiction_badge),
                            style = Theme[typography][caption].copy(fontWeight = FontWeight.SemiBold),
                            color = Theme[colors][danger],
                        )
                    }
                }
            }
            if (item.slug.isNotBlank()) {
                Text(
                    "[[${item.slug}]]",
                    style = Theme[typography][code],
                    color = Theme[colors][textTertiary],
                )
            }
            if (item.changeSummary.isNotBlank()) {
                Text(
                    item.changeSummary.trim(),
                    style = Theme[typography][bodySmall],
                    color = Theme[colors][textSecondary],
                )
            }
            if (item.hasContradiction && item.contradictionDetail.isNotBlank()) {
                Text(
                    item.contradictionDetail.trim(),
                    style = Theme[typography][caption],
                    color = Theme[colors][danger],
                )
            }
        }
    }
}

// --- Phase 5: Done

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IngestDoneScreen(
    state: KnowledgeUiState,
    actions: KnowledgeActions,
    split: Boolean,
) {
    val result = state.ingest.result ?: IngestCommitResult()
    val allWarnings = remember(state.ingest.warnings, result.warnings) {
        (state.ingest.warnings + result.warnings).distinct()
    }
    val cardShape = RoundedCornerShape(Theme[radii][radiusMedium])
    val firstNote = result.createdNotes.firstOrNull() ?: result.updatedNotes.firstOrNull()

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScrollWithBar()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Success summary banner
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(Theme[colors][successSoft].copy(alpha = 0.6f), cardShape)
                    .border(1.dp, Theme[colors][success].copy(alpha = 0.45f), cardShape)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    UnstyledIcon(
                        Lucide.CircleCheck,
                        contentDescription = null,
                        tint = Theme[colors][success],
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        result.sourceTitle.ifBlank { stringResource(Res.string.knowledge_ingest_done_title) },
                        style = Theme[typography][heading],
                        color = Theme[colors][text],
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    stringResource(
                        Res.string.knowledge_ingest_done_summary,
                        result.sourceId.ifBlank { "-" },
                        result.createdNotes.size,
                        result.updatedNotes.size,
                    ),
                    style = Theme[typography][bodySmall],
                    color = Theme[colors][textSecondary],
                )
                if (result.createdTags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        for (tag in result.createdTags) {
                            MetaPill(
                                label = "#$tag",
                                container = Theme[colors][surface],
                                content = Theme[colors][accentText],
                            )
                        }
                    }
                }
            }

            if (allWarnings.isNotEmpty()) {
                IngestWarningsCard(allWarnings)
            }

            if (result.createdNotes.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionLabel(stringResource(Res.string.knowledge_ingest_created_notes))
                    for (note in result.createdNotes) {
                        DoneNoteRow(note = note, state = state, onOpen = { actions.openNote(note.slug, note) })
                    }
                }
            }

            if (result.updatedNotes.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionLabel(stringResource(Res.string.knowledge_ingest_updated_notes))
                    for (note in result.updatedNotes) {
                        DoneNoteRow(note = note, state = state, onOpen = { actions.openNote(note.slug, note) })
                    }
                }
            }
        }

        IngestStickyFooter {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    text = stringResource(Res.string.knowledge_ingest_another),
                    onClick = actions.resetIngestForNew,
                    variant = ButtonVariant.Secondary,
                    size = if (split) ButtonSize.Medium else ButtonSize.Small,
                )
                Spacer(Modifier.weight(1f))
                if (firstNote != null) {
                    Button(
                        text = stringResource(Res.string.knowledge_ingest_open_note),
                        onClick = { actions.openNote(firstNote.slug, firstNote) },
                        size = if (split) ButtonSize.Medium else ButtonSize.Small,
                        leadingIcon = Lucide.BookOpen,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DoneNoteRow(
    note: NoteSummary,
    state: KnowledgeUiState,
    onOpen: () -> Unit,
) {
    val shape = RoundedCornerShape(Theme[radii][radiusMedium])
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Theme[colors][surface], shape)
            .border(1.dp, Theme[colors][stroke], shape)
            .handCursor()
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                note.title.ifBlank { note.slug },
                style = Theme[typography][body].copy(fontWeight = FontWeight.SemiBold),
                color = Theme[colors][text],
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                MetaPill(
                    label = typeLabel(note.type, state.types),
                    container = Theme[colors][accentSoft],
                    content = Theme[colors][accentText],
                )
                for (tag in note.tags.take(4)) {
                    Text(
                        "#$tag",
                        style = Theme[typography][caption],
                        color = Theme[colors][textTertiary],
                    )
                }
            }
        }
        Text(
            stringResource(Res.string.knowledge_ingest_open_note),
            style = Theme[typography][caption].copy(fontWeight = FontWeight.SemiBold),
            color = Theme[colors][accentText],
        )
    }
}

// --- Shared helpers

@Composable
private fun IngestStickyFooter(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Theme[colors][surface]),
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Theme[colors][stroke]))
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            content()
        }
    }
}

@Composable
private fun IngestErrorCard(reason: String) {
    val lead = stringResource(Res.string.knowledge_ingest_failed)
    val message = if (reason.isNotBlank()) {
        stringResource(Res.string.knowledge_error_reason, lead, reason)
    } else {
        lead
    }
    IngestNoticeCard(
        icon = Lucide.CircleAlert,
        tint = Theme[colors][danger],
        background = Theme[colors][dangerSoft].copy(alpha = 0.6f),
        border = Theme[colors][danger].copy(alpha = 0.45f),
        message = message,
    )
}

@Composable
private fun IngestWarningsCard(warnings: List<String>) {
    val shape = RoundedCornerShape(Theme[radii][radiusMedium])
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Theme[colors][warningSoft].copy(alpha = 0.55f), shape)
            .border(1.dp, Theme[colors][warning].copy(alpha = 0.45f), shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            UnstyledIcon(
                Lucide.TriangleAlert,
                contentDescription = null,
                tint = Theme[colors][warning],
                modifier = Modifier.size(14.dp),
            )
            SectionLabel(
                stringResource(Res.string.knowledge_ingest_warnings),
                color = Theme[colors][warning],
            )
        }
        for (warningText in warnings) {
            BulletLine(warningText, Theme[colors][text])
        }
    }
}

@Composable
private fun IngestNoticeCard(
    icon: ImageVector,
    tint: Color,
    background: Color,
    border: Color,
    message: String,
    action: (@Composable () -> Unit)? = null,
) {
    val shape = RoundedCornerShape(Theme[radii][radiusMedium])
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background, shape)
            .border(1.dp, border, shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            UnstyledIcon(
                icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.padding(top = 2.dp).size(16.dp),
            )
            Text(
                message,
                style = Theme[typography][bodySmall],
                color = Theme[colors][text],
                modifier = Modifier.weight(1f),
            )
        }
        if (action != null) {
            action()
        }
    }
}

@Composable
private fun MetaPill(label: String, container: Color, content: Color) {
    Text(
        label,
        style = Theme[typography][caption].copy(fontWeight = FontWeight.Medium),
        color = content,
        maxLines = 1,
        modifier = Modifier
            .clip(CircleShape)
            .background(container, CircleShape)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

@Composable
private fun BulletLine(textValue: String, color: Color) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text("•", style = Theme[typography][bodySmall], color = Theme[colors][textTertiary])
        Text(
            textValue,
            style = Theme[typography][bodySmall],
            color = color,
            modifier = Modifier.weight(1f),
        )
    }
}

private fun urlKindBadge(url: String): String {
    val lower = url.lowercase()
    return when {
        "youtube.com/" in lower || "youtu.be/" in lower -> "YouTube"
        lower.substringBefore('?').substringBefore('#').endsWith(".pdf") -> "PDF"
        else -> "Web"
    }
}

private fun formatByteSize(bytes: Long): String {
    if (bytes < 1_024L) return "$bytes B"
    if (bytes < 1_024L * 1_024L) {
        val tenths = (bytes * 10L + 512L) / 1_024L
        return if (tenths % 10L == 0L) "${tenths / 10L} KB" else "${tenths / 10L}.${tenths % 10L} KB"
    }
    val tenths = (bytes * 10L + 524_288L) / (1_024L * 1_024L)
    return if (tenths % 10L == 0L) "${tenths / 10L} MB" else "${tenths / 10L}.${tenths % 10L} MB"
}
