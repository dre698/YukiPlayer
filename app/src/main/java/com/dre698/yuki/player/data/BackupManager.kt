package com.dre698.yuki.player.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Base64
import com.dre698.yuki.player.BuildConfig
import com.dre698.yuki.player.YukiApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * What a backup can hold. Each section is one JSON payload in the zip, so a restore can take any of them
 * alone. [secret] sections hold credentials: they are only written with a password and are encrypted.
 */
enum class BackupSection(val key: String, val label: String, val description: String, val secret: Boolean = false) {
    SETTINGS("settings", "Settings", "Theme, player, playback, equalizer and lyrics options"),
    PLAYLISTS("playlists", "Playlists and favorites", "Your playlists and the songs you liked"),
    STATS("stats", "Listening stats", "Plays, time listened, streak and the daily history"),
    LYRICS("lyrics", "Lyrics", "Saved and fetched lyrics, translations, romanization and timing offsets"),
    YT_LIBRARY("yt_library", "YouTube Music library", "Songs the app remembers and your search history"),
    KEYS("keys", "API keys", "The AI key and the lossless addon servers", secret = true),
    YT_ACCOUNT("yt_account", "YouTube account", "The sign-in of your Google account", secret = true);

    companion object {
        fun fromKey(key: String) = entries.firstOrNull { it.key == key }
    }
}

/** One section found in a backup file, for the restore dialog. */
class BackupModule(val section: BackupSection, val count: Int, val sizeBytes: Long, val encrypted: Boolean)

/** What [BackupManager.inspect] found in a file. */
class BackupInfo(
    val createdAt: Long,
    val appVersion: String,
    val device: String,
    val modules: List<BackupModule>,
    val legacy: Boolean = false,
    /** Format version of the file (the manifest's schema) and the app id that wrote it. */
    val schema: Int = 0,
    val appId: String = "",
)

/** A backup this app wrote earlier, kept in a short list so it can be found and restored again. */
class BackupRecord(val createdAt: Long, val name: String, val sizeBytes: Long, val sections: List<BackupSection>, val uri: String)

class BackupException(message: String) : Exception(message)

/**
 * Writes and reads backup files: a zip with a manifest, one JSON payload per section (sha-256 checked) and
 * an index of the songs the data refers to. Song ids are MediaStore ids, which change between devices, so a
 * restore looks each song up again by path, then by title, artist and length.
 *
 * A restore replaces what it touches. Before that it exports the same sections of the current state and puts
 * them back if anything fails midway.
 */
class BackupManager(private val app: YukiApp) {

    private val context: Context get() = app
    private val filesDir get() = context.filesDir

    private fun prefs(name: String) = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    /** Writes the chosen sections to [uri]. [password] is required when a secret section is among them. */
    suspend fun export(
        uri: Uri,
        sections: Set<BackupSection>,
        password: String?,
        onProgress: (Float) -> Unit = {},
    ) = withContext(Dispatchers.IO) {
        val secret = sections.any { it.secret }
        if (secret && password.isNullOrEmpty()) throw BackupException("A password is needed for keys and accounts")
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val key = if (secret) deriveKey(password!!, salt, ITERATIONS) else null

        val ids = HashSet<Long>()
        val payloads = LinkedHashMap<BackupSection, String>()
        val ordered = sections.sortedBy { it.ordinal }
        ordered.forEachIndexed { i, s ->
            payloads[s] = write(s, ids)
            onProgress((i + 1f) / (ordered.size + 1))
        }

        val created = System.currentTimeMillis()
        val manifest = JSONObject()
            .put("schema", SCHEMA)
            .put("app", BuildConfig.APPLICATION_ID)
            .put("version", BuildConfig.VERSION_NAME)
            .put("created", created)
            .put("device", "${Build.MANUFACTURER} ${Build.MODEL}")
        if (secret) manifest.put("kdf", JSONObject().put("salt", Base64.encodeToString(salt, Base64.NO_WRAP)).put("iter", ITERATIONS))
        val modules = JSONObject()
        val files = LinkedHashMap<String, ByteArray>()
        for ((s, text) in payloads) {
            val plain = text.toByteArray(Charsets.UTF_8)
            val bytes = if (s.secret) encrypt(key!!, plain) else plain
            files[if (s.secret) "${s.key}.enc" else "${s.key}.json"] = bytes
            modules.put(
                s.key,
                JSONObject().put("sha256", sha256(bytes)).put("size", plain.size).put("count", countOf(text)).put("enc", s.secret),
            )
        }
        manifest.put("modules", modules)
        if (ids.isNotEmpty()) files["songs.json"] = songIndex(ids).toString().toByteArray(Charsets.UTF_8)

        val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw BackupException("Can't write the file")
        out.use { raw ->
            ZipOutputStream(raw).use { zip ->
                zip.putNextEntry(ZipEntry("manifest.json"))
                zip.write(manifest.toString().toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                for ((name, bytes) in files) {
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(bytes)
                    zip.closeEntry()
                }
            }
        }
        runCatching { record(uri, ordered, created) }
        onProgress(1f)
    }

    /** The most recent backups this app wrote, newest first. */
    fun history(): List<BackupRecord> {
        val arr = runCatching { JSONArray(prefs(HISTORY_PREFS).getString("items", "[]")) }.getOrDefault(JSONArray())
        return (0 until arr.length()).mapNotNull { i ->
            runCatching {
                val o = arr.getJSONObject(i)
                val keys = o.getJSONArray("k")
                BackupRecord(
                    o.getLong("t"), o.getString("n"), o.optLong("s"),
                    (0 until keys.length()).mapNotNull { BackupSection.fromKey(keys.getString(it)) },
                    o.getString("u"),
                )
            }.getOrNull()
        }
    }

    /** Takes one file out of the list (for example when it was deleted). The file itself is not touched. */
    fun forget(uri: String) {
        val kept = history().filter { it.uri != uri }
        save(kept)
    }

    fun clearHistory() = save(emptyList())

    private fun save(list: List<BackupRecord>) {
        val arr = JSONArray()
        list.forEach { r ->
            arr.put(JSONObject().put("t", r.createdAt).put("n", r.name).put("s", r.sizeBytes).put("u", r.uri)
                .put("k", JSONArray(r.sections.map { it.key })))
        }
        prefs(HISTORY_PREFS).edit().putString("items", arr.toString()).apply()
    }

    /** Remembers a finished backup. Only names, never the data: the list holds no secrets. */
    private fun record(uri: Uri, sections: List<BackupSection>, created: Long) {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "backup.zip"
        var size = 0L
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getString(0)?.let { name = it }
                if (!c.isNull(1)) size = c.getLong(1)
            }
        }
        // Lets the file be opened again later for a restore; not every provider allows it.
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        val others = history().filter { it.uri != uri.toString() }
        save((listOf(BackupRecord(created, name, size, sections, uri.toString())) + others).take(MAX_HISTORY))
    }

    /** Reads what a backup holds without changing anything. */
    suspend fun inspect(uri: Uri): BackupInfo = withContext(Dispatchers.IO) {
        // An older settings-only export is a bare JSON object.
        if (startsWithBrace(uri)) {
            return@withContext BackupInfo(0L, "", "", emptyList(), legacy = true)
        }
        val zip = readZip(uri, onlyManifest = true)
        val m = JSONObject(zip["manifest.json"]?.toString(Charsets.UTF_8) ?: throw BackupException("Not a Yuki backup"))
        if (m.optInt("schema", 0) !in 1..SCHEMA) throw BackupException("This backup is from a newer version of the app")
        val mods = m.getJSONObject("modules")
        val list = mods.keys().asSequence().mapNotNull { k ->
            val s = BackupSection.fromKey(k) ?: return@mapNotNull null
            val o = mods.getJSONObject(k)
            BackupModule(s, o.optInt("count"), o.optLong("size"), o.optBoolean("enc"))
        }.sortedBy { it.section.ordinal }.toList()
        BackupInfo(m.optLong("created"), m.optString("version"), m.optString("device"), list, schema = m.optInt("schema"), appId = m.optString("app"))
    }

    /**
     * Restores [sections] from [uri]. Returns true when settings were restored, which only the next launch picks up.
     * Throws [BackupException] with a message for the user; nothing is left half applied.
     */
    suspend fun restore(
        uri: Uri,
        sections: Set<BackupSection>,
        password: String?,
        onProgress: (Float) -> Unit = {},
    ): Boolean = withContext(Dispatchers.IO) {
        if (startsWithBrace(uri)) {
            val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                ?: throw BackupException("Can't read the file")
            if (!app.settings.importJson(text)) throw BackupException("This is not a backup")
            return@withContext true
        }

        val entries = readZip(uri, onlyManifest = false)
        val manifest = JSONObject(entries["manifest.json"]?.toString(Charsets.UTF_8) ?: throw BackupException("Not a Yuki backup"))
        val mods = manifest.getJSONObject("modules")
        val kdf = manifest.optJSONObject("kdf")
        val key = if (sections.any { it.secret }) {
            if (password.isNullOrEmpty() || kdf == null) throw BackupException("Enter the backup password")
            deriveKey(password, Base64.decode(kdf.getString("salt"), Base64.NO_WRAP), kdf.getInt("iter"))
        } else null

        // Everything is read and checked before the first thing is touched.
        val payloads = LinkedHashMap<BackupSection, String>()
        for (s in sections.sortedBy { it.ordinal }) {
            val info = mods.optJSONObject(s.key) ?: throw BackupException("Part of what you chose is not in this backup")
            val bytes = entries[if (info.optBoolean("enc")) "${s.key}.enc" else "${s.key}.json"]
                ?: throw BackupException("The backup file is incomplete")
            if (sha256(bytes) != info.optString("sha256")) throw BackupException("The backup file is damaged")
            payloads[s] = String(if (info.optBoolean("enc")) decrypt(key!!, bytes) else bytes, Charsets.UTF_8)
        }
        val idMap = entries["songs.json"]?.let { buildIdMap(JSONObject(it.toString(Charsets.UTF_8))) } ?: IdMap(emptyMap())

        val snapshot = LinkedHashMap<BackupSection, String>()
        sections.forEach { s -> snapshot[s] = write(s, HashSet()) }

        val done = ArrayList<BackupSection>()
        try {
            // Settings go last: they are only read again after a restart.
            val order = payloads.keys.sortedBy { if (it == BackupSection.SETTINGS) 1 else 0 }
            order.forEachIndexed { i, s ->
                apply(s, payloads.getValue(s), idMap)
                done += s
                onProgress((i + 1f) / order.size)
            }
        } catch (e: Exception) {
            done.plus(sections).distinct().forEach { s -> runCatching { apply(s, snapshot.getValue(s), IdMap(emptyMap())) } }
            throw BackupException(e.message ?: "The restore failed. Nothing was changed.")
        }
        BackupSection.SETTINGS in sections
    }

    // ---- sections -> JSON ----

    private fun write(s: BackupSection, ids: MutableSet<Long>): String = when (s) {
        BackupSection.SETTINGS -> app.settings.exportJson()
        BackupSection.PLAYLISTS -> {
            val arr = runCatching { JSONArray(File(filesDir, "playlists.json").readText()) }.getOrDefault(JSONArray())
            for (i in 0 until arr.length()) arr.getJSONObject(i).getJSONArray("songs").let { a -> for (j in 0 until a.length()) ids += a.getLong(j) }
            arr.toString()
        }
        BackupSection.STATS -> {
            val p = prefs(HISTORY)
            val plays = runCatching { JSONArray(p.getString("plays", "[]")) }.getOrDefault(JSONArray())
            for (i in 0 until plays.length()) ids += plays.getJSONObject(i).getLong("i")
            JSONObject().put("plays", plays).put("days", p.getString("days", "")).put("daily", p.getString("daily", ""))
                .put("daily_ms", p.getString("daily_ms", "")).toString()
        }
        BackupSection.LYRICS -> {
            val o = JSONObject()
            for (dir in LYRIC_DIRS) {
                val d = JSONObject()
                File(filesDir, "lyrics/$dir").listFiles()?.forEach { f ->
                    if (f.isFile && !f.name.endsWith(".none")) {
                        runCatching { d.put(f.name, f.readText()) }
                        idOfFile(f.name)?.let { ids += it }
                    }
                }
                o.put(dir, d)
            }
            val offsets = JSONObject()
            prefs(LYRICS_PREFS).all.forEach { (k, v) ->
                if (k.startsWith("offset_") && v is Int) {
                    offsets.put(k.removePrefix("offset_"), v)
                    k.removePrefix("offset_").toLongOrNull()?.let { ids += it }
                }
            }
            o.put("offsets", offsets).toString()
        }
        BackupSection.YT_LIBRARY -> JSONObject()
            .put("remote", runCatching { JSONArray(File(filesDir, "remote_songs.json").readText()) }.getOrDefault(JSONArray()))
            .put("search", prefs(SEARCH_PREFS).getString("items", "")).toString()
        BackupSection.KEYS -> JSONObject()
            .put("ai_key", app.settings.aiApiKey.flow.value)
            .put("addons", prefs(ADDON_PREFS).getString("list", "[]")).toString()
        BackupSection.YT_ACCOUNT -> JSONObject().put("cookie", app.yt.auth.cookie).toString()
    }

    // ---- JSON -> sections ----

    private suspend fun apply(s: BackupSection, text: String, ids: IdMap) {
        when (s) {
            BackupSection.SETTINGS -> if (!app.settings.importJson(text)) throw BackupException("The settings could not be restored")
            BackupSection.PLAYLISTS -> {
                val arr = JSONArray(text)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    o.getString("id"); o.getString("name")
                    val songs = o.getJSONArray("songs")
                    val mapped = JSONArray()
                    for (j in 0 until songs.length()) mapped.put(ids.of(songs.getLong(j)))
                    o.put("songs", mapped)
                }
                File(filesDir, "playlists.json").writeText(arr.toString())
                app.playlists.reload()
            }
            BackupSection.STATS -> {
                val o = JSONObject(text)
                val plays = o.getJSONArray("plays")
                val merged = LinkedHashMap<Long, JSONObject>()
                for (i in 0 until plays.length()) {
                    val p = plays.getJSONObject(i)
                    val id = ids.of(p.getLong("i"))
                    // Two old ids can land on one song; keep the later play and add up the rest.
                    val prev = merged[id]
                    if (prev == null) merged[id] = p.put("i", id)
                    else {
                        prev.put("c", prev.getInt("c") + p.getInt("c")).put("m", prev.optLong("m") + p.optLong("m"))
                            .put("b", prev.optInt("b") + p.optInt("b")).put("a", maxOf(prev.getLong("a"), p.getLong("a")))
                    }
                }
                prefs(HISTORY).edit()
                    .putString("plays", JSONArray(merged.values.sortedByDescending { it.getLong("a") }).toString())
                    .putString("days", o.optString("days"))
                    .putString("daily", o.optString("daily"))
                    .putString("daily_ms", o.optString("daily_ms"))
                    .commit()
                app.history.reload()
            }
            BackupSection.LYRICS -> {
                val o = JSONObject(text)
                for (dir in LYRIC_DIRS) {
                    val target = File(filesDir, "lyrics/$dir").also { it.mkdirs() }
                    target.listFiles()?.forEach { it.delete() }
                    val d = o.optJSONObject(dir) ?: continue
                    d.keys().forEach { name ->
                        if (!SAFE_NAME.matches(name)) return@forEach
                        File(target, remapFile(name, ids)).writeText(d.getString(name))
                    }
                }
                val e = prefs(LYRICS_PREFS).edit()
                prefs(LYRICS_PREFS).all.keys.filter { it.startsWith("offset_") }.forEach { e.remove(it) }
                val offsets = o.optJSONObject("offsets")
                offsets?.keys()?.forEach { k ->
                    val id = k.toLongOrNull() ?: return@forEach
                    e.putInt("offset_${ids.of(id)}", offsets.getInt(k))
                }
                e.commit()
            }
            BackupSection.YT_LIBRARY -> {
                val o = JSONObject(text)
                File(filesDir, "remote_songs.json").writeText(o.getJSONArray("remote").toString())
                prefs(SEARCH_PREFS).edit().putString("items", o.optString("search")).commit()
                app.yt.remote.reload()
                app.yt.history.reload()
                withContext(Dispatchers.Main) { app.controller.addToLibrary(app.yt.remote.all()) }
            }
            BackupSection.KEYS -> {
                val o = JSONObject(text)
                JSONArray(o.optString("addons", "[]"))
                val key = o.optString("ai_key")
                if (key.isNotEmpty()) app.settings.aiApiKey.set(key)
                prefs(ADDON_PREFS).edit().putString("list", o.optString("addons", "[]")).commit()
                app.addons.reload()
            }
            BackupSection.YT_ACCOUNT -> {
                val cookie = JSONObject(text).optString("cookie")
                if (cookie.isEmpty()) app.yt.auth.clear() else if (!app.yt.auth.save(cookie)) throw BackupException("The saved YouTube sign-in is no longer valid")
            }
        }
    }

    // ---- song ids ----

    private class IdMap(val map: Map<Long, Long>) {
        fun of(id: Long): Long = map[id] ?: id
    }

    private fun songIndex(ids: Set<Long>): JSONObject {
        val byId = app.repo.scanned.value.associateBy { it.id }
        val o = JSONObject()
        for (id in ids) {
            if (id < 0) continue
            val s = byId[id] ?: continue
            o.put(id.toString(), JSONObject().put("t", s.title).put("a", s.artist).put("d", s.durationMs).put("p", s.path ?: ""))
        }
        return o
    }

    /** Old id -> id of the same song in this library. Songs that can't be found keep their id. */
    private fun buildIdMap(index: JSONObject): IdMap {
        val library = app.repo.scanned.value
        if (library.isEmpty()) return IdMap(emptyMap())
        val byId = library.associateBy { it.id }
        val byPath = library.filter { it.path != null }.associateBy { it.path!! }
        val map = HashMap<Long, Long>()
        index.keys().forEach { k ->
            val id = k.toLongOrNull() ?: return@forEach
            val o = index.getJSONObject(k)
            val title = o.optString("t")
            val artist = o.optString("a")
            val dur = o.optLong("d")
            val path = o.optString("p")
            val here = byId[id]
            val found = when {
                here != null && here.title.equals(title, true) -> here
                path.isNotEmpty() && byPath[path] != null -> byPath[path]
                else -> library.firstOrNull {
                    it.title.equals(title, true) && it.artist.equals(artist, true) && kotlin.math.abs(it.durationMs - dur) <= 2_000
                }
            }
            if (found != null) map[id] = found.id
        }
        return IdMap(map)
    }

    /** "123.ttml" -> 123, "123_en_x.json" -> 123, "-5.lrc" -> -5. */
    private fun idOfFile(name: String): Long? = Regex("^(-?\\d+)[._]").find(name)?.groupValues?.get(1)?.toLongOrNull()

    private fun remapFile(name: String, ids: IdMap): String {
        val id = idOfFile(name) ?: return name
        return ids.of(id).toString() + name.removePrefix(id.toString())
    }

    // ---- zip, crypto ----

    private fun startsWithBrace(uri: Uri): Boolean {
        val first = context.contentResolver.openInputStream(uri)?.use { it.read() } ?: throw BackupException("Can't read the file")
        return first == '{'.code
    }

    private fun readZip(uri: Uri, onlyManifest: Boolean): Map<String, ByteArray> {
        val out = HashMap<String, ByteArray>()
        val input = context.contentResolver.openInputStream(uri) ?: throw BackupException("Can't read the file")
        try {
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.isDirectory) continue
                    if (onlyManifest && e.name != "manifest.json") continue
                    val buf = ByteArrayOutputStream()
                    val chunk = ByteArray(32 * 1024)
                    while (true) {
                        val n = zip.read(chunk)
                        if (n < 0) break
                        buf.write(chunk, 0, n)
                        if (buf.size() > MAX_ENTRY) throw BackupException("The backup file is too large")
                    }
                    out[e.name] = buf.toByteArray()
                    if (onlyManifest) break
                }
            }
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw BackupException("This is not a Yuki backup")
        }
        return out
    }

    private fun deriveKey(password: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return SecretKeySpec(f.generateSecret(PBEKeySpec(password.toCharArray(), salt, iterations, 256)).encoded, "AES")
    }

    private fun encrypt(key: SecretKeySpec, plain: ByteArray): ByteArray {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv)) }
        return iv + c.doFinal(plain)
    }

    private fun decrypt(key: SecretKeySpec, data: ByteArray): ByteArray = try {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, data, 0, 12)) }
        c.doFinal(data, 12, data.size - 12)
    } catch (e: Exception) {
        throw BackupException("Wrong password")
    }

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun countOf(json: String): Int = runCatching {
        val t = json.trim()
        if (t.startsWith("[")) JSONArray(t).length() else JSONObject(t).let { o ->
            o.optJSONArray("plays")?.length() ?: o.keys().asSequence().sumOf { k -> o.optJSONObject(k)?.length() ?: 1 }
        }
    }.getOrDefault(0)

    private companion object {
        const val SCHEMA = 1
        const val ITERATIONS = 120_000
        const val MAX_ENTRY = 64 * 1024 * 1024
        const val HISTORY = "yuki_history"
        const val LYRICS_PREFS = "yuki_lyrics"
        const val SEARCH_PREFS = "yt_search_history"
        const val ADDON_PREFS = "yuki_addons"
        const val HISTORY_PREFS = "yuki_backup_history"
        const val MAX_HISTORY = 5
        val LYRIC_DIRS = listOf("manual", "cache", "roman", "trans")
        val SAFE_NAME = Regex("^-?\\d+([._][A-Za-z0-9._-]+)?$")
    }
}
