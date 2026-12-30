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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.marcvinc.snapshotshuffle.model.Player
import com.marcvinc.snapshotshuffle.network.HostServer
import com.marcvinc.snapshotshuffle.ui.MockData
import com.marcvinc.snapshotshuffle.ui.Screen
import com.marcvinc.snapshotshuffle.ui.screens.HomeScreen
import com.marcvinc.snapshotshuffle.ui.screens.JoinScreen
import com.marcvinc.snapshotshuffle.ui.screens.LobbyScreen
import com.marcvinc.snapshotshuffle.ui.theme.SnapshotShuffleTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var hostServer: HostServer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hostServer = HostServer(cacheDir = cacheDir, port = 5000)
        enableEdgeToEdge()
        setContent {
            SnapshotShuffleTheme {
                SnapshotShuffleApp(hostServer = hostServer)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::hostServer.isInitialized) {
            hostServer.stop()
        }
    }
}

@Composable
private fun SnapshotShuffleApp(hostServer: HostServer) {
    val scope = rememberCoroutineScope()
    val isServerRunning by hostServer.isRunning.collectAsState()
    val serverError by hostServer.serverError.collectAsState()
    val gameState by hostServer.gameState.collectAsState()

    var currentScreen by remember { mutableStateOf<Screen>(Screen.Home) }
    var playerName by remember { mutableStateOf("") }
    var discoveredHosts by remember { mutableStateOf(MockData.hosts) }
    var isScanning by remember { mutableStateOf(false) }

    val leaveToHome: () -> Unit = {
        val leavingHostLobby = (currentScreen as? Screen.Lobby)?.isHost == true
        currentScreen = Screen.Home
        if (leavingHostLobby) {
            scope.launch(Dispatchers.IO) {
                hostServer.stop()
            }
        }
    }

    BackHandler(enabled = currentScreen != Screen.Home) {
        leaveToHome()
    }

    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        val screenModifier = Modifier.padding(innerPadding)

        when (val screen = currentScreen) {
            Screen.Home -> {
                HomeScreen(
                    playerName = playerName,
                    onPlayerNameChange = { playerName = it },
                    onHostClick = {
                        val displayName = playerName.trim().ifEmpty { "Host" }
                        val ip = HostServer.getLocalIpAddress() ?: "Nem található"
                        currentScreen = Screen.Lobby(
                            isHost = true,
                            roomName = "$displayName szobája",
                            hostAddress = "$ip:5000",
                        )
                        scope.launch(Dispatchers.IO) {
                            hostServer.start(
                                hostPlayerId = "host",
                                hostName = "$displayName (Host)",
                            )
                        }
                    },
                    onJoinClick = {
                        currentScreen = Screen.Join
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
                            // TODO: valódi LAN host-keresés bekötése
                            delay(600)
                            discoveredHosts = MockData.hosts
                            isScanning = false
                        }
                    },
                    onBackClick = leaveToHome,
                    modifier = screenModifier,
                )
            }

            is Screen.Lobby -> {
                val displayName = playerName.trim().ifEmpty {
                    if (screen.isHost) "Host" else "Játékos"
                }
                val players = if (screen.isHost) {
                    gameState.players
                } else {
                    MockData.players + Player(id = "me", name = "$displayName (Te)")
                }

                LobbyScreen(
                    isHost = screen.isHost,
                    roomName = screen.roomName,
                    hostAddress = screen.hostAddress,
                    isServerRunning = isServerRunning,
                    serverError = serverError,
                    players = players,
                    onStartGameClick = {
                        if (screen.isHost) {
                            scope.launch(Dispatchers.IO) {
                                hostServer.startGame()
                            }
                        }
                    },
                    onLeaveClick = leaveToHome,
                    modifier = screenModifier,
                )
            }
        }
    }
}