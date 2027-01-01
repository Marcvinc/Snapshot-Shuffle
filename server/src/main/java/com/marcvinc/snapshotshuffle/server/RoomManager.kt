package com.marcvinc.snapshotshuffle.server

import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

object RoomManager {
    private val rooms = ConcurrentHashMap<String, Room>()
    private val allowedChars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789" // Elkerülve a könnyen téveszthető karaktereket (0, O, 1, I)

    fun createRoom(baseDataDir: File, hostPlayerName: String): Pair<Room, String> {
        val roomCode = generateUniqueRoomCode()
        val room = Room(roomCode = roomCode, baseDataDir = baseDataDir)
        rooms[roomCode] = room
        val hostPlayerId = "host_${UUID.randomUUID().toString().takeLast(8)}"
        return room to hostPlayerId
    }

    fun getRoom(roomCode: String): Room? {
        return rooms[roomCode.uppercase().trim()]
    }

    fun removeRoomIfEmpty(roomCode: String) {
        val room = rooms[roomCode] ?: return
        if (room.sessions.isEmpty()) {
            room.cleanup()
            rooms.remove(roomCode)
        }
    }

    private fun generateUniqueRoomCode(): String {
        var code: String
        do {
            code = (1..4)
                .map { allowedChars[Random.nextInt(allowedChars.length)] }
                .joinToString("")
        } while (rooms.containsKey(code))
        return code
    }
}
