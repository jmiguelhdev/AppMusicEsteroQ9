package com.jmhsg.appmusicestero.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jmhsg.appmusicestero.R
import com.jmhsg.appmusicestero.model.BrowseMediaItem
import com.jmhsg.appmusicestero.model.StereoUiState
import com.jmhsg.appmusicestero.ui.preview.StereoPreviewData
import com.jmhsg.appmusicestero.ui.theme.AppMusicEsteroTheme
import com.jmhsg.appmusicestero.ui.theme.StereoBgCard
import com.jmhsg.appmusicestero.ui.theme.StereoBgCardElevated
import com.jmhsg.appmusicestero.ui.theme.StereoOutline
import com.jmhsg.appmusicestero.ui.theme.StereoTextMuted
import com.jmhsg.appmusicestero.ui.theme.StereoTextPrimary
import com.jmhsg.appmusicestero.ui.theme.StereoTextSecondary

@Composable
fun BrowseScreen(
    state: StereoUiState,
    onOpenBrowseItem: (BrowseMediaItem) -> Unit,
    onNavigateBack: () -> Unit,
    onPlayQueueItem: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = state.palette.primary

    Row(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Left: Now Playing Queue
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(22.dp))
                .background(StereoBgCard.copy(alpha = 0.72f))
                .border(1.dp, StereoOutline.copy(alpha = 0.65f), RoundedCornerShape(22.dp))
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_queue_music),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = "Cola de reproducción",
                    style = MaterialTheme.typography.titleLarge,
                    color = StereoTextPrimary
                )
            }
            Spacer(modifier = Modifier.height(12.dp))

            if (state.queueItems.isEmpty()) {
                EmptyListHint(
                    text = "El dispositivo conectado no expone una cola de reproducción en este momento (compatible con AVRCP 1.6 / MediaSession)."
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.queueItems, key = { it.queueId }) { entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (entry.isCurrent) accent.copy(alpha = 0.16f)
                                    else StereoBgCardElevated.copy(alpha = 0.55f)
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (entry.isCurrent) accent.copy(alpha = 0.55f) else StereoOutline.copy(alpha = 0.4f),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable { onPlayQueueItem(entry.queueId) }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (entry.isCurrent) R.drawable.ic_play else R.drawable.ic_music_note
                                ),
                                contentDescription = null,
                                tint = if (entry.isCurrent) accent else StereoTextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.title,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = if (entry.isCurrent) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (entry.isCurrent) accent else StereoTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (entry.subtitle.isNotBlank()) {
                                    Text(
                                        text = entry.subtitle,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = StereoTextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Right: AVRCP Media Browser folders
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(22.dp))
                .background(StereoBgCard.copy(alpha = 0.72f))
                .border(1.dp, StereoOutline.copy(alpha = 0.65f), RoundedCornerShape(22.dp))
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (state.browseStack.size > 1) {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.size(36.dp)) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "Volver",
                            tint = StereoTextPrimary
                        )
                    }
                } else {
                    Icon(
                        painter = painterResource(R.drawable.ic_folder),
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = state.browseStack.lastOrNull()?.second ?: "Biblioteca Bluetooth",
                    style = MaterialTheme.typography.titleLarge,
                    color = StereoTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(12.dp))

            if (state.browseItems.isEmpty()) {
                EmptyListHint(
                    text = "Exploración AVRCP disponible cuando el teléfono comparte carpetas (algunas versiones de iOS y apps de streaming bloquean la navegación por carpetas)."
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.browseItems, key = { it.mediaId }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(StereoBgCardElevated.copy(alpha = 0.55f))
                                .border(1.dp, StereoOutline.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                                .clickable { onOpenBrowseItem(item) }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (item.isBrowsable) R.drawable.ic_folder else R.drawable.ic_music_note
                                ),
                                contentDescription = null,
                                tint = if (item.isBrowsable) accent else StereoTextSecondary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = StereoTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (item.subtitle.isNotBlank()) {
                                    Text(
                                        text = item.subtitle,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = StereoTextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (item.isBrowsable) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_chevron_right),
                                    contentDescription = null,
                                    tint = StereoTextMuted
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyListHint(text: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = StereoTextSecondary
        )
    }
}

@Preview(
    name = "Cola y Biblioteca BT",
    widthDp = 1024,
    heightDp = 600,
    showBackground = true,
    backgroundColor = 0xFF070B14
)
@Composable
private fun BrowseScreenPopulatedPreview() {
    AppMusicEsteroTheme {
        BrowseScreen(
            state = StereoPreviewData.playingState,
            onOpenBrowseItem = {},
            onNavigateBack = {},
            onPlayQueueItem = {}
        )
    }
}

@Preview(
    name = "Cola y Biblioteca Vacía",
    widthDp = 1024,
    heightDp = 600,
    showBackground = true,
    backgroundColor = 0xFF070B14
)
@Composable
private fun BrowseScreenEmptyPreview() {
    AppMusicEsteroTheme {
        BrowseScreen(
            state = StereoPreviewData.waitingState,
            onOpenBrowseItem = {},
            onNavigateBack = {},
            onPlayQueueItem = {}
        )
    }
}
