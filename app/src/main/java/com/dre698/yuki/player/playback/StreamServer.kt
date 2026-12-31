package com.dre698.yuki.player.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/**
 * A tiny LAN web server to cast to: a browser on the same Wi-Fi plays the phone's current song and controls the queue.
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
    /** The player's own source, so online songs resolve and cache the same way as on the phone. */
    private var source: DataSource.Factory? = null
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
        // Another phone running the app says its model; a browser only has its system.
        val model = agent.substringAfter("YukiPhone/", "").trim()
        val name = if (model.isEmpty()) "$system (${id.take(3)})" else "Android (${Uri.decode(model.replace('+', ' '))})"
        remoteState.value = current.copy(devices = current.devices + Device(id, name))
    }

    fun attach(context: Context, player: Player, source: DataSource.Factory, mute: (Boolean) -> Unit) {
        this.source = source
        this.context = context.applicationContext
        this.player = player
        this.mute = mute
    }

    fun detach() {
        stop()
        player = null
        source = null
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
        val pool = Executors.newFixedThreadPool(12)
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
        return JSONObject()
            .put("id", item.mediaId)
            .put("title", item.mediaMetadata.title?.toString().orEmpty())
            .put("artist", item.mediaMetadata.artist?.toString().orEmpty())
            .put("playing", p.playWhenReady && (p.playbackState == Player.STATE_READY || p.playbackState == Player.STATE_BUFFERING))
            .put("buffering", p.playbackState == Player.STATE_BUFFERING)
            .put("pos", p.currentPosition / 1000.0)
            .put("dur", p.duration.coerceAtLeast(0) / 1000.0)
            .put("index", p.currentMediaItemIndex)
            .put("active", remote.output == cid)
            .put("volume", remote.volume.toDouble())
            .put("online", item.localConfiguration?.uri?.scheme == "ytm")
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
        val factory = source ?: return
        val uri = onMain { player?.currentMediaItem?.takeIf { Uri.encode(it.mediaId) == id }?.localConfiguration?.uri }
            ?: return send(out, "404 Not Found", "text/plain", ByteArray(0))
        val parts = range?.removePrefix("bytes=")?.split('-')
        var start = parts?.getOrNull(0)?.toLongOrNull()?.coerceAtLeast(0) ?: 0L
        val data = factory.createDataSource()
        try {
            var left = runCatching { data.open(DataSpec.Builder().setUri(uri).setPosition(start).build()) }
                .getOrElse { return send(out, "502 Bad Gateway", "text/plain", ByteArray(0)) }
            val known = left != C.LENGTH_UNSET.toLong()
            // Without a total size there is no valid partial answer, so send the whole song.
            if (!known && start > 0) {
                data.close()
                start = 0
                data.open(DataSpec(uri))
            }
            val type = contentType(uri, data)
            if (known) {
                val size = start + left
                val end = (parts?.getOrNull(1)?.toLongOrNull() ?: (size - 1)).coerceAtMost(size - 1)
                if (start > end) return send(out, "416 Range Not Satisfiable", "text/plain", ByteArray(0))
                left = end - start + 1
                val extra = "Accept-Ranges: bytes\r\n" + if (range != null) "Content-Range: bytes $start-$end/$size\r\n" else ""
                header(out, if (range != null) "206 Partial Content" else "200 OK", type, left, extra)
            } else {
                header(out, "200 OK", type, null)
            }
            val buffer = ByteArray(64 * 1024)
            while (!known || left > 0) {
                val want = if (known) minOf(left, buffer.size.toLong()).toInt() else buffer.size
                val n = data.read(buffer, 0, want)
                if (n == C.RESULT_END_OF_INPUT) break
                out.write(buffer, 0, n)
                left -= n
            }
        } finally {
            runCatching { data.close() }
        }
    }

    private fun contentType(uri: Uri, data: DataSource): String {
        if (uri.scheme == "content") context?.contentResolver?.getType(uri)?.let { return it }
        data.responseHeaders.entries.firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
            ?.value?.firstOrNull()?.takeIf { it.startsWith("audio/") || it.startsWith("video/") }?.let { return it }
        // A cached song has no response headers; browsers sniff the real container from the bytes.
        return "application/octet-stream"
    }

    private fun sendArt(out: OutputStream) {
        val app = context ?: return
        val uri = onMain { player?.currentMediaItem?.mediaMetadata?.artworkUri }
        val bytes = uri?.let {
            runCatching {
                if (it.scheme == "http" || it.scheme == "https") {
                    val link = URL(it.toString()).openConnection().apply {
                        connectTimeout = 8_000
                        readTimeout = 8_000
                    }
                    link.getInputStream().use { s -> s.readBytes() }
                } else {
                    app.contentResolver.openInputStream(it)?.use { s -> s.readBytes() }
                }
            }.getOrNull()
        }
        if (bytes == null) send(out, "404 Not Found", "text/plain", ByteArray(0))
        else send(out, "200 OK", "image/jpeg", bytes)
    }

    private fun header(out: OutputStream, status: String, type: String, length: Long?, extra: String = "") {
        out.write("HTTP/1.1 $status\r\nContent-Type: $type\r\n${if (length != null) "Content-Length: $length\r\n" else ""}Cache-Control: no-store\r\nConnection: close\r\n$extra\r\n".toByteArray())
    }

    private fun send(out: OutputStream, status: String, type: String, body: ByteArray) {
        header(out, status, type, body.size.toLong())
        out.write(body)
    }

    private val PAGE = """
<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Yuki Player</title>
<style>
:root{--h:265;color-scheme:light dark;--bg:light-dark(hsl(var(--h) 50% 96%),hsl(var(--h) 24% 8%));--card:light-dark(hsl(var(--h) 45% 91%),hsl(var(--h) 20% 14%));--tonal:light-dark(hsl(var(--h) 45% 83%),hsl(var(--h) 22% 24%));--fg:light-dark(hsl(var(--h) 25% 12%),hsl(var(--h) 25% 92%));--dim:light-dark(hsl(var(--h) 12% 36%),hsl(var(--h) 14% 70%));--p:light-dark(hsl(var(--h) 55% 38%),hsl(var(--h) 85% 80%));--on:light-dark(#fff,hsl(var(--h) 50% 16%))}
*{box-sizing:border-box}[hidden]{display:none!important}
body{margin:0;min-height:100vh;background:var(--bg);color:var(--fg);font:16px/1.4 "Google Sans",Roboto,system-ui,sans-serif;transition:background .5s}
button,input{font:inherit;color:inherit;border:0}
button{cursor:pointer;border-radius:99px;background:var(--tonal);padding:14px 24px;font-weight:600;transition:border-radius .25s}
button:active{border-radius:16px}
:focus-visible{outline:3px solid var(--p);outline-offset:3px}
.primary{background:var(--p);color:var(--on)}
#login{max-width:340px;margin:0 auto;padding:18vh 24px;display:grid;gap:12px;text-align:center}
#login h1{margin:0;font-size:32px}
#pin{background:var(--card);border-radius:24px;padding:18px;text-align:center;font-size:28px;letter-spacing:.3em;width:100%}
#app{max-width:980px;margin:0 auto;padding:24px;display:grid;gap:24px;grid-template-columns:minmax(0,1fr)}
@media(min-width:820px){#app{grid-template-columns:minmax(0,420px) minmax(0,1fr);align-items:start;padding-top:48px}}
.player{display:grid;gap:18px;width:100%;max-width:420px;margin:0 auto}
.art{aspect-ratio:1;border-radius:36px;background:var(--card);overflow:hidden}
.art img{width:100%;height:100%;object-fit:cover;display:block}
h2{margin:0;font-size:28px;line-height:1.2;overflow-wrap:anywhere}
#artist{margin:4px 0 0;color:var(--dim)}
#source{display:inline-block;margin-top:10px;padding:4px 12px;border-radius:99px;background:var(--tonal);font-size:13px}
input[type=range]{-webkit-appearance:none;appearance:none;width:100%;height:28px;margin:0;background:none;--f:0%}
input[type=range]::-webkit-slider-runnable-track{height:14px;border-radius:99px;background:linear-gradient(90deg,var(--p) var(--f),var(--tonal) var(--f))}
input[type=range]::-webkit-slider-thumb{-webkit-appearance:none;width:6px;height:28px;margin-top:-7px;border-radius:4px;background:var(--p);box-shadow:0 0 0 4px var(--bg)}
input[type=range]::-moz-range-track{height:14px;border-radius:99px;background:var(--tonal)}
input[type=range]::-moz-range-progress{height:14px;border-radius:99px;background:var(--p)}
input[type=range]::-moz-range-thumb{width:6px;height:28px;border:0;border-radius:4px;background:var(--p)}
.times{display:flex;justify-content:space-between;color:var(--dim);font-size:13px;font-variant-numeric:tabular-nums}
.keys{display:grid;grid-template-columns:1fr 1.5fr 1fr;gap:8px}
.keys button{height:80px;padding:0;display:grid;place-items:center}
#toggle{transition:border-radius .25s}#toggle.on{border-radius:26px}
svg{width:32px;height:32px;fill:currentColor}
.vol{display:flex;gap:12px;align-items:center}.vol svg{flex:none;width:24px;height:24px}
#msg{margin:0;min-height:1.4em;text-align:center;color:var(--p)}
.queue{background:var(--card);border-radius:28px;padding:12px}
.queue h3{margin:8px 12px 12px;font-size:18px}
ol{list-style:none;margin:0;padding:0;display:grid;gap:2px}
li button{width:100%;text-align:left;background:none;border-radius:14px;padding:12px;font-weight:400}
li button span{display:block;color:var(--dim);font-size:14px}
li:first-child button{background:var(--p);color:var(--on);border-radius:22px}
li:first-child span{color:inherit}
@media(prefers-reduced-motion:reduce){*{transition:none!important}}
</style>
<div id="login"><h1>Yuki Player</h1><div>Enter the PIN shown on your phone</div><input id="pin" inputmode="numeric" maxlength="6" aria-label="PIN"><button id="go" class="primary">Connect</button><p id="err" role="status"></p></div>
<main id="app" hidden>
<section class="player">
<div class="art"><img id="art" alt="" hidden></div>
<div><h2 id="title"></h2><p id="artist"></p><span id="source" hidden>Online</span></div>
<div><input id="seek" type="range" min="0" value="0" step="0.1" aria-label="Position"><div class="times"><span id="pos">0:00</span><span id="dur">0:00</span></div></div>
<div class="keys">
<button data-c="prev" aria-label="Previous"><svg viewBox="0 0 24 24"><path d="M6 6h2v12H6zm3.5 6 8.5 6V6z"/></svg></button>
<button data-c="toggle" id="toggle" class="primary" aria-label="Play"><svg viewBox="0 0 24 24"><path id="icon" d="M8 5v14l11-7z"/></svg></button>
<button data-c="next" aria-label="Next"><svg viewBox="0 0 24 24"><path d="M16 6h2v12h-2zM6 18l8.5-6L6 6z"/></svg></button>
</div>
<label class="vol"><svg viewBox="0 0 24 24"><path d="M3 9v6h4l5 5V4L7 9zm13.5 3A4.5 4.5 0 0 0 14 8v8a4.5 4.5 0 0 0 2.5-4z"/></svg><input id="vol" type="range" min="0" max="1" step="0.05" value="1" aria-label="Volume"></label>
<button id="here" class="primary">Play on this device</button>
<p id="msg" role="status"></p>
</section>
<section class="queue"><h3>Up next</h3><ol id="q"></ol></section>
</main>
<audio id="a" preload="auto"></audio>
<script>
var e=function(i){return document.getElementById(i)},a=e('a'),pin='',id=null,timer,cid=Math.random().toString(36).slice(2,8),qkey='',dragging=false,fixed=0,failed=false
function url(p,q){return p+'?pin='+encodeURIComponent(pin)+'&cid='+cid+(q||'')}
function time(t){t=Math.floor(t||0);return Math.floor(t/60)+':'+('0'+t%60).slice(-2)}
function fill(r){r.style.setProperty('--f',(r.max>0?r.value/r.max*100:0)+'%')}
function note(t){e('msg').textContent=t;e('err').textContent=t}
function tick(){
  clearTimeout(timer)
  fetch(url('/state')).then(function(r){
    if(!r.ok){a.pause();e('app').hidden=true;e('login').hidden=false;note(r.status==401?'Wrong PIN':'Locked. Restart casting on the phone.');return}
    return r.json().then(show).then(function(){timer=setTimeout(tick,1000)})
  }).catch(function(){a.pause();note('Phone not reachable');timer=setTimeout(tick,3000)})
}
function show(s){
  e('login').hidden=true;e('app').hidden=false
  e('title').textContent=s.title||'Nothing playing'
  e('artist').textContent=s.artist||''
  e('source').hidden=!s.online
  e('icon').setAttribute('d',s.playing?'M6 5h4v14H6zm8 0h4v14h-4z':'M8 5v14l11-7z')
  e('toggle').classList.toggle('on',!!s.playing)
  e('toggle').setAttribute('aria-label',s.playing?'Pause':'Play')
  if(s.id!==id){
    id=s.id;failed=false;fixed=0;e('art').hidden=!id
    if(id){e('art').src=url('/art','&id='+encodeURIComponent(id));a.src=url('/audio','&id='+encodeURIComponent(id))}else a.removeAttribute('src')
  }
  e('here').hidden=!!s.active
  e('seek').max=s.dur||0;if(!dragging){e('seek').value=s.pos||0;fill(e('seek'));e('pos').textContent=time(s.pos)}
  e('dur').textContent=time(s.dur)
  if(s.volume!=null){a.volume=s.volume;e('vol').value=s.volume;fill(e('vol'))}
  var k=s.id+':'+s.index;if(k!==qkey){qkey=k;queue()}
  note(failed?'This song could not be loaded':s.active&&s.buffering?'Loading':'')
  if(!s.active||!s.playing){a.pause();return}
  if(a.readyState>2&&!a.seeking&&!s.buffering&&Math.abs(a.currentTime-s.pos)>1.5&&Date.now()-fixed>4000){fixed=Date.now();a.currentTime=s.pos}
  if(a.paused&&!failed)a.play().catch(function(x){if(x.name=='NotAllowedError')note('Press "Play on this device" to allow sound'),e('here').hidden=false})
}
function cmd(n,v){fetch(url('/cmd','&do='+n+(v==null?'':'&v='+v))).then(tick)}
function queue(){fetch(url('/queue')).then(function(r){return r.json()}).then(function(l){
  e('q').replaceChildren.apply(e('q'),l.map(function(t){var li=document.createElement('li'),b=document.createElement('button'),s=document.createElement('span');b.textContent=t.title;s.textContent=t.artist;b.appendChild(s);b.onclick=function(){cmd('jump',t.i)};li.appendChild(b);return li}))
})}
function tint(){
  try{
    var c=document.createElement('canvas'),x=c.getContext('2d');c.width=c.height=16;x.drawImage(e('art'),0,0,16,16)
    var d=x.getImageData(0,0,16,16).data,sx=0,sy=0
    for(var i=0;i<d.length;i+=4){
      var r=d[i],g=d[i+1],b=d[i+2],m=Math.max(r,g,b),n=m-Math.min(r,g,b);if(n<24)continue
      var h=(m==r?(g-b)/n:m==g?(b-r)/n+2:(r-g)/n+4)*Math.PI/3
      sx+=Math.cos(h)*n;sy+=Math.sin(h)*n
    }
    if(sx||sy)document.documentElement.style.setProperty('--h',Math.round((Math.atan2(sy,sx)*180/Math.PI+360)%360))
  }catch(x){}
}
e('art').onload=function(){this.hidden=false;tint()}
e('art').onerror=function(){this.hidden=true}
a.onerror=function(){if(a.getAttribute('src'))failed=true}
e('seek').oninput=function(){dragging=true;fill(this);e('pos').textContent=time(this.value)}
e('seek').onchange=function(){dragging=false;fixed=0;cmd('seek',this.value)}
e('vol').oninput=function(){a.volume=this.value;fill(this)}
e('vol').onchange=function(){cmd('volume',this.value)}
e('here').onclick=function(){failed=false;a.play().catch(function(){});cmd('here')}
e('go').onclick=function(){pin=e('pin').value.trim();a.play().catch(function(){});tick()}
e('pin').onkeydown=function(k){if(k.key=='Enter')e('go').click()}
document.querySelectorAll('[data-c]').forEach(function(b){b.onclick=function(){cmd(b.dataset.c)}})
</script>
"""
}
