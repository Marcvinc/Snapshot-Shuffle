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
import com.marcvinc.snapshotshuffle.model.GameState
import com.marcvinc.snapshotshuffle.model.Player
import com.marcvinc.snapshotshuffle.network.GameClient
import com.marcvinc.snapshotshuffle.network.HostServer
import com.marcvinc.snapshotshuffle.network.LanDiscovery
import com.marcvinc.snapshotshuffle.ui.DiscoveredHost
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

class MainActivity : ComponentActivity() {

    private lateinit var hostServer: HostServer
    private val gameClient = GameClient()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hostServer = HostServer(cacheDir = cacheDir, port = 5000)
        enableEdgeToEdge()
        setContent {
            SnapshotShuffleTheme {
                SnapshotShuffleApp(hostServer = hostServer, gameClient = gameClient)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::hostServer.isInitialized) {
            hostServer.stop()
        }
        gameClient.close()
    }
}

@Composable
private fun SnapshotShuffleApp(hostServer: HostServer, gameClient: GameClient) {
    val scope = rememberCoroutineScope()
    val isServerRunning by hostServer.isRunning.collectAsState()
    val serverError by hostServer.serverError.collectAsState()

    val hostGameState by hostServer.gameState.collectAsState()
    val clientGameState by gameClient.gameState.collectAsState()
    val isConnected by gameClient.isConnected.collectAsState()
    val clientError by gameClient.clientError.collectAsState()

    var currentScreen by remember { mutableStateOf<Screen>(Screen.Home) }
    var playerName by remember { mutableStateOf("") }
    var discoveredHosts by remember { mutableStateOf(emptyList<DiscoveredHost>()) }
    var isScanning by remember { mutableStateOf(false) }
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
    val isHost = activeLobby?.isHost == true

    val gameState = when {
        activeLobby == null -> GameState()
        isHost -> hostGameState
        else -> clientGameState
    }
    LaunchedEffect(gameState.phase) {
        if (gameState.phase == GamePhase.LOBBY) {
            isViewingLobbyAfterGame = false
        }
    }
    val guestPlayerId = remember { "guest_${java.util.UUID.randomUUID().toString().takeLast(6)}" }
    val myPlayerId = if (isHost) "host" else guestPlayerId

    // Keep the connection key stable while navigating between the lobby and draft screens.
    LaunchedEffect(activeLobby?.hostAddress) {
        if (activeLobby != null && !isHost) {
            val parts = activeLobby.hostAddress.split(":")
            val ip = parts[0]
            val port = parts.getOrNull(1)?.toIntOrNull() ?: 5000
            scope.launch(Dispatchers.IO) {
                gameClient.connect(ip, port)
            }
        }
    }

    // Csatlakozás után Join üzenet küldése
    LaunchedEffect(isConnected) {
        if (isConnected && !isHost) {
            val displayName = playerName.trim()
            if (displayName.isNotEmpty()) {
                scope.launch {
                    gameClient.join(myPlayerId, displayName)
                }
            }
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
        val leavingHostLobby = activeLobby?.isHost == true
        val leavingGuestLobby = activeLobby?.isHost == false
        currentScreen = Screen.Home
        if (leavingHostLobby) {
            scope.launch(Dispatchers.IO) {
                hostServer.stop()
            }
        } else if (leavingGuestLobby) {
            scope.launch(Dispatchers.IO) {
                gameClient.disconnect()
            }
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

    val hostAddress = when (val s = currentScreen) {
        is Screen.Lobby -> s.hostAddress
        is Screen.Draft -> s.lobby.hostAddress
        else -> HostServer.getLocalIpAddress()?.let { "$it:5000" } ?: "127.0.0.1:5000"
    }
    val myPlayer = gameState.players.find { it.id == myPlayerId }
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
                isUploadingDraft = true
                draftSubmissionError = null
                scope.launch(Dispatchers.IO) {
                    val playerId = myPlayerId
                    val parts = draftScreen.lobby.hostAddress.split(":")
                    val ip = parts[0]
                    val port = parts.getOrNull(1)?.toIntOrNull() ?: 5000

                    var uploadError: String? = null
                    try {
                        for (photo in draftPhotos) {
                            val bytes = photo.uri?.let { uri ->
                                MediaStoreHelper.readCompressedBytesFromUri(context, uri)
                            } ?: if (photo.uri == null) {
                                MediaStoreHelper.createPlaceholderImageBytes(
                                    imageNumber = photo.imageNumber,
                                    colorIndex = photo.colorIndex,
                                )
                            } else {
                                null
                            }

                            if (bytes == null) {
                                uploadError = "Nem sikerült beolvasni az egyik kiválasztott képet."
                                break
                            }

                            if (isHost) {
                                hostServer.registerUpload(playerId, bytes)
                            } else {
                                val result = gameClient.uploadImage(ip, port, playerId, bytes)
                                if (result.isFailure) {
                                    uploadError = result.exceptionOrNull()?.localizedMessage
                                        ?: "Nem sikerült feltölteni a képet."
                                    break
                                }
                            }
                        }

                        if (uploadError == null) {
                            if (isHost) {
                                hostServer.submitDraft(playerId)
                            } else if (!gameClient.submitDraft(playerId)) {
                                uploadError = gameClient.clientError.value
                                    ?: "Nem sikerült elküldeni a kész jelzést."
                            }
                        }
                    } finally {
                        kotlinx.coroutines.withContext(Dispatchers.Main) {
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
                        roundInfo = gameState.currentRound!!,
                        players = gameState.players,
                        myPlayerId = myPlayerId,
                        onGuessSubmit = { guessedId ->
                            scope.launch(Dispatchers.IO) {
                                if (isHost) {
                                    hostServer.submitGuess(myPlayerId, guessedId)
                                } else {
                                    gameClient.submitGuess(myPlayerId, guessedId)
                                }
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
                        roundInfo = gameState.currentRound!!,
                        players = gameState.players,
                        isHost = isHost,
                        onNextRoundClick = {
                            scope.launch(Dispatchers.IO) {
                                if (isHost) {
                                    hostServer.nextRound()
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
                        roomName = activeLobby.roomName,
                        hostAddress = activeLobby.hostAddress,
                        isServerRunning = isConnected,
                        serverError = null,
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
                            scope.launch(Dispatchers.IO) {
                                if (isHost) {
                                    hostServer.restartGame()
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
                                    val ip = HostServer.getLocalIpAddress() ?: "Nem található"
                                    currentScreen = Screen.Lobby(
                                        isHost = true,
                                        roomName = "$displayName szobája",
                                        hostAddress = "$ip:5000",
                                    )
                                    scope.launch(Dispatchers.IO) {
                                        hostServer.start(
                                            hostPlayerId = "host",
                                            hostName = displayName,
                                            discoveryRoomName = "$displayName szobája",
                                        )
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
                            hosts = discoveredHosts,
                            isScanning = isScanning,
                            onHostSelected = { host ->
                                currentScreen = Screen.Lobby(
                                    isHost = false,
                                    roomName = host.name,
                                    hostAddress = "${host.ipAddress}:${host.port}",
                                )
                            },
                            onRefreshClick = {
                                scope.launch {
                                    isScanning = true
                                    discoveredHosts = LanDiscovery.discoverHosts(context, timeoutMillis = 2000)
                                    isScanning = false
                                }
                            },
                            onBackClick = leaveToHome,
                            clientError = clientError,
                            modifier = screenModifier,
                        )
                    }

                    is Screen.Lobby -> {
                        val players = gameState.players

                        LobbyScreen(
                            isHost = screen.isHost,
                            roomName = screen.roomName,
                            hostAddress = screen.hostAddress,
                            isServerRunning = isServerRunning,
                            serverError = serverError,
                            players = players,
                            myPlayerHasSubmitted = hasSubmitted,
                            onSelectPhotosClick = {
                                currentScreen = Screen.Draft(lobby = screen)
                            },
                            onStartGameClick = { totalRounds ->
                                if (screen.isHost) {
                                    scope.launch(Dispatchers.IO) {
                                        hostServer.startGame(totalRounds)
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