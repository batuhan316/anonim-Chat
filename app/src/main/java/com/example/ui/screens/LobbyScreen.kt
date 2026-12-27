package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AliasProfile
import com.example.data.ChatRoom
import com.example.data.RoomCategory
import com.example.data.UiState
import com.example.ui.components.AliasAvatarBadge
import com.example.ui.components.EmptyArtworkState
import com.example.ui.components.RoomCard
import com.example.ui.components.SelectablePill

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LobbyScreen(
    profile: AliasProfile,
    roomsState: UiState<List<ChatRoom>>,
    selectedCategory: String,
    searchQuery: String,
    onCategorySelected: (String) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onRoomClick: (ChatRoom) -> Unit,
    onCreateRoomClick: () -> Unit,
    onJoinCodeClick: () -> Unit,
    onQuickCreateRoom: (title: String, category: String) -> Unit,
    onAliasClick: () -> Unit,
    hasMore: Boolean = false,
    isLoadingMore: Boolean = false,
    onLoadMore: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val categories = remember { listOf("All") + RoomCategory.allLabels }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header row with active anonymous alias pill
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = stringResource(R.string.tagline),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onAliasClick)
                        .testTag("lobby_alias_pill"),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AliasAvatarBadge(
                            avatarKey = profile.avatarKey,
                            avatarColorHex = profile.avatarColor,
                            size = 32.dp,
                            showRing = true,
                        )
                        Text(
                            text = "@${profile.nickname}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Quick action pills
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onCreateRoomClick,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("lobby_create_room_button"),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.create_room))
                }
                FilledTonalButton(
                    onClick = onJoinCodeClick,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("lobby_join_code_button"),
                ) {
                    Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.join_by_code))
                }
            }
        }

        // Search bar
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text(stringResource(R.string.search_rooms_hint)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("lobby_search_input"),
            )
        }

        // Category pills
        item {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(categories) { category ->
                    SelectablePill(
                        label = category,
                        selected = selectedCategory == category,
                        onClick = { onCategorySelected(category) },
                    )
                }
            }
        }

        // Rooms list / states
        when (roomsState) {
            is UiState.Loading -> {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            is UiState.Error -> {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = roomsState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }

            is UiState.Success -> {
                val filtered = roomsState.data.filter { room ->
                    val matchesCategory = selectedCategory == "All" ||
                        room.category.equals(selectedCategory, ignoreCase = true)
                    val q = searchQuery.trim()
                    val matchesSearch = q.isEmpty() ||
                        room.title.contains(q, ignoreCase = true) ||
                        room.description.contains(q, ignoreCase = true) ||
                        room.roomCode.contains(q, ignoreCase = true)
                    matchesCategory && matchesSearch
                }

                if (filtered.isEmpty()) {
                    item {
                        EmptyArtworkState(
                            drawableRes = R.drawable.img_empty_lounge_1798362294957,
                            title = stringResource(R.string.empty_lounge_title),
                            subtitle = if (roomsState.data.isEmpty()) {
                                stringResource(R.string.empty_lounge_subtitle)
                            } else {
                                "No rooms match this filter yet."
                            },
                            action = {
                                if (roomsState.data.isEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        listOf(
                                            "Late Night Lounge" to "Late Night",
                                            "Random Thoughts" to "Random",
                                            "Music Sharing" to "Music",
                                        ).forEach { (title, cat) ->
                                            FilledTonalButton(
                                                onClick = { onQuickCreateRoom(title, cat) },
                                                shape = RoundedCornerShape(999.dp),
                                            ) {
                                                Text("+ $title")
                                            }
                                        }
                                    }
                                } else {
                                    Button(onClick = onCreateRoomClick) {
                                        Text("Create Room")
                                    }
                                }
                            },
                        )
                    }
                } else {
                    items(filtered, key = { it.id }) { room ->
                        RoomCard(
                            room = room,
                            onClick = { onRoomClick(room) },
                        )
                    }
                    if (hasMore) {
                        item(key = "load_more_public") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                FilledTonalButton(
                                    onClick = onLoadMore,
                                    enabled = !isLoadingMore,
                                    modifier = Modifier.testTag("lobby_load_more_button"),
                                ) {
                                    Text(if (isLoadingMore) "Loading…" else "Load more rooms")
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}
