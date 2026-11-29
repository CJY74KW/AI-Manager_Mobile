package com.smartnoti.assistant.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.smartnoti.assistant.R
import com.smartnoti.assistant.databinding.ActivitySettingsBinding
import com.smartnoti.assistant.util.DeviceCalendar
import com.smartnoti.assistant.util.NotificationAccess
import com.smartnoti.assistant.util.UiColors

/** 설정: 알림 발송 권한(아침 브리핑), 캘린더 읽기 권한(구글 캘린더 일정) */
class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding

    private val postPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            // 거부됐는데 다시 물을 수도 없는 상태(두 번 거부)면 요청 창이 뜨지 않으므로 시스템 설정으로 안내
            if (!granted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
            ) {
                Toast.makeText(this, "설정에서 ‘알림 비서’의 알림을 허용해 주세요", Toast.LENGTH_LONG).show()
                NotificationAccess.openAppNotificationSettings(this)
            }
            updateStatus()
        }

    private val calendarPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted && !shouldShowRequestPermissionRationale(DeviceCalendar.PERMISSION)) {
                Toast.makeText(this, "설정의 권한에서 ‘캘린더’를 허용해 주세요", Toast.LENGTH_LONG).show()
                startActivity(NotificationAccess.appDetails(this))
            }
            updateStatus()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.postButton.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                postPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        binding.postCard.visibility =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) View.VISIBLE else View.GONE
        binding.calendarButton.setOnClickListener { calendarPermission.launch(DeviceCalendar.PERMISSION) }
    }

    override fun onResume() {
        super.onResume()
        updateStatus()
    }

    private fun updateStatus() {
        show(
            NotificationAccess.canPostNotifications(this), binding.postIcon, binding.postStatus, binding.postButton,
            on = "허용됨 · 아침 브리핑을 받을 수 있어요", off = "꺼짐 · 아침 브리핑을 받으려면 필요해요"
        )
        show(
            DeviceCalendar.hasPermission(this), binding.calendarIcon, binding.calendarStatus, binding.calendarButton,
            on = "허용됨 · 구글 캘린더 일정을 함께 보여 줘요", off = "꺼짐 · 구글 캘린더 일정을 보려면 필요해요"
        )
    }

    private fun show(granted: Boolean, icon: ImageView, status: TextView, button: MaterialButton, on: String, off: String) {
        val color = UiColors.color(this, if (granted) R.color.ok_fg else R.color.warn_fg)
        icon.setImageResource(if (granted) R.drawable.ic_check_circle else R.drawable.ic_warning)
        icon.setColorFilter(color)
        status.text = if (granted) on else off
        status.setTextColor(color)
        button.visibility = if (granted) View.GONE else View.VISIBLE
    }
}
