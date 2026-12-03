package com.scolevia.app

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.io.File
import java.io.IOException
import java.util.UUID

data class Session(val role: Role, val demo: Boolean, val learners: List<Learner>, val accountKey: String)

data class SchoolSync(val batch: Long, val section: Section, val learnerName: String?)

data class SchoolState(
    val session: Session? = null,
    val learner: Learner? = null,
    val section: Section = Section.Home,
    val period: String? = null,
    val scheduleDate: LocalDate = LocalDate.now(),
    val busy: Boolean = false,
    val error: String? = null,
    val content: SchoolContent? = null,
    val overview: List<LearnerOverview>? = null,
    val avatarColors: Map<String, Int> = emptyMap(),
    val sync: SchoolSync? = null,
    val loadingContent: Boolean = false,
    val offline: Boolean = false,
    val offlineAvailable: Boolean = false,
    val restoring: Boolean = false,
    val reconnecting: Boolean = false,
    val savedLoginAvailable: Boolean = false,
    val loginPinRequired: Boolean = false,
    val loginNotice: String? = null,
)

class SchoolViewModel(private val application: Application) : AndroidViewModel(application) {
    private val connector: SchoolConnector = PronoteConnector()
    private val avatarSettings = application.getSharedPreferences("avatars", 0)
    private val homeworkSettings = application.getSharedPreferences("homework", 0)
    private val cache = SchoolCache(application)
    private val loginStore = PronoteLoginStore(application)
    private val mutableState = MutableStateFlow(SchoolState(busy = true, restoring = true))
    val state = mutableState.asStateFlow()
    private var snapshot: SchoolSnapshot? = null
    private var rememberedLogin: RememberedPronoteLogin? = null
    private var resumeJob: Job? = null
    private var lastResumeAt: Long? = null
    private var connected = false
    private var avatarFilter: Learner? = null
    private val pending = linkedSetOf<SchoolQuery>()
    private val failures = mutableMapOf<SchoolQuery, String>()
    private val refreshedWeeks = mutableSetOf<SchoolQuery>()
    private var activeQuery: SchoolQuery? = null
    private var syncJob: Job? = null
    private var syncBatch = 0L
    private var lastRefreshAt: Long? = null

    init {
        viewModelScope.launch {
            val (cached, login) = withContext(Dispatchers.IO) { cache.read() to loginStore.read() }
            rememberedLogin = login
            snapshot = cached?.takeIf {
                it.session.learners.isNotEmpty() && (login == null || login.accountKey == it.session.accountKey)
            }
            if (snapshot != null || login == null) showSavedData()
            if (login != null) resumeSavedLogin()
        }
    }

    fun demo(role: Role) = connect(role, demo = true) { connector.demo(role) }

    fun signIn(role: Role, url: String, username: String, password: String, accountPin: String, rememberLogin: Boolean) =
        connect(role, demo = Uri.parse(url.trim()).host.equals("demo.index-education.net", ignoreCase = true),
            rememberLogin = rememberLogin) {
            connector.signIn(role, url, username, password, accountPin)
        }

    fun pair(role: Role, qr: String, pin: String, accountPin: String, rememberLogin: Boolean) =
        connect(role, rememberLogin = rememberLogin) {
            val preferences = application.getSharedPreferences("device", 0)
            val deviceId = preferences.getString("id", null) ?: UUID.randomUUID().toString().also {
                preferences.edit().putString("id", it).apply()
            }
            connector.pair(role, qr, pin, accountPin, deviceId)
        }

    fun show(section: Section, learner: Learner? = null, period: String? = null, scheduleDate: LocalDate? = null) {
        val current = mutableState.value
        if (current.busy || current.session == null) return
        val date = scheduleDate ?: if (current.section == Section.Schedule) current.scheduleDate else LocalDate.now()
        val filter = if (section == Section.Home) avatarFilter else learner ?: current.learner
        changeView(current.copy(learner = filter, section = section, period = period, scheduleDate = date))
    }

    fun selectScheduleDate(date: LocalDate) {
        val current = mutableState.value
        if (current.busy || current.section != Section.Schedule || current.scheduleDate == date) return
        changeView(current.copy(scheduleDate = date))
    }

    fun toggleLearner(learner: Learner) {
        val current = mutableState.value
        if (current.busy || (current.session?.learners?.size ?: 0) <= 1) return
        val target = learner.takeUnless { current.learner?.id == it.id }
        avatarFilter = target
        changeView(current.copy(learner = target))
    }

    fun setAvatarColor(learner: Learner, color: Int) {
        if (learner.photo != null) return
        avatarSettings.edit().putInt(learner.avatarKey, color).apply()
        val current = mutableState.value
        mutableState.value = current.copy(avatarColors = current.avatarColors + (learner.avatarKey to color))
    }

    fun refresh() {
        val current = mutableState.value
        if (current.busy || current.session == null) return
        if (!connected) {
            reconnect()
            return
        }
        lastRefreshAt = SystemClock.elapsedRealtime()
        val today = LocalDate.now().schoolWeekStart()
        failures.keys.removeAll { it.section == Section.Schedule && it.week?.isAfter(today) == true }
        refreshedWeeks.removeAll { it.week?.isAfter(today) == true }
        val all = listOf(Section.Schedule, Section.Grades, Section.Homework).flatMap { section ->
            current.session.learners.map { child ->
                SchoolQuery(section, child.id, week = today.takeIf { section == Section.Schedule })
            }
        }
        enqueue(visibleQueries(current) + all)
    }

    fun checkUpcomingSchedule(now: LocalDateTime) {
        val queries = upcomingScheduleQueries(now)
        if (queries.isNotEmpty()) enqueue(queries)
    }

    fun refreshIfStale() {
        if (!connected && rememberedLogin != null && mutableState.value.session != null && !mutableState.value.loginPinRequired &&
            lastResumeAt?.let { SystemClock.elapsedRealtime() - it >= ForegroundRefreshInterval } == true
        ) {
            resumeSavedLogin()
        }
        val last = lastRefreshAt ?: return
        if (connected && syncJob == null && SystemClock.elapsedRealtime() - last >= ForegroundRefreshInterval) refresh()
    }

    fun setHomeworkDone(entry: AgendaEntry, done: Boolean) {
        val current = mutableState.value
        val content = current.content as? SchoolContent.Agenda ?: return
        if (entry.completionKey.isBlank() || content.items.none { it.completionKey == entry.completionKey }) return
        homeworkSettings.edit().putBoolean(entry.completionKey, done).apply()
        publish()
    }

    suspend fun downloadHomework(resource: HomeworkResource): File = withContext(Dispatchers.IO) {
        val cache = File(application.cacheDir, "homework")
        val expiry = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        cache.listFiles()?.filter { it.lastModified() < expiry }?.forEach { dir ->
            dir.listFiles()?.forEach(File::delete)
            dir.delete()
        }
        val folder = File(cache, UUID.randomUUID().toString())
        check(folder.mkdirs())
        val name = resource.name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().take(140)
            .takeUnless { it.isBlank() || it == "." || it == ".." } ?: "document"
        val file = File(folder, name)
        try {
            connector.downloadHomework(resource, file)
            file
        } catch (failure: Exception) {
            file.delete()
            folder.delete()
            throw failure
        }
    }

    fun clearError() {
        if (!mutableState.value.busy) mutableState.value = mutableState.value.copy(error = null)
    }

    fun showSavedData() {
        val saved = snapshot
        mutableState.value = if (saved == null) SchoolState() else sessionState(saved.session)
        publish()
    }

    fun reconnect() {
        if (connected || mutableState.value.busy) return
        if (rememberedLogin != null) {
            resumeSavedLogin()
        } else {
            mutableState.value = SchoolState(offlineAvailable = snapshot != null)
        }
    }

    fun disconnect() {
        if (mutableState.value.busy) return
        val syncing = syncJob
        val resuming = resumeJob
        connected = false
        pending.clear()
        mutableState.value = SchoolState(busy = true)
        viewModelScope.launch {
            syncing?.cancelAndJoin()
            resuming?.cancelAndJoin()
            connector.disconnect()
            withContext(Dispatchers.IO) {
                runCatching { loginStore.clear() }
                cache.clear()
            }
            rememberedLogin = null
            snapshot = null
            failures.clear()
            refreshedWeeks.clear()
            mutableState.value = SchoolState()
        }
    }

    private fun connect(
        role: Role, demo: Boolean = false, rememberLogin: Boolean = true, logIn: suspend () -> SchoolAccount,
    ) {
        val current = mutableState.value
        if (current.busy) return
        mutableState.value = current.copy(busy = true, error = null)
        viewModelScope.launch(block = {
            try {
                val account = logIn()
                if (account.learners.isEmpty()) throw ConnectionIssue("child")
                val login = account.login?.takeIf { rememberLogin }?.let { RememberedPronoteLogin(account.key, demo, it) }
                val savedLogin = persistLogin(login)
                val notice = when {
                    !savedLogin -> "La connexion n’a pas pu être enregistrée sur ce téléphone."
                    rememberLogin && login == null -> "PRONOTE n’a pas fourni de jeton de reconnexion pour ce compte."
                    else -> null
                }
                finishConnection(account, role, demo, notice)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (issue: ConnectionIssue) {
                mutableState.value = current.copy(error = issue.code)
            } catch (_: Exception) {
                mutableState.value = current.copy(error = "unavailable")
            }
        })
    }

    fun resumeWithPin(pin: String) {
        if (mutableState.value.loginPinRequired && pin.isNotBlank()) resumeSavedLogin(pin)
    }

    private fun resumeSavedLogin(accountPin: String = "") {
        val saved = rememberedLogin ?: return
        if (resumeJob != null || connected) return
        lastResumeAt = SystemClock.elapsedRealtime()
        val current = mutableState.value
        val opening = current.session == null
        mutableState.value = current.copy(reconnecting = true, restoring = opening, busy = opening,
            loginPinRequired = false, loginNotice = null)
        resumeJob = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                val account = connector.resume(saved, accountPin)
                val renewed = account.login?.let { RememberedPronoteLogin(saved.accountKey, saved.demo, it) } ?: saved
                val persisted = persistLogin(renewed)
                finishConnection(account, saved.login.role, saved.demo,
                    if (persisted) null else "La connexion n’a pas pu être enregistrée sur ce téléphone.",
                    preserveView = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (issue: ConnectionIssue) {
                if (issue.code == "credentials" || issue.code == "expired") persistLogin(null)
                resumeFailed(issue.code)
            } catch (_: Exception) {
                resumeFailed("unavailable")
            } finally {
                resumeJob = null
            }
        }
        resumeJob?.start()
    }

    private fun resumeFailed(code: String) {
        val current = mutableState.value
        mutableState.value = current.copy(
            busy = false, restoring = false, reconnecting = false,
            savedLoginAvailable = rememberedLogin != null,
            loginPinRequired = code == "mfa",
            error = code.takeIf { current.session == null },
            loginNotice = when {
                current.session == null -> null
                code == "mfa" -> "PRONOTE demande le PIN du compte."
                rememberedLogin == null -> "La connexion PRONOTE doit être renouvelée."
                else -> "Reconnexion PRONOTE indisponible pour le moment."
            },
        )
    }

    private suspend fun persistLogin(login: RememberedPronoteLogin?): Boolean {
        val previous = rememberedLogin
        val success = withContext(Dispatchers.IO) {
            runCatching {
                if (login == null || previous?.accountKey != login.accountKey) loginStore.clear()
                if (login != null) loginStore.write(login)
            }.isSuccess
        }
        rememberedLogin = login
        return success
    }

    private suspend fun finishConnection(
        account: SchoolAccount, role: Role, demo: Boolean, notice: String?, preserveView: Boolean = false,
    ) {
        val session = Session(role, demo, account.learners, account.key)
        val previous = snapshot?.takeIf { it.session.accountKey == account.key }
        val childIds = account.learners.map(Learner::id).toSet()
        val saved = SchoolSnapshot(session, previous?.results.orEmpty().filterKeys { it.childId in childIds })
        snapshot = saved
        failures.clear()
        refreshedWeeks.clear()
        save(saved, replaceAccount = previous == null)
        connected = true
        val current = mutableState.value
        val previousFilter = avatarFilter
        val fresh = sessionState(session)
        mutableState.value = if (preserveView && current.session?.accountKey == account.key) {
            avatarFilter = session.learners.singleOrNull() ?: session.learners.firstOrNull { it.id == previousFilter?.id }
            fresh.copy(section = current.section, period = current.period, scheduleDate = current.scheduleDate,
                learner = session.learners.singleOrNull() ?: session.learners.firstOrNull { it.id == current.learner?.id },
                loginNotice = notice)
        } else fresh.copy(loginNotice = notice)
        refresh()
    }

    private fun sessionState(session: Session): SchoolState {
        val colors = session.learners.mapIndexed { index, learner ->
            learner.avatarKey to avatarSettings.getInt(learner.avatarKey, index)
        }.toMap()
        avatarFilter = session.learners.singleOrNull()
        return SchoolState(session, avatarFilter, avatarColors = colors, offline = !connected,
            savedLoginAvailable = rememberedLogin != null)
    }

    private fun changeView(next: SchoolState) {
        mutableState.value = next
        val missing = visibleQueries(next).filter {
            findResult(it) == null || it.section == Section.Schedule && it !in refreshedWeeks
        }
        if (connected && missing.isNotEmpty()) enqueue(missing) else publish()
    }

    private fun visibleQueries(current: SchoolState): List<SchoolQuery> {
        val learners = current.learner?.let(::listOf) ?: current.session?.learners.orEmpty()
        return when (current.section) {
            Section.Home -> emptyList()
            Section.Grades -> learners.map { SchoolQuery(Section.Grades, it.id, period = current.period) }
            Section.Homework -> learners.map { SchoolQuery(Section.Homework, it.id) }
            Section.Schedule -> learners.map {
                SchoolQuery(Section.Schedule, it.id, week = current.scheduleDate.schoolWeekStart())
            }
        }
    }

    private fun enqueue(queries: List<SchoolQuery>) {
        val prioritized = queries.distinct().filter { it != activeQuery }
        prioritized.forEach(failures::remove)
        val rest = pending.filterNot { it in prioritized }
        pending.clear()
        pending.addAll(prioritized + rest)
        publish()
        if (syncJob == null && pending.isNotEmpty()) {
            syncJob = viewModelScope.launch(start = CoroutineStart.LAZY) { synchronize(++syncBatch) }
            syncJob?.start()
        }
    }

    private suspend fun synchronize(batch: Long) {
        try {
            while (pending.isNotEmpty() && connected) {
                val query = pending.first()
                pending.remove(query)
                activeQuery = query
                val saved = snapshot ?: break
                val learnerName = saved.session.learners.firstOrNull { it.id == query.childId }?.firstName
                    ?.takeIf { saved.session.learners.size > 1 }
                publish(SchoolSync(batch, query.section, learnerName))
                try {
                    val content = connector.read(query.section, query.childId, query.period, query.week)
                    if (query.section == Section.Schedule) refreshedWeeks.add(query)
                    val updated = saved.results.toMutableMap().apply {
                        if (content is SchoolContent.Grades && content.selected != null) {
                            // Keep the default and named views of the same term in sync.
                            replaceAll { stored, value ->
                                if (stored.section == Section.Grades && stored.childId == query.childId &&
                                    (value as? SchoolContent.Grades)?.selected == content.selected
                                ) content else value
                            }
                        }
                        put(query, content)
                    }
                    val bounded = if (query.section == Section.Schedule) {
                        val weeks = updated.keys.filter { it.section == Section.Schedule && it.childId == query.childId }
                        val evicted = weeks.filterNot { it == query }.dropLast(7).toSet()
                        updated - evicted
                    } else updated
                    val next = saved.copy(results = bounded)
                    snapshot = next
                    if (content is SchoolContent.Schedule) pending.addAll(upcomingScheduleQueries(LocalDateTime.now()))
                    publish()
                    save(next)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (issue: ConnectionIssue) {
                    failures[query] = issue.code
                    if (issue.code == "network" || issue.code == "expired") {
                        if (issue.code == "expired") connected = false
                        pending.forEach { failures[it] = issue.code }
                        pending.clear()
                    }
                } catch (_: Exception) {
                    failures[query] = "unavailable"
                }
                activeQuery = null
            }
        } finally {
            activeQuery = null
            syncJob = null
            publish(sync = null)
        }
    }

    private suspend fun save(saved: SchoolSnapshot, replaceAccount: Boolean = false) = withContext(Dispatchers.IO) {
        try {
            if (replaceAccount) cache.clear()
            cache.write(saved)
        } catch (_: IOException) {
            // The result remains available in memory if storage is temporarily unavailable.
        }
    }

    private fun findResult(query: SchoolQuery): SchoolContent? {
        val results = snapshot?.results ?: return null
        results[query]?.let { return it }
        if (query.section != Section.Grades || query.period == null) return null
        val defaults = results[query.copy(period = null)] as? SchoolContent.Grades ?: return null
        return defaults.takeIf { data ->
            data.periods.any { it.id == data.selected && (it.id == query.period || it.name == query.period) }
        }
    }

    private fun scheduleWindow(childId: String, from: LocalDate): List<SchoolQuery> {
        val monday = from.schoolWeekStart()
        return (0L until UpcomingScheduleWeeks).map { offset ->
            SchoolQuery(Section.Schedule, childId, week = monday.plusWeeks(offset))
        }
    }

    private fun upcomingScheduleQueries(now: LocalDateTime): List<SchoolQuery> {
        val current = mutableState.value
        if (!connected || current.session == null || current.section != Section.Home) return emptyList()
        val today = now.toLocalDate()
        return current.session.learners.mapNotNull { child ->
            // Advance week by week so an unchecked week never counts as a holiday.
            val next = scheduleWindow(child.id, today).firstOrNull { query ->
                val data = findResult(query) as? SchoolContent.Schedule
                data == null || data.lessons.any { !it.cancelled && it.isUpcomingAt(now) }
            } ?: return@mapNotNull null
            next.takeIf {
                it != activeQuery && it !in pending && it !in failures &&
                    (findResult(it) == null || it.week != today.schoolWeekStart() && it !in refreshedWeeks)
            }
        }
    }

    private fun publish(sync: SchoolSync? = mutableState.value.sync) {
        val current = mutableState.value
        val session = current.session ?: return
        val queries = visibleQueries(current)
        val learners = current.learner?.let(::listOf) ?: session.learners
        val results = queries.mapNotNull { query ->
            findResult(query)?.let { data -> learners.first { it.id == query.childId } to data }
        }
        val content = if (results.isEmpty()) null else when (current.section) {
            Section.Grades -> if (learners.size == 1) results.single().second else
                SchoolContent.FamilyGrades(results.map { (child, data) -> child to data as SchoolContent.Grades })
            Section.Homework -> {
                val agendas = results.map { (child, data) -> child to data as SchoolContent.Agenda }
                SchoolContent.Agenda(
                    agendas.flatMap { (child, agenda) ->
                        prepareHomework(agenda.items, child).map { if (learners.size == 1) it else it.copy(learner = child) }
                    }.sortedBy(AgendaEntry::date),
                    agendas.filter { it.second.journal != null }.takeIf { it.isNotEmpty() }?.flatMap { (child, agenda) ->
                        agenda.journal.orEmpty().map { if (learners.size == 1) it else it.copy(learner = child) }
                    },
                    agendas.filter { it.second.resources != null }.takeIf { it.isNotEmpty() }?.flatMap { (child, agenda) ->
                        agenda.resources.orEmpty().map { if (learners.size == 1) it else it.copy(learner = child) }
                    },
                )
            }
            Section.Schedule -> SchoolContent.Schedule(current.scheduleDate.schoolWeekStart(), results.flatMap { (child, data) ->
                (data as SchoolContent.Schedule).lessons.map { if (learners.size == 1) it else it.copy(learner = child) }
            }, results.flatMap { (_, data) -> (data as SchoolContent.Schedule).slots }.distinct().sorted())
            Section.Home -> null
        }
        val today = LocalDate.now()
        val overview = session.learners.map { child ->
            val schedules = scheduleWindow(child.id, today).mapNotNull { findResult(it) as? SchoolContent.Schedule }
            LearnerOverview(child,
                (findResult(SchoolQuery(Section.Grades, child.id)) as? SchoolContent.Grades)?.items,
                (findResult(SchoolQuery(Section.Homework, child.id)) as? SchoolContent.Agenda)
                    ?.items?.filter { it.date >= today }?.let { prepareHomework(it, child) },
                schedules.takeIf { it.isNotEmpty() }?.flatMap(SchoolContent.Schedule::lessons),
            )
        }.takeIf { list -> list.any { it.grades != null || it.homework != null || it.schedule != null } }
        val error = if (current.section == Section.Home) {
            failures.values.firstOrNull { it == "network" || it == "expired" }
        } else {
            queries.firstNotNullOfOrNull { failures[it] }
        }
        mutableState.value = current.copy(
            content = content, overview = overview, sync = sync, offline = !connected, error = error,
            loadingContent = if (current.section == Section.Home) overview == null && (pending.isNotEmpty() || activeQuery != null)
                else queries.any { it == activeQuery || it in pending } && content == null,
        )
    }

    private fun prepareHomework(items: List<AgendaEntry>, learner: Learner): List<AgendaEntry> = items.map { entry ->
        val identity = entry.id.ifBlank { listOf(entry.date.toString(), entry.subject, entry.detail).joinToString("\u0000") }
        val key = digest("SHA-256", "${learner.avatarKey}\u0000$identity".toByteArray()).hex()
        entry.copy(completionKey = key, done = homeworkSettings.getBoolean(key, entry.done))
    }

    private companion object {
        const val ForegroundRefreshInterval = 10 * 60 * 1000L
        const val UpcomingScheduleWeeks = 8L
    }
}
