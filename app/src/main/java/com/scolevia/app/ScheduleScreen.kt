package com.scolevia.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalTime
import java.time.Duration
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val DayLabel = DateTimeFormatter.ofPattern("EEE d", Locale.FRANCE)
private val FullDay = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRANCE)
private val DateLabel = DateTimeFormatter.ofPattern("d MMM", Locale.FRANCE)
private val ClockLabel = DateTimeFormatter.ofPattern("HH:mm", Locale.FRANCE)
private val SubjectColors = listOf(
    Color(0xFF299777), Color(0xFF3E92BF), Color(0xFFA275C5),
    Color(0xFFB78838), Color(0xFFCB6D84), Color(0xFF449EA4),
)
private const val MaxZoom = 2.6f
private const val MinutesPerHour = 60

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ScheduleScreen(
    state: SchoolState,
    model: SchoolViewModel,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val today = LocalDate.now()
    val date = state.scheduleDate
    val monday = date.schoolWeekStart()
    var week by rememberSaveable { mutableStateOf(false) }
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    var anchor by remember { mutableStateOf<Offset?>(null) }
    var selected by remember(state.learner?.id, date) { mutableStateOf<ScheduledLesson?>(null) }
    val schedule = state.content as? SchoolContent.Schedule
    val title = if (week) {
        "${monday.format(DateLabel)} – ${monday.plusDays(6).format(DateLabel)}"
    } else {
        date.format(FullDay).replaceFirstChar { it.titlecase(Locale.FRANCE) }
    }

    val page: (Long) -> Unit = { direction -> model.selectScheduleDate(date.plusDays(direction * if (week) 7L else 1L)) }
    Column(modifier.padding(horizontal = 12.dp).padding(top = 8.dp, bottom = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
                SegmentedButton(selected = !week, onClick = { week = false }, shape = SegmentedButtonDefaults.itemShape(0, 2)) {
                    Text("Jour")
                }
                SegmentedButton(selected = week, onClick = { week = true }, shape = SegmentedButtonDefaults.itemShape(1, 2)) {
                    Text("Semaine")
                }
            }
            Spacer(Modifier.width(6.dp))
            IconButton(onClick = { anchor = null; zoom = (zoom / 1.25f).coerceAtLeast(1f) }, enabled = zoom > 1f) {
                Icon(Icons.Outlined.ZoomOut, "Réduire le zoom")
            }
            IconButton(onClick = { anchor = null; zoom = (zoom * 1.25f).coerceAtMost(MaxZoom) }, enabled = zoom < MaxZoom) {
                Icon(Icons.Outlined.ZoomIn, "Agrandir le planning")
            }
        }
        Row(Modifier.fillMaxWidth().calendarGestures({ !state.busy }, page), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { page(-1) }, enabled = !state.busy) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, if (week) "Semaine précédente" else "Jour précédent")
            }
            Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center)
            IconButton(onClick = { page(1) }, enabled = !state.busy) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, if (week) "Semaine suivante" else "Jour suivant")
            }
            IconButton(onClick = { model.selectScheduleDate(today) }, enabled = !state.busy && date != today) {
                Icon(Icons.Outlined.Today, "Aujourd’hui")
            }
        }
        if (state.loadingContent) Loading("Chargement de l’emploi du temps…")
        if (state.error != null) {
            DashboardError(state.error, model)
        }
        if (state.offline && schedule == null) {
            EmptyList("Aucun emploi du temps enregistré pour cette semaine.")
        }
        if (schedule != null) {
            val dates = if (week) (0L..6L).map(monday::plusDays).filter { day ->
                day.dayOfWeek.value <= 5 || day == date || schedule.lessons.any { it.date == day }
            } else listOf(date)
            val lessons = schedule.lessons.filter { it.date in dates }
            key(state.learner?.id, if (week) monday else date, week) {
            ScheduleGrid(dates, date, today, lessons, schedule.slots,
                schedule.lessons.mapNotNull(ScheduledLesson::start), zoom, anchor, state.avatarColors, page, { point, factor ->
                    val next = (zoom * factor).coerceIn(1f, MaxZoom)
                    if (zoom != next) { anchor = point; zoom = next }
                }, onDay = { day -> model.selectScheduleDate(day); week = false }, onLesson = { selected = it })
            }
        }
    }
    selected?.let { lesson ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(if (lesson.activity) "Activité pédagogique" else lesson.subject) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (lesson.replacement) ScheduleBadge(lesson.notice)
                    Text(lesson.date.format(FullDay).replaceFirstChar { it.titlecase(Locale.FRANCE) })
                    Text(lesson.hours.ifBlank { "Horaire indisponible" })
                    lesson.learner?.let { LearnerAvatar(it, state.avatarColors[it.avatarKey] ?: 0, 28.dp) }
                    if (lesson.activity) {
                        ScheduleDetailField("Motif", lesson.subject)
                        ScheduleDetailField(lesson.audienceLabel.ifBlank { "Classe ou groupe" }, lesson.group)
                        val duration = if (lesson.start != null && lesson.end != null && lesson.end > lesson.start) {
                            val minutes = Duration.between(lesson.start, lesson.end).toMinutes()
                            "${minutes / 60} h ${(minutes % 60).toString().padStart(2, '0')}"
                        } else ""
                        ScheduleDetailField("Durée du créneau", duration)
                        ScheduleDetailField("Accompagnateurs", lesson.teacher)
                        ScheduleDetailField("Lieu", lesson.room)
                        if (lesson.inferredActivity) {
                            Text("Créneau reconstitué à partir du planning PRONOTE.", color = colors.onSurfaceVariant)
                        }
                        if (lesson.cancelled) Text(lesson.notice, color = colors.error)
                    } else {
                        if (lesson.room.isNotBlank()) Text("Salle · ${lesson.room}")
                        if (lesson.teacher.isNotBlank()) Text("Enseignant · ${lesson.teacher}")
                        if (lesson.group.isNotBlank()) Text("Groupe · ${lesson.group}")
                        if (lesson.notice.isNotBlank() && !lesson.replacement) {
                            Text(lesson.notice, color = if (lesson.cancelled) colors.error else colors.primary)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { selected = null }) { Text("Fermer") } },
        )
    }
}

@Composable
private fun ScheduleDetailField(label: String, value: String) {
    if (value.isBlank()) return
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ScheduleBadge(label: String, compact: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = CircleShape, color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
        Text(label, Modifier.padding(horizontal = if (compact) 3.dp else 6.dp, vertical = 1.dp),
            style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ScheduleGrid(
    dates: List<LocalDate>,
    date: LocalDate,
    today: LocalDate,
    lessons: List<ScheduledLesson>,
    schoolSlots: List<LocalTime>,
    weekStarts: List<LocalTime>,
    zoom: Float,
    anchor: Offset?,
    avatarColors: Map<String, Int>,
    onPage: (Long) -> Unit,
    onZoom: (Offset, Float) -> Unit,
    onDay: (LocalDate) -> Unit,
    onLesson: (ScheduledLesson) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val horizontal = rememberScrollState()
    val vertical = rememberScrollState()
    val timed = remember(lessons) { lessons.filter { it.start != null && it.end != null && it.end > it.start } }
    val untimed = remember(lessons) { lessons - timed.toSet() }
    val columns = remember(dates, timed) { dates.map { day -> layoutLessons(timed.filter { it.date == day }) } }
    val schoolMinutes = schoolSlots.ifEmpty { weekStarts }.map { it.minuteOfDay }
        .ifEmpty { ((8 * MinutesPerHour)..(18 * MinutesPerHour) step MinutesPerHour).toList() }
    val firstLesson = timed.minOfOrNull { it.start!!.minuteOfDay }
    val lastLesson = timed.maxOfOrNull { it.end!!.minuteOfDay }
    val firstMinute = listOfNotNull(schoolMinutes.minOrNull(), firstLesson).minOrNull() ?: 8 * MinutesPerHour
    val lastMinute = listOfNotNull(schoolMinutes.maxOrNull(), lastLesson, firstMinute + 60)
        .max().coerceAtMost(23 * MinutesPerHour + 59)
    val ticks = (schoolMinutes + firstMinute + lastMinute).distinct().sorted()
    val hourHeight = 62.dp * zoom
    fun minuteOffset(minute: Int) = hourHeight * ((minute - firstMinute) / MinutesPerHour.toFloat())
    val labelHeight = with(LocalDensity.current) { MaterialTheme.typography.labelSmall.lineHeight.toDp() }
    val labels = buildList {
        for (tick in ticks) {
            if (isEmpty() || minuteOffset(tick) - minuteOffset(last()) >= labelHeight + 3.dp) add(tick)
        }
    }
    val gridHeight = minuteOffset(lastMinute) + labelHeight + 4.dp
    val gutter = 46.dp
    val dayHeader = 48.dp
    var lastZoom by remember { mutableFloatStateOf(zoom) }

    BoxWithConstraints(
        Modifier.fillMaxSize().clip(MaterialTheme.shapes.medium).background(colors.surfaceContainerLowest),
    ) {
        val viewportWidth = (maxWidth - gutter).coerceAtLeast(1.dp)
        val dayWidth = if (dates.size == 1) viewportWidth else (viewportWidth / dates.size).coerceAtLeast(60.dp) * zoom
        val gridWidth = dayWidth * dates.size
        val density = LocalDensity.current
        val center = with(density) {
            Offset((gutter + viewportWidth / 2).toPx(), (dayHeader + (maxHeight - dayHeader) / 2).toPx())
        }
        val headerPx = with(density) { dayHeader.toPx() }
        val gutterPx = with(density) { gutter.toPx() }
        LaunchedEffect(zoom) {
            val factor = zoom / lastZoom
            if (factor != 1f) {
                val focus = anchor ?: center
                val x = (focus.x - gutterPx).coerceAtLeast(0f)
                val y = (focus.y - headerPx).coerceAtLeast(0f)
                val nextX = ((horizontal.value + x) * factor - x).roundToInt()
                val nextY = ((vertical.value + y) * factor - y).roundToInt()
                lastZoom = zoom
                if (dates.size > 1) horizontal.scrollTo(nextX.coerceIn(0, horizontal.maxValue))
                vertical.scrollTo(nextY.coerceIn(0, vertical.maxValue))
            }
        }
        Column(Modifier.fillMaxSize().calendarGestures({ distance ->
            if (distance > 0) horizontal.value <= 1 else horizontal.value >= horizontal.maxValue - 1
        }, onPage, onZoom)) {
            Row(Modifier.fillMaxWidth().height(dayHeader).background(colors.surfaceContainerLow)) {
                Box(Modifier.width(gutter).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    Text("Heure", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
                Row(Modifier.horizontalScroll(horizontal).width(gridWidth)) {
                    dates.forEach { day ->
                        val highlighted = day == today || day == date
                        val background = if (highlighted) colors.secondaryContainer else colors.surfaceContainerLow
                        val label = day.format(DayLabel).replaceFirstChar { it.titlecase(Locale.FRANCE) }
                        if (dates.size == 1) {
                            Box(Modifier.width(dayWidth).fillMaxHeight().background(background), contentAlignment = Alignment.Center) {
                                Text(label, style = MaterialTheme.typography.labelLarge)
                            }
                        } else {
                            Surface(onClick = { onDay(day) }, modifier = Modifier.width(dayWidth).fillMaxHeight(), color = background) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = colors.outlineVariant)
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(vertical)) {
                if (lessons.isEmpty()) {
                    Text(if (dates.size == 1) "Aucun cours prévu ce jour." else "Aucun cours prévu cette semaine.",
                        Modifier.padding(horizontal = 16.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyMedium)
                }
                Row {
                    Box(Modifier.width(gutter).height(gridHeight)) {
                        for (minute in labels) {
                            val label = LocalTime.of(minute / MinutesPerHour, minute % MinutesPerHour).format(ClockLabel)
                            Text(label, modifier = Modifier.align(Alignment.TopEnd)
                                .offset(y = minuteOffset(minute) + 1.dp).padding(end = 5.dp),
                                color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Row(Modifier.horizontalScroll(horizontal).width(gridWidth)) {
                        dates.forEachIndexed { index, day ->
                            val dayColor = if (day == today || day == date) {
                                lerp(colors.surfaceContainerLowest, colors.secondaryContainer, 0.26f)
                            } else colors.surfaceContainerLowest
                            Box(Modifier.width(dayWidth).height(gridHeight).background(dayColor)) {
                                Canvas(Modifier.matchParentSize()) {
                                    drawLine(colors.outlineVariant, Offset.Zero, Offset(0f, size.height))
                                    for (minute in ticks) {
                                        val y = minuteOffset(minute).toPx()
                                        drawLine(colors.outlineVariant, Offset(0f, y), Offset(size.width, y))
                                    }
                                }
                                columns[index].forEach { slot ->
                                    val lane = dayWidth / slot.lanes
                                    val top = minuteOffset(slot.lesson.start!!.minuteOfDay)
                                    val span = minuteOffset(slot.lesson.end!!.minuteOfDay) - top
                                    LessonTile(slot.lesson,
                                        Modifier.offset(x = lane * slot.lane, y = top).width(lane).height(span)
                                            .padding(horizontal = 1.dp, vertical = 1.dp),
                                        compact = lane < 100.dp,
                                        showTime = lane >= 106.dp && span >= 46.dp,
                                        showRoom = lane >= 106.dp && span >= 54.dp,
                                        avatarColors = avatarColors,
                                        onClick = { onLesson(slot.lesson) })
                                }
                            }
                        }
                    }
                }
                if (untimed.isNotEmpty()) {
                    Text("Horaires incomplets", Modifier.padding(12.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall)
                    untimed.forEach { lesson ->
                        TextButton(onClick = { onLesson(lesson) }, modifier = Modifier.padding(horizontal = 4.dp)) {
                            Text("${lesson.date.format(DayLabel)} · ${lesson.subject}")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Modifier.calendarGestures(
    canPage: (Float) -> Boolean,
    onPage: (Long) -> Unit,
    onZoom: ((Offset, Float) -> Unit)? = null,
): Modifier {
    val allowPage by rememberUpdatedState(canPage)
    val page by rememberUpdatedState(onPage)
    val zoom by rememberUpdatedState(onZoom)
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val slop = viewConfiguration.touchSlop
            var delta = Offset.Zero
            var paging = false
            var passedThrough = false
            var multiple = false
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.count { it.pressed } > 1) multiple = true
                if (multiple) {
                    if (event.changes.count { it.pressed && it.previousPressed } >= 2) {
                        val factor = event.calculateZoom()
                        if (factor.isFinite() && factor > 0f) zoom?.invoke(event.calculateCentroid(), factor)
                    }
                    if (zoom != null) event.changes.forEach { it.consume() }
                } else {
                    val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                    delta = pointer.position - down.position
                    val deciding = !paging && !passedThrough
                    if (deciding && abs(delta.x) > slop && abs(delta.x) > abs(delta.y) * 1.25f) {
                        paging = allowPage(delta.x)
                        passedThrough = !paging
                    } else if (deciding && abs(delta.y) > slop && abs(delta.y) >= abs(delta.x)) {
                        passedThrough = true
                    }
                    if (paging) pointer.consume()
                }
            } while (event.changes.any { it.pressed })
            if (paging && !multiple && abs(delta.x) >= 48.dp.toPx()) page(if (delta.x < 0f) 1L else -1L)
        }
    }
}

@Composable
private fun LessonTile(
    lesson: ScheduledLesson,
    modifier: Modifier,
    compact: Boolean,
    showTime: Boolean,
    showRoom: Boolean,
    avatarColors: Map<String, Int>,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val canceled = lesson.cancelled
    val tint = SubjectColors[Math.floorMod(lesson.subject.lowercase(Locale.ROOT).hashCode(), SubjectColors.size)]
    val background = when {
        canceled -> colors.errorContainer
        lesson.activity -> colors.surfaceContainerLow
        lesson.replacement -> colors.secondaryContainer
        else -> lerp(colors.surfaceContainerHigh, tint, 0.22f)
    }
    val foreground = if (canceled) colors.onErrorContainer else colors.onSurface
    val label = if (compact && lesson.subject == lesson.subject.uppercase(Locale.FRANCE)) {
        lesson.subject.lowercase(Locale.FRANCE).replaceFirstChar { it.titlecase(Locale.FRANCE) }
    } else lesson.subject
    val notice = lesson.notice
    val tileNotice = when {
        compact && lesson.replacement -> "Remplac."
        compact && lesson.activity && !canceled -> "Activité"
        else -> notice
    }
    val tileDescription = listOf(lesson.learner?.name.orEmpty(), lesson.subject, lesson.hours, notice, lesson.room)
        .filter(String::isNotBlank).joinToString(", ")
    val titleStyle = if (compact) MaterialTheme.typography.labelSmall.copy(
        lineBreak = LineBreak.Paragraph, hyphens = Hyphens.Auto, localeList = LocaleList("fr-FR"),
    ) else MaterialTheme.typography.labelMedium
    Surface(onClick = onClick, color = background, contentColor = foreground, shape = RoundedCornerShape(5.dp),
        border = if (lesson.activity && !canceled) BorderStroke(1.dp, colors.outlineVariant) else null,
        modifier = modifier.semantics { contentDescription = tileDescription }) {
        Column(Modifier.fillMaxSize().clip(RoundedCornerShape(5.dp)).padding(horizontal = 4.dp, vertical = 2.dp),
            verticalArrangement = if (lesson.activity) Arrangement.Center else Arrangement.Top) {
            if (lesson.replacement) {
                ScheduleBadge(tileNotice, compact)
            } else if (notice.isNotBlank()) {
                Text(tileNotice, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold,
                    color = if (canceled) foreground else colors.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else if (showTime) {
                Text(lesson.hours, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                lesson.learner?.let { LearnerAvatar(it, avatarColors[it.avatarKey] ?: 0, if (compact) 15.dp else 20.dp, describe = false) }
                Text(label, style = titleStyle, fontWeight = FontWeight.Bold,
                    maxLines = if (lesson.activity) 2 else if (notice.isNotBlank() || showRoom && lesson.room.isNotBlank()) 1 else if (showTime) 2 else 3,
                    overflow = TextOverflow.Ellipsis)
            }
            val detail = if (notice.isNotBlank() && showTime) lesson.hours else if (showRoom) lesson.room else ""
            if (detail.isNotBlank()) {
                Text(detail, style = MaterialTheme.typography.labelSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (lesson.activity && showRoom && lesson.teacher.isNotBlank()) {
                Text(lesson.teacher, style = MaterialTheme.typography.labelSmall,
                    color = if (canceled) foreground else colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private val LocalTime.minuteOfDay get() = hour * MinutesPerHour + minute
private val ScheduledLesson.hours get() = listOfNotNull(start, end).joinToString(" – ") { it.format(ClockLabel) }

private data class LessonSlot(val lesson: ScheduledLesson, val lane: Int, val lanes: Int)

private fun layoutLessons(lessons: List<ScheduledLesson>): List<LessonSlot> = buildList {
    val ends = mutableListOf<LocalTime>()
    val group = mutableListOf<Pair<ScheduledLesson, Int>>()
    fun finishGroup() {
        group.forEach { (lesson, lane) -> add(LessonSlot(lesson, lane, ends.size)) }
        ends.clear()
        group.clear()
    }
    for (lesson in lessons.sortedBy { it.start }) {
        val start = requireNotNull(lesson.start)
        val end = requireNotNull(lesson.end)
        if (ends.all { it <= start }) finishGroup()
        val free = ends.indexOfFirst { it <= start }
        val lane = if (free == -1) ends.size else free
        if (lane == ends.size) ends.add(end) else ends[lane] = end
        group.add(lesson to lane)
    }
    finishGroup()
}
