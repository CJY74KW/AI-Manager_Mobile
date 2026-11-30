package com.smartnoti.assistant.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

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

/** '오늘' 탭에서 사용자가 정한 계획 순서 */
@Dao
abstract class PlanOrderDao {
    @Query("SELECT * FROM plan_order WHERE day = :day ORDER BY position ASC")
    abstract fun observe(day: String): Flow<List<PlanOrder>>

    /** 아침 브리핑(백그라운드)용 한 번 조회 */
    @Query("SELECT * FROM plan_order WHERE day = :day ORDER BY position ASC")
    abstract suspend fun get(day: String): List<PlanOrder>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertAll(rows: List<PlanOrder>)

    @Query("DELETE FROM plan_order WHERE day = :day")
    abstract suspend fun clear(day: String)

    /** 지난 날의 순서는 다시 쓰지 않으므로 지운다 (ISO 날짜 문자열은 사전순 = 날짜순) */
    @Query("DELETE FROM plan_order WHERE day < :day")
    abstract suspend fun deleteBefore(day: String)

    /** 그날 순서를 통째로 바꾼다. 지우고 넣기를 한 트랜잭션으로 */
    @Transaction
    open suspend fun replace(day: String, keys: List<String>) {
        clear(day)
        deleteBefore(day)
        insertAll(keys.mapIndexed { i, key -> PlanOrder(day, key, i) })
    }
}

/** '오늘' 탭에서 캘린더 일정에 한 완료 체크 */
@Dao
interface PlanCheckDao {
    @Query("SELECT * FROM plan_check WHERE day = :day")
    fun observe(day: String): Flow<List<PlanCheck>>

    /** 아침 브리핑(백그라운드)용 한 번 조회 */
    @Query("SELECT * FROM plan_check WHERE day = :day")
    suspend fun get(day: String): List<PlanCheck>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(row: PlanCheck)

    @Query("DELETE FROM plan_check WHERE day = :day AND itemKey = :itemKey")
    suspend fun delete(day: String, itemKey: String)

    /** 지난 날의 체크는 다시 쓰지 않으므로 지운다 */
    @Query("DELETE FROM plan_check WHERE day < :day")
    suspend fun deleteBefore(day: String)
}
