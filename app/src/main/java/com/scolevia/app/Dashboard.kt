package com.scolevia.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.School
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ShortDate = DateTimeFormatter.ofPattern("d MMM", Locale.FRANCE)
private val LongDate = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRANCE)

@Composable
internal fun Dashboard(state: SchoolState, model: SchoolViewModel, modifier: Modifier) {
    val session = state.session ?: return
    val learner = state.learner ?: return
    if (state.section == Section.Schedule) {
        ScheduleScreen(state, model, learner, session, modifier)
        return
    }
    val listState = rememberLazyListState()
    LaunchedEffect(learner.id, state.section, state.period) { listState.scrollToItem(0) }
    LazyColumn(
        modifier = modifier,
        state = listState,
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 24.dp),
    ) {
        item {
            LearnerHeader(learner, session, state.busy) { model.show(state.section, it) }
            if (session.demo) DemoLabel()
            Spacer(Modifier.height(9.dp))
        }
        when {
            state.busy -> item { Loading("Chargement depuis PRONOTE…") }
            state.error != null -> item { DashboardError(state.error, model) }
            else -> when (val content = state.content) {
                is SchoolContent.Grades -> {
                    if (content.periods.isNotEmpty()) item {
                        val selected = content.periods.firstOrNull { it.id == content.selected }?.name ?: "Période"
                        ChoiceMenu(selected, content.periods, { it.name }, enabled = true) { period ->
                            if (period.id != content.selected) model.show(Section.Grades, period = period.id)
                        }
                    }
                    if (content.items.isEmpty()) item { EmptyList("Aucune note publiée pour cette période.") }
                    items(content.items) { grade -> GradeRow(grade) }
                }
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
                        items(entries) { entry -> AgendaRow(entry) }
                    }
                }
                is SchoolContent.Schedule, null -> Unit
            }
        }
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
private fun LearnerHeader(learner: Learner, session: Session, busy: Boolean, onSelect: (Learner) -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
                    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.School, null, Modifier.size(21.dp))
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(learner.name, style = MaterialTheme.typography.titleLarge)
                    Text(
                        listOf(session.role.label, learner.group, learner.school).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            if (session.learners.size > 1) {
                ChoiceMenu("Changer d’enfant", session.learners, { it.name + " · " + it.group }, !busy) {
                    if (it.id != learner.id) onSelect(it)
                }
            }
        }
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
private fun GradeRow(grade: Grade) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(top = 7.dp))
    Row(
        Modifier.fillMaxWidth().padding(vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(grade.subject, style = MaterialTheme.typography.titleMedium)
            if (grade.title.isNotBlank()) Text(grade.title, style = MaterialTheme.typography.bodyMedium)
            Text(grade.date.format(ShortDate), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
private fun AgendaRow(entry: AgendaEntry) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(top = 7.dp))
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(entry.subject, style = MaterialTheme.typography.titleMedium)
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
