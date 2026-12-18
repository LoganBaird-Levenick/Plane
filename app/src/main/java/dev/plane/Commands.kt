package dev.plane

import java.time.LocalDate

data class Agenda(val date: LocalDate, val after: Int = 9, val draft: Boolean = false, val minutes: Int = 60)
enum class Destination(val label: String, val pkg: String) {
    CLOCK("Clock","com.google.android.deskclock"),
    MAPS("Maps","com.google.android.apps.maps"),
    GMAIL("Gmail","com.google.android.gm"),
    MESSAGES("Messages","com.google.android.apps.messaging"),
    PHOTOS("Photos","com.google.android.apps.photos"),
    YOUTUBE("YouTube","com.google.android.youtube"),
    CALCULATOR("Calculator","com.google.android.calculator"),
    CAMERA("Camera","com.google.android.GoogleCamera"),
    CHROME("Chrome","com.android.chrome"),
    SPOTIFY("Spotify","com.spotify.music"),
    SETTINGS("Settings","com.android.settings")
}

sealed interface Task {
    data class Calendar(val request: Agenda): Task
    data class Launch(val app: Destination): Task
    data class Text(val value: String): Task
    data class Lookup(val query: String, val map: Boolean): Task
    data class Timer(val seconds: Int): Task
    data class Clarify(val question: String): Task
    enum class Watch : Task { SHOW, START, LAP, PAUSE, RESET, DRAFT, LAP_AND_DRAFT }
    data object DraftReview: Task
    data object Help: Task
    data object Pause: Task
    data object Stop: Task
    data object Resume: Task
    data object Unknown: Task
}

object Commands {
    private val numbers = "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen twenty".split(' ')
    private val negation = Regex("""\b(no|never|not|don't|dont|unless|if|without|avoid|instead of|when i say|what happens|do n't|only if)\b""")
    private val calendar = Regex("""\b(calendar|schedule|agenda|free time|available|free hour|free slot|availability|am i free|[0-9]+ minutes free)\b""")
    private val whenTime = Regex("""\b(?:after|from|starting at|at|to)\s+(\d{1,2}|[a-z]+)(?::(\d\d))?\s*(am|pm)?\b""")
    private val timer = Regex("""^(?:set |start )?(?:a |an )?(?:(?:timer for )?)(\d+|[a-z]+)[ -](seconds?|minutes?|hours?)(?: timer)?$""")
    private val open = Regex("""^(?:please )?(?:open|launch|go to) (?:the )?(?:google )?([a-z ]+?)(?: app)?(?: and | then |, |$)""")
    private val message = Regex("""^(?:please )?(?:draft|write|type|compose|text|note|say)(?:(?: me)? (?:a )?(?:message|text|note|draft))?(?: saying| that says| reading)?(?:\s*[:,-]\s*|\s+)(.+)$""", RegexOption.IGNORE_CASE)
    private val plan = Regex("""\b(draft|message|write|send|text)\b""")
    private fun number(value: String) = value.toIntOrNull() ?: numbers.indexOf(value)
    private fun normalize(text: String) = text.lowercase().replace('’','\'').trim().trimEnd('.', '?','!').replace(Regex("""\s+""")," ")
    private fun destination(text: String): Destination? {
        val word = open.find(text)?.groupValues?.get(1) ?: return null
        return Destination.entries.firstOrNull { it.label.lowercase() == word.replace("you tube","youtube").replace("g mail","gmail") }
    }

    // Only prefix-safe work. This never sends, starts a timer, shares or edits.
    fun prefix(text: String, today: LocalDate): Task? {
        val s = normalize(text)
        if (negation.containsMatchIn(s) || s.any { it == '"' || it == '“' } ||
            Regex("""\b(actually|wait|stop|cancel|instead|except|or)\b""").containsMatchIn(s)) return null
        if (s.startsWith("show ") || s.startsWith("find ") || s.startsWith("check ") || s.startsWith("open ")) {
            if (calendar.containsMatchIn(s) && Regex("""\b(today|tomorrow)('?s)?\b""").containsMatchIn(s))
                return Task.Calendar(Agenda(if ("tomorrow" in s) today.plusDays(1) else today))
        }
        return destination(s)?.takeIf { it in setOf(Destination.CLOCK, Destination.CALCULATOR) }?.let { Task.Launch(it) }
    }

    fun parse(raw: String, today: LocalDate, previous: Agenda? = null, hasDraft: Boolean = false): Task {
        val s = normalize(raw)
        if (s in listOf("stop","cancel","stop plane","stop listening","nevermind","never mind","end session")) return Task.Stop
        if (s in listOf("pause","wait","hold on")) return Task.Pause
        if (s in listOf("continue","resume")) return Task.Resume
        if (s in listOf("help","guide","what can you do","show commands","show me what you can do")) return Task.Help
        if (s in listOf("open draft","put it in messages","send","send it","send message","open in messages","share draft","send the message"))
            return if (hasDraft) Task.DraftReview else Task.Clarify("What should the message say?")
        if (s in listOf("write a message","draft a message","draft a text","new draft","new note","text","write a note")) return Task.Text("")
        if (s.startsWith("draft:") || s.startsWith("note:")) return Task.Text(raw.substringAfter(':').trim())
        if (negation.containsMatchIn(s) || s.contains('"') || s.contains('“'))
            return Task.Clarify("I paused. Tell me just the step you want me to take.")
        if (s.contains("stopwatch") || s.contains("stop watch") || s in listOf("lap","take a lap","record a lap","start it","draft lap","draft the lap","draft last lap","pause it") ||
            s.contains("lap time") || s.contains("take a lap")) {
            return when {
                "take a lap" in s && ("draft" in s || "note" in s) -> Task.Watch.LAP_AND_DRAFT
                "draft" in s || "note" in s || "lap time" in s -> Task.Watch.DRAFT
                "lap" in s -> Task.Watch.LAP
                "show" in s || "where" in s -> Task.Watch.SHOW
                "reset" in s -> Task.Watch.RESET
                "stop " in s && "stop watch" !in s || "pause" in s -> Task.Watch.PAUSE
                "start" in s -> Task.Watch.START
                else -> Task.Watch.SHOW
            }
        }
        val edit = previous != null && Regex("""^(actually|change|make|after|before|tomorrow|today|instead|draft it|text it|use )""").containsMatchIn(s)
        val quotedMessage = message.matchEntire(raw.trim())
        if (quotedMessage != null && !edit && !s.contains("free hour") && !s.contains("availability") && !s.contains("free time"))
            return Task.Text(quotedMessage.groupValues.last())
        if (calendar.containsMatchIn(s) || edit || Regex("""^(today|tomorrow) after """).containsMatchIn(s)) {
            if (Regex("""\b(monday|tuesday|wednesday|thursday|friday|saturday|sunday|week|yesterday|before|tonight|next month)\b""").containsMatchIn(s))
                return Task.Clarify("I can check today or tomorrow. Try “Tomorrow after 2 pm”.")
            val date = when {
                "tomorrow" in s -> today.plusDays(1)
                "today" in s -> today
                edit -> previous!!.date
                else -> today
            }
            val match = whenTime.findAll(s).lastOrNull()
            val hour = if (match == null) {
                if (Regex("""\b(after|from|at)\b""").containsMatchIn(s)) return Task.Clarify("What hour should I start from?")
                if (edit) previous!!.after else 9
            } else {
                val (v, minutes, meridiem) = match.destructured
                val h = number(v)
                if (h !in 0..23 || (minutes.isNotEmpty() && minutes != "00") || (meridiem.isNotEmpty() && h !in 1..12))
                    return Task.Clarify("Choose a whole hour, like 2 pm or 10 am.")
                when (meridiem) {
                    "am" -> h % 12
                    "pm" -> h % 12 + 12
                    else -> if (h in 1..7) h+12 else h
                }
            }
            val length = if ("half an hour" in s || "half hour" in s || "30 minute" in s || "thirty minute" in s) 30
                else if (edit) previous!!.minutes else 60
            return Task.Calendar(Agenda(date, hour, plan.containsMatchIn(s) || (edit && previous!!.draft), length))
        }
        if (s.contains("timer")) {
            val parsed = timer.matchEntire(s) ?: return Task.Clarify("How long? Try “Set a timer for five minutes”.")
            val n = number(parsed.groupValues[1])
            val scale = when (parsed.groupValues[2].first()) { 'h' -> 3600; 'm' -> 60; else -> 1 }
            if (n !in 1..(86400 / scale)) return Task.Clarify("Choose a duration up to 24 hours.")
            return Task.Timer(n * scale)
        }
        val lookup = Regex("""^(?:search (?:the web )?(?:for )?|look up |find |directions to |navigate to |map )(.+)$""").find(s)
        if (lookup != null) return Task.Lookup(lookup.groupValues[1],s.startsWith("map ") || s.startsWith("directions") || s.startsWith("navigate"))
        destination(s)?.let { return Task.Launch(it) }
        return Task.Unknown
    }
}

class StablePrefix {
    private var candidate: Task? = null
    private var since = 0L
    private var fired = false
    fun observe(next: Task?, millis: Long): Task? {
        if (fired) return null
        if (next != candidate) { candidate = next; since = millis; return null }
        if (next == null || millis - since < 120) return null
        fired = true
        return next
    }
}
