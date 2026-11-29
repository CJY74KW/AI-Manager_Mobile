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

    /** 아침 브리핑(백그라운드)용 한 번 조회 */
    @Query("SELECT * FROM tasks")
    suspend fun getAll(): List<TaskItem>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(task: TaskItem): Long

    @Update
    suspend fun update(task: TaskItem)

    @Delete
    suspend fun delete(task: TaskItem)

    @Query("UPDATE tasks SET status = :status, updatedAt = :now WHERE id = :id")
    suspend fun updateStatus(id: Long, status: TaskStatus, now: Long)
}
