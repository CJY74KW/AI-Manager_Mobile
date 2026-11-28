package com.smartnoti.assistant.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.smartnoti.assistant.R
import com.smartnoti.assistant.data.Repository
import com.smartnoti.assistant.databinding.ActivitySettingsBinding
import com.smartnoti.assistant.databinding.SettingsFooterBinding
import com.smartnoti.assistant.databinding.SettingsHeaderBinding
import com.smartnoti.assistant.util.NotificationAccess
import com.smartnoti.assistant.util.Prefs
import com.smartnoti.assistant.util.UiColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 설정: 알림 접근 상태, 알림 발송 권한, 수집 대상 앱 선택, 테스트 알림 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var header: SettingsHeaderBinding
    private lateinit var footer: SettingsFooterBinding
    private lateinit var adapter: AppAdapter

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.appsRecycler.layoutManager = LinearLayoutManager(this) // inflate 전에 필요
        header = SettingsHeaderBinding.inflate(layoutInflater, binding.appsRecycler, false)
        footer = SettingsFooterBinding.inflate(layoutInflater, binding.appsRecycler, false)
        header.accessDesc.setOnClickListener { header.accessDesc.maxLines = if (header.accessDesc.maxLines == 1) 5 else 1 }

        binding.toolbar.setNavigationOnClickListener { finish() }
        header.accessButton.setOnClickListener { NotificationAccess.openListenerSettings(this) }
        header.postButton.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                postPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        header.postCard.visibility =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) View.VISIBLE else View.GONE
        footer.testButton.setOnClickListener {
            if (supportFragmentManager.findFragmentByTag(TestNotificationSheet.TAG) == null) {
                TestNotificationSheet().show(supportFragmentManager, TestNotificationSheet.TAG)
            }
        }
        footer.clearInboxButton.setOnClickListener { confirmClearInbox() }

        adapter = AppAdapter(
            isSelected = { Prefs.isAppSelected(this, it) },
            onToggle = { entry, selected ->
                Prefs.setAppSelected(this, entry.packageName, selected)
                updateAppsSummary()
            },
            onFiltered = { count, query ->
                // 검색 결과가 없으면 목록이 사라진 이유를 알려 준다 (로딩 중에는 표시하지 않음)
                val noMatch = count == 0 && query.isNotEmpty() && header.appsProgress.visibility != View.VISIBLE
                footer.appsEmpty.visibility = if (noMatch) View.VISIBLE else View.GONE
                footer.appsEmpty.text = "‘$query’와 일치하는 앱이 없어요"
            }
        )
        binding.appsRecycler.adapter = ConcatAdapter(
            SingleViewAdapter(header.root), adapter, SingleViewAdapter(footer.root)
        )
        header.searchInput.doAfterTextChanged { adapter.filter(it?.toString().orEmpty()) }

        loadApps()
        updateAppsSummary()
    }

    override fun onResume() {
        super.onResume()
        updateStatus()
    }

    private fun updateStatus() {
        val enabled = NotificationAccess.isListenerEnabled(this)
        header.accessIcon.setImageResource(if (enabled) R.drawable.ic_check_circle else R.drawable.ic_warning)
        header.accessIcon.setColorFilter(UiColors.color(this, if (enabled) R.color.ok_fg else R.color.warn_fg))
        header.accessStatus.text = if (enabled) "허용됨 · 알림을 수집하고 있어요" else "꺼짐 · 알림을 수집할 수 없어요"
        header.accessStatus.setTextColor(UiColors.color(this, if (enabled) R.color.ok_fg else R.color.warn_fg))
        header.accessButton.text = if (enabled) "설정에서 해제하기" else "알림 접근 허용하기"

        val canPost = NotificationAccess.canPostNotifications(this)
        header.postIcon.setImageResource(if (canPost) R.drawable.ic_check_circle else R.drawable.ic_warning)
        header.postIcon.setColorFilter(UiColors.color(this, if (canPost) R.color.ok_fg else R.color.warn_fg))
        header.postStatus.text = if (canPost) "허용됨 · 테스트 알림을 보낼 수 있어요" else "꺼짐 · 테스트 알림을 띄우려면 필요해요"
        header.postStatus.setTextColor(UiColors.color(this, if (canPost) R.color.ok_fg else R.color.warn_fg))
        header.postButton.visibility = if (canPost) View.GONE else View.VISIBLE
    }

    private fun updateAppsSummary() {
        val count = Prefs.selectedPackages(this).size
        header.appsSummary.text = "선택한 앱 ${count}개의 알림만 알림함에 수집해요. 이 앱(테스트 알림)을 켜 두면 시연용 알림도 실제 수신 경로로 수집돼요."
    }

    private fun loadApps() {
        header.appsProgress.visibility = View.VISIBLE
        lifecycleScope.launch {
            val apps = withContext(Dispatchers.IO) {
                val pm = packageManager
                val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val selected = Prefs.selectedPackages(this@SettingsActivity)
                pm.queryIntentActivities(launcher, 0)
                    .distinctBy { it.activityInfo.packageName }
                    .map { info ->
                        val pkg = info.activityInfo.packageName
                        val label = if (pkg == packageName) "알림 비서 (테스트 알림)" else info.loadLabel(pm).toString()
                        AppEntry(pkg, label, runCatching { info.loadIcon(pm) }.getOrNull())
                    }
                    .sortedWith(
                        compareByDescending<AppEntry> { it.packageName == packageName }
                            .thenByDescending { it.packageName in selected }
                            .thenBy { it.label }
                    )
            }
            header.appsProgress.visibility = View.GONE
            adapter.setItems(apps) // 로딩 중 입력한 검색어가 있으면 여기서 결과 없음 안내가 갱신됨
        }
    }

    private fun confirmClearInbox() {
        MaterialAlertDialogBuilder(this)
            .setTitle("알림함을 비울까요?")
            .setMessage("수집한 알림 기록이 모두 삭제돼요. 저장한 할 일은 그대로 남아요.")
            .setNegativeButton("취소", null)
            .setPositiveButton("비우기") { _, _ ->
                lifecycleScope.launch {
                    Repository.get(this@SettingsActivity).candidates.deleteAll()
                    Snackbar.make(binding.root, "알림함을 비웠어요", Snackbar.LENGTH_SHORT).show()
                }
            }
            .show()
    }
}
