package com.marcvinc.snapshotshuffle.network

import com.marcvinc.snapshotshuffle.model.ClientMessage
import com.marcvinc.snapshotshuffle.model.GameState
import com.marcvinc.snapshotshuffle.model.ServerMessage
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

class GameClient {

    private val json = Json { ignoreUnknownKeys = true }

    private val client = HttpClient(CIO) {
        install(WebSockets)
    }

    private var session: DefaultClientWebSocketSession? = null

    private val _gameState = MutableStateFlow(GameState())
    val gameState: StateFlow<GameState> = _gameState.asStateFlow()

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _myPlayerId = MutableStateFlow<String?>(null)
    val myPlayerId: StateFlow<String?> = _myPlayerId.asStateFlow()

    private val _roomCode = MutableStateFlow<String?>(null)
    val roomCode: StateFlow<String?> = _roomCode.asStateFlow()

    private val _clientError = MutableStateFlow<String?>(null)
    val clientError: StateFlow<String?> = _clientError.asStateFlow()

    companion object {
        const val DEFAULT_SERVER_HOST = "89.168.74.136"
        const val DEFAULT_SERVER_PORT = 25565
    }

    /**
     * Csatlakozik a központi szerver WebSocket szolgáltatásához (`ws://<hostIp>:<port>/game`).
     */
    suspend fun connect(
        hostIp: String = DEFAULT_SERVER_HOST,
        port: Int = DEFAULT_SERVER_PORT,
        onConnected: (suspend () -> Unit)? = null,
    ) {
        _clientError.value = null
        try {
            client.webSocket(urlString = "ws://$hostIp:$port/game") {
                session = this
                _isConnected.value = true
                onConnected?.invoke()

                for (frame in incoming) {
                    if (frame is Frame.Text) {
                        val text = frame.readText()
                        try {
                            when (val serverMsg = json.decodeFromString<ServerMessage>(text)) {
                                is ServerMessage.RoomCreated -> {
                                    val created = serverMsg as ServerMessage.RoomCreated
                                    _roomCode.value = created.roomCode
                                    _myPlayerId.value = created.playerId
                                    _gameState.value = created.state
                                }
                                is ServerMessage.RoomJoined -> {
                                    val joined = serverMsg as ServerMessage.RoomJoined
                                    _roomCode.value = joined.roomCode
                                    _myPlayerId.value = joined.playerId
                                    _gameState.value = joined.state
                                }
                                is ServerMessage.StateUpdate -> {
                                    val update = serverMsg as ServerMessage.StateUpdate
                                    _gameState.value = update.state
                                }
                                is ServerMessage.Error -> {
                                    val err = serverMsg as ServerMessage.Error
                                    _clientError.value = err.message
                                }
                            }
                        } catch (e: Exception) {
                            _clientError.value = "Hiba az üzenet feldolgozásakor: ${e.localizedMessage}"
                        }
                    }
                }
            }
        } catch (e: Exception) {
            _clientError.value = "Szerver csatlakozási hiba: ${e.localizedMessage}"
        } finally {
            session = null
            _isConnected.value = false
            _gameState.value = GameState()
            _roomCode.value = null
            _myPlayerId.value = null
        }
    }

    /**
     * Lezárja az aktív WebSocket munkamenetet.
     */
    suspend fun disconnect() {
        try {
            session?.close()
        } catch (_: Exception) {
        } finally {
            session = null
            _isConnected.value = false
            _gameState.value = GameState()
            _roomCode.value = null
            _myPlayerId.value = null
            _clientError.value = null
        }
    }

    /**
     * Elküld egy [ClientMessage] típusú üzenetet a szervernek WebSocket-en keresztül.
     */
    suspend fun sendMessage(message: ClientMessage): Boolean {
        val currentSession = session ?: return false
        return try {
            val rawJson = json.encodeToString(message)
            currentSession.send(Frame.Text(rawJson))
            true
        } catch (e: Exception) {
            _clientError.value = "Üzenet küldési hiba: ${e.localizedMessage}"
            false
        }
    }

    // --- Segédfüggvények ClientMessage üzenetek küldéséhez ---

    suspend fun createRoom(playerName: String): Boolean {
        return sendMessage(ClientMessage.CreateRoom(playerName))
    }

    suspend fun joinRoom(roomCode: String, playerName: String): Boolean {
        return sendMessage(ClientMessage.JoinRoom(roomCode.uppercase().trim(), playerName))
    }

    suspend fun startGame(totalRounds: Int = 10): Boolean {
        return sendMessage(ClientMessage.StartGame(totalRounds))
    }

    suspend fun submitGuess(playerId: String, guessedPlayerId: String): Boolean {
        return sendMessage(ClientMessage.SubmitGuess(playerId, guessedPlayerId))
    }

    suspend fun submitDraft(playerId: String): Boolean {
        return sendMessage(ClientMessage.SubmitDraft(playerId))
    }

    suspend fun nextRound(): Boolean {
        return sendMessage(ClientMessage.NextRound)
    }

    suspend fun restartGame(): Boolean {
        return sendMessage(ClientMessage.RestartGame)
    }

    /**
     * Kép feltöltése a felhős szervernek (`POST /upload` multipart kérésként).
     */
    suspend fun uploadImage(
        hostIp: String = DEFAULT_SERVER_HOST,
        port: Int = DEFAULT_SERVER_PORT,
        roomCode: String,
        playerId: String,
        imageBytes: ByteArray
    ): Result<String> {
        return try {
            val response = client.post("http://$hostIp:$port/upload") {
                setBody(
                    MultiPartFormDataContent(
                        formData {
                            append("roomCode", roomCode)
                            append("playerId", playerId)
                            append(
                                key = "image",
                                value = imageBytes,
                                headers = Headers.build {
                                    append(HttpHeaders.ContentType, "image/jpeg")
                                    append(HttpHeaders.ContentDisposition, "filename=\"upload.jpg\"")
                                }
                            )
                        }
                    )
                )
            }

            if (response.status == HttpStatusCode.OK) {
                val responseBody = response.bodyAsText()
                val imageId = extractImageIdFromJson(responseBody)
                if (imageId != null) {
                    Result.success(imageId)
                } else {
                    Result.success(responseBody)
                }
            } else {
                Result.failure(Exception("Szerver hiba: ${response.status}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun close() {
        client.close()
    }

    private fun extractImageIdFromJson(jsonString: String): String? {
        return try {
            val element = json.parseToJsonElement(jsonString)
            if (element is JsonObject) {
                element["imageId"]?.jsonPrimitive?.content
            } else null
        } catch (_: Exception) {
            null
        }
    }
}
