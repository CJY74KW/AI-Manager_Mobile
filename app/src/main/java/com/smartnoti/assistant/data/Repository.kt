package com.smartnoti.assistant.data

import android.content.Context
import com.smartnoti.assistant.analysis.NotificationAnalyzer
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 화면과 서비스가 공통으로 사용하는 데이터 접근 계층 */
class Repository private constructor(context: Context) {
    private val db = AppDatabase.get(context)
    val candidates: CandidateDao = db.candidateDao()
    val tasks: TaskDao = db.taskDao()

    /**
     * 알림 수신 처리 직렬화.
     * 메신저처럼 같은 알림이 수 ms 간격으로 연달아 갱신되면 조회→저장이 겹쳐
     * 갱신 횟수가 누락되거나 같은 key 로 두 번 insert 되는 경합이 생기므로 한 번에 하나씩 처리한다.
     */
    private val incomingLock = Mutex()

    /**
     * NotificationListenerService 가 받은 알림을 분석해 후보로 저장한다.
     * 같은 key 의 알림이 다시 오면(갱신) 기존 후보를 갱신하고, 이미 확정한 할 일은 건드리지 않는다.
     */
    suspend fun handleIncoming(
        key: String,
        packageName: String,
        appName: String,
        title: String,
        text: String,
        postedAt: Long
    ): Unit = incomingLock.withLock {
        val now = System.currentTimeMillis()
        val result = NotificationAnalyzer.analyze(title, text, postedAt)
        val existing = candidates.getByKey(key)
        if (existing == null) {
            candidates.insert(
                NotificationCandidate(
                    notiKey = key,
                    packageName = packageName,
                    appName = appName,
                    title = title,
                    text = text,
                    postedAt = postedAt,
                    receivedAt = now,
                    category = result.category,
                    extractedTitle = result.title,
                    dueAt = result.dueAt,
                    hasTime = result.hasTime
                )
            )
        } else {
            // 내용이 같으면 단순 재알림이므로 무시
            if (existing.title == title && existing.text == text) return@withLock
            candidates.update(
                existing.copy(
                    title = title,
                    text = text,
                    postedAt = postedAt,
                    receivedAt = now,
                    category = result.category,
                    extractedTitle = result.title,
                    dueAt = result.dueAt,
                    hasTime = result.hasTime,
                    updateCount = existing.updateCount + 1,
                    updatedAfterRegister = existing.registered
                )
            )
        }
    }

    /** 알림함에서 '바로 등록': 분석값 그대로 할 일 저장. 이미 등록됐으면 false */
    suspend fun registerCandidate(id: Long): Boolean = incomingLock.withLock {
        val c = candidates.getById(id)
        if (c == null || c.registered) return@withLock false
        val now = System.currentTimeMillis()
        val taskId = tasks.insert(
            TaskItem(
                title = c.extractedTitle, category = c.category, dueAt = c.dueAt, hasTime = c.hasTime,
                memo = "", sourceCandidateId = c.id, sourceApp = c.appName, createdAt = now, updatedAt = now
            )
        )
        candidates.markRegistered(c.id, taskId)
        true
    }

    /** 할 일 삭제. 원본 알림은 다시 '검토할 알림'으로 돌아간다 */
    suspend fun deleteTask(task: TaskItem) {
        tasks.delete(task)
        candidates.unlinkTask(task.id)
    }

    companion object {
        @Volatile
        private var instance: Repository? = null

        fun get(context: Context): Repository =
            instance ?: synchronized(this) {
                instance ?: Repository(context.applicationContext).also { instance = it }
            }
    }
}
