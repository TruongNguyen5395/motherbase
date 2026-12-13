package dev.hermeskotlin.ui.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.composeunstyled.theme.ColorScheme
import dev.hermeskotlin.core.chat.ChatMessage
import dev.hermeskotlin.core.chat.InlineProposal
import dev.hermeskotlin.core.chat.ThreadBackRef
import dev.hermeskotlin.core.settings.AppSettings
import dev.hermeskotlin.designsystem.HermesTheme
import dev.hermeskotlin.designsystem.LocalDesktopLayout
import dev.hermeskotlin.designsystem.components.LocalActionLinks
import dev.hermeskotlin.designsystem.components.LocalInlineLinkMeta
import dev.hermeskotlin.designsystem.components.MarkdownText
import dev.hermeskotlin.ui.LocalAppSettings
import dev.hermeskotlin.ui.components.ProvideAppWords
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class InlineProposalUiTest {

    @Test
    fun assistantReplyRendersThreadBackRefHeaderAndGraduationOffer() = runDesktopComposeUiTest(width = 640, height = 480) {
        val openedBackRefs = mutableListOf<ThreadBackRef>()
        val graduationChoices = mutableListOf<Pair<String, Boolean>>()
        val proposal = InlineProposal(
            id = "prop_demo1",
            title = "Prepare weekly agenda",
            status = InlineProposal.STATUS_NEEDS_INPUT,
            linkedSessionId = "sess_demo1",
            targetProfile = "default",
            patternKey = "weekly_agenda",
        )
        val rawBody = """
            [MB_THREAD_REF {"proposal_id":"prop_demo1","session_id":"sess_demo1","profile":"default","title":"Prepare weekly agenda","status":"needs_input","graduation_offer":true,"pattern_key":"weekly_agenda"}]
            Agenda draft is ready in [Weekly Agenda](mb://artifact/workspace/agenda.md).
        """.trimIndent()
        val msg = ChatMessage.Assistant(key = "msg-1", text = rawBody, streaming = false)
        val host = InlineProposalHost(
            statuses = mapOf("prop_demo1" to proposal),
            onOpenBackRef = { _, ref -> openedBackRefs += ref },
            onGraduationDecision = { key, autoRun -> graduationChoices += key to autoRun },
        )

        setContent {
            HermesTheme(ColorScheme.Dark) {
                CompositionLocalProvider(
                    LocalDesktopLayout provides true,
                    LocalAppSettings provides AppSettings(),
                    LocalInlineProposals provides host,
                    LocalInlineLinkMeta provides { uri -> resolveInlineLinkMeta(uri, host.statuses) },
                ) {
                    ProvideAppWords {
                        Box(Modifier.width(460.dp)) {
                            AssistantReply(
                                message = msg,
                                onBranch = null,
                                onRegenerate = null,
                                last = true,
                            )
                        }
                    }
                }
            }
        }
        waitForIdle()

        onNodeWithTag("thread_backref_prop_demo1").assertIsDisplayed()
        onNodeWithText("Prepare weekly agenda").assertIsDisplayed()
        onNodeWithText("Needs input").assertIsDisplayed()
        onNodeWithText("MB_THREAD_REF", substring = true).assertDoesNotExist()
        onNodeWithTag("graduation_offer_weekly_agenda").assertIsDisplayed()

        onNodeWithTag("thread_backref_prop_demo1").performClick()
        waitForIdle()
        assertEquals(1, openedBackRefs.size)
        assertEquals("prop_demo1", openedBackRefs.first().proposalId)

        onNodeWithText("Auto-run").performClick()
        waitForIdle()
        assertEquals(listOf("weekly_agenda" to true), graduationChoices)
    }

    @Test
    fun markdownRendersInlineProposalLinkWithStatusDotAndDoesNotOpenExternalUriHandler() = runDesktopComposeUiTest(width = 640, height = 300) {
        val externalOpened = mutableListOf<String>()
        val actionOpened = mutableListOf<String>()
        val proposal = InlineProposal(
            id = "prop_abc",
            title = "Draft release notes",
            status = InlineProposal.STATUS_RUNNING,
        )
        val statuses = mapOf("prop_abc" to proposal)
        val fakeExternal = object : UriHandler {
            override fun openUri(uri: String) {
                externalOpened += uri
            }
        }

        setContent {
            HermesTheme(ColorScheme.Light) {
                CompositionLocalProvider(
                    LocalDesktopLayout provides true,
                    LocalUriHandler provides fakeExternal,
                    LocalActionLinks provides { uri -> actionOpened += uri },
                    LocalInlineLinkMeta provides { uri -> resolveInlineLinkMeta(uri, statuses) },
                ) {
                    ProvideAppWords {
                        Box(Modifier.width(420.dp)) {
                            MarkdownText("Next step: [Draft release notes](mb://proposal/prop_abc) before standup.")
                        }
                    }
                }
            }
        }
        waitForIdle()

        onNodeWithText("Draft release notes", substring = true).assertIsDisplayed()
        assertTrue(externalOpened.isEmpty())
    }

    @Test
    fun quickRailDisplaysDetailsArtifactsAndActions() = runDesktopComposeUiTest(width = 420, height = 640) {
        val openedThreads = mutableListOf<Triple<String, String, String?>>()
        val openedArtifacts = mutableListOf<String>()
        val proposal = InlineProposal(
            id = "prop_rail1",
            title = "Audit build config",
            summary = "Checks compiler flags and dependencies.",
            brief = "Inspect build.gradle.kts across modules.",
            targetProfile = "coder",
            status = InlineProposal.STATUS_DONE,
            linkedSessionId = "sess_coder_9",
            resultSummary = "All modules verified with zero warnings.",
            artifactPaths = listOf("/workspace/reports/audit.md"),
        )

        setContent {
            HermesTheme(ColorScheme.Dark) {
                CompositionLocalProvider(LocalDesktopLayout provides true) {
                    ProvideAppWords {
                        Box(Modifier.width(340.dp).height(580.dp)) {
                            InlineProposalQuickRail(
                                proposal = proposal,
                                loading = false,
                                busy = false,
                                availableProfiles = listOf("default", "coder"),
                                onOpenThread = { sid, title, prof -> openedThreads += Triple(sid, title, prof) },
                                onOpenArtifact = { openedArtifacts += it },
                                onTrigger = { _, _ -> },
                                onDismiss = {},
                                onClose = {},
                            )
                        }
                    }
                }
            }
        }
        waitForIdle()

        onNodeWithTag("inline_proposal_rail").assertIsDisplayed()
        onNodeWithText("Audit build config").assertIsDisplayed()
        onNodeWithText("All modules verified with zero warnings.").assertIsDisplayed()
        onNodeWithText("audit.md").assertIsDisplayed()

        onNodeWithText("audit.md").performClick()
        waitForIdle()
        assertEquals(listOf("/workspace/reports/audit.md"), openedArtifacts)

        onNodeWithText("Open thread").performClick()
        waitForIdle()
        assertEquals(listOf(Triple<String, String, String?>("sess_coder_9", "Audit build config", "coder")), openedThreads)
    }

    @Test
    fun mobileInlineCardFitsAt360dpAndOpensThread() = runDesktopComposeUiTest(width = 360, height = 420) {
        val openedThreads = mutableListOf<String>()
        val proposal = InlineProposal(
            id = "prop_mob1",
            title = "Summarize customer feedback",
            status = InlineProposal.STATUS_NEEDS_INPUT,
            linkedSessionId = "sess_mob1",
            targetProfile = "default",
            resultSummary = "Need confirmation on Q4 target threshold.",
            artifactPaths = listOf("/workspace/feedback.md"),
        )

        setContent {
            HermesTheme(ColorScheme.Dark) {
                CompositionLocalProvider(LocalDesktopLayout provides false) {
                    ProvideAppWords {
                        Box(Modifier.width(336.dp)) {
                            InlineProposalMobileCard(
                                proposal = proposal,
                                busy = false,
                                onOpenThread = { sid, _, _ -> openedThreads += sid },
                                onOpenArtifact = {},
                                onTrigger = {},
                                onDismiss = {},
                                onClose = {},
                            )
                        }
                    }
                }
            }
        }
        waitForIdle()

        onNodeWithTag("inline_proposal_mobile_card_prop_mob1").assertIsDisplayed()
        onNodeWithText("Summarize customer feedback").assertIsDisplayed()
        onNodeWithText("feedback.md").assertIsDisplayed()

        onNodeWithText("Open thread").performClick()
        waitForIdle()
        assertEquals(listOf("sess_mob1"), openedThreads)
    }
}
