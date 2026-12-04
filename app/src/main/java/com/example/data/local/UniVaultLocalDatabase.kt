package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [LocalTimetableClass::class],
    version = 1,
    exportSchema = false
)
abstract class UniVaultLocalDatabase : RoomDatabase() {

    abstract fun weeklyTimetableDao(): WeeklyTimetableDao

    companion object {
        private const val DATABASE_NAME = "univault_local_timetable.db"

        @Volatile
        private var instance: UniVaultLocalDatabase? = null

        fun getInstance(context: Context): UniVaultLocalDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    UniVaultLocalDatabase::class.java,
                    DATABASE_NAME
                ).build().also { db ->
                    instance = db
                }
            }
        }
    }
}
