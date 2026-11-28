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
import com.smartnoti.assistant.data.Category
import com.smartnoti.assistant.data.NotificationCandidate
import com.smartnoti.assistant.databinding.ItemCandidateBinding
import com.smartnoti.assistant.databinding.ItemInboxHeaderBinding
import com.smartnoti.assistant.util.DateText
import com.smartnoti.assistant.util.UiColors

/** 알림함의 한 줄: 구분 머리글 또는 알림 카드 */
sealed interface InboxRow {
    data class Header(val label: String) : InboxRow
    data class Card(val item: NotificationCandidate) : InboxRow
}

/** 알림함 목록 어댑터 */
class CandidateAdapter(
    private val onClick: (NotificationCandidate) -> Unit,
    /** 길게 누르기: 밀어서 삭제를 쓸 수 없는 사용자(화면 낭독 등)를 위한 메뉴 */
    private val onLongClick: (View, NotificationCandidate) -> Unit = { _, _ -> },
    private val onRegister: (NotificationCandidate) -> Unit = {},
    private val onIgnore: (NotificationCandidate) -> Unit = {}
) : ListAdapter<InboxRow, RecyclerView.ViewHolder>(DIFF) {

    private val iconCache = mutableMapOf<String, Drawable?>()

    /** 방금 도착(갱신)한 카드: 잠깐 테두리를 강조해 어디에 들어왔는지 보여 준다 */
    private val highlighted = mutableSetOf<Long>()

    fun highlight(ids: Collection<Long>, recycler: RecyclerView) {
        highlighted += ids
        recycler.postDelayed({
            highlighted -= ids.toSet()
            currentList.forEachIndexed { i, row -> if (row is InboxRow.Card && row.item.id in ids) notifyItemChanged(i) }
        }, HIGHLIGHT_MS)
    }

    override fun getItemViewType(position: Int) = if (getItem(position) is InboxRow.Header) TYPE_HEADER else TYPE_CARD

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_HEADER) {
            HeaderVH(ItemInboxHeaderBinding.inflate(inflater, parent, false))
        } else {
            VH(ItemCandidateBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = getItem(position)) {
            is InboxRow.Header -> (holder as HeaderVH).b.headerText.text = row.label
            is InboxRow.Card -> (holder as VH).bind(row.item)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int, payloads: MutableList<Any>) {
        val row = getItem(position)
        if (holder is VH && row is InboxRow.Card && payloads.isNotEmpty() && payloads.all { it == PAYLOAD_TIME }) {
            holder.bindTime(row.item) // 시간 표시만 갱신 (카드 전체를 다시 그리지 않음)
        } else {
            onBindViewHolder(holder, position)
        }
    }

    class HeaderVH(val b: ItemInboxHeaderBinding) : RecyclerView.ViewHolder(b.root)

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

            b.updatedPill.visibility = if (item.updateCount > 0) View.VISIBLE else View.GONE
            b.updatedPill.text = "갱신 ${item.updateCount}회"

            if (item.registered) {
                b.registeredPill.visibility = View.VISIBLE
                if (item.updatedAfterRegister) {
                    // 확인이 필요한 안내 → 경고 톤 (오류가 아님)
                    b.registeredPill.text = "등록 후 변경됨"
                    UiColors.applyPill(
                        b.registeredPill,
                        UiColors.Pair2(UiColors.color(ctx, R.color.warn_fg), UiColors.color(ctx, R.color.warn_bg))
                    )
                } else {
                    // 앱(비서)이 처리한 결과 → 주 색 (완료 상태의 초록과 구분)
                    b.registeredPill.text = "등록됨"
                    UiColors.applyPill(
                        b.registeredPill,
                        UiColors.Pair2(UiColors.color(ctx, R.color.md_on_primary_container), UiColors.color(ctx, R.color.md_primary_container))
                    )
                }
            } else {
                b.registeredPill.visibility = View.GONE
            }

            b.titleText.text = item.extractedTitle.ifBlank { item.title.ifBlank { item.appName } }
            b.extractText.text = DateText.due(item.dueAt, item.hasTime)
            b.bodyText.text = listOf(item.title, item.text).filter { it.isNotBlank() }.joinToString(" · ")

            // 분석이 확실한(분류와 기한이 모두 있는) 새 알림은 카드에서 바로 처리
            val confident = !item.registered && item.dueAt != null && item.category != Category.GENERAL
            b.quickActions.visibility = if (confident) View.VISIBLE else View.GONE
            b.registerButton.setOnClickListener { onRegister(item) }
            b.ignoreButton.setOnClickListener { onIgnore(item) }
            val strong = item.id in highlighted
            b.root.strokeWidth = ((if (strong) 2 else 1) * ctx.resources.displayMetrics.density).toInt()
            b.root.strokeColor = UiColors.color(ctx, if (strong) R.color.md_primary else R.color.md_outline_soft)
            b.root.setOnClickListener { onClick(item) }
            b.root.setOnLongClickListener { onLongClick(it, item); true }
        }
    }

    companion object {
        private const val PAYLOAD_TIME = "time"
        private const val TYPE_HEADER = 0
        private const val TYPE_CARD = 1
        private const val HIGHLIGHT_MS = 2500L

        private val DIFF = object : DiffUtil.ItemCallback<InboxRow>() {
            override fun areItemsTheSame(a: InboxRow, b: InboxRow) =
                if (a is InboxRow.Card && b is InboxRow.Card) a.item.id == b.item.id else a == b
            override fun areContentsTheSame(a: InboxRow, b: InboxRow) = a == b
        }
    }
}
