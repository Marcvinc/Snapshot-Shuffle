package com.marcvinc.snapshotshuffle.network

import com.marcvinc.snapshotshuffle.game.GameEngine
import com.marcvinc.snapshotshuffle.model.ClientMessage
import com.marcvinc.snapshotshuffle.model.GamePhase
import com.marcvinc.snapshotshuffle.model.GameState
import com.marcvinc.snapshotshuffle.model.ServerMessage
import io.ktor.http.*
import io.ktor.http.content.*
import io.ktor.server.application.*
import io.ktor.server.cio.*
import io.ktor.server.engine.*
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import io.ktor.websocket.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.NetworkInterface
import java.time.Duration
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
class HostServer(
    private val cacheDir: File,
    private val port: Int = 5000) {

    private var server: ApplicationEngine? = null
    private val sessions = CopyOnWriteArraySet<DefaultWebSocketServerSession>()
    private val sessionPlayers = ConcurrentHashMap<DefaultWebSocketServerSession, String>()
    private val timerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var roundTimerJob: Job? = null
    private var scheduledRoundDeadlineEpochMillis = 0L

    private val gameEngine = GameEngine()
    val gameState = gameEngine.state
    private val json = Json { ignoreUnknownKeys = true }

    //Beérkezett képek mentése játék idejére
    private val imagesDir = File(cacheDir, "uploaded_images").apply {
        if(!exists()) mkdirs()
    }
    private val lifecycleLock = Any()

    private val _isRunning = MutableStateFlow(false)
    val isRunning = _isRunning.asStateFlow()

    private val _serverError = MutableStateFlow<String?>(null)
    val serverError = _serverError.asStateFlow()

    private var udpSocket: DatagramSocket? = null
    private var roomNameForDiscovery: String = "Snapshot Shuffle szoba"

    private fun startUdpDiscoveryListener(roomName: String) {
        roomNameForDiscovery = roomName
        try {
            val discoverySocket = DatagramSocket(LanDiscovery.DISCOVERY_PORT).apply {
                broadcast = true
            }
            udpSocket = discoverySocket
            Thread({
                val buffer = ByteArray(1024)
                val packet = DatagramPacket(buffer, buffer.size)
                while (!discoverySocket.isClosed) {
                    try {
                        discoverySocket.receive(packet)
                        val msg = String(packet.data, 0, packet.length).trim()
                        if (msg == "SNAPSHOT_SHUFFLE_DISCOVER") {
                            val playerCount = gameState.value.players.size.coerceAtLeast(1)
                            val responseMsg = "SNAPSHOT_SHUFFLE_HOST|$roomNameForDiscovery|$port|$playerCount"
                            val responseData = responseMsg.toByteArray()
                            val replyPacket = DatagramPacket(
                                responseData,
                                responseData.size,
                                packet.address,
                                packet.port,
                            )
                            discoverySocket.send(replyPacket)
                        }
                    } catch (_: Exception) {
                        break
                    }
                }
            }, "SnapshotShuffleDiscovery").apply {
                isDaemon = true
                start()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun start(
        hostPlayerId: String? = null,
        hostName: String? = null,
        discoveryRoomName: String? = null,
    ) {
        synchronized(lifecycleLock) {
            if (server != null) return
            _serverError.value = null
            if (hostPlayerId != null && hostName != null) {
                clearUploadedImages()
                gameEngine.clear()
                gameEngine.joinPlayer(hostPlayerId, hostName)
            }
            try {
                server = embeddedServer(CIO, port = port, host = "0.0.0.0") {
            install(WebSockets) {
                pingPeriod = Duration.ofSeconds(15)
                timeout = Duration.ofSeconds(15)
                maxFrameSize = Long.MAX_VALUE
                masking = false
            }

            routing {
                // Gyors teszteléshez böngészőből: http://<IP>:5000/ping
                get("/ping") {
                    call.respondText("Snapshot Shuffle Host OK!")
                }

                //Képupload client->host
                post("/upload"){
                    val multipart = call.receiveMultipart()
                    var savedImageId: String? = null
                    var playerId: String? = null

                    multipart.forEachPart { part ->
                        when (part) {
                            is PartData.FormItem -> {
                                if (part.name == "playerId") {
                                    playerId = part.value
                                }
                            }
                            is PartData.FileItem -> {
                                val imageId = UUID.randomUUID().toString()
                                val file = File(imagesDir, "$imageId.jpg")
                                try {
                                    part.streamProvider().use { input ->
                                        file.outputStream().use { output ->
                                            input.copyTo(output)
                                        }
                                    }
                                    savedImageId = imageId
                                } catch (e: Exception) {
                                    file.delete()
                                    throw e
                                }
                            }
                            else -> Unit
                        }
                        part.dispose()
                    }

                    if (savedImageId != null) {
                        val finalPlayerId = playerId
                        if (!finalPlayerId.isNullOrBlank()) {
                            val previousState = gameEngine.state.value
                            val newState = gameEngine.registerUpload(finalPlayerId, savedImageId!!)
                            if (newState != previousState) {
                                broadcastState(newState)
                            }
                        }
                        call.respond(HttpStatusCode.OK, """{"imageId":"$savedImageId"}""")
                    } else {
                        call.respond(HttpStatusCode.BadRequest, "Nem érkezett képfájl")
                    }
                }

                //Kép lekérése (host -> all client)
                get("/images/{id}") {
                    val id = call.parameters["id"]
                    val isValidId = !id.isNullOrBlank() &&
                        !id.contains("/") &&
                        !id.contains("\\") &&
                        !id.contains("..")
                    val file = if (isValidId) File(imagesDir, "$id.jpg") else null
                    if (file != null && file.exists()) {
                        call.respondFile(file)
                    } else {
                        call.respond(HttpStatusCode.NotFound, "Kép nem található")
                    }
                }
                // Kliensek csatlakozása WebSocketen
                webSocket("/game") {
                    sessions.add(this)
                    try {
                        // Csatlakozáskor egyből megkapja az aktuális állapotot
                        sendState(this, gameEngine.state.value)
                        for (frame in incoming) {
                            if (frame is Frame.Text) {
                                val text = frame.readText()
                                handleClientMessage(this, text)
                            }
                        }
                    } finally {
                        sessions.remove(this)
                        val playerId = sessionPlayers.remove(this)
                        if (playerId != null && !sessionPlayers.containsValue(playerId)) {
                            broadcastState(gameEngine.leavePlayer(playerId))
                        }
                    }
                }
            }
                }.start(wait = false)

            startUdpDiscoveryListener(discoveryRoomName ?: hostName ?: "Host szobája")
                _isRunning.value = true
            } catch (e: Exception) {
                server = null
                _isRunning.value = false
                _serverError.value = e.message ?: "Nem sikerült elindítani a szervert"
            }
        }
    }

    suspend fun startGame(totalRounds: Int = 10) {
        val newState = gameEngine.startGame(totalRounds)
        broadcastState(newState)
    }

    suspend fun registerUpload(playerId: String, imageBytes: ByteArray): String {
        val imageId = UUID.randomUUID().toString()
        val file = File(imagesDir, "$imageId.jpg")
        file.writeBytes(imageBytes)
        val previousState = gameEngine.state.value
        val newState = gameEngine.registerUpload(playerId, imageId)
        if (newState != previousState) {
            broadcastState(newState)
        }
        return imageId
    }

    suspend fun submitDraft(playerId: String) {
        val newState = gameEngine.submitDraft(playerId)
        broadcastState(newState)
    }

    suspend fun submitGuess(playerId: String, guessedPlayerId: String) {
        val newState = gameEngine.submitGuess(playerId, guessedPlayerId)
        broadcastState(newState)
    }

    suspend fun nextRound() {
        val newState = gameEngine.nextRound()
        broadcastState(newState)
    }

    suspend fun restartGame() {
        clearUploadedImages()
        val newState = gameEngine.restartGame()
        broadcastState(newState)
    }

    private suspend fun handleClientMessage(session: DefaultWebSocketServerSession, rawJson: String) {
        try {
            val msg = json.decodeFromString<ClientMessage>(rawJson)
            val newState = when (msg) {
                is ClientMessage.CreateRoom -> {
                    val createMsg = msg as ClientMessage.CreateRoom
                    gameEngine.joinPlayer("host", createMsg.playerName)
                }
                is ClientMessage.JoinRoom -> {
                    val joinMsg = msg as ClientMessage.JoinRoom
                    val joinedState = gameEngine.joinPlayer(joinMsg.playerName, joinMsg.playerName)
                    if (
                        joinedState.phase == GamePhase.LOBBY &&
                        joinedState.players.any { it.name == joinMsg.playerName }
                    ) {
                        sessionPlayers[session] = joinMsg.playerName
                    }
                    joinedState
                }
                is ClientMessage.StartGame -> {
                    val startMsg = msg as ClientMessage.StartGame
                    gameEngine.startGame(startMsg.totalRounds)
                }
                is ClientMessage.SubmitGuess -> {
                    val guessMsg = msg as ClientMessage.SubmitGuess
                    gameEngine.submitGuess(guessMsg.playerId, guessMsg.guessedPlayerId)
                }
                is ClientMessage.SubmitDraft -> {
                    val draftMsg = msg as ClientMessage.SubmitDraft
                    gameEngine.submitDraft(draftMsg.playerId)
                }
                is ClientMessage.NextRound -> gameEngine.nextRound()
                is ClientMessage.RestartGame -> gameEngine.restartGame()
            }
            broadcastState(newState)
        } catch (e: Exception) {
            val err = ServerMessage.Error(e.message ?: "Érvénytelen üzenet")
            session.send(Frame.Text(json.encodeToString<ServerMessage>(err)))
        }
    }

    private suspend fun sendState(session: DefaultWebSocketServerSession, state: GameState) {
        val payload = json.encodeToString<ServerMessage>(ServerMessage.StateUpdate(state))
        session.send(Frame.Text(payload))
    }

    private suspend fun broadcastState(state: GameState) {
        updateVotingTimer(state)
        val payload = json.encodeToString<ServerMessage>(ServerMessage.StateUpdate(state))
        broadcast(payload)
    }

    @Synchronized
    private fun updateVotingTimer(state: GameState) {
        val deadline = state.currentRound?.votingDeadlineEpochMillis ?: 0L
        if (state.phase != GamePhase.GUESSING || deadline <= 0L) {
            roundTimerJob?.cancel()
            roundTimerJob = null
            scheduledRoundDeadlineEpochMillis = 0L
            return
        }
        if (deadline == scheduledRoundDeadlineEpochMillis) return

        roundTimerJob?.cancel()
        scheduledRoundDeadlineEpochMillis = deadline
        roundTimerJob = timerScope.launch {
            delay((deadline - System.currentTimeMillis()).coerceAtLeast(0L))
            val finishedState = gameEngine.finishGuessingRound()
            synchronized(this@HostServer) {
                if (scheduledRoundDeadlineEpochMillis == deadline) {
                    roundTimerJob = null
                    scheduledRoundDeadlineEpochMillis = 0L
                }
            }
            if (finishedState.phase == GamePhase.ROUND_RESULT) {
                broadcastState(finishedState)
            }
        }
    }


    suspend fun broadcast(message: String) {
        val deadSessions = mutableListOf<DefaultWebSocketServerSession>()
        sessions.forEach { session ->
            try {
                session.send(Frame.Text(message))
            } catch (_: Exception) {
                // Ha egy kliens közben lecsatlakozott, eltávolítjuk
                deadSessions.add(session)
            }
        }
        deadSessions.forEach { session ->
            sessions.remove(session)
            sessionPlayers.remove(session)
        }
    }

    private fun clearUploadedImages() {
        try {
            imagesDir.listFiles()?.forEach { file ->
                file.delete()
            }
            if (!imagesDir.exists()) {
                imagesDir.mkdirs()
            }
        } catch (_: Exception) {
        }
    }

    fun stop() {
        synchronized(lifecycleLock) {
            roundTimerJob?.cancel()
            roundTimerJob = null
            scheduledRoundDeadlineEpochMillis = 0L
            try {
                udpSocket?.close()
            } catch (_: Exception) {}
            udpSocket = null
            server?.stop(gracePeriodMillis = 500, timeoutMillis = 1000)
            server = null
            sessions.clear()
            sessionPlayers.clear()
            clearUploadedImages()
            gameEngine.clear()
            _isRunning.value = false
            _serverError.value = null
        }
    }

    companion object {
        fun getLocalIpAddress(): String? {
            return try {
                NetworkInterface.getNetworkInterfaces().toList()
                    .asSequence()
                    .filter { it.isUp && !it.isLoopback }
                    .flatMap { it.inetAddresses.toList().asSequence() }
                    .filterIsInstance<Inet4Address>()
                    .firstOrNull { !it.isLoopbackAddress }
                    ?.hostAddress
            } catch (_: Exception) {
                null
            }
        }
    }
}
