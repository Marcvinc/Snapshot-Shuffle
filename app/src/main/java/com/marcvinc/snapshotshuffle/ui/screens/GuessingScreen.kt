package com.marcvinc.snapshotshuffle.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.marcvinc.snapshotshuffle.model.Player
import com.marcvinc.snapshotshuffle.model.RoundInfo
import kotlinx.coroutines.delay
import kotlin.math.ceil

@Composable
fun GuessingScreen(
    hostAddress: String,
    roomCode: String = "",
    roundInfo: RoundInfo,
    players: List<Player>,
    myPlayerId: String,
    onGuessSubmit: (guessedPlayerId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val myPlayer = players.find { it.id == myPlayerId }
    val myGuessId = myPlayer?.currentGuessPlayerId
    val hasGuessed = myGuessId != null

    val guessedCount = players.count { it.currentGuessPlayerId != null }
    val imageUrl = if (roomCode.isNotBlank()) {
        "http://$hostAddress/images/$roomCode/${roundInfo.imageId}"
    } else {
        "http://$hostAddress/images/${roundInfo.imageId}"
    }
    val votingDeadline = roundInfo.votingDeadlineEpochMillis
    var secondsLeft by remember(votingDeadline) {
        mutableIntStateOf(
            if (votingDeadline > 0L) {
                ceil((votingDeadline - System.currentTimeMillis()).coerceAtLeast(0L) / 1000.0).toInt()
            } else {
                10
            }
        )
    }

    LaunchedEffect(votingDeadline) {
        while (votingDeadline > 0L) {
            val remainingMillis = votingDeadline - System.currentTimeMillis()
            secondsLeft = ceil(remainingMillis.coerceAtLeast(0L) / 1000.0).toInt()
            if (remainingMillis <= 0L) break
            delay(minOf(250L, remainingMillis))
        }
    }

    // Az opciókhoz tartozó Player objektumok feloldása
    val optionPlayers = remember(roundInfo.optionPlayerIds, players) {
        if (roundInfo.optionPlayerIds.isNotEmpty()) {
            roundInfo.optionPlayerIds.mapNotNull { optionId -> players.find { it.id == optionId } }
        } else {
            players.take(4)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Kör információ és haladási sáv
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${roundInfo.roundNumber} / ${roundInfo.totalRounds}. kör",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "Idő: ${secondsLeft} mp",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (secondsLeft <= 3) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
                Text(
                    text = "Tippelt: $guessedCount / ${players.size}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        LinearProgressIndicator(
            progress = { roundInfo.roundNumber.toFloat() / roundInfo.totalRounds.coerceAtLeast(1) },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
        )

        Spacer(modifier = Modifier.height(16.dp))

        // A tippelendő fotó megjelenítése
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(20.dp)),
            color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
            AsyncImage(
                model = imageUrl,
                contentDescription = "Tippelendő fotó",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "Ki készítette ezt a képet?",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(16.dp))

        // 2x2 tippelési opció rács
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            optionPlayers.chunked(2).forEach { rowOptions ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rowOptions.forEach { player ->
                        val isSelected = myGuessId == player.id
                        OptionCard(
                            player = player,
                            isSelected = isSelected,
                            isEnabled = !hasGuessed,
                            onClick = { onGuessSubmit(player.id) },
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp),
                        )
                    }
                    if (rowOptions.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (hasGuessed) {
            Text(
                text = if (secondsLeft > 0) {
                    "Tipped elküldve! Várakozás az idő lejártáig..."
                } else {
                    "Lejárt a szavazási idő..."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun OptionCard(
    player: Player,
    isSelected: Boolean,
    isEnabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(14.dp)
    val backgroundColor = when {
        isSelected -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    val animatedBackgroundColor by animateColorAsState(
        targetValue = backgroundColor,
        animationSpec = tween(180),
        label = "answerCardBackground",
    )
    val animatedBorderColor by animateColorAsState(
        targetValue = borderColor,
        animationSpec = tween(180),
        label = "answerCardBorder",
    )
    val borderWidth by animateDpAsState(
        targetValue = if (isSelected) 2.dp else 1.dp,
        animationSpec = tween(180),
        label = "answerCardBorderWidth",
    )

    Card(
        modifier = modifier
            .clip(shape)
            .border(width = borderWidth, color = animatedBorderColor, shape = shape)
            .clickable(enabled = isEnabled, onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = animatedBackgroundColor),
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = player.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
