package com.smartnoti.assistant.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import com.smartnoti.assistant.R
import com.smartnoti.assistant.data.TaskItem
import com.smartnoti.assistant.data.TaskStatus
import com.smartnoti.assistant.util.DeviceEvent
import com.smartnoti.assistant.util.UiColors
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

/**
 * 월간 달력. 일요일 시작이며, 각 날짜 칸에 기한이 그날인 할 일을 분류 색 막대로 보여 준다.
 * 칸을 누르면 날짜 선택, 좌우로 밀면 이전/다음 달.
 */
class MonthCalendarView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {

    var onDayClick: (LocalDate) -> Unit = {}
    var onMonthSwipe: (Long) -> Unit = {}

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f

    init {
        orientation = VERTICAL
    }

    fun show(
        month: YearMonth,
        selected: LocalDate,
        tasks: Map<LocalDate, List<TaskItem>>,
        events: Map<LocalDate, List<DeviceEvent>> = emptyMap()
    ) {
        removeAllViews()
        addView(weekdayRow())
        val first = month.atDay(1)
        var day = first.minusDays((first.dayOfWeek.value % 7).toLong()) // 그 주의 일요일
        do {
            val row = LinearLayout(context)
            repeat(7) {
                row.addView(
                    cell(day, month, selected, tasks[day].orEmpty(), events[day].orEmpty()),
                    LayoutParams(0, dp(CELL_DP), 1f)
                )
                day = day.plusDays(1)
            }
            addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        } while (YearMonth.from(day) <= month)
    }

    private fun weekdayRow() = LinearLayout(context).apply {
        listOf("일", "월", "화", "수", "목", "금", "토").forEachIndexed { i, label ->
            addView(TextView(context).apply {
                text = label
                gravity = Gravity.CENTER
                textSize = 12f
                setTextColor(color(if (i == 0) R.color.danger else R.color.text_muted))
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LayoutParams(0, dp(24), 1f))
        }
    }

    private fun cell(
        day: LocalDate,
        month: YearMonth,
        selected: LocalDate,
        items: List<TaskItem>,
        events: List<DeviceEvent>
    ): LinearLayout {
        val inMonth = YearMonth.from(day) == month
        val isToday = day == LocalDate.now()
        return LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(1), dp(2), dp(1), 0)
            if (day == selected) {
                setBackgroundResource(R.drawable.bg_extract)
            }
            addView(TextView(context).apply {
                text = day.dayOfMonth.toString()
                gravity = Gravity.CENTER
                textSize = 12f
                fontFeatureSettings = "tnum"
                setTextColor(
                    color(
                        when {
                            isToday -> R.color.md_on_primary
                            day.dayOfWeek.value == 7 -> R.color.danger
                            else -> R.color.md_on_secondary_container
                        }
                    )
                )
                if (isToday) {
                    setBackgroundResource(R.drawable.bg_pill)
                    ViewCompat.setBackgroundTintList(this, ColorStateList.valueOf(color(R.color.md_primary)))
                }
            }, LayoutParams(dp(22), dp(22)).apply { gravity = Gravity.CENTER_HORIZONTAL })

            // 내 할 일을 먼저, 남는 자리에 캘린더 일정
            val bars = items.map { bar(it) } + events.map { eventBar(it) }
            bars.take(MAX_BARS).forEach { addView(it, barParams()) }
            if (bars.size > MAX_BARS) {
                addView(TextView(context).apply {
                    text = "+${bars.size - MAX_BARS}"
                    textSize = 9f
                    gravity = Gravity.CENTER
                    includeFontPadding = false
                    setTextColor(color(R.color.text_muted))
                }, barParams())
            }
            alpha = if (inMonth) 1f else 0.38f
            contentDescription = "${day.monthValue}월 ${day.dayOfMonth}일" +
                (if (isToday) ", 오늘" else "") +
                (if (items.isEmpty()) "" else ", 할 일 ${items.size}개") +
                (if (events.isEmpty()) "" else ", 일정 ${events.size}개")
            isSelected = day == selected
            isFocusable = true
            setOnClickListener { onDayClick(day) }
        }
    }

    private fun bar(item: TaskItem) = TextView(context).apply {
        val colors = UiColors.category(context, item.category)
        text = item.title
        textSize = 9f
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        includeFontPadding = false
        setPadding(dp(3), dp(1), dp(2), dp(1))
        setBackgroundResource(R.drawable.bg_category_bar)
        ViewCompat.setBackgroundTintList(this, ColorStateList.valueOf(colors.bg))
        setTextColor(colors.fg)
        if (item.status == TaskStatus.DONE) {
            paintFlags = paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
            alpha = 0.55f
        }
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** 캘린더 일정: 할 일 막대와 구분되게 테두리 + 캘린더 색 */
    private fun eventBar(event: DeviceEvent) = TextView(context).apply {
        text = event.title
        textSize = 9f
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        includeFontPadding = false
        setPadding(dp(3), dp(1), dp(2), dp(1))
        background = GradientDrawable().apply {
            cornerRadius = dp(3).toFloat()
            setStroke(dp(1), event.color)
        }
        setTextColor(color(R.color.md_on_secondary_container))
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun barParams() =
        LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(1) }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = abs(ev.x - downX)
                if (dx > touchSlop * 2 && dx > abs(ev.y - downY) * 1.5f) {
                    parent.requestDisallowInterceptTouchEvent(true)
                    return true
                }
            }
        }
        return false
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            val dx = event.x - downX
            if (abs(dx) > dp(48)) onMonthSwipe(if (dx < 0) 1L else -1L)
        }
        return true
    }

    private fun color(res: Int) = UiColors.color(context, res)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private companion object {
        const val CELL_DP = 64
        const val MAX_BARS = 2
    }
}
