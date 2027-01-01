package com.backtune.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import com.backtune.R
import com.backtune.core.DispatcherProvider
import com.backtune.core.NetworkConstants
import com.backtune.data.AppSettingsManager
import com.backtune.data.DownloadSpeedMode
import com.backtune.data.db.DownloadDao
import com.backtune.data.model.DownloadEntity
import com.backtune.data.model.DownloadStatus
import com.backtune.extraction.AudioStreamInfo
import com.backtune.extraction.ExtractedMedia
import com.backtune.extraction.VideoStreamInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaDownloadManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: DownloadDao,
    private val dispatchers: DispatcherProvider,
    private val settingsManager: AppSettingsManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.io)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val gateMutex = Mutex()
    private val runningCount = MutableStateFlow(0)

    private val client = OkHttpClient.Builder()
        .dispatcher(
            Dispatcher().apply {
                maxRequests = 32
                maxRequestsPerHost = 16
            }
        )
        .connectionPool(ConnectionPool(12, 5, TimeUnit.MINUTES))
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    init {
        ensureChannel()
        sweepOrphanedDownloads()
    }

    private fun sweepOrphanedDownloads() {
        scope.launch {
            runCatching {
                if (activeJobs.isEmpty()) {
                    dao.markInterruptedAsFailed(context.getString(R.string.download_interrupted))
                }
                val activeIds = activeJobs.keys.toSet()
                context.cacheDir.listFiles()?.forEach { file ->
                    if (file.name.startsWith("dl_")) {
                        val belongsToActive = activeIds.any { id -> file.name.contains(id) }
                        if (!belongsToActive) file.delete()
                    }
                }
            }
        }
    }

    fun observeDownloads(): Flow<List<DownloadEntity>> = dao.observeAll()

    fun observeCompletedFormatsByUrl(): Flow<Map<String, Set<String>>> =
        dao.observeAll().map { list ->
            list.asSequence()
                .filter { it.status == DownloadStatus.COMPLETED }
                .groupBy({ it.sourceUrl }, { it.qualityLabel })
                .mapValues { (_, labels) -> labels.toSet() }
        }

    /** Waits for a queued download to end. True when the file is saved. */
    suspend fun awaitFinished(id: String): Boolean = dao.observeAll()
        .map { list -> list.firstOrNull { it.id == id }?.status }
        // The row is written by the download itself, so skip the moment before it exists.
        .dropWhile { it == null }
        .first { it == null || it == DownloadStatus.COMPLETED || it == DownloadStatus.FAILED } == DownloadStatus.COMPLETED

    /** Web links that already have a finished audio file. */
    suspend fun downloadedAudioUrls(): Set<String> = dao.getCompletedAudio().map { it.sourceUrl }.toSet()

    fun enqueueAudio(media: ExtractedMedia, stream: AudioStreamInfo): String {
        val id = UUID.randomUUID().toString()
        val label = DownloadLabels.audioLabel(stream)
        val entity = DownloadEntity(
            id = id,
            title = media.title,
            author = media.author,
            thumbnailUrl = media.thumbnailUrl,
            sourceUrl = media.sourceUrl,
            isVideo = false,
            qualityLabel = label,
            mimeType = stream.mimeType,
            status = DownloadStatus.QUEUED,
            totalBytes = stream.contentLengthBytes,
        )
        launchDownload(entity) {
            val ext = extensionForMime(stream.mimeType, isVideo = false)
            val tempFile = File(context.cacheDir, "dl_$id.$ext")
            try {
                downloadToFile(id, entity.title, stream.url, tempFile) { frac, downloaded, total ->
                    val pct = (frac * 100f).toInt().coerceIn(0, 100)
                    updateProgressThrottled(id, entity.title, pct, downloaded, total)
                }
                val savedUri = saveToStorage(
                    file = tempFile,
                    title = media.title,
                    mimeType = normalizeMime(stream.mimeType, isVideo = false),
                    ext = ext,
                    isVideo = false,
                )
                dao.markCompleted(id, DownloadStatus.COMPLETED, savedUri.toString())
                postFinishedNotification(id, entity.title, success = true)
            } finally {
                tempFile.delete()
            }
        }
        return id
    }

    fun enqueueVideo(
        media: ExtractedMedia,
        videoStream: VideoStreamInfo,
        companionAudio: AudioStreamInfo?,
    ): String {
        val id = UUID.randomUUID().toString()
        val label = DownloadLabels.videoLabel(videoStream)
        val entity = DownloadEntity(
            id = id,
            title = media.title,
            author = media.author,
            thumbnailUrl = media.thumbnailUrl,
            sourceUrl = media.sourceUrl,
            isVideo = true,
            qualityLabel = label,
            mimeType = "video/mp4",
            status = DownloadStatus.QUEUED,
            totalBytes = videoStream.contentLengthBytes,
        )
        launchDownload(entity) {
            val videoTemp = File(context.cacheDir, "dl_v_$id.mp4")
            val audioTemp = File(context.cacheDir, "dl_a_$id.m4a")
            val mergedTemp = File(context.cacheDir, "dl_out_$id.mp4")
            try {
                val needsMux = videoStream.isVideoOnly && companionAudio != null
                if (!needsMux) {
                    downloadToFile(id, entity.title, videoStream.url, videoTemp) { frac, downloaded, total ->
                        val pct = (frac * 100f).toInt().coerceIn(0, 100)
                        updateProgressThrottled(id, entity.title, pct, downloaded, total)
                    }
                    val savedUri = saveToStorage(
                        file = videoTemp,
                        title = media.title,
                        mimeType = "video/mp4",
                        ext = "mp4",
                        isVideo = true,
                    )
                    dao.markCompleted(id, DownloadStatus.COMPLETED, savedUri.toString())
                } else {
                    // Download video and audio legs concurrently for faster muxed downloads.
                    val videoFrac = AtomicLong(0L)
                    val audioFrac = AtomicLong(0L)
                    val videoBytes = AtomicLong(0L)
                    val audioBytes = AtomicLong(0L)
                    val videoTotal = AtomicLong(0L)
                    val audioTotal = AtomicLong(0L)
                    val lastReportMs = AtomicLong(0L)

                    suspend fun reportCombinedProgress() {
                        val now = System.currentTimeMillis()
                        val prev = lastReportMs.get()
                        if (now - prev >= 350L && lastReportMs.compareAndSet(prev, now)) {
                            val vf = videoFrac.get() / 10_000f
                            val af = audioFrac.get() / 10_000f
                            val pct = ((vf * 0.75f + af * 0.20f) * 100f).toInt().coerceIn(0, 95)
                            val dl = videoBytes.get() + audioBytes.get()
                            val tot = (videoTotal.get().coerceAtLeast(0L) + audioTotal.get().coerceAtLeast(0L))
                                .takeIf { it > 0 } ?: -1L
                            dao.updateProgress(id, DownloadStatus.DOWNLOADING, pct, dl, tot)
                            postProgressNotification(id, entity.title, pct, indeterminate = tot <= 0)
                        }
                    }

                    coroutineScope {
                        val videoJob = async(dispatchers.io) {
                            downloadToFile(id, entity.title, videoStream.url, videoTemp) { frac, dl, tot ->
                                videoFrac.set((frac * 10_000f).toLong().coerceIn(0L, 10_000L))
                                videoBytes.set(dl)
                                if (tot > 0) videoTotal.set(tot)
                                reportCombinedProgress()
                            }
                        }
                        val audioJob = async(dispatchers.io) {
                            downloadToFile(id, entity.title, companionAudio!!.url, audioTemp) { frac, dl, tot ->
                                audioFrac.set((frac * 10_000f).toLong().coerceIn(0L, 10_000L))
                                audioBytes.set(dl)
                                if (tot > 0) audioTotal.set(tot)
                                reportCombinedProgress()
                            }
                        }
                        awaitAll(videoJob, audioJob)
                    }

                    dao.updateProgress(id, DownloadStatus.MUXING, 96, 0L, -1L)
                    postProgressNotification(id, entity.title, 96, indeterminate = true)
                    MediaMuxerHelper.muxMp4(videoTemp, audioTemp, mergedTemp)
                    val savedUri = saveToStorage(
                        file = mergedTemp,
                        title = media.title,
                        mimeType = "video/mp4",
                        ext = "mp4",
                        isVideo = true,
                    )
                    dao.markCompleted(id, DownloadStatus.COMPLETED, savedUri.toString())
                }
                postFinishedNotification(id, entity.title, success = true)
            } finally {
                videoTemp.delete()
                audioTemp.delete()
                mergedTemp.delete()
            }
        }
        return id
    }

    fun cancel(id: String) {
        activeJobs.remove(id)?.cancel()
        scope.launch {
            dao.delete(id)
            notificationManager.cancel(id.hashCode())
        }
    }

    fun delete(entity: DownloadEntity) {
        activeJobs.remove(entity.id)?.cancel()
        scope.launch {
            entity.fileUri?.let { uriStr ->
                runCatching {
                    val uri = Uri.parse(uriStr)
                    if (DocumentsContract.isDocumentUri(context, uri)) {
                        DocumentsContract.deleteDocument(context.contentResolver, uri)
                    } else {
                        context.contentResolver.delete(uri, null, null)
                    }
                }
            }
            dao.delete(entity.id)
            notificationManager.cancel(entity.id.hashCode())
        }
    }

    private fun launchDownload(entity: DownloadEntity, block: suspend () -> Unit) {
        val job = scope.launch {
            dao.upsert(entity)
            var acquired = false
            try {
                // Event-driven concurrency gate reacting to both runningCount and settings updates.
                combine(runningCount, settingsManager.settings) { current, s ->
                    current < s.maxConcurrentDownloads
                }.first { it }
                gateMutex.withLock {
                    while (runningCount.value >= settingsManager.settings.value.maxConcurrentDownloads) {
                        delay(100L)
                    }
                    runningCount.value = runningCount.value + 1
                    acquired = true
                }
                ensureNetworkAllowed()
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                dao.markFailed(entity.id, DownloadStatus.FAILED, e.message ?: context.getString(R.string.download_failed))
                postFinishedNotification(entity.id, entity.title, success = false)
            } finally {
                if (acquired) {
                    gateMutex.withLock { runningCount.value = (runningCount.value - 1).coerceAtLeast(0) }
                }
                activeJobs.remove(entity.id)
            }
        }
        activeJobs[entity.id] = job
    }

    private fun ensureNetworkAllowed() {
        if (settingsManager.settings.value.wifiOnlyDownloads && !isOnUnmeteredOrWifi()) {
            throw IOException(context.getString(R.string.download_wifi_only_paused))
        }
    }

    private fun isOnUnmeteredOrWifi(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    private suspend fun updateProgressThrottled(
        id: String,
        title: String,
        pct: Int,
        downloaded: Long,
        total: Long,
    ) {
        dao.updateProgress(id, DownloadStatus.DOWNLOADING, pct, downloaded, total)
        postProgressNotification(id, title, pct, indeterminate = total <= 0)
    }

    private suspend fun downloadToFile(
        id: String,
        title: String,
        url: String,
        target: File,
        onProgress: suspend (fraction: Float, downloadedBytes: Long, totalBytes: Long) -> Unit,
    ) = withContext(dispatchers.io) {
        val probe = probeRangeSupport(url)
        if (probe != null && probe.supportsRange && probe.totalBytes > CHUNK_SIZE) {
            downloadChunkedParallel(
                url = url,
                target = target,
                totalBytes = probe.totalBytes,
                onProgress = onProgress,
            )
        } else {
            downloadSingleStream(
                url = url,
                target = target,
                onProgress = onProgress,
            )
        }
    }

    private data class RangeProbe(val supportsRange: Boolean, val totalBytes: Long)

    private fun probeRangeSupport(url: String): RangeProbe? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", NetworkConstants.DESKTOP_USER_AGENT)
            .header("Range", "bytes=0-0")
            .build()
        client.newCall(req).execute().use { resp ->
            if (resp.code == 206) {
                val contentRange = resp.header("Content-Range").orEmpty()
                val total = contentRange.substringAfter('/', "").toLongOrNull() ?: -1L
                RangeProbe(supportsRange = total > 0L, totalBytes = total)
            } else {
                RangeProbe(supportsRange = false, totalBytes = resp.body?.contentLength() ?: -1L)
            }
        }
    }.getOrNull()

    private suspend fun downloadChunkedParallel(
        url: String,
        target: File,
        totalBytes: Long,
        onProgress: suspend (Float, Long, Long) -> Unit,
    ) = coroutineScope {
        val isLargeFile = totalBytes >= LARGE_FILE_THRESHOLD_BYTES
        val chunkSize = if (isLargeFile) LARGE_CHUNK_SIZE else CHUNK_SIZE
        val maxWorkers = when (settingsManager.settings.value.downloadSpeedMode) {
            DownloadSpeedMode.SAFE -> 2
            DownloadSpeedMode.BALANCED -> if (isLargeFile) MAX_CONCURRENCY_LARGE else MAX_CONCURRENCY_SMALL
            DownloadSpeedMode.TURBO -> if (isLargeFile) 8 else 6
        }
        val chunkCount = ((totalBytes + chunkSize - 1) / chunkSize).toInt()
        val concurrencyController = AdaptiveConcurrencyController(
            minConcurrency = 1,
            maxConcurrency = maxWorkers,
            initialConcurrency = minOf(4, maxWorkers),
        )
        val nextChunk = AtomicInteger(0)
        val downloaded = AtomicLong(0L)
        val lastReportMs = AtomicLong(0L)

        RandomAccessFile(target, "rw").use { raf ->
            raf.setLength(totalBytes)
            val channel = raf.channel
            val workers = (0 until minOf(maxWorkers, chunkCount)).map { workerId ->
                async(dispatchers.io) {
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        while (concurrencyController.currentLimit() <= workerId) {
                            if (nextChunk.get() >= chunkCount) return@async
                            delay(150L)
                        }
                        val idx = nextChunk.getAndIncrement()
                        if (idx >= chunkCount) break
                        val start = idx.toLong() * chunkSize
                        val end = minOf(start + chunkSize - 1, totalBytes - 1)
                        downloadChunkWithRetry(
                            url = url,
                            idx = idx,
                            start = start,
                            end = end,
                            totalBytes = totalBytes,
                            channel = channel,
                            buf = buf,
                            downloaded = downloaded,
                            lastReportMs = lastReportMs,
                            concurrencyController = concurrencyController,
                            onProgress = onProgress,
                        )
                    }
                }
            }
            workers.awaitAll()
        }
        onProgress(1.0f, totalBytes, totalBytes)
    }

    private suspend fun downloadChunkWithRetry(
        url: String,
        idx: Int,
        start: Long,
        end: Long,
        totalBytes: Long,
        channel: java.nio.channels.FileChannel,
        buf: ByteArray,
        downloaded: AtomicLong,
        lastReportMs: AtomicLong,
        concurrencyController: AdaptiveConcurrencyController,
        onProgress: suspend (Float, Long, Long) -> Unit,
    ) {
        var attempt = 0
        var chunkBytesWritten = 0L
        while (true) {
            try {
                ensureNetworkAllowed()
                val resumeStart = start + chunkBytesWritten
                if (resumeStart > end) return
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", NetworkConstants.DESKTOP_USER_AGENT)
                    .header("Range", "bytes=$resumeStart-$end")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.code == 429 || resp.code == 503) {
                        throw IOException("Throttled HTTP ${resp.code} on chunk $idx")
                    }
                    if (!resp.isSuccessful && resp.code != 206) {
                        throw IOException("HTTP ${resp.code} on chunk $idx")
                    }
                    val stream = resp.body?.byteStream() ?: throw IOException("Empty chunk body")
                    var offset = resumeStart
                    while (true) {
                        val read = stream.read(buf)
                        if (read == -1) break
                        val bb = ByteBuffer.wrap(buf, 0, read)
                        while (bb.hasRemaining()) {
                            offset += channel.write(bb, offset)
                        }
                        chunkBytesWritten += read
                        val totalDone = downloaded.addAndGet(read.toLong())
                        val now = System.currentTimeMillis()
                        val prev = lastReportMs.get()
                        if (now - prev >= 350L && lastReportMs.compareAndSet(prev, now)) {
                            ensureNetworkAllowed()
                            val frac = (totalDone.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                            onProgress(frac, totalDone, totalBytes)
                        }
                    }
                }
                concurrencyController.onChunkSuccess()
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Do not retry if user explicitly lost Wi-Fi under Wi-Fi-only policy.
                if (settingsManager.settings.value.wifiOnlyDownloads && !isOnUnmeteredOrWifi()) {
                    throw e
                }
                concurrencyController.onChunkFailure()
                attempt++
                if (attempt >= MAX_CHUNK_RETRIES) throw e
                delay(RETRY_BASE_DELAY_MS * attempt)
            }
        }
    }

    private suspend fun downloadSingleStream(
        url: String,
        target: File,
        onProgress: suspend (Float, Long, Long) -> Unit,
    ) {
        ensureNetworkAllowed()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", NetworkConstants.DESKTOP_USER_AGENT)
            .build()
        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            val body = resp.body ?: throw IOException("Empty response body")
            val total = body.contentLength()
            var downloaded = 0L
            var lastReportMs = 0L

            body.byteStream().use { input ->
                FileOutputStream(target).use { output ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read == -1) break
                        output.write(buf, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastReportMs >= 400L) {
                            lastReportMs = now
                            ensureNetworkAllowed()
                            val frac = if (total > 0) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                            onProgress(frac, downloaded, total)
                        }
                    }
                }
            }
        }
    }

    private fun saveToStorage(
        file: File,
        title: String,
        mimeType: String,
        ext: String,
        isVideo: Boolean,
    ): Uri {
        val safeTitle = title.replace(Regex("""[\\/:*?"<>|]"""), "_").take(80)
            .ifBlank { "BackTune_${System.currentTimeMillis()}" }
        val fileName = "$safeTitle.$ext"

        settingsManager.settings.value.customDownloadTreeUri?.let { treeUriStr ->
            val customUri = runCatching {
                val treeUri = Uri.parse(treeUriStr)
                val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(
                    treeUri,
                    DocumentsContract.getTreeDocumentId(treeUri),
                )
                val docUri = DocumentsContract.createDocument(
                    context.contentResolver,
                    parentDocUri,
                    mimeType,
                    fileName,
                ) ?: error("Could not create document in custom folder")
                context.contentResolver.openOutputStream(docUri)?.use { out ->
                    FileInputStream(file).use { input -> input.copyTo(out) }
                } ?: error("Could not open custom folder output stream")
                docUri
            }.getOrNull()
            if (customUri != null) return customUri
        }

        val collection = if (isVideo) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val relPath = if (isVideo) "${Environment.DIRECTORY_MOVIES}/BackTune" else "${Environment.DIRECTORY_MUSIC}/BackTune"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(collection, values)
            ?: throw IOException("Could not create MediaStore entry")
        context.contentResolver.openOutputStream(uri)?.use { out ->
            FileInputStream(file).use { input -> input.copyTo(out) }
        } ?: throw IOException("Could not open MediaStore output stream")
        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        context.contentResolver.update(uri, values, null, null)
        return uri
    }

    private fun extensionForMime(mime: String, isVideo: Boolean): String = when {
        isVideo -> "mp4"
        mime.contains("webm", ignoreCase = true) || mime.contains("opus", ignoreCase = true) -> "webm"
        else -> "m4a"
    }

    private fun normalizeMime(mime: String, isVideo: Boolean): String = when {
        isVideo -> "video/mp4"
        mime.contains("webm", ignoreCase = true) -> "audio/webm"
        else -> "audio/mp4"
    }

    private fun ensureChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.downloads_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        )
        notificationManager.createNotificationChannel(channel)
    }

    private fun postProgressNotification(id: String, title: String, percent: Int, indeterminate: Boolean) {
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(if (indeterminate) context.getString(R.string.download_processing) else "$percent%")
            .setProgress(100, percent, indeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        runCatching { notificationManager.notify(id.hashCode(), notification) }
    }

    private fun postFinishedNotification(id: String, title: String, success: Boolean) {
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(
                if (success) android.R.drawable.stat_sys_download_done
                else android.R.drawable.stat_notify_error
            )
            .setContentTitle(title)
            .setContentText(context.getString(if (success) R.string.download_complete else R.string.download_failed))
            .setAutoCancel(true)
            .build()
        runCatching { notificationManager.notify(id.hashCode(), notification) }
    }

    private companion object {
        const val CHANNEL_ID = "backtune_downloads"
        const val CHUNK_SIZE = 512L * 1024L
        const val LARGE_CHUNK_SIZE = 1024L * 1024L
        const val LARGE_FILE_THRESHOLD_BYTES = 15L * 1024L * 1024L
        const val MAX_CONCURRENCY_SMALL = 4
        const val MAX_CONCURRENCY_LARGE = 6
        const val MAX_CHUNK_RETRIES = 3
        const val RETRY_BASE_DELAY_MS = 400L
    }
}
