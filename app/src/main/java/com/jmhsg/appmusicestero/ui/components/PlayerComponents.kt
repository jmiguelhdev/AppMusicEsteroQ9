package com.jmhsg.appmusicestero.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jmhsg.appmusicestero.R
import com.jmhsg.appmusicestero.model.AmbientPalette
import com.jmhsg.appmusicestero.model.LyricLine
import com.jmhsg.appmusicestero.model.PlaybackStatus
import com.jmhsg.appmusicestero.model.RepeatModeState
import com.jmhsg.appmusicestero.model.ShuffleModeState
import com.jmhsg.appmusicestero.ui.theme.StereoBgCard
import com.jmhsg.appmusicestero.ui.theme.StereoBgCardElevated
import com.jmhsg.appmusicestero.ui.theme.StereoOutline
import com.jmhsg.appmusicestero.ui.theme.StereoTextMuted
import com.jmhsg.appmusicestero.ui.theme.StereoTextPrimary
import com.jmhsg.appmusicestero.ui.theme.StereoTextSecondary
import com.jmhsg.appmusicestero.util.TimeFormat
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun AlbumArtCard(
    artwork: Bitmap?,
    palette: AmbientPalette,
    isPlaying: Boolean,
    artworkSource: String,
    modifier: Modifier = Modifier,
    maxSize: Dp = 320.dp
) {
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .shadow(
                elevation = 24.dp,
                shape = RoundedCornerShape(28.dp),
                ambientColor = palette.primary.copy(alpha = 0.5f),
                spotColor = palette.primary.copy(alpha = 0.65f)
            )
            .clip(RoundedCornerShape(28.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        palette.primary.copy(alpha = 0.25f),
                        StereoBgCard,
                        palette.secondary.copy(alpha = 0.3f)
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.24f),
                        palette.primary.copy(alpha = 0.35f),
                        Color.White.copy(alpha = 0.06f)
                    )
                ),
                shape = RoundedCornerShape(28.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = artwork,
            transitionSpec = { fadeIn(tween(420)) togetherWith fadeOut(tween(320)) },
            label = "artTransition"
        ) { bmp ->
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Carátula del álbum",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                // Smooth animated audio waveform visualizer when offline or no cover art is available
                AudioWaveformVisualizer(
                    isPlaying = isPlaying,
                    primaryColor = palette.primary,
                    secondaryColor = palette.secondary,
                    tertiaryColor = palette.tertiary,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        if (artworkSource.isNotBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.58f))
                    .border(0.5.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = when {
                        artworkSource.startsWith("DEMO") -> "DEMO"
                        artworkSource == "ONLINE_HD" -> "HD COVER"
                        else -> "BT COVER"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.9f)
                )
            }
        }
    }
}

@Composable
fun AudioWaveformVisualizer(
    isPlaying: Boolean,
    primaryColor: Color,
    secondaryColor: Color,
    tertiaryColor: Color,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "waveform")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wavePhase"
    )
    val pulse by infinite.animateFloat(
        initialValue = 0.65f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200),
            repeatMode = RepeatMode.Reverse
        ),
        label = "wavePulse"
    )

    Box(
        modifier = modifier.background(
            Brush.radialGradient(
                colors = listOf(
                    primaryColor.copy(alpha = 0.18f),
                    Color(0xFF0A1020),
                    Color(0xFF070B14)
                )
            )
        ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 24.dp)
        ) {
            val w = size.width
            val h = size.height
            val centerY = h / 2f
            val ampScale = if (isPlaying) pulse else 0.18f

            // Subtle horizontal baseline
            drawLine(
                color = Color.White.copy(alpha = 0.12f),
                start = Offset(0f, centerY),
                end = Offset(w, centerY),
                strokeWidth = 1.5f
            )

            // 3 layered harmonic glowing sine waves
            val waves = listOf(
                Triple(primaryColor, 0.34f * h * ampScale, 2.2f to 0f),
                Triple(secondaryColor, 0.24f * h * ampScale, 3.1f to 1.4f),
                Triple(tertiaryColor, 0.16f * h * ampScale, 4.0f to 2.6f)
            )

            waves.forEachIndexed { idx, (color, amplitude, freqAndOffset) ->
                val (freq, offset) = freqAndOffset
                val path = Path()
                val steps = 72
                for (i in 0..steps) {
                    val t = i.toFloat() / steps.toFloat()
                    val x = t * w
                    // Smooth bell envelope so waves taper gracefully at left & right edges
                    val envelope = sin(t * PI).toFloat()
                    val y = centerY +
                        sin((t * freq * 2f * PI).toDouble() + phase * (1f + idx * 0.35f) + offset).toFloat() *
                        amplitude * envelope
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                // Soft glow stroke
                drawPath(
                    path = path,
                    color = color.copy(alpha = if (isPlaying) 0.28f else 0.14f),
                    style = Stroke(width = 14f, cap = StrokeCap.Round)
                )
                // Crisp foreground stroke
                drawPath(
                    path = path,
                    color = color.copy(alpha = if (isPlaying) 0.92f else 0.45f),
                    style = Stroke(width = 4.5f, cap = StrokeCap.Round)
                )
            }

            // Symmetric equalizer spectrum bars centered on the wave
            val barCount = 15
            val barSpacing = w / (barCount + 1)
            for (i in 1..barCount) {
                val t = i.toFloat() / (barCount + 1).toFloat()
                val env = sin(t * PI).toFloat()
                val waveVal = if (isPlaying) {
                    (0.35f + 0.65f * kotlin.math.abs(sin((i * 0.7f + phase * 1.6f).toDouble())).toFloat())
                } else 0.16f
                val barHeight = (h * 0.28f * env * waveVal).coerceAtLeast(6f)
                val x = i * barSpacing
                drawLine(
                    color = primaryColor.copy(alpha = if (isPlaying) 0.45f else 0.2f),
                    start = Offset(x, centerY - barHeight),
                    end = Offset(x, centerY + barHeight),
                    strokeWidth = 5f,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

@Composable
fun MarqueeText(
    text: String,
    style: androidx.compose.ui.text.TextStyle,
    color: Color,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        style = style,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.basicMarquee(iterations = Int.MAX_VALUE)
    )
}

@Composable
fun EqualizerBars(
    isPlaying: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "eq")
    val bar1 by transition.animateFloat(
        initialValue = 0.25f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "b1"
    )
    val bar2 by transition.animateFloat(
        initialValue = 0.85f, targetValue = 0.2f,
        animationSpec = infiniteRepeatable(tween(560), RepeatMode.Reverse), label = "b2"
    )
    val bar3 by transition.animateFloat(
        initialValue = 0.35f, targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(380), RepeatMode.Reverse), label = "b3"
    )
    val bar4 by transition.animateFloat(
        initialValue = 0.7f, targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(500), RepeatMode.Reverse), label = "b4"
    )

    val heights = if (isPlaying) listOf(bar1, bar2, bar3, bar4) else listOf(0.22f, 0.22f, 0.22f, 0.22f)
    Row(
        modifier = modifier.height(18.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        heights.forEach { fraction ->
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height((18f * fraction).dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(accentColor)
            )
        }
    }
}

@Composable
fun TrackSeekBar(
    positionMs: Long,
    durationMs: Long,
    showRemaining: Boolean,
    accentColor: Color,
    onSeek: (Long) -> Unit,
    onToggleRemaining: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val safeDuration = durationMs.coerceAtLeast(1L)
    val fraction = if (isDragging) {
        dragFraction
    } else if (durationMs > 0L) {
        (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val shownPosition = if (isDragging && durationMs > 0L) (dragFraction * durationMs).toLong() else positionMs

    Column(modifier = modifier.fillMaxWidth()) {
        Slider(
            value = fraction,
            enabled = durationMs > 0L,
            onValueChange = {
                isDragging = true
                dragFraction = it
            },
            onValueChangeFinished = {
                isDragging = false
                if (durationMs > 0L) {
                    onSeek((dragFraction * durationMs).toLong())
                }
            },
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = StereoOutline.copy(alpha = 0.7f),
                disabledThumbColor = StereoTextMuted,
                disabledActiveTrackColor = StereoOutline,
                disabledInactiveTrackColor = StereoOutline.copy(alpha = 0.4f)
            ),
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = TimeFormat.formatMs(shownPosition),
                style = MaterialTheme.typography.labelLarge,
                color = StereoTextSecondary
            )
            Text(
                text = if (showRemaining) {
                    TimeFormat.formatRemaining(shownPosition, durationMs)
                } else {
                    if (durationMs > 0L) TimeFormat.formatMs(durationMs) else "--:--"
                },
                style = MaterialTheme.typography.labelLarge,
                color = StereoTextSecondary,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onToggleRemaining)
                    .padding(horizontal = 4.dp)
            )
        }
    }
}

@Composable
fun PlaybackControlsRow(
    status: PlaybackStatus,
    shuffleMode: ShuffleModeState,
    repeatMode: RepeatModeState,
    accentColor: Color,
    onPrevious: () -> Unit,
    onRewind: () -> Unit,
    onPlayPause: () -> Unit,
    onForward: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onStop: () -> Unit,
    showSeekControls: Boolean = true,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val mainButtonSize = if (compact) 68.dp else 78.dp
    val sideButtonSize = if (compact) 52.dp else 60.dp

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Primary transport controls (big automotive touch targets)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showSeekControls) {
                SecondaryControlButton(
                    iconRes = R.drawable.ic_replay_10,
                    contentDescription = "Retroceder 10 segundos",
                    onClick = onRewind,
                    size = if (compact) 42.dp else 48.dp
                )
            }
            TonalCircleButton(
                iconRes = R.drawable.ic_skip_previous,
                contentDescription = "Anterior",
                onClick = onPrevious,
                size = sideButtonSize
            )
            Box(
                modifier = Modifier
                    .size(mainButtonSize)
                    .shadow(
                        elevation = 16.dp,
                        shape = CircleShape,
                        ambientColor = accentColor.copy(alpha = 0.6f),
                        spotColor = accentColor.copy(alpha = 0.7f)
                    )
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(accentColor, accentColor.copy(alpha = 0.82f))
                        )
                    )
                    .clickable(onClick = onPlayPause),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(
                        if (status.isPlaying) R.drawable.ic_pause else R.drawable.ic_play
                    ),
                    contentDescription = if (status.isPlaying) "Pausar" else "Reproducir",
                    tint = Color(0xFF070B14),
                    modifier = Modifier.size(if (compact) 36.dp else 42.dp)
                )
            }
            TonalCircleButton(
                iconRes = R.drawable.ic_skip_next,
                contentDescription = "Siguiente",
                onClick = onNext,
                size = sideButtonSize
            )
            if (showSeekControls) {
                SecondaryControlButton(
                    iconRes = R.drawable.ic_forward_10,
                    contentDescription = "Avanzar 10 segundos",
                    onClick = onForward,
                    size = if (compact) 42.dp else 48.dp
                )
            }
        }

        // Secondary mode buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ModeChipButton(
                iconRes = R.drawable.ic_shuffle,
                label = "Aleatorio",
                active = shuffleMode == ShuffleModeState.ON,
                accentColor = accentColor,
                onClick = onToggleShuffle
            )
            ModeChipButton(
                iconRes = if (repeatMode == RepeatModeState.ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat,
                label = when (repeatMode) {
                    RepeatModeState.OFF -> "Repetir"
                    RepeatModeState.ALL -> "Todo"
                    RepeatModeState.ONE -> "Una"
                },
                active = repeatMode != RepeatModeState.OFF,
                accentColor = accentColor,
                onClick = onCycleRepeat
            )
            ModeChipButton(
                iconRes = R.drawable.ic_stop,
                label = "Detener",
                active = false,
                accentColor = accentColor,
                onClick = onStop
            )
        }
    }
}

@Composable
private fun TonalCircleButton(
    iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    size: Dp
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = StereoBgCardElevated.copy(alpha = 0.9f),
        border = androidx.compose.foundation.BorderStroke(1.dp, StereoOutline),
        modifier = Modifier.size(size)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = contentDescription,
                tint = StereoTextPrimary,
                modifier = Modifier.size(size * 0.52f)
            )
        }
    }
}

@Composable
private fun SecondaryControlButton(
    iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    size: Dp
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(size)
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
            tint = StereoTextSecondary,
            modifier = Modifier.size(26.dp)
        )
    }
}

@Composable
private fun ModeChipButton(
    iconRes: Int,
    label: String,
    active: Boolean,
    accentColor: Color,
    onClick: () -> Unit
) {
    val bg = if (active) accentColor.copy(alpha = 0.18f) else StereoBgCard.copy(alpha = 0.65f)
    val border = if (active) accentColor.copy(alpha = 0.6f) else StereoOutline.copy(alpha = 0.65f)
    val content = if (active) accentColor else StereoTextSecondary

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = label,
            tint = content,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = content
        )
    }
}

@Composable
fun VolumeBar(
    current: Int,
    max: Int,
    isMuted: Boolean,
    accentColor: Color,
    onVolumeChange: (Int) -> Unit,
    onToggleMute: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(StereoBgCard.copy(alpha = 0.68f))
            .border(1.dp, StereoOutline.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onToggleMute, modifier = Modifier.size(40.dp)) {
            Icon(
                painter = painterResource(
                    if (isMuted || current == 0) R.drawable.ic_volume_off else R.drawable.ic_volume_up
                ),
                contentDescription = "Silenciar",
                tint = if (isMuted) StereoTextMuted else accentColor,
                modifier = Modifier.size(22.dp)
            )
        }
        Slider(
            value = current.toFloat(),
            onValueChange = { onVolumeChange(it.toInt()) },
            valueRange = 0f..max.coerceAtLeast(1).toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = StereoTextPrimary,
                activeTrackColor = accentColor,
                inactiveTrackColor = StereoOutline
            ),
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "${((current * 100f) / max.coerceAtLeast(1)).toInt()}%",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = StereoTextSecondary,
            modifier = Modifier.width(42.dp)
        )
    }
}

@Composable
fun KaraokeLyricsBox(
    lyrics: List<LyricLine>,
    isSynced: Boolean,
    statusText: String,
    positionMs: Long,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val activeIndex = remember(lyrics, positionMs, isSynced) {
        if (!isSynced || lyrics.isEmpty()) -1
        else {
            val idx = lyrics.indexOfLast { it.timeMs <= positionMs + 300L }
            idx.coerceAtLeast(0)
        }
    }
    val listState = rememberLazyListState()

    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0 && activeIndex < lyrics.size) {
            listState.animateScrollToItem((activeIndex - 1).coerceAtLeast(0))
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(StereoBgCard.copy(alpha = 0.42f))
            .border(1.dp, StereoOutline.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (lyrics.isEmpty()) {
            Text(
                text = statusText.ifBlank { "Letra karaoke disponible con conexión a internet" },
                style = MaterialTheme.typography.bodyMedium,
                color = StereoTextMuted
            )
        } else {
            LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(lyrics) { idx, line ->
                    val isCurrent = isSynced && idx == activeIndex
                    val isPast = isSynced && idx < activeIndex
                    Text(
                        text = line.text,
                        style = if (isCurrent) {
                            MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                        } else {
                            MaterialTheme.typography.bodyLarge
                        },
                        color = when {
                            isCurrent -> StereoTextPrimary
                            isPast -> StereoTextMuted.copy(alpha = 0.72f)
                            else -> StereoTextSecondary.copy(alpha = 0.85f)
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isCurrent) accentColor.copy(alpha = 0.16f) else Color.Transparent)
                            .padding(horizontal = 8.dp, vertical = if (isCurrent) 4.dp else 1.dp)
                    )
                }
            }
        }
    }
}
