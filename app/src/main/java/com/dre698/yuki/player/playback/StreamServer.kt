package com.dre698.yuki.player.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.Player
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/**
 * A tiny LAN web server: a browser on the same Wi-Fi plays the phone's current song and controls the queue.
 * The phone stays the clock and is muted while a browser is connected.
 */
object StreamServer {
    data class Info(val url: String, val pin: String)
    data class Device(val id: String, val name: String)
    /** [output] is the id of the browser that plays the sound, or null for this phone. */
    data class Remote(val devices: List<Device> = emptyList(), val output: String? = null, val volume: Float = 1f)

    private val state = MutableStateFlow<Info?>(null)
    val info = state.asStateFlow()

    private val remoteState = MutableStateFlow(Remote())
    val remote = remoteState.asStateFlow()
    private val seen = HashMap<String, Long>() // main thread only

    private val main = Handler(Looper.getMainLooper())
    private var socket: ServerSocket? = null
    private var context: Context? = null
    private var player: Player? = null
    private var mute: (Boolean) -> Unit = {}
    @Volatile private var pin = ""
    @Volatile private var failures = 0

    /** Drops browsers that stopped asking; losing the playing one pauses instead of blasting from the phone. */
    private val sweep = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            seen.entries.removeAll { now - it.value > 8_000 }
            val current = remoteState.value
            val alive = current.devices.filter { it.id in seen }
            if (current.output != null && current.output !in seen) {
                player?.pause()
                select(null)
            }
            remoteState.value = remoteState.value.copy(devices = alive)
            main.postDelayed(this, 2_000)
        }
    }

    /** Main thread. */
    fun select(id: String?) {
        remoteState.value = remoteState.value.copy(output = id)
        mute(id != null)
    }

    fun setVolume(volume: Float) {
        remoteState.value = remoteState.value.copy(volume = volume.coerceIn(0f, 1f))
    }

    private fun touch(id: String, agent: String) {
        seen[id] = SystemClock.elapsedRealtime()
        val current = remoteState.value
        if (current.devices.any { it.id == id }) return
        val system = listOf("Android", "iPhone", "iPad", "Windows", "Mac", "Linux").firstOrNull { it in agent } ?: "Browser"
        remoteState.value = current.copy(devices = current.devices + Device(id, "$system (${id.take(3)})"))
    }

    fun attach(context: Context, player: Player, mute: (Boolean) -> Unit) {
        this.context = context.applicationContext
        this.player = player
        this.mute = mute
    }

    fun detach() {
        stop()
        player = null
        mute = {}
    }

    /** False when there is no player yet, no Wi-Fi address, or the port cannot be opened. */
    fun start(): Boolean {
        if (socket != null) return true
        if (player == null) return false
        val ip = localIp() ?: return false
        val server = runCatching { ServerSocket(8698) }.getOrNull() ?: return false
        socket = server
        pin = (100000 + SecureRandom().nextInt(900000)).toString()
        failures = 0
        state.value = Info("http://$ip:8698", pin)
        val pool = Executors.newFixedThreadPool(6)
        main.post(sweep)
        Thread {
            while (!server.isClosed) {
                val client = runCatching { server.accept() }.getOrNull() ?: break
                pool.execute { runCatching { client.use(::handle) } }
            }
            pool.shutdownNow()
        }.start()
        return true
    }

    fun stop() {
        val server = socket ?: return
        socket = null
        runCatching { server.close() }
        state.value = null
        main.removeCallbacks(sweep)
        seen.clear()
        mute(false)
        remoteState.value = Remote()
    }

    private fun localIp(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && (it.name.startsWith("wlan") || it.name.startsWith("ap") || it.name.startsWith("swlan")) }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
            ?.hostAddress
    }.getOrNull()

    private fun <T> onMain(block: () -> T): T {
        val task = FutureTask(block)
        main.post(task)
        return task.get(3, TimeUnit.SECONDS)
    }

    private fun handle(client: Socket) {
        client.soTimeout = 15_000
        val reader = client.getInputStream().bufferedReader()
        val target = reader.readLine()?.split(" ")?.getOrNull(1) ?: return
        var range: String? = null
        var agent = ""
        var lines = 0
        while (lines++ < 60) {
            val line = reader.readLine()
            if (line.isNullOrEmpty()) break
            if (line.startsWith("User-Agent:", ignoreCase = true)) agent = line.substringAfter(':')
            if (line.startsWith("Range:", ignoreCase = true)) range = line.substringAfter(':').trim()
        }
        val out = client.getOutputStream()
        val path = target.substringBefore('?')
        val query = target.substringAfter('?', "").split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
        if (path == "/") return send(out, "200 OK", "text/html; charset=utf-8", PAGE.toByteArray())
        if (failures >= 20) return send(out, "403 Forbidden", "text/plain", ByteArray(0))
        if (query["pin"] != pin) {
            failures++
            return send(out, "401 Unauthorized", "text/plain", ByteArray(0))
        }
        when (path) {
            "/state" -> send(out, "200 OK", "application/json", onMain { snapshot(query["cid"].orEmpty().take(16), agent) }.toByteArray())
            "/cmd" -> {
                onMain { command(query["do"], query["cid"], query["v"]) }
                send(out, "200 OK", "text/plain", ByteArray(0))
            }
            "/queue" -> send(out, "200 OK", "application/json", onMain(::queue).toByteArray())
            "/audio" -> sendAudio(out, query["id"], range)
            "/art" -> sendArt(out)
            else -> send(out, "404 Not Found", "text/plain", ByteArray(0))
        }
    }

    private fun snapshot(cid: String, agent: String): String {
        val p = player ?: return "{}"
        if (cid.isNotEmpty()) touch(cid, agent)
        val remote = remoteState.value
        val item = p.currentMediaItem ?: return "{}"
        val scheme = item.localConfiguration?.uri?.scheme
        return JSONObject()
            .put("id", item.mediaId)
            .put("title", item.mediaMetadata.title?.toString().orEmpty())
            .put("artist", item.mediaMetadata.artist?.toString().orEmpty())
            .put("playing", p.isPlaying)
            .put("pos", p.currentPosition / 1000.0)
            .put("dur", p.duration.coerceAtLeast(0) / 1000.0)
            .put("index", p.currentMediaItemIndex)
            .put("active", remote.output == cid)
            .put("volume", remote.volume.toDouble())
            .put("local", scheme == "content" || scheme == "file")
            .toString()
    }

    private fun command(name: String?, cid: String?, value: String?) {
        val p = player ?: return
        when (name) {
            "toggle" -> if (p.playWhenReady) p.pause() else p.play()
            "next" -> p.seekToNext()
            "prev" -> p.seekToPrevious()
            "seek" -> value?.toDoubleOrNull()?.let { p.seekTo((it * 1000).toLong().coerceAtLeast(0)) }
            "jump" -> value?.toIntOrNull()?.takeIf { it in 0 until p.mediaItemCount }?.let {
                p.seekTo(it, 0)
                p.play()
            }
            "volume" -> value?.toFloatOrNull()?.let(::setVolume)
            "here" -> cid?.takeIf { it in seen }?.let(::select)
        }
    }

    /** The current song and the 49 after it, in queue order. */
    private fun queue(): String {
        val p = player ?: return "[]"
        val list = JSONArray()
        for (i in p.currentMediaItemIndex until minOf(p.mediaItemCount, p.currentMediaItemIndex + 50)) {
            val data = p.getMediaItemAt(i).mediaMetadata
            list.put(JSONObject().put("i", i).put("title", data.title?.toString().orEmpty()).put("artist", data.artist?.toString().orEmpty()))
        }
        return list.toString()
    }

    private fun sendAudio(out: OutputStream, id: String?, range: String?) {
        val app = context ?: return
        val uri = onMain { player?.currentMediaItem?.takeIf { android.net.Uri.encode(it.mediaId) == id }?.localConfiguration?.uri }
        if (uri == null || (uri.scheme != "content" && uri.scheme != "file")) {
            return send(out, "404 Not Found", "text/plain", ByteArray(0))
        }
        app.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            val size = pfd.statSize
            val parts = range?.removePrefix("bytes=")?.split('-')
            val start = parts?.getOrNull(0)?.toLongOrNull() ?: 0L
            val end = (parts?.getOrNull(1)?.toLongOrNull() ?: (size - 1)).coerceAtMost(size - 1)
            if (start < 0 || start > end) return send(out, "416 Range Not Satisfiable", "text/plain", ByteArray(0))
            val type = app.contentResolver.getType(uri) ?: "audio/mpeg"
            val extra = "Accept-Ranges: bytes\r\n" + if (range != null) "Content-Range: bytes $start-$end/$size\r\n" else ""
            header(out, if (range != null) "206 Partial Content" else "200 OK", type, end - start + 1, extra)
            FileInputStream(pfd.fileDescriptor).use { input ->
                input.channel.position(start)
                copy(input, out, end - start + 1)
            }
        }
    }

    private fun sendArt(out: OutputStream) {
        val app = context ?: return
        val uri = onMain { player?.currentMediaItem?.mediaMetadata?.artworkUri }
        val bytes = uri?.let { runCatching { app.contentResolver.openInputStream(it)?.use { s -> s.readBytes() } }.getOrNull() }
        if (bytes == null) send(out, "404 Not Found", "text/plain", ByteArray(0))
        else send(out, "200 OK", "image/jpeg", bytes)
    }

    private fun copy(input: InputStream, out: OutputStream, length: Long) {
        val buffer = ByteArray(64 * 1024)
        var left = length
        while (left > 0) {
            val n = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
            if (n < 0) break
            out.write(buffer, 0, n)
            left -= n
        }
    }

    private fun header(out: OutputStream, status: String, type: String, length: Long, extra: String = "") {
        out.write("HTTP/1.1 $status\r\nContent-Type: $type\r\nContent-Length: $length\r\nCache-Control: no-store\r\nConnection: close\r\n$extra\r\n".toByteArray())
    }

    private fun send(out: OutputStream, status: String, type: String, body: ByteArray) {
        header(out, status, type, body.size.toLong())
        out.write(body)
    }

    private val PAGE = """
<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Yuki Player</title>
<style>
:root{color-scheme:light dark;--bg:light-dark(#fdf7ff,#141218);--fg:light-dark(#1d1b20,#e6e0e9);--p:light-dark(#6750a4,#d0bcff);--on:light-dark(#fff,#381e72)}
body{margin:0;min-height:100vh;display:grid;place-content:center;justify-items:center;gap:16px;background:var(--bg);color:var(--fg);font:16px system-ui;text-align:center}
img{width:min(70vw,320px);aspect-ratio:1;object-fit:cover;border-radius:32px}
h1{font-size:22px;margin:0}p{margin:0}
button,input{font:inherit;border:0;border-radius:99px;padding:14px 22px}
button{background:var(--p);color:var(--on);cursor:pointer}
input{border:2px solid var(--p);background:none;color:inherit;width:8em;text-align:center}
[hidden]{display:none!important}
input[type=range]{width:min(80vw,360px);border:0;padding:0;accent-color:var(--p)}
ol{list-style:none;padding:0;width:min(90vw,420px);text-align:left}li{padding:10px 14px;border-radius:14px;cursor:pointer}li:first-child{background:color-mix(in srgb,var(--p) 20%,transparent)}
</style>
<div id="login"><input id="pin" inputmode="numeric" placeholder="PIN"> <button id="go">Connect</button></div>
<img id="art" alt="" hidden><h1 id="title"></h1><p id="msg"></p>
<div id="bar" hidden><button data-c="prev">Previous</button> <button data-c="toggle" id="toggle">Play</button> <button data-c="next">Next</button></div>
<div id="more" hidden><input id="seek" type="range" min="0" value="0" aria-label="Position"><label>Volume <input id="vol" type="range" min="0" max="1" step="0.05" value="1"></label><p><button id="here">Play on this device</button></p><ol id="q"></ol></div>
<audio id="a"></audio>
<script>
var e=function(i){return document.getElementById(i)},a=e('a'),pin='',id=null,timer,cid=Math.random().toString(36).slice(2,8),qkey='',dragging=false
function url(p,q){return p+'?pin='+encodeURIComponent(pin)+'&cid='+cid+(q||'')}
function tick(){
  clearTimeout(timer)
  fetch(url('/state')).then(function(r){
    if(!r.ok){e('login').hidden=false;e('msg').textContent=r.status==401?'Wrong PIN':'Locked. Restart streaming on the phone.';return}
    return r.json().then(show).then(function(){timer=setTimeout(tick,1000)})
  }).catch(function(){a.pause();e('msg').textContent='Phone not reachable';timer=setTimeout(tick,3000)})
}
function show(s){
  e('login').hidden=true;e('bar').hidden=false
  e('title').textContent=s.title||'Nothing playing'
  e('msg').textContent=s.id&&!s.local?'Online songs are not supported yet':s.artist||''
  e('toggle').textContent=s.playing?'Pause':'Play'
  if(s.id!==id){
    id=s.id;e('art').hidden=!id;e('art').src=url('/art','&id='+encodeURIComponent(id))
    if(s.local)a.src=url('/audio','&id='+encodeURIComponent(id));else a.removeAttribute('src')
  }
  e('more').hidden=false;e('here').hidden=s.active
  e('seek').max=s.dur||0;if(!dragging)e('seek').value=s.pos||0
  if(s.volume!=null){a.volume=s.volume;e('vol').value=s.volume}
  var k=s.id+':'+s.index;if(k!==qkey){qkey=k;queue()}
  if(!s.active||!s.local||!s.playing){a.pause();return}
  if(a.readyState&&Math.abs(a.currentTime-s.pos)>1)a.currentTime=s.pos
  if(a.paused)a.play().catch(function(){e('msg').textContent='Click Play to allow sound'})
}
function cmd(n,v){fetch(url('/cmd','&do='+n+(v==null?'':'&v='+v))).then(tick)}
function queue(){fetch(url('/queue')).then(function(r){return r.json()}).then(function(l){
  e('q').replaceChildren.apply(e('q'),l.map(function(t){var li=document.createElement('li');li.textContent=t.title+(t.artist?' - '+t.artist:'');li.onclick=function(){cmd('jump',t.i)};return li}))
})}
e('seek').oninput=function(){dragging=true}
e('seek').onchange=function(){dragging=false;cmd('seek',this.value)}
e('vol').onchange=function(){cmd('volume',this.value)}
e('here').onclick=function(){a.play().catch(function(){});cmd('here')}
e('art').onerror=function(){this.hidden=true}
e('go').onclick=function(){pin=e('pin').value.trim();a.play().catch(function(){});tick()}
e('pin').onkeydown=function(k){if(k.key=='Enter')e('go').click()}
document.querySelectorAll('[data-c]').forEach(function(b){b.onclick=function(){cmd(b.dataset.c)}})
</script>
"""
}
