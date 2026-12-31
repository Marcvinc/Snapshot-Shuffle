package com.marcvinc.snapshotshuffle.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.marcvinc.snapshotshuffle.model.Player
import com.marcvinc.snapshotshuffle.ui.MockData
import com.marcvinc.snapshotshuffle.ui.theme.SnapshotShuffleTheme

@Composable
fun LobbyScreen(
    isHost: Boolean,
    roomName: String,
    hostAddress: String,
    isServerRunning: Boolean,
    players: List<Player>,
    myPlayerHasSubmitted: Boolean,
    onSelectPhotosClick: () -> Unit,
    onStartGameClick: (totalRounds: Int) -> Unit,
    onLeaveClick: () -> Unit,
    modifier: Modifier = Modifier,
    serverError: String? = null,
    isGameFinished: Boolean = false,
) {
    var selectedRounds by remember { mutableIntStateOf(10) }
    val allReady = players.isNotEmpty() && players.all { it.hasSubmitted }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
    ) {
        Text(
            text = roomName,
            style = MaterialTheme.typography.headlineMedium,
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = if (isHost) "Te vagy a host" else "Csatlakozva a szobához",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )

        Spacer(modifier = Modifier.height(16.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
            ),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = if (isHost) {
                        when {
                            serverError != null -> "Szerver hiba"
                            isServerRunning -> "Szerver fut"
                            else -> "Szerver indítása..."
                        }
                    } else {
                        "Host címe"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = when {
                        isHost && serverError != null -> MaterialTheme.colorScheme.error
                        !isHost || isServerRunning -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = hostAddress,
                    style = MaterialTheme.typography.titleMedium,
                )
                if (isHost && serverError != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = serverError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else if (isHost && isServerRunning && !hostAddress.startsWith("Nem található")) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Teszt: http://$hostAddress/ping",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "Játékosok (${players.size})",
            style = MaterialTheme.typography.titleMedium,
        )

        Spacer(modifier = Modifier.height(12.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(items = players, key = { it.id }) { player ->
                PlayerRow(player = player)
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (isGameFinished) {
            Text(
                text = "A játék véget ért. Várakozás a hostra, hogy új játékot indítson.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        } else {
            Button(
                onClick = onSelectPhotosClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text(
                    text = if (myPlayerHasSubmitted) "Képek elküldve ✓ (Módosítás)" else "Képek kiválasztása (9 db)",
                    style = MaterialTheme.typography.titleMedium,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
        }

        if (isHost && !isGameFinished) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "Játék hossza:",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    listOf(5, 10, 15, 20).forEach { rounds ->
                        FilterChip(
                            selected = selectedRounds == rounds,
                            onClick = { selectedRounds = rounds },
                            label = { Text("$rounds kör") },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = { onStartGameClick(selectedRounds) },
                enabled = isServerRunning && serverError == null && allReady,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text(
                    text = if (allReady) "Játék indítása ($selectedRounds kör)" else "Várakozás a játékosokra...",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        } else if (!isGameFinished) {
            Text(
                text = if (allReady) "Mindenki kész! Várakozás a hostra..." else "Válaszd ki a képeidet a folytatáshoz...",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedButton(
            onClick = onLeaveClick,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            Text(text = if (isHost) "Szoba bezárása" else "Kilépés")
        }
    }
}

@Composable
private fun PlayerRow(
    player: Player,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = player.name,
                style = MaterialTheme.typography.bodyLarge,
            )
            if (player.hasSubmitted) {
                Text(
                    text = "Kész",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun LobbyHostPreview() {
    SnapshotShuffleTheme {
        LobbyScreen(
            isHost = true,
            roomName = "Dani szobája",
            hostAddress = "192.168.1.42:5000",
            isServerRunning = true,
            players = MockData.players,
            myPlayerHasSubmitted = false,
            onSelectPhotosClick = {},
            onStartGameClick = {},
            onLeaveClick = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LobbyGuestPreview() {
    SnapshotShuffleTheme {
        LobbyScreen(
            isHost = false,
            roomName = "Marci szobája",
            hostAddress = "192.168.1.42:5000",
            isServerRunning = true,
            players = MockData.players,
            myPlayerHasSubmitted = true,
            onSelectPhotosClick = {},
            onStartGameClick = {},
            onLeaveClick = {},
        )
    }
}
