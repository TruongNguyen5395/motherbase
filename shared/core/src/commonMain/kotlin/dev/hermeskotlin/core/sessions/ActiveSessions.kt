package dev.hermeskotlin.core.sessions

import dev.hermeskotlin.core.chat.string
import dev.hermeskotlin.core.connection.ConnectionState
import dev.hermeskotlin.core.connection.GatewayConnection
import dev.hermeskotlin.core.rpc.JsonRpcClient
import dev.hermeskotlin.core.rpc.RpcException
import io.ktor.util.date.getTimeMillis
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlin.concurrent.Volatile

/** What a live session on the gateway is doing, from `session.active_list`. */
enum class LiveStatus {
    Idle,

    /**
     * The agent is still being built. Not a turn: every cold `session.resume` builds one straight away (a chat
     * opened here, on Desktop, a bot chat watched), and the gateway reports this over a turn's own `running`.
     */
    Starting,

    /** A server request (approval, question, secret…) waits for an answer. The row doesn't say which kind. */
    Waiting,
    Working,
    ;

    /**
     * A turn is under way: it may be blocked on the user, but it hasn't ended. [Starting] can't tell a turn
     * from a chat just opened, so it counts as none; a turn on a cold chat shows once its agent is built.
     */
    val running: Boolean get() = this == Working || this == Waiting

    companion object {
        /** `streaming` and `resuming` are in the contract but no handler sets them yet; both are a turn going. */
        fun parse(value: String?): LiveStatus = when (value) {
            "starting" -> Starting
            "waiting" -> Waiting
            "working", "streaming", "resuming" -> Working
            else -> Idle
        }
    }
}

/**
 * One live session: its runtime id on the gateway, what it's doing, its title (blank before it has one),
 * its gateway [source] (e.g. `"cron"`, `"local"`, `"gui"`, null on older gateways), and the [profile] it
 * belongs to when known ([hasProfile] true with `profile == null` means the gateway's launch profile).
 */
data class LiveSession(
    val runtimeId: String,
    val status: LiveStatus,
    val title: String = "",
    val source: String? = null,
    val profile: String? = null,
    val hasProfile: Boolean = false,
) {
    /**
     * True when this session has an active turn. On authority-backed gateways (Hermes 1.0+, [hasProfile] = true),
     * `"starting"` (`LiveStatus.Starting`) is only returned for a queued/admitted turn waiting for the drain,
     * never for a cold `session.resume` without a pending turn.
     */
    val isRunning: Boolean get() = status.running || (hasProfile && status == LiveStatus.Starting)
}

/** The gateway's live sessions by stored session id, as asked at [askedAtMillis] (epoch ms; 0 before any answer). */
data class LiveSessions(val rows: Map<String, LiveSession> = emptyMap(), val askedAtMillis: Long = 0) {
    val statuses: Map<String, LiveStatus> get() = rows.mapValues { it.value.status }
}

/**
 * The status of every live session on the gateway, turns started on other clients included: the list's
 * Running and Needs-attention marks for chats this phone never opened. No event announces a change, so it
 * asks `session.active_list` on each connection, again shortly after an event that may mean a change, and
 * every [pollMs] while something collects [live] ([backgroundPollMs] while [inBackground]). It stops asking
 * when nothing does.
 *
 * The answer covers every profile in the gateway process (the handler ignores `profile`), keyed by stored
 * id: callers match it against the chats they list. Empty while disconnected, so nothing old shows as live.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ActiveSessions(
    private val connection: GatewayConnection,
    scope: CoroutineScope,
    private val pollMs: Long = 10_000,
    private val settleMs: Long = 500,
    private val clock: () -> Long = { getTimeMillis() },
    private val backgroundPollMs: Long = 30_000,
) {
    /** Herald is out of sight: nobody reads the list, only notifications need the statuses, so ask less often. */
    @Volatile
    var inBackground: Boolean = false
        set(value) {
            val back = field && !value
            field = value
            // The answer can be a slow wait old, and the watcher keeps the poll going, so nothing restarts it: ask now.
            if (back) wakes.trySend(Unit)
        }

    /** Ends the wait between asks when Herald comes back in sight or the profile roster changes. */
    private val wakes = Channel<Unit>(Channel.CONFLATED)

    /** Known profile names and launch profile name for multi-profile polling on authority-backed gateways. */
    private val knownProfiles = MutableStateFlow<Pair<Set<String>, String?>>(emptySet<String>() to null)

    /**
     * Registers the gateway's profile roster so authority-backed gateways (Hermes 1.0+), where an unqualified
     * `session.active_list` only covers the launch profile, also poll every sibling profile's live sessions.
     * Passing an empty collection clears the roster (e.g. when switching gateways).
     */
    fun setProfiles(names: Collection<String>, launchProfile: String? = null) {
        val cleaned = names.mapNotNull { it.trim().takeIf(String::isNotEmpty) }.toSet()
        val launch = launchProfile?.trim()?.takeIf(String::isNotEmpty)
        val next = if (cleaned.isEmpty()) emptySet<String>() to null else cleaned to (launch ?: knownProfiles.value.second)
        if (knownProfiles.value != next) {
            knownProfiles.value = next
            wakes.trySend(Unit)
        }
    }

    val live: StateFlow<LiveSessions> = connection.state
        .map { (it as? ConnectionState.Connected)?.client }
        .distinctUntilChanged()
        .flatMapLatest { client -> client?.let(::poll) ?: flowOf(LiveSessions()) }
        .stateIn(scope, SharingStarted.WhileSubscribed(STOP_AFTER_MS), LiveSessions())

    // No empty answer first: collecting again (the sidebar opening) would blank every live mark until the
    // gateway answers. A link dropped while collected clears them on the way (no client); otherwise the last
    // answer stands for that moment, and its time lets newer turn events beat it.
    private fun poll(client: JsonRpcClient): Flow<LiveSessions> = channelFlow {
        val nudges = Channel<Unit>(Channel.CONFLATED)
        launch { client.events.collect { if (it.type in CHANGES) nudges.trySend(Unit) } }
        var discoveredProfiles = false
        while (true) {
            val askedAt = clock()
            val rows = try {
                fetchAll(client, discoverIfEmpty = !discoveredProfiles).also {
                    if (client.sessionAuthority) discoveredProfiles = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: RpcException) {
                // A gateway without the method won't grow one on this socket: keep what's shown, stop asking.
                if (e.code == METHOD_NOT_FOUND) awaitCancellation()
                null
            } catch (e: Exception) {
                // A timeout or a dropped reply: the last answer stands until the next ask.
                null
            }
            if (rows != null) send(LiveSessions(rows, askedAt))
            val nudged = withTimeoutOrNull(if (inBackground) backgroundPollMs else pollMs) {
                select { nudges.onReceive { true }; wakes.onReceive { false } }
            }
            if (nudged == true) {
                // Events come in bursts (a turn's start, its end, the list changing): ask once they settle.
                delay(settleMs)
                nudges.tryReceive()
            }
        }
    }

    private suspend fun fetchAll(client: JsonRpcClient, discoverIfEmpty: Boolean): Map<String, LiveSession> {
        val authority = client.sessionAuthority
        val primary = parse(
            client.request("session.active_list"),
            defaultProfile = null,
            forceHasProfile = authority,
        )
        if (!authority) return primary

        var (profiles, launch) = knownProfiles.value
        if (profiles.isEmpty() && discoverIfEmpty) {
            val discovered = discoverProfiles(client)
            if (discovered != null) {
                val (names, inferredLaunch) = discovered
                if (names.isNotEmpty() && knownProfiles.value.first.isEmpty()) {
                    knownProfiles.value = names to (knownProfiles.value.second ?: inferredLaunch)
                }
                profiles = knownProfiles.value.first
                launch = knownProfiles.value.second
            }
        }

        val siblings = profiles.filterNot { name -> launch != null && name.equals(launch, ignoreCase = true) }
        if (siblings.isEmpty()) return primary

        val merged = LinkedHashMap<String, LiveSession>(primary)
        val siblingResults = coroutineScope {
            siblings.map { profileName ->
                async {
                    try {
                        val reply = client.request(
                            "session.active_list",
                            buildJsonObject { put("profile", profileName) },
                        )
                        parse(reply, defaultProfile = profileName, forceHasProfile = true)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // Unserved sibling (`profile_mismatch`), starting (`runtime_draining`), or transient error.
                        null
                    }
                }
            }.awaitAll()
        }
        for (rows in siblingResults) {
            if (rows == null) continue
            for ((key, session) in rows) {
                if (key !in merged) merged[key] = session
            }
        }
        return merged
    }

    private suspend fun discoverProfiles(client: JsonRpcClient): Pair<Set<String>, String?>? = try {
        val result = client.request("profiles.list", buildJsonObject { put("include_sessions", false) }) as? JsonObject
        val rows = (result?.get("profiles") as? JsonArray).orEmpty().mapNotNull { runCatching { it.jsonObject }.getOrNull() }
        val names = rows.mapNotNull { it.string("name")?.takeIf(String::isNotBlank) }.toSet()
        // Authority `profiles.list` places the launch profile first (`gateway/session_group_controls.py`).
        val launch = rows.firstOrNull()?.string("name")?.takeIf(String::isNotBlank)
        names to launch
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private fun parse(
        result: JsonElement,
        defaultProfile: String? = null,
        forceHasProfile: Boolean = false,
    ): Map<String, LiveSession> =
        ((result as? JsonObject)?.get("sessions") as? JsonArray).orEmpty().mapNotNull { row ->
            val obj = runCatching { row.jsonObject }.getOrNull() ?: return@mapNotNull null
            val key = obj.string("session_key")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val runtimeId = obj.string("id")?.takeIf { it.isNotBlank() } ?: key
            val source = obj.string("source")?.takeIf { it.isNotBlank() }
            val explicitProfile = obj.string("profile")?.takeIf { it.isNotBlank() } ?: defaultProfile
            // Authority-backed gateways (Hermes 1.0+) populate `source` and scope an unqualified
            // `session.active_list` call to the launch profile; legacy gateways omit `source` and span profiles.
            val hasProfile = forceHasProfile || explicitProfile != null || source != null
            key to LiveSession(
                runtimeId = runtimeId,
                status = LiveStatus.parse(obj.string("status")),
                title = obj.string("title").orEmpty(),
                source = source,
                profile = explicitProfile,
                hasProfile = hasProfile,
            )
        }.toMap()

    private companion object {
        /** Events after which a status may have changed. */
        val CHANGES = setOf("sessions.changed", "message.start", "message.complete")
        const val METHOD_NOT_FOUND = -32601

        /** Brief gaps (a screen rotating) keep the poll going. */
        const val STOP_AFTER_MS = 5_000L
    }
}
