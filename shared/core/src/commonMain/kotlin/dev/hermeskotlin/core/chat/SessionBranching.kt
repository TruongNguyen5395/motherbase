package dev.hermeskotlin.core.chat

import dev.hermeskotlin.core.rpc.JsonRpcClient
import dev.hermeskotlin.core.rpc.RpcException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

private const val BRANCH_METHOD_NOT_FOUND = -32601
private val BRANCH_RETRY_REASONS = setOf("revision_conflict", "stale_generation")

/**
 * Branches a stored session into an independent child session on either Hermes 1.0+ session authority
 * (`session.resume` + revision-fenced `session.mutate { operation = "branch" }`) or legacy gateways
 * (`session.branch_whole` / `session.branch`).
 *
 * Returns `branchedSessionId to title` (title may be null on session authority, which derives the
 * child title server-side and returns it when the child session is resumed).
 */
@OptIn(ExperimentalUuidApi::class)
suspend fun branchSession(
    client: JsonRpcClient,
    storedSessionId: String,
    runtimeId: String,
    profile: String?,
    keepCount: Int? = null,
    throughMessageId: Long? = null,
): Pair<String, String?> {
    if (client.sessionAuthority) {
        return branchViaAuthority(
            client = client,
            sessionId = storedSessionId.ifBlank { runtimeId },
            profile = profile,
            throughMessageId = throughMessageId,
        )
    }
    val params = buildJsonObject {
        put("session_id", runtimeId)
        keepCount?.let { put("count", it) }
    }
    val result = try {
        client.request(if (keepCount == null) "session.branch_whole" else "session.branch", params) as? JsonObject
    } catch (e: RpcException) {
        // Gateways older than branch_whole only have session.branch.
        if (e.code != BRANCH_METHOD_NOT_FOUND) throw e
        client.request("session.branch", params) as? JsonObject
    }
    val stored = result.branchText("stored_session_id")
        ?: result.branchText("branched_session_id")
        ?: throw RpcException(0, "The gateway didn't say where the branch went.")
    val title = result.branchText("title")
    return stored to title
}

@OptIn(ExperimentalUuidApi::class)
private suspend fun branchViaAuthority(
    client: JsonRpcClient,
    sessionId: String,
    profile: String?,
    throughMessageId: Long?,
): Pair<String, String?> {
    suspend fun attempt(): Pair<String, String?> {
        val resumed = client.request(
            "session.resume",
            buildJsonObject {
                put("session_id", sessionId)
                profile?.takeIf { it.isNotBlank() }?.let { put("profile", it) }
                put("omit_messages", true)
            },
        ) as? JsonObject ?: throw RpcException(0, "The gateway returned an empty session resume response.")
        val canonicalId = resumed.branchText("session_id") ?: sessionId
        val revision = resumed.branchInt("revision")
            ?: throw RpcException(0, "The gateway didn't report a session revision.")
        val generation = resumed.branchInt("execution_generation")
            ?: throw RpcException(0, "The gateway didn't report a session generation.")

        val result = client.request(
            "session.mutate",
            buildJsonObject {
                put("session_id", canonicalId)
                profile?.takeIf { it.isNotBlank() }?.let { put("profile", it) }
                put("request_id", Uuid.random().toString())
                put("expected_revision", revision)
                put("expected_generation", generation)
                put("operation", "branch")
                put(
                    "payload",
                    buildJsonObject {
                        throughMessageId?.let { put("through_message_id", it) }
                    },
                )
            },
        ) as? JsonObject ?: throw RpcException(0, "The gateway returned an empty branch response.")

        val branched = result.branchText("branched_session_id")
            ?: result.branchText("stored_session_id")
            ?: throw RpcException(0, "The gateway didn't say where the branch went.")
        val title = result.branchText("title")
        return branched to title
    }

    return try {
        attempt()
    } catch (e: RpcException) {
        if (e.reason !in BRANCH_RETRY_REASONS) throw e
        attempt()
    }
}

private fun JsonObject?.branchText(key: String): String? =
    (this?.get(key) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.takeIf { it.isNotBlank() }

private fun JsonObject?.branchInt(key: String): Int? =
    (this?.get(key) as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
