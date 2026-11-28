package com.smartnoti.assistant.service

import android.app.Notification
import android.content.pm.PackageManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.smartnoti.assistant.data.Repository
import com.smartnoti.assistant.util.Prefs
import com.smartnoti.assistant.util.TestNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * 시스템 알림을 수신하는 Service.
 * 사용자가 선택한 앱의 알림만 분석해 알림 후보(SQLite)에 저장한다.
 */
class NotiListenerService : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private class Incoming(
        val key: String,
        val pkg: String,
        val appName: String,
        val title: String,
        val text: String,
        val postedAt: Long
    )

    /**
     * 받은 순서대로 하나씩 저장하기 위한 큐.
     * 알림마다 코루틴을 따로 띄우면 IO 스레드에서 순서가 뒤바뀌어 같은 알림의 이전 내용이
     * 마지막에 저장될 수 있다.
     */
    private val queue = Channel<Incoming>(Channel.UNLIMITED)

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            val repo = Repository.get(applicationContext)
            for (item in queue) {
                try {
                    repo.handleIncoming(item.key, item.pkg, item.appName, item.title, item.text, item.postedAt)
                } catch (e: Exception) {
                    Log.e(TAG, "알림 저장 실패", e)
                }
            }
        }
    }

    override fun onListenerConnected() {
        Log.d(TAG, "Notification listener connected")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val pkg = sbn.packageName
        val notification = sbn.notification ?: return

        if (pkg == packageName) {
            // 이 앱이 보낸 알림 중에는 '테스트 알림' 채널만 수집
            if (notification.channelId != TestNotifier.CHANNEL_ID) return
            if (!Prefs.isAppSelected(this, pkg)) return
        } else {
            if (!Prefs.isAppSelected(this, pkg)) return
            if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
            if (sbn.isOngoing) return
        }

        val extras = notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty().trim()
        if (title.isBlank() && text.isBlank()) return

        val appName = appLabel(pkg)
        val key = sbn.key
        val postedAt = sbn.postTime
        Log.d(TAG, "Collected [$appName] $title / $text")

        queue.trySend(Incoming(key, pkg, appName, title, text, postedAt))
    }

    private fun appLabel(pkg: String): String {
        if (pkg == packageName) return "테스트 알림"
        return try {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            pkg
        }
    }

    override fun onDestroy() {
        queue.close()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "NotiListener"
    }
}
