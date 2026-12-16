package dev.hermeskotlin.ui.inbox

import dev.hermeskotlin.core.auth.AuthApi
import dev.hermeskotlin.ui.resources.*
import dev.hermeskotlin.core.auth.PersistentCookiesStorage
import dev.hermeskotlin.core.connection.ConnectionState
import dev.hermeskotlin.core.connection.GatewayConnection
import dev.hermeskotlin.core.cron.CronApi
import dev.hermeskotlin.core.gateway.GatewayRepository
import dev.hermeskotlin.core.gateway.SavedGateway
import dev.hermeskotlin.core.inbox.Follow
import dev.hermeskotlin.core.inbox.InboxApi
import dev.hermeskotlin.core.inbox.InboxNotices
import dev.hermeskotlin.core.chat.DraftStart
import dev.hermeskotlin.core.inbox.InboxRun
import dev.hermeskotlin.core.inbox.InboxStore
import dev.hermeskotlin.core.network.createHttpClient
import dev.hermeskotlin.core.push.PushApi
import dev.hermeskotlin.core.push.PushGateway
import dev.hermeskotlin.core.push.PushKeys
import dev.hermeskotlin.core.push.PushRegistration
import dev.hermeskotlin.core.push.PushSetup
import dev.hermeskotlin.core.rpc.RpcTransport
import dev.hermeskotlin.core.settings.SettingsStore
import dev.hermeskotlin.core.storage.InMemoryKeyValueStore
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class InboxViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val one = SavedGateway("https://one.example.ts.net")
    private val two = SavedGateway("https://two.example.ts.net")
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)
    @AfterTest fun tearDown() = Dispatchers.resetMain()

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

    /**
     * A gateway socket whose herald-push plugin prints what [plugin] says for each `cron` argument (`inbox {…}`,
     * `follow {…}` …). Every argument is kept in [sent]; each answer comes on its own, so one held doesn't hold
     * the rest.
     */
    private class PluginGateway(private val scope: CoroutineScope, private val plugin: suspend (String) -> String) : RpcTransport {
        private val inbound = Channel<String>(Channel.UNLIMITED).apply {
            trySend("""{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{}}}""")
        }
        val sent = mutableListOf<String>()

        override val incoming: Flow<String> = inbound.receiveAsFlow()

        override suspend fun send(text: String) {
            val message = Json.parseToJsonElement(text).jsonObject
            val id = message["id"] ?: return
            val params = message["params"]?.jsonObject
            val name = params?.get("name")?.jsonPrimitive?.content.orEmpty()
            val rawArg = params?.get("arg")?.jsonPrimitive?.content.orEmpty()
            val arg = when (name) {
                PushApi.MOTHERBASE_INBOX_COMMAND -> "mb_inbox $rawArg"
                else -> rawArg.removePrefix("cron ")
            }
            sent += arg
            scope.launch {
                val output = JsonPrimitive(plugin(arg)).toString()
                inbound.send("""{"jsonrpc":"2.0","id":$id,"result":{"type":"plugin","output":$output}}""")
            }
        }

        override suspend fun close(code: Short, reason: String) {
            inbound.close()
        }

        fun sent(op: String) = sent.filter { it.startsWith("$op ") }
    }

    private val disk = InMemoryKeyValueStore()
    private val store = InboxStore(disk, dispatcher)

    /** The notifications taken down, as (gateway, keys) per call. */
    private class Notices : InboxNotices {
        val read = mutableListOf<Pair<String, Set<String>>>()
        override fun runsRead(gatewayUrl: String, keys: Collection<String>) {
            read += gatewayUrl to keys.toSet()
        }
    }

    private val notices = Notices()

    private suspend fun TestScope.viewModel(socket: PluginGateway, pushAnywhere: Boolean = true): InboxViewModel {
        val config = MockEngineConfig()
        config.dispatcher = dispatcher
        config.addHandler { request ->
            if (request.url.encodedPath == "/api/cron/jobs") respond("""[{"id":"a","name":"A"},{"id":"b","name":"B"}]""", HttpStatusCode.OK, json)
            else respond("""{"ticket":"T","ttl_seconds":30}""", HttpStatusCode.OK, json)
        }
        val cookies = PersistentCookiesStorage(InMemoryKeyValueStore())
        val client = createHttpClient(MockEngine(config), cookies)
        val connection = GatewayConnection(AuthApi(client, cookies), { _, _ -> socket }, backgroundScope)
        connection.start(one.gatewayUrl)
        connection.state.first { it is ConnectionState.Connected }
        val settings = SettingsStore(InMemoryKeyValueStore(), backgroundScope)
        settings.settings.first { it != null }
        settings.update { it.copy(pushAnywhere = pushAnywhere) }
        val pushApi = PushApi(connection)
        val push = PushSetup(pushApi, Keys, connection, GatewayRepository(InMemoryKeyValueStore()), settings, backgroundScope) { "Test" }
        return InboxViewModel(InboxApi(pushApi, Keys), store, CronApi(client), push, connection, settings, notices)
    }

    private fun run(job: String, at: Long) =
        InboxRun(bot = "default", job = job, run = "2026-10-12_00-00-${(at % 60).toString().padStart(2, '0')}", at = at, text = "Report $at")

    private fun runsJson(vararg runs: InboxRun) = runs.joinToString(",", "[", "]") {
        """{"bot":"${it.bot}","job":"${it.job}","run":"${it.run}","label":"${it.job}","status":"ok","at":${it.at},"text":"${it.text}"}"""
    }

    private fun body(arg: String) = Json.parseToJsonElement(arg.substringAfter(' ')).jsonObject

    @Test
    fun anotherGatewayStartsCleanAndTheLastOnesAnswerIsDropped() = runTest(dispatcher) {
        val held = CompletableDeferred<Unit>()
        var lists = 0
        val socket = PluginGateway(CoroutineScope(dispatcher)) { arg ->
            when {
                // Only the first gateway's list is held; the second's comes back empty at once.
                arg.startsWith("inbox") && lists++ == 0 -> {
                    held.await()
                    """{"ok":true,"runs":${runsJson(run("a", 50))}}"""
                }
                arg.startsWith("inbox") -> """{"ok":true,"runs":[]}"""
                else -> """{"ok":true,"jobs":{"a":"notify"},"failures":false,"default":"off"}"""
            }
        }
        val vm = viewModel(socket)
        vm.bind(one)
        vm.setFilter(InboxFilter.Job("default", "a"))
        vm.chooseJobs()
        assertTrue(vm.state.value.followingLoaded)

        // The first gateway's list is still on its way when the app moves to another.
        vm.bind(two)
        assertEquals(InboxFilter.All, vm.state.value.filter)
        assertFalse(vm.state.value.choosing)
        assertFalse(vm.state.value.followingLoaded)
        assertEquals(emptyList(), vm.state.value.jobs)
        held.complete(Unit)
        runCurrent()
        assertEquals(emptyList(), vm.state.value.runs)
        assertEquals(two.gatewayUrl.value, store.bound)
        assertEquals(emptyList(), store.state.value.runs)
    }

    @Test
    fun nothingIsSavedUntilWhatThePhoneFollowsHasBeenRead() = runTest(dispatcher) {
        val socket = PluginGateway(CoroutineScope(dispatcher)) { arg ->
            when {
                arg.startsWith("inbox") -> """{"ok":true,"runs":[]}"""
                arg.startsWith("following") -> """{"ok":false,"error":"busy"}"""
                else -> """{"ok":true,"jobs":{},"failures":false,"default":"quiet"}"""
            }
        }
        val vm = viewModel(socket)
        vm.bind(one)
        vm.chooseJobs()
        assertFalse(vm.state.value.followingLoaded)
        assertNotNull(vm.state.value.followingError)
        // A save replaces the whole list: from a guess it would wipe what the phone follows.
        vm.setAll(Follow.Quiet)
        assertEquals(emptyList(), socket.sent("follow"))
    }

    @Test
    fun aReadThatStartedBeforeASaveDoesntUndoIt() = runTest(dispatcher) {
        var readHeld: CompletableDeferred<Unit>? = null
        val socket = PluginGateway(CoroutineScope(dispatcher)) { arg ->
            when {
                arg.startsWith("inbox") -> """{"ok":true,"runs":[]}"""
                arg.startsWith("following") -> {
                    readHeld?.await()
                    """{"ok":true,"jobs":{},"failures":false,"default":"off"}"""
                }
                else -> """{"ok":true,"jobs":{},"failures":false,"default":"notify"}"""
            }
        }
        val vm = viewModel(socket)
        vm.bind(one)
        vm.chooseJobs()
        assertTrue(vm.state.value.followingLoaded)

        // The page opens again, its read is slow, and the user saves meanwhile.
        readHeld = CompletableDeferred()
        vm.chooseJobs()
        vm.setAll(Follow.Notify)
        assertEquals(Follow.Notify, vm.state.value.following.default)
        readHeld!!.complete(Unit)
        runCurrent()
        assertEquals(Follow.Notify, vm.state.value.following.default)
    }

    @Test
    fun aFailedSaveTakesWhatTheGatewaySaysNowRatherThanGuessing() = runTest(dispatcher) {
        var server = """{"ok":true,"jobs":{},"failures":false,"default":"off"}"""
        val socket = PluginGateway(CoroutineScope(dispatcher)) { arg ->
            when {
                arg.startsWith("inbox") -> """{"ok":true,"runs":[]}"""
                arg.startsWith("following") -> server
                else -> {
                    // Applied on the gateway, but the answer is lost.
                    server = """{"ok":true,"jobs":{},"failures":true,"default":"off"}"""
                    """{"ok":false,"error":"timed out"}"""
                }
            }
        }
        val vm = viewModel(socket)
        vm.bind(one)
        vm.chooseJobs()
        vm.setFailures(true)
        assertTrue(vm.state.value.following.failures)
        assertTrue(vm.state.value.followingLoaded)
        assertFalse(vm.state.value.saving)
        assertTrue(vm.state.value.message!!.mentions("timed out"))
    }

    @Test
    fun aFailedSaveWhoseOutcomeCantBeReadLeavesThePageWaiting() = runTest(dispatcher) {
        var reads = 0
        val socket = PluginGateway(CoroutineScope(dispatcher)) { arg ->
            when {
                arg.startsWith("inbox") -> """{"ok":true,"runs":[]}"""
                arg.startsWith("following") -> if (reads++ == 0) """{"ok":true,"jobs":{},"failures":false,"default":"off"}""" else """{"ok":false,"error":"down"}"""
                else -> """{"ok":false,"error":"timed out"}"""
            }
        }
        val vm = viewModel(socket)
        vm.bind(one)
        vm.chooseJobs()
        vm.setFailures(true)
        assertFalse(vm.state.value.followingLoaded)
        assertFalse(vm.state.value.canEditFollowing)
        assertEquals(Res.string.inbox_save_unknown, vm.state.value.followingError!!.entry)
    }

    @Test
    fun allOnAgainstAnOldPluginKeepsTheInbox() = runTest(dispatcher) {
        val socket = PluginGateway(CoroutineScope(dispatcher)) { arg ->
            when {
                arg.startsWith("inbox") -> """{"ok":true,"runs":${runsJson(run("a", 50))}}"""
                // Plugin 0.4.0: no default, and it ignores the one sent.
                else -> """{"ok":true,"jobs":{"a":"quiet"},"failures":false}"""
            }
        }
        val vm = viewModel(socket)
        vm.bind(one)
        vm.chooseJobs()
        vm.setAll(Follow.Quiet)
        assertEquals(listOf("a"), store.state.value.runs.map { it.job })
        assertTrue(vm.state.value.message!!.mentions(InboxApi.ALL_JOBS_PLUGIN_VERSION))
        // What the gateway has is read again: still just "a".
        assertEquals(Follow.Off, vm.state.value.following.default)
    }

    @Test
    fun olderReportsPageFromTheOldestTimeAndCountEachRunOnce() = runTest(dispatcher) {
        val first = (0 until InboxApi.PAGE).map { run("j$it", 1_000L - it) }
        val socket = PluginGateway(CoroutineScope(dispatcher)) { arg ->
            when {
                arg.startsWith("inbox") && body(arg)["before"] == null -> """{"ok":true,"runs":${runsJson(*first.toTypedArray())}}"""
                // Plugin 0.4.2 ends a page with every run of its last second: the oldest run comes again.
                arg.startsWith("inbox") -> """{"ok":true,"runs":${runsJson(first.last(), run("older", 100))}}"""
                else -> """{"ok":true,"jobs":{},"failures":false,"default":"quiet"}"""
            }
        }
        val vm = viewModel(socket)
        vm.bind(one)
        assertTrue(vm.state.value.more)
        vm.loadMore()
        val page = socket.sent("inbox").last()
        assertEquals(first.last().at, body(page)["before"]!!.jsonPrimitive.long)
        assertEquals(InboxApi.PAGE + 1, vm.state.value.runs.size)
        assertEquals(InboxApi.PAGE + 1, vm.state.value.runs.map { it.key }.toSet().size)
        assertFalse(vm.state.value.more)
        // Nothing more to ask for: no second call.
        vm.loadMore()
        assertEquals(2, socket.sent("inbox").size)
    }

    @Test
    fun aListThatLandsWhileTheStoreHoldsAnotherGatewayShowsNoneOfItsRuns() = runTest(dispatcher) {
        val socket = PluginGateway(CoroutineScope(dispatcher)) { """{"ok":true,"runs":${runsJson(run("a", 50))}}""" }
        val vm = viewModel(socket)
        vm.bind(one)
        assertEquals(listOf("a"), vm.state.value.runs.map { it.job })
        // The shared store moves to another gateway, whose Inbox has a run of its own.
        store.bind(two.gatewayUrl.value, now = 0)
        store.add(two.gatewayUrl.value, run("other", 60))
        vm.refresh()
        assertEquals(listOf("a"), vm.state.value.runs.map { it.job })
    }

    @Test
    fun aFollowPageThatCouldntReadReadsAgainWhenItComesIntoSight() = runTest(dispatcher) {
        var reads = 0
        val socket = PluginGateway(CoroutineScope(dispatcher)) { arg ->
            when {
                arg.startsWith("inbox") -> """{"ok":true,"runs":[]}"""
                arg.startsWith("following") -> if (reads++ == 0) """{"ok":false,"error":"busy"}""" else """{"ok":true,"jobs":{},"failures":false,"default":"quiet"}"""
                else -> """{"ok":true,"jobs":{},"failures":false,"default":"quiet"}"""
            }
        }
        val vm = viewModel(socket)
        vm.bind(one)
        vm.chooseJobs()
        assertFalse(vm.state.value.followingLoaded)
        // The drawer closed with the page waiting, and opens again: no retry tap needed.
        vm.setVisible(true)
        assertTrue(vm.state.value.followingLoaded)
        assertEquals(Follow.Quiet, vm.state.value.following.default)
    }

    @Test
    fun comingIntoSightLooksAgainAndGoingOutOfItDoesnt() = runTest(dispatcher) {
        val socket = PluginGateway(CoroutineScope(dispatcher)) { """{"ok":true,"runs":[]}""" }
        val vm = viewModel(socket)
        vm.bind(one)
        val asked = socket.sent("inbox").size
        // Coming into sight is a look; going out of it isn't.
        vm.setVisible(true)
        assertEquals(asked + 1, socket.sent("inbox").size)
        vm.setVisible(false)
        vm.setVisible(false)
        assertEquals(asked + 1, socket.sent("inbox").size)
    }

    private fun runsJsonWithSession(vararg runs: Pair<InboxRun, String?>) = runs.joinToString(",", "[", "]") { (it, session) ->
        """{"bot":"${it.bot}","job":"${it.job}","run":"${it.run}","label":"${it.job}","status":"ok","at":${it.at},"text":"${it.text}"""" +
            (session?.let { s -> ""","session":"$s"""" } ?: "") + "}"
    }

    @Test
    fun aFolderMarkedReadCountsEveryRunOfItsJobOlderPagesTooAndNoOther() = runTest(dispatcher) {
        // A full page, so there are older ones to page in.
        val first = (0 until InboxApi.PAGE).map { if (it % 2 == 0) run("a", 10_000L - it) else run("b", 10_000L - it) }
        val older = run("a", 100)
        val socket = PluginGateway(CoroutineScope(dispatcher)) { arg ->
            when {
                arg.startsWith("inbox") && body(arg)["before"] == null -> """{"ok":true,"runs":${runsJson(*first.toTypedArray())}}"""
                arg.startsWith("inbox") -> """{"ok":true,"runs":${runsJson(older)}}"""
                else -> """{"ok":true,"jobs":{},"failures":false,"default":"quiet"}"""
            }
        }
        store.bind(one.gatewayUrl.value, now = 0)
        val vm = viewModel(socket)
        vm.bind(one)
        vm.loadMore()
        assertTrue(vm.state.value.runs.any { it.key == older.key })
        vm.markFolderRead(InboxFilter.Job("default", "a"))
        val ofA = vm.state.value.runs.filter { it.job == "a" }
        assertTrue(ofA.none(vm.state.value::isUnread))
        assertTrue(older.key in vm.state.value.read)
        assertTrue(vm.state.value.runs.filter { it.job == "b" }.all(vm.state.value::isUnread))
        // Their notifications go with them.
        assertEquals(ofA.map { it.key }.toSet(), notices.read.single().second)
        assertEquals(one.gatewayUrl.value, notices.read.single().first)
    }

    @Test
    fun anAgentFilterMarkedReadCountsOnlyThatAgentsRuns() = runTest(dispatcher) {
        val a = run("a", 50)
        val b = run("b", 40).copy(bot = "work")
        val c = run("c", 30).copy(bot = "work")
        val socket = PluginGateway(CoroutineScope(dispatcher)) { arg ->
            if (arg.startsWith("inbox")) """{"ok":true,"runs":${runsJson(a, b, c)}}"""
            else """{"ok":true,"jobs":{},"failures":false,"default":"quiet"}"""
        }
        store.bind(one.gatewayUrl.value, now = 0)
        val vm = viewModel(socket)
        vm.bind(one)
        vm.markFolderRead(InboxFilter.Agent("work"))
        assertEquals(setOf("a"), vm.state.value.runs.filter(vm.state.value::isUnread).map { it.job }.toSet())
        vm.markFolderRead(InboxFilter.Agent("default"))
        assertEquals(0, vm.state.value.unread)
    }

    @Test
    fun askingAboutAReportAttachesTheWholeOfItNotTheListsStart() = runTest(dispatcher) {
        val listed = run("a", 50).copy(bot = "work")
        val socket = PluginGateway(CoroutineScope(dispatcher)) { arg ->
            when {
                arg.startsWith("inbox") -> """{"ok":true,"runs":${runsJson(listed)}}"""
                arg.startsWith("read") -> """{"ok":true,"run":{"bot":"work","job":"a","run":"${listed.run}","label":"a","at":50,"text":"The whole report"}}"""
                else -> """{"ok":true,"jobs":{},"failures":false,"default":"quiet"}"""
            }
        }
        store.bind(one.gatewayUrl.value, now = 0)
        val vm = viewModel(socket)
        vm.bind(one)
        vm.ask(vm.state.value.runs.single())
        val event = vm.events.first() as InboxEvent.OpenChat
        assertEquals("work", event.chat.profile)
        assertEquals(one.gatewayUrl.value, event.chat.gatewayUrl)
        assertNull(event.chat.storedSessionId)
        val draft = event.chat.draft!!
        assertEquals("The whole report", draft.attachments.single().bytes.decodeToString())
        assertNull(draft.text)
        assertEquals(DraftStart.Typing, draft.start)
        assertFalse(vm.state.value.isUnread(listed))
    }

    @Test
    fun askingOfflineSaysSoAndOpensNothing() = runTest(dispatcher) {
        val socket = PluginGateway(CoroutineScope(dispatcher)) { arg ->
            if (arg.startsWith("inbox")) """{"ok":true,"runs":${runsJson(run("a", 50))}}"""
            else """{"ok":false,"error":"boom"}"""
        }
        store.bind(one.gatewayUrl.value, now = 0)
        val vm = viewModel(socket)
        vm.bind(one)
        vm.ask(vm.state.value.runs.single())
        assertNotNull(vm.state.value.message)
        assertNull(vm.state.value.fetching)
        assertTrue(vm.state.value.isUnread(vm.state.value.runs.single()))
        assertTrue(vm.events.let { flow -> withTimeoutOrNull(10) { flow.first() } } == null)
    }

    @Test
    fun continuingOpensTheRunsOwnChatInItsProfile() = runTest(dispatcher) {
        val socket = PluginGateway(CoroutineScope(dispatcher)) { arg ->
            if (arg.startsWith("inbox")) """{"ok":true,"runs":${runsJsonWithSession(run("a", 50) to "20261012_000050_abc", run("b", 40) to null)}}"""
            else """{"ok":true,"jobs":{},"failures":false,"default":"quiet"}"""
        }
        store.bind(one.gatewayUrl.value, now = 0)
        val vm = viewModel(socket)
        vm.bind(one)
        val (a, b) = vm.state.value.runs
        assertEquals("20261012_000050_abc", a.session)
        // No chat known: nothing to continue.
        vm.continueChat(b)
        vm.continueChat(a)
        val chat = (vm.events.first() as InboxEvent.OpenChat).chat
        assertEquals("20261012_000050_abc", chat.storedSessionId)
        assertEquals("default", chat.profile)
        assertNull(chat.draft)
    }

    @Test
    fun aRunWhoseChatTheGatewayDeletedNoLongerOffersToContinueIt() = runTest(dispatcher) {
        var session = "\"20261012_000050_abc\""
        val socket = PluginGateway(CoroutineScope(dispatcher)) { arg ->
            val a = run("a", 50)
            when {
                arg.startsWith("inbox") -> """{"ok":true,"runs":${runsJsonWithSession(a to "20261012_000050_abc")}}"""
                // Plugin 0.7.2's read: the run's chat, or null once the gateway let the session go.
                arg.startsWith("read") -> """{"ok":true,"run":{"job":"a","run":"${a.run}","at":50,"text":"All","session":$session}}"""
                else -> """{"ok":true,"jobs":{},"failures":false,"default":"quiet"}"""
            }
        }
        store.bind(one.gatewayUrl.value, now = 0)
        val vm = viewModel(socket)
        vm.bind(one)
        assertEquals("20261012_000050_abc", vm.state.value.runs.single().session)
        session = "null"
        vm.open(vm.state.value.runs.single())
        assertNull(vm.state.value.open!!.session)
        assertNull(store.state.value.runs.single().session)
    }

    @Test
    fun askingAboutAReportTheGatewayCutShortSaysSoInTheFile() = runTest(dispatcher) {
        val socket = PluginGateway(CoroutineScope(dispatcher)) { arg ->
            when {
                arg.startsWith("inbox") -> """{"ok":true,"runs":${runsJson(run("a", 50))}}"""
                arg.startsWith("read") -> """{"ok":true,"run":{"job":"a","run":"${run("a", 50).run}","at":50,"text":"The first 48 KB","truncated":true}}"""
                else -> """{"ok":true,"jobs":{},"failures":false,"default":"quiet"}"""
            }
        }
        store.bind(one.gatewayUrl.value, now = 0)
        val vm = viewModel(socket)
        vm.bind(one)
        vm.ask(vm.state.value.runs.single())
        val file = (vm.events.first() as InboxEvent.OpenChat).chat.draft!!.attachments.single()
        assertEquals("$TRUNCATED_NOTE\n\nThe first 48 KB", file.bytes.decodeToString())
    }

    @Test
    fun aSwipedRowFlipsBetweenReadAndUnreadAndItsNotificationGoes() = runTest(dispatcher) {
        val socket = PluginGateway(CoroutineScope(dispatcher)) { arg ->
            if (arg.startsWith("inbox")) """{"ok":true,"runs":${runsJson(run("a", 50))}}"""
            else """{"ok":true,"jobs":{},"failures":false,"default":"quiet"}"""
        }
        store.bind(one.gatewayUrl.value, now = 0)
        val vm = viewModel(socket)
        vm.bind(one)
        val a = vm.state.value.runs.single()
        vm.setRead(a, read = true)
        assertFalse(vm.state.value.isUnread(a))
        assertEquals(setOf(a.key), notices.read.single().second)
        vm.setRead(a, read = false)
        assertTrue(vm.state.value.isUnread(a))
    }

    @Test
    fun openingOrMarkingEverythingReadTakesTheirNotificationsDown() = runTest(dispatcher) {
        val socket = PluginGateway(CoroutineScope(dispatcher)) { arg ->
            when {
                arg.startsWith("inbox") -> """{"ok":true,"runs":${runsJson(run("a", 50), run("b", 40))}}"""
                arg.startsWith("read") -> """{"ok":false,"error":"no such run"}"""
                else -> """{"ok":true,"jobs":{},"failures":false,"default":"quiet"}"""
            }
        }
        store.bind(one.gatewayUrl.value, now = 0)
        val vm = viewModel(socket)
        vm.bind(one)
        val (a, b) = vm.state.value.runs
        vm.open(a)
        assertEquals(setOf(a.key), notices.read.last().second)
        vm.closeRun()
        vm.markAllRead()
        assertEquals(setOf(a.key, b.key), notices.read.last().second)
    }

    @Test
    fun aReportAskedAboutAsTheAppMovesToAnotherGatewayIsDropped() = runTest(dispatcher) {
        val held = CompletableDeferred<Unit>()
        val socket = PluginGateway(CoroutineScope(dispatcher)) { arg ->
            when {
                arg.startsWith("inbox") -> """{"ok":true,"runs":${runsJson(run("a", 50))}}"""
                arg.startsWith("read") -> {
                    held.await()
                    """{"ok":true,"run":{"job":"a","run":"${run("a", 50).run}","at":50,"text":"All"}}"""
                }
                else -> """{"ok":true,"jobs":{},"failures":false,"default":"quiet"}"""
            }
        }
        store.bind(one.gatewayUrl.value, now = 0)
        val vm = viewModel(socket)
        vm.bind(one)
        vm.ask(vm.state.value.runs.single())
        assertNotNull(vm.state.value.fetching)
        // A second tap while it is fetched asks nothing more.
        vm.ask(vm.state.value.runs.single())
        assertEquals(1, socket.sent("read").size)
        vm.bind(two)
        held.complete(Unit)
        assertNull(vm.state.value.fetching)
        assertTrue(vm.events.let { flow -> withTimeoutOrNull(10) { flow.first() } } == null)
    }

    @Test
    fun askingWhileTheReportIsStillOpeningWaitsForThatReadRatherThanASecond() = runTest(dispatcher) {
        val held = CompletableDeferred<Unit>()
        val socket = PluginGateway(CoroutineScope(dispatcher)) { arg ->
            when {
                arg.startsWith("inbox") -> """{"ok":true,"runs":${runsJson(run("a", 50))}}"""
                arg.startsWith("read") -> {
                    held.await()
                    """{"ok":true,"run":{"job":"a","run":"${run("a", 50).run}","at":50,"text":"The whole report"}}"""
                }
                else -> """{"ok":true,"jobs":{},"failures":false,"default":"quiet"}"""
            }
        }
        store.bind(one.gatewayUrl.value, now = 0)
        val vm = viewModel(socket)
        vm.bind(one)
        val a = vm.state.value.runs.single()
        vm.open(a)
        assertTrue(vm.state.value.openLoading)
        vm.ask(a)
        held.complete(Unit)
        val draft = (vm.events.first() as InboxEvent.OpenChat).chat.draft!!
        assertEquals("The whole report", draft.attachments.single().bytes.decodeToString())
        assertEquals(1, socket.sent("read").size)
    }

    @Test
    fun copyingAReportTheGatewayCutShortSaysItIsCut() = runTest(dispatcher) {
        val socket = PluginGateway(CoroutineScope(dispatcher)) { arg ->
            when {
                arg.startsWith("inbox") -> """{"ok":true,"runs":${runsJson(run("a", 50))}}"""
                arg.startsWith("read") -> """{"ok":true,"run":{"job":"a","run":"${run("a", 50).run}","at":50,"text":"The first 48 KB","truncated":true}}"""
                else -> """{"ok":true,"jobs":{},"failures":false,"default":"quiet"}"""
            }
        }
        store.bind(one.gatewayUrl.value, now = 0)
        val vm = viewModel(socket)
        vm.bind(one)
        vm.copy(vm.state.value.runs.single())
        assertEquals("The first 48 KB", (vm.events.first() as InboxEvent.Copy).text)
        assertEquals(words(Res.string.inbox_copied_truncated), vm.state.value.message)
    }

    @Test
    fun theFetchSaysWhetherItIsForAskingOrCopying() = runTest(dispatcher) {
        var held = CompletableDeferred<Unit>()
        val socket = PluginGateway(CoroutineScope(dispatcher)) { arg ->
            when {
                arg.startsWith("inbox") -> """{"ok":true,"runs":${runsJson(run("a", 50))}}"""
                arg.startsWith("read") -> {
                    held.await()
                    """{"ok":true,"run":{"job":"a","run":"${run("a", 50).run}","at":50,"text":"All"}}"""
                }
                else -> """{"ok":true,"jobs":{},"failures":false,"default":"quiet"}"""
            }
        }
        store.bind(one.gatewayUrl.value, now = 0)
        val vm = viewModel(socket)
        vm.bind(one)
        val a = vm.state.value.runs.single()
        vm.copy(a)
        assertEquals(ReportFetch(a.key, ask = false), vm.state.value.fetching)
        held.complete(Unit)
        vm.events.first()
        held = CompletableDeferred()
        vm.ask(a)
        assertEquals(ReportFetch(a.key, ask = true), vm.state.value.fetching)
        held.complete(Unit)
        vm.events.first()
        assertNull(vm.state.value.fetching)
    }

    @Test
    fun actionInboxClosedLoopAndChannelSessionsWorkCorrectly() = runTest(dispatcher) {
        var failAct = false
        var itemStatus = "open"
        var agentReply = ""
        val channelsJson = """[{"key":"zalo","label":"Zalo","cron_job_id":"82232df60902","cron_job_name":"Zalo Inbox","cron_enabled":true,"session_id":"sess_zalo_1","session_title":"Inbox · Zalo #1","epoch":1,"source":"tool","message_count":14,"total_tokens":500,"cost_usd":0.012,"started_at":1000,"last_activity_at":1020,"exists":true,"warning":""}]"""
        val channelsResetJson = """[{"key":"zalo","label":"Zalo","cron_job_id":"82232df60902","cron_job_name":"Zalo Inbox","cron_enabled":true,"session_id":"","session_title":"Inbox · Zalo #2","epoch":2,"source":"tool","message_count":0,"total_tokens":0,"cost_usd":0.0,"started_at":0,"last_activity_at":0,"exists":false,"warning":""}]"""
        val socket = PluginGateway(CoroutineScope(dispatcher)) { arg ->
            when {
                arg.startsWith("inbox") -> """{"ok":true,"runs":[]}"""
                arg.startsWith("mb_inbox list") -> """{"ok":true,"items":[{"id":"s1:1","short_id":"s1","item_num":"1","channel":"Zalo","channel_key":"zalo","sender":"Alex","time_label":"10:15","summary":"Send new drawing","raw_text":"Drawing details","dedup_key":"zalo:alex","merged_count":3,"merged_ids":["s0:1","s0:2","s1:1"],"created":1700000000,"status":"$itemStatus","agent_reply":"$agentReply","session_id":"sess_zalo_1","options":[{"key":"A","label":"Approve drawing","draft":"Approved the new drawing.","recommended":true}]}]}"""
                arg.startsWith("mb_inbox act") -> if (failAct) """{"ok":false,"error":"gateway offline"}""" else {
                    itemStatus = "running"
                    """{"ok":true,"id":"s1:1","status":"running"}"""
                }
                arg.startsWith("mb_inbox resolve") -> """{"ok":true,"id":"s1:1","resolved_count":1}"""
                arg.startsWith("mb_inbox channels") -> """{"ok":true,"channels":$channelsJson}"""
                arg.startsWith("mb_inbox reset_channel") -> """{"ok":true,"channels":$channelsResetJson}"""
                else -> """{"ok":true,"jobs":{},"failures":false,"default":"quiet"}"""
            }
        }
        val vm = viewModel(socket)
        vm.bind(one)
        vm.loadActionItems()
        assertEquals(1, vm.state.value.actionItems.size)
        assertEquals(1, store.actionState.value.attentionCount)
        assertEquals(1, store.actionState.value.openCount)
        val item = vm.state.value.actionItems.single()
        assertEquals("Alex", item.sender)
        assertEquals(3, item.mergedCount)

        // 1. Open detail & submit when server fails -> keeps detail open with bounceError
        vm.openActionSheet(item)
        assertEquals("s1:1", vm.state.value.selectedActionItem?.id)
        failAct = true
        vm.submitActionItem(item, "A", "Approved the new drawing.")
        runCurrent()
        assertNull(vm.state.value.pendingUndo)
        assertEquals(1, vm.state.value.actionItems.size)
        assertEquals("gateway offline", vm.state.value.actionItems.single().bounceError)
        assertEquals("gateway offline", vm.state.value.selectedActionItem?.bounceError)
        assertFalse(vm.state.value.actionItems.single().isRunning)
        assertEquals(1, store.actionState.value.attentionCount)

        // 2. Submit action succeeds -> keeps detail open as 'running', push updates detail live to 'replied', duplicate submit locked
        failAct = false
        vm.submitActionItem(vm.state.value.actionItems.single(), "A", "Approved the new drawing.")
        assertTrue(vm.state.value.actionItems.single().isRunning)
        assertTrue(vm.state.value.selectedActionItem?.isRunning == true)
        assertEquals(0, store.actionState.value.attentionCount)
        assertEquals(1, vm.state.value.visibleActionItems.size)
        vm.submitActionItem(vm.state.value.actionItems.single(), "B", "Spam")
        runCurrent()
        itemStatus = "replied"
        agentReply = "Sent Zalo message to Alex."
        store.notifyActionInboxUpdate("s1:1")
        runCurrent()
        assertTrue(vm.state.value.actionItems.single().isReplied)
        assertTrue(vm.state.value.selectedActionItem?.isReplied == true)
        assertEquals(1, store.actionState.value.attentionCount)
        assertEquals(1, store.actionState.value.repliedCount)
        assertEquals("Sent Zalo message to Alex.", vm.state.value.actionItems.single().agentReply)
        assertEquals("Sent Zalo message to Alex.", vm.state.value.selectedActionItem?.agentReply)

        // 3. Dismissing the selected item clears selection, uses pendingUndo, and supports undo before 3s
        vm.dismissActionItem(vm.state.value.actionItems.single())
        assertNull(vm.state.value.selectedActionItem)
        assertNotNull(vm.state.value.pendingUndo)
        assertEquals(0, store.actionState.value.attentionCount)
        assertTrue(vm.state.value.visibleActionItems.isEmpty())
        vm.undoPendingAction()
        assertNull(vm.state.value.pendingUndo)
        assertEquals(1, store.actionState.value.attentionCount)
        assertEquals(1, vm.state.value.visibleActionItems.size)

        // 4. Channel sessions load, open hidden session in chat, and reset cleanly
        vm.loadChannelSessions()
        runCurrent()
        val ch = vm.state.value.channelSessions.single()
        assertEquals("sess_zalo_1", ch.sessionId)
        vm.openChannelSession(ch)
        val openSessionChat = (vm.events.first() as InboxEvent.OpenChat).chat
        assertEquals("sess_zalo_1", openSessionChat.storedSessionId)
        assertEquals("Inbox · Zalo #1", openSessionChat.title)

        vm.resetChannelSession(ch)
        runCurrent()
        val rotated = vm.state.value.channelSessions.single()
        assertEquals(2, rotated.epoch)
        assertEquals("", rotated.sessionId)

        // 5. Escalate to chat -> resolves item and emits OpenChat with context prompt & attachment
        vm.escalateActionItemToChat(vm.state.value.actionItems.single())
        val openChat = (vm.events.first() as InboxEvent.OpenChat).chat
        assertEquals("Zalo · Alex", openChat.title)
        assertTrue(openChat.draft!!.text!!.contains("Send new drawing"))
        assertEquals("Drawing details", openChat.draft!!.attachments.single().bytes.decodeToString())
    }

    @Test
    fun dismissRunAndClearReadRemoveCronReportsAndKeepThemHidden() = runTest(dispatcher) {
        val rUnread = run("a", 3_000L)
        val rRead1 = run("a", 2_000L)
        val rRead2 = run("b", 1_000L)
        val socket = PluginGateway(CoroutineScope(dispatcher)) { arg ->
            when {
                arg.startsWith("inbox ") -> """{"ok":true,"runs":${runsJson(rUnread, rRead1, rRead2)}}"""
                else -> """{"ok":true}"""
            }
        }
        val vm = viewModel(socket)
        store.bind(one.gatewayUrl.value, now = 0L)
        store.markRead(one.gatewayUrl.value, listOf(rRead1, rRead2))
        vm.bind(one)
        vm.setVisible(true)
        vm.state.first { it.runs.size == 3 }

        // Dismiss a single run while it is open -> closes viewer, drops run, clears notice
        vm.open(rRead1)
        vm.dismissRun(rRead1)
        runCurrent()
        assertNull(vm.state.value.open)
        assertEquals(listOf(rUnread.key, rRead2.key), vm.state.value.runs.map { it.key })

        // Clear remaining read reports -> leaves unread intact
        vm.clearReadRuns(InboxFilter.All)
        runCurrent()
        assertEquals(listOf(rUnread.key), vm.state.value.runs.map { it.key })
        assertTrue(rUnread.key !in store.state.value.dismissed)
        assertEquals(setOf(rRead1.key, rRead2.key), store.state.value.dismissed)

        // Gateway refresh returning the old list does not bring dismissed items back
        vm.setVisible(false)
        vm.setVisible(true)
        runCurrent()
        assertEquals(listOf(rUnread.key), vm.state.value.runs.map { it.key })
    }

    @Test
    fun channelOnboardingToggleAndRemoveFlow() = runTest(dispatcher) {
        var enabled = true
        var removed = false
        fun channelsJson(): String = if (removed) {
            "[]"
        } else {
            """[{"key":"slack","label":"Slack","icon":"message-square","collector_kind":"realtime","schedule_label":"Realtime","status":"${if (enabled) "active" else "paused"}","enabled":$enabled,"can_toggle":true,"setup_session_id":"setup-slack-1","registry_managed":true,"session_id":"sess-s1","session_title":"Inbox · Slack #1","epoch":1,"exists":true}]"""
        }
        val socket = PluginGateway(CoroutineScope(dispatcher)) { arg ->
            when {
                arg.startsWith("inbox") -> """{"ok":true,"runs":[]}"""
                arg.startsWith("mb_inbox list") -> """{"ok":true,"items":[]}"""
                arg.startsWith("mb_inbox channels") -> """{"ok":true,"channels":${channelsJson()}}"""
                arg.startsWith("mb_inbox toggle_channel") -> {
                    enabled = arg.contains("\"enabled\":true")
                    """{"ok":true,"channels":${channelsJson()}}"""
                }
                arg.startsWith("mb_inbox remove_channel") -> {
                    removed = true
                    """{"ok":true,"channels":${channelsJson()}}"""
                }
                else -> """{"ok":true,"jobs":{},"failures":false,"default":"quiet"}"""
            }
        }
        val vm = viewModel(socket)
        vm.bind(one)

        // 1. Add source opens a fresh chat and auto-sends the guided plugin skill command
        vm.startAddInboxSource()
        val addChat = (vm.events.first() as InboxEvent.OpenChat).chat
        assertNull(addChat.storedSessionId)
        assertEquals(InboxViewModel.ADD_SOURCE_SETUP_COMMAND, addChat.draft?.text)
        assertEquals(DraftStart.Send, addChat.draft?.start)

        // 2. Load channels, open setup session, toggle realtime source without cron job, and remove it
        vm.loadChannelSessions()
        runCurrent()
        val slack = vm.state.value.channelSessions.single()
        assertTrue(slack.isEnabled)
        assertEquals("Realtime", slack.scheduleLabel)

        vm.openChannelSetupSession(slack)
        val setupChat = (vm.events.first() as InboxEvent.OpenChat).chat
        assertEquals("setup-slack-1", setupChat.storedSessionId)

        vm.toggleChannel(slack, enabled = false)
        runCurrent()
        assertFalse(vm.state.value.channelSessions.single().isEnabled)
        assertEquals("paused", vm.state.value.channelSessions.single().status)

        vm.removeChannel(vm.state.value.channelSessions.single(), deleteCollector = true)
        runCurrent()
        assertTrue(vm.state.value.channelSessions.isEmpty())
    }

    @Test
    fun gatewaySyncedCronReportsWorkWithPushAnywhereOffAndSyncState() = runTest(dispatcher) {
        val r1 = run("j1", 500).copy(bot = "work", session = "local-run-1")
        val stateOps = mutableListOf<String>()
        val socket = PluginGateway(CoroutineScope(dispatcher)) { arg ->
            when {
                arg.startsWith("mb_inbox cron_runs ") ->
                    """{"ok":true,"runs":[{"bot":"work","job":"j1","run":"${r1.run}","label":"Daily","status":"ok","at":500,"text":"Short","session":"local-run-1"}],"read":[],"dismissed":[],"since":100,"unread":1,"has_more":false}"""
                arg.startsWith("mb_inbox cron_read ") ->
                    """{"ok":true,"run":{"bot":"work","job":"j1","run":"${r1.run}","label":"Daily","status":"ok","at":500,"text":"Full report text","session":"local-run-1","truncated":true}}"""
                arg.startsWith("mb_inbox cron_state ") -> {
                    stateOps += arg
                    """{"ok":true,"since":100,"unread":0}"""
                }
                else -> """{"ok":false,"error":"usage"}"""
            }
        }
        // Simulates Desktop (Windows/macOS) or Android with pushAnywhere disabled.
        val vm = viewModel(socket, pushAnywhere = false)
        vm.bind(one)
        runCurrent()

        assertTrue(vm.state.value.gatewayCronSynced)
        assertNull(vm.state.value.block)
        assertEquals(1, vm.state.value.runs.size)
        assertEquals(1, vm.state.value.unread)
        assertTrue(socket.sent("inbox").isEmpty())

        // Opening reads full markdown via cron_read and syncs read state via cron_state.
        val item = vm.state.value.runs.single()
        vm.open(item)
        runCurrent()
        assertEquals("Full report text", vm.state.value.open?.text)
        assertTrue(vm.state.value.open?.truncated == true)
        assertEquals(0, vm.state.value.unread)
        assertTrue(stateOps.any { """"op":"read"""" in it })

        // Continuing a unified-runtime `local-*` run marks the ReportChat readOnly.
        vm.continueChat(vm.state.value.open!!)
        val chat = (vm.events.first() as InboxEvent.OpenChat).chat
        assertTrue(chat.readOnly)
        assertEquals("work", chat.profile)

        // Dismiss syncs via cron_state.
        vm.dismissRun(item)
        runCurrent()
        assertTrue(vm.state.value.runs.isEmpty())
        assertTrue(stateOps.any { """"op":"dismiss"""" in it })
    }

    @Test
    fun dismissingAnotherActionItemKeepsCurrentSelectionOpen() = runTest(dispatcher) {
        val itemsJson = """
            [
              {"id":"a1","channel":"Email","sender":"Alice","summary":"First","raw_text":"First"},
              {"id":"b2","channel":"Slack","sender":"Bob","summary":"Second","raw_text":"Second"}
            ]
        """.trimIndent().replace("\n", "")
        val socket = PluginGateway(CoroutineScope(dispatcher)) { arg ->
            when {
                arg.startsWith("mb_inbox list") -> """{"ok":true,"items":$itemsJson}"""
                arg.startsWith("mb_inbox resolve") -> """{"ok":true,"resolved_count":1}"""
                else -> """{"ok":true,"runs":[]}"""
            }
        }
        val vm = viewModel(socket)
        vm.bind(one)
        vm.loadActionItems()
        val first = vm.state.value.actionItems.first { it.id == "a1" }
        val second = vm.state.value.actionItems.first { it.id == "b2" }

        vm.openActionSheet(first)
        assertEquals("a1", vm.state.value.selectedActionItem?.id)

        // Dismissing Bob from the list pane must not close Alice in the detail pane.
        vm.dismissActionItem(second)
        assertEquals("a1", vm.state.value.selectedActionItem?.id)
        assertEquals(listOf("a1"), vm.state.value.visibleActionItems.map { it.id })

        // Dismissing Alice herself clears the detail pane.
        vm.dismissActionItem(first)
        assertNull(vm.state.value.selectedActionItem)
    }
}
