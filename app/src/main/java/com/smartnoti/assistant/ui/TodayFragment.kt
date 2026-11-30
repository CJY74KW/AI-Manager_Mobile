package com.smartnoti.assistant.ui

import android.annotation.SuppressLint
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
import android.view.MotionEvent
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
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.smartnoti.assistant.R
import com.smartnoti.assistant.briefing.Briefing
import com.smartnoti.assistant.briefing.DailyPlanner
import com.smartnoti.assistant.briefing.DailyPlanner.Group
import com.smartnoti.assistant.briefing.DailyPlanner.Kind
import com.smartnoti.assistant.briefing.DailyPlanner.PlanItem
import com.smartnoti.assistant.data.Category
import com.smartnoti.assistant.data.PlanCheck
import com.smartnoti.assistant.data.Repository
import com.smartnoti.assistant.data.TaskItem
import com.smartnoti.assistant.data.TaskStatus
import com.smartnoti.assistant.databinding.FragmentTodayBinding
import com.smartnoti.assistant.databinding.ItemPlanBinding
import com.smartnoti.assistant.databinding.ViewTodayHeaderBinding
import com.smartnoti.assistant.util.ClickGuard
import com.smartnoti.assistant.util.DeviceCalendar
import com.smartnoti.assistant.util.DeviceEvent
import com.smartnoti.assistant.util.Prefs
import com.smartnoti.assistant.util.UiColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 오늘 탭: 오늘 할 일(내 할 일 + 기기 캘린더 일정)을 한 줄로 1, 2, 3 … 순서로.
 * 처음 순서는 [DailyPlanner] 규칙을 따르고, 카드를 끌어서(손잡이 또는 길게 누르기) 우선순위를 직접 바꿀 수 있다.
 * 바꾼 순서는 SQLite 의 plan_order 표에 날짜별로 저장되고, 아침 브리핑도 그 순서를 따른다.
 * 시간이 지나도 카드 모양은 바뀌지 않고, 완료 여부는 맨 오른쪽 체크로만 나타낸다
 * (할 일 → tasks.status, 캘린더 일정 → plan_check 표).
 */
class TodayFragment : Fragment(R.layout.fragment_today) {

    private var _binding: FragmentTodayBinding? = null
    private var _header: ViewTodayHeaderBinding? = null
    private lateinit var adapter: PlanAdapter
    private lateinit var repo: Repository
    private lateinit var touchHelper: ItemTouchHelper

    private var tasks: List<TaskItem> = emptyList()
    private var events: List<DeviceEvent> = emptyList()
    private var eventsDay: LocalDate? = null
    private var eventsJob: Job? = null
    private var observing = false

    /** 오늘 날짜. 자정이 지나면 바뀌고, 그날의 저장된 순서를 다시 읽는다 */
    private val today = MutableStateFlow(LocalDate.now())
    private var order: List<String> = emptyList()
    private var checked: Set<String> = emptySet()
    private var orderDay: LocalDate? = null

    /** 끄는 중에는 목록을 새로 그리지 않는다 (손가락 아래 카드가 바뀌지 않게) */
    private var dragging = false
    private var renderPending = false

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

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentTodayBinding.bind(view)
        _binding = b
        repo = Repository.get(requireContext())

        b.todayRecycler.layoutManager = LinearLayoutManager(requireContext()) // 머리 화면 inflate 전에 필요
        val header = ViewTodayHeaderBinding.inflate(layoutInflater, b.todayRecycler, false)
        _header = header
        adapter = PlanAdapter(
            onClick = ::open,
            onToggleDone = ::toggleDone,
            onStartDrag = { touchHelper.startDrag(it) },
            onMoveBy = ::moveBy
        )
        b.todayRecycler.adapter = ConcatAdapter(SingleViewAdapter(header.root), adapter)
        touchHelper = ItemTouchHelper(DragCallback()).also { it.attachToRecyclerView(b.todayRecycler) }

        header.briefingButton.setOnClickListener { showBriefingOptions() }
        header.sendNowButton.setOnClickListener { sendBriefingNow() }
        header.resetOrderButton.setOnClickListener { resetOrder() }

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
        // 오늘 날짜의 저장된 순서(plan_order)와 일정 완료 체크(plan_check)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                today.flatMapLatest { day ->
                    combine(
                        repo.planOrder.observe(day.toString()),
                        repo.planCheck.observe(day.toString())
                    ) { orderRows, checkRows ->
                        Triple(day, orderRows.map { it.itemKey }, checkRows.map { it.itemKey }.toSet())
                    }
                }.collect { (day, keys, checks) ->
                    orderDay = day
                    order = keys
                    checked = checks
                    render()
                }
            }
        }
        // 날짜가 바뀌었는지, 요약의 '다음 약속'이 바뀌었는지 1분마다 확인 (카드 모양은 시간에 따라 바뀌지 않는다)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(60_000L)
                    today.value = LocalDate.now()
                    if (eventsDay != LocalDate.now()) loadEvents() else render()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        today.value = LocalDate.now()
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
        if (dragging) {
            renderPending = true
            return
        }
        renderPending = false
        val now = LocalDateTime.now()
        // 어제 저장한 순서·체크가 오늘 항목에 잘못 얹히지 않도록, 날짜가 맞을 때만 쓴다
        val sameDay = orderDay == now.toLocalDate()
        val plan = DailyPlanner.plan(
            tasks, events, now,
            order = if (sameDay) order else emptyList(),
            checked = if (sameDay) checked else emptySet()
        )
        val remaining = plan.remaining

        header.dateTitle.text = now.format(DATE_TITLE)
        header.summaryText.text = when {
            plan.items.isEmpty() -> "오늘은 꼭 해야 할 일이 없어요"
            remaining.isEmpty() -> "오늘 할 일을 모두 끝냈어요 (${plan.doneCount}개 완료)"
            else -> buildString {
                append("남은 일 ${remaining.size}개")
                if (plan.doneCount > 0) append(" · 완료 ${plan.doneCount}개")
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
        header.ruleText.text = if (plan.customOrder) {
            "내가 정한 순서 · 길게 누르거나 ≡ 를 끌어서 바꿔요"
        } else {
            "${DailyPlanner.RULE} · 길게 누르거나 ≡ 를 끌어서 순서를 바꿔요"
        }
        header.orderRow.visibility = if (plan.items.size > 1) View.VISIBLE else View.GONE
        header.resetOrderButton.visibility = if (plan.customOrder) View.VISIBLE else View.GONE

        val connected = DeviceCalendar.hasPermission(requireContext())
        header.calendarStatus.text = "구글 캘린더 일정도 오늘 계획에 넣기 · 눌러서 연결"
        header.calendarStatus.visibility = if (connected) View.GONE else View.VISIBLE

        adapter.submit(plan.items)
    }

    /** 지금 화면의 순서를 오늘 날짜로 저장 */
    private fun saveOrder() {
        val keys = adapter.keys()
        val day = LocalDate.now()
        order = keys
        orderDay = day
        viewLifecycleOwner.lifecycleScope.launch { repo.planOrder.replace(day.toString(), keys) }
    }

    /** 접근성(화면 읽기) 동작: 한 칸 위/아래로 */
    private fun moveBy(position: Int, delta: Int) {
        val target = position + delta
        if (position !in 0 until adapter.itemCount || target !in 0 until adapter.itemCount) return
        adapter.move(position, target)
        adapter.renumber()
        saveOrder()
    }

    /** 내가 정한 순서를 지우고 처음(자동) 순서로. 되돌리기 가능 */
    private fun resetOrder() {
        val day = LocalDate.now().toString()
        val previous = adapter.keys()
        viewLifecycleOwner.lifecycleScope.launch {
            repo.planOrder.clear(day)
            (activity as? MainActivity)?.showMessage("처음 순서로 돌렸어요", "되돌리기") {
                lifecycleScope.launch { repo.planOrder.replace(day, previous) }
            }
        }
    }

    private inner class DragCallback : ItemTouchHelper.Callback() {
        private var moved = false

        override fun getMovementFlags(rv: RecyclerView, vh: RecyclerView.ViewHolder): Int =
            if (vh is PlanAdapter.VH) makeMovementFlags(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) else 0

        override fun canDropOver(rv: RecyclerView, current: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder) =
            target is PlanAdapter.VH

        override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
            val from = vh.bindingAdapterPosition
            val to = target.bindingAdapterPosition
            if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION) return false
            adapter.move(from, to)
            moved = true
            return true
        }

        override fun onSwiped(vh: RecyclerView.ViewHolder, direction: Int) = Unit

        override fun isLongPressDragEnabled() = true

        override fun onSelectedChanged(vh: RecyclerView.ViewHolder?, actionState: Int) {
            super.onSelectedChanged(vh, actionState)
            if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && vh is PlanAdapter.VH) {
                dragging = true
                moved = false
                vh.setLifted(true)
            }
        }

        override fun clearView(rv: RecyclerView, vh: RecyclerView.ViewHolder) {
            super.clearView(rv, vh)
            (vh as? PlanAdapter.VH)?.setLifted(false)
            dragging = false
            if (moved) {
                moved = false
                adapter.renumber()
                saveOrder()
            }
            if (renderPending) render()
        }
    }

    /** 아침 브리핑 시간 바꾸기 / 켜고 끄기 */
    private fun showBriefingOptions() {
        val context = requireContext()
        val enabled = Prefs.briefingEnabled(context)
        val time = Prefs.briefingTime(context)
        MaterialAlertDialogBuilder(context)
            .setTitle("아침 브리핑")
            .setMessage("매일 정한 시각에 오늘 할 일을 내가 정한 순서대로 알림으로 보내요.")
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

    /** 맨 오른쪽 체크: 완료 ↔ 미완료 */
    private fun toggleDone(item: PlanItem) {
        val day = LocalDate.now().toString()
        viewLifecycleOwner.lifecycleScope.launch {
            when (item.kind) {
                // 내 할 일은 할 일 탭과 같은 상태(완료)를 쓴다
                Kind.TASK -> repo.tasks.updateStatus(
                    item.refId,
                    if (item.done) TaskStatus.TODO else TaskStatus.DONE,
                    System.currentTimeMillis()
                )
                // 캘린더 일정은 읽기 전용이라 앱 DB 에 체크만 기록한다
                Kind.EVENT -> if (item.done) {
                    repo.planCheck.delete(day, item.key)
                } else {
                    repo.planCheck.deleteBefore(day)
                    repo.planCheck.insert(PlanCheck(day, item.key))
                }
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

/** 오늘 계획 목록: 순번 카드. 끌어서 순서를 바꾸므로 목록을 직접 들고 있다 */
class PlanAdapter(
    private val onClick: (PlanItem) -> Unit,
    private val onToggleDone: (PlanItem) -> Unit,
    private val onStartDrag: (RecyclerView.ViewHolder) -> Unit,
    private val onMoveBy: (position: Int, delta: Int) -> Unit
) : RecyclerView.Adapter<PlanAdapter.VH>() {

    private var items: List<PlanItem> = emptyList()

    override fun getItemCount() = items.size

    fun keys(): List<String> = items.map { it.key }

    fun submit(newItems: List<PlanItem>) {
        val old = items
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = old.size
            override fun getNewListSize() = newItems.size
            override fun areItemsTheSame(o: Int, n: Int) = old[o].key == newItems[n].key
            override fun areContentsTheSame(o: Int, n: Int) = old[o] == newItems[n]
        })
        items = newItems
        diff.dispatchUpdatesTo(this)
    }

    /** 끄는 동안 한 칸씩 옮긴다 */
    fun move(from: Int, to: Int) {
        val list = items.toMutableList()
        list.add(to, list.removeAt(from))
        items = list
        notifyItemMoved(from, to)
    }

    /** 놓은 뒤 1, 2, 3 … 번호를 다시 매긴다 */
    fun renumber() {
        items = items.mapIndexed { i, item -> item.copy(rank = i + 1) }
        notifyItemRangeChanged(0, items.size, PAYLOAD_RANK)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(ItemPlanBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(items[position])

    override fun onBindViewHolder(holder: VH, position: Int, payloads: MutableList<Any>) {
        if (payloads.isNotEmpty() && payloads.all { it == PAYLOAD_RANK }) {
            holder.bindRank(items[position])
        } else {
            holder.bind(items[position])
        }
    }

    inner class VH(private val b: ItemPlanBinding) : RecyclerView.ViewHolder(b.root) {

        private val restingElevation = b.planCard.cardElevation

        /** 끄는 동안 카드를 살짝 들어 올린다 */
        fun setLifted(lifted: Boolean) {
            val density = b.root.resources.displayMetrics.density
            b.planCard.cardElevation = if (lifted) restingElevation + 8 * density else restingElevation
        }

        fun bindRank(item: PlanItem) {
            val ctx = b.root.context
            b.rankText.text = item.rank.toString()
            val (fg, bg) = when (item.group) {
                Group.OVERDUE -> R.color.md_on_primary to R.color.danger
                Group.TIMED -> R.color.md_on_primary to R.color.md_primary
                else -> R.color.md_on_primary_container to R.color.md_primary_container
            }
            b.rankText.setTextColor(ContextCompat.getColor(ctx, fg))
            ViewCompat.setBackgroundTintList(b.rankText, ColorStateList.valueOf(ContextCompat.getColor(ctx, bg)))
            b.planCard.contentDescription = listOfNotNull(
                "${item.rank}번", item.title, item.timeLabel, item.location.ifBlank { null }
            ).joinToString(", ")
        }

        @SuppressLint("ClickableViewAccessibility")
        fun bind(item: PlanItem) {
            val ctx = b.root.context
            bindRank(item)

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
                UiColors.applyPill(b.sourceTag, UiColors.category(ctx, Category.GENERAL))
                val dot = ContextCompat.getDrawable(ctx, R.drawable.ic_status_dot)?.mutate()?.apply {
                    setTint(item.color ?: ContextCompat.getColor(ctx, R.color.md_primary))
                    setBounds(0, 0, dp(ctx, 8), dp(ctx, 8))
                }
                b.sourceTag.setCompoundDrawablesRelative(dot, null, null, null)
            }

            // 완료 여부는 맨 오른쪽 체크로만 보여 준다 (시간이 지나도 카드 모양은 그대로)
            b.doneCheck.isChecked = item.done
            b.doneCheck.contentDescription = "${item.title} 완료"
            b.doneCheck.setOnClickListener { onToggleDone(item) }
            b.planCard.setOnClickListener { onClick(item) }

            // 손잡이를 누르는 즉시 끌기 시작
            b.dragHandle.setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) onStartDrag(this)
                false
            }

            // 화면 읽기 사용자용: 위/아래로 옮기기
            actionIds.forEach { ViewCompat.removeAccessibilityAction(b.planCard, it) }
            actionIds = listOf(
                ViewCompat.addAccessibilityAction(b.planCard, "위로 옮기기") { _, _ ->
                    onMoveBy(bindingAdapterPosition, -1); true
                },
                ViewCompat.addAccessibilityAction(b.planCard, "아래로 옮기기") { _, _ ->
                    onMoveBy(bindingAdapterPosition, 1); true
                }
            )
        }

        private var actionIds: List<Int> = emptyList()
    }

    private fun dp(ctx: android.content.Context, v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    private companion object {
        const val PAYLOAD_RANK = "rank"
    }
}
