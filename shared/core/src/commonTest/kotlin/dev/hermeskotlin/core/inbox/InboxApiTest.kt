package dev.hermeskotlin.core.inbox

import dev.hermeskotlin.core.push.PushApi
import dev.hermeskotlin.core.push.PushGateway
import dev.hermeskotlin.core.push.PushKeys
import dev.hermeskotlin.core.push.PushRegistration
import dev.hermeskotlin.core.rpc.FakeGateway
import dev.hermeskotlin.core.rpc.RpcException
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InboxApiTest {

    private object Keys : PushKeys {
        override val deviceId = "device-1"
        override fun registration(name: String): PushRegistration = error("not registering in tests")
        override fun pinned(gatewayUrl: String): PushGateway? = null
        override fun accepts(keys: PushGateway) = false
        override fun pin(gatewayUrl: String, keys: PushGateway) = Unit
        override fun retire(gatewayUrl: String) = Unit
        override fun retired(gatewayUrl: String) = emptySet<String>()
        override fun forgetRetired(gatewayUrl: String, deviceId: String) = Unit
        override fun pinnedGatewayUrl(): String? = null
    }

    /** The `/herald-push cron …` calls sent, as the command's argument. */
    private val sent = mutableListOf<String>()

    /** A gateway whose plugin prints what [plugin] says for each `cron` argument. */
    private suspend fun TestScope.api(plugin: (String) -> String): InboxApi {
        val fake = FakeGateway(backgroundScope)
        fake.answer = { call ->
            if (call.method == "command.dispatch") {
                val arg = call.param("arg").orEmpty().removePrefix("cron ")
                sent += arg
                val output = JsonPrimitive(plugin(arg)).toString()
                """{"type":"plugin","output":$output}"""
            } else {
                "{}"
            }
        }
        return InboxApi(PushApi(fake.start()), Keys)
    }

    private fun body(arg: String): JsonObject = Json.parseToJsonElement(arg.substringAfter(' ')).jsonObject

    @Test
    fun allOnAgainstAPluginWithoutADefaultIsTooOldNotNothingFollowed() = runTest {
        // Plugin 0.4.0: `default` is ignored, and the reply has none.
        val api = api { """{"ok":true,"jobs":{},"failures":false}""" }
        val e = assertFailsWith<InboxPluginTooOld> { api.setFollowing(Following().all(Follow.Quiet)) }
        assertEquals(InboxApi.ALL_JOBS_PLUGIN_VERSION, e.needs)
        assertEquals(Follow.Quiet.wire, body(sent.single())["default"]?.jsonPrimitive?.content)
    }

    @Test
    fun aJobSwitchedOffAgainstPlugin040IsTooOld() = runTest {
        val api = api { """{"ok":false,"error":"mode must be notify or quiet"}""" }
        val e = assertFailsWith<InboxPluginTooOld> { api.setFollowing(Following(default = Follow.Quiet).with("noisy", Follow.Off)) }
        assertEquals(InboxApi.ALL_JOBS_PLUGIN_VERSION, e.needs)
    }

    @Test
    fun aSaveTheGatewayEchoesComesBackAsItSays() = runTest {
        val api = api { """{"ok":true,"jobs":{"noisy":"off"},"failures":true,"default":"quiet"}""" }
        val saved = api.setFollowing(Following(default = Follow.Quiet, failures = true).with("noisy", Follow.Off))
        assertEquals(Follow.Off, saved.of("noisy"))
        assertEquals(Follow.Quiet, saved.of("other"))
        assertTrue(saved.failures)
    }

    @Test
    fun theUsageLineIsAPluginTooOldForTheInbox() = runTest {
        // 0.4.0 has `follow` and `following` only, and its usage line names them (and so contains "cron ").
        val usage = "usage: /herald-push info | register <json> | cron follow <json> | cron following <json>"
        val api = api { """{"ok":false,"error":"$usage"}""" }
        val list = assertFailsWith<InboxPluginTooOld> { api.runs() }
        assertEquals(InboxApi.MIN_PLUGIN_VERSION, list.needs)
        assertEquals(InboxApi.TOO_OLD, list.message)
        assertFailsWith<InboxPluginTooOld> { api.read(InboxRun(job = "j", run = "2026-10-12_08-00-00")) }
    }

    @Test
    fun anAnswerThatDoesntReadIsAnErrorNotAnOldPlugin() = runTest {
        val api = api { "Traceback (most recent call last)" }
        // An RpcException, which InboxPluginTooOld isn't: the Inbox shows it as an error, not the update notice.
        assertFailsWith<RpcException> { api.runs() }
    }

    @Test
    fun aRunTheGatewayNoLongerHasIsNullAndAFailedReadIsAnError() = runTest {
        var reply = """{"ok":false,"error":"no such run"}"""
        val api = api { reply }
        assertNull(api.read(InboxRun(job = "j", run = "2026-10-12_08-00-00")))
        reply = """{"ok":false,"error":"bad bot, job or run"}"""
        assertFailsWith<RpcException> { api.read(InboxRun(job = "j", run = "2026-10-12_08-00-00")) }
    }

    @Test
    fun aPageBackAsksBeforeTheGivenTimeAndAsManyAsThePluginLists() = runTest {
        val api = api { """{"ok":true,"runs":[]}""" }
        api.runs(before = 1_760_000_000)
        val asked = body(sent.single())
        assertEquals(1_760_000_000, asked["before"]?.jsonPrimitive?.long)
        assertEquals(InboxApi.PAGE.toLong(), asked["limit"]?.jsonPrimitive?.long)
        api.runs()
        assertNull(body(sent.last())["before"])
    }

    @Test
    fun listedAndReadRunsCarryTheirChatWhenThePluginSaysIt() = runTest {
        val api = api { arg ->
            if (arg.startsWith("inbox")) {
                """{"ok":true,"runs":[{"job":"a","run":"2026-10-12_08-00-00","session":"20261012_080000_abc"},""" +
                    """{"job":"b","run":"2026-10-12_08-00-00"},{"job":"c","run":"2026-10-12_08-00-00","session":"no such/id"}]}"""
            } else {
                """{"ok":true,"run":{"job":"a","run":"2026-10-12_08-00-00","text":"All of it","session":"20261012_080000_abc"}}"""
            }
        }
        assertEquals(listOf("20261012_080000_abc", null, null), api.runs().map { it.session })
        assertEquals("20261012_080000_abc", api.read(InboxRun(job = "a", run = "2026-10-12_08-00-00"))!!.session)
    }

    @Test
    fun aRunWhosePluginSaysItHasNoChatIsToldApartFromOneThatSaysNothing() = runTest {
        val api = api { arg ->
            if (arg.startsWith("inbox")) {
                // 0.7.2 names every run's chat, null for none; an older plugin leaves the key out.
                """{"ok":true,"runs":[{"job":"a","run":"2026-10-12_08-00-00","session":null},{"job":"b","run":"2026-10-12_08-00-00"},""" +
                    """{"job":"c","run":"2026-10-12_08-00-00","session":"20261012_080000_abc"}]}"""
            } else {
                """{"ok":true,"run":{"job":"a","run":"2026-10-12_08-00-00","text":"All of it","session":null,"truncated":true}}"""
            }
        }
        assertEquals(listOf(true, false, true), api.runs().map { it.sessionSaid })
        val read = api.read(InboxRun(job = "a", run = "2026-10-12_08-00-00"))!!
        assertTrue(read.sessionSaid)
        assertNull(read.session)
        assertTrue(read.truncated)
    }

    @Test
    fun aReadThePluginDidntCutSaysSo() = runTest {
        val api = api { """{"ok":true,"run":{"job":"a","run":"2026-10-12_08-00-00","text":"All of it"}}""" }
        val read = api.read(InboxRun(job = "a", run = "2026-10-12_08-00-00"))!!
        assertFalse(read.truncated)
        assertFalse(read.sessionSaid)
    }

    @Test
    fun aRunThatDoesntReadIsAnErrorNotAnEmptyList() = runTest {
        val api = api { """{"ok":true,"runs":[{"run":"2026-10-12_08-00-00"}]}""" }
        assertFailsWith<RpcException> { api.runs() }
    }

    @Test
    fun motherbaseInboxPluginIsPreferredAndFallsBackToHeraldPush() = runTest {
        val dispatched = mutableListOf<Pair<String, String>>()
        var pluginInstalled = true
        val fake = FakeGateway(backgroundScope)
        fake.answer = { call ->
            if (call.method == "command.dispatch") {
                val name = call.param("name").orEmpty()
                val arg = call.param("arg").orEmpty()
                dispatched += name to arg
                when {
                    name == PushApi.MOTHERBASE_INBOX_COMMAND && !pluginInstalled -> "error:4018"
                    arg.startsWith("toggle_channel ") -> {
                        val out = JsonPrimitive("""{"ok":true,"channels":[{"key":"slack","label":"Slack","collector_kind":"webhook","schedule_label":"Realtime · Webhook","status":"paused","enabled":false,"can_toggle":true,"registry_managed":true}]}""").toString()
                        """{"type":"plugin","output":$out}"""
                    }
                    arg.startsWith("remove_channel ") -> {
                        val out = JsonPrimitive("""{"ok":true,"channels":[]}""").toString()
                        """{"type":"plugin","output":$out}"""
                    }
                    arg.endsWith("channels") -> {
                        val out = JsonPrimitive("""{"ok":true,"channels":[{"key":"slack","label":"Slack","collector_kind":"webhook","schedule_label":"Realtime · Webhook","status":"active","enabled":true,"can_toggle":true,"registry_managed":true}]}""").toString()
                        """{"type":"plugin","output":$out}"""
                    }
                    else -> """{"type":"plugin","output":"{\"ok\":true}"}"""
                }
            } else {
                "{}"
            }
        }
        val api = InboxApi(PushApi(fake.start()), Keys)

        // Primary path uses /motherbase-inbox directly.
        val listed = api.channelSessions()
        assertEquals("slack", listed.single().key)
        assertTrue(listed.single().registryManaged)
        assertEquals(PushApi.MOTHERBASE_INBOX_COMMAND, dispatched.last().first)

        val paused = api.toggleChannel("slack", enabled = false)
        assertFalse(paused.single().isEnabled)
        assertEquals("paused", paused.single().status)

        val removed = api.removeChannel("slack", deleteCollector = true)
        assertTrue(removed.isEmpty())

        // Legacy gateway without motherbase-inbox (4018) transparently falls back to /herald-push mb_inbox.
        pluginInstalled = false
        dispatched.clear()
        val fallback = api.channelSessions()
        assertEquals("slack", fallback.single().key)
        assertEquals(listOf(PushApi.MOTHERBASE_INBOX_COMMAND, PushApi.PLUGIN_COMMAND), dispatched.map { it.first })
        assertEquals("mb_inbox channels", dispatched.last().second)
    }

    @Test
    fun gatewayCronReportsAndAsyncTriggerWorkThroughMotherbaseInbox() = runTest {
        val dispatched = mutableListOf<String>()
        var triggerConflict = false
        val fake = FakeGateway(backgroundScope)
        fake.answer = { call ->
            if (call.method == "command.dispatch") {
                val arg = call.param("arg").orEmpty()
                dispatched += arg
                val out = when {
                    arg.startsWith("cron_following ") ->
                        """{"ok":true,"jobs":{"work/j1":"quiet","default/j2":"notify"},"failures":true,"default":"off","since":100}"""
                    arg.startsWith("cron_follow ") ->
                        """{"ok":true,"jobs":{"work/j1":"notify","default/j2":"notify"},"failures":true,"default":"off","since":100}"""
                    arg.startsWith("cron_runs ") ->
                        """{"ok":true,"runs":[{"bot":"work","job":"j1","run":"2026-12-07_09-00-00","label":"Daily","status":"ok","at":200,"text":"Summary","session":"local-abc"}],"read":[],"dismissed":["work/j1/2026-12-06_09-00-00"],"since":100,"unread":1,"has_more":false}"""
                    arg.startsWith("cron_read ") ->
                        if ("missing" in arg) """{"ok":false,"error":"no such run"}"""
                        else """{"ok":true,"run":{"bot":"work","job":"j1","run":"2026-12-07_09-00-00","label":"Daily","status":"ok","at":200,"text":"Full output","truncated":true}}"""
                    arg.startsWith("cron_state ") ->
                        """{"ok":true,"since":100,"unread":0}"""
                    arg.startsWith("cron_trigger ") ->
                        if (triggerConflict) """{"ok":false,"conflict":true,"error":"Job j1 is already running."}"""
                        else """{"ok":true,"started":true,"job_id":"j1","profile":"work","execution_id":"exec-42"}"""
                    else -> """{"ok":false,"error":"usage: /motherbase-inbox ..."}"""
                }
                """{"type":"plugin","output":${JsonPrimitive(out)}}"""
            } else {
                "{}"
            }
        }
        val api = InboxApi(PushApi(fake.start()), Keys)

        val following = api.gatewayCronFollowing()!!
        assertEquals(Follow.Quiet, following.of("work", "j1"))
        assertEquals(Follow.Notify, following.of("default", "j2"))
        assertTrue(following.failures)

        val patched = api.setGatewayJobFollow("work", "j1", Follow.Notify)!!
        assertEquals(Follow.Notify, patched.of("work", "j1"))

        val page = api.gatewayCronRuns(limit = 20)!!
        assertEquals(1, page.runs.size)
        assertEquals(1, page.unread)
        assertEquals(100L, page.since)
        assertTrue(page.runs.single().sessionReadOnly)
        assertEquals(setOf("work/j1/2026-12-06_09-00-00"), page.dismissed)

        val found = api.gatewayCronRead("work", "j1", "2026-12-07_09-00-00", allowSilent = true)
        assertTrue(found is GatewayCronReadResult.Found)
        assertTrue(found.run.truncated)
        assertEquals(GatewayCronReadResult.Missing, api.gatewayCronRead("work", "j1", "missing"))

        val state = api.syncGatewayCronState("read", listOf("work/j1/2026-12-07_09-00-00"))!!
        assertEquals(0, state.unread)

        val ack = api.triggerCronAsync("j1", "work")!!
        assertTrue(ack.started)
        assertEquals("exec-42", ack.executionId)

        triggerConflict = true
        assertFailsWith<CronTriggerConflictException> { api.triggerCronAsync("j1", "work") }
    }

    @Test
    fun sessionAuthorityUsesPluginRpcDispatchInsteadOfCommandDispatch() = runTest {
        val methods = mutableListOf<String>()
        val fake = FakeGateway(backgroundScope)
        fake.ready = {
            """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"session_authority":true}}}"""
        }
        fake.answer = { call ->
            methods += call.method
            when (call.method) {
                "plugin.motherbase-inbox.dispatch" -> {
                    val arg = call.param("arg").orEmpty()
                    val out = when {
                        arg.startsWith("list") -> """{"ok":true,"items":[]}"""
                        arg.startsWith("cron_runs") -> """{"ok":true,"runs":[],"read":[],"dismissed":[],"since":100,"unread":0,"has_more":false}"""
                        else -> """{"ok":false,"error":"unexpected"}"""
                    }
                    """{"type":"plugin","output":${JsonPrimitive(out)}}"""
                }
                "plugin.herald-push.dispatch" -> {
                    val out = """{"ok":true,"version":"0.7.2","watching":true}"""
                    """{"type":"plugin","output":${JsonPrimitive(out)}}"""
                }
                "command.dispatch" -> "error:4001:not_found"
                else -> "{}"
            }
        }
        val push = PushApi(fake.start())
        val api = InboxApi(push, Keys)

        assertEquals(emptyList(), api.actionItems())
        assertEquals(0, api.gatewayCronRuns()?.unread)
        assertEquals("0.7.2", push.info()?.version)
        assertTrue("plugin.motherbase-inbox.dispatch" in methods)
        assertTrue("plugin.herald-push.dispatch" in methods)
        assertFalse("command.dispatch" in methods)
    }
}
