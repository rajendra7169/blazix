package com.blazify.video.core.browse

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class ShelvesTest {

    // Shaped like a topic page, with made-up titles and ids: a grid shelf, a
    // list shelf inside a section, a shelf of short videos, and one of ads only.
    private val page = """
    {"richGridRenderer":{"contents":[
      {"richSectionRenderer":{"content":{"richShelfRenderer":{"title":{"runs":[{"text":"New this week"}]},"contents":[
        {"richItemRenderer":{"content":{"videoRenderer":{"videoId":"Ab3_dE-6gH9","title":{"simpleText":"First"}}}}},
        {"richItemRenderer":{"content":{"videoRenderer":{"videoId":"Cc3_dD-4eE5","title":{"simpleText":"Second"}}}}}
      ]}}}},
      {"itemSectionRenderer":{"contents":[{"shelfRenderer":{"title":{"simpleText":"Highlights"},
        "content":{"horizontalListRenderer":{"items":[
          {"gridVideoRenderer":{"videoId":"Zz9_yY-8xX7","title":{"simpleText":"Third"}}}
        ]}}}}]}},
      {"richSectionRenderer":{"content":{"reelShelfRenderer":{"title":{"runs":[{"text":"Shorts"}]},"items":[
        {"shortsLockupViewModel":{"onTap":{"innertubeCommand":{"reelWatchEndpoint":{"videoId":"Sh0rt_id-12"}}}}}
      ]}}}},
      {"richSectionRenderer":{"content":{"richShelfRenderer":{"title":{"simpleText":"Sponsored"},"contents":[
        {"richItemRenderer":{"content":{"adSlotRenderer":{}}}}
      ]}}}}
    ]}}
    """

    @Test
    fun readsEveryShelfWithItsItemsInOrder() {
        val shelves = readShelves(Json.parseToJsonElement(page))
        assertEquals(listOf("New this week", "Highlights", "Shorts"), shelves.map { it.title }, "the shelf of ads is left out")
        assertEquals(listOf("Ab3_dE-6gH9", "Cc3_dD-4eE5"), shelves[0].items.map { (it as Item.Video).id.value })
        assertEquals("Third", (shelves[1].items.single() as Item.Video).title)
        assertEquals(true, (shelves[2].items.single() as Item.Video).isShort)
    }

    @Test
    fun aPageWithoutShelvesHasNone() {
        assertEquals(emptyList(), readShelves(Json.parseToJsonElement("""{"contents":{}}""")))
    }
}
