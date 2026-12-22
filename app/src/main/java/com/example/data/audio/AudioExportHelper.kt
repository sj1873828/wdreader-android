package com.example.data.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.provider.DocumentsContract
import com.example.data.local.WdReaderDatabase
import com.example.data.model.AudioExportFormat
import com.example.data.model.BookFormat
import com.example.data.reader.CoverExtractor
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class WavHeaderInfo(
    val sampleRate: Int = 22050,
    val channels: Int = 1,
    val bitsPerSample: Int = 16,
    val dataOffset: Int = 44,
    val dataSize: Long = 0L,
)

object AudioExportHelper {

    fun getEffectiveAudioDirectory(context: Context): File =
        File(context.filesDir, "audio_exports").apply { mkdirs() }

    fun getBookAudioDirectory(context: Context, bookFileName: String): File =
        File(getEffectiveAudioDirectory(context), sanitizeRemoteFolderName(bookFileName)).apply {
            mkdirs()
        }

    fun isAudioFileName(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in setOf("mp3", "m4a", "wav", "ogg", "opus", "aac", "flac")
    }

    fun sanitizeFileName(raw: String, maxLen: Int = 50): String {
        val cleaned = raw
            .replace(Regex("[\\\\/:*?\"<>|\\r\\n]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(maxLen)
            .trim()
        return cleaned.ifEmpty { "wdreader_audio_${System.currentTimeMillis()}" }
    }

    fun sanitizeRemoteFolderName(bookFileName: String): String {
        val base = bookFileName.substringBeforeLast('.')
        return base
            .replace(Regex("[\\\\/:*?\"<>|\\r\\n]+"), "_")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(64)
            .ifEmpty { "libro" }
    }

    fun parseWavHeader(wavFile: File): WavHeaderInfo {
        if (!wavFile.exists() || wavFile.length() < 44) return WavHeaderInfo()
        RandomAccessFile(wavFile, "r").use { raf ->
            val header = ByteArray(minOf(4096, wavFile.length().toInt()))
            val read = raf.read(header)
            if (read < 44) return WavHeaderInfo()

            val riff = String(header, 0, 4, Charsets.US_ASCII)
            val wave = String(header, 8, 4, Charsets.US_ASCII)
            if (riff != "RIFF" || wave != "WAVE") return WavHeaderInfo()

            var sampleRate = 22050
            var channels = 1
            var bitsPerSample = 16
            var dataOffset = 44
            var dataSize = (wavFile.length() - 44).coerceAtLeast(0L)

            var pos = 12
            while (pos + 8 <= read) {
                val chunkId = String(header, pos, 4, Charsets.US_ASCII)
                val chunkSize = ByteBuffer.wrap(header, pos + 4, 4)
                    .order(ByteOrder.LITTLE_ENDIAN)
                    .int
                    .toLong() and 0xFFFFFFFFL

                if (chunkId == "fmt " && pos + 24 <= read) {
                    channels = ByteBuffer.wrap(header, pos + 10, 2)
                        .order(ByteOrder.LITTLE_ENDIAN)
                        .short
                        .toInt() and 0xFFFF
                    sampleRate = ByteBuffer.wrap(header, pos + 12, 4)
                        .order(ByteOrder.LITTLE_ENDIAN)
                        .int
                    bitsPerSample = ByteBuffer.wrap(header, pos + 22, 2)
                        .order(ByteOrder.LITTLE_ENDIAN)
                        .short
                        .toInt() and 0xFFFF
                } else if (chunkId == "data") {
                    dataOffset = pos + 8
                    dataSize = chunkSize.coerceAtMost((wavFile.length() - dataOffset).coerceAtLeast(0L))
                    break
                }
                val step = 8 + chunkSize.toInt().coerceAtLeast(0)
                if (step <= 8) break
                pos += step + (step % 2)
            }

            return WavHeaderInfo(
                sampleRate = if (sampleRate in 8000..192000) sampleRate else 22050,
                channels = if (channels in 1..2) channels else 1,
                bitsPerSample = if (bitsPerSample in listOf(8, 16, 24, 32)) bitsPerSample else 16,
                dataOffset = dataOffset,
                dataSize = dataSize,
            )
        }
    }

    fun mergeWavChunks(chunkFiles: List<File>, tempMergedPcm: File): WavHeaderInfo {
        var detectedHeader: WavHeaderInfo? = null
        BufferedOutputStream(FileOutputStream(tempMergedPcm), 64 * 1024).use { out ->
            val buffer = ByteArray(32 * 1024)
            for (chunk in chunkFiles) {
                if (!chunk.exists() || chunk.length() <= 44) continue
                val info = parseWavHeader(chunk)
                if (detectedHeader == null) {
                    detectedHeader = info
                }
                BufferedInputStream(FileInputStream(chunk), 32 * 1024).use { input ->
                    var skipped = 0L
                    while (skipped < info.dataOffset) {
                        val s = input.skip(info.dataOffset - skipped)
                        if (s <= 0) break
                        skipped += s
                    }
                    var remaining = info.dataSize
                    while (remaining > 0) {
                        val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                        val read = input.read(buffer, 0, toRead)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        remaining -= read
                    }
                }
            }
            out.flush()
        }
        val base = detectedHeader ?: WavHeaderInfo()
        return base.copy(dataSize = tempMergedPcm.length())
    }

    fun ensureValidWavFile(pcmFile: File, outputFile: File, header: WavHeaderInfo) {
        val pcmSize = pcmFile.length()
        val byteRate = header.sampleRate * header.channels * (header.bitsPerSample / 8)
        val blockAlign = header.channels * (header.bitsPerSample / 8)
        val riffHeader = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt((36L + pcmSize).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM chunk size
            putShort(1) // PCM format
            putShort(header.channels.toShort())
            putInt(header.sampleRate)
            putInt(byteRate)
            putShort(blockAlign.toShort())
            putShort(header.bitsPerSample.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(pcmSize.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        }.array()

        BufferedOutputStream(FileOutputStream(outputFile), 64 * 1024).use { out ->
            out.write(riffHeader)
            BufferedInputStream(FileInputStream(pcmFile), 64 * 1024).use { input ->
                input.copyTo(out, bufferSize = 64 * 1024)
            }
            out.flush()
        }
    }

    fun encodePcmToM4a(
        pcmFile: File,
        outputFile: File,
        sampleRate: Int,
        channels: Int,
    ): Boolean {
        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        return runCatching {
            val mime = MediaFormat.MIMETYPE_AUDIO_AAC
            val format = MediaFormat.createAudioFormat(mime, sampleRate, channels).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 64_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
            }
            codec = MediaCodec.createEncoderByType(mime).apply {
                configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }
            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            val activeCodec = codec!!
            val activeMuxer = muxer!!
            val bufferInfo = MediaCodec.BufferInfo()
            var trackIndex = -1
            var muxerStarted = false
            var inputDone = false
            var outputDone = false
            var totalBytesRead = 0L
            val bytesPerSecond = (sampleRate * channels * 2).coerceAtLeast(1)

            FileInputStream(pcmFile).use { input ->
                val tempBuf = ByteArray(4096)
                while (!outputDone) {
                    if (!inputDone) {
                        val inIdx = activeCodec.dequeueInputBuffer(10_000)
                        if (inIdx >= 0) {
                            val inBuf = activeCodec.getInputBuffer(inIdx)!!
                            inBuf.clear()
                            val maxRead = minOf(inBuf.capacity(), tempBuf.size)
                            val read = input.read(tempBuf, 0, maxRead)
                            val ptsUs = (totalBytesRead * 1_000_000L) / bytesPerSecond
                            if (read < 0) {
                                activeCodec.queueInputBuffer(
                                    inIdx,
                                    0,
                                    0,
                                    ptsUs,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                )
                                inputDone = true
                            } else {
                                inBuf.put(tempBuf, 0, read)
                                totalBytesRead += read
                                activeCodec.queueInputBuffer(inIdx, 0, read, ptsUs, 0)
                            }
                        }
                    }

                    val outIdx = activeCodec.dequeueOutputBuffer(bufferInfo, 10_000)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!muxerStarted) {
                                trackIndex = activeMuxer.addTrack(activeCodec.outputFormat)
                                activeMuxer.start()
                                muxerStarted = true
                            }
                        }
                        outIdx >= 0 -> {
                            val outBuf = activeCodec.getOutputBuffer(outIdx)!!
                            val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                            if (!isConfig && bufferInfo.size > 0 && muxerStarted) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                activeMuxer.writeSampleData(trackIndex, outBuf, bufferInfo)
                            }
                            activeCodec.releaseOutputBuffer(outIdx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                outputDone = true
                            }
                        }
                    }
                }
            }
            if (muxerStarted) activeMuxer.stop()
            true
        }.getOrElse {
            outputFile.delete()
            false
        }.also {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { muxer?.release() }
        }
    }

    fun exportToFormat(
        pcmFile: File,
        outputFile: File,
        format: AudioExportFormat,
        header: WavHeaderInfo,
    ) {
        if (format == AudioExportFormat.M4A) {
            val encoded = encodePcmToM4a(
                pcmFile = pcmFile,
                outputFile = outputFile,
                sampleRate = header.sampleRate,
                channels = header.channels,
            )
            if (!encoded) {
                ensureValidWavFile(pcmFile, outputFile, header)
            }
        } else {
            // WAV, MP3, OGG u OPUS: genera cabecera RIFF/WAV PCM válida con la extensión solicitada
            ensureValidWavFile(pcmFile, outputFile, header)
        }
    }

    suspend fun ensureBookCoverInAudioDir(
        context: Context,
        database: WdReaderDatabase,
        coverExtractor: CoverExtractor,
        bookFileName: String,
        targetAudioDir: File,
    ): File? {
        val destCover = File(targetAudioDir, "cover.jpg")
        if (destCover.exists() && destCover.length() > 0L) return destCover

        val bookEntity = runCatching { database.bookDao().getBook(bookFileName) }.getOrNull()
        val cachedCoverCandidates = listOfNotNull(
            bookEntity?.localCoverPath?.let(::File),
            File(File(context.filesDir, "covers_cache"), "$bookFileName.jpg"),
        )
        val existingCover = cachedCoverCandidates.firstOrNull { it.exists() && it.length() > 0L }
        if (existingCover != null) {
            runCatching {
                targetAudioDir.mkdirs()
                existingCover.copyTo(destCover, overwrite = true)
            }
            if (destCover.exists() && destCover.length() > 0L) return destCover
        }

        val localBookFile = listOfNotNull(
            bookEntity?.localFilePath?.let(::File),
            File(File(context.filesDir, "books_cache"), bookFileName),
        ).firstOrNull { it.exists() && it.length() > 0L }

        if (localBookFile != null) {
            val format = BookFormat.fromFileName(bookFileName)
            val extracted = runCatching {
                coverExtractor.extractCoverToJpeg(localBookFile, format, destCover)
            }.getOrNull()
            if (extracted != null && destCover.exists() && destCover.length() > 0L) {
                return destCover
            }
        }
        return null
    }

    fun copyToBookFolderSafDirectory(
        context: Context,
        treeUriString: String,
        bookFolderName: String,
        sourceAudioFile: File,
        displayName: String,
        mimeType: String,
        coverFile: File?,
    ): String? {
        return runCatching {
            val treeUri = Uri.parse(treeUriString)
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)

            val targetParentUri = findOrCreateSafSubdir(context, treeUri, rootDocId, bookFolderName)
                ?: rootDocUri

            if (coverFile != null && coverFile.exists() && coverFile.length() > 0L) {
                val targetParentDocId = runCatching {
                    DocumentsContract.getDocumentId(targetParentUri)
                }.getOrDefault(rootDocId)
                val coverExists = findSafChildUri(context, treeUri, targetParentDocId, "cover.jpg") != null
                if (!coverExists) {
                    copyFileIntoSafParent(
                        context = context,
                        parentDocUri = targetParentUri,
                        sourceFile = coverFile,
                        displayName = "cover.jpg",
                        mimeType = "image/jpeg",
                    )
                }
            }

            copyFileIntoSafParent(
                context = context,
                parentDocUri = targetParentUri,
                sourceFile = sourceAudioFile,
                displayName = displayName,
                mimeType = mimeType,
            )
        }.getOrNull()
    }

    private fun findOrCreateSafSubdir(
        context: Context,
        treeUri: Uri,
        parentDocId: String,
        dirName: String,
    ): Uri? {
        findSafChildUri(context, treeUri, parentDocId, dirName)?.let { return it }
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
        return runCatching {
            DocumentsContract.createDocument(
                context.contentResolver,
                parentDocUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                dirName,
            )
        }.getOrNull()
    }

    private fun findSafChildUri(
        context: Context,
        treeUri: Uri,
        parentDocId: String,
        targetName: String,
    ): Uri? {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        )
        return runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                    if (name.equals(targetName, ignoreCase = true) && idIdx >= 0) {
                        val docId = cursor.getString(idIdx)
                        return@use DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    }
                }
                null
            }
        }.getOrNull()
    }

    private fun copyFileIntoSafParent(
        context: Context,
        parentDocUri: Uri,
        sourceFile: File,
        displayName: String,
        mimeType: String,
    ): String? {
        val createdUri = DocumentsContract.createDocument(
            context.contentResolver,
            parentDocUri,
            mimeType,
            displayName,
        ) ?: return null
        context.contentResolver.openOutputStream(createdUri)?.use { out ->
            sourceFile.inputStream().use { input ->
                input.copyTo(out, bufferSize = 32 * 1024)
            }
        } ?: return null
        return createdUri.toString()
    }

    fun copyToCustomSafDirectory(
        context: Context,
        treeUriString: String,
        sourceFile: File,
        displayName: String,
        mimeType: String,
    ): String? {
        return runCatching {
            val treeUri = Uri.parse(treeUriString)
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            copyFileIntoSafParent(context, parentDocUri, sourceFile, displayName, mimeType)
        }.getOrNull()
    }

    fun probeAudioDurationMs(file: File): Long {
        if (!file.exists() || file.length() <= 0L) return 0L
        val retriever = MediaMetadataRetriever()
        val detected = runCatching {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        }.getOrNull()
        runCatching { retriever.release() }
        if (detected != null && detected > 0L) return detected
        val info = parseWavHeader(file)
        val bytesPerSecond = (info.sampleRate * info.channels * (info.bitsPerSample / 8)).coerceAtLeast(1)
        return (info.dataSize * 1000L) / bytesPerSecond
    }

    fun getAudioDurationMs(
        file: File,
        pcmBytesLength: Long,
        header: WavHeaderInfo,
    ): Long {
        val retriever = MediaMetadataRetriever()
        val detected = runCatching {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        }.getOrNull()
        runCatching { retriever.release() }
        if (detected != null && detected > 0) return detected

        val bytesPerSecond = (header.sampleRate * header.channels * (header.bitsPerSample / 8))
            .coerceAtLeast(1)
        return (pcmBytesLength * 1000L) / bytesPerSecond
    }
}
