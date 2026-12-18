package dev.plane

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ModelChoiceTest {
    @Test fun selectsFromThisRequestOnly() {
        val day = LocalDate.of(2026,12,18)
        val req = ModelChoice(day,"Help with my day tomorrow")
        val token = req.prompt().lines().first { it.endsWith("Check tomorrow's schedule") }.substringBefore(" =")
        assertEquals(Task.Calendar(Agenda(day.plusDays(1))),req.resolve(token)?.second)
        assertNull(ModelChoice(day,"new goal").resolve(token))
        assertNull(req.resolve(token+"\nsend"))
        assertNull(req.resolve("send"))
        assertNull(req.resolve("open clock"))
    }
}
