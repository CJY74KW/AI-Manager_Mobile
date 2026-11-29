package com.smartnoti.assistant

import com.smartnoti.assistant.briefing.DailyPlanner
import com.smartnoti.assistant.briefing.DailyPlanner.Group
import com.smartnoti.assistant.data.Category
import com.smartnoti.assistant.data.TaskItem
import com.smartnoti.assistant.data.TaskStatus
import com.smartnoti.assistant.util.DeviceEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class DailyPlannerTest {
    private val zone = ZoneId.of("Asia/Seoul")
    private val now = LocalDateTime.of(2026, 12, 1, 8, 0) // 화요일 아침 8시

    private fun ms(d: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, d, h, m).atZone(zone).toInstant().toEpochMilli()
    private fun prevMs(d: Int, h: Int) = LocalDateTime.of(2026, 11, d, h, 0).atZone(zone).toInstant().toEpochMilli()

    private var nextId = 1L
    private fun task(
        title: String, category: Category, dueAt: Long?, hasTime: Boolean,
        status: TaskStatus = TaskStatus.TODO, location: String = ""
    ) = TaskItem(
        id = nextId++, title = title, category = category, dueAt = dueAt, hasTime = hasTime, memo = "",
        status = status, location = location, createdAt = nextId, updatedAt = nextId
    )

    private fun event(title: String, begin: Long, end: Long, location: String = "", allDay: Boolean = false) =
        DeviceEvent(nextId++, title, begin, end, allDay, "개인", 0xFF0000FF.toInt(), location)

    private fun utcMidnight(d: Int) = LocalDateTime.of(2026, 12, d, 0, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    @Test
    fun ranksOverdueThenAppointmentsThenDueToday() {
        val tasks = listOf(
            task("일반 공지 확인", Category.GENERAL, ms(1, 23, 59), false),
            task("발표 자료 검토", Category.REQUEST, ms(1, 23, 59), false),
            task("운영체제 과제 제출", Category.SUBMIT, ms(1, 18), true),
            task("팀 회의", Category.SCHEDULE, ms(1, 15), true, location = "도서관 스터디룸"),
            task("밀린 레포트", Category.SUBMIT, prevMs(30, 23), true),
            task("이미 끝낸 퀴즈", Category.SUBMIT, ms(1, 12), true, status = TaskStatus.DONE),
            task("내일 할 일", Category.SUBMIT, ms(2, 12), true),
            task("기한 없는 일", Category.GENERAL, null, false)
        )
        val events = listOf(
            event("알고리즘 수업", ms(1, 9), ms(1, 10, 30), location = "공학관 301"),
            event("아침 운동", ms(1, 6, 30), ms(1, 7, 30)),
            event("창립기념일", utcMidnight(1), utcMidnight(2), allDay = true)
        )

        val plan = DailyPlanner.plan(tasks, events, now, zone)

        assertEquals(
            listOf("밀린 레포트", "알고리즘 수업", "팀 회의", "운영체제 과제 제출", "발표 자료 검토", "일반 공지 확인"),
            plan.ranked.map { it.title }
        )
        assertEquals((1..6).toList(), plan.ranked.map { it.rank })
        assertEquals(Group.OVERDUE, plan.ranked[0].group)
        assertEquals("09:00–10:30", plan.ranked[1].timeLabel)
        assertEquals("공학관 301", plan.ranked[1].location)
        assertEquals("18:00까지", plan.ranked[3].timeLabel)
        assertEquals("오늘까지", plan.ranked[4].timeLabel)

        // 번호 없는 참고 항목: 종일 일정, 이미 끝난 일정
        val reference = plan.items.filter { it.rank == null }
        assertEquals(listOf(Group.ALL_DAY, Group.PASSED), reference.map { it.group })
        assertEquals(1, plan.doneToday)
        assertEquals("알고리즘 수업", plan.nextAppointment?.title)
    }

    @Test
    fun inProgressTaskComesFirstAmongDueToday() {
        val tasks = listOf(
            task("보고서 제출", Category.SUBMIT, ms(1, 23, 59), false),
            task("자료 정리", Category.GENERAL, ms(1, 23, 59), false, status = TaskStatus.IN_PROGRESS)
        )
        val plan = DailyPlanner.plan(tasks, emptyList(), now, zone)
        assertEquals(listOf("자료 정리", "보고서 제출"), plan.ranked.map { it.title })
    }

    @Test
    fun ongoingEventStaysInAppointmentsAndMissedMeetingIsPassed() {
        val at = LocalDateTime.of(2026, 12, 1, 9, 30)
        val tasks = listOf(task("아침 회의", Category.SCHEDULE, ms(1, 9), true))
        val events = listOf(event("알고리즘 수업", ms(1, 9), ms(1, 10, 30)))
        val plan = DailyPlanner.plan(tasks, events, at, zone)
        assertEquals("09:00–10:30 · 진행 중", plan.ranked.single().timeLabel)
        val passed = plan.items.single { it.group == Group.PASSED }
        assertEquals("아침 회의", passed.title)
        assertNull(passed.rank)
    }

    @Test
    fun emptyDayHasNoRankedItems() {
        val plan = DailyPlanner.plan(emptyList(), emptyList(), now, zone)
        assertEquals(0, plan.ranked.size)
        assertNull(plan.nextAppointment)
    }

    @Test
    fun notificationLineIncludesRankTimeAndPlace() {
        val events = listOf(event("알고리즘 수업", ms(1, 9), ms(1, 10, 30), location = "공학관 301"))
        val item = DailyPlanner.plan(emptyList(), events, now, zone).ranked.single()
        assertEquals("1. 09:00–10:30  알고리즘 수업 · 공학관 301", DailyPlanner.line(item))
    }
}
