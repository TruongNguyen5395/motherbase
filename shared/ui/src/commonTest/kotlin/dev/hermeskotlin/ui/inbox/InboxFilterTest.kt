package dev.hermeskotlin.ui.inbox

import dev.hermeskotlin.core.inbox.InboxApi
import dev.hermeskotlin.core.inbox.InboxPluginTooOld
import dev.hermeskotlin.core.inbox.InboxRun
import dev.hermeskotlin.ui.resources.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class InboxFilterTest {

    private fun run(job: String, at: Long, label: String = job, status: String = InboxRun.OK, bot: String = "default") =
        InboxRun(bot = bot, job = job, run = "2026-10-12_00-00-${(at % 60).toString().padStart(2, '0')}", label = label, status = status, at = at)

    // Newest first, as the Inbox keeps them.
    private val runs = listOf(
        run("pulse", 500, "ticket-pulse"),
        run("brief", 400, "morning-briefing"),
        run("pulse", 300, "ticket pulse (old name)", status = InboxRun.FAILED),
        run("brief", 200, "morning-briefing"),
        run("brief", 100, "morning-briefing", bot = "ops"),
    )

    @Test
    fun aChipPerJobTheOneThatReportedLastFirstNamedAsItIsNow() {
        val chips = jobChips(runs) { it.at > 250 }
        assertEquals(listOf("ticket-pulse", "morning-briefing", "morning-briefing"), chips.map { it.label })
        assertEquals(listOf(2, 2, 1), chips.map { it.runs })
        assertEquals(listOf(2, 1, 0), chips.map { it.unread })
        // The same job id in another profile is another job.
        assertEquals(listOf("default", "default", "ops"), chips.map { it.filter.bot })
    }

    @Test
    fun agentChipsOrderByMostRecentRunAndCountUnread() {
        val chips = agentChips(runs) { it.at > 250 }
        assertEquals(listOf("default", "ops"), chips.map { it.bot })
        assertEquals(listOf(4, 1), chips.map { it.runs })
        assertEquals(listOf(3, 0), chips.map { it.unread })
    }

    @Test
    fun filtersKeepTheirRunsInOrder() {
        assertEquals(runs, runs.filtered(InboxFilter.All))
        assertEquals(listOf(500L, 400L, 300L), runs.filtered(InboxFilter.Unread) { it.at > 250 }.map { it.at })
        assertEquals(listOf(300L), runs.filtered(InboxFilter.Failed).map { it.at })
        assertEquals(listOf(100L), runs.filtered(InboxFilter.Agent("ops")).map { it.at })
        assertEquals(listOf(400L, 200L), runs.filtered(InboxFilter.Job("default", "brief")).map { it.at })
    }

    @Test
    fun aJobOrAgentThatLeftTheInboxShowsEverythingAgain() {
        val missingJob = InboxUiState(runs = runs, filter = InboxFilter.Job("default", "gone"))
        assertEquals(InboxFilter.All, missingJob.shownFilter)
        assertEquals(runs.size, missingJob.shown.size)
        assertEquals(1, missingJob.failed)

        val missingAgent = InboxUiState(runs = runs, filter = InboxFilter.Agent("retired"))
        assertEquals(InboxFilter.All, missingAgent.shownFilter)

        // Unread stays selected even when all runs are read, showing an explicit empty state.
        val unreadEmpty = InboxUiState(runs = runs, since = 1_000, filter = InboxFilter.Unread)
        assertEquals(InboxFilter.Unread, unreadEmpty.shownFilter)
        assertTrue(unreadEmpty.shown.isEmpty())
    }

    @Test
    fun everyFilterHasAKeyOfItsOwn() {
        val filters = listOf(
            InboxFilter.All,
            InboxFilter.Unread,
            InboxFilter.Failed,
            InboxFilter.Agent("default"),
            InboxFilter.Agent("ops"),
            InboxFilter.Job("default", "brief"),
            InboxFilter.Job("ops", "brief"),
        )
        assertEquals(filters.size, filters.map { it.key }.toSet().size)
    }

    @Test
    fun theFailedFilterFallsBackOnceNoRunFailed() {
        val state = InboxUiState(runs = runs, filter = InboxFilter.Failed)
        assertEquals(InboxFilter.Failed, state.shownFilter)
        val fine = state.copy(runs = runs.filter { !it.failed })
        assertEquals(InboxFilter.All, fine.shownFilter)
    }

    @Test
    fun chipsShowWhenThereIsAnythingToSliceOrAFilterIsPicked() {
        assertFalse(showsChips(agents = 1, unread = 0, failed = 0, selected = InboxFilter.All))
        assertTrue(showsChips(agents = 1, unread = 0, failed = 0, selected = InboxFilter.Unread))
        assertTrue(showsChips(agents = 2, unread = 0, failed = 0, selected = InboxFilter.All))
        assertTrue(showsChips(agents = 1, unread = 1, failed = 0, selected = InboxFilter.All))
        assertTrue(showsChips(agents = 1, unread = 0, failed = 1, selected = InboxFilter.All))
    }

    @Test
    fun aPageBackAddsOnlyRunsNotThereAndPagesFromTheOldestTime() {
        assertEquals(100L, pageCursor(runs))
        assertEquals(null, pageCursor(emptyList()))
        // The page repeats the oldest second the list had: those runs are there already.
        val page = listOf(runs.last(), run("brief", 90), run("pulse", 90), run("pulse", 90))
        val (added, more) = pageIn(runs, page, limit = 4)
        assertEquals(listOf(90L, 90L), added.map { it.at })
        assertTrue(more)
        // A short page is the end; so is a full one that brought nothing new.
        assertFalse(pageIn(runs, page.take(2), limit = 4).more)
        assertFalse(pageIn(runs, runs.take(4), limit = 4).more)
    }

    @Test
    fun aSaveErrorSaysWhatWentWrong() {
        val allJobs = saveErrorText(InboxPluginTooOld(InboxApi.ALL_JOBS_PLUGIN_VERSION))
        assertEquals(Res.string.inbox_save_needs_all_jobs_plugin, allJobs.entry)
        assertTrue(allJobs.mentions(InboxApi.ALL_JOBS_PLUGIN_VERSION))
        assertEquals(Res.string.inbox_save_plugin_too_old, saveErrorText(InboxPluginTooOld(InboxApi.MIN_PLUGIN_VERSION)).entry)
        // Anything else is said as it is, not as an old plugin.
        val offline = saveErrorText(IllegalStateException("Not connected to the gateway."))
        assertEquals(Res.string.inbox_save_failed_because, offline.entry)
        assertTrue(offline.mentions("Not connected"))
        assertFalse(offline.mentions(InboxApi.ALL_JOBS_PLUGIN_VERSION))
        assertEquals(words(Res.string.inbox_save_failed), saveErrorText(IllegalStateException()))
    }
}
