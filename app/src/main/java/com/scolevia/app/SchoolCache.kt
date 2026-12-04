package com.scolevia.app

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalTime

internal const val HomeworkHistoryDays = 14L

internal data class SchoolQuery(
    val section: Section, val childId: String,
    val period: String? = null, val week: LocalDate? = null,
)

internal data class SchoolSnapshot(val session: Session, val results: Map<SchoolQuery, SchoolContent>)

/** App-private, excluded from Android backup. Only display data is stored. */
internal class SchoolCache(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "school-data-v1.json"))

    fun read(): SchoolSnapshot? = try {
        val saved = JSONObject(file.readFully().decodeToString())
        val learners = saved.array("learners").objects().map {
            Learner(it.getString("id"), it.getString("name"), it.optString("group"),
                it.optString("school"), it.optString("firstName"), it.getString("avatarKey"))
        }
        val session = Session(Role.valueOf(saved.getString("role")), saved.optBoolean("demo"),
            learners, saved.getString("accountKey"))
        val results = saved.array("results").objects().associate { row ->
            val section = Section.valueOf(row.getString("section"))
            SchoolQuery(section, row.getString("child"), row.optional("period"),
                row.optional("week")?.let(LocalDate::parse)) to decode(section, row.getJSONObject("content"))
        }
        SchoolSnapshot(session, results)
    } catch (_: IOException) {
        null
    } catch (_: JSONException) {
        null
    } catch (_: DateTimeException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    fun write(snapshot: SchoolSnapshot) {
        val session = snapshot.session
        val saved = obj(
            "role" to session.role.name, "demo" to session.demo, "accountKey" to session.accountKey,
            "learners" to encodeList(session.learners) {
                obj("id" to it.id, "name" to it.name, "group" to it.group, "school" to it.school,
                    "firstName" to it.firstName, "avatarKey" to it.avatarKey)
            },
            "results" to encodeList(snapshot.results.entries) { (query, content) ->
                obj("section" to query.section.name, "child" to query.childId, "content" to encode(content))
                    .put("period", query.period).put("week", query.week?.toString())
            },
        )
        val stream = file.startWrite()
        try {
            stream.write(saved.toString().encodeToByteArray())
            file.finishWrite(stream)
        } catch (failure: IOException) {
            file.failWrite(stream)
            throw failure
        }
    }

    fun clear() = file.delete()
}

private fun encode(content: SchoolContent): JSONObject = when (content) {
    is SchoolContent.Grades -> obj(
        "periods" to encodeList(content.periods) { obj("id" to it.id, "name" to it.name) },
        "overall" to content.overall.encode(),
        "disciplines" to encodeList(content.disciplines) {
            obj("id" to it.id, "name" to it.name, "average" to it.average.encode(), "coefficient" to it.coefficient)
        },
        "items" to encodeList(content.items) {
            obj("date" to it.date.toString(), "subject" to it.subject, "title" to it.title, "value" to it.value,
                "outOf" to it.outOf, "classAverage" to it.classAverage, "received" to it.received.toString(),
                "subjectId" to it.subjectId)
        },
    ).put("selected", content.selected)
    is SchoolContent.Agenda -> obj("items" to encodeList(content.items) {
        obj("date" to it.date.toString(), "subject" to it.subject, "detail" to it.detail, "id" to it.id, "done" to it.done,
            "assigned" to it.assigned.toString(), "resources" to encodeList(it.resources, HomeworkResource::encode))
    }).put("journal", content.journal?.let { journal -> encodeList(journal) {
        obj("date" to it.date.toString(), "subject" to it.subject, "teacher" to it.teacher,
            "title" to it.title, "detail" to it.detail, "resources" to encodeList(it.resources, HomeworkResource::encode))
            .put("time", it.time?.toString())
    } }).put("courseResources", content.resources?.let { resources -> encodeList(resources) {
        obj("subject" to it.subject, "file" to it.file.encode()).put("date", it.date?.toString())
    } })
    is SchoolContent.Schedule -> obj("start" to content.start.toString(),
        "slots" to JSONArray(content.slots.map(LocalTime::toString)), "items" to encodeList(content.lessons) {
        obj("date" to it.date.toString(), "subject" to it.subject, "room" to it.room,
            "teacher" to it.teacher, "group" to it.group, "status" to it.status,
            "cancelled" to it.cancelled, "replacement" to it.replacement, "activity" to it.activity,
            "audienceLabel" to it.audienceLabel, "inferredActivity" to it.inferredActivity)
            .put("start", it.start?.toString()).put("end", it.end?.toString())
    })
    is SchoolContent.FamilyGrades -> error("The cache stores grades by learner")
}

private fun decode(section: Section, data: JSONObject): SchoolContent {
    val items = data.array("items").objects()
    return when (section) {
        Section.Grades -> SchoolContent.Grades(
            data.array("periods").objects().map { Period(it.getString("id"), it.getString("name")) },
            data.optional("selected"),
            items.map {
                Grade(it.localDate("date"), it.optString("subject"), it.optString("title"), it.optString("value"),
                    it.optString("outOf"), it.optString("classAverage"), it.localDate("received"), it.optString("subjectId"))
            },
            data.getJSONObject("overall").average(),
            data.array("disciplines").objects().map {
                GradeDiscipline(it.optString("id"), it.optString("name"), it.getJSONObject("average").average(),
                    it.optString("coefficient"))
            },
        )
        Section.Homework -> SchoolContent.Agenda(items.map {
            AgendaEntry(it.localDate("date"), it.optString("subject"), it.optString("detail"), it.optString("id"),
                it.optBoolean("done"), resources = it.array("resources").objects().map(JSONObject::resource),
                assigned = it.optional("assigned")?.let(LocalDate::parse) ?: it.localDate("date"))
        }, data.optJSONArray("journal")?.objects()?.map {
            JournalEntry(it.localDate("date"), it.optString("subject"), it.optString("teacher"),
                it.optString("title"), it.optString("detail"), it.array("resources").objects().map(JSONObject::resource),
                time = it.optional("time")?.let(LocalTime::parse))
        }, data.optJSONArray("courseResources")?.objects()?.map {
            CourseResource(it.optString("subject"), it.optional("date")?.let(LocalDate::parse), it.getJSONObject("file").resource())
        })
        Section.Schedule -> SchoolContent.Schedule(data.localDate("start"), items.map {
            val status = it.optString("status")
            ScheduledLesson(it.localDate("date"), it.optString("subject"),
                it.optional("start")?.let(LocalTime::parse), it.optional("end")?.let(LocalTime::parse),
                it.optString("room"), it.optString("teacher"), it.optString("group"),
                if (!it.has("cancelled") && status == "Annulé") "Statut à actualiser" else status,
                cancelled = it.optBoolean("cancelled"), replacement = it.optBoolean("replacement"),
                activity = it.optBoolean("activity"), audienceLabel = it.optString("audienceLabel"),
                inferredActivity = it.optBoolean("inferredActivity"))
        }.withOutingBlocks(), data.array("slots").let { slots -> (0 until slots.length()).map { LocalTime.parse(slots.getString(it)) } })
        Section.Home -> throw JSONException("Unexpected cached section")
    }
}

private fun GradeAverage.encode() = obj("student" to student, "group" to group, "outOf" to outOf)
private fun HomeworkResource.encode() = obj("name" to name, "image" to image).put("id", id).put("url", url)
private fun JSONObject.resource() = HomeworkResource(getString("name"), optional("id"), optional("url"), optBoolean("image"))
private fun JSONObject.average() = GradeAverage(optString("student"), optString("group"), optString("outOf"))
private fun JSONObject.localDate(key: String) = LocalDate.parse(getString(key))
private fun JSONObject.optional(key: String): String? = if (isNull(key)) null else getString(key)
private fun <T> encodeList(items: Iterable<T>, encode: (T) -> JSONObject) =
    JSONArray().apply { items.forEach { put(encode(it)) } }
