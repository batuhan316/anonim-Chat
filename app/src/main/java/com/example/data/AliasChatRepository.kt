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
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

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

    // --- Alias Profile (Zero PII) ---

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
                val updates = mutableMapOf<String, Any>(
                    "nickname" to cleanNickname,
                    "avatarKey" to avatarKey,
                    "avatarColor" to avatarColor,
                    "bio" to cleanBio,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.update(updates).await()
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

    // --- Rooms ---

    fun observePublicRooms(userId: String): Flow<List<ChatRoom>> = flow {
        val path = "rooms"
        emitAll(
            db.collection("rooms")
                .whereEqualTo("privateRoom", false)
                .limit(60)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ChatRoom::class.java, estimate)
                        .sortedByDescending { it.lastActivityAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .logStreamErrors(userId, OperationType.LIST, path)
        )
    }

    fun observeCreatedRooms(userId: String): Flow<List<ChatRoom>> = flow {
        val path = "rooms"
        emitAll(
            db.collection("rooms")
                .whereEqualTo("creatorId", userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ChatRoom::class.java, estimate)
                        .sortedByDescending { it.lastActivityAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .logStreamErrors(userId, OperationType.LIST, path)
        )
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

            val batch = db.batch()
            batch.set(roomRef, roomPayload)
            batch.set(codeRef, codePayload)
            batch.commit().await()

            val created = ChatRoom(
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
            recordRoomHistory(created)
            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun findRoomByCode(rawCode: String): Result<ChatRoom> {
        val code = rawCode.trim().uppercase()
        var path = "room_codes/$code"
        return try {
            requireUserId()
            require(Regex("^[A-Z0-9]{6}$").matches(code)) {
                "Enter a valid 6-character room code."
            }
            val codeDoc = db.collection("room_codes").document(code).get().await()
            if (!codeDoc.exists()) {
                return Result.failure(IllegalArgumentException("No room found with code $code."))
            }
            val roomId = codeDoc.getString("roomId")
                ?: return Result.failure(IllegalStateException("Invalid room code record."))
            path = "rooms/$roomId"
            val roomDoc = db.collection("rooms").document(roomId).get().await()
            val room = roomDoc.toObject(ChatRoom::class.java, estimate)
                ?: return Result.failure(IllegalArgumentException("That room is no longer available."))
            Result.success(room)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun deleteRoom(room: ChatRoom): Result<Unit> {
        val path = "rooms/${room.id}"
        return try {
            val uid = requireUserId()
            check(room.creatorId == uid) { "Only the creator can delete this room." }
            val batch = db.batch()
            batch.delete(db.collection("rooms").document(room.id))
            if (room.roomCode.length == ValidationBounds.ROOM_CODE_LENGTH) {
                batch.delete(db.collection("room_codes").document(room.roomCode))
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Messages ---

    fun observeMessages(userId: String, roomId: String): Flow<List<ChatMessage>> = flow {
        val path = "rooms/$roomId/messages"
        emitAll(
            db.collection("rooms").document(roomId)
                .collection("messages")
                .whereEqualTo("roomId", roomId)
                .limit(150)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ChatMessage::class.java, estimate)
                        .sortedBy { it.createdAt ?: Timestamp(Long.MAX_VALUE / 1000, 0) }
                }
                .logStreamErrors(userId, OperationType.LIST, path)
        )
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
            if (replyTo != null && replyTo.id.isNotBlank()) {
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

    // --- User Room History ---

    fun observeRoomHistory(userId: String): Flow<List<RoomHistory>> = flow {
        val path = "users/$userId/room_history"
        emitAll(
            db.collection("users").document(userId).collection("room_history")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(RoomHistory::class.java, estimate)
                        .sortedByDescending { it.lastVisitedAt ?: it.joinedAt ?: Timestamp(0, 0) }
                }
                .logStreamErrors(userId, OperationType.LIST, path)
        )
    }

    suspend fun recordRoomHistory(room: ChatRoom): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/room_history/${room.id}"
        return try {
            val uid = requireUserId()
            if (room.id.isBlank() || room.roomCode.length != ValidationBounds.ROOM_CODE_LENGTH) {
                return Result.success(Unit)
            }
            val ref = db.collection("users").document(uid).collection("room_history").document(room.id)
            path = ref.path
            val existing = ref.get().await()
            if (existing.exists()) {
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

    // --- Safety: Block & Report ---

    fun observeBlockedAliases(userId: String): Flow<List<BlockedAlias>> = flow {
        val path = "users/$userId/blocked"
        emitAll(
            db.collection("users").document(userId).collection("blocked")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(BlockedAlias::class.java, estimate)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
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
}
