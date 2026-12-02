package com.scolevia.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.text.Collator
import java.util.Locale

internal fun LazyListScope.disciplineResults(
    results: List<Pair<Learner?, SchoolContent.Grades>>,
    colors: Map<String, Int>,
    expanded: String?,
    onExpand: (String?) -> Unit,
) {
    val alphabet = Collator.getInstance(Locale.FRANCE)
    results.forEach { (learner, data) ->
        if (learner != null) item {
            Row(Modifier.padding(top = 12.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                LearnerAvatar(learner, colors[learner.avatarKey] ?: 0, 28.dp)
                if (learner.group.isNotBlank()) Text(learner.group, style = MaterialTheme.typography.labelLarge)
            }
        }
        if (data.disciplines.isEmpty() && !data.overall.available) {
            item {
                Text(if (data.selected == null) "Période indisponible pour cet élève." else "Aucune discipline publiée pour cette période.",
                    Modifier.padding(vertical = 14.dp), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            item { DisciplineColumns() }
            data.disciplines.sortedWith { a, b -> alphabet.compare(a.name, b.name) }.forEach { discipline ->
                val key = "${learner?.avatarKey.orEmpty()}/${data.selected}/${discipline.id}/${discipline.name}"
                val isExpanded = expanded == key
                val matches = data.items.filter { grade ->
                    if (grade.subjectId.isNotBlank() && grade.subjectId == discipline.id) true
                    else grade.subject.equals(discipline.name, ignoreCase = true) &&
                        (grade.subjectId.isBlank() || data.disciplines.none { it.id == grade.subjectId })
                }
                item {
                    DisciplineEntry(discipline.name, discipline.coefficient, discipline.average,
                        expandable = matches.isNotEmpty(), expanded = isExpanded,
                        onExpand = { onExpand(if (isExpanded) null else key) })
                    if (isExpanded) {
                        Column(Modifier.padding(start = 16.dp, end = 8.dp, bottom = 8.dp)) {
                            matches.forEach { grade -> GradeRow(grade, null, colors, showSubject = false) }
                        }
                    }
                }
            }
            item {
                DisciplineEntry("Moyenne générale", "", data.overall, total = true)
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun DisciplineColumns() {
    val scheme = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.labelMedium
    Row(Modifier.fillMaxWidth().background(scheme.secondaryContainer).padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text("Discipline", Modifier.weight(1.7f), style = style, color = scheme.onSecondaryContainer)
        Text("Coeff.", Modifier.weight(0.55f), textAlign = TextAlign.End, style = style, color = scheme.onSecondaryContainer)
        Text("Élève", Modifier.weight(0.88f), textAlign = TextAlign.End, style = style, color = scheme.onSecondaryContainer)
        Text("Classe", Modifier.weight(0.88f), textAlign = TextAlign.End, style = style, color = scheme.onSecondaryContainer)
    }
}

@Composable
private fun DisciplineEntry(
    label: String,
    coefficient: String,
    average: GradeAverage,
    total: Boolean = false,
    expandable: Boolean = false,
    expanded: Boolean = false,
    onExpand: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val interaction = if (expandable) Modifier.clickable(
        onClickLabel = if (expanded) "Masquer les évaluations" else "Afficher les évaluations", onClick = onExpand,
    ) else Modifier
    val background = if (total) Modifier.background(scheme.surfaceContainerHigh) else Modifier
    HorizontalDivider(color = scheme.outlineVariant)
    Row(Modifier.fillMaxWidth().then(background).then(interaction).heightIn(min = 48.dp)
        .padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1.7f).padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium)
            if (expandable) Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                null, Modifier.size(15.dp), tint = scheme.onSurfaceVariant)
        }
        if (total) Spacer(Modifier.weight(0.55f)) else NumericCell(coefficient, "Coefficient", Modifier.weight(0.55f))
        NumericCell(average.student.withScale(average.outOf), "Moyenne de l’élève", Modifier.weight(0.88f),
            emphasize = total && average.student.isNotBlank())
        NumericCell(average.group.withScale(average.outOf), "Moyenne de la classe", Modifier.weight(0.88f))
    }
}

@Composable
private fun NumericCell(value: String, description: String, modifier: Modifier, emphasize: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    Text(value.ifBlank { "—" }, modifier.padding(start = 3.dp).clearAndSetSemantics {
        contentDescription = "$description ${value.ifBlank { "indisponible" }}"
    }, textAlign = TextAlign.End, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
        color = if (emphasize) scheme.primary else scheme.onSurfaceVariant,
        fontWeight = if (emphasize) FontWeight.Bold else FontWeight.Normal)
}

private fun String.withScale(scale: String): String = if (isBlank() || scale.isBlank()) this else "$this/$scale"
