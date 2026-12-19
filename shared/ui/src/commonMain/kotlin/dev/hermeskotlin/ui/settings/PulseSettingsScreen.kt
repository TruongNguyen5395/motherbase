package dev.hermeskotlin.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ArrowLeftRight
import com.composables.icons.lucide.Calendar
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.CircleAlert
import com.composables.icons.lucide.Clock
import com.composables.icons.lucide.HeartPulse
import com.composables.icons.lucide.Inbox
import com.composables.icons.lucide.ListChecks
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Minus
import com.composables.icons.lucide.Moon
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.RefreshCw
import com.composables.icons.lucide.RotateCcw
import com.composables.icons.lucide.Send
import com.composables.icons.lucide.Server
import com.composables.icons.lucide.Trash2
import com.composeunstyled.Text
import com.composeunstyled.UnstyledIcon
import com.composeunstyled.theme.Theme
import dev.hermeskotlin.core.pulse.PulseApi
import dev.hermeskotlin.core.pulse.PulseAvailableMcp
import dev.hermeskotlin.core.pulse.PulseClearWatermarksResult
import dev.hermeskotlin.core.pulse.PulseConfig
import dev.hermeskotlin.core.pulse.PulseMcpCheck
import dev.hermeskotlin.core.pulse.PulseModes
import dev.hermeskotlin.core.pulse.PulseRunResult
import dev.hermeskotlin.core.pulse.PulseStateSnapshot
import dev.hermeskotlin.designsystem.accentSoft
import dev.hermeskotlin.designsystem.accentText
import dev.hermeskotlin.designsystem.background
import dev.hermeskotlin.designsystem.body
import dev.hermeskotlin.designsystem.bodySmall
import dev.hermeskotlin.designsystem.caption
import dev.hermeskotlin.designsystem.code
import dev.hermeskotlin.designsystem.colors
import dev.hermeskotlin.designsystem.components.Button
import dev.hermeskotlin.designsystem.components.ButtonSize
import dev.hermeskotlin.designsystem.components.ButtonVariant
import dev.hermeskotlin.designsystem.components.Chip
import dev.hermeskotlin.designsystem.components.IconButton
import dev.hermeskotlin.designsystem.components.Spinner
import dev.hermeskotlin.designsystem.components.Switch
import dev.hermeskotlin.designsystem.components.TextField
import dev.hermeskotlin.designsystem.components.halo
import dev.hermeskotlin.designsystem.danger
import dev.hermeskotlin.designsystem.dangerSoft
import dev.hermeskotlin.designsystem.radii
import dev.hermeskotlin.designsystem.radiusMedium
import dev.hermeskotlin.designsystem.radiusSmall
import dev.hermeskotlin.designsystem.stroke
import dev.hermeskotlin.designsystem.success
import dev.hermeskotlin.designsystem.successSoft
import dev.hermeskotlin.designsystem.surface
import dev.hermeskotlin.designsystem.surface2
import dev.hermeskotlin.designsystem.text as textColor
import dev.hermeskotlin.designsystem.textMuted
import dev.hermeskotlin.designsystem.textSecondary
import dev.hermeskotlin.designsystem.textTertiary
import dev.hermeskotlin.designsystem.typography
import dev.hermeskotlin.designsystem.warning
import dev.hermeskotlin.designsystem.warningSoft
import dev.hermeskotlin.ui.PlatformBackHandler
import dev.hermeskotlin.ui.resources.*
import dev.hermeskotlin.ui.sessions.SubpageHeader
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/** Settings › Proactive Pulse: configures zero-token state checks, sources, schedules, quiet hours, and thresholds. */
@Composable
fun PulseSettingsScreen(
    onBack: () -> Unit,
    pulseApi: PulseApi = koinInject(),
) {
    PlatformBackHandler(enabled = true, onBack = onBack)
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var runningTest by remember { mutableStateOf(false) }
    var clearingWatermarks by remember { mutableStateOf(false) }
    var snapshot by remember { mutableStateOf<PulseStateSnapshot?>(null) }
    var draft by remember { mutableStateOf(PulseConfig()) }
    var draftSchedules by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var resetEpoch by remember { mutableIntStateOf(0) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var bannerMessage by remember { mutableStateOf<String?>(null) }
    var testResult by remember { mutableStateOf<PulseRunResult?>(null) }
    var testMode by remember { mutableStateOf(PulseModes.MODE_MORNING) }

    fun applySnapshot(snap: PulseStateSnapshot) {
        snapshot = snap
        draft = snap.config
        draftSchedules = snap.schedules.mapValues { it.value.schedule }
        resetEpoch++
    }

    fun reload() {
        scope.launch {
            loading = true
            errorMessage = null
            val res = runCatching { pulseApi.getConfig() }.getOrElse {
                PulseStateSnapshot(ok = false, error = it.message ?: "Failed to load Pulse settings.")
            }
            loading = false
            if (res.ok) {
                applySnapshot(res)
            } else {
                errorMessage = res.error ?: "Failed to load Pulse settings."
            }
        }
    }

    LaunchedEffect(pulseApi) { reload() }

    val baselineSchedules = remember(snapshot) { snapshot?.schedules?.mapValues { it.value.schedule }.orEmpty() }
    val dirty = snapshot != null && (draft != snapshot?.config || draftSchedules != baselineSchedules)

    /** Saves the draft to the gateway; false (with the error shown) when it didn't take. */
    suspend fun saveDraft(): Boolean {
        saving = true
        val res = runCatching {
            pulseApi.saveConfig(draft, draftSchedules)
        }.getOrElse {
            PulseStateSnapshot(ok = false, error = it.message)
        }
        saving = false
        if (res.ok) {
            applySnapshot(res)
            bannerMessage = if (res.warnings.isNotEmpty()) {
                res.warnings.joinToString(" · ")
            } else {
                getString(Res.string.pulse_saved_notice)
            }
        } else {
            errorMessage = res.error ?: "Failed to save Pulse settings."
        }
        return res.ok
    }

    PulseSettingsView(
        loading = loading,
        saving = saving,
        runningTest = runningTest,
        clearingWatermarks = clearingWatermarks,
        snapshot = snapshot,
        draft = draft,
        draftSchedules = draftSchedules,
        resetEpoch = resetEpoch,
        dirty = dirty,
        errorMessage = errorMessage,
        bannerMessage = bannerMessage,
        testMode = testMode,
        testResult = testResult,
        onBack = onBack,
        onRetry = ::reload,
        onDraftChange = {
            draft = it
            bannerMessage = null
        },
        onScheduleChange = { mode, expr ->
            draftSchedules = draftSchedules + (mode to expr)
            bannerMessage = null
        },
        onSelectTestMode = { testMode = it },
        onRunTest = { dryRun ->
            if (!runningTest && !saving) {
                scope.launch {
                    runningTest = true
                    errorMessage = null
                    bannerMessage = null
                    // The gateway runs Pulse with its saved settings: unsaved edits (custom instructions, sources)
                    // would otherwise be left out of the test, which then repeats the last saved behaviour.
                    if (dirty && !saveDraft()) {
                        runningTest = false
                        return@launch
                    }
                    val res = runCatching {
                        pulseApi.runNow(mode = testMode, dryRun = dryRun, force = true)
                    }.getOrElse {
                        PulseRunResult(ok = false, error = it.message)
                    }
                    runningTest = false
                    testResult = res
                    if (!res.ok) {
                        errorMessage = res.error ?: "Pulse run failed."
                    } else if (!dryRun) {
                        // Refresh recent_runs after a live send.
                        runCatching { pulseApi.getConfig() }.getOrNull()?.takeIf { it.ok }?.let { fresh ->
                            snapshot = fresh
                        }
                    }
                }
            }
        },
        onSave = {
            if (!saving) {
                scope.launch {
                    errorMessage = null
                    bannerMessage = null
                    saveDraft()
                }
            }
        },
        onReset = {
            snapshot?.let {
                applySnapshot(it)
                errorMessage = null
                bannerMessage = null
            }
        },
        onClearWatermarks = {
            if (!clearingWatermarks) {
                scope.launch {
                    clearingWatermarks = true
                    errorMessage = null
                    val res = runCatching { pulseApi.clearWatermarks() }.getOrElse {
                        PulseClearWatermarksResult(ok = false, error = it.message)
                    }
                    clearingWatermarks = false
                    if (res.ok) {
                        snapshot = snapshot?.copy(watermarkCount = res.watermarkCount)
                        bannerMessage = getString(Res.string.pulse_watermarks_cleared, res.cleared)
                    } else {
                        errorMessage = res.error
                    }
                }
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PulseSettingsView(
    loading: Boolean,
    saving: Boolean,
    runningTest: Boolean,
    clearingWatermarks: Boolean,
    snapshot: PulseStateSnapshot?,
    draft: PulseConfig,
    draftSchedules: Map<String, String>,
    resetEpoch: Int,
    dirty: Boolean,
    errorMessage: String?,
    bannerMessage: String?,
    testMode: String,
    testResult: PulseRunResult?,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onDraftChange: (PulseConfig) -> Unit,
    onScheduleChange: (mode: String, expr: String) -> Unit,
    onSelectTestMode: (String) -> Unit,
    onRunTest: (dryRun: Boolean) -> Unit,
    onSave: () -> Unit,
    onReset: () -> Unit,
    onClearWatermarks: () -> Unit,
) {
    Box(
        Modifier
            .testTag("pulse_settings_screen")
            .fillMaxSize()
            .background(Theme[colors][background])
            .halo()
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
            SubpageHeader(stringResource(Res.string.pulse_title), onBack = onBack)

            if (loading && snapshot == null) {
                Box(Modifier.fillMaxWidth().weight(1f).padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Spinner(Modifier.size(22.dp))
                        Text(
                            stringResource(Res.string.pulse_loading),
                            style = Theme[typography][bodySmall],
                            color = Theme[colors][textTertiary],
                        )
                    }
                }
                return@Column
            }

            if (snapshot == null && errorMessage != null) {
                Box(Modifier.fillMaxWidth().weight(1f).padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        UnstyledIcon(Lucide.CircleAlert, contentDescription = null, tint = Theme[colors][danger], modifier = Modifier.size(24.dp))
                        Text(errorMessage, style = Theme[typography][bodySmall], color = Theme[colors][textSecondary])
                        Button(
                            text = stringResource(Res.string.pulse_retry),
                            onClick = onRetry,
                            variant = ButtonVariant.Secondary,
                            size = ButtonSize.Small,
                            leadingIcon = Lucide.RefreshCw,
                        )
                    }
                }
                return@Column
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 14.dp, end = 14.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                errorMessage?.let { msg ->
                    StatusBanner(text = msg, isError = true)
                }
                bannerMessage?.let { msg ->
                    StatusBanner(text = msg, isError = false)
                }

                // 1. Master status + dry-run / live test controls
                Section(stringResource(Res.string.pulse_section_status)) {
                    SwitchRow(
                        title = stringResource(Res.string.pulse_enabled_title),
                        detail = stringResource(Res.string.pulse_enabled_detail),
                        checked = draft.enabled,
                        onCheckedChange = { onDraftChange(draft.copy(enabled = it)) },
                        icon = Lucide.HeartPulse,
                    )
                    Divider()
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            PulseModes.ALL_MODES.forEach { mode ->
                                Chip(
                                    text = stringResource(pulseModeLabel(mode)),
                                    selected = testMode == mode,
                                    onClick = { onSelectTestMode(mode) },
                                )
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                text = stringResource(Res.string.pulse_test_dry_run),
                                onClick = { onRunTest(true) },
                                variant = ButtonVariant.Secondary,
                                size = ButtonSize.Small,
                                leadingIcon = Lucide.Play,
                                enabled = !runningTest,
                                loading = runningTest,
                                modifier = Modifier.testTag("pulse_btn_dry_run"),
                            )
                            Button(
                                text = stringResource(Res.string.pulse_send_now),
                                onClick = { onRunTest(false) },
                                variant = ButtonVariant.Outline,
                                size = ButtonSize.Small,
                                leadingIcon = Lucide.Send,
                                enabled = !runningTest,
                                modifier = Modifier.testTag("pulse_btn_send_now"),
                            )
                        }
                        testResult?.takeIf { it.ok }?.let { res ->
                            TestResultPreview(res)
                        }
                    }
                }

                // 2. Signal Sources
                Section(stringResource(Res.string.pulse_section_sources)) {
                    SwitchRow(
                        title = stringResource(Res.string.pulse_source_tasks),
                        detail = stringResource(Res.string.pulse_source_tasks_detail),
                        checked = draft.sources.directus,
                        onCheckedChange = { onDraftChange(draft.copy(sources = draft.sources.copy(directus = it))) },
                        icon = Lucide.ListChecks,
                    )
                    Divider()
                    SwitchRow(
                        title = stringResource(Res.string.pulse_source_calendar),
                        detail = stringResource(Res.string.pulse_source_calendar_detail),
                        checked = draft.sources.calendar,
                        onCheckedChange = { onDraftChange(draft.copy(sources = draft.sources.copy(calendar = it))) },
                        icon = Lucide.Calendar,
                    )
                    Divider()
                    SwitchRow(
                        title = stringResource(Res.string.pulse_source_inbox),
                        detail = stringResource(Res.string.pulse_source_inbox_detail),
                        checked = draft.sources.inbox,
                        onCheckedChange = { onDraftChange(draft.copy(sources = draft.sources.copy(inbox = it))) },
                        icon = Lucide.Inbox,
                    )
                    Divider()
                    SwitchRow(
                        title = stringResource(Res.string.pulse_source_dispatch),
                        detail = stringResource(Res.string.pulse_source_dispatch_detail),
                        checked = draft.sources.dispatch,
                        onCheckedChange = { onDraftChange(draft.copy(sources = draft.sources.copy(dispatch = it))) },
                        icon = Lucide.ArrowLeftRight,
                    )
                }

                // 2b. MCP Connectors (auto-call via LLM)
                val mcpRows = remember(snapshot?.availableMcps, draft.mcpChecks) {
                    mergedMcpRows(snapshot?.availableMcps.orEmpty(), draft.mcpChecks)
                }
                var expandedMcp by remember(resetEpoch) { mutableStateOf<String?>(null) }
                val enabledMcpCount = draft.mcpChecks.count { it.enabled }
                val forcedRunsPerDay = remember(draft, draftSchedules) {
                    estimateMcpLlmRunsPerDay(draft, draftSchedules)
                }
                Section(stringResource(Res.string.pulse_section_mcp)) {
                    if (mcpRows.isEmpty()) {
                        Text(
                            text = stringResource(Res.string.pulse_mcp_empty),
                            style = Theme[typography][bodySmall],
                            color = Theme[colors][textTertiary],
                            modifier = Modifier.padding(14.dp),
                        )
                    } else {
                        mcpRows.forEachIndexed { idx, (avail, check) ->
                            if (idx > 0) Divider()
                            val isExpanded = expandedMcp == avail.server
                            McpConnectorRow(
                                available = avail,
                                check = check,
                                expanded = isExpanded,
                                resetEpoch = resetEpoch,
                                onToggleExpand = {
                                    expandedMcp = if (isExpanded) null else avail.server
                                },
                                onToggleEnabled = { on ->
                                    val updated = check.copy(enabled = on)
                                    onDraftChange(draft.copy(mcpChecks = upsertMcpCheck(draft.mcpChecks, updated)))
                                    if (on) expandedMcp = avail.server
                                },
                                onToggleMode = { mode ->
                                    val nextModes = if (mode in check.modes) check.modes - mode else check.modes + mode
                                    val updated = check.copy(modes = nextModes)
                                    onDraftChange(draft.copy(mcpChecks = upsertMcpCheck(draft.mcpChecks, updated)))
                                },
                                onInstructionChange = { next ->
                                    val updated = check.copy(instruction = next.take(400))
                                    onDraftChange(draft.copy(mcpChecks = upsertMcpCheck(draft.mcpChecks, updated)))
                                },
                            )
                        }
                        if (enabledMcpCount > 0) {
                            Divider()
                            Text(
                                text = stringResource(Res.string.pulse_mcp_cost_note, enabledMcpCount, forcedRunsPerDay),
                                style = Theme[typography][caption],
                                color = if (forcedRunsPerDay > 10) Theme[colors][warning] else Theme[colors][textTertiary],
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            )
                        }
                    }
                }

                // 3. Modes & Cron Schedules
                Section(stringResource(Res.string.pulse_section_modes)) {
                    PulseModes.ALL_MODES.forEachIndexed { index, mode ->
                        if (index > 0) Divider()
                        val modeEnabled = draft.modes.isEnabled(mode)
                        SwitchRow(
                            title = stringResource(pulseModeLabel(mode)),
                            detail = draftSchedules[mode]?.takeIf { it.isNotBlank() },
                            checked = modeEnabled,
                            onCheckedChange = { on ->
                                onDraftChange(draft.copy(modes = draft.modes.withMode(mode, on)))
                            },
                            icon = Lucide.Clock,
                        )
                        if (mode in draftSchedules && modeEnabled) {
                            val currentExpr = draftSchedules[mode].orEmpty()
                            key(resetEpoch, mode) {
                                val exprState = rememberTextFieldState(initialText = currentExpr)
                                LaunchedEffect(exprState) {
                                    snapshotFlow { exprState.text.toString() }.drop(1).collect { next ->
                                        onScheduleChange(mode, next)
                                    }
                                }
                                Box(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 12.dp)) {
                                    TextField(
                                        state = exprState,
                                        label = stringResource(Res.string.pulse_cron_label),
                                        singleLine = true,
                                    )
                                }
                            }
                        }
                    }
                }

                // 4. Quiet Hours
                Section(stringResource(Res.string.pulse_section_quiet_hours)) {
                    SwitchRow(
                        title = stringResource(Res.string.pulse_quiet_hours_title),
                        detail = stringResource(Res.string.pulse_quiet_hours_detail),
                        checked = draft.quietHours.enabled,
                        onCheckedChange = { on ->
                            onDraftChange(draft.copy(quietHours = draft.quietHours.copy(enabled = on)))
                        },
                        icon = Lucide.Moon,
                    )
                    if (draft.quietHours.enabled) {
                        Divider()
                        StepperRow(
                            label = stringResource(Res.string.pulse_quiet_start),
                            valueText = formatHour(draft.quietHours.startHour),
                            onDecrement = {
                                val next = (draft.quietHours.startHour + 23) % 24
                                onDraftChange(draft.copy(quietHours = draft.quietHours.copy(startHour = next)))
                            },
                            onIncrement = {
                                val next = (draft.quietHours.startHour + 1) % 24
                                onDraftChange(draft.copy(quietHours = draft.quietHours.copy(startHour = next)))
                            },
                        )
                        Divider()
                        StepperRow(
                            label = stringResource(Res.string.pulse_quiet_end),
                            valueText = formatHour(draft.quietHours.endHour),
                            onDecrement = {
                                val next = (draft.quietHours.endHour + 23) % 24
                                onDraftChange(draft.copy(quietHours = draft.quietHours.copy(endHour = next)))
                            },
                            onIncrement = {
                                val next = (draft.quietHours.endHour + 1) % 24
                                onDraftChange(draft.copy(quietHours = draft.quietHours.copy(endHour = next)))
                            },
                        )
                    }
                }

                // 5. Interruption Budget & Filters
                Section(stringResource(Res.string.pulse_section_thresholds)) {
                    val th = draft.thresholds
                    StepperRow(
                        label = stringResource(Res.string.pulse_meeting_min),
                        valueText = "${th.meetingMinMinutes}m",
                        onDecrement = {
                            val next = (th.meetingMinMinutes - 5).coerceAtLeast(5)
                            onDraftChange(draft.copy(thresholds = th.copy(meetingMinMinutes = next)))
                        },
                        onIncrement = {
                            val next = (th.meetingMinMinutes + 5).coerceAtMost((th.meetingMaxMinutes - 5).coerceAtLeast(5))
                            onDraftChange(draft.copy(thresholds = th.copy(meetingMinMinutes = next)))
                        },
                    )
                    Divider()
                    StepperRow(
                        label = stringResource(Res.string.pulse_meeting_max),
                        valueText = "${th.meetingMaxMinutes}m",
                        onDecrement = {
                            val next = (th.meetingMaxMinutes - 5).coerceAtLeast(th.meetingMinMinutes + 5)
                            onDraftChange(draft.copy(thresholds = th.copy(meetingMaxMinutes = next)))
                        },
                        onIncrement = {
                            val next = (th.meetingMaxMinutes + 5).coerceAtMost(240)
                            onDraftChange(draft.copy(thresholds = th.copy(meetingMaxMinutes = next)))
                        },
                    )
                    Divider()
                    StepperRow(
                        label = stringResource(Res.string.pulse_resurface_hours),
                        valueText = "${th.resurfaceHours}h",
                        onDecrement = {
                            val next = (th.resurfaceHours - 2).coerceAtLeast(1)
                            onDraftChange(draft.copy(thresholds = th.copy(resurfaceHours = next)))
                        },
                        onIncrement = {
                            val next = (th.resurfaceHours + 2).coerceAtMost(168)
                            onDraftChange(draft.copy(thresholds = th.copy(resurfaceHours = next)))
                        },
                    )
                    Divider()
                    StepperRow(
                        label = stringResource(Res.string.pulse_max_items),
                        valueText = "${th.maxItems}",
                        onDecrement = {
                            onDraftChange(draft.copy(thresholds = th.copy(maxItems = (th.maxItems - 1).coerceAtLeast(1))))
                        },
                        onIncrement = {
                            onDraftChange(draft.copy(thresholds = th.copy(maxItems = (th.maxItems + 1).coerceAtMost(12))))
                        },
                    )
                    Divider()
                    StepperRow(
                        label = stringResource(Res.string.pulse_max_proposals),
                        valueText = "${th.maxProposals}",
                        onDecrement = {
                            onDraftChange(draft.copy(thresholds = th.copy(maxProposals = (th.maxProposals - 1).coerceAtLeast(1))))
                        },
                        onIncrement = {
                            onDraftChange(draft.copy(thresholds = th.copy(maxProposals = (th.maxProposals + 1).coerceAtMost(6))))
                        },
                    )
                    Divider()
                    StepperRow(
                        label = stringResource(Res.string.pulse_max_words),
                        valueText = "${th.maxWords}",
                        onDecrement = {
                            onDraftChange(draft.copy(thresholds = th.copy(maxWords = (th.maxWords - 20).coerceAtLeast(80))))
                        },
                        onIncrement = {
                            onDraftChange(draft.copy(thresholds = th.copy(maxWords = (th.maxWords + 20).coerceAtMost(500))))
                        },
                    )
                    Divider()
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            stringResource(Res.string.pulse_task_filters),
                            style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.Medium),
                            color = Theme[colors][textSecondary],
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf(
                                "urgent" to Res.string.pulse_filter_urgent,
                                "high" to Res.string.pulse_filter_high,
                                "medium" to Res.string.pulse_filter_medium,
                                "low" to Res.string.pulse_filter_low,
                            ).forEach { (prio, labelRes) ->
                                val selected = prio in th.directusPriorities
                                Chip(
                                    text = stringResource(labelRes),
                                    selected = selected,
                                    onClick = {
                                        val next = if (selected) th.directusPriorities - prio else th.directusPriorities + prio
                                        onDraftChange(draft.copy(thresholds = th.copy(directusPriorities = next)))
                                    },
                                )
                            }
                            Chip(
                                text = stringResource(Res.string.pulse_filter_overdue),
                                selected = th.includeOverdue,
                                onClick = { onDraftChange(draft.copy(thresholds = th.copy(includeOverdue = !th.includeOverdue))) },
                            )
                            Chip(
                                text = stringResource(Res.string.pulse_filter_due_today),
                                selected = th.includeDueToday,
                                onClick = { onDraftChange(draft.copy(thresholds = th.copy(includeDueToday = !th.includeDueToday))) },
                            )
                            Chip(
                                text = stringResource(Res.string.pulse_filter_blocked),
                                selected = th.includeBlocked,
                                onClick = { onDraftChange(draft.copy(thresholds = th.copy(includeBlocked = !th.includeBlocked))) },
                            )
                        }
                    }
                }

                // 6. Custom Instructions
                Section(stringResource(Res.string.pulse_section_instructions)) {
                    key(resetEpoch) {
                        val noteState = rememberTextFieldState(initialText = draft.customInstructions)
                        // The effect outlives this composition: read the newest draft, or typing here would undo
                        // every other change made since the field appeared.
                        val latestDraft by rememberUpdatedState(draft)
                        val latestOnDraftChange by rememberUpdatedState(onDraftChange)
                        LaunchedEffect(noteState) {
                            snapshotFlow { noteState.text.toString() }.drop(1).collect { next ->
                                latestOnDraftChange(latestDraft.copy(customInstructions = next))
                            }
                        }
                        Box(Modifier.fillMaxWidth().padding(14.dp)) {
                            TextField(
                                state = noteState,
                                placeholder = stringResource(Res.string.pulse_instructions_placeholder),
                                singleLine = false,
                                maxLines = 5,
                            )
                        }
                    }
                }

                // 7. Recent Activity & Watermark Maintenance
                Section(stringResource(Res.string.pulse_section_activity)) {
                    val runs = snapshot?.recentRuns.orEmpty()
                    if (runs.isEmpty()) {
                        Text(
                            stringResource(Res.string.pulse_no_runs),
                            style = Theme[typography][bodySmall],
                            color = Theme[colors][textTertiary],
                            modifier = Modifier.padding(14.dp),
                        )
                    } else {
                        runs.take(10).forEachIndexed { idx, run ->
                            if (idx > 0) Divider()
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                val dotColor = when {
                                    run.delivered -> Theme[colors][success]
                                    run.tier > 0 -> Theme[colors][warning]
                                    else -> Theme[colors][textMuted]
                                }
                                Box(Modifier.size(7.dp).background(dotColor, CircleShape))
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = stringResource(pulseModeLabel(run.mode)),
                                        style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.Medium),
                                        color = Theme[colors][textColor],
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "Tier ${run.tier} · ${run.itemCount}",
                                        style = Theme[typography][caption],
                                        color = Theme[colors][textTertiary],
                                    )
                                }
                                Text(
                                    text = stringResource(if (run.delivered) Res.string.pulse_run_delivered else Res.string.pulse_run_silent),
                                    style = Theme[typography][caption].copy(fontWeight = FontWeight.Medium),
                                    color = if (run.delivered) Theme[colors][success] else Theme[colors][textTertiary],
                                )
                            }
                        }
                    }
                    Divider()
                    Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Button(
                            text = stringResource(Res.string.pulse_clear_watermarks, snapshot?.watermarkCount ?: 0),
                            onClick = onClearWatermarks,
                            variant = ButtonVariant.Ghost,
                            size = ButtonSize.Small,
                            leadingIcon = Lucide.Trash2,
                            enabled = !clearingWatermarks && (snapshot?.watermarkCount ?: 0) > 0,
                            loading = clearingWatermarks,
                            modifier = Modifier.testTag("pulse_btn_clear_watermarks"),
                        )
                    }
                }
            }

            if (dirty) {
                Row(
                    Modifier
                        .testTag("pulse_save_bar")
                        .fillMaxWidth()
                        .background(Theme[colors][surface])
                        .border(1.dp, Theme[colors][stroke])
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        text = stringResource(Res.string.pulse_reset),
                        onClick = onReset,
                        variant = ButtonVariant.Ghost,
                        size = ButtonSize.Small,
                        leadingIcon = Lucide.RotateCcw,
                        enabled = !saving,
                    )
                    Button(
                        text = stringResource(Res.string.pulse_save),
                        onClick = onSave,
                        variant = ButtonVariant.Primary,
                        size = ButtonSize.Small,
                        leadingIcon = Lucide.Check,
                        enabled = !saving,
                        loading = saving,
                        modifier = Modifier.testTag("pulse_btn_save"),
                    )
                }
            }
        }
    }
}

@Composable
private fun StepperRow(
    label: String,
    valueText: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = label,
            style = Theme[typography][body],
            color = Theme[colors][textColor],
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(
                icon = Lucide.Minus,
                contentDescription = "-",
                onClick = onDecrement,
                tint = Theme[colors][textSecondary],
            )
            Text(
                text = valueText,
                style = Theme[typography][code].copy(fontWeight = FontWeight.Medium),
                color = Theme[colors][textColor],
                modifier = Modifier.widthIn(min = 48.dp),
            )
            IconButton(
                icon = Lucide.Plus,
                contentDescription = "+",
                onClick = onIncrement,
                tint = Theme[colors][textSecondary],
            )
        }
    }
}

@Composable
private fun StatusBanner(text: String, isError: Boolean) {
    val shape = RoundedCornerShape(Theme[radii][radiusMedium])
    val bg = if (isError) Theme[colors][dangerSoft] else Theme[colors][successSoft]
    val fg = if (isError) Theme[colors][danger] else Theme[colors][success]
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        UnstyledIcon(
            if (isError) Lucide.CircleAlert else Lucide.Check,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(15.dp),
        )
        Text(text, style = Theme[typography][bodySmall], color = fg, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun TestResultPreview(result: PulseRunResult) {
    val shape = RoundedCornerShape(Theme[radii][radiusSmall])
    val (bg, fg) = when {
        result.delivered -> Theme[colors][successSoft] to Theme[colors][success]
        result.tier > 0 -> Theme[colors][accentSoft] to Theme[colors][accentText]
        else -> Theme[colors][surface2] to Theme[colors][textSecondary]
    }
    Column(
        Modifier
            .testTag("pulse_test_result")
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        val header = when {
            result.delivered -> stringResource(Res.string.pulse_test_delivered, result.itemCount.coerceAtLeast(result.items.size))
            result.tier == 0 -> stringResource(Res.string.pulse_test_silent, result.reason ?: "No delta")
            else -> stringResource(Res.string.pulse_test_matched, result.tier, result.items.size)
        }
        Text(header, style = Theme[typography][caption].copy(fontWeight = FontWeight.SemiBold), color = fg)
        result.items.take(4).forEach { sig ->
            Text(
                text = "• [${sig.source}] ${sig.displayTitle}",
                style = Theme[typography][caption],
                color = Theme[colors][textColor],
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (result.mcps.isNotEmpty()) {
            Text(
                text = stringResource(Res.string.pulse_test_mcps, result.mcps.joinToString(", ")),
                style = Theme[typography][caption],
                color = Theme[colors][textSecondary],
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun pulseModeLabel(mode: String): StringResource = when (mode) {
    PulseModes.MODE_MORNING -> Res.string.pulse_mode_morning
    PulseModes.MODE_PRE_MEETING -> Res.string.pulse_mode_pre_meeting
    PulseModes.MODE_EOD -> Res.string.pulse_mode_eod
    PulseModes.MODE_URGENT -> Res.string.pulse_mode_urgent
    PulseModes.MODE_WEEKLY_REVIEW -> Res.string.pulse_mode_weekly_review
    else -> Res.string.pulse_mode_morning
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun McpConnectorRow(
    available: PulseAvailableMcp,
    check: PulseMcpCheck,
    expanded: Boolean,
    resetEpoch: Int,
    onToggleExpand: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onToggleMode: (String) -> Unit,
    onInstructionChange: (String) -> Unit,
) {
    val detailText = when {
        !check.enabled -> stringResource(Res.string.pulse_mcp_disabled)
        check.modes.isEmpty() -> stringResource(Res.string.pulse_mcp_no_modes)
        else -> check.modes.map { stringResource(pulseModeLabel(it)) }.joinToString(", ")
    }
    val hasHighFreq = check.enabled && check.modes.any { it in PulseModes.HIGH_FREQ_MODES }
    val pillShape = RoundedCornerShape(Theme[radii][radiusSmall])

    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .clickable(onClick = onToggleExpand),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                IconTile(Lucide.Server)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = available.server,
                            style = Theme[typography][code].copy(fontWeight = FontWeight.Medium),
                            color = Theme[colors][textColor],
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Text(
                            text = available.transport,
                            style = Theme[typography][caption],
                            color = Theme[colors][textTertiary],
                            modifier = Modifier
                                .clip(pillShape)
                                .background(Theme[colors][surface2])
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                        if (check.enabled) {
                            Text(
                                text = stringResource(Res.string.pulse_mcp_llm_badge),
                                style = Theme[typography][caption].copy(fontWeight = FontWeight.SemiBold),
                                color = Theme[colors][warning],
                                modifier = Modifier
                                    .clip(pillShape)
                                    .background(Theme[colors][warningSoft])
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                    }
                    Text(
                        text = detailText,
                        style = Theme[typography][bodySmall],
                        color = Theme[colors][textTertiary],
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                UnstyledIcon(
                    if (expanded) Lucide.ChevronDown else Lucide.ChevronRight,
                    contentDescription = null,
                    tint = Theme[colors][textMuted],
                    modifier = Modifier.size(16.dp),
                )
            }
            Box(
                Modifier
                    .testTag("pulse_mcp_toggle_${available.server}")
                    .toggleable(value = check.enabled, role = Role.Switch, onValueChange = onToggleEnabled),
            ) {
                Switch(check.enabled)
            }
        }

        if (expanded) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Theme[colors][surface2].copy(alpha = 0.45f))
                    .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(Res.string.pulse_mcp_modes_label),
                        style = Theme[typography][caption].copy(fontWeight = FontWeight.Medium),
                        color = Theme[colors][textSecondary],
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        PulseModes.ALL_MODES.forEach { mode ->
                            Chip(
                                text = stringResource(pulseModeLabel(mode)),
                                selected = mode in check.modes,
                                onClick = { onToggleMode(mode) },
                            )
                        }
                    }
                }
                if (hasHighFreq) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(pillShape)
                            .background(Theme[colors][warningSoft])
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        UnstyledIcon(
                            Lucide.CircleAlert,
                            contentDescription = null,
                            tint = Theme[colors][warning],
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = stringResource(Res.string.pulse_mcp_high_freq_warning),
                            style = Theme[typography][caption],
                            color = Theme[colors][warning],
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                key(resetEpoch, available.server) {
                    val instState = rememberTextFieldState(initialText = check.instruction)
                    // The callback closes over the draft it was composed with; always call the newest one.
                    val latestOnInstructionChange by rememberUpdatedState(onInstructionChange)
                    LaunchedEffect(instState) {
                        snapshotFlow { instState.text.toString() }.drop(1).collect { next ->
                            latestOnInstructionChange(next)
                        }
                    }
                    TextField(
                        state = instState,
                        label = stringResource(Res.string.pulse_mcp_instruction_label),
                        placeholder = stringResource(Res.string.pulse_mcp_instruction_placeholder),
                        singleLine = false,
                        maxLines = 3,
                    )
                }
            }
        }
    }
}

private fun mergedMcpRows(
    available: List<PulseAvailableMcp>,
    checks: List<PulseMcpCheck>,
): List<Pair<PulseAvailableMcp, PulseMcpCheck>> {
    val byServer = checks.associateBy { it.server }
    val seen = mutableSetOf<String>()
    val out = mutableListOf<Pair<PulseAvailableMcp, PulseMcpCheck>>()
    for (item in available) {
        if (item.server.isBlank() || !seen.add(item.server)) continue
        out += item to (byServer[item.server] ?: PulseMcpCheck(server = item.server))
    }
    for (check in checks) {
        if (check.server.isBlank() || !seen.add(check.server)) continue
        out += PulseAvailableMcp(server = check.server, transport = "custom") to check
    }
    return out
}

private fun upsertMcpCheck(list: List<PulseMcpCheck>, updated: PulseMcpCheck): List<PulseMcpCheck> {
    var replaced = false
    val out = list.map { existing ->
        if (existing.server == updated.server) {
            replaced = true
            updated
        } else {
            existing
        }
    }
    return if (replaced) out else out + updated
}

private fun estimateMcpLlmRunsPerDay(draft: PulseConfig, schedules: Map<String, String>): Int {
    if (!draft.enabled) return 0
    return PulseModes.ALL_MODES.sumOf { mode ->
        if (!draft.modes.isEnabled(mode)) return@sumOf 0
        val hasMcp = draft.mcpChecks.any { it.enabled && mode in it.modes }
        if (!hasMcp) return@sumOf 0
        val expr = schedules[mode].orEmpty().trim()
        when {
            expr.isEmpty() -> 0
            "*/5" in expr -> 168
            "*/10" in expr -> 84
            "*/15" in expr -> 56
            "*/20" in expr -> 42
            "*/30" in expr -> 28
            mode == PulseModes.MODE_WEEKLY_REVIEW -> 0
            else -> 1
        }
    }
}

private fun formatHour(hour: Int): String {
    val h = ((hour % 24) + 24) % 24
    return if (h < 10) "0$h:00" else "$h:00"
}
