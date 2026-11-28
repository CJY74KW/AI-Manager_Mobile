package com.smartnoti.assistant.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 수집한 알림 후보. 같은 알림(StatusBarNotification.key)이 갱신되면 이 행을 갱신한다.
 * 확정한 할 일(TaskItem)과는 별도 테이블에 저장해 알림 갱신이 할 일을 덮어쓰지 않게 한다.
 */
@Entity(tableName = "candidates", indices = [Index(value = ["notiKey"], unique = true)])
data class NotificationCandidate(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val notiKey: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val postedAt: Long,
    val receivedAt: Long,
    val category: Category,
    val extractedTitle: String,
    val dueAt: Long?,
    val hasTime: Boolean,
    val registered: Boolean = false,
    val taskId: Long? = null,
    val updateCount: Int = 0,
    val updatedAfterRegister: Boolean = false
)

/** 사용자가 검토 후 확정한 할 일 */
@Entity(tableName = "tasks")
data class TaskItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val category: Category,
    val dueAt: Long?,
    val hasTime: Boolean,
    val memo: String,
    val status: TaskStatus = TaskStatus.TODO,
    val sourceCandidateId: Long? = null,
    val sourceApp: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    /** 어디서 하는 일인지 (아침 브리핑에 표시). DB v2 에서 추가 */
    @ColumnInfo(defaultValue = "''") val location: String = ""
)
