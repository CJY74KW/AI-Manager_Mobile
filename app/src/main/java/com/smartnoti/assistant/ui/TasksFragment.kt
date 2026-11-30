package com.smartnoti.assistant.ui

import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.provider.Settings
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.widget.PopupMenu
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.smartnoti.assistant.R
import com.smartnoti.assistant.data.Repository
import com.smartnoti.assistant.data.TaskItem
import com.smartnoti.assistant.data.TaskStatus
import com.smartnoti.assistant.databinding.FragmentListBinding
import com.smartnoti.assistant.databinding.FragmentTasksBinding
import com.smartnoti.assistant.databinding.ViewCalendarHeaderBinding
import com.smartnoti.assistant.util.CalendarHelper
import com.smartnoti.assistant.util.ClickGuard
import com.smartnoti.assistant.util.DateText
import com.smartnoti.assistant.util.DeviceCalendar
import com.smartnoti.assistant.util.DeviceEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth

/** 할 일 목록: 기한순 조회(목록 보기에는 앞으로 2주의 캘린더 일정도 함께), 상태 변경, 수정·삭제, 캘린더 추가 */
class TasksFragment : Fragment(R.layout.fragment_tasks) {

    private var _binding: FragmentListBinding? = null
    private val binding get() = _binding!!

    // ---- 달력 보기 ----
    private var _root: FragmentTasksBinding? = null
    private var _calendar: ViewCalendarHeaderBinding? = null
    private lateinit var dayAdapter: TaskAdapter
    private var selectedDate: LocalDate = LocalDate.now()
    private var month: YearMonth = YearMonth.now()

    // ---- 기기 캘린더 일정 (읽기 전용) ----
    private lateinit var eventAdapter: EventAdapter
    private var events: Map<LocalDate, List<DeviceEvent>> = emptyMap()
    /** 목록 보기에 함께 보여 줄 오늘부터 [LIST_DAYS] 일 동안의 일정 */
    private var upcoming: List<DeviceEvent> = emptyList()
    private var hasDeviceCalendars = true
    private var eventsJob: Job? = null
    private var observing = false

    /** 동기화 등으로 기기 캘린더가 바뀌면 화면을 켜 둔 채로도 다시 읽는다 */
    private val calendarObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = loadEvents()
    }

    private val calendarPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                loadEvents()
                observeCalendar()
            } else if (!shouldShowRequestPermissionRationale(DeviceCalendar.PERMISSION)) {
                // 다시 물을 수 없는 상태 → 앱 정보 화면에서 직접 허용
                Toast.makeText(requireContext(), "설정의 권한에서 ‘캘린더’를 허용해 주세요", Toast.LENGTH_LONG).show()
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        .setData(Uri.fromParts("package", requireContext().packageName, null))
                )
            }
        }

    /** 달력에서 '할 일 추가'를 누르면 선택한 날짜를 기한으로 채운다 (목록 보기면 null) */
    val dateForNewTask: LocalDate?
        get() = if (_root?.calendarRecycler?.visibility == View.VISIBLE) selectedDate else null

    private lateinit var adapter: TaskAdapter
    private var all: List<TaskItem> = emptyList()
    private var newestCreated = -1L
    private lateinit var repo: Repository

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val root = FragmentTasksBinding.bind(view)
        _root = root
        _binding = root.listPane
        repo = Repository.get(requireContext())

        adapter = TaskAdapter(
            onClick = { openEditor(it) },
            onStatusClick = { anchor, task -> showStatusMenu(anchor, task) },
            onMoreClick = { anchor, task -> showMenu(anchor, task) },
            onEventClick = { openEvent(it) },
            // 목록 보기: 내 할 일도 캘린더 일정과 같은 모양으로
            compact = true,
            onLongClick = { anchor, task -> showListMenu(anchor, task) }
        )
        binding.recycler.layoutManager =
            LinearLayoutManager(requireContext())
        binding.recycler.adapter = adapter

        setupCalendar(root, savedInstanceState)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                repo.tasks.observeAll().collect { list ->
                    all = list
                    if (newestCreated >= 0) {
                        val fresh = list.filter { it.createdAt > newestCreated }.map { it.id }
                        // 새로 저장한 할 일의 날짜를 달력에서 바로 보여 준다
                        list.firstOrNull { it.id in fresh }?.dueAt?.let { select(dayOf(it)) }
                    }
                    newestCreated = maxOf(newestCreated, list.maxOfOrNull { it.createdAt } ?: 0L)
                    render()
                }
            }
        }
    }

    private fun setupCalendar(root: FragmentTasksBinding, state: Bundle?) {
        state?.getString(KEY_DATE)?.let { selectedDate = LocalDate.parse(it) }
        month = state?.getString(KEY_MONTH)?.let { YearMonth.parse(it) } ?: YearMonth.from(selectedDate)

        root.calendarRecycler.layoutManager = LinearLayoutManager(requireContext()) // inflate 전에 필요
        val header = ViewCalendarHeaderBinding.inflate(layoutInflater, root.calendarRecycler, false)
        _calendar = header
        dayAdapter = TaskAdapter(
            onClick = { openEditor(it) },
            onStatusClick = { anchor, task -> showStatusMenu(anchor, task) },
            onMoreClick = { anchor, task -> showMenu(anchor, task) }
        )
        eventAdapter = EventAdapter { openEvent(it) }
        root.calendarRecycler.adapter = ConcatAdapter(SingleViewAdapter(header.root), dayAdapter, eventAdapter)
        header.calendarStatus.setOnClickListener {
            if (!DeviceCalendar.hasPermission(requireContext())) {
                calendarPermission.launch(DeviceCalendar.PERMISSION)
            } else {
                // 계정이 없으면 계정 추가 화면으로
                runCatching { startActivity(Intent(Settings.ACTION_SYNC_SETTINGS)) }
            }
        }
        root.calendarRecycler.itemAnimator = null

        header.prevMonth.setOnClickListener { moveMonth(-1) }
        header.nextMonth.setOnClickListener { moveMonth(1) }
        header.todayButton.setOnClickListener { select(LocalDate.now()) }
        header.monthView.onMonthSwipe = { moveMonth(it) }
        header.monthView.onDayClick = { select(it) }

        // 앱을 새로 열면 항상 달력 보기로 시작. 화면 회전 등으로 다시 만들어질 때만 고른 보기를 이어 간다
        val list = state?.getBoolean(KEY_AS_LIST) ?: false
        root.modeGroup.check(if (list) R.id.modeList else R.id.modeCalendar)
        showMode(list)
        root.modeGroup.addOnButtonCheckedListener { _, id, checked ->
            if (!checked) return@addOnButtonCheckedListener
            showMode(id == R.id.modeList)
        }
    }

    private fun showMode(list: Boolean) {
        val root = _root ?: return
        root.listPane.root.visibility = if (list) View.VISIBLE else View.GONE
        root.calendarRecycler.visibility = if (list) View.GONE else View.VISIBLE
    }

    private fun moveMonth(delta: Long) {
        val next = month.plusMonths(delta)
        // 이동한 달이 이번 달이면 오늘, 아니면 1일을 선택
        select(if (next == YearMonth.now()) LocalDate.now() else next.atDay(1))
    }

    private fun select(date: LocalDate) {
        selectedDate = date
        val changed = YearMonth.from(date) != month
        month = YearMonth.from(date)
        renderCalendar()
        if (changed) loadEvents()
    }

    override fun onResume() {
        super.onResume()
        loadEvents() // 캘린더 앱에서 바꾼 내용·권한 변경 반영
        observeCalendar()
    }

    private fun observeCalendar() {
        val context = requireContext()
        if (observing || !DeviceCalendar.hasPermission(context)) return
        context.contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, calendarObserver)
        observing = true
    }

    override fun onPause() {
        super.onPause()
        if (observing) {
            requireContext().contentResolver.unregisterContentObserver(calendarObserver)
            observing = false
        }
    }

    /** 보이는 달(앞뒤 주 포함)과 목록 보기용(오늘부터 2주) 기기 일정을 백그라운드에서 읽는다 */
    private fun loadEvents() {
        if (_calendar == null || view == null) return
        val context = requireContext().applicationContext
        val target = month
        eventsJob?.cancel()
        eventsJob = viewLifecycleOwner.lifecycleScope.launch {
            val (found, any) = withContext(Dispatchers.IO) {
                val from = target.atDay(1).minusDays(7)
                val to = target.atEndOfMonth().plusDays(7)
                val allowed = DeviceCalendar.hasPermission(context)
                DeviceCalendar.eventsByDay(context, from, to) to (!allowed || DeviceCalendar.hasCalendars(context))
            }
            upcoming = withContext(Dispatchers.IO) { DeviceCalendar.upcoming(context, LocalDate.now(), LIST_DAYS) }
            events = found
            hasDeviceCalendars = any
            render()
        }
    }

    private fun openEvent(event: DeviceEvent) {
        if (!ClickGuard.allow()) return
        DeviceCalendar.open(requireContext(), event.eventId, event.beginMs, event.endMs)
    }

    private fun dayOf(ms: Long) = DateText.toDateTime(ms).toLocalDate()

    private fun renderCalendar() {
        val header = _calendar ?: return
        val byDay = all.filter { it.dueAt != null }
            .sortedWith(compareBy<TaskItem> { it.status == TaskStatus.DONE }.thenBy { it.dueAt })
            .groupBy { dayOf(it.dueAt!!) }
        header.monthText.text = "${month.year}년 ${month.monthValue}월"
        header.monthView.show(month, selectedDate, byDay, events)

        val status = when {
            !DeviceCalendar.hasPermission(requireContext()) -> "구글 캘린더 일정도 함께 보기 · 눌러서 연결"
            !hasDeviceCalendars -> "기기에 캘린더가 없어요 · 눌러서 Google 계정 추가"
            else -> null
        }
        header.calendarStatus.text = status
        header.calendarStatus.visibility = if (status == null) View.GONE else View.VISIBLE
        eventAdapter.submit(events[selectedDate].orEmpty())

        val items = byDay[selectedDate].orEmpty()
        val day = DateText.formatDate(selectedDate)
        val rows = mutableListOf<TaskRow>(
            TaskRow.Header(if (items.isEmpty()) "$day · 할 일 없음" else "$day · ${items.size}개")
        )
        items.forEach { rows += TaskRow.Card(it) }
        val undated = all.filter { it.dueAt == null && it.status != TaskStatus.DONE }
        if (undated.isNotEmpty()) {
            rows += TaskRow.Header("기한 없는 할 일 ${undated.size}개")
            undated.forEach { rows += TaskRow.Card(it) }
        }
        dayAdapter.submitList(rows)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_DATE, selectedDate.toString())
        outState.putString(KEY_MONTH, month.toString())
        outState.putBoolean(KEY_AS_LIST, _root?.listPane?.root?.visibility == View.VISIBLE)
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

    /** 목록 보기에서 할 일을 길게 누르면: 상태 선택 + 캘린더에 추가 + 삭제 */
    private fun showListMenu(anchor: View, task: TaskItem) {
        val popup = PopupMenu(requireContext(), anchor)
        TaskStatus.entries.forEachIndexed { i, status ->
            popup.menu.add(GROUP_STATUS, i, i, status.label).apply {
                isCheckable = true
                isChecked = status == task.status
            }
        }
        popup.menu.setGroupCheckable(GROUP_STATUS, true, true)
        popup.menu.add(GROUP_ACTION, R.id.action_calendar, 10, "캘린더에 추가")
        popup.menu.add(GROUP_ACTION, R.id.action_delete, 11, "삭제")
        popup.setOnMenuItemClickListener { item ->
            when {
                item.groupId == GROUP_STATUS -> viewLifecycleOwner.lifecycleScope.launch {
                    repo.tasks.updateStatus(task.id, TaskStatus.entries[item.itemId], System.currentTimeMillis())
                }
                item.itemId == R.id.action_calendar -> CalendarHelper.addToCalendar(requireContext(), task)
                item.itemId == R.id.action_delete -> confirmDelete(task)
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

    private fun confirmDelete(task: TaskItem) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("할 일을 삭제할까요?")
            .setMessage("‘${task.title}’ 항목이 목록에서 사라져요.")
            .setNegativeButton("취소", null)
            .setPositiveButton("삭제") { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    repo.deleteTask(task)
                    (activity as? MainActivity)?.showMessage("할 일을 삭제했어요")
                }
            }
            .show()
    }

    private fun render() {
        val b = _binding ?: return
        renderCalendar()
        // 할 일(기한순)과 앞으로 2주의 캘린더 일정을 시간순으로 함께
        val rows = TaskListRows.merge(all, upcoming)
        adapter.submitList(rows)

        val empty = rows.isEmpty()
        b.emptyView.visibility = if (empty) View.VISIBLE else View.GONE
        if (empty) {
            b.emptyTitle.text = "저장한 할 일이 없어요"
            b.emptyBody.text = "‘할 일 추가’로 직접 만들어 보세요."
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
        _calendar = null
        _root = null
    }

    companion object {
        private const val KEY_DATE = "calendar_date"
        private const val KEY_MONTH = "calendar_month"
        private const val KEY_AS_LIST = "tasks_as_list"
        private const val LIST_DAYS = 14L
        private const val GROUP_STATUS = 1
        private const val GROUP_ACTION = 2
    }
}
