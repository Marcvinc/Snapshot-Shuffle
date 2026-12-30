package com.marcvinc.snapshotshuffle.network

import com.marcvinc.snapshotshuffle.game.GameEngine
import com.marcvinc.snapshotshuffle.model.ClientMessage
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.time.Duration
import java.util.UUID
import java.util.concurrent.CopyOnWriteArraySet
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
class HostServer(
    private val cacheDir: File,
    private val port: Int = 5000) {

    private var server: ApplicationEngine? = null
    private val sessions = CopyOnWriteArraySet<DefaultWebSocketServerSession>()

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

    fun start(hostPlayerId: String? = null, hostName: String? = null) {
        synchronized(lifecycleLock) {
            if (server != null) return
            _serverError.value = null
            if (hostPlayerId != null && hostName != null) {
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
                                val bytes = part.streamProvider().readBytes()
                                file.writeBytes(bytes)
                                savedImageId = imageId
                            }
                            else -> Unit
                        }
                        part.dispose()
                    }

                    if (savedImageId != null) {
                        val finalPlayerId = playerId
                        if (!finalPlayerId.isNullOrBlank()) {
                            val newState = gameEngine.registerUpload(finalPlayerId, savedImageId!!)
                            broadcastState(newState)
                        }
                        call.respond(HttpStatusCode.OK, """{"imageId":"$savedImageId"}""")
                    } else {
                        call.respond(HttpStatusCode.BadRequest, "Nem érkezett képfájl")
                    }
                }

                //Kép lekérése (host -> all client)
                get("/images/{id}") {
                    val id = call.parameters["id"]
                    val file = File(imagesDir, "$id.jpg")
                    if (id != null && file.exists()) {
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
                                handleClientMessage(this, frame.readText())
                            }
                        }
                    } finally {
                        sessions.remove(this)
                    }
                }
            }
                }.start(wait = false)

                _isRunning.value = true
            } catch (e: Exception) {
                server = null
                _isRunning.value = false
                _serverError.value = e.message ?: "Nem sikerült elindítani a szervert"
            }
        }
    }

    suspend fun startGame() {
        val newState = gameEngine.startUploading()
        broadcastState(newState)
    }

    private suspend fun handleClientMessage(session: DefaultWebSocketServerSession, rawJson: String) {
        try {
            val msg = json.decodeFromString<ClientMessage>(rawJson)
            val newState = when (msg) {
                is ClientMessage.Join -> gameEngine.joinPlayer(msg.playerId, msg.name)
                is ClientMessage.StartGame -> gameEngine.startUploading()
                is ClientMessage.SubmitGuess -> gameEngine.submitGuess(msg.playerId, msg.guessedPlayerId)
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
        val payload = json.encodeToString<ServerMessage>(ServerMessage.StateUpdate(state))
        broadcast(payload)
    }


    suspend fun broadcast(message: String) {
        val frame = Frame.Text(message)
        sessions.forEach { session ->
            try {
                session.send(frame)
            } catch (_: Exception) {
                // Ha egy kliens közben lecsatlakozott
            }
        }
    }

    fun stop() {
        synchronized(lifecycleLock) {
            server?.stop(gracePeriodMillis = 500, timeoutMillis = 1000)
            server = null
            sessions.clear()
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
