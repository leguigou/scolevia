package com.scolevia.app

import android.text.Html
import android.text.style.URLSpan
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.util.Locale

internal class PronoteConnector : SchoolConnector {
    private val lock = Mutex()
    private var active: PronoteSession? = null

    override suspend fun demo(role: Role) = signIn(
        role, "https://demo.index-education.net/pronote/", "demonstration", "pronotevs", "",
    )

    override suspend fun signIn(role: Role, url: String, username: String, password: String, accountPin: String) = run {
        active = null
        val page = address(url, role)
        val session = PronoteSession(page, role)
        session.signIn(username, password, accountPin)
        connected(session, role, username, PronoteLogin(role, page.toString(), username, password, session.browserId))
    }

    override suspend fun pair(role: Role, qr: String, pin: String, accountPin: String, deviceId: String) = run {
        active = null
        val ticket = try { JSONObject(qr) } catch (_: Exception) { throw ConnectionIssue("qr") }
        val login = ticket.optString("login")
        val token = ticket.optString("jeton")
        if (!HexBlocks.matches(login) || !HexBlocks.matches(token) || ticket.optString("url").isBlank()) {
            throw ConnectionIssue("qr")
        }
        if (!pin.matches(Regex("[0-9]{4}"))) throw ConnectionIssue("pin")
        val page = address(ticket.getString("url"), role, mobile = true)
        val cipher = PronoteCrypto(key = digest("MD5", pin.toByteArray()))
        val (username, password) = try {
            cipher.decrypt(login.unhex()).decodeToString(throwOnInvalidSequence = true) to
                cipher.decrypt(token.unhex()).decodeToString(throwOnInvalidSequence = true)
        } catch (_: Exception) {
            throw ConnectionIssue("pin")
        }
        val session = PronoteSession(page, role)
        val auth = session.signIn(username, password, accountPin, deviceId, mobile = 1)
        val savedToken = mobileToken(auth)
        val security = if (savedToken != null) {
            try {
                session.call("PageInfosPerso", tab = 49, child = session.resources.first()).optJSONObject("securisation")
            } catch (issue: ConnectionIssue) {
                if (issue.code != "unavailable") throw issue
                null
            }
        } else null
        if (savedToken != null && (security?.optInt("mode") ?: 0) != 0) {
            val paired = PronoteSession(page, role)
            val pairedAuth = paired.signIn(username, savedToken, accountPin, deviceId, mobile = 2, priorBrowser = session.browserId)
            val login = PronoteLogin(role, page.toString(), username, mobileToken(pairedAuth) ?: savedToken,
                paired.browserId ?: session.browserId, deviceId)
            connected(paired, role, username, login)
        } else {
            val login = savedToken?.let { PronoteLogin(role, page.toString(), username, it, session.browserId, deviceId) }
            connected(session, role, username, login)
        }
    }

    override suspend fun resume(saved: RememberedPronoteLogin, accountPin: String): SchoolAccount = run {
        active = null
        val login = saved.login
        val page = address(login.url, login.role, mobile = login.mobile)
        val session = PronoteSession(page, login.role)
        if (accountKey(session, login.role, login.username) != saved.accountKey) throw ConnectionIssue("credentials")
        val auth = session.signIn(login.username, login.secret, pin = accountPin, device = login.deviceId,
            mobile = if (login.mobile) 2 else 0, priorBrowser = login.browserId)
        val secret = if (login.mobile) mobileToken(auth) ?: login.secret else login.secret
        val renewed = PronoteLogin(login.role, page.toString(), login.username, secret,
            session.browserId ?: login.browserId, login.deviceId)
        connected(session, login.role, login.username, renewed)
    }

    override suspend fun read(
        section: Section, childId: String, period: String?, scheduleDate: LocalDate?, includeGradeReport: Boolean,
    ): SchoolContent = run {
        val session = active ?: throw ConnectionIssue("expired")
        val child = session.resources.firstOrNull { it.optString("N") == childId } ?: throw ConnectionIssue("child")
        val today = LocalDate.now()
        when (section) {
            Section.Grades -> grades(session, child, period, today, includeGradeReport)
            Section.Homework -> homework(session, child, today)
            Section.Schedule -> schedule(session, child, (scheduleDate ?: today).schoolWeekStart())
            Section.Home -> error("The dashboard reads individual sections")
        }
    }

    override suspend fun disconnect() = run { active = null }

    override suspend fun downloadHomework(resource: HomeworkResource, target: File) = run {
        (active ?: throw ConnectionIssue("expired")).downloadHomework(resource, target)
    }

    private fun connected(session: PronoteSession, role: Role, username: String, login: PronoteLogin?): SchoolAccount {
        val learners = session.resources.map {
            val group = it.optJSONObject("classeDEleve")
            val id = it.getString("N")
            val name = it.getString("L")
            val parts = name.trim().split(Regex("\\s+"))
            val first = it.value("prenom").ifBlank {
                parts.drop(1).firstOrNull { part -> part.any(Char::isLowerCase) } ?: parts.last().substringBefore('-')
            }
            Learner(id, name, group?.optString("L").orEmpty(), it.wrapped("Etablissement").optString("L"),
                first, session.avatarKey(id), if (it.optBoolean("avecPhoto")) session.photo(id) else null)
        }
        active = session
        return SchoolAccount(accountKey(session, role, username), learners, login)
    }

    private fun accountKey(session: PronoteSession, role: Role, username: String) =
        session.avatarKey("${role.key}\u0000$username")

    private fun mobileToken(auth: JSONObject) =
        (auth.opt("jetonConnexionAppliMobile") as? String)?.takeIf(String::isNotBlank)

    private fun grades(
        session: PronoteSession, child: JSONObject, selected: String?, today: LocalDate, includeReport: Boolean,
    ): SchoolContent.Grades {
        val raw = session.general.array("ListePeriodes").objects()
        val periods = raw.map { Period(it.getString("N"), it.getString("L")) }
        val tabs = child.array("listeOngletsPourPeriodes").objects()
        val default = (tabs.firstOrNull { it.optInt("G") == 198 } ?: tabs.firstOrNull())
            ?.wrapped("periodeParDefaut")?.optString("N")
        val requested = periods.firstOrNull { it.id == selected || it.name == selected }
        if (selected != null && requested == null) return SchoolContent.Grades(periods, null, emptyList())
        val period = requested ?: periods.firstOrNull { it.id == default }
            ?: raw.indexOfFirst { item ->
                val start = date(item.value("dateDebut"))
                val end = date(item.value("dateFin"))
                start != null && end != null && today in start..end
            }.let(periods::getOrNull) ?: periods.firstOrNull()
        if (period == null) return SchoolContent.Grades(periods, null, emptyList())
        val payload = obj("Periode" to obj("N" to period.id, "L" to period.name))
        val response = session.call("DernieresNotes", payload, 198, child)
        val items = response.array("listeDevoirs").objects().mapNotNull { item ->
            val day = date(item.value("date")) ?: return@mapNotNull null
            val service = item.wrapped("service")
            Grade(day, service.optString("L"), item.optString("commentaire"),
                grade(item.value("note")), grade(item.value("bareme")), item.number("moyenne"),
                date(item.value("datePublication")) ?: day, service.optString("N"))
        }.sortedByDescending(Grade::received)
        val report = if (includeReport) gradeReport(session, child, period) else JSONObject()
        val general = report.objectValue("General")
        val overall = GradeAverage(
            response.number("moyGenerale").ifBlank { general.number("MoyenneEleve") },
            response.number("moyGeneraleClasse").ifBlank { general.number("MoyenneClasse") },
            response.number("baremeMoyGenerale").ifBlank { report.number("baremeParDefaut") },
        )
        return SchoolContent.Grades(periods, period.id, items, overall, gradeDisciplines(response, report, items))
    }

    private fun gradeReport(session: PronoteSession, child: JSONObject, period: Period): JSONObject = try {
        val request = obj("periode" to obj("G" to 2, "N" to period.id, "L" to period.name))
        session.call("PageBulletins", request, 13, child)
    } catch (issue: ConnectionIssue) {
        if (issue.code != "unavailable") throw issue
        JSONObject()
    } catch (_: IOException) {
        JSONObject()
    } catch (_: org.json.JSONException) {
        JSONObject()
    }

    private fun gradeDisciplines(notes: JSONObject, report: JSONObject, grades: List<Grade>): List<GradeDiscipline> {
        val rows = notes.array("listeServices").objects().mapNotNull { item ->
            val service = item.wrapped("service")
            val name = item.optString("L").ifBlank { service.optString("L") }
            if (name.isBlank()) return@mapNotNull null
            GradeDiscipline(item.optString("N").ifBlank { service.optString("N") }, name,
                GradeAverage(item.number("moyEleve"), item.number("moyClasse"), item.number("baremeMoyEleve")),
                item.number("coefficient").ifBlank { item.number("Coefficient") })
        }.toMutableList()
        for (item in report.array("ListeServices").objects()) {
            val subject = item.objectValue("Matiere")
            val name = item.optString("L").ifBlank { subject.optString("L") }
            if (name.isBlank() || item.has("AvecMatiere") && !item.optBoolean("AvecMatiere")) continue
            val id = item.optString("N").ifBlank { subject.optString("N") }
            val average = GradeAverage(item.number("MoyenneEleve"), item.number("MoyenneClasse"), report.number("baremeParDefaut"))
            val coefficient = item.number("Coefficient")
            val match = rows.indexOfFirst { id.isNotBlank() && it.id == id }.takeIf { it >= 0 }
                ?: rows.indices.singleOrNull { rows[it].name.equals(name, ignoreCase = true) }
            if (match == null) {
                rows.add(GradeDiscipline(id, name, average, coefficient))
            } else {
                val old = rows[match]
                rows[match] = old.copy(
                    average = GradeAverage(old.average.student.ifBlank { average.student },
                        old.average.group.ifBlank { average.group }, old.average.outOf.ifBlank { average.outOf }),
                    coefficient = old.coefficient.ifBlank { coefficient },
                )
            }
        }
        for (grade in grades) {
            if (grade.subject.isNotBlank() && rows.none {
                    (it.id.isNotBlank() && it.id == grade.subjectId) || it.name.equals(grade.subject, ignoreCase = true)
                }) {
                rows.add(GradeDiscipline(grade.subjectId, grade.subject, GradeAverage("", ""), ""))
            }
        }
        return rows
    }

    private fun homework(session: PronoteSession, child: JSONObject, today: LocalDate): SchoolContent.Agenda {
        val start = today.minusDays(HomeworkHistoryDays)
        val end = today.plusDays(6)
        val payload = obj("domaine" to obj("_T" to 8, "V" to "[${week(session, start)}..${week(session, end)}]"))
        val response = session.call("PageCahierDeTexte", payload, 88, child)
        val items = response.array("ListeTravauxAFaire").objects().mapNotNull { item ->
            val day = date(item.value("PourLe"))?.takeIf { it in start..end } ?: return@mapNotNull null
            val resources = homeworkResources(session, item).toMutableList()
            val description = homeworkDescription(session, item, resources)
            AgendaEntry(day, item.wrapped("Matiere").optString("L"),
                description, item.optString("N"), item.optBoolean("TAFFait"),
                resources = resources.distinctBy { it.id ?: it.url },
                assigned = date(item.value("DonneLe")) ?: day)
        }.sortedBy(AgendaEntry::date)
        val teaching = try {
            session.call("PageCahierDeTexte", payload, 89, child)
        } catch (issue: ConnectionIssue) {
            if (issue.code != "unavailable") throw issue
            null
        } catch (_: IOException) {
            null
        }
        return SchoolContent.Agenda(items, teaching?.let { journal(session, it) }, teaching?.let { courseResources(session, it) })
    }

    private fun homeworkDescription(session: PronoteSession, item: JSONObject, resources: MutableList<HomeworkResource>): String {
        val description = Html.fromHtml(item.value("descriptif"), Html.FROM_HTML_MODE_COMPACT, { source ->
            session.homeworkLink(source)?.let { url ->
                resources.add(HomeworkResource("Image de la consigne", url = url.toString(), image = session.isSchoolUrl(url)))
            }
            null
        }, null)
        description.getSpans(0, description.length, URLSpan::class.java).forEach { span ->
            session.homeworkLink(span.url)?.let { url ->
                val label = description.subSequence(description.getSpanStart(span), description.getSpanEnd(span)).toString().trim()
                resources.add(HomeworkResource(label.ifBlank { url.host }, url = url.toString()))
            }
        }
        return description.toString().replace("\uFFFC", "").trim()
    }

    private fun journal(session: PronoteSession, response: JSONObject): List<JournalEntry> =
        response.array("ListeCahierDeTextes").objects().flatMap { item ->
            val stamp = item.value("Date")
            val day = date(stamp) ?: return@flatMap emptyList()
            val subject = item.wrapped("Matiere").optString("L")
            val teachers = item.array("listeProfesseurs").objects().map { it.optString("L") }
                .filter(String::isNotBlank).distinct().joinToString(", ")
            item.array("listeContenus").objects().map { content ->
                val resources = homeworkResources(session, content).toMutableList()
                val detail = homeworkDescription(session, content, resources)
                JournalEntry(day, subject, teachers, content.optString("L"), detail,
                    resources.distinctBy { it.id ?: it.url }, time = time(stamp))
            }
        }

    private fun courseResources(session: PronoteSession, response: JSONObject): List<CourseResource> {
        val catalog = response.wrapped("ListeRessourcesPedagogiques")
        val subjects = catalog.array("listeMatieres").objects().associate { it.optString("N") to it.optString("L") }
        return catalog.array("listeRessources").objects().mapNotNull { item ->
            val file = item.wrapped("ressource")
            val name = file.optString("L").trim()
            val url = file.value("url").ifBlank { (file.opt("url") as? String).orEmpty() }
                .ifBlank { item.value("url") }.ifBlank { (item.opt("url") as? String).orEmpty() }
            val resource = when {
                url.isNotBlank() -> session.homeworkLink(url)?.let { HomeworkResource(name.ifBlank { it.host }, url = it.toString()) }
                file.optInt("G") == 48 && file.optString("N").isNotBlank() ->
                    HomeworkResource(name.ifBlank { "Document" }, id = file.getString("N"))
                else -> null
            } ?: return@mapNotNull null
            val subject = item.wrapped("matiere")
            CourseResource(subject.optString("L").ifBlank { subjects[subject.optString("N")].orEmpty() },
                date(item.value("date")), resource)
        }
    }

    private fun homeworkResources(session: PronoteSession, item: JSONObject): List<HomeworkResource> =
        item.array("ListePieceJointe").objects().mapNotNull { attachment ->
            val name = attachment.optString("L").trim()
            when (attachment.optInt("G", -1)) {
                1 -> attachment.optString("N").takeIf(String::isNotBlank)?.let {
                    HomeworkResource(name.ifBlank { "Document" }, id = it)
                }
                0 -> session.homeworkLink(attachment.value("url").ifBlank { (attachment.opt("url") as? String).orEmpty().ifBlank { name } })
                    ?.let { HomeworkResource(name.ifBlank { it.host }, url = it.toString()) }
                else -> null
            }
        }

    private fun schedule(session: PronoteSession, child: JSONObject, monday: LocalDate): SchoolContent.Schedule {
        val firstMonday = date(session.general.value("PremierLundi")) ?: throw ConnectionIssue("unavailable")
        val starts = session.general.array("ListeHeures")
        val hours = session.general.array("ListeHeuresFin")
        if (monday < firstMonday) return decodeSchedule(monday, JSONArray(), starts, hours)
        val week = week(session, monday)
        val payload = obj("ressource" to child, "Ressource" to child, "NumeroSemaine" to week, "numeroSemaine" to week,
            "avecAbsencesEleve" to false, "avecConseilDeClasse" to true, "estEDTPermanence" to false,
            "avecAbsencesRessource" to true, "avecDisponibilites" to true, "avecInfosPrefsGrille" to true)
        val courses = session.call("PageEmploiDuTemps", payload, 16, child).array("ListeCours")
        return decodeSchedule(monday, courses, starts, hours)
    }

    internal fun decodeSchedule(monday: LocalDate, courses: JSONArray, starts: JSONArray, ends: JSONArray): SchoolContent.Schedule {
        val end = monday.plusDays(6)
        val slots = starts.objects().filter { it.optBoolean("A", true) }
            .mapNotNull { time(it.optString("L")) }.distinct().sorted()
        val hours = ends.objects()
        val items = courses.objects().mapNotNull { item ->
            val start = item.value("DateDuCours")
            val day = date(start)?.takeIf { it in monday..end } ?: return@mapNotNull null
            val contents = item.array("ListeContenus").objects()
            fun labels(kind: Int) = contents.filter { it.optInt("G") == kind }
                .map { it.optString("L") }.filter(String::isNotBlank).distinct().joinToString(", ")
            val status = item.value("Statut").ifBlank { (item.opt("Statut") as? String).orEmpty() }.trim()
            val activity = item.optBoolean("estSortiePedagogique")
            val replacement = status.substringBefore(' ').equals("Remplacement", ignoreCase = true) &&
                !status.contains("annul", ignoreCase = true)
            val subject = item.optString("motif").takeIf { activity && it.isNotBlank() }
                ?: contents.firstOrNull { it.optInt("G") == 16 }?.optString("L").orEmpty()
                .ifBlank { if (activity) "Sortie pédagogique" else status.ifBlank { "Cours" } }
            val place = item.optInt("place", -1)
            val duration = item.optInt("duree")
            val position = if (place >= 0 && duration > 0 && hours.size > 1) place % (hours.size - 1) + duration - 1 else -1
            val activityStart = if (activity) item.optString("strDateDebut") else ""
            val activityEnd = if (activity) item.optString("strDateFin") else ""
            val timeRange = TimeParts.findAll(activityStart).map { it.value }.toList()
            val finish = time(activityEnd) ?: timeRange.takeIf { it.size > 1 }?.lastOrNull()?.let(::time)
                ?: time(item.value("DateDuCoursFin"))
                ?: hours.firstOrNull { position >= 0 && it.optInt("G", -1) == position }?.let { time(it.optString("L")) }
            val cancelled = item.optBoolean("estAnnule")
            val notice = when {
                cancelled && replacement -> "$status · Annulé"
                activity && status.isBlank() -> "Activité pédagogique"
                else -> status
            }
            val adults = item.array("accompagnateurs").let { list ->
                (0 until list.length()).mapNotNull { (list.opt(it) as? String)?.takeIf(String::isNotBlank) }
            }
            ScheduledLesson(day, subject, time(activityStart) ?: time(start), finish, labels(17),
                adults.distinct().joinToString(", ").ifBlank { labels(3) },
                item.optString("strRess").takeIf { activity && it.isNotBlank() } ?: labels(2), notice,
                cancelled = cancelled, replacement = replacement && !cancelled, activity = activity,
                audienceLabel = if (activity) item.optString("strGenreRess") else "")
        }.sortedWith(compareBy(ScheduledLesson::date, ScheduledLesson::start, ScheduledLesson::subject))
        // The feed may carry the original cancelled lesson alongside the published change.
        val changes = items.filter { !it.cancelled && (it.replacement || it.activity) }
        val visible = items.filterNot { lesson ->
            lesson.cancelled && lesson.start != null && lesson.end != null && changes.any { change ->
                change.date == lesson.date && change.start != null && change.end != null &&
                    change.start <= lesson.start && change.end >= lesson.end
            }
        }
        return SchoolContent.Schedule(monday, visible, slots)
    }

    private fun week(session: PronoteSession, today: LocalDate): Int {
        val start = date(session.general.value("PremierLundi")) ?: throw ConnectionIssue("unavailable")
        return (ChronoUnit.DAYS.between(start, today) / 7 + 1).toInt().coerceAtLeast(1)
    }

    private suspend fun <T> run(block: () -> T): T = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                block()
            } catch (issue: ConnectionIssue) {
                if (issue.code == "expired") active = null
                throw issue
            } catch (_: IOException) {
                throw ConnectionIssue("network")
            } catch (_: org.json.JSONException) {
                throw ConnectionIssue("unavailable")
            }
        }
    }

    private fun address(raw: String, role: Role, mobile: Boolean = false): HttpUrl {
        val value = raw.trim()
        val url = value.toHttpUrlOrNull()
        if (url == null || !url.isHttps || url.username.isNotEmpty() || url.password.isNotEmpty() ||
            value.any { it.isWhitespace() || it == '\\' }) throw ConnectionIssue("url")
        val space = if (role == Role.Parent) "parent" else "eleve"
        val name = url.pathSegments.last().lowercase(Locale.ROOT)
        val builder = url.newBuilder().query(null).fragment(null)
        if (name.removePrefix("mobile.") in setOf("parent.html", "eleve.html")) {
            if (name.removePrefix("mobile.") != "$space.html") throw ConnectionIssue("wrong_role")
            builder.removePathSegment(url.pathSegments.lastIndex)
        } else {
            if (mobile) throw ConnectionIssue("qr")
            when {
                name == "index.html" -> builder.removePathSegment(url.pathSegments.lastIndex)
                url.encodedPath.trim('/') == "" -> builder.addPathSegment("pronote")
                url.encodedPath.trimEnd('/').substringAfterLast('/') == "pronote" -> Unit
                else -> throw ConnectionIssue("url")
            }
        }
        builder.addPathSegment(if (mobile) "mobile.$space.html" else "$space.html")
        if (mobile) builder.query("fd=1&bydlg=A6ABB224-12DD-4E31-AD3E-8A39A1C2C335&login=true")
        return builder.build()
    }

    companion object {
        private val HexBlocks = Regex("([a-fA-F0-9]{32})+")
        private val DateParts = Regex("(\\d{1,2})/(\\d{1,2})/(\\d{2,4})")
        private val TimeParts = Regex("(\\d{1,2})[:h](\\d{1,2})")
        private val GradeLabels = listOf("Absent", "Dispensé", "Non noté", "Inapte", "Non rendu", "Absent (0)", "Non rendu (0)", "Félicitations")
        private fun grade(raw: String): String =
            if (raw.startsWith("|")) GradeLabels.getOrNull((raw.getOrNull(1)?.digitToIntOrNull() ?: 0) - 1) ?: raw else raw
        private fun JSONObject.objectValue(key: String): JSONObject =
            optJSONObject(key)?.let { it.optJSONObject("V") ?: it } ?: JSONObject()

        private fun JSONObject.number(key: String): String {
            val raw = (opt(key) as? JSONObject)?.optString("V") ?: optString(key)
            return raw.trim().takeIf { it.replace(',', '.').toDoubleOrNull()?.isFinite() == true }.orEmpty().replace('.', ',')
        }
        private fun date(value: String): LocalDate? {
            val (day, month, rawYear) = DateParts.find(value)?.destructured ?: return null
            val year = if (rawYear.length == 2) 2000 + rawYear.toInt() else rawYear.toInt()
            return runCatching { LocalDate.of(year, month.toInt(), day.toInt()) }.getOrNull()
        }
        private fun time(value: String): LocalTime? {
            val (hour, minute) = TimeParts.find(value)?.destructured ?: return null
            return runCatching { LocalTime.of(hour.toInt(), minute.toInt()) }.getOrNull()
        }
    }
}
