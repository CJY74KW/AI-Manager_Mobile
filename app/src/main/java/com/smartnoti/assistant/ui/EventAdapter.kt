package com.smartnoti.assistant.ui

import android.content.res.ColorStateList
import android.graphics.Paint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.RecyclerView
import com.smartnoti.assistant.data.TaskItem
import com.smartnoti.assistant.data.TaskStatus
import com.smartnoti.assistant.databinding.ItemEventBinding
import com.smartnoti.assistant.util.DateText
import com.smartnoti.assistant.util.DeviceEvent
import com.smartnoti.assistant.util.UiColors
import java.time.Instant
import java.time.ZoneOffset

/** 선택한 날짜의 기기 캘린더 일정 (읽기 전용, 누르면 캘린더 앱에서 열기) */
class EventAdapter(private val onClick: (DeviceEvent) -> Unit) : RecyclerView.Adapter<EventAdapter.VH>() {

    private var items: List<DeviceEvent> = emptyList()

    fun submit(list: List<DeviceEvent>) {
        if (list == items) return
        items = list
        notifyDataSetChanged()
    }

    override fun getItemCount() = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(ItemEventBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(position)

    inner class VH(private val b: ItemEventBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(position: Int) {
            b.sectionText.visibility = if (position == 0) View.VISIBLE else View.GONE
            b.sectionText.text = "캘린더 일정 ${items.size}개"
            b.bindEvent(items[position], withDate = false, onClick = onClick)
        }
    }
}

/**
 * 일정 카드 한 장 채우기 (달력의 날짜별 목록과 할 일 목록에서 함께 사용).
 * @param withDate 여러 날이 섞인 목록이면 날짜도 함께 표시
 */
fun ItemEventBinding.bindEvent(event: DeviceEvent, withDate: Boolean, onClick: (DeviceEvent) -> Unit) {
    ViewCompat.setBackgroundTintList(colorDot, ColorStateList.valueOf(event.color))
    eventTitle.text = event.title
    val time = if (event.allDay) {
        "종일"
    } else {
        val from = DateText.toDateTime(event.beginMs).toLocalTime()
        val to = DateText.toDateTime(event.endMs).toLocalTime()
        "${DateText.formatTime(from)} – ${DateText.formatTime(to)}"
    }
    val date = if (!withDate) {
        ""
    } else if (event.allDay) {
        // 종일 일정은 UTC 자정 기준으로 저장된다
        DateText.formatDate(Instant.ofEpochMilli(event.beginMs).atOffset(ZoneOffset.UTC).toLocalDate())
    } else {
        DateText.formatDate(DateText.toDateTime(event.beginMs).toLocalDate())
    }
    eventMeta.text = listOf(date, time, event.calendarName).filter { it.isNotBlank() }.joinToString(" · ")
    eventCard.contentDescription = "캘린더 일정, ${event.title}, ${eventMeta.text}"
    eventCard.setOnClickListener { onClick(event) }
}

/**
 * 할 일을 일정 카드와 똑같은 모양으로 채우기 (할 일 탭의 목록 보기).
 * 색 점 = 분류 색, 아랫줄 = 날짜 · 시각 · 분류 (· 진행 상태). 완료한 일은 제목에 줄을 긋는다.
 * 길게 누르면 상태 바꾸기 · 캘린더에 추가 · 삭제 메뉴.
 */
fun ItemEventBinding.bindTask(
    task: TaskItem,
    onClick: (TaskItem) -> Unit,
    onLongClick: (View, TaskItem) -> Unit
) {
    val ctx = root.context
    ViewCompat.setBackgroundTintList(colorDot, ColorStateList.valueOf(UiColors.category(ctx, task.category).fg))
    eventTitle.text = task.title
    val done = task.status == TaskStatus.DONE
    eventTitle.paintFlags = if (done) {
        eventTitle.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
    } else {
        eventTitle.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
    }
    val due = task.dueAt?.let { DateText.toDateTime(it) }
    val date = due?.let { DateText.formatDate(it.toLocalDate()) } ?: "기한 없음"
    val time = if (due != null && task.hasTime) DateText.formatTime(due.toLocalTime()) else ""
    val status = if (task.status == TaskStatus.TODO) "" else task.status.label
    eventMeta.text = listOf(date, time, task.category.label, status).filter { it.isNotBlank() }.joinToString(" · ")
    eventCard.contentDescription = "할 일, ${task.title}, ${eventMeta.text}. 길게 누르면 메뉴"
    eventCard.setOnClickListener { onClick(task) }
    eventCard.setOnLongClickListener { onLongClick(it, task); true }
}
