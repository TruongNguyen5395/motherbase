package dev.hermeskotlin.ui.inbox

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.composeunstyled.theme.ColorScheme
import dev.hermeskotlin.core.inbox.ActionInboxItem
import dev.hermeskotlin.designsystem.HermesTheme
import dev.hermeskotlin.designsystem.LocalDesktopLayout
import dev.hermeskotlin.ui.components.ProvideAppWords
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ActionIssueCardTest {

    @Test
    fun longTimeLabelKeepsNeedsActionSingleLine() = runDesktopComposeUiTest(width = 400, height = 300) {
        val longTime = "2026-01-15 09:00 UTC; cutoff 07:31:36"
        val item = ActionInboxItem(
            id = "item-1",
            channel = "channel",
            sender = "Sender",
            timeLabel = longTime,
            summary = "Summary line",
            status = "open",
        )

        setContent {
            HermesTheme(ColorScheme.Dark) {
                CompositionLocalProvider(LocalDesktopLayout provides true) {
                    ProvideAppWords {
                        Box(Modifier.width(336.dp)) {
                            ActionIssueCard(item = item, onClick = {}, onDismiss = {})
                        }
                    }
                }
            }
        }
        waitForIdle()

        val statusNode = onNodeWithText("Needs action", useUnmergedTree = true)
        statusNode.assertIsDisplayed()
        val statusBounds = statusNode.getUnclippedBoundsInRoot()
        val statusWidth = (statusBounds.right - statusBounds.left).value
        val statusHeight = (statusBounds.bottom - statusBounds.top).value
        assertTrue(statusHeight < statusWidth, "expected single-line width > height, got ${statusWidth}x${statusHeight}")
        assertTrue(statusHeight < 32f, "expected single-line height < 32dp, got $statusHeight")

        val statusLayout = mutableListOf<TextLayoutResult>()
        statusNode.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(statusLayout) }
        assertTrue(statusLayout.isNotEmpty(), "expected TextLayoutResult for status label")
        assertEquals(1, statusLayout.first().lineCount)
        assertFalse(statusLayout.first().isLineEllipsized(0), "status label should not be ellipsized")
    }

    @Test
    fun longTimeLabelKeepsExecutionFailedSingleLine() = runDesktopComposeUiTest(width = 400, height = 300) {
        val item = ActionInboxItem(
            id = "item-2",
            channel = "channel",
            sender = "Sender",
            timeLabel = "2026-01-15 09:00 UTC; cutoff 07:31:36",
            summary = "Summary line",
            status = "error",
        )

        setContent {
            HermesTheme(ColorScheme.Light) {
                CompositionLocalProvider(LocalDesktopLayout provides true) {
                    ProvideAppWords {
                        Box(Modifier.width(336.dp)) {
                            ActionIssueCard(item = item, onClick = {}, onDismiss = {})
                        }
                    }
                }
            }
        }
        waitForIdle()

        val statusNode = onNodeWithText("Execution failed", useUnmergedTree = true)
        statusNode.assertIsDisplayed()
        val statusBounds = statusNode.getUnclippedBoundsInRoot()
        val statusWidth = (statusBounds.right - statusBounds.left).value
        val statusHeight = (statusBounds.bottom - statusBounds.top).value
        assertTrue(statusHeight < statusWidth, "expected single-line width > height, got ${statusWidth}x${statusHeight}")
        assertTrue(statusHeight < 32f, "expected single-line height < 32dp, got $statusHeight")

        val statusLayout = mutableListOf<TextLayoutResult>()
        statusNode.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(statusLayout) }
        assertTrue(statusLayout.isNotEmpty(), "expected TextLayoutResult for status label")
        assertEquals(1, statusLayout.first().lineCount)
        assertFalse(statusLayout.first().isLineEllipsized(0), "status label should not be ellipsized")
    }

    @Test
    fun shortTimeLabelKeepsStatusAdjacent() = runDesktopComposeUiTest(width = 400, height = 300) {
        val item = ActionInboxItem(
            id = "item-3",
            channel = "channel",
            sender = "Sender",
            timeLabel = "01/15",
            summary = "Summary line",
            status = "open",
        )

        setContent {
            HermesTheme(ColorScheme.Dark) {
                CompositionLocalProvider(LocalDesktopLayout provides true) {
                    ProvideAppWords {
                        Box(Modifier.width(336.dp)) {
                            ActionIssueCard(item = item, onClick = {}, onDismiss = {})
                        }
                    }
                }
            }
        }
        waitForIdle()

        val timeBounds = onNodeWithText("01/15", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val statusBounds = onNodeWithText("Needs action", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val timeWidth = (timeBounds.right - timeBounds.left).value
        assertTrue(timeWidth < 80f, "expected short timeLabel to wrap content, got width=$timeWidth")
        val gap = (statusBounds.left - timeBounds.right).value
        assertTrue(gap in 8f..40f, "expected status adjacent to short timeLabel, got gap=$gap")
    }
}
