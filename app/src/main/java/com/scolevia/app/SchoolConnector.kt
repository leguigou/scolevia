package com.scolevia.app

import android.graphics.Bitmap
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.DayOfWeek
import java.time.temporal.TemporalAdjusters


enum class Role(val key: String, val label: String) {
    Parent("parent", "Parent"),
    Student("student", "Élève"),
}

enum class Section(val key: String, val label: String) {
    Home("home", "Accueil"),
    Grades("grades", "Notes"),
    Homework("homework", "Devoirs"),
    Schedule("schedule", "Emploi du temps"),
}

data class Learner(
    val id: String, val name: String, val group: String, val school: String,
    val firstName: String, val avatarKey: String, val photo: Bitmap? = null,
)
internal data class SchoolAccount(val key: String, val learners: List<Learner>, val login: PronoteLogin?)
data class Period(val id: String, val name: String)
data class Grade(
    val date: LocalDate, val subject: String, val title: String, val value: String, val outOf: String,
    val classAverage: String = "", val received: LocalDate = date, val subjectId: String = "",
)
data class GradeAverage(val student: String, val group: String, val outOf: String = "") {
    val available get() = student.isNotBlank() || group.isNotBlank()
}

internal fun String.withAverageScale(scale: String): String =
    if (isBlank() || scale.isBlank() || scale.trim().replace(',', '.').toDoubleOrNull() == 20.0) this else "$this/$scale"

data class GradeDiscipline(val id: String, val name: String, val average: GradeAverage, val coefficient: String)
data class HomeworkResource(val name: String, val id: String? = null, val url: String? = null, val image: Boolean = false) {
    val downloadable get() = id != null || image
}
data class AgendaEntry(
    val date: LocalDate,
    val subject: String,
    val detail: String,
    val id: String,
    val done: Boolean,
    val learner: Learner? = null,
    val completionKey: String = "",
    val resources: List<HomeworkResource> = emptyList(),
    val assigned: LocalDate = date,
)

data class JournalEntry(
    val date: LocalDate, val subject: String, val teacher: String, val title: String, val detail: String,
    val resources: List<HomeworkResource>, val time: LocalTime? = null, val learner: Learner? = null,
)

data class CourseResource(
    val subject: String, val date: LocalDate?, val file: HomeworkResource, val learner: Learner? = null,
)

data class ScheduledLesson(
    val date: LocalDate,
    val subject: String,
    val start: LocalTime?,
    val end: LocalTime?,
    val room: String,
    val teacher: String,
    val group: String,
    val status: String,
    val learner: Learner? = null,
    val cancelled: Boolean = false,
    val replacement: Boolean = false,
    val activity: Boolean = false,
    val audienceLabel: String = "",
    val inferredActivity: Boolean = false,
) {
    val notice: String get() = status.ifBlank { if (cancelled) "Annulé" else "" }
}

internal fun LocalDate.schoolWeekStart(): LocalDate = with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

data class LearnerOverview(
    val learner: Learner,
    val grades: List<Grade>?,
    val homework: List<AgendaEntry>?,
    val schedule: List<ScheduledLesson>?,
)

sealed interface SchoolContent {
    data class Grades(
        val periods: List<Period>, val selected: String?, val items: List<Grade>,
        val overall: GradeAverage = GradeAverage("", ""),
        val disciplines: List<GradeDiscipline> = emptyList(),
    ) : SchoolContent
    data class FamilyGrades(val children: List<Pair<Learner, Grades>>) : SchoolContent
    data class Agenda(
        val items: List<AgendaEntry>,
        val journal: List<JournalEntry>? = null,
        val resources: List<CourseResource>? = null,
    ) : SchoolContent
    data class Schedule(
        val start: LocalDate, val lessons: List<ScheduledLesson>, val slots: List<LocalTime> = emptyList(),
    ) : SchoolContent
}

class ConnectionIssue(val code: String) : Exception()

internal interface SchoolConnector {
    suspend fun demo(role: Role): SchoolAccount
    suspend fun signIn(role: Role, url: String, username: String, password: String, accountPin: String): SchoolAccount
    suspend fun pair(role: Role, qr: String, pin: String, accountPin: String, deviceId: String): SchoolAccount
    suspend fun resume(saved: RememberedPronoteLogin, accountPin: String): SchoolAccount
    suspend fun read(
        section: Section, childId: String, period: String?, scheduleDate: LocalDate? = null,
        includeGradeReport: Boolean = true,
    ): SchoolContent
    suspend fun downloadHomework(resource: HomeworkResource, target: File)
    suspend fun disconnect()
}
