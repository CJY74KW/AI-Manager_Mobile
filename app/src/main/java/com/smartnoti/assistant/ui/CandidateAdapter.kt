package com.smartnoti.assistant.ui

import android.graphics.drawable.Drawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.smartnoti.assistant.R
import com.smartnoti.assistant.data.NotificationCandidate
import com.smartnoti.assistant.databinding.ItemCandidateBinding
import com.smartnoti.assistant.util.DateText
import com.smartnoti.assistant.util.UiColors

/** 알림함 목록 어댑터 */
class CandidateAdapter(
    private val onClick: (NotificationCandidate) -> Unit
) : ListAdapter<NotificationCandidate, CandidateAdapter.VH>(DIFF) {

    private val iconCache = mutableMapOf<String, Drawable?>()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(ItemCandidateBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(getItem(position))

    override fun onBindViewHolder(holder: VH, position: Int, payloads: MutableList<Any>) {
        if (payloads.isNotEmpty() && payloads.all { it == PAYLOAD_TIME }) {
            holder.bindTime(getItem(position)) // 시간 표시만 갱신 (카드 전체를 다시 그리지 않음)
        } else {
            holder.bind(getItem(position))
        }
    }

    /** '방금', 'N분 전' 같은 상대 시간 표시를 현재 시각 기준으로 다시 계산 */
    fun refreshRelativeTimes() {
        if (itemCount > 0) notifyItemRangeChanged(0, itemCount, PAYLOAD_TIME)
    }

    inner class VH(private val b: ItemCandidateBinding) : RecyclerView.ViewHolder(b.root) {
        fun bindTime(item: NotificationCandidate) {
            b.timeText.text = DateText.relative(item.receivedAt)
        }

        fun bind(item: NotificationCandidate) {
            val ctx = b.root.context
            b.appIcon.setImageDrawable(iconCache.getOrPut(item.packageName) {
                if (item.packageName == ctx.packageName) {
                    ContextCompat.getDrawable(ctx, R.mipmap.ic_launcher)
                } else {
                    runCatching { ctx.packageManager.getApplicationIcon(item.packageName) }.getOrNull()
                }
            })
            b.appName.text = item.appName
            bindTime(item)

            b.categoryPill.text = item.category.label
            UiColors.applyPill(b.categoryPill, UiColors.category(ctx, item.category))

            if (item.updateCount > 0) {
                b.updatedPill.visibility = View.VISIBLE
                b.updatedPill.text = "갱신 ${item.updateCount}회"
                UiColors.applyPill(
                    b.updatedPill,
                    UiColors.Pair2(UiColors.color(ctx, R.color.warn_fg), UiColors.color(ctx, R.color.warn_bg))
                )
            } else {
                b.updatedPill.visibility = View.GONE
            }

            if (item.registered) {
                b.registeredPill.visibility = View.VISIBLE
                if (item.updatedAfterRegister) {
                    b.registeredPill.text = "등록 후 변경됨"
                    UiColors.applyPill(
                        b.registeredPill,
                        UiColors.Pair2(UiColors.color(ctx, R.color.danger), UiColors.color(ctx, R.color.danger_bg))
                    )
                } else {
                    b.registeredPill.text = "등록됨"
                    UiColors.applyPill(
                        b.registeredPill,
                        UiColors.Pair2(UiColors.color(ctx, R.color.status_done), UiColors.color(ctx, R.color.status_done_bg))
                    )
                }
            } else {
                b.registeredPill.visibility = View.GONE
            }

            b.titleText.text = item.title.ifBlank { item.appName }
            b.bodyText.text = item.text
            b.bodyText.visibility = if (item.text.isBlank()) View.GONE else View.VISIBLE
            b.extractText.text = "${item.extractedTitle}  ·  ${DateText.due(item.dueAt, item.hasTime)}"
            b.actionText.text = when {
                item.updatedAfterRegister -> "확인"
                item.registered -> "보기"
                else -> "검토"
            }
            b.root.alpha = if (item.registered && !item.updatedAfterRegister) 0.72f else 1f
            b.root.setOnClickListener { onClick(item) }
        }
    }

    companion object {
        private const val PAYLOAD_TIME = "time"

        private val DIFF = object : DiffUtil.ItemCallback<NotificationCandidate>() {
            override fun areItemsTheSame(a: NotificationCandidate, b: NotificationCandidate) = a.id == b.id
            override fun areContentsTheSame(a: NotificationCandidate, b: NotificationCandidate) = a == b
        }
    }
}
