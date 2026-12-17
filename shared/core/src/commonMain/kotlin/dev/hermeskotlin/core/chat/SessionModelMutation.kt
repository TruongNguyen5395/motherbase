package dev.hermeskotlin.core.chat

import dev.hermeskotlin.core.rpc.JsonRpcClient
import dev.hermeskotlin.core.rpc.RpcException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

private val MODEL_RETRY_REASONS = setOf("revision_conflict", "stale_generation")
private const val DEFAULT_CONFIRM_MESSAGE = "This model costs more than usual. Switch anyway?"

/**
 * Switches a live session's model on either Hermes 1.0+ session authority
 * (`session.resume` + revision-fenced `session.mutate { operation = "model" }`) or legacy gateways
 * (`config.set { key = "model" }`).
 *
 * On session authority, the gateway refuses legacy `config.set model` with `use_session_mutation_model`
 * and accepts `session.mutate` (committing immediately when idle, or deferring to the next turn when a
 * turn is running). Guarded targets return [ModelSwitch.NeedsConfirmation] carrying the gateway's
 * bound `confirm` token on session authority, or `confirmToken = null` on legacy gateways (which take
 * `confirm_expensive_model = true`).
 */
suspend fun switchSessionModel(
    client: JsonRpcClient,
    sessionId: String,
    runtimeId: String,
    profile: String?,
    model: String,
    provider: String,
    confirm: Boolean = false,
    confirmToken: String? = null,
): ModelSwitch {
    if (client.sessionAuthority) {
        return switchModelViaAuthority(
            client = client,
            sessionId = sessionId.ifBlank { runtimeId },
            profile = profile,
            model = model,
            provider = provider,
            confirmToken = confirmToken,
        )
    }
    val result = client.request(
        "config.set",
        buildJsonObject {
            put("session_id", runtimeId)
            put("key", "model")
            put("value", "$model --provider $provider --session")
            if (confirm) put("confirm_expensive_model", true)
        },
    ) as? JsonObject
    return if (result.modelBool("confirm_required") == true) {
        ModelSwitch.NeedsConfirmation(result.modelText("confirm_message") ?: DEFAULT_CONFIRM_MESSAGE)
    } else {
        ModelSwitch.Done
    }
}

@OptIn(ExperimentalUuidApi::class)
private suspend fun switchModelViaAuthority(
    client: JsonRpcClient,
    sessionId: String,
    profile: String?,
    model: String,
    provider: String,
    confirmToken: String?,
): ModelSwitch {
    suspend fun attempt(): ModelSwitch {
        val resumed = client.request(
            "session.resume",
            buildJsonObject {
                put("session_id", sessionId)
                profile?.takeIf { it.isNotBlank() }?.let { put("profile", it) }
                put("omit_messages", true)
            },
        ) as? JsonObject ?: throw RpcException(0, "The gateway returned an empty session resume response.")
        val canonicalId = resumed.modelText("session_id") ?: sessionId
        val revision = resumed.modelInt("revision")
            ?: throw RpcException(0, "The gateway didn't report a session revision.")
        val generation = resumed.modelInt("execution_generation")
            ?: throw RpcException(0, "The gateway didn't report a session generation.")

        val result = client.request(
            "session.mutate",
            buildJsonObject {
                put("session_id", canonicalId)
                profile?.takeIf { it.isNotBlank() }?.let { put("profile", it) }
                put("request_id", Uuid.random().toString())
                put("expected_revision", revision)
                put("expected_generation", generation)
                put("operation", "model")
                put(
                    "payload",
                    buildJsonObject {
                        put("model", model)
                        provider.takeIf { it.isNotBlank() }?.let { put("provider", it) }
                        confirmToken?.takeIf { it.isNotBlank() }?.let { put("confirm", it) }
                    },
                )
            },
        ) as? JsonObject ?: throw RpcException(0, "The gateway returned an empty model switch response.")

        if (result.modelText("status") == "confirmation_required" || result.modelBool("confirm_required") == true) {
            return ModelSwitch.NeedsConfirmation(
                message = result.modelText("confirm_message") ?: DEFAULT_CONFIRM_MESSAGE,
                confirmToken = result.modelText("confirm"),
            )
        }
        return ModelSwitch.Done
    }

    return try {
        attempt()
    } catch (e: RpcException) {
        val reason = e.reason ?: e.message.substringBefore(':').trim()
        if (reason !in MODEL_RETRY_REASONS) throw e
        attempt()
    }
}

private fun JsonObject?.modelText(key: String): String? =
    (this?.get(key) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.takeIf { it.isNotBlank() }

private fun JsonObject?.modelBool(key: String): Boolean? =
    (this?.get(key) as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull

private fun JsonObject?.modelInt(key: String): Int? =
    (this?.get(key) as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
