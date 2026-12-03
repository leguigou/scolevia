package com.scolevia.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.Collator
import java.time.LocalDate
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeworkLibrary(state: SchoolState, model: SchoolViewModel, resources: Boolean, modifier: Modifier) {
    var alternateOrder by rememberSaveable(resources) { mutableStateOf(false) }
    var selectedResource by remember(state.learner?.id) { mutableStateOf<CourseResource?>(null) }
    var selectedJournal by remember(state.learner?.id) { mutableStateOf<JournalEntry?>(null) }
    val list = rememberLazyListState()
    LaunchedEffect(resources, alternateOrder, state.learner?.id) { list.scrollToItem(0) }
    val agenda = state.content as? SchoolContent.Agenda
    val files = remember(agenda) { agenda?.listedResources().orEmpty() }
    val courseNotes = agenda?.journal.orEmpty()
    val waiting = state.loadingContent || state.sync?.section == Section.Homework && agenda?.journal == null
    val groups = remember(files, alternateOrder) {
        if (alternateOrder) files.groupBy { it.date?.label() ?: "Sans date" }.toList()
        else {
            val collator = Collator.getInstance(Locale.FRANCE)
            files.groupBy { it.subject.ifBlank { "Autres documents" } }.toList()
                .sortedWith { a, b -> collator.compare(a.first, b.first) }
        }
    }
    val days = remember(courseNotes, alternateOrder) {
        courseNotes.sortedWith(compareBy(JournalEntry::date, JournalEntry::time))
            .let { if (alternateOrder) it else it.asReversed() }
            .groupBy(JournalEntry::date)
    }
    LazyColumn(modifier, state = list, contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.session?.demo == true) item { DemoLabel() }
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(!alternateOrder, { alternateOrder = false },
                    SegmentedButtonDefaults.itemShape(0, 2), icon = {}) {
                    Text(if (resources) "Par matière" else "Plus récents")
                }
                SegmentedButton(alternateOrder, { alternateOrder = true },
                    SegmentedButtonDefaults.itemShape(1, 2), icon = {}) {
                    Text(if (resources) "Par date" else "Plus anciens")
                }
            }
        }
        state.error?.let { error -> item { DashboardError(error, model) } }
        if (waiting) {
            item { Loading(if (resources) "Chargement des ressources…" else "Chargement du cahier de textes…") }
        }
        if (resources) {
            if (files.isEmpty() && !waiting) item {
                EmptyList(if (agenda?.resources == null) "Ressources PRONOTE indisponibles." else "Aucune ressource publiée.")
            }
            for ((label, group) in groups) {
                item { LibraryHeading(label) }
                items(group.size) { index ->
                    val resource = group[index]
                    val date = if (alternateOrder) resource.subject else resource.date?.label().orEmpty()
                    LibraryRow(resource.file.name, date,
                        if (resource.file.downloadable) Icons.AutoMirrored.Outlined.InsertDriveFile else Icons.Outlined.Link,
                        resource.learner, state.avatarColors) { selectedResource = resource }
                }
            }
        } else {
            if (days.isEmpty() && !waiting) item {
                EmptyList(if (agenda?.journal == null) "Contenus de cours indisponibles." else "Aucun contenu de cours publié.")
            }
            for ((date, entries) in days) {
                item { LibraryHeading(date.label()) }
                items(entries.size) { index ->
                    val entry = entries[index]
                    val subtitle = listOf(entry.teacher, entry.title.ifBlank { entry.detail }).filter(String::isNotBlank).joinToString(" · ")
                    LibraryRow(entry.subject.ifBlank { "Contenu du cours" }, subtitle,
                        Icons.AutoMirrored.Outlined.MenuBook, entry.learner, state.avatarColors) { selectedJournal = entry }
                }
            }
        }
    }
    selectedResource?.let {
        SchoolDocumentDetail(it.file.name, it.date, it.subject, listOf(it.file), model) { selectedResource = null }
    }
    selectedJournal?.let {
        val detail = listOf(it.title, it.teacher, it.detail).filter(String::isNotBlank).distinct().joinToString("\n\n")
        SchoolDocumentDetail(it.subject.ifBlank { "Contenu du cours" }, it.date, detail,
            it.resources, model) { selectedJournal = null }
    }
}

private fun SchoolContent.Agenda.listedResources(): List<CourseResource> {
    val fromJournal = journal.orEmpty().flatMap { entry ->
        entry.resources.map { CourseResource(entry.subject, entry.date, it, entry.learner) }
    }
    val fromAssignments = items.flatMap { entry ->
        entry.resources.map { CourseResource(entry.subject, entry.assigned, it, entry.learner) }
    }
    return (resources.orEmpty() + fromJournal + fromAssignments)
        .sortedByDescending { it.date ?: LocalDate.MIN }
        .distinctBy { Triple(it.learner?.id, it.subject, it.file.id ?: it.file.url) }
}

private fun LocalDate.label() = format(HomeworkDate).replaceFirstChar { it.titlecase(Locale.FRANCE) }

@Composable
private fun LibraryHeading(label: String) {
    Text(label, Modifier.padding(top = 8.dp).semantics { heading() },
        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
}

@Composable
private fun LibraryRow(
    title: String, detail: String, icon: ImageVector, learner: Learner?, colors: Map<String, Int>, open: () -> Unit,
) {
    Surface(onClick = open, color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 11.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (detail.isNotBlank()) {
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            learner?.let { LearnerAvatar(it, colors[it.avatarKey] ?: 0, 24.dp) }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(18.dp))
        }
    }
}
