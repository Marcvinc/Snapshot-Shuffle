package com.marcvinc.snapshotshuffle.game

import com.marcvinc.snapshotshuffle.model.GamePhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameEngineTest {
    @Test
    fun blankPlayerNamesAreRejected() {
        val engine = GameEngine()

        val state = engine.joinPlayer("guest", "   ")

        assertTrue(state.players.isEmpty())
        assertEquals("A játékosnév megadása kötelező.", state.errorMessage)
    }

    @Test
    fun leavingPlayerRemovesThemFromLobbyState() {
        val engine = GameEngine()
        engine.joinPlayer("host", "Host")
        engine.joinPlayer("guest", "Guest")

        val state = engine.leavePlayer("guest")

        assertEquals(listOf("host"), state.players.map { it.id })
    }

    @Test
    fun readyPlayersWaitForHostToStartGame() {
        val engine = GameEngine()
        engine.joinPlayer("host", "Host")
        engine.joinPlayer("guest", "Guest")
        engine.registerUpload("host", "host-image")
        engine.registerUpload("guest", "guest-image")

        val hostReady = engine.submitDraft("host")
        assertEquals(GamePhase.LOBBY, hostReady.phase)
        assertTrue(hostReady.players.first { it.id == "host" }.hasSubmitted)
        assertFalse(hostReady.players.first { it.id == "guest" }.hasSubmitted)
        assertEquals(GamePhase.LOBBY, engine.startGame(totalRounds = 1).phase)

        val ready = engine.submitDraft("guest")
        assertTrue(ready.players.all { it.hasSubmitted })

        val started = engine.startGame(totalRounds = 2)
        assertEquals(GamePhase.GUESSING, started.phase)
        assertTrue(
            started.currentRound?.imageId == "host-image" ||
                started.currentRound?.imageId == "guest-image",
        )
        assertEquals(2, started.currentRound?.totalRounds)
    }

    @Test
    fun uploadingReplacementPhotosClearsPlayerReadyState() {
        val engine = GameEngine()
        engine.joinPlayer("host", "Host")
        engine.registerUpload("host", "old-image")
        engine.submitDraft("host")

        val updated = engine.registerUpload("host", "new-image")

        assertFalse(updated.players.single().hasSubmitted)
        assertEquals(GamePhase.LOBBY, updated.phase)
    }

    @Test
    fun roundWaitsForTenSecondTimeoutAndMissingVoteIsIncorrect() {
        val engine = GameEngine()
        engine.joinPlayer("host", "Host")
        engine.joinPlayer("guest", "Guest")
        engine.registerUpload("host", "host-image")
        engine.registerUpload("guest", "guest-image")
        engine.submitDraft("host")
        engine.submitDraft("guest")

        var state = engine.startGame(totalRounds = 2)
        val firstOwner = ownerOf(state.currentRound!!.imageId)
        state = engine.submitGuess("host", firstOwner)
        assertEquals(GamePhase.GUESSING, state.phase)
        state = engine.submitGuess("guest", firstOwner)
        assertEquals(GamePhase.ROUND_RESULT, state.phase)
        val guestScoreAfterCorrectGuess = state.players.first { it.id == "guest" }.score
        assertTrue(guestScoreAfterCorrectGuess > 100)
        assertTrue(guestScoreAfterCorrectGuess <= 100 + GameEngine.MAX_SPEED_BONUS)

        state = engine.nextRound()
        val secondOwner = ownerOf(state.currentRound!!.imageId)
        engine.submitGuess("host", secondOwner)
        state = engine.finishGuessingRound()

        val guest = state.players.first { it.id == "guest" }
        assertEquals(GamePhase.ROUND_RESULT, state.phase)
        assertEquals(guestScoreAfterCorrectGuess, guest.score)
        assertEquals(0, guest.streak)
    }

    private fun ownerOf(imageId: String): String =
        if (imageId == "host-image") "host" else "guest"
}
