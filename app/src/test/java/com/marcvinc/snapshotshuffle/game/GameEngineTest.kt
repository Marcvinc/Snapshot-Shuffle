package com.marcvinc.snapshotshuffle.game

import com.marcvinc.snapshotshuffle.model.GamePhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameEngineTest {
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
}
