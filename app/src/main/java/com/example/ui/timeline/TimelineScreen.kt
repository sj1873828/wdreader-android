package com.example.ui.timeline

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.SettingsRepository
import com.example.data.model.BookFormat
import com.example.data.model.BookmarkItem
import com.example.data.model.TimelineEventItem
import com.example.data.model.TimelineEventType
import com.example.data.repository.LibraryRepository
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class TimelineJumpTarget(
    val loc: String?,
    val page: Int,
)

@Composable
fun TimelineScreen(
    bookFileName: String,
    initialTab: Int = 1, // 0 = Marcadores, 1 = Historial
    libraryRepository: LibraryRepository,
    settingsRepository: SettingsRepository,
    onJumpToPosition: (TimelineJumpTarget) -> Unit,
    onNavigateBack: () -> Unit,
) {
    val settings by settingsRepository.settingsFlow.collectAsStateWithLifecycle(
        initialValue = com.example.data.model.AppSettings(),
    )
    val bookmarks by libraryRepository.observeBookmarks(bookFileName).collectAsStateWithLifecycle(emptyList())
    val timelineEvents by libraryRepository.observeTimelineEvents(bookFileName).collectAsStateWithLifecycle(emptyList())
    val ttsHistory by libraryRepository.observeTtsHistory(bookFileName).collectAsStateWithLifecycle(emptyList())

    // Estética de la página actual del lector (paperTheme)
    val paper = settings.readerPreferences.paperTheme
    val isDarkSurface = paper.background.luminance() < 0.4f
    val cardBg = if (isDarkSurface) {
        Color(
            red = (paper.background.red + 0.06f).coerceAtMost(1f),
            green = (paper.background.green + 0.06f).coerceAtMost(1f),
            blue = (paper.background.blue + 0.07f).coerceAtMost(1f),
        )
    } else {
        Color(
            red = (paper.background.red - 0.045f).coerceAtLeast(0f),
            green = (paper.background.green - 0.045f).coerceAtLeast(0f),
            blue = (paper.background.blue - 0.04f).coerceAtLeast(0f),
        )
    }
    val pillContainerBg = if (isDarkSurface) {
        Color.White.copy(alpha = 0.09f)
    } else {
        Color.Black.copy(alpha = 0.06f)
    }

    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 1)) }

    // Combinar eventos del timeline con cualquier registro histórico TTS previo
    val mergedEvents = remember(timelineEvents, ttsHistory) {
        if (timelineEvents.isNotEmpty()) {
            timelineEvents
        } else {
            ttsHistory.map { entry ->
                TimelineEventItem(
                    id = entry.id,
                    bookFileName = entry.bookFileName,
                    timestamp = entry.timestamp,
                    eventType = TimelineEventType.PLAYED,
                    detailLabel = "Reproducido · Lectura en voz",
                    positionLabel = entry.positionLabel,
                    loc = entry.loc,
                    page = entry.page,
                )
            }
        }
    }

    val groupedEvents = remember(mergedEvents) {
        groupByRelativeDay(mergedEvents) { it.timestamp }
    }
    val groupedBookmarks = remember(bookmarks) {
        groupByRelativeDay(bookmarks) { it.timestamp }
    }

    val displayTitle = bookFileName.substringBeforeLast('.')
    val displayFormat = BookFormat.fromFileName(bookFileName).label

    Scaffold(
        containerColor = paper.background,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(paper.background)
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("timeline_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_navigate_back),
                            tint = paper.text,
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = displayTitle,
                            style = MaterialTheme.typography.titleLarge,
                            fontFamily = settings.readerPreferences.fontOption.fontFamily,
                            fontWeight = FontWeight.SemiBold,
                            color = paper.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Línea de tiempo · $displayFormat",
                            style = MaterialTheme.typography.bodySmall,
                            color = paper.secondaryText,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Selector tipo píldora segmentada (Marcadores N | Historial)
                Surface(
                    shape = RoundedCornerShape(50),
                    color = pillContainerBg,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 560.dp)
                        .align(Alignment.CenterHorizontally)
                        .padding(horizontal = 4.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        SegmentedTimelineTab(
                            icon = Icons.Default.Bookmark,
                            label = "Marcadores",
                            badge = bookmarks.size.takeIf { it > 0 }?.toString(),
                            selected = selectedTab == 0,
                            paperText = paper.text,
                            paperAccent = paper.accent,
                            activeBg = cardBg,
                            onClick = { selectedTab = 0 },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("timeline_tab_bookmarks"),
                        )
                        SegmentedTimelineTab(
                            icon = Icons.Default.History,
                            label = "Historial",
                            badge = null,
                            selected = selectedTab == 1,
                            paperText = paper.text,
                            paperAccent = paper.accent,
                            activeBg = cardBg,
                            onClick = { selectedTab = 1 },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("timeline_tab_history"),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (selectedTab == 0) {
                if (groupedBookmarks.isEmpty()) {
                    item {
                        EmptyTimelineCard(
                            title = "Sin marcadores guardados",
                            subtitle = "Añade marcadores mientras lees para verlos organizados cronológicamente aquí.",
                            cardBg = cardBg,
                            textColor = paper.text,
                            secondaryColor = paper.secondaryText,
                        )
                    }
                } else {
                    groupedBookmarks.forEach { (dayLabel, marks) ->
                        item(key = "bm_$dayLabel") {
                            TimelineDaySectionHeader(label = dayLabel, color = paper.secondaryText)
                            Spacer(modifier = Modifier.height(8.dp))
                            BookmarkTimelineCard(
                                bookmarks = marks,
                                cardBg = cardBg,
                                textColor = paper.text,
                                secondaryColor = paper.secondaryText,
                                accentColor = paper.accent,
                                onSelectBookmark = { bm ->
                                    onJumpToPosition(
                                        TimelineJumpTarget(loc = bm.loc, page = bm.page ?: 0),
                                    )
                                },
                            )
                        }
                    }
                }
            } else {
                if (groupedEvents.isEmpty()) {
                    item {
                        EmptyTimelineCard(
                            title = "Aún no hay actividad registrada",
                            subtitle = "Pulsa \"Escuchar\" o activa el temporizador mientras lees para registrar tu historial cronológico.",
                            cardBg = cardBg,
                            textColor = paper.text,
                            secondaryColor = paper.secondaryText,
                        )
                    }
                } else {
                    groupedEvents.forEach { (dayLabel, events) ->
                        item(key = "ev_$dayLabel") {
                            TimelineDaySectionHeader(label = dayLabel, color = paper.secondaryText)
                            Spacer(modifier = Modifier.height(8.dp))
                            HistoryTimelineCard(
                                events = events,
                                cardBg = cardBg,
                                textColor = paper.text,
                                secondaryColor = paper.secondaryText,
                                accentColor = paper.accent,
                                onSelectEvent = { ev ->
                                    onJumpToPosition(
                                        TimelineJumpTarget(loc = ev.loc, page = ev.page),
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SegmentedTimelineTab(
    icon: ImageVector,
    label: String,
    badge: String?,
    selected: Boolean,
    paperText: Color,
    paperAccent: Color,
    activeBg: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (selected) paperAccent else Color.Transparent,
        shadowElevation = if (selected) 2.dp else 0.dp,
        modifier = modifier.height(42.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val fg = if (selected) {
                if (paperAccent.luminance() > 0.55f) Color(0xFF111113) else Color.White
            } else {
                paperText
            }
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = fg,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            if (!badge.isNullOrBlank()) {
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelMedium,
                    color = fg.copy(alpha = 0.8f),
                )
            }
        }
    }
}

@Composable
private fun TimelineDaySectionHeader(
    label: String,
    color: Color,
) {
    Text(
        text = label,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = color,
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 580.dp)
            .padding(horizontal = 6.dp),
    )
}

@Composable
private fun HistoryTimelineCard(
    events: List<TimelineEventItem>,
    cardBg: Color,
    textColor: Color,
    secondaryColor: Color,
    accentColor: Color,
    onSelectEvent: (TimelineEventItem) -> Unit,
) {
    val timeFormatter = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = cardBg,
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 580.dp)
            .border(1.dp, textColor.copy(alpha = 0.08f), RoundedCornerShape(22.dp)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 18.dp),
        ) {
            events.forEachIndexed { idx, event ->
                val isFirst = idx == 0
                val isLast = idx == events.lastIndex
                val prevEvent = events.getOrNull(idx - 1)
                val nextEvent = events.getOrNull(idx + 1)

                val topGapLarge = prevEvent != null && (prevEvent.timestamp - event.timestamp) > 25 * 60 * 1000L
                val bottomGapLarge = nextEvent != null && (event.timestamp - nextEvent.timestamp) > 25 * 60 * 1000L

                val isMinorDot = event.eventType == TimelineEventType.INTERRUPTED
                val iconData = timelineBadgeStyle(event.eventType, accentColor)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    verticalAlignment = Alignment.Top,
                ) {
                    // Columna de hora (izquierda)
                    Text(
                        text = timeFormatter.format(Date(event.timestamp)),
                        style = MaterialTheme.typography.labelMedium,
                        color = secondaryColor,
                        modifier = Modifier
                            .width(48.dp)
                            .padding(top = if (isMinorDot) 2.dp else 7.dp),
                    )

                    // Columna de nodo + línea vertical continua o punteada
                    Column(
                        modifier = Modifier
                            .width(38.dp)
                            .fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (!isFirst) {
                            TimelineSegmentLine(
                                color = secondaryColor.copy(alpha = 0.45f),
                                dotted = topGapLarge,
                                modifier = Modifier.height(8.dp),
                            )
                        } else {
                            Spacer(modifier = Modifier.height(if (isMinorDot) 4.dp else 0.dp))
                        }

                        if (isMinorDot) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(secondaryColor.copy(alpha = 0.7f)),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(iconData.second.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = iconData.first,
                                    contentDescription = event.detailLabel,
                                    tint = iconData.second,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                        }

                        if (!isLast) {
                            TimelineSegmentLine(
                                color = secondaryColor.copy(alpha = 0.45f),
                                dotted = bottomGapLarge,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(22.dp),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    // Columna de contenido + píldora de posición clickable
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(
                                top = if (isMinorDot) 0.dp else 4.dp,
                                bottom = if (isLast) 0.dp else 18.dp,
                            ),
                    ) {
                        Text(
                            text = event.detailLabel,
                            style = if (isMinorDot) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyLarge,
                            color = if (isMinorDot) secondaryColor else textColor,
                            fontWeight = if (isMinorDot) FontWeight.Normal else FontWeight.Medium,
                        )
                        if (event.positionLabel.isNotBlank() && !isMinorDot) {
                            Spacer(modifier = Modifier.height(7.dp))
                            Surface(
                                onClick = { onSelectEvent(event) },
                                shape = RoundedCornerShape(50),
                                color = accentColor.copy(alpha = 0.16f),
                                modifier = Modifier.testTag("timeline_jump_pill_${event.id}"),
                            ) {
                                Text(
                                    text = event.positionLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = accentColor,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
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
private fun BookmarkTimelineCard(
    bookmarks: List<BookmarkItem>,
    cardBg: Color,
    textColor: Color,
    secondaryColor: Color,
    accentColor: Color,
    onSelectBookmark: (BookmarkItem) -> Unit,
) {
    val timeFormatter = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = cardBg,
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 580.dp)
            .border(1.dp, textColor.copy(alpha = 0.08f), RoundedCornerShape(22.dp)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 18.dp),
        ) {
            bookmarks.forEachIndexed { idx, mark ->
                val isLast = idx == bookmarks.lastIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelectBookmark(mark) },
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(
                        text = timeFormatter.format(Date(mark.timestamp)),
                        style = MaterialTheme.typography.labelMedium,
                        color = secondaryColor,
                        modifier = Modifier
                            .width(48.dp)
                            .padding(top = 7.dp),
                    )

                    Column(
                        modifier = Modifier
                            .width(38.dp)
                            .fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(accentColor.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bookmark,
                                contentDescription = "Marcador",
                                tint = accentColor,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        if (!isLast) {
                            TimelineSegmentLine(
                                color = secondaryColor.copy(alpha = 0.45f),
                                dotted = false,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(20.dp),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(top = 4.dp, bottom = if (isLast) 0.dp else 18.dp),
                    ) {
                        Text(
                            text = "Marcador guardado",
                            style = MaterialTheme.typography.bodyLarge,
                            color = textColor,
                            fontWeight = FontWeight.Medium,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = accentColor.copy(alpha = 0.16f),
                        ) {
                            Text(
                                text = mark.name,
                                style = MaterialTheme.typography.labelMedium,
                                color = accentColor,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineSegmentLine(
    color: Color,
    dotted: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.width(2.dp)) {
        val centerX = size.width / 2f
        val effect = if (dotted) {
            PathEffect.dashPathEffect(floatArrayOf(5f, 7f), 0f)
        } else {
            null
        }
        drawLine(
            color = color,
            start = Offset(centerX, 0f),
            end = Offset(centerX, size.height),
            strokeWidth = 2.dp.toPx(),
            pathEffect = effect,
        )
    }
}

@Composable
private fun EmptyTimelineCard(
    title: String,
    subtitle: String,
    cardBg: Color,
    textColor: Color,
    secondaryColor: Color,
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = cardBg,
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 580.dp),
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = textColor,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = secondaryColor,
            )
        }
    }
}

private fun timelineBadgeStyle(
    type: TimelineEventType,
    accent: Color,
): Pair<ImageVector, Color> = when (type) {
    TimelineEventType.PLAYED -> Icons.Default.PlayArrow to accent
    TimelineEventType.PAUSED -> Icons.Default.Pause to accent
    TimelineEventType.INTERRUPTED -> Icons.Default.Pause to accent
    TimelineEventType.TIMER_ON -> Icons.Default.Bedtime to Color(0xFF7E57C2)
    TimelineEventType.TIMER_ENDED -> Icons.Default.NotificationsOff to Color(0xFF7E57C2)
    TimelineEventType.AUDIOBOOK_PLAY -> Icons.Default.Headphones to accent
    TimelineEventType.AUDIOBOOK_PAUSE -> Icons.Default.Pause to accent
}

private fun <T> groupByRelativeDay(
    items: List<T>,
    timestampSelector: (T) -> Long,
): List<Pair<String, List<T>>> {
    if (items.isEmpty()) return emptyList()
    val now = Calendar.getInstance()
    val calItem = Calendar.getInstance()
    val dateFmt = SimpleDateFormat("d 'de' MMMM", Locale("es", "ES"))

    val map = linkedMapOf<String, MutableList<T>>()
    items.forEach { item ->
        val ts = timestampSelector(item)
        calItem.timeInMillis = ts
        val sameYear = calItem.get(Calendar.YEAR) == now.get(Calendar.YEAR)
        val dayDiff = if (sameYear) {
            now.get(Calendar.DAY_OF_YEAR) - calItem.get(Calendar.DAY_OF_YEAR)
        } else {
            999
        }
        val hourOfDay = calItem.get(Calendar.HOUR_OF_DAY)
        val header = when {
            dayDiff == 0 && hourOfDay < 13 -> "Esta mañana"
            dayDiff == 0 -> "Hoy"
            dayDiff == 1 && hourOfDay >= 20 -> "Anoche"
            dayDiff == 1 -> "Ayer"
            else -> dateFmt.format(Date(ts))
        }
        map.getOrPut(header) { mutableListOf() }.add(item)
    }
    return map.entries.map { it.key to it.value }
}
