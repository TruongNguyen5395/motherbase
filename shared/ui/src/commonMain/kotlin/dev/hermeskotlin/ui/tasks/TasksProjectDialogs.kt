package dev.hermeskotlin.ui.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Archive
import com.composables.icons.lucide.ArchiveRestore
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.Ellipsis
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Pencil
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.RotateCcw
import com.composables.icons.lucide.Trash2
import com.composeunstyled.Text
import com.composeunstyled.UnstyledIcon
import com.composeunstyled.theme.Theme
import dev.hermeskotlin.core.bots.Bot
import dev.hermeskotlin.core.projects.Project
import dev.hermeskotlin.core.tasks.TaskProject
import dev.hermeskotlin.designsystem.accent
import dev.hermeskotlin.designsystem.bodySmall
import dev.hermeskotlin.designsystem.caption
import dev.hermeskotlin.designsystem.colors
import dev.hermeskotlin.designsystem.components.Button
import dev.hermeskotlin.designsystem.components.ButtonSize
import dev.hermeskotlin.designsystem.components.ButtonVariant
import dev.hermeskotlin.designsystem.components.Chip
import dev.hermeskotlin.designsystem.components.Dialog
import dev.hermeskotlin.designsystem.components.DropdownMenu
import dev.hermeskotlin.designsystem.components.MenuAction
import dev.hermeskotlin.designsystem.components.Spinner
import dev.hermeskotlin.designsystem.components.TextField
import dev.hermeskotlin.designsystem.components.handCursor
import dev.hermeskotlin.designsystem.danger
import dev.hermeskotlin.designsystem.label as labelStyle
import dev.hermeskotlin.designsystem.radii
import dev.hermeskotlin.designsystem.radiusMedium
import dev.hermeskotlin.designsystem.radiusSmall
import dev.hermeskotlin.designsystem.stroke
import dev.hermeskotlin.designsystem.success
import dev.hermeskotlin.designsystem.surface2
import dev.hermeskotlin.designsystem.text as textColor
import dev.hermeskotlin.designsystem.textSecondary
import dev.hermeskotlin.designsystem.textTertiary
import dev.hermeskotlin.designsystem.typography
import dev.hermeskotlin.ui.resources.Res
import dev.hermeskotlin.ui.resources.chat_close
import dev.hermeskotlin.ui.resources.common_cancel
import dev.hermeskotlin.ui.resources.rooms_create
import dev.hermeskotlin.ui.resources.tasks_completed_retry
import dev.hermeskotlin.ui.resources.tasks_new_project
import dev.hermeskotlin.ui.resources.tasks_project_actions
import dev.hermeskotlin.ui.resources.tasks_project_add_task
import dev.hermeskotlin.ui.resources.tasks_project_archive
import dev.hermeskotlin.ui.resources.tasks_project_archive_confirm_body
import dev.hermeskotlin.ui.resources.tasks_project_archive_confirm_title
import dev.hermeskotlin.ui.resources.tasks_project_archive_short
import dev.hermeskotlin.ui.resources.tasks_project_archived_empty
import dev.hermeskotlin.ui.resources.tasks_project_archived_empty_body
import dev.hermeskotlin.ui.resources.tasks_project_archived_stats
import dev.hermeskotlin.ui.resources.tasks_project_archived_subtitle
import dev.hermeskotlin.ui.resources.tasks_project_archived_title
import dev.hermeskotlin.ui.resources.tasks_project_bots
import dev.hermeskotlin.ui.resources.tasks_project_color
import dev.hermeskotlin.ui.resources.tasks_project_delete
import dev.hermeskotlin.ui.resources.tasks_project_delete_confirm_body
import dev.hermeskotlin.ui.resources.tasks_project_delete_confirm_title
import dev.hermeskotlin.ui.resources.tasks_project_delete_short
import dev.hermeskotlin.ui.resources.tasks_project_delete_type_name
import dev.hermeskotlin.ui.resources.tasks_project_description
import dev.hermeskotlin.ui.resources.tasks_project_due_date
import dev.hermeskotlin.ui.resources.tasks_project_edit
import dev.hermeskotlin.ui.resources.tasks_project_folder
import dev.hermeskotlin.ui.resources.tasks_project_name
import dev.hermeskotlin.ui.resources.tasks_project_restore
import dev.hermeskotlin.ui.resources.tasks_project_save
import org.jetbrains.compose.resources.stringResource

internal val PROJECT_COLOR_PRESETS: List<String> = listOf(
    "#3B82F6",
    "#10B981",
    "#F59E0B",
    "#F43F5E",
    "#8B5CF6",
    "#06B6D4",
)

@Composable
internal fun ProjectColorDot(
    colorHex: String?,
    size: Dp = 10.dp,
    modifier: Modifier = Modifier,
) {
    val dotColor = parseHexColorLong(colorHex)?.let { Color(it) } ?: Theme[colors][textTertiary]
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(dotColor, CircleShape),
    )
}

@Composable
internal fun ProjectSegmentedProgressBar(
    progress: ProjectProgressSummary,
    modifier: Modifier = Modifier,
    height: Dp = 3.dp,
    rounded: Boolean = false,
) {
    val trackModifier = modifier
        .fillMaxWidth()
        .height(height)
        .let { if (rounded) it.clip(CircleShape) else it }
        .background(Theme[colors][stroke])

    if (progress.total <= 0) {
        Box(trackModifier)
        return
    }

    val doneCount = progress.done.coerceAtLeast(0)
    val inProgressCount = progress.inProgress.coerceAtLeast(0)
    val overdueCount = progress.overdue.coerceAtLeast(0)
    val todoCount = progress.todo.coerceAtLeast(0)
    val accounted = doneCount + inProgressCount + overdueCount + todoCount
    val remainder = (progress.total - accounted).coerceAtLeast(0)

    if (accounted == 0 && remainder == 0) {
        Box(trackModifier)
        return
    }

    Row(trackModifier) {
        if (doneCount > 0) {
            Box(
                Modifier
                    .weight(doneCount.toFloat())
                    .fillMaxHeight()
                    .background(Theme[colors][success]),
            )
        }
        if (inProgressCount > 0) {
            Box(
                Modifier
                    .weight(inProgressCount.toFloat())
                    .fillMaxHeight()
                    .background(Theme[colors][accent]),
            )
        }
        if (overdueCount > 0) {
            Box(
                Modifier
                    .weight(overdueCount.toFloat())
                    .fillMaxHeight()
                    .background(Theme[colors][danger]),
            )
        }
        if (todoCount > 0) {
            Box(
                Modifier
                    .weight(todoCount.toFloat())
                    .fillMaxHeight()
                    .background(Theme[colors][textTertiary].copy(alpha = 0.28f)),
            )
        }
        if (remainder > 0) {
            Spacer(
                Modifier
                    .weight(remainder.toFloat())
                    .fillMaxHeight(),
            )
        }
    }
}

@Composable
internal fun ProjectActionsMenuButton(
    project: TaskProject,
    onEdit: () -> Unit,
    onAddTask: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember(project.id) { mutableStateOf(false) }
    val actionsDesc = stringResource(Res.string.tasks_project_actions)
    val buttonShape = RoundedCornerShape(Theme[radii][radiusSmall])

    DropdownMenu(
        expanded = menuOpen,
        onExpandedChange = { menuOpen = it },
        modifier = modifier,
        items = {
            MenuAction(
                text = stringResource(Res.string.tasks_project_edit),
                icon = Lucide.Pencil,
                onClick = {
                    menuOpen = false
                    onEdit()
                },
            )
            MenuAction(
                text = stringResource(Res.string.tasks_project_add_task),
                icon = Lucide.Plus,
                onClick = {
                    menuOpen = false
                    onAddTask()
                },
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp)
                    .height(1.dp)
                    .background(Theme[colors][stroke]),
            )
            MenuAction(
                text = stringResource(Res.string.tasks_project_archive),
                icon = Lucide.Archive,
                onClick = {
                    menuOpen = false
                    onArchive()
                },
            )
            MenuAction(
                text = stringResource(Res.string.tasks_project_delete),
                icon = Lucide.Trash2,
                onClick = {
                    menuOpen = false
                    onDelete()
                },
            )
        },
    ) {
        Box(
            Modifier
                .testTag("project_menu_${project.id}")
                .size(28.dp)
                .clip(buttonShape)
                .clickable(role = Role.Button) { menuOpen = true }
                .handCursor(),
            contentAlignment = Alignment.Center,
        ) {
            UnstyledIcon(
                Lucide.Ellipsis,
                contentDescription = actionsDesc,
                tint = Theme[colors][textSecondary],
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProjectFormDialog(
    editing: TaskProject?,
    hermesProjects: List<Project>,
    bots: List<Bot>,
    onDismiss: () -> Unit,
    onSubmit: (
        name: String,
        description: String?,
        dueDate: String?,
        color: String?,
        hermesProjectId: String?,
        workspaceCwd: String?,
        defaultBots: List<String>,
    ) -> Unit,
) {
    key(editing?.id) {
        val nameState = rememberTextFieldState(editing?.name.orEmpty())
        val descState = rememberTextFieldState(editing?.description.orEmpty())
        val dueDateState = rememberTextFieldState(
            editing?.dueDate?.trim()?.takeIf { it.isNotEmpty() }?.take(10).orEmpty(),
        )
        val folderState = rememberTextFieldState(editing?.workspaceCwd.orEmpty())
        var selectedColor by remember { mutableStateOf(editing?.color?.trim()?.takeIf { it.isNotEmpty() }) }
        var pickedHermesId by remember { mutableStateOf(editing?.hermesProjectId?.trim()?.takeIf { it.isNotEmpty() }) }
        val selectedBots = remember {
            mutableStateListOf<String>().apply {
                editing?.defaultBots?.let { addAll(it) }
            }
        }
        val selectableHermes = remember(hermesProjects) {
            hermesProjects.filterNot { it.isNoProject || it.isAuto }
        }
        val visibleBots = remember(bots) { bots.filterNot { it.meta.hidden } }
        val colorSwatches = remember(editing?.color) {
            val current = editing?.color?.trim()?.takeIf { parseHexColorLong(it) != null }
            if (current != null && PROJECT_COLOR_PRESETS.none { it.equals(current, ignoreCase = true) }) {
                PROJECT_COLOR_PRESETS + current
            } else {
                PROJECT_COLOR_PRESETS
            }
        }

        Dialog(
            visible = true,
            onDismissRequest = onDismiss,
            title = stringResource(if (editing != null) Res.string.tasks_project_edit else Res.string.tasks_new_project),
            maxWidth = 480.dp,
            actions = {
                Button(
                    text = stringResource(Res.string.common_cancel),
                    onClick = onDismiss,
                    variant = ButtonVariant.Ghost,
                )
                Button(
                    text = stringResource(if (editing != null) Res.string.tasks_project_save else Res.string.rooms_create),
                    onClick = {
                        onSubmit(
                            nameState.text.toString().trim(),
                            descState.text.toString().trim().ifEmpty { null },
                            dueDateState.text.toString().trim().ifEmpty { null },
                            selectedColor,
                            pickedHermesId,
                            folderState.text.toString().trim().ifEmpty { null },
                            selectedBots.toList(),
                        )
                    },
                    modifier = Modifier.testTag("project_form_submit"),
                    enabled = nameState.text.toString().isNotBlank(),
                )
            },
        ) {
            Column(
                Modifier
                    .testTag("project_form_dialog")
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextField(
                    state = nameState,
                    label = stringResource(Res.string.tasks_project_name),
                    autofocus = true,
                )
                TextField(
                    state = descState,
                    label = stringResource(Res.string.tasks_project_description),
                    singleLine = false,
                    maxLines = 3,
                )
                TextField(
                    state = dueDateState,
                    label = stringResource(Res.string.tasks_project_due_date),
                    placeholder = "YYYY-MM-DD",
                    singleLine = true,
                    clearable = true,
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(Res.string.tasks_project_color),
                        style = Theme[typography][labelStyle],
                        color = Theme[colors][textSecondary],
                        modifier = Modifier.padding(start = 4.dp),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        colorSwatches.forEach { hex ->
                            val swatchColor = parseHexColorLong(hex)?.let { Color(it) } ?: Theme[colors][accent]
                            val isSelected = selectedColor?.equals(hex, ignoreCase = true) == true
                            Box(
                                Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(swatchColor, CircleShape)
                                    .then(
                                        if (isSelected) {
                                            Modifier.border(2.dp, Theme[colors][textColor], CircleShape)
                                        } else {
                                            Modifier.border(1.dp, Theme[colors][stroke], CircleShape)
                                        },
                                    )
                                    .semantics {
                                        this.selected = isSelected
                                        this.contentDescription = hex
                                    }
                                    .clickable(role = Role.Button) {
                                        selectedColor = if (isSelected) null else hex
                                    }
                                    .handCursor(),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (isSelected) {
                                    UnstyledIcon(
                                        Lucide.Check,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                TextField(
                    state = folderState,
                    label = stringResource(Res.string.tasks_project_folder),
                )
                if (selectableHermes.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        selectableHermes.forEach { proj ->
                            Chip(
                                text = proj.label,
                                selected = pickedHermesId == proj.id,
                                onClick = {
                                    if (pickedHermesId == proj.id) {
                                        pickedHermesId = null
                                    } else {
                                        pickedHermesId = proj.id
                                        if (folderState.text.toString().isBlank() && !proj.path.isNullOrBlank()) {
                                            folderState.setTextAndPlaceCursorAtEnd(proj.path.orEmpty())
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
                if (visibleBots.isNotEmpty()) {
                    Text(
                        stringResource(Res.string.tasks_project_bots),
                        style = Theme[typography][labelStyle],
                        color = Theme[colors][textSecondary],
                        modifier = Modifier.padding(start = 4.dp),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        visibleBots.forEach { bot ->
                            val on = bot.name in selectedBots
                            Chip(
                                text = "@${bot.name}",
                                selected = on,
                                onClick = {
                                    if (on) selectedBots.remove(bot.name) else selectedBots.add(bot.name)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ArchiveProjectConfirmDialog(
    project: TaskProject,
    openTaskCount: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    Dialog(
        visible = true,
        onDismissRequest = onDismiss,
        title = stringResource(Res.string.tasks_project_archive_confirm_title, project.name),
        message = stringResource(Res.string.tasks_project_archive_confirm_body, openTaskCount),
        actions = {
            Button(
                text = stringResource(Res.string.common_cancel),
                onClick = onDismiss,
                variant = ButtonVariant.Ghost,
            )
            Button(
                text = stringResource(Res.string.tasks_project_archive_short),
                onClick = onConfirm,
                modifier = Modifier.testTag("archive_project_confirm"),
                variant = ButtonVariant.Primary,
            )
        },
    )
}

@Composable
internal fun DeleteProjectConfirmDialog(
    project: TaskProject,
    totalTaskCount: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    key(project.id) {
        val confirmState = rememberTextFieldState("")
        val matches = confirmState.text.toString().trim() == project.name.trim()

        Dialog(
            visible = true,
            onDismissRequest = onDismiss,
            title = stringResource(Res.string.tasks_project_delete_confirm_title, project.name),
            message = stringResource(Res.string.tasks_project_delete_confirm_body, totalTaskCount),
            actions = {
                Button(
                    text = stringResource(Res.string.common_cancel),
                    onClick = onDismiss,
                    variant = ButtonVariant.Ghost,
                )
                Button(
                    text = stringResource(Res.string.tasks_project_delete_short),
                    onClick = onConfirm,
                    modifier = Modifier.testTag("delete_project_confirm"),
                    variant = ButtonVariant.Danger,
                    enabled = matches,
                )
            },
        ) {
            TextField(
                state = confirmState,
                label = stringResource(Res.string.tasks_project_delete_type_name, project.name),
                placeholder = project.name,
                singleLine = true,
                autofocus = true,
            )
        }
    }
}

@Composable
internal fun ArchivedProjectsDialog(
    archivedProjects: List<TaskProject>,
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    onRestore: (TaskProject) -> Unit,
    onRequestDelete: (TaskProject) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        visible = true,
        onDismissRequest = onDismiss,
        title = stringResource(Res.string.tasks_project_archived_title),
        message = stringResource(Res.string.tasks_project_archived_subtitle),
        maxWidth = 540.dp,
        actions = {
            Button(
                text = stringResource(Res.string.chat_close),
                onClick = onDismiss,
                variant = ButtonVariant.Ghost,
            )
        },
    ) {
        when {
            loading && archivedProjects.isEmpty() -> {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Spinner(Modifier.size(24.dp))
                }
            }
            error != null && archivedProjects.isEmpty() -> {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.Start,
                ) {
                    Text(
                        error,
                        style = Theme[typography][bodySmall],
                        color = Theme[colors][danger],
                    )
                    Button(
                        text = stringResource(Res.string.tasks_completed_retry),
                        onClick = onRetry,
                        variant = ButtonVariant.Outline,
                        size = ButtonSize.Small,
                        leadingIcon = Lucide.RotateCcw,
                    )
                }
            }
            archivedProjects.isEmpty() -> {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        stringResource(Res.string.tasks_project_archived_empty),
                        style = Theme[typography][labelStyle].copy(fontWeight = FontWeight.SemiBold),
                        color = Theme[colors][textColor],
                    )
                    Text(
                        stringResource(Res.string.tasks_project_archived_empty_body),
                        style = Theme[typography][bodySmall],
                        color = Theme[colors][textSecondary],
                    )
                }
            }
            else -> {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (error != null) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                error,
                                style = Theme[typography][caption],
                                color = Theme[colors][danger],
                                modifier = Modifier.weight(1f),
                            )
                            Button(
                                text = stringResource(Res.string.tasks_completed_retry),
                                onClick = onRetry,
                                variant = ButtonVariant.Ghost,
                                size = ButtonSize.Small,
                                leadingIcon = Lucide.RotateCcw,
                            )
                        }
                    }
                    archivedProjects.forEach { proj ->
                        ArchivedProjectRow(
                            project = proj,
                            onRestore = { onRestore(proj) },
                            onRequestDelete = { onRequestDelete(proj) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ArchivedProjectRow(
    project: TaskProject,
    onRestore: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val cardShape = RoundedCornerShape(Theme[radii][radiusMedium])
    val stats = project.taskStats
    val done = (stats?.done ?: 0).coerceAtLeast(0)
    val total = (stats?.total ?: 0).coerceAtLeast(done)
    val open = (stats?.open ?: (total - done)).coerceAtLeast(0)
    val archivedDate = project.archivedAt?.trim()?.takeIf { it.length >= 10 }?.take(10)

    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(Theme[colors][surface2], cardShape)
            .border(1.dp, Theme[colors][stroke], cardShape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        val compact = maxWidth < 380.dp
        val infoContent = @Composable { infoModifier: Modifier ->
            Row(
                infoModifier,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProjectColorDot(colorHex = project.color, size = 10.dp)
                Column(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            project.name,
                            style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.SemiBold),
                            color = Theme[colors][textColor],
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (archivedDate != null) {
                            Text(
                                archivedDate,
                                style = Theme[typography][caption],
                                color = Theme[colors][textTertiary],
                                maxLines = 1,
                            )
                        }
                    }
                    Text(
                        stringResource(Res.string.tasks_project_archived_stats, done, total, open),
                        style = Theme[typography][caption],
                        color = Theme[colors][textSecondary],
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        val actionButtons = @Composable {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    text = stringResource(Res.string.tasks_project_restore),
                    onClick = onRestore,
                    modifier = Modifier.testTag("restore_project_${project.id}"),
                    variant = ButtonVariant.Outline,
                    size = ButtonSize.Small,
                    leadingIcon = Lucide.ArchiveRestore,
                )
                Button(
                    text = stringResource(Res.string.tasks_project_delete_short),
                    onClick = onRequestDelete,
                    modifier = Modifier.testTag("delete_archived_project_${project.id}"),
                    variant = ButtonVariant.Ghost,
                    size = ButtonSize.Small,
                    leadingIcon = Lucide.Trash2,
                )
            }
        }

        if (compact) {
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                infoContent(Modifier.fillMaxWidth())
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    actionButtons()
                }
            }
        } else {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                infoContent(Modifier.weight(1f))
                actionButtons()
            }
        }
    }
}
