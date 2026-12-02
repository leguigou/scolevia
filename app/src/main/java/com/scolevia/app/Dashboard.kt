package com.scolevia.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.text.Collator
import java.util.Locale

private val ShortDate = DateTimeFormatter.ofPattern("d MMM", Locale.FRANCE)
private val LongDate = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRANCE)

@Composable
internal fun Dashboard(state: SchoolState, model: SchoolViewModel, modifier: Modifier) {
    val session = state.session ?: return
    if (state.section == Section.Schedule) {
        ScheduleScreen(state, model, modifier)
        return
    }
    val listState = rememberLazyListState()
    var bySubject by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.learner?.id, state.section, state.period, bySubject) { listState.scrollToItem(0) }
    LazyColumn(
        modifier = modifier,
        state = listState,
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 24.dp),
    ) {
        if (session.demo) item { DemoLabel() }
        when {
            state.busy -> item { Loading("Chargement depuis PRONOTE…") }
            state.error != null -> item { DashboardError(state.error, model) }
            else -> when (val content = state.content) {
                is SchoolContent.Grades -> gradeResults(listOf(null to content), state, model, bySubject) { bySubject = it }
                is SchoolContent.FamilyGrades -> gradeResults(content.children, state, model, bySubject) { bySubject = it }
                is SchoolContent.Agenda -> {
                    item {
                        Text(
                            "Aujourd’hui et les six prochains jours",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(bottom = 10.dp),
                        )
                    }
                    if (content.items.isEmpty()) item {
                        EmptyList("Aucun devoir sur cette période.")
                    }
                    content.items.groupBy { it.date }.forEach { (date, entries) ->
                        item {
                            Text(
                                date.format(LongDate).replaceFirstChar { it.titlecase(Locale.FRANCE) },
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(top = 14.dp, bottom = 2.dp).semantics { heading() },
                            )
                        }
                        items(entries) { entry -> AgendaRow(entry, state.avatarColors) }
                    }
                }
                is SchoolContent.Schedule, null -> Unit
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.gradeResults(
    results: List<Pair<Learner?, SchoolContent.Grades>>,
    state: SchoolState,
    model: SchoolViewModel,
    bySubject: Boolean,
    onSort: (Boolean) -> Unit,
) {
    val periods = results.flatMap { it.second.periods }.distinctBy { it.name }
    val names = results.mapNotNull { (_, data) -> data.periods.firstOrNull { it.id == data.selected }?.name }.distinct()
    val grades = results.flatMap { (learner, data) -> data.items.map { learner to it } }.sortedByDescending { it.second.received }
    if (periods.isNotEmpty()) item {
        ChoiceMenu(names.singleOrNull() ?: "Période", periods, { it.name }, enabled = true) { period ->
            if (names.singleOrNull() != period.name) model.show(Section.Grades, period = period.name)
        }
    }
    item { GradeSort(bySubject, onSort) }
    val averages = results.filter { it.second.overall.available }
    if (averages.isNotEmpty()) item {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.medium) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Moyenne générale", style = MaterialTheme.typography.titleSmall)
                averages.forEach { (child, data) -> AverageLine(data.overall, child, state.avatarColors) }
            }
        }
    }
    if (bySubject) {
        val groups = grades.groupBy { it.second.subject }
        val subjects = (groups.keys + results.flatMap { it.second.subjects.keys }).sortedWith(Collator.getInstance(Locale.FRANCE))
        subjects.forEach { subject ->
            item {
                Text(subject, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 16.dp, bottom = 4.dp).semantics { heading() })
                results.forEach { (child, data) -> data.subjects[subject]?.let { AverageLine(it, child, state.avatarColors) } }
            }
            items(groups[subject].orEmpty()) { (child, grade) -> GradeRow(grade, child, state.avatarColors, showSubject = false) }
        }
    } else {
        items(grades) { (child, grade) -> GradeRow(grade, child, state.avatarColors) }
    }
    if (grades.isEmpty()) item { EmptyList("Aucune note publiée pour cette période.") }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GradeSort(bySubject: Boolean, onSort: (Boolean) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        SegmentedButton(selected = !bySubject, onClick = { onSort(false) }, shape = SegmentedButtonDefaults.itemShape(0, 2)) {
            Text("Récentes")
        }
        SegmentedButton(selected = bySubject, onClick = { onSort(true) }, shape = SegmentedButtonDefaults.itemShape(1, 2)) {
            Text("Par matière")
        }
    }
}

@Composable
private fun AverageLine(average: GradeAverage, learner: Learner?, colors: Map<String, Int>) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (learner != null) LearnerAvatar(learner, colors[learner.avatarKey] ?: 0, 24.dp)
        val scale = if (average.outOf.isBlank()) "" else "/${average.outOf}"
        val labels = listOfNotNull(
            average.student.takeIf(String::isNotBlank)?.let { "Élève $it$scale" },
            average.group.takeIf(String::isNotBlank)?.let { "Classe $it$scale" },
        )
        Text(labels.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun DashboardError(error: String, model: SchoolViewModel) {
    ErrorMessage(error)
    if (error == "expired") {
        TextButton(onClick = model::disconnect) { Text("Revenir à la connexion") }
    } else {
        TextButton(onClick = model::refresh) { Text("Réessayer") }
    }
}

@Composable
internal fun <T> ChoiceMenu(label: String, choices: List<T>, name: (T) -> String, enabled: Boolean, select: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(
            onClick = { expanded = true }, enabled = enabled,
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Outlined.ArrowDropDown, null, Modifier.size(20.dp))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            choices.forEach { item ->
                DropdownMenuItem(text = { Text(name(item)) }, onClick = { expanded = false; select(item) })
            }
        }
    }
}

@Composable
private fun GradeRow(grade: Grade, learner: Learner?, colors: Map<String, Int>, showSubject: Boolean = true) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(top = 7.dp))
    Row(
        Modifier.fillMaxWidth().padding(vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (learner != null) LearnerAvatar(learner, colors[learner.avatarKey] ?: 0, 26.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (showSubject) Text(grade.subject, style = MaterialTheme.typography.titleMedium)
            if (grade.title.isNotBlank()) Text(grade.title, style = MaterialTheme.typography.bodyMedium)
            Text(grade.date.format(ShortDate), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (grade.classAverage.isNotBlank()) {
                val scale = if (grade.outOf.isBlank()) "" else "/${grade.outOf}"
                Text("Moyenne de la classe ${grade.classAverage}$scale", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ) {
            val isNumber = grade.value.replace(',', '.').toDoubleOrNull() != null
            Column(
                Modifier.widthIn(min = 54.dp, max = 96.dp).padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(grade.value.ifBlank { "—" }, style = MaterialTheme.typography.titleMedium)
                if (isNumber && grade.outOf.isNotBlank()) {
                    Text("/ " + grade.outOf, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun AgendaRow(entry: AgendaEntry, colors: Map<String, Int>) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(top = 7.dp))
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            entry.learner?.let { LearnerAvatar(it, colors[it.avatarKey] ?: 0, 26.dp) }
            Text(entry.subject, style = MaterialTheme.typography.titleMedium)
        }
        if (entry.detail.isNotBlank()) Text(entry.detail, style = MaterialTheme.typography.bodyMedium)
        val metadata = listOf(entry.time, entry.status).filter { it.isNotBlank() }.joinToString(" · ")
        if (metadata.isNotBlank()) {
            Text(metadata, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun EmptyList(message: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
    ) {
        Text(message, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
