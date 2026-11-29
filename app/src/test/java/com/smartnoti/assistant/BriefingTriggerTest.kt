package com.smartnoti.assistant

import com.smartnoti.assistant.briefing.Briefing
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.LocalTime

class BriefingTriggerTest {
    private val eight = LocalTime.of(8, 0)

    @Test
    fun beforeBriefingTimeFiresToday() {
        assertEquals(
            LocalDateTime.of(2026, 12, 1, 8, 0),
            Briefing.nextTrigger(LocalDateTime.of(2026, 12, 1, 6, 30), eight)
        )
    }

    @Test
    fun afterBriefingTimeFiresTomorrow() {
        assertEquals(
            LocalDateTime.of(2026, 12, 2, 8, 0),
            Briefing.nextTrigger(LocalDateTime.of(2026, 12, 1, 8, 0), eight)
        )
    }

    @Test
    fun monthEndRollsOver() {
        assertEquals(
            LocalDateTime.of(2027, 1, 1, 8, 0),
            Briefing.nextTrigger(LocalDateTime.of(2026, 12, 31, 21, 0), eight)
        )
    }
}
