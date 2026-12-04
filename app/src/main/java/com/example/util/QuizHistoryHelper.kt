package com.example.util

import com.example.data.model.Quiz
import com.example.data.model.TestResult
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

enum class QuizHistoryFilter(val label: String) {
    ALL("All"),
    COMPLETED("Completed"),
    GENERATED("Generated")
}

data class QuizHistoryOverview(
    val generatedCount: Int = 0,
    val completedAttemptsCount: Int = 0,
    val averageAccuracyPct: Double = 0.0,
    val bestAccuracyPct: Double = 0.0
)

sealed class QuizHistoryEntry {
    abstract val stableKey: String
    abstract val sortTimestampMillis: Long

    data class CompletedAttempt(
        val result: TestResult,
        val matchingQuiz: Quiz?,
        val completedAtMillis: Long?,
        val attemptNumber: Int
    ) : QuizHistoryEntry() {
        override val stableKey: String = "completed_${result.id.ifBlank { "${result.quizId}_$attemptNumber" }}"
        override val sortTimestampMillis: Long = completedAtMillis ?: Long.MAX_VALUE
    }

    data class GeneratedQuizItem(
        val quiz: Quiz,
        val generatedAtMillis: Long?,
        val latestResult: TestResult?,
        val bestAccuracyPct: Double?,
        val attemptsCount: Int
    ) : QuizHistoryEntry() {
        override val stableKey: String = "generated_${quiz.id.ifBlank { quiz.title }}"
        override val sortTimestampMillis: Long = generatedAtMillis ?: Long.MAX_VALUE
    }
}

object QuizHistoryHelper {

    fun computeOverview(
        quizzes: List<Quiz>,
        results: List<TestResult>
    ): QuizHistoryOverview {
        val avg = if (results.isEmpty()) 0.0 else results.map { it.accuracy }.average()
        val best = results.maxOfOrNull { it.accuracy } ?: 0.0
        return QuizHistoryOverview(
            generatedCount = quizzes.size,
            completedAttemptsCount = results.size,
            averageAccuracyPct = avg,
            bestAccuracyPct = best
        )
    }

    fun buildEntries(
        quizzes: List<Quiz>,
        results: List<TestResult>,
        filter: QuizHistoryFilter,
        searchQuery: String = ""
    ): List<QuizHistoryEntry> {
        val quizById = quizzes.filter { it.id.isNotBlank() }.associateBy { it.id }

        // Group results by quizId (or normalized title fallback) to assign chronological attempt numbers
        val attemptNumbersByResultId = mutableMapOf<String, Int>()
        results
            .groupBy { it.quizId.ifBlank { it.quizTitle.trim().lowercase(Locale.US) } }
            .values
            .forEach { group ->
                val chronological = group.sortedBy { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }
                chronological.forEachIndexed { idx, res ->
                    val key = res.id.ifBlank { "${res.quizId}_${res.quizTitle}_$idx" }
                    attemptNumbersByResultId[key] = idx + 1
                }
            }

        val completedEntries = results.mapIndexed { idx, result ->
            val key = result.id.ifBlank { "${result.quizId}_${result.quizTitle}_$idx" }
            val matchingQuiz = quizById[result.quizId]
                ?: quizzes.firstOrNull { it.title.equals(result.quizTitle, ignoreCase = true) }
            QuizHistoryEntry.CompletedAttempt(
                result = result,
                matchingQuiz = matchingQuiz,
                completedAtMillis = result.createdAt?.toDate()?.time,
                attemptNumber = attemptNumbersByResultId[key] ?: 1
            )
        }

        val resultsByQuizId = results.filter { it.quizId.isNotBlank() }.groupBy { it.quizId }
        val resultsByTitle = results.groupBy { it.quizTitle.trim().lowercase(Locale.US) }

        val generatedEntries = quizzes.map { quiz ->
            val matchedResults = (resultsByQuizId[quiz.id].orEmpty() +
                resultsByTitle[quiz.title.trim().lowercase(Locale.US)].orEmpty())
                .distinctBy { it.id.ifBlank { "${it.quizTitle}_${it.score}_${it.createdAt?.seconds}" } }
                .sortedByDescending { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }

            QuizHistoryEntry.GeneratedQuizItem(
                quiz = quiz,
                generatedAtMillis = quiz.createdAt?.toDate()?.time,
                latestResult = matchedResults.firstOrNull(),
                bestAccuracyPct = matchedResults.maxOfOrNull { it.accuracy },
                attemptsCount = matchedResults.size
            )
        }

        val baseList: List<QuizHistoryEntry> = when (filter) {
            QuizHistoryFilter.COMPLETED -> {
                completedEntries.sortedByDescending { it.sortTimestampMillis }
            }
            QuizHistoryFilter.GENERATED -> {
                generatedEntries.sortedByDescending { it.sortTimestampMillis }
            }
            QuizHistoryFilter.ALL -> {
                // Show all completed attempts + all generated quizzes that haven't been attempted yet
                val pendingGenerated = generatedEntries.filter { it.attemptsCount == 0 }
                (completedEntries + pendingGenerated).sortedByDescending { it.sortTimestampMillis }
            }
        }

        val q = searchQuery.trim().lowercase(Locale.US)
        if (q.isBlank()) return baseList

        return baseList.filter { entry ->
            when (entry) {
                is QuizHistoryEntry.CompletedAttempt -> {
                    entry.result.quizTitle.lowercase(Locale.US).contains(q) ||
                        entry.result.subject.lowercase(Locale.US).contains(q) ||
                        entry.result.weakTopics.lowercase(Locale.US).contains(q) ||
                        (entry.matchingQuiz?.courseCode?.lowercase(Locale.US)?.contains(q) == true)
                }
                is QuizHistoryEntry.GeneratedQuizItem -> {
                    entry.quiz.title.lowercase(Locale.US).contains(q) ||
                        entry.quiz.subject.lowercase(Locale.US).contains(q) ||
                        entry.quiz.courseCode.lowercase(Locale.US).contains(q)
                }
            }
        }
    }

    fun formatScoreNumber(value: Double): String {
        val roundedInt = value.toInt()
        return if (abs(value - roundedInt.toDouble()) < 0.005) {
            roundedInt.toString()
        } else {
            String.format(Locale.US, "%.1f", value)
        }
    }

    fun formatScorePair(score: Double, totalMarks: Double): String {
        return "${formatScoreNumber(score)} / ${formatScoreNumber(totalMarks)}"
    }

    fun formatDateTime(timestampMillis: Long?): String {
        if (timestampMillis == null || timestampMillis <= 0L) return "Just now"
        val formatter = SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.US)
        return formatter.format(Date(timestampMillis))
    }
}
