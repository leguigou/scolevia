package com.scolevia.app

import java.time.Duration
import java.time.LocalTime

private val SchoolBreak = Duration.ofMinutes(30)

internal fun List<ScheduledLesson>.withOutingBlocks(): List<ScheduledLesson> =
    groupBy { it.date to it.learner }.values.flatMap { it.outingsForDay() }
        .sortedWith(compareBy(ScheduledLesson::date, ScheduledLesson::start, ScheduledLesson::subject))

private fun List<ScheduledLesson>.outingsForDay(): List<ScheduledLesson> {
    val timed = mapNotNull { it.timeRange() }
    val changes = timed.filter { !it.lesson.cancelled && (it.lesson.replacement || it.lesson.activity) }
    val covered = timed.filter { row ->
        row.lesson.cancelled && changes.any { it.start <= row.start && it.end >= row.end }
    }.mapTo(mutableSetOf()) { it.lesson }
    val remaining = timed.filterNot { it.lesson in covered }
    val cancelled = remaining.filter { row ->
        row.lesson.cancelled && !row.lesson.activity &&
            (row.isOutingMarker || row.lesson.status.isBlank() ||
                row.lesson.status.equals("Cours annulé", ignoreCase = true) ||
                row.lesson.status.equals("Annulé", ignoreCase = true))
    }.sortedBy { it.start }
    if (cancelled.none { it.isOutingMarker }) return filterNot { it in covered }

    val occupied = remaining - cancelled.toSet()
    val blocks = mutableListOf<ScheduledLesson>()
    val pending = mutableListOf<TimedLesson>()
    var lastEnd = LocalTime.MIN

    fun overlapsOtherEvent(start: LocalTime, end: LocalTime) =
        occupied.any { it.start < end && it.end > start }

    fun addBlock() {
        val first = pending.first()
        val start = first.start
        val end = pending.maxOf { it.end }
        blocks += ScheduledLesson(first.lesson.date, "Sortie pédagogique", start, end,
            room = "", teacher = "", group = "", status = "Activité pédagogique",
            learner = first.lesson.learner, activity = true, inferredActivity = true)
        cancelled.filter { it.start >= start && it.end <= end }.mapTo(covered) { it.lesson }
        pending.clear()
    }
    // Generic cancellations can connect outing markers, but never extend their outer bounds.
    for (row in cancelled) {
        if (pending.isNotEmpty() && (Duration.between(lastEnd, row.start) > SchoolBreak ||
                overlapsOtherEvent(pending.first().start, row.end))) {
            addBlock()
        }
        if (row.isOutingMarker && !overlapsOtherEvent(row.start, row.end)) {
            if (pending.isEmpty()) lastEnd = row.end
            pending += row
        }
        if (pending.isNotEmpty()) lastEnd = maxOf(lastEnd, row.end)
    }
    if (pending.isNotEmpty()) addBlock()
    return filterNot { it in covered } + blocks
}

private fun ScheduledLesson.timeRange() =
    if (start != null && end != null && end > start) TimedLesson(this, start, end) else null

private data class TimedLesson(val lesson: ScheduledLesson, val start: LocalTime, val end: LocalTime) {
    val isOutingMarker: Boolean get() = lesson.status.trim().equals("Sortie pédagogique", ignoreCase = true)
}
