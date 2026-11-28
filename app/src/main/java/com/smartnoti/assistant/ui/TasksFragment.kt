package com.smartnoti.assistant.ui

import android.os.Bundle
import android.view.View
import androidx.appcompat.widget.PopupMenu
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.smartnoti.assistant.R
import com.smartnoti.assistant.data.Repository
import com.smartnoti.assistant.data.TaskItem
import com.smartnoti.assistant.data.TaskStatus
import com.smartnoti.assistant.databinding.FragmentListBinding
import com.smartnoti.assistant.util.CalendarHelper
import com.smartnoti.assistant.util.ClickGuard
import kotlinx.coroutines.launch

/** 할 일 목록: 기한순 조회, 상태 변경, 수정·삭제, 캘린더 추가 */
class TasksFragment : Fragment(R.layout.fragment_list) {

    private var _binding: FragmentListBinding? = null
    private val binding get() = _binding!!

    private lateinit var adapter: TaskAdapter
    private lateinit var chips: FilterChips<TaskStatus>
    private var all: List<TaskItem> = emptyList()
    private var filter: TaskStatus? = null
    private lateinit var repo: Repository

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentListBinding.bind(view)
        repo = Repository.get(requireContext())

        adapter = TaskAdapter(
            onClick = { openEditor(it) },
            onStatusClick = { task ->
                viewLifecycleOwner.lifecycleScope.launch {
                    repo.tasks.advanceStatus(task.id, System.currentTimeMillis())
                }
            },
            onMoreClick = { anchor, task -> showMenu(anchor, task) }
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
            listOf(null to "전체") + TaskStatus.entries.map { it to it.label }
        ) { selected ->
            filter = selected
            render()
        }
        binding.emptyIcon.setImageResource(R.drawable.ic_task)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                repo.tasks.observeAll().collect { list ->
                    all = list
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
                R.id.action_edit -> openEditor(task)
                R.id.action_calendar -> CalendarHelper.addToCalendar(requireContext(), task)
                R.id.action_delete -> confirmDelete(task)
            }
            true
        }
        popup.show()
    }

    private fun confirmDelete(task: TaskItem) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("할 일을 삭제할까요?")
            .setMessage("‘${task.title}’")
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
        val shown = all.filter { filter == null || it.status == filter }
        adapter.submitList(shown)
        chips.updateCounts { key -> all.count { key == null || it.status == key } }

        val active = all.count { it.status != TaskStatus.DONE }
        (activity as? MainActivity)?.setSummary(
            R.id.nav_tasks, if (all.isEmpty()) "" else "남은 할 일 ${active}개 · 완료 ${all.size - active}개"
        )

        val empty = shown.isEmpty()
        b.emptyView.visibility = if (empty) View.VISIBLE else View.GONE
        if (empty) {
            if (all.isEmpty()) {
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
}
