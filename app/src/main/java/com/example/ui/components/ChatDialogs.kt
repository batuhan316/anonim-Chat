package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.AliasBadges
import com.example.data.AliasProfile
import com.example.data.ChatRoom
import com.example.data.NicknameGenerator
import com.example.data.ReportReason
import com.example.data.RoomCategory
import com.example.data.ValidationBounds
import com.example.ui.theme.AliasColorHexOptions
import com.example.ui.theme.parseHexColor

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CreateRoomSheet(
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onCreate: (title: String, description: String, category: String, privateRoom: Boolean) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(RoomCategory.GENERAL.label) }
    var privateRoom by remember { mutableStateOf(false) }

    val isTitleValid = title.trim().length in ValidationBounds.ROOM_TITLE_MIN..ValidationBounds.ROOM_TITLE_MAX

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Start an Anonymous Room",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            OutlinedTextField(
                value = title,
                onValueChange = { if (it.length <= ValidationBounds.ROOM_TITLE_MAX) title = it },
                label = { Text("Room Title") },
                placeholder = { Text("e.g. Late Night Confessions") },
                singleLine = true,
                supportingText = { Text("${title.length}/${ValidationBounds.ROOM_TITLE_MAX}") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("create_room_title_input"),
                shape = RoundedCornerShape(16.dp),
            )

            OutlinedTextField(
                value = description,
                onValueChange = { if (it.length <= ValidationBounds.ROOM_DESC_MAX) description = it },
                label = { Text("Topic Description (optional)") },
                placeholder = { Text("Set the vibe for the chat…") },
                maxLines = 3,
                supportingText = { Text("${description.length}/${ValidationBounds.ROOM_DESC_MAX}") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("create_room_desc_input"),
                shape = RoundedCornerShape(16.dp),
            )

            Text(
                text = "Category",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RoomCategory.allLabels.forEach { category ->
                    SelectablePill(
                        label = category,
                        selected = selectedCategory == category,
                        onClick = { selectedCategory = category },
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = if (privateRoom) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Column {
                            Text(
                                text = "Private room (code only)",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Hidden from the public lounge.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Switch(
                        checked = privateRoom,
                        onCheckedChange = { privateRoom = it },
                        modifier = Modifier.testTag("create_room_private_switch"),
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = { onCreate(title, description, selectedCategory, privateRoom) },
                enabled = isTitleValid && !isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("confirm_create_room_button"),
                shape = RoundedCornerShape(16.dp),
            ) {
                Text(if (isBusy) "Creating…" else "Create Room")
            }
        }
    }
}

@Composable
fun JoinRoomCodeDialog(
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onJoin: (String) -> Unit,
) {
    var code by remember { mutableStateOf("") }
    val cleanCode = code.trim().uppercase()
    val valid = Regex("^[A-Z0-9]{6}$").matches(cleanCode)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Join by Room Code", style = MaterialTheme.typography.headlineMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Enter the 6-character code shared with you to enter a public or private room.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = { input ->
                        val filtered = input.uppercase().filter { it.isLetterOrDigit() }.take(6)
                        code = filtered
                    },
                    label = { Text("6-character code") },
                    placeholder = { Text("ABC123") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = MaterialTheme.typography.labelMedium.fontFamily,
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("join_room_code_input"),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onJoin(cleanCode) },
                enabled = valid && !isBusy,
                modifier = Modifier.testTag("confirm_join_code_button"),
            ) {
                Text(if (isBusy) "Joining…" else "Join")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportMessageDialog(
    targetNickname: String,
    onDismiss: () -> Unit,
    onSubmit: (reason: String, details: String) -> Unit,
) {
    var reason by remember { mutableStateOf(ReportReason.SPAM.label) }
    var details by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Report @$targetNickname", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Select a reason for reporting this message.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ReportReason.allLabels.forEach { label ->
                        SelectablePill(
                            label = label,
                            selected = reason == label,
                            onClick = { reason = label },
                        )
                    }
                }
                OutlinedTextField(
                    value = details,
                    onValueChange = { if (it.length <= ValidationBounds.REPORT_DETAILS_MAX) details = it },
                    label = { Text("Details (optional)") },
                    maxLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(reason, details) },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.testTag("submit_report_button"),
            ) {
                Text("Submit Report")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomInfoSheet(
    room: ChatRoom,
    isCreator: Boolean,
    onDismiss: () -> Unit,
    onDeleteRoom: () -> Unit,
    onCodeCopied: () -> Unit,
) {
    val context = LocalContext.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CategoryBadge(label = room.category)
                if (room.privateRoom) {
                    CategoryBadge(
                        label = "Private",
                        containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.18f),
                        contentColor = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }

            Text(
                text = room.title,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            if (room.description.isNotBlank()) {
                Text(
                    text = room.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Text(
                text = "Created by @${room.creatorNickname} · ${room.messageCount} messages",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text(
                            text = "INVITE CODE",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = room.roomCode,
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontFamily = MaterialTheme.typography.labelMedium.fontFamily,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("AliasChat Room Code", room.roomCode))
                                onCodeCopied()
                            },
                            modifier = Modifier.testTag("copy_room_code_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = "Copy room code",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        IconButton(
                            onClick = {
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(
                                        Intent.EXTRA_TEXT,
                                        "Join my anonymous chat room \"${room.title}\" on AliasChat with code: ${room.roomCode}",
                                    )
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Share Room Code"))
                            },
                            modifier = Modifier.testTag("share_room_code_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = "Share room code",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }

            if (isCreator) {
                OutlinedButton(
                    onClick = onDeleteRoom,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("delete_room_button"),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Delete Room")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditAliasSheet(
    profile: AliasProfile,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (nickname: String, avatarKey: String, avatarColor: String, bio: String) -> Unit,
) {
    var nickname by remember { mutableStateOf(profile.nickname) }
    var avatarKey by remember { mutableStateOf(profile.avatarKey) }
    var avatarColor by remember { mutableStateOf(profile.avatarColor) }
    var bio by remember { mutableStateOf(profile.bio) }

    val valid = nickname.trim().length in ValidationBounds.NICKNAME_MIN..ValidationBounds.NICKNAME_MAX

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Edit Your Alias",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                AliasAvatarBadge(
                    avatarKey = avatarKey,
                    avatarColorHex = avatarColor,
                    size = 58.dp,
                    showRing = true,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = nickname.trim().ifEmpty { "Your Nickname" },
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Applies to new messages you send.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = nickname,
                    onValueChange = { if (it.length <= ValidationBounds.NICKNAME_MAX) nickname = it },
                    label = { Text("Nickname") },
                    singleLine = true,
                    supportingText = { Text("${nickname.length}/${ValidationBounds.NICKNAME_MAX}") },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("edit_alias_nickname_input"),
                )
                FilledTonalButton(
                    onClick = { nickname = NicknameGenerator.random() },
                    modifier = Modifier
                        .height(56.dp)
                        .testTag("edit_alias_randomize_button"),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Icon(Icons.Rounded.Casino, contentDescription = "Random nickname")
                }
            }

            OutlinedTextField(
                value = bio,
                onValueChange = { if (it.length <= ValidationBounds.BIO_MAX) bio = it },
                label = { Text("Vibe / status (optional)") },
                maxLines = 2,
                supportingText = { Text("${bio.length}/${ValidationBounds.BIO_MAX}") },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            Text("Badge icon", style = MaterialTheme.typography.titleSmall)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AliasBadges.all.forEach { badge ->
                    val selected = badge.key == avatarKey
                    val accent = parseHexColor(avatarColor)
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(
                                if (selected) accent.copy(alpha = 0.24f) else MaterialTheme.colorScheme.surfaceContainer
                            )
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) accent else MaterialTheme.colorScheme.outlineVariant,
                                shape = CircleShape,
                            )
                            .clickable { avatarKey = badge.key },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = badge.icon,
                            contentDescription = badge.label,
                            tint = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }

            Text("Badge color", style = MaterialTheme.typography.titleSmall)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AliasColorHexOptions.forEach { hex ->
                    val swatch = parseHexColor(hex)
                    val selected = hex.equals(avatarColor, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(swatch)
                            .border(
                                width = if (selected) 3.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.onSurface else swatch.copy(alpha = 0.4f),
                                shape = CircleShape,
                            )
                            .clickable { avatarColor = hex },
                    )
                }
            }

            Button(
                onClick = { onSave(nickname, avatarKey, avatarColor, bio) },
                enabled = valid && !isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("save_alias_button"),
                shape = RoundedCornerShape(16.dp),
            ) {
                Text(if (isBusy) "Saving…" else "Save Alias")
            }
        }
    }
}
