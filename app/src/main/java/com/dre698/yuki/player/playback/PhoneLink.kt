package com.dre698.yuki.player.playback

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.net.URLEncoder
import java.util.UUID
import kotlin.math.abs

/**
 * Phone to phone casting. A phone with "receive" on advertises itself on the Wi-Fi; the sending phone asks it to
 * join, and it then follows that phone's [StreamServer] the same way the browser page does.
 */
object PhoneLink {
    data class Phone(val name: String, val host: String, val port: Int)

    private const val TYPE = "_yukiplayer._tcp."
    private val main = Handler(Looper.getMainLooper())

    private val receivingState = MutableStateFlow(false)
    val receiving = receivingState.asStateFlow()
    private val joinedState = MutableStateFlow<String?>(null)
    /** Address of the phone this one is playing for, or null. */
    val joined = joinedState.asStateFlow()
    private val phoneState = MutableStateFlow<List<Phone>>(emptyList())
    val phones = phoneState.asStateFlow()

    private var socket: ServerSocket? = null
    private var registration: NsdManager.RegistrationListener? = null
    private var discovery: NsdManager.DiscoveryListener? = null
    @Volatile private var ownName: String? = null

    // Receiver state, main thread only except [session].
    @Volatile private var session: String? = null
    private var speaker: ExoPlayer? = null
    private var songId: String? = null
    private var fixedAt = 0L

    private fun nsd(context: Context) = context.applicationContext.getSystemService(NsdManager::class.java)

    fun startReceiving(context: Context): Boolean {
        if (socket != null) return true
        val app = context.applicationContext
        val server = runCatching { ServerSocket(0) }.getOrNull() ?: return false
        socket = server
        val info = NsdServiceInfo().apply {
            serviceName = "Yuki ${Build.MODEL}"
            serviceType = TYPE
            port = server.localPort
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(i: NsdServiceInfo) { ownName = i.serviceName }
            override fun onRegistrationFailed(i: NsdServiceInfo, error: Int) {}
            override fun onServiceUnregistered(i: NsdServiceInfo) {}
            override fun onUnregistrationFailed(i: NsdServiceInfo, error: Int) {}
        }
        registration = listener
        runCatching { nsd(app).registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
        receivingState.value = true
        Thread {
            while (!server.isClosed) {
                val client = runCatching { server.accept() }.getOrNull() ?: break
                runCatching { client.use { accept(app, it) } }
            }
        }.start()
        return true
    }

    fun stopReceiving(context: Context) {
        registration?.let { runCatching { nsd(context).unregisterService(it) } }
        registration = null
        ownName = null
        runCatching { socket?.close() }
        socket = null
        receivingState.value = false
        leave()
    }

    private fun accept(app: Context, client: Socket) {
        client.soTimeout = 5_000
        val target = client.getInputStream().bufferedReader().readLine()?.split(" ")?.getOrNull(1) ?: return
        if (target.substringBefore('?') != "/join") return
        val query = target.substringAfter('?', "").split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
        val port = query["port"]?.toIntOrNull() ?: return
        val pin = query["pin"]?.takeIf { p -> p.isNotEmpty() && p.all(Char::isDigit) } ?: return
        val host = client.inetAddress.hostAddress ?: return
        client.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
        main.post { join(app, host, port, pin) }
    }

    private fun join(app: Context, host: String, port: Int, pin: String) {
        leave()
        val cid = UUID.randomUUID().toString().take(8)
        session = cid
        joinedState.value = host
        speaker = ExoPlayer.Builder(app)
            .setAudioAttributes(
                AudioAttributes.Builder().setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).setUsage(C.USAGE_MEDIA).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
            .apply {
                addListener(object : Player.Listener {
                    // Something else took over on this phone, or the headphones were pulled.
                    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                        if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS ||
                            reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY
                        ) main.post(::leave)
                    }
                })
            }
        val base = "http://$host:$port"
        val auth = "?pin=$pin&cid=$cid"
        Thread {
            var misses = 0
            var selected = false
            while (session == cid && misses < 5) {
                val state = runCatching { JSONObject(get("$base/state$auth")) }.getOrNull()
                if (state == null) {
                    misses++
                } else {
                    misses = 0
                    if (!selected && state.has("id")) {
                        selected = runCatching { get("$base/cmd$auth&do=here") }.isSuccess
                    } else {
                        main.post { if (session == cid) follow(state, "$base/audio$auth") }
                    }
                }
                Thread.sleep(1_000)
            }
            main.post { if (session == cid) leave() }
        }.start()
    }

    private fun follow(state: JSONObject, audio: String) {
        val player = speaker ?: return
        val id = state.optString("id")
        if (id.isEmpty()) return player.pause()
        val position = (state.optDouble("pos", 0.0) * 1000).toLong()
        if (id != songId) {
            songId = id
            fixedAt = System.currentTimeMillis()
            // The server matches the id in its Uri-encoded form.
            player.setMediaItem(MediaItem.fromUri("$audio&id=${android.net.Uri.encode(id)}"), position)
            player.prepare()
        } else if (player.playbackState == Player.STATE_READY && !state.optBoolean("buffering") &&
            abs(player.currentPosition - position) > 1_500 && System.currentTimeMillis() - fixedAt > 4_000
        ) {
            fixedAt = System.currentTimeMillis()
            player.seekTo(position)
        }
        player.volume = state.optDouble("volume", 1.0).toFloat()
        player.playWhenReady = state.optBoolean("active") && state.optBoolean("playing")
    }

    fun leave() {
        session = null
        songId = null
        speaker?.release()
        speaker = null
        joinedState.value = null
    }

    private fun get(url: String): String {
        val link = URL(url).openConnection() as HttpURLConnection
        link.connectTimeout = 4_000
        link.readTimeout = 4_000
        // The sender names this phone in its device list from the agent.
        link.setRequestProperty("User-Agent", "YukiPhone/${URLEncoder.encode(Build.MODEL, "UTF-8")}")
        return try {
            check(link.responseCode == 200)
            link.inputStream.bufferedReader().use { it.readText() }
        } finally {
            link.disconnect()
        }
    }

    fun startDiscovery(context: Context) {
        if (discovery != null) return
        val manager = nsd(context)
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) {}
            override fun onDiscoveryStopped(type: String) {}
            override fun onStartDiscoveryFailed(type: String, error: Int) {}
            override fun onStopDiscoveryFailed(type: String, error: Int) {}
            override fun onServiceLost(info: NsdServiceInfo) {
                phoneState.update { list -> list.filter { it.name != info.serviceName } }
            }

            @Suppress("DEPRECATION")
            override fun onServiceFound(info: NsdServiceInfo) {
                if (info.serviceName == ownName) return
                manager.resolveService(info, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(i: NsdServiceInfo, error: Int) {}
                    override fun onServiceResolved(i: NsdServiceInfo) {
                        val host = i.host?.hostAddress ?: return
                        val phone = Phone(i.serviceName, host, i.port)
                        phoneState.update { list -> list.filter { it.name != phone.name } + phone }
                    }
                })
            }
        }
        discovery = listener
        runCatching { manager.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    fun stopDiscovery(context: Context) {
        discovery?.let { runCatching { nsd(context).stopServiceDiscovery(it) } }
        discovery = null
        phoneState.value = emptyList()
    }

    /** Asks [phone] to play what this phone is casting. */
    fun invite(phone: Phone, pin: String, onFail: () -> Unit) {
        Thread {
            runCatching { get("http://${phone.host}:${phone.port}/join?port=8698&pin=$pin") }
                .onFailure { main.post(onFail) }
        }.start()
    }
}
