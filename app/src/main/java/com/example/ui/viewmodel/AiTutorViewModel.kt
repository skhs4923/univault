package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.AiChatSession
import com.example.data.model.StudentAnswerRecord
import com.example.data.repository.AiChatHistoryRepository
import com.example.data.repository.AiTutorRepository
import com.example.util.WorkspaceAnalysisSnapshot
import com.example.util.WorkspaceContextBuilder
import com.example.util.WorkspaceFocusMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val sender: String = "user", // "user" or "ai"
    val text: String = "",
    val isError: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

sealed interface AiTaskState {
    data object Idle : AiTaskState
    data object Loading : AiTaskState
    data class Success(val text: String) : AiTaskState
    data class Error(val message: String) : AiTaskState
}

class AiTutorViewModel(
    private val aiRepository: AiTutorRepository,
    private val chatHistoryRepository: AiChatHistoryRepository? = null
) : ViewModel() {

    private fun welcomeMessage() = ChatMessage(
        sender = "ai",
        text = "Hello! I am your UniVault Academic AI Tutor. I can see your Vault notes & files, Calendar schedule, Progress metrics, Quizzes, Flashcards, and Campus Discussions. Ask me anything about your courses or open 'Workspace Insights' for a full 360° audit!"
    )

    private val _messages = MutableStateFlow<List<ChatMessage>>(listOf(welcomeMessage()))
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _isStreaming = MutableStateFlow(false)
    val isStreaming: StateFlow<Boolean> = _isStreaming.asStateFlow()

    private val _activeSessionId = MutableStateFlow<String?>(null)
    val activeSessionId: StateFlow<String?> = _activeSessionId.asStateFlow()

    private val _activeSessionTitle = MutableStateFlow<String?>(null)
    val activeSessionTitle: StateFlow<String?> = _activeSessionTitle.asStateFlow()

    private val _isViewingHistory = MutableStateFlow(false)
    val isViewingHistory: StateFlow<Boolean> = _isViewingHistory.asStateFlow()

    private val _isSavingSession = MutableStateFlow(false)
    val isSavingSession: StateFlow<Boolean> = _isSavingSession.asStateFlow()

    private val _historyNotice = MutableStateFlow<String?>(null)
    val historyNotice: StateFlow<String?> = _historyNotice.asStateFlow()

    val chatHistory: StateFlow<List<AiChatSession>> =
        chatHistoryRepository
            ?.observeSessions()
            ?.catch { error ->
                if (error is CancellationException) throw error
                _historyNotice.value = "Unable to sync AI chat history right now."
                emit(emptyList())
            }
            ?.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = emptyList()
            )
            ?: MutableStateFlow<List<AiChatSession>>(emptyList()).asStateFlow()

    private val _assignmentFeedback = MutableStateFlow<AiTaskState>(AiTaskState.Idle)
    val assignmentFeedback: StateFlow<AiTaskState> = _assignmentFeedback.asStateFlow()

    private val _mistakeExplanation = MutableStateFlow<AiTaskState>(AiTaskState.Idle)
    val mistakeExplanation: StateFlow<AiTaskState> = _mistakeExplanation.asStateFlow()

    private val _workspaceSnapshot = MutableStateFlow(WorkspaceAnalysisSnapshot())
    val workspaceSnapshot: StateFlow<WorkspaceAnalysisSnapshot> = _workspaceSnapshot.asStateFlow()

    private val _useWorkspaceContext = MutableStateFlow(true)
    val useWorkspaceContext: StateFlow<Boolean> = _useWorkspaceContext.asStateFlow()

    private val _workspaceAnalysis = MutableStateFlow<AiTaskState>(AiTaskState.Idle)
    val workspaceAnalysis: StateFlow<AiTaskState> = _workspaceAnalysis.asStateFlow()

    fun updateWorkspaceSnapshot(snapshot: WorkspaceAnalysisSnapshot) {
        _workspaceSnapshot.value = snapshot
    }

    fun setUseWorkspaceContext(enabled: Boolean) {
        _useWorkspaceContext.value = enabled
    }

    fun openHistory() {
        _isViewingHistory.value = true
    }

    fun closeHistory() {
        _isViewingHistory.value = false
    }

    fun clearHistoryNotice() {
        _historyNotice.value = null
    }

    fun openSession(session: AiChatSession) {
        if (_isStreaming.value) return
        val restored = AiChatSession.parseMessages(session.messagesJson)
        _messages.value = listOf(welcomeMessage()) + restored
        _activeSessionId.value = session.id.ifBlank { null }
        _activeSessionTitle.value = session.title.ifBlank { AiChatSession.DEFAULT_TITLE }
        _isViewingHistory.value = false
    }

    fun startNewChat() {
        if (_isStreaming.value) return
        _activeSessionId.value = null
        _activeSessionTitle.value = null
        _messages.value = listOf(welcomeMessage())
        _isViewingHistory.value = false
    }

    fun deleteSession(sessionId: String) {
        if (sessionId.isBlank()) return
        val repo = chatHistoryRepository ?: return
        viewModelScope.launch {
            val result = repo.deleteSession(sessionId)
            result.onSuccess {
                if (_activeSessionId.value == sessionId) {
                    _activeSessionId.value = null
                    _activeSessionTitle.value = null
                    _messages.value = listOf(welcomeMessage())
                }
                _historyNotice.value = "Chat deleted from history."
            }.onFailure {
                _historyNotice.value = "Could not delete chat right now. Please try again."
            }
        }
    }

    fun sendMessage(userText: String) {
        val trimmed = userText.trim()
        if (trimmed.isBlank() || _isStreaming.value) return

        val priorHistory = _messages.value
            .drop(1) // omit static greeting
            .filter { !it.isError && it.text.isNotBlank() && it.text != "Thinking..." }
            .map { it.sender to it.text }

        val contextBlock = if (_useWorkspaceContext.value) {
            WorkspaceContextBuilder.buildContextPrompt(_workspaceSnapshot.value)
        } else {
            ""
        }

        val userMsg = ChatMessage(sender = "user", text = trimmed)
        val initialAiMsg = ChatMessage(sender = "ai", text = "Thinking...")
        val aiMsgId = initialAiMsg.id

        _messages.value = _messages.value + userMsg + initialAiMsg
        _isStreaming.value = true

        viewModelScope.launch {
            var shouldPersist = false
            try {
                aiRepository.streamChatResponse(
                    prompt = trimmed,
                    history = priorHistory,
                    workspaceContext = contextBlock
                ).collect { streamedContent ->
                    if (streamedContent.isNotBlank()) {
                        _messages.value = _messages.value.map { msg ->
                            if (msg.id == aiMsgId) msg.copy(text = streamedContent, isError = false) else msg
                        }
                    }
                }
                shouldPersist = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val friendlyError = e.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "AI Tutor could not respond right now. Please try again."
                _messages.value = _messages.value.map { msg ->
                    if (msg.id == aiMsgId) {
                        msg.copy(
                            text = "Could not complete response: $friendlyError",
                            isError = true
                        )
                    } else {
                        msg
                    }
                }
                shouldPersist = true
            } finally {
                _isStreaming.value = false
            }

            if (shouldPersist) {
                persistCurrentConversation()
            }
        }
    }

    private suspend fun persistCurrentConversation() {
        val repo = chatHistoryRepository ?: return
        val conversationMessages = AiChatSession.sanitizeForPersistence(_messages.value.drop(1))
        if (conversationMessages.none { it.sender == "user" }) return

        val title = AiChatSession.deriveTitle(conversationMessages, _activeSessionTitle.value)
        val preview = AiChatSession.derivePreview(conversationMessages)
        val serialized = AiChatSession.serializeMessages(conversationMessages)
        val existingId = _activeSessionId.value

        _isSavingSession.value = true
        try {
            if (existingId.isNullOrBlank()) {
                val newSession = AiChatSession(
                    title = title,
                    lastMessagePreview = preview,
                    messageCount = conversationMessages.size,
                    messagesJson = serialized
                )
                repo.createSession(newSession)
                    .onSuccess { createdId ->
                        _activeSessionId.value = createdId
                        _activeSessionTitle.value = title
                    }
                    .onFailure {
                        _historyNotice.value = "Could not save this chat to history."
                    }
            } else {
                val updatedSession = AiChatSession(
                    id = existingId,
                    title = title,
                    lastMessagePreview = preview,
                    messageCount = conversationMessages.size,
                    messagesJson = serialized
                )
                repo.updateSession(updatedSession)
                    .onSuccess {
                        _activeSessionTitle.value = title
                    }
                    .onFailure {
                        _historyNotice.value = "Could not update saved chat history."
                    }
            }
        } finally {
            _isSavingSession.value = false
        }
    }

    fun analyzeWorkspace(
        focusMode: WorkspaceFocusMode = WorkspaceFocusMode.FULL_AUDIT,
        includeVault: Boolean = true,
        includeCalendar: Boolean = true,
        includeProgress: Boolean = true,
        includeDiscuss: Boolean = true,
        includeQuizzes: Boolean = true,
        customGoal: String = ""
    ) {
        if (!includeVault && !includeCalendar && !includeProgress && !includeDiscuss && !includeQuizzes) {
            _workspaceAnalysis.value = AiTaskState.Error("Select at least one workspace data source to analyze.")
            return
        }

        val contextPrompt = WorkspaceContextBuilder.buildContextPrompt(
            snapshot = _workspaceSnapshot.value,
            includeVault = includeVault,
            includeCalendar = includeCalendar,
            includeProgress = includeProgress,
            includeDiscuss = includeDiscuss,
            includeQuizzes = includeQuizzes
        )

        _workspaceAnalysis.value = AiTaskState.Loading
        viewModelScope.launch {
            try {
                val report = aiRepository.analyzeWorkspaceData(
                    workspaceContext = contextPrompt,
                    focusModeLabel = focusMode.label,
                    focusInstruction = focusMode.description,
                    customGoal = customGoal
                )
                _workspaceAnalysis.value = AiTaskState.Success(report)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _workspaceAnalysis.value = AiTaskState.Error(
                    e.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: "Workspace analysis failed. Please try again."
                )
            }
        }
    }

    fun clearWorkspaceAnalysis() {
        _workspaceAnalysis.value = AiTaskState.Idle
    }

    fun clearChat() {
        startNewChat()
    }

    fun submitAssignmentForReview(title: String, course: String, content: String) {
        if (content.isBlank()) return
        _assignmentFeedback.value = AiTaskState.Loading
        viewModelScope.launch {
            try {
                val feedback = aiRepository.reviewAssignment(title, course, content)
                _assignmentFeedback.value = AiTaskState.Success(feedback)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _assignmentFeedback.value = AiTaskState.Error(e.localizedMessage ?: "Review failed")
            }
        }
    }

    fun explainMistake(subject: String, record: StudentAnswerRecord) {
        _mistakeExplanation.value = AiTaskState.Loading
        viewModelScope.launch {
            try {
                val selectedText = "Option index ${record.selectedIndex + 1}"
                val correctText = "Option index ${record.correctIndex + 1}"
                val explanation = aiRepository.explainMistake(
                    subject = subject,
                    question = record.questionText,
                    studentAnswer = selectedText,
                    correctAnswer = correctText,
                    givenExplanation = record.explanation
                )
                _mistakeExplanation.value = AiTaskState.Success(explanation)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _mistakeExplanation.value = AiTaskState.Error(e.localizedMessage ?: "Could not explain mistake")
            }
        }
    }

    fun clearAssignmentFeedback() {
        _assignmentFeedback.value = AiTaskState.Idle
    }

    fun clearMistakeExplanation() {
        _mistakeExplanation.value = AiTaskState.Idle
    }
}
