package com.blazify.video.core.cast

import com.blazify.video.core.net.Diagnostics
import com.blazify.video.core.net.Http
import com.blazify.video.core.settings.Kept
import com.russhwolf.settings.Settings
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer

/** Somewhere a video can play instead of on this phone: a TV, or a speaker for the sound. */
data class CastTarget(
    /** Its lasting id; the same device found twice keeps one. */
    val id: String,
    val name: String,
    /** What it is, such as "Chromecast" or "Samsung TV", when it says. */
    val model: String?,
    /** True for a speaker, which plays only the sound. */
    val speaker: Boolean,
    /** True for a TV linked by its code, which can be forgotten. */
    val linked: Boolean,
    /** False for a linked TV whose YouTube app isn't open now. */
    val online: Boolean,
)

/** How a target is reached. */
internal sealed interface CastRoute {
    /** A cast device on the network: a Chromecast, a TV with one built in, or a speaker. */
    data class Device(val address: String, val port: Int) : CastRoute

    /** A TV on the network that starts its YouTube app for a phone. */
    data class Dial(val appsUrl: String, val address: String) : CastRoute

    /** A TV linked by its code, reached through the service wherever it is. */
    data class Linked(val tv: LinkedTv) : CastRoute
}

/** Where videos play now, and what plays there. */
data class CastConnection(
    val target: CastTarget,
    val link: CastLink,
    val state: CastState,
    /** Why it couldn't connect or play, in words for the person; null when all is well. */
    val problem: String?,
)

/**
 * Playing to TVs and speakers instead of the phone, as the service's own app does, and
 * controlling them from the phone: the targets found on the network or linked by a TV's code, the
 * connection to one of them, and what plays there.
 *
 * TVs get the video through their own YouTube app, which plays it by itself while the phone
 * stays the remote. Speakers get the sound as a link from the phone. The platform finds devices on
 * the network and hands them in; everything else is the same on every platform.
 */
@OptIn(ExperimentalUuidApi::class)
class Casting internal constructor(
    http: Http,
    settings: Settings,
    private val sockets: CastSockets?,
    /** What a TV shows this phone as. */
    private val remoteName: String,
    private val findAudio: suspend (String) -> CastAudio?,
    private val now: () -> Long,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val http = http

    /** Linking TVs by their code. */
    val links = TvLinks(http, now)

    private val dial = DialApps(http)
    private val linked = Kept(settings, "cast.linked", ListSerializer(LinkedTv.serializer())) { emptyList() }
    private val remoteId: String = settings.getStringOrNull("cast.remote-id") ?: Uuid.random().toString().also { settings.putString("cast.remote-id", it) }

    /** A target with how it is reached. */
    private data class Reachable(val target: CastTarget, val route: CastRoute)

    private val found = MutableStateFlow<Map<String, Reachable>>(emptyMap())
    private val dialRound = MutableStateFlow<Set<String>>(emptySet())
    private val online = MutableStateFlow<Set<String>>(emptySet())

    /** The screen id of each found TV once connected to, so the same TV linked by its code isn't listed twice. */
    private val screensOfFound = MutableStateFlow<Map<String, String>>(emptyMap())

    /** Every target with its way there: TVs first, then speakers, then linked TVs that are off. */
    private val reachable: StateFlow<List<Reachable>> = combine(found, linked.flow, online, screensOfFound) { found, linked, online, screens ->
        val foundScreens = found.keys.mapNotNullTo(HashSet()) { screens[it] }
        val linkedTargets = linked.filter { it.screenId !in foundScreens }.map { tv ->
            Reachable(CastTarget("tv:${tv.screenId}", tv.name, null, speaker = false, linked = true, online = tv.screenId in online), CastRoute.Linked(tv))
        }
        (found.values + linkedTargets).sortedWith(compareBy<Reachable>({ !it.target.online }, { it.target.speaker }, { it.target.name.lowercase() }))
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** Where videos can play now: TVs first, then speakers, then linked TVs that are off. */
    val targets: StateFlow<List<CastTarget>> = reachable.map { list -> list.map { it.target } }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    private val connectionNow = MutableStateFlow<CastConnection?>(null)

    /** The connection to where videos play now, or null when they play on the phone. */
    val connection: StateFlow<CastConnection?> = connectionNow.asStateFlow()

    private var remote: CastRemote? = null
    private var connecting: Job? = null
    private var following: Job? = null

    /** Calls [onChange] with the targets and the connection now and after every change, until the handle is closed. */
    fun watch(onChange: (List<CastTarget>, CastConnection?) -> Unit): AutoCloseable {
        val job = scope.launch { combine(targets, connection) { list, now -> list to now }.collect { (list, now) -> onChange(list, now) } }
        return AutoCloseable { job.cancel() }
    }

    /** A cast device the platform found on the network: a Chromecast, a TV with one built in, or a speaker. */
    fun foundCastDevice(id: String, name: String, model: String?, speaker: Boolean, address: String, port: Int) {
        val key = "cast:${plainId(id)}"
        found.value = found.value.filterValues { other -> (other.route as? CastRoute.Dial)?.address != address } +
            (key to Reachable(CastTarget(key, name, model, speaker, linked = false, online = true), CastRoute.Device(address, port)))
    }

    /** A cast device gone from the network. */
    fun lostCastDevice(id: String) {
        found.value = found.value - "cast:${plainId(id)}"
    }

    /** Starts a round of looking for DIAL TVs: those not heard from again by [endDialSearch] are let go. */
    fun beginDialSearch() {
        dialRound.value = emptySet()
    }

    /** A TV that answered the DIAL search, with its description address from the answer. */
    fun foundDialTv(location: String, address: String) {
        scope.launch {
            val tv = dial.describe(location) ?: return@launch
            val key = "dial:${tv.id ?: plainId(location)}"
            dialRound.value = dialRound.value + key
            // A TV that is a cast device too is reached the cast way, which also sets its loudness.
            if (found.value.values.any { (it.route as? CastRoute.Device)?.address == address } || found.value.containsKey("cast:${tv.id}")) return@launch
            val name = tv.name ?: listOfNotNull(tv.maker, tv.model).joinToString(" ").ifBlank { "TV" }
            found.value = found.value + (key to Reachable(CastTarget(key, name, tv.model, speaker = false, linked = false, online = true), CastRoute.Dial(tv.appsUrl, address)))
        }
    }

    fun endDialSearch() {
        val heard = dialRound.value
        val playingOn = connectionNow.value?.target?.id
        found.value = found.value.filter { (key, _) -> !key.startsWith("dial:") || key in heard || key == playingOn }
    }

    /** Links the TV showing [code] and remembers it, ready to play to. */
    suspend fun linkWithCode(code: String): CodeAnswer {
        val answer = links.withCode(code)
        if (answer is CodeAnswer.Linked) {
            remember(answer.tv)
            online.value = online.value + answer.tv.screenId
        }
        return answer
    }

    /** Forgets the TV linked by its code with the target id [id]. */
    fun forget(id: String) {
        val screen = id.removePrefix("tv:")
        linked.change { list -> list.filter { it.screenId != screen } }
    }

    /** Asks which linked TVs have their YouTube app open now, for the list. */
    suspend fun checkLinked() {
        val tvs = linked.value
        if (tvs.isEmpty()) return
        online.value = links.online(tvs.map { links.fresh(it)?.also(::remember) ?: it })
    }

    /** Connects to the target [id], letting go of any other first. */
    fun connect(id: String) {
        // A TV linked a moment ago may not be listed yet.
        val way = reachable.value.firstOrNull { it.target.id == id }
            ?: linked.value.firstOrNull { "tv:${it.screenId}" == id }?.let { tv ->
                Reachable(CastTarget(id, tv.name, null, speaker = false, linked = true, online = true), CastRoute.Linked(tv))
            }
            ?: return
        val target = way.target
        disconnect(stopPlaying = false)
        connectionNow.value = CastConnection(target, CastLink.Connecting, CastState(), null)
        connecting = scope.launch {
            val made = reach(target, way.route)
            if (made == null || !made.open()) {
                Diagnostics.warn("cast", "couldn't connect to ${target.name} (${way.route::class.simpleName}): ${cantReach(target)}")
                made?.close(stopPlaying = false)
                if (connectionNow.value?.target?.id == id) connectionNow.value = CastConnection(target, CastLink.Gone, CastState(), cantReach(target))
                return@launch
            }
            remote = made
            Diagnostics.info("cast", "connected to ${target.name} (${way.route::class.simpleName})")
            following = scope.launch {
                val problems = (made as? SpeakerRemote)?.problem ?: MutableStateFlow(null)
                combine(made.state, made.link, problems) { state, link, problem -> Triple(state, link, problem) }.collect { (state, link, problem) ->
                    connectionNow.value = CastConnection(target, link, state, problem ?: if (link == CastLink.Gone) "The connection to ${target.name} ended." else null)
                }
            }
        }
    }

    /** Lets go of the TV or speaker; with [stopPlaying], what plays there stops too. Videos play on the phone again. */
    fun disconnect(stopPlaying: Boolean) {
        connecting?.cancel()
        following?.cancel()
        remote?.close(stopPlaying)
        remote = null
        connectionNow.value = null
    }

    /** Plays [video] where connected, from [startSeconds], with [queue] lined up after it on a TV. */
    fun play(video: CastVideo, startSeconds: Long, queue: List<String>) {
        remote?.play(video, startSeconds, queue)
    }

    fun resume() {
        remote?.resume()
    }

    fun pause() {
        remote?.pause()
    }

    fun seekTo(positionMs: Long) {
        remote?.seekTo(positionMs)
    }

    /** Sets the loudness where connected, 0 to 100. */
    fun setVolume(level: Int) {
        remote?.setVolume(level)
    }

    fun setMuted(muted: Boolean) {
        remote?.setMuted(muted)
    }

    fun setSpeed(speed: Float) {
        remote?.setSpeed(speed)
    }

    /** Whether the TV plays something of its own choosing when its queue runs out. */
    fun setAutoplay(on: Boolean) {
        remote?.setAutoplay(on)
    }

    fun addToQueue(videoId: String) {
        remote?.addToQueue(videoId)
    }

    /** Stops the video where connected, staying connected. */
    fun stopVideo() {
        remote?.stopVideo()
    }

    private suspend fun reach(target: CastTarget, route: CastRoute): CastRemote? = when (route) {
        is CastRoute.Linked -> links.fresh(route.tv)?.also(::remember)?.let(::tvRemote)
        is CastRoute.Dial -> dial.screenId(route.appsUrl)?.let { screen ->
            screensOfFound.value = screensOfFound.value + (target.id to screen)
            links.forScreen(screen, target.name)?.let(::tvRemote)
        }
        is CastRoute.Device -> sockets?.let { opener ->
            val device = CastDevice(route.address, route.port, opener, scope)
            if (target.speaker) {
                SpeakerRemote(device, findAudio, now, scope)
            } else if (!device.connect()) {
                null
            } else {
                val screen = device.youTubeScreenId()
                val tv = screen?.let { links.forScreen(it, target.name) }
                if (tv == null) {
                    device.close()
                    null
                } else {
                    screensOfFound.value = screensOfFound.value + (target.id to tv.screenId)
                    DeviceLoudness(tvRemote(tv), device, scope)
                }
            }
        }
    }

    private fun tvRemote(tv: LinkedTv) = TvRemote(http, links, tv, remoteName, remoteId, now, scope, renewed = ::remember)

    /** Keeps [tv] among the linked TVs when it was linked, with its newest pass. */
    private fun remember(tv: LinkedTv) {
        linked.change { list -> if (list.any { it.screenId == tv.screenId }) list.map { if (it.screenId == tv.screenId) tv else it } else list + tv }
    }

    private fun cantReach(target: CastTarget): String = when (reachable.value.firstOrNull { it.target.id == target.id }?.route) {
        is CastRoute.Linked -> "${target.name} didn't answer. Open YouTube on the TV and try again."
        is CastRoute.Dial -> "${target.name} didn't start YouTube. Open YouTube on the TV and try again."
        is CastRoute.Device -> if (target.speaker) "${target.name} couldn't be reached." else "${target.name} didn't start YouTube."
        null -> "${target.name} couldn't be reached."
    }
}

/**
 * A TV reached through a cast device built into it or plugged into it: the TV app plays the video,
 * and the loudness is the cast device's own, as its remote and the phone's buttons set it.
 */
private class DeviceLoudness(private val tv: CastRemote, private val device: CastDevice, scope: CoroutineScope) : CastRemote by tv {
    override val state: StateFlow<CastState> = combine(tv.state, device.volume) { state, volume ->
        if (volume == null) state else state.copy(volume = (volume.first * 100).toInt(), muted = volume.second)
    }.stateIn(scope, SharingStarted.Eagerly, tv.state.value)

    override fun setVolume(level: Int) = device.setVolume(level.coerceIn(0, 100) / 100f)

    override fun setMuted(muted: Boolean) = device.setMuted(muted)

    override fun close(stopPlaying: Boolean) {
        tv.close(stopPlaying)
        device.close()
    }
}
