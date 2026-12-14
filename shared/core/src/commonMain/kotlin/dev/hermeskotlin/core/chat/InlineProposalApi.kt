package dev.hermeskotlin.core.chat

import dev.hermeskotlin.core.connection.ConnectionState
import dev.hermeskotlin.core.connection.GatewayConnection
import dev.hermeskotlin.core.network.HermesJson
import dev.hermeskotlin.core.rpc.JsonRpcClient
import dev.hermeskotlin.core.rpc.RpcException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** One timeline note or decision attached to an [InlineProposal] review card. */
@Serializable
data class InlineProposalUpdate(
    val text: String = "",
    val source: String = "",
    val at: String = "",
)

/** One referenced email, document, task, calendar event, or link attached to an [InlineProposal]. */
@Serializable
data class InlineProposalResource(
    val title: String = "",
    val subtitle: String = "",
    val kind: String = "link",
    val uri: String = "",
)

/** Server-stored inline proposal record from `motherbase-interact` (`/opt/data/state/inline_proposals.db`). */
@Serializable
data class InlineProposal(
    val id: String,
    val title: String,
    val summary: String = "",
    val brief: String = "",
    @SerialName("action_kind") val actionKind: String = "spawn_task",
    val instant: Boolean = true,
    @SerialName("target_profile") val targetProfile: String = "default",
    @SerialName("autonomy_mode") val autonomyMode: String = "run_and_report",
    @SerialName("source_ref") val sourceRef: String = "",
    @SerialName("pattern_key") val patternKey: String = "",
    val status: String = STATUS_PROPOSED,
    @SerialName("linked_session_id") val linkedSessionId: String = "",
    @SerialName("parent_session_id") val parentSessionId: String = "",
    @SerialName("parent_profile") val parentProfile: String = "default",
    @SerialName("result_summary") val resultSummary: String = "",
    @SerialName("artifact_paths") val artifactPaths: List<String> = emptyList(),
    val steps: List<String> = emptyList(),
    val updates: List<InlineProposalUpdate> = emptyList(),
    val resources: List<InlineProposalResource> = emptyList(),
    @SerialName("created_at") val createdAt: Double = 0.0,
    @SerialName("updated_at") val updatedAt: Double = 0.0,
    @SerialName("consecutive_untweaked") val consecutiveUntweaked: Int = 0,
    @SerialName("auto_run") val autoRun: Boolean = false,
    @SerialName("graduation_eligible") val graduationEligible: Boolean = false,
) {
    val isRunning: Boolean get() = status == STATUS_RUNNING
    val isNeedsInput: Boolean get() = status == STATUS_NEEDS_INPUT
    val isDone: Boolean get() = status == STATUS_DONE
    val isError: Boolean get() = status == STATUS_ERROR
    val isProposed: Boolean get() = status == STATUS_PROPOSED

    companion object {
        const val STATUS_PROPOSED = "proposed"
        const val STATUS_RUNNING = "running"
        const val STATUS_NEEDS_INPUT = "needs_input"
        const val STATUS_DONE = "done"
        const val STATUS_ERROR = "error"
        const val STATUS_DISMISSED = "dismissed"
    }
}

@Serializable
data class InlineProposalTriggerResult(
    val ok: Boolean = false,
    val error: String? = null,
    @SerialName("already_triggered") val alreadyTriggered: Boolean = false,
    val proposal: InlineProposal? = null,
    @SerialName("inbox_synced") val inboxSynced: Boolean = false,
)

@Serializable
data class InlineProposalDismissResult(
    val ok: Boolean = false,
    val error: String? = null,
    val proposal: InlineProposal? = null,
    @SerialName("inbox_synced") val inboxSynced: Boolean = false,
)

@Serializable
data class InlineProposalGraduationResult(
    val ok: Boolean = false,
    val error: String? = null,
    @SerialName("pattern_key") val patternKey: String = "",
    @SerialName("auto_run") val autoRun: Boolean = false,
)

@Serializable
private data class InlineProposalGetReply(
    val ok: Boolean = false,
    val error: String? = null,
    val proposal: InlineProposal? = null,
)

@Serializable
private data class InlineProposalStatusesReply(
    val ok: Boolean = false,
    val error: String? = null,
    val statuses: Map<String, InlineProposal> = emptyMap(),
)

@Serializable
private data class InlineProposalListReply(
    val ok: Boolean = false,
    val error: String? = null,
    val proposals: List<InlineProposal> = emptyList(),
)

/**
 * Client for `motherbase-interact` server-side Inline Proposal registry RPC (`plugin.motherbase-interact.dispatch`,
 * falling back to `command.dispatch` on gateways before Hermes 1.0 plugin RPC).
 */
class InlineProposalApi(private val connection: GatewayConnection) {

    suspend fun get(id: String): InlineProposal? {
        val body = buildJsonObject { put("id", id) }
        val raw = dispatch("proposal_get $body") ?: return null
        val parsed = runCatching { HermesJson.decodeFromString(InlineProposalGetReply.serializer(), raw) }.getOrNull()
        return parsed?.takeIf { it.ok }?.proposal
    }

    suspend fun statuses(ids: List<String>): Map<String, InlineProposal> {
        val unique = ids.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(64)
        if (unique.isEmpty()) return emptyMap()
        val body = buildJsonObject {
            put("ids", buildJsonArray { unique.forEach { add(JsonPrimitive(it)) } })
        }
        val raw = dispatch("proposal_statuses $body") ?: return emptyMap()
        val parsed = runCatching { HermesJson.decodeFromString(InlineProposalStatusesReply.serializer(), raw) }.getOrNull()
        return parsed?.takeIf { it.ok }?.statuses.orEmpty()
    }

    suspend fun list(activeOnly: Boolean = false, limit: Int = 30): List<InlineProposal> {
        val body = buildJsonObject {
            put("active_only", activeOnly)
            put("limit", limit)
        }
        val raw = dispatch("proposal_list $body") ?: return emptyList()
        val parsed = runCatching { HermesJson.decodeFromString(InlineProposalListReply.serializer(), raw) }.getOrNull()
        return parsed?.takeIf { it.ok }?.proposals.orEmpty()
    }

    suspend fun trigger(
        id: String,
        brief: String? = null,
        targetProfile: String? = null,
        autonomyMode: String? = null,
    ): InlineProposalTriggerResult {
        val body = buildJsonObject {
            put("id", id)
            if (!brief.isNullOrBlank()) put("brief", brief)
            if (!targetProfile.isNullOrBlank()) put("target_profile", targetProfile)
            if (!autonomyMode.isNullOrBlank()) put("autonomy_mode", autonomyMode)
        }
        val raw = dispatch("proposal_trigger $body")
            ?: return InlineProposalTriggerResult(ok = false, error = "Interactive proposal plugin is not available on this gateway.")
        return runCatching {
            HermesJson.decodeFromString(InlineProposalTriggerResult.serializer(), raw)
        }.getOrElse {
            InlineProposalTriggerResult(ok = false, error = "Unreadable trigger response.")
        }
    }

    suspend fun dismiss(id: String): InlineProposalDismissResult {
        val body = buildJsonObject { put("id", id) }
        val raw = dispatch("proposal_dismiss $body")
            ?: return InlineProposalDismissResult(ok = false, error = "Interactive proposal plugin is not available on this gateway.")
        return runCatching {
            HermesJson.decodeFromString(InlineProposalDismissResult.serializer(), raw)
        }.getOrElse {
            InlineProposalDismissResult(ok = false, error = "Unreadable dismiss response.")
        }
    }

    suspend fun setGraduation(patternKey: String, autoRun: Boolean): InlineProposalGraduationResult {
        val body = buildJsonObject {
            put("pattern_key", patternKey)
            put("auto_run", autoRun)
        }
        val raw = dispatch("graduation_set $body")
            ?: return InlineProposalGraduationResult(ok = false, error = "Interactive proposal plugin is not available on this gateway.")
        return runCatching {
            HermesJson.decodeFromString(InlineProposalGraduationResult.serializer(), raw)
        }.getOrElse {
            InlineProposalGraduationResult(ok = false, error = "Unreadable graduation response.")
        }
    }

    private suspend fun dispatch(arg: String): String? {
        val rpc = (connection.state.value as? ConnectionState.Connected)?.client ?: return null
        return runCatching { dispatchRpc(rpc, arg) }.getOrNull()
    }

    private suspend fun dispatchRpc(rpc: JsonRpcClient, arg: String): String? {
        if (rpc.sessionAuthority) {
            val reply = try {
                rpc.request(
                    "plugin.$PLUGIN_COMMAND.dispatch",
                    buildJsonObject { put("arg", arg) },
                )
            } catch (e: RpcException) {
                if (e.code == METHOD_NOT_FOUND) return null
                throw e
            }
            val obj = reply as? JsonObject ?: return null
            return (obj["output"] as? JsonPrimitive)?.contentOrNull
        }
        val reply = try {
            rpc.request(
                "command.dispatch",
                buildJsonObject {
                    put("name", PLUGIN_COMMAND)
                    put("arg", arg)
                },
            )
        } catch (e: RpcException) {
            if (e.code == NOT_A_COMMAND) return null
            throw e
        }
        val obj = reply as? JsonObject ?: return null
        if ((obj["type"] as? JsonPrimitive)?.contentOrNull != "plugin") return null
        return (obj["output"] as? JsonPrimitive)?.contentOrNull
    }

    companion object {
        const val PLUGIN_COMMAND = "motherbase-interact"
        private const val METHOD_NOT_FOUND = -32601
        private const val NOT_A_COMMAND = 4018
    }
}
