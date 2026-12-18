package dev.plane

import java.time.LocalDate
import java.util.UUID

/**
 * One request can only return a plain answer or select one of these phone-owned
 * options. Never feed returned model prose to the command interpreter.
 */
internal class ModelChoice(day: LocalDate, private val question: String) {
    private val request = UUID.randomUUID().toString()
    private val entries = buildList<Pair<String,Task>> {
        add("Show local capabilities" to Task.Help)
        add("Open a blank draft" to Task.Text(""))
        add("Check today's schedule" to Task.Calendar(Agenda(day)))
        add("Check tomorrow's schedule" to Task.Calendar(Agenda(day.plusDays(1))))
        add("Draft a text with tomorrow's first available hour" to Task.Calendar(Agenda(day.plusDays(1), draft = true)))
        for (app in Destination.entries) add("Open ${app.label}" to Task.Launch(app))
    }

    fun prompt(): String = buildString {
        appendLine("If the user asks a question, reply normally in plain text.")
        appendLine("If the user wants an action below, return ONLY the corresponding option token, with no other text.")
        appendLine("The phone verifies all actions. Never claim success or invent an option.")
        entries.forEachIndexed { i, (label,_) -> appendLine("$request/$i = $label") }
        append("User request\n$question")
    }

    fun resolve(reply: String): Pair<String,Task>? {
        val token = reply.trim()
        return entries.withIndex().firstOrNull { token == "$request/${it.index}" }?.value
    }
}
