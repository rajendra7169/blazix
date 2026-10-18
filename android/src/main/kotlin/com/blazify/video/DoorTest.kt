package com.blazify.video

import com.blazify.video.core.VideoId
import com.blazify.video.core.net.Http
import com.blazify.video.core.script.Challenges
import com.blazify.video.core.script.ScriptRunner
import com.blazify.video.core.service.ClientProfiles
import com.blazify.video.core.service.PlayerScripts
import com.blazify.video.core.service.PlayerService
import com.blazify.video.core.service.Resolution
import com.blazify.video.core.service.StreamCheck
import com.blazify.video.core.service.StreamResolver
import com.blazify.video.core.service.Visitor
import com.blazify.video.core.video.PlaybackWish

/**
 * For checking a backup door on a real phone: typing a door's name before the
 * link, as in `tv <link>`, resolves through that door alone. Null when the text
 * doesn't start with a door's name.
 */
suspend fun resolveThroughOneDoor(text: String, wish: PlaybackWish): Resolution? {
    val parts = text.trim().split(Regex("\\s+"), limit = 2)
    if (parts.size != 2) return null
    val door = ClientProfiles.defaults.profiles.firstOrNull { it.key == parts[0] } ?: return null
    val id = VideoId.fromLink(parts[1]) ?: return null
    val http = Http()
    return try {
        ScriptRunner().use { runner ->
            StreamResolver(PlayerService(http), PlayerScripts(http), StreamCheck(http), Visitor(http), Challenges(runner)) {
                listOf(door)
            }.resolve(id, wish)
        }
    } finally {
        http.close()
    }
}
