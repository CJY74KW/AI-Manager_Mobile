package com.smartnoti.assistant.ui

import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.graphics.Paint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.smartnoti.assistant.R
import com.smartnoti.assistant.data.TaskItem
import com.smartnoti.assistant.data.TaskStatus
import com.smartnoti.assistant.databinding.ItemTaskBinding
import com.smartnoti.assistant.util.DateText
import com.smartnoti.assistant.util.UiColors

/** 할 일 목록 어댑터 */
class TaskAdapter(
    private val onClick: (TaskItem) -> Unit,
    private val onStatusClick: (TaskItem) -> Unit,
    private val onMoreClick: (View, TaskItem) -> Unit
) : ListAdapter<TaskItem, TaskAdapter.VH>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(ItemTaskBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(getItem(position))

    override fun onBindViewHolder(holder: VH, position: Int, payloads: MutableList<Any>) {
        val previous = payloads.filterIsInstance<TaskStatus>().lastOrNull()
        holder.bind(getItem(position))
        if (previous != null) holder.animateStatus(previous, getItem(position).status)
    }

    inner class VH(private val b: ItemTaskBinding) : RecyclerView.ViewHolder(b.root) {
        fun animateStatus(from: TaskStatus, to: TaskStatus) {
            val ctx = b.root.context
            ValueAnimator.ofArgb(UiColors.status(ctx, from).bg, UiColors.status(ctx, to).bg).apply {
                duration = STATUS_ANIM_MS
                interpolator = DecelerateInterpolator(1.5f)
                addUpdateListener { b.statusButton.backgroundTintList = ColorStateList.valueOf(it.animatedValue as Int) }
                start()
            }
        }

        fun bind(item: TaskItem) {
            val ctx = b.root.context
            val catColors = UiColors.category(ctx, item.category)
            ViewCompat.setBackgroundTintList(b.categoryBar, ColorStateList.valueOf(catColors.fg))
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

            if (item.sourceApp.isNullOrBlank()) {
                b.sourceText.visibility = View.GONE
            } else {
                b.sourceText.visibility = View.VISIBLE
                b.sourceText.text = "출처 · ${item.sourceApp}"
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
            b.statusButton.contentDescription = "상태: ${item.status.label}. 눌러서 다음 상태로 변경"

            b.root.alpha = if (done) 0.6f else 1f
            b.root.setOnClickListener { onClick(item) }
            b.statusButton.setOnClickListener { onStatusClick(item) }
            b.moreButton.setOnClickListener { onMoreClick(it, item) }
        }
    }

    companion object {
        private const val STATUS_ANIM_MS = 260L

        private val DIFF = object : DiffUtil.ItemCallback<TaskItem>() {
            override fun areItemsTheSame(a: TaskItem, b: TaskItem) = a.id == b.id
            override fun areContentsTheSame(a: TaskItem, b: TaskItem) = a == b
            override fun getChangePayload(a: TaskItem, b: TaskItem): Any? =
                if (a.status != b.status) a.status else null
        }
    }
}
