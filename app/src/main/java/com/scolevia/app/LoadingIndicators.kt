package com.scolevia.app

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun SchoolSyncCard(sync: SchoolSync, modifier: Modifier, dismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val phase = loadingPhase(duration = 1400)
    val section = when (sync.section) {
        Section.Grades -> "Notes et moyennes"
        Section.Homework -> "Devoirs et consignes"
        Section.Schedule -> "Emploi du temps"
        Section.Home -> "Informations scolaires"
    }
    Surface(modifier.widthIn(max = 350.dp), shape = MaterialTheme.shapes.large,
        color = colors.secondaryContainer,
        contentColor = colors.onSecondaryContainer, shadowElevation = 6.dp) {
        Row(Modifier.semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate }.drawBehind {
            val inset = 14.dp.toPx()
            val width = size.width - 2 * inset
            val height = 3.dp.toPx()
            val y = size.height - 8.dp.toPx() - height
            val radius = CornerRadius(height / 2)
            val segment = width / 3
            val offset = (1f - abs(2f * phase.value - 1f)) * (width - segment)
            drawRoundRect(colors.onSecondaryContainer.copy(alpha = .16f), Offset(inset, y), Size(width, height), radius)
            drawRoundRect(colors.primary, Offset(inset + offset, y), Size(segment, height), radius)
        }.padding(start = 14.dp, top = 6.dp, bottom = 13.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f, fill = false).semantics { liveRegion = LiveRegionMode.Polite }) {
                Text("Actualisation PRONOTE", style = MaterialTheme.typography.titleSmall)
                Text(listOfNotNull(section, sync.learnerName).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = dismiss) {
                Icon(Icons.Outlined.Close, "Masquer la progression")
            }
        }
    }
}

@Composable
internal fun Loading(label: String, detail: String? = null) {
    val colors = MaterialTheme.colorScheme
    val phase = loadingPhase(duration = 1150)
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate },
            contentAlignment = Alignment.Center) {
            Canvas(Modifier.matchParentSize()) {
                val stroke = 2.5.dp.toPx()
                val inset = Offset(stroke / 2, stroke / 2)
                val bounds = Size(size.width - stroke, size.height - stroke)
                drawCircle(colors.secondaryContainer)
                drawCircle(colors.outlineVariant, radius = bounds.width / 2, style = Stroke(stroke))
                drawArc(colors.primary, startAngle = phase.value * 360f - 90f, sweepAngle = 112f,
                    useCenter = false, topLeft = inset, size = bounds, style = Stroke(stroke, cap = StrokeCap.Round))
            }
            BirdMark(colors.primary, Modifier.size(20.dp))
        }
        if (detail == null) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.onSurface)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(label, style = MaterialTheme.typography.titleSmall, color = colors.onSecondaryContainer)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSecondaryContainer)
            }
        }
    }
}

@Composable
internal fun UpdateDownloadProgress(progress: Float?) {
    val colors = MaterialTheme.colorScheme
    val fraction = progress?.takeIf(Float::isFinite)?.coerceIn(0f, 1f)
    val verifying = fraction == 1f
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (verifying) "Vérification du fichier…" else "Téléchargement",
                Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.labelLarge)
            if (fraction != null) {
                Text("${(fraction * 100).roundToInt()} %", Modifier.clearAndSetSemantics {},
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), color = colors.primary)
            }
        }
        val eased = animateFloatAsState(fraction ?: 0f, tween(durationMillis = 160), label = "download progress")
        val phase = if (fraction == null) loadingPhase(duration = 1400) else null
        Canvas(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).semantics {
            contentDescription = "Progression du téléchargement"
            progressBarRangeInfo = fraction?.let { ProgressBarRangeInfo(it, 0f..1f) } ?: ProgressBarRangeInfo.Indeterminate
        }) {
            val radius = CornerRadius(size.height / 2)
            val track = lerp(colors.surfaceContainerLowest, colors.primary, 0.18f)
            drawRoundRect(track, cornerRadius = radius)
            val start = if (phase == null) 0f else (1f - abs(2f * phase.value - 1f)) * 0.66f * size.width
            val width = if (phase == null) eased.value * size.width else 0.34f * size.width
            if (width > 0f) {
                val fill = Brush.horizontalGradient(listOf(colors.primary, lerp(colors.primary, colors.onSurface, .17f)),
                    startX = start, endX = start + width)
                drawRoundRect(fill, topLeft = Offset(start, 0f), size = Size(width, size.height), cornerRadius = radius)
            }
        }
    }
}

@Composable
private fun loadingPhase(duration: Int) = rememberInfiniteTransition(label = "loading").animateFloat(
    initialValue = 0f, targetValue = 1f, animationSpec = infiniteRepeatable(tween(duration, easing = LinearEasing)),
    label = "loading phase",
)
