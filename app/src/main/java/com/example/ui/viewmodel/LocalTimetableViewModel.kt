package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.LocalTimetableClass
import com.example.data.local.WeeklyTimetableDays
import com.example.data.repository.LocalTimetableRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LocalTimetableViewModel(
    private val repository: LocalTimetableRepository
) : ViewModel() {

    private val _selectedDayFilter = MutableStateFlow<Int?>(null) // null = Full week (Mon-Sun)
    val selectedDayFilter: StateFlow<Int?> = _selectedDayFilter.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _isStatusError = MutableStateFlow(false)
    val isStatusError: StateFlow<Boolean> = _isStatusError.asStateFlow()

    val allClasses: StateFlow<List<LocalTimetableClass>> = repository.allClasses
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    val filteredClasses: StateFlow<List<LocalTimetableClass>> = combine(
        allClasses,
        selectedDayFilter
    ) { classes, dayFilter ->
        if (dayFilter == null) {
            classes
        } else {
            classes.filter { it.dayOfWeek == dayFilter }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = emptyList()
    )

    val classCountsByDay: StateFlow<Map<Int, Int>> = allClasses
        .map { classes ->
            classes.groupingBy { it.dayOfWeek }.eachCount()
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyMap()
        )

    fun selectDayFilter(dayOfWeek: Int?) {
        _selectedDayFilter.value = dayOfWeek?.coerceIn(
            WeeklyTimetableDays.MONDAY,
            WeeklyTimetableDays.SUNDAY
        )
    }

    fun saveClass(
        editingId: Long = 0L,
        subjectName: String,
        courseCode: String,
        dayOfWeek: Int,
        startTime: String,
        endTime: String,
        roomNumber: String,
        instructor: String,
        notes: String
    ) {
        viewModelScope.launch {
            try {
                repository.saveClass(
                    id = editingId,
                    subjectName = subjectName,
                    courseCode = courseCode,
                    dayOfWeek = dayOfWeek,
                    startTime = startTime,
                    endTime = endTime,
                    roomNumber = roomNumber,
                    instructor = instructor,
                    notes = notes
                )
                _isStatusError.value = false
                val dayLabel = WeeklyTimetableDays.fullName(dayOfWeek)
                _statusMessage.value = if (editingId > 0L) {
                    "Updated \"${subjectName.trim()}\" on $dayLabel."
                } else {
                    "Saved \"${subjectName.trim()}\" to $dayLabel locally."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _isStatusError.value = true
                _statusMessage.value = e.localizedMessage ?: "Failed to save class locally."
            }
        }
    }

    fun deleteClass(entry: LocalTimetableClass) {
        viewModelScope.launch {
            try {
                repository.deleteClass(entry.id)
                _isStatusError.value = false
                _statusMessage.value = "Removed \"${entry.subjectName}\" from local timetable."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _isStatusError.value = true
                _statusMessage.value = e.localizedMessage ?: "Failed to remove class."
            }
        }
    }

    fun clearAllClasses() {
        viewModelScope.launch {
            try {
                repository.clearAll()
                _isStatusError.value = false
                _statusMessage.value = "Cleared local weekly timetable."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _isStatusError.value = true
                _statusMessage.value = e.localizedMessage ?: "Failed to clear local timetable."
            }
        }
    }

    fun setStatusMessage(message: String, isError: Boolean = false) {
        _isStatusError.value = isError
        _statusMessage.value = message
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
        _isStatusError.value = false
    }
}
