package com.example.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.DiscussionMessage
import com.example.data.repository.DiscussionRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONArray

@OptIn(ExperimentalCoroutinesApi::class)
class DiscussionViewModel(
    private val repository: DiscussionRepository,
    appContext: Context? = null,
    private val collegeId: String = "",
    private val collegeOwnerId: String = "",
    private val currentUserId: String = ""
) : ViewModel() {

    val isCollegeOwner: Boolean
        get() = canManageCustomChannels(currentUserId, collegeOwnerId)

    private val prefs = appContext?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val customKey = "custom_channels_${collegeId.ifBlank { "default" }}"
    private val hiddenKey = "hidden_channels_${collegeId.ifBlank { "default" }}"

    private val _selectedChannel = MutableStateFlow(DEFAULT_PRIMARY_CHANNEL)
    val selectedChannel: StateFlow<String> = _selectedChannel.asStateFlow()

    private val _isSending = MutableStateFlow(false)
    val isSending: StateFlow<Boolean> = _isSending.asStateFlow()

    private val _isManagingChannel = MutableStateFlow(false)
    val isManagingChannel: StateFlow<Boolean> = _isManagingChannel.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    private val _customChannels = MutableStateFlow<List<String>>(loadSavedList(customKey))
    private val _hiddenChannels = MutableStateFlow<Set<String>>(loadSavedList(hiddenKey).map { it.lowercase() }.toSet())

    val recentCollegeMessages: StateFlow<List<DiscussionMessage>> = repository.observeRecentMessages(limit = 100)
        .catch { error ->
            if (error is CancellationException) throw error
            emit(emptyList())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    val channels: StateFlow<List<String>> = combine(
        _customChannels,
        _hiddenChannels,
        recentCollegeMessages
    ) { custom, hidden, recent ->
        buildVisibleChannels(
            customChannels = custom,
            hiddenChannelKeys = hidden,
            discoveredChannels = recent.map { it.channel }
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = buildVisibleChannels(
            customChannels = _customChannels.value,
            hiddenChannelKeys = _hiddenChannels.value,
            discoveredChannels = emptyList()
        )
    )

    val messages: StateFlow<List<DiscussionMessage>> = _selectedChannel
        .flatMapLatest { channel ->
            repository.observeMessages(channel).catch { error ->
                if (error is CancellationException) throw error
                _actionMessage.value = "Could not load channel messages."
                emit(emptyList())
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    fun selectChannel(channel: String) {
        _selectedChannel.value = channel
    }

    fun clearActionMessage() {
        _actionMessage.value = null
    }

    fun createCustomChannel(rawName: String, onSuccess: (String) -> Unit = {}) {
        val normalized = normalizeChannelName(rawName)
        if (normalized.isBlank()) {
            _actionMessage.value = "Enter a valid channel name (letters, numbers, hyphens)."
            return
        }

        val existing = channels.value.firstOrNull { it.equals(normalized, ignoreCase = true) }
        if (existing != null) {
            _selectedChannel.value = existing
            _actionMessage.value = "Channel #$existing already exists — switched to it."
            onSuccess(existing)
            return
        }

        val updatedCustom = (_customChannels.value + normalized).distinctBy { it.lowercase() }
        val updatedHidden = _hiddenChannels.value - normalized.lowercase()
        _customChannels.value = updatedCustom
        _hiddenChannels.value = updatedHidden
        saveList(customKey, updatedCustom)
        saveList(hiddenKey, updatedHidden.toList())
        _selectedChannel.value = normalized
        _actionMessage.value = "Created channel #$normalized."
        onSuccess(normalized)
    }

    fun renameCustomChannel(oldChannel: String, rawNewName: String, onSuccess: (String) -> Unit = {}) {
        if (isProtectedChannel(oldChannel)) {
            _actionMessage.value = DiscussionRepository.PROTECTED_CHANNEL_ERROR
            return
        }
        if (!isCollegeOwner) {
            _actionMessage.value = DiscussionRepository.OWNER_ONLY_CHANNEL_ERROR
            return
        }
        val normalizedNew = normalizeChannelName(rawNewName)
        if (normalizedNew.isBlank()) {
            _actionMessage.value = "Enter a valid new channel name."
            return
        }
        if (normalizedNew.equals(oldChannel, ignoreCase = true)) {
            _actionMessage.value = "Channel name is unchanged."
            return
        }
        if (isProtectedChannel(normalizedNew) ||
            channels.value.any { it.equals(normalizedNew, ignoreCase = true) }
        ) {
            _actionMessage.value = "A channel named #$normalizedNew already exists."
            return
        }

        viewModelScope.launch {
            _isManagingChannel.value = true
            try {
                repository.migrateUserMessagesChannel(oldChannel, normalizedNew)
                    .onSuccess { migrated ->
                        val updatedCustom = _customChannels.value
                            .filterNot { it.equals(oldChannel, ignoreCase = true) } + normalizedNew
                        val updatedHidden = (_hiddenChannels.value + oldChannel.lowercase()) - normalizedNew.lowercase()

                        _customChannels.value = updatedCustom.distinctBy { it.lowercase() }
                        _hiddenChannels.value = updatedHidden
                        saveList(customKey, _customChannels.value)
                        saveList(hiddenKey, updatedHidden.toList())

                        if (_selectedChannel.value.equals(oldChannel, ignoreCase = true)) {
                            _selectedChannel.value = normalizedNew
                        }

                        _actionMessage.value = if (migrated > 0) {
                            val msgWord = if (migrated == 1) "message" else "messages"
                            "Renamed #$oldChannel to #$normalizedNew ($migrated $msgWord moved)."
                        } else {
                            "Renamed #$oldChannel to #$normalizedNew."
                        }
                        onSuccess(normalizedNew)
                    }
                    .onFailure { err ->
                        _actionMessage.value = err.message ?: DiscussionRepository.OWNER_ONLY_CHANNEL_ERROR
                    }
            } finally {
                _isManagingChannel.value = false
            }
        }
    }

    fun deleteCustomChannel(
        channelName: String,
        deleteMyMessages: Boolean = false,
        onSuccess: () -> Unit = {}
    ) {
        if (isProtectedChannel(channelName)) {
            _actionMessage.value = DiscussionRepository.PROTECTED_CHANNEL_ERROR
            return
        }
        if (!isCollegeOwner) {
            _actionMessage.value = DiscussionRepository.OWNER_ONLY_CHANNEL_ERROR
            return
        }

        viewModelScope.launch {
            _isManagingChannel.value = true
            try {
                val messageDeletionResult = if (deleteMyMessages) {
                    repository.deleteUserMessagesInChannel(channelName)
                } else {
                    Result.success(0)
                }

                messageDeletionResult
                    .onSuccess { deleted ->
                        val updatedCustom = _customChannels.value.filterNot { it.equals(channelName, ignoreCase = true) }
                        val updatedHidden = _hiddenChannels.value + channelName.lowercase()

                        _customChannels.value = updatedCustom
                        _hiddenChannels.value = updatedHidden
                        saveList(customKey, updatedCustom)
                        saveList(hiddenKey, updatedHidden.toList())

                        if (_selectedChannel.value.equals(channelName, ignoreCase = true)) {
                            _selectedChannel.value = DEFAULT_PRIMARY_CHANNEL
                        }

                        _actionMessage.value = if (deleteMyMessages && deleted > 0) {
                            val msgWord = if (deleted == 1) "message" else "messages"
                            "Deleted #$channelName and removed $deleted $msgWord."
                        } else {
                            "Deleted custom channel #$channelName."
                        }
                        onSuccess()
                    }
                    .onFailure { err ->
                        _actionMessage.value = err.message ?: DiscussionRepository.OWNER_ONLY_CHANNEL_ERROR
                    }
            } finally {
                _isManagingChannel.value = false
            }
        }
    }

    fun sendMessage(text: String) {
        if (text.isBlank() || _isSending.value) return
        viewModelScope.launch {
            _isSending.value = true
            try {
                repository.sendMessage(_selectedChannel.value, text)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _actionMessage.value = e.message ?: "Failed to send message."
            } finally {
                _isSending.value = false
            }
        }
    }

    fun editMessage(messageId: String, newText: String, onSuccess: () -> Unit = {}) {
        val trimmed = newText.trim()
        if (messageId.isBlank() || trimmed.isBlank()) return
        viewModelScope.launch {
            repository.editMessage(messageId, trimmed)
                .onSuccess {
                    _actionMessage.value = "Message updated."
                    onSuccess()
                }
                .onFailure { err ->
                    _actionMessage.value = err.message ?: "Could not edit message."
                }
        }
    }

    fun deleteMessage(messageId: String, onSuccess: () -> Unit = {}) {
        if (messageId.isBlank()) return
        viewModelScope.launch {
            repository.deleteMessage(messageId)
                .onSuccess {
                    _actionMessage.value = "Message deleted."
                    onSuccess()
                }
                .onFailure { err ->
                    _actionMessage.value = err.message ?: "Could not delete message."
                }
        }
    }

    private fun loadSavedList(key: String): List<String> {
        val raw = prefs?.getString(key, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val value = arr.optString(i).trim()
                    if (value.isNotBlank()) add(value)
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveList(key: String, values: List<String>) {
        val editor = prefs?.edit() ?: return
        val arr = JSONArray()
        values.forEach { arr.put(it) }
        editor.putString(key, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "univault_discuss_channels"
        const val DEFAULT_PRIMARY_CHANNEL = "General"
        const val MAX_CHANNEL_NAME_LENGTH = 40

        val PROTECTED_DEFAULT_CHANNELS: List<String> = listOf(
            "General",
            "exam-prep",
            "notes-exchange"
        )

        private val PROTECTED_KEYS: Set<String> = PROTECTED_DEFAULT_CHANNELS
            .map { it.lowercase() }
            .toSet()

        fun isProtectedChannel(channelName: String): Boolean {
            val normalizedKey = channelName.trim().removePrefix("#").lowercase()
            return normalizedKey in PROTECTED_KEYS
        }

        fun canManageCustomChannels(currentUserId: String, collegeOwnerId: String): Boolean {
            val cleanUid = currentUserId.trim()
            val cleanOwnerId = collegeOwnerId.trim()
            return cleanUid.isNotBlank() && cleanOwnerId.isNotBlank() && cleanUid == cleanOwnerId
        }

        fun canRenameOrDeleteChannel(
            channelName: String,
            currentUserId: String,
            collegeOwnerId: String
        ): Boolean {
            return !isProtectedChannel(channelName) && canManageCustomChannels(currentUserId, collegeOwnerId)
        }

        fun normalizeChannelName(raw: String): String {
            val stripped = raw.trim().removePrefix("#").trim()
            if (stripped.isBlank()) return ""
            return stripped
                .replace(Regex("\\s+"), "-")
                .replace(Regex("[^a-zA-Z0-9_-]"), "")
                .replace(Regex("-{2,}"), "-")
                .trim('-', '_')
                .take(MAX_CHANNEL_NAME_LENGTH)
        }

        fun buildVisibleChannels(
            customChannels: List<String>,
            hiddenChannelKeys: Set<String>,
            discoveredChannels: List<String>
        ): List<String> {
            val result = mutableListOf<String>()
            val seenLower = mutableSetOf<String>()

            fun addIfNew(name: String) {
                val trimmed = name.trim().removePrefix("#")
                if (trimmed.isBlank()) return
                val key = trimmed.lowercase()
                if (seenLower.add(key)) {
                    result.add(trimmed)
                }
            }

            PROTECTED_DEFAULT_CHANNELS.forEach { addIfNew(it) }
            customChannels.forEach { ch ->
                if (!isProtectedChannel(ch)) addIfNew(ch)
            }
            discoveredChannels.forEach { ch ->
                val clean = ch.trim().removePrefix("#")
                if (clean.isNotBlank() &&
                    !isProtectedChannel(clean) &&
                    clean.lowercase() !in hiddenChannelKeys
                ) {
                    addIfNew(clean)
                }
            }
            return result
        }
    }
}
