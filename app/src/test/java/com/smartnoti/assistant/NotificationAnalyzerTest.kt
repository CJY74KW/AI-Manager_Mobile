package com.smartnoti.assistant

import com.smartnoti.assistant.analysis.NotificationAnalyzer
import com.smartnoti.assistant.data.Category
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class NotificationAnalyzerTest {
    private val zone = ZoneId.of("Asia/Seoul")
    // 수신 시각: 2026-11-22 (일) 10:00
    private val received = LocalDateTime.of(2026, 11, 22, 10, 0).atZone(zone).toInstant().toEpochMilli()

    private fun dt(ms: Long?): LocalDateTime =
        Instant.ofEpochMilli(ms!!).atZone(zone).toLocalDateTime()

    @Test
    fun submit_withExplicitDateAndTime() {
        val r = NotificationAnalyzer.analyze("[운영체제] 과제 공지", "운영체제 과제를 12월 1일 오후 6시까지 제출하세요.", received, zone)
        assertEquals(Category.SUBMIT, r.category)
        assertEquals("운영체제 과제 제출", r.title)
        assertTrue(r.hasTime)
        assertEquals(LocalDateTime.of(2026, 12, 1, 18, 0), dt(r.dueAt))
    }

    @Test
    fun schedule_relativeTomorrow() {
        val r = NotificationAnalyzer.analyze("[팀 프로젝트] 김민수", "내일 오후 3시에 팀 회의가 있습니다.", received, zone)
        assertEquals(Category.SCHEDULE, r.category)
        assertEquals("팀 회의", r.title)
        assertEquals(LocalDateTime.of(2026, 11, 23, 15, 0), dt(r.dueAt))
    }

    @Test
    fun request_noDue() {
        val r = NotificationAnalyzer.analyze("[팀 프로젝트] 이지은", "발표 자료 검토 부탁드립니다.", received, zone)
        assertEquals(Category.REQUEST, r.category)
        assertEquals("발표 자료 검토", r.title)
        assertNull(r.dueAt)
        assertFalse(r.hasTime)
    }

    @Test
    fun weekday_thisWeek_and_slashAndColon() {
        val r = NotificationAnalyzer.analyze("[자료구조]", "이번 주 금요일까지 실습 보고서를 업로드해 주세요.", received, zone)
        assertEquals(Category.SUBMIT, r.category)
        assertEquals("실습 보고서 업로드", r.title)
        assertEquals(LocalDateTime.of(2026, 11, 27, 23, 59), dt(r.dueAt)) // 11/22(일) 기준 다가오는 금요일
        assertFalse(r.hasTime)

        val r2 = NotificationAnalyzer.analyze("공지", "12/3 18:00 스터디 모임", received, zone)
        assertEquals(Category.SCHEDULE, r2.category)
        assertEquals(LocalDateTime.of(2026, 12, 3, 18, 0), dt(r2.dueAt))
    }

    @Test
    fun deadlineExtension_minutes() {
        val r = NotificationAnalyzer.analyze("[운영체제] 과제 공지", "운영체제 과제를 12월 3일 오후 11시 59분까지 제출하세요. (마감 연장)", received, zone)
        assertEquals("운영체제 과제 제출", r.title)
        assertEquals(LocalDateTime.of(2026, 12, 3, 23, 59), dt(r.dueAt))
    }

    @Test
    fun general_noKeywords() {
        val r = NotificationAnalyzer.analyze("[학과 사무실]", "기말고사 기간 도서관 운영 시간이 연장됩니다.", received, zone)
        assertEquals(Category.GENERAL, r.category)
        assertNull(r.dueAt)
    }

    @Test
    fun yearRollover() {
        val dec30 = LocalDateTime.of(2026, 12, 30, 9, 0).atZone(zone).toInstant().toEpochMilli()
        val r = NotificationAnalyzer.analyze("", "1월 3일까지 레포트 제출", dec30, zone)
        assertEquals(2027, dt(r.dueAt).year)
    }
}
