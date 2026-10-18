package com.blazify.video.core.service

import com.blazify.video.core.VideoId
import com.blazify.video.core.net.EngineJson
import com.blazify.video.core.video.Playability
import com.blazify.video.core.video.StreamKind
import com.blazify.video.core.video.StreamLink
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlayerAnswerReadingTest {

    // Made up from scratch: no real video, channel or link.
    private val id = VideoId.of("Ab3_dE-6gH9")!!

    private val playable = """
    {
      "playabilityStatus": {"status": "OK"},
      "videoDetails": {
        "videoId": "Ab3_dE-6gH9", "title": "A test video", "lengthSeconds": "125",
        "channelId": "UC_test_channel", "author": "Test Channel", "shortDescription": "Hello",
        "viewCount": "1234", "isLiveContent": false,
        "thumbnail": {"thumbnails": [
          {"url": "https://img.example/small.jpg", "width": 120, "height": 90},
          {"url": "https://img.example/big.jpg", "width": 1280, "height": 720}
        ]}
      },
      "streamingData": {
        "expiresInSeconds": "21540",
        "formats": [
          {"itag": 18, "url": "https://media.example/18", "mimeType": "video/mp4; codecs=\"avc1.42001E, mp4a.40.2\"",
           "bitrate": 500000, "width": 640, "height": 360}
        ],
        "adaptiveFormats": [
          {"itag": 337, "url": "https://media.example/337", "mimeType": "video/webm; codecs=\"vp09.02.51.10.01.09.16.09.00\"",
           "bitrate": 9000000, "averageBitrate": 7000000, "width": 3840, "height": 2160, "fps": 60,
           "contentLength": "987654321", "approxDurationMs": "125000",
           "colorInfo": {"primaries": "COLOR_PRIMARIES_BT2020"}},
          {"itag": 251, "signatureCipher": "s=SCRAMBLED%3D%3D&sp=sig&url=https%3A%2F%2Fmedia.example%2F251%3Fa%3D1",
           "mimeType": "audio/webm; codecs=\"opus\"", "bitrate": 160000, "audioSampleRate": "48000",
           "audioChannels": 2, "isDrc": true,
           "audioTrack": {"id": "en.4", "displayName": "English original", "audioIsDefault": true}},
          {"itag": 140, "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"", "bitrate": 130000},
          {"itag": 999, "url": "https://media.example/999", "mimeType": "text/plain"}
        ]
      },
      "playerConfig": {"audioConfig": {"loudnessDb": -3.5}}
    }
    """

    private fun read(text: String) = EngineJson.decodeFromString<PlayerAnswer>(text).toVideoInfo(id)

    @Test
    fun readsTheDetails() {
        val info = assertNotNull(read(playable))
        assertEquals(Playability.Playable, info.playability)
        assertEquals("A test video", info.title)
        assertEquals("Test Channel", info.channelName)
        assertEquals(125, info.lengthSeconds)
        assertEquals(1234, info.viewCount)
        assertEquals(21540, info.linksValidForSeconds)
        assertEquals(-3.5, info.loudnessDb)
        assertEquals("https://img.example/big.jpg", info.thumbnails.first().url)
    }

    @Test
    fun sortsFormatsIntoVideoAudioAndBoth() {
        val streams = assertNotNull(read(playable)).streams.associateBy { it.itag }
        assertEquals(StreamKind.VIDEO_WITH_AUDIO, streams.getValue(18).kind)
        assertEquals(StreamKind.VIDEO, streams.getValue(337).kind)
        assertEquals(StreamKind.AUDIO, streams.getValue(251).kind)
        assertNull(streams[999], "a format that is neither video nor audio is dropped")
    }

    @Test
    fun readsWhatEachFormatIs() {
        val streams = assertNotNull(read(playable)).streams.associateBy { it.itag }
        val video = streams.getValue(337)
        assertEquals("webm", video.container)
        assertEquals(listOf("vp09.02.51.10.01.09.16.09.00"), video.codecs)
        assertEquals(7000000, video.bitrate, "the average bitrate is the honest one")
        assertEquals(987654321, video.sizeBytes)
        assertTrue(video.isHdr)

        val audio = streams.getValue(251)
        assertEquals(48000, audio.audioSampleRate)
        assertTrue(audio.isDrc)
        assertEquals("English original", audio.audioTrack?.name)
        assertEquals(listOf("avc1.42001E", "mp4a.40.2"), streams.getValue(18).codecs)
    }

    @Test
    fun tellsPlainScrambledAndMissingLinksApart() {
        val streams = assertNotNull(read(playable)).streams.associateBy { it.itag }
        assertEquals(StreamLink.Plain("https://media.example/337"), streams.getValue(337).link)
        assertEquals(
            StreamLink.Scrambled("https://media.example/251?a=1", "SCRAMBLED==", "sig"),
            streams.getValue(251).link,
        )
        assertEquals(StreamLink.None, streams.getValue(140).link)
    }

    @Test
    fun keepsTheReasonWhenTheServiceRefuses() {
        val info = assertNotNull(
            read("""{"playabilityStatus": {"status": "LOGIN_REQUIRED", "reason": "Sign in to confirm"}}"""),
        )
        val refused = assertIs<Playability.Refused>(info.playability)
        assertEquals("LOGIN_REQUIRED", refused.status)
        assertEquals("Sign in to confirm", refused.reason)
        assertTrue(info.streams.isEmpty())
    }

    @Test
    fun anAnswerWithoutAStatusSaysNothing() {
        assertNull(read("""{"responseContext": {}}"""))
    }

    @Test
    fun splitsMimeTypes() {
        assertEquals(MimeParts("audio", "mp4", listOf("mp4a.40.2")), parseMime("""audio/mp4; codecs="mp4a.40.2""""))
        assertEquals(MimeParts("video", "webm", emptyList()), parseMime("video/webm"))
        assertNull(parseMime("nonsense"))
    }

    @Test
    fun readsTheCaptionTracks() {
        val info = assertNotNull(
            read(
                """
                {"playabilityStatus":{"status":"OK"},
                 "captions":{"playerCaptionsTracklistRenderer":{
                   "captionTracks":[
                     {"baseUrl":"https://captions.example/1?v=x","languageCode":"en","name":{"simpleText":"English"},"isTranslatable":true},
                     {"baseUrl":"https://captions.example/2?v=x","languageCode":"es","name":{"runs":[{"text":"Spanish (auto-generated)"}]},"kind":"asr"}
                   ],
                   "translationLanguages":[{"languageCode":"ne","languageName":{"simpleText":"Nepali"}}]}}}
                """,
            ),
        )
        val (english, spanish) = info.captionTracks
        assertEquals("English", english.name)
        assertTrue(english.isTranslatable)
        assertEquals(false, english.isAutoGenerated)
        assertEquals("Spanish (auto-generated)", spanish.name)
        assertTrue(spanish.isAutoGenerated)
        assertEquals("ne", info.translationLanguages.single().code)
        assertEquals("Nepali", info.translationLanguages.single().name)
    }
}
