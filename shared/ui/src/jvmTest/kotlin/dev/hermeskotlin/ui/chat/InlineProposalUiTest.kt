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
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.composeunstyled.theme.ColorScheme
import dev.hermeskotlin.core.chat.ChatMessage
import dev.hermeskotlin.core.chat.InlineProposal
import dev.hermeskotlin.core.chat.InlineProposalResource
import dev.hermeskotlin.core.chat.InlineProposalUpdate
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
    fun quickRailDisplaysDetailsArtifactsAndActions() = runDesktopComposeUiTest(width = 420, height = 760) {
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
            steps = listOf("Check module plugins", "Verify shrinking rules"),
            updates = listOf(InlineProposalUpdate("Build verified cleanly", "CI", "09:15")),
        )

        setContent {
            HermesTheme(ColorScheme.Dark) {
                CompositionLocalProvider(LocalDesktopLayout provides true) {
                    ProvideAppWords {
                        Box(Modifier.width(340.dp).height(720.dp)) {
                            InlineProposalQuickRail(
                                proposal = proposal,
                                loading = false,
                                busy = false,
                                availableProfiles = listOf("default", "coder"),
                                onOpenThread = { sid, title, prof -> openedThreads += Triple(sid, title, prof) },
                                onOpenArtifact = { openedArtifacts += it },
                                onTrigger = { _, _ -> },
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
        onNodeWithText("Suggested steps").assertIsDisplayed()
        onNodeWithText("Check module plugins").assertIsDisplayed()
        onNodeWithText("Decisions and updates").performScrollTo().assertIsDisplayed()
        onNodeWithText("All modules verified with zero warnings.").performScrollTo().assertIsDisplayed()
        onNodeWithText("Resources").performScrollTo().assertIsDisplayed()
        onNodeWithText("audit.md").performScrollTo().assertIsDisplayed()
        onNodeWithText("Edit").assertDoesNotExist()

        onNodeWithText("audit.md").performClick()
        waitForIdle()
        assertEquals(listOf("/workspace/reports/audit.md"), openedArtifacts)

        onNodeWithTag("inline_proposal_open_thread_btn").performClick()
        waitForIdle()
        assertEquals(listOf(Triple<String, String, String?>("sess_coder_9", "Audit build config", "coder")), openedThreads)
    }

    @Test
    fun mobileReviewScreenDisplaysStructuredSectionsAndTriggersOnlyOnStartTask() = runDesktopComposeUiTest(width = 360, height = 740) {
        var triggered = 0
        var closed = 0
        val openedArtifacts = mutableListOf<String>()
        val openedInbox = mutableListOf<String>()
        val proposal = InlineProposal(
            id = "prop_rev1",
            title = "Renew domain verification",
            summary = "Registrar notice reports domain suspension pending identity verification.",
            brief = "Summarize missing verification steps and exact deadline from the registrar notice.",
            status = InlineProposal.STATUS_PROPOSED,
            createdAt = 1_700_000_000.0,
            steps = listOf(
                "Summarize registrar notice details",
                "List missing verification steps and deadline",
            ),
            updates = listOf(
                InlineProposalUpdate(
                    text = "Reminder to complete verification before expiry",
                    source = "Registrar Mail",
                    at = "01:03",
                ),
            ),
            resources = listOf(
                InlineProposalResource(
                    title = "Domain suspension warning",
                    subtitle = "16/11",
                    kind = "mail",
                    uri = "/workspace/notes/domain-warning.md",
                ),
                InlineProposalResource(
                    title = "Inbox thread reference",
                    subtitle = "Inbox",
                    kind = "mail",
                    uri = "inbox:47307014bacf:1",
                ),
            ),
        )

        setContent {
            HermesTheme(ColorScheme.Dark) {
                CompositionLocalProvider(LocalDesktopLayout provides false) {
                    ProvideAppWords {
                        InlineProposalReviewScreen(
                            proposal = proposal,
                            loading = false,
                            busy = false,
                            availableProfiles = listOf("default", "coder"),
                            onOpenThread = { _, _, _ -> },
                            onOpenArtifact = { openedArtifacts += it },
                            onOpenInbox = { openedInbox += it },
                            onTrigger = { _, _ -> triggered++ },
                            onClose = { closed++ },
                        )
                    }
                }
            }
        }
        waitForIdle()

        onNodeWithTag("inline_proposal_review_screen").assertIsDisplayed()
        onNodeWithTag("inline_proposal_review_mark_done").assertDoesNotExist()
        onNodeWithText("Suggested steps").performScrollTo().assertIsDisplayed()
        onNodeWithText("Summarize registrar notice details").performScrollTo().assertIsDisplayed()
        onNodeWithText("Decisions and updates").performScrollTo().assertIsDisplayed()
        onNodeWithText("Reminder to complete verification before expiry", substring = true).performScrollTo().assertIsDisplayed()
        onNodeWithText("Resources").performScrollTo().assertIsDisplayed()
        onNodeWithText("Domain suspension warning").performScrollTo().assertIsDisplayed()
        onNodeWithText("Edit").performScrollTo().assertIsDisplayed()
        onNodeWithText("Noticed ", substring = true).performScrollTo().assertIsDisplayed()
        assertEquals(0, triggered)

        onNodeWithText("Domain suspension warning").performScrollTo().performClick()
        waitForIdle()
        assertEquals(listOf("/workspace/notes/domain-warning.md"), openedArtifacts)

        onNodeWithText("Inbox thread reference").performScrollTo().performClick()
        waitForIdle()
        assertEquals(listOf("action_inbox:47307014bacf:1"), openedInbox)

        onNodeWithTag("inline_proposal_start_btn").performClick()
        waitForIdle()
        assertEquals(1, triggered)

        onNodeWithTag("inline_proposal_review_back").performClick()
        waitForIdle()
        assertEquals(1, closed)
    }

    @Test
    fun resourceOpenableHelperRoutesSupportedUrisAndRejectsUnopenableRefs() {
        assertTrue(isResourceOpenable("https://example.com/doc"))
        assertTrue(isResourceOpenable("/workspace/report.md"))
        assertTrue(isResourceOpenable("~/notes.md"))
        assertTrue(isResourceOpenable("file:///workspace/report.md"))
        assertTrue(isResourceOpenable("mb://artifact/workspace/report.md"))
        assertTrue(isResourceOpenable("inbox:47307014bacf:1"))
        assertEquals("action_inbox:47307014bacf:1", resolveInboxOpenKey("inbox:47307014bacf:1"))
        assertEquals("action_inbox:abc", resolveInboxOpenKey("action_inbox:abc"))
        assertTrue(!isResourceOpenable(""))
        assertTrue(!isResourceOpenable("directus:c6453f06"))
        assertTrue(!isResourceOpenable("calendar:event-1"))
    }

    @Test
    fun formatProposalUpdateTimeFormatsIsoAndPreservesPlainLabels() {
        val nowMs = 1_797_235_200_000L // 2026-12-14T08:00:00Z
        val formatted = formatProposalUpdateTime("2026-12-14T14:20:00+07:00", use24Hour = true, nowMillis = nowMs)
        assertTrue(formatted.isNotBlank())
        assertTrue("T" !in formatted && "+07:00" !in formatted, "expected formatted clock time, got $formatted")
        assertEquals("01:03", formatProposalUpdateTime("01:03", use24Hour = true, nowMillis = nowMs))
        assertEquals("", formatProposalUpdateTime("   ", use24Hour = true, nowMillis = nowMs))
    }

    @Test
    fun quickRailHidesDismissedPillAndShowsBriefFallbackWhenStepsEmpty() = runDesktopComposeUiTest(width = 420, height = 700) {
        val proposal = InlineProposal(
            id = "prop_legacy1",
            title = "Draft architecture diagram",
            summary = "Overdue by 6 days, not started.",
            brief = "Collect system flow details from docs and draft the diagram before standup.",
            status = InlineProposal.STATUS_DISMISSED,
            createdAt = 1_700_000_000.0,
            steps = emptyList(),
            updates = listOf(InlineProposalUpdate("Reminder logged", "calendar", "2026-12-14T14:20:00+07:00")),
        )

        setContent {
            HermesTheme(ColorScheme.Light) {
                CompositionLocalProvider(LocalDesktopLayout provides true) {
                    ProvideAppWords {
                        Box(Modifier.width(340.dp).height(640.dp)) {
                            InlineProposalQuickRail(
                                proposal = proposal,
                                loading = false,
                                busy = false,
                                availableProfiles = listOf("default"),
                                onOpenThread = { _, _, _ -> },
                                onOpenArtifact = {},
                                onTrigger = { _, _ -> },
                                onClose = {},
                            )
                        }
                    }
                }
            }
        }
        waitForIdle()

        onNodeWithTag("inline_proposal_rail").assertIsDisplayed()
        onNodeWithText("Dismissed", substring = true).assertDoesNotExist()
        onNodeWithTag("inline_proposal_brief_fallback").assertIsDisplayed()
        onNodeWithText("Collect system flow details from docs and draft the diagram before standup.").assertIsDisplayed()
        onNodeWithText("2026-12-14T14:20:00+07:00").assertDoesNotExist()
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
