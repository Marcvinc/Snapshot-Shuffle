package com.marcvinc.snapshotshuffle.model

import kotlinx.serialization.Serializable

@Serializable
enum class GamePhase{
    LOBBY,
    DRAFT,
    GUESSING,
    REVEAL
}

@Serializable
data class Player(
    val id: String,
    val name: String,
    val score: Int = 0,
    val streak: Int = 0,
    val hasSubmitted: Boolean = false
)

@Serializable
data class GameState(
    val phase: GamePhase = GamePhase.LOBBY,
    val players: List<Player> = emptyList(),
    val currentImageId: String? = null
)

@Serializable
data class ClientMessage(
    val type: String, // pl. "JOIN", "SUBMIT_READY", "VOTE"
    val playerId: String,
    val payload: String = ""
)
class Protocol {

}