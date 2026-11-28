package com.smartnoti.assistant.util

import android.content.Context
import android.content.res.ColorStateList
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import com.smartnoti.assistant.R
import com.smartnoti.assistant.data.Category
import com.smartnoti.assistant.data.TaskStatus

/** 분류/상태별 색상 */
object UiColors {
    data class Pair2(val fg: Int, val bg: Int)

    fun category(context: Context, category: Category): Pair2 {
        val (fg, bg) = when (category) {
            Category.SUBMIT -> R.color.cat_submit to R.color.cat_submit_bg
            Category.SCHEDULE -> R.color.cat_schedule to R.color.cat_schedule_bg
            Category.REQUEST -> R.color.cat_request to R.color.cat_request_bg
            Category.GENERAL -> R.color.cat_general to R.color.cat_general_bg
        }
        return Pair2(ContextCompat.getColor(context, fg), ContextCompat.getColor(context, bg))
    }

    fun status(context: Context, status: TaskStatus): Pair2 {
        val (fg, bg) = when (status) {
            TaskStatus.TODO -> R.color.status_todo to R.color.status_todo_bg
            TaskStatus.IN_PROGRESS -> R.color.status_progress to R.color.status_progress_bg
            TaskStatus.DONE -> R.color.status_done to R.color.status_done_bg
        }
        return Pair2(ContextCompat.getColor(context, fg), ContextCompat.getColor(context, bg))
    }

    fun color(context: Context, res: Int): Int = ContextCompat.getColor(context, res)

    /** 둥근 배지(TextView + bg_pill) 색상 적용 */
    fun applyPill(view: TextView, colors: Pair2) {
        view.setTextColor(colors.fg)
        ViewCompat.setBackgroundTintList(view, ColorStateList.valueOf(colors.bg))
    }
}
