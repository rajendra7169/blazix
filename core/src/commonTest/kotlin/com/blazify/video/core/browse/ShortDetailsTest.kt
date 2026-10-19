package com.blazify.video.core.browse

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ShortDetailsTest {

    private fun overlay(pivotOpens: String, carousel: String = "") = """
        {"overlay":{"reelPlayerOverlayRenderer":{"playerOverlay":{"reelPlayerOverlayViewModel":{
          "metapanel":{"reelMetapanelViewModel":{"metadataItems":[
            {"reelChannelBarViewModel":{
              "decoratedAvatarViewModel":{"decoratedAvatarViewModel":{
                "avatar":{"avatarViewModel":{"image":{"sources":[{"url":"https://pic/small","width":48,"height":48},{"url":"https://pic/big","width":88,"height":88}]}}},
                "rendererContext":{"commandContext":{"onTap":{"innertubeCommand":{"browseEndpoint":{"browseId":"UCmaker"}}}}}}},
              "channelName":{"content":"@maker"}}},
            {"shortsVideoTitleViewModel":{"text":{"content":"A cat learns to skate #pets"}}}
            $carousel
          ]}},
          "actionBar":{"reelActionBarViewModel":{"buttonViewModels":[
            {"likeButtonViewModel":{}},
            {"pivotButtonViewModel":{
              "thumbnail":{"sources":[{"url":"https://sound/small","width":48,"height":48},{"url":"https://sound/big","width":176,"height":176}]},
              "onClickCommand":{"innertubeCommand":$pivotOpens},
              "soundAttributionTitle":{"content":"Original Sound"}}}
          ]}}}}}},
         "engagementPanels":[
           {"engagementPanelSectionListRenderer":{"targetId":"engagement-panel-comments-section"}},
           {"engagementPanelSectionListRenderer":{"targetId":"engagement-panel-shorts-audio-pivot","content":{"richGridRenderer":{"contents":[
             {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"sound-key"}}}}]}}}}
         ]}
    """

    @Test
    fun readsTheMakerTheTitleAndTheSoundInFull() {
        val carousel = """,{"reelCarouselViewModel":{"buttonViewModels":[{"reelCarouselButtonViewModel":{"buttonViewModel":{"buttonViewModel":{"titleFormatted":{"content":"Original Sound (Contains music from: A Made-Up Tune)"}}}}}]}}"""
        val details = readShortDetails(Json.parseToJsonElement(overlay("""{"showEngagementPanelEndpoint":{}}""", carousel)))!!
        assertEquals("UCmaker", details.channelId)
        assertEquals("@maker", details.handle)
        assertEquals("https://pic/big", details.channelPicture)
        assertEquals("A cat learns to skate #pets", details.title)
        assertEquals(ShortSound("Original Sound (Contains music from: A Made-Up Tune)", "https://sound/big", "sound-key"), details.sound)
    }

    @Test
    fun aShortWhoseSoundCantBeOpenedHasNone() {
        val details = readShortDetails(Json.parseToJsonElement(overlay("""{"addToToastAction":{}}""")))!!
        assertEquals("@maker", details.handle)
        assertNull(details.sound)
    }

    @Test
    fun readsTheSoundsPageAndItsShortVideos() {
        val page = readSoundPage(
            Json.parseToJsonElement(
                """
                {"onResponseReceivedActions":[
                  {"reloadContinuationItemsCommand":{"continuationItems":[
                    {"richItemRenderer":{"content":{"shortsLockupViewModel":{
                      "entityId":"shorts-shelf-item-Ab3_dE-6gH9",
                      "accessibilityText":"Skating, again, 1.2 million views - play Short",
                      "onTap":{"innertubeCommand":{"reelWatchEndpoint":{"videoId":"Ab3_dE-6gH9"}}},
                      "overlayMetadata":{"secondaryText":{"content":"1.2M views"}}}}}},
                    {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"more-with-sound"}}}}]}},
                  {"reloadContinuationItemsCommand":{"continuationItems":[
                    {"pageHeaderViewModel":{
                      "title":{"dynamicTextViewModel":{"text":{"content":"A Made-Up Tune"},
                        "rendererContext":{"commandContext":{"onTap":{"innertubeCommand":{"watchEndpoint":{"videoId":"Zz9_yY-8xX7"}}}}}}},
                      "image":{"contentPreviewImageViewModel":{"image":{"sources":[{"url":"https://tune/cover"}]}}},
                      "metadata":{"contentMetadataViewModel":{"metadataRows":[
                        {"metadataParts":[{"avatarStack":{"avatarStackViewModel":{
                          "avatars":[{"avatarViewModel":{"image":{"sources":[{"url":"https://artist/pic"}]}}}],
                          "text":{"content":"@artist"}}}}]},
                        {"metadataParts":[{"text":{"content":"325K Shorts"}}]}]}}}}]}}
                ]}
                """,
            ),
        )!!
        assertEquals("A Made-Up Tune", page.title)
        assertEquals("@artist", page.artist)
        assertEquals("https://artist/pic", page.artistPicture)
        assertEquals("https://tune/cover", page.picture)
        assertEquals("325K Shorts", page.countText)
        assertEquals("Zz9_yY-8xX7", page.sourceId)
        val short = page.shorts.items.single() as Item.Video
        assertEquals("Ab3_dE-6gH9", short.id.value)
        // The slim tiles have no title of their own; it is read from the words spoken for them.
        assertEquals("Skating, again", short.title)
        assertEquals("1.2M views", short.viewsText)
        assertEquals("more-with-sound", page.shorts.next)
    }
}
