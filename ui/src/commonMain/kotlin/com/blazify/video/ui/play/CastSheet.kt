package com.blazify.video.ui.play

import com.blazify.video.ui.blocks.LogoLoader
import com.blazify.video.ui.blocks.keepsTypedKeys
import androidx.compose.foundation.background
import com.blazify.video.ui.blocks.pointingHand
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.blazify.video.core.cast.CastLink
import com.blazify.video.core.cast.CastTarget
import com.blazify.video.core.cast.Casting
import com.blazify.video.core.cast.CodeAnswer
import com.blazify.video.ui.blocks.PrimaryButton
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.launch

/** Whether the list of TVs and speakers is open; it lives over the whole app, so whatever opened it may go away. */
object CastChooser {
    var open by mutableStateOf(false)
}

/** The cast button: lit while videos play on a TV or speaker. Opens [CastSheet]; nothing where the platform can't cast. */
@Composable
fun CastButton(tint: Color, modifier: Modifier = Modifier, size: Int = 22) {
    val casting = services.casting ?: return
    val now by casting.connection.collectAsState()
    val on = now != null && now?.link != CastLink.Gone
    Box(modifier.size(44.dp).clip(CircleShape).clickable { CastChooser.open = true }, contentAlignment = Alignment.Center) {
        Icon(BlazixIcons.Cast, if (on) "Casting" else "Cast", tint = if (on) Blazix.colors.accent else tint, modifier = Modifier.size(size.dp))
    }
}

/** Shows [CastSheet] whenever something asked for it; placed once, over the whole app. */
@Composable
fun CastChooserHost() {
    val casting = services.casting ?: return
    if (CastChooser.open) CastSheet(casting, onClose = { CastChooser.open = false })
}

/**
 * Where videos play: the TVs and speakers on this Wi-Fi and the TVs linked by their code, to
 * pick from; or, while one plays, its name, its loudness and Stop casting. Any TV with YouTube can
 * be linked by the code it shows, wherever it is.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CastSheet(casting: Casting, onClose: () -> Unit) {
    val services = services
    val colors = Blazix.colors
    val targets by casting.targets.collectAsState()
    val now by casting.connection.collectAsState()
    var linking by remember { mutableStateOf(false) }
    // Each look around the Wi-Fi, and whether it has gone on long enough to say nothing answered; a TV that
    // answers later still shows.
    var round by remember { mutableIntStateOf(0) }
    var gaveUp by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { casting.checkLinked() }
    LaunchedEffect(round) {
        gaveUp = false
        services.searchCast?.invoke()
        delay(LOOKING_MS)
        gaveUp = true
    }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = colors.surface) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val up = now?.takeIf { it.link != CastLink.Gone }
            if (up != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(if (up.target.speaker) BlazixIcons.Speaker else BlazixIcons.Tv, null, tint = colors.accent, modifier = Modifier.size(28.dp))
                    Column(Modifier.weight(1f)) {
                        Text(up.target.name, style = Blazix.type.heading, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            when (up.link) {
                                CastLink.Connecting -> "Connecting…"
                                CastLink.Reconnecting -> "Reconnecting…"
                                else -> if (up.state.videoId == null) "Connected" else "Playing here"
                            },
                            style = Blazix.type.caption.copy(color = colors.muted),
                        )
                    }
                    if (up.link != CastLink.Connected) LogoLoader(size = 20.dp)
                }
                up.problem?.let { Text(it, style = Blazix.type.caption.copy(color = colors.muted)) }
                var level by remember { mutableFloatStateOf(up.state.volume.toFloat()) }
                LaunchedEffect(up.state.volume) { level = up.state.volume.toFloat() }
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(BlazixIcons.Volume, "Loudness", tint = colors.muted, modifier = Modifier.size(22.dp).clip(CircleShape).clickable { casting.setMuted(!up.state.muted) })
                    Slider(
                        value = if (up.state.muted) 0f else level,
                        onValueChange = { level = it },
                        onValueChangeFinished = { casting.setVolume(level.toInt()) },
                        valueRange = 0f..100f,
                        modifier = Modifier.weight(1f).pointingHand(),
                        colors = SliderDefaults.colors(thumbColor = colors.accent, activeTrackColor = colors.accent, inactiveTrackColor = colors.raised),
                    )
                }
                CastPill("Stop casting", Modifier.fillMaxWidth().padding(top = 12.dp)) {
                    casting.disconnect(stopPlaying = true)
                    onClose()
                }
                return@Column
            }
            Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(BlazixIcons.Cast, null, tint = colors.accent, modifier = Modifier.size(26.dp))
                Text("Play on a TV or speaker", style = Blazix.type.heading)
            }
            now?.problem?.let { Text(it, style = Blazix.type.caption.copy(color = colors.accent), modifier = Modifier.padding(bottom = 6.dp)) }
            if (targets.isEmpty() && !gaveUp) {
                Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LogoLoader(size = 18.dp)
                    Text("Looking for TVs and speakers on this Wi-Fi…", style = Blazix.type.body.copy(color = colors.muted))
                }
            } else if (targets.isEmpty()) {
                Column(Modifier.padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("No TV or speaker found", style = Blazix.type.title)
                    Text(
                        "Check that it's switched on and on the same Wi-Fi as this phone, then look again.",
                        style = Blazix.type.caption.copy(color = colors.muted),
                    )
                    CastPill("Look again", Modifier.fillMaxWidth().padding(top = 8.dp)) { round++ }
                }
            }
            targets.forEach { target ->
                TargetRow(target, onPick = { casting.connect(target.id) }, onForget = if (target.linked) ({ casting.forget(target.id) }) else null)
            }
            ActionRow(BlazixIcons.Plus, "Link with TV code", "For a TV with YouTube anywhere, even on another network") { linking = true }
            services.outputPicker?.let { pick -> ActionRow(BlazixIcons.Volume, "Bluetooth and this phone", null) { pick(); onClose() } }
            Text(
                "TVs and speakers show up when they're on the same Wi-Fi as this phone. To link a TV by its code, open YouTube on the TV, then Settings, then Link with TV code.",
                style = Blazix.type.caption.copy(color = colors.faint),
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
    if (linking) {
        TvCodeDialog(casting, onLinked = { id ->
            linking = false
            casting.connect(id)
        }, onDismiss = { linking = false })
    }
}

/** How long the sheet looks before it says no TV or speaker answered. */
private const val LOOKING_MS = 9_000L

@Composable
private fun TargetRow(target: CastTarget, onPick: () -> Unit, onForget: (() -> Unit)?) {
    val colors = Blazix.colors
    Row(
        Modifier.fillMaxWidth().clip(BlazixShapes.small).clickable(onClick = onPick).padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(if (target.speaker) BlazixIcons.Speaker else BlazixIcons.Tv, null, tint = if (target.online) colors.text else colors.faint, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            Text(target.name, style = Blazix.type.body.copy(color = if (target.online) colors.text else colors.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
            val detail = when {
                target.linked && !target.online -> "Linked TV · open YouTube on it to play"
                target.linked -> "Linked TV"
                else -> target.model
            }
            detail?.let { Text(it, style = Blazix.type.caption.copy(color = colors.muted), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        onForget?.let { forget ->
            Icon(BlazixIcons.Close, "Forget ${target.name}", tint = colors.faint, modifier = Modifier.size(36.dp).clip(CircleShape).clickable(onClick = forget).padding(8.dp))
        }
    }
}

@Composable
private fun ActionRow(icon: ImageVector, title: String, detail: String?, onClick: () -> Unit) {
    val colors = Blazix.colors
    Row(
        Modifier.fillMaxWidth().clip(BlazixShapes.small).clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, tint = colors.accent, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = Blazix.type.body)
            detail?.let { Text(it, style = Blazix.type.caption.copy(color = colors.muted)) }
        }
    }
}

@Composable
private fun CastPill(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val accent = Blazix.colors.accent
    val shape = RoundedCornerShape(28.dp)
    Box(modifier.height(46.dp).clip(shape).border(2.dp, accent, shape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(label, style = Blazix.type.label.copy(fontWeight = FontWeight.Bold))
    }
}

/**
 * Asks for the code a TV shows under YouTube's Settings, Link with TV code, and links that TV;
 * [onLinked] gets its target id.
 */
@Composable
private fun TvCodeDialog(casting: Casting, onLinked: (String) -> Unit, onDismiss: () -> Unit) {
    val colors = Blazix.colors
    val scope = rememberCoroutineScope()
    var digits by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    fun link() {
        if (busy) return
        if (digits.length != CODE_DIGITS) {
            problem = "The code has 12 numbers."
            return
        }
        busy = true
        problem = null
        scope.launch {
            when (val answer = casting.linkWithCode(digits)) {
                is CodeAnswer.Linked -> onLinked("tv:${answer.tv.screenId}")
                CodeAnswer.WrongCode -> problem = "That code didn't work. Check the code on the TV and try again."
                CodeAnswer.NoConnection -> problem = "No connection. Try again when this phone is online."
            }
            busy = false
        }
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().clip(BlazixShapes.card).background(colors.surface).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Link with TV code", style = Blazix.type.heading)
            Text("On the TV, open YouTube, then Settings, then Link with TV code, and type the code it shows.", style = Blazix.type.caption.copy(color = colors.muted))
            BasicTextField(
                value = digits,
                visualTransformation = GroupedCode,
                onValueChange = { typed ->
                    digits = typed.filter { it.isDigit() }.take(CODE_DIGITS)
                    problem = null
                },
                singleLine = true,
                textStyle = Blazix.type.heading.copy(fontSize = 22.sp, letterSpacing = 2.sp, textAlign = TextAlign.Center, color = colors.text),
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { link() }),
                modifier = Modifier.keepsTypedKeys().fillMaxWidth().focusRequester(focus),
                decorationBox = { field ->
                    Box(
                        Modifier.fillMaxWidth().height(56.dp).clip(BlazixShapes.small).background(colors.raised).padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (digits.isEmpty()) Text("000 000 000 000", style = Blazix.type.heading.copy(fontSize = 22.sp, letterSpacing = 2.sp, color = colors.faint))
                        field()
                    }
                },
            )
            problem?.let { Text(it, style = Blazix.type.caption.copy(color = colors.accent)) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                if (busy) LogoLoader(size = 20.dp)
                Text("Cancel", style = Blazix.type.label.copy(color = colors.muted), modifier = Modifier.clip(BlazixShapes.pill).clickable(onClick = onDismiss).padding(14.dp, 10.dp))
                PrimaryButton("Link", onClick = ::link)
            }
        }
    }
}

/** The code's numbers shown in threes, "534 658 278 029", as the TV shows them. */
private object GroupedCode : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val shown = text.text.chunked(3).joinToString(" ")
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int = offset + (offset - 1).coerceAtLeast(0) / 3
            override fun transformedToOriginal(offset: Int): Int = (offset - offset / 4).coerceIn(0, text.length)
        }
        return TransformedText(AnnotatedString(shown), mapping)
    }
}

private const val CODE_DIGITS = 12
