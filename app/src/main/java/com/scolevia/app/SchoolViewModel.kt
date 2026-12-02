package com.scolevia.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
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
    val homeLearner: Learner? = null,
    val overview: List<LearnerOverview>? = null,
)

class SchoolViewModel(private val application: Application) : AndroidViewModel(application) {
    private val connector: SchoolConnector = PronoteConnector()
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

    fun show(section: Section, learner: Learner? = null, period: String? = null) {
        val current = mutableState.value
        val session = current.session ?: return
        if (current.busy) return
        if (section == Section.Home) {
            val home = current.copy(section = section, period = null, content = null)
            if (home.overview != null && current.error != "expired") {
                mutableState.value = home.copy(error = null)
            } else {
                launch(home) { load() }
            }
            return
        }
        val target = learner ?: if (current.section == Section.Home) {
            current.homeLearner ?: session.learners.first()
        } else {
            current.learner ?: session.learners.first()
        }
        val date = if (current.section == Section.Schedule) current.scheduleDate else LocalDate.now()
        launch(current.copy(learner = target, section = section, period = period, scheduleDate = date, content = null)) {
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

    fun selectHome(learner: Learner?) {
        val current = mutableState.value
        if (current.busy || current.session == null) return
        mutableState.value = current.copy(homeLearner = learner)
        if (current.section != Section.Home) show(Section.Home)
    }

    fun refresh() {
        val current = mutableState.value
        if (current.busy || current.session == null) return
        launch(current) { load() }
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
            val learner = learners.firstOrNull() ?: throw ConnectionIssue("child")
            mutableState.value = SchoolState(Session(role, demo, learners), learner, busy = true)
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
                    homework = (preview(Section.Homework, learner) as? SchoolContent.Agenda)?.items,
                    schedule = (preview(Section.Schedule, learner) as? SchoolContent.Schedule)?.lessons,
                )
            }
            mutableState.value = current.copy(overview = overview)
            return
        }
        val learner = current.learner ?: return
        val content = connector.read(current.section, learner.id, current.period, current.scheduleDate)
        mutableState.value = current.copy(content = content, period = (content as? SchoolContent.Grades)?.selected)
    }

    private suspend fun preview(section: Section, learner: Learner): SchoolContent? =
        try {
            connector.read(section, learner.id, null)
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
