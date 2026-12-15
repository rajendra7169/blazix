package com.blazify.video.core.download

import com.blazify.video.core.VideoId
import com.blazify.video.core.browse.Item
import com.blazify.video.core.net.Diagnostics
import com.blazify.video.core.net.Http
import com.blazify.video.core.service.Resolution
import com.blazify.video.core.service.streams
import com.blazify.video.core.settings.Kept
import com.blazify.video.core.video.FormatChoice
import com.blazify.video.core.video.Image
import com.blazify.video.core.video.PlaybackWish
import com.blazify.video.core.video.Stream
import com.blazify.video.core.video.StreamKind
import com.blazify.video.core.video.StreamLink
import com.blazify.video.core.video.chooseFormats
import com.blazify.video.core.video.qualitiesFor
import com.blazify.video.core.video.quality
import com.russhwolf.settings.Settings
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlin.concurrent.Volatile
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.time.TimeSource
import com.blazify.video.core.video.allQualitiesFor
import com.blazify.video.core.video.anySize
import com.blazify.video.core.browse.CaptionService
import com.blazify.video.core.browse.CaptionLine
import com.blazify.video.core.video.CaptionTrack
import com.blazify.video.core.net.EngineJson
import kotlinx.io.readByteArray

enum class DownloadState { Queued, Downloading, Paused, Done, Failed }

/**
 * What plays next after [id] with no connection to find related videos: the other downloaded videos, finished and not
 * short ones, newest first as the Offline list has them, the ones after [id] in that list first and then from its top,
 * so Up next and autoplay go on from what is on the device.
 */
fun offlineUpNext(items: List<DownloadItem>, id: String): List<Item.Video> {
    val list = items.filter { it.isDone && !it.isShort && !it.audioOnly }.sortedByDescending { it.at }
    val at = list.indexOfFirst { it.id == id }
    val ordered = if (at < 0) list else list.drop(at + 1) + list.take(at)
    return ordered.mapNotNull { it.toItem() }
}

/** A video downloaded, or being downloaded, to watch without a connection. */
@Serializable
data class DownloadItem(
    val id: String,
    val title: String,
    val channelName: String? = null,
    val picture: String? = null,
    val lengthSeconds: Long = 0,
    val isShort: Boolean = false,
    /** The tallest picture asked for; 0 is the best this device plays. */
    val maxHeight: Int = 0,
    val audioOnly: Boolean = false,
    val state: DownloadState = DownloadState.Queued,
    val bytesDone: Long = 0,
    val bytesTotal: Long = 0,
    /** How sharp the downloaded picture is, by its shorter side, once known. */
    val height: Int = 0,
    val videoFile: String? = null,
    val audioFile: String? = null,
    /** Why it stopped, in words for the person. */
    val problem: String? = null,
    val at: Long = 0,
    /** Picked by Offline picks rather than asked for, so it can be let go once watched. */
    val picked: Boolean = false,
    val channelId: String? = null,
    /** The channel's small round picture, for the cards offline as online. */
    val channelPicture: String? = null,
    /** The video's picture and its channel's, kept beside the files so they show with no connection. */
    val pictureFile: String? = null,
    val channelPictureFile: String? = null,
    /**
     * Made by the platform its own way, as the iPhone keeps a picture taller than its files go as one stream
     * package: the downloader keeps it in the list and leaves the fetching to the platform.
     */
    val own: Boolean = false,
) {
    /** From 0 to 1, or 0 while the size isn't known. */
    val progress: Float get() = if (bytesTotal > 0) (bytesDone.toFloat() / bytesTotal).coerceIn(0f, 1f) else 0f

    val isDone: Boolean get() = state == DownloadState.Done

    /** Under way, or waiting its turn to be. */
    val isRunning: Boolean get() = state == DownloadState.Queued || state == DownloadState.Downloading

    /** As an item for the lists that show feeds. */
    fun toItem(): Item.Video? = VideoId.of(id)?.let { videoId ->
        Item.Video(
            id = videoId, title = title, channelName = channelName, channelId = channelId,
            lengthSeconds = lengthSeconds.takeIf { it > 0 }, viewsText = null, publishedText = null,
            thumbnails = listOfNotNull((pictureFile?.let { "file://$it" } ?: picture)?.let { Image(it, null, null) }), isLive = false, isShort = isShort,
            badges = emptyList(), channelPicture = channelPictureFile?.let { "file://$it" } ?: channelPicture,
        )
    }
}

/** The files a downloaded video plays from: separate video and audio, or audio alone. */
data class LocalMedia(val videoFile: String?, val audioFile: String)

/**
 * Fetches a stream's file the platform's own way, as the iPhone does in a background session that carries
 * on when the app is left. The downloader still finds the video, chooses its streams and keeps the list;
 * it hands each file over here and waits.
 */
interface StreamFetcher {
    /**
     * Fetches [url] from byte [from] to its end, [size] bytes in all (0 when not known), onto the end of
     * [file], which holds [from] bytes already. Calls [moved] with the bytes fetched for [file] so far as
     * they come, then [done] once: true when the file is whole, false when the link stopped working, so the
     * video is found again; or with a problem, in a few words, when it failed.
     */
    fun fetch(id: String, url: String, userAgent: String, file: String, from: Long, size: Long, moved: (Long) -> Unit, done: (Boolean, String?) -> Unit)

    /** Stops what is being fetched for the download [id], as when it is paused or removed; [fetch]'s done isn't called. */
    fun stop(id: String)
}

/**
 * Downloads videos and short videos into the app's own folder, to watch with
 * no connection, inside the app only. One at a time, in the order asked; each
 * file comes in bounded pieces, so a download picks up where it stopped after
 * a pause, a lost connection or a restart. Links that expired are found again.
 */
/** One way a video can be downloaded: a picture [height], or the sound alone, and how big it is. */
data class DownloadChoice(val height: Int, val audioOnly: Boolean, val bytes: Long?)

class Downloads internal constructor(
    settings: Settings,
    private val folder: String,
    private val http: Http,
    private val resolve: suspend (id: String, wish: PlaybackWish, audioOnly: Boolean) -> Resolution?,
    private val wish: () -> PlaybackWish,
    private val now: () -> Long,
    private val captions: CaptionService? = null,
) {
    private val kept = Kept(settings, KEY, ListSerializer(DownloadItem.serializer())) { emptyList() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val live = MutableStateFlow<Map<String, Long>>(emptyMap())

    /** Offline picks the person deleted, or that were let go, newest last: never picked again. */
    private val dropped = Kept(settings, DROPPED_KEY, ListSerializer(String.serializer())) { emptyList() }

    // The download under way and its id, set in that order, so whoever finds the id finds its job too.
    @Volatile private var working: Job? = null
    @Volatile private var workingOn: String? = null

    /** Everything downloaded or on its way, newest first. */
    val items: StateFlow<List<DownloadItem>> = kept.flow

    /** Bytes so far for the download under way, more often than [items] changes. */
    val progress: StateFlow<Map<String, Long>> = live.asStateFlow()

    val current: List<DownloadItem> get() = kept.value

    init {
        SystemFileSystem.createDirectories(Path(folder))
        // A download cut off by the app closing carries on. Files are looked for in the folder as it is now: the
        // iPhone moves an app's folder when the app is updated, and paths kept from before would point nowhere.
        kept.change { list ->
            list.map { item ->
                val moved = item.copy(
                    videoFile = item.videoFile?.let(::inFolder),
                    audioFile = item.audioFile?.let(::inFolder),
                    pictureFile = item.pictureFile?.let(::inFolder),
                    channelPictureFile = item.channelPictureFile?.let(::inFolder),
                )
                if (moved.state == DownloadState.Downloading) moved.copy(state = DownloadState.Queued) else moved
            }
        }
        scope.launch { work() }
        scope.launch { sweep() }
    }

    /** Asks for [video] to be downloaded no taller than [maxHeight] (0 for the best), or its sound alone. */
    fun add(video: Item.Video, maxHeight: Int, audioOnly: Boolean) {
        add(video.id.value, video.title, video.channelName, video.thumbnails.firstOrNull()?.url, video.lengthSeconds ?: 0, video.isShort, maxHeight, audioOnly)
        describeChannel(video.id.value, video.channelId, video.channelPicture)
    }

    /** Fills in the channel of the download [id] where it isn't known yet, as for downloads made before it was kept. */
    fun describeChannel(id: String, channelId: String?, picture: String?) {
        if (channelId == null && picture == null) return
        val item = current.firstOrNull { it.id == id } ?: return
        if (item.channelPicture != null && item.channelId != null) return
        edit(id) { it.copy(channelId = it.channelId ?: channelId, channelPicture = it.channelPicture ?: picture) }
    }

    /** The same, from what is known about a video without its item, as for a short video. */
    fun add(id: String, title: String, channelName: String?, picture: String?, lengthSeconds: Long, isShort: Boolean, maxHeight: Int, audioOnly: Boolean) {
        val existing = current.firstOrNull { it.id == id }
        // Asked for by the person, a picked video becomes theirs to keep.
        if (existing?.picked == true) edit(id) { it.copy(picked = false) }
        if (existing != null && existing.state != DownloadState.Failed) return resume(id)
        val item = DownloadItem(id, title, channelName, picture, lengthSeconds, isShort, maxHeight, audioOnly, at = now())
        kept.change { list -> listOf(item) + list.filter { it.id != id } }
        wake.trySend(Unit)
    }

    /** Downloads [video] for Offline picks, no taller than [maxHeight], unless it is already here or was taken out before. */
    fun addPick(video: Item.Video, maxHeight: Int) {
        if (current.any { it.id == video.id.value } || video.id.value in dropped.value) return
        val item = DownloadItem(
            video.id.value, video.title, video.channelName, video.thumbnails.firstOrNull()?.url, video.lengthSeconds ?: 0,
            video.isShort, maxHeight, audioOnly = false, at = now(), picked = true,
            channelId = video.channelId, channelPicture = video.channelPicture,
        )
        kept.change { list -> if (list.any { it.id == item.id }) list else list + item }
        wake.trySend(Unit)
    }

    /** The downloads Offline picks made. */
    val picks: List<DownloadItem> get() = current.filter { it.picked }

    /** The videos Offline picks made, counted apart from the Shorts. */
    val videoPicks: List<DownloadItem> get() = picks.filter { !it.isShort }

    /** The Shorts Offline picks made. */
    val shortPicks: List<DownloadItem> get() = picks.filter { it.isShort }

    /**
     * Whether a download may fetch now, such as Offline picks only on Wi-Fi; one that may not waits,
     * keeping what it has, until [nudge] is called when that changes.
     */
    var mayFetch: (DownloadItem) -> Boolean = { true }

    /** Set by a platform that fetches files its own way; while null, files are fetched here, piece by piece. */
    var fetcher: StreamFetcher? = null

    /**
     * Keeps [video] in the list as a download the platform makes its own way, [height] tall and about
     * [bytesTotal] bytes, as the iPhone fetches a picture taller than its files go as one stream package.
     * The platform says how it goes with [ownStarted], [ownMoved], [ownDone] and [ownFailed]; pause, resume
     * and remove change its state here as for any download, for the platform to follow.
     */
    fun addOwn(video: Item.Video, height: Int, bytesTotal: Long) {
        val id = video.id.value
        val item = DownloadItem(
            id, video.title, video.channelName, video.thumbnails.firstOrNull()?.url, video.lengthSeconds ?: 0, video.isShort,
            maxHeight = height, state = DownloadState.Downloading, bytesTotal = bytesTotal, height = height, at = now(),
            channelId = video.channelId, channelPicture = video.channelPicture, own = true,
        )
        kept.change { list -> listOf(item) + list.filter { it.id != id } }
    }

    /** The platform (re)started fetching its own download [id]. */
    fun ownStarted(id: String) {
        edit(id) { if (it.own) it.copy(state = DownloadState.Downloading, problem = null) else it }
    }

    /** How far the platform's own download [id] has got, in bytes. */
    fun ownMoved(id: String, bytes: Long) {
        live.update { it + (id to bytes) }
    }

    /** The platform's own download [id] is whole, kept at [file]. */
    fun ownDone(id: String, file: String, bytes: Long) {
        edit(id) {
            it.copy(state = DownloadState.Done, videoFile = file, audioFile = file, bytesDone = bytes, bytesTotal = maxOf(it.bytesTotal, bytes), problem = null)
        }
        live.update { it - id }
        scope.launch {
            keepPictures(id)
            keepCaptions(id)
        }
    }

    /** The platform's own download [id] stopped, for [why], noted for the problem report. */
    fun ownFailed(id: String, why: String) {
        live.update { it - id }
        fail(id, "The download stopped. Try again.", why)
    }

    /** Looks again for downloads to carry on, as when the phone joins Wi-Fi. */
    fun nudge() {
        wake.trySend(Unit)
    }

    /** Stops [id] where it is, keeping what it has, until it is resumed; one waiting its turn waits. */
    fun pause(id: String) {
        edit(id) { if (it.isRunning) it.copy(state = DownloadState.Paused) else it }
        if (workingOn == id) working?.cancel()
    }

    /** Carries on [id] from where it stopped, or tries again one that failed. */
    fun resume(id: String) {
        edit(id) { if (it.state == DownloadState.Paused || it.state == DownloadState.Failed) it.copy(state = DownloadState.Queued, problem = null) else it }
        wake.trySend(Unit)
    }

    /** Pauses every download under way or waiting, keeping what each has. */
    fun pauseAll() {
        kept.change { list -> list.map { if (it.isRunning) it.copy(state = DownloadState.Paused) else it } }
        working?.cancel()
    }

    /** Carries on every paused download, and tries again the ones that failed. */
    fun resumeAll() {
        kept.change { list ->
            list.map { if (it.state == DownloadState.Paused || it.state == DownloadState.Failed) it.copy(state = DownloadState.Queued, problem = null) else it }
        }
        wake.trySend(Unit)
    }

    /**
     * Takes [id] out of the list at once, done or not, and deletes its files, partial ones too, once it has
     * stopped writing. A pick taken out is never picked again.
     */
    fun remove(id: String) {
        val item = current.firstOrNull { it.id == id }
        kept.change { list -> list.filter { it.id != id } }
        live.update { it - id }
        if (item?.picked == true) dropped.change { (it - id + id).takeLast(DROPPED_KEPT) }
        afterStopping(id) { if (current.none { it.id == id }) deleteFiles(id) }
    }

    /** The picks taken out, which Offline picks leaves out from then on. */
    val droppedPicks: Set<String> get() = dropped.value.toSet()

    /**
     * Fetches the picks not downloaded yet no taller than [maxHeight] from now on, as when the person changes
     * the quality of Offline picks: what each fetched so far, at the old quality, is deleted and it starts
     * again. Picks already downloaded stay as they are.
     */
    fun retargetPicks(maxHeight: Int) {
        val changing = current.filter { it.picked && !it.isDone && !it.own && it.maxHeight != maxHeight }
        if (changing.isEmpty()) return
        val ids = changing.mapTo(HashSet()) { it.id }
        // Held still while their files go, then on their way again unless the person paused them.
        val going = changing.filter { it.isRunning }.mapTo(HashSet()) { it.id }
        kept.change { list ->
            list.map { item ->
                if (item.id !in ids || item.isDone) return@map item
                item.copy(
                    maxHeight = maxHeight, height = 0, bytesDone = 0, bytesTotal = 0,
                    state = if (item.id in going) DownloadState.Paused else item.state,
                )
            }
        }
        live.update { it - ids }
        Diagnostics.info("downloads", "${ids.size} picks to fetch at ${maxHeight}p from now on")
        afterStopping(workingOn?.takeIf { it in ids }) {
            ids.forEach(::deleteFiles)
            kept.change { list -> list.map { if (it.id in going && it.state == DownloadState.Paused) it.copy(state = DownloadState.Queued) else it } }
            wake.trySend(Unit)
        }
    }

    /** Runs [then] at once, or when [id] is the download under way, once it has been stopped and has stopped writing. */
    private fun afterStopping(id: String?, then: () -> Unit) {
        val running = if (id != null && workingOn == id) working else null
        if (running == null) return then()
        running.cancel()
        scope.launch {
            running.join()
            then()
        }
    }

    fun state(id: String): DownloadItem? = current.firstOrNull { it.id == id }

    /** The files to play [id] from, when it is downloaded and they are all there. */
    fun local(id: String): LocalMedia? {
        val item = current.firstOrNull { it.id == id && it.isDone } ?: return null
        val audio = item.audioFile?.takeIf(::exists) ?: return null
        val video = item.videoFile
        if (video != null && !exists(video)) return null
        return LocalMedia(video, audio)
    }

    /** How much room downloads take, in bytes. */
    val totalBytes: Long get() = current.sumOf { it.bytesDone }

    /** Calls [onChange] now and after every change, until the returned handle is closed. For the iPhone app. */
    fun watch(onChange: (List<DownloadItem>) -> Unit): AutoCloseable = kept.watch(onChange)

    /** Calls [onChange] with the bytes so far whenever a download moves, until the returned handle is closed. For the iPhone app. */
    fun watchProgress(onChange: (Map<String, Long>) -> Unit): AutoCloseable {
        val job = scope.launch { live.collect { onChange(it) } }
        return AutoCloseable { job.cancel() }
    }

    private suspend fun work() {
        while (true) {
            // The person's own downloads go first, then picked ones, each as soon as it may fetch.
            val next = current.lastOrNull { it.state == DownloadState.Queued && !it.own && !it.picked && mayFetch(it) }
                ?: current.lastOrNull { it.state == DownloadState.Queued && !it.own && mayFetch(it) }
            if (next == null) {
                wake.receive()
                continue
            }
            val job = scope.launch(start = CoroutineStart.LAZY) { download(next.id) }
            working = job
            workingOn = next.id
            job.start()
            job.join()
            workingOn = null
        }
    }

    private suspend fun download(id: String) {
        val began = TimeSource.Monotonic.markNow()
        // Only one still waiting its turn starts: it may have been paused or deleted since it was chosen.
        edit(id) { if (it.state == DownloadState.Queued) it.copy(state = DownloadState.Downloading, problem = null) else it }
        val item = current.firstOrNull { it.id == id && it.state == DownloadState.Downloading } ?: return
        var files = emptyList<String>()
        try {
            var choice = find(item) ?: return fail(item.id, "This video can't be downloaded right now.")
            var streams = streamsOf(choice.choice)
            val total = streams.sumOf { it.sizeBytes ?: 0 }
            edit(item.id) {
                it.copy(
                    bytesTotal = total,
                    height = choice.choice.quality ?: 0,
                    lengthSeconds = it.lengthSeconds.takeIf { s -> s > 0 } ?: choice.info.lengthSeconds,
                    title = it.title.ifEmpty { choice.info.title },
                    channelName = it.channelName ?: choice.info.channelName,
                )
            }
            files = streams.map { fileFor(item.id, it) }
            var retried = false
            var index = 0
            while (index < streams.size) {
                // Handed to the platform's fetcher, every file goes at once, so all of their pieces are under way
                // even while the app is away; fetched here, one after the other.
                val finished = if (fetcher != null) {
                    fetchAll(item.id, streams, files, choice.userAgent).also { whole -> if (whole) index = streams.size }
                } else {
                    fetch(item.id, streams[index], files[index], streams, files, choice.userAgent).also { whole -> if (whole) index++ }
                }
                if (finished) {
                    continue
                } else if (!retried) {
                    // The links expired: find the video again and carry on from where the files end.
                    retried = true
                    choice = find(item) ?: return fail(item.id, "This video can't be downloaded right now.")
                    streams = streamsOf(choice.choice)
                } else {
                    return fail(item.id, "The download stopped. Try again.", "its links stopped answering partway, through ${choice.door.key}")
                }
            }
            val audioIndex = streams.indexOfFirst { it.kind == StreamKind.AUDIO }.takeIf { it >= 0 } ?: 0
            val videoFile = files.filterIndexed { i, _ -> i != audioIndex }.firstOrNull()
            edit(item.id) {
                it.copy(state = DownloadState.Done, videoFile = videoFile, audioFile = files[audioIndex], bytesDone = it.bytesTotal.takeIf { t -> t > 0 } ?: it.bytesDone)
            }
            live.update { it - item.id }
            deleteLeftovers(item.id, files)
            Diagnostics.info("downloads", "${item.id} done, ${(total shr 20)} MB in ${began.elapsedNow().inWholeSeconds} s through ${choice.door.key}")
            keepPictures(item.id)
            keepCaptions(item.id)
        } catch (e: CancellationException) {
            // Paused; what is on disk stays for picking up later, and the list says how far it got.
            val here = files.sumOf(::sizeOf)
            if (here > 0) edit(item.id) { it.copy(bytesDone = here) }
            throw e
        } catch (e: WaitingToFetch) {
            edit(item.id) { if (it.state == DownloadState.Downloading) it.copy(state = DownloadState.Queued) else it }
            live.update { it - item.id }
        } catch (e: Exception) {
            // Stopped by a pause or a delete, the failure is only the stopping's.
            currentCoroutineContext().ensureActive()
            fail(item.id, "The download stopped. Try again.", "${e::class.simpleName}: ${e.message?.take(120)}")
        }
    }

    /**
     * Keeps the pictures of the download [id], the video's and its channel's, beside its files, so its card
     * shows them with no connection; a picture that can't be fetched now is tried again another time.
     */
    suspend fun keepPictures(id: String) {
        val item = current.firstOrNull { it.id == id && it.isDone } ?: return
        suspend fun save(url: String?, name: String): String? {
            if (url == null) return null
            val file = "$folder/$id.$name.jpg"
            if (exists(file)) return file
            val answer = try {
                http.client.get(url)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return null
            }
            if (!answer.status.isSuccess()) return null
            val bytes = answer.bodyAsBytes().takeIf { it.isNotEmpty() } ?: return null
            SystemFileSystem.sink(Path(file)).buffered().use { it.write(bytes) }
            return file
        }
        val picture = item.pictureFile?.takeIf(::exists) ?: save(item.picture ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg", "picture")
        val channel = item.channelPictureFile?.takeIf(::exists) ?: save(item.channelPicture, "channel")
        if (picture != item.pictureFile || channel != item.channelPictureFile) edit(id) { it.copy(pictureFile = picture, channelPictureFile = channel) }
    }

    /**
     * Keeps the captions of the download [id] beside its files, so they show with no connection: its written
     * tracks, up to three, and the speech recognition one. Kept once; a video with none keeps nothing.
     */
    suspend fun keepCaptions(id: String) {
        val service = captions ?: return
        val file = captionsFile(id)
        if (exists(file)) return
        val tracks = try {
            service.tracks(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return
        }
        val chosen = tracks.filter { !it.isAutoGenerated }.take(KEPT_WRITTEN) + tracks.filter { it.isAutoGenerated }.take(1)
        val kept = chosen.mapNotNull { track -> service.lines(track)?.takeIf { it.isNotEmpty() }?.let { KeptCaptions(track.languageCode, track.name, track.isAutoGenerated, it) } }
        if (kept.isEmpty()) return
        SystemFileSystem.sink(Path(file)).buffered().use { it.write(EngineJson.encodeToString(ListSerializer(KeptCaptions.serializer()), kept).encodeToByteArray()) }
        Diagnostics.info("downloads", "$id: ${kept.size} caption tracks kept with it")
    }

    /** The captions kept with the download [id]; empty when there are none. */
    fun keptCaptions(id: String): List<KeptCaptions> {
        val file = captionsFile(id)
        if (!exists(file)) return emptyList()
        return runCatching {
            EngineJson.decodeFromString(ListSerializer(KeptCaptions.serializer()), SystemFileSystem.source(Path(file)).buffered().use { it.readByteArray() }.decodeToString())
        }.getOrDefault(emptyList())
    }

    /** The kept tracks of the download [id] as tracks for the captions menu, for when there is no connection. */
    fun keptCaptionTracks(id: String): List<CaptionTrack> =
        keptCaptions(id).map { CaptionTrack(it.languageCode, it.name, it.isAutoGenerated, isTranslatable = false, url = "") }

    /**
     * The kept lines of the download [id] for [language], chosen as the online captions are: one a person
     * wrote in it, else speech recognition in it, else the first written; null when nothing was kept.
     */
    fun keptLinesFor(id: String, language: String): List<CaptionLine>? {
        val kept = keptCaptions(id)
        return (
            kept.firstOrNull { it.languageCode.startsWith(language) && !it.isAutoGenerated }
                ?: kept.firstOrNull { it.languageCode.startsWith(language) }
                ?: kept.firstOrNull { !it.isAutoGenerated }
                ?: kept.firstOrNull()
            )?.lines
    }

    private fun captionsFile(id: String) = "$folder/$id.captions.json"

    /** Keeps the pictures of the downloads that don't have them yet, as ones made before pictures were kept. */
    suspend fun keepAllPictures() {
        current.filter { it.isDone && (it.pictureFile == null || (it.channelPicture != null && it.channelPictureFile == null)) }.forEach { keepPictures(it.id) }
        // Their captions too, for downloads made before captions were kept.
        current.filter { it.isDone && !it.audioOnly && !exists(captionsFile(it.id)) }.take(CAPTIONS_CAUGHT_UP).forEach { keepCaptions(it.id) }
    }

    /** Stops a download that may not fetch now, to carry on later from where it is. */
    private class WaitingToFetch : Exception()

    /**
     * What [id] can be downloaded as on this device: each picture height it really comes in,
     * tallest first, then the sound alone, with each one's size when the service says it.
     * Null when the video can't be found right now.
     */
    suspend fun choices(id: String): List<DownloadChoice>? {
        val base = wish()
        val playable = resolve(id, base, false) as? Resolution.Playable ?: return null
        val streams = playable.info.streams
        fun sizeOf(choice: FormatChoice): Long? = choice.streams().sumOf { it.sizeBytes ?: 0 }.takeIf { it > 0 }
        // Every quality the codecs can open, as the player's menu offers them, the tallest ones too.
        val pictures = allQualitiesFor(streams, base).mapNotNull { height ->
            chooseFormats(streams, base.anySize().copy(maxHeight = height))?.let { DownloadChoice(height, false, sizeOf(it)) }
        }
        val sound = chooseFormats(streams, base, audioOnly = true)?.let { DownloadChoice(0, true, sizeOf(it)) }
        return pictures + listOfNotNull(sound)
    }

    private suspend fun find(item: DownloadItem): Resolution.Playable? {
        val asked = wish().let { if (item.maxHeight > 0) it.anySize().copy(maxHeight = item.maxHeight) else it }
        return resolve(item.id, asked, item.audioOnly) as? Resolution.Playable
    }

    /** Downloads the rest of [stream] into [file], piece by piece. False when its link stopped working. */
    private suspend fun fetch(id: String, stream: Stream, file: String, all: List<Stream>, files: List<String>, userAgent: String): Boolean {
        val url = (stream.link as? StreamLink.Plain)?.url ?: return false
        val size = stream.sizeBytes
        var at = sizeOf(file)
        if (size != null && at >= size) return true
        fetcher?.let { return fetchThrough(it, id, url, userAgent, file, at, size, all, files) }
        while (size == null || at < size) {
            // A download that may not fetch now, such as a picked one off Wi-Fi, waits with what it has.
            current.firstOrNull { it.id == id }?.let { item -> if (!mayFetch(item)) throw WaitingToFetch() }
            val end = size?.let { minOf(at + PIECE_BYTES, it) - 1 }
            val response = http.client.get(url) {
                header(HttpHeaders.UserAgent, userAgent)
                header(HttpHeaders.Range, "bytes=$at-${end ?: ""}")
            }
            if (response.status == HttpStatusCode.Forbidden || response.status == HttpStatusCode.Gone) return false
            if (!response.status.isSuccess()) throw IllegalStateException("HTTP ${response.status.value}")
            val bytes = response.bodyAsBytes()
            if (bytes.isEmpty()) break
            SystemFileSystem.sink(Path(file), append = true).buffered().use { it.write(bytes) }
            at += bytes.size
            val done = all.indices.sumOf { i -> if (files[i] == file) at else sizeOf(files[i]) }
            live.update { it + (id to done) }
            if (++pieces % SAVE_EVERY == 0) edit(id) { it.copy(bytesDone = done) }
            if (size == null) break
        }
        edit(id) { it.copy(bytesDone = all.indices.sumOf { i -> sizeOf(files[i]) }) }
        return true
    }

    private var pieces = 0

    /** Every one of [streams] at once, each into its file; false when a link stopped working. */
    private suspend fun fetchAll(id: String, streams: List<Stream>, files: List<String>, userAgent: String): Boolean = coroutineScope {
        streams.indices.map { i -> async { fetch(id, streams[i], files[i], streams, files, userAgent) } }.awaitAll().all { it }
    }

    /** The bytes each file being fetched by the platform holds so far, so the files fetched at once add up. */
    private val fetchedSoFar = MutableStateFlow<Map<String, Long>>(emptyMap())

    /** Hands the rest of [file] to the platform's [through] and waits for it, keeping the bytes so far moving. */
    private suspend fun fetchThrough(
        through: StreamFetcher,
        id: String,
        url: String,
        userAgent: String,
        file: String,
        from: Long,
        size: Long?,
        all: List<Stream>,
        files: List<String>,
    ): Boolean {
        // A download that may not fetch now, such as a picked one off Wi-Fi, waits with what it has.
        current.firstOrNull { it.id == id }?.let { item -> if (!mayFetch(item)) throw WaitingToFetch() }
        val whole = suspendCancellableCoroutine<Boolean> { going ->
            going.invokeOnCancellation { through.stop(id) }
            through.fetch(
                id, url, userAgent, file, from, size ?: 0L,
                { bytes ->
                    val so = fetchedSoFar.updateAndGet { it + (file to bytes) }
                    live.update { it + (id to files.sumOf { f -> so[f] ?: sizeOf(f) }) }
                },
                { finished, problem ->
                    if (going.isActive) {
                        if (problem != null) going.resumeWithException(IllegalStateException(problem)) else going.resume(finished)
                    }
                },
            )
        }
        fetchedSoFar.update { it - file }
        edit(id) { it.copy(bytesDone = all.indices.sumOf { i -> sizeOf(files[i]) }) }
        return whole
    }

    private fun streamsOf(choice: FormatChoice): List<Stream> = when (choice) {
        is FormatChoice.Separate -> listOf(choice.video, choice.audio)
        is FormatChoice.Combined -> listOf(choice.stream)
        is FormatChoice.AudioOnly -> listOf(choice.audio)
    }

    private fun fileFor(id: String, stream: Stream) = "$folder/$id.${stream.itag}.${stream.container}"

    /** Marks [id] as failed with [problem] to show the person, noting [why] for the problem report; one paused stays paused. */
    private fun fail(id: String, problem: String, why: String = problem) {
        Diagnostics.problem("downloads", "$id failed: $why")
        edit(id) { if (it.state == DownloadState.Paused) it else it.copy(state = DownloadState.Failed, problem = problem) }
    }

    private fun edit(id: String, change: (DownloadItem) -> DownloadItem) =
        kept.change { list -> list.map { if (it.id == id) change(it) else it } }

    private fun deleteFiles(id: String) {
        val prefix = "$id."
        // A folder, as a stream package the platform made, is left for the platform to delete.
        here().filter { it.name.startsWith(prefix) }.forEach { runCatching { SystemFileSystem.delete(it, mustExist = false) } }
    }

    /**
     * Deletes what a finished download [id] no longer needs beside its [files]: parts fetched at another
     * quality before it changed, and pieces left from a stop. Its pictures and captions stay.
     */
    private fun deleteLeftovers(id: String, files: List<String>) {
        val keep = files.mapTo(HashSet()) { it.substringAfterLast('/') }
        here().filter { file ->
            val name = file.name
            name.startsWith("$id.") && name !in keep && !name.endsWith(".jpg") && !name.endsWith(".json") && !name.endsWith(".movpkg") &&
                SystemFileSystem.metadataOrNull(file)?.isRegularFile == true
        }.forEach { runCatching { SystemFileSystem.delete(it, mustExist = false) } }
    }

    /**
     * Deletes files no download in the list owns, as parts of one deleted while they were still arriving,
     * so the room they took comes back. Run once as the downloader starts.
     */
    private fun sweep() {
        val known = current.mapTo(HashSet()) { it.id }
        val stray = here().filter { file ->
            file.name.substringBefore('.') !in known && SystemFileSystem.metadataOrNull(file)?.isRegularFile == true
        }
        if (stray.isEmpty()) return
        val bytes = stray.sumOf { sizeOf(it.toString()) }
        // Looked at again file by file, as a download may have been asked for meanwhile.
        stray.forEach { file -> if (current.none { it.id == file.name.substringBefore('.') }) runCatching { SystemFileSystem.delete(file, mustExist = false) } }
        Diagnostics.info("downloads", "${stray.size} stray files deleted, ${bytes shr 20} MB")
    }

    private fun here(): Collection<Path> = runCatching { SystemFileSystem.list(Path(folder)) }.getOrDefault(emptyList())

    private fun exists(file: String) = SystemFileSystem.exists(Path(file))

    /** [file] in the downloads folder as it is now, by its name. */
    private fun inFolder(file: String): String = "$folder/${file.substringAfterLast('/')}"

    private fun sizeOf(file: String): Long = SystemFileSystem.metadataOrNull(Path(file))?.size ?: 0

    private companion object {
        const val KEY = "downloads"
        const val DROPPED_KEY = "downloads.droppedPicks"

        /** How many picks taken out are remembered. */
        const val DROPPED_KEPT = 300

        /** Bounded pieces are served at full speed, where one open-ended request is paced. */
        const val PIECE_BYTES = 4L * 1024 * 1024

        /** How often the bytes so far are kept, in pieces; the rest of the time only [progress] moves. */
        const val SAVE_EVERY = 8
    }
}

/** One caption track kept with a download: its language, its name, whether speech recognition made it, and its lines. */
@Serializable
data class KeptCaptions(val languageCode: String, val name: String, val isAutoGenerated: Boolean, val lines: List<CaptionLine>)

/** How many tracks a person wrote are kept with each download. */
private const val KEPT_WRITTEN = 3

/** How many older downloads get their captions each time Offline opens online. */
private const val CAPTIONS_CAUGHT_UP = 10
