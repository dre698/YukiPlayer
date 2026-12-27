package com.dre698.yuki.player.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcParserTest {
    private fun parse(text: String) = LrcParser.parse(text, "test")!!

    @Test
    fun blankInputGivesNothing() {
        assertNull(LrcParser.parse(null, "test"))
        assertNull(LrcParser.parse("  ", "test"))
    }

    @Test
    fun readsTimestampsInEveryPrecision() {
        val lyrics = parse("[00:01]a\n[00:02.5]b\n[00:03.25]c\n[01:04.125]d")
        assertTrue(lyrics.synced)
        assertEquals(listOf(1000L, 2500L, 3250L, 64125L), lyrics.lines.filter { !it.isInterlude }.map { it.time })
    }

    @Test
    fun positiveOffsetShowsLinesEarlier() {
        val line = parse("[offset:500]\n[00:02.00]hi").lines.first { !it.isInterlude }
        assertEquals(1500L, line.time)
    }

    @Test
    fun secondLineAtTheSameTimeIsTheTranslation() {
        val line = parse("[00:01.00]sora\n[00:01.00]sky").lines.first { !it.isInterlude }
        assertEquals("sora", line.text)
        assertEquals("sky", line.translation)
    }

    @Test
    fun readsWordTimings() {
        val lyrics = parse("[00:01.00]<00:01.00>Hello <00:01.50>world<00:02.00>")
        assertTrue(lyrics.wordSynced)
        val words = lyrics.lines.first { it.words != null }.words
        assertNotNull(words)
        assertEquals(listOf(1000L, 1500L), words!!.map { it.start })
    }

    @Test
    fun untimedTextIsPlain() {
        assertFalse(parse("[ar:Someone]\nfirst\nsecond").synced)
    }
}
