package com.marcvinc.snapshotshuffle.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.marcvinc.snapshotshuffle.model.Player
import com.marcvinc.snapshotshuffle.ui.MockData
import com.marcvinc.snapshotshuffle.ui.theme.SnapshotShuffleTheme

@Composable
fun LobbyScreen(
    isHost: Boolean,
    roomCode: String,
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
    val context = LocalContext.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = "Snapshot Shuffle",
                    style = MaterialTheme.typography.headlineMedium,
                )
                Text(
                    text = if (isHost) "Te vagy a szobagazda" else "Csatlakozva a szobához",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Szobakód kártya
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
            ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "SZOBAKÓD",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        text = roomCode.ifBlank { "..." },
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }

                TextButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val clip = ClipData.newPlainText("Szobakód", roomCode)
                        clipboard.setPrimaryClip(clip)
                        Toast.makeText(context, "Szobakód kimásolva!", Toast.LENGTH_SHORT).show()
                    },
                    enabled = roomCode.isNotBlank(),
                ) {
                    Text("Másolás", fontWeight = FontWeight.Bold)
                }
            }
        }

        if (serverError != null) {
            Spacer(modifier = Modifier.height(12.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                ),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Szerver hiba: $serverError",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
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
                text = "A játék véget ért. Várakozás az új játék indítására.",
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
                text = if (allReady) "Mindenki kész! Várakozás a szobagazdára..." else "Válaszd ki a képeidet a folytatáshoz...",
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
            roomCode = "X9K2",
            isServerRunning = true,
            players = MockData.players,
            myPlayerHasSubmitted = false,
            onSelectPhotosClick = {},
            onStartGameClick = {},
            onLeaveClick = {},
        )
    }
}
