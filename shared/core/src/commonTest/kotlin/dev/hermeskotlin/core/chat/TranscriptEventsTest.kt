package dev.hermeskotlin.core.chat

import dev.hermeskotlin.core.network.HermesJson
import dev.hermeskotlin.core.sessions.SessionMessage
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TranscriptEventsTest {

    // The row the test gateway stored in test1's Bot Chat after it messaged @hermes (trimmed).
    private val deliveryRow = """[IMPORTANT: Background process proc_acee4d1163fd completed normally (exit code 0).
Command: /opt/hermes/.venv/bin/python3 /opt/hermes/tools/bot_mode_dm.py --run-delivery --author '{"id":"bot:test1","name":"test1","is_bot":true}' query-file /opt/data/profiles/test1/cache/scratch/hermes-dm-568/dm-oxhqd2fp.txt --profile-home /opt/data /opt/hermes/.venv/bin/hermes -p default chat --in '~' -c 'Bot Chat' --create-if-missing -Q
Output:
{"reply": "Status from my end: idle.\n\nDelivery confirmed.", "status": "settled", "delivery_id": "2cc997"}
]"""

    @Test
    fun aDeliveryReceiptSaysWhoAnswered() {
        val event = TranscriptRows.classify(deliveryRow, displayKind = null)?.single()
        assertEquals(TranscriptEvent.Delivery("hermes", DeliveryOutcome.Replied("Status from my end: idle.\n\nDelivery confirmed.")), event)
    }

    @Test
    fun deliveryOutcomesInEachShape() {
        fun outcome(output: String, failed: Boolean = false) = TranscriptRows.deliveryOutcome(output, failed)
        assertIs<DeliveryOutcome.Waiting>(outcome("""{"status":"queued","delivery_id":"d","detail":"Delivery remains pending"}"""))
        assertEquals(
            DeliveryOutcome.Failed("target_busy", "Delivery failed: @x's Bot Chat is open on another surface"),
            outcome("""{"error":"Delivery failed: @x's Bot Chat is open on another surface","reason":"target_busy"}""", failed = true),
        )
        assertEquals("their chat is open elsewhere", (outcome("""{"error":"e","reason":"target_busy"}""") as DeliveryOutcome.Failed).label)
        assertEquals(DeliveryOutcome.Replied("hi"), outcome("Reply from Mac Mini:\nhi"))
        assertEquals("delivery_timeout", (outcome("Delivery to Mac Mini failed [reason: delivery_timeout]: slow") as DeliveryOutcome.Failed).reason)
        assertIs<DeliveryOutcome.Waiting>(outcome("No reply from Mac Mini within 300s. The message may still be processed; do not resend blindly."))
        // A plain CLI turn prints the reply, maybe with its session id.
        assertEquals(DeliveryOutcome.Replied("Done."), outcome("session_id: 2026_x\nDone."))
        assertEquals(DeliveryOutcome.Replied("A fact."), outcome("A fact.\n\n↻ Resumed session 20261005_005623 (Bot Chat)"))
        assertEquals(
            DeliveryOutcome.Replied("No further action needed."),
            outcome("No further action needed. Session 20261005023510 found but has no messages. Starting fresh."),
        )
        assertEquals(DeliveryOutcome.NoReply, outcome(""))
        assertEquals(DeliveryOutcome.NoReply, outcome("(no reply)"))
    }

    @Test
    fun aDeliveryIsNamedByItsAckWhenTheCommandDoesntSay() {
        val row = "[IMPORTANT: Background process proc_9 completed normally (exit code 0).\nCommand: python runner.py\nOutput:\nsure]"
        val event = TranscriptRows.classify(row, "process_complete", deliveries = mapOf("proc_9" to "scribe"))?.single()
        assertEquals(TranscriptEvent.Delivery("scribe", DeliveryOutcome.Replied("sure")), event)
        assertEquals("proc_9" to "scribe", TranscriptRows.deliveryAck("""{"status":"queued","delivery_id":"d","to":"@scribe","process_id":"proc_9"}"""))
    }

    @Test
    fun otherProcessesFoldToOneLine() {
        val row = "[IMPORTANT: Background process proc_1 exited (exit code 2).\nCommand: npm test\nOutput:\n2 failing]"
        assertEquals(TranscriptEvent.Process("Background process finished: npm test", "2 failing", failed = true), TranscriptRows.classify(row, null)?.single())
        val batch = "[IMPORTANT: 2 background processes completed. Review below.]\n\n" +
            "[IMPORTANT: Background process a completed normally (exit code 0).\nCommand: ls\nOutput:\nx]\n\n" +
            "[IMPORTANT: Background process b completed normally (exit code 0).\nCommand: pwd\nOutput:\ny]"
        assertEquals(2, TranscriptRows.classify(batch, "process_complete")?.size)
    }

    @Test
    fun agentMessagesRoutinesAndLabels() {
        assertEquals(
            TranscriptEvent.FromBot("hermes", "hermes", "Quick status check"),
            TranscriptRows.classify("Message from 🤖 hermes (@hermes): Quick status check", null)?.single(),
        )
        assertEquals(
            TranscriptEvent.Routine("Morning brief", "3 new emails"),
            TranscriptRows.classify("[Cronjob \"Morning brief\" output — scheduled job, not the user. Review it, act on anything that needs action, and summarize for the chat.]\n\n3 new emails", null)?.single(),
        )
        assertEquals(TranscriptEvent.Routine("Tickets", "found 2"), TranscriptRows.classify("[Cron delivery: Tickets]\nfound 2", null)?.single())
        assertEquals(TranscriptEvent.Label("Model changed"), TranscriptRows.classify("switched", "model_switch")?.single())
        assertNull(TranscriptRows.classify("What's the weather?", null))
        // A prompt that merely talks about these stays the user's.
        assertNull(TranscriptRows.classify("Why did the [IMPORTANT: Background process thing show up?", null))
    }

    @Test
    fun onlyKnownRoutineEnvelopesEscapeInternalNotificationFiltering() {
        listOf(
            "[Cronjob \"Backup Watch\" output — scheduled job, not the user. Review it, act on anything that needs action, and summarize for the chat.]\r\n\r\nScan complete.",
            "[Cron delivery: Вестник]\nResults\r\n```text\r\nready\r\n```",
            "[Cron delivery: Empty]",
        ).forEach { text ->
            assertFalse(TranscriptRows.isNoise(text, "internal_notification"), text)
            assertIs<TranscriptEvent.Routine>(TranscriptRows.classify(text, "internal_notification")?.single())
        }
        listOf(
            "A cron finished", "Please explain [Cron delivery: Backup]",
            "> [Cron delivery: Backup]\nQuoted output",
            "```text\n[Cron delivery: Backup]\n```",
            "[Cronjob Backup output — malformed]", "[Cron delivery: ]\nMissing name",
            "[System: cron finished]", "[Background process p1 heartbeat #3 — cron check]",
            "[IMPORTANT: Background process p1 completed normally (exit code 0).\nCommand: scan\nOutput:\nready]",
        ).forEach { assertTrue(TranscriptRows.isNoise(it, "internal_notification"), it) }
    }

    @Test
    fun noiseAndSilence() {
        assertTrue(TranscriptRows.isNoise("[System: compacted]", null))
        assertTrue(TranscriptRows.isNoise("[Background process p1 heartbeat #3 — still running", null))
        assertTrue(TranscriptRows.isNoise("wake", "internal_notification"))
        assertFalse(TranscriptRows.isNoise("hello", null))
        listOf("[SILENT]", "NO_REPLY", " no reply ", "*NO_REPLY*", ".NO_REPLY", "静默").forEach { assertTrue(TranscriptRows.isSilence(it), it) }
        listOf("", "I'll stay [SILENT] for now", "SILENTLY").forEach { assertFalse(TranscriptRows.isSilence(it), it) }
    }

    @Test
    fun historyFoldsRepliesToOtherBotsAndHidesSilence() {
        fun row(id: Long, role: String, text: String, toolCalls: String? = null, toolCallId: String? = null, kind: String? = null) = SessionMessage(
            id = id, role = role, content = JsonPrimitive(text), toolCalls = toolCalls?.let(HermesJson::parseToJsonElement),
            toolCallId = toolCallId, displayKind = kind,
        )
        val messages = historyToMessages(
            listOf(
                row(1, "user", "Message from 🤖 hermes (@hermes): how is it going?"),
                row(2, "assistant", "All idle here."),
                row(3, "user", "Message from 🤖 scribe (@scribe): ping"),
                row(4, "assistant", "NO_REPLY"),
                row(5, "user", "Ask scribe for the draft"),
                row(6, "assistant", "", toolCalls = """[{"id":"c1","function":{"name":"message_agent","arguments":"{\"target\":\"@scribe\",\"message\":\"draft?\"}"}}]"""),
                row(7, "tool", """{"status":"queued","delivery_id":"d","to":"@scribe","process_id":"proc_5"}""", toolCallId = "c1"),
                row(8, "user", "Message from 🤖 scribe (@scribe): here it is"),
                row(9, "assistant", "Scribe sent the draft."),
                row(10, "assistant", "Your request was not processed.", kind = "failed_turn"),
            ),
        )
        val replies = messages.filterIsInstance<ChatMessage.Assistant>()
        assertEquals("hermes", replies[0].repliedTo)
        // The silent answer to scribe's ping shows nothing at all.
        assertFalse(replies.any { it.text == "NO_REPLY" })
        // Scribe answering this bot's own question isn't folded away: it's what the person asked for.
        assertNull(replies.last { it.text == "Scribe sent the draft." }.repliedTo)
        assertIs<TranscriptEvent.FailedTurn>((messages.last() as ChatMessage.Event).event)
        assertEquals(3, messages.count { (it as? ChatMessage.Event)?.event is TranscriptEvent.FromBot })
    }

    @Test
    fun autoTriggerParsesSourceTitleSummaryAndMonospaceBody() {
        val jsonTrigger = TranscriptRows.classify(
            "[Auto: Monitor · Disk threshold]\nSummary: Root volume at 92%\n\n{\"host\":\"node-1\",\"usage\":92}",
            null,
        )?.single()
        assertEquals(
            TranscriptEvent.AutomatedTrigger(
                kind = TriggerKind.Auto,
                source = "Monitor",
                title = "Disk threshold",
                summary = "Root volume at 92%",
                body = """{"host":"node-1","usage":92}""",
                monospaceBody = true,
            ),
            jsonTrigger,
        )

        val singlePart = TranscriptRows.classify(
            "[Auto · Weekly backup]\nBackup finished.",
            null,
        )?.single()
        assertEquals(
            TranscriptEvent.AutomatedTrigger(
                kind = TriggerKind.Auto,
                source = "Auto",
                title = "Weekly backup",
                summary = null,
                body = "Backup finished.",
                monospaceBody = false,
            ),
            singlePart,
        )

        val piped = TranscriptRows.classify("[Auto: CI | Build failed | main]\n[1, 2]", null)?.single()
        assertEquals(
            TranscriptEvent.AutomatedTrigger(
                kind = TriggerKind.Auto,
                source = "CI",
                title = "Build failed · main",
                summary = null,
                body = "[1, 2]",
                monospaceBody = true,
            ),
            piped,
        )

        assertNull(TranscriptRows.classify("[Auto:   ]\nBody", null))
    }

    @Test
    fun proactivePulseParsesSignalsAndStaysNoiseWhenInternalNotification() {
        val pulse = """[Proactive Pulse · Urgent Interrupt · 2026-12-16 09:00 — system state-diff for Default Agent, not the user]

Changed/actionable signals:
[{"id":"sig-1"},{"id":"sig-2"}]

Instructions:
Review and reply with [SILENT] if nothing is urgent."""
        val event = TranscriptRows.classify(pulse, null)?.single()
        assertEquals(
            TranscriptEvent.AutomatedTrigger(
                kind = TriggerKind.Pulse,
                source = "Pulse",
                title = "Urgent Interrupt",
                summary = "2 signals · 2026-12-16 09:00",
                body = pulse.substringAfter("]\n\n").trim(),
                monospaceBody = true,
            ),
            event,
        )

        val singleSignalPulse = """[Proactive Pulse · Check-in · 2026-12-16 10:00 - system state-diff for Default Agent]

Changed/actionable signals:
[{"id":"sig-1"}]

User preferences:
Keep concise."""
        val singleEvent = assertIs<TranscriptEvent.AutomatedTrigger>(TranscriptRows.classify(singleSignalPulse, null)?.single())
        assertEquals("1 signal · 2026-12-16 10:00", singleEvent.summary)

        val malformedPulse = """[Proactive Pulse · Check-in · 2026-12-16 11:00]

Changed/actionable signals:
not-json

Instructions:
Check."""
        val malformedEvent = assertIs<TranscriptEvent.AutomatedTrigger>(TranscriptRows.classify(malformedPulse, null)?.single())
        assertEquals("2026-12-16 11:00", malformedEvent.summary)

        assertTrue(TranscriptRows.isNoise(pulse, "internal_notification"))
    }

    @Test
    fun scheduledCronPromptExtractsRunTimeAndSanitizesTitle() {
        val cronPrompt = """[IMPORTANT: You are running as a scheduled cron job. If nothing needs attention, respond with [SILENT]. On error, prefix with [CRON_FAILURE].]

[CURRENT RUN TIME: 2026-12-16 09:00 UTC]

# Weekly   backup   report
Verify snapshots completed."""
        assertEquals(
            TranscriptEvent.AutomatedTrigger(
                kind = TriggerKind.Cron,
                source = "Cron",
                title = "Weekly backup report",
                summary = "2026-12-16 09:00 UTC",
                body = "# Weekly   backup   report\nVerify snapshots completed.",
                monospaceBody = false,
            ),
            TranscriptRows.classify(cronPrompt, null)?.single(),
        )

        val longTitle = "word ".repeat(25).trim()
        val longCron = "[IMPORTANT: You are running as a scheduled cron job. Use [SILENT].]\n\n$longTitle"
        val longEvent = assertIs<TranscriptEvent.AutomatedTrigger>(TranscriptRows.classify(longCron, null)?.single())
        assertTrue(longEvent.title.length <= 90)
        assertTrue(longEvent.title.endsWith("…"))
        assertNull(longEvent.summary)

        val emptyCron = "[IMPORTANT: You are running as a scheduled cron job. Use [SILENT].]"
        val emptyEvent = assertIs<TranscriptEvent.AutomatedTrigger>(TranscriptRows.classify(emptyCron, null)?.single())
        assertEquals("Scheduled cron job", emptyEvent.title)
        assertEquals("", emptyEvent.body)
    }

    @Test
    fun webhookDeliveryParsesTitleAndFirstLineSummary() {
        val webhook = "[Webhook delivery: CI Runner]\nPipeline #104 failed on main\nSee logs for details."
        assertEquals(
            TranscriptEvent.AutomatedTrigger(
                kind = TriggerKind.Webhook,
                source = "Webhook",
                title = "CI Runner",
                summary = "Pipeline #104 failed on main",
                body = "Pipeline #104 failed on main\nSee logs for details.",
                monospaceBody = false,
            ),
            TranscriptRows.classify(webhook, null)?.single(),
        )
        assertNull(TranscriptRows.classify("[Webhook delivery:   ]\nPayload", null))
    }

    @Test
    fun actionInboxParsesApprovedInstructionsAndFallbacks() {
        val approved = """[MotherBase Action Inbox · Alert Channel · ops]

Original message:
Disk usage warning on node-1.

Approved reply / instructions from MotherBase:
Acknowledge receipt and check volume usage."""
        assertEquals(
            TranscriptEvent.AutomatedTrigger(
                kind = TriggerKind.Inbox,
                source = "Inbox",
                title = "Acknowledge receipt and check volume usage.",
                summary = "Alert Channel · ops",
                body = approved.substringAfter("]\n\n"),
                monospaceBody = false,
            ),
            TranscriptRows.classify(approved, null)?.single(),
        )

        val followUp = "[MotherBase Action Inbox · Alert Channel · ops]\nApproved follow-up instructions:\nEscalate to on-call."
        val followUpEvent = assertIs<TranscriptEvent.AutomatedTrigger>(TranscriptRows.classify(followUp, null)?.single())
        assertEquals("Escalate to on-call.", followUpEvent.title)
        assertEquals("Alert Channel · ops", followUpEvent.summary)

        val unapproved = "[MotherBase Action Inbox · Alert Channel · ops]\nPlease inspect this alert."
        val unapprovedEvent = assertIs<TranscriptEvent.AutomatedTrigger>(TranscriptRows.classify(unapproved, null)?.single())
        assertEquals("ops", unapprovedEvent.title)
        assertEquals("Alert Channel", unapprovedEvent.summary)

        val channelOnly = "[MotherBase Action Inbox · Alert Channel]\nPlease inspect this alert."
        val channelOnlyEvent = assertIs<TranscriptEvent.AutomatedTrigger>(TranscriptRows.classify(channelOnly, null)?.single())
        assertEquals("Alert Channel", channelOnlyEvent.title)
        assertNull(channelOnlyEvent.summary)
    }

    @Test
    fun inlineProposalTaskExtractsTitleAutonomyAndFallback() {
        val task = """[Background Task triggered from MotherBase Inline Proposal `prop-101`]
Title: Rotate API keys
Autonomy mode: supervised

Execute key rotation script."""
        assertEquals(
            TranscriptEvent.AutomatedTrigger(
                kind = TriggerKind.Task,
                source = "Task",
                title = "Rotate API keys",
                summary = "prop-101 · supervised",
                body = task.substringAfter("]\n"),
                monospaceBody = false,
            ),
            TranscriptRows.classify(task, null)?.single(),
        )

        val fallbackWithId = "[Background Task triggered from MotherBase Inline Proposal prop-102]\nRun backup."
        val withIdEvent = assertIs<TranscriptEvent.AutomatedTrigger>(TranscriptRows.classify(fallbackWithId, null)?.single())
        assertEquals("Task prop-102", withIdEvent.title)
        assertEquals("prop-102", withIdEvent.summary)

        val fallbackBare = "[Background Task triggered from MotherBase Inline Proposal]\nRun backup."
        val bareEvent = assertIs<TranscriptEvent.AutomatedTrigger>(TranscriptRows.classify(fallbackBare, null)?.single())
        assertEquals("Background Task", bareEvent.title)
        assertNull(bareEvent.summary)
    }

    @Test
    fun discussionTurnExtractsTitleAndFirstSpeaker() {
        val discussion = """[Discussion: "Release checklist"] You are @qa in a discussion thread.

New messages in this thread:
  @ops: Staging deploy finished.
  @dev: All checks passed."""
        assertEquals(
            TranscriptEvent.AutomatedTrigger(
                kind = TriggerKind.Discussion,
                source = "Discussion",
                title = "Release checklist",
                summary = "@ops",
                body = discussion.substringAfter("] "),
                monospaceBody = false,
            ),
            TranscriptRows.classify(discussion, null)?.single(),
        )

        val noNewMessages = """[Discussion: "Architecture review"] You are @ops starting the thread."""
        val noSpeakerEvent = assertIs<TranscriptEvent.AutomatedTrigger>(TranscriptRows.classify(noNewMessages, null)?.single())
        assertEquals("Architecture review", noSpeakerEvent.title)
        assertNull(noSpeakerEvent.summary)
    }

    @Test
    fun userPromptsMentioningTriggerLabelsMidTextAreNotClassified() {
        listOf(
            "Can you explain why [Auto: Monitor · Disk] appeared?",
            "I saw [Proactive Pulse · Urgent] in the logs yesterday.",
            "In [Discussion: \"Release\"] we agreed to wait.",
            "How do I configure [Webhook delivery: CI Runner]?",
            "Forward the [MotherBase Action Inbox · Alert Channel] note.",
            "What does [Background Task triggered from MotherBase Inline Proposal] mean?",
        ).forEach { prompt ->
            assertNull(TranscriptRows.classify(prompt, null), prompt)
        }
    }
}
