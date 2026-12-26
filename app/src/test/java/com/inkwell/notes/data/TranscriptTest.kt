package com.inkwell.notes.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptTest {

    @Test
    fun stampedLinesCarryTheirOwnTime() {
        val lines = Transcript.parse("[00:05] أول كلام\n[01:20] تاني كلام")
        assertEquals(5_000L, lines[0].timeMs)
        assertEquals("أول كلام", lines[0].text)
        assertEquals(80_000L, lines[1].timeMs)
    }

    @Test
    fun hourStampsAreReadToo() {
        val lines = Transcript.parse("[1:02:03] بعد ساعة")
        assertEquals((3600 + 120 + 3) * 1000L, lines[0].timeMs)
    }

    @Test
    fun anUnstampedParagraphKeepsTheTimeBeforeIt() {
        val lines = Transcript.parse("[00:10] أول\nسطر من غير وقت\n[00:30] تالت")
        assertEquals(10_000L, lines[1].timeMs)
        assertEquals("سطر من غير وقت", lines[1].text)
        assertEquals(30_000L, lines[2].timeMs)
    }

    @Test
    fun aChunkOffsetMovesEveryStamp() {
        val lines = Transcript.parse("[00:05] كلام", offsetMs = 60_000L)
        assertEquals(65_000L, lines[0].timeMs)
    }

    @Test
    fun blankTextGivesNoLines() {
        assertTrue(Transcript.parse("\n\n  \n").isEmpty())
    }

    @Test
    fun plainTextKeepsTheWordsAndDropsTheTimes() {
        val lines = Transcript.parse("[00:05] أ\n[00:09] ب")
        assertEquals("أ\nب", Transcript.plain(lines))
    }

    @Test
    fun theClockReadsLikeAClock() {
        assertEquals("00:05", Transcript.format(5_000))
        assertEquals("12:34", Transcript.format(754_000))
        assertEquals("1:00:00", Transcript.format(3_600_000))
    }
}
