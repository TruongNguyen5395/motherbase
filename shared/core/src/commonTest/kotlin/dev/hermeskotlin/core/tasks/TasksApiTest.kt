package dev.hermeskotlin.core.tasks

import dev.hermeskotlin.core.gateway.GatewayUrl
import dev.hermeskotlin.core.network.ApiResult
import dev.hermeskotlin.core.network.createHttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class TasksApiTest {

    private val gatewayUrl = GatewayUrl.parse("https://hermes.example.ts.net")
    private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")

    @Test
    fun getConfigParsesStatusWithoutRemovedFieldsAndUsesTasksPluginPath() = runTest {
        val requests = mutableListOf<String>()
        val api = TasksApi(
            createHttpClient(
                MockEngine { req ->
                    requests += "${req.method.value} ${req.url.encodedPath}"
                    respond(
                        """{"configured":true,"source":"sqlite","coordinator":{"profile":"default"}}""",
                        HttpStatusCode.OK,
                        jsonHeaders,
                    )
                },
            ),
        )

        val cfg = assertIs<ApiResult.Success<TasksConfigStatus>>(api.getConfig(gatewayUrl)).value
        assertTrue(cfg.configured)
        assertEquals("sqlite", cfg.source)
        assertEquals("default", cfg.coordinator.profile)
        assertEquals(listOf("GET /api/plugins/motherbase-tasks/config"), requests)
    }

    @Test
    fun getConfigIgnoresLegacyConnectionFieldsFromOlderGateways() = runTest {
        val api = TasksApi(
            createHttpClient(
                MockEngine {
                    respond(
                        """{"configured":false,"url":"x","token_set":true,"token_preview":"..","source":"none"}""",
                        HttpStatusCode.OK,
                        jsonHeaders,
                    )
                },
            ),
        )
        val cfg = assertIs<ApiResult.Success<TasksConfigStatus>>(api.getConfig(gatewayUrl)).value
        assertFalse(cfg.configured)
        assertEquals("none", cfg.source)
    }

    @Test
    fun fetchesBoardWithProjectsAndStagedPlanContext() = runTest {
        val api = TasksApi(
            createHttpClient(
                MockEngine { req ->
                    assertEquals("/api/plugins/motherbase-tasks/board", req.url.encodedPath)
                    respond(
                        """{
                            "configured": true,
                            "projects": [
                                {"id": "p1", "name": "Project Alpha", "hermes_project_id": "alpha", "workspace_cwd": "/work/alpha", "default_bots": ["coder"]}
                            ],
                            "tasks": [
                                {
                                    "id": "t1",
                                    "title": "Design widget protocol",
                                    "status": "todo",
                                    "priority": "high",
                                    "work_logs": [{"logged_at": "2026-11-18T10:00:00Z", "content": "Drafted schema", "status": "todo"}],
                                    "context": {
                                        "id": "c1",
                                        "task_id": "t1",
                                        "project_id": "p1",
                                        "assigned_bots": ["coder", "architect"],
                                        "channels": [
                                            {"type": "room", "id": "task-t1", "label": "Room (@coder, @architect)"},
                                            {"type": "session", "id": "sess-1", "label": "Session (@coder)", "profile": "coder"}
                                        ],
                                        "agent_state": "needs_you",
                                        "staged_plan": {
                                            "summary": "Implement API layer",
                                            "params": [
                                                {"key": "bot", "label": "Runner", "options": ["@coder", "@architect"], "default": "@coder"}
                                            ],
                                            "actions": [{"label": "Approve", "instruction": "Start implementation"}]
                                        }
                                    }
                                }
                            ]
                        }""",
                        HttpStatusCode.OK,
                        jsonHeaders,
                    )
                },
            ),
        )

        val board = assertIs<ApiResult.Success<TasksBoardResponse>>(api.fetchBoard(gatewayUrl)).value
        assertTrue(board.configured)
        assertEquals("Project Alpha", board.projects.single().name)
        val task = board.tasks.single()
        assertEquals("needs_you", task.agentState)
        assertEquals("p1", task.projectId)
        assertEquals(2, task.channels.size)
        assertTrue(task.channels[0].isRoom)
        assertTrue(task.channels[1].isSession)
        assertEquals("@coder", task.stagedPlan?.params?.single()?.default)
    }

    @Test
    fun approvesTaskWithTweakDeltas() = runTest {
        var sentBody = ""
        val api = TasksApi(
            createHttpClient(
                MockEngine { req ->
                    assertEquals(HttpMethod.Post, req.method)
                    assertEquals("/api/plugins/motherbase-tasks/tasks/t1/approve", req.url.encodedPath)
                    sentBody = req.body.toByteArray().decodeToString()
                    respond(
                        """{"task":{"id":"t1","title":"Design widget protocol","status":"in_progress","context":{"id":"c1","task_id":"t1","project_id":"p1","agent_state":"running","assigned_bots":["architect"],"channels":[{"type":"session","id":"sess-2","label":"Session (@architect)","profile":"architect"}]}}}""",
                        HttpStatusCode.OK,
                        jsonHeaders,
                    )
                },
            ),
        )

        val updated = assertIs<ApiResult.Success<Task>>(
            api.approveTask(
                gatewayUrl,
                "t1",
                ApproveTaskRequest(
                    summary = "Implement API layer",
                    newStatus = Task.STATUS_IN_PROGRESS,
                    tweaks = listOf(
                        TweakDeltaInput(
                            paramKey = "bot",
                            paramLabel = "Runner",
                            agentProposed = "@coder",
                            userSelected = "@architect",
                        ),
                    ),
                    assignedBots = listOf("architect"),
                    channel = TaskChannel(TaskChannel.TYPE_SESSION, "sess-2", "Session (@architect)", "architect"),
                    workLogContent = "Assigned to @architect",
                ),
            ),
        ).value

        assertTrue("user_selected" in sentBody)
        assertEquals("in_progress", updated.status)
        assertEquals(TaskContext.STATE_RUNNING, updated.agentState)
    }

    @Test
    fun savesCoordinatorConfigAndEvaluatesCheckinWindowWithCooldownAndGrace() = runTest {
        var sentBody = ""
        val api = TasksApi(
            createHttpClient(
                MockEngine { req ->
                    assertEquals(HttpMethod.Put, req.method)
                    assertEquals("/api/plugins/motherbase-tasks/coordinator", req.url.encodedPath)
                    sentBody = req.body.toByteArray().decodeToString()
                    respond(
                        """{
                            "configured": true,
                            "source": "saved",
                            "coordinator": {
                                "profile": "default",
                                "session_id": "coord-1",
                                "default_prompt": "Check energy, blockers, and due dates.",
                                "checkin_enabled": true,
                                "checkin_times": ["09:00", "16:00"],
                                "checkin_schedules": [
                                    {"id": "09:00", "time": "09:00", "window_minutes": 30, "instruction": "Morning priorities", "enabled": true},
                                    {"id": "16:00", "time": "16:00", "window_minutes": 45, "instruction": "Review blockers", "enabled": true}
                                ],
                                "window_minutes": 30,
                                "grace_minutes": 30,
                                "cooldown_minutes": 45,
                                "auto_open_on_launch": true,
                                "last_checkin_slot": "2026-11-20@09:00",
                                "last_interaction_at": 1000.0
                            }
                        }""",
                        HttpStatusCode.OK,
                        jsonHeaders,
                    )
                },
            ),
        )

        val res = assertIs<ApiResult.Success<TasksConfigStatus>>(
            api.saveCoordinatorConfig(
                gatewayUrl,
                DispatchCoordinatorUpdate(
                    profile = "default",
                    sessionId = "coord-1",
                    defaultPrompt = "Check energy, blockers, and due dates.",
                    checkinTimes = listOf("09:00", "16:00"),
                    lastCheckinSlot = "2026-11-20@09:00",
                ),
            ),
        ).value
        assertTrue("coord-1" in sentBody)
        val coord = res.coordinator
        assertEquals("coord-1", coord.sessionId)
        assertEquals(2, coord.checkinSchedules.size)

        // Morning slot (09:00) was already checked in today -> returns null at 09:15 (minute 555).
        assertEquals(null, coord.resolveDueCheckinSlot("2026-11-20", 9 * 60 + 15, nowEpochSeconds = 10_000L))

        // Afternoon slot (16:00, symmetric ±45m window -> 15:15..16:45) triggers at 15:40 (minute 940) with instruction.
        val due = coord.resolveDueCheckin("2026-11-20", 15 * 60 + 40, nowEpochSeconds = 10_000L)
        assertEquals("2026-11-20@16:00", due?.slotKey)
        assertEquals("Review blockers", due?.schedule?.instruction)

        // Outside the ±45m window (17:20 -> minute 1040) does NOT auto-trigger.
        assertEquals(
            null,
            coord.resolveDueCheckinSlot("2026-11-20", 17 * 60 + 20, nowEpochSeconds = 10_000L),
        )

        // Cooldown gate: if user already chatted 10 minutes ago (now = 1600, lastInteractionAt = 1000), skip auto prompt.
        assertEquals(
            null,
            coord.resolveDueCheckinSlot("2026-11-20", 16 * 60, nowEpochSeconds = 1_600L),
        )

        // Manual check-in at 15:10 (50m before 16:00) claims the upcoming 16:00 slot.
        assertEquals("2026-11-20@16:00", coord.activeOrUpcomingCheckinSlotId("2026-11-20", 15 * 60 + 10))
    }

    @Test
    fun fetchesCompletedTasksWithFiltersPaginationAndSingleTaskById() = runTest {
        val requests = mutableListOf<String>()
        val api = TasksApi(
            createHttpClient(
                MockEngine { req ->
                    requests += "${req.method.value} ${req.url.encodedPath}?${req.url.encodedQuery}"
                    when (req.url.encodedPath) {
                        "/api/plugins/motherbase-tasks/tasks/completed" -> {
                            assertEquals("mill", req.url.parameters["q"])
                            assertEquals("proj-arch", req.url.parameters["project_id"])
                            assertEquals("ops", req.url.parameters["bot"])
                            assertEquals("20", req.url.parameters["limit"])
                            assertEquals("40", req.url.parameters["offset"])
                            respond(
                                """{
                                    "configured": true,
                                    "projects": [
                                        {"id": "proj-arch", "name": "Legacy Mill", "archived": true}
                                    ],
                                    "tasks": [
                                        {
                                            "id": "t-42",
                                            "title": "Audit operations",
                                            "status": "done",
                                            "completed_at": "2026-11-28T06:05:50",
                                            "work_logs": [
                                                {"logged_at": "2026-11-28T06:05:50+00:00", "content": "Report ready", "status": "done"}
                                            ],
                                            "context": {
                                                "task_id": "t-42",
                                                "project_id": "proj-arch",
                                                "assigned_bots": ["ops"],
                                                "channels": [{"type": "session", "id": "sess-42", "label": "Session (@ops)", "profile": "ops", "managed": true}],
                                                "agent_state": "idle"
                                            }
                                        }
                                    ],
                                    "total": 41,
                                    "limit": 20,
                                    "offset": 40,
                                    "has_more": false
                                }""",
                                HttpStatusCode.OK,
                                jsonHeaders,
                            )
                        }
                        "/api/plugins/motherbase-tasks/tasks/t-42" -> respond(
                            """{
                                "task": {
                                    "id": "t-42",
                                    "title": "Audit operations",
                                    "status": "done",
                                    "completed_at": "2026-11-28T06:05:50"
                                }
                            }""",
                            HttpStatusCode.OK,
                            jsonHeaders,
                        )
                        else -> respond("{}", HttpStatusCode.NotFound, jsonHeaders)
                    }
                },
            ),
        )

        val completed = assertIs<ApiResult.Success<CompletedTasksResponse>>(
            api.fetchCompletedTasks(
                gatewayUrl,
                query = "mill",
                projectId = "proj-arch",
                bot = "ops",
                limit = 20,
                offset = 40,
            ),
        ).value
        assertTrue(completed.configured)
        assertEquals(41, completed.total)
        assertEquals(20, completed.limit)
        assertEquals(40, completed.offset)
        assertFalse(completed.hasMore)
        assertTrue(completed.projects.single().archived)
        assertEquals("t-42", completed.tasks.single().id)
        assertEquals("Report ready", completed.tasks.single().workLogs.single().content)

        val single = assertIs<ApiResult.Success<Task>>(api.getTask(gatewayUrl, "t-42")).value
        assertEquals("t-42", single.id)
        assertEquals("done", single.status)
        assertEquals("2026-11-28T06:05:50", single.completedAt)
    }

    @Test
    fun fetchesBoardWithProjectStatsMetadataAndArchivedProjectCount() = runTest {
        val api = TasksApi(
            createHttpClient(
                MockEngine { req ->
                    assertEquals(HttpMethod.Get, req.method)
                    assertEquals("/api/plugins/motherbase-tasks/board", req.url.encodedPath)
                    respond(
                        """{
                            "configured": true,
                            "archived_project_count": 3,
                            "projects": [
                                {
                                    "id": "p1",
                                    "name": "Q4 Launch",
                                    "color": "#3B82F6",
                                    "description": "Ship desktop & mobile dispatch views",
                                    "due_date": "2026-12-31",
                                    "archived": false,
                                    "archived_at": null,
                                    "task_stats": {
                                        "total": 10,
                                        "done": 4,
                                        "open": 6,
                                        "in_progress": 2,
                                        "todo": 3,
                                        "blocked": 1
                                    }
                                },
                                {
                                    "id": "p2",
                                    "name": "Old Archive",
                                    "archived": true,
                                    "archived_at": "2026-11-01T08:30:00Z"
                                }
                            ],
                            "tasks": []
                        }""",
                        HttpStatusCode.OK,
                        jsonHeaders,
                    )
                },
            ),
        )

        val board = assertIs<ApiResult.Success<TasksBoardResponse>>(api.fetchBoard(gatewayUrl)).value
        assertEquals(3, board.archivedProjectCount)
        assertEquals(2, board.projects.size)

        val p1 = board.projects[0]
        assertEquals("Ship desktop & mobile dispatch views", p1.description)
        assertEquals("2026-12-31", p1.dueDate)
        assertEquals(null, p1.archivedAt)
        assertEquals(
            ProjectTaskStats(total = 10, done = 4, open = 6, inProgress = 2, todo = 3, blocked = 1),
            p1.taskStats,
        )

        val p2 = board.projects[1]
        assertTrue(p2.archived)
        assertEquals("2026-11-01T08:30:00Z", p2.archivedAt)
        assertEquals(null, p2.taskStats)
    }

    @Test
    fun createsUpdatesAndHardDeletesProjects() = runTest {
        var createBody = ""
        var updateBody = ""
        var deleteHardParam: String? = null
        val api = TasksApi(
            createHttpClient(
                MockEngine { req ->
                    when {
                        req.method == HttpMethod.Post && req.url.encodedPath == "/api/plugins/motherbase-tasks/projects" -> {
                            createBody = req.body.toByteArray().decodeToString()
                            respond(
                                """{
                                    "project": {
                                        "id": "p-new",
                                        "name": "Roadmap Q1",
                                        "color": "#10B981",
                                        "description": "Initial scope",
                                        "due_date": "2027-03-31"
                                    }
                                }""",
                                HttpStatusCode.OK,
                                jsonHeaders,
                            )
                        }
                        req.method == HttpMethod.Patch && req.url.encodedPath == "/api/plugins/motherbase-tasks/projects/p-new" -> {
                            updateBody = req.body.toByteArray().decodeToString()
                            respond(
                                """{
                                    "project": {
                                        "id": "p-new",
                                        "name": "Roadmap Q1",
                                        "color": "#10B981",
                                        "description": "Updated scope",
                                        "due_date": "2027-04-15"
                                    }
                                }""",
                                HttpStatusCode.OK,
                                jsonHeaders,
                            )
                        }
                        req.method == HttpMethod.Delete && req.url.encodedPath == "/api/plugins/motherbase-tasks/projects/p-new" -> {
                            deleteHardParam = req.url.parameters["hard"]
                            respond(
                                """{"deleted": true, "id": "p-new", "unlinked_tasks": 5}""",
                                HttpStatusCode.OK,
                                jsonHeaders,
                            )
                        }
                        else -> respond("{}", HttpStatusCode.NotFound, jsonHeaders)
                    }
                },
            ),
        )

        val created = assertIs<ApiResult.Success<TaskProject>>(
            api.createProject(
                gatewayUrl,
                CreateProjectRequest(
                    name = "Roadmap Q1",
                    color = "#10B981",
                    description = "Initial scope",
                    dueDate = "2027-03-31",
                ),
            ),
        ).value
        assertTrue("\"description\":\"Initial scope\"" in createBody)
        assertTrue("\"due_date\":\"2027-03-31\"" in createBody)
        assertEquals("Initial scope", created.description)
        assertEquals("2027-03-31", created.dueDate)

        val updated = assertIs<ApiResult.Success<TaskProject>>(
            api.updateProject(
                gatewayUrl,
                "p-new",
                UpdateProjectRequest(
                    description = "Updated scope",
                    dueDate = "2027-04-15",
                ),
            ),
        ).value
        assertTrue("\"description\":\"Updated scope\"" in updateBody)
        assertTrue("\"due_date\":\"2027-04-15\"" in updateBody)
        assertEquals("Updated scope", updated.description)
        assertEquals("2027-04-15", updated.dueDate)

        val deleted = assertIs<ApiResult.Success<DeleteProjectResponse>>(
            api.deleteProject(gatewayUrl, "p-new"),
        ).value
        assertEquals("true", deleteHardParam)
        assertTrue(deleted.deleted)
        assertEquals("p-new", deleted.id)
        assertEquals(5, deleted.unlinkedTasks)
    }
}
