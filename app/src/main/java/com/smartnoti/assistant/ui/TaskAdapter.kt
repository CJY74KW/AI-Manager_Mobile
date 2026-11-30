package com.smartnoti.assistant.ui

import android.content.res.ColorStateList
import android.graphics.Paint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.smartnoti.assistant.R
import com.smartnoti.assistant.data.TaskItem
import com.smartnoti.assistant.data.TaskStatus
import com.smartnoti.assistant.databinding.ItemEventBinding
import com.smartnoti.assistant.databinding.ItemSectionHeaderBinding
import com.smartnoti.assistant.databinding.ItemTaskBinding
import com.smartnoti.assistant.util.DateText
import com.smartnoti.assistant.util.DeviceEvent
import com.smartnoti.assistant.util.UiColors
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** 할 일 목록의 한 줄: 머리글(달력의 날짜 등), 할 일 카드, 기기 캘린더 일정 카드(읽기 전용) */
sealed interface TaskRow {
    data class Header(val label: String) : TaskRow
    data class Card(val item: TaskItem) : TaskRow
    data class Event(val event: DeviceEvent) : TaskRow
}

/** 할 일 목록 보기: 내 할 일과 캘린더 일정을 시간순으로 섞는다 */
object TaskListRows {
    /**
     * 할 일은 기한, 일정은 시작 시각 기준. 기한 없는 할 일은 맨 뒤.
     * 같은 시각이면 할 일을 먼저 둔다. 종일 일정은 그날 0시로 본다.
     */
    fun merge(tasks: List<TaskItem>, events: List<DeviceEvent>, zone: ZoneId = ZoneId.systemDefault()): List<TaskRow> {
        val keyed = tasks.map { (it.dueAt ?: Long.MAX_VALUE) to (TaskRow.Card(it) as TaskRow) } +
            events.map { startOf(it, zone) to (TaskRow.Event(it) as TaskRow) }
        return keyed.sortedWith(compareBy<Pair<Long, TaskRow>> { it.first }.thenBy { if (it.second is TaskRow.Card) 0 else 1 })
            .map { it.second }
    }

    private fun startOf(e: DeviceEvent, zone: ZoneId): Long =
        if (e.allDay) {
            Instant.ofEpochMilli(e.beginMs).atOffset(ZoneOffset.UTC).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
        } else {
            e.beginMs
        }
}

/**
 * 할 일 목록 어댑터
 * @param compact true 면 할 일도 캘린더 일정과 같은 한 줄 카드로 그린다 (목록 보기).
 *                false 면 분류·D-day·상태 버튼이 있는 큰 카드 (달력 보기).
 */
class TaskAdapter(
    private val onClick: (TaskItem) -> Unit,
    private val onStatusClick: (View, TaskItem) -> Unit,
    private val onMoreClick: (View, TaskItem) -> Unit,
    private val onEventClick: (DeviceEvent) -> Unit = {},
    private val compact: Boolean = false,
    private val onLongClick: (View, TaskItem) -> Unit = { _, _ -> }
) : ListAdapter<TaskRow, RecyclerView.ViewHolder>(DIFF) {

    override fun getItemViewType(position: Int) = when (getItem(position)) {
        is TaskRow.Header -> TYPE_HEADER
        is TaskRow.Card -> if (compact) TYPE_COMPACT_TASK else TYPE_CARD
        is TaskRow.Event -> TYPE_EVENT
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_HEADER -> HeaderVH(ItemSectionHeaderBinding.inflate(inflater, parent, false))
            TYPE_EVENT -> EventVH(ItemEventBinding.inflate(inflater, parent, false))
            TYPE_COMPACT_TASK -> CompactTaskVH(ItemEventBinding.inflate(inflater, parent, false))
            else -> VH(ItemTaskBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = getItem(position)) {
            is TaskRow.Header -> (holder as HeaderVH).bind(row)
            is TaskRow.Card -> if (holder is CompactTaskVH) holder.bind(row.item) else (holder as VH).bind(row.item)
            is TaskRow.Event -> (holder as EventVH).bind(row.event)
        }
    }

    inner class EventVH(private val b: ItemEventBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(event: DeviceEvent) {
            b.sectionText.visibility = View.GONE
            b.bindEvent(event, withDate = true, onClick = onEventClick)
        }
    }

    /** 일정 카드와 같은 모양의 할 일 */
    inner class CompactTaskVH(private val b: ItemEventBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(task: TaskItem) {
            b.sectionText.visibility = View.GONE
            b.bindTask(task, onClick, onLongClick)
        }
    }

    class HeaderVH(private val h: ItemSectionHeaderBinding) : RecyclerView.ViewHolder(h.root) {
        fun bind(row: TaskRow.Header) {
            h.headerText.text = row.label
        }
    }

    inner class VH(private val b: ItemTaskBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(item: TaskItem) {
            val ctx = b.root.context
            val catColors = UiColors.category(ctx, item.category)
            b.categoryPill.text = item.category.label
            UiColors.applyPill(b.categoryPill, catColors)

            val done = item.status == TaskStatus.DONE
            b.titleText.text = item.title
            b.titleText.paintFlags = if (done) {
                b.titleText.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            } else {
                b.titleText.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            }
            b.dueText.text = DateText.due(item.dueAt, item.hasTime)

            val dueAt = item.dueAt
            if (dueAt != null && !done) {
                val days = DateText.daysLeft(dueAt)
                b.dDayPill.visibility = View.VISIBLE
                b.dDayPill.text = DateText.dDayLabel(days)
                val colors = when {
                    days < 0 -> UiColors.Pair2(UiColors.color(ctx, R.color.danger), UiColors.color(ctx, R.color.danger_bg))
                    days <= 1 -> UiColors.Pair2(UiColors.color(ctx, R.color.warn_fg), UiColors.color(ctx, R.color.warn_bg))
                    else -> UiColors.Pair2(UiColors.color(ctx, R.color.cat_general), UiColors.color(ctx, R.color.cat_general_bg))
                }
                UiColors.applyPill(b.dDayPill, colors)
            } else {
                b.dDayPill.visibility = View.GONE
            }

            // 진행 상태는 분류(채운 배지)와 겹치지 않게 테두리 + 점 모양으로 표시
            val statusColors = UiColors.status(ctx, item.status)
            b.statusButton.text = item.status.label
            b.statusButton.setTextColor(statusColors.fg)
            b.statusButton.iconTint = ColorStateList.valueOf(statusColors.fg)
            b.statusButton.strokeColor = ColorStateList.valueOf(
                if (item.status == TaskStatus.TODO) UiColors.color(ctx, R.color.md_outline) else statusColors.fg
            )
            b.statusButton.backgroundTintList = ColorStateList.valueOf(statusColors.bg)
            b.statusButton.contentDescription = "상태: ${item.status.label}. 눌러서 상태 선택"

            b.root.alpha = if (done) 0.6f else 1f
            b.root.setOnClickListener { onClick(item) }
            b.statusButton.setOnClickListener { onStatusClick(it, item) }
            b.moreButton.setOnClickListener { onMoreClick(it, item) }
        }
    }

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_CARD = 1
        private const val TYPE_EVENT = 2
        private const val TYPE_COMPACT_TASK = 3

        private val DIFF = object : DiffUtil.ItemCallback<TaskRow>() {
            override fun areItemsTheSame(a: TaskRow, b: TaskRow) = when {
                a is TaskRow.Card && b is TaskRow.Card -> a.item.id == b.item.id
                a is TaskRow.Header && b is TaskRow.Header -> a.label == b.label
                // 반복 일정은 같은 eventId 가 여러 번 나오므로 시작 시각까지 비교
                a is TaskRow.Event && b is TaskRow.Event -> a.event.eventId == b.event.eventId && a.event.beginMs == b.event.beginMs
                else -> false
            }
            override fun areContentsTheSame(a: TaskRow, b: TaskRow) = a == b
        }
    }
}
