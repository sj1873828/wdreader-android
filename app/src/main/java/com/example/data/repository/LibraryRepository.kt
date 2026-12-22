package com.example.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.audio.AudioExportHelper
import com.example.data.local.AudiobookProgressEntity
import com.example.data.local.BookDao
import com.example.data.local.BookEntity
import com.example.data.local.BookmarkEntity
import com.example.data.local.HiddenItemEntity
import com.example.data.local.ReadingSessionEntity
import com.example.data.local.RelatoEntity
import com.example.data.local.RelatoFolderEntity
import com.example.data.local.RelatoSearchHistoryEntity
import com.example.data.local.SettingsRepository
import com.example.data.local.TimelineEventEntity
import com.example.data.local.TtsHistoryEntity
import com.example.data.markdown.CharsetSniffer
import com.example.data.markdown.MarkdownParser
import com.example.data.markdown.ReadabilityExtractor
import com.example.data.model.AudioExportFormat
import com.example.data.model.AudiobookEpisode
import com.example.data.model.AudiobookGroup
import com.example.data.model.BookFormat
import com.example.data.model.BookItem
import com.example.data.model.BookProgressDto
import com.example.data.model.BookmarkDto
import com.example.data.model.BookmarkItem
import com.example.data.model.ExportedAudioItem
import com.example.data.model.ParsedWebArticle
import com.example.data.model.ReadingDiaryStats
import com.example.data.model.ReadingSessionSource
import com.example.data.model.RelatoFolder
import com.example.data.model.RelatoItem
import com.example.data.model.RelatoSearchHistoryItem
import com.example.data.model.RelatoSearchHit
import com.example.data.model.SharedImportOutcome
import com.example.data.model.TimelineEventItem
import com.example.data.model.TimelineEventType
import com.example.data.model.TtsHistoryItem
import com.example.data.model.WebDavConfig
import com.example.data.reader.BookFormatSniffer
import com.example.data.reader.CoverExtractor
import com.example.data.reader.EpubEngine
import com.example.data.reader.NaturalOrderComparator
import com.example.data.reader.PdfEngine
import com.example.data.remote.LibreTranslateClient
import com.example.data.remote.WebDavClient
import com.example.data.stats.ReadingStatsCalculator
import com.example.data.util.TextSearchUtils
import com.example.di.DispatcherProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

interface LibraryRepository {
    fun observeBooks(isSaved: Boolean): Flow<List<BookItem>>
    fun observeBookmarks(fileName: String): Flow<List<BookmarkItem>>
    suspend fun syncWithWebDav(isSaved: Boolean): Result<Int>
    suspend fun toggleFavorite(fileName: String)
    suspend fun updateProgress(
        fileName: String,
        progress: Float,
        location: String?,
        page: Int,
        zoomPercent: Int,
    )
    suspend fun pushProgressToRemote()
    suspend fun addBookmark(fileName: String, name: String, loc: String?, page: Int?)
    suspend fun deleteBookmark(bookmarkId: Long, fileName: String)
    fun observeTtsHistory(fileName: String): Flow<List<TtsHistoryItem>>
    suspend fun recordTtsStart(
        fileName: String,
        positionLabel: String,
        excerpt: String,
        loc: String?,
        page: Int,
    )
    suspend fun deleteTtsHistoryEntry(id: Long)
    fun observeTimelineEvents(fileName: String?): Flow<List<TimelineEventItem>>
    suspend fun recordTimelineEvent(
        fileName: String,
        eventType: TimelineEventType,
        detailLabel: String,
        positionLabel: String,
        loc: String? = null,
        page: Int = 0,
        episodeIndex: Int = 0,
        positionMs: Long = 0L,
    )
    suspend fun deleteTimelineEvent(id: Long)
    suspend fun recordReadingSession(
        fileName: String,
        durationSeconds: Long,
        source: ReadingSessionSource,
        startTimestamp: Long = System.currentTimeMillis() - durationSeconds.coerceAtLeast(0L) * 1000L,
    )
    fun observeReadingDiaryStats(): Flow<ReadingDiaryStats>
    fun observeAudiobooks(): Flow<List<AudiobookGroup>>
    suspend fun syncAudiobooksWithWebDav(): Result<Int>
    suspend fun importAudiobookFiles(uris: List<Uri>, folderTitle: String? = null): Result<AudiobookGroup>
    suspend fun ensureAudiobookEpisodeFile(audiobookKey: String, episode: AudiobookEpisode): Result<File>
    suspend fun deleteAudiobookGroup(group: AudiobookGroup): Result<Unit>
    suspend fun ensureLocalBookFile(book: BookItem): Result<File>
    suspend fun ensureCoverCached(book: BookItem): Result<File?>
    suspend fun refreshAllCovers(isSaved: Boolean): Result<Int>
    suspend fun importBookFromUri(uri: Uri, mimeTypeHint: String? = null): Result<BookItem>
    suspend fun importSharedFileFromUri(uri: Uri, mimeTypeHint: String? = null): Result<SharedImportOutcome>
    suspend fun isAudioUri(uri: Uri, mimeTypeHint: String? = null): Boolean
    suspend fun exportBookToUri(book: BookItem, destUri: Uri): Result<Unit>
    suspend fun deleteBooks(books: List<BookItem>): Result<Unit>
    suspend fun moveBooksToSaved(books: List<BookItem>): Result<Unit>
    suspend fun restoreAndPrepareBook(book: BookItem): Result<BookItem>
    suspend fun testWebDavConnection(config: WebDavConfig): Result<Unit>
    fun observeExportedAudios(): Flow<List<ExportedAudioItem>>
    suspend fun deleteExportedAudio(item: ExportedAudioItem)
    suspend fun extractBookPlainText(book: BookItem): Result<String>

    fun observeRelatos(): Flow<List<RelatoItem>>
    fun observeRelatoFolders(): Flow<List<RelatoFolder>>
    suspend fun syncRelatosWithWebDav(): Result<Int>
    suspend fun createRelatoFolder(name: String): Result<RelatoFolder>
    suspend fun moveRelatoToFolder(relato: RelatoItem, targetFolderPath: String): Result<RelatoItem>
    suspend fun saveRelatoMarkdown(
        title: String,
        markdownContent: String,
        sourceUrl: String? = null,
        author: String? = null,
        excerpt: String? = null,
        existingFileName: String? = null,
        folderPath: String = "",
    ): Result<RelatoItem>
    suspend fun ensureLocalRelatoFile(fileName: String, remoteHref: String? = null): Result<File>
    suspend fun readRelatoContent(relato: RelatoItem): Result<String>
    suspend fun deleteRelato(relato: RelatoItem): Result<Unit>
    suspend fun updateRelatoProgress(
        fileName: String,
        progress: Float,
        location: String?,
        page: Int,
    )
    suspend fun getNextRelatoForContinuousPlayback(
        currentFileName: String,
        includeHidden: Boolean,
    ): RelatoItem?
    fun observeRelatoSearchHistory(): Flow<List<RelatoSearchHistoryItem>>
    suspend fun searchRelatosRecursive(
        query: String,
        includeHidden: Boolean,
    ): Result<List<RelatoSearchHit>>
    suspend fun deleteRelatoSearchHistory(query: String)
    suspend fun clearRelatoSearchHistory()
    suspend fun setItemHidden(
        itemKey: String,
        itemType: String,
        title: String,
        hidden: Boolean,
    )
    suspend fun clipWebUrlToArticle(rawUrl: String): Result<ParsedWebArticle>
    suspend fun translateText(text: String): Result<String>
}

class OfflineFirstLibraryRepository(
    private val context: Context,
    private val bookDao: BookDao,
    private val settingsRepository: SettingsRepository,
    private val webDavClient: WebDavClient,
    private val libreTranslateClient: LibreTranslateClient,
    private val coverExtractor: CoverExtractor,
    private val dispatchers: DispatcherProvider,
) : LibraryRepository {

    companion object {
        private const val COVERS_DIR = "portadas/"
        private const val SAVED_DIR = "guardados/"
        private const val RELATOS_DEFAULT_DIR = "Relatos/"
        private const val PROGRESS_FILE = "reading_progress.json"
    }

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = false
        encodeDefaults = true
    }

    private val booksCacheDir: File by lazy {
        File(context.filesDir, "books_cache").apply { mkdirs() }
    }

    private val coversCacheDir: File by lazy {
        File(context.filesDir, "covers_cache").apply { mkdirs() }
    }

    private val relatosDir: File by lazy {
        File(context.filesDir, "relatos").apply { mkdirs() }
    }

    private val audiobookRefreshTick = MutableStateFlow(0L)
    private val remoteAudiobooksFlow = MutableStateFlow<List<AudiobookGroup>>(emptyList())

    override fun observeBooks(isSaved: Boolean): Flow<List<BookItem>> = combine(
        bookDao.observeBooks(isSaved),
        bookDao.observeHiddenItems(),
    ) { entities, hiddenItems ->
        val hiddenKeys = hiddenItems.mapTo(mutableSetOf()) { it.itemKey }
        entities.map { it.toDomain(isHidden = "book:${it.fileName}" in hiddenKeys) }
    }

    override fun observeBookmarks(fileName: String): Flow<List<BookmarkItem>> =
        bookDao.observeBookmarks(fileName).map { list ->
            list.map {
                BookmarkItem(
                    id = it.id,
                    bookFileName = it.bookFileName,
                    name = it.name,
                    timestamp = it.timestamp,
                    loc = it.loc,
                    page = it.page,
                )
            }
        }

    override fun observeTtsHistory(fileName: String): Flow<List<TtsHistoryItem>> =
        bookDao.observeTtsHistory(fileName).map { list ->
            list.map {
                TtsHistoryItem(
                    id = it.id,
                    bookFileName = it.bookFileName,
                    timestamp = it.timestamp,
                    positionLabel = it.positionLabel,
                    excerpt = it.excerpt,
                    loc = it.loc,
                    page = it.page,
                )
            }
        }

    override suspend fun recordTtsStart(
        fileName: String,
        positionLabel: String,
        excerpt: String,
        loc: String?,
        page: Int,
    ) = withContext(dispatchers.io) {
        bookDao.insertTtsHistory(
            TtsHistoryEntity(
                bookFileName = fileName,
                timestamp = System.currentTimeMillis(),
                positionLabel = positionLabel,
                excerpt = excerpt.take(120),
                loc = loc,
                page = page,
            ),
        )
    }

    override suspend fun deleteTtsHistoryEntry(id: Long) = withContext(dispatchers.io) {
        bookDao.deleteTtsHistoryById(id)
    }

    override fun observeTimelineEvents(fileName: String?): Flow<List<TimelineEventItem>> {
        val source = if (fileName.isNullOrBlank()) {
            bookDao.observeAllTimelineEvents()
        } else {
            bookDao.observeTimelineEvents(fileName)
        }
        return source.map { entities ->
            entities.map {
                TimelineEventItem(
                    id = it.id,
                    bookFileName = it.bookFileName,
                    timestamp = it.timestamp,
                    eventType = TimelineEventType.fromString(it.eventType),
                    detailLabel = it.detailLabel,
                    positionLabel = it.positionLabel,
                    loc = it.loc,
                    page = it.page,
                    episodeIndex = it.episodeIndex,
                    positionMs = it.positionMs,
                )
            }
        }
    }

    override suspend fun recordTimelineEvent(
        fileName: String,
        eventType: TimelineEventType,
        detailLabel: String,
        positionLabel: String,
        loc: String?,
        page: Int,
        episodeIndex: Int,
        positionMs: Long,
    ) = withContext(dispatchers.io) {
        bookDao.insertTimelineEvent(
            TimelineEventEntity(
                bookFileName = fileName,
                timestamp = System.currentTimeMillis(),
                eventType = eventType.name,
                detailLabel = detailLabel,
                positionLabel = positionLabel,
                loc = loc,
                page = page,
                episodeIndex = episodeIndex,
                positionMs = positionMs,
            ),
        )
    }

    override suspend fun deleteTimelineEvent(id: Long) = withContext(dispatchers.io) {
        bookDao.deleteTimelineEventById(id)
    }

    override suspend fun recordReadingSession(
        fileName: String,
        durationSeconds: Long,
        source: ReadingSessionSource,
        startTimestamp: Long,
    ) = withContext(dispatchers.io) {
        if (durationSeconds < 3L) return@withContext
        bookDao.insertReadingSession(
            ReadingSessionEntity(
                bookFileName = fileName,
                startTimestamp = startTimestamp,
                durationSeconds = durationSeconds,
                sourceType = source.name,
            ),
        )
    }

    override fun observeReadingDiaryStats(): Flow<ReadingDiaryStats> = combine(
        bookDao.observeAllBooks(),
        observeAudiobooks(),
        bookDao.observeAllReadingSessions(),
    ) { bookEntities, audiobooks, sessions ->
        ReadingStatsCalculator.compute(
            books = bookEntities.map { it.toDomain() },
            audiobooksCount = audiobooks.size,
            sessions = sessions,
        )
    }

    override fun observeAudiobooks(): Flow<List<AudiobookGroup>> = combine(
        bookDao.observeAllExportedAudios(),
        bookDao.observeAllBooks(),
        bookDao.observeAllAudiobookProgress(),
        remoteAudiobooksFlow,
        audiobookRefreshTick,
    ) { exportedEntities, books, progressList, remoteGroups, _ ->
        buildAudiobookGroups(
            exportedEntities = exportedEntities,
            books = books,
            progressList = progressList,
            remoteGroups = remoteGroups,
        )
    }.combine(bookDao.observeHiddenItems()) { groups, hiddenItems ->
        val hiddenKeys = hiddenItems.mapTo(mutableSetOf()) { it.itemKey }
        groups.map { group -> group.copy(isHidden = "audiobook:${group.key}" in hiddenKeys) }
    }

    override suspend fun syncAudiobooksWithWebDav(): Result<Int> = withContext(dispatchers.io) {
        runCatching {
            val config = settingsRepository.getSettings().webDavConfig
            webDavClient.ensureDirectory(config, "audios/")
            val topEntries = webDavClient.listDirectory(config, "audios/")
            val folders = topEntries.filter { it.isCollection }
            val discovered = mutableListOf<AudiobookGroup>()

            folders.forEach { folder ->
                val folderName = folder.name
                val encodedFolder = webDavClient.encodeFileName(folderName)
                val subEntries = runCatching {
                    webDavClient.listDirectory(config, "audios/$folderName/")
                }.getOrDefault(emptyList())

                val coverEntry = subEntries.firstOrNull {
                    !it.isCollection && it.name.equals("cover.jpg", ignoreCase = true)
                }
                val localBookDir = File(AudioExportHelper.getEffectiveAudioDirectory(context), folderName)
                var localCoverFile = File(localBookDir, "cover.jpg").takeIf { it.exists() && it.length() > 0L }

                if (coverEntry != null && localCoverFile == null) {
                    runCatching {
                        localBookDir.mkdirs()
                        val target = File(localBookDir, "cover.jpg")
                        webDavClient.downloadToFile(config, coverEntry.href, target)
                        if (target.exists() && target.length() > 0L) {
                            localCoverFile = target
                        }
                    }
                }

                val audioEntries = subEntries
                    .filter { !it.isCollection && AudioExportHelper.isAudioFileName(it.name) }
                    .sortedWith(compareBy(NaturalOrderComparator) { it.name })

                if (audioEntries.isNotEmpty()) {
                    val episodes = audioEntries.mapIndexed { idx, entry ->
                        val localEp = File(localBookDir, entry.name).takeIf { it.exists() && it.length() > 0L }
                        val duration = localEp?.let { AudioExportHelper.probeAudioDurationMs(it) } ?: 0L
                        AudiobookEpisode(
                            id = "remote_${folderName}_${entry.name}",
                            title = entry.name.substringBeforeLast('.'),
                            fileName = entry.name,
                            format = AudioExportFormat.fromExtension(entry.name.substringAfterLast('.', "mp3")),
                            localPath = localEp?.absolutePath,
                            remotePath = entry.href,
                            durationMs = duration,
                            fileSizeBytes = entry.sizeBytes,
                            orderIndex = idx,
                        )
                    }
                    discovered.add(
                        AudiobookGroup(
                            key = folderName,
                            title = folderName,
                            bookFileName = null,
                            coverPath = localCoverFile?.absolutePath,
                            remoteCoverUrl = coverEntry?.let {
                                webDavClient.resolveUrl(config, "audios/$encodedFolder/cover.jpg")
                            },
                            episodes = episodes,
                            totalDurationMs = episodes.sumOf { it.durationMs },
                            updatedAt = System.currentTimeMillis(),
                        ),
                    )
                }
            }
            remoteAudiobooksFlow.value = discovered
            audiobookRefreshTick.value = System.currentTimeMillis()
            discovered.size
        }
    }

    override suspend fun importAudiobookFiles(
        uris: List<Uri>,
        folderTitle: String?,
    ): Result<AudiobookGroup> = withContext(dispatchers.io) {
        runCatching {
            require(uris.isNotEmpty()) { "No se seleccionaron archivos de audio" }
            val firstName = resolveDisplayName(uris.first()) ?: "Audiolibro_${System.currentTimeMillis()}.mp3"
            val derivedFolder = AudioExportHelper.sanitizeRemoteFolderName(
                folderTitle?.takeIf { it.isNotBlank() } ?: firstName.substringBeforeLast('.'),
            )
            val targetDir = File(AudioExportHelper.getEffectiveAudioDirectory(context), derivedFolder).apply {
                mkdirs()
            }

            val config = settingsRepository.getSettings().webDavConfig
            val encodedFolder = webDavClient.encodeFileName(derivedFolder)
            val remoteDir = "audios/$encodedFolder/"
            val remoteDirCreated = runCatching {
                webDavClient.ensureDirectory(config, "audios/")
                webDavClient.ensureDirectory(config, remoteDir)
            }.isSuccess

            val episodes = mutableListOf<AudiobookEpisode>()
            uris.forEachIndexed { idx, uri ->
                val rawName = BookFormatSniffer.sanitizeFileName(resolveDisplayName(uri))
                    .ifBlank { "episodio_${idx + 1}.mp3" }
                val destFile = File(targetDir, rawName)
                context.contentResolver.openInputStream(uri)?.use { input ->
                    destFile.outputStream().use { out ->
                        input.copyTo(out, bufferSize = 32 * 1024)
                    }
                } ?: error("No se pudo leer $rawName")

                var remoteHref: String? = null
                if (remoteDirCreated) {
                    val remoteEpPath = remoteDir + webDavClient.encodeFileName(rawName)
                    val epFmt = AudioExportFormat.fromExtension(rawName.substringAfterLast('.', "mp3"))
                    val uploaded = runCatching {
                        webDavClient.uploadFile(config, remoteEpPath, destFile, epFmt.mimeType)
                    }.isSuccess
                    if (uploaded) {
                        remoteHref = webDavClient.resolveUrl(config, remoteEpPath)
                    }
                }

                val duration = AudioExportHelper.probeAudioDurationMs(destFile)
                episodes.add(
                    AudiobookEpisode(
                        id = "local_${derivedFolder}_$rawName",
                        title = rawName.substringBeforeLast('.'),
                        fileName = rawName,
                        format = AudioExportFormat.fromExtension(rawName.substringAfterLast('.', "mp3")),
                        localPath = destFile.absolutePath,
                        remotePath = remoteHref,
                        durationMs = duration,
                        fileSizeBytes = destFile.length(),
                        orderIndex = idx,
                    ),
                )
            }

            val coverFile = File(targetDir, "cover.jpg").takeIf { it.exists() && it.length() > 0L }
            audiobookRefreshTick.value = System.currentTimeMillis()
            AudiobookGroup(
                key = derivedFolder,
                title = derivedFolder,
                coverPath = coverFile?.absolutePath,
                episodes = episodes.sortedWith(compareBy(NaturalOrderComparator) { it.fileName }),
                totalDurationMs = episodes.sumOf { it.durationMs },
                updatedAt = System.currentTimeMillis(),
            )
        }
    }

    override suspend fun ensureAudiobookEpisodeFile(
        audiobookKey: String,
        episode: AudiobookEpisode,
    ): Result<File> = withContext(dispatchers.io) {
        runCatching {
            episode.localPath?.let { path ->
                val existing = File(path)
                if (existing.exists() && existing.length() > 0L) return@runCatching existing
            }
            val localDir = File(AudioExportHelper.getEffectiveAudioDirectory(context), audiobookKey).apply {
                mkdirs()
            }
            val target = File(localDir, episode.fileName)
            if (target.exists() && target.length() > 0L) return@runCatching target

            val remote = episode.remotePath
            if (!remote.isNullOrBlank()) {
                val config = settingsRepository.getSettings().webDavConfig
                webDavClient.downloadToFile(config, remote, target)
                audiobookRefreshTick.value = System.currentTimeMillis()
                return@runCatching target
            }

            val uriStr = episode.contentUri
            if (!uriStr.isNullOrBlank()) {
                context.contentResolver.openInputStream(Uri.parse(uriStr))?.use { input ->
                    target.outputStream().use { out ->
                        input.copyTo(out, bufferSize = 32 * 1024)
                    }
                }
                if (target.exists() && target.length() > 0L) return@runCatching target
            }

            error("Archivo de audio no encontrado")
        }
    }

    override suspend fun deleteAudiobookGroup(group: AudiobookGroup): Result<Unit> =
        withContext(dispatchers.io) {
            runCatching {
                val dir = File(AudioExportHelper.getEffectiveAudioDirectory(context), group.key)
                if (dir.exists() && dir.isDirectory) {
                    dir.deleteRecursively()
                }
                val dbAudios = bookDao.getAllExportedAudiosSnapshot()
                dbAudios.filter {
                    AudioExportHelper.sanitizeRemoteFolderName(it.bookFileName) == group.key ||
                        it.bookFileName == group.bookFileName
                }.forEach { audio ->
                    audio.filePath?.let { path -> runCatching { File(path).delete() } }
                    bookDao.deleteAudioById(audio.id)
                }
                remoteAudiobooksFlow.value = remoteAudiobooksFlow.value.filterNot { it.key == group.key }
                audiobookRefreshTick.value = System.currentTimeMillis()
                Unit
            }
        }

    private fun buildAudiobookGroups(
        exportedEntities: List<com.example.data.local.ExportedAudioEntity>,
        books: List<BookEntity>,
        progressList: List<AudiobookProgressEntity>,
        remoteGroups: List<AudiobookGroup>,
    ): List<AudiobookGroup> {
        val booksByFolder = books.associateBy { AudioExportHelper.sanitizeRemoteFolderName(it.fileName) }
        val progressByKey = progressList.associateBy { it.bookKey }
        val rootDir = AudioExportHelper.getEffectiveAudioDirectory(context)

        val folderBuckets = linkedMapOf<String, MutableList<AudiobookEpisode>>()
        val folderCovers = mutableMapOf<String, String>()
        val folderBookNames = mutableMapOf<String, String>()
        val seenEpisodePaths = mutableSetOf<String>()

        // 1. Subdirectorios locales dentro de filesDir/audio_exports/<libro>/
        rootDir.listFiles()?.filter { it.isDirectory }?.forEach { subDir ->
            val key = subDir.name
            val coverCandidate = File(subDir, "cover.jpg").takeIf { it.exists() && it.length() > 0L }
            if (coverCandidate != null) {
                folderCovers[key] = coverCandidate.absolutePath
            }
            val audioFiles = subDir.listFiles()
                ?.filter { it.isFile && AudioExportHelper.isAudioFileName(it.name) }
                ?.sortedWith(compareBy(NaturalOrderComparator) { it.name })
                .orEmpty()
            if (audioFiles.isNotEmpty()) {
                val list = folderBuckets.getOrPut(key) { mutableListOf() }
                audioFiles.forEachIndexed { idx, file ->
                    seenEpisodePaths.add(file.absolutePath)
                    val dbMatch = exportedEntities.firstOrNull { it.filePath == file.absolutePath }
                    val dur = dbMatch?.durationMs?.takeIf { it > 0L }
                        ?: AudioExportHelper.probeAudioDurationMs(file)
                    list.add(
                        AudiobookEpisode(
                            id = dbMatch?.id?.let { "db_$it" } ?: "file_${file.absolutePath}",
                            title = dbMatch?.title ?: file.nameWithoutExtension,
                            fileName = file.name,
                            format = AudioExportFormat.fromExtension(file.extension),
                            localPath = file.absolutePath,
                            contentUri = dbMatch?.fileUri,
                            remotePath = dbMatch?.remoteSyncedPath,
                            durationMs = dur,
                            fileSizeBytes = file.length(),
                            orderIndex = idx,
                        ),
                    )
                }
            }
        }

        // 2. Registros en Room (incluyendo archivos legados o SAF)
        exportedEntities.forEach { entity ->
            val key = AudioExportHelper.sanitizeRemoteFolderName(entity.bookFileName)
            folderBookNames[key] = entity.bookFileName
            val existingPath = entity.filePath
            if (existingPath != null && existingPath in seenEpisodePaths) return@forEach
            val fileObj = existingPath?.let(::File)?.takeIf { it.exists() && it.length() > 0L }
            if (fileObj == null && entity.fileUri.isNullOrBlank() && entity.remoteSyncedPath.isNullOrBlank()) {
                return@forEach
            }
            val list = folderBuckets.getOrPut(key) { mutableListOf() }
            val epFileName = fileObj?.name ?: "${entity.title}.${entity.formatName.lowercase()}"
            if (list.none { it.fileName == epFileName }) {
                list.add(
                    AudiobookEpisode(
                        id = "db_${entity.id}",
                        title = entity.title,
                        fileName = epFileName,
                        format = AudioExportFormat.fromExtension(entity.formatName),
                        localPath = fileObj?.absolutePath,
                        contentUri = entity.fileUri,
                        remotePath = entity.remoteSyncedPath,
                        durationMs = entity.durationMs,
                        fileSizeBytes = entity.fileSizeBytes,
                        orderIndex = list.size,
                    ),
                )
            }
        }

        // 3. Fusionar audiolibros remotos descubiertos en WebDAV audios/
        remoteGroups.forEach { remote ->
            val list = folderBuckets.getOrPut(remote.key) { mutableListOf() }
            if (!remote.coverPath.isNullOrBlank() && !folderCovers.containsKey(remote.key)) {
                folderCovers[remote.key] = remote.coverPath
            }
            remote.episodes.forEach { remoteEp ->
                val existingIdx = list.indexOfFirst { it.fileName.equals(remoteEp.fileName, ignoreCase = true) }
                if (existingIdx >= 0) {
                    if (list[existingIdx].remotePath.isNullOrBlank()) {
                        list[existingIdx] = list[existingIdx].copy(remotePath = remoteEp.remotePath)
                    }
                } else {
                    list.add(remoteEp.copy(orderIndex = list.size))
                }
            }
        }

        return folderBuckets.entries.mapNotNull { (key, rawEpisodes) ->
            if (rawEpisodes.isEmpty()) return@mapNotNull null
            val sortedEpisodes = rawEpisodes
                .sortedWith(compareBy(NaturalOrderComparator) { it.fileName })
                .mapIndexed { idx, ep -> ep.copy(orderIndex = idx) }
            val matchingBook = booksByFolder[key]
            val coverPath = folderCovers[key]
                ?: matchingBook?.localCoverPath?.takeIf { File(it).exists() }
                ?: File(coversCacheDir, "${matchingBook?.fileName ?: ""}.jpg")
                    .takeIf { it.exists() && it.length() > 0L }?.absolutePath
            val remoteGroup = remoteGroups.firstOrNull { it.key == key }
            val prog = progressByKey[key]
            val totalDur = sortedEpisodes.sumOf { it.durationMs.coerceAtLeast(0L) }
                .takeIf { it > 0L } ?: prog?.totalDurationMs ?: 0L

            AudiobookGroup(
                key = key,
                title = matchingBook?.fileName?.substringBeforeLast('.') ?: key,
                bookFileName = folderBookNames[key] ?: matchingBook?.fileName,
                coverPath = coverPath,
                remoteCoverUrl = remoteGroup?.remoteCoverUrl ?: matchingBook?.remoteCoverUrl,
                episodes = sortedEpisodes,
                totalDurationMs = totalDur,
                currentEpisodeIndex = (prog?.currentEpisodeIndex ?: 0).coerceIn(0, sortedEpisodes.lastIndex),
                currentPositionMs = prog?.positionMs ?: 0L,
                playbackSpeed = prog?.playbackSpeed ?: 1.0f,
                updatedAt = prog?.updatedAt ?: 0L,
            )
        }.sortedWith(compareByDescending<AudiobookGroup> { it.updatedAt }.thenBy { it.title.lowercase() })
    }

    override fun observeExportedAudios(): Flow<List<ExportedAudioItem>> =
        bookDao.observeAllExportedAudios().map { list ->
            list.map {
                ExportedAudioItem(
                    id = it.id,
                    bookFileName = it.bookFileName,
                    title = it.title,
                    format = AudioExportFormat.fromExtension(it.formatName),
                    filePath = it.filePath,
                    fileUri = it.fileUri,
                    durationMs = it.durationMs,
                    fileSizeBytes = it.fileSizeBytes,
                    createdAt = it.createdAt,
                    remoteSyncedPath = it.remoteSyncedPath,
                )
            }
        }

    override suspend fun deleteExportedAudio(item: ExportedAudioItem) = withContext(dispatchers.io) {
        item.filePath?.let { path -> runCatching { File(path).delete() } }
        bookDao.deleteAudioById(item.id)
        audiobookRefreshTick.value = System.currentTimeMillis()
    }

    override suspend fun extractBookPlainText(book: BookItem): Result<String> =
        withContext(dispatchers.io) {
            runCatching {
                val localFile = ensureLocalBookFile(book).getOrThrow()
                when (book.format) {
                    BookFormat.EPUB -> {
                        val engine = EpubEngine(localFile, dispatchers)
                        val meta = engine.loadMetadata()
                        engine.extractChaptersPlainText(meta.chapters.indices.toList())
                    }
                    BookFormat.PDF -> {
                        PdfEngine(context, localFile, dispatchers).use { it.extractAllText() }
                    }
                    BookFormat.MARKDOWN -> {
                        val raw = localFile.readText(Charsets.UTF_8)
                        MarkdownParser.parseForReader(raw, book.fileName.substringBeforeLast('.')).plainText
                    }
                    else -> error("Solo se pueden convertir a audio libros EPUB, PDF y Relatos")
                }
            }
        }

    override suspend fun testWebDavConnection(config: WebDavConfig): Result<Unit> =
        withContext(dispatchers.io) {
            webDavClient.testConnection(config)
        }

    override suspend fun syncWithWebDav(isSaved: Boolean): Result<Int> = withContext(dispatchers.io) {
        runCatching {
            val config = settingsRepository.getSettings().webDavConfig
            webDavClient.ensureDirectory(config, COVERS_DIR)
            webDavClient.ensureDirectory(config, SAVED_DIR)

            // 1. Descargar y fusionar reading_progress.json
            val remoteProgressMap: Map<String, BookProgressDto> = runCatching {
                val raw = webDavClient.downloadText(config, PROGRESS_FILE)
                if (!raw.isNullOrBlank()) json.decodeFromString<Map<String, BookProgressDto>>(raw)
                else emptyMap()
            }.getOrDefault(emptyMap())

            // 2. Listar archivos WebDAV del directorio solicitado
            val subDir = if (isSaved) SAVED_DIR else ""
            val entries = webDavClient.listDirectory(config, subDir)
                .filter { !it.isCollection && BookFormat.isSupported(it.name) && it.name != PROGRESS_FILE }

            val existingMap = bookDao.getAllBooksSnapshot().associateBy { it.fileName }
            val updatedEntities = entries.map { entry ->
                val localExisting = existingMap[entry.name]
                val remoteStats = remoteProgressMap[entry.name]
                val cachedBook = File(booksCacheDir, entry.name).takeIf { it.exists() && it.length() > 0 }
                val cachedCover = File(coversCacheDir, "${entry.name}.jpg").takeIf { it.exists() && it.length() > 0 }
                val remoteCoverUrl = webDavClient.resolveUrl(
                    config,
                    COVERS_DIR + webDavClient.encodeFileName("${entry.name}.jpg"),
                )

                val useRemoteTs = (remoteStats?.ts ?: 0L) > (localExisting?.lastReadTs ?: 0L)
                BookEntity(
                    fileName = entry.name,
                    remoteHref = entry.href,
                    formatName = BookFormat.fromFileName(entry.name).name,
                    isSaved = isSaved,
                    progress = if (useRemoteTs) remoteStats?.pct ?: 0f else localExisting?.progress ?: remoteStats?.pct ?: 0f,
                    isFavorite = if (useRemoteTs) remoteStats?.fav ?: false else localExisting?.isFavorite ?: remoteStats?.fav ?: false,
                    lastReadTs = maxOf(remoteStats?.ts ?: 0L, localExisting?.lastReadTs ?: 0L),
                    lastLocation = if (useRemoteTs) remoteStats?.loc else localExisting?.lastLocation ?: remoteStats?.loc,
                    lastPage = if (useRemoteTs) remoteStats?.page ?: 0 else localExisting?.lastPage ?: remoteStats?.page ?: 0,
                    zoomPercent = remoteStats?.zoom ?: localExisting?.zoomPercent ?: 100,
                    localFilePath = cachedBook?.absolutePath ?: localExisting?.localFilePath,
                    localCoverPath = cachedCover?.absolutePath ?: localExisting?.localCoverPath,
                    remoteCoverUrl = remoteCoverUrl,
                    fileSizeBytes = entry.sizeBytes,
                )
            }

            // Sincronizar marcadores remotos si existen
            remoteProgressMap.forEach { (fileName, dto) ->
                if (dto.bookmarks.isNotEmpty() && bookDao.getBookmarksSnapshot(fileName).isEmpty()) {
                    bookDao.insertBookmarks(
                        dto.bookmarks.map {
                            BookmarkEntity(
                                bookFileName = fileName,
                                name = it.name,
                                timestamp = it.ts,
                                loc = it.loc,
                                page = it.page,
                            )
                        },
                    )
                }
            }

            bookDao.clearRemoteOnlyBooks(isSaved)
            if (updatedEntities.isNotEmpty()) {
                bookDao.upsertBooks(updatedEntities)
            }
            updatedEntities.size
        }
    }

    override suspend fun toggleFavorite(fileName: String) = withContext(dispatchers.io) {
        val current = bookDao.getBook(fileName) ?: return@withContext
        val newFav = !current.isFavorite
        val newTs = if (newFav) System.currentTimeMillis() else current.lastReadTs
        bookDao.upsertBook(current.copy(isFavorite = newFav, lastReadTs = newTs))
        runCatching { pushProgressToRemote() }
        Unit
    }

    override suspend fun updateProgress(
        fileName: String,
        progress: Float,
        location: String?,
        page: Int,
        zoomPercent: Int,
    ) = withContext(dispatchers.io) {
        val current = bookDao.getBook(fileName) ?: return@withContext
        bookDao.upsertBook(
            current.copy(
                progress = progress.coerceIn(0f, 1f),
                lastLocation = location ?: current.lastLocation,
                lastPage = page,
                zoomPercent = zoomPercent,
                lastReadTs = System.currentTimeMillis(),
            ),
        )
    }

    override suspend fun pushProgressToRemote() = withContext(dispatchers.io) {
        val config = settingsRepository.getSettings().webDavConfig
        val books = bookDao.getAllBooksSnapshot()
        val allBookmarks = bookDao.getAllBookmarksSnapshot().groupBy { it.bookFileName }

        val map = books.associate { book ->
            val marks = allBookmarks[book.fileName].orEmpty().map {
                BookmarkDto(name = it.name, ts = it.timestamp, loc = it.loc, page = it.page)
            }
            book.fileName to BookProgressDto(
                pct = book.progress,
                fav = book.isFavorite,
                ts = book.lastReadTs,
                loc = book.lastLocation,
                page = book.lastPage,
                zoom = book.zoomPercent,
                bookmarks = marks,
            )
        }
        val payload = json.encodeToString(map)
        webDavClient.uploadText(config, PROGRESS_FILE, payload, "application/json")
    }

    override suspend fun addBookmark(fileName: String, name: String, loc: String?, page: Int?) =
        withContext(dispatchers.io) {
            bookDao.insertBookmark(
                BookmarkEntity(
                    bookFileName = fileName,
                    name = name,
                    timestamp = System.currentTimeMillis(),
                    loc = loc,
                    page = page,
                ),
            )
            runCatching { pushProgressToRemote() }
            Unit
        }

    override suspend fun deleteBookmark(bookmarkId: Long, fileName: String) =
        withContext(dispatchers.io) {
            bookDao.deleteBookmarkById(bookmarkId)
            runCatching { pushProgressToRemote() }
            Unit
        }

    override suspend fun ensureLocalBookFile(book: BookItem): Result<File> =
        withContext(dispatchers.io) {
            runCatching {
                val existingPath = book.localFilePath
                if (!existingPath.isNullOrBlank()) {
                    val f = File(existingPath)
                    if (f.exists() && f.length() > 0) return@runCatching f
                }
                val cacheTarget = if (book.format == BookFormat.MARKDOWN) {
                    File(relatosDir, book.fileName)
                } else {
                    File(booksCacheDir, book.fileName)
                }
                if (cacheTarget.exists() && cacheTarget.length() > 0) {
                    return@runCatching cacheTarget
                }
                val config = settingsRepository.getSettings().webDavConfig
                val href = book.remoteHref.ifBlank {
                    (if (book.isSaved) SAVED_DIR else "") + webDavClient.encodeFileName(book.fileName)
                }
                webDavClient.downloadToFile(config, href, cacheTarget)
                bookDao.getBook(book.fileName)?.let { entity ->
                    bookDao.upsertBook(entity.copy(localFilePath = cacheTarget.absolutePath))
                }
                cacheTarget
            }
        }

    override suspend fun ensureCoverCached(book: BookItem): Result<File?> =
        withContext(dispatchers.io) {
            runCatching {
                val localCover = File(coversCacheDir, "${book.fileName}.jpg")
                if (localCover.exists() && localCover.length() > 0) {
                    return@runCatching localCover
                }
                val config = settingsRepository.getSettings().webDavConfig
                val remoteCoverPath = COVERS_DIR + webDavClient.encodeFileName("${book.fileName}.jpg")
                // Intentar descargar portada ya generada en WebDAV
                val downloaded = runCatching {
                    webDavClient.downloadToFile(config, remoteCoverPath, localCover)
                }.isSuccess
                if (downloaded && localCover.exists() && localCover.length() > 0) {
                    bookDao.getBook(book.fileName)?.let {
                        bookDao.upsertBook(it.copy(localCoverPath = localCover.absolutePath))
                    }
                    return@runCatching localCover
                }
                // Si no existe en WebDAV, descargar archivo y extraer portada nativamente
                val localBook = ensureLocalBookFile(book).getOrThrow()
                val extractedBytes = coverExtractor.extractCoverToJpeg(
                    bookFile = localBook,
                    format = book.format,
                    outputCoverFile = localCover,
                ) ?: return@runCatching null

                runCatching {
                    webDavClient.uploadBytes(config, remoteCoverPath, extractedBytes, "image/jpeg")
                }
                bookDao.getBook(book.fileName)?.let {
                    bookDao.upsertBook(it.copy(localCoverPath = localCover.absolutePath))
                }
                localCover
            }
        }

    override suspend fun refreshAllCovers(isSaved: Boolean): Result<Int> =
        withContext(dispatchers.io) {
            runCatching {
                val books = bookDao.getAllBooksSnapshot().filter { it.isSaved == isSaved }
                var updatedCount = 0
                books.forEach { entity ->
                    val coverFile = File(coversCacheDir, "${entity.fileName}.jpg")
                    if (coverFile.exists()) coverFile.delete()
                    val book = entity.toDomain()
                    val localBook = ensureLocalBookFile(book).getOrNull() ?: return@forEach
                    val bytes = coverExtractor.extractCoverToJpeg(localBook, book.format, coverFile)
                    if (bytes != null) {
                        val config = settingsRepository.getSettings().webDavConfig
                        val remoteCoverPath = COVERS_DIR + webDavClient.encodeFileName("${book.fileName}.jpg")
                        runCatching {
                            webDavClient.uploadBytes(config, remoteCoverPath, bytes, "image/jpeg")
                        }
                        bookDao.upsertBook(entity.copy(localCoverPath = coverFile.absolutePath))
                        updatedCount++
                    }
                }
                updatedCount
            }
        }

    override suspend fun isAudioUri(uri: Uri, mimeTypeHint: String?): Boolean =
        withContext(dispatchers.io) {
            val resolvedMime = mimeTypeHint ?: runCatching { context.contentResolver.getType(uri) }.getOrNull()
            val displayName = resolveDisplayName(uri)
            BookFormatSniffer.isAudioMimeOrFileName(displayName, resolvedMime)
        }

    override suspend fun importBookFromUri(uri: Uri, mimeTypeHint: String?): Result<BookItem> =
        withContext(dispatchers.io) {
            runCatching {
                val (tempFile, cleanName, resolvedMime) = copyUriToTempFile(uri, mimeTypeHint)
                try {
                    val format = BookFormatSniffer.resolveBookOrMarkdownFormat(cleanName, resolvedMime, tempFile)
                    require(
                        format == BookFormat.EPUB ||
                            format == BookFormat.PDF ||
                            format == BookFormat.CBZ ||
                            format == BookFormat.CBR,
                    ) {
                        "Formato no soportado: ${cleanName.ifBlank { resolvedMime ?: "archivo" }}"
                    }
                    finalizeBookImportFromTempFile(tempFile, cleanName, format)
                } finally {
                    if (tempFile.exists()) tempFile.delete()
                }
            }
        }

    override suspend fun importSharedFileFromUri(uri: Uri, mimeTypeHint: String?): Result<SharedImportOutcome> =
        withContext(dispatchers.io) {
            runCatching {
                val (tempFile, cleanName, resolvedMime) = copyUriToTempFile(uri, mimeTypeHint)
                try {
                    val format = BookFormatSniffer.resolveBookOrMarkdownFormat(cleanName, resolvedMime, tempFile)
                    when (format) {
                        BookFormat.EPUB, BookFormat.PDF, BookFormat.CBZ, BookFormat.CBR -> {
                            val book = finalizeBookImportFromTempFile(tempFile, cleanName, format)
                            SharedImportOutcome.Book(book)
                        }
                        BookFormat.MARKDOWN -> {
                            val rawBytes = tempFile.readBytes()
                            val decoded = CharsetSniffer.decode(rawBytes, resolvedMime).trim()
                            require(decoded.isNotBlank()) { "El archivo de texto está vacío" }
                            val titleHint = cleanName.substringBeforeLast('.').ifBlank {
                                MarkdownParser.extractTitleOrNull(decoded) ?: "Relato_${System.currentTimeMillis()}"
                            }
                            val relato = saveRelatoMarkdown(
                                title = titleHint,
                                markdownContent = decoded,
                            ).getOrThrow()
                            SharedImportOutcome.Relato(relato)
                        }
                        BookFormat.UNKNOWN -> {
                            error("Formato no compatible: ${cleanName.ifBlank { resolvedMime ?: "archivo" }}")
                        }
                    }
                } finally {
                    if (tempFile.exists()) tempFile.delete()
                }
            }
        }

    private fun copyUriToTempFile(uri: Uri, mimeTypeHint: String?): Triple<File, String, String?> {
        val rawName = resolveDisplayName(uri)
        val cleanName = BookFormatSniffer.sanitizeFileName(rawName)
        val resolvedMime = mimeTypeHint?.takeIf { it.isNotBlank() && it != "*/*" }
            ?: runCatching { context.contentResolver.getType(uri) }.getOrNull()
        val tempFile = File.createTempFile("import_", ".tmp", booksCacheDir)
        context.contentResolver.openInputStream(uri)?.use { input ->
            tempFile.outputStream().use { output ->
                input.copyTo(output, bufferSize = 32 * 1024)
            }
        } ?: run {
            tempFile.delete()
            error("No se pudo leer el archivo seleccionado")
        }
        return Triple(tempFile, cleanName, resolvedMime)
    }

    private suspend fun finalizeBookImportFromTempFile(
        tempFile: File,
        cleanName: String,
        format: BookFormat,
    ): BookItem {
        val fileName = BookFormatSniffer.ensureExtension(cleanName, format)
        val localFile = File(booksCacheDir, fileName)
        if (!tempFile.renameTo(localFile)) {
            tempFile.copyTo(localFile, overwrite = true)
            tempFile.delete()
        }

        val coverFile = File(coversCacheDir, "$fileName.jpg")
        val extractedCover = coverExtractor.extractCoverToJpeg(localFile, format, coverFile)

        val config = settingsRepository.getSettings().webDavConfig
        val encodedName = webDavClient.encodeFileName(fileName)
        runCatching {
            webDavClient.ensureDirectory(config, COVERS_DIR)
            webDavClient.uploadFile(config, encodedName, localFile, "application/octet-stream")
            if (extractedCover != null) {
                webDavClient.uploadBytes(
                    config,
                    COVERS_DIR + webDavClient.encodeFileName("$fileName.jpg"),
                    extractedCover,
                    "image/jpeg",
                )
            }
        }

        val entity = BookEntity(
            fileName = fileName,
            remoteHref = webDavClient.resolveUrl(config, encodedName),
            formatName = format.name,
            isSaved = false,
            progress = 0f,
            isFavorite = false,
            lastReadTs = System.currentTimeMillis(),
            lastLocation = null,
            lastPage = 0,
            zoomPercent = 100,
            localFilePath = localFile.absolutePath,
            localCoverPath = if (extractedCover != null) coverFile.absolutePath else null,
            remoteCoverUrl = webDavClient.resolveUrl(
                config,
                COVERS_DIR + webDavClient.encodeFileName("$fileName.jpg"),
            ),
            fileSizeBytes = localFile.length(),
        )
        bookDao.upsertBook(entity)
        runCatching { pushProgressToRemote() }
        return entity.toDomain()
    }

    override suspend fun exportBookToUri(book: BookItem, destUri: Uri): Result<Unit> =
        withContext(dispatchers.io) {
            runCatching {
                val localFile = ensureLocalBookFile(book).getOrThrow()
                context.contentResolver.openOutputStream(destUri)?.use { output ->
                    localFile.inputStream().use { input ->
                        input.copyTo(output, bufferSize = 32 * 1024)
                    }
                } ?: error("No se pudo guardar el archivo")
                Unit
            }
        }

    override suspend fun deleteBooks(books: List<BookItem>): Result<Unit> =
        withContext(dispatchers.io) {
            runCatching {
                val config = settingsRepository.getSettings().webDavConfig
                books.forEach { book ->
                    if (book.remoteHref.isNotBlank()) {
                        runCatching { webDavClient.delete(config, book.remoteHref) }
                    }
                    File(booksCacheDir, book.fileName).delete()
                    File(coversCacheDir, "${book.fileName}.jpg").delete()
                    bookDao.deleteBookmarksForBook(book.fileName)
                    bookDao.clearTtsHistoryForBook(book.fileName)
                }
                bookDao.deleteBooks(books.map { it.fileName })
                runCatching { pushProgressToRemote() }
                Unit
            }
        }

    override suspend fun moveBooksToSaved(books: List<BookItem>): Result<Unit> =
        withContext(dispatchers.io) {
            runCatching {
                val config = settingsRepository.getSettings().webDavConfig
                webDavClient.ensureDirectory(config, SAVED_DIR)
                books.forEach { book ->
                    val destRelative = SAVED_DIR + webDavClient.encodeFileName(book.fileName)
                    if (book.remoteHref.isNotBlank()) {
                        webDavClient.move(config, book.remoteHref, destRelative)
                    }
                    bookDao.getBook(book.fileName)?.let { entity ->
                        bookDao.upsertBook(
                            entity.copy(
                                isSaved = true,
                                remoteHref = webDavClient.resolveUrl(config, destRelative),
                            ),
                        )
                    }
                }
            }
        }

    override suspend fun restoreAndPrepareBook(book: BookItem): Result<BookItem> =
        withContext(dispatchers.io) {
            runCatching {
                if (!book.isSaved) return@runCatching book
                val config = settingsRepository.getSettings().webDavConfig
                val destRelative = webDavClient.encodeFileName(book.fileName)
                if (book.remoteHref.isNotBlank()) {
                    runCatching { webDavClient.move(config, book.remoteHref, destRelative) }
                }
                val newHref = webDavClient.resolveUrl(config, destRelative)
                val updated = bookDao.getBook(book.fileName)?.copy(
                    isSaved = false,
                    remoteHref = newHref,
                    lastReadTs = System.currentTimeMillis(),
                )
                if (updated != null) {
                    bookDao.upsertBook(updated)
                    updated.toDomain()
                } else {
                    book.copy(isSaved = false, remoteHref = newHref)
                }
            }
        }

    override fun observeRelatos(): Flow<List<RelatoItem>> = combine(
        bookDao.observeRelatos(),
        bookDao.observeHiddenItems(),
    ) { list, hiddenItems ->
        val hiddenKeys = hiddenItems.mapTo(mutableSetOf()) { it.itemKey }
        list.map { it.toDomain(isHidden = "relato:${it.fileName}" in hiddenKeys) }
    }

    override fun observeRelatoFolders(): Flow<List<RelatoFolder>> = combine(
        bookDao.observeRelatoFolders(),
        bookDao.observeRelatos(),
    ) { folderEntities, relatos ->
        val allPaths = linkedSetOf<String>().apply {
            folderEntities.forEach { add(it.path) }
            relatos.mapNotNull { it.folderPath.takeIf(String::isNotBlank) }.forEach(::add)
        }
        val countsByPath = relatos.groupBy { it.folderPath }
        allPaths
            .sortedWith(NaturalOrderComparator)
            .map { path ->
                RelatoFolder(
                    path = path,
                    name = path,
                    count = countsByPath[path]?.size ?: 0,
                )
            }
    }

    private fun resolveRemoteRelatosSubDir(config: WebDavConfig): String {
        val rootEntries = runCatching { webDavClient.listDirectory(config, "") }.getOrDefault(emptyList())
        val existing = rootEntries.firstOrNull {
            it.isCollection && it.name.equals("Relatos", ignoreCase = true)
        }
        return if (existing != null) "${existing.name}/" else RELATOS_DEFAULT_DIR
    }

    private fun sanitizeFolderSegment(raw: String): String =
        raw.trim()
            .trim('/')
            .replace(Regex("[\\\\/:*?\"<>|\\r\\n]+"), "_")
            .replace(Regex("\\s+"), " ")
            .trim('.', ' ', '_')
            .take(48)

    private fun remoteRelatoRelativePath(
        remoteRootDir: String,
        folderPath: String,
        fileName: String,
    ): String {
        val encodedFile = webDavClient.encodeFileName(fileName)
        return if (folderPath.isBlank()) {
            remoteRootDir + encodedFile
        } else {
            remoteRootDir + webDavClient.encodeFileName(folderPath) + "/" + encodedFile
        }
    }

    private fun localRelatoTargetFile(fileName: String, folderPath: String): File {
        val dir = if (folderPath.isBlank()) {
            relatosDir
        } else {
            File(relatosDir, folderPath).apply { mkdirs() }
        }
        return File(dir, fileName)
    }

    private fun findExistingLocalRelatoFile(fileName: String, folderPath: String): File? {
        val candidates = buildList {
            if (folderPath.isNotBlank()) {
                add(File(File(relatosDir, folderPath), fileName))
            }
            add(File(relatosDir, fileName))
        }
        return candidates.firstOrNull { it.exists() && it.length() > 0L }
    }

    override suspend fun syncRelatosWithWebDav(): Result<Int> = withContext(dispatchers.io) {
        runCatching {
            val config = settingsRepository.getSettings().webDavConfig
            val remoteDir = resolveRemoteRelatosSubDir(config)
            webDavClient.ensureDirectory(config, remoteDir)

            val rootEntries = webDavClient.listDirectory(config, remoteDir)
            val remoteFolders = rootEntries
                .filter { it.isCollection }
                .map { sanitizeFolderSegment(it.name) }
                .filter { it.isNotBlank() }

            if (remoteFolders.isNotEmpty()) {
                bookDao.insertRelatoFolders(
                    remoteFolders.map { path ->
                        RelatoFolderEntity(path = path, createdAt = System.currentTimeMillis())
                    },
                )
            }

            // Garantizar que las carpetas creadas localmente también existan en WebDAV
            val knownFolders = (remoteFolders + bookDao.getRelatoFoldersSnapshot().map { it.path })
                .distinct()
                .filter { it.isNotBlank() }
            knownFolders.forEach { folder ->
                runCatching {
                    webDavClient.ensureDirectory(config, remoteDir + webDavClient.encodeFileName(folder) + "/")
                }
            }

            fun collectRemoteEntriesWithFolders(): List<Pair<com.example.data.remote.WebDavEntry, String>> {
                val collected = mutableListOf<Pair<com.example.data.remote.WebDavEntry, String>>()
                val currentRoot = runCatching { webDavClient.listDirectory(config, remoteDir) }.getOrDefault(emptyList())
                currentRoot
                    .filter { !it.isCollection && (BookFormat.isMarkdownFile(it.name) || it.name.endsWith(".txt", ignoreCase = true)) }
                    .forEach { collected.add(it to "") }

                val folderNames = (knownFolders + currentRoot.filter { it.isCollection }.map { sanitizeFolderSegment(it.name) })
                    .distinct()
                    .filter { it.isNotBlank() }
                folderNames.forEach { folder ->
                    val encodedFolder = webDavClient.encodeFileName(folder)
                    val subEntries = runCatching {
                        webDavClient.listDirectory(config, "$remoteDir$encodedFolder/")
                    }.getOrDefault(emptyList())
                    subEntries
                        .filter { !it.isCollection && (BookFormat.isMarkdownFile(it.name) || it.name.endsWith(".txt", ignoreCase = true)) }
                        .forEach { collected.add(it to folder) }
                }
                return collected.distinctBy { it.first.name }
            }

            val initialRemote = collectRemoteEntriesWithFolders()
            val remoteNameSet = initialRemote.map { it.first.name }.toSet()

            // Subir relatos locales que aún no existan en el servidor WebDAV
            val localSnapshot = bookDao.getAllRelatosSnapshot()
            localSnapshot.forEach { entity ->
                val localFile = entity.localFilePath?.let(::File)?.takeIf { it.exists() && it.length() > 0L }
                    ?: findExistingLocalRelatoFile(entity.fileName, entity.folderPath)
                if (localFile != null && entity.fileName !in remoteNameSet) {
                    val cleanFolder = sanitizeFolderSegment(entity.folderPath)
                    val relPath = remoteRelatoRelativePath(remoteDir, cleanFolder, entity.fileName)
                    runCatching {
                        if (cleanFolder.isNotBlank()) {
                            webDavClient.ensureDirectory(config, remoteDir + webDavClient.encodeFileName(cleanFolder) + "/")
                        }
                        webDavClient.uploadText(
                            config = config,
                            relativePath = relPath,
                            content = localFile.readText(Charsets.UTF_8),
                            mimeType = "text/markdown; charset=utf-8",
                        )
                    }
                }
            }

            val updatedEntries = collectRemoteEntriesWithFolders()
            val existingMap = bookDao.getAllRelatosSnapshot().associateBy { it.fileName }
            val mergedEntities = updatedEntries.map { (entry, folderPath) ->
                val prev = existingMap[entry.name]
                val cachedLocal = findExistingLocalRelatoFile(entry.name, folderPath)
                    ?: prev?.localFilePath?.let(::File)?.takeIf { it.exists() && it.length() > 0L }
                var title = prev?.title ?: entry.name.substringBeforeLast('.')
                var sourceUrl = prev?.sourceUrl
                var author = prev?.author
                var excerpt = prev?.excerpt

                if (cachedLocal != null) {
                    val raw = runCatching { cachedLocal.readText(Charsets.UTF_8) }.getOrNull()
                    if (!raw.isNullOrBlank()) {
                        val parsed = MarkdownParser.parseForReader(raw, entry.name.substringBeforeLast('.'))
                        title = parsed.metadata.title
                        sourceUrl = parsed.sourceUrl ?: sourceUrl
                        author = parsed.author ?: author
                        excerpt = parsed.excerpt ?: excerpt
                    }
                }

                RelatoEntity(
                    fileName = entry.name,
                    title = title,
                    remoteHref = entry.href,
                    sourceUrl = sourceUrl,
                    author = author,
                    excerpt = excerpt,
                    localFilePath = cachedLocal?.absolutePath ?: prev?.localFilePath,
                    fileSizeBytes = entry.sizeBytes.takeIf { it > 0L } ?: cachedLocal?.length() ?: 0L,
                    updatedAt = prev?.updatedAt ?: System.currentTimeMillis(),
                    progress = prev?.progress ?: 0f,
                    lastLocation = prev?.lastLocation,
                    lastPage = prev?.lastPage ?: 0,
                    folderPath = folderPath,
                )
            }

            bookDao.clearRemoteOnlyRelatos()
            if (mergedEntities.isNotEmpty()) {
                bookDao.upsertRelatos(mergedEntities)
            }
            mergedEntities.size
        }
    }

    override suspend fun createRelatoFolder(name: String): Result<RelatoFolder> = withContext(dispatchers.io) {
        runCatching {
            val clean = sanitizeFolderSegment(name)
            require(clean.isNotBlank()) { "Introduce un nombre de carpeta válido" }
            bookDao.insertRelatoFolder(
                RelatoFolderEntity(
                    path = clean,
                    createdAt = System.currentTimeMillis(),
                ),
            )
            runCatching {
                val config = settingsRepository.getSettings().webDavConfig
                val remoteDir = resolveRemoteRelatosSubDir(config)
                webDavClient.ensureDirectory(config, remoteDir + webDavClient.encodeFileName(clean) + "/")
            }
            val count = bookDao.getAllRelatosSnapshot().count { it.folderPath == clean }
            RelatoFolder(path = clean, name = clean, count = count)
        }
    }

    override suspend fun moveRelatoToFolder(
        relato: RelatoItem,
        targetFolderPath: String,
    ): Result<RelatoItem> = withContext(dispatchers.io) {
        runCatching {
            val cleanFolder = if (targetFolderPath.isBlank()) "" else sanitizeFolderSegment(targetFolderPath)
            if (cleanFolder.isNotBlank()) {
                bookDao.insertRelatoFolder(
                    RelatoFolderEntity(path = cleanFolder, createdAt = System.currentTimeMillis()),
                )
            }

            val config = settingsRepository.getSettings().webDavConfig
            val remoteDir = runCatching { resolveRemoteRelatosSubDir(config) }.getOrDefault(RELATOS_DEFAULT_DIR)
            val destRelPath = remoteRelatoRelativePath(remoteDir, cleanFolder, relato.fileName)
            val destRemoteHref = webDavClient.resolveUrl(config, destRelPath)

            val localSource = relato.localFilePath?.let(::File)?.takeIf { it.exists() && it.length() > 0L }
                ?: findExistingLocalRelatoFile(relato.fileName, relato.folderPath)

            if (relato.remoteHref.isNotBlank() && relato.remoteHref != destRemoteHref) {
                runCatching {
                    if (cleanFolder.isNotBlank()) {
                        webDavClient.ensureDirectory(config, remoteDir + webDavClient.encodeFileName(cleanFolder) + "/")
                    }
                    webDavClient.move(config, relato.remoteHref, destRelPath)
                }.onFailure {
                    if (localSource != null) {
                        runCatching {
                            if (cleanFolder.isNotBlank()) {
                                webDavClient.ensureDirectory(config, remoteDir + webDavClient.encodeFileName(cleanFolder) + "/")
                            }
                            webDavClient.uploadText(
                                config = config,
                                relativePath = destRelPath,
                                content = localSource.readText(Charsets.UTF_8),
                                mimeType = "text/markdown; charset=utf-8",
                            )
                        }
                    }
                }
            }

            var updatedLocalPath = relato.localFilePath
            if (localSource != null) {
                val targetLocalFile = localRelatoTargetFile(relato.fileName, cleanFolder)
                if (localSource.absolutePath != targetLocalFile.absolutePath) {
                    localSource.copyTo(targetLocalFile, overwrite = true)
                    localSource.delete()
                }
                updatedLocalPath = targetLocalFile.absolutePath
            }

            val prev = bookDao.getRelato(relato.fileName)
            val updatedEntity = (prev ?: RelatoEntity(
                fileName = relato.fileName,
                title = relato.title,
                remoteHref = destRemoteHref,
                sourceUrl = relato.sourceUrl,
                author = relato.author,
                excerpt = relato.excerpt,
                localFilePath = updatedLocalPath,
                fileSizeBytes = relato.fileSizeBytes,
                updatedAt = System.currentTimeMillis(),
                progress = relato.progress,
                lastLocation = relato.lastLocation,
                lastPage = relato.lastPage,
                folderPath = cleanFolder,
            )).copy(
                folderPath = cleanFolder,
                remoteHref = destRemoteHref,
                localFilePath = updatedLocalPath,
            )
            bookDao.upsertRelato(updatedEntity)
            val isHidden = "relato:${relato.fileName}" in bookDao.getHiddenItemKeysSnapshot()
            updatedEntity.toDomain(isHidden = isHidden)
        }
    }

    override suspend fun saveRelatoMarkdown(
        title: String,
        markdownContent: String,
        sourceUrl: String?,
        author: String?,
        excerpt: String?,
        existingFileName: String?,
        folderPath: String,
    ): Result<RelatoItem> = withContext(dispatchers.io) {
        runCatching {
            val cleanTitle = title.trim().ifBlank {
                MarkdownParser.extractTitleOrNull(markdownContent)
                    ?: "Relato_${System.currentTimeMillis()}"
            }
            val fileName = existingFileName?.takeIf { it.isNotBlank() }
                ?: ensureUniqueRelatoFileName(sanitizeRelatoBaseName(cleanTitle))

            val prev = bookDao.getRelato(fileName)
            val cleanFolder = if (folderPath.isBlank()) {
                if (existingFileName != null) prev?.folderPath.orEmpty() else ""
            } else {
                sanitizeFolderSegment(folderPath)
            }
            if (cleanFolder.isNotBlank()) {
                bookDao.insertRelatoFolder(
                    RelatoFolderEntity(path = cleanFolder, createdAt = System.currentTimeMillis()),
                )
            }

            val parsed = MarkdownParser.parseForReader(markdownContent, cleanTitle)
            val localFile = localRelatoTargetFile(fileName, cleanFolder)
            localFile.writeText(markdownContent, Charsets.UTF_8)

            val config = settingsRepository.getSettings().webDavConfig
            val remoteDir = runCatching { resolveRemoteRelatosSubDir(config) }.getOrDefault(RELATOS_DEFAULT_DIR)
            val relPath = remoteRelatoRelativePath(remoteDir, cleanFolder, fileName)
            runCatching {
                webDavClient.ensureDirectory(config, remoteDir)
                if (cleanFolder.isNotBlank()) {
                    webDavClient.ensureDirectory(config, remoteDir + webDavClient.encodeFileName(cleanFolder) + "/")
                }
                webDavClient.uploadText(
                    config = config,
                    relativePath = relPath,
                    content = markdownContent,
                    mimeType = "text/markdown; charset=utf-8",
                )
            }

            val entity = RelatoEntity(
                fileName = fileName,
                title = parsed.metadata.title.ifBlank { cleanTitle },
                remoteHref = webDavClient.resolveUrl(config, relPath),
                sourceUrl = sourceUrl ?: parsed.sourceUrl ?: prev?.sourceUrl,
                author = author ?: parsed.author ?: prev?.author,
                excerpt = excerpt ?: parsed.excerpt ?: prev?.excerpt,
                localFilePath = localFile.absolutePath,
                fileSizeBytes = localFile.length(),
                updatedAt = System.currentTimeMillis(),
                progress = prev?.progress ?: 0f,
                lastLocation = prev?.lastLocation,
                lastPage = prev?.lastPage ?: 0,
                folderPath = cleanFolder,
            )
            bookDao.upsertRelato(entity)
            val isHidden = "relato:$fileName" in bookDao.getHiddenItemKeysSnapshot()
            entity.toDomain(isHidden = isHidden)
        }
    }

    override suspend fun ensureLocalRelatoFile(
        fileName: String,
        remoteHref: String?,
    ): Result<File> = withContext(dispatchers.io) {
        runCatching {
            val entity = bookDao.getRelato(fileName)
            entity?.localFilePath?.let { path ->
                val f = File(path)
                if (f.exists() && f.length() > 0L) return@runCatching f
            }
            val folderPath = entity?.folderPath.orEmpty()
            findExistingLocalRelatoFile(fileName, folderPath)?.let { existing ->
                return@runCatching existing
            }
            val localFile = localRelatoTargetFile(fileName, folderPath)
            val config = settingsRepository.getSettings().webDavConfig
            val href = remoteHref?.takeIf { it.isNotBlank() }
                ?: entity?.remoteHref?.takeIf { it.isNotBlank() }
                ?: remoteRelatoRelativePath(resolveRemoteRelatosSubDir(config), folderPath, fileName)
            webDavClient.downloadToFile(config, href, localFile)

            val raw = runCatching { localFile.readText(Charsets.UTF_8) }.getOrNull()
            val parsed = raw?.let { MarkdownParser.parseForReader(it, fileName.substringBeforeLast('.')) }
            val updated = (entity ?: RelatoEntity(
                fileName = fileName,
                title = parsed?.metadata?.title ?: fileName.substringBeforeLast('.'),
                remoteHref = href,
                sourceUrl = parsed?.sourceUrl,
                author = parsed?.author,
                excerpt = parsed?.excerpt,
                localFilePath = localFile.absolutePath,
                fileSizeBytes = localFile.length(),
                updatedAt = System.currentTimeMillis(),
                progress = 0f,
                lastLocation = null,
                lastPage = 0,
                folderPath = folderPath,
            )).copy(
                title = parsed?.metadata?.title ?: entity?.title ?: fileName.substringBeforeLast('.'),
                sourceUrl = parsed?.sourceUrl ?: entity?.sourceUrl,
                author = parsed?.author ?: entity?.author,
                excerpt = parsed?.excerpt ?: entity?.excerpt,
                localFilePath = localFile.absolutePath,
                fileSizeBytes = localFile.length(),
            )
            bookDao.upsertRelato(updated)
            localFile
        }
    }

    override suspend fun readRelatoContent(relato: RelatoItem): Result<String> = withContext(dispatchers.io) {
        runCatching {
            val file = ensureLocalRelatoFile(relato.fileName, relato.remoteHref).getOrThrow()
            file.readText(Charsets.UTF_8)
        }
    }

    override suspend fun deleteRelato(relato: RelatoItem): Result<Unit> = withContext(dispatchers.io) {
        runCatching {
            val config = settingsRepository.getSettings().webDavConfig
            if (relato.remoteHref.isNotBlank()) {
                runCatching { webDavClient.delete(config, relato.remoteHref) }
            } else {
                val remoteDir = runCatching { resolveRemoteRelatosSubDir(config) }.getOrDefault(RELATOS_DEFAULT_DIR)
                runCatching {
                    webDavClient.delete(
                        config,
                        remoteRelatoRelativePath(remoteDir, relato.folderPath, relato.fileName),
                    )
                }
            }
            relato.localFilePath?.let { runCatching { File(it).delete() } }
            runCatching { localRelatoTargetFile(relato.fileName, relato.folderPath).delete() }
            runCatching { File(relatosDir, relato.fileName).delete() }
            bookDao.deleteBookmarksForBook(relato.fileName)
            bookDao.clearTtsHistoryForBook(relato.fileName)
            bookDao.deleteRelatoByFileName(relato.fileName)
            Unit
        }
    }

    override suspend fun updateRelatoProgress(
        fileName: String,
        progress: Float,
        location: String?,
        page: Int,
    ) = withContext(dispatchers.io) {
        val current = bookDao.getRelato(fileName) ?: return@withContext
        bookDao.upsertRelato(
            current.copy(
                progress = progress.coerceIn(0f, 1f),
                lastLocation = location ?: current.lastLocation,
                lastPage = page,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    override suspend fun getNextRelatoForContinuousPlayback(
        currentFileName: String,
        includeHidden: Boolean,
    ): RelatoItem? = withContext(dispatchers.io) {
        val all = bookDao.getAllRelatosSnapshot()
        if (all.isEmpty()) return@withContext null
        val hiddenKeys = if (includeHidden) emptySet() else bookDao.getHiddenItemKeysSnapshot().toSet()
        val visible = if (includeHidden) all else all.filter { "relato:${it.fileName}" !in hiddenKeys }
        val currentEntity = all.firstOrNull { it.fileName == currentFileName } ?: return@withContext null

        // Orden determinista (no afectado por updatedAt) dentro de la misma carpeta si tiene más de uno, o en todos
        val sameFolder = visible.filter { it.folderPath.equals(currentEntity.folderPath, ignoreCase = true) }
        val pool = if (sameFolder.size > 1) sameFolder else visible
        val sorted = pool.sortedWith(
            compareBy<RelatoEntity> { it.folderPath.lowercase() }
                .thenBy(NaturalOrderComparator) { it.title.ifBlank { it.fileName } }
                .thenBy(NaturalOrderComparator) { it.fileName },
        )
        val idx = sorted.indexOfFirst { it.fileName == currentFileName }
        if (idx < 0 || idx + 1 >= sorted.size) return@withContext null
        val next = sorted[idx + 1]
        next.toDomain(isHidden = "relato:${next.fileName}" in hiddenKeys)
    }

    override fun observeRelatoSearchHistory(): Flow<List<RelatoSearchHistoryItem>> =
        bookDao.observeRelatoSearchHistory().map { list ->
            list.map { entity ->
                val hits = runCatching {
                    json.decodeFromString<List<RelatoSearchHit>>(entity.resultsJson)
                }.getOrDefault(emptyList())
                RelatoSearchHistoryItem(
                    query = entity.query,
                    hitCount = entity.hitCount,
                    timestamp = entity.timestamp,
                    results = hits,
                )
            }
        }

    override suspend fun searchRelatosRecursive(
        query: String,
        includeHidden: Boolean,
    ): Result<List<RelatoSearchHit>> = withContext(dispatchers.io) {
        runCatching {
            val trimmed = query.trim()
            if (trimmed.isBlank()) return@runCatching emptyList()

            val all = bookDao.getAllRelatosSnapshot()
            val hiddenKeys = if (includeHidden) emptySet() else bookDao.getHiddenItemKeysSnapshot().toSet()
            val visible = if (includeHidden) all else all.filter { "relato:${it.fileName}" !in hiddenKeys }
            val queryTokens = TextSearchUtils.tokenizeQuery(trimmed)

            val hits = mutableListOf<RelatoSearchHit>()
            visible.forEach { entity ->
                val localFile = entity.localFilePath?.let(::File)?.takeIf { it.exists() && it.length() > 0L }
                    ?: findExistingLocalRelatoFile(entity.fileName, entity.folderPath)
                    ?: runCatching { ensureLocalRelatoFile(entity.fileName, entity.remoteHref).getOrNull() }.getOrNull()

                val rawText = localFile?.let { runCatching { it.readText(Charsets.UTF_8) }.getOrNull() }
                val cleanBody = if (!rawText.isNullOrBlank()) {
                    MarkdownParser.parseForReader(rawText, entity.title.ifBlank { entity.fileName }).plainText
                } else {
                    ""
                }

                val searchable = buildString {
                    append(entity.title)
                    append(' ')
                    append(entity.fileName)
                    if (!entity.author.isNullOrBlank()) {
                        append(' ')
                        append(entity.author)
                    }
                    if (!entity.excerpt.isNullOrBlank()) {
                        append('\n')
                        append(entity.excerpt)
                    }
                    if (cleanBody.isNotBlank()) {
                        append('\n')
                        append(cleanBody)
                    }
                }

                if (TextSearchUtils.matchesAllTokens(searchable, trimmed)) {
                    val normalizedBody = TextSearchUtils.normalize(searchable)
                    val matchCount = queryTokens.sumOf { token ->
                        if (token.isEmpty() || normalizedBody.length < token.length) 0
                        else normalizedBody.windowed(token.length).count { it == token }
                    }.coerceAtLeast(1)
                    val snippet = TextSearchUtils.findExcerpt(cleanBody, trimmed)
                        ?: entity.excerpt?.take(140)
                        ?: entity.title
                    hits.add(
                        RelatoSearchHit(
                            fileName = entity.fileName,
                            title = entity.title.ifBlank { entity.fileName.substringBeforeLast('.') },
                            folderPath = entity.folderPath,
                            snippet = snippet,
                            matchCount = matchCount,
                        ),
                    )
                }
            }

            val sortedHits = hits.sortedWith(
                compareByDescending<RelatoSearchHit> { it.matchCount }
                    .thenBy(NaturalOrderComparator) { it.title },
            )
            bookDao.upsertRelatoSearchHistory(
                RelatoSearchHistoryEntity(
                    query = trimmed,
                    normalizedQuery = TextSearchUtils.normalize(trimmed),
                    resultsJson = json.encodeToString(sortedHits),
                    hitCount = sortedHits.size,
                    timestamp = System.currentTimeMillis(),
                ),
            )
            sortedHits
        }
    }

    override suspend fun deleteRelatoSearchHistory(query: String) = withContext(dispatchers.io) {
        bookDao.deleteRelatoSearchHistory(query)
    }

    override suspend fun clearRelatoSearchHistory() = withContext(dispatchers.io) {
        bookDao.clearRelatoSearchHistory()
    }

    override suspend fun setItemHidden(
        itemKey: String,
        itemType: String,
        title: String,
        hidden: Boolean,
    ) = withContext(dispatchers.io) {
        if (hidden) {
            bookDao.upsertHiddenItem(
                HiddenItemEntity(
                    itemKey = itemKey,
                    itemType = itemType,
                    title = title,
                    createdAt = System.currentTimeMillis(),
                ),
            )
        } else {
            bookDao.deleteHiddenItem(itemKey)
        }
    }

    override suspend fun clipWebUrlToArticle(rawUrl: String): Result<ParsedWebArticle> =
        withContext(dispatchers.io) {
            runCatching {
                val trimmed = rawUrl.trim()
                require(trimmed.isNotBlank()) { "Introduce una URL válida" }
                val normalizedUrl = if (trimmed.startsWith("http://", ignoreCase = true) ||
                    trimmed.startsWith("https://", ignoreCase = true)
                ) {
                    trimmed
                } else {
                    "https://$trimmed"
                }
                val (bytes, contentType) = webDavClient.fetchWebPageBytes(normalizedUrl)
                val html = CharsetSniffer.decode(bytes, contentType)
                ReadabilityExtractor.extract(html, normalizedUrl)
            }
        }

    override suspend fun translateText(text: String): Result<String> =
        withContext(dispatchers.io) {
            runCatching {
                if (text.isBlank()) return@runCatching text
                val config = settingsRepository.getSettings().libreTranslateConfig
                libreTranslateClient.translate(config, text).getOrThrow()
            }
        }

    private fun sanitizeRelatoBaseName(raw: String): String {
        val cleaned = raw.trim()
            .replace(Regex("[\\\\/:*?\"<>|\\r\\n]+"), "_")
            .replace(Regex("\\s+"), " ")
            .trim('.', ' ', '_')
            .take(64)
        return cleaned.ifBlank { "relato_${System.currentTimeMillis()}" }
    }

    private suspend fun ensureUniqueRelatoFileName(baseName: String): String {
        var candidate = "$baseName.md"
        var index = 2
        while (File(relatosDir, candidate).exists() || bookDao.getRelato(candidate) != null) {
            candidate = "${baseName}_$index.md"
            index++
        }
        return candidate
    }

    private fun RelatoEntity.toDomain(isHidden: Boolean = false): RelatoItem = RelatoItem(
        fileName = fileName,
        title = title,
        remoteHref = remoteHref,
        sourceUrl = sourceUrl,
        author = author,
        excerpt = excerpt,
        localFilePath = localFilePath,
        fileSizeBytes = fileSizeBytes,
        updatedAt = updatedAt,
        progress = progress,
        lastLocation = lastLocation,
        lastPage = lastPage,
        folderPath = folderPath,
        isHidden = isHidden,
    )

    private fun resolveDisplayName(uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return cursor.getString(idx)
                }
            }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun BookEntity.toDomain(isHidden: Boolean = false): BookItem = BookItem(
        fileName = fileName,
        remoteHref = remoteHref,
        format = BookFormat.fromFileName(fileName),
        isSaved = isSaved,
        progress = progress,
        isFavorite = isFavorite,
        lastReadTs = lastReadTs,
        lastLocation = lastLocation,
        lastPage = lastPage,
        zoomPercent = zoomPercent,
        localFilePath = localFilePath,
        localCoverPath = localCoverPath,
        remoteCoverUrl = remoteCoverUrl,
        fileSizeBytes = fileSizeBytes,
        isHidden = isHidden,
    )
}
