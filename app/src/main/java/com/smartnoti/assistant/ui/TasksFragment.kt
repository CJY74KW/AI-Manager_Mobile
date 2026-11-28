package com.smartnoti.assistant.ui

import android.os.Bundle
import android.view.View
import androidx.appcompat.widget.PopupMenu
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.smartnoti.assistant.R
import com.smartnoti.assistant.data.Repository
import com.smartnoti.assistant.data.TaskItem
import com.smartnoti.assistant.data.TaskStatus
import com.smartnoti.assistant.databinding.FragmentListBinding
import com.smartnoti.assistant.util.CalendarHelper
import com.smartnoti.assistant.util.ClickGuard
import com.smartnoti.assistant.util.DateText
import kotlinx.coroutines.launch

/** 할 일 목록: 기한순 조회, 상태 변경, 수정·삭제, 캘린더 추가 */
class TasksFragment : Fragment(R.layout.fragment_list) {

    private var _binding: FragmentListBinding? = null
    private val binding get() = _binding!!

    private lateinit var adapter: TaskAdapter
    private lateinit var chips: FilterChips<TaskStatus>
    private var all: List<TaskItem> = emptyList()
    private var filter: TaskStatus? = null
    private var query = ""
    private var doneExpanded = false
    private var newestCreated = -1L
    private lateinit var repo: Repository

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentListBinding.bind(view)
        repo = Repository.get(requireContext())

        adapter = TaskAdapter(
            onClick = { openEditor(it) },
            onStatusClick = { anchor, task -> showStatusMenu(anchor, task) },
            onMoreClick = { anchor, task -> showMenu(anchor, task) },
            onToggleDone = {
                doneExpanded = !doneExpanded
                render()
            }
        )
        binding.recycler.layoutManager =
            columnsLayoutManager(requireContext(), adapter) { adapter.currentList[it] is TaskRow.Header }
        binding.recycler.adapter = adapter
        binding.recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (!isHidden) (activity as? MainActivity)?.onListScrolled(dy)
            }
        })

        chips = FilterChips(
            binding.chipGroup,
            listOf(null to "전체") + TaskStatus.entries.map { it to it.label }
        ) { selected ->
            filter = selected
            render()
        }
        binding.searchInput.doAfterTextChanged {
            query = it?.toString()?.trim().orEmpty()
            render()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                repo.tasks.observeAll().collect { list ->
                    all = list
                    if (newestCreated >= 0) {
                        val fresh = list.filter { it.createdAt > newestCreated }.map { it.id }
                        if (fresh.isNotEmpty()) adapter.highlight(fresh, binding.recycler)
                    }
                    newestCreated = maxOf(newestCreated, list.maxOfOrNull { it.createdAt } ?: 0L)
                    render()
                }
            }
        }
    }

    private fun openEditor(task: TaskItem) {
        if (!ClickGuard.allow()) return
        startActivity(ReviewActivity.forTask(requireContext(), task.id))
    }

    private fun showMenu(anchor: View, task: TaskItem) {
        val popup = PopupMenu(requireContext(), anchor)
        popup.menuInflater.inflate(R.menu.menu_task_item, popup.menu)
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_calendar -> CalendarHelper.addToCalendar(requireContext(), task)
                R.id.action_delete -> confirmDelete(task)
            }
            true
        }
        popup.show()
    }

    /** 상태 표시를 누르면 세 가지 중에서 고른다 (무엇으로 바뀌는지 미리 보이게) */
    private fun showStatusMenu(anchor: View, task: TaskItem) {
        val popup = PopupMenu(requireContext(), anchor)
        TaskStatus.entries.forEachIndexed { i, status ->
            popup.menu.add(0, i, i, status.label).apply {
                isCheckable = true
                isChecked = status == task.status
            }
        }
        popup.menu.setGroupCheckable(0, true, true)
        popup.setOnMenuItemClickListener { item ->
            val status = TaskStatus.entries[item.itemId]
            viewLifecycleOwner.lifecycleScope.launch {
                repo.tasks.updateStatus(task.id, status, System.currentTimeMillis())
            }
            true
        }
        popup.show()
    }

    /** 기한 임박 순 묶음. 완료한 일은 맨 아래에 접어 둔다 */
    private fun buildRows(list: List<TaskItem>): List<TaskRow> {
        val (done, open) = list.partition { it.status == TaskStatus.DONE }
        val rows = mutableListOf<TaskRow>()
        open.groupBy { item ->
            val days = item.dueAt?.let { DateText.daysLeft(it) }
            when {
                days == null -> "기한 없음"
                days < 0 -> "기한 지남"
                days == 0 -> "오늘"
                days <= 7 -> "7일 안"
                else -> "나중"
            }
        }.forEach { (label, items) ->
            rows += TaskRow.Header(label)
            items.forEach { rows += TaskRow.Card(it) }
        }
        if (done.isNotEmpty()) {
            val onlyDone = filter == TaskStatus.DONE || query.isNotEmpty()
            val expanded = onlyDone || doneExpanded
            rows += TaskRow.Header("완료 ${done.size}개", collapsible = !onlyDone, expanded = expanded)
            if (expanded) done.forEach { rows += TaskRow.Card(it) }
        }
        return rows
    }

    private fun confirmDelete(task: TaskItem) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("할 일을 삭제할까요?")
            .setMessage("‘${task.title}’ 항목이 목록에서 사라져요.")
            .setNegativeButton("취소", null)
            .setPositiveButton("삭제") { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    val deleted = repo.deleteTask(task)
                    (activity as? MainActivity)?.showMessage("할 일을 삭제했어요", "되돌리기") {
                        lifecycleScope.launch { repo.restoreTask(deleted) }
                    }
                }
            }
            .show()
    }

    private fun render() {
        val b = _binding ?: return
        val shown = all.filter {
            (filter == null || it.status == filter) && (query.isEmpty() || it.title.contains(query, ignoreCase = true))
        }
        adapter.submitList(buildRows(shown))
        // 할 일이 적을 때는 검색창을 숨겨 공간을 아낀다
        b.searchLayout.visibility = if (all.size >= SEARCH_MIN || query.isNotEmpty()) View.VISIBLE else View.GONE
        chips.updateCounts { key -> all.count { key == null || it.status == key } }

        val active = all.count { it.status != TaskStatus.DONE }
        (activity as? MainActivity)?.setSummary(
            R.id.nav_tasks, if (all.isEmpty()) "" else "남은 할 일 ${active}개 · 완료 ${all.size - active}개"
        )

        val empty = shown.isEmpty()
        b.emptyView.visibility = if (empty) View.VISIBLE else View.GONE
        if (empty) {
            if (query.isNotEmpty()) {
                b.emptyTitle.text = "‘$query’ 검색 결과가 없어요"
                b.emptyBody.text = "다른 제목으로 찾아 보세요."
            } else if (all.isEmpty()) {
                b.emptyTitle.text = "저장한 할 일이 없어요"
                b.emptyBody.text = "알림함에서 알림을 검토해 할 일로 저장하거나\n‘할 일 추가’로 직접 만들어 보세요."
            } else {
                b.emptyTitle.text = "‘${filter?.label}’ 상태인 할 일이 없어요"
                b.emptyBody.text = "다른 상태를 선택해 보세요."
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val SEARCH_MIN = 5
    }
}
