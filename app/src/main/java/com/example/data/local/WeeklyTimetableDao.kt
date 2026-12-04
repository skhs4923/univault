package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface WeeklyTimetableDao {

    @Query("SELECT * FROM weekly_timetable_classes ORDER BY dayOfWeek ASC, startMinutes ASC, subjectName ASC")
    fun observeAllClasses(): Flow<List<LocalTimetableClass>>

    @Query("SELECT * FROM weekly_timetable_classes WHERE dayOfWeek = :dayOfWeek ORDER BY startMinutes ASC, subjectName ASC")
    fun observeClassesByDay(dayOfWeek: Int): Flow<List<LocalTimetableClass>>

    @Query("SELECT * FROM weekly_timetable_classes WHERE id = :id LIMIT 1")
    suspend fun getClassById(id: Long): LocalTimetableClass?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertClass(entry: LocalTimetableClass): Long

    @Update
    suspend fun updateClass(entry: LocalTimetableClass)

    @Query("DELETE FROM weekly_timetable_classes WHERE id = :id")
    suspend fun deleteClassById(id: Long)

    @Query("DELETE FROM weekly_timetable_classes")
    suspend fun clearAll()
}
