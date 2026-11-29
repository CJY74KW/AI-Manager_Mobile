package com.smartnoti.assistant.util

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.provider.CalendarContract.Instances
import android.widget.Toast
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** 기기 캘린더(동기화된 구글 캘린더 포함)의 일정 1건. 읽기 전용 */
data class DeviceEvent(
    val eventId: Long,
    val title: String,
    val beginMs: Long,
    val endMs: Long,
    val allDay: Boolean,
    val calendarName: String,
    val color: Int,
    val location: String = ""
)

/**
 * Android 캘린더 Provider 에서 일정을 읽는다.
 * 구글 API/OAuth 없이, 기기에 로그인한 계정이 동기화해 둔 일정을 그대로 보여 준다.
 */
object DeviceCalendar {

    const val PERMISSION = Manifest.permission.READ_CALENDAR

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, PERMISSION) == PackageManager.PERMISSION_GRANTED

    /** 기기에 캘린더가 하나라도 있는지 (계정이 없으면 false) */
    fun hasCalendars(context: Context): Boolean =
        runCatching {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI, arrayOf(CalendarContract.Calendars._ID), null, null, null
            )?.use { it.count > 0 } ?: false
        }.getOrDefault(false)

    /** [from, to] 날짜 범위의 일정을 날짜별로 묶는다. 여러 날 일정은 해당하는 모든 날에 넣는다. */
    fun eventsByDay(context: Context, from: LocalDate, to: LocalDate): Map<LocalDate, List<DeviceEvent>> {
        if (!hasPermission(context)) return emptyMap()
        val zone = ZoneId.systemDefault()
        // 종일 일정은 UTC 기준으로 저장되므로 앞뒤 하루씩 넓게 조회한 뒤 날짜로 거른다
        val uri = Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, from.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
            ContentUris.appendId(it, to.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli())
        }.build()
        val projection = arrayOf(
            Instances.EVENT_ID, Instances.TITLE, Instances.BEGIN, Instances.END,
            Instances.ALL_DAY, Instances.CALENDAR_DISPLAY_NAME, Instances.DISPLAY_COLOR,
            Instances.EVENT_LOCATION
        )
        val result = sortedMapOf<LocalDate, MutableList<DeviceEvent>>()
        runCatching {
            context.contentResolver.query(
                uri, projection, "${Instances.VISIBLE} = 1", null,
                "${Instances.ALL_DAY} DESC, ${Instances.BEGIN} ASC"
            )?.use { c ->
                while (c.moveToNext()) {
                    val event = DeviceEvent(
                        eventId = c.getLong(0),
                        title = c.getString(1).orEmpty().ifBlank { "(제목 없음)" },
                        beginMs = c.getLong(2),
                        endMs = c.getLong(3),
                        allDay = c.getInt(4) == 1,
                        calendarName = c.getString(5).orEmpty(),
                        color = c.getInt(6) or 0xFF000000.toInt(),
                        location = c.getString(7).orEmpty().trim()
                    )
                    daysOf(event.beginMs, event.endMs, event.allDay, zone)
                        .filter { it >= from && it <= to }
                        .forEach { result.getOrPut(it) { mutableListOf() }.add(event) }
                }
            }
        }
        return result
    }

    /** 캘린더 앱에서 일정 열기 */
    fun open(context: Context, eventId: Long, beginMs: Long, endMs: Long) {
        val intent = Intent(Intent.ACTION_VIEW)
            .setData(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, beginMs)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMs)
        try {
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, "일정을 열 수 있는 캘린더 앱이 없어요", Toast.LENGTH_SHORT).show()
        }
    }

    /** [from] 부터 [days] 일 동안의 일정. 여러 날 일정·반복 일정은 회차마다 한 번만, 시작 순 */
    fun upcoming(context: Context, from: LocalDate, days: Long): List<DeviceEvent> =
        eventsByDay(context, from, from.plusDays(days - 1)).values.flatten()
            .distinctBy { it.eventId to it.beginMs }
            .sortedBy { it.beginMs }

    /** 오늘 하루의 일정 (아침 브리핑용) */
    fun eventsOn(context: Context, day: LocalDate): List<DeviceEvent> =
        eventsByDay(context, day, day)[day].orEmpty()

    /** 일정이 걸쳐 있는 날짜들. 종료 시각은 포함하지 않는다(자정에 끝나면 그날은 제외). */
    fun daysOf(beginMs: Long, endMs: Long, allDay: Boolean, zone: ZoneId): List<LocalDate> {
        val z = if (allDay) ZoneOffset.UTC else zone
        val first = LocalDateTime.ofInstant(Instant.ofEpochMilli(beginMs), z).toLocalDate()
        val lastMs = if (endMs > beginMs) endMs - 1 else beginMs
        val last = LocalDateTime.ofInstant(Instant.ofEpochMilli(lastMs), z).toLocalDate()
        return generateSequence(first) { it.plusDays(1) }.takeWhile { it <= last }.take(62).toList()
    }
}
