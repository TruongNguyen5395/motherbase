package dev.hermeskotlin.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.CornerDownRight
import com.composables.icons.lucide.ExternalLink
import com.composables.icons.lucide.FileText
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MessageCircle
import com.composables.icons.lucide.Pencil
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.RefreshCw
import com.composables.icons.lucide.Sparkles
import com.composables.icons.lucide.X
import com.composeunstyled.Text
import com.composeunstyled.UnstyledButton
import com.composeunstyled.UnstyledIcon
import com.composeunstyled.theme.Theme
import dev.hermeskotlin.core.chat.InlineActionLink
import dev.hermeskotlin.core.chat.InlineProposal
import dev.hermeskotlin.core.chat.ThreadBackRef
import dev.hermeskotlin.core.chat.parseInlineActionLink
import dev.hermeskotlin.designsystem.accentSoft
import dev.hermeskotlin.designsystem.accentText
import dev.hermeskotlin.designsystem.background
import dev.hermeskotlin.designsystem.bodySmall
import dev.hermeskotlin.designsystem.caption
import dev.hermeskotlin.designsystem.colors
import dev.hermeskotlin.designsystem.components.Button
import dev.hermeskotlin.designsystem.components.ButtonSize
import dev.hermeskotlin.designsystem.components.ButtonVariant
import dev.hermeskotlin.designsystem.components.Chip
import dev.hermeskotlin.designsystem.components.IconButton
import dev.hermeskotlin.designsystem.components.InlineLinkKind
import dev.hermeskotlin.designsystem.components.InlineLinkMeta
import dev.hermeskotlin.designsystem.components.InlineLinkStatus
import dev.hermeskotlin.designsystem.components.Spinner
import dev.hermeskotlin.designsystem.components.TextField
import dev.hermeskotlin.designsystem.components.handCursor
import dev.hermeskotlin.designsystem.danger
import dev.hermeskotlin.designsystem.dangerSoft
import dev.hermeskotlin.designsystem.eyebrow
import dev.hermeskotlin.designsystem.heading as headingStyle
import dev.hermeskotlin.designsystem.radii
import dev.hermeskotlin.designsystem.radiusFull
import dev.hermeskotlin.designsystem.radiusMedium
import dev.hermeskotlin.designsystem.radiusSmall
import dev.hermeskotlin.designsystem.rememberHoverIndication
import dev.hermeskotlin.designsystem.stroke
import dev.hermeskotlin.designsystem.success
import dev.hermeskotlin.designsystem.successSoft
import dev.hermeskotlin.designsystem.surface
import dev.hermeskotlin.designsystem.surface2
import dev.hermeskotlin.designsystem.text as textColor
import dev.hermeskotlin.designsystem.textMuted
import dev.hermeskotlin.designsystem.textSecondary
import dev.hermeskotlin.designsystem.textTertiary
import dev.hermeskotlin.designsystem.title
import dev.hermeskotlin.designsystem.typography
import dev.hermeskotlin.designsystem.warning
import dev.hermeskotlin.designsystem.warningSoft
import dev.hermeskotlin.designsystem.well
import dev.hermeskotlin.ui.clearOfWindowControls
import dev.hermeskotlin.ui.resources.Res
import dev.hermeskotlin.ui.resources.chat_close
import dev.hermeskotlin.ui.resources.inline_proposal_artifacts_label
import dev.hermeskotlin.ui.resources.inline_proposal_brief_label
import dev.hermeskotlin.ui.resources.inline_proposal_brief_placeholder
import dev.hermeskotlin.ui.resources.inline_proposal_cancel_edit
import dev.hermeskotlin.ui.resources.inline_proposal_dismiss
import dev.hermeskotlin.ui.resources.inline_proposal_edit_brief
import dev.hermeskotlin.ui.resources.inline_proposal_graduation_enable
import dev.hermeskotlin.ui.resources.inline_proposal_graduation_keep_asking
import dev.hermeskotlin.ui.resources.inline_proposal_graduation_prompt
import dev.hermeskotlin.ui.resources.inline_proposal_loading
import dev.hermeskotlin.ui.resources.inline_proposal_not_found
import dev.hermeskotlin.ui.resources.inline_proposal_open_thread
import dev.hermeskotlin.ui.resources.inline_proposal_panel_title
import dev.hermeskotlin.ui.resources.inline_proposal_profile_label
import dev.hermeskotlin.ui.resources.inline_proposal_rerun
import dev.hermeskotlin.ui.resources.inline_proposal_result_label
import dev.hermeskotlin.ui.resources.inline_proposal_run_now
import dev.hermeskotlin.ui.resources.inline_proposal_status_dismissed
import dev.hermeskotlin.ui.resources.inline_proposal_status_done
import dev.hermeskotlin.ui.resources.inline_proposal_status_error
import dev.hermeskotlin.ui.resources.inline_proposal_status_needs_input
import dev.hermeskotlin.ui.resources.inline_proposal_status_proposed
import dev.hermeskotlin.ui.resources.inline_proposal_status_running
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Maps a server proposal status string to the live inline status dot rendered inside Markdown prose. */
internal fun inlineLinkStatusOf(status: String?): InlineLinkStatus = when (status) {
    InlineProposal.STATUS_RUNNING -> InlineLinkStatus.Running
    InlineProposal.STATUS_NEEDS_INPUT -> InlineLinkStatus.NeedsInput
    InlineProposal.STATUS_DONE -> InlineLinkStatus.Done
    InlineProposal.STATUS_ERROR -> InlineLinkStatus.Error
    else -> InlineLinkStatus.None
}

/** Resolves inline icon + live status dot metadata for `mb://...` and `file://...` links. */
internal fun resolveInlineLinkMeta(
    uri: String,
    statuses: Map<String, InlineProposal>,
): InlineLinkMeta? = when (val parsed = parseInlineActionLink(uri)) {
    is InlineActionLink.Proposal -> InlineLinkMeta(
        kind = InlineLinkKind.Proposal,
        status = inlineLinkStatusOf(statuses[parsed.id]?.status),
    )
    is InlineActionLink.Session -> InlineLinkMeta(kind = InlineLinkKind.Session)
    is InlineActionLink.Artifact -> InlineLinkMeta(kind = InlineLinkKind.Artifact)
    null -> if (uri.startsWith("file://", ignoreCase = true)) {
        InlineLinkMeta(kind = InlineLinkKind.Artifact)
    } else {
        null
    }
}

/** Ambient state & callbacks connecting inline proposal links, back-ref headers, and mobile quick cards inside chat. */
@Immutable
internal data class InlineProposalHost(
    val statuses: Map<String, InlineProposal> = emptyMap(),
    val busyIds: Set<String> = emptySet(),
    val mobileExpanded: Pair<String, String>? = null,
    val resolvedGraduationPatterns: Set<String> = emptySet(),
    val graduationBusyPatterns: Set<String> = emptySet(),
    val onActionLink: (messageKey: String?, uri: String) -> Unit = { _, _ -> },
    val onOpenBackRef: (messageKey: String, ref: ThreadBackRef) -> Unit = { _, _ -> },
    val onOpenThread: (sessionId: String, title: String, profile: String?) -> Unit = { _, _, _ -> },
    val onOpenArtifact: (String) -> Unit = {},
    val onTrigger: (id: String) -> Unit = {},
    val onDismiss: (id: String) -> Unit = {},
    val onCloseMobileCard: () -> Unit = {},
    val onGraduationDecision: (patternKey: String, autoRun: Boolean) -> Unit = { _, _ -> },
)

internal val LocalInlineProposals = compositionLocalOf<InlineProposalHost?> { null }

private fun statusStringRes(status: String): StringResource = when (status) {
    InlineProposal.STATUS_RUNNING -> Res.string.inline_proposal_status_running
    InlineProposal.STATUS_NEEDS_INPUT -> Res.string.inline_proposal_status_needs_input
    InlineProposal.STATUS_DONE -> Res.string.inline_proposal_status_done
    InlineProposal.STATUS_ERROR -> Res.string.inline_proposal_status_error
    InlineProposal.STATUS_DISMISSED -> Res.string.inline_proposal_status_dismissed
    else -> Res.string.inline_proposal_status_proposed
}

@Composable
private fun statusColors(status: String): Pair<Color, Color> = when (status) {
    InlineProposal.STATUS_RUNNING -> Theme[colors][accentText] to Theme[colors][accentSoft]
    InlineProposal.STATUS_NEEDS_INPUT -> Theme[colors][warning] to Theme[colors][warningSoft]
    InlineProposal.STATUS_DONE -> Theme[colors][success] to Theme[colors][successSoft]
    InlineProposal.STATUS_ERROR -> Theme[colors][danger] to Theme[colors][dangerSoft]
    else -> Theme[colors][textSecondary] to Theme[colors][surface2]
}

/**
 * Clickable back-reference header drawn above an assistant message delivered back from a background task
 * (`↪ 💬 Title · Needs input / Done / Running`).
 */
@Composable
internal fun ThreadBackRefHeader(
    ref: ThreadBackRef,
    liveStatus: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val effectiveStatus = liveStatus?.takeIf { it.isNotBlank() } ?: ref.status
    val (statusFg, _) = statusColors(effectiveStatus)
    val label = ref.title.ifBlank { ref.proposalId.ifBlank { ref.sessionId } }
    val statusText = stringResource(statusStringRes(effectiveStatus))
    val tagKey = ref.proposalId.ifBlank { ref.sessionId.ifBlank { "ref" } }

    UnstyledButton(
        onClick = onClick,
        modifier = modifier
            .testTag("thread_backref_$tagKey")
            .clip(RoundedCornerShape(Theme[radii][radiusSmall]))
            .handCursor(),
        indication = rememberHoverIndication(Theme[colors][textSecondary]),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 3.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            UnstyledIcon(
                Lucide.CornerDownRight,
                contentDescription = null,
                tint = Theme[colors][textTertiary],
                modifier = Modifier.size(12.dp),
            )
            UnstyledIcon(
                Lucide.MessageCircle,
                contentDescription = null,
                tint = Theme[colors][textSecondary],
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = label,
                style = Theme[typography][caption].copy(fontWeight = FontWeight.Medium),
                color = Theme[colors][textSecondary],
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Text(
                text = "·",
                style = Theme[typography][caption],
                color = Theme[colors][textMuted],
            )
            Text(
                text = statusText,
                style = Theme[typography][caption].copy(fontWeight = FontWeight.Medium),
                color = statusFg,
                maxLines = 1,
            )
        }
    }
}

/**
 * Compact 1-line Approval Graduation offer displayed under a back-reference reply after 3 consecutive
 * untweaked runs on the same [patternKey].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GraduationOfferStrip(
    patternKey: String,
    busy: Boolean = false,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(Theme[radii][radiusMedium])
    Column(
        modifier = modifier
            .testTag("graduation_offer_$patternKey")
            .fillMaxWidth()
            .clip(shape)
            .background(Theme[colors][surface])
            .border(1.dp, Theme[colors][stroke], shape)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            UnstyledIcon(
                Lucide.Sparkles,
                contentDescription = null,
                tint = Theme[colors][accentText],
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = stringResource(Res.string.inline_proposal_graduation_prompt),
                style = Theme[typography][caption],
                color = Theme[colors][textSecondary],
                modifier = Modifier.weight(1f),
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Button(
                text = stringResource(Res.string.inline_proposal_graduation_enable),
                onClick = onAccept,
                variant = ButtonVariant.Secondary,
                size = ButtonSize.Small,
                enabled = !busy,
                loading = busy,
            )
            Button(
                text = stringResource(Res.string.inline_proposal_graduation_keep_asking),
                onClick = onDecline,
                variant = ButtonVariant.Ghost,
                size = ButtonSize.Small,
                enabled = !busy,
            )
        }
    }
}

/**
 * Desktop Right Rail inspector for an inline proposal: displays live status, result summary, generated
 * artifacts, editable brief/profile before re-run, and direct jump into the linked background thread.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InlineProposalQuickRail(
    proposal: InlineProposal?,
    loading: Boolean,
    busy: Boolean,
    availableProfiles: List<String>,
    onOpenThread: (sessionId: String, title: String, profile: String?) -> Unit,
    onOpenArtifact: (String) -> Unit,
    onTrigger: (brief: String?, targetProfile: String?) -> Unit,
    onDismiss: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .testTag("inline_proposal_rail")
            .fillMaxSize()
            .background(Theme[colors][background])
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Row(
            Modifier.fillMaxWidth().clearOfWindowControls().padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            UnstyledIcon(
                Lucide.MessageCircle,
                contentDescription = null,
                tint = Theme[colors][textSecondary],
                modifier = Modifier.size(18.dp),
            )
            Text(
                stringResource(Res.string.inline_proposal_panel_title),
                style = Theme[typography][title].copy(fontWeight = FontWeight.SemiBold),
                color = Theme[colors][textColor],
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            proposal?.let { ProposalStatusPill(it.status) }
            IconButton(Lucide.X, contentDescription = stringResource(Res.string.chat_close), onClick = onClose, tint = Theme[colors][textSecondary])
        }

        if (loading && proposal == null) {
            Box(Modifier.fillMaxWidth().weight(1f).padding(24.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Spinner(Modifier.size(20.dp))
                    Text(
                        stringResource(Res.string.inline_proposal_loading),
                        style = Theme[typography][caption],
                        color = Theme[colors][textTertiary],
                        textAlign = TextAlign.Center,
                    )
                }
            }
            return@Column
        }

        if (proposal == null) {
            Box(Modifier.fillMaxWidth().weight(1f).padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(Res.string.inline_proposal_not_found),
                    style = Theme[typography][bodySmall],
                    color = Theme[colors][textSecondary],
                    textAlign = TextAlign.Center,
                )
            }
            return@Column
        }

        var editing by remember(proposal.id) { mutableStateOf(false) }
        val briefState = rememberTextFieldState(initialText = proposal.brief)
        var selectedProfile by remember(proposal.id, proposal.targetProfile) {
            mutableStateOf(proposal.targetProfile.ifBlank { "default" })
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = proposal.title,
                    style = Theme[typography][headingStyle].copy(fontWeight = FontWeight.SemiBold),
                    color = Theme[colors][textColor],
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "@${proposal.targetProfile.ifBlank { "default" }}",
                        style = Theme[typography][caption],
                        color = Theme[colors][textTertiary],
                    )
                    if (proposal.isRunning) {
                        Spinner(Modifier.size(12.dp))
                    }
                }
            }

            if (proposal.summary.isNotBlank()) {
                Text(
                    text = proposal.summary,
                    style = Theme[typography][bodySmall],
                    color = Theme[colors][textSecondary],
                )
            }

            if (proposal.resultSummary.isNotBlank()) {
                val cardShape = RoundedCornerShape(Theme[radii][radiusMedium])
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(Theme[colors][surface])
                        .border(1.dp, Theme[colors][stroke], cardShape)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(Res.string.inline_proposal_result_label).uppercase(),
                        style = Theme[typography][eyebrow],
                        color = Theme[colors][textTertiary],
                    )
                    Text(
                        text = proposal.resultSummary,
                        style = Theme[typography][bodySmall],
                        color = Theme[colors][textColor],
                    )
                }
            }

            if (proposal.artifactPaths.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(Res.string.inline_proposal_artifacts_label).uppercase(),
                        style = Theme[typography][eyebrow],
                        color = Theme[colors][textTertiary],
                    )
                    proposal.artifactPaths.forEach { path ->
                        ArtifactLinkRow(path = path, onClick = { onOpenArtifact(path) })
                    }
                }
            }

            if (editing) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextField(
                        state = briefState,
                        label = stringResource(Res.string.inline_proposal_brief_label),
                        placeholder = stringResource(Res.string.inline_proposal_brief_placeholder),
                        singleLine = false,
                        maxLines = 6,
                        enabled = !busy,
                    )
                    val profiles = remember(availableProfiles, selectedProfile) {
                        (availableProfiles + selectedProfile).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                    }
                    if (profiles.size > 1) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = stringResource(Res.string.inline_proposal_profile_label).uppercase(),
                                style = Theme[typography][eyebrow],
                                color = Theme[colors][textTertiary],
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                profiles.forEach { prof ->
                                    Chip(
                                        text = prof,
                                        selected = prof == selectedProfile,
                                        onClick = { selectedProfile = prof },
                                    )
                                }
                            }
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Button(
                            text = stringResource(
                                if (proposal.isProposed) Res.string.inline_proposal_run_now else Res.string.inline_proposal_rerun,
                            ),
                            onClick = {
                                editing = false
                                onTrigger(briefState.text.toString(), selectedProfile)
                            },
                            variant = ButtonVariant.Primary,
                            size = ButtonSize.Small,
                            leadingIcon = Lucide.Play,
                            enabled = !busy,
                            loading = busy,
                        )
                        Button(
                            text = stringResource(Res.string.inline_proposal_cancel_edit),
                            onClick = { editing = false },
                            variant = ButtonVariant.Ghost,
                            size = ButtonSize.Small,
                            enabled = !busy,
                        )
                    }
                }
            } else if (proposal.brief.isNotBlank()) {
                val wellShape = RoundedCornerShape(Theme[radii][radiusMedium])
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(wellShape)
                        .background(Theme[colors][well])
                        .border(1.dp, Theme[colors][stroke], wellShape)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(Res.string.inline_proposal_brief_label).uppercase(),
                        style = Theme[typography][eyebrow],
                        color = Theme[colors][textTertiary],
                    )
                    Text(
                        text = proposal.brief,
                        style = Theme[typography][caption],
                        color = Theme[colors][textSecondary],
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            if (!editing) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (proposal.linkedSessionId.isNotBlank()) {
                        Button(
                            text = stringResource(Res.string.inline_proposal_open_thread),
                            onClick = {
                                onOpenThread(
                                    proposal.linkedSessionId,
                                    proposal.title,
                                    proposal.targetProfile.takeUnless { it.equals("default", ignoreCase = true) },
                                )
                            },
                            variant = ButtonVariant.Primary,
                            size = ButtonSize.Small,
                            leadingIcon = Lucide.ExternalLink,
                        )
                    }
                    if (proposal.isProposed || proposal.isError || proposal.isDone) {
                        Button(
                            text = stringResource(
                                if (proposal.isProposed) Res.string.inline_proposal_run_now else Res.string.inline_proposal_rerun,
                            ),
                            onClick = { onTrigger(null, null) },
                            variant = if (proposal.linkedSessionId.isBlank()) ButtonVariant.Primary else ButtonVariant.Secondary,
                            size = ButtonSize.Small,
                            leadingIcon = if (proposal.isProposed) Lucide.Play else Lucide.RefreshCw,
                            enabled = !busy,
                            loading = busy,
                        )
                    }
                    if (!proposal.isRunning && proposal.brief.isNotBlank()) {
                        Button(
                            text = stringResource(Res.string.inline_proposal_edit_brief),
                            onClick = { editing = true },
                            variant = ButtonVariant.Outline,
                            size = ButtonSize.Small,
                            leadingIcon = Lucide.Pencil,
                            enabled = !busy,
                        )
                    }
                    if (!proposal.isRunning && !proposal.isDone && proposal.status != InlineProposal.STATUS_DISMISSED) {
                        Button(
                            text = stringResource(Res.string.inline_proposal_dismiss),
                            onClick = onDismiss,
                            variant = ButtonVariant.Ghost,
                            size = ButtonSize.Small,
                            enabled = !busy,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Compact Mobile inline card expanded directly beneath an assistant message bubble (no bottom sheet)
 * when the user taps an inline proposal link in that message. Designed to fit cleanly at `360dp`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InlineProposalMobileCard(
    proposal: InlineProposal,
    busy: Boolean,
    onOpenThread: (sessionId: String, title: String, profile: String?) -> Unit,
    onOpenArtifact: (String) -> Unit,
    onTrigger: () -> Unit,
    onDismiss: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(Theme[radii][radiusMedium])
    val (statusFg, _) = statusColors(proposal.status)

    Column(
        modifier = modifier
            .testTag("inline_proposal_mobile_card_${proposal.id}")
            .fillMaxWidth()
            .clip(shape)
            .background(Theme[colors][surface])
            .border(1.dp, Theme[colors][stroke], shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(7.dp).background(statusFg, CircleShape))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = proposal.title,
                    style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.SemiBold),
                    color = Theme[colors][textColor],
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${stringResource(statusStringRes(proposal.status))} · @${proposal.targetProfile.ifBlank { "default" }}",
                    style = Theme[typography][caption],
                    color = statusFg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                Lucide.X,
                contentDescription = stringResource(Res.string.chat_close),
                onClick = onClose,
                tint = Theme[colors][textTertiary],
            )
        }

        val snippet = proposal.resultSummary.ifBlank { proposal.summary }
        if (snippet.isNotBlank()) {
            Text(
                text = snippet,
                style = Theme[typography][bodySmall],
                color = Theme[colors][textSecondary],
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (proposal.artifactPaths.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                proposal.artifactPaths.forEach { path ->
                    val name = path.substringAfterLast('/').ifBlank { path }
                    val pillShape = RoundedCornerShape(Theme[radii][radiusFull])
                    Row(
                        Modifier
                            .clip(pillShape)
                            .background(Theme[colors][surface2])
                            .border(1.dp, Theme[colors][stroke], pillShape)
                            .clickable(role = Role.Button) { onOpenArtifact(path) }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        UnstyledIcon(
                            Lucide.FileText,
                            contentDescription = null,
                            tint = Theme[colors][accentText],
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = name,
                            style = Theme[typography][caption],
                            color = Theme[colors][accentText],
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (proposal.linkedSessionId.isNotBlank()) {
                Button(
                    text = stringResource(Res.string.inline_proposal_open_thread),
                    onClick = {
                        onOpenThread(
                            proposal.linkedSessionId,
                            proposal.title,
                            proposal.targetProfile.takeUnless { it.equals("default", ignoreCase = true) },
                        )
                    },
                    variant = ButtonVariant.Primary,
                    size = ButtonSize.Small,
                    leadingIcon = Lucide.ExternalLink,
                )
            }
            if (proposal.isProposed || proposal.isError) {
                Button(
                    text = stringResource(Res.string.inline_proposal_run_now),
                    onClick = onTrigger,
                    variant = if (proposal.linkedSessionId.isBlank()) ButtonVariant.Primary else ButtonVariant.Secondary,
                    size = ButtonSize.Small,
                    leadingIcon = Lucide.Play,
                    enabled = !busy,
                    loading = busy,
                )
            }
            if (proposal.isProposed) {
                Button(
                    text = stringResource(Res.string.inline_proposal_dismiss),
                    onClick = onDismiss,
                    variant = ButtonVariant.Ghost,
                    size = ButtonSize.Small,
                    enabled = !busy,
                )
            }
        }
    }
}

@Composable
private fun ProposalStatusPill(status: String) {
    val (fg, bg) = statusColors(status)
    Row(
        Modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(Modifier.size(6.dp).background(fg, CircleShape))
        Text(
            text = stringResource(statusStringRes(status)),
            style = Theme[typography][caption].copy(fontWeight = FontWeight.Medium),
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
private fun ArtifactLinkRow(path: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Theme[radii][radiusSmall])
    val name = path.substringAfterLast('/').ifBlank { path }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Theme[colors][surface])
            .border(1.dp, Theme[colors][stroke], shape)
            .handCursor()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        UnstyledIcon(
            Lucide.FileText,
            contentDescription = null,
            tint = Theme[colors][accentText],
            modifier = Modifier.size(15.dp),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = name,
                style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.Medium),
                color = Theme[colors][textColor],
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = path,
                style = Theme[typography][caption],
                color = Theme[colors][textTertiary],
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
