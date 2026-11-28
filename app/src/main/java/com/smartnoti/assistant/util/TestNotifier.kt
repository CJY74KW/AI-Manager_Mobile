package com.smartnoti.assistant.util

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.smartnoti.assistant.R
import com.smartnoti.assistant.ui.MainActivity

/**
 * 시연용 '테스트 알림 보내기'.
 * 사용자가 작성한 문장을 실제 Android 알림으로 띄우고, NotificationListenerService 가 이를 수신·분석한다.
 * '갱신'을 선택하면 같은 제목으로 보냈던 알림과 같은 ID 로 보내 같은 알림의 갱신 상황을 재현한다.
 */
object TestNotifier {
    const val CHANNEL_ID = "test_notifications"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(CHANNEL_ID, "테스트 알림", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "시연용으로 직접 작성한 알림"
            }
            manager.createNotificationChannel(channel)
        }
    }

    /** @return 사용한 알림 ID. 권한이 없으면 -1 */
    @SuppressLint("MissingPermission")
    fun send(context: Context, title: String, body: String, updatePrevious: Boolean): Int {
        if (!NotificationAccess.canPostNotifications(context)) return -1
        ensureChannel(context)
        val id = (if (updatePrevious) Prefs.testIdForTitle(context, title) else null)
            ?: Prefs.nextTestId(context)
        Prefs.rememberTestId(context, title, id)

        val contentIntent = PendingIntent.getActivity(
            context, 0,
            MainActivity.openInbox(context),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setColor(ContextCompat.getColor(context, R.color.md_primary))
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(id, notification)
        return id
    }
}
