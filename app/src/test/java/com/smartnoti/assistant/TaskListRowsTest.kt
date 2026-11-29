package com.smartnoti.assistant

import com.smartnoti.assistant.data.Category
import com.smartnoti.assistant.data.TaskItem
import com.smartnoti.assistant.ui.TaskListRows
import com.smartnoti.assistant.ui.TaskRow
import com.smartnoti.assistant.util.DeviceEvent
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class TaskListRowsTest {
    private val zone = ZoneId.of("Asia/Seoul")

    private fun ms(d: Int, h: Int) = LocalDateTime.of(2026, 12, d, h, 0).atZone(zone).toInstant().toEpochMilli()
    private fun utcMidnight(d: Int) = LocalDateTime.of(2026, 12, d, 0, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    private fun task(id: Long, dueAt: Long?) = TaskItem(
        id = id, title = "task$id", category = Category.SUBMIT, dueAt = dueAt, hasTime = dueAt != null,
        memo = "", createdAt = id, updatedAt = id
    )

    private fun event(id: Long, begin: Long, end: Long, allDay: Boolean = false) =
        DeviceEvent(id, "event$id", begin, end, allDay, "개인 일정", 0xFF3366CC.toInt())

    private fun labels(rows: List<TaskRow>) = rows.map {
        when (it) {
            is TaskRow.Card -> it.item.title
            is TaskRow.Event -> it.event.title
            is TaskRow.Header -> it.label
        }
    }

    @Test
    fun tasksAndEventsAreOrderedByTimeWithUndatedTasksLast() {
        val rows = TaskListRows.merge(
            tasks = listOf(task(1, ms(2, 18)), task(2, null), task(3, ms(1, 9))),
            events = listOf(event(10, ms(1, 14), ms(1, 15)), event(11, ms(3, 10), ms(3, 11))),
            zone = zone
        )
        assertEquals(listOf("task3", "event10", "task1", "event11", "task2"), labels(rows))
    }

    @Test
    fun allDayEventCountsFromStartOfItsDayAndTaskWinsATie() {
        val rows = TaskListRows.merge(
            tasks = listOf(task(1, ms(2, 0)), task(2, ms(1, 23))),
            events = listOf(event(10, utcMidnight(2), utcMidnight(3), allDay = true)),
            zone = zone
        )
        // 12월 2일 종일 일정 = 12월 2일 0시 → 1일 23시 할 일 뒤, 같은 0시 할 일 뒤
        assertEquals(listOf("task2", "task1", "event10"), labels(rows))
    }

    @Test
    fun noEventsKeepsTaskOrder() {
        val tasks = listOf(task(1, ms(1, 9)), task(2, ms(1, 9)), task(3, null))
        assertEquals(listOf("task1", "task2", "task3"), labels(TaskListRows.merge(tasks, emptyList(), zone)))
    }
}
