package com.scolevia.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role as SemanticRole
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val HeaderDate = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRANCE)
private val LessonTime = DateTimeFormatter.ofPattern("HH:mm", Locale.FRANCE)
private val MenuSections = listOf(Section.Home, Section.Schedule, Section.Homework, Section.Grades)

private data class LearnerPreview<T>(val learner: Learner, val entry: T? = null, val message: String = "")

private fun <T> List<LearnerOverview>.homePreviews(
    syncing: Boolean, unavailable: String, empty: String,
    limit: Int = if (size > 1) 1 else 2, entries: (LearnerOverview) -> List<T>?,
): List<LearnerPreview<T>> {
    return flatMap { child ->
        val list = entries(child)
        when {
            list == null -> listOf(LearnerPreview(child.learner,
                message = if (syncing) "Récupération en cours…" else unavailable))
            list.isEmpty() -> listOf(LearnerPreview(child.learner, message = empty))
            else -> list.take(limit).map { LearnerPreview(child.learner, entry = it) }
        }
    }
}

internal fun ScheduledLesson.isUpcomingAt(now: LocalDateTime): Boolean {
    val startTime = start ?: return false
    val today = now.toLocalDate()
    if (date != today) return date > today
    val endTime = end?.takeIf { it > startTime }?.let(date::atTime) ?: date.atTime(startTime).plusMinutes(30)
    return now < endTime
}

@Composable
private fun currentSchoolTime(): LocalDateTime {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = LocalDateTime.now()
                delay(60_000L - Math.floorMod(System.currentTimeMillis(), 60_000L))
            }
        }
    }
    return now
}

private val Section.icon: ImageVector
    get() = when (this) {
        Section.Home -> Icons.Outlined.Home
        Section.Schedule -> Icons.Outlined.CalendarMonth
        Section.Homework -> Icons.AutoMirrored.Outlined.MenuBook
        Section.Grades -> Icons.Outlined.BarChart
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SchoolNavigation(
    state: SchoolState,
    model: SchoolViewModel,
    mode: ThemeMode,
    onTheme: (ThemeMode) -> Unit,
    offer: AvailableUpdate?,
    openUpdates: () -> Unit,
) {
    val session = state.session ?: return
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showChildren by rememberSaveable { mutableStateOf(false) }
    var showNotifications by rememberSaveable { mutableStateOf(false) }
    var showLoginPin by remember { mutableStateOf(false) }
    var hiddenSync by rememberSaveable { mutableStateOf<Long?>(null) }
    val colors = MaterialTheme.colorScheme

    BackHandler(enabled = drawer.isClosed && state.section != Section.Home && !state.busy) {
        model.show(Section.Home)
    }
    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = !state.busy && state.section != Section.Schedule,
        drawerContent = {
            ModalDrawerSheet(
                drawerState = drawer,
                modifier = Modifier.widthIn(max = 316.dp),
                drawerShape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp),
                drawerContainerColor = colors.surfaceContainerLow,
                drawerContentColor = colors.onSurface,
            ) {
                Column(
                    Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 13.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(
                        Modifier.padding(start = 11.dp, top = 7.dp, bottom = 17.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BirdMark(colors.primary, Modifier.size(32.dp))
                        Text("scolévia", style = MaterialTheme.typography.titleLarge)
                    }
                    for (section in MenuSections) {
                        val label = when (section) {
                            Section.Grades -> "Notes et résultats"
                            Section.Homework -> "Cahier de textes"
                            else -> section.label
                        }
                        DrawerLink(label, section.icon, state.section == section, !state.busy) {
                            scope.launch { drawer.close() }
                            if (state.section != section) model.show(section)
                        }
                    }
                    HorizontalDivider(Modifier.padding(vertical = 11.dp, horizontal = 11.dp), color = colors.outlineVariant)
                    if (session.learners.any { it.photo == null }) {
                        DrawerLink("Couleurs des avatars", Icons.Outlined.PersonOutline, false, !state.busy) {
                            scope.launch { drawer.close(); showChildren = true }
                        }
                    }
                    DrawerLink("Paramètres", Icons.Outlined.Settings, false, true) {
                        scope.launch { drawer.close(); showSettings = true }
                    }
                    DrawerLink("Mises à jour", Icons.Outlined.SystemUpdate, false, true) {
                        scope.launch { drawer.close(); openUpdates() }
                    }
                    DrawerLink("Se déconnecter", Icons.AutoMirrored.Outlined.ExitToApp, false, !state.busy) {
                        scope.launch { drawer.close(); model.disconnect() }
                    }
                }
            }
        },
    ) {
        Scaffold(
            containerColor = colors.surface,
            topBar = {
                Column {
                    SchoolHeader(
                        state = state, onAvatar = model::toggleLearner,
                        openMenu = { scope.launch { drawer.open() } },
                        openNotifications = { showNotifications = true },
                        refresh = { if (state.loginPinRequired) showLoginPin = true else model.refresh() },
                    )
                    if (state.offline || state.loginNotice != null) {
                        Surface(color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer) {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                                if (state.offline) {
                                    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        if (state.reconnecting) {
                                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                        }
                                        Text(if (state.reconnecting) "Reconnexion à PRONOTE…" else "Données enregistrées",
                                            Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                                        if (!state.reconnecting) {
                                            TextButton(onClick = {
                                                if (state.loginPinRequired) showLoginPin = true else model.reconnect()
                                            }) {
                                                Text(when {
                                                    state.loginPinRequired -> "Valider le PIN"
                                                    state.savedLoginAvailable -> "Réessayer"
                                                    else -> "Reconnecter"
                                                })
                                            }
                                        }
                                    }
                                }
                                state.loginNotice?.let {
                                    Text(it, Modifier.padding(bottom = 8.dp, top = if (state.offline) 0.dp else 8.dp),
                                        style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                val viewport = Modifier.widthIn(max = 680.dp).fillMaxSize()
                if (state.section == Section.Home) {
                    HomeContent(state, model, viewport, offer, openUpdates)
                } else {
                    Dashboard(state, model, viewport)
                }
                val sync = state.sync
                if (drawer.isClosed && sync != null && hiddenSync != sync.batch) {
                    SchoolSyncCard(sync, Modifier.align(Alignment.TopEnd).padding(10.dp)) { hiddenSync = sync.batch }
                }
            }
        }
    }

    if (showLoginPin && state.loginPinRequired) {
        ResumePinDialog(dismiss = { showLoginPin = false }, submit = model::resumeWithPin)
    }
    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text("Apparence") },
            text = {
                Column(Modifier.selectableGroup()) {
                    for (option in ThemeMode.entries) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .selectable(option == mode, role = SemanticRole.RadioButton) { onTheme(option) }
                                .padding(horizontal = 4.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            RadioButton(selected = option == mode, onClick = null)
                            Text(option.label)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSettings = false }) { Text("Fermer") } },
        )
    }
    if (showChildren) {
        AvatarSettings(state, model::setAvatarColor) { showChildren = false }
    }
    if (showNotifications) {
        SchoolNotifications(
            state = state, offer = offer, dismiss = { showNotifications = false },
            openSchedule = { learner ->
                showNotifications = false
                model.show(Section.Schedule, learner, scheduleDate = LocalDate.now())
            },
            openUpdates = { showNotifications = false; openUpdates() },
        )
    }
}

@Composable
private fun SchoolNotifications(
    state: SchoolState,
    offer: AvailableUpdate?,
    dismiss: () -> Unit,
    openSchedule: (Learner) -> Unit,
    openUpdates: () -> Unit,
) {
    val today = LocalDate.now()
    val changes = state.overview.orEmpty()
        .filter { state.learner == null || it.learner.id == state.learner.id }
        .flatMap { overview ->
            overview.schedule.orEmpty().filter { it.date == today && (it.cancelled || it.replacement || it.activity) }
                .map { overview.learner to it }
        }.sortedBy { it.second.start }

    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Notifications") },
        text = {
            Column(Modifier.heightIn(max = 350.dp).verticalScroll(rememberScrollState())) {
                if (state.loadingContent && state.overview == null) {
                    Loading("Chargement des notifications…")
                } else if (changes.isEmpty() && offer == null) {
                    Text(if (state.overview == null || state.overview.orEmpty().all { it.schedule == null }) {
                        "Notifications scolaires indisponibles."
                    } else "Aucune notification pour le moment.")
                }
                changes.forEach { (learner, lesson) ->
                    ListItem(
                        headlineContent = { Text("${lesson.notice} · ${lesson.subject}") },
                        supportingContent = lesson.start?.let { time -> { Text(time.format(LessonTime)) } },
                        leadingContent = { LearnerAvatar(learner, state.avatarColors[learner.avatarKey] ?: 0, 30.dp) },
                        modifier = Modifier.clickable(enabled = !state.busy) { openSchedule(learner) },
                    )
                }
                if (offer != null) {
                    ListItem(
                        headlineContent = { Text("Scolévia ${offer.versionName} est disponible") },
                        leadingContent = { Icon(Icons.Outlined.SystemUpdate, contentDescription = null) },
                        modifier = Modifier.clickable(onClick = openUpdates),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text("Fermer") } },
    )
}

@Composable
private fun DrawerLink(label: String, icon: ImageVector, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    NavigationDrawerItem(
        label = { Text(label, style = MaterialTheme.typography.labelLarge) },
        icon = { Icon(icon, null, Modifier.size(21.dp)) },
        selected = selected,
        onClick = { if (enabled) onClick() },
        modifier = Modifier.fillMaxWidth().semantics { if (!enabled) disabled() },
        shape = MaterialTheme.shapes.small,
        colors = NavigationDrawerItemDefaults.colors(
            selectedContainerColor = colors.primaryContainer,
            selectedIconColor = colors.onPrimaryContainer,
            selectedTextColor = colors.onPrimaryContainer,
        ),
    )
}

@Composable
internal fun BirdMark(color: Color, modifier: Modifier = Modifier) {
    Icon(painterResource(R.drawable.ic_bird), contentDescription = null, modifier = modifier, tint = color)
}

@Composable
private fun SchoolHeader(
    state: SchoolState,
    onAvatar: (Learner) -> Unit,
    openMenu: () -> Unit,
    openNotifications: () -> Unit,
    refresh: () -> Unit,
) {
    val brand = LocalBrand.current
    val section = state.section
    Box(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp))
            .background(brand.header),
    ) {
        if (section == Section.Home) {
            Canvas(Modifier.matchParentSize()) {
                val x = size.width
                val y = size.height
                drawPath(Path().apply {
                    moveTo(x * .67f, y)
                    cubicTo(x * .57f, y * .78f, x * .79f, y * .63f, x * 1.03f, y * .62f)
                    lineTo(x, y)
                    close()
                }, brand.waveBack)
                drawPath(Path().apply {
                    moveTo(x * .74f, y)
                    cubicTo(x * .83f, y * .84f, x * .92f, y * .77f, x, y * .72f)
                    lineTo(x, y)
                    close()
                }, brand.waveFront)
            }
        }
        CompositionLocalProvider(LocalContentColor provides brand.onHeader) {
            Column(
                Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout)),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(Modifier.widthIn(max = 680.dp).fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = openMenu) { Icon(Icons.Outlined.Menu, "Ouvrir le menu") }
                        if (section == Section.Home) BirdMark(brand.bird, Modifier.size(26.dp))
                        Text(
                            if (section == Section.Home) "scolévia" else section.label,
                            Modifier.weight(1f).padding(start = 6.dp).semantics { heading() },
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        IconButton(onClick = openNotifications) {
                            Icon(Icons.Outlined.NotificationsNone, "Notifications")
                        }
                        IconButton(
                            onClick = refresh, enabled = !state.busy,
                            colors = IconButtonDefaults.iconButtonColors(disabledContentColor = brand.headerDetail.copy(alpha = 0.55f)),
                        ) {
                            Icon(Icons.Outlined.Refresh, "Actualiser")
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(start = 14.dp, end = 10.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (section == Section.Home) {
                            val label = LocalDate.now().format(HeaderDate).replaceFirstChar { it.titlecase(Locale.FRANCE) }
                            Text(label, Modifier.weight(1f).padding(end = 4.dp), style = MaterialTheme.typography.bodyMedium,
                                color = brand.headerDetail, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        AvatarFilters(state, onAvatar, Modifier.widthIn(max = 144.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeContent(
    state: SchoolState,
    model: SchoolViewModel,
    modifier: Modifier,
    offer: AvailableUpdate?,
    openUpdates: () -> Unit,
) {
    val session = state.session ?: return
    val selected = state.learner
    val showAvatars = session.learners.size > 1 && selected == null
    val overview = (selected?.let(::listOf) ?: session.learners).map { learner ->
        state.overview.orEmpty().firstOrNull { it.learner.id == learner.id }
            ?: LearnerOverview(learner, grades = null, homework = null, schedule = null)
    }
    val now = currentSchoolTime()
    LaunchedEffect(now, state.offline) { model.checkUpcomingSchedule(now) }
    val today = now.toLocalDate()
    val tomorrow = today.plusDays(1)
    val currentTime = now.toLocalTime()
    val syncing = state.sync != null
    val upcoming = overview.associate { child ->
        child.learner.id to child.schedule?.filter { it.isUpcomingAt(now) }
            ?.sortedWith(compareBy(ScheduledLesson::date, ScheduledLesson::start))
    }
    val cancellations = overview.mapNotNull { child ->
        upcoming[child.learner.id]?.firstOrNull { it.date == today && it.cancelled }?.let { child.learner to it }
    }.sortedBy { it.second.start }
    val lookingAhead = state.sync?.section == Section.Schedule
    val topLessons = overview.homePreviews(syncing, "Emploi du temps indisponible.",
        if (lookingAhead) "Recherche des prochains cours…" else "Aucun prochain cours disponible.",
        limit = if (showAvatars) 2 else 3) {
        upcoming[it.learner.id]?.filterNot(ScheduledLesson::cancelled)?.let { lessons ->
            val nextDate = lessons.firstOrNull()?.date
            lessons.takeWhile { it.date == nextDate }
        }
    }
    val lessonsByDay = topLessons.mapNotNull { (learner, entry) -> entry?.let { learner to it } }
        .groupBy { it.second.date }.toSortedMap()
    fun dateLabel(day: LocalDate): String = when (day) {
        today -> "Aujourd’hui"
        tomorrow -> "Demain"
        else -> day.format(HeaderDate).replaceFirstChar { it.titlecase(Locale.FRANCE) }
    }
    val latestGrades = overview.homePreviews(syncing, "Notes indisponibles.", "Aucune note publiée pour cette période.") {
        it.grades?.sortedByDescending(Grade::received)
    }
    val homework = overview.homePreviews(syncing, "Cahier de textes indisponible.", "Aucun devoir à venir.",
        limit = Int.MAX_VALUE) { child ->
        child.homework?.filter { !it.done && it.date >= today }?.sortedBy(AgendaEntry::date)?.let { pending ->
            pending.takeWhile { it.date <= tomorrow }.ifEmpty {
                val nextDate = pending.firstOrNull()?.date
                pending.takeWhile { it.date == nextDate }
            }
        }
    }
    val homeworkByDay = homework.mapNotNull { (learner, entry) -> entry?.let { learner to it } }
        .groupBy { (_, entry) -> entry.date }.toSortedMap()
    var openedHomework by rememberSaveable { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier,
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        if (offer != null) item { UpdateBanner(offer, openUpdates) }
        if (session.demo) item { DemoLabel() }
        state.error?.let { error -> item { DashboardError(error, model) } }
        when {
            state.loadingContent -> item { Loading("Chargement depuis PRONOTE…") }
            state.offline && state.overview == null -> item { EmptyList("Aucune donnée récente enregistrée.") }
            state.error != null && state.overview == null -> Unit
            else -> {
                for ((learner, lesson) in cancellations) item {
                    val colors = MaterialTheme.colorScheme
                    Surface(
                        onClick = { model.show(Section.Schedule, learner) }, color = colors.errorContainer,
                        contentColor = colors.onErrorContainer, shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp),
                        ) {
                            Icon(Icons.Outlined.EventBusy, null, Modifier.size(18.dp))
                            Text(
                                listOfNotNull(lesson.start?.format(LessonTime), lesson.notice, lesson.subject).joinToString(" · "),
                                Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                            )
                            if (showAvatars) LearnerAvatar(learner, state.avatarColors[learner.avatarKey] ?: 0, 24.dp)
                            Chevron()
                        }
                    }
                }
                item {
                    val firstDay = lessonsByDay.keys.firstOrNull()
                    val title = lessonsByDay.keys.singleOrNull()?.let(::dateLabel) ?: "Prochains cours"
                    OverviewPanel(title, Section.Schedule.icon, { model.show(Section.Schedule, scheduleDate = firstDay ?: today) }) {
                        for ((date, lessons) in lessonsByDay) {
                            if (lessonsByDay.size > 1) PreviewDayLabel(dateLabel(date))
                            lessons.sortedBy { it.second.start }.forEachIndexed { index, (learner, entry) ->
                                if (index > 0) PreviewDivider()
                                val inProgress = date == today && entry.start != null && entry.end != null && currentTime in entry.start..<entry.end
                                PreviewLine(
                                    label = entry.subject,
                                    date = entry.start?.format(LessonTime).orEmpty(),
                                    detail = listOfNotNull(
                                        "En cours".takeIf { inProgress },
                                        entry.notice.takeIf(String::isNotBlank),
                                        entry.room.takeIf(String::isNotBlank)?.let { "Salle $it" },
                                        entry.end?.let { "Fin ${it.format(LessonTime)}" },
                                    ).joinToString(" · "),
                                    detailLines = 2,
                                    extra = entry.teacher.takeIf(String::isNotBlank),
                                    open = { model.show(Section.Schedule, learner, scheduleDate = entry.date) },
                                    avatar = previewAvatar(learner, showAvatars, state.avatarColors),
                                )
                            }
                        }
                        topLessons.filter { it.entry == null }.forEach { (learner, _, message) ->
                            PreviewEmpty(message, previewAvatar(learner, showAvatars, state.avatarColors))
                        }
                    }
                }
                item {
                    OverviewPanel("Devoirs à venir", Icons.AutoMirrored.Outlined.Assignment, { model.show(Section.Homework) }) {
                        for ((date, entries) in homeworkByDay) {
                            val label = when (date) {
                                today -> "Pour aujourd’hui"
                                tomorrow -> "Pour demain"
                                else -> date.format(HeaderDate).replaceFirstChar { it.titlecase(Locale.FRANCE) }
                            }
                            PreviewDayLabel(label)
                            entries.forEachIndexed { index, (learner, assignment) ->
                                if (index > 0) PreviewDivider()
                                val resources = when (val count = assignment.resources.size) {
                                    0 -> null
                                    1 -> "1 document ou lien"
                                    else -> "$count documents ou liens"
                                }
                                PreviewLine(
                                    label = assignment.subject.ifBlank { "Devoir" },
                                    open = { openedHomework = assignment.completionKey },
                                    detail = assignment.detail,
                                    detailLines = 3,
                                    extra = resources,
                                    avatar = previewAvatar(learner, showAvatars, state.avatarColors),
                                )
                            }
                        }
                        homework.filter { it.entry == null }.forEach { (learner, _, message) ->
                            PreviewEmpty(message, previewAvatar(learner, showAvatars, state.avatarColors))
                        }
                    }
                }
                item {
                    OverviewPanel("Dernières notes", Section.Grades.icon, { model.show(Section.Grades) }) {
                        for (row in latestGrades.chunked(2)) {
                            Row(Modifier.fillMaxWidth().padding(7.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                for ((learner, grade, message) in row) {
                                    val avatar = previewAvatar(learner, showAvatars, state.avatarColors)
                                    if (grade == null) {
                                        Box(Modifier.weight(1f).heightIn(min = 70.dp), contentAlignment = Alignment.Center) {
                                            PreviewEmpty(message, avatar)
                                        }
                                    } else {
                                        GradePreview(grade, Modifier.weight(1f), avatar = avatar,
                                            open = { model.show(Section.Grades, learner) })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    openedHomework?.let { id ->
        homework.firstNotNullOfOrNull { row -> row.entry?.takeIf { it.completionKey == id } }?.let { assignment ->
            key(id) { HomeworkDetail(assignment, model) { openedHomework = null } }
        }
    }
}

private fun previewAvatar(learner: Learner, show: Boolean, colors: Map<String, Int>): (@Composable () -> Unit)? =
    if (show) { { LearnerAvatar(learner, colors[learner.avatarKey] ?: 0, 24.dp) } } else null

@Composable
private fun PreviewDayLabel(label: String) {
    Text(label, Modifier.padding(start = 11.dp, end = 11.dp, top = 10.dp, bottom = 3.dp)
        .semantics { heading() }, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
}

@Composable
internal fun DemoLabel() {
    Text(
        "Démonstration PRONOTE",
        Modifier.padding(start = 3.dp, top = 2.dp, bottom = 2.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun OverviewPanel(title: String, icon: ImageVector, open: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().background(colors.secondaryContainer).clickable(onClick = open)
                    .heightIn(min = 48.dp).padding(horizontal = 11.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(icon, null, Modifier.size(19.dp), tint = colors.primary)
                Text(
                    title, Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium, color = colors.onSecondaryContainer,
                )
                Chevron()
            }
            content()
        }
    }
}

@Composable
private fun PreviewLine(
    label: String, open: () -> Unit, date: String? = null, detail: String? = null, detailLines: Int = 1,
    extra: String? = null, avatar: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = open).heightIn(min = 48.dp).padding(horizontal = 11.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(5.dp).background(colors.primary, CircleShape))
        if (date != null) {
            Text(date, Modifier.widthIn(min = 45.dp), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            if (!detail.isNullOrBlank()) {
                Text(
                    detail.trim(), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    maxLines = detailLines, overflow = TextOverflow.Ellipsis,
                )
            }
            if (extra != null) {
                Text(extra, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        avatar?.invoke()
        Chevron()
    }
}

@Composable
private fun GradePreview(grade: Grade, modifier: Modifier, avatar: (@Composable () -> Unit)?, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = open,
        modifier = modifier.heightIn(min = 70.dp),
        color = colors.surfaceContainer,
        shape = MaterialTheme.shapes.small,
    ) {
        Column(Modifier.padding(horizontal = 7.dp, vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val isNumber = grade.value.replace(',', '.').toDoubleOrNull() != null
            val value = if (isNumber && grade.outOf.isNotBlank()) grade.value + "/" + grade.outOf else grade.value
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                avatar?.invoke()
                Text(value.ifBlank { "—" }, style = MaterialTheme.typography.titleLarge, color = colors.primary)
            }
            Text(grade.subject, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun Chevron() {
    Icon(
        Icons.AutoMirrored.Outlined.KeyboardArrowRight, null,
        Modifier.size(18.dp), tint = LocalContentColor.current.copy(alpha = .8f),
    )
}

@Composable
private fun PreviewEmpty(message: String, avatar: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(message, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        avatar?.invoke()
    }
}

@Composable
private fun PreviewDivider() {
    HorizontalDivider(Modifier.padding(horizontal = 11.dp), color = MaterialTheme.colorScheme.outlineVariant)
}
