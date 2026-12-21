package dev.hermeskotlin.core.rpc

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Rewrites requests for a gateway whose `/api/ws` runs on its session authority (`gateway.ready`
 * `session_authority`, the gateway-hosted Webapp listener). It checks each request against
 * tui_gateway/contracts/canonical_sessions.py, where every key is closed, so this does what Hermes Desktop's own
 * client does there (apps/desktop/src/api/canonical-protocol.ts):
 *
 * - `session.create` names the `gui` surface (stored as `desktop`), sends the reasoning pick as `reasoning` and the
 *   fast pick as `service_tier`, carries a `request_id` and drops what the contract has no field for (`cols`, and the
 *   start instruction's `messages`: such a chat starts without it).
 * - `prompt.submit` carries a `submission_id`.
 * - Every request about a chat opened with a `profile` carries that profile. The gateway routes a named profile's
 *   chat to that profile's own connection, which is the only one that holds it: a send without the profile is
 *   `permission_denied`.
 */
internal class AuthorityRequests(private val newId: () -> String = ::randomId) {
    private val lock = Mutex()

    /** Chat id → the profile it was opened with, for the chats opened on this socket with one. */
    private val profiles = mutableMapOf<String, String>()

    /** Chat id → newest `execution_generation` seen on this socket (monotonically adopted from replies and events). */
    private val generations = mutableMapOf<String, Int>()

    /** [params] for [method] as this gateway takes them. */
    suspend fun prepare(method: String, params: JsonObject): JsonObject {
        val sessionId = params.text("session_id")
        val (profile, generation) = sessionId?.let { id ->
            lock.withLock { profiles[id] to generations[id] }
        } ?: (null to null)
        return when (method) {
            "session.create" -> create(params)
            "prompt.submit" -> params.withProfile(profile) {
                if (params.text("submission_id") == null && params.text("input_id") == null) put("submission_id", newId())
            }
            in GENERATION_CONTROL_METHODS -> params.withProfile(profile) {
                if (params["execution_generation"] == null && generation != null) put("execution_generation", generation)
            }
            else -> params.withProfile(profile) {}
        }
    }

    /** Notes `execution_generation` carried on an incoming `event` frame (top-level or in its payload). */
    suspend fun observeEvent(sessionId: String?, params: JsonObject) {
        val sid = sessionId?.takeIf { it.isNotEmpty() } ?: return
        val generation = params.int("execution_generation")
            ?: (params["payload"] as? JsonObject)?.int("execution_generation")
            ?: return
        adoptGeneration(sid, generation)
    }

    /** Notes the chat [method] opened with [params] (as sent) and answered with [result]. */
    suspend fun answered(method: String, params: JsonObject, result: JsonElement) {
        val obj = result as? JsonObject ?: return
        val profile = params.text("profile")
        if (profile != null) {
            val openedId = when (method) {
                "session.create", "session.resume" -> obj.text("session_id")
                "session.mutate" -> obj.text("branched_session_id")
                else -> null
            }
            if (openedId != null) lock.withLock { profiles[openedId] = profile }
        }
        if (method == "session.events.since") {
            val fallbackSid = params.text("session_id")
            (obj["events"] as? JsonArray)?.forEach { item ->
                val ev = item as? JsonObject ?: return@forEach
                observeEvent(ev.text("session_id") ?: fallbackSid, ev)
            }
            return
        }
        val sid = obj.text("session_id")
            ?: (obj["ref"] as? JsonObject)?.text("session_id")
            ?: params.text("session_id")
        val generation = obj.int("execution_generation")
        if (sid != null && generation != null) adoptGeneration(sid, generation)
    }

    private suspend fun adoptGeneration(sessionId: String, generation: Int) {
        lock.withLock {
            val current = generations[sessionId]
            if (current == null || generation > current) generations[sessionId] = generation
        }
    }

    private fun create(params: JsonObject): JsonObject = buildJsonObject {
        params.forEach { (key, value) -> if (key in CREATE_KEYS) put(key, value) }
        put("source", GUI_SOURCE)
        params.text("reasoning_effort")?.let { put("reasoning", it) }
        val fast = (params["fast"] as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull
        if (params["service_tier"] == null && fast != null) put("service_tier", if (fast) "priority" else "normal")
        if (params["request_id"] == null) put("request_id", newId())
    }

    /** [this] with [profile] added when it has none, then [more]. */
    private inline fun JsonObject.withProfile(profile: String?, more: JsonObjectBuilder.() -> Unit): JsonObject {
        val addProfile = profile != null && this["profile"] == null
        return buildJsonObject {
            this@withProfile.forEach { (key, value) -> put(key, value) }
            if (addProfile) put("profile", profile)
            more()
        }
    }

    private companion object {
        /** The surface label a graphical client creates its chats with (gateway/session_policy.py SURFACES). */
        const val GUI_SOURCE = "gui"

        /** Control RPCs fenced by `execution_generation` on the canonical session authority. */
        val GENERATION_CONTROL_METHODS = setOf(
            "session.interrupt",
            "session.steer",
            "session.redirect",
            "approval.respond",
            "clarify.respond",
        )

        /**
         * The `session.create` keys sent on as they are: `CanonicalCreateParams` with ProfileParams' `profile`, less
         * those set here. The rest (`cols`, the start instruction's `messages`) it has no field for.
         */
        val CREATE_KEYS = setOf(
            "profile", "cwd", "row_cwd", "model", "provider", "base_url", "api_key", "toolsets", "reasoning",
            "max_turns", "ignore_rules", "yolo", "safe_mode", "ignore_user_config", "skills", "checkpoints",
            "accept_hooks", "pass_session_id", "editor", "title", "hidden", "follow_profile_config", "service_tier",
            "cwd_explicit", "run_budget", "verbose", "client_env", "client", "request_id",
        )
    }
}

private fun JsonObject.text(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.takeIf { it.isNotEmpty() }

private fun JsonObject.int(key: String): Int? =
    (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull

@OptIn(ExperimentalUuidApi::class)
private fun randomId(): String = Uuid.random().toString()
