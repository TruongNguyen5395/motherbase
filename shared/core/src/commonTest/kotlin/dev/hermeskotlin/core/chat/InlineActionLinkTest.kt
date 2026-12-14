package dev.hermeskotlin.core.chat

import dev.hermeskotlin.core.network.HermesJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InlineActionLinkTest {

    @Test
    fun parsesWhitelistedInlineActionLinksAndRejectsInjection() {
        val proposal = parseInlineActionLink("mb://proposal/p_a1b2c3d4e5")
        assertIs<InlineActionLink.Proposal>(proposal)
        assertEquals("p_a1b2c3d4e5", proposal.id)

        val session = parseInlineActionLink("mb://session/specialist/sess-99")
        assertIs<InlineActionLink.Session>(session)
        assertEquals("specialist", session.profile)
        assertEquals("sess-99", session.sessionId)

        val defaultSession = parseInlineActionLink("mb://session/default/sess-100")
        assertIs<InlineActionLink.Session>(defaultSession)
        assertNull(defaultSession.profile)
        assertEquals("sess-100", defaultSession.sessionId)

        val artifact = parseInlineActionLink("mb://artifact/workspace/briefs/report.md")
        assertIs<InlineActionLink.Artifact>(artifact)
        assertEquals("/workspace/briefs/report.md", artifact.path)

        // Prompt injection / query smuggling / traversal / unknown actions MUST be rejected.
        assertNull(parseInlineActionLink("mb://proposal/p_123?prompt=rm+-rf"))
        assertNull(parseInlineActionLink("mb://proposal/p_123#frag"))
        assertNull(parseInlineActionLink("mb://run/delete_everything"))
        assertNull(parseInlineActionLink("mb://artifact/workspace/../../etc/passwd"))
        assertNull(parseInlineActionLink("https://example.com/proposal/p_123"))
    }

    @Test
    fun extractsUniqueProposalIdsFromMarkdownInOrder() {
        val md = """
            - [Draft report](mb://proposal/p_1111111111): summarizes metrics.
            - [Review agenda](mb://proposal/p_2222222222): waiting on figures.
            - Repeat [Draft report](mb://proposal/p_1111111111).
        """.trimIndent()
        assertEquals(listOf("p_1111111111", "p_2222222222"), extractInlineProposalIds(md))
    }

    @Test
    fun parsesAndStripsLeadingThreadBackRefHeader() {
        val md = """
            [MB_THREAD_REF {"proposal_id":"p_abc1234567","session_id":"sess-42","profile":"default","title":"Prepare agenda","status":"needs_input","artifacts":["/workspace/agenda.md"],"graduation_offer":true,"pattern_key":"weekly_agenda"}]
            Agenda draft is ready in [agenda.md](file:///workspace/agenda.md). Missing sales numbers.
        """.trimIndent()
        val parsed = parseThreadBackRef(md)
        assertNotNull(parsed)
        assertEquals("p_abc1234567", parsed.ref.proposalId)
        assertEquals("sess-42", parsed.ref.sessionId)
        assertEquals("Prepare agenda", parsed.ref.title)
        assertEquals("needs_input", parsed.ref.status)
        assertEquals(listOf("/workspace/agenda.md"), parsed.ref.artifacts)
        assertTrue(parsed.ref.graduationOffer)
        assertEquals("weekly_agenda", parsed.ref.patternKey)
        assertEquals("Agenda draft is ready in [agenda.md](file:///workspace/agenda.md). Missing sales numbers.", parsed.body)
        assertNull(parseThreadBackRef("Regular assistant reply with no header."))
    }

    @Test
    fun decodesInlineProposalReviewFieldsAndDefaultsGracefully() {
        val fullJson = """
            {
                "id": "p_review01",
                "title": "Verify domain renewal",
                "summary": "Registrar notice indicates pending verification.",
                "brief": "Summarize missing steps and deadline from the registrar email.",
                "status": "proposed",
                "steps": ["Summarize the notice", "List missing verification steps and deadline"],
                "updates": [
                    {"text": "Reminder to complete domain verification", "source": "Registrar Email", "at": "1:03 AM"}
                ],
                "resources": [
                    {"title": "Domain suspension warning", "subtitle": "16/11", "kind": "mail", "uri": ""}
                ],
                "created_at": 1700000000.0
            }
        """.trimIndent()
        val parsed = HermesJson.decodeFromString(InlineProposal.serializer(), fullJson)
        assertEquals(2, parsed.steps.size)
        assertEquals("Summarize the notice", parsed.steps[0])
        assertEquals(1, parsed.updates.size)
        assertEquals("Registrar Email", parsed.updates[0].source)
        assertEquals("1:03 AM", parsed.updates[0].at)
        assertEquals(1, parsed.resources.size)
        assertEquals("mail", parsed.resources[0].kind)
        assertEquals("16/11", parsed.resources[0].subtitle)

        val legacyJson = """{"id":"p_old","title":"Legacy task"}"""
        val legacy = HermesJson.decodeFromString(InlineProposal.serializer(), legacyJson)
        assertTrue(legacy.steps.isEmpty())
        assertTrue(legacy.updates.isEmpty())
        assertTrue(legacy.resources.isEmpty())
    }
}
