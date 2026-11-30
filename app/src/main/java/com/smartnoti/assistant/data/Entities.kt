package com.smartnoti.assistant.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** 할 일 */
@Entity(tableName = "tasks")
data class TaskItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val category: Category,
    val dueAt: Long?,
    val hasTime: Boolean,
    val memo: String,
    val status: TaskStatus = TaskStatus.TODO,
    val createdAt: Long,
    val updatedAt: Long,
    /** 어디서 하는 일인지 (아침 브리핑에 표시). DB v2 에서 추가 */
    @ColumnInfo(defaultValue = "''") val location: String = ""
)

/**
 * 사용자가 '오늘' 탭에서 끌어서 정한 계획 순서 한 칸. DB v4 에서 추가.
 * day = "2026-12-01", itemKey = "TASK:12" / "EVENT:345", position = 0 부터.
 */
@Entity(tableName = "plan_order", primaryKeys = ["day", "itemKey"])
data class PlanOrder(
    val day: String,
    val itemKey: String,
    val position: Int
)

/**
 * '오늘' 탭에서 캘린더 일정에 완료 체크를 한 기록. DB v5 에서 추가.
 * 캘린더 일정은 읽기 전용이라 완료 여부를 앱 DB 에 따로 둔다. 내 할 일은 tasks.status 를 쓴다.
 */
@Entity(tableName = "plan_check", primaryKeys = ["day", "itemKey"])
data class PlanCheck(
    val day: String,
    val itemKey: String
)
