package dev.plane

import java.time.Duration
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class AvailabilityTest {
    private fun at(min: Long) = Instant.EPOCH.plusSeconds(min * 60)
    private fun span(a: Long, b: Long) = Span(at(a), at(b))
    private val hour = Duration.ofHours(1)
    @Test fun combinesAndClips() {
        assertEquals(span(80,140), firstSlot(span(0,180),
            listOf(span(15,80),span(-50,20),span(8,10),span(160,250)),hour))
    }
    @Test fun exactEdges() {
        assertEquals(span(0,60), firstSlot(span(0,120), listOf(span(60,120)), hour))
        assertNull(firstSlot(span(0,120), listOf(span(-60,240)), hour))
        assertNull(firstSlot(span(0,59), emptyList(), hour))
    }
}
