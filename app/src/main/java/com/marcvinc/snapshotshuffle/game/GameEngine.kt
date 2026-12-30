package com.marcvinc.snapshotshuffle.game

import com.marcvinc.snapshotshuffle.model.GamePhase
import com.marcvinc.snapshotshuffle.model.GameState
import com.marcvinc.snapshotshuffle.model.Player
import com.marcvinc.snapshotshuffle.model.RoundInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class UploadedPhoto(
    val imageId: String,
    val ownerPlayerId: String
)

class GameEngine {
    private val _state = MutableStateFlow(GameState())
    val state: StateFlow<GameState> = _state.asStateFlow()

    private val playersMap = linkedMapOf<String, Player>()
    private val uploadedPhotos = mutableListOf<UploadedPhoto>()
    private var shuffledDeck: List<UploadedPhoto> = emptyList()
    private var currentDeckIndex = -1

    @Synchronized
    fun joinPlayer(playerId: String, name: String): GameState {
        if (_state.value.phase != GamePhase.LOBBY) return _state.value
        playersMap[playerId] = Player(id = playerId, name = name.trim().ifEmpty { "Játékos" })
        return emitState()
    }

    @Synchronized
    fun startUploading(): GameState {
        if (playersMap.size < 2) return _state.value // Teszteléshez átírhatod 1-re!
        uploadedPhotos.clear()
        playersMap.replaceAll { _, player ->
            player.copy(hasSubmitted = false, currentGuessPlayerId = null)
        }
        return emitState(phase = GamePhase.DRAFT, round = null)
    }

    @Synchronized
    fun registerUpload(playerId: String, imageId: String): GameState {
        val player = playersMap[playerId] ?: return _state.value
        if (_state.value.phase != GamePhase.DRAFT) return _state.value

        // Frissítjük vagy hozzáadjuk a játékos képét
        uploadedPhotos.removeAll { it.ownerPlayerId == playerId }
        uploadedPhotos.add(UploadedPhoto(imageId = imageId, ownerPlayerId = playerId))
        playersMap[playerId] = player.copy(hasSubmitted = true)

        // Ha mindenki feltöltötte a képét, automatikusan indul az 1. kör!
        return if (playersMap.values.all { it.hasSubmitted }) {
            shuffledDeck = uploadedPhotos.shuffled()
            currentDeckIndex = 0
            startCurrentRound()
        } else {
            emitState()
        }
    }

    @Synchronized
    fun submitGuess(playerId: String, guessedPlayerId: String): GameState {
        val player = playersMap[playerId] ?: return _state.value
        if (_state.value.phase != GamePhase.GUESSING) return _state.value

        playersMap[playerId] = player.copy(currentGuessPlayerId = guessedPlayerId)

        // Ha mindenki tippelt, értékeljük a kört
        return if (playersMap.values.all { it.currentGuessPlayerId != null }) {
            evaluateRound()
        } else {
            emitState()
        }
    }

    @Synchronized
    fun nextRound(): GameState {
        if (_state.value.phase != GamePhase.ROUND_RESULT) return _state.value

        currentDeckIndex++
        return if (currentDeckIndex < shuffledDeck.size) {
            startCurrentRound()
        } else {
            emitState(phase = GamePhase.FINAL_RESULTS, round = null)
        }
    }

    @Synchronized
    fun restartGame(): GameState {
        uploadedPhotos.clear()
        shuffledDeck = emptyList()
        currentDeckIndex = -1
        playersMap.replaceAll { _, player ->
            player.copy(score = 0, streak =0, hasSubmitted = false, currentGuessPlayerId = null)
        }
        return emitState(phase = GamePhase.LOBBY, round = null)
    }

    @Synchronized
    fun clear(): GameState {
        playersMap.clear()
        uploadedPhotos.clear()
        shuffledDeck = emptyList()
        currentDeckIndex = -1
        return emitState(phase = GamePhase.LOBBY, round = null)
    }

    private fun startCurrentRound(): GameState {
        val photo = shuffledDeck[currentDeckIndex]
        playersMap.replaceAll { _, player ->
            player.copy(currentGuessPlayerId = null)
        }
        val roundInfo = RoundInfo(
            roundNumber = currentDeckIndex + 1,
            totalRounds = shuffledDeck.size,
            imageId = photo.imageId,
            correctPlayerId = null // Még titkos!
        )
        return emitState(phase = GamePhase.GUESSING, round = roundInfo)
    }

    private fun evaluateRound(): GameState {
        val currentPhoto = shuffledDeck[currentDeckIndex]
        playersMap.replaceAll { _, player ->
            val isCorrect = player.currentGuessPlayerId == currentPhoto.ownerPlayerId
            if (isCorrect) {
                val newStreak = player.streak +1
                player.copy(
                    score = player.score + 100 + (newStreak-1) *20,
                    streak = newStreak
                )
            } else {
                player.copy(streak = 0)
            }
        }
        val resultRound = RoundInfo(
            roundNumber = currentDeckIndex + 1,
            totalRounds = shuffledDeck.size,
            imageId = currentPhoto.imageId,
            correctPlayerId = currentPhoto.ownerPlayerId // Most már felfedhetjük!
        )
        return emitState(phase = GamePhase.ROUND_RESULT, round = resultRound)
    }

    private fun emitState(
        phase: GamePhase = _state.value.phase,
        round: RoundInfo? = _state.value.currentRound
    ): GameState {
        val newState = GameState(
            phase = phase,
            players = playersMap.values.toList(),
            currentRound = round
        )
        _state.value = newState
        return newState
    }
}
