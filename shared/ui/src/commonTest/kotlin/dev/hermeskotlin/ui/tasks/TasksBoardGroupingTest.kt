package dev.hermeskotlin.ui.tasks

import dev.hermeskotlin.core.tasks.TaskProject
import dev.hermeskotlin.core.tasks.ProjectTaskStats
import dev.hermeskotlin.core.tasks.Task
import dev.hermeskotlin.core.tasks.EisenhowerQuadrant
import dev.hermeskotlin.core.tasks.MatrixLevel
import dev.hermeskotlin.core.tasks.TaskChannel
import dev.hermeskotlin.core.tasks.TaskContext
import dev.hermeskotlin.core.tasks.TaskReplyStatus
import dev.hermeskotlin.ui.components.TimeWords
import dev.hermeskotlin.ui.components.localMoment
import dev.hermeskotlin.ui.components.messageTime
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class TasksBoardGroupingTest {

    private val today = epochDayFromCivilIso("2026-11-18")!!

    private fun task(
        id: String,
        title: String = id,
        status: String = Task.STATUS_TODO,
        priority: String = "medium",
        dueDate: String? = null,
        parentId: String? = null,
        projectId: String? = "p1",
        agentState: String = TaskContext.STATE_IDLE,
        impact: String? = null,
        urgency: String? = null,
        channels: List<TaskChannel> = emptyList(),
        replyStatus: TaskReplyStatus? = null,
        assignedBots: List<String> = emptyList(),
    ) = Task(
        id = id,
        title = title,
        status = status,
        priority = priority,
        dueDate = dueDate,
        parentId = parentId,
        context = TaskContext(
            taskId = id,
            projectId = projectId,
            assignedBots = assignedBots,
            agentState = agentState,
            channels = channels,
            impact = impact,
            urgency = urgency,
        ),
        replyStatus = replyStatus,
    )

    @Test
    fun overdueDaysRespectsDoneStatusAndIsoFormats() {
        val late = task("t1", dueDate = "2026-11-15T18:00:00")
        val dueToday = task("t2", dueDate = "2026-11-18")
        val doneLate = task("t3", status = Task.STATUS_DONE, dueDate = "2026-11-10T10:00:00")
        val upcoming = task("t4", dueDate = "2026-11-20T17:00:00")

        assertEquals(3, taskOverdueDays(late, today))
        assertEquals(0, taskOverdueDays(dueToday, today))
        assertEquals(0, taskOverdueDays(doneLate, today))
        assertEquals(0, taskOverdueDays(upcoming, today))
        assertNull(parseDueEpochDay(null))
        assertNull(parseDueEpochDay("not-a-date"))
    }

    @Test
    fun matrixAutoBoostsUnplacedUrgencyNearDueDateWhileRespectingExplicitPlacement() {
        val unplacedFuture = task("future", priority = "medium", dueDate = "2026-11-28")
        val unplacedDueTomorrow = task("tomorrow", priority = "high", dueDate = "2026-11-19")
        val unplacedDueInTwoDays = task("two-days", priority = "low", dueDate = "2026-11-20")
        val explicitlyMovedToLater = task("moved-later", priority = "low", impact = "low", urgency = "low", dueDate = "2026-11-15")
        val explicitlyMovedToSchedule = task("moved-sched", priority = "high", impact = "high", urgency = "medium", dueDate = "2026-11-19")

        val pFuture = resolveTaskMatrix(unplacedFuture, today)
        assertEquals(MatrixLevel.MEDIUM, pFuture.impact)
        assertEquals(MatrixLevel.MEDIUM, pFuture.rawUrgency)
        assertEquals(MatrixLevel.MEDIUM, pFuture.effectiveUrgency)
        assertFalse(pFuture.boostedByDue)
        assertEquals(EisenhowerQuadrant.LATER, pFuture.quadrant)

        val pTomorrow = resolveTaskMatrix(unplacedDueTomorrow, today)
        assertEquals(MatrixLevel.MEDIUM, pTomorrow.rawUrgency)
        assertEquals(MatrixLevel.HIGH, pTomorrow.effectiveUrgency)
        assertTrue(pTomorrow.boostedByDue)
        assertEquals(EisenhowerQuadrant.DO_NOW, pTomorrow.quadrant)

        val pTwoDays = resolveTaskMatrix(unplacedDueInTwoDays, today)
        assertEquals(MatrixLevel.LOW, pTwoDays.rawUrgency)
        assertEquals(MatrixLevel.MEDIUM, pTwoDays.effectiveUrgency)
        assertTrue(pTwoDays.boostedByDue)
        assertEquals(EisenhowerQuadrant.LATER, pTwoDays.quadrant)

        val pLater = resolveTaskMatrix(explicitlyMovedToLater, today)
        assertEquals(MatrixLevel.LOW, pLater.effectiveUrgency)
        assertFalse(pLater.boostedByDue)
        assertEquals(EisenhowerQuadrant.LATER, pLater.quadrant)

        val pSched = resolveTaskMatrix(explicitlyMovedToSchedule, today)
        assertEquals(MatrixLevel.MEDIUM, pSched.effectiveUrgency)
        assertFalse(pSched.boostedByDue)
        assertEquals(EisenhowerQuadrant.SCHEDULE, pSched.quadrant)
    }

    @Test
    fun attentionSplitFocusesOnHighPriorityExcludingUnrelatedPlansAndReplies() {
        val unreadReply = task(
            "reply-unread",
            priority = "low",
            replyStatus = TaskReplyStatus(hasUnreadReply = true, awaitingReply = true, lastReplyAt = 2000.0),
        )
        val planReadyLow = task(
            "plan-low",
            priority = "low",
            agentState = TaskContext.STATE_NEEDS_YOU,
            replyStatus = TaskReplyStatus(hasUnreadReply = false, awaitingReply = true, lastReplyAt = 1800.0),
        )
        val doNowNoPlan = task("do-now", impact = "high", urgency = "high")
        val highOnTime = task("high-ok", impact = "high", urgency = "low", dueDate = "2026-11-25")
        val blocked = task("blocked", status = Task.STATUS_BLOCKED)
        val overdueTasks = (1..6).map { idx ->
            task("late-$idx", dueDate = "2026-11-1${idx}T12:00:00")
        }

        val all = listOf(highOnTime, planReadyLow, unreadReply, doNowNoPlan, blocked) + overdueTasks
        val badges = all.associate { it.id to resolveTaskReplyBadge(it) }

        assertEquals(TaskReplyBadge.UNREAD, badges["reply-unread"])
        assertEquals(TaskReplyBadge.NONE, badges["plan-low"])

        val split = buildAttentionSplit(
            tasks = all,
            todayEpochDay = today,
            replyBadges = badges,
            priorityLimit = 6,
        )

        assertEquals(6, split.highPriority.size)
        assertEquals("do-now", split.highPriority.first().id)
        assertEquals(2, split.extraHighPriorityCount)
        assertFalse(split.highPriority.any { it.id == "high-ok" || it.id == "reply-unread" || it.id == "plan-low" })
    }

    @Test
    fun replyBadgeTracksUnreadAndReTriggersWhenNewerReplyArrives() {
        val roomTask = task(
            "r1",
            channels = listOf(TaskChannel(type = TaskChannel.TYPE_ROOM, id = "room-1", label = "Room")),
            replyStatus = TaskReplyStatus(
                hasUnreadReply = false,
                awaitingReply = true,
                lastReplyChannelId = "room-1",
                lastReplyChannelType = TaskChannel.TYPE_ROOM,
                latestRoomSeq = 9,
                lastReplyAt = 2000.0,
            ),
        )
        // Even with no prior seen-seq entry on client, a room with seq > 0 shows Unread.
        assertEquals(TaskReplyBadge.UNREAD, resolveTaskReplyBadge(roomTask, seenRoomSeqs = emptyMap()))
        assertEquals(TaskReplyBadge.UNREAD, resolveTaskReplyBadge(roomTask, seenRoomSeqs = mapOf("room-1" to 5)))
        // Local read watermark suppresses the currently seen reply, then clears as soon as room seq advances or newer reply arrives.
        assertEquals(
            TaskReplyBadge.NONE,
            resolveTaskReplyBadge(roomTask, seenRoomSeqs = mapOf("room-1" to 5), localReadAtByTaskId = mapOf("r1" to 2000.0)),
        )
        assertEquals(
            TaskReplyBadge.UNREAD,
            resolveTaskReplyBadge(
                roomTask.copy(replyStatus = roomTask.replyStatus?.copy(latestRoomSeq = 10, lastReplyAt = 2010.0)),
                seenRoomSeqs = mapOf("room-1" to 5),
                localReadAtByTaskId = mapOf("r1" to 2000.0),
            ),
        )
        assertEquals(TaskReplyBadge.NONE, resolveTaskReplyBadge(roomTask, seenRoomSeqs = mapOf("room-1" to 9)))
    }

    @Test
    fun masonryBalancesShortProjectsBesideTallProject() {
        val alpha = TaskProject(id = "alpha", name = "Alpha", sort = 1)
        val beta = TaskProject(id = "beta", name = "Beta", sort = 2)
        val gamma = TaskProject(id = "gamma", name = "Gamma", sort = 3)

        val buckets = listOf(
            ProjectBucket("alpha", alpha, (1..21).map { task("a-$it", projectId = "alpha") }),
            ProjectBucket("beta", beta, (1..3).map { task("b-$it", projectId = "beta") }),
            ProjectBucket("gamma", gamma, (1..2).map { task("g-$it", projectId = "gamma") }),
        )

        val (left, right) = distributeBentoMasonry(buckets, expandedProjectIds = emptySet(), previewLimit = 5)

        assertEquals(listOf("alpha"), left.map { it.key })
        assertEquals(listOf("beta", "gamma"), right.map { it.key })
    }

    @Test
    fun workstreamGroupsPromoteSubParentsWithoutDuplicatingOrDroppingTasks() {
        val macroRoot = task("root", title = "Core rollout")
        val packParent = task("wg-pack", title = "Packaging stream", parentId = "root")
        val packChild1 = task("pack-1", parentId = "wg-pack")
        val packChild2 = task("pack-2", parentId = "wg-pack")
        val bomLeaf = task("bom-1", parentId = "root", status = Task.STATUS_BLOCKED)
        val standalone = task("solo", parentId = null)

        val groups = buildWorkstreamGroups(
            tasks = listOf(macroRoot, packParent, packChild1, packChild2, bomLeaf, standalone),
            todayEpochDay = today,
            standaloneTitle = "Standalone",
        )

        val allIds = groups.flatMap { g -> g.tasks.map { it.id } }
        assertEquals(6, allIds.size)
        assertEquals(6, allIds.toSet().size)

        val packGroup = groups.first { it.key == "wg-pack" }
        assertEquals(setOf("wg-pack", "pack-1", "pack-2"), packGroup.tasks.map { it.id }.toSet())

        val rootGroup = groups.first { it.key == "root" }
        assertEquals(setOf("root", "bom-1"), rootGroup.tasks.map { it.id }.toSet())
        assertEquals(1, rootGroup.alertCount)

        assertEquals(STANDALONE_WORKSTREAM_KEY, groups.last().key)
        assertEquals(listOf("solo"), groups.last().tasks.map { it.id })
        assertTrue(groups.first().alertCount >= groups[1].alertCount)
    }

    @Test
    fun isTaskActivelyRunningUsesLiveSessionsAndSuppressesStaleRunningState() {
        val idleWithSession = task(
            id = "t-live",
            agentState = TaskContext.STATE_IDLE,
            channels = listOf(TaskChannel(type = TaskChannel.TYPE_SESSION, id = "sess-live", label = "Session")),
        )
        val staleRunningTask = task(
            id = "t-stale",
            agentState = TaskContext.STATE_RUNNING,
            channels = listOf(TaskChannel(type = TaskChannel.TYPE_SESSION, id = "sess-done", label = "Session")),
        )
        val doneTask = task(
            id = "t-done",
            status = Task.STATUS_DONE,
            agentState = TaskContext.STATE_RUNNING,
            channels = listOf(TaskChannel(type = TaskChannel.TYPE_SESSION, id = "sess-live", label = "Session")),
        )

        assertTrue(isTaskActivelyRunning(idleWithSession, runningSessionIds = setOf("sess-live")))
        assertFalse(isTaskActivelyRunning(idleWithSession))

        assertTrue(isTaskActivelyRunning(staleRunningTask))
        assertFalse(
            isTaskActivelyRunning(
                staleRunningTask,
                clearedStaleRunningTaskIds = setOf("t-stale"),
            ),
        )
        assertTrue(
            isTaskActivelyRunning(
                staleRunningTask,
                runningSessionIds = setOf("sess-done"),
                clearedStaleRunningTaskIds = setOf("t-stale"),
            ),
        )
        assertFalse(isTaskActivelyRunning(doneTask, runningSessionIds = setOf("sess-live"), activeTurnOverride = true))
    }

    @OptIn(ExperimentalTime::class)
    @Test
    fun parseUtcOrOffsetIsoMillisAndFormatCompletedTimestampHandleUtcAndOffsets() {
        val expectedMillis = Instant.parse("2026-11-28T06:05:50Z").toEpochMilliseconds()
        assertEquals(expectedMillis, parseUtcOrOffsetIsoMillis("2026-11-28T06:05:50Z"))
        assertEquals(expectedMillis, parseUtcOrOffsetIsoMillis("2026-11-28T06:05:50+00:00"))
        assertEquals(expectedMillis, parseUtcOrOffsetIsoMillis("2026-11-28T06:05:50"))
        assertEquals(expectedMillis, parseUtcOrOffsetIsoMillis("2026-11-28 06:05:50"))
        assertNull(parseUtcOrOffsetIsoMillis("2026-11-28"))
        assertNull(parseUtcOrOffsetIsoMillis("  "))
        assertNull(parseUtcOrOffsetIsoMillis(null))

        val words = TimeWords()
        val sameDayNow = Instant.parse("2026-11-28T10:00:00Z").toEpochMilliseconds()
        assertEquals(
            messageTime(localMoment(expectedMillis), localMoment(sameDayNow), true, words),
            formatCompletedTimestamp("2026-11-28T06:05:50", use24Hour = true, nowMillis = sameDayNow, words = words),
        )
        assertEquals("2026-11-28", formatCompletedTimestamp("2026-11-28", use24Hour = true, nowMillis = sameDayNow, words = words))
        assertNull(formatCompletedTimestamp(null, words = words))
    }

    @Test
    fun parseHexColorLongHandlesRgbArgbAndInvalidInputs() {
        assertEquals(0xFF3B82F6L, parseHexColorLong("#3B82F6"))
        assertEquals(0xFF3B82F6L, parseHexColorLong("3b82f6"))
        assertEquals(0xFF10B981L, parseHexColorLong("  #10B981  "))
        assertEquals(0x803B82F6L, parseHexColorLong("#803B82F6"))
        assertEquals(0x803B82F6L, parseHexColorLong("803b82f6"))
        assertNull(parseHexColorLong(null))
        assertNull(parseHexColorLong(""))
        assertNull(parseHexColorLong("   "))
        assertNull(parseHexColorLong("#123"))
        assertNull(parseHexColorLong("##3B82F6"))
        assertNull(parseHexColorLong("#GGGGGG"))
        assertNull(parseHexColorLong("+123456"))
    }

    @Test
    fun resolveProjectProgressMergesLiveSegmentsWithBackendTaskStats() {
        val openTasks = listOf(
            task("t-late", status = Task.STATUS_TODO, dueDate = "2026-11-15"),
            task("t-blocked", status = Task.STATUS_BLOCKED, dueDate = "2026-11-25"),
            task("t-wip", status = Task.STATUS_IN_PROGRESS, dueDate = "2026-11-25"),
            task("t-todo", status = Task.STATUS_TODO, dueDate = "2026-11-25"),
        )

        // Without backend taskStats (live only): 0 done / 4 total -> 0%.
        val liveOnly = resolveProjectProgress(project = null, tasks = openTasks, todayEpochDay = today)
        assertEquals(
            ProjectProgressSummary(total = 4, done = 0, inProgress = 1, overdue = 2, todo = 1, percent = 0),
            liveOnly,
        )

        // With backend taskStats while includeDone=false: 2 done + 4 open = 6 total -> 33%.
        val projectWithStats = TaskProject(
            id = "p1",
            name = "Alpha",
            taskStats = ProjectTaskStats(total = 6, done = 2, open = 4, inProgress = 1, todo = 2, blocked = 1),
        )
        val merged = resolveProjectProgress(projectWithStats, openTasks, today)
        assertEquals(
            ProjectProgressSummary(total = 6, done = 2, inProgress = 1, overdue = 2, todo = 1, percent = 33),
            merged,
        )

        // Rounding nearest int: 2/3 -> 67%.
        val twoThirds = TaskProject(
            id = "p2",
            name = "Beta",
            taskStats = ProjectTaskStats(total = 3, done = 2, open = 1),
        )
        val mergedTwoThirds = resolveProjectProgress(twoThirds, listOf(task("o1", projectId = "p2")), today)
        assertEquals(67, mergedTwoThirds.percent)
        assertEquals(3, mergedTwoThirds.total)
        assertEquals(2, mergedTwoThirds.done)

        // All done while includeDone=false (empty live tasks list): 5/5 -> 100%.
        val allDoneProject = TaskProject(
            id = "p3",
            name = "Gamma",
            taskStats = ProjectTaskStats(total = 5, done = 5, open = 0),
        )
        val allDone = resolveProjectProgress(allDoneProject, emptyList(), today)
        assertEquals(ProjectProgressSummary(total = 5, done = 5, inProgress = 0, overdue = 0, todo = 0, percent = 100), allDone)

        // Empty project without stats -> 0%.
        val empty = resolveProjectProgress(null, emptyList(), today)
        assertEquals(ProjectProgressSummary(total = 0, done = 0, inProgress = 0, overdue = 0, todo = 0, percent = 0), empty)
    }

    @Test
    fun buildProjectTreeNodesComputesHierarchyEffectiveDueStatusAndBots() {
        val project = TaskProject(
            id = "p1",
            name = "Launch",
            defaultBots = listOf("ops", "coder"),
        )
        val rootOverdueChild = task("ws-1", title = "Backend", status = Task.STATUS_TODO, assignedBots = listOf("coder"))
        val child1 = task("c-1", parentId = "ws-1", status = Task.STATUS_TODO, dueDate = "2026-11-22", assignedBots = listOf("architect"))
        val grandChild1 = task("gc-1", parentId = "c-1", status = Task.STATUS_TODO, dueDate = "2026-11-16") // overdue + earliest due!

        val rootInProgress = task("ws-2", title = "Frontend", status = Task.STATUS_TODO, dueDate = "2026-11-28")
        val child2Done = task("c-2", parentId = "ws-2", status = Task.STATUS_DONE, dueDate = "2026-11-20")
        val child2Todo = task("c-3", parentId = "ws-2", status = Task.STATUS_TODO, dueDate = "2026-11-25")

        val standaloneDone = task("solo-done", status = Task.STATUS_DONE, dueDate = "2026-11-10")
        val orphanChild = task("orphan", parentId = "missing-parent", status = Task.STATUS_TODO)

        val bucket = ProjectBucket(
            key = "p1",
            project = project,
            tasks = listOf(rootOverdueChild, child1, grandChild1, rootInProgress, child2Done, child2Todo, standaloneDone, orphanChild),
        )

        val nodes = buildProjectTreeNodes(listOf(bucket), today)
        val tree = nodes.single()
        assertEquals(listOf("coder", "architect", "ops"), tree.participatingBots)
        assertEquals(4, tree.workstreams.size)

        val ws1 = tree.workstreams.first { it.root.id == "ws-1" }
        assertEquals(setOf("c-1", "gc-1"), ws1.children.map { it.id }.toSet())
        assertEquals(epochDayFromCivilIso("2026-11-16"), ws1.effectiveDueEpochDay)
        assertEquals(0, ws1.doneCount)
        assertEquals(2, ws1.totalCount)
        assertEquals("overdue", ws1.displayStatus)

        val ws2 = tree.workstreams.first { it.root.id == "ws-2" }
        // Root has explicit dueDate -> keeps root dueDate rather than child min.
        assertEquals(epochDayFromCivilIso("2026-11-28"), ws2.effectiveDueEpochDay)
        assertEquals(1, ws2.doneCount)
        assertEquals(2, ws2.totalCount)
        assertEquals("in_progress", ws2.displayStatus)

        val doneNode = tree.workstreams.first { it.root.id == "solo-done" }
        assertEquals("done", doneNode.displayStatus)
        assertEquals(0, doneNode.totalCount)

        val orphanNode = tree.workstreams.first { it.root.id == "orphan" }
        assertEquals("todo", orphanNode.displayStatus)
        assertNull(orphanNode.effectiveDueEpochDay)
    }

    @Test
    fun civilCalendarHelpersHandleMondayStartLeapYearsAndYearRollover() {
        // 1970-01-01 was Thursday (epochDay=0) -> Monday is 1969-12-29 (-3).
        assertEquals(-3L, startOfWeekEpochDay(0L))
        // 2026-11-18 is Wednesday -> Monday is 2026-11-16.
        assertEquals(epochDayFromCivilIso("2026-11-16"), startOfWeekEpochDay(today))
        // 2026-11-22 is Sunday -> same Monday 2026-11-16.
        assertEquals(epochDayFromCivilIso("2026-11-16"), startOfWeekEpochDay(epochDayFromCivilIso("2026-11-22")!!))

        assertEquals(29, daysInMonth(2024, 2))
        assertEquals(28, daysInMonth(2026, 2))
        assertEquals(29, daysInMonth(2000, 2))
        assertEquals(28, daysInMonth(2100, 2))
        assertEquals(31, daysInMonth(2026, 12))

        assertEquals(2027 to 1, addMonthsCivil(2026, 12, 1))
        assertEquals(2025 to 12, addMonthsCivil(2026, 1, -1))
        assertEquals(2027 to 4, addMonthsCivil(2026, 10, 6))
    }

    @Test
    fun stackRoadmapLanesPreventsOverlapAndReusesFreedLanes() {
        assertEquals(emptyList(), stackRoadmapLanes(emptyList(), minGapDays = 6))
        assertEquals(listOf(0, 1, 0, 1), stackRoadmapLanes(listOf(0, 2, 10, 12), minGapDays = 6))
        assertEquals(listOf(0, 1, 2), stackRoadmapLanes(listOf(5, 5, 5), minGapDays = 1))

        // Unsorted inputs still separate nearby marks onto distinct lanes.
        val unsortedDays = listOf(10, 0, 2, 11)
        val lanes = stackRoadmapLanes(unsortedDays, minGapDays = 5)
        for (i in unsortedDays.indices) {
            for (j in i + 1 until unsortedDays.size) {
                if (lanes[i] == lanes[j]) {
                    assertTrue(abs(unsortedDays[i] - unsortedDays[j]) >= 5)
                }
            }
        }
    }

    @Test
    fun buildRoadmapLayoutAndUnscheduledItemsTrackInheritedDatesLanesAndTicks() {
        val project = TaskProject(id = "p1", name = "Alpha")
        val parentWithChildDue = task("p-ws", title = "Workstream")
        val childDated = task("c-due", parentId = "p-ws", dueDate = "2026-11-20", status = Task.STATUS_DONE)
        val childOpen = task("c-open", parentId = "p-ws", dueDate = "2026-11-25", status = Task.STATUS_TODO)
        val closeTask = task("t-close", dueDate = "2026-11-21", status = Task.STATUS_IN_PROGRESS)
        val undatedOpen = task("t-nodue", status = Task.STATUS_TODO)
        val undatedDone = task("t-nodue-done", status = Task.STATUS_DONE)

        val bucket = ProjectBucket(
            key = "p1",
            project = project,
            tasks = listOf(parentWithChildDue, childDated, childOpen, closeTask, undatedOpen, undatedDone),
        )

        val weekLayout = buildRoadmapLayout(listOf(bucket), today, PortfolioTimeScale.WEEK, minWidthPx = 720f)
        assertTrue(weekLayout.hasDated)
        assertEquals(28f, weekLayout.pxPerDay)
        assertTrue(weekLayout.todayOffset in 0 until weekLayout.totalDays)
        assertTrue(weekLayout.ticks.isNotEmpty())
        assertTrue(weekLayout.ticks.zipWithNext().all { (a, b) -> a.dayOffset < b.dayOffset })
        assertTrue(weekLayout.ticks.all { it.dayOffset in 0 until weekLayout.totalDays })

        val row = weekLayout.rows.single()
        assertEquals(2, row.marks.size)
        // Two marks 1 day apart (Nov 20 & Nov 21) with minGapDays=6 must stack onto 2 lanes.
        assertEquals(2, row.laneCount)
        assertEquals(setOf(0, 1), row.marks.map { it.lane }.toSet())

        val wsMark = row.marks.first { it.task.id == "p-ws" }
        assertEquals(epochDayFromCivilIso("2026-11-20"), wsMark.dueEpochDay)
        assertEquals(1, wsMark.childDoneCount)
        assertEquals(2, wsMark.childTotalCount)
        assertEquals("in_progress", wsMark.displayStatus)

        // Unscheduled items return only open top-level tasks with no effective due date.
        val unscheduled = unscheduledRoadmapItems(listOf(bucket))
        assertEquals(1, unscheduled.size)
        assertEquals(listOf("t-nodue"), unscheduled.single().second.map { it.id })

        // Undated layout still computes valid ticks & hasDated=false.
        val emptyLayout = buildRoadmapLayout(
            listOf(ProjectBucket("p1", project, listOf(undatedOpen))),
            today,
            PortfolioTimeScale.QUARTER,
        )
        assertFalse(emptyLayout.hasDated)
        assertEquals(4f, emptyLayout.pxPerDay)
        assertEquals(1, emptyLayout.rows.single().laneCount)
        assertTrue(emptyLayout.ticks.any { it.major })
    }

    @Test
    fun buildTimeColumnsAndResolveTimeColumnHandleWeekMonthQuarterAndYearRollover() {
        // WEEK: 4 periods + OVERDUE + LATER + NO_DUE = 7 columns.
        val weekCols = buildTimeColumns(PortfolioTimeScale.WEEK, today)
        assertEquals(7, weekCols.size)
        assertEquals(TimeColumnKind.OVERDUE, weekCols[0].kind)
        assertEquals(epochDayFromCivilIso("2026-11-16"), weekCols[1].fromEpochDay)
        assertEquals(epochDayFromCivilIso("2026-11-22"), weekCols[1].toEpochDay)
        assertEquals(0, weekCols[1].periodIndex)
        assertEquals(epochDayFromCivilIso("2026-12-07"), weekCols[4].fromEpochDay)
        assertEquals(epochDayFromCivilIso("2026-12-13"), weekCols[4].toEpochDay)
        assertEquals(TimeColumnKind.LATER, weekCols[5].kind)
        assertEquals(epochDayFromCivilIso("2026-12-14"), weekCols[5].fromEpochDay)
        assertEquals(TimeColumnKind.NO_DUE, weekCols[6].kind)

        // Past date even inside current week (Mon Nov 16 when today is Wed Nov 18) resolves to OVERDUE.
        assertEquals("overdue", resolveTimeColumn(epochDayFromCivilIso("2026-11-16"), weekCols, today).key)
        assertEquals("period_0", resolveTimeColumn(today, weekCols, today).key)
        assertEquals("period_0", resolveTimeColumn(epochDayFromCivilIso("2026-11-22"), weekCols, today).key)
        assertEquals("period_1", resolveTimeColumn(epochDayFromCivilIso("2026-11-23"), weekCols, today).key)
        assertEquals("later", resolveTimeColumn(epochDayFromCivilIso("2026-12-14"), weekCols, today).key)
        assertEquals("no_due", resolveTimeColumn(null, weekCols, today).key)

        // MONTH across year rollover: Dec 2026 -> Jan 2027 -> Feb 2027 -> Later >= Mar 1 2027.
        val dec15 = epochDayFromCivilIso("2026-12-15")!!
        val monthCols = buildTimeColumns(PortfolioTimeScale.MONTH, dec15)
        assertEquals(6, monthCols.size)
        assertEquals(epochDayFromCivilIso("2026-12-01"), monthCols[1].fromEpochDay)
        assertEquals(epochDayFromCivilIso("2026-12-31"), monthCols[1].toEpochDay)
        assertEquals(epochDayFromCivilIso("2027-01-01"), monthCols[2].fromEpochDay)
        assertEquals(epochDayFromCivilIso("2027-01-31"), monthCols[2].toEpochDay)
        assertEquals(epochDayFromCivilIso("2027-02-01"), monthCols[3].fromEpochDay)
        assertEquals(epochDayFromCivilIso("2027-02-28"), monthCols[3].toEpochDay)
        assertEquals(epochDayFromCivilIso("2027-03-01"), monthCols[4].fromEpochDay)
        assertEquals("period_1", resolveTimeColumn(epochDayFromCivilIso("2027-01-10"), monthCols, dec15).key)

        // QUARTER across year rollover: Q4 2026 -> Q1 2027 -> Q2 2027 -> Later >= Jul 1 2027.
        val quarterCols = buildTimeColumns(PortfolioTimeScale.QUARTER, today)
        assertEquals(6, quarterCols.size)
        assertEquals(epochDayFromCivilIso("2026-10-01"), quarterCols[1].fromEpochDay)
        assertEquals(epochDayFromCivilIso("2026-12-31"), quarterCols[1].toEpochDay)
        assertEquals(epochDayFromCivilIso("2027-01-01"), quarterCols[2].fromEpochDay)
        assertEquals(epochDayFromCivilIso("2027-03-31"), quarterCols[2].toEpochDay)
        assertEquals(epochDayFromCivilIso("2027-04-01"), quarterCols[3].fromEpochDay)
        assertEquals(epochDayFromCivilIso("2027-06-30"), quarterCols[3].toEpochDay)
        assertEquals(epochDayFromCivilIso("2027-07-01"), quarterCols[4].fromEpochDay)
        assertEquals("period_2", resolveTimeColumn(epochDayFromCivilIso("2027-05-01"), quarterCols, today).key)
    }

    @Test
    fun buildLandingMatrixGroupsByBotProjectAndNoneWithSortingAndDoneFilter() {
        val projects = listOf(
            TaskProject(id = "p1", name = "Alpha", color = "#3B82F6", sort = 1),
            TaskProject(id = "p2", name = "Beta", color = "#10B981", sort = 2),
            TaskProject(id = "p3", name = "Empty", color = "#F59E0B", sort = 3),
            TaskProject(id = "p-arch", name = "Archived", archived = true),
        )
        val tasks = listOf(
            task("done-1", status = Task.STATUS_DONE, dueDate = "2026-11-19", projectId = "p1", assignedBots = listOf("coder")),
            task("t-late", dueDate = "2026-11-15", projectId = "p1", assignedBots = listOf("ops", "coder")),
            task("t-same-day-low", priority = "low", dueDate = "2026-11-20", projectId = "p1", assignedBots = listOf("coder")),
            task("t-same-day-urgent", priority = "urgent", dueDate = "2026-11-20", projectId = "p1", assignedBots = listOf("coder")),
            task("t-earlier", priority = "low", dueDate = "2026-11-19", projectId = "p1", assignedBots = listOf("coder")),
            task("t-unassigned-bot", dueDate = null, projectId = "p2", assignedBots = emptyList()),
            task("t-archived-proj", dueDate = "2026-11-25", projectId = "p-arch", assignedBots = listOf("coder")),
        )
        val cols = buildTimeColumns(PortfolioTimeScale.WEEK, today)

        // BOT grouping: ops (1 overdue) -> coder (0 overdue, 4 open) -> unassigned last.
        val botLanes = buildLandingMatrix(
            tasks = tasks,
            projects = projects,
            cols = cols,
            group = LandingMatrixGroup.BOT,
            todayEpochDay = today,
            unassignedProjectLabel = "No project",
            unassignedBotLabel = "Unassigned",
        )
        assertEquals(listOf("ops", "coder", UNASSIGNED_BOT_LANE_KEY), botLanes.map { it.key })
        assertEquals(1, botLanes[0].overdueCount)
        assertEquals(1, botLanes[0].openCount)
        assertEquals("Unassigned", botLanes[2].label)
        assertEquals(listOf("t-unassigned-bot"), botLanes[2].cells["no_due"].orEmpty().map { it.id })

        // Inside coder's period_0 cell: due date asc (Nov 19 before Nov 20), then urgency desc (urgent before low).
        assertEquals(
            listOf("t-earlier", "t-same-day-urgent", "t-same-day-low"),
            botLanes[1].cells["period_0"].orEmpty().map { it.id },
        )

        // PROJECT grouping: active projects with tasks in order (Alpha, Beta), skipping Empty, plus unassigned for archived project.
        val projLanes = buildLandingMatrix(
            tasks = tasks,
            projects = projects,
            cols = cols,
            group = LandingMatrixGroup.PROJECT,
            todayEpochDay = today,
            unassignedProjectLabel = "No project",
            unassignedBotLabel = "Unassigned",
        )
        assertEquals(listOf("p1", "p2", UNASSIGNED_PROJECT_BUCKET_ID), projLanes.map { it.key })
        assertEquals("#3B82F6", projLanes[0].projectColor)
        assertEquals("No project", projLanes[2].label)
        assertEquals(listOf("t-archived-proj"), projLanes[2].cells["period_1"].orEmpty().map { it.id })

        // NONE grouping: single lane with all 6 open tasks (done-1 excluded).
        val noneLanes = buildLandingMatrix(
            tasks = tasks,
            projects = projects,
            cols = cols,
            group = LandingMatrixGroup.NONE,
            todayEpochDay = today,
            unassignedProjectLabel = "No project",
            unassignedBotLabel = "Unassigned",
        )
        assertEquals(1, noneLanes.size)
        assertEquals(6, noneLanes.single().openCount)
        assertEquals(1, noneLanes.single().overdueCount)
    }
}
