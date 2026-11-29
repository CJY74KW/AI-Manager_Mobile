package com.smartnoti.assistant.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.smartnoti.assistant.R
import com.smartnoti.assistant.data.Category
import com.smartnoti.assistant.data.Repository
import com.smartnoti.assistant.data.TaskItem
import com.smartnoti.assistant.data.TaskStatus
import com.smartnoti.assistant.databinding.ActivityReviewBinding
import com.smartnoti.assistant.util.CalendarHelper
import com.smartnoti.assistant.util.DateText
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/**
 * 할 일 추가 / 편집 화면.
 *  - 할 일 ID 를 받으면: 저장된 할 일 편집
 *  - 없으면: 새 할 일 추가 (달력·오늘 탭에서 열면 그 날짜를 기한으로 미리 채움)
 */
class ReviewActivity : AppCompatActivity() {

    private lateinit var binding: ActivityReviewBinding
    private lateinit var repo: Repository

    private var task: TaskItem? = null
    private var dueDate: LocalDate? = null
    private var dueTime: LocalTime? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityReviewBinding.inflate(layoutInflater)
        setContentView(binding.root)
        repo = Repository.get(this)

        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == R.id.action_delete) {
                confirmDelete()
                true
            } else false
        }
        binding.dateButton.setOnClickListener { pickDate() }
        binding.timeButton.setOnClickListener { pickTime() }
        binding.clearDueButton.setOnClickListener {
            dueDate = null
            dueTime = null
            updateDueViews()
        }
        binding.saveButton.setOnClickListener { save(openCalendar = false) }
        binding.calendarButton.setOnClickListener { save(openCalendar = true) }
        binding.titleInput.doAfterTextChanged { binding.titleLayout.error = null }
        binding.quickToday.setOnClickListener { pickQuick(LocalDate.now()) }
        binding.quickTomorrow.setOnClickListener { pickQuick(LocalDate.now().plusDays(1)) }
        binding.quickFriday.setOnClickListener {
            pickQuick(LocalDate.now().with(TemporalAdjusters.nextOrSame(DayOfWeek.FRIDAY)))
        }
        binding.addMemoButton.setOnClickListener {
            showMemo()
            binding.memoInput.requestFocus()
        }
        savedInstanceState?.let {
            if (it.getBoolean(KEY_MEMO)) showMemo()
        }

        savedInstanceState?.let { state ->
            dueDate = state.getString(KEY_DATE)?.let { LocalDate.parse(it) }
            dueTime = state.getString(KEY_TIME)?.let { LocalTime.parse(it) }
        }

        val taskId = intent.getLongExtra(EXTRA_TASK_ID, -1L)

        lifecycleScope.launch {
            if (taskId > 0) {
                task = repo.tasks.getById(taskId)
                if (task == null) {
                    Toast.makeText(this@ReviewActivity, "할 일을 찾을 수 없어요", Toast.LENGTH_SHORT).show()
                    finish()
                    return@launch
                }
            }
            bindHeader()
            if (savedInstanceState == null) populateForm()
            if (!binding.memoInput.text.isNullOrBlank()) showMemo()
            updateDueViews()
        }
    }

    // ------------------------------------------------------------------ 화면 구성

    private fun bindHeader() {
        val t = task
        // 진행 상태는 이미 저장한 할 일을 편집할 때만 묻는다 (새 할 일은 항상 '시작 전')
        val statusVisibility = if (t != null) View.VISIBLE else View.GONE
        binding.statusLabel.visibility = statusVisibility
        binding.statusGroup.visibility = statusVisibility
        binding.toolbar.title = "할 일"
        binding.saveButton.text = if (t != null) "변경 저장" else "할 일로 저장"
        if (t != null) binding.toolbar.inflateMenu(R.menu.menu_review)
    }

    private fun showMemo() {
        binding.memoLayout.visibility = View.VISIBLE
        binding.addMemoButton.visibility = View.GONE
    }

    private fun pickQuick(date: LocalDate) {
        dueDate = date
        updateDueViews()
    }

    private fun populateForm() {
        val t = task
        if (t != null) {
            binding.titleInput.setText(t.title)
            setCategory(t.category)
            setDue(t.dueAt, t.hasTime)
            setStatus(t.status)
            binding.memoInput.setText(t.memo)
            binding.locationInput.setText(t.location)
        } else {
            setCategory(Category.GENERAL)
            setStatus(TaskStatus.TODO)
            dueDate = intent.getStringExtra(EXTRA_NEW_DATE)?.let { LocalDate.parse(it) }
            binding.titleInput.requestFocus()
        }
    }

    private fun setDue(dueAt: Long?, hasTime: Boolean) {
        if (dueAt == null) {
            dueDate = null
            dueTime = null
        } else {
            val dt = DateText.toDateTime(dueAt)
            dueDate = dt.toLocalDate()
            dueTime = if (hasTime) dt.toLocalTime().withSecond(0).withNano(0) else null
        }
    }

    private fun updateDueViews() {
        val date = dueDate
        binding.dateButton.text = date?.let { DateText.formatDate(it) } ?: "날짜 선택"
        binding.timeButton.text = dueTime?.let { DateText.formatTime(it) } ?: "시간 (선택)"
        binding.clearDueButton.visibility = if (date != null) View.VISIBLE else View.INVISIBLE
    }

    private fun pickDate() {
        val init = dueDate ?: LocalDate.now()
        DatePickerDialog(this, { _, y, m, d ->
            dueDate = LocalDate.of(y, m + 1, d)
            updateDueViews()
        }, init.year, init.monthValue - 1, init.dayOfMonth).show()
    }

    private fun pickTime() {
        val init = dueTime ?: LocalTime.of(18, 0)
        TimePickerDialog(this, { _, h, min ->
            dueTime = LocalTime.of(h, min)
            if (dueDate == null) {
                dueDate = LocalDate.now()
                Toast.makeText(this, "날짜는 오늘로 정했어요", Toast.LENGTH_SHORT).show()
            }
            updateDueViews()
        }, init.hour, init.minute, true).show()
    }

    private fun setCategory(category: Category) {
        val id = when (category) {
            Category.SUBMIT -> R.id.chipSubmit
            Category.SCHEDULE -> R.id.chipSchedule
            Category.REQUEST -> R.id.chipRequest
            Category.GENERAL -> R.id.chipGeneral
        }
        binding.categoryGroup.check(id)
    }

    private fun selectedCategory(): Category = when (binding.categoryGroup.checkedChipId) {
        R.id.chipSubmit -> Category.SUBMIT
        R.id.chipSchedule -> Category.SCHEDULE
        R.id.chipRequest -> Category.REQUEST
        else -> Category.GENERAL
    }

    private fun setStatus(status: TaskStatus) {
        val id = when (status) {
            TaskStatus.TODO -> R.id.btnTodo
            TaskStatus.IN_PROGRESS -> R.id.btnProgress
            TaskStatus.DONE -> R.id.btnDone
        }
        binding.statusGroup.check(id)
    }

    private fun selectedStatus(): TaskStatus = when (binding.statusGroup.checkedButtonId) {
        R.id.btnProgress -> TaskStatus.IN_PROGRESS
        R.id.btnDone -> TaskStatus.DONE
        else -> TaskStatus.TODO
    }

    // ------------------------------------------------------------------ 저장 / 삭제

    private fun save(openCalendar: Boolean) {
        val title = binding.titleInput.text?.toString()?.trim().orEmpty()
        if (title.isEmpty()) {
            binding.titleLayout.error = "제목을 입력해 주세요"
            binding.titleInput.requestFocus()
            return
        }
        val date = dueDate
        val dueAt = date?.let { DateText.toEpoch(it, dueTime) }
        val hasTime = date != null && dueTime != null
        val memo = binding.memoInput.text?.toString()?.trim().orEmpty()
        val location = binding.locationInput.text?.toString()?.trim().orEmpty()
        val now = System.currentTimeMillis()
        val existing = task

        binding.saveButton.isEnabled = false
        binding.calendarButton.isEnabled = false

        lifecycleScope.launch {
            val saved: TaskItem
            if (existing != null) {
                saved = existing.copy(
                    title = title,
                    category = selectedCategory(),
                    dueAt = dueAt,
                    hasTime = hasTime,
                    memo = memo,
                    location = location,
                    status = selectedStatus(),
                    updatedAt = now
                )
                repo.tasks.update(saved)
            } else {
                val newTask = TaskItem(
                    title = title,
                    category = selectedCategory(),
                    dueAt = dueAt,
                    hasTime = hasTime,
                    memo = memo,
                    status = selectedStatus(),
                    createdAt = now,
                    updatedAt = now,
                    location = location
                )
                val id = repo.tasks.insert(newTask)
                saved = newTask.copy(id = id)
            }

            val message = if (existing != null) "변경 내용을 저장했어요" else "할 일로 저장했어요"
            startActivity(MainActivity.openTasks(this@ReviewActivity, message))
            if (openCalendar) CalendarHelper.addToCalendar(this@ReviewActivity, saved)
            finish()
        }
    }

    private fun confirmDelete() {
        val t = task ?: return
        MaterialAlertDialogBuilder(this)
            .setTitle("할 일을 삭제할까요?")
            .setMessage("‘${t.title}’ 항목이 목록에서 사라져요.")
            .setNegativeButton("취소", null)
            .setPositiveButton("삭제") { _, _ ->
                lifecycleScope.launch {
                    repo.deleteTask(t)
                    startActivity(MainActivity.openTasks(this@ReviewActivity, "할 일을 삭제했어요"))
                    finish()
                }
            }
            .show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        dueDate?.let { outState.putString(KEY_DATE, it.toString()) }
        dueTime?.let { outState.putString(KEY_TIME, it.toString()) }
        outState.putBoolean(KEY_MEMO, binding.memoLayout.visibility == View.VISIBLE)
    }

    companion object {
        const val EXTRA_TASK_ID = "task_id"
        private const val KEY_DATE = "due_date"
        private const val KEY_TIME = "due_time"
        private const val KEY_MEMO = "memo_open"

        fun forTask(context: Context, taskId: Long): Intent =
            Intent(context, ReviewActivity::class.java).putExtra(EXTRA_TASK_ID, taskId)

        private const val EXTRA_NEW_DATE = "new_date"

        /** @param date 달력에서 선택한 날짜를 새 할 일의 기한으로 미리 채운다 */
        fun newTask(context: Context, date: LocalDate? = null): Intent =
            Intent(context, ReviewActivity::class.java).putExtra(EXTRA_NEW_DATE, date?.toString())
    }
}
