package com.smartnoti.assistant.ui

import android.view.LayoutInflater
import android.view.View
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.smartnoti.assistant.R

/** 필터 칩을 코드로 만들고, 선택 변경 시 key 를 돌려준다 */
class FilterChips<T>(
    private val group: ChipGroup,
    private val options: List<Pair<T?, String>>,
    onChanged: (T?) -> Unit
) {
    private val chips = mutableMapOf<Int, Pair<T?, String>>()
    private val chipViews = mutableListOf<Chip>()

    init {
        val inflater = LayoutInflater.from(group.context)
        options.forEachIndexed { index, option ->
            val chip = inflater.inflate(R.layout.item_filter_chip, group, false) as Chip
            chip.id = View.generateViewId()
            chip.text = option.second
            group.addView(chip)
            chips[chip.id] = option
            chipViews += chip
            if (index == 0) chip.isChecked = true
        }
        group.setOnCheckedStateChangeListener { _, checkedIds ->
            val selected = checkedIds.firstOrNull()?.let { chips[it]?.first }
            onChanged(selected)
        }
    }

    /** 칩 라벨 옆 개수 갱신 */
    fun updateCounts(counter: (T?) -> Int) {
        chipViews.forEach { chip ->
            val option = chips[chip.id] ?: return@forEach
            chip.text = "${option.second} ${counter(option.first)}"
        }
    }
}
