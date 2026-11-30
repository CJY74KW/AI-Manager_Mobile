package com.smartnoti.assistant.briefing

import com.smartnoti.assistant.data.Category
import com.smartnoti.assistant.data.TaskItem
import com.smartnoti.assistant.data.TaskStatus
import com.smartnoti.assistant.util.DeviceEvent
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 오늘 하루 해야 할 일을 한 줄로 세운다 (아침 브리핑 / '오늘' 탭 공용).
 *
 * 처음(자동) 순서 — 위에서부터 1, 2, 3 …
 *  1. 기한 지남   — 이미 늦은 일부터 처리. 오래된 것부터
 *  2. 시간 약속   — 캘린더 일정과 '일정' 할 일처럼 시각이 정해진 것. 시작 시각 순 (끝난 일정도 제자리에 둔다)
 *  3. 오늘 마감   — 오늘 안에 끝내면 되는 일. 진행 중 → 마감 시각이 이른 것 → 제출 > 요청 > 일정 > 일반
 *  4. 종일 일정
 *
 * 사용자가 '오늘' 탭에서 카드를 끌어 순서를 바꾸면 [plan] 의 order 로 그 순서가 들어오고, 그 순서를 따른다.
 * 저장된 순서에 없는 새 항목은 자동 순서에서의 자리에 끼워 넣는다 ([applyOrder]).
 */
object DailyPlanner {

    enum class Group(val label: String) {
        OVERDUE("기한 지남"),
        TIMED("시간 약속"),
        DUE_TODAY("오늘 마감"),
        ALL_DAY("종일 일정")
    }

    enum class Kind { TASK, EVENT }

    data class PlanItem(
        val rank: Int,
        val group: Group,
        val kind: Kind,
        val refId: Long,
        val title: String,
        val timeLabel: String,
        val location: String,
        val category: Category?,
        val status: TaskStatus?,
        val calendarName: String,
        val color: Int?,
        val beginMs: Long,
        val endMs: Long,
        /** 시각이 이미 지난 약속·일정. 목록에서 빼지 않고 흐리게만 보여 준다 */
        val ended: Boolean = false
    ) {
        /** 순서를 저장할 때 쓰는 열쇠: "TASK:12", "EVENT:345" */
        val key: String get() = keyOf(kind, refId)
    }

    data class DailyPlan(
        val date: LocalDate,
        val items: List<PlanItem>,
        val doneToday: Int,
        /** 사용자가 직접 순서를 정했는지 */
        val customOrder: Boolean = false
    ) {
        /** 아직 남은(끝나지 않은) 항목 */
        val remaining: List<PlanItem> get() = items.filter { !it.ended }

        /** 앞으로 남은 첫 시간 약속 (순서를 바꿔도 시각 기준) */
        val nextAppointment: PlanItem?
            get() = items.filter { it.group == Group.TIMED && !it.ended }.minByOrNull { it.beginMs }
    }

    /** 처음 순서 규칙을 사람이 읽을 수 있게 */
    const val RULE = "기한 지난 일 → 시간 약속(시각 순) → 오늘 마감"

    fun keyOf(kind: Kind, refId: Long) = "${kind.name}:$refId"

    private val TIME = DateTimeFormatter.ofPattern("HH:mm")
    private val DAY = DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN)
    private val CATEGORY_ORDER = listOf(Category.SUBMIT, Category.REQUEST, Category.SCHEDULE, Category.GENERAL)

    /**
     * @param order 사용자가 정한 순서 (항목 열쇠 목록). 비어 있으면 자동 순서.
     */
    fun plan(
        tasks: List<TaskItem>,
        events: List<DeviceEvent>,
        now: LocalDateTime,
        zone: ZoneId = ZoneId.systemDefault(),
        order: List<String> = emptyList()
    ): DailyPlan {
        val today = now.toLocalDate()
        fun local(ms: Long) = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), zone)

        val overdue = mutableListOf<Pair<LocalDateTime, PlanItem>>()
        val timed = mutableListOf<Pair<LocalDateTime, PlanItem>>()
        val dueToday = mutableListOf<Pair<TaskItem, PlanItem>>()
        val allDay = mutableListOf<PlanItem>()
        var doneToday = 0

        for (t in tasks) {
            val dueMs = t.dueAt ?: continue
            val due = local(dueMs)
            val dueDay = due.toLocalDate()
            if (t.status == TaskStatus.DONE) {
                if (dueDay == today) doneToday++
                continue
            }
            if (dueDay.isAfter(today)) continue
            // '일정' 분류에 시각이 있으면 약속(그 시각에 해야 함), 아니면 마감(그때까지 하면 됨)
            val appointment = t.category == Category.SCHEDULE && t.hasTime
            val late = if (t.hasTime) due.isBefore(now) else dueDay.isBefore(today)
            when {
                appointment && dueDay == today -> timed += due to taskItem(
                    t, Group.TIMED, if (late) "${due.format(TIME)} 지남" else due.format(TIME), ended = late
                )
                appointment -> Unit // 지난 날의 약속은 이미 끝난 일
                late -> overdue += due to taskItem(
                    t, Group.OVERDUE,
                    "기한 지남 · " + (if (dueDay == today) "" else due.format(DAY) + " ") +
                        (if (t.hasTime) due.format(TIME) else "").trim()
                )
                else -> dueToday += t to taskItem(
                    t, Group.DUE_TODAY, if (t.hasTime) "${due.format(TIME)}까지" else "오늘까지"
                )
            }
        }

        for (e in events) {
            if (e.allDay) {
                // 종일 일정은 UTC 자정 기준으로 저장된다
                val first = LocalDateTime.ofInstant(Instant.ofEpochMilli(e.beginMs), ZoneOffset.UTC).toLocalDate()
                val last = LocalDateTime.ofInstant(Instant.ofEpochMilli(maxOf(e.beginMs, e.endMs - 1)), ZoneOffset.UTC)
                    .toLocalDate()
                if (!today.isBefore(first) && !today.isAfter(last)) allDay += eventItem(e, Group.ALL_DAY, "종일")
                continue
            }
            val begin = local(e.beginMs)
            val end = local(e.endMs)
            if (!begin.toLocalDate().isAfter(today) && !end.isBefore(today.atStartOfDay()) &&
                (end.toLocalDate() == today || begin.toLocalDate() == today || end.toLocalDate().isAfter(today))
            ) {
                val label = timeRange(begin, end, today)
                timed += begin to when {
                    !end.isAfter(now) -> eventItem(e, Group.TIMED, "$label 끝남", ended = true)
                    begin.isBefore(now) -> eventItem(e, Group.TIMED, "$label · 진행 중")
                    else -> eventItem(e, Group.TIMED, label)
                }
            }
        }

        val auto = buildList {
            overdue.sortedBy { it.first }.forEach { add(it.second) }
            timed.sortedBy { it.first }.forEach { add(it.second) }
            dueToday.sortedWith(
                compareByDescending<Pair<TaskItem, PlanItem>> { it.first.status == TaskStatus.IN_PROGRESS }
                    .thenBy { if (it.first.hasTime) it.first.dueAt else Long.MAX_VALUE }
                    .thenBy { CATEGORY_ORDER.indexOf(it.first.category) }
                    .thenBy { it.first.createdAt }
            ).forEach { add(it.second) }
            addAll(allDay)
        }

        return DailyPlan(
            date = today,
            items = applyOrder(auto, order).mapIndexed { i, item -> item.copy(rank = i + 1) },
            doneToday = doneToday,
            customOrder = order.toSet().let { saved -> auto.any { it.key in saved } }
        )
    }

    /**
     * 사용자 순서를 자동 순서 위에 얹는다.
     * 저장된 항목들이 자동 순서에서 차지하는 자리들을, 저장된 순서대로 다시 채운다.
     * 저장되지 않은 새 항목은 자동 순서의 제자리에 남는다. 모두 저장돼 있으면 결과는 저장된 순서 그대로.
     */
    fun applyOrder(auto: List<PlanItem>, order: List<String>): List<PlanItem> {
        if (order.isEmpty()) return auto
        val position = order.withIndex().associate { it.value to it.index }
        val saved = auto.filter { it.key in position }.sortedBy { position.getValue(it.key) }.iterator()
        return auto.map { if (it.key in position) saved.next() else it }
    }

    private fun timeRange(begin: LocalDateTime, end: LocalDateTime, today: LocalDate): String {
        val from = if (begin.toLocalDate() == today) begin.format(TIME) else "어제부터"
        val to = if (end.toLocalDate() == today) end.format(TIME) else "내일까지"
        return "$from–$to"
    }

    private fun taskItem(t: TaskItem, group: Group, label: String, ended: Boolean = false) = PlanItem(
        rank = 0, group = group, kind = Kind.TASK, refId = t.id, title = t.title, timeLabel = label,
        location = t.location, category = t.category, status = t.status, calendarName = "",
        color = null, beginMs = t.dueAt ?: 0L, endMs = t.dueAt ?: 0L, ended = ended
    )

    private fun eventItem(e: DeviceEvent, group: Group, label: String, ended: Boolean = false) = PlanItem(
        rank = 0, group = group, kind = Kind.EVENT, refId = e.eventId, title = e.title, timeLabel = label,
        location = e.location, category = null, status = null, calendarName = e.calendarName,
        color = e.color, beginMs = e.beginMs, endMs = e.endMs, ended = ended
    )

    /** 알림 한 줄: "1. 09:00–10:00 운영체제 수업 · 공학관 301" */
    fun line(item: PlanItem): String = buildString {
        append(item.rank).append(". ")
        append(item.timeLabel).append("  ").append(item.title)
        if (item.location.isNotBlank()) append(" · ").append(item.location)
    }

}
