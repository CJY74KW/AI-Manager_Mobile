package com.smartnoti.assistant

import com.smartnoti.assistant.briefing.DailyPlanner
import com.smartnoti.assistant.briefing.DailyPlanner.Group
import com.smartnoti.assistant.data.Category
import com.smartnoti.assistant.data.TaskItem
import com.smartnoti.assistant.data.TaskStatus
import com.smartnoti.assistant.util.DeviceEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
    fun ranksOverdueThenAppointmentsThenDueTodayThenAllDay() {
        val tasks = listOf(
            task("일반 공지 확인", Category.GENERAL, ms(1, 23, 59), false),
            task("발표 자료 검토", Category.REQUEST, ms(1, 23, 59), false),
            task("운영체제 과제 제출", Category.SUBMIT, ms(1, 18), true),
            task("팀 회의", Category.SCHEDULE, ms(1, 15), true, location = "도서관 스터디룸"),
            task("밀린 레포트", Category.SUBMIT, prevMs(30, 23), true),
            task("이미 끝낸 퀴즈", Category.SUBMIT, ms(1, 12), true, status = TaskStatus.DONE),
            task("어제 끝낸 일", Category.SUBMIT, prevMs(30, 12), true, status = TaskStatus.DONE),
            task("내일 할 일", Category.SUBMIT, ms(2, 12), true),
            task("기한 없는 일", Category.GENERAL, null, false)
        )
        val events = listOf(
            event("알고리즘 수업", ms(1, 9), ms(1, 10, 30), location = "공학관 301"),
            event("아침 운동", ms(1, 6, 30), ms(1, 7, 30)),
            event("창립기념일", utcMidnight(1), utcMidnight(2), allDay = true)
        )

        val plan = DailyPlanner.plan(tasks, events, now, zone)

        // 오늘 끝낸 퀴즈도 빠지지 않고 제자리(마감 시각 순)에 체크된 채로 남는다
        assertEquals(
            listOf(
                "밀린 레포트", "아침 운동", "알고리즘 수업", "팀 회의",
                "이미 끝낸 퀴즈", "운영체제 과제 제출", "발표 자료 검토", "일반 공지 확인", "창립기념일"
            ),
            plan.items.map { it.title }
        )
        assertEquals((1..9).toList(), plan.items.map { it.rank })
        assertEquals(Group.OVERDUE, plan.items[0].group)
        assertEquals("기한 지남 · 11월 30일 23:00", plan.items[0].timeLabel)
        // 이미 끝난 시각의 일정도 문구가 바뀌지 않는다
        assertEquals("06:30–07:30", plan.items[1].timeLabel)
        assertEquals("09:00–10:30", plan.items[2].timeLabel)
        assertEquals("공학관 301", plan.items[2].location)
        assertTrue(plan.items[4].done)
        assertEquals("18:00까지", plan.items[5].timeLabel)
        assertEquals("오늘까지", plan.items[6].timeLabel)
        assertEquals(Group.ALL_DAY, plan.items[8].group)

        assertEquals(8, plan.remaining.size)
        assertEquals(1, plan.doneCount)
        assertEquals("알고리즘 수업", plan.nextAppointment?.title)
        assertFalse(plan.customOrder)
    }

    @Test
    fun inProgressTaskComesFirstAmongDueToday() {
        val tasks = listOf(
            task("보고서 제출", Category.SUBMIT, ms(1, 23, 59), false),
            task("자료 정리", Category.GENERAL, ms(1, 23, 59), false, status = TaskStatus.IN_PROGRESS)
        )
        val plan = DailyPlanner.plan(tasks, emptyList(), now, zone)
        assertEquals(listOf("자료 정리", "보고서 제출"), plan.items.map { it.title })
    }

    @Test
    fun passingTimeDoesNotChangeItems() {
        val tasks = listOf(
            task("아침 회의", Category.SCHEDULE, ms(1, 9), true),
            task("과제 제출", Category.SUBMIT, ms(1, 12), true)
        )
        val events = listOf(event("알고리즘 수업", ms(1, 9), ms(1, 10, 30)))
        val morning = DailyPlanner.plan(tasks, events, now, zone)
        val evening = DailyPlanner.plan(tasks, events, LocalDateTime.of(2026, 12, 1, 20, 0), zone)

        // 아침이든 저녁이든 묶음·문구·순서가 같다. 마감이 지난 오늘 할 일도 '기한 지남'으로 바뀌지 않는다
        assertEquals(morning.items, evening.items)
        assertEquals(listOf("09:00", "09:00–10:30", "12:00까지"), evening.items.map { it.timeLabel })
        assertEquals(listOf(Group.TIMED, Group.TIMED, Group.DUE_TODAY), evening.items.map { it.group })
        // 요약의 '다음 약속'만 시각을 본다
        assertEquals("아침 회의", morning.nextAppointment?.title)
        assertNull(evening.nextAppointment)
    }

    @Test
    fun checkedEventIsDoneAndLeavesRemaining() {
        val e1 = event("알고리즘 수업", ms(1, 9), ms(1, 10, 30))
        val e2 = event("저녁 약속", ms(1, 19), ms(1, 21))
        val plan = DailyPlanner.plan(emptyList(), listOf(e1, e2), now, zone, checked = setOf("EVENT:${e1.eventId}"))
        assertEquals(listOf(true, false), plan.items.map { it.done })
        assertEquals(listOf("저녁 약속"), plan.remaining.map { it.title })
        assertEquals("저녁 약속", plan.nextAppointment?.title)
    }

    @Test
    fun emptyDayHasNoRankedItems() {
        val plan = DailyPlanner.plan(emptyList(), emptyList(), now, zone)
        assertEquals(0, plan.items.size)
        assertNull(plan.nextAppointment)
    }

    @Test
    fun notificationLineIncludesRankTimeAndPlace() {
        val events = listOf(event("알고리즘 수업", ms(1, 9), ms(1, 10, 30), location = "공학관 301"))
        val item = DailyPlanner.plan(emptyList(), events, now, zone).items.single()
        assertEquals("1. 09:00–10:30  알고리즘 수업 · 공학관 301", DailyPlanner.line(item))
    }

    // ── 사용자가 끌어서 정한 순서 ──

    @Test
    fun userOrderOverridesAutomaticOrder() {
        val a = task("보고서 제출", Category.SUBMIT, ms(1, 18), true)
        val b = task("자료 정리", Category.GENERAL, ms(1, 23, 59), false)
        val e = event("알고리즘 수업", ms(1, 9), ms(1, 10, 30))
        val order = listOf("TASK:${b.id}", "TASK:${a.id}", "EVENT:${e.eventId}")

        val plan = DailyPlanner.plan(listOf(a, b), listOf(e), now, zone, order)

        assertEquals(listOf("자료 정리", "보고서 제출", "알고리즘 수업"), plan.items.map { it.title })
        assertEquals(listOf(1, 2, 3), plan.items.map { it.rank })
        assertTrue(plan.customOrder)
        // 브리핑 알림 줄도 내가 정한 순번을 쓴다
        assertEquals("1. 오늘까지  자료 정리", DailyPlanner.line(plan.items[0]))
    }

    @Test
    fun newItemKeepsItsAutomaticSlotAmongSavedOrder() {
        val overdue = task("밀린 레포트", Category.SUBMIT, prevMs(30, 23), true)
        val a = task("보고서 제출", Category.SUBMIT, ms(1, 18), true)
        val b = task("자료 정리", Category.GENERAL, ms(1, 23, 59), false)
        // 순서를 정할 때는 a, b 만 있었고 b 를 위로 올렸다. 그 뒤 기한 지난 일이 새로 생겼다
        val order = listOf("TASK:${b.id}", "TASK:${a.id}")

        val plan = DailyPlanner.plan(listOf(overdue, a, b), emptyList(), now, zone, order)

        // 새 항목은 자동 순서의 자리(맨 위)에, 나머지는 내가 정한 순서 그대로
        assertEquals(listOf("밀린 레포트", "자료 정리", "보고서 제출"), plan.items.map { it.title })
    }

    @Test
    fun savedKeysOfGoneItemsAreIgnored() {
        val a = task("보고서 제출", Category.SUBMIT, ms(1, 18), true)
        val order = listOf("TASK:9999", "EVENT:42")
        val plan = DailyPlanner.plan(listOf(a), emptyList(), now, zone, order)
        assertEquals(listOf("보고서 제출"), plan.items.map { it.title })
        assertFalse(plan.customOrder)
    }
}
