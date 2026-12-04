package com.example.data.repository

import android.content.Context
import com.example.data.local.LocalTimetableClass
import com.example.data.local.UniVaultLocalDatabase
import com.example.data.local.WeeklyTimetableDao
import com.example.data.local.WeeklyTimetableDays
import com.example.util.TimetableScheduleHelper
import kotlinx.coroutines.flow.Flow

class LocalTimetableRepository(
    private val dao: WeeklyTimetableDao
) {
    constructor(context: Context) : this(
        UniVaultLocalDatabase.getInstance(context).weeklyTimetableDao()
    )

    val allClasses: Flow<List<LocalTimetableClass>> = dao.observeAllClasses()

    fun observeClassesByDay(dayOfWeek: Int): Flow<List<LocalTimetableClass>> {
        val safeDay = dayOfWeek.coerceIn(WeeklyTimetableDays.MONDAY, WeeklyTimetableDays.SUNDAY)
        return dao.observeClassesByDay(safeDay)
    }

    suspend fun getClassById(id: Long): LocalTimetableClass? = dao.getClassById(id)

    suspend fun saveClass(
        id: Long = 0L,
        subjectName: String,
        courseCode: String = "",
        dayOfWeek: Int,
        startTime: String,
        endTime: String = "",
        roomNumber: String = "",
        instructor: String = "",
        notes: String = ""
    ): Long {
        val cleanSubject = subjectName.trim().take(120)
        require(cleanSubject.isNotBlank()) { "Subject name cannot be empty." }

        val safeDay = dayOfWeek.coerceIn(WeeklyTimetableDays.MONDAY, WeeklyTimetableDays.SUNDAY)
        val cleanStart = startTime.trim().ifBlank { "09:00 AM" }.take(30)
        val cleanEnd = endTime.trim().take(30)
        val combinedRange = if (cleanEnd.isNotBlank()) "$cleanStart - $cleanEnd" else cleanStart
        val (computedStartMinutes, _) = TimetableScheduleHelper.parseTimeRangeMinutes(combinedRange)

        val now = System.currentTimeMillis()
        val existing = if (id > 0L) dao.getClassById(id) else null

        val entry = LocalTimetableClass(
            id = existing?.id ?: 0L,
            subjectName = cleanSubject,
            courseCode = courseCode.trim().uppercase().take(32),
            dayOfWeek = safeDay,
            startTime = cleanStart,
            endTime = cleanEnd,
            startMinutes = computedStartMinutes.coerceIn(0, 23 * 60 + 59),
            roomNumber = roomNumber.trim().take(60),
            instructor = instructor.trim().take(80),
            notes = notes.trim().take(500),
            createdAtMillis = existing?.createdAtMillis ?: now,
            updatedAtMillis = now
        )

        return if (existing != null) {
            dao.updateClass(entry)
            existing.id
        } else {
            dao.insertClass(entry)
        }
    }

    suspend fun deleteClass(id: Long) {
        dao.deleteClassById(id)
    }

    suspend fun clearAll() {
        dao.clearAll()
    }
}
