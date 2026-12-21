package dev.hermeskotlin.ui.sessions

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Calendar
import com.composables.icons.lucide.CalendarClock
import com.composables.icons.lucide.Inbox
import com.composables.icons.lucide.ListTodo
import com.composables.icons.lucide.Lucide
import com.composeunstyled.theme.ColorScheme
import dev.hermeskotlin.core.bots.Bot
import dev.hermeskotlin.core.bots.BotMeta
import dev.hermeskotlin.core.bots.BotSession
import dev.hermeskotlin.core.calendar.CalendarAgentConfig
import dev.hermeskotlin.core.chat.Waiting
import dev.hermeskotlin.core.cron.CronJob
import dev.hermeskotlin.core.rooms.Room
import dev.hermeskotlin.core.rooms.RoomMember
import dev.hermeskotlin.core.sessions.SessionSummary
import dev.hermeskotlin.core.tasks.Task
import dev.hermeskotlin.core.tasks.DispatchRoomEntry
import dev.hermeskotlin.core.tasks.DispatchSessionEntry
import dev.hermeskotlin.core.threads.ChatThread
import dev.hermeskotlin.designsystem.HermesTheme
import dev.hermeskotlin.designsystem.LocalDesktopLayout
import dev.hermeskotlin.ui.bots.BotsUiState
import dev.hermeskotlin.ui.bots.NeedsYou
import dev.hermeskotlin.ui.components.ProvideAppWords
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class UnifiedAgentSidebarTest {

    private fun pinnedBot(name: String, displayName: String, activity: Double = 10.0): Bot = Bot(
        name = name,
        displayName = displayName,
        canonicalSession = BotSession(id = "canon-$name", lastActive = activity),
        uiMeta = buildJsonObject {
            put(BotMeta.KEY, buildJsonObject { put("pinned", true) })
        },
    )

    @Test
    fun coordinatorAgentOrdersFirstAheadOfPinnedAndActiveBots() {
        val pinned = pinnedBot("coder", "Coder", activity = 500.0)
        val coordinator = Bot(
            name = "hermes-coord",
            displayName = "Hermes",
            canonicalSession = BotSession(id = "canon-coord", lastActive = 100.0),
        )
        val regular = Bot(
            name = "research",
            displayName = "Researcher",
            canonicalSession = BotSession(id = "canon-research", lastActive = 300.0),
        )

        val ordered = orderAgentsForSidebar(listOf(pinned, regular, coordinator), coordinatorProfile = "hermes-coord")

        assertEquals(listOf("hermes-coord", "coder", "research"), ordered.map { it.name })
    }

    @Test
    fun activeOverviewCollectsAndDeduplicatesCrossAgentAttentionAndRunningWork() {
        val coord = Bot(name = "default", isDefault = true, displayName = "Hermes", canonicalSession = BotSession(id = "c-def"))
        val coder = Bot(
            name = "coder",
            displayName = "Coder",
            canonicalSession = BotSession(id = "c-coder"),
            workerSession = BotSession(id = "w-coder", lastActive = 995.0, title = "Worker"),
        )
        val staleWorkerBot = Bot(
            name = "ops",
            displayName = "Ops",
            canonicalSession = BotSession(id = "c-ops"),
            // Recent timestamp within 120s, but NOT liveRunning: must not spin as Working.
            workerSession = BotSession(id = "w-ops", lastActive = 998.0, title = "Finished cron"),
        )
        val researcher = Bot(
            name = "research",
            displayName = "Researcher",
            canonicalSession = BotSession(id = "c-res"),
        )
        val dispatchSessions = mapOf(
            "d-wait" to DispatchSessionEntry("d-wait", "t-1", "Approve migration", profile = "research"),
            "d-run" to DispatchSessionEntry("d-run", "t-2", "Refactor sidebar", profile = "coder"),
            "d-viewed" to DispatchSessionEntry("d-viewed", "t-3", "Current active task", profile = "research"),
        )
        val room = Room(
            roomId = "room-1",
            name = "Review Room",
            members = listOf(RoomMember("m1", profile = "default", displayName = "Hermes")),
        )
        val dispatchRooms = mapOf("room-1" to DispatchRoomEntry("room-1", "t-2", "Refactor sidebar"))

        val items = buildActiveAttentionItems(
            bots = listOf(coord, coder, staleWorkerBot, researcher),
            needsYou = listOf(
                NeedsYou.Answer(coord, Waiting.Question),
                NeedsYou.Routine(staleWorkerBot, CronJob(id = "job-1", name = "Nightly check", lastStatus = "error")),
            ),
            dispatchSessions = dispatchSessions,
            dispatchRooms = dispatchRooms,
            rooms = listOf(room),
            desktopRooms = emptyList(),
            unreadRooms = setOf("room-1"),
            liveWaiting = mapOf("d-wait" to Waiting.Approval, "c-def" to Waiting.Question),
            liveRunning = mapOf("d-run" to true, "d-viewed" to true, "w-coder" to true),
            agentBranches = emptyMap(),
            nowSeconds = 1000.0,
            launchProfile = "default",
            viewedSessionId = "d-viewed",
        )

        // Waiting Dispatch -> NeedsYou.Answer (Routine filtered) -> Running background Dispatch (viewed excluded) -> Live Working Bot (stale timestamp excluded) -> Unread Dispatch Room
        assertEquals(
            listOf(
                "dispatch:d-wait",
                "needs:default",
                "dispatch:d-run",
                "working:coder",
                "room:room-1",
            ),
            items.map { it.key },
        )
        val working = items.filterIsInstance<ActiveAttentionItem.BotWorking>().single()
        assertFalse(working.isCanonical)
        assertEquals("w-coder", working.sessionId)
    }

    @Test
    fun sliceAgentSessionsExcludesSystemBackgroundSessionsAndCapsRecentAtFour() {
        val bot = Bot(
            name = "coder",
            canonicalSession = BotSession(id = "canon-1", resolvedId = "canon-live"),
        )
        val sessions = listOf(
            SessionSummary(id = "canon-live", title = "Bot Chat", lastActive = 1000.0),
            SessionSummary(id = "disp-1", title = "Task 1", lastActive = 990.0),
            SessionSummary(id = "cal-1", title = "Schedule Dispatch tasks", lastActive = 985.0),
            SessionSummary(id = "pin-1", title = "Architecture Spec", pinned = true, lastActive = 980.0),
        ) + (1..8).map { i ->
            SessionSummary(id = "rec-$i", title = "Recent $i", lastActive = 900.0 - i)
        }
        val slice = sliceAgentSessions(
            bot = bot,
            threads = emptyList(),
            allRows = sessions,
            dispatchSessions = mapOf("disp-1" to DispatchSessionEntry("disp-1", "t-1", "Implement feature", profile = "coder")),
            calendarAgent = CalendarAgentConfig(profile = "coder", sessionId = "cal-1"),
            statuses = emptyMap(),
            drafts = emptySet(),
            selectedId = "rec-8",
            attentionFilter = AttentionFilter.All,
            recentExpanded = false,
        )

        assertFalse(slice.shownRecent.any { it.id == "canon-live" || it.id == "disp-1" || it.id == "cal-1" })
        assertEquals(listOf("pin-1"), slice.pinned.map { it.id })
        assertEquals(8, slice.totalRecentCount)
        assertTrue(slice.recentCapped)
        assertEquals(DEFAULT_AGENT_RECENT_CAP, slice.shownRecent.size)
        assertTrue(slice.shownRecent.any { it.id == "rec-8" })
    }

    @Test
    fun unifiedSidebarRendersMinimalAgentTreeAndFilterMenuAt304dp() = runDesktopComposeUiTest(width = 304, height = 720) {
        val coord = Bot(name = "default", isDefault = true, displayName = "Hermes", canonicalSession = BotSession(id = "canon-def", preview = "Ready"))
        val coder = Bot(name = "coder", displayName = "Coder", canonicalSession = BotSession(id = "canon-coder", preview = "Working on UI"))
        val dispatch = mapOf(
            "d-1" to DispatchSessionEntry("d-1", "task-1", "Deploy sidebar", Task.STATUS_IN_PROGRESS, profile = "coder"),
        )
        val coderSessions = listOf(
            SessionSummary(id = "d-1", title = "Deploy sidebar", lastActive = 100.0),
            SessionSummary(id = "th-s1", title = "CI Pipeline", pinned = true, lastActive = 95.0),
            SessionSummary(id = "pin-1", title = "Pinned note", pinned = true, lastActive = 92.0),
        ) + (1..6).map { idx ->
            SessionSummary(id = "r-$idx", title = "Recent chat $idx", lastActive = 80.0 - idx)
        }
        val threads = listOf(ChatThread(id = "th-1", name = "CI Pipeline", sessionId = "th-s1"))
        val rooms = listOf(
            Room(
                roomId = "room-1",
                name = "Architecture Room",
                members = listOf(
                    RoomMember("m1", profile = "default", displayName = "Hermes"),
                    RoomMember("m2", profile = "coder", displayName = "Coder"),
                ),
            ),
        )

        var toggledBot: String? = null
        var newChatBot: String? = null
        var openedDispatchTask: String? = null
        var openedConfigFor: String? = null
        var pickedFilter: AttentionFilter? = null

        setContent {
            HermesTheme(ColorScheme.Dark) {
                CompositionLocalProvider(LocalDesktopLayout provides true) {
                    ProvideAppWords {
                        UnifiedAgentSidebar(
                            botsState = BotsUiState(bots = listOf(coord, coder), loading = false),
                            avatars = emptyMap(),
                            coordinatorProfile = "default",
                            launchProfile = "default",
                            expandedAgents = setOf("coder"),
                            multiExpand = false,
                            boundAgentName = "coder",
                            boundUiState = SessionsUiState(sessions = coderSessions, loading = false),
                            boundThreads = threads,
                            boundStatuses = mapOf(
                                "d-1" to RowStatus(running = true),
                                "th-s1" to RowStatus(unread = true),
                            ),
                            agentBranches = emptyMap(),
                            liveWaiting = emptyMap(),
                            liveRunning = mapOf("d-1" to true),
                            drafts = setOf("r-2"),
                            dispatchSessions = dispatch,
                            dispatchRooms = mapOf("room-1" to DispatchRoomEntry("room-1", "task-1", "Deploy sidebar")),
                            calendarAgent = null,
                            attentionFilter = AttentionFilter.All,
                            selectedId = "r-1",
                            selectedRunning = false,
                            nowSeconds = 100.0,
                            showActiveOverview = true,
                            reorderingThreads = false,
                            troubles = emptyMap(),
                            failingRoutines = emptyMap(),
                            needsYou = emptyList(),
                            rooms = rooms,
                            roomsAvailable = true,
                            unreadRooms = emptySet(),
                            roomsNotice = null,
                            screenStates = emptyMap(),
                            showScreenAction = false,
                            botActions = PreviewBotActions,
                            pageCallbacks = AgentPageCallbacks(
                                onOpenArchived = {},
                                onOpenConfig = { openedConfigFor = it.name },
                                onOpenCapabilities = {},
                                onOpenPlugins = {},
                                onOpenInsights = {},
                            ),
                            onToggleAgent = { toggledBot = it.name },
                            onNewChatInAgent = { newChatBot = it.name },
                            onOpenSession = { _, _ -> },
                            onSessionActions = { _, _ -> },
                            sessionMenu = null,
                            swipeRight = { null },
                            swipeLeft = { null },
                            onOpenThread = { _, _ -> },
                            onThreadActions = { _, _ -> },
                            onReorderedThreads = {},
                            onSelectAttentionFilter = { pickedFilter = it },
                            onLoadMore = {},
                            onRefreshBound = {},
                            onOpenActiveDispatch = { openedDispatchTask = it.taskId },
                            onOpenActiveBranchSession = { _, _ -> },
                            onOpenRoom = {},
                            onOpenDesktopRoom = {},
                            onNewRoom = {},
                            onRenameRoom = { _, _ -> },
                            onDeleteRoom = {},
                            onDismissRoomsNotice = {},
                            onRetryBots = {},
                            onDismissBotsNotice = {},
                            top = {},
                        )
                    }
                }
            }
        }
        waitForIdle()

        // Active & needs you sits above the unified Agents section, with Coordinator first inside Agents.
        onNodeWithText("ACTIVE & NEEDS YOU").assertIsDisplayed()
        onNodeWithText("AGENTS").assertIsDisplayed()
        onNodeWithText("SPECIALIST AGENTS").assertDoesNotExist()
        onNodeWithText("Coordinator").assertIsDisplayed()
        onNodeWithText("Direct chat").assertIsDisplayed()
        val activeTop = onNodeWithText("ACTIVE & NEEDS YOU").getUnclippedBoundsInRoot().top.value
        val agentsTop = onNodeWithText("AGENTS").getUnclippedBoundsInRoot().top.value
        val coordTop = onNodeWithTag("agent_row_default").getUnclippedBoundsInRoot().top.value
        val coderTop = onNodeWithTag("agent_row_coder").getUnclippedBoundsInRoot().top.value
        assertTrue(activeTop < agentsTop, "expected ACTIVE & NEEDS YOU ($activeTop) above AGENTS ($agentsTop)")
        assertTrue(agentsTop < coordTop, "expected AGENTS ($agentsTop) above default agent ($coordTop)")
        assertTrue(coordTop < coderTop, "expected default agent ($coordTop) above coder ($coderTop)")
        onNodeWithText("Working on UI").assertDoesNotExist()
        // Unread thread surfaces in Active & needs you; tapping × hides it from the top strip without clearing its unread row under Coder.
        onNodeWithTag("active_item_branch:coder:th-s1").assertIsDisplayed()
        onNodeWithTag("active_dismiss_branch:coder:th-s1").performClick()
        waitForIdle()
        onNodeWithTag("active_item_branch:coder:th-s1").assertDoesNotExist()
        onNodeWithText("CI Pipeline").assertIsDisplayed()
        onNodeWithText("Pinned note").assertIsDisplayed()
        onNodeWithText("DISPATCH · 1").assertDoesNotExist()
        onNodeWithText("THREADS · 1").assertDoesNotExist()
        onNodeWithText("RECENT").assertDoesNotExist()
        onNodeWithText("Show all (6)").assertIsDisplayed()
        onNodeWithText("Recent chat 6").assertDoesNotExist()

        // Clicking Show all reveals capped recent rows; Rooms sits below
        val list = onNodeWithTag("unified_agent_sidebar_list")
        onNodeWithText("Show all (6)").performClick()
        waitForIdle()
        onNodeWithText("Recent chat 6").performScrollTo()
        onNodeWithText("Recent chat 6").assertIsDisplayed()
        list.performScrollToKey("room:room-1")
        onNodeWithText("Architecture Room").assertIsDisplayed()

        // Coordinator agent row toggles expansion, + starts new chat
        list.performScrollToKey("agent:default")
        onNodeWithContentDescription("New chat with Hermes").performClick()
        assertEquals("default", newChatBot)

        onNodeWithTag("agent_row_default").performClick()
        assertEquals("default", toggledBot)

        list.performScrollToKey("agent:coder")
        onNodeWithContentDescription("Coder actions").performClick()
        waitForIdle()
        onNodeWithText("Needs you").performClick()
        waitForIdle()
        assertEquals(AttentionFilter.NeedsAttention, pickedFilter)
        onNodeWithText("Filtered: Needs you").assertIsDisplayed()
        onNodeWithText("CI Pipeline").assertIsDisplayed()
        onNodeWithText("Recent chat 1").assertDoesNotExist()

        onNodeWithText("Clear").performClick()
        waitForIdle()
        assertEquals(AttentionFilter.All, pickedFilter)

        onNodeWithContentDescription("Coder actions").performClick()
        waitForIdle()
        onNodeWithText("Config").performClick()
        assertEquals("coder", openedConfigFor)

        // Active overview click jumps to Dispatch task
        list.performScrollToKey("active:dispatch:d-1")
        onNodeWithTag("active_item_dispatch:d-1").performClick()
        assertEquals("task-1", openedDispatchTask)
    }

    @Test
    fun navGridAlignsAllFourTilesEvenlyAt304dp() = runDesktopComposeUiTest(width = 304, height = 400) {
        setContent {
            HermesTheme(ColorScheme.Light) {
                CompositionLocalProvider(LocalDesktopLayout provides true) {
                    ProvideAppWords {
                        NavGrid(
                            listOf(
                                NavLink(Lucide.Inbox, "Inbox", badge = 6, selected = true) {},
                                NavLink(Lucide.ListTodo, "Dispatch") {},
                                NavLink(Lucide.Calendar, "Calendar") {},
                                NavLink(Lucide.CalendarClock, "Scheduled") {},
                            ),
                            inset = 6.dp,
                        )
                    }
                }
            }
        }
        waitForIdle()

        val inboxTile = onNode(hasClickAction() and hasAnyDescendant(hasText("Inbox")), useUnmergedTree = true).getUnclippedBoundsInRoot()
        val dispatchTile = onNode(hasClickAction() and hasAnyDescendant(hasText("Dispatch")), useUnmergedTree = true).getUnclippedBoundsInRoot()
        val calendarTile = onNode(hasClickAction() and hasAnyDescendant(hasText("Calendar")), useUnmergedTree = true).getUnclippedBoundsInRoot()
        val scheduledTile = onNode(hasClickAction() and hasAnyDescendant(hasText("Scheduled")), useUnmergedTree = true).getUnclippedBoundsInRoot()

        val inboxWidth = (inboxTile.right - inboxTile.left).value
        val dispatchWidth = (dispatchTile.right - dispatchTile.left).value
        assertTrue(kotlin.math.abs(inboxWidth - dispatchWidth) < 1f, "inbox=$inboxWidth, dispatch=$dispatchWidth")
        assertTrue(kotlin.math.abs(inboxTile.left.value - calendarTile.left.value) < 1f, "inboxLeft=${inboxTile.left}, calLeft=${calendarTile.left}")
        assertTrue(kotlin.math.abs(dispatchTile.left.value - scheduledTile.left.value) < 1f, "dispLeft=${dispatchTile.left}, schedLeft=${scheduledTile.left}")
        assertTrue(kotlin.math.abs(inboxTile.top.value - dispatchTile.top.value) < 1f, "row1 mismatch")
        assertTrue(kotlin.math.abs(calendarTile.top.value - scheduledTile.top.value) < 1f, "row2 mismatch")
    }

    @Test
    fun expandedAgentHeaderSeparatesFromSelectedChildRow() = runDesktopComposeUiTest(width = 304, height = 500) {
        val coder = Bot(
            name = "coder",
            displayName = "Coder",
            canonicalSession = BotSession(id = "canon-coder", preview = "Working"),
        )
        val sessions = listOf(
            SessionSummary(id = "pin-1", title = "Pinned note", pinned = true, lastActive = 90.0),
            SessionSummary(id = "rec-1", title = "Recent chat 1", lastActive = 80.0),
        )

        setContent {
            HermesTheme(ColorScheme.Light) {
                CompositionLocalProvider(LocalDesktopLayout provides true) {
                    ProvideAppWords {
                        UnifiedAgentSidebar(
                            botsState = BotsUiState(bots = listOf(coder), loading = false),
                            avatars = emptyMap(),
                            coordinatorProfile = null,
                            launchProfile = "coder",
                            expandedAgents = setOf("coder"),
                            multiExpand = false,
                            boundAgentName = "coder",
                            boundUiState = SessionsUiState(sessions = sessions, loading = false),
                            boundThreads = emptyList(),
                            boundStatuses = emptyMap(),
                            agentBranches = emptyMap(),
                            liveWaiting = emptyMap(),
                            liveRunning = emptyMap(),
                            drafts = emptySet(),
                            dispatchSessions = emptyMap(),
                            dispatchRooms = emptyMap(),
                            calendarAgent = null,
                            attentionFilter = AttentionFilter.All,
                            selectedId = "canon-coder",
                            selectedRunning = false,
                            nowSeconds = 100.0,
                            showActiveOverview = false,
                            reorderingThreads = false,
                            troubles = emptyMap(),
                            failingRoutines = emptyMap(),
                            needsYou = emptyList(),
                            rooms = emptyList(),
                            roomsAvailable = false,
                            unreadRooms = emptySet(),
                            roomsNotice = null,
                            screenStates = emptyMap(),
                            showScreenAction = false,
                            botActions = PreviewBotActions,
                            pageCallbacks = AgentPageCallbacks({}, {}, {}, {}, {}),
                            onToggleAgent = {},
                            onNewChatInAgent = {},
                            onOpenSession = { _, _ -> },
                            onSessionActions = { _, _ -> },
                            sessionMenu = null,
                            swipeRight = { null },
                            swipeLeft = { null },
                            onOpenThread = { _, _ -> },
                            onThreadActions = { _, _ -> },
                            onReorderedThreads = {},
                            onSelectAttentionFilter = {},
                            onLoadMore = {},
                            onRefreshBound = {},
                            onOpenActiveDispatch = {},
                            onOpenActiveBranchSession = { _, _ -> },
                            onOpenRoom = {},
                            onOpenDesktopRoom = {},
                            onNewRoom = {},
                            onRenameRoom = { _, _ -> },
                            onDeleteRoom = {},
                            onDismissRoomsNotice = {},
                            onRetryBots = {},
                            onDismissBotsNotice = {},
                            top = {},
                        )
                    }
                }
            }
        }
        waitForIdle()

        val agentBounds = onNodeWithTag("agent_row_coder").getUnclippedBoundsInRoot()
        val directBounds = onNodeWithTag("agent_direct_coder").getUnclippedBoundsInRoot()
        val pinnedBounds = onNode(hasClickAction() and hasAnyDescendant(hasText("Pinned note")), useUnmergedTree = true).getUnclippedBoundsInRoot()

        val headerToDirectGap = (directBounds.top - agentBounds.bottom).value
        val directToPinnedGap = (pinnedBounds.top - directBounds.bottom).value
        assertTrue(headerToDirectGap >= 4.5f, "expected >= 5dp gap below agent header, got $headerToDirectGap")
        assertTrue(directToPinnedGap >= 1.5f, "expected >= 2dp gap between child rows, got $directToPinnedGap")
    }

    @Test
    fun agentExpandAndCollapseRevealsInSyncWithSiblingRows() = runDesktopComposeUiTest(width = 304, height = 720) {
        val coord = Bot(
            name = "default",
            isDefault = true,
            displayName = "Hermes",
            canonicalSession = BotSession(id = "canon-def", preview = "Ready"),
        )
        val coder = Bot(
            name = "coder",
            displayName = "Coder",
            canonicalSession = BotSession(id = "canon-coder", preview = "Idle"),
        )
        val defaultSessions = (1..4).map { idx ->
            SessionSummary(id = "d-rec-$idx", title = "Default chat $idx", lastActive = 90.0 - idx)
        }
        val coderSessions = (1..3).map { idx ->
            SessionSummary(id = "c-rec-$idx", title = "Coder chat $idx", lastActive = 80.0 - idx)
        }

        setContent {
            var expandedAgents by remember { mutableStateOf<Set<String>>(emptySet()) }
            HermesTheme(ColorScheme.Dark) {
                CompositionLocalProvider(LocalDesktopLayout provides true) {
                    ProvideAppWords {
                        UnifiedAgentSidebar(
                            botsState = BotsUiState(bots = listOf(coord, coder), loading = false),
                            avatars = emptyMap(),
                            coordinatorProfile = "default",
                            launchProfile = "default",
                            expandedAgents = expandedAgents,
                            multiExpand = false,
                            boundAgentName = "default",
                            boundUiState = SessionsUiState(sessions = defaultSessions, loading = false),
                            boundThreads = emptyList(),
                            boundStatuses = emptyMap(),
                            agentBranches = mapOf(
                                "default" to AgentBranchState(sessions = defaultSessions),
                                "coder" to AgentBranchState(sessions = coderSessions),
                            ),
                            liveWaiting = emptyMap(),
                            liveRunning = emptyMap(),
                            drafts = emptySet(),
                            dispatchSessions = emptyMap(),
                            dispatchRooms = emptyMap(),
                            calendarAgent = null,
                            attentionFilter = AttentionFilter.All,
                            selectedId = null,
                            selectedRunning = false,
                            nowSeconds = 100.0,
                            showActiveOverview = false,
                            reorderingThreads = false,
                            troubles = emptyMap(),
                            failingRoutines = emptyMap(),
                            needsYou = emptyList(),
                            rooms = emptyList(),
                            roomsAvailable = false,
                            unreadRooms = emptySet(),
                            roomsNotice = null,
                            screenStates = emptyMap(),
                            showScreenAction = false,
                            botActions = PreviewBotActions,
                            pageCallbacks = AgentPageCallbacks({}, {}, {}, {}, {}),
                            onToggleAgent = { bot ->
                                expandedAgents = if (bot.name in expandedAgents) {
                                    expandedAgents - bot.name
                                } else {
                                    setOf(bot.name)
                                }
                            },
                            onNewChatInAgent = {},
                            onOpenSession = { _, _ -> },
                            onSessionActions = { _, _ -> },
                            sessionMenu = null,
                            swipeRight = { null },
                            swipeLeft = { null },
                            onOpenThread = { _, _ -> },
                            onThreadActions = { _, _ -> },
                            onReorderedThreads = {},
                            onSelectAttentionFilter = {},
                            onLoadMore = {},
                            onRefreshBound = {},
                            onOpenActiveDispatch = {},
                            onOpenActiveBranchSession = { _, _ -> },
                            onOpenRoom = {},
                            onOpenDesktopRoom = {},
                            onNewRoom = {},
                            onRenameRoom = { _, _ -> },
                            onDeleteRoom = {},
                            onDismissRoomsNotice = {},
                            onRetryBots = {},
                            onDismissBotsNotice = {},
                            top = {},
                        )
                    }
                }
            }
        }
        waitForIdle()

        // Initially collapsed: body takes 0dp and direct chat does not exist.
        val collapsedDefaultBody = onNodeWithTag("agent_body_default").getUnclippedBoundsInRoot()
        assertTrue((collapsedDefaultBody.bottom - collapsedDefaultBody.top).value <= 0.5f)
        onNodeWithTag("agent_direct_default").assertDoesNotExist()

        // Expand default agent and inspect frames during the reveal animation.
        mainClock.autoAdvance = false
        onNodeWithTag("agent_row_default").performClick()
        mainClock.advanceTimeByFrame()

        val startBody = onNodeWithTag("agent_body_default").getUnclippedBoundsInRoot()
        val startCoderRow = onNodeWithTag("agent_row_coder").getUnclippedBoundsInRoot()
        val startHeight = (startBody.bottom - startBody.top).value
        val startGap = (startCoderRow.top - startBody.bottom).value
        assertTrue(startGap in 2.0f..4.0f, "sibling row overlapped expanding body at start: gap=$startGap")

        mainClock.advanceTimeBy(100L)
        val midBody = onNodeWithTag("agent_body_default").getUnclippedBoundsInRoot()
        val midCoderRow = onNodeWithTag("agent_row_coder").getUnclippedBoundsInRoot()
        val midHeight = (midBody.bottom - midBody.top).value
        val midGap = (midCoderRow.top - midBody.bottom).value
        assertTrue(midGap in 2.0f..4.0f, "sibling row lagged/overlapped mid-expand: gap=$midGap")

        mainClock.advanceTimeBy(400L)
        val fullBody = onNodeWithTag("agent_body_default").getUnclippedBoundsInRoot()
        val settledCoderRow = onNodeWithTag("agent_row_coder").getUnclippedBoundsInRoot()
        val fullHeight = (fullBody.bottom - fullBody.top).value
        val settledGap = (settledCoderRow.top - fullBody.bottom).value
        assertTrue(fullHeight > 100f, "expected expanded body > 100dp, got $fullHeight")
        assertTrue(startHeight < fullHeight * 0.25f, "body popped in before slide: start=$startHeight full=$fullHeight")
        assertTrue(midHeight > startHeight && midHeight < fullHeight - 5f, "expected intermediate height mid-expand: start=$startHeight mid=$midHeight full=$fullHeight")
        assertTrue(settledGap in 2.0f..4.0f, "unexpected settled gap below expanded body: gap=$settledGap")
        onNodeWithTag("agent_direct_default").assertIsDisplayed()
        onNodeWithText("Default chat 1").assertIsDisplayed()

        // Switch expanded agent in single-expand mode: default shrinks while coder expands without overlap.
        onNodeWithTag("agent_row_coder").performClick()
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeBy(100L)
        val switchDefaultBody = onNodeWithTag("agent_body_default").getUnclippedBoundsInRoot()
        val switchCoderRow = onNodeWithTag("agent_row_coder").getUnclippedBoundsInRoot()
        val switchCoderBody = onNodeWithTag("agent_body_coder").getUnclippedBoundsInRoot()
        val switchDefaultHeight = (switchDefaultBody.bottom - switchDefaultBody.top).value
        val switchCoderHeight = (switchCoderBody.bottom - switchCoderBody.top).value
        val switchGap = (switchCoderRow.top - switchDefaultBody.bottom).value
        assertTrue(switchDefaultHeight > 5f && switchDefaultHeight < fullHeight - 5f, "default did not smoothly shrink on switch: $switchDefaultHeight / $fullHeight")
        assertTrue(switchCoderHeight > 5f, "coder did not start expanding on switch: $switchCoderHeight")
        assertTrue(switchGap in 2.0f..4.0f, "coder row overlapped shrinking default body: gap=$switchGap")

        mainClock.advanceTimeBy(400L)
        val collapsedAfterSwitch = onNodeWithTag("agent_body_default").getUnclippedBoundsInRoot()
        val coderFullBody = onNodeWithTag("agent_body_coder").getUnclippedBoundsInRoot()
        val coderFullHeight = (coderFullBody.bottom - coderFullBody.top).value
        assertTrue((collapsedAfterSwitch.bottom - collapsedAfterSwitch.top).value <= 0.5f)
        onNodeWithTag("agent_direct_default").assertDoesNotExist()
        onNodeWithTag("agent_direct_coder").assertIsDisplayed()
        onNodeWithText("Coder chat 1").assertIsDisplayed()

        // Collapse coder: smoothly shrinks instead of vanishing immediately.
        onNodeWithTag("agent_row_coder").performClick()
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeBy(100L)
        val collapsingCoderBody = onNodeWithTag("agent_body_coder").getUnclippedBoundsInRoot()
        val collapsingCoderHeight = (collapsingCoderBody.bottom - collapsingCoderBody.top).value
        assertTrue(
            collapsingCoderHeight > 5f && collapsingCoderHeight < coderFullHeight - 5f,
            "coder did not smoothly shrink on collapse: $collapsingCoderHeight / $coderFullHeight",
        )

        mainClock.advanceTimeBy(400L)
        val collapsedCoderBody = onNodeWithTag("agent_body_coder").getUnclippedBoundsInRoot()
        assertTrue((collapsedCoderBody.bottom - collapsedCoderBody.top).value <= 0.5f)
        onNodeWithTag("agent_direct_coder").assertDoesNotExist()
    }

    @Test
    fun sliceAgentSessionsKeepsOpenChatAndCompressedLineageWithoutStaleDraftEviction() {
        val bot = Bot(name = "coder", canonicalSession = BotSession(id = "canon-1"))
        val sessions = (1..8).map { i ->
            SessionSummary(
                id = "rec-$i",
                title = "Recent $i",
                lastActive = 900.0 - i,
                lineageIds = if (i == 8) listOf("rec-8-old") else null,
            )
        }
        // 1. Compressed lineage match keeps rec-8 visible when selectedId holds prior id.
        val lineageSlice = sliceAgentSessions(
            bot = bot,
            threads = emptyList(),
            allRows = sessions,
            dispatchSessions = emptyMap(),
            calendarAgent = null,
            statuses = emptyMap(),
            drafts = setOf("rec-5", "rec-6", "rec-7"),
            selectedId = "rec-8-old",
            attentionFilter = AttentionFilter.All,
            recentExpanded = false,
        )
        assertTrue(lineageSlice.shownRecent.any { it.id == "rec-8" })
        // Stale drafts (rec-5..rec-7) must NOT steal top recent slots from rec-1..rec-3.
        assertEquals(listOf("rec-1", "rec-2", "rec-3", "rec-8"), lineageSlice.shownRecent.map { it.id })

        // 2. While a workspace page (Dispatch/Inbox) overlays the chat (selectedId = null), openChatId keeps working chat visible.
        val overlaySlice = sliceAgentSessions(
            bot = bot,
            threads = emptyList(),
            allRows = sessions,
            dispatchSessions = emptyMap(),
            calendarAgent = null,
            statuses = emptyMap(),
            drafts = setOf("rec-5", "rec-6"),
            selectedId = null,
            attentionFilter = AttentionFilter.All,
            recentExpanded = false,
            openChatId = "rec-7",
        )
        assertTrue(overlaySlice.shownRecent.any { it.id == "rec-7" })
        assertEquals(listOf("rec-1", "rec-2", "rec-3", "rec-7"), overlaySlice.shownRecent.map { it.id })
    }

    @Test
    fun activeAttentionRetainerClearsOnOpenExpiresAfterTtlCapsAtThreeAndSupportsDismiss() {
        var nowMs = 10_000L
        val retainer = ActiveAttentionRetainer(maxRetained = 3, doneTtlMillis = 300_000L, clockMillis = { nowMs })
        val bot = Bot(name = "coder", displayName = "Coder", canonicalSession = BotSession(id = "c-coder"))
        fun runningTask(id: String) = ActiveAttentionItem.Dispatch(
            entry = DispatchSessionEntry(id, "t-$id", "Task $id", profile = "coder"),
            bot = bot,
            waiting = null,
            running = true,
        )

        // 1. Running while user is on another session -> finishes -> retained as completed.
        val step1 = retainer.reconcile(listOf(runningTask("d-1")), viewedSessionId = "other-1")
        assertEquals(1, step1.size)
        assertFalse(step1.first().isCompletedItem)

        val step2 = retainer.reconcile(emptyList(), viewedSessionId = "other-1")
        assertEquals(1, step2.size)
        assertTrue(step2.first().isCompletedItem)
        assertEquals("dispatch:d-1", step2.first().key)

        // 2. Switching to another unrelated session keeps unseen item.
        val step3 = retainer.reconcile(emptyList(), viewedSessionId = "other-2")
        assertEquals(1, step3.size)

        // 3. Opening the finished session clears the Done card immediately.
        val step4 = retainer.reconcile(emptyList(), viewedSessionId = "d-1")
        assertTrue(step4.isEmpty())

        // 4. Task that finishes while user is already viewing it is NEVER retained as Done.
        retainer.reconcile(listOf(runningTask("d-2")), viewedSessionId = "other-1")
        val step5 = retainer.reconcile(emptyList(), viewedSessionId = "d-2")
        assertTrue(step5.isEmpty())

        // 5. Manual dismiss clears a retained Done card immediately.
        retainer.reconcile(listOf(runningTask("d-3")), viewedSessionId = "other-1")
        assertEquals(listOf("dispatch:d-3"), retainer.reconcile(emptyList(), viewedSessionId = "other-1").map { it.key })
        retainer.dismiss("dispatch:d-3")
        assertTrue(retainer.reconcile(emptyList(), viewedSessionId = "other-1").isEmpty())

        // 6. Cap at 3 retained Done items (oldest evicted first) and auto-expire after 5 min TTL.
        listOf("a", "b", "c", "d").forEach { id ->
            retainer.reconcile(listOf(runningTask(id)), viewedSessionId = "other-1")
            retainer.reconcile(emptyList(), viewedSessionId = "other-1")
            nowMs += 1_000L
        }
        val capped = retainer.reconcile(emptyList(), viewedSessionId = "other-1")
        assertEquals(listOf("dispatch:b", "dispatch:c", "dispatch:d"), capped.map { it.key })

        nowMs += 300_000L
        assertTrue(retainer.reconcile(emptyList(), viewedSessionId = "other-1").isEmpty())
    }

    @Test
    fun activeAttentionRetainerDoesNotFalselyMarkStillRunningOrSupersededItemsDone() {
        val retainer = ActiveAttentionRetainer()
        val bot = Bot(name = "coder", displayName = "Coder", canonicalSession = BotSession(id = "c-coder"))

        // 1. BotWorking transitioning to BotNeedsYou must NOT leave a phantom "Done" row alongside NeedsYou.
        val botWorking = ActiveAttentionItem.BotWorking(bot, sessionId = "c-coder")
        retainer.reconcile(listOf(botWorking), viewedSessionId = "other")
        val botNeedsYou = ActiveAttentionItem.BotNeedsYou(NeedsYou.Answer(bot, Waiting.Approval))
        val afterNeedsYou = retainer.reconcile(listOf(botNeedsYou), viewedSessionId = "other")
        assertEquals(listOf("needs:coder"), afterNeedsYou.map { it.key })
        assertTrue(afterNeedsYou.none { it.isCompletedItem })

        // 2. BranchSession temporarily absent from liveItems (e.g. reload/pagination) while still in liveRunning
        //    stays running instead of flipping to "Done".
        val branch = ActiveAttentionItem.BranchSession(
            agentName = "coder",
            bot = bot,
            session = SessionSummary(id = "s-2", title = "Long task", lineageIds = listOf("s-1")),
            waiting = null,
            running = true,
        )
        retainer.reconcile(listOf(branch), viewedSessionId = "other", liveRunning = mapOf("s-2" to true))
        val whileStillLive = retainer.reconcile(emptyList(), viewedSessionId = "other", liveRunning = mapOf("s-2" to true))
        assertEquals(1, whileStillLive.size)
        assertFalse(whileStillLive.first().isCompletedItem)
        assertTrue(whileStillLive.first().isRunningItem)

        // 3. Disconnected/reconnecting socket must NOT mark tracked running items "Done".
        val whileDisconnected = retainer.reconcile(emptyList(), viewedSessionId = "other", liveRunning = emptyMap(), connected = false)
        assertTrue(whileDisconnected.none { it.isCompletedItem })

        // 4. BranchSession promoted to Dispatch (same session id, different key) must NOT leave a phantom "Done" row.
        val promotedDispatch = ActiveAttentionItem.Dispatch(
            entry = DispatchSessionEntry("s-2", "t-9", "Long task", profile = "coder"),
            bot = bot,
            waiting = null,
            running = true,
        )
        val afterPromotion = retainer.reconcile(listOf(promotedDispatch), viewedSessionId = "other", liveRunning = mapOf("s-2" to true))
        assertEquals(listOf("dispatch:s-2"), afterPromotion.map { it.key })
        assertTrue(afterPromotion.none { it.isCompletedItem })

        // 5. Once genuinely finished while connected, transitions to "Done"; if it starts running again via liveRunning,
        //    the stale "Done" entry is immediately cleared.
        val finished = retainer.reconcile(emptyList(), viewedSessionId = "other", liveRunning = mapOf("s-2" to false), connected = true)
        assertEquals(1, finished.size)
        assertTrue(finished.first().isCompletedItem)

        val resumed = retainer.reconcile(emptyList(), viewedSessionId = "s-2", liveRunning = mapOf("s-2" to true), connected = true)
        assertTrue(resumed.none { it.isCompletedItem })
    }

    @Test
    fun buildActiveAttentionItemsKeepsLongWorkerAndCompressedDispatchRunning() {
        val coder = Bot(
            name = "coder",
            displayName = "Coder",
            canonicalSession = BotSession(id = "c-coder"),
            // Heartbeat is older than 120s window, but liveRunning confirms worker is still active.
            workerSession = BotSession(id = "w-long", lastActive = 100.0, title = "Long worker"),
        )
        val dispatch = mapOf(
            "d-old" to DispatchSessionEntry("d-old", "t-1", "Compressed task", profile = "coder"),
        )
        val branches = mapOf(
            "coder" to AgentBranchState(
                sessions = listOf(
                    SessionSummary(id = "d-new", title = "Compressed task", lineageIds = listOf("d-old")),
                ),
            ),
        )
        val items = buildActiveAttentionItems(
            bots = listOf(coder),
            needsYou = emptyList(),
            dispatchSessions = dispatch,
            dispatchRooms = emptyMap(),
            rooms = emptyList(),
            desktopRooms = emptyList(),
            unreadRooms = emptySet(),
            liveWaiting = emptyMap(),
            liveRunning = mapOf("w-long" to true, "d-new" to true),
            agentBranches = branches,
            nowSeconds = 500.0,
            launchProfile = "default",
        )
        assertEquals(listOf("dispatch:d-old", "working:coder"), items.map { it.key })
        assertTrue(items.all { it.isRunningItem })
    }

    @Test
    fun buildActiveAttentionItemsSurfacesUnreadDirectPulseDispatchAndBranchSessions() {
        val defaultBot = Bot(
            name = "default",
            isDefault = true,
            displayName = "Hermes",
            canonicalSession = BotSession(id = "c-def", lastActive = 1_200.0, title = "Bot Chat"),
        )
        val coder = Bot(
            name = "coder",
            displayName = "Coder",
            canonicalSession = BotSession(id = "c-coder", lastActive = 900.0),
        )
        val ops = Bot(
            name = "ops",
            displayName = "Ops",
            canonicalSession = BotSession(id = "c-ops", lastActive = 800.0),
        )
        val dispatchSessions = mapOf(
            "d-unread" to DispatchSessionEntry("d-unread", "t-1", "Ship fix", profile = "coder"),
            "d-viewed" to DispatchSessionEntry("d-viewed", "t-2", "Open task", profile = "coder"),
        )
        val branches = mapOf(
            "coder" to AgentBranchState(
                sessions = listOf(
                    SessionSummary(id = "d-unread", title = "Ship fix", lastActive = 1_150.0, unread = true),
                    SessionSummary(id = "d-viewed", title = "Open task", lastActive = 1_160.0, unread = true),
                    SessionSummary(id = "c-coder", title = "Bot Chat", lastActive = 900.0, unread = true),
                    SessionSummary(id = "b-unread", title = "Follow-up thread", lastActive = 1_100.0, unread = true),
                    SessionSummary(id = "b-arch", title = "Old archived", lastActive = 1_300.0, unread = true, archived = true),
                    SessionSummary(id = "cron_output:j1:latest", title = "Cron log", lastActive = 1_350.0, unread = true),
                ),
            ),
            "ops" to AgentBranchState(
                sessions = listOf(
                    SessionSummary(id = "ops-unread", title = "Server check", lastActive = 1_050.0, unread = true),
                ),
            ),
        )
        val boundSessions = listOf(
            SessionSummary(id = "def-chat", title = "Design review", lastActive = 1_180.0),
            SessionSummary(id = "def-read", title = "Already read", lastActive = 1_250.0),
        )

        val items = buildActiveAttentionItems(
            bots = listOf(defaultBot, coder, ops),
            needsYou = emptyList(),
            dispatchSessions = dispatchSessions,
            dispatchRooms = emptyMap(),
            rooms = emptyList(),
            desktopRooms = emptyList(),
            unreadRooms = emptySet(),
            liveWaiting = emptyMap(),
            liveRunning = emptyMap(),
            agentBranches = branches,
            nowSeconds = 1_400.0,
            launchProfile = "default",
            viewedSessionId = "d-viewed",
            unreadBots = setOf("default"),
            boundAgentName = "default",
            boundSessions = boundSessions,
            boundStatuses = mapOf("def-chat" to RowStatus(unread = true)),
        )

        // Sorted newest-first across unread Direct (Proactive Pulse), bound unread chat, unread Dispatch, and sibling branches;
        // excludes viewed, archived, cron_output, read sessions, and avoids duplicating canonical Bot Chat as a BranchSession.
        assertEquals(
            listOf(
                "working:default",
                "branch:default:def-chat",
                "dispatch:d-unread",
                "branch:coder:b-unread",
                "branch:ops:ops-unread",
            ),
            items.map { it.key },
        )
        assertTrue(items.all { it.isCompletedItem && it.isDismissible })
        val pulseDirect = items.first() as ActiveAttentionItem.BotWorking
        assertTrue(pulseDirect.isCanonical)
        assertTrue(pulseDirect.unreadReply)
        assertEquals("c-def", pulseDirect.sessionId)
    }

    @Test
    fun activeAttentionRetainerDefaultsNeverExpireAndHideOnlyUntilNewActivity() {
        var nowMs = 10_000L
        val retainer = ActiveAttentionRetainer(clockMillis = { nowMs })
        val defaultBot = Bot(
            name = "default",
            isDefault = true,
            displayName = "Hermes",
            canonicalSession = BotSession(id = "c-def", lastActive = 500.0),
        )
        fun runningTask(id: String) = ActiveAttentionItem.Dispatch(
            entry = DispatchSessionEntry(id, "t-$id", "Task $id", profile = "default"),
            bot = defaultBot,
            waiting = null,
            running = true,
            activityAt = 400.0,
        )

        // 1. Default retainer retains more than 3 completed runs and does not expire them after hours.
        listOf("1", "2", "3", "4", "5").forEach { id ->
            retainer.reconcile(listOf(runningTask(id)), viewedSessionId = "other")
            retainer.reconcile(emptyList(), viewedSessionId = "other")
            nowMs += 1_000L
        }
        nowMs += 2 * 3_600_000L
        val afterHours = retainer.reconcile(emptyList(), viewedSessionId = "other")
        assertEquals(
            listOf("dispatch:1", "dispatch:2", "dispatch:3", "dispatch:4", "dispatch:5"),
            afterHours.map { it.key },
        )

        // 2. Dismiss hides an unread Direct/Pulse item at its current activityAt without marking read,
        //    and automatically resurfaces when a newer reply arrives.
        val pulse1 = ActiveAttentionItem.BotWorking(
            bot = defaultBot,
            sessionId = "c-def",
            completed = true,
            isCanonical = true,
            unreadReply = true,
            activityAt = 500.0,
        )
        assertTrue(retainer.reconcile(listOf(pulse1), viewedSessionId = "other").any { it.key == "working:default" })
        retainer.dismiss(pulse1)
        assertTrue(retainer.reconcile(listOf(pulse1), viewedSessionId = "other").none { it.key == "working:default" })

        val pulse2 = pulse1.copy(activityAt = 560.0)
        assertTrue(retainer.reconcile(listOf(pulse2), viewedSessionId = "other").any { it.key == "working:default" })

        // 3. Opening an unread branch session suppresses stale cached unread rows after switching away until newer activity arrives.
        val branchUnread = ActiveAttentionItem.BranchSession(
            agentName = "ops",
            bot = null,
            session = SessionSummary(id = "ops-1", title = "Ops check", lastActive = 700.0, unread = true),
            waiting = null,
            running = false,
            completed = true,
            unreadReply = true,
        )
        assertTrue(retainer.reconcile(listOf(branchUnread), viewedSessionId = "other").any { it.key == "branch:ops:ops-1" })
        // User clicks into ops-1 (excluded from liveItems because viewed), then switches to other-2 while branch cache is still stale.
        retainer.reconcile(emptyList(), viewedSessionId = "ops-1")
        assertTrue(retainer.reconcile(listOf(branchUnread), viewedSessionId = "other-2").none { it.key == "branch:ops:ops-1" })
        // A newer turn arrives on ops-1 -> resurfaces.
        val branchNewer = branchUnread.copy(session = branchUnread.session.copy(lastActive = 760.0))
        assertTrue(retainer.reconcile(listOf(branchNewer), viewedSessionId = "other-2").any { it.key == "branch:ops:ops-1" })
    }

    @Test
    fun knowledgeUsesFullWidthMainPageLayoutOnDesktop() {
        assertTrue(isFullWidthMainPage("knowledge"))
        assertTrue(isWideMainPage("knowledge"))
        assertTrue(isFullWidthMainPage("tasks"))
        assertTrue(isFullWidthMainPage("calendar"))
        assertFalse(isFullWidthMainPage("inbox"))
        assertTrue(isWideMainPage("inbox"))
        assertTrue(isWideMainPage("scheduled"))
        assertTrue(isWideMainPage("config:default"))
        assertTrue(isWideMainPage("routines:ops"))
        assertFalse(isFullWidthMainPage("insights:default"))
        assertFalse(isWideMainPage("insights:default"))
        assertFalse(isFullWidthMainPage(null))
    }

    @Test
    fun desktopSidebarAlignsSearchNavGridAndActiveCardWithCleanSearchGap() = runDesktopComposeUiTest(width = 304, height = 600) {
        val defaultBot = Bot(
            name = "default",
            isDefault = true,
            displayName = "Hermes",
            canonicalSession = BotSession(id = "c-def", title = "Direct", lastActive = 100.0),
        )
        setContent {
            HermesTheme(ColorScheme.Light) {
                CompositionLocalProvider(LocalDesktopLayout provides true) {
                    ProvideAppWords {
                        BotsSidebarSample(
                            state = BotsUiState(bots = listOf(defaultBot), loading = false),
                            userLabel = "tester",
                            nowSeconds = 200.0,
                            needsYou = listOf(NeedsYou.Answer(defaultBot, Waiting.Approval)),
                        )
                    }
                }
            }
        }
        waitForIdle()

        val searchPill = onNode(hasClickAction() and hasAnyDescendant(hasText("Search chats")), useUnmergedTree = true).getUnclippedBoundsInRoot()
        val inboxTile = onNode(hasClickAction() and hasAnyDescendant(hasText("Inbox")), useUnmergedTree = true).getUnclippedBoundsInRoot()
        val dispatchTile = onNode(hasClickAction() and hasAnyDescendant(hasText("Dispatch")), useUnmergedTree = true).getUnclippedBoundsInRoot()
        val calendarTile = onNode(hasClickAction() and hasAnyDescendant(hasText("Calendar")), useUnmergedTree = true).getUnclippedBoundsInRoot()
        val activeCard = onNodeWithTag("active_item_needs:default").getUnclippedBoundsInRoot()

        val searchToNavGap = (inboxTile.top - searchPill.bottom).value
        val navRowGap = (calendarTile.top - inboxTile.bottom).value
        assertTrue(searchToNavGap >= 8f, "Expected >= 8dp below search pill, got $searchToNavGap")
        assertTrue(searchToNavGap > navRowGap, "Expected search->nav gap ($searchToNavGap) > intra-grid row gap ($navRowGap)")

        assertTrue(kotlin.math.abs(searchPill.left.value - inboxTile.left.value) < 1f, "searchLeft=${searchPill.left}, inboxLeft=${inboxTile.left}")
        assertTrue(kotlin.math.abs(searchPill.right.value - dispatchTile.right.value) < 1f, "searchRight=${searchPill.right}, dispatchRight=${dispatchTile.right}")
        assertTrue(kotlin.math.abs(activeCard.left.value - inboxTile.left.value) < 1f, "activeLeft=${activeCard.left}, inboxLeft=${inboxTile.left}")
        assertTrue(kotlin.math.abs(activeCard.right.value - dispatchTile.right.value) < 1f, "activeRight=${activeCard.right}, dispatchRight=${dispatchTile.right}")
    }
}
