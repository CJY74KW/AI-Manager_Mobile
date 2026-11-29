package com.smartnoti.assistant.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.snackbar.Snackbar
import com.smartnoti.assistant.R
import com.smartnoti.assistant.briefing.Briefing
import com.smartnoti.assistant.data.Repository
import com.smartnoti.assistant.databinding.ActivityMainBinding
import com.smartnoti.assistant.util.ClickGuard
import com.smartnoti.assistant.util.NotificationAccess
import com.smartnoti.assistant.util.Prefs
import com.smartnoti.assistant.util.TestNotifier
import kotlinx.coroutines.launch
import java.time.LocalDate

/** 메인 화면: 하단 탭으로 오늘 / 알림함 / 할 일 전환 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var currentTab = R.id.nav_today

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        TestNotifier.ensureChannel(this)
        Briefing.ensureChannel(this)
        Briefing.schedule(this) // 매일 아침 브리핑 예약 (설정이 꺼져 있으면 취소)

        binding.toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == R.id.action_settings) {
                startActivity(Intent(this, SettingsActivity::class.java))
                true
            } else false
        }
        binding.bannerButton.setOnClickListener { NotificationAccess.openListenerSettings(this) }

        setupFragments(savedInstanceState)

        binding.bottomNav.setOnItemSelectedListener { item ->
            showTab(item.itemId, fromNav = true)
            true
        }
        binding.fab.setOnClickListener {
            if (!ClickGuard.allow()) return@setOnClickListener
            if (currentTab == R.id.nav_today) {
                startActivity(ReviewActivity.newTask(this, LocalDate.now()))
            } else if (currentTab == R.id.nav_inbox) {
                if (supportFragmentManager.findFragmentByTag(TestNotificationSheet.TAG) == null) {
                    TestNotificationSheet().show(supportFragmentManager, TestNotificationSheet.TAG)
                }
            } else {
                val tasks = supportFragmentManager.findFragmentByTag(TAG_TASKS) as? TasksFragment
                startActivity(ReviewActivity.newTask(this, tasks?.dateForNewTask))
            }
        }

        // 알림함 탭에 미등록 알림 개수 배지
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                Repository.get(this@MainActivity).candidates.observeNewCount().collect { count ->
                    if (count > 0) {
                        binding.bottomNav.getOrCreateBadge(R.id.nav_inbox).number = count
                    } else {
                        binding.bottomNav.removeBadge(R.id.nav_inbox)
                    }
                }
            }
        }

        NotificationAccess.requestRebind(this)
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
                .add(R.id.fragmentContainer, InboxFragment(), TAG_INBOX)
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
        when (tabId) {
            R.id.nav_inbox -> {
                binding.fab.text = "테스트 알림"
                binding.fab.setIconResource(R.drawable.ic_send)
                styleFab(secondary = true) // 시연용 기능은 보조 버튼 모양
            }
            else -> {
                binding.fab.text = "할 일 추가"
                binding.fab.setIconResource(R.drawable.ic_add)
                styleFab(secondary = false)
            }
        }
        tx.commit()
        binding.fab.extend()
        applySubtitle()
        // 하단 탭 리스너에서 호출된 경우 다시 선택하면 리스너가 재귀 호출되므로 건너뜀
        if (!fromNav && binding.bottomNav.selectedItemId != tabId) {
            binding.bottomNav.menu.findItem(tabId)?.isChecked = true
        }
    }

    private val summaries = mutableMapOf<Int, String>()

    /** 각 목록이 자기 요약("검토할 알림 3개")을 알려 주면 현재 탭의 것을 상단 바 부제로 보여 준다 */
    fun setSummary(tabId: Int, text: String) {
        summaries[tabId] = text
        if (tabId == currentTab) applySubtitle()
    }

    private fun applySubtitle() {
        binding.toolbar.subtitle =
            if (resources.getBoolean(R.bool.show_subtitle)) summaries[currentTab]?.ifBlank { null } else null
    }

    /** 목록을 아래로 넘기면 버튼을 아이콘만 남겨 카드를 덜 가린다 */
    fun onListScrolled(dy: Int) {
        if (dy > 8) binding.fab.shrink() else if (dy < -8) binding.fab.extend()
    }

    private fun styleFab(secondary: Boolean) {
        val bg = ContextCompat.getColor(this, if (secondary) R.color.md_card else R.color.md_primary)
        val fg = ContextCompat.getColor(this, if (secondary) R.color.md_primary else R.color.md_on_primary)
        binding.fab.backgroundTintList = ColorStateList.valueOf(bg)
        binding.fab.setTextColor(fg)
        binding.fab.iconTint = ColorStateList.valueOf(fg)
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
            TAB_INBOX -> showTab(R.id.nav_inbox)
        }
        val deletedId = intent.getLongExtra(EXTRA_DELETED_TASK_ID, -1L)
        val message = intent.getStringExtra(EXTRA_MESSAGE)
        if (deletedId > 0) {
            showDeletedWithUndo(deletedId)
        } else if (message != null) {
            showMessage(message)
        }
        intent.removeExtra(EXTRA_TAB)
        intent.removeExtra(EXTRA_MESSAGE)
        intent.removeExtra(EXTRA_DELETED_TASK_ID)
    }

    /** 편집 화면에서 삭제하고 돌아왔을 때: 목록에서 삭제할 때와 같이 '되돌리기' 제공 */
    private fun showDeletedWithUndo(taskId: Long) {
        val repo = Repository.get(this)
        val deleted = repo.lastDeleted?.takeIf { it.task.id == taskId }
        if (deleted == null) {
            showMessage("할 일을 삭제했어요")
            return
        }
        showMessage("할 일을 삭제했어요", "되돌리기") {
            lifecycleScope.launch { repo.restoreTask(deleted) }
        }
    }

    fun showMessage(message: String, actionLabel: String? = null, action: (() -> Unit)? = null) {
        val bar = Snackbar.make(binding.coordinator, message, Snackbar.LENGTH_LONG)
        bar.anchorView = binding.fab
        if (actionLabel != null && action != null) {
            bar.setAction(actionLabel) { action() }
            bar.duration = UNDO_DURATION_MS // 되돌리기처럼 눌러야 하는 동작은 기본(약 2.75초)보다 길게
        }
        bar.show()
    }

    override fun onResume() {
        super.onResume()
        binding.permissionBanner.visibility =
            if (NotificationAccess.isListenerEnabled(this)) View.GONE else View.VISIBLE
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_TAB, currentTab)
    }

    companion object {
        private const val TAG_TODAY = "today"
        private const val TAG_INBOX = "inbox"
        private const val TAG_TASKS = "tasks"
        private const val KEY_TAB = "tab"
        private const val UNDO_DURATION_MS = 5000
        const val EXTRA_TAB = "extra_tab"
        const val EXTRA_MESSAGE = "extra_message"
        const val EXTRA_DELETED_TASK_ID = "extra_deleted_task_id"
        const val TAB_TASKS = "tasks"
        const val TAB_INBOX = "inbox"
        const val TAB_TODAY = "today"
        private val TABS = listOf(R.id.nav_today to TAG_TODAY, R.id.nav_inbox to TAG_INBOX, R.id.nav_tasks to TAG_TASKS)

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

        /** 편집 화면에서 할 일을 삭제한 뒤 할 일 탭으로 돌아가며 '되돌리기'를 띄우는 Intent */
        fun openTasksAfterDelete(context: Context, taskId: Long): Intent =
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_TAB, TAB_TASKS)
                .putExtra(EXTRA_DELETED_TASK_ID, taskId)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        /** 수집한 알림을 보러 알림함 탭으로 가는 Intent (알림 탭 시) */
        fun openInbox(context: Context): Intent =
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_TAB, TAB_INBOX)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}
