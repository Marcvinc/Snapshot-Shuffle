package com.marcvinc.snapshotshuffle.model

import kotlinx.serialization.Serializable

@Serializable
enum class GamePhase {
    LOBBY,
    DRAFT,
    GUESSING,
    ROUND_RESULT,
    FINAL_RESULTS
}

@Serializable
data class Player(
    val id: String,
    val name: String,
    val score: Int = 0,
    val streak: Int = 0,
    val hasSubmitted: Boolean = false,
    val currentGuessPlayerId: String? = null,
    val currentGuessSubmittedAtEpochMillis: Long? = null,
)

@Serializable
data class RoundInfo(
    val roundNumber: Int,
    val totalRounds: Int,
    val imageId: String,
    val correctPlayerId: String? = null, // Csak ROUND_RESULT fázisban töltjük ki!
    val optionPlayerIds: List<String> = emptyList(), // A 4 tippelehető játékos opció ID-ja
    val votingDeadlineEpochMillis: Long = 0L,
)

// Ez az állapot, amit a Szerver folyamatosan szinkronizál minden klienssel a szobában.
@Serializable
data class GameState(
    val roomCode: String? = null,
    val phase: GamePhase = GamePhase.LOBBY,
    val players: List<Player> = emptyList(),
    val currentRound: RoundInfo? = null,
    val errorMessage: String? = null
)

@Serializable
sealed class ClientMessage {
    @Serializable
    data class CreateRoom(val playerName: String) : ClientMessage()

    @Serializable
    data class JoinRoom(val roomCode: String, val playerName: String) : ClientMessage()

    @Serializable
    data class StartGame(val totalRounds: Int = 10) : ClientMessage()

    @Serializable
    data class SubmitGuess(val playerId: String, val guessedPlayerId: String) : ClientMessage()

    @Serializable
    data class SubmitDraft(val playerId: String) : ClientMessage()

    @Serializable
    data object NextRound : ClientMessage()

    @Serializable
    data object RestartGame : ClientMessage()
}

@Serializable
sealed class ServerMessage {
    @Serializable
    data class RoomCreated(val roomCode: String, val playerId: String, val state: GameState) : ServerMessage()

    @Serializable
    data class RoomJoined(val roomCode: String, val playerId: String, val state: GameState) : ServerMessage()

    @Serializable
    data class StateUpdate(val state: GameState) : ServerMessage()

    @Serializable
    data class Error(val message: String) : ServerMessage()
}
