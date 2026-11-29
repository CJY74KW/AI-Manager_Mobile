package com.smartnoti.assistant.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.smartnoti.assistant.data.TaskItem
import java.time.ZoneId

/**
 * Android 캘린더 Intent(ACTION_INSERT + CalendarContract) 로 일정 등록 화면을 연다.
 * 최종 저장은 사용자가 캘린더 앱에서 직접 한다. (Google Calendar API / OAuth 불필요)
 */
object CalendarHelper {

    fun buildIntent(task: TaskItem): Intent {
        val intent = Intent(Intent.ACTION_INSERT)
            .setData(CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, task.title)
            .putExtra(CalendarContract.Events.EVENT_LOCATION, task.location)
            .putExtra(
                CalendarContract.Events.DESCRIPTION,
                buildString {
                    append("[${task.category.label}] 알림 비서에서 추가한 할 일")
                    if (task.memo.isNotBlank()) append("\n\n").append(task.memo)
                }
            )
        val dueAt = task.dueAt
        if (dueAt != null) {
            if (task.hasTime) {
                intent.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, dueAt)
                intent.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, dueAt + 60 * 60 * 1000L)
            } else {
                val date = DateText.toDateTime(dueAt).toLocalDate()
                val zone = ZoneId.systemDefault()
                val begin = date.atStartOfDay(zone).toInstant().toEpochMilli()
                val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                intent.putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
                intent.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
                intent.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
            }
        }
        return intent
    }

    fun addToCalendar(context: Context, task: TaskItem) {
        try {
            context.startActivity(buildIntent(task))
            if (task.dueAt == null) {
                Toast.makeText(context, "기한이 없어 날짜를 캘린더에서 직접 정해 주세요", Toast.LENGTH_SHORT).show()
            }
        } catch (e: ActivityNotFoundException) {
            MaterialAlertDialogBuilder(context)
                .setTitle("캘린더 앱이 없어요")
                .setMessage("일정 등록을 처리할 수 있는 캘린더 앱을 설치한 뒤 다시 시도해 주세요.")
                .setPositiveButton("확인", null)
                .show()
        }
    }
}
