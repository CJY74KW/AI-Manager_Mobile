package com.smartnoti.assistant.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.chip.Chip
import com.smartnoti.assistant.databinding.SheetTestNotificationBinding
import com.smartnoti.assistant.util.NotificationAccess
import com.smartnoti.assistant.util.TestNotifier

/** 시연용 테스트 알림 작성 시트 */
class TestNotificationSheet : BottomSheetDialogFragment() {

    private data class Preset(val label: String, val title: String, val body: String, val update: Boolean = false)

    private val presets = listOf(
        Preset("과제 제출", "[운영체제] 과제 공지", "운영체제 과제를 12월 1일 오후 6시까지 제출하세요."),
        Preset("팀 회의", "[팀 프로젝트] 김민수", "내일 오후 3시에 팀 회의가 있습니다."),
        Preset("검토 요청", "[팀 프로젝트] 이지은", "발표 자료 검토 부탁드립니다."),
        Preset("마감 연장 (갱신)", "[운영체제] 과제 공지", "운영체제 과제를 12월 3일 오후 11시 59분까지 제출하세요. (마감 연장)", update = true),
        Preset("이번 주 금요일", "[자료구조] 실습 공지", "이번 주 금요일까지 실습 보고서를 업로드해 주세요."),
        Preset("일반 공지", "[학과 사무실]", "기말고사 기간 도서관 운영 시간이 연장됩니다.")
    )

    private var _binding: SheetTestNotificationBinding? = null
    private val binding get() = _binding!!

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        when {
            granted -> send()
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) -> {
                // 두 번 거부해 요청 창이 더 이상 뜨지 않음 → 시스템 설정에서 켜도록 안내
                Toast.makeText(requireContext(), "설정에서 ‘알림 비서’의 알림을 허용해 주세요", Toast.LENGTH_LONG).show()
                NotificationAccess.openAppNotificationSettings(requireContext())
            }
            else -> Toast.makeText(requireContext(), "알림 권한이 있어야 테스트 알림을 띄울 수 있어요", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = SheetTestNotificationBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        // 시연 순서대로 앞의 3개만 먼저 보여 주고 나머지는 '더 보기'
        val extras = presets.mapIndexed { index, preset ->
            val chip = Chip(requireContext()).apply {
                text = preset.label
                isCheckable = false
                setOnClickListener {
                    binding.titleInput.setText(preset.title)
                    binding.bodyInput.setText(preset.body)
                    binding.updateCheck.isChecked = preset.update
                    binding.updateHint.visibility = if (preset.update) View.VISIBLE else View.GONE
                }
                if (index >= VISIBLE_PRESETS) visibility = View.GONE
            }
            binding.presetGroup.addView(chip)
            chip
        }.drop(VISIBLE_PRESETS)
        binding.presetGroup.addView(Chip(requireContext()).apply {
            text = "더 보기"
            isCheckable = false
            setOnClickListener {
                extras.forEach { it.visibility = View.VISIBLE }
                visibility = View.GONE
            }
        })
        if (savedInstanceState == null) {
            binding.titleInput.setText(presets[0].title)
            binding.bodyInput.setText(presets[0].body)
        }
        binding.bodyInput.doAfterTextChanged { binding.bodyLayout.error = null }
        binding.listenerWarning.setOnClickListener { NotificationAccess.openListenerSettings(requireContext()) }
        binding.sendButton.setOnClickListener {
            if (!NotificationAccess.canPostNotifications(requireContext()) &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
            ) {
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                send()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        (dialog as? BottomSheetDialog)?.behavior?.apply {
            state = BottomSheetBehavior.STATE_EXPANDED
            skipCollapsed = true
        }
    }

    override fun onResume() {
        super.onResume()
        binding.listenerWarning.visibility =
            if (NotificationAccess.isListenerEnabled(requireContext())) View.GONE else View.VISIBLE
    }

    private fun send() {
        val b = _binding ?: return
        val title = b.titleInput.text?.toString()?.trim().orEmpty().ifBlank { "테스트 알림" }
        val body = b.bodyInput.text?.toString()?.trim().orEmpty()
        if (body.isEmpty()) {
            b.bodyLayout.error = "알림 내용을 입력해 주세요"
            return
        }
        val id = TestNotifier.send(requireContext(), title, body, b.updateCheck.isChecked)
        if (id < 0) {
            Toast.makeText(requireContext(), "알림 권한이 꺼져 있어요", Toast.LENGTH_SHORT).show()
            return
        }
        val msg = if (b.updateCheck.isChecked) "앞서 보낸 알림을 바꿨어요" else "테스트 알림을 보냈어요"
        Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
        dismiss()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "test_notification"
        private const val VISIBLE_PRESETS = 3
    }
}
