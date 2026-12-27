package com.dre698.yuki.player.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistSplitTest {
    private val delimiters = ArtistSplit.DEFAULT_DELIMITERS
    private val words = ArtistSplit.DEFAULT_WORDS

    private fun split(raw: String) = ArtistSplit.split(raw, delimiters, words)

    @Test
    fun splitsOnDelimitersAndWords() {
        assertEquals(listOf("A", "B", "C"), split("A;B feat. C"))
    }

    @Test
    fun keepsWordsThatAreOnlyPartOfAName() {
        assertEquals(listOf("Within Temptation"), split("Within Temptation"))
    }

    @Test
    fun addsFeaturedArtistsFromTheTitleOnce() {
        assertEquals(listOf("A", "B"), ArtistSplit.collect("A", "Song (feat. B)", delimiters, words, true))
        assertEquals(listOf("A", "B"), ArtistSplit.collect("A;B", "Song (feat. b)", delimiters, words, true))
    }
}
