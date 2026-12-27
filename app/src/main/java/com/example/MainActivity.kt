package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Masks
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Masks
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.signOut
import com.example.data.AliasChatRepository
import com.example.data.UiState
import com.example.ui.components.CreateRoomSheet
import com.example.ui.components.EditAliasSheet
import com.example.ui.components.JoinRoomCodeDialog
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChatRoomScreen
import com.example.ui.screens.LobbyScreen
import com.example.ui.screens.MyRoomsScreen
import com.example.ui.screens.NicknameSetupScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.theme.AliasChatTheme
import com.example.viewmodel.AliasChatViewModel
import com.example.viewmodel.ChatRoomViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AliasChatTheme(darkTheme = true) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    AliasChatRoot()
                }
            }
        }
    }
}

private enum class HomeTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
) {
    LOUNGE(R.string.nav_lounge, Icons.Rounded.Forum, Icons.Outlined.Forum, "nav_tab_lounge"),
    MY_ROOMS(R.string.nav_saved, Icons.Rounded.Bookmarks, Icons.Outlined.Bookmarks, "nav_tab_my_rooms"),
    ALIAS(R.string.nav_alias, Icons.Rounded.Masks, Icons.Outlined.Masks, "nav_tab_alias"),
}

@Composable
fun AliasChatRoot() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            AuthenticatedApp(currentUserId = user.uid)
        }
    }
}

@Composable
private fun AuthenticatedApp(currentUserId: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val appViewModel: AliasChatViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                AliasChatViewModel(AliasChatRepository(db), currentUserId)
            }
        },
    )

    val profileState by appViewModel.profileState.collectAsStateWithLifecycle()
    val publicRoomsState by appViewModel.publicRoomsState.collectAsStateWithLifecycle()
    val createdRoomsState by appViewModel.createdRoomsState.collectAsStateWithLifecycle()
    val roomHistoryState by appViewModel.roomHistoryState.collectAsStateWithLifecycle()
    val blockedAliasesState by appViewModel.blockedAliasesState.collectAsStateWithLifecycle()
    val blockedIds by appViewModel.blockedIds.collectAsStateWithLifecycle()
    val hasMorePublicRooms by appViewModel.hasMorePublicRooms.collectAsStateWithLifecycle()
    val isLoadingMorePublic by appViewModel.isLoadingMorePublic.collectAsStateWithLifecycle()
    val hasMoreCreatedRooms by appViewModel.hasMoreCreatedRooms.collectAsStateWithLifecycle()
    val isLoadingMoreCreated by appViewModel.isLoadingMoreCreated.collectAsStateWithLifecycle()
    val selectedCategory by appViewModel.selectedCategory.collectAsStateWithLifecycle()
    val searchQuery by appViewModel.searchQuery.collectAsStateWithLifecycle()
    val isBusy by appViewModel.isBusy.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var currentTab by rememberSaveable { mutableStateOf(HomeTab.LOUNGE) }
    var openRoomId by rememberSaveable { mutableStateOf<String?>(null) }
    var openRoomFallbackTitle by rememberSaveable { mutableStateOf("Chat Room") }
    var showCreateRoomSheet by remember { mutableStateOf(false) }
    var showJoinCodeDialog by remember { mutableStateOf(false) }
    var showEditAliasSheet by remember { mutableStateOf(false) }

    LaunchedEffect(appViewModel) {
        appViewModel.events.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val handleSignOut: () -> Unit = {
        signOut(credentialManager = credentialManager, scope = scope)
    }

    when (val pState = profileState) {
        is UiState.Loading -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
        }

        is UiState.Error -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = pState.message,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        is UiState.Success -> {
            val profile = pState.data
            if (profile == null) {
                NicknameSetupScreen(
                    isBusy = isBusy,
                    onCreateProfile = { nickname, avatarKey, avatarColor, bio ->
                        appViewModel.saveProfile(
                            nickname = nickname,
                            avatarKey = avatarKey,
                            avatarColor = avatarColor,
                            bio = bio,
                            isExisting = false,
                        )
                    },
                    onSignOut = handleSignOut,
                )
            } else {
                val activeRoomId = openRoomId
                if (activeRoomId != null) {
                    key(activeRoomId) {
                        val roomViewModel: ChatRoomViewModel = viewModel(
                            key = "${currentUserId}_$activeRoomId",
                            factory = viewModelFactory {
                                initializer {
                                    val app = checkNotNull(this[APPLICATION_KEY]) {
                                        "APPLICATION_KEY missing from CreationExtras"
                                    }
                                    val databaseId = app.getString(R.string.firestore_database_id)
                                    val db = FirebaseFirestore.getInstance(databaseId)
                                    ChatRoomViewModel(AliasChatRepository(db), currentUserId, activeRoomId)
                                }
                            },
                        )
                        ChatRoomScreen(
                            viewModel = roomViewModel,
                            profile = profile,
                            blockedIds = blockedIds,
                            fallbackTitle = openRoomFallbackTitle,
                            onBack = { openRoomId = null },
                        )
                    }
                } else {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val isExpanded = maxWidth >= 600.dp

                        Scaffold(
                            containerColor = MaterialTheme.colorScheme.background,
                            snackbarHost = { SnackbarHost(snackbarHostState) },
                            bottomBar = {
                                if (!isExpanded) {
                                    NavigationBar(
                                        containerColor = MaterialTheme.colorScheme.surface,
                                    ) {
                                        HomeTab.entries.forEach { tab ->
                                            val selected = currentTab == tab
                                            NavigationBarItem(
                                                selected = selected,
                                                onClick = { currentTab = tab },
                                                icon = {
                                                    Icon(
                                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                        contentDescription = stringResource(tab.labelRes),
                                                    )
                                                },
                                                label = { Text(stringResource(tab.labelRes)) },
                                                modifier = Modifier.testTag(tab.testTag),
                                            )
                                        }
                                    }
                                }
                            },
                        ) { innerPadding ->
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding),
                            ) {
                                if (isExpanded) {
                                    NavigationRail(
                                        containerColor = MaterialTheme.colorScheme.surface,
                                    ) {
                                        HomeTab.entries.forEach { tab ->
                                            val selected = currentTab == tab
                                            NavigationRailItem(
                                                selected = selected,
                                                onClick = { currentTab = tab },
                                                icon = {
                                                    Icon(
                                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                        contentDescription = stringResource(tab.labelRes),
                                                    )
                                                },
                                                label = { Text(stringResource(tab.labelRes)) },
                                                modifier = Modifier.testTag(tab.testTag),
                                            )
                                        }
                                    }
                                }

                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.TopCenter,
                                ) {
                                    val contentMod = Modifier.widthIn(max = 720.dp)
                                    when (currentTab) {
                                        HomeTab.LOUNGE -> LobbyScreen(
                                            profile = profile,
                                            roomsState = publicRoomsState,
                                            selectedCategory = selectedCategory,
                                            searchQuery = searchQuery,
                                            onCategorySelected = appViewModel::setSelectedCategory,
                                            onSearchQueryChange = appViewModel::setSearchQuery,
                                            onRoomClick = { room ->
                                                appViewModel.recordVisit(room)
                                                openRoomFallbackTitle = room.title
                                                openRoomId = room.id
                                            },
                                            onCreateRoomClick = { showCreateRoomSheet = true },
                                            onJoinCodeClick = { showJoinCodeDialog = true },
                                            onQuickCreateRoom = { title, cat ->
                                                appViewModel.createRoom(
                                                    profile = profile,
                                                    title = title,
                                                    description = "Anonymous $cat conversation.",
                                                    category = cat,
                                                    privateRoom = false,
                                                ) { room ->
                                                    openRoomFallbackTitle = room.title
                                                    openRoomId = room.id
                                                }
                                            },
                                            onAliasClick = { currentTab = HomeTab.ALIAS },
                                            hasMore = hasMorePublicRooms,
                                            isLoadingMore = isLoadingMorePublic,
                                            onLoadMore = appViewModel::loadMorePublicRooms,
                                            modifier = contentMod,
                                        )

                                        HomeTab.MY_ROOMS -> MyRoomsScreen(
                                            createdRoomsState = createdRoomsState,
                                            historyState = roomHistoryState,
                                            onOpenRoomById = { roomId, title ->
                                                openRoomFallbackTitle = title
                                                openRoomId = roomId
                                            },
                                            onRoomClick = { room ->
                                                appViewModel.recordVisit(room)
                                                openRoomFallbackTitle = room.title
                                                openRoomId = room.id
                                            },
                                            onRemoveHistory = appViewModel::removeFromHistory,
                                            hasMoreCreated = hasMoreCreatedRooms,
                                            isLoadingMoreCreated = isLoadingMoreCreated,
                                            onLoadMoreCreated = appViewModel::loadMoreCreatedRooms,
                                            modifier = contentMod,
                                        )

                                        HomeTab.ALIAS -> ProfileScreen(
                                            profile = profile,
                                            blockedState = blockedAliasesState,
                                            onEditAliasClick = { showEditAliasSheet = true },
                                            onUnblockAlias = appViewModel::unblockAlias,
                                            onSignOut = handleSignOut,
                                            modifier = contentMod,
                                        )
                                    }
                                }
                            }
                        }

                        if (showCreateRoomSheet) {
                            CreateRoomSheet(
                                isBusy = isBusy,
                                onDismiss = { showCreateRoomSheet = false },
                                onCreate = { title, desc, category, privateRoom ->
                                    appViewModel.createRoom(
                                        profile = profile,
                                        title = title,
                                        description = desc,
                                        category = category,
                                        privateRoom = privateRoom,
                                    ) { room ->
                                        showCreateRoomSheet = false
                                        openRoomFallbackTitle = room.title
                                        openRoomId = room.id
                                    }
                                },
                            )
                        }

                        if (showJoinCodeDialog) {
                            JoinRoomCodeDialog(
                                isBusy = isBusy,
                                onDismiss = { showJoinCodeDialog = false },
                                onJoin = { code ->
                                    appViewModel.joinRoomByCode(code) { room ->
                                        showJoinCodeDialog = false
                                        openRoomFallbackTitle = room.title
                                        openRoomId = room.id
                                    }
                                },
                            )
                        }

                        if (showEditAliasSheet) {
                            EditAliasSheet(
                                profile = profile,
                                isBusy = isBusy,
                                onDismiss = { showEditAliasSheet = false },
                                onSave = { nickname, avatarKey, avatarColor, bio ->
                                    appViewModel.saveProfile(
                                        nickname = nickname,
                                        avatarKey = avatarKey,
                                        avatarColor = avatarColor,
                                        bio = bio,
                                        isExisting = true,
                                        onComplete = { showEditAliasSheet = false },
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
