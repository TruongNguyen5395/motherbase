package dev.hermeskotlin.ui.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composables.icons.lucide.ArrowLeft
import com.composables.icons.lucide.ArrowRight
import com.composables.icons.lucide.Bot
import com.composables.icons.lucide.Calendar
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.Circle
import com.composables.icons.lucide.CircleAlert
import com.composables.icons.lucide.CircleCheck
import com.composables.icons.lucide.CircleDot
import com.composables.icons.lucide.Lucide
import com.composeunstyled.AnchorAlignment
import com.composeunstyled.Text
import com.composeunstyled.UnstyledIcon
import com.composeunstyled.theme.Theme
import dev.hermeskotlin.core.tasks.Task
import dev.hermeskotlin.core.tasks.TaskContext
import dev.hermeskotlin.core.tasks.TaskProject
import dev.hermeskotlin.designsystem.accent
import dev.hermeskotlin.designsystem.accentSoft
import dev.hermeskotlin.designsystem.accentText
import dev.hermeskotlin.designsystem.bodySmall
import dev.hermeskotlin.designsystem.caption
import dev.hermeskotlin.designsystem.code
import dev.hermeskotlin.designsystem.colors
import dev.hermeskotlin.designsystem.components.Button
import dev.hermeskotlin.designsystem.components.ButtonSize
import dev.hermeskotlin.designsystem.components.ButtonVariant
import dev.hermeskotlin.designsystem.components.Chip
import dev.hermeskotlin.designsystem.components.DropdownMenu
import dev.hermeskotlin.designsystem.components.MenuChoice
import dev.hermeskotlin.designsystem.components.Spinner
import dev.hermeskotlin.designsystem.components.handCursor
import dev.hermeskotlin.designsystem.danger
import dev.hermeskotlin.designsystem.dangerSoft
import dev.hermeskotlin.designsystem.eyebrow
import dev.hermeskotlin.designsystem.label as labelStyle
import dev.hermeskotlin.designsystem.radii
import dev.hermeskotlin.designsystem.radiusFull
import dev.hermeskotlin.designsystem.radiusLarge
import dev.hermeskotlin.designsystem.radiusMedium
import dev.hermeskotlin.designsystem.radiusSmall
import dev.hermeskotlin.designsystem.stroke
import dev.hermeskotlin.designsystem.strokeStrong
import dev.hermeskotlin.designsystem.success
import dev.hermeskotlin.designsystem.successSoft
import dev.hermeskotlin.designsystem.surface
import dev.hermeskotlin.designsystem.surface2
import dev.hermeskotlin.designsystem.surface3
import dev.hermeskotlin.designsystem.text as textColor
import dev.hermeskotlin.designsystem.textMuted
import dev.hermeskotlin.designsystem.textSecondary
import dev.hermeskotlin.designsystem.textTertiary
import dev.hermeskotlin.designsystem.typography
import dev.hermeskotlin.designsystem.warning
import dev.hermeskotlin.designsystem.warningSoft
import dev.hermeskotlin.designsystem.well
import dev.hermeskotlin.ui.components.TimeWords
import dev.hermeskotlin.ui.components.rememberTimeWords
import dev.hermeskotlin.ui.resources.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

private val TREE_COL_BOTS_WIDTH = 104.dp
private val TREE_COL_DUE_WIDTH = 84.dp
private val TREE_COL_PROGRESS_WIDTH = 136.dp
private val TREE_COL_STATUS_WIDTH = 108.dp
private val TREE_COL_MENU_WIDTH = 36.dp
private val ROADMAP_HEADER_HEIGHT = 48.dp
private const val LANDING_CELL_PREVIEW_LIMIT = 6

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TasksProjectTreeView(
    buckets: List<ProjectBucket>,
    unassignedLabel: String,
    todayEpochDay: Long,
    replyBadges: Map<String, TaskReplyBadge>,
    selectedTaskId: String?,
    busyTaskIds: Set<String>,
    runningTaskIds: Set<String>,
    wideLayout: Boolean,
    onSelectTask: (String?) -> Unit,
    onFocusProject: (String?) -> Unit,
    onUpdateStatus: (taskId: String, status: String) -> Unit,
    onEditProject: (TaskProject) -> Unit,
    onAddTaskToProject: (TaskProject) -> Unit,
    onArchiveProject: (TaskProject) -> Unit,
    onDeleteProject: (TaskProject) -> Unit,
    modifier: Modifier = Modifier,
) {
    val words = rememberTimeWords()
    val nodes = remember(buckets, todayEpochDay, replyBadges) {
        buildProjectTreeNodes(buckets, todayEpochDay, replyBadges)
    }
    var collapsedProjects by remember { mutableStateOf(emptySet<String>()) }
    var collapsedWorkstreams by remember { mutableStateOf(emptySet<String>()) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("tasks_tree_view"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Toolbar: 4-color legend + Expand/Collapse all controls
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            FlowRow(
                modifier = Modifier.padding(end = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                LegendSwatch(
                    color = Theme[colors][success],
                    label = stringResource(Res.string.tasks_status_done),
                )
                LegendSwatch(
                    color = Theme[colors][accent],
                    label = stringResource(Res.string.tasks_status_in_progress),
                )
                LegendSwatch(
                    color = Theme[colors][danger],
                    label = stringResource(Res.string.tasks_tree_legend_overdue),
                )
                LegendSwatch(
                    color = Theme[colors][textTertiary].copy(alpha = 0.45f),
                    label = stringResource(Res.string.tasks_status_todo),
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    text = stringResource(Res.string.tasks_tree_expand_all),
                    onClick = {
                        collapsedProjects = emptySet()
                        collapsedWorkstreams = emptySet()
                    },
                    variant = ButtonVariant.Outline,
                    size = ButtonSize.Small,
                    modifier = Modifier.testTag("tree_expand_all"),
                )
                Button(
                    text = stringResource(Res.string.tasks_tree_collapse_all),
                    onClick = {
                        collapsedProjects = nodes.map { it.bucket.key }.toSet()
                        collapsedWorkstreams = nodes
                            .flatMap { it.workstreams }
                            .filter { it.children.isNotEmpty() }
                            .map { it.root.id }
                            .toSet()
                    },
                    variant = ButtonVariant.Ghost,
                    size = ButtonSize.Small,
                    modifier = Modifier.testTag("tree_collapse_all"),
                )
            }
        }

        if (nodes.isEmpty()) {
            InlineEmptyCard(
                title = stringResource(Res.string.tasks_empty_board),
                body = stringResource(Res.string.tasks_empty_board_detail),
            )
            return
        }

        val cardShape = RoundedCornerShape(Theme[radii][radiusLarge])
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(Theme[colors][surface])
                .border(1.dp, Theme[colors][stroke], cardShape),
        ) {
            if (wideLayout) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Theme[colors][surface2])
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(Res.string.tasks_tree_col_name).uppercase(),
                        style = Theme[typography][eyebrow],
                        color = Theme[colors][textTertiary],
                        singleLine = true,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        stringResource(Res.string.tasks_tree_col_bots).uppercase(),
                        style = Theme[typography][eyebrow],
                        color = Theme[colors][textTertiary],
                        singleLine = true,
                        modifier = Modifier.width(TREE_COL_BOTS_WIDTH),
                    )
                    Text(
                        stringResource(Res.string.tasks_tree_col_due).uppercase(),
                        style = Theme[typography][eyebrow],
                        color = Theme[colors][textTertiary],
                        singleLine = true,
                        modifier = Modifier.width(TREE_COL_DUE_WIDTH),
                    )
                    Text(
                        stringResource(Res.string.tasks_tree_col_progress).uppercase(),
                        style = Theme[typography][eyebrow],
                        color = Theme[colors][textTertiary],
                        singleLine = true,
                        modifier = Modifier.width(TREE_COL_PROGRESS_WIDTH),
                    )
                    Text(
                        stringResource(Res.string.tasks_tree_col_status).uppercase(),
                        style = Theme[typography][eyebrow],
                        color = Theme[colors][textTertiary],
                        singleLine = true,
                        modifier = Modifier.width(TREE_COL_STATUS_WIDTH),
                    )
                    Spacer(Modifier.width(TREE_COL_MENU_WIDTH))
                }
                HorizontalHairline()
            }

            nodes.forEachIndexed { nodeIdx, node ->
                val projectExpanded = node.bucket.key !in collapsedProjects
                if (nodeIdx > 0) {
                    HorizontalHairline()
                }
                TreeProjectRow(
                    node = node,
                    unassignedLabel = unassignedLabel,
                    todayEpochDay = todayEpochDay,
                    words = words,
                    expanded = projectExpanded,
                    wideLayout = wideLayout,
                    onToggleExpand = {
                        val key = node.bucket.key
                        collapsedProjects = if (key in collapsedProjects) {
                            collapsedProjects - key
                        } else {
                            collapsedProjects + key
                        }
                    },
                    onFocusProject = { onFocusProject(node.bucket.key) },
                    onEditProject = onEditProject,
                    onAddTaskToProject = onAddTaskToProject,
                    onArchiveProject = onArchiveProject,
                    onDeleteProject = onDeleteProject,
                )

                if (projectExpanded) {
                    if (node.workstreams.isEmpty()) {
                        HorizontalHairline(alpha = 0.5f)
                        Text(
                            stringResource(Res.string.tasks_project_empty),
                            style = Theme[typography][caption],
                            color = Theme[colors][textTertiary],
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = if (wideLayout) 40.dp else 28.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                        )
                    } else {
                        node.workstreams.forEach { ws ->
                            val wsExpanded = ws.root.id !in collapsedWorkstreams
                            HorizontalHairline(alpha = 0.55f)
                            TreeWorkstreamRow(
                                node = ws,
                                todayEpochDay = todayEpochDay,
                                words = words,
                                replyBadge = replyBadges[ws.root.id] ?: TaskReplyBadge.NONE,
                                selected = ws.root.id == selectedTaskId,
                                busy = ws.root.id in busyTaskIds,
                                running = ws.root.id in runningTaskIds || ws.root.agentState == TaskContext.STATE_RUNNING,
                                expanded = wsExpanded,
                                wideLayout = wideLayout,
                                onToggleExpand = {
                                    val id = ws.root.id
                                    collapsedWorkstreams = if (id in collapsedWorkstreams) {
                                        collapsedWorkstreams - id
                                    } else {
                                        collapsedWorkstreams + id
                                    }
                                },
                                onSelectTask = { onSelectTask(ws.root.id) },
                                onUpdateStatus = { status -> onUpdateStatus(ws.root.id, status) },
                            )

                            if (wsExpanded && ws.children.isNotEmpty()) {
                                ws.children.forEach { child ->
                                    HorizontalHairline(alpha = 0.4f)
                                    TreeChildTaskRow(
                                        task = child,
                                        todayEpochDay = todayEpochDay,
                                        words = words,
                                        replyBadge = replyBadges[child.id] ?: TaskReplyBadge.NONE,
                                        selected = child.id == selectedTaskId,
                                        busy = child.id in busyTaskIds,
                                        running = child.id in runningTaskIds || child.agentState == TaskContext.STATE_RUNNING,
                                        wideLayout = wideLayout,
                                        onSelectTask = { onSelectTask(child.id) },
                                        onUpdateStatus = { status -> onUpdateStatus(child.id, status) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TreeProjectRow(
    node: ProjectTreeNode,
    unassignedLabel: String,
    todayEpochDay: Long,
    words: TimeWords,
    expanded: Boolean,
    wideLayout: Boolean,
    onToggleExpand: () -> Unit,
    onFocusProject: () -> Unit,
    onEditProject: (TaskProject) -> Unit,
    onAddTaskToProject: (TaskProject) -> Unit,
    onArchiveProject: (TaskProject) -> Unit,
    onDeleteProject: (TaskProject) -> Unit,
) {
    val project = node.bucket.project
    val title = project?.name ?: unassignedLabel
    val progress = node.progress
    val projectDueEpochDay = parseDueEpochDay(project?.dueDate)
    val projectOverdue = projectDueEpochDay != null &&
        projectDueEpochDay < todayEpochDay &&
        (progress.total == 0 || progress.done < progress.total)
    val (healthText, healthBg, healthFg) = projectHealthBadge(progress)
    val rowBg = Theme[colors][surface2].copy(alpha = 0.5f).compositeOver(Theme[colors][surface])

    if (wideLayout) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(rowBg)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChevronToggle(expanded = expanded, onClick = onToggleExpand)
                ProjectColorDot(colorHex = project?.color, size = 10.dp)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(Theme[radii][radiusSmall]))
                        .clickable(role = Role.Button, onClick = onFocusProject)
                        .handCursor()
                        .padding(horizontal = 2.dp, vertical = 1.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        title,
                        style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.SemiBold),
                        color = Theme[colors][textColor],
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        stringResource(Res.string.tasks_project_done_of, progress.done, progress.total),
                        style = Theme[typography][caption],
                        color = Theme[colors][textTertiary],
                        maxLines = 1,
                    )
                }
            }

            BotsPreviewCell(
                bots = node.participatingBots,
                modifier = Modifier.width(TREE_COL_BOTS_WIDTH),
            )

            DueDateCell(
                dueEpochDay = projectDueEpochDay,
                todayEpochDay = todayEpochDay,
                overdue = projectOverdue,
                words = words,
                modifier = Modifier.width(TREE_COL_DUE_WIDTH),
            )

            Row(
                modifier = Modifier.width(TREE_COL_PROGRESS_WIDTH),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${progress.percent}%",
                    style = Theme[typography][code].copy(fontSize = 11.sp),
                    color = Theme[colors][textSecondary],
                    singleLine = true,
                    modifier = Modifier.width(34.dp),
                )
                ProjectSegmentedProgressBar(
                    progress = progress,
                    modifier = Modifier.weight(1f),
                    height = 6.dp,
                    rounded = true,
                )
            }

            Box(
                modifier = Modifier.width(TREE_COL_STATUS_WIDTH),
                contentAlignment = Alignment.CenterStart,
            ) {
                MiniBadge(
                    text = healthText,
                    backgroundColor = healthBg,
                    contentColor = healthFg,
                )
            }

            Box(
                modifier = Modifier.width(TREE_COL_MENU_WIDTH),
                contentAlignment = Alignment.CenterEnd,
            ) {
                if (project != null) {
                    ProjectActionsMenuButton(
                        project = project,
                        onEdit = { onEditProject(project) },
                        onAddTask = { onAddTaskToProject(project) },
                        onArchive = { onArchiveProject(project) },
                        onDelete = { onDeleteProject(project) },
                    )
                }
            }
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(rowBg)
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChevronToggle(expanded = expanded, onClick = onToggleExpand)
                ProjectColorDot(colorHex = project?.color, size = 10.dp)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(role = Role.Button, onClick = onFocusProject)
                        .handCursor(),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        title,
                        style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.SemiBold),
                        color = Theme[colors][textColor],
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        stringResource(Res.string.tasks_project_done_of, progress.done, progress.total),
                        style = Theme[typography][caption],
                        color = Theme[colors][textTertiary],
                        maxLines = 1,
                    )
                }
                if (project != null) {
                    ProjectActionsMenuButton(
                        project = project,
                        onEdit = { onEditProject(project) },
                        onAddTask = { onAddTaskToProject(project) },
                        onArchive = { onArchiveProject(project) },
                        onDelete = { onDeleteProject(project) },
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProjectSegmentedProgressBar(
                    progress = progress,
                    modifier = Modifier.weight(1f),
                    height = 6.dp,
                    rounded = true,
                )
                Text(
                    "${progress.percent}%",
                    style = Theme[typography][code].copy(fontSize = 11.sp),
                    color = Theme[colors][textSecondary],
                    singleLine = true,
                )
            }

            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                MiniBadge(text = healthText, backgroundColor = healthBg, contentColor = healthFg)
                if (projectDueEpochDay != null) {
                    DueDateBadge(
                        dueEpochDay = projectDueEpochDay,
                        todayEpochDay = todayEpochDay,
                        overdue = projectOverdue,
                        words = words,
                    )
                }
                node.participatingBots.take(2).forEach { bot ->
                    MiniBadge(
                        text = "@$bot",
                        backgroundColor = Theme[colors][well],
                        contentColor = Theme[colors][textTertiary],
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TreeWorkstreamRow(
    node: TreeWorkstreamNode,
    todayEpochDay: Long,
    words: TimeWords,
    replyBadge: TaskReplyBadge,
    selected: Boolean,
    busy: Boolean,
    running: Boolean,
    expanded: Boolean,
    wideLayout: Boolean,
    onToggleExpand: () -> Unit,
    onSelectTask: () -> Unit,
    onUpdateStatus: (String) -> Unit,
) {
    val root = node.root
    val isWaitingInput = replyBadge == TaskReplyBadge.WAITING_INPUT
    val isUnread = replyBadge == TaskReplyBadge.UNREAD || isWaitingInput
    val overdue = root.status != Task.STATUS_DONE &&
        node.effectiveDueEpochDay != null &&
        node.effectiveDueEpochDay < todayEpochDay
    val surfaceColor = Theme[colors][surface]
    val rowBg = when {
        selected -> Theme[colors][accentSoft].compositeOver(surfaceColor)
        isWaitingInput -> Theme[colors][dangerSoft].compositeOver(surfaceColor)
        isUnread -> Theme[colors][successSoft].compositeOver(surfaceColor)
        else -> surfaceColor
    }
    val edgeColor = when {
        selected -> Theme[colors][accent]
        isWaitingInput -> Theme[colors][danger]
        isUnread -> Theme[colors][success]
        else -> null
    }
    val diamondColor = displayStatusColor(node.displayStatus)

    if (wideLayout) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(rowBg)
                .leftEdgeAccentStripe(edgeColor)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (node.children.isNotEmpty()) {
                    ChevronToggle(expanded = expanded, onClick = onToggleExpand)
                } else {
                    Spacer(Modifier.size(22.dp))
                }
                if (busy || running) {
                    Spinner(Modifier.size(12.dp), color = Theme[colors][accent])
                } else {
                    StatusDiamond(color = diamondColor, size = 8.dp)
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(Theme[radii][radiusSmall]))
                        .clickable(role = Role.Button, onClick = onSelectTask)
                        .handCursor()
                        .padding(horizontal = 2.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        root.title,
                        style = Theme[typography][bodySmall].copy(
                            fontWeight = if (isUnread || node.children.isNotEmpty()) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = Theme[colors][textColor],
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isWaitingInput || isUnread) {
                        UnreadReviewIndicator(waitingInput = isWaitingInput)
                    }
                }
            }

            BotsPreviewCell(
                bots = root.assignedBots,
                modifier = Modifier.width(TREE_COL_BOTS_WIDTH),
            )

            DueDateCell(
                dueEpochDay = node.effectiveDueEpochDay,
                todayEpochDay = todayEpochDay,
                overdue = overdue,
                words = words,
                modifier = Modifier.width(TREE_COL_DUE_WIDTH),
            )

            Box(
                modifier = Modifier.width(TREE_COL_PROGRESS_WIDTH),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (node.totalCount > 0) {
                    SubtaskRatioIndicator(
                        doneCount = node.doneCount,
                        totalCount = node.totalCount,
                    )
                } else {
                    Text(
                        "—",
                        style = Theme[typography][caption],
                        color = Theme[colors][textMuted],
                    )
                }
            }

            Box(
                modifier = Modifier.width(TREE_COL_STATUS_WIDTH),
                contentAlignment = Alignment.CenterStart,
            ) {
                TaskStatusDropdownPill(
                    status = root.status,
                    busy = busy,
                    onSelectStatus = onUpdateStatus,
                )
            }

            Spacer(Modifier.width(TREE_COL_MENU_WIDTH))
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(rowBg)
                .leftEdgeAccentStripe(edgeColor)
                .padding(start = 18.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (node.children.isNotEmpty()) {
                    ChevronToggle(expanded = expanded, onClick = onToggleExpand)
                } else {
                    Spacer(Modifier.size(20.dp))
                }
                if (busy || running) {
                    Spinner(Modifier.size(12.dp), color = Theme[colors][accent])
                } else {
                    StatusDiamond(color = diamondColor, size = 8.dp)
                }
                Text(
                    root.title,
                    style = Theme[typography][bodySmall].copy(
                        fontWeight = if (isUnread || node.children.isNotEmpty()) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = Theme[colors][textColor],
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .clickable(role = Role.Button, onClick = onSelectTask)
                        .handCursor(),
                )
                if (isWaitingInput || isUnread) {
                    UnreadReviewIndicator(waitingInput = isWaitingInput)
                }
            }

            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 26.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                TaskStatusDropdownPill(
                    status = root.status,
                    busy = busy,
                    onSelectStatus = onUpdateStatus,
                )
                if (node.totalCount > 0) {
                    MiniBadge(
                        text = stringResource(Res.string.tasks_tree_subtasks_ratio, node.doneCount, node.totalCount),
                        backgroundColor = Theme[colors][surface3],
                        contentColor = Theme[colors][textSecondary],
                    )
                }
                if (node.effectiveDueEpochDay != null) {
                    DueDateBadge(
                        dueEpochDay = node.effectiveDueEpochDay,
                        todayEpochDay = todayEpochDay,
                        overdue = overdue,
                        words = words,
                    )
                }
                root.assignedBots.take(2).forEach { bot ->
                    MiniBadge(
                        text = "@$bot",
                        backgroundColor = Theme[colors][well],
                        contentColor = Theme[colors][textTertiary],
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TreeChildTaskRow(
    task: Task,
    todayEpochDay: Long,
    words: TimeWords,
    replyBadge: TaskReplyBadge,
    selected: Boolean,
    busy: Boolean,
    running: Boolean,
    wideLayout: Boolean,
    onSelectTask: () -> Unit,
    onUpdateStatus: (String) -> Unit,
) {
    val dueEpochDay = parseDueEpochDay(task.dueDate)
    val overdueDays = taskOverdueDays(task, todayEpochDay)
    val overdue = overdueDays > 0
    val isWaitingInput = replyBadge == TaskReplyBadge.WAITING_INPUT
    val isUnread = replyBadge == TaskReplyBadge.UNREAD || isWaitingInput
    val surfaceColor = Theme[colors][surface]
    val rowBg = when {
        selected -> Theme[colors][accentSoft].compositeOver(surfaceColor)
        isWaitingInput -> Theme[colors][dangerSoft].compositeOver(surfaceColor)
        isUnread -> Theme[colors][successSoft].compositeOver(surfaceColor)
        else -> surfaceColor
    }
    val edgeColor = when {
        selected -> Theme[colors][accent]
        isWaitingInput -> Theme[colors][danger]
        isUnread -> Theme[colors][success]
        else -> null
    }
    val dotColor = stateDotColor(task, overdueDays)

    if (wideLayout) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(rowBg)
                .leftEdgeAccentStripe(edgeColor)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 46.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (busy || running) {
                    Spinner(Modifier.size(11.dp), color = Theme[colors][accent])
                } else {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(dotColor))
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(Theme[radii][radiusSmall]))
                        .clickable(role = Role.Button, onClick = onSelectTask)
                        .handCursor()
                        .padding(horizontal = 2.dp, vertical = 1.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        task.title,
                        style = Theme[typography][bodySmall].copy(
                            fontWeight = if (isUnread) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = if (task.status == Task.STATUS_DONE) Theme[colors][textTertiary] else Theme[colors][textColor],
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isWaitingInput || isUnread) {
                        UnreadReviewIndicator(waitingInput = isWaitingInput)
                    }
                }
            }

            BotsPreviewCell(
                bots = task.assignedBots,
                modifier = Modifier.width(TREE_COL_BOTS_WIDTH),
            )

            DueDateCell(
                dueEpochDay = dueEpochDay,
                todayEpochDay = todayEpochDay,
                overdue = overdue,
                words = words,
                modifier = Modifier.width(TREE_COL_DUE_WIDTH),
            )

            Box(
                modifier = Modifier.width(TREE_COL_PROGRESS_WIDTH),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    "—",
                    style = Theme[typography][caption],
                    color = Theme[colors][textMuted],
                )
            }

            Box(
                modifier = Modifier.width(TREE_COL_STATUS_WIDTH),
                contentAlignment = Alignment.CenterStart,
            ) {
                TaskStatusDropdownPill(
                    status = task.status,
                    busy = busy,
                    onSelectStatus = onUpdateStatus,
                )
            }

            Spacer(Modifier.width(TREE_COL_MENU_WIDTH))
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(rowBg)
                .leftEdgeAccentStripe(edgeColor)
                .padding(start = 36.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (busy || running) {
                    Spinner(Modifier.size(11.dp), color = Theme[colors][accent])
                } else {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(dotColor))
                }
                Text(
                    task.title,
                    style = Theme[typography][bodySmall].copy(
                        fontWeight = if (isUnread) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                    color = if (task.status == Task.STATUS_DONE) Theme[colors][textTertiary] else Theme[colors][textColor],
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .clickable(role = Role.Button, onClick = onSelectTask)
                        .handCursor(),
                )
                if (isWaitingInput || isUnread) {
                    UnreadReviewIndicator(waitingInput = isWaitingInput)
                }
            }

            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                TaskStatusDropdownPill(
                    status = task.status,
                    busy = busy,
                    onSelectStatus = onUpdateStatus,
                )
                if (dueEpochDay != null) {
                    DueDateBadge(
                        dueEpochDay = dueEpochDay,
                        todayEpochDay = todayEpochDay,
                        overdue = overdue,
                        words = words,
                    )
                }
                task.assignedBots.take(2).forEach { bot ->
                    MiniBadge(
                        text = "@$bot",
                        backgroundColor = Theme[colors][well],
                        contentColor = Theme[colors][textTertiary],
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TasksRoadmapView(
    buckets: List<ProjectBucket>,
    unassignedLabel: String,
    todayEpochDay: Long,
    scale: PortfolioTimeScale,
    selectedTaskId: String?,
    wideLayout: Boolean,
    onSetScale: (PortfolioTimeScale) -> Unit,
    onSelectTask: (String?) -> Unit,
    onFocusProject: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val words = rememberTimeWords()
    val layout = remember(buckets, todayEpochDay, scale) {
        buildRoadmapLayout(buckets, todayEpochDay, scale)
    }
    val unscheduled = remember(buckets) {
        unscheduledRoadmapItems(buckets)
    }
    val hScroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var viewportWidthPx by remember { mutableIntStateOf(0) }

    fun todayScrollTargetPx(): Int {
        val todayPx = with(density) { (layout.todayOffset * layout.pxPerDay).dp.toPx() }
        val leadPx = if (viewportWidthPx > 0) {
            viewportWidthPx * 0.35f
        } else {
            with(density) { 180.dp.toPx() }
        }
        return (todayPx - leadPx).roundToInt().coerceAtLeast(0)
    }

    LaunchedEffect(scale, layout.startEpochDay, layout.todayOffset) {
        hScroll.scrollTo(todayScrollTargetPx())
    }

    val leftColWidth = if (wideLayout) 180.dp else 120.dp
    val timelineWidthDp = (layout.totalDays * layout.pxPerDay).dp
    val todayXDp = (layout.todayOffset * layout.pxPerDay).dp
    val scrollStepPx = with(density) { (if (wideLayout) 280.dp else 180.dp).toPx().roundToInt() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("tasks_roadmap_view"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Toolbar: Diamond legend + scale selector + horizontal navigation
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                LegendSwatch(
                    color = Theme[colors][success],
                    label = stringResource(Res.string.tasks_status_done),
                    diamond = true,
                )
                LegendSwatch(
                    color = Theme[colors][accent],
                    label = stringResource(Res.string.tasks_status_in_progress),
                    diamond = true,
                )
                LegendSwatch(
                    color = Theme[colors][danger],
                    label = stringResource(Res.string.tasks_tree_legend_overdue),
                    diamond = true,
                )
                LegendSwatch(
                    color = Theme[colors][textTertiary],
                    label = stringResource(Res.string.tasks_status_todo),
                    diamond = true,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .width(2.dp)
                            .height(12.dp)
                            .clip(CircleShape)
                            .background(Theme[colors][danger]),
                    )
                    Text(
                        stringResource(Res.string.tasks_roadmap_today),
                        style = Theme[typography][caption],
                        color = Theme[colors][danger],
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                ScaleChipsRow(scale = scale, onSetScale = onSetScale)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CompactNavIconButton(
                        icon = Lucide.ArrowLeft,
                        contentDescription = "Scroll earlier",
                        onClick = {
                            scope.launch {
                                hScroll.animateScrollTo((hScroll.value - scrollStepPx).coerceAtLeast(0))
                            }
                        },
                    )
                    Button(
                        text = stringResource(Res.string.tasks_roadmap_jump_today),
                        onClick = {
                            scope.launch {
                                hScroll.animateScrollTo(
                                    todayScrollTargetPx().coerceIn(0, hScroll.maxValue.coerceAtLeast(0)),
                                )
                            }
                        },
                        variant = ButtonVariant.Outline,
                        size = ButtonSize.Small,
                    )
                    CompactNavIconButton(
                        icon = Lucide.ArrowRight,
                        contentDescription = "Scroll later",
                        onClick = {
                            scope.launch {
                                hScroll.animateScrollTo(
                                    (hScroll.value + scrollStepPx).coerceAtMost(hScroll.maxValue.coerceAtLeast(0)),
                                )
                            }
                        },
                    )
                }
            }
        }

        if (!layout.hasDated) {
            val noteShape = RoundedCornerShape(Theme[radii][radiusMedium])
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(noteShape)
                    .background(Theme[colors][surface])
                    .border(1.dp, Theme[colors][stroke], noteShape)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                UnstyledIcon(
                    Lucide.Calendar,
                    contentDescription = null,
                    tint = Theme[colors][textTertiary],
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    stringResource(Res.string.tasks_roadmap_no_dated),
                    style = Theme[typography][bodySmall],
                    color = Theme[colors][textSecondary],
                )
            }
        }

        // Timeline Card
        val cardShape = RoundedCornerShape(Theme[radii][radiusLarge])
        val majorTickColor = Theme[colors][stroke]
        val minorTickColor = Theme[colors][stroke].copy(alpha = 0.45f)
        val todayLineColor = Theme[colors][danger]

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(Theme[colors][surface])
                .border(1.dp, Theme[colors][stroke], cardShape),
        ) {
            // Left pinned project column
            Column(modifier = Modifier.width(leftColWidth)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(ROADMAP_HEADER_HEIGHT)
                        .background(Theme[colors][surface2])
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        stringResource(Res.string.tasks_task_project).uppercase(),
                        style = Theme[typography][eyebrow],
                        color = Theme[colors][textTertiary],
                        singleLine = true,
                    )
                }
                HorizontalHairline()

                layout.rows.forEachIndexed { idx, row ->
                    val rowHeight = (row.laneCount * 42 + 12).dp
                    if (idx > 0) {
                        HorizontalHairline()
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(rowHeight)
                            .clickable(role = Role.Button) { onFocusProject(row.bucket.key) }
                            .handCursor()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ProjectColorDot(colorHex = row.bucket.project?.color, size = 9.dp)
                            Text(
                                row.bucket.project?.name ?: unassignedLabel,
                                style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.SemiBold),
                                color = Theme[colors][textColor],
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ProjectSegmentedProgressBar(
                                progress = row.progress,
                                modifier = Modifier.weight(1f),
                                height = 4.dp,
                                rounded = true,
                            )
                            Text(
                                "${row.progress.percent}%",
                                style = Theme[typography][code].copy(fontSize = 10.sp),
                                color = Theme[colors][textTertiary],
                                singleLine = true,
                            )
                        }
                    }
                }
            }

            // Vertical divider between pinned column and scrollable timeline
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(
                        ROADMAP_HEADER_HEIGHT +
                            1.dp +
                            layout.rows.fold(0.dp) { acc, r -> acc + (r.laneCount * 42 + 12).dp } +
                            maxOf(0, layout.rows.size - 1).dp,
                    )
                    .background(Theme[colors][stroke]),
            )

            // Right horizontally scrollable timeline
            Box(
                modifier = Modifier
                    .weight(1f)
                    .onSizeChanged { viewportWidthPx = it.width }
                    .horizontalScroll(hScroll),
            ) {
                Column(modifier = Modifier.width(timelineWidthDp)) {
                    // Header ticks + Today pill
                    Box(
                        modifier = Modifier
                            .width(timelineWidthDp)
                            .height(ROADMAP_HEADER_HEIGHT)
                            .background(Theme[colors][surface2])
                            .drawBehind {
                                layout.ticks.forEach { tick ->
                                    val x = (tick.dayOffset * layout.pxPerDay).dp.toPx()
                                    val startY = if (tick.major) 0f else size.height * 0.5f
                                    drawLine(
                                        color = if (tick.major) majorTickColor else minorTickColor,
                                        start = Offset(x, startY),
                                        end = Offset(x, size.height),
                                        strokeWidth = 1.dp.toPx(),
                                    )
                                }
                                val todayPx = todayXDp.toPx()
                                drawLine(
                                    color = todayLineColor,
                                    start = Offset(todayPx, 0f),
                                    end = Offset(todayPx, size.height),
                                    strokeWidth = 2.dp.toPx(),
                                )
                            },
                    ) {
                        layout.ticks.forEachIndexed { idx, tick ->
                            val tickX = (tick.dayOffset * layout.pxPerDay).dp
                            val prevTick = layout.ticks.getOrNull(idx - 1)
                            val (topLabel, bottomLabel) = formatRoadmapTickLabels(
                                tick = tick,
                                prevTick = prevTick,
                                scale = scale,
                                words = words,
                            )
                            Column(
                                modifier = Modifier
                                    .offset(x = tickX + 5.dp, y = 5.dp)
                                    .widthIn(max = 110.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                if (topLabel != null) {
                                    Text(
                                        topLabel,
                                        style = Theme[typography][caption].copy(
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = Theme[colors][textSecondary],
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                } else {
                                    Spacer(Modifier.height(14.dp))
                                }
                                Text(
                                    bottomLabel,
                                    style = Theme[typography][caption].copy(fontSize = 10.sp),
                                    color = Theme[colors][textTertiary],
                                    maxLines = 1,
                                )
                            }
                        }

                        // Today red pill
                        val pillX = (todayXDp - 22.dp).coerceIn(2.dp, (timelineWidthDp - 56.dp).coerceAtLeast(2.dp))
                        Text(
                            stringResource(Res.string.tasks_roadmap_today),
                            style = Theme[typography][caption].copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = Color.White,
                            maxLines = 1,
                            modifier = Modifier
                                .offset(x = pillX, y = 24.dp)
                                .clip(RoundedCornerShape(Theme[radii][radiusFull]))
                                .background(Theme[colors][danger])
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                    HorizontalHairline()

                    // Project tracks
                    layout.rows.forEachIndexed { idx, row ->
                        val rowHeight = (row.laneCount * 42 + 12).dp
                        if (idx > 0) {
                            HorizontalHairline()
                        }
                        Box(
                            modifier = Modifier
                                .width(timelineWidthDp)
                                .height(rowHeight)
                                .drawBehind {
                                    layout.ticks.forEach { tick ->
                                        val x = (tick.dayOffset * layout.pxPerDay).dp.toPx()
                                        drawLine(
                                            color = if (tick.major) majorTickColor.copy(alpha = 0.7f) else minorTickColor,
                                            start = Offset(x, 0f),
                                            end = Offset(x, size.height),
                                            strokeWidth = 1.dp.toPx(),
                                        )
                                    }
                                    val todayPx = todayXDp.toPx()
                                    drawLine(
                                        color = todayLineColor,
                                        start = Offset(todayPx, 0f),
                                        end = Offset(todayPx, size.height),
                                        strokeWidth = 2.dp.toPx(),
                                    )
                                },
                        ) {
                            row.marks.forEach { mark ->
                                val markX = (mark.dayOffset * layout.pxPerDay).dp
                                val markY = (6 + mark.lane * 42).dp
                                val clampedX = (markX - 6.dp).coerceIn(2.dp, (timelineWidthDp - 144.dp).coerceAtLeast(2.dp))
                                RoadmapMarkPill(
                                    mark = mark,
                                    words = words,
                                    selected = mark.task.id == selectedTaskId,
                                    onClick = { onSelectTask(mark.task.id) },
                                    modifier = Modifier.offset(x = clampedX, y = markY),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Unscheduled section below timeline
        val unscheduledCount = unscheduled.sumOf { it.second.size }
        if (unscheduledCount > 0) {
            val sectionShape = RoundedCornerShape(Theme[radii][radiusLarge])
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(sectionShape)
                    .background(Theme[colors][surface])
                    .border(1.dp, Theme[colors][stroke], sectionShape)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(Res.string.tasks_roadmap_unscheduled, unscheduledCount),
                        style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.SemiBold),
                        color = Theme[colors][textColor],
                    )
                    Text(
                        stringResource(Res.string.tasks_roadmap_unscheduled_hint),
                        style = Theme[typography][caption],
                        color = Theme[colors][textTertiary],
                    )
                }

                unscheduled.forEach { (bucket, items) ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ProjectColorDot(colorHex = bucket.project?.color, size = 8.dp)
                            Text(
                                bucket.project?.name ?: unassignedLabel,
                                style = Theme[typography][caption].copy(fontWeight = FontWeight.SemiBold),
                                color = Theme[colors][textSecondary],
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                items.size.toString(),
                                style = Theme[typography][code].copy(fontSize = 11.sp),
                                color = Theme[colors][textTertiary],
                            )
                        }

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            items.forEach { task ->
                                val selected = task.id == selectedTaskId
                                val chipShape = RoundedCornerShape(Theme[radii][radiusMedium])
                                val surfaceColor = Theme[colors][surface]
                                val fill = if (selected) {
                                    Theme[colors][accentSoft].compositeOver(surfaceColor)
                                } else {
                                    Theme[colors][surface2]
                                }
                                val border = if (selected) Theme[colors][accent] else Theme[colors][stroke]
                                Row(
                                    modifier = Modifier
                                        .widthIn(min = 120.dp, max = 240.dp)
                                        .clip(chipShape)
                                        .background(fill)
                                        .border(if (selected) 1.5.dp else 1.dp, border, chipShape)
                                        .clickable(role = Role.Button) { onSelectTask(task.id) }
                                        .handCursor()
                                        .padding(horizontal = 9.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(stateDotColor(task, 0)),
                                    )
                                    Text(
                                        task.title,
                                        style = Theme[typography][caption].copy(fontWeight = FontWeight.Medium),
                                        color = Theme[colors][textColor],
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    task.assignedBots.firstOrNull()?.let { bot ->
                                        Text(
                                            "@$bot",
                                            style = Theme[typography][caption].copy(fontSize = 10.sp),
                                            color = Theme[colors][textTertiary],
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RoadmapMarkPill(
    mark: RoadmapMark,
    words: TimeWords,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColor = displayStatusColor(mark.displayStatus)
    val surfaceColor = Theme[colors][surface]
    val shape = RoundedCornerShape(Theme[radii][radiusSmall])
    val fill = when {
        selected -> Theme[colors][accentSoft].compositeOver(surfaceColor)
        mark.displayStatus == "overdue" -> Theme[colors][dangerSoft].compositeOver(surfaceColor)
        else -> Theme[colors][surface2]
    }
    val borderColor = if (selected) Theme[colors][accent] else statusColor.copy(alpha = 0.45f)
    val dueLabel = formatShortDueLabel(mark.dueEpochDay, words)
    val metaLabel = if (mark.childTotalCount > 0) {
        "$dueLabel · ${mark.childDoneCount}/${mark.childTotalCount}"
    } else {
        dueLabel
    }

    Row(
        modifier = modifier
            .height(34.dp)
            .widthIn(min = 84.dp, max = 148.dp)
            .clip(shape)
            .background(fill)
            .border(if (selected) 1.5.dp else 1.dp, borderColor, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .handCursor()
            .padding(horizontal = 7.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusDiamond(color = statusColor, size = 8.dp)
        Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
            Text(
                mark.task.title,
                style = Theme[typography][caption].copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = Theme[colors][textColor],
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                metaLabel,
                style = Theme[typography][caption].copy(fontSize = 10.sp),
                color = if (mark.displayStatus == "overdue") Theme[colors][danger] else Theme[colors][textTertiary],
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TasksLandingMatrixView(
    tasks: List<Task>,
    projects: List<TaskProject>,
    unassignedProjectLabel: String,
    todayEpochDay: Long,
    scale: PortfolioTimeScale,
    group: LandingMatrixGroup,
    compact: Boolean,
    replyBadges: Map<String, TaskReplyBadge>,
    selectedTaskId: String?,
    busyTaskIds: Set<String>,
    runningTaskIds: Set<String>,
    wideLayout: Boolean,
    onSetScale: (PortfolioTimeScale) -> Unit,
    onSetGroup: (LandingMatrixGroup) -> Unit,
    onToggleCompact: () -> Unit,
    onSelectTask: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val words = rememberTimeWords()
    val unassignedBotLabel = stringResource(Res.string.tasks_filter_no_bot)
    val cols = remember(scale, todayEpochDay) {
        buildTimeColumns(scale, todayEpochDay)
    }
    val lanes = remember(
        tasks,
        projects,
        cols,
        group,
        todayEpochDay,
        unassignedProjectLabel,
        unassignedBotLabel,
        replyBadges,
    ) {
        buildLandingMatrix(
            tasks = tasks,
            projects = projects,
            cols = cols,
            group = group,
            todayEpochDay = todayEpochDay,
            unassignedProjectLabel = unassignedProjectLabel,
            unassignedBotLabel = unassignedBotLabel,
            replyBadges = replyBadges,
        )
    }
    val projectById = remember(projects) { projects.associateBy { it.id } }
    var collapsedLaneKeys by remember { mutableStateOf(emptySet<String>()) }
    var expandedCellKeys by remember { mutableStateOf(emptySet<String>()) }

    val colWidth = if (wideLayout) 224.dp else 198.dp
    val colSpacing = 8.dp
    val totalGridWidth = colWidth * cols.size + colSpacing * maxOf(0, cols.size - 1)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("tasks_landing_view"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Toolbar: Group-by + Compact toggle on left, Scale chips on right
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(Res.string.tasks_landing_group_by),
                    style = Theme[typography][caption],
                    color = Theme[colors][textTertiary],
                    modifier = Modifier.padding(end = 2.dp),
                )
                Chip(
                    text = stringResource(Res.string.tasks_landing_group_bot),
                    selected = group == LandingMatrixGroup.BOT,
                    onClick = { onSetGroup(LandingMatrixGroup.BOT) },
                )
                Chip(
                    text = stringResource(Res.string.tasks_landing_group_project),
                    selected = group == LandingMatrixGroup.PROJECT,
                    onClick = { onSetGroup(LandingMatrixGroup.PROJECT) },
                )
                Chip(
                    text = stringResource(Res.string.tasks_landing_group_none),
                    selected = group == LandingMatrixGroup.NONE,
                    onClick = { onSetGroup(LandingMatrixGroup.NONE) },
                )
                Chip(
                    text = stringResource(Res.string.tasks_landing_compact),
                    selected = compact,
                    onClick = onToggleCompact,
                )
            }

            ScaleChipsRow(scale = scale, onSetScale = onSetScale)
        }

        if (lanes.isEmpty()) {
            InlineEmptyCard(
                title = stringResource(Res.string.tasks_landing_empty),
                body = null,
            )
            return
        }

        val hScroll = rememberScrollState()
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(hScroll),
        ) {
            Column(
                modifier = Modifier.width(totalGridWidth),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Column header row
                Row(horizontalArrangement = Arrangement.spacedBy(colSpacing)) {
                    cols.forEach { col ->
                        val colCount = lanes.sumOf { it.cells[col.key]?.size ?: 0 }
                        val barColor = when (col.kind) {
                            TimeColumnKind.OVERDUE -> Theme[colors][danger]
                            TimeColumnKind.PERIOD -> Theme[colors][accent]
                            TimeColumnKind.LATER -> Theme[colors][textTertiary]
                            TimeColumnKind.NO_DUE -> Theme[colors][strokeStrong]
                        }
                        val headerShape = RoundedCornerShape(Theme[radii][radiusMedium])
                        val primaryLabel = landingColumnPrimaryLabel(col, scale, words)
                        val hintLabel = landingColumnHintLabel(col, scale, words)

                        Column(
                            modifier = Modifier
                                .width(colWidth)
                                .clip(headerShape)
                                .background(Theme[colors][surface])
                                .border(1.dp, Theme[colors][stroke], headerShape),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .background(barColor),
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        primaryLabel,
                                        style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.SemiBold),
                                        color = if (col.kind == TimeColumnKind.OVERDUE && colCount > 0) {
                                            Theme[colors][danger]
                                        } else {
                                            Theme[colors][textColor]
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        colCount.toString(),
                                        style = Theme[typography][code].copy(fontSize = 11.sp),
                                        color = if (col.kind == TimeColumnKind.OVERDUE && colCount > 0) {
                                            Theme[colors][danger]
                                        } else {
                                            Theme[colors][textTertiary]
                                        },
                                        singleLine = true,
                                    )
                                }
                                if (hintLabel != null) {
                                    Text(
                                        hintLabel,
                                        style = Theme[typography][caption].copy(fontSize = 11.sp),
                                        color = Theme[colors][textTertiary],
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                // Swimlanes
                lanes.forEach { lane ->
                    val collapsed = group != LandingMatrixGroup.NONE && lane.key in collapsedLaneKeys
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (group != LandingMatrixGroup.NONE) {
                            val laneHeaderShape = RoundedCornerShape(Theme[radii][radiusMedium])
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(laneHeaderShape)
                                    .background(Theme[colors][surface2])
                                    .border(1.dp, Theme[colors][stroke], laneHeaderShape)
                                    .clickable(role = Role.Button) {
                                        collapsedLaneKeys = if (lane.key in collapsedLaneKeys) {
                                            collapsedLaneKeys - lane.key
                                        } else {
                                            collapsedLaneKeys + lane.key
                                        }
                                    }
                                    .handCursor()
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                UnstyledIcon(
                                    if (collapsed) Lucide.ChevronRight else Lucide.ChevronDown,
                                    contentDescription = null,
                                    tint = Theme[colors][textSecondary],
                                    modifier = Modifier.size(15.dp),
                                )
                                when (group) {
                                    LandingMatrixGroup.PROJECT -> ProjectColorDot(
                                        colorHex = lane.projectColor,
                                        size = 9.dp,
                                    )
                                    LandingMatrixGroup.BOT -> UnstyledIcon(
                                        Lucide.Bot,
                                        contentDescription = null,
                                        tint = Theme[colors][textSecondary],
                                        modifier = Modifier.size(14.dp),
                                    )
                                    LandingMatrixGroup.NONE -> Unit
                                }
                                Text(
                                    lane.label,
                                    style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.SemiBold),
                                    color = Theme[colors][textColor],
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                MiniBadge(
                                    text = stringResource(Res.string.tasks_landing_lane_open, lane.openCount),
                                    backgroundColor = Theme[colors][surface3],
                                    contentColor = Theme[colors][textSecondary],
                                )
                                if (lane.overdueCount > 0) {
                                    MiniBadge(
                                        text = stringResource(Res.string.tasks_landing_lane_overdue, lane.overdueCount),
                                        backgroundColor = Theme[colors][dangerSoft],
                                        contentColor = Theme[colors][danger],
                                    )
                                }
                            }
                        }

                        if (!collapsed) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(colSpacing),
                                verticalAlignment = Alignment.Top,
                            ) {
                                cols.forEach { col ->
                                    val cellTasks = lane.cells[col.key].orEmpty()
                                    val cellKey = "${lane.key}:${col.key}"
                                    val cellExpanded = cellKey in expandedCellKeys
                                    val visibleTasks = if (cellExpanded) {
                                        cellTasks
                                    } else {
                                        cellTasks.take(LANDING_CELL_PREVIEW_LIMIT)
                                    }
                                    val extraCount = (cellTasks.size - visibleTasks.size).coerceAtLeast(0)
                                    val cellShape = RoundedCornerShape(Theme[radii][radiusMedium])

                                    Column(
                                        modifier = Modifier
                                            .width(colWidth)
                                            .clip(cellShape)
                                            .background(Theme[colors][surface])
                                            .border(1.dp, Theme[colors][stroke], cellShape)
                                            .padding(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
                                    ) {
                                        if (cellTasks.isEmpty()) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(if (compact) 24.dp else 36.dp),
                                            )
                                        } else {
                                            visibleTasks.forEach { task ->
                                                val taskProject = task.projectId?.let { projectById[it] }
                                                LandingTaskCard(
                                                    task = task,
                                                    projectName = taskProject?.name ?: unassignedProjectLabel,
                                                    projectColor = taskProject?.color,
                                                    showProject = !compact && group != LandingMatrixGroup.PROJECT,
                                                    compact = compact,
                                                    todayEpochDay = todayEpochDay,
                                                    words = words,
                                                    replyBadge = replyBadges[task.id] ?: TaskReplyBadge.NONE,
                                                    selected = task.id == selectedTaskId,
                                                    busy = task.id in busyTaskIds,
                                                    running = task.id in runningTaskIds ||
                                                        task.agentState == TaskContext.STATE_RUNNING,
                                                    onClick = { onSelectTask(task.id) },
                                                )
                                            }

                                            if (extraCount > 0 || (cellExpanded && cellTasks.size > LANDING_CELL_PREVIEW_LIMIT)) {
                                                val toggleLabel = if (cellExpanded) {
                                                    stringResource(Res.string.tasks_show_fewer_tasks)
                                                } else {
                                                    stringResource(Res.string.tasks_show_more_tasks, extraCount)
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(Theme[radii][radiusSmall]))
                                                        .clickable(role = Role.Button) {
                                                            expandedCellKeys = if (cellExpanded) {
                                                                expandedCellKeys - cellKey
                                                            } else {
                                                                expandedCellKeys + cellKey
                                                            }
                                                        }
                                                        .handCursor()
                                                        .padding(vertical = 4.dp),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Text(
                                                        toggleLabel,
                                                        style = Theme[typography][caption].copy(fontWeight = FontWeight.Medium),
                                                        color = Theme[colors][accentText],
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LandingTaskCard(
    task: Task,
    projectName: String,
    projectColor: String?,
    showProject: Boolean,
    compact: Boolean,
    todayEpochDay: Long,
    words: TimeWords,
    replyBadge: TaskReplyBadge,
    selected: Boolean,
    busy: Boolean,
    running: Boolean,
    onClick: () -> Unit,
) {
    val dueEpochDay = parseDueEpochDay(task.dueDate)
    val overdueDays = taskOverdueDays(task, todayEpochDay)
    val overdue = overdueDays > 0
    val isWaitingInput = replyBadge == TaskReplyBadge.WAITING_INPUT
    val isUnread = replyBadge == TaskReplyBadge.UNREAD || isWaitingInput
    val isRisk = task.status == Task.STATUS_BLOCKED || overdue
    val surfaceColor = Theme[colors][surface]
    val shape = RoundedCornerShape(Theme[radii][radiusSmall])
    val fill = when {
        selected -> Theme[colors][accentSoft].compositeOver(surfaceColor)
        isWaitingInput -> Theme[colors][dangerSoft].compositeOver(surfaceColor)
        isRisk -> Theme[colors][dangerSoft].compositeOver(surfaceColor)
        isUnread -> Theme[colors][successSoft].compositeOver(surfaceColor)
        else -> Theme[colors][surface2]
    }
    val borderColor = when {
        selected -> Theme[colors][accent]
        isWaitingInput -> Theme[colors][danger]
        isRisk -> Theme[colors][danger].copy(alpha = 0.45f)
        isUnread -> Theme[colors][success].copy(alpha = 0.55f)
        else -> Theme[colors][stroke]
    }
    val dotColor = stateDotColor(task, overdueDays)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(fill)
            .border(if (selected) 1.5.dp else 1.dp, borderColor, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .handCursor()
            .padding(horizontal = 8.dp, vertical = if (compact) 5.dp else 7.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 4.dp),
    ) {
        if (showProject) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProjectColorDot(colorHex = projectColor, size = 6.dp)
                Text(
                    projectName,
                    style = Theme[typography][caption].copy(fontSize = 10.sp),
                    color = Theme[colors][textTertiary],
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (busy || running) {
                Spinner(Modifier.size(11.dp), color = Theme[colors][accent])
            } else {
                Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
            }
            Text(
                task.title,
                style = Theme[typography][if (compact) caption else bodySmall].copy(
                    fontWeight = if (isUnread) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = Theme[colors][textColor],
                maxLines = if (compact) 1 else 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (isWaitingInput || isUnread) {
                UnreadReviewIndicator(waitingInput = isWaitingInput)
            }
        }

        val hasMeta = dueEpochDay != null || task.assignedBots.isNotEmpty()
        if (hasMeta) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (overdue) {
                    Text(
                        stringResource(Res.string.tasks_overdue_days, overdueDays),
                        style = Theme[typography][caption].copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = Theme[colors][danger],
                        maxLines = 1,
                    )
                } else if (dueEpochDay != null) {
                    val label = if (dueEpochDay == todayEpochDay) {
                        stringResource(Res.string.tasks_due_today)
                    } else {
                        formatShortDueLabel(dueEpochDay, words)
                    }
                    Text(
                        label,
                        style = Theme[typography][caption].copy(
                            fontSize = 10.sp,
                            fontWeight = if (dueEpochDay == todayEpochDay) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = if (dueEpochDay == todayEpochDay) Theme[colors][warning] else Theme[colors][textTertiary],
                        maxLines = 1,
                    )
                }
                task.assignedBots.take(if (compact) 1 else 2).forEach { bot ->
                    Text(
                        "@$bot",
                        style = Theme[typography][caption].copy(fontSize = 10.sp),
                        color = Theme[colors][textTertiary],
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun ScaleChipsRow(
    scale: PortfolioTimeScale,
    onSetScale: (PortfolioTimeScale) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Chip(
            text = stringResource(Res.string.tasks_scale_week),
            selected = scale == PortfolioTimeScale.WEEK,
            onClick = { onSetScale(PortfolioTimeScale.WEEK) },
        )
        Chip(
            text = stringResource(Res.string.tasks_scale_month),
            selected = scale == PortfolioTimeScale.MONTH,
            onClick = { onSetScale(PortfolioTimeScale.MONTH) },
        )
        Chip(
            text = stringResource(Res.string.tasks_scale_quarter),
            selected = scale == PortfolioTimeScale.QUARTER,
            onClick = { onSetScale(PortfolioTimeScale.QUARTER) },
        )
    }
}

@Composable
private fun CompactNavIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val shape = CircleShape
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(shape)
            .border(1.dp, Theme[colors][strokeStrong], shape)
            .clickable(role = Role.Button, onClick = onClick)
            .handCursor()
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        UnstyledIcon(
            icon,
            contentDescription = null,
            tint = Theme[colors][textSecondary],
            modifier = Modifier.size(14.dp),
        )
    }
}

@Composable
private fun ChevronToggle(
    expanded: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(RoundedCornerShape(Theme[radii][radiusSmall]))
            .clickable(role = Role.Button, onClick = onClick)
            .handCursor(),
        contentAlignment = Alignment.Center,
    ) {
        UnstyledIcon(
            if (expanded) Lucide.ChevronDown else Lucide.ChevronRight,
            contentDescription = null,
            tint = Theme[colors][textSecondary],
            modifier = Modifier.size(14.dp),
        )
    }
}

@Composable
private fun StatusDiamond(
    color: Color,
    size: Dp = 8.dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.size(size + 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(size)
                .rotate(45f)
                .clip(RoundedCornerShape(1.5.dp))
                .background(color),
        )
    }
}

@Composable
private fun LegendSwatch(
    color: Color,
    label: String,
    diamond: Boolean = false,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (diamond) {
            StatusDiamond(color = color, size = 7.dp)
        } else {
            Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        }
        Text(
            label,
            style = Theme[typography][caption],
            color = Theme[colors][textSecondary],
            singleLine = true,
        )
    }
}

@Composable
private fun BotsPreviewCell(
    bots: List<String>,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier, contentAlignment = Alignment.CenterStart) {
        if (bots.isEmpty()) {
            Text(
                "—",
                style = Theme[typography][caption],
                color = Theme[colors][textMuted],
            )
        } else {
            val preview = if (bots.size == 1) {
                "@${bots.first()}"
            } else {
                "@${bots.first()} +${bots.size - 1}"
            }
            Text(
                preview,
                style = Theme[typography][caption],
                color = Theme[colors][textSecondary],
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DueDateCell(
    dueEpochDay: Long?,
    todayEpochDay: Long,
    overdue: Boolean,
    words: TimeWords,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier, contentAlignment = Alignment.CenterStart) {
        if (dueEpochDay == null) {
            Text(
                "—",
                style = Theme[typography][caption],
                color = Theme[colors][textMuted],
            )
        } else {
            val isToday = dueEpochDay == todayEpochDay && !overdue
            val label = if (isToday) {
                stringResource(Res.string.tasks_due_today)
            } else {
                formatShortDueLabel(dueEpochDay, words)
            }
            val color = when {
                overdue -> Theme[colors][danger]
                isToday -> Theme[colors][warning]
                else -> Theme[colors][textSecondary]
            }
            Text(
                label,
                style = Theme[typography][caption].copy(
                    fontWeight = if (overdue || isToday) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DueDateBadge(
    dueEpochDay: Long,
    todayEpochDay: Long,
    overdue: Boolean,
    words: TimeWords,
) {
    val isToday = dueEpochDay == todayEpochDay && !overdue
    val label = if (isToday) {
        stringResource(Res.string.tasks_due_today)
    } else {
        formatShortDueLabel(dueEpochDay, words)
    }
    val (bg, fg) = when {
        overdue -> Theme[colors][dangerSoft] to Theme[colors][danger]
        isToday -> Theme[colors][warningSoft] to Theme[colors][warning]
        else -> Theme[colors][surface3] to Theme[colors][textTertiary]
    }
    MiniBadge(text = label, backgroundColor = bg, contentColor = fg)
}

@Composable
private fun SubtaskRatioIndicator(
    doneCount: Int,
    totalCount: Int,
) {
    val ratio = if (totalCount > 0) (doneCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f) else 0f
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(Res.string.tasks_tree_subtasks_ratio, doneCount, totalCount),
            style = Theme[typography][caption].copy(fontSize = 11.sp),
            color = Theme[colors][textSecondary],
            maxLines = 1,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(4.dp)
                .clip(CircleShape)
                .background(Theme[colors][surface3]),
        ) {
            if (ratio > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(ratio)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Theme[colors][success]),
                )
            }
        }
    }
}

@Composable
private fun TaskStatusDropdownPill(
    status: String,
    busy: Boolean,
    onSelectStatus: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val (bg, fg) = when (status) {
        Task.STATUS_DONE -> Theme[colors][successSoft] to Theme[colors][success]
        Task.STATUS_IN_PROGRESS -> Theme[colors][accentSoft] to Theme[colors][accentText]
        Task.STATUS_BLOCKED -> Theme[colors][dangerSoft] to Theme[colors][danger]
        else -> Theme[colors][surface3] to Theme[colors][textSecondary]
    }
    val shape = RoundedCornerShape(Theme[radii][radiusFull])

    DropdownMenu(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        alignment = AnchorAlignment.End,
        modifier = modifier,
        items = {
            MenuChoice(
                text = stringResource(Res.string.tasks_status_todo),
                icon = Lucide.Circle,
                selected = status == Task.STATUS_TODO,
                onClick = {
                    expanded = false
                    if (status != Task.STATUS_TODO) onSelectStatus(Task.STATUS_TODO)
                },
            )
            MenuChoice(
                text = stringResource(Res.string.tasks_status_in_progress),
                icon = Lucide.CircleDot,
                selected = status == Task.STATUS_IN_PROGRESS,
                onClick = {
                    expanded = false
                    if (status != Task.STATUS_IN_PROGRESS) onSelectStatus(Task.STATUS_IN_PROGRESS)
                },
            )
            MenuChoice(
                text = taskStatusLabel(Task.STATUS_BLOCKED),
                icon = Lucide.CircleAlert,
                selected = status == Task.STATUS_BLOCKED,
                onClick = {
                    expanded = false
                    if (status != Task.STATUS_BLOCKED) onSelectStatus(Task.STATUS_BLOCKED)
                },
            )
            MenuChoice(
                text = stringResource(Res.string.tasks_status_done),
                icon = Lucide.CircleCheck,
                selected = status == Task.STATUS_DONE,
                onClick = {
                    expanded = false
                    if (status != Task.STATUS_DONE) onSelectStatus(Task.STATUS_DONE)
                },
            )
        },
        anchor = {
            Row(
                modifier = Modifier
                    .clip(shape)
                    .background(bg)
                    .clickable(enabled = !busy, role = Role.Button) { expanded = true }
                    .handCursor(!busy)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    localizedTaskStatusLabel(status),
                    style = Theme[typography][labelStyle].copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                UnstyledIcon(
                    Lucide.ChevronDown,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(11.dp),
                )
            }
        },
    )
}

@Composable
private fun localizedTaskStatusLabel(status: String): String = when (status) {
    Task.STATUS_IN_PROGRESS -> stringResource(Res.string.tasks_status_in_progress)
    Task.STATUS_BLOCKED -> taskStatusLabel(Task.STATUS_BLOCKED)
    Task.STATUS_DONE -> stringResource(Res.string.tasks_status_done)
    else -> stringResource(Res.string.tasks_status_todo)
}

@Composable
private fun projectHealthBadge(progress: ProjectProgressSummary): Triple<String, Color, Color> = when {
    progress.total > 0 && progress.done >= progress.total -> Triple(
        stringResource(Res.string.tasks_status_done),
        Theme[colors][successSoft],
        Theme[colors][success],
    )
    progress.overdue > 0 -> Triple(
        stringResource(Res.string.tasks_tree_legend_overdue),
        Theme[colors][dangerSoft],
        Theme[colors][danger],
    )
    progress.inProgress > 0 || progress.done > 0 -> Triple(
        stringResource(Res.string.tasks_status_in_progress),
        Theme[colors][accentSoft],
        Theme[colors][accentText],
    )
    else -> Triple(
        stringResource(Res.string.tasks_status_todo),
        Theme[colors][surface3],
        Theme[colors][textSecondary],
    )
}

@Composable
private fun displayStatusColor(status: String): Color = when (status) {
    "done" -> Theme[colors][success]
    "overdue" -> Theme[colors][danger]
    "in_progress" -> Theme[colors][accent]
    else -> Theme[colors][textTertiary]
}

@Composable
private fun HorizontalHairline(alpha: Float = 1f) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(Theme[colors][stroke].copy(alpha = alpha)),
    )
}

@Composable
private fun InlineEmptyCard(
    title: String,
    body: String?,
) {
    val shape = RoundedCornerShape(Theme[radii][radiusLarge])
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Theme[colors][surface])
            .border(1.dp, Theme[colors][stroke], shape)
            .padding(horizontal = 20.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            title,
            style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.SemiBold),
            color = Theme[colors][textSecondary],
        )
        if (!body.isNullOrBlank()) {
            Text(
                body,
                style = Theme[typography][caption],
                color = Theme[colors][textTertiary],
            )
        }
    }
}

private fun formatRoadmapTickLabels(
    tick: RoadmapTick,
    prevTick: RoadmapTick?,
    scale: PortfolioTimeScale,
    words: TimeWords,
): Pair<String?, String> {
    val monthShort = words.monthsShort.getOrElse(tick.month - 1) { tick.month.toString() }
    val day2 = tick.dayOfMonth.toString().padStart(2, '0')
    val month2 = tick.month.toString().padStart(2, '0')
    return when (scale) {
        PortfolioTimeScale.WEEK -> {
            val showTop = prevTick == null || prevTick.month != tick.month || prevTick.year != tick.year
            val top = if (showTop) "$monthShort ${tick.year}" else null
            top to "$day2/$month2"
        }
        PortfolioTimeScale.MONTH -> {
            if (tick.major) {
                "$monthShort ${tick.year}" to "01"
            } else {
                null to day2
            }
        }
        PortfolioTimeScale.QUARTER -> {
            val top = if (tick.major) "Q${tick.quarter}/${tick.year}" else null
            top to monthShort
        }
    }
}

@Composable
private fun landingColumnPrimaryLabel(
    col: TimeColumn,
    scale: PortfolioTimeScale,
    words: TimeWords,
): String = when (col.kind) {
    TimeColumnKind.OVERDUE -> stringResource(Res.string.tasks_landing_col_overdue)
    TimeColumnKind.LATER -> stringResource(Res.string.tasks_landing_col_later)
    TimeColumnKind.NO_DUE -> stringResource(Res.string.tasks_landing_col_no_due)
    TimeColumnKind.PERIOD -> {
        val from = col.fromEpochDay
        val to = col.toEpochDay
        when (scale) {
            PortfolioTimeScale.WEEK -> {
                if (from != null && to != null) {
                    "${formatShortDueLabel(from, words)} – ${formatShortDueLabel(to, words)}"
                } else {
                    col.key
                }
            }
            PortfolioTimeScale.MONTH -> {
                if (from != null) {
                    val (y, m, _) = civilDateFromEpochDay(from)
                    val monthShort = words.monthsShort.getOrElse(m - 1) { m.toString() }
                    "$monthShort $y"
                } else {
                    col.key
                }
            }
            PortfolioTimeScale.QUARTER -> {
                if (from != null) {
                    val (y, m, _) = civilDateFromEpochDay(from)
                    val quarter = ((m - 1) / 3) + 1
                    "Q$quarter $y"
                } else {
                    col.key
                }
            }
        }
    }
}

@Composable
private fun landingColumnHintLabel(
    col: TimeColumn,
    scale: PortfolioTimeScale,
    words: TimeWords,
): String? = when (col.kind) {
    TimeColumnKind.PERIOD -> when (scale) {
        PortfolioTimeScale.WEEK -> when (col.periodIndex) {
            0 -> stringResource(Res.string.tasks_landing_hint_this_week)
            1 -> stringResource(Res.string.tasks_landing_hint_next_week)
            else -> null
        }
        PortfolioTimeScale.MONTH -> when (col.periodIndex) {
            0 -> stringResource(Res.string.tasks_landing_hint_this_month)
            1 -> stringResource(Res.string.tasks_landing_hint_next_month)
            else -> null
        }
        PortfolioTimeScale.QUARTER -> when (col.periodIndex) {
            0 -> stringResource(Res.string.tasks_landing_hint_this_quarter)
            1 -> stringResource(Res.string.tasks_landing_hint_next_quarter)
            else -> null
        }
    }
    TimeColumnKind.LATER -> col.fromEpochDay?.let {
        stringResource(Res.string.tasks_landing_hint_from, formatShortDueLabel(it, words))
    }
    TimeColumnKind.OVERDUE, TimeColumnKind.NO_DUE -> null
}
