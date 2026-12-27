package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.AliasProfile
import com.example.data.ChatMessage
import com.example.data.UiState
import com.example.data.ValidationBounds
import com.example.ui.components.AliasAvatarBadge
import com.example.ui.components.EmptyArtworkState
import com.example.ui.components.ReportMessageDialog
import com.example.ui.components.RoomInfoSheet
import com.example.ui.components.formatClockTime
import com.example.ui.theme.parseHexColor
import com.example.viewmodel.ChatRoomViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatRoomScreen(
    viewModel: ChatRoomViewModel,
    profile: AliasProfile,
    blockedIds: Set<String>,
    fallbackTitle: String,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val roomState by viewModel.roomState.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val hasMoreMessages by viewModel.hasMoreMessages.collectAsStateWithLifecycle()
    val isLoadingEarlier by viewModel.isLoadingEarlier.collectAsStateWithLifecycle()
    val replyTarget by viewModel.replyTarget.collectAsStateWithLifecycle()
    val isSending by viewModel.isSending.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    var composerText by remember { mutableStateOf("") }
    var selectedMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var reportTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var showRoomInfo by remember { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val room = (roomState as? UiState.Success)?.data
    val visibleMessages = remember(messagesState, blockedIds) {
        val list = (messagesState as? UiState.Success)?.data.orEmpty()
        list.filter { it.senderId !in blockedIds }
    }

    val lastMessageId = visibleMessages.lastOrNull()?.id
    LaunchedEffect(lastMessageId) {
        if (visibleMessages.isNotEmpty() && !isLoadingEarlier) {
            listState.animateScrollToItem(visibleMessages.lastIndex)
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("chat_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to lounge",
                        )
                    }
                },
                title = {
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = room?.title ?: fallbackTitle,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (room?.privateRoom == true) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = "Private room",
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        }
                        Text(
                            text = if (room != null) {
                                "${room.category} · #${room.roomCode}"
                            } else {
                                "Anonymous room"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { if (room != null) showRoomInfo = true },
                        enabled = room != null,
                        modifier = Modifier.testTag("chat_room_info_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = "Room info and code",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                },
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    AnimatedVisibility(visible = replyTarget != null) {
                        val reply = replyTarget
                        if (reply != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Reply,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Replying to @${reply.senderNickname}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        Text(
                                            text = reply.text,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    IconButton(onClick = { viewModel.setReplyTarget(null) }) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Cancel reply",
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = composerText,
                            onValueChange = { if (it.length <= ValidationBounds.MESSAGE_MAX) composerText = it },
                            placeholder = {
                                Text(stringResource(R.string.message_hint, profile.nickname))
                            },
                            maxLines = 4,
                            shape = RoundedCornerShape(24.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("chat_message_input"),
                        )

                        IconButton(
                            onClick = {
                                val textToSend = composerText
                                composerText = ""
                                viewModel.sendMessage(profile, textToSend) {
                                    scope.launch {
                                        if (visibleMessages.isNotEmpty()) {
                                            listState.animateScrollToItem(visibleMessages.lastIndex)
                                        }
                                    }
                                }
                            },
                            enabled = composerText.isNotBlank() && !isSending && room != null,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                            modifier = Modifier
                                .size(50.dp)
                                .testTag("chat_send_button"),
                        ) {
                            if (isSending) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = "Send anonymous message",
                                )
                            }
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets(0, 0, 0, 0)),
        ) {
            when (val state = messagesState) {
                is UiState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
                is UiState.Error -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                is UiState.Success -> {
                    if (roomState is UiState.Success && room == null) {
                        EmptyArtworkState(
                            drawableRes = R.drawable.img_empty_lounge_1798362294957,
                            title = "Room not found",
                            subtitle = "This room may have been deleted by its creator.",
                            modifier = Modifier.align(Alignment.Center),
                        )
                    } else if (visibleMessages.isEmpty()) {
                        EmptyArtworkState(
                            drawableRes = R.drawable.img_empty_lounge_1798362294957,
                            title = stringResource(R.string.empty_messages_title),
                            subtitle = stringResource(R.string.empty_messages_subtitle, profile.nickname),
                            modifier = Modifier.align(Alignment.Center),
                        )
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (hasMoreMessages) {
                                item(key = "load_earlier_messages") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        androidx.compose.material3.FilledTonalButton(
                                            onClick = viewModel::loadEarlierMessages,
                                            enabled = !isLoadingEarlier,
                                            modifier = Modifier.testTag("chat_load_earlier_button"),
                                        ) {
                                            Text(if (isLoadingEarlier) "Loading…" else "Load earlier messages")
                                        }
                                    }
                                }
                            }
                            itemsIndexed(
                                items = visibleMessages,
                                key = { _, msg -> msg.id },
                            ) { index, msg ->
                                val isMine = msg.senderId == viewModel.currentUserId
                                val prev = visibleMessages.getOrNull(index - 1)
                                val showHeader = prev == null || prev.senderId != msg.senderId ||
                                    prev.senderNickname != msg.senderNickname

                                MessageBubbleItem(
                                    message = msg,
                                    isMine = isMine,
                                    showSenderHeader = showHeader,
                                    onTapActions = { selectedMessage = msg },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Message Action Sheet
    val activeMsg = selectedMessage
    if (activeMsg != null) {
        val isMine = activeMsg.senderId == viewModel.currentUserId
        ModalBottomSheet(
            onDismissRequest = { selectedMessage = null },
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 28.dp),
            ) {
                Text(
                    text = "@${activeMsg.senderNickname}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
                )
                Text(
                    text = activeMsg.text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                )
                Spacer(modifier = Modifier.height(8.dp))
                ListItem(
                    headlineContent = { Text(stringResource(R.string.reply_action)) },
                    leadingContent = {
                        Icon(Icons.AutoMirrored.Rounded.Reply, contentDescription = null)
                    },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .combinedClickable(onClick = {
                            viewModel.setReplyTarget(activeMsg)
                            selectedMessage = null
                        })
                        .testTag("action_reply_message"),
                )
                if (isMine) {
                    ListItem(
                        headlineContent = {
                            Text(
                                stringResource(R.string.delete_message),
                                color = MaterialTheme.colorScheme.error,
                            )
                        },
                        leadingContent = {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier
                            .combinedClickable(onClick = {
                                viewModel.deleteMessage(activeMsg)
                                selectedMessage = null
                            })
                            .testTag("action_delete_message"),
                    )
                } else {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.report_message)) },
                        leadingContent = {
                            Icon(Icons.Rounded.Flag, contentDescription = null)
                        },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier
                            .combinedClickable(onClick = {
                                reportTarget = activeMsg
                                selectedMessage = null
                            })
                            .testTag("action_report_message"),
                    )
                    ListItem(
                        headlineContent = {
                            Text(
                                stringResource(R.string.block_alias),
                                color = MaterialTheme.colorScheme.error,
                            )
                        },
                        leadingContent = {
                            Icon(
                                Icons.Rounded.Block,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier
                            .combinedClickable(onClick = {
                                viewModel.blockAlias(activeMsg)
                                selectedMessage = null
                            })
                            .testTag("action_block_alias"),
                    )
                }
            }
        }
    }

    val msgToReport = reportTarget
    if (msgToReport != null) {
        ReportMessageDialog(
            targetNickname = msgToReport.senderNickname,
            onDismiss = { reportTarget = null },
            onSubmit = { reason, details ->
                viewModel.reportMessage(msgToReport, reason, details)
                reportTarget = null
            },
        )
    }

    if (showRoomInfo && room != null) {
        RoomInfoSheet(
            room = room,
            isCreator = room.creatorId == viewModel.currentUserId,
            onDismiss = { showRoomInfo = false },
            onDeleteRoom = {
                showRoomInfo = false
                viewModel.deleteRoom(room) { onBack() }
            },
            onCodeCopied = {
                scope.launch { snackbarHostState.showSnackbar("Room code copied!") }
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubbleItem(
    message: ChatMessage,
    isMine: Boolean,
    showSenderHeader: Boolean,
    onTapActions: () -> Unit,
) {
    val accent = parseHexColor(message.senderAvatarColor, MaterialTheme.colorScheme.primary)
    val bubbleShape = RoundedCornerShape(
        topStart = if (!isMine && !showSenderHeader) 8.dp else 20.dp,
        topEnd = if (isMine && !showSenderHeader) 8.dp else 20.dp,
        bottomStart = 20.dp,
        bottomEnd = 20.dp,
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = if (showSenderHeader) 10.dp else 0.dp),
        horizontalAlignment = if (isMine) Alignment.End else Alignment.Start,
    ) {
        if (!isMine && showSenderHeader) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
            ) {
                AliasAvatarBadge(
                    avatarKey = message.senderAvatarKey,
                    avatarColorHex = message.senderAvatarColor,
                    size = 24.dp,
                )
                Text(
                    text = message.senderNickname,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = accent,
                )
            }
        }

        Surface(
            shape = bubbleShape,
            color = if (isMine) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            },
            border = BorderStroke(
                width = 1.dp,
                color = if (isMine) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
            ),
            modifier = Modifier
                .widthIn(max = 300.dp)
                .clip(bubbleShape)
                .combinedClickable(
                    onClick = onTapActions,
                    onLongClick = onTapActions,
                ),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (!message.replyToPreview.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.background.copy(alpha = 0.45f),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = "@${message.replyToNickname ?: "Alias"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = message.replyToPreview,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                Text(
                    text = formatClockTime(message.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    modifier = Modifier.align(Alignment.End),
                )
            }
        }
    }
}
