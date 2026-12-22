package com.example.ui.diary

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.MonthlyReadingBar
import com.example.data.model.ReadingDiaryStats
import com.example.data.repository.LibraryRepository
import com.example.data.stats.ReadingStatsCalculator
import kotlinx.coroutines.launch
import kotlin.math.abs

private val CoralChartAccent = Color(0xFFE5395A)

@Composable
fun ReadingDiaryScreen(
    libraryRepository: LibraryRepository,
    onNavigateBack: () -> Unit,
) {
    val stats by libraryRepository.observeReadingDiaryStats()
        .collectAsStateWithLifecycle(initialValue = ReadingDiaryStats())

    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
    val scope = rememberCoroutineScope()

    val statBadges = remember(stats) {
        listOf(
            StatBadgeData(
                value = stats.totalBooks.toString(),
                label = "Libros",
                icon = Icons.Outlined.AutoStories,
            ),
            StatBadgeData(
                value = if (stats.totalHours > 0) stats.totalHours.toString() else "${stats.totalMinutesRemainder}m",
                label = if (stats.totalHours > 0) "Horas" else "Tiempo",
                icon = Icons.Outlined.HourglassEmpty,
            ),
            StatBadgeData(
                value = stats.totalAudiobooks.toString(),
                label = "Audios",
                icon = Icons.Outlined.Headphones,
            ),
            StatBadgeData(
                value = stats.avgMinutesPerDay.toString(),
                label = "Min/día",
                icon = Icons.Outlined.Timer,
            ),
            StatBadgeData(
                value = stats.totalFormats.toString(),
                label = "Formatos",
                icon = Icons.Outlined.Category,
            ),
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier.testTag("diary_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_navigate_back),
                    )
                }
                Text(
                    text = "Diario de lectura",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 700.dp),
            ) {
                Spacer(modifier = Modifier.height(6.dp))

                // Fila superior de círculos estadísticos (como capturas 3 y 4)
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    items(statBadges, key = { it.label }) { badge ->
                        CircularStatBadge(badge = badge)
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                Spacer(modifier = Modifier.height(18.dp))

                // Paginador de gráficas: Mensual (curva acumulada) <-> Anual (barras 12 meses)
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(370.dp),
                ) { page ->
                    when (page) {
                        0 -> MonthlyCumulativeChartPage(stats = stats)
                        else -> YearlyMonthlyBarsPage(stats = stats)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Indicador de puntos inferior (● ○) clickable
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 24.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    repeat(2) { idx ->
                        val active = pagerState.currentPage == idx
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 5.dp)
                                .size(if (active) 9.dp else 8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (active) MaterialTheme.colorScheme.onBackground
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                                )
                                .clickable {
                                    scope.launch { pagerState.animateScrollToPage(idx) }
                                }
                                .testTag("diary_pager_dot_$idx"),
                        )
                    }
                }
            }
        }
    }
}

private data class StatBadgeData(
    val value: String,
    val label: String,
    val icon: ImageVector,
)

@Composable
private fun CircularStatBadge(badge: StatBadgeData) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.size(96.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = badge.value,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
            )
            Text(
                text = badge.label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Icon(
                imageVector = badge.icon,
                contentDescription = badge.label,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun MonthlyCumulativeChartPage(stats: ReadingDiaryStats) {
    val monthTitle = if (stats.currentMonthName.isNotBlank()) {
        "Tiempo de lectura en ${stats.currentMonthName}"
    } else {
        "Tiempo de lectura este mes"
    }
    val currTimeText = ReadingStatsCalculator.formatHoursMinutesEs(stats.currentMonthTotalSeconds)
    val diffSeconds = stats.currentMonthTotalSeconds - stats.lastMonthTotalSeconds
    val comparisonText = when {
        stats.currentMonthTotalSeconds == 0L && stats.lastMonthTotalSeconds == 0L ->
            "Abre un libro o reproduce un audio para empezar a registrar"
        diffSeconds > 0L ->
            "${ReadingStatsCalculator.formatHoursMinutesEs(diffSeconds)} más que el mes pasado"
        diffSeconds < 0L ->
            "${ReadingStatsCalculator.formatHoursMinutesEs(abs(diffSeconds))} menos que el mes pasado"
        else -> "Igual que el mes pasado"
    }

    val dottedColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
    ) {
        Text(
            text = monthTitle,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.HourglassEmpty,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = currTimeText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val curr = stats.currentMonthCumulativeMinutes
                val prev = stats.lastMonthCumulativeMinutes
                val totalDaysScale = maxOf(prev.size, curr.size, 28)
                val maxVal = maxOf(
                    curr.maxOrNull() ?: 0f,
                    prev.maxOrNull() ?: 0f,
                    1f,
                )

                val padTop = 18.dp.toPx()
                val padBottom = 16.dp.toPx()
                val chartH = (size.height - padTop - padBottom).coerceAtLeast(10f)
                val chartW = size.width.coerceAtLeast(10f)

                fun xForIndex(idx: Int): Float {
                    if (totalDaysScale <= 1) return 0f
                    return (idx.toFloat() / (totalDaysScale - 1).toFloat()) * chartW
                }

                fun yForValue(v: Float): Float {
                    val norm = (v / maxVal).coerceIn(0f, 1f)
                    return padTop + chartH * (1f - norm)
                }

                // Curva punteada del mes pasado
                if (prev.size >= 2) {
                    val prevPath = Path().apply {
                        moveTo(xForIndex(0), yForValue(prev[0]))
                        for (i in 1 until prev.size) {
                            val x0 = xForIndex(i - 1)
                            val y0 = yForValue(prev[i - 1])
                            val x1 = xForIndex(i)
                            val y1 = yForValue(prev[i])
                            val cx = (x0 + x1) / 2f
                            cubicTo(cx, y0, cx, y1, x1, y1)
                        }
                    }
                    drawPath(
                        path = prevPath,
                        color = dottedColor,
                        style = Stroke(
                            width = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 6.dp.toPx())),
                        ),
                    )
                }

                // Curva sólida coral del mes actual + relleno degradado vertical + punto brillante
                if (curr.isNotEmpty()) {
                    val effectiveCurr = if (curr.size == 1) listOf(0f, curr[0]) else curr
                    val linePath = Path().apply {
                        moveTo(xForIndex(0), yForValue(effectiveCurr[0]))
                        for (i in 1 until effectiveCurr.size) {
                            val x0 = xForIndex(i - 1)
                            val y0 = yForValue(effectiveCurr[i - 1])
                            val x1 = xForIndex(i)
                            val y1 = yForValue(effectiveCurr[i])
                            val cx = (x0 + x1) / 2f
                            cubicTo(cx, y0, cx, y1, x1, y1)
                        }
                    }

                    val lastIdx = effectiveCurr.lastIndex
                    val lastX = xForIndex(lastIdx)
                    val lastY = yForValue(effectiveCurr[lastIdx])
                    val bottomY = padTop + chartH

                    val areaPath = Path().apply {
                        addPath(linePath)
                        lineTo(lastX, bottomY)
                        lineTo(xForIndex(0), bottomY)
                        close()
                    }

                    drawPath(
                        path = areaPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                CoralChartAccent.copy(alpha = 0.28f),
                                CoralChartAccent.copy(alpha = 0.02f),
                            ),
                            startY = padTop,
                            endY = bottomY,
                        ),
                    )

                    drawPath(
                        path = linePath,
                        color = CoralChartAccent,
                        style = Stroke(
                            width = 3.5.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )

                    // Halo y punto final de hoy
                    drawCircle(
                        color = CoralChartAccent.copy(alpha = 0.25f),
                        radius = 11.dp.toPx(),
                        center = Offset(lastX, lastY),
                    )
                    drawCircle(
                        color = CoralChartAccent,
                        radius = 5.dp.toPx(),
                        center = Offset(lastX, lastY),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = comparisonText,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun YearlyMonthlyBarsPage(stats: ReadingDiaryStats) {
    val avgText = "${ReadingStatsCalculator.formatHoursMinutesEs(stats.yearlyAverageSecondsPerMonth)} de promedio"
    val bars: List<MonthlyReadingBar> = stats.yearlyMonthlyBars
    val maxMinutes = remember(bars) {
        (bars.maxOfOrNull { it.totalMinutes } ?: 0).coerceAtLeast(1)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
    ) {
        Text(
            text = "Tiempo de lectura este año",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 4.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.HourglassEmpty,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = avgText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        Spacer(modifier = Modifier.height(22.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            bars.forEach { bar ->
                val heightFraction = if (bar.totalMinutes <= 0) {
                    0.02f
                } else {
                    (bar.totalMinutes.toFloat() / maxMinutes.toFloat()).coerceIn(0.06f, 1f)
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Text(
                        text = ReadingStatsCalculator.formatBarTopLabel(bar.totalMinutes),
                        fontSize = 11.sp,
                        color = if (bar.totalMinutes > 0) {
                            MaterialTheme.colorScheme.onBackground
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                        },
                        maxLines = 1,
                    )
                    Spacer(modifier = Modifier.height(5.dp))
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Canvas(
                            modifier = Modifier
                                .width(11.dp)
                                .fillMaxHeight(heightFraction),
                        ) {
                            drawRoundRect(
                                color = if (bar.totalMinutes > 0) {
                                    CoralChartAccent
                                } else {
                                    CoralChartAccent.copy(alpha = 0.25f)
                                },
                                topLeft = Offset.Zero,
                                size = Size(size.width, size.height),
                                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = bar.monthLabel,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
