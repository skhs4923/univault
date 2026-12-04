package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Quiz
import com.example.data.model.TestResult
import com.example.util.QuizHistoryEntry
import com.example.util.QuizHistoryFilter
import com.example.util.QuizHistoryHelper

@Composable
fun QuizHistoryScreen(
    quizzes: List<Quiz>,
    testResults: List<TestResult>,
    onBack: () -> Unit,
    onStartOrRetakeQuiz: (Quiz) -> Unit,
    onReviewResult: (TestResult) -> Unit,
    onGenerateNewQuiz: () -> Unit
) {
    BackHandler(onBack = onBack)

    var selectedFilter by remember { mutableStateOf(QuizHistoryFilter.ALL) }
    var searchQuery by remember { mutableStateOf("") }

    val overview = remember(quizzes, testResults) {
        QuizHistoryHelper.computeOverview(quizzes, testResults)
    }

    val entries = remember(quizzes, testResults, selectedFilter, searchQuery) {
        QuizHistoryHelper.buildEntries(
            quizzes = quizzes,
            results = testResults,
            filter = selectedFilter,
            searchQuery = searchQuery
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("quiz_history_screen")
    ) {
        // Screen Header with Back Navigation
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("quiz_history_back_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back to Quizzes"
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Quiz History",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${overview.generatedCount} generated • ${overview.completedAttemptsCount} completed",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = onGenerateNewQuiz,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("quiz_history_generate_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("New AI Quiz", fontSize = 11.sp)
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 14.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Overview Gradient Card
            item(key = "history_summary_card") {
                val gradientColors = listOf(
                    MaterialTheme.colorScheme.primaryContainer,
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f)
                )
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Brush.linearGradient(gradientColors))
                            .padding(16.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Generated & Completed Archive",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "Track past quiz scores, completion dates, and revisit answer reviews.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HistoryMetricPill(
                                label = "Generated",
                                value = overview.generatedCount.toString(),
                                modifier = Modifier.weight(1f)
                            )
                            HistoryMetricPill(
                                label = "Completed",
                                value = overview.completedAttemptsCount.toString(),
                                modifier = Modifier.weight(1f)
                            )
                            HistoryMetricPill(
                                label = "Avg Score",
                                value = if (overview.completedAttemptsCount > 0) "${overview.averageAccuracyPct.toInt()}%" else "—",
                                modifier = Modifier.weight(1f)
                            )
                            HistoryMetricPill(
                                label = "Best",
                                value = if (overview.completedAttemptsCount > 0) "${overview.bestAccuracyPct.toInt()}%" else "—",
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // Search & Filter Controls
            item(key = "history_filters") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search by title, subject, course, or weak topic...") },
                        leadingIcon = {
                            Icon(Icons.Default.Search, contentDescription = null)
                        },
                        trailingIcon = {
                            if (searchQuery.isNotBlank()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("quiz_history_search_input")
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QuizHistoryFilter.entries.forEach { filter ->
                            val countLabel = when (filter) {
                                QuizHistoryFilter.ALL -> overview.completedAttemptsCount + quizzes.count { q ->
                                    testResults.none { it.quizId == q.id && q.id.isNotBlank() }
                                }
                                QuizHistoryFilter.COMPLETED -> overview.completedAttemptsCount
                                QuizHistoryFilter.GENERATED -> overview.generatedCount
                            }
                            FilterChip(
                                selected = selectedFilter == filter,
                                onClick = { selectedFilter = filter },
                                label = {
                                    Text("${filter.label} ($countLabel)", fontSize = 12.sp)
                                },
                                modifier = Modifier.testTag("quiz_history_filter_${filter.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            if (entries.isEmpty()) {
                item(key = "history_empty_state") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = if (selectedFilter == QuizHistoryFilter.COMPLETED) Icons.Default.CheckCircle else Icons.Default.Quiz,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = when {
                                    searchQuery.isNotBlank() -> "No matching quizzes found"
                                    selectedFilter == QuizHistoryFilter.COMPLETED -> "No completed quizzes yet"
                                    selectedFilter == QuizHistoryFilter.GENERATED -> "No generated quizzes yet"
                                    else -> "Your quiz history is empty"
                                },
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = when {
                                    searchQuery.isNotBlank() -> "Try clearing your search or switching filters."
                                    selectedFilter == QuizHistoryFilter.COMPLETED -> "Complete any practice test to record your score, accuracy, and completion date here."
                                    else -> "Generate an AI quiz from your Vault notes or create a custom test to start building your history."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (searchQuery.isBlank()) {
                                Spacer(modifier = Modifier.height(14.dp))
                                Button(
                                    onClick = onGenerateNewQuiz,
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Generate Quiz with AI")
                                }
                            }
                        }
                    }
                }
            } else {
                items(entries, key = { it.stableKey }) { entry ->
                    when (entry) {
                        is QuizHistoryEntry.CompletedAttempt -> {
                            CompletedQuizHistoryCard(
                                entry = entry,
                                onReview = { onReviewResult(entry.result) },
                                onRetake = entry.matchingQuiz?.let { quiz -> { onStartOrRetakeQuiz(quiz) } }
                            )
                        }
                        is QuizHistoryEntry.GeneratedQuizItem -> {
                            GeneratedQuizHistoryCard(
                                entry = entry,
                                onStartOrRetake = { onStartOrRetakeQuiz(entry.quiz) },
                                onReviewLatest = entry.latestResult?.let { res -> { onReviewResult(res) } }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryMetricPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CompletedQuizHistoryCard(
    entry: QuizHistoryEntry.CompletedAttempt,
    onReview: () -> Unit,
    onRetake: (() -> Unit)?
) {
    val result = entry.result
    val accuracyInt = result.accuracy.toInt().coerceIn(0, 100)
    val scoreTone = when {
        accuracyInt >= 75 -> Color(0xFF15803D)
        accuracyInt >= 50 -> Color(0xFFB45309)
        else -> MaterialTheme.colorScheme.error
    }
    val scoreBg = when {
        accuracyInt >= 75 -> Color(0xFFDCFCE7)
        accuracyInt >= 50 -> Color(0xFFFEF3C7)
        else -> MaterialTheme.colorScheme.errorContainer
    }
    val weakTopicsList = remember(result.weakTopics) {
        result.weakTopics.split(",").map { it.trim() }.filter { it.isNotBlank() }.take(4)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("completed_quiz_history_card_${result.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xFF16A34A).copy(alpha = 0.14f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = Color(0xFF15803D),
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (entry.attemptNumber > 1) "COMPLETED • ATTEMPT #${entry.attemptNumber}" else "COMPLETED",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF15803D)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = result.quizTitle.ifBlank { "Completed Practice Quiz" },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    val courseBadge = entry.matchingQuiz?.courseCode?.takeIf { it.isNotBlank() }
                    Text(
                        text = listOfNotNull(
                            result.subject.ifBlank { "General Studies" },
                            courseBadge
                        ).joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                // Score & Accuracy Pill
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = scoreBg
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = QuizHistoryHelper.formatScorePair(result.score, result.totalMarks),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                            color = scoreTone
                        )
                        Text(
                            text = "$accuracyInt% acc",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = scoreTone
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Completion Date Row
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.CalendarToday,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Completed ${QuizHistoryHelper.formatDateTime(entry.completedAtMillis)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (result.summary.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = result.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (weakTopicsList.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    weakTopicsList.forEach { topic ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
                        ) {
                            Text(
                                text = "Focus: $topic",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onReview,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("review_history_result_btn_${result.id}"),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Assessment, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Review Answers", fontSize = 12.sp)
                }

                if (onRetake != null) {
                    OutlinedButton(
                        onClick = onRetake,
                        modifier = Modifier.testTag("retake_history_quiz_btn_${result.id}"),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Retake", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun GeneratedQuizHistoryCard(
    entry: QuizHistoryEntry.GeneratedQuizItem,
    onStartOrRetake: () -> Unit,
    onReviewLatest: (() -> Unit)?
) {
    val quiz = entry.quiz
    val hasAttempts = entry.attemptsCount > 0 && entry.latestResult != null

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("generated_quiz_history_card_${quiz.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (hasAttempts) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.tertiaryContainer
                            }
                        ) {
                            Text(
                                text = if (hasAttempts) {
                                    "GENERATED • ${entry.attemptsCount} ${if (entry.attemptsCount == 1) "ATTEMPT" else "ATTEMPTS"}"
                                } else {
                                    "GENERATED • NOT TAKEN YET"
                                },
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (hasAttempts) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onTertiaryContainer
                                },
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                        QuizVisibilityBadge(visibility = quiz.normalizedVisibility)
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = quiz.title.ifBlank { "Practice Quiz" },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${quiz.subject.ifBlank { "General Studies" }} • ${quiz.courseCode.ifBlank { "QUIZ" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (hasAttempts && entry.latestResult != null) {
                    Spacer(modifier = Modifier.width(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = QuizHistoryHelper.formatScorePair(
                                    entry.latestResult.score,
                                    entry.latestResult.totalMarks
                                ),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = "Best ${(entry.bestAccuracyPct ?: entry.latestResult.accuracy).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.CalendarToday,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Generated ${QuizHistoryHelper.formatDateTime(entry.generatedAtMillis)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (hasAttempts && entry.latestResult != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Last completed: ${QuizHistoryHelper.formatDateTime(entry.latestResult.createdAt?.toDate()?.time)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            val questionWord = if (quiz.questionsCount == 1) "question" else "questions"
            val minWord = if (quiz.durationMinutes == 1) "min" else "mins"
            Text(
                text = "${quiz.questionsCount} $questionWord • ${quiz.durationMinutes} $minWord • Marking +${quiz.positiveMarks} / -${quiz.negativeMarks}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onStartOrRetake,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("start_history_quiz_btn_${quiz.id}"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Icon(
                        imageVector = if (hasAttempts) Icons.Default.Refresh else Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (hasAttempts) "Retake Quiz" else "Start Quiz", fontSize = 12.sp)
                }

                if (onReviewLatest != null) {
                    OutlinedButton(
                        onClick = onReviewLatest,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Assessment, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Last Report", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
