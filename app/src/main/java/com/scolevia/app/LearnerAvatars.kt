package com.scolevia.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.Locale

private data class AvatarTone(val label: String, val background: Color, val content: Color)

private val tones = listOf(
    AvatarTone("Menthe", Color(0xFFBFE9DA), Color(0xFF0B3B30)),
    AvatarTone("Bleu", Color(0xFFCBE6FF), Color(0xFF133950)),
    AvatarTone("Abricot", Color(0xFFFFDEC2), Color(0xFF59301B)),
    AvatarTone("Lilas", Color(0xFFE7D9FC), Color(0xFF453060)),
    AvatarTone("Rose", Color(0xFFF9D1DC), Color(0xFF612E43)),
    AvatarTone("Turquoise", Color(0xFFB8ECE8), Color(0xFF123F40)),
)

@Composable
internal fun AvatarFilters(state: SchoolState, onToggle: (Learner) -> Unit, modifier: Modifier = Modifier) {
    val learners = state.session?.learners.orEmpty()
    val ink = LocalBrand.current.onHeader
    Row(modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        learners.forEach { child ->
            val selected = state.learner?.id == child.id
            Box(Modifier.size(48.dp)
                .toggleable(selected, enabled = !state.busy && learners.size > 1, role = Role.Checkbox) { onToggle(child) }
                .semantics { contentDescription = "Filtrer pour ${child.name}" },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(40.dp).border(if (selected) 2.dp else 1.dp,
                        if (selected) ink else ink.copy(alpha = 0.26f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    LearnerAvatar(child, state.avatarColors[child.avatarKey] ?: 0, 32.dp, describe = false)
                }
            }
        }
    }
}

@Composable
internal fun LearnerAvatar(learner: Learner, color: Int, size: Dp, describe: Boolean = true) {
    val tone = tones[Math.floorMod(color, tones.size)]
    val photo = learner.photo
    val description = if (describe) Modifier.semantics { contentDescription = learner.name } else Modifier
    Box(Modifier.size(size).clip(CircleShape).background(tone.background).then(description), contentAlignment = Alignment.Center) {
        if (photo != null) {
            Image(photo.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Text(learner.firstName.trim().take(1).uppercase(Locale.FRANCE).ifEmpty { "?" },
                color = tone.content, style = if (size >= 32.dp) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
internal fun AvatarSettings(state: SchoolState, onColor: (Learner, Int) -> Unit, dismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Couleurs des avatars") },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                state.session?.learners.orEmpty().filter { it.photo == null }.forEach { learner ->
                    val selected = Math.floorMod(state.avatarColors[learner.avatarKey] ?: 0, tones.size)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        LearnerAvatar(learner, selected, 32.dp, describe = false)
                        Text(learner.name, style = MaterialTheme.typography.bodyMedium)
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        tones.forEachIndexed { index, tone ->
                            Box(Modifier.size(48.dp).semantics { contentDescription = "${tone.label}, ${learner.name}" }
                                .selectable(index == selected, role = Role.RadioButton) { onColor(learner, index) },
                                contentAlignment = Alignment.Center) {
                                Box(Modifier.size(32.dp).clip(CircleShape).background(tone.background)
                                    .border(if (index == selected) 3.dp else 1.dp,
                                        if (index == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                        CircleShape))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text("Fermer") } },
    )
}
