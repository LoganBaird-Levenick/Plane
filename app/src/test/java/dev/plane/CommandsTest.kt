package dev.plane

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class CommandsTest {
    private val today = LocalDate.of(2026,12,17)
    @Test fun corrections() {
        val first = Commands.parse("Show me tomorrow’s schedule and draft a text with my first free hour after two",today) as Task.Calendar
        assertEquals(Agenda(today.plusDays(1),14,true),first.request)
        assertEquals(Task.Calendar(first.request.copy(after=15)),Commands.parse("Actually, make that after three",today, first.request))
    }
    @Test fun noPrematureEffects() {
        for (text in listOf("don't open Clock","if I say open Clock","send it","set a timer for five minutes",
            "open messages","open clock or calculator","open clock then cancel","what happens if I say open clock"))
            assertNull(text, Commands.prefix(text,today))
        val gate = StablePrefix()
        val action=Commands.prefix("open clock",today)
        assertEquals(Task.Launch(Destination.CLOCK),action)
        assertNull(gate.observe(action,10))
        assertNull(gate.observe(action,60))
        assertEquals(action,gate.observe(action,200))
        assertNull(gate.observe(action,400))
    }
    @Test fun supportedCommands() {
        assertEquals(Task.Text(""),Commands.parse("New draft",today))
        assertEquals(Task.Text("I’m on my way"),Commands.parse("Draft a message saying I’m on my way",today))
        assertEquals(Task.Timer(600),Commands.parse("Set a timer for 10 minutes",today))
        assertEquals(Task.Timer(300),Commands.parse("Set a timer for five minutes",today))
        assertEquals(Task.Lookup("the airport", true),Commands.parse("Directions to the airport",today))
        assertTrue(Commands.parse("send it",today) is Task.Clarify)
        assertEquals(Task.Stop,Commands.parse("stop",today))
    }
    @Test fun pairOnlyToPrivateAddresses() {
        val tail = ":8765:"+"a".repeat(64)+":"+"B".repeat(43)
        assertEquals("192.168.1.123", Pairing.parse("plane:192.168.1.123"+tail).ip)
        for (ip in listOf("1.2.3.4","127.0.0.1","example.org","192.168.1.1/foo")) {
            assertThrows(IllegalArgumentException::class.java) { Pairing.parse("plane:"+ip+tail) }
        }
    }
}
