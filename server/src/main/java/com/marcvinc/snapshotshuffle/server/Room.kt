package com.marcvinc.snapshotshuffle.server

import com.marcvinc.snapshotshuffle.game.GameEngine
import com.marcvinc.snapshotshuffle.model.ClientMessage
import com.marcvinc.snapshotshuffle.model.GamePhase
import com.marcvinc.snapshotshuffle.model.GameState
import com.marcvinc.snapshotshuffle.model.ServerMessage
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.websocket.Frame
import io.ktor.websocket.send
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet

class Room(
    val roomCode: String,
    baseDataDir: File,
) {
    val gameEngine = GameEngine(roomCode = roomCode)
    val gameState get() = gameEngine.state

    val sessions = CopyOnWriteArraySet<DefaultWebSocketServerSession>()
    val sessionPlayers = ConcurrentHashMap<DefaultWebSocketServerSession, String>()

    private val timerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var roundTimerJob: Job? = null
    private var scheduledRoundDeadlineEpochMillis = 0L

    private val json = Json { ignoreUnknownKeys = true }

    val imagesDir = File(baseDataDir, "images_$roomCode").apply {
        if (!exists()) mkdirs()
    }

    suspend fun joinPlayer(session: DefaultWebSocketServerSession, playerId: String, playerName: String): GameState {
        sessions.add(session)
        sessionPlayers[session] = playerId
        val newState = gameEngine.joinPlayer(playerId, playerName)
        broadcastState(newState)
        return newState
    }

    suspend fun leaveSession(session: DefaultWebSocketServerSession) {
        sessions.remove(session)
        val playerId = sessionPlayers.remove(session)
        if (playerId != null && !sessionPlayers.containsValue(playerId)) {
            val newState = gameEngine.leavePlayer(playerId)
            broadcastState(newState)
        }
    }

    fun hasPlayer(playerId: String): Boolean {
        return sessionPlayers.containsValue(playerId) || gameState.value.players.any { it.id == playerId }
    }

    fun registerUpload(playerId: String, imageBytes: ByteArray): String? {
        val imageId = UUID.randomUUID().toString()
        val file = File(imagesDir, "$imageId.jpg")
        file.writeBytes(imageBytes)
        gameEngine.registerUpload(playerId, imageId)
        return imageId
    }

    suspend fun handleMessage(session: DefaultWebSocketServerSession, msg: ClientMessage) {
        val newState = when (msg) {
            is ClientMessage.StartGame -> gameEngine.startGame(msg.totalRounds)
            is ClientMessage.SubmitGuess -> gameEngine.submitGuess(msg.playerId, msg.guessedPlayerId)
            is ClientMessage.SubmitDraft -> gameEngine.submitDraft(msg.playerId)
            is ClientMessage.NextRound -> gameEngine.nextRound()
            is ClientMessage.RestartGame -> {
                clearUploadedImages()
                gameEngine.restartGame()
            }
            else -> gameEngine.state.value
        }
        broadcastState(newState)
    }

    suspend fun broadcastState(state: GameState) {
        updateVotingTimer(state)
        val payload = json.encodeToString<ServerMessage>(ServerMessage.StateUpdate(state))
        broadcast(payload)
    }

    suspend fun broadcast(message: String) {
        val deadSessions = mutableListOf<DefaultWebSocketServerSession>()
        sessions.forEach { session ->
            try {
                session.send(Frame.Text(message))
            } catch (_: Exception) {
                deadSessions.add(session)
            }
        }
        deadSessions.forEach { session ->
            sessions.remove(session)
            sessionPlayers.remove(session)
        }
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
            synchronized(this@Room) {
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

    fun clearUploadedImages() {
        try {
            imagesDir.listFiles()?.forEach { it.delete() }
        } catch (_: Exception) {}
    }

    fun cleanup() {
        roundTimerJob?.cancel()
        roundTimerJob = null
        clearUploadedImages()
        try {
            imagesDir.delete()
        } catch (_: Exception) {}
        sessions.clear()
        sessionPlayers.clear()
        gameEngine.clear()
    }
}
