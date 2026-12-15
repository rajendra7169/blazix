package com.blazify.video.ui.play

import com.blazify.video.ui.blocks.clickable
import com.blazify.video.ui.blocks.pointingHand
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.widthIn
import com.blazify.video.core.library.Moment
import com.blazify.video.core.video.CaptionTrack
import com.blazify.video.ui.blocks.NameDialog
import com.blazify.video.ui.blocks.Toggle
import com.blazify.video.ui.blocks.durationText
import com.blazify.video.ui.blocks.offScreen
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.blocks.songsText
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import kotlinx.coroutines.delay
import com.blazify.video.ui.frame.rememberPreferences

/**
 * When the sleep timer stops playing: after some minutes, when this video ends, or, for songs, once so many
 * [songs] have played to their end, the one playing counted first; [songs] counts down as each ends.
 */
data class SleepTimer(val minutes: Int?, val atEnd: Boolean, val songs: Int? = null) {
    val label: String get() = when {
        atEnd -> "End of video"
        minutes != null -> "$minutes min"
        songs != null -> songsText(songs)
        else -> "Off"
    }

    /** True when it stops at the end of what is playing now. */
    val stopsAtEnd: Boolean get() = atEnd || songs == 1

    companion object {
        val Off = SleepTimer(null, false)
    }
}

private enum class Page { Main, Quality, Speed, Captions, Audio, Sleep, Loop, Stats }

/**
 * The player's own settings for what is playing now: quality, speed,
 * captions, the audio language, repeat, the sleep timer and autoplay. They apply to this video;
 * the defaults live in Settings.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerSettingsSheet(
    state: PlayerState,
    playback: Playback,
    sheet: PlayerSheet,
    autoplay: Boolean,
    onAutoplay: (Boolean) -> Unit,
    onClose: () -> Unit,
    language: String? = null,
    onCaptionLanguage: (String) -> Unit = {},
    onTogether: (() -> Unit)? = null,
    statsFirst: Boolean = false,
) {
    var page by remember { mutableStateOf(if (statsFirst) Page.Stats else Page.Main) }
    val services = services
    // The second being marked as a moment, while its note is written.
    var marking by remember { mutableStateOf<Long?>(null) }
    marking?.let { at ->
        NameDialog("Moment at ${clock(at)}", "", "Save", hint = "A note, if you like", onDismiss = { marking = null }, onDone = { note ->
            state.id?.let { id ->
                services.library.mark(Moment(id, state.title.orEmpty(), state.channelName, "https://i.ytimg.com/vi/$id/hqdefault.jpg", at, note.trim()))
            }
            marking = null
            onClose()
        })
    }
    // The video's own caption tracks, for choosing a language.
    val tracks by produceState(emptyList<CaptionTrack>(), state.id) {
        value = state.id?.let { id -> offScreen { services.engine.captions.tracks(id).ifEmpty { services.downloads?.keptCaptionTracks(id).orEmpty() } } }.orEmpty()
    }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Blazix.colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
            when (page) {
                Page.Main -> {
                    ChoiceRow(BlazixIcons.Quality, "Quality", qualityText(state)) { page = Page.Quality }
                    ChoiceRow(BlazixIcons.Speed, "Speed", if (rememberPreferences().autoSpeed) "Auto · ${speedShort(state.speed)}" else speedLabel(state.speed)) { page = Page.Speed }
                    ChoiceRow(BlazixIcons.Captions, "Captions", if (!sheet.captions) "Off" else tracks.firstOrNull { it.languageCode == language }?.name ?: "On") { page = Page.Captions }
                    // Dubbed videos come with their sound in more than one language.
                    if (state.audioTracks.size > 1) {
                        ChoiceRow(BlazixIcons.Volume, "Audio", state.audioTracks.firstOrNull { it.id == state.audioTrack }?.name ?: "Auto") { page = Page.Audio }
                    }
                    SwitchRow(BlazixIcons.Music, "Sound only", "Saves data and battery: no picture until you turn it off", sheet.soundOnly, { on -> sheet.soundOnly = on })
                    SwitchRow(BlazixIcons.LoopOne, "Repeat", "Play this video again when it ends", sheet.looping, { on ->
                        sheet.looping = on
                        playback.setLooping(on)
                    })
                    ChoiceRow(BlazixIcons.Timer, "Sleep timer", sheet.sleep.label) { page = Page.Sleep }
                    onTogether?.let { open ->
                        ChoiceRow(BlazixIcons.Tv, "Watch together", help = "With friends, at the same moment") {
                            onClose()
                            open()
                        }
                    }
                    services.saveFrame?.let { save ->
                        ChoiceRow(BlazixIcons.ImportFile, "Save this frame", help = "To your photos") {
                            onClose()
                            save(sheet.video?.title)
                        }
                    }
                    services.openElsewhere?.let { open ->
                        // Offered only when there is an address with picture and sound together to hand over.
                        playback.linkForOtherApps()?.let { link ->
                            ChoiceRow(BlazixIcons.ExportFile, "Open in another player", help = "Another media player on this device") {
                                playback.pause()
                                onClose()
                                open(link, sheet.video?.title)
                            }
                        }
                    }
                    ChoiceRow(BlazixIcons.Touch, "On-the-go mode", help = "Big buttons, sound only") {
                        sheet.onTheGo = true
                        onClose()
                    }
                    // As in the service's app: full screen with every touch ignored until unlocked.
                    ChoiceRow(BlazixIcons.Lock, "Lock the screen", help = if (sheet.fullscreen) null else "Goes full screen") {
                        sheet.fullscreen = true
                        sheet.locked = true
                        onClose()
                    }
                    if (!state.live && state.durationMs > 0) {
                        ChoiceRow(BlazixIcons.Star, "Mark this moment", clock(state.positionMs)) { marking = state.positionMs }
                    }
                    if (!state.live && state.durationMs > 0) {
                        val from = sheet.loopFromMs
                        val to = sheet.loopToMs
                        ChoiceRow(
                            BlazixIcons.Loop,
                            "Loop a part",
                            when {
                                from != null && to != null -> "${clock(from)}–${clock(to)}"
                                from != null -> "From ${clock(from)}"
                                else -> "Off"
                            },
                        ) { page = Page.Loop }
                    }
                    SwitchRow(BlazixIcons.Next, "Autoplay", "Play the next video when this one ends", autoplay, onAutoplay)
                    // Some channels' marked parts are worth watching: skipping can be turned off for them alone.
                    val channel = sheet.video?.channelId
                    val chosen = rememberPreferences()
                    if (channel != null && chosen.skipSponsors) {
                        SwitchRow(
                            BlazixIcons.Skip,
                            "Skip marked parts on this channel",
                            "Sponsors and the other parts chosen in Settings, for ${sheet.video?.channelName ?: "this channel"}",
                            channel !in chosen.sponsorOffChannels,
                            { on -> services.preferences.update { it.copy(sponsorOffChannels = if (on) it.sponsorOffChannels - channel else it.sponsorOffChannels + channel) } },
                        )
                    }
                    ChoiceRow(BlazixIcons.Chart, "Stats for nerds") { page = Page.Stats }
                }
                Page.Quality -> {
                    Header("Quality") { page = Page.Main }
                    Pick("Auto", "Follows your settings for Wi-Fi and mobile data", !state.qualityPicked) {
                        playback.setQuality(null)
                        onClose()
                    }
                    state.qualities.forEach { height ->
                        val strained = state.smoothUpTo?.let { height > it } == true
                        // The downloaded copy says so: picked, it plays from the device again, the others stream.
                        val kept = height == state.downloadedHeight
                        val help = listOfNotNull("Downloaded".takeIf { kept }, qualityName(height), "May not play smoothly on this phone".takeIf { strained && !kept }).joinToString(" · ").ifEmpty { null }
                        Pick(state.qualityLabels[height] ?: "${height}p", help, state.qualityPicked && state.quality == height) {
                            playback.setQuality(height)
                            onClose()
                        }
                    }
                }
                Page.Speed -> {
                    Header("Speed") { page = Page.Main }
                    val channel = sheet.video?.channelId
                    val chosen = rememberPreferences()
                    val speeds = chosen.channelSpeeds
                    SpeedControl(state.speed, { speed ->
                        playback.setSpeed(speed)
                        // A speed picked by hand takes over from auto speed.
                        if (chosen.autoSpeed) services.preferences.update { it.copy(autoSpeed = false) }
                        // A channel kept at its own speed keeps the one set now.
                        if (channel != null && channel in speeds) services.preferences.update { it.copy(channelSpeeds = it.channelSpeeds + (channel to speed)) }
                    }, Modifier.padding(bottom = 4.dp))
                    SwitchRow(
                        null,
                        "Auto speed",
                        "Faster while they talk slowly, up to 2×, worked out from what's said in the captions",
                        chosen.autoSpeed,
                        { on -> services.preferences.update { it.copy(autoSpeed = on) } },
                    )
                    if (channel != null) {
                        SwitchRow(
                            null,
                            "Always this speed for ${sheet.video?.channelName ?: "this channel"}",
                            "Their videos start at ${speedShort(state.speed)}",
                            channel in speeds,
                            { on ->
                                services.preferences.update {
                                    it.copy(channelSpeeds = if (on) it.channelSpeeds + (channel to state.speed) else it.channelSpeeds - channel)
                                }
                            },
                        )
                    }
                    SwitchRow(
                        null,
                        "Pitch follows speed",
                        "Faster sounds higher and slower lower, like a record",
                        chosen.pitchFollowsSpeed,
                        { on -> services.preferences.update { it.copy(pitchFollowsSpeed = on) } },
                    )
                    if (playback.canShiftPitch) {
                        PitchControl(chosen.pitchSemitones, { semitones -> services.preferences.update { it.copy(pitchSemitones = semitones) } })
                    }
                }
                Page.Captions -> {
                    Header("Captions") { page = Page.Main }
                    Pick("Off", null, !sheet.captions) {
                        sheet.captions = false
                        onClose()
                    }
                    if (tracks.isEmpty()) Text("This video has no captions.", style = Blazix.type.caption, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                    tracks.forEach { track ->
                        Pick(track.name, if (track.isAutoGenerated) "Made by speech recognition" else null, sheet.captions && track.languageCode == language) {
                            sheet.captionLanguage = track.languageCode
                            sheet.captions = true
                            onCaptionLanguage(track.languageCode)
                            onClose()
                        }
                    }
                }
                Page.Audio -> {
                    Header("Audio") { page = Page.Main }
                    state.audioTracks.forEach { track ->
                        Pick(track.name ?: track.id.orEmpty(), null, state.audioTrack == track.id) {
                            playback.setAudioTrack(track.id)
                            onClose()
                        }
                    }
                }
                Page.Loop -> {
                    Header("Loop a part") { page = Page.Main }
                    Text(
                        "For practising: the part plays over and over. Set its start, play on to where it should end, then set its end.",
                        style = Blazix.type.caption,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                    )
                    val at = state.positionMs
                    val from = sheet.loopFromMs
                    Pick("Start here", "At ${clock(at)}${from?.let { ", instead of ${clock(it)}" }.orEmpty()}", false) {
                        sheet.loopFromMs = at
                        sheet.loopToMs = sheet.loopToMs?.takeIf { it > at + MIN_LOOP_MS }
                        onClose()
                    }
                    if (from != null && at > from + MIN_LOOP_MS) {
                        Pick("End here", "At ${clock(at)}: loops ${clock(from)} to ${clock(at)}", false) {
                            sheet.loopToMs = at.coerceAtMost(state.durationMs - END_ROOM_MS)
                            playback.seekTo(from)
                            onClose()
                        }
                    } else if (from != null) {
                        Text("Play on past the start, then come back here to set the end.", style = Blazix.type.caption, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                    }
                    SwitchRow(null, "Speed up each time", "Start slower, and each time round it plays a little faster, up to normal speed", sheet.loopSpeedsUp, { on -> sheet.loopSpeedsUp = on })
                    if (from != null) {
                        Pick("Stop looping", null, false) {
                            sheet.loopFromMs = null
                            sheet.loopToMs = null
                            onClose()
                        }
                    }
                }
                Page.Stats -> {
                    Header("Stats for nerds") { page = Page.Main }
                    // Read again every second while shown, so the buffer and the connection move.
                    val stats by produceState(playback.stats(), state.id) {
                        while (true) {
                            value = playback.stats()
                            delay(1000)
                        }
                    }
                    val lines = stats?.lines.orEmpty()
                    if (lines.isEmpty()) Text("Nothing is playing.", style = Blazix.type.caption, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                    lines.forEach { (name, value) ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(name, style = Blazix.type.caption, modifier = Modifier.width(118.dp))
                            Text(value, style = Blazix.type.body, modifier = Modifier.weight(1f))
                        }
                    }
                }
                Page.Sleep -> {
                    Header("Sleep timer") { page = Page.Main }
                    listOf(SleepTimer.Off, SleepTimer(15, false), SleepTimer(30, false), SleepTimer(45, false), SleepTimer(60, false), SleepTimer(null, true))
                        .forEach { timer ->
                            Pick(timer.label, null, sheet.sleep == timer) {
                                sheet.startSleep(timer)
                                onClose()
                            }
                        }
                }
            }
        }
    }
}

/**
 * One row of the sheet: its icon and name, with what it does under the name when that needs saying,
 * and on the right a short value, such as the quality in use. Every row keeps to one line for its name
 * however narrow the phone, so the sheet reads as a tidy list.
 */
@Composable
private fun ChoiceRow(icon: ImageVector, title: String, value: String = "", help: String? = null, onClick: () -> Unit) {
    SheetRow(icon, title, help, Modifier.clickable(onClick = onClick)) {
        if (value.isNotEmpty()) {
            Text(
                value,
                style = Blazix.type.label.copy(color = Blazix.colors.accent),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 132.dp),
            )
        }
        Icon(BlazixIcons.Forward, null, tint = Blazix.colors.faint, modifier = Modifier.size(16.dp))
    }
}

/** A row of the sheet that switches something on or off, lined up with the others. */
@Composable
private fun SwitchRow(icon: ImageVector?, title: String, help: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    SheetRow(icon, title, help, Modifier.pointingHand().toggleable(value = checked, role = Role.Switch, onValueChange = onChange)) {
        Toggle(checked)
    }
}

@Composable
private fun SheetRow(icon: ImageVector?, title: String, help: String?, modifier: Modifier, end: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().then(modifier).padding(horizontal = 20.dp, vertical = if (help == null) 14.dp else 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        icon?.let { Icon(it, null, tint = Blazix.colors.text, modifier = Modifier.padding(end = 4.dp).size(22.dp)) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = Blazix.type.title.copy(fontSize = Blazix.type.body.fontSize), maxLines = 1, overflow = TextOverflow.Ellipsis)
            help?.let { Text(it, style = Blazix.type.caption, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        end()
    }
}

@Composable
private fun Header(title: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onBack).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(BlazixIcons.Back, "Back", tint = Blazix.colors.text, modifier = Modifier.size(20.dp))
        Text(title, style = Blazix.type.heading)
    }
}

@Composable
private fun Pick(title: String, help: String?, chosen: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = Blazix.type.title.copy(fontSize = Blazix.type.body.fontSize, color = if (chosen) Blazix.colors.accent else Blazix.colors.text))
            help?.let { Text(it, style = Blazix.type.caption) }
        }
        if (chosen) Icon(BlazixIcons.Check, "Chosen", tint = Blazix.colors.accent, modifier = Modifier.size(20.dp))
    }
}

private fun qualityText(state: PlayerState): String {
    // A name with HDR in it only while HDR plays; one with the frame rate, such as "1080p60", once that quality is
    // picked, as the menu's pick plays at it, where Auto may keep to a lower rate.
    val now = state.quality?.let { height ->
        state.qualityLabels[height]?.takeIf { if (it.endsWith(" HDR")) state.hdr else state.qualityPicked } ?: "${height}p"
    } ?: "…"
    return if (state.qualityPicked) now else "Auto · $now"
}

/** 83000 as "1:23", 3723000 as "1:02:03". */
private fun clock(ms: Long): String = durationText(ms / 1000)

/** The shortest part worth looping, and the room left before the end so the video never ends while looping. */
private const val MIN_LOOP_MS = 1_000L
private const val END_ROOM_MS = 500L

/** What a picture height is called, such as "Full HD" for 1080; null below HD. */
internal fun qualityName(height: Int): String? = when {
    height >= 2160 -> "4K"
    height >= 1440 -> "2K"
    height >= 1080 -> "Full HD"
    height >= 720 -> "HD"
    else -> null
}

/** 1 as "Normal", 1.5 as "1.5×". */
fun speedLabel(speed: Float): String = if (speed == 1f) "Normal" else speedShort(speed)
