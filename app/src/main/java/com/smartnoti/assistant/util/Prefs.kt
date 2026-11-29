package com.smartnoti.assistant.util

import android.content.Context

/** 첫 실행 안내, 할 일 보기 방식, 아침 브리핑 등 간단한 설정값 */
object Prefs {
    private const val NAME = "smart_noti_prefs"

    private fun sp(context: Context) = context.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun introShown(context: Context): Boolean = sp(context).getBoolean("intro_shown", false)

    fun setIntroShown(context: Context) = sp(context).edit().putBoolean("intro_shown", true).apply()

    /** 할 일 탭 보기 방식: false = 달력(기본), true = 목록 */
    fun tasksAsList(context: Context): Boolean = sp(context).getBoolean("tasks_as_list", false)

    fun setTasksAsList(context: Context, list: Boolean) =
        sp(context).edit().putBoolean("tasks_as_list", list).apply()

    /** 아침 브리핑 (기본: 켜짐, 08:00) */
    fun briefingEnabled(context: Context): Boolean = sp(context).getBoolean("briefing_enabled", true)

    fun setBriefingEnabled(context: Context, enabled: Boolean) =
        sp(context).edit().putBoolean("briefing_enabled", enabled).apply()

    fun briefingTime(context: Context): java.time.LocalTime =
        java.time.LocalTime.ofSecondOfDay(sp(context).getInt("briefing_minutes", 8 * 60) * 60L)

    fun setBriefingTime(context: Context, time: java.time.LocalTime) =
        sp(context).edit().putInt("briefing_minutes", time.hour * 60 + time.minute).apply()
}
