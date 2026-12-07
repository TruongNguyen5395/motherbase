package dev.hermeskotlin.ui.sessions

import dev.hermeskotlin.ui.PageFoot

import dev.hermeskotlin.designsystem.components.handCursor
import dev.hermeskotlin.ui.CopyableOnDesktop
import dev.hermeskotlin.ui.Shortcut
import dev.hermeskotlin.ui.ShortcutHandler
import dev.hermeskotlin.ui.isDesktop
import dev.hermeskotlin.ui.keysLabel
import dev.hermeskotlin.designsystem.components.ButtonVariant
import dev.hermeskotlin.designsystem.components.Tooltip
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import dev.hermeskotlin.designsystem.components.verticalScrollWithBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.CornerUpLeft
import com.composables.icons.lucide.HardDrive
import com.composables.icons.lucide.Hash
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Mail
import com.composables.icons.lucide.MessageCircle
import com.composables.icons.lucide.MessageSquare
import com.composables.icons.lucide.Send
import com.composeunstyled.Text
import com.composeunstyled.UnstyledIcon
import com.composeunstyled.theme.Theme
import dev.hermeskotlin.core.cron.DeliveryTarget
import dev.hermeskotlin.core.cron.Routines
import dev.hermeskotlin.core.inbox.Follow
import dev.hermeskotlin.core.profiles.Profile
import dev.hermeskotlin.designsystem.accentSoft
import dev.hermeskotlin.designsystem.accentText
import dev.hermeskotlin.designsystem.bodySmall
import dev.hermeskotlin.designsystem.caption
import dev.hermeskotlin.designsystem.colors
import dev.hermeskotlin.designsystem.components.Button
import dev.hermeskotlin.designsystem.components.ButtonSize
import dev.hermeskotlin.designsystem.components.MinTouchTarget
import dev.hermeskotlin.designsystem.components.SegmentedControl
import dev.hermeskotlin.designsystem.components.Switch
import dev.hermeskotlin.designsystem.components.TextField
import dev.hermeskotlin.designsystem.danger
import dev.hermeskotlin.designsystem.label
import dev.hermeskotlin.designsystem.radii
import dev.hermeskotlin.designsystem.radiusMedium
import dev.hermeskotlin.designsystem.stroke
import dev.hermeskotlin.designsystem.surface
import dev.hermeskotlin.designsystem.text
import dev.hermeskotlin.designsystem.textSecondary
import dev.hermeskotlin.designsystem.textTertiary
import dev.hermeskotlin.designsystem.typography
import dev.hermeskotlin.ui.resources.*
import org.jetbrains.compose.resources.stringResource

/**
 * The form for a new or existing scheduled job. The schedule is free text that the gateway parses,
 * so the presets just fill it in; anything Hermes's `/cron` accepts works here too. For a bot's
 * routine ([routineOf] names the bot) the name is needed, as Bot Mode lists routines by it.
 */
@Composable
internal fun JobEditorPage(
    editor: JobEditor,
    prompt: TextFieldState,
    schedule: TextFieldState,
    name: TextFieldState,
    deliveryTargets: List<DeliveryTarget>,
    onSetDeliver: (String) -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit,
    routineOf: String? = null,
    profiles: List<Profile> = emptyList(),
    onSetProfile: (String?) -> Unit = {},
    script: TextFieldState? = null,
    onSetNoAgent: (Boolean) -> Unit = {},
    model: TextFieldState? = null,
    skills: TextFieldState? = null,
    repeat: TextFieldState? = null,
    timezone: TextFieldState? = null,
    graceMinutes: TextFieldState? = null,
    onSetCatchUp: (Boolean) -> Unit = {},
    onSetFailureDeliver: (String) -> Unit = {},
    followingAvailable: Boolean = false,
    onSetFollow: (Follow) -> Unit = {},
) {
    val routine = routineOf != null
    val targets = if (deliveryTargets.none { it.id == editor.deliver }) {
        deliveryTargets + DeliveryTarget(id = editor.deliver)
    } else {
        deliveryTargets
    }
    val hasAdvancedFields = model != null || skills != null || repeat != null || timezone != null || graceMinutes != null
    val advancedCount = listOf(
        !model?.text.isNullOrBlank(),
        !skills?.text.isNullOrBlank(),
        !repeat?.text.isNullOrBlank(),
        !timezone?.text.isNullOrBlank(),
        !graceMinutes?.text.isNullOrBlank(),
        editor.catchUp,
        editor.failureDeliver.isNotBlank(),
        !editor.noAgent && !script?.text.isNullOrBlank(),
    ).count { it }
    var advancedExpanded by remember(editor.jobId, editor.jobProfile) { mutableStateOf(false) }

    ShortcutHandler(enabled = !editor.saving) { (it == Shortcut.Save).also { save -> if (save) onSave() } }
    Column(Modifier.fillMaxSize()) {
        SubpageHeader(
            stringResource(
                when {
                    editor.isNew && routine -> Res.string.sessions_new_routine
                    editor.isNew -> Res.string.sessions_new_job
                    routine -> Res.string.sessions_edit_routine
                    else -> Res.string.sessions_edit_job
                },
            ),
            onBack = onClose,
        )
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .imePadding()
                .verticalScrollWithBar()
                .then(if (isDesktop) Modifier.wrapContentWidth(Alignment.Start).widthIn(max = 672.dp) else Modifier)
                .padding(start = 16.dp, end = 16.dp, bottom = PageFoot),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (editor.isNew && !routine && profiles.size >= 2) {
                val activeProfile = editor.profile ?: profiles.firstOrNull { it.isDefault }?.name ?: profiles.first().name
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(Res.string.sessions_job_agent),
                        style = Theme[typography][label],
                        color = Theme[colors][textSecondary],
                        modifier = Modifier.padding(start = 4.dp),
                    )
                    FlowRow(
                        Modifier.selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        profiles.forEach { prof ->
                            Choice(
                                selected = activeProfile == prof.name,
                                onClick = { if (!editor.saving) onSetProfile(prof.name) },
                                shape = CircleShape,
                            ) { tint, weight ->
                                Text(
                                    prof.label,
                                    style = Theme[typography][bodySmall].copy(fontSize = 13.sp, fontWeight = weight),
                                    color = tint,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
            if (script != null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(Res.string.sessions_job_mode),
                        style = Theme[typography][label],
                        color = Theme[colors][textSecondary],
                        modifier = Modifier.padding(start = 4.dp),
                    )
                    val agentLabel = stringResource(Res.string.sessions_job_mode_agent)
                    val scriptLabel = stringResource(Res.string.sessions_job_mode_script)
                    SegmentedControl(
                        options = listOf(false, true),
                        selected = editor.noAgent,
                        onSelect = { if (!editor.saving) onSetNoAgent(it) },
                        enabled = !editor.saving,
                        optionLabel = { if (it) scriptLabel else agentLabel },
                    )
                }
            }
            if (editor.noAgent && script != null) {
                TextField(
                    state = script,
                    label = stringResource(Res.string.sessions_job_script),
                    placeholder = "scripts/check.py",
                    supportingText = stringResource(Res.string.sessions_job_script_hint),
                    enabled = !editor.saving,
                    autofocus = editor.isNew,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )
            } else {
                TextField(
                    state = prompt,
                    label = stringResource(Res.string.sessions_job_prompt),
                    placeholder = stringResource(Res.string.sessions_job_prompt_example),
                    supportingText = routineOf?.let { stringResource(Res.string.sessions_routine_prompt_hint, it) }
                        ?: stringResource(Res.string.sessions_job_prompt_hint),
                    singleLine = false,
                    maxLines = 8,
                    enabled = !editor.saving,
                    autofocus = editor.isNew,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val scheduleRaw = schedule.text.toString().trim()
                val parsedSchedule = remember(scheduleRaw) { readableSchedule(scheduleRaw) }
                TextField(
                    state = schedule,
                    label = stringResource(Res.string.sessions_job_schedule),
                    placeholder = "every 30m",
                    supportingText = stringResource(
                        if (editor.isNew) Res.string.sessions_job_schedule_hint_new else Res.string.sessions_job_schedule_hint_edit,
                    ),
                    enabled = !editor.saving,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )
                if (scheduleRaw.isNotEmpty() && parsedSchedule !is ReadableSchedule.AsIs) {
                    Text(
                        stringResource(Res.string.sessions_schedule_preview, readableScheduleText(scheduleRaw)),
                        style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.Medium),
                        color = Theme[colors][accentText],
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
                FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SCHEDULE_PRESETS.forEach { (label, value) ->
                        Choice(selected = schedule.text.toString() == value, onClick = { schedule.setTextAndPlaceCursorAtEnd(value) }, shape = CircleShape) { tint, weight ->
                            Text(stringResource(label), style = Theme[typography][bodySmall].copy(fontSize = 13.sp, fontWeight = weight), color = tint, maxLines = 1)
                        }
                    }
                }
            }
            TextField(
                state = name,
                label = stringResource(Res.string.sessions_project_name),
                placeholder = stringResource(if (routine) Res.string.sessions_routine_name_example else Res.string.sessions_optional),
                enabled = !editor.saving,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.sessions_deliver_to), style = Theme[typography][label], color = Theme[colors][textSecondary], modifier = Modifier.padding(start = 4.dp))
                DeliverTiles(targets, selected = editor.deliver, onSelect = onSetDeliver, botLabel = routineOf)
                targets.firstOrNull { it.id == editor.deliver && !it.homeTargetSet }?.let {
                    Text(
                        stringResource(Res.string.sessions_deliver_no_home, it.name),
                        style = Theme[typography][bodySmall],
                        color = Theme[colors][textSecondary],
                    )
                }
                if (editor.deliver == Routines.BOT_CHAT_DELIVERY) {
                    Text(
                        stringResource(Res.string.sessions_deliver_bot_chat_detail, botChatName(routineOf)),
                        style = Theme[typography][bodySmall],
                        color = Theme[colors][textSecondary],
                    )
                }
            }
            if (followingAvailable && editor.follow != null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(Res.string.sessions_job_inbox_reports),
                        style = Theme[typography][label],
                        color = Theme[colors][textSecondary],
                        modifier = Modifier.padding(start = 4.dp),
                    )
                    val offLabel = stringResource(Res.string.sessions_job_inbox_off)
                    val quietLabel = stringResource(Res.string.sessions_job_inbox_quiet)
                    val notifyLabel = stringResource(Res.string.sessions_job_inbox_notify)
                    SegmentedControl(
                        options = Follow.entries,
                        selected = editor.follow,
                        onSelect = { if (!editor.saving) onSetFollow(it) },
                        enabled = !editor.saving,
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
            if (hasAdvancedFields) {
                val advShape = RoundedCornerShape(Theme[radii][radiusMedium])
                Column(
                    Modifier
                        .fillMaxWidth()
                        .border(1.dp, Theme[colors][stroke], advShape)
                        .clip(advShape)
                        .background(Theme[colors][surface]),
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .handCursor()
                            .clickable { advancedExpanded = !advancedExpanded }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        UnstyledIcon(
                            if (advancedExpanded) Lucide.ChevronDown else Lucide.ChevronRight,
                            contentDescription = null,
                            tint = Theme[colors][textTertiary],
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            stringResource(Res.string.sessions_job_advanced),
                            style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.Medium),
                            color = Theme[colors][text],
                            modifier = Modifier.weight(1f),
                        )
                        if (advancedCount > 0) {
                            Text(
                                advancedCount.toString(),
                                style = Theme[typography][caption].copy(fontWeight = FontWeight.SemiBold),
                                color = Theme[colors][accentText],
                                modifier = Modifier
                                    .background(Theme[colors][accentSoft], CircleShape)
                                    .padding(horizontal = 7.dp, vertical = 1.dp),
                            )
                        }
                    }
                    if (advancedExpanded) {
                        Column(
                            Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (!editor.noAgent && script != null) {
                                TextField(
                                    state = script,
                                    label = stringResource(Res.string.sessions_job_script),
                                    placeholder = stringResource(Res.string.sessions_optional),
                                    supportingText = stringResource(Res.string.sessions_job_script_hint),
                                    enabled = !editor.saving,
                                )
                            }
                            if (model != null && (!editor.noAgent || model.text.isNotBlank())) {
                                TextField(
                                    state = model,
                                    label = stringResource(Res.string.sessions_job_model),
                                    placeholder = stringResource(Res.string.sessions_optional),
                                    enabled = !editor.saving,
                                )
                            }
                            if (skills != null && (!editor.noAgent || skills.text.isNotBlank())) {
                                TextField(
                                    state = skills,
                                    label = stringResource(Res.string.sessions_job_skills),
                                    placeholder = stringResource(Res.string.sessions_optional),
                                    supportingText = stringResource(Res.string.sessions_job_skills_hint),
                                    enabled = !editor.saving,
                                )
                            }
                            if (repeat != null) {
                                TextField(
                                    state = repeat,
                                    label = stringResource(Res.string.sessions_job_repeat),
                                    placeholder = stringResource(Res.string.sessions_optional),
                                    supportingText = stringResource(Res.string.sessions_job_repeat_hint),
                                    enabled = !editor.saving,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                                )
                            }
                            if (timezone != null) {
                                TextField(
                                    state = timezone,
                                    label = stringResource(Res.string.sessions_job_timezone),
                                    placeholder = "UTC",
                                    enabled = !editor.saving,
                                )
                            }
                            if (graceMinutes != null) {
                                TextField(
                                    state = graceMinutes,
                                    label = stringResource(Res.string.sessions_job_grace_minutes),
                                    placeholder = stringResource(Res.string.sessions_optional),
                                    enabled = !editor.saving,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                                )
                            }
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(advShape)
                                    .toggleable(
                                        value = editor.catchUp,
                                        enabled = !editor.saving,
                                        role = Role.Switch,
                                        onValueChange = onSetCatchUp,
                                    )
                                    .padding(vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    stringResource(Res.string.sessions_job_catch_up),
                                    style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.Medium),
                                    color = Theme[colors][text],
                                    modifier = Modifier.weight(1f),
                                )
                                Switch(editor.catchUp)
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    stringResource(Res.string.sessions_job_failure_deliver),
                                    style = Theme[typography][label],
                                    color = Theme[colors][textSecondary],
                                    modifier = Modifier.padding(start = 2.dp),
                                )
                                val botChat = botChatName(routineOf)
                                val localLabel = stringResource(Res.string.sessions_delivery_local)
                                val failTargets = if (editor.failureDeliver.isNotBlank() && targets.none { it.id == editor.failureDeliver }) {
                                    targets + DeliveryTarget(id = editor.failureDeliver)
                                } else {
                                    targets
                                }
                                FlowRow(
                                    Modifier.selectableGroup(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Choice(
                                        selected = editor.failureDeliver.isBlank(),
                                        onClick = { if (!editor.saving) onSetFailureDeliver("") },
                                        shape = CircleShape,
                                    ) { tint, weight ->
                                        Text(
                                            stringResource(Res.string.sessions_optional),
                                            style = Theme[typography][bodySmall].copy(fontSize = 12.5.sp, fontWeight = weight),
                                            color = tint,
                                            maxLines = 1,
                                        )
                                    }
                                    failTargets.forEach { target ->
                                        Choice(
                                            selected = editor.failureDeliver == target.id,
                                            onClick = { if (!editor.saving) onSetFailureDeliver(target.id) },
                                            shape = CircleShape,
                                        ) { tint, weight ->
                                            Text(
                                                deliveryLabel(target.id, failTargets, botChat = botChat, local = localLabel),
                                                style = Theme[typography][bodySmall].copy(fontSize = 12.5.sp, fontWeight = weight),
                                                color = tint,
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
            editor.error?.let { error ->
                val reason = error.text()
                CopyableOnDesktop { Text(reason, style = Theme[typography][bodySmall], color = Theme[colors][danger]) }
            }
            val saveLabel = stringResource(
                when {
                    !editor.isNew -> Res.string.sessions_save
                    routine -> Res.string.sessions_schedule_routine
                    else -> Res.string.sessions_schedule_job
                },
            )
            if (isDesktop) {
                // A desktop form ends as a desktop dialog does: Cancel, then the main action, at the end of the line.
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    Button(stringResource(Res.string.common_cancel), onClick = onClose, variant = ButtonVariant.Ghost, enabled = !editor.saving)
                    Tooltip(keysLabel("Ctrl+S")) {
                        Button(
                            saveLabel,
                            onClick = onSave,
                            leadingIcon = Lucide.Check,
                            loading = editor.saving,
                            modifier = Modifier.widthIn(min = 120.dp),
                        )
                    }
                }
            } else {
                Button(
                    saveLabel,
                    onClick = onSave,
                    leadingIcon = Lucide.Check,
                    loading = editor.saving,
                    size = ButtonSize.Large,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
        }
    }
}

/**
 * Where runs go, as tiles of an icon over the name: as many to a row (up to four) as fit at least 88dp
 * wide at the user's font size. A long name, like one chat's id, gets a row of its own.
 */
@Composable
private fun DeliverTiles(targets: List<DeliveryTarget>, selected: String, onSelect: (String) -> Unit, botLabel: String?) {
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val botChat = botChatName(botLabel)
    val local = stringResource(Res.string.sessions_delivery_local)
    val labels = targets.associate { it.id to deliveryLabel(it.id, targets, botChat = botChat, local = local) }
    val (wide, narrow) = targets.partition { labels.getValue(it.id).length > 14 }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val perRow = ((maxWidth + 6.dp) / (88.dp * fontScale + 6.dp)).toInt().coerceIn(1, 4)
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            (narrow.chunked(perRow) + wide.map { listOf(it) }).forEach { row ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { target ->
                        Choice(
                            selected = target.id == selected,
                            onClick = { onSelect(target.id) },
                            shape = RoundedCornerShape(Theme[radii][radiusMedium]),
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            horizontalPadding = 6.dp,
                        ) { tint, weight ->
                            Column(
                                Modifier.padding(vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                UnstyledIcon(targetIcon(target.id), contentDescription = null, tint = tint, modifier = Modifier.size(17.dp))
                                Text(
                                    labels.getValue(target.id),
                                    style = Theme[typography][caption].copy(fontSize = 12.sp, fontWeight = if (weight == FontWeight.Normal) FontWeight.Medium else weight),
                                    color = tint,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                    // Empty slots keep the last row's tiles the same width as the rest; a wide one fills its row.
                    if (row.first() in narrow) repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/**
 * A choice among several, ringed in the accent when picked. Its content is given the color and weight to
 * draw in: the accent text, semibold, when picked, else the secondary text.
 */
@Composable
private fun Choice(
    selected: Boolean,
    onClick: () -> Unit,
    shape: Shape,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 13.dp,
    content: @Composable (tint: Color, weight: FontWeight) -> Unit,
) {
    val tint = if (selected) Theme[colors][accentText] else Theme[colors][textSecondary]
    Box(
        modifier
            .heightIn(min = MinTouchTarget)
            .clip(shape)
            .background(if (selected) Theme[colors][accentSoft] else Theme[colors][surface])
            .border(if (selected) 1.5.dp else 1.dp, if (selected) Theme[colors][accentText] else Theme[colors][stroke], shape)
            .handCursor()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = horizontalPadding, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        content(tint, if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

/** An icon for where a job's runs go. */
private fun targetIcon(id: String): ImageVector = when (id.lowercase().substringBefore(':')) {
    "local" -> Lucide.HardDrive
    "telegram" -> Lucide.Send
    "email", "mail" -> Lucide.Mail
    "discord" -> Lucide.MessageCircle
    "slack" -> Lucide.Hash
    "origin" -> Lucide.CornerUpLeft
    else -> Lucide.MessageSquare
}

/** Each preset's name, and the schedule it fills in, which the gateway reads and so stays as it is. */
private val SCHEDULE_PRESETS = listOf(
    Res.string.sessions_preset_every_30_min to "every 30m",
    Res.string.sessions_preset_hourly to "every 1h",
    Res.string.sessions_preset_daily to "0 9 * * *",
    Res.string.sessions_preset_weekdays to "0 9 * * 1-5",
    Res.string.sessions_preset_mondays to "0 9 * * 1",
    Res.string.sessions_preset_once to "in 1h",
)
