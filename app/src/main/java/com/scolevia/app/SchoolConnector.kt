package com.scolevia.app

import android.app.Application
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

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

data class Learner(val id: String, val name: String, val group: String, val school: String)
data class Period(val id: String, val name: String)
data class Grade(val date: LocalDate, val subject: String, val title: String, val value: String, val outOf: String)
data class AgendaEntry(
    val date: LocalDate,
    val subject: String,
    val detail: String,
    val time: String,
    val status: String,
)

data class LearnerOverview(
    val learner: Learner,
    val grades: List<Grade>?,
    val homework: List<AgendaEntry>?,
    val schedule: List<AgendaEntry>?,
)

sealed interface SchoolContent {
    data class Grades(val periods: List<Period>, val selected: String?, val items: List<Grade>) : SchoolContent
    data class Agenda(val items: List<AgendaEntry>) : SchoolContent
}

class ConnectionIssue(val code: String) : Exception()

interface SchoolConnector {
    suspend fun demo(role: Role): List<Learner>
    suspend fun signIn(role: Role, url: String, username: String, password: String, accountPin: String): List<Learner>
    suspend fun pair(role: Role, qr: String, pin: String, accountPin: String, deviceId: String): List<Learner>
    suspend fun read(section: Section, childId: String, period: String?): SchoolContent
    suspend fun disconnect()
}

class PronoteConnector(private val application: Application) : SchoolConnector {
    override suspend fun demo(role: Role) =
        request("demo", JSONObject().put("role", role.key)).learners()

    override suspend fun signIn(role: Role, url: String, username: String, password: String, accountPin: String) =
        request(
            "direct",
            JSONObject().put("role", role.key).put("url", url).put("username", username)
                .put("password", password).put("account_pin", accountPin.ifEmpty { null }),
        ).learners()

    override suspend fun pair(role: Role, qr: String, pin: String, accountPin: String, deviceId: String) =
        request(
            "qr",
            JSONObject().put("role", role.key).put("qr", qr).put("pin", pin)
                .put("device_id", deviceId).put("account_pin", accountPin.ifEmpty { null }),
        ).learners()

    override suspend fun read(section: Section, childId: String, period: String?): SchoolContent {
        require(section != Section.Home)
        val result = request(section.key, JSONObject().put("child_id", childId).put("period_id", period))
        val items = result.getJSONArray("items")
        if (section == Section.Grades) {
            return SchoolContent.Grades(
                result.getJSONArray("periods").objects { Period(getString("id"), getString("name")) },
                result.optString("period_id").takeUnless { result.isNull("period_id") || it.isEmpty() },
                items.objects {
                    Grade(
                        LocalDate.parse(getString("date")), getString("subject"), getString("title"),
                        getString("value"), getString("out_of"),
                    )
                },
            )
        }
        return SchoolContent.Agenda(items.objects {
            AgendaEntry(
                LocalDate.parse(getString("date")), getString("subject"), getString("detail"), optString("time"),
                when {
                    optBoolean("canceled") -> "Annulé"
                    optBoolean("done") -> "Fait"
                    else -> ""
                },
            )
        })
    }

    override suspend fun disconnect() {
        request("disconnect", JSONObject())
    }

    private suspend fun request(action: String, payload: JSONObject) = withContext(Dispatchers.IO) {
        val python = synchronized(Python::class.java) {
            if (!Python.isStarted()) Python.start(AndroidPlatform(application))
            Python.getInstance()
        }
        val raw = python.getModule("school_connector").callAttr("run", action, payload.toString()).toString()
        JSONObject(raw).also { result ->
            if (result.has("error")) throw ConnectionIssue(result.getString("error"))
        }
    }

    private fun JSONObject.learners() = getJSONArray("profiles").objects {
        Learner(getString("id"), getString("name"), getString("group"), getString("school"))
    }

    private fun <T> JSONArray.objects(read: JSONObject.() -> T): List<T> =
        List(length()) { index -> getJSONObject(index).read() }
}
