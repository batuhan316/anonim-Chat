package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AliasChatRepository
import com.example.data.AliasProfile
import com.example.data.BlockedAlias
import com.example.data.ChatRoom
import com.example.data.RoomHistory
import com.example.data.UiState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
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

class AliasChatViewModel(
    private val repository: AliasChatRepository,
    val currentUserId: String,
) : ViewModel() {

    private fun <T> Flow<T>.toUiStateFlow(tag: String, errorFallback: String): StateFlow<UiState<T>> =
        map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(tag, errorFallback, rootError)
                emit(UiState.Error(rootError.localizedMessage ?: errorFallback))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading,
            )

    val profileState: StateFlow<UiState<AliasProfile?>> =
        repository.observeProfile(currentUserId)
            .toUiStateFlow(TAG, "Failed to load your alias profile.")

    val publicRoomsState: StateFlow<UiState<List<ChatRoom>>> =
        repository.observePublicRooms(currentUserId)
            .toUiStateFlow(TAG, "Failed to load lounge rooms.")

    val createdRoomsState: StateFlow<UiState<List<ChatRoom>>> =
        repository.observeCreatedRooms(currentUserId)
            .toUiStateFlow(TAG, "Failed to load rooms you created.")

    val roomHistoryState: StateFlow<UiState<List<RoomHistory>>> =
        repository.observeRoomHistory(currentUserId)
            .toUiStateFlow(TAG, "Failed to load room history.")

    val blockedAliasesState: StateFlow<UiState<List<BlockedAlias>>> =
        repository.observeBlockedAliases(currentUserId)
            .toUiStateFlow(TAG, "Failed to load blocked aliases.")

    private val _selectedCategory = MutableStateFlow("All")
    val selectedCategory: StateFlow<String> = _selectedCategory.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()

    fun setSelectedCategory(category: String) {
        _selectedCategory.value = category
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun saveProfile(
        nickname: String,
        avatarKey: String,
        avatarColor: String,
        bio: String,
        isExisting: Boolean,
        onComplete: () -> Unit = {},
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.saveProfile(nickname, avatarKey, avatarColor, bio, isExisting)
            _isBusy.value = false
            result.onSuccess {
                if (isExisting) _events.tryEmit("Alias updated.")
                onComplete()
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Couldn't save your alias.")
            }
        }
    }

    fun createRoom(
        profile: AliasProfile,
        title: String,
        description: String,
        category: String,
        privateRoom: Boolean,
        onCreated: (ChatRoom) -> Unit,
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.createRoom(profile, title, description, category, privateRoom)
            _isBusy.value = false
            result.onSuccess { room ->
                onCreated(room)
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Couldn't create room.")
            }
        }
    }

    fun joinRoomByCode(code: String, onFound: (ChatRoom) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.findRoomByCode(code)
            _isBusy.value = false
            result.onSuccess { room ->
                repository.recordRoomHistory(room)
                onFound(room)
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Couldn't join room with that code.")
            }
        }
    }

    fun recordVisit(room: ChatRoom) {
        viewModelScope.launch {
            repository.recordRoomHistory(room)
        }
    }

    fun removeFromHistory(roomId: String) {
        viewModelScope.launch {
            repository.removeRoomHistory(roomId)
                .onSuccess { _events.tryEmit("Removed from My Rooms.") }
                .onFailure { err -> _events.tryEmit(err.localizedMessage ?: "Failed to remove room.") }
        }
    }

    fun deleteRoom(room: ChatRoom, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteRoom(room)
                .onSuccess {
                    _events.tryEmit("Room deleted.")
                    onDeleted()
                }
                .onFailure { err -> _events.tryEmit(err.localizedMessage ?: "Failed to delete room.") }
        }
    }

    fun unblockAlias(blockedUserId: String) {
        viewModelScope.launch {
            repository.unblockAlias(blockedUserId)
                .onSuccess { _events.tryEmit("Alias unblocked.") }
                .onFailure { err -> _events.tryEmit(err.localizedMessage ?: "Failed to unblock alias.") }
        }
    }

    private companion object {
        const val TAG = "AliasChatVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
