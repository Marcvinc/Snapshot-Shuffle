package com.marcvinc.snapshotshuffle.network

import io.ktor.server.application.*
import io.ktor.server.cio.*
import io.ktor.server.engine.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import io.ktor.websocket.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address
import java.net.NetworkInterface
import java.time.Duration
import java.util.concurrent.CopyOnWriteArraySet

class HostServer(private val port: Int = 5000) {

    private var server: ApplicationEngine? = null
    private val sessions = CopyOnWriteArraySet<DefaultWebSocketServerSession>()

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
