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
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Menu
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
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val HeaderDate = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRANCE)
private val DueDate = DateTimeFormatter.ofPattern("d MMM", Locale.FRANCE)
private val LessonTime = DateTimeFormatter.ofPattern("HH:mm", Locale.FRANCE)
private val MenuSections = listOf(Section.Home, Section.Schedule, Section.Homework, Section.Grades)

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
                    if (session.role == Role.Parent) {
                        DrawerLink("Mes enfants", Icons.Outlined.Groups, false, !state.busy) {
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
                SchoolHeader(
                    section = state.section, busy = state.busy,
                    openMenu = { scope.launch { drawer.open() } }, refresh = model::refresh,
                )
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                val viewport = Modifier.widthIn(max = 680.dp).fillMaxSize()
                if (state.section == Section.Home) {
                    HomeContent(state, model, viewport, offer, openUpdates)
                } else {
                    Dashboard(state, model, viewport)
                }
            }
        }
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
        AlertDialog(
            onDismissRequest = { showChildren = false },
            title = { Text("Mes enfants") },
            text = {
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    for (learner in session.learners) {
                        ListItem(
                            headlineContent = { Text(learner.name) },
                            supportingContent = if (learner.group.isNotBlank()) { { Text(learner.group) } } else null,
                            leadingContent = { Icon(Icons.Outlined.PersonOutline, null, tint = colors.primary) },
                            modifier = Modifier.clip(MaterialTheme.shapes.small).clickable {
                                showChildren = false
                                model.selectHome(learner)
                            },
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showChildren = false }) { Text("Fermer") } },
        )
    }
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
private fun SchoolHeader(section: Section, busy: Boolean, openMenu: () -> Unit, refresh: () -> Unit) {
    val brand = LocalBrand.current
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
                        BirdMark(brand.bird, Modifier.size(29.dp))
                        Text(
                            "scolévia", Modifier.weight(1f).padding(start = 7.dp),
                            style = MaterialTheme.typography.titleLarge,
                        )
                        IconButton(onClick = refresh, enabled = !busy) {
                            Icon(Icons.Outlined.Refresh, "Actualiser")
                        }
                    }
                    Column(
                        Modifier.fillMaxWidth().padding(start = 17.dp, end = 17.dp, top = 3.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            if (section == Section.Home) "Bonjour !" else section.label,
                            style = MaterialTheme.typography.headlineMedium,
                            modifier = Modifier.semantics { heading() },
                        )
                        if (section == Section.Home) {
                            val label = LocalDate.now().format(HeaderDate).replaceFirstChar { it.titlecase(Locale.FRANCE) }
                            Text(label, style = MaterialTheme.typography.bodyMedium, color = brand.headerDetail)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeContent(
    state: SchoolState,
    model: SchoolViewModel,
    modifier: Modifier,
    offer: AvailableUpdate?,
    openUpdates: () -> Unit,
) {
    val session = state.session ?: return
    val selected = state.homeLearner
    val showNames = session.learners.size > 1 && selected == null
    val overview = state.overview.orEmpty().filter { selected == null || it.learner.id == selected.id }
    val today = LocalDate.now()
    val todayLessons = overview.flatMap { child ->
        child.schedule.orEmpty().filter { it.date == today }.map { child.learner to it }
    }.sortedBy { it.second.start }
    val canceled = todayLessons.firstOrNull { it.second.status == "Annulé" }
    val topLessons = todayLessons.filter { it.second.status != "Annulé" }.take(2)
    val latestGrades = overview.flatMap { child ->
        child.grades.orEmpty().map { child.learner to it }
    }.sortedByDescending { it.second.date }.take(2)
    val homework = overview.flatMap { child ->
        child.homework.orEmpty().filter { it.status != "Fait" }.map { child.learner to it }
    }.sortedBy { it.second.date }.take(2)

    LazyColumn(
        modifier,
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        if (offer != null) item { UpdateBanner(offer, openUpdates) }
        item {
            if (session.learners.size > 1) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    ChildChip("Tous", Icons.Outlined.Groups, selected == null, !state.busy) { model.selectHome(null) }
                    for (child in session.learners) {
                        ChildChip(child.shortName(), Icons.Outlined.PersonOutline, selected?.id == child.id, !state.busy) {
                            model.selectHome(child)
                        }
                    }
                }
            } else {
                val learner = session.learners.first()
                Text(
                    listOf(learner.name, learner.group).filter { it.isNotBlank() }.joinToString(" · "),
                    Modifier.padding(horizontal = 2.dp, vertical = 7.dp),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            if (session.demo) DemoLabel()
        }
        when {
            state.busy -> item { Loading("Chargement depuis PRONOTE…") }
            state.error != null -> item { DashboardError(state.error, model) }
            else -> {
                if (canceled != null) item {
                    val (learner, lesson) = canceled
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
                                listOf("Cours annulé", lesson.subject, learner.shortName().takeIf { showNames })
                                    .filterNotNull().joinToString(" · "),
                                Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                            )
                            Chevron()
                        }
                    }
                }
                item {
                    OverviewPanel("Aujourd’hui", Section.Schedule.icon, { model.show(Section.Schedule) }) {
                        if (topLessons.isEmpty()) {
                            val message = when {
                                overview.all { it.schedule == null } -> "Emploi du temps indisponible."
                                canceled != null -> "Aucun autre cours aujourd’hui."
                                else -> "Aucun cours aujourd’hui."
                            }
                            PreviewEmpty(message)
                        }
                        topLessons.forEachIndexed { index, (learner, entry) ->
                            if (index > 0) PreviewDivider()
                            PreviewLine(
                                label = entry.subject,
                                date = entry.start?.format(LessonTime).orEmpty(),
                                learner = learner.shortName().takeIf { showNames },
                                open = { model.show(Section.Schedule, learner) },
                            )
                        }
                    }
                }
                item {
                    OverviewPanel("Dernières notes", Section.Grades.icon, { model.show(Section.Grades) }) {
                        if (latestGrades.isEmpty()) {
                            PreviewEmpty(if (overview.all { it.grades == null }) "Notes indisponibles." else "Aucune note publiée pour cette période.")
                        } else {
                            Row(Modifier.fillMaxWidth().padding(7.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                for ((learner, grade) in latestGrades) {
                                    GradePreview(grade, learner.shortName().takeIf { showNames }, Modifier.weight(1f)) {
                                        model.show(Section.Grades, learner)
                                    }
                                }
                            }
                        }
                    }
                }
                item {
                    OverviewPanel("Devoirs à venir", Icons.AutoMirrored.Outlined.Assignment, { model.show(Section.Homework) }) {
                        if (homework.isEmpty()) {
                            PreviewEmpty(if (overview.all { it.homework == null }) "Cahier de textes indisponible." else "Aucun devoir à venir.")
                        }
                        homework.forEachIndexed { index, (learner, entry) ->
                            if (index > 0) PreviewDivider()
                            PreviewLine(
                                label = entry.subject,
                                date = entry.date.format(DueDate),
                                learner = learner.shortName().takeIf { showNames },
                                open = { model.show(Section.Homework, learner) },
                                detail = entry.detail,
                            )
                        }
                    }
                }
            }
        }
    }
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
private fun ChildChip(label: String, icon: ImageVector, selected: Boolean, enabled: Boolean, click: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    FilterChip(
        selected = selected,
        onClick = click,
        enabled = enabled,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(icon, null, Modifier.size(16.dp)) },
        modifier = Modifier.heightIn(min = 48.dp),
        shape = MaterialTheme.shapes.small,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = colors.surfaceContainerLowest,
            selectedContainerColor = colors.primaryContainer,
            selectedLabelColor = colors.onPrimaryContainer,
            selectedLeadingIconColor = colors.onPrimaryContainer,
            iconColor = colors.primary,
        ),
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
private fun PreviewLine(label: String, date: String, learner: String?, open: () -> Unit, detail: String? = null) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = open).heightIn(min = 48.dp).padding(horizontal = 11.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(5.dp).background(colors.primary, CircleShape))
        Text(date, Modifier.widthIn(min = 45.dp), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            val secondary = listOfNotNull(learner, detail?.trim()?.takeIf { it.isNotBlank() }).joinToString(" · ")
            if (secondary.isNotBlank()) {
                Text(
                    secondary, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Chevron()
    }
}

@Composable
private fun GradePreview(grade: Grade, learner: String?, modifier: Modifier, open: () -> Unit) {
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
            Text(value.ifBlank { "—" }, style = MaterialTheme.typography.titleLarge, color = colors.primary)
            Text(grade.subject, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
            if (learner != null) {
                Text(learner, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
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
private fun PreviewEmpty(message: String) {
    Text(
        message, Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 12.dp),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun PreviewDivider() {
    HorizontalDivider(Modifier.padding(horizontal = 11.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

private fun Learner.shortName(): String {
    val words = name.trim().split(Regex("\\s+"))
    val givenNames = words.dropWhile { word -> word.none(Char::isLowerCase) }
    return givenNames.firstOrNull() ?: name
}
