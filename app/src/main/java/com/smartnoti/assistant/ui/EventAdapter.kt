package com.smartnoti.assistant.ui

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.RecyclerView
import com.smartnoti.assistant.databinding.ItemEventBinding
import com.smartnoti.assistant.util.DateText
import com.smartnoti.assistant.util.DeviceEvent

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
            val event = items[position]
            b.sectionText.visibility = if (position == 0) View.VISIBLE else View.GONE
            b.sectionText.text = "캘린더 일정 ${items.size}개"
            ViewCompat.setBackgroundTintList(b.colorDot, ColorStateList.valueOf(event.color))
            b.eventTitle.text = event.title
            val time = if (event.allDay) {
                "종일"
            } else {
                val from = DateText.toDateTime(event.beginMs).toLocalTime()
                val to = DateText.toDateTime(event.endMs).toLocalTime()
                "${DateText.formatTime(from)} – ${DateText.formatTime(to)}"
            }
            b.eventMeta.text = listOf(time, event.calendarName).filter { it.isNotBlank() }.joinToString(" · ")
            b.eventCard.setOnClickListener { onClick(event) }
        }
    }
}
