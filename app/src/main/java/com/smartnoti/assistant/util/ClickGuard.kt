package com.smartnoti.assistant.util

import android.os.SystemClock

/**
 * 화면을 여는 탭의 중복 실행 방지.
 * 카드나 버튼을 빠르게 두 번 누르면 같은 화면이 두 개 겹쳐 열리고, 남은 화면에서
 * 다시 저장하는 문제가 있어 짧은 시간 안의 두 번째 탭은 무시한다.
 */
object ClickGuard {
    private const val WINDOW_MS = 800L
    private var last = 0L

    fun allow(): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (now - last < WINDOW_MS) return false
        last = now
        return true
    }
}
