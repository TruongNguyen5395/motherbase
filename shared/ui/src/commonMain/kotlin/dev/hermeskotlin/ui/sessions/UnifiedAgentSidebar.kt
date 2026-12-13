package dev.hermeskotlin.ui.sessions

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composables.icons.lucide.Archive
import com.composables.icons.lucide.Blocks
import com.composables.icons.lucide.Bot
import com.composables.icons.lucide.ChartColumn
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.Ellipsis
import com.composables.icons.lucide.ListFilter
import com.composables.icons.lucide.Pin
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.Puzzle
import com.composables.icons.lucide.SlidersHorizontal
import com.composables.icons.lucide.TriangleAlert
import com.composables.icons.lucide.Zap
import com.composables.icons.lucide.Lucide
import com.composeunstyled.Text
import com.composeunstyled.UnstyledIcon
import com.composeunstyled.theme.Theme
import dev.hermeskotlin.core.bots.Bot
import dev.hermeskotlin.core.bots.BotTrouble
import dev.hermeskotlin.core.bots.forRoster
import dev.hermeskotlin.core.calendar.CalendarAgentConfig
import dev.hermeskotlin.core.chat.Waiting
import dev.hermeskotlin.core.cron.CronJob
import dev.hermeskotlin.core.display.ProfileScreenState
import dev.hermeskotlin.core.projects.ProjectIndex
import dev.hermeskotlin.core.rooms.DesktopRoom
import dev.hermeskotlin.core.rooms.Room
import dev.hermeskotlin.core.sessions.SessionSummary
import dev.hermeskotlin.core.tasks.DispatchRoomEntry
import dev.hermeskotlin.core.tasks.DispatchSessionEntry
import dev.hermeskotlin.core.threads.ChatThread
import dev.hermeskotlin.designsystem.accent
import dev.hermeskotlin.designsystem.accentSoft
import dev.hermeskotlin.designsystem.accentText
import dev.hermeskotlin.designsystem.body
import dev.hermeskotlin.designsystem.caption
import dev.hermeskotlin.designsystem.code
import dev.hermeskotlin.designsystem.colors
import dev.hermeskotlin.designsystem.components.DropdownMenu
import dev.hermeskotlin.designsystem.components.IconButton
import dev.hermeskotlin.designsystem.components.MenuAction
import dev.hermeskotlin.designsystem.components.MenuChoice
import dev.hermeskotlin.designsystem.components.MenuSeparator
import dev.hermeskotlin.designsystem.components.MinTouchTarget
import dev.hermeskotlin.designsystem.components.Spinner
import dev.hermeskotlin.designsystem.components.VerticalScrollbar
import dev.hermeskotlin.designsystem.components.handCursor
import dev.hermeskotlin.designsystem.eyebrow
import dev.hermeskotlin.designsystem.radii
import dev.hermeskotlin.designsystem.radiusMedium
import dev.hermeskotlin.designsystem.radiusSmall
import dev.hermeskotlin.designsystem.rememberHoverIndication
import dev.hermeskotlin.designsystem.stroke
import dev.hermeskotlin.designsystem.success
import dev.hermeskotlin.designsystem.successSoft
import dev.hermeskotlin.designsystem.surface
import dev.hermeskotlin.designsystem.surface2
import dev.hermeskotlin.designsystem.text
import dev.hermeskotlin.designsystem.textMuted
import dev.hermeskotlin.designsystem.textSecondary
import dev.hermeskotlin.designsystem.textTertiary
import dev.hermeskotlin.designsystem.typography
import dev.hermeskotlin.designsystem.warning
import dev.hermeskotlin.designsystem.warningSoft
import dev.hermeskotlin.ui.bots.BotActions
import dev.hermeskotlin.ui.bots.BotAvatar
import dev.hermeskotlin.ui.bots.BotFaces
import dev.hermeskotlin.ui.bots.BotTone
import dev.hermeskotlin.ui.bots.BotsUiState
import dev.hermeskotlin.ui.bots.DeleteBotDialog
import dev.hermeskotlin.ui.bots.DesktopRoomRow
import dev.hermeskotlin.ui.bots.NeedsYou
import dev.hermeskotlin.ui.bots.RoomRow
import dev.hermeskotlin.ui.bots.SectionHeader
import dev.hermeskotlin.ui.bots.StartOverDialog
import dev.hermeskotlin.ui.bots.StatusDot
import dev.hermeskotlin.ui.bots.rememberBotMenuItems
import dev.hermeskotlin.ui.bots.resolveBotStatusLine
import dev.hermeskotlin.ui.inbox.text
import dev.hermeskotlin.ui.inbox.wordsThen
import dev.hermeskotlin.ui.isDesktop
import dev.hermeskotlin.ui.resources.*
import dev.hermeskotlin.ui.rooms.RoomAsk
import dev.hermeskotlin.ui.rooms.RoomAskDialogs
import dev.hermeskotlin.ui.rooms.RoomFaces
import dev.hermeskotlin.ui.rooms.roomMembers
import org.jetbrains.compose.resources.stringResource

/** Default number of Recent sessions shown inside an expanded agent before expanding all. */
internal const val DEFAULT_AGENT_RECENT_CAP = 4

private val EmptyProjectIndex = ProjectIndex(emptyList())

/**
 * Orders visible agents for the unified sidebar: the Dispatch Coordinator (or launch/default profile)
 * comes first, followed by remaining bots in [forRoster] order.
 */
internal fun orderAgentsForSidebar(bots: List<Bot>, coordinatorProfile: String?): List<Bot> {
    if (bots.isEmpty()) return emptyList()
    val rosterOrdered = bots.forRoster()
    val coord = coordinatorProfile?.trim()?.takeIf { it.isNotEmpty() } ?: return rosterOrdered
    val primary = rosterOrdered.firstOrNull { it.name.equals(coord, ignoreCase = true) } ?: return rosterOrdered
    return listOf(primary) + rosterOrdered.filterNot { it.name == primary.name }
}

/**
 * Resolves the primary assistant pinned above the workspace nav grid: matches [coordinatorProfile] when
 * provided, or a bot explicitly marked [Bot.isDefault]. Returns null when neither is set so single-bot or
 * non-coordinator rosters stay inside the standard agent tree.
 */
internal fun resolvePrimarySidebarBot(orderedVisible: List<Bot>, coordinatorProfile: String?): Bot? {
    val coord = coordinatorProfile?.trim()?.takeIf { it.isNotEmpty() }
    if (coord != null) {
        orderedVisible.firstOrNull { it.name.equals(coord, ignoreCase = true) }?.let { return it }
    }
    return orderedVisible.firstOrNull { it.isDefault }
}

/** An active or attention-needed item across any agent or room, surfaced in the top overview strip. */
internal sealed interface ActiveAttentionItem {
    val key: String
    val isRunningItem: Boolean get() = false
    val isCompletedItem: Boolean get() = false
    /** All session ids (including compressed lineage) represented by this item, if any. */
    val representedSessionIds: Set<String> get() = emptySet()
    /** Bot profile name when this item represents a bot-level slot (BotWorking / BotNeedsYou). */
    val representedBotName: String? get() = null
    fun asCompleted(): ActiveAttentionItem? = null
    fun matchesViewedSession(sessionId: String?): Boolean = false

    data class BotNeedsYou(val item: NeedsYou) : ActiveAttentionItem {
        override val key: String get() = "needs:${item.bot.name}"
        override val representedBotName: String get() = item.bot.name
        override val representedSessionIds: Set<String>
            get() = setOfNotNull(
                item.bot.canonicalSession?.openId,
                item.bot.canonicalSession?.id,
                item.bot.workerSession?.openId,
                item.bot.workerSession?.id,
            )
    }

    data class Dispatch(
        val entry: DispatchSessionEntry,
        val bot: Bot?,
        val waiting: Waiting?,
        val running: Boolean,
        val completed: Boolean = false,
        val lineageIds: Set<String> = emptySet(),
    ) : ActiveAttentionItem {
        override val key: String get() = "dispatch:${entry.sessionId}"
        override val isRunningItem: Boolean get() = running && waiting == null && !completed
        override val isCompletedItem: Boolean get() = completed
        override val representedSessionIds: Set<String>
            get() = if (lineageIds.isEmpty()) setOf(entry.sessionId) else lineageIds + entry.sessionId
        override fun asCompleted(): ActiveAttentionItem = copy(waiting = null, running = false, completed = true)
        override fun matchesViewedSession(sessionId: String?): Boolean =
            sessionId != null && (entry.sessionId == sessionId || sessionId in lineageIds)
    }

    data class BotWorking(
        val bot: Bot,
        val sessionId: String?,
        val completed: Boolean = false,
    ) : ActiveAttentionItem {
        override val key: String get() = "working:${bot.name}"
        override val isRunningItem: Boolean get() = !completed
        override val isCompletedItem: Boolean get() = completed
        override val representedBotName: String get() = bot.name
        override val representedSessionIds: Set<String>
            get() = setOfNotNull(
                sessionId,
                bot.canonicalSession?.openId,
                bot.canonicalSession?.id,
                bot.workerSession?.openId,
                bot.workerSession?.id,
            )
        override fun asCompleted(): ActiveAttentionItem = copy(completed = true)
        override fun matchesViewedSession(sessionId: String?): Boolean =
            sessionId != null && (
                this.sessionId == sessionId ||
                    bot.canonicalSession?.isChat(sessionId) == true ||
                    bot.workerSession?.isChat(sessionId) == true
                )
    }

    data class BranchSession(
        val agentName: String,
        val bot: Bot?,
        val session: SessionSummary,
        val waiting: Waiting?,
        val running: Boolean,
        val completed: Boolean = false,
    ) : ActiveAttentionItem {
        override val key: String get() = "branch:$agentName:${session.id}"
        override val isRunningItem: Boolean get() = running && waiting == null && !completed
        override val isCompletedItem: Boolean get() = completed
        override val representedSessionIds: Set<String>
            get() = buildSet {
                add(session.id)
                session.lineageIds?.let(::addAll)
            }
        override fun asCompleted(): ActiveAttentionItem = copy(waiting = null, running = false, completed = true)
        override fun matchesViewedSession(sessionId: String?): Boolean = sessionId != null && session.isChat(sessionId)
    }

    data class DesktopRoomNeedsYou(val room: DesktopRoom) : ActiveAttentionItem {
        override val key: String get() = "desktop-room:${room.key}"
    }

    data class RoomAttention(
        val room: Room,
        val dispatchEntry: DispatchRoomEntry?,
    ) : ActiveAttentionItem {
        override val key: String get() = "room:${room.roomId}"
    }
}

/**
 * Retains finished running items in the Active & Needs You strip until the user opens the finished
 * session (`seen`) and subsequently navigates away to another session or workspace page.
 */
internal class ActiveAttentionRetainer(private val maxRetained: Int = 20) {
    private data class RetainedEntry(
        val item: ActiveAttentionItem,
        val seen: Boolean,
    )

    private val trackedRunning = LinkedHashMap<String, ActiveAttentionItem>()
    private val retained = LinkedHashMap<String, RetainedEntry>()

    fun clear() {
        trackedRunning.clear()
        retained.clear()
    }

    fun reconcile(
        liveItems: List<ActiveAttentionItem>,
        viewedSessionId: String?,
        liveRunning: Map<String, Boolean> = emptyMap(),
        liveWaiting: Map<String, Waiting> = emptyMap(),
        connected: Boolean = true,
    ): List<ActiveAttentionItem> {
        val activeKeys = HashSet<String>(liveItems.size)
        val activeSessionIds = HashSet<String>()
        val activeBotNames = HashSet<String>()
        for (item in liveItems) {
            activeKeys += item.key
            activeSessionIds += item.representedSessionIds
            item.representedBotName?.let { activeBotNames += it }
        }

        // Drop any retained "Done" entry whose session or bot is live/running/waiting again
        // (including under a different key/type/compressed lineage id).
        retained.entries.removeAll { (key, entry) ->
            key in activeKeys ||
                entry.item.representedSessionIds.any { it in activeSessionIds || liveRunning[it] == true || liveWaiting[it] != null } ||
                (entry.item.representedBotName != null && entry.item.representedBotName in activeBotNames)
        }

        for (item in liveItems) {
            if (item.isRunningItem) {
                trackedRunning[item.key] = item
            } else {
                trackedRunning.remove(item.key)
            }
        }

        val keptRunning = ArrayList<ActiveAttentionItem>()
        val vanishedKeys = trackedRunning.keys.filter { it !in activeKeys }
        for (key in vanishedKeys) {
            val prev = trackedRunning[key] ?: continue
            val ids = prev.representedSessionIds
            val botName = prev.representedBotName

            // Superseded by another live item for the same session/lineage or bot (e.g. BotWorking -> BotNeedsYou,
            // BranchSession <-> Dispatch, or compressed session lineage id change): never emit a phantom "Done" row.
            val supersededByLive =
                ids.any { it in activeSessionIds } ||
                    (botName != null && botName in activeBotNames)
            if (supersededByLive) {
                trackedRunning.remove(key)
                continue
            }

            // Still running/waiting in live attention state (e.g. temporarily missing from cached agentBranches
            // during reload or pagination refresh): keep showing as running rather than marking "Done".
            val stillLive = ids.any { liveRunning[it] == true || liveWaiting[it] != null }
            if (stillLive) {
                keptRunning += prev
                continue
            }

            // Gateway socket disconnected/reconnecting: keep tracking without falsely declaring the turn finished.
            if (!connected) {
                continue
            }

            trackedRunning.remove(key)
            val done = prev.asCompleted() ?: continue
            retained[key] = RetainedEntry(
                item = done,
                seen = done.matchesViewedSession(viewedSessionId),
            )
        }

        val toRemove = ArrayList<String>()
        for ((key, entry) in retained) {
            if (entry.item.matchesViewedSession(viewedSessionId)) {
                if (!entry.seen) retained[key] = entry.copy(seen = true)
            } else if (entry.seen) {
                toRemove += key
            }
        }
        for (key in toRemove) retained.remove(key)

        while (retained.size > maxRetained) {
            val oldest = retained.keys.firstOrNull() ?: break
            retained.remove(oldest)
        }

        if (keptRunning.isEmpty() && retained.isEmpty()) return liveItems
        return liveItems + keptRunning + retained.values.map { it.item }
    }
}

/**
 * Builds the deduplicated cross-agent overview list ordered by urgency:
 * waiting items (approvals/questions/troubles/failing routines) -> running items -> unread dispatch rooms.
 */
internal fun buildActiveAttentionItems(
    bots: List<Bot>,
    needsYou: List<NeedsYou>,
    dispatchSessions: Map<String, DispatchSessionEntry>,
    dispatchRooms: Map<String, DispatchRoomEntry>,
    rooms: List<Room>,
    desktopRooms: List<DesktopRoom>,
    unreadRooms: Set<String>,
    liveWaiting: Map<String, Waiting>,
    liveRunning: Map<String, Boolean>,
    agentBranches: Map<String, AgentBranchState>,
    nowSeconds: Double,
    launchProfile: String?,
): List<ActiveAttentionItem> {
    val botByName = bots.associateBy { it.name }
    val seenSessions = HashSet<String>()
    val seenBots = HashSet<String>()
    val waitingItems = ArrayList<ActiveAttentionItem>()
    val runningItems = ArrayList<ActiveAttentionItem>()
    val unreadRoomItems = ArrayList<ActiveAttentionItem>()

    val lineageBySession = HashMap<String, Set<String>>()
    for ((_, branch) in agentBranches) {
        for (session in branch.sessions) {
            val ids = session.lineageIds
            if (!ids.isNullOrEmpty()) {
                val all = HashSet<String>(ids.size + 1).apply { add(session.id); addAll(ids) }
                for (id in all) lineageBySession[id] = all
            }
        }
    }
    fun isSessionRunning(id: String): Boolean =
        liveRunning[id] == true || lineageBySession[id]?.any { liveRunning[it] == true } == true
    fun sessionWaiting(id: String): Waiting? =
        liveWaiting[id] ?: lineageBySession[id]?.firstNotNullOfOrNull { liveWaiting[it] }

    // 1. Waiting Dispatch tasks across all profiles
    for (entry in dispatchSessions.values) {
        val w = sessionWaiting(entry.sessionId) ?: continue
        val ownerName = entry.profile ?: launchProfile ?: Bot.DEFAULT
        val lineage = lineageBySession[entry.sessionId].orEmpty()
        waitingItems += ActiveAttentionItem.Dispatch(
            entry = entry,
            bot = botByName[ownerName],
            waiting = w,
            running = isSessionRunning(entry.sessionId),
            lineageIds = lineage,
        )
        seenSessions += entry.sessionId
        seenSessions.addAll(lineage)
    }

    // 2. Bot-level NeedsYou (canonical session waiting, troubles, failing routines)
    for (item in needsYou) {
        val canonicalIds = listOfNotNull(item.bot.canonicalSession?.openId, item.bot.canonicalSession?.id)
        if (canonicalIds.any { it in seenSessions }) continue
        waitingItems += ActiveAttentionItem.BotNeedsYou(item)
        seenSessions.addAll(canonicalIds)
        seenBots += item.bot.name
    }

    // 3. Desktop rooms asking for the user
    for (room in desktopRooms) {
        if (room.needsYou) waitingItems += ActiveAttentionItem.DesktopRoomNeedsYou(room)
    }

    // 4. Running Dispatch tasks across all profiles
    for (entry in dispatchSessions.values) {
        val lineage = lineageBySession[entry.sessionId].orEmpty()
        if (entry.sessionId in seenSessions || lineage.any { it in seenSessions }) continue
        if (!isSessionRunning(entry.sessionId)) continue
        val ownerName = entry.profile ?: launchProfile ?: Bot.DEFAULT
        runningItems += ActiveAttentionItem.Dispatch(
            entry = entry,
            bot = botByName[ownerName],
            waiting = null,
            running = true,
            lineageIds = lineage,
        )
        seenSessions += entry.sessionId
        seenSessions.addAll(lineage)
    }

    // 5. Working bots (worker session heartbeat/live turn or canonical chat running)
    for (bot in bots) {
        if (bot.name in seenBots) continue
        val canonicalIds = listOfNotNull(bot.canonicalSession?.openId, bot.canonicalSession?.id)
        val workerIds = listOfNotNull(bot.workerSession?.openId, bot.workerSession?.id)
        val canonicalRunning = canonicalIds.any { it !in seenSessions && isSessionRunning(it) }
        val workerLiveRunning = workerIds.any { it !in seenSessions && isSessionRunning(it) }
        val workerRunning = workerLiveRunning || (bot.isWorking(nowSeconds) && (workerIds.isEmpty() || workerIds.none { it in seenSessions }))
        if (!canonicalRunning && !workerRunning) continue
        val sid = canonicalIds.firstOrNull { isSessionRunning(it) }
            ?: workerIds.firstOrNull { isSessionRunning(it) }
            ?: workerIds.firstOrNull()
            ?: canonicalIds.firstOrNull()
        runningItems += ActiveAttentionItem.BotWorking(bot, sessionId = sid)
        seenSessions.addAll(canonicalIds)
        seenSessions.addAll(workerIds)
        sid?.let { seenSessions += it }
        seenBots += bot.name
    }

    // 6. Any other running or waiting session in cached agent branches
    for ((agentName, branch) in agentBranches) {
        for (session in branch.sessions) {
            if (session.id in seenSessions || session.lineageIds?.any { it in seenSessions } == true) continue
            val w = liveWaiting[session.id] ?: session.lineageIds?.firstNotNullOfOrNull { liveWaiting[it] }
            val r = liveRunning[session.id] == true || session.lineageIds?.any { liveRunning[it] == true } == true
            if (w == null && !r) continue
            val item = ActiveAttentionItem.BranchSession(agentName, botByName[agentName], session, w, r)
            if (w != null) waitingItems += item else runningItems += item
            seenSessions += session.id
            session.lineageIds?.let { seenSessions.addAll(it) }
        }
    }

    // 7. Unread hosted rooms linked to active Dispatch tasks
    for (room in rooms) {
        if (room.roomId in unreadRooms && room.roomId in dispatchRooms) {
            unreadRoomItems += ActiveAttentionItem.RoomAttention(room, dispatchRooms[room.roomId])
        }
    }

    return waitingItems + runningItems + unreadRoomItems
}

/** Sliced sections rendered inside one expanded agent. */
internal data class AgentSessionsSlice(
    val sections: ThreadSections,
    val shownThreads: List<ThreadRow>,
    val pinned: List<SessionSummary>,
    val shownRecent: List<SessionSummary>,
    val totalRecentCount: Int,
    val recentCapped: Boolean,
)

/**
 * Slices an expanded agent's sessions around its permanent anchors (Threads & Pinned) and capped
 * recent chats, while keeping Dispatch and Calendar background sessions separated in Workspace pages.
 */
internal fun sliceAgentSessions(
    bot: Bot,
    threads: List<ChatThread>,
    allRows: List<SessionSummary>,
    dispatchSessions: Map<String, DispatchSessionEntry>,
    calendarAgent: CalendarAgentConfig?,
    statuses: Map<String, RowStatus>,
    drafts: Set<String>,
    selectedId: String?,
    attentionFilter: AttentionFilter,
    recentExpanded: Boolean,
    openChatId: String? = selectedId,
    selectedRunning: Boolean = false,
): AgentSessionsSlice {
    val canonicalIds = setOfNotNull(bot.canonicalSession?.id, bot.canonicalSession?.openId)
    val rawSections = threadSections(
        threads = threads,
        listed = allRows,
        rows = allRows,
        project = null,
        index = EmptyProjectIndex,
        dispatchSessions = dispatchSessions,
        calendarAgent = calendarAgent,
    )
    val filteredOthers = rawSections.others.filterNot { it.id in canonicalIds }
    val sections = rawSections.copy(others = filteredOthers)

    val shownThreads = sections.threads.filter { attentionFilter.keeps(statuses[it.session.id]) }
    val visibleOthers = filteredOthers.filter { attentionFilter.keeps(statuses[it.id]) }
    val (pinnedAll, restAll) = visibleOthers.partition { it.pinned }

    val canCap = !recentExpanded && attentionFilter == AttentionFilter.All && restAll.size > DEFAULT_AGENT_RECENT_CAP
    val shownRecent = if (!canCap) {
        restAll
    } else {
        // Keep the open/selected chat (including compressed lineage) and live running/waiting/unread chats,
        // without letting stale drafts steal recent slots from active working sessions.
        val mustKeep = restAll.filter { s ->
            val st = statuses[s.id]
            val isSelected = selectedId != null && s.isChat(selectedId)
            val isOpen = openChatId != null && s.isChat(openChatId)
            isSelected ||
                isOpen ||
                (isSelected && selectedRunning) ||
                st?.running == true ||
                st?.waiting != null ||
                st?.unread == true
        }
        val keptIds = mustKeep.mapTo(HashSet()) { it.id }
        val top = restAll.filter { it.id !in keptIds }.take((DEFAULT_AGENT_RECENT_CAP - mustKeep.size).coerceAtLeast(0))
        val visibleIds = keptIds + top.map { it.id }
        restAll.filter { it.id in visibleIds }
    }

    return AgentSessionsSlice(
        sections = sections,
        shownThreads = shownThreads,
        pinned = pinnedAll,
        shownRecent = shownRecent,
        totalRecentCount = restAll.size,
        recentCapped = canCap && shownRecent.size < restAll.size,
    )
}

/** Callbacks for per-agent pages accessed from the agent's `⋯` menu. */
internal class AgentPageCallbacks(
    val onOpenArchived: (Bot) -> Unit,
    val onOpenConfig: (Bot) -> Unit,
    val onOpenCapabilities: (Bot) -> Unit,
    val onOpenPlugins: (Bot) -> Unit,
    val onOpenInsights: (Bot) -> Unit,
)

/**
 * Unified Agent-centric left sidebar:
 * 1. Gateway-level workspace buttons ([top])
 * 2. Optional cross-agent Active & Needs You strip
 * 3. Expandable Agents list (compact single-line anchors + hairline + capped Recent, Filter inside `⋯`)
 * 4. Multi-bot Rooms & Desktop rooms below
 */
@Composable
internal fun UnifiedAgentSidebar(
    botsState: BotsUiState,
    avatars: Map<String, ByteArray>,
    coordinatorProfile: String?,
    launchProfile: String?,
    expandedAgents: Set<String>,
    multiExpand: Boolean = false,
    boundAgentName: String,
    boundUiState: SessionsUiState,
    boundThreads: List<ChatThread>,
    boundStatuses: Map<String, RowStatus>,
    agentBranches: Map<String, AgentBranchState>,
    liveWaiting: Map<String, Waiting>,
    liveRunning: Map<String, Boolean>,
    drafts: Set<String>,
    dispatchSessions: Map<String, DispatchSessionEntry>,
    dispatchRooms: Map<String, DispatchRoomEntry>,
    calendarAgent: CalendarAgentConfig?,
    attentionFilter: AttentionFilter,
    selectedId: String?,
    selectedRunning: Boolean,
    nowSeconds: Double,
    showActiveOverview: Boolean,
    reorderingThreads: Boolean,
    openChatId: String? = selectedId,
    liveConnected: Boolean = true,
    retainer: ActiveAttentionRetainer? = null,
    troubles: Map<String, BotTrouble>,
    failingRoutines: Map<String, CronJob>,
    needsYou: List<NeedsYou>,
    rooms: List<Room>,
    roomsAvailable: Boolean,
    unreadRooms: Set<String>,
    roomsNotice: dev.hermeskotlin.ui.inbox.Words?,
    screenStates: Map<String, ProfileScreenState>,
    showScreenAction: Boolean,
    botActions: BotActions,
    pageCallbacks: AgentPageCallbacks,
    onToggleAgent: (Bot) -> Unit,
    onNewChatInAgent: (Bot) -> Unit,
    onOpenSession: (Bot, SessionSummary) -> Unit,
    onSessionActions: (Bot, SessionSummary) -> Unit,
    sessionMenu: ((Bot, SessionSummary) -> List<RowMenuItem>)?,
    swipeRight: (SessionSummary) -> SwipeAction?,
    swipeLeft: (SessionSummary) -> SwipeAction?,
    onOpenThread: (Bot, ThreadRow) -> Unit,
    onThreadActions: (Bot, ThreadRow) -> Unit,
    onReorderedThreads: (List<String>) -> Unit,
    onSelectAttentionFilter: (AttentionFilter) -> Unit,
    onLoadMore: () -> Unit,
    onRefreshBound: () -> Unit,
    onOpenActiveDispatch: (DispatchSessionEntry) -> Unit,
    onOpenActiveBranchSession: (String, SessionSummary) -> Unit,
    onOpenRoom: (Room) -> Unit,
    onOpenDesktopRoom: (DesktopRoom) -> Unit,
    onNewRoom: () -> Unit,
    onRenameRoom: (Room, String) -> Unit,
    onDeleteRoom: (Room) -> Unit,
    onDismissRoomsNotice: () -> Unit,
    onRetryBots: () -> Unit,
    onDismissBotsNotice: () -> Unit,
    onOpenPrimaryDirect: (Bot) -> Unit = botActions::open,
    top: @Composable () -> Unit,
) {
    val orderedVisible = remember(botsState.bots, coordinatorProfile) {
        orderAgentsForSidebar(botsState.bots, coordinatorProfile)
    }
    val primaryBot = remember(orderedVisible, coordinatorProfile) {
        resolvePrimarySidebarBot(orderedVisible, coordinatorProfile)
    }
    val specialistVisible = remember(orderedVisible, primaryBot) {
        if (primaryBot == null) orderedVisible else orderedVisible.filterNot { it.name == primaryBot.name }
    }
    val orderedHidden = remember(botsState.hidden, coordinatorProfile) {
        orderAgentsForSidebar(botsState.hidden, coordinatorProfile)
    }
    val sameName = remember(botsState.all) {
        botsState.all.groupBy { it.label.lowercase() }.filterValues { it.size > 1 }.keys
    }
    val roomFaces = remember(botsState.all, avatars) { BotFaces(botsState.all, avatars) }
    val desktopRooms = botsState.desktopRooms

    val effectiveLiveRunning = remember(liveRunning, openChatId, selectedRunning) {
        if (selectedRunning && openChatId != null) liveRunning + (openChatId to true) else liveRunning
    }
    val rawActiveItems = remember(
        showActiveOverview,
        botsState.all,
        needsYou,
        dispatchSessions,
        dispatchRooms,
        rooms,
        desktopRooms,
        unreadRooms,
        liveWaiting,
        effectiveLiveRunning,
        agentBranches,
        nowSeconds,
        launchProfile,
    ) {
        if (!showActiveOverview) emptyList()
        else buildActiveAttentionItems(
            bots = botsState.all,
            needsYou = needsYou,
            dispatchSessions = dispatchSessions,
            dispatchRooms = dispatchRooms,
            rooms = rooms,
            desktopRooms = desktopRooms,
            unreadRooms = unreadRooms,
            liveWaiting = liveWaiting,
            liveRunning = effectiveLiveRunning,
            agentBranches = agentBranches,
            nowSeconds = nowSeconds,
            launchProfile = launchProfile,
        )
    }
    val fallbackRetainer = remember { ActiveAttentionRetainer() }
    val effectiveRetainer = retainer ?: fallbackRetainer
    val activeItems = remember(
        showActiveOverview,
        rawActiveItems,
        selectedId,
        effectiveLiveRunning,
        liveWaiting,
        liveConnected,
        effectiveRetainer,
    ) {
        if (!showActiveOverview) emptyList()
        else effectiveRetainer.reconcile(
            liveItems = rawActiveItems,
            viewedSessionId = selectedId,
            liveRunning = effectiveLiveRunning,
            liveWaiting = liveWaiting,
            connected = liveConnected,
        )
    }
    val listPlacementSpec = remember {
        spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
            visibilityThreshold = IntOffset.VisibilityThreshold,
        )
    }

    var hiddenOpen by remember { mutableStateOf(false) }
    var recentExpandedAgents by remember { mutableStateOf<Set<String>>(emptySet()) }
    var agentFilters by remember { mutableStateOf<Map<String, AttentionFilter>>(emptyMap()) }
    var prevBoundAgent by remember { mutableStateOf(boundAgentName) }
    androidx.compose.runtime.LaunchedEffect(boundAgentName) {
        if (prevBoundAgent != boundAgentName) {
            prevBoundAgent = boundAgentName
            onSelectAttentionFilter(agentFilters[boundAgentName] ?: AttentionFilter.All)
        }
    }
    var startOverTarget by remember { mutableStateOf<Bot?>(null) }
    var deleteTarget by remember { mutableStateOf<Bot?>(null) }
    var roomAsk by remember { mutableStateOf<RoomAsk?>(null) }
    RoomAskDialogs(roomAsk, onDismiss = { roomAsk = null }, onRename = onRenameRoom, onDelete = onDeleteRoom)

    val listState = rememberLazyListState()
    val requesters = remember { HashMap<String, FocusRequester>() }

    val heldUpByBot = remember(needsYou) {
        needsYou.filterIsInstance<NeedsYou.Answer>().associate { it.bot.name to it.waiting }
    }

    fun LazyListScope.agentBlock(bot: Bot, hidden: Boolean, pinnedPrimary: Boolean = false) {
        val isExpanded = bot.name in expandedAgents
        val isCoordinator = coordinatorProfile != null && bot.name.equals(coordinatorProfile, ignoreCase = true)
        val isBound = bot.name == boundAgentName

        val branchLoading: Boolean
        val branchError: String?
        val slice: AgentSessionsSlice
        val rowStatuses: Map<String, RowStatus>
        val rowDrafts: Set<String>
        val activeAttentionFilter: AttentionFilter

        if (isBound) {
            branchLoading = boundUiState.loading
            branchError = boundUiState.error
            rowStatuses = boundStatuses
            rowDrafts = drafts
            activeAttentionFilter = agentFilters[bot.name] ?: attentionFilter
            slice = sliceAgentSessions(
                bot = bot,
                threads = boundThreads,
                allRows = boundUiState.sessions,
                dispatchSessions = dispatchSessions,
                calendarAgent = calendarAgent,
                statuses = boundStatuses,
                drafts = drafts,
                selectedId = selectedId,
                attentionFilter = activeAttentionFilter,
                recentExpanded = bot.name in recentExpandedAgents,
                openChatId = openChatId,
                selectedRunning = selectedRunning,
            )
        } else {
            val branch = agentBranches[bot.name] ?: AgentBranchState()
            branchLoading = branch.loading
            branchError = branch.error
            rowStatuses = branch.sessions.mapNotNull { s ->
                val sessionWaiting = liveWaiting[s.id] ?: s.lineageIds?.firstNotNullOfOrNull { liveWaiting[it] }
                val sessionRunning = (openChatId != null && s.isChat(openChatId) && selectedRunning) ||
                    effectiveLiveRunning[s.id] == true ||
                    s.lineageIds?.any { effectiveLiveRunning[it] == true } == true
                RowStatus(sessionWaiting, s.unread, sessionRunning)
                    .takeIf { it.needsAttention || it.running }?.let { s.id to it }
            }.toMap()
            rowDrafts = emptySet()
            activeAttentionFilter = agentFilters[bot.name] ?: AttentionFilter.All
            slice = sliceAgentSessions(
                bot = bot,
                threads = branch.threads,
                allRows = branch.sessions,
                dispatchSessions = dispatchSessions,
                calendarAgent = calendarAgent,
                statuses = rowStatuses,
                drafts = emptySet(),
                selectedId = selectedId,
                attentionFilter = activeAttentionFilter,
                recentExpanded = bot.name in recentExpandedAgents,
                openChatId = openChatId,
                selectedRunning = selectedRunning,
            )
        }

        val chat = bot.canonicalSession
        val canonicalSelected = selectedId != null && chat != null && chat.isChat(selectedId)
        val canonicalOpen = openChatId != null && chat != null && chat.isChat(openChatId)
        val canonicalIds = listOfNotNull(chat?.openId, chat?.id)
        val workerIds = listOfNotNull(bot.workerSession?.openId, bot.workerSession?.id)
        val botUnread = bot.name in botsState.unread
        val directWaiting = heldUpByBot[bot.name] ?: canonicalIds.firstNotNullOfOrNull { liveWaiting[it] }
        val directRunning = (canonicalOpen && selectedRunning) ||
            bot.isWorking(nowSeconds) ||
            canonicalIds.any { effectiveLiveRunning[it] == true } ||
            workerIds.any { effectiveLiveRunning[it] == true }
        val directAttention = botUnread || directWaiting != null
        val botLiveRunning = directRunning ||
            dispatchSessions.values.any { (it.profile ?: launchProfile ?: Bot.DEFAULT) == bot.name && effectiveLiveRunning[it.sessionId] == true }

        val branchWaitCount = dispatchSessions.values.count {
            (it.profile ?: launchProfile ?: Bot.DEFAULT) == bot.name && liveWaiting[it.sessionId] != null
        }
        val agentChatIds = slice.sections.threads.map { it.session.id } + slice.sections.others.map { it.id }
        val runningCount = (if (directRunning) 1 else 0) + agentChatIds.count { rowStatuses[it]?.running == true }
        val attentionCount = (if (directAttention) 1 else 0) + agentChatIds.count { rowStatuses[it]?.needsAttention == true }

        val applyFilter: (AttentionFilter) -> Unit = { picked ->
            agentFilters = if (picked == AttentionFilter.All) agentFilters - bot.name else agentFilters + (bot.name to picked)
            if (isBound || !multiExpand) onSelectAttentionFilter(picked)
            if (picked != AttentionFilter.All && !isExpanded) onToggleAgent(bot)
        }

        val hasSelectedChild = canonicalSelected || (selectedId != null && slice.sections.let { sec ->
            sec.threads.any { it.session.isChat(selectedId) || it.thread.sessionId == selectedId } ||
                sec.dispatch.any { it.session.isChat(selectedId) } ||
                sec.calendar?.isChat(selectedId) == true ||
                sec.others.any { it.isChat(selectedId) }
        })

        item(key = "agent:${bot.name}") {
            Box(Modifier.animateItem(fadeInSpec = null, placementSpec = listPlacementSpec, fadeOutSpec = null)) {
                if (pinnedPrimary) {
                    PrimaryAgentAnchorRow(
                        bot = bot,
                        picture = avatars[bot.name]?.takeIf { dev.hermeskotlin.core.bots.showsPicture(bot, it) },
                        expanded = isExpanded,
                        coordinator = isCoordinator,
                        selected = canonicalSelected || (!isExpanded && hasSelectedChild),
                        unread = botUnread,
                        thinking = canonicalOpen && selectedRunning,
                        working = botLiveRunning,
                        opening = botsState.opening == bot.name,
                        showHandle = bot.label.lowercase() in sameName,
                        trouble = troubles[bot.name],
                        failingRoutine = failingRoutines[bot.name],
                        waiting = directWaiting,
                        extraWaitCount = branchWaitCount,
                        screenState = screenStates[bot.name],
                        showScreenAction = showScreenAction,
                        attentionFilter = activeAttentionFilter,
                        runningCount = runningCount,
                        attentionCount = attentionCount,
                        botActions = botActions,
                        pageCallbacks = pageCallbacks,
                        onSelectFilter = applyFilter,
                        onOpenDirect = { onOpenPrimaryDirect(bot) },
                        onToggle = { onToggleAgent(bot) },
                        onNewChat = { onNewChatInAgent(bot) },
                        onStartOver = { startOverTarget = bot },
                        onDelete = { deleteTarget = bot },
                    )
                } else {
                    AgentHeaderRow(
                        bot = bot,
                        picture = avatars[bot.name]?.takeIf { dev.hermeskotlin.core.bots.showsPicture(bot, it) },
                        expanded = isExpanded,
                        coordinator = isCoordinator,
                        selected = !isExpanded && hasSelectedChild,
                        unread = botUnread,
                        thinking = canonicalOpen && selectedRunning,
                        working = botLiveRunning,
                        opening = botsState.opening == bot.name,
                        hidden = hidden,
                        showHandle = bot.label.lowercase() in sameName,
                        trouble = troubles[bot.name],
                        failingRoutine = failingRoutines[bot.name],
                        waiting = directWaiting,
                        extraWaitCount = branchWaitCount,
                        screenState = screenStates[bot.name],
                        showScreenAction = showScreenAction,
                        attentionFilter = activeAttentionFilter,
                        runningCount = runningCount,
                        attentionCount = attentionCount,
                        botActions = botActions,
                        pageCallbacks = pageCallbacks,
                        onSelectFilter = applyFilter,
                        onToggle = { onToggleAgent(bot) },
                        onNewChat = { onNewChatInAgent(bot) },
                        onStartOver = { startOverTarget = bot },
                        onDelete = { deleteTarget = bot },
                    )
                }
            }
        }

        if (!isExpanded) return@agentBlock

        if (activeAttentionFilter != AttentionFilter.All) {
            item(key = "agent:${bot.name}:active-filter") {
                AgentIndentBox(Modifier.animateItem(fadeInSpec = null, placementSpec = listPlacementSpec, fadeOutSpec = null)) {
                    ActiveFilterBanner(
                        filter = activeAttentionFilter,
                        onClear = { applyFilter(AttentionFilter.All) },
                    )
                }
            }
        }

        val showDirectChat = !pinnedPrimary && when (activeAttentionFilter) {
            AttentionFilter.All -> true
            AttentionFilter.Running -> directRunning
            AttentionFilter.NeedsAttention -> directAttention
        }
        if (showDirectChat) {
            item(key = "agent:${bot.name}:direct", contentType = SessionRowType) {
                AgentIndentBox(Modifier.animateItem(fadeInSpec = null, placementSpec = listPlacementSpec, fadeOutSpec = null)) {
                    DirectBotChatRow(
                        bot = bot,
                        selected = canonicalSelected,
                        unread = botUnread,
                        thinking = canonicalOpen && selectedRunning,
                        working = bot.isWorking(nowSeconds) ||
                            canonicalIds.any { effectiveLiveRunning[it] == true } ||
                            workerIds.any { effectiveLiveRunning[it] == true },
                        opening = botsState.opening == bot.name,
                        waiting = directWaiting,
                        onClick = { botActions.open(bot) },
                    )
                }
            }
        }

        if (isBound) {
            boundUiState.savedCopyAt?.let { savedAt ->
                item(key = "agent:${bot.name}:saved-copy") {
                    AgentIndentBox {
                        ListNotice(
                            stringResource(Res.string.sessions_saved_copy_unreachable, savedCopyText(savedAt)),
                            action = stringResource(Res.string.sessions_try_again),
                            onAction = onRefreshBound,
                        )
                    }
                }
            }
        }

        when {
            branchLoading && slice.totalRecentCount == 0 && slice.shownThreads.isEmpty() && slice.pinned.isEmpty() -> {
                item(key = "agent:${bot.name}:loading") { AgentIndentBox { ListSpinner() } }
            }
            branchError != null && slice.totalRecentCount == 0 -> {
                item(key = "agent:${bot.name}:error") {
                    AgentIndentBox {
                        ListNotice(
                            stringResource(Res.string.sessions_load_failed_detail, branchError),
                            action = if (isBound) stringResource(Res.string.sessions_try_again) else null,
                            onAction = onRefreshBound,
                        )
                    }
                }
            }
        }

        // Anchored Threads (single-line, `#` indicator on the left)
        if (slice.shownThreads.isNotEmpty()) {
            if (isBound && reorderingThreads) {
                item(key = "agent:${bot.name}:threads-reorder") {
                    AgentIndentBox {
                        ThreadReorder(slice.shownThreads, { null }, onDone = onReorderedThreads)
                    }
                }
            } else {
                items(
                    slice.shownThreads,
                    key = { "agent:${bot.name}:thread:${it.thread.id}" },
                    contentType = { SessionRowType },
                ) { row ->
                    AgentIndentBox(Modifier.animateItem(fadeInSpec = null, placementSpec = listPlacementSpec, fadeOutSpec = null)) {
                        SessionRow(
                            row.session.copy(title = row.thread.name),
                            selected = selectedId != null && (row.session.isChat(selectedId) || row.thread.sessionId == selectedId),
                            showSnippet = false,
                            status = rowStatuses[row.session.id],
                            draft = row.session.id in rowDrafts,
                            thread = true,
                            compact = true,
                            onClick = { onOpenThread(bot, row) },
                            onActions = { onThreadActions(bot, row) },
                            modifier = if (isDesktop) Modifier.onSecondaryPress { onThreadActions(bot, row) } else Modifier,
                        )
                    }
                }
            }
        }

        // Anchored Pinned chats (single-line, Pin indicator on the left)
        if (slice.pinned.isNotEmpty()) {
            items(
                slice.pinned,
                key = { "agent:${bot.name}:pinned:${it.id}" },
                contentType = { SessionRowType },
            ) { s ->
                AgentIndentBox(Modifier.animateItem(fadeInSpec = null, placementSpec = listPlacementSpec, fadeOutSpec = null)) {
                    SessionListSwipeRow(
                        displaySession = s,
                        actionSession = s,
                        showProjectLabel = false,
                        selectedId = selectedId,
                        showSnippets = false,
                        sectioned = true,
                        projectIndex = EmptyProjectIndex,
                        shownProject = null,
                        statuses = rowStatuses,
                        drafts = rowDrafts,
                        requesters = requesters,
                        swipeRight = swipeRight,
                        swipeLeft = swipeLeft,
                        compact = true,
                        onOpen = { onOpenSession(bot, it) },
                        onActions = { onSessionActions(bot, it) },
                        menu = sessionMenu?.let { mk -> { item -> mk(bot, item) } },
                    )
                }
            }
        }

        val hasAnchors = showDirectChat || slice.shownThreads.isNotEmpty() || slice.pinned.isNotEmpty()
        if (hasAnchors && slice.shownRecent.isNotEmpty()) {
            item(key = "agent:${bot.name}:divider") {
                AgentIndentBox(Modifier.animateItem(fadeInSpec = null, placementSpec = listPlacementSpec, fadeOutSpec = null)) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                            .height(1.dp)
                            .background(Theme[colors][stroke]),
                    )
                }
            }
        }

        // Recent chats inside this agent (single-line, capped unless expanded)
        if (slice.shownRecent.isNotEmpty()) {
            items(
                slice.shownRecent,
                key = { "agent:${bot.name}:recent:${it.id}" },
                contentType = { SessionRowType },
            ) { s ->
                AgentIndentBox(Modifier.animateItem(fadeInSpec = null, placementSpec = listPlacementSpec, fadeOutSpec = null)) {
                    SessionListSwipeRow(
                        displaySession = s,
                        actionSession = s,
                        showProjectLabel = false,
                        selectedId = selectedId,
                        showSnippets = false,
                        sectioned = true,
                        projectIndex = EmptyProjectIndex,
                        shownProject = null,
                        statuses = rowStatuses,
                        drafts = rowDrafts,
                        requesters = requesters,
                        swipeRight = swipeRight,
                        swipeLeft = swipeLeft,
                        compact = true,
                        onOpen = { onOpenSession(bot, it) },
                        onActions = { onSessionActions(bot, it) },
                        menu = sessionMenu?.let { mk -> { item -> mk(bot, item) } },
                    )
                }
            }
            if (slice.recentCapped || (bot.name in recentExpandedAgents && slice.totalRecentCount > DEFAULT_AGENT_RECENT_CAP)) {
                item(key = "agent:${bot.name}:recent-toggle") {
                    AgentIndentBox {
                        val isAll = bot.name in recentExpandedAgents
                        RecentCapToggle(
                            label = if (isAll) stringResource(Res.string.sessions_show_fewer) else stringResource(Res.string.sessions_show_all_count, slice.totalRecentCount),
                            onClick = {
                                recentExpandedAgents = if (isAll) recentExpandedAgents - bot.name else recentExpandedAgents + bot.name
                            },
                        )
                    }
                }
            }
            if (isBound && bot.name in recentExpandedAgents && boundUiState.canLoadMore && activeAttentionFilter == AttentionFilter.All) {
                item(key = "agent:${bot.name}:load-more") {
                    AgentIndentBox {
                        if (boundUiState.loadingMore) {
                            ListSpinner()
                        } else {
                            RecentCapToggle(label = stringResource(Res.string.sessions_show_all_count, boundUiState.sessions.size + 1), onClick = onLoadMore)
                        }
                    }
                }
            }
        } else if (activeAttentionFilter != AttentionFilter.All && !showDirectChat && slice.shownThreads.isEmpty() && slice.pinned.isEmpty() && !branchLoading) {
            item(key = "agent:${bot.name}:filter-empty") {
                AgentIndentBox {
                    Text(
                        stringResource(Res.string.sessions_filtered_empty),
                        style = Theme[typography][caption],
                        color = Theme[colors][textTertiary],
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().testTag("unified_agent_sidebar_list"),
            contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 96.dp),
        ) {
            if (primaryBot != null) {
                agentBlock(primaryBot, hidden = false, pinnedPrimary = true)
                item(key = "primary-hub-divider") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 5.dp)
                            .height(1.dp)
                            .background(Theme[colors][stroke]),
                    )
                }
            }

            item(key = "top") { top() }

            item(key = "active-overview-label", contentType = SectionLabelType) {
                AnimatedVisibility(
                    visible = activeItems.isNotEmpty(),
                    enter = expandVertically(expandFrom = Alignment.Top, animationSpec = tween(240)) + fadeIn(tween(200)),
                    exit = shrinkVertically(shrinkTowards = Alignment.Top, animationSpec = tween(220)) + fadeOut(tween(160)),
                ) {
                    SectionHeader(stringResource(Res.string.sessions_active_overview), top = 4.dp)
                }
            }
            items(activeItems, key = { "active:${it.key}" }) { item ->
                ActiveAttentionRow(
                    item = item,
                    avatars = avatars,
                    roomFaces = roomFaces,
                    modifier = Modifier.animateItem(
                        fadeInSpec = tween(220),
                        placementSpec = listPlacementSpec,
                        fadeOutSpec = tween(180),
                    ),
                    onClick = {
                        when (item) {
                            is ActiveAttentionItem.BotNeedsYou -> {
                                if (item.item is NeedsYou.Routine) botActions.openRoutineJob(item.item.bot, item.item.job)
                                else botActions.open(item.item.bot)
                            }
                            is ActiveAttentionItem.Dispatch -> onOpenActiveDispatch(item.entry)
                            is ActiveAttentionItem.BotWorking -> botActions.open(item.bot)
                            is ActiveAttentionItem.BranchSession -> onOpenActiveBranchSession(item.agentName, item.session)
                            is ActiveAttentionItem.DesktopRoomNeedsYou -> onOpenDesktopRoom(item.room)
                            is ActiveAttentionItem.RoomAttention -> onOpenRoom(item.room)
                        }
                    },
                )
            }

            item(key = "agents-label", contentType = SectionLabelType) {
                val agentsTop by animateDpAsState(if (activeItems.isEmpty()) 0.dp else 6.dp, animationSpec = tween(220))
                val agentsSectionLabel = stringResource(
                    if (primaryBot != null) Res.string.sessions_specialists_section else Res.string.sessions_agents_section,
                )
                Box(Modifier.animateItem(fadeInSpec = null, placementSpec = listPlacementSpec, fadeOutSpec = null)) {
                    SectionHeader(agentsSectionLabel, top = agentsTop) {
                        IconButton(
                            Lucide.Plus,
                            contentDescription = stringResource(Res.string.bots_new_bot),
                            onClick = botActions::create,
                            tint = Theme[colors][textTertiary],
                        )
                    }
                }
            }

            when {
                botsState.loading && botsState.all.isEmpty() -> item(key = "agents-loading") { ListSpinner() }
                botsState.error != null && botsState.all.isEmpty() -> item(key = "agents-error") {
                    ListNotice(
                        wordsThen(Res.string.bots_load_failed, botsState.error).text(),
                        action = stringResource(Res.string.bots_try_again),
                        onAction = onRetryBots,
                    )
                }
                botsState.all.isEmpty() -> item(key = "agents-empty") { ListNotice(stringResource(Res.string.bots_none)) }
            }

            specialistVisible.forEach { bot -> agentBlock(bot, hidden = false) }

            if (orderedHidden.isNotEmpty()) {
                item(key = "hidden-agents-toggle") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = MinTouchTarget)
                            .clip(RoundedCornerShape(Theme[radii][radiusMedium]))
                            .handCursor()
                            .clickable(
                                onClickLabel = stringResource(if (hiddenOpen) Res.string.bots_collapse_hidden else Res.string.bots_show_hidden),
                            ) { hiddenOpen = !hiddenOpen }
                            .padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        UnstyledIcon(
                            if (hiddenOpen) Lucide.ChevronDown else Lucide.ChevronRight,
                            contentDescription = null,
                            tint = Theme[colors][textTertiary],
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            stringResource(Res.string.bots_hidden_count, orderedHidden.size),
                            style = Theme[typography][caption],
                            color = Theme[colors][textTertiary],
                        )
                    }
                }
                if (hiddenOpen) {
                    orderedHidden.forEach { bot -> agentBlock(bot, hidden = true) }
                }
            }

            if (roomsAvailable || desktopRooms.isNotEmpty()) {
                item(key = "rooms-label", contentType = SectionLabelType) {
                    SectionHeader(stringResource(Res.string.rooms_section), top = 10.dp) {
                        if (roomsAvailable) {
                            IconButton(
                                Lucide.Plus,
                                contentDescription = stringResource(Res.string.rooms_new_room),
                                onClick = onNewRoom,
                                tint = Theme[colors][textTertiary],
                            )
                        }
                    }
                }
                if (roomsAvailable) {
                    roomsNotice?.let { message ->
                        item(key = "rooms-notice") {
                            MessageBanner(message.text(), onDismiss = onDismissRoomsNotice, modifier = Modifier.padding(vertical = 4.dp))
                        }
                    }
                    if (rooms.isEmpty() && desktopRooms.isEmpty()) {
                        item(key = "rooms-empty") { ListNotice(stringResource(Res.string.rooms_none, 2, 6)) }
                    } else {
                        items(rooms, key = { "room:${it.roomId}" }) { room ->
                            RoomRow(
                                room = room,
                                faces = roomFaces,
                                unread = room.roomId in unreadRooms,
                                taskTitle = dispatchRooms[room.roomId]?.taskTitle,
                                onClick = { onOpenRoom(room) },
                                onRename = { roomAsk = RoomAsk.Rename(room) },
                                onDelete = { roomAsk = RoomAsk.Delete(room) },
                            )
                        }
                    }
                }
                if (desktopRooms.isNotEmpty()) {
                    item(key = "desktop-rooms-label", contentType = SectionLabelType) {
                        SectionHeader(stringResource(Res.string.rooms_desktop_status), top = 8.dp)
                    }
                    items(desktopRooms, key = { "desktop-room:${it.key}" }) { room ->
                        DesktopRoomRow(room, roomFaces, onClick = { onOpenDesktopRoom(room) })
                    }
                }
            }
        }
        VerticalScrollbar(listState, Modifier.align(Alignment.TopEnd).fillMaxHeight().padding(top = 2.dp, bottom = 96.dp, end = 1.dp))
        botsState.notice?.let { message ->
            MessageBanner(message.text(), onDismiss = onDismissBotsNotice, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 88.dp))
        }
    }

    StartOverDialog(startOverTarget, onDismiss = { startOverTarget = null }, onConfirm = botActions::startFresh)
    DeleteBotDialog(deleteTarget, onDismiss = { deleteTarget = null }, onConfirm = botActions::delete)
}

@Composable
private fun AgentIndentBox(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val rowGap = if (isDesktop) 1.dp else 2.dp
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(start = 12.dp)) {
        Box(
            Modifier
                .width(1.dp)
                .fillMaxHeight()
                .background(Theme[colors][stroke]),
        )
        Box(Modifier.weight(1f).padding(start = 6.dp, top = rowGap, bottom = rowGap)) {
            content()
        }
    }
}

@Composable
private fun RecentCapToggle(label: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = if (isDesktop) 30.dp else MinTouchTarget)
            .clip(RoundedCornerShape(Theme[radii][radiusSmall]))
            .handCursor()
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = Theme[typography][caption].copy(fontWeight = FontWeight.Medium),
            color = Theme[colors][accentText],
        )
    }
}

@Composable
private fun ActiveFilterBanner(filter: AttentionFilter, onClear: () -> Unit) {
    val shape = RoundedCornerShape(Theme[radii][radiusSmall])
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(shape)
            .background(Theme[colors][warningSoft])
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UnstyledIcon(Lucide.ListFilter, contentDescription = null, tint = Theme[colors][warning], modifier = Modifier.size(12.dp))
        Text(
            stringResource(Res.string.sessions_filtered_label, stringResource(filter.label)),
            style = Theme[typography][caption].copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
            color = Theme[colors][warning],
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            stringResource(Res.string.app_clear),
            style = Theme[typography][caption].copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
            color = Theme[colors][text],
            modifier = Modifier
                .clip(shape)
                .handCursor()
                .clickable(onClick = onClear)
                .padding(horizontal = 4.dp, vertical = 2.dp),
        )
    }
}

/**
 * Pinned top anchor for the primary assistant (PA 1 layout): tapping the row opens its permanent Direct Chat
 * directly without a heavy border box, using a 2.5dp left accent hairline when selected. The trailing chevron
 * expands/collapses its ad-hoc chats while `+` starts a fresh chat and `⋯` opens full agent actions.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PrimaryAgentAnchorRow(
    bot: Bot,
    picture: ByteArray?,
    expanded: Boolean,
    coordinator: Boolean,
    selected: Boolean,
    unread: Boolean,
    thinking: Boolean,
    working: Boolean,
    opening: Boolean,
    showHandle: Boolean,
    trouble: BotTrouble?,
    failingRoutine: CronJob?,
    waiting: Waiting?,
    extraWaitCount: Int,
    screenState: ProfileScreenState?,
    showScreenAction: Boolean,
    attentionFilter: AttentionFilter,
    runningCount: Int,
    attentionCount: Int,
    botActions: BotActions,
    pageCallbacks: AgentPageCallbacks,
    onSelectFilter: (AttentionFilter) -> Unit,
    onOpenDirect: () -> Unit,
    onToggle: () -> Unit,
    onNewChat: () -> Unit,
    onStartOver: () -> Unit,
    onDelete: () -> Unit,
) {
    val shape = RoundedCornerShape(Theme[radii][if (isDesktop) radiusSmall else radiusMedium])
    val haptics = LocalHapticFeedback.current
    var menuOpen by remember { mutableStateOf(false) }
    var contextMenuOpen by remember { mutableStateOf(false) }

    val status = resolveBotStatusLine(bot, thinking, working, trouble, failingRoutine, waiting)
    val effectiveTone = if (extraWaitCount > 0 && status.tone != BotTone.Attention) BotTone.Attention else status.tone
    val showStatusLine = opening ||
        trouble != null ||
        failingRoutine != null ||
        waiting != null ||
        extraWaitCount > 0 ||
        thinking ||
        working ||
        unread

    val archivedWord = stringResource(Res.string.sessions_nav_archived)
    val configWord = stringResource(Res.string.sessions_nav_config)
    val capabilitiesWord = stringResource(Res.string.sessions_nav_capabilities)
    val pluginsWord = stringResource(Res.string.sessions_nav_plugins)
    val insightsWord = stringResource(Res.string.sessions_nav_insights)

    val extraItems = listOf(
        RowMenuItem(archivedWord, Lucide.Archive) { pageCallbacks.onOpenArchived(bot) },
        RowMenuItem(configWord, Lucide.SlidersHorizontal) { pageCallbacks.onOpenConfig(bot) },
        RowMenuItem(capabilitiesWord, Lucide.Blocks) { pageCallbacks.onOpenCapabilities(bot) },
        RowMenuItem(pluginsWord, Lucide.Puzzle) { pageCallbacks.onOpenPlugins(bot) },
        RowMenuItem(insightsWord, Lucide.ChartColumn) { pageCallbacks.onOpenInsights(bot) },
    )
    val menuItems = rememberBotMenuItems(
        bot = bot,
        hidden = false,
        trouble = trouble,
        screenState = screenState,
        showScreenAction = showScreenAction,
        actions = botActions,
        onStartOver = onStartOver,
        onDelete = onDelete,
        extraItems = extraItems,
    )

    val openDirectLabel = stringResource(Res.string.sessions_primary_open_direct, bot.label)
    val toggleLabel = stringResource(Res.string.sessions_primary_toggle_chats, bot.label)
    val stateLabel = stringResource(if (expanded) Res.string.sessions_expanded else Res.string.sessions_collapsed)

    Box(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = if (expanded) 4.dp else 1.dp)) {
        RowContextMenu(contextMenuOpen, onDismiss = { contextMenuOpen = false }, items = menuItems)
        Row(
            Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .heightIn(min = if (isDesktop) 38.dp else MinTouchTarget)
                .clip(shape)
                .background(
                    when {
                        selected -> Theme[colors][accentSoft]
                        menuOpen || contextMenuOpen -> Theme[colors][text].copy(alpha = 0.08f)
                        else -> Theme[colors][surface].copy(alpha = 0f)
                    },
                )
                .then(if (isDesktop) Modifier.onSecondaryPress { contextMenuOpen = true } else Modifier)
                .padding(end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selected) {
                Box(
                    Modifier
                        .padding(vertical = 6.dp)
                        .width(2.5.dp)
                        .fillMaxHeight()
                        .background(Theme[colors][accent], RoundedCornerShape(999.dp)),
                )
            }
            Row(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .testTag("primary_hub_row_${bot.name}")
                    .clip(shape)
                    .handCursor()
                    .combinedClickable(
                        onClick = onOpenDirect,
                        onClickLabel = openDirectLabel,
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            menuOpen = true
                        },
                        onLongClickLabel = stringResource(Res.string.bots_actions_of, bot.label),
                        interactionSource = null,
                        indication = rememberHoverIndication(Theme[colors][text]),
                    )
                    .semantics { this.selected = selected }
                    .padding(start = if (selected) 7.5.dp else 10.dp, end = 4.dp, top = if (isDesktop) 5.dp else 7.dp, bottom = if (isDesktop) 5.dp else 7.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BotAvatar(bot, picture, size = if (isDesktop) 24.dp else 28.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            bot.label,
                            style = Theme[typography][body].copy(
                                fontSize = if (isDesktop) 14.sp else 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = Theme[colors][text],
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (coordinator) {
                            Text(
                                stringResource(Res.string.sessions_agent_coordinator),
                                style = Theme[typography][caption].copy(fontSize = 10.5.sp, fontWeight = FontWeight.Medium),
                                color = Theme[colors][accentText],
                                maxLines = 1,
                                modifier = Modifier
                                    .background(Theme[colors][accentSoft], RoundedCornerShape(Theme[radii][radiusSmall]))
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                        if (showHandle) {
                            Text(
                                "@${bot.name}",
                                style = Theme[typography][code].copy(fontSize = 11.sp),
                                color = Theme[colors][textTertiary],
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (trouble != null || failingRoutine != null) {
                            UnstyledIcon(Lucide.TriangleAlert, contentDescription = null, tint = Theme[colors][warning], modifier = Modifier.size(12.dp))
                        }
                    }
                    if (showStatusLine) {
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (opening) Spinner(Modifier.size(10.dp)) else StatusDot(effectiveTone, unread)
                            Text(
                                status.text,
                                style = Theme[typography][caption].copy(
                                    fontSize = 11.5.sp,
                                    fontStyle = if (status.italic) FontStyle.Italic else FontStyle.Normal,
                                ),
                                color = when (effectiveTone) {
                                    BotTone.Attention -> Theme[colors][warning]
                                    BotTone.Active -> Theme[colors][accentText]
                                    BotTone.Idle -> Theme[colors][textTertiary]
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(if (isDesktop) 28.dp else 36.dp)
                        .testTag("agent_row_${bot.name}")
                        .clip(shape)
                        .handCursor()
                        .clickable(onClick = onToggle, onClickLabel = toggleLabel)
                        .semantics { stateDescription = stateLabel },
                    contentAlignment = Alignment.Center,
                ) {
                    UnstyledIcon(
                        if (expanded) Lucide.ChevronDown else Lucide.ChevronRight,
                        contentDescription = toggleLabel,
                        tint = Theme[colors][textTertiary],
                        modifier = Modifier.size(14.dp),
                    )
                }
                IconButton(
                    Lucide.Plus,
                    contentDescription = stringResource(Res.string.bots_new_chat_with, bot.label),
                    onClick = onNewChat,
                    tint = Theme[colors][textTertiary],
                )
                DropdownMenu(
                    expanded = menuOpen,
                    onExpandedChange = { menuOpen = it },
                    items = {
                        Text(
                            stringResource(Res.string.sessions_folder_filter).uppercase(),
                            style = Theme[typography][eyebrow].copy(fontSize = 10.sp),
                            color = Theme[colors][textTertiary],
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                        MenuChoice(
                            text = stringResource(Res.string.sessions_filter_all),
                            icon = Lucide.ListFilter,
                            selected = attentionFilter == AttentionFilter.All,
                            onClick = { menuOpen = false; onSelectFilter(AttentionFilter.All) },
                        )
                        MenuChoice(
                            text = stringResource(Res.string.sessions_status_running),
                            icon = Lucide.Zap,
                            selected = attentionFilter == AttentionFilter.Running,
                            count = runningCount.takeIf { it > 0 },
                            onClick = { menuOpen = false; onSelectFilter(AttentionFilter.Running) },
                        )
                        MenuChoice(
                            text = stringResource(Res.string.sessions_filter_needs_you),
                            icon = Lucide.TriangleAlert,
                            selected = attentionFilter == AttentionFilter.NeedsAttention,
                            count = attentionCount.takeIf { it > 0 },
                            onClick = { menuOpen = false; onSelectFilter(AttentionFilter.NeedsAttention) },
                        )
                        MenuSeparator()
                        menuItems().forEach { item -> MenuAction(item.label, item.icon, { menuOpen = false; item.run() }) }
                    },
                ) {
                    IconButton(
                        Lucide.Ellipsis,
                        contentDescription = stringResource(Res.string.bots_actions_of, bot.label),
                        onClick = { menuOpen = true },
                        tint = Theme[colors][textTertiary],
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AgentHeaderRow(
    bot: Bot,
    picture: ByteArray?,
    expanded: Boolean,
    coordinator: Boolean,
    selected: Boolean,
    unread: Boolean,
    thinking: Boolean,
    working: Boolean,
    opening: Boolean,
    hidden: Boolean,
    showHandle: Boolean,
    trouble: BotTrouble?,
    failingRoutine: CronJob?,
    waiting: Waiting?,
    extraWaitCount: Int,
    screenState: ProfileScreenState?,
    showScreenAction: Boolean,
    attentionFilter: AttentionFilter,
    runningCount: Int,
    attentionCount: Int,
    botActions: BotActions,
    pageCallbacks: AgentPageCallbacks,
    onSelectFilter: (AttentionFilter) -> Unit,
    onToggle: () -> Unit,
    onNewChat: () -> Unit,
    onStartOver: () -> Unit,
    onDelete: () -> Unit,
) {
    val shape = RoundedCornerShape(Theme[radii][if (isDesktop) radiusSmall else radiusMedium])
    val haptics = LocalHapticFeedback.current
    var menuOpen by remember { mutableStateOf(false) }
    var contextMenuOpen by remember { mutableStateOf(false) }

    val status = resolveBotStatusLine(bot, thinking, working, trouble, failingRoutine, waiting)
    val effectiveTone = if (extraWaitCount > 0 && status.tone != BotTone.Attention) BotTone.Attention else status.tone
    // When expanded and idle, omit the redundant preview line (Direct chat already sits below).
    val showStatusLine = !expanded ||
        trouble != null ||
        failingRoutine != null ||
        waiting != null ||
        extraWaitCount > 0 ||
        thinking ||
        working ||
        unread

    val archivedWord = stringResource(Res.string.sessions_nav_archived)
    val configWord = stringResource(Res.string.sessions_nav_config)
    val capabilitiesWord = stringResource(Res.string.sessions_nav_capabilities)
    val pluginsWord = stringResource(Res.string.sessions_nav_plugins)
    val insightsWord = stringResource(Res.string.sessions_nav_insights)

    val extraItems = listOf(
        RowMenuItem(archivedWord, Lucide.Archive) { pageCallbacks.onOpenArchived(bot) },
        RowMenuItem(configWord, Lucide.SlidersHorizontal) { pageCallbacks.onOpenConfig(bot) },
        RowMenuItem(capabilitiesWord, Lucide.Blocks) { pageCallbacks.onOpenCapabilities(bot) },
        RowMenuItem(pluginsWord, Lucide.Puzzle) { pageCallbacks.onOpenPlugins(bot) },
        RowMenuItem(insightsWord, Lucide.ChartColumn) { pageCallbacks.onOpenInsights(bot) },
    )
    val menuItems = rememberBotMenuItems(
        bot = bot,
        hidden = hidden,
        trouble = trouble,
        screenState = screenState,
        showScreenAction = showScreenAction,
        actions = botActions,
        onStartOver = onStartOver,
        onDelete = onDelete,
        extraItems = extraItems,
    )

    val clickLabel = stringResource(
        if (expanded) Res.string.sessions_collapse_agent else Res.string.sessions_expand_agent,
        bot.label,
    )
    val stateLabel = stringResource(if (expanded) Res.string.sessions_expanded else Res.string.sessions_collapsed)

    Box(Modifier.fillMaxWidth().padding(top = 3.dp, bottom = if (expanded) 4.dp else 1.dp)) {
        RowContextMenu(contextMenuOpen, onDismiss = { contextMenuOpen = false }, items = menuItems)
        Row(
            Modifier
                .fillMaxWidth()
                .testTag("agent_row_${bot.name}")
                .heightIn(min = if (isDesktop) 36.dp else MinTouchTarget)
                .clip(shape)
                .background(
                    when {
                        !expanded && selected -> Theme[colors][surface2]
                        menuOpen || contextMenuOpen -> Theme[colors][text].copy(alpha = 0.08f)
                        else -> Theme[colors][surface].copy(alpha = 0f)
                    },
                )
                .handCursor()
                .combinedClickable(
                    onClick = onToggle,
                    onClickLabel = clickLabel,
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuOpen = true
                    },
                    onLongClickLabel = stringResource(Res.string.bots_actions_of, bot.label),
                    interactionSource = null,
                    indication = rememberHoverIndication(Theme[colors][text]),
                )
                .then(if (isDesktop) Modifier.onSecondaryPress { contextMenuOpen = true } else Modifier)
                .semantics { stateDescription = stateLabel }
                .alpha(if (hidden) 0.6f else 1f)
                .padding(start = 6.dp, end = 2.dp, top = if (isDesktop) 4.dp else 6.dp, bottom = if (isDesktop) 4.dp else 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            UnstyledIcon(
                Lucide.ChevronDown,
                contentDescription = null,
                tint = Theme[colors][textTertiary],
                modifier = Modifier.size(14.dp).rotate(if (expanded) 0f else -90f),
            )
            BotAvatar(bot, picture, size = if (isDesktop) 24.dp else 28.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (bot.meta.pinned) {
                        UnstyledIcon(Lucide.Pin, contentDescription = null, tint = Theme[colors][textTertiary], modifier = Modifier.size(11.dp))
                    }
                    Text(
                        bot.label,
                        style = Theme[typography][body].copy(
                            fontSize = if (isDesktop) 14.sp else 14.5.sp,
                            fontWeight = if (unread || expanded) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = Theme[colors][text],
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (coordinator) {
                        Text(
                            stringResource(Res.string.sessions_agent_coordinator),
                            style = Theme[typography][caption].copy(fontSize = 10.5.sp, fontWeight = FontWeight.Medium),
                            color = Theme[colors][accentText],
                            maxLines = 1,
                            modifier = Modifier
                                .background(Theme[colors][accentSoft], RoundedCornerShape(Theme[radii][radiusSmall]))
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                    if (showHandle) {
                        Text(
                            "@${bot.name}",
                            style = Theme[typography][code].copy(fontSize = 11.sp),
                            color = Theme[colors][textTertiary],
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (trouble != null || failingRoutine != null) {
                        UnstyledIcon(Lucide.TriangleAlert, contentDescription = null, tint = Theme[colors][warning], modifier = Modifier.size(12.dp))
                    }
                }
                if (showStatusLine) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (opening) Spinner(Modifier.size(10.dp)) else StatusDot(effectiveTone, unread)
                        Text(
                            status.text,
                            style = Theme[typography][caption].copy(
                                fontSize = 11.5.sp,
                                fontStyle = if (status.italic) FontStyle.Italic else FontStyle.Normal,
                            ),
                            color = when (effectiveTone) {
                                BotTone.Attention -> Theme[colors][warning]
                                BotTone.Active -> Theme[colors][accentText]
                                BotTone.Idle -> Theme[colors][textTertiary]
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    Lucide.Plus,
                    contentDescription = stringResource(Res.string.bots_new_chat_with, bot.label),
                    onClick = onNewChat,
                    tint = Theme[colors][textTertiary],
                )
                DropdownMenu(
                    expanded = menuOpen,
                    onExpandedChange = { menuOpen = it },
                    items = {
                        Text(
                            stringResource(Res.string.sessions_folder_filter).uppercase(),
                            style = Theme[typography][eyebrow].copy(fontSize = 10.sp),
                            color = Theme[colors][textTertiary],
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                        MenuChoice(
                            text = stringResource(Res.string.sessions_filter_all),
                            icon = Lucide.ListFilter,
                            selected = attentionFilter == AttentionFilter.All,
                            onClick = { menuOpen = false; onSelectFilter(AttentionFilter.All) },
                        )
                        MenuChoice(
                            text = stringResource(Res.string.sessions_status_running),
                            icon = Lucide.Zap,
                            selected = attentionFilter == AttentionFilter.Running,
                            count = runningCount.takeIf { it > 0 },
                            onClick = { menuOpen = false; onSelectFilter(AttentionFilter.Running) },
                        )
                        MenuChoice(
                            text = stringResource(Res.string.sessions_filter_needs_you),
                            icon = Lucide.TriangleAlert,
                            selected = attentionFilter == AttentionFilter.NeedsAttention,
                            count = attentionCount.takeIf { it > 0 },
                            onClick = { menuOpen = false; onSelectFilter(AttentionFilter.NeedsAttention) },
                        )
                        MenuSeparator()
                        menuItems().forEach { item -> MenuAction(item.label, item.icon, { menuOpen = false; item.run() }) }
                    },
                ) {
                    IconButton(
                        Lucide.Ellipsis,
                        contentDescription = stringResource(Res.string.bots_actions_of, bot.label),
                        onClick = { menuOpen = true },
                        tint = Theme[colors][textTertiary],
                    )
                }
            }
        }
    }
}

@Composable
private fun DirectBotChatRow(
    bot: Bot,
    selected: Boolean,
    unread: Boolean,
    thinking: Boolean,
    working: Boolean,
    opening: Boolean,
    waiting: Waiting?,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(Theme[radii][if (isDesktop) radiusSmall else radiusMedium])
    val tone = when {
        waiting != null -> RowTone.Approval
        working || thinking -> RowTone.Running
        unread -> RowTone.Reply
        else -> RowTone.Idle
    }
    val toneColor = Theme[colors][
        when (tone) {
            RowTone.Approval, RowTone.Question -> warning
            RowTone.Running, RowTone.Reply -> accentText
            RowTone.Draft -> textTertiary
            RowTone.Idle -> textMuted
        },
    ]
    val statusLabel = when {
        waiting != null -> waiting.label
        thinking -> stringResource(Res.string.bots_thinking)
        working -> stringResource(Res.string.bots_working)
        unread -> stringResource(Res.string.sessions_status_new_reply)
        else -> null
    }
    Row(
        Modifier
            .fillMaxWidth()
            .testTag("agent_direct_${bot.name}")
            .heightIn(min = if (isDesktop) 30.dp else MinTouchTarget)
            .clip(shape)
            .then(if (selected) Modifier.background(Theme[colors][surface2], shape) else Modifier)
            .handCursor()
            .clickable(onClick = onClick)
            .semantics {
                this.selected = selected
                if (statusLabel != null) stateDescription = statusLabel
            }
            .padding(horizontal = 8.dp, vertical = if (isDesktop) 3.dp else 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompactRowMark(
            icon = Lucide.Bot,
            tone = tone,
            toneColor = toneColor,
            spinning = opening || tone == RowTone.Running,
        )
        Text(
            stringResource(Res.string.sessions_agent_direct_chat),
            style = Theme[typography][body].copy(
                fontSize = if (isDesktop) 13.sp else 14.sp,
                lineHeight = 18.sp,
                fontWeight = if (selected || tone != RowTone.Idle) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = Theme[colors][text],
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        bot.canonicalSession?.activityAt?.let { at ->
            Text(
                shortAge(at),
                style = Theme[typography][code].copy(fontSize = 11.sp),
                color = Theme[colors][textMuted],
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ActiveAttentionRow(
    item: ActiveAttentionItem,
    avatars: Map<String, ByteArray>,
    roomFaces: BotFaces,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(Theme[radii][radiusMedium])
    val isCompleted = item.isCompletedItem
    val isAttention = when (item) {
        is ActiveAttentionItem.BotNeedsYou -> true
        is ActiveAttentionItem.Dispatch -> item.waiting != null
        is ActiveAttentionItem.BranchSession -> item.waiting != null
        is ActiveAttentionItem.DesktopRoomNeedsYou -> true
        is ActiveAttentionItem.BotWorking, is ActiveAttentionItem.RoomAttention -> false
    }
    val rowBg = when {
        isAttention -> Theme[colors][warningSoft]
        isCompleted -> Theme[colors][successSoft]
        else -> Theme[colors][surface]
    }
    val rowBorder = when {
        isAttention -> Theme[colors][warning].copy(alpha = 0.35f)
        isCompleted -> Theme[colors][success].copy(alpha = 0.35f)
        else -> Theme[colors][stroke]
    }

    val title: String
    val subtitle: String
    val ownerBadge: String?
    val bot: Bot?

    when (item) {
        is ActiveAttentionItem.BotNeedsYou -> {
            bot = item.item.bot
            title = item.item.bot.label
            subtitle = item.item.reason.text()
            ownerBadge = null
        }
        is ActiveAttentionItem.Dispatch -> {
            bot = item.bot
            title = item.entry.taskTitle.ifBlank { item.entry.sessionId }
            subtitle = when {
                item.waiting != null -> item.waiting.label
                item.completed -> stringResource(Res.string.tasks_status_done)
                else -> stringResource(Res.string.sessions_status_running)
            }
            ownerBadge = item.bot?.label ?: item.entry.profile
        }
        is ActiveAttentionItem.BotWorking -> {
            bot = item.bot
            title = item.bot.workerSession?.title?.takeIf { it.isNotBlank() }
                ?: item.bot.canonicalSession?.title?.takeIf { it.isNotBlank() }
                ?: item.bot.label
            subtitle = if (item.completed) stringResource(Res.string.tasks_status_done) else stringResource(Res.string.bots_working)
            ownerBadge = item.bot.label
        }
        is ActiveAttentionItem.BranchSession -> {
            bot = item.bot
            title = item.session.displayTitle
            subtitle = when {
                item.waiting != null -> item.waiting.label
                item.completed -> stringResource(Res.string.tasks_status_done)
                else -> stringResource(Res.string.sessions_status_running)
            }
            ownerBadge = item.bot?.label ?: item.agentName
        }
        is ActiveAttentionItem.DesktopRoomNeedsYou -> {
            bot = null
            title = item.room.name
            subtitle = stringResource(Res.string.sessions_waiting_unknown)
            ownerBadge = stringResource(Res.string.rooms_section)
        }
        is ActiveAttentionItem.RoomAttention -> {
            bot = null
            title = item.dispatchEntry?.taskTitle?.takeIf { it.isNotBlank() } ?: item.room.name
            subtitle = stringResource(Res.string.sessions_status_new_reply)
            ownerBadge = item.room.name
        }
    }

    Row(
        modifier
            .fillMaxWidth()
            .testTag("active_item_${item.key}")
            .padding(vertical = 2.dp)
            .heightIn(min = if (isDesktop) 38.dp else MinTouchTarget)
            .clip(shape)
            .background(rowBg)
            .border(1.dp, rowBorder, shape)
            .handCursor()
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            bot != null -> BotAvatar(bot, avatars[bot.name]?.takeIf { dev.hermeskotlin.core.bots.showsPicture(bot, it) }, size = 24.dp)
            item is ActiveAttentionItem.RoomAttention -> RoomFaces(item.room.members, roomFaces, size = 24.dp, max = 2, ring = rowBg)
            item is ActiveAttentionItem.DesktopRoomNeedsYou -> RoomFaces(item.room.roomMembers(), roomFaces, size = 24.dp, max = 2, ring = rowBg)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    style = Theme[typography][body].copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                    color = Theme[colors][text],
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (!ownerBadge.isNullOrBlank()) {
                    Text(
                        ownerBadge,
                        style = Theme[typography][caption].copy(fontSize = 11.sp),
                        color = Theme[colors][textSecondary],
                        maxLines = 1,
                        modifier = Modifier
                            .background(Theme[colors][surface2], RoundedCornerShape(Theme[radii][radiusSmall]))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
            }
            Text(
                subtitle,
                style = Theme[typography][caption].copy(fontSize = 11.5.sp),
                color = when {
                    isAttention -> Theme[colors][warning]
                    isCompleted -> Theme[colors][success]
                    else -> Theme[colors][accentText]
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        when {
            isCompleted -> UnstyledIcon(
                Lucide.Check,
                contentDescription = null,
                tint = Theme[colors][success],
                modifier = Modifier.size(13.dp),
            )
            !isAttention && item !is ActiveAttentionItem.RoomAttention -> Spinner(
                Modifier.size(12.dp),
                color = Theme[colors][accentText],
            )
        }
    }
}
