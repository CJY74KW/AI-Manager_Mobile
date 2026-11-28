package com.smartnoti.assistant.ui

import android.graphics.drawable.Drawable
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.smartnoti.assistant.databinding.ItemAppBinding

data class AppEntry(val packageName: String, val label: String, val icon: Drawable?)

/** 수집 대상 앱 선택 목록 */
class AppAdapter(
    private val isSelected: (String) -> Boolean,
    private val onToggle: (AppEntry, Boolean) -> Unit,
    /** 필터 적용 후 (보이는 개수, 검색어) */
    private val onFiltered: (Int, String) -> Unit = { _, _ -> }
) : RecyclerView.Adapter<AppAdapter.VH>() {

    private var source: List<AppEntry> = emptyList()
    private var items: List<AppEntry> = emptyList()
    private var query = ""

    fun setItems(list: List<AppEntry>) {
        source = list
        applyFilter()
    }

    fun filter(q: String) {
        query = q.trim()
        applyFilter()
    }

    private fun applyFilter() {
        items = if (query.isEmpty()) source else source.filter {
            it.label.contains(query, ignoreCase = true) || it.packageName.contains(query, ignoreCase = true)
        }
        notifyDataSetChanged()
        onFiltered(items.size, query)
    }

    override fun getItemCount() = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(ItemAppBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(items[position])

    inner class VH(private val b: ItemAppBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(entry: AppEntry) {
            b.appIcon.setImageDrawable(entry.icon)
            b.appLabel.text = entry.label
            b.appPackage.text = entry.packageName
            b.appSwitch.isChecked = isSelected(entry.packageName)
            b.root.setOnClickListener {
                val newValue = !b.appSwitch.isChecked
                b.appSwitch.isChecked = newValue
                onToggle(entry, newValue)
            }
        }
    }
}
