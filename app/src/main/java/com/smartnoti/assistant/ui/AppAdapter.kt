package com.smartnoti.assistant.ui

import android.graphics.drawable.Drawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.smartnoti.assistant.databinding.ItemAppBinding

data class AppEntry(val packageName: String, val label: String, val icon: Drawable?)

/** 수집 대상 앱 선택 목록 */
class AppAdapter(
    private val isSelected: (String) -> Boolean,
    private val onToggle: (AppEntry, Boolean) -> Unit
) : RecyclerView.Adapter<AppAdapter.VH>() {

    private var items: List<AppEntry> = emptyList()

    /** 선택한 앱이 먼저 오도록 (켜고 끌 때는 순서를 바꾸지 않고 다시 열 때 반영) */
    fun setItems(list: List<AppEntry>) {
        items = list.sortedByDescending { isSelected(it.packageName) }
        notifyDataSetChanged()
    }

    override fun getItemCount() = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(ItemAppBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(items[position])

    inner class VH(private val b: ItemAppBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(entry: AppEntry) {
            b.appIcon.setImageDrawable(entry.icon)
            b.appLabel.text = entry.label
            // 선택한 앱 / 다른 앱 묶음의 첫 행에 머리글
            val i = bindingAdapterPosition
            val selected = isSelected(entry.packageName)
            val first = i == 0 || isSelected(items[i - 1].packageName) != selected
            b.groupHeader.visibility = if (first) View.VISIBLE else View.GONE
            b.groupHeader.text = if (selected) "선택한 앱" else "다른 앱"
            b.appPackage.text = entry.packageName
            b.appSwitch.isChecked = isSelected(entry.packageName)
            b.appRow.setOnClickListener {
                val newValue = !b.appSwitch.isChecked
                b.appSwitch.isChecked = newValue
                onToggle(entry, newValue)
                notifyDataSetChanged()
            }
        }
    }
}
