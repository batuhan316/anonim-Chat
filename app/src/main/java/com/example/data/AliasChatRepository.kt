package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

data class PageResult<T>(
    val items: List<T>,
    val lastCursor: DocumentSnapshot?,
    val hasMore: Boolean,
)

class AliasChatRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val estimate = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun <T> Flow<T>.logStreamErrors(uid: String, operationType: OperationType, path: String): Flow<T> =
        catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val exceptionToLog = firestoreError ?: (error as? Exception)
            if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                handleFirestoreError(exceptionToLog, operationType, path)
            }
            throw error
        }

    // --- Alias Profile (Zero PII, Strictly Owner-Only) ---

    fun observeProfile(userId: String): Flow<AliasProfile?> = flow {
        val path = "profiles/$userId"
        emitAll(
            db.collection("profiles").document(userId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) snapshot.toObject(AliasProfile::class.java, estimate) else null
                }
                .logStreamErrors(userId, OperationType.GET, path)
        )
    }

    suspend fun saveProfile(
        nickname: String,
        avatarKey: String,
        avatarColor: String,
        bio: String,
        isExisting: Boolean,
    ): Result<Unit> {
        var path = "profiles/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val cleanNickname = nickname.trim()
            val cleanBio = bio.trim()
            require(cleanNickname.length in ValidationBounds.NICKNAME_MIN..ValidationBounds.NICKNAME_MAX) {
                "Nickname must be between ${ValidationBounds.NICKNAME_MIN} and ${ValidationBounds.NICKNAME_MAX} characters."
            }
            require(cleanBio.length <= ValidationBounds.BIO_MAX) {
                "Bio must be at most ${ValidationBounds.BIO_MAX} characters."
            }
            require(Regex("^#[0-9A-Fa-f]{6}$").matches(avatarColor)) {
                "Invalid badge color selected."
            }

            val docRef = db.collection("profiles").document(uid)
            path = docRef.path
            if (isExisting) {
                docRef.update(
                    mapOf(
                        "nickname" to cleanNickname,
                        "avatarKey" to avatarKey,
                        "avatarColor" to avatarColor,
                        "bio" to cleanBio,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                val payload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "nickname" to cleanNickname,
                    "avatarKey" to avatarKey,
                    "avatarColor" to avatarColor,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (cleanBio.isNotEmpty()) {
                    payload["bio"] = cleanBio
                }
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (isExisting) OperationType.UPDATE else OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    // --- Rooms (Ordered + Cursor-Paginated) ---

    fun observePublicRoomsPage(userId: String, pageSize: Long = ROOMS_PAGE_SIZE): Flow<PageResult<ChatRoom>> = flow {
        val path = "rooms"
        emitAll(
            db.collection("rooms")
                .whereEqualTo("privateRoom", false)
                .orderBy("lastActivityAt", Query.Direction.DESCENDING)
                .limit(pageSize)
                .snapshots()
                .map { snapshot ->
                    val items = snapshot.toObjects(ChatRoom::class.java, estimate)
                    PageResult(
                        items = items,
                        lastCursor = snapshot.documents.lastOrNull(),
                        hasMore = snapshot.documents.size >= pageSize,
                    )
                }
                .logStreamErrors(userId, OperationType.LIST, path)
        )
    }

    suspend fun loadMorePublicRooms(
        afterCursor: DocumentSnapshot,
        pageSize: Long = ROOMS_PAGE_SIZE,
    ): Result<PageResult<ChatRoom>> {
        val path = "rooms"
        return try {
            requireUserId()
            val snapshot = db.collection("rooms")
                .whereEqualTo("privateRoom", false)
                .orderBy("lastActivityAt", Query.Direction.DESCENDING)
                .startAfter(afterCursor)
                .limit(pageSize)
                .get()
                .await()
            Result.success(
                PageResult(
                    items = snapshot.toObjects(ChatRoom::class.java, estimate),
                    lastCursor = snapshot.documents.lastOrNull(),
                    hasMore = snapshot.documents.size >= pageSize,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    fun observeCreatedRoomsPage(userId: String, pageSize: Long = ROOMS_PAGE_SIZE): Flow<PageResult<ChatRoom>> = flow {
        val path = "rooms"
        emitAll(
            db.collection("rooms")
                .whereEqualTo("creatorId", userId)
                .orderBy("lastActivityAt", Query.Direction.DESCENDING)
                .limit(pageSize)
                .snapshots()
                .map { snapshot ->
                    PageResult(
                        items = snapshot.toObjects(ChatRoom::class.java, estimate),
                        lastCursor = snapshot.documents.lastOrNull(),
                        hasMore = snapshot.documents.size >= pageSize,
                    )
                }
                .logStreamErrors(userId, OperationType.LIST, path)
        )
    }

    suspend fun loadMoreCreatedRooms(
        afterCursor: DocumentSnapshot,
        pageSize: Long = ROOMS_PAGE_SIZE,
    ): Result<PageResult<ChatRoom>> {
        val path = "rooms"
        return try {
            val uid = requireUserId()
            val snapshot = db.collection("rooms")
                .whereEqualTo("creatorId", uid)
                .orderBy("lastActivityAt", Query.Direction.DESCENDING)
                .startAfter(afterCursor)
                .limit(pageSize)
                .get()
                .await()
            Result.success(
                PageResult(
                    items = snapshot.toObjects(ChatRoom::class.java, estimate),
                    lastCursor = snapshot.documents.lastOrNull(),
                    hasMore = snapshot.documents.size >= pageSize,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    fun observeRoom(userId: String, roomId: String): Flow<ChatRoom?> = flow {
        val path = "rooms/$roomId"
        emitAll(
            db.collection("rooms").document(roomId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) snapshot.toObject(ChatRoom::class.java, estimate) else null
                }
                .logStreamErrors(userId, OperationType.GET, path)
        )
    }

    /**
     * Atomically creates room, invite code lookup, creator membership, and room_history in ONE batch.
     */
    suspend fun createRoom(
        profile: AliasProfile,
        title: String,
        description: String,
        category: String,
        privateRoom: Boolean,
    ): Result<ChatRoom> {
        var path = "rooms"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim()
            val cleanDesc = description.trim()
            require(cleanTitle.length in ValidationBounds.ROOM_TITLE_MIN..ValidationBounds.ROOM_TITLE_MAX) {
                "Room title must be ${ValidationBounds.ROOM_TITLE_MIN}-${ValidationBounds.ROOM_TITLE_MAX} characters."
            }
            require(cleanDesc.length <= ValidationBounds.ROOM_DESC_MAX) {
                "Description must be under ${ValidationBounds.ROOM_DESC_MAX} characters."
            }
            val safeCategory = RoomCategory.fromLabel(category).label
            val roomCode = NicknameGenerator.generateRoomCode()

            val roomRef = db.collection("rooms").document()
            val codeRef = db.collection("room_codes").document(roomCode)
            val memberRef = roomRef.collection("members").document(uid)
            val historyRef = db.collection("users").document(uid).collection("room_history").document(roomRef.id)
            path = roomRef.path

            val roomPayload = mutableMapOf<String, Any>(
                "creatorId" to uid,
                "creatorNickname" to profile.nickname.take(ValidationBounds.NICKNAME_MAX),
                "title" to cleanTitle,
                "category" to safeCategory,
                "roomCode" to roomCode,
                "privateRoom" to privateRoom,
                "messageCount" to 0L,
                "lastActivityAt" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (cleanDesc.isNotEmpty()) {
                roomPayload["description"] = cleanDesc
            }

            val codePayload = mapOf(
                "roomId" to roomRef.id,
                "creatorId" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
            )

            val memberPayload = mapOf(
                "userId" to uid,
                "roomId" to roomRef.id,
                "joinCode" to roomCode,
                "joinedAt" to FieldValue.serverTimestamp(),
            )

            val historyPayload = mapOf(
                "roomId" to roomRef.id,
                "roomTitle" to cleanTitle,
                "roomCategory" to safeCategory,
                "roomCode" to roomCode,
                "privateRoom" to privateRoom,
                "joinedAt" to FieldValue.serverTimestamp(),
                "lastVisitedAt" to FieldValue.serverTimestamp(),
            )

            val batch = db.batch()
            batch.set(roomRef, roomPayload)
            batch.set(codeRef, codePayload)
            batch.set(memberRef, memberPayload)
            batch.set(historyRef, historyPayload)
            batch.commit().await()

            Result.success(
                ChatRoom(
                    id = roomRef.id,
                    creatorId = uid,
                    creatorNickname = profile.nickname,
                    title = cleanTitle,
                    description = cleanDesc,
                    category = safeCategory,
                    roomCode = roomCode,
                    privateRoom = privateRoom,
                    messageCount = 0L,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    /**
     * Resolves room by invite code, records membership BEFORE reading private room doc,
     * and atomically updates room_history in the same flow.
     */
    suspend fun joinRoomByCode(rawCode: String, knownHistoryRoomIds: Set<String>): Result<ChatRoom> {
        val code = rawCode.trim().uppercase()
        var path = "room_codes/$code"
        return try {
            val uid = requireUserId()
            require(Regex("^[A-Z0-9]{6}$").matches(code)) {
                "Enter a valid 6-character room code."
            }
            val codeDoc = db.collection("room_codes").document(code).get().await()
            if (!codeDoc.exists()) {
                return Result.failure(IllegalArgumentException("No room found with code $code."))
            }
            val roomId = codeDoc.getString("roomId")
                ?: return Result.failure(IllegalStateException("Invalid room code record."))

            // Register membership so private room get() and message create() rules authorize this user
            val memberRef = db.collection("rooms").document(roomId).collection("members").document(uid)
            path = memberRef.path
            val memberDoc = memberRef.get().await()
            if (!memberDoc.exists()) {
                memberRef.set(
                    mapOf(
                        "userId" to uid,
                        "roomId" to roomId,
                        "joinCode" to code,
                        "joinedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }

            path = "rooms/$roomId"
            val roomDoc = db.collection("rooms").document(roomId).get().await()
            val room = roomDoc.toObject(ChatRoom::class.java, estimate)
                ?: return Result.failure(IllegalArgumentException("That room is no longer available."))

            recordRoomHistory(room, alreadyInHistory = room.id in knownHistoryRoomIds)
            Result.success(room)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    /**
     * Atomically deletes room, invite code lookup, creator membership, and creator's history bookmark.
     */
    suspend fun deleteRoom(room: ChatRoom): Result<Unit> {
        val path = "rooms/${room.id}"
        return try {
            val uid = requireUserId()
            check(room.creatorId == uid) { "Only the creator can delete this room." }
            val batch = db.batch()
            val roomRef = db.collection("rooms").document(room.id)
            batch.delete(roomRef)
            if (room.roomCode.length == ValidationBounds.ROOM_CODE_LENGTH) {
                batch.delete(db.collection("room_codes").document(room.roomCode))
            }
            batch.delete(roomRef.collection("members").document(uid))
            batch.delete(db.collection("users").document(uid).collection("room_history").document(room.id))
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Messages (Newest Page Live + Cursor-Paginated Older History) ---

    fun observeLatestMessagesPage(
        userId: String,
        roomId: String,
        pageSize: Long = MESSAGES_PAGE_SIZE,
    ): Flow<PageResult<ChatMessage>> = flow {
        val path = "rooms/$roomId/messages"
        emitAll(
            db.collection("rooms").document(roomId)
                .collection("messages")
                .whereEqualTo("roomId", roomId)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(pageSize)
                .snapshots()
                .map { snapshot ->
                    // Reverse so UI renders chronologically (oldest -> newest)
                    val chronological = snapshot.toObjects(ChatMessage::class.java, estimate).reversed()
                    PageResult(
                        items = chronological,
                        lastCursor = snapshot.documents.lastOrNull(), // Oldest doc in this descending page
                        hasMore = snapshot.documents.size >= pageSize,
                    )
                }
                .logStreamErrors(userId, OperationType.LIST, path)
        )
    }

    suspend fun loadEarlierMessages(
        roomId: String,
        beforeCursor: DocumentSnapshot,
        pageSize: Long = MESSAGES_PAGE_SIZE,
    ): Result<PageResult<ChatMessage>> {
        val path = "rooms/$roomId/messages"
        return try {
            requireUserId()
            val snapshot = db.collection("rooms").document(roomId)
                .collection("messages")
                .whereEqualTo("roomId", roomId)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .startAfter(beforeCursor)
                .limit(pageSize)
                .get()
                .await()
            val chronological = snapshot.toObjects(ChatMessage::class.java, estimate).reversed()
            Result.success(
                PageResult(
                    items = chronological,
                    lastCursor = snapshot.documents.lastOrNull(),
                    hasMore = snapshot.documents.size >= pageSize,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun sendMessage(
        roomId: String,
        profile: AliasProfile,
        text: String,
        replyTo: ChatMessage? = null,
    ): Result<Unit> {
        var path = "rooms/$roomId/messages"
        return try {
            val uid = requireUserId()
            val cleanText = text.trim()
            require(cleanText.length in ValidationBounds.MESSAGE_MIN..ValidationBounds.MESSAGE_MAX) {
                "Message must be between 1 and ${ValidationBounds.MESSAGE_MAX} characters."
            }
            val msgRef = db.collection("rooms").document(roomId).collection("messages").document()
            val roomRef = db.collection("rooms").document(roomId)
            path = msgRef.path

            val msgPayload = mutableMapOf<String, Any>(
                "roomId" to roomId,
                "senderId" to uid,
                "senderNickname" to profile.nickname.take(ValidationBounds.NICKNAME_MAX),
                "senderAvatarKey" to profile.avatarKey,
                "senderAvatarColor" to profile.avatarColor,
                "text" to cleanText,
                "createdAt" to FieldValue.serverTimestamp(),
            )
            if (replyTo != null && replyTo.id.isNotBlank() && replyTo.senderNickname.isNotBlank() && replyTo.text.isNotBlank()) {
                msgPayload["replyToId"] = replyTo.id
                msgPayload["replyToNickname"] = replyTo.senderNickname.take(ValidationBounds.NICKNAME_MAX)
                msgPayload["replyToPreview"] = replyTo.text.take(ValidationBounds.PREVIEW_MAX)
            }

            val roomBump = mapOf<String, Any>(
                "messageCount" to FieldValue.increment(1),
                "lastMessagePreview" to cleanText.take(ValidationBounds.PREVIEW_MAX),
                "lastMessageSender" to profile.nickname.take(ValidationBounds.NICKNAME_MAX),
                "lastActivityAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )

            val batch = db.batch()
            batch.set(msgRef, msgPayload)
            batch.update(roomRef, roomBump)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMessage(roomId: String, messageId: String): Result<Unit> {
        val path = "rooms/$roomId/messages/$messageId"
        return try {
            requireUserId()
            require(roomId.isNotBlank() && messageId.isNotBlank()) { "Invalid message reference." }
            db.collection("rooms").document(roomId)
                .collection("messages").document(messageId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- User Room History (Capped & Ordered) ---

    fun observeRoomHistory(userId: String): Flow<List<RoomHistory>> = flow {
        val path = "users/$userId/room_history"
        emitAll(
            db.collection("users").document(userId).collection("room_history")
                .orderBy("lastVisitedAt", Query.Direction.DESCENDING)
                .limit(HISTORY_LIMIT)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(RoomHistory::class.java, estimate)
                }
                .logStreamErrors(userId, OperationType.LIST, path)
        )
    }

    suspend fun recordRoomHistory(room: ChatRoom, alreadyInHistory: Boolean): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/room_history/${room.id}"
        return try {
            val uid = requireUserId()
            if (room.id.isBlank() || room.roomCode.length != ValidationBounds.ROOM_CODE_LENGTH) {
                return Result.success(Unit)
            }
            val ref = db.collection("users").document(uid).collection("room_history").document(room.id)
            path = ref.path
            if (alreadyInHistory) {
                // Single update write with NO preceding get() read
                ref.update(
                    mapOf(
                        "roomTitle" to room.title.take(ValidationBounds.ROOM_TITLE_MAX),
                        "roomCategory" to RoomCategory.fromLabel(room.category).label,
                        "privateRoom" to room.privateRoom,
                        "lastVisitedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "roomId" to room.id,
                        "roomTitle" to room.title.take(ValidationBounds.ROOM_TITLE_MAX),
                        "roomCategory" to RoomCategory.fromLabel(room.category).label,
                        "roomCode" to room.roomCode,
                        "privateRoom" to room.privateRoom,
                        "joinedAt" to FieldValue.serverTimestamp(),
                        "lastVisitedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun removeRoomHistory(roomId: String): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/room_history/$roomId"
        return try {
            val uid = requireUserId()
            path = "users/$uid/room_history/$roomId"
            db.collection("users").document(uid).collection("room_history").document(roomId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Safety: Block & Report (Capped & Ordered) ---

    fun observeBlockedAliases(userId: String): Flow<List<BlockedAlias>> = flow {
        val path = "users/$userId/blocked"
        emitAll(
            db.collection("users").document(userId).collection("blocked")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(BLOCKED_LIMIT)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(BlockedAlias::class.java, estimate)
                }
                .logStreamErrors(userId, OperationType.LIST, path)
        )
    }

    suspend fun blockAlias(targetUserId: String, targetNickname: String): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/blocked/$targetUserId"
        return try {
            val uid = requireUserId()
            require(targetUserId != uid) { "You cannot block yourself." }
            require(targetUserId.isNotBlank()) { "Invalid alias identifier." }
            path = "users/$uid/blocked/$targetUserId"
            db.collection("users").document(uid).collection("blocked").document(targetUserId)
                .set(
                    mapOf(
                        "blockedUserId" to targetUserId,
                        "blockedNickname" to targetNickname.ifBlank { "Anonymous" }.take(ValidationBounds.NICKNAME_MAX),
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun unblockAlias(targetUserId: String): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/blocked/$targetUserId"
        return try {
            val uid = requireUserId()
            path = "users/$uid/blocked/$targetUserId"
            db.collection("users").document(uid).collection("blocked").document(targetUserId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun reportMessage(
        roomId: String,
        message: ChatMessage,
        reason: String,
        details: String,
    ): Result<Unit> {
        var path = "reports"
        return try {
            val uid = requireUserId()
            val cleanDetails = details.trim()
            require(reason in ReportReason.allLabels) { "Invalid report reason." }
            require(cleanDetails.length <= ValidationBounds.REPORT_DETAILS_MAX) {
                "Details must be at most ${ValidationBounds.REPORT_DETAILS_MAX} characters."
            }
            val ref = db.collection("reports").document()
            path = ref.path
            val payload = mutableMapOf<String, Any>(
                "reporterId" to uid,
                "roomId" to roomId,
                "messageId" to message.id,
                "reportedUserId" to message.senderId,
                "reportedNickname" to message.senderNickname.ifBlank { "Anonymous" }.take(ValidationBounds.NICKNAME_MAX),
                "reason" to reason,
                "createdAt" to FieldValue.serverTimestamp(),
            )
            if (cleanDetails.isNotEmpty()) {
                payload["details"] = cleanDetails
            }
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    companion object {
        const val ROOMS_PAGE_SIZE = 20L
        const val MESSAGES_PAGE_SIZE = 30L
        const val HISTORY_LIMIT = 25L
        const val BLOCKED_LIMIT = 50L
    }
}
