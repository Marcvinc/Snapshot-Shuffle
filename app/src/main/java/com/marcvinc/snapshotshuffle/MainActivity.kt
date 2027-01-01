package com.marcvinc.snapshotshuffle

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.marcvinc.snapshotshuffle.data.MediaStoreHelper
import com.marcvinc.snapshotshuffle.model.GamePhase
import com.marcvinc.snapshotshuffle.network.GameClient
import com.marcvinc.snapshotshuffle.ui.DraftPhoto
import com.marcvinc.snapshotshuffle.ui.MockData
import com.marcvinc.snapshotshuffle.ui.Screen
import com.marcvinc.snapshotshuffle.ui.screens.DraftScreen
import com.marcvinc.snapshotshuffle.ui.screens.FinalResultScreen
import com.marcvinc.snapshotshuffle.ui.screens.GuessingScreen
import com.marcvinc.snapshotshuffle.ui.screens.HomeScreen
import com.marcvinc.snapshotshuffle.ui.screens.JoinScreen
import com.marcvinc.snapshotshuffle.ui.screens.LobbyScreen
import com.marcvinc.snapshotshuffle.ui.screens.RoundResultScreen
import com.marcvinc.snapshotshuffle.ui.theme.SnapshotShuffleTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private val gameClient = GameClient()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SnapshotShuffleTheme {
                SnapshotShuffleApp(gameClient = gameClient)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        gameClient.close()
    }
}

@Composable
private fun SnapshotShuffleApp(gameClient: GameClient) {
    val scope = rememberCoroutineScope()
    val gameState by gameClient.gameState.collectAsState()
    val isConnected by gameClient.isConnected.collectAsState()
    val clientError by gameClient.clientError.collectAsState()
    val currentRoomCode by gameClient.roomCode.collectAsState()
    val myPlayerId by gameClient.myPlayerId.collectAsState()

    var currentScreen by remember { mutableStateOf<Screen>(Screen.Home) }
    var playerName by remember { mutableStateOf("") }
    var isViewingLobbyAfterGame by remember { mutableStateOf(false) }

    var draftPhotos by remember { mutableStateOf(MockData.randomDraftPhotos()) }
    var selectedDraftSlots by remember { mutableStateOf(emptySet<Int>()) }
    var draftSubmissionError by remember { mutableStateOf<String?>(null) }
    var isUploadingDraft by remember { mutableStateOf(false) }

    val activeLobby = when (val screen = currentScreen) {
        is Screen.Lobby -> screen
        is Screen.Draft -> screen.lobby
        else -> null
    }

    val isHost = myPlayerId?.startsWith("host_") == true

    LaunchedEffect(gameState.phase) {
        if (gameState.phase == GamePhase.LOBBY) {
            isViewingLobbyAfterGame = false
        }
    }

    val context = LocalContext.current

    val loadGalleryPhotos: () -> Unit = {
        val uris = MediaStoreHelper.fetchRandomGalleryImageUris(context, 9)
        if (uris.isNotEmpty()) {
            draftPhotos = uris.mapIndexed { index, uri ->
                DraftPhoto(slotId = index, uri = uri)
            }
            selectedDraftSlots = emptySet()
        } else {
            draftPhotos = MockData.randomDraftPhotos()
            selectedDraftSlots = emptySet()
        }
    }

    val regenerateSelectedGalleryPhotos: () -> Unit = {
        val currentUris = draftPhotos.mapNotNull { it.uri }.toSet()
        val newUris = MediaStoreHelper.fetchRandomGalleryImageUris(
            context = context,
            count = selectedDraftSlots.size,
            excludeUris = currentUris,
        )
        var newUriIndex = 0
        draftPhotos = draftPhotos.map { photo ->
            if (photo.slotId in selectedDraftSlots && newUriIndex < newUris.size) {
                photo.copy(uri = newUris[newUriIndex++])
            } else {
                photo
            }
        }
        selectedDraftSlots = emptySet()
    }

    val leaveToHome: () -> Unit = {
        currentScreen = Screen.Home
        scope.launch(Dispatchers.IO) {
            gameClient.disconnect()
        }
    }

    val handleBack: () -> Unit = {
        val draft = currentScreen as? Screen.Draft
        if (isViewingLobbyAfterGame) {
            isViewingLobbyAfterGame = false
        } else if (draft != null) {
            currentScreen = draft.lobby
        } else {
            leaveToHome()
        }
    }

    BackHandler(enabled = currentScreen != Screen.Home) {
        handleBack()
    }

    val serverHost = GameClient.DEFAULT_SERVER_HOST
    val serverPort = GameClient.DEFAULT_SERVER_PORT
    val hostAddress = "$serverHost:$serverPort"

    val activePlayerId = myPlayerId ?: ""
    val myPlayer = gameState.players.find { it.id == activePlayerId }
    val hasSubmitted = myPlayer?.hasSubmitted == true

    val renderDraftScreen: @Composable (Screen.Draft, Modifier) -> Unit = { draftScreen, modifier ->
        DraftScreen(
            photos = draftPhotos,
            selectedSlotIds = selectedDraftSlots,
            players = gameState.players,
            hasSubmitted = hasSubmitted,
            submissionError = draftSubmissionError,
            onPhotoToggleSelect = { slotId ->
                selectedDraftSlots = if (slotId in selectedDraftSlots) {
                    selectedDraftSlots - slotId
                } else {
                    selectedDraftSlots + slotId
                }
            },
            onRequestPermission = {
                loadGalleryPhotos()
            },
            onRegenerateAllClick = {
                loadGalleryPhotos()
            },
            onRegenerateSelectedClick = {
                if (draftPhotos.any { it.uri != null }) {
                    regenerateSelectedGalleryPhotos()
                } else {
                    draftPhotos = draftPhotos.map { photo ->
                        if (photo.slotId in selectedDraftSlots) {
                            MockData.replaceDraftPhoto(photo)
                        } else {
                            photo
                        }
                    }
                    selectedDraftSlots = emptySet()
                }
            },
            onAcceptClick = {
                if (isUploadingDraft) return@DraftScreen
                val currentRoom = currentRoomCode ?: gameState.roomCode
                if (currentRoom.isNullOrBlank() || activePlayerId.isBlank()) {
                    draftSubmissionError = "Érvénytelen szoba vagy játékos azonosító"
                    return@DraftScreen
                }
                isUploadingDraft = true
                draftSubmissionError = null
                scope.launch(Dispatchers.IO) {
                    var uploadError: String? = null
                    try {
                        for (photo in draftPhotos) {
                            val bytes = photo.uri?.let { uri ->
                                MediaStoreHelper.readCompressedBytesFromUri(context, uri)
                                    ?: MediaStoreHelper.readBytesFromUri(context, uri)
                            } ?: MediaStoreHelper.createPlaceholderImageBytes(
                                imageNumber = photo.imageNumber,
                                colorIndex = photo.colorIndex,
                            )

                            val finalBytes = if (bytes.isEmpty()) {
                                MediaStoreHelper.createPlaceholderImageBytes(
                                    imageNumber = photo.imageNumber,
                                    colorIndex = photo.colorIndex,
                                )
                            } else {
                                bytes
                            }

                            val result = gameClient.uploadImage(
                                hostIp = serverHost,
                                port = serverPort,
                                roomCode = currentRoom,
                                playerId = activePlayerId,
                                imageBytes = finalBytes,
                            )
                            if (result.isFailure) {
                                uploadError = result.exceptionOrNull()?.localizedMessage
                                    ?: "Nem sikerült feltölteni a képet."
                                break
                            }
                        }

                        if (uploadError == null) {
                            if (!gameClient.submitDraft(activePlayerId)) {
                                uploadError = gameClient.clientError.value
                                    ?: "Nem sikerült elküldeni a kész jelzést."
                            }
                        }
                    } finally {
                        withContext(Dispatchers.Main) {
                            isUploadingDraft = false
                            draftSubmissionError = uploadError
                            if (uploadError == null) {
                                currentScreen = draftScreen.lobby
                            }
                        }
                    }
                }
            },
            onBackClick = { currentScreen = draftScreen.lobby },
            modifier = modifier,
        )
    }

    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        val screenModifier = Modifier.padding(innerPadding)

        when (gameState.phase) {
            GamePhase.GUESSING -> {
                if (gameState.currentRound != null) {
                    GuessingScreen(
                        hostAddress = hostAddress,
                        roomCode = currentRoomCode ?: gameState.roomCode ?: "",
                        roundInfo = gameState.currentRound!!,
                        players = gameState.players,
                        myPlayerId = activePlayerId,
                        onGuessSubmit = { guessedId ->
                            scope.launch(Dispatchers.IO) {
                                gameClient.submitGuess(activePlayerId, guessedId)
                            }
                        },
                        modifier = screenModifier,
                    )
                }
            }

            GamePhase.ROUND_RESULT -> {
                if (gameState.currentRound != null) {
                    RoundResultScreen(
                        hostAddress = hostAddress,
                        roomCode = currentRoomCode ?: gameState.roomCode ?: "",
                        roundInfo = gameState.currentRound!!,
                        players = gameState.players,
                        isHost = isHost,
                        onNextRoundClick = {
                            if (isHost) {
                                scope.launch(Dispatchers.IO) {
                                    gameClient.nextRound()
                                }
                            }
                        },
                        modifier = screenModifier,
                    )
                }
            }

            GamePhase.FINAL_RESULTS -> {
                if (isViewingLobbyAfterGame && activeLobby != null && !isHost) {
                    LobbyScreen(
                        isHost = false,
                        roomCode = currentRoomCode ?: gameState.roomCode ?: "",
                        isServerRunning = isConnected,
                        serverError = clientError,
                        players = gameState.players,
                        myPlayerHasSubmitted = hasSubmitted,
                        onSelectPhotosClick = {},
                        onStartGameClick = {},
                        onLeaveClick = leaveToHome,
                        isGameFinished = true,
                        modifier = screenModifier,
                    )
                } else {
                    FinalResultScreen(
                        players = gameState.players,
                        isHost = isHost,
                        onRestartClick = {
                            if (isHost) {
                                scope.launch(Dispatchers.IO) {
                                    gameClient.restartGame()
                                }
                            }
                        },
                        onBackToLobbyClick = {
                            isViewingLobbyAfterGame = true
                        },
                        onLeaveClick = leaveToHome,
                        modifier = screenModifier,
                    )
                }
            }

            GamePhase.DRAFT, GamePhase.LOBBY -> {
                when (val screen = currentScreen) {
                    Screen.Home -> {
                        HomeScreen(
                            playerName = playerName,
                            onPlayerNameChange = { playerName = it },
                            onHostClick = {
                                val displayName = playerName.trim()
                                if (displayName.isNotEmpty()) {
                                    val lobbyScreen = Screen.Lobby(
                                        isHost = true,
                                        roomName = "$displayName szobája",
                                        hostAddress = hostAddress,
                                    )
                                    currentScreen = lobbyScreen
                                    scope.launch(Dispatchers.IO) {
                                        gameClient.connect(serverHost, serverPort) {
                                            gameClient.createRoom(displayName)
                                        }
                                    }
                                }
                            },
                            onJoinClick = {
                                if (playerName.isNotBlank()) {
                                    currentScreen = Screen.Join
                                }
                            },
                            modifier = screenModifier,
                        )
                    }

                    Screen.Join -> {
                        JoinScreen(
                            onJoinClick = { code ->
                                val displayName = playerName.trim()
                                val lobbyScreen = Screen.Lobby(
                                    isHost = false,
                                    roomName = "Szoba $code",
                                    hostAddress = hostAddress,
                                )
                                currentScreen = lobbyScreen
                                scope.launch(Dispatchers.IO) {
                                    gameClient.connect(serverHost, serverPort) {
                                        gameClient.joinRoom(code, displayName)
                                    }
                                }
                            },
                            onBackClick = leaveToHome,
                            clientError = clientError,
                            modifier = screenModifier,
                        )
                    }

                    is Screen.Lobby -> {
                        LobbyScreen(
                            isHost = isHost,
                            roomCode = currentRoomCode ?: gameState.roomCode ?: "",
                            isServerRunning = isConnected,
                            serverError = clientError,
                            players = gameState.players,
                            myPlayerHasSubmitted = hasSubmitted,
                            onSelectPhotosClick = {
                                currentScreen = Screen.Draft(lobby = screen)
                            },
                            onStartGameClick = { totalRounds ->
                                if (isHost) {
                                    scope.launch(Dispatchers.IO) {
                                        gameClient.startGame(totalRounds)
                                    }
                                }
                            },
                            onLeaveClick = leaveToHome,
                            modifier = screenModifier,
                        )
                    }

                    is Screen.Draft -> {
                        renderDraftScreen(screen, screenModifier)
                    }
                }
            }
        }
    }
}
