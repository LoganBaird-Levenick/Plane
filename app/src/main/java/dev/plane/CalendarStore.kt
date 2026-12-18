package dev.plane

import android.content.ContentResolver
import android.content.ContentUris
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Instances
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

data class CalendarChoice(val id: Long, val name: String)
data class Appointment(val label: String, val span: Span, val allDay: Boolean)
data class Schedule(
    val query: Agenda, val items: List<Appointment>, val free: Span?, val zone: ZoneId
) {
    fun time(value: Instant) = value.atZone(zone).format(DateTimeFormatter.ofPattern("h:mm a",Locale.US))
    fun interval(value: Span) = time(value.start) + " – " + time(value.end)
    val day: String get() = query.date.format(DateTimeFormatter.ofPattern("EEE, MMM d",Locale.US))
    fun draft() = free?.let { "I’m free on $day from ${time(it.start)} to ${time(it.end)}." }.orEmpty()
}

class CalendarStore(private val resolver: ContentResolver) {
    fun list(): List<CalendarChoice> {
        val result = mutableListOf<CalendarChoice>()
        val cols = arrayOf(Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME)
        checkNotNull(resolver.query(Calendars.CONTENT_URI, cols, "${Calendars.VISIBLE}=1",null,null)).use {
            while (it.moveToNext()) result.add(CalendarChoice(it.getLong(0),it.getString(1) ?: "Calendar"))
        }
        return result
    }

    fun read(query: Agenda, selection: Set<Long>, now: Instant = Instant.now()): Schedule {
        val zone = ZoneId.systemDefault()
        val start = query.date.atStartOfDay(zone).toInstant()
        val end = query.date.plusDays(1).atStartOfDay(zone).toInstant()
        val period = Span(start,end)
        val items = mutableListOf<Appointment>()
        val uri = Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(uri,start.minusSeconds(86400).toEpochMilli())
        ContentUris.appendId(uri,end.plusSeconds(86400).toEpochMilli())
        val columns = arrayOf(Instances.BEGIN, Instances.END, Instances.TITLE, Instances.ALL_DAY,
            Instances.STATUS, Instances.AVAILABILITY, Instances.CALENDAR_ID, Instances.SELF_ATTENDEE_STATUS)
        require(selection.isNotEmpty() && list().map { it.id }.containsAll(selection))
        checkNotNull(resolver.query(uri.build(),columns,null,null,null)).use {
            while (it.moveToNext()) {
                if (it.getLong(6) !in selection || it.getInt(4)==Instances.STATUS_CANCELED ||
                    it.getInt(5)==Instances.AVAILABILITY_FREE || it.getInt(7)==android.provider.CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue
                val allDay = it.getInt(3)!=0
                fun readInstant(column:Int): Instant {
                    val value = Instant.ofEpochMilli(it.getLong(column))
                    return if (allDay) value.atZone(ZoneOffset.UTC).toLocalDate().atStartOfDay(zone).toInstant() else value
                }
                val begin = readInstant(0)
                val finish = readInstant(1)
                if (begin >= finish) continue
                val span = Span(begin,finish)
                if (period.overlaps(span)) items += Appointment(it.getString(2)?.ifBlank { "Busy" } ?: "Busy",span,allDay)
            }
        }
        val nextMinute = now.plusSeconds(59).truncatedTo(java.time.temporal.ChronoUnit.MINUTES)
        val from = maxOf(query.date.atTime(query.after,0).atZone(zone).toInstant(), nextMinute)
        val until = query.date.atTime(18,0).atZone(zone).toInstant()
        val gap = if (from < until) firstSlot(Span(from,until),items.map { it.span },Duration.ofMinutes(query.minutes.toLong())) else null
        return Schedule(query,items.sortedBy { it.span.start },gap,zone)
    }
}
