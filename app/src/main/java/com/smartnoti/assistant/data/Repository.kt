package com.smartnoti.assistant.data

import android.content.Context

/** 화면과 브리핑이 공통으로 사용하는 데이터 접근 계층 */
class Repository private constructor(context: Context) {
    private val db = AppDatabase.get(context)
    val tasks: TaskDao = db.taskDao()
    val planOrder: PlanOrderDao = db.planOrderDao()
    val planCheck: PlanCheckDao = db.planCheckDao()

    suspend fun deleteTask(task: TaskItem) = tasks.delete(task)

    companion object {
        @Volatile
        private var instance: Repository? = null

        fun get(context: Context): Repository =
            instance ?: synchronized(this) {
                instance ?: Repository(context.applicationContext).also { instance = it }
            }
    }
}
