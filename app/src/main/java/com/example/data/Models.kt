package com.example.data

import androidx.annotation.Keep
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Masks
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.ui.graphics.vector.ImageVector
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class AliasProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val nickname: String = "",
    val avatarKey: String = "mask",
    val avatarColor: String = "#38D9C0",
    val bio: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ChatRoom(
    @DocumentId val id: String = "",
    val creatorId: String = "",
    val creatorNickname: String = "",
    val title: String = "",
    val description: String = "",
    val category: String = RoomCategory.GENERAL.label,
    val roomCode: String = "",
    val privateRoom: Boolean = false,
    val messageCount: Long = 0L,
    val lastMessagePreview: String = "",
    val lastMessageSender: String = "",
    @ServerTimestamp val lastActivityAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val roomId: String = "",
    val senderId: String = "",
    val senderNickname: String = "",
    val senderAvatarKey: String = "mask",
    val senderAvatarColor: String = "#38D9C0",
    val text: String = "",
    val replyToId: String? = null,
    val replyToNickname: String? = null,
    val replyToPreview: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class RoomHistory(
    @DocumentId val id: String = "",
    val roomId: String = "",
    val roomTitle: String = "",
    val roomCategory: String = RoomCategory.GENERAL.label,
    val roomCode: String = "",
    val privateRoom: Boolean = false,
    @ServerTimestamp val joinedAt: Timestamp? = null,
    @ServerTimestamp val lastVisitedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class BlockedAlias(
    @DocumentId val id: String = "",
    val blockedUserId: String = "",
    val blockedNickname: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

enum class RoomCategory(val label: String) {
    GENERAL("General"),
    LATE_NIGHT("Late Night"),
    TECH("Tech"),
    MUSIC("Music"),
    ADVICE("Advice"),
    RANDOM("Random");

    companion object {
        val allLabels: List<String> = entries.map { it.label }
        fun fromLabel(raw: String?): RoomCategory =
            entries.firstOrNull { it.label.equals(raw, ignoreCase = true) } ?: GENERAL
    }
}

enum class ReportReason(val label: String) {
    SPAM("Spam"),
    HARASSMENT("Harassment"),
    INAPPROPRIATE("Inappropriate"),
    OTHER("Other");

    companion object {
        val allLabels: List<String> = entries.map { it.label }
    }
}

data class AliasBadgeOption(
    val key: String,
    val label: String,
    val icon: ImageVector,
)

object AliasBadges {
    val all: List<AliasBadgeOption> = listOf(
        AliasBadgeOption("mask", "Mask", Icons.Rounded.Masks),
        AliasBadgeOption("moon", "Night", Icons.Rounded.DarkMode),
        AliasBadgeOption("spark", "Spark", Icons.Rounded.AutoAwesome),
        AliasBadgeOption("bolt", "Bolt", Icons.Rounded.Bolt),
        AliasBadgeOption("fox", "Fox", Icons.Rounded.Pets),
        AliasBadgeOption("sound", "Wave", Icons.Rounded.Headphones),
        AliasBadgeOption("orbit", "Orbit", Icons.Rounded.RocketLaunch),
        AliasBadgeOption("flame", "Flame", Icons.Rounded.LocalFireDepartment),
        AliasBadgeOption("mind", "Echo", Icons.Rounded.Psychology),
        AliasBadgeOption("compass", "Drift", Icons.Rounded.Explore),
    )

    fun iconFor(key: String): ImageVector =
        all.firstOrNull { it.key == key }?.icon ?: Icons.Rounded.Masks
}

object NicknameGenerator {
    private val adjectives = listOf(
        "Midnight", "Velvet", "Quiet", "Neon", "Silver", "Amber",
        "Cosmic", "Misty", "Cobalt", "Solar", "Hidden", "Drift",
        "Lunar", "Frost", "Echo", "Vivid", "Cipher", "Cloud",
    )
    private val nouns = listOf(
        "Fox", "Owl", "Comet", "Pulse", "Wave", "Shadow",
        "Sparrow", "Signal", "Nomad", "Pixel", "Lynx", "Mirage",
        "Ghost", "Atlas", "Beacon", "Vortex", "Kite", "Harbor",
    )

    fun random(): String {
        val adj = adjectives.random()
        val noun = nouns.random()
        val suffix = (10..99).random()
        val candidate = "$adj$noun$suffix"
        return candidate.take(24)
    }

    fun generateRoomCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return buildString(6) {
            repeat(6) { append(chars.random()) }
        }
    }
}

object ValidationBounds {
    const val NICKNAME_MIN = 2
    const val NICKNAME_MAX = 24
    const val BIO_MAX = 140
    const val ROOM_TITLE_MIN = 2
    const val ROOM_TITLE_MAX = 48
    const val ROOM_DESC_MAX = 160
    const val MESSAGE_MIN = 1
    const val MESSAGE_MAX = 1000
    const val PREVIEW_MAX = 120
    const val REPORT_DETAILS_MAX = 300
    const val ROOM_CODE_LENGTH = 6
}
