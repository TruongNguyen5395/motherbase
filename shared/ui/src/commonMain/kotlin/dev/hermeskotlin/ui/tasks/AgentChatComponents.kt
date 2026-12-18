package dev.hermeskotlin.ui.tasks

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.ExternalLink
import com.composables.icons.lucide.GitBranch
import com.composables.icons.lucide.Info
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MessageSquare
import com.composables.icons.lucide.RefreshCw
import com.composables.icons.lucide.Sparkles
import com.composeunstyled.Text
import com.composeunstyled.UnstyledIcon
import com.composeunstyled.theme.Theme
import dev.hermeskotlin.core.bots.Bot
import dev.hermeskotlin.core.calendar.ScheduleProposal
import dev.hermeskotlin.core.calendar.UpdateProposalRequest
import dev.hermeskotlin.core.chat.ChatState
import dev.hermeskotlin.core.chat.INTERACTIVE_REPLY_TOOLS
import dev.hermeskotlin.core.chat.MESSAGE_AGENT_TOOL
import dev.hermeskotlin.core.chat.OutgoingAttachment
import dev.hermeskotlin.core.chat.Subagent
import dev.hermeskotlin.core.chat.asMedia
import dev.hermeskotlin.core.chat.extractReplyMedia
import dev.hermeskotlin.core.chat.linkFileUris
import dev.hermeskotlin.core.gateway.GatewayUrl
import dev.hermeskotlin.core.pet.PetSprite
import dev.hermeskotlin.core.pet.PetState
import dev.hermeskotlin.core.tasks.TaskChannel
import dev.hermeskotlin.designsystem.accent
import dev.hermeskotlin.designsystem.accentText
import dev.hermeskotlin.designsystem.body
import dev.hermeskotlin.designsystem.bodySmall
import dev.hermeskotlin.designsystem.caption
import dev.hermeskotlin.designsystem.colors
import dev.hermeskotlin.designsystem.components.Button
import dev.hermeskotlin.designsystem.components.ButtonVariant
import dev.hermeskotlin.designsystem.components.CopyButton
import dev.hermeskotlin.designsystem.components.Dialog
import dev.hermeskotlin.designsystem.components.IconButton
import dev.hermeskotlin.designsystem.components.LocalFileLinks
import dev.hermeskotlin.designsystem.components.MarkdownText
import dev.hermeskotlin.designsystem.components.MinTouchTarget
import dev.hermeskotlin.designsystem.components.Spinner
import dev.hermeskotlin.designsystem.components.glow
import dev.hermeskotlin.designsystem.components.handCursor
import dev.hermeskotlin.designsystem.components.scrollbar
import dev.hermeskotlin.designsystem.danger
import dev.hermeskotlin.designsystem.eyebrow
import dev.hermeskotlin.designsystem.label as labelStyle
import dev.hermeskotlin.designsystem.onUserBubble
import dev.hermeskotlin.designsystem.radii
import dev.hermeskotlin.designsystem.radiusLarge
import dev.hermeskotlin.designsystem.radiusXLarge
import dev.hermeskotlin.designsystem.sidebar as sidebarColor
import dev.hermeskotlin.designsystem.stroke
import dev.hermeskotlin.designsystem.strokeStrong
import dev.hermeskotlin.designsystem.surface
import dev.hermeskotlin.designsystem.surface2
import dev.hermeskotlin.designsystem.surface3
import dev.hermeskotlin.designsystem.text as textColor
import dev.hermeskotlin.designsystem.textMuted
import dev.hermeskotlin.designsystem.textSecondary
import dev.hermeskotlin.designsystem.textTertiary
import dev.hermeskotlin.designsystem.typography
import dev.hermeskotlin.designsystem.userBubble
import dev.hermeskotlin.designsystem.warning
import dev.hermeskotlin.ui.CopyableOnDesktop
import dev.hermeskotlin.ui.LocalAppSettings
import dev.hermeskotlin.ui.bots.BotAvatar
import dev.hermeskotlin.ui.bots.BotFaces
import dev.hermeskotlin.ui.bots.LocalBotFaces
import dev.hermeskotlin.ui.chat.AttachButton
import dev.hermeskotlin.ui.chat.AttachmentPicker
import dev.hermeskotlin.ui.chat.ComposerKey
import dev.hermeskotlin.ui.chat.ComposerTextInput
import dev.hermeskotlin.ui.chat.ComposerTray
import dev.hermeskotlin.ui.chat.DelegationCard
import dev.hermeskotlin.ui.chat.DictationButton
import dev.hermeskotlin.ui.chat.DockShadow
import dev.hermeskotlin.ui.chat.FileProblem
import dev.hermeskotlin.ui.chat.LiveSteps
import dev.hermeskotlin.ui.chat.LocalMediaLoader
import dev.hermeskotlin.ui.chat.LocalMediaStreamer
import dev.hermeskotlin.ui.chat.LocalModelPillBounds
import dev.hermeskotlin.ui.chat.LocalOpenImage
import dev.hermeskotlin.ui.chat.LocalSubagents
import dev.hermeskotlin.ui.chat.LocalWidgetFiles
import dev.hermeskotlin.ui.chat.MediaByteSink
import dev.hermeskotlin.ui.chat.MediaProgress
import dev.hermeskotlin.ui.chat.MessageTimeLabel
import dev.hermeskotlin.ui.chat.MessagedLine
import dev.hermeskotlin.ui.chat.ModelPickerState
import dev.hermeskotlin.ui.chat.ModelPill
import dev.hermeskotlin.ui.chat.ModelSelection
import dev.hermeskotlin.ui.chat.Reasoning
import dev.hermeskotlin.ui.chat.ReplyInteractionCard
import dev.hermeskotlin.ui.chat.ReplyMediaList
import dev.hermeskotlin.ui.chat.SendButton
import dev.hermeskotlin.ui.chat.SendIcon
import dev.hermeskotlin.ui.chat.SentAttachments
import dev.hermeskotlin.ui.chat.Snug
import dev.hermeskotlin.ui.chat.SubagentContext
import dev.hermeskotlin.ui.chat.Tools
import dev.hermeskotlin.ui.chat.TranscriptEventRow
import dev.hermeskotlin.ui.chat.ViewerImage
import dev.hermeskotlin.ui.chat.bubbleGlow
import dev.hermeskotlin.ui.chat.composerKey
import dev.hermeskotlin.ui.chat.fileDrop
import dev.hermeskotlin.ui.chat.isPasteKey
import dev.hermeskotlin.ui.chat.userBubbleShape
import dev.hermeskotlin.ui.enterSends
import dev.hermeskotlin.ui.hasVoice
import dev.hermeskotlin.ui.imeVisible
import dev.hermeskotlin.ui.isDesktop
import dev.hermeskotlin.ui.pet.PetAvatar
import dev.hermeskotlin.ui.resources.Res
import dev.hermeskotlin.ui.resources.chat_branch
import dev.hermeskotlin.ui.resources.chat_branch_here
import dev.hermeskotlin.ui.resources.chat_change_branch_message
import dev.hermeskotlin.ui.resources.chat_change_branch_title
import dev.hermeskotlin.ui.resources.chat_change_model
import dev.hermeskotlin.ui.resources.chat_change_regenerate_message
import dev.hermeskotlin.ui.resources.chat_change_regenerate_title
import dev.hermeskotlin.ui.resources.chat_model_title
import dev.hermeskotlin.ui.resources.chat_regenerate
import dev.hermeskotlin.ui.resources.chat_thinking
import dev.hermeskotlin.ui.resources.common_cancel
import dev.hermeskotlin.ui.resources.tasks_chat_empty
import dev.hermeskotlin.ui.resources.tasks_chat_log
import dev.hermeskotlin.ui.resources.tasks_no_channel
import dev.hermeskotlin.ui.resources.tasks_open_fullscreen
import dev.hermeskotlin.ui.resources.tasks_quick_steer_hint
import dev.hermeskotlin.ui.voice.DictationState
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Floating circular bot/pet launcher button used by Dispatch Coordinator and Calendar Agent. */
@Composable
internal fun AgentFloatingTrigger(
    bot: Bot,
    avatarBytes: ByteArray?,
    petSprite: PetSprite?,
    petState: PetState,
    badgeActive: Boolean,
    busy: Boolean,
    contentDescription: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = CircleShape
    val borderColor = when {
        badgeActive -> Theme[colors][warning]
        busy -> Theme[colors][accent]
        else -> Theme[colors][strokeStrong]
    }
    Box(
        modifier
            .testTag(testTag)
            .semantics { this.contentDescription = contentDescription },
    ) {
        Box(
            Modifier
                .size(52.dp)
                .dropShadow(shape, DockShadow)
                .clip(shape)
                .background(Theme[colors][surface], shape)
                .border(if (badgeActive) 2.dp else 1.dp, borderColor, shape)
                .clickable(role = Role.Button, onClick = onClick)
                .handCursor(),
            contentAlignment = Alignment.Center,
        ) {
            if (petSprite != null) {
                PetAvatar(
                    sprite = petSprite,
                    state = petState,
                    size = 38.dp,
                )
            } else {
                BotAvatar(
                    bot = bot,
                    picture = avatarBytes,
                    size = 34.dp,
                )
            }
        }
        if (busy) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(Theme[colors][surface], CircleShape)
                    .border(1.dp, Theme[colors][strokeStrong], CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Spinner(Modifier.size(10.dp))
            }
        } else if (badgeActive) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-2).dp, y = 2.dp)
                    .size(11.dp)
                    .clip(CircleShape)
                    .background(Theme[colors][warning], CircleShape)
                    .border(1.5.dp, Theme[colors][surface], CircleShape),
            )
        }
    }
}

private enum class ChannelMessageAction { Branch, Regenerate }

@Composable
internal fun TaskChannelLog(
    activeChannel: TaskChannel?,
    loading: Boolean,
    messages: List<ChannelChatLine>,
    bots: List<Bot> = emptyList(),
    botAvatars: Map<String, ByteArray> = emptyMap(),
    coordinatorBotName: String? = null,
    petSprite: PetSprite? = null,
    petState: PetState = PetState.Idle,
    emptyText: String? = null,
    error: String?,
    turnRunning: Boolean,
    turnStatus: String?,
    channelHeaderChip: (@Composable () -> Unit)? = null,
    onRefresh: () -> Unit,
    onOpenFullscreen: (() -> Unit)?,
    onSelectInteraction: ((String) -> Unit)? = null,
    onFillInteraction: ((String) -> Unit)? = null,
    subagents: List<Subagent> = emptyList(),
    onStopSubagent: (String) -> Unit = {},
    onRegenerateMessage: ((String) -> Unit)? = null,
    onBranchMessage: ((String) -> Unit)? = null,
    appliedProposalStatuses: Map<String, String> = emptyMap(),
    updatedProposals: Map<String, ScheduleProposal> = emptyMap(),
    deletedProposalIds: Set<String> = emptySet(),
    onApplyProposal: ((String, List<String>, Boolean) -> Unit)? = null,
    onDiscardProposal: ((String) -> Unit)? = null,
    onRevertProposal: ((String) -> Unit)? = null,
    onUpdateProposal: ((String, UpdateProposalRequest) -> Unit)? = null,
    onRestageProposal: ((String) -> Unit)? = null,
    onDeleteProposal: ((String) -> Unit)? = null,
    showHeader: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()
    val lastLine = messages.lastOrNull()
    val lastTextLen = lastLine?.text?.length ?: 0
    val lastReasoningLen = lastLine?.reasoning?.length ?: 0
    val lastToolsCount = lastLine?.tools?.size ?: 0
    val lastGeneratedCount = lastLine?.generatedImages?.size ?: 0
    val botByName = remember(bots) { bots.associateBy { it.name } }
    val botFaces = remember(bots, botAvatars) { BotFaces(bots, botAvatars) }
    val subagentContext = remember(subagents, onStopSubagent) { SubagentContext(subagents, onStopSubagent) }
    val settings = LocalAppSettings.current
    val mediaHandler = LocalChannelMediaHandler.current
    val gatewayUrl = LocalChannelGateway.current
    val unservable = remember(messages) {
        messages.asSequence()
            .flatMap { it.generatedImages.asSequence() }
            .map { it.copy(echoes = it.echoes - it.source) }
            .filter { it.echoes.isNotEmpty() }
            .toList()
    }
    val lastAssistantKey = remember(messages) {
        messages.lastOrNull { !it.fromUser && !it.notice && it.event == null && !it.streaming }?.key
    }
    val lastUserKey = remember(messages) {
        messages.lastOrNull { it.fromUser }?.key
    }
    val sessionMutationsAllowed = activeChannel != null && !activeChannel.isRoom && !turnRunning
    var pendingAction by remember(activeChannel?.id) { mutableStateOf<Pair<ChannelMessageAction, String>?>(null) }
    var shownAction by remember { mutableStateOf<Pair<ChannelMessageAction, String>?>(null) }
    var actionDiscarded by remember { mutableIntStateOf(0) }
    if (pendingAction != null) {
        shownAction = pendingAction
        val (act, key) = pendingAction!!
        actionDiscarded = if (act == ChannelMessageAction.Regenerate) {
            messages.regenerateTargetFor(key)?.let { messages.discardedAfterLine(it.key) } ?: 0
        } else {
            0
        }
    }
    LaunchedEffect(sessionMutationsAllowed) {
        if (!sessionMutationsAllowed) pendingAction = null
    }

    var lastScrolledChannelId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(activeChannel?.id, messages.size, lastTextLen, lastReasoningLen, lastToolsCount, lastGeneratedCount, turnRunning) {
        if (messages.isEmpty() && !turnRunning) {
            lastScrolledChannelId = null
        } else {
            val channelId = activeChannel?.id
            if (channelId != lastScrolledChannelId) {
                lastScrolledChannelId = channelId
                scrollState.scrollTo(scrollState.maxValue)
            } else {
                scrollState.animateScrollTo(scrollState.maxValue)
            }
        }
    }

    val regenerateLabel = stringResource(Res.string.chat_regenerate)
    val branchLabel = stringResource(Res.string.chat_branch_here)

    Column(modifier) {
        if (showHeader) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(Res.string.tasks_chat_log).uppercase(),
                    style = Theme[typography][eyebrow],
                    color = Theme[colors][textTertiary],
                    maxLines = 1,
                )
                if (channelHeaderChip != null) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        channelHeaderChip()
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }
                if (activeChannel != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            Lucide.RefreshCw,
                            contentDescription = stringResource(Res.string.tasks_chat_log),
                            onClick = onRefresh,
                        )
                        if (onOpenFullscreen != null) {
                            IconButton(
                                Lucide.ExternalLink,
                                contentDescription = stringResource(Res.string.tasks_open_fullscreen),
                                onClick = onOpenFullscreen,
                            )
                        }
                    }
                }
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            CompositionLocalProvider(
                LocalSubagents provides subagentContext,
                LocalBotFaces provides botFaces,
            ) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .scrollbar(scrollState)
                        .verticalScroll(scrollState)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when {
                        activeChannel == null && emptyText == null && messages.isEmpty() && !turnRunning -> {
                            val hintShape = RoundedCornerShape(Theme[radii][radiusLarge])
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(hintShape)
                                    .background(Theme[colors][surface])
                                    .border(1.dp, Theme[colors][stroke], hintShape)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                UnstyledIcon(Lucide.MessageSquare, contentDescription = null, tint = Theme[colors][accentText], modifier = Modifier.size(15.dp))
                                Text(
                                    stringResource(Res.string.tasks_no_channel),
                                    style = Theme[typography][bodySmall],
                                    color = Theme[colors][textSecondary],
                                )
                            }
                        }
                        loading && messages.isEmpty() && !turnRunning -> Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Spinner(Modifier.size(14.dp))
                            Text(stringResource(Res.string.tasks_chat_log), style = Theme[typography][bodySmall], color = Theme[colors][textTertiary])
                        }
                        error != null && messages.isEmpty() && !turnRunning -> {
                            val errShape = RoundedCornerShape(Theme[radii][radiusLarge])
                            Text(
                                error,
                                style = Theme[typography][bodySmall],
                                color = Theme[colors][danger],
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(errShape)
                                    .background(Theme[colors][surface])
                                    .border(1.dp, Theme[colors][danger], errShape)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            )
                        }
                        messages.isEmpty() && !turnRunning -> Text(
                            emptyText ?: stringResource(Res.string.tasks_chat_empty),
                            style = Theme[typography][bodySmall],
                            color = Theme[colors][textTertiary],
                        )
                        else -> Unit
                    }

                    messages.forEach { line ->
                        key(line.key) {
                            when {
                                line.notice -> {
                                    Row(
                                        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        UnstyledIcon(
                                            Lucide.Info,
                                            contentDescription = null,
                                            tint = Theme[colors][textTertiary],
                                            modifier = Modifier.padding(top = 2.dp).size(13.dp),
                                        )
                                        CopyableOnDesktop {
                                            Text(
                                                line.text,
                                                style = Theme[typography][caption],
                                                color = Theme[colors][textTertiary],
                                            )
                                        }
                                    }
                                }
                                line.event != null -> {
                                    TranscriptEventRow(line.event)
                                }
                                line.fromUser -> {
                                    val bubbleShape = userBubbleShape()
                                    val hover = remember { MutableInteractionSource() }
                                    val hovered by hover.collectIsHoveredAsState()
                                    var keysInside by remember { mutableStateOf(false) }
                                    val canBranchLine = sessionMutationsAllowed &&
                                        onBranchMessage != null &&
                                        storedChannelRowId(line.key) != null
                                    val hasActions = line.text.isNotBlank() || canBranchLine
                                    Column(
                                        Modifier
                                            .fillMaxWidth()
                                            .then(if (isDesktop) Modifier.hoverable(hover) else Modifier),
                                        horizontalAlignment = Alignment.End,
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        if (line.attachments.isNotEmpty()) {
                                            Box(Modifier.fillMaxWidth(0.86f).wrapContentWidth(Alignment.End)) {
                                                ProvideLineMediaLocals(mediaHandler, gatewayUrl, activeChannel, line.profile) {
                                                    SentAttachments(line.attachments)
                                                }
                                            }
                                        }
                                        if (line.text.isNotBlank()) {
                                            Box(Modifier.fillMaxWidth(0.86f).wrapContentWidth(Alignment.End)) {
                                                Text(
                                                    line.text,
                                                    style = Theme[typography][bodySmall],
                                                    color = Theme[colors][onUserBubble],
                                                    modifier = Modifier
                                                        .glow(bubbleShape, bubbleGlow(Theme[colors][userBubble]))
                                                        .clip(bubbleShape)
                                                        .background(Theme[colors][userBubble], bubbleShape)
                                                        .padding(horizontal = 13.dp, vertical = 8.dp),
                                                )
                                            }
                                        }
                                        if (hasActions || line.timestamp != null) {
                                            val showActions = !isDesktop || hovered || keysInside || line.key == lastUserKey
                                            val actionsAlpha by animateFloatAsState(if (showActions) 1f else 0f, label = "channel prompt actions")
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                if (hasActions) {
                                                    Row(
                                                        Modifier.alpha(actionsAlpha).onFocusChanged { keysInside = it.hasFocus },
                                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        if (line.text.isNotBlank()) {
                                                            CopyButton(line.text, Modifier.requiredSize(28.dp))
                                                        }
                                                        if (canBranchLine) {
                                                            IconButton(
                                                                Lucide.GitBranch,
                                                                contentDescription = branchLabel,
                                                                onClick = { pendingAction = ChannelMessageAction.Branch to line.key },
                                                                modifier = Modifier.requiredSize(28.dp),
                                                                tint = Theme[colors][textTertiary],
                                                                iconSize = 15.dp,
                                                            )
                                                        }
                                                    }
                                                }
                                                MessageTimeLabel(line.timestamp)
                                            }
                                        }
                                    }
                                }
                                else -> {
                                    val speakerName = line.speaker?.trim()?.takeIf { it.isNotEmpty() }
                                    val speakerBot = speakerName?.let { name ->
                                        botByName[name] ?: Bot(name = name, isDefault = name.equals(Bot.DEFAULT, ignoreCase = true))
                                    }
                                    val showReasoning = settings.showReasoning && line.reasoning.isNotBlank()
                                    val listedTools = line.tools.filter {
                                        it.name != MESSAGE_AGENT_TOOL && it.name !in INTERACTIVE_REPLY_TOOLS && it.interaction == null
                                    }
                                    val showTools = settings.showToolActivity && listedTools.isNotEmpty()
                                    val (text, media) = remember(line.text, line.generatedImages, unservable) {
                                        extractReplyMedia(line.text, line.generatedImages + unservable)
                                    }
                                    val hover = remember { MutableInteractionSource() }
                                    val hovered by hover.collectIsHoveredAsState()
                                    var keysInside by remember { mutableStateOf(false) }
                                    val canRegenerateLine = sessionMutationsAllowed &&
                                        onRegenerateMessage != null &&
                                        messages.regenerateTargetFor(line.key) != null
                                    val canBranchLine = sessionMutationsAllowed &&
                                        onBranchMessage != null &&
                                        storedChannelRowId(line.key) != null
                                    val actionable = !line.streaming && (text.isNotBlank() || canRegenerateLine || canBranchLine)

                                    Column(
                                        Modifier
                                            .fillMaxWidth()
                                            .then(if (isDesktop) Modifier.hoverable(hover) else Modifier),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        if (speakerBot != null || (line.timestamp != null && !line.streaming)) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                if (speakerBot != null) {
                                                    if (petSprite != null &&
                                                        (coordinatorBotName == null || speakerBot.name.equals(coordinatorBotName, ignoreCase = true))
                                                    ) {
                                                        PetAvatar(
                                                            sprite = petSprite,
                                                            state = petState,
                                                            size = 20.dp,
                                                        )
                                                    } else {
                                                        BotAvatar(
                                                            bot = speakerBot,
                                                            picture = botAvatars[speakerBot.name],
                                                            size = 20.dp,
                                                        )
                                                    }
                                                    Text(
                                                        "@${speakerBot.name}",
                                                        style = Theme[typography][caption].copy(fontWeight = FontWeight.SemiBold),
                                                        color = Theme[colors][accentText],
                                                    )
                                                }
                                                MessageTimeLabel(line.timestamp.takeUnless { line.streaming })
                                            }
                                        }
                                        if (showReasoning) {
                                            Reasoning(line.reasoning, line.streaming)
                                        }
                                        if (showTools) {
                                            if (line.streaming) LiveSteps(listedTools, line.key) else Tools(listedTools, line.key)
                                        }
                                        ProvideLineMediaLocals(mediaHandler, gatewayUrl, activeChannel, line.profile) {
                                            if (line.generatedImages.isNotEmpty()) {
                                                ReplyMediaList(remember(line.generatedImages) { line.generatedImages.map { it.asMedia() } })
                                            }
                                            line.tools.filter { it.name == "delegate_task" }.forEach { call ->
                                                DelegationCard(call)
                                            }
                                            line.tools.filter { it.name == MESSAGE_AGENT_TOOL }.forEach { call ->
                                                MessagedLine(call)
                                            }
                                            if (text.isNotBlank()) {
                                                MarkdownText(
                                                    text = remember(text) { linkFileUris(text) },
                                                    streaming = line.streaming,
                                                    modifier = Modifier.fillMaxWidth(),
                                                )
                                            }
                                            if (media.isNotEmpty()) {
                                                ReplyMediaList(media)
                                            }
                                        }
                                        val interaction = line.interaction
                                        if (interaction != null) {
                                            ReplyInteractionCard(
                                                replyKey = line.key,
                                                interaction = interaction,
                                                sendEnabled = !turnRunning,
                                                onSend = { reply -> onSelectInteraction?.invoke(reply) },
                                                onFill = { reply -> onFillInteraction?.invoke(reply) },
                                                onApplyProposal = onApplyProposal,
                                                onDiscardProposal = onDiscardProposal,
                                                onRevertProposal = onRevertProposal,
                                                onUpdateProposal = onUpdateProposal,
                                                onRestageProposal = onRestageProposal,
                                                onDeleteProposal = onDeleteProposal,
                                                appliedProposalStatuses = appliedProposalStatuses,
                                                updatedProposals = updatedProposals,
                                                deletedProposalIds = deletedProposalIds,
                                            )
                                        }
                                        if (actionable) {
                                            val showActions = !isDesktop || line.key == lastAssistantKey || hovered || keysInside
                                            val actionsAlpha by animateFloatAsState(if (showActions) 1f else 0f, label = "channel reply actions")
                                            Row(
                                                Modifier
                                                    .offset(x = (-6).dp)
                                                    .alpha(actionsAlpha)
                                                    .onFocusChanged { keysInside = it.hasFocus },
                                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                if (text.isNotBlank()) {
                                                    CopyButton(text, Modifier.size(30.dp))
                                                }
                                                if (canRegenerateLine) {
                                                    IconButton(
                                                        Lucide.RefreshCw,
                                                        contentDescription = regenerateLabel,
                                                        onClick = {
                                                            val prompt = messages.regenerateTargetFor(line.key)
                                                            val discarded = prompt?.let { messages.discardedAfterLine(it.key) } ?: 0
                                                            if (discarded > 0) {
                                                                pendingAction = ChannelMessageAction.Regenerate to line.key
                                                            } else {
                                                                onRegenerateMessage?.invoke(line.key)
                                                            }
                                                        },
                                                        modifier = Modifier.size(30.dp),
                                                        tint = Theme[colors][textTertiary],
                                                        iconSize = 15.dp,
                                                    )
                                                }
                                                if (canBranchLine) {
                                                    IconButton(
                                                        Lucide.GitBranch,
                                                        contentDescription = branchLabel,
                                                        onClick = { pendingAction = ChannelMessageAction.Branch to line.key },
                                                        modifier = Modifier.size(30.dp),
                                                        tint = Theme[colors][textTertiary],
                                                        iconSize = 15.dp,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (turnRunning) {
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Spinner(Modifier.size(14.dp))
                            Text(
                                turnStatus ?: stringResource(Res.string.chat_thinking),
                                style = Theme[typography][bodySmall],
                                color = Theme[colors][accentText],
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                }
            }

            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(16.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Theme[colors][sidebarColor]))),
            )
        }
    }

    Dialog(
        visible = pendingAction != null,
        onDismissRequest = { pendingAction = null },
        title = stringResource(
            when (shownAction?.first) {
                ChannelMessageAction.Branch -> Res.string.chat_change_branch_title
                else -> Res.string.chat_change_regenerate_title
            },
        ),
        message = when (shownAction?.first) {
            ChannelMessageAction.Branch -> stringResource(Res.string.chat_change_branch_message)
            else -> pluralStringResource(Res.plurals.chat_change_regenerate_message, actionDiscarded, actionDiscarded)
        },
        actions = {
            Button(stringResource(Res.string.common_cancel), onClick = { pendingAction = null }, variant = ButtonVariant.Ghost)
            Button(
                stringResource(
                    when (shownAction?.first) {
                        ChannelMessageAction.Branch -> Res.string.chat_branch
                        else -> Res.string.chat_regenerate
                    },
                ),
                onClick = {
                    val target = pendingAction
                    pendingAction = null
                    when (target?.first) {
                        ChannelMessageAction.Branch -> onBranchMessage?.invoke(target.second)
                        ChannelMessageAction.Regenerate -> onRegenerateMessage?.invoke(target.second)
                        null -> Unit
                    }
                },
            )
        },
    )
}

@Composable
private fun ProvideLineMediaLocals(
    handler: ChannelMediaHandler?,
    gatewayUrl: GatewayUrl?,
    activeChannel: TaskChannel?,
    lineProfile: String?,
    content: @Composable () -> Unit,
) {
    if (handler == null || gatewayUrl == null) {
        content()
        return
    }
    val owner = remember(gatewayUrl, activeChannel?.id, activeChannel?.type, activeChannel?.profile, lineProfile) {
        resolveChannelMediaOwner(gatewayUrl, activeChannel, lineProfile)
    }
    val loader = remember<suspend (String) -> ByteArray?>(handler, owner) {
        { source -> handler.loadMedia(owner, source) }
    }
    val streamer = remember<suspend (String, MediaProgress?, MediaByteSink) -> FileProblem?>(handler, owner) {
        { source, onProgress, write -> handler.streamMedia(owner, source, onProgress, write) }
    }
    val widgetFiles = remember(handler, owner) { handler.widgetFiles(owner) }
    val openImage = remember<(ViewerImage) -> Unit>(handler, owner) {
        { image -> handler.openImage(owner, image) }
    }
    val fileLinks = remember<(String) -> Unit>(handler, owner) {
        { link -> handler.openFile(owner, link) }
    }
    CompositionLocalProvider(
        LocalMediaLoader provides loader,
        LocalMediaStreamer provides streamer,
        LocalWidgetFiles provides widgetFiles,
        LocalOpenImage provides openImage,
        LocalFileLinks provides fileLinks,
        content = content,
    )
}

@Composable
internal fun TaskChatComposer(
    state: TextFieldState,
    connected: Boolean,
    attachments: List<OutgoingAttachment>,
    channelChatState: ChatState,
    modelPicker: ModelPickerState,
    showModelPicker: Boolean,
    attachmentPicker: AttachmentPicker?,
    dictation: DictationState = DictationState(),
    onToggleDictation: ((TextFieldState) -> Unit)? = null,
    placeholderText: String? = null,
    inputTestTag: String = "task_chat_composer_input",
    onRemoveAttachment: (String) -> Unit,
    onAttach: () -> Unit,
    onOpenModels: () -> Unit,
    onSend: () -> Unit,
) {
    val keyboardUp = imeVisible
    var focused by remember { mutableStateOf(false) }
    var dropping by remember { mutableStateOf(false) }
    val canSend = (state.text.toString().isNotBlank() || attachments.isNotEmpty()) && connected
    val shape = RoundedCornerShape(Theme[radii][radiusXLarge])
    val borderColor = when {
        dropping -> Theme[colors][accent]
        focused -> Theme[colors][textTertiary]
        else -> Theme[colors][strokeStrong]
    }
    Column(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .padding(
                start = 14.dp,
                end = 14.dp,
                top = 6.dp,
                bottom = when {
                    keyboardUp -> 10.dp
                    isDesktop -> 16.dp
                    else -> 22.dp
                },
            ),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .then(
                    if (attachmentPicker != null) {
                        Modifier.fileDrop(onHover = { dropping = it }) { attachmentPicker.attachFiles(it) }
                    } else {
                        Modifier
                    },
                )
                .dropShadow(shape, DockShadow)
                .clip(shape)
                .background(Theme[colors][surface], shape)
                .border(if (dropping) 2.dp else 1.dp, borderColor, shape)
                .padding(
                    start = 6.dp,
                    end = 6.dp,
                    top = if (attachments.isEmpty()) 12.dp else 8.dp,
                    bottom = 8.dp,
                ),
        ) {
            if (attachments.isNotEmpty()) {
                ComposerTray(attachments, onRemove = onRemoveAttachment)
            }
            ComposerTextInput(
                state = state,
                maxHeightInLines = if (isDesktop) 10 else 6,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 28.dp)
                    .padding(horizontal = 10.dp)
                    .testTag(inputTestTag)
                    .onFocusChanged { focused = it.isFocused }
                    .then(
                        if (!enterSends) {
                            Modifier
                        } else {
                            Modifier.onPreviewKeyEvent { event ->
                                when {
                                    isPasteKey(event) -> attachmentPicker?.pasteAttachments() == true
                                    composerKey(event) == ComposerKey.Send && canSend -> {
                                        onSend()
                                        true
                                    }
                                    else -> false
                                }
                            }
                        },
                    ),
                placeholder = {
                    Text(
                        placeholderText ?: stringResource(Res.string.tasks_quick_steer_hint),
                        style = Theme[typography][body],
                        color = Theme[colors][textTertiary],
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AttachButton(
                    onClick = onAttach,
                    enabled = connected && attachments.size < OutgoingAttachment.MAX_COUNT,
                )
                Box(
                    Modifier
                        .weight(1f)
                        .padding(start = 2.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (showModelPicker) {
                        val hasModel = ModelSelection.of(channelChatState, modelPicker.catalog).model != null
                        if (hasModel) {
                            ModelPill(
                                state = channelChatState,
                                picker = modelPicker,
                                onClick = onOpenModels,
                            )
                        } else {
                            FallbackModelPill(
                                loading = modelPicker.loading,
                                enabled = connected,
                                onClick = onOpenModels,
                            )
                        }
                    }
                }
                if (onToggleDictation != null && (hasVoice || dictation.active)) {
                    Snug {
                        DictationButton(
                            state = dictation,
                            enabled = connected,
                            onClick = { onToggleDictation(state) },
                        )
                    }
                }
                Snug {
                    SendButton(
                        icon = SendIcon.Send,
                        onClick = onSend,
                        enabled = canSend,
                    )
                }
            }
        }
    }
}

@Composable
private fun FallbackModelPill(
    loading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val bounds = LocalModelPillBounds.current
    val discHeight = if (isDesktop) 30.dp else 36.dp
    val changeModel = stringResource(Res.string.chat_change_model)
    Box(
        Modifier
            .then(if (bounds != null) Modifier.onGloballyPositioned { bounds.value = it.boundsInWindow() } else Modifier)
            .heightIn(min = MinTouchTarget)
            .testTag("task_model_picker_fallback")
            .handCursor(enabled)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = changeModel },
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            Modifier
                .heightIn(min = discHeight)
                .clip(CircleShape)
                .background(Theme[colors][surface3], CircleShape)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (loading) {
                Spinner(Modifier.size(13.dp))
            } else {
                UnstyledIcon(
                    Lucide.Sparkles,
                    contentDescription = null,
                    tint = if (enabled) Theme[colors][accentText] else Theme[colors][textMuted],
                    modifier = Modifier.size(13.dp),
                )
            }
            Text(
                stringResource(Res.string.chat_model_title),
                style = Theme[typography][caption],
                color = if (enabled) Theme[colors][textSecondary] else Theme[colors][textMuted],
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            UnstyledIcon(
                Lucide.ChevronDown,
                contentDescription = null,
                tint = Theme[colors][textTertiary],
                modifier = Modifier.size(13.dp),
            )
        }
    }
}

@Composable
internal fun SettingsSectionCard(
    title: String,
    description: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(Theme[radii][radiusLarge])
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Theme[colors][surface2], shape)
            .border(1.dp, Theme[colors][stroke], shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leading != null) leading()
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    title,
                    style = Theme[typography][labelStyle].copy(fontWeight = FontWeight.SemiBold),
                    color = Theme[colors][textColor],
                )
                if (!description.isNullOrBlank()) {
                    Text(
                        description,
                        style = Theme[typography][caption],
                        color = Theme[colors][textTertiary],
                    )
                }
            }
            if (trailing != null) trailing()
        }
        content()
    }
}
