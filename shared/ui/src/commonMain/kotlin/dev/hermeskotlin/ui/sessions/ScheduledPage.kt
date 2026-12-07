package dev.hermeskotlin.ui.sessions

import dev.hermeskotlin.ui.PageFoot
import dev.hermeskotlin.ui.arrowFocus
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.key
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.snapshotFlow
import com.composables.icons.lucide.AppWindow
import com.composables.icons.lucide.Copy
import com.composables.icons.lucide.FileText
import com.composables.icons.lucide.Search
import com.composables.icons.lucide.Square
import com.composables.icons.lucide.SquareTerminal
import dev.hermeskotlin.core.inbox.Follow
import dev.hermeskotlin.core.inbox.keepLineBreaks
import dev.hermeskotlin.core.profiles.Profile
import dev.hermeskotlin.designsystem.rememberHoverIndication
import dev.hermeskotlin.designsystem.components.BottomSheet
import dev.hermeskotlin.designsystem.components.Chip
import dev.hermeskotlin.designsystem.components.MarkdownText
import dev.hermeskotlin.designsystem.components.SegmentedControl
import dev.hermeskotlin.designsystem.components.SheetHeader
import dev.hermeskotlin.designsystem.components.TextField
import dev.hermeskotlin.designsystem.components.verticalScrollWithBar
import dev.hermeskotlin.ui.components.messageTime
import dev.hermeskotlin.ui.components.uses24HourClock

import dev.hermeskotlin.designsystem.components.handCursor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import dev.hermeskotlin.core.cron.DeliveryTarget
import dev.hermeskotlin.core.cron.Routines
import dev.hermeskotlin.designsystem.components.MinTouchTarget
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import dev.hermeskotlin.designsystem.components.ScrollbarBox
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.hermeskotlin.ui.CopyableOnDesktop
import dev.hermeskotlin.ui.isDesktop
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composables.icons.lucide.MessageSquare
import com.composables.icons.lucide.Send
import com.composables.icons.lucide.TriangleAlert
import com.composeunstyled.UnstyledIcon
import dev.hermeskotlin.designsystem.accentSoft
import dev.hermeskotlin.designsystem.accentText
import dev.hermeskotlin.designsystem.code
import dev.hermeskotlin.designsystem.components.Spinner
import dev.hermeskotlin.designsystem.dangerSoft
import dev.hermeskotlin.designsystem.eyebrow
import dev.hermeskotlin.designsystem.radiusLarge
import dev.hermeskotlin.designsystem.radiusSmall
import dev.hermeskotlin.designsystem.surface
import dev.hermeskotlin.designsystem.surface2
import dev.hermeskotlin.designsystem.textMuted
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.CalendarClock
import com.composables.icons.lucide.CloudOff
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Pause
import com.composables.icons.lucide.Pencil
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.RefreshCw
import com.composables.icons.lucide.Trash2
import com.composables.icons.lucide.Zap
import com.composeunstyled.Text
import com.composeunstyled.theme.Theme
import dev.hermeskotlin.core.cron.CronJob
import dev.hermeskotlin.core.cron.missedLastFire
import dev.hermeskotlin.core.cron.problem
import dev.hermeskotlin.core.gateway.SavedGateway
import dev.hermeskotlin.core.sessions.SessionSummary
import dev.hermeskotlin.designsystem.body
import dev.hermeskotlin.designsystem.bodySmall
import dev.hermeskotlin.designsystem.caption
import dev.hermeskotlin.designsystem.colors
import dev.hermeskotlin.designsystem.components.Button
import dev.hermeskotlin.designsystem.components.ButtonSize
import dev.hermeskotlin.designsystem.components.ButtonVariant
import dev.hermeskotlin.designsystem.components.Dialog
import dev.hermeskotlin.designsystem.components.IconButton
import dev.hermeskotlin.designsystem.danger
import dev.hermeskotlin.designsystem.radii
import dev.hermeskotlin.designsystem.radiusMedium
import dev.hermeskotlin.designsystem.stroke
import dev.hermeskotlin.designsystem.success
import dev.hermeskotlin.designsystem.text
import dev.hermeskotlin.designsystem.textSecondary
import dev.hermeskotlin.designsystem.textTertiary
import dev.hermeskotlin.designsystem.typography
import dev.hermeskotlin.ui.PlatformBackHandler
import dev.hermeskotlin.ui.components.EmptyState
import dev.hermeskotlin.ui.components.ListSkeleton
import kotlinx.coroutines.delay
import org.koin.compose.viewmodel.koinViewModel
import dev.hermeskotlin.ui.resources.*
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The sidebar's Scheduled page: the gateway's cron jobs, and inside a job its runs. A run is a chat,
 * so it opens like any other session, but only from its job. With an [owner] it is that bot's
 * Routines: the jobs it runs as itself, each reporting to its chat if the user likes.
 */
@Composable
internal fun ScheduledPage(
    gateway: SavedGateway,
    visible: Boolean,
    selectedId: String?,
    onBack: () -> Unit,
    onOpenRun: (SessionSummary) -> Unit,
    onSessionExpired: () -> Unit,
    owner: RoutineOwner? = null,
    profiles: List<Profile> = emptyList(),
    /** Optional deep-link target profile to pre-filter Automation to. */
    initialProfile: String? = null,
    /** Optional deep-link job id or `<profile>/<jobId>` key to open directly. */
    initialJobKey: String? = null,
    /** Called once [initialProfile] / [initialJobKey] have been consumed by the view model. */
    onConsumedTarget: () -> Unit = {},
    /** Opens a run in a window of its own (a desktop's Ctrl+click or menu), where one can open. */
    onPopOutRun: ((SessionSummary) -> Unit)? = null,
    // Each bot's routines keep their own page state, apart from the full list's.
    viewModel: ScheduledViewModel = koinViewModel(key = owner?.let { "routines-${it.profile}" }),
) {
    val state = viewModel.state.collectAsStateWithLifecycle().value
    val job = state.openJob

    LaunchedEffect(gateway, owner) { viewModel.bind(gateway, owner) }
    LaunchedEffect(Unit) { viewModel.refresh() }
    DisposableEffect(visible) {
        viewModel.setVisible(visible)
        onDispose { viewModel.setVisible(false) }
    }
    LaunchedEffect(gateway, initialProfile, initialJobKey) {
        if (initialProfile != null || initialJobKey != null) {
            val keyProfile = initialJobKey?.substringBefore('/', missingDelimiterValue = "")?.takeIf { it.isNotBlank() }
            val keyJobId = initialJobKey?.substringAfter('/')?.takeIf { it.isNotBlank() }
            viewModel.openTarget(initialProfile ?: keyProfile, keyJobId)
            onConsumedTarget()
        }
    }
    // Live 30s tick so relative "next run" countdowns stay accurate while Automation is open.
    var clockTick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(visible) {
        while (visible) {
            delay(30_000L)
            clockTick++
        }
    }
    // Consume before the callback: the route changes on it, and the view model outlives the screen,
    // so a stale flag must not bounce the next mount after a fresh sign-in.
    LaunchedEffect(state.sessionExpired) {
        if (state.sessionExpired) {
            viewModel.consumeSessionExpired()
            onSessionExpired()
        }
    }
    LaunchedEffect(state.message) {
        if (state.message != null) {
            delay(4_000)
            viewModel.dismissMessage()
        }
    }
    // Leaving the editor on the desktop asks before typed changes are lost.
    val edited = viewModel::editorChanged
    var leaving by remember { mutableStateOf<(() -> Unit)?>(null) }
    // Whatever puts the editor away (Escape, Cancel, another job in the list) goes through here.
    val leaveEditor: (() -> Unit) -> Unit = { then ->
        when {
            viewModel.state.value.editor == null -> then()
            isDesktop && edited() -> leaving = then
            else -> {
                viewModel.closeEditor()
                then()
            }
        }
    }

    PlatformBackHandler(enabled = visible && state.openOutput != null) { viewModel.closeRunOutput() }
    PlatformBackHandler(enabled = visible && state.openOutput == null && job != null && state.editor == null) { viewModel.closeJob() }
    PlatformBackHandler(enabled = visible && state.editor != null) { leaveEditor {} }

    val editorPane: (@Composable () -> Unit)? = state.editor?.let { editor ->
        {
            JobEditorPage(
                editor = editor,
                prompt = viewModel.prompt,
                schedule = viewModel.schedule,
                name = viewModel.name,
                deliveryTargets = state.deliveryTargets,
                onSetDeliver = viewModel::setDeliver,
                onSave = viewModel::saveJob,
                onClose = { leaveEditor {} },
                routineOf = owner?.label,
                profiles = profiles,
                onSetProfile = viewModel::setEditorProfile,
                script = viewModel.script,
                onSetNoAgent = viewModel::setEditorNoAgent,
                model = viewModel.model,
                skills = viewModel.skills,
                repeat = viewModel.repeat,
                timezone = viewModel.timezone,
                graceMinutes = viewModel.graceMinutes,
                onSetCatchUp = viewModel::setEditorCatchUp,
                onSetFailureDeliver = viewModel::setFailureDeliver,
                followingAvailable = state.followingAvailable,
                onSetFollow = viewModel::setEditorFollow,
            )
        }
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            ScheduledView(
                state = state,
                actions = viewModel,
                // A run opened from here is the one marked when the page comes back, as the page is put away for it.
                selectedId = state.openOutput?.run?.id ?: selectedId ?: viewModel.lastOpenedRun,
                onBack = onBack,
                onOpenRun = { run ->
                    viewModel.lastOpenedRun = run.id
                    onOpenRun(run)
                },
                owner = owner,
                profiles = profiles,
                editorPane = editorPane,
                leaveEditor = leaveEditor,
                clockTick = clockTick,
                onPopOutRun = onPopOutRun?.let { popOut ->
                    { run: SessionSummary ->
                        viewModel.lastOpenedRun = run.id
                        popOut(run)
                    }
                },
            )
        }
        state.message?.let { MessageBanner(it.text(), onDismiss = viewModel::dismissMessage, modifier = Modifier.padding(bottom = PageFoot)) }
    }
    Dialog(
        visible = leaving != null,
        onDismissRequest = { leaving = null },
        title = stringResource(Res.string.sessions_discard_changes_title),
        message = stringResource(if (owner != null) Res.string.sessions_discard_routine_detail else Res.string.sessions_discard_job_detail),
        actions = {
            Button(stringResource(Res.string.sessions_keep_editing), onClick = { leaving = null }, variant = ButtonVariant.Ghost, size = ButtonSize.Small)
            Button(stringResource(Res.string.sessions_discard), onClick = {
                val then = leaving
                leaving = null
                viewModel.closeEditor()
                then?.invoke()
            }, variant = ButtonVariant.Danger, size = ButtonSize.Small)
        },
    )
}

/** What the Automation list and a job's page can ask for; [ScheduledViewModel] does it all, previews nothing. */
interface ScheduledActions {
    fun refresh()
    fun newJob()
    fun setProfileFilter(profile: String?) {}
    fun setStatusFilter(filter: JobStatusFilter) {}
    fun setSearchQuery(query: String) {}
    fun openJob(jobId: String)
    fun openJob(jobId: String, profile: String?) { openJob(jobId) }
    fun closeJob()
    fun editJob()
    fun runNow()
    fun stopRun() {}
    fun togglePaused()
    fun setJobFollow(job: CronJob, follow: Follow) {}
    fun askDelete()
    fun cancelDelete()
    fun deleteJob()
    fun openRunOutput(job: CronJob, run: SessionSummary) {}
    fun closeRunOutput() {}
}

/** The jobs list and a job's page, apart from the view model, so previews can draw them from sample data. */
@Composable
internal fun ScheduledView(
    state: ScheduledUiState,
    actions: ScheduledActions,
    selectedId: String?,
    onBack: () -> Unit,
    onOpenRun: (SessionSummary) -> Unit,
    owner: RoutineOwner? = null,
    profiles: List<Profile> = emptyList(),
    /** The open editor, if any: beside the list on a wide desktop page, else the page itself. */
    editorPane: (@Composable () -> Unit)? = null,
    /** Runs what leaves the editor (another job picked, a new one started) once it's put away. */
    leaveEditor: (() -> Unit) -> Unit = { it() },
    clockTick: Long = 0L,
    onPopOutRun: ((SessionSummary) -> Unit)? = null,
) {
    val job = state.openJob
    val routines = owner != null
    val profileNames = remember(profiles) { profiles.associate { it.name to it.label } }
    val profileLabel: (String) -> String = { id -> profileNames[id] ?: id }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // A desktop page wide enough for both lists the jobs on the left and the open one on the right, as a
        // desktop mail or task app does, so a job is a click away from the next one without a trip back. With no
        // jobs yet (or none loaded) the one message takes the page.
        val split = isDesktop && maxWidth >= SPLIT_WIDTH && !state.loading && state.error == null && state.jobs.isNotEmpty()
        if (split) {
            Column(Modifier.fillMaxSize()) {
                JobsHeader(state, actions, owner, onBack, leaveEditor)
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    Box(Modifier.width(SPLIT_LIST_WIDTH).fillMaxHeight()) {
                        // A new job being written isn't the one that was open: nothing in the list is marked.
                        JobsList(
                            state = state,
                            actions = actions,
                            owner = owner,
                            openKey = job?.key?.takeIf { state.editor?.isNew != true },
                            leaveEditor = leaveEditor,
                            profileLabel = profileLabel,
                            clockTick = clockTick,
                            start = 14.dp,
                            end = 8.dp,
                        )
                    }
                    Box(Modifier.width(1.dp).fillMaxHeight().padding(bottom = PageFoot).background(Theme[colors][stroke]))
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        if (editorPane != null) {
                            editorPane()
                        } else if (job == null) {
                            EmptyState(
                                Lucide.CalendarClock,
                                stringResource(if (routines) Res.string.sessions_pick_routine else Res.string.sessions_pick_job),
                                stringResource(Res.string.sessions_pick_job_detail),
                            )
                        } else {
                            Column(Modifier.fillMaxSize()) {
                                // The pane's own head: the job, how it stands, and Edit and Delete beside it.
                                Row(
                                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 2.dp, bottom = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            job.displayName,
                                            style = Theme[typography][body].copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                                            color = Theme[colors][text],
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.semantics { heading() },
                                        )
                                        job.statusLine(profile = if (routines) null else job.profile?.let(profileLabel), clockTick = clockTick)
                                            .takeIf { it.isNotEmpty() }
                                            ?.let {
                                                Text(it, style = Theme[typography][bodySmall].copy(fontSize = 12.5.sp), color = Theme[colors][textTertiary], maxLines = 1)
                                            }
                                    }
                                    JobActions(routines, state.busy, actions)
                                }
                                // Each job's runs scroll from their own top.
                                key(job.key) {
                                    JobDetail(
                                        job,
                                        state,
                                        actions,
                                        owner,
                                        selectedId,
                                        onOpenRun = { run -> if (run.isCronOutput) actions.openRunOutput(job, run) else onOpenRun(run) },
                                        onPopOutRun = onPopOutRun,
                                        modifier = Modifier.weight(1f).fillMaxWidth(),
                                        start = 20.dp,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else if (editorPane != null) {
            editorPane()
        } else if (job == null) {
            Column(Modifier.fillMaxSize()) {
                JobsHeader(state, actions, owner, onBack, leaveEditor)
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    JobsList(state, actions, owner, openKey = null, leaveEditor = leaveEditor, profileLabel = profileLabel, clockTick = clockTick)
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                SubpageHeader(
                    job.displayName,
                    onBack = actions::closeJob,
                    subtitle = job.statusLine(profile = if (routines) null else job.profile?.let(profileLabel), clockTick = clockTick).ifEmpty { null },
                ) {
                    JobActions(routines, state.busy, actions)
                }
                JobDetail(
                    job,
                    state,
                    actions,
                    owner,
                    selectedId,
                    onOpenRun = { run -> if (run.isCronOutput) actions.openRunOutput(job, run) else onOpenRun(run) },
                    onPopOutRun = onPopOutRun,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
        }
    }

    CronOutputSheet(state.openOutput, onClose = actions::closeRunOutput)

    Dialog(
        visible = state.confirmingDelete,
        onDismissRequest = actions::cancelDelete,
        title = stringResource(if (routines) Res.string.sessions_delete_routine_title else Res.string.sessions_delete_job_title),
        message = stringResource(Res.string.sessions_delete_job_detail, job?.displayName.orEmpty()),
        actions = {
            Button(stringResource(Res.string.common_cancel), onClick = actions::cancelDelete, variant = ButtonVariant.Ghost, size = ButtonSize.Small)
            Button(stringResource(Res.string.sessions_delete), onClick = actions::deleteJob, variant = ButtonVariant.Danger, size = ButtonSize.Small)
        },
    )
}

/** Wide enough for the desktop's jobs list and a job's pane side by side. */
private val SPLIT_WIDTH = 720.dp

/** The desktop's jobs list beside a job's pane. */
private val SPLIT_LIST_WIDTH = 320.dp

@Composable
private fun JobsHeader(state: ScheduledUiState, actions: ScheduledActions, owner: RoutineOwner?, onBack: () -> Unit, leaveEditor: (() -> Unit) -> Unit) {
    val count = state.shownJobs.size
    SubpageHeader(
        owner?.let { stringResource(Res.string.sessions_bot_routines, it.label) } ?: stringResource(Res.string.sessions_nav_scheduled),
        onBack = onBack,
        subtitle = when {
            state.loading || state.error != null || count == 0 -> null
            owner != null -> pluralStringResource(Res.plurals.sessions_routines_count, count, count, owner.label)
            else -> pluralStringResource(Res.plurals.sessions_jobs_count, count, count)
        },
    ) {
        Button(
            stringResource(if (owner != null) Res.string.sessions_new_routine else Res.string.sessions_new_job),
            onClick = { leaveEditor(actions::newJob) },
            size = ButtonSize.Small,
            leadingIcon = Lucide.Plus,
            modifier = Modifier.heightIn(min = MinTouchTarget),
        )
    }
}

@Composable
private fun JobActions(routine: Boolean, busy: Boolean, actions: ScheduledActions) {
    IconButton(
        Lucide.Pencil,
        contentDescription = stringResource(if (routine) Res.string.sessions_edit_routine else Res.string.sessions_edit_job),
        onClick = actions::editJob,
        enabled = !busy,
        tint = Theme[colors][textSecondary],
    )
    IconButton(Lucide.Trash2, contentDescription = stringResource(if (routine) Res.string.sessions_delete_routine else Res.string.sessions_delete_job), onClick = actions::askDelete, enabled = !busy, tint = Theme[colors][textSecondary])
}

/** The jobs, or why there are none; [openKey] marks the one open beside the list on the desktop. */
@Composable
private fun JobsList(
    state: ScheduledUiState,
    actions: ScheduledActions,
    owner: RoutineOwner?,
    openKey: String?,
    leaveEditor: (() -> Unit) -> Unit,
    profileLabel: (String) -> String = { it },
    clockTick: Long = 0L,
    start: Dp = 14.dp,
    end: Dp = 14.dp,
) {
    val routines = owner != null
    val profiles = state.availableProfiles
    val multiProfile = !routines && profiles.size >= 2
    val activeFilter = state.shownProfileFilter
    val shownJobs = state.shownJobs
    when {
        state.loading -> ListSkeleton()
        state.error != null -> EmptyState(
            Lucide.CloudOff,
            stringResource(if (routines) Res.string.sessions_routines_load_failed else Res.string.sessions_jobs_load_failed),
            state.error,
            error = true,
        ) {
            Button(stringResource(Res.string.sessions_try_again), onClick = actions::refresh, variant = ButtonVariant.Secondary, leadingIcon = Lucide.RefreshCw)
        }
        state.jobs.isEmpty() && owner != null ->
            EmptyState(
                Lucide.CalendarClock,
                stringResource(Res.string.sessions_no_routines),
                stringResource(Res.string.sessions_no_routines_detail, owner.label),
            ) {
                Button(stringResource(Res.string.sessions_new_routine), onClick = actions::newJob, variant = ButtonVariant.Secondary, leadingIcon = Lucide.Plus)
            }
        state.jobs.isEmpty() ->
            EmptyState(Lucide.CalendarClock, stringResource(Res.string.sessions_no_jobs), stringResource(Res.string.sessions_no_jobs_detail)) {
                Button(stringResource(Res.string.sessions_new_job), onClick = actions::newJob, variant = ButtonVariant.Secondary, leadingIcon = Lucide.Plus)
            }
        else -> {
            val list = rememberLazyListState()
            val searchState = rememberTextFieldState(state.searchQuery)
            LaunchedEffect(searchState) {
                snapshotFlow { searchState.text.toString() }.collect { q ->
                    if (q != state.searchQuery) actions.setSearchQuery(q)
                }
            }
            LaunchedEffect(state.searchQuery) {
                if (searchState.text.toString() != state.searchQuery) {
                    searchState.setTextAndPlaceCursorAtEnd(state.searchQuery)
                }
            }
            val menuWords = JobMenuWords(
                open = stringResource(Res.string.sessions_open),
                runNow = stringResource(Res.string.sessions_run_now),
                runAgain = stringResource(Res.string.sessions_job_run_again),
                stop = stringResource(Res.string.sessions_job_stop),
                resume = stringResource(Res.string.sessions_resume),
                pause = stringResource(Res.string.sessions_pause),
                edit = stringResource(Res.string.sessions_edit),
                delete = stringResource(Res.string.sessions_delete),
            )
            Column(Modifier.fillMaxSize()) {
                if (state.jobs.size >= 5 || state.searchQuery.isNotEmpty()) {
                    Box(Modifier.fillMaxWidth().padding(start = start, end = end, top = 2.dp, bottom = 6.dp)) {
                        TextField(
                            state = searchState,
                            placeholder = stringResource(Res.string.sessions_job_search),
                            leadingIcon = Lucide.Search,
                            clearable = true,
                        )
                    }
                }
                if (multiProfile) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(start = start, end = end, top = 2.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Chip(
                            stringResource(Res.string.sessions_profile_all),
                            selected = activeFilter == null,
                            onClick = { actions.setProfileFilter(null) },
                            count = state.jobs.size,
                        )
                        profiles.forEach { profileId ->
                            Chip(
                                profileLabel(profileId),
                                selected = activeFilter == profileId,
                                onClick = { actions.setProfileFilter(profileId) },
                                count = state.jobs.count { it.profile == profileId },
                            )
                        }
                    }
                }
                val activeCount = state.countStatus(JobStatusFilter.Active)
                val failedCount = state.countStatus(JobStatusFilter.Failed)
                val pausedCount = state.countStatus(JobStatusFilter.Paused)
                val completedCount = state.countStatus(JobStatusFilter.Completed)
                val collectorsCount = state.countStatus(JobStatusFilter.Collectors)
                val hasStatusSlices = failedCount > 0 || pausedCount > 0 || completedCount > 0 || collectorsCount > 0 || state.statusFilter != JobStatusFilter.All
                if (hasStatusSlices) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(start = start, end = end, top = 0.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Chip(
                            stringResource(Res.string.sessions_filter_all),
                            selected = state.statusFilter == JobStatusFilter.All,
                            onClick = { actions.setStatusFilter(JobStatusFilter.All) },
                            count = state.countStatus(JobStatusFilter.All),
                        )
                        if (activeCount > 0 || state.statusFilter == JobStatusFilter.Active) {
                            Chip(
                                stringResource(Res.string.sessions_filter_active),
                                selected = state.statusFilter == JobStatusFilter.Active,
                                onClick = { actions.setStatusFilter(if (state.statusFilter == JobStatusFilter.Active) JobStatusFilter.All else JobStatusFilter.Active) },
                                count = activeCount.takeIf { it > 0 },
                            )
                        }
                        if (failedCount > 0 || state.statusFilter == JobStatusFilter.Failed) {
                            Chip(
                                stringResource(Res.string.sessions_filter_failed),
                                selected = state.statusFilter == JobStatusFilter.Failed,
                                onClick = { actions.setStatusFilter(if (state.statusFilter == JobStatusFilter.Failed) JobStatusFilter.All else JobStatusFilter.Failed) },
                                count = failedCount.takeIf { it > 0 },
                                countColor = Theme[colors][danger],
                            )
                        }
                        if (pausedCount > 0 || state.statusFilter == JobStatusFilter.Paused) {
                            Chip(
                                stringResource(Res.string.sessions_filter_paused),
                                selected = state.statusFilter == JobStatusFilter.Paused,
                                onClick = { actions.setStatusFilter(if (state.statusFilter == JobStatusFilter.Paused) JobStatusFilter.All else JobStatusFilter.Paused) },
                                count = pausedCount.takeIf { it > 0 },
                            )
                        }
                        if (completedCount > 0 || state.statusFilter == JobStatusFilter.Completed) {
                            Chip(
                                stringResource(Res.string.sessions_filter_completed),
                                selected = state.statusFilter == JobStatusFilter.Completed,
                                onClick = { actions.setStatusFilter(if (state.statusFilter == JobStatusFilter.Completed) JobStatusFilter.All else JobStatusFilter.Completed) },
                                count = completedCount.takeIf { it > 0 },
                            )
                        }
                        if (collectorsCount > 0 || state.statusFilter == JobStatusFilter.Collectors) {
                            Chip(
                                stringResource(Res.string.sessions_filter_collectors),
                                selected = state.statusFilter == JobStatusFilter.Collectors,
                                onClick = { actions.setStatusFilter(if (state.statusFilter == JobStatusFilter.Collectors) JobStatusFilter.All else JobStatusFilter.Collectors) },
                                count = collectorsCount.takeIf { it > 0 },
                            )
                        }
                    }
                }
                if (shownJobs.isEmpty()) {
                    val filtered = state.statusFilter != JobStatusFilter.All || state.searchQuery.isNotBlank()
                    EmptyState(
                        Lucide.CalendarClock,
                        stringResource(if (filtered) Res.string.sessions_job_no_matches else Res.string.sessions_no_jobs_in_profile),
                        stringResource(if (filtered) Res.string.sessions_job_no_matches_detail else Res.string.sessions_no_jobs_detail),
                    )
                } else {
                    ScrollbarBox(list, Modifier.weight(1f).fillMaxWidth(), bottomInset = PageFoot) {
                        LazyColumn(
                            Modifier.fillMaxSize().arrowFocus(),
                            state = list,
                            contentPadding = PaddingValues(start = start, end = end, bottom = PageFoot),
                            verticalArrangement = Arrangement.spacedBy(if (isDesktop) 6.dp else 8.dp),
                        ) {
                            items(shownJobs, key = { it.key }) { item ->
                                val openThen = { then: () -> Unit ->
                                    leaveEditor {
                                        actions.openJob(item.id, item.profile)
                                        then()
                                    }
                                }
                                val open = { openThen {} }
                                val words = menuWords
                                val followBadge = if (state.followingAvailable) state.followOf(item).takeIf { it != Follow.Off } else null
                                JobRow(
                                    job = item,
                                    selected = item.key == openKey,
                                    profileBadge = if (multiProfile) item.profile?.let(profileLabel) else null,
                                    isCollector = state.isCollector(item),
                                    followBadge = followBadge,
                                    clockTick = clockTick,
                                    onClick = open,
                                    menu = {
                                        val opening = listOf(RowMenuItem(words.open, Lucide.CalendarClock, run = open))
                                        if (state.busy) {
                                            opening
                                        } else {
                                            opening + listOfNotNull(
                                                if (item.isRunningNow) {
                                                    RowMenuItem(words.stop, Lucide.Square, destructive = true) { openThen(actions::stopRun) }
                                                } else {
                                                    RowMenuItem(if (item.completed) words.runAgain else words.runNow, Lucide.Zap) { openThen(actions::runNow) }
                                                },
                                                if (!item.completed) {
                                                    RowMenuItem(if (item.paused) words.resume else words.pause, if (item.paused) Lucide.Play else Lucide.Pause) {
                                                        openThen(actions::togglePaused)
                                                    }
                                                } else {
                                                    null
                                                },
                                                RowMenuItem(words.edit, Lucide.Pencil) { openThen(actions::editJob) },
                                                RowMenuItem(words.delete, Lucide.Trash2, destructive = true) { openThen(actions::askDelete) },
                                            )
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private class JobMenuWords(
    val open: String,
    val runNow: String,
    val runAgain: String,
    val stop: String,
    val resume: String,
    val pause: String,
    val edit: String,
    val delete: String,
)

/** A job's summary and its runs, each a chat or saved output to open. */
@Composable
private fun JobDetail(
    job: CronJob,
    state: ScheduledUiState,
    actions: ScheduledActions,
    owner: RoutineOwner?,
    selectedId: String?,
    onOpenRun: (SessionSummary) -> Unit,
    onPopOutRun: ((SessionSummary) -> Unit)?,
    modifier: Modifier,
    start: Dp = 14.dp,
) {
    val runsList = rememberLazyListState()
    ScrollbarBox(runsList, modifier, bottomInset = PageFoot) {
        LazyColumn(
            Modifier.fillMaxSize(),
            state = runsList,
            contentPadding = PaddingValues(start = start, end = 14.dp, bottom = PageFoot),
        ) {
            item(key = "summary") {
                val botChat = botChatName(owner?.label ?: Routines.taggedBot(job.name))
                val localLabel = stringResource(Res.string.sessions_delivery_local)
                val deliversTo = job.deliver?.takeIf { it.isNotBlank() }?.let { id ->
                    deliveryLabel(id, state.deliveryTargets, botChat = botChat, local = localLabel)
                }
                val failureDeliversTo = job.failureDeliver?.takeIf { it.isNotBlank() }?.let { id ->
                    deliveryLabel(id, state.deliveryTargets, botChat = botChat, local = localLabel)
                }
                JobSummary(
                    job = job,
                    deliversTo = deliversTo,
                    failureDeliversTo = failureDeliversTo,
                    isCollector = state.isCollector(job),
                    follow = if (state.followingAvailable) state.followOf(job) else null,
                    followBusy = state.followingBusyKey == job.key,
                    busy = state.busy,
                    onRunNow = actions::runNow,
                    onStopRun = actions::stopRun,
                    onTogglePaused = actions::togglePaused,
                    onSetFollow = { actions.setJobFollow(job, it) },
                )
            }
            item(key = "runs-header") {
                val runs = stringResource(Res.string.sessions_runs)
                Text(
                    runs.uppercase(),
                    style = Theme[typography][eyebrow],
                    color = Theme[colors][textTertiary],
                    modifier = Modifier.padding(start = 6.dp, top = 20.dp, bottom = 6.dp).semantics {
                        heading()
                        contentDescription = runs
                    },
                )
            }
            when {
                state.runsLoading -> item(key = "runs-loading") { ListSpinner() }
                state.runsError != null -> item(key = "runs-error") {
                    ListNotice(
                        stringResource(Res.string.sessions_runs_load_failed, state.runsError.orEmpty()),
                        action = stringResource(Res.string.sessions_try_again),
                        onAction = actions::refresh,
                    )
                }
                state.runs.isEmpty() -> item(key = "runs-empty") { ListNotice(stringResource(Res.string.sessions_no_runs)) }
                else -> items(state.runs, key = { it.id }) { run ->
                    RunRow(
                        run,
                        selected = run.id == selectedId,
                        onOpen = { onOpenRun(run) },
                        onPopOut = onPopOutRun?.takeIf { !run.isCronOutput }?.let { { it(run) } },
                    )
                }
            }
        }
    }
}

/** How a job stands, for its tile and its "next" column. */
private enum class JobTone { Ok, Idle, Failed }

private val CronJob.tone: JobTone
    get() = when {
        problem != null || missedLastFire -> JobTone.Failed
        isRunningNow -> JobTone.Ok
        paused || completed -> JobTone.Idle
        else -> JobTone.Ok
    }

/** A ringed card: a tinted tile, the name, badges & schedule, and when it runs next (or running/failed/paused/done). */
@Composable
private fun JobRow(
    job: CronJob,
    selected: Boolean = false,
    profileBadge: String? = null,
    isCollector: Boolean = false,
    followBadge: Follow? = null,
    clockTick: Long = 0L,
    onClick: () -> Unit,
    menu: () -> List<RowMenuItem>,
) {
    val shape = RoundedCornerShape(Theme[radii][radiusLarge])
    var menuOpen by remember { mutableStateOf(false) }
    RowContextMenu(menuOpen, onDismiss = { menuOpen = false }, items = menu)
    val (tile, tint) = when (job.tone) {
        JobTone.Ok -> Theme[colors][accentSoft] to Theme[colors][accentText]
        JobTone.Idle -> Theme[colors][surface2] to Theme[colors][textTertiary]
        JobTone.Failed -> Theme[colors][dangerSoft] to Theme[colors][danger]
    }
    val (next, nextLabel) = job.nextColumn(clockTick)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Theme[colors][if (selected) surface2 else surface])
            .border(if (selected) 1.5.dp else 1.dp, if (selected) Theme[colors][accentText].copy(alpha = 0.55f) else Theme[colors][stroke], shape)
            .handCursor()
            .clickable(onClick = onClick)
            .semantics { this.selected = selected }
            .then(if (isDesktop) Modifier.onSecondaryPress { menuOpen = true } else Modifier)
            .padding(if (isDesktop) 12.dp else 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).background(tile, RoundedCornerShape(Theme[radii][radiusSmall])), contentAlignment = Alignment.Center) {
            when {
                job.isRunningNow -> Spinner(Modifier.size(16.dp), color = tint)
                job.tone == JobTone.Failed -> UnstyledIcon(Lucide.TriangleAlert, contentDescription = null, tint = tint, modifier = Modifier.size(17.dp))
                job.isScriptOnly -> UnstyledIcon(Lucide.SquareTerminal, contentDescription = null, tint = tint, modifier = Modifier.size(17.dp))
                else -> UnstyledIcon(Lucide.CalendarClock, contentDescription = null, tint = tint, modifier = Modifier.size(17.dp))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(job.displayName, style = Theme[typography][body].copy(fontWeight = FontWeight.Medium), color = Theme[colors][text], maxLines = 1, overflow = TextOverflow.Ellipsis)
            val scheduleText = job.scheduleDisplay.takeIf { it.isNotBlank() && it != "?" }?.let { readableScheduleText(it) }
            val subline = listOfNotNull(profileBadge, scheduleText).joinToString(" · ")
            if (subline.isNotEmpty()) {
                Text(subline, style = Theme[typography][bodySmall].copy(fontSize = 12.5.sp), color = Theme[colors][textTertiary], maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val badges = buildList {
                if (job.isScriptOnly) add(stringResource(Res.string.sessions_job_badge_script) to false)
                if (isCollector) add(stringResource(Res.string.sessions_job_badge_collector) to false)
                when (followBadge) {
                    Follow.Quiet -> add(stringResource(Res.string.sessions_job_badge_inbox) to true)
                    Follow.Notify -> add(stringResource(Res.string.sessions_job_badge_notify) to true)
                    else -> Unit
                }
            }
            if (badges.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    badges.forEach { (label, accent) ->
                        JobMetaBadge(label, accent = accent)
                    }
                }
            }
        }
        if (next != null) {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(next, style = Theme[typography][code].copy(fontSize = 12.sp), color = tint, maxLines = 1)
                nextLabel?.let { Text(it, style = Theme[typography][caption].copy(fontSize = 11.sp), color = Theme[colors][textMuted], maxLines = 1) }
            }
        }
    }
}

@Composable
private fun JobMetaBadge(text: String, accent: Boolean = false) {
    val bg = if (accent) Theme[colors][accentSoft] else Theme[colors][surface2]
    val fg = if (accent) Theme[colors][accentText] else Theme[colors][textTertiary]
    Text(
        text,
        style = Theme[typography][code].copy(fontSize = 10.5.sp),
        color = fg,
        maxLines = 1,
        modifier = Modifier
            .background(bg, RoundedCornerShape(Theme[radii][radiusSmall]))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

/** "running", "21h" over "next run", "failed" or "missed" over "last run", or "paused"/"done". */
@Composable
private fun CronJob.nextColumn(clockTick: Long = 0L): Pair<String?, String?> {
    @Suppress("UNUSED_VARIABLE")
    val tick = clockTick
    val lastRunFailed = stringResource(Res.string.sessions_job_last_run_failed).takeIf { problem != null }
    return when {
        isRunningNow -> stringResource(Res.string.sessions_job_running) to null
        paused -> stringResource(Res.string.sessions_job_paused) to lastRunFailed
        completed -> stringResource(Res.string.sessions_job_done) to lastRunFailed
        missedLastFire -> stringResource(Res.string.sessions_job_missed) to stringResource(Res.string.sessions_job_last_run)
        problem != null -> stringResource(Res.string.sessions_job_failed) to stringResource(Res.string.sessions_job_last_run)
        else -> when (val until = untilOf(nextRunEpochSeconds)) {
            null -> null to null
            else -> shortUntil(until) to stringResource(Res.string.sessions_job_next_run)
        }
    }
}

/** What a bot's chat is called as a place runs go: "Ops's chat", or "the bot's chat" without a name. */
@Composable
internal fun botChatName(botLabel: String?): String =
    botLabel?.let { stringResource(Res.string.sessions_delivery_bot_chat, it) } ?: stringResource(Res.string.sessions_delivery_the_bot_chat)

/**
 * Where runs go, said for people: the target's own name, a bot's chat ([botChat]), saving only ([local]), or
 * the platform and the chat's id for one chat the target list doesn't name.
 */
internal fun deliveryLabel(id: String, targets: List<DeliveryTarget>, botChat: String, local: String): String {
    // The bot's chat and the local fallback are this app's own entries; a name the gateway gives is shown as it is.
    if (id == Routines.BOT_CHAT_DELIVERY) return botChat
    val named = targets.firstOrNull { it.id == id }
    if (named == LOCAL_DELIVERY || named == null && id == LOCAL_DELIVERY.id) return local
    named?.name?.takeIf { it != id }?.let { return it }
    val platform = id.substringBefore(':', missingDelimiterValue = "")
    return if (platform.isEmpty()) id else "${platform.replaceFirstChar { it.uppercase() }} · ${id.substringAfter(':')}"
}

/** What the job does, metadata chips, delivery, Inbox reports control, and Run/Stop/Pause actions. */
@Composable
private fun JobSummary(
    job: CronJob,
    deliversTo: String?,
    failureDeliversTo: String? = null,
    isCollector: Boolean = false,
    follow: Follow? = null,
    followBusy: Boolean = false,
    busy: Boolean,
    onRunNow: () -> Unit,
    onStopRun: () -> Unit = {},
    onTogglePaused: () -> Unit,
    onSetFollow: (Follow) -> Unit = {},
) {
    val shape = RoundedCornerShape(Theme[radii][radiusLarge])
    var promptExpanded by remember(job.key) { mutableStateOf(false) }
    var promptOverflow by remember(job.key) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().background(Theme[colors][surface], shape).border(1.dp, Theme[colors][stroke], shape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        job.script?.takeIf { it.isNotBlank() }?.let { scriptPath ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Theme[colors][surface2], RoundedCornerShape(Theme[radii][radiusSmall]))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                UnstyledIcon(Lucide.SquareTerminal, contentDescription = null, tint = Theme[colors][textTertiary], modifier = Modifier.size(14.dp))
                CopyableOnDesktop {
                    Text(
                        scriptPath,
                        style = Theme[typography][code].copy(fontSize = 12.5.sp),
                        color = Theme[colors][textSecondary],
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (job.prompt.isNotBlank()) {
            val trimmed = job.prompt.trim()
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    trimmed,
                    style = Theme[typography][bodySmall].copy(fontSize = 14.sp, lineHeight = 21.sp),
                    color = Theme[colors][textSecondary],
                    maxLines = if (promptExpanded) Int.MAX_VALUE else 8,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { layout -> if (!promptExpanded) promptOverflow = layout.hasVisualOverflow },
                )
                if (promptOverflow || promptExpanded) {
                    Text(
                        stringResource(if (promptExpanded) Res.string.sessions_job_show_less else Res.string.sessions_job_show_more),
                        style = Theme[typography][bodySmall].copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium),
                        color = Theme[colors][accentText],
                        modifier = Modifier.handCursor().clickable { promptExpanded = !promptExpanded },
                    )
                }
            }
        }
        val metaItems = buildList {
            if (job.isScriptOnly) add(stringResource(Res.string.sessions_job_badge_script))
            if (isCollector) add(stringResource(Res.string.sessions_job_badge_collector))
            job.model?.takeIf { it.isNotBlank() }?.let { add(it) }
            if (job.skills.isNotEmpty()) add(job.skills.joinToString(", "))
            job.repeat?.let { rep ->
                val times = rep.times
                when {
                    times != null -> add(stringResource(Res.string.sessions_job_repeat_progress, rep.completed, times))
                    rep.completed > 0 -> add(stringResource(Res.string.sessions_job_runs_completed, rep.completed))
                }
            }
            job.timezone?.takeIf { it.isNotBlank() }?.let { add(it) }
            if (job.catchUp == true) add(stringResource(Res.string.sessions_job_catch_up))
        }
        if (metaItems.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                metaItems.forEach { JobMetaBadge(it) }
            }
        }
        job.problem?.let {
            CopyableOnDesktop { Text(it, style = Theme[typography][bodySmall], color = Theme[colors][danger], maxLines = 3, overflow = TextOverflow.Ellipsis) }
        }
        deliversTo?.let {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                UnstyledIcon(Lucide.Send, contentDescription = null, tint = Theme[colors][textTertiary], modifier = Modifier.size(13.dp))
                val deliveryText = buildString {
                    append(stringResource(Res.string.sessions_delivers_to, it))
                    if (!failureDeliversTo.isNullOrBlank()) {
                        append(" · ")
                        append(stringResource(Res.string.sessions_job_failure_deliver))
                        append(": ")
                        append(failureDeliversTo)
                    }
                }
                Text(deliveryText, style = Theme[typography][bodySmall].copy(fontSize = 12.5.sp), color = Theme[colors][textTertiary])
            }
        }
        if (follow != null) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    stringResource(Res.string.sessions_job_inbox_reports),
                    style = Theme[typography][bodySmall].copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium),
                    color = Theme[colors][textSecondary],
                )
                val offLabel = stringResource(Res.string.sessions_job_inbox_off)
                val quietLabel = stringResource(Res.string.sessions_job_inbox_quiet)
                val notifyLabel = stringResource(Res.string.sessions_job_inbox_notify)
                SegmentedControl(
                    options = Follow.entries,
                    selected = follow,
                    onSelect = { if (!followBusy) onSetFollow(it) },
                    enabled = !followBusy,
                    optionLabel = {
                        when (it) {
                            Follow.Off -> offLabel
                            Follow.Quiet -> quietLabel
                            Follow.Notify -> notifyLabel
                        }
                    },
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (job.isRunningNow) {
                Button(
                    stringResource(Res.string.sessions_job_stop),
                    onClick = onStopRun,
                    variant = ButtonVariant.Danger,
                    leadingIcon = Lucide.Square,
                    loading = busy,
                )
            } else {
                Button(
                    stringResource(if (job.completed) Res.string.sessions_job_run_again else Res.string.sessions_run_now),
                    onClick = onRunNow,
                    variant = ButtonVariant.Inverse,
                    leadingIcon = Lucide.Zap,
                    loading = busy,
                )
            }
            if (!job.completed) {
                Button(
                    stringResource(if (job.paused) Res.string.sessions_resume else Res.string.sessions_pause),
                    onClick = onTogglePaused,
                    variant = ButtonVariant.Secondary,
                    leadingIcon = if (job.paused) Lucide.Play else Lucide.Pause,
                    enabled = !busy,
                )
            }
        }
    }
}

/** A run: a disc (a spinner while it runs), when, what it said, and how many messages (or Script / Failed). */
@Composable
private fun RunRow(run: SessionSummary, selected: Boolean, onOpen: () -> Unit, onPopOut: (() -> Unit)?) {
    val shape = RoundedCornerShape(Theme[radii][radiusMedium])
    var menuOpen by remember { mutableStateOf(false) }
    val running = run.isCronRunning
    val scriptOutput = run.isCronOutput
    val failedOutput = run.isCronOutputFailure
    val rowIcon = when {
        failedOutput -> Lucide.TriangleAlert
        scriptOutput -> Lucide.FileText
        else -> Lucide.MessageSquare
    }
    if (isDesktop) {
        val openWord = stringResource(Res.string.sessions_open)
        val windowWord = stringResource(Res.string.sessions_open_in_new_window)
        RowContextMenu(menuOpen, onDismiss = { menuOpen = false }, items = {
            listOfNotNull(
                RowMenuItem(openWord, rowIcon, run = onOpen),
                onPopOut?.let { RowMenuItem(windowWord, Lucide.AppWindow, run = it) },
            )
        })
    }
    val runningWord = stringResource(Res.string.sessions_status_running)
    val windowInfo = LocalWindowInfo.current
    val (tileBg, tileTint) = when {
        running -> Theme[colors][accentSoft] to Theme[colors][accentText]
        failedOutput -> Theme[colors][dangerSoft] to Theme[colors][danger]
        scriptOutput -> Theme[colors][surface2] to Theme[colors][textSecondary]
        else -> Theme[colors][surface2] to Theme[colors][textTertiary]
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = if (isDesktop) 44.dp else 52.dp)
            .clip(shape)
            .then(if (selected) Modifier.background(Theme[colors][surface2], shape) else Modifier)
            .handCursor()
            .clickable(interactionSource = null, indication = if (isDesktop) rememberHoverIndication(Theme[colors][textSecondary], shape) else LocalIndication.current) {
                val keys = windowInfo.keyboardModifiers
                if (isDesktop && onPopOut != null && (keys.isCtrlPressed || keys.isMetaPressed)) onPopOut() else onOpen()
            }
            .then(if (isDesktop) Modifier.onSecondaryPress { menuOpen = true } else Modifier)
            .semantics { this.selected = selected }
            .padding(horizontal = 8.dp, vertical = if (isDesktop) 7.dp else 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(28.dp)
                .background(tileBg, CircleShape)
                .clearAndSetSemantics { if (running) contentDescription = runningWord },
            contentAlignment = Alignment.Center,
        ) {
            if (running) Spinner(Modifier.size(13.dp), color = tileTint)
            else UnstyledIcon(rowIcon, contentDescription = null, tint = tileTint, modifier = Modifier.size(13.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                runAge(run.activityAt),
                style = Theme[typography][body].copy(fontSize = 14.5.sp),
                color = Theme[colors][text],
            )
            (run.preview ?: run.snippet)?.takeIf { it.isNotBlank() }?.let {
                Text(it.trim(), style = Theme[typography][bodySmall].copy(fontSize = 12.5.sp), color = Theme[colors][textTertiary], maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        when {
            run.messageCount > 0 -> Text(
                pluralStringResource(Res.plurals.sessions_run_messages, run.messageCount, run.messageCount),
                style = Theme[typography][code].copy(fontSize = 11.5.sp),
                color = Theme[colors][textMuted],
            )
            failedOutput -> Text(
                stringResource(Res.string.sessions_run_badge_failed),
                style = Theme[typography][code].copy(fontSize = 11.sp),
                color = Theme[colors][danger],
            )
            scriptOutput -> Text(
                stringResource(Res.string.sessions_run_badge_script),
                style = Theme[typography][code].copy(fontSize = 11.sp),
                color = Theme[colors][textMuted],
            )
        }
    }
}

@Composable
private fun CronOutputSheet(output: CronOutputRun?, onClose: () -> Unit) {
    var shown by remember { mutableStateOf(output) }
    if (output != null) shown = output
    @Suppress("DEPRECATION") val clipboard = LocalClipboardManager.current
    var copied by remember(shown?.run?.id) { mutableStateOf(false) }

    BottomSheet(visible = output != null, onDismiss = onClose) {
        val current = shown ?: return@BottomSheet
        val timeText = current.run.activityAt?.let { messageTime(it, uses24HourClock()) }
        val subtitle = listOfNotNull(
            current.status ?: stringResource(Res.string.sessions_run_output_title),
            timeText,
        ).joinToString(" · ")
        SheetHeader(title = current.job.displayName, subtitle = subtitle)
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .verticalScrollWithBar()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (current.loading) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Spinner(Modifier.size(14.dp), color = Theme[colors][accentText])
                    Text(stringResource(Res.string.sessions_run_output_loading), style = Theme[typography][bodySmall], color = Theme[colors][textTertiary])
                }
            }
            if (current.truncated) {
                Text(
                    stringResource(Res.string.sessions_run_output_truncated),
                    style = Theme[typography][bodySmall],
                    color = Theme[colors][textTertiary],
                )
            }
            if (current.text.isNotBlank()) {
                CopyableOnDesktop {
                    MarkdownText(remember(current.text) { keepLineBreaks(current.text) })
                }
            } else if (!current.loading) {
                Text(stringResource(Res.string.sessions_run_output_empty), style = Theme[typography][bodySmall], color = Theme[colors][textTertiary])
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (current.text.isNotBlank()) {
                Button(
                    stringResource(if (copied) Res.string.sessions_run_output_copied else Res.string.sessions_run_output_copy),
                    onClick = {
                        clipboard.setText(AnnotatedString(current.text))
                        copied = true
                    },
                    variant = ButtonVariant.Secondary,
                    size = ButtonSize.Small,
                    leadingIcon = Lucide.Copy,
                )
            }
            Button(
                stringResource(Res.string.sessions_run_output_close),
                onClick = onClose,
                variant = ButtonVariant.Ghost,
                size = ButtonSize.Small,
            )
        }
    }
}

/** When a run was: "Just now", or "5 minutes ago". */
@Composable
private fun runAge(activityAt: Double?): String {
    val age = ageOf(activityAt) ?: return ""
    return if (age.now) stringResource(Res.string.sessions_just_now_alone) else agoPhrase(age)
}

@Composable
private fun CronJob.statusLine(profile: String? = null, clockTick: Long = 0L): String {
    @Suppress("UNUSED_VARIABLE")
    val tick = clockTick
    return listOfNotNull(
        profile?.takeIf { it.isNotBlank() },
        scheduleDisplay.takeIf { it.isNotBlank() && it != "?" }?.let { readableScheduleText(it) },
        when {
            isRunningNow -> stringResource(Res.string.sessions_job_running)
            paused -> stringResource(Res.string.sessions_job_paused)
            completed -> stringResource(Res.string.sessions_job_finished)
            else -> untilOf(nextRunEpochSeconds)?.let { until ->
                if (until.now) stringResource(Res.string.sessions_job_due_now) else stringResource(Res.string.sessions_job_next, shortUntil(until))
            }
        },
    ).joinToString(" · ")
}

/** Common five-field cron shapes read into human-readable structures. */
internal sealed interface ReadableSchedule {
    data class Daily(val time: String) : ReadableSchedule
    data class Weekdays(val time: String) : ReadableSchedule

    /** Each week on [day], 0 for Sunday to 6 for Saturday. */
    data class Weekly(val day: Int, val time: String) : ReadableSchedule

    data class EveryMinutes(val minutes: Int) : ReadableSchedule
    data class EveryHours(val hours: Int) : ReadableSchedule
    data class HourlyWindow(val start: String, val end: String) : ReadableSchedule
    data class DailyTimes(val times: List<String>) : ReadableSchedule

    /** Anything else, and the gateway's own phrasings like "every 30m", as they are. */
    data class AsIs(val display: String) : ReadableSchedule
}

/** Reads common five-field cron shapes ("0 9 * * *" -> daily at 09:00); anything else passes through. */
internal fun readableSchedule(display: String): ReadableSchedule {
    val asIs = ReadableSchedule.AsIs(display)
    val fields = display.trim().split(Regex("\\s+"))
    if (fields.size != 5) return asIs
    val (minute, hour, dayOfMonth, month, dayOfWeek) = fields
    if (dayOfMonth != "*" || month != "*") return asIs
    if (minute.startsWith("*/") && hour == "*" && dayOfWeek == "*") {
        val step = minute.removePrefix("*/").toIntOrNull()
        if (step != null && step in 1..59) return ReadableSchedule.EveryMinutes(step)
    }
    val m = minute.toIntOrNull() ?: return asIs
    if (m !in 0..59) return asIs
    val minPad = m.toString().padStart(2, '0')
    if (m == 0 && hour.startsWith("*/") && dayOfWeek == "*") {
        val step = hour.removePrefix("*/").toIntOrNull()
        if (step != null && step in 1..23) return ReadableSchedule.EveryHours(step)
    }
    if ('-' in hour && dayOfWeek == "*") {
        val parts = hour.split('-')
        if (parts.size == 2) {
            val h1 = parts[0].toIntOrNull()
            val h2 = parts[1].toIntOrNull()
            if (h1 != null && h2 != null && h1 in 0..23 && h2 in 0..23 && h1 < h2) {
                return ReadableSchedule.HourlyWindow(
                    start = "${h1.toString().padStart(2, '0')}:$minPad",
                    end = "${h2.toString().padStart(2, '0')}:$minPad",
                )
            }
        }
    }
    if (',' in hour && dayOfWeek == "*") {
        val hours = hour.split(',').map { it.toIntOrNull() }
        if (hours.size in 2..6 && hours.all { it != null && it in 0..23 }) {
            val times = hours.filterNotNull().distinct().map { "${it.toString().padStart(2, '0')}:$minPad" }
            if (times.size >= 2) return ReadableSchedule.DailyTimes(times)
        }
    }
    val h = hour.toIntOrNull() ?: return asIs
    if (h !in 0..23) return asIs
    val time = "${h.toString().padStart(2, '0')}:$minPad"
    return when (dayOfWeek) {
        "*" -> ReadableSchedule.Daily(time)
        "1-5" -> ReadableSchedule.Weekdays(time)
        else -> dayOfWeek.toIntOrNull()?.takeIf { it >= 0 }?.let { ReadableSchedule.Weekly(it % 7, time) } ?: asIs
    }
}

/** [display] in plain words where it's a common shape: "Daily at 09:00", "Every 15 min", "Hourly 08:00–22:00". */
@Composable
internal fun readableScheduleText(display: String): String = when (val s = readableSchedule(display)) {
    is ReadableSchedule.Daily -> stringResource(Res.string.sessions_schedule_daily, s.time)
    is ReadableSchedule.Weekdays -> stringResource(Res.string.sessions_schedule_weekdays, s.time)
    is ReadableSchedule.Weekly -> stringResource(WEEKLY[s.day], s.time)
    is ReadableSchedule.EveryMinutes -> stringResource(Res.string.sessions_schedule_every_minutes, s.minutes)
    is ReadableSchedule.EveryHours -> stringResource(Res.string.sessions_schedule_every_hours, s.hours)
    is ReadableSchedule.HourlyWindow -> stringResource(Res.string.sessions_schedule_hourly_window, s.start, s.end)
    is ReadableSchedule.DailyTimes -> stringResource(Res.string.sessions_schedule_daily_times, s.times.joinToString(", "))
    is ReadableSchedule.AsIs -> s.display
}

private val WEEKLY = listOf(
    Res.string.sessions_schedule_sundays,
    Res.string.sessions_schedule_mondays,
    Res.string.sessions_schedule_tuesdays,
    Res.string.sessions_schedule_wednesdays,
    Res.string.sessions_schedule_thursdays,
    Res.string.sessions_schedule_fridays,
    Res.string.sessions_schedule_saturdays,
)
