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
import com.google.firebase.firestore.DocumentSnapshot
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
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

    // --- Paginated Public Rooms (Live top-20 + cursor-loaded older pages) ---
    private var publicCursor: DocumentSnapshot? = null
    private val _olderPublicRooms = MutableStateFlow<List<ChatRoom>>(emptyList())
    private val _hasMorePublicRooms = MutableStateFlow(false)
    val hasMorePublicRooms: StateFlow<Boolean> = _hasMorePublicRooms.asStateFlow()
    private val _isLoadingMorePublic = MutableStateFlow(false)
    val isLoadingMorePublic: StateFlow<Boolean> = _isLoadingMorePublic.asStateFlow()

    val publicRoomsState: StateFlow<UiState<List<ChatRoom>>> =
        combine(
            repository.observePublicRoomsPage(currentUserId)
                .onEach { page ->
                    if (_olderPublicRooms.value.isEmpty()) {
                        publicCursor = page.lastCursor
                        _hasMorePublicRooms.value = page.hasMore
                    }
                },
            _olderPublicRooms,
        ) { livePage, older ->
            val liveIds = livePage.items.mapTo(HashSet()) { it.id }
            livePage.items + older.filter { it.id !in liveIds }
        }
            .toUiStateFlow(TAG, "Failed to load lounge rooms.")

    // --- Paginated Created Rooms (Live top-20 + cursor-loaded older pages) ---
    private var createdCursor: DocumentSnapshot? = null
    private val _olderCreatedRooms = MutableStateFlow<List<ChatRoom>>(emptyList())
    private val _hasMoreCreatedRooms = MutableStateFlow(false)
    val hasMoreCreatedRooms: StateFlow<Boolean> = _hasMoreCreatedRooms.asStateFlow()
    private val _isLoadingMoreCreated = MutableStateFlow(false)
    val isLoadingMoreCreated: StateFlow<Boolean> = _isLoadingMoreCreated.asStateFlow()

    val createdRoomsState: StateFlow<UiState<List<ChatRoom>>> =
        combine(
            repository.observeCreatedRoomsPage(currentUserId)
                .onEach { page ->
                    if (_olderCreatedRooms.value.isEmpty()) {
                        createdCursor = page.lastCursor
                        _hasMoreCreatedRooms.value = page.hasMore
                    }
                },
            _olderCreatedRooms,
        ) { livePage, older ->
            val liveIds = livePage.items.mapTo(HashSet()) { it.id }
            livePage.items + older.filter { it.id !in liveIds }
        }
            .toUiStateFlow(TAG, "Failed to load rooms you created.")

    val roomHistoryState: StateFlow<UiState<List<RoomHistory>>> =
        repository.observeRoomHistory(currentUserId)
            .toUiStateFlow(TAG, "Failed to load room history.")

    // Single shared blocked-alias stream reused by both ProfileScreen and ChatRoomScreen
    val blockedAliasesState: StateFlow<UiState<List<BlockedAlias>>> =
        repository.observeBlockedAliases(currentUserId)
            .toUiStateFlow(TAG, "Failed to load blocked aliases.")

    val blockedIds: StateFlow<Set<String>> = blockedAliasesState
        .map { state ->
            (state as? UiState.Success)?.data?.mapTo(HashSet()) { it.blockedUserId } ?: emptySet()
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = emptySet(),
        )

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

    fun loadMorePublicRooms() {
        val cursor = publicCursor ?: return
        if (_isLoadingMorePublic.value) return
        viewModelScope.launch {
            _isLoadingMorePublic.value = true
            repository.loadMorePublicRooms(cursor)
                .onSuccess { page ->
                    val existingIds = _olderPublicRooms.value.mapTo(HashSet()) { it.id }
                    _olderPublicRooms.value = _olderPublicRooms.value + page.items.filter { it.id !in existingIds }
                    publicCursor = page.lastCursor
                    _hasMorePublicRooms.value = page.hasMore
                }
                .onFailure { err ->
                    _events.tryEmit(err.localizedMessage ?: "Couldn't load more rooms.")
                }
            _isLoadingMorePublic.value = false
        }
    }

    fun loadMoreCreatedRooms() {
        val cursor = createdCursor ?: return
        if (_isLoadingMoreCreated.value) return
        viewModelScope.launch {
            _isLoadingMoreCreated.value = true
            repository.loadMoreCreatedRooms(cursor)
                .onSuccess { page ->
                    val existingIds = _olderCreatedRooms.value.mapTo(HashSet()) { it.id }
                    _olderCreatedRooms.value = _olderCreatedRooms.value + page.items.filter { it.id !in existingIds }
                    createdCursor = page.lastCursor
                    _hasMoreCreatedRooms.value = page.hasMore
                }
                .onFailure { err ->
                    _events.tryEmit(err.localizedMessage ?: "Couldn't load more rooms.")
                }
            _isLoadingMoreCreated.value = false
        }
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
        val knownIds = (roomHistoryState.value as? UiState.Success)?.data
            ?.mapTo(HashSet()) { it.roomId } ?: emptySet()
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.joinRoomByCode(code, knownIds)
            _isBusy.value = false
            result.onSuccess { room ->
                onFound(room)
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Couldn't join room with that code.")
            }
        }
    }

    fun recordVisit(room: ChatRoom) {
        val alreadyInHistory = (roomHistoryState.value as? UiState.Success)?.data
            ?.any { it.roomId == room.id } == true
        viewModelScope.launch {
            repository.recordRoomHistory(room, alreadyInHistory = alreadyInHistory)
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
