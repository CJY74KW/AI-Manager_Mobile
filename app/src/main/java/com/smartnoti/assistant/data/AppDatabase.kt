package com.smartnoti.assistant.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** 기기 내부 SQLite 데이터베이스 (Room) */
@Database(entities = [TaskItem::class, PlanOrder::class, PlanCheck::class], version = 5, exportSchema = false)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao
    abstract fun planOrderDao(): PlanOrderDao
    abstract fun planCheckDao(): PlanCheckDao

    companion object {
        /** v2: 할 일에 장소(location) 추가. 기존 데이터는 그대로 두고 빈 값으로 채운다 */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN location TEXT NOT NULL DEFAULT ''")
            }
        }

        /**
         * v3: 알림 수집 기능 제거. 알림 후보 테이블과 할 일의 출처(알림) 칸을 지운다.
         * SQLite 는 칸을 바로 지울 수 없어 새 표를 만들어 옮긴 뒤 이름을 바꾼다. 저장한 할 일은 그대로 남는다.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS `candidates`")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `tasks_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`title` TEXT NOT NULL, `category` TEXT NOT NULL, `dueAt` INTEGER, `hasTime` INTEGER NOT NULL, " +
                        "`memo` TEXT NOT NULL, `status` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, `location` TEXT NOT NULL DEFAULT '')"
                )
                db.execSQL(
                    "INSERT INTO `tasks_new` (id, title, category, dueAt, hasTime, memo, status, createdAt, updatedAt, location) " +
                        "SELECT id, title, category, dueAt, hasTime, memo, status, createdAt, updatedAt, location FROM `tasks`"
                )
                db.execSQL("DROP TABLE `tasks`")
                db.execSQL("ALTER TABLE `tasks_new` RENAME TO `tasks`")
            }
        }

        /** v4: '오늘' 탭에서 끌어서 바꾼 계획 순서를 저장하는 표. 할 일 데이터는 건드리지 않는다 */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `plan_order` (`day` TEXT NOT NULL, `itemKey` TEXT NOT NULL, " +
                        "`position` INTEGER NOT NULL, PRIMARY KEY(`day`, `itemKey`))"
                )
            }
        }

        /** v5: '오늘' 탭에서 캘린더 일정에 한 완료 체크를 저장하는 표 */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `plan_check` (`day` TEXT NOT NULL, `itemKey` TEXT NOT NULL, " +
                        "PRIMARY KEY(`day`, `itemKey`))"
                )
            }
        }

        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "smart_noti.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5).build().also { instance = it }
            }
    }
}
