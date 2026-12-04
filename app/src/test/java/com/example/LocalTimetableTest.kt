package com.example

import com.example.data.local.LocalTimetableClass
import com.example.data.local.UniVaultLocalDatabase
import com.example.data.local.WeeklyTimetableDao
import com.example.data.local.WeeklyTimetableDays
import com.example.data.repository.LocalTimetableRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LocalTimetableTest {

    private lateinit var fakeDao: InMemoryWeeklyTimetableDao
    private lateinit var repository: LocalTimetableRepository

    @Before
    fun setup() {
        fakeDao = InMemoryWeeklyTimetableDao()
        repository = LocalTimetableRepository(fakeDao)
    }

    @Test
    fun roomGeneratedDatabaseImplementationExists() {
        val implClass = Class.forName("${UniVaultLocalDatabase::class.java.name}_Impl")
        assertNotNull(implClass)
    }

    @Test
    fun saveAndObserveClassesAreSortedByDayAndStartTime() = runTest {
        repository.saveClass(
            subjectName = "Operating Systems",
            courseCode = "cs301",
            dayOfWeek = WeeklyTimetableDays.WEDNESDAY,
            startTime = "02:00 PM",
            endTime = "03:30 PM",
            roomNumber = "Room 204",
            instructor = "Prof. Iyer",
            notes = "Lab session"
        )
        repository.saveClass(
            subjectName = "Calculus II",
            courseCode = "MATH102",
            dayOfWeek = WeeklyTimetableDays.MONDAY,
            startTime = "11:00 AM",
            endTime = "12:00 PM"
        )
        repository.saveClass(
            subjectName = "Data Structures",
            courseCode = "CS201",
            dayOfWeek = WeeklyTimetableDays.MONDAY,
            startTime = "09:00 AM",
            endTime = "10:00 AM",
            roomNumber = "Hall A"
        )

        val all = repository.allClasses.first()
        assertEquals(3, all.size)
        assertEquals("Data Structures", all[0].subjectName)
        assertEquals(WeeklyTimetableDays.MONDAY, all[0].dayOfWeek)
        assertEquals(9 * 60, all[0].startMinutes)
        assertEquals("09:00 AM – 10:00 AM", all[0].formattedTimeRange)

        assertEquals("Calculus II", all[1].subjectName)
        assertEquals(11 * 60, all[1].startMinutes)

        assertEquals("Operating Systems", all[2].subjectName)
        assertEquals("CS301", all[2].courseCode)
        assertEquals(14 * 60, all[2].startMinutes)

        val mondayOnly = repository.observeClassesByDay(WeeklyTimetableDays.MONDAY).first()
        assertEquals(2, mondayOnly.size)
        assertEquals(listOf("Data Structures", "Calculus II"), mondayOnly.map { it.subjectName })
    }

    @Test
    fun updateAndDeleteLocalClassPersistsCorrectly() = runTest {
        val insertedId = repository.saveClass(
            subjectName = "Physics",
            courseCode = "PHY101",
            dayOfWeek = WeeklyTimetableDays.TUESDAY,
            startTime = "10:00 AM",
            endTime = "11:00 AM",
            roomNumber = "Lab 1"
        )
        assertTrue(insertedId > 0L)

        val updatedId = repository.saveClass(
            id = insertedId,
            subjectName = "Applied Physics",
            courseCode = "phy102",
            dayOfWeek = WeeklyTimetableDays.THURSDAY,
            startTime = "08:30 AM",
            endTime = "09:30 AM",
            roomNumber = "Lab 3",
            instructor = "Dr. Sen",
            notes = "Updated slot"
        )
        assertEquals(insertedId, updatedId)

        val fetched = repository.getClassById(insertedId)
        assertEquals("Applied Physics", fetched?.subjectName)
        assertEquals("PHY102", fetched?.courseCode)
        assertEquals(WeeklyTimetableDays.THURSDAY, fetched?.dayOfWeek)
        assertEquals(8 * 60 + 30, fetched?.startMinutes)
        assertEquals("Lab 3", fetched?.roomNumber)
        assertEquals("Dr. Sen", fetched?.instructor)

        repository.deleteClass(insertedId)
        assertNull(repository.getClassById(insertedId))
        assertTrue(repository.allClasses.first().isEmpty())
    }

    @Test
    fun weekdayHelpersNormalizeAndFormatAllSevenDays() {
        assertEquals(7, WeeklyTimetableDays.allDays.size)
        assertEquals("Monday", WeeklyTimetableDays.fullName(WeeklyTimetableDays.MONDAY))
        assertEquals("Sun", WeeklyTimetableDays.shortName(WeeklyTimetableDays.SUNDAY))
        assertEquals(WeeklyTimetableDays.THURSDAY, WeeklyTimetableDays.parseDayOfWeek("Thu"))
        assertEquals(WeeklyTimetableDays.FRIDAY, WeeklyTimetableDays.parseDayOfWeek("friday"))
    }

    @Test
    fun mapLocalClassToFirestoreScheduleItemAndDeduplicationSignature() {
        val local = LocalTimetableClass(
            id = 7L,
            subjectName = "Computer Networks",
            courseCode = "cs401",
            dayOfWeek = WeeklyTimetableDays.THURSDAY,
            startTime = "02:00 PM",
            endTime = "03:30 PM",
            startMinutes = 14 * 60,
            roomNumber = "Block B-12",
            instructor = "Dr. Verma",
            notes = "Bring Wireshark laptop"
        )

        val mapped = com.example.ui.viewmodel.ScheduleViewModel.mapLocalClassToScheduleItem(local)
        assertEquals("Computer Networks", mapped.title)
        assertEquals("CS401", mapped.courseCode)
        assertEquals("Thursday", mapped.dayOfWeek)
        assertEquals("02:00 PM - 03:30 PM", mapped.timeSlot)
        assertEquals("CLASS", mapped.type)
        assertEquals(
            "Room: Block B-12 • Instructor: Dr. Verma • Bring Wireshark laptop",
            mapped.syllabusNotes
        )

        val sigA = com.example.ui.viewmodel.ScheduleViewModel.buildClassSyncSignature(
            "  Computer   Networks ",
            "Thu",
            "2:00 PM - 3:30 PM"
        )
        val sigB = com.example.ui.viewmodel.ScheduleViewModel.buildClassSyncSignature(
            mapped.title,
            mapped.dayOfWeek,
            mapped.timeSlot
        )
        assertEquals(sigA, sigB)
    }

    private class InMemoryWeeklyTimetableDao : WeeklyTimetableDao {
        private val items = MutableStateFlow<List<LocalTimetableClass>>(emptyList())
        private var nextId = 1L

        override fun observeAllClasses(): Flow<List<LocalTimetableClass>> =
            items.map { list ->
                list.sortedWith(
                    compareBy<LocalTimetableClass>(
                        { it.dayOfWeek },
                        { it.startMinutes },
                        { it.subjectName }
                    )
                )
            }

        override fun observeClassesByDay(dayOfWeek: Int): Flow<List<LocalTimetableClass>> =
            observeAllClasses().map { list -> list.filter { it.dayOfWeek == dayOfWeek } }

        override suspend fun getClassById(id: Long): LocalTimetableClass? =
            items.value.firstOrNull { it.id == id }

        override suspend fun insertClass(entry: LocalTimetableClass): Long {
            val assignedId = if (entry.id > 0L) entry.id else nextId++
            val saved = entry.copy(id = assignedId)
            items.value = items.value.filterNot { it.id == assignedId } + saved
            return assignedId
        }

        override suspend fun updateClass(entry: LocalTimetableClass) {
            items.value = items.value.map { if (it.id == entry.id) entry else it }
        }

        override suspend fun deleteClassById(id: Long) {
            items.value = items.value.filterNot { it.id == id }
        }

        override suspend fun clearAll() {
            items.value = emptyList()
        }
    }
}
