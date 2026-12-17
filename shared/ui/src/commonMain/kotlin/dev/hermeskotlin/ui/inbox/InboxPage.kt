package dev.hermeskotlin.ui.inbox

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import com.composables.icons.lucide.CalendarClock
import dev.hermeskotlin.core.inbox.keepLineBreaks
import dev.hermeskotlin.core.profiles.Profile
import dev.hermeskotlin.designsystem.accent
import dev.hermeskotlin.designsystem.onAccent
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import dev.hermeskotlin.designsystem.components.verticalScrollWithBar
import androidx.compose.runtime.Composable
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.CircleDot
import com.composables.icons.lucide.Copy
import com.composables.icons.lucide.MessageSquarePlus
import com.composables.icons.lucide.MessageSquareReply
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import dev.hermeskotlin.designsystem.components.Spinner
import dev.hermeskotlin.ui.sessions.SwipeAction
import dev.hermeskotlin.ui.sessions.SwipeKind
import dev.hermeskotlin.ui.sessions.SwipeRow
import dev.hermeskotlin.ui.sessions.onSecondaryPress
import com.composables.icons.lucide.Trash2
import dev.hermeskotlin.designsystem.components.BottomSheet
import dev.hermeskotlin.designsystem.components.Button
import dev.hermeskotlin.designsystem.components.ButtonSize
import dev.hermeskotlin.designsystem.components.ButtonVariant
import dev.hermeskotlin.designsystem.components.Dialog
import dev.hermeskotlin.designsystem.components.SheetAction
import dev.hermeskotlin.designsystem.components.SheetHeader
import dev.hermeskotlin.designsystem.components.TextField
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.BellRing
import com.composables.icons.lucide.CheckCheck
import com.composables.icons.lucide.Globe
import com.composables.icons.lucide.Inbox
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Mail
import com.composables.icons.lucide.MessageCircle
import com.composables.icons.lucide.MessageSquare
import com.composables.icons.lucide.PlugZap
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.RefreshCw
import com.composables.icons.lucide.RotateCcw
import com.composables.icons.lucide.Send
import com.composables.icons.lucide.Settings2
import com.composables.icons.lucide.Sparkles
import com.composables.icons.lucide.TriangleAlert
import com.composables.icons.lucide.Wrench
import com.composables.icons.lucide.X
import com.composables.icons.lucide.Zap
import com.composeunstyled.Text
import com.composeunstyled.UnstyledIcon
import com.composeunstyled.theme.Theme
import dev.hermeskotlin.core.cron.CronJob
import dev.hermeskotlin.core.gateway.SavedGateway
import dev.hermeskotlin.core.inbox.ActionInboxItem
import dev.hermeskotlin.core.inbox.ActionOption
import dev.hermeskotlin.core.inbox.InboxChannelSession
import dev.hermeskotlin.core.inbox.InboxRun
import kotlin.math.roundToInt
import dev.hermeskotlin.designsystem.accentSoft
import dev.hermeskotlin.designsystem.accentText
import dev.hermeskotlin.designsystem.body
import dev.hermeskotlin.designsystem.bodySmall
import dev.hermeskotlin.designsystem.code
import dev.hermeskotlin.designsystem.colors
import dev.hermeskotlin.designsystem.components.Chip
import dev.hermeskotlin.designsystem.components.IconButton
import dev.hermeskotlin.designsystem.components.MarkdownText
import dev.hermeskotlin.designsystem.components.SegmentedControl
import dev.hermeskotlin.designsystem.components.Switch
import dev.hermeskotlin.designsystem.danger
import dev.hermeskotlin.designsystem.dangerSoft
import dev.hermeskotlin.designsystem.eyebrow
import dev.hermeskotlin.designsystem.radii
import dev.hermeskotlin.designsystem.radiusLarge
import dev.hermeskotlin.designsystem.radiusSmall
import dev.hermeskotlin.designsystem.stroke
import dev.hermeskotlin.designsystem.surface
import dev.hermeskotlin.designsystem.surface2
import dev.hermeskotlin.designsystem.text
import dev.hermeskotlin.designsystem.textMuted
import dev.hermeskotlin.designsystem.textSecondary
import dev.hermeskotlin.designsystem.textTertiary
import dev.hermeskotlin.designsystem.typography
import dev.hermeskotlin.ui.PlatformBackHandler
import dev.hermeskotlin.ui.isDesktop
import dev.hermeskotlin.ui.resources.*
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import dev.hermeskotlin.ui.components.EmptyState
import dev.hermeskotlin.ui.components.ListSkeleton
import dev.hermeskotlin.ui.components.dayHeading
import dev.hermeskotlin.ui.components.messageTime
import dev.hermeskotlin.ui.components.uses24HourClock
import dev.hermeskotlin.ui.sessions.MessageBanner
import dev.hermeskotlin.ui.sessions.SubpageHeader
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.Flow
import androidx.compose.runtime.rememberUpdatedState
import org.koin.compose.viewmodel.koinViewModel

private val INBOX_SPLIT_WIDTH = 720.dp
private val INBOX_SPLIT_LIST_WIDTH = 360.dp

/**
 * The sidebar's Inbox split into two lean sub-tabs:
 * - **Channels**: consolidated Action Inbox decision items (A/B/C) + channel source management.
 * - **Reports**: flat chronological feed of followed scheduled job outputs, synced across PC and Mobile.
 */
@Composable
internal fun InboxPage(
    gateway: SavedGateway,
    visible: Boolean,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    /** A run to open, from a tapped notification ([InboxRun.key]), or `action_inbox:<id>`. */
    openKey: String? = null,
    onOpenedKey: () -> Unit = {},
    /** Opens a chat about a report: its own, or a new one with the report attached. */
    onOpenChat: (ReportChat) -> Unit = {},
    /** Gateway profile roster, used to display friendly agent labels on multi-agent report chips/cards. */
    profiles: List<Profile> = emptyList(),
    /** Jumps to Automation, optionally pre-filtered to [profile] and opened on [jobId]. */
    onOpenAutomation: (profile: String?, jobId: String?) -> Unit = { _, _ -> },
    viewModel: InboxViewModel = koinViewModel(),
) {
    val state = viewModel.state.collectAsStateWithLifecycle().value
    LaunchedEffect(gateway) { viewModel.bind(gateway) }
    LaunchedEffect(gateway, visible) {
        if (visible) viewModel.loadActionItems()
    }
    @Suppress("DEPRECATION") val clipboard = LocalClipboardManager.current
    val openChat by rememberUpdatedState(onOpenChat)
    val openAutomation by rememberUpdatedState(onOpenAutomation)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is InboxEvent.OpenChat -> openChat(event.chat)
                is InboxEvent.Copy -> clipboard.setText(AnnotatedString(event.text))
                is InboxEvent.OpenAutomation -> openAutomation(event.profile, event.jobId)
            }
        }
    }
    DisposableEffect(visible) {
        viewModel.setVisible(visible)
        onDispose { viewModel.setVisible(false) }
    }
    val runsKey = "Runs/" + state.shownFilter.key
    val runsList = rememberLazyListState(viewModel.places[runsKey]?.index ?: 0, viewModel.places[runsKey]?.offset ?: 0)
    val channelsList = rememberLazyListState(viewModel.places["Channels"]?.index ?: 0, viewModel.places["Channels"]?.offset ?: 0)
    val showing = when {
        state.choosing -> null
        state.selectedTab == InboxTab.Channels -> "Channels"
        else -> runsKey
    }
    var last by remember { mutableStateOf(showing) }
    var lastPlace by remember { mutableStateOf(ListPlace()) }
    val showingNow by rememberUpdatedState(showing)
    LaunchedEffect(channelsList) {
        channelsList.places().collect { if (showingNow == "Channels") lastPlace = it }
    }
    LaunchedEffect(runsList) {
        runsList.places().collect { if (showingNow?.startsWith("Runs/") == true) lastPlace = it }
    }
    LaunchedEffect(showing) {
        val before = last
        if (before != null && before != showing) viewModel.places[before] = lastPlace
        last = showing
        if (showing == null) return@LaunchedEffect
        val place = viewModel.places[showing] ?: ListPlace()
        lastPlace = place
        if (showing == "Channels") channelsList.restore(place) else runsList.restore(place)
    }
    LaunchedEffect(openKey) {
        if (openKey != null) {
            viewModel.openKey(openKey)
            onOpenedKey()
        }
    }
    LaunchedEffect(state.message) {
        if (state.message != null) {
            delay(4_000)
            viewModel.dismissMessage()
        }
    }
    PlatformBackHandler(enabled = visible && state.choosing) { viewModel.closeJobs() }
    PlatformBackHandler(enabled = visible && !state.choosing && state.selectedTab == InboxTab.Channels && state.selectedActionItem != null) { viewModel.closeActionSheet() }
    PlatformBackHandler(enabled = visible && !state.choosing && state.selectedTab == InboxTab.Reports && state.open != null) { viewModel.closeRun() }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val splitLayout = isDesktop && maxWidth >= INBOX_SPLIT_WIDTH && !state.choosing
        val splitReports = splitLayout && state.selectedTab == InboxTab.Reports
        val splitChannels = splitLayout && state.selectedTab == InboxTab.Channels
        Column(Modifier.fillMaxSize()) {
            when {
                state.choosing -> FollowView(state, viewModel)
                state.selectedTab == InboxTab.Channels && state.selectedActionItem != null && !splitChannels -> key(state.selectedActionItem.id) {
                    ActionItemView(
                        item = state.selectedActionItem,
                        onBack = viewModel::closeActionSheet,
                        onSubmit = viewModel::submitActionItem,
                        onDismissItem = viewModel::dismissActionItem,
                        onEscalateToChat = viewModel::escalateActionItemToChat,
                    )
                }
                state.selectedTab == InboxTab.Reports && state.open != null && !splitReports -> RunView(
                    run = state.open,
                    name = state.nameOf(state.open),
                    loading = state.openLoading,
                    note = state.openNote,
                    onBack = viewModel::closeRun,
                    fetching = state.fetching,
                    onAsk = { viewModel.ask(state.open) },
                    onContinue = state.open.session?.let { { viewModel.continueChat(state.open) } },
                    onCopy = { viewModel.copy(state.open) },
                    onDismiss = { viewModel.dismissRun(state.open) },
                    onManageJob = { viewModel.openAutomation(state.open.bot, state.open.job) },
                )
                else -> InboxView(
                    state = state,
                    viewModel = viewModel,
                    onBack = onBack,
                    onOpenSettings = onOpenSettings,
                    runsList = runsList,
                    channelsList = channelsList,
                    profiles = profiles,
                    splitReports = splitReports,
                    splitChannels = splitChannels,
                )
            }
        }
        when {
            state.pendingUndo != null -> UndoActionBanner(
                undo = state.pendingUndo,
                onUndo = viewModel::undoPendingAction,
                modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp, vertical = 12.dp).padding(bottom = 84.dp),
            )
            state.message != null -> MessageBanner(
                state.message.text(),
                onDismiss = viewModel::dismissMessage,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 96.dp),
            )
        }
    }
}

@Composable
internal fun InboxView(
    state: InboxUiState,
    viewModel: InboxActions,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    runsList: LazyListState = rememberLazyListState(),
    channelsList: LazyListState = rememberLazyListState(),
    profiles: List<Profile> = emptyList(),
    splitReports: Boolean = false,
    splitChannels: Boolean = false,
) {
    val unread = state.unread
    val inbox = stringResource(Res.string.inbox_title)
    val shown = state.shown
    val readShownCount = remember(shown, state.read, state.since) { shown.count { !state.isUnread(it) } }
    val actionCount = state.visibleActionItems.size
    val profileNames = remember(profiles) { profiles.associate { it.name to it.label } }
    val profileLabel: (String) -> String = { id -> profileNames[id] ?: id }
    val showAgentTag = profiles.size >= 2 || state.agents.size >= 2
    var confirmingClear by remember { mutableStateOf(false) }

    val subtitle = when (state.selectedTab) {
        InboxTab.Channels -> when {
            actionCount > 0 -> if (actionCount == 1) "1 item needs action" else "$actionCount items need action"
            unread > 0 -> pluralStringResource(Res.plurals.inbox_unread_from_jobs, unread, unread)
            else -> null
        }
        InboxTab.Reports -> when {
            state.runs.isEmpty() -> null
            unread > 0 -> pluralStringResource(Res.plurals.inbox_unread_from_jobs, unread, unread)
            else -> stringResource(Res.string.inbox_from_jobs)
        }
    }

    SubpageHeader(inbox, onBack = onBack, subtitle = subtitle) {
        IconButton(
            Lucide.RefreshCw,
            contentDescription = stringResource(Res.string.inbox_refresh),
            onClick = viewModel::refreshAll,
        )
        when (state.selectedTab) {
            InboxTab.Channels -> {
                IconButton(
                    Lucide.Settings2,
                    contentDescription = stringResource(Res.string.inbox_channels_settings_title),
                    onClick = viewModel::chooseJobs,
                )
            }
            InboxTab.Reports -> {
                if (unread > 0) {
                    IconButton(
                        Lucide.CheckCheck,
                        contentDescription = stringResource(Res.string.inbox_mark_all_read),
                        onClick = viewModel::markAllRead,
                    )
                }
                if (readShownCount > 0) {
                    IconButton(
                        Lucide.Trash2,
                        contentDescription = stringResource(Res.string.inbox_clear_read),
                        onClick = { confirmingClear = true },
                    )
                }
                IconButton(
                    Lucide.CalendarClock,
                    contentDescription = stringResource(Res.string.inbox_open_automation),
                    onClick = { viewModel.openAutomation() },
                )
            }
        }
    }

    val channelsTabBase = stringResource(Res.string.inbox_tab_channels)
    val reportsTabBase = stringResource(Res.string.inbox_tab_reports)
    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        SegmentedControl(
            options = InboxTab.entries,
            selected = state.selectedTab,
            onSelect = viewModel::selectTab,
            optionLabel = { tab ->
                when (tab) {
                    InboxTab.Channels -> if (actionCount > 0) "$channelsTabBase ($actionCount)" else channelsTabBase
                    InboxTab.Reports -> if (unread > 0) "$reportsTabBase ($unread)" else reportsTabBase
                }
            },
        )
    }

    var runMenu by remember { mutableStateOf<InboxRun?>(null) }

    Dialog(
        visible = confirmingClear && readShownCount > 0,
        onDismissRequest = { confirmingClear = false },
        title = stringResource(Res.string.inbox_clear_read_title),
        message = pluralStringResource(Res.plurals.inbox_clear_read_detail, readShownCount, readShownCount),
        actions = {
            Button(stringResource(Res.string.common_cancel), onClick = { confirmingClear = false }, variant = ButtonVariant.Ghost, size = ButtonSize.Small)
            Button(
                stringResource(Res.string.inbox_clear_confirm),
                onClick = {
                    confirmingClear = false
                    viewModel.clearReadRuns(state.shownFilter)
                },
                variant = ButtonVariant.Danger,
                size = ButtonSize.Small,
            )
        },
    )

    when (state.selectedTab) {
        InboxTab.Channels -> {
            val actionShown = state.filteredActionItems
            val canSplit = splitChannels && !state.actionLoading && state.actionError == null && state.visibleActionItems.isNotEmpty()
            if (canSplit) {
                Row(Modifier.fillMaxSize()) {
                    Column(Modifier.width(INBOX_SPLIT_LIST_WIDTH).fillMaxHeight()) {
                        if (state.actionChannels.size >= 2 || state.selectedChannel != null) {
                            ActionChannelChips(
                                channels = state.actionChannels,
                                totalCount = state.visibleActionItems.size,
                                selectedChannel = state.selectedChannel,
                                onSelect = viewModel::selectActionChannel,
                            )
                        }
                        ChannelsListBody(
                            state = state,
                            actionShown = actionShown,
                            channelsList = channelsList,
                            viewModel = viewModel,
                            selectedId = state.selectedActionItem?.id,
                        )
                    }
                    Box(Modifier.width(1.dp).fillMaxHeight().background(Theme[colors][stroke]))
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        val selected = state.selectedActionItem
                        if (selected == null) {
                            EmptyState(
                                Lucide.Inbox,
                                stringResource(Res.string.inbox_channels_pick),
                                stringResource(Res.string.inbox_channels_pick_detail),
                            )
                        } else {
                            key(selected.id) {
                                Column(Modifier.fillMaxSize()) {
                                    ActionItemView(
                                        item = selected,
                                        onBack = viewModel::closeActionSheet,
                                        onSubmit = viewModel::submitActionItem,
                                        onDismissItem = viewModel::dismissActionItem,
                                        onEscalateToChat = viewModel::escalateActionItemToChat,
                                        inline = true,
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                if (state.actionChannels.size >= 2 || state.selectedChannel != null) {
                    ActionChannelChips(
                        channels = state.actionChannels,
                        totalCount = state.visibleActionItems.size,
                        selectedChannel = state.selectedChannel,
                        onSelect = viewModel::selectActionChannel,
                    )
                }
                ChannelsListBody(
                    state = state,
                    actionShown = actionShown,
                    channelsList = channelsList,
                    viewModel = viewModel,
                    selectedId = null,
                )
            }
        }

        InboxTab.Reports -> {
            state.block?.let { BlockNotice(it, onOpenSettings) }
            val canSplit = splitReports && !state.loading && state.error == null && state.runs.isNotEmpty()
            if (canSplit) {
                Row(Modifier.fillMaxSize()) {
                    Column(Modifier.width(INBOX_SPLIT_LIST_WIDTH).fillMaxHeight()) {
                        FilterChips(state, profileLabel = profileLabel, onSelect = viewModel::setFilter)
                        ReportsListBody(
                            state = state,
                            shown = shown,
                            runsList = runsList,
                            viewModel = viewModel,
                            selectedKey = state.open?.key,
                            showAgentTag = showAgentTag,
                            profileLabel = profileLabel,
                            onLongClick = { runMenu = it },
                        )
                    }
                    Box(Modifier.width(1.dp).fillMaxHeight().background(Theme[colors][stroke]))
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        val opened = state.open
                        if (opened == null) {
                            EmptyState(
                                Lucide.Inbox,
                                stringResource(Res.string.inbox_reports_pick),
                                stringResource(Res.string.inbox_reports_pick_detail),
                            )
                        } else {
                            key(opened.key) {
                                Column(Modifier.fillMaxSize()) {
                                    RunView(
                                        run = opened,
                                        name = state.nameOf(opened),
                                        loading = state.openLoading,
                                        note = state.openNote,
                                        onBack = viewModel::closeRun,
                                        fetching = state.fetching,
                                        onAsk = { viewModel.ask(opened) },
                                        onContinue = opened.session?.let { { viewModel.continueChat(opened) } },
                                        onCopy = { viewModel.copy(opened) },
                                        onDismiss = { viewModel.dismissRun(opened) },
                                        onManageJob = { viewModel.openAutomation(opened.bot, opened.job) },
                                        inline = true,
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                FilterChips(state, profileLabel = profileLabel, onSelect = viewModel::setFilter)
                ReportsListBody(
                    state = state,
                    shown = shown,
                    runsList = runsList,
                    viewModel = viewModel,
                    selectedKey = null,
                    showAgentTag = showAgentTag,
                    profileLabel = profileLabel,
                    onLongClick = { runMenu = it },
                )
            }
        }
    }

    // The run as the list has it now: read or not, and with its chat once a read in full learned it.
    val menuRun = runMenu?.let { r -> state.runs.firstOrNull { it.key == r.key } ?: r }
    RunMenu(
        run = menuRun,
        name = menuRun?.let(state::nameOf).orEmpty(),
        unread = menuRun?.let(state::isUnread) == true,
        canMarkUnread = menuRun?.let(state::canMarkUnread) == true,
        onDismiss = { runMenu = null },
        onAsk = { runMenu = null; viewModel.ask(it) },
        onContinue = { runMenu = null; viewModel.continueChat(it) },
        onSetRead = { r, read -> runMenu = null; viewModel.setRead(r, read) },
        onCopy = { runMenu = null; viewModel.copy(it) },
        onManageJob = { runMenu = null; viewModel.openAutomation(it.bot, it.job) },
        onDismissRun = { runMenu = null; viewModel.dismissRun(it) },
    )
}

@Composable
private fun ChannelsListBody(
    state: InboxUiState,
    actionShown: List<ActionInboxItem>,
    channelsList: LazyListState,
    viewModel: InboxActions,
    selectedId: String?,
) {
    when {
        state.actionLoading && actionShown.isEmpty() -> ListSkeleton()
        state.actionError != null && actionShown.isEmpty() -> {
            Box(Modifier.fillMaxSize().padding(12.dp)) {
                ActionErrorBanner(state.actionError, onRetry = { viewModel.loadActionItems(quiet = false) })
            }
        }
        actionShown.isEmpty() -> EmptyState(
            Lucide.Inbox,
            stringResource(Res.string.inbox_channels_empty_title),
            stringResource(Res.string.inbox_channels_empty_detail),
        )
        else -> LazyColumn(
            Modifier.fillMaxSize(),
            state = channelsList,
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            var lastDay: String? = null
            var daySection = 0
            actionShown.forEach { item ->
                val day = if (item.created > 0L) dayHeading(item.created) else null
                if (day != null && day != lastDay) {
                    lastDay = day
                    val sectionKey = "act-day-${daySection++}-$day"
                    item(key = sectionKey) { DayLabel(day) }
                }
                item(key = "act-${item.id}") {
                    val dismissSwipe = SwipeAction("Done · Dismiss", Lucide.Check, SwipeKind.Archive) {
                        viewModel.dismissActionItem(item)
                    }
                    SwipeRow(
                        start = dismissSwipe,
                        end = dismissSwipe,
                        shape = RoundedCornerShape(Theme[radii][radiusLarge]),
                    ) { swipeMod ->
                        ActionIssueCard(
                            item = item,
                            selected = selectedId != null && selectedId == item.id,
                            onClick = { viewModel.openActionSheet(item) },
                            onDismiss = { viewModel.dismissActionItem(item) },
                            modifier = swipeMod,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportsListBody(
    state: InboxUiState,
    shown: List<InboxRun>,
    runsList: LazyListState,
    viewModel: InboxActions,
    selectedKey: String?,
    showAgentTag: Boolean,
    profileLabel: (String) -> String,
    onLongClick: (InboxRun) -> Unit,
) {
    when {
        state.loading && shown.isEmpty() -> ListSkeleton()
        state.error != null && shown.isEmpty() ->
            EmptyState(Lucide.TriangleAlert, stringResource(Res.string.inbox_load_failed_title), state.error.text())
        shown.isEmpty() && state.shownFilter == InboxFilter.Unread ->
            EmptyState(Lucide.Inbox, stringResource(Res.string.inbox_reports_no_unread_title), stringResource(Res.string.inbox_reports_no_unread_detail))
        shown.isEmpty() && state.shownFilter == InboxFilter.Failed ->
            EmptyState(Lucide.Inbox, stringResource(Res.string.inbox_no_failed_runs), stringResource(Res.string.inbox_no_failed_runs_detail))
        shown.isEmpty() && state.block == null -> EmptyState(
            Lucide.Inbox,
            stringResource(Res.string.inbox_reports_empty_title),
            stringResource(Res.string.inbox_reports_empty_detail),
            action = {
                Button(
                    stringResource(Res.string.inbox_open_automation),
                    onClick = { viewModel.openAutomation() },
                    variant = ButtonVariant.Secondary,
                    size = ButtonSize.Small,
                    leadingIcon = Lucide.CalendarClock,
                )
            },
        )
        else -> LazyColumn(
            Modifier.fillMaxSize(),
            state = runsList,
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            var lastDay: String? = null
            shown.forEach { run ->
                val day = dayHeading(run.at)
                if (day != lastDay) {
                    lastDay = day
                    item(key = "day-$day") { DayLabel(day) }
                }
                item(key = run.key) {
                    val unread = state.isUnread(run)
                    val readSwipe = when {
                        unread -> SwipeAction(stringResource(Res.string.inbox_mark_read), Lucide.Check, SwipeKind.Pin) { viewModel.setRead(run, read = true) }
                        state.canMarkUnread(run) ->
                            SwipeAction(stringResource(Res.string.inbox_mark_unread), Lucide.CircleDot, SwipeKind.Pin) { viewModel.setRead(run, read = false) }
                        else -> null
                    }
                    val dismissSwipe = SwipeAction(stringResource(Res.string.inbox_dismiss), Lucide.Trash2, SwipeKind.Delete) {
                        viewModel.dismissRun(run)
                    }
                    SwipeRow(start = readSwipe, end = dismissSwipe, shape = RoundedCornerShape(Theme[radii][radiusLarge])) { swipeActions ->
                        RunCard(
                            run = run,
                            name = state.nameOf(run),
                            unread = unread,
                            selected = selectedKey != null && selectedKey == run.key,
                            agentLabel = if (showAgentTag) profileLabel(run.bot) else null,
                            onClick = { viewModel.open(run) },
                            onLongClick = { onLongClick(run) },
                            onDismiss = { viewModel.dismissRun(run) },
                            modifier = swipeActions,
                            fetching = state.fetching?.key == run.key,
                        )
                    }
                }
            }
            if (state.more || state.moreError != null) {
                item(key = "more") { MoreRow(state.loadingMore, state.moreError, onClick = viewModel::loadMore) }
            }
        }
    }
}

/** A report's long press / context menu. */
@Composable
private fun RunMenu(
    run: InboxRun?,
    name: String,
    unread: Boolean,
    canMarkUnread: Boolean,
    onDismiss: () -> Unit,
    onAsk: (InboxRun) -> Unit,
    onContinue: (InboxRun) -> Unit,
    onSetRead: (InboxRun, Boolean) -> Unit,
    onCopy: (InboxRun) -> Unit,
    onManageJob: (InboxRun) -> Unit,
    onDismissRun: (InboxRun) -> Unit,
) {
    var shown by remember { mutableStateOf(run) }
    var shownName by remember { mutableStateOf(name) }
    if (run != null) {
        shown = run
        shownName = name
    }
    BottomSheet(visible = run != null, onDismiss = onDismiss) {
        val r = shown ?: return@BottomSheet
        SheetHeader(shownName, runWhen(r.failed, timeLabel(r.at)))
        SheetAction(stringResource(Res.string.inbox_ask_about_this), Lucide.MessageSquarePlus, onClick = { onAsk(r) })
        if (r.session != null) SheetAction(stringResource(runChatLabel(r)), Lucide.MessageSquareReply, onClick = { onContinue(r) })
        when {
            unread -> SheetAction(stringResource(Res.string.inbox_mark_read), Lucide.Check, onClick = { onSetRead(r, true) })
            canMarkUnread -> SheetAction(stringResource(Res.string.inbox_mark_unread), Lucide.CircleDot, onClick = { onSetRead(r, false) })
        }
        SheetAction(stringResource(Res.string.inbox_copy), Lucide.Copy, onClick = { onCopy(r) })
        SheetAction(stringResource(Res.string.inbox_manage_job), Lucide.CalendarClock, onClick = { onManageJob(r) })
        SheetAction(stringResource(Res.string.inbox_dismiss), Lucide.Trash2, destructive = true, onClick = { onDismissRun(r) })
    }
}

/** Automatic filter chips for Reports: All · Unread · Failed (when > 0) · per-Agent (when >= 2 agents). */
@Composable
private fun FilterChips(
    state: InboxUiState,
    profileLabel: (String) -> String,
    onSelect: (InboxFilter) -> Unit,
) {
    val agents = state.agents
    val unread = state.unread
    val failed = state.failed
    val selected = state.shownFilter
    if (!showsChips(agents.size, unread, failed, selected)) return
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Chip(
            stringResource(Res.string.inbox_all),
            selected = selected == InboxFilter.All,
            onClick = { onSelect(InboxFilter.All) },
            count = state.runs.size.takeIf { it > 0 },
        )
        if (unread > 0 || selected == InboxFilter.Unread) {
            Chip(
                stringResource(Res.string.inbox_filter_unread),
                selected = selected == InboxFilter.Unread,
                onClick = { onSelect(if (selected == InboxFilter.Unread) InboxFilter.All else InboxFilter.Unread) },
                count = unread.takeIf { it > 0 },
                countColor = Theme[colors][accentText],
            )
        }
        if (failed > 0) {
            Chip(
                stringResource(Res.string.inbox_failed),
                selected = selected == InboxFilter.Failed,
                onClick = { onSelect(if (selected == InboxFilter.Failed) InboxFilter.All else InboxFilter.Failed) },
                count = failed,
                countColor = Theme[colors][danger],
            )
        }
        if (agents.size >= 2) {
            agents.forEach { chip ->
                val filter = InboxFilter.Agent(chip.bot)
                Chip(
                    profileLabel(chip.bot),
                    selected = selected == filter,
                    onClick = { onSelect(if (selected == filter) InboxFilter.All else filter) },
                    count = chip.unread.takeIf { it > 0 },
                    countColor = Theme[colors][accentText],
                )
            }
        }
    }
}

@Composable
private fun BlockNotice(block: InboxBlock, onOpenSettings: () -> Unit) {
    val text = when (block) {
        InboxBlock.PushOff -> stringResource(Res.string.inbox_needs_push)
        InboxBlock.PluginOld -> stringResource(Res.string.inbox_needs_plugin, InboxViewModel.NEEDS_PLUGIN)
    }
    val action = stringResource(Res.string.inbox_open_settings)
    val shape = RoundedCornerShape(Theme[radii][radiusLarge])
    Column(
        Modifier
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .fillMaxWidth()
            .background(Theme[colors][surface], shape)
            .border(1.dp, Theme[colors][stroke], shape)
            .clickable(onClick = onOpenSettings)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(text, style = Theme[typography][bodySmall], color = Theme[colors][textSecondary])
        Text(action, style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.SemiBold), color = Theme[colors][accentText])
    }
}

@Composable
private fun DayLabel(day: String) {
    Text(
        day.uppercase(),
        style = Theme[typography][eyebrow],
        color = Theme[colors][textTertiary],
        modifier = Modifier.padding(start = 6.dp, top = 10.dp, bottom = 2.dp),
    )
}

/**
 * A run as a card: the job, when (and agent tag in multi-agent setups), the start of what it said, and an unread dot.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RunCard(
    run: InboxRun,
    name: String,
    unread: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDismiss: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    fetching: Boolean = false,
    selected: Boolean = false,
    agentLabel: String? = null,
) {
    val shape = RoundedCornerShape(Theme[radii][radiusLarge])
    val (tile, tint) = if (run.failed) Theme[colors][dangerSoft] to Theme[colors][danger] else Theme[colors][accentSoft] to Theme[colors][accentText]
    val borderColor = if (selected) Theme[colors][accent] else Theme[colors][stroke]
    val bgColor = if (selected) Theme[colors][surface2] else Theme[colors][surface]
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bgColor)
            .border(1.dp, borderColor, shape)
            .then(if (isDesktop) Modifier.onSecondaryPress(onPress = onLongClick) else Modifier)
            .combinedClickable(
                onClickLabel = stringResource(Res.string.inbox_read_named, name),
                onClick = onClick,
                onLongClickLabel = stringResource(Res.string.inbox_more_for_report),
                onLongClick = onLongClick,
            )
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(36.dp).background(tile, RoundedCornerShape(Theme[radii][radiusSmall])), contentAlignment = Alignment.Center) {
            if (fetching) Spinner(Modifier.size(16.dp), color = tint)
            else UnstyledIcon(if (run.failed) Lucide.TriangleAlert else Lucide.Inbox, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    name,
                    style = Theme[typography][body].copy(fontWeight = if (unread) FontWeight.SemiBold else FontWeight.Medium),
                    color = Theme[colors][text],
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (unread) {
                    val unreadLabel = stringResource(Res.string.inbox_unread)
                    Box(Modifier.size(8.dp).background(Theme[colors][accentText], CircleShape).clearAndSetSemantics { contentDescription = unreadLabel })
                }
            }
            val meta = buildString {
                if (!agentLabel.isNullOrBlank()) {
                    append(agentLabel)
                    append(" · ")
                }
                append(runWhen(run.failed, timeLabel(run.at)))
            }
            Text(
                meta,
                style = Theme[typography][code].copy(fontSize = 11.5.sp),
                color = if (run.failed) Theme[colors][danger] else Theme[colors][textMuted],
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                remember(run.text) { run.text.toPreview() },
                style = Theme[typography][bodySmall].copy(fontSize = 13.sp, lineHeight = 19.sp),
                color = Theme[colors][textSecondary],
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (isDesktop && onDismiss != null) {
            IconButton(
                Lucide.X,
                contentDescription = stringResource(Res.string.inbox_dismiss),
                onClick = onDismiss,
                tint = Theme[colors][textMuted],
                iconSize = 15.dp,
            )
        }
    }
}

/** The foot of the list: the reports before the oldest one shown, from the gateway. */
@Composable
private fun MoreRow(loading: Boolean, error: Words?, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (error != null) Text(error.text(), style = Theme[typography][bodySmall], color = Theme[colors][danger])
        Button(
            stringResource(
                when {
                    loading -> Res.string.inbox_loading
                    error != null -> Res.string.inbox_try_again
                    else -> Res.string.inbox_older_reports
                },
            ),
            onClick = onClick,
            variant = ButtonVariant.Ghost,
            size = ButtonSize.Small,
            enabled = !loading,
        )
    }
}

/**
 * One run in full, as Markdown, with quick actions to ask about it, open/continue its chat, or jump to the job in Automation.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RunView(
    run: InboxRun,
    name: String,
    loading: Boolean,
    note: RunNote?,
    onBack: () -> Unit,
    /** A whole report being fetched for [onAsk] or [onCopy], this one's or one asked for from the list. */
    fetching: ReportFetch? = null,
    onAsk: () -> Unit = {},
    onContinue: (() -> Unit)? = null,
    onCopy: () -> Unit = {},
    onDismiss: (() -> Unit)? = null,
    onManageJob: (() -> Unit)? = null,
    inline: Boolean = false,
) {
    val busy = fetching != null
    val subtitle = runWhen(run.failed, messageTime(run.at.toDouble(), uses24HourClock()))
    if (inline) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    name,
                    style = Theme[typography][body].copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                    color = Theme[colors][text],
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    subtitle,
                    style = Theme[typography][bodySmall].copy(fontSize = 12.5.sp),
                    color = if (run.failed) Theme[colors][danger] else Theme[colors][textTertiary],
                    maxLines = 1,
                )
            }
            if (onManageJob != null) {
                IconButton(Lucide.CalendarClock, contentDescription = stringResource(Res.string.inbox_manage_job), onClick = onManageJob, enabled = !busy)
            }
            IconButton(Lucide.Copy, contentDescription = stringResource(Res.string.inbox_copy_report), onClick = onCopy, enabled = !busy)
            if (onDismiss != null) {
                IconButton(Lucide.Trash2, contentDescription = stringResource(Res.string.inbox_dismiss), onClick = onDismiss, enabled = !busy)
            }
        }
    } else {
        SubpageHeader(name, onBack = onBack, subtitle = subtitle) {
            if (onManageJob != null) {
                IconButton(Lucide.CalendarClock, contentDescription = stringResource(Res.string.inbox_manage_job), onClick = onManageJob, enabled = !busy)
            }
            IconButton(Lucide.Copy, contentDescription = stringResource(Res.string.inbox_copy_report), onClick = onCopy, enabled = !busy)
            if (onDismiss != null) {
                IconButton(Lucide.Trash2, contentDescription = stringResource(Res.string.inbox_dismiss), onClick = onDismiss, enabled = !busy)
            }
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScrollWithBar()
            .padding(start = if (inline) 20.dp else 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                stringResource(Res.string.inbox_ask_about_this),
                onClick = onAsk,
                size = ButtonSize.Small,
                variant = ButtonVariant.Secondary,
                leadingIcon = Lucide.MessageSquarePlus,
                loading = fetching != null && fetching.key == run.key && fetching.ask,
                enabled = !busy,
            )
            if (onContinue != null) {
                Button(
                    stringResource(runChatLabel(run)),
                    onClick = onContinue,
                    size = ButtonSize.Small,
                    variant = ButtonVariant.Ghost,
                    leadingIcon = Lucide.MessageSquareReply,
                    enabled = !busy,
                )
            }
            if (onManageJob != null) {
                Button(
                    stringResource(Res.string.inbox_manage_job),
                    onClick = onManageJob,
                    size = ButtonSize.Small,
                    variant = ButtonVariant.Ghost,
                    leadingIcon = Lucide.CalendarClock,
                    enabled = !busy,
                )
            }
        }
        if (note != null) {
            Text(
                stringResource(
                    when (note) {
                        RunNote.Offline -> if (isDesktop) Res.string.inbox_note_offline_computer else Res.string.inbox_note_offline_phone
                        RunNote.Gone -> if (isDesktop) Res.string.inbox_note_gone_computer else Res.string.inbox_note_gone_phone
                        RunNote.Failed -> if (isDesktop) Res.string.inbox_note_failed_computer else Res.string.inbox_note_failed_phone
                    },
                ),
                style = Theme[typography][bodySmall],
                color = Theme[colors][textTertiary],
            )
        }
        if (run.truncated) {
            Text(
                stringResource(Res.string.inbox_truncated_notice),
                style = Theme[typography][bodySmall],
                color = Theme[colors][textTertiary],
            )
        }
        if (loading && run.text.isEmpty()) ListSkeleton() else MarkdownText(remember(run.text) { keepLineBreaks(run.text) })
    }
}

/** Inbox settings focused strictly on Action Inbox channel sources; scheduled job report toggles live in Automation. */
@Composable
internal fun FollowView(state: InboxUiState, viewModel: InboxActions) {
    SubpageHeader(
        stringResource(Res.string.inbox_channels_settings_title),
        onBack = viewModel::closeJobs,
        subtitle = stringResource(Res.string.inbox_channels_settings_subtitle),
    )
    val inboxChannels = state.inboxChannelJobs
    val channelSessions = state.channelSessions
    val registryManaged = remember(channelSessions) { channelSessions.any { it.registryManaged } }
    val matchedJobIds = remember(channelSessions) { channelSessions.mapNotNull { it.cronJobId.takeIf(String::isNotBlank) }.toSet() }
    val unmatchedChannelJobs = remember(inboxChannels, matchedJobIds, registryManaged) {
        if (registryManaged) emptyList() else inboxChannels.filterNot { it.id in matchedJobIds }
    }
    var pendingRemove by remember { mutableStateOf<InboxChannelSession?>(null) }
    val removeTarget = pendingRemove
    if (removeTarget != null) {
        val display = removeTarget.label.ifBlank { removeTarget.key }
        Dialog(
            visible = true,
            onDismissRequest = { pendingRemove = null },
            title = stringResource(Res.string.inbox_channel_remove_title, display),
            message = stringResource(Res.string.inbox_channel_remove_detail, display),
            actions = {
                Button(
                    stringResource(Res.string.common_cancel),
                    onClick = { pendingRemove = null },
                    variant = ButtonVariant.Ghost,
                    size = ButtonSize.Small,
                )
                Button(
                    stringResource(Res.string.inbox_channel_remove_confirm),
                    onClick = {
                        pendingRemove = null
                        viewModel.removeChannel(removeTarget, deleteCollector = true)
                    },
                    variant = ButtonVariant.Danger,
                    size = ButtonSize.Small,
                )
            },
        )
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "inbox-channels-header") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f)) {
                        DayLabel(stringResource(Res.string.inbox_channels_header))
                    }
                    Button(
                        text = stringResource(Res.string.inbox_add_source),
                        onClick = viewModel::startAddInboxSource,
                        variant = ButtonVariant.Secondary,
                        size = ButtonSize.Small,
                        leadingIcon = Lucide.Plus,
                    )
                }
                Text(
                    stringResource(Res.string.inbox_channels_subtitle),
                    style = Theme[typography][bodySmall].copy(fontSize = 12.5.sp),
                    color = Theme[colors][textTertiary],
                    modifier = Modifier.padding(start = 6.dp, bottom = 4.dp),
                )
            }
        }
        if (state.channelSessionsLoading && channelSessions.isEmpty()) {
            item(key = "inbox-channels-loading") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Spinner(Modifier.size(14.dp), color = Theme[colors][accentText])
                    Text(
                        stringResource(Res.string.inbox_channels_loading),
                        style = Theme[typography][bodySmall],
                        color = Theme[colors][textTertiary],
                    )
                }
            }
        } else if (channelSessions.isEmpty() && unmatchedChannelJobs.isEmpty()) {
            item(key = "inbox-channels-empty") {
                val emptyShape = RoundedCornerShape(Theme[radii][radiusLarge])
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(Theme[colors][surface], emptyShape)
                        .border(1.dp, Theme[colors][stroke], emptyShape)
                        .padding(14.dp),
                ) {
                    Text(
                        stringResource(Res.string.inbox_channels_empty),
                        style = Theme[typography][bodySmall],
                        color = Theme[colors][textSecondary],
                    )
                }
            }
        }
        items(channelSessions, key = { "cs-${it.key}" }) { channel ->
            val cronJob = inboxChannels.firstOrNull { it.id == channel.cronJobId }
            InboxChannelSessionCard(
                channel = channel,
                job = cronJob,
                toggling = channel.key in state.togglingChannels || (cronJob != null && cronJob.id in state.togglingJobIds),
                resetting = channel.key in state.resettingChannels,
                removing = channel.key in state.removingChannels,
                onToggle = { enabledNext -> viewModel.toggleChannel(channel, enabledNext) },
                onOpenSession = { viewModel.openChannelSession(channel) },
                onResetSession = { viewModel.resetChannelSession(channel) },
                onOpenSetup = { viewModel.openChannelSetupSession(channel) },
                onAskRemove = { pendingRemove = channel },
            )
        }
        items(unmatchedChannelJobs, key = { "ch-${it.profile ?: "default"}/${it.id}" }) { job ->
            InboxChannelSwitchRow(
                job = job,
                toggling = job.id in state.togglingJobIds,
                onToggle = { viewModel.toggleInboxChannel(job, it) },
            )
        }
        item(key = "automation-link") {
            val shape = RoundedCornerShape(Theme[radii][radiusLarge])
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .clip(shape)
                    .background(Theme[colors][surface])
                    .border(1.dp, Theme[colors][stroke], shape)
                    .clickable(onClick = { viewModel.openAutomation() })
                    .padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(36.dp).background(Theme[colors][accentSoft], RoundedCornerShape(Theme[radii][radiusSmall])),
                    contentAlignment = Alignment.Center,
                ) {
                    UnstyledIcon(Lucide.CalendarClock, contentDescription = null, tint = Theme[colors][accentText], modifier = Modifier.size(16.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(Res.string.inbox_open_automation),
                        style = Theme[typography][body].copy(fontWeight = FontWeight.Medium),
                        color = Theme[colors][text],
                    )
                    Text(
                        stringResource(Res.string.inbox_reports_empty_detail),
                        style = Theme[typography][bodySmall].copy(fontSize = 12.5.sp),
                        color = Theme[colors][textTertiary],
                    )
                }
            }
        }
    }
}

/** A run's start for a card: Markdown markup dropped, lines joined. */
private fun String.toPreview(): String = this
    .replace(Regex("```[^\\n]*\\n?"), "")
    .replace(Regex("(?m)^#{1,6}\\s+"), "")
    .replace(Regex("(\\*\\*|__)(.+?)\\1"), "$2")
    .replace(Regex("`([^`]+)`"), "$1")
    .replace(Regex("(?m)^\\s*([-*]|━+|-{3,})\\s*"), "")
    .replace(Regex("\\s+"), " ")
    .trim()

@Composable
private fun timeLabel(at: Long): String = messageTime(at.toDouble(), uses24HourClock())

/** A run's time, after "Failed" when it failed. */
@Composable
private fun runWhen(failed: Boolean, time: String): String = if (failed) stringResource(Res.string.inbox_failed_at, time) else time

/** Where a list was scrolled to: its first item showing, and how far that item is scrolled off the top. */
data class ListPlace(val index: Int = 0, val offset: Int = 0)

/** Where this list is, each time it moves. */
private fun LazyListState.places(): Flow<ListPlace> =
    snapshotFlow { ListPlace(firstVisibleItemIndex, firstVisibleItemScrollOffset) }.distinctUntilChanged()

/** Puts the list back at [place], unless it is there already. */
private suspend fun LazyListState.restore(place: ListPlace) {
    if (firstVisibleItemIndex == place.index && firstVisibleItemScrollOffset == place.offset) return
    scrollToItem(place.index, place.offset)
}

@Composable
private fun ActionChannelChips(
    channels: List<Pair<String, Int>>,
    totalCount: Int,
    selectedChannel: String?,
    onSelect: (String?) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Chip(
            text = "All",
            selected = selectedChannel == null,
            onClick = { onSelect(null) },
            count = totalCount.takeIf { it > 0 },
            countColor = Theme[colors][accentText],
        )
        channels.forEach { (channel, count) ->
            val isSelected = selectedChannel != null && selectedChannel.equals(channel, ignoreCase = true)
            Chip(
                text = channel,
                selected = isSelected,
                onClick = { onSelect(if (isSelected) null else channel) },
                count = count.takeIf { it > 0 },
                countColor = Theme[colors][accentText],
            )
        }
    }
}

@Composable
private fun ActionErrorBanner(error: String, onRetry: () -> Unit) {
    val shape = RoundedCornerShape(Theme[radii][radiusLarge])
    Column(
        Modifier
            .fillMaxWidth()
            .background(Theme[colors][surface], shape)
            .border(1.dp, Theme[colors][danger], shape)
            .clickable(onClick = onRetry)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(error, style = Theme[typography][bodySmall], color = Theme[colors][danger])
        Text("Tap to try again", style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.SemiBold), color = Theme[colors][accentText])
    }
}

@Composable
internal fun ActionIssueCard(
    item: ActionInboxItem,
    onClick: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
) {
    val shape = RoundedCornerShape(Theme[radii][radiusLarge])
    val hasBounce = !item.bounceError.isNullOrBlank() || item.isError
    val borderColor = when {
        selected -> Theme[colors][accent]
        hasBounce -> Theme[colors][danger]
        item.isRunning || item.isReplied -> Theme[colors][accentText].copy(alpha = 0.65f)
        item.isOpen -> Theme[colors][accentText].copy(alpha = 0.45f)
        else -> Theme[colors][stroke]
    }
    val bgColor = if (selected) Theme[colors][surface2] else Theme[colors][surface]
    val innerBg = if (selected) Theme[colors][surface] else Theme[colors][surface2]
    val (tileBg, tileTint) = when {
        hasBounce -> Theme[colors][dangerSoft] to Theme[colors][danger]
        item.channel.contains("mail", ignoreCase = true) -> Theme[colors][accentSoft] to Theme[colors][accentText]
        else -> Theme[colors][accentSoft] to Theme[colors][accentText]
    }
    val channelIcon = when {
        hasBounce -> Lucide.TriangleAlert
        item.channel.contains("mail", ignoreCase = true) -> Lucide.Mail
        item.channel.contains("lark", ignoreCase = true) -> Lucide.MessageSquare
        else -> Lucide.MessageCircle
    }
    val recommended = item.options.firstOrNull { it.recommended } ?: item.options.firstOrNull()

    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bgColor)
            .border(1.dp, borderColor, shape)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(36.dp)
                    .background(tileBg, RoundedCornerShape(Theme[radii][radiusSmall])),
                contentAlignment = Alignment.Center,
            ) {
                if (item.isRunning) {
                    Spinner(Modifier.size(16.dp), color = Theme[colors][accentText])
                } else {
                    UnstyledIcon(channelIcon, contentDescription = null, tint = tileTint, modifier = Modifier.size(16.dp))
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        item.channel,
                        style = Theme[typography][code].copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                        color = Theme[colors][accentText],
                        modifier = Modifier
                            .background(Theme[colors][accentSoft], RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                    Text(
                        item.sender,
                        style = Theme[typography][body].copy(fontWeight = FontWeight.SemiBold),
                        color = Theme[colors][text],
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (item.mergedCount > 1) {
                        Text(
                            "${item.mergedCount} merged",
                            style = Theme[typography][code].copy(fontSize = 10.5.sp, fontWeight = FontWeight.Medium),
                            color = Theme[colors][onAccent],
                            modifier = Modifier
                                .background(Theme[colors][accent], CircleShape)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val timePart = item.timeLabel.ifBlank { if (item.created > 0) timeLabel(item.created) else "" }
                    if (timePart.isNotBlank()) {
                        Text(
                            timePart,
                            style = Theme[typography][code].copy(fontSize = 11.5.sp),
                            color = Theme[colors][textMuted],
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    when {
                        item.isRunning -> Text(
                            "Running in background...",
                            style = Theme[typography][code].copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                            color = Theme[colors][accentText],
                            singleLine = true,
                            overflow = TextOverflow.Ellipsis,
                        )
                        item.isReplied -> Text(
                            "Miller replied",
                            style = Theme[typography][code].copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                            color = Theme[colors][accentText],
                            singleLine = true,
                            overflow = TextOverflow.Ellipsis,
                        )
                        item.isError -> Text(
                            "Execution failed",
                            style = Theme[typography][code].copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                            color = Theme[colors][danger],
                            singleLine = true,
                            overflow = TextOverflow.Ellipsis,
                        )
                        else -> Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Box(Modifier.size(7.dp).background(Theme[colors][accent], CircleShape))
                            Text(
                                "Needs action",
                                style = Theme[typography][code].copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                                color = Theme[colors][accentText],
                                singleLine = true,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            if (!item.isRunning) {
                if (isDesktop) {
                    IconButton(
                        Lucide.X,
                        contentDescription = stringResource(Res.string.inbox_dismiss),
                        onClick = onDismiss,
                        tint = Theme[colors][textMuted],
                        iconSize = 15.dp,
                    )
                } else if (item.isReplied || item.isError) {
                    Button(
                        text = "Done",
                        onClick = onDismiss,
                        variant = ButtonVariant.Ghost,
                        size = ButtonSize.Small,
                        leadingIcon = Lucide.Check,
                    )
                }
            }
        }

        if (!item.bounceError.isNullOrBlank()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Theme[colors][dangerSoft], RoundedCornerShape(Theme[radii][radiusSmall]))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                UnstyledIcon(Lucide.TriangleAlert, contentDescription = null, tint = Theme[colors][danger], modifier = Modifier.size(14.dp))
                Text(
                    "Execution error: ${item.bounceError}",
                    style = Theme[typography][bodySmall].copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                    color = Theme[colors][danger],
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Text(
            item.summary,
            style = Theme[typography][bodySmall].copy(fontSize = 13.5.sp, lineHeight = 19.sp),
            color = Theme[colors][textSecondary],
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )

        if (item.isRunning) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Theme[colors][accentSoft], RoundedCornerShape(Theme[radii][radiusSmall]))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spinner(Modifier.size(13.dp), color = Theme[colors][accentText])
                val cmdDesc = item.lastDraft.takeIf { it.isNotBlank() } ?: "Option ${item.selectedOption.ifBlank { "A" }}"
                Text(
                    "Running in ${item.channel} session: $cmdDesc",
                    style = Theme[typography][bodySmall].copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium),
                    color = Theme[colors][accentText],
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else if (item.hasReply) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(if (item.isError) Theme[colors][dangerSoft] else innerBg, RoundedCornerShape(Theme[radii][radiusSmall]))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (item.isError) "Error from Miller" else "Reply from Miller",
                        style = Theme[typography][code].copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold),
                        color = if (item.isError) Theme[colors][danger] else Theme[colors][accentText],
                    )
                    if (item.replyAt > 0) {
                        Text(
                            timeLabel(item.replyAt),
                            style = Theme[typography][code].copy(fontSize = 10.5.sp),
                            color = Theme[colors][textMuted],
                        )
                    }
                }
                Text(
                    item.agentReply,
                    style = Theme[typography][bodySmall].copy(fontSize = 12.5.sp, lineHeight = 18.sp),
                    color = Theme[colors][text],
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else if (recommended != null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(innerBg, RoundedCornerShape(Theme[radii][radiusSmall]))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                UnstyledIcon(Lucide.Sparkles, contentDescription = null, tint = Theme[colors][accentText], modifier = Modifier.size(14.dp))
                Text(
                    "Recommended (${recommended.key}): ${recommended.label}",
                    style = Theme[typography][bodySmall].copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium),
                    color = Theme[colors][text],
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * One Action Inbox item in full, matching [RunView]'s layout: inline on Desktop wide split-view,
 * or full-screen with a back button on Mobile / narrow windows.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ActionItemView(
    item: ActionInboxItem,
    onBack: () -> Unit,
    onSubmit: (ActionInboxItem, String, String) -> Unit,
    onDismissItem: (ActionInboxItem) -> Unit,
    onEscalateToChat: (ActionInboxItem) -> Unit,
    inline: Boolean = false,
) {
    val options = item.options.ifEmpty {
        listOf(
            ActionOption(key = "A", label = "Handle as recommended", recommended = true, draft = "Accepted and processing this request."),
            ActionOption(key = "B", label = "Remind me later", recommended = false, draft = "Set a reminder for 2 hours later."),
            ActionOption(key = "C", label = "Archive / Dismiss", recommended = false, draft = "Marked as reviewed; no reply needed."),
        )
    }
    val initialOption = remember(item.id) {
        options.firstOrNull { it.recommended } ?: options.first()
    }
    var selectedKey by remember(item.id) { mutableStateOf(initialOption.key) }
    var showRaw by remember(item.id) { mutableStateOf(false) }
    var showOptions by remember(item.id, item.hasReply) { mutableStateOf(!item.hasReply) }
    val draftState = rememberTextFieldState(initialOption.draft)
    val followupState = rememberTextFieldState("")

    val title = item.sender.ifBlank { item.channel }
    val timePart = item.timeLabel.ifBlank { if (item.created > 0) messageTime(item.created.toDouble(), uses24HourClock()) else "" }
    val subtitle = buildString {
        append(item.channel)
        if (timePart.isNotBlank()) append(" · $timePart")
        if (item.mergedCount > 1) append(" · ${item.mergedCount} merged")
    }
    val hasError = !item.bounceError.isNullOrBlank() || item.isError

    if (inline) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = Theme[typography][body].copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                    color = Theme[colors][text],
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    subtitle,
                    style = Theme[typography][bodySmall].copy(fontSize = 12.5.sp),
                    color = if (hasError) Theme[colors][danger] else Theme[colors][textTertiary],
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                Lucide.MessageSquarePlus,
                contentDescription = stringResource(Res.string.inbox_action_open_in_chat),
                onClick = { onEscalateToChat(item) },
            )
            if (!item.isRunning) {
                IconButton(
                    Lucide.Check,
                    contentDescription = stringResource(Res.string.inbox_dismiss),
                    onClick = { onDismissItem(item) },
                )
            }
        }
    } else {
        SubpageHeader(title, onBack = onBack, subtitle = subtitle) {
            IconButton(
                Lucide.MessageSquarePlus,
                contentDescription = stringResource(Res.string.inbox_action_open_in_chat),
                onClick = { onEscalateToChat(item) },
            )
            if (!item.isRunning) {
                IconButton(
                    Lucide.Check,
                    contentDescription = stringResource(Res.string.inbox_dismiss),
                    onClick = { onDismissItem(item) },
                )
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScrollWithBar()
            .padding(start = if (inline) 20.dp else 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                text = stringResource(Res.string.inbox_action_open_in_chat),
                onClick = { onEscalateToChat(item) },
                variant = ButtonVariant.Secondary,
                size = ButtonSize.Small,
                leadingIcon = Lucide.MessageSquarePlus,
            )
            if (!item.isRunning) {
                Button(
                    text = if (item.hasReply) "Done · Remove from Inbox" else stringResource(Res.string.inbox_dismiss),
                    onClick = { onDismissItem(item) },
                    variant = ButtonVariant.Ghost,
                    size = ButtonSize.Small,
                    leadingIcon = Lucide.Check,
                )
            }
        }

        Column(
            Modifier
                .fillMaxWidth()
                .background(Theme[colors][surface2], RoundedCornerShape(Theme[radii][radiusLarge]))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                item.summary,
                style = Theme[typography][bodySmall].copy(fontSize = 13.5.sp, lineHeight = 20.sp),
                color = Theme[colors][text],
            )
            if (item.rawText.isNotBlank() && item.rawText != item.summary) {
                Text(
                    if (showRaw) "Hide full context" else "View full context (${item.mergedCount} messages)",
                    style = Theme[typography][bodySmall].copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                    color = Theme[colors][accentText],
                    modifier = Modifier.clickable { showRaw = !showRaw }.padding(vertical = 2.dp),
                )
                if (showRaw) {
                    Text(
                        item.rawText,
                        style = Theme[typography][code].copy(fontSize = 11.5.sp, lineHeight = 17.sp),
                        color = Theme[colors][textSecondary],
                    )
                }
            }
        }

        if (!item.bounceError.isNullOrBlank()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Theme[colors][dangerSoft], RoundedCornerShape(Theme[radii][radiusLarge]))
                    .border(1.dp, Theme[colors][danger], RoundedCornerShape(Theme[radii][radiusLarge]))
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                UnstyledIcon(Lucide.TriangleAlert, contentDescription = null, tint = Theme[colors][danger], modifier = Modifier.size(16.dp))
                Text(
                    "Execution error: ${item.bounceError}",
                    style = Theme[typography][bodySmall].copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium),
                    color = Theme[colors][danger],
                )
            }
        }

        if (item.isRunning) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Theme[colors][accentSoft], RoundedCornerShape(Theme[radii][radiusLarge]))
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spinner(Modifier.size(16.dp), color = Theme[colors][accentText])
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "Miller is processing in the ${item.channel} session...",
                        style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.SemiBold),
                        color = Theme[colors][accentText],
                    )
                    if (item.lastDraft.isNotBlank()) {
                        Text(
                            item.lastDraft,
                            style = Theme[typography][bodySmall].copy(fontSize = 12.sp),
                            color = Theme[colors][textSecondary],
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        if (item.hasReply) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(if (item.isError) Theme[colors][dangerSoft] else Theme[colors][accentSoft], RoundedCornerShape(Theme[radii][radiusLarge]))
                    .border(1.dp, if (item.isError) Theme[colors][danger] else Theme[colors][accentText].copy(alpha = 0.45f), RoundedCornerShape(Theme[radii][radiusLarge]))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (item.isError) "EXECUTION ERROR" else "REPLY FROM MILLER (${item.channel.uppercase()})",
                        style = Theme[typography][eyebrow],
                        color = if (item.isError) Theme[colors][danger] else Theme[colors][accentText],
                    )
                    if (item.replyAt > 0) {
                        Text(
                            timeLabel(item.replyAt),
                            style = Theme[typography][code].copy(fontSize = 11.sp),
                            color = Theme[colors][textMuted],
                        )
                    }
                }
                MarkdownText(
                    remember(item.agentReply) { keepLineBreaks(item.agentReply) },
                    textStyle = Theme[typography][bodySmall].copy(fontSize = 13.5.sp, lineHeight = 20.sp),
                )
            }

            if (!item.isRunning) {
                TextField(
                    state = followupState,
                    label = "Reply to Miller (e.g. Send now / Change time to 2 PM)",
                    placeholder = "Enter follow-up instructions...",
                    singleLine = false,
                    maxLines = 4,
                )
                Button(
                    text = "Send follow-up",
                    onClick = {
                        val txt = followupState.text.toString().trim()
                        if (txt.isNotEmpty()) {
                            followupState.edit { replace(0, length, "") }
                            onSubmit(item, "FOLLOWUP", txt)
                        }
                    },
                    enabled = followupState.text.toString().isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                    variant = ButtonVariant.Primary,
                    size = ButtonSize.Medium,
                    leadingIcon = Lucide.Send,
                )
                Text(
                    if (showOptions) "Hide A/B/C options" else "Or choose option A/B/C",
                    style = Theme[typography][bodySmall].copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                    color = Theme[colors][accentText],
                    modifier = Modifier.clickable { showOptions = !showOptions }.padding(vertical = 2.dp),
                )
            }
        }

        if (!item.isRunning && showOptions) {
            Text(
                "CHOOSE AN ACTION",
                style = Theme[typography][eyebrow],
                color = Theme[colors][textTertiary],
            )

            options.forEach { opt ->
                val isSelected = selectedKey == opt.key
                val shape = RoundedCornerShape(Theme[radii][radiusLarge])
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(if (isSelected) Theme[colors][accentSoft] else Theme[colors][surface])
                        .border(if (isSelected) 1.5.dp else 1.dp, if (isSelected) Theme[colors][accentText] else Theme[colors][stroke], shape)
                        .clickable {
                            selectedKey = opt.key
                            draftState.edit { replace(0, length, opt.draft) }
                        }
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(26.dp)
                            .background(if (isSelected) Theme[colors][accent] else Theme[colors][surface2], CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            opt.key,
                            style = Theme[typography][code].copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                            color = if (isSelected) Theme[colors][onAccent] else Theme[colors][textSecondary],
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                opt.label,
                                style = Theme[typography][bodySmall].copy(
                                    fontSize = 13.5.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                ),
                                color = Theme[colors][text],
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (opt.recommended) {
                                Text(
                                    "Recommended",
                                    style = Theme[typography][code].copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                                    color = Theme[colors][accentText],
                                )
                            }
                        }
                    }
                }
            }

            TextField(
                state = draftState,
                label = "Response or instructions for Miller (editable before sending)",
                placeholder = "Enter a reply or instructions...",
                singleLine = false,
                maxLines = 4,
            )

            Button(
                text = "Send to Miller ($selectedKey)",
                onClick = { onSubmit(item, selectedKey, draftState.text.toString()) },
                modifier = Modifier.fillMaxWidth(),
                variant = ButtonVariant.Primary,
                size = ButtonSize.Medium,
                leadingIcon = Lucide.Send,
            )
        }
    }
}

@Composable
private fun UndoActionBanner(
    undo: PendingInboxUndo,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(Theme[radii][radiusLarge])
    val actionDesc = when (undo.kind) {
        PendingUndoKind.Act -> "Executing (${undo.option ?: "A"}) for ${undo.item.sender}..."
        PendingUndoKind.Dismiss -> "Dismissed ${undo.item.sender}"
    }
    Row(
        modifier
            .fillMaxWidth()
            .background(Theme[colors][surface], shape)
            .border(1.dp, Theme[colors][accentText], shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            actionDesc,
            style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.Medium),
            color = Theme[colors][text],
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Button(
            text = "Undo",
            onClick = onUndo,
            variant = ButtonVariant.Secondary,
            size = ButtonSize.Small,
            leadingIcon = Lucide.RotateCcw,
        )
    }
}

@Composable
private fun InboxChannelSessionCard(
    channel: InboxChannelSession,
    job: CronJob?,
    toggling: Boolean,
    resetting: Boolean,
    removing: Boolean,
    onToggle: (Boolean) -> Unit,
    onOpenSession: () -> Unit,
    onResetSession: () -> Unit,
    onOpenSetup: () -> Unit,
    onAskRemove: () -> Unit,
) {
    val shape = RoundedCornerShape(Theme[radii][radiusLarge])
    val displayLabel = channel.label.ifBlank { channel.key.uppercase() }
    val isActive = if (channel.registryManaged) {
        channel.isEnabled && !channel.isDraft
    } else {
        job?.let { it.enabled && !it.paused } ?: channel.isEnabled
    }
    val showToggle = (channel.registryManaged && channel.canToggle) || (!channel.registryManaged && job != null)
    val channelIcon = when (channel.icon.lowercase()) {
        "mail" -> Lucide.Mail
        "message-square" -> Lucide.MessageSquare
        "zap" -> Lucide.Zap
        "globe" -> Lucide.Globe
        "bell" -> Lucide.BellRing
        "inbox" -> Lucide.Inbox
        "radio" -> Lucide.PlugZap
        else -> when {
            channel.key.contains("mail", ignoreCase = true) -> Lucide.Mail
            channel.key.contains("lark", ignoreCase = true) || channel.key.contains("slack", ignoreCase = true) -> Lucide.MessageSquare
            else -> Lucide.Zap
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Theme[colors][surface])
            .border(1.dp, Theme[colors][stroke], shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(36.dp)
                    .background(if (isActive) Theme[colors][accentSoft] else Theme[colors][surface2], RoundedCornerShape(Theme[radii][radiusSmall])),
                contentAlignment = Alignment.Center,
            ) {
                if (toggling || removing) {
                    Spinner(Modifier.size(16.dp), color = Theme[colors][accentText])
                } else {
                    UnstyledIcon(
                        channelIcon,
                        contentDescription = null,
                        tint = if (isActive) Theme[colors][accentText] else Theme[colors][textTertiary],
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    displayLabel,
                    style = Theme[typography][body].copy(fontWeight = FontWeight.SemiBold),
                    color = Theme[colors][text],
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val statusLabel = when {
                    channel.isDraft -> stringResource(Res.string.inbox_channel_draft)
                    channel.isError -> stringResource(Res.string.inbox_channel_error)
                    isActive -> stringResource(Res.string.inbox_channel_active)
                    else -> stringResource(Res.string.inbox_channel_paused)
                }
                val sched = channel.scheduleLabel.takeIf { it.isNotBlank() && it != "?" }
                    ?: job?.scheduleDisplay?.takeIf { it.isNotBlank() && it != "?" }
                val statusColor = when {
                    channel.isError -> Theme[colors][danger]
                    isActive -> Theme[colors][accentText]
                    else -> Theme[colors][textTertiary]
                }
                Text(
                    if (sched != null) "$statusLabel · $sched" else statusLabel,
                    style = Theme[typography][bodySmall].copy(fontSize = 12.sp),
                    color = statusColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (showToggle) {
                Box(
                    Modifier.toggleable(
                        value = isActive,
                        enabled = !toggling && !removing,
                        role = Role.Switch,
                        onValueChange = onToggle,
                    ),
                ) {
                    Switch(isActive)
                }
            }
        }

        Column(
            Modifier
                .fillMaxWidth()
                .background(Theme[colors][surface2], RoundedCornerShape(Theme[radii][radiusSmall]))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    channel.sessionTitle.ifBlank { "Inbox · $displayLabel" },
                    style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.SemiBold),
                    color = Theme[colors][text],
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    when {
                        channel.isDraft -> "Draft"
                        channel.exists && channel.sessionId.isNotBlank() -> "Hidden session"
                        else -> "Ready"
                    },
                    style = Theme[typography][code].copy(fontSize = 10.5.sp, fontWeight = FontWeight.Medium),
                    color = if (channel.exists) Theme[colors][accentText] else Theme[colors][textMuted],
                )
            }
            if (channel.exists && channel.sessionId.isNotBlank()) {
                val shortSid = channel.sessionId.take(12)
                val milli = (channel.costUsd * 1000.0).roundToInt()
                val whole = milli / 1000
                val frac = (milli % 1000).toString().padStart(3, '0')
                val lastAt = if (channel.lastActivityAt > 0) " · ${timeLabel(channel.lastActivityAt)}" else ""
                val msgLabel = if (channel.messageCount == 1) "1 msg" else "${channel.messageCount} msgs"
                Text(
                    "$msgLabel · ID $shortSid · $$whole.$frac$lastAt",
                    style = Theme[typography][code].copy(fontSize = 11.sp),
                    color = Theme[colors][textSecondary],
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Text(
                    "No conversation yet — a hidden session will start on the first action.",
                    style = Theme[typography][bodySmall].copy(fontSize = 11.5.sp),
                    color = Theme[colors][textTertiary],
                )
            }
            val alertText = channel.warning.ifBlank { channel.lastError }
            if (alertText.isNotBlank()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    UnstyledIcon(Lucide.TriangleAlert, contentDescription = null, tint = Theme[colors][danger], modifier = Modifier.size(13.dp))
                    Text(
                        alertText,
                        style = Theme[typography][bodySmall].copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
                        color = Theme[colors][danger],
                    )
                }
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (channel.isDraft) {
                Button(
                    text = stringResource(Res.string.inbox_channel_resume_setup),
                    onClick = onOpenSetup,
                    enabled = !removing,
                    modifier = Modifier.weight(1f),
                    variant = ButtonVariant.Primary,
                    size = ButtonSize.Small,
                    leadingIcon = Lucide.Wrench,
                )
            } else {
                Button(
                    text = stringResource(Res.string.inbox_channel_view_session),
                    onClick = onOpenSession,
                    enabled = !removing && channel.sessionId.isNotBlank(),
                    modifier = Modifier.weight(1f),
                    variant = ButtonVariant.Secondary,
                    size = ButtonSize.Small,
                    leadingIcon = Lucide.MessageSquare,
                )
                Button(
                    text = if (resetting) stringResource(Res.string.inbox_channel_resetting) else stringResource(Res.string.inbox_channel_reset_session),
                    onClick = onResetSession,
                    enabled = !resetting && !removing && (channel.exists || channel.sessionId.isNotBlank()),
                    loading = resetting,
                    modifier = Modifier.weight(1f),
                    variant = ButtonVariant.Ghost,
                    size = ButtonSize.Small,
                    leadingIcon = Lucide.RotateCcw,
                )
                IconButton(
                    Lucide.Wrench,
                    contentDescription = stringResource(Res.string.inbox_channel_configure, displayLabel),
                    onClick = onOpenSetup,
                    enabled = !removing,
                    iconSize = 17.dp,
                )
            }
            IconButton(
                Lucide.Trash2,
                contentDescription = stringResource(Res.string.inbox_channel_remove, displayLabel),
                onClick = onAskRemove,
                enabled = !removing && !toggling,
                tint = Theme[colors][danger],
                iconSize = 17.dp,
            )
        }
    }
}

@Composable
private fun InboxChannelSwitchRow(
    job: CronJob,
    toggling: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    val shape = RoundedCornerShape(Theme[radii][radiusLarge])
    val isActive = job.enabled && !job.paused
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Theme[colors][surface])
            .border(1.dp, Theme[colors][stroke], shape)
            .toggleable(
                value = isActive,
                enabled = !toggling,
                role = Role.Switch,
                onValueChange = onToggle,
            )
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(36.dp)
                .background(if (isActive) Theme[colors][accentSoft] else Theme[colors][surface2], RoundedCornerShape(Theme[radii][radiusSmall])),
            contentAlignment = Alignment.Center,
        ) {
            if (toggling) {
                Spinner(Modifier.size(16.dp), color = Theme[colors][accentText])
            } else {
                UnstyledIcon(
                    Lucide.Zap,
                    contentDescription = null,
                    tint = if (isActive) Theme[colors][accentText] else Theme[colors][textTertiary],
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                job.displayName,
                style = Theme[typography][body].copy(fontWeight = FontWeight.Medium),
                color = Theme[colors][text],
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val statusLabel = if (isActive) "Enabled" else "Paused"
            val sched = job.scheduleDisplay.takeIf { it.isNotBlank() && it != "?" }
            Text(
                if (sched != null) "$statusLabel · $sched" else statusLabel,
                style = Theme[typography][bodySmall].copy(fontSize = 12.5.sp),
                color = if (isActive) Theme[colors][accentText] else Theme[colors][textTertiary],
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Switch(isActive)
    }
}
