package com.marcvinc.snapshotshuffle.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.marcvinc.snapshotshuffle.ui.DraftPhoto
import com.marcvinc.snapshotshuffle.ui.MockData
import com.marcvinc.snapshotshuffle.ui.theme.SnapshotShuffleTheme

private val placeholderPalettes = listOf(
    Color(0xFF4F46E5) to Color(0xFF818CF8),
    Color(0xFF059669) to Color(0xFF34D399),
    Color(0xFFD97706) to Color(0xFFFBBF24),
    Color(0xFFDC2626) to Color(0xFFF87171),
    Color(0xFF7C3AED) to Color(0xFFC084FC),
    Color(0xFF0284C7) to Color(0xFF38BDF8),
    Color(0xFFDB2777) to Color(0xFFF472B6),
    Color(0xFF475569) to Color(0xFF94A3B8),
    Color(0xFF0D9488) to Color(0xFF2DD4BF),
)

@Composable
fun DraftScreen(
    photos: List<DraftPhoto>,
    selectedSlotIds: Set<Int>,
    onPhotoToggleSelect: (Int) -> Unit,
    onRegenerateAllClick: () -> Unit,
    onRegenerateSelectedClick: () -> Unit,
    onAcceptClick: () -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var previewPhoto by remember { mutableStateOf<DraftPhoto?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Képek kiválasztása",
                style = MaterialTheme.typography.headlineMedium,
            )
            TextButton(onClick = onBackClick) {
                Text("Vissza")
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "Koppintás: kijelölés • Nyomva tartás: nagyítás",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = "Kijelölve: ${selectedSlotIds.size} / ${photos.size}",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )

        Spacer(modifier = Modifier.height(20.dp))

        // 3x3 rács
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            photos.chunked(3).forEach { rowPhotos ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rowPhotos.forEach { photo ->
                        DraftPhotoTile(
                            photo = photo,
                            isSelected = photo.slotId in selectedSlotIds,
                            onClick = { onPhotoToggleSelect(photo.slotId) },
                            onLongClick = { previewPhoto = photo },
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f),
                        )
                    }
                    repeat(3 - rowPhotos.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(
                onClick = onRegenerateAllClick,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp),
            ) {
                Text(
                    text = "Összes cseréje",
                    maxLines = 1,
                )
            }

            OutlinedButton(
                onClick = onRegenerateSelectedClick,
                enabled = selectedSlotIds.isNotEmpty(),
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp),
            ) {
                Text(
                    text = "Kijelöltek cseréje",
                    maxLines = 1,
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Button(
            onClick = onAcceptClick,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
        ) {
            Text(
                text = "Elfogadás",
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }

    previewPhoto?.let { photo ->
        PhotoPreviewDialog(
            photo = photo,
            onDismiss = { previewPhoto = null },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DraftPhotoTile(
    photo: DraftPhoto,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val (startColor, endColor) = placeholderPalettes[photo.colorIndex % placeholderPalettes.size]
    val shape = RoundedCornerShape(14.dp)

    Box(
        modifier = modifier
            .clip(shape)
            .background(Brush.linearGradient(listOf(startColor, endColor)))
            .then(
                if (isSelected) {
                    Modifier.border(
                        width = 3.dp,
                        color = MaterialTheme.colorScheme.primary,
                        shape = shape,
                    )
                } else {
                    Modifier
                }
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
            ),
    ) {
        if (isSelected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.25f)),
            )
        }

        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "KÉP",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.85f),
            )
            Text(
                text = "#${photo.imageNumber}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
        }

        if (isSelected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "✓",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            }
        }
    }
}

@Composable
private fun PhotoPreviewDialog(
    photo: DraftPhoto,
    onDismiss: () -> Unit,
) {
    val (startColor, endColor) = placeholderPalettes[photo.colorIndex % placeholderPalettes.size]

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.8f))
                .clickable(onClick = onDismiss)
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.linearGradient(listOf(startColor, endColor))),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "PLACEHOLDER KÉP",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White.copy(alpha = 0.85f),
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "#${photo.imageNumber}",
                            style = MaterialTheme.typography.displayMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                    }
                }
            }

            Text(
                text = "Koppints bárhova a bezáráshoz",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.9f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 24.dp),
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun DraftScreenPreview() {
    SnapshotShuffleTheme {
        DraftScreen(
            photos = MockData.randomDraftPhotos(),
            selectedSlotIds = setOf(1, 4, 7),
            onPhotoToggleSelect = {},
            onRegenerateAllClick = {},
            onRegenerateSelectedClick = {},
            onAcceptClick = {},
            onBackClick = {},
        )
    }
}
