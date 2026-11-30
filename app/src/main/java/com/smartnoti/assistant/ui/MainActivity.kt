package com.smartnoti.assistant.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.snackbar.Snackbar
import com.smartnoti.assistant.R
import com.smartnoti.assistant.briefing.Briefing
import com.smartnoti.assistant.databinding.ActivityMainBinding
import com.smartnoti.assistant.util.ClickGuard
import com.smartnoti.assistant.util.NotificationAccess
import com.smartnoti.assistant.util.Prefs

/** 메인 화면: 하단 탭으로 오늘 / 할 일 전환 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var currentTab = R.id.nav_today

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        Briefing.ensureChannel(this)
        Briefing.schedule(this) // 매일 아침 브리핑 예약 (설정이 꺼져 있으면 취소)

        binding.toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == R.id.action_settings) {
                startActivity(Intent(this, SettingsActivity::class.java))
                true
            } else false
        }

        setupFragments(savedInstanceState)

        binding.bottomNav.setOnItemSelectedListener { item ->
            showTab(item.itemId, fromNav = true)
            true
        }
        // '할 일 추가'는 할 일 탭에만 있다 (오늘 탭에서는 숨김)
        binding.fab.setOnClickListener {
            if (!ClickGuard.allow()) return@setOnClickListener
            val tasks = supportFragmentManager.findFragmentByTag(TAG_TASKS) as? TasksFragment
            startActivity(ReviewActivity.newTask(this, tasks?.dateForNewTask))
        }

        if (savedInstanceState == null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !NotificationAccess.canPostNotifications(this)
            ) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            handleIntent(intent)
            binding.root.post { showIntroOnce() }
        }
    }

    private fun setupFragments(savedInstanceState: Bundle?) {
        val fm = supportFragmentManager
        if (savedInstanceState == null) {
            fm.beginTransaction()
                .add(R.id.fragmentContainer, TodayFragment(), TAG_TODAY)
                .add(R.id.fragmentContainer, TasksFragment(), TAG_TASKS)
                .commitNow()
        }
        currentTab = savedInstanceState?.getInt(KEY_TAB, R.id.nav_today) ?: R.id.nav_today
        showTab(currentTab)
    }

    private fun showTab(tabId: Int, fromNav: Boolean = false) {
        currentTab = tabId
        val fm = supportFragmentManager
        val tx = fm.beginTransaction()
        TABS.forEach { (id, tag) ->
            fm.findFragmentByTag(tag)?.let { if (id == tabId) tx.show(it) else tx.hide(it) }
        }
        tx.commit()
        binding.fab.visibility = if (tabId == R.id.nav_tasks) View.VISIBLE else View.GONE
        // 하단 탭 리스너에서 호출된 경우 다시 선택하면 리스너가 재귀 호출되므로 건너뜀
        if (!fromNav && binding.bottomNav.selectedItemId != tabId) {
            binding.bottomNav.menu.findItem(tabId)?.isChecked = true
        }
    }

    /** 처음 실행할 때 한 번만 두 탭의 관계를 알려 준다 */
    private fun showIntroOnce() {
        if (Prefs.introShown(this)) return
        Prefs.setIntroShown(this)
        showMessage("‘오늘’ 탭에서 오늘 꼭 할 일을 순서대로 확인하세요")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        when (intent.getStringExtra(EXTRA_TAB)) {
            TAB_TODAY -> showTab(R.id.nav_today)
            TAB_TASKS -> showTab(R.id.nav_tasks)
        }
        intent.getStringExtra(EXTRA_MESSAGE)?.let { showMessage(it) }
        intent.removeExtra(EXTRA_TAB)
        intent.removeExtra(EXTRA_MESSAGE)
    }

    fun showMessage(message: String, actionLabel: String? = null, action: (() -> Unit)? = null) {
        val bar = Snackbar.make(binding.coordinator, message, Snackbar.LENGTH_LONG)
        // 할 일 추가 버튼이 보일 때만 그 위에 띄운다 (오늘 탭에서는 버튼이 없다)
        if (binding.fab.visibility == View.VISIBLE) bar.anchorView = binding.fab
        if (actionLabel != null && action != null) {
            bar.setAction(actionLabel) { action() }
            bar.duration = UNDO_DURATION_MS // 되돌리기처럼 눌러야 하는 동작은 기본(약 2.75초)보다 길게
        }
        bar.show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_TAB, currentTab)
    }

    companion object {
        private const val TAG_TODAY = "today"
        private const val TAG_TASKS = "tasks"
        private const val KEY_TAB = "tab"
        private const val UNDO_DURATION_MS = 5000
        const val EXTRA_TAB = "extra_tab"
        const val EXTRA_MESSAGE = "extra_message"
        const val TAB_TASKS = "tasks"
        const val TAB_TODAY = "today"
        private val TABS = listOf(R.id.nav_today to TAG_TODAY, R.id.nav_tasks to TAG_TASKS)

        /** 아침 브리핑 알림을 누르면 오늘 탭으로 */
        fun openToday(context: Context): Intent =
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_TAB, TAB_TODAY)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        /** 저장 후 할 일 탭으로 돌아가는 Intent */
        fun openTasks(context: Context, message: String): Intent =
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_TAB, TAB_TASKS)
                .putExtra(EXTRA_MESSAGE, message)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}
