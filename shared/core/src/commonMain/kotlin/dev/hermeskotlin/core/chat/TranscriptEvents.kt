package dev.hermeskotlin.core.chat

import dev.hermeskotlin.core.network.HermesJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

enum class TriggerKind {
    Pulse,
    Cron,
    Webhook,
    Inbox,
    Task,
    Discussion,
    Auto,
}

/**
 * A transcript row the machinery wrote rather than the person: Hermes stores most of them as user turns,
 * because the agent has to read them, but showing them as the user's prompts would put words in their mouth.
 */
sealed interface TranscriptEvent {
    /** Another bot's message (Bot Mode's `message_agent`, a relay or `hermes peer`). */
    data class FromBot(val sender: String, val handle: String?, val body: String) : TranscriptEvent

    /** How a message this bot sent another one ended: the reply, or why there isn't one (yet). */
    data class Delivery(val target: String?, val outcome: DeliveryOutcome) : TranscriptEvent

    /** A background process the agent started has finished; [output] is what it printed. */
    data class Process(val title: String, val output: String, val failed: Boolean) : TranscriptEvent

    /** A scheduled job's output, handed to the bot to act on (cron `deliver: bot-chat`, or a mirror). */
    data class Routine(val name: String, val body: String) : TranscriptEvent

    /** A legacy compaction handoff kept as reference for the agent, not a prompt or reply. */
    data class Compaction(val body: String) : TranscriptEvent

    /** Consecutive background entries, folded together without moving them past a reply or failure. */
    data class SystemMessages(val entries: List<TranscriptEvent>, val firstKey: String) : TranscriptEvent

    /** A turn that didn't complete, in the gateway's words. */
    data class FailedTurn(val text: String) : TranscriptEvent

    /** A one-line fact about the session, e.g. that the model changed. */
    data class Label(val text: String) : TranscriptEvent

    /** An automated trigger envelope (pulse, scheduled cron prompt, webhook, inbox action, task, discussion, or auto). */
    data class AutomatedTrigger(
        val kind: TriggerKind,
        val source: String,
        val title: String,
        val summary: String? = null,
        val body: String = "",
        val monospaceBody: Boolean = false,
    ) : TranscriptEvent
}

sealed interface DeliveryOutcome {
    data class Replied(val text: String) : DeliveryOutcome

    /** The other bot read it and chose to say nothing. */
    data object NoReply : DeliveryOutcome

    /** Still on its way or its fate unknown: the message must not be sent again. */
    data class Waiting(val detail: String?) : DeliveryOutcome

    data class Failed(val reason: String?, val detail: String?) : DeliveryOutcome {
        /** The gateway's typed reason in words (tools/bot_failure_reasons.py), else its own message. */
        val label: String get() = reason?.let(REASON_LABELS::get) ?: detail?.lineSequence()?.firstOrNull()?.take(120) ?: "delivery failed"
    }
}

/** Classifies stored rows. Ported from Desktop's renderers and the gateway's own formats; see docs/bot-mode-integration.md §6. */
object TranscriptRows {

    /** User rows that are machinery the agent reads but nobody needs to see. */
    fun isNoise(row: String, displayKind: String?): Boolean =
        (displayKind == "internal_notification" && routine(row) == null) || row.startsWith("[System:") || HEARTBEAT.containsMatchIn(row)

    /** Older gateways/plugins kept handoffs under either user or assistant without a display kind. */
    fun compaction(text: String): TranscriptEvent.Compaction? {
        // The whole introduction every shipped prefix shares, as the gateway matches it (hermes_state_common.py),
        // so a prompt that merely starts with the bracketed label stays a prompt.
        val trimmed = text.trim()
        val prefix = listOf(SUMMARY_INTRO, LEGACY_SUMMARY_PREFIX).firstOrNull(trimmed::startsWith) ?: return null
        // A legacy carrier can hold a real ask after the summary. Without a display projection,
        // leave that whole row visible rather than hide the ask and its prompt actions.
        if (trimmed.substringAfter(SUMMARY_END, "").isNotBlank()) return null
        // What the summary says, without the instructions to the agent before it (they all end the same way).
        val body = trimmed.substringBefore(SUMMARY_END)
            .let { if (prefix == SUMMARY_INTRO && PREFIX_END in it) it.substringAfter(PREFIX_END) else it.removePrefix(prefix) }
        return TranscriptEvent.Compaction(body.trim())
    }

    /**
     * What a stored user row really is, or null when the person wrote it. [deliveries] maps the process ids
     * of this chat's `message_agent` sends to whom they went, to name a delivery's other end.
     */
    fun classify(text: String, displayKind: String?, deliveries: Map<String, String> = emptyMap()): List<TranscriptEvent>? {
        val row = text.trim()
        AgentMessage.parse(row)?.let { return listOf(TranscriptEvent.FromBot(it.sender, it.handle, it.body)) }
        routine(row)?.let { return listOf(it) }
        if (displayKind == "process_complete" || displayKind == "async_delegation_complete" || PROCESS.matches(row)) {
            val parts = row.split(BATCH_SPLIT).mapNotNull { processEvent(it, deliveries) }
            if (parts.isNotEmpty()) return parts
        }
        automatedTrigger(row)?.let { return listOf(it) }
        return when (displayKind) {
            "model_switch" -> listOf(TranscriptEvent.Label("Model changed"))
            "personality_switch" -> listOf(TranscriptEvent.Label("Personality changed"))
            "auto_continue" -> listOf(TranscriptEvent.Label("Resumed an interrupted turn"))
            else -> null
        }
    }

    /**
     * A reply that is only one of Hermes' intentional-silence tokens: the bot chose to say nothing, which shows
     * as nothing (gateway/response_filters.py `is_intentional_silence_response`).
     */
    fun isSilence(text: String): Boolean {
        val stripped = text.trim()
        if (stripped.isEmpty() || stripped.length > 64) return false
        fun normal(value: String) = value.uppercase().replace(Regex("\\s+"), " ").trim()
        if (normal(stripped) in SILENCE) return true
        // Edge punctuation (other than brackets) is stripped too: *NO_REPLY*, .NO_REPLY
        val trimmed = stripped.trim { !it.isLetterOrDigit() && !it.isWhitespace() && it != '[' && it != ']' && it != '_' }
        return trimmed.isNotEmpty() && normal(trimmed) in SILENCE
    }

    /** `message_agent`'s acknowledgement: which background process carries the message, and to whom. */
    fun deliveryAck(result: String?): Pair<String, String>? {
        val obj = runCatching { HermesJson.parseToJsonElement(result ?: return null) as? JsonObject }.getOrNull() ?: return null
        val process = obj.text("process_id") ?: return null
        val to = obj.text("to")?.removePrefix("@") ?: return null
        return process to to
    }

    private fun processEvent(part: String, deliveries: Map<String, String>): TranscriptEvent? {
        val body = part.trim().removePrefix("[IMPORTANT:").trim().removeSuffix("]").trim()
        val headline = body.lineSequence().firstOrNull()?.trim().orEmpty()
        if (BATCH_HEADER.containsMatchIn(headline)) return null
        val command = COMMAND.find(body)?.groupValues?.get(1)?.trim()
        val output = body.substringAfter("\nOutput:", "").trim()
        val failed = FAILED_STATUS.containsMatchIn(headline)
        val processId = PROCESS_ID.find(headline)?.groupValues?.get(1)
        val target = processId?.let(deliveries::get)
        if (target != null || command?.let(DELIVERY_COMMAND::containsMatchIn) == true) {
            return TranscriptEvent.Delivery(target ?: command?.let(::deliveryTarget), deliveryOutcome(output, failed))
        }
        val title = command?.let { "Background process finished: ${it.take(80)}" } ?: headline.ifEmpty { "Background process finished" }
        return TranscriptEvent.Process(title, output, failed)
    }

    private fun deliveryTarget(command: String): String? {
        val profile = TARGET_PROFILE.find(command)?.groupValues?.get(1) ?: PEER_TARGET.find(command)?.groupValues?.get(1) ?: return null
        // The primary bot answers to @hermes.
        return if (profile == "default") "hermes" else profile
    }

    /** The runner's stdout in one of its shapes (tools/bot_mode_dm.py, hermes_cli/subcommands/peer.py). */
    internal fun deliveryOutcome(output: String, exitFailed: Boolean): DeliveryOutcome {
        val text = output.lineSequence().filterNot { SESSION_ID_LINE.matches(it) }.joinToString("\n")
            .replace(RUNNER_NOTE, "").trim()
        if (text.startsWith("{")) {
            val obj = runCatching { HermesJson.parseToJsonElement(text) as? JsonObject }.getOrNull()
            if (obj != null) {
                val status = obj.text("status")
                val reply = obj.text("reply")
                val error = obj.text("error")
                return when {
                    status in WAITING_STATUSES -> DeliveryOutcome.Waiting(obj.text("detail") ?: error)
                    error != null || status == "failed" || status == "cancelled" -> DeliveryOutcome.Failed(obj.text("reason"), error)
                    reply.isNullOrBlank() -> DeliveryOutcome.NoReply
                    else -> DeliveryOutcome.Replied(reply.trim())
                }
            }
        }
        REPLY_FROM.matchEntire(text)?.let { return DeliveryOutcome.Replied(it.groupValues[1].trim()) }
        DELIVERY_FAILED.find(text)?.let { return DeliveryOutcome.Failed(it.groupValues[1], text) }
        if (NOT_YET.containsMatchIn(text)) return DeliveryOutcome.Waiting(text)
        if (exitFailed) return DeliveryOutcome.Failed(null, text.ifEmpty { null })
        if (text.isEmpty() || text == "(no reply)") return DeliveryOutcome.NoReply
        return DeliveryOutcome.Replied(text)
    }

    // Some gateways type cron deliveries as generic internal notifications. Only known envelopes
    // escape that filter; this best-effort presentation match never grants permission to act.
    private fun routine(row: String): TranscriptEvent.Routine? {
        val match = ROUTINE.matchEntire(row) ?: CRON_MIRROR.matchEntire(row) ?: return null
        return TranscriptEvent.Routine(match.groupValues[1], match.groupValues[2].trim())
    }

    private fun automatedTrigger(row: String): TranscriptEvent.AutomatedTrigger? =
        parseAutoTrigger(row)
            ?: parsePulseTrigger(row)
            ?: parseCronPromptTrigger(row)
            ?: parseWebhookTrigger(row)
            ?: parseInboxTrigger(row)
            ?: parseTaskTrigger(row)
            ?: parseDiscussionTrigger(row)

    private fun parseAutoTrigger(row: String): TranscriptEvent.AutomatedTrigger? {
        val match = AUTO_TRIGGER.matchEntire(row) ?: return null
        val parts = match.groupValues[1].split('·', '|').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        val (source, title) = if (parts.size >= 2) {
            parts[0] to parts.drop(1).joinToString(" · ")
        } else {
            "Auto" to parts[0]
        }
        val (summary, body) = extractLeadingSummary(match.groupValues[2].trim())
        val monospace = body.trimStart().startsWith("{") || body.trimStart().startsWith("[")
        return TranscriptEvent.AutomatedTrigger(
            kind = TriggerKind.Auto,
            source = source,
            title = title,
            summary = summary,
            body = body,
            monospaceBody = monospace,
        )
    }

    private fun extractLeadingSummary(rawBody: String): Pair<String?, String> {
        if (rawBody.isEmpty()) return null to ""
        val firstLineEnd = rawBody.indexOf('\n')
        val firstLine = (if (firstLineEnd >= 0) rawBody.substring(0, firstLineEnd) else rawBody).trimEnd('\r').trim()
        val match = AUTO_SUMMARY_LINE.matchEntire(firstLine) ?: return null to rawBody
        val summary = match.groupValues[1].trim().takeIf { it.isNotEmpty() }
        val rest = if (firstLineEnd >= 0) rawBody.substring(firstLineEnd + 1).trim() else ""
        return summary to rest
    }

    private fun parsePulseTrigger(row: String): TranscriptEvent.AutomatedTrigger? {
        val match = PULSE_TRIGGER.matchEntire(row) ?: return null
        val cleanHeader = match.groupValues[1].replace(PULSE_STATE_DIFF_SUFFIX, "").trim()
        val parts = cleanHeader.split('·').map { it.trim() }.filter { it.isNotEmpty() }
        val title = parts.firstOrNull()?.takeIf { it.isNotBlank() } ?: "Proactive Pulse"
        val timestampPart = parts.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
        val body = match.groupValues[2].trim()
        val signalCountText = countPulseSignals(body)?.takeIf { it > 0 }?.let { n ->
            "$n signal${if (n == 1) "" else "s"}"
        }
        val summary = listOfNotNull(signalCountText, timestampPart).joinToString(" · ").takeIf { it.isNotBlank() }
        return TranscriptEvent.AutomatedTrigger(
            kind = TriggerKind.Pulse,
            source = "Pulse",
            title = title,
            summary = summary,
            body = body,
            monospaceBody = true,
        )
    }

    private fun countPulseSignals(body: String): Int? {
        val marker = "Changed/actionable signals:"
        val markerIndex = body.indexOf(marker)
        if (markerIndex < 0) return null
        val afterMarker = body.substring(markerIndex + marker.length)
        val section = PULSE_NEXT_SECTION.find(afterMarker)?.let { afterMarker.substring(0, it.range.first) } ?: afterMarker
        val arrayStart = section.indexOf('[')
        val arrayEnd = section.lastIndexOf(']')
        if (arrayStart < 0 || arrayEnd <= arrayStart) return null
        val jsonSlice = section.substring(arrayStart, arrayEnd + 1)
        return runCatching { (HermesJson.parseToJsonElement(jsonSlice) as? JsonArray)?.size }.getOrNull()
    }

    private fun parseCronPromptTrigger(row: String): TranscriptEvent.AutomatedTrigger? {
        val match = CRON_PROMPT_TRIGGER.matchEntire(row) ?: return null
        var body = match.groupValues[1].trim()
        var runTime: String? = null
        CRON_RUN_TIME.matchEntire(body)?.let { rtMatch ->
            runTime = rtMatch.groupValues[1].trim().takeIf { it.isNotEmpty() }
            body = rtMatch.groupValues[2].trim()
        }
        val rawTitle = firstNonBlankLine(body)
            ?.replace(CRON_TITLE_PREFIX, "")
            ?.replace(COLLAPSE_WS, " ")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val title = when {
            rawTitle == null -> "Scheduled cron job"
            rawTitle.length > 90 -> rawTitle.take(89).trimEnd() + "…"
            else -> rawTitle
        }
        return TranscriptEvent.AutomatedTrigger(
            kind = TriggerKind.Cron,
            source = "Cron",
            title = title,
            summary = runTime,
            body = body,
            monospaceBody = false,
        )
    }

    private fun parseWebhookTrigger(row: String): TranscriptEvent.AutomatedTrigger? {
        val match = WEBHOOK_TRIGGER.matchEntire(row) ?: return null
        val title = match.groupValues[1].trim().takeIf { it.isNotEmpty() } ?: return null
        val body = match.groupValues[2].trim()
        return TranscriptEvent.AutomatedTrigger(
            kind = TriggerKind.Webhook,
            source = "Webhook",
            title = title,
            summary = firstNonBlankLine(body)?.take(80),
            body = body,
            monospaceBody = false,
        )
    }

    private fun parseInboxTrigger(row: String): TranscriptEvent.AutomatedTrigger? {
        val match = INBOX_TRIGGER.matchEntire(row) ?: return null
        val parts = match.groupValues[1].split('·').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        val channel = parts.first()
        val sender = parts.drop(1).joinToString(" · ")
        val body = match.groupValues[2].trim()
        val approvedLine = INBOX_APPROVED.find(body)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
        val (title, summary) = if (approvedLine != null) {
            approvedLine.take(100) to listOf(channel, sender).filter { it.isNotEmpty() }.joinToString(" · ")
        } else {
            sender.ifBlank { channel } to channel.takeIf { sender.isNotEmpty() }
        }
        return TranscriptEvent.AutomatedTrigger(
            kind = TriggerKind.Inbox,
            source = "Inbox",
            title = title,
            summary = summary,
            body = body,
            monospaceBody = false,
        )
    }

    private fun parseTaskTrigger(row: String): TranscriptEvent.AutomatedTrigger? {
        val match = TASK_TRIGGER.matchEntire(row) ?: return null
        val proposalId = match.groupValues[1].trim().takeIf { it.isNotEmpty() }
        val body = match.groupValues[2].trim()
        val topLines = body.lineSequence().take(8).toList()
        val extractedTitle = topLines.firstNotNullOfOrNull { line ->
            TASK_TITLE_LINE.matchEntire(line.trim())?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
        }
        val autonomyMode = topLines.firstNotNullOfOrNull { line ->
            TASK_AUTONOMY_LINE.matchEntire(line.trim())?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
        }
        val title = extractedTitle ?: proposalId?.let { "Task $it" } ?: "Background Task"
        val summary = listOfNotNull(proposalId, autonomyMode).joinToString(" · ").takeIf { it.isNotEmpty() }
        return TranscriptEvent.AutomatedTrigger(
            kind = TriggerKind.Task,
            source = "Task",
            title = title,
            summary = summary,
            body = body,
            monospaceBody = false,
        )
    }

    private fun parseDiscussionTrigger(row: String): TranscriptEvent.AutomatedTrigger? {
        val match = DISCUSSION_TRIGGER.matchEntire(row) ?: return null
        val title = match.groupValues[1].trim().takeIf { it.isNotEmpty() } ?: return null
        val body = match.groupValues[2].trim()
        val newMessagesIndex = body.indexOf("New messages in this thread")
        val summary = if (newMessagesIndex >= 0) {
            DISCUSSION_SPEAKER.find(body.substring(newMessagesIndex))?.groupValues?.get(1)
        } else {
            null
        }
        return TranscriptEvent.AutomatedTrigger(
            kind = TriggerKind.Discussion,
            source = "Discussion",
            title = title,
            summary = summary,
            body = body,
            monospaceBody = false,
        )
    }

    private fun firstNonBlankLine(text: String): String? =
        text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    /** agent/context_compressor.py: the start of SUMMARY_PREFIX and its historical ones, the end they share, the oldest prefix. */
    private const val SUMMARY_INTRO = "[CONTEXT COMPACTION — REFERENCE ONLY] Earlier turns were compacted into the summary below."
    private const val PREFIX_END = "may reflect work described here — avoid repeating it:"
    private const val LEGACY_SUMMARY_PREFIX = "[CONTEXT SUMMARY]:"
    private const val SUMMARY_END = "--- END OF CONTEXT SUMMARY — respond to the message below, not the summary above ---"
    private val HEARTBEAT = Regex("""^\[Background process \S+ heartbeat #\d+ """)
    private val PROCESS = Regex("""^\[IMPORTANT: (?:Background process|\d+ background processes) [\s\S]*]$""")
    private val BATCH_SPLIT = Regex("""\n\n(?=\[IMPORTANT: )""")
    private val BATCH_HEADER = Regex("""^\d+ background processes completed\.""")
    private val COMMAND = Regex("""(?m)^Command: (.*)$""")
    private val PROCESS_ID = Regex("""Background process (\S+)""")
    private val FAILED_STATUS = Regex("""exited \(exit code [1-9]|terminated by|marked lost|failed to start""")
    private val DELIVERY_COMMAND = Regex("""bot_mode_dm\.py\b[\s\S]*--(?:run-delivery|wait-reply)|\bpeer\s+dm\b""")
    private val TARGET_PROFILE = Regex("""(?:^|\s)-p\s+'?"?([a-z0-9][a-z0-9_-]{0,63})'?"?\s+chat\b""")
    private val PEER_TARGET = Regex("""\bpeer\s+dm\s+'?"?([A-Za-z0-9_./-]+)""")
    private val ROUTINE = Regex("""^\[Cronjob "(.+?)" output — [^\]\n]*]\s*([\s\S]*)$""")
    private val CRON_MIRROR = Regex("""^\[Cron delivery: ([^\]\n]+)](?:\n([\s\S]*))?$""")
    /** The CLI runner's own lines around a reply: the session it used, and that it resumed one. */
    private val SESSION_ID_LINE = Regex("""^\s*(?:session_id:\s.*|↻ Resumed session\b.*)$""")
    /** The CLI's note when it resumes an empty session, which lands in the middle of a delivered reply. */
    private val RUNNER_NOTE = Regex("""\s*Session \S+ found but has no messages\. Starting fresh\.""")
    private val REPLY_FROM = Regex("""^Reply from [^:\n]+:\s*([\s\S]*)$""")
    private val DELIVERY_FAILED = Regex("""^Delivery to .+? failed \[reason: ([a-z_]+)]""")
    private val NOT_YET = Regex("""^No reply from .+ within|has its Bot Chat open|Do NOT resend|do not resend""", RegexOption.IGNORE_CASE)
    private val WAITING_STATUSES = setOf("queued", "claimed", "ambiguous")
    private val SILENCE = setOf("[SILENT]", "SILENT", "NO_REPLY", "NO REPLY", "[静默]", "静默", "[沉默]", "沉默")
    private val AUTO_TRIGGER = Regex("""^\[Auto(?::|\s*·)\s*([^\]\r\n]+)][ \t]*(?:\r?\n([\s\S]*))?$""")
    private val AUTO_SUMMARY_LINE = Regex("""^Summary:\s*(.*)$""")
    private val PULSE_TRIGGER = Regex("""^\[Proactive Pulse\s*·\s*([^\]\r\n]+)][ \t]*(?:\r?\n([\s\S]*))?$""")
    private val PULSE_STATE_DIFF_SUFFIX = Regex("""\s*[—–-]\s*system state-diff[\s\S]*$""", RegexOption.IGNORE_CASE)
    private val PULSE_NEXT_SECTION = Regex("""\r?\n\r?\n(?:Instructions|User preferences):""")
    private val CRON_PROMPT_TRIGGER = Regex("""^\[IMPORTANT:\s*You are running as a scheduled cron job\.[\s\S]*?][ \t]*(?:\r?\n([\s\S]*))?$""")
    private val CRON_RUN_TIME = Regex("""^\[CURRENT RUN TIME:\s*([^\]\r\n]+)][ \t]*(?:\r?\n([\s\S]*))?$""")
    private val CRON_TITLE_PREFIX = Regex("""^[#*\-\s]+""")
    private val COLLAPSE_WS = Regex("""\s+""")
    private val WEBHOOK_TRIGGER = Regex("""^\[Webhook delivery:\s*([^\]\r\n]+)][ \t]*(?:\r?\n([\s\S]*))?$""")
    private val INBOX_TRIGGER = Regex("""^\[MotherBase Action Inbox\s*·\s*([^\]\r\n]+)]\s*([\s\S]*)$""")
    private val INBOX_APPROVED = Regex("""(?:Approved reply / instructions from MotherBase|Approved follow-up instructions):[ \t]*\r?\n([^\r\n]+)""")
    private val TASK_TRIGGER = Regex("""^\[Background Task triggered from MotherBase Inline Proposal(?:\s+`?([^`\]\r\n]+)`?\s*)?][ \t]*(?:\r?\n([\s\S]*))?$""")
    private val TASK_TITLE_LINE = Regex("""^Title:\s*(.+)$""")
    private val TASK_AUTONOMY_LINE = Regex("""^Autonomy mode:\s*(.+)$""", RegexOption.IGNORE_CASE)
    private val DISCUSSION_TRIGGER = Regex("""^\[Discussion:\s*"([^"\r\n]+)"]\s*(You are @[\s\S]*)$""")
    private val DISCUSSION_SPEAKER = Regex("""^[ \t]*(@[A-Za-z0-9_.-]+):""", RegexOption.MULTILINE)
}

private val REASON_LABELS = mapOf(
    "target_busy" to "their chat is open elsewhere",
    "runtime_offline" to "their machine is offline",
    "queued_expired" to "it waited too long",
    "delivery_timeout" to "no answer in time",
    "agent_blocked" to "they're blocked",
    "cancelled" to "cancelled",
    "provider_auth_or_access" to "they need to sign in again",
    "provider_quota_limit" to "their quota ran out",
    "provider_rate_limit" to "rate limited",
    "provider_server_error" to "their model provider failed",
    "context_overflow" to "their chat is too long",
    "missing_config" to "they have no model set up",
    "model_unavailable" to "their model is unavailable",
)

/** Only successful background bookkeeping folds away; failures and other bots remain visible. */
internal fun groupSystemMessages(messages: List<ChatMessage>): List<ChatMessage> = buildList {
    val pending = mutableListOf<ChatMessage.Event>()
    fun flush() {
        when (pending.size) {
            0 -> return
            // One alone says what it is, as before: "Model changed" shouldn't need a tap.
            1 -> add(pending.single())
            // Keyed by the newest entry, which an earlier page loaded on scroll-up can't change, so the list
            // keeps its place; the first one is where the group starts in the stored rows.
            else -> add(ChatMessage.Event(pending.last().key,
                TranscriptEvent.SystemMessages(pending.map { it.event }, firstKey = pending.first().key), pending.last().timestamp))
        }
        pending.clear()
    }
    messages.forEach { message ->
        val event = (message as? ChatMessage.Event)?.event
        val fold = when (event) {
            is TranscriptEvent.Compaction, is TranscriptEvent.Routine, is TranscriptEvent.Label -> true
            is TranscriptEvent.Process -> !event.failed
            else -> false
        }
        if (fold) {
            pending += message as ChatMessage.Event
        } else {
            flush()
            add(message)
        }
    }
    flush()
}
