package dev.plane

import java.time.Duration
import java.time.Instant

data class Span(val start: Instant, val end: Instant) {
    init { require(start < end) }
    fun overlaps(other: Span) = start < other.end && other.start < end
}

fun firstSlot(window: Span, busy: List<Span>, duration: Duration): Span? {
    require(!duration.isNegative && !duration.isZero)
    var candidate = window.start
    for (event in busy.filter { it.overlaps(window) }.sortedBy { it.start }) {
        if (candidate.plus(duration) <= event.start) break
        candidate = maxOf(candidate, event.end)
    }
    val finish = candidate.plus(duration)
    return if (finish <= window.end) Span(candidate, finish) else null
}
