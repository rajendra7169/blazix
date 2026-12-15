package com.blazify.video.core.download

import com.blazify.video.core.VideoId
import com.blazify.video.core.browse.Item
import com.blazify.video.core.net.Http
import com.blazify.video.core.service.ClientProfiles
import com.blazify.video.core.service.Resolution
import com.blazify.video.core.video.FormatChoice
import com.blazify.video.core.video.Playability
import com.blazify.video.core.video.PlaybackWish
import com.blazify.video.core.video.Stream
import com.blazify.video.core.video.StreamKind
import com.blazify.video.core.video.StreamLink
import com.blazify.video.core.video.VideoInfo
import com.russhwolf.settings.MapSettings
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.readByteArray
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class DownloadsTest {

    // A made-up video in two files, each a little over one piece long.
    private val videoBytes = Random(1).nextBytes(5 * 1024 * 1024)
    private val audioBytes = Random(2).nextBytes(1024 * 1024 + 7)

    private fun stream(itag: Int, kind: StreamKind, size: Int, url: String, height: Int?) = Stream(
        itag = itag, kind = kind, container = "mp4", codecs = emptyList(), mimeType = "video/mp4", bitrate = null,
        width = null, height = height, fps = null, sizeBytes = size.toLong(), durationMs = null, audioSampleRate = null,
        audioChannels = null, audioTrack = null, isHdr = false, isDrc = false, link = StreamLink.Plain(url),
    )

    private val video = stream(137, StreamKind.VIDEO, videoBytes.size, "https://media.example/video", 1080)
    private val audio = stream(140, StreamKind.AUDIO, audioBytes.size, "https://media.example/audio", null)

    private val playable = Resolution.Playable(
        info = VideoInfo(
            id = VideoId.of("Ab3_dE-6gH9")!!, title = "A test video", channelId = null, channelName = "Test Channel",
            description = "", lengthSeconds = 60, viewCount = null, isLive = false, thumbnails = emptyList(),
            playability = Playability.Playable, streams = listOf(video, audio), hlsManifestUrl = null, dashManifestUrl = null,
            adaptiveProtocolUrl = null, linksValidForSeconds = null, loudnessDb = null,
        ),
        choice = FormatChoice.Separate(video, audio),
        door = ClientProfiles.vision,
        userAgent = "test",
        wholeFile = true,
        attempts = emptyList(),
    )

    /** Serves the two files by range, as the media server does; [slow] takes a moment over each piece. */
    private fun server(requests: MutableList<String>, slow: Boolean = false) = Http(MockEngine { request ->
        if (slow) delay(300)
        val bytes = if (request.url.encodedPath.endsWith("video")) videoBytes else audioBytes
        val range = request.headers[HttpHeaders.Range]!!.removePrefix("bytes=").split('-')
        val from = range[0].toInt()
        val to = range[1].toInt()
        requests += "${request.url.encodedPath} $from-$to"
        respond(bytes.copyOfRange(from, to + 1), HttpStatusCode.PartialContent)
    })

    private fun folder(): String {
        val path = Path(SystemTemporaryDirectory, "blazix-downloads-${Random.nextLong().toULong()}")
        SystemFileSystem.createDirectories(path)
        return path.toString()
    }

    private fun downloads(
        folder: String,
        requests: MutableList<String>,
        settings: MapSettings = MapSettings(),
        slow: Boolean = false,
        asked: MutableList<PlaybackWish> = mutableListOf(),
        device: PlaybackWish = PlaybackWish(),
    ) = Downloads(settings, folder, server(requests, slow), { _, wish, _ -> asked += wish; playable }, { device }, { 1L })

    private val id = "Ab3_dE-6gH9"

    private fun pick(videoId: String = id) = Item.Video(
        id = VideoId.of(videoId)!!, title = "A picked video", channelName = null, channelId = null, lengthSeconds = 600, viewsText = null,
        publishedText = null, thumbnails = emptyList(), isLive = false, isShort = false, badges = emptyList(),
    )

    private suspend fun Downloads.waitForBytes(requests: List<String>) = withTimeout(10_000) {
        while (requests.isEmpty()) delay(20)
    }

    private fun filesOf(folder: String, videoId: String = id) = SystemFileSystem.list(Path(folder)).map { it.name }.filter { it.startsWith("$videoId.") }

    private suspend fun Downloads.waitFor(id: String, state: DownloadState) = withTimeout(10_000) {
        while (state(id)?.state != state) delay(20)
    }

    private fun read(file: String) = SystemFileSystem.source(Path(file)).buffered().use { it.readByteArray() }

    @Test
    fun downloadsBothFilesInPiecesAndPlaysFromThem() = runTest {
        withContext(Dispatchers.Default) {
            val requests = mutableListOf<String>()
            val downloads = downloads(folder(), requests)
            downloads.add(playable.info.id.value, "A test video", "Test Channel", null, 60, false, 0, false)
            downloads.waitFor("Ab3_dE-6gH9", DownloadState.Done)

            val local = assertNotNull(downloads.local("Ab3_dE-6gH9"))
            assertContentEquals(videoBytes, read(local.videoFile!!))
            assertContentEquals(audioBytes, read(local.audioFile))
            assertEquals(listOf("/video 0-4194303", "/video 4194304-5242879", "/audio 0-1048582"), requests, "bounded pieces, never open-ended")
            assertEquals(1080, downloads.state("Ab3_dE-6gH9")!!.height)
        }
    }

    @Test
    fun aHalfDownloadedFileCarriesOnWhereItEnds() = runTest {
        withContext(Dispatchers.Default) {
            val folder = folder()
            // What a download cut off after its first piece left behind.
            SystemFileSystem.sink(Path("$folder/Ab3_dE-6gH9.137.mp4")).buffered().use { it.write(videoBytes.copyOfRange(0, 4 * 1024 * 1024)) }
            val requests = mutableListOf<String>()
            val downloads = downloads(folder, requests)
            downloads.add(playable.info.id.value, "A test video", null, null, 0, false, 0, false)
            downloads.waitFor("Ab3_dE-6gH9", DownloadState.Done)

            assertEquals("/video 4194304-5242879", requests.first())
            assertContentEquals(videoBytes, read(downloads.local("Ab3_dE-6gH9")!!.videoFile!!))
        }
    }

    @Test
    fun removingDeletesTheFiles() = runTest {
        withContext(Dispatchers.Default) {
            val downloads = downloads(folder(), mutableListOf())
            downloads.add(playable.info.id.value, "A test video", null, null, 0, false, 0, false)
            downloads.waitFor("Ab3_dE-6gH9", DownloadState.Done)
            val local = downloads.local("Ab3_dE-6gH9")!!
            downloads.remove("Ab3_dE-6gH9")
            assertNull(downloads.state("Ab3_dE-6gH9"))
            assertEquals(false, SystemFileSystem.exists(Path(local.audioFile)))
        }
    }

    @Test
    fun downloadsStillPlayAfterTheirFolderMoved() = runTest {
        withContext(Dispatchers.Default) {
            // The iPhone moves an app's folder when the app is updated; the files go with it, the kept paths don't.
            val settings = MapSettings()
            val before = folder()
            val downloads = downloads(before, mutableListOf(), settings)
            downloads.add(playable.info.id.value, "A test video", null, null, 0, false, 0, false)
            downloads.waitFor("Ab3_dE-6gH9", DownloadState.Done)
            val after = folder()
            SystemFileSystem.list(Path(before)).forEach { file -> SystemFileSystem.atomicMove(file, Path(after, file.name)) }

            val local = assertNotNull(downloads(after, mutableListOf(), settings).local("Ab3_dE-6gH9"))
            assertEquals(after, local.audioFile.substringBeforeLast('/'))
            assertContentEquals(audioBytes, read(local.audioFile))
        }
    }

    @Test
    fun pausingStopsADownloadUnderWayAndResumingFinishesIt() = runTest {
        withContext(Dispatchers.Default) {
            val requests = mutableListOf<String>()
            val downloads = downloads(folder(), requests, slow = true)
            downloads.add(id, "A test video", null, null, 0, false, 0, false)
            downloads.waitForBytes(requests)
            downloads.pause(id)
            assertEquals(DownloadState.Paused, downloads.state(id)!!.state)
            // Nothing more is fetched while it is paused, and it stays paused.
            delay(800)
            val asked = requests.size
            delay(800)
            assertEquals(asked, requests.size)
            assertEquals(DownloadState.Paused, downloads.state(id)!!.state)

            downloads.resume(id)
            downloads.waitFor(id, DownloadState.Done)
            assertContentEquals(videoBytes, read(downloads.local(id)!!.videoFile!!))
        }
    }

    @Test
    fun removingADownloadUnderWayStopsItAndDeletesItsPartialFiles() = runTest {
        withContext(Dispatchers.Default) {
            val folder = folder()
            val requests = mutableListOf<String>()
            val downloads = downloads(folder, requests, slow = true)
            downloads.add(id, "A test video", null, null, 0, false, 0, false)
            downloads.waitForBytes(requests)
            downloads.remove(id)
            assertNull(downloads.state(id), "out of the list at once")
            // Once it has stopped writing, nothing of it is left, and it doesn't come back.
            delay(1_500)
            assertNull(downloads.state(id))
            assertEquals(emptyList(), filesOf(folder))
            assertEquals(0L, downloads.totalBytes)
        }
    }

    @Test
    fun pauseAllAndResumeAll() = runTest {
        withContext(Dispatchers.Default) {
            val requests = mutableListOf<String>()
            val downloads = downloads(folder(), requests, slow = true)
            downloads.add(id, "A test video", null, null, 0, false, 0, false)
            downloads.add("Zz9_yX-8wV7", "Another test video", null, null, 0, false, 0, false)
            downloads.waitForBytes(requests)
            downloads.pauseAll()
            assertTrue(downloads.current.all { it.state == DownloadState.Paused }, "the one under way and the one waiting")

            downloads.resumeAll()
            downloads.waitFor(id, DownloadState.Done)
            downloads.waitFor("Zz9_yX-8wV7", DownloadState.Done)
        }
    }

    @Test
    fun aPickIsFetchedAtTheQualityAskedEvenAboveWhatTheDecoderSaysIsSmooth() = runTest {
        withContext(Dispatchers.Default) {
            val asked = mutableListOf<PlaybackWish>()
            // A decoder that says it keeps up only to 480p, as a small phone's may.
            val device = PlaybackWish(decodeLimits = mapOf(com.blazify.video.core.video.VideoCodec.VP9 to com.blazify.video.core.video.DecodeLimit(480, 480)))
            val downloads = downloads(folder(), mutableListOf(), asked = asked, device = device)
            downloads.addPick(pick(), 720)
            downloads.waitFor(id, DownloadState.Done)
            assertEquals(720, asked.first().maxHeight)
            assertTrue(asked.first().decodeLimits.isEmpty())
        }
    }

    @Test
    fun changingThePicksQualityRefetchesThePicksNotDownloadedYet() = runTest {
        withContext(Dispatchers.Default) {
            val folder = folder()
            val requests = mutableListOf<String>()
            val asked = mutableListOf<PlaybackWish>()
            val downloads = downloads(folder, requests, slow = true, asked = asked)
            downloads.addPick(pick(), 480)
            downloads.waitForBytes(requests)
            downloads.retargetPicks(720)
            assertEquals(720, downloads.state(id)!!.maxHeight)
            downloads.waitFor(id, DownloadState.Done)
            assertEquals(listOf(480, 720), asked.map { it.maxHeight })
            assertContentEquals(videoBytes, read(downloads.local(id)!!.videoFile!!))

            // One already downloaded stays as it is.
            downloads.retargetPicks(1080)
            assertEquals(720, downloads.state(id)!!.maxHeight)
            assertEquals(DownloadState.Done, downloads.state(id)!!.state)
        }
    }

    @Test
    fun aPickTakenOutIsNeverPickedAgain() = runTest {
        withContext(Dispatchers.Default) {
            val settings = MapSettings()
            val downloads = downloads(folder(), mutableListOf(), settings)
            downloads.addPick(pick(), 480)
            downloads.waitFor(id, DownloadState.Done)
            downloads.remove(id)
            downloads.addPick(pick(), 480)
            assertNull(downloads.state(id))
            assertTrue(id in downloads.droppedPicks)
            // Remembered after a restart too; and the person can still download it themselves.
            val again = downloads(folder(), mutableListOf(), settings)
            assertTrue(id in again.droppedPicks)
            again.add(id, "A test video", null, null, 0, false, 0, false)
            assertFalse(again.state(id) == null)
        }
    }

    @Test
    fun filesNoDownloadOwnsAreDeletedAtStart() = runTest {
        withContext(Dispatchers.Default) {
            val folder = folder()
            // Left by a download deleted while its pieces were still arriving.
            SystemFileSystem.sink(Path("$folder/Qq1_wE-2rT3.137.mp4.piece-0")).buffered().use { it.write(ByteArray(10)) }
            val downloads = downloads(folder, mutableListOf())
            downloads.add(id, "A test video", null, null, 0, false, 0, false)
            downloads.waitFor(id, DownloadState.Done)
            assertEquals(emptyList(), filesOf(folder, "Qq1_wE-2rT3"))
            assertTrue(filesOf(folder).isNotEmpty())
        }
    }

    @Test
    fun offlineUpNextGoesOnDownTheOfflineListThenFromItsTop() {
        fun kept(id: String, at: Long, state: DownloadState = DownloadState.Done, short: Boolean = false) =
            DownloadItem(id = id, title = id, state = state, at = at, isShort = short)
        val items = listOf(
            kept("Aa1_bB2-cC3", at = 5),
            kept("Dd4_eE5-fF6", at = 4),
            kept("Gg7_hH8-iI9", at = 3, state = DownloadState.Downloading),
            kept("Jj0_kK1-lL2", at = 2, short = true),
            kept("Mm3_nN4-oO5", at = 1),
        )
        assertEquals(listOf("Mm3_nN4-oO5", "Aa1_bB2-cC3"), offlineUpNext(items, "Dd4_eE5-fF6").map { it.id.value })
        assertEquals(listOf("Aa1_bB2-cC3", "Dd4_eE5-fF6", "Mm3_nN4-oO5"), offlineUpNext(items, "Zz9_yY8-xX7").map { it.id.value })
    }
}
