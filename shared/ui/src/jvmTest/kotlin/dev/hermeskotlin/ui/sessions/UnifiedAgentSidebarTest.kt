package dev.hermeskotlin.ui.sessions

import androidx.compose.runtime.CompositionLocalProvider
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
import dev.hermeskotlin.core.rooms.Room
import dev.hermeskotlin.core.rooms.RoomMember
import dev.hermeskotlin.core.sessions.SessionSummary
import dev.hermeskotlin.core.tasks.DirectusTask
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
        val researcher = Bot(
            name = "research",
            displayName = "Researcher",
            canonicalSession = BotSession(id = "c-res"),
        )
        val dispatchSessions = mapOf(
            "d-wait" to DispatchSessionEntry("d-wait", "t-1", "Approve migration", profile = "research"),
            "d-run" to DispatchSessionEntry("d-run", "t-2", "Refactor sidebar", profile = "coder"),
        )
        val room = Room(
            roomId = "room-1",
            name = "Review Room",
            members = listOf(RoomMember("m1", profile = "default", displayName = "Hermes")),
        )
        val dispatchRooms = mapOf("room-1" to DispatchRoomEntry("room-1", "t-2", "Refactor sidebar"))

        val items = buildActiveAttentionItems(
            bots = listOf(coord, coder, researcher),
            needsYou = listOf(NeedsYou.Answer(coord, Waiting.Question)),
            dispatchSessions = dispatchSessions,
            dispatchRooms = dispatchRooms,
            rooms = listOf(room),
            desktopRooms = emptyList(),
            unreadRooms = setOf("room-1"),
            liveWaiting = mapOf("d-wait" to Waiting.Approval, "c-def" to Waiting.Question),
            liveRunning = mapOf("d-run" to true),
            agentBranches = emptyMap(),
            nowSeconds = 1000.0,
            launchProfile = "default",
        )

        // Waiting Dispatch -> NeedsYou Bot -> Running Dispatch -> Working Bot -> Unread Dispatch Room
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
            "d-1" to DispatchSessionEntry("d-1", "task-1", "Deploy sidebar", DirectusTask.STATUS_IN_PROGRESS, profile = "coder"),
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
        var openedPrimaryBot: String? = null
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
                            selectedId = "d-1",
                            selectedRunning = true,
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
                            onOpenPrimaryDirect = { openedPrimaryBot = it.name },
                            top = {},
                        )
                    }
                }
            }
        }
        waitForIdle()

        // Pinned primary hub sits above Active & needs you; specialist agents sit below it.
        onNodeWithText("ACTIVE & NEEDS YOU").assertIsDisplayed()
        onNodeWithText("SPECIALIST AGENTS").assertIsDisplayed()
        onNodeWithText("Coordinator").assertIsDisplayed()
        onNodeWithText("Direct chat").assertIsDisplayed()
        val primaryTop = onNodeWithTag("primary_hub_row_default").getUnclippedBoundsInRoot().top.value
        val activeTop = onNodeWithText("ACTIVE & NEEDS YOU").getUnclippedBoundsInRoot().top.value
        val specialistTop = onNodeWithTag("agent_row_coder").getUnclippedBoundsInRoot().top.value
        assertTrue(primaryTop < activeTop, "expected primary hub ($primaryTop) above ACTIVE & NEEDS YOU ($activeTop)")
        assertTrue(activeTop < specialistTop, "expected ACTIVE & NEEDS YOU ($activeTop) above specialist ($specialistTop)")
        onNodeWithText("Working on UI").assertDoesNotExist()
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
        list.performScrollToKey("agent:coder:recent:r-6")
        onNodeWithText("Recent chat 6").assertIsDisplayed()
        list.performScrollToKey("room:room-1")
        onNodeWithText("Architecture Room").assertIsDisplayed()

        // Primary hub opens direct chat on body click, toggles child chats on chevron, + starts new chat
        list.performScrollToKey("agent:default")
        onNodeWithTag("primary_hub_row_default").performClick()
        assertEquals("default", openedPrimaryBot)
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
    fun activeAttentionRetainerKeepsFinishedTaskUntilViewedAndLeft() {
        val retainer = ActiveAttentionRetainer()
        val bot = Bot(name = "coder", displayName = "Coder", canonicalSession = BotSession(id = "c-coder"))
        val runningTask = ActiveAttentionItem.Dispatch(
            entry = DispatchSessionEntry("d-run", "t-1", "Build pipeline", profile = "coder"),
            bot = bot,
            waiting = null,
            running = true,
        )

        // 1. Running while user is on another session.
        val step1 = retainer.reconcile(listOf(runningTask), viewedSessionId = "other-1")
        assertEquals(1, step1.size)
        assertFalse(step1.first().isCompletedItem)

        // 2. Finishes in background: retained as completed & unseen.
        val step2 = retainer.reconcile(emptyList(), viewedSessionId = "other-1")
        assertEquals(1, step2.size)
        assertTrue(step2.first().isCompletedItem)
        assertEquals("dispatch:d-run", step2.first().key)

        // 3. Switching to yet another session does NOT dismiss unseen item.
        val step3 = retainer.reconcile(emptyList(), viewedSessionId = "other-2")
        assertEquals(1, step3.size)
        assertTrue(step3.first().isCompletedItem)

        // 4. User clicks/opens the finished session: marked seen, stays visible while viewing it.
        val step4 = retainer.reconcile(emptyList(), viewedSessionId = "d-run")
        assertEquals(1, step4.size)
        assertTrue(step4.first().isCompletedItem)

        // 5. User navigates away to another session: now dismissed.
        val step5 = retainer.reconcile(emptyList(), viewedSessionId = "other-3")
        assertTrue(step5.isEmpty())

        // 6. Task that finishes while user is already viewing it stays until user leaves.
        retainer.reconcile(listOf(runningTask), viewedSessionId = "d-run")
        val step6Done = retainer.reconcile(emptyList(), viewedSessionId = "d-run")
        assertEquals(1, step6Done.size)
        assertTrue(step6Done.first().isCompletedItem)
        val step6Left = retainer.reconcile(emptyList(), viewedSessionId = null)
        assertTrue(step6Left.isEmpty())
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
}
