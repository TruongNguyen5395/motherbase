package dev.hermeskotlin.ui.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import com.composeunstyled.theme.ColorScheme
import dev.hermeskotlin.core.pulse.PulseAvailableMcp
import dev.hermeskotlin.core.pulse.PulseConfig
import dev.hermeskotlin.core.pulse.PulseModeSchedule
import dev.hermeskotlin.core.pulse.PulseModes
import dev.hermeskotlin.core.pulse.PulseRunRecord
import dev.hermeskotlin.core.pulse.PulseRunResult
import dev.hermeskotlin.core.pulse.PulseSignalPreview
import dev.hermeskotlin.core.pulse.PulseStateSnapshot
import dev.hermeskotlin.designsystem.HermesTheme
import dev.hermeskotlin.designsystem.LocalDesktopLayout
import dev.hermeskotlin.ui.components.ProvideAppWords
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class PulseSettingsUiTest {

    @Test
    fun pulseSettingsRendersSectionsDryRunAndSaveBar() = runDesktopComposeUiTest(width = 640, height = 900) {
        val initial = PulseStateSnapshot(
            ok = true,
            config = PulseConfig(),
            schedules = mapOf(
                PulseModes.MODE_MORNING to PulseModeSchedule(jobId = "j1", enabled = true, schedule = "30 7 * * *"),
            ),
            recentRuns = listOf(
                PulseRunRecord(id = 1, mode = PulseModes.MODE_MORNING, tier = 1, itemCount = 2, delivered = true, createdAt = 1797100000.0),
            ),
            watermarkCount = 3,
        )
        var draft by mutableStateOf(initial.config)
        var testResult by mutableStateOf<PulseRunResult?>(null)
        val dryRunCalls = mutableListOf<Boolean>()
        var saveCount = 0

        setContent {
            HermesTheme(ColorScheme.Dark) {
                CompositionLocalProvider(LocalDesktopLayout provides true) {
                    ProvideAppWords {
                        PulseSettingsView(
                            loading = false,
                            saving = false,
                            runningTest = false,
                            clearingWatermarks = false,
                            snapshot = initial,
                            draft = draft,
                            draftSchedules = mapOf(PulseModes.MODE_MORNING to "30 7 * * *"),
                            resetEpoch = 0,
                            dirty = draft != initial.config,
                            errorMessage = null,
                            bannerMessage = null,
                            testMode = PulseModes.MODE_MORNING,
                            testResult = testResult,
                            onBack = {},
                            onRetry = {},
                            onDraftChange = { draft = it },
                            onScheduleChange = { _, _ -> },
                            onSelectTestMode = {},
                            onRunTest = { dryRun ->
                                dryRunCalls += dryRun
                                testResult = PulseRunResult(
                                    ok = true,
                                    mode = PulseModes.MODE_MORNING,
                                    tier = 1,
                                    delivered = false,
                                    dryRun = true,
                                    items = listOf(PulseSignalPreview(key = "directus:1", source = "directus", title = "Review deployment checklist")),
                                )
                            },
                            onSave = { saveCount++ },
                            onReset = { draft = initial.config },
                            onClearWatermarks = {},
                        )
                    }
                }
            }
        }
        waitForIdle()

        onNodeWithTag("pulse_settings_screen").assertIsDisplayed()
        onNodeWithText("Enable Proactive Pulse").assertIsDisplayed()
        onNodeWithTag("pulse_save_bar").assertDoesNotExist()

        // Clicking dry-run invokes callback and shows preview item.
        onNodeWithTag("pulse_btn_dry_run").performClick()
        waitForIdle()
        assertEquals(listOf(true), dryRunCalls)
        onNodeWithTag("pulse_test_result").assertIsDisplayed()
        onNodeWithText("Review deployment checklist", substring = true).assertIsDisplayed()

        // Toggling master switch marks state dirty and reveals Save bar.
        onNodeWithText("Enable Proactive Pulse").performClick()
        waitForIdle()
        assertFalse(draft.enabled)
        onNodeWithTag("pulse_save_bar").assertIsDisplayed()
        onNodeWithTag("pulse_btn_save").performClick()
        waitForIdle()
        assertEquals(1, saveCount)
    }

    @Test
    fun pulseSettingsFitsAt360dpAndSupportsSave() = runDesktopComposeUiTest(width = 360, height = 760) {
        val snap = PulseStateSnapshot(ok = true, config = PulseConfig(), watermarkCount = 2)
        var saved = false
        setContent {
            HermesTheme(ColorScheme.Light) {
                CompositionLocalProvider(LocalDesktopLayout provides false) {
                    ProvideAppWords {
                        PulseSettingsView(
                            loading = false,
                            saving = false,
                            runningTest = false,
                            clearingWatermarks = false,
                            snapshot = snap,
                            draft = snap.config.copy(enabled = false),
                            draftSchedules = emptyMap(),
                            resetEpoch = 0,
                            dirty = true,
                            errorMessage = null,
                            bannerMessage = "Pulse settings saved",
                            testMode = PulseModes.MODE_MORNING,
                            testResult = null,
                            onBack = {},
                            onRetry = {},
                            onDraftChange = {},
                            onScheduleChange = { _, _ -> },
                            onSelectTestMode = {},
                            onRunTest = {},
                            onSave = { saved = true },
                            onReset = {},
                            onClearWatermarks = {},
                        )
                    }
                }
            }
        }
        waitForIdle()
        onNodeWithTag("pulse_settings_screen").assertIsDisplayed()
        onNodeWithText("Pulse settings saved").assertIsDisplayed()
        onNodeWithTag("pulse_btn_save").performClick()
        waitForIdle()
        assertTrue(saved)
    }

    @Test
    fun pulseSettingsTogglesMcpConnectorAndUpdatesDraft() = runDesktopComposeUiTest(width = 640, height = 900) {
        val snap = PulseStateSnapshot(
            ok = true,
            config = PulseConfig(),
            availableMcps = listOf(PulseAvailableMcp(server = "tracker-mcp", transport = "stdio")),
            schedules = mapOf(PulseModes.MODE_MORNING to PulseModeSchedule(jobId = "j1", enabled = true, schedule = "30 7 * * 1-6")),
        )
        var draft by mutableStateOf(snap.config)
        setContent {
            HermesTheme(ColorScheme.Dark) {
                CompositionLocalProvider(LocalDesktopLayout provides true) {
                    ProvideAppWords {
                        PulseSettingsView(
                            loading = false,
                            saving = false,
                            runningTest = false,
                            clearingWatermarks = false,
                            snapshot = snap,
                            draft = draft,
                            draftSchedules = mapOf(PulseModes.MODE_MORNING to "30 7 * * 1-6"),
                            resetEpoch = 0,
                            dirty = draft != snap.config,
                            errorMessage = null,
                            bannerMessage = null,
                            testMode = PulseModes.MODE_MORNING,
                            testResult = null,
                            onBack = {},
                            onRetry = {},
                            onDraftChange = { draft = it },
                            onScheduleChange = { _, _ -> },
                            onSelectTestMode = {},
                            onRunTest = {},
                            onSave = {},
                            onReset = {},
                            onClearWatermarks = {},
                        )
                    }
                }
            }
        }
        waitForIdle()

        onNodeWithTag("pulse_mcp_toggle_tracker-mcp").performScrollTo().performClick()
        waitForIdle()
        assertEquals(1, draft.mcpChecks.size)
        assertTrue(draft.mcpChecks[0].enabled)
        assertEquals("tracker-mcp", draft.mcpChecks[0].server)
        onNodeWithTag("pulse_save_bar").assertIsDisplayed()
    }
}
