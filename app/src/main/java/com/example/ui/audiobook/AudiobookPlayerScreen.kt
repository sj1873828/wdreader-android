package com.example.ui.audiobook

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay30
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.audio.AudiobookPlaybackManager
import com.example.data.model.AudiobookEpisode
import com.example.data.model.AudiobookGroup
import com.example.data.repository.LibraryRepository
import com.example.data.tts.TtsTextProcessor
import com.example.ui.components.FullScreenCircularTimerOverlay
import com.example.ui.theme.LoraFontFamily
import java.io.File
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudiobookPlayerScreen(
    audiobookKey: String,
    libraryRepository: LibraryRepository,
    playbackManager: AudiobookPlaybackManager,
    onNavigateBack: () -> Unit,
) {
    val audiobooks by libraryRepository.observeAudiobooks().collectAsStateWithLifecycle(emptyList())
    val playbackState by playbackManager.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var showTimerOverlay by remember { mutableStateOf(false) }
    var showEpisodePickerSheet by remember { mutableStateOf(false) }

    val matchingGroup: AudiobookGroup? = remember(audiobooks, audiobookKey) {
        audiobooks.firstOrNull { it.key == audiobookKey }
    }

    LaunchedEffect(matchingGroup?.key) {
        if (matchingGroup != null && playbackState.audiobookKey != matchingGroup.key) {
            playbackManager.openAudiobook(matchingGroup, autoPlay = false)
        }
    }

    val playerAccent = MaterialTheme.colorScheme.primary
    val pillContainer = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f)
    val pillContent = MaterialTheme.colorScheme.onPrimaryContainer

    val episodes = if (playbackState.audiobookKey == audiobookKey && playbackState.episodes.isNotEmpty()) {
        playbackState.episodes
    } else {
        matchingGroup?.episodes.orEmpty()
    }
    val title = playbackState.audiobookTitle.ifBlank { matchingGroup?.title ?: audiobookKey }
    val coverPath = playbackState.coverPath ?: matchingGroup?.coverPath
    val currentEpisodeIdx = if (playbackState.audiobookKey == audiobookKey) {
        playbackState.currentEpisodeIndex
    } else {
        matchingGroup?.currentEpisodeIndex ?: 0
    }
    val currentEpisode = episodes.getOrNull(currentEpisodeIdx)
    val durationMs = playbackState.durationMs.coerceAtLeast(currentEpisode?.durationMs ?: 0L)
    val positionMs = playbackState.positionMs.coerceIn(0L, durationMs.coerceAtLeast(1L))

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    val sliderFraction = if (isScrubbing) {
        scrubFraction
    } else if (durationMs > 0L) {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val displayedPositionMs = if (isScrubbing) (scrubFraction * durationMs).toLong() else positionMs
    val displayedRemainingMs = (durationMs - displayedPositionMs).coerceAtLeast(0L)

    val pctBook = playbackState.bookProgressPercent
    val remainingBookClock = AudiobookPlaybackManager.formatClock(playbackState.totalRemainingMs)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("audiobook_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_navigate_back),
                    )
                }
                Text(
                    text = if (episodes.size > 1) "Audiolibro · ${episodes.size} episodios" else "Audiolibro",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 560.dp)
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(modifier = Modifier.height(6.dp))

                    // Portada cuadrada centrada con esquinas redondeadas
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.72f)
                            .widthIn(max = 276.dp)
                            .aspectRatio(1f)
                            .shadow(
                                elevation = 16.dp,
                                shape = RoundedCornerShape(18.dp),
                                ambientColor = playerAccent.copy(alpha = 0.25f),
                            )
                            .clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        val coverFile = coverPath?.let(::File)?.takeIf { it.exists() && it.length() > 0L }
                        if (coverFile != null) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(coverFile)
                                    .crossfade(false)
                                    .build(),
                                contentDescription = title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.linearGradient(
                                            colors = listOf(
                                                MaterialTheme.colorScheme.primary,
                                                MaterialTheme.colorScheme.primaryContainer,
                                            ),
                                        ),
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(18.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Headphones,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(56.dp),
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontFamily = LoraFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        textAlign = TextAlign.Center,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        if (playbackState.isLoadingTrack) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.35f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.onPrimary)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(22.dp))

                    // Bloque de título editorial + subtítulo alineado a todo el ancho como en la referencia
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.Start,
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontFamily = LoraFontFamily,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val subtitleLine = buildString {
                            val epTitle = currentEpisode?.title
                            if (!epTitle.isNullOrBlank() && !epTitle.equals(title, ignoreCase = true)) {
                                append(epTitle)
                            } else {
                                append("Audiolibro")
                            }
                            currentEpisode?.format?.extension?.uppercase()?.let { ext ->
                                append(" · $ext")
                            }
                        }
                        Text(
                            text = subtitleLine,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontFamily = LoraFontFamily,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Barra segmentada por episodios/capítulos + porcentaje y tiempo restante del libro
                    SegmentedEpisodeProgressBar(
                        episodesCount = episodes.size,
                        currentEpisodeIndex = currentEpisodeIdx,
                        currentEpisodeFraction = sliderFraction,
                        bookFraction = (pctBook / 100f).coerceIn(0f, 1f),
                        accentColor = playerAccent,
                        onSelectSegment = { segIndex, segCount ->
                            if (episodes.size > 1) {
                                val targetEp = ((segIndex.toFloat() / segCount.toFloat()) * episodes.size)
                                    .toInt()
                                    .coerceIn(0, episodes.lastIndex)
                                playbackManager.selectEpisode(targetEp, autoPlay = playbackState.isPlaying)
                            } else if (durationMs > 0L) {
                                val targetPos = ((segIndex.toFloat() / segCount.toFloat()) * durationMs).toLong()
                                playbackManager.seekToMs(targetPos)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("audiobook_segmented_progress"),
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "$pctBook% del libro",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f),
                        )
                        Text(
                            text = "$remainingBookClock restantes",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    AnimatedVisibility(visible = playbackState.errorMessage != null) {
                        Text(
                            text = playbackState.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Slider fino del episodio actual con reloj transcurrido y restante
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = AudiobookPlaybackManager.formatClock(displayedPositionMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.widthIn(min = 48.dp),
                        )
                        Slider(
                            value = sliderFraction,
                            onValueChange = { fraction ->
                                isScrubbing = true
                                scrubFraction = fraction
                            },
                            onValueChangeFinished = {
                                val target = (scrubFraction * durationMs).toLong()
                                isScrubbing = false
                                playbackManager.seekToMs(target)
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = playerAccent,
                                activeTrackColor = playerAccent,
                                inactiveTrackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("audiobook_seek_slider"),
                        )
                        Text(
                            text = "-${AudiobookPlaybackManager.formatClock(displayedRemainingMs)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.End,
                            modifier = Modifier.widthIn(min = 54.dp),
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Controles principales: Temporizador, -30s, Play/Pausa, +30s, Velocidad 1x
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = { showTimerOverlay = true },
                            modifier = Modifier
                                .size(52.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("audiobook_timer_button"),
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Default.Bedtime,
                                    contentDescription = "Temporizador de apagado",
                                    tint = if (playbackState.timerActive) playerAccent
                                    else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(22.dp),
                                )
                                if (playbackState.timerActive && playbackState.timerRemainingSeconds > 0) {
                                    Text(
                                        text = TtsTextProcessor.formatDurationClock(playbackState.timerRemainingSeconds),
                                        fontSize = 10.sp,
                                        color = playerAccent,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = { playbackManager.skipSeconds(-30) },
                            modifier = Modifier
                                .size(52.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("audiobook_rewind_30"),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Replay30,
                                contentDescription = "Retroceder 30 segundos",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(32.dp),
                            )
                        }

                        Surface(
                            onClick = { playbackManager.togglePlayPause() },
                            shape = CircleShape,
                            color = playerAccent,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            shadowElevation = 6.dp,
                            modifier = Modifier
                                .size(68.dp)
                                .testTag("audiobook_play_pause_button"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (playbackState.isPlaying) {
                                        Icons.Default.Pause
                                    } else {
                                        Icons.Default.PlayArrow
                                    },
                                    contentDescription = if (playbackState.isPlaying) "Pausar" else "Reproducir",
                                    modifier = Modifier.size(36.dp),
                                )
                            }
                        }

                        IconButton(
                            onClick = { playbackManager.skipSeconds(30) },
                            modifier = Modifier
                                .size(52.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("audiobook_forward_30"),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Forward30,
                                contentDescription = "Avanzar 30 segundos",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(32.dp),
                            )
                        }

                        Surface(
                            onClick = { playbackManager.cyclePlaybackSpeed() },
                            shape = RoundedCornerShape(12.dp),
                            color = Color.Transparent,
                            modifier = Modifier
                                .size(52.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("audiobook_speed_button"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                val speedText = if (playbackState.playbackSpeed % 1.0f == 0f) {
                                    "${playbackState.playbackSpeed.toInt()}x"
                                } else {
                                    "${"%.2f".format(playbackState.playbackSpeed).trimEnd('0').trimEnd('.')}x"
                                }
                                Text(
                                    text = speedText,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(22.dp))

                    // Barra inferior de episodios estilo referencia: Anterior + Cápsula desplegable + Siguiente
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val hasPrev = currentEpisodeIdx > 0
                        val hasNext = currentEpisodeIdx < episodes.lastIndex

                        Surface(
                            onClick = {
                                if (hasPrev) {
                                    playbackManager.selectEpisode(
                                        currentEpisodeIdx - 1,
                                        autoPlay = playbackState.isPlaying,
                                    )
                                }
                            },
                            enabled = hasPrev,
                            shape = CircleShape,
                            color = pillContainer,
                            contentColor = pillContent,
                            modifier = Modifier
                                .size(54.dp)
                                .alpha(if (hasPrev) 1f else 0.42f)
                                .testTag("audiobook_prev_episode"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.SkipPrevious,
                                    contentDescription = "Episodio anterior",
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }

                        Surface(
                            onClick = {
                                if (episodes.isNotEmpty()) {
                                    showEpisodePickerSheet = true
                                }
                            },
                            shape = RoundedCornerShape(28.dp),
                            color = pillContainer,
                            contentColor = pillContent,
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp)
                                .testTag("audiobook_episode_picker_pill"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (episodes.size > 1) {
                                            "Episodio ${currentEpisodeIdx + 1} de ${episodes.size}"
                                        } else {
                                            "Episodio 1 de 1"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = pillContent.copy(alpha = 0.78f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = currentEpisode?.title ?: title,
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontFamily = LoraFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = pillContent,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Seleccionar episodio",
                                    tint = pillContent,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }

                        Surface(
                            onClick = {
                                if (hasNext) {
                                    playbackManager.selectEpisode(
                                        currentEpisodeIdx + 1,
                                        autoPlay = playbackState.isPlaying,
                                    )
                                }
                            },
                            enabled = hasNext,
                            shape = CircleShape,
                            color = pillContainer,
                            contentColor = pillContent,
                            modifier = Modifier
                                .size(54.dp)
                                .alpha(if (hasNext) 1f else 0.42f)
                                .testTag("audiobook_next_episode"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.SkipNext,
                                    contentDescription = "Siguiente episodio",
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Listado completo de episodios cuando hay múltiples archivos
            if (episodes.size > 1) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 580.dp)
                            .padding(horizontal = 20.dp)
                            .padding(top = 26.dp, bottom = 8.dp),
                    ) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Episodios (${episodes.size})",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = LoraFontFamily,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                }

                itemsIndexed(episodes, key = { _, ep -> ep.id }) { index, episode ->
                    val isCurrent = index == currentEpisodeIdx
                    EpisodeListRow(
                        index = index,
                        episode = episode,
                        isCurrent = isCurrent,
                        isPlaying = isCurrent && playbackState.isPlaying,
                        accentColor = playerAccent,
                        onClick = { playbackManager.selectEpisode(index, autoPlay = true) },
                    )
                }
            }
        }
    }

    if (showEpisodePickerSheet && episodes.isNotEmpty()) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showEpisodePickerSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp),
            ) {
                Text(
                    text = "Episodios (${episodes.size})",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height((episodes.size * 68).coerceIn(140, 420).dp),
                    contentPadding = PaddingValues(vertical = 8.dp),
                ) {
                    itemsIndexed(episodes, key = { _, ep -> "sheet_${ep.id}" }) { idx, ep ->
                        val isCurrent = idx == currentEpisodeIdx
                        EpisodeListRow(
                            index = idx,
                            episode = ep,
                            isCurrent = isCurrent,
                            isPlaying = isCurrent && playbackState.isPlaying,
                            accentColor = playerAccent,
                            onClick = {
                                showEpisodePickerSheet = false
                                playbackManager.selectEpisode(idx, autoPlay = true)
                            },
                        )
                    }
                }
            }
        }
    }

    if (showTimerOverlay) {
        FullScreenCircularTimerOverlay(
            timerActive = playbackState.timerActive,
            remainingSeconds = playbackState.timerRemainingSeconds,
            onStartTimer = { mins -> playbackManager.startSleepTimer(mins) },
            onCancelTimer = { playbackManager.cancelSleepTimer() },
            onDismiss = { showTimerOverlay = false },
        )
    }
}

@Composable
private fun SegmentedEpisodeProgressBar(
    episodesCount: Int,
    currentEpisodeIndex: Int,
    currentEpisodeFraction: Float,
    bookFraction: Float,
    accentColor: Color,
    onSelectSegment: (segmentIndex: Int, totalSegments: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val safeEpisodes = episodesCount.coerceAtLeast(1)
    val segmentCount = when {
        safeEpisodes == 1 -> 10
        safeEpisodes <= 20 -> safeEpisodes
        else -> 20
    }
    val activeSegmentIdx = if (safeEpisodes == 1) {
        (bookFraction * segmentCount).toInt().coerceIn(0, segmentCount - 1)
    } else {
        ((currentEpisodeIndex.toFloat() / safeEpisodes.toFloat()) * segmentCount)
            .toInt()
            .coerceIn(0, segmentCount - 1)
    }
    val activeFillFraction = if (safeEpisodes == 1) {
        val exactSeg = bookFraction * segmentCount
        (exactSeg - activeSegmentIdx).coerceIn(0.08f, 1f)
    } else {
        currentEpisodeFraction.coerceIn(0.08f, 1f)
    }

    Row(
        modifier = modifier.height(48.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until segmentCount) {
            val isCompleted = i < activeSegmentIdx
            val isActive = i == activeSegmentIdx
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clickable { onSelectSegment(i, segmentCount) },
                contentAlignment = Alignment.CenterStart,
            ) {
                val trackHeight = 6.dp
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(trackHeight)
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (isCompleted) accentColor else accentColor.copy(alpha = 0.18f),
                        ),
                ) {
                    if (isActive) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(activeFillFraction)
                                .clip(RoundedCornerShape(50))
                                .background(accentColor),
                        )
                    }
                }

                if (isActive) {
                    val dotSize = 11.dp
                    val maxOffsetPx = (constraints.maxWidth - dotSize.value * (constraints.maxWidth / maxWidth.value)).coerceAtLeast(0f)
                    val dotX = (maxOffsetPx * activeFillFraction).roundToInt()
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(x = dotX, y = 0) }
                            .size(dotSize)
                            .clip(CircleShape)
                            .background(accentColor),
                    )
                }
            }
        }
    }
}

@Composable
private fun EpisodeListRow(
    index: Int,
    episode: AudiobookEpisode,
    isCurrent: Boolean,
    isPlaying: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isCurrent) {
            accentColor.copy(alpha = 0.12f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        },
        border = if (isCurrent) {
            BorderStroke(1.dp, accentColor.copy(alpha = 0.35f))
        } else {
            null
        },
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 580.dp)
            .padding(horizontal = 20.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("audiobook_episode_row_$index"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(
                        if (isCurrent) accentColor else MaterialTheme.colorScheme.surface,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (isPlaying) {
                    Icon(
                        imageVector = Icons.Default.GraphicEq,
                        contentDescription = "Reproduciendo",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                } else {
                    Text(
                        text = "${index + 1}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isCurrent) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = episode.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isCurrent) accentColor else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val durText = if (episode.durationMs > 0L) {
                    AudiobookPlaybackManager.formatClock(episode.durationMs)
                } else {
                    episode.format.extension.uppercase()
                }
                Text(
                    text = "$durText · ${episode.format.extension.uppercase()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (episode.localPath == null && !episode.remotePath.isNullOrBlank()) {
                Icon(
                    imageVector = Icons.Default.CloudDownload,
                    contentDescription = "Disponible en WebDAV",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            } else {
                Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isPlaying) "Pausar" else "Reproducir episodio",
                    tint = if (isCurrent) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}
