package com.smartnoti.assistant.ui

import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.graphics.Paint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.smartnoti.assistant.R
import com.smartnoti.assistant.data.TaskItem
import com.smartnoti.assistant.data.TaskStatus
import com.smartnoti.assistant.databinding.ItemInboxHeaderBinding
import com.smartnoti.assistant.databinding.ItemTaskBinding
import com.smartnoti.assistant.util.DateText
import com.smartnoti.assistant.util.UiColors

/** 할 일 목록의 한 줄: 기한 묶음 머리글 또는 할 일 카드 */
sealed interface TaskRow {
    data class Header(val label: String, val collapsible: Boolean = false, val expanded: Boolean = true) : TaskRow
    data class Card(val item: TaskItem) : TaskRow
}

/** 할 일 목록 어댑터 */
class TaskAdapter(
    private val onClick: (TaskItem) -> Unit,
    private val onStatusClick: (View, TaskItem) -> Unit,
    private val onMoreClick: (View, TaskItem) -> Unit,
    private val onToggleDone: () -> Unit = {}
) : ListAdapter<TaskRow, RecyclerView.ViewHolder>(DIFF) {

    private val highlighted = mutableSetOf<Long>()

    /** 새로 저장된 카드의 테두리를 잠깐 강조해 어디에 생겼는지 보여 준다 */
    fun highlight(ids: Collection<Long>, recycler: RecyclerView) {
        highlighted += ids
        recycler.postDelayed({
            highlighted -= ids.toSet()
            currentList.forEachIndexed { i, row -> if (row is TaskRow.Card && row.item.id in ids) notifyItemChanged(i) }
        }, HIGHLIGHT_MS)
    }

    override fun getItemViewType(position: Int) = if (getItem(position) is TaskRow.Header) TYPE_HEADER else TYPE_CARD

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_HEADER) {
            HeaderVH(ItemInboxHeaderBinding.inflate(inflater, parent, false))
        } else {
            VH(ItemTaskBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = getItem(position)) {
            is TaskRow.Header -> (holder as HeaderVH).bind(row)
            is TaskRow.Card -> (holder as VH).bind(row.item)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int, payloads: MutableList<Any>) {
        val previous = payloads.filterIsInstance<TaskStatus>().lastOrNull()
        onBindViewHolder(holder, position)
        val row = getItem(position)
        if (previous != null && holder is VH && row is TaskRow.Card) holder.animateStatus(previous, row.item.status)
    }

    inner class HeaderVH(private val h: ItemInboxHeaderBinding) : RecyclerView.ViewHolder(h.root) {
        fun bind(row: TaskRow.Header) {
            h.headerText.text = if (!row.collapsible) row.label else "${row.label}  ${if (row.expanded) "▾" else "▸"}"
            h.headerText.minHeight = if (row.collapsible) (48 * h.root.resources.displayMetrics.density).toInt() else 0
            h.headerText.gravity = android.view.Gravity.CENTER_VERTICAL
            h.root.setOnClickListener(if (row.collapsible) View.OnClickListener { onToggleDone() } else null)
            h.root.isClickable = row.collapsible
        }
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
            b.statusButton.contentDescription = "상태: ${item.status.label}. 눌러서 상태 선택"

            b.root.alpha = if (done) 0.6f else 1f
            val strong = item.id in highlighted
            b.root.strokeWidth = ((if (strong) 2 else 1) * ctx.resources.displayMetrics.density).toInt()
            b.root.strokeColor = UiColors.color(ctx, if (strong) R.color.md_primary else R.color.md_outline_soft)
            b.root.setOnClickListener { onClick(item) }
            b.statusButton.setOnClickListener { onStatusClick(it, item) }
            b.moreButton.setOnClickListener { onMoreClick(it, item) }
        }
    }

    companion object {
        private const val STATUS_ANIM_MS = 260L

        private const val TYPE_HEADER = 0
        private const val TYPE_CARD = 1
        private const val HIGHLIGHT_MS = 2500L

        private val DIFF = object : DiffUtil.ItemCallback<TaskRow>() {
            override fun areItemsTheSame(a: TaskRow, b: TaskRow) = when {
                a is TaskRow.Card && b is TaskRow.Card -> a.item.id == b.item.id
                a is TaskRow.Header && b is TaskRow.Header -> a.label == b.label
                else -> false
            }
            override fun areContentsTheSame(a: TaskRow, b: TaskRow) = a == b
            override fun getChangePayload(a: TaskRow, b: TaskRow): Any? =
                if (a is TaskRow.Card && b is TaskRow.Card && a.item.status != b.item.status) a.item.status else null
        }
    }
}
