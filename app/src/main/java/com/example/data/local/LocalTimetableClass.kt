package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "weekly_timetable_classes")
data class LocalTimetableClass(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val subjectName: String,
    val courseCode: String = "",
    val dayOfWeek: Int = WeeklyTimetableDays.MONDAY, // 1 = Monday .. 7 = Sunday
    val startTime: String = "09:00 AM",
    val endTime: String = "10:00 AM",
    val startMinutes: Int = 9 * 60,
    val roomNumber: String = "",
    val instructor: String = "",
    val notes: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    val dayFullName: String
        get() = WeeklyTimetableDays.fullName(dayOfWeek)

    val dayShortName: String
        get() = WeeklyTimetableDays.shortName(dayOfWeek)

    val formattedTimeRange: String
        get() {
            val start = startTime.trim()
            val end = endTime.trim()
            return when {
                start.isNotBlank() && end.isNotBlank() -> "$start – $end"
                start.isNotBlank() -> start
                end.isNotBlank() -> end
                else -> "Time TBD"
            }
        }
}

object WeeklyTimetableDays {
    const val MONDAY = 1
    const val TUESDAY = 2
    const val WEDNESDAY = 3
    const val THURSDAY = 4
    const val FRIDAY = 5
    const val SATURDAY = 6
    const val SUNDAY = 7

    val allDays: List<Int> = listOf(
        MONDAY,
        TUESDAY,
        WEDNESDAY,
        THURSDAY,
        FRIDAY,
        SATURDAY,
        SUNDAY
    )

    fun fullName(dayOfWeek: Int): String = when (dayOfWeek) {
        MONDAY -> "Monday"
        TUESDAY -> "Tuesday"
        WEDNESDAY -> "Wednesday"
        THURSDAY -> "Thursday"
        FRIDAY -> "Friday"
        SATURDAY -> "Saturday"
        SUNDAY -> "Sunday"
        else -> "Monday"
    }

    fun shortName(dayOfWeek: Int): String = when (dayOfWeek) {
        MONDAY -> "Mon"
        TUESDAY -> "Tue"
        WEDNESDAY -> "Wed"
        THURSDAY -> "Thu"
        FRIDAY -> "Fri"
        SATURDAY -> "Sat"
        SUNDAY -> "Sun"
        else -> "Mon"
    }

    fun parseDayOfWeek(raw: String): Int {
        val cleaned = raw.trim().lowercase()
        return when {
            cleaned.startsWith("mon") -> MONDAY
            cleaned.startsWith("tue") -> TUESDAY
            cleaned.startsWith("wed") -> WEDNESDAY
            cleaned.startsWith("thu") -> THURSDAY
            cleaned.startsWith("fri") -> FRIDAY
            cleaned.startsWith("sat") -> SATURDAY
            cleaned.startsWith("sun") -> SUNDAY
            else -> MONDAY
        }
    }
}
