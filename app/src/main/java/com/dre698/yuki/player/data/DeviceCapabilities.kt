package com.dre698.yuki.player.data

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaCodecList
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.text.format.Formatter
import androidx.media3.common.MediaLibraryInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

enum class RouteKind { BuiltIn, Bluetooth, Usb, Wired, Hdmi, Other }

data class OutputRoute(val name: String, val kind: RouteKind)

/** One audio format: whether this phone can decode it, in hardware, and offload it, and how many library files have it. */
data class FormatSupport(val label: String, val decoder: Boolean, val hardware: Boolean, val offload: Boolean, val songs: Int)

data class AudioDecoder(val name: String, val types: List<String>, val hardware: Boolean)

data class DeviceCapabilitiesInfo(
    val device: List<Pair<String, String>>,
    val sampleRate: Int,
    val framesPerBuffer: Int,
    val lowLatency: Boolean,
    val proAudio: Boolean,
    val pcmFloat: Boolean,
    val routes: List<OutputRoute>,
    val formats: List<FormatSupport>,
    val decoders: List<AudioDecoder>,
    val availableRamBytes: Long,
    val totalRamBytes: Long,
    val appMemoryLimitMb: Int,
    val lowRamDevice: Boolean,
    val localSongs: Int,
    val musicBytes: Long,
    val freeBytes: Long,
    val totalBytes: Long,
    val media3Version: String,
)

private class FormatCandidate(
    val label: String,
    val mimes: Set<String>,
    val extensions: Set<String>,
    val offloadEncoding: Int?,
)

/** Reads what this phone can do with audio. Everything comes from the system, so no permission is needed. */
object DeviceCapabilities {

    private val candidates: List<FormatCandidate> by lazy {
        listOf(
            FormatCandidate("MP3", setOf("audio/mpeg"), setOf("mp3"), AudioFormat.ENCODING_MP3),
            // m4a files hold AAC or ALAC, so the count of this row can include some ALAC files.
            FormatCandidate("AAC", setOf("audio/mp4a-latm"), setOf("aac", "m4a", "mp4"), AudioFormat.ENCODING_AAC_LC),
            FormatCandidate("FLAC", setOf("audio/flac"), setOf("flac"), null),
            FormatCandidate("Vorbis", setOf("audio/vorbis"), setOf("ogg", "oga"), null),
            FormatCandidate(
                "Opus", setOf("audio/opus"), setOf("opus"),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) AudioFormat.ENCODING_OPUS else null,
            ),
            FormatCandidate("WAV", setOf("audio/raw"), setOf("wav"), null),
            FormatCandidate("ALAC", setOf("audio/alac"), emptySet(), null),
            FormatCandidate("AC-3", setOf("audio/ac3", "audio/eac3"), setOf("ac3", "eac3"), null),
            FormatCandidate("WMA", setOf("audio/x-ms-wma"), setOf("wma"), null),
        )
    }

    suspend fun load(context: Context, songs: List<Song>): DeviceCapabilitiesInfo = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val audio = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val activity = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val pm = app.packageManager

        val sampleRate = audio.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull() ?: 0
        val frames = audio.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)?.toIntOrNull() ?: 0
        val pcmFloat = runCatching {
            AudioTrack.getMinBufferSize(
                sampleRate.takeIf { it > 0 } ?: 48_000,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_FLOAT,
            ) > 0
        }.getOrDefault(false)

        val decoders = readDecoders()
        val allTypes = decoders.flatMap { it.types }.toSet()
        val hardwareTypes = decoders.filter { it.hardware }.flatMap { it.types }.toSet()

        val local = songs.filter { it.videoId == null }
        val extensionCounts = local
            .mapNotNull { it.path?.substringAfterLast('.', "")?.lowercase(Locale.US)?.takeIf { e -> e.isNotEmpty() } }
            .groupingBy { it }
            .eachCount()

        val offload = offloadSupport(audio)
        val formats = candidates.map { c ->
            FormatSupport(
                label = c.label,
                decoder = c.mimes.any { it in allTypes },
                hardware = c.mimes.any { it in hardwareTypes },
                offload = c.label in offload,
                songs = c.extensions.sumOf { extensionCounts[it] ?: 0 },
            )
        }

        val ram = ActivityManager.MemoryInfo().also { activity.getMemoryInfo(it) }
        val stat = runCatching { StatFs(Environment.getExternalStorageDirectory().path) }.getOrNull()
        val musicBytes = local.sumOf { s -> s.path?.let { runCatching { File(it).length() }.getOrDefault(0L) } ?: 0L }

        DeviceCapabilitiesInfo(
            device = listOf(
                "Model" to "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}",
                "Android" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                "Hardware" to Build.HARDWARE,
                "ABI" to (Build.SUPPORTED_ABIS.firstOrNull() ?: "?"),
            ),
            sampleRate = sampleRate,
            framesPerBuffer = frames,
            lowLatency = pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_LOW_LATENCY),
            proAudio = pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_PRO),
            pcmFloat = pcmFloat,
            routes = readRoutes(audio),
            formats = formats,
            decoders = decoders,
            availableRamBytes = ram.availMem,
            totalRamBytes = ram.totalMem,
            appMemoryLimitMb = activity.memoryClass,
            lowRamDevice = activity.isLowRamDevice,
            localSongs = local.size,
            musicBytes = musicBytes,
            freeBytes = stat?.availableBytes ?: 0L,
            totalBytes = stat?.totalBytes ?: 0L,
            media3Version = MediaLibraryInfo.VERSION,
        )
    }

    private fun readDecoders(): List<AudioDecoder> =
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            .filter { !it.isEncoder }
            .mapNotNull { info ->
                val types = info.supportedTypes.filter { it.startsWith("audio/") }.map { it.lowercase(Locale.US) }
                if (types.isEmpty()) return@mapNotNull null
                val hardware = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && info.isHardwareAccelerated
                AudioDecoder(info.name, types, hardware)
            }
            .sortedBy { it.name }

    /** Labels of the formats this phone can offload to its audio DSP (Android 10 and up). */
    private fun offloadSupport(audio: AudioManager): Set<String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return emptySet()
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        return candidates.mapNotNull { c ->
            val encoding = c.offloadEncoding ?: return@mapNotNull null
            val ok = runCatching {
                val format = AudioFormat.Builder()
                    .setEncoding(encoding)
                    .setSampleRate(44_100)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build()
                AudioManager.isOffloadedPlaybackSupported(format, attributes)
            }.getOrDefault(false)
            c.label.takeIf { ok }
        }.toSet()
    }

    private fun readRoutes(audio: AudioManager): List<OutputRoute> =
        audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .map { d ->
                val kind = kindOf(d.type)
                OutputRoute(d.productName?.toString()?.takeIf { it.isNotBlank() } ?: kind.name, kind)
            }
            .distinctBy { it.kind to it.name.lowercase(Locale.US) }
            .sortedBy { it.kind.ordinal }

    private fun kindOf(type: Int): RouteKind = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE,
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE -> RouteKind.BuiltIn
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER,
        AudioDeviceInfo.TYPE_BLE_BROADCAST -> RouteKind.Bluetooth
        AudioDeviceInfo.TYPE_USB_ACCESSORY,
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_USB_HEADSET -> RouteKind.Usb
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_LINE_ANALOG,
        AudioDeviceInfo.TYPE_LINE_DIGITAL -> RouteKind.Wired
        AudioDeviceInfo.TYPE_HDMI,
        AudioDeviceInfo.TYPE_HDMI_ARC,
        AudioDeviceInfo.TYPE_HDMI_EARC -> RouteKind.Hdmi
        else -> RouteKind.Other
    }
}

/** Plain text of everything on the screen, to paste into a bug report. */
fun DeviceCapabilitiesInfo.toReport(context: Context): String = buildString {
    fun size(bytes: Long) = Formatter.formatFileSize(context, bytes)
    device.forEach { (k, v) -> appendLine("$k: $v") }
    appendLine()
    appendLine("Output sample rate: $sampleRate Hz")
    appendLine("Buffer frames: $framesPerBuffer")
    appendLine("Low latency: $lowLatency, pro audio: $proAudio, PCM float: $pcmFloat")
    appendLine("Output routes: " + routes.joinToString { "${it.name} (${it.kind})" })
    appendLine()
    appendLine("Formats:")
    formats.forEach {
        appendLine("  ${it.label}: decoder=${it.decoder} hardware=${it.hardware} offload=${it.offload} songs=${it.songs}")
    }
    appendLine()
    appendLine("RAM: ${size(availableRamBytes)} free of ${size(totalRamBytes)}, app limit $appMemoryLimitMb MB, low RAM device: $lowRamDevice")
    appendLine("Music: $localSongs songs, ${size(musicBytes)}; storage ${size(freeBytes)} free of ${size(totalBytes)}")
    appendLine("Media3: $media3Version")
    appendLine()
    appendLine("Audio decoders:")
    decoders.forEach { appendLine("  ${it.name}${if (it.hardware) " [hw]" else ""}: ${it.types.joinToString()}") }
}
