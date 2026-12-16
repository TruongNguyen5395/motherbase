package dev.hermeskotlin.ui.chat

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import com.composeunstyled.theme.ColorScheme
import dev.hermeskotlin.core.chat.TranscriptEvent
import dev.hermeskotlin.core.chat.TriggerKind
import dev.hermeskotlin.designsystem.HermesTheme
import dev.hermeskotlin.designsystem.LocalDesktopLayout
import dev.hermeskotlin.ui.components.ProvideAppWords
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class AutomatedTriggerCardTest {

    @Test
    fun collapsedByDefaultHidesPayloadAndShowsHeaderMetadata() = runDesktopComposeUiTest(width = 640, height = 400) {
        val event = TranscriptEvent.AutomatedTrigger(
            kind = TriggerKind.Pulse,
            source = "Pulse",
            title = "Urgent Interrupt",
            summary = "2 signals · 09:00",
            body = """{"marker":"secret-payload-marker"}""",
            monospaceBody = true,
        )

        setContent {
            HermesTheme(ColorScheme.Dark) {
                CompositionLocalProvider(LocalDesktopLayout provides true) {
                    ProvideAppWords {
                        AutomatedTriggerCard(event)
                    }
                }
            }
        }
        waitForIdle()

        onNodeWithTag("automated-trigger-header").assertIsDisplayed()
        onNodeWithText("Pulse").assertIsDisplayed()
        onNodeWithText("Urgent Interrupt").assertIsDisplayed()
        onNodeWithText("2 signals · 09:00").assertIsDisplayed()
        onNodeWithTag("automated-trigger-body").assertDoesNotExist()
        onNodeWithText("secret-payload-marker", substring = true).assertDoesNotExist()
    }

    @Test
    fun clickingHeaderTogglesExpandedPayloadVisibility() = runDesktopComposeUiTest(width = 640, height = 480) {
        val event = TranscriptEvent.AutomatedTrigger(
            kind = TriggerKind.Webhook,
            source = "Webhook",
            title = "Deploy hook received",
            summary = "main · ok",
            body = """{"marker":"secret-payload-marker"}""",
            monospaceBody = true,
        )

        setContent {
            HermesTheme(ColorScheme.Dark) {
                CompositionLocalProvider(LocalDesktopLayout provides true) {
                    ProvideAppWords {
                        AutomatedTriggerCard(event)
                    }
                }
            }
        }
        waitForIdle()

        onNodeWithText("secret-payload-marker", substring = true).assertDoesNotExist()

        onNodeWithTag("automated-trigger-header").performClick()
        waitForIdle()
        onNodeWithTag("automated-trigger-body").assertIsDisplayed()
        onNodeWithText("secret-payload-marker", substring = true).assertIsDisplayed()

        onNodeWithTag("automated-trigger-header").performClick()
        waitForIdle()
        onNodeWithTag("automated-trigger-body").assertDoesNotExist()
        onNodeWithText("secret-payload-marker", substring = true).assertDoesNotExist()
    }

    @Test
    fun customAutoSourceRendersSourceNameAsBadge() = runDesktopComposeUiTest(width = 640, height = 360) {
        val event = TranscriptEvent.AutomatedTrigger(
            kind = TriggerKind.Auto,
            source = "n8n",
            title = "Daily digest triggered",
            body = "Summary **ready**.",
            monospaceBody = false,
        )

        setContent {
            HermesTheme(ColorScheme.Dark) {
                CompositionLocalProvider(LocalDesktopLayout provides true) {
                    ProvideAppWords {
                        TranscriptEventRow(event)
                    }
                }
            }
        }
        waitForIdle()

        onNodeWithText("n8n").assertIsDisplayed()
        onNodeWithText("Daily digest triggered").assertIsDisplayed()
        onNodeWithText("Auto").assertDoesNotExist()
    }
}
