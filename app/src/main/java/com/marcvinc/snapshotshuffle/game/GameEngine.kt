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
    private var targetTotalRounds = 10

    @Synchronized
    fun joinPlayer(playerId: String, name: String): GameState {
        if (_state.value.phase != GamePhase.LOBBY) return _state.value
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) {
            return emitState(errorMessage = "A játékosnév megadása kötelező.")
        }
        playersMap[playerId] = Player(id = playerId, name = trimmedName)
        return emitState()
    }

    @Synchronized
    fun leavePlayer(playerId: String): GameState {
        if (playersMap.remove(playerId) == null) return _state.value
        uploadedPhotos.removeAll { it.ownerPlayerId == playerId }
        return emitState()
    }

    @Synchronized
    fun startGame(totalRounds: Int = 10): GameState {
        if (_state.value.phase != GamePhase.LOBBY) return _state.value
        if (playersMap.isEmpty() || playersMap.values.any { !it.hasSubmitted }) {
            return _state.value
        }
        if (uploadedPhotos.isEmpty()) {
            return emitState(errorMessage = "Nem érkezett egyetlen feltöltött kép sem!")
        }

        targetTotalRounds = totalRounds
        val pool = uploadedPhotos.shuffled()
        val deckSize = minOf(targetTotalRounds, pool.size)
        shuffledDeck = pool.take(deckSize)
        currentDeckIndex = 0
        return startCurrentRound()
    }

    @Synchronized
    fun registerUpload(playerId: String, imageId: String): GameState {
        val player = playersMap[playerId] ?: return _state.value
        if (_state.value.phase != GamePhase.LOBBY) return _state.value

        if (player.hasSubmitted) {
            uploadedPhotos.removeAll { it.ownerPlayerId == playerId }
        }
        playersMap[playerId] = player.copy(hasSubmitted = false)
        uploadedPhotos.add(UploadedPhoto(imageId = imageId, ownerPlayerId = playerId))
        return emitState()
    }

    @Synchronized
    fun submitDraft(playerId: String): GameState {
        val player = playersMap[playerId] ?: return _state.value
        if (_state.value.phase != GamePhase.LOBBY) return _state.value
        if (uploadedPhotos.none { it.ownerPlayerId == playerId }) {
            return emitState(errorMessage = "Előbb tölts fel legalább egy képet!")
        }

        playersMap[playerId] = player.copy(hasSubmitted = true)
        return emitState()
    }

    @Synchronized
    fun submitGuess(playerId: String, guessedPlayerId: String): GameState {
        val player = playersMap[playerId] ?: return _state.value
        if (_state.value.phase != GamePhase.GUESSING) return _state.value
        val deadline = _state.value.currentRound?.votingDeadlineEpochMillis ?: return _state.value
        val submittedAt = System.currentTimeMillis()
        if (submittedAt >= deadline) return evaluateRound()

        playersMap[playerId] = player.copy(
            currentGuessPlayerId = guessedPlayerId,
            currentGuessSubmittedAtEpochMillis = submittedAt,
        )
        val updatedState = emitState()
        return if (playersMap.values.all { it.currentGuessPlayerId != null }) {
            evaluateRound()
        } else {
            updatedState
        }
    }

    @Synchronized
    fun finishGuessingRound(): GameState {
        if (_state.value.phase != GamePhase.GUESSING) return _state.value
        return evaluateRound()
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
            player.copy(
                score = 0,
                streak = 0,
                hasSubmitted = false,
                currentGuessPlayerId = null,
                currentGuessSubmittedAtEpochMillis = null,
            )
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
        val ownerId = photo.ownerPlayerId

        // Ha legfeljebb 4 játékos van, mindenki opció. Ha több, kisorsolunk 3 másikat + a tulajdonost.
        val options = if (playersMap.size <= 4) {
            playersMap.keys.toList().shuffled()
        } else {
            val otherPlayerIds = (playersMap.keys - ownerId).shuffled().take(3)
            (otherPlayerIds + ownerId).shuffled()
        }

        playersMap.replaceAll { _, player ->
            player.copy(
                currentGuessPlayerId = null,
                currentGuessSubmittedAtEpochMillis = null,
            )
        }
        val roundInfo = RoundInfo(
            roundNumber = currentDeckIndex + 1,
            totalRounds = shuffledDeck.size,
            imageId = photo.imageId,
            correctPlayerId = null, // Még titkos!
            optionPlayerIds = options,
            votingDeadlineEpochMillis = System.currentTimeMillis() + VOTING_DURATION_MILLIS,
        )
        return emitState(phase = GamePhase.GUESSING, round = roundInfo)
    }

    private fun evaluateRound(): GameState {
        val currentPhoto = shuffledDeck[currentDeckIndex]
        val votingDeadline = _state.value.currentRound?.votingDeadlineEpochMillis ?: 0L
        playersMap.replaceAll { _, player ->
            val isCorrect = player.currentGuessPlayerId == currentPhoto.ownerPlayerId
            if (isCorrect) {
                val newStreak = player.streak + 1
                val submittedAt = player.currentGuessSubmittedAtEpochMillis
                val remainingMillis = submittedAt?.let {
                    (votingDeadline - it).coerceIn(0L, VOTING_DURATION_MILLIS)
                } ?: 0L
                val speedBonus = (
                    remainingMillis * MAX_SPEED_BONUS / VOTING_DURATION_MILLIS
                    ).toInt()
                player.copy(
                    score = player.score + 100 + (newStreak - 1) * 20 + speedBonus,
                    streak = newStreak,
                )
            } else {
                player.copy(streak = 0)
            }
        }
        val previousOptions = _state.value.currentRound?.optionPlayerIds ?: emptyList()
        val resultRound = RoundInfo(
            roundNumber = currentDeckIndex + 1,
            totalRounds = shuffledDeck.size,
            imageId = currentPhoto.imageId,
            correctPlayerId = currentPhoto.ownerPlayerId, // Most már felfedhetjük!
            optionPlayerIds = previousOptions,
        )
        return emitState(phase = GamePhase.ROUND_RESULT, round = resultRound)
    }

    private fun emitState(
        phase: GamePhase = _state.value.phase,
        round: RoundInfo? = _state.value.currentRound,
        errorMessage: String? = null
    ): GameState {
        val newState = GameState(
            phase = phase,
            players = playersMap.values.toList(),
            currentRound = round,
            errorMessage = errorMessage
        )
        _state.value = newState
        return newState
    }

    companion object {
        const val VOTING_DURATION_MILLIS = 10_000L
        const val MAX_SPEED_BONUS = 50
    }
}
