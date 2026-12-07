package dev.hermeskotlin.core.cron

import dev.hermeskotlin.core.gateway.GatewayUrl
import dev.hermeskotlin.core.network.ApiResult
import dev.hermeskotlin.core.network.HermesJson
import dev.hermeskotlin.core.network.createHttpClient
import dev.hermeskotlin.core.sessions.SessionSummary
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CronApiTest {

    private val url = GatewayUrl.parse("https://hermes.example.ts.net")
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    @Test
    fun jobsParseScheduleStateAndTimes() = runTest {
        var query: String? = null
        val api = CronApi(createHttpClient(MockEngine { request ->
            query = request.url.encodedQuery
            respond(
                """[{"id":"a1","name":"","prompt":"Check the darts tickets\nand report","schedule":{"kind":"interval","minutes":30},
                   "schedule_display":"every 30m","state":"scheduled","enabled":true,"next_run_at":"2026-10-03T04:30:00+02:00",
                   "last_run_at":null,"repeat":{"times":null,"completed":3},"origin":null}]""",
                HttpStatusCode.OK, json,
            )
        }))

        val job = assertIs<ApiResult.Success<List<CronJob>>>(api.jobs(url)).value.single()

        assertEquals("profile=all", query)
        assertEquals("Check the darts tickets", job.displayName)
        assertEquals("every 30m", job.scheduleDisplay)
        assertFalse(job.paused)
        assertEquals(1790994600.0, job.nextRunEpochSeconds)
    }

    @Test
    fun aJobStampedWithAMissedFireDoesNotBreakTheList() = runTest {
        // The dashboard's fire webhook stamps last_fire_error as an object (cron/jobs.py note_fire_forward_failure).
        val api = CronApi(createHttpClient(MockEngine {
            respond(
                """[{"id":"a1","name":"Darts","state":"scheduled","enabled":true,"last_status":"ok",
                   "last_fire_error":{"at":"2026-10-03T04:30:00+02:00","detail":"gateway runner unreachable: connection refused"}},
                   {"id":"b2","name":"Weather","last_fire_error":"model timeout"},
                   {"id":"c3","name":"Fine","last_fire_error":null}]""",
                HttpStatusCode.OK, json,
            )
        }))

        val jobs = assertIs<ApiResult.Success<List<CronJob>>>(api.jobs(url)).value

        assertEquals(listOf("gateway runner unreachable: connection refused", "model timeout", null), jobs.map { it.lastFireError })
        assertEquals("Missed its last scheduled run: gateway runner unreachable: connection refused", jobs[0].problem)
        assertEquals("Missed its last scheduled run: model timeout", jobs[1].problem)
        assertEquals(null, jobs[2].problem)
        // Paused by the user since, it isn't a problem to flag.
        assertEquals(null, jobs[0].copy(state = "paused").problem)
    }

    @Test
    fun runsAcceptRawSqliteFlags() = runTest {
        val api = CronApi(createHttpClient(MockEngine { request ->
            assertEquals("/api/cron/jobs/a1/runs", request.url.encodedPath)
            respond(
                """{"runs":[{"id":"cron_a1_20261003_040000","source":"cron","title":"Darts","started_at":1.0,
                   "message_count":4,"archived":false,"pinned":0,"hidden":0,"is_active":true}],"limit":50}""",
                HttpStatusCode.OK, json,
            )
        }))

        val run = assertIs<ApiResult.Success<List<SessionSummary>>>(api.runs(url, "a1")).value.single()

        assertFalse(run.pinned)
        assertTrue(run.isActive)
        assertEquals(4, run.messageCount)
    }

    @Test
    fun pauseReturnsTheUpdatedJob() = runTest {
        var method: HttpMethod? = null
        val api = CronApi(createHttpClient(MockEngine { request ->
            method = request.method
            assertEquals("/api/cron/jobs/a1/pause", request.url.encodedPath)
            respond("""{"id":"a1","name":"Darts","state":"paused","enabled":false}""", HttpStatusCode.OK, json)
        }))

        val job = assertIs<ApiResult.Success<CronJob>>(api.pause(url, "a1")).value

        assertEquals(HttpMethod.Post, method)
        assertTrue(job.paused)
    }

    @Test
    fun createPostsTheDraftAndReturnsTheJob() = runTest {
        var body: String? = null
        val api = CronApi(createHttpClient(MockEngine { request ->
            assertEquals(HttpMethod.Post, request.method)
            assertEquals("/api/cron/jobs", request.url.encodedPath)
            body = request.body.toByteArray().decodeToString()
            respond(
                """{"id":"b2","name":"Briefing","prompt":"Brief me","schedule":{"kind":"cron","expr":"0 9 * * *","display":"0 9 * * *"},
                   "schedule_display":"0 9 * * *","state":"scheduled","enabled":true,"deliver":"telegram"}""",
                HttpStatusCode.OK, json,
            )
        }))

        val job = assertIs<ApiResult.Success<CronJob>>(
            api.create(url, CronJobDraft(name = "Briefing", prompt = "Brief me", schedule = "0 9 * * *", deliver = "telegram")),
        ).value

        assertEquals("""{"name":"Briefing","prompt":"Brief me","schedule":"0 9 * * *","deliver":"telegram"}""", body)
        assertEquals("b2", job.id)
        assertEquals("0 9 * * *", job.editableSchedule)
        assertEquals("telegram", job.deliver)
    }

    @Test
    fun updateSendsOnlyTheChangesAndSurfacesABadSchedule() = runTest {
        var body: String? = null
        val api = CronApi(createHttpClient(MockEngine { request ->
            assertEquals(HttpMethod.Put, request.method)
            assertEquals("/api/cron/jobs/a1", request.url.encodedPath)
            body = request.body.toByteArray().decodeToString()
            respond("""{"detail":"Invalid schedule 'sometimes'"}""", HttpStatusCode.BadRequest, json)
        }))

        val result = api.update(url, "a1", mapOf("schedule" to "sometimes"))

        assertEquals("""{"updates":{"schedule":"sometimes"}}""", body)
        assertEquals("Invalid schedule 'sometimes'", assertIs<ApiResult.Failed>(result).message)
    }

    @Test
    fun deleteAndDeliveryTargets() = runTest {
        val api = CronApi(createHttpClient(MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/cron/jobs/a1" -> {
                    assertEquals(HttpMethod.Delete, request.method)
                    respond("""{"ok":true}""", HttpStatusCode.OK, json)
                }
                else -> respond(
                    """{"targets":[{"id":"local","name":"Local (save only)","home_target_set":true,"home_env_var":null},
                       {"id":"telegram","name":"Telegram","home_target_set":false,"home_env_var":"TELEGRAM_HOME_CHANNEL"}]}""",
                    HttpStatusCode.OK, json,
                )
            }
        }))

        assertIs<ApiResult.Success<Unit>>(api.delete(url, "a1"))
        val targets = assertIs<ApiResult.Success<List<DeliveryTarget>>>(api.deliveryTargets(url)).value
        assertEquals(listOf("local", "telegram"), targets.map { it.id })
        assertFalse(targets[1].homeTargetSet)
    }

    @Test
    fun editableScheduleFromEachShape() {
        fun job(schedule: String, display: String) =
            HermesJson.decodeFromString<CronJob>("""{"id":"x","schedule":$schedule,"schedule_display":"$display"}""")

        assertEquals("every 90m", job("""{"kind":"interval","minutes":90}""", "every 90m").editableSchedule)
        assertEquals("2026-10-04T09:00:00+03:00", job("""{"kind":"once","run_at":"2026-10-04T09:00:00+03:00"}""", "once at 2026-10-04 09:00").editableSchedule)
        // A legacy job that stored the schedule as a plain string still loads.
        assertEquals("0 7 * * *", job("\"0 7 * * *\"", "0 7 * * *").editableSchedule)
    }

    @Test
    fun runsKeepProfileAndRecognizeSyntheticCronOutputRows() = runTest {
        val api = CronApi(createHttpClient(MockEngine {
            respond(
                """{"runs":[
                    {"id":"local-agent-1","source":"cron","profile":"ops","title":"Report","started_at":20.0,"message_count":12,"is_active":true,"scheduler_owned":false},
                    {"id":"cron_output:job123:2026-11-17_02-00-31","source":"cron_output","title":"COMPLETED · # Cron Job: Backup **Status:** silent","preview":"# Cron Job: Backup **Status:** silent","started_at":10.0,"message_count":0},
                    {"id":"cron_output:job456:exec:0","source":"cron_output","title":"FAILED · gateway offline","preview":"gateway offline","started_at":5.0,"message_count":0},
                    {"id":"cron_output:job789:2026-11-17_03-00-00","source":"cron_output","title":"# Cron Job: Sync","preview":"# Cron Job: Sync **Status:** script failed (exit 1)","started_at":4.0,"message_count":0}
                ],"limit":50}""",
                HttpStatusCode.OK, json,
            )
        }))

        val runs = assertIs<ApiResult.Success<List<SessionSummary>>>(api.runs(url, "job123", profile = "default")).value

        assertEquals("ops", runs[0].profile)
        assertFalse(runs[0].isCronOutput)
        assertNull(runs[0].cronOutputRunName)
        assertTrue(runs[0].isUnifiedCronSession)
        // scheduler_owned=false overrides the 300s is_active heuristic.
        assertFalse(runs[0].isCronRunning)

        assertTrue(runs[1].isCronOutput)
        assertFalse(runs[1].isCronOutputFailure)
        assertEquals("2026-11-17_02-00-31", runs[1].cronOutputRunName)

        assertTrue(runs[2].isCronOutput)
        assertTrue(runs[2].isCronOutputFailure)
        assertNull(runs[2].cronOutputRunName)

        // Raw markdown failure text is detected even without a FAILED prefix.
        assertTrue(runs[3].isCronOutputFailure)
    }

    @Test
    fun cancelAndTypedUpdateFieldsAndScriptMetadata() = runTest {
        var cancelQuery: String? = null
        var updateBody: String? = null
        val api = CronApi(createHttpClient(MockEngine { request ->
            when {
                request.url.encodedPath == "/api/cron/jobs/j1/cancel" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    cancelQuery = request.url.encodedQuery
                    respond("""{"cancelled":true}""", HttpStatusCode.OK, json)
                }
                request.url.encodedPath == "/api/cron/jobs/j1" && request.method == HttpMethod.Put -> {
                    updateBody = request.body.toByteArray().decodeToString()
                    respond(
                        """{"id":"j1","name":"Inbox Check","prompt":"","script":"scripts/check.sh","no_agent":true,
                           "state":"completed","enabled":false,"skills":["ops"],"repeat":{"times":3,"completed":3},
                           "live_execution":{"execution_id":"e1"}}""",
                        HttpStatusCode.OK, json,
                    )
                }
                else -> error("Unexpected ${request.url}")
            }
        }))

        assertEquals(true, assertIs<ApiResult.Success<Boolean>>(api.cancel(url, "j1", profile = "work")).value)
        assertEquals("profile=work", cancelQuery)

        val updated = assertIs<ApiResult.Success<CronJob>>(
            api.updateFields(
                url,
                "j1",
                mapOf(
                    "no_agent" to JsonPrimitive(true),
                    "skills" to JsonArray(listOf(JsonPrimitive("ops"))),
                    "model" to JsonNull,
                ),
            ),
        ).value
        assertTrue(updateBody!!.contains(""""no_agent":true"""), updateBody)
        assertTrue(updateBody!!.contains(""""skills":["ops"]"""), updateBody)
        assertTrue(updateBody!!.contains(""""model":null"""), updateBody)
        assertTrue(updated.isScriptOnly)
        assertTrue(updated.completed)
        assertTrue(updated.isRunningNow)
        // Generic "Inbox" in the job name must NOT classify it as an Action Inbox collector.
        assertFalse(updated.isInboxChannel)
        assertEquals(3, updated.repeat?.times)
        assertEquals(3, updated.repeat?.completed)
    }
}
