package com.example.data.stats

import com.example.data.local.ReadingSessionEntity
import com.example.data.model.BookItem
import com.example.data.model.MonthlyReadingBar
import com.example.data.model.ReadingDiaryStats
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

object ReadingStatsCalculator {

    private val fullMonthNamesEs = listOf(
        "enero", "febrero", "marzo", "abril", "mayo", "junio",
        "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre",
    )

    private val shortMonthNamesEs = listOf(
        "Ene", "Feb", "Mar", "Abr", "May", "Jun",
        "Jul", "Ago", "Sep", "Oct", "Nov", "Dic",
    )

    fun compute(
        books: List<BookItem>,
        audiobooksCount: Int,
        sessions: List<ReadingSessionEntity>,
        nowMillis: Long = System.currentTimeMillis(),
    ): ReadingDiaryStats {
        val totalSecondsAll = sessions.sumOf { it.durationSeconds.coerceAtLeast(0L) }
        val totalHours = (totalSecondsAll / 3600L).toInt()
        val totalMinutesRem = ((totalSecondsAll % 3600L) / 60L).toInt()

        val calNow = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val currentYear = calNow.get(Calendar.YEAR)
        val currentMonth = calNow.get(Calendar.MONTH)
        val currentDayOfMonth = calNow.get(Calendar.DAY_OF_MONTH).coerceAtLeast(1)

        val calPrev = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            add(Calendar.MONTH, -1)
        }
        val prevYear = calPrev.get(Calendar.YEAR)
        val prevMonth = calPrev.get(Calendar.MONTH)
        val daysInPrevMonth = calPrev.getActualMaximum(Calendar.DAY_OF_MONTH).coerceAtLeast(28)

        val currentMonthDailySec = LongArray(currentDayOfMonth)
        val prevMonthDailySec = LongArray(daysInPrevMonth)

        // Mapa (year, month) -> segundos acumulados para los últimos 12 meses
        val monthTotals = mutableMapOf<Pair<Int, Int>, Long>()
        val activeDaysLast30 = mutableSetOf<Triple<Int, Int, Int>>()
        var last30TotalSeconds = 0L
        val thirtyDaysAgo = nowMillis - 30L * 24L * 3600L * 1000L

        val calItem = Calendar.getInstance()
        sessions.forEach { session ->
            val sec = session.durationSeconds.coerceAtLeast(0L)
            if (sec <= 0L) return@forEach
            calItem.timeInMillis = session.startTimestamp
            val y = calItem.get(Calendar.YEAR)
            val m = calItem.get(Calendar.MONTH)
            val d = calItem.get(Calendar.DAY_OF_MONTH)

            val ym = y to m
            monthTotals[ym] = (monthTotals[ym] ?: 0L) + sec

            if (y == currentYear && m == currentMonth && d in 1..currentDayOfMonth) {
                currentMonthDailySec[d - 1] += sec
            } else if (y == prevYear && m == prevMonth && d in 1..daysInPrevMonth) {
                prevMonthDailySec[d - 1] += sec
            }

            if (session.startTimestamp >= thirtyDaysAgo) {
                last30TotalSeconds += sec
                activeDaysLast30.add(Triple(y, m, d))
            }
        }

        val currentMonthCumulative = mutableListOf<Float>()
        var runningCurr = 0L
        for (i in currentMonthDailySec.indices) {
            runningCurr += currentMonthDailySec[i]
            currentMonthCumulative.add(runningCurr / 60f)
        }

        val prevMonthCumulative = mutableListOf<Float>()
        var runningPrev = 0L
        for (i in prevMonthDailySec.indices) {
            runningPrev += prevMonthDailySec[i]
            prevMonthCumulative.add(runningPrev / 60f)
        }

        // Últimos 12 meses terminando en el mes actual (ej. Dic..Nov)
        val yearlyBars = mutableListOf<MonthlyReadingBar>()
        val iterCal = Calendar.getInstance().apply {
            set(Calendar.YEAR, currentYear)
            set(Calendar.MONTH, currentMonth)
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, -11)
        }
        var sum12MonthsSeconds = 0L
        repeat(12) {
            val y = iterCal.get(Calendar.YEAR)
            val m = iterCal.get(Calendar.MONTH)
            val sec = monthTotals[y to m] ?: 0L
            sum12MonthsSeconds += sec
            yearlyBars.add(
                MonthlyReadingBar(
                    monthLabel = shortMonthNamesEs[m],
                    totalMinutes = (sec / 60L).toInt(),
                ),
            )
            iterCal.add(Calendar.MONTH, 1)
        }

        val activeMonthsCount = yearlyBars.count { it.totalMinutes > 0 }.coerceAtLeast(1)
        val yearlyAvgSeconds = sum12MonthsSeconds / activeMonthsCount

        val avgMinutesPerDay = if (activeDaysLast30.isNotEmpty()) {
            ((last30TotalSeconds / 60.0) / activeDaysLast30.size.toDouble()).roundToInt()
        } else {
            0
        }

        val distinctFormats = books.map { it.format }.distinct().size +
            if (audiobooksCount > 0) 1 else 0

        val distinctBooksCount = books.size
        val distinctAuthorsOrTracked = (sessions.map { it.bookFileName }.distinct().size)
            .coerceAtLeast(audiobooksCount)

        return ReadingDiaryStats(
            totalBooks = distinctBooksCount,
            totalHours = totalHours,
            totalMinutesRemainder = totalMinutesRem,
            totalAudiobooks = audiobooksCount.coerceAtLeast(distinctAuthorsOrTracked),
            avgMinutesPerDay = avgMinutesPerDay,
            totalFormats = distinctFormats,
            currentMonthName = fullMonthNamesEs[currentMonth],
            currentMonthTotalSeconds = runningCurr,
            lastMonthTotalSeconds = runningPrev,
            currentMonthCumulativeMinutes = currentMonthCumulative,
            lastMonthCumulativeMinutes = prevMonthCumulative,
            yearlyMonthlyBars = yearlyBars,
            yearlyAverageSecondsPerMonth = yearlyAvgSeconds,
        )
    }

    fun formatHoursMinutesEs(totalSeconds: Long): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        val hours = safe / 3600L
        val mins = (safe % 3600L) / 60L
        return when {
            hours > 0L && mins > 0L -> "$hours h $mins min"
            hours > 0L -> "$hours h"
            mins > 0L -> "$mins min"
            safe > 0L -> "< 1 min"
            else -> "0 min"
        }
    }

    fun formatBarTopLabel(totalMinutes: Int): String {
        if (totalMinutes <= 0) return "0"
        val hours = totalMinutes / 60
        return if (hours >= 1) {
            hours.toString()
        } else {
            "${totalMinutes}m"
        }
    }
}
