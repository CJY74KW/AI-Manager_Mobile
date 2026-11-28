package com.smartnoti.assistant

import com.smartnoti.assistant.util.DeviceCalendar
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class DeviceCalendarDaysTest {
    private val seoul = ZoneId.of("Asia/Seoul")
    private fun ms(d: Int, h: Int, zone: ZoneId) =
        LocalDateTime.of(2026, 12, d, h, 0).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun allDayEventUsesUtcAndExcludesEnd() {
        val days = DeviceCalendar.daysOf(ms(1, 0, ZoneOffset.UTC), ms(2, 0, ZoneOffset.UTC), true, seoul)
        assertEquals(listOf(LocalDate.of(2026, 12, 1)), days)
    }

    @Test
    fun timedEventEndingAtMidnightStaysOnOneDay() {
        val days = DeviceCalendar.daysOf(ms(1, 22, seoul), ms(2, 0, seoul), false, seoul)
        assertEquals(listOf(LocalDate.of(2026, 12, 1)), days)
    }

    @Test
    fun multiDayEventCoversEveryDay() {
        val days = DeviceCalendar.daysOf(ms(1, 9, seoul), ms(3, 10, seoul), false, seoul)
        assertEquals((1..3).map { LocalDate.of(2026, 12, it) }, days)
    }
}
