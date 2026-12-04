package com.example.data.model

import androidx.annotation.Keep
import com.example.ui.viewmodel.ChatMessage
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

@Keep
@IgnoreExtraProperties
data class AiChatSession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val collegeId: String = "",
    val title: String = "",
    val lastMessagePreview: String = "",
    val messageCount: Int = 0,
    val messagesJson: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    companion object {
        const val MAX_TITLE_LENGTH = 200
        const val MAX_PREVIEW_LENGTH = 300
        const val MAX_MESSAGES_JSON_LENGTH = 200_000
        const val MAX_MESSAGE_COUNT = 1000
        const val DEFAULT_TITLE = "AI Tutor Conversation"

        fun sanitizeForPersistence(messages: List<ChatMessage>): List<ChatMessage> {
            return messages
                .filter { it.text.isNotBlank() && it.text != "Thinking..." }
                .takeLast(MAX_MESSAGE_COUNT)
        }

        fun serializeMessages(messages: List<ChatMessage>): String {
            val cleaned = sanitizeForPersistence(messages).toMutableList()
            if (cleaned.isEmpty()) return "[]"

            var encoded = encodeArray(cleaned)
            while (encoded.length > MAX_MESSAGES_JSON_LENGTH && cleaned.size > 1) {
                cleaned.removeAt(0)
                encoded = encodeArray(cleaned)
            }
            if (encoded.length > MAX_MESSAGES_JSON_LENGTH && cleaned.size == 1) {
                val single = cleaned[0]
                val safeText = single.text.take(MAX_MESSAGES_JSON_LENGTH / 2)
                encoded = encodeArray(listOf(single.copy(text = safeText)))
            }
            return encoded.take(MAX_MESSAGES_JSON_LENGTH)
        }

        private fun encodeArray(messages: List<ChatMessage>): String {
            val array = JSONArray()
            messages.forEach { msg ->
                val obj = JSONObject().apply {
                    put("id", msg.id.ifBlank { UUID.randomUUID().toString() })
                    put("sender", if (msg.sender == "user") "user" else "ai")
                    put("text", msg.text)
                    put("isError", msg.isError)
                    put("timestamp", msg.timestamp)
                }
                array.put(obj)
            }
            return array.toString()
        }

        fun parseMessages(jsonString: String): List<ChatMessage> {
            if (jsonString.isBlank()) return emptyList()
            return try {
                val array = JSONArray(jsonString)
                val result = mutableListOf<ChatMessage>()
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val text = obj.optString("text", "")
                    if (text.isBlank()) continue
                    val senderRaw = obj.optString("sender", "ai")
                    val sender = if (senderRaw == "user") "user" else "ai"
                    result.add(
                        ChatMessage(
                            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                            sender = sender,
                            text = text,
                            isError = obj.optBoolean("isError", false),
                            timestamp = obj.optLong("timestamp", System.currentTimeMillis())
                        )
                    )
                }
                result
            } catch (_: Exception) {
                emptyList()
            }
        }

        /**
         * Strips raw Markdown and LaTeX syntax (headings, bold/italic markers, backticks,
         * code fences, $ / $$ math delimiters, links, blockquotes) for crisp plain-text previews.
         */
        fun stripMarkdownAndLatex(raw: String): String {
            if (raw.isBlank()) return ""
            var text = raw.replace("\r\n", "\n")

            // Remove fenced code block markers while preserving inner content
            text = text.replace(Regex("```[a-zA-Z0-9_-]*\\s*"), " ")
            text = text.replace("```", " ")

            // Convert markdown images/links: ![alt](url) -> alt, [label](url) -> label
            text = text.replace(Regex("!\\[([^\\]]*)\\]\\([^)]*\\)"), "$1")
            text = text.replace(Regex("\\[([^\\]]+)\\]\\([^)]*\\)"), "$1")

            // Clean common LaTeX constructs & delimiters ($$...$$, $...$, \[...\], \(...\))
            text = text.replace(Regex("\\\\frac\\{([^}]*)\\}\\{([^}]*)\\}"), "$1/$2")
            text = text.replace(Regex("\\\\sqrt\\{([^}]*)\\}"), "sqrt($1)")
            text = text.replace(Regex("\\\\(?:text|mathrm|mathbf|mathit|textbf|textit)\\{([^}]*)\\}"), "$1")
            text = text.replace("\\[", " ").replace("\\]", " ")
            text = text.replace("\\(", " ").replace("\\)", " ")
            text = text.replace("$$", " ").replace("$", "")

            // Strip line-leading markdown headings (#), blockquotes (>), and bullets (-, *, +)
            text = text.lines().joinToString(" ") { line ->
                line.trim()
                    .replace(Regex("^#{1,6}\\s*"), "")
                    .replace(Regex("^>+\\s*"), "")
                    .replace(Regex("^[-*+]\\s+"), "")
            }

            // Strip inline markdown emphasis, strikethrough, headings, and backticks
            text = text
                .replace("`", "")
                .replace("***", "")
                .replace("**", "")
                .replace("__", "")
                .replace("~~", "")
                .replace(Regex("(?<=^|\\s)#+\\s*"), "")
                .replace(Regex("(?<=^|\\s)\\*+(?=\\S)"), "")
                .replace(Regex("(?<=\\S)\\*+(?=$|\\s|[.,;:!?])"), "")

            return text.replace(Regex("\\s+"), " ").trim()
        }

        fun deriveTitle(messages: List<ChatMessage>, existingTitle: String? = null): String {
            val preserved = existingTitle?.trim()?.takeIf { it.isNotBlank() && it != DEFAULT_TITLE }
            if (preserved != null) return stripMarkdownAndLatex(preserved).ifBlank { DEFAULT_TITLE }.take(MAX_TITLE_LENGTH)

            val firstUserPrompt = messages
                .firstOrNull { it.sender == "user" && it.text.isNotBlank() }
                ?.text
                ?.let { stripMarkdownAndLatex(it) }

            if (firstUserPrompt.isNullOrBlank()) return DEFAULT_TITLE

            return if (firstUserPrompt.length > 72) {
                firstUserPrompt.take(71).trimEnd() + "…"
            } else {
                firstUserPrompt
            }.take(MAX_TITLE_LENGTH)
        }

        fun derivePreview(messages: List<ChatMessage>): String {
            val cleaned = sanitizeForPersistence(messages)
            val target = cleaned.lastOrNull { !it.isError } ?: cleaned.lastOrNull() ?: return ""
            val compact = stripMarkdownAndLatex(target.text)
            if (compact.isBlank()) return ""
            val prefix = if (target.sender == "user") "You: " else "AI: "
            val combined = "$prefix$compact"
            return if (combined.length > 160) {
                combined.take(159).trimEnd() + "…"
            } else {
                combined
            }.take(MAX_PREVIEW_LENGTH)
        }

        fun filterSessions(sessions: List<AiChatSession>, query: String): List<AiChatSession> {
            val q = query.trim().lowercase()
            if (q.isBlank()) return sessions
            return sessions.filter { session ->
                session.title.lowercase().contains(q) ||
                    session.lastMessagePreview.lowercase().contains(q) ||
                    session.messagesJson.lowercase().contains(q)
            }
        }
    }
}
