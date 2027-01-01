package com.marcvinc.snapshotshuffle.server

import com.marcvinc.snapshotshuffle.model.ClientMessage
import com.marcvinc.snapshotshuffle.model.ServerMessage
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.http.content.streamProvider
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.respond
import io.ktor.server.response.respondFile
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import io.ktor.websocket.send
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

fun main() {
    val port = System.getenv("PORT")?.toIntOrNull() ?: 25565
    val dataDir = File("server_data").apply { if (!exists()) mkdirs() }
    val json = Json { ignoreUnknownKeys = true }

    println("==================================================")
    println("Snapshot Shuffle Cloud Server elindult porton: $port")
    println("==================================================")

    embeddedServer(CIO, port = port, host = "0.0.0.0") {
        install(WebSockets) {
            pingPeriodMillis = 15_000L
            timeoutMillis = 15_000L
            maxFrameSize = Long.MAX_VALUE
            masking = false
        }

        routing {
            get("/ping") {
                call.respondText("Snapshot Shuffle Cloud Server OK!")
            }

            post("/upload") {
                val multipart = call.receiveMultipart()
                var roomCode: String? = null
                var playerId: String? = null
                var imageBytes: ByteArray? = null

                multipart.forEachPart { part ->
                    when (part) {
                        is PartData.FormItem -> {
                            when (part.name) {
                                "roomCode" -> roomCode = part.value.uppercase().trim()
                                "playerId" -> playerId = part.value
                            }
                        }
                        is PartData.FileItem -> {
                            imageBytes = part.streamProvider().use { it.readBytes() }
                        }
                        else -> Unit
                    }
                    part.dispose()
                }

                val currentRoomCode = roomCode
                val currentPlayerId = playerId
                val currentImageBytes = imageBytes

                if (currentRoomCode.isNullOrBlank() || currentPlayerId.isNullOrBlank() || currentImageBytes == null) {
                    call.respond(HttpStatusCode.BadRequest, "Hiányzó paraméterek (roomCode, playerId, image)")
                    return@post
                }

                val room = RoomManager.getRoom(currentRoomCode)
                if (room == null) {
                    call.respond(HttpStatusCode.NotFound, "Nem található a megadott szobakód: $currentRoomCode")
                    return@post
                }

                val imageId = room.registerUpload(currentPlayerId, currentImageBytes)
                if (imageId != null) {
                    room.broadcastState(room.gameState.value)
                    call.respond(HttpStatusCode.OK, """{"imageId":"$imageId"}""")
                } else {
                    call.respond(HttpStatusCode.InternalServerError, "Nem sikerült elmenteni a képet")
                }
            }

            get("/images/{roomCode}/{id}") {
                val roomCode = call.parameters["roomCode"]?.uppercase()?.trim()
                val id = call.parameters["id"]
                if (roomCode.isNullOrBlank() || id.isNullOrBlank() || id.contains("/") || id.contains("\\") || id.contains("..")) {
                    call.respond(HttpStatusCode.BadRequest, "Érvénytelen kérés")
                    return@get
                }

                val room = RoomManager.getRoom(roomCode)
                val file = if (room != null) File(room.imagesDir, "$id.jpg") else null
                if (file != null && file.exists()) {
                    call.respondFile(file)
                } else {
                    call.respond(HttpStatusCode.NotFound, "A kép nem található")
                }
            }

            webSocket("/game") {
                var currentRoom: Room? = null
                var currentPlayerId: String? = null

                try {
                    for (frame in incoming) {
                        if (frame is Frame.Text) {
                            val text = frame.readText()
                            try {
                                when (val msg = json.decodeFromString<ClientMessage>(text)) {
                                    is ClientMessage.CreateRoom -> {
                                        val (room, hostId) = RoomManager.createRoom(dataDir, msg.playerName)
                                        currentRoom = room
                                        currentPlayerId = hostId
                                        val state = room.joinPlayer(this, hostId, msg.playerName)
                                        val response = ServerMessage.RoomCreated(
                                            roomCode = room.roomCode,
                                            playerId = hostId,
                                            state = state,
                                        )
                                        send(Frame.Text(json.encodeToString<ServerMessage>(response)))
                                    }

                                    is ClientMessage.JoinRoom -> {
                                        val room = RoomManager.getRoom(msg.roomCode)
                                        if (room == null) {
                                            val err = ServerMessage.Error("Nem található szoba a megadott kód alapján: ${msg.roomCode}")
                                            send(Frame.Text(json.encodeToString<ServerMessage>(err)))
                                        } else {
                                            val guestPlayerId = "guest_${UUID.randomUUID().toString().takeLast(8)}"
                                            currentRoom = room
                                            currentPlayerId = guestPlayerId
                                            val state = room.joinPlayer(this, guestPlayerId, msg.playerName)
                                            val response = ServerMessage.RoomJoined(
                                                roomCode = room.roomCode,
                                                playerId = guestPlayerId,
                                                state = state,
                                            )
                                            send(Frame.Text(json.encodeToString<ServerMessage>(response)))
                                        }
                                    }

                                    else -> {
                                        val room = currentRoom
                                        if (room != null) {
                                            room.handleMessage(this, msg)
                                        } else {
                                            val err = ServerMessage.Error("Előbb hozz létre vagy csatlakozz egy szobához!")
                                            send(Frame.Text(json.encodeToString<ServerMessage>(err)))
                                        }
                                    }
                                }
                            } catch (e: Exception) {
                                val err = ServerMessage.Error("Hiba az üzenet feldolgozásakor: ${e.message}")
                                send(Frame.Text(json.encodeToString<ServerMessage>(err)))
                            }
                        }
                    }
                } finally {
                    val room = currentRoom
                    if (room != null) {
                        room.leaveSession(this)
                        RoomManager.removeRoomIfEmpty(room.roomCode)
                    }
                }
            }
        }
    }.start(wait = true)
}
