package dev.hermeskotlin.ui.inbox

import androidx.lifecycle.ViewModel
import dev.hermeskotlin.ui.isDesktop
import dev.hermeskotlin.ui.resources.*
import org.jetbrains.compose.resources.StringResource
import androidx.lifecycle.viewModelScope
import dev.hermeskotlin.core.connection.ConnectionState
import dev.hermeskotlin.core.connection.GatewayConnection
import dev.hermeskotlin.core.cron.CronApi
import dev.hermeskotlin.core.cron.CronJob
import dev.hermeskotlin.core.gateway.SavedGateway
import dev.hermeskotlin.core.inbox.ActionInboxItem
import dev.hermeskotlin.core.inbox.Follow
import dev.hermeskotlin.core.inbox.Following
import dev.hermeskotlin.core.inbox.GatewayCronReadResult
import dev.hermeskotlin.core.inbox.GatewayCronRuns
import dev.hermeskotlin.core.inbox.InboxApi
import dev.hermeskotlin.core.inbox.InboxChannelSession
import dev.hermeskotlin.core.inbox.InboxNotices
import dev.hermeskotlin.core.inbox.InboxPluginTooOld
import dev.hermeskotlin.core.inbox.InboxRun
import dev.hermeskotlin.core.inbox.InboxStore
import dev.hermeskotlin.core.inbox.NoInboxNotices
import dev.hermeskotlin.core.chat.ComposeDraft
import dev.hermeskotlin.core.chat.DraftStart
import dev.hermeskotlin.core.chat.OutgoingAttachment
import dev.hermeskotlin.core.network.ApiResult
import dev.hermeskotlin.core.push.PushApi
import dev.hermeskotlin.core.push.PushSetup
import dev.hermeskotlin.core.push.PushStatus
import dev.hermeskotlin.core.settings.SettingsStore
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/** Top-level sub-tabs inside Inbox: consolidated channel decision items vs followed scheduled reports. */
enum class InboxTab { Channels, Reports }

/** What the Inbox Reports list shows: every run, only unread, only failed, one agent's, or one job's. */
sealed interface InboxFilter {
    data object All : InboxFilter
    data object Unread : InboxFilter
    data object Failed : InboxFilter
    data class Agent(val bot: String) : InboxFilter
    data class Job(val bot: String, val job: String) : InboxFilter

    /** Stable list/chip key for this filter. */
    val key: String get() = when (this) {
        All -> "all"
        Unread -> "unread"
        Failed -> "failed"
        is Agent -> "agent:$bot"
        is Job -> "job:$bot/$job"
    }
}

/**
 * Whether the filter chip row shows on Reports: when there is anything to slice by (multiple agents,
 * unread items, or failures), or whenever a non-All filter is currently selected.
 */
fun showsChips(agents: Int, unread: Int, failed: Int, selected: InboxFilter): Boolean =
    agents >= 2 || unread > 0 || failed > 0 || selected != InboxFilter.All

/** What a save of the follow page that didn't go through says. */
fun saveErrorText(error: Throwable): Words = when {
    error is InboxPluginTooOld && error.needs == InboxApi.ALL_JOBS_PLUGIN_VERSION ->
        words(Res.string.inbox_save_needs_all_jobs_plugin, InboxApi.ALL_JOBS_PLUGIN_VERSION)
    error is InboxPluginTooOld -> words(Res.string.inbox_save_plugin_too_old)
    else -> error.message?.takeIf { it.isNotBlank() }?.let { words(Res.string.inbox_save_failed_because, it) } ?: words(Res.string.inbox_save_failed)
}

/**
 * The runs a page further back adds to [have]: those not there already (a page can repeat the last second of
 * the one before), and whether the gateway may have more still (the page was full and brought something new).
 */
data class Page(val added: List<InboxRun>, val more: Boolean)

fun pageIn(have: List<InboxRun>, page: List<InboxRun>, limit: Int): Page {
    val known = have.map { it.key }.toSet()
    val added = page.distinctBy { it.key }.filter { it.key !in known }
    return Page(added, more = page.size >= limit && added.isNotEmpty())
}

/** Where the next page back starts: before the oldest run there is (plugin 0.4.2 pages strictly before it). */
fun pageCursor(runs: List<InboxRun>): Long? = runs.minOfOrNull { it.at }?.takeIf { it > 0 }

/** One chip per agent/profile with runs in the Inbox, the agent that reported most recently first. */
data class AgentChip(val bot: String, val runs: Int, val unread: Int)

fun agentChips(runs: List<InboxRun>, isUnread: (InboxRun) -> Boolean): List<AgentChip> =
    runs.groupBy { it.bot }
        .map { (bot, ofBot) -> Triple(bot, ofBot, ofBot.maxOf { it.at }) }
        .sortedByDescending { it.third }
        .map { (bot, ofBot, _) -> AgentChip(bot, ofBot.size, ofBot.count(isUnread)) }

/** One chip per job with runs in the Inbox, the job with the newest run first. */
data class JobChip(val filter: InboxFilter.Job, val label: String, val runs: Int, val unread: Int)

fun jobChips(runs: List<InboxRun>, isUnread: (InboxRun) -> Boolean): List<JobChip> =
    runs.groupBy { it.bot to it.job }
        .map { (id, ofJob) ->
            val newest = ofJob.maxBy { it.at }
            Triple(JobChip(InboxFilter.Job(id.first, id.second), newest.title, ofJob.size, ofJob.count(isUnread)), newest.at, id)
        }
        .sortedByDescending { it.second }
        .map { it.first }

/** The runs [filter] keeps, in their order. */
fun List<InboxRun>.filtered(filter: InboxFilter, isUnread: (InboxRun) -> Boolean = { false }): List<InboxRun> = when (filter) {
    InboxFilter.All -> this
    InboxFilter.Unread -> filter(isUnread)
    InboxFilter.Failed -> filter { it.failed }
    is InboxFilter.Agent -> filter { it.bot == filter.bot }
    is InboxFilter.Job -> filter { it.bot == filter.bot && it.job == filter.job }
}

/**
 * A chat to open about an Inbox report of [gatewayUrl], in the report's [profile]: [storedSessionId], the run's own
 * chat, to continue it; or, when null, a new chat that starts with [draft] (the report attached).
 */
data class ReportChat(
    val gatewayUrl: String,
    val profile: String,
    val title: String,
    val storedSessionId: String? = null,
    val draft: ComposeDraft? = null,
    val readOnly: Boolean = false,
)

/** [key]'s whole report on its way from the gateway: to ask about it ([ask]), or to copy it. */
data class ReportFetch(val key: String, val ask: Boolean)

/** What the Inbox hands the app to do, once. */
sealed interface InboxEvent {
    data class OpenChat(val chat: ReportChat) : InboxEvent

    /** [text] onto the clipboard. */
    data class Copy(val text: String) : InboxEvent

    /** Opens Automation, optionally pre-filtered to [profile] and opened on [jobId]. */
    data class OpenAutomation(val profile: String? = null, val jobId: String? = null) : InboxEvent
}

/**
 * The report [run] as a Markdown file for a new chat to ask about: named for the job ([name], what the Inbox calls
 * it) and the run's time, a failed run said so in its name, holding the run's whole text. A report the gateway cut
 * short for the read ([InboxRun.truncated]) says so on its first line, so the agent doesn't take it for the whole.
 */
fun reportAttachment(run: InboxRun, name: String): OutgoingAttachment {
    val title = name.map { if (it.isISOControl() || it in FILE_NAME_UNSAFE) ' ' else it }.joinToString("")
        .replace(Regex("\\s+"), " ").trim().take(MAX_FILE_TITLE).trim().ifBlank { run.job }
    val time = run.run.replaceFirst('_', ' ')
    val file = "$title $time" + (if (run.failed) " (failed)" else "") + ".md"
    val whole = run.text.ifBlank { if (run.failed) "The run failed and left no output." else "The run left no output." }
    val text = if (run.truncated) "$TRUNCATED_NOTE\n\n$whole" else whole
    return OutgoingAttachment("report-${run.key.hashCode().toUInt().toString(16)}", file, "text/markdown", text.encodeToByteArray())
}

/** The new chat that asks about [run] ([name], what the Inbox calls its job): the report attached, the composer empty for the question. */
fun reportDraft(run: InboxRun, name: String) = ComposeDraft(attachments = listOf(reportAttachment(run, name)), start = DraftStart.Typing)

/**
 * What opening [run]'s own chat is called: it goes on where the gateway lets it, and is only there to read where
 * the run's session runs nothing but its job ([InboxRun.sessionReadOnly]); Ask about this takes the question then.
 */
internal fun runChatLabel(run: InboxRun): StringResource =
    if (run.sessionReadOnly) Res.string.inbox_open_its_chat else Res.string.inbox_continue_its_chat

/** The first line of a report the gateway cut short ([InboxRun.truncated]). */
internal const val TRUNCATED_NOTE = "> The gateway cut this report at 48 KB; the rest isn't included."

/** Characters a file name can't hold on one system or another. */
private const val FILE_NAME_UNSAFE = "/\\:*?\"<>|"
private const val MAX_FILE_TITLE = 60

/** What the Inbox's pages can ask for; [InboxViewModel] does it all, previews nothing. */
interface InboxActions {
    fun open(run: InboxRun)
    fun closeRun()
    fun markAllRead()

    /** [run] counts as read; or unread again, when it [InboxUiState.canMarkUnread]. */
    fun setRead(run: InboxRun, read: Boolean)

    /** Every run of [filter]'s folder counts as read, those paged in from further back too. */
    fun markFolderRead(filter: InboxFilter)

    /** Hides [run] from the local Inbox on this device. */
    fun dismissRun(run: InboxRun) {}

    /** Hides every read run currently matching [filter] from the local Inbox on this device. */
    fun clearReadRuns(filter: InboxFilter = InboxFilter.All) {}

    /** A new chat in [run]'s profile with the whole report attached, to ask about it. */
    fun ask(run: InboxRun)

    /** Opens the chat [run] was written in ([InboxRun.session]), in its profile. */
    fun continueChat(run: InboxRun)

    /** The whole of [run]'s report onto the clipboard. */
    fun copy(run: InboxRun)

    fun selectTab(tab: InboxTab) {}
    fun refreshAll() {}
    fun openAutomation(profile: String? = null, jobId: String? = null) {}
    fun setFilter(filter: InboxFilter)
    fun chooseJobs()
    fun closeJobs()
    fun setFollow(job: CronJob, follow: Follow)
    fun setFailures(on: Boolean)
    fun setAll(follow: Follow)

    /** The runs before the oldest one shown, from the gateway. */
    fun loadMore()

    fun loadActionItems(quiet: Boolean = false) {}
    fun selectActionChannel(channel: String?) {}
    fun openActionSheet(item: ActionInboxItem) {}
    fun closeActionSheet() {}
    fun submitActionItem(item: ActionInboxItem, option: String, draft: String) {}
    fun dismissActionItem(item: ActionInboxItem) {}
    fun undoPendingAction() {}
    fun escalateActionItemToChat(item: ActionInboxItem) {}
    fun toggleInboxChannel(job: CronJob, enabled: Boolean) {}
    fun toggleChannel(channel: InboxChannelSession, enabled: Boolean) {}
    fun removeChannel(channel: InboxChannelSession, deleteCollector: Boolean = true) {}
    fun startAddInboxSource() {}
    fun openChannelSetupSession(channel: InboxChannelSession) {}
    fun loadChannelSessions() {}
    fun openChannelSession(channel: InboxChannelSession) {}
    fun resetChannelSession(channel: InboxChannelSession) {}
}

enum class PendingUndoKind { Act, Dismiss }

data class PendingInboxUndo(
    val item: ActionInboxItem,
    val kind: PendingUndoKind,
    val option: String? = null,
    val draft: String = "",
)

/** Why a run opened shows only the start of its text. */
enum class RunNote {
    /** Not connected: the rest is on the gateway. */
    Offline,

    /** The gateway no longer has the run. */
    Gone,

    /** The gateway was asked, and the read failed. */
    Failed,
}

/** Why the Inbox can't fetch from the gateway: it then shows what it kept, with this said once. */
enum class InboxBlock {
    /** Notifications anywhere is off: the Inbox goes by this phone's push registration. */
    PushOff,

    /** The gateway's herald-push plugin is older than the Inbox needs. */
    PluginOld,
}

data class InboxUiState(
    val selectedTab: InboxTab = InboxTab.Channels,
    val runs: List<InboxRun> = emptyList(),
    val read: Set<String> = emptySet(),
    val since: Long = 0,
    /** Authoritative unread report count returned by `/motherbase-inbox cron_runs` / `cron_state`, when synced. */
    val serverUnread: Int? = null,
    /** True once the gateway has answered `/motherbase-inbox cron_runs` (synced PC <-> Mobile mode). */
    val gatewayCronSynced: Boolean = false,
    val loading: Boolean = true,
    val error: Words? = null,
    val block: InboxBlock? = null,
    val filter: InboxFilter = InboxFilter.All,
    /** The run open in full; null shows the list. */
    val open: InboxRun? = null,
    val openLoading: Boolean = false,
    /** Why the open run's text is only its start, or null when it is whole (or still coming). */
    val openNote: RunNote? = null,
    /** The follow page: every job with how it reaches the Inbox. */
    val choosing: Boolean = false,
    val jobs: List<CronJob> = emptyList(),
    val jobsLoading: Boolean = false,
    val following: Following = Following(),
    /**
     * [following] is what the gateway has: read from it, or saved to it. Until then (and after a save whose
     * outcome is unknown) the follow page can't change anything, since a save replaces the whole list.
     */
    val followingLoaded: Boolean = false,
    /** Why what this phone follows couldn't be read, while it can't. */
    val followingError: Words? = null,
    val saving: Boolean = false,
    val message: Words? = null,
    /** The gateway may have runs before the oldest one shown. */
    val more: Boolean = false,
    val loadingMore: Boolean = false,
    val moreError: Words? = null,
    /** The run whose whole report is being fetched, to ask about or copy. */
    val fetching: ReportFetch? = null,
    val actionItems: List<ActionInboxItem> = emptyList(),
    val actionLoading: Boolean = false,
    val actionError: String? = null,
    val selectedChannel: String? = null,
    val selectedActionItem: ActionInboxItem? = null,
    val pendingUndo: PendingInboxUndo? = null,
    val togglingJobIds: Set<String> = emptySet(),
    val togglingChannels: Set<String> = emptySet(),
    val removingChannels: Set<String> = emptySet(),
    val channelSessions: List<InboxChannelSession> = emptyList(),
    val channelSessionsLoading: Boolean = false,
    val resettingChannels: Set<String> = emptySet(),
) {
    val visibleActionItems: List<ActionInboxItem>
        get() = actionItems.filter { it.id != pendingUndo?.item?.id }

    val actionChannels: List<Pair<String, Int>>
        get() = visibleActionItems
            .groupBy { it.channel }
            .map { (ch, list) -> ch to list.size }
            .sortedByDescending { it.second }

    val filteredActionItems: List<ActionInboxItem>
        get() {
            val ch = selectedChannel
            val visible = visibleActionItems
            if (ch == null || visible.none { it.channel.equals(ch, ignoreCase = true) }) return visible
            return visible.filter { it.channel.equals(ch, ignoreCase = true) }
        }

    val inboxChannelJobs: List<CronJob>
        get() = jobs.filter { it.isInboxChannel }
    /** Whether the follow page's controls take a change now. */
    val canEditFollowing: Boolean get() = followingLoaded && !saving

    fun isUnread(run: InboxRun): Boolean = run.key !in read && run.at > since

    /** Whether [run] can show as unread again: one from before the Inbox started counts as read whatever is done. */
    fun canMarkUnread(run: InboxRun): Boolean = run.at > since
    val unread: Int get() = serverUnread ?: runs.count(::isUnread)
    val totalBadge: Int get() = visibleActionItems.size + unread
    val agents: List<AgentChip> get() = agentChips(runs, ::isUnread)
    val chips: List<JobChip> get() = jobChips(runs, ::isUnread)

    /** The name [run]'s job shows by. */
    fun nameOf(run: InboxRun): String = run.title
    val failed: Int get() = runs.count { it.failed }

    /**
     * The filter in force: one that no longer fits (e.g. its job/agent left the Inbox or no failures remain)
     * shows everything again. [InboxFilter.Unread] stays selected so clearing the last unread item renders
     * an explicit empty state rather than jumping back to All.
     */
    val shownFilter: InboxFilter get() = filter.takeIf { f ->
        when (f) {
            InboxFilter.All -> true
            InboxFilter.Unread -> true
            InboxFilter.Failed -> runs.any { it.failed }
            is InboxFilter.Agent -> runs.any { it.bot == f.bot }
            is InboxFilter.Job -> runs.any { it.bot == f.bot && it.job == f.job }
        }
    } ?: InboxFilter.All
    val shown: List<InboxRun> get() = runs.filtered(shownFilter, ::isUnread)
}

/**
 * The Inbox: finished runs of the cron jobs this phone follows, newest first. The list is the gateway's
 * (`/herald-push cron inbox`), kept on the phone with the runs that came by push, so it reads offline too.
 * Following a job, and whether it notifies, is set per job on the gateway for this phone.
 *
 * The view model outlives a gateway switch: [bind] to another gateway starts clean, and whatever was still under
 * way for the last one (a list read, a run opened, a save) is cancelled, its answer dropped if it comes anyway.
 */
@OptIn(ExperimentalTime::class, FlowPreview::class)
class InboxViewModel(
    private val api: InboxApi,
    private val store: InboxStore,
    private val cron: CronApi,
    private val push: PushSetup,
    private val connection: GatewayConnection,
    private val settings: SettingsStore,
    /** Takes down the notifications of the runs read here. */
    private val notices: InboxNotices = NoInboxNotices,
) : ViewModel(), InboxActions {

    private val _state = MutableStateFlow(InboxUiState())
    val state: StateFlow<InboxUiState> = _state.asStateFlow()

    private val _events = Channel<InboxEvent>(Channel.BUFFERED)

    /** Chats to open and text to copy, each handed over once. */
    val events: Flow<InboxEvent> = _events.receiveAsFlow()

    private var gateway: SavedGateway? = null

    /** Counts the gateways bound, so work started for one can tell it is no longer wanted. */
    private var generation = 0

    /** Counts the saves of the follow page, so a read that started before one doesn't undo it. */
    private var saves = 0

    /** The page shows, in an open sidebar: only then does it ask the gateway again by itself. */
    private var visible = false

    /** Runs paged in from before the kept ones; only on the screen, never kept. */
    private var older: List<InboxRun> = emptyList()

    /** Moves the store to the bound gateway; every look at the gateway waits for it. */
    private var bindJob: Job? = null
    private var loadJob: Job? = null
    private var openJob: Job? = null
    private var followJob: Job? = null
    private var saveJob: Job? = null
    private var moreJob: Job? = null
    private var fetchJob: Job? = null
    private var actionLoadJob: Job? = null
    private var actionPollJob: Job? = null
    private var channelsJob: Job? = null
    private var undoJob: Job? = null
    private var actionInboxActive = false
    private var gatewayCronSync = false

    /** Where the Inbox's lists were left, for the page to restore scroll positions. */
    val places = mutableMapOf<String, ListPlace>()

    init {
        viewModelScope.launch {
            store.state.collect { kept ->
                // Another gateway's Inbox (the store is shared, and moves first) is not this one's.
                if (store.bound != gateway?.gatewayUrl?.value) return@collect
                _state.update {
                    it.copy(
                        runs = withOlder(kept.runs),
                        read = kept.read,
                        since = kept.since,
                        serverUnread = kept.serverUnread,
                    )
                }
            }
        }
        viewModelScope.launch {
            store.actionInboxUpdates.collect {
                if (actionInboxActive && connection.state.value is ConnectionState.Connected) {
                    loadActionItems(quiet = true)
                    if (_state.value.choosing) loadChannelSessions()
                }
            }
        }
        // A run finished on the gateway: cron output arrives without an event of its own, so a sessions change
        // (an agent run is a session) is the nudge to look again. Each look reads the gateway's output files, so
        // only while the Inbox shows, and once for a burst.
        viewModelScope.launch {
            connection.events.filter { it.type == "sessions.changed" || it.type == "cron.changed" }
                .debounce(1_000)
                .collect {
                    if (idle()) {
                        load(quiet = true)
                        if (actionInboxActive) loadActionItems(quiet = true)
                        if (_state.value.choosing) loadChannelSessions()
                    }
                }
        }
        // Opened while the socket was still coming up: look once it is there. The follow page too, which waits
        // with its controls off until what this phone follows has been read.
        viewModelScope.launch {
            connection.state.map { it is ConnectionState.Connected }.distinctUntilChanged().collect { connected ->
                if (connected && visible && gateway != null) {
                    lookAgain()
                    if (actionInboxActive) loadActionItems(quiet = _state.value.actionItems.isNotEmpty())
                }
            }
        }
        viewModelScope.launch {
            combine(push.status, settings.settings) { status, prefs -> status.state to (prefs?.pushAnywhere == true) }
                .collect { (status, on) ->
                    val block = when {
                        actionInboxActive || gatewayCronSync || isDesktop -> null
                        !on || status == PushStatus.State.Off -> InboxBlock.PushOff
                        status == PushStatus.State.NotInstalled -> InboxBlock.PushOff
                        else -> null
                    }
                    val was = _state.value.block
                    _state.update { it.copy(block = block ?: it.block.takeIf { b -> b == InboxBlock.PluginOld }) }
                    if (was == InboxBlock.PushOff && block == null) load()
                }
        }
    }

    fun bind(gateway: SavedGateway) {
        if (this.gateway == gateway) return
        val first = this.gateway == null
        this.gateway = gateway
        generation++
        gatewayCronSync = false
        listOf(bindJob, loadJob, openJob, followJob, saveJob, moreJob, fetchJob, actionLoadJob, actionPollJob, channelsJob).forEach { it?.cancel() }
        older = emptyList()
        places.clear()
        if (!first) {
            // Nothing of the last gateway's carries over: its jobs, what it follows, the run open, the filter.
            val block = _state.value.block?.takeIf { it == InboxBlock.PushOff }
            _state.value = InboxUiState(block = block)
        }
        val url = gateway.gatewayUrl.value
        val gen = generation
        bindJob = viewModelScope.launch {
            store.bind(url, Clock.System.now().epochSeconds)
            if (gen != generation) return@launch
            val kept = store.state.value
            _state.update {
                it.copy(
                    runs = withOlder(kept.runs),
                    read = kept.read,
                    since = kept.since,
                    serverUnread = kept.serverUnread,
                )
            }
        }
        load()
    }

    /** Whether the page shows; it reads the gateway again when it comes into sight. */
    fun setVisible(visible: Boolean) {
        val was = this.visible
        this.visible = visible
        if (!visible) {
            // A chat asked for out of sight would open by itself later, the next time the Inbox shows.
            fetchJob?.cancel()
            actionPollJob?.cancel()
            while (_events.tryReceive().isSuccess) Unit
        }
        if (visible && !was && gateway != null) {
            lookAgain()
            if (actionInboxActive && _state.value.actionItems.any { it.isRunning }) {
                ensureActionPolling()
            }
        }
    }

    /**
     * Reads the list again, and the follow page when it waits for what this phone follows (it was opened
     * offline, or out of sight when the socket came back): the jobs too, which may not have loaded either.
     */
    private fun lookAgain() {
        load(quiet = _state.value.runs.isNotEmpty())
        val s = _state.value
        if (s.choosing) {
            loadChannelSessions()
            if (!s.followingLoaded && !s.saving && followJob?.isActive != true) chooseJobs()
        }
    }

    fun refresh() {
        load()
        if (actionInboxActive) loadActionItems()
        if (_state.value.choosing) loadChannelSessions()
    }

    override fun refreshAll() {
        load()
        loadActionItems(quiet = false)
        if (_state.value.choosing) loadChannelSessions()
    }

    override fun selectTab(tab: InboxTab) {
        _state.update { it.copy(selectedTab = tab, choosing = false) }
    }

    override fun openAutomation(profile: String?, jobId: String?) {
        val gen = generation
        viewModelScope.launch {
            if (gen != generation) return@launch
            _events.send(InboxEvent.OpenAutomation(profile = profile, jobId = jobId))
        }
    }

    override fun loadActionItems(quiet: Boolean) {
        actionInboxActive = true
        _state.update { state ->
            state.copy(
                block = state.block.takeUnless { it == InboxBlock.PushOff },
                actionLoading = !quiet && state.actionItems.isEmpty(),
                actionError = if (quiet) state.actionError else null,
            )
        }
        val gw = gateway ?: return
        actionLoadJob?.cancel()
        val gen = generation
        actionLoadJob = viewModelScope.launch {
            if (connection.state.value !is ConnectionState.Connected) {
                _state.update { it.copy(actionLoading = false) }
                return@launch
            }
            val result = runCatching { api.actionItems() }
            if (gen != generation) return@launch
            result.onSuccess { fetched ->
                var mergedForStore = emptyList<ActionInboxItem>()
                _state.update { prev ->
                    val bounceById = prev.actionItems.mapNotNull { item -> item.bounceError?.let { item.id to it } }.toMap()
                    val merged = fetched.map { item ->
                        val bounce = bounceById[item.id]
                        if (bounce != null) item.copy(bounceError = bounce) else item
                    }
                    mergedForStore = merged.filter { it.id != prev.pendingUndo?.item?.id }
                    val openSheet = prev.selectedActionItem?.let { sel -> merged.firstOrNull { it.id == sel.id } }
                    prev.copy(
                        actionItems = merged,
                        actionLoading = false,
                        actionError = null,
                        selectedActionItem = openSheet,
                    )
                }
                store.setActionItems(gw.gatewayUrl.value, mergedForStore)
                if (fetched.any { it.isRunning }) {
                    ensureActionPolling()
                }
            }.onFailure { e ->
                _state.update { prev ->
                    prev.copy(
                        actionLoading = false,
                        actionError = if (prev.actionItems.isEmpty() && !quiet) (e.message ?: "Couldn't load Action Inbox") else prev.actionError,
                    )
                }
            }
            if (_state.value.jobs.isEmpty()) {
                val jobsRes = cron.jobs(gw.gatewayUrl)
                if (gen == generation && jobsRes is ApiResult.Success) {
                    _state.update { it.copy(jobs = jobsRes.value.sortedBy { j -> j.displayName.lowercase() }) }
                }
            }
        }
    }

    private fun ensureActionPolling() {
        if (!visible || !actionInboxActive) return
        if (actionPollJob?.isActive == true) return
        val gen = generation
        actionPollJob = viewModelScope.launch {
            var ticks = 0
            while (gen == generation && visible && actionInboxActive && ticks < 80) {
                if (!_state.value.actionItems.any { it.isRunning }) break
                delay(2_500)
                if (gen != generation || !visible || !actionInboxActive) break
                if (connection.state.value is ConnectionState.Connected) {
                    val result = runCatching { api.actionItems() }
                    if (gen != generation) break
                    result.onSuccess { fetched ->
                        val url = gateway?.gatewayUrl?.value
                        var mergedForStore = emptyList<ActionInboxItem>()
                        _state.update { prev ->
                            val bounceById = prev.actionItems.mapNotNull { x -> x.bounceError?.let { x.id to it } }.toMap()
                            val merged = fetched.map { x -> bounceById[x.id]?.let { err -> x.copy(bounceError = err) } ?: x }
                            mergedForStore = merged.filter { it.id != prev.pendingUndo?.item?.id }
                            val openSheet = prev.selectedActionItem?.let { sel -> merged.firstOrNull { it.id == sel.id } }
                            prev.copy(actionItems = merged, actionLoading = false, selectedActionItem = openSheet)
                        }
                        if (url != null) store.setActionItems(url, mergedForStore)
                    }
                }
                ticks++
            }
        }
    }

    override fun selectActionChannel(channel: String?) {
        _state.update { it.copy(selectedChannel = channel) }
    }

    override fun openActionSheet(item: ActionInboxItem) {
        _state.update {
            it.copy(
                selectedActionItem = item.copy(bounceError = null),
                actionItems = it.actionItems.map { x -> if (x.id == item.id) x.copy(bounceError = null) else x },
            )
        }
    }

    override fun closeActionSheet() {
        _state.update { it.copy(selectedActionItem = null) }
    }

    override fun submitActionItem(item: ActionInboxItem, option: String, draft: String) {
        if (item.isRunning) return
        actionLoadJob?.cancel()
        val gen = generation
        val previous = item
        val optimistic = item.copy(
            status = "running",
            selectedOption = option,
            lastDraft = draft,
            bounceError = null,
        )
        _state.update { state ->
            state.copy(
                selectedActionItem = if (state.selectedActionItem?.id == item.id) optimistic else state.selectedActionItem,
                actionItems = state.actionItems.map { x -> if (x.id == item.id) optimistic else x },
            )
        }
        gateway?.gatewayUrl?.value?.let { url -> store.setActionItems(url, _state.value.visibleActionItems) }
        viewModelScope.launch {
            val outcome = runCatching {
                api.actActionItem(
                    id = item.id,
                    option = option,
                    draft = draft,
                    mergedIds = item.mergedIds,
                )
            }
            if (gen != generation) return@launch
            outcome.onSuccess {
                ensureActionPolling()
            }.onFailure { e ->
                val reason = e.message?.takeIf { it.isNotBlank() } ?: "Execution failed on the server"
                val bounced = previous.copy(bounceError = reason)
                _state.update { state ->
                    state.copy(
                        selectedActionItem = if (state.selectedActionItem?.id == item.id) bounced else state.selectedActionItem,
                        actionItems = state.actionItems.map { x -> if (x.id == item.id) bounced else x },
                        message = Words.Raw("Error for ${item.sender}: $reason"),
                    )
                }
                gateway?.gatewayUrl?.value?.let { url -> store.setActionItems(url, _state.value.visibleActionItems) }
            }
        }
    }

    override fun dismissActionItem(item: ActionInboxItem) {
        startPendingUndo(PendingInboxUndo(item = item.copy(bounceError = null), kind = PendingUndoKind.Dismiss))
    }

    override fun undoPendingAction() {
        undoJob?.cancel()
        undoJob = null
        _state.update { it.copy(pendingUndo = null) }
        gateway?.gatewayUrl?.value?.let { url -> store.setActionItems(url, _state.value.visibleActionItems) }
    }

    private fun startPendingUndo(nextUndo: PendingInboxUndo) {
        val existing = _state.value.pendingUndo
        undoJob?.cancel()
        if (existing != null && existing.item.id != nextUndo.item.id) {
            val gen = generation
            viewModelScope.launch { commitUndoNow(existing, gen) }
        }
        _state.update { state ->
            state.copy(
                selectedActionItem = if (state.selectedActionItem?.id == nextUndo.item.id) null else state.selectedActionItem,
                pendingUndo = nextUndo,
            )
        }
        gateway?.gatewayUrl?.value?.let { url -> store.setActionItems(url, _state.value.visibleActionItems) }
        val gen = generation
        undoJob = viewModelScope.launch {
            delay(UNDO_DELAY_MS)
            if (gen != generation) return@launch
            val current = _state.value.pendingUndo
            if (current?.item?.id == nextUndo.item.id) {
                _state.update { it.copy(pendingUndo = null) }
                commitUndoNow(current, gen)
            }
        }
    }

    private suspend fun commitUndoNow(undo: PendingInboxUndo, gen: Int) {
        val item = undo.item
        // Optimistically remove from actionItems while committing
        _state.update { it.copy(actionItems = it.actionItems.filter { x -> x.id != item.id }) }
        gateway?.gatewayUrl?.value?.let { url -> store.setActionItems(url, _state.value.visibleActionItems) }
        val outcome = runCatching {
            when (undo.kind) {
                PendingUndoKind.Act -> api.actActionItem(
                    id = item.id,
                    option = undo.option ?: "A",
                    draft = undo.draft,
                    mergedIds = item.mergedIds,
                )
                PendingUndoKind.Dismiss -> api.resolveActionItem(
                    id = item.id,
                    mergedIds = item.mergedIds,
                    reason = "dismissed",
                )
            }
        }
        if (gen != generation) return
        outcome.onFailure { e ->
            // Auto-Bounce back to the top of the Inbox with an error badge
            val reason = e.message?.takeIf { it.isNotBlank() } ?: "Execution failed on the server"
            val bounced = item.copy(bounceError = reason)
            _state.update { state ->
                state.copy(
                    actionItems = listOf(bounced) + state.actionItems.filter { x -> x.id != item.id },
                    message = Words.Raw("Restored ${item.sender}: $reason"),
                )
            }
            gateway?.gatewayUrl?.value?.let { url -> store.setActionItems(url, _state.value.visibleActionItems) }
        }
    }

    override fun escalateActionItemToChat(item: ActionInboxItem) {
        val url = gateway?.gatewayUrl?.value ?: return
        val gen = generation
        _state.update {
            it.copy(
                selectedActionItem = if (it.selectedActionItem?.id == item.id) null else it.selectedActionItem,
                actionItems = it.actionItems.filter { x -> x.id != item.id },
            )
        }
        store.setActionItems(url, _state.value.visibleActionItems)
        viewModelScope.launch {
            runCatching { api.resolveActionItem(item.id, item.mergedIds, reason = "escalated_to_chat") }
            if (gen != generation) return@launch
            val optionsText = item.options.joinToString("\n") { opt ->
                val rec = if (opt.recommended) " (recommended)" else ""
                "${opt.key}) ${opt.label}$rec"
            }
            val contextPrompt = buildString {
                append("From Action Inbox (${item.channel} · ${item.sender}")
                if (item.timeLabel.isNotBlank()) append(" · ${item.timeLabel}")
                append("):\n\n")
                append(item.summary.trim())
                if (optionsText.isNotBlank()) {
                    append("\n\nSuggested options:\n")
                    append(optionsText)
                }
                append("\n\nPlease review the full attached context and help me handle this:")
            }
            val attachment = OutgoingAttachment(
                id = "ibx-${item.id.hashCode().toUInt().toString(16)}",
                name = "${item.channel}-${item.sender.take(30)}.md".replace(Regex("[/\\\\:*?\"<>|]"), "_"),
                mimeType = "text/markdown",
                bytes = item.rawText.encodeToByteArray(),
            )
            val draft = ComposeDraft(
                text = contextPrompt,
                attachments = listOf(attachment),
                start = DraftStart.Typing,
            )
            _events.send(
                InboxEvent.OpenChat(
                    ReportChat(
                        gatewayUrl = url,
                        profile = "default",
                        title = "${item.channel} · ${item.sender}",
                        draft = draft,
                    ),
                ),
            )
        }
    }

    override fun toggleInboxChannel(job: CronJob, enabled: Boolean) {
        val url = gateway?.gatewayUrl ?: return
        if (job.id in _state.value.togglingJobIds) return
        val gen = generation
        _state.update { it.copy(togglingJobIds = it.togglingJobIds + job.id) }
        viewModelScope.launch {
            val res = if (enabled) cron.resume(url, job.id, job.profile) else cron.pause(url, job.id, job.profile)
            if (gen != generation) return@launch
            if (res is ApiResult.Success) {
                val updated = res.value
                _state.update { state ->
                    state.copy(
                        togglingJobIds = state.togglingJobIds - job.id,
                        jobs = state.jobs.map { j -> if (j.id == job.id) updated else j },
                        message = Words.Raw("${job.displayName}: ${if (updated.enabled && !updated.paused) "Enabled" else "Paused"}"),
                    )
                }
            } else {
                _state.update { state ->
                    state.copy(
                        togglingJobIds = state.togglingJobIds - job.id,
                        message = Words.Raw("Couldn't update channel ${job.displayName}"),
                    )
                }
            }
        }
    }

    override fun toggleChannel(channel: InboxChannelSession, enabled: Boolean) {
        if (channel.key in _state.value.togglingChannels) return
        val gen = generation
        val display = channel.label.ifBlank { channel.key }
        _state.update { it.copy(togglingChannels = it.togglingChannels + channel.key) }
        viewModelScope.launch {
            val res = runCatching { api.toggleChannel(channel.key, enabled) }
            if (gen != generation) return@launch
            res.onSuccess { list ->
                val updated = list.firstOrNull { it.key == channel.key }
                val active = updated?.isEnabled ?: enabled
                _state.update { state ->
                    state.copy(
                        channelSessions = list,
                        togglingChannels = state.togglingChannels - channel.key,
                        jobs = state.jobs.map { j ->
                            if (channel.cronJobId.isNotBlank() && j.id == channel.cronJobId) {
                                j.copy(enabled = active, state = if (active) "scheduled" else "paused")
                            } else {
                                j
                            }
                        },
                        message = Words.Raw("$display: ${if (active) "Enabled" else "Paused"}"),
                    )
                }
            }.onFailure { e ->
                _state.update { state -> state.copy(togglingChannels = state.togglingChannels - channel.key) }
                val matchingJob = channel.cronJobId.takeIf(String::isNotBlank)
                    ?.let { cid -> _state.value.jobs.firstOrNull { it.id == cid } }
                if (matchingJob != null && InboxApi.isUsage(e.message)) {
                    toggleInboxChannel(matchingJob, enabled)
                } else {
                    _state.update { state ->
                        state.copy(message = Words.Raw(e.message ?: "Couldn't update channel $display"))
                    }
                }
            }
        }
    }

    override fun removeChannel(channel: InboxChannelSession, deleteCollector: Boolean) {
        if (channel.key in _state.value.removingChannels) return
        val gen = generation
        val display = channel.label.ifBlank { channel.key }
        _state.update { it.copy(removingChannels = it.removingChannels + channel.key) }
        viewModelScope.launch {
            val res = runCatching { api.removeChannel(channel.key, deleteCollector) }
            if (gen != generation) return@launch
            res.onSuccess { list ->
                _state.update { state ->
                    state.copy(
                        channelSessions = list,
                        removingChannels = state.removingChannels - channel.key,
                        jobs = if (deleteCollector && channel.cronJobId.isNotBlank()) {
                            state.jobs.filterNot { it.id == channel.cronJobId }
                        } else {
                            state.jobs
                        },
                        message = Words.Raw("Removed $display"),
                    )
                }
                if (actionInboxActive) loadActionItems(quiet = true)
            }.onFailure { e ->
                _state.update { state ->
                    state.copy(
                        removingChannels = state.removingChannels - channel.key,
                        message = Words.Raw(e.message ?: "Couldn't remove channel $display"),
                    )
                }
            }
        }
    }

    override fun startAddInboxSource() {
        val url = gateway?.gatewayUrl?.value ?: return
        val gen = generation
        viewModelScope.launch {
            if (gen != generation) return@launch
            _events.send(
                InboxEvent.OpenChat(
                    ReportChat(
                        gatewayUrl = url,
                        profile = "default",
                        title = "Add Inbox Source",
                        draft = ComposeDraft(
                            text = ADD_SOURCE_SETUP_COMMAND,
                            start = DraftStart.Send,
                        ),
                    ),
                ),
            )
        }
    }

    override fun openChannelSetupSession(channel: InboxChannelSession) {
        val url = gateway?.gatewayUrl?.value ?: return
        val display = channel.label.ifBlank { channel.key }
        val setupSid = channel.setupSessionId.trim()
        val gen = generation
        viewModelScope.launch {
            if (gen != generation) return@launch
            val chat = if (setupSid.isNotEmpty()) {
                ReportChat(
                    gatewayUrl = url,
                    profile = "default",
                    title = "Setup Inbox · $display",
                    storedSessionId = setupSid,
                )
            } else {
                ReportChat(
                    gatewayUrl = url,
                    profile = "default",
                    title = "Setup Inbox · $display",
                    draft = ComposeDraft(
                        text = "$ADD_SOURCE_SETUP_COMMAND ${channel.key}",
                        start = DraftStart.Send,
                    ),
                )
            }
            _events.send(InboxEvent.OpenChat(chat))
        }
    }

    override fun loadChannelSessions() {
        val gen = generation
        _state.update { it.copy(channelSessionsLoading = it.channelSessions.isEmpty()) }
        channelsJob?.cancel()
        channelsJob = viewModelScope.launch {
            if (connection.state.value !is ConnectionState.Connected) {
                _state.update { it.copy(channelSessionsLoading = false) }
                return@launch
            }
            runCatching { api.channelSessions() }
                .onSuccess { list ->
                    if (gen != generation) return@onSuccess
                    _state.update { it.copy(channelSessions = list, channelSessionsLoading = false) }
                }
                .onFailure {
                    if (gen != generation) return@onFailure
                    _state.update { it.copy(channelSessionsLoading = false) }
                }
        }
    }

    override fun openChannelSession(channel: InboxChannelSession) {
        val url = gateway?.gatewayUrl?.value ?: return
        val sid = channel.sessionId.trim()
        if (sid.isEmpty()) {
            _state.update { it.copy(message = Words.Raw("${channel.label} has no active session yet (created on first task)")) }
            return
        }
        val gen = generation
        viewModelScope.launch {
            if (gen != generation) return@launch
            _events.send(
                InboxEvent.OpenChat(
                    ReportChat(
                        gatewayUrl = url,
                        profile = "default",
                        title = channel.sessionTitle.ifBlank { "Inbox · ${channel.label}" },
                        storedSessionId = sid,
                    ),
                ),
            )
        }
    }

    override fun resetChannelSession(channel: InboxChannelSession) {
        if (channel.key in _state.value.resettingChannels) return
        val gen = generation
        _state.update { it.copy(resettingChannels = it.resettingChannels + channel.key) }
        viewModelScope.launch {
            val res = runCatching { api.resetChannelSession(channel.key) }
            if (gen != generation) return@launch
            res.onSuccess { list ->
                val updated = list.firstOrNull { it.key == channel.key }
                val label = updated?.sessionTitle ?: "new ${channel.label} session"
                _state.update { state ->
                    state.copy(
                        channelSessions = list,
                        resettingChannels = state.resettingChannels - channel.key,
                        message = Words.Raw("Switched ${channel.label} to a clean session: $label"),
                    )
                }
            }.onFailure { e ->
                _state.update { state ->
                    state.copy(
                        resettingChannels = state.resettingChannels - channel.key,
                        message = Words.Raw(e.message ?: "Couldn't reset ${channel.label} session"),
                    )
                }
            }
        }
    }

    override fun setFilter(filter: InboxFilter) = _state.update { it.copy(filter = filter) }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    /** Nothing open over the list, and the list in sight: a background look won't get in the way. */
    private fun idle(): Boolean = visible && gateway != null && _state.value.open == null && !_state.value.choosing

    private fun load(quiet: Boolean = false) {
        if (gateway == null) return
        loadJob?.cancel()
        val gen = generation
        loadJob = viewModelScope.launch { loadNow(quiet, gen) }
    }

    private suspend fun loadNow(quiet: Boolean, gen: Int) {
        bindJob?.join()
        val url = gateway?.gatewayUrl?.value ?: return
        if (gen != generation) return
        if (!quiet) _state.update { it.copy(loading = it.runs.isEmpty(), error = null) }
        if (connection.state.value is ConnectionState.Connected) {
            if (gatewayCronSync) {
                val gwResult = runCatching { api.gatewayCronRuns(InboxApi.PAGE) }
                if (gen != generation) return
                gwResult.onSuccess { page ->
                    if (page != null) {
                        applyGatewayPage(url, page, quiet, gen)
                        return
                    }
                    gatewayCronSync = false
                }.onFailure { e ->
                    _state.update {
                        it.copy(
                            loading = false,
                            error = if (it.runs.isNotEmpty() || quiet) null else e.said(Res.string.inbox_load_failed),
                        )
                    }
                    return
                }
            } else {
                val probe = runCatching { api.gatewayCronRuns(InboxApi.PAGE) }.getOrNull()
                if (gen != generation) return
                if (probe != null) {
                    gatewayCronSync = true
                    applyGatewayPage(url, probe, quiet, gen)
                    return
                }
            }
        }
        if (!ready()) {
            _state.update { it.copy(loading = false) }
            return
        }
        val result = runCatching { api.runs(InboxApi.PAGE) }
        if (gen != generation) return
        result.onSuccess { runs ->
            // A full look back starts the paging over; a quiet one keeps what was paged in.
            if (!quiet) older = emptyList()
            store.replace(url, runs, complete = runs.size < InboxApi.PAGE)
            if (gen != generation) return
            val dismissed = if (store.bound == url) store.state.value.dismissed else emptySet()
            if (dismissed.isNotEmpty()) older = older.filterNot { it.key in dismissed }
            _state.update {
                it.copy(
                    // The store holds another gateway's Inbox when it moved meanwhile: this one's runs stay.
                    runs = if (store.bound == url) withOlder(store.state.value.runs) else it.runs,
                    loading = false,
                    error = null,
                    block = it.block.takeIf { b -> b == InboxBlock.PushOff },
                    more = if (quiet && older.isNotEmpty()) it.more else runs.size >= InboxApi.PAGE,
                    moreError = null,
                )
            }
        }.onFailure { e ->
            val old = e is InboxPluginTooOld
            _state.update {
                it.copy(
                    loading = false,
                    block = if (old) InboxBlock.PluginOld else it.block,
                    error = if (old || it.runs.isNotEmpty() || quiet) null else e.said(Res.string.inbox_load_failed),
                )
            }
        }
    }

    private suspend fun applyGatewayPage(url: String, page: GatewayCronRuns, quiet: Boolean, gen: Int) {
        if (!quiet) older = emptyList()
        store.applyGatewaySnapshot(url, page)
        if (gen != generation) return
        val dismissed = if (store.bound == url) store.state.value.dismissed else page.dismissed
        if (dismissed.isNotEmpty()) older = older.filterNot { it.key in dismissed }
        val kept = if (store.bound == url) store.state.value else null
        _state.update {
            it.copy(
                runs = kept?.let { k -> withOlder(k.runs) } ?: it.runs,
                read = kept?.read ?: page.read,
                since = kept?.since ?: page.since,
                serverUnread = page.unread,
                gatewayCronSynced = true,
                loading = false,
                error = null,
                block = null,
                more = if (quiet && older.isNotEmpty()) it.more else page.hasMore,
                moreError = null,
            )
        }
    }

    override fun loadMore() {
        val s = _state.value
        val url = gateway?.gatewayUrl?.value ?: return
        if (!s.more || s.loadingMore || moreJob?.isActive == true) return
        val before = pageCursor(s.runs) ?: return
        val gen = generation
        _state.update { it.copy(loadingMore = true, moreError = null) }
        moreJob = viewModelScope.launch {
            if (gatewayCronSync) {
                if (connection.state.value !is ConnectionState.Connected) {
                    _state.update { it.copy(loadingMore = false, moreError = words(Res.string.inbox_not_connected)) }
                    return@launch
                }
                val gwResult = runCatching { api.gatewayCronRuns(InboxApi.PAGE, before) }
                if (gen != generation) return@launch
                gwResult.onSuccess { page ->
                    if (page == null) {
                        _state.update { it.copy(loadingMore = false, more = false) }
                        return@onSuccess
                    }
                    val dismissed = (if (store.bound == url) store.state.value.dismissed else emptySet()) + page.dismissed
                    val visiblePage = if (dismissed.isEmpty()) page.runs else page.runs.filterNot { it.key in dismissed }
                    val (added, _) = pageIn(_state.value.runs, visiblePage, InboxApi.PAGE)
                    older = (older + added).distinctBy { it.key }
                    _state.update {
                        it.copy(
                            runs = withOlder(it.runs),
                            read = it.read + page.read,
                            serverUnread = page.unread,
                            loadingMore = false,
                            more = page.hasMore,
                        )
                    }
                }.onFailure { e ->
                    _state.update { it.copy(loadingMore = false, moreError = e.said(Res.string.inbox_load_more_failed)) }
                }
                return@launch
            }
            val result = if (ready()) runCatching { api.runs(InboxApi.PAGE, before) } else null
            if (gen != generation) return@launch
            if (result == null) {
                _state.update { it.copy(loadingMore = false, moreError = words(Res.string.inbox_not_connected)) }
                return@launch
            }
            result.onSuccess { page ->
                val dismissed = if (store.bound == url) store.state.value.dismissed else emptySet()
                val visiblePage = if (dismissed.isEmpty()) page else page.filterNot { it.key in dismissed }
                val (added, _) = pageIn(_state.value.runs, visiblePage, InboxApi.PAGE)
                val known = _state.value.runs.mapTo(mutableSetOf()) { it.key }
                val more = page.size >= InboxApi.PAGE && page.any { it.key !in known }
                older = (older + added).distinctBy { it.key }
                // Onto the runs shown, which are this gateway's: the shared store may hold another's.
                _state.update { it.copy(runs = withOlder(it.runs), loadingMore = false, more = more) }
            }.onFailure { e ->
                _state.update { it.copy(loadingMore = false, moreError = e.said(Res.string.inbox_load_more_failed)) }
            }
        }
    }

    /** The kept runs and the ones paged in from before them, newest first, each once. */
    private fun withOlder(kept: List<InboxRun>): List<InboxRun> =
        if (older.isEmpty()) kept else (kept + older).distinctBy { it.key }.sortedByDescending { it.at }

    /** Whether the gateway can be asked now: connected, with Notifications anywhere on. */
    private suspend fun ready(): Boolean {
        if (connection.state.value !is ConnectionState.Connected) return false
        val prefs = settings.settings.first { it != null }
        if (prefs?.pushAnywhere != true) {
            if (!actionInboxActive && !isDesktop) _state.update { it.copy(block = InboxBlock.PushOff) }
            return false
        }
        return true
    }

    private suspend fun readRunFromGateway(run: InboxRun): Pair<InboxRun?, RunNote?> {
        val connected = connection.state.value is ConnectionState.Connected
        if (connected && gatewayCronSync) {
            return runCatching { api.gatewayCronRead(run.bot, run.job, run.run) }.fold(
                onSuccess = { res ->
                    when (res) {
                        is GatewayCronReadResult.Found -> res.run.keeping(run) to null
                        GatewayCronReadResult.Missing -> null to RunNote.Gone
                        GatewayCronReadResult.Unsupported -> readLegacyRun(run)
                    }
                },
                onFailure = { null to RunNote.Failed },
            )
        }
        if (connected && !ready()) {
            val probe = runCatching { api.gatewayCronRead(run.bot, run.job, run.run) }.getOrNull()
            when (probe) {
                is GatewayCronReadResult.Found -> {
                    gatewayCronSync = true
                    _state.update { it.copy(gatewayCronSynced = true, block = null) }
                    return probe.run.keeping(run) to null
                }
                GatewayCronReadResult.Missing -> {
                    gatewayCronSync = true
                    _state.update { it.copy(gatewayCronSynced = true, block = null) }
                    return null to RunNote.Gone
                }
                else -> return null to RunNote.Offline
            }
        }
        return readLegacyRun(run)
    }

    private suspend fun readLegacyRun(run: InboxRun): Pair<InboxRun?, RunNote?> = when {
        !ready() -> null to RunNote.Offline
        else -> runCatching { api.read(run)?.keeping(run) }.fold(
            onSuccess = { it to (if (it == null) RunNote.Gone else null) },
            onFailure = { null to RunNote.Failed },
        )
    }

    override fun open(run: InboxRun) {
        val url = gateway?.gatewayUrl?.value ?: return
        val gen = generation
        _state.update { it.copy(open = run, openLoading = true, openNote = null) }
        openJob?.cancel()
        openJob = viewModelScope.launch {
            bindJob?.join()
            if (gen != generation) return@launch
            markRead(url, listOf(run))
            val (full, note) = readRunFromGateway(run)
            if (gen != generation) return@launch
            if (full != null) {
                store.add(url, full)
                if (older.any { it.key == full.key }) older = older.map { if (it.key == full.key) full.asKept() else it }
            }
            _state.update { state ->
                if (state.open?.key != run.key) return@update state
                state.copy(open = full ?: run, openLoading = false, openNote = note)
            }
        }
    }

    /** Opens the run [key] names ([InboxRun.key]), or Action Inbox card (`action_inbox:<id>`). */
    fun openKey(key: String) {
        val gen = generation
        openJob?.cancel()
        if (key == "action_inbox" || key.startsWith("action_inbox:")) {
            val targetId = key.removePrefix("action_inbox:").takeIf { it.isNotBlank() }
            _state.update { it.copy(selectedTab = InboxTab.Channels, choosing = false, open = null) }
            loadActionItems(quiet = false)
            if (targetId != null) {
                openJob = viewModelScope.launch {
                    val existing = _state.value.actionItems.firstOrNull { it.id == targetId }
                    if (existing != null) {
                        openActionSheet(existing)
                        return@launch
                    }
                    withTimeoutOrNull(OPEN_KEY_WAIT_MS) {
                        state.first { s -> s.actionItems.any { it.id == targetId } }
                    }?.actionItems?.firstOrNull { it.id == targetId }?.let { item ->
                        if (gen == generation) openActionSheet(item)
                    }
                }
            }
            return
        }
        _state.update { it.copy(selectedTab = InboxTab.Reports, choosing = false) }
        openJob = viewModelScope.launch {
            // The push that brought it may still be on its way into the store.
            val run = withTimeoutOrNull(OPEN_KEY_WAIT_MS) {
                store.state.first { kept -> store.bound == gateway?.gatewayUrl?.value && kept.runs.any { it.key == key } }
            }?.runs?.firstOrNull { it.key == key }
            if (gen != generation) return@launch
            if (run == null) {
                val gone = if (isDesktop) Res.string.inbox_report_not_here_computer else Res.string.inbox_report_not_here_phone
                _state.update { it.copy(message = words(gone)) }
                return@launch
            }
            open(run)
        }
    }

    override fun closeRun() {
        openJob?.cancel()
        _state.update { it.copy(open = null, openLoading = false, openNote = null) }
    }

    override fun markAllRead() {
        val url = gateway?.gatewayUrl?.value ?: return
        val also = older
        val hasMore = _state.value.more
        val gen = generation
        viewModelScope.launch {
            bindJob?.join()
            if (gen != generation) return@launch
            val kept = store.state.value.takeIf { store.bound == url }
            val all = kept?.runs.orEmpty() + also
            val unreadKeys = all.filter { kept?.isUnread(it) ?: _state.value.isUnread(it) }.map { it.key }.distinct()
            store.markAllRead(url, also)
            notices.runsRead(url, all.map { it.key })
            if (gatewayCronSync && connection.state.value is ConnectionState.Connected) {
                val cutoff = if (hasMore || unreadKeys.size >= 200 || unreadKeys.isEmpty()) {
                    maxOf(Clock.System.now().epochSeconds, all.maxOfOrNull { it.at } ?: 0L)
                } else {
                    null
                }
                val synced = runCatching {
                    api.syncGatewayCronState("read_all", keys = unreadKeys, before = cutoff)
                }.getOrNull()
                if (gen == generation && synced != null) {
                    store.applyGatewayState(url, synced.since, synced.unread)
                }
            }
        }
    }

    override fun setRead(run: InboxRun, read: Boolean) {
        val url = gateway?.gatewayUrl?.value ?: return
        if (!read && !_state.value.canMarkUnread(run)) return
        val gen = generation
        viewModelScope.launch {
            bindJob?.join()
            if (gen != generation) return@launch
            if (read) {
                markRead(url, listOf(run))
            } else {
                store.markUnread(url, run)
                if (gatewayCronSync && connection.state.value is ConnectionState.Connected) {
                    val synced = runCatching { api.syncGatewayCronState("unread", listOf(run.key)) }.getOrNull()
                    if (gen == generation && synced != null) {
                        store.applyGatewayState(url, synced.since, synced.unread)
                    }
                }
            }
        }
    }

    override fun markFolderRead(filter: InboxFilter) {
        val url = gateway?.gatewayUrl?.value ?: return
        val s = _state.value
        val runs = s.runs.filtered(filter, s::isUnread)
        if (runs.isEmpty()) return
        val gen = generation
        viewModelScope.launch {
            bindJob?.join()
            if (gen != generation) return@launch
            markRead(url, runs)
        }
    }

    /** [runs] count as read, and their notifications go; syncs to gateway when [gatewayCronSync] is active. */
    private suspend fun markRead(url: String, runs: List<InboxRun>) {
        store.markRead(url, runs)
        val keys = runs.map { it.key }
        notices.runsRead(url, keys)
        if (gatewayCronSync && keys.isNotEmpty() && connection.state.value is ConnectionState.Connected) {
            val synced = runCatching { api.syncGatewayCronState("read", keys) }.getOrNull()
            if (synced != null && gateway?.gatewayUrl?.value == url) {
                store.applyGatewayState(url, synced.since, synced.unread)
            }
        }
    }

    override fun dismissRun(run: InboxRun) = dismissBatch(listOf(run), words(Res.string.inbox_dismissed_report))

    override fun clearReadRuns(filter: InboxFilter) {
        val s = _state.value
        val targets = s.runs.filtered(filter, s::isUnread).filter { !s.isUnread(it) }
        if (targets.isEmpty()) return
        val notice = words(if (targets.size == 1) Res.string.inbox_cleared_one else Res.string.inbox_cleared_many, targets.size)
        dismissBatch(targets, notice)
    }

    private fun dismissBatch(targets: List<InboxRun>, notice: Words) {
        val url = gateway?.gatewayUrl?.value ?: return
        if (targets.isEmpty()) return
        val keys = targets.mapTo(mutableSetOf()) { it.key }
        older = older.filterNot { it.key in keys }
        if (_state.value.open?.key in keys) openJob?.cancel()
        val gen = generation
        _state.update { state ->
            val closeOpen = state.open?.key in keys
            state.copy(
                open = if (closeOpen) null else state.open,
                openLoading = if (closeOpen) false else state.openLoading,
                openNote = if (closeOpen) null else state.openNote,
            )
        }
        viewModelScope.launch {
            bindJob?.join()
            if (gen != generation) return@launch
            store.dismissRuns(url, targets)
            notices.runsRead(url, keys)
            if (gen == generation) _state.update { it.copy(message = notice) }
            if (gatewayCronSync && connection.state.value is ConnectionState.Connected) {
                val synced = runCatching { api.syncGatewayCronState("dismiss", keys) }.getOrNull()
                if (gen == generation && synced != null) {
                    store.applyGatewayState(url, synced.since, synced.unread)
                }
            }
        }
    }

    override fun ask(run: InboxRun) = fetchWhole(run, ask = true) { url, whole, note ->
        if (whole == null) {
            _state.update { it.copy(message = note.askText()) }
            return@fetchWhole
        }
        markRead(url, listOf(run))
        val name = _state.value.nameOf(run)
        _events.send(InboxEvent.OpenChat(ReportChat(url, run.bot, name, draft = reportDraft(whole, name))))
    }

    override fun continueChat(run: InboxRun) {
        val url = gateway?.gatewayUrl?.value ?: return
        val session = run.session ?: return
        val gen = generation
        viewModelScope.launch {
            bindJob?.join()
            if (gen != generation) return@launch
            markRead(url, listOf(run))
            _events.send(
                InboxEvent.OpenChat(
                    ReportChat(
                        gatewayUrl = url,
                        profile = run.bot,
                        title = _state.value.nameOf(run),
                        storedSessionId = session,
                        readOnly = run.sessionReadOnly,
                    ),
                ),
            )
        }
    }

    override fun copy(run: InboxRun) = fetchWhole(run, ask = false) { _, whole, note ->
        _events.send(InboxEvent.Copy(whole?.text ?: run.text))
        val message = when {
            whole == null -> note.copyText()
            // The ask's file says so on its first line; the clipboard keeps the report's own text, so this says it.
            whole.truncated -> Res.string.inbox_copied_truncated
            else -> Res.string.inbox_copied
        }
        _state.update { it.copy(message = words(message)) }
    }

    /**
     * Gets [run]'s whole report: the one open, when it came whole, else a read from the gateway; then [then] with it,
     * or with null and why there's only the start. One at a time: a second tap waits for nothing. Dropped once the
     * Inbox moves to another gateway.
     */
    private fun fetchWhole(run: InboxRun, ask: Boolean, then: suspend (url: String, whole: InboxRun?, note: RunNote) -> Unit) {
        val url = gateway?.gatewayUrl?.value ?: return
        if (fetchJob?.isActive == true) return
        val gen = generation
        _state.update { it.copy(fetching = ReportFetch(run.key, ask)) }
        fetchJob = viewModelScope.launch {
            try {
                bindJob?.join()
                // The run still opening is being read already: that read is the one to wait for, not a second.
                if (_state.value.let { it.open?.key == run.key && it.openLoading }) openJob?.join()
                val s = _state.value
                val shown = s.open?.takeIf { it.key == run.key && !s.openLoading && s.openNote == null }
                val (whole, note) = if (shown != null) {
                    shown to RunNote.Failed
                } else {
                    val (read, readNote) = readRunFromGateway(run)
                    read to (readNote ?: RunNote.Gone)
                }
                if (gen != generation) return@launch
                // The plugin's read carries the run's chat too, or says it has none now; a list from an older one may not have.
                val kept = whole?.keeping(run)
                if (kept != null && shown == null) {
                    store.add(url, kept)
                    if (older.any { it.key == kept.key }) older = older.map { if (it.key == kept.key) kept.asKept() else it }
                }
                then(url, kept, note)
            } finally {
                if (gen == generation) _state.update { it.copy(fetching = null) }
            }
        }
    }

    private fun RunNote.askText(): Words = words(
        when (this) {
            RunNote.Offline -> Res.string.inbox_ask_offline
            RunNote.Gone -> Res.string.inbox_ask_gone
            RunNote.Failed -> Res.string.inbox_ask_failed
        },
    )

    /** What a copy of only the report's start says, by why there's only its start. */
    private fun RunNote.copyText(): StringResource = when (this) {
        RunNote.Offline -> Res.string.inbox_copied_start_offline
        RunNote.Gone -> Res.string.inbox_copied_start_gone
        RunNote.Failed -> Res.string.inbox_copied_start_failed
    }

    /** Opens the follow & channel-sessions settings page. */
    override fun chooseJobs() {
        val url = gateway?.gatewayUrl ?: return
        val gen = generation
        _state.update { it.copy(choosing = true, jobsLoading = it.jobs.isEmpty(), followingError = null) }
        loadChannelSessions()
        followJob?.cancel()
        followJob = viewModelScope.launch {
            val jobs = cron.jobs(url)
            if (gen != generation) return@launch
            _state.update {
                it.copy(
                    jobs = (jobs as? ApiResult.Success)?.value?.sortedBy { job -> job.displayName.lowercase() } ?: it.jobs,
                    jobsLoading = false,
                    message = if (jobs !is ApiResult.Success) words(Res.string.inbox_jobs_load_failed) else it.message,
                )
            }
            readFollowing(gen)
        }
    }

    /**
     * Reads followed jobs from the gateway. An answer is dropped when a save started after it was
     * asked: the save's own answer is newer.
     */
    private suspend fun readFollowing(gen: Int) {
        val savesBefore = saves
        val connected = connection.state.value is ConnectionState.Connected
        val result = when {
            connected && gatewayCronSync -> runCatching {
                api.gatewayCronFollowing() ?: if (ready()) api.following() else throw IllegalStateException("offline")
            }.takeIf { it.exceptionOrNull()?.message != "offline" }
            connected && !ready() -> runCatching { api.gatewayCronFollowing() }.let { res ->
                val value = res.getOrNull()
                if (value != null) {
                    gatewayCronSync = true
                    _state.update { it.copy(gatewayCronSynced = true, block = null) }
                    Result.success(value)
                } else {
                    null
                }
            }
            ready() -> runCatching { api.following() }
            else -> null
        }
        if (gen != generation || saves != savesBefore) return
        if (result == null) {
            _state.update { it.copy(followingLoaded = false, followingError = words(Res.string.inbox_following_offline)) }
            return
        }
        result.onSuccess { following ->
            _state.update { it.copy(following = following, followingLoaded = true, followingError = null) }
        }.onFailure { e ->
            _state.update { it.copy(followingLoaded = false, followingError = followingErrorText(e)) }
        }
    }

    override fun closeJobs() = _state.update { it.copy(choosing = false) }

    override fun setFollow(job: CronJob, follow: Follow) =
        save { if (gatewayCronSync) it.with(job.profile, job.id, follow) else it.with(job.id, follow) }

    override fun setFailures(on: Boolean) = save { it.copy(failures = on) }

    /** Every job, new ones too, to [follow]: All on (into the Inbox) or All off. */
    override fun setAll(follow: Follow) = save { it.all(follow) }

    /** Saves [change] of what the gateway has; nothing until that has been read, as a save replaces all of it. */
    private fun save(change: (Following) -> Following) {
        val s = _state.value
        val url = gateway?.gatewayUrl?.value ?: return
        if (!s.canEditFollowing) return
        val before = s.following
        val next = change(before)
        val gen = generation
        saves++
        _state.update { it.copy(following = next, saving = true) }
        saveJob = viewModelScope.launch {
            val useGateway = gatewayCronSync
            if (useGateway) {
                if (connection.state.value !is ConnectionState.Connected) {
                    if (gen == generation) _state.update { it.copy(following = before, saving = false, message = words(Res.string.inbox_change_offline)) }
                    return@launch
                }
            } else if (!ready()) {
                // Nothing was sent, so nothing changed on the gateway.
                if (gen == generation) _state.update { it.copy(following = before, saving = false, message = words(Res.string.inbox_change_offline)) }
                return@launch
            }
            val saved = runCatching {
                if (useGateway) api.setGatewayCronFollowing(next) ?: api.setFollowing(next) else api.setFollowing(next)
            }
            if (gen != generation) return@launch
            saved.onSuccess { following ->
                _state.update { it.copy(following = following, followingLoaded = true, saving = false) }
                // The gateway only lists what is followed now; the runs kept from before would stay on show.
                store.prune(url, following::covers)
                older = older.filter(following::covers)
                load(quiet = true)
            }.onFailure { e ->
                // The save may have reached the gateway though its answer didn't (or was only partly applied,
                // by an old plugin): what it has now is asked again rather than guessed.
                _state.update { it.copy(message = saveErrorText(e)) }
                val reread = runCatching {
                    if (useGateway) api.gatewayCronFollowing() ?: api.following() else api.following()
                }
                if (gen != generation) return@launch
                reread.onSuccess { following ->
                    _state.update { it.copy(following = following, followingLoaded = true, saving = false, followingError = null) }
                }.onFailure { again ->
                    _state.update {
                        it.copy(
                            followingLoaded = false,
                            saving = false,
                            followingError = words(Res.string.inbox_save_unknown, followingErrorText(again)),
                        )
                    }
                }
            }
        }
    }

    private fun followingErrorText(e: Throwable): Words =
        if (e is InboxPluginTooOld) words(Res.string.inbox_plugin_too_old) else e.said(Res.string.inbox_following_failed)

    /** The gateway's own words for what went wrong, else [fallback]. */
    private fun Throwable.said(fallback: StringResource): Words = message?.let(Words::Raw) ?: words(fallback)

    companion object {
        /** The plugin the Inbox needs, for the message that asks to update it. */
        const val NEEDS_PLUGIN = InboxApi.MIN_PLUGIN_VERSION
        const val PLUGIN_NOW = PushApi.PLUGIN_VERSION

        /** How long a run opened from a notification is waited for, while its push is stored. */
        const val OPEN_KEY_WAIT_MS = 10_000L

        /** 3-second optimistic undo window before committing an Action Inbox choice/dismissal. */
        const val UNDO_DELAY_MS = 3_000L

        /** Plugin skill slash command auto-sent when opening a guided Add Source chat session. */
        const val ADD_SOURCE_SETUP_COMMAND = "/motherbase-inbox:setup"
    }
}
