package dev.hermeskotlin.core.pulse

import dev.hermeskotlin.core.connection.ConnectionState
import dev.hermeskotlin.core.connection.GatewayConnection
import dev.hermeskotlin.core.network.HermesJson
import dev.hermeskotlin.core.rpc.JsonRpcClient
import dev.hermeskotlin.core.rpc.RpcException
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

@Serializable
data class PulseQuietHours(
    val enabled: Boolean = true,
    @SerialName("start_hour") val startHour: Int = 21,
    @SerialName("end_hour") val endHour: Int = 7,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class PulseSources(
    @SerialName("tasks") @JsonNames("directus") val tasks: Boolean = true,
    val calendar: Boolean = true,
    val inbox: Boolean = true,
    val dispatch: Boolean = true,
)

@Serializable
data class PulseMcpCheck(
    val server: String = "",
    val enabled: Boolean = false,
    val modes: List<String> = DEFAULT_MODES,
    val instruction: String = "",
) {
    companion object {
        val DEFAULT_MODES = listOf(PulseModes.MODE_MORNING, PulseModes.MODE_EOD)
    }
}

@Serializable
data class PulseAvailableMcp(
    val server: String = "",
    val transport: String = "stdio",
)

@Serializable
data class PulseModes(
    val morning: Boolean = true,
    @SerialName("pre_meeting") val preMeeting: Boolean = true,
    val eod: Boolean = true,
    val urgent: Boolean = true,
    @SerialName("weekly_review") val weeklyReview: Boolean = true,
) {
    fun isEnabled(mode: String): Boolean = when (mode) {
        MODE_MORNING -> morning
        MODE_PRE_MEETING -> preMeeting
        MODE_EOD -> eod
        MODE_URGENT -> urgent
        MODE_WEEKLY_REVIEW -> weeklyReview
        else -> true
    }

    fun withMode(mode: String, enabled: Boolean): PulseModes = when (mode) {
        MODE_MORNING -> copy(morning = enabled)
        MODE_PRE_MEETING -> copy(preMeeting = enabled)
        MODE_EOD -> copy(eod = enabled)
        MODE_URGENT -> copy(urgent = enabled)
        MODE_WEEKLY_REVIEW -> copy(weeklyReview = enabled)
        else -> this
    }

    companion object {
        const val MODE_MORNING = "morning"
        const val MODE_PRE_MEETING = "pre_meeting"
        const val MODE_EOD = "eod"
        const val MODE_URGENT = "urgent"
        const val MODE_WEEKLY_REVIEW = "weekly_review"
        val ALL_MODES = listOf(MODE_MORNING, MODE_PRE_MEETING, MODE_EOD, MODE_URGENT, MODE_WEEKLY_REVIEW)
        val HIGH_FREQ_MODES = setOf(MODE_PRE_MEETING, MODE_URGENT)
    }
}

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class PulseThresholds(
    @SerialName("meeting_min_minutes") val meetingMinMinutes: Int = 20,
    @SerialName("meeting_max_minutes") val meetingMaxMinutes: Int = 65,
    @SerialName("resurface_hours") val resurfaceHours: Int = 20,
    @SerialName("max_items") val maxItems: Int = 6,
    @SerialName("max_proposals") val maxProposals: Int = 4,
    @SerialName("max_words") val maxWords: Int = 220,
    @SerialName("task_priorities") @JsonNames("directus_priorities") val taskPriorities: List<String> = listOf("urgent", "high"),
    @SerialName("include_overdue") val includeOverdue: Boolean = true,
    @SerialName("include_due_today") val includeDueToday: Boolean = true,
    @SerialName("include_blocked") val includeBlocked: Boolean = true,
)

@Serializable
data class PulseConfig(
    val enabled: Boolean = true,
    @SerialName("quiet_hours") val quietHours: PulseQuietHours = PulseQuietHours(),
    val sources: PulseSources = PulseSources(),
    @SerialName("mcp_checks") val mcpChecks: List<PulseMcpCheck> = emptyList(),
    val modes: PulseModes = PulseModes(),
    val thresholds: PulseThresholds = PulseThresholds(),
    @SerialName("custom_instructions") val customInstructions: String = "",
)

@Serializable
data class PulseModeSchedule(
    @SerialName("job_id") val jobId: String = "",
    val name: String = "",
    val enabled: Boolean = true,
    val schedule: String = "",
    @SerialName("next_run_at") val nextRunAt: String = "",
)

@Serializable
data class PulseRunRecord(
    val id: Long = 0,
    val mode: String = "",
    val tier: Int = 0,
    @SerialName("item_count") val itemCount: Int = 0,
    val delivered: Boolean = false,
    @SerialName("created_at") val createdAt: Double = 0.0,
)

@Serializable
data class PulseStateSnapshot(
    val ok: Boolean = false,
    val error: String? = null,
    val config: PulseConfig = PulseConfig(),
    val schedules: Map<String, PulseModeSchedule> = emptyMap(),
    @SerialName("recent_runs") val recentRuns: List<PulseRunRecord> = emptyList(),
    @SerialName("watermark_count") val watermarkCount: Int = 0,
    @SerialName("available_mcps") val availableMcps: List<PulseAvailableMcp> = emptyList(),
    val warnings: List<String> = emptyList(),
)

@Serializable
data class PulseSignalPreview(
    val key: String = "",
    val source: String = "",
    val title: String = "",
    val summary: String = "",
    val urgent: Boolean = false,
) {
    val displayTitle: String get() = title.ifBlank { summary.ifBlank { key } }
}

@Serializable
data class PulseRunResult(
    val ok: Boolean = false,
    val error: String? = null,
    val mode: String = "",
    val tier: Int = 0,
    val delivered: Boolean = false,
    @SerialName("dry_run") val dryRun: Boolean = true,
    @SerialName("item_count") val itemCount: Int = 0,
    val items: List<PulseSignalPreview> = emptyList(),
    val mcps: List<String> = emptyList(),
    val reason: String? = null,
    val detail: String? = null,
)

@Serializable
data class PulseClearWatermarksResult(
    val ok: Boolean = false,
    val error: String? = null,
    val cleared: Int = 0,
    @SerialName("watermark_count") val watermarkCount: Int = 0,
)

/**
 * RPC client for gateway Proactive Pulse settings (`plugin.motherbase-interact.dispatch`).
 */
class PulseApi(private val connection: GatewayConnection) {

    suspend fun getConfig(): PulseStateSnapshot {
        val raw = dispatch("pulse_config_get")
            ?: return PulseStateSnapshot(ok = false, error = UNAVAILABLE_ERROR)
        return runCatching {
            HermesJson.decodeFromString(PulseStateSnapshot.serializer(), raw)
        }.getOrElse {
            PulseStateSnapshot(ok = false, error = "Unreadable Pulse settings response.")
        }
    }

    suspend fun saveConfig(
        config: PulseConfig,
        scheduleExprs: Map<String, String> = emptyMap(),
    ): PulseStateSnapshot {
        val body = buildJsonObject {
            put("config", HermesJson.encodeToJsonElement(PulseConfig.serializer(), config))
            if (scheduleExprs.isNotEmpty()) {
                putJsonObject("schedules") {
                    scheduleExprs.forEach { (mode, expr) ->
                        putJsonObject(mode) {
                            put("schedule", expr.trim())
                            put("enabled", config.modes.isEnabled(mode))
                        }
                    }
                }
            }
        }
        val raw = dispatch("pulse_config_set $body")
            ?: return PulseStateSnapshot(ok = false, error = UNAVAILABLE_ERROR)
        return runCatching {
            HermesJson.decodeFromString(PulseStateSnapshot.serializer(), raw)
        }.getOrElse {
            PulseStateSnapshot(ok = false, error = "Unreadable Pulse save response.")
        }
    }

    suspend fun runNow(
        mode: String,
        dryRun: Boolean = true,
        force: Boolean = true,
    ): PulseRunResult {
        val body = buildJsonObject {
            put("mode", mode)
            put("dry_run", dryRun)
            put("force", force)
        }
        val raw = dispatch("pulse_run $body")
            ?: return PulseRunResult(ok = false, error = UNAVAILABLE_ERROR)
        return runCatching {
            HermesJson.decodeFromString(PulseRunResult.serializer(), raw)
        }.getOrElse {
            PulseRunResult(ok = false, error = "Unreadable Pulse run response.")
        }
    }

    suspend fun clearWatermarks(): PulseClearWatermarksResult {
        val raw = dispatch("pulse_clear_watermarks")
            ?: return PulseClearWatermarksResult(ok = false, error = UNAVAILABLE_ERROR)
        return runCatching {
            HermesJson.decodeFromString(PulseClearWatermarksResult.serializer(), raw)
        }.getOrElse {
            PulseClearWatermarksResult(ok = false, error = "Unreadable watermark reset response.")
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
        private const val UNAVAILABLE_ERROR = "Proactive Pulse settings plugin is not available on this gateway."
    }
}
