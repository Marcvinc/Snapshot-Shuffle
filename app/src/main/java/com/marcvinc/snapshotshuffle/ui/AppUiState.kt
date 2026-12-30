package com.marcvinc.snapshotshuffle.ui

import com.marcvinc.snapshotshuffle.model.Player

sealed interface Screen {
    data object Home : Screen
    data object Join : Screen
    data class Lobby(
        val isHost: Boolean,
        val roomName: String,
        val hostAddress: String,
    ) : Screen
}

data class DiscoveredHost(
    val id: String,
    val name: String,
    val ipAddress: String,
    val port: Int = 5000,
    val playerCount: Int = 1,
)

// Átmeneti mock adatok, amíg a backend host-keresés és WebSocket kliens elkészül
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
        Player(id = "1", name = "Marci (Host)"),
        Player(id = "2", name = "Anna"),
        Player(id = "3", name = "Bence"),
    )
}
