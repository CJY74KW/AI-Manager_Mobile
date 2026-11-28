package com.smartnoti.assistant.util

import android.content.Context

/** 수집 대상 앱 선택, 테스트 알림 ID 등 간단한 설정값 */
object Prefs {
    private const val NAME = "smart_noti_prefs"
    private const val KEY_PACKAGES = "selected_packages"
    private const val KEY_LAST_TEST_ID = "last_test_notification_id"

    private fun sp(context: Context) = context.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    /** 기본값: 이 앱(테스트 알림 발송 앱)만 수집 대상 */
    fun selectedPackages(context: Context): Set<String> =
        sp(context).getStringSet(KEY_PACKAGES, null)?.toSet() ?: setOf(context.packageName)

    fun isAppSelected(context: Context, pkg: String): Boolean = pkg in selectedPackages(context)

    fun setAppSelected(context: Context, pkg: String, selected: Boolean) {
        val current = selectedPackages(context).toMutableSet()
        if (selected) current.add(pkg) else current.remove(pkg)
        sp(context).edit().putStringSet(KEY_PACKAGES, current).apply()
    }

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

    fun nextTestId(context: Context): Int {
        val id = sp(context).getInt(KEY_LAST_TEST_ID, 1000) + 1
        sp(context).edit().putInt(KEY_LAST_TEST_ID, id).apply()
        return id
    }

    /** 같은 제목으로 마지막에 보낸 테스트 알림 ID (갱신용). 없으면 null */
    fun testIdForTitle(context: Context, title: String): Int? {
        val id = sp(context).getInt(KEY_TITLE_PREFIX + title, -1)
        return if (id > 0) id else null
    }

    fun rememberTestId(context: Context, title: String, id: Int) {
        sp(context).edit().putInt(KEY_TITLE_PREFIX + title, id).apply()
    }

    private const val KEY_TITLE_PREFIX = "test_id_for_title:"
}
