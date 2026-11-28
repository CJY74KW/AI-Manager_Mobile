package com.smartnoti.assistant.ui

import android.os.Bundle
import android.view.View
import androidx.appcompat.widget.PopupMenu
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.smartnoti.assistant.R
import com.smartnoti.assistant.data.Category
import com.smartnoti.assistant.data.NotificationCandidate
import com.smartnoti.assistant.data.Repository
import com.smartnoti.assistant.databinding.FragmentListBinding
import com.smartnoti.assistant.util.ClickGuard
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 알림함: 수집한 알림 후보 목록 + 분류 필터 */
class InboxFragment : Fragment(R.layout.fragment_list) {

    private var _binding: FragmentListBinding? = null
    private val binding get() = _binding!!

    private lateinit var adapter: CandidateAdapter
    private lateinit var chips: FilterChips<Category>
    private var all: List<NotificationCandidate> = emptyList()
    private var filter: Category? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentListBinding.bind(view)
        val repo = Repository.get(requireContext())

        adapter = CandidateAdapter(
            onClick = { candidate ->
                if (ClickGuard.allow()) startActivity(ReviewActivity.forCandidate(requireContext(), candidate.id))
            },
            onLongClick = { anchor, candidate ->
                PopupMenu(requireContext(), anchor).apply {
                    menu.add("알림 삭제").setOnMenuItemClickListener { deleteWithUndo(candidate); true }
                    show()
                }
            }
        )
        binding.recycler.layoutManager = LinearLayoutManager(requireContext())
        binding.recycler.adapter = adapter
        binding.recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (!isHidden) (activity as? MainActivity)?.onListScrolled(dy)
            }
        })

        chips = FilterChips(
            binding.chipGroup,
            listOf(null to "전체") + Category.entries.map { it to it.label }
        ) { selected ->
            filter = selected
            render()
        }

        binding.emptyIcon.setImageResource(R.drawable.ic_inbox)

        // 좌우로 밀어서 알림 삭제 (되돌리기 가능)
        ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT) {
            override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder, t: RecyclerView.ViewHolder) = false
            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                val position = viewHolder.bindingAdapterPosition
                if (position == RecyclerView.NO_POSITION) return
                deleteWithUndo(adapter.currentList[position])
            }
        }).attachToRecyclerView(binding.recycler)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                repo.candidates.observeAll().collect { list ->
                    all = list
                    render()
                }
            }
        }

        // 화면이 보이는 동안 '방금'/'N분 전' 표시를 주기적으로 갱신 (DB 변경이 없어도 시간은 흐름)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    adapter.refreshRelativeTimes()
                    delay(TIME_REFRESH_MS)
                }
            }
        }
    }

    private fun deleteWithUndo(item: NotificationCandidate) {
        val repo = Repository.get(requireContext())
        viewLifecycleOwner.lifecycleScope.launch { repo.candidates.delete(item) }
        (activity as? MainActivity)?.showMessage("알림을 삭제했어요", "되돌리기") {
            lifecycleScope.launch { repo.candidates.insert(item) }
        }
    }

    private fun render() {
        val b = _binding ?: return
        val shown = all.filter { filter == null || it.category == filter }
        val previousFirst = adapter.currentList.firstOrNull()
        adapter.submitList(shown) {
            // 새 알림·갱신된 알림이 맨 위로 오면 목록도 맨 위로 이동
            if (shown.firstOrNull() != previousFirst) _binding?.recycler?.scrollToPosition(0)
        }
        chips.updateCounts { key -> all.count { key == null || it.category == key } }

        val pending = all.count { !it.registered }
        (activity as? MainActivity)?.setSummary(
            R.id.nav_inbox, if (all.isEmpty()) "" else "검토할 알림 ${pending}개 · 전체 ${all.size}개"
        )

        val empty = shown.isEmpty()
        b.emptyView.visibility = if (empty) View.VISIBLE else View.GONE
        if (empty) {
            if (all.isEmpty()) {
                b.emptyTitle.text = "아직 수집된 알림이 없어요"
                b.emptyBody.text = "오른쪽 아래 ‘테스트 알림’으로 시연용 알림을 보내 보세요.\n선택한 앱의 알림이 도착하면 여기에 정리돼요."
            } else {
                b.emptyTitle.text = "‘${filter?.label}’ 알림이 없어요"
                b.emptyBody.text = "다른 분류를 선택해 보세요."
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val TIME_REFRESH_MS = 30_000L
    }
}
