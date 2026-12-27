package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AliasChatRepository
import com.example.data.AliasProfile
import com.example.data.BlockedAlias
import com.example.data.ChatMessage
import com.example.data.ChatRoom
import com.example.data.UiState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ChatRoomViewModel(
    private val repository: AliasChatRepository,
    val currentUserId: String,
    val roomId: String,
) : ViewModel() {

    val roomState: StateFlow<UiState<ChatRoom?>> = repository.observeRoom(currentUserId, roomId)
        .map<ChatRoom?, UiState<ChatRoom?>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Failed to observe room", rootError)
            emit(UiState.Error(rootError.localizedMessage ?: "Failed to load room details."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading,
        )

    val messagesState: StateFlow<UiState<List<ChatMessage>>> =
        repository.observeMessages(currentUserId, roomId)
            .map<List<ChatMessage>, UiState<List<ChatMessage>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Failed to observe messages", rootError)
                emit(UiState.Error(rootError.localizedMessage ?: "Failed to load messages."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading,
            )

    val blockedIds: StateFlow<Set<String>> =
        repository.observeBlockedAliases(currentUserId)
            .map<List<BlockedAlias>, Set<String>> { list -> list.map { it.blockedUserId }.toSet() }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(emptySet())
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = emptySet(),
            )

    private val _replyTarget = MutableStateFlow<ChatMessage?>(null)
    val replyTarget: StateFlow<ChatMessage?> = _replyTarget.asStateFlow()

    private val _isSending = MutableStateFlow(false)
    val isSending: StateFlow<Boolean> = _isSending.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()

    fun setReplyTarget(message: ChatMessage?) {
        _replyTarget.value = message
    }

    fun sendMessage(profile: AliasProfile, text: String, onSent: () -> Unit = {}) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val reply = _replyTarget.value
        viewModelScope.launch {
            _isSending.value = true
            val result = repository.sendMessage(roomId, profile, trimmed, reply)
            _isSending.value = false
            result.onSuccess {
                _replyTarget.value = null
                onSent()
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Message failed to send.")
            }
        }
    }

    fun deleteMessage(message: ChatMessage) {
        viewModelScope.launch {
            repository.deleteMessage(roomId, message.id)
                .onSuccess { _events.tryEmit("Message deleted.") }
                .onFailure { err -> _events.tryEmit(err.localizedMessage ?: "Couldn't delete message.") }
        }
    }

    fun blockAlias(message: ChatMessage) {
        viewModelScope.launch {
            repository.blockAlias(message.senderId, message.senderNickname)
                .onSuccess { _events.tryEmit("Blocked ${message.senderNickname}.") }
                .onFailure { err -> _events.tryEmit(err.localizedMessage ?: "Couldn't block alias.") }
        }
    }

    fun reportMessage(message: ChatMessage, reason: String, details: String) {
        viewModelScope.launch {
            repository.reportMessage(roomId, message, reason, details)
                .onSuccess { _events.tryEmit("Report submitted. Thank you for keeping rooms safe.") }
                .onFailure { err -> _events.tryEmit(err.localizedMessage ?: "Couldn't submit report.") }
        }
    }

    fun deleteRoom(room: ChatRoom, onDeleted: () -> Unit) {
        viewModelScope.launch {
            repository.deleteRoom(room)
                .onSuccess {
                    _events.tryEmit("Room deleted.")
                    onDeleted()
                }
                .onFailure { err -> _events.tryEmit(err.localizedMessage ?: "Couldn't delete room.") }
        }
    }

    private companion object {
        const val TAG = "ChatRoomVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
