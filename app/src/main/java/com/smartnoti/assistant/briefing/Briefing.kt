package com.smartnoti.assistant.briefing

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.smartnoti.assistant.R
import com.smartnoti.assistant.data.Repository
import com.smartnoti.assistant.ui.MainActivity
import com.smartnoti.assistant.util.DeviceCalendar
import com.smartnoti.assistant.util.NotificationAccess
import com.smartnoti.assistant.util.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * 아침 브리핑: 하루에 한 번, 오늘 꼭 해야 할 일을 1, 2, 3 … 순서로 요약한 알림을 보낸다.
 * 예약은 AlarmManager(정확한 시각 권한이 필요 없는 방식), 수신은 [BriefingReceiver].
 */
object Briefing {
    const val CHANNEL_ID = "morning_briefing"
    const val ACTION_BRIEFING = "com.smartnoti.assistant.action.MORNING_BRIEFING"
    private const val NOTIFICATION_ID = 2001
    private const val MAX_LINES = 5

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "아침 브리핑", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "매일 아침 오늘 꼭 할 일을 순서대로 알려 줘요"
                }
            )
        }
    }

    /** 다음 브리핑 시각에 알람 예약 (꺼져 있으면 취소) */
    fun schedule(context: Context) {
        val alarm = context.getSystemService(AlarmManager::class.java)
        val pending = alarmIntent(context)
        alarm.cancel(pending)
        if (!Prefs.briefingEnabled(context)) return
        val trigger = nextTrigger(LocalDateTime.now(), Prefs.briefingTime(context))
        alarm.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            trigger.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
            pending
        )
    }

    /** 오늘 그 시각이 아직 안 지났으면 오늘, 지났으면 내일 */
    fun nextTrigger(now: LocalDateTime, time: LocalTime): LocalDateTime {
        val today = now.toLocalDate().atTime(time)
        return if (today.isAfter(now)) today else today.plusDays(1)
    }

    private fun alarmIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context, 0,
            Intent(context, BriefingReceiver::class.java).setAction(ACTION_BRIEFING),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    /** 오늘 계획을 만들어 알림으로 보낸다. 알림 권한이 없으면 false */
    @SuppressLint("MissingPermission")
    suspend fun post(context: Context): Boolean {
        if (!NotificationAccess.canPostNotifications(context)) return false
        ensureChannel(context)
        val repo = Repository.get(context)
        val today = LocalDate.now()
        val tasks = repo.tasks.getAll()
        val events = DeviceCalendar.eventsOn(context, today)
        // '오늘' 탭에서 끌어서 정한 순서가 있으면 그 순서대로 알린다
        val order = repo.planOrder.get(today.toString()).map { it.itemKey }
        val checked = repo.planCheck.get(today.toString()).map { it.itemKey }.toSet()
        // 완료 체크한 것은 빼고, 남은 일만 알린다
        val plan = DailyPlanner.plan(tasks, events, LocalDateTime.now(), order = order, checked = checked)
        val ranked = plan.remaining

        val title = if (ranked.isEmpty()) "오늘은 꼭 해야 할 일이 없어요" else "오늘 꼭 할 일 ${ranked.size}개"
        val first = ranked.firstOrNull()?.let { DailyPlanner.line(it) }
            ?: "‘오늘’ 탭에서 계획을 확인해 보세요"
        val style = NotificationCompat.InboxStyle().setBigContentTitle(title)
        ranked.take(MAX_LINES).forEach { style.addLine(DailyPlanner.line(it)) }
        if (ranked.size > MAX_LINES) style.setSummaryText("외 ${ranked.size - MAX_LINES}개")

        val open = PendingIntent.getActivity(
            context, 1, MainActivity.openToday(context),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setColor(ContextCompat.getColor(context, R.color.md_primary))
            .setContentTitle(title)
            .setContentText(first)
            .setStyle(style)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        return true
    }
}

/** 브리핑 알람 수신 + 재부팅·앱 업데이트·시간 변경 후 다시 예약 */
class BriefingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        if (intent.action != Briefing.ACTION_BRIEFING) {
            Briefing.schedule(app)
            return
        }
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                Briefing.post(app)
            } finally {
                Briefing.schedule(app) // 다음 날 예약
                pending.finish()
            }
        }
    }
}
