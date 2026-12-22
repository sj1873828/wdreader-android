package com.example.data.model

import androidx.compose.runtime.Immutable

@Immutable
data class AudiobookEpisode(
    val id: String,
    val title: String,
    val fileName: String,
    val format: AudioExportFormat,
    val localPath: String? = null,
    val contentUri: String? = null,
    val remotePath: String? = null,
    val durationMs: Long = 0L,
    val fileSizeBytes: Long = 0L,
    val orderIndex: Int = 0,
)

@Immutable
data class AudiobookGroup(
    val key: String,
    val title: String,
    val bookFileName: String? = null,
    val coverPath: String? = null,
    val remoteCoverUrl: String? = null,
    val episodes: List<AudiobookEpisode> = emptyList(),
    val totalDurationMs: Long = 0L,
    val currentEpisodeIndex: Int = 0,
    val currentPositionMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val updatedAt: Long = 0L,
    val isHidden: Boolean = false,
) {
    val totalCompletedMs: Long
        get() {
            if (episodes.isEmpty()) return 0L
            val safeIdx = currentEpisodeIndex.coerceIn(0, episodes.lastIndex)
            val prevMs = episodes.take(safeIdx).sumOf { it.durationMs.coerceAtLeast(0L) }
            return (prevMs + currentPositionMs.coerceAtLeast(0L)).coerceAtMost(totalDurationMs.coerceAtLeast(1L))
        }

    val progressFraction: Float
        get() {
            val total = totalDurationMs
            if (total <= 0L) return 0f
            return (totalCompletedMs.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        }
}

@Immutable
data class AudiobookPlaybackState(
    val isActive: Boolean = false,
    val isPlaying: Boolean = false,
    val isLoadingTrack: Boolean = false,
    val audiobookKey: String = "",
    val audiobookTitle: String = "",
    val bookSubtitle: String = "",
    val coverPath: String? = null,
    val remoteCoverUrl: String? = null,
    val episodes: List<AudiobookEpisode> = emptyList(),
    val currentEpisodeIndex: Int = 0,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val timerActive: Boolean = false,
    val timerRemainingSeconds: Int = 0,
    val errorMessage: String? = null,
) {
    val currentEpisode: AudiobookEpisode?
        get() = episodes.getOrNull(currentEpisodeIndex)

    val totalBookDurationMs: Long
        get() {
            val sumEpisodes = episodes.sumOf { it.durationMs.coerceAtLeast(0L) }
            return if (sumEpisodes > 0L) sumEpisodes else durationMs.coerceAtLeast(0L)
        }

    val totalCompletedMs: Long
        get() {
            if (episodes.isEmpty()) return positionMs.coerceAtLeast(0L)
            val safeIdx = currentEpisodeIndex.coerceIn(0, episodes.lastIndex)
            val prevMs = episodes.take(safeIdx).sumOf { ep ->
                if (ep.durationMs > 0L) ep.durationMs else 0L
            }
            return prevMs + positionMs.coerceAtLeast(0L)
        }

    val totalRemainingMs: Long
        get() = (totalBookDurationMs - totalCompletedMs).coerceAtLeast(0L)

    val bookProgressPercent: Int
        get() {
            val total = totalBookDurationMs
            if (total <= 0L) {
                if (durationMs <= 0L) return 0
                return ((positionMs.toFloat() / durationMs.toFloat()) * 100f).toInt().coerceIn(0, 100)
            }
            return ((totalCompletedMs.toFloat() / total.toFloat()) * 100f).toInt().coerceIn(0, 100)
        }
}

enum class TimelineEventType {
    PLAYED,
    PAUSED,
    INTERRUPTED,
    TIMER_ON,
    TIMER_ENDED,
    AUDIOBOOK_PLAY,
    AUDIOBOOK_PAUSE;

    companion object {
        fun fromString(raw: String?): TimelineEventType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PLAYED
    }
}

@Immutable
data class TimelineEventItem(
    val id: Long = 0,
    val bookFileName: String,
    val timestamp: Long,
    val eventType: TimelineEventType,
    val detailLabel: String,
    val positionLabel: String,
    val loc: String? = null,
    val page: Int = 0,
    val episodeIndex: Int = 0,
    val positionMs: Long = 0L,
)

enum class ReadingSessionSource {
    READ,
    TTS,
    AUDIOBOOK;

    companion object {
        fun fromString(raw: String?): ReadingSessionSource =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: READ
    }
}

@Immutable
data class MonthlyReadingBar(
    val monthLabel: String,
    val totalMinutes: Int,
)

@Immutable
data class ReadingDiaryStats(
    val totalBooks: Int = 0,
    val totalHours: Int = 0,
    val totalMinutesRemainder: Int = 0,
    val totalAudiobooks: Int = 0,
    val avgMinutesPerDay: Int = 0,
    val totalFormats: Int = 0,
    val currentMonthName: String = "",
    val currentMonthTotalSeconds: Long = 0L,
    val lastMonthTotalSeconds: Long = 0L,
    val currentMonthCumulativeMinutes: List<Float> = emptyList(),
    val lastMonthCumulativeMinutes: List<Float> = emptyList(),
    val yearlyMonthlyBars: List<MonthlyReadingBar> = emptyList(),
    val yearlyAverageSecondsPerMonth: Long = 0L,
)
