package com.smartnoti.assistant.util

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** 날짜/시간 표시 도우미 */
object DateText {
    private val DATE = DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN)
    private val DATE_YEAR = DateTimeFormatter.ofPattern("yyyy년 M월 d일 (E)", Locale.KOREAN)
    private val TIME = DateTimeFormatter.ofPattern("HH:mm")

    private val zone: ZoneId get() = ZoneId.systemDefault()

    /** 시간이 없으면 해당 날짜 23:59 로 저장해 기한순 정렬이 자연스럽게 되도록 한다 */
    fun toEpoch(date: LocalDate, time: LocalTime?): Long =
        date.atTime(time ?: LocalTime.of(23, 59)).atZone(zone).toInstant().toEpochMilli()

    fun toDateTime(ms: Long): LocalDateTime = Instant.ofEpochMilli(ms).atZone(zone).toLocalDateTime()

    fun formatDate(date: LocalDate): String =
        if (date.year == LocalDate.now().year) date.format(DATE) else date.format(DATE_YEAR)

    fun formatTime(time: LocalTime): String = time.format(TIME)

    fun due(dueAt: Long?, hasTime: Boolean): String {
        if (dueAt == null) return "기한 없음"
        val dt = toDateTime(dueAt)
        return if (hasTime) "${formatDate(dt.toLocalDate())} ${formatTime(dt.toLocalTime())}"
        else formatDate(dt.toLocalDate())
    }

    /** 오늘부터 기한까지 남은 일수 (음수면 지남) */
    fun daysLeft(dueAt: Long): Int =
        ChronoUnit.DAYS.between(LocalDate.now(), toDateTime(dueAt).toLocalDate()).toInt()

    fun dDayLabel(days: Int): String = when {
        days == 0 -> "D-day"
        days > 0 -> "D-$days"
        else -> "D+${-days}"
    }

    /** 알림을 받은 시각: 오늘이면 "14:05", 아니면 "11월 28일 (토) 14:05" */
    fun received(ms: Long): String {
        val at = toDateTime(ms)
        val time = at.toLocalTime().format(TIME)
        return if (at.toLocalDate() == LocalDate.now()) time else "${formatDate(at.toLocalDate())} $time"
    }
}
