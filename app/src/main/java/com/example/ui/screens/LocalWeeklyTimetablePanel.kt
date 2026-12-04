package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarViewWeek
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.LocalTimetableClass
import com.example.data.local.WeeklyTimetableDays
import com.example.ui.viewmodel.LocalTimetableViewModel
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalTimetableFullScreen(
    viewModel: LocalTimetableViewModel,
    onBack: () -> Unit
) {
    val selectedDayFilter by viewModel.selectedDayFilter.collectAsStateWithLifecycle()
    var showEditorDialog by remember { mutableStateOf(false) }
    var editingEntry by remember { mutableStateOf<LocalTimetableClass?>(null) }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("local_timetable_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                title = {
                    Text(
                        text = stringResource(R.string.local_timetable_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editingEntry = null
                    showEditorDialog = true
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("local_timetable_fullscreen_add_fab")
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = stringResource(R.string.local_timetable_add_class)
                )
            }
        }
    ) { innerPadding ->
        LocalWeeklyTimetablePanel(
            viewModel = viewModel,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            onRequestAddClass = {
                editingEntry = null
                showEditorDialog = true
            },
            onRequestEditClass = { entry ->
                editingEntry = entry
                showEditorDialog = true
            }
        )
    }

    if (showEditorDialog) {
        LocalTimetableClassDialog(
            initialEntry = editingEntry,
            initialDayOfWeek = editingEntry?.dayOfWeek
                ?: selectedDayFilter
                ?: WeeklyTimetableDays.MONDAY,
            onDismiss = {
                showEditorDialog = false
                editingEntry = null
            },
            onConfirm = { subject, code, day, start, end, room, instructor, notes ->
                viewModel.saveClass(
                    editingId = editingEntry?.id ?: 0L,
                    subjectName = subject,
                    courseCode = code,
                    dayOfWeek = day,
                    startTime = start,
                    endTime = end,
                    roomNumber = room,
                    instructor = instructor,
                    notes = notes
                )
                showEditorDialog = false
                editingEntry = null
            }
        )
    }
}

@Composable
fun LocalWeeklyTimetablePanel(
    viewModel: LocalTimetableViewModel,
    modifier: Modifier = Modifier,
    isSyncingToCloud: Boolean = false,
    onSyncToCloud: (() -> Unit)? = null,
    onRequestAddClass: () -> Unit,
    onRequestEditClass: (LocalTimetableClass) -> Unit
) {
    val allClasses by viewModel.allClasses.collectAsStateWithLifecycle()
    val filteredClasses by viewModel.filteredClasses.collectAsStateWithLifecycle()
    val selectedDayFilter by viewModel.selectedDayFilter.collectAsStateWithLifecycle()
    val classCountsByDay by viewModel.classCountsByDay.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val isStatusError by viewModel.isStatusError.collectAsStateWithLifecycle()

    LaunchedEffect(statusMessage, isStatusError) {
        if (statusMessage != null && !isStatusError) {
            delay(3500L)
            viewModel.clearStatusMessage()
        }
    }

    val groupedByDay = remember(filteredClasses) {
        filteredClasses.groupBy { it.dayOfWeek }
            .toSortedMap()
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Device-local Room storage indicator
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.PhoneAndroid,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.local_timetable_offline_badge),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${allClasses.size} ${if (allClasses.size == 1) "class" else "classes"}",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        if (onSyncToCloud != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = onSyncToCloud,
                    enabled = !isSyncingToCloud && allClasses.isNotEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("sync_local_timetable_to_cloud_button")
                ) {
                    if (isSyncingToCloud) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.local_timetable_syncing),
                            fontWeight = FontWeight.SemiBold
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.CloudUpload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.local_timetable_sync_to_cloud),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Local action feedback banner
        statusMessage?.let { msg ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("local_timetable_status_banner"),
                shape = RoundedCornerShape(12.dp),
                color = if (isStatusError) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.primaryContainer
                }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isStatusError) Icons.Default.ErrorOutline else Icons.Default.CalendarViewWeek,
                        contentDescription = null,
                        tint = if (isStatusError) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        },
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = if (isStatusError) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        },
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { viewModel.clearStatusMessage() },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Dismiss message",
                            tint = if (isStatusError) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Day-of-week filter bar (All Week + Mon..Sun)
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "day_filter_all") {
                FilterChip(
                    selected = selectedDayFilter == null,
                    onClick = { viewModel.selectDayFilter(null) },
                    label = {
                        Text(
                            text = "${stringResource(R.string.local_timetable_all_week)} (${allClasses.size})",
                            maxLines = 1,
                            softWrap = false
                        )
                    },
                    modifier = Modifier.testTag("local_day_filter_all")
                )
            }
            items(WeeklyTimetableDays.allDays, key = { "day_filter_$it" }) { day ->
                val count = classCountsByDay[day] ?: 0
                val shortLabel = WeeklyTimetableDays.shortName(day)
                FilterChip(
                    selected = selectedDayFilter == day,
                    onClick = { viewModel.selectDayFilter(day) },
                    label = {
                        Text(
                            text = if (count > 0) "$shortLabel ($count)" else shortLabel,
                            maxLines = 1,
                            softWrap = false
                        )
                    },
                    modifier = Modifier.testTag("local_day_filter_$day")
                )
            }
        }

        if (filteredClasses.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 28.dp, top = 24.dp, end = 28.dp, bottom = 96.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.CalendarViewWeek,
                        contentDescription = null,
                        modifier = Modifier.size(56.dp),
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = if (selectedDayFilter == null) {
                            stringResource(R.string.local_timetable_empty_title)
                        } else {
                            stringResource(
                                R.string.local_timetable_empty_day_title,
                                WeeklyTimetableDays.fullName(selectedDayFilter!!)
                            )
                        },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.local_timetable_empty_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = onRequestAddClass,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("local_timetable_empty_add_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.local_timetable_add_class))
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("local_timetable_list"),
                contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                groupedByDay.forEach { (dayOfWeek, dayClasses) ->
                    item(key = "day_header_$dayOfWeek") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = WeeklyTimetableDays.fullName(dayOfWeek),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${dayClasses.size} ${if (dayClasses.size == 1) "class" else "classes"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    items(dayClasses, key = { it.id }) { entry ->
                        LocalTimetableClassCard(
                            entry = entry,
                            onEdit = { onRequestEditClass(entry) },
                            onDelete = { viewModel.deleteClass(entry) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LocalTimetableClassCard(
    entry: LocalTimetableClass,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("local_timetable_card_${entry.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = entry.formattedTimeRange,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }

                    if (entry.courseCode.isNotBlank()) {
                        Text(
                            text = entry.courseCode,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = entry.subjectName,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (entry.roomNumber.isNotBlank() || entry.instructor.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (entry.roomNumber.isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.LocationOn,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = entry.roomNumber,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (entry.instructor.isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = entry.instructor,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (entry.notes.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = entry.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                    )
                }
            }

            IconButton(
                onClick = onEdit,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("edit_local_class_${entry.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = "Edit ${entry.subjectName}",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("delete_local_class_${entry.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Delete ${entry.subjectName}",
                    tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LocalTimetableClassDialog(
    initialEntry: LocalTimetableClass? = null,
    initialDayOfWeek: Int = WeeklyTimetableDays.MONDAY,
    onDismiss: () -> Unit,
    onConfirm: (
        subjectName: String,
        courseCode: String,
        dayOfWeek: Int,
        startTime: String,
        endTime: String,
        roomNumber: String,
        instructor: String,
        notes: String
    ) -> Unit
) {
    var subjectName by remember(initialEntry) { mutableStateOf(initialEntry?.subjectName ?: "") }
    var courseCode by remember(initialEntry) { mutableStateOf(initialEntry?.courseCode ?: "") }
    var selectedDay by remember(initialEntry, initialDayOfWeek) {
        mutableIntStateOf(initialEntry?.dayOfWeek ?: initialDayOfWeek)
    }
    var startTime by remember(initialEntry) { mutableStateOf(initialEntry?.startTime ?: "09:00 AM") }
    var endTime by remember(initialEntry) { mutableStateOf(initialEntry?.endTime ?: "10:00 AM") }
    var roomNumber by remember(initialEntry) { mutableStateOf(initialEntry?.roomNumber ?: "") }
    var instructor by remember(initialEntry) { mutableStateOf(initialEntry?.instructor ?: "") }
    var notes by remember(initialEntry) { mutableStateOf(initialEntry?.notes ?: "") }

    val isEditing = initialEntry != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isEditing) {
                    stringResource(R.string.local_timetable_edit_class)
                } else {
                    stringResource(R.string.local_timetable_add_class)
                }
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Day of Week",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    WeeklyTimetableDays.allDays.forEach { day ->
                        FilterChip(
                            selected = selectedDay == day,
                            onClick = { selectedDay = day },
                            label = { Text(WeeklyTimetableDays.shortName(day)) },
                            modifier = Modifier.testTag("dialog_local_day_$day")
                        )
                    }
                }

                OutlinedTextField(
                    value = subjectName,
                    onValueChange = { subjectName = it },
                    label = { Text("Subject Name *") },
                    placeholder = { Text("e.g. Data Structures & Algorithms") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("local_class_subject_input")
                )

                OutlinedTextField(
                    value = courseCode,
                    onValueChange = { courseCode = it },
                    label = { Text("Course Code") },
                    placeholder = { Text("e.g. CS201") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("local_class_code_input")
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = startTime,
                        onValueChange = { startTime = it },
                        label = { Text("Start Time") },
                        placeholder = { Text("09:00 AM") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("local_class_start_input")
                    )
                    OutlinedTextField(
                        value = endTime,
                        onValueChange = { endTime = it },
                        label = { Text("End Time") },
                        placeholder = { Text("10:00 AM") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("local_class_end_input")
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = roomNumber,
                        onValueChange = { roomNumber = it },
                        label = { Text("Room / Lab") },
                        placeholder = { Text("Room 304") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("local_class_room_input")
                    )
                    OutlinedTextField(
                        value = instructor,
                        onValueChange = { instructor = it },
                        label = { Text("Instructor") },
                        placeholder = { Text("Prof. Rao") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("local_class_instructor_input")
                    )
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (Optional)") },
                    placeholder = { Text("Bring lab manual or laptop") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("local_class_notes_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (subjectName.isNotBlank()) {
                        onConfirm(
                            subjectName,
                            courseCode,
                            selectedDay,
                            startTime,
                            endTime,
                            roomNumber,
                            instructor,
                            notes
                        )
                    }
                },
                enabled = subjectName.isNotBlank(),
                modifier = Modifier.testTag("local_class_save_button")
            ) {
                Text(if (isEditing) "Save Changes" else "Save Class")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
