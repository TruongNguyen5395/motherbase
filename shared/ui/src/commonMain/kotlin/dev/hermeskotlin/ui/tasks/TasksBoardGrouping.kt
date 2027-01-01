package dev.hermeskotlin.ui.tasks

import dev.hermeskotlin.core.tasks.TaskProject
import dev.hermeskotlin.core.tasks.Task
import dev.hermeskotlin.core.tasks.EisenhowerQuadrant
import dev.hermeskotlin.core.tasks.MatrixLevel
import dev.hermeskotlin.core.tasks.TaskChannel
import dev.hermeskotlin.core.tasks.TaskContext
import dev.hermeskotlin.ui.components.TimeWords
import dev.hermeskotlin.ui.components.fill
import dev.hermeskotlin.ui.components.localMoment
import dev.hermeskotlin.ui.components.messageTime
import kotlin.math.ceil
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

internal const val DEFAULT_PROJECT_PREVIEW_LIMIT = 5
internal const val DEFAULT_ATTENTION_PRIORITY_LIMIT = 6
internal const val UNASSIGNED_PROJECT_BUCKET_ID = "__unassigned__"
internal const val STANDALONE_WORKSTREAM_KEY = "__standalone__"
internal const val UNASSIGNED_BOT_LANE_KEY = "__unassigned_bot__"
internal const val ALL_LANDING_LANE_KEY = "__all__"

enum class TasksBoardViewMode { PROJECTS, TREE, ROADMAP, LANDING, MATRIX, COMPLETED }

enum class PortfolioTimeScale { WEEK, MONTH, QUARTER }

enum class LandingMatrixGroup { BOT, PROJECT, NONE }

enum class TaskFocusGrouping(val wireKey: String) {
    WORKSTREAM("workstream"),
    STATUS("status"),
    MATRIX("matrix"),
    ;

    companion object {
        fun fromKey(raw: String?): TaskFocusGrouping = when (raw?.trim()?.lowercase()) {
            "status" -> STATUS
            "matrix" -> MATRIX
            else -> WORKSTREAM
        }
    }
}

/** Unread and blocking-input attention signals for task indicators. */
enum class TaskReplyBadge(val rank: Int) {
    NONE(0),
    UNREAD(1),
    WAITING_INPUT(2),
}

/** Resolved 2D matrix position for a task, preserving manual urgency while applying due-date elevation. */
internal data class TaskMatrixPosition(
    val impact: MatrixLevel,
    val rawUrgency: MatrixLevel,
    val effectiveUrgency: MatrixLevel,
    val boostedByDue: Boolean,
    val quadrant: EisenhowerQuadrant,
)

internal data class ProjectBucket(
    val key: String,
    val project: TaskProject?,
    val tasks: List<Task>,
)

internal data class WorkstreamGroup(
    val key: String,
    val title: String,
    val tasks: List<Task>,
    val alertCount: Int,
    val unreadCount: Int = 0,
)

internal data class AttentionSplit(
    val highPriority: List<Task> = emptyList(),
    val extraHighPriorityCount: Int = 0,
) {
    val totalCount: Int get() = highPriority.size + extraHighPriorityCount
    val isEmpty: Boolean get() = highPriority.isEmpty()
}

private val EXPLICIT_TZ_OFFSET_RE = Regex("""[+-]\d{2}:?\d{2}$""")

/**
 * Parses an ISO-8601 datetime (`2026-11-28T06:05:50Z`, `...+00:00`, or bare UTC
 * `2026-11-28T06:05:50` / `2026-11-28 06:05:50`) into epoch milliseconds. Returns null on blank
 * or non-datetime strings.
 */
@OptIn(ExperimentalTime::class)
internal fun parseUtcOrOffsetIsoMillis(raw: String?): Long? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    val isoLike = if ('T' !in trimmed && ' ' in trimmed) trimmed.replaceFirst(' ', 'T') else trimmed
    val timePart = isoLike.substringAfter('T', "")
    if (timePart.isEmpty()) return null
    val hasExplicitTz = timePart.endsWith("Z", ignoreCase = true) || EXPLICIT_TZ_OFFSET_RE.containsMatchIn(timePart)
    val normalized = if (hasExplicitTz) isoLike else "${isoLike}Z"
    return runCatching { Instant.parse(normalized).toEpochMilliseconds() }.getOrNull()
}

/** Formats a UTC or offset datetime into a concise local clock/date label using [messageTime]. */
@OptIn(ExperimentalTime::class)
internal fun formatCompletedTimestamp(
    raw: String?,
    use24Hour: Boolean = true,
    nowMillis: Long = Clock.System.now().toEpochMilliseconds(),
    words: TimeWords = TimeWords.current,
): String? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    val millis = parseUtcOrOffsetIsoMillis(trimmed)
        ?: return trimmed.takeIf { it.length >= 10 && epochDayFromCivilIso(it) != null }?.take(10)
    return messageTime(localMoment(millis), localMoment(nowMillis), use24Hour, words)
}

internal fun currentLocalEpochDay(): Long =
    localMoment(Clock.System.now().toEpochMilliseconds()).epochDay

/**
 * Resolves a `due_date` string onto a local calendar epoch day.
 * Offset/UTC timestamps map through [localMoment]; bare wall-clock strings (`YYYY-MM-DD` or
 * `YYYY-MM-DDTHH:MM:SS`) already carry local calendar dates from the gateway.
 */
@OptIn(ExperimentalTime::class)
internal fun parseDueEpochDay(dueDate: String?): Long? {
    val trimmed = dueDate?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    val timePart = trimmed.substringAfter('T', "")
    val hasExplicitTz = timePart.endsWith("Z", ignoreCase = true) || EXPLICIT_TZ_OFFSET_RE.containsMatchIn(timePart)
    if (hasExplicitTz) {
        val instant = runCatching { Instant.parse(trimmed) }.getOrNull()
        if (instant != null) return localMoment(instant.toEpochMilliseconds()).epochDay
    }
    return epochDayFromCivilIso(trimmed)
}

internal fun epochDayFromCivil(year: Int, month: Int, day: Int): Long {
    val y = if (month <= 2) year.toLong() - 1L else year.toLong()
    val era = (if (y >= 0L) y else y - 399L) / 400L
    val yoe = y - era * 400L
    val m = month.toLong()
    val doy = (153L * (if (m > 2L) m - 3L else m + 9L) + 2L) / 5L + day.toLong() - 1L
    val doe = yoe * 365L + yoe / 4L - yoe / 100L + doy
    return era * 146097L + doe - 719468L
}

internal fun epochDayFromCivilIso(iso: String): Long? {
    if (iso.length < 10) return null
    val parts = iso.take(10).split('-')
    if (parts.size != 3) return null
    val y = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    val d = parts[2].toIntOrNull() ?: return null
    if (m !in 1..12 || d !in 1..31) return null
    return epochDayFromCivil(y, m, d)
}

internal fun startOfWeekEpochDay(epochDay: Long): Long {
    val weekday = ((epochDay + 3L) % 7L + 7L) % 7L
    return epochDay - weekday
}

internal fun daysInMonth(year: Int, month: Int): Int = when (month) {
    1, 3, 5, 7, 8, 10, 12 -> 31
    4, 6, 9, 11 -> 30
    2 -> if ((year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)) 29 else 28
    else -> 30
}

internal fun addMonthsCivil(year: Int, month: Int, deltaMonths: Int): Pair<Int, Int> {
    val total = year * 12 + (month - 1) + deltaMonths
    val rem = ((total % 12) + 12) % 12
    val newYear = (total - rem) / 12
    return newYear to (rem + 1)
}

internal fun periodStartEpochDay(
    scale: PortfolioTimeScale,
    epochDay: Long,
    shift: Int = 0,
): Long = when (scale) {
    PortfolioTimeScale.WEEK -> startOfWeekEpochDay(epochDay) + shift.toLong() * 7L
    PortfolioTimeScale.MONTH -> {
        val (y, m, _) = civilDateFromEpochDay(epochDay)
        val (ny, nm) = addMonthsCivil(y, m, shift)
        epochDayFromCivil(ny, nm, 1)
    }
    PortfolioTimeScale.QUARTER -> {
        val (y, m, _) = civilDateFromEpochDay(epochDay)
        val qStartMonth = ((m - 1) / 3) * 3 + 1
        val (ny, nm) = addMonthsCivil(y, qStartMonth, shift * 3)
        epochDayFromCivil(ny, nm, 1)
    }
}

/** Parses `#RRGGBB`, `RRGGBB`, `#AARRGGBB`, or `AARRGGBB` into an ARGB `Long` (`0xAARRGGBBL`), or `null` on invalid input. */
internal fun parseHexColorLong(raw: String?): Long? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    val hex = trimmed.removePrefix("#")
    if (hex.length != 6 && hex.length != 8) return null
    if (!hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
    val value = hex.toLongOrNull(16) ?: return null
    return if (hex.length == 6) 0xFF000000L or value else value
}

internal fun civilDateFromEpochDay(epochDay: Long): Triple<Int, Int, Int> {
    val z = epochDay + 719468L
    val era = (if (z >= 0L) z else z - 146096L) / 146097L
    val doe = z - era * 146097L
    val yoe = (doe - doe / 1460L + doe / 36524L - doe / 146096L) / 365L
    val doy = doe - (365L * yoe + yoe / 4L - yoe / 100L)
    val mp = (5L * doy + 2L) / 153L
    val d = doy - (153L * mp + 2L) / 5L + 1L
    val m = if (mp < 10L) mp + 3L else mp - 9L
    val y = yoe + era * 400L + if (m <= 2L) 1L else 0L
    return Triple(y.toInt(), m.toInt(), d.toInt())
}

internal fun formatShortDueLabel(dueEpochDay: Long, words: TimeWords = TimeWords.current): String {
    val (_, month, day) = civilDateFromEpochDay(dueEpochDay)
    val monthLabel = words.monthsShort.getOrElse(month - 1) { month.toString() }
    return fill(words.monthDay, monthLabel, day)
}

internal fun taskOverdueDays(task: Task, todayEpochDay: Long): Int {
    if (task.status == Task.STATUS_DONE) return 0
    val dueDay = parseDueEpochDay(task.dueDate) ?: return 0
    return (todayEpochDay - dueDay).toInt().coerceAtLeast(0)
}

internal fun taskDaysUntilDue(task: Task, todayEpochDay: Long): Int? {
    if (task.status == Task.STATUS_DONE) return null
    val dueDay = parseDueEpochDay(task.dueDate) ?: return null
    return (dueDay - todayEpochDay).toInt()
}

internal fun inferImpactFromPriority(priority: String?): MatrixLevel = when (priority?.trim()?.lowercase()) {
    "urgent", "high" -> MatrixLevel.HIGH
    "medium" -> MatrixLevel.MEDIUM
    "low" -> MatrixLevel.LOW
    else -> MatrixLevel.MEDIUM
}

internal fun inferUrgencyFromPriority(priority: String?): MatrixLevel = when (priority?.trim()?.lowercase()) {
    "urgent" -> MatrixLevel.HIGH
    "high", "medium" -> MatrixLevel.MEDIUM
    "low" -> MatrixLevel.LOW
    else -> MatrixLevel.LOW
}

/**
 * Resolves a task's 2D Impact × Urgency position. Explicit manual [Task.urgency] is always
 * respected so dragging a task to Schedule/Later sticks even when overdue; unplaced tasks
 * (`urgency == null`) elevate automatically when blocked, overdue, or due within 1–2 days.
 */
internal fun resolveTaskMatrix(task: Task, todayEpochDay: Long): TaskMatrixPosition {
    val impact = MatrixLevel.fromWire(task.impact) ?: inferImpactFromPriority(task.priority)
    val explicitUrgency = MatrixLevel.fromWire(task.urgency)
    val rawUrgency = explicitUrgency ?: inferUrgencyFromPriority(task.priority)
    val effectiveUrgency = if (task.status == Task.STATUS_DONE || explicitUrgency != null) {
        rawUrgency
    } else {
        val overdue = taskOverdueDays(task, todayEpochDay)
        val daysUntil = taskDaysUntilDue(task, todayEpochDay)
        when {
            task.status == Task.STATUS_BLOCKED || overdue > 0 || (daysUntil != null && daysUntil <= 1) -> MatrixLevel.HIGH
            daysUntil == 2 && rawUrgency.rank < MatrixLevel.MEDIUM.rank -> MatrixLevel.MEDIUM
            else -> rawUrgency
        }
    }
    return TaskMatrixPosition(
        impact = impact,
        rawUrgency = rawUrgency,
        effectiveUrgency = effectiveUrgency,
        boostedByDue = effectiveUrgency.rank > rawUrgency.rank,
        quadrant = EisenhowerQuadrant.of(impact, effectiveUrgency),
    )
}

internal fun resolveTaskReplyBadge(
    task: Task,
    seenRoomSeqs: Map<String, Int> = emptyMap(),
    waitingSessionIds: Set<String> = emptySet(),
    localReadAtByTaskId: Map<String, Double> = emptyMap(),
    localUnreadTaskIds: Set<String> = emptySet(),
): TaskReplyBadge {
    if (task.status == Task.STATUS_DONE) return TaskReplyBadge.NONE
    if (task.channels.any { it.isSession && it.id in waitingSessionIds }) return TaskReplyBadge.WAITING_INPUT
    if (task.id in localUnreadTaskIds) return TaskReplyBadge.UNREAD
    val rs = task.replyStatus ?: return TaskReplyBadge.NONE
    val roomChannelId = rs.lastReplyChannelId
    val roomSeq = rs.latestRoomSeq
    val roomUnread = rs.lastReplyChannelType == TaskChannel.TYPE_ROOM &&
        roomChannelId != null &&
        roomSeq != null &&
        roomSeq > 0 &&
        (seenRoomSeqs[roomChannelId] ?: 0) < roomSeq
    val serverUnread = rs.hasUnreadReply || roomUnread
    if (serverUnread) {
        val localReadAt = localReadAtByTaskId[task.id]
        val replyAt = rs.lastReplyAt
        val suppressedLocally = localReadAt != null && (replyAt == null || replyAt <= localReadAt + 1.0)
        if (!suppressedLocally) return TaskReplyBadge.UNREAD
    }
    return TaskReplyBadge.NONE
}

/**
 * Resolves whether a non-Done task is currently executing an agent turn.
 * Live gateway/session signals override a stale `running` state after a turn completes.
 */
internal fun isTaskActivelyRunning(
    task: Task,
    runningSessionIds: Set<String> = emptySet(),
    clearedStaleRunningTaskIds: Set<String> = emptySet(),
    activeTurnOverride: Boolean = false,
): Boolean {
    if (task.status == Task.STATUS_DONE) return false
    if (activeTurnOverride) return true
    if (task.channels.any { it.isSession && it.id in runningSessionIds }) return true
    return task.agentState == TaskContext.STATE_RUNNING && task.id !in clearedStaleRunningTaskIds
}

internal fun isAttentionRisk(task: Task, todayEpochDay: Long): Boolean =
    task.status != Task.STATUS_DONE &&
        (task.status == Task.STATUS_BLOCKED || taskOverdueDays(task, todayEpochDay) > 0)

internal fun isHighPriorityAttention(task: Task, todayEpochDay: Long): Boolean {
    if (task.status == Task.STATUS_DONE) return false
    val matrix = resolveTaskMatrix(task, todayEpochDay)
    return matrix.quadrant == EisenhowerQuadrant.DO_NOW ||
        isAttentionRisk(task, todayEpochDay)
}

private fun priorityWeight(priority: String?): Int = when (priority?.lowercase()) {
    "urgent" -> 400
    "high" -> 200
    "medium" -> 100
    "low" -> 50
    else -> 0
}

private fun taskUrgencyScore(
    task: Task,
    todayEpochDay: Long,
    replyBadge: TaskReplyBadge = TaskReplyBadge.NONE,
): Int {
    if (task.status == Task.STATUS_DONE) return -1_000 + priorityWeight(task.priority)
    val matrix = resolveTaskMatrix(task, todayEpochDay)
    var score = matrix.impact.rank * 600 + matrix.effectiveUrgency.rank * 500 + priorityWeight(task.priority)
    if (replyBadge == TaskReplyBadge.WAITING_INPUT) score += 14_000
    if (replyBadge == TaskReplyBadge.UNREAD) score += 11_000
    if (matrix.quadrant == EisenhowerQuadrant.DO_NOW) score += 6_000
    if (task.status == Task.STATUS_BLOCKED) score += 4_500
    val overdue = taskOverdueDays(task, todayEpochDay)
    if (overdue > 0) score += 3_000 + minOf(overdue, 90) * 15
    if (task.status == Task.STATUS_IN_PROGRESS) score += 1_000
    if (task.agentState == TaskContext.STATE_RUNNING || task.agentState == TaskContext.STATE_QUEUED) score += 600
    if (parseDueEpochDay(task.dueDate) != null) score += 20
    return score
}

internal fun sortTasksForBoard(
    tasks: List<Task>,
    todayEpochDay: Long,
    replyBadges: Map<String, TaskReplyBadge> = emptyMap(),
): List<Task> =
    tasks.withIndex()
        .sortedWith(
            compareByDescending<IndexedValue<Task>> {
                taskUrgencyScore(it.value, todayEpochDay, replyBadges[it.value.id] ?: TaskReplyBadge.NONE)
            }
                .thenBy { parseDueEpochDay(it.value.dueDate) ?: Long.MAX_VALUE }
                .thenBy { it.index },
        )
        .map { it.value }

internal fun buildAttentionSplit(
    tasks: List<Task>,
    todayEpochDay: Long,
    @Suppress("UNUSED_PARAMETER") replyBadges: Map<String, TaskReplyBadge> = emptyMap(),
    priorityLimit: Int = DEFAULT_ATTENTION_PRIORITY_LIMIT,
): AttentionSplit {
    val active = tasks.filter { it.status != Task.STATUS_DONE }
    val allHighPriority = active
        .filter { isHighPriorityAttention(it, todayEpochDay) }
        .withIndex()
        .sortedWith(
            compareByDescending<IndexedValue<Task>> {
                if (resolveTaskMatrix(it.value, todayEpochDay).quadrant == EisenhowerQuadrant.DO_NOW) 1 else 0
            }
                .thenByDescending { if (it.value.status == Task.STATUS_BLOCKED) 1 else 0 }
                .thenByDescending { taskOverdueDays(it.value, todayEpochDay) }
                .thenByDescending { taskUrgencyScore(it.value, todayEpochDay) }
                .thenBy { parseDueEpochDay(it.value.dueDate) ?: Long.MAX_VALUE }
                .thenBy { it.index },
        )
        .map { it.value }

    return AttentionSplit(
        highPriority = allHighPriority.take(priorityLimit),
        extraHighPriorityCount = (allHighPriority.size - priorityLimit).coerceAtLeast(0),
    )
}

internal fun buildMatrixQuadrants(
    tasks: List<Task>,
    todayEpochDay: Long,
    replyBadges: Map<String, TaskReplyBadge> = emptyMap(),
): Map<EisenhowerQuadrant, List<Task>> {
    val grouped = tasks
        .filter { it.status != Task.STATUS_DONE }
        .groupBy { resolveTaskMatrix(it, todayEpochDay).quadrant }
    return EisenhowerQuadrant.entries.associateWith { quad ->
        sortTasksForBoard(grouped[quad].orEmpty(), todayEpochDay, replyBadges)
    }
}

internal fun buildProjectBuckets(
    projects: List<TaskProject>,
    tasks: List<Task>,
    todayEpochDay: Long,
    replyBadges: Map<String, TaskReplyBadge> = emptyMap(),
): List<ProjectBucket> {
    val activeProjects = projects.filterNot { it.archived }
    val projectById = activeProjects.associateBy { it.id }
    val grouped = tasks.groupBy { task -> task.projectId?.takeIf { it in projectById } }
    return buildList {
        activeProjects.forEach { project ->
            add(
                ProjectBucket(
                    key = project.id,
                    project = project,
                    tasks = sortTasksForBoard(grouped[project.id].orEmpty(), todayEpochDay, replyBadges),
                ),
            )
        }
        val unassigned = grouped[null].orEmpty()
        if (unassigned.isNotEmpty() || activeProjects.isEmpty()) {
            add(
                ProjectBucket(
                    key = UNASSIGNED_PROJECT_BUCKET_ID,
                    project = null,
                    tasks = sortTasksForBoard(unassigned, todayEpochDay, replyBadges),
                ),
            )
        }
    }
}

/**
 * Balances project Bento cards across two independent vertical columns using estimated visible row weight
 * so a project with 20+ tasks does not leave whitespace under shorter cards on the opposite column.
 */
internal fun distributeBentoMasonry(
    buckets: List<ProjectBucket>,
    expandedProjectIds: Set<String>,
    previewLimit: Int = DEFAULT_PROJECT_PREVIEW_LIMIT,
): Pair<List<ProjectBucket>, List<ProjectBucket>> {
    val left = mutableListOf<ProjectBucket>()
    val right = mutableListOf<ProjectBucket>()
    var leftWeight = 0
    var rightWeight = 0
    buckets.forEach { bucket ->
        val visibleCount = if (bucket.key in expandedProjectIds) bucket.tasks.size else minOf(bucket.tasks.size, previewLimit)
        val weight = 2 + visibleCount
        if (leftWeight <= rightWeight) {
            left += bucket
            leftWeight += weight
        } else {
            right += bucket
            rightWeight += weight
        }
    }
    return left to right
}

/**
 * Groups tasks inside one focused project into collapsible parent workstreams (`parent_id`),
 * promoting sub-parents that own children into separate workstreams so deep project trees flatten cleanly.
 */
internal fun buildWorkstreamGroups(
    tasks: List<Task>,
    todayEpochDay: Long,
    standaloneTitle: String,
    replyBadges: Map<String, TaskReplyBadge> = emptyMap(),
): List<WorkstreamGroup> {
    if (tasks.isEmpty()) return emptyList()
    val taskById = tasks.associateBy { it.id }
    val childrenByParent = tasks
        .filter { !it.parentId.isNullOrBlank() && it.parentId in taskById && it.parentId != it.id }
        .groupBy { it.parentId!! }

    val workstreamRoots = tasks.filter { task ->
        val children = childrenByParent[task.id].orEmpty()
        if (children.isEmpty()) {
            false
        } else {
            val isInnerParent = task.parentId != null && task.parentId in taskById
            val hasDirectLeafChild = children.any { child -> childrenByParent[child.id].isNullOrEmpty() }
            isInnerParent || hasDirectLeafChild
        }
    }
    val ownerIds = workstreamRoots.map { it.id }.toSet()
    val assignedIds = mutableSetOf<String>()
    val groups = mutableListOf<WorkstreamGroup>()

    fun collectOwnedDescendants(node: Task, acc: MutableList<Task>) {
        if (!assignedIds.add(node.id)) return
        acc += node
        childrenByParent[node.id].orEmpty().forEach { child ->
            if (child.id !in ownerIds) {
                collectOwnedDescendants(child, acc)
            }
        }
    }

    workstreamRoots.forEach { root ->
        val collected = mutableListOf<Task>()
        collectOwnedDescendants(root, collected)
        if (collected.isNotEmpty()) {
            val sorted = sortTasksForBoard(collected, todayEpochDay, replyBadges)
            val alerts = sorted.count { isHighPriorityAttention(it, todayEpochDay) }
            val unread = sorted.count {
                val b = replyBadges[it.id] ?: TaskReplyBadge.NONE
                b == TaskReplyBadge.UNREAD || b == TaskReplyBadge.WAITING_INPUT
            }
            groups += WorkstreamGroup(
                key = root.id,
                title = root.title,
                tasks = sorted,
                alertCount = alerts,
                unreadCount = unread,
            )
        }
    }

    val standalone = tasks.filter { it.id !in assignedIds }
    if (standalone.isNotEmpty()) {
        val sorted = sortTasksForBoard(standalone, todayEpochDay, replyBadges)
        val alerts = sorted.count { isHighPriorityAttention(it, todayEpochDay) }
        val unread = sorted.count {
            val b = replyBadges[it.id] ?: TaskReplyBadge.NONE
            b == TaskReplyBadge.UNREAD || b == TaskReplyBadge.WAITING_INPUT
        }
        groups += WorkstreamGroup(
            key = STANDALONE_WORKSTREAM_KEY,
            title = standaloneTitle,
            tasks = sorted,
            alertCount = alerts,
            unreadCount = unread,
        )
    }

    return groups.sortedWith(
        compareBy<WorkstreamGroup> { if (it.key == STANDALONE_WORKSTREAM_KEY) 1 else 0 }
            .thenByDescending { it.alertCount }
            .thenByDescending { grp ->
                grp.tasks.maxOfOrNull { taskUrgencyScore(it, todayEpochDay, replyBadges[it.id] ?: TaskReplyBadge.NONE) } ?: 0
            },
    )
}

internal data class ProjectProgressSummary(
    val total: Int,
    val done: Int,
    val inProgress: Int,
    val overdue: Int,
    val todo: Int,
    val percent: Int,
)

/**
 * Computes segmented progress counts and completion percentage for a project bucket.
 * Live open segments come from [tasks]; when backend [TaskProject.taskStats] is attached,
 * `done` and `total` merge via `maxOf` so progress remains accurate even when `includeDone = false`.
 */
internal fun resolveProjectProgress(
    project: TaskProject?,
    tasks: List<Task>,
    todayEpochDay: Long,
): ProjectProgressSummary {
    var liveDone = 0
    var overdue = 0
    var inProgress = 0
    var todo = 0
    for (task in tasks) {
        when {
            task.status == Task.STATUS_DONE -> liveDone++
            task.status == Task.STATUS_BLOCKED || taskOverdueDays(task, todayEpochDay) > 0 -> overdue++
            task.status == Task.STATUS_IN_PROGRESS -> inProgress++
            else -> todo++
        }
    }
    val stats = project?.taskStats
    val done = if (stats != null) maxOf(liveDone, stats.done.coerceAtLeast(0)) else liveDone
    val segmentSum = done + overdue + inProgress + todo
    val total = if (stats != null) maxOf(segmentSum, stats.total.coerceAtLeast(0)) else segmentSum
    val percent = if (total > 0) {
        ((done.toLong() * 100L + total.toLong() / 2L) / total.toLong()).toInt().coerceIn(0, 100)
    } else {
        0
    }
    return ProjectProgressSummary(
        total = total,
        done = done,
        inProgress = inProgress,
        overdue = overdue,
        todo = todo,
        percent = percent,
    )
}

internal data class TreeWorkstreamNode(
    val root: Task,
    val children: List<Task>,
    val effectiveDueEpochDay: Long?,
    val doneCount: Int,
    val totalCount: Int,
    val displayStatus: String, // "done" | "overdue" | "in_progress" | "todo"
)

internal data class ProjectTreeNode(
    val bucket: ProjectBucket,
    val progress: ProjectProgressSummary,
    val workstreams: List<TreeWorkstreamNode>,
    val participatingBots: List<String>,
)

private fun extractWorkstreamTrees(tasks: List<Task>): List<Pair<Task, List<Task>>> {
    if (tasks.isEmpty()) return emptyList()
    val taskById = tasks.associateBy { it.id }
    val childrenByParent = tasks
        .filter { !it.parentId.isNullOrBlank() && it.parentId in taskById && it.parentId != it.id }
        .groupBy { it.parentId!! }
    val visited = mutableSetOf<String>()
    val result = mutableListOf<Pair<Task, List<Task>>>()

    fun collectDescendants(parentId: String, acc: MutableList<Task>) {
        childrenByParent[parentId].orEmpty().forEach { child ->
            if (visited.add(child.id)) {
                acc += child
                collectDescendants(child.id, acc)
            }
        }
    }

    val naturalRoots = tasks.filter {
        it.parentId.isNullOrBlank() || it.parentId !in taskById || it.parentId == it.id
    }
    naturalRoots.forEach { root ->
        if (visited.add(root.id)) {
            val descendants = mutableListOf<Task>()
            collectDescendants(root.id, descendants)
            result += root to descendants
        }
    }
    // Defensive fallback if malformed cyclic parent links exist so no task is silently dropped.
    tasks.forEach { candidate ->
        if (visited.add(candidate.id)) {
            val descendants = mutableListOf<Task>()
            collectDescendants(candidate.id, descendants)
            result += candidate to descendants
        }
    }
    return result
}

private fun buildWorkstreamNodes(
    tasks: List<Task>,
    todayEpochDay: Long,
    replyBadges: Map<String, TaskReplyBadge> = emptyMap(),
): List<TreeWorkstreamNode> {
    val trees = extractWorkstreamTrees(tasks)
    return trees.map { (root, rawChildren) ->
        val sortedChildren = sortTasksForBoard(rawChildren, todayEpochDay, replyBadges)
        val effectiveDue = parseDueEpochDay(root.dueDate)
            ?: sortedChildren.mapNotNull { parseDueEpochDay(it.dueDate) }.minOrNull()
        val allItems = buildList(sortedChildren.size + 1) {
            add(root)
            addAll(sortedChildren)
        }
        val displayStatus = when {
            allItems.all { it.status == Task.STATUS_DONE } -> "done"
            allItems.any { isAttentionRisk(it, todayEpochDay) } -> "overdue"
            allItems.any { it.status == Task.STATUS_IN_PROGRESS || it.status == Task.STATUS_DONE } -> "in_progress"
            else -> "todo"
        }
        TreeWorkstreamNode(
            root = root,
            children = sortedChildren,
            effectiveDueEpochDay = effectiveDue,
            doneCount = sortedChildren.count { it.status == Task.STATUS_DONE },
            totalCount = sortedChildren.size,
            displayStatus = displayStatus,
        )
    }.sortedWith(
        compareByDescending<TreeWorkstreamNode> { ws ->
            val rootScore = taskUrgencyScore(ws.root, todayEpochDay, replyBadges[ws.root.id] ?: TaskReplyBadge.NONE)
            val childMax = ws.children.maxOfOrNull {
                taskUrgencyScore(it, todayEpochDay, replyBadges[it.id] ?: TaskReplyBadge.NONE)
            }
            if (childMax != null) maxOf(rootScore, childMax) else rootScore
        }.thenBy { it.effectiveDueEpochDay ?: Long.MAX_VALUE },
    )
}

internal fun buildProjectTreeNodes(
    buckets: List<ProjectBucket>,
    todayEpochDay: Long,
    replyBadges: Map<String, TaskReplyBadge> = emptyMap(),
): List<ProjectTreeNode> = buckets.map { bucket ->
    val participatingBots = buildList {
        bucket.tasks.forEach { t -> t.assignedBots.forEach { add(it) } }
        bucket.project?.defaultBots?.forEach { add(it) }
    }.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    ProjectTreeNode(
        bucket = bucket,
        progress = resolveProjectProgress(bucket.project, bucket.tasks, todayEpochDay),
        workstreams = buildWorkstreamNodes(bucket.tasks, todayEpochDay, replyBadges),
        participatingBots = participatingBots,
    )
}

internal data class RoadmapMark(
    val task: Task,
    val dueEpochDay: Long,
    val dayOffset: Int,
    val lane: Int,
    val displayStatus: String, // "done" | "overdue" | "in_progress" | "todo"
    val childDoneCount: Int = 0,
    val childTotalCount: Int = 0,
)

internal data class RoadmapRow(
    val bucket: ProjectBucket,
    val progress: ProjectProgressSummary,
    val marks: List<RoadmapMark>,
    val laneCount: Int,
)

internal data class RoadmapTick(
    val dayOffset: Int,
    val epochDay: Long,
    val major: Boolean,
    val year: Int,
    val month: Int,
    val dayOfMonth: Int,
    val quarter: Int,
)

internal data class RoadmapLayout(
    val startEpochDay: Long,
    val totalDays: Int,
    val todayOffset: Int,
    val pxPerDay: Float,
    val rows: List<RoadmapRow>,
    val ticks: List<RoadmapTick>,
    val hasDated: Boolean,
)

/** Greedy interval lane stacking so marks within [minGapDays] never collide on the same lane. */
internal fun stackRoadmapLanes(days: List<Int>, minGapDays: Int): List<Int> {
    if (days.isEmpty()) return emptyList()
    val gap = minGapDays.coerceAtLeast(1)
    val order = days.indices.sortedBy { days[it] }
    val lanes = IntArray(days.size)
    val laneLastDay = mutableListOf<Int>()
    for (idx in order) {
        val day = days[idx]
        var placed = -1
        for (laneIdx in laneLastDay.indices) {
            if (day - laneLastDay[laneIdx] >= gap) {
                placed = laneIdx
                laneLastDay[laneIdx] = day
                break
            }
        }
        if (placed < 0) {
            placed = laneLastDay.size
            laneLastDay += day
        }
        lanes[idx] = placed
    }
    return lanes.toList()
}

internal fun buildRoadmapLayout(
    buckets: List<ProjectBucket>,
    todayEpochDay: Long,
    scale: PortfolioTimeScale,
    minWidthPx: Float = 720f,
): RoadmapLayout {
    val pxPerDay = when (scale) {
        PortfolioTimeScale.WEEK -> 28f
        PortfolioTimeScale.MONTH -> 10f
        PortfolioTimeScale.QUARTER -> 4f
    }
    val minGapDays = ceil(150f / pxPerDay).toInt()
    val padDays = when (scale) {
        PortfolioTimeScale.WEEK -> 7
        PortfolioTimeScale.MONTH -> 14
        PortfolioTimeScale.QUARTER -> 31
    }

    val perBucketDated = buckets.map { bucket ->
        val workstreams = buildWorkstreamNodes(bucket.tasks, todayEpochDay)
        val dated = workstreams
            .mapNotNull { ws -> ws.effectiveDueEpochDay?.let { due -> ws to due } }
            .sortedWith(compareBy<Pair<TreeWorkstreamNode, Long>> { it.second }.thenBy { it.first.root.id })
        bucket to dated
    }

    val allDueDays = perBucketDated.flatMap { (_, dated) -> dated.map { it.second } }
    val minDue = allDueDays.minOrNull()
    val maxDue = allDueDays.maxOrNull()
    val hasDated = minDue != null && maxDue != null
    val rawStart = (if (minDue != null) minOf(todayEpochDay, minDue) else todayEpochDay) - padDays
    val rawEnd = (if (maxDue != null) maxOf(todayEpochDay, maxDue) else todayEpochDay) + padDays
    val startEpochDay = periodStartEpochDay(scale, rawStart)
    val minDays = ceil(minWidthPx.coerceAtLeast(0f) / pxPerDay).toInt().coerceAtLeast(1)
    val totalDays = maxOf((rawEnd - startEpochDay).toInt() + 1, minDays)
    val todayOffset = (todayEpochDay - startEpochDay).toInt()

    val rows = perBucketDated.map { (bucket, dated) ->
        val offsets = dated.map { (_, due) -> (due - startEpochDay).toInt() }
        val lanes = stackRoadmapLanes(offsets, minGapDays)
        val marks = dated.mapIndexed { idx, (ws, due) ->
            RoadmapMark(
                task = ws.root,
                dueEpochDay = due,
                dayOffset = offsets[idx],
                lane = lanes[idx],
                displayStatus = ws.displayStatus,
                childDoneCount = ws.doneCount,
                childTotalCount = ws.totalCount,
            )
        }
        val laneCount = maxOf(1, (lanes.maxOrNull() ?: -1) + 1)
        RoadmapRow(
            bucket = bucket,
            progress = resolveProjectProgress(bucket.project, bucket.tasks, todayEpochDay),
            marks = marks,
            laneCount = laneCount,
        )
    }

    val ticks = buildRoadmapTicks(startEpochDay, totalDays, scale)
    return RoadmapLayout(
        startEpochDay = startEpochDay,
        totalDays = totalDays,
        todayOffset = todayOffset,
        pxPerDay = pxPerDay,
        rows = rows,
        ticks = ticks,
        hasDated = hasDated,
    )
}

private fun buildRoadmapTicks(
    startEpochDay: Long,
    totalDays: Int,
    scale: PortfolioTimeScale,
): List<RoadmapTick> {
    val endExclusive = startEpochDay + totalDays.toLong()
    return buildList {
        when (scale) {
            PortfolioTimeScale.WEEK -> {
                var day = startOfWeekEpochDay(startEpochDay)
                if (day < startEpochDay) day += 7L
                while (day < endExclusive) {
                    val (y, m, d) = civilDateFromEpochDay(day)
                    add(
                        RoadmapTick(
                            dayOffset = (day - startEpochDay).toInt(),
                            epochDay = day,
                            major = true,
                            year = y,
                            month = m,
                            dayOfMonth = d,
                            quarter = ((m - 1) / 3) + 1,
                        ),
                    )
                    day += 7L
                }
            }
            PortfolioTimeScale.MONTH -> {
                val startDate = civilDateFromEpochDay(startEpochDay)
                var y = startDate.first
                var m = startDate.second
                while (true) {
                    val firstDay = epochDayFromCivil(y, m, 1)
                    if (firstDay >= endExclusive) break
                    if (firstDay >= startEpochDay) {
                        add(
                            RoadmapTick(
                                dayOffset = (firstDay - startEpochDay).toInt(),
                                epochDay = firstDay,
                                major = true,
                                year = y,
                                month = m,
                                dayOfMonth = 1,
                                quarter = ((m - 1) / 3) + 1,
                            ),
                        )
                    }
                    val midDay = epochDayFromCivil(y, m, 15)
                    if (midDay in startEpochDay until endExclusive) {
                        add(
                            RoadmapTick(
                                dayOffset = (midDay - startEpochDay).toInt(),
                                epochDay = midDay,
                                major = false,
                                year = y,
                                month = m,
                                dayOfMonth = 15,
                                quarter = ((m - 1) / 3) + 1,
                            ),
                        )
                    }
                    val next = addMonthsCivil(y, m, 1)
                    y = next.first
                    m = next.second
                }
            }
            PortfolioTimeScale.QUARTER -> {
                val startDate = civilDateFromEpochDay(startEpochDay)
                var y = startDate.first
                var m = startDate.second
                while (true) {
                    val firstDay = epochDayFromCivil(y, m, 1)
                    if (firstDay >= endExclusive) break
                    if (firstDay >= startEpochDay) {
                        val isQuarterStart = m == 1 || m == 4 || m == 7 || m == 10
                        add(
                            RoadmapTick(
                                dayOffset = (firstDay - startEpochDay).toInt(),
                                epochDay = firstDay,
                                major = isQuarterStart,
                                year = y,
                                month = m,
                                dayOfMonth = 1,
                                quarter = ((m - 1) / 3) + 1,
                            ),
                        )
                    }
                    val next = addMonthsCivil(y, m, 1)
                    y = next.first
                    m = next.second
                }
            }
        }
    }
}

/** Returns open top-level tasks without an effective due date, grouped by project bucket. */
internal fun unscheduledRoadmapItems(
    buckets: List<ProjectBucket>,
): List<Pair<ProjectBucket, List<Task>>> = buckets.mapNotNull { bucket ->
    val trees = extractWorkstreamTrees(bucket.tasks)
    val unscheduled = trees.mapNotNull { (root, descendants) ->
        if (root.status == Task.STATUS_DONE) return@mapNotNull null
        val effectiveDue = parseDueEpochDay(root.dueDate)
            ?: descendants.mapNotNull { parseDueEpochDay(it.dueDate) }.minOrNull()
        if (effectiveDue == null) root else null
    }
    if (unscheduled.isEmpty()) null else bucket to unscheduled
}

internal enum class TimeColumnKind { OVERDUE, PERIOD, LATER, NO_DUE }

internal data class TimeColumn(
    val key: String,
    val kind: TimeColumnKind,
    val fromEpochDay: Long?,
    val toEpochDay: Long?,
    val periodIndex: Int = -1, // 0 = this week/month/quarter, 1 = next ...
)

internal data class LandingMatrixLane(
    val key: String,
    val label: String,
    val projectColor: String? = null,
    val openCount: Int,
    val overdueCount: Int,
    val cells: Map<String, List<Task>>,
)

internal fun buildTimeColumns(
    scale: PortfolioTimeScale,
    todayEpochDay: Long,
): List<TimeColumn> {
    val periodCount = when (scale) {
        PortfolioTimeScale.WEEK -> 4
        PortfolioTimeScale.MONTH -> 3
        PortfolioTimeScale.QUARTER -> 3
    }
    return buildList(periodCount + 3) {
        add(
            TimeColumn(
                key = "overdue",
                kind = TimeColumnKind.OVERDUE,
                fromEpochDay = null,
                toEpochDay = todayEpochDay - 1L,
                periodIndex = -1,
            ),
        )
        for (idx in 0 until periodCount) {
            val start = periodStartEpochDay(scale, todayEpochDay, shift = idx)
            val nextStart = periodStartEpochDay(scale, todayEpochDay, shift = idx + 1)
            add(
                TimeColumn(
                    key = "period_$idx",
                    kind = TimeColumnKind.PERIOD,
                    fromEpochDay = start,
                    toEpochDay = nextStart - 1L,
                    periodIndex = idx,
                ),
            )
        }
        add(
            TimeColumn(
                key = "later",
                kind = TimeColumnKind.LATER,
                fromEpochDay = periodStartEpochDay(scale, todayEpochDay, shift = periodCount),
                toEpochDay = null,
                periodIndex = -1,
            ),
        )
        add(
            TimeColumn(
                key = "no_due",
                kind = TimeColumnKind.NO_DUE,
                fromEpochDay = null,
                toEpochDay = null,
                periodIndex = -1,
            ),
        )
    }
}

internal fun resolveTimeColumn(
    dueEpochDay: Long?,
    cols: List<TimeColumn>,
    todayEpochDay: Long,
): TimeColumn {
    if (dueEpochDay == null) {
        return cols.firstOrNull { it.kind == TimeColumnKind.NO_DUE } ?: cols.last()
    }
    if (dueEpochDay < todayEpochDay) {
        return cols.firstOrNull { it.kind == TimeColumnKind.OVERDUE } ?: cols.first()
    }
    val periodMatch = cols.firstOrNull { col ->
        col.kind == TimeColumnKind.PERIOD &&
            (col.fromEpochDay == null || dueEpochDay >= col.fromEpochDay) &&
            (col.toEpochDay == null || dueEpochDay <= col.toEpochDay)
    }
    if (periodMatch != null) return periodMatch
    return cols.firstOrNull { it.kind == TimeColumnKind.LATER } ?: cols.last()
}

private fun sortTasksForLandingCell(
    tasks: List<Task>,
    todayEpochDay: Long,
    replyBadges: Map<String, TaskReplyBadge>,
): List<Task> = tasks.withIndex()
    .sortedWith(
        compareBy<IndexedValue<Task>> { parseDueEpochDay(it.value.dueDate) ?: Long.MAX_VALUE }
            .thenByDescending {
                taskUrgencyScore(it.value, todayEpochDay, replyBadges[it.value.id] ?: TaskReplyBadge.NONE)
            }
            .thenBy { it.index },
    )
    .map { it.value }

internal fun buildLandingMatrix(
    tasks: List<Task>,
    projects: List<TaskProject>,
    cols: List<TimeColumn>,
    group: LandingMatrixGroup,
    todayEpochDay: Long,
    unassignedProjectLabel: String,
    unassignedBotLabel: String,
    replyBadges: Map<String, TaskReplyBadge> = emptyMap(),
): List<LandingMatrixLane> {
    val openTasks = tasks.filter { it.status != Task.STATUS_DONE }
    if (openTasks.isEmpty()) return emptyList()

    fun toLane(
        key: String,
        label: String,
        projectColor: String?,
        laneTasks: List<Task>,
    ): LandingMatrixLane {
        val byCol = laneTasks.groupBy { task ->
            resolveTimeColumn(parseDueEpochDay(task.dueDate), cols, todayEpochDay).key
        }
        val cells = cols.associate { col ->
            col.key to sortTasksForLandingCell(byCol[col.key].orEmpty(), todayEpochDay, replyBadges)
        }
        val overdueCount = laneTasks.count { taskOverdueDays(it, todayEpochDay) > 0 }
        return LandingMatrixLane(
            key = key,
            label = label,
            projectColor = projectColor,
            openCount = laneTasks.size,
            overdueCount = overdueCount,
            cells = cells,
        )
    }

    return when (group) {
        LandingMatrixGroup.NONE -> listOf(
            toLane(
                key = ALL_LANDING_LANE_KEY,
                label = "",
                projectColor = null,
                laneTasks = openTasks,
            ),
        )
        LandingMatrixGroup.PROJECT -> {
            val activeProjects = projects.filterNot { it.archived }
            val projectById = activeProjects.associateBy { it.id }
            val grouped = openTasks.groupBy { task -> task.projectId?.takeIf { it in projectById } }
            buildList {
                activeProjects.forEach { project ->
                    val projTasks = grouped[project.id].orEmpty()
                    if (projTasks.isNotEmpty()) {
                        add(toLane(project.id, project.name, project.color, projTasks))
                    }
                }
                val unassigned = grouped[null].orEmpty()
                if (unassigned.isNotEmpty()) {
                    add(toLane(UNASSIGNED_PROJECT_BUCKET_ID, unassignedProjectLabel, null, unassigned))
                }
            }
        }
        LandingMatrixGroup.BOT -> {
            val grouped = openTasks.groupBy { task ->
                task.assignedBots.firstOrNull { it.isNotBlank() }?.trim()
            }
            grouped.entries.map { (bot, botTasks) ->
                val key = bot ?: UNASSIGNED_BOT_LANE_KEY
                val label = bot ?: unassignedBotLabel
                toLane(key, label, null, botTasks)
            }.sortedWith(
                compareBy<LandingMatrixLane> { if (it.key == UNASSIGNED_BOT_LANE_KEY) 1 else 0 }
                    .thenByDescending { it.overdueCount }
                    .thenByDescending { it.openCount }
                    .thenBy { it.label.lowercase() },
            )
        }
    }
}
