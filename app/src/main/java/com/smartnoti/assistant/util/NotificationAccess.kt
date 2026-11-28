package com.smartnoti.assistant.util

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.smartnoti.assistant.service.NotiListenerService

/** 알림 접근(NotificationListener) 권한 / 알림 발송 권한 확인 도우미 */
object NotificationAccess {

    fun isListenerEnabled(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    fun canPostNotifications(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    /** 알림 접근 설정 화면 열기 (Android 11+ 는 이 앱의 상세 화면으로 바로 이동) */
    fun openListenerSettings(context: Context) {
        val component = ComponentName(context, NotiListenerService::class.java)
        val intents = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                        .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component.flattenToString())
                )
            }
            add(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            add(Intent(Settings.ACTION_SETTINGS))
        }
        for (intent in intents) {
            try {
                context.startActivity(intent)
                return
            } catch (_: Exception) {
            }
        }
    }

    /** 재설치 후 리스너 연결이 끊기는 경우를 대비해 재연결 요청 */
    fun requestRebind(context: Context) {
        if (!isListenerEnabled(context)) return
        try {
            NotificationListenerService.requestRebind(ComponentName(context, NotiListenerService::class.java))
        } catch (_: Exception) {
        }
    }
}
