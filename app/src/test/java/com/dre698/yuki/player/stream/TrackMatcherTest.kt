package com.dre698.yuki.player.stream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackMatcherTest {
    private fun row(id: String, title: String, artist: String = "Aimer", duration: Int? = 200, format: String = "mp3", quality: String = "") =
        AddonTrack(id, title, artist, "", duration, format, quality, null, "")

    private fun rank(vararg rows: AddonTrack, title: String = "Brave Shine") =
        TrackMatcher.rank(rows.toList(), title, listOf("Aimer"), 200).map { it.id }

    @Test
    fun rejectsOtherVersionsOfTheSong() {
        assertTrue(rank(row("live", "Brave Shine (Live)"), row("inst", "Brave Shine - Instrumental")).isEmpty())
    }

    @Test
    fun acceptsTheSameVersion() {
        assertEquals(listOf("live"), rank(row("studio", "Brave Shine"), row("live", "Brave Shine (Live)"), title = "Brave Shine (Live)"))
    }

    @Test
    fun rejectsAnotherArtist() {
        assertTrue(rank(row("x", "Brave Shine", artist = "Someone Else")).isEmpty())
    }

    @Test
    fun rejectsAWrongLength() {
        assertTrue(rank(row("x", "Brave Shine", duration = 230)).isEmpty())
    }

    @Test
    fun ignoresARemasterTail() {
        assertEquals(listOf("x"), rank(row("x", "Brave Shine - 2011 Remaster")))
    }

    @Test
    fun prefersLossless() {
        assertEquals(listOf("flac", "mp3"), rank(row("mp3", "Brave Shine"), row("flac", "Brave Shine", format = "flac")))
    }
}
