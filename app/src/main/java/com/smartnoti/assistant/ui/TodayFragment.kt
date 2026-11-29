package com.smartnoti.assistant.ui

import android.app.TimePickerDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.database.ContentObserver
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.smartnoti.assistant.R
import com.smartnoti.assistant.briefing.Briefing
import com.smartnoti.assistant.briefing.DailyPlanner
import com.smartnoti.assistant.briefing.DailyPlanner.Group
import com.smartnoti.assistant.briefing.DailyPlanner.Kind
import com.smartnoti.assistant.briefing.DailyPlanner.PlanItem
import com.smartnoti.assistant.data.Repository
import com.smartnoti.assistant.data.TaskItem
import com.smartnoti.assistant.data.TaskStatus
import com.smartnoti.assistant.databinding.FragmentTodayBinding
import com.smartnoti.assistant.databinding.ItemInboxHeaderBinding
import com.smartnoti.assistant.databinding.ItemPlanBinding
import com.smartnoti.assistant.databinding.ViewTodayHeaderBinding
import com.smartnoti.assistant.util.ClickGuard
import com.smartnoti.assistant.util.DeviceCalendar
import com.smartnoti.assistant.util.DeviceEvent
import com.smartnoti.assistant.util.Prefs
import com.smartnoti.assistant.util.UiColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 오늘 탭: 오늘 꼭 해야 할 일(내 할 일 + 기기 캘린더 일정)을 한 화면에 1, 2, 3 … 순서로.
 * 순서 규칙은 [DailyPlanner] 에 있다.
 */
class TodayFragment : Fragment(R.layout.fragment_today) {

    private var _binding: FragmentTodayBinding? = null
    private var _header: ViewTodayHeaderBinding? = null
    private lateinit var adapter: PlanAdapter
    private lateinit var repo: Repository

    private var tasks: List<TaskItem> = emptyList()
    private var events: List<DeviceEvent> = emptyList()
    private var eventsDay: LocalDate? = null
    private var eventsJob: Job? = null
    private var observing = false

    private val calendarObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = loadEvents()
    }

    private val calendarPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                loadEvents()
                observeCalendar()
            } else if (!shouldShowRequestPermissionRationale(DeviceCalendar.PERMISSION)) {
                Toast.makeText(requireContext(), "설정의 권한에서 ‘캘린더’를 허용해 주세요", Toast.LENGTH_LONG).show()
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        .setData(Uri.fromParts("package", requireContext().packageName, null))
                )
            }
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentTodayBinding.bind(view)
        _binding = b
        repo = Repository.get(requireContext())

        b.todayRecycler.layoutManager = LinearLayoutManager(requireContext()) // 머리 화면 inflate 전에 필요
        val header = ViewTodayHeaderBinding.inflate(layoutInflater, b.todayRecycler, false)
        _header = header
        adapter = PlanAdapter(onClick = ::open, onDone = ::complete)
        b.todayRecycler.adapter = ConcatAdapter(SingleViewAdapter(header.root), adapter)
        b.todayRecycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (!isHidden) (activity as? MainActivity)?.onListScrolled(dy)
            }
        })
        header.briefingButton.setOnClickListener { showBriefingOptions() }
        header.sendNowButton.setOnClickListener { sendBriefingNow() }

        header.calendarStatus.setOnClickListener {
            if (!DeviceCalendar.hasPermission(requireContext())) {
                calendarPermission.launch(DeviceCalendar.PERMISSION)
            } else {
                runCatching { startActivity(Intent(Settings.ACTION_SYNC_SETTINGS)) }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                repo.tasks.observeAll().collect {
                    tasks = it
                    render()
                }
            }
        }
        // 시간이 지나면 '진행 중', '지난 일정'이 바뀌므로 1분마다 다시 정리. 날짜가 바뀌면 일정도 다시 읽는다
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(60_000L)
                    if (eventsDay != LocalDate.now()) loadEvents() else render()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        loadEvents()
        observeCalendar()
    }

    override fun onPause() {
        super.onPause()
        if (observing) {
            requireContext().contentResolver.unregisterContentObserver(calendarObserver)
            observing = false
        }
    }

    private fun observeCalendar() {
        val context = requireContext()
        if (observing || !DeviceCalendar.hasPermission(context)) return
        context.contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, calendarObserver)
        observing = true
    }

    private fun loadEvents() {
        if (_binding == null || view == null) return
        val context = requireContext().applicationContext
        val day = LocalDate.now()
        eventsJob?.cancel()
        eventsJob = viewLifecycleOwner.lifecycleScope.launch {
            events = withContext(Dispatchers.IO) { DeviceCalendar.eventsOn(context, day) }
            eventsDay = day
            render()
        }
    }

    private fun render() {
        val header = _header ?: return
        val now = LocalDateTime.now()
        val plan = DailyPlanner.plan(tasks, events, now)
        val ranked = plan.ranked

        header.dateTitle.text = now.format(DATE_TITLE)
        header.summaryText.text = when {
            ranked.isEmpty() && plan.doneToday > 0 -> "오늘 할 일을 모두 끝냈어요 (${plan.doneToday}개 완료)"
            ranked.isEmpty() -> "오늘은 꼭 해야 할 일이 없어요"
            else -> buildString {
                append("꼭 할 일 ${ranked.size}개")
                plan.nextAppointment?.let { next ->
                    append(" · 다음 약속 ").append(next.timeLabel.substringBefore("–")).append(' ').append(next.title)
                }
            }
        }
        header.briefingButton.text = if (Prefs.briefingEnabled(requireContext())) {
            "매일 ${Prefs.briefingTime(requireContext()).format(TIME)} 아침 브리핑"
        } else {
            "아침 브리핑 꺼짐"
        }
        header.ruleText.text = "순서: ${DailyPlanner.RULE}"
        header.ruleText.visibility = if (ranked.size > 1) View.VISIBLE else View.GONE

        val connected = DeviceCalendar.hasPermission(requireContext())
        header.calendarStatus.text = "구글 캘린더 일정도 오늘 계획에 넣기 · 눌러서 연결"
        header.calendarStatus.visibility = if (connected) View.GONE else View.VISIBLE

        val rows = mutableListOf<PlanRow>()
        if (ranked.isNotEmpty()) {
            rows += PlanRow.Header("꼭 할 일")
            ranked.forEach { rows += PlanRow.Item(it) }
        }
        for (group in listOf(Group.ALL_DAY, Group.PASSED)) {
            val items = plan.items.filter { it.group == group }
            if (items.isEmpty()) continue
            rows += PlanRow.Header(group.label)
            items.forEach { rows += PlanRow.Item(it) }
        }
        adapter.submitList(rows)

        (activity as? MainActivity)?.setSummary(
            R.id.nav_today,
            if (ranked.isEmpty()) "" else "꼭 할 일 ${ranked.size}개 · 완료 ${plan.doneToday}개"
        )
    }

    /** 아침 브리핑 시간 바꾸기 / 켜고 끄기 */
    private fun showBriefingOptions() {
        val context = requireContext()
        val enabled = Prefs.briefingEnabled(context)
        val time = Prefs.briefingTime(context)
        MaterialAlertDialogBuilder(context)
            .setTitle("아침 브리핑")
            .setMessage("매일 정한 시각에 오늘 꼭 할 일을 순서대로 알림으로 보내요.")
            .setPositiveButton(if (enabled) "시간 바꾸기" else "켜기") { _, _ ->
                TimePickerDialog(context, { _, h, m ->
                    Prefs.setBriefingTime(context, LocalTime.of(h, m))
                    Prefs.setBriefingEnabled(context, true)
                    Briefing.schedule(context)
                    render()
                    (activity as? MainActivity)?.showMessage("매일 ${LocalTime.of(h, m).format(TIME)}에 알려 드릴게요")
                }, time.hour, time.minute, true).show()
            }
            .setNegativeButton(if (enabled) "끄기" else "취소") { _, _ ->
                if (enabled) {
                    Prefs.setBriefingEnabled(context, false)
                    Briefing.schedule(context)
                    render()
                }
            }
            .show()
    }

    private fun sendBriefingNow() {
        val app = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            val sent = withContext(Dispatchers.IO) { Briefing.post(app) }
            (activity as? MainActivity)?.showMessage(
                if (sent) "오늘 계획을 알림으로 보냈어요" else "알림 권한이 꺼져 있어 보낼 수 없어요 · 설정에서 허용해 주세요"
            )
        }
    }

    private fun open(item: PlanItem) {
        if (!ClickGuard.allow()) return
        when (item.kind) {
            Kind.TASK -> startActivity(ReviewActivity.forTask(requireContext(), item.refId))
            Kind.EVENT -> DeviceCalendar.open(requireContext(), item.refId, item.beginMs, item.endMs)
        }
    }

    private fun complete(item: PlanItem) {
        val previous = item.status ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            repo.tasks.updateStatus(item.refId, TaskStatus.DONE, System.currentTimeMillis())
            (activity as? MainActivity)?.showMessage("‘${item.title}’ 완료!", "되돌리기") {
                lifecycleScope.launch { repo.tasks.updateStatus(item.refId, previous, System.currentTimeMillis()) }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
        _header = null
    }

    private companion object {
        val DATE_TITLE: DateTimeFormatter = DateTimeFormatter.ofPattern("M월 d일 EEEE", Locale.KOREAN)
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}

sealed interface PlanRow {
    data class Header(val label: String) : PlanRow
    data class Item(val item: PlanItem) : PlanRow
}

/** 오늘 계획 목록: 묶음 머리글 + 순번 카드 */
class PlanAdapter(
    private val onClick: (PlanItem) -> Unit,
    private val onDone: (PlanItem) -> Unit
) : ListAdapter<PlanRow, RecyclerView.ViewHolder>(DIFF) {

    override fun getItemViewType(position: Int) = if (getItem(position) is PlanRow.Header) 0 else 1

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == 0) {
            HeaderVH(ItemInboxHeaderBinding.inflate(inflater, parent, false))
        } else {
            VH(ItemPlanBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = getItem(position)) {
            is PlanRow.Header -> (holder as HeaderVH).b.headerText.text = row.label
            is PlanRow.Item -> (holder as VH).bind(row.item)
        }
    }

    class HeaderVH(val b: ItemInboxHeaderBinding) : RecyclerView.ViewHolder(b.root)

    inner class VH(private val b: ItemPlanBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(item: PlanItem) {
            val ctx = b.root.context
            val rank = item.rank
            if (rank != null) {
                b.rankText.visibility = View.VISIBLE
                b.rankText.text = rank.toString()
                val (fg, bg) = when (item.group) {
                    Group.OVERDUE -> R.color.md_on_primary to R.color.danger
                    Group.TIMED -> R.color.md_on_primary to R.color.md_primary
                    else -> R.color.md_on_primary_container to R.color.md_primary_container
                }
                b.rankText.setTextColor(ContextCompat.getColor(ctx, fg))
                ViewCompat.setBackgroundTintList(b.rankText, ColorStateList.valueOf(ContextCompat.getColor(ctx, bg)))
            } else {
                b.rankText.visibility = View.INVISIBLE
            }

            b.planTitle.text = item.title
            b.planTime.text = item.timeLabel
            b.planTime.setTextColor(
                ContextCompat.getColor(ctx, if (item.group == Group.OVERDUE) R.color.danger else R.color.text_muted)
            )
            b.planPlace.text = item.location
            b.planPlace.visibility = if (item.location.isBlank()) View.GONE else View.VISIBLE

            // 출처: 내 할 일이면 분류, 캘린더 일정이면 캘린더 이름 + 캘린더 색 점
            if (item.kind == Kind.TASK) {
                val category = item.category
                b.sourceTag.text = category?.label ?: "할 일"
                category?.let { UiColors.applyPill(b.sourceTag, UiColors.category(ctx, it)) }
                b.sourceTag.setCompoundDrawablesRelative(null, null, null, null)
            } else {
                b.sourceTag.text = item.calendarName.ifBlank { "캘린더" }
                UiColors.applyPill(b.sourceTag, UiColors.category(ctx, com.smartnoti.assistant.data.Category.GENERAL))
                val dot = ContextCompat.getDrawable(ctx, R.drawable.ic_status_dot)?.mutate()?.apply {
                    setTint(item.color ?: ContextCompat.getColor(ctx, R.color.md_primary))
                    setBounds(0, 0, dp(ctx, 8), dp(ctx, 8))
                }
                b.sourceTag.setCompoundDrawablesRelative(dot, null, null, null)
            }

            val canComplete = item.kind == Kind.TASK && item.status != TaskStatus.DONE
            b.doneButton.visibility = if (canComplete) View.VISIBLE else View.GONE
            b.doneButton.setOnClickListener { onDone(item) }
            b.planCard.alpha = if (item.group == Group.PASSED) 0.6f else 1f
            b.planCard.contentDescription = listOfNotNull(
                rank?.let { "${it}번" }, item.title, item.timeLabel, item.location.ifBlank { null }
            ).joinToString(", ")
            b.planCard.setOnClickListener { onClick(item) }
        }
    }

    private fun dp(ctx: android.content.Context, v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<PlanRow>() {
            override fun areItemsTheSame(a: PlanRow, b: PlanRow) = when {
                a is PlanRow.Item && b is PlanRow.Item -> a.item.kind == b.item.kind && a.item.refId == b.item.refId
                a is PlanRow.Header && b is PlanRow.Header -> a.label == b.label
                else -> false
            }
            override fun areContentsTheSame(a: PlanRow, b: PlanRow) = a == b
        }
    }
}
