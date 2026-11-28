package com.smartnoti.assistant.data

import androidx.room.TypeConverter

/** 알림/할 일 분류 */
enum class Category(val label: String) {
    SUBMIT("제출"),
    SCHEDULE("일정"),
    REQUEST("요청"),
    GENERAL("일반")
}

/** 할 일 진행 상태 */
enum class TaskStatus(val label: String) {
    TODO("확인 필요"),
    IN_PROGRESS("진행 중"),
    DONE("완료");

    fun next(): TaskStatus = when (this) {
        TODO -> IN_PROGRESS
        IN_PROGRESS -> DONE
        DONE -> TODO
    }
}

/** Room 이 enum 을 문자열 컬럼으로 저장하도록 하는 변환기 */
class Converters {
    @TypeConverter
    fun categoryToString(value: Category): String = value.name

    @TypeConverter
    fun stringToCategory(value: String): Category =
        runCatching { Category.valueOf(value) }.getOrDefault(Category.GENERAL)

    @TypeConverter
    fun statusToString(value: TaskStatus): String = value.name

    @TypeConverter
    fun stringToStatus(value: String): TaskStatus =
        runCatching { TaskStatus.valueOf(value) }.getOrDefault(TaskStatus.TODO)
}
