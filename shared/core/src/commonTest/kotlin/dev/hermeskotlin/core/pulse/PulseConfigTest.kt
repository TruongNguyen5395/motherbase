package dev.hermeskotlin.core.pulse

import dev.hermeskotlin.core.network.HermesJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PulseConfigTest {

    @Test
    fun decodesGatewaySnapshotAndPreservesSchedulesAndRuns() {
        val raw = """
            {
              "ok": true,
              "config": {
                "enabled": true,
                "quiet_hours": {"enabled": true, "start_hour": 22, "end_hour": 6},
                "sources": {"directus": true, "calendar": false, "inbox": true},
                "modes": {"morning": true, "pre_meeting": false, "eod": true, "urgent": true},
                "thresholds": {
                  "meeting_min_minutes": 15,
                  "meeting_max_minutes": 50,
                  "resurface_hours": 16,
                  "max_items": 5,
                  "max_proposals": 3,
                  "max_words": 180,
                  "directus_priorities": ["urgent", "high", "medium"],
                  "include_overdue": true,
                  "include_due_today": false,
                  "include_blocked": true
                },
                "custom_instructions": "Prioritize blockers first."
              },
              "schedules": {
                "morning": {"job_id": "j1", "name": "Morning Brief", "enabled": true, "schedule": "30 7 * * *"}
              },
              "recent_runs": [
                {"id": 7, "mode": "morning", "tier": 1, "item_count": 3, "delivered": true, "created_at": 1797100000.0}
              ],
              "watermark_count": 4
            }
        """.trimIndent()

        val snap = HermesJson.decodeFromString(PulseStateSnapshot.serializer(), raw)
        assertTrue(snap.ok)
        assertEquals(22, snap.config.quietHours.startHour)
        assertEquals(6, snap.config.quietHours.endHour)
        assertFalse(snap.config.sources.calendar)
        assertFalse(snap.config.modes.isEnabled(PulseModes.MODE_PRE_MEETING))
        assertEquals(listOf("urgent", "high", "medium"), snap.config.thresholds.directusPriorities)
        assertEquals("30 7 * * *", snap.schedules["morning"]?.schedule)
        assertEquals(1, snap.recentRuns.size)
        assertEquals(4, snap.watermarkCount)
    }

    @Test
    fun modesHelperTogglesEachModeIndependently() {
        val base = PulseModes()
        val updated = base.withMode(PulseModes.MODE_EOD, false)
        assertFalse(updated.eod)
        assertTrue(updated.morning)
        assertTrue(updated.preMeeting)
        assertTrue(updated.urgent)
        assertTrue(updated.weeklyReview)
    }

    @Test
    fun weeklyReviewDefaultsToTrueWhenAbsentAndParsesExplicitFalse() {
        val absent = HermesJson.decodeFromString(
            PulseModes.serializer(),
            """{"morning": true, "pre_meeting": true, "eod": true, "urgent": true}""",
        )
        assertTrue(absent.weeklyReview)
        assertTrue(absent.isEnabled(PulseModes.MODE_WEEKLY_REVIEW))

        val disabled = HermesJson.decodeFromString(
            PulseModes.serializer(),
            """{"morning": true, "pre_meeting": true, "eod": true, "urgent": true, "weekly_review": false}""",
        )
        assertFalse(disabled.weeklyReview)
        assertFalse(disabled.isEnabled(PulseModes.MODE_WEEKLY_REVIEW))
    }

    @Test
    fun modesHelperTogglesWeeklyReviewIndependently() {
        val base = PulseModes()
        val updated = base.withMode(PulseModes.MODE_WEEKLY_REVIEW, false)
        assertFalse(updated.weeklyReview)
        assertFalse(updated.isEnabled(PulseModes.MODE_WEEKLY_REVIEW))
        assertTrue(updated.morning)
        assertTrue(updated.preMeeting)
        assertTrue(updated.eod)
        assertTrue(updated.urgent)
        assertTrue(PulseModes.MODE_WEEKLY_REVIEW in PulseModes.ALL_MODES)
    }

    @Test
    fun decodesDispatchSourceAndMcpChecksWithBackwardCompatDefaults() {
        val legacy = HermesJson.decodeFromString(
            PulseStateSnapshot.serializer(),
            """{"ok": true, "config": {"sources": {"directus": true, "calendar": true, "inbox": true}}}""",
        )
        assertTrue(legacy.config.sources.dispatch)
        assertEquals(emptyList(), legacy.config.mcpChecks)
        assertEquals(emptyList(), legacy.availableMcps)

        val modern = HermesJson.decodeFromString(
            PulseStateSnapshot.serializer(),
            """
            {
              "ok": true,
              "config": {
                "sources": {"directus": true, "calendar": true, "inbox": true, "dispatch": false},
                "mcp_checks": [
                  {"server": "tracker-mcp", "enabled": true, "modes": ["morning", "eod"], "instruction": "Check blocked items"}
                ]
              },
              "available_mcps": [
                {"server": "tracker-mcp", "transport": "stdio"},
                {"server": "docs-mcp", "transport": "http"}
              ]
            }
            """.trimIndent(),
        )
        assertFalse(modern.config.sources.dispatch)
        assertEquals(1, modern.config.mcpChecks.size)
        assertEquals("tracker-mcp", modern.config.mcpChecks[0].server)
        assertTrue(modern.config.mcpChecks[0].enabled)
        assertEquals(listOf("morning", "eod"), modern.config.mcpChecks[0].modes)
        assertEquals("Check blocked items", modern.config.mcpChecks[0].instruction)
        assertEquals(2, modern.availableMcps.size)
        assertEquals("http", modern.availableMcps[1].transport)

        val run = HermesJson.decodeFromString(
            PulseRunResult.serializer(),
            """{"ok": true, "mode": "morning", "tier": 1, "mcps": ["tracker-mcp"]}""",
        )
        assertEquals(listOf("tracker-mcp"), run.mcps)
    }
}
