package com.marcvinc.snapshotshuffle.ui

import android.net.Uri
import com.marcvinc.snapshotshuffle.model.Player
import kotlin.random.Random

sealed interface Screen {
    data object Home : Screen
    data object Join : Screen
    data class Lobby(
        val isHost: Boolean,
        val roomName: String,
        val hostAddress: String,
    ) : Screen

    data class Draft(
        val lobby: Lobby,
    ) : Screen
}

data class DiscoveredHost(
    val id: String,
    val name: String,
    val ipAddress: String,
    val port: Int = 5000,
    val playerCount: Int = 1,
)

data class DraftPhoto(
    val slotId: Int,
    val uri: Uri? = null,
    val imageNumber: Int = 0,
    val colorIndex: Int = 0,
)

// Átmeneti mock adatok, amíg a backend host-keresés, WebSocket kliens és MediaStore elkészül
object MockData {
    val hosts = listOf(
        DiscoveredHost(
            id = "host-1",
            name = "Marci szobája",
            ipAddress = "192.168.1.42",
            port = 5000,
            playerCount = 3,
        ),
        DiscoveredHost(
            id = "host-2",
            name = "Pénteki fotórulett",
            ipAddress = "192.168.1.87",
            port = 5000,
            playerCount = 2,
        ),
    )

    val players = listOf(
        Player(id = "1", name = "Marci"),
        Player(id = "2", name = "Anna"),
        Player(id = "3", name = "Bence"),
    )

    const val PLACEHOLDER_COLOR_COUNT = 9

    fun randomDraftPhotos(count: Int = 9): List<DraftPhoto> {
        val shuffledColors = (0 until PLACEHOLDER_COLOR_COUNT).shuffled()
        return List(count) { slot ->
            DraftPhoto(
                slotId = slot,
                imageNumber = Random.nextInt(1, 1000),
                colorIndex = shuffledColors[slot % PLACEHOLDER_COLOR_COUNT],
            )
        }
    }

    fun replaceDraftPhoto(current: DraftPhoto): DraftPhoto {
        var newNumber = Random.nextInt(1, 1000)
        while (newNumber == current.imageNumber) {
            newNumber = Random.nextInt(1, 1000)
        }
        val otherColors = (0 until PLACEHOLDER_COLOR_COUNT).filter { it != current.colorIndex }
        return DraftPhoto(
            slotId = current.slotId,
            imageNumber = newNumber,
            colorIndex = otherColors.random(),
        )
    }
}
