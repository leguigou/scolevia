package com.scolevia.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role as SemanticRole
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

internal val HomeworkDate = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRANCE)

private enum class HomeworkFilter(val label: String, val empty: String) {
    All("Tous", "Aucun devoir sur cette période."),
    Pending("À faire", "Aucun devoir à faire."),
    Done("Terminés", "Aucun devoir terminé."),
}

private enum class HomeworkTab(val label: String) {
    Assignments("Devoirs"), Journal("Cahier de textes"), Resources("Ressources"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeworkScreen(state: SchoolState, model: SchoolViewModel, modifier: Modifier) {
    var tab by rememberSaveable { mutableStateOf(HomeworkTab.Assignments) }
    val tabs = rememberSaveableStateHolder()
    Column(modifier) {
        PrimaryTabRow(selectedTabIndex = tab.ordinal) {
            HomeworkTab.entries.forEach { option ->
                Tab(selected = tab == option, onClick = { tab = option }, text = { Text(option.label) },
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val body = Modifier.weight(1f).fillMaxWidth()
        tabs.SaveableStateProvider(tab.name) {
            when (tab) {
                HomeworkTab.Assignments -> AssignmentList(state, model, body)
                HomeworkTab.Journal -> HomeworkLibrary(state, model, resources = false, modifier = body)
                HomeworkTab.Resources -> HomeworkLibrary(state, model, resources = true, modifier = body)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AssignmentList(state: SchoolState, model: SchoolViewModel, modifier: Modifier) {
    var filter by rememberSaveable { mutableStateOf(HomeworkFilter.All) }
    var past by rememberSaveable { mutableStateOf(false) }
    var collapsed by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var keptVisible by remember(state.learner?.id, past) { mutableStateOf(emptySet<String>()) }
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    val list = rememberLazyListState()
    LaunchedEffect(filter, past, state.learner?.id) { list.scrollToItem(0) }
    val assignments = (state.content as? SchoolContent.Agenda)?.items.orEmpty()
    val today = LocalDate.now()
    val dated = assignments.filter { entry ->
        if (past) entry.date in today.minusDays(HomeworkHistoryDays)..today.minusDays(1)
        else !entry.date.isBefore(today)
    }.groupBy(AgendaEntry::date)
    val dates = if (past) dated.keys.sortedDescending() else dated.keys.sorted()
    LazyColumn(modifier, state = list,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)) {
        if (state.session?.demo == true) item { DemoLabel() }
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(selected = !past, onClick = { past = false }, icon = {},
                    shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text("À venir") }
                SegmentedButton(selected = past, onClick = { past = true }, icon = {},
                    shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text("Précédents") }
            }
        }
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                HomeworkFilter.entries.forEachIndexed { index, option ->
                    SegmentedButton(selected = filter == option, onClick = {
                        if (filter != option) { keptVisible = emptySet(); filter = option }
                    },
                        shape = SegmentedButtonDefaults.itemShape(index, HomeworkFilter.entries.size),
                        icon = {}) { Text(option.label, maxLines = 1) }
                }
            }
        }
        state.error?.let { error -> item { DashboardError(error, model) } }
        when {
            state.loadingContent -> item { Loading("Chargement des devoirs…") }
            state.offline && state.content == null -> item { EmptyList("Aucun devoir enregistré sur ce téléphone.") }
            state.content != null -> {
                var hasVisible = false
                dates.forEach { date ->
                    val entries = dated.getValue(date)
                    val matching = entries.filter { entry ->
                        when (filter) {
                            HomeworkFilter.All -> true
                            HomeworkFilter.Pending -> !entry.done || entry.completionKey in keptVisible
                            HomeworkFilter.Done -> entry.done
                        }
                    }.toSet()
                    if (matching.isEmpty()) return@forEach
                    hasVisible = true
                    item(key = "date/$date") { HomeworkDay(date, entries.count(AgendaEntry::done), entries.size) }
                    for ((subject, group) in entries.groupBy { it.subject }) {
                        val visible = group.filter { it in matching }
                        if (visible.isEmpty()) continue
                        val key = "$date/$subject"
                        item(key = "subject/$key") {
                            val expanded = key !in collapsed
                            HomeworkGroup(subject.ifBlank { "Devoirs" }, group.count(AgendaEntry::done), group.size,
                                visible, expanded, state.avatarColors, onExpand = {
                                    collapsed = ArrayList(if (expanded) collapsed + key else collapsed - key)
                                }, onCheck = { entry, done ->
                                    if (filter == HomeworkFilter.Pending && done) keptVisible = keptVisible + entry.completionKey
                                    model.setHomeworkDone(entry, done)
                                }, onOpen = { selectedKey = it.completionKey })
                        }
                    }
                }
                if (!hasVisible) item {
                    EmptyList(if (past && dated.isEmpty()) "Aucun devoir sur les ${HomeworkHistoryDays} derniers jours." else filter.empty)
                }
            }
        }
    }
    assignments.firstOrNull { it.completionKey == selectedKey }?.let { entry ->
        HomeworkDetail(entry, model) { selectedKey = null }
    }
}

@Composable
private fun HomeworkDay(date: LocalDate, done: Int, total: Int) {
    val colors = MaterialTheme.colorScheme
    val relative = when (val days = ChronoUnit.DAYS.between(LocalDate.now(), date)) {
        -1L -> "Hier"
        0L -> "Aujourd’hui"
        1L -> "Demain"
        else -> if (days < 0) "Il y a ${-days} jours" else "Dans $days jours"
    }
    Row(Modifier.fillMaxWidth().padding(top = 9.dp, bottom = 1.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(date.format(HomeworkDate).replaceFirstChar { it.titlecase(Locale.FRANCE) },
                Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = colors.primary)
            Text(relative, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        Text("$done/$total terminés", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun HomeworkGroup(
    subject: String, done: Int, total: Int, entries: List<AgendaEntry>, expanded: Boolean, avatarColors: Map<String, Int>,
    onExpand: () -> Unit, onCheck: (AgendaEntry, Boolean) -> Unit,
    onOpen: (AgendaEntry) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < 0.5f
    val (icon, accent) = when {
        subject.startsWith("MATH", true) -> Icons.Outlined.Calculate to if (dark) Color(0xFF8DC8FF) else Color(0xFF1C5686)
        subject.startsWith("FRAN", true) -> Icons.AutoMirrored.Outlined.MenuBook to if (dark) Color(0xFFD5B5F8) else Color(0xFF674489)
        subject.startsWith("ANGLAIS", true) || subject.startsWith("ESPAGNOL", true) || subject.startsWith("ALLEMAND", true) ->
            Icons.Outlined.Translate to if (dark) Color(0xFFFFCEA0) else Color(0xFF855020)
        subject.startsWith("HISTOIRE", true) -> Icons.Outlined.Public to if (dark) Color(0xFFF2D28C) else Color(0xFF76540C)
        subject.startsWith("PHYSIQUE", true) || subject.startsWith("SCIENCES", true) ->
            Icons.Outlined.Science to if (dark) Color(0xFF80DAC9) else Color(0xFF126758)
        else -> Icons.AutoMirrored.Outlined.MenuBook to colors.onSecondaryContainer
    }
    val title = when {
        subject.equals("FRANCAIS", true) -> "Français"
        subject == subject.uppercase(Locale.FRANCE) -> subject.lowercase(Locale.FRANCE).replaceFirstChar { it.titlecase(Locale.FRANCE) }
        else -> subject
    }
    Surface(color = colors.surfaceContainerLow, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.fillMaxWidth()) {
            Surface(color = colors.surfaceContainerHigh) {
                Row(Modifier.fillMaxWidth().clickable(onClickLabel = if (expanded) "Replier les devoirs" else "Afficher les devoirs",
                    onClick = onExpand).heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = accent)
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = accent)
                    Text("$done/$total", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                    Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = null, modifier = Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                }
            }
            if (expanded) entries.forEach { entry ->
                HomeworkTask(entry, avatarColors, onOpen = { onOpen(entry) }) { onCheck(entry, it) }
            }
        }
    }
}

@Composable
private fun HomeworkTask(entry: AgendaEntry, avatarColors: Map<String, Int>, onOpen: () -> Unit, onCheck: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).semantics {
            contentDescription = if (entry.done) "Marquer le devoir à faire" else "Marquer le devoir terminé"
        }.toggleable(entry.done, role = SemanticRole.Checkbox, onValueChange = onCheck), contentAlignment = Alignment.Center) {
            Surface(Modifier.size(24.dp), shape = CircleShape,
                color = if (entry.done) colors.primary else Color.Transparent,
                border = if (entry.done) null else BorderStroke(1.dp, colors.outline)) {
                if (entry.done) Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(17.dp), tint = colors.onPrimary)
                }
            }
        }
        Row(Modifier.weight(1f).clickable(onClickLabel = "Ouvrir le devoir", onClick = onOpen).heightIn(min = 48.dp)
            .padding(start = 4.dp, end = 8.dp, top = 9.dp, bottom = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(entry.detail.ifBlank { if (entry.resources.isEmpty()) "Consigne indisponible" else "Voir les documents" },
                Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = if (entry.done) colors.onSurfaceVariant else colors.onSurface,
                textDecoration = if (entry.done) TextDecoration.LineThrough else TextDecoration.None)
            entry.learner?.let { LearnerAvatar(it, avatarColors[it.avatarKey] ?: 0, 24.dp) }
        }
    }
}
