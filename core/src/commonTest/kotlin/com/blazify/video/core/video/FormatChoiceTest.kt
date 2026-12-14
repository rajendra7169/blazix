package com.blazify.video.core.video

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertIs
import kotlin.test.assertNull

class FormatChoiceTest {

    private fun stream(
        itag: Int,
        kind: StreamKind,
        codec: String,
        height: Int? = null,
        width: Int? = null,
        fps: Int? = null,
        bitrate: Int = 1000,
        hdr: Boolean = false,
        drc: Boolean = false,
        track: AudioTrackInfo? = null,
        link: StreamLink = StreamLink.Plain("https://media.example/$itag"),
    ) = Stream(
        itag = itag, kind = kind, container = "x", codecs = listOf(codec), mimeType = "x",
        bitrate = bitrate, width = width, height = height, fps = fps, sizeBytes = null, durationMs = null,
        audioSampleRate = null, audioChannels = null, audioTrack = track, isHdr = hdr, isDrc = drc, link = link,
    )

    private val h264at1080 = stream(137, StreamKind.VIDEO, "avc1.640028", height = 1080, fps = 30)
    private val vp9at1080 = stream(248, StreamKind.VIDEO, "vp9", height = 1080, fps = 30)
    private val vp9at1080fast = stream(303, StreamKind.VIDEO, "vp9", height = 1080, fps = 60)
    private val vp9at2160 = stream(313, StreamKind.VIDEO, "vp9", height = 2160, fps = 30)
    private val av1at2160 = stream(401, StreamKind.VIDEO, "av01.0.12M.08", height = 2160, fps = 30)
    private val hdrAt2160 = stream(337, StreamKind.VIDEO, "vp09.02.51.10", height = 2160, fps = 60, hdr = true)
    private val opus = stream(251, StreamKind.AUDIO, "opus", bitrate = 160)
    private val aac = stream(140, StreamKind.AUDIO, "mp4a.40.2", bitrate = 130)
    private val combined = stream(18, StreamKind.VIDEO_WITH_AUDIO, "avc1.42001E", height = 360)

    private val all = listOf(h264at1080, vp9at1080, vp9at1080fast, vp9at2160, av1at2160, hdrAt2160, opus, aac, combined)

    private fun separate(choice: FormatChoice?) = assertIs<FormatChoice.Separate>(choice)

    @Test
    fun takesTheTallestPictureTheDeviceCanDecode() {
        val choice = separate(chooseFormats(all, PlaybackWish()))
        assertEquals(313, choice.video.itag, "AV1 is skipped when the device can't decode it, HDR when not allowed")
        assertEquals(251, choice.audio.itag)
    }

    @Test
    fun keepsWithinTheQualityLimitAndPrefersSmootherVideo() {
        assertEquals(303, separate(chooseFormats(all, PlaybackWish(maxHeight = 1080))).video.itag)
    }

    @Test
    fun followsTheDevicesCodecOrder() {
        val wish = PlaybackWish(maxHeight = 1080, videoCodecs = listOf(VideoCodec.H264), audioCodecs = listOf(AudioCodec.AAC))
        val choice = separate(chooseFormats(all, wish))
        assertEquals(137, choice.video.itag)
        assertEquals(140, choice.audio.itag)

        val av1First = PlaybackWish(videoCodecs = listOf(VideoCodec.AV1, VideoCodec.VP9))
        assertEquals(401, separate(chooseFormats(all, av1First)).video.itag)
    }

    @Test
    fun hdrOnlyWhenAllowedAndThisDeviceShowsIt() {
        val shows = listOf(VideoCodec.VP9)
        assertEquals(337, separate(chooseFormats(all, PlaybackWish(allowHdr = true, hdrCodecs = shows))).video.itag)
        assertEquals(313, separate(chooseFormats(all, PlaybackWish(allowHdr = false, hdrCodecs = shows))).video.itag, "the setting off")
        assertEquals(313, separate(chooseFormats(all, PlaybackWish(allowHdr = true))).video.itag, "a screen or decoder without HDR")
        assertEquals(313, separate(chooseFormats(all, PlaybackWish(allowHdr = true, hdrCodecs = listOf(VideoCodec.AV1)))).video.itag, "HDR only in a codec it decodes")
    }

    @Test
    fun theHdrPictureOfAQualityWinsWhereThereIsOne() {
        val hdrAv1 = stream(701, StreamKind.VIDEO, "av01.0.13M.10.0.110.09.16.09.0", height = 2160, fps = 30, hdr = true)
        val hdrAt1080 = stream(335, StreamKind.VIDEO, "vp09.02.51.10", height = 1080, fps = 60, hdr = true)
        val list = listOf(av1at2160, vp9at2160, hdrAt2160, hdrAv1, vp9at1080fast, hdrAt1080, opus)
        val wish = PlaybackWish(videoCodecs = listOf(VideoCodec.AV1, VideoCodec.VP9), allowHdr = true, hdrCodecs = listOf(VideoCodec.VP9))
        assertEquals(337, separate(chooseFormats(list, wish)).video.itag, "HDR before the codec the device prefers")
        assertEquals(701, separate(chooseFormats(list, wish.copy(hdrCodecs = listOf(VideoCodec.AV1, VideoCodec.VP9)))).video.itag, "then the codec order")
        assertEquals(335, separate(chooseFormats(list, wish.copy(maxHeight = 1080))).video.itag, "within the quality asked for")
        val sdrOnly = listOf(vp9at1080, opus)
        assertEquals(248, separate(chooseFormats(sdrOnly, wish)).video.itag, "an ordinary video plays as before")
    }

    @Test
    fun theHdrQualitiesAreNamedSoInTheMenu() {
        val hdrAt1080 = stream(335, StreamKind.VIDEO, "vp09.02.51.10", height = 1080, fps = 30, hdr = true)
        val list = listOf(vp9at2160, hdrAt2160, vp9at1080fast, hdrAt1080, h264at1080, opus)
        val wish = PlaybackWish(allowHdr = true, hdrCodecs = listOf(VideoCodec.VP9))
        assertEquals(mapOf(2160 to "2160p60 HDR", 1080 to "1080p HDR"), hdrLabelsFor(list, wish))
        // Without HDR, only the high frame rate is named.
        assertEquals(mapOf(1080 to "1080p60"), hdrLabelsFor(list, wish.copy(allowHdr = false)))
        assertEquals(mapOf(1080 to "1080p60"), hdrLabelsFor(list, PlaybackWish(allowHdr = true)))
        assertEquals(listOf(2160, 1080), qualitiesFor(list, wish), "the same qualities, HDR or not")
        assertEquals(listOf(2160, 1080), qualitiesFor(list, wish.copy(allowHdr = false)))
        assertEquals("1080p60", qualityLabel(1080, 60, hdr = false))
        assertEquals("720p", qualityLabel(720, 30, hdr = false))
        assertEquals("2160p60 HDR", qualityLabel(2160, 60, hdr = true))
        assertEquals("1440p HDR", qualityLabel(1440, 24, hdr = true))
        assertTrue(chooseFormats(list, wish)!!.isHdr)
        assertFalse(chooseFormats(list, wish.copy(allowHdr = false))!!.isHdr)
    }

    @Test
    fun skipsFormatsWithNoLink() {
        val noLink = vp9at2160.copy(link = StreamLink.None)
        assertEquals(303, separate(chooseFormats(listOf(noLink, vp9at1080fast, opus), PlaybackWish())).video.itag)
    }

    @Test
    fun fallsBackToAStreamWithBoth() {
        assertEquals(combined, assertIs<FormatChoice.Combined>(chooseFormats(listOf(combined, h264at1080), PlaybackWish())).stream)
    }

    @Test
    fun audioOnlyTakesTheBestAudio() {
        assertEquals(opus, assertIs<FormatChoice.AudioOnly>(chooseFormats(all, PlaybackWish(), audioOnly = true)).audio)
    }

    @Test
    fun picksTheWantedAudioTrackAndRange() {
        val original = AudioTrackInfo("en.4", "English original", isDefault = true)
        val dubbed = AudioTrackInfo("es.3", "Spanish", isDefault = false)
        val originalOpus = opus.copy(itag = 1, audioTrack = original)
        val originalDrc = opus.copy(itag = 2, audioTrack = original, isDrc = true)
        val dubbedOpus = opus.copy(itag = 3, audioTrack = dubbed, bitrate = 999)
        val tracks = listOf(vp9at1080, originalOpus, originalDrc, dubbedOpus)

        assertEquals(1, separate(chooseFormats(tracks, PlaybackWish())).audio.itag, "the default track, normal range")
        assertEquals(2, separate(chooseFormats(tracks, PlaybackWish(preferDrc = true))).audio.itag)
        assertEquals(3, separate(chooseFormats(tracks, PlaybackWish(audioTrackId = "es.3"))).audio.itag)
    }

    @Test
    fun staysWithinWhatTheDecoderHandlesSmoothly() {
        val vp9at2160fast = stream(315, StreamKind.VIDEO, "vp9", height = 2160, fps = 60)
        val vp9at1440fast = stream(308, StreamKind.VIDEO, "vp9", height = 1440, fps = 60)
        val list = listOf(vp9at2160fast, vp9at2160, vp9at1440fast, vp9at1080fast, opus)
        val limits = mapOf(VideoCodec.VP9 to DecodeLimit(maxHeight = 2160, maxHeightAtHighFrameRate = 1080))

        assertEquals(313, separate(chooseFormats(list, PlaybackWish(decodeLimits = limits))).video.itag, "4K only at 30 fps")
        val noFour = mapOf(VideoCodec.VP9 to DecodeLimit(maxHeight = 1440, maxHeightAtHighFrameRate = 1080))
        assertEquals(303, separate(chooseFormats(list, PlaybackWish(decodeLimits = noFour))).video.itag)
        assertEquals(315, separate(chooseFormats(list, PlaybackWish())).video.itag, "no limits known, the best there is")
    }

    @Test
    fun nothingPlayableIsNull() {
        assertNull(chooseFormats(listOf(av1at2160), PlaybackWish()))
    }

    @Test
    fun uprightVideosAreNamedByTheirShorterSide() {
        // A Short 1080 wide and 1920 tall is 1080p: it fits a 1080p limit and a decoder that handles 1080p.
        val upright1080 = stream(1, StreamKind.VIDEO, "vp9", height = 1920, width = 1080, fps = 30)
        val upright720 = stream(2, StreamKind.VIDEO, "vp9", height = 1280, width = 720, fps = 30)
        val list = listOf(upright1080, upright720, opus)
        val limits = mapOf(VideoCodec.VP9 to DecodeLimit(maxHeight = 1080, maxHeightAtHighFrameRate = 720))

        assertEquals(1, separate(chooseFormats(list, PlaybackWish(maxHeight = 1080, decodeLimits = limits))).video.itag)
        assertEquals(listOf(1080, 720), qualitiesFor(list, PlaybackWish()))
        assertEquals(1080, chooseFormats(list, PlaybackWish())?.quality)
    }

    @Test
    fun autoPlaysNoSharperThanTheScreen() {
        assertEquals(1080, qualityForScreen(1080))
        assertEquals(1440, qualityForScreen(1170), "a screen between two qualities gets the one that fills it")
        assertEquals(720, qualityForScreen(720))
        assertEquals(2160, qualityForScreen(3000))
        assertEquals(360, qualityForScreen(100))
    }

    @Test
    fun theOriginalLanguageWinsOverADubTheServicePicks() {
        val dub = stream(1, StreamKind.AUDIO, "opus", track = AudioTrackInfo("en.3", "English (United States) dubbed", isDefault = true))
        val original = stream(2, StreamKind.AUDIO, "opus", track = AudioTrackInfo("hi.4", "Hindi (original)", isDefault = false))
        val tagged = stream(
            3, StreamKind.AUDIO, "opus", track = AudioTrackInfo("es.4", "Spanish", isDefault = false),
            link = StreamLink.Plain("https://media.example/3?xtags=acont%3Doriginal%3Alang%3Des"),
        )
        assertEquals(2, separate(chooseFormats(listOf(vp9at1080, dub, original), PlaybackWish())).audio.itag)
        assertEquals(3, separate(chooseFormats(listOf(vp9at1080, dub, tagged), PlaybackWish())).audio.itag, "named so in the link")
        assertEquals(1, separate(chooseFormats(listOf(vp9at1080, dub, original), PlaybackWish(originalAudio = false))).audio.itag)
        assertEquals(1, separate(chooseFormats(listOf(vp9at1080, dub, original), PlaybackWish(audioTrackId = "en.3"))).audio.itag, "a track asked for wins")
    }

    @Test
    fun anotherAppGetsPictureAndSoundTogether() {
        fun info(streams: List<Stream>, hls: String? = null) = VideoInfo(
            id = com.blazify.video.core.VideoId.of("Ab3_dE-6gH9")!!, title = "", channelId = null, channelName = null, description = "",
            lengthSeconds = 60, viewCount = null, isLive = false, thumbnails = emptyList(), playability = Playability.Playable,
            streams = streams, hlsManifestUrl = hls, dashManifestUrl = null, adaptiveProtocolUrl = null, linksValidForSeconds = null, loudnessDb = null,
        )
        val combined720 = stream(22, StreamKind.VIDEO_WITH_AUDIO, "avc1.64001F", height = 720)
        assertEquals("https://media.example/18", info(all, hls = "https://media.example/hls").linkForOtherApps(playing = combined), "what plays, when it has both")
        assertEquals("https://media.example/hls", info(all, hls = "https://media.example/hls").linkForOtherApps(playing = vp9at1080))
        assertEquals("https://media.example/22", info(all + combined720).linkForOtherApps(), "the tallest with both")
        assertNull(info(listOf(vp9at1080, opus)).linkForOtherApps())
    }

    @Test
    fun aCodecReadOnlyInSoftwareIsOfferedButNeverPickedByAuto() {
        // A phone whose VP9 decoder isn't hardware: H.264 first, VP9 after it with no height for Auto,
        // as Android describes such a phone.
        val wish = PlaybackWish(
            maxHeight = 1080,
            videoCodecs = listOf(VideoCodec.H264, VideoCodec.VP9),
            decodeLimits = mapOf(VideoCodec.H264 to DecodeLimit(1080, 1080), VideoCodec.VP9 to DecodeLimit(0, 0)),
        )
        val auto = assertIs<FormatChoice.Separate>(chooseFormats(all, wish))
        assertEquals(h264at1080, auto.video, "Auto keeps to the hardware")
        assertEquals(listOf(2160, 1080, 360), allQualitiesFor(all, wish), "the menu offers 4K all the same")
        assertEquals(1080, smoothestFor(all, wish), "and says what plays smoothly")
        val picked = assertIs<FormatChoice.Separate>(chooseFormats(all, wish.anySize().copy(maxHeight = 2160)))
        assertEquals(vp9at2160, picked.video, "asked for, 4K plays in software")
        val sameHeight = assertIs<FormatChoice.Separate>(chooseFormats(all, wish.anySize().copy(maxHeight = 1080)))
        assertEquals(h264at1080, sameHeight.video, "where hardware has the height too, it plays it")
    }

    @Test
    fun theMenuOffersHdrTheDecoderReadsWhereAutoKeepsToTheScreen() {
        // A screen without HDR: Auto's wish has no HDR codecs, the menu's has the decoder's.
        val auto = PlaybackWish(videoCodecs = listOf(VideoCodec.VP9, VideoCodec.H264), allowHdr = true)
        val menu = auto.copy(hdrCodecs = listOf(VideoCodec.VP9))
        assertEquals(mapOf(1080 to "1080p60"), hdrLabelsFor(all, auto))
        assertEquals(mapOf(2160 to "2160p60 HDR", 1080 to "1080p60"), hdrLabelsFor(all, menu))
        assertFalse(assertIs<FormatChoice.Separate>(chooseFormats(all, auto)).video.isHdr)
    }

    @Test
    fun aQualityAskedForIsTakenExactlyWhenTheVideoHasItElseTheNextOneDown() {
        // The ladder the service gives an iPhone-friendly download: H.264 pictures, and a small one with its sound in it.
        val h264 = listOf(1080 to 299, 720 to 298, 480 to 135, 360 to 134).map { (height, itag) -> stream(itag, StreamKind.VIDEO, "avc1.4D401F", height = height, fps = 60) }
        val ladder = h264 + listOf(aac, combined)
        val iphone = PlaybackWish(videoCodecs = listOf(VideoCodec.H264), audioCodecs = listOf(AudioCodec.AAC))
        assertEquals(298, separate(chooseFormats(ladder, iphone.copy(maxHeight = 720))).video.itag, "720p, not the small one with its sound in it")
        assertEquals(299, separate(chooseFormats(ladder, iphone.copy(maxHeight = 1080))).video.itag)
        val no720 = ladder.filter { it.itag != 298 }
        assertEquals(135, separate(chooseFormats(no720, iphone.copy(maxHeight = 720))).video.itag, "the best below it")
    }
}
