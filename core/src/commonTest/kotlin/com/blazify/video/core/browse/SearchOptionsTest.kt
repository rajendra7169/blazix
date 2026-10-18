package com.blazify.video.core.browse

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SearchOptionsTest {

    @Test
    fun theKindsAloneKeepTheServicesOwnCodes() {
        assertNull(SearchOptions().params())
        assertEquals("EgIQAQ==", SearchOptions(kind = SearchFilter.Videos).params())
        assertEquals("EgIQCQ==", SearchOptions(kind = SearchFilter.Shorts).params())
        assertEquals("EgIQAg==", SearchOptions(kind = SearchFilter.Channels).params())
        assertEquals("EgIQAw==", SearchOptions(kind = SearchFilter.Playlists).params())
    }

    @Test
    fun orderRecencyLengthAndFeaturesAreAdded() {
        // Newest first: field 1 = 2.
        assertEquals("CAI=", SearchOptions(sort = SearchSort.UploadDate).params())
        // This week's videos: filters { uploaded 3, kind 1 }.
        assertEquals("EgQIAxAB", SearchOptions(kind = SearchFilter.Videos, uploaded = UploadedWithin.ThisWeek).params())
        // Long ones in 4K, most watched first: sort 3, filters { length 2, 4K }.
        assertEquals("CAMSBBgCcAE=", SearchOptions(sort = SearchSort.Views, length = VideoLength.OverTwenty, features = setOf(SearchFeature.FourK)).params())
        // A field number past 15 takes two bytes: HDR is field 25.
        assertEquals("EgPIAQE=", SearchOptions(features = setOf(SearchFeature.HDR)).params())
    }

    @Test
    fun narrowingIsCountedForTheFiltersButton() {
        val options = SearchOptions().withSort(SearchSort.Views).withLength(VideoLength.UnderFour).toggling(SearchFeature.Live)
        assertEquals(3, options.narrowedBy)
        assertEquals(2, options.toggling(SearchFeature.Live).narrowedBy)
        assertEquals(0, SearchOptions(kind = SearchFilter.Videos).narrowedBy)
    }
}
