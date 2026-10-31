package com.blazify.video.ui.play

import com.blazify.video.ui.blocks.keepsTypedKeys
import androidx.compose.foundation.background
import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blazify.video.core.VideoId
import com.blazify.video.core.browse.Item
import com.blazify.video.core.together.FollowStep
import com.blazify.video.core.together.LeadStep
import com.blazify.video.core.together.LocalPlay
import com.blazify.video.core.together.TogetherMember
import com.blazify.video.core.together.TogetherRules
import com.blazify.video.core.together.TogetherState
import com.blazify.video.core.together.TogetherVideo
import com.blazify.video.core.music.isSong
import com.blazify.video.core.video.Image
import com.blazify.video.ui.blocks.PrimaryButton
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.rememberAccount
import com.blazify.video.ui.frame.rememberPreferences
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.delay

/**
 * Keeps this phone's player in step with the watch-together room, for as long as it is in one:
 * as the host, telling the room what plays, and when it plays, pauses or jumps; as a guest,
 * opening what the host plays and staying at their moment, moved back should it drift.
 */
@Composable
internal fun TogetherRunner(navigator: Navigator) {
    val services = services
    val together = services.together ?: return
    val state by together.state.collectAsState()
    val room = state as? TogetherState.InRoom ?: return
    val playback = services.playback
    val sheet = navigator.player
    LaunchedEffect(room.code, room.isHost) {
        var readyFor: String? = null
        var seekedAt = 0L
        while (true) {
            val now = playback.state.value
            val local = LocalPlay(now.id, now.positionMs, now.playing, now.loading)
            val serverNow = together.serverNow()
            val roomPlay = together.playback.value
            if (room.isHost) {
                // A video opened from a link has its title from the player until its page is read.
                val video = sheet.video?.takeIf { !it.isSong && !it.isLive && !it.isShort }?.toTogether()?.let { shared ->
                    shared.copy(
                        title = shared.title.ifBlank { now.title.orEmpty() },
                        channel = shared.channel.ifBlank { now.channelName.orEmpty() },
                        durationMs = shared.durationMs.takeIf { it > 0 } ?: now.durationMs.takeIf { now.id == shared.id && it > 0 } ?: 0,
                    )
                }
                TogetherRules.lead(roomPlay, local, video, serverNow).forEach { step ->
                    when (step) {
                        is LeadStep.Share -> together.share(step.video)
                        is LeadStep.Play -> together.play(step.atMs)
                        is LeadStep.Pause -> together.pause(step.atMs)
                        is LeadStep.Seek -> together.seek(step.atMs)
                    }
                }
            } else {
                TogetherRules.follow(roomPlay, local, serverNow).forEach { step ->
                    when (step) {
                        is FollowStep.Open -> {
                            sheet.startAt = step.atMs / 1000
                            step.video.toItem()?.let(sheet::open)
                        }
                        // Moved once, it is given time to settle before being moved again.
                        is FollowStep.SeekTo -> if (serverNow - seekedAt > SETTLE_MS) {
                            seekedAt = serverNow
                            playback.seekTo(step.atMs)
                        }
                        FollowStep.Play -> playback.play()
                        FollowStep.Pause -> playback.pause()
                    }
                }
                val id = roomPlay.video?.id
                if (id != null && now.id == id && !now.loading && readyFor != id) {
                    together.ready(id)
                    readyFor = id
                }
            }
            delay(TICK_MS)
        }
    }
}

/** The room's video as this app's own, to open it. */
private fun TogetherVideo.toItem(): Item.Video? = VideoId.of(id)?.let { videoId ->
    Item.Video(
        id = videoId,
        title = title,
        channelName = channel.ifBlank { null },
        channelId = null,
        lengthSeconds = durationMs.takeIf { it > 0 }?.div(1000),
        viewsText = null,
        publishedText = null,
        thumbnails = listOfNotNull(picture.takeIf { it.isNotBlank() }?.let { Image(it, null, null) }),
        isLive = false,
        isShort = false,
        badges = emptyList(),
    )
}

/** This app's video as the room passes it around. */
private fun Item.Video.toTogether() = TogetherVideo(
    id = id.value,
    title = title,
    channel = channelName.orEmpty(),
    durationMs = (lengthSeconds ?: 0) * 1000,
    picture = "https://i.ytimg.com/vi/${id.value}/mqdefault.jpg",
)

/**
 * Watching together, as a sheet: out of a room, a name and the choice to start one or join one by
 * its code; in one, its code to share, who is in it, who asks to come in, and the way out.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchTogetherSheet(onClose: () -> Unit, code: String? = null) {
    val services = services
    val together = services.together ?: return onClose()
    val state by together.state.collectAsState()
    val asking by together.asking.collectAsState()
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Blazix.colors.surface) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(Blazix.colors.accent.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                    Icon(BlazixIcons.Person, null, Modifier.size(18.dp), tint = Blazix.colors.accent)
                }
                Text("Watch together", style = Blazix.type.heading)
            }
            when (val now = state) {
                TogetherState.Connecting -> Waiting("Reaching the watch-together server…", "After a quiet while it can take up to a minute to wake.") { together.leave() }
                is TogetherState.Asking -> Waiting("Asking to join room ${now.code}…", "The host lets you in.") { together.leave() }
                is TogetherState.InRoom -> InRoom(now, asking, onClose)
                else -> OutOfRoom((now as? TogetherState.Ended)?.reason, code)
            }
        }
    }
}

@Composable
private fun OutOfRoom(problem: String?, preset: String?) {
    val services = services
    val together = services.together ?: return
    val prefs = rememberPreferences()
    val account = rememberAccount()
    var name by remember { mutableStateOf(prefs.togetherName.ifBlank { account?.name.orEmpty() }) }
    var code by remember { mutableStateOf(preset.orEmpty()) }
    fun keepName() {
        if (name.isNotBlank() && name != prefs.togetherName) services.preferences.update { it.copy(togetherName = name.trim()) }
    }
    Text(
        "Watch the same video at the same moment as friends who have Blazix. The host chooses what plays, and pauses and moves through it for everyone.",
        style = Blazix.type.body.copy(color = Blazix.colors.muted),
    )
    problem?.let { Text(it, style = Blazix.type.caption.copy(color = Blazix.colors.accent)) }
    Field(name, { name = it.take(NAME_MOST) }, "Your name, as others see it")
    PrimaryButton("Start a room", onClick = {
        keepName()
        together.create(name)
    }, modifier = Modifier.fillMaxWidth())
    Text("Or join a friend's room", style = Blazix.type.label.copy(color = Blazix.colors.muted), modifier = Modifier.padding(top = 4.dp))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.weight(1f)) { Field(code, { code = TogetherRules.tidyCode(it).take(CODE_MOST) }, "Room code", capitals = true) }
        Text(
            "Join",
            style = Blazix.type.label.copy(color = if (code.length >= CODE_LEAST) Blazix.colors.accent else Blazix.colors.faint, fontWeight = FontWeight.SemiBold),
            modifier = Modifier.clip(BlazixShapes.pill).clickable(enabled = code.length >= CODE_LEAST) {
                keepName()
                together.join(code, name)
            }.padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
}

@Composable
private fun InRoom(room: TogetherState.InRoom, asking: List<TogetherMember>, onClose: () -> Unit) {
    val services = services
    val together = services.together ?: return
    Column(
        Modifier.fillMaxWidth().clip(BlazixShapes.card).background(Blazix.colors.raised).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Room code", style = Blazix.type.caption)
        Text(room.code, style = Blazix.type.display.copy(fontSize = 30.sp, letterSpacing = 4.sp, fontWeight = FontWeight.Bold))
        PrimaryButton("Share the invitation", onClick = { services.share(TogetherRules.invitation(room.code)) })
    }
    Text(
        if (room.isHost) "You choose what plays. Open any video and everyone watches it with you, at your moment."
        else "${room.host?.name ?: "The host"} chooses what plays. Your player follows theirs.",
        style = Blazix.type.body.copy(color = Blazix.colors.muted),
    )
    if (room.isHost && asking.isNotEmpty()) {
        Text("Asking to join", style = Blazix.type.label.copy(color = Blazix.colors.muted))
        asking.forEach { person ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(person.name, style = Blazix.type.title, modifier = Modifier.weight(1f))
                Text("Not now", style = Blazix.type.label.copy(color = Blazix.colors.muted), modifier = Modifier.clip(BlazixShapes.pill).clickable { together.turnAway(person.id) }.padding(12.dp, 8.dp))
                PrimaryButton("Let in", onClick = { together.letIn(person.id) })
            }
        }
    }
    Text("In the room · ${room.members.size}", style = Blazix.type.label.copy(color = Blazix.colors.muted))
    room.members.forEach { person -> MemberRow(person, room) }
    Text(
        "Leave the room",
        style = Blazix.type.label.copy(color = Blazix.colors.accent, fontWeight = FontWeight.SemiBold),
        modifier = Modifier.clip(BlazixShapes.pill).clickable {
            together.leave()
            onClose()
        }.padding(horizontal = 4.dp, vertical = 8.dp),
    )
}

@Composable
private fun MemberRow(person: TogetherMember, room: TogetherState.InRoom) {
    val together = services.together ?: return
    var choosing by remember { mutableStateOf(false) }
    Column {
        Row(
            Modifier.fillMaxWidth().clip(BlazixShapes.small)
                .clickable(enabled = room.isHost && person.id != room.me) { choosing = !choosing }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.size(32.dp).clip(CircleShape).background(Blazix.colors.raised), contentAlignment = Alignment.Center) {
                Text(person.name.take(1).uppercase(), style = Blazix.type.label)
            }
            Text(
                person.name + if (person.id == room.me) " (you)" else "",
                style = Blazix.type.body.copy(color = if (person.connected) Blazix.colors.text else Blazix.colors.faint),
                modifier = Modifier.weight(1f),
            )
            if (person.id == room.hostId) {
                Text("Host", style = Blazix.type.caption.copy(color = Blazix.colors.accent, fontWeight = FontWeight.SemiBold))
            } else if (!person.connected) {
                Text("Reconnecting", style = Blazix.type.caption)
            }
        }
        if (choosing) {
            Row(Modifier.padding(start = 42.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Make host", style = Blazix.type.label.copy(color = Blazix.colors.accent), modifier = Modifier.clip(BlazixShapes.pill).clickable {
                    together.makeHost(person.id)
                    choosing = false
                }.padding(10.dp, 6.dp))
                Text("Remove", style = Blazix.type.label.copy(color = Blazix.colors.muted), modifier = Modifier.clip(BlazixShapes.pill).clickable {
                    together.remove(person.id)
                    choosing = false
                }.padding(10.dp, 6.dp))
            }
        }
    }
}

@Composable
private fun Waiting(words: String, help: String, onCancel: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CircularProgressIndicator(Modifier.size(22.dp), color = Blazix.colors.accent, strokeWidth = 2.dp)
        Column(Modifier.weight(1f)) {
            Text(words, style = Blazix.type.title)
            Text(help, style = Blazix.type.caption)
        }
    }
    Text("Cancel", style = Blazix.type.label.copy(color = Blazix.colors.muted), modifier = Modifier.clip(BlazixShapes.pill).clickable(onClick = onCancel).padding(horizontal = 4.dp, vertical = 8.dp))
}

/** One line to type in, as the app's other fields look. */
@Composable
private fun Field(text: String, onChange: (String) -> Unit, hint: String, capitals: Boolean = false) {
    BasicTextField(
        value = text,
        onValueChange = onChange,
        singleLine = true,
        textStyle = Blazix.type.body.copy(color = Blazix.colors.text, letterSpacing = if (capitals) 2.sp else 0.sp),
        cursorBrush = SolidColor(Blazix.colors.accent),
        keyboardOptions = KeyboardOptions(capitalization = if (capitals) KeyboardCapitalization.Characters else KeyboardCapitalization.Words),
        modifier = Modifier.keepsTypedKeys().fillMaxWidth(),
        decorationBox = { field ->
            Box(
                Modifier.fillMaxWidth().height(48.dp).clip(BlazixShapes.small).background(Blazix.colors.raised).padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (text.isEmpty()) Text(hint, style = Blazix.type.body.copy(color = Blazix.colors.faint))
                field()
            }
        },
    )
}

/**
 * A small pill over the open video while in a room: a live dot and how many are watching, or that
 * the host chooses, opening the room's sheet on a tap.
 */
@Composable
internal fun TogetherPill(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val together = services.together ?: return
    val state by together.state.collectAsState()
    val room = state as? TogetherState.InRoom ?: return
    Row(
        modifier.clip(BlazixShapes.pill).background(Blazix.colors.accent.copy(alpha = 0.15f)).clickable(onClick = onOpen).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(Blazix.colors.accent))
        Text(
            if (room.isHost) "Watching together · ${room.members.size}" else "${room.host?.name ?: "The host"} chooses what plays",
            style = Blazix.type.label.copy(color = Blazix.colors.accent, fontWeight = FontWeight.SemiBold),
        )
    }
}

/** How often the room and the player are compared. */
private const val TICK_MS = 700L

/** How long a guest moved in time is left to settle before being moved again. */
private const val SETTLE_MS = 3_000L

private const val NAME_MOST = 24
private const val CODE_LEAST = 4
private const val CODE_MOST = 12
