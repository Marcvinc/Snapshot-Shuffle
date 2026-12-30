package com.marcvinc.snapshotshuffle.network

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

class HostServer(
    private val cacheDir: File,
    private val port: Int = 5000) {

    private var server: ApplicationEngine? = null
    private val sessions = CopyOnWriteArraySet<DefaultWebSocketServerSession>()

    //Beérkezett képek mentése játék idejére
    private val imagesDir = File(cacheDir, "uploaded_images").apply {
        if(!exists()) mkdirs()
    }
    private val _isRunning = MutableStateFlow(false)
    val isRunning = _isRunning.asStateFlow()

    fun start() {
        if (server != null) return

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
                        // Értesítjük a szobát, hogy valaki feltöltött egy képet
                        broadcast("""{"type":"IMAGE_UPLOADED","playerId":"${playerId ?: "unknown"}","imageId":"$savedImageId"}""")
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
                        send(Frame.Text("""{"type":"CONNECTED","message":"Üdv a szobában!"}"""))
                        for (frame in incoming) {
                            if (frame is Frame.Text) {
                                val text = frame.readText()
                                // Később itt dolgozzuk fel a ClientMessage-eket
                                broadcast(text)
                            }
                        }
                    } finally {
                        sessions.remove(this)
                    }
                }
            }
        }.start(wait = false)

        _isRunning.value = true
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
        server?.stop(gracePeriodMillis = 500, timeoutMillis = 1000)
        server = null
        sessions.clear()
        _isRunning.value = false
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
