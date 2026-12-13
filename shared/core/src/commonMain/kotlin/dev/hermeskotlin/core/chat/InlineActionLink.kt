package dev.hermeskotlin.core.chat

import dev.hermeskotlin.core.network.HermesJson
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Whitelisted internal MotherBase action links embedded directly inside Markdown prose.
 *
 * Security invariant: `mb://proposal/<id>` carries only an opaque server-issued ID; executable prompts
 * and parameters never ride in Markdown URLs (preventing indirect prompt injection via external text).
 */
sealed interface InlineActionLink {
    data class Proposal(val id: String) : InlineActionLink
    data class Session(val profile: String?, val sessionId: String) : InlineActionLink
    data class Artifact(val path: String) : InlineActionLink
}

private val SAFE_ID_RE = Regex("^[A-Za-z0-9_.:-]{2,128}$")
private val PROPOSAL_URI_IN_TEXT_RE = Regex("""mb://proposal/([A-Za-z0-9_.:-]{2,128})""")

/**
 * Parses a whitelisted `mb://...` link. Rejects query strings, fragments, path traversal, or
 * unknown actions so untrusted text cannot smuggle executable payloads into links.
 */
fun parseInlineActionLink(rawUri: String): InlineActionLink? {
    val uri = rawUri.trim()
    if (!uri.startsWith("mb://", ignoreCase = true)) return null
    if ('?' in uri || '#' in uri || '\n' in uri || '\r' in uri) return null
    val rest = uri.substring(5)
    val slash = rest.indexOf('/')
    if (slash <= 0 || slash == rest.lastIndex) return null
    val host = rest.substring(0, slash).lowercase()
    val tail = rest.substring(slash + 1)
    return when (host) {
        "proposal" -> {
            if ('/' in tail || !SAFE_ID_RE.matches(tail)) null
            else InlineActionLink.Proposal(id = tail)
        }
        "session" -> {
            val parts = tail.split('/')
            when (parts.size) {
                1 -> parts[0].takeIf { SAFE_ID_RE.matches(it) }?.let { InlineActionLink.Session(profile = null, sessionId = it) }
                2 -> {
                    val prof = parts[0].takeIf { SAFE_ID_RE.matches(it) } ?: return null
                    val sid = parts[1].takeIf { SAFE_ID_RE.matches(it) } ?: return null
                    InlineActionLink.Session(profile = prof.takeUnless { it.equals("default", ignoreCase = true) }, sessionId = sid)
                }
                else -> null
            }
        }
        "artifact" -> {
            val path = if (tail.startsWith("/")) tail else "/$tail"
            if (".." in path || path.length > 512) null
            else InlineActionLink.Artifact(path = path)
        }
        else -> null
    }
}

/** Extracts all unique `mb://proposal/<id>` IDs referenced in [markdown], preserving first-seen order. */
fun extractInlineProposalIds(markdown: String): List<String> {
    if ("mb://proposal/" !in markdown) return emptyList()
    return PROPOSAL_URI_IN_TEXT_RE.findAll(markdown)
        .map { it.groupValues[1] }
        .distinct()
        .toList()
}

/** Structured back-reference header emitted when a background proposal task reports back to the main chat. */
@Serializable
data class ThreadBackRef(
    @SerialName("proposal_id") val proposalId: String = "",
    @SerialName("session_id") val sessionId: String = "",
    val profile: String = "default",
    val title: String = "",
    val status: String = "done",
    val artifacts: List<String> = emptyList(),
    @SerialName("graduation_offer") val graduationOffer: Boolean = false,
    @SerialName("pattern_key") val patternKey: String = "",
)

/** Result of stripping a leading `[MB_THREAD_REF {...}]` marker from an assistant message. */
data class ParsedThreadBackRef(
    val ref: ThreadBackRef,
    val body: String,
)

private const val THREAD_REF_PREFIX = "[MB_THREAD_REF "

/**
 * Extracts a leading `[MB_THREAD_REF {...}]` line from [markdown] if present, returning both the
 * parsed reference metadata and the clean reply body without the marker line.
 */
fun parseThreadBackRef(markdown: String): ParsedThreadBackRef? {
    val trimmedStart = markdown.trimStart()
    if (!trimmedStart.startsWith(THREAD_REF_PREFIX)) return null
    val lineEnd = trimmedStart.indexOf('\n')
    val firstLine = (if (lineEnd >= 0) trimmedStart.substring(0, lineEnd) else trimmedStart).trim()
    if (!firstLine.endsWith("]")) return null
    val jsonPart = firstLine.substring(THREAD_REF_PREFIX.length, firstLine.length - 1).trim()
    if (!jsonPart.startsWith("{") || !jsonPart.endsWith("}")) return null
    val parsed = runCatching {
        HermesJson.decodeFromString(ThreadBackRef.serializer(), jsonPart)
    }.getOrNull() ?: return null
    if (parsed.title.isBlank() && parsed.proposalId.isBlank() && parsed.sessionId.isBlank()) return null
    val body = if (lineEnd >= 0) trimmedStart.substring(lineEnd + 1).trimStart() else ""
    return ParsedThreadBackRef(ref = parsed, body = body)
}
