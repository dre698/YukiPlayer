package com.dre698.yuki.player.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

class PlaylistStore(context: Context) {

    private val file = File(context.filesDir, "playlists.json")
    private val _playlists = MutableStateFlow(load())
    val playlists: StateFlow<List<Playlist>> = _playlists

    /** Reads the file again, after a restore wrote it. */
    fun reload() { _playlists.value = load() }

    fun create(name: String, songIds: List<Long> = emptyList()): Playlist {
        val p = Playlist(UUID.randomUUID().toString(), name.trim().ifEmpty { "Playlist" }, songIds.distinct())
        update(_playlists.value + p)
        return p
    }

    fun delete(id: String) = update(_playlists.value.filterNot { it.id == id })

    fun addSong(id: String, songId: Long) = update(
        _playlists.value.map { if (it.id == id && songId !in it.songIds) it.copy(songIds = it.songIds + songId) else it }
    )

    fun removeSong(id: String, songId: Long) = update(
        _playlists.value.map { if (it.id == id) it.copy(songIds = it.songIds - songId) else it }
    )

    fun toggleFavorite(songId: Long, name: String) {
        val fav = _playlists.value.firstOrNull { it.id == FAVORITES_ID }
        when {
            fav == null -> update(_playlists.value + Playlist(FAVORITES_ID, name, listOf(songId)))
            songId in fav.songIds -> removeSong(FAVORITES_ID, songId)
            else -> addSong(FAVORITES_ID, songId)
        }
    }

    private fun update(list: List<Playlist>) {
        _playlists.value = list
        runCatching {
            val arr = JSONArray()
            list.forEach { p ->
                arr.put(JSONObject().put("id", p.id).put("name", p.name).put("songs", JSONArray(p.songIds)))
            }
            file.writeText(arr.toString())
        }
    }

    private fun load(): List<Playlist> = runCatching {
        if (!file.exists()) return emptyList()
        val arr = JSONArray(file.readText())
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val songs = o.getJSONArray("songs")
            Playlist(o.getString("id"), o.getString("name"), List(songs.length()) { songs.getLong(it) })
        }
    }.getOrDefault(emptyList())

    companion object {
        const val FAVORITES_ID = "favorites"
    }
}
