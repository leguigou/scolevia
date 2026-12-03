package com.scolevia.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.io.File
import java.util.UUID

data class Session(val role: Role, val demo: Boolean, val learners: List<Learner>)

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
)

class SchoolViewModel(private val application: Application) : AndroidViewModel(application) {
    private val connector: SchoolConnector = PronoteConnector()
    private val avatarSettings = application.getSharedPreferences("avatars", 0)
    private val homeworkSettings = application.getSharedPreferences("homework", 0)
    private val mutableState = MutableStateFlow(SchoolState())
    val state = mutableState.asStateFlow()

    fun demo(role: Role) = connect(role, demo = true) { connector.demo(role) }

    fun signIn(role: Role, url: String, username: String, password: String, accountPin: String) =
        connect(role, demo = Uri.parse(url.trim()).host.equals("demo.index-education.net", ignoreCase = true)) {
            connector.signIn(role, url, username, password, accountPin)
        }

    fun pair(role: Role, qr: String, pin: String, accountPin: String) =
        connect(role) {
            val preferences = application.getSharedPreferences("device", 0)
            val deviceId = preferences.getString("id", null) ?: UUID.randomUUID().toString().also {
                preferences.edit().putString("id", it).apply()
            }
            connector.pair(role, qr, pin, accountPin, deviceId)
        }

    fun show(section: Section, learner: Learner? = null, period: String? = null, scheduleDate: LocalDate? = null) {
        val current = mutableState.value
        if (current.busy || current.session == null) return
        if (section == Section.Home) {
            val home = current.copy(section = section, learner = learner ?: current.learner, period = null, content = null)
            if (home.overview != null && current.error != "expired") {
                mutableState.value = home.copy(error = null)
            } else {
                launch(home) { load() }
            }
            return
        }
        val date = scheduleDate ?: if (current.section == Section.Schedule) current.scheduleDate else LocalDate.now()
        launch(current.copy(learner = learner ?: current.learner, section = section, period = period, scheduleDate = date, content = null)) {
            load()
        }
    }

    fun selectScheduleDate(date: LocalDate) {
        val current = mutableState.value
        if (current.busy || current.section != Section.Schedule || current.scheduleDate == date) return
        val changed = current.copy(scheduleDate = date)
        val displayed = current.content as? SchoolContent.Schedule
        if (current.error == null && displayed?.start == date.schoolWeekStart()) {
            mutableState.value = changed
        } else {
            launch(changed.copy(content = null)) { load() }
        }
    }

    fun toggleLearner(learner: Learner) {
        val current = mutableState.value
        if (current.busy || (current.session?.learners?.size ?: 0) <= 1) return
        val target = learner.takeUnless { current.learner?.id == it.id }
        val changed = current.copy(learner = target)
        if (current.section == Section.Home) {
            mutableState.value = changed
        } else {
            launch(changed.copy(content = null)) { load() }
        }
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
        launch(current) { load() }
    }

    fun setHomeworkDone(entry: AgendaEntry, done: Boolean) {
        val current = mutableState.value
        val content = current.content as? SchoolContent.Agenda ?: return
        if (current.busy || entry.completionKey.isBlank() || content.items.none { it.completionKey == entry.completionKey }) return
        homeworkSettings.edit().putBoolean(entry.completionKey, done).apply()
        fun update(items: List<AgendaEntry>) = items.map {
            if (it.completionKey == entry.completionKey) it.copy(done = done) else it
        }
        mutableState.value = current.copy(
            content = SchoolContent.Agenda(update(content.items)),
            overview = current.overview?.map { child -> child.copy(homework = child.homework?.let(::update)) },
        )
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

    fun disconnect() {
        if (mutableState.value.busy) return
        launch(SchoolState()) { connector.disconnect() }
    }

    private fun connect(role: Role, demo: Boolean = false, logIn: suspend () -> List<Learner>) {
        if (mutableState.value.busy) return
        launch(SchoolState()) {
            val learners = logIn()
            if (learners.isEmpty()) throw ConnectionIssue("child")
            val colors = learners.mapIndexed { index, learner ->
                learner.avatarKey to avatarSettings.getInt(learner.avatarKey, index)
            }.toMap()
            mutableState.value = SchoolState(Session(role, demo, learners), learners.singleOrNull(), busy = true, avatarColors = colors)
            load()
        }
    }

    private suspend fun load() {
        val current = mutableState.value
        val session = current.session ?: return
        if (current.section == Section.Home) {
            // PRONOTE changes its active child before each read. Fetch
            // sequentially and keep each preview attached to its own profile.
            val overview = session.learners.map { learner ->
                LearnerOverview(
                    learner = learner,
                    grades = (preview(Section.Grades, learner) as? SchoolContent.Grades)?.items,
                    homework = (preview(Section.Homework, learner) as? SchoolContent.Agenda)?.items?.let { prepareHomework(it, learner) },
                    schedule = (preview(Section.Schedule, learner) as? SchoolContent.Schedule)?.lessons,
                )
            }
            mutableState.value = current.copy(overview = overview)
            return
        }
        val children = current.learner?.let(::listOf) ?: session.learners
        val content = if (children.size == 1) {
            val child = children.single()
            val result = connector.read(current.section, child.id, current.period, current.scheduleDate)
            if (result is SchoolContent.Agenda) SchoolContent.Agenda(prepareHomework(result.items, child)) else result
        } else {
            val results = children.mapNotNull { child ->
                available { connector.read(current.section, child.id, current.period, current.scheduleDate) }?.let { child to it }
            }
            if (results.isEmpty()) throw ConnectionIssue("unavailable")
            when (current.section) {
                Section.Grades -> SchoolContent.FamilyGrades(results.map { (child, data) -> child to data as SchoolContent.Grades })
                Section.Homework -> SchoolContent.Agenda(results.flatMap { (child, data) ->
                    prepareHomework((data as SchoolContent.Agenda).items, child).map { it.copy(learner = child) }
                }.sortedBy(AgendaEntry::date))
                Section.Schedule -> SchoolContent.Schedule(current.scheduleDate.schoolWeekStart(), results.flatMap { (child, data) ->
                    (data as SchoolContent.Schedule).lessons.map { it.copy(learner = child) }
                })
                Section.Home -> error("Home uses its own previews")
            }
        }
        mutableState.value = mutableState.value.copy(content = content)
    }

    private fun prepareHomework(items: List<AgendaEntry>, learner: Learner): List<AgendaEntry> = items.map { entry ->
        val identity = entry.id.ifBlank { listOf(entry.date.toString(), entry.subject, entry.detail).joinToString("\u0000") }
        val key = digest("SHA-256", "${learner.avatarKey}\u0000$identity".toByteArray()).hex()
        entry.copy(completionKey = key, done = homeworkSettings.getBoolean(key, entry.done))
    }

    private suspend fun preview(section: Section, learner: Learner): SchoolContent? =
        available { connector.read(section, learner.id, null, includeGradeReport = false) }

    private suspend fun available(read: suspend () -> SchoolContent): SchoolContent? =
        try {
            read()
        } catch (issue: ConnectionIssue) {
            if (issue.code != "unavailable") throw issue
            null
        }

    private fun launch(initial: SchoolState, action: suspend () -> Unit) {
        mutableState.value = initial.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (issue: ConnectionIssue) {
                mutableState.value = mutableState.value.copy(error = issue.code)
            } catch (_: Exception) {
                mutableState.value = mutableState.value.copy(error = "unavailable")
            } finally {
                mutableState.value = mutableState.value.copy(busy = false)
            }
        }
    }
}
