package com.smartnoti.assistant.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CandidateDao {
    @Query("SELECT * FROM candidates ORDER BY receivedAt DESC")
    fun observeAll(): Flow<List<NotificationCandidate>>

    /** 아직 처리하지 않은, 할 일이 될 만한 알림 수 (일반 공지는 제외) */
    @Query("SELECT COUNT(*) FROM candidates WHERE registered = 0 AND category != 'GENERAL'")
    fun observeNewCount(): Flow<Int>

    @Query("SELECT * FROM candidates WHERE id = :id")
    suspend fun getById(id: Long): NotificationCandidate?

    @Query("SELECT * FROM candidates WHERE notiKey = :key LIMIT 1")
    suspend fun getByKey(key: String): NotificationCandidate?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(candidate: NotificationCandidate): Long

    @Update
    suspend fun update(candidate: NotificationCandidate)

    @Delete
    suspend fun delete(candidate: NotificationCandidate)

    @Query("DELETE FROM candidates")
    suspend fun deleteAll()

    @Query("UPDATE candidates SET registered = 1, taskId = :taskId, updatedAfterRegister = 0 WHERE id = :id")
    suspend fun markRegistered(id: Long, taskId: Long)

    /** 삭제 되돌리기: 할 일과 다시 연결하면서 '등록 후 변경됨' 상태를 복원 */
    @Query("UPDATE candidates SET registered = 1, taskId = :taskId, updatedAfterRegister = :updated WHERE id = :id")
    suspend fun relink(id: Long, taskId: Long, updated: Boolean)

    @Query("UPDATE candidates SET updatedAfterRegister = 0 WHERE id = :id")
    suspend fun clearUpdatedFlag(id: Long)

    @Query("UPDATE candidates SET registered = 0, taskId = NULL, updatedAfterRegister = 0 WHERE taskId = :taskId")
    suspend fun unlinkTask(taskId: Long)
}

@Dao
interface TaskDao {
    /** 기한순 정렬 (기한 없는 항목은 맨 뒤) */
    @Query("SELECT * FROM tasks ORDER BY CASE WHEN dueAt IS NULL THEN 1 ELSE 0 END, dueAt ASC, id DESC")
    fun observeAll(): Flow<List<TaskItem>>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun getById(id: Long): TaskItem?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(task: TaskItem): Long

    @Update
    suspend fun update(task: TaskItem)

    @Delete
    suspend fun delete(task: TaskItem)

    @Query("UPDATE tasks SET status = :status, updatedAt = :now WHERE id = :id")
    suspend fun updateStatus(id: Long, status: TaskStatus, now: Long)

    /**
     * 상태를 DB 의 현재 값 기준으로 한 단계 진행 (확인 필요 → 진행 중 → 완료 → 확인 필요).
     * 화면에 보이던 값으로 계산하면 빠르게 두 번 누를 때 두 번째 탭이 같은 결과를 덮어써
     * 한 단계만 진행되므로 한 번의 UPDATE 로 처리한다. (TaskStatus.next() 와 같은 순서)
     */
    @Query(
        "UPDATE tasks SET status = CASE status " +
            "WHEN 'TODO' THEN 'IN_PROGRESS' WHEN 'IN_PROGRESS' THEN 'DONE' ELSE 'TODO' END, " +
            "updatedAt = :now WHERE id = :id"
    )
    suspend fun advanceStatus(id: Long, now: Long)
}
