package dev.hermeskotlin.ui.sessions

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.hermeskotlin.core.connection.ConnectionState
import dev.hermeskotlin.core.connection.GatewayConnection
import dev.hermeskotlin.core.cron.CronApi
import dev.hermeskotlin.core.cron.CronJob
import dev.hermeskotlin.core.cron.CronJobDraft
import dev.hermeskotlin.core.cron.DeliveryTarget
import dev.hermeskotlin.core.cron.Routines
import dev.hermeskotlin.core.cron.isRoutineOf
import dev.hermeskotlin.core.cron.missedLastFire
import dev.hermeskotlin.core.cron.problem
import dev.hermeskotlin.core.cron.routineTitle
import dev.hermeskotlin.core.gateway.GatewayUrl
import dev.hermeskotlin.core.gateway.SavedGateway
import dev.hermeskotlin.core.inbox.CronTriggerConflictException
import dev.hermeskotlin.core.inbox.Follow
import dev.hermeskotlin.core.inbox.Following
import dev.hermeskotlin.core.inbox.GatewayCronReadResult
import dev.hermeskotlin.core.inbox.InboxApi
import dev.hermeskotlin.core.inbox.InboxRun
import dev.hermeskotlin.core.network.ApiResult
import dev.hermeskotlin.core.network.errorMessage
import dev.hermeskotlin.core.profiles.ProfilesApi
import dev.hermeskotlin.core.sessions.SessionSummary
import dev.hermeskotlin.ui.resources.*
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import org.jetbrains.compose.resources.StringResource

/** Status filter chips for Automation job lists. */
enum class JobStatusFilter { All, Active, Failed, Paused, Completed, Collectors }

data class CronOutputRun(
    val job: CronJob,
    val run: SessionSummary,
    val status: String?,
    val text: String,
    val loading: Boolean = false,
    val truncated: Boolean = false,
)

data class ScheduledUiState(
    val jobs: List<CronJob> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
    val profileFilter: String? = null,
    val statusFilter: JobStatusFilter = JobStatusFilter.All,
    val searchQuery: String = "",
    /** The job whose page is open; null shows the job list. */
    val openJobId: String? = null,
    /** Owning profile of [openJobId], disambiguating matching ids across profile cron stores. */
    val openJobProfile: String? = null,
    val runs: List<SessionSummary> = emptyList(),
    val runsLoading: Boolean = false,
    val runsError: String? = null,
    /** Output viewer for synthetic `cron_output:` runs that have no chat session. */
    val openOutput: CronOutputRun? = null,
    /** A pause, resume, run-now, stop or delete request is in flight. */
    val busy: Boolean = false,
    val message: Said? = null,
    val sessionExpired: Boolean = false,
    /** The job form, for a new job or an existing one; null when it isn't open. */
    val editor: JobEditor? = null,
    val deliveryTargets: List<DeliveryTarget> = listOf(LOCAL_DELIVERY),
    /** The open job is waiting for its delete to be confirmed. */
    val confirmingDelete: Boolean = false,
    /** Gateway-wide Inbox report follow settings from `/motherbase-inbox cron_following`. */
    val following: Following = Following(),
    /** True when the gateway exposes `/motherbase-inbox cron_following` / `cron_follow`. */
    val followingAvailable: Boolean = false,
    /** Stable [CronJob.key] currently updating its Inbox report mode, if any. */
    val followingBusyKey: String? = null,
    /** Cron job ids bound to Action Inbox channels (`channels.json`). */
    val collectorJobIds: Set<String> = emptySet(),
) {
    val openJob: CronJob?
        get() {
            val id = openJobId ?: return null
            val prof = openJobProfile
            if (prof != null) {
                jobs.firstOrNull { it.id == id && (it.profile ?: Routines.DEFAULT_PROFILE) == prof }?.let { return it }
            }
            return jobs.firstOrNull { it.id == id }
        }

    val openJobKey: String? get() = openJob?.key

    val availableProfiles: List<String>
        get() = jobs.mapNotNull { it.profile?.takeIf(String::isNotBlank) }.distinct()

    val shownProfileFilter: String?
        get() = profileFilter?.takeIf { it in availableProfiles }

    fun isCollector(job: CronJob): Boolean = job.id in collectorJobIds || job.isInboxChannel

    fun followOf(job: CronJob): Follow = following.of(job.profile, job.id)

    private val profileScopedJobs: List<CronJob>
        get() = shownProfileFilter?.let { p -> jobs.filter { it.profile == p } } ?: jobs

    fun countStatus(filter: JobStatusFilter): Int = when (filter) {
        JobStatusFilter.All -> profileScopedJobs.size
        JobStatusFilter.Active -> profileScopedJobs.count { !it.paused && !it.completed }
        JobStatusFilter.Failed -> profileScopedJobs.count { it.hasIssue }
        JobStatusFilter.Paused -> profileScopedJobs.count { it.paused }
        JobStatusFilter.Completed -> profileScopedJobs.count { it.completed }
        JobStatusFilter.Collectors -> profileScopedJobs.count(::isCollector)
    }

    val shownJobs: List<CronJob>
        get() {
            val byStatus = when (statusFilter) {
                JobStatusFilter.All -> profileScopedJobs
                JobStatusFilter.Active -> profileScopedJobs.filter { !it.paused && !it.completed }
                JobStatusFilter.Failed -> profileScopedJobs.filter { it.hasIssue }
                JobStatusFilter.Paused -> profileScopedJobs.filter { it.paused }
                JobStatusFilter.Completed -> profileScopedJobs.filter { it.completed }
                JobStatusFilter.Collectors -> profileScopedJobs.filter(::isCollector)
            }
            val q = searchQuery.trim()
            val matched = if (q.isEmpty()) {
                byStatus
            } else {
                byStatus.filter { job ->
                    job.displayName.contains(q, ignoreCase = true) ||
                        job.prompt.contains(q, ignoreCase = true) ||
                        job.script.orEmpty().contains(q, ignoreCase = true) ||
                        job.profile.orEmpty().contains(q, ignoreCase = true)
                }
            }
            return matched.sortedBy { it.sortRank() }
        }
}

private val CronJob.hasIssue: Boolean
    get() = problem != null || missedLastFire

private fun CronJob.sortRank(): Int = when {
    hasIssue -> 0
    isRunningNow -> 1
    !paused && !completed -> 2
    paused -> 3
    else -> 4
}

/** The job form's state outside its text fields, which live on the view model. */
data class JobEditor(
    /** Null for a new job. */
    val jobId: String? = null,
    /** Owning profile of an existing job being edited. */
    val jobProfile: String? = null,
    /** Target profile selected for a new job (null leaves it to the gateway's launch profile). */
    val profile: String? = null,
    /** True when executing a script directly without an agent session (`no_agent`). */
    val noAgent: Boolean = false,
    val deliver: String = LOCAL_DELIVERY.id,
    val failureDeliver: String = "",
    val catchUp: Boolean = false,
    /** Selected gateway-wide Inbox report mode when supported; null when unavailable. */
    val follow: Follow? = null,
    val initialFollow: Follow? = null,
    val saving: Boolean = false,
    val error: Said? = null,
) {
    val isNew: Boolean get() = jobId == null
}

/** The bot whose routines a page shows: its profile and the name it goes by. */
data class RoutineOwner(val profile: String, val label: String)

/** Saving only, the gateway's own fallback; its name here is English, and screens say it in the user's language. */
internal val LOCAL_DELIVERY = DeliveryTarget(id = "local", name = "Local (save only)")

/**
 * Automation (scheduled cron jobs) and their runs. A run is an ordinary session or a synthetic
 * `cron_output:` record (for `no_agent` script runs, failures, or pruned chats). Bound to a
 * [RoutineOwner], it scopes to that bot's routines for backward compatibility.
 */
class ScheduledViewModel(
    private val api: CronApi,
    private val connection: GatewayConnection,
    private val inboxApi: InboxApi? = null,
) : ViewModel(), ScheduledActions {

    val name = TextFieldState()
    val prompt = TextFieldState()
    val schedule = TextFieldState()
    val script = TextFieldState()
    val model = TextFieldState()
    val skills = TextFieldState()
    val repeat = TextFieldState()
    val timezone = TextFieldState()
    val graceMinutes = TextFieldState()

    /** The run last opened from the page, marked when it comes back (a desktop puts the page away for the run). */
    var lastOpenedRun by mutableStateOf<String?>(null)

    private val _state = MutableStateFlow(ScheduledUiState())
    val state: StateFlow<ScheduledUiState> = _state.asStateFlow()

    private var gateway: SavedGateway? = null
    private var runsJob: Job? = null
    private var outputJob: Job? = null
    private var metaJob: Job? = null
    private var pollJob: Job? = null
    private var visible = false

    /** Deferred navigation target queued when deep-linking before the first job list arrives. */
    private var pendingOpenTarget: Pair<String?, String>? = null

    /** The bot whose routines these are; null for every scheduled job. */
    private var owner: RoutineOwner? = null

    /** Counts the times the form opened or closed, so a save that outlives its form can tell. */
    private var editorGeneration = 0

    /** Counts delivery target requests so a slower profile's response cannot overwrite a newer selection. */
    private var targetsGeneration = 0

    init {
        observeServerChanges()
    }

    fun bind(gateway: SavedGateway, owner: RoutineOwner? = null) {
        if (this.gateway == gateway && this.owner == owner) return
        runsJob?.cancel()
        outputJob?.cancel()
        metaJob?.cancel()
        this.gateway = gateway
        this.owner = owner
        pendingOpenTarget = null
        editorGeneration++
        targetsGeneration++
        _state.value = ScheduledUiState()
        refresh()
    }

    /** Tracks foreground visibility so cross-profile stores (not covered by upstream `cron.changed`) stay fresh. */
    fun setVisible(visible: Boolean) {
        if (this.visible == visible) return
        this.visible = visible
        pollJob?.cancel()
        pollJob = null
        if (!visible) return
        pollJob = viewModelScope.launch {
            while (this@ScheduledViewModel.visible) {
                val running = _state.value.jobs.any { it.isRunningNow }
                delay(if (running) POLL_RUNNING_MS else POLL_IDLE_MS)
                if (!this@ScheduledViewModel.visible) break
                if (gateway != null && _state.value.editor == null) {
                    refresh()
                }
            }
        }
    }

    /** Deep-links into Automation, pre-filtering to [profile] and optionally opening [jobId]. */
    fun openTarget(profile: String?, jobId: String?) {
        val cleanProfile = profile?.takeIf { it.isNotBlank() }
        val cleanJob = jobId?.takeIf { it.isNotBlank() }
        if (cleanJob == null) {
            pendingOpenTarget = null
            _state.update {
                it.copy(
                    profileFilter = cleanProfile,
                    statusFilter = JobStatusFilter.All,
                    searchQuery = "",
                    editor = null,
                )
            }
            return
        }
        val current = _state.value.jobs
        val match = findJob(current, cleanJob, cleanProfile)
        if (match != null) {
            pendingOpenTarget = null
            _state.update {
                it.copy(
                    profileFilter = cleanProfile ?: it.profileFilter,
                    statusFilter = JobStatusFilter.All,
                    searchQuery = "",
                    editor = null,
                )
            }
            openJob(match.id, match.profile)
        } else {
            pendingOpenTarget = cleanProfile to cleanJob
            _state.update {
                it.copy(
                    profileFilter = cleanProfile,
                    statusFilter = JobStatusFilter.All,
                    searchQuery = "",
                    editor = null,
                )
            }
            if (gateway != null) refresh()
        }
    }

    /** Refetches the jobs, gateway follow settings/collectors, and the open job's runs. */
    override fun refresh() {
        val url = gateway?.gatewayUrl ?: return
        val owner = owner
        val currentGateway = gateway
        viewModelScope.launch {
            val result = api.jobs(url)
            if (this@ScheduledViewModel.owner != owner || this@ScheduledViewModel.gateway != currentGateway) return@launch
            var resolvedTarget: CronJob? = null
            _state.update { state ->
                when (result) {
                    is ApiResult.Success -> {
                        val list = result.value.filter { owner == null || it.isRoutineOf(owner.profile) }
                        val pending = pendingOpenTarget
                        if (pending != null) {
                            resolvedTarget = findJob(list, pending.second, pending.first)
                            pendingOpenTarget = null
                        }
                        state.copy(
                            jobs = list,
                            loading = false,
                            error = null,
                            openJobId = resolvedTarget?.id ?: state.openJobId,
                            openJobProfile = resolvedTarget?.let { it.profile ?: Routines.DEFAULT_PROFILE } ?: state.openJobProfile,
                        )
                    }
                    else -> state.copy(
                        loading = false,
                        error = result.errorMessage.takeIf { state.jobs.isEmpty() },
                        sessionExpired = result == ApiResult.SessionExpired,
                    )
                }
            }
            resolvedTarget?.let { target ->
                loadRuns(target.id, target.profile)
                loadDeliveryTargets(target.profile)
            }
        }
        loadFollowingAndCollectors()
        _state.value.openJob?.let { loadRuns(it.id, it.profile) }
            ?: _state.value.openJobId?.let { loadRuns(it, _state.value.openJobProfile) }
    }

    private fun loadFollowingAndCollectors() {
        val reader = inboxApi ?: return
        if (connection.state.value !is ConnectionState.Connected) return
        val currentGateway = gateway ?: return
        metaJob?.cancel()
        metaJob = viewModelScope.launch {
            val follow = runCatching { reader.gatewayCronFollowing() }.getOrNull()
            val channels = runCatching { reader.channelSessions() }.getOrNull()
            if (gateway != currentGateway) return@launch
            _state.update { state ->
                state.copy(
                    following = follow ?: state.following,
                    followingAvailable = if (follow != null) true else state.followingAvailable,
                    collectorJobIds = channels?.mapNotNull { it.cronJobId.takeIf(String::isNotBlank) }?.toSet()
                        ?: state.collectorJobIds,
                )
            }
        }
    }

    override fun setProfileFilter(profile: String?) = _state.update { it.copy(profileFilter = profile) }

    override fun setStatusFilter(filter: JobStatusFilter) = _state.update { it.copy(statusFilter = filter) }

    override fun setSearchQuery(query: String) = _state.update { it.copy(searchQuery = query) }

    override fun openJob(jobId: String) = openJob(jobId, profile = null)

    override fun openJob(jobId: String, profile: String?) {
        outputJob?.cancel()
        val match = findJob(_state.value.jobs, jobId, profile)
        val effectiveProfile = match?.profile ?: profile
        _state.update {
            it.copy(
                openJobId = jobId,
                openJobProfile = effectiveProfile?.takeIf(String::isNotBlank),
                runs = emptyList(),
                runsError = null,
                openOutput = null,
            )
        }
        loadRuns(jobId, effectiveProfile)
        loadDeliveryTargets(effectiveProfile)
    }

    override fun closeJob() {
        runsJob?.cancel()
        outputJob?.cancel()
        _state.update {
            it.copy(
                openJobId = null,
                openJobProfile = null,
                runs = emptyList(),
                runsLoading = false,
                runsError = null,
                openOutput = null,
            )
        }
    }

    override fun setJobFollow(job: CronJob, follow: Follow) {
        val reader = inboxApi ?: return
        if (!_state.value.followingAvailable) return
        if (_state.value.followingBusyKey == job.key) return
        val before = _state.value.following
        val optimistic = before.with(job.profile, job.id, follow)
        val currentGateway = gateway
        _state.update { it.copy(following = optimistic, followingBusyKey = job.key) }
        viewModelScope.launch {
            val saved = runCatching { reader.setGatewayJobFollow(job.profile, job.id, follow) }
            if (gateway != currentGateway) return@launch
            val updated = saved.getOrNull()
            if (updated != null) {
                _state.update {
                    it.copy(
                        following = updated,
                        followingBusyKey = null,
                        message = said(Res.string.sessions_job_inbox_saved),
                    )
                }
            } else {
                val detail = saved.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }
                _state.update {
                    it.copy(
                        following = before,
                        followingBusyKey = null,
                        message = said(Res.string.sessions_job_inbox_failed, detail = detail),
                    )
                }
            }
        }
    }

    override fun openRunOutput(job: CronJob, run: SessionSummary) {
        outputJob?.cancel()
        val (status, fallbackText) = formatCronOutputFallback(run)
        val initial = CronOutputRun(
            job = job,
            run = run,
            status = status,
            text = fallbackText,
            loading = inboxApi != null && run.cronOutputRunName != null,
        )
        _state.update { it.copy(openOutput = initial) }
        val runName = run.cronOutputRunName ?: return
        val reader = inboxApi ?: return
        val targetBot = job.profile ?: ProfilesApi.DEFAULT
        outputJob = viewModelScope.launch {
            val gw = runCatching { reader.gatewayCronRead(targetBot, job.id, runName, allowSilent = true) }.getOrNull()
            val full: InboxRun? = when (gw) {
                is GatewayCronReadResult.Found -> gw.run
                GatewayCronReadResult.Missing -> null
                GatewayCronReadResult.Unsupported, null -> runCatching {
                    reader.read(
                        InboxRun(
                            bot = targetBot,
                            job = job.id,
                            run = runName,
                            label = job.displayName,
                            at = (run.activityAt ?: 0.0).toLong(),
                        ),
                    )
                }.getOrNull()
            }
            _state.update { state ->
                val current = state.openOutput
                if (current == null || current.run.id != run.id) return@update state
                val body = full?.text?.takeIf { it.isNotBlank() } ?: current.text
                state.copy(openOutput = current.copy(text = body, loading = false, truncated = full?.truncated == true))
            }
        }
    }

    override fun closeRunOutput() {
        outputJob?.cancel()
        _state.update { it.copy(openOutput = null) }
    }

    override fun togglePaused() {
        val job = _state.value.openJob ?: return
        // Server's pause_job unconditionally flips state to "paused" even on completed jobs.
        if (job.completed) return
        act(if (job.paused) Res.string.sessions_job_resume_failed else Res.string.sessions_job_pause_failed) { url ->
            if (job.paused) api.resume(url, job.id, job.profile) else api.pause(url, job.id, job.profile)
        }
    }

    override fun runNow() {
        val url = gateway?.gatewayUrl ?: return
        val job = _state.value.openJob ?: return
        if (_state.value.busy) return
        val reader = inboxApi
        if (reader != null && connection.state.value is ConnectionState.Connected) {
            val currentGateway = gateway
            _state.update { it.copy(busy = true) }
            viewModelScope.launch {
                val asyncResult = runCatching { reader.triggerCronAsync(job.id, job.profile) }
                if (gateway != currentGateway) return@launch
                asyncResult.onSuccess { ack ->
                    if (ack != null) {
                        _state.update { it.copy(busy = false, message = said(Res.string.sessions_job_run_started)) }
                        refresh()
                        return@launch
                    }
                    // Gateway plugin lacks cron_trigger_async; fall back to synchronous REST trigger.
                    runSyncTrigger(url, job)
                }.onFailure { err ->
                    if (err is CronTriggerConflictException) {
                        _state.update {
                            it.copy(
                                busy = false,
                                message = said(Res.string.sessions_job_run_failed, detail = err.message),
                            )
                        }
                    } else {
                        _state.update {
                            it.copy(
                                busy = false,
                                message = said(Res.string.sessions_job_run_failed, detail = err.message),
                            )
                        }
                    }
                }
            }
            return
        }
        act(Res.string.sessions_job_run_failed, success = Res.string.sessions_job_run_started) { u ->
            api.trigger(u, job.id, job.profile)
        }
    }

    private suspend fun runSyncTrigger(url: GatewayUrl, job: CronJob) {
        val result = api.trigger(url, job.id, job.profile).withProfile(job.profile)
        _state.update { state ->
            when (result) {
                is ApiResult.Success -> state.copy(
                    busy = false,
                    jobs = state.jobs.replaceJob(result.value),
                    message = said(Res.string.sessions_job_run_started),
                )
                else -> state.copy(
                    busy = false,
                    message = said(Res.string.sessions_job_run_failed, detail = result.errorMessage),
                    sessionExpired = result == ApiResult.SessionExpired,
                )
            }
        }
        if (result is ApiResult.Success) loadRuns(job.id, job.profile)
    }

    override fun stopRun() {
        val url = gateway?.gatewayUrl ?: return
        val job = _state.value.openJob ?: return
        if (_state.value.busy) return
        val currentGateway = gateway
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            val result = api.cancel(url, job.id, job.profile)
            if (gateway != currentGateway) return@launch
            _state.update { state ->
                when (result) {
                    is ApiResult.Success -> state.copy(
                        busy = false,
                        message = said(if (result.value) Res.string.sessions_job_stopped else Res.string.sessions_job_stop_none),
                    )
                    else -> state.copy(
                        busy = false,
                        message = said(Res.string.sessions_job_stop_failed, detail = result.errorMessage),
                        sessionExpired = result == ApiResult.SessionExpired,
                    )
                }
            }
            if (result is ApiResult.Success) refresh()
        }
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    /** Clears the expiry flag once a screen has acted on it; the view model outlives the screen, so
     *  leaving it set would bounce the next mount after a fresh sign-in. */
    fun consumeSessionExpired() = _state.update { it.copy(sessionExpired = false) }

    override fun newJob() {
        name.setTextAndPlaceCursorAtEnd("")
        prompt.setTextAndPlaceCursorAtEnd("")
        schedule.setTextAndPlaceCursorAtEnd("")
        script.setTextAndPlaceCursorAtEnd("")
        model.setTextAndPlaceCursorAtEnd("")
        skills.setTextAndPlaceCursorAtEnd("")
        repeat.setTextAndPlaceCursorAtEnd("")
        timezone.setTextAndPlaceCursorAtEnd("")
        graceMinutes.setTextAndPlaceCursorAtEnd("")
        editorGeneration++
        val s = _state.value
        val defaultProfile = owner?.profile ?: s.shownProfileFilter ?: s.profileFilter
        val defaultFollow = if (s.followingAvailable) s.following.default else null
        _state.update {
            it.copy(
                editor = JobEditor(
                    profile = defaultProfile,
                    noAgent = false,
                    deliver = if (owner != null) Routines.BOT_CHAT_DELIVERY else LOCAL_DELIVERY.id,
                    failureDeliver = "",
                    catchUp = false,
                    follow = defaultFollow,
                    initialFollow = defaultFollow,
                ),
            )
        }
        opened = formNow()
        loadDeliveryTargets(defaultProfile)
    }

    override fun editJob() {
        val job = _state.value.openJob ?: return
        // A routine's tag isn't the user's to edit: it's put back on save.
        name.setTextAndPlaceCursorAtEnd(if (Routines.taggedBot(job.name) != null) job.routineTitle else job.name)
        prompt.setTextAndPlaceCursorAtEnd(job.prompt)
        schedule.setTextAndPlaceCursorAtEnd(job.editableSchedule)
        script.setTextAndPlaceCursorAtEnd(job.script.orEmpty())
        model.setTextAndPlaceCursorAtEnd(job.model.orEmpty())
        skills.setTextAndPlaceCursorAtEnd(job.skills.joinToString(", "))
        repeat.setTextAndPlaceCursorAtEnd(job.repeat?.times?.toString().orEmpty())
        timezone.setTextAndPlaceCursorAtEnd(job.timezone.orEmpty())
        graceMinutes.setTextAndPlaceCursorAtEnd(job.graceMinutes?.toString().orEmpty())
        editorGeneration++
        val s = _state.value
        val currentFollow = if (s.followingAvailable) s.followOf(job) else null
        _state.update {
            it.copy(
                editor = JobEditor(
                    jobId = job.id,
                    jobProfile = job.profile,
                    profile = job.profile,
                    noAgent = job.isScriptOnly,
                    deliver = job.deliver ?: LOCAL_DELIVERY.id,
                    failureDeliver = job.failureDeliver.orEmpty(),
                    catchUp = job.catchUp == true,
                    follow = currentFollow,
                    initialFollow = currentFollow,
                ),
            )
        }
        opened = formNow()
        loadDeliveryTargets(job.profile)
    }

    fun closeEditor() {
        editorGeneration++
        opened = null
        _state.update { it.copy(editor = null) }
    }

    /** What the form opened with; kept here, as the form outlives the page put away for a chat. */
    private var opened: List<String?>? = null

    private fun formNow(): List<String?> {
        val ed = _state.value.editor
        return listOf(
            prompt.text.toString(),
            schedule.text.toString(),
            name.text.toString(),
            script.text.toString(),
            model.text.toString(),
            skills.text.toString(),
            repeat.text.toString(),
            timezone.text.toString(),
            graceMinutes.text.toString(),
            ed?.deliver,
            ed?.failureDeliver,
            ed?.profile,
            ed?.noAgent?.toString(),
            ed?.catchUp?.toString(),
            ed?.follow?.wire,
        )
    }

    /** Whether the open form holds changes that leaving it would drop. */
    fun editorChanged(): Boolean = opened?.let { it != formNow() } ?: false

    fun setDeliver(target: String) =
        _state.update { state -> state.copy(editor = state.editor?.copy(deliver = target, error = null)) }

    fun setFailureDeliver(target: String) =
        _state.update { state -> state.copy(editor = state.editor?.copy(failureDeliver = target, error = null)) }

    fun setEditorProfile(profile: String?) {
        val clean = profile?.takeIf { it.isNotBlank() }
        _state.update { state -> state.copy(editor = state.editor?.copy(profile = clean, error = null)) }
        loadDeliveryTargets(clean)
    }

    fun setEditorNoAgent(noAgent: Boolean) =
        _state.update { state -> state.copy(editor = state.editor?.copy(noAgent = noAgent, error = null)) }

    fun setEditorCatchUp(catchUp: Boolean) =
        _state.update { state -> state.copy(editor = state.editor?.copy(catchUp = catchUp, error = null)) }

    fun setEditorFollow(follow: Follow) =
        _state.update { state -> state.copy(editor = state.editor?.copy(follow = follow, error = null)) }

    /** Creates the job, or sends an existing job only the fields that changed. */
    fun saveJob() {
        val url = gateway?.gatewayUrl ?: return
        val editor = _state.value.editor ?: return
        if (editor.saving) return
        val existing = editor.jobId?.let { id -> findJob(_state.value.jobs, id, editor.jobProfile) }
        val title = name.text.toString().trim()
        val promptTrimmed = prompt.text.toString().trim()
        val scheduleTrimmed = schedule.text.toString().trim()
        val scriptTrimmed = script.text.toString().trim()
        val modelTrimmed = model.text.toString().trim()
        val skillsList = skills.text.toString().split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val repeatRaw = repeat.text.toString().trim()
        val repeatVal = repeatRaw.takeIf { it.isNotEmpty() }?.toIntOrNull()
        val tzTrimmed = timezone.text.toString().trim()
        val graceRaw = graceMinutes.text.toString().trim()
        val graceVal = graceRaw.takeIf { it.isNotEmpty() }?.toIntOrNull()
        val failureDeliverTrimmed = editor.failureDeliver.trim()

        // Whose routine it is, when it's one: kept from the job, or this page's bot for a new one.
        val routineOf = existing?.let { Routines.taggedBot(it.name) } ?: owner?.profile?.takeIf { existing == null }
        val formattedName = if (routineOf != null && title.isNotEmpty()) Routines.name(routineOf, title) else title
        val effectivePrompt = if (editor.noAgent) "" else promptTrimmed

        val problem = when {
            // Removed elsewhere while the form was open; saving would quietly create it again.
            editor.jobId != null && existing == null -> said(Res.string.sessions_job_gone)
            routineOf != null && title.isEmpty() -> said(Res.string.sessions_job_needs_name)
            editor.noAgent && scriptTrimmed.isEmpty() -> said(Res.string.sessions_job_needs_script)
            !editor.noAgent && promptTrimmed.isEmpty() -> said(Res.string.sessions_job_needs_prompt)
            scheduleTrimmed.isEmpty() && (existing == null || existing.editableSchedule.isNotEmpty()) -> said(Res.string.sessions_job_needs_schedule)
            repeatRaw.isNotEmpty() && (repeatVal == null || repeatVal <= 0) -> said(Res.string.sessions_job_invalid_repeat)
            graceRaw.isNotEmpty() && (graceVal == null || graceVal < 0) -> said(Res.string.sessions_job_invalid_grace)
            else -> null
        }
        if (problem != null) {
            _state.update { it.copy(editor = editor.copy(error = problem)) }
            return
        }
        val draft = CronJobDraft(
            name = formattedName,
            prompt = effectivePrompt,
            schedule = scheduleTrimmed,
            deliver = editor.deliver,
            script = scriptTrimmed.takeIf { it.isNotEmpty() },
            noAgent = if (editor.noAgent) true else null,
            model = modelTrimmed.takeIf { it.isNotEmpty() },
            skills = skillsList.takeIf { it.isNotEmpty() },
            repeat = repeatVal,
            timezone = tzTrimmed.takeIf { it.isNotEmpty() },
            graceMinutes = graceVal,
            catchUp = if (editor.catchUp) true else null,
        )
        val createProfile = owner?.profile ?: editor.profile?.takeIf { it.isNotBlank() }
        _state.update { it.copy(editor = editor.copy(saving = true, error = null)) }
        val savedTo = gateway
        val generation = editorGeneration
        val owner = owner
        viewModelScope.launch {
            var result = if (existing == null) {
                api.create(url, draft, profile = createProfile).withProfile(createProfile)
            } else {
                val changes = buildMap<String, JsonElement> {
                    if (formattedName != existing.name) put("name", JsonPrimitive(formattedName))
                    if (editor.noAgent != existing.noAgent) put("no_agent", JsonPrimitive(editor.noAgent))
                    if (scriptTrimmed != existing.script.orEmpty().trim()) {
                        put("script", if (scriptTrimmed.isEmpty()) JsonNull else JsonPrimitive(scriptTrimmed))
                    }
                    if (effectivePrompt != existing.prompt.trim()) put("prompt", JsonPrimitive(effectivePrompt))
                    if (scheduleTrimmed.isNotEmpty() && scheduleTrimmed != existing.editableSchedule) {
                        put("schedule", JsonPrimitive(scheduleTrimmed))
                    }
                    if (editor.deliver != (existing.deliver ?: LOCAL_DELIVERY.id)) put("deliver", JsonPrimitive(editor.deliver))
                    if (failureDeliverTrimmed != existing.failureDeliver.orEmpty().trim()) {
                        put("failure_deliver", if (failureDeliverTrimmed.isEmpty()) JsonNull else JsonPrimitive(failureDeliverTrimmed))
                    }
                    if (modelTrimmed != existing.model.orEmpty().trim()) {
                        put("model", if (modelTrimmed.isEmpty()) JsonNull else JsonPrimitive(modelTrimmed))
                    }
                    if (skillsList != existing.skills) put("skills", JsonArray(skillsList.map(::JsonPrimitive)))
                    if (repeatVal != existing.repeat?.times) put("repeat", repeatVal?.let(::JsonPrimitive) ?: JsonNull)
                    if (tzTrimmed != existing.timezone.orEmpty().trim()) {
                        put("timezone", if (tzTrimmed.isEmpty()) JsonNull else JsonPrimitive(tzTrimmed))
                    }
                    if (graceVal != existing.graceMinutes) put("grace_minutes", graceVal?.let(::JsonPrimitive) ?: JsonNull)
                    if (editor.catchUp != (existing.catchUp == true)) put("catch_up", JsonPrimitive(editor.catchUp))
                }
                if (changes.isEmpty()) {
                    ApiResult.Success(existing)
                } else {
                    api.updateFields(url, existing.id, changes, existing.profile).withProfile(existing.profile)
                }
            }
            // POST /api/cron/jobs schema has no failure_deliver field; apply via follow-up PUT when set on create.
            if (existing == null && failureDeliverTrimmed.isNotEmpty() && result is ApiResult.Success) {
                val createdJob = result.value
                val followUp = api.updateFields(
                    url,
                    createdJob.id,
                    mapOf("failure_deliver" to JsonPrimitive(failureDeliverTrimmed)),
                    createdJob.profile ?: createProfile,
                ).withProfile(createdJob.profile ?: createProfile)
                if (followUp is ApiResult.Success) result = followUp
            }
            // Signed in to a different gateway since; this result belongs to the old one.
            if (gateway != savedTo) return@launch
            // Persist Inbox report mode change when requested and gateway sync is available.
            val desiredFollow = editor.follow
            var updatedFollowing: Following? = null
            if (result is ApiResult.Success && desiredFollow != null && desiredFollow != editor.initialFollow && _state.value.followingAvailable) {
                val savedJob = result.value
                updatedFollowing = runCatching {
                    inboxApi?.setGatewayJobFollow(savedJob.profile ?: createProfile, savedJob.id, desiredFollow)
                }.getOrNull()
            }
            if (gateway != savedTo) return@launch
            // The form was closed or reopened while saving: report the outcome, but leave the page alone.
            val formOpen = generation == editorGeneration
            _state.update { state ->
                when (val r = result) {
                    is ApiResult.Success -> {
                        val saved = r.value
                        val jobs = state.jobs.replaceOrPrepend(saved)
                        val message = said(
                            when {
                                owner != null && existing == null -> Res.string.sessions_routine_scheduled
                                owner != null -> Res.string.sessions_routine_saved
                                existing == null -> Res.string.sessions_job_scheduled
                                else -> Res.string.sessions_job_saved
                            },
                        )
                        val nextFollowing = updatedFollowing ?: state.following
                        if (formOpen) {
                            val sameOpen = state.openJob?.key == saved.key
                            state.copy(
                                editor = null,
                                jobs = jobs,
                                openJobId = saved.id,
                                openJobProfile = saved.profile ?: Routines.DEFAULT_PROFILE,
                                runs = if (sameOpen) state.runs else emptyList(),
                                following = nextFollowing,
                                message = message,
                            )
                        } else {
                            state.copy(jobs = jobs, following = nextFollowing, message = message)
                        }
                    }
                    else -> if (formOpen) {
                        state.copy(
                            editor = state.editor?.copy(saving = false, error = r.errorMessage.verbatim()),
                            sessionExpired = r == ApiResult.SessionExpired,
                        )
                    } else {
                        state.copy(
                            message = said(Res.string.sessions_job_save_failed, detail = r.errorMessage),
                            sessionExpired = r == ApiResult.SessionExpired,
                        )
                    }
                }
            }
            if (formOpen) {
                (result as? ApiResult.Success)?.value?.let { saved ->
                    if (existing == null) loadRuns(saved.id, saved.profile)
                }
            }
        }
    }

    override fun askDelete() = _state.update { it.copy(confirmingDelete = it.openJob != null) }

    override fun cancelDelete() = _state.update { it.copy(confirmingDelete = false) }

    override fun deleteJob() {
        val url = gateway?.gatewayUrl ?: return
        val job = _state.value.openJob ?: return
        _state.update { it.copy(confirmingDelete = false, busy = true) }
        viewModelScope.launch {
            val result = api.delete(url, job.id, job.profile)
            _state.update { state ->
                when (result) {
                    is ApiResult.Success -> state.copy(
                        busy = false,
                        jobs = state.jobs.filterNot { it.key == job.key },
                        openJobId = null,
                        openJobProfile = null,
                        runs = emptyList(),
                        message = said(if (owner != null) Res.string.sessions_routine_deleted else Res.string.sessions_job_deleted),
                    )
                    else -> state.copy(
                        busy = false,
                        message = said(Res.string.sessions_job_delete_failed, detail = result.errorMessage),
                        sessionExpired = result == ApiResult.SessionExpired,
                    )
                }
            }
        }
    }

    /**
     * Places the job's replies can go for [targetProfile]; on failure the form still offers local delivery.
     */
    private fun loadDeliveryTargets(targetProfile: String? = owner?.profile) {
        val url = gateway?.gatewayUrl ?: return
        val owner = owner
        val resolvedProfile = targetProfile ?: owner?.profile
        val reqGen = ++targetsGeneration
        val currentGateway = gateway
        val botChat = owner?.let { DeliveryTarget(id = Routines.BOT_CHAT_DELIVERY, name = it.label) }
        _state.update {
            it.copy(deliveryTargets = listOfNotNull(botChat) + it.deliveryTargets.filterNot { t -> t.id == Routines.BOT_CHAT_DELIVERY })
        }
        viewModelScope.launch {
            val result = api.deliveryTargets(url, resolvedProfile)
            if (gateway != currentGateway || reqGen != targetsGeneration) return@launch
            if (result is ApiResult.Success && result.value.isNotEmpty()) {
                val others = result.value.filterNot {
                    owner != null && it.id.equals("${Routines.BOT_CHAT_DELIVERY}:${owner.profile}", ignoreCase = true)
                }
                _state.update { it.copy(deliveryTargets = listOfNotNull(botChat) + others) }
            }
        }
    }

    /** Calls a job action and swaps in the job record the server returns. */
    private fun act(failure: StringResource, success: StringResource? = null, call: suspend (GatewayUrl) -> ApiResult<CronJob>) {
        val url = gateway?.gatewayUrl ?: return
        if (_state.value.busy) return
        val before = _state.value.openJob
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            val result = call(url).withProfile(before?.profile)
            _state.update { state ->
                when (result) {
                    is ApiResult.Success -> state.copy(
                        busy = false,
                        jobs = state.jobs.replaceJob(result.value),
                        message = success?.let { said(it) },
                    )
                    else -> state.copy(
                        busy = false,
                        message = said(failure, detail = result.errorMessage),
                        sessionExpired = result == ApiResult.SessionExpired,
                    )
                }
            }
            if (result is ApiResult.Success) {
                val open = _state.value.openJob
                if (open != null) loadRuns(open.id, open.profile)
            }
        }
    }

    private fun loadRuns(jobId: String, profileHint: String? = null) {
        val url = gateway?.gatewayUrl ?: return
        val profile = profileHint ?: findJob(_state.value.jobs, jobId, _state.value.openJobProfile)?.profile
        val targetKey = "${profile ?: Routines.DEFAULT_PROFILE}/$jobId"
        runsJob?.cancel()
        _state.update { it.copy(runsLoading = it.runs.isEmpty()) }
        runsJob = viewModelScope.launch {
            val result = api.runs(url, jobId, profile = profile)
            _state.update { state ->
                val openKey = state.openJob?.key ?: state.openJobId?.let { "${state.openJobProfile ?: Routines.DEFAULT_PROFILE}/$it" }
                if (openKey != targetKey && state.openJobId != jobId) return@update state
                when (result) {
                    is ApiResult.Success -> state.copy(
                        runs = result.value.map { run -> if (run.profile == null && profile != null) run.copy(profile = profile) else run },
                        runsLoading = false,
                        runsError = null,
                    )
                    else -> state.copy(
                        runsLoading = false,
                        runsError = result.errorMessage.takeIf { state.runs.isEmpty() },
                        sessionExpired = result == ApiResult.SessionExpired,
                    )
                }
            }
        }
    }

    /**
     * A finished run shows up as a changed session, and a job added, edited or removed on the default
     * profile emits `cron.changed`; refetch so the list and runs stay current.
     */
    @OptIn(FlowPreview::class)
    private fun observeServerChanges() {
        viewModelScope.launch {
            connection.events
                .filter { it.type == "sessions.changed" || it.type == "cron.changed" }
                .debounce(1_000)
                .collect { refresh() }
        }
    }

    companion object {
        private const val POLL_IDLE_MS = 15_000L
        private const val POLL_RUNNING_MS = 4_000L
    }
}

private fun findJob(jobs: List<CronJob>, id: String, profile: String?): CronJob? {
    val clean = profile?.takeIf { it.isNotBlank() }
    if (clean != null) {
        jobs.firstOrNull { it.id == id && (it.profile ?: Routines.DEFAULT_PROFILE) == clean }?.let { return it }
    }
    return jobs.firstOrNull { it.id == id }
}

private fun List<CronJob>.replaceJob(updated: CronJob): List<CronJob> =
    map { if (it.key == updated.key) updated else it }

private fun List<CronJob>.replaceOrPrepend(saved: CronJob): List<CronJob> =
    if (any { it.key == saved.key }) map { if (it.key == saved.key) saved else it } else listOf(saved) + this

internal fun formatCronOutputFallback(run: SessionSummary): Pair<String?, String> {
    val rawTitle = run.title?.trim().orEmpty()
    val statusPrefix = rawTitle.substringBefore(" · ", missingDelimiterValue = "").trim()
        .takeIf { it.isNotEmpty() && it.all { ch -> ch.isUpperCase() || ch == ' ' || ch == '_' } }
    val remainder = if (statusPrefix != null) rawTitle.substringAfter(" · ").trim() else rawTitle
    val body = run.preview?.takeIf { it.isNotBlank() }?.trim() ?: remainder
    val normalized = body
        .replace(Regex("""\s+(?=\*\*(?:Job ID|Run Time|Mode|Status):\*\*)"""), "\n")
        .replace(" --- ", "\n\n---\n\n")
        .trim()
    return statusPrefix to normalized
}

/**
 * Only the cross-profile list tags a job with its profile; a job sent back from a create or an action
 * isn't, so it keeps the profile it's known to be in, or a routine would drop out of its bot's list.
 */
private fun ApiResult<CronJob>.withProfile(profile: String?): ApiResult<CronJob> =
    if (this is ApiResult.Success && value.profile == null && profile != null) ApiResult.Success(value.copy(profile = profile)) else this
