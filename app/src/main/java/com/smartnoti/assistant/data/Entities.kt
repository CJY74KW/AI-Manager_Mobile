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
